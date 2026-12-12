# Landing Analysis: PLAN-PV-02 — The closed list of the CI operations and the pull-request observation

epic: pm-mcp-core-providers
workstream: WS-02
pr: #858 (https://github.com/plan-marshall/pm-mcp-core/pull/858), merged at `08aaecb8a1cbb96cbd6e1591a7f97068ae6f0a30`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-02-ci-operation-list-and-pr-observe-001.md`, after verifying its claims against git, the PR and the
> merged tree. The message is a lead, not a fact.

## Deliverable Fidelity vs Spec

Corroborated: PR #858 reads `merged` through `ci pr view` with the merge commit above; the squash commit has ONE
parent and 32 files (+2430/-103). The lane is `runbook`, so the evidence set is the inbox payload (progress file and
guard log were not opened; the harness reports `guard: none`).

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the closed list, with its guard | shipped-as-specified (guard weaker than its text, see L2-3) | `CiOperationListTest.java` (+261), `provider-ci.adoc` list section, `doc/plans/ci-contract-finalize-operations.adoc`, `doc/plans/README.adoc` |
| D2 `ci.pr-observe`, contract and GitHub, with `author` | shipped-as-specified | `PullRequestObservation.java` (+105), `GitHubCiProvider.java`, `GitHubClient.java`, `pull-request-observation.graphql`, ADRs 013-015 |
| D3 GitLab with the shared table | shipped-as-specified | `GitLabCiProvider.java`, `GitLabClient.java`, `PullRequestObservationRows.java` (+97), ADR 005 amended, PM-WF-13 block in `doc/Traceability.adoc` |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface) — reason: every full-ship landing gets its own leaf.
- **Verdict:** layer 1 findings (2); layer 2 findings (5); layer 3 findings (2 major, 4 minor) plus points not shown by reading.
- The orchestrator re-read at their lines in the merged tree (`git show 08aaecb8:<path>`): `GitHubCiProvider.queueState` (`:290-301`), `GitLabCiProvider.queueState` (`:245-258`) and `GitLabCiProvider.behindOf` (`:262-272`), and the claim that the merge diff holds no `pm-core` change (`git diff 08aaecb8^1 08aaecb8 -- pm-core pm-workflow pm-runtime` is empty, one parent). The `PullRequestTest` (+15), `PullRequestFixtureGeneratorTest` (+4) and ADR 012 (+7) edits appear in the merge stat. Every other point below is carried as reported by the leaf and NOT re-read by the orchestrator: unverified leads until `cleanup` or the fix plan re-reads them.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The spec premise "ejected is unobservable on GitHub" leaves the Merge Outcome Mapping ambiguous: the row `open or closed, ejected -> dequeued` can never fire on GitHub, and the last row ("Observation failed (unobservable ...)") reads either as the `queue_state` value or as a failed read. Read as the value, every GitHub ejection and every queue-merged PR lands in "plan not archived". A gap to settle in PLAN-CL-54/55, not a defect of this PR. | checked (leaf; not re-read) | refutes | `doc/specification/store-schemas/02-workflow-state-store.adoc:74-124` |
| L1-2 | The Expected Surface omits the three files that the required `PullRequest.author` component forces: `PullRequestTest`, `PullRequestFixtureGeneratorTest`, ADR `provider-ci/012`. | checked (re-read in the merge stat) | refutes | `PLAN-PV-02` spec, `## Expected Surface` |

**Layer 1 verdict:** findings — 2. No claim of the spec is persisted as a corpus verdict: L1-1 names a specification document and L1-2 an Expected Surface line, neither a claim of a staged spec of this epic.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|----------------------------------|---------|
| D1 | `CiOperationListTest.java:69,75` | five negative controls | L2-3: the guard checks a citation only by the regex `\.adoc:\d+`, not the file, line or owner cell | checked (leaf) |
| D2 | `GitHubCiProvider.java`, `PullRequestObservation.java` | `GitHubCiProviderTest` (behind values, pr_state, QUEUED, UNOBSERVABLE, ghost, re-read count) | ADR 012 edit unadmitted by the narrative | checked (leaf) |
| D3 | `GitLabCiProvider.java`, `GitLabClient.java` | `GitLabCiProviderTest` (need_rebase, trains, cut train) | none | checked (leaf) |

- **L2-1** — The narrative's `3446d6fd` pm-core rewrite contributes nothing to the merge diff (re-read: empty diff, one parent). The commit ids it names are squashed away and not checkable on `main`.
- **L2-2** — ADR 012 (+7), `PullRequestTest` (+15) and `PullRequestFixtureGeneratorTest` (+4) are outside the declared surface. The narrative admits the two tests, not ADR 012.
- **L2-3** — The D1 guard is weaker than its Javadoc and the Done-when say (citation regex only; the owner cell is not checked; the `OPERATION` regex matches any `ci.<word>`).
- **L2-4** — `PullRequestObservationRows.java:23,32,69` still says "recorded forge response" although ADR 005/015 state no live forge was consulted: the over-claim the Done-when "no claim outruns the evidence" forbids. Literals there are expected values, not the contract.
- **L2-5** — The narrative calls HYPOTHESES 1 and 2 "confirmed" and D2/D3 "met as written", but their evidence is the module's own parse and fixtures, not a recorded forge response. By the spec's own rule those mappings are unverified; only ADR 015's Status says so.

**Layer 2 verdict:** findings — 5.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `pm-provider-github/.../GitHubCiProvider.java:290-301` | A PR already MERGED (or CLOSED) by the merge queue on a base whose rules require the queue: GraphQL `mergeQueueEntry` is null, so `inMergeQueue` is false and `queueRequired` is TRUE | `queueState` never reads `pr_state`, so the result is `UNOBSERVABLE` forever. A consumer reading that as a failed observation (the last row of the Merge Outcome Mapping) cannot archive the plan. GitLab answers `NOT_QUEUED` for the same pr_state, so the forges disagree. No test covers it. **Re-read: confirmed by the code.** | major |
| L3-2 | `pm-provider-gitlab/.../GitLabCiProvider.java:262-272` | Any `detailed_merge_status` other than `need_rebase`, `unchecked`, `checking`, `preparing` or absent (`conflict`, `ci_must_pass`, `draft_status`, `blocked_status`, `not_open`, ...) | `behind` is `false`; these statuses say nothing about ancestry, and GitLab reports `need_rebase` only for projects whose merge method requires it. The merge path can skip a needed rebase and meet a refusal at the merge. The GitHub mapping in the same PR answers `null` for BLOCKED/DRAFT and `true` for DIRTY. **Re-read: the mapping is as described**; that it is wrong is the leaf's reading, and the forge behaviour is not shown (see below). | major |
| L3-3 | `GitLabCiProvider.java:245-258`, `GitLabClient.java:419-434` | MR in a car on page 1 of the train, page 2 fails (429, off-origin next link) or the train exceeds 50 pages | A positive membership is discarded: `!membership.complete()` is tested before the value, so `UNOBSERVABLE` instead of `QUEUED`. **Re-read at the provider (`:252`)**; the client side (`complete()` of a found car) is the leaf's reading. Also up to 50 sequential requests per observe on a long train. | minor |
| L3-4 | `ADR provider-ci/014:26`, `GitHubCiProvider.java:51-53`, `GitLabCiProvider.java:48-49` | n/a | ADR 014 and two class Javadocs describe a behind/queue mapping the code does not implement (documentation accuracy). Not re-read. | minor |
| L3-5 | `PullRequestObservation.java:81`, `GitHubCiProvider.java:285`, `GitLabCiProvider.java:227` | OPEN with a merge commit; MERGED without one (GitLab ff/squash can report null) | The record's documented invariant "`mergeCommitSha` is null unless merged" is not enforced; `observedAt` uses `Instant.now()` with no clock seam. Not re-read. | minor |
| L3-6 | `GitHubClient.java:379-386` | A 403 that is not a rate limit on the branch-rules read; a branch name containing `/` | The rules read is `UNREADABLE` (a deliberate trade, no permission added) and a queue-less observation then reads `UNOBSERVABLE`; `URLEncoder` turns `/` into `%2F` and a space into `+`, whether GitHub resolves that is a forge fact. Not re-read. | minor |

**Layer 3 not shown by reading:** (a) GraphQL `mergeStateStatus` values (DIRTY/BLOCKED/UNKNOWN) and what GitHub answers for closed/merged PRs; (b) whether classic branch protection's "require merge queue" is returned by `rules/branches`; (c) whether GitLab reports `need_rebase` on merge-commit projects, whether `merge_trains_enabled` is returned on every tier, and how `merge_trains/{branch}?scope=active&per_page=100` behaves; (d) the `%2F` encoding. All rest on documented-shape fixtures, not forge responses.

**Layer 3 verdict:** findings — 6 (2 major); not shown by reading — 4 points.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | Absence as `Optional` on returns, `@Nullable` on components | conforms | `PullRequestObservation` components; private `@Nullable Boolean` helpers keep the module's shape |
| CLAUDE.md Code Standards | Record of four or more components carries `@Builder` | conforms | `PullRequestObservation`, `ObservationPayload`, `MergeRequestPayload` |
| CLAUDE.md Code Standards | `package-info` with `@NullMarked` | conforms | `package-info.java` edited, annotation kept |
| CLAUDE.md Code Standards | No generic `Exception`; logging only through `CuiLogger` | conforms | the diff adds no catch and no logging |
| CLAUDE.md Code Standards | Javadoc accurate | **deviates** | L3-4 |
| CLAUDE.md Code Standards | Assertion messages 20-60 characters | conforms (sampled) | a full count was not made |
| CLAUDE.md Code Standards | Test data from `cui-test-generator`; a literal only where it is the contract | **deviates** | L2-4 (`PullRequestObservationRows`) |
| CLAUDE.md Code Standards | No Mockito, no new fake; `@EnableMockWebServer` | conforms | new tests use the injected server and a data-only `Row` record |
| CLAUDE.md Dependencies | No dependency, plugin or POM change | conforms | `pom.xml` not in the 32 files |
| CLAUDE.md Dependency Rules | Provider depends on `pm-core`, `pm-provider-http`, `pm-provider-ci` only | conforms | imports checked by the leaf |
| Spec Standing Constraints | The observation is read-only and never cached | conforms | no cache; GET and a GraphQL query only |
| Spec Done-when | No claim outruns the evidence | **deviates** | L2-4, L2-5 |

## Minors kept here (no deliverable)

Per the `default` plan profile (Handling leftovers: minors and infos stay in the landing record; a layer-3 defect is reported to the operator at once and becomes a fix-plan spec only on the operator's word).

| Finding | Severity | File:line |
|---------|----------|-----------|
| L2-1 narrative commit `3446d6fd` net-zero | minor | `pm-core` (no diff) |
| L2-2 ADR 012 and two tests outside the declared surface | minor | `provider-ci/012-...adoc:21` |
| L2-3 weak citation guard | minor | `CiOperationListTest.java:75` |
| L2-4 "recorded" wording in the shared rows | minor | `PullRequestObservationRows.java:23` |
| L2-5 "confirmed" hypotheses without a forge response | minor | landing narrative |
| L3-3 positive train hit discarded on a cut read | minor | `GitLabCiProvider.java:252` |
| L3-4 ADR 014 and Javadoc drift | minor | `provider-ci/014...adoc:26` |
| L3-5 unenforced invariant, no clock seam | minor | `PullRequestObservation.java:81` |
| L3-6 branch-rules 403 mapping, `%2F` encoding | minor | `GitHubClient.java:379` |
| M-1 `PullRequest.author` handled as specified (no defect) | info | `PullRequest.java` |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none) — an unobserved fact, not a zero. `plugin_version: unknown` as well.
- Duration: not recorded in the facts block.
- Anomalies: the CodeRabbit quota refusals (two 90-minute waits) are the lane's own record; the lane worked on `opencode` with a model reported as `deepseek-v4.1-flash/high`, effort `high`; an accidental write into the main checkout was reverted by the lane (its own account, not corroborated).

## Routing and Merge Behavior

- Review: `review-gate --pr-number 858`, re-read 2026-12-12T09:09Z: 0 unresolved threads, 0 body findings, `merge_allowed: true`, `all_handled`. The landing says 0 and 0, so there is no difference. `review_body_findings_handled` is **not re-verified** (the progress file was not read). The narrative's own prose names 8 inline threads and 2 body findings (1 declined with a reason); that is a narrative inconsistency with the key `review_body_findings_total=0`, recorded as a lead, not a false claim.
- CI/merge: merged through the merge queue at `08aaecb8`; `cleanup_owed=false`; the lane's worktree and branch cleanup is its own account.
- Sonar: the landing reports `sonar_open_new_issues=0`, quality gate `ok`. The re-read answered `count_status: undecidable` (`head_revision_unavailable`, analysis revision `2d466c19`): **not re-verified**.
- Collisions: PV-01 (PR #856) is still open and was disjoint apart from `doc/Traceability.adoc`; no collision observed.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-PV-02 --status shipped`
- [x] row `pr` stamped (`858`)
- [x] row `landing` stamped (`landings/PLAN-PV-02.md`)
- [x] row `plan_marshall_plan_id` stamped (`pv-02-ci-operation-list-and-pr-observe`, from the sender)
- [x] epic.md narrative reconciled: Open Defects (L3-1, L3-2, incomplete landing), Watch (L1-1), queue annotation
- [x] inbox message archived, then `archive-plan`
- [x] resume anchor updated, `queue-view.md` regenerated

## Follow-Ups

Routing applied: the `default` plan profile (`standards/plan-profiles/default.md`, Handling leftovers).

- **L3-1 and L3-2 (major, layer 3)** — reported to the operator in the same turn; recorded as Open Defects; NOT staged. They sit in `GitHubCiProvider`, `GitLabCiProvider` and the tests that PLAN-PV-03 (and PV-04) extend. Whether to fold them into PLAN-PV-03, stage a fix plan, or leave them is the operator's word.
- **L1-1** — a Watch: the Merge Outcome Mapping reading must be settled in PLAN-CL-54/55 (closure epic) before a consumer reads `UNOBSERVABLE`.
- **Incomplete landing** (`total_tokens`, `plugin_version` unknown) — an Open Defect; the manual paste may still surface what the inbox did not.
- **L2-4 / L2-5 / L3-4** (evidence wording, ADR 014 drift) — kept in this record; they are the cheapest to correct when PV-03 next edits the same ADR directory and files.
