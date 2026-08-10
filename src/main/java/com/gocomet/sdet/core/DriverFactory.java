package com.gocomet.sdet.core;

import com.gocomet.sdet.config.Config;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.remote.RemoteWebDriver;

import java.net.URI;
import java.net.URL;
import java.time.Duration;

/**
 * Builds the driver: a local browser when {@code grid.url} is unset, a Grid node when it is.
 *
 * <p>The same suite therefore runs unchanged on a laptop and across the Dockerised Grid in CI.
 * Selenium 4's built-in Selenium Manager resolves the local driver binary, so there is no
 * WebDriverManager dependency and nothing to keep in sync with the installed browser.
 */
public final class DriverFactory {

    private DriverFactory() {
    }

    public static WebDriver create() {
        String grid = Config.gridUrl();
        String browser = Config.browser();

        WebDriver driver = grid.isBlank() ? local(browser) : remote(grid, browser);

        driver.manage().timeouts().implicitlyWait(Duration.ZERO); // explicit waits only
        driver.manage().timeouts().pageLoadTimeout(Duration.ofSeconds(30));
        if (Config.gridUrl().isBlank()) {
            driver.manage().window().setSize(new org.openqa.selenium.Dimension(1440, 900));
        }
        return driver;
    }

    private static WebDriver local(String browser) {
        return switch (browser) {
            case "firefox" -> new org.openqa.selenium.firefox.FirefoxDriver(firefoxOptions());
            case "chrome" -> new org.openqa.selenium.chrome.ChromeDriver(chromeOptions());
            default -> throw new IllegalArgumentException("Unsupported browser: " + browser);
        };
    }

    private static WebDriver remote(String grid, String browser) {
        try {
            URL url = URI.create(grid.endsWith("/") ? grid : grid + "/").toURL();
            return switch (browser) {
                case "firefox" -> new RemoteWebDriver(url, firefoxOptions());
                case "chrome" -> new RemoteWebDriver(url, chromeOptions());
                default -> throw new IllegalArgumentException("Unsupported browser: " + browser);
            };
        } catch (Exception e) {
            throw new IllegalStateException("Could not reach Selenium Grid at " + grid, e);
        }
    }

    private static ChromeOptions chromeOptions() {
        ChromeOptions o = new ChromeOptions();
        if (Config.headless()) {
            o.addArguments("--headless=new");
        }
        o.addArguments("--window-size=1440,900");
        // Both matter inside containers: /dev/shm is tiny and the node runs as root.
        o.addArguments("--no-sandbox", "--disable-dev-shm-usage", "--disable-gpu");
        return o;
    }

    private static FirefoxOptions firefoxOptions() {
        FirefoxOptions o = new FirefoxOptions();
        if (Config.headless()) {
            o.addArguments("-headless");
        }
        o.addArguments("--width=1440", "--height=900");
        return o;
    }
}
