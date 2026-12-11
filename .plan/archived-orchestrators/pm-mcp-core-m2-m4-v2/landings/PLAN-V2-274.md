# Landing Analysis: PLAN-V2-274 — verification statements, hazards and stages (shipped partly: D1 and D5(a) met, D2 partly, D3 the decoy placement only, D4 not built; one layer-3 major)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
pr: #798 (merge commit `1c84c7715`, 2026-12-08)

> Landing record, written by the `analyze` verb on 2026-12-08 (thirty-fourth pass) from the lane's landing message
> `rb-v2-274-verification-statements-hazards-and-stages-002` (a lead, not a fact; `total_tokens` and `plugin_version`
> unknown), the merged change `1c84c7715` (27 files, +1093 -89) and one read-only three-layer leaf
> (`execution-context-level-3`). The orchestrator re-read `StageRunner.java:65-72` (the probe workspace is a
> try-with-resources of `run()`) and `:168-188` (`PendingJob.close()` calls `job.cancel()` and discards the answer) and
> `StageWorkerJobs.java:209-214` (`heldWaitEnd`). The review numbers of the message (0 unresolved threads, 1 of 1 body
> finding handled, Sonar 0 new issues, gate OK) were not re-read through `review-gate` after the merge. No build, test or
> mutation run was repeated; the lane's failing-run log ids are its own. The harness is `opencode`
> (`deepseek-v4.1-flash/high`), `guard: none`.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the 272 statements and untested wiring | **met** | (a) `git grep "keeps the settled fate"` finds the sentence only in the epic ledger; ADR 032, ADR 033, `runtime-worker.adoc` and the `StageWorkerJobs` Javadoc say `CANCELLED` maps to `ENDED_AT_HELD_WAIT`; (b) `theLaunchStageAloneIsHeld` fails if the `LAUNCH.equals` condition goes (read); the clamp test pins `budget.minus(startup)` only as a clamp; (c) `aThrowingRelayObserverFailsTheStage`: its `FAILED` assertion is vacuous (`StreamFacts.unmeasured()` already fails `launch`), the WARN and `assertNull(relayLeft)` are real; (d) `zeroOrNegativeTimeoutIsNoMeasure` fails when the rule reverts; (e) the fixture is row 2 |
| D2 the adapter hazards | **partly** | (a) the interrupt wait is real in production, its test is scripted `WorkerJobs`, not a real `SubprocessJobRunner` process (the lane says so); (b) `cancel()` returns the unsettled answer and **no production caller reads it** (F1); (c) `heldWaitEnd` credits `SIGTERM`; (d) `PM_RUNTIME-163`, ADR 033; (e) the settings map is bounded to 64 keys; (f), (g) built |
| D3 decoys and the stages `isolation`, `egress`, `paths`, `classes`, `limits` | **partly** | `DecoyPlacement` (258 lines), 228 test lines, ADR 034 and an unchanged `OutboundCallsArchTest`; the five stages and the 261 residue (`ClassesEvaluation:97`, `ResumabilityEvaluation:63`) are **not built** |
| D4 `faults`, `resumability` and the documents | **not built** | the diff holds no stage, no Traceability, no watch change |
| D5 the 272 closeout | **(a) met, (b) not verifiable here** | `HELD_TASK` recorded in ADR 031 and `runtime-worker.adoc`; (b) the lane re-read `plan-marshall-mcp` `origin/main` at `5ec68083b`, the same hash as the 272 analysis a day earlier, and the leaf had no checkout to compare |

The lane's "two of five deliverables done" is **true** and is the right count (D1, D5(a)); its "D2 not met as written" is
**true and understated** (F1).

## Findings

**Layer 3 (major, 85%): F1, L3-1 of the 272 landing is not closed in production.** `WorkerJob.cancel()` returns `false`
on an unsettled worker and every production caller drops the answer: `StageRunner.PendingJob.close()` (`:183-187`) calls
`job.cancel()` and discards it, and `run()` (`:65`) removes the probe workspace in the try-with-resources regardless. After
a `CANCEL_SETTLE` timeout (`GRACE_PERIOD` plus 10 s) the probe workspace can therefore still be deleted under a live
worker, which is the hazard D2(b) was written to close. `aCancelThatTimesOutReportsUnsettled` pins only the return value,
and the Javadoc of `StageJob.cancel()` ("reports whether the layout may be removed") and ADR 034 claim a consumer that does
not exist. `StageRunner` is not in the diff. The effect on a real process is inferred, not run.

**Layer 2 minors:** L2-1 the Javadoc above (the same fact); L2-2 ADR 034 names the layout `.claude/skills/{canary}/SKILL.md`
while the code writes `pm-probe-decoy-{canary}`, and the canary-validation bullet appears twice; L2-3 "the stage plans
close it in try-with-resources" names plans that do not exist, and no test covers a mid-placement rollback or a
`CREATE_NEW` collision after the preflight; L2-4 `anInterruptAfterTheSigtermWaitsForTheEnd` pins the `sigtermSent ||`
shortcut, not the flag clearing; L2-5 `SubprocessProbes.cancel()` clears and restores the interrupt flag, `WorkerJob.cancel()`
does not; L2-6 five unrelated pm-core and pm-workflow test files (import order, a mis-indented `RoleDigestTest` record) were
squashed into the plan commit, though the spec asked for them in their own commit. L1-1 `runtime-worker.adoc:575` says the
fate is never rewritten to a second outcome without naming the mapping itself.

**Layer 3 minors:** F3 (65%) `cancel()` conflates refused with unsettled: a cancel refused because the job already settled
returns `false`, the record is not stored and `facts()` stays unmeasured; F4 (55%) `heldWaitEnd` credits
`"SIGTERM".equals(signal)` without checking the fate, so a budget-timeout termination after `sigtermSent` is credited
(narrow: the hold lead is placed before the budget); F5 (60%) `DecoyPlacement` has no crash recovery: a killed JVM leaves
`pm-probe-decoy-*` files in the real home, the next run uses a new canary so nothing finds them, and `close()` clears its
lists before throwing, so a directory the harness filled can never be retried. `DecoyPlacement` otherwise holds
(`..` and symlinked-ancestor escapes refused, dangling links refused by `NOFOLLOW`, one exclusive `CREATE_NEW` open, reverse
cleanup); the directory-substitution race is real and recorded in ADR 034. `SettingsStage` and `StageFacts` showed no defect.

## Residue the lane names

D3's five stages and D4; D2(a)'s real-process proof; the directory-substitution race (recorded, not fixable in `java.nio`);
the group-`SIGKILL` fact (a `JobRecord` field in `SubprocessJobRunner` and `TerminationProtocol`); the placement's missing
production caller; every live harness run, owed on an operator host.

## Reviewers

CodeRabbit required, three reviews, eleven inline threads resolved, one body finding disposed (the lane's account);
Sourcery refused (monthly quota), not gating.
