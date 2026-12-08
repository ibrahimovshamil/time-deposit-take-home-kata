# Time Deposit kata — project rules

Project root is this `java/` folder; start Claude here. Brief: `README.md` (copy of `../README.md`;
the original wins if they differ). Plan: `docs/PLAN.md`. `ASSUMPTIONS.md` and `AI_USAGE.md` live here too.
Workflow: `/plan-task` makes the plan, `/deliver-step N` builds one step of it.

## Commands
- `./mvnw verify` — full build: unit + Testcontainers integration tests. Docker must be running.
- `./mvnw -q test` — fast unit tests only.
- JDK 21 is installed, but the build targets Java 17. Do not use Java 18+ APIs or syntax.

## Never break
- `src/main/java/org/ikigaidigital/TimeDepositCalculator.java` is the production calculator. It is
  frozen byte-for-byte (a hook blocks edits). Wrap it, never change it, never move it.
- Calculator results must never change: same inputs → same `balance` and `lastInterestAppliedDate`.
- Tests assert **literal** expected values. Never recompute the interest formula inside a test.
  To get an expected value for existing behaviour, run the original code once and hard-code the result.
- Exactly two business REST endpoints. Swagger/health do not count.
- Never `git commit` or `git push` without the user's explicit approval in this session.

## Things the code does that look like bugs but are the spec
- Math is `double`; interest is rounded with `new BigDecimal(double).setScale(2, HALF_UP)`.
  Switching to `BigDecimal` arithmetic changes some results — don't.
- No plan earns interest at age ≤ 30 days. Student only while age < 366; premium only when age > 45.
- Plan types are case-sensitive; unknown types earn nothing.
- `lastInterestAppliedDate` is set when raw interest > 0, even if it rounds to 0.00. It is never read.
- Each run adds one month of interest. Running twice pays twice. Do not add a guard.
- Withdrawals are stored and returned but do not affect the calculation.

## Architecture
Hexagonal. `domain` has no Spring/JPA imports. Adapters (`adapter/in/web`, `adapter/out/persistence`)
depend on application ports, never the other way round. Spring wiring lives in `config`.

## Working style
- One plan step = one atomic Conventional Commit (`feat:`, `test:`, `refactor:`, `build:`, `docs:`).
- Smallest change that satisfies the step. No gold-plating, no extra endpoints or features.
- Assumptions go only in `ASSUMPTIONS.md`. AI setup notes go in `AI_USAGE.md`.
- `docs/drafts/` holds a hand-made reference plan. Do not read it unless the user asks to compare plans.
