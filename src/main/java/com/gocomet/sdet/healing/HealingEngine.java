package com.gocomet.sdet.healing;

import com.gocomet.sdet.config.Config;
import org.openqa.selenium.By;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * The healing pipeline, in tiers, cheapest first.
 *
 * <pre>
 *   0. normal find                 free      the overwhelmingly common case
 *   1. heal cache                  free      another test already healed this locator
 *   2. structural similarity       free      works offline, no API key needed
 *   3. Claude, on a shortlist      paid      only when tier 2 is genuinely unsure
 * </pre>
 *
 * <p>Two guardrails keep this honest, and they are the difference between a useful tool
 * and a bug-hiding machine:
 *
 * <ul>
 *   <li><b>A confidence floor.</b> Below it the engine fails the test rather than guessing.
 *       An uncertain heal is worse than a red build.</li>
 *   <li><b>A per-test heal cap.</b> One renamed class is a refactor; five broken locators in
 *       a single test is a structural change, and no amount of healing should paper over it.</li>
 * </ul>
 *
 * <p>Healing also never happens silently — see {@link HealLog}.
 */
public final class HealingEngine {

    private static final ThreadLocal<Integer> HEALS_THIS_TEST = ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<String> CURRENT_TEST = ThreadLocal.withInitial(() -> "unknown");

    private final WebDriver driver;
    private final HealingStore store = HealingStore.get();
    private final Duration timeout;

    public HealingEngine(WebDriver driver) {
        this.driver = driver;
        this.timeout = Duration.ofSeconds(Long.getLong("wait.seconds", 5L));
    }

    /** Called per test method so the heal cap is scoped correctly. */
    public static void beginTest(String testName) {
        CURRENT_TEST.set(testName);
        HEALS_THIS_TEST.set(0);
    }

    public static int healsInCurrentTest() {
        return HEALS_THIS_TEST.get();
    }

    /**
     * Find the element, healing the locator if it no longer resolves.
     *
     * @throws NoSuchElementException if the element cannot be found and cannot be confidently healed
     */
    public WebElement find(Locator locator) {
        Optional<WebElement> direct = tryFind(locator.by());
        if (direct.isPresent()) {
            // Every successful find refreshes the baseline, so the fingerprint tracks
            // the app as it legitimately evolves rather than rotting at v1 forever.
            rememberFingerprint(locator.name(), direct.get());
            return direct.get();
        }

        if (!Config.healingEnabled()) {
            throw new NoSuchElementException(
                    "Locator did not resolve and healing is disabled: " + locator);
        }
        return heal(locator);
    }

    /**
     * Find every element matching a collection locator (table rows, cards, list items),
     * healing the selector if it no longer matches anything.
     *
     * <p>Collections need their own path because a heal must stay <em>general</em>. The
     * single-element tiers produce a unique CSS path to one node, which is exactly wrong
     * for "all rows" — so once a representative row is identified, the selector is widened
     * back out to its tag and classes and re-verified against the whole set.
     */
    public List<WebElement> findAll(Locator locator) {
        List<WebElement> direct = driver.findElements(locator.by());
        if (!direct.isEmpty()) {
            rememberFingerprint(collectionKey(locator), direct.get(0));
            return direct;
        }

        if (!Config.healingEnabled()) {
            throw new NoSuchElementException(
                    "Collection locator matched nothing and healing is disabled: " + locator);
        }

        String key = collectionKey(locator);

        Optional<HealingStore.HealedLocator> cached = store.cached(key);
        if (cached.isPresent()) {
            List<WebElement> hits = driver.findElements(toBy(cached.get().strategy(), cached.get().value()));
            if (!hits.isEmpty()) {
                HealLog.record(new HealRecord(key, locator.by().toString(),
                        cached.get().strategy(), cached.get().value(), HealRecord.Tier.CACHE.label(),
                        cached.get().confidence(),
                        "Reused a collection selector healed earlier in this run", CURRENT_TEST.get(),
                        System.currentTimeMillis()), driver);
                return hits;
            }
        }

        ElementDescriptor fingerprint = store.fingerprint(key).orElseThrow(() ->
                new NoSuchElementException("Cannot heal collection %s — no baseline. Run against v1 first."
                        .formatted(locator)));

        assertHealBudget(locator);

        Optional<HeuristicHealer.Scored> best =
                HeuristicHealer.best(fingerprint, DomScanner.candidates(driver));
        if (best.isEmpty() || best.get().score() < Config.heuristicThreshold()) {
            throw new NoSuchElementException(
                    "Could not heal collection %s (best structural score %.2f, threshold %.2f)"
                            .formatted(locator, best.map(HeuristicHealer.Scored::score).orElse(0.0),
                                    Config.heuristicThreshold()));
        }

        // Widen the unique path back out to a class-based selector that matches the whole set.
        ElementDescriptor rep = best.get().candidate();
        String generalised = rep.classes().isEmpty()
                ? rep.tag()
                : rep.tag() + "." + String.join(".", rep.classes());

        List<WebElement> hits = driver.findElements(By.cssSelector(generalised));
        if (hits.isEmpty()) {
            throw new NoSuchElementException(
                    "Generalised collection selector '%s' matched nothing for %s".formatted(generalised, locator));
        }

        HEALS_THIS_TEST.set(HEALS_THIS_TEST.get() + 1);
        store.cache(key, new HealingStore.HealedLocator(
                "css", generalised, HealRecord.Tier.HEURISTIC.label(), best.get().score()));
        store.flush();

        HealLog.record(new HealRecord(key, locator.by().toString(), "css", generalised,
                HealRecord.Tier.HEURISTIC.label(), best.get().score(),
                "Structural match on a representative item (" + best.get().rationale()
                        + "), widened to match all " + hits.size() + " items",
                CURRENT_TEST.get(), System.currentTimeMillis()), driver);

        return hits;
    }

    private static String collectionKey(Locator locator) {
        return locator.name() + "[]";
    }

    // ---- tiers -----------------------------------------------------------

    private WebElement heal(Locator locator) {
        // Tier 1 — someone already solved this in the current run.
        Optional<WebElement> fromCache = tryCache(locator);
        if (fromCache.isPresent()) {
            return fromCache.get();
        }

        ElementDescriptor fingerprint = store.fingerprint(locator.name()).orElseThrow(() ->
                new NoSuchElementException("""
                        Cannot heal %s — no fingerprint baseline exists for it.

                        The engine recognises elements by what they looked like when the tests
                        last passed, so it needs one green run against a working build first:
                            mvn test -Dapp.version=v1
                        """.formatted(locator)));

        assertHealBudget(locator);

        List<ElementDescriptor> candidates = DomScanner.candidates(driver);
        Optional<HeuristicHealer.Scored> best = HeuristicHealer.best(fingerprint, candidates);

        // Tier 2 — structural similarity is confident enough on its own.
        if (best.isPresent() && best.get().score() >= Config.heuristicThreshold()) {
            HeuristicHealer.Scored s = best.get();
            return accept(locator, "css", s.candidate().css(),
                    HealRecord.Tier.HEURISTIC, s.score(),
                    "Structural match: " + s.rationale());
        }

        // Tier 3 — hand a ranked shortlist to the model.
        double bestScore = best.map(HeuristicHealer.Scored::score).orElse(0.0);
        if (Config.llmEnabled() && bestScore >= Config.heuristicFloor()) {
            List<HeuristicHealer.Scored> shortlist = HeuristicHealer.shortlist(fingerprint, candidates, 8);
            Optional<HealSuggestion> suggestion =
                    LlmHealer.suggest(locator.name(), locator.by(), fingerprint, shortlist);

            if (suggestion.isPresent()) {
                HealSuggestion sg = suggestion.get();
                if (sg.confidence() >= Config.llmThreshold()) {
                    return accept(locator, sg.strategy(), sg.value(),
                            HealRecord.Tier.LLM, sg.confidence(), sg.reasoning());
                }
                throw new NoSuchElementException(("""
                        Could not confidently heal %s.
                        The model proposed %s=%s but only at confidence %.2f (threshold %.2f).
                        Reasoning: %s

                        Failing deliberately: a low-confidence heal can bind to the wrong element
                        and turn a real regression green.""")
                        .formatted(locator, sg.strategy(), sg.value(), sg.confidence(),
                                Config.llmThreshold(), sg.reasoning()));
            }
        }

        throw new NoSuchElementException(("""
                Could not heal %s.
                Best structural candidate scored %.2f (threshold %.2f)%s.
                Fingerprint sought: %s""")
                .formatted(locator, bestScore, Config.heuristicThreshold(),
                        Config.llmEnabled() ? "" : " and the LLM tier is disabled (no ANTHROPIC_API_KEY)",
                        fingerprint.summarise()));
    }

    private Optional<WebElement> tryCache(Locator locator) {
        Optional<HealingStore.HealedLocator> cached = store.cached(locator.name());
        if (cached.isEmpty()) {
            return Optional.empty();
        }
        HealingStore.HealedLocator h = cached.get();
        By by = toBy(h.strategy(), h.value());
        Optional<WebElement> found = tryFind(by);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        // Cached heals are logged too — the count in the report reflects real impact.
        HealLog.record(new HealRecord(locator.name(), locator.by().toString(),
                h.strategy(), h.value(), HealRecord.Tier.CACHE.label(), h.confidence(),
                "Reused a locator healed earlier in this run (originally " + h.tier() + ")",
                CURRENT_TEST.get(), System.currentTimeMillis()), driver);
        return found;
    }

    private WebElement accept(Locator locator, String strategy, String value,
                              HealRecord.Tier tier, double confidence, String reasoning) {
        By healed = toBy(strategy, value);

        // Verify before trusting: a selector that matches zero or several elements is
        // not a repair, it is a different bug.
        List<WebElement> matches = driver.findElements(healed);
        if (matches.size() != 1) {
            throw new NoSuchElementException(
                    "Rejected proposed heal for %s: %s=%s matched %d elements (need exactly 1)"
                            .formatted(locator, strategy, value, matches.size()));
        }

        HEALS_THIS_TEST.set(HEALS_THIS_TEST.get() + 1);
        store.cache(locator.name(), new HealingStore.HealedLocator(strategy, value, tier.label(), confidence));
        store.flush();

        HealLog.record(new HealRecord(locator.name(), locator.by().toString(), strategy, value,
                tier.label(), confidence, reasoning, CURRENT_TEST.get(), System.currentTimeMillis()), driver);

        return matches.get(0);
    }

    private void assertHealBudget(Locator locator) {
        int used = HEALS_THIS_TEST.get();
        if (used >= Config.maxHealsPerTest()) {
            throw new NoSuchElementException(("""
                    Heal budget exhausted for this test (%d of %d used) while resolving %s.

                    One broken locator is a rename. This many means the page changed structurally,
                    and healing further would hide a real regression rather than absorb churn.""")
                    .formatted(used, Config.maxHealsPerTest(), locator));
        }
    }

    // ---- plumbing --------------------------------------------------------

    private Optional<WebElement> tryFind(By by) {
        try {
            return Optional.of(new WebDriverWait(driver, timeout)
                    .until(ExpectedConditions.presenceOfElementLocated(by)));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private void rememberFingerprint(String name, WebElement element) {
        try {
            store.recordFingerprint(name, DomScanner.describe(driver, element));
        } catch (Exception e) {
            System.err.println("[healing] could not fingerprint " + name + ": " + e.getMessage());
        }
    }

    static By toBy(String strategy, String value) {
        return switch (strategy == null ? "css" : strategy.toLowerCase().trim()) {
            case "xpath" -> By.xpath(value);
            case "css", "css_selector", "cssselector" -> By.cssSelector(value);
            case "id" -> By.id(value);
            case "name" -> By.name(value);
            default -> By.cssSelector(value);
        };
    }
}
