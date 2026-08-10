package com.gocomet.sdet.core;

import com.gocomet.sdet.healing.HealingEngine;
import com.gocomet.sdet.healing.Locator;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;
import java.util.List;

/**
 * The thin interaction layer page objects talk to.
 *
 * <p>Every element lookup routes through {@link HealingEngine}, so healing is a property
 * of the framework rather than something each page object has to opt into. Page objects
 * stay ordinary — they never mention healing, retries, or fingerprints.
 */
public final class Ui {

    private final WebDriver driver;
    private final HealingEngine engine;
    private final WebDriverWait wait;

    public Ui(WebDriver driver) {
        this.driver = driver;
        this.engine = new HealingEngine(driver);
        this.wait = new WebDriverWait(driver, Duration.ofSeconds(Long.getLong("wait.seconds", 5L)));
    }

    public WebDriver driver() {
        return driver;
    }

    public WebElement find(Locator locator) {
        return engine.find(locator);
    }

    public List<WebElement> findAll(Locator locator) {
        return engine.findAll(locator);
    }

    public void click(Locator locator) {
        WebElement el = find(locator);
        wait.until(ExpectedConditions.elementToBeClickable(el)).click();
    }

    public void type(Locator locator, String text) {
        WebElement el = find(locator);
        el.clear();
        el.sendKeys(text);
    }

    public String text(Locator locator) {
        return find(locator).getText().trim();
    }

    public int number(Locator locator) {
        String raw = text(locator).replaceAll("[^0-9-]", "");
        return raw.isBlank() ? 0 : Integer.parseInt(raw);
    }

    public void selectByValue(Locator locator, String value) {
        new Select(find(locator)).selectByValue(value);
    }

    public int count(Locator locator) {
        return findAll(locator).size();
    }
}
