# Landing Analysis: PLAN-CL-12 — How an epic reacts to its plans

epic: pm-mcp-core-closure
workstream: WS-03
pr: #1222 (merged by the merge queue as e04964031, 2026-12-24)

> Landing record for PLAN-CL-12, a `land-spec` run (sender `rb-cl-12-epic-reactions`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1222 is merged at `e04964031`, 13 checks green, none failing; review gate `all_handled`, no open thread. `total_tokens` unknown (not a defect). Builds, Sonar and failing runs are as the run states them, not re-read.
- The run queued the merge although `main` had just moved (#1220) and did not repeat its gates; the merge queue built the merged result. The files both changed read coherently.

## Deliverable Fidelity vs Spec

The run claims 5 of 5.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 reconciliation | **partial** | settles as specified; M1 and M5 |
| D2 reaction on an ended plan | **partial** | holds, overlap facts and predicates are right; M2 and M3 |
| D3 admission and failed start | met | an admitted row counts in the same pass, in all three modes |
| D4 the epic told of the operator's acts | **partial** | told after the commit; a loss in between is not made good (M4) |
| D5 the recut report | met | at least once, as ADR and guide say |

## Three-Layer Analysis

- **Dispatch:** one read-only sub-agent; the orchestrator re-read the code and the clause behind every major. None is reproduced by a run. No production class here calls the four classes yet; the assembly owes the wiring.
- **Verdict:** 0 blockers, 5 majors.
- **M1 (layer 3):** `EpicReconciliation.retirable` reads a lesson without the lock and does not look at its integrity. `endClaimApplied` then refuses a tampered or untracked lesson, nothing is staged, and `ScopeTransaction.commit` throws without a target. The row stays `handed_back` and every later pass throws again, so no row of the epic is reconciled. The orchestrator found the same fault in `PlanEndActs.releaseLessons`: the end of a plan whose every claimed lesson is refused throws before the epic is told.
- **M2 (layer 2):** a `prerequisite` follow-up does not become a prerequisite of its source. Phase Workflows 08 § Follow-Up Plans says "this plan's row gains it as one (so the two are ordered and the staging guards admit both)". On the source's own surface it is refused and stays a proposal while the source waits for it. ADR 018 records the deviation; the message names it as residue only.
- **M3 (layer 3):** the hold `prerequisite_ended` has one writer and nothing lifts it. The dependants of a handed-back plan stay held after its pull request was merged and its landing recorded, and a re-cut carries the hold over.
- **M4 (layers 2 and 3):** the acts tell the epic after their commit; a stop or an exception in between loses the `cancelled` or `abandoned` record for good, and the pass repairs the row only. The specification still says "in the act's transaction". The spec had left the choice to the operator at the outline; the run took it and did not list it as a question.
- **M5 (layer 1 and 3):** a handed-back plan has its one landing already, so the merge that settles its row is written nowhere in the ledger. The specification asks for the merge facts and allows one landing per plan; a correction is an `annotation`.

## Minors kept here (no deliverable)

- `EpicPlanFollow` reads the row and replaces it under two holds of the lock, and moves the row of a detached plan. Both taken into PLAN-CL-106 D8.
- An exception while one plan's landing facts are derived ends the pass. Taken into PLAN-CL-106 D7.
- In off mode the second of two overlapping rows is reported as launchable and as waiting, and the wait names a plan that does not run.
- A start that always fails is offered again in every pass, without a recorded reason (`PM-WATCH-STORE-55`, undecided).
- An empty recut proposal can be saved as an open draft; not traced to its end.
- The overlap facts are not noted in the landing record (Model Work 08 item 5 against ADR 018).

## Watch items the closed package `epic-auto` named

- `PM-WATCH-DISP-38` has its owner (`doc/plans/start-from-clients.adoc`); `PM-WATCH-DISP-50` is covered here, its rest is the assembly's.
- `PM-WATCH-DISP-39`, `PM-WATCH-DISP-54`, `PM-WATCH-STORE-53` and `PM-WATCH-STORE-55` have none (`epic.md`, Open Defects).

## Metrics and Anomalies

- Harness `claude`, models `claude-fable-5-2` and `claude-opus-5-6`, plugin 0.1.2311. No `Co-Authored-By` trailer: the session's instruction was against it.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1, M3 and M5: **PLAN-CL-106 deliverable 7**. M2 and M4: **PLAN-CL-106 deliverable 8**.
- The reconciliation and the reaction on an ended plan must not be wired in plan-marshall-mcp before PLAN-CL-106 has landed.
