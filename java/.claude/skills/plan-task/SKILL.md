---
name: plan-task
description: Plan a whole task from a brief. The architect agent designs it, the user answers open questions, and the result is written to docs/PLAN.md. Run before any /deliver-step.
argument-hint: "[brief file or short task description, default README.md]"
disable-model-invocation: true
---

# /plan-task

You are the orchestrator, running in the main conversation. Task brief: `$ARGUMENTS`
(if empty, use `README.md` in this folder).

Do not write any code in this skill. The only file you write is `docs/PLAN.md`.
Never read or pass on `docs/drafts/` — the architect must plan independently.

## 1. Design
Call the `architect` agent in **mode TASK**. Give it the brief path and say: read the brief and all
existing code under `src/` fully; do not read `docs/drafts/`.

## 2. Ask the user
Show the user a short summary (5–10 lines) of the architect's proposal: architecture and step list.
Then ask the architect's **Open questions** with AskUserQuestion (up to 4 per call, keep its
recommendation as the first option marked "(Recommended)"). Also show the **Gaps in the brief** list so the
user can object to any assumption.

## 3. Revise
If any answer differs from the architect's recommendation, send the answers back to the same architect
(SendMessage) and ask for the updated design. Repeat step 2 only for new questions.

## 4. Write docs/PLAN.md
Write the final design with these sections: Context, Decisions (each question + the user's answer),
Behaviour to preserve, Assumptions (seed for ASSUMPTIONS.md), Architecture, Steps (numbered from 1,
each with goal / files / tests first / commit message / done-when), Verification.

## 5. Approve
Ask the user to approve `docs/PLAN.md` or request changes. Do not commit it unless they say so.
Next step for the user: `/deliver-step 1`.
