# Prompts

## Prompt 1

Read the attached brief. Don't write any code yet.

We'll use plain Java 17 (no Spring Boot), Maven with the Maven wrapper, Jackson for JSON and JUnit 5 for tests. Keep it to CsvLoader, RuleLoader, Rules, Main and tests. I know basic Java and Spring Boot, so keep it simple.

List every unclear point and messy-data case in simple English, with your suggested choice for each. Check whether the sample output can really be produced from the sample input.

Create PROMPTS.md and add each of my prompts to it word for word, including this one.

## Prompt 2

i ddint understood what u explained

## Prompt 3

I accept your choices except these:
- Point 3: days_to_full uses the last lookback_days + 1 readings. Don't reset on a missing day. Average growth = (newest used - oldest used) / calendar days between them.
- Point 5: inode_divergence compares with the previous reading, even if days are missing. It still doesn't fire on the first reading.
- In the output, (Nd) is streak_days for daily_growth_gb and lookback_days for days_to_full.
- Use BigDecimal for threshold comparisons.
- Warn on stderr if a rule's host has no data.

Now write only the JUnit 5 tests, including exact-boundary cases. Above each test, add a comment showing the hand calculation in simple English. Add the minimum empty classes needed to compile. No rule logic yet.

## Prompt 4

Read the attached brief. Teach me while we build it: plain Java 17, Maven, Jackson, JUnit 5.

Rules:
- One small step at a time, in simple English.
- Explain every new term and variable with an example from a CSV row.
- Before changing any file, say what and why, then wait for my OK.
- For decisions, give me options and let me choose.
- Let me write some parts myself. Give hints first.
- Nothing is approved yet, even if other files in this folder suggest it.
- Keep adding my prompts word for word to PROMPTS.md, after the existing ones.

Step 1: explain the CSV file and its columns. No code.

## Prompt 5

no and explain hysteresis pct again i didnt understood it

## Prompt 6

i didint understood

## Prompt 7

You may log my prompts in PROMPTS.md without asking. Still ask before changing any other file.

## Prompt 8

I have 2 hours. This replaces the teaching and ask-first rules: build the whole project now, then explain.
Plain Java 17, Maven wrapper, Jackson, JUnit 5. CsvLoader, RuleLoader, Rules, Main, tests. Simple code.

Decisions:
- daily_growth_gb: a missing day resets the streak. Fire once per streak.
- days_to_full: use the last lookback_days + 1 readings; growth = (newest - oldest) / calendar days between. Require all readings. Fire once until it clears.
- inode_divergence: compare with the previous reading, even across missing days. Never fire on the first.
- utilization_pct: re-arm only strictly below threshold - hysteresis (default 0).
- Use BigDecimal or exact arithmetic for comparisons.
- Duplicate (date, host): keep the last, warn on stderr. Bad rows: skip, warn on stderr. used > total is allowed.
- Unknown rule type or invalid rule numbers: clear error, non-zero exit. Rule host with no data: warn.
- Sort by date, then rule id (numeric if possible). (Nd) = streak_days or lookback_days.

Write tests for each decision and exact boundaries, run them, and show the results. Keep logging my prompts in PROMPTS.md.

## Prompt 9

Maven and Java are already installed. Don't check tools. Start writing files now. Don't ask for permission. I have under 2 hours.

Build the whole project: plain Java 17, Maven, Jackson, JUnit 5. CsvLoader, RuleLoader, Rules, Main, tests. Simple code.

Decisions:
- daily_growth_gb: a missing day resets the streak. Fire once per streak.
- days_to_full: use the last lookback_days + 1 readings; growth = (newest - oldest) / calendar days between. Fire once until it clears.
- inode_divergence: compare with the previous reading, even across missing days. Never fire on the first.
- utilization_pct: re-arm only strictly below threshold - hysteresis (default 0).
- Exact arithmetic for comparisons.
- Duplicate (date, host): keep the last, warn on stderr. Bad rows: skip with a warning. used > total is allowed.
- Unknown rule type or invalid numbers: clear error, non-zero exit. Rule host with no data: warn.
- Sort by date, then rule id (numeric if possible). (Nd) = streak_days or lookback_days.

## Prompt 10

mvn test fails: Rules.java line 61 uses a pattern-matching switch, which needs Java 21. Rewrite it for Java 17 using plain if / instanceof. Don't change the behaviour or upgrade Java. Edit only; don't run any commands.

Add sample disk_usage.csv (the brief's 4 rows) and rules.json. Write tests for each decision and exact boundaries, run them and show the result. Keep adding my prompts word for word to PROMPTS.md.
Finally give me the one command to run the program.
