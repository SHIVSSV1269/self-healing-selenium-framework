# AI-First Self-Healing Selenium Framework

[![Regression on Dockerised Selenium Grid](https://github.com/SHIVSSV1269/self-healing-selenium-framework/actions/workflows/ci.yml/badge.svg)](https://github.com/SHIVSSV1269/self-healing-selenium-framework/actions/workflows/ci.yml)

A Selenium + TestNG framework that recovers from renamed locators instead of failing on them,
runs in parallel on a Dockerised Selenium Grid, and **never heals silently**.

> Most UI suites don't fail because the app is broken. They fail because a class name changed.
> This framework separates those two cases — it absorbs the rename, and it still fails on the bug.

Built around a freight shipment-tracking dashboard, because dense data grids with generated
row identifiers are exactly where locators rot fastest.

---

## The problem this solves

Teams spend a large share of their automation effort re-pointing selectors after frontend
refactors. A developer renames `btn-submit` to `btn-primary-submit`, forty tests go red, and a
QA engineer spends the morning discovering that all forty are the same rename. Zero bugs found.

The second-order cost is worse. When a suite is red for fake reasons often enough, people stop
reading it, then stop gating merges on it — and a genuine failure eventually scrolls past unnoticed.
**A suite nobody trusts is worse than no suite**, because it provides false confidence.

This framework keeps the signal-to-noise ratio high enough that red still means something.

---

## Proof it works

Three builds of the same app live in [`demo-app/`](demo-app). **The tests are written once,
against v1, and never modified.**

| Build | What changed | Expected | Actual |
|---|---|---|---|
| `v1` | — baseline | 6/6 pass, 0 heals | ✅ 6/6, 0 heals |
| `v2` | Every id and class renamed | 6/6 pass, 7 heals | ✅ 6/6, 7 heals |
| `v3-regression` | "Add Shipment" button **deleted** | 5/6 — must **fail** | ✅ 5 pass, 1 fails |

The v2 run, entirely on the offline tier — no API key, no network:

```
HEALED  shipment-search-input    By.id: shipment-search   ->  css=#track-input              (heuristic, 0.90)
HEALED  track-button             By.id: search-btn        ->  css=#track-submit             (heuristic, 0.95)
HEALED  shipment-status-filter   By.id: status-filter     ->  css=#filter-by-status         (heuristic, 0.91)
HEALED  add-shipment-button      By.id: add-shipment-btn  ->  css=#new-consignment          (heuristic, 0.92)
HEALED  shipment-rows[]          By.css: .shipment-row    ->  css=tr.consignment-grid__row  (heuristic, 0.86)
HEALED  visible-result-count     By.id: result-count      ->  css=#visible-count            (heuristic, 0.98)
HEALED  total-shipments-metric   By.id: total-shipments   ->  css=#metric-total             (heuristic, 0.97)
```

And v3, where an element was genuinely removed:

```
Could not heal add-shipment-button (By.id: add-shipment-btn).
Best structural candidate scored 0.26 (threshold 0.78).
Fingerprint sought: <button id="add-shipment-btn" class="btn btn-secondary">Add Shipment
```

It did **not** rebind to the Track button sitting right next to it. That distinction is the
entire value of the project.

### Cross-browser: the baseline is portable

Fingerprints are recorded once and reused on any browser. Recorded on **Chrome**, then used to
heal on **Firefox** via Selenium Grid — all seven locators, identical confidences, 6/6 green.

That only works because fingerprints are built on `textContent`, not `innerText`. `innerText` is
defined in terms of rendered layout, so engines legitimately disagree on it: a Chrome-recorded
baseline first scored **0.69 on Firefox instead of 0.90** (the two disagree on what a `<select>`'s
text is), which dropped the search input below threshold and failed five of six tests.
`textContent` is spec-defined and identical in every engine, so the baseline travels.

---

## The honest tradeoff

Self-healing has a real and well-known criticism: **it can hide bugs.** If a button legitimately
disappears in a regression, a naive healer binds to some other button and turns a genuine failure
green. That is a worse outcome than having no automation at all, because it launders a caught
bug into a shipped one.

Four things in this design exist specifically to prevent that:

1. **A confidence floor.** Below `0.78` structural / `0.70` model confidence, the engine fails the
   test rather than guessing. Uncertainty resolves to red, not green.
2. **Uniqueness verification.** A proposed selector matching zero or several elements is rejected,
   never used.
3. **A per-test heal budget.** One rename is churn; four broken locators in a single test means the
   page changed structurally and a human needs to look. The run fails at the cap.
4. **No silent heals.** Every heal writes a console line, a JSON record in `target/heal-report.json`,
   and an Allure step with before/after selectors, the reasoning, and a screenshot.

**Healing buys the team time. It does not make the decision for them.**

The v3 build and the CI step that asserts it fails ([`ci.yml`](.github/workflows/ci.yml)) exist so
this is a demonstrated property, not a claim in a README.

---

## How it works

Four tiers, cheapest first. The overwhelming majority of lookups never leave tier 0.

```mermaid
flowchart TD
    A["ui.find(SEARCH_INPUT)"] --> B{"Locator resolves?"}
    B -- yes --> C["Record fingerprint<br/>(baseline stays current)"]
    C --> Z["Return element"]

    B -- no --> D{"Heal cache hit?"}
    D -- yes --> Z

    D -- no --> E["Scan page for candidates<br/>(compact descriptors, not raw DOM)"]
    E --> F["Tier 2 — structural similarity<br/>free, offline, no API key"]
    F --> G{"score >= 0.78?"}
    G -- yes --> V

    G -- no --> H{"API key present<br/>and score >= floor?"}
    H -- no --> X["FAIL with diagnostics"]
    H -- yes --> I["Tier 3 — Claude ranks a shortlist<br/>structured output, not prose"]
    I --> J{"confidence >= 0.70?"}
    J -- no --> X
    J -- yes --> V["Verify: resolves to exactly 1 element"]

    V --> W["Log HEALED + screenshot,<br/>cache, count against budget"]
    W --> Z
```

### Why fingerprints, not just selectors

A locator is a *coordinate*, and coordinates go stale. A fingerprint is a *description*, and
descriptions survive renames. On every successful find the framework records what the element
looked like — tag, visible text, `aria-label`, `placeholder`, `type`, and the surrounding
sentence. When `#shipment-search` stops resolving, the engine still knows it is looking for an
`input` with placeholder *"Search by container or route"*.

### The scoring decision that matters

The first version of the scorer averaged class and id in alongside the semantic signals. It
**failed on the search input**: `aria-label`, `placeholder` and `type` were all exact matches, but
the renamed `class` and `id` dragged the average to 0.74, below the 0.78 threshold.

That was a real modelling error, not a threshold to nudge. **A frontend refactor is *defined* as
renaming class and id** — letting them veto means failing in precisely the case the tool exists for.

So the scorer now splits evidence into two kinds:

| Signal | Weight | Why |
|---|---|---|
| Visible text | 0.40 | Written for humans; survives design-system churn |
| Human-authored attributes (`aria-label`, `placeholder`, `data-testid`, `name`, `type`) | 0.40 | The strongest statement of intent in the DOM |
| Surrounding text | 0.20 | Carries identity for elements with none of their own — a bare count span inside *"Showing 6 of 6 shipments"* |
| `class` / `id` | **bonus only, max 0.10** | Exactly what the refactor changed |

Stable evidence alone reaches `0.90`; class/id agreement adds the last `0.10`. A perfect semantic
match with a totally renamed class and id still clears the bar — and a class match alone can never
carry a wrong element over it. Tag is a hard gate, not a weight: a button never heals into a table row.

### Why an offline tier exists at all

Tier 2 is free, instant, and needs no network. That means the suite still works on a laptop with no
API key — which is why the demo above shows every locator healing with the LLM tier switched off.
The model is reserved for cases the cheap tier is genuinely unsure about, so cost scales with the
difficulty of the rename rather than the size of the suite.

When it does run, tier 3 gets a **ranked shortlist of pre-verified CSS paths**, not raw DOM. That
turns an open-ended "write me a selector" into a bounded "pick the right element" — cheaper in
tokens and materially more reliable. The answer comes back as a schema-constrained object
(`strategy`, `value`, `confidence`, `reasoning`) via structured outputs, so there is no regex
scraping or retry loop for a failure to hide in.

---

## Quick start

Requires JDK 21+, Maven, and Chrome. No API key needed.

```bash
mvn test -Dapp.version=v1
```

Then run the **same untouched tests** against the refactored build:

```bash
mvn test -Dapp.version=v2
```

And confirm it still fails on a real bug:

```bash
mvn test -Dapp.version=v3-regression
```

### On the Dockerised Grid

```bash
docker compose up -d --wait
```

```bash
mvn test -Dapp.version=v2 -Dgrid.url=http://localhost:4444
```

Grid console at <http://localhost:4444>. Tear down with `docker compose down`.

### Enable the LLM tier

```bash
export ANTHROPIC_API_KEY=sk-ant-...
```

Optional — the framework runs fine without it. Never commit a key; it is read from the environment only.

### Allure report

```bash
mvn allure:serve
```

---

## Configuration

Every knob is a `-D` flag; nothing is read from a config file at runtime, so a CI invocation is
self-documenting.

| Property | Default | Purpose |
|---|---|---|
| `app.version` | `v1` | Which build to serve: `v1`, `v2`, `v3-regression` |
| `grid.url` | *(blank)* | Grid endpoint; blank runs a local browser |
| `browser` | `chrome` | `chrome` or `firefox` |
| `headless` | `true` | Set `false` to watch it heal live |
| `healing.enabled` | `true` | Set `false` to prove the tests genuinely break without it |
| `healing.llm` | `true` | Tier 3 toggle (also needs `ANTHROPIC_API_KEY`) |
| `healing.model` | `claude-opus-5` | Model used by tier 3 |
| `healing.heuristic.threshold` | `0.78` | Accept a structural match at or above this |
| `healing.llm.threshold` | `0.70` | Reject model suggestions below this |
| `healing.max.per.test` | `3` | Heal budget per test |

---

## Layout

```
demo-app/
  v1/              baseline build — tests are written against this
  v2/              same app, every id and class renamed
  v3-regression/   v2 with a button genuinely deleted (control case)
src/main/java/com/gocomet/sdet/
  config/          all tunables
  core/            driver factory, static app server, Ui interaction layer
  healing/         fingerprints, scoring, tiers, audit log
  pages/           page objects — no healing code, only v1 locators
src/test/java/     the regression pack
docs/TEST-PLAN.md  test plan, traceability matrix, manual cases, bug report
.healing/          fingerprint baseline (committed — reviewed like code)
```

Page objects contain **no healing-specific code**. Healing is a property of the framework, not
something each page has to opt into — the only concession is a stable logical name per locator,
which doubles as documentation.

---

## Demo script (3 minutes)

1. `mvn test -Dapp.version=v1` — 6/6 green, zero heals. This is a normal Selenium suite.
2. `diff demo-app/v1/index.html demo-app/v2/index.html` — show every id and class renamed.
3. `mvn test -Dapp.version=v2` — **6/6 green**, with the HEALED table printed at the end.
   Say: *"I did not touch a single test."*
4. `mvn test -Dapp.version=v2 -Dhealing.enabled=false` — the same run collapses. This is what
   the team's Monday morning looks like today.
5. `mvn test -Dapp.version=v3-regression` — the deleted button **fails**, scoring 0.26 against a
   0.78 threshold. Say: *"This is the part that matters. It buys time, it doesn't make the call."*
6. Open `target/heal-report.json` and the Allure report — every heal, with reasoning and a screenshot.

---

## What has actually been executed

Stated plainly, because "it should work" and "I watched it work" are different claims.

| Verified by running it | Where | Result |
|---|---|---|
| v1 baseline | local Chrome | 6/6 pass, 0 heals |
| v2 healing run | local Chrome | 6/6 pass, 7 locators healed |
| v3 regression build | local Chrome | 1 test fails as required; no heal applied |
| Healing with the LLM tier disabled | local | All 7 heals from the offline tier |
| Suite over `RemoteWebDriver` | live Selenium Grid | 6/6 pass |
| Chrome-recorded baseline healing on Firefox | live Selenium Grid | 6/6 pass, identical confidences |
| Repeatability from `mvn clean` | local | Same result across repeated runs |
| **`docker-compose.yml` Grid (hub + Chrome + Firefox)** | **CI, clean Ubuntu runner** | **containers healthy, v1 and v2 both 6/6** |
| **v3 regression guard asserted in CI** | **CI** | **step passes only because the suite fails** |

| Written but not yet executed | Why |
|---|---|
| LLM healing tier (tier 3) | Compiles and is wired to the Anthropic Java SDK, but no live API call has been made — every heal above came from the offline heuristic tier |

The full CI run is [here](https://github.com/SHIVSSV1269/self-healing-selenium-framework/actions).
Total wall clock, cold — image pulls, Grid boot, three suites: **3m20s**.

## What I'd do next

- **Auto-raise a PR** with the healed selectors, so the page objects converge back to reality
  instead of drifting behind a growing heal cache.
- **Flakiness scoring** — a locator that heals differently across runs is a signal in its own right.
- **Trend the heal rate** in CI. A rising heal count is an early warning that the DOM contract and
  the test suite are diverging.
