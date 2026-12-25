envelope_version=1
sender_type=plan
sender_id=rb-kit-13-kit-task-selection-engine
epic=pm-mcp-core-kit
kind=landing
created=2026-12-25T16:32:59Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-13-kit-task-selection-engine
epic=pm-mcp-core-kit
pr=#1241
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
```

# PLAN-KIT-13 landed: #1241, merge commit 71bbc472e

## Standing rules

Revision s6 (2026-12-22). Binding: R10, R11, R12, R13, and R01, R02, R18, R20 as the runbook cites them.
Executor 0.1.2311; lane 0.1.2317 at the start and 0.1.2319 at the end (last number only, within 10).

## Deliverables

All in `de.planmarshall.core.kit`, one pull request (#1241).

1. Deliverable labels: `DeliverableLabeller`, `DeliverableLabels`, `LabelChoices`, `AddedLabel`; done.
2. Task resolution: `TaskKitResolver`, `BoundSet`, `TaskKit`, `KitSelection`; done.
3. Bound check and dry run: `TaskKitBound`, `KitFinding`, `PlanKit`; done.
4. Explanation: `SourcedLabel`, `LabelSource`, `LabelMatch`; done.
5. Fixture-project check: `KitFixtureProjectsTest` with `recorded-kits.txt`; done. The test over the real shipped
   catalogue is owed outside, as the spec says.

"Failing at 2e4b02acc" is met as the First Instruction allows: with stubs in place of the logic 32 of 38 tests failed.
Developer guide `core-kit.adoc`, ADRs core-kit/009 to 013, three rows in `doc/plans/owed-outside.adoc`.

## Hypotheses

- The functions live in `core.kit` and bytes come in as a value: confirmed.
- The synthetic catalogue can be built with `KitDeclaration` builders: refuted in part. That type holds no activity and
  no server, so the catalogue is built from `KitItem`.
- Expected surface: exceeded, see Decisions (`UpstreamToolName`, `pm-provider-git`).

## Findings

- sonar_open_issues: 0 at b9eca8b6a, quality gate OK, new coverage 98.8 %.
- Own fresh reviewer: 11 findings, all handled (one of them recorded as residue).
- CodeRabbit: 2 inline (fixed, threads resolved) and 3 in the review body (two fixed, one declined: taking the profile
  names from `PlanTaskRecord.Profile` closes a package cycle, because `core.store` already reaches `core.kit`).
  `review-gate` reports 0 body findings; the 3 above are the own count.
- Sourcery (optional) refused the size: 3,014 changed lines, its limit is 2,500.
- The queue dropped the pull request twice: a documentation conflict with #1246, which merged ahead of it, and a
  broken test on every branch, see the next section.

## Decisions taken without asking

- `pm-provider-git` changed outside the surface. The `git-core` SNAPSHOT of 2026-12-25 15:18 UTC
  (cuioss/git-document-repository#234) no longer searches parent directories, so `worktreeList` of a project root below
  a repository's root is `NOT_A_REPOSITORY`. `GitWithheldFilesTest.listsFurtherRoots` failed in the merge queue and on
  the branch of PLAN-CL-88 (#1240). `GitWithheldFiles` now asks at the directory that holds `.git`. #1243 (PLAN-CL-107)
  rewrites the same class without this fix and has to keep it when it merges `main`.
- `UpstreamToolName` moved from `KitLevelOne` of `pm-runtime` to `core.kit`, so that both use one mapping.
- A detected technology with file globs is a label only where a changed file shows it (ADR core-kit/009).
- A tool passes its server's labels and its own; a `verification` task gets no item (ADR core-kit/011).
- Row 5 of the table in `kits/03-labels-and-match.adoc` lacked `junit`, which row 3 says is detected; corrected.
- Commits no reviewer saw: CodeRabbit reviewed a53672df1. After it came a54c8cf97 (its own findings), 20a12efce
  (style), b9eca8b6a (`pm-provider-git`) and the merges of `main`, of which 9461b7c56 resolved conflicts by hand in
  `doc/Traceability.adoc`, `doc/implementation-watch/kits.adoc` and `pm-core/README.adoc`.

## Questions asked

None.

## Residue

- The seed's rule for `requirements` holds on every documentation module, while the specification says setup detects it
  (ADR core-kit/009). The seed is unchanged.
- `EnvelopeAllocator` is untouched: the resolver has no caller in the engine yet.
- `git-core` is consumed as a SNAPSHOT: a merge in that repository can turn every branch here red without a change here.
- Runbook: `main` moved three times after all gates were met (#1224, #1244 runbook only, #1246 documentation only), each
  time for another full round of the builds.
