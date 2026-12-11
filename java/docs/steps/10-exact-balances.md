# Step 10 — Keep exact calculator balances between runs and round only in the API (post-plan fix)

## 1. Plan reference
Not in `docs/PLAN.md` yet. Entry to add:

**Decisions table, new row:**
`| Q10 | Where are balances rounded to cents? | **Only in the API.** The web mapper uses `setScale(2, HALF_UP)`. The domain and the DB keep `BigDecimal.valueOf(calculator double)` with no rounding. `"timeDeposits"."balance"` becomes `NUMERIC` with no fixed scale (changeset 004). `"withdrawals"."amount"` stays `NUMERIC(19,2)`. (Changed after Step 9: rounding at storage drifted by one cent over chained runs.) |`

**Assumptions seed:** append "*(superseded by Step 10: `balance` is `NUMERIC` without scale)*" to G4, and "*(superseded by Step 10: back out as `BigDecimal.valueOf(d)` with no setScale; only the web adapter rounds)*" to G5. Architecture block: `MoneyConversion: toDouble(BigDecimal), toMoney(double)` → `toDouble(BigDecimal), toDecimal(double)`.

**New step after Step 9:**
```markdown
### Step 10 — Keep exact calculator balances between runs (post-plan fix)
- **Goal:** the original calculator rounds only the interest and carries its unrounded `double` balance from run to run. Our storage rounded the balance to cents, so chained runs drifted by one cent (simulation: 29,167 of 10,285,740 chained results; first case basic 17.93, run 8: 18.02000000000001 vs 18.01). Carry the exact value (`BigDecimal.valueOf(double)`) through the domain and the DB (`NUMERIC` without scale), and round to 2 decimals only in the JSON response. Withdrawal amounts are unchanged.
- **Files:** `MoneyConversion` (`toDecimal`, no setScale), `LegacyInterestCalculator` (extract `toLegacy`/`toDeposits`, no TODO comments), `InterestCalculator` Javadoc, `TimeDepositWebMapper` (round balance), `TimeDepositEntity` (no precision/scale on balance), new `db/changelog/changes/004-balance-numeric-without-scale.sql` included before the seed, OpenAPI `balance` description; tests: `TimeDepositCalculatorTest`, `InterestCalculatorContract`, `TimeDepositServiceTest`, `JpaTimeDepositRepositoryAdapterIT`, `TimeDepositApiIT`, `SeedDataIT`; docs: `ASSUMPTIONS.md`, `RUNNING.md`, `AI_USAGE.md`, this plan.
- **Tests first:** the contract expects `BigDecimal.valueOf(legacy double)` (e.g. `1000.0`, `1001.6600000000001`); 8 chained runs on basic 17.93 → `18.02000000000001` (port), JSON `18.02` with DB `18.02000000000001` (HTTP); persistence round trip of `1001.6600000000001`; changeset 004 in the changelog order.
- **Commit:** `fix: keep exact calculator balances between runs and round only in the API`
- **Done when:** `./mvnw verify` green (Surefire 54, Failsafe 25); legacy files unchanged; docker-compose shows cents in the API and exact values in `psql`, also on an existing volume.
```

**Problem (user-confirmed):** legacy line 29 rounds only the interest; the balance double is never rounded and is carried between runs. Our `toMoney` (`setScale(2)`) + `NUMERIC(19,2)` changed the next run's input. Simulation (12 chained runs, start 0.01..20000.00 step 0.07, rates 1/3/5%): 29,167 one-cent differences in 10,285,740; first: basic 17.93, run 8, legacy `18.02000000000001` vs ours `18.01`. Storing `BigDecimal.valueOf(double)` unscaled: 0 differences.

## 2. Files
Main under `src/main/java/org/ikigaidigital/timedeposit/`, tests under `src/test/java/org/ikigaidigital/timedeposit/` unless stated.

**Main**
- `domain/interest/MoneyConversion.java`: rename `toMoney` → `toDecimal(double v)` returning `BigDecimal.valueOf(v)` (no `setScale`); drop `RoundingMode` import. `toDouble` unchanged.
- `domain/interest/LegacyInterestCalculator.java`: body = `toLegacy(deposits)`, `calculator.updateBalance(...)`, `return toDeposits(deposits, legacy)`; both loops in `private static` methods; uses `toDecimal`. **Remove every `TODO`/`todo` comment** (incl. the user's uncommitted ones).
- `domain/interest/InterestCalculator.java`: Javadoc "every returned balance has scale 2" → "balances are returned exactly as calculated, not rounded (the next run starts from them; rounding for display belongs to the web adapter)".
- `adapter/in/web/TimeDepositWebMapper.java`: `.balance(deposit.balance().setScale(2, RoundingMode.HALF_UP))`. Withdrawal `amount` unchanged.
- `adapter/out/persistence/TimeDepositEntity.java`: balance → `@Column(name = "balance", nullable = false)` (no precision/scale).
- `src/main/resources/db/changelog/changes/004-balance-numeric-without-scale.sql` (new):
  ```sql
  --liquibase formatted sql

  --changeset time-deposit:004-balance-numeric-without-scale
  ALTER TABLE "timeDeposits" ALTER COLUMN "balance" TYPE NUMERIC;
  --rollback ALTER TABLE "timeDeposits" ALTER COLUMN "balance" TYPE NUMERIC(19,2);
  ```
- `db.changelog-master.yaml`: include `changes/004-balance-numeric-without-scale.sql` (`relativeToChangelogFile: true`) between the 001 include and the seed include.
- `src/main/resources/openapi/time-deposits.yaml` (Q3): `balance: { type: number, example: 1234567.00, description: 'Rounded to 2 decimal places (half up) for display. The stored balance is the calculator''s exact result.' }`.

**Tests:** `org/ikigaidigital/TimeDepositCalculatorTest.java` (+1, Q1), `domain/interest/InterestCalculatorContract.java`, `application/service/TimeDepositServiceTest.java`, `adapter/out/persistence/JpaTimeDepositRepositoryAdapterIT.java`, `adapter/in/web/TimeDepositApiIT.java`, `SeedDataIT.java`. Unchanged: `DepositTest`, `LegacyInterestCalculatorTest`, `HealthEndpointIT`, `HexagonalArchitectureTest`.

**Docs:** `ASSUMPTIONS.md`, `RUNNING.md`, `AI_USAGE.md`, `docs/PLAN.md`, this file.

Do not touch `TimeDepositCalculator.java`/`TimeDeposit.java`. Do not stage `README.md`.

## 3. Test cases
Every new balance literal is `BigDecimal.valueOf` of a double the legacy code produces (= `Double.toString`). Existing doubles are pinned in `TimeDepositCalculatorTest`; the test-writer confirms the 17.93 chain once by running the frozen calculator. Changed literals are a change of **scale**, not of results (`Deposit` equality uses `BigDecimal.equals`).

### 3.1 `TimeDepositCalculatorTest` (+1, Q1)
**`chainedRunsCarryTheUnroundedDoubleBalance`** — `new TimeDeposit(1, "basic", 17.93, 2024-01-01)`; `updateBalance(list, 2024-02-01)` 8 times on the same list, recording `getBalance()` after each → `containsExactly(17.94, 17.950000000000003, 17.960000000000004, 17.970000000000006, 17.980000000000008, 17.99000000000001, 18.00000000000001, 18.02000000000001)`; date 2024-02-01.

### 3.2 `InterestCalculatorContract` (22 → 23)
(a) CSV `expectedBalance` changes (input column unchanged):

| # | row | old | new |
|---|---|---|---|
| 3 | premium at age 45 earns nothing | 1234567.00 | **1234567.0** |
| 5 | basic at age 30 earns nothing | 1000.00 | **1000.0** |
| 7 | student at age 365 | 1002.50 | **1002.5** |
| 8 | student at age 366 earns nothing | 1000.00 | **1000.0** |
| 9 | plan type is case sensitive | 1000.00 | **1000.0** |
| 10 | unknown plan earns nothing | 1000.00 | **1000.0** |
| 11 | interest rounding to zero still sets date | 1.00 | **1.0** |
| 13 | zero balance earns nothing | 0.00 | **0.0** |
| 14 | negative balance gets negative interest | -1201.00 | **-1201.0** |
| 15 | opened after as-of earns nothing | 1000.00 | **1000.0** |
| 16 | existing date kept when no interest | 1000.00 | **1000.0** |
| 17 | rename to `binary artifact kept exactly` | 1001.66 | **1001.6600000000001** (confirm: 1000.83 in, basic, 2024-02-01) |

Unchanged rows: 1 (1235595.81), 2 (1237653.42), 4 (1239711.03), 6 (1000.83), 12 (6.01).
- (b) `preservesOrderAndIdsOfMixedList`: 5 → `"1235595.81"`, 4 → **`"1234567.0"`**, 3 → **`"1002.5"`**, 2 → **`"1000.0"`**, 1 → `"1000.83"`.
- (c), (d): unchanged.
- (f) `runningTwiceOnTheResultPaysTwice`: **`new BigDecimal("1001.6600000000001")`**.
- **New (g) `chainedRunsCarryTheExactBalance`**: `deposit(1, "basic", "17.93", OPENED, null)`; apply at 2024-02-01 and feed the result back, 8 calls; balances `containsExactly` `"17.94"`, `"17.950000000000003"`, `"17.960000000000004"`, `"17.970000000000006"`, `"17.980000000000008"`, `"17.99000000000001"`, `"18.00000000000001"`, `"18.02000000000001"` (as `new BigDecimal`); final element equals `new Deposit(1, "basic", new BigDecimal("18.02000000000001"), OPENED, 2024-02-01, List.of())`. Old code gives `18.01` → red for the right reason.

### 3.3 `TimeDepositServiceTest` (6; 2 literals change)
- `updateAllTwiceCompounds`: `"1001.66"` → **`"1001.6600000000001"`**.
- `updateAllProcessesEveryDepositInRepositoryOrder`: deposit 2 (gold) `"1000.00"` → **`"1000.0"`**.

### 3.4 `JpaTimeDepositRepositoryAdapterIT` (9 → 10)
- Test 1: ids `"001-create-time-deposits", "002-create-withdrawals", "003-index-withdrawals-time-deposit-id", "004-balance-numeric-without-scale"`; plus
  ```sql
  SELECT column_name || ':' || coalesce(numeric_precision::text,'-') || ',' || coalesce(numeric_scale::text,'-')
  FROM information_schema.columns
  WHERE table_name IN ('timeDeposits','withdrawals') AND data_type = 'numeric'
  ORDER BY table_name, column_name
  ```
  → `containsExactly("balance:-,-", "amount:19,2")`.
- Test 2: deposit inserted as `"1000.5"` → **`d(1, "basic", "1000.5", …)`** (was `"1000.50"`); withdrawal `"100"` still `"100.00"`; premium still `"1234567.00"`.
- **New test 10 `updateBalancesStoresTheExactValueAndSkipsValueEqualRows`**: insert `deposit(1,'basic','2024-01-01',null,'1000.83')`, `deposit(2,'premium','2024-01-01','2023-12-01','2000.00')`; `updateBalances(List.of(new Deposit(1,"basic",new BigDecimal("1001.6600000000001"),2024-01-01,2024-02-01,List.of()), new Deposit(2,"premium",new BigDecimal("2000.0"),2024-01-01,2023-12-01,List.of())))`; `flush(); clear();` → `findAll()` `containsExactly(d(1,"basic","1001.6600000000001","2024-01-01","2024-02-01",List.of()), d(2,"premium","2000.00","2024-01-01","2023-12-01",List.of()))`; `jdbc.queryForList("SELECT \"balance\"::text FROM \"timeDeposits\" ORDER BY \"id\"", String.class)` → `containsExactly("1001.6600000000001", "2000.00")`.

### 3.5 `TimeDepositApiIT` (8 → 9)
- All existing JSON literals unchanged (display rounding gives `1000.00`, `1002.50`, `1234567.00`, `1001.66`).
- `postTwiceCompounds`: add `jdbc.queryForObject("SELECT \"balance\"::text FROM \"timeDeposits\" WHERE \"id\" = 1", String.class)` equals `"1001.6600000000001"`.
- **New `chainedPostsCarryTheExactBalanceAndShowCents`** (Q2): `deposit(1,'basic','2024-01-01',null,'17.93')`; `POST ?asOfDate=2024-02-01` 8 times; 8th body equals `[{"id":1,"planType":"basic","balance":18.02,"openedDate":"2024-01-01","lastInterestAppliedDate":"2024-02-01","withdrawals":[]}]`; DB text for id 1 equals `"18.02000000000001"`.

### 3.6 `SeedDataIT`
Test 2: `containsExactly("001-create-time-deposits", "002-create-withdrawals", "003-index-withdrawals-time-deposit-id", "004-balance-numeric-without-scale", "100-seed-time-deposits")`. Test 1 GET literal unchanged.

### Counts
Surefire **54** = 21 + 23 + 1 + 6 + 3. Failsafe **25** = 10 + 9 + 3 + 3.

Red before implementation: contract rows above + (b), (f), (g); 2 service tests; persistence tests 1, 2, 10; API `postTwiceCompounds` (DB assertion) and the chain test; SeedDataIT test 2. The Q1 calculator test passes immediately (characterization).

## 4. Implementation notes
- **Exact round trip:** `BigDecimal.valueOf(d)` uses `Double.toString` (shortest decimal that converts back to the same double), so `toDecimal(d).doubleValue() == d` for every finite `d`; run N+1 gets exactly run N's double.
- **API never shows a wrong cent:** each addition adds ≤ ½ ulp; below 10^9 an ulp ≤ 1.2·10^-7, so even 10,000 runs stay under 6·10^-4 < 0.005. Typical noise ~10^-14.
- **Hibernate validate** checks only the column type, not precision/scale; drop them on the entity anyway. No `columnDefinition`.
- **Unchanged rows aren't rewritten:** `BigDecimalJavaType.areEqual` uses `compareTo`, so `1000.00` → `1000.0` with the same date isn't dirty (test 10). A row whose date changes but value doesn't (student 1.00) stores `1.0` — same value. No new code.
- **Values ≥ 10^7:** `BigDecimal.valueOf(1.0E7)` has scale −6; Postgres stores `10000000`; web mapper prints `10000000.00`. No action.
- **Liquibase:** new changeset (editing 001 would break checksums on existing volumes). On an existing volume 004 runs after `100-seed`; Postgres relaxes the typmod; old values keep their scale. Rollback is lossy (acceptable).
- **`LegacyInterestCalculator` target shape:**
  ```java
  public List<Deposit> applyMonthlyInterest(List<Deposit> deposits, LocalDate asOf) {
      List<TimeDeposit> legacy = toLegacy(deposits);
      calculator.updateBalance(legacy, asOf);
      return toDeposits(deposits, legacy);
  }
  ```
  `toDeposits` returns `List.copyOf(...)`; mapping by index.
- **User's "why not use double?" TODO:** answered here, not in code — the domain uses `BigDecimal` because the brief's columns are Decimal and JPA/JSON map it cleanly; conversion is now lossless both ways; only `MoneyConversion` touches `double`.
- JDBC checks use `::text` to see exactly what Postgres stores.

## 5. Doc text
### ASSUMPTIONS.md
Replace "Converting between decimal balances and the calculator's `double`" with:
```markdown
- **Converting between decimal balances and the calculator's `double`.**
  *Unclear:* the brief stores balances as Decimal, but the existing calculator works in `double`, and the brief does not say how to convert or where to round.
  *Assumed:* a balance enters the calculator as `BigDecimal.doubleValue()` and comes back as `BigDecimal.valueOf(double)`, without rounding. The service and the database keep exactly the calculator's result (for example `1001.6600000000001`), and the next run starts from that same `double`. Only the API rounds `balance` to 2 decimal places (half up) when it writes JSON, so it shows `1001.66`.
  *Why:* in production the calculator carries its unrounded `double` balance from run to run; it rounds only the interest. Rounding the stored balance to cents gave the same result for a single run but drifted over chained runs: in a simulation of 12 monthly runs for start balances 0.01 to 20000.00 at 1%, 3% and 5%, 29,167 of 10,285,740 results differed by one cent (first case: basic 17.93, eighth run, calculator `18.02000000000001`, cent-rounded storage `18.01`). `BigDecimal.valueOf` uses the shortest decimal that converts back to the same `double`, so the round trip is exact and the same simulation shows no differences. The binary noise is far below a cent (each run adds at most half a unit in the last place, under 1.2·10^-7 for balances below 10^9), so rounding for display always shows the correct cent.
```
Replace "Column types and precision" with:
```markdown
- **Column types and precision.**
  *Unclear:* the brief says Integer, String, Date and Decimal but gives no database types or precision.
  *Assumed:* PostgreSQL `INTEGER` ids, `VARCHAR(255)` for `planType`, `DATE` for dates, `NUMERIC` without a fixed precision or scale for `balance`, and `NUMERIC(19,2)` for `amount`. The `balance` column was first created as `NUMERIC(19,2)` and is widened by a later Liquibase changeset, so existing databases are migrated in place.
  *Why:* `balance` stores the calculator's exact result, which can have more than 2 decimal places (see "Money and precision"); `NUMERIC` keeps any decimal exactly and is still a Decimal. Withdrawal amounts are never touched by the calculator, so 2 decimal places match the single 2-decimal currency; 19 digits leave ample headroom.
```

### RUNNING.md
- Build table: 52 → **54**; 23 → **25**.
- After the "After that, step 3 …" paragraph add:
  ````markdown
  The API rounds `balance` to 2 decimal places. The database keeps the calculator's exact result: after
  the two POSTs without a date above, the API shows deposit 5 as `1001.66`, while its `"balance"` column
  holds `1001.6600000000001`. The next run starts from that exact value, as the original calculator does
  with its `double`; storing cents instead would drift by a cent over some chains of runs (see
  [ASSUMPTIONS.md](ASSUMPTIONS.md), "Money and precision"). With docker-compose:

  ```
  docker compose exec postgres psql -U timedeposit -d timedeposit -c 'SELECT "id", "balance" FROM "timeDeposits" ORDER BY "id"'
  ```
  ````
- Option A, after the `down -v` block: "Starting a newer version on an existing volume applies any new schema changesets in place (for example changeset 004, which widens `balance` to `NUMERIC`)."
- Project structure: `adapter/in/web/` line ends "…, mapper (rounds `balance` to 2 decimals for JSON)"; POST flow ends "→ commit → response (balances rounded to 2 decimals)".
- Extending rule 2 → "Keep the port's contract: a new list with the same size and order; the input is not modified; balances are returned exactly as calculated, not rounded to cents (the next run starts from them; only the web adapter rounds, for display); `id`, `planType`, `openedDate` and `withdrawals` are passed through unchanged."
- Extending rule 3: "The 22 inherited cases" → "The 23 inherited cases".
- Tests table: `TimeDepositCalculatorTest` 21 (add "8 chained runs"); `LegacyInterestCalculatorTest` 23 ("the same cases through the port as `BigDecimal.valueOf` of the calculator's `double` (not rounded), plus order, withdrawals, input not modified, 8 chained runs"); `JpaTimeDepositRepositoryAdapterIT` 10 (add ", exact unrounded balance stored"); `TimeDepositApiIT` 9 (add ", balance shown in cents while the database keeps the exact value, 8 chained POSTs").

### AI_USAGE.md
- First "wrong" bullet: "Normalising to cents happens only at the storage boundary (Step 3)." → "Step 3 normalised it to cents at the storage boundary; Step 10 later found that this was wrong (see below)."
- New last bullet in "Where the AI was wrong or was corrected":
  ```markdown
  - **Cents between runs (found by the user, Step 10).** The plan rounded every balance to cents before
    storing it (`setScale(2)`, `NUMERIC(19,2)`), assuming this only removed binary noise. Single runs
    matched and every test passed, but the original calculator carries its unrounded `double` balance from
    run to run. The user questioned the rounding; a simulation of 12 chained monthly runs (start balances
    0.01 to 20000.00 in steps of 0.07, at 1%, 3% and 5%) found 29,167 one-cent differences in 10,285,740
    results (first: basic 17.93, run 8: original `18.02000000000001`, ours `18.01`). Step 10 stores the
    exact value (`NUMERIC` without scale) and rounds only in the API; the same simulation then shows no
    differences. Tests now chain 8 runs through the port and through HTTP.
  ```
- Decisions list: add "- **Step 10:** store the calculator's exact value (unscaled `NUMERIC`), round only for display in the API; withdrawal amounts stay `NUMERIC(19,2)`."
- "nine design files" → "ten design files".
- Commit table: step 9 → `` `0e9d297` ``; add `| 10 | (this commit) | fix: keep exact calculator balances between runs and round only in the API |`.

## 6. Commit message
`fix: keep exact calculator balances between runs and round only in the API`

## 7. Done-when
**Automated**
- `./mvnw verify` green with Docker: Surefire 54/0/0/0, Failsafe 25/0/0/0.
- `git diff --exit-code HEAD -- src/main/java/org/ikigaidigital/TimeDeposit*.java` empty (check via directory glob; the hook blocks naming the calculator file).
- `grep -rni todo src/main/java/org/ikigaidigital/timedeposit/domain/interest/` prints nothing.
- `grep -rn "setScale" src/main/java/org/ikigaidigital/timedeposit` matches only `TimeDepositWebMapper`.
- Liquibase logs 4 schema changesets on a fresh database.

**Manual (from `java/`)**
- M1 existing volume: create a `pgdata` volume with the previous commit if none exists, then `docker compose up --build -d`; app starts; changelog order `…, 100-seed-time-deposits, 004-balance-numeric-without-scale`; `\d "timeDeposits"` shows `balance numeric`.
- M2 fresh volume: `docker compose down -v && docker compose up --build -d`; GET equals the RUNNING.md seed literal byte for byte.
- M3 two POSTs without a date: GET id 5 = `1001.66`; `psql` (RUNNING.md command) id 5 = `1001.6600000000001`, ids 4 and 6 = `5000.00` / `1000.00`.
- M4 `docker compose down -v`; nothing left behind.

## 8. Deviations from the plan
1. New post-plan step; reverses G4 and G5 (plan text annotated, not rewritten).
2. Existing expected values in `InterestCalculatorContract` and `TimeDepositServiceTest` change scale only; every new literal is `BigDecimal.valueOf` of the same legacy double. Contract row 17 renamed.
3. New characterization test in `TimeDepositCalculatorTest` (Q1).
4. Extra assertions: column precision/scale; value-equal rows not rewritten; DB check in `postTwiceCompounds`.
5. OpenAPI `balance` description (Q3).
6. `LegacyInterestCalculator` refactor (extract methods, remove TODOs) folded in at the user's request; no behaviour change.
7. Entity drops `precision/scale` on `balance`.

## 9. Open questions
1. Pin the raw legacy chain in `TimeDepositCalculatorTest`? (a) **Recommended: yes.** (b) No.
2. End-to-end 8-POST chain test in `TimeDepositApiIT`? (a) **Recommended: yes.** (b) No.
3. Document display rounding in the OpenAPI `balance` description? (a) **Recommended: yes.** (b) No.

## Decisions
- Q1: **Yes** — raw legacy chain pinned in `TimeDepositCalculatorTest` (user, Gate 1).
- Q2: **Yes** — 8-POST HTTP chain test in `TimeDepositApiIT` (user, Gate 1).
- Q3: **Yes** — OpenAPI `balance` description (user, Gate 1).
- Remove all TODO comments in `LegacyInterestCalculator` after the fix (user request when starting the step).
- Design approved by the user at Gate 1.
- Gate 2 (user): review minor applied — `docs/PLAN.md` G16 and the Step 3/Step 4 test lines annotated as superseded by Step 10.

## Wrap-up
- Commit: `f98076c` — `fix: keep exact calculator balances between runs and round only in the API`. Not pushed. Commit hook ran `./mvnw -q verify` green.
- Verify (Docker): Surefire 54/0/0/0, Failsafe 25/0/0/0. Legacy `TimeDeposit*.java` unchanged; no TODO comments; `setScale` only in `TimeDepositWebMapper`.
- Tests-first: the raw-chain characterization test passed immediately; 17 unit + 6 IT failures, all for the expected reasons (scale, `18.01` vs `18.02000000000001`, missing changeset 004).
- Manual: M1 (existing volume migrated in place; 004 after 100-seed; old rows kept), M2 (seed GET byte-identical), M3 (API `1001.66`, DB `1001.6600000000001`, unchanged rows not rewritten), M4 (cleaned up) passed.
- Review: no blocker/major; one minor (stale PLAN wording) applied before the commit.
