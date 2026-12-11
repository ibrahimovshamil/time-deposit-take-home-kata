# AI usage

The project was built with **Claude Code** (Anthropic's CLI agent) as the harness, using several
agents with fixed roles, human approval gates and two safety hooks. The whole setup is in this folder
and checked in: `CLAUDE.md` and `.claude/`. How to run the result: [RUNNING.md](RUNNING.md).

## Models and cost

| Role | Defined in | Model | Tools |
|---|---|---|---|
| Orchestrator | the main Claude Code session, driven by `/plan-task` and `/deliver-step` | Claude Opus 5.5 (`claude-opus-5-5`) | all; limited by the hooks |
| architect | `.claude/agents/architect.md` | `opus` | Read, Grep, Glob; `permissionMode: plan` (read-only) |
| test-writer | `.claude/agents/test-writer.md` | `sonnet` | Read, Grep, Glob, Write, Edit, Bash |
| implementer | `.claude/agents/implementer.md` | `sonnet` | Read, Grep, Glob, Write, Edit, Bash |
| reviewer | `.claude/agents/reviewer.md` | `opus`, `effort: high` | Read, Grep, Glob (read-only) |

`opus` and `sonnet` are Claude Code model aliases set in each agent's front matter. During this work
`opus` resolved to Claude Opus 5.5 (`claude-opus-5-5`) and `sonnet` to Claude Sonnet 5.5
(`claude-sonnet-5-5`), the current models of each family; the exact model per run was not recorded.

**Modes.** The architect runs in `permissionMode: plan` (read-only planning); the reviewer is read-only by its tool list and runs with `effort: high`. The orchestrator ran in Claude Code's normal permission modes: the user approved tool use as it came up (later in auto mode, where Claude Code's classifier allows routine actions), and plan mode was used once to plan a change before making it. Commits always needed the user's explicit "commit" at Gate 2, in every mode.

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

The plan and the eleven design files ([docs/PLAN.md](docs/PLAN.md), [docs/steps/](docs/steps/)) are the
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
| 9 | `0e9d297` | docs: add run instructions, assumptions and AI usage notes |
| 10 | `f98076c` | fix: keep exact calculator balances between runs and round only in the API |
| 11 | `276cafd` | refactor: add Deposit builder and withInterestApplied, share a test data builder |
| 12 | `0c8b164` | refactor: remove unnecessary dependencies, Bean Validation and MoneyConversion |
| 13 | (this commit) | test: remove tests that duplicate others or test the framework |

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
- **Step 6:** *overrode the recommendation*: Bean Validation enabled in the generated API (removed from our code again in Step 12: it validated nothing). Whole-body
  JSON assertions; `@Primary` transactional decorator.
- **Step 7:** seed loads by default; no POST in the seed test.
- **Step 8:** *overrode the recommendation*: named Postgres volume, so data survives `docker compose down`.
- **Step 10:** store the calculator's exact value (unscaled `NUMERIC`), round only for display in the API; withdrawal amounts stay `NUMERIC(19,2)`.
- **Step 11:** refactor only: `Deposit.withInterestApplied` and Lombok `@Builder` on the `Deposit` record (null withdrawals become an empty list; no new validation); one shared test fixture `TestDeposits.aDeposit()` with defaults only for fields that do not affect interest; no builders for `Withdrawal`, entities or generated DTOs.
- **Step 12:** dead-code sweep requested by the user: removed the redundant `spring-boot-starter`, our Bean Validation setup (overriding Step 6; nothing was validated; springdoc still brings `hibernate-validator` transitively), `MoneyConversion` (inlined), the duplicate `UTC` default, and settings that only repeated defaults (Liquibase changelog path, health `show-details`, generator `dateLibrary`, `@AutoConfigureTestDatabase`, DDL-only `precision`/`scale`). No plan file for this step; recorded in `docs/PLAN.md` only.
- **Step 13:** test sweep requested by the user ("no test just for the sake of it"): 82 → 65 tests. Removed tests of Lombok/Spring, config echoes, a feature the app lacks, duplicates of the 8-chained-runs tests, and, after the user's TODO review, the actuator tests, the endpoint-count change-detector, the no-lock-on-read check, `DepositTest` and the input-not-modified contract test; every remaining expected value unchanged. The user kept the null-plan-type characterization (it documents the original code, whatever the database allows) and a unit-level run-twice test for the service (no mixing of unit and integration coverage). Every original-code case now has a twin through our code with the same input, and every interest literal through our code is backed by an original-code case. A final review caught that removing the original-code mixed-list test lost the only proof that an existing date is overwritten when interest is paid; it was restored.

## Where the AI was wrong or was corrected

- **Hand calculations were not trusted.** The plan expected `1001.66` for "run twice". Running the
  original code printed `1001.6600000000001`; that literal is in the characterization row "result keeps the binary double artifact" and its contract twin.
  Step 3 normalised it to cents at the storage boundary; Step 10 later found that this was wrong (see below). The "student, age 45" case is a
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
- **Cents between runs (found by the user, Step 10).** The plan rounded every balance to cents before
  storing it (`setScale(2)`, `NUMERIC(19,2)`), assuming this only removed binary noise. Single runs
  matched and every test passed, but the original calculator carries its unrounded `double` balance from
  run to run. The user questioned the rounding; a simulation of 12 chained monthly runs (start balances
  0.01 to 20000.00 in steps of 0.07, at 1%, 3% and 5%) found 29,167 one-cent differences in 10,285,740
  results (first: basic 17.93, run 8: original `18.02000000000001`, ours `18.01`). Step 10 stores the
  exact value (`NUMERIC` without scale) and rounds only in the API; the same simulation then shows no
  differences. Tests now chain 8 runs through the port and through HTTP.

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
