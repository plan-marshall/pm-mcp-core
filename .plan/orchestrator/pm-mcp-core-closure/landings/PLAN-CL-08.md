# PLAN-CL-08 landing — epic settings, admission, next work and the epic told

PR #943, merge commit `f475d8519` (2026-12-15). Lane plan id: `rb-cl-08-epic-next-work-and-toggle`. Harness `opencode`, model
`deepseek-v4.1-flash/high`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read the claimed majors at the merge commit
(`EpicAdmission.java:150-200`, `EpicNextWork.java:33-38,70-82,306-346,394-403`, `PlanSettingsChange.java:285-312`,
`EpicPlanFollow.java:105-150`, `EpicNextWorkTest.java:440-456`, `workflow-epic.adoc:148-154`,
`doc/plans/plan-and-epic-control.adoc:12-16`). Build, coverage, Sonar and the "failing at base" log claims of the landing message were
not re-run.

## Verdict

Settings (D1), the row-source read (D5) and most of next work (D3) are implemented and tested. The landing report itself names D2 and
D4 as not met as written; the analysis finds the gaps wider than reported. 0 blockers, 7 majors, 15 minors. D1 and D5 are met; D2,
D3 and D4 are partly met or not met.

## Majors, placed in a staged plan (PLAN-CL-12, now 4 deliverables)

- M1: `EpicAdmission` builds its `running` set once before the loop (`:160-166`) and never adds an admitted row to it (`:170-180`):
  two launchable rows that share files beyond `overlap_max_files` are both admitted, and `EpicNextWork.run` starts both. The spec
  says no row starts beside a running plan it overlaps, "by the epic or by next plan". `EpicAdmissionTest` has one overlap case
  (a running plan against a candidate); none with two candidates. Placed: **PLAN-CL-12 deliverable 3**.
- M2: `plannedStarts`, `reportedLaunchable`, `reportedOverlap`, `pendingRequests` and `settingsChanged` are in-memory fields
  (`EpicNextWork.java:74-79`); `plannedStarts` is filled at admission (`:324,428,449`) and there is no method to take a row back, so a
  start the caller reports as failed keeps counting toward scope and overlap. After a restart every launchable row is reported again
  and the pending operator requests are lost; the Javadoc and the guide say "once" and "never twice" without saying so. Placed:
  **PLAN-CL-12 deliverable 3**.
- M7: `EpicNextWork.java:35-37` and ADR 005 say the selection skips `held` items; `holds()` and `selectOutcome()` have no notion of a
  held item and no test names one (`held` appears only in the per-row answers, `:461`). Placed: **PLAN-CL-12 deliverable 3**.
- M3: `workflow-epic.adoc:151-152` says `epic.launchable` and `epic.waits_overlap` are handed to `ReportSink` "once per row, outside
  any transaction"; `run()` reports synchronously (`:306,346,403`) before the caller commits, which is what the landing report admits
  ("not a post-commit callback seam"). Placed: **PLAN-CL-12 deliverable 4**.
- M4: `doc/plans/plan-and-epic-control.adoc:15` closes task 4 "with `PLAN-CL-08`" and the Traceability rows of PM-WF-23 follow, while
  the landing report says D4 is not met. Placed: **PLAN-CL-12 deliverable 4**.
- M5: the wiring is weaker than reported and one sentence of the report is wrong. Pause and start call the follow after the act's
  commit; cancel and abandon after commit but before `protocol.endPlan`; the settings act calls it before the caller's commit
  (`PlanSettingsChange.java:303-305`, after `transaction.owe(...)`, with the transaction still open), and its Javadoc says "after the
  write". `EpicPlanFollow.onOutcome` (`:136-139`) replaces the row status of any current status including a terminal row; `onActivity`
  has the live guard (`:117-121`). If `PlanArchive` throws in `PlanEndActs.endWith` the follow is skipped. The settings reason is the
  hard-coded `plan settings changed`. `PlanSettingsChangeTest` has no test of the follow overload. Placed: **PLAN-CL-12 deliverable 4**.
- M6: `EpicNextWorkTest.java:451` asserts `settings.parallelizationScope()` on a record the test built itself (`new EpicSettings(1,
  true, 5)`): the "scope unchanged by next plan" Done-when cannot fail. `EpicPlanFollowTest` has no call of `onActivity`; only
  `cancelled` runs through `onOutcome` with a store; `activityMapping` tests the static `statusFor`. The watch text of DISP-37 says
  "covered by `EpicPlanFollowTest`" for the pausing and paused rows. Placed: **PLAN-CL-12 deliverable 4**.

Design decisions owed at the PLAN-CL-12 outline (the items are placed, the choices are the operator's): which lifetime the once and
never-twice guarantees hold for (process memory with the restart loss stated, or the caller hands the sets in); where the settings
follow runs relative to the commit; whether the reports go out after the commit through a seam or the guide is reworded.

## Outside owed

The pull request in `plan-marshall-documentation` that drops "and the model slots" from PM-WF-15 was not opened (the landing report
says both "not built/opened here" and "reported open"; it was not opened). Placed in PLAN-CL-12 deliverable 4 as a Done-when clause.
The routes and report registrations (`PUT .../auto`, `PUT .../settings`, epic resource and actions, `epic.pmwf` unit text) are owed
to `plan-marshall-mcp`; `PLAN-CL-59` implements `EpicSettingsStore`; `PLAN-CL-77` calls `onRevision`.

## Surface

Undeclared files touched, named by the landing: `PlanFollow.java`, ADR `workflow-epic/006`, `generated-builder-refusal-exceptions.txt`
and the follow overload in `PlanSettingsChange.java`. All inside `pm-workflow` and its docs.

## Minors (kept in this record only)

- `EpicNextWork.run` starts rows for any selected outcome and for an ended but not archived epic; only `archivedAt != null` stops it
  (`:300`). `RunRequest.settings().autoStart()` and `header.autoStart()` are two sources of one fact.
- `reportedOverlap` and `reportedLaunchable` are never cleared: a row that stops and restarts waiting is not reported again. In off
  mode a row that waits on overlap is reported as `epic.waits_overlap` and as `epic.launchable`.
- `EpicSettings.OVERLAP_MAX_FILES_BOUND = 20` duplicates the bound `EffectiveConfigKeys` owns; `EpicSettingsActs` refuses with a code
  while `EpicSettings` throws `IllegalArgumentException`; `machineTerminalReason` is fixed at construction.
- `EpicSettingsSource` Javadoc says the store in pm-core implements the port; none does until PLAN-CL-59.
- The audit events `epic_settings_changed` and `epic_next_plan` are built ad hoc with `AuditEvent.builder()`, though the Javadoc says
  every record comes from its event's factory.
- `inboxKindFor(ABORTED)` appends an `abandoned` record although `aborted` is no operator act; `EpicToldPort` sender scope PLAN against
  the spec's "one server record" is not verifiable here.
- Guide: the "Tests:" line after `PendingEntryStore.replaceSources` is glued to the paragraph; the three new `epic.*` entries of
  `generated-builder-refusal-exceptions.txt` are out of sorted order; Traceability omits `PlanFollow`, `PlanActivityActs`,
  `PlanEndActs` and `PlanSettingsChange` from the PM-WF-23 links.
- `EpicPlanFollowTest.completenessFromEnum` rests on the compiler's exhaustive switch; `duplicatePositions` in the admission test is
  only echoed from the request; `EpicRowSourceRead.read` takes nine parameters under a `@SuppressWarnings("java:S107")`.
- The "two acts in a row" test of D1 is sequential only.
- The lane read the ledger-worktree copy of the spec (`spec_differ=true`) and no third-party text reached a ledger write.
