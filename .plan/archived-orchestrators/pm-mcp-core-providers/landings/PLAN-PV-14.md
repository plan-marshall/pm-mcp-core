# Landing Analysis: PLAN-PV-14 — the CI completeness leftovers

epic: pm-mcp-core-providers
workstream: WS-02
pr: #931 (https://github.com/plan-marshall/pm-mcp-core/pull/931), merged at `e2505bb405052eb4b861fc7153410a49a2cc8aad`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-14-ci-completeness-leftovers-001.md`, after verifying its claims against git, the PR and the merged tree. The message
> is a lead, not a fact. PLAN-PV-14 is the specialised leftover plan of the CI contract and its GitHub and GitLab adapters
> (R22 point 3, revision s3).

## Deliverable Fidelity vs Spec

Corroborated: PR #931 reads `merged` through `ci pr view` (merge commit above, squash), 27 files (+1921/-277), in the modules
`pm-provider-ci`, `pm-provider-http`, `pm-provider-github` and `pm-provider-gitlab`, plus `doc/Traceability.adoc` and one ADR of
`pm-provider-forgejo`. `review-gate`: 0 unresolved threads, 0 body findings, `merge_allowed: true` (`all_handled`), the same
as the message states. The lane is `runbook` (harness `antigravity`; `model` and `effort` are `unknown`); `guard: none`.
No POM is touched.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 an empty or cut read is never green and never complete | shipped | `CheckRuns.green()` requires a non-empty list and `hasChecks()` answers separately (`CheckRuns:174-185`, leaf); `Result.complete` mirrors the value's completeness for orgRepos, codeSearch, checks, queue membership, `PullRequestLookup` and `RepositoryFile` on both forges. Tests red at the base and non-vacuous by reading. |
| D2 GitHub `total_private_repos` | shipped; **a consequence the spec does not state (L1-6)** | `reportedRepositoryCount` fails closed when either count is absent (`GitHubClient:1316-1328`, *re-read*); `organisationCompleteness` maps that to `NOT_VISIBLE` (`:1292-1305`, *re-read*). |
| D3 granted-read token wiring | shipped, with a stated deviation (L1-5) | organisation reads mint `organisationToken(id, GRANTED_READ)`, repository reads a repository-scoped token; no fallback to a repository token on a missing installation or minter (leaf, `GitHubCiProvider:693-741`). |
| D4 GitLab head owner from `source_project_id` | shipped | owner read from the source project, cached per distinct id, an unattributed row is never admitted and marks the lookup incomplete; five tests red at the base (leaf). One bound untested (L2-3). |
| D5 idempotent close retry | shipped, with one defect (L3-1) | marker plus normalised exact-reason match, bounded read before posting, reuse of a marked comment or note on both adapters; a cut read with no marker found posts nothing (`GitHubCiProvider:526-528`, `GitLabCiProvider:459-461`, both *re-read*). One path untested (L2-4). |
| D6 App writes and GitLab close tests | shipped | `appWritesUseUserToken` sends the four App writes through a distinct user client and asserts each `Authorization`; the GitLab close tests exist. The named-mutation proof is in the progress note, not shown by reading. |
| D7 GitLab `mergeable` is not `behind = false` | shipped | `mergeable` maps to `null`, `need_rebase` stays `TRUE`; `GitLabMergeStatusTest` pins it directly (leaf). |
| D8 GitHub search allow-list and tree-mode symlink check | shipped | nine refused forms send no request; the symlink check pins the commit and reads the parent tree's mode `120000` (leaf). Live GitHub routing is not shown. |
| no claim outruns the evidence | met by form, one claim not borne out (L2-6) | ADRs `provider-github/001` and `provider-gitlab/001` carry a Recorded Assumption; `provider-ci/023` does not name the D2 fixtures as hand-written, which the message says it does. |
| build and Sonar | reported met | 8,804 tests, Sonar 0 open issues and gate OK, 85.7 % new coverage are the message's; not re-run. |

Surface: four Expected-Surface files were not changed (`InstallationTokens.java`, `InstallationTokensTest`, `GitHubClientTest`,
`GitLabClientTest`, plus `ReadCompletenessTest` and the `GitHubOperation` file, which the work did not need), and four files
changed that no entry names: `CiOperationValuesTest` (explained by D5), the two new ADRs named with `NNN` in the spec (taken at
`001`, as a directory that does not exist starts at 001), and a one-line GitLab table sync in the Forgejo ADR
`provider-forgejo/001` (module owned by the landed PLAN-PV-05, so no collision).

Process notes recorded in the message, none a defect: CodeRabbit was rate limited, then reviewed head `357a2829f` (16 inline
threads and 1 outside-diff finding, fixed in `c076d2d81`); Sourcery refused on size; two Sonar rounds fixed 5 and 2
code smells; the eight deliverables were proven red at the detached base `ad823100` by `mutation-after`; the build server was
disabled, all Maven calls ran in-process.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, resolved by `effort
  resolve-target`) — reason: every full-ship landing gets its own leaf. It wrote nothing and ran no build or test (it wrote one
  scratch diff to the scratchpad outside the repo and says so). The spec was handed over as data from a scratch file.
- **Verdict:** layer 1: two false or ambiguous premises and one unstated consequence, all minors; layer 2: all eight
  deliverables trace to code and to a test that fails when the behaviour is removed, four minors; layer 3: **no blocker, no
  major**, nine minors. **No major.** Nothing is placed under the leftover rule.
- **Re-read by the orchestrator at the cited lines of `e2505bb40`:** `GitHubCiProvider:510-545` (`commentThenClose`) and
  `:838-850` (`isAllowedPlainTerm`); `GitLabCiProvider:400-425` (`findPullRequests`) and `:452-478` (the close); `GitHubClient:1288-1332`
  (completeness and `reportedRepositoryCount`); ADR `provider-ci/023` for the `total_private_repos` wording; the merge diff
  stat and the declared-versus-changed file lists. Not re-read, kept as leads of the leaf: the `CheckRuns`, `RepositoryFile`
  and `PullRequestClosure` bodies, `GitHubClient:1472-1565` (the symlink check and the URL encoding), the token minting in
  `GitHubCiProvider:693-747`, `GitLabClient:886-960`, every test body, and the conformance rows below.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | minor | The base Javadoc of `GitLabClient` said `web_url` "names the source project, also for a fork"; that is false, a merge request lives in the target project. The spec's own hypothesis (it names the target) is right and the base premise is wrong. ADR `provider-gitlab/001` states it as fact, and its Recorded Assumption admits no live capture exists. |
| L1-2 | minor | D2 names `GitHubClientTest.orgReposOutsideTheInstallation`; the test lives in `GitHubCiProviderTest` (the base counts match the spec). `GitHubClientTest` is not touched by the PR. |
| L1-3 | info | The premises of D1, D4 and D7 hold at the base: `green()` was true for an empty list, `orgRepos` and `codeSearch` answered `Result.ok` with the cut only in the value, `STATUS_ANSWERS` mapped `mergeable` to `FALSE`, `organisationTokenSource` had no caller. |
| L1-4 | info | The Done-whens of D6 and D8 ("the mutation is shown red", "the evidence is named", "no claim outruns the evidence") are process clauses a test cannot fail; they are met by the progress note and the PR's Test-evidence section. |
| L1-5 | minor | D3 asks every granted read to carry the organisation token; two of the four reads (`repoFile`, `labels`) are repository-addressed, and the existing design says a single-repository grant keeps a repository-scoped token. The implementation took the repository-scoped token for those two. Safer than the spec, and `provider-github.adoc` records it, but the spec and the landing message both state the other thing. |
| L1-6 | minor | **D2 and D3 interact and the spec does not say so.** D2 makes a GitHub organisation read `COMPLETE` only when `total_private_repos` is present; GitHub omits that field for an installation token; D3 forces an installation token for every App read. So `ci.org-repos` with an App credential can never be `COMPLETE`, it is always `NOT_VISIBLE` (`GitHubClient:1292-1328`, *re-read*; ADR `provider-ci/023:55-58` and `:74-79`, *re-read*, state the limitation). Fail-closed and documented, but a consumer needing a complete App-credential list has no path. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | info | Every deliverable D1 to D8 traces to merged code and to at least one test that fails at the base and fails under a mutation of the new line (`CheckRunsTest.completeEmptyReadIsNeverGreen`, `orgReposEmptyWithoutPrivateTotal`, the `app*` token tests, the five `find*` GitLab tests, `walksEveryDocumentedStatus`, `codeSearchRefusesScopeBypassForms`, `repoFileRefusesSymlinkTypedAsFileByTreeMode`). Non-vacuous by reading, not shown by a run. |
| L2-2 | minor | A cut GitLab `PullRequestLookup` is tested only through the unattributed path, not through a page cap. |
| L2-3 | minor | `MAX_SOURCE_PROJECTS` (50, `GitLabClient:58`, `:942-944`) has no test; deleting the guard turns nothing red, and no `GitLabClientTest` was added. |
| L2-4 | minor | The cut read **where the marker was found** (reuse the id and close, per the Javadoc) is not tested; dropping the `!existing.complete()` branch is caught, ignoring a found marker on a cut read is not. |
| L2-5 | minor | The completeness rule is restated in four places (`CiProvider` and `Result` Javadoc, ADR 023, `provider-ci.adoc`) against the spec's "written once, point to it" wording. |
| L2-6 | minor | The message says the hand-written fixtures are recorded in ADR `provider-ci/023`. They are recorded in `provider-github/001` and `provider-gitlab/001`; `provider-ci/023` states the omission of `total_private_repos` as fact with no hand-written line (*re-read*), and two of the four D2 fixtures (`orgReposComplete`, `orgReposBelowPublicPlusPrivateTotal`) do not say so in their display names. |
| L2-7 | info | The D3 tests assert the mint body, the permission map and the `Authorization` header of the read, so replacing the minted token turns each red. `InstallationTokens.organisationTokenSource` now has a caller. |
| L2-8 | info | D6 tests use index-based assertions on `routing.requests().get(n)`: brittle, not vacuous. The `GitLabCiProviderTest` expectation for `behind` mirrors the generator row a little; `GitLabMergeStatusTest` pins the value directly. |
| L2-9 | not shown | 8,804 tests, Sonar, CodeRabbit, "each test written first", the named-mutation proof of D6 and whether anything ran green at the merge are run results, not re-shown. |

### Layer 3 — Correct

| # | Severity | Finding |
|---|----------|---------|
| L3-1 | minor | **A cut comment read blocks a first close.** With no marker found and a cut read, `commentThenClose` posts nothing and answers `COMMENT_POSTED_CLOSE_FAILED` with a null id and `complete=false` (`GitHubCiProvider:526-528`, `GitLabCiProvider:459-461`, *re-read*), even for a pull request that never had our comment. GitHub lists oldest first and the bound is 10 pages of 100, so on a pull request with more than 1000 comments the newest, where a prior marker would sit, are the ones cut and the close can never succeed; the outcome name also says a comment was posted. GitLab notes default to newest first, so it is less exposed. |
| L3-2 | minor | Over-refusal in the code-search allow-list: `token.toUpperCase(Locale.ROOT)` is compared with `OR` and `NOT` (`GitHubCiProvider:845`, *re-read*), so the plain words `or` and `not` in lower case ("return value or null") are refused. Fail-safe; no test covers a lower-case word. |
| L3-3 | minor | The head-owner compare is case-sensitive (`owner.equals(row.sourceOwner())`, `GitLabCiProvider:419`, *re-read*): an owner given in another case than `path_with_namespace` attributes no row and answers "none found" with `complete=true`, the fail-open shape D4 set out to close, for that input. |
| L3-4 | minor | Not shown by reading: the tree spec and a slash ref are sent URL-encoded as one path segment (`sha%3Adir%2Fsub`, `commits/feature%2Fx`; `GitHubClient:1501-1516`, leaf). The tests use a root file and one directory level only; if GitHub does not route `%2F` there, every nested-path or slash-ref read fails closed. |
| L3-5 | minor | `GitHubCiProvider`'s per-owner and per-repository clients and installation ids are never evicted (`:150-153`, `:693-714`); the provider is now `AutoCloseable`, so the assembly must close it (owed outside). The four-argument `forApp` stays public and its granted reads now all answer `REJECTED` "the App has no organisation installation", which misdescribes the cause (no minter wired). |
| L3-6 | minor | Contract wording outruns the code: the `CiProvider` Javadoc says `Result.complete` mirrors any value's completeness, but `prView` answers `Result.ok(pullRequest)` with a cut path completeness and `complete=true` on both forges; ADR 023 says the path completeness is deliberately not converted. |
| L3-7 | info | The retry marker is matched by exact normalised body from any commenter, so a third party who posts the same text makes the retry skip its own post; low impact. A rate-limited or failing close after a posted comment folds into `COMMENT_POSTED_CLOSE_FAILED`, losing the reset instant (kept from the base). |
| L3-8 | minor | Documentation: `provider-github.adoc` repeats the clause "avoid posting a second comment, while" twice (garbled sentence); ADR `provider-ci/020` uses Javadoc `{@code green()}` in AsciiDoc; `PullRequestClosure.markedReason` and `matchesCloseReason` are public with no summary sentence, and the class Javadoc's `{@value #CLOSE_MARKER}` inlines a raw comment into the HTML. |
| L3-9 | info | Checked correct by reading: no fallback to a repository token and no cross-origin send (the scoped client is bound to the provider's endpoint, a `RATE_LIMITED` mint propagates with its reset); the paged and capped completeness arithmetic; the `behind = null` mapping; fork attribution (null or deleted source project is unattributed, a subgroup owner is the namespace before the last `/`). Not shown: whether `total_private_repos` counts internal repositories. |

### Conformance

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md Code Standards | No generic `Exception`; no new `LogRecord` needed (the diff logs nothing) | conforms |
| CLAUDE.md Code Standards | A record of four or more components carries `@Builder`; static-only classes `@UtilityClass`; no AAA comments | conforms |
| CLAUDE.md Dependencies | No POM edit; no dependency; providers depend on `pm-core`, `pm-provider-http`, `pm-provider-ci` only | conforms |
| CLAUDE.md Code Standards | Absence is `Optional`, a return type only | deviates, minor (`GitLabClient:904-948` passes `Map<String, Optional<String>>` as a parameter and returns `Result<Optional<String>>`) |
| CLAUDE.md Code Standards | No new hand-written fake (ADR 026) | deviates, minor (`appGrantedReadRefreshesRetiredInstallationId` defines an anonymous `Clock` with a mutable `AtomicReference`) |
| CLAUDE.md Code Standards | Generator data, a contract literal said so | conforms, one minor (L2-6) |
| CLAUDE.md Code Standards | HTTP tests use `@EnableMockWebServer`; no hand-written `Dispatcher` | not shown (the PR extends the pre-existing anonymous element of `GitHubCiProviderTest` with a POST route; no new `Dispatcher` class) |
| CLAUDE.md Code Standards | Assertion messages of 20 to 60 characters | not shown by reading (sampled in range; the scan test was not run) |
| CLAUDE.md Module Documentation | Docs say what the code does | deviates, minor (L3-6, L3-8, L2-5) |
| CLAUDE.md Build | Coverage 80 %, `BuildGuardsIT`, `failOnWarning`, pre-commit gate | not shown by reading |

## Metrics and Anomalies

`total_tokens`, `model` and `effort` are `unknown` in the message: `landing-check` reports `complete: false` with those three keys
missing; the incompleteness is logged in this reconciliation's decision line and is not a new defect (the harness is
`antigravity`, which does not report them). Sonar: 0 open new issues, gate OK per the message; not re-verified. `review-gate`
re-read at 0/0/0. `landing-check` `surface_delta` is `unmeasured` (declared and realized sets not supplied); the declared-versus-changed
comparison above was made by hand from the spec and the merge diff. `guard: none on this harness (unenforced)`, so "all kept"
is not claimed. The build server was off for the whole run (14 in-process Maven calls).

## Routing and Merge Behavior

Merged through the merge queue as a squash. PLAN-PV-14 ran beside PLAN-PV-13 in WS-02 with disjoint surfaces; PLAN-PV-13's
`git-document-repository` and `pm-provider-git` surface was not touched. `origin/main` moved during the run and was
merged in. Owed outside this epic (from the plan and the message): `plan-marshall-mcp` (the assembly must wire the
`InstallationTokens` minter into `GitHubCiProvider.forApp` and close the provider, and register the new App credential flow);
a recorded GitHub and GitLab response for the assumptions in `provider-github/001`, `provider-gitlab/001` and the `total_private_repos`
claim; and the `actions: write` gap for `ci.cancel-run`, unchanged.

## Reconciliation Actions

- Queue row `PLAN-PV-14` transitioned to `shipped`, stamped `pr=931`, `landing=landings/PLAN-PV-14.md`,
  `plan_marshall_plan_id=rb-pv-14-ci-completeness-leftovers`; the inbox message archived. The row was `running`, operator-confirmed.
- **Unblocks:** PLAN-PV-08 loses its PLAN-PV-14 block; it still waits on PLAN-PV-06, which waits on PLAN-CL-51 D1.
  Both launch slots are free.
- **Placed under the leftover rule (R22 point 3, s3):** none. The layer-2 and layer-3 analysis found no major, so nothing
  becomes a deliverable and no plan is staged or extended.
- Kept in this record (plan profile `default`; minors are not fixed or staged): every L1, L2 and L3 row above. Of these,
  L3-1 (a close that can never succeed on a pull request with over 1000 comments) and L3-3 (the case-sensitive owner compare
  that fails open) are the two with an effect on behaviour, and L1-6 (an App-credential organisation list is never complete) is
  the one a consumer will meet; PLAN-PV-08 D1 and D3 map the providers' granted reads onto this completeness rule and are the
  natural place to read them again.
