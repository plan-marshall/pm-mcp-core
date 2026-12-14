envelope_version=1
sender_type=plan
sender_id=rb-pv-07-granted-provider-reads
epic=pm-mcp-core-providers
kind=landing
created=2026-12-14T01:50:11Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-07-granted-provider-reads
epic=pm-mcp-core-providers
pr=#911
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
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: revision **s2** (2026-12-11), rules R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R18, R19,
R20, R24. The plan's First Instruction (read `standing-rules.md` before the spec, say so with its revision, carry the
revision and rule ids into the landing) is met: the rules were read at the start and are cited here.

# PLAN-PV-07 landing — the four granted provider reads

## Deliverables

One line per Done-when; `order` is exactly `test-first`, `mutation-after` or `none` as §1 defines it. The failing run of
every "fails at `5e1cef34`" clause is the committed fix reverted in a detached base worktree at that commit — the
`mutation-after` order — and the PR body's **Test evidence** section is where a later reader checks it once the branch
is gone.

- **D1 — the completeness type, the credential narrowing, `ci.org-repos` and `ci.labels`: met.** Tests
  `ReadCompletenessTest`, `CiOperationListTest.grantedReadsAreBuilt`, `CiOperationConformanceTest.grantedReadsAreBuiltAndNamed`,
  `InstallationTokensTest.mintsAnOrganisationToken`, `InstallationTokensTest.mintsAGrantedSingleRepositoryToken`,
  `GitHubCiProviderTest.orgReposPageCap`, `orgReposComplete`, `orgReposOutsideTheInstallation`, `orgReposNotVisible`,
  `orgReposWithoutTheTotal`, `orgReposRateLimitedProbe`, `orgReposRefusesARepositoryTarget`, `orgReposRefusesAGroupPath`,
  `labelsReadsTheList`, `rateLimitedReadCarriesResetAt`, `anotherOriginIsRefused`, `labelsRefusesAnOrganisationTarget`,
  `GitHubOperationTest.mapsOperations`, `GitLabCiProviderTest.orgReposReadsGroupProjects`, `orgReposNotVisible`,
  `labelsReadsTheList`. `order: mutation-after`. Failing run: `5e1cef34`, output
  `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-ci/maven-2026-12-13-224031.log`
  (`ReadCompletenessTest.java:[38,56] Package CheckRuns.Completeness ist nicht vorhanden`) and
  `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-github/maven-2026-12-13-224121.log`
  (`GitHubCiProviderTest.java:[39,35] Symbol nicht gefunden`). Commit `edca2541`, corrections `ef21f1b9`, `9458f8c1`,
  `2c17a123`, `cb0a22d8`, `6fb99085`, `2d1b0592`, `14d99ec3`, `bda19520`.
  The progress note's decision (D1(a)/(b)): PLAN-PV-04's `CheckRuns.Completeness` **was reused and generalised in
  place** (`PAGE_CAP`, `PROVIDER_RESULT_CAP`, `NOT_VISIBLE` beside `COMPLETE`/`INCOMPLETE`, `complete()` as the one
  accessor); `PullRequest.PathCompleteness` untouched; no third completeness type. A granted organisation read gets its
  token through `InstallationTokens.organisationToken`, whose mint carries no `repositories` member.
- **D2 — `ci.code-search`: met.** Tests `GitHubCiProviderTest.codeSearchIncompleteResults`, `codeSearchComplete`,
  `codeSearchPageCap`, `codeSearchAcceptsQualifierLikeText`, `codeSearchRefusesAForeignQualifier`,
  `codeSearchRefusesARepositoryTarget`; `GitLabCiProviderTest.codeSearchReadsTheMatches`, `codeSearchUnavailable`,
  `codeSearchPageCap`, `codeSearchRefusesARepositoryTarget`, `codeSearchRefusesAForeignQualifier`,
  `codeSearchAuthFailure`, `codeSearchUnresolvedProject`, `codeSearchFailure`, `codeSearchMalformedPage`.
  `order: mutation-after`. Failing run: `5e1cef34`, output `.../pm-provider-github/maven-2026-12-13-224121.log` and
  `.../pm-provider-gitlab/maven-2026-12-13-224143.log` (`GitLabCiProviderTest.java:[48,35] Symbol nicht gefunden`).
- **D3 — `ci.repo-file` and the watch item's remainder: met.** Tests `GitHubCiProviderTest.repoFileReadsOneFile`,
  `repoFileRefusesADirectory`, `repoFileRefusesASymbolicLink`, `repoFileRefusesASubmodule`, `repoFileMissingAtRef`,
  `repoFileOversized`, `repoFileRefusesTraversal`; `GitLabCiProviderTest.repoFileReadsOneFile`,
  `repoFileRefusesADirectory`, `repoFileRefusesASymbolicLink`, `repoFileRefusesASubmodule`, `repoFileRefNotFound`,
  `repoFileOversized`, `repoFileRefusesTraversal`, `repoFileCutListing`, `repoFileRefusesAChangedEntry`,
  `repoFileWithoutMode`, `repoFileWithoutIdentity`, `repoFileBadContent`, `repoFileRefusesABlankPath`. `order:
  mutation-after`, same two failing outputs. `PM-WATCH-CLI-31` is rewritten to its grant half (PLAN-CL-69 has not
  landed); `doc/Traceability.adoc` records PM-EXEC-5 and PM-SEC-2 for the four reads.
- **Re-read at the head of `main`: met.** The branch is based on `2112f936`, a descendant of the staging read
  `5e1cef34`; main moved four times during the run (`0a7eacaa`, `f797d858`, and the merge candidates) and was merged
  twice (`97a5c28f`, `01a4e1af`); nothing that landed settled or contradicted a premise of the spec.
- **No claim that outruns the evidence: met, with the assumptions named.** Recorded as assumptions in ADR
  `provider-ci/023` § "What each forge reports of its own coverage" and in the two guides: GitHub's `Link` paging and
  `incomplete_results` flag; GitHub's `total_private_repos` being an owner's field, so the organisation-coverage
  comparison covers the public population and a private repository outside the installation is reported by no field
  the credential can read; GitLab reporting no group-wide project total, so a project hidden inside a visible group is
  not detectable; and a forge that hands out a symbolic link's target under another type being indistinguishable from a
  file. The grant refusal (`grant_missing`) is not tested here and is reported as PLAN-CL-69's, as the spec requires.
- **Build: met.** `verify -Ppre-commit` green and `verify -Pcoverage` green on the four touched modules at `01a4e1af`
  (909 tests); the full reactor `verify -Ppre-commit` green at `01a4e1af` (17,095 tests) before the final merge;
  per-module `test -pl` runs at every pushed head. The pre-commit rewrites were reviewed and committed in
  `edca2541`/`9458f8c1`; `verify -Pcoverage` at `14d99ec3`-lineage heads (new coverage 84.8 %, duplication 1.3 %).
- **Sonar: met.** The open-finding read at the merge head `01a4e1af` is `0` confirmed, the quality gate is `ok`; the
  six findings of the first analysis, the two of the second and the one of the third were each fixed in a pushed
  commit (`9458f8c1`, `14d99ec3`, `bda19520`).

## Personas and skills

- Persona: `implementer` (the spec's `Persona:` line for all three deliverables), applied with the implementer persona
  skill; `persona-code-reviewer` for the three self-review rounds and for triaging every review comment.
- Domain skills (the spec's `Skills:` lines, the same eight per deliverable): `pm-dev-java:java-core`,
  `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `pm-dev-java-cui:cui-testing`, `cui-http`,
  `cui-http-testing`. They were loaded as standards; the spec's R20 list names them.
- `skills added: none` — no deliverable touched a module the Expected Surface did not name. Surface deltas (R19,
  undeclared but real): `pm-provider-http/.../HttpClient.java` (one public method, the per-request headers the search's
  media type needs) and `pm-provider-ci/src/test/.../CiOperationValuesTest.java` (the value types' invariants);
  the new types `CodeSearch`, `OrganisationRepositories`, `RepositoryLabels` are implied by the text.

## Hypotheses

- "GitHub's organisation repository list pages by `Link` and its code search reports `incomplete_results`; GitLab's
  group projects list pages by `Link` and its group blob search needs advanced search on some instances" —
  **confirmed** by the recorded responses the tests prime and by the implementation's classification
  (`GitHubClient.organisationRepositories`, `GitHubClient.codeSearch`, `GitLabClient.groupProjects`,
  `GitLabClient.groupCodeSearch`); the unavailable group search is the `4xx` the guide names.
- "The contents read of GitHub and the file read of GitLab return a file up to a size inline and an indication beyond
  it" — **confirmed** for GitHub (`encoding: none` above the one-megabyte limit, `GitHubClient.repositoryFile`) and for
  GitLab (`encoding` other than `base64`, `GitLabClient.repositoryFile`).
- The spec's `OBSERVED` claims were re-read: `CiProvider` had no operation of the four at the branch base
  (`CiProvider.java:64-293`), `InstallationTokens.mint` sent `repositories: [one]` (`InstallationTokens.java:132-136`),
  `Result` carried `complete` and `RATE_LIMITED`'s `resetAt` (`Result.java:24-58`).

## Findings

- **Self-review round 1** (`persona-code-reviewer`, adversarial lenses): 1 major on the trace block's placement under
  `PM-IMPL-1` with a stale `PM-EXEC-5` sentence, 5 further majors (the GitLab tree read not paged, the GitHub search
  qualifier left to the caller, the organisation-coverage gap, the GitLab `4xx` mapping conflating auth and scope, the
  missing GitHub refusal tests) and 13 minors — all fixed in `ef21f1b9` (the documentation gap and the control test in
  `2c17a123`).
- **Self-review round 2**: 1 major (the coverage probe failing open and its private-count premise) and 8 minors — fixed
  in `9458f8c1` (premise and fail-closed rule in the ADR/guides in `2c17a123`).
- **Self-review round 3**: 2 open items (O-1 the fail-closed rule and premise in ADR/guides, O-2 the accepting control of
  the qualifier refusal) — both fixed in `2c17a123`; the round limit (3) prevented a fourth dispatch, so the state is
  reported `budget-exhausted`, with those two closed by the run's own reading and the green run at `2c17a123` rather
  than by a further round.
- **CodeRabbit round 1** (6 threads): the rate limit of the totals read, the private-count premise, the GitHub symlink
  typed as a file, the labels permission, the GitLab partial group and the branch-change bypass — the rate limit, the
  labels permission and the branch-change bypass were fixed in `6fb99085`; the private-count premise and the GitLab
  partial group were answered with a stated reason (the specification's `not_visible` bound is "where the provider
  reports them", and the limitation is recorded in ADR 023); the GitHub symlink finding was answered with a stated
  reason (no field of the response identifies it) and the reviewer marked the thread resolved. Every thread was
  replied to and resolved.
- **CodeRabbit round 2** (11 threads): all minor — the ADR's rate-limit clause, `Result.complete` on a capped label
  read, the search answer's member validation, `SearchHit`'s builder, the parameterized path refusals, the generated
  payload values (three findings), the GitLab qualifier refusal, the derived permission cases and the repeated GitHub
  symlink finding — all fixed in `2d1b0592` except the symlink one, answered with the same stated reason. Every thread
  was replied to and resolved; `review-gate` reports 0 unresolved threads and 0 body findings.
- **Sonar**: 6 code smells at `ef21f1b9`, 2 at `97a5c28f` and 1 at `2d1b0592`, each fixed in `9458f8c1`, `14d99ec3` and
  `bda19520`; the merge head's read is 0.
- **CI**: one flaky failure at `01a4e1af` — `build (27)` failed on `pm-runtime`'s `GeneratedBuilderContractTest` over
  `PartAnswer`, a module and a test this plan does not touch, while main's own run at `f797d858` and this plan's local
  full `verify -Ppre-commit` were green; the run was re-run and turned green.

## Reviewers

| Reviewer | Required | Result | Head reviewed | Trigger and wait history |
|---|---|---|---|---|
| coderabbit | yes (`quota_limited`, `review_complete_after_handling`) | reviewed twice, then refused for its own rate limit | `9458f8c1`, `14d99ec3` (marker `final_review_risk_coverage` `kind=reviewed` on both) | triggered at `8ca5f58a`-lineage heads five times; two full reviews arrived, the later ones came back as its "Review limit reached" notice; left out after `14d99ec3` by `review_complete_after_handling` with all its findings handled |
| sourcery | no (`optional_bots`) | refused | — | triggered once; it answered that its monthly allowance (10,000 reviewed lines) is spent and reviews resume 2026-12-21 |

Standing review authorization: coderabbit is `quota_limited` **and** `review_complete_after_handling`; its review of
`14d99ec3` is qualifying, every finding of it and of the earlier review is fixed or answered, both rounds were
re-triggered once after the last push, and every other condition held on the current head.

## Operator questions

None asked. The run needed no decision the lane reserves for the operator: no rule was bent, no reviewer was skipped,
and the merge gates cleared on the recorded evidence. Two review findings were answered rather than fixed with a stated
reason, as the lane permits; neither was escalated because the reviewer itself withdrew the first and accepted the
second as the recorded limitation.

## Rule check

- `guard: none on this harness (unenforced)` — the resolve result reports no tool-call guard for OpenCode, so this run's
  rule adherence is the run's own report, not a guard log.
- **One rule break, corrected:** the first implementation edits landed in the main checkout instead of the worktree.
  They were copied into the worktree byte for byte, the main checkout was restored to its clean HEAD state with a
  reverse patch (`git apply -R` of the worktree diff, no `checkout`/`restore`), and `git status --porcelain` in the main
  checkout was verified empty before any further work. Every later edit, commit and push targeted the worktree only.
- Every build went through the resolved `build` commands; no `gh`, `glab`, `mvn` or test binary was called directly; the
  two direct `git` calls (`worktree remove`, `merge`) are the lane's own cleanup and merge steps.
- Every `ci` action went through `plan-marshall:tools-integration-ci:ci`; the Sonar reads through the sonar provider and
  `sonar_rest`.
- Two direct HTTP reads of the SonarCloud public API (issue list, duplication map, gate status) were used to see a
  finding's message and duplication locations; the project is public and no credential was sent.
- The spec read: `spec_source: ledger_worktree`, no `spec_differ` marker (the two copies agreed).
- The `executor-skew` verdict: `match` (executor 0.1.2266, lane 0.1.2266) — read before `resolve`, recorded here.
- Mailbox: `mailbox_state: no_mailbox`, `delivery_state: never_delivered`, `count: 0` at all three reads — nothing was
  delivered to this plan, which is what the inbox reported rather than an unreadable mailbox.
- One CI re-run (`ci checks rerun` on run 49189026369) after a flake in a module this plan does not touch; recorded
  above. No sub-agent was killed; three self-review sub-agents ran, the third dispatched with a fresh context after a
  tool-argument error on the follow-up form.

## Build server

- Setup preflight: `disabled` — the project is not registered, so no daemon probe was made and every build ran
  in-process.
- Builds by mechanism: `in_process_fallback: 24` (compile 1, module test runs 5, pre-commit gates 7, coverage gates 5,
  the full reactor `verify -Ppre-commit` 1, the base-sha runs 3, the failing CI reproduction 1, the single-module
  attempts 1). No build was submitted to a daemon; no fallback and no launch-fault retry occurred.
- No `killed` job.
- `runtime_stamp_reason`: none carried; `plugin_version` resolved as `unknown`.

## Residue

- PLAN-CL-69 owns the grant record, its three stores, the check that refuses an access without a grant and the hold
  `grant_missing`; `PM-WATCH-CLI-31` keeps that half with the provider half marked built. The assembly
  (`plan-marshall-mcp`) wires the grant check in front of the four reads and chooses `LABELS_READ` for `ci.labels`.
- PLAN-PV-08 owes the Forgejo mappings of the four reads; until then they answer the closed `unsupported`.
- The two recorded limitations (GitHub's `type: file` for a symlink, GitLab's invisible projects inside a visible group)
  are documented assumptions, not defects this plan could close.
- The pre-existing `Result.complete`/value-completeness duplication (`Result.ok(value)` sets `complete: true` beside a
  `PAGE_CAP` value) remains for the check read and the three reads that are not paged; it was not introduced here and
  is not changed by this plan.
