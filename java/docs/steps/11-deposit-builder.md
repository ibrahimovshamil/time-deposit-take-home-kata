# Step 11 — Deposit builder, `withInterestApplied`, shared test data builder (post-plan refactor)

Pure refactor: no result changes, every test literal kept. Surefire 54 → **57** (+3 `DepositTest`); Failsafe stays **25**.

## 1. Plan reference
Not in `docs/PLAN.md` yet. Add after Step 10:

```markdown
### Step 11 — Deposit builder and shared test data builder (post-plan refactor)
- **Goal:** readability and safety only; no behaviour change. `Deposit.withInterestApplied(balance, lastInterestAppliedDate)` returns a copy with only those two fields changed (used by `LegacyInterestCalculator`). A hand-written `Deposit.builder()` with named setters (used by the persistence mapper, so `openedDate` and `lastInterestAppliedDate` cannot be swapped). One shared test fixture `TestDeposits.aDeposit()` replaces the per-class `deposit(...)`/`d(...)` helpers. No builder for `Withdrawal`, entities or generated DTOs.
- **Files:** `domain/model/Deposit.java`, `domain/interest/LegacyInterestCalculator.java`, `adapter/out/persistence/TimeDepositPersistenceMapper.java`; tests: new `testsupport/TestDeposits.java`, `DepositTest` (+3), `InterestCalculatorContract`, `TimeDepositServiceTest`, `JpaTimeDepositRepositoryAdapterIT`; docs: `RUNNING.md`, `AI_USAGE.md`, this plan.
- **Tests first:** `DepositTest` pins `withInterestApplied` and the builder with literal values (red: does not compile). The existing tests are the safety net, and every expected value in them is unchanged.
- **Commit:** `refactor: add Deposit builder and withInterestApplied, share a test data builder`
- **Done when:** `./mvnw verify` green (Surefire 57, Failsafe 25); legacy files unchanged; `new Deposit(` appears only in `Deposit.java` and `DepositTest`.
```
Architecture block, `domain.model` line → `Deposit (record: … ; `builder()`, `withInterestApplied(balance, date)` since Step 11), Withdrawal (record)`.

## 2. Files
Main under `src/main/java/org/ikigaidigital/timedeposit/`, tests under `src/test/java/org/ikigaidigital/timedeposit/`.
- `domain/model/Deposit.java`: add `withInterestApplied`, `static builder()`, nested `static final class Builder`. Plain Java.
- `domain/interest/LegacyInterestCalculator.java`: `toDeposits` uses `withInterestApplied`.
- `adapter/out/persistence/TimeDepositPersistenceMapper.java`: `toDomain` uses `Deposit.builder()`.
- Tests: new `testsupport/TestDeposits.java`; `domain/model/DepositTest.java` (+3; existing test unchanged); `domain/interest/InterestCalculatorContract.java` (delete `deposit(...)`, replace 12 `new Deposit(`); `application/service/TimeDepositServiceTest.java` (delete `deposit(...)`, replace 10 `new Deposit(`; fake repo uses `withInterestApplied`); `adapter/out/persistence/JpaTimeDepositRepositoryAdapterIT.java` (delete `d(...)`, replace 9 call sites + 3 direct `new Deposit(`; keep `w(...)` and the SQL inserters).
- Unchanged: `LegacyInterestCalculatorTest`, `TimeDepositCalculatorTest`, `HexagonalArchitectureTest`, `TimeDepositApiIT`, `SeedDataIT`, `HealthEndpointIT`, `ASSUMPTIONS.md`, legacy classes. Do not stage `README.md`.
- Docs: `docs/PLAN.md`, `RUNNING.md`, `AI_USAGE.md`, this file.

## 3. Production code (exact)
`domain/model/Deposit.java`:
```java
package org.ikigaidigital.timedeposit.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record Deposit(Integer id, String planType, BigDecimal balance, LocalDate openedDate,
                      LocalDate lastInterestAppliedDate, List<Withdrawal> withdrawals) {

    public Deposit {
        withdrawals = List.copyOf(withdrawals);
    }

    public static Builder builder() {
        return new Builder();
    }

    /** A copy with only the balance and the last-interest date replaced. */
    public Deposit withInterestApplied(BigDecimal balance, LocalDate lastInterestAppliedDate) {
        return new Deposit(id, planType, balance, openedDate, lastInterestAppliedDate, withdrawals);
    }

    public static final class Builder {
        private Integer id;
        private String planType;
        private BigDecimal balance;
        private LocalDate openedDate;
        private LocalDate lastInterestAppliedDate;
        private List<Withdrawal> withdrawals = List.of();

        private Builder() {
        }

        public Builder id(Integer id) { this.id = id; return this; }
        public Builder planType(String planType) { this.planType = planType; return this; }
        public Builder balance(BigDecimal balance) { this.balance = balance; return this; }
        public Builder openedDate(LocalDate openedDate) { this.openedDate = openedDate; return this; }
        public Builder lastInterestAppliedDate(LocalDate lastInterestAppliedDate) {
            this.lastInterestAppliedDate = lastInterestAppliedDate; return this;
        }
        public Builder withdrawals(List<Withdrawal> withdrawals) { this.withdrawals = withdrawals; return this; }

        public Deposit build() {
            return new Deposit(id, planType, balance, openedDate, lastInterestAppliedDate, withdrawals);
        }
    }
}
```
(Use the project's usual multi-line formatting for the setters.)
- Builder nested in the record, via `Deposit.builder()`; no separate class.
- `build()` adds no validation (same semantics as the canonical constructor; new validation would change behaviour).
- `withdrawals` defaults to `List.of()`.
- No `toBuilder()`; `withInterestApplied` covers the only copy-with-changes case.

`LegacyInterestCalculator.toDeposits` loop body:
```java
for (int i = 0; i < deposits.size(); i++) {
    TimeDeposit t = legacy.get(i);
    result.add(deposits.get(i).withInterestApplied(
            MoneyConversion.toDecimal(t.getBalance()),
            t.getLastInterestAppliedDate()));
}
return List.copyOf(result);
```

`TimeDepositPersistenceMapper.toDomain`:
```java
static Deposit toDomain(TimeDepositEntity e) {
    return Deposit.builder()
            .id(e.getId())
            .planType(e.getPlanType())
            .balance(e.getBalance())
            .openedDate(e.getOpenedDate())
            .lastInterestAppliedDate(e.getLastInterestAppliedDate())
            .withdrawals(e.getWithdrawals().stream()
                    .map(w -> new Withdrawal(w.getId(), w.getAmount(), w.getDate()))
                    .toList())
            .build();
}
```

## 4. Test fixture
`src/test/java/org/ikigaidigital/timedeposit/testsupport/TestDeposits.java`:
```java
package org.ikigaidigital.timedeposit.testsupport;

import org.ikigaidigital.timedeposit.domain.model.Deposit;

/**
 * Test data builder. Defaults only for fields that never drive the interest result:
 * id 1, no last-interest date, no withdrawals. planType, balance and openedDate have no
 * default, so every test states them.
 */
public final class TestDeposits {

    private TestDeposits() {
    }

    public static Deposit.Builder aDeposit() {
        return Deposit.builder().id(1);
    }
}
```
- Reuses the production builder (no second builder). No defaults for `planType`/`balance`/`openedDate`. Balances stay `new BigDecimal("…")` at the call site.
- ArchUnit imports with `DO_NOT_INCLUDE_TESTS`; no rule change.
- **Rule:** expected values are never built with `withInterestApplied` (it's used by the code under test). Expected values use `aDeposit()`/`Deposit.builder()` with every relevant field stated; `DepositTest` uses the canonical constructor. Only test-side use outside `DepositTest`: the fake repository in `TimeDepositServiceTest` (infrastructure, mirrors the JPA adapter).

## 5. Test cases
### 5.1 `DepositTest` — write first (1 → 4)
All use `Withdrawal w = new Withdrawal(1, new BigDecimal("100.00"), LocalDate.of(2024, 1, 15))`.
1. `withdrawalsAreCopiedOnConstruction` — unchanged.
2. `withInterestAppliedChangesOnlyBalanceAndLastInterestAppliedDate` — `original = new Deposit(7, "premium", new BigDecimal("1234567.00"), LocalDate.of(2023, 6, 15), LocalDate.of(2024, 1, 15), List.of(w))`; `result = original.withInterestApplied(new BigDecimal("1239711.03"), LocalDate.of(2024, 2, 15))` → equals `new Deposit(7, "premium", new BigDecimal("1239711.03"), LocalDate.of(2023, 6, 15), LocalDate.of(2024, 2, 15), List.of(w))`; `original` still equals its original values.
3. `builderSetsEveryField` — `Deposit.builder().id(7).planType("premium").balance(new BigDecimal("1234567.00")).openedDate(LocalDate.of(2023, 6, 15)).lastInterestAppliedDate(LocalDate.of(2024, 1, 15)).withdrawals(List.of(w)).build()` equals `new Deposit(7, "premium", new BigDecimal("1234567.00"), LocalDate.of(2023, 6, 15), LocalDate.of(2024, 1, 15), List.of(w))`.
4. `builderDefaultsToNullFieldsAndNoWithdrawals` — `Deposit.builder().build()` equals `new Deposit(null, null, null, null, null, List.of())`.

### 5.2 `InterestCalculatorContract` (23, literals unchanged)
Import `aDeposit`; delete `deposit(...)`; keep `OPENED`.
- `singleDepositCases`: input `aDeposit().planType(planType).balance(balance).openedDate(openedDate).lastInterestAppliedDate(priorDate).build()`; expected `aDeposit().planType(planType).balance(expectedBalance).openedDate(openedDate).lastInterestAppliedDate(expectedDate).build()`. CSV untouched.
- `preservesOrderAndIdsOfMixedList`: inputs (5, basic, "1234567.00"), (4, premium, "1234567.00"), (3, student, "1000.00"), (2, gold, "1000.00"), (1, basic, "1000.00", last 2023-12-01), all OPENED; expected 5 basic "1235595.81" asOf; 4 premium "1234567.0" null; 3 student "1002.5" asOf; 2 gold "1000.0" null; 1 basic "1000.83" asOf.
- `carriesWithdrawalsThroughAndIgnoresThem`: input basic "1000.00", OPENED, withdrawals; expected basic "1000.83", OPENED, asOf, withdrawals.
- `doesNotModifyInputList`: basic "1000.00", OPENED; assertions unchanged.
- `runningTwiceOnTheResultPaysTwice`: expected basic "1001.6600000000001", OPENED, asOf.
- `chainedRunsCarryTheExactBalance`: input basic "17.93", OPENED; final expected basic "18.02000000000001", OPENED, asOf; `balances` list unchanged.
- 0 `new Deposit(` left.

### 5.3 `TimeDepositServiceTest` (6, literals unchanged)
Import `aDeposit`; delete `deposit(id, plan, balance)`; its implicit `OPENED`/null date become explicit `.openedDate(OPENED)`.
- `getAll…`: d1 = id 1, basic "1000.00", OPENED, withdrawals `List.of(new Withdrawal(1, new BigDecimal("100.00"), LocalDate.of(2024, 1, 15)))`; d2 = id 2, gold "1000.00", OPENED; d3 = id 3, premium "1234567.00", OPENED.
- `updateAllAppliesOneMonth…`: input id 1 basic "1000.00" OPENED → expected "1000.83", 2024-02-01.
- `updateAllTwiceCompounds`: expected "1001.6600000000001", asOf.
- `updateAllProcessesEveryDepositInRepositoryOrder`: inputs (1, basic, "1000.00"), (2, gold, "1000.00"), (3, basic, "1234567.00"), all OPENED → expected 1 basic "1000.83" asOf; 2 gold "1000.0" null; 3 basic "1235595.81" asOf.
- `updateAllKeepsWithdrawals`: input basic "1000.00", OPENED, withdrawals → "1000.83", 2024-02-01, withdrawals.
- Fake repo `updateBalances`: `stored.set(i, old.withInterestApplied(u.balance(), u.lastInterestAppliedDate()));`
- 0 `new Deposit(` left.

### 5.4 `JpaTimeDepositRepositoryAdapterIT` (10, literals unchanged)
Import `aDeposit`; delete `d(...)`; every call states `.id(..)`.
- Pattern: `d(1, "basic", "1000.5", "2024-01-01", null, List.of(w(10, "100.00", "2024-01-15")))` →
  ```java
  aDeposit().id(1).planType("basic").balance(new BigDecimal("1000.5"))
          .openedDate(LocalDate.parse("2024-01-01"))
          .withdrawals(List.of(w(10, "100.00", "2024-01-15"))).build()
  ```
  Non-null `last` → `.lastInterestAppliedDate(LocalDate.parse("…"))`; `List.of()` withdrawals omitted; keep the same `LocalDate.parse` strings.
- Sites: `orderFixtureExpected` (3), `findAllMapsRowsExactly` (2), `updateBalancesWritesOnly…` (argument `new Deposit(1, "CHANGED", 1000.83, 2020-01-01, 2024-02-01)` → builder with the same values, + 2 expected), `updateBalancesStoresTheExactValue…` (2 arguments 1001.6600000000001 and 2000.0, + 2 expected).
- 0 `new Deposit(` left.

### Counts
Surefire **57** = 21 + 23 + 4 + 6 + 3. Failsafe **25**. `grep -rn "new Deposit(" src`: 2 in `Deposit.java`, 4 in `DepositTest` (see Decisions Q2), nothing else.

## 6. Implementation notes
- Order: test-writer writes the 3 `DepositTest` cases, `TestDeposits`, and migrates the 3 test classes; test compilation then fails only on missing `Deposit.builder()`/`withInterestApplied`. Implementer adds `Deposit` code, then `LegacyInterestCalculator` and the mapper.
- `Deposit.equals` compares `BigDecimal` with scale — keep each balance string character for character.
- Each `aDeposit()` returns a new builder; no shared state.
- Java 17 only.
- No builder for `Withdrawal` (three different types; compiler catches swaps), entities or generated DTOs.

## 7. Docs
**`RUNNING.md`:** build table "54 unit tests" → "57 unit tests"; tests table `DepositTest` `1` → `4`, text "the withdrawals list is copied defensively; `withInterestApplied` changes only balance and date; the builder sets every field and defaults to no withdrawals"; project structure `domain/model/ Deposit, Withdrawal (records)` → `Deposit (record with a builder and withInterestApplied), Withdrawal (record)`.

**`AI_USAGE.md`:** commit table step 10 `(this commit)` → `` `f98076c` ``; add `| 11 | (this commit) | refactor: add Deposit builder and withInterestApplied, share a test data builder |`; Decisions list add "- **Step 11:** refactor only: `Deposit.withInterestApplied` and a hand-written `Deposit.builder()` (no Lombok; no new validation); one shared test fixture `TestDeposits.aDeposit()` with defaults only for fields that do not affect interest; no builders for `Withdrawal`, entities or generated DTOs."; "the ten design files" → "the eleven design files".

**`docs/PLAN.md`:** Step 11 entry and Architecture note (section 1). **`ASSUMPTIONS.md`:** no change.

## 8. Commit message
`refactor: add Deposit builder and withInterestApplied, share a test data builder`

## 9. Done when
- `./mvnw verify` green with Docker: Surefire 57/0/0/0, Failsafe 25/0/0/0.
- `git diff --exit-code HEAD -- 'src/main/java/org/ikigaidigital/TimeDeposit*.java'` empty.
- No changed expected literal in `src/test` (reviewer checks every BigDecimal/date string against removed lines).
- `grep "new Deposit("` counts match section 5.
- `Deposit.java` imports only `java.math`, `java.time`, `java.util`.
- `grep -rn "private static Deposit deposit\|private static Deposit d(" src/test` prints nothing.

## 10. Deviations from the plan
1. New post-plan refactor step, added to `PLAN.md` like Step 10.
2. `DepositTest`'s constructor test keeps `new Deposit(` (Q2).
3. Fake repository in `TimeDepositServiceTest` uses `withInterestApplied`.
4. `RUNNING.md` structure line and `DepositTest` row updated.

## 11. Open questions
1. Fixture defaults: (a) **Recommended:** `aDeposit()` defaults only id = 1; plan, balance and opened date always stated. (b) Full defaults (basic / 1000.00 / 2024-01-01). (c) No fixture; `Deposit.builder()` directly.
2. `DepositTest` constructor test: (a) **Recommended:** keep `new Deposit(...)`. (b) Rewrite with the builder.

Trade-off: the 5-row mixed list and the IT expected values get longer than the old positional helpers (about two lines per deposit) — the price of named fields.

## Decisions
- Q1 (user): (a) `aDeposit()` defaults only id = 1; plan type, balance and opened date are always stated in the test.
- Q2 (user): (b) rewrite `withdrawalsAreCopiedOnConstruction` with `Deposit.builder()` (same assertions: the stored list is an unmodifiable copy, unaffected by later changes to the source list). Consequence: `DepositTest` has 4 `new Deposit(` (tests 2–4 expected values) instead of 5; done-when grep: 2 in `Deposit.java`, 4 in `DepositTest`, nothing else. Deviation 2 is withdrawn.
- Gate 1: design approved by the user.
- Gate 2 (user): **use Lombok** instead of the hand-written builder. `Deposit` gets `@lombok.Builder` on the record; the nested hand-written `Builder` is removed. Because `@Builder.Default` is not supported on records, the compact constructor becomes `withdrawals = withdrawals == null ? List.of() : List.copyOf(withdrawals);` so `Deposit.builder().build()` still has no withdrawals (small change: the constructor now accepts `null` withdrawals as empty instead of throwing). `withInterestApplied` stays hand-written (Lombok `@With` would give two per-field copies and lose the domain name). Build: `org.projectlombok:lombok` (version managed by the Spring Boot parent) as `provided`/optional dependency plus `annotationProcessorPaths` in `maven-compiler-plugin` (keeping any existing processors). Lombok annotations are source-retention, so the domain stays free of runtime framework dependencies. Tests unchanged (`TestDeposits` returns `Deposit.DepositBuilder`). Docs: "hand-written"/"no Lombok" wording replaced.
- Lombok re-review (minor, applied): with Lombok the done-when counts are `new Deposit(` 1 in `Deposit.java` (`withInterestApplied`) and 4 in `DepositTest`, nothing else; `Deposit.java` imports `java.math`, `java.time`, `java.util` plus `lombok.Builder` (source-retention only). `docs/PLAN.md` Stack lists Lombok.

## Wrap-up
- Commit: `276cafd` — `refactor: add Deposit builder and withInterestApplied, share a test data builder`. Not pushed. Commit hook ran `./mvnw -q verify` green.
- Verify (Docker): Surefire 57/0/0/0, Failsafe 25/0/0/0. Legacy `TimeDeposit*.java` unchanged; no test literal changed (literal multisets of the migrated files identical to the previous commit).
- Tests-first: test compilation red only on missing `Deposit.builder()`/`withInterestApplied`.
- Gate 2 change: Lombok `@Builder` replaced the hand-written builder; Lombok excluded from the executable jar (verified, layers list OK).
- Reviews: first review (hand-written builder) no findings; Lombok re-review three minor doc findings, applied before the commit.
