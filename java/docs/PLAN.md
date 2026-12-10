# Time Deposit kata — Plan

## Context

XA Bank's `TimeDepositCalculator` is correct and in production but has no API and no persistence.
We build that layer around it: a Spring Boot 3.5 service, hexagonal architecture, exactly two REST
endpoints defined contract-first in OpenAPI, PostgreSQL with Liquibase, and Testcontainers integration
tests. The legacy calculator is wrapped, never modified or re-implemented; its results are pinned by
literal-value tests. Interest calculation sits behind a domain port (`InterestCalculator`) whose only
implementation wraps the legacy calculator — that port is the extension point for future interest rules.

## Decisions

| # | Question | Answer |
|---|----------|--------|
| Q1 | How far should interest-calculation extensibility go? | **Port + legacy adapter only.** `InterestCalculator` domain port with one implementation, `LegacyInterestCalculator`, wrapping the frozen class. No second calculator, no selection flag. How future rules plug in is documented in `RUNNING.md` ("Extending interest calculation"). (Changed from an earlier choice of adding a Strategy implementation: not required by the brief, duplicates the legacy maths, adds risk to "results must be preserved".) |
| Q2 | What does the update endpoint return? | **200 with the updated deposits**, same schema as GET. |
| Q3 | Table/column naming? | **Quoted camelCase** exactly as in the brief (`"timeDeposits"."planType"`). |
| Q4 | Spring Boot version? | **3.5.x.** |
| Q5 | Optional ops extras? | **docker-compose (Postgres + app, with Dockerfile) + Actuator health only.** No CI. |
| Q6 | Where do run / Swagger instructions go? | **New `java/RUNNING.md`.** Both READMEs stay untouched (`java/README.md` is a copy of the brief); `AI_USAGE.md` links to `RUNNING.md`. |
| Q7 | Schema migration tool? | **Liquibase.** Formatted-SQL changelogs so quoted camelCase identifiers stay under our control; seed data in a changeset with `context:seed`. |
| Q8 | Withdrawal order in the response? | **`date ASC, id ASC`** (`@OrderBy("date ASC, id ASC")`). |
| Q9 | Mock-based controller test (`@WebMvcTest`)? | **No.** Web behaviour (response fields, default date via a fixed `Clock`, 400 on a bad date) is tested in `TimeDepositApiIT` only, to avoid duplicate tests. Unit tests stay for logic (calculator, wrapper, service with a fake repository) and ArchUnit. |

## Behaviour to preserve

Code is the source of truth. (Q) = looks like a bug, is the spec.

1. Age = `ChronoUnit.DAYS.between(openedDate, asOfDate)` on `LocalDate`. `asOf` before `openedDate` → negative age → no interest.
2. Outer gate `age > 30` wraps all plan checks. (Q) A `null` `planType` only throws when age > 30.
3. Plans: `student` 3% only while age < 366; `premium` 5% only when age > 45 (Q: nothing from day 31–45); `basic` 1%.
4. (Q) Plan types are case-sensitive `String.equals`; unknown values (`"Basic"`, `"gold"`) earn nothing.
5. Arithmetic is `double`: `balance * rate / 12`, rounded with `new BigDecimal(double).setScale(2, HALF_UP).doubleValue()`, then added with `double +`. Do not switch to `BigDecimal` arithmetic (e.g. student 6.00: double pays 0.01, exact decimal would pay 0.02).
6. (Q) `lastInterestAppliedDate` is set to `asOfDate` when raw (unrounded) interest > 0, even if it rounds to 0.00; not set when interest ≤ 0; an existing value is kept when no interest is paid; never read.
7. (Q) Negative balances get negative interest (basic −1200.00, age 31 → −1201.0), date not set.
8. (Q) Every call adds one month of interest. Running twice pays twice (compounds). No guard.
9. The list is mutated in place; each deposit is independent.
10. Withdrawals do not affect the calculation; they are stored and returned only.
11. `TimeDepositCalculator.java` is frozen byte-for-byte; `TimeDeposit.java` (its input type) is treated as frozen too.

## Assumptions (seed for ASSUMPTIONS.md)

Each step adds the lines it introduces. (G = gap in the brief; labels are for this plan only.)

- **G1 "Today":** injected `java.time.Clock`, zone from `app.time-zone`, default `UTC`.
- **G2 Date parameter:** query param `asOfDate`, ISO `yyyy-MM-dd`; malformed → 400 `application/problem+json`.
- **G3 Method/path:** `GET /time-deposits`; `POST /time-deposits/balance-updates` (POST because the call is not idempotent).
- **G4 Decimal precision:** `NUMERIC(19,2)`.
- **G5 double ↔ BigDecimal:** into the calculator `BigDecimal.doubleValue()`; back out `BigDecimal.valueOf(d).setScale(2, HALF_UP)`, removing binary-fraction artifacts (e.g. `1001.6600000000001` → `1001.66`). Calculator output itself is unchanged; only storage normalises it.
- **G6 Naming:** quoted identifiers matching the brief exactly.
- **G7 Withdrawals in response:** array of `{id, amount, date}`, ordered by `date`, then `id`.
- **G8 Deposit order:** by `id` ascending; no pagination ("all").
- **G9 Atomicity/concurrency:** whole update in one transaction; rows loaded `PESSIMISTIC_WRITE` (`SELECT … FOR UPDATE`), so concurrent runs serialise instead of losing updates. Both still pay, as the spec requires.
- **G10 planType:** free text, no enum; unknown values stored and earn nothing.
- **G11 Seed data:** a Liquibase changeset with `context:seed`, separate from the schema changesets (which have no context); app runs with `spring.liquibase.contexts=seed`, integration tests with a non-empty other context (e.g. `test`) so seeds are skipped. (An empty context list would run every changeset, seeds included.)
- **G12 IDs:** DB identity columns; seed scripts set IDs explicitly and reset the sequences.
- **G13 Security:** none; out of scope.
- **G14 Scale:** all deposits processed in memory in one transaction; chunking is a future change.
- **G15 Withdrawals:** do not reduce the balance (code ignores them).
- **G16 Single currency:** no currency column or code; balances, interest and withdrawals are all in the bank's one currency with 2 minor units (cents), matching the calculator's 2-dp rounding and `NUMERIC(19,2)`. No FX conversion.

## Architecture

**Stack:** Java 17 (`<java.version>17</java.version>` → `--release 17`), Spring Boot 3.5.x, Spring Web,
Bean Validation, springdoc-openapi UI, `openapi-generator-maven-plugin` 7.x, Spring Data JPA, PostgreSQL,
Liquibase (`liquibase-core`), Actuator (health only), Testcontainers (postgresql), ArchUnit.
Unit tests `*Test` via Surefire; integration tests `*IT` via Failsafe.

```
org.ikigaidigital                         TimeDeposit, TimeDepositCalculator   (legacy, untouched, not moved)
org.ikigaidigital.timedeposit
  domain.model            Deposit (record: Integer id, String planType, BigDecimal balance, LocalDate openedDate,
                          LocalDate lastInterestAppliedDate, List<Withdrawal> withdrawals), Withdrawal (record)
  domain.interest         InterestCalculator (port): List<Deposit> applyMonthlyInterest(List<Deposit>, LocalDate asOf)
                          LegacyInterestCalculator – Deposit → legacy TimeDeposit (same order), calls frozen
                                                     calculator, maps back by index, keeps withdrawals
                          MoneyConversion: toDouble(BigDecimal), toMoney(double)   (G5)
  application.port.in     GetAllTimeDepositsUseCase, UpdateAllBalancesUseCase (updateAll(LocalDate asOf))
  application.port.out    TimeDepositRepository: findAll(), findAllForUpdate(), updateBalances(List<Deposit>)
  application.service     TimeDepositService (plain Java, implements both use cases)
  adapter.in.web          TimeDepositController implements generated TimeDepositsApi; TimeDepositWebMapper
  adapter.out.persistence TimeDepositEntity, WithdrawalEntity, Spring Data repo (join fetch + FOR UPDATE variant),
                          JpaTimeDepositRepositoryAdapter, mapper
  config                  BeanConfig (Clock, InterestCalculator = LegacyInterestCalculator, service),
                          TransactionalUpdateAllBalances (decorator via TransactionTemplate — keeps application
                          free of Spring)
```

- **Wrapping:** the legacy calculator is called only from `LegacyInterestCalculator`. That adapter is the
  only place `double` and `BigDecimal` meet.
- **Extensibility:** `InterestCalculator` is the open/closed seam. The service depends only on the port; the
  implementation is chosen in one bean in `config`. Future rules plug in without touching the service, web,
  persistence or the frozen class:
  - new plan (e.g. `gold`) → a routing implementation (Composite) that sends new plans to new code and
    everything else to `LegacyInterestCalculator`;
  - withdrawals affecting interest → a Decorator around the current calculator (`Deposit` already carries
    withdrawals);
  - configurable rates → a new implementation reading a `RateProvider` port;
  - full rewrite → a new implementation that must pass the abstract literal contract test
    (`InterestCalculatorContract`) before the bean is switched.
- **Dependency rules (ArchUnit):** `domain` ↛ Spring, JPA, `application`, `adapter`; `application` ↛ Spring,
  JPA, `adapter`; adapters ↛ each other.
- **API:** contract-first from `src/main/resources/openapi/time-deposits.yaml` (OpenAPI 3.0.3), generator with
  `interfaceOnly`, `useSpringBoot3`, `openApiNullable=false`; springdoc serves Swagger UI from the static
  contract. `spring.mvc.problemdetails.enabled=true`.
- **Persistence:** Liquibase owns the schema (formatted-SQL changelogs); Hibernate `ddl-auto=validate`; quoted identifiers.
- **Ops:** multi-stage `Dockerfile` (Temurin 17 JRE, non-root); `docker-compose.yml` with Postgres 16
  (healthcheck) and the app depending on it; Actuator exposes `health` only.

## Steps

Each step = one atomic Conventional Commit, green on its own, and adds its own `ASSUMPTIONS.md` lines.

### Step 1 — Pin the legacy calculator with literal characterization tests
- **Goal:** characterization tests only; no production code change.
- **Files:** rewrite `src/test/java/org/ikigaidigital/TimeDepositCalculatorTest.java` (single-deposit cases as one `@ParameterizedTest` table); `pom.xml` gains test-scope `junit-jupiter-params` (Step 2 absorbs it into `spring-boot-starter-test`). (`ASSUMPTIONS.md` is created in Step 3 with its first real assumption, so no commit adds an empty file.)
- **Tests first:** values below are hand-calculated; the test-writer must run the legacy code once to confirm each and hard-code exactly what it prints.

  | Case | Input | Expected balance | Expected `lastInterestAppliedDate` |
  |---|---|---|---|
  | basic, age 45 | 1234567.00, opened 2024-01-01, as-of 2024-02-15 | 1235595.81 | 2024-02-15 |
  | student, age 45 | same | 1237653.42 | 2024-02-15 |
  | premium, age 45 | same | 1234567.0 | null |
  | premium, age 46 | as-of 2024-02-16 | 1239711.03 | 2024-02-16 |
  | basic, age 30 | 1000.00, opened 2024-01-01, as-of 2024-01-31 | 1000.0 | null |
  | basic, age 31 | as-of 2024-02-01 | 1000.83 | 2024-02-01 |
  | student, age 365 | 1000.00, as-of 2024-12-31 | 1002.5 | 2024-12-31 |
  | student, age 366 | 1000.00, as-of 2025-01-01 | 1000.0 | null |
  | unknown `"Basic"` | 1000.00, age 100 | 1000.0 | null |
  | unknown `"gold"` | 1000.00, age 100 | 1000.0 | null |
  | student, age 31, tiny | 1.00 | 1.0 | as-of date (raw > 0, rounds to 0.00) |
  | student, age 31, binary rounding | 6.00 | 6.01 (raw 0.015 is 0.01499… in double) | as-of date |
  | basic, age 31, zero | 0.0 | 0.0 | null |
  | basic, age 31, negative | −1200.00 | −1201.0 | null |
  | opened after as-of | 1000.00 | unchanged | null |
  | existing date, no interest | prior date 2023-12-01, age 10 | unchanged | 2023-12-01 kept |
  | run twice | basic 1000.00, as-of 2024-02-01, twice | 1001.66 | 2024-02-01 |
  | mixed list | several of the above in one call | each as its own row | each as its own row |
- **Commit:** `test: pin legacy TimeDepositCalculator behaviour with literal characterization tests`
- **Done when:** `mvn test` green; no diff on either legacy main class.

### Step 2 — Build baseline
- **Goal:** Maven wrapper, Spring Boot 3.5 parent, Java 17 release, Surefire/Failsafe split, application class. Nothing wired.
- **Files:** `mvnw`, `mvnw.cmd`, `.mvn/wrapper/*`, `pom.xml`, `src/main/java/org/ikigaidigital/timedeposit/TimeDepositApplication.java`, `src/main/resources/application.yml`.
- **Tests first:** none new; Step 1 tests must stay green (20). Drop the explicit `junit-jupiter-params` (now from `spring-boot-starter-test`) and configure Surefire to report `@ParameterizedTest` rows by display name.
- **Commit:** `build: add Maven wrapper and Spring Boot 3.5 baseline targeting Java 17`
- **Done when:** `./mvnw verify` green; the commit hook now runs the build.

### Step 3 — Domain model and legacy wrapper
- **Goal:** `Deposit`, `Withdrawal`, `InterestCalculator` port, `MoneyConversion`, `LegacyInterestCalculator`, ArchUnit domain rules.
- **Files:** `domain/model/*`, `domain/interest/{InterestCalculator,LegacyInterestCalculator,MoneyConversion}.java`, ArchUnit in `pom.xml`; create `ASSUMPTIONS.md` (intro + section headers, with G5, G15, G16 filled in); tests `domain/interest/InterestCalculatorContract.java` (abstract, literal cases — reusable by any future implementation), `LegacyInterestCalculatorTest extends InterestCalculatorContract`, `architecture/HexagonalArchitectureTest.java`.
- **Tests first:**
  - Contract: key Step 1 cases as `BigDecimal` (basic 1234567.00 → `new BigDecimal("1235595.81")`, date 2024-02-15; premium age 45 unchanged; student 1.00 → `1.00` with date set; student 6.00 → `6.01`; −1200.00 → `-1201.00`, date null; `"Basic"`/`"gold"` unchanged).
  - Order and withdrawals preserved; input list not mutated.
  - Binary-artifact normalisation: basic 1000.83, age 31 → legacy double `1001.6600000000001`, asserted as `new BigDecimal("1001.66")`.
  - ArchUnit: domain has no Spring/JPA dependencies.
- **Commit:** `feat: add domain model and InterestCalculator port wrapping the legacy calculator`
- **Done when:** unit tests green; legacy files unchanged.

### Step 4 — Application layer
- **Goal:** inbound ports, outbound `TimeDepositRepository` port, `TimeDepositService`.
- **Files:** `application/port/in/*`, `application/port/out/*`, `application/service/TimeDepositService.java`; test `TimeDepositServiceTest.java` (in-memory fake repo + legacy calculator); ArchUnit application rule.
- **Tests first:** `getAll` returns deposits in id order; `updateAll(2024-02-01)` on basic 1000.00 opened 2024-01-01 stores and returns `1000.83`, date 2024-02-01; twice → `1001.66`; `"gold"` unchanged; withdrawals untouched.
- **Commit:** `feat: add time deposit use cases and application service`
- **Done when:** unit tests green.

### Step 5 — Persistence adapter
- **Goal:** Liquibase schema, JPA entities, repository adapter.
- **Files:** `src/main/resources/db/changelog/db.changelog-master.yaml`; `db/changelog/changes/001-create-time-deposits-and-withdrawals.sql` (formatted SQL; quoted names, `NUMERIC(19,2)`, FK + index on `"timeDepositId"`); `adapter/out/persistence/*`; `src/test/.../TestcontainersConfiguration.java` (`@ServiceConnection` Postgres); `JpaTimeDepositRepositoryAdapterIT.java`; `application.yml` (datasource, Liquibase change-log, `ddl-auto=validate`).
- **Tests first (IT):** SQL-inserted rows map exactly (null date → null, `1000.50` → `new BigDecimal("1000.50")`); withdrawals ordered by date then id; deposits ordered by id; `updateBalances` writes only `balance` and `lastInterestAppliedDate`; Hibernate validate passes against the Liquibase schema.
- **Commit:** `feat: add PostgreSQL persistence adapter with Liquibase schema`
- **Done when:** `./mvnw verify` green with Docker running.

### Step 6 — Contract-first REST adapter, wiring and end-to-end test
- **Goal:** OpenAPI contract, generator, controller, Swagger UI, and the `config` wiring that makes it run (Clock from `app.time-zone`; `InterestCalculator` = `LegacyInterestCalculator`; service; `TransactionalUpdateAllBalances` decorator). Web behaviour is tested end-to-end only — no mock-based controller test (decision Q9).
- **Files:** `src/main/resources/openapi/time-deposits.yaml`; generator + springdoc in `pom.xml`; `adapter/in/web/{TimeDepositController,TimeDepositWebMapper}.java`; `config/*`; `application.yml` (`app.time-zone: UTC`); test `TimeDepositApiIT.java` (`@SpringBootTest(RANDOM_PORT)` + Testcontainers, `spring.liquibase.contexts=test`, own data inserted per test, a `@Primary` fixed `Clock` at 2025-06-30 from a test configuration).
- **Tests first (IT):**
  - `GET /time-deposits` → 200, deposits ordered by id, each with exactly `id`, `planType`, `balance`, `openedDate` (`"2024-01-01"`), `lastInterestAppliedDate` (null allowed), `withdrawals` (`{id, amount, date}`, ordered by date then id).
  - `POST /time-deposits/balance-updates?asOfDate=2024-02-15` → 200 with the updated deposits; basic 1234567.00 (opened 2024-01-01) becomes `1235595.81`, date 2024-02-15; a following GET shows it persisted; a second POST compounds.
  - `POST` without `asOfDate` → uses the fixed clock's date 2025-06-30 (literal expected balance and date for a deposit chosen so it earns interest on that date).
  - `asOfDate=2024-13-01` → 400 `application/problem+json`.
  - Exactly two business endpoints, via `RequestMappingHandlerMapping` (filtered to `adapter.in.web`) and `/v3/api-docs` paths count.
  - Swagger UI → 200.
- **Commit:** `feat: add contract-first REST API wired end-to-end with integration test`
- **Done when:** `./mvnw verify` green; generated sources compile.

### Step 7 — Seed data and local run
- **Goal:** seed data for manual use, and running the app locally against a Testcontainers Postgres.
- **Files:** `src/main/resources/db/changelog/seed/100-seed-time-deposits.sql` (formatted SQL, `context:seed`; mixed plans incl. basic 1234567.00 opened 2024-01-01, one `"gold"`, some withdrawals; resets identity sequences after explicit IDs) included from the master changelog; `application.yml` (`spring.liquibase.contexts: seed`); `src/test/.../TestTimeDepositApplication.java` (`SpringApplication.from(...).with(TestcontainersConfiguration.class)`); test `SeedDataIT.java`.
- **Tests first (IT):** with `spring.liquibase.contexts=seed`, GET returns the seeded deposits with their literal ids, plan types, balances and withdrawals; `TimeDepositApiIT` (contexts `test`) still sees no seed rows.
- **Commit:** `feat: add seed data and local run with Testcontainers`
- **Done when:** `./mvnw verify` green; `./mvnw spring-boot:test-run` shows the seeded data in Swagger UI.

### Step 8 — Container runtime and health
- **Goal:** Actuator (health only), `Dockerfile`, `docker-compose.yml`.
- **Files:** `pom.xml` (actuator), `application.yml` (`management.endpoints.web.exposure.include=health`), `Dockerfile`, `.dockerignore`, `docker-compose.yml`, test `HealthEndpointIT.java`.
- **Tests first:** `GET /actuator/health` → 200 `{"status":"UP"}`; OpenAPI paths still exactly two.
- **Commit:** `build: add Actuator health, Dockerfile and docker-compose for local run`
- **Done when:** `docker compose up --build` serves Swagger UI on `:8080`, health UP, POST works on seeded data.

### Step 9 — Documentation
- **Goal:**
  - `RUNNING.md`: prerequisites; `./mvnw verify`; `docker compose up --build`; `./mvnw spring-boot:test-run`; step-by-step Swagger UI use of both endpoints with example `asOfDate` and expected effect; an **"Extending interest calculation"** section (the `InterestCalculator` port, the Composite / Decorator / new-implementation paths from Architecture, and the contract test every new implementation must pass).
  - Final `ASSUMPTIONS.md` (G1–G16).
  - `AI_USAGE.md`: orchestrator + architect, test-writer, implementer, reviewer agents; hooks; `/plan-task` and `/deliver-step` skills; models; cost; one-line link to `RUNNING.md`.
  - READMEs untouched.
- **Files:** `RUNNING.md`, `ASSUMPTIONS.md`, `AI_USAGE.md`.
- **Tests first:** none (docs only); full build stays green.
- **Commit:** `docs: add run instructions, assumptions and AI usage notes`
- **Done when:** a fresh clone can follow `RUNNING.md` to call both endpoints via Swagger UI.

## Verification

1. `./mvnw verify` (Docker running): characterization tests, literal contract tests on the legacy wrapper,
   service and ArchUnit tests, Testcontainers ITs (persistence, end-to-end API, seed data, health).
2. `git diff --exit-code main -- src/main/java/org/ikigaidigital/TimeDepositCalculator.java src/main/java/org/ikigaidigital/TimeDeposit.java` → no changes.
3. `curl -s localhost:8080/v3/api-docs | jq '.paths | keys'` → only `["/time-deposits","/time-deposits/balance-updates"]`.
4. `docker compose up --build`, then in Swagger UI: GET seeded deposits; POST `asOfDate=2024-02-15` → seeded
   basic 1234567.00 opened 2024-01-01 becomes `1235595.81`; POST without date uses today (UTC); POST twice
   compounds; `/actuator/health` UP.
5. The `test-before-commit` hook runs `./mvnw verify` before every commit from Step 2 onward.
