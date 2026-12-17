package com.diskmonitor;

import com.diskmonitor.RuleLoader.Rule;
import com.diskmonitor.RuleLoader.UtilizationRule;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleLoaderTest {

    @Test
    void loadsValidRulesAndDefaultsHysteresisToZero() throws IOException {
        String json = """
                [
                  {"id": "1", "host": "h1", "type": "utilization_pct", "threshold_pct": 85},
                  {"id": "2", "host": "h1", "type": "daily_growth_gb", "min_delta_gb": 40, "streak_days": 2},
                  {"id": "3", "host": "h1", "type": "days_to_full", "lookback_days": 4, "max_days_left": 5},
                  {"id": "4", "host": "h1", "type": "inode_divergence", "min_gap_pct": 25}
                ]
                """;
        List<Rule> rules = RuleLoader.parse(json);
        assertEquals(4, rules.size());
        UtilizationRule util = assertInstanceOf(UtilizationRule.class, rules.get(0));
        assertEquals(BigDecimal.ZERO, util.hysteresisPct());
    }

    @Test
    void rejectsUnknownRuleType() {
        String json = """
                [{"id": "1", "host": "h1", "type": "cpu_pct", "threshold_pct": 90}]
                """;
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(json));
        assertTrue(ex.getMessage().contains("Unknown rule type"));
    }

    @Test
    void rejectsInvalidNumbersAndNonIntegers() {
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(
                "[{\"id\":\"1\",\"host\":\"h1\",\"type\":\"utilization_pct\",\"threshold_pct\":-1}]"));
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(
                "[{\"id\":\"1\",\"host\":\"h1\",\"type\":\"utilization_pct\",\"threshold_pct\":80,\"hysteresis_pct\":85}]"));
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(
                "[{\"id\":\"1\",\"host\":\"h1\",\"type\":\"utilization_pct\",\"threshold_pct\":\"eighty\"}]"));
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(
                "[{\"id\":\"1\",\"host\":\"h1\",\"type\":\"daily_growth_gb\",\"min_delta_gb\":10,\"streak_days\":0}]"));
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(
                "[{\"id\":\"1\",\"host\":\"h1\",\"type\":\"daily_growth_gb\",\"min_delta_gb\":10,\"streak_days\":2.5}]"));
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(
                "[{\"id\":\"1\",\"host\":\"h1\",\"type\":\"days_to_full\",\"lookback_days\":0,\"max_days_left\":5}]"));
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(
                "[{\"id\":\"1\",\"host\":\"h1\",\"type\":\"days_to_full\",\"lookback_days\":4,\"max_days_left\":-1}]"));
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(
                "[{\"id\":\"1\",\"host\":\"h1\",\"type\":\"inode_divergence\",\"min_gap_pct\":-5}]"));
    }

    @Test
    void acceptsBoundaryValuesAndNumericIds() throws IOException {
        String json = """
                [
                  {"id": 10, "host": "h1", "type": "utilization_pct", "threshold_pct": 85, "hysteresis_pct": 85},
                  {"id": "2", "host": "h1", "type": "daily_growth_gb", "min_delta_gb": 0, "streak_days": 1},
                  {"id": "3", "host": "h1", "type": "days_to_full", "lookback_days": 1, "max_days_left": 0},
                  {"id": "4", "host": "h1", "type": "inode_divergence", "min_gap_pct": 0}
                ]
                """;
        List<Rule> rules = RuleLoader.parse(json);
        assertEquals(4, rules.size());
        assertEquals("10", rules.get(0).id());
    }

    @Test
    void rejectsNonArrayJsonInvalidSyntaxAndMissingFields() {
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse("{}"));
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse("not-json"));
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(
                "[{\"host\":\"h1\",\"type\":\"utilization_pct\",\"threshold_pct\":85}]"));
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(
                "[{\"id\":\"1\",\"type\":\"utilization_pct\",\"threshold_pct\":85}]"));
        assertThrows(IllegalArgumentException.class, () -> RuleLoader.parse(
                "[{\"id\":\"1\",\"host\":\"h1\",\"type\":\"utilization_pct\"}]"));
    }
}
