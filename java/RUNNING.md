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
| `./mvnw -q test` | 50 unit tests (Surefire): calculator characterization, interest contract, service, ArchUnit | no |
| `./mvnw verify` | the unit tests, then 15 integration tests (Failsafe) against PostgreSQL 16 in Testcontainers; builds `target/time-deposit-kata-1.0-SNAPSHOT.jar` | yes |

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

Starting a newer version on an existing volume applies any new schema changesets in place (for example changeset 004, which widens `balance` to `NUMERIC`).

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

The API rounds `balance` to 2 decimal places. The database keeps the calculator's exact result: after
the two POSTs without a date above, the API shows deposit 5 as `1001.66`, while its `"balance"` column
holds `1001.6600000000001`. The next run starts from that exact value, as the original calculator does
with its `double`; storing cents instead would drift by a cent over some chains of runs (see
[ASSUMPTIONS.md](ASSUMPTIONS.md), "Money and precision"). With docker-compose:

```
docker compose exec postgres psql -U timedeposit -d timedeposit -c 'SELECT "id", "balance" FROM "timeDeposits" ORDER BY "id"'
```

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
    domain/model/              Deposit (record with a builder and withInterestApplied), Withdrawal (record)
    domain/interest/           InterestCalculator (port), LegacyInterestCalculator (wraps the frozen
                               calculator; the only place double meets BigDecimal)
    application/port/in/       GetAllTimeDepositsUseCase, UpdateAllBalancesUseCase
    application/port/out/      TimeDepositRepository
    application/service/       TimeDepositService (plain Java, no Spring)
    adapter/in/web/            TimeDepositController (implements the generated TimeDepositsApi), mapper (rounds `balance` to 2 decimals for JSON)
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
`updateBalances` (only `balance` and `lastInterestAppliedDate`) → commit → response (balances rounded to 2 decimals).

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
2. Keep the port's contract: a new list with the same size and order; the input is not modified;
   balances are returned exactly as calculated, not rounded to cents (the next run starts from them; only
   the web adapter rounds, for display); `id`, `planType`, `openedDate` and `withdrawals` are passed through unchanged.
3. If it computes interest for existing plans, add a test `class XTest extends InterestCalculatorContract`.
   The 21 inherited cases are literal values from the legacy calculator and must pass unchanged.
   Write new rules as new literal-value tests; never repeat the formula in a test.
4. `InterestCalculatorContract` is shared: `LegacyInterestCalculatorTest` runs the same cases, so never
   edit an expected value in it. A deliberate change of results (for example withdrawal-aware interest)
   moves or removes the affected contract case in the same commit as the business decision, and pins the
   new results in the new implementation's own tests, so the difference is visible in review.
5. The contract uses `gold` as its example of an unknown plan (a CSV row and
   `preservesOrderAndIdsOfMixedList`). Before adding a real `gold` plan, replace `gold` there with another
   unknown name such as `platinum`; pin `gold`'s new results in the new implementation's own tests.

## How the tests prove the results did not change

| Test | Count | What it pins |
|---|---|---|
| `TimeDepositCalculatorTest` | 21 | the frozen calculator on raw `double`s: plan rules, age limits, rounding quirks, binary `double` artifacts in results, null plan type (fine at age ≤ 30, throws after), several deposits in one call (each independent; an existing date is overwritten when interest is paid), 8 chained runs (each run pays again and carries the unrounded `double`); every expected value is a literal printed by one run of the original code |
| `LegacyInterestCalculatorTest` (extends `InterestCalculatorContract`) | 23 | every case above through our code, each expected value being `BigDecimal.valueOf` of the original's `double` (not rounded); plus order and ids, withdrawals, empty list. 21 come from the contract; the 2 null plan type twins are only in this class |
| `TimeDepositServiceTest` | 3 | with an in-memory repository and the real legacy calculator: `getAll` reads without locking or writing; `updateAll` reads with the lock, applies one month to every deposit, stores and returns them; a second `updateAll` pays again on the stored result |
| `HexagonalArchitectureTest` | 3 | ArchUnit layer rules |
| `JpaTimeDepositRepositoryAdapterIT` | 7 | exact mapping and ordering, only balance/date written, exact unrounded balance stored, row lock proven, locking/writing require a transaction |
| `TimeDepositApiIT` | 7 | HTTP end to end: whole JSON bodies, balance shown rounded half up to cents (a stored `1000.8299999999999` shows as `1000.83`) while the database keeps the exact value over 8 chained POSTs, default date from the `Clock` and the real `Clock` in UTC, 400 problem+json, Swagger UI serves the contract |
| `SeedDataIT` | 1 | the seed loads by default and GET returns exactly the documented sample data |

Unit tests run with `./mvnw -q test`. The `*IT` classes run in `./mvnw verify` against a real
PostgreSQL 16 (Testcontainers, not H2).
