# Landing Analysis: PLAN-CL-117 — what the engine forgets on the way

epic: pm-mcp-core-closure
workstream: WS-03
pr: #1332 (merged as 1bfb3171d, 2026-12-29)

> Landing record for PLAN-CL-117, a `land-spec` run in one pull request (message `-001` of `rb-cl-117-what-the-engine-forgets-on-the-way`). The message is a lead; what the orchestrator re-read is said below. Read at `1bfb3171d`, the cited lines again at `8d15d4173`.

## Corroborated against ground truth

- #1332: 96 files, +1825/−310, head `5194aefd5`. 13 checks green, 9 skipped; Maven Build, Integration Tests and Scorecard of the merge commit on `main` green. No open review thread; Sonar 0 open issues on the pull request.
- 9 findings in review bodies, as the message says. That all 9 were handled is read in the run's own progress file (6 fixed, 4 declined with a reason, the inline one among them); `review-gate` without that file answers 0 handled, which is no contradiction.
- `total_tokens` is unknown (not a defect). Test totals, coverage and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 5 of 5. All five are met in the code.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 every way out closes the window; a refused return is composed later | met; a state that waits for the operator is left out (minor 1) | `WorkflowEngine.enter`, `resumeEntry`; `RevisionWindowEngineTest.clearedAtTheExitOfThePhase`; `InstanceVersionEngineTest.theRefusedReturnComposesLater` |
| D2 the clause of a guard acts at run time | met; the offering of links is the assembly's (minor 2), two diagrams leave the clause out (minor 3) | `WorkflowEngine.undecidedGuard`; `ConfigReachability.refuseWithoutAWayOn`; `OperatorWaitTest` |
| D3 the commit of an interrupted remediation | met | `RemediationCommit.settleLeftovers`; `RemediationCommitTest.keptLeftoversRecordTheEarlierCommit` |
| D4 a start refused for good is held | met | `RefusedStartHolds`; `EpicRowSourceRead.Refused.holdReason`; `RefusedStartHoldsTest` |
| D5 what callers are told | met but for one sentence (false statement 1) | `CodeAnalysisProviderRegistry`; `ArchiveFetcher.endedBy`; ADR `workflow-land/003` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] findings placed (Follow-Ups, `closing-register.md`)
- [x] `epic.md`, charter, resume anchor and view

## Follow-Ups

- False statement 1, minors 1 and 3 and the unstable test: **PLAN-CL-127 D4** (until the cut of 2026-12-30 PLAN-CL-121 D5).
- Minors 2, 4 and 5: kept here; `closing-register.md`.
- The two new rows of the register (the facts of a guard, the open firings at a fallback state) wait for plan-marshall-mcp.

## Three-Layer Analysis

- **Dispatch:** one read-only sub-agent for the whole landing. The orchestrator re-read the lines of the false statement and of minors 1 to 4 and of the unstable test; the rest is the sub-agent's reading.
- **Verdict:** layer 1: clean; H1 needed the addition the run made. Layer 2: one sentence the plan had to correct is still wrong, no missing code. Layer 3: no blocker, no major.
- **Not read:** plan-marshall-mcp and its shipped units; the length of every assertion message; the counts of tests. No build and no test was run.

## False statements

1. Workflow DSL 03 (`03-reference-excerpt.adoc:310`) says that the engine records every begun, unsettled step `failed` in the transaction that enters `finalize.hand-back`. The engine writes no such record; the Javadoc of `RevisionWindow`, ADR `workflow-engine/042` and the owed row say that the caller does.

## Minors

1. A composition refused at the entry of a state that waits for the operator is not made again (`WorkflowEngine.java:573`: such a state only rests), although ADR 042 and the Javadoc of `InstanceComposition` say it without that limit. No server event was found that enters such a state; the specification names no target state for the event `outline`. This is the unproven point of the run's own residue.
2. "A link whose clause does not match is not offered" stands in `GuardEvaluator` alone: nothing here offers links. The refusal of the act is built.
3. The Mermaid diagram and the text table print the expression of a guard without its clause (`StateTransitions.java:317`), so two links that differ in the clause alone look the same there. Only the AsciiDoc table shows it.
4. `Finding` still admits an analysis finding with the provider `review`; the registry and `FindingSourceKey` refuse the name, so no producer here can build one.
5. `RevisionWindowEngineTest.theHeldPlanGoesOnToTheHandBack` passes without the change too; no required clause rests on it.

## Claims of the message found wrong

- "No shipped unit is refused by the new check": this repository holds no shipped unit, so none was checked. The units of plan-marshall-mcp meet the check when they build against the new `SNAPSHOT`.
- The list of main sources beyond the Expected Surface leaves out `ChainTailCommit`, `ShortLandingStates`, `PlanHistoryLine` and `FindingSource`; each is explained by a deliverable.

## The run's other residue

- **Unstable test:** `JGitOperationsLeftoverTest.unstageReadsTheFileOfAnAssumedEntry` failed once in CI. The likely cause (same length, same timestamp, so git takes the new text for unchanged) fits the code read; not proven.
- **An accepted credential-shaped line** can pass a later secret when a rewritten history puts it first. ADR `workflow-finalize/013` states the limit; whether a caller rewrites the history is decided in plan-marshall-mcp.
- **A wait for another session's pull request** has no rule in the runbook `land-spec`: the listener ended after six hours and was started again. The merge of #1331 waited about ten hours for the operator's word.
