# Step 1 — Pin the legacy calculator with literal characterization tests

## 1. Plan reference
> ### Step 1 — Pin the legacy calculator with literal characterization tests
> - **Goal:** characterization tests only; no production code change.
> - **Files:** rewrite `src/test/java/org/ikigaidigital/TimeDepositCalculatorTest.java`; create `ASSUMPTIONS.md` (headers only).
> - **Tests first:** values are hand-calculated; the test-writer must run the legacy code once to confirm each and hard-code exactly what it prints.
> - **Commit:** `test: pin legacy TimeDepositCalculator behaviour with literal characterization tests`
> - **Done when:** `mvn test` green; no diff on either legacy main class.

## 2. Files
- `src/test/java/org/ikigaidigital/TimeDepositCalculatorTest.java` — rewrite. Replace the placeholder `assertThat(1).isEqualTo(1)` with the cases below. Same package, same class name.
- `ASSUMPTIONS.md` — create with the skeleton in section 7.
- Do not change: `src/main/java/org/ikigaidigital/TimeDepositCalculator.java`, `src/main/java/org/ikigaidigital/TimeDeposit.java`. (`pom.xml`: only the test-scope `junit-jupiter-params` added at Gate 2.)

## 3. Test cases
Shared fixture: `OPENED = LocalDate.of(2024, 1, 1)`, deposit id 1 unless stated. Constructor:
`new TimeDeposit(id, planType, balance, openedDate[, lastInterestAppliedDate])`. Wrap one deposit in a list, call
`new TimeDepositCalculator().updateBalance(list, asOf)`, then assert `getBalance()` with `isEqualTo(<double literal>)`
(exact, no tolerance) and `getLastInterestAppliedDate()` with `isEqualTo(LocalDate.of(...))` or `isNull()`.

Ages (2024 is a leap year): 2024-01-31 = 30, 2024-02-01 = 31, 2024-02-15 = 45, 2024-02-16 = 46,
2024-04-10 = 100, 2024-12-31 = 365, 2025-01-01 = 366.

Tags: **[V]** confirmed on this machine; **[H]** hand-calculated, safe (still confirm with one run);
**[H!]** hand-calculated but at risk — must be confirmed by running, printed value wins.

| # | Method | Input (plan, balance, opened, [prior date], asOf) | Expected balance | Expected `lastInterestAppliedDate` | Tag |
|---|---|---|---|---|---|
| 1 | `basicAtAge45EarnsOneTwelfthOfOnePercent` | basic, 1234567.00, 2024-01-01, 2024-02-15 | `1235595.81` | 2024-02-15 | H |
| 2 | `studentAtAge45EarnsOneTwelfthOfThreePercent` | student, 1234567.00, 2024-01-01, 2024-02-15 | `1237653.42` or `1237653.41` (exact interest 3086.4175 is a half-cent tie) | 2024-02-15 | **H!** |
| 3 | `premiumAtAge45EarnsNothing` | premium, 1234567.00, 2024-01-01, 2024-02-15 | `1234567.0` | null | H |
| 4 | `premiumAtAge46EarnsOneTwelfthOfFivePercent` | premium, 1234567.00, 2024-01-01, 2024-02-16 | `1239711.03` | 2024-02-16 | H |
| 5 | `basicAtAge30EarnsNothing` | basic, 1000.00, 2024-01-01, 2024-01-31 | `1000.0` | null | H |
| 6 | `basicAtAge31EarnsInterest` | basic, 1000.00, 2024-01-01, 2024-02-01 | `1000.83` | 2024-02-01 | H |
| 7 | `studentAtAge365EarnsInterest` | student, 1000.00, 2024-01-01, 2024-12-31 | `1002.5` | 2024-12-31 | H |
| 8 | `studentAtAge366EarnsNothing` | student, 1000.00, 2024-01-01, 2025-01-01 | `1000.0` | null | H |
| 9 | `planTypeIsCaseSensitive` | `"Basic"`, 1000.00, 2024-01-01, 2024-04-10 | `1000.0` | null | H |
| 10 | `unknownPlanTypeEarnsNothing` | `"gold"`, 1000.00, 2024-01-01, 2024-04-10 | `1000.0` | null | H |
| 11 | `interestRoundingToZeroStillSetsDate` | student, 1.00, 2024-01-01, 2024-02-01 | `1.0` (raw 0.0025 → 0.00) | 2024-02-01 | H |
| 12 | `halfCentInterestRoundsDownBecauseOfBinaryDouble` | student, 6.00, 2024-01-01, 2024-02-01 | `6.01` | 2024-02-01 | V |
| 13 | `zeroBalanceEarnsNothingAndDateNotSet` | basic, 0.0, 2024-01-01, 2024-02-01 | `0.0` | null | H |
| 14 | `negativeBalanceGetsNegativeInterestAndDateNotSet` | basic, -1200.00, 2024-01-01, 2024-02-01 | `-1201.0` | null | H |
| 15 | `openedAfterAsOfDateEarnsNothing` | basic, 1000.00, 2024-03-01, 2024-02-01 | `1000.0` | null | H |
| 16 | `existingDateKeptWhenNoInterestPaid` | basic, 1000.00, 2024-01-01, prior 2023-12-01, 2024-01-11 (age 10) | `1000.0` | 2023-12-01 | H |
| 17 | `runningTwicePaysTwice` | basic, 1000.00, 2024-01-01, call twice with 2024-02-01 on the same list | `1001.6600000000001` | 2024-02-01 | V |
| 18 | `mixedListEachDepositIndependent` | one call, asOf 2024-02-15, five deposits below | per row | per row | H/H! |

Rows for test 18 (also assert list order and each `getId()`):
- id 1, basic, 1234567.00, opened 2024-01-01 → `1235595.81`, 2024-02-15
- id 2, premium, 1234567.00 → `1234567.0`, null
- id 3, student, 1000.00 → `1002.5`, 2024-02-15
- id 4, `"gold"`, 1000.00 → `1000.0`, null
- id 5, basic, 1000.00, prior date 2023-12-01 → `1000.83`, **2024-02-15** (existing date overwritten when interest is paid)

Null `planType` tests (see Decisions):

| # | Method | Input | Expected | Tag |
|---|---|---|---|---|
| 19 | `nullPlanTypeAtAge30DoesNotThrow` | null, 1000.00, 2024-01-01, 2024-01-31 | no exception; `1000.0`, null | H |
| 20 | `nullPlanTypeAtAge31Throws` | null, 1000.00, 2024-01-01, 2024-02-01 | `assertThatThrownBy(...).isInstanceOf(NullPointerException.class)` | H |

## 4. Implementation notes
- ~~Plain `@Test` methods only~~ — superseded at Gate 2: single-deposit cases are one `@ParameterizedTest` (see Decisions).
- Allowed helpers: small builders such as `deposit(String plan, double balance, LocalDate opened)` and `applyOnce(TimeDeposit, LocalDate asOf)`. Never compute an expected value in the test (no `* 0.01 / 12`).
- Exact double equality is deliberate: `isEqualTo(1235595.81)`; no `isCloseTo` / offset. Write each literal as `Double.toString` prints it (`1000.0`, not `1000.00`).
- Getting values: run a throwaway `main` or a temporary print, copy the output, remove the scratch code. No scratch code in the commit.
- `List.of` / `Arrays.asList` are fine: the calculator only calls `get(i)` and setters on elements.
- Run with `mvn test` (`mvnw` arrives in Step 2). Check the Surefire report shows the expected test count, not 0.
- Java 17 only: no Java 18+ APIs.

## 5. Commit message
`test: pin legacy TimeDepositCalculator behaviour with literal characterization tests`

## 6. Done-when
- `mvn test` green; Surefire shows the expected number of tests, no failures, no skips.
- `git diff --exit-code -- src/main/java/org/ikigaidigital/TimeDepositCalculator.java src/main/java/org/ikigaidigital/TimeDeposit.java` prints nothing; `git diff pom.xml` shows only the added `junit-jupiter-params` dependency.
- Every expected value is a literal confirmed by one run of the legacy code; the [H!] case uses the printed value.
- `ASSUMPTIONS.md` exists with the skeleton below.

## 7. ASSUMPTIONS.md skeleton
```markdown
# Assumptions

Details the brief leaves open, what was assumed, and why. The code is the source of truth:
where the brief and `TimeDepositCalculator` disagree, the code wins.

## Time and dates

## API

## Persistence

## Money and precision

## Calculation behaviour

## Scope
```
Step 1 adds no G-lines: the quirks pinned here are spec, not assumptions.

## 8. Deviations from the plan
1. "Run twice" expected value is `1001.6600000000001`, not the plan's `1001.66` (confirmed legacy output; normalising to `1001.66` is Step 3's job, G5).
2. "Student, age 45" is a half-cent tie; the plan's `1237653.42` is not certain — the printed value wins.
3. Mixed-list case gets one extra row pinning that an existing date is overwritten when interest is paid (PLAN behaviour 6).
4. Tests 19–20 pin null-`planType` behaviour (PLAN behaviour 2) — subject to the open question.

## 9. Open questions
1. Pin the null-`planType` behaviour (tests 19–20)?
   - (a) Recommended: add both.
   - (b) Only #19 (no-throw case).
   - (c) Skip both.

## Decisions
- Q1 Null `planType`: **add both tests 19–20** (user, Gate 1). Total: 20 tests.
- Design approved by the user at Gate 1, including deviations 1–3.
- Gate 2: `ASSUMPTIONS.md` dropped from this step (user, option A). Section 7's skeleton moves to Step 3, which creates the file together with its first real assumptions (G5, G15, G16). PLAN.md updated. Step 1 now changes only `TimeDepositCalculatorTest.java`.
- Verify: `mvn test` on JDK 21 (Maven 3.10.2 via Homebrew) → Tests run: 20, Failures: 0, Errors: 0, Skipped: 0.
- Review: no findings.
- Gate 2 (user): **parameterize**. Single-deposit cases 1–16 and 19 become one `@ParameterizedTest(name = "{0}")` with `@CsvSource(nullValues = "null", textBlock = ...)`, columns `description, planType, balance, openedDate, priorDate, asOfDate, expectedBalance, expectedDate`; literals unchanged. Tests 17, 18, 20 stay as `@Test`. Deviation from section 4: `pom.xml` gains the test-scope dependency `org.junit.jupiter:junit-jupiter-params:5.9.0` (Step 2 replaces it with `spring-boot-starter-test`). Step now changes `TimeDepositCalculatorTest.java` and `pom.xml`. Expected Surefire count: still 20.

## Wrap-up
- Commit: `4e00063` — `test: pin legacy TimeDepositCalculator behaviour with literal characterization tests` (files: `pom.xml`, `TimeDepositCalculatorTest.java`). Not pushed.
- Review notes: no blocker/major. Minors fixed in docs (PLAN Step 1 files line, design lines on pom scope/done-when). Surefire 3.0.0-M3 reports parameterized rows by index, not description — Step 2 configures display names.
