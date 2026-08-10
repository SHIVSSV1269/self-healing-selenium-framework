package com.gocomet.sdet.healing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.qameta.allure.Allure;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The audit trail. Healing is only defensible because of this class.
 *
 * <p>A framework that quietly repairs itself and reports green is worse than one that
 * fails, because it converts a visible problem into an invisible one. So every heal is
 * loud: a console line, a JSON record in {@code target/heal-report.json}, and an Allure
 * step with the before/after selectors, the model's reasoning and a screenshot of the
 * element it landed on.
 *
 * <p>The test passes — the team is unblocked — but a human still gets to decide whether
 * the rename was intentional.
 */
public final class HealLog {

    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final List<HealRecord> RECORDS = Collections.synchronizedList(new ArrayList<>());

    private HealLog() {
    }

    public static void record(HealRecord record, WebDriver driver) {
        RECORDS.add(record);
        System.out.println("  [heal] " + record.toLogLine());

        try {
            Allure.step("HEALED  " + record.locatorName()
                    + "  " + record.originalLocator()
                    + "  ->  " + record.healedStrategy() + "=" + record.healedValue()
                    + "  (" + record.tier() + ", confidence " + String.format("%.2f", record.confidence()) + ")");

            Allure.addAttachment(
                    "heal: " + record.locatorName(),
                    "application/json",
                    MAPPER.writeValueAsString(record),
                    ".json");

            if (driver instanceof TakesScreenshot shooter) {
                byte[] png = shooter.getScreenshotAs(OutputType.BYTES);
                Allure.getLifecycle().addAttachment(
                        "page after healing " + record.locatorName(), "image/png", "png", png);
            }
        } catch (Exception e) {
            // Reporting must never be the thing that fails a run.
            System.err.println("[healing] could not attach heal evidence: " + e.getMessage());
        }
    }

    public static List<HealRecord> all() {
        synchronized (RECORDS) {
            return List.copyOf(RECORDS);
        }
    }

    public static int count() {
        return RECORDS.size();
    }

    /** Written at suite end so CI can publish it as an artifact or gate on the heal count. */
    public static void writeReport() {
        Path out = Paths.get("target", "heal-report.json");
        try {
            Files.createDirectories(out.getParent());
            MAPPER.writeValue(out.toFile(), all());
            System.out.println("[healing] wrote " + count() + " heal record(s) to " + out.toAbsolutePath());
        } catch (IOException e) {
            System.err.println("[healing] could not write heal report: " + e.getMessage());
        }
    }
}
