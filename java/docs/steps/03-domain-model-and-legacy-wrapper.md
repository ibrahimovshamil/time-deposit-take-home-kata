# Step 3 — Domain model and legacy wrapper

## 1. Plan reference
> ### Step 3 — Domain model and legacy wrapper
> - **Goal:** `Deposit`, `Withdrawal`, `InterestCalculator` port, `MoneyConversion`, `LegacyInterestCalculator`, ArchUnit domain rules.
> - **Files:** `domain/model/*`, `domain/interest/{InterestCalculator,LegacyInterestCalculator,MoneyConversion}.java`, ArchUnit in `pom.xml`; create `ASSUMPTIONS.md` (intro + section headers, with G5, G15, G16 filled in); tests `domain/interest/InterestCalculatorContract.java` (abstract, literal cases), `LegacyInterestCalculatorTest extends InterestCalculatorContract`, `architecture/HexagonalArchitectureTest.java`.
> - **Tests first:** Contract: key Step 1 cases as `BigDecimal`; order and withdrawals preserved; input list not mutated; binary-artifact normalisation basic 1000.83 age 31 → `1001.66`; ArchUnit: domain has no Spring/JPA dependencies.
> - **Commit:** `feat: add domain model and InterestCalculator port wrapping the legacy calculator`
> - **Done when:** unit tests green; legacy files unchanged.

## 2. Files
Main: `src/main/java/org/ikigaidigital/timedeposit/`; tests: `src/test/java/org/ikigaidigital/timedeposit/`.
- `domain/model/Deposit.java` (new): `record Deposit(Integer id, String planType, BigDecimal balance, LocalDate openedDate, LocalDate lastInterestAppliedDate, List<Withdrawal> withdrawals)`; compact constructor does `withdrawals = List.copyOf(withdrawals)` only.
- `domain/model/Withdrawal.java` (new): `record Withdrawal(Integer id, BigDecimal amount, LocalDate date)`.
- `domain/interest/InterestCalculator.java` (new): port `List<Deposit> applyMonthlyInterest(List<Deposit> deposits, LocalDate asOf)`. Javadoc contract: returns a new list of the same size and order; input untouched; every balance has scale 2; `id`, `planType`, `openedDate`, `withdrawals` carried through unchanged.
- `domain/interest/MoneyConversion.java` (new): package-private final utility, private constructor. `static double toDouble(BigDecimal v)` → `v.doubleValue()`; `static BigDecimal toMoney(double v)` → `BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP)`.
- `domain/interest/LegacyInterestCalculator.java` (new): implements the port; constructor takes `TimeDepositCalculator` (built in `config` in Step 6).
- `pom.xml`: test-scope `com.tngtech.archunit:archunit`, pinned (see notes).
- `ASSUMPTIONS.md` (new, `java/`): content in section 7.
- Tests (new): `domain/interest/InterestCalculatorContract.java`, `domain/interest/LegacyInterestCalculatorTest.java`, `domain/model/DepositTest.java`, `architecture/HexagonalArchitectureTest.java`.
- Do not touch `TimeDepositCalculator.java`, `TimeDeposit.java`, `TimeDepositCalculatorTest.java`.

## 3. Test cases

### Shared rules
- Fixture `OPENED = 2024-01-01`. Helper `deposit(Integer id, String plan, String balance, LocalDate opened, LocalDate prior)` → `Deposit` with `new BigDecimal(balance)` and `List.of()` withdrawals.
- Assert **whole records** with `isEqualTo` / `containsExactly`. Record equality uses `BigDecimal.equals`, so **scale is checked**: `1000.00` passes, `1000.0` fails. Never `isEqualByComparingTo`; never compute an expected value.
- Tags: **[V]** value confirmed earlier; **[D]** derived only by `toMoney` from a double Step 1 already pins — test-writer confirms with one run.

### `InterestCalculatorContract` (abstract, `protected abstract InterestCalculator calculator();`)

**(a)** `@ParameterizedTest(name = "{0}") @CsvSource(nullValues = "null", textBlock = …)`; columns `description, planType, balance, openedDate, priorDate, asOfDate, expectedBalance, expectedDate`; `balance`/`expectedBalance` are `BigDecimal` (implicit `new BigDecimal(String)` keeps scale). One deposit, id 1; expect `containsExactly(new Deposit(1, planType, expectedBalance, openedDate, expectedDate, List.of()))`.

| # | description | plan | balance | opened | prior | asOf | expected balance | expected date | tag |
|---|---|---|---|---|---|---|---|---|---|
| 1 | basic at age 45 | basic | 1234567.00 | 2024-01-01 | null | 2024-02-15 | 1235595.81 | 2024-02-15 | V |
| 2 | student at age 45 | student | 1234567.00 | 2024-01-01 | null | 2024-02-15 | 1237653.42 | 2024-02-15 | V |
| 3 | premium at age 45 earns nothing | premium | 1234567.00 | 2024-01-01 | null | 2024-02-15 | 1234567.00 | null | V |
| 4 | premium at age 46 | premium | 1234567.00 | 2024-01-01 | null | 2024-02-16 | 1239711.03 | 2024-02-16 | D |
| 5 | basic at age 30 earns nothing | basic | 1000.00 | 2024-01-01 | null | 2024-01-31 | 1000.00 | null | D |
| 6 | basic at age 31 | basic | 1000.00 | 2024-01-01 | null | 2024-02-01 | 1000.83 | 2024-02-01 | V |
| 7 | student at age 365 | student | 1000.00 | 2024-01-01 | null | 2024-12-31 | 1002.50 | 2024-12-31 | D |
| 8 | student at age 366 earns nothing | student | 1000.00 | 2024-01-01 | null | 2025-01-01 | 1000.00 | null | D |
| 9 | plan type is case sensitive | Basic | 1000.00 | 2024-01-01 | null | 2024-04-10 | 1000.00 | null | D |
| 10 | unknown plan earns nothing | gold | 1000.00 | 2024-01-01 | null | 2024-04-10 | 1000.00 | null | D |
| 11 | interest rounding to zero still sets date | student | 1.00 | 2024-01-01 | null | 2024-02-01 | 1.00 | 2024-02-01 | V |
| 12 | half cent rounds down because of binary double | student | 6.00 | 2024-01-01 | null | 2024-02-01 | 6.01 | 2024-02-01 | V |
| 13 | zero balance earns nothing | basic | 0.00 | 2024-01-01 | null | 2024-02-01 | 0.00 | null | D |
| 14 | negative balance gets negative interest | basic | -1200.00 | 2024-01-01 | null | 2024-02-01 | -1201.00 | null | V |
| 15 | opened after as-of earns nothing | basic | 1000.00 | 2024-03-01 | null | 2024-02-01 | 1000.00 | null | D |
| 16 | existing date kept when no interest | basic | 1000.00 | 2024-01-01 | 2023-12-01 | 2024-01-11 | 1000.00 | 2023-12-01 | D |
| 17 | binary artifact normalised to cents | basic | 1000.83 | 2024-01-01 | null | 2024-02-01 | 1001.66 | 2024-02-01 | V (legacy prints 1001.6600000000001) |

**(b) `preservesOrderAndIdsOfMixedList`** — asOf 2024-02-15, ids descending (nothing re-sorted). Input `(5, basic, 1234567.00)`, `(4, premium, 1234567.00)`, `(3, student, 1000.00)`, `(2, gold, 1000.00)`, `(1, basic, 1000.00, prior 2023-12-01)`, all opened 2024-01-01. Expect `containsExactly`: `(5, 1235595.81, 2024-02-15)`, `(4, 1234567.00, null)`, `(3, 1002.50, 2024-02-15)`, `(2, 1000.00, null)`, `(1, 1000.83, 2024-02-15)` (existing date overwritten when interest paid). D.

**(c) `carriesWithdrawalsThroughAndIgnoresThem`** — basic 1000.00, opened 2024-01-01, asOf 2024-02-01, withdrawals `[Withdrawal(1, 100.00, 2024-01-15), Withdrawal(2, 50.00, 2024-01-20)]` → one deposit `(1, basic, 1000.83, 2024-01-01, 2024-02-01, same two withdrawals in order)`.

**(d) `doesNotModifyInputList`** — mutable `ArrayList` with `d = deposit(1, basic, "1000.00", OPENED, null)`, asOf 2024-02-01. Result `isNotSameAs(input)`; `input` still `containsExactly(d)`; `d.balance()` is `new BigDecimal("1000.00")`, date null; result's only element has balance `1000.83`.

**(e) `emptyListGivesEmptyList`** — `applyMonthlyInterest(List.of(), 2024-02-01)` → empty.

**(f) `runningTwiceOnTheResultPaysTwice`** — basic 1000.00, asOf 2024-02-01, apply, feed result back with same date → `(1, basic, 1001.66, 2024-01-01, 2024-02-01, [])`. D.

### `LegacyInterestCalculatorTest extends InterestCalculatorContract`
Only `calculator()` → `new LegacyInterestCalculator(new TimeDepositCalculator())`. Inherits 22 tests (17 rows + 5 methods).

### `DepositTest`
`withdrawalsAreCopiedOnConstruction`: build `Deposit` from a mutable `ArrayList` with `Withdrawal(1, 100.00, 2024-01-15)`; add `Withdrawal(2, 50.00, 2024-01-20)` to the ArrayList afterwards → `deposit.withdrawals()` still `containsExactly(Withdrawal(1, 100.00, 2024-01-15))`; `deposit.withdrawals().add(...)` throws `UnsupportedOperationException`.

### `HexagonalArchitectureTest` (plain JUnit `@Test`)
`domainDependsOnNoFrameworkOrOuterLayer`: `new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("org.ikigaidigital.timedeposit")`; rule `noClasses().that().resideInAPackage("org.ikigaidigital.timedeposit.domain..").should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "jakarta.persistence..", "org.hibernate..", "org.ikigaidigital.timedeposit.application..", "org.ikigaidigital.timedeposit.adapter..", "org.ikigaidigital.timedeposit.config..")`, `.check(classes)` → passes. Sanity check (not committed): temporarily annotate `MoneyConversion` with Spring `@Component` → rule fails; revert.

**Expected Surefire count: 20 + 22 + 1 + 1 = 44**, 0 failures/errors/skips.

## 4. Implementation notes

### LegacyInterestCalculator
1. Build an `ArrayList<TimeDeposit>`; for index `i` add `new TimeDeposit(i, d.planType(), MoneyConversion.toDouble(d.balance()), d.openedDate(), d.lastInterestAppliedDate())`. Legacy id = list index (calculator never reads it; mapping back is by index; a null `Deposit.id` is never unboxed).
2. Call `calculator.updateBalance(legacyList, asOf)` once; only this private list is mutated.
3. For each `i`: `new Deposit(d.id(), d.planType(), MoneyConversion.toMoney(legacy.get(i).getBalance()), d.openedDate(), legacy.get(i).getLastInterestAppliedDate(), d.withdrawals())`.
4. Return `List.copyOf(result)`.
Every balance goes through `toMoney`, so output scale is always 2.

### Null handling
- Null `planType` passed through unchanged; legacy NPE at age > 30 propagates (matches Step 1 tests 19–20; brief: invalid input not required). No wrapper test (Q1).
- No null checks in records beyond the NPE `List.copyOf` throws for null withdrawals.

### MoneyConversion
- Package-private: the only place `double` and `BigDecimal` meet.
- `toMoney` must use `BigDecimal.valueOf` (shortest `Double.toString` form), never `new BigDecimal(double)`.

### ArchUnit
- Plain `com.tngtech.archunit:archunit` (core), newest **1.4.x** on Maven Central (1.4.1 at time of writing); stay on 1.4.x if a newer 1.x needs JUnit 6 or Java 21. Runs inside a normal Jupiter test — no second engine.
- Keep default `failOnEmptyShould=true`: a package typo fails loudly. Step 4's application rule is added once that package has classes.

### Other
- Java 17 only (records, `List.copyOf`, `Stream.toList()` fine).
- `InterestCalculatorContract` is abstract and does not match Surefire's include patterns; it only runs through subclasses.

## 5. Commit message
`feat: add domain model and InterestCalculator port wrapping the legacy calculator`

## 6. Done-when
- `./mvnw verify` green on JDK 21: Surefire 44/0/0/0; Failsafe "No tests to run."
- Legacy classes and `TimeDepositCalculatorTest.java` unchanged (`git diff --stat HEAD -- src/main/java/org/ikigaidigital/*.java src/test/java/org/ikigaidigital/*.java` empty).
- `grep -rE "org.springframework|jakarta.persistence" src/main/java/org/ikigaidigital/timedeposit/domain` prints nothing.
- Commit holds `pom.xml`, `ASSUMPTIONS.md`, 5 main files, 4 test files.
- Every [D] value confirmed by one run; printed value used.

## 7. ASSUMPTIONS.md content
No G labels (plan says they are plan-only).

```markdown
# Assumptions

Details the brief leaves open, what was assumed, and why. The code is the source of truth:
where the brief and `TimeDepositCalculator` disagree, the code wins.

## Time and dates

## API

## Persistence

## Money and precision

- **Converting between decimal balances and the calculator's `double`.**
  *Unclear:* the brief stores balances as Decimal, but the existing calculator works in `double`, and the brief does not say how to convert.
  *Assumed:* a balance enters the calculator as `BigDecimal.doubleValue()`. The result comes back as `BigDecimal.valueOf(double).setScale(2, HALF_UP)`, so every balance the service returns has exactly 2 decimal places.
  *Why:* the calculator's arithmetic is untouched (same double in, same double out), so results are preserved. Only the last conversion removes binary-fraction noise: for example the calculator's `1001.6600000000001` is kept as `1001.66`. Balances with up to 15 significant digits (below 10^13 with cents) convert exactly in both directions.

- **Single currency.**
  *Unclear:* the brief says a single currency is assumed, but not which one or how many decimal places it has.
  *Assumed:* there is no currency field anywhere. Balances, interest and withdrawals are all in the bank's one currency with 2 minor units (cents), and there is no FX conversion.
  *Why:* the calculator rounds interest to 2 decimal places, which matches a 2-decimal currency. Adding a currency field would be unused data.

## Calculation behaviour

- **Withdrawals do not change the balance or the interest.**
  *Unclear:* the brief stores and returns withdrawals, but does not say whether they reduce the balance or the interest.
  *Assumed:* they do not. They are stored and returned unchanged, and the calculation ignores them.
  *Why:* the existing calculator never looks at withdrawals, and its results must be preserved. Each deposit in the domain model already carries its withdrawals, so a future interest rule can use them without changing the model.

## Scope
```

## 8. Deviations from the plan
1. Contract covers all 16 Step 1 single-deposit cases plus the normalisation row (not only "key" cases), plus empty-list and run-twice tests (Q2).
2. `DepositTest` (1 test) added — pins the defensive copy the design relies on.
3. Domain rule also forbids `org.hibernate..` and `..config..`.
4. ArchUnit is plain `archunit` with a JUnit `@Test`, not `archunit-junit5` (Q3).
5. Legacy `TimeDeposit` gets the list index as its id.
6. `ASSUMPTIONS.md` entries have no G labels.

## 9. Open questions
1. Wrapper test for null `planType`? (a) **Recommended: no** — Step 1 pins the legacy NPE; the contract should not force future implementations to throw. (b) Add one in `LegacyInterestCalculatorTest` only.
2. Contract table size? (a) **Recommended: all 17 rows + 5 methods** (44 tests total) — safety net for any rewrite. (b) Only key rows 1, 2, 3, 6, 9, 10, 11, 12, 14, 17 + methods.
3. ArchUnit artifact? (a) **Recommended: plain `archunit` + JUnit `@Test`** — no extra engine. (b) `archunit-junit5` with `@AnalyzeClasses` / `@ArchTest`.

## Decisions
- Q1: **no** null-`planType` wrapper test (user, Gate 1).
- Q2: **all 17 rows + 5 methods**; 44 tests total (user, Gate 1).
- Q3: **plain `archunit` + JUnit `@Test`** (user, Gate 1).
- Design approved by the user at Gate 1, including deviations 1–6.

## Wrap-up
- Commit: `bbbccb3` — `feat: add domain model and InterestCalculator port wrapping the legacy calculator` (11 files: `pom.xml`, `ASSUMPTIONS.md`, 5 main, 4 test). Not pushed. Commit hook ran `./mvnw -q verify` green.
- Verify: Surefire 44/0/0/0 (20 + 22 + 1 + 1); ArchUnit 1.4.2; sanity check failed on a temporary `@Component`, green after revert.
- Review: no findings.
