envelope_version=1
sender_type=plan
sender_id=rb-pv-18-github-corrections
epic=pm-mcp-core-providers
kind=landing
created=2026-12-18T21:01:07Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-18-github-corrections
epic=pm-mcp-core-providers
pr=#1075
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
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

# PLAN-PV-18 (pv-18-github-corrections) landing

Standing rules: s5 — R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R24.

## 1. Deliverables

1. **D1 — code scanning positive evidence — met.**
   - Test-first evidence: `GitHubCodeScanningProviderTest$Status#emptyCompleteCheckListKeepsMissingToolRunning`, `#analysisOfAnotherToolIsNotThatToolsReport`, `#emptyInstancesListIsNeverPassed`, `$Issues#baseBranchAlertExcludedInBothOrders`, `$Dismissals#baseBranchAlertIsNotDismissed` — order **test-first**, failing at base `4eab77126` (log `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-github/maven-2026-12-18-140409.log`, 18 failures); passed at `6d351602d` (final fixes `52788fd08`, `77946c1f3`, `f684e8244`). `GitHubCodeScanningProviderTest$Status#watchPhase120Scenario`, `$Issues#pullRequestOnlyInstanceIsAFinding`, `ProjectConfigurationSchemaParityTest#boundsTheToolListAtSixtyFour` / `#refusesEmptyToolName`, and the base-first parameter variants — order **mutation-after**; mutations logged in `maven-2026-12-18-142258.log`, `142543.log`, `142851.log`, `155106.log`, `155204.log`; all green at `f684e8244`.
   - PR body **Test evidence** section (section 6 step 1) carries these lines for a later reader.
2. **D2 — newest 100 comments and malformed Link — met.**
   - `GitHubClientTest#newest100CommentsCoverLastAndPreviousPages`, `#listingBeyondTheBoundIsCut`, `#malformedLastLinkIsFailed`, `GitHubCiOperationsTest#markerAsComment200WithOneLaterCommentIsFound` — order **test-first**, failing at `4eab77126` (log `maven-2026-12-18-145134.log`); `GitLabClientTest$Discussions#notesBeyondTheBoundAreCut` — order **mutation-after** (mutation log `maven-2026-12-18-144821.log`, base green `145252.log`); passed at `3ddefd3f7`, later CodeRabbit fixes `77946c1f3`, `3f2c54287`, `f684e8244`. GitHub REST `list issue comments` has no sort/direction parameter; newest-first stays the `Link rel=last` page counted back (GraphQL `last: 100` would be a new operation, out of scope).
   - PR body **Test evidence** section carries these lines.
3. **D3 — observation document pin and permissions — met.**
   - `GitHubClientTest$ObservationReads#observationDocumentPinsReviewDecisionAndRollup` — order **mutation-after**; deleting `reviewDecision`, the rollup `state`, or `statusCheckRollup`/`isRequired` turns it red (mutation logs `maven-2026-12-18-145538.log`, `145610.log`, `162301.log`, `162354.log`); passed at `45f7219cf` and `f684e8244`. Permissions recorded in ADR `provider-github/002` and the guide.
   - PR body **Test evidence** section carries these lines.
4. **D4 — single `core-config/014` and README — met.**
   - Link read: `pm-core/doc/adr/core-config/` holds one `014` (transcription) and `015-the-github-code-scanning-key-is-an-integration.adoc`; `doc/Traceability.adoc:700` and `pm-core/doc/developer/core-config.adoc:251` point to 015; no stale `014-the-github-code-scanning` link remains; `pm-provider-github/README.adoc:37-39` already pointed to the ADR directory on `origin/main` (verify-first refuted the claim that it said there were no module ADRs). Commit `b8d7e152b`.
   - PR body **Test evidence** section carries this link read.
5. **D5 — dead close outcome — not fully met as written (removal and tests met; coverage clause caveat).**
   - `commentPostedCloseFailedUnknown()` and its `CiOperationValuesTest` arm removed; `COMMENT_POSTED_CLOSE_FAILED` now requires the posted comment id; Javadoc, ADR `provider-ci/021` and guides name the removal. `CiOperationValuesTest` green log `maven-2026-12-18-145928.log`; all 19,782 tests green in `verify -Pcoverage` at `52788fd08` (log `maven-2026-12-18-155508.log`).
   - **Not met as written:** `verify -Pcoverage` failed its jacoco branch check on the untouched `pm-runtime` module (0.79 < 0.80, pre-existing on `main`); `pm-core` and all provider modules passed. Sonar quality gate on the merge head: OK (new-code coverage 86.9%).
   - PR body **Test evidence** section records the order and caveat.
6. **D6 — required-check refusal — met.**
   - `GitHubCiProviderTest#mergeBlockedNonRequiredPendingCheckIsBlocked` — order **test-first**, failing at `4eab77126` (log `maven-2026-12-18-151500.log`, read `checks_pending`); `#mergeBlockedRequiredPendingCheckIsPending`, `#mergeBlockedRequiredExpectedStatusIsPending`, `#mergeBlockedRequiredFailingCheckIsFailed`, `#mergeBlockedRequiredErroredStatusIsFailed`, `#mergeBlockedNonRequiredFailingCheckIsBlocked`, `#mergeBlockedNoRequiredCheckIsBlocked`, `#mergeBlockedSourceWithoutRequiredChecksIsBlocked`, `#mergeBlockedReviewDecisionKeepsPrecedence` — order **mutation-after** (logs `maven-2026-12-18-151738.log`, `151949.log`, `152130.log`, `152252.log`); passed at `3fa57bebd`, final `f684e8244`. ADR `provider-github/002` and guide record the rule and `isRequired(pullRequestNumber:)` assumption.
   - PR body **Test evidence** section carries these lines.

Per-head test runs: local scoped canonical tests green at `b430f9b4e` (`maven-2026-12-18-180858.log` 314 tests, `184238.log` 316 tests, `192652.log` 45 tests, `193806.log` 382 tests); remote CI Maven Build (matrix 25/27) and Integration Tests green at `f684e8244`; full local module-tests/verify attempts at `b430f9b4e`/`d4bc2a035` timed out or failed only in unrelated `pm-runtime`/`pm-core` slow tests under heavy parallel-session load (logs `maven-2026-12-18-163940.log`, `170604.log`, `190908.log`).

## 2. Personas and skills

- Applied personas: implementer (D1, D2, D3, D5, D6), documenter (D4), code-reviewer (three self-review rounds and PR-comment triage per `persona-code-reviewer` adversarial-refute lenses).
- Declared skills loaded as standards: `pm-dev-java:java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`; `pm-dev-java-cui:cui-testing`, `cui-http`, `cui-http-testing`; `pm-documents:ref-asciidoc`, `ref-documentation`.
- Per deliverable: D1, D2, D3, D6 declared the listed Java/CUI skills (D3, D6 plus `ref-asciidoc`); D4 `pm-documents:ref-asciidoc`, `ref-documentation`; D5 Java core/javadoc/junit-core. No skill was added for surface drift (`skills added: none`).

## 3. Hypotheses

- `HYPOTHESIS` an alert instance carries `ref` and `commit_sha` and the adapter can name the base ref — **confirmed** (`CodeScanningAlert.Instance(String ref, String commitSha)`; `GitHubClient.pullRequestObservation` reads `baseRefName`, `GitHubCodeScanningProvider.baseBranchReference` prefixes `refs/heads/`).
- `HYPOTHESIS` GitHub GraphQL `CheckRun`/`StatusContext` carry `isRequired(pullRequestNumber:)` — **confirmed by GitHub GraphQL schema reading** (selected in `pull-request-observation.graphql`), not by a recorded live response (recorded assumption, live response owed to `plan-marshall-mcp`). No rule-set context source was chosen.
- `HYPOTHESIS` `Analysis.tool` is the page's filter tool so comparing it is safe — **confirmed as model field** (`CodeScanningAlert.Analysis(String tool, String commitSha, boolean errors)`), and the code now compares it to the configured tool (`GitHubCodeScanningProvider.inspectTool`), so a foreign tool's analysis no longer counts.
- `HYPOTHESIS` REST comment list can be read newest-first from the last pages — **confirmed**: GitHub REST has no direction; the read takes the `rel=last` page and walks back until 100 distinct newest comments or the first page; GraphQL `last:100` not chosen (new operation out of scope).
- `HYPOTHESIS` line numbers of PLAN-PV-06/08/16 findings still hold at `main` — **partially refuted** for some lines (shifted in current main/worktree), confirmed for the code shapes at `GitHubCodeScanningProvider.ciComplete` (`!runs.checks().isEmpty()` added), `inspectTool` (tool compare added), `GitHubClient.issueComments` (`URI.create` guarded), `GitHubClient.requiredChecksOf`/`GitHubCiProvider.blockedRefusal` (required checks).
- Spec-observed claim that `pm-provider-github/README.adoc` says there are no module ADRs — **refuted** at `origin/main`: README lines 37-39 already point to `doc/adr/provider-github/`; no edit made.

## 4. Findings

- Self-review round 1 (sub-agent `persona-code-reviewer`): blocker short assertion message in `GitHubCiOperationsTest`; major missing full test/coverage log; major weak duplicate-poll assertion; major stale ADR 005/007 titles/alternatives; minors fail-closed parsing of unknown kinds/missing conclusion, `@Nullable` helper return, permission-doc attribution/cost, base-first mutation proof gap, GitLab bound literal, non-positive Link page, R05 history prose. All fixed in `52788fd08`; new mutation proofs M8 (log `155106.log`) and M9 (log `155204.log`) turn both base-first orders red.
- Self-review round 2: major stale specification sentence on dismissal first-instance rule and base-branch exclusion (`doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc:407`); major pin test could not fail on most selection deletions; minors incomplete null-cause lists/observation Javadoc, untested non-positive page; info ADR filename slugs. Fixed in `ad09b4cd3`; exact normalized document comparison added, mutations M-D3-3 (`162301.log`), M-D3-4 (`162354.log`) red.
- Self-review round 3: no open blocker/major/minor; two info wording residues fixed in `b430f9b4e`. Self-review: **clear**.
- SonarCloud: 11 open issues at `b430f9b4e` (S6539 coupling, S3776 x3, S5411 x2, S1192 x5) fixed by refactoring `GitHubClient.requiredChecksOf`/`issueComments`, `GitHubCodeScanningProvider.readIssues`, reusing constants and replacing the nested `RequiredChecks` record with two nullable boolean fields on `ObservationPayload` (`e61ba9b09`, `9f00d4383`, `77946c1f3`); confirmed 0 open at merge head `f684e8244`, gate OK.
- CI findings: transient Maven Central HTTP 429 in `quarkus-alignment` on `e61ba9b09` retried (`ci checks rerun`), green on subsequent heads; our test fixture regression on `3f2c54287` (`GitHubCiOperationsTest` page11 single-row after multi-page fill) fixed in `f684e8244`; merge_group run `50376528653` dequeued on GitHub-hosted network `Failed to connect to github.com:443` (infrastructure, no test failure), operator asked and selected re-enqueue; merge_group run `50385184152` succeeded and PR merged as `c970a2b8115b1fcc2c625e91900faa59ca2042ac`.
- PR comments (CodeRabbit, review `d4bc2a035` and `b430f9b4e`): 5 inline threads — retry-guarantee bounded window (fixed `77946c1f3`), duplicate shifted comment ids (fixed `77946c1f3`), base branch short-name prefix (fixed `77946c1f3`), fill newest window after dedup (fixed `3f2c54287`), ADR enum list duplication (fixed `3f2c54287`) — all replied and resolved. `finding: coderabbit architecture retarget-reuse — reason: out-of-scope Finalize currency-check design, deferred follow-up (fresh scan after retarget)`; `finding: coderabbit architecture branch-rules-hard-failure — reason: prObserve two-read contract coupling pre-exists and changing it alters the public observation operation contract, out of scope, deferred`; `finding: coderabbit reliability previous-page-failure — reason: fail-closed partial read retained by design, retry recovers once GitHub serves the page`. `Sourcery review` optional bot declined (free OSS line allowance exhausted); its SKIPPED check does not gate.
- `review-gate --pr-number 1075 --required-reviewer coderabbit` at `f684e8244`: `merge_allowed: true`, `reason: all_handled`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`.
- Sonar assistant/other: Sonar gate `merge_allowed true` (`no_open_issues`) at `f684e8244`; quality gate status OK.

## 5. Reviewers

- `coderabbit` (required, `quota_limited=true`, `review_complete_after_handling=true`): triggered `@coderabbitai review` at 2026-12-18T17:49:28Z (comment `7848729851`); reviewed `b430f9b4e` at 17:57:59Z (formal review, state COMMENTED; one quota notice before the review) and automatically reviewed `d4bc2a035` (summary marker `kind=reviewed`, `coveredCommitId=d4bc2a035...`, score 4/5 low risk). All review threads handled and resolved; qualifying review on record and review-gate with `--required-reviewer coderabbit` returned `merge_allowed: true`. Re-trigger after later pushes left out per `review_complete_after_handling` and the qualifying-review exemption.
- `sourcery` (optional, `quota_limited=true`, `review_complete_after_handling=false`): triggered `@sourcery-ai review` at 17:50:23Z (comment `7848752503`); refused (free OSS reviewed-lines allowance used up, reply at 17:50:27Z); optional, does not gate; not re-triggered after the later correctness/security base merge.

## 6. Operator questions

- Question (tool `question`, header "Merge queue dequeued"): "PR #1075 was dequeued from the merge queue: merge_group run 50376528653 failed because GitHub-hosted runners could not connect to github.com:443 during 'git fetch' in check-changes and integration-tests/test (network/infrastructure failure; no test failure). Current state: PR head f684e8244, CI checks green at that head, review-gate merge_allowed=true (coderabbit reviewed, 0 unresolved threads, 0 body findings), Sonar confirmed 0 open issues, base branch merged. How should I proceed?" Options: "Re-enqueue the PR (Recommended)", "Stop here". Selected: **"Re-enqueue the PR (Recommended)"**.
- No separate free-text operator messages.

## 7. Rule check

- `guard: none on this harness (unenforced)`; `{guard_log}` was not consulted as an enforcement record because `resolve` reported `guard: none`. This rule-check section counts the run's own actions: every shell file operation (including read-class), every routed build and every operator message (one question-tool call with answer above).
- Spec read: `resolve` read `spec_source: ledger_worktree` (worktree-first default), and carried `spec_differ: true` — the main checkout copy differed and was not read; recorded here as required.
- `executor-skew`: verdict `match`, executor `0.1.2266`, lane `0.1.2266`.
- Rules kept: editor tools for repository files; all scripts via `python3 .plan/execute-script.py`; builds via resolved Maven canonical; CI via `ci`; no direct `gh`/`glab`/`javac`; no Python inline; no test/local `sleep`; no forbidden test doubles; mutation logs written after last code changes and restored byte-identically; no `.plan/` writes outside `.plan/temp/`, prepared CI body slots, base-evidence owner marker (base tree removed), and progress/landing files.
- File operations via shell outside the dedicated file tools: `cp` to save/restore base-copy test files per the base-sha recipe and to log mutation files (recorded; one parallel `cp` race corrupted the first base copy of `GitHubCiProviderTest.java`, corrected by copying the untouched main copy and verifying `git status --porcelain` clean before the base worktree was removed); `ps -Ao` once to diagnose load (process metadata, no repository files read); `git` commands for worktree/branch/merge/ref cleanup (no `git grep`, no `checkout --`, no `restore`, no `stash`, no force push, no `branch -D`); one `webfetch` to the public SonarCloud API to read issue messages (no repository secret read).
- No restarts, killed sub-agents or re-dispatches; three self-review sub-agent rounds completed.
- Surface delta (files beyond the spec's declared Expected Surface, all explained): `pm-core/src/test/java/de/planmarshall/core/config/ProjectConfigurationSchemaParityTest.java` (D1(e) tests), `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubCiOperationsTest.java` (D2 close tests), `CodeScanningAlert.java` (Javadoc wording), `CiProvider.java` (close Javadoc), `pm-providers/pm-provider-gitlab/doc/developer/provider-gitlab.adoc` (close/cut wording), `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc` (R05 required correction of dismissal/base-ref statement), `doc/Traceability.adoc` existing link line updated for the 015 renumber; `pm-provider-github/README.adoc` and `GitHubOperation.java` were declared but intentionally unchanged because already correct on `main`.
- Verification environment caveats: local full `module-tests` at `b430f9b4e` timed out at 1565 s in slow `pm-runtime` tests with 17,768 passed/0 failed (`maven-2026-12-18-163940.log`); local `verify` at `b430f9b4e` timed out at 2400 s (`170604.log`) and at `d4bc2a035` failed one unrelated `pm-core` concurrency test `StoreSnapshotTest.readBesideTheFirstWrite` by 60 s timeout under parallel-session load (`190908.log`); remote CI Maven Build on final head `f684e8244` is green (both matrix jobs) and covers full build; local `verify -Pcoverage` at `52788fd08` passed 19,782 tests with 0 failures and failed only untouched `pm-runtime` jacoco branch ratio 0.79 (`155508.log`).

## 8. Build server

- Setup preflight: `disabled` (project not registered; `registered: false`) — no daemon probe; `resolve` also reported `build_server: disabled`. No `runtime_stamp_reason` was returned.
- Per-mechanism counts: `daemon_longpoll: 0`; `in_process_fallback: all local builds` (every build result line showed `requested=auto resolved=in_process reason=disabled mechanism=in_process_fallback`, including scoped tests, full coverage verify, and timed-out local full builds). Fallbacks/retries: `disabled` reason for every local build; no `launch-fault-retry`; `build-routing` reported `executor_in_worktree: present`, `execution_mode: auto`. No `killed` daemon job; local timeouts were client-side timeout kills of in-process Maven runs. CI remote builds are recorded in section 4.

## 9. Residue

- **D5 Done-when coverage clause not met as written:** local `verify -Pcoverage` fails on the untouched `pm-runtime` module's pre-existing branch ratio (0.79 < 0.80); touched modules pass, Sonar new-code coverage 86.9% and quality gate OK, and full test suite green. No code change for `pm-runtime` was made.
- **Owed outside (`plan-marshall/plan-marshall-mcp`):** token minting for installation tokens carrying `checks: read` and `statuses: read` (and code-scanning permissions), registration of `github-code-scanning` and the `transmit()` call, recorded live GitHub response per recorded assumption (instances list ordering, analyses `ref=<sha>`, `405` body, rollup states, per-check `isRequired` flag); watch L3-1 of PLAN-PV-16 retires except the recorded live `isRequired` response owed there.
- **Deferred review observations:** Finalize currency check reusing a code-scanning verdict after branch retarget (fresh analysis on target change); branch-rules hard failure coupling with `prObserve` (decoupling would change the public observation contract); previous-page read failure recovery on close retry (fail-closed retained); ADR 005/007 filenames still carry the old first-instance slugs while in-file titles and decisions are amended in place; `pm-provider-gitlab/README.adoc` pre-existing stale "no ADRs" note (out of scope).
- **Incidental:** `review_body_findings_total: 0` from `review-gate` while the CodeRabbit review prose contained architecture observations; those are recorded with disposition reasons in section 4. Base branch merged at `d4bc2a035`; PR merged at `c970a2b8115b1fcc2c625e91900faa59ca2042ac`; branch and worktrees removed; main checkout updated to `c970a2b8`.
