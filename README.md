# Server Disk Capacity Monitor

Plain Java 17 + Maven CLI tool (`CsvLoader`, `RuleLoader`, `Rules`, `Main`) using Jackson for JSON parsing and JUnit 5 for tests.

## How to Run

Requires Java 17 and Maven 3.8+. Run from the repository root with one command:

The first run needs internet to download libraries.

```bash
mvn -q compile exec:java "-Dexec.args=disk_usage.csv rules.json"
```

Run the test suite:

```bash
mvn test
```

## Design & Edge-Case Decisions

- **Exact comparisons (`BigDecimal`)**: Thresholds are cross-multiplied (`used_gb * 100 >= threshold_pct * total_gb`, `remaining_gb * calendar_days <= max_days_left * delta_used`, `inode_pct * total_gb - used_gb * 100 >= min_gap_pct * total_gb`) so repeating decimals never cause rounding errors.
- **`utilization_pct`**: Fires when `>= threshold_pct`; re-arms only when strictly below `threshold_pct - hysteresis_pct` (default `0`).
- **`daily_growth_gb`**: Fires once per streak of `streak_days` consecutive calendar days with daily delta `>= min_delta_gb`; any missing calendar day resets the streak.
- **`days_to_full`**: Uses the last `lookback_days + 1` readings with `growth = (newest - oldest) / calendar_days_between`; fires once until growth `<= 0` or `days_left > max_days_left`.
- **`inode_divergence`**: Compares against the previous reading (even across missing days); never fires on the first reading.
- **Messy data**: Duplicate `(date, host)` rows keep the last row with a `stderr` warning; malformed/negative/`total_gb <= 0` CSV rows skip with a `stderr` warning (`used_gb > total_gb` is allowed); rule hosts with no data emit a `stderr` warning; unknown rule types or invalid numbers exit non-zero. Output is sorted by date, then numeric rule id (lexicographic fallback).


## How I used AI
Claude: to understand the rules with examples, choose Java,
draft prompts and debug the build. Antigravity: to write the
code and tests. Full Antigravity prompts: PROMPTS.md.

Prompts in brief:
1. Teach me the brief step by step (CSV, then each rule).
2. List unclear points and messy-data cases, with options.
3. Build the project with my chosen rules and add tests.


## What the AI got wrong, and what I changed
- It used a Java 21 switch feature in a Java 17 project.
  The build failed on mvn test; it was rewritten for Java 17.
- It suggested restarting history after a missing day for
  days_to_full and inode_divergence, which could delay or miss
  alerts. I changed both to work across the gap.


## Known limitations
- Quoted CSV values ("db-prod-01") are not supported.
- CSV columns must be in the order shown in the brief.
- inode_pct above 100 is not rejected.
