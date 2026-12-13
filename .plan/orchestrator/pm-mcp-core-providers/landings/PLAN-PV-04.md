# Landing Analysis: PLAN-PV-04 — the CI checks and the remaining CI operations

epic: pm-mcp-core-providers
workstream: WS-02
pr: #900 (https://github.com/plan-marshall/pm-mcp-core/pull/900), merged at `320e89bb4bafcce3c17d55db4abd84a24d6ccbab`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-04-ci-checks-and-remaining-operations-001.md`, after verifying its claims against git, the PR and the merged tree.
> The message is a lead, not a fact.

## Deliverable Fidelity vs Spec

Corroborated: PR #900 reads `merged` through `ci pr view` and `gh` (`2026-12-13T20:26:56Z`), merge commit above, 55 files
(+4241/-74), no `pm-core` and no `pm-provider-git` path (so it never touched PLAN-PV-12's surface); `git show --stat` lists no
POM, so no dependency or plugin was added. `review-gate` for the PR: 0 unresolved threads, 0 body findings,
`merge_allowed: true` (`all_handled`). The working tree of the main checkout equals the merge (`HEAD` is `320e89bb`). The
lane is `runbook` (harness `opencode`, model `deepseek-v4.1-flash/high`); `guard: none`. The message was filed 12 minutes
after the merge.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 `ci.checks` with its completeness | shipped, with majors (L3-1) | `CheckRuns` with `Completeness` and `green()` (`CheckRuns.java:128-142`, *re-read*); an incomplete read is never green, a **complete empty read is** (L3-1); GitHub falls back on a first-page 403, a later-page 403 does not (L3-6); the page-cap clause is met by form (L2-5) |
| D2 `ci.pr-create` and the body re-render | shipped; the App user-token path is untested (L2-2) | both adapters implement create and edit; every new GitHub test builds the provider with `forToken` (`GitHubCiOperationsTest:144`, *re-read*), so the spec's key write rule (writes use the App's user access token, `userClient()` at `GitHubCiProvider:400,416,458,494`) has no test |
| D3 `ci.pr-find` | shipped, with a major (L3-2) | GitHub head-owner find; the GitLab owner narrowing is fail-open and compares the whole namespace path (L3-2, *re-read*); GitLab's cut-list case is met by form |
| D4 `ci.pr-close` and `ci.cancel-run` | shipped, with majors (L1-1, L2-1, L3-3); the cancel head-only guarantee holds | comment-then-close posts a second reason when the close left the pull request open (`GitHubCiProvider:470-482`, `GitLabCiProvider:428-439`, *re-read*); the GitLab test file holds no retry, no failed-close and no close-origin test (*re-read*, test list); `RUNS_CANCEL` (`actions: write`) is the operator-accepted gap (ADR 021, `doc/plans/owed-outside.adoc`) |
| D5 conformance guard, closed `unsupported`, watch dispositions, package | shipped; the guard cannot fail today (L2-6) | seven watch items carry a Disposition line, all "kept"; the package is reduced (README and package file match), not deleted, because PLAN-CL-18 has not landed; ADRs 020-022 exist; the `:339`→`:340` citation correction is right |

Process deviations recorded in the message: the self-review sub-agent was dispatched **after** the merge (step
`self-review:budget-exhausted`), not before the pull request as the standing rule requires; its eight residue items are what
the message hands over. R05 for `01-provider-credentials.adoc` was not applied because the spec's *Not surface* excludes the
specifications. Sourcery refused the pull request for size (optional). One gate run hit the learned bound (1 573 s) and was
retried at `--timeout 2400`.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, resolved by `effort
  resolve-target`) — reason: every full-ship landing gets its own leaf. It wrote nothing and ran no build or test.
- **Verdict:** layer 1: sound but incomplete (1 major, 2 minor, 2 info); layer 2: built as traced, with 2 majors, 5 minors and
  3 info; layer 3: 3 majors, 1 major not shown, 10 minors, 3 info. **No blocker; six majors and one not shown.** Reported to
  the operator, not staged (plan profile `default`).
- **Re-read by the orchestrator at the cited lines of `320e89bb`:** `CheckRuns:128-142`; `GitHubCiProvider:470-482`
  (`commentThenClose`) and the five `userClient()` call sites; `GitLabCiProvider:428-439` (`commentThenClose`), `:398-405`
  (the find filter), `:604-610` and `:636-641` (`STATUS_ANSWERS`, `behindOf`); `GitLabClient:910-931` (`sourceOwner`);
  `GitHubCiOperationsTest:144` (the only provider construction is `forToken`) and `:430-449` (the retry test); the test list of
  `GitLabCiOperationsTest` (no retry, no failed-close, no close-origin test); `PullRequestCreation:24-36` (six components, no
  `@Builder`); `git show --stat` (no POM). Not re-read, kept as leads of the leaf: the page-cap bounds and their missing tests,
  the unencoded commit SHA of GitHub's checks path, the case-sensitive SHA comparison of the cancel, the folded failure of a
  close and of a cancel, the GitLab all-pipelines read, the `locked` state, the 25 formatter-only files, the 718-line test
  class, the three copied conformance tests, the documentation items, the assembly's use of the new `UNSUPPORTED` outcome, and
  every build log, Sonar and CI result.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | **major** | **D4's retry clause cannot be met by the mechanism the spec names.** "A retry after a close that failed posts no second comment, because the retry reads the state first" holds only when the close took effect; a rejected, rate-limited or 5xx close leaves the pull request open, so the retry reads OPEN and posts the reason again (L3-3). Idempotency would need a look for an existing reason comment. ADR 021 states the narrow rule; the Done-when and the `CiProvider` Javadoc (`:268-270`) read broader. |
| L1-2 | minor | The spec's only fork-addressing hypothesis is GitHub's `head=owner:branch`; it says nothing on how GitLab tells a fork's merge request from the project's own (`source_branch` matches the name only). The GitLab owner narrowing was left unspecified (L3-2). |
| L1-3 | minor | The invariant "the result type has no accessor that reads an incomplete read as passing" cannot hold for a record that exposes `checks()` and each conclusion; only `green()` is the convention. The spec is also silent on a complete read with zero checks, the vacuous-green hazard (L3-1). |
| L1-4 | info | The spec makes GitHub writes use the user access token (`01-provider-credentials.adoc:66-67`: no installation-token fallback for a write) yet asks for "the permission set of the App list" per write as installation-token classes. The `actions: write` gap was foreseen under R07 and decided by the operator. |
| L1-5 | info | The citation `:339` for the `pr-close` prose act moved to `:340`; the message's correction is right. The requiredness hypothesis is correctly refuted (the `default:ci-verify` gate's read, not a member of `ci.checks`). |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | **major** | **The message overstates the GitLab D4 tests.** "GitLab: the same set plus the `state_event` assertion" is not borne out: the GitLab test file has `closePostsNoteThenCloses`, `alreadyClosedChangesNothing`, `mergedIsRefused`, `closeNoteFailurePropagates`, but no retry-after-failed-close, no `COMMENT_POSTED_CLOSE_FAILED` and no close-origin test; `anotherOriginIsRejected` covers checks and cancel only (*re-read*, test list). The Done-when "a retry posts no second comment" is untested on GitLab. |
| L2-2 | **major** | **The spec's key D2 write rule has no test.** Every new-operation test builds the provider with `forToken` (`GitHubCiOperationsTest:144`, *re-read*); none runs create, edit, close or cancel through `forApp()` with a distinct user client. Replacing `userClient()` by the installation client at `GitHubCiProvider:400,416,458,494` would keep every test green. |
| L2-3 | minor | `retryAfterFailedClosePostsNoSecondComment` models a close that returned 500 yet took effect (the second state read answers closed) (*re-read*). The ordinary failure, where the pull request stays open and the retry posts a second comment, is untested; the name reads broader than the proof. |
| L2-4 | minor | `GitHubOperationTest.mapsOperations` ("every operation class") was not extended: `CHECKS_READ`, `PULL_REQUEST_WRITE`, `PULL_REQUEST_CLOSE`, `RUNS_CANCEL` have no member-level assertion, only the generic `staysNarrow` source; D1 names `checks: read` and `statuses: read`. |
| L2-5 | minor | The page-cap tests cut through a cross-origin `Link`, which trips the same-origin branch of `getAll`, not the page-count bound; `MAX_CHECK_PAGES`, `MAX_RUN_PAGES`, the find's page use and GitLab's `MAX_PAGES` are never referenced by a new test, and GitLab's find has no cut-list test. The message says so for D1 and D3 (met by form). |
| L2-6 | minor | The `unsupported` guard compares a hand-maintained `UNSUPPORTED = Set.of()` with the guide and never inspects an adapter, so an adapter that starts answering `UnsupportedOperation.of(..)` is not detected (same in the GitLab twin); the Done-when holds by absence of use. |
| L2-7 | minor | No test of a complete read with zero checks and none of a later-page failure of the check-run read; the empty-read hazard is unguarded (L3-1, L3-6). |
| L2-8 | info | The self-review ran after the merge (`self-review:budget-exhausted`); the message reports the deviation itself. |
| L2-9 | info | ADR 021 states the narrow retry rule honestly and contradicts the broader Javadoc and Done-when (L1-1). |
| L2-10 | info | The seven watch dispositions, the anchors and the reduced package match the message. |
| L2-11 | not shown | About 25 files outside the declared surface changed only by formatter or import order (`Identity`, `PullRequest`, `ForgeUrlTest`, `MergeRefusalTest`, `CiGenerators` and others); whether they sat in their own commit is hidden by the squash. The base-sha runs at `5e1cef34` (two compile errors) and the build, coverage and Sonar results are run results, not re-shown. |

### Layer 3 — Correct

| # | Severity | Finding |
|---|----------|---------|
| L3-1 | **major** | **`CheckRuns.green()` is true for a complete read with no check** (`CheckRuns:138`, *re-read*: `allMatch` over an empty list). A commit whose runs or pipelines are not yet created, or a project with no CI, answers complete and empty, and the pre-merge barrier reads a green it could not see. This breaches the plan's own "a check that was not seen is never green" (message residue 5). |
| L3-2 | **major** | **GitLab's head-owner narrowing is fail-open and compares the whole namespace path** (`GitLabCiProvider:402`, `GitLabClient:910-931`, *re-read*): a row without a `web_url` (`sourceOwner == null`) is admitted, and a subgroup head owner never equals the whole-path owner; with no `headOwner` a fork's merge request of the same branch name counts as the branch's pull request (message residue 6). The push barrier reads the list as "a pull request exists" or "none found". |
| L3-3 | **major** | **A failed close that leaves the pull request open posts the reason again on the retry.** `commentThenClose` posts the comment, then closes, and folds a failed close into `COMMENT_POSTED_CLOSE_FAILED` (`GitHubCiProvider:470-482`, `GitLabCiProvider:428-439`, *re-read*); the next call reads OPEN and posts a second comment. The guarantee holds only when the close took effect (L1-1). |
| L3-4 | major, **not shown** | The code derives the source owner from the merge request's `web_url` and says the URL "names the source project, also for a fork" (`GitLabClient:914-917`, *re-read*). GitLab lists the target project's merge requests, and, as far as the leaf knows, `web_url` is under the target project; if so the narrowing keeps every row for the default owner and a fork `headOwner` drops every row, so a real fork pull request is answered "none found, complete". No recorded response in the repository shows which holds; the fixture hand-writes `alice` and `bob`. A `source_project_id` comparison would settle it. |
| L3-5 | minor | A failed close is folded into `Result.ok(COMMENT_POSTED_CLOSE_FAILED)` and the failure's outcome, detail and `resetAt` are dropped (same at `GitLabCiProvider:439`); a failed cancel is folded into `uncancelled` (`GitHubCiProvider:523-526`). A caller cannot tell a permission refusal from a rate limit. |
| L3-6 | minor | After a successful first page, a failing later page (a 403 included) returns `Result.failed`, so a later-page 403 is `PERMISSION_DENIED` and not the `INCOMPLETE` fallback of a first-page 403 (`GitHubClient:798-803`); fail-closed, but inconsistent for the barrier (message residue 2). |
| L3-7 | minor | `Result.complete` is true on the cut `CheckRuns` and `PullRequestLookup` reads (`GitHubCiProvider:443`, `GitLabCiProvider:405`); this follows the `QueueMembership` precedent (the contract puts completeness in the value, `CiProvider:252-253`), and `Result:19` is now loosely stale (message residue 3; rated minor). |
| L3-8 | minor | `commitSha` is concatenated unencoded into the GitHub request path (`GitHubClient:796,840,852`); GitLab encodes it (`:648`). |
| L3-9 | minor | The cancel compares `commitSha.equals(headSha)` case-sensitively with no normalisation, so an uppercase or abbreviated SHA gets an empty server list and an OK result with nothing cancelled and nothing reported (`GitHubCiProvider:507`, `GitLabCiProvider:463`). The head-only guarantee itself holds: server filter plus client filter, finished runs untouched. |
| L3-10 | minor | `PullRequestCreation` has six components and no `@Builder` (`PullRequestCreation:24-36`, *re-read*); four adjacent `String`s let a swapped argument compile, and the tests build it positionally (message residue 1). |
| L3-11 | minor | `GitLabCiProvider.created()` keeps an unreachable `iid < 1` guard (`:486`); `GitLabClient.created` already refuses it (message residue 8). |
| L3-12 | minor | Documentation accuracy (message residue 7), confirmed: the guide's `CiProvider` row omits the new methods, the outcome mapping has no `UNSUPPORTED` row, the GitLab conformance test says "the GitHub adapter's half", a path constant carries a permission-read Javadoc, `mapsOperations` omits the new four, `GitHubCiProvider:388` says "narrowed" where nothing narrows, and both provider class Javadocs describe only the older operations. |
| L3-13 | minor | `GitLabClient.sourceOwner` returns a `@Nullable String` (private); the project rule is `Optional` (`:919`). |
| L3-14 | info | GitLab `ci.checks` reads every pipeline of the sha plus the statuses, so an older failed pipeline, an `allow_failure` job or a manual job holds `green()` false forever (over-conservative, fail-closed); GitLab `locked` maps to `CLOSED` (`GitLabClient:956`), so `ci.pr-close` answers `ALREADY_CLOSED` for a merge request mid-merge. |
| L3-15 | info | **The earlier GitLab major is untouched:** `mergeable` still maps to `behind=false` (`STATUS_ANSWERS` `GitLabCiProvider:608`, `behindOf` `:636-641`, *re-read*); PLAN-PV-04's diff has no hunk there, ADR `provider-ci/014` is not in the 55 files, and `ci.checks` does not read it. The PLAN-PV-11 major L2-1 / L3-4 stays open. |
| L3-16 | info | `RUNS_CANCEL` (`actions: write`) is the operator-accepted gap; under the specification's user-token rule a GitHub App write token lacks it until the App list is amended, so every `ci.cancel-run` on App credentials answers OK with all runs uncancelled and 403 causes (tested for a PAT only). Reported honestly, not hidden. |
| L3-17 | not shown | `UNSUPPORTED` was added to the shared `Result.Outcome`; the assembly's exhaustive switches (ADR 022 says they must name it) could not be checked. |

### Conformance

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md Code Standards | A record of four or more components carries `@Builder` | deviates (`PullRequestCreation`, L3-10) |
| CLAUDE.md Code Standards | Absence is `Optional`, never a `@Nullable` return | deviates (private `GitLabClient.sourceOwner`, L3-13; the public API conforms) |
| CLAUDE.md Code Standards | Test data from generators; a literal stays only as contract | deviates (free-text literals `'A title'`, `'A body'`, `'closing the plan'`, `'feature'` in both operation tests) |
| CLAUDE.md Code Standards | Never catch or throw generic `Exception`/`RuntimeException`/`Throwable` | conforms |
| CLAUDE.md Code Standards | JUnit 5 only, EasyMock, no new hand-written fake | conforms (one anonymous `ModuleDispatcherElement` recording PATCH beside `Routing`; not a `Dispatcher`) |
| CLAUDE.md Code Standards | Assertion messages of 20 to 60 characters | conforms (sampled; the scanner was not run) |
| CLAUDE.md Code Standards | `LogRecord` holders; no AAA comments; no `Random`/`UUID.randomUUID` | conforms (no logging added) |
| CLAUDE.md Dependencies | Never add a dependency or plugin without asking | conforms (no POM in the 55 files, *re-read*) |
| CLAUDE.md Code Standards | Pre-1.0: no compatibility shims; every public type documented | conforms (`UnsupportedOperation.of` lacks a `@param <V>` tag, trivial) |
| CLAUDE.md Module Documentation | Developer documentation of the changed packages and one ADR per decision | conforms (guide sections, ADRs 020-022; no ADR records the GitLab owner narrowing, the part with a defect) |
| pm-dev-java:junit-core | Split a test class above the 400-line budget | deviates (`GitHubCiOperationsTest` 718 lines mixing five clusters; the GitLab twin 445) |
| plan-marshall:ref-code-quality | One rule stated in one place | deviates (the conformance row parsing is copied three times, about 260 lines each; the pm-core scanner shows the shared-helper model) |

## Metrics and Anomalies

`total_tokens` and `plugin_version` are `unknown` in the message: `landing-check` reports `complete: false` with those two
keys missing (the same incompleteness as every earlier landing of this epic). Sonar: 0 open new issues, quality gate OK
per the message; not re-verified by the orchestrator (27 issues on the first head, all fixed). CodeRabbit reviewed twice
(10 and 4 threads), every finding fixed and every thread resolved; Sourcery refused for size. `verify -Ppre-commit` is
reported green on the merged head (16 863 tests); not re-run.

## Routing and Merge Behavior

Merged through the merge queue as a squash. PLAN-PV-04 ran beside PLAN-PV-12 (CI contract against git facade) with no shared
file. The owed-outside list in `doc/plans/owed-outside.adoc` carries the `actions: write` gap, the requiredness read of the
`default:ci-verify` gate and the assembly's handling of `UNSUPPORTED`.

## Reconciliation Actions

- Queue row `PLAN-PV-04` transitioned to `shipped`, stamped `pr=900`, `landing=landings/PLAN-PV-04.md`,
  `plan_marshall_plan_id=rb-pv-04-ci-checks-and-remaining-operations`; the inbox message archived.
- PLAN-PV-05, PLAN-PV-06 and PLAN-PV-07 lose their block on PLAN-PV-04; PLAN-PV-08 still waits for PLAN-PV-05 to PLAN-PV-07.
- Reported to the operator, not staged (plan profile `default`): the majors L1-1, L2-1, L2-2, L3-1, L3-2, L3-3 and the
  not-shown L3-4. The minors stay in this record. The earlier GitLab `mergeable` major (L3-15) stays open and is untouched.
