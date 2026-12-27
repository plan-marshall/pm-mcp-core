# Landing Analysis: PLAN-CL-111 — the time of a plan

epic: pm-mcp-core-closure
workstream: WS-05
pr: #1290 (merged as 6189ee934, 2026-12-27)

> Landing record for PLAN-CL-111, a `land-spec` run (sender `rb-cl-111-the-time-of-a-plan`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below. Read at `eb6aad3ed`.

## Corroborated against ground truth

- #1290: 72 files, 1 thread: checks green, every review thread resolved, Sonar 0 issues, 0 hotspots, quality gate OK. `total_tokens` is unknown (not a defect). Builds, coverage and failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 5 of 5; three are met and two in part.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 `asleep` | met | `WaitReason.java:42-85`; `PauseSlices.java:87` |
| D2 `PlanTime` | partly: M2, M3 | `PlanTimeReading.java`; the split always adds up |
| D3 the completion report | met; its pause inherits M2 | `PlanCompletionReport` |
| D4 since when something waits | partly: M1 | `PlanNeedsOperator.java:208-222` |
| D5 the epic's figure and the documents | met; gaps in the registration (minors 1 to 3) | `EpicTime.java`; Store Schemas 05 |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] majors placed, minors dispositioned (Follow-Ups, `closing-register.md`)
- [x] `epic.md`, charters, resume anchor and view

## Follow-Ups

- M1 to M3 and minors 1 to 6: **PLAN-CL-115 D3**. Minors 7 to 9: `closing-register.md`.
- The gaps of the wire form go to plan-marshall-documentation with the next pull request there (Watches).

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents: D1 to D3; D4 and D5. The orchestrator re-read the code of every major. Nothing was reproduced by a run.
- **Verdict:** layer 1: D4 did not name the `delivered` line, which Store Schemas 14 defines. Layer 2: no missing test beyond the majors. Layer 3: no blocker, three majors.
- **Not read:** the assembly, the cost on long histories.

## Majors

- **M1. A decision waits "since" it was asked, not since it reached the operator** (`PlanNeedsOperator.java:208-222`). Store Schemas 14 and the Runtime Model take the delivery of the revision in force, as `OpenDecisions` does. With a quorum the two lists disagree, by minutes or more.
- **M2. A pause or an integrity hold that the end of the plan cuts off counts as something else** (`PlanEndActs.endedStatus`). It clears both and writes no row. A plan paused for three days and then cancelled reports three days of `runtime` or `build`. The run documents this as a known limit; D2 (d) asked for the opposite.
- **M3. The builds of composite states have no writer, and nothing says so** (`WorkflowEngine.java:1480-1490`, `CatalogueWaits.java:48-50`). The verification builds of every plan stay `unmeasured`. The owed row, the watch item and the message list six missing reasons and not this.

## Minors

1. The gaps of the wire form are named in the message alone; the owed row reads as if the form were served.
2. The watch item names `replan.await-prerequisite` as bound to the time; Timeouts 01 binds it to a settled job.
3. No owed row tells the assembly to fill `PlanFacts.now`; `PM-WF-14` in Traceability omits `RunningWork`.
4. `PlanTimeReading.java:189-212`: an open composite takes the kind of the running job for its whole stay.
5. `PlanTimeReading.java:66-68, 326-337`: a row is recognised as the engine's by its reason alone.
6. A breach raised after the end shows a wait of 0 s.
7. `HoldActs.appendWaitRow` writes a row that is not cut by sleep; a line is stamped at the end of an advance; a pause at once discards the wait before it.
8. The epic's figure is a floor without saying so where a plan is handed in nowhere.
9. `CleanupCheckTest.java:537` cannot tell the job's instant from the read's.

## Claims of the message found wrong

- "Every Done when is met as written": not for M1 and M2.
- "`replan.await-prerequisite` is declared with the event `TIME`": Timeouts 01 says `JOB_SETTLED`.
