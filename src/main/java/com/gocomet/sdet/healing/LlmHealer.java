package com.gocomet.sdet.healing;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.gocomet.sdet.config.Config;
import org.openqa.selenium.By;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Tier 3: ask Claude which element on the page is the one the test lost.
 *
 * <p>Only reached when the heuristic tier is genuinely uncertain, which keeps the cost
 * proportional to the difficulty of the rename rather than to the size of the suite.
 *
 * <p>The model is given a ranked shortlist of pre-verified CSS paths rather than raw
 * DOM. That is both far cheaper in tokens and more reliable — it turns an open-ended
 * "write me a selector" into a bounded "pick the right element", which is a much
 * easier problem to get right.
 */
public final class LlmHealer {

    private static final String SYSTEM_PROMPT = """
            You repair broken element locators inside a Selenium test framework.

            A test's locator stopped resolving because the application's frontend was
            refactored. You are given a fingerprint of the element as it was when the tests
            last passed, plus a ranked shortlist of elements currently on the page. Decide
            which current element is the same logical element, and return a selector for it.

            How to judge identity:
            - Go by purpose, not appearance. Visible text, aria-label, placeholder, name and
              element type are strong evidence of identity.
            - Class names and ids are weak evidence. They are usually the exact thing the
              refactor changed, so a mismatch there means little.
            - An element of a different tag is almost never the same element.

            Rules for your answer:
            - Prefer returning a `css` value copied verbatim from the chosen candidate's
              `css` field. Those are generated from the live DOM and already resolve uniquely.
            - `confidence` is your genuine probability that this is the correct element.
              Do not inflate it. The framework rejects anything below its threshold and
              fails the test instead, which is the outcome we want when you are unsure.
            - If none of the candidates is the same logical element, return confidence 0.
              A wrong heal hides a real regression, which is far worse than a failing test.
            - `reasoning` is one sentence naming the specific evidence you used.
            """;

    private static volatile AnthropicClient client;

    private LlmHealer() {
    }

    private static AnthropicClient client() {
        if (client == null) {
            synchronized (LlmHealer.class) {
                if (client == null) {
                    // Reads ANTHROPIC_API_KEY from the environment. Never hardcode a key.
                    client = AnthropicOkHttpClient.fromEnv();
                }
            }
        }
        return client;
    }

    public static Optional<HealSuggestion> suggest(String locatorName,
                                                   By originalLocator,
                                                   ElementDescriptor fingerprint,
                                                   List<HeuristicHealer.Scored> shortlist) {
        String prompt = buildPrompt(locatorName, originalLocator, fingerprint, shortlist);

        try {
            // Bound the call ourselves rather than relying on the SDK default: a hung
            // network call must never stall an entire CI run.
            return CompletableFuture
                    .supplyAsync(() -> callModel(prompt))
                    .get(60, TimeUnit.SECONDS);
        } catch (Exception e) {
            System.err.println("[healing] LLM tier unavailable (" + e.getClass().getSimpleName()
                    + ": " + e.getMessage() + ") — falling back to heuristic result");
            return Optional.empty();
        }
    }

    private static Optional<HealSuggestion> callModel(String prompt) {
        StructuredMessageCreateParams<HealSuggestion> params = MessageCreateParams.builder()
                .model(Config.model())
                .maxTokens(1024L)
                .system(SYSTEM_PROMPT)
                .outputConfig(HealSuggestion.class)
                .addUserMessage(prompt)
                .build();

        return client().messages().create(params).content().stream()
                .flatMap(block -> block.text().stream())
                .map(typed -> typed.text())
                .findFirst();
    }

    private static String buildPrompt(String locatorName,
                                      By originalLocator,
                                      ElementDescriptor fingerprint,
                                      List<HeuristicHealer.Scored> shortlist) {
        StringBuilder sb = new StringBuilder();
        sb.append("Element that can no longer be found\n")
                .append("  logical name     : ").append(locatorName).append('\n')
                .append("  original locator : ").append(originalLocator).append('\n')
                .append("  fingerprint recorded when the tests last passed:\n")
                .append("    ").append(fingerprint.summarise()).append('\n');

        if (!fingerprint.text().isBlank()) {
            sb.append("    visible text: \"").append(fingerprint.text()).append("\"\n");
        }
        if (!fingerprint.context().isBlank()) {
            sb.append("    surrounding : \"").append(fingerprint.context()).append("\"\n");
        }
        if (!fingerprint.attrs().isEmpty()) {
            sb.append("    attributes  : ").append(fingerprint.attrs()).append('\n');
        }

        sb.append("\nCandidate elements currently on the page")
                .append(" (ranked by structural similarity, best first):\n");

        int i = 0;
        for (HeuristicHealer.Scored scored : shortlist) {
            ElementDescriptor c = scored.candidate();
            sb.append(String.format("  [%d] heuristic_score=%.2f%n", i++, scored.score()))
                    .append("      css        : ").append(c.css()).append('\n')
                    .append("      html       : ").append(c.summarise()).append('\n');
            if (!c.context().isBlank()) {
                sb.append("      surrounding: \"").append(c.context()).append("\"\n");
            }
        }

        sb.append("\nWhich candidate is the same logical element as the fingerprint? ")
                .append("Return its selector, your confidence, and one sentence of reasoning.");
        return sb.toString();
    }
}
