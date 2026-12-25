# Landing Analysis: PLAN-CL-88 — Phase 5 remediation routing

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1240 (merged by the merge queue as 191407f81, 2026-12-25)

> Landing record for PLAN-CL-88, a `land-spec` run (sender `rb-cl-88-phase-5-remediation-routing`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- Merged at 17:13 UTC, head `8329ae4b3`, 98 files. The review gate, read again on 2026-12-25, answers `all_handled` with no open thread. It counts 0 findings in review bodies where the run counts 2 by hand and says so.
- The public Sonar read of the pull request answers 0 open issues. `total_tokens` is unknown (not a defect). The builds, the coverage and the failing runs are as the run states them, not re-read.

## Deliverable Fidelity vs Spec

The run claims 8 of 8; the reading confirms it. Nothing in this repository calls the new code yet: the calls are owed to plan-marshall-mcp and registered in `owed-outside.adoc`.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the cause on entry, its router | met | `RemediationEntry`, `RouteBuildCause`, `CauseRouter` (read and clear in one transaction) |
| D2 the allocation | met | `AllocateRemediation.java:151-218`: one chain, one fresh envelope, one batch |
| D3 the router behind the commit | met | `RouteCommitCause`; `land_exit` is refused |
| D4 the remediation commit | met; one open end (M3) | `RemediationCommit.java:130-187`, `ChainTailCommit.java:293-360` |
| D5 the failure kinds | met | `FailureEnvelope.java:127-202`, `EvidenceGathering` |
| D6 owed rows, budget check, doubles | met | `RemediationOffer.checkBudgets`, ADR 026, `RemediationCallSitesTest` |
| D7 the sanity keys, the mutation finding | met; see M1 and M2 | `AddedLinesStep.java:206-241`, `MarkersStep`, `GoldenFindings` |
| D8 the gap records | met | `GapRecord`, `GapCodec`, `GapAppender`, `StatusGapPort`; the schema is shown in two steps, as the run says |

## Parallelization Feedback

- `DeliverableBuildFate.java` was changed here and is in the surface of PLAN-CL-107, whose spec says the two share no code file. PLAN-CL-107 merged `main` after this landing; its spec runs and is not edited.

## Orchestration Notes

- Harness `claude`, model `claude-opus-5-6`, plugin 0.1.2311. No reviewer saw the five commits after `14e681230`; the sub-agent read them and found no major.
- Every build failed from 15:20 UTC until #1241 merged, because a `SNAPSHOT` of an outside library changed (`git-core` build 79). The run asked the operator once.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `PLAN-CL-110` D2 and D3 added; `PLAN-CL-85` told of minor 3 and of the moved lines
- [x] `epic.md`, `closing-register.md`, resume anchor and view

## Follow-Ups

- M1, M2 and the operator's question on an accepted line: **PLAN-CL-110 D2**. M3, minor 1 and the package file: **PLAN-CL-110 D3**. Minor 3: PLAN-CL-85, Standing Constraints.

## Three-Layer Analysis

- **Dispatch:** one read-only sub-agent. The orchestrator re-read the lines behind the three majors. Nothing is reproduced by a run.
- **Verdict:** layer 1: one false sentence of the specification. Layer 2: nothing missing. Layer 3: no blocker, one gap that depends on the caller, one undefined continuation.
- **Not read:** `GapRecordTest` and `PlanTaskWriter` in part, and plan-marshall-mcp, so everything about the callers is inferred from the contracts here.

## Majors

- **M1. A replaced secret can pass the credential barrier** (`AddedLinesStep.java:206-241`, `SanityRun.java:566-580`). The first equal redacted line gets the plain key, the next one `#2`. `SanityRun.GitInput` names no order of the commits, and `GitOperations.log` answers newest first. An operator accepts a fixture token of an older commit; a newer commit puts a real token on the same line. Handed in newest first, the new token takes the accepted key and is not shown, and the push publishes it. Handed in oldest first, it is asked. The adapter that decides the order is not built.
- **M2. Phase Workflows 09 names a key the code does not build** (`09-sanity-check.adoc:36`): the marker's key is said to hold the digest of the line's text, the code digests the redacted line. Major only as a false claim.
- **M3. A dirty tree that holds kept leftovers alone has no way on** (`RemediationCommit.java:139-147`, `workflow-execute.adoc:371-373`). The call is empty and nothing says how the state ends. Settled as `done`, it returns through the sweep to the exit barrier, which finds the same tree dirty, with no bound. State Catalogue 05 deletes the safe leftovers and those the review names; one the review keeps (`keep_tracked`) stays. Plausible, not shown.

## Minors

1. The guide tells the caller to recognise a remediation by the stored envelope id. An early end moves the open fixes to the next envelope, so the id no longer matches and the end reads as a plain chain tail. PLAN-CL-110 D3.
2. `REMEDIATION_ALLOCATED` is logged when the tasks are staged, before the commit.
3. A step-out that recovers an earlier commit returns no `fix` (`ChainTailCommit`, `decide`), although the rows of that commit are written. PLAN-CL-85 D1 needs the round there.
4. If the last fix ends infeasible while other tasks can run, the completed fixes stay uncommitted and a later chain's commit may take them. Plausible; ordinary chains seem to do the same.
5. The review kinds are only `finding` or `evidence_missing`, so "not wired" and "refused" differ by the message text.
6. A failure summary of up to 2000 characters becomes the task's title.
7. The message "a transition that moved nothing is no exception" of `GapAppenderTest` stands on an `assertThrows`.
8. ADR `workflow-finalize/013` says a line whose secret was replaced keeps its key; that holds only under the order of M1. PLAN-CL-110 D2.
9. `phase-sub-workflows.adoc` still lists its two finished tasks. PLAN-CL-110 D3.
10. `GitWithheldFilesTest` has no test for a linked worktree below a further root; the run named it (its #1248 had one).

## The question the run left to the epic

May the operator's acceptance of a credential-shaped line hold when only the secret on it changes? Decided by the orchestrator on 2026-12-25 (~78 %): the key stays, because a plain digest of a weak secret can be guessed, and a replacement in a later commit is asked again under the order of M1. What stays open is a rewritten history, in which the old line is gone; Phase Workflows 09 will say so (PLAN-CL-110 D2).

## Claims of the message found wrong

- None.
