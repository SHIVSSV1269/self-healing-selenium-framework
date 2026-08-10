package com.gocomet.sdet.healing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.gocomet.sdet.config.Config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Durable memory for the healing engine: the fingerprint baseline and the heal cache.
 *
 * <p>Deliberately stored outside {@code target/} so {@code mvn clean} does not wipe it.
 * The baseline is learned once from a passing run and is an asset — throwing it away
 * would leave the engine with nothing to recognise elements by.
 *
 * <p>The cache is what keeps healing cheap: the first test to hit a renamed locator pays
 * for the heal, every later test in the run reuses the answer for free.
 */
public final class HealingStore {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    private static final HealingStore INSTANCE = new HealingStore(Config.healingDir());

    private final Path dir;
    private final Path fingerprintFile;
    private final Path cacheFile;
    private final Map<String, ElementDescriptor> fingerprints = new ConcurrentHashMap<>();
    private final Map<String, HealedLocator> cache = new ConcurrentHashMap<>();

    /** A previously accepted replacement, reusable for the rest of the run. */
    public record HealedLocator(String strategy, String value, String tier, double confidence) {
    }

    private HealingStore(Path dir) {
        this.dir = dir;
        this.fingerprintFile = dir.resolve("fingerprints.json");
        this.cacheFile = dir.resolve("heal-cache.json");
        load();
    }

    public static HealingStore get() {
        return INSTANCE;
    }

    @SuppressWarnings("unchecked")
    private void load() {
        try {
            if (Files.isRegularFile(fingerprintFile)) {
                Map<String, ElementDescriptor> loaded = MAPPER.readValue(
                        Files.readAllBytes(fingerprintFile),
                        MAPPER.getTypeFactory().constructMapType(HashMap.class, String.class, ElementDescriptor.class));
                fingerprints.putAll(loaded);
            }
            if (Files.isRegularFile(cacheFile)) {
                Map<String, HealedLocator> loaded = MAPPER.readValue(
                        Files.readAllBytes(cacheFile),
                        MAPPER.getTypeFactory().constructMapType(HashMap.class, String.class, HealedLocator.class));
                cache.putAll(loaded);
            }
        } catch (IOException e) {
            // A corrupt or missing baseline must never fail a test run — we just relearn.
            System.err.println("[healing] could not load store (" + e.getMessage() + "), starting empty");
        }
    }

    public Optional<ElementDescriptor> fingerprint(String locatorName) {
        return Optional.ofNullable(fingerprints.get(locatorName));
    }

    /** Called on every successful find, so the baseline stays current with the app. */
    public void recordFingerprint(String locatorName, ElementDescriptor descriptor) {
        fingerprints.put(locatorName, descriptor);
    }

    public Optional<HealedLocator> cached(String locatorName) {
        return Optional.ofNullable(cache.get(locatorName));
    }

    public void cache(String locatorName, HealedLocator healed) {
        cache.put(locatorName, healed);
    }

    /** Clears remembered heals but keeps fingerprints — used to force a cold heal for the demo. */
    public void clearCache() {
        cache.clear();
        try {
            Files.deleteIfExists(cacheFile);
        } catch (IOException ignored) {
            // best effort
        }
    }

    public synchronized void flush() {
        try {
            Files.createDirectories(dir);
            MAPPER.writeValue(fingerprintFile.toFile(), fingerprints);
            MAPPER.writeValue(cacheFile.toFile(), cache);
        } catch (IOException e) {
            System.err.println("[healing] could not persist store: " + e.getMessage());
        }
    }
}
