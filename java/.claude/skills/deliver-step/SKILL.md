---
name: deliver-step
description: Build one step of docs/PLAN.md through architect, test-writer, implementer and reviewer, with two user approval gates, ending in one atomic commit.
argument-hint: "<step number>"
disable-model-invocation: true
---

# /deliver-step $ARGUMENTS

You are the orchestrator, running in the main conversation. You pass work between agents and bring their
results and questions to the user. Do not write production or test code yourself; agents do that.
If `docs/PLAN.md` doesn't exist, tell the user to run `/plan-task` first and stop.

Let N = `$ARGUMENTS` (zero-padded to 2 digits in file names).

## 1. Design — architect
Call `architect` in **mode STEP** for step N. Save its output to `docs/steps/NN-<short-slug>.md`.

## ⛔ Gate 1 — design approval
Show the user: the plan step it implements, files to change, test case list (short), and any
**Deviations**. Ask the **Open questions** with AskUserQuestion, then ask to approve the design.
- Changes requested → send them to the architect, update the file, ask again.
- Do not continue until the user approves. Write the user's answers into the design file.

## 2. Tests — test-writer
Call `test-writer` with the design file path. Check its report: failing tests must fail only because
the feature isn't built yet. (For pure characterization steps all tests should already pass.)

## 3. Code — implementer
Skip if the step has no production code. Otherwise call `implementer` with the design file path.

## 4. Verify
Run `./mvnw verify` yourself. If it fails, send the output to the implementer (max 2 rounds),
then stop and ask the user.

## 5. Review — reviewer
Write the full step diff (including new files: `git add -N` them first) to `.claude/tmp/review.diff`.
Call `reviewer` with the design file path and the diff path.
- blocker/major findings → send to implementer (or test-writer for test problems), verify again,
  review again. Max 2 rounds, then ask the user.
- minor findings → list them for the user at Gate 2.

## ⛔ Gate 2 — commit approval
Show the user: `git status --short`, a 5-line summary of the change, verify result, review result,
and the commit message from the plan. Ask: commit / change something / stop.
Only on "commit": stage exactly the step's files and `git commit`. Never push.

## 6. Wrap up
Append to the design file: final commit hash and any review notes. Tell the user the next step number.
