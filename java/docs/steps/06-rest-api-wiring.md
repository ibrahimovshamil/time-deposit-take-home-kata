# Step 6 — Contract-first REST adapter, wiring and end-to-end test

## 1. Plan reference
> ### Step 6 — Contract-first REST adapter, wiring and end-to-end test
> - **Goal:** OpenAPI contract, generator, controller, Swagger UI, and the `config` wiring that makes it run (Clock from `app.time-zone`; `InterestCalculator` = `LegacyInterestCalculator`; service; `TransactionalUpdateAllBalances` decorator). Web behaviour is tested end-to-end only, no mock-based controller test (decision Q9).
> - **Files:** `src/main/resources/openapi/time-deposits.yaml`; generator + springdoc in `pom.xml`; `adapter/in/web/{TimeDepositController,TimeDepositWebMapper}.java`; `config/*`; `application.yml` (`app.time-zone: UTC`); test `TimeDepositApiIT.java` (`@SpringBootTest(RANDOM_PORT)` + Testcontainers, `spring.liquibase.contexts=test`, own data per test, `@Primary` fixed `Clock` at 2025-06-30).
> - **Tests first (IT):** GET fields/order; POST asOfDate=2024-02-15 → 1235595.81, persisted, second POST compounds; POST without date uses 2025-06-30; `asOfDate=2024-13-01` → 400 problem+json; exactly two business endpoints via `RequestMappingHandlerMapping` and `/v3/api-docs`; Swagger UI → 200.
> - **Commit:** `feat: add contract-first REST API wired end-to-end with integration test`
> - **Done when:** `./mvnw verify` green; generated sources compile.

Carried over: Step 5 Q3 (adapters-independence ArchUnit rule), Step 4 wrap-up note (decorator must be the injected `UpdateAllBalancesUseCase`), `ASSUMPTIONS.md` G1, G2, G3, G9.

## 2. Files
Main: `src/main/java/org/ikigaidigital/timedeposit/`; tests: `src/test/java/org/ikigaidigital/timedeposit/`.
- `pom.xml`: `spring-boot-starter-web` (BOM), `org.springdoc:springdoc-openapi-starter-webmvc-ui` (latest **2.8.x**, property `springdoc.version`), `org.openapitools:openapi-generator-maven-plugin` (latest **7.x**, property `openapi-generator.version`); config in section 4.
- `src/main/resources/openapi/time-deposits.yaml` (new): contract in section 4.
- `src/main/resources/application.yml` (change): `spring.mvc.problemdetails.enabled: true`, `springdoc.swagger-ui.url: /openapi/time-deposits.yaml`, `app.time-zone: UTC`.
- `adapter/in/web/TimeDepositController.java` (new, public `@RestController`, implements generated `TimeDepositsApi`).
- `adapter/in/web/TimeDepositWebMapper.java` (new, package-private final, static).
- `config/BeanConfig.java` (new, `@Configuration(proxyBeanMethods = false)`): `clock`, `interestCalculator`, `timeDepositService`, `updateAllBalancesUseCase` (`@Primary`).
- `config/TransactionalUpdateAllBalances.java` (new, public final): decorator on `UpdateAllBalancesUseCase` using `TransactionOperations`.
- `config/WebConfig.java` (new, `WebMvcConfigurer`): serves `/openapi/**` from `classpath:/openapi/`.
- Test `adapter/in/web/TimeDepositApiIT.java` (new): 8 tests.
- Test `architecture/HexagonalArchitectureTest.java` (change): one rule.
- `ASSUMPTIONS.md` (change): 4 entries (section 7).
- Do not touch legacy classes, `domain/**`, `application/**`, `adapter/out/**`, `TestcontainersConfiguration`, other existing tests.

## 3. Test cases

### `TimeDepositApiIT` setup
```java
@SpringBootTest(webEnvironment = RANDOM_PORT, properties = "spring.liquibase.contexts=test")
@Import(TestcontainersConfiguration.class)
class TimeDepositApiIT {
    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {
        @Bean @Primary
        Clock fixedClock() { return Clock.fixed(Instant.parse("2025-06-30T12:00:00Z"), ZoneOffset.UTC); }
    }
    @Autowired TestRestTemplate rest; @Autowired JdbcTemplate jdbc; @Autowired ApplicationContext context;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping handlerMapping;
```
- Bean name `fixedClock` (no clash with `clock`; overriding stays disabled; `@Primary` decides).
- `@AfterEach`: delete `"withdrawals"`, then `"timeDeposits"`. Copy the `deposit(...)`/`withdrawal(...)` JDBC helpers from `JpaTimeDepositRepositoryAdapterIT`.
- Client: `TestRestTemplate`, `String` bodies; one helper `exchange(HttpMethod, String url)` sending `Accept: application/json`, empty body.
- JSON: compare the **whole raw body string** with a one-line literal (pins field set, order, `null` present, `yyyy-MM-dd` dates, number scale). Never parse numbers to `double`. Problem JSON and api-docs via `com.jayway.jsonpath.JsonPath`.
- Expected values come from Step 1 confirmed cases; test-writer runs the legacy calculator once to confirm the 2025-06-30 cases.

### Tests (Failsafe +8)
1. **`getReturnsAllDepositsWithExactFieldsInIdOrder`** — insert deposit `(2,'premium',2023-06-15,2024-01-31,1234567.00)`, deposit `(1,'basic',2024-01-01,NULL,1000.00)`, withdrawals `(10,1,100.00,2024-03-01)`, `(12,1,5.00,2024-02-01)`, `(11,1,10.00,2024-02-01)`; `GET /time-deposits` → 200, `application/json`, body
   `[{"id":1,"planType":"basic","balance":1000.00,"openedDate":"2024-01-01","lastInterestAppliedDate":null,"withdrawals":[{"id":11,"amount":10.00,"date":"2024-02-01"},{"id":12,"amount":5.00,"date":"2024-02-01"},{"id":10,"amount":100.00,"date":"2024-03-01"}]},{"id":2,"planType":"premium","balance":1234567.00,"openedDate":"2023-06-15","lastInterestAppliedDate":"2024-01-31","withdrawals":[]}]`
2. **`postWithAsOfDateAppliesOneMonthReturnsAndPersists`** — deposit `(1,'basic',2024-01-01,NULL,1234567.00)` + withdrawal `(10,1,100.00,2024-01-15)`, deposit `(2,'premium',2024-01-01,NULL,1234567.00)`; `POST /time-deposits/balance-updates?asOfDate=2024-02-15` → 200, body
   `[{"id":1,"planType":"basic","balance":1235595.81,"openedDate":"2024-01-01","lastInterestAppliedDate":"2024-02-15","withdrawals":[{"id":10,"amount":100.00,"date":"2024-01-15"}]},{"id":2,"planType":"premium","balance":1234567.00,"openedDate":"2024-01-01","lastInterestAppliedDate":null,"withdrawals":[]}]`;
   then `GET` returns the same string. (Also proves the decorator: without it the `MANDATORY` adapter methods throw → 500.)
3. **`postTwiceCompounds`** — deposit `(1,'basic',2024-01-01,NULL,1000.00)`; first `POST ?asOfDate=2024-02-01` → `[{"id":1,"planType":"basic","balance":1000.83,"openedDate":"2024-01-01","lastInterestAppliedDate":"2024-02-01","withdrawals":[]}]`; second → `[{"id":1,"planType":"basic","balance":1001.66,"openedDate":"2024-01-01","lastInterestAppliedDate":"2024-02-01","withdrawals":[]}]`; GET equals the second.
4. **`postWithoutAsOfDateUsesTodayFromClock`** — deposit `(1,'student',2024-07-01,NULL,1000.00)` (age 364 on 2025-06-30 → earns), deposit `(2,'basic',2025-06-01,NULL,1000.00)` (age 29 → nothing); `POST /time-deposits/balance-updates` → body
   `[{"id":1,"planType":"student","balance":1002.50,"openedDate":"2024-07-01","lastInterestAppliedDate":"2025-06-30","withdrawals":[]},{"id":2,"planType":"basic","balance":1000.00,"openedDate":"2025-06-01","lastInterestAppliedDate":null,"withdrawals":[]}]`
   (with the real date both results would flip).
5. **`postWithMalformedAsOfDateReturnsProblemDetailAndChangesNothing`** — deposit `(1,'basic',2024-01-01,NULL,1000.00)`; `POST ?asOfDate=2024-13-01` → 400; Content-Type `isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)`; `$.status` = `400`, `$.title` = `"Bad Request"`, `$.instance` = `"/time-deposits/balance-updates"`; then GET → `[{"id":1,"planType":"basic","balance":1000.00,"openedDate":"2024-01-01","lastInterestAppliedDate":null,"withdrawals":[]}]`.
6. **`exposesExactlyTwoBusinessEndpoints`** — `handlerMapping.getHandlerMethods()` filtered to bean types whose package starts with `org.ikigaidigital.timedeposit`, mapped to `method + " " + path` → `containsExactlyInAnyOrder("GET /time-deposits", "POST /time-deposits/balance-updates")`; `GET /v3/api-docs` → `$.paths` keys exactly those two, `/time-deposits` keys `["get"]`, `/time-deposits/balance-updates` keys `["post"]`; `GET /openapi/time-deposits.yaml` → 200, SnakeYAML `paths` keys the same two.
7. **`swaggerUiServesTheStaticContract`** — `GET /swagger-ui/index.html` → 200; `GET /v3/api-docs/swagger-config` → 200, `$.url` = `"/openapi/time-deposits.yaml"`.
8. **`wiresTransactionalDecoratorAndUtcClock`** — `getBean(UpdateAllBalancesUseCase.class)` instanceof `TransactionalUpdateAllBalances`; `getBean(GetAllTimeDepositsUseCase.class)` instanceof `TimeDepositService`; `getBean("clock", Clock.class).getZone()` equals `ZoneId.of("UTC")`.

### `HexagonalArchitectureTest` — new `adaptersDoNotDependOnEachOther`
```java
slices().matching("org.ikigaidigital.timedeposit.adapter.(*).(*)..")
        .should().notDependOnEachOther()
        .check(classes);
```
Generated `adapter.in.web.api`/`.model` fall into the `in.web` slice. Sanity check (not committed): temporarily reference `JpaTimeDepositRepositoryAdapter` from the controller → fails; revert.

**Expected counts:** Surefire **52** (51 + 1), Failsafe **17** (9 + 8), 0 failures/errors/skips.

## 4. Implementation notes

### Contract (`src/main/resources/openapi/time-deposits.yaml`)
```yaml
openapi: 3.0.3
info:
  title: Time Deposits API
  version: 1.0.0
tags:
  - name: TimeDeposits
paths:
  /time-deposits:
    get:
      tags: [TimeDeposits]
      operationId: getAllTimeDeposits
      summary: Get all time deposits, ordered by id
      responses:
        '200':
          description: All time deposits.
          content:
            application/json:
              schema: { type: array, items: { $ref: '#/components/schemas/TimeDeposit' } }
  /time-deposits/balance-updates:
    post:
      tags: [TimeDeposits]
      operationId: updateAllBalances
      summary: Apply one month of interest to every time deposit
      description: Not idempotent. Every call pays one more month of interest.
      parameters:
        - name: asOfDate
          in: query
          required: false
          description: ISO date (yyyy-MM-dd). Defaults to today in the configured time zone (UTC).
          schema: { type: string, format: date }
          example: '2024-02-15'
      responses:
        '200':
          description: All time deposits after the update.
          content:
            application/json:
              schema: { type: array, items: { $ref: '#/components/schemas/TimeDeposit' } }
        '400':
          description: Malformed asOfDate.
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/ProblemDetail' }
components:
  schemas:
    TimeDeposit:
      type: object
      required: [id, planType, balance, openedDate, lastInterestAppliedDate, withdrawals]
      properties:
        id: { type: integer, format: int32 }
        planType: { type: string, example: basic }
        balance: { type: number, example: 1234567.00 }
        openedDate: { type: string, format: date }
        lastInterestAppliedDate: { type: string, format: date, nullable: true }
        withdrawals: { type: array, items: { $ref: '#/components/schemas/Withdrawal' } }
    Withdrawal:
      type: object
      required: [id, amount, date]
      properties:
        id: { type: integer, format: int32 }
        amount: { type: number }
        date: { type: string, format: date }
    ProblemDetail:
      type: object
      properties:
        type: { type: string }
        title: { type: string }
        status: { type: integer, format: int32 }
        detail: { type: string }
        instance: { type: string }
```
- No `servers` block (Swagger UI calls the current host).
- Schema property order = JSON field order (generated fields declared in schema order); literal-string tests rely on it.
- `number` without format → `BigDecimal`; `string/date` → `LocalDate` (`dateLibrary=java8`).

### Generator (`pom.xml`)
```xml
<plugin>
  <groupId>org.openapitools</groupId><artifactId>openapi-generator-maven-plugin</artifactId>
  <version>${openapi-generator.version}</version>
  <executions><execution><goals><goal>generate</goal></goals><configuration>
    <inputSpec>${project.basedir}/src/main/resources/openapi/time-deposits.yaml</inputSpec>
    <generatorName>spring</generatorName>
    <apiPackage>org.ikigaidigital.timedeposit.adapter.in.web.api</apiPackage>
    <modelPackage>org.ikigaidigital.timedeposit.adapter.in.web.model</modelPackage>
    <modelNameSuffix>Dto</modelNameSuffix>
    <generateSupportingFiles>false</generateSupportingFiles>
    <generateApiTests>false</generateApiTests><generateModelTests>false</generateModelTests>
    <generateApiDocumentation>false</generateApiDocumentation><generateModelDocumentation>false</generateModelDocumentation>
    <configOptions>
      <interfaceOnly>true</interfaceOnly><skipDefaultInterface>true</skipDefaultInterface>
      <useSpringBoot3>true</useSpringBoot3><useTags>true</useTags>
      <openApiNullable>false</openApiNullable><useBeanValidation>false</useBeanValidation>
      <dateLibrary>java8</dateLibrary><hideGenerationTimestamp>true</hideGenerationTimestamp>
    </configOptions>
  </configuration></execution></executions>
</plugin>
```
- Adds `target/generated-sources/openapi/src/main/java` as a source root; produces `TimeDepositsApi`, `TimeDepositDto`, `WithdrawalDto`, `ProblemDetailDto` (unused, harmless).
- `Dto` suffix avoids clashes with domain `Withdrawal` / legacy `TimeDeposit`; Swagger schema names stay `TimeDeposit`/`Withdrawal`.
- Default springdoc documentation provider + swagger2 annotations → code-generated `/v3/api-docs` matches the contract.
- `skipDefaultInterface` + no supporting files: controller implements every operation.
- Null: generated models carry no `@JsonInclude(NON_NULL)`; Boot default `ALWAYS` → `"lastInterestAppliedDate":null` (test 1). If a generator version emits `NON_NULL`, add `x-field-extra-annotation` with `@JsonInclude(ALWAYS)` on that property; don't change global Jackson settings.
- Scale: Jackson writes `BigDecimal.toString()` → `1000.00`. Dates: `WRITE_DATES_AS_TIMESTAMPS` off in Boot → `"2024-01-01"`.
- No `-Werror`; generated warnings fine. Generated code lives in `adapter.in.web..` (allowed to use Spring/Jackson/swagger); no ArchUnit exclusion needed.

### Controller and mapper
```java
@RestController
public class TimeDepositController implements TimeDepositsApi {
    TimeDepositController(GetAllTimeDepositsUseCase getAll, UpdateAllBalancesUseCase updateAll, Clock clock)
    public ResponseEntity<List<TimeDepositDto>> getAllTimeDeposits() { return ok(toDtos(getAll.getAll())); }
    public ResponseEntity<List<TimeDepositDto>> updateAllBalances(LocalDate asOfDate) {
        LocalDate asOf = asOfDate != null ? asOfDate : LocalDate.now(clock);
        return ResponseEntity.ok(toDtos(updateAll.updateAll(asOf)));
    }
}
```
Depends only on inbound ports + `Clock`; no `@Transactional`; "today" default lives here (Step 4 Q1). Mapper `static List<TimeDepositDto> toDtos(List<Deposit>)` with fluent setters; no rounding or reordering.

### config
```java
@Bean Clock clock(@Value("${app.time-zone:UTC}") String zone) { return Clock.system(ZoneId.of(zone)); }
@Bean InterestCalculator interestCalculator() { return new LegacyInterestCalculator(new TimeDepositCalculator()); }
@Bean TimeDepositService timeDepositService(TimeDepositRepository repository, InterestCalculator calculator) { ... }
@Bean @Primary UpdateAllBalancesUseCase updateAllBalancesUseCase(TimeDepositService service, PlatformTransactionManager tm) {
    return new TransactionalUpdateAllBalances(service, new TransactionTemplate(tm));
}
```
- `@Primary` needed: Spring matches by actual instance type, so the service is also an `UpdateAllBalancesUseCase` candidate. Test 8 pins both.
- Decorator: constructor `(UpdateAllBalancesUseCase delegate, TransactionOperations tx)`; `return tx.execute(status -> delegate.updateAll(asOf));`. `REQUIRED` → adapter's `MANDATORY` methods join; locks held until commit; dirty checking flushes at commit; any exception rolls back.
- `getAll` has no decorator (adapter's own `readOnly` tx; `open-in-view` false).
- `WebConfig`: `registry.addResourceHandler("/openapi/**").addResourceLocations("classpath:/openapi/")` (resource handler, not a `@RequestMapping`; not counted in test 6). `/v3/api-docs` stays enabled (code-generated).

### 400 problem+json
Generated param `@RequestParam(required=false) @DateTimeFormat(iso = DATE) LocalDate` → `2024-13-01` raises `MethodArgumentTypeMismatchException`; with `spring.mvc.problemdetails.enabled=true`, Boot's `ProblemDetailsExceptionHandler` maps it to 400 `ProblemDetail`, written as `application/problem+json` (even with `Accept: application/json`); `instance` = request path. Without the property, Boot's `/error` JSON would be `application/json`, so test 5 tells them apart. If the content type differs in practice, report it; don't loosen the assertion.

### Other
- Java 17 only; expected JSON as single-line strings.
- Keep `spring-boot-starter`.
- `./mvnw -q test` without Docker stays green (generator offline once cached).

## 5. Commit message
`feat: add contract-first REST API wired end-to-end with integration test`

## 6. Done-when
- `./mvnw verify` green with Docker: Surefire 52/0/0/0, Failsafe 17/0/0/0.
- Generated `TimeDepositsApi`, `TimeDepositDto`, `WithdrawalDto` exist under `target/generated-sources/openapi/...` and compile.
- ArchUnit sanity check fails with a temporary persistence import in the controller; green after revert.
- `git diff --stat HEAD -- src/main/java/org/ikigaidigital/*.java src/main/java/org/ikigaidigital/timedeposit/{domain,application,adapter/out}` empty.
- Commit holds 11 files: `pom.xml`, `application.yml`, `time-deposits.yaml`, 2 web classes, 3 config classes, `TimeDepositApiIT.java`, `HexagonalArchitectureTest.java`, `ASSUMPTIONS.md`.

## 7. ASSUMPTIONS.md additions
Under `## Time and dates`:
```markdown
- **What "today" means.**
  *Unclear:* the update endpoint's date defaults to "today", but the brief names no time zone.
  *Assumed:* today is `LocalDate.now(clock)` from an injected `java.time.Clock` whose zone comes from `app.time-zone` (default `UTC`).
  *Why:* every deposit must use the same calendar day, regardless of where the server runs. An injected clock also makes the default testable.
```
Under `## API`:
```markdown
- **The optional date parameter.**
  *Unclear:* the brief says the update endpoint takes an optional date, but not its name, location or format.
  *Assumed:* query parameter `asOfDate` in ISO format `yyyy-MM-dd`. When it is absent, today is used. A malformed value returns 400 `application/problem+json` (RFC 9457) and updates nothing.
  *Why:* ISO dates are unambiguous. Invalid input handling is not required by the brief, but the framework's standard problem response costs nothing and never pays interest on a bad date.

- **HTTP method, path and response of the two endpoints.**
  *Unclear:* the brief names the two operations but not their methods, paths or responses.
  *Assumed:* `GET /time-deposits` returns all deposits. `POST /time-deposits/balance-updates` applies one month of interest to all deposits and returns 200 with all deposits after the update, in the same shape as the GET.
  *Why:* the update changes state and is not idempotent (each call pays one more month), so neither GET nor PUT fits. Returning the result saves a second call.
```
Under `## Persistence`:
```markdown
- **Atomic updates and concurrent runs.**
  *Unclear:* the brief does not say whether an update may be partly applied, or what happens if two updates run at the same time.
  *Assumed:* one update runs in a single database transaction. The deposit rows are locked (`SELECT … FOR UPDATE`) before balances are read, so concurrent runs queue up: the second waits, then applies its month on top of the first. Both runs still pay, as the calculator requires. A failure rolls everything back.
  *Why:* no lost updates and no half-paid runs, without adding a guard the spec does not have.
```

## 8. Deviations from the plan
1. `modelNameSuffix=Dto` (avoid name clashes).
2. ~~`useBeanValidation=false`, no validation starter~~ — superseded at Gate 1: validation starter added, `useBeanValidation=true` (see Decisions).
3. New `config/WebConfig` to serve the static contract; `ProblemDetail` schema in the contract.
4. Extra IT checks: 400 changes nothing; static YAML has exactly two paths; swagger-config points at the static contract; bean wiring (decorator, service, UTC clock); two-deposit default-date fixture.
5. Endpoint-count filter is the root package `org.ikigaidigital.timedeposit` (stricter than `adapter.in.web`).
6. New ArchUnit slices rule (deferred here by Step 5 Q3).

## 9. Open questions
1. Bean Validation: (a) **Recommended:** `useBeanValidation=false`, no starter. (b) Add `spring-boot-starter-validation`, keep generator default `true`.
2. Response JSON assertions: (a) **Recommended:** whole raw body string. (b) JsonPath per field with `BigDecimal` comparison.
3. Decorator as injected `UpdateAllBalancesUseCase`: (a) **Recommended:** `@Primary` on the decorator, service stays a bean. (b) Don't register the service; build it inside config and expose `GetAllTimeDepositsUseCase` via a method reference.

## Decisions
- Q1: **Bean Validation: yes** (user, Gate 1). Overrides section 4 and deviation 2: add `spring-boot-starter-validation` (BOM version) to `pom.xml`, and set the generator's `<useBeanValidation>true</useBeanValidation>`. Generated code then carries `jakarta.validation` annotations (`@Valid`, `@NotNull` on required DTO properties, `@Validated` on the API interface); allowed in `adapter.in.web` (ArchUnit restricts only domain/application). Malformed `asOfDate` still fails type conversion first → same 400 problem+json (test 5 unchanged). No new tests; counts unchanged (Surefire 52, Failsafe 17). If `@Validated` on the generated interface changes how the controller bean is proxied and test 8 or 6 is affected, report it; do not loosen assertions.
- Q2: **whole raw body string** assertions (user, Gate 1).
- Q3: **`@Primary` on the transactional decorator** (user, Gate 1).
- Design approved by the user at Gate 1, with the Q1 change above.

## Wrap-up
- Commit: `461f201` — `feat: add contract-first REST API wired end-to-end with integration test` (11 files). Not pushed. Commit hook ran `./mvnw -q verify` green.
- Verify (`./mvnw clean verify`, Docker): Surefire 52/0/0/0, Failsafe 17/0/0/0 (9 persistence + 8 API).
- Versions: springdoc-openapi-starter-webmvc-ui 2.8.17, openapi-generator-maven-plugin 7.28.0.
- Bean Validation (Gate 1 Q1): generated `TimeDepositsApi` has `@Validated`/`@Valid`; `TimeDepositDto` has `@NotNull` on required props only (`lastInterestAppliedDate` not `@NotNull`). All `@NotNull` fields are NOT NULL in the schema, so valid data can't trigger return-value validation.
- ArchUnit sanity check (implementer): controller referencing `JpaTimeDepositRepositoryAdapter` → `adaptersDoNotDependOnEachOther` fails; reverted.
- Review: no blocker/major. Two minors, both applied (user-approved):
  1. `ASSUMPTIONS.md` lock wording now says `PESSIMISTIC_WRITE` / PostgreSQL `SELECT … FOR NO KEY UPDATE` (plan G9 said `FOR UPDATE`).
  2. Generator applied every media type of the POST to every response (`/v3/api-docs` listed problem+json on 200). Fix: the 400 response in the contract has only a description; `ProblemDetail` schema removed (supersedes section 4 / deviation 3's schema). POST now `produces` `application/json` only; test 5 still gets `application/problem+json` from Boot's ProblemDetail handler.
- Next: Step 7 — seed data and local run with Testcontainers.
