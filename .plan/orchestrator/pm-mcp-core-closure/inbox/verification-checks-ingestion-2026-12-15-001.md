envelope_version=1
sender_type=orchestrator
sender_id=verification-checks-ingestion-2026-12-15
epic=pm-mcp-core-closure
kind=finding
created=2026-12-15T20:23:58Z

# Reviewed criteria, `not_mutated`, skip markers and foreign pull requests that change a protected path (code follow-ups)

From the ingestion of Noah Mitchem's essay _By the end of 2027, the best software teams will stop reading their code_
(analysis `doc/articles/software-engineering-in-2027.adoc` of plan-marshall-documentation), on the operator's
decisions. The specifications landed in pm-mcp-core #980 (`212bd69b5`) and plan-marshall-documentation #260
(`d15c8b6`). No code was touched. All four target plans below are `staged`; Built today is read at `212bd69b5`.

## 1. A re-planning never rewrites the criteria the operator reviewed

Package `re-planning` (Milestone 9), task 4. Where the operator approved the outline at `outline.review`, the criteria
of the intent revision current at that approval are the reviewed criteria. A `revised_intent` that changes a reviewed
criterion's statement, `kind` or verification method, removes it, or makes it `deferred` is taken only by
`reintegrate_in_plan` with `reentry: outline`; otherwise the submit is rejected `invalid_link_args` with the check
`reviewed_criterion_changed`, nothing is applied, and the task continues. A chat revision the operator accepted is not
held, and neither is a plan whose outline nobody reviewed.

- Specification: `doc/specification/phase-workflows/08-dynamic-re-planning.adoc#replan-reviewed-criteria`; `PM-WF-17`.
- Watch: `PM-WATCH-PHASE-134`.
- Built today: no re-planning apply path or guard exists in `pm-workflow/src/main` (only invariant and report code
  names re-planning, e.g. `pm-workflow/src/main/java/de/planmarshall/workflow/verify/RemediationInvariants.java`).

## 2. The code no mutant judged (`not_mutated`)

Package `phase-sub-workflows` task 7, the opt-in mutation step (Milestone 10). Beside the surviving mutants, the
step's result lists each changed method (its range from `pm_lsp` document symbols) with no mutant (`no_mutant`) or no
viable one (`no_viable_mutant`), each timed-out mutant (`timed_out`, never counted as killed), and each changed class or
method the project's own mutation configuration excluded (`excluded`, naming the setting), as non-blocking findings of
class `not_mutated`, in `## Surviving Mutants`; `not_mutated: not_derived` with its reason where members cannot be
derived, never an empty list.

- Specification: `doc/specification/phase-workflows/03-q-gate-and-execute.adoc#mutation-step`;
  `05-finalize-review-metrics-descriptor.adoc#pr-body-sections`; `PM-EXEC-6`.
- Watch: `PM-WATCH-PHASE-135`.
- Built today: no mutation step. `PipelineRule.SOURCE_MUTATION_BEFORE_MERGE_GATE`
  (`pm-workflow/src/main/java/de/planmarshall/workflow/finalize/PipelineRule.java:41`) is the ordering rule of steps
  that mutate the source, unrelated.

## 3. Skip and focus markers in the sanity check

Package `finalize-pipeline-and-merge` task 5 (Milestone 10). The `markers` step's literal list gains `@Disabled`,
`@Ignore`, `pytest.mark.skip`, `pytest.mark.xfail`, `pytest.skip(`, `unittest.skip`, `it.skip`, `test.skip`,
`describe.skip`, `xit(`, `xdescribe(`, `it.only`, `test.only`, `describe.only`, `fit(`, `fdescribe(`; the four call
markers `xit(`, `xdescribe(`, `fit(`, `fdescribe(` match only where a word starts.

- Specification: `doc/specification/phase-workflows/09-sanity-check.adoc#sanity-step-markers`; the package's Tests line
  names the fixtures and the negative controls `exit(` and `benefit(`.
- Built today: no sanity-check step in `pm-workflow/src/main` (no marker list found).

## 4. A foreign pull request that changes a protected path is held

Package `start-source-intake` (the new task after the instruction-file task). A pull request the operator did not
author whose changed files include a path of the protected families (forge CI, harness project configuration, editor
and shell auto-run files, tracked hook definitions; `.marshall/**` stays with the open question
`foreign-pr-team-configuration`), matched as the footprint check matches them, is flagged `suspicious` at its screening
with those paths and their diff, whatever the screener's verdict; no worker runs on its head and no `adopt` plan starts
before the operator's `accept` with a reason; an accept covers exactly the shown diff.

- Specification: `doc/specification/model-work/07-untrusted-text-screening.adoc#pr-protected-paths`; `PM-SEC-1`.
- Watch: `PM-WATCH-DISP-89`.
- Built today: `SourceManifest` has the verdict `SUSPICIOUS`
  (`pm-core/src/main/java/de/planmarshall/core/store/SourceManifest.java:272`); no pull-request instruction-file check
  exists yet. `ProtectedPaths` (`pm-core/src/main/java/de/planmarshall/core/store/ProtectedPaths.java:35`) matches
  only the hook family; its Javadoc leaves the other families to the plan of `PM-WATCH-PHASE-130`/`-131`.

## Recommended actions

1. Fold item 1 into `PLAN-CL-43` (re-planning) and carry `PM-WATCH-PHASE-134` in its Done-when.
2. Fold item 2 into `PLAN-CL-52` deliverable 3 (the opt-in mutation step) and carry `PM-WATCH-PHASE-135`.
3. Fold item 3 into `PLAN-CL-57` (the sanity-check phase, the `markers` step).
4. Fold item 4 into `PLAN-CL-60` beside its instruction-file deliverable (`PM-WATCH-DISP-75`), carrying
   `PM-WATCH-DISP-89`. It must reuse the matcher of `ProtectedPaths` instead of a list of its own, so it depends on
   `PLAN-CL-53`, which adds the other families to that matcher (or takes a port until CL-53 lands, under the epic's
   edge policy).
5. Nothing is owed to another repository.
