package com.diskmonitor;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads daily disk and inode snapshots from CSV, skipping bad rows with warnings
 * and keeping the last row when duplicate (date, host) entries appear.
 */
public final class CsvLoader {

    public record DiskSnapshot(
            LocalDate date,
            String host,
            BigDecimal usedGb,
            BigDecimal totalGb,
            BigDecimal inodePct
    ) {
    }

    private record DateHostKey(LocalDate date, String host) {
    }

    private CsvLoader() {
    }

    public static Map<String, List<DiskSnapshot>> load(Path path) throws IOException {
        return load(path, System.err);
    }

    public static Map<String, List<DiskSnapshot>> load(Path path, PrintStream err) throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return parse(reader, err);
        }
    }

    public static Map<String, List<DiskSnapshot>> parse(BufferedReader reader, PrintStream err) throws IOException {
        Map<DateHostKey, DiskSnapshot> deduplicated = new LinkedHashMap<>();
        String line;
        int lineNumber = 0;

        boolean checkedHeader = false;
        while ((line = reader.readLine()) != null) {
            lineNumber++;
            if (lineNumber == 1 && line.startsWith("\uFEFF")) {
                line = line.substring(1);
            }
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (!checkedHeader) {
                checkedHeader = true;
                if (isHeader(trimmed)) {
                    continue;
                }
            }

            String[] parts = line.split(",", -1);
            if (parts.length != 5) {
                err.println("Warning: skipping CSV line " + lineNumber + ": expected 5 columns, got " + parts.length);
                continue;
            }

            LocalDate date;
            try {
                date = LocalDate.parse(parts[0].trim());
            } catch (DateTimeParseException e) {
                err.println("Warning: skipping CSV line " + lineNumber + ": invalid date '" + parts[0].trim() + "'");
                continue;
            }

            String host = parts[1].trim();
            if (host.isEmpty()) {
                err.println("Warning: skipping CSV line " + lineNumber + ": blank host");
                continue;
            }

            BigDecimal usedGb = parseDecimal(parts[2].trim(), "used_gb", lineNumber, err);
            BigDecimal totalGb = parseDecimal(parts[3].trim(), "total_gb", lineNumber, err);
            BigDecimal inodePct = parseDecimal(parts[4].trim(), "inode_pct", lineNumber, err);
            if (usedGb == null || totalGb == null || inodePct == null) {
                continue;
            }

            if (totalGb.compareTo(BigDecimal.ZERO) <= 0) {
                err.println("Warning: skipping CSV line " + lineNumber + ": total_gb must be > 0");
                continue;
            }
            if (usedGb.compareTo(BigDecimal.ZERO) < 0) {
                err.println("Warning: skipping CSV line " + lineNumber + ": used_gb must be >= 0");
                continue;
            }
            if (inodePct.compareTo(BigDecimal.ZERO) < 0) {
                err.println("Warning: skipping CSV line " + lineNumber + ": inode_pct must be >= 0");
                continue;
            }

            DateHostKey key = new DateHostKey(date, host);
            if (deduplicated.containsKey(key)) {
                err.println("Warning: duplicate snapshot for (" + date + ", " + host
                        + ") at line " + lineNumber + "; keeping last row");
            }
            deduplicated.put(key, new DiskSnapshot(date, host, usedGb, totalGb, inodePct));
        }

        Map<String, List<DiskSnapshot>> byHost = new LinkedHashMap<>();
        for (DiskSnapshot snapshot : deduplicated.values()) {
            byHost.computeIfAbsent(snapshot.host(), k -> new ArrayList<>()).add(snapshot);
        }
        for (List<DiskSnapshot> snapshots : byHost.values()) {
            snapshots.sort(Comparator.comparing(DiskSnapshot::date));
        }
        return byHost;
    }

    private static boolean isHeader(String trimmedLine) {
        String normalized = trimmedLine.replaceAll("\\s+", "").toLowerCase();
        return normalized.equals("date,host,used_gb,total_gb,inode_pct");
    }

    private static BigDecimal parseDecimal(String raw, String column, int lineNumber, PrintStream err) {
        if (raw.isEmpty()) {
            err.println("Warning: skipping CSV line " + lineNumber + ": missing " + column);
            return null;
        }
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException e) {
            err.println("Warning: skipping CSV line " + lineNumber + ": invalid " + column + " '" + raw + "'");
            return null;
        }
    }
}
