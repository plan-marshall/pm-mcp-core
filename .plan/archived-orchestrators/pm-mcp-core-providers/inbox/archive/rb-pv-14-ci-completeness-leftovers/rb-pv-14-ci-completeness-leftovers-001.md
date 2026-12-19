envelope_version=1
sender_type=plan
sender_id=rb-pv-14-ci-completeness-leftovers
epic=pm-mcp-core-providers
kind=landing
created=2026-12-14T18:10:44Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-14-ci-completeness-leftovers
epic=pm-mcp-core-providers
pr=#931
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=antigravity
model=unknown
effort=unknown
plugin_version=0.1.0
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## 1. Deliverables

Landed by squash merge in `e2505bb40` (`#931` from branch commits `959967ce6`, `7ff13304f`, `16c4a3026`, `3e196e836`, `47b045487`, `f60b8a4c7`, `8d7d69173`, `9a5fb11c3`, `78eb1a7e0`, `9f73c6ca1`, `8d221666e`, `357a2829f`, `c076d2d81`, `b85776bd1`, `0b4210200`). Per-head test verification logs against pushed heads: `357a2829f` (`maven-2026-12-14-164514.log`, `maven-2026-12-14-165028.log`, `8,796` tests), `b85776bd1` (`maven-2026-12-14-172418.log`, `maven-2026-12-14-173024.log`, `8,804` tests), `0b4210200` (`maven-2026-12-14-174112.log`, `maven-2026-12-14-174531.log`, `8,804` tests). Detailed order records are also recorded in PR `#931`'s **Test evidence** section:

- **D1 (`CheckRuns.green` & `Result.complete`)**: met — order `mutation-after` (base `ad823100` detached worktree; PR `#931` Test evidence) — `CheckRunsTest.completeEmptyReadIsNeverGreen`, `CiOperationValuesTest` (`repositoryFileDecodes`, `repositoryFileWithoutInlineContent`), `GitHubCiOperationsTest` (`checksEmptyIsNotGreen`, `checksPageCapIsIncomplete`), `GitHubCiProviderTest` (`orgReposPageCap`, `codeSearchPageCap`), `GitLabCiOperationsTest` (`checksEmptyIsNotGreen`, `checksPageCapMirrorsResultCompleteness`), `GitLabCiProviderTest` (`orgReposPageCap`, `codeSearchPageCap`) failed at `ad823100` (`maven-2026-12-14-155917.log`, `maven-2026-12-14-160242.log`, `maven-2026-12-14-160528.log`, `maven-2026-12-14-160832.log`) and passed at `959967ce6` / `0b4210200` (`e2505bb40`).
- **D2 (`GitHub orgRepos total_private_repos`)**: met — order `mutation-after` (base `ad823100` detached worktree; PR `#931` Test evidence) — `GitHubCiProviderTest` (`orgReposOutsideTheInstallation`, `orgReposEmptyWithoutPrivateTotal`, `orgReposComplete`, `orgReposBelowPublicPlusPrivateTotal`; hand-written installation fixtures recorded in `provider-ci/023`) failed at `ad823100` (`maven-2026-12-14-160832.log`) and passed at `7ff13304f` / `0b4210200` (`e2505bb40`).
- **D3 (`GitHub App granted-read token wiring`)**: met — order `mutation-after` (base `ad823100` detached worktree; PR `#931` Test evidence) — `GitHubCiProviderTest` (`appOrgReposUsesOrganisationToken`, `appCodeSearchUsesOrganisationToken`, `appRepoFileUsesRepositoryScopedToken` [evolved from `appRepoFileUsesOrganisationToken` in `c076d2d81` to enforce single-repo scoping on `GrantedTarget.Repository`], `appLabelsUsesRepositoryScopedToken`, `appGrantedReadsRefusedWithoutOrgInstallation`, `appGrantedReadsRefusedWithoutInstallationTokens`, plus `appGrantedReadPreservesMintRateLimit` & `appGrantedReadRefreshesRetiredInstallationId`) failed at `ad823100` (`maven-2026-12-14-160832.log`) and passed at `16c4a3026` / `c076d2d81` / `0b4210200` (`e2505bb40`).
- **D4 (`GitLab head-owner source_project_id`)**: met — order `mutation-after` (base `ad823100` detached worktree; PR `#931` Test evidence) — `GitLabCiOperationsTest` (`findListsEveryState`, `findFiltersByHeadOwner`, `findMatchesSubgroupHeadOwner`, `findExcludesForkWhenHeadOwnerIsNull`, `findUnattributableRowIsIncompleteAndNotAdmitted`, `findSourceProjectWithoutPathKeepsAttributedRows`; hand-written fork fixtures recorded in `provider-gitlab/001`) failed at `ad823100` (`maven-2026-12-14-160528.log`) and passed at `3e196e836` / `c076d2d81` / `0b4210200` (`e2505bb40`).
- **D5 (`Idempotent close retry markers`)**: met — order `mutation-after` (base `ad823100` detached worktree; PR `#931` Test evidence) — `CiOperationValuesTest.closureCarriesItsComment`, `GitHubCiOperationsTest` (`closePostsCommentThenCloses`, `retryWhileStillOpenReusesMarkedComment`, `retryWithCutCommentsPostsNothingNew`), `GitLabCiOperationsTest` (`closePostsNoteThenCloses`, `retryWhileStillOpenReusesMarkedNote`, `retryWithCutNotesPostsNothingNew`) failed at `ad823100` (`maven-2026-12-14-155917.log`, `maven-2026-12-14-160528.log`, `maven-2026-12-14-160832.log`) and passed at `47b045487` / `0b4210200` (`e2505bb40`).
- **D6 (`App writes & GitLab close tests`)**: met — order `mutation-after` (mutating `userClient() -> client` at 4 call sites in `GitHubCiProvider`; PR `#931` Test evidence) — `GitHubCiOperationsTest.appWritesUseUserToken` (8/8 assertions failed red in `maven-2026-12-14-154524.log`) and `GitLabCiOperationsTest` (`closeAnotherOriginIsRejected`, `closeFailureReturnsCommentPostedCloseFailed`, `closeNoteFailurePropagates`, `retryWhileStillOpenReusesMarkedNote`) passed at `f60b8a4c7` / `0b4210200` (`e2505bb40`).
- **D7 (`GitLab mergeable -> unknown`)**: met — order `mutation-after` (base `ad823100` detached worktree; PR `#931` Test evidence) — `GitLabMergeStatusTest.walksEveryDocumentedStatus`, `GitLabCiProviderTest` (`mapsBehindThreeValued`, `walksTheSharedObservationTable`) failed 6 assertions at `ad823100` (`maven-2026-12-14-160242.log`) and passed at `8d7d69173` / `0b4210200` (`e2505bb40`).
- **D8 (`GitHub search validation & tree-mode symlink check`)**: met — order `mutation-after` (base `ad823100` detached worktree; PR `#931` Test evidence) — `GitHubCiProviderTest` (`codeSearchRefusesScopeBypassForms`, `codeSearchAcceptsBalancedQuotedPhrases`, `repoFileRefusesSymlinkTypedAsFileByTreeMode`, `repoFilePinsCommitWhenRefMoves`; assumptions recorded in `provider-github/001`) failed at `ad823100` (`maven-2026-12-14-160832.log`) and passed at `9a5fb11c3` / `c076d2d81` / `0b4210200` (`e2505bb40`).

## 2. Personas and skills

- Setup/verify-first & PR/landing: `plan-marshall:persona-plan-marshall-agent`.
- Implementation (D1–D8): `plan-marshall:persona-implementer` with declared domain skills (`pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:java-lombok`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java-cui:cui-http`, `pm-dev-java-cui:cui-http-testing`, `pm-dev-java-cui:cui-logging`).
- Self-review & PR review triage: `plan-marshall:persona-code-reviewer` (`plan-marshall:ref-code-quality`).
- `skills: declared`; `skills added: none`.

## 3. Hypotheses

- `GitHubCiProvider.codeSearch` query-precedence & unclosed-quote escape + `GitHubClient.repositoryFile` internal symlink returning `type: file`: **confirmed** against GitHub Search and Contents REST docs (`GitHubCiProvider.java:757-819`, `GitHubClient.java:1454-1541`); recorded as assumption without live capture in `provider-github/001`.
- GitLab `findPullRequests` fork `web_url` pointing to target project and `source_project_id` providing source namespace: **confirmed** against GitLab Merge Requests REST docs (`GitLabClient.java:891-965`); recorded as assumption without live fork capture in `provider-gitlab/001`.
- GitLab `detailed_merge_status` documenting no evaluation order guaranteeing rebase before `mergeable`: **confirmed** (`GitLabCiProvider.STATUS_ANSWERS` and `GitLabCiProvider.behindOf` updated; fallback recorded in `provider-ci/014`).
- `CheckRuns.green()` returning `true` on empty list & `Result.complete()` mismatched against paged/capped values: **confirmed** at `CheckRuns.java`, `RepositoryFile.java`, `GitHubCiProvider.java`, `GitLabCiProvider.java`.
- `GitHubClient.reportedRepositoryCount` treating absent `total_private_repos` as `0`: **confirmed** (`GitHubClient.java:1301-1313`).
- `GitHubCiProvider` App writes (`createPullRequest`, `editPullRequestBody`, `closePullRequest`, `cancelRun`): **confirmed** using `userClient()` at all 4 call sites (proven red under mutation in `maven-2026-12-14-154524.log`).

## 4. Findings

- Self-review Rounds 1 & 2 (`43b6a072`): 6 findings fixed in `8d221666e` (`provider-ci/023` symlink text, `GitHubCiProvider` `AutoCloseable`, normalised `PullRequestClosure.matchesCloseReason`, missing tree mode/sha fail-closed, `provider-github/001` Alternatives Considered, hand-written fixture labels & completeness assertions). Open: `none`.
- Initial SonarCloud PR #931 scan: 5 code-smell findings fixed in `357a2829f` (`java:S1192`, `java:S9358`, 3x `java:S3776`).
- CodeRabbit PR #931 review (`357a2829f`, `PRR_kwDOVBd2NM8AAAABeaBV7A`): 16 inline threads (`PRRT_kwDOVBd2NM7D73Kn`, `7D73K1`, `7D73LC`, `7D73LK`, `7D73LV`, `7D73La`, `7D73Lh`, `7D73Lp`, `7D73Lu`, `7D73L2`, `7D73L8`, `7D73MH`, `7D73MV`, `7D73Mb`, `7D73Mm`, `7D73Mt`) + 1 outside-the-diff body finding (`e5708752ac4d9bb124fc7576`), including Major repository-scoped token narrowing for `repoFile`/`labels`, commit-SHA pinning on `repositoryFile`, upfront minting + rate-limit preservation + retired-installation refresh on `404`, HTTP-200 missing-`path_with_namespace` handling in GitLab, `Optional` returns, `cui-test-generator` & `URIBuilder` test fixes, and doc/ADR alignments — all fixed in `c076d2d81`, replied, and resolved.
- Second SonarCloud scan (`b85776bd1`): 2 `java:S1192` findings (`AaJ1o-rB0RjFONGKsz7t`, `AaJ1o-wl0RjFONGKsz7u`) fixed in `0b4210200`. Final SonarCloud scan (`0b4210200`): `0` open issues, `0` hotspots, gate `OK`, `85.7%` new coverage.

## 5. Reviewers

- `coderabbit` (required, `quota_limited=true`, `review_complete_after_handling=true`): initially rate-limited at `16:35:10Z` on `8d221666e`; subsequently submitted `COMMENTED` review `PRR_kwDOVBd2NM8AAAABeaBV7A` at `2026-12-14T17:05:43Z` covering `357a2829f` (`16` inline threads + `1` outside-diff finding). Standing review authorization applies on the handling-complete rule after `c076d2d81` / `0b4210200`: no re-trigger posted, every thread replied and resolved (`unresolved_review_threads=0`), every body finding disposed (`review_body_findings_total=0`, `review_body_findings_handled=0`), `review-gate` `merge_allowed=true`.
- `sourcery` (optional, `quota_limited=true`, `review_complete_after_handling=false`): refused at `16:34:41Z` and `16:35:10Z` (PR exceeds 150,000 diff character limit); skipped.

## 6. Operator questions

none asked

## 7. Rule check

- `guard: none on this harness (unenforced)`
- `spec_source: ledger_worktree` (no `spec_differ` emitted)
- `executor-skew: match (executor_version=0.1.2266, lane_version=0.1.2266)` at setup
- All builds routed through `plan-marshall:build-maven:maven`; base worktree `pv-14-ci-completeness-leftovers-base` and feature worktree `pv-14-ci-completeness-leftovers` verified clean and removed without `--force`.

## 8. Build server

- Setup preflight: `disabled` (project not registered in daemon registry).
- Mechanism: all Maven invocations ran via `in_process_fallback` (`daemon_longpoll: 0`, `in_process_fallback: 14` across D1–D8, base evidence, self-review, pre-commit/coverage gates, and post-review/merge verifications); `killed: none`.

## 9. Residue

none
