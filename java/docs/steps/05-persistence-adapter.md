# Step 5 — Persistence adapter

## 1. Plan reference
> ### Step 5 — Persistence adapter
> - **Goal:** Liquibase schema, JPA entities, repository adapter.
> - **Files:** `src/main/resources/db/changelog/db.changelog-master.yaml`; `db/changelog/changes/001-create-time-deposits-and-withdrawals.sql` (formatted SQL; quoted names, `NUMERIC(19,2)`, FK + index on `"timeDepositId"`); `adapter/out/persistence/*`; `src/test/.../TestcontainersConfiguration.java` (`@ServiceConnection` Postgres); `JpaTimeDepositRepositoryAdapterIT.java`; `application.yml` (datasource, Liquibase change-log, `ddl-auto=validate`).
> - **Tests first (IT):** SQL-inserted rows map exactly (null date → null, `1000.50` → `new BigDecimal("1000.50")`); withdrawals ordered by date then id; deposits ordered by id; `updateBalances` writes only `balance` and `lastInterestAppliedDate`; Hibernate validate passes against the Liquibase schema.
> - **Commit:** `feat: add PostgreSQL persistence adapter with Liquibase schema`
> - **Done when:** `./mvnw verify` green with Docker running.

## 2. Files
Main: `src/main/java/org/ikigaidigital/timedeposit/`; tests: `src/test/java/org/ikigaidigital/timedeposit/`.
- `pom.xml`: add (versions from the Boot 3.5.16 BOM) `spring-boot-starter-data-jpa`, `org.liquibase:liquibase-core`, `org.postgresql:postgresql` (runtime); test: `spring-boot-testcontainers`, `org.testcontainers:postgresql`. Keep `spring-boot-starter`. Do **not** add `org.testcontainers:junit-jupiter` (bean-method `@ServiceConnection`, not `@Testcontainers`).
- `src/main/resources/application.yml` (change): section 4.
- `src/main/resources/db/changelog/db.changelog-master.yaml` (new): one `include`.
- `src/main/resources/db/changelog/changes/001-create-time-deposits-and-withdrawals.sql` (new): 3 formatted-SQL changesets.
- `adapter/out/persistence/TimeDepositEntity.java` (new, package-private): `@Entity @Table(name = "timeDeposits")`.
- `adapter/out/persistence/WithdrawalEntity.java` (new, package-private): `@Entity @Table(name = "withdrawals")`.
- `adapter/out/persistence/TimeDepositJpaRepository.java` (new, package-private): Spring Data, 2 queries.
- `adapter/out/persistence/TimeDepositPersistenceMapper.java` (new, package-private final, static `toDomain`).
- `adapter/out/persistence/JpaTimeDepositRepositoryAdapter.java` (new, public, `@Component`): implements `TimeDepositRepository`.
- Test `TestcontainersConfiguration.java` (new, **public**, root test package `org.ikigaidigital.timedeposit`; reused by Step 7).
- Test `adapter/out/persistence/JpaTimeDepositRepositoryAdapterIT.java` (new): 9 tests.
- `ASSUMPTIONS.md` (change): 4 entries (section 7).
- Do not touch legacy classes, `domain/**`, `application/**`, existing tests.

Existing tests unaffected by data-jpa: no `@SpringBootTest`/`@DataJpaTest`/`@ContextConfiguration` exists; ArchUnit starts no context; `./mvnw -q test` still runs without Docker (`*IT` only in Failsafe).

## 3. Test cases

### Shared setup
```java
@DataJpaTest(properties = "spring.liquibase.contexts=test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, JpaTimeDepositRepositoryAdapter.class})
class JpaTimeDepositRepositoryAdapterIT
```
- Inject adapter, `JdbcTemplate`, `TestEntityManager`, `DataSource`, `PlatformTransactionManager`, `Environment`.
- Each test runs in a rolled-back transaction, except tests 7–9 (`@Transactional(propagation = NOT_SUPPORTED)`).
- `@AfterEach`: `DELETE FROM "withdrawals"`, then `DELETE FROM "timeDeposits"`.
- Insert via `JdbcTemplate` with explicit ids: `deposit(id, plan, opened, last, balance)` → `INSERT INTO "timeDeposits" ("id","planType","openedDate","lastInterestAppliedDate","balance") VALUES (?,?,?,?,?)`; `withdrawal(id, depositId, amount, date)` → `INSERT INTO "withdrawals" ("id","timeDepositId","amount","date") VALUES (?,?,?,?)`.
- Whole-record `containsExactly`/`isEqualTo` (scale checked). Never `isEqualByComparingTo`; no computed expected values.

### Tests (Failsafe: 9)
1. **`schemaComesFromLiquibaseAndHibernateValidatesIt`** — `SELECT id FROM databasechangelog ORDER BY orderexecuted` `containsExactly("001-create-time-deposits", "002-create-withdrawals", "003-index-withdrawals-time-deposit-id")`; `environment.getProperty("spring.jpa.hibernate.ddl-auto")` equals `"validate"` (context start = validation passed).
2. **`findAllMapsRowsExactly`** — insert deposit `(2,'premium',2023-06-15,2024-01-31,1234567.00)`, then `(1,'basic',2024-01-01,NULL,1000.5)`, withdrawal `(10,1,100,2024-01-15)` → `findAll()` `containsExactly(new Deposit(1,"basic",new BigDecimal("1000.50"),2024-01-01,null,List.of(new Withdrawal(10,new BigDecimal("100.00"),2024-01-15))), new Deposit(2,"premium",new BigDecimal("1234567.00"),2023-06-15,2024-01-31,List.of()))`.
3. **`findAllOrdersDepositsByIdAndWithdrawalsByDateThenId`** — `ORDER_FIXTURE`: deposits inserted 3, 1, 2: `(3,'gold',2024-01-01,NULL,300.00)`, `(1,'basic',2024-01-01,NULL,100.00)`, `(2,'student',2024-01-01,NULL,200.00)`; withdrawals inserted `(21,1,50.00,2024-03-01)`, `(22,1,10.00,2024-02-01)`, `(20,1,30.00,2024-02-01)`, `(23,3,5.00,2023-12-01)` → `containsExactly(Deposit(1,"basic",100.00,2024-01-01,null,[W(20,30.00,2024-02-01), W(22,10.00,2024-02-01), W(21,50.00,2024-03-01)]), Deposit(2,"student",200.00,2024-01-01,null,[]), Deposit(3,"gold",300.00,2024-01-01,null,[W(23,5.00,2023-12-01)]))` (amounts as `new BigDecimal("x.xx")`). Catches wrong order precedence and duplicate roots (5 elements).
4. **`findAllOnEmptyTablesReturnsEmptyList`** — empty.
5. **`findAllForUpdateReturnsSameContentAndOrderAsFindAll`** — `ORDER_FIXTURE`, `findAllForUpdate()` → same literal expectation as test 3 (deposit 2 has no withdrawals: proves no "FOR UPDATE cannot be applied to the nullable side of an outer join").
6. **`updateBalancesWritesOnlyBalanceAndLastInterestAppliedDate`** — insert `(1,'basic',2024-01-01,NULL,1000.00)` + withdrawal `(10,1,100.00,2024-01-15)`, and `(2,'premium',2024-01-01,2023-12-01,2000.00)`; `updateBalances(List.of(new Deposit(1,"CHANGED",new BigDecimal("1000.83"),2020-01-01,2024-02-01,List.of())))`; `flush(); clear();` → `findAll()` `containsExactly(Deposit(1,"basic",new BigDecimal("1000.83"),2024-01-01,2024-02-01,[W(10,100.00,2024-01-15)]), Deposit(2,"premium",new BigDecimal("2000.00"),2024-01-01,2023-12-01,[]))`.
7. **`findAllForUpdateLocksDepositRows`** (`NOT_SUPPORTED`) — insert+commit `(1,'basic',2024-01-01,NULL,1000.00)` + withdrawal `(10,1,100.00,2024-01-15)`; inside `new TransactionTemplate(txManager).executeWithoutResult(...)`: `adapter.findAllForUpdate()` returns 1 deposit; then on a separate `dataSource.getConnection()`, `SELECT "id" FROM "timeDeposits" WHERE "id" = 1 FOR UPDATE NOWAIT` throws `SQLException` with SQLState `"55P03"`.
8. **`findAllDoesNotLockRows`** (`NOT_SUPPORTED`) — same with `adapter.findAll()`; the NOWAIT query returns one row, `getInt(1) == 1`.
9. **`lockingAndWritingRequireCallerTransaction`** (`NOT_SUPPORTED`, no data) — `adapter.findAllForUpdate()` and `adapter.updateBalances(List.of())` each throw `IllegalTransactionStateException`.

**Expected counts:** Surefire **51**/0/0/0; Failsafe **9**/0/0/0.

## 4. Implementation notes

### Liquibase
```yaml
databaseChangeLog:
  - include:
      file: changes/001-create-time-deposits-and-withdrawals.sql
      relativeToChangelogFile: true
```
SQL file: `--liquibase formatted sql`; three `--changeset time-deposit:<id>` blocks (ids from test 1), no contexts, each with `--rollback`.
- `"timeDeposits"`: `"id" INTEGER GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY`, `"planType" VARCHAR(255) NOT NULL`, `"openedDate" DATE NOT NULL`, `"lastInterestAppliedDate" DATE`, `"balance" NUMERIC(19,2) NOT NULL`.
- `"withdrawals"`: `"id" INTEGER GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY`, `"timeDepositId" INTEGER NOT NULL CONSTRAINT "fk_withdrawals_timeDeposits" REFERENCES "timeDeposits"("id")`, `"amount" NUMERIC(19,2) NOT NULL`, `"date" DATE NOT NULL`.
- `CREATE INDEX "idx_withdrawals_timeDepositId" ON "withdrawals" ("timeDepositId")`.
- `INTEGER` (matches `Integer` under validate), `BY DEFAULT` (seed/tests can set ids), `VARCHAR` (avoid validator type mismatch).

### application.yml
```yaml
spring:
  application.name: time-deposit
  datasource:
    url: jdbc:postgresql://localhost:5432/timedeposit
    username: timedeposit
    password: timedeposit
  jpa:
    open-in-view: false
    hibernate:
      ddl-auto: validate
      naming.physical-strategy: org.hibernate.boot.model.naming.PhysicalNamingStrategyStandardImpl
    properties.hibernate.globally_quoted_identifiers: true
  liquibase:
    change-log: classpath:db/changelog/db.changelog-master.yaml
```
Local-dev datasource defaults, overridden by `SPRING_DATASOURCE_*` (Step 8) and by `@ServiceConnection` in tests. No `spring.liquibase.contexts` yet (Step 7 adds `seed`).

### Naming (quoted camelCase)
Boot's default `CamelCaseToUnderscoresNamingStrategy` rewrites quoted names too, so `PhysicalNamingStrategyStandardImpl` is required; `globally_quoted_identifiers=true` quotes every name (incl. `"date"`, `"id"`). Entities still state names explicitly (`@Table(name="timeDeposits")`, `@Column(name="planType", nullable=false)`, `@Column(precision=19, scale=2)`). No `columnDefinition` anywhere.

### Entities
- `TimeDepositEntity`: protected no-arg constructor, getters only; `@Id @GeneratedValue(strategy = IDENTITY) Integer id`; `@OneToMany(mappedBy = "timeDeposit") @OrderBy("date ASC, id ASC") List<WithdrawalEntity> withdrawals = new ArrayList<>()` (no cascade); `planType`, `openedDate` `@Column(updatable = false)`; only mutator `void applyBalanceUpdate(BigDecimal balance, LocalDate lastInterestAppliedDate)`.
- `WithdrawalEntity`: `@ManyToOne(fetch = LAZY, optional = false) @JoinColumn(name = "timeDepositId") TimeDepositEntity timeDeposit`; `amount`, `date`; read-only.

### Spring Data repository
```java
@Query("select d from TimeDepositEntity d left join fetch d.withdrawals w order by d.id, w.date, w.id")
List<TimeDepositEntity> findAllWithWithdrawals();

@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select d from TimeDepositEntity d order by d.id")
List<TimeDepositEntity> lockAllOrderById();
```
Explicit JPQL order is the source of truth; `@OrderBy` stays for non-fetch loads (Q8). No `DISTINCT` (Hibernate 6 dedupes roots; Postgres rejects `DISTINCT` + `FOR UPDATE`).

### Adapter
```java
@Override @Transactional(readOnly = true)
public List<Deposit> findAll() { return map(jpa.findAllWithWithdrawals()); }

@Override @Transactional(propagation = Propagation.MANDATORY)
public List<Deposit> findAllForUpdate() {
    jpa.lockAllOrderById();                    // FOR [NO KEY] UPDATE on "timeDeposits" only, no join
    return map(jpa.findAllWithWithdrawals());  // same managed instances; collections initialised
}

@Override @Transactional(propagation = Propagation.MANDATORY)
public void updateBalances(List<Deposit> deposits) {
    Map<Integer, Deposit> byId = deposits.stream().collect(toMap(Deposit::id, identity()));
    jpa.findAllById(byId.keySet()).forEach(e -> {
        Deposit d = byId.get(e.getId());
        e.applyBalanceUpdate(d.balance(), d.lastInterestAppliedDate());
    });                                        // dirty checking flushes at commit
}
```
- Two queries for locking (Postgres rejects `FOR UPDATE` on an outer join's nullable side). Withdrawal rows are not locked (never written, not used by the calculation). `FOR NO KEY UPDATE` also conflicts with another update lock, so concurrent runs serialise.
- `MANDATORY` on lock/write: outside a transaction the lock would release immediately and changes would never flush; this fails loudly instead. Step 6's decorator provides the transaction; `@DataJpaTest` provides it in tests 1–6. Adapters may use Spring (ArchUnit restricts only `domain`/`application`).
- `findAll` `readOnly`: `getAll` has no decorator; adapter maps inside its own read-only transaction; `open-in-view: false`.
- Unknown ids in `updateBalances` ignored (cannot happen under the lock; untested).
- Postgres returns `NUMERIC(19,2)` with scale 2 (test 2 pins `1000.5` → `1000.50`). `replace = NONE` explicit; no H2 on the classpath.
- `@DataJpaTest` includes the service-connection auto-configuration; `@Import(TestcontainersConfiguration)` registers the container, shared per cached context.
```java
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {
    @Bean @ServiceConnection
    PostgreSQLContainer<?> postgresContainer() {
        return new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));
    }
}
```
- Docker required for `./mvnw verify` (and the commit hook) from now on. If Testcontainers reports "client version … is too old", check the BOM's `testcontainers.version` ≥ 1.21.4 and override the property if needed; do not downgrade Docker.
- If Spring Data/Hibernate has trouble with package-private types, make them public.
- Java 17 only.

## 5. Commit message
`feat: add PostgreSQL persistence adapter with Liquibase schema`

## 6. Done-when
- `./mvnw verify` green with Docker: Surefire 51/0/0/0, Failsafe 9/0/0/0.
- With Docker stopped, `./mvnw -q test` still green.
- Log shows Liquibase running 3 changesets; Hibernate starts with `validate`, no schema errors.
- `git diff --stat HEAD -- src/main/java/org/ikigaidigital/*.java src/main/java/org/ikigaidigital/timedeposit/domain src/main/java/org/ikigaidigital/timedeposit/application` empty.
- Commit holds 12 files: `pom.xml`, `application.yml`, 2 changelog files, 5 adapter classes, 2 test classes, `ASSUMPTIONS.md`.

## 7. ASSUMPTIONS.md additions
Under `## Persistence`:
```markdown
- **Column types and precision.**
  *Unclear:* the brief says Integer, String, Date and Decimal but gives no database types or precision.
  *Assumed:* PostgreSQL `INTEGER` ids, `VARCHAR(255)` for `planType`, `DATE` for dates, `NUMERIC(19,2)` for `balance` and `amount`.
  *Why:* 2 decimal places match the calculator's rounding and the single 2-decimal currency; 19 digits leave ample headroom.

- **Table and column names.**
  *Unclear:* the brief names tables and columns in camelCase (`timeDeposits.planType`), which PostgreSQL would fold to lower case unless quoted.
  *Assumed:* every table and column is a quoted identifier spelled exactly as in the brief (`"timeDeposits"."planType"`).
  *Why:* the schema matches the brief literally. Liquibase SQL and Hibernate both quote all names, so they cannot drift.

- **Ids.**
  *Unclear:* the brief says Integer primary keys but not how they are assigned.
  *Assumed:* database identity columns (`GENERATED BY DEFAULT AS IDENTITY`). Seed data may set ids explicitly and then resets the identity sequences.
  *Why:* the database owns id generation; "by default" still allows fixed ids in seed and test data.
```
Under `## API`:
```markdown
- **Order of withdrawals.**
  *Unclear:* the brief lists withdrawals in the response but gives no order or shape.
  *Assumed:* each deposit's withdrawals are returned as `{id, amount, date}`, ordered by `date`, then `id`.
  *Why:* chronological order is the natural reading; `id` breaks ties so the order is stable.
```
G9 added in Step 6; G11 in Step 7.

## 8. Deviations from the plan
1. `findAllForUpdate` uses two queries (lock on deposits only, then the shared join fetch).
2. JPQL states the full order (`d.id, w.date, w.id`) in addition to `@OrderBy`.
3. Transaction annotations on the adapter: `MANDATORY` on lock/write, `readOnly` on `findAll`.
4. 4 extra ITs: empty tables, lock proven with NOWAIT, read query proven not to lock, `MANDATORY`. "Hibernate validate passes" becomes explicit test 1.
5. Extra config: `open-in-view: false`; local datasource defaults; no `org.testcontainers:junit-jupiter`.
6. G7 assumption written now (this step pins withdrawal order).
7. One SQL file with 3 changesets, each with its own rollback.

## 9. Open questions
1. Prove the lock in an IT (tests 7–8)? (a) **Recommended: yes** — deterministic (NOWAIT, SQLState `55P03`), proves G9's mechanism. (b) No; test 5 only.
2. Require the caller's transaction on lock/write (`MANDATORY`, test 9)? (a) **Recommended: yes** — fails loudly instead of losing updates. (b) Plain `@Transactional` (REQUIRED).
3. ArchUnit "adapters don't depend on each other" rule? (a) **Recommended: Step 6**, when a second adapter exists. (b) Now (passes trivially; Surefire 52).

## Decisions
- Q1: **yes**, prove the lock (tests 7–8) (user, Gate 1).
- Q2: **`MANDATORY`** on lock/write + test 9 (user, Gate 1).
- Q3: adapters-independence ArchUnit rule in **Step 6** (user, Gate 1).
- Design approved by the user at Gate 1, including deviations 1–7.

## Wrap-up
- Commit: `8dc6d40` — `feat: add PostgreSQL persistence adapter with Liquibase schema` (12 files). Not pushed. Commit hook ran `./mvnw -q verify` (with Docker) green.
- Verify: Surefire 51/0/0/0, Failsafe 9/0/0/0; Liquibase ran 3 changesets; Hibernate validate passed; UPDATE writes only `"balance"`, `"lastInterestAppliedDate"`.
- Implementation fix (round 1): `planType` was missing `updatable = false` (design section 4); added.
- Review: no blocker/major. Minor (applied, user-approved): lock probe in tests 7–8 changed from `FOR UPDATE NOWAIT` to `FOR SHARE NOWAIT` so test 7 also catches a downgrade to a shared lock. Mutation check: `PESSIMISTIC_READ` → test 7 fails; reverted → green.
