# Step 8 — Container runtime and health

## 1. Plan reference
> ### Step 8 — Container runtime and health
> - **Goal:** Actuator (health only), `Dockerfile`, `docker-compose.yml`.
> - **Files:** `pom.xml` (actuator), `application.yml` (`management.endpoints.web.exposure.include=health`), `Dockerfile`, `.dockerignore`, `docker-compose.yml`, test `HealthEndpointIT.java`.
> - **Tests first:** `GET /actuator/health` → 200 `{"status":"UP"}`; OpenAPI paths still exactly two.
> - **Commit:** `build: add Actuator health, Dockerfile and docker-compose for local run`
> - **Done when:** `docker compose up --build` serves Swagger UI on `:8080`, health UP, POST works on seeded data.

Carried over: Q5 (compose + health, no CI), Step 7 Q2 (seed loads by default), G13 (no security).

## 2. Files
Root: `/Users/shamilibrahimov/Desktop/interviews/time-deposit-take-home-kata/java`
- `pom.xml` (change): `spring-boot-starter-actuator` (BOM version), after `spring-boot-starter-validation`.
- `src/main/resources/application.yml` (change): top-level `management:` block (section 4).
- `src/test/java/org/ikigaidigital/timedeposit/HealthEndpointIT.java` (new): 3 tests.
- `Dockerfile` (new): multi-stage, Temurin 17 JDK build → Temurin 17 JRE runtime, non-root, layered jar.
- `.dockerignore` (new): allowlist.
- `docker-compose.yml` (new): Postgres 16 with healthcheck + app.
- `ASSUMPTIONS.md` (change): new `## Operations` section, 2 entries.
- Do not touch: legacy classes, `src/main/java/**`, other ITs, `TestcontainersConfiguration`, `../.gitignore`, READMEs. `RUNNING.md` is Step 9.

## 3. Test cases

### `HealthEndpointIT` setup
```java
package org.ikigaidigital.timedeposit;

@SpringBootTest(webEnvironment = RANDOM_PORT)   // exactly the same as SeedDataIT
@Import(TestcontainersConfiguration.class)
class HealthEndpointIT {
    @Autowired TestRestTemplate rest;
    @Autowired HealthEndpoint healthEndpoint;   // org.springframework.boot.actuate.health
    private ResponseEntity<String> get(String url) { /* Accept: application/json, String body, same as SeedDataIT */ }
}
```
- Annotations identical to `SeedDataIT` (no `properties`, no nested config, no `@MockBean`) → context cache reuses SeedDataIT's context; no fourth container. Read-only tests.

### Tests (Failsafe +3)
1. **`healthReturnsUpWithoutDetails`** — `GET /actuator/health` → 200, content type compatible with `application/json`, body exactly `{"status":"UP"}`.
2. **`onlyHealthIsExposedOverHttp`** — `GET /actuator` → 200, `JsonPath.read(body, "$._links")` keySet `containsExactlyInAnyOrder("self", "health", "health-path")`; `GET /actuator/env` → 404.
3. **`databaseHealthIndicatorIsUp`** — `healthEndpoint.healthForPath("db").getStatus()` equals `Status.UP`.

"OpenAPI paths still exactly two": covered by `TimeDepositApiIT.exposesExactlyTwoBusinessEndpoints`, which now runs with Actuator present. No change to that file.

Red state: test 3 doesn't compile without Actuator; tests 1–2 get 404. With the dependency, Boot defaults make all pass; yml pins them.

**Expected counts:** Surefire **52**/0/0/0. Failsafe **23**/0/0/0 (9 + 8 + 3 + 3). Postgres containers during verify: 3.

## 4. Implementation notes

### Actuator
- Boot 3.x default web exposure is `health` only; `show-details`/`show-components` default `never`. Set explicitly to pin intent.
- Probes left unset (enabling them adds `"groups"` to the body and breaks the literal).
- `DataSourceHealthIndicator` auto-configured; DB down → 503 `{"status":"DOWN"}` (not tested).
- TimeDepositApiIT test 6 stays green: Actuator uses its own handler mappings, not `requestMappingHandlerMapping`; its beans are in `org.springframework.boot.actuate..`; springdoc `show-actuator` defaults to false.

### `application.yml` addition (top level, after `springdoc:`)
```yaml
management:
  endpoints:
    web:
      exposure:
        include: health
  endpoint:
    health:
      show-details: never
```

### `pom.xml`
```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>
```

### `Dockerfile`
```dockerfile
FROM eclipse-temurin:17-jdk AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/main/ src/main/
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -Dmaven.test.skip=true package \
 && cp target/time-deposit-kata-*.jar application.jar \
 && java -Djarmode=tools -jar application.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:17-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./
USER app
EXPOSE 8080
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
```
- Tests skipped in the image (`-Dmaven.test.skip=true`); ITs need Docker. Tests run in `./mvnw verify` (commit hook). `src/test` not in context.
- OpenAPI generator reads `src/main/resources/openapi/time-deposits.yaml` (in `src/main/`).
- BuildKit cache mount on `/root/.m2` holds repo + wrapper's Maven 3.9.11. BuildKit default in Docker 29; no `# syntax=` line needed.
- `cp` glob matches only the repackaged jar.
- Boot 3.3+ `tools` jarmode with `--launcher` → `JarLauncher` (`loader.launch`). If `snapshot-dependencies/` is missing, add `&& mkdir -p extracted/snapshot-dependencies` to the build `RUN`; don't drop the layer.
- Runtime `eclipse-temurin:17-jre` (Ubuntu, multi-arch, glibc), user `app`. No `HEALTHCHECK`.
- If `./mvnw` isn't executable in the build stage, report and use `sh ./mvnw`; don't change file mode in this commit.
- No `JAVA_OPTS`; time zone from `app.time-zone` (UTC).

### `.dockerignore` (allowlist)
```
*
!.mvn/
!mvnw
!pom.xml
!src/main/
```

### `docker-compose.yml`
```yaml
name: time-deposit

services:
  postgres:
    image: postgres:16-alpine
    environment:
      POSTGRES_DB: timedeposit
      POSTGRES_USER: timedeposit
      POSTGRES_PASSWORD: timedeposit
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -h localhost -U timedeposit -d timedeposit"]
      interval: 5s
      timeout: 5s
      retries: 12

  app:
    build: .
    depends_on:
      postgres:
        condition: service_healthy
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/timedeposit
      SPRING_DATASOURCE_USERNAME: timedeposit
      SPRING_DATASOURCE_PASSWORD: timedeposit
    ports:
      - "8080:8080"
```
- `-h localhost`: during init Postgres runs a socket-only temporary server; TCP check avoids a false "ready".
- Postgres port not published (no clash with local 5432).
- No named volume: `down` discards data; next `up` reloads the seed (`contexts: seed` default).
- No `version:`, no `restart:`.

### Other
Java 17 only. `./mvnw -q test` without Docker stays green.

## 5. ASSUMPTIONS.md addition
New section at the end:
```markdown
## Operations

- **Health endpoint.**
  *Unclear:* the brief asks for exactly two endpoints and says nothing about monitoring.
  *Assumed:* Spring Boot Actuator exposes only `/actuator/health` over HTTP, without authentication. It returns status only (`{"status":"UP"}`, or 503 `{"status":"DOWN"}`); the status includes the database check, but no component details are shown. No other Actuator endpoint is exposed. Health, like Swagger UI, is not counted as a business endpoint.
  *Why:* a container setup needs a liveness signal, and showing status only leaks nothing while security stays out of scope.

- **Running in containers.**
  *Unclear:* the brief asks for docker-compose as an optional extra but gives no details.
  *Assumed:* `docker-compose.yml` starts PostgreSQL 16 and the app, which is built from a multi-stage `Dockerfile` (Temurin 17, runs as a non-root user). The app starts only after Postgres reports healthy. Tests are skipped inside the image build; they run in `./mvnw verify`, which needs Docker for Testcontainers. The database is not kept across `docker compose down`, so every fresh start has the seed data again. The credentials are local-development values in plain text, and Postgres is reachable only inside the compose network.
  *Why:* one command gives a working, seeded API for review, without Docker-in-Docker in the build and without a port clash with a local database.
```

## 6. Commit message
`build: add Actuator health, Dockerfile and docker-compose for local run`

## 7. Done-when
**Automated:**
- `./mvnw verify` green with Docker: Surefire 52/0/0/0, Failsafe 23/0/0/0.
- Failsafe log shows 3 Postgres containers.
- `git diff --stat HEAD -- src/main/java` empty.
- Commit holds 7 files: `pom.xml`, `application.yml`, `Dockerfile`, `.dockerignore`, `docker-compose.yml`, `HealthEndpointIT.java`, `ASSUMPTIONS.md`.

**Manual** (implementer, from `java/`):
1. `docker compose up --build -d` — app starts after Postgres healthy.
2. `curl -s localhost:8080/actuator/health` → `{"status":"UP"}`.
3. `curl -s -o /dev/null -w '%{http_code}' localhost:8080/actuator/env` → `404`.
4. `curl -s localhost:8080/time-deposits` byte-identical to SeedDataIT test 1 literal.
5. `curl -s localhost:8080/v3/api-docs | jq -c '.paths | keys'` → `["/time-deposits","/time-deposits/balance-updates"]`.
6. `curl -s -o /dev/null -w '%{http_code}' localhost:8080/swagger-ui/index.html` → `200`.
7. `curl -s -X POST 'localhost:8080/time-deposits/balance-updates?asOfDate=2024-02-15'` → ids 1–3 `1235595.81`, `1237653.42`, `1239711.03`, date `2024-02-15`; ids 4–6 unchanged, date `null`.
8. `docker compose exec app id -un` → `app`.
9. `docker compose down -v` — no containers left.

## 8. Deviations from the plan
1. "OpenAPI paths still exactly two" not repeated; `TimeDepositApiIT` test 6 guards it.
2. Two extra health tests (only health exposed; DB indicator UP).
3. `show-details: never` set explicitly.
4. `HealthEndpointIT` shares SeedDataIT's context (no extra container).
5. `-Dmaven.test.skip=true` in the image build + allowlist `.dockerignore`.
6. New `## Operations` section in `ASSUMPTIONS.md`.

## 9. Open questions
1. Automated image-build test? (a) **Recommended: no** (slow, needs network every verify). (b) Yes, separate `*IT`.
2. Keep Postgres data across `down`? (a) **Recommended: no volume.** (b) Named `pgdata` volume.
3. Runtime base image? (a) **Recommended: `eclipse-temurin:17-jre` (Ubuntu).** (b) `17-jre-alpine`.
4. App container `HEALTHCHECK`? (a) **Recommended: none.** (b) Add one with an installed tool.

## Decisions
- Q1: **No automated image-build test** (user, Gate 1).
- Q2: **Named volume** (user, Gate 1) — overrides section 4 "No named volume" and the ASSUMPTIONS text:
  - `docker-compose.yml`: add to `postgres` `volumes: [ "pgdata:/var/lib/postgresql/data" ]` and a top-level `volumes: { pgdata: {} }` (block style YAML).
  - Effect: data survives `docker compose down`/`up` (balances keep what earlier POSTs paid). The seed changeset runs once, on the first start against an empty volume (Liquibase records it). Reset with `docker compose down -v`.
  - Manual done-when: start from a clean state (`docker compose down -v` first, if a previous run exists) so step 4 and step 7 literals hold; add a step between 7 and 9: `docker compose down` then `docker compose up -d`, wait for health, and `GET /time-deposits` still shows ids 1–3 at `1235595.81`, `1237653.42`, `1239711.03` (data persisted, seed not re-applied). Then `docker compose down -v`.
  - `ASSUMPTIONS.md` "Running in containers": replace "The database is not kept across `docker compose down`, so every fresh start has the seed data again." with "The database is kept in a named volume (`pgdata`), so data, including interest already paid, survives `docker compose down`; the seed is loaded once, on the first start. `docker compose down -v` deletes the volume and the next start is seeded again."
- Q3: **`eclipse-temurin:17-jre`** (user, Gate 1).
- Q4: **No `HEALTHCHECK`** (user, Gate 1).
- Design approved by the user at Gate 1, with the Q2 named-volume change above.

## Wrap-up
- Commit: `c20d992` — `build: add Actuator health, Dockerfile and docker-compose for local run` (7 files). Not pushed. Commit hook ran `./mvnw -q verify` green.
- Verify (Docker): Surefire 52/0/0/0, Failsafe 23/0/0/0 (9 + 8 + 3 + 3); 3 Postgres containers (HealthEndpointIT reuses SeedDataIT's context). `src/main/java` unchanged. `docker compose config -q` OK.
- Tests-first check: `HealthEndpointIT` failed to compile only on missing Actuator types.
- Manual done-when (implementer): all 8 steps passed (health UP, `/actuator/env` 404, seeded GET, api-docs two paths, Swagger 200, POST 2024-02-15 → 1235595.81 / 1237653.42 / 1239711.03 with ids 4–6 unchanged, user `app`); Q2 restart check passed (balances persisted, seed not re-applied); `down -v` removed containers, network and `time-deposit_pgdata`; image (572 MB) removed. Dockerfile needed no adjustment.
- Review: no findings. Wording note (not changed): the `/actuator` discovery root is also served, listing only health links.
- Next: Step 9 — docs (`RUNNING.md`, final `ASSUMPTIONS.md`, `AI_USAGE.md`).
