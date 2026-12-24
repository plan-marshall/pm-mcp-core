envelope_version=1
sender_type=plan
sender_id=rb-cl-50-own-calls-and-change-map-read-and-judged
epic=pm-mcp-core-closure
kind=landing
created=2026-12-24T02:36:54Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-50-own-calls-and-change-map-read-and-judged
epic=pm-mcp-core-closure
pr=#1213
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=6
review_body_findings_handled=6
sonar_open_new_issues=0
```

# Landing PLAN-CL-50: own calls and change map read and judged

Pull request #1213, merge commit `94702df8a` on `main`. Executor 0.1.2311, lane 0.1.2316 (distance 5 in the last
number; continued as the runbook allows).

## Standing rules

Revision s6 (2026-12-22). Rules of this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R15, R19, R20.

## Deliverables

All five are in #1213, one commit per concern.

- **D4, done.** Modules are matched by path; an excluded descriptor is no failed one; a module at or below a submodule
  or a symlink one side does not read is `not comparable`; the edge source states the build systems it covers.
- **D5, done.** `third_party_added[]`, `third_party_removed[]`, `edges_partial[]`, `modules_not_comparable[]`; the
  third-party part is compared with the baseline at `base_ref`; a part not computed is named with its reason.
- **D2, done.** The simplify facts carry `shortcuts[]`; a submission with a proposal over the file of a standing
  shortcut's site is refused (`ProposalRefused`, `invalid_link_args`).
- **D3, done.** `SelfReviewFacts` carries the intent record, the own calls and the change map and hands the own-call
  ids to the check of `SelfReviewSubmission`.
- **D1, not fully met (counted as not done).** The three sections exist as pure renderers with tests
  (`OwnCallsSection`, `ChangeMapSection`, `UnplannedChangesSection`, `BodySection`). No composer in this repository
  calls them, and the landing envelope and `PlanCompletionReport` have no member for their content: the closed schema
  `landing-envelope.schema.json` was not changed, as the spec says. "The body carries the section" is met by form
  only. The composer and the three send-time checks are owed to `plan-marshall-mcp` (rows in
  `doc/plans/owed-outside.adoc`).

## Hypotheses

All confirmed at `49148e3ec` by reading: D4 M1 (`ModuleCrawl.failedDescriptors` counted an exclusion note), M2
(`ChangeMapDelta.of` matched by id), M5 (`RevisionTree.paths()` named no submodule or symlink), M6 (the edge source
covered npm and pyproject only); D5 M3 (`ChangeMap.compute` read the worktree's baseline), M4 (`asFacts` had no
third-party or `edges_partial` member), (d) (questions and decision log had no unreadable state).

## Findings

- `sonar_open_issues`: 0 at the head `72e6ae526`, no hotspot, quality gate `OK` (new-code coverage 92.6 %). The first
  analysis listed 4 (2x S1192, S1075, S6126), fixed before the review was triggered.
- Builds at `72e6ae526`: `verify -Ppre-commit` green without a rewrite, `verify -Pcoverage` green,
  `verify -Pintegration-tests -pl pm-core -am` green; full `verify` green at `6e94cf160`.
- Failing runs before each fix are named in the pull request body with their job ids. Held behaviours, reported as
  held: a descriptor that does not parse makes the map partial; the removed side of a replaced coordinate is already
  an item of the `dependencies` step; a proposal over an ended shortcut or another file is recorded; an own-call id the
  set does not hold is refused (PLAN-CL-39's check).
- "A decision-log record that is not an own call is refused" is met by construction, not by a decision log in the
  test: only ids of the task records' own calls are handed in.
- Self-review (fresh agent): 14 findings, 10 fixed, 4 answered (below). CodeRabbit: 4 threads (2 fixed, 1 withdrawn by
  the reviewer, 1 accepted as a documented limit) and 6 body findings (4 fixed, 1 documented as a limit, 1 answered).
  `review-gate` reported 0 body findings; my count is 6.
- `build / quarkus-alignment` failed once on a runner timeout of `mvnw help:evaluate` (300 s) and passed on its rerun.

## Decisions taken without asking

- A module that is not comparable does not make the map `partial`; the facts gain `modules_not_comparable[]`.
- A base without a baseline: third-party "not compared", map stays `complete`; a refused or unreadable baseline makes
  it `partial`. A part not computed replaces its lists in the facts.
- `isEmpty` ignores `edges_partial` (every Maven module carries it).
- The own-calls section reads the task records, not the decision log (which holds neither kind nor site).
- "Ended" shortcuts are a set of `D-<n>` ids the caller hands in; no store member records it (owed).
- A proposal carries a file and no line: a proposal over the file of a standing shortcut's site refuses the whole
  submission. The two-argument `recordProposals` left the public API.
- A removed module whose id the head reuses is shown as `<id> (<path>)`.
- `SanityTeamFiles.parseDependencies(byte[])` and `DEPENDENCIES_RELATIVE` are new, outside the declared surface;
  `NpmEdgeResolver.BUILD_SYSTEM` and `PyprojectEdgeResolver.BUILD_SYSTEM` became public.
- Watch item PM-WATCH-PHASE-114 deleted, 113 rewritten; work package `change-map` done, its file removed.
- Three ADRs: workflow-finalize 025, 026, 027.
- Commits no reviewer saw: `4bc781502` (the fixes of the review), `6e94cf160` (format), the merge `72e6ae526` of
  `origin/main` `86d246ef0`.

## Questions asked

None.

## Residue

- **The port names an unread entry by path alone** (`RevisionTree.entriesNotRead()`: no kind, no link target). Two
  documented limits follow: a submodule mounted under a descriptor's name makes the one-sided modules of its directory
  "not comparable"; and a `doc`/`docs` or bundle directory that is a link is followed by the worktree scans, so its
  module is reported as added or removed. The second is a false difference of the kind D4 removes; it is stated in the
  guide, the Javadoc of `ModuleCrawl` and ADR 026 and needs a change of the port.
- Dependents are not computed beside a module whose build system the edge answer does not cover (intended, named in
  the facts).
- A third-party descriptor the module-set rule excludes keeps the kind `NOT_READ`.
- `OwnCallsSection.asFacts` carries the text of an own call into the review facts without the hidden-character check
  the rendered section applies.
- CodeRabbit's body finding "mark the shortcut submission as pending in the specification" was answered, not
  followed: the owed rows record it.
- Owed to `plan-marshall-mcp`: the composer and the send-time checks, the calls from the finalize units, the adapter
  of `treeAt` naming submodules and links, the edge source's coverage, the read of the baseline at `base_ref`, a
  record of an ended shortcut.
- Runbook: `main` moved between the fetch before the gate and the push, which cost one more gate run (about 25
  minutes); CodeRabbit was rate-limited when the pull request opened (41 minutes).
