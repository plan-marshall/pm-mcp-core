envelope_version=1
sender_type=plan
sender_id=rb-pv-16-github-refusal-reading
epic=pm-mcp-core-providers
kind=landing
created=2026-12-16T19:12:58Z

guard: none on this harness (unenforced)

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-16-github-refusal-reading
epic=pm-mcp-core-providers
pr=#1003
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

## Deliverables

Standing rules read: s3, R02 R03 R04 R05 R06 R07 R08 R10 R11 R12 R18 R19 R20 R22 R24. All evidence is also in PR #1003's **Test evidence** section.

- **D1 — A moved head on a GitHub enqueue is read from the head, not from a guessed phrase: met.**
  - `GitHubCiProviderTest.enqueueObservationReportsAnotherHead`: order `test-first`; failing at base `c49620c4c` with output identifier `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-github/maven-2026-12-16-120305.log`; commit `1cc48ea6`.
  - Green-at-base controls (`enqueueObservationReportsExpectedHead`, `enqueueHeadMoved`, `enqueueFailedFollowUpReadIsUnknown`): order `none`; hold at `c49620c4c` in the same base log; request counts 3, 2, 3.
  - Unchanged `409` merge path: `merge409WithoutMarkerIsHeadMoved`, order `mutation-after`; mutation `status == 409` -> `status == 499` failed the test at `f84041d2` in `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-github/maven-2026-12-16-125335.log`, mutation reverted.
  - Docs: ADR `provider-ci/017` and `provider-github.adoc` amended; commit `1cc48ea6`.
- **D2 — The ambiguous GitHub `405` is classified from the forge's state, not from the wording of its body: met.**
  - `GitHubCiProviderTest.mergeBlockedRefusalFromObservationMembers` cases `[1]-[5]` (REVIEW_REQUIRED, PENDING, EXPECTED, FAILURE, ERROR): order `test-first`; failing at base `c49620c4c` in `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-github/maven-2026-12-16-120305.log`; commit `8a9fa22c`.
  - `BLOCKED` with neither and `NONE, SUCCESS` hold at base in the same log; `observesWithRefusalMembersPresent` holds at base in the same log; base `GitHubClientTest` holds in `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-github/maven-2026-12-16-120414.log` (order `none` for these green-at-base controls). `mergeMissingMergeStateStatusIsUnknown` and `observesWithMissingMergeStateStatus` are green at head, order `none`.
  - Docs: ADR `provider-ci/017` amended, new Adr `provider-github/002`, `provider-github.adoc`, `provider-ci.adoc`, `doc/Traceability.adoc`; commit `8a9fa22c`.
  - Review-driven permission fix `ec2a82a7`: `GitHubOperation.PULL_REQUEST_READ` now carries `checks: read` and `statuses: read`; `GitHubOperationTest` pins it; ADR 002 and guide state it.
- **D3 — A GitLab `422` refusal is classified from the merge request, not assumed to be a conflict: met.**
  - `GitLabCiProviderTest.merge422CannotBeMergedFromDetailedMergeStatus` (`ci_must_pass` -> `checks_failed`, `conflict` -> `conflict`, `need_rebase` -> `behind`, one follow-up read counted) and `merge422FailedFollowUpReadIsUnknown`: order `test-first`; failing at base `c49620c4c` in `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-gitlab/maven-2026-12-16-120356.log`; `MergeRefusalTest.walksTheTable` fails at base in `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-ci/maven-2026-12-16-120346.log`; commit `08e0b257`.
  - Table-walk `walksRefusalTable` holds at `c49620c4c`; proved by named mutation `GITLAB 406 conflict` row status `406` -> `407`, failing `walksRefusalTable[4]` in `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-gitlab/maven-2026-12-16-120235.log`, mutation reverted.
  - Final Done-when met by the three status tests and the failed-read test above.
  - Docs: ADR `provider-ci/017`, `provider-ci.adoc`, `provider-gitlab.adoc`, `doc/Traceability.adoc`; commit `08e0b257`.
- **Per-pushed-head test runs:** scoped `module-tests` green at `08e0b257` (`.../maven-2026-12-16-115249.log`), `f84041d2` (`.../maven-2026-12-16-124937.log`), `ec2a82a7` (`.../pm-provider-github/maven-2026-12-16-183735.log`); `test-compile` green at `7b7c77f8` (`maven-2026-12-16-134936.log`), `5de7d38d` (`maven-2026-12-16-134936.log`), `ec2a82a7` (`maven-2026-12-16-190225.log`); quality-gate `verify` green at `f84041d2` (`maven-2026-12-16-125408.log`), `7b7c77f8` (`maven-2026-12-16-133131.log`), `5de7d38d` (`maven-2026-12-16-171425.log`, 18839 tests), `ec2a82a7` (`maven-2026-12-16-184810.log`, 18839 tests). Whole-reactor `module-tests` package at `08e0b257` hit the learned 906 s bound after 17461 passed / 0 failed (`maven-2026-12-16-120449.log`), recorded; split form green. CI green at `ec2a82a7` (run `49874360217`: build 25/27, integration-tests, SonarCloud).

## Personas and skills

- Persona `implementer` (`plan-marshall:persona-implementer`) applied to production code, tests and docs for all three deliverables; `persona-code-reviewer` applied to every self-review round and to PR comment triage.
- Read R20 skills: `pm-dev-java:java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `pm-dev-java-cui:cui-http`, `cui-http-testing`, `cui-testing`, `pm-documents:ref-asciidoc` (SKILL.md and core standards).
- Declared per deliverable: D1 java-core, java-null-safety, javadoc, junit-core, cui-http, cui-http-testing, cui-testing; D2 same plus java-lombok; D3 java-core, javadoc, junit-core, cui-http-testing, cui-testing, pm-documents:ref-asciidoc. No skills added for surface drift; the operator-authorised out-of-scope `pm-runtime` test fix and `GitHubOperation` permission fix used the already-loaded java-core/junit-core/javadoc standards.

## Hypotheses

- **HYPOTHESIS (D2): GraphQL `PullRequest.reviewDecision` and head `statusCheckRollup { state }` exist and are readable with the credential the observation already uses.** Fields exist as read (confirmed against GitHub's GraphQL reference; values `REVIEW_REQUIRED`/`APPROVED`/`CHANGES_REQUESTED` and `PENDING`/`EXPECTED`/`SUCCESS`/`FAILURE`/`ERROR`). Readability with `PULL_REQUEST_READ` was **refuted** by CodeRabbit and GitHub docs: `statusCheckRollup` requires `checks: read` (and commit statuses read). Operator selected adding `checks: read` and `statuses: read` to `PULL_REQUEST_READ` (commit `ec2a82a7`); the App permission list already names both. No live forge read was available (unverifiable live).
- **HYPOTHESIS (D2): a `BLOCKED` state with pending checks carries rollup `PENDING`/`EXPECTED`, and with missing review carries `REVIEW_REQUIRED`.** Not verified against a live read; implemented as the spec's mapping; a missing field reads as absent/`blocked`, never a guessed class.
- **HYPOTHESIS (D1): no recorded GraphQL enqueue refusal exists.** Confirmed by repository search: only test fixtures and documentation mention the markers; no recorded GraphQL enqueue refusal resource exists. Markers remain assumptions of the fast path.
- **HYPOTHESIS (D3): GitLab answers `422` for non-conflict merge failures.** Confirmed against GitLab's public merge-request API page (`422` "Branch cannot be merged: the merge request failed to merge"; `409` "SHA does not match HEAD of source branch") and the existing `422` follow-up test; no recorded `422` body exists in the repository.

## Findings

- Self-review round 1: F1 stale ADR 017 status-set invariant, F2 stale `MergeRefusal` Javadoc, F3 stale `provider-ci.adoc` invariant, F4 duplicate GitLab 422 rule, F5 missing `mergeStateStatus` tests, F6 409 test isolation, F8 imprecise status labels — all fixed in `f84041d2`; F7 pre-existing test assertion changes accepted as spec-required. F6 proved by mutation (`409` -> `499`) log `maven-2026-12-16-125335.log`.
- Self-review round 2: F1-F8 verified resolved; **no open findings**; self-review clear.
- CodeRabbit review (7b7c77f8, 16:49): 2 inline threads — ADR table-walk wording and GitLab moved-head exception wording — fixed in `0ac3f32b`, replied and resolved; unclassified body finding (architecture observations) dispositioned with stated reason per spec; details below.
- CodeRabbit review (719fa72, 18:12): outside-diff Major `statusCheckRollup` needs `checks: read` — fixed in `ec2a82a7` by adding `checks: read`/`statuses: read` to `PULL_REQUEST_READ` (operator-selected); 2 architecture minor observations (GitHub `BLOCKED` rollup -> `checks_failed` without required-check identity; GitLab `422` follow-up without head comparison) accepted as the classifications spec D2(b)/D3 require and dispositioned with that stated reason.
- Sonar: 1 confirmed issue `java:S1192` (`GitHubClient.java:580` duplicate `NODES` literal) at `f84041d2` — fixed in `7b7c77f8`; 0 open new-code issues at `ec2a82a7`; quality gate OK.
- Sourcery: refused on monthly free open-source quota (optional reviewer, does not gate).
- PR body: updated with out-of-scope fixes and review handling; no attribution footer.

## Reviewers

- **coderabbit (required, quota_limited=true, review_complete_after_handling=true):** triggered `@coderabbitai review` 13:11 on `f84041d2`; refused 13:31 (review limit reached; notice said 10 min). Waited 90 min per §6 step 7 (retrigger not before 15:01:35Z); retriggered 15:02, refused 15:03 (notice 6 min); waited 90 min (not before 16:33:55Z); posted escalated `@coderabbitai full review` 16:35 (first/no prior review); reviewed at 16:49 on `7b7c77f8` (formal COMMENTED review with marker `kind=reviewed`, `coveredCommitId=7b7c77f854adefa8f9ecbb4143766eecff09bcc7`). Auto-reviewed `719fa72` at 18:12 (COMMENTED, marker `coveredCommitId=719fa72...`, kind=reviewed). Every finding handled: 2 inline threads replied and resolved; body findings dispositioned (total 1 handled 1); `review_complete_after_handling` with qualifying review on record means later heads raise no re-trigger obligation; `review-gate` with `--required-reviewer coderabbit` returned `merge_allowed: true`, `all_handled`.
- **sourcery (optional, quota_limited=true):** triggered 13:12; refused 13:12 on monthly quota (next available 2027-01-01 per notice); optional, no gating.

## Operator questions

1. Asked how to proceed when CI on head `0ac3f32b` failed in `pm-runtime` `OutboundCallsArchTest.specificationNamesEveryListedClass` because `origin/main` commit `de92c42ba` removed corpus-fetch names from the spec while the classes remain (outside this plan's scope). Options: Hold and retry after main fix / Stop and report blocked / Authorize out-of-scope fix in this PR. Selected: **Authorize out-of-scope fix in this PR**. Applied `5de7d38d` (pending-removal set in `OutboundCallsArchTest`).
2. Asked how to address CodeRabbit's Major finding that `statusCheckRollup` requires `checks: read` while `PULL_REQUEST_READ` lacked it. Options: Add checks/statuses read to `PULL_REQUEST_READ` / Re-scope D2 to reviewDecision only / Stop and report blocked. Selected: **Add checks/statuses read to `PULL_REQUEST_READ`**. Applied `ec2a82a7`.
No free-text operator messages and no other question-tool calls.

## Rule check

- **guard: none on this harness (unenforced)**. No guard log line is claimed; the rule check self-reports this run's actions.
- `executor-skew`: verdict `match` (executor `0.1.2266`, lane `0.1.2266`), not `not_applicable`. `spec_source: ledger_worktree`; no `spec_differ` marker. Spec read from `.plan/local/worktrees/_orchestrator/...`.
- Self-reported shell file operations (harness has no guard): `ls -la .plan/orchestrator/pm-mcp-core-providers` and `ls` of the landings directory (exploratory reads early in setup), `mkdir -p .plan/temp/base-orig/...`, `cp` of the three pre-existing test files to `.plan/temp/base-orig/`, `cp` of the committed test files into the base worktree, `cp` of the backups back, `rm -f` of the base owner marker, `cp` of the PR body temp file. These were temp/base-evidence file operations; the base worktree was restored and removed with `git worktree remove` (clean status; `cleanup_owed=false`).
- Subagents: 2 self-review rounds dispatched to one `general` sub-agent (session `ses_d8123e071ffeHA80gmmCDq6f4X`); round 2 followed up the same session; no killed sub-agent. No server restarts; no model switch (model `deepseek-v4.1-flash/high` throughout).
- Retries/retained constraints: whole-reactor `module-tests` package at `08e0b257` hit the learned 906 s bound (17461 passed, 0 failed) — recorded, not re-submitted; split form + quality-gate `verify` green. Head `5de7d38d` runner job `153629876836` hung >2600 s; retriggered with an empty commit `719fa72` (tree identical) and CI green. Local `verify` at `ec2a82a7` first failed the pre-existing flaky `pm-core` `CoverageItemTest.freezesTheMissedMethods` (`Generators.nonEmptyStrings()` can be blank) in `maven-2026-12-16-183854.log`; retry green in `maven-2026-12-16-184810.log`. A scoped mutation trial hit pre-existing `pm-core` `BuildLogBoundsTest` timeouts in `maven-2026-12-16-115625.log`, not our modules.
- Pre-existing test assertions changed by this run (disclosed): `MergeRefusalTest.walksTheTable` GitLab status set narrowed to `{400,405,406}`; `GitLabCiProviderTest.refusalSetMatchesTheTable` exempts `422` (follow-up read alone); `GitHubCiProviderTest.enqueueNotMergeable` observation head matched to expected head; `enqueueHeadMoved` message reworded; `GitHubClientTest.readsObservation` extended with new members. None removed or relaxed an assertion unrelated to the spec.

## Build server

- Setup preflight: `disabled` (project not registered; no daemon probe). Resolve carried `build_server: disabled`.
- Builds: `in_process_fallback`: 27, `daemon_longpoll`: 0. Every build resolved in-process with `reason=disabled` (`[BUILD-SERVER] resolved build requested=auto, resolved=in_process, reason=disabled, mechanism=in_process_fallback, serialization=directory-only`).
- Fallbacks/retries per build: every build lacked a daemon because the project is not enrolled (not a degradation); one whole-reactor `module-tests` hit the learned 906 s timeout bound (`maven-2026-12-16-120449.log`) and the split form continued; one flaky `pm-core` test failed local verify once (`maven-2026-12-16-183854.log`) then passed; one base-evidence scoped mutation trial hit flaky `pm-core` `BuildLogBoundsTest` (`maven-2026-12-16-115625.log`). No killed job.
- Runtime stamp from the landing-time resolve: `harness=opencode`, `model=deepseek-v4.1-flash/high`, `effort=high`, `plugin_version=unknown` (no `runtime_stamp_reason` field returned; `plugin_version` is `unknown` in both resolves), `executor_version=0.1.2266`.

## Residue

- Out-of-scope edits authorised by the operator: `OutboundCallsArchTest` pending-removal handling for `HuggingFaceSourceRepository`/`LfsBatchClient` (`5de7d38d`, to be removed by `doc/plans/corpus-import-out-of-the-release.adoc`); `PULL_REQUEST_READ` now requests `checks: read` and `statuses: read` (`ec2a82a7`). Token credentials without Checks/Commit statuses read will fail the observation's `statusCheckRollup`; App installations already carry both per the specification's App permission list.
- Pre-existing flaky tests observed on `origin/main`: `pm-core` `CoverageItemTest.freezesTheMissedMethods` and `BuildLogBoundsTest` (environment/timing), not touched by this plan.
- Sourcery refused on monthly quota (optional reviewer).
- Mailbox three reads all reported `mailbox_state: no_mailbox` / `never_delivered`, count 0 — recorded as unable to look, not as an empty delivered mailbox; no delivered items to disposition.
- `cleanup_owed=false`; base worktree removed (`git worktree remove`, clean status); feature branch ref pruned locally and remotely; main checkout switched and pulled to merge commit `446ae469e56eb1311cf17fcb646150bf91c6b77f`.
