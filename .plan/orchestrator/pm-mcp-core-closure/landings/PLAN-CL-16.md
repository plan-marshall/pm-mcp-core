# PLAN-CL-16 landing — the ends of a plan and a plan's settings

PR #916, merge commit `7cee5befe` (2026-12-14). Lane plan id: `rb-cl-16-plan-ends-and-settings`. Harness `opencode`,
model `deepseek-v4.1-flash/high`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read F1 to F4 at the merge commit
(`PlanSettingsChange.java:263` and its nested `InstanceComposition`, no caller outside the test; `PlanSettingsChangeTest.java:110-115,
198-209,247-262`; `PlanEndActs.java:61-63,196-228,380-382`; `PlanEndActsTest.java:126-143`; `PlanWorkerEnding.java:79,101-103` and
`PlanWorkerEndingTest.java`, three tests, none of `ending`/`cancelling`). The leaf's M5 (axes and posture origins restate the
fixture) was re-read and demoted to a minor: `PlanSettings` states that the axes resolve through `PlanAxisLevels`, which owns the
levels. Its M6 (post-commit steps not crash-safe) was demoted to a minor: the landing reports the resumable cleanup journal as
deferred. Build, coverage and Sonar figures of the landing message were not re-run.

## Verdict

The outcome type, its classification and the codec rules, the end transaction (status write, archive, recovery of a crash between
write and move, claimed-lesson release, `terminal_reason` stays null), the settings read with origins, the validation, the revision
conflict and the merge-section set of the `now` pause are implemented as specified and tested. Four things are claimed that the
code or the tests do not carry. 0 blockers, 4 majors, 12 minors. Deliverable 5 is partly met, as the landing says, and the gap is
wider than it states: no test calls `PlanWorkerEnding.ending` or `.cancelling` at all.

## Majors, placed in staged plans

- F1: a settings change never reaches the composer. `PlanSettingsChange.change` calls a caller-supplied nested
  `InstanceComposition` (`:263`); nothing maps it to `CompositionEvent.OVERRIDE` or calls `PlanInstanceComposer`, so its
  `position_not_contained` check (`:248`) is reached by no act, although the landing counts D4 as met and ADR `workflow-plan/032`,
  the guide and the Traceability text say the change composes the event override. `PlanSettingsChangeTest` answers the seam with
  an EasyMock returning `PositionNotContained` or `Version(2)` for any argument and asserts that value back. The nested seam
  duplicates the engine's `InstanceComposition` port of the same package. Placed: **PLAN-CL-92 deliverable 6** (92 now has 6).
- F2: the pull-request choice is not "recorded". `PlanEndActs` (class Javadoc `:61-63`, `PullRequestDisposition` `:380-382`) says it
  is; `endWith` (`:196-228`) puts it only into the returned `Confirmation`, not into the status, the audit record or the report.
  Placed: **PLAN-CL-17 deliverable 8** (record it, or correct the claim; the member at outline).
- F3: `PlanWorkerEnding.ending` (`:79`) and `.cancelling` (`:101-103`) do select by plan id, but no test calls either; a filter that
  selects every plan passes the suite. The landing reported only "no failing-run artifact". Placed: **PLAN-CL-17 deliverable 8**.
- F4: `PlanEndActsTest` cannot detect a wrong report or a missing worker end. `expectReportOnce` (`:139-143`) matches
  `plan.ended` with `anyObject()` for `from`, arguments and detail; `idlePort` (`:126-137`) answers `anyTimes()` and is never
  verified, so deleting `workers.end` (`PlanEndActs.java:222`) leaves every test green; `protocol.endPlan` is shown only on one
  path. Placed: **PLAN-CL-17 deliverable 8** (CL-17 now has 8, the cap of the standing rule).

## Surface

All 43 changed paths are inside the Expected Surface or its declared modules; the one new engine helper `MergeSection` stays in
`pm-workflow`. The landing's R19 note admits it.

## Minors (kept in this record only)

- F5: `PlanSettings.read` takes the plan-level axes and posture from the caller's `PlanAxisLevels` and ignores `overrides.axes()`
  and `overrides.posture()` of the store; the origin tests (`PlanSettingsTest:111-118,171-176`) hold because the test injects the
  level. The Javadoc says "the plan's own values from overrides.json"; true for roles, `base_branch`, integrations and providers.
  If the store and the levels disagree, no test covers it.
- F6: the post-commit steps of the end (`PlanEndActs.java:214-227`: `endPlan`, `workers.end`, `releaseLessons`, report) are not
  crash-safe: a refused archive throws `IllegalStateException` before them, and a crash after the commit leaves lessons claimed,
  workers running and no report; a retry answers `already_ended`. The landing defers the resumable cleanup journal; the PR body's
  owed-outside list omits it and the guide `workflow-task.adoc` does not say the cleanup is lost. A hand-off to runtime recovery.
- F7: the `EndResult` of `workers.end` (`PlanEndActs.java:222`) is discarded, the defect class D5 fixed in `PlanActivityActs`.
- F8: `doc/Traceability.adoc:1604-1628`: the PM-WF-25 block is spliced into the middle of the existing Documentation list (a
  trailing comma at `:1604`, none at `:1622`); the older ADRs trail the new block. All link targets exist.
- F9: `WorkflowStatus.requirePlanOutcome`, the `PlanOutcome` Javadoc and `core-store.adoc` say the outcome is set exactly once the
  phase is terminal; only the one direction is enforced (`PlanArchiveTest` relies on a terminal phase with a null outcome).
- F10: `MergeSection.java:36` (field Javadoc: the set holds "states that hold the mutex") contradicts its class Javadoc
  (`merge-gate` runs before the lease, so it is not the mutex-holding set).
- F11: merge-section coverage: of the four drain states only `merge-barrier` is tested; `merge-queue-exit`, `merge-refused` and
  `merge-lease-interrupted` and the crossing of the act with the engine have no test.
- F12: `PlanOutcomeTest.cancelledCases`: "a plan waiting for the operator" is the same fixture as a running plan; no test uses a
  waiting activity. `ScopeEnd.Outcome` being a subset of `PlanOutcome` with the same wire names is not pinned by a test, and the
  `ABORTED` and blank-reason path of `endPlan` and an explicit `ABANDONED` on a running plan are untested.
- F13: `PlanSettingsChange`: a model-only role override is not validated against the catalogue (the ADR documents it);
  `BASE_BRANCH_FIXED` is an unspecified extra refusal; the audit device and channel are not asserted (the test uses `cli` with a
  null device); the conflict test asserts revisions, not the current document.
- F14: `PlanEndActs.prepare` throws `IllegalStateException` for a missing status, while `end` answers `UNKNOWN_SCOPE`; `end`
  answers `ALREADY_ENDED` where the spec names `plan_ended`. Two refusal vocabularies.
- F15: `PlanSettings.roleValue`: a role field with no value at any level is omitted, with no `default` entry; the three-level
  fallback is shown only for set values.
- F16: the landing's D5 account is honest but understated (see F3); the lessons release goes through `LessonStore.release`
  because `PLAN-CL-60` has not landed, and the origins are derived here because `PLAN-CL-86` has not landed, as the Done-when
  asks the landing to say. Both are said.
