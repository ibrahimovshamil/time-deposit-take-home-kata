# Step 7 — Seed data and local run with Testcontainers

## 1. Plan reference
> ### Step 7 — Seed data and local run
> - **Goal:** seed data for manual use, and running the app locally against a Testcontainers Postgres.
> - **Files:** `src/main/resources/db/changelog/seed/100-seed-time-deposits.sql` (formatted SQL, `context:seed`; mixed plans incl. basic 1234567.00 opened 2024-01-01, one `"gold"`, some withdrawals; resets identity sequences after explicit IDs) included from the master changelog; `application.yml` (`spring.liquibase.contexts: seed`); `src/test/.../TestTimeDepositApplication.java` (`SpringApplication.from(...).with(TestcontainersConfiguration.class)`); test `SeedDataIT.java`.
> - **Tests first (IT):** with `spring.liquibase.contexts=seed`, GET returns the seeded deposits with literal ids, plan types, balances and withdrawals; `TimeDepositApiIT` (contexts `test`) still sees no seed rows.
> - **Commit:** `feat: add seed data and local run with Testcontainers`
> - **Done when:** `./mvnw verify` green; `./mvnw spring-boot:test-run` shows the seeded data in Swagger UI.

Carried over: G11 (seed via `context:seed`, ITs use `test`), G12 (explicit ids, then reset sequences).

## 2. Files
Root: `/Users/shamilibrahimov/Desktop/interviews/time-deposit-take-home-kata/java`
- `src/main/resources/db/changelog/seed/100-seed-time-deposits.sql` (new): one changeset, `context:seed`, explicit ids, identity restart, rollback.
- `src/main/resources/db/changelog/db.changelog-master.yaml` (change): second `include` for `seed/100-seed-time-deposits.sql` after the schema include, `relativeToChangelogFile: true`.
- `src/main/resources/application.yml` (change): `contexts: seed` under `spring.liquibase`.
- `src/test/java/org/ikigaidigital/timedeposit/TestTimeDepositApplication.java` (new).
- `src/test/java/org/ikigaidigital/timedeposit/SeedDataIT.java` (new): 3 tests.
- `ASSUMPTIONS.md` (change): one entry (section 7).
- Do not touch: legacy classes, `domain/**`, `application/**`, `adapter/**`, `config/**`, `TestcontainersConfiguration`, `TimeDepositApiIT`, `JpaTimeDepositRepositoryAdapterIT`, `pom.xml`.

## 3. Test cases

### `SeedDataIT` setup
```java
@SpringBootTest(webEnvironment = RANDOM_PORT)          // no property override: uses application.yml's contexts=seed
@Import(TestcontainersConfiguration.class)
class SeedDataIT {
    @Autowired TestRestTemplate rest; @Autowired JdbcTemplate jdbc; @Autowired Environment environment;
    @AfterEach void removeNonSeedRows() {
        jdbc.update("DELETE FROM \"withdrawals\" WHERE \"id\" > 4");
        jdbc.update("DELETE FROM \"timeDeposits\" WHERE \"id\" > 6");
    }
}
```
- `spring.liquibase.contexts` deliberately unset: tests the real default used by local run and compose.
- Own Spring context → own container; no leakage to/from other ITs. Cleanup keeps the seed intact regardless of order.
- GET helper as in Step 6 (`Accept: application/json`, `String` body), whole raw body vs one-line literal.

### Tests (Failsafe +3)
1. **`getReturnsTheSeededDepositsAndWithdrawals`** — `GET /time-deposits` → 200, body exactly:
   `[{"id":1,"planType":"basic","balance":1234567.00,"openedDate":"2024-01-01","lastInterestAppliedDate":null,"withdrawals":[{"id":1,"amount":100.00,"date":"2024-01-15"},{"id":2,"amount":250.50,"date":"2024-02-01"}]},{"id":2,"planType":"student","balance":1234567.00,"openedDate":"2024-01-01","lastInterestAppliedDate":null,"withdrawals":[{"id":3,"amount":1000.00,"date":"2024-01-20"}]},{"id":3,"planType":"premium","balance":1234567.00,"openedDate":"2023-06-15","lastInterestAppliedDate":"2024-01-15","withdrawals":[]},{"id":4,"planType":"student","balance":5000.00,"openedDate":"2022-06-01","lastInterestAppliedDate":null,"withdrawals":[]},{"id":5,"planType":"basic","balance":1000.00,"openedDate":"2024-02-01","lastInterestAppliedDate":null,"withdrawals":[]},{"id":6,"planType":"gold","balance":1000.00,"openedDate":"2023-01-01","lastInterestAppliedDate":null,"withdrawals":[{"id":4,"amount":50.00,"date":"2023-06-01"}]}]`
2. **`liquibaseRunsSchemaThenSeedWithSeedContextByDefault`** — `environment.getProperty("spring.liquibase.contexts")` equals `"seed"`; `SELECT id FROM databasechangelog ORDER BY orderexecuted` `containsExactly("001-create-time-deposits", "002-create-withdrawals", "003-index-withdrawals-time-deposit-id", "100-seed-time-deposits")`.
3. **`identitySequencesContinueAfterSeededIds`** — `INSERT INTO "timeDeposits" ("planType","openedDate","balance") VALUES ('basic', DATE '2024-01-01', 1.00) RETURNING "id"` → `7`; then `INSERT INTO "withdrawals" ("timeDepositId","amount","date") VALUES (7, 1.00, DATE '2024-01-02') RETURNING "id"` → `5`. (Without the restart both fail with duplicate key.)

"ITs see no seed rows": covered by existing assertions (persistence IT's 3-id `containsExactly` under `contexts=test`; API IT whole-body literals). No change to those files.

**Expected counts:** Surefire **52**/0/0/0 (unchanged). Failsafe **20**/0/0/0 (9 + 8 + 3).

## 4. Implementation notes

### Seed SQL (`seed/100-seed-time-deposits.sql`)
```sql
--liquibase formatted sql

--changeset time-deposit:100-seed-time-deposits context:seed
INSERT INTO "timeDeposits" ("id", "planType", "openedDate", "lastInterestAppliedDate", "balance") VALUES
    (1, 'basic',   DATE '2024-01-01', NULL,              1234567.00),
    (2, 'student', DATE '2024-01-01', NULL,              1234567.00),
    (3, 'premium', DATE '2023-06-15', DATE '2024-01-15', 1234567.00),
    (4, 'student', DATE '2022-06-01', NULL,              5000.00),
    (5, 'basic',   DATE '2024-02-01', NULL,              1000.00),
    (6, 'gold',    DATE '2023-01-01', NULL,              1000.00);
INSERT INTO "withdrawals" ("id", "timeDepositId", "amount", "date") VALUES
    (1, 1, 100.00,  DATE '2024-01-15'),
    (2, 1, 250.50,  DATE '2024-02-01'),
    (3, 2, 1000.00, DATE '2024-01-20'),
    (4, 6, 50.00,   DATE '2023-06-01');
ALTER TABLE "timeDeposits" ALTER COLUMN "id" RESTART WITH 7;
ALTER TABLE "withdrawals" ALTER COLUMN "id" RESTART WITH 5;
--rollback DELETE FROM "withdrawals" WHERE "id" IN (1, 2, 3, 4);
--rollback DELETE FROM "timeDeposits" WHERE "id" IN (1, 2, 3, 4, 5, 6);
```
- Explicit ids + `GENERATED BY DEFAULT` don't advance the sequence → literal `RESTART WITH max+1` (test 3 pins it). Adding a row means bumping the restart value and test 3.
- Rollback deletes only seeded ids (FK order); doesn't rewind sequences.
- `context:seed` is valid in Boot 3.5's Liquibase 4.x.
- What each row shows with `asOfDate=2024-02-15` (Swagger example):

  | id | Row | Result on 2024-02-15 | Why |
  |---|---|---|---|
  | 1 | basic, age 45 | 1235595.81 | Step 1 confirmed |
  | 2 | student, age 45 | 1237653.42 | Step 1 confirmed |
  | 3 | premium, age 245 | 1239711.03 | Same as Step 1 "premium age 46" (same balance, age > 45) |
  | 4 | student, age > 365 | unchanged | student only while age < 366 |
  | 5 | basic, age 14 | unchanged | no interest at age ≤ 30 |
  | 6 | gold | unchanged | unknown plan type |

  Step 9's `RUNNING.md` should quote only these confirmed values.
- No dependency on today: tests assert only loaded rows.

### Context default (`application.yml`)
```yaml
  liquibase:
    change-log: classpath:db/changelog/db.changelog-master.yaml
    contexts: seed
```
Context-less changesets always run, so `seed` = schema + seed. ITs pass `test`, so the seed is skipped. Same default for `spring-boot:test-run`, `spring-boot:run` and Step 8 compose. Real deployment opts out with `SPRING_LIQUIBASE_CONTEXTS=prod` (documented in `ASSUMPTIONS.md`; Step 9 adds a line to `RUNNING.md`).

### `TestTimeDepositApplication`
```java
package org.ikigaidigital.timedeposit;

public class TestTimeDepositApplication {
    public static void main(String[] args) {
        SpringApplication.from(TimeDepositApplication::main)
                .with(TestcontainersConfiguration.class)
                .run(args);
    }
}
```
- `spring-boot:test-run` (Boot ≥ 3.1) runs test-compile and finds this main class. If detection picks the wrong class, use `-Dspring-boot.run.main-class=org.ikigaidigital.timedeposit.TestTimeDepositApplication` and report it rather than adding pom config.
- `@ServiceConnection` container replaces the localhost datasource; app on 8080; Swagger UI at `http://localhost:8080/swagger-ui/index.html`. No devtools.
- Surefire: name matches `**/Test*.java` but has no `@Test` → count stays 52. Failsafe only `*IT`. ArchUnit uses `DO_NOT_INCLUDE_TESTS`.

### Other
Java 17 only. Single-line expected JSON. Test 3 uses inline `RETURNING` SQL (no copied helpers).

## 5. Commit message
`feat: add seed data and local run with Testcontainers`

## 6. Done-when
- `./mvnw verify` green with Docker: Surefire 52/0/0/0, Failsafe 20/0/0/0.
- SeedDataIT context log shows 4 changesets; persistence and API contexts 3.
- Manual: `./mvnw spring-boot:test-run` starts on 8080; Swagger GET returns the 6 seeded deposits; POST `asOfDate=2024-02-15` → ids 1–3 = 1235595.81, 1237653.42, 1239711.03; ids 4–6 unchanged.
- `git diff --stat HEAD -- src/main/java` empty.
- Commit holds 6 files: master changelog, seed SQL, `application.yml`, `TestTimeDepositApplication.java`, `SeedDataIT.java`, `ASSUMPTIONS.md`.

## 7. ASSUMPTIONS.md addition
Under `## Persistence`, after "Ids":
```markdown
- **Seed data.**
  *Unclear:* the brief says seeding the database is our job and not an endpoint, but gives no data and no rule for when it is loaded.
  *Assumed:* six invented sample deposits (ids 1–6) and four withdrawals (ids 1–4) covering every plan, the age limits (≤ 30 days, student ≥ 366 days) and an unknown plan type (`gold`). They are loaded by a Liquibase changeset with context `seed`, kept apart from the schema changesets, which have no context and always run. The app runs with `spring.liquibase.contexts=seed` by default (local run and docker-compose). Integration tests run with context `test`, so they start from empty tables. A real deployment would set another context (e.g. `SPRING_LIQUIBASE_CONTEXTS=prod`) to skip the seed. After the seeded ids, the identity sequences restart at the next free id.
  *Why:* the API has something to show straight away, and production data and tests never get sample rows by accident. A non-matching context is needed to skip the seed, because an empty context list runs every changeset.
```

## 8. Deviations from the plan
1. `SeedDataIT` relies on the `application.yml` default instead of setting `contexts=seed`; asserts the property value (test 2).
2. Two extra tests: changelog order + context default (test 2), identity sequences continue (test 3, proves G12).
3. "API IT sees no seed rows" covered by existing assertions; no file change.
4. More seed rows than the plan's minimum (student, premium, student > 365, basic age 14) so each rule is visible with one `asOfDate`.

## 9. Open questions
1. Should `SeedDataIT` also POST `asOfDate=2024-02-15` and assert literal results? (a) **Recommended: no** — values already pinned (Steps 1, 3, 6); POST mutates shared seed. (b) Yes, one combined GET+POST test with `@TestMethodOrder`.
2. Seed loads by default (`contexts: seed` in `application.yml`, compose too)? (a) **Recommended: yes** — production opts out via env var. (b) Only in a `local` profile; compose needs `SPRING_PROFILES_ACTIVE=local`.

## Decisions
- Q1: **No POST in `SeedDataIT`** (user, Gate 1): GET-only, 3 tests as specified.
- Q2: **Seed loads by default** (user, Gate 1): `spring.liquibase.contexts: seed` in `application.yml`; production opts out via `SPRING_LIQUIBASE_CONTEXTS`.
- Design approved by the user at Gate 1.

## Wrap-up
- Commit: `ba37314` — `feat: add seed data and local run with Testcontainers` (6 files). Not pushed. Commit hook ran `./mvnw -q verify` green.
- Verify (Docker): Surefire 52/0/0/0, Failsafe 20/0/0/0 (9 persistence + 8 API + 3 seed). `src/main/java` unchanged.
- Tests-first check: all 3 `SeedDataIT` tests failed only for missing seed/context (`[]`, contexts `null`, id `1`).
- Manual done-when (implementer): `./mvnw spring-boot:test-run` detected `TestTimeDepositApplication` without a main-class override; GET returned the 6 seeded rows (identical to test 1 literal); Swagger UI 200; POST `asOfDate=2024-02-15` → ids 1–3 = 1235595.81, 1237653.42, 1239711.03 (date 2024-02-15), ids 4–6 unchanged (date null). App stopped; no containers left.
- Review: no findings.
- Next: Step 8 — Actuator health, Dockerfile, docker-compose, `HealthEndpointIT`.
