# Step 9 — Documentation

## 1. Plan reference
> ### Step 9: Documentation
> - **Goal:**
>   - `RUNNING.md`: prerequisites; `./mvnw verify`; `docker compose up --build`; `./mvnw spring-boot:test-run`; step-by-step Swagger UI use of both endpoints with example `asOfDate` and expected effect; an **"Extending interest calculation"** section (the `InterestCalculator` port, the Composite / Decorator / new-implementation paths from Architecture, and the contract test every new implementation must pass).
>   - Final `ASSUMPTIONS.md` (G1–G16).
>   - `AI_USAGE.md`: orchestrator + architect, test-writer, implementer, reviewer agents; hooks; `/plan-task` and `/deliver-step` skills; models; cost; one-line link to `RUNNING.md`.
>   - READMEs untouched.
> - **Files:** `RUNNING.md`, `ASSUMPTIONS.md`, `AI_USAGE.md`.
> - **Tests first:** none (docs only); full build stays green.
> - **Commit:** `docs: add run instructions, assumptions and AI usage notes`
> - **Done when:** a fresh clone can follow `RUNNING.md` to call both endpoints via Swagger UI.

**Goal:** a reviewer can build, run and call both endpoints from `RUNNING.md`; `ASSUMPTIONS.md` covers every gap from G1–G16; `AI_USAGE.md` describes the harness truthfully, including models and cost.

## 2. Files
Relative to `java/`.
- `RUNNING.md` (new): full text in 3a.
- `AI_USAGE.md` (new): full text in 3b; two placeholders (main-session model, cost) filled from Q4.
- `ASSUMPTIONS.md` (change): 3 entries (3c). Nothing else changes.
- `docs/steps/09-docs.md` (this file).
- Housekeeping outside the plan (Q1–Q3): `../.gitignore`, `docs/PLAN.md`, `docs/steps/01–08`; `README.md` (brief copy) per Q2.
- Do not touch `src/**`, `pom.xml`, `Dockerfile`, `docker-compose.yml`, `.dockerignore`, `.claude/**`, `CLAUDE.md`, `../README.md`.

## 3. Test cases
No automated tests (a docs test would duplicate `SeedDataIT`/`TimeDepositApiIT`). Docs are checked by running every command (section 6, M1–M15).

### 3a. `RUNNING.md` (full text)

````markdown
# Running the Time Deposit service

How to build, test and run the service, and how to call its two endpoints from Swagger UI.
Run every command from this `java/` folder. Assumptions are in [ASSUMPTIONS.md](ASSUMPTIONS.md);
how AI was used is in [AI_USAGE.md](AI_USAGE.md).

## Prerequisites

- **JDK 17 or newer.** The build compiles for Java 17 (`--release 17`); it was developed on JDK 21.
- **Docker, running.** Needed by the integration tests (Testcontainers), by `./mvnw spring-boot:test-run`
  and by docker-compose. Not needed for `./mvnw -q test`.
- **No Maven install needed.** `./mvnw` (Windows: `mvnw.cmd`) downloads Maven 3.9.11 on first use.
- Optional: `curl` and `jq` for the command-line examples.

## Build and test

| Command | What it runs | Docker |
|---|---|---|
| `./mvnw -q test` | 52 unit tests (Surefire): calculator characterization, interest contract, service, ArchUnit | no |
| `./mvnw verify` | the unit tests, then 23 integration tests (Failsafe) against PostgreSQL 16 in Testcontainers; builds `target/time-deposit-kata-1.0-SNAPSHOT.jar` | yes |

The REST interface (`TimeDepositsApi`) and its DTOs are generated during the build from
`src/main/resources/openapi/time-deposits.yaml` into `target/generated-sources/openapi`. Change the
contract, not the generated code.

## Run the service

Choose one option. Each one serves on `http://localhost:8080` (so run only one at a time) and loads the
seed data (six deposits) into an empty database.

### A. docker-compose: PostgreSQL and the app in containers

```
docker compose up --build
```

This starts PostgreSQL 16 and the app. The app image is built from the `Dockerfile`, and tests are
skipped inside the image build. The app starts once Postgres reports healthy. Data lives in the named
volume `pgdata`, so interest already paid survives `docker compose down`. To start again from the seed:

```
docker compose down -v
docker compose up --build
```

### B. Local JVM with a throwaway PostgreSQL (Testcontainers)

```
./mvnw spring-boot:test-run
```

This runs `TestTimeDepositApplication` (in `src/test`), which starts a `postgres:16-alpine` container
and connects the app to it. The database is deleted when the app stops (Ctrl+C), so every start
begins from the seed.

### C. Local JVM against your own PostgreSQL

`./mvnw spring-boot:run` uses the datasource in `src/main/resources/application.yml`:
`jdbc:postgresql://localhost:5432/timedeposit`, user `timedeposit`, password `timedeposit`.
One way to provide that database:

```
docker run --rm -d --name timedeposit-db -p 5432:5432 \
  -e POSTGRES_DB=timedeposit -e POSTGRES_USER=timedeposit -e POSTGRES_PASSWORD=timedeposit \
  postgres:16-alpine
# wait a few seconds for PostgreSQL to accept connections, then:
./mvnw spring-boot:run
```

Stop the app with Ctrl+C, then run `docker stop timedeposit-db` (the container and its data are removed).

## Call the endpoints in Swagger UI

Open <http://localhost:8080/swagger-ui/index.html>. It shows the contract
(`/openapi/time-deposits.yaml`, "Time Deposits API") with two operations under **TimeDeposits**.

1. **`GET /time-deposits`**: *Try it out*, then *Execute*. Returns every deposit, ordered by id, with its
   withdrawals.
2. **`POST /time-deposits/balance-updates`**: *Try it out*, set `asOfDate` to `2024-02-15`, then *Execute*.
   This applies one month of interest to every deposit and returns all deposits after the update, in the
   same shape as the GET.
3. The same POST with `asOfDate` cleared uses **today's date in UTC**.
4. Each POST pays again, even with the same date. There is no guard, because the calculator works this
   way. To get back to the seed, see "Run the service".

Starting from a fresh seed, step 2 gives:

| id | planType | openedDate | balance in seed | after POST `asOfDate=2024-02-15` | why |
|---|---|---|---|---|---|
| 1 | basic | 2024-01-01 | 1234567.00 | **1235595.81**, `lastInterestAppliedDate` 2024-02-15 | age 45 > 30: 1% a year, one month |
| 2 | student | 2024-01-01 | 1234567.00 | **1237653.42**, 2024-02-15 | age 45, under 366: 3% a year, one month |
| 3 | premium | 2023-06-15 | 1234567.00 (last applied 2024-01-15) | **1239711.03**, 2024-02-15 | age 245 > 45: 5% a year, one month |
| 4 | student | 2022-06-01 | 5000.00 | unchanged, `null` | student earns only while age < 366 |
| 5 | basic | 2024-02-01 | 1000.00 | unchanged, `null` | age 14: nothing at age ≤ 30 |
| 6 | gold | 2023-01-01 | 1000.00 | unchanged, `null` | unknown plan type earns nothing |

Withdrawals (deposit 1: 100.00 on 2024-01-15 and 250.50 on 2024-02-01; deposit 2: 1000.00 on
2024-01-20; deposit 6: 50.00 on 2023-06-01) are returned unchanged and do not affect the calculation.

After that, step 3 (no date, any day from 2025 on) changes deposit 5 to **1000.83** with
`lastInterestAppliedDate` = today. Deposits 1 and 3 earn another month. Deposits 2, 4 and 6 stay the
same (deposit 2 is now older than 365 days). Running step 3 again changes deposit 5 to **1001.66**.

## The same with curl

```
curl -s localhost:8080/time-deposits
curl -s -X POST 'localhost:8080/time-deposits/balance-updates?asOfDate=2024-02-15'
curl -s -X POST localhost:8080/time-deposits/balance-updates
curl -s -i -X POST 'localhost:8080/time-deposits/balance-updates?asOfDate=2024-13-01'
```

On a fresh seed the GET returns exactly:

```
[{"id":1,"planType":"basic","balance":1234567.00,"openedDate":"2024-01-01","lastInterestAppliedDate":null,"withdrawals":[{"id":1,"amount":100.00,"date":"2024-01-15"},{"id":2,"amount":250.50,"date":"2024-02-01"}]},{"id":2,"planType":"student","balance":1234567.00,"openedDate":"2024-01-01","lastInterestAppliedDate":null,"withdrawals":[{"id":3,"amount":1000.00,"date":"2024-01-20"}]},{"id":3,"planType":"premium","balance":1234567.00,"openedDate":"2023-06-15","lastInterestAppliedDate":"2024-01-15","withdrawals":[]},{"id":4,"planType":"student","balance":5000.00,"openedDate":"2022-06-01","lastInterestAppliedDate":null,"withdrawals":[]},{"id":5,"planType":"basic","balance":1000.00,"openedDate":"2024-02-01","lastInterestAppliedDate":null,"withdrawals":[]},{"id":6,"planType":"gold","balance":1000.00,"openedDate":"2023-01-01","lastInterestAppliedDate":null,"withdrawals":[{"id":4,"amount":50.00,"date":"2023-06-01"}]}]
```

A malformed date (last command) returns `400` with `Content-Type: application/problem+json`, including
`"status":400`, `"title":"Bad Request"` and `"instance":"/time-deposits/balance-updates"`. Nothing is
updated.

## Other URLs (not business endpoints)

| URL | What |
|---|---|
| `/swagger-ui/index.html` | Swagger UI on the static contract |
| `/openapi/time-deposits.yaml` | the contract the code is generated from |
| `/v3/api-docs` | OpenAPI document springdoc builds from the running code |
| `/actuator/health` | `{"status":"UP"}` (503 `{"status":"DOWN"}` when the database is down); the only Actuator endpoint exposed |

Check that there are exactly two business endpoints:

```
curl -s localhost:8080/v3/api-docs | jq -c '.paths | keys'
# ["/time-deposits","/time-deposits/balance-updates"]
```

## Configuration

| Property (environment variable) | Default | Effect |
|---|---|---|
| `app.time-zone` (`APP_TIME_ZONE`) | `UTC` | time zone of "today" when `asOfDate` is missing |
| `spring.liquibase.contexts` (`SPRING_LIQUIBASE_CONTEXTS`) | `seed` | `seed` loads the sample data after the schema; any other value (for example `prod`) loads only the schema. Do not set it to empty: an empty list runs every changeset, the seed included. The seed loads once per database. |
| `spring.datasource.url` / `username` / `password` (`SPRING_DATASOURCE_URL` / `_USERNAME` / `_PASSWORD`) | `jdbc:postgresql://localhost:5432/timedeposit`, `timedeposit`, `timedeposit` | database connection; docker-compose points the URL at its `postgres` service |

## Project structure

Hexagonal architecture. The legacy calculator is wrapped, not changed and not moved.

```
src/main/java/org/ikigaidigital/
  TimeDeposit.java, TimeDepositCalculator.java   original code, frozen byte for byte
  timedeposit/
    domain/model/              Deposit, Withdrawal (records)
    domain/interest/           InterestCalculator (port), LegacyInterestCalculator (wraps the frozen
                               calculator), MoneyConversion (the only place double meets BigDecimal)
    application/port/in/       GetAllTimeDepositsUseCase, UpdateAllBalancesUseCase
    application/port/out/      TimeDepositRepository
    application/service/       TimeDepositService (plain Java, no Spring)
    adapter/in/web/            TimeDepositController (implements the generated TimeDepositsApi), mapper
    adapter/out/persistence/   JPA entities, Spring Data repository, JpaTimeDepositRepositoryAdapter
    config/                    BeanConfig (wiring), TransactionalUpdateAllBalances, WebConfig
src/main/resources/
  openapi/time-deposits.yaml   the API contract
  db/changelog/                Liquibase: changes/ (schema, always), seed/ (context "seed")
```

What happens on `POST /time-deposits/balance-updates`:
controller (uses today from the `Clock` if there is no date) → `TransactionalUpdateAllBalances` (one
transaction) → `TimeDepositService` → repository `findAllForUpdate` (deposit rows locked) →
`InterestCalculator` (`LegacyInterestCalculator` → frozen `TimeDepositCalculator`) → repository
`updateBalances` (only `balance` and `lastInterestAppliedDate`) → commit → response.

ArchUnit (`HexagonalArchitectureTest`) enforces three rules: `domain` uses no Spring/JPA and no outer
layer; `application` uses no Spring/JPA, adapters or legacy classes; the adapters do not depend on
each other.

## Extending interest calculation

`InterestCalculator` (`domain/interest`) is the extension point. The service depends only on this port,
and one bean in `config/BeanConfig.interestCalculator()` chooses the implementation. New rules never
touch `TimeDepositCalculator`, the service, the web adapter or the persistence adapter.

| Change | How |
|---|---|
| A new plan (for example `gold`) | A routing implementation (Composite) sends deposits of the new plan to new code and all others to `LegacyInterestCalculator`, keeping the input order. The legacy calculator treats every deposit independently, so it can be called per deposit or per group. |
| Withdrawals affect interest | A Decorator around the current calculator. `Deposit` already carries its withdrawals. |
| Configurable rates | A new implementation that reads rates from a new port (for example a `RateProvider`). |
| Full rewrite of the legacy rules | A new implementation that must pass `InterestCalculatorContract` before the bean is switched. |

Wiring sketch (`GoldInterestCalculator` and `PlanRoutingInterestCalculator` do not exist; they are examples):

```java
@Bean
InterestCalculator interestCalculator() {
    InterestCalculator legacy = new LegacyInterestCalculator(new TimeDepositCalculator());
    return new PlanRoutingInterestCalculator(Map.of("gold", new GoldInterestCalculator()), legacy);
}
```

Rules for any new implementation:
1. Put it in `domain/interest`, in plain Java (ArchUnit fails the build on Spring/JPA imports).
2. Keep the port's contract: a new list with the same size and order; the input is not modified; every
   balance has scale 2; `id`, `planType`, `openedDate` and `withdrawals` are passed through unchanged.
3. If it computes interest for existing plans, add a test `class XTest extends InterestCalculatorContract`.
   The 22 inherited cases are literal values from the legacy calculator and must pass unchanged.
   Write new rules as new literal-value tests; never repeat the formula in a test.
4. The contract uses `gold` as its example of an unknown plan. Adding a real `gold` plan is a deliberate
   change of results: change that row in the same commit as the business decision, so the difference is
   visible in review.

## How the tests prove the results did not change

| Test | Count | What it pins |
|---|---|---|
| `TimeDepositCalculatorTest` | 20 | the frozen calculator on raw `double`s: plan rules, age limits, rounding quirks, "run twice pays twice", null plan type; every expected value is a literal printed by one run of the original code |
| `LegacyInterestCalculatorTest` (extends `InterestCalculatorContract`) | 22 | the same cases through the port as `BigDecimal`, plus order, withdrawals, input not modified |
| `DepositTest` | 1 | the withdrawals list is copied defensively |
| `TimeDepositServiceTest` | 6 | use cases with an in-memory repository and the real legacy calculator |
| `HexagonalArchitectureTest` | 3 | ArchUnit layer rules |
| `JpaTimeDepositRepositoryAdapterIT` | 9 | schema from Liquibase, exact mapping and ordering, only balance/date written, row lock proven |
| `TimeDepositApiIT` | 8 | HTTP end to end: whole JSON bodies, default date from a fixed `Clock`, 400 problem+json, exactly two endpoints, Swagger UI |
| `SeedDataIT` | 3 | seed contents, changelog order, identity sequences continue after the seed |
| `HealthEndpointIT` | 3 | health `UP`, only health exposed, database check `UP` |

Unit tests run with `./mvnw -q test`. The `*IT` classes run in `./mvnw verify` against a real
PostgreSQL 16 (Testcontainers, not H2).
````

### 3b. `AI_USAGE.md` (full text)
Placeholders `[FILL IN …]` replaced from Q4 before the commit.

````markdown
# AI usage

The project was built with **Claude Code** (Anthropic's CLI agent) as the harness, using several
agents with fixed roles, human approval gates and two safety hooks. The whole setup is in this folder
and checked in: `CLAUDE.md` and `.claude/`. How to run the result: [RUNNING.md](RUNNING.md).

## Models and cost

| Role | Defined in | Model | Tools |
|---|---|---|---|
| Orchestrator | the main Claude Code session, driven by `/plan-task` and `/deliver-step` | [FILL IN: model of the main session] | all; limited by the hooks |
| architect | `.claude/agents/architect.md` | `opus` | Read, Grep, Glob; `permissionMode: plan` (read-only) |
| test-writer | `.claude/agents/test-writer.md` | `sonnet` | Read, Grep, Glob, Write, Edit, Bash |
| implementer | `.claude/agents/implementer.md` | `sonnet` | Read, Grep, Glob, Write, Edit, Bash |
| reviewer | `.claude/agents/reviewer.md` | `opus`, `effort: high` | Read, Grep, Glob (read-only) |

`opus` and `sonnet` are Claude Code model aliases set in each agent's front matter. At run time they
resolve to the current Claude Opus and Claude Sonnet models.

**Cost:** Claude Code Pro subscription, so there was no per-token billing. Token usage by model, from
Claude Code's `/usage`:

| Model | Input | Output | Cache read | Cache write |
|---|---|---|---|---|
| `claude-opus-5-5` | 19.7k | 552.3k | 54.5m | 2.0m |
| `claude-sonnet-5-5` | 7.0k | 104.2k | 2.4m | 491.7k |
| `claude-haiku-5-5` | 76.9k | 5.6k | 0 | 0 |

Haiku is not assigned to any agent above; Claude Code uses it for its own small background tasks.

## Setup

### Project rules: `CLAUDE.md`
Every agent loads this file. It holds the commands (`./mvnw verify`, `./mvnw -q test`); the Java 17
target; the frozen calculator; "tests assert literal values, never recompute the formula";
"exactly two business endpoints"; "never commit or push without the user's approval"; the list of
calculator behaviours that look like bugs but are the spec; the hexagonal rules; and "one plan step
= one Conventional Commit".

### Agents
- **architect**: designs and never edits. In mode TASK it writes the whole plan from the brief and the
  code. In mode STEP it designs one step: files, test cases with literal expected values, notes, open
  questions, deviations from the plan.
- **test-writer**: writes the step's tests from the approved design, before the production code
  exists. Expected values for existing behaviour come from running the original code once.
- **implementer**: makes the smallest change that turns those tests green. It does not edit tests
  and stops to report when the design is unclear.
- **reviewer**: a fresh context that checks the step's diff against the design, the plan and
  `CLAUDE.md`. It reports only correctness problems (blocker / major / minor) and no style comments.

### Skills (slash commands)
- **`/plan-task`**: the architect (mode TASK) proposes a plan. The orchestrator asks the user the open
  questions, the answers go back to the architect, and the result is written to
  [docs/PLAN.md](docs/PLAN.md) for the user to approve.
- **`/deliver-step N`**: builds one plan step through the agents, with two user gates (see Workflow).

### Hooks (`.claude/settings.json`, `.claude/hooks/`)
- **`protect-legacy.sh`** (before Edit/Write/MultiEdit/NotebookEdit/Bash): blocks any edit to
  `TimeDepositCalculator.java`, and Bash commands that would modify, move or delete it.
- **`test-before-commit.sh`** (before Bash): before any `git commit`, runs `./mvnw -q verify` (unit and
  Testcontainers integration tests) and blocks the commit if it fails.

Local files (`.claude/settings.local.json`, `.claude/tmp/`) are git-ignored.

## Workflow per step

1. **architect** designs the step and saves it as `docs/steps/NN-<slug>.md`.
2. **Gate 1 (user):** the user reads the design, answers its open questions and approves it. The
   answers are written into the design file ("Decisions").
3. **test-writer** writes the tests. The orchestrator checks that they fail only because the feature
   is missing (pure characterization tests pass straight away).
4. **implementer** writes the code.
5. **Orchestrator** runs `./mvnw verify` itself (up to 2 fix rounds, then it asks the user).
6. **reviewer** reviews the full diff (`.claude/tmp/review.diff`). Blocker/major findings go back for
   a fix (up to 2 rounds). Minor findings go to the user.
7. **Gate 2 (user):** `git status`, summary, verify and review results, commit message. Only on
   "commit" does the orchestrator stage the step's files and commit (the hook runs the build again).
   Nothing is pushed by an agent.
8. The commit hash and review notes are appended to the design file ("Wrap-up").

The plan and the nine design files ([docs/PLAN.md](docs/PLAN.md), [docs/steps/](docs/steps/)) are the
full record of the work: what each agent proposed, what the user decided, and how each step ended.

| Step | Commit | Message |
|---|---|---|
| 1 | `4e00063` | test: pin legacy TimeDepositCalculator behaviour with literal characterization tests |
| 2 | `88fc78b` | build: add Maven wrapper and Spring Boot 3.5 baseline targeting Java 17 |
| 3 | `bbbccb3` | feat: add domain model and InterestCalculator port wrapping the legacy calculator |
| 4 | `dedb5b9` | feat: add time deposit use cases and application service |
| 5 | `8dc6d40` | feat: add PostgreSQL persistence adapter with Liquibase schema |
| 6 | `461f201` | feat: add contract-first REST API wired end-to-end with integration test |
| 7 | `ba37314` | feat: add seed data and local run with Testcontainers |
| 8 | `c20d992` | build: add Actuator health, Dockerfile and docker-compose for local run |
| 9 | (this commit) | docs: add run instructions, assumptions and AI usage notes |

## Decisions made by the human at the gates

The architect gave a recommendation for every open question. The user accepted most of them and
overrode some:

- **Plan:** extensibility kept to the `InterestCalculator` port with only the legacy adapter. An
  earlier choice to add a second (Strategy) implementation was dropped: the brief does not require it,
  and it would duplicate the legacy maths. Other choices: update returns 200 with the deposits;
  quoted camelCase names; Boot 3.5; compose and health only (no CI); Liquibase; withdrawals ordered by
  date then id; no mock-based controller test.
- **Step 1:** pin the null-`planType` behaviour too (NPE only at age > 30). At Gate 2 the user asked
  for the single-deposit cases to become one parameterized table, and moved `ASSUMPTIONS.md` to Step 3
  so that no commit adds an empty file.
- **Step 2:** Maven 3.9.11 in the wrapper; no empty context-loads test.
- **Step 3:** the contract covers all 17 cases (not only key ones); plain ArchUnit.
- **Step 4:** *overrode the recommendation*: no null check on the date in the service. The "defaults
  to today" rule belongs to the web adapter.
- **Step 5:** prove the row lock in an integration test; require the caller's transaction (`MANDATORY`).
- **Step 6:** *overrode the recommendation*: Bean Validation enabled in the generated API. Whole-body
  JSON assertions; `@Primary` transactional decorator.
- **Step 7:** seed loads by default; no POST in the seed test.
- **Step 8:** *overrode the recommendation*: named Postgres volume, so data survives `docker compose down`.

## Where the AI was wrong or was corrected

- **Hand calculations were not trusted.** The plan expected `1001.66` for "run twice". Running the
  original code printed `1001.6600000000001`, and that is the literal in the characterization test.
  Normalising to cents happens only at the storage boundary (Step 3). The "student, age 45" case is a
  half-cent tie; it was marked at risk and confirmed by running (`1237653.42`).
- **Step 1 review:** the old Surefire reported parameterized rows by index, not by name. This was fixed
  in Step 2's build.
- **Step 5:** the first implementation missed `updatable = false` on `planType`, which the design
  required. It was found in the first fix round and added before the commit.
- **Step 5 review:** the lock test checked with `FOR UPDATE NOWAIT`, so it would not detect a downgrade
  to a shared lock. It was changed to `FOR SHARE NOWAIT` and proven with a mutation (`PESSIMISTIC_READ`
  makes it fail).
- **Step 6 review:** `ASSUMPTIONS.md` said `SELECT … FOR UPDATE`; PostgreSQL actually runs
  `PESSIMISTIC_WRITE` as `FOR NO KEY UPDATE`, and the wording was fixed. The OpenAPI generator also put
  `application/problem+json` on the 200 response; the contract was changed so that the 200 response
  produces only `application/json`.

## How the output was checked

- **Literal values from the real code:** expected values for existing behaviour come from running the
  original calculator once, never from the formula.
- **Tests first, red for the right reason:** for example, `SeedDataIT` failed only because the seed was
  missing, and `HealthEndpointIT` failed only because the Actuator types were missing.
- **Sanity mutations:** each ArchUnit rule was broken on purpose once (a Spring annotation in the domain
  and in the application layer, and a controller referencing the persistence adapter) to see it fail,
  then reverted. The lock test was proven the same way.
- **Independent verification:** the orchestrator re-runs `./mvnw verify` itself rather than trusting the
  implementer, and the reviewer starts with a fresh context.
- **Manual end-to-end checks:** `spring-boot:test-run` (Step 7), docker-compose (Step 8) and every
  command in `RUNNING.md` (Step 9) were run and their output compared with the documented values.
- **Frozen file:** `git diff` on `TimeDepositCalculator.java` is empty at every step.

## Limitations

- Some rules are prompt instructions, not enforced: "the test-writer only touches `src/test`" and "the
  implementer does not edit tests". The reviewer and the user at Gate 2 check them on the diff.
- `protect-legacy.sh` guards only `TimeDepositCalculator.java`. `TimeDeposit.java` is frozen by
  convention. The Bash check matches patterns, so it is a guard rail, not a sandbox. The final proof
  is the empty `git diff`.
- `test-before-commit.sh` runs only for commits made through Claude Code, not from a plain terminal.
  It needs Docker and takes a few minutes.
- The gates make each step slower, deliberately: every design and every commit was read and approved
  by a person.
````

### 3c. `ASSUMPTIONS.md` additions (exact text)
Coverage: G1–G9, G11, G12, G14, G15, G16 present. Missing: G10 (plan types), G13 (security), plus "updating more than once" (brief gap the code answers). Not added: `lastInterestAppliedDate` rounding quirk, negative balances, null planType (spec quirks pinned by tests).

Under `## Calculation behaviour`, after "Withdrawals do not change the balance or the interest.":
```markdown
- **Plan types.**
  *Unclear:* the brief lists `basic`, `student` and `premium` but does not say how `planType` is stored or whether other values are allowed.
  *Assumed:* `planType` is free text (`VARCHAR(255) NOT NULL`), with no enum and no check constraint. It is matched exactly as the calculator does: case-sensitive, so values such as `Basic` or `gold` are stored and returned but earn nothing.
  *Why:* the calculator defines the rules and already treats unknown values as "earns nothing"; an enum would reject or rewrite data the code accepts. A new plan then needs a new interest rule, not a schema change.

- **Updating more than once.**
  *Unclear:* the brief does not say what happens when balances are updated twice for the same month or the same date.
  *Assumed:* every call pays one more month of interest, even with the same `asOfDate`. There is no "already paid" guard; `lastInterestAppliedDate` is written but never checked.
  *Why:* the calculator works this way and its results must be preserved. Preventing double payment is the job of whoever schedules the update.
```
Under `## Scope`, after "Updating all balances at once.":
```markdown
- **Security.**
  *Unclear:* the brief says nothing about authentication or authorisation.
  *Assumed:* none. Both endpoints, Swagger UI and the health endpoint are open.
  *Why:* not asked for. Security can be added as a web-layer concern (for example Spring Security) without touching the domain or application code.
```

## 4. Implementation notes
- Write the three files as given; no code changes; no test-writer phase.
- Every number comes from a committed test or manual check (GET literal = `SeedDataIT` test 1; 1235595.81 / 1237653.42 / 1239711.03 = Steps 7–8 manual; 1000.83 → 1001.66 = contract cases; 52 = 20+22+1+6+3, 23 = 9+8+3+3).
- The id 5 "no date" example assumes today is after 2025-01-01.
- No compounded values quoted for ids 1 and 3.
- 400 response: only the fields `TimeDepositApiIT` pins.

## 5. Open questions
1. How to commit `docs/PLAN.md`, `docs/steps/01–08`, `../.gitignore`? (a) **Recommended:** three commits — `build: ignore local Claude Code settings and temp files`; `docs: add implementation plan and per-step design records`; then the Step 9 commit (incl. `docs/steps/09-docs.md`). (b) Everything in the Step 9 commit. (c) Only the three docs; keep `docs/` local (AI_USAGE drops links).
2. `java/README.md` (brief copy)? (a) **Recommended:** don't commit. (b) Commit.
3. (withdrawn — see Decisions Q3)
4. Models and cost for `AI_USAGE.md`: main-session model; plan or API spend; tokens if known. Approximate is fine, labelled as such.

## 6. Done-when
**Automated**
- `./mvnw verify` green: Surefire 52/0/0/0, Failsafe 23/0/0/0 (commit hook runs it again).
- `git diff --stat HEAD -- src pom.xml Dockerfile docker-compose.yml .dockerignore .claude CLAUDE.md` empty.
- Every relative link in `RUNNING.md` and `AI_USAGE.md` points to a file tracked at the Step 9 commit.
- `ASSUMPTIONS.md` has the 3 new entries, no duplicates.
- `AI_USAGE.md` has no `[FILL IN` left.

**Manual** (from `java/`)
- M1 `docker compose down -v`, `docker compose up --build -d`; health `{"status":"UP"}`.
- M2 GET byte-identical to the RUNNING.md literal.
- M3 api-docs paths exactly two.
- M4 `/swagger-ui/index.html` and `/openapi/time-deposits.yaml` → 200.
- M5 POST `asOfDate=2024-02-15` → ids 1–3 = 1235595.81 / 1237653.42 / 1239711.03, date 2024-02-15; ids 4–6 unchanged, `null`.
- M6 POST without date: id 5 = `1000.83`, date = `date -u +%F`; ids 1 and 3 changed; ids 2, 4, 6 unchanged.
- M7 POST without date again: id 5 = `1001.66`.
- M8 malformed date (`curl -i`): 400, `application/problem+json`, three documented fields; next GET equals M7 body.
- M9 `docker compose down`, `docker compose up -d`: GET equals M7 body. Then `docker compose down -v`.
- M10 `./mvnw spring-boot:test-run`: GET equals the seed literal; stop.
- M11 Option C `docker run …` + `./mvnw spring-boot:run`: GET equals the seed literal; stop app; `docker stop timedeposit-db`.
- M12 Option C fresh container + `SPRING_LIQUIBASE_CONTEXTS=prod ./mvnw spring-boot:run`: GET `[]`; stop both.
- M13 **User:** Swagger UI GET and POST `asOfDate=2024-02-15` once; results match the table.
- M14 Optional after commit: M1–M5 from a fresh local `git clone` in the scratchpad.
- M15 No containers or volumes left behind.

## 7. Commit messages
- Step commit: `docs: add run instructions, assumptions and AI usage notes`
- If Q1 (a): first `build: ignore local Claude Code settings and temp files`, then `docs: add implementation plan and per-step design records`.

## 8. Deviations from the plan
1. `RUNNING.md` adds curl examples, option C, configuration, project structure and a testing table.
2. `AI_USAGE.md` adds gate decisions, AI mistakes and corrections, verification practices, limitations and a commit table.
3. `ASSUMPTIONS.md`: 3 entries (G10, G13, plus "Updating more than once").
4. Extra files outside the plan (Q1–Q3).
5. "Fresh clone" checked by running commands from the working tree, plus optional M14; M13 needs the user.

## Decisions
- Q1: **Three commits** (user, Gate 1): (1) `build: ignore local Claude Code settings and temp files` — `../.gitignore` only; (2) `docs: add implementation plan and per-step design records` — `docs/PLAN.md`, `docs/steps/01–08`; (3) Step 9 commit — `RUNNING.md`, `AI_USAGE.md`, `ASSUMPTIONS.md`, `docs/steps/09-docs.md`.
- Q2: **Don't commit `java/README.md`** (user, Gate 1).
- Q3: (user, Gate 1/2) the user's own local notes are not committed and are not mentioned in any committed file; the corresponding sentence was removed from `AI_USAGE.md`.
- Q4: **Models and cost** (user, Gate 1):
  - Orchestrator model: **Claude Opus 5.5** (`claude-opus-5-5`), the main Claude Code session.
  - Cost line becomes: "**Cost:** built on a Claude subscription, so there was no per-token billing. Token usage (input/output) and the equivalent API price are taken from Claude Code's `/usage`: [TO FILL IN BY THE AUTHOR FROM /usage: input tokens, output tokens, API-equivalent price]." — the bracketed part is left for the user to fill in before submitting (user will check `/usage`). This is the only allowed placeholder; the done-when check becomes "no `[FILL IN` left; exactly one `[TO FILL IN BY THE AUTHOR` left".
  - Add a short "Modes" paragraph after the models table: "**Modes.** The architect runs in `permissionMode: plan` (read-only planning); the reviewer is read-only by its tool list and runs with `effort: high`. The orchestrator ran in Claude Code's normal permission modes: the user approved tool use as it came up (later in auto mode, where Claude Code's classifier allows routine actions), and plan mode was used once to plan a change before making it. Commits always needed the user's explicit \"commit\" at Gate 2, in every mode."
- Design approved by the user at Gate 1, with the decisions above.
- Gate 2 (user): all three minor review fixes applied — RUNNING.md extending rules reworded (contract is shared with `LegacyInterestCalculatorTest`; deliberate result changes move/remove the case and pin new results in the new implementation's tests; replace `gold` with another unknown name before making it real); AI_USAGE.md names the resolved models (Opus 5.5, Sonnet 5.5) and the author placeholder also asks for plan and monthly price. Lines in `CLAUDE.md`, `.claude/agents/architect.md` and `.claude/skills/plan-task/SKILL.md` referring to the user's local notes folder removed in a separate commit (user, Gate 2).

## Wrap-up
- Commits (not pushed; commit hook ran `./mvnw -q verify` green before each):
  - `170e8a7` build: ignore local Claude Code settings and temp files
  - `05f8a86` docs: add implementation plan and per-step design records
  - `eedaec2` docs: remove obsolete lines from CLAUDE.md and agent instructions
  - `0e9d297` docs: add run instructions, assumptions and AI usage notes
- Verify (Docker): Surefire 52/0/0/0, Failsafe 23/0/0/0; no code or config changed.
- Manual: M1–M12 and M15 passed (implementer); M13 (Swagger UI click-through) left to the user.
- Review: no blocker/major; three minors applied at Gate 2 (see Decisions).
- Author filled in the cost: Claude Code Pro subscription; token usage per model from `/usage` (prices left out at the author's request).
