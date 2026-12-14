# PLAN-CL-29 landing — the residue sweeps, the sweep run and the cleanup settings

PR #925, merge commit `b5f5f3181` (2026-12-14). Lane plan id: `rb-cl-29-cleanup-residue-sweeps-and-settings`. Harness `opencode`,
model `deepseek-v4.1-flash/high`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read the claimed majors at the merge commit
(`StoreResidueSweep.java:73-74,278-302,351-453,505-533`; `DiskUse.java:55-90`; `SweepRun.java:140-172`;
`FilesystemResidueSweep.java:49-55,245-248,337-339`; `PendingEntryRecordsSweep.java:80`) and found F1 to F8 below as the leaf
reported them. The leaf's M8 (the daemon-store step has one set of current digests for every project) rests on the assembly's
wiring, which this repository does not hold: kept as a minor. Build, coverage, Sonar and the "fails at `820d9a5c`" claims of the
landing message were not re-run.

## Verdict

The cleanup settings (D4: sources `project`/`machine`/`default`, floors, machine-only keys, `ProjectValueProposal`) and the
unenrolment record (D5: the instant written once, kept by a second unenrol, cleared by a re-enrol, identity round trip) are
implemented as specified and tested. The residue steps and the run surface (D1 to D3) exist and the workspace rows, the daemon
stores, the job directories, the temp files and the rotated audit files are swept with one audit record each, but the ended-record
sweep ignores the scope guards the specification states, list and apply are two selections that already drifted, and three claims
of the code, the guide and the landing do not hold. 0 blockers, 8 majors, 14 minors. The landing says "met" for D1 to D3 without
naming these gaps. The deferral of the machine-scope cleanup journal to PLAN-CL-30 is honest and inside the spec's out-of-scope
list; the "append before delete is the obligation" argument is the one F5 shows the queue and job removals not to meet.

## Majors, placed in a staged plan (all in PLAN-CL-30, which now has 8 deliverables, the cap)

- F1: ended queue and job records ignore their scope. `endedCandidates`/`sweepQueue` (`StoreResidueSweep.java:278-291,351-387`)
  take every task of `QueueStore.ofProject` whose `closedAt` is past the cutoff and never read `task.scope()` (the queue holds PLAN,
  EPIC and WORKSPACE tasks); `sweepJob`/`removeJob` (`:404-453`) take every settled job of `JobRecordStore.ofProject`, scopes PLAN,
  EPIC, WORKSPACE and PROJECT. The class Javadoc (`:73-74`) and `runtime-start.adoc:1037-1038` say a job record of a plan or epic is
  kept: false. No `JobRecord` is created in `StoreResidueSweepTest`; the ended-record tests cover WORKSPACE queue tasks only. The
  machine queue is never swept although the specification lists the machine scope. Placed: **PLAN-CL-30 deliverable 4**.
- F5: `sweepQueue` (`:378-381`) and `removeJob` (`:445-447`) call `deleteRecord` before `auditSink.append`; a failed append leaves a
  removed record with no audit record, the reverse of `FilesystemResidueSweep.removeRecorded` and of the "record-before-delete" the
  landing lists as a guarantee. Placed: **PLAN-CL-30 deliverable 4** (with F1).
- F2: list and apply are two selections (`workspaceCandidates`/`endedCandidates`/`addJobCandidates` against `sweepFindings`/`sweepQueue`/
  `sweepJob`; `FilesystemResidueSweep.*Candidates` `:185-256` against `:258-353`), against ADR `runtime-start/028` and `ResidueLister`
  ("one selection used twice"). Drifted: `sweepJob` skips a record whose job-private directory remains (`:418-422`), `addJobCandidates`
  lists it; `PendingEntryRecordsSweep` implements `SweepStep` only, so `SweepRun.list` skips it (`:144`) and `apply` runs it
  (`:162-163`). `SweepRunTest` lists an empty population only (`:90`): "`--apply` removes exactly the listed items" has no test.
  Placed: **PLAN-CL-30 deliverable 5**.
- F3: `DiskUse.size` (`:79-80`) answers `0` for any path where `Files.isDirectory(root, NOFOLLOW_LINKS)` is false, which also covers an
  unreadable parent and a symlinked machine directory: a measured zero against "unavailable, never 0" (`DiskUseTest:64-71` pins an
  absent store as zero). `measure()` walks the store on every call; the port `MachineStoreSize` is documented as the size the periodic
  sweep measured and `last()` is not on it. `SweepRunTest.unmeasuredSizeIsUnavailable` (`:117-127`) mocks `measure()` to empty and
  asserts empty. Placed: **PLAN-CL-30 deliverable 6**.
- F4: `decisionRow` (`StoreResidueSweep.java:527-533`) builds a `Row` with a null id for a line without `decision_id`;
  `retainReferenced` (`:274-275`) and the decision sweep (`:505-506`) call `row.id().equals(id)` on every row, so the first removable
  decision throws a `NullPointerException` the catch at `:325` does not take: the step fails each pass and nothing is removed.
  Only findings have the missing-id test (`:161-180`). Placed: **PLAN-CL-30 deliverable 7**.
- F7: `audit-index.jsonl` matches the rotated-file predicate (`FilesystemResidueSweep.java:245-248,337-339`, prefix `audit-` and suffix
  `.jsonl`); it is spared only because the checkpoint reader rejects an index line, so every pass reports it as skipped. No test names
  the index: "an index entry of a removed rotated file stays" is unproved. Placed: **PLAN-CL-30 deliverable 7** (with F4).
- F6: the "caches" kind is claimed (`FilesystemResidueSweep.java:49-52`, `SweepStep.FILESYSTEM_RESIDUE`) and not built: only the children
  of `.marshall/local/temp` are swept, and the landing does not list caches as not built, which the specification requires for an
  unbuilt kind. Placed: **PLAN-CL-30 deliverable 8**.
- F8: the landing says "Metrics and questions use their stores"; the sweep reads `workspace/questions.jsonl` with its own reader
  (`:191-202,480-489`) and imports neither `QuestionLog` nor `QuestionEvent`; `MetricsStore` has no removal method, so the metrics file
  is rewritten directly. The refutation for findings, decisions and screen verdicts holds. Placed: **PLAN-CL-30 deliverable 8** (with F6).

## Surface

All 35 changed paths are inside the Expected Surface or its declared modules. The landing discloses shell `cp`/`rm`/`sed -i`, a
`git restore` and one edit of main.

## Minors (kept in this record only)

- F9: `FilesystemResidueSweep.java:402`: the removal record carries `clock.instant()`, not the pass instant `at` (the `AuditEvent` doc
  says "the instant of the sweep's run"); the tests use a fixed clock and cannot tell.
- F10: `SweepRun.java:40,176-179`: counts are parsed from the free-text report with a regex; a Failed step with partial removals counts 0
  (`:164-166`).
- F11: `SweepRun.java:172-174`: `machine=false` drops only `ROTATED_AUDIT_FILES`; machine job records and machine job directories are
  still listed and removed without `--machine` (`StoreResidueSweep:290,343`, `FilesystemResidueSweep:203,284`). `apply` calls `retire(at)`
  once per call, so "once" holds only if the caller loops the projects elsewhere.
- F12: `StoreResidueSweep.java:670-680,563-569`: `completeLines` drops an unterminated trailing line and `replace` rewrites the file
  without it; a torn row is lost silently, with no audit record. `:515`: deleting a facts snapshot has no audit record of its own.
- F13: `StoreResidueSweep.java:69` says "one store per transaction"; the code uses one `ScopeTransaction` for all five stores
  (`:313-324`). `:737-738`: `Row.id` is non-null by type and receives null (the root of F4); the null-placeholder list names only
  `line` and `storePath`.
- F14: retention is fixed at construction (`StoreResidueSweep.java:104,116`, `FilesystemResidueSweep.java:84`) while the spec's keys are
  per project; `CleanupSettings` resolves per project and nothing bridges it to `SweepRetention`.
- F15: M8 of the leaf, kept as a minor: `FilesystemResidueSweep.currentDaemonDigests` is a `Supplier<Set<String>>` with no project
  argument (`:85,119-120`) although the step runs per project (`:148,264`); the default `DaemonProcesses.NONE` answers false (`:99`).
  With more than one enrolled project one set would decide for all. The assembly's wiring decides; not verified here.
- F16: `FilesystemResidueSweep.java:363`: `checkpoint()` reads the whole rotated file into memory to find its last line.
- F17: the reports say `none` and `all kept`; the product specification (`store-schemas/13-leases-integrity-testing.adoc:146`) names
  `root_absent`, `root_unreadable`, `nothing_listed`, `all_kept`. D1's Done-when says `none`, so it is met as written. No step reports
  the origin of the config values it used and a listing reports no keep rule for a kept item.
- F18: `StoreResidueSweepTest:306-316` (`planMetricsKept`) creates a file the sweep never opens and asserts it still exists: weak, not
  vacuous.
- F19: `Enrolments.unenrol` marks the store (`markUnenrolled`) before it removes the enrolment (`removeOwingAudit`): a failed removal
  leaves a store marked unenrolled while the project is still enrolled; it also marks the store of a never-enrolled project.
- F20: the landing's section 9 says the four retention defaults are constants inside `CleanupSettings` (`:86-95`), not read from a
  configuration source.
- F21: the unmet clause "listing names each candidate with its evidence" is tested at step level only; at `SweepRun` level only with
  an empty population (covered by F2).
- F22: sourcery refused the PR (larger than its 150,000-character limit); optional, not gating.
