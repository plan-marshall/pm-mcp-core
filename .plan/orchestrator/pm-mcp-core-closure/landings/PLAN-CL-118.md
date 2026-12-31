# Landing Analysis: PLAN-CL-118 — a role that stays shut and an epic nobody can adopt

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1334 (merged as 1502f4716, 2026-12-29)

> Landing record for PLAN-CL-118, a `land-spec` run in one pull request (message `-001` of `rb-cl-118-a-role-that-stays-shut-and-an-epic-nobody-can-adopt`). The message is a lead; what the orchestrator re-read is said below. Read at `1502f4716`, the cited lines again at `4b2c0ac2b`.

## Corroborated against ground truth

- #1334: 84 files, +3270/−453. No check of the pull request failed; Maven Build, Integration Tests and Scorecard of the merge commit on `main` green. All 7 review threads resolved; Sonar 0 open issues on the pull request.
- The message counts 9 findings in review bodies, all handled; the comment that answers the nine is on the pull request.
- `total_tokens` is unknown (not a defect). Test totals, coverage and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 5 of 5. All five are met in the code.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 a dead probe no longer keeps a role shut | met | `SupervisionPass` (tellGuard, closeHeld, claimEnd); `StartFailureGuard.startFailed`; `SupervisionPassStartFailureTest` |
| D2 a bare repository after `git sparse-checkout` | met | `GitWithheldFiles.isMarkedBare`; `ShortLandingGitPrimitive.discard` |
| D3 the repeated end, the half-created epic, the deletion that failed | met; adoption by text, because this repository has no predicate for it | `EpicArchiveLedger.settleTerminal`; `ArchiveDeletion.replaceByTombstone`; `UnfinishedDeletionTest`; State Catalogue 09:475 |
| D4 the reason of a chat's offer and two register rows | met | `RoutedRole`; `StartChat.Offer.Disabled`; `ChatOpenPrimitive` |
| D5 the writer of a catalogue file | met | `CatalogueChange`; `StagedPair.settle`; `MachineConfigurationStore`; `CatalogueLoaderTest` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] findings placed (Follow-Ups, `closing-register.md`)

## Follow-Ups

- False statements 1 and 2: **PLAN-CL-127 D5** (until the cut of 2026-12-30 PLAN-CL-121 D6).
- Minors 1 to 7: `closing-register.md`.
- Store Schemas 12 names an audit record `worker_starts_stopped` that nothing writes. It is older than this plan: **PLAN-CL-121 D3**.
- plan-marshall-mcp can wire the catalogue routes and the repeat of the ends at the start of the daemon; no worker is started on the eligibility gate alone (`landings/PLAN-CL-108.md` M3).

## Three-Layer Analysis

- **Dispatch:** one read-only sub-agent for the whole landing. The orchestrator re-read the lines of both false statements and of minors 1 to 4 and 6; the rest is the sub-agent's reading.
- **Verdict:** layer 1: two false sentences, both written by this plan. Layer 2: no missing code. Layer 3: no blocker, no major.
- **Not read:** the test bodies of D4, the last part of the change to `StagedPairTest`, plan-marshall-mcp and pm-mcp-clients. No build and no test was run.

## False statements

1. Model Work 08 (line 20) and State Catalogue 09 (line 393) call an epic adoptable when `epics/<epic_id>/` "holds no `status.json`". A deleted epic's directory holds a tombstone and no status either. The re-check of the adoption (State Catalogue 09, line 475) and ADR `workflow-epic/013` exclude it, so an offer built from line 393 names an epic whose adoption is then refused.
2. `owed-outside.adoc:2239` says that behind the tombstone no repeat finds an end and that every repeat but `settleTerminal` is refused `unknown_scope`. A deletion that stops behind its tombstone leaves the status beside it, and this plan makes that a regular state. `EpicRelease.release` and `EpicCancel.integrityAbort` read the status alone, find the end and settle it again. The report's journal keeps that harmless.

## Minors

1. `ArchiveDeletion.unfinished` answers empty for a tombstone that cannot be read; with the status gone, that leftover is never due again.
2. `StartFailureGuard.rebuild` sets the count back at a generation the runtime ended on instruction; the live guard does not. After a restart such a role is released early.
3. `StagedPair.settle` completes a stopped write over whatever regular file stands at the path later, and the refusal of an occupied path does not name the write that waits.
4. The reason of a level file that cannot be read holds an absolute path (`CatalogueLoader`, `e.getMessage()`); older than the plan.
5. A close that finished can be noted again by a start already under way, which costs one call on a closed task; a start that waits can bring a worker for it.
6. The class Javadoc of `MachineConfigurationStore` says that every read takes the catalogue lock first; `read()` takes a snapshot before it.
7. A report can be lost when an end was committed and never reported and its store is deleted before any repeat; older than the plan.

## Claims of the message found wrong

- The list of files beyond the Expected Surface leaves out `LossDetection`, `WorkerEnding`, `EndReportProof`, `DecisionChat`, Model Work 08, Timeouts 03 and several tests; each is explained by a deliverable.

## The run's other residue

- The security finding "proved by reading" is not named. The sub-agent's best match is the second look at the paths in `StagedPair.write` (~75 %), whose fix holds by reading.
- Pull requests with documentation only broke `main` twice (#1328, #1335). `PLAN-AR-36` of `pm-mcp-core-architecture` removes the tests that read the specification.
- #1337, a pull request of its own, leaves the part that records stalls to plan-marshall-mcp (`owed-outside.adoc`).
