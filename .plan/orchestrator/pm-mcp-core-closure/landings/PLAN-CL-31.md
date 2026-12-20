# Landing Analysis: PLAN-CL-31 — The cleanup's due check, its deletion and the report rewrite

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
pr: #1102 (merged by the merge queue as e3440303e84b8deaadbdb5e961066f16f44a1dc1, 2026-12-19; queue run 50554739328 success)

> Landing record for PLAN-CL-31, a runbook-lane run (sender `rb-cl-31-cleanup-deletion-and-due-check`, message `-001`). The lane's message is a lead: PR state, merge commit and the surface were re-read against git.

## Corroborated against ground truth

- PR #1102 merged; `git diff e3440303e^1 e3440303e` is 77 files. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (both `unknown`). Recorded as an Open Defect of the lane, not fixed here.
- Harness `opencode`, model `deepseek-v4.1-flash/high`. `steps`: `setup:done`, `implement:done`, `build-gate:done`, `self-review:budget-exhausted`, `pr:done`, `reviews:done`, `merge:done`. `cleanup_owed=false`. Review numbers (0 unresolved threads, Sonar 0 open, gate ok) are the lane's own and **not re-verified**.
- `deliverables_done=4` of 8 is the lane's count. It is an evidence artefact (the "fails at `820d9a5c`" clause cannot be met, see L1-1), not a measure of the build.

## Surface delta (declared 50, realized 77)

`expansion_detected`: 39 added, 12 declared paths not in the merge.

- **Missing (12), none matters:** the two log-message listings and the two log holders (no `LogRecord` was added; the engine and the check log nothing, which is L3-6), the two ADR placeholders (realized as core-store 131 and runtime-start 033), `NeedsOperatorSource.java` (already landed by an earlier plan), `JournalReportSink.java` and `StalledScopeDetector.java` (neither held a durability claim), the two generator holders (no new generator), `doc/plans/README.adoc` (the package row stays open, task 8 is owed outside).
- **Added (39):** formatting rewrites of `ModuleDiscovery`, job tests, `ArgumentCheck`, `BuildOutputParser`, and production types the spec did not list: `ArchiveDeletion`, `DeletionResult`, `UsageAggregateRowCodec`, `ReportLinks`, `ReportList`, `AuditEvent.cleanupDeleted`, `LockKey.usageAggregate`, and `Job.terminal` on a Not-surface file (L1-2).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 due check and job formation | shipped, **partial** | `CleanupCheck` implements age, never, kept list, one report, day gate; the remind-reopen rule is defective (L3-1); the report detail is the collection path, not the job (L3-5); the live-work and pending-entry test cannot fail (L2-2) |
| D2 engine, aggregate row, first two kinds | shipped, **partial** | `CleanupEngine`, `UsageAggregateRow`, store and schema parity; archived-plan worker logs and onboarding-entry job logs are not enumerated; unenrolled workspace rows are not aggregated (L3-4) |
| D3 plan deletion | shipped | `PlanDeletion`: aggregate before the first file, tombstone-only directory |
| D4 epic deletion | shipped | `EpicDeletion`, `EpicDeletionTest` |
| D5 report rewrite | shipped | `ReportJournal.removeRead`, `recoverRewrite`, `ReportJournalRewriteTest` (three cut states) |
| D6 owed-report claim restated | shipped, **not met as written** | claims restated, owed-outside row at 1198; the "each fails at the head of main" clause contradicts a restatement (L1-1) |
| D7 `created_at` and unknown id | shipped, partial | `UnknownReportException`, `markRead` throws it; `created_at` documented as the sink-call instant; red evidence is `mutation-after` |
| D8 sweep leftovers | shipped, partial | re-judge counted as kept, measure on every pass; the cache kinds stay `unowned` (L2-5) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf for this landing (`execution-context-level-3` on `orchestrator.analyze`), reading at `e3440303e`: no build, no test run, no write.
- **Verdict:** layer 1 inconsistent; layer 2 partial; layer 3 defects, **no blocker, one major**. The orchestrator **re-read** `CleanupCheck.java:196-235`, `CleanupJournal.java:505-548`, the `git grep` of `CleanupEngine` / `CleanupCheck` in `src/main` (only a Javadoc link in `SweepStep.java:88`) and the ADR directory (two files numbered 131). The other points are the leaf's reading and are recorded as such.

### Layer 1 — Specified

- **L1-1 D6's Done-when contradicts the operator decision.** The operator decided the claims are restated and nothing is built, yet the Done-when requires "each fails at the head of main". A restatement changes no behaviour, so no test can fail at the base. Same family as the `820d9a5c` pin Open Defect.
- **L1-2 The Not-surface premise is false.** `CleanupJournal` was listed as "called through their API" but exposed no per-item outcome, so `Job.terminal` was added to a public record.
- **L1-3 The reopen rule needs an event CL-30's journal does not have.** A postponed job cannot be retired (L3-1). The spec composes two plans into the defect.
- **L1-4 D8 has no body**, only a title; its requirements sit in the plan-wide Done-when mixed with D6 and D7.

### Layer 2 — Implemented

- **L2-1 (major) `CleanupCheck` and `CleanupEngine` have no production caller in `src/main`.** Re-read. `doc/plans/owed-outside.adoc:629` records the routes and verbs of the cleanup but not the duties that make it run (register the check as a sweep step and as a `NeedsOperatorSource`, call `CleanupEngine.run` after a delete decision and at the start). **Placed:** PLAN-CL-24 deliverable 8 appends the row.
- **L2-2** The never-due test for live work and pending entries (`CleanupCheckTest.java:313-335`) passes by construction (no code scans live plans or pending entries); the day gate is tested only within one day.
- **L2-3** Figures are shown at row level, not through the `ModelWindows` consumer.
- **L2-4** The cache kinds are `unowned` in `owed-outside.adoc`, not named to a plan as the spec asked.
- **L2-5 (minor)** The new ADR core-store 131 duplicates an existing number 131 (also 126, 127, 132 already doubled). R11 asks for the next free number.
- **L2-6 (minor)** `ArchiveDeletion` is a hand-written static class, not `@UtilityClass`; `ReportLinks.java:166-167` keeps a compatibility reading for older tombstones (pre-1.0 forbids shims); `doc/Traceability.adoc` has no entry for `ArchiveDeletion`, `DeletionResult`, the new tests and the two schema files; the `runtime.start` `package-info` does not mention the cleanup.

### Layer 3 — Correct

- **L3-1 (major) A reopened postponed job is never retired.** Re-read. A `REMIND` decision gives state `POSTPONED` and nothing ends it (`CleanupJournal.java:513-548`). `reopenedItems` (`CleanupCheck.java:218-231`) returns the POSTPONED job whose `remind_at` has passed, so after the first reopen it is selected on every later check, and `reopened != null ? reopened : dueItems(...)` (`:208`) never evaluates `dueItems` again. If the reopened job was ignored its items are filtered by the kept list and the check returns empty for ever; if it was deleted its items re-open as a new job and a new `system.cleanup_due` report once a day. `CleanupCheckTest.postponedJobReopensAfterRemindAt` (`:447`) stops after the second job. **Reported to the operator at once, not fixed inline. Placed:** PLAN-CL-24 deliverable 8.
- **L3-2 (minor)** A nested second transaction takes a leaf lock while the outer transaction holds the cleanup-journal leaf lock (`CleanupEngine.java:277-278, 402-405`; `LockOrder.java:50`). No reverse nesting exists today, so no deadlock is shown; the invariant is not guarded.
- **L3-3 (minor)** The destructive step runs before the tombstone is written (`PlanDeletion.java:141-153`, `EpicDeletion.java:137-149`); a failed tombstone write leaves an archive with neither tombstone nor status, `delete_failed` is terminal and the check skips it. The lane listed this as residue.
- **L3-4 (minor)** An unenrolled project's store goes whole with no live-work check (`CleanupEngine.java:303-335`), and its workspace task rows are not aggregated (not shown by reading whether they feed the model windows).
- **L3-5 (minor)** The report is written after the journal commit (a failed sink leaves an open job without its report and blocks later formation); the report's detail is the collection path, not the job.
- **L3-6 (minor)** `catch (RuntimeException)` reduces the cause to `unexpected_failure` and nothing is logged.
- No path was found that deletes live or pending work through the plan, epic, report or job-log kinds; tree removal never follows a link; plan and epic archives are deleted only after the aggregate row exists.

### Conformance

Deviates: `@Nullable` private-helper returns (`CleanupCheck.java:218,443`, `CleanupEngine.java:172,337,351,401`, `PlanDeletion.java:171`, `EpicDeletion.java:167`, `UsageAggregateRow.java:171`), no `@UtilityClass` on `ArchiveDeletion`, a compatibility shim in `ReportLinks`, Traceability entries missing, ADR number reuse, the lock-order rule. Conforms: records with `@Builder`, no Mockito, test data from generators, no POM change.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`.

## Routing

- L3-1 and L2-1 become **PLAN-CL-24 deliverable 8** (similar location `runtime/start`; the plan is now at its cap of 8).
- L1-1 joins the standing `820d9a5c` Done-when Open Defect.
- Minors stay here. PLAN-CL-24 shares `CleanupCheck.java` and `NeedsOperatorSource.java` with this landing's footprint.

## Reconciliation actions

Row stamped (`pr 1102`, this landing, `rb-cl-31-cleanup-deletion-and-due-check`), `shipped`, archived; inbox message archived; `epic.md` Open Defect entry written.
