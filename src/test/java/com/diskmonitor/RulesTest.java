package com.diskmonitor;

import com.diskmonitor.CsvLoader.DiskSnapshot;
import com.diskmonitor.RuleLoader.DailyGrowthRule;
import com.diskmonitor.RuleLoader.DaysToFullRule;
import com.diskmonitor.RuleLoader.InodeDivergenceRule;
import com.diskmonitor.RuleLoader.Rule;
import com.diskmonitor.RuleLoader.UtilizationRule;
import com.diskmonitor.Rules.Alert;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RulesTest {

    private static DiskSnapshot snap(String date, String host, String used, String total, String inode) {
        return new DiskSnapshot(
                LocalDate.parse(date),
                host,
                new BigDecimal(used),
                new BigDecimal(total),
                new BigDecimal(inode)
        );
    }

    // --- utilization_pct ---

    @Test
    void utilizationExactBoundaryAndHysteresisRearmStrictlyBelow() {
        // threshold = 85%, hysteresis = 3% -> re-arms only strictly below 82% (i.e. < 82.00%).
        // total = 300: 85% = 255, 82% = 246.
        // Day 1: 254.99 -> 84.9966...% (< 85%, does not fire)
        // Day 2: 255.00 -> exactly 85% (fires!)
        // Day 3: 246.00 -> exactly 82% (NOT strictly below 82%, stays disarmed)
        // Day 4: 260.00 -> 86.67% (still disarmed, does not fire)
        // Day 5: 245.99 -> 81.9966...% (< 82%, re-arms!)
        // Day 6: 255.00 -> exactly 85% (fires again!)
        List<DiskSnapshot> snaps = List.of(
                snap("2026-09-01", "h1", "254.99", "300", "10"),
                snap("2026-09-02", "h1", "255.00", "300", "10"),
                snap("2026-09-03", "h1", "246.00", "300", "10"),
                snap("2026-09-04", "h1", "260.00", "300", "10"),
                snap("2026-09-05", "h1", "245.99", "300", "10"),
                snap("2026-09-06", "h1", "255.00", "300", "10")
        );
        Rule rule = new UtilizationRule("1", "h1", new BigDecimal("85"), new BigDecimal("3"));

        List<Alert> alerts = Rules.evaluate(Map.of("h1", snaps), List.of(rule));
        assertEquals(List.of(
                new Alert(LocalDate.parse("2026-09-02"), "1", "h1", "utilization_pct >= 85%"),
                new Alert(LocalDate.parse("2026-09-06"), "1", "h1", "utilization_pct >= 85%")
        ), alerts);
    }

    @Test
    void utilizationDefaultZeroHysteresisAndUsedGreaterThanTotal() {
        // hysteresis = 0: fires at >= 85%, re-arms only strictly below 85%.
        // Day 1: 1100/1000 = 110% (used > total, fires)
        // Day 2: 850/1000 = 85% (not strictly below 85%, stays disarmed)
        // Day 3: 849.99/1000 = 84.999% (< 85%, re-arms)
        // Day 4: 850/1000 = 85% (fires again)
        List<DiskSnapshot> snaps = List.of(
                snap("2026-09-01", "h1", "1100", "1000", "10"),
                snap("2026-09-02", "h1", "850", "1000", "10"),
                snap("2026-09-03", "h1", "849.99", "1000", "10"),
                snap("2026-09-04", "h1", "850", "1000", "10")
        );
        Rule rule = new UtilizationRule("1", "h1", new BigDecimal("85"), BigDecimal.ZERO);

        List<Alert> alerts = Rules.evaluate(Map.of("h1", snaps), List.of(rule));
        assertEquals(2, alerts.size());
        assertEquals(LocalDate.parse("2026-09-01"), alerts.get(0).date());
        assertEquals(LocalDate.parse("2026-09-04"), alerts.get(1).date());
    }

    // --- daily_growth_gb ---

    @Test
    void dailyGrowthFiresOncePerStreakAndResetsOnMissingDay() {
        // min_delta_gb = 40, streak_days = 2:
        // Sep 01: 100
        // Sep 02: 140 (+40 -> streak 1)
        // Sep 03: 180 (+40 -> streak 2 -> FIRES)
        // Sep 04: 230 (+50 -> streak 3, already fired in streak -> silent)
        // Sep 05: 269.99 (+39.99 < 40 -> streak resets to 0)
        // Sep 06: 310 (+40.01 -> streak 1)
        // (Sep 07 MISSING -> streak resets to 0)
        // Sep 08: 360 (+50 over 2 days, but Sep 07 missing -> streak 0)
        // Sep 09: 400 (+40 -> streak 1)
        // Sep 10: 440 (+40 -> streak 2 -> FIRES again)
        List<DiskSnapshot> snaps = List.of(
                snap("2026-09-01", "h1", "100", "1000", "10"),
                snap("2026-09-02", "h1", "140", "1000", "10"),
                snap("2026-09-03", "h1", "180", "1000", "10"),
                snap("2026-09-04", "h1", "230", "1000", "10"),
                snap("2026-09-05", "h1", "269.99", "1000", "10"),
                snap("2026-09-06", "h1", "310", "1000", "10"),
                snap("2026-09-08", "h1", "360", "1000", "10"),
                snap("2026-09-09", "h1", "400", "1000", "10"),
                snap("2026-09-10", "h1", "440", "1000", "10")
        );
        Rule rule = new DailyGrowthRule("2", "h1", new BigDecimal("40"), 2);

        List<Alert> alerts = Rules.evaluate(Map.of("h1", snaps), List.of(rule));
        assertEquals(List.of(
                new Alert(LocalDate.parse("2026-09-03"), "2", "h1", "daily_growth_gb >= 40GB (2d)"),
                new Alert(LocalDate.parse("2026-09-10"), "2", "h1", "daily_growth_gb >= 40GB (2d)")
        ), alerts);
    }

    // --- days_to_full ---

    @Test
    void daysToFullExactRepeatingDecimalBoundaryAndClearsBeforeRefiring() {
        // lookback_days = 3 (needs 4 readings), max_days_left = 6, total = 100.
        // Reading 0..2: not enough readings yet.
        // Reading 3 (Sep 04): oldest = Sep 01 (79), newest = Sep 04 (86).
        //   calendarDays = 3, deltaUsed = 7 -> avg_daily_growth = 7/3 = 2.3333...
        //   remaining = 100 - 86 = 14 -> days_left = 14 / (7/3) = 6.000... == 6 (FIRES exactly!)
        // Reading 4 (Sep 05): oldest = Sep 02 (80), newest = Sep 05 (90).
        //   deltaUsed = 10, remaining = 10 -> days_left = 3 <= 6 (still active -> silent)
        // Reading 5 (Sep 06): oldest = Sep 03 (85), newest = Sep 06 (86).
        //   deltaUsed = 1, remaining = 14 -> days_left = 42 > 6 (CLEARS!)
        // Reading 6 (Sep 08, missing Sep 07): oldest = Sep 04 (86), newest = Sep 08 (94).
        //   calendarDays = 4, deltaUsed = 8 -> avg = 2/day, remaining = 6 -> days_left = 3 <= 6 (FIRES again!)
        List<DiskSnapshot> snaps = List.of(
                snap("2026-09-01", "h1", "79", "100", "10"),
                snap("2026-09-02", "h1", "80", "100", "10"),
                snap("2026-09-03", "h1", "85", "100", "10"),
                snap("2026-09-04", "h1", "86", "100", "10"),
                snap("2026-09-05", "h1", "90", "100", "10"),
                snap("2026-09-06", "h1", "86", "100", "10"),
                snap("2026-09-08", "h1", "94", "100", "10")
        );
        Rule rule = new DaysToFullRule("3", "h1", 3, new BigDecimal("6"));

        List<Alert> alerts = Rules.evaluate(Map.of("h1", snaps), List.of(rule));
        assertEquals(List.of(
                new Alert(LocalDate.parse("2026-09-04"), "3", "h1", "days_to_full <= 6d (3d)"),
                new Alert(LocalDate.parse("2026-09-08"), "3", "h1", "days_to_full <= 6d (3d)")
        ), alerts);
    }

    @Test
    void daysToFullDoesNotFireOnZeroOrNegativeGrowth() {
        List<DiskSnapshot> snaps = List.of(
                snap("2026-09-01", "h1", "95", "100", "10"),
                snap("2026-09-02", "h1", "95", "100", "10"),
                snap("2026-09-03", "h1", "94", "100", "10")
        );
        Rule rule = new DaysToFullRule("3", "h1", 2, new BigDecimal("5"));
        assertTrue(Rules.evaluate(Map.of("h1", snaps), List.of(rule)).isEmpty());
    }

    // --- inode_divergence ---

    @Test
    void inodeDivergenceNeverFiresFirstComparesAcrossMissingDaysExactBoundary() {
        // min_gap_pct = 25, total = 300:
        // Sep 01 (first): used=100 (33.33%), inode=80 -> gap=46.67 >= 25 (NEVER fires on first!)
        // Sep 02: used=100 (33.33%), inode=70 -> prev was >= 25, still >= 25 (does not fire)
        // Sep 03: used=100 (33.33%), inode=58.33 -> gap = 58.33 - 33.3333... = 24.9966... < 25 (drops below)
        // (Sep 04 missing)
        // Sep 05: used=100 (33.33%), inode=58.34 -> gap = 25.0066... >= 25 (FIRES across missing day!)
        // Sep 06: used=150 (50.00%), inode=74.99 -> gap = 24.99 < 25 (drops below)
        // Sep 07: used=150 (50.00%), inode=75.00 -> gap = 25.00 == 25 (FIRES on exact boundary!)
        List<DiskSnapshot> snaps = List.of(
                snap("2026-09-01", "h1", "100", "300", "80"),
                snap("2026-09-02", "h1", "100", "300", "70"),
                snap("2026-09-03", "h1", "100", "300", "58.33"),
                snap("2026-09-05", "h1", "100", "300", "58.34"),
                snap("2026-09-06", "h1", "150", "300", "74.99"),
                snap("2026-09-07", "h1", "150", "300", "75.00")
        );
        Rule rule = new InodeDivergenceRule("4", "h1", new BigDecimal("25"));

        List<Alert> alerts = Rules.evaluate(Map.of("h1", snaps), List.of(rule));
        assertEquals(List.of(
                new Alert(LocalDate.parse("2026-09-05"), "4", "h1", "inode_divergence >= 25%"),
                new Alert(LocalDate.parse("2026-09-07"), "4", "h1", "inode_divergence >= 25%")
        ), alerts);
    }

    // --- Sorting and Warnings ---

    @Test
    void sortsAlertsByDateThenNumericRuleIdAndWarnsOnMissingHostData() {
        List<DiskSnapshot> snaps = List.of(
                snap("2026-09-01", "h1", "900", "1000", "10")
        );
        List<Rule> rules = List.of(
                new UtilizationRule("10", "h1", new BigDecimal("80"), BigDecimal.ZERO),
                new UtilizationRule("2", "h1", new BigDecimal("80"), BigDecimal.ZERO),
                new UtilizationRule("alpha", "h1", new BigDecimal("80"), BigDecimal.ZERO),
                new UtilizationRule("99", "missing-host", new BigDecimal("80"), BigDecimal.ZERO)
        );
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        List<Alert> alerts = Rules.evaluate(
                Map.of("h1", snaps),
                rules,
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals(List.of("2", "10", "alpha"), alerts.stream().map(Alert::ruleId).toList());
        assertTrue(errBuf.toString(StandardCharsets.UTF_8).contains("missing-host"));
    }

    @Test
    void dailyGrowthStreakOneFiresOncePerStreakAndMissingDayResets() {
        // streak_days = 1, min_delta_gb = 40:
        // Sep 01: 100
        // Sep 02: 140 (+40 -> FIRES)
        // Sep 03: 185 (+45 -> already active in streak -> silent)
        // (Sep 04 missing -> resets streak)
        // Sep 05: 250 (+65 across gap -> ignored because Sep 04 missing)
        // Sep 06: 290 (+40 -> FIRES again)
        List<DiskSnapshot> snaps = List.of(
                snap("2026-09-01", "h1", "100", "1000", "10"),
                snap("2026-09-02", "h1", "140", "1000", "10"),
                snap("2026-09-03", "h1", "185", "1000", "10"),
                snap("2026-09-05", "h1", "250", "1000", "10"),
                snap("2026-09-06", "h1", "290", "1000", "10")
        );
        Rule rule = new DailyGrowthRule("2", "h1", new BigDecimal("40"), 1);

        List<Alert> alerts = Rules.evaluate(Map.of("h1", snaps), List.of(rule));
        assertEquals(List.of(
                new Alert(LocalDate.parse("2026-09-02"), "2", "h1", "daily_growth_gb >= 40GB (1d)"),
                new Alert(LocalDate.parse("2026-09-06"), "2", "h1", "daily_growth_gb >= 40GB (1d)")
        ), alerts);
    }

    @Test
    void daysToFullRequiresLookbackPlusOneReadingsAndAllowsUsedGreaterThanTotal() {
        // lookback_days = 4 requires 5 readings.
        // Only 4 readings -> never fires even though used > total.
        List<DiskSnapshot> fourSnaps = List.of(
                snap("2026-09-01", "h1", "80", "100", "10"),
                snap("2026-09-02", "h1", "90", "100", "10"),
                snap("2026-09-03", "h1", "100", "100", "10"),
                snap("2026-09-04", "h1", "110", "100", "10")
        );
        Rule rule = new DaysToFullRule("3", "h1", 4, new BigDecimal("5"));
        assertTrue(Rules.evaluate(Map.of("h1", fourSnaps), List.of(rule)).isEmpty());

        // 5th reading: used = 120 > total = 100 (remaining = -20), growth > 0 -> days_left <= 5 -> FIRES!
        List<DiskSnapshot> fiveSnaps = List.of(
                snap("2026-09-01", "h1", "80", "100", "10"),
                snap("2026-09-02", "h1", "90", "100", "10"),
                snap("2026-09-03", "h1", "100", "100", "10"),
                snap("2026-09-04", "h1", "110", "100", "10"),
                snap("2026-09-05", "h1", "120", "100", "10")
        );
        List<Alert> alerts = Rules.evaluate(Map.of("h1", fiveSnaps), List.of(rule));
        assertEquals(1, alerts.size());
        assertEquals(LocalDate.parse("2026-09-05"), alerts.get(0).date());
    }
}
