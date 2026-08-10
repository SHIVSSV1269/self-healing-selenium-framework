package com.gocomet.sdet.tests;

import com.gocomet.sdet.config.Config;
import com.gocomet.sdet.core.DriverFactory;
import com.gocomet.sdet.core.LocalAppServer;
import com.gocomet.sdet.core.Ui;
import com.gocomet.sdet.healing.HealLog;
import com.gocomet.sdet.healing.HealingEngine;
import com.gocomet.sdet.healing.HealingStore;
import com.gocomet.sdet.pages.ShipmentDashboardPage;
import org.openqa.selenium.WebDriver;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.AfterSuite;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.BeforeSuite;

import java.io.IOException;
import java.lang.reflect.Method;

/**
 * Suite scaffolding: one app server for the whole run, one browser per test method.
 *
 * <p>The driver is thread-local so the suite can run methods in parallel — which is the
 * whole reason for the Dockerised Grid. Sequentially this suite takes minutes; fanned out
 * across Grid nodes it takes seconds, and that is the difference between running on every
 * commit and running overnight.
 */
public abstract class BaseTest {

    private static LocalAppServer server;
    private static final ThreadLocal<WebDriver> DRIVER = new ThreadLocal<>();
    private static final ThreadLocal<Ui> UI = new ThreadLocal<>();
    private static final ThreadLocal<ShipmentDashboardPage> PAGE = new ThreadLocal<>();

    @BeforeSuite(alwaysRun = true)
    public void startAppServer() throws IOException {
        server = new LocalAppServer(Config.demoAppRoot());
        System.out.printf("[app] serving %s on port %d (build: %s)%n",
                Config.demoAppRoot().toAbsolutePath(), server.port(), Config.appVersion());
        System.out.printf("[healing] enabled=%s  llm=%s  model=%s%n",
                Config.healingEnabled(), Config.llmEnabled(), Config.model());
        if (Config.healingEnabled() && !Config.llmEnabled()) {
            System.out.println("[healing] no ANTHROPIC_API_KEY set — running on the offline "
                    + "heuristic tier only. The framework is designed to still work here.");
        }
    }

    @BeforeMethod(alwaysRun = true)
    public void openDashboard(Method method) {
        HealingEngine.beginTest(method.getName());
        WebDriver driver = DriverFactory.create();
        DRIVER.set(driver);

        Ui ui = new Ui(driver);
        UI.set(ui);
        PAGE.set(new ShipmentDashboardPage(ui));

        driver.get(server.baseUrl(Config.appHost()));
    }

    @AfterMethod(alwaysRun = true)
    public void closeBrowser() {
        WebDriver driver = DRIVER.get();
        if (driver != null) {
            driver.quit();
        }
        DRIVER.remove();
        UI.remove();
        PAGE.remove();
    }

    @AfterSuite(alwaysRun = true)
    public void publishHealReport() {
        if (server != null) {
            server.close();
        }
        HealingStore.get().flush();
        HealLog.writeReport();

        int heals = HealLog.count();
        if (heals > 0) {
            System.out.printf("%n=== %d locator(s) healed during this run ===%n", heals);
            HealLog.all().forEach(r -> System.out.println("  " + r.toLogLine()));
            System.out.println("These tests passed, but the selectors above no longer match the "
                    + "committed page objects. Review before merging.\n");
        }
    }

    protected ShipmentDashboardPage dashboard() {
        return PAGE.get();
    }

    protected Ui ui() {
        return UI.get();
    }
}
