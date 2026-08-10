package com.gocomet.sdet.healing;

import org.openqa.selenium.By;

/**
 * A locator plus a stable logical name.
 *
 * <p>The name is the part that makes healing possible at all. {@code By.id("shipment-search")}
 * is a coordinate that goes stale; {@code "shipment-search-input"} is the element's identity,
 * and it survives every refactor. Fingerprints and heal-cache entries are keyed by the name,
 * so when the coordinate breaks the framework still knows what it was looking for.
 *
 * @param name a stable, human-meaningful id for the element — never change it casually
 * @param by   the current best-known way to find it
 */
public record Locator(String name, By by) {

    public Locator {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Locator name is required — it is the healing key");
        }
    }

    @Override
    public String toString() {
        return name + " (" + by + ")";
    }
}
