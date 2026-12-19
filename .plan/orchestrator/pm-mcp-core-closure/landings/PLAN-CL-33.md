# PLAN-CL-33 landing — decision unit read-back and waiver: the own-words read-back, none-fits and later, the waiver request answer

epic: pm-mcp-core-closure
workstream: WS-06
pr: #1081

PR #1081, merge commit `3cf3bc59d` (squash through the merge queue, 2026-12-18T23:32:39Z). Lane plan id: `rb-cl-33-decision-unit-read-back-and-waiver`. Five deliverables, all reported met (`deliverables_done=5` of 5). Review gate re-read: it matches the lane (0 body findings, `merge_allowed: true`, every review predates the merge). Sonar `sonar_open_new_issues=0` per the lane; the read on the merged PR is `undecidable`.

Analysis: one read-only level-3 leaf over the merge (no build), then the orchestrator re-read the constant `Optional.empty()` of `WaiverRequestAnswer` and the constants of `NoneFitsAndLater.later()` at `3cf3bc59d`. The surface diff is 32 files. Lane telemetry: harness opencode, model `deepseek-v4.1-flash/high`, `total_tokens` and `plugin_version` `unknown` (the R09 watch).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 to D5 | **shipped as libraries** | all five classes (own-words interpretation, read-back, none-fits and later, waiver request answer, confirmation) are built and tested; none has a production caller in this repository (the assembly wiring is owed outside); the red evidence for D1 to D4 is compile-only |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf, 32 files, five deliverables.
- **Verdict:** layer 1 holds; layer 2 finds a library with no caller; layer 3 finds minors and tests that cannot fail. 0 blockers, 0 majors.

### Layer 1 — Specified

All five clauses have a built counterpart. Undeclared files were all needed (`generated-builder-refusal-exceptions.txt`, `DecisionStore.java`, `AnswerOutcome.java`, `runtime-question.adoc`); the lane's surface-delta list omits them. `QuestionContinuation.java`, `QuestionBound.java` and `OpenDecisions.java` are untouched and leave no clause unbuilt. ADR numbering is unique (`workflow-decision` 001 to 002).

### Layer 2 — Implemented

No production caller of any of the five new classes; owed to the assembly.

### Layer 3 — Correct

- **F1 (minor):** the option bound 2 to 5 is checked after the whole options array is parsed (`DecisionPartReader.java:202,226`).
- **F2 (minor):** the none-fits conditions are not enforced where none fits is produced; only the helper `noneFitsOffered` is tested.
- **F3 (minor, tests that cannot fail):** `WaiverRequestAnswer.*.decisionLogLine()` is a hard-coded `Optional.empty()` (`:158,:181`, re-read); `NoneFitsAndLater.later()` returns constants (`:216`, re-read); the clause "a recommendation leaking into the task's facts is refused" has no refusal test; the red evidence for D1 to D4 is compile-only.
- **F4 (minor):** `ReadBack.act(CONFIRM)` on an OPTION_WITH_CONDITION result drops the condition (`ReadBack.java:150,181`, re-read).
- **F5 (minor):** `passagesOccur=false` is logged for an empty passage list.
- **F6 (minor):** `Checked` is a public record that can bypass `check`; the model's reading is stored as unmasked `rationale`.
- **F7 (minor):** `ReadBackTest.ownOptionInTheOperatorsWords` asserts on its own fixture.
- **F8 (minor):** `AnswerOutcome.Accepted.answeredLines()` now carries WITHDRAWN lines and the `DecisionPartReader` Javadoc is stale.
- **Infos (F9 to F11):** the declined flag follows the catalogue; the state ids are pinned by convention only; a name clash with the nested `ReadBack` and a duplicated waiver-id pattern.

### Surface

Every undeclared file was needed; no scope creep.

### Unchecked

Build, tests, CI, Sonar, the lane's evidence logs, the assertion-message lengths (sampled only).

### Placement

The minors and infos stay in this record. F1 to F8 (the tests that cannot fail and the checks that live by convention) are carried by **PLAN-CL-34 deliverable 4** (a staged plan on the same decision and question location, which depends on this plan).
