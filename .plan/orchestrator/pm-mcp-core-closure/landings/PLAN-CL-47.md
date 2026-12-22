# Landing Analysis: PLAN-CL-47 — The task diff record

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1169 (merged by the merge queue as 1b7a4615de1fb80c749d9f2e002a752bd46df14d, 2026-12-22); documentation #280

> Landing record for PLAN-CL-47, the first landed run of `land-spec` in this epic (sender `rb-cl-47-task-diff-record`, message `-001`). The run's message is a lead; what the orchestrator re-read at the merge commit is said below.

## Corroborated against ground truth

- #1169 is merged at `1b7a4615d`. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `effort` (recorded as unknown, not a defect). `review-gate` re-read 2026-12-22: 0 unresolved threads, 0 body findings; the run counts 5 body findings by hand and says that the gate parsed none, which the skill describes. Sonar, coverage and the merge-group run are as the run states them, not re-read.
- No class of the submit path has a caller in `src/main` (`git grep` for `TaskSnapshotCapture.take`, `TaskBoundaryCheck.check`, `TaskSubmitVerification`, `ChangeAttribution.derive`, `withStartSnapshot`, `siblingOverlaps`), so nothing that runs is affected.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 snapshot | **partial** | snapshot, diff and persistence built; an `infeasible` task records no end snapshot (M1); the start snapshot is stored and never read |
| D2 boundary check | met as a pure function | `TaskBoundaryCheck.java:205-227`; both checks are skipped when the changed paths are unknown (M5) |
| D3 independent re-run | **partial** (the run says done) | start and judgement built; the hold is a returned value only (M2) |
| D4 record and attribution | met as a library | one `ScopeTransaction` for task, ledger row and references |
| D5 unplanned changes | **partial** (as reported) | round provenance unbuilt: the ledger row has no `remediation` member before PLAN-CL-85 |
| D6 protected paths | met | the PLAN-CL-53 residue is closed; the failing run ids are not re-read |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `1b7a4615d`; the orchestrator re-read the code, schema, ADR and test behind every major at that commit.
- **Verdict:** 0 blockers, 7 majors. The leaf's eighth (the red state of D1 to D5 is a compile failure and no failing run id) is kept as a minor: the pull request says so, and a class that does not exist can only fail to compile.

| Major | File:line | Triggering input | Effect |
|-------|-----------|------------------|--------|
| M1 (layers 2, 3) | `PlanTaskRecord.java:421-424, 577-587, 603` | a task edits A and ends `infeasible`, the next changes nothing | the next task passes the empty-diff check and is recorded as the author of A |
| M2 (layer 2) | `TaskSubmitVerification.java:221-241`, `EnvelopeEntity.java:287-306` | a second submit while the job runs | a second job starts; nothing records the first; the entity's own `submit` still advances without verification |
| M3 (layers 1, 3) | `PlanTaskRecord.java:421-424`, `Acceptance` | a restart while the job runs | the snapshot of the submit is lost, a new one holds later writes; `Accept` names no job |
| M4 (layers 1, 3) | `TaskSubmitVerification.java:227-230` | a documentation task without a command, which the specification allows | it can never complete; ADR `workflow-envelope/007` states it and gives no way out |
| M5 (layers 1, 3) | `TaskBoundaryCheck.java:213-226`, `TaskSubmitVerification.java:407-409` | one failed git read at the submit | a task with an unaccepted protected change completes; the commit check still catches it |
| M7 (layer 2) | `TaskSubmitVerificationTest.java:174` | — | the only proof that a held task stays in progress asserts the unchanged input object |
| M8 (layers 1, 2) | `task-record.schema.json:82`, ADR `core-store/145`, `TaskSubmitVerification.java:339-345` | — | three statements the code does not hold (end snapshot of a removed task; a restored path; an unmeasured set answered as "none") |

M2 needs care in reading: the run did not hide it. The guide and the register leave the wiring to the assembly; but the hold is what D3 asks for, and the register does not name it.

## Minors kept here (no deliverable)

- A repeated settlement answers `task_record_changed`, not the earlier record. No crash test between two targets of one transaction.
- A removed task that had completed drops out of the attribution although its row exists; without a references record the unplanned changes are lost.
- `contentDigests` says nothing about symbolic links, directories and mode changes; ignored files are invisible to snapshot and boundary check; NTFS and HFS aliases are untested.
- A command with a character outside ASCII or longer than 4096 is refused for ever.
- Two breach-kind enumerations (`TaskBoundaryCheck.Kind`, `FootprintBoundary.Kind`).
- `JGitOperations.readFileOfWorkingRepository` may be unreachable since `git-core` reads the directory itself; ADRs provider-git 018 to 020 still call it an upstream request.

## Metrics and Anomalies

- Tokens and effort: unknown. Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311.
- The run asked the operator one question (an upstream snapshot broke a test) and set `skip-bot-review` on the operator's word; the commits after `703d641d5` had no reviewer.
- Two moves of `main` that touched documents only cost a full gate round each (about 30 minutes, the run's figure).

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

Routed by the standing rule for leftovers (operator, 2026-12-13):

- M2 to M5, M7 and the third statement of M8: **PLAN-CL-48 deliverable 6**, with two questions to the operator.
- M1 and the other two statements of M8: **PLAN-CL-48 deliverable 7**.
- Round provenance (D5): **PLAN-CL-85 deliverable 1**, which adds the member it reads.
