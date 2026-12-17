package com.diskmonitor;

import com.diskmonitor.CsvLoader.DiskSnapshot;
import com.diskmonitor.RuleLoader.DailyGrowthRule;
import com.diskmonitor.RuleLoader.DaysToFullRule;
import com.diskmonitor.RuleLoader.InodeDivergenceRule;
import com.diskmonitor.RuleLoader.Rule;
import com.diskmonitor.RuleLoader.UtilizationRule;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Evaluates capacity exhaustion rules against sorted daily snapshots using exact arithmetic.
 */
public final class Rules {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public record Alert(LocalDate date, String ruleId, String host, String message) {
        public String format() {
            return date + " " + ruleId + " " + host + " " + message;
        }
    }

    public static final Comparator<Alert> ALERT_COMPARATOR = Comparator
            .comparing(Alert::date)
            .thenComparing(Alert::ruleId, Rules::compareRuleIds);

    private Rules() {
    }

    public static List<Alert> evaluate(Map<String, List<DiskSnapshot>> dataByHost, List<Rule> rules) {
        return evaluate(dataByHost, rules, System.err);
    }

    public static List<Alert> evaluate(
            Map<String, List<DiskSnapshot>> dataByHost,
            List<Rule> rules,
            PrintStream err
    ) {
        List<Alert> alerts = new ArrayList<>();
        for (Rule rule : rules) {
            List<DiskSnapshot> rawSnapshots = dataByHost.get(rule.host());
            if (rawSnapshots == null || rawSnapshots.isEmpty()) {
                err.println("Warning: no data found for host '" + rule.host() + "' (rule " + rule.id() + ")");
                continue;
            }
            List<DiskSnapshot> snapshots = rawSnapshots.stream()
                    .sorted(Comparator.comparing(DiskSnapshot::date))
                    .toList();

            if (rule instanceof UtilizationRule r) {
                evaluateUtilization(r, snapshots, alerts);
            } else if (rule instanceof DailyGrowthRule r) {
                evaluateDailyGrowth(r, snapshots, alerts);
            } else if (rule instanceof DaysToFullRule r) {
                evaluateDaysToFull(r, snapshots, alerts);
            } else if (rule instanceof InodeDivergenceRule r) {
                evaluateInodeDivergence(r, snapshots, alerts);
            } else {
                throw new IllegalStateException("Unsupported rule type: " + rule.getClass().getName());
            }
        }
        alerts.sort(ALERT_COMPARATOR);
        return alerts;
    }

    /**
     * Exact check for (used_gb / total_gb * 100) >= threshold_pct:
     *   used_gb * 100 >= threshold_pct * total_gb
     * Re-arms only strictly below (threshold_pct - hysteresis_pct):
     *   used_gb * 100 < (threshold_pct - hysteresis_pct) * total_gb
     */
    private static void evaluateUtilization(
            UtilizationRule rule,
            List<DiskSnapshot> snapshots,
            List<Alert> alerts
    ) {
        boolean armed = true;
        BigDecimal rearmLevel = rule.thresholdPct().subtract(rule.hysteresisPct());
        String message = "utilization_pct >= " + formatNumber(rule.thresholdPct()) + "%";

        for (DiskSnapshot snap : snapshots) {
            BigDecimal usedTimes100 = snap.usedGb().multiply(HUNDRED);
            if (armed) {
                BigDecimal fireLimit = rule.thresholdPct().multiply(snap.totalGb());
                if (usedTimes100.compareTo(fireLimit) >= 0) {
                    alerts.add(new Alert(snap.date(), rule.id(), rule.host(), message));
                    armed = false;
                }
            } else {
                BigDecimal rearmLimit = rearmLevel.multiply(snap.totalGb());
                if (usedTimes100.compareTo(rearmLimit) < 0) {
                    armed = true;
                }
            }
        }
    }

    /**
     * Fires once per streak of streak_days consecutive calendar days with
     * (today.used_gb - yesterday.used_gb) >= min_delta_gb. Any missing calendar day resets the streak.
     */
    private static void evaluateDailyGrowth(
            DailyGrowthRule rule,
            List<DiskSnapshot> snapshots,
            List<Alert> alerts
    ) {
        int streak = 0;
        boolean firedInStreak = false;
        String message = "daily_growth_gb >= " + formatNumber(rule.minDeltaGb())
                + "GB (" + rule.streakDays() + "d)";

        for (int i = 1; i < snapshots.size(); i++) {
            DiskSnapshot prev = snapshots.get(i - 1);
            DiskSnapshot curr = snapshots.get(i);

            if (!prev.date().plusDays(1).equals(curr.date())) {
                streak = 0;
                firedInStreak = false;
                continue;
            }

            BigDecimal dailyIncrease = curr.usedGb().subtract(prev.usedGb());
            if (dailyIncrease.compareTo(rule.minDeltaGb()) >= 0) {
                streak++;
                if (streak >= rule.streakDays() && !firedInStreak) {
                    alerts.add(new Alert(curr.date(), rule.id(), rule.host(), message));
                    firedInStreak = true;
                }
            } else {
                streak = 0;
                firedInStreak = false;
            }
        }
    }

    /**
     * Uses the last (lookback_days + 1) readings:
     *   avg_daily_growth = (newest.used_gb - oldest.used_gb) / calendar_days_between
     * Exact check when deltaUsed > 0:
     *   (remaining_gb / (deltaUsed / calendarDays)) <= max_days_left
     *   <=> remaining_gb * calendarDays <= max_days_left * deltaUsed
     * Fires once until condition clears (growth <= 0 or days_left > max_days_left).
     */
    private static void evaluateDaysToFull(
            DaysToFullRule rule,
            List<DiskSnapshot> snapshots,
            List<Alert> alerts
    ) {
        int lookback = rule.lookbackDays();
        boolean active = false;
        String message = "days_to_full <= " + formatNumber(rule.maxDaysLeft())
                + "d (" + lookback + "d)";

        for (int i = lookback; i < snapshots.size(); i++) {
            DiskSnapshot oldest = snapshots.get(i - lookback);
            DiskSnapshot newest = snapshots.get(i);

            BigDecimal deltaUsed = newest.usedGb().subtract(oldest.usedGb());
            if (deltaUsed.compareTo(BigDecimal.ZERO) <= 0) {
                active = false;
                continue;
            }

            long calendarDays = ChronoUnit.DAYS.between(oldest.date(), newest.date());
            BigDecimal remainingGb = newest.totalGb().subtract(newest.usedGb());
            BigDecimal lhs = remainingGb.multiply(BigDecimal.valueOf(calendarDays));
            BigDecimal rhs = rule.maxDaysLeft().multiply(deltaUsed);

            if (lhs.compareTo(rhs) <= 0) {
                if (!active) {
                    alerts.add(new Alert(newest.date(), rule.id(), rule.host(), message));
                    active = true;
                }
            } else {
                active = false;
            }
        }
    }

    /**
     * Compares with the immediately preceding reading (even across missing days). Never fires on the first reading.
     * Exact check for (inode_pct - used_gb / total_gb * 100) >= min_gap_pct:
     *   inode_pct * total_gb - used_gb * 100 >= min_gap_pct * total_gb
     */
    private static void evaluateInodeDivergence(
            InodeDivergenceRule rule,
            List<DiskSnapshot> snapshots,
            List<Alert> alerts
    ) {
        boolean prevAboveOrEqual = isGapAboveOrEqual(snapshots.get(0), rule.minGapPct());
        String message = "inode_divergence >= " + formatNumber(rule.minGapPct()) + "%";

        for (int i = 1; i < snapshots.size(); i++) {
            DiskSnapshot curr = snapshots.get(i);
            boolean currAboveOrEqual = isGapAboveOrEqual(curr, rule.minGapPct());
            if (currAboveOrEqual && !prevAboveOrEqual) {
                alerts.add(new Alert(curr.date(), rule.id(), rule.host(), message));
            }
            prevAboveOrEqual = currAboveOrEqual;
        }
    }

    private static boolean isGapAboveOrEqual(DiskSnapshot snap, BigDecimal minGapPct) {
        BigDecimal gapTimesTotal = snap.inodePct().multiply(snap.totalGb())
                .subtract(snap.usedGb().multiply(HUNDRED));
        BigDecimal minGapTimesTotal = minGapPct.multiply(snap.totalGb());
        return gapTimesTotal.compareTo(minGapTimesTotal) >= 0;
    }

    static int compareRuleIds(String a, String b) {
        BigInteger numA = tryParseInteger(a);
        BigInteger numB = tryParseInteger(b);
        if (numA != null && numB != null) {
            return numA.compareTo(numB);
        }
        if (numA != null) {
            return -1;
        }
        if (numB != null) {
            return 1;
        }
        return a.compareTo(b);
    }

    private static BigInteger tryParseInteger(String s) {
        if (s == null || !s.matches("-?\\d+")) {
            return null;
        }
        return new BigInteger(s);
    }

    private static String formatNumber(BigDecimal value) {
        if (value.compareTo(BigDecimal.ZERO) == 0) {
            return "0";
        }
        return value.stripTrailingZeros().toPlainString();
    }
}
