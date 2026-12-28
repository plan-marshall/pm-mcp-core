# Landing Analysis: PLAN-CL-116 — the letters of an epic and the report of an end

epic: pm-mcp-core-closure
workstream: WS-03
pr: #1317 (merged as 270c87e40, 2026-12-28)

> Landing record for PLAN-CL-116, a `land-spec` run (message `-001` of `rb-cl-116-the-letters-of-an-epic-and-the-report-of-an-end`). The message is a lead; what the orchestrator re-read is said below. Read at `0a4367daf`.

## Corroborated against ground truth

- #1317: 62 files, +1788/−313, every check green, no open review thread, the runs of the merge commit on `main` green. `total_tokens` is unknown (not a defect). Coverage, the open Sonar findings and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 7 of 7. Six are met; D6 partly. Of the four majors of PLAN-CL-114, M1, M2 and M4 are closed and M3 for the normal return.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the letters of an epic | met; the half creation is not adoptable in one place (M2) | `EpicIdentityActs.writeAtCreation` |
| D2 an end is reported once | met; one repeat throws (M1) | `EndReportProof`; `CleanupCheck` |
| D3 five statements, one constructor | met | `StartSources.Repository` |
| D4 the cap of the re-offers | met; the guide names some callers (minor 2) | `WaitRequest.RE_OFFER_BUDGET` |
| D5 no task in a stale envelope | met for a holding and a suspended task | `TaskProtocol.withdrawForRevision` |
| D6 every way out closes the window | partly (M3, M4) | `WorkflowEngine.enter`, `callsTheHandBack` |
| D7 the key block over two reads | met | `WorkerActivityPump`; `SecretRedactor` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] majors placed, minors dispositioned (Follow-Ups, `closing-register.md`)
- [x] `epic.md`, charters, resume anchor and view

## Follow-Ups

- M1, M2 and minors 1 and 2: **PLAN-CL-118 D3**. M3, M4 and minor 5: **PLAN-CL-117 D1**.
- Minors 3, 4 and 6: `closing-register.md`.

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents: D1 to D4; D5 to D7. The orchestrator re-read the code and the specification of all four majors and of minor 1.
- **Verdict:** layer 1: the adoption asks for an absent directory, while the order of D1 leaves one behind (M2). Layer 2: D6 closes two of the ways out it names, not all (M3). Layer 3: no blocker, four majors. The assembly calls none of it yet.
- **Not read:** the composer's ways to refuse, the texts of the default units. No build and no test was run; the assembly was searched for callers and not read.

## Majors

- **M1. The repeat of an epic's end behind its tombstone throws at the start of the daemon** (`EpicArchiveLedger.settleTerminal:332`). `owed-outside.adoc:2203` tells the assembly to settle every ended epic again at each start and says that the repeat behind a tombstone is refused and reports nothing. After a cleanup the method finds no status and throws, at every start.
- **M2. An epic whose creation stopped behind its mark can be neither adopted nor run** (`EpicIdentityActs`, State Catalogue 09:475). The mark creates `epics/<epic_id>/`, and `start-epic.adopt` asks that this directory is absent. The ledger is active and keeps its letters. The reason of the order, that a half creation is adoptable, does not hold in this window.
- **M3. A plan paused after its task rests on the exit of its phase with the window open** (`WorkflowEngine.Run.enter`, `pauseHolds`). The envelope ends `lost`, the phase goes to its terminal `hand_back`, and the pause holds there; only the call state behind it closes the window. The operator can accept a revision, which is applied to a plan that is then handed back. ADR `workflow-engine/042` promises every way out.
- **M4. A return whose composition was refused goes on as if the pull request had been adopted** (`WorkflowEngine.enter`, `composeAtEntry`). The entry lives in two fields of the advance. When the condition clears, the next advance enters `finalize.next-step` without it, the port answers nothing, and the plan runs on the old version with its window open. It is unlikely, because the composition has to be refused first.

## Minors

1. A deletion that fails between the first child and the tombstone is never due again, because the check passes over a store without a status; Timeouts 03 says that it is.
2. The guide names two of the calls that take the budget of the re-offers. No text says that the ledger step runs under the project's workspace lock.
3. With `plans_after_days: never` the end reports of kept plans stay for good; the setting does not say so.
4. A fenced or swept task is queued with its question; a revision applied before its next offer withdraws nothing.
5. Statements: State Catalogue 04:286, Workflow DSL 03:319, Store Schemas 01:40 and 02:28, `core-queue.adoc:36`, and the step that the entry of the hand-back is said to record `failed`, which no engine code does.
6. `withdrawWaitingTask` hands the plan task to an adapter that has to look up by the question.

## Claims of the message found wrong

- "Every way out of a plan's run closes the window": M3 and M4.
- "Recorded `failed` at the hand-back" is the specification's rule and not what the engine does.
