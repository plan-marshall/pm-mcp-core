# PLAN-CL-30 landing — the cleanup journal, decisions, recurring waivers and the sweep fixes

PR #939, merge commit `be09b8445` (2026-12-15). Lane plan id: `rb-cl-30-cleanup-journal-and-decisions`. Harness `opencode`, model
`deepseek-v4.1-flash/high`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read the claimed majors at the merge commit
(`StoreResidueSweep.java:498-512,538-541,575-578` and `git grep "evidence changed"` over `pm-runtime/src/test`;
`SweepRunTest.java:50-60,205-238`; `SweepRun.java:169` and the callers of `diskUse`/`measure()`; `DiskUse.java:30-35`;
`MachineStoreSize.java:12-26`; `runtime-metrics.adoc:29`; the "follow-up plan of the closure epic" wording over `pm-runtime`, `pm-core`
and `doc`; `doc/plans/cleanup.adoc:15-24`). Build, coverage, Sonar and the "failing at base" log claims were not re-run.

## Verdict

The journal and its fold, the decisions, the recurring waivers, the scope-aware ended-record sweep with the audit written before the
delete, the one selection for list and apply, the id-less decision row and the audit-index exclusion are implemented and tested.
The sweep's kept-candidate count and the machine-store measurement are weaker than reported, and four statements of the documents
are false. 0 blockers, 5 majors, 21 minors. D1, D3, D4, D7 are met; D2 is met with a documented extension; D5, D6 and D8 are partly met.

## Majors, placed in a staged plan (PLAN-CL-31, now 8 deliverables)

- M1: `SweepRunTest` (`:56`, `:183`) claims "a kept candidate is counted in the report", asserting the report names a job record
  whose private directory exists; that record is skipped at selection (`StoreResidueSweep.java:505-508`) and is never a listed
  candidate. The real kept-candidate paths, `skipped.add(... " (kept: evidence changed)")` at `:538-541` and `:575-578`, have no test
  (no test text names "evidence changed"); removing the re-judge fails nothing. The filesystem and pending-entry steps drop a changed
  candidate silently, as ADR 028 says, where the spec asked for the count. Placed: **PLAN-CL-31 deliverable 8**.
- M2: `MetricsRecorder` reads `source.last()`; the only caller of `measure()` in main code is `SweepRun.apply` (`:169`);
  `PeriodicSweep.runOnce` never measures (`DiskUse` is no sweep step). `DiskUse.java:30-33` ("measured by the periodic pass"), the
  guide `runtime-start.adoc:1073` and the specs `01-startup-recovery-drain.adoc:54`, `13-leases-integrity-testing.adoc:137` say the
  pass measures. Unless the assembly wires a periodic `measure()` (not verifiable here), `runtime.disk.machine_store` stays
  `unavailable` until someone runs `sweep --apply`, which is a regression against measuring on every record. Placed:
  **PLAN-CL-31 deliverable 8** (the choice between measuring in the pass and saying so is the operator's, at the outline).
- M3: the Javadoc of `MachineStoreSize` (`:17-22`), a file this PR edited, and `runtime-metrics.adoc:28-29` (untouched) say the
  measurement belongs to PLAN-CL-29 and "until that lands" the figure is unavailable; `DiskUse` implements the port and PLAN-CL-29
  landed at `b5f5f3181`. Placed: **PLAN-CL-31 deliverable 8**.
- M4: the cache kinds of the filesystem residue are "not built", and every text (`FilesystemResidueSweep.java:54`,
  `SweepStep.java:77`, ADR `runtime-start/027:49`, `runtime-start.adoc:1053`, `cleanup.adoc:24`) says "owed to a follow-up plan of the
  closure epic" with no plan named; `owed-outside.adoc` has no row for it and the landing's Residue section says none is left open.
  The Done-when of D8 asked to name where they are owed. Placed: **PLAN-CL-31 deliverable 8** (build them or name the plan).
- M5: `doc/plans/cleanup.adoc:24` says "its deletion per kind (task 6) and the endpoints, verbs and events (task 8)"; tasks 4, 5 and 9
  were deleted, the list is auto-numbered, and the numbers now read 4 and 6. Placed: **PLAN-CL-31 deliverable 8**.

## Surface

Within the spec's modules. `LockOrderTest` was rewritten to derive keys from `LockLevel.values()`; `doc/plans/owed-outside.adoc:570`
may duplicate the cleanup-endpoints row at `:32` (not checked); the new `project_id` identity of the waiver mirror changed
`12-machine-stores.adoc:354`, and the specs `14-plan-instance-waivers-questions` and the state catalogue were not checked for the
detail set.

## Minors (kept in this record only)

- D2: a second decision on a decided job returns the first as the spec says, but the code also appends missing `kept` events on a
  later act (`CleanupDecisions.java:176-179`, `restoreKept :268-283`); ADR `core-store/115`, the guide and `12-machine-stores.adoc:285`
  report it as an extension beyond the spec's "appending nothing".
- `StoreResidueSweepTest.failingAuditSinkLeavesRecordsPresent` (`:683`): the job-record assertion is vacuous, `sweepQueues` throws
  first; the separate job test covers it.
- ADR 027:46 and `runtime-start.adoc:1037` say the metrics document is read "directly"; it is read through `MetricsStore.snapshot()`
  (`StoreResidueSweep.java:263-266`). The class Javadoc says "one store per transaction"; the code uses one transaction for all
  stores (`:363-385`).
- `RecurringWaiversTest.countSameAfterStoresDeleted` writes an invented store path; it would not fail if the real store were read.
  `RecurringWaivers` counts only `waiver_waived` and ignores `waiver_revoked`; the Javadoc does not say so.
- `PendingEntryRecordsSweep.list` returns an empty list for an unreadable sidecar, `run` would report; `FilesystemResidueSweep.run`
  returns `Failed` without the "removed before the fault" list; `removeRecorded` stamps `clock.instant()` instead of the pass instant;
  `selectDecisionRows` adds "missing decision_id" skip entries even when `jsonl` later fails.
- `DiskUse.measure()` on failure keeps the old `last`: the metric shows a stale figure with an old instant, not `unavailable`
  (documented, arguably against the "unavailable" rule).
- `CleanupJournal.requireReadable` blocks every append, including `restoreKept`, while a refused line exists: one bad line bricks the
  decisions. The codec is stricter than the schema file (`ItemRef.id` 64, `Item.outcome` 200, `device_id` only on the web channel) and
  the parity test pins none of it.
- `writeKept` attributes a newly kept item to the oldest job holding it (`jobHolding` takes `findFirst`) and does not check that the
  job is decided or the item not already checked for deletion. `CleanupDecisions.remind` does not check `remindAt` against now.
- The `CleanupJournal` constructor creates `state/` for read-only fold callers; the Javadoc "the leaf lock is the last lock of any
  transaction" is a caller convention (ADR 115 concedes it); `fixtureCoversEveryLevel` is now close to tautological.
- `SweepRunTest.applyRemovesExactlyListedItems` depends on step order (ENDED before FILESYSTEM keeps the job record until the next
  pass); the ADR does not say so.
- CI: the unrelated `BuildLogBoundsTest` flake passed on rerun. CodeRabbit refused on quota three times; the qualifying review came
  at 01:00 after the 90-minute windows.
