envelope_version=1
sender_type=plan
sender_id=rb-cl-49-change-map
epic=pm-mcp-core-closure
kind=landing
created=2026-12-23T15:15:52Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-49-change-map
epic=pm-mcp-core-closure
pr=#1197
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=7
review_body_findings_handled=7
sonar_open_new_issues=0
```

# Landing: PLAN-CL-49, the change map

Pull request #1197, merged through the merge queue as `f730282ae`. Final head of the branch `d152897b0`.

## Standing rules

Revision s6 (2026-12-22). Rules the spec lists: R02, R05, R06, R07, R08, R10, R11, R12, R13, R15, R19, R20.

## Deliverables

All four are in #1197.

- D1, two trees and the module crawl over git objects: `ModuleCrawl`, `ModuleEdge`, `ModuleEdgeSource` in
  `core.discovery`, `WorktreeGitRead.treeAt` with `RevisionTree` in `core.spi`. Met by test (`ModuleCrawlTest`).
  Failing run first: job `bd7d3cb623ac4caabde603e921750611`.
- D2, the delta and the reach: `ChangeMapDelta`, `ChangeMap.reach`. Met by test. Failing run first: job
  `e4a82d91d9d1462e83264b4917f7ae93`.
- D3, the rendering and the hard-to-undo list: `ChangeMapRenderer` with a golden file, `HardToUndo`. Met by test.
  Failing runs first: job `e4a82d91d9d1462e83264b4917f7ae93` and, for `HardToUndo`, job
  `3d306c8ecfba4d10a96b63c0ff3cd6d6`.
- D4, the result `change_map` in the finalize facts as a callable step, and the documents: `ChangeMap.compute` and
  `asFacts`; developer guides, ADR core-discovery/012 and workflow-finalize/021 to 024, Traceability, watch item,
  `doc/plans/change-map.adoc` without its tasks 1 to 3 and 6. Met by test for the step; three clauses are met by form
  only (named in the pull-request body): the trigger at Phase 6 entry and after settle-commit, the map in the review
  context, and the pull-request body section. No caller in this repository calls the step.

Owed, not built here: the adapter of `treeAt` over real git objects, the feed of the edge port, the scratch
directory's lifecycle, the finalize triggers and the publication of the facts (all plan-marshall-mcp), and the layout
adapter of the web app. They are listed in `doc/plans/owed-outside.adoc`. Every test uses EasyMock doubles of the
ports and fixture trees on disk; no real git read and no real store was exercised.

## Hypotheses

- "The sanity check's `dependencies` step exists": confirmed, `pm-workflow/.../sanity/DependenciesStep.java:39`.
- "The decision-record store offers a read by reversibility": refuted, as the spec's re-grounding says.
  `DecisionLog.java:194` has one `read()`; `HardToUndo` joins the question records (reversibility) with the decision
  log.
- Premise corrected: the spec expects the npm and pyproject edge resolvers "once landed". `NpmEdgeResolver` and
  `PyprojectEdgeResolver` already exist in `core.domain`. The edge port is declared as specified; its feed is owed.

## Findings

- `sonar_open_issues`: 0 at the final head `d152897b0`, quality gate green, coverage on new code 98.0 %. The first
  analysis listed 4 findings and the analysis after the review fixes 3; each time one was of the type bug
  (`java:S2637`) and failed the reliability rating. All fixed, none dismissed.
- Executor 0.1.2311, lane 0.1.2313: a skew in the last number only, continued as the owner's decision allows.
- CodeRabbit reviewed `72c2c3dd7` once: 5 inline threads (1 major) and 7 findings in the review body (2 architecture,
  5 minor). `review-gate` reports `review_body_findings_total: 0`; the 7 is my own count. All 5 threads are answered
  and resolved. Of the 7 body findings 6 are fixed and 1 is fixed in part (see Residue).
- Sourcery, the optional reviewer, declined the pull request for its size (3,678 changed lines).
- CodeRabbit was rate-limited when the pull request opened and reviewed on its own about an hour later; no trigger
  comment was posted.
- `main` moved twice in paths outside the ledger during the run and was merged both times (`f1c0ad128`,
  `d152897b0`); the gates were passed again at the final head.
- Three repository guards were not known from the spec and each cost a build: `GeneratedBuilderContractTest` (closed
  lists per module), `CatchAuditAdrTest` in `pm-runtime` (pins lines of `ModuleDiscovery.java`), and the Javadoc run
  of `-Ppre-commit`, which does not see Lombok's generated builder types.

## Decisions taken without asking

- The base tree is materialised into a scratch directory the caller owns and crawled by the same code as the
  worktree; content is read only for descriptors, tsconfig files, documents and plugin manifests.
- The change map is a callable step; its triggers are owed.
- Replaced coordinates are paired only where one removed and one added coordinate stand; a failed listing makes the
  map partial.
- Dependents are named as not computed whenever a head module is `edges_partial`.
- The decider of a corrected choice is the corrector; the decider of a decision in parts is that of the first
  answered part, absent when that part has no record.
- URI of a decision: `pm://plan/{plan_id}/questions#{question_id}`.
- PM-WATCH-PHASE-114 is kept with a `Remaining::` line, not deleted. The specification section is not condensed; a
  pointer to the developer guide is added.
- Five entries were added to the closed lists of `GeneratedBuilderContractTest`.
- After the review: `RevisionTree.content` takes a byte limit (a change of the new port); a broken marketplace
  manifest makes every module unreliable; an edge that starts at an `edges_partial` module is stated neither as
  added nor as removed.
- Commits carry no `Co-Authored-By` trailer: the session's instruction forbids attribution lines, `CLAUDE.md` asks
  for the trailer. I followed the session.
- The failing runs were taken at the merge base `f8fabe0de` with stubs, not at `820d9a5c`.
- Commits no reviewer saw (all after CodeRabbit's review of `72c2c3dd7`): `5f7050a28` (review fixes), `ce0f6de4e`
  (gate rewrites), `1f6160c19` (Sonar fixes), and the merges `f1c0ad128` and `d152897b0`. CodeRabbit is marked
  `review_complete_after_handling`.
- The tests of the review fixes (both rounds) were written with the fix and not seen failing first.
- The full `verify` without a profile last ran at `f1c0ad128`; at the final head `verify -Ppre-commit` ran green
  with no rewrite, which the runbook counts as the gate.

## Questions asked

None.

## Residue

- `change_map` in the facts has no member for the modules whose edges are not all known, and none for unpaired
  third-party coordinates. The specification fixes the members (phase-workflows/05, Change Map, item 7); adding one
  needs the specification changed first. Both are in the typed delta and in the rendering.
- The notes of descriptors the crawl excludes are not failed descriptors; I am not sure that is right for every
  kind of note.
- The materialisation writes every path of the base tree (empty files for content it does not read); its cost for a
  very large tree is not bounded.
- The pull-request body's "Known limits" section was not revised after the review fixes and still names the
  unbounded read of a blob, which `5f7050a28` bounded.
- Runbook: gate 1 does not say whether the full `verify` must be repeated after a later merge of `main` when
  `verify -Ppre-commit` is green without a rewrite; I read it as not required.
