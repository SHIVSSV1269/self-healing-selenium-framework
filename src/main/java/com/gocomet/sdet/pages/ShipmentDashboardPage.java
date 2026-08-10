package com.gocomet.sdet.pages;

import com.gocomet.sdet.core.Ui;
import com.gocomet.sdet.healing.Locator;
import io.qameta.allure.Step;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;

import java.util.List;

/**
 * Page object for the FreightDesk shipment dashboard.
 *
 * <p><b>Every locator below is written against the v1 build.</b> Nothing here is ever
 * updated for v2 — that is the entire point of the exercise. When the suite runs against
 * the refactored build, these locators stop resolving and the healing engine recovers
 * them from their fingerprints.
 *
 * <p>Note there is no healing-specific code in this class. The logical names in each
 * {@link Locator} are the only concession, and they double as documentation.
 */
public final class ShipmentDashboardPage {

    // --- v1 locators. Deliberately never updated. -------------------------
    static final Locator SEARCH_INPUT =
            new Locator("shipment-search-input", By.id("shipment-search"));
    static final Locator STATUS_FILTER =
            new Locator("shipment-status-filter", By.id("status-filter"));
    static final Locator TRACK_BUTTON =
            new Locator("track-button", By.id("search-btn"));
    static final Locator ADD_SHIPMENT_BUTTON =
            new Locator("add-shipment-button", By.id("add-shipment-btn"));
    static final Locator SHIPMENT_ROWS =
            new Locator("shipment-rows", By.cssSelector(".shipment-row"));
    static final Locator RESULT_COUNT =
            new Locator("visible-result-count", By.id("result-count"));
    static final Locator TOTAL_SHIPMENTS =
            new Locator("total-shipments-metric", By.id("total-shipments"));

    private final Ui ui;

    public ShipmentDashboardPage(Ui ui) {
        this.ui = ui;
    }

    @Step("Search shipments for \"{query}\"")
    public ShipmentDashboardPage searchFor(String query) {
        ui.type(SEARCH_INPUT, query);
        ui.click(TRACK_BUTTON);
        return this;
    }

    @Step("Filter shipments by status \"{status}\"")
    public ShipmentDashboardPage filterByStatus(String status) {
        ui.selectByValue(STATUS_FILTER, status);
        return this;
    }

    @Step("Add a new shipment")
    public ShipmentDashboardPage addShipment() {
        ui.click(ADD_SHIPMENT_BUTTON);
        return this;
    }

    @Step("Read the number of shipment rows on screen")
    public int visibleRowCount() {
        return ui.count(SHIPMENT_ROWS);
    }

    @Step("Read the result counter")
    public int reportedResultCount() {
        return ui.number(RESULT_COUNT);
    }

    @Step("Read the total shipments metric")
    public int totalShipments() {
        return ui.number(TOTAL_SHIPMENTS);
    }

    @Step("Read container numbers from the grid")
    public List<String> visibleContainers() {
        return ui.findAll(SHIPMENT_ROWS).stream()
                .map(row -> row.findElement(By.cssSelector("td")).getText().trim())
                .toList();
    }

    @Step("Read statuses from the grid")
    public List<String> visibleStatuses() {
        return ui.findAll(SHIPMENT_ROWS).stream()
                .map(row -> {
                    List<WebElement> cells = row.findElements(By.cssSelector("td"));
                    return cells.get(cells.size() - 1).getText().trim();
                })
                .toList();
    }
}
