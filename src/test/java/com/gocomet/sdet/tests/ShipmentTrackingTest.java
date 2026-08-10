package com.gocomet.sdet.tests;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.annotations.Test;

import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

/**
 * Functional regression pack for the shipment dashboard.
 *
 * <p>Read these as ordinary Selenium tests, because that is exactly what they are —
 * no retries, no healing hooks, no awareness that the framework underneath them can
 * repair a locator. They are written once, against v1, and never touched again.
 *
 * <p>Run them with {@code -Dapp.version=v2} and every locator they depend on has been
 * renamed. They should still pass, and the run should say loudly which selectors moved.
 */
@Epic("Shipment Operations")
@Feature("Shipment tracking dashboard")
public class ShipmentTrackingTest extends BaseTest {

    @Test(description = "The grid lists every shipment on first load")
    @Story("Dashboard load")
    @Severity(SeverityLevel.BLOCKER)
    public void showsAllShipmentsOnLoad() {
        assertEquals(dashboard().visibleRowCount(), 6, "expected all six shipments on first load");
        assertEquals(dashboard().totalShipments(), 6, "total shipments metric should agree with the grid");
    }

    @Test(description = "Filtering by status narrows the grid to matching shipments")
    @Story("Status filtering")
    @Severity(SeverityLevel.CRITICAL)
    public void filtersByDeliveredStatus() {
        dashboard().filterByStatus("delivered").searchFor("");

        assertEquals(dashboard().visibleRowCount(), 2, "two shipments are delivered");
        assertTrue(dashboard().visibleStatuses().stream().allMatch(s -> s.equalsIgnoreCase("Delivered")),
                "every visible row should be Delivered, got: " + dashboard().visibleStatuses());
    }

    @Test(description = "Searching by container number returns the single matching shipment")
    @Story("Container search")
    @Severity(SeverityLevel.CRITICAL)
    public void findsShipmentByContainerNumber() {
        dashboard().searchFor("MSKU7391045");

        List<String> containers = dashboard().visibleContainers();
        assertEquals(containers.size(), 1, "exactly one container should match");
        assertEquals(containers.get(0), "MSKU7391045");
    }

    @Test(description = "Search matches on carrier as well as container")
    @Story("Container search")
    @Severity(SeverityLevel.NORMAL)
    public void findsShipmentsByCarrier() {
        dashboard().searchFor("Hapag");

        assertEquals(dashboard().visibleRowCount(), 1, "one shipment is carried by Hapag-Lloyd");
        assertEquals(dashboard().visibleContainers().get(0), "HLXU2288311");
    }

    @Test(description = "The result counter stays consistent with the rows actually rendered")
    @Story("Dashboard load")
    @Severity(SeverityLevel.NORMAL)
    public void resultCounterMatchesRenderedRows() {
        dashboard().filterByStatus("in-transit").searchFor("");

        assertEquals(dashboard().reportedResultCount(), dashboard().visibleRowCount(),
                "the 'showing N of 6' counter disagrees with the number of rows rendered");
    }

    @Test(description = "Adding a shipment increments the total metric and the grid")
    @Story("Shipment creation")
    @Severity(SeverityLevel.CRITICAL)
    public void addingShipmentIncrementsTotals() {
        int before = dashboard().totalShipments();

        dashboard().addShipment();

        assertEquals(dashboard().totalShipments(), before + 1, "total metric should increment");
        assertEquals(dashboard().visibleRowCount(), before + 1, "the new shipment should appear in the grid");
    }
}
