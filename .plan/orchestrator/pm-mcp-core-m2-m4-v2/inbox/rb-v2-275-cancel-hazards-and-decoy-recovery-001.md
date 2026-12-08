envelope_version=1
sender_type=plan
sender_id=rb-v2-275-cancel-hazards-and-decoy-recovery
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-08T17:54:30Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-275-cancel-hazards-and-decoy-recovery
epic=pm-mcp-core-m2-m4-v2
pr=#806
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2247
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

guard: none on this harness (unenforced)

# PLAN-V2-275 — cancel hazards and decoy recovery

Merge commit `efb925f4247091e46ea3ad39480384316bfead33`; PR #806; branch `feature/v2-275-cancel-hazards-and-decoy-recovery` deleted; worktree removed; `main` switched and pulled to `efb925f`.

## Deliverables

- **D1 — met** (`test-first`): the failing run at base `36a65304`, log `1feae7f2abe448718da5a234929354ec`. Tests: `StageRunnerTest.aCancelledRunWhoseWorkerDoesNotSettleKeepsItsWorkspace`, `StageRunnerTest.anUnobservedEndWithASettledCancelRemovesTheWorkspace`, `StageRunnerTest.aThrowingWaitWithAnUnsettledCancelNamesTheRetainedWorkspace`, `StageRunnerTest.aCleanupFailureDoesNotReplaceACheckedFailure`, `StageWorkerJobsTest.aCancelRefusedAfterTheJobSettledStoresTheRecord`. Commits `b3145405`, `2661287f` and the review rounds.
- **D2 — met** (`mutation-after`): the committed fix at `290fa261` was reverted (held-wait end fate) and the test failed, log `28ec99ddcf4345cfae6e0afb25e3151e`, then restored. Tests: `StageWorkerJobsTest.anInterruptedHeldWaitObservesTheRealChildSettlement`, `theSameHeldWaitWithoutTheInterruptIsTheControl`, `aCancelClearsAndRestoresTheInterruptFlag`, `SubprocessProbesTest.aCancelClearsAndRestoresTheInterruptFlag`, `aBudgetTimeoutIsNotAHeldWaitEnd`, `theAdapterMeasuresTheWorkerAlone`, `aSecondCancelPollsForTheRecord`. Commit `290fa261`.
- **D3 — met** (`mutation-after`): the sweep was disabled at `1c68b8f0` and `DecoyPlacementTest.recoversAKilledPlacementAndLeavesTheControlsUntouched` failed, log `b682b1c3402c45b39f001cdfad92aba6`, then restored. Tests: `recoversAKilledPlacementAndLeavesTheControlsUntouched`, `recoversAcrossASymlinkedHome`, `recoversAnInterruptedCreation`, `aChangedCanaryFileIsNeverRemoved`, `anExplicitSweepRemovesTheManifestFiles`, `refusesALinkedManifest`, `aSecondCloseRetriesADirectoryTheHarnessFilled`, `aRollbackAfterTheFirstOfTwoTargetsLeavesNothing`, `aCreateNewCollisionAfterThePreflightLeavesNothing`. Commit `1c68b8f0` and the review rounds.
- **D4 — met** (`none`, by reading): ADR 034 has neither `.claude/skills/{canary}` nor "close it in try-with-resources"; the layout and single validation bullet are correct; `runtime-worker.adoc` names the `CANCELLED` → `ENDED_AT_HELD_WAIT` mapping; the PR body names the seven gate rewrites. Commit `afb35568`.
- **D5 — met** (`none`, by reading): PM-WATCH-JOB-51 re-read at `plan-marshall/plan-marshall-mcp` `origin/main` `5ec68083b` (fetched first), still no `WorkerProtocol`/`offTrack` implementation; recorded with its hash, no "none". Commit `3408fd7a`.
- **Build**: `verify -Ppre-commit` green via the CI `build/build (25)` and `(27)` jobs at the final head `0c256053` and a local scoped `verify -Ppre-commit -pl pm-runtime -am` at `181fa620` (9888 tests); `verify -Pcoverage -pl pm-runtime -am` green at `0c256053`; `verify -Pintegration-tests -pl pm-runtime -am` green at the head (CI integration-tests success and the local run at `6ac5d012`). A routed full-reactor `verify` hit the daemon's supervisory bound at 558 s after 10 810 tests passed; the scoped gate and CI's full build replaced it.
- **Sonar**: 0 open new-code issues at `0c256053`; quality gate passed (85.4% new-code coverage, 1.1% duplication, 0 hotspots).

## Personas and skills

- D1, D2, D3: `persona-implementer`, with `pm-dev-java:java-core`, `java-null-safety`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`; D3 also `plan-marshall:persona-security-expert`.
- D4, D5: `persona-documenter`, with `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc`, and `plan-marshall:persona-security-expert` (D5).
- Self-review: `persona-code-reviewer` (sub-agent, two rounds). All declared skills/personas were read before their work; `skills added: none`.

## Hypotheses

- OBSERVED/HYPOTHESIS confirmed by reading: `StageRunner.PendingJob.close()` discarded `cancel()`'s answer (`StageRunner.java:183-187`), and `StageWorkerJobs.WorkerJob.cancel()` returned `false` on a refused cancel without storing the record (`StageWorkerJobs.java:384-386`) — both refuted by the fix.
- `heldWaitEnd` credited any `SIGTERM` without the fate (F4) — confirmed and fixed.

## Findings

- Self-review round 1 (sub-agent): 6 major (symlinked home containment, orphan directories, rollback manifest, `StageJob` Javadoc/`endObserved` default, the real-child matched control, ADR 030/033/035 wording) — all fixed in `697f7200`.
- Self-review round 2: no blocker/major; 5 minors (throwing-cancel keep, reason wording, sweep order, rollback suppression, ADR 034 note) — fixed in `80431e58`.
- Sonar: 19 → 3 → 2 → 1 → 0 across `84930dd5`, `51c600b5`, `6ac5d012`, `0c256053`; all new-code smells cleared.
- CodeRabbit (51c600b5): 11 minors — all fixed in `1c913ed7` and the threads resolved.
- CodeRabbit (8028097f): 3 threads + 1 body finding (additional-1) — fixed in `6ac5d012`, disposition `coderabbit additional additional-1 — 181fa620`.
- CodeRabbit (fd839276): 1 thread "Preserve checked failures during cleanup" — fixed in `181fa620` and resolved.
- Sonar S1135 on the gate rewrite (a TODO on `main`'s file) — replaced with the suppression marker in `fd839276` (separate gate-rewrite commit).

## Reviewers

- **coderabbit** (required, `quota_limited`, `review_complete_after_handling`): first trigger at 2026-12-08T12:48Z refused on quota; the 90-minute window was spent and the reviewer re-triggered at ~14:20Z. It produced a qualifying review (43 findings across heads; `final_review_risk_coverage` marker at `51c600b5`, `8028097f`, `fd839276`). Every finding is fixed in a pushed commit and every thread resolved; the `review-gate` at `0c256053` reports `merge_allowed: true`, 0 unresolved threads, 1 body finding handled.
- **sourcery** (optional): refused on quota (reviews resume 2026-12-21); no review, and it is not required.

## Operator questions

None asked. The reviewer quota policy was followed (90-minute wait, re-trigger, review obtained) before any question would have been raised.

## Rule check

- `guard: none on this harness (unenforced)` — the OpenCode harness has no tool-call guard, so no guard log line exists and none is reported as kept.
- One shell file write was issued: `printf '@coderabbitai review' > .plan/local/.../pr-reply-...md` to a prepared CI body slot, before switching to the write tool. It is the only shell file operation; no repository file was touched by it.
- Spec read: `spec_source=ledger_worktree`, no `spec_differ` marker. `executor-skew: match` (executor and lane text `0.1.2247`). Standing rules r8 read; R02, R05–R12, R15–R20 applied; R21/R22 bind the orchestrator, not this lane.
- Commits end with the `Co-Authored-By: plan-marshall <noreply@cuioss.de>` trailer.

## Build server

- Setup preflight: `ready`.
- Every build was `daemon_longpoll`. One routed full-reactor `verify` returned `timeout` at the daemon's learned bound (558 s, 10 810 tests passed); it was not a launch fault and was replaced by the scoped gate, not retried in-process. No `killed` job. No runtime-stamp reason.

## Residue

- The `-Ppre-commit` gate rewrote three files PLAN-V2-273 contributed (`GitConfigurationListing`, `GitMetadataGuard`, `GitConfigurationListingTest`); they are in the separate `gate-rewrites-separate-commit` (`8028097f`, `fd839276`) as the spec requires.
- `JobEnrolmentFixture` was promoted to `public` (with `base`, `locks`, `pipeline()`) so the real-process test in `runtime.verify` can build a real `SubprocessJobRunner`; this widens the published `pm-runtime:tests` artifact for one cross-package test.
- D1 spans several commits (its first commit plus visibility and review-round follow-ups) rather than one; the squash merge collapses them.
