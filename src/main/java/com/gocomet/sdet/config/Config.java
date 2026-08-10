package com.gocomet.sdet.config;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Every knob in the framework, in one place, all overridable from the command line.
 *
 * <p>Nothing here reads a config file at runtime — system properties keep CI wiring
 * to a single {@code -D} flag and make each test run self-documenting in the logs.
 */
public final class Config {

    private Config() {
    }

    /** Which build of the app under test to serve: {@code v1} (baseline) or {@code v2} (refactored). */
    public static String appVersion() {
        return System.getProperty("app.version", "v1");
    }

    /**
     * Hostname the browser uses to reach the local app server.
     * Localhost for a local driver; {@code host.docker.internal} for a Dockerised Grid.
     */
    public static String appHost() {
        return System.getProperty("app.host", gridUrl().isBlank() ? "localhost" : "host.docker.internal");
    }

    /** Selenium Grid endpoint. Blank means run a local driver instead. */
    public static String gridUrl() {
        return System.getProperty("grid.url", "").trim();
    }

    public static String browser() {
        return System.getProperty("browser", "chrome").toLowerCase();
    }

    public static boolean headless() {
        return Boolean.parseBoolean(System.getProperty("headless", "true"));
    }

    // ---- healing ---------------------------------------------------------

    /**
     * Master switch. Healing off means a broken locator fails immediately —
     * useful for proving the tests genuinely do break without it.
     */
    public static boolean healingEnabled() {
        return Boolean.parseBoolean(System.getProperty("healing.enabled", "true"));
    }

    /**
     * The LLM tier is opt-out, but it can only run if a key is actually present.
     * Without one the framework silently falls back to the heuristic tier rather
     * than failing the suite — the demo must work on a laptop with no network.
     */
    public static boolean llmEnabled() {
        if (!Boolean.parseBoolean(System.getProperty("healing.llm", "true"))) {
            return false;
        }
        String key = System.getenv("ANTHROPIC_API_KEY");
        return key != null && !key.isBlank();
    }

    public static String model() {
        return System.getProperty("healing.model", "claude-opus-5");
    }

    /** Heuristic score at or above this is accepted without consulting the LLM. */
    public static double heuristicThreshold() {
        return Double.parseDouble(System.getProperty("healing.heuristic.threshold", "0.78"));
    }

    /** Below this the heuristic tier does not even bother handing candidates to the LLM. */
    public static double heuristicFloor() {
        return Double.parseDouble(System.getProperty("healing.heuristic.floor", "0.35"));
    }

    /** Model confidence below this is rejected — a low-confidence heal is a silent bug. */
    public static double llmThreshold() {
        return Double.parseDouble(System.getProperty("healing.llm.threshold", "0.70"));
    }

    /**
     * A test that needs more than this many heals is not suffering a renamed class —
     * something structural changed and a human needs to look at it.
     */
    public static int maxHealsPerTest() {
        return Integer.parseInt(System.getProperty("healing.max.per.test", "3"));
    }

    /** Survives {@code mvn clean} on purpose: the fingerprint baseline is an asset, not a build artifact. */
    public static Path healingDir() {
        return Paths.get(System.getProperty("healing.dir", ".healing"));
    }

    public static Path demoAppRoot() {
        return Paths.get(System.getProperty("app.root", "demo-app")).resolve(appVersion());
    }
}
