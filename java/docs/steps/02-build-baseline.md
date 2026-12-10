# Step 2 — Build baseline

## 1. Plan reference
> ### Step 2 — Build baseline
> - **Goal:** Maven wrapper, Spring Boot 3.5 parent, Java 17 release, Surefire/Failsafe split, application class. Nothing wired.
> - **Files:** `mvnw`, `mvnw.cmd`, `.mvn/wrapper/*`, `pom.xml`, `src/main/java/org/ikigaidigital/timedeposit/TimeDepositApplication.java`, `src/main/resources/application.yml`.
> - **Tests first:** none new; Step 1 tests must stay green (20). Drop the explicit `junit-jupiter-params` (now from `spring-boot-starter-test`) and configure Surefire to report `@ParameterizedTest` rows by display name.
> - **Commit:** `build: add Maven wrapper and Spring Boot 3.5 baseline targeting Java 17`
> - **Done when:** `./mvnw verify` green; the commit hook now runs the build.

## 2. Files
All paths relative to `java/`.
- `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties` — generated, "only-script" type (no `maven-wrapper.jar` committed). `mvnw` must be mode 100755.
- `pom.xml` — rewrite (outline below).
- `src/main/java/org/ikigaidigital/timedeposit/TimeDepositApplication.java` — new.
- `src/main/resources/application.yml` — new, one property.
- Do not touch `TimeDepositCalculator.java`, `TimeDeposit.java`, `TimeDepositCalculatorTest.java`.
- `target/` is already ignored by `../.gitignore`.

### Wrapper generation (one-off)
```
cd java
JAVA_HOME=$(/usr/libexec/java_home -v 21) mvn -N org.apache.maven.plugins:maven-wrapper-plugin:3.3.2:wrapper -Dtype=only-script -Dmaven=<version per Q1>
```
- Check `git ls-files -s mvnw` shows `100755` after staging (else `chmod +x mvnw`) — the hook skips the build if `mvnw` is not executable.
- Check `.mvn/wrapper/maven-wrapper.properties` `distributionUrl` names the pinned version.

### pom.xml outline
- `<parent>`: `org.springframework.boot:spring-boot-starter-parent`, latest **3.5.x** patch on Maven Central at build time, pinned exactly.
- Keep `groupId org.ikigaidigital`, `artifactId time-deposit-kata`, `version 1.0-SNAPSHOT`.
- `<properties>`: only `<java.version>17</java.version>` (parent maps it to `maven.compiler.release` → `--release 17`). Remove `maven.compiler.source/target` and `project.build.sourceEncoding` (parent sets UTF-8).
- `<dependencies>`:
  - `spring-boot-starter` (compile) — core only, no web, no JPA.
  - `spring-boot-starter-test` (test) — brings JUnit Jupiter incl. params, AssertJ, Mockito.
  - Remove explicit `junit-jupiter-engine`, `junit-jupiter-params`, `assertj-core` (BOM-managed).
- `<build><plugins>`:
  - `spring-boot-maven-plugin` (no version; `repackage` at `package`).
  - `maven-surefire-plugin` (no version → parent-managed 3.5.x replaces 3.0.0-M3) with:
    ```xml
    <statelessTestsetReporter implementation="org.apache.maven.plugin.surefire.extensions.junit5.JUnit5Xml30StatelessReporter">
        <usePhrasedTestCaseMethodName>true</usePhrasedTestCaseMethodName>
    </statelessTestsetReporter>
    ```
    so the XML report uses JUnit display names.
  - `maven-failsafe-plugin` (no version, no executions — parent pluginManagement binds `integration-test`/`verify`; default includes `**/*IT.java`).
  - Remove the explicit `maven-compiler-plugin` 3.8.1 block.

### TimeDepositApplication.java
```java
package org.ikigaidigital.timedeposit;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class TimeDepositApplication {
    public static void main(String[] args) {
        SpringApplication.run(TimeDepositApplication.class, args);
    }
}
```
Component scan starts at `org.ikigaidigital.timedeposit`; the legacy package is not scanned (correct — legacy classes are created explicitly in `config` in Step 6).

### application.yml
```yaml
spring:
  application:
    name: time-deposit
```

## 3. Test cases
No new test classes. Checks that prove the step:

| # | Check | Command / location | Expected |
|---|---|---|---|
| 1 | Unit tests unchanged | `./mvnw verify` | Surefire `Tests run: 20, Failures: 0, Errors: 0, Skipped: 0`; `BUILD SUCCESS` |
| 2 | Rows by display name | `target/surefire-reports/TEST-org.ikigaidigital.TimeDepositCalculatorTest.xml` | `tests="20"`; contains the row descriptions (e.g. the basic-at-age-45 and null-plan-at-age-30 rows); no `singleDeposit…[n]` names |
| 3 | Failsafe wired | `verify` log | `maven-failsafe-plugin:…:integration-test` then `No tests to run.`, then `…:verify` |
| 4 | Java 17 target | `javap -v -cp target/classes org.ikigaidigital.timedeposit.TimeDepositApplication \| grep major` | `major version: 61` |
| 5 | Executable jar | `ls target/time-deposit-kata-1.0-SNAPSHOT.jar` | exists |
| 6 | Wrapper pins Maven | `./mvnw -v` | pinned Maven version, `Java version: 21.x` |
| 7 | Legacy and Step 1 tests frozen | `git diff --exit-code -- src/main/java/org/ikigaidigital/TimeDepositCalculator.java src/main/java/org/ikigaidigital/TimeDeposit.java src/test/java/org/ikigaidigital/TimeDepositCalculatorTest.java` | no output |

No `@SpringBootTest` context-loads test (see Q2): with only `spring-boot-starter` it proves little, it would break in Step 5 when JPA needs a datasource, and Step 6's `TimeDepositApiIT` proves the full context boots.

## 4. Implementation notes
- No web/JPA starters yet: `spring-boot-starter-data-jpa` without a datasource makes any context start fail; web belongs to Step 6.
- JDK: in this environment `JAVA_HOME` is unset and `java` on PATH is JDK 21.0.2, so `./mvnw` (and the commit hook) run on 21. Homebrew's `mvn` uses its own JDK 27 — only matters for the one-off wrapper generation, which passes `JAVA_HOME` explicitly.
- BOM bumps JUnit 5.9 → 5.12.x and AssertJ 3.23 → 3.27.x. `@CsvSource(textBlock, nullValues)`, `@ParameterizedTest(name = "{0}")` and exact `isEqualTo(double)` behave the same. Any change in count or a failure is a regression — never edit the test to fix it.
- A Mockito dynamic-agent warning on JDK 21 is harmless; leave it.
- Docker not needed (no ITs yet).

## 5. Commit message
`build: add Maven wrapper and Spring Boot 3.5 baseline targeting Java 17`

## 6. Done-when
- Checks 1–7 pass.
- The `test-before-commit` hook finds an executable `mvnw` and runs `./mvnw -q verify`; commit only goes through when green.
- Commit lists only: `pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`, `TimeDepositApplication.java`, `application.yml`.

## 7. Deviations from the plan
1. `.mvn/wrapper/*` is just `maven-wrapper.properties` (only-script wrapper, no binary jar in git).
2. The plan does not name the wrapper's Maven version; pinned per Q1.
3. Redundant `maven-compiler-plugin` block and encoding property removed (parent provides both).

## 8. Open questions
1. Wrapper Maven version: (a) **recommended 3.9.11** (stable line Boot 3.5 is built/tested with); (b) 3.10.2 (matches local Homebrew).
2. Context-loads `@SpringBootTest` now? (a) **recommended no**; (b) yes, `TimeDepositApplicationTest` (rewritten in Step 5).
3. ~~How should the commit hook get JDK 21?~~ Resolved by checking the environment: `JAVA_HOME` unset, PATH `java` is 21.0.2, so `./mvnw` uses 21. No settings change needed.

## Decisions
- Q1: wrapper pins **Maven 3.9.11** (user, Gate 1).
- Q2: **no** context-loads test; count stays 20 (user, Gate 1).
- Q3: resolved — PATH `java` is 21.0.2, no settings change.
- Design approved by the user at Gate 1. No test-writer phase: the step adds no tests.

## Wrap-up
- Commit: `88fc78b` — `build: add Maven wrapper and Spring Boot 3.5 baseline targeting Java 17` (6 files). Not pushed. Commit hook ran `./mvnw -q verify` (green) before committing.
- Verify: `./mvnw verify` on JDK 21 (PATH, no JAVA_HOME) → Surefire 20/0/0/0, rows reported by display name, Failsafe 3.5.6 "No tests to run.", class major version 61, Boot 3.5.16, Maven 3.9.11.
- Review: no findings.
