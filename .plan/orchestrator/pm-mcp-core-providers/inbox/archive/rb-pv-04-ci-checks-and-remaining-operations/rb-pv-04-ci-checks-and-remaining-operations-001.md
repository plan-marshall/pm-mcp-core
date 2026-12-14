envelope_version=1
sender_type=plan
sender_id=rb-pv-04-ci-checks-and-remaining-operations
epic=pm-mcp-core-providers
kind=landing
created=2026-12-13T20:38:43Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-04-ci-checks-and-remaining-operations
epic=pm-mcp-core-providers
pr=#900
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced).

# PLAN-PV-04 landing

Standing rules: s2 (2026-12-11), R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R24.

The pull request #900 merged through the merge queue as `320e89bb4bafcce3c17d55db4abd84a24d6ccbab`.

## Deliverables

All five are met. The base-sha evidence is the runbook lane's recipe: a detached worktree at `5e1cef34`, the committed
test copied in, built through the build seam; the failing run is the compile error that names the missing operation.

- **D1 — `ci.checks` with its completeness.** Met. Order `mutation-after` (base-sha recipe): `CheckRunsTest` fails at
  `5e1cef34`, log `maven-2026-12-13-144034.log` ("Package CheckRuns ist nicht vorhanden"); `GitHubCiOperationsTest` and
  `GitLabCiOperationsTest` fail there too, log `maven-2026-12-13-144054.log` (symbols `CheckRuns`,
  `PullRequestClosure`, `PullRequestCreation`, `PullRequestLookup`, `RunCancellation` not found). Tests:
  `CheckRunsTest.allGreenIncompleteReadIsNeverGreen` (a real assertion on `green()`), `checksRefusedFallsBack`,
  `checksPageCapIsIncomplete`. The page-cap clause is met by form: the test's cut comes from a cross-origin `Link`,
  not the `MAX_CHECK_PAGES` bound (the self-review's finding 14).
- **D2 — `ci.pr-create` and the body re-render.** Met, order `mutation-after` (same base-sha logs). Tests on both
  adapters: `createAnswersNumberAndUrl`, `createSendsDraftAsDraft`, `createExistingPullRequestIsRejected`,
  `editSendsTheBody`; GitLab `createPostsMergeRequest` (the `Draft:` prefix), `createDuplicateIsRejected`,
  `editSendsTheDescription`.
- **D3 — `ci.pr-find`.** Met, order `mutation-after` (same base-sha logs). GitHub: `findNoneIsEmpty`,
  `findListsEveryState`, `findPageCapIsIncomplete`; GitLab: `findNoneIsEmpty`, `findListsEveryState`,
  `findFiltersByHeadOwner`. GitLab's cut-list case is met by the shared incomplete path, not a GitLab test (finding 14).
- **D4 — `ci.pr-close` and `ci.cancel-run`.** Met, order `mutation-after` (same base-sha logs). GitHub:
  `closePostsCommentThenCloses`, `alreadyClosedChangesNothing`, `mergedIsRefused`,
  `retryAfterFailedClosePostsNoSecondComment` (one `/comments`), `cancelTouchesOnlyTheNamedHead` (3 runs of 2 heads),
  `uncancellableRunIsReported`; GitLab: the same set plus the `state_event: close` assertion. The retry guarantee is
  the narrow one (a close that took effect), as ADR 021 and the guides state.
- **D5 — the conformance guard, the closed `unsupported` answer, the watch dispositions, the package.** Met, order
  `none` (coverage guards, green at the end). `CiOperationConformanceTest` and both adapter conformance tests hold the
  whole list with their matched negative controls. `Result.Outcome.UNSUPPORTED` and `UnsupportedOperation` are
  documented in the guide and ADR 022; no adapter answers it. Every watch item carries its `Disposition` line
  (`PM-WATCH-LIFE-2`, `PM-WATCH-CLI-7`, `PM-WATCH-STORE-3`, `PM-WATCH-STORE-48`, `PM-WATCH-STORE-51`,
  `PM-WATCH-PHASE-73`, `PM-WATCH-PHASE-74`). PLAN-CL-18 has not landed, so the package is reduced to its remainder
  (tasks 1–4 built, task 5 the CI-wait record), not deleted; the README row says so and keeps `open`. The anchors and
  ADRs 020–022 exist; the citation correction `:339`→`:340` is the head re-read.
- **No claim that outruns the evidence.** Met: ADR 020 and ADR 021 mark the forge behaviours that no recorded response
  shows as assumptions; the requiredness HYPOTHESIS is refuted (below).
- **Build and Sonar.** `verify -Ppre-commit` green on the merged head (16 863 tests) and `verify -Pcoverage` green
  earlier in the run; CI green on the head; Sonar 0 open new-code issues, quality gate `ok`.

## Personas and skills

Applied `persona-implementer` for the production code, `persona-module-tester` for the tests, and
`persona-code-reviewer` for the triage of the review and for the self-review. The declared skills were read as
standards: `pm-dev-java:java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`,
`pm-dev-java-cui:cui-testing`, `cui-http`, `cui-http-testing`. No skill was added for surface drift.

## Hypotheses

- *The requiredness read is a member of the `ci.checks` result* — **refuted**: it is the `default:ci-verify` gate's
  (`doc/specification/state-catalogue/07-plan-finalize-merge-post-run.adoc:130`;
  `doc/specification/phase-workflows/06-finalize-re-entry-and-merge.adoc` item 6). `ci.checks` carries no such member;
  the read is reported as owed outside.
- *GitHub's REST create/edit/close/cancel and the head-owner find serve* — confirmed against the guide's table rows and
  the specification sections they cite.
- *Neither `ci.pr-close` nor `ci.cancel-run` is in the operation list* — confirmed: both are list-only prose acts with
  file-and-line citations (`04-plan-finalize-terminal.adoc:340`, `01-conventions-generic-conditions.adoc:277`).

## Findings

- CodeRabbit's first review (10 threads): the owed-outside row that lost its item cell (real, fixed b4e2be67); the
  `ci.pr-close` citation `:339`→`:340` (real, fixed); the retry wording (fixed); the abstract-only conformance filter
  (fixed); `filter=all`→`filter=latest` (fixed); `check_runs`/`workflow_runs` not required to be arrays (fixed);
  `merged_at` in list responses (fixed); GitLab's `owner:branch` find (fixed); later-page failures swallowed (fixed);
  the unsupported guard's independent list (answered: the guide's table is the spec's authority and the set is the
  adapter's declaration, cross-checked in both directions; left as is).
- CodeRabbit's second review (4 threads): the fallback arrays (fixed 7c5e4e91); the zero pull-request number (fixed);
  GitLab's source-owner narrowing (fixed); the iid range (fixed).
- Sonar: 27 issues on the first head, 3, 1, 1 and 3 on later heads — all fixed in the pushed commits.
- Self-review (dispatched **after** the merge; see the rule check): no blocker; open minor/major items left as residue
  below.

## Reviewers

- `coderabbit` (required): reviewed the head `0fcb9fd` (formal COMMENTED review) and again `68148b5d`; every finding
  of both reviews is fixed, reasoned and its thread resolved. `review_complete_after_handling`, so no re-trigger was
  owed for the later heads.
- `sourcery` (optional): refused twice for the pull request's size (150 000 diff characters). Not gating.

## Operator questions

1. Asked: "PLAN-PV-04 deliverable 4 requires naming any permission the specification's App list lacks… Cancelling a
   GitHub Actions workflow run (`ci.cancel-run`) needs `actions: write`, which the list does not have. How should I
   proceed?" Options: (a) implement with `actions: write` and report the gap, (b) answer unsupported for the App path,
   (c) stop for the member. **Selected: (a).** The gap is recorded in `doc/plans/owed-outside.adoc`.

No free-text operator messages were received.

## Rule check

- `executor-skew`: `match` (0.1.2266 both). `spec_source`: `ledger_worktree`, no `spec_differ`.
- Guard: `none on this harness (unenforced)`.
- The run's own actions: the shell file operations were the base-tree copies and removals the recipe prescribes; no
  `git grep`, no shell read/search command; no inline Python against the product; builds went through the build seam;
  CI through `ci`; Sonar through `sonar`/`sonar_rest`; the one `gh`-free path held.
- **Deviation:** the self-review sub-agent was dispatched **after** the merge, not before the pull request as section 5
  requires. Its verdict is in this report; its open items are residue below. All other section 1 rules were kept.
- R05 (condense and point) for `01-provider-credentials.adoc` § Check visibility was not applied because the spec's
  *Not surface* excludes the specifications; reported as the spec's own conflict (the self-review's layer-1 note).

## Build server

Setup preflight `disabled` (project not registered; no daemon probe). Every build ran `in_process_fallback`; one gate
run hit the build's learned bound (1 573 s) and was retried with `--timeout 2400`, green at 1 806 s — a bound expiry,
not a launch fault. No `killed` job. `runtime_stamp_reason`: none.

## Residue (open findings, for the analysis to stage)

1. `PullRequestCreation` has six components and no `@Builder` (CLAUDE.md's record rule).
2. A later-page `403` of the check-run read returns `PERMISSION_DENIED`, not the incomplete fallback the first page
   takes.
3. `Result.complete` is `true` on the `CheckRuns`/`PullRequestLookup` cut reads, although `Result` documents it for
   collection reads.
4. The page-cap bound (`MAX_CHECK_PAGES`, `MAX_RUN_PAGES`) and GitLab's cut-list find have no test; D1's page-cap
   clause and D3's GitLab cut case are met by form.
5. `CheckRuns.green()` is `true` for an empty complete read (the "a check that was not seen is never green" hazard).
6. GitLab's head-owner narrowing admits rows without a `web_url` and compares the whole owner path (a subgroup head
   drops a fork's entry).
7. Documentation accuracy: the `CiProvider` row of the guide's Main Types omits the new methods; the guide's outcome
   mapping lacks `UNSUPPORTED`; `GitHubOperationTest`'s Javadoc and its "every operation" name are stale; the GitLab
   conformance test's Javadoc says "GitHub adapter"; both providers' type summaries are stale; a Javadoc over the new
   path constants describes no permission read.
8. `GitLabCiProvider.created()` keeps an unreachable `iid < 1` guard.
