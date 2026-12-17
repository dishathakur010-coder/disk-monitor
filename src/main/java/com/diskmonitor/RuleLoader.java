package com.diskmonitor;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads and validates capacity rules from a JSON array using Jackson.
 */
public final class RuleLoader {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public sealed interface Rule permits UtilizationRule, DailyGrowthRule, DaysToFullRule, InodeDivergenceRule {
        String id();

        String host();
    }

    public record UtilizationRule(
            String id,
            String host,
            BigDecimal thresholdPct,
            BigDecimal hysteresisPct
    ) implements Rule {
    }

    public record DailyGrowthRule(
            String id,
            String host,
            BigDecimal minDeltaGb,
            int streakDays
    ) implements Rule {
    }

    public record DaysToFullRule(
            String id,
            String host,
            int lookbackDays,
            BigDecimal maxDaysLeft
    ) implements Rule {
    }

    public record InodeDivergenceRule(
            String id,
            String host,
            BigDecimal minGapPct
    ) implements Rule {
    }

    private RuleLoader() {
    }

    public static List<Rule> load(Path path) throws IOException {
        String json = Files.readString(path, StandardCharsets.UTF_8);
        return parse(json);
    }

    public static List<Rule> parse(String json) throws IOException {
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid JSON in rules file: " + e.getOriginalMessage(), e);
        }
        if (root == null || !root.isArray()) {
            throw new IllegalArgumentException("Rules JSON must be an array");
        }

        List<Rule> rules = new ArrayList<>();
        for (int i = 0; i < root.size(); i++) {
            JsonNode node = root.get(i);
            if (!node.isObject()) {
                throw new IllegalArgumentException("Rule at index " + i + " must be a JSON object");
            }
            rules.add(parseRule(node, i));
        }
        return rules;
    }

    private static Rule parseRule(JsonNode node, int index) {
        String id = requireId(node, index);
        String host = requireText(node, "host", id);
        String type = requireText(node, "type", id);

        return switch (type) {
            case "utilization_pct" -> {
                BigDecimal threshold = requireDecimal(node, "threshold_pct", id);
                if (threshold.compareTo(BigDecimal.ZERO) < 0) {
                    throw new IllegalArgumentException("Rule " + id + ": threshold_pct must be >= 0");
                }
                BigDecimal hysteresis = optionalDecimal(node, "hysteresis_pct", BigDecimal.ZERO, id);
                if (hysteresis.compareTo(BigDecimal.ZERO) < 0 || hysteresis.compareTo(threshold) > 0) {
                    throw new IllegalArgumentException(
                            "Rule " + id + ": hysteresis_pct must be between 0 and threshold_pct");
                }
                yield new UtilizationRule(id, host, threshold, hysteresis);
            }
            case "daily_growth_gb" -> {
                BigDecimal minDelta = requireDecimal(node, "min_delta_gb", id);
                if (minDelta.compareTo(BigDecimal.ZERO) < 0) {
                    throw new IllegalArgumentException("Rule " + id + ": min_delta_gb must be >= 0");
                }
                int streakDays = requirePositiveInt(node, "streak_days", id);
                yield new DailyGrowthRule(id, host, minDelta, streakDays);
            }
            case "days_to_full" -> {
                int lookbackDays = requirePositiveInt(node, "lookback_days", id);
                BigDecimal maxDaysLeft = requireDecimal(node, "max_days_left", id);
                if (maxDaysLeft.compareTo(BigDecimal.ZERO) < 0) {
                    throw new IllegalArgumentException("Rule " + id + ": max_days_left must be >= 0");
                }
                yield new DaysToFullRule(id, host, lookbackDays, maxDaysLeft);
            }
            case "inode_divergence" -> {
                BigDecimal minGap = requireDecimal(node, "min_gap_pct", id);
                if (minGap.compareTo(BigDecimal.ZERO) < 0) {
                    throw new IllegalArgumentException("Rule " + id + ": min_gap_pct must be >= 0");
                }
                yield new InodeDivergenceRule(id, host, minGap);
            }
            default -> throw new IllegalArgumentException("Unknown rule type '" + type + "' for rule " + id);
        };
    }

    private static String requireId(JsonNode node, int index) {
        JsonNode idNode = node.get("id");
        if (idNode == null || idNode.isNull() || (!idNode.isTextual() && !idNode.isIntegralNumber())) {
            throw new IllegalArgumentException("Rule at index " + index + ": missing or invalid 'id'");
        }
        String id = idNode.asText().trim();
        if (id.isEmpty()) {
            throw new IllegalArgumentException("Rule at index " + index + ": 'id' must not be blank");
        }
        return id;
    }

    private static String requireText(JsonNode node, String field, String ruleId) {
        JsonNode fieldNode = node.get(field);
        if (fieldNode == null || !fieldNode.isTextual() || fieldNode.asText().trim().isEmpty()) {
            throw new IllegalArgumentException("Rule " + ruleId + ": missing or blank '" + field + "'");
        }
        return fieldNode.asText().trim();
    }

    private static BigDecimal requireDecimal(JsonNode node, String field, String ruleId) {
        JsonNode fieldNode = node.get(field);
        if (fieldNode == null || !fieldNode.isNumber()) {
            throw new IllegalArgumentException("Rule " + ruleId + ": missing or invalid number for '" + field + "'");
        }
        return fieldNode.decimalValue();
    }

    private static BigDecimal optionalDecimal(JsonNode node, String field, BigDecimal defaultValue, String ruleId) {
        if (!node.has(field)) {
            return defaultValue;
        }
        return requireDecimal(node, field, ruleId);
    }

    private static int requirePositiveInt(JsonNode node, String field, String ruleId) {
        BigDecimal value = requireDecimal(node, field, ruleId);
        BigDecimal stripped = value.stripTrailingZeros();
        if (stripped.scale() > 0) {
            throw new IllegalArgumentException("Rule " + ruleId + ": '" + field + "' must be an integer");
        }
        int intValue;
        try {
            intValue = stripped.intValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Rule " + ruleId + ": '" + field + "' is out of integer range");
        }
        if (intValue < 1) {
            throw new IllegalArgumentException("Rule " + ruleId + ": '" + field + "' must be >= 1");
        }
        return intValue;
    }
}
