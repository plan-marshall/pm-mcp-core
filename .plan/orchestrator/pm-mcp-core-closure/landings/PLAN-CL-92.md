# PLAN-CL-92 landing — profile verification residue and leftovers

PR #959, merge commit `b7f0507a4` (2026-12-15). Lane plan id: `rb-cl-92-profile-verification-residue-and-leftovers`. Harness `opencode`, model
`deepseek-v4.1-flash/high`. Seven deliverables, all reported met; self-review reached the round limit once and went on to round 4 (clear) on the
operator's word; CodeRabbit's final review covered `8bbbb6fd6` (its two later findings fixed in `40deb087e`, all threads resolved); Sonar 0 open. The
two outline decisions were asked and answered: D2 option A (the stale form is `not_measured`), D6 option A (the settings seam keeps its values-carrying
entry and gains the production `EngineComposition`). The lane reports that the full-reactor local `-Pcoverage` run is red only on this host in the
`pm-provider-git` signing tests (a known base condition; CI is green).

Analysis: one read-only level-3 leaf over the merged code (`git show b7f0507a4:<path>`, no build run, so no mutation or failing-run claim of the landing
was re-checked); the orchestrator re-read the major's code at the merge commit (`ResumabilityStage.java:72, :280-311`) and the spec wording of D2.

## Verdict

D1 (two session and delay tests repaired by mutation; three minors settled), D3 (the `ResumabilityEvaluation` Javadoc), D4 (the generated builder check
detects a dropped boolean setter at every position, in all three module copies), D5 (the hidden-character watch items corrected) and D7 (diagram
routing and ellipsis comments) are met; D6 (the settings change reaches the real composer through `PlanSettingsChange.EngineComposition`, the refusal
before the write, a real-composer test over stored versions 1 and 2) is correct by trace. D2 (the stale refusal is measured or reported
`not_measured`) is partly met. 0 blockers, 1 major (confirmed), 10 minors.

## Major, placed in a staged plan (PLAN-CL-94 D6)

- M1 (D2, the defect the plan was written to remove stays on one path): `ResumabilityStage.continued()` counts a stale job as continued only if it
  succeeded on the first job's session and its output contains the canary (`:302-311`), while `STALE_TASK` (`:72`) asks for no canary. A correct
  harness that continues the session without naming it has `staleMeasured` true and no refusal, and the stage answers `FAILED` `resume_did_not_fail`.
  The specification says the form is `not_measured` whenever the stale job continued the session. The tests script the worker to name the canary and
  `aStaleJobWithoutTheCanaryFails` pins the failing answer; ADR `runtime-worker/038` states the canary clause, so it is a disclosed design choice that
  contradicts the operator-selected option. Confidence about 65 % that this is a major and not a minor. Placed: **CL-94 D6**.

## Minors (kept here, not deliverables)

1. The `resumability` row of the profile schema specification lost "must fail at once, never hang"; a hung stale job still fails in code.
2. ADR 038 says a hung stale job fails with `resume_did_not_fail`; no test aims at a hung stale job.
3. Two normative specifications were rewritten outside the plan's surface (`08-epic-coordination.adoc:336`, `05-finalize-review-metrics-descriptor.adoc:310`)
   to "no exception" for hidden characters; they agree with `HiddenCharacters`, and `09-sanity-check.adoc:38` still carries the emoji exception.
4. The decision that U+200D is refused is pinned by no test.
5. `aZeroDelayStartsTheResumeAtOnce` bounds a wall-clock gap of 100 ms and can flake under load (the landing admits it).
6. `ResumabilityEvaluation` stays in `generated-builder-refusal-exceptions.txt`, so a dropped `staleMeasured` setter is not caught by the generated check.
7. `EngineComposition.factsWith` carries only the axes, the posture and the overrides text; nothing in this repository calls `PlanSettingsChange.change`
   outside tests, yet the Traceability text calls it the production seam.
8. The second pass of the generated check now fails a record with a constructor invariant on booleans instead of exempting it.
9. The class Javadoc of `ResumabilityStage` does not describe the stale `not_measured` behaviour.
10. The mutation run ids of D1 and D6 in the landing are unverified.

## Residue the lane reported

None blocking. Owed: the `PLAN-CL-57` submit-path hidden-character refusal; the `PM-WATCH-PHASE-122` `added-lines` emoji exception is a separate rule.
