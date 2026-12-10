# Step 4 — Application layer

## 1. Plan reference
> ### Step 4 — Application layer
> - **Goal:** inbound ports, outbound `TimeDepositRepository` port, `TimeDepositService`.
> - **Files:** `application/port/in/*`, `application/port/out/*`, `application/service/TimeDepositService.java`; test `TimeDepositServiceTest.java` (in-memory fake repo + legacy calculator); ArchUnit application rule.
> - **Tests first:** `getAll` returns deposits in id order; `updateAll(2024-02-01)` on basic 1000.00 opened 2024-01-01 stores and returns `1000.83`, date 2024-02-01; twice → `1001.66`; `"gold"` unchanged; withdrawals untouched.
> - **Commit:** `feat: add time deposit use cases and application service`
> - **Done when:** unit tests green.

## 2. Files
Main: `src/main/java/org/ikigaidigital/timedeposit/`; tests: `src/test/java/org/ikigaidigital/timedeposit/`.
- `application/port/in/GetAllTimeDepositsUseCase.java` (new): `List<Deposit> getAll();` — Javadoc: id-ascending order.
- `application/port/in/UpdateAllBalancesUseCase.java` (new): `List<Deposit> updateAll(LocalDate asOf);` — Javadoc: applies one month of interest to every deposit, stores and returns the updated deposits in id order; `asOf` required; each call pays again, no guard.
- `application/port/out/TimeDepositRepository.java` (new), Javadoc per method:
  - `List<Deposit> findAll();` — all deposits with withdrawals, id ascending.
  - `List<Deposit> findAllForUpdate();` — same content/order, rows locked for the surrounding transaction.
  - `void updateBalances(List<Deposit> deposits);` — by id, writes only `balance` and `lastInterestAppliedDate`; ignores every other field incl. withdrawals.
- `application/service/TimeDepositService.java` (new): `public class TimeDepositService implements GetAllTimeDepositsUseCase, UpdateAllBalancesUseCase`, constructor `(TimeDepositRepository repository, InterestCalculator interestCalculator)`. No annotations.
- Test `application/service/TimeDepositServiceTest.java` (new): private static nested fake repository (section 4) + real `new LegacyInterestCalculator(new TimeDepositCalculator())`.
- Test `architecture/HexagonalArchitectureTest.java` (change): one new `@Test`.
- `ASSUMPTIONS.md` (change): 2 entries (section 7).
- Do not touch legacy classes, `domain/**`, `pom.xml`.

## 3. Test cases

### Shared rules (as Step 3)
- `OPENED = 2024-01-01`; helper `deposit(Integer id, String plan, String balance)` → `new Deposit(id, plan, new BigDecimal(balance), OPENED, null, List.of())`.
- Whole-record `containsExactly` / `isEqualTo` (scale checked). Never `isEqualByComparingTo`; never compute expected values.
- All expected values were confirmed in Steps 1/3; no new confirming run needed.

### `TimeDepositServiceTest` (6 tests — test 7 dropped, see Decisions)
Each: `repo = new InMemoryTimeDepositRepository(seed...)`, `service = new TimeDepositService(repo, new LegacyInterestCalculator(new TimeDepositCalculator()))`.

1. **`getAllReturnsRepositoryDepositsInIdOrder`** — seed `d1 = (1, basic, 1000.00, OPENED, null, [Withdrawal(1, 100.00, 2024-01-15)])`, `d2 = deposit(2, "gold", "1000.00")`, `d3 = deposit(3, "premium", "1234567.00")` → `getAll()` `containsExactly(d1, d2, d3)`; `findAllCalls == 1`, `findAllForUpdateCalls == 0`, `updateBalancesCalls` empty.
2. **`updateAllAppliesOneMonthStoresAndReturnsUpdatedDeposits`** — seed `deposit(1, "basic", "1000.00")`, `updateAll(2024-02-01)` → `containsExactly(new Deposit(1, "basic", new BigDecimal("1000.83"), OPENED, 2024-02-01, List.of()))`; `updateBalancesCalls` `containsExactly(List.of(<same>))`; `stored()` `containsExactly(<same>)`; `findAllForUpdateCalls == 1`, `findAllCalls == 0`.
3. **`updateAllTwiceCompounds`** — same seed, `updateAll(2024-02-01)` twice → second result `containsExactly((1, basic, 1001.66, OPENED, 2024-02-01, []))`; `stored()` same; `updateBalancesCalls.size() == 2`; `findAllForUpdateCalls == 2`.
4. **`updateAllProcessesEveryDepositInRepositoryOrder`** — seed `deposit(1,"basic","1000.00")`, `deposit(2,"gold","1000.00")`, `deposit(3,"basic","1234567.00")`, `updateAll(2024-02-15)` → `containsExactly((1, basic, 1000.83, OPENED, 2024-02-15, []), (2, gold, 1000.00, OPENED, null, []), (3, basic, 1235595.81, OPENED, 2024-02-15, []))`; one `updateBalances` call with exactly that list (gold included).
5. **`updateAllKeepsWithdrawals`** — seed `(1, basic, 1000.00, OPENED, null, [Withdrawal(1, 100.00, 2024-01-15), Withdrawal(2, 50.00, 2024-01-20)])`, `updateAll(2024-02-01)` → `containsExactly((1, basic, 1000.83, OPENED, 2024-02-01, [same two withdrawals, same order]))`.
6. **`updateAllOnEmptyRepositoryReturnsEmptyList`** — no seed → `updateAll(2024-02-01)` empty; `getAll()` empty.
7. ~~**`updateAllRejectsNullAsOf`**~~ (dropped at Gate 1) — seed one deposit; `assertThatThrownBy(() -> service.updateAll(null))` `isInstanceOf(NullPointerException.class).hasMessage("asOf")`; `findAllForUpdateCalls == 0`, `updateBalancesCalls` empty.

### `HexagonalArchitectureTest` — new `applicationDependsOnNoFrameworkOrAdapter`
Same import as the existing test (extract a shared `JavaClasses` constant or repeat it).
```java
noClasses().that().resideInAPackage("org.ikigaidigital.timedeposit.application..")
    .should().dependOnClassesThat().resideInAnyPackage(
        "org.springframework..", "jakarta.persistence..", "jakarta.transaction..", "org.hibernate..",
        "org.ikigaidigital.timedeposit.adapter..", "org.ikigaidigital.timedeposit.config..",
        "org.ikigaidigital")   // exact package: legacy classes only via the InterestCalculator port
    .check(classes);
```
Passes. Sanity check (not committed): temporarily add Spring `@Service` to `TimeDepositService` → fails; revert.

**Expected Surefire count: 44 + 6 + 1 = 51**, 0 failures/errors/skips.

## 4. Implementation notes

### Service
```java
public List<Deposit> getAll() { return repository.findAll(); }

public List<Deposit> updateAll(LocalDate asOf) {
    List<Deposit> updated = interestCalculator.applyMonthlyInterest(repository.findAllForUpdate(), asOf);
    repository.updateBalances(updated);
    return updated;
}
```
- **Order is the repository's job** (port Javadoc); the service passes it through, the calculator keeps it (Step 3 contract (b)); Step 5's IT pins DB order.
- **Locked read only for update**: `updateAll` → `findAllForUpdate`; `getAll` → `findAll`.
- **Writes the whole list** in one `updateBalances` call (unchanged deposits included).
- **Returns the calculator's list as-is** (immutable, scale 2); no re-read.
- **No defaulting of `asOf`**: "today" from the `Clock` is the web adapter's job (Step 6).
- **No `@Transactional`, no Spring**: Step 6's `TransactionalUpdateAllBalances` decorates `UpdateAllBalancesUseCase`. Note for Step 6: register the service under its concrete type (or as `GetAllTimeDepositsUseCase`) and the decorator as the only `UpdateAllBalancesUseCase` bean, to avoid ambiguous injection. `getAll` needs no transaction if the Step 5 adapter join-fetches withdrawals and maps inside the adapter.

### Fake repository (nested `private static final class InMemoryTimeDepositRepository implements TimeDepositRepository`)
- State: `ArrayList<Deposit> stored` (seeded from varargs, in order); `int findAllCalls`, `int findAllForUpdateCalls`; `List<List<Deposit>> updateBalancesCalls`.
- `findAll()` / `findAllForUpdate()`: increment counter, return `List.copyOf(stored)`; no sorting.
- `updateBalances(list)`: add `List.copyOf(list)` to `updateBalancesCalls`; for each `u`, replace the stored deposit with the same id by `new Deposit(old.id(), old.planType(), u.balance(), old.openedDate(), u.lastInterestAppliedDate(), old.withdrawals())`.
- `stored()` → `List.copyOf(stored)`.

### Other
- Java 17 only. `import org.ikigaidigital.TimeDepositCalculator` in the test only (the new rule forbids it in `application` main code; tests excluded from the import).
- Ports are plain interfaces with Javadoc.

## 5. Commit message
`feat: add time deposit use cases and application service`

## 6. Done-when
- `./mvnw verify` green: Surefire 51/0/0/0; Failsafe "No tests to run."
- `grep -rE "org.springframework|jakarta\.(persistence|transaction)|org.hibernate" src/main/java/org/ikigaidigital/timedeposit/application` prints nothing.
- ArchUnit sanity check fails with a temporary `@Service`, green after revert.
- `git diff --stat HEAD -- src/main/java/org/ikigaidigital/*.java` empty.
- Commit holds 7 files: 4 main, `TimeDepositServiceTest.java`, `HexagonalArchitectureTest.java`, `ASSUMPTIONS.md`.

## 7. ASSUMPTIONS.md additions
Under `## API`:
```markdown
- **Order of deposits.**
  *Unclear:* the brief says "get all time deposits" but gives no order and no paging.
  *Assumed:* both endpoints return every deposit, ordered by id ascending, with no pagination.
  *Why:* a stable order makes responses predictable and testable; paging was not asked for.
```
Under `## Scope`:
```markdown
- **Updating all balances at once.**
  *Unclear:* the brief does not say how many deposits exist or whether updates must be batched.
  *Assumed:* one update call loads all deposits, applies one month of interest in memory and writes every balance back (unchanged ones included), then returns them.
  *Why:* simplest correct behaviour for the expected size. Chunked processing is a later change behind the same use case.
```
G9 (transaction + row locks) is added in Step 6, where it is wired.

## 8. Deviations from the plan
1. Application rule also forbids `jakarta.transaction..` and the exact legacy package `org.ikigaidigital` (enforces "legacy calculator only via `LegacyInterestCalculator`").
2. `getAll` test seeds in id order and asserts pass-through; ordering is the repository contract, pinned in Step 5 (Q2).
3. Three extra tests: null `asOf` (Q1), empty repository, mixed list (gold + whole-list write).
4. Two `ASSUMPTIONS.md` entries (G8, G14); G9 deferred to Step 6.

## 9. Open questions
1. Reject null `asOf` in `updateAll`? (a) **Recommended: yes** — `Objects.requireNonNull(asOf, "asOf")` + test 7; fails fast before any lock/write. (b) No check (6 service tests, 51 total).
2. Who guarantees id order? (a) **Recommended: the repository port contract**; service passes through; Step 5 IT pins it. (b) Service also sorts by id (duplicates the rule, hides an adapter missing `ORDER BY`).

## Decisions
- Q1: **no null check** in `updateAll` (user, Gate 1, after clarification). The brief's "optional date that defaults to today" is implemented in the web controller (Step 6: missing `asOfDate` → `LocalDate.now(clock)`) and tested there; the service always receives a concrete date. Drop test 7 and `Objects.requireNonNull` from section 4. **Service tests: 6; expected Surefire total: 51.**
- Q2: **repository port contract** guarantees id order; service passes it through (user, Gate 1).
- Design approved by the user at Gate 1, with the Q1 change above.

## Wrap-up
- Commit: `dedb5b9` — `feat: add time deposit use cases and application service` (7 files). Not pushed. Commit hook ran `./mvnw -q verify` green.
- Verify: Surefire 51/0/0/0 (20 + 22 + 1 + 6 + 2 ArchUnit); ArchUnit sanity check failed on a temporary `@Service`, green after revert.
- Review: no findings.
- Note for Step 6: register `TimeDepositService` under its concrete type / `GetAllTimeDepositsUseCase`, and the transactional decorator as the only `UpdateAllBalancesUseCase` bean.
