package com.gocomet.sdet.healing;

/**
 * The model's answer, as a schema-constrained object rather than prose we have to parse.
 *
 * <p>Using structured outputs matters here: a locator repair that arrives as free text
 * needs regex scraping and a retry loop, and both are places for a silent failure to hide.
 *
 * @param strategy   {@code css} or {@code xpath}
 * @param value      the selector itself
 * @param confidence the model's own probability that this is the right element, 0..1
 * @param reasoning  one sentence of evidence, surfaced verbatim in the Allure report
 */
public record HealSuggestion(
        String strategy,
        String value,
        double confidence,
        String reasoning) {
}
