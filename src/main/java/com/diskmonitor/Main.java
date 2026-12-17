package com.diskmonitor;

import com.diskmonitor.CsvLoader.DiskSnapshot;
import com.diskmonitor.RuleLoader.Rule;
import com.diskmonitor.Rules.Alert;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * CLI entry point: reads disk usage CSV and rules JSON, evaluates alerts, and prints them.
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        int exitCode = run(args, System.out, System.err);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    public static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length != 2) {
            err.println("Usage: disk-monitor <disk_usage.csv> <rules.json>");
            return 1;
        }

        Path csvPath = Path.of(args[0]);
        Path rulesPath = Path.of(args[1]);

        if (!Files.isRegularFile(csvPath)) {
            err.println("Error: CSV file not found: " + csvPath);
            return 1;
        }
        if (!Files.isRegularFile(rulesPath)) {
            err.println("Error: Rules file not found: " + rulesPath);
            return 1;
        }

        try {
            Map<String, List<DiskSnapshot>> dataByHost = CsvLoader.load(csvPath, err);
            List<Rule> rules = RuleLoader.load(rulesPath);
            List<Alert> alerts = Rules.evaluate(dataByHost, rules, err);
            for (Alert alert : alerts) {
                out.println(alert.format());
            }
            return 0;
        } catch (IllegalArgumentException | IOException e) {
            err.println("Error: " + e.getMessage());
            return 1;
        }
    }
}
