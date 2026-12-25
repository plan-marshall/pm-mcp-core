# Landing Analysis: PLAN-CL-83 — The Phase 5 execute remainder

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1223 (merged by the merge queue as 108e046ee, 2026-12-24)

> Landing record for PLAN-CL-83, a `land-spec` run (sender `rb-cl-83-phase-5-execute-remainder`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1223 is merged at `108e046ee`; review gate `all_handled`, no open thread. `total_tokens` unknown (not a defect). Builds, Sonar and failing runs are as the run states them, not re-read. The final head was built with Java 25 only (#1228).
- Documentation pull request #283 is the run's statement and was not read.

## Deliverable Fidelity vs Spec

The run claims 8 of 8.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 worktree init, typed members | met | `WorktreeInit`, `RemediationCause`; the port text is minor 1 |
| D2 chain tail and build fate | **partial** | rows and fates as specified; the shared commit decision demands a deliverable that some remediation commits do not have (M3) |
| D3 sweep verdict | **partial** | a sweep that has nothing to build is red (M1) |
| D4 bisection | met | `LocaliseSweep`; the bound holds by reading, a real repository was not shown |
| D5 exit barrier | met | an unanswered infeasible task never passes |
| D6 unclaimed paths | **partial** | never `succeeded`, as asked; a fix that removes the path does not clear it (M2) |
| D7 declared paths | met | one sentence and one Traceability line still say the opposite (minor 2) |
| D8 Q-Gate and bypass | met | two specification places lag (minor 3) |

## Three-Layer Analysis

- **Dispatch:** one read-only sub-agent; the orchestrator re-read the lines behind every major. None is reproduced by a run. The callers of all three are the assembly or PLAN-CL-88, so nothing running is hit today.
- **Verdict:** 0 blockers, 3 majors.
- **M1 (layers 1 and 3):** `VerifySweepVerdict.exit` answers `RED` for a sweep without a constituent, and `Input` cannot say that the scope builds nothing. A plan whose realized footprint is build-neutral alone, or empty, runs no gate and is red at every sweep until the budget is spent. `DeliverableBuildScope` ends the same case `succeeded` and `FreshnessGate` calls it `exempt`.
- **M2 (layers 1 and 3):** `DeliverableBuildScope.of` takes the union of all `change` rows ever written for the deliverable. A stray file that no route claims stays in it after the remediation commit deleted the file, so the state ends `indeterminate` again and the right fix never clears it. Phase Workflows 03 prescribes the same union.
- **M3 (layer 2):** `ChainTailCommit.Input` requires `deliverableId`, and `rows` writes `plan_change`. The same decision serves `execute.remediation-commit`, whose entries `dirty`, `sweep` and `finalize` have no deliverable. `ChangeLedgerRecord.deliverableId` may be absent.

## Minors

1. `PlanWorktrees.find` is "empty when git lists no worktree there", but git still lists a deleted worktree as prunable. An adapter that follows the text makes `WorktreeInit` keep a worktree that is gone. To be settled before the adapter is written: PLAN-CL-107.
2. `TaskDescriptionSubmission:63-65` and one line of `doc/Traceability.adoc` still say that the composer takes no task list. PLAN-CL-107.
3. Phase Workflows 02 still calls a build-map refusal a blocking finding, and the catalogue row `plan.qgate` does not list the new outcome. PLAN-CL-107.
4. `QgateBypass.isForm` knows a directory by its trailing slash only, so `src/main/java` counts as one file. PLAN-CL-107.
5. State Catalogue 05 and Store Schemas 04 let `git.stage-and-commit` append the `change` and `commit` rows, and `ChainTailCommit.writeRows` appends them too. An assembly that follows both writes each row twice. PLAN-CL-88 deliverable 4.
6. After a stop between the git commit and its recorded transition the retry finds nothing to commit and owes no row, so the deliverable's build ends `succeeded` without a build. The sweep still covers the change. Confidence 65 %; PLAN-CL-88 deliverable 4 verifies it first.
7. The catalogue row of `execute.deliverable-build` does not mention that a proven baseline red is green. PLAN-CL-88 (it edits that table).

## Claims of the message found wrong

- "The same decision serves `execute.remediation-commit`" holds for the cause `deliverable` alone (M3).

## Claims of the message confirmed

- `settle` adds only the row of a job that did not succeed and left none. A failed build is green only with a covering baseline-red proof. The reading of D7(c) that departs from its words is sound. The hold for a failed ledger step and `GateInputs` for every job are in the register (`owed-outside.adoc:908`).

## Metrics and Anomalies

- Harness `claude`, models `claude-fable-5-2` and `claude-opus-5-6`, plugin 0.1.2311. 75 files.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1, M2: **PLAN-CL-107**. M3: **PLAN-CL-88 deliverable 4**.
- The Phase 5 states may be wired in plan-marshall-mcp up to the deliverable build; the sweep not before PLAN-CL-107 (M1), the remediation not before PLAN-CL-88.
