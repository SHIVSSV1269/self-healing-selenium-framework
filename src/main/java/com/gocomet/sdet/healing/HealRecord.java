package com.gocomet.sdet.healing;

/**
 * One healing event, recorded for human review.
 *
 * <p>This type is the reason the framework is defensible. A heal that nobody can see
 * is indistinguishable from a bug being swallowed — so every heal produces one of these,
 * it lands in {@code target/heal-report.json}, and it is attached to the Allure report
 * next to a screenshot. The test goes green, but the change is never invisible.
 */
public record HealRecord(
        String locatorName,
        String originalLocator,
        String healedStrategy,
        String healedValue,
        String tier,
        double confidence,
        String reasoning,
        String testName,
        long timestampMs) {

    /** Where the replacement came from: {@code cache}, {@code heuristic} or {@code llm}. */
    public enum Tier {
        CACHE("cache"), HEURISTIC("heuristic"), LLM("llm");

        private final String label;

        Tier(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public String toLogLine() {
        return "HEALED  %-26s %s  ->  %s=%s  (tier=%s, confidence=%.2f)"
                .formatted(locatorName, originalLocator, healedStrategy, healedValue, tier, confidence);
    }
}
