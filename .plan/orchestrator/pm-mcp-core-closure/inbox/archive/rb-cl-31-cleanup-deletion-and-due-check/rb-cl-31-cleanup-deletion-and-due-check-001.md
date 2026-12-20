envelope_version=1
sender_type=plan
sender_id=rb-cl-31-cleanup-deletion-and-due-check
epic=pm-mcp-core-closure
kind=landing
created=2026-12-19T23:50:18Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-31-cleanup-deletion-and-due-check
epic=pm-mcp-core-closure
pr=#1102
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

# Landing report — PLAN-CL-31 cleanup due check and deletion

Merge commit: `e3440303e84b8deaadbdb5e961066f16f44a1dc1` (PR #1102, enqueued and merged through the merge queue; queue run `50554739328` completed with success).

## 1. Deliverables

- **D1 — The due check and job formation: met by form.** Order `test-first` (test-compile at base `820d9a5c`; `CleanupCheckTest`, failing run `pm-runtime/maven-2026-12-19-135721.log`, absent `CleanupCheck`/`CleanupEvent`/`CleanupJournal`). Green on final head `e68e12659` in `maven-2026-12-19-231137.log`, `231952.log`, `232455.log`, `pm-core/maven-2026-12-19-232934.log` (IT 21), `pm-runtime/maven-2026-12-19-233107.log` (IT 44). Implemented commits `9636e8e8d`, `af1dab664`, `a8ce7171b`, `f6141a34e`, `ffbe16e5e`. Tests: `CleanupCheckTest` (including live/pending never-due fixtures, multi-item/young/machine-job duration override), `PeriodicSweepTest.machineCleanupCheckRunsWithoutEnrolledProjects`, `SweepRunTest`.
- **D2 — Deletion engine, usage aggregate rows and first two kinds: met by form.** Order `test-first` (base `820d9a5c`; `CleanupEngineTest`, `UsageAggregateRowStoreTest`, `UsageAggregateRowSchemaParityTest`; failing logs `135759.log`, `135817.log`, `135904.log`, `135933.log`). Green at `e68e12659` `231137.log`/`231952.log`/`232455.log`. Commits `a4787f980`, `af1dab664`, `a8ce7171b`, `29f6598e9`, `39804cb0b`, `f6141a34e`, `8114860a8`, `af7878205`. Tests cover item removal + journal + `cleanup_deleted`, `delete_failed` and continuation, resume after a stop removing remaining items only, preserved usage rows (including unenrolled project plan/epic rows), `UsageRows`, round-trip and refusal.
- **D3 — Plan deletion: met by form.** Order `test-first` (base `820d9a5c`; `PlanDeletionTest`, `ArchiveTombstoneSchemaParityTest`; failing logs `135904.log`, `135845.log`). Green at `e68e12659` `231137.log`/`231952.log`. Commits `8cf86c0f1`, `af1dab664`, `a39f046ee`, `af7878205`. Tests cover tombstone-only directory, validated tombstone marker and resolver `Deleted`, aggregate-before-first-file and resumable cut, owed-plan exclusion.
- **D4 — Epic deletion: not fully met as written.** Order `test-first` by form for the tombstone/aggregate/cut clauses (base `820d9a5c` `EpicDeletionTest` compile fail `pm-runtime/maven-2026-12-19-135933.log`; green at `e68e12659` `231137.log`/`231952.log`; commits `f9693f9e9`, `af1dab664`, `a39f046ee`, `af7878205`). The report-resolution clause at `820d9a5c` lacks a base-failing run for the updated `ReportServiceTest.deletedEpicSubject`; it is reported as not met as written. PR body Test evidence records this.
- **D5 — Read reports through a journaled rewrite: met by form.** Order `test-first` (base `820d9a5c`; `ReportJournalRewriteTest` compile fail `pm-core/maven-2026-12-19-135953.log`). Green at `e68e12659` `231137.log`/`231952.log`. Commits `4aaa91f35`, `af1dab664`, `39804cb0b`, `212cba7f9`, `a39f046ee`, `af7878205`. Tests cover read removal, unread kept, `last_report_id`, every rewrite cut/recovery state, torn-tail repair, concurrent append lock wait, and retained-intent discharge.
- **D6 — Owed report claim restated: not met as written.** Order `none` for behaviour tests (restatement branch; tests pass at base `30c54bea8`). `ReportJournalTest.stopBetweenCommittedTransitionAndSinkCallLeavesNoOwedReport` and `retryAfterFailedAppendGivesTwoReports` assert pre-existing behaviour; no base-failing run exists. Docs and owed-outside row updated in `c89ce10bc`, `b4575d967`, `e85a196e0`, `a39f046ee`. PR body Test evidence records this.
- **D7 — `created_at`, hold arguments and unknown-id refusal: not met as written.** Order `mutation-after` for `HoldReleasedReportTest.releasedPlanHoldWritesOneReport` (failing run `pm-runtime/maven-2026-12-19-140647.log`, base `30c54bea8` pass `140246.log`) and `test-first` by form for `ReportJournalTest` unknown-id/bad-argument tests (base compile fail `pm-core/maven-2026-12-19-140206.log`, absent `UnknownReportException`); commits `43ac7bfc4`, `b4575d967`, `39804cb0b`. The `created_at`/argument fail-at-base clause is not met as written; PR body Test evidence records this.
- **D8 — Sweep kept candidates, machine-store figure and owed kinds: not met as written.** Order `mutation-after` for changed-evidence (`StoreResidueSweepTest.changedEvidenceKeptAndCounted`, failing log `pm-runtime/maven-2026-12-19-134821.log`) and `mutation-after` plus base-compile `test-first` at `be09b8445` (`140608.log`) for `PeriodicSweepTest.shouldMeasureTheMachineStoreOncePerPass` (mutation `134842.log`); green at `e68e12659` `231137.log`/`231952.log`/`232455.log`. Commits `dbf67b08b`, `af1dab664`, `ffbe16e5e`. The cache-kind clause is not met as written: no staged plan owns them; `doc/plans/owed-outside.adoc` records them unowned.

Per-head test runs: every pushed head had its module tests/verification recorded in the progress file and build-result logs; final head `e68e12659` had pre-commit green 14271 (`231137.log`), verify green 14271 (`231952.log`), coverage green 14271 (`232455.log`), pm-core IT green 21 (`232934.log`), pm-runtime IT green 44 (`233107.log`). Other heads recorded include `a8ce7171b`, `e85a196e0`, `212cba7f9`, `39804cb0b`, `3f2a3d501`, `d549f6356`, `f6141a34e`, `7d52be026`, `f62295e4f`, `a39f046ee`, `ffbe16e5e`, `8114860a8`, `af7878205`; the PR body's Test evidence section is the durable per-deliverable record.

## 2. Personas and skills

- Production implementer: `persona-implementer`; tests: `persona-module-tester` / `persona-integration-tester`; documentation: `persona-documenter`; self-review and PR-comment triage: `persona-code-reviewer`; security surfaces: `persona-security-expert`.
- Deliverable skills as declared: D1/D2/D3/D4 `pm-dev-java:java-core`, `java-null-safety`, `java-lombok` (D2/D3/D4 per spec), `junit-core`, `cui-testing`; D2 `cui-logging`; D5 `cui-testing`, `pm-documents:ref-asciidoc`; D6 `java-core`, `junit-core`, `cui-testing`, `javadoc`, `ref-asciidoc`; D7 `java-core`, `junit-core`, `cui-testing`, `javadoc`; D8 `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`, `ref-asciidoc`. Skills added: none.
- Read at start per progress: `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-logging`, `cui-testing`; standing rules s5 rev 2026-12-17 and rules R02,R03,R04,R06,R07,R08,R10,R11,R12,R13,R14,R16,R18,R19,R20.

## 3. Hypotheses

- Claim Labels corroborated as recorded in the spec: archive layout `PlanArchive.java`, journaled rewrite absence in `JsonlStoreFile.java:38`, `12-machine-stores.adoc:292` usage aggregate amended with `epic_id`, empty schema at base, archive enumerability through PLAN-CL-15, usage aggregate through `UsageAggregate` not `PlanTokens`; no refutation remained.
- D8 machine-store measurement operator decision applied: `PeriodicSweep` calls `MachineStoreSize.measure()` on every pass, wired through `DiskUse`; docs corrected.

## 4. Findings

- **Self-review rounds 1–3:** round 3 at `d549f6356` and later review at `af7878205`; result `budget-exhausted` (open findings reported as open, not `clear`). Fixed across `af1dab664`, `dfb211b88`, `a8ce7171b`, `e85a196e0`, `f6141a34e`, `a39f046ee`, `ffbe16e5e`, `8114860a8`, `af7878205`: docs/ADR alignment, epic cut/resume tests, machine job logs and project override test, invalid known config value refusal, deleted-intent discharge, tombstone vocabulary validation, aggregate batch recovery, report audit before rewrite, machine-wide cleanup scheduling, heartbeat before measure, test OS guards.
- **Still open / accepted residuals (reported, not claimed closed):** fail-at-base claims for D4 report resolution, D6 and D7 `created_at`/arguments; D8 cache kinds unowned with no owning plan; onboarding-entry job logs not enumerated; `CleanupJournal.Job.terminal` extension outside the spec's Not-surface list; report sink failure before intent leaves an open job without its `cleanup_due` report; partial archive removal failure after destructive deletion is terminal without tombstone recovery; audit-first ordering can leave a succeeded audit record when subsequent filesystem removal fails. Undeclared helper files recorded in the round-3 self-review report.
- **CI/Sonar:** Sonar open issues cleared 30 -> 10 -> 0 -> 1 -> 5 -> 0; final read at `e68e12659` confirmed 0 open, gate OK (coverage 88.0, duplication 2.3). CI transient Maven Build `quarkus-alignment` failure on `af7878205` was rerun (`ci checks rerun 50549197503`) and passed; final CI on `e68e12659` green (build 25/27, quarkus-alignment, SonarCloud, integration tests, dependency-review).
- **CodeRabbit:** 20 inline findings plus review-body/architecture findings. Fixed in `a39f046ee`, `ffbe16e5e`, `8114860a8`, `af7878205`: ReportSink wording, ArchiveTombstone validation, ReportJournal repairTail/deleted-intent recovery, aggregate appendMissing, schema blank labels, report audit before rewrite, postponed reopen same items, invalid known cleanup values, payload I/O containment, heartbeat refresh, machine-wide check, POSIX test annotations, lock cleanup. Reasoned residuals: pre-intent report delivery, onboarding-entry logs, audit-first false-success residual, partial archive removal residual. All 20 threads replied and resolved; `review-gate` final read on the merge head: unresolved 0, body findings total 0, handled 0, `merge_allowed: true`.

## 5. Reviewers

- **coderabbit (required, quota_limited=true, review_complete_after_handling=true):** triggered `@coderabbitai review` at 15:57:02Z, 18:10:55Z, 19:44:28Z, 20:06:20Z and 21:36:49Z; refused on quota at 15:56:51Z, 18:11:04Z and 20:06:28Z; 90-minute waits observed (including repeated `ci pr wait-for-comments`). Reviewed head `f62295e4f` (COMMENTED 2026-12-19T21:48:14Z; summary marker `coveredCommitId=f62295e4f`, `kind=reviewed`), current head `e68e12659`; qualifying review on record, so the `review_complete_after_handling` done exemption applies; every finding handled as above. Trigger/wait history recorded in progress.
- **sourcery (optional, quota_limited=true):** triggered `@sourcery-ai review` 15:57:14Z; refused 15:57:18Z because the PR exceeds 150,000 diff characters; no review, optional and non-gating.

## 6. Operator questions

- Question-tool call (self-review round limit): "PLAN-CL-31 reached the 3-round self-review limit at head d549f6356 with open findings ... How should I proceed?" Options: "Proceed with open items reported (Recommended)", "Fix open findings now", "Stop without merging". Operator selected **"Fix open findings now"**. Free-text operator messages: none.

## 7. Rule check

- guard: none on this harness (unenforced). No guard log exists on this harness; the rule-check below is the run's own accounting, not a guard-log count.
- spec_source: `ledger_worktree`; `spec_differ`: not present. Runtime stamp resolved at landing time: harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, plugin_version `unknown`, executor_version `0.1.2304`; `executor-skew: match` (executor and lane 0.1.2304; `spec_source` ledger worktree). `guard: none`.
- Rule deviations: base-tree test copies/restores/removals and backups earlier used shell `cp`/`rm` (no file-tool copy/delete primitive); two maven commands once ran concurrently (rerun serially green); post-merge pre-commit rewrites of files outside this plan were committed in own commits `dfb211b88`, `3f2a3d501`, `e68e12659`; no staging of everything; no stash/restore/rebase/force-push.
- Restarts/killed agents: none in this session; the self-review subagent was reused for round 3. No rule bend was accepted without an operator selection.

## 8. Build server

- Preflight: **down** (`build_server_reason: unreachable`). Per-mechanism counts: `daemon_longpoll: 0`; `in_process_fallback: every maven invocation of this run`. Every build fell back for `reason=unreachable` as shown by its `[BUILD-SERVER] resolved build` line (`mechanism=in_process_fallback`); no daemon job was killed. Earlier local gate timeout on a 330s cap (`pm-core,pm-runtime/maven-2026-12-19-141834.log`) was rerun with 540s cap; all final head builds green.

## 9. Residue

- Worktree removed cleanly (`git -C ... status --porcelain` empty); local and remote branch pruned; main checkout switched and pulled to merge commit `e3440303e84b8deaadbdb5e961066f16f44a1dc1`; no base worktree remains (`cleanup_owed=false`). Mailbox read before enqueue: `no_mailbox`, count 0.
- Open items remain as stated in §4 (fail-at-base evidence gaps D4/D6/D7, D8 cache kinds unowned, onboarding-entry logs, `CleanupJournal.Job.terminal` surface extension, report-delivery pre-intent gap, partial archive removal residual, audit-first false-success residual, self-review reported undeclared files).
