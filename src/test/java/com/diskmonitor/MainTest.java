package com.diskmonitor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainTest {

    @Test
    void runsSampleFilesFromBrief() {
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        int code = Main.run(
                new String[]{"disk_usage.csv", "rules.json"},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals(0, code);
        assertEquals(
                "2026-09-03 1 db-prod-01 utilization_pct >= 85%" + System.lineSeparator(),
                outBuf.toString(StandardCharsets.UTF_8)
        );
        assertEquals("", errBuf.toString(StandardCharsets.UTF_8));
    }

    @Test
    void reproducesAllFourBriefOutputFormatsInOrder(@TempDir Path tempDir) throws IOException {
        Path csv = tempDir.resolve("full.csv");
        Files.writeString(csv, """
                date,host,used_gb,total_gb,inode_pct
                2026-09-01,db-prod-01,740,1000,62.0
                2026-09-02,db-prod-01,790,1000,64.0
                2026-09-03,db-prod-01,865,1000,66.5
                2026-09-04,db-prod-01,850,1000,67.0
                2026-09-05,db-prod-01,840,1000,68.0
                2026-09-06,db-prod-01,910,1000,69.0
                2026-09-01,app-node-02,310,500,78.5
                2026-09-03,app-node-02,310,500,78.5
                2026-09-04,app-node-02,350,500,80.0
                2026-09-05,app-node-02,390,500,82.0
                2026-09-08,app-node-02,350,500,96.0
                """);

        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        int code = Main.run(
                new String[]{csv.toString(), "rules.json"},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals(0, code);
        String expected = String.join(System.lineSeparator(),
                "2026-09-03 1 db-prod-01 utilization_pct >= 85%",
                "2026-09-05 2 app-node-02 daily_growth_gb >= 40GB (2d)",
                "2026-09-06 3 db-prod-01 days_to_full <= 5d (4d)",
                "2026-09-08 4 app-node-02 inode_divergence >= 25%"
        ) + System.lineSeparator();
        assertEquals(expected, outBuf.toString(StandardCharsets.UTF_8));
    }

    @Test
    void returnsNonZeroExitCodeOnInvalidRules(@TempDir Path tempDir) throws IOException {
        Path badRules = tempDir.resolve("bad_rules.json");
        Files.writeString(badRules, """
                [{"id": "1", "host": "db-prod-01", "type": "unknown_rule"}]
                """);

        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        int code = Main.run(
                new String[]{"disk_usage.csv", badRules.toString()},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals(1, code);
        assertTrue(errBuf.toString(StandardCharsets.UTF_8).contains("Unknown rule type"));
    }

    @Test
    void returnsNonZeroOnBadArgsOrMissingFilesAndZeroOnEmptyRules(@TempDir Path tempDir) throws IOException {
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

        int badArgs = Main.run(
                new String[]{"only-one-arg"},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );
        assertEquals(1, badArgs);

        int missingFile = Main.run(
                new String[]{tempDir.resolve("missing.csv").toString(), "rules.json"},
                new PrintStream(outBuf, true, StandardCharsets.UTF_8),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );
        assertEquals(1, missingFile);

        Path emptyRules = tempDir.resolve("empty_rules.json");
        Files.writeString(emptyRules, "[]");
        ByteArrayOutputStream emptyOut = new ByteArrayOutputStream();
        ByteArrayOutputStream emptyErr = new ByteArrayOutputStream();
        int emptyCode = Main.run(
                new String[]{"disk_usage.csv", emptyRules.toString()},
                new PrintStream(emptyOut, true, StandardCharsets.UTF_8),
                new PrintStream(emptyErr, true, StandardCharsets.UTF_8)
        );
        assertEquals(0, emptyCode);
        assertEquals("", emptyOut.toString(StandardCharsets.UTF_8));
    }
}
