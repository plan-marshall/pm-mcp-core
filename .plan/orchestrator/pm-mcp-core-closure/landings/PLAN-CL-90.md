# PLAN-CL-90 landing — plan-archive recovery and plan location fail closed

PR #903, merge commit `ba4b1ba94e92b71c8490be749af0e9dbf898a37c` (2026-12-13). Review gate: 0 unresolved threads,
0 body findings, `merge_allowed: true`. Lane `plan-marshall_plan_id`: `rb-cl-90-plan-archive-recovery-and-location-fail-closed`.

Analysis: one read-only level-3 leaf over the merged code, three layers; the orchestrator re-read F1, F2 and F5 at the
merge commit. The build, coverage and Sonar claims of the landing message were not re-run here (read from the plan's
own evidence).

## Verdict

Sound. 0 blockers, 0 majors, 8 minors (7 minor, 1 cosmetic). Nothing placed as a deliverable.

## Surface

Declared 8, touched 11. Declared and touched 7. Declared and untouched 1 (`ProjectRecovery.java`, correct: option A
adds no `Outcome` arm). Undeclared touches 4, all justified: `MailboxDelivery.java` and its test (a real caller of
`PlanLocation`, found by the spec's verify-first clause), `PlanArchiveRecoveryStep.java` Javadoc and
`pm-runtime/doc/developer/runtime-start.adoc` (the two-faults wording became three). The not-surface files were not
touched.

## Layers

- Specified: D1 (a retained journal of an ended plan is a fault, every pass; operator chose option A) and D2
  (`PlanLocation` answers `Unreadable` whenever it could not tell; no `Files.exists`/`notExists` left) are met by the
  diff.
- Implemented: `PlanArchive.archive` checks ended before journal, so only an ENDED plan with a retained journal faults;
  the parent chain is probed three-valued (ENOTDIR, EACCES, dangling link give UNDETERMINED); a genuinely missing path
  under an existing directory stays `Absent` (matched control). The `MailboxDelivery` gate is
  `Unreadable && !Files.isDirectory(live)`.
- Correct: no test that cannot fail was found; no major false claim.

## Minors (kept in this record only)

- F1: `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc:43` (item "Plan archive") still says only that
  a plan whose journal is present "is not moved ... must stay for the next recovery"; it does not say the retained
  journal is now a fault naming its id. Not false, incomplete. ADR core-store/109 cites this very spec.
- F2: the `PM-WF-13` row of `doc/Traceability.adoc` lists ADR core-store/098 but not 109; only the `PM-ARCH-10` row got it.
- F3: `MailboxDelivery.java:139-145` `catch (UncheckedIOException _)` is dead now that `locate` answers every failure as a value.
- F4: the `MailboxDelivery` class Javadoc refusal list omits the new refusal of an undeterminable or dangling live path.
- F5 (pre-existing, outside the two readers the spec named): `PlanArchiveRecovery.livePlanIds` (`:125-137`) returns
  `List.of()` when `Files.isDirectory(plans)` is false and filters unreadable entries with `Files::isDirectory`, so a
  `plans/` that cannot be searched yields `Done(List.of())`. The same "answers fine where it could not tell" family as
  D1/D2, in the class D1 touched.
- F6: no `pm-runtime` `PlanArchiveRecoveryStepTest` for the new third fault; `runtime-start.adoc:189` cites only the
  double-presence test. Covered at the pm-core level.
- F7: `PlanLocationTest` has no permission-stripped-parent (EACCES) fixture; the `statusAnswer` re-probe, the
  archived-status UNDETERMINED and the tombstone UNDETERMINED branches are untested.
- F8 (cosmetic): `core-store.adoc` ~1481 says "no exception escapes `locate`", then that an invalid id is refused; reword
  to "no I/O exception escapes".

Plan-side residue (landing message section 9): the "entry itself is a dangling link" input is untested on its own; a
permission-stripped direct parent still reads as determined absence on a filesystem that maps `EACCES` to `ENOENT`.

## Placement

None: minors stay here. F1, F2 and F5 share one theme (the store family's recovery and location). If a store-family plan
is staged later, they belong in it (F5 first); until then they are carried by the open-item entry in `epic.md`.

## Operator effects

- The decision (A, a retained journal is a fault) is recorded in ADR core-store/109. Once the assembly passes
  `PlanArchiveRecoveryStep`, a project with a retained journal reads "not recovered" and the sweep skips it (the plan's
  own landing finding L3-7); this is the accepted consequence of option A.
