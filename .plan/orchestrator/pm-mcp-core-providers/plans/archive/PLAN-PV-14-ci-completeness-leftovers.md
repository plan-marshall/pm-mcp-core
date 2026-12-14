# PLAN-PV-14: The CI completeness leftovers: a read that did not see everything is never green and never complete, the granted-read credential, the fork narrowing, the close retry and the GitLab behind answer

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: none (the specialised leftover plan of the CI contract and its GitHub and GitLab adapters, R22 point 3 revision s3: the majors that the landings of PLAN-PV-04, PLAN-PV-07 and PLAN-PV-11 left without an owner; operator word of 2026-12-14: "stage the fix plans", "incorporate the majors as instructed")

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-14-ci-completeness-leftovers.md` and is queued as one row file, `queue/PLAN-PV-14.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It is the leftover plan of this surface: a later major of the CI contract or its adapters is appended to it while it is staged (R22 point 3a). It holds eight deliverables (the limit for a leftover plan, R22 point 3a); it is built before PLAN-PV-08, which maps the same completeness rules onto Forgejo.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s3 at the staging of this plan), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R24. (R10: every correction is proved by a test that fails first at the head of `main`, and a test added for behaviour that is already right is proved by a named mutation that turns it red; R11: ADR numbers are placeholders `NNN` renumbered against `origin/main`; R12: a log record only where a deliverable logs, then asserted by its constant.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc`, `pm-providers/pm-provider-github/doc/developer/provider-github.adoc` and `pm-providers/pm-provider-gitlab/doc/developer/provider-gitlab.adoc`; the ADR directory `pm-providers/pm-provider-ci/doc/adr/provider-ci/` (next free number at the outline, R11; `023` is the highest at `ad823100`) and the ADR directories of the two adapter modules where a decision is theirs (an ADR directory that does not exist yet starts at `001`); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The CI contract promises that a check that was not seen is never green and that a cut read is never reported whole. The landings of PLAN-PV-04 and PLAN-PV-07 found six places where the code does not keep that promise, two where the tests cannot fail, and two more that rest on a guess about the forge. PLAN-PV-11 left one GitLab answer that the specification's own fallback rules out. This plan corrects them in the contract module and in the two adapters that stand on it, before PLAN-PV-08 builds the Forgejo checks on the same types. It adds no operation and changes no operation's name.

## Provenance

- Operator word of 2026-12-14 ("stage the fix plans", "incorporate the majors as instructed"), placed by R22 point 3 (revision s3): no staged plan fits (PLAN-PV-06 is held on PLAN-CL-51 and reads code scanning; PLAN-PV-08 already holds five large deliverables and is built last), so this is the one specialised leftover plan of the CI surface.
- Deliverable 1: `landings/PLAN-PV-04.md` L3-1 (`CheckRuns.green()` is true for a complete read with no check) and L3-7 (the cut `CheckRuns` and `PullRequestLookup` reads), and `landings/PLAN-PV-07.md` L3-1 (the same defect in the paged reads: `orgRepos`, `codeSearch`, `RepositoryFile.read`).
- Deliverable 2: `landings/PLAN-PV-07.md` L3-2 (a GitHub organisation read can be COMPLETE while private repositories sit outside the installation, an empty list included; the hazard of `PM-WATCH-CLI-31`).
- Deliverable 3: `landings/PLAN-PV-07.md` L2-1 (the organisation token has no caller).
- Deliverable 4: `landings/PLAN-PV-04.md` L3-2 (the GitLab head-owner narrowing is fail-open and compares a whole namespace path) and L3-4, not shown (whether `web_url` names the source project of a fork).
- Deliverable 5: `landings/PLAN-PV-04.md` L1-1 and L3-3 (a close that left the pull request open posts the reason again on the retry).
- Deliverable 6: `landings/PLAN-PV-04.md` L2-1 (no GitLab retry, failed-close or close-origin test) and L2-2 (no test runs a write through `forApp()` with a distinct user client: a test set that cannot fail on the rule it names).
- Deliverable 7: `landings/PLAN-PV-11.md` L2-1 and L3-4 (GitLab `mergeable` answers `behind=false` against the specification's own fallback; still untouched at `ad823100`, `landings/PLAN-PV-04.md` L3-15).
- Deliverable 8: `landings/PLAN-PV-07.md` L3-3 and L3-4, both not shown by reading (the search scope and the symlink refusal on GitHub).
- Not carried here (kept in the landing records, `default` plan profile): every minor; the `actions: write` gap of the App list for `ci.cancel-run` (the operator-accepted gap of ADR `provider-ci/021`, owed outside); the assembly's exhaustive switches over `Result.Outcome` (owed outside).
- Owed outside: see Standing Constraints.

## Deliverables

Eight deliverables, one commit per concern, built in the order 1 to 8. Each one first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **A read that did not see everything is never green and never complete.** (a) Verify first. Read `CheckRuns` (`green()` at `:170-171`: `completeness == COMPLETE && allMatch`, true for an empty list), ADR `provider-ci/020` and `provider-ci/023`, the contract Javadoc of `CiProvider` on completeness (`:252-253`, `:268-270`) and `Result` in `pm-provider-http` (the Javadoc at `:19`, `ok(value)` and `ok(value, complete)` at `:85`, `:95`), the callers of `green()` (the pre-merge barrier reads it), and every `Result.ok(value)` that sits beside a cut bound: `RepositoryFile.read` for `PROVIDER_RESULT_CAP` (`:125`) and `:134`, `GitHubCiProvider.orgRepos` (`:562`) and `codeSearch` (`:593`), `GitLabCiProvider` `orgRepos` and `codeSearch`, the `CheckRuns` and `PullRequestLookup` reads. Say in the progress note which reads put completeness in the value only (the `QueueMembership` and `OrganisationRepositories` precedent) and which report it in `Result.complete`, and which consumer reads which. (b) Two corrections, one rule: (i) `CheckRuns.green()` is false for a complete read that holds no check, and the type answers separately that no check was seen (a predicate or a state of its own, the outline picks the smaller), so a commit whose runs are not yet created and a project without CI are never read as green; the barrier decides what "no check" means for a project, the type never answers it as success. (ii) The one rule for completeness is written once in the contract Javadoc and `Result`'s Javadoc, and every read listed above follows it: where the value carries the completeness, `Result.complete` is not left `true` beside a cut value without the Javadoc saying which of the two a consumer reads (orchestrator decision, about 75 %: `Result.complete` mirrors the value's completeness for every paged read, as `RepositoryLabels.read` already does with `ok(value, pages.complete())`; the outline may choose the other reading only if ADR `023` forbids this one, and says so). `RepositoryFile` capped at `PROVIDER_RESULT_CAP` is incomplete. (c) The tests: a complete read with no check is not green and reports that no check was seen; a cut `orgRepos`, `codeSearch`, `RepositoryFile` and `CheckRuns` read is not complete at the level the rule names, on GitHub and on GitLab; the matched control: a complete non-empty all-passing read is green. Each fails at `ad823100`. The ADR: amend `provider-ci/020` and `provider-ci/023`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
2. **A GitHub organisation list is COMPLETE only where the count proves it.** (a) Verify first. Read `GitHubClient` (`:1198-1240`: COMPLETE is `listed >= public_repos + total_private_repos`; `total_private_repos` is read with `orElse(0)` at `:1235` and is absent for an installation token, the Javadoc at `:1219` says so), ADR `provider-ci/023` (its "fails in the safe direction"), the watch item `PM-WATCH-CLI-31`, and `GitHubClientTest.orgReposOutsideTheInstallation` (public count 3, list 1: a case a real installation token does not produce). Say in the progress note which credential kinds receive `total_private_repos` and which do not, and what a recorded response of each shows. (b) A list is COMPLETE only when every term of the comparison was observed: a missing `total_private_repos` is not read as `0`; where the token cannot see the private count (an installation token), the read cannot prove that no repository lies outside the installation, so it answers incomplete with the bound that says so (a bound of its own, or the existing one, as the outline finds smaller), and an empty list is never COMPLETE on `0 >= 0` from a count the token cannot see. The ADR's claim is corrected. (c) The tests, from a recorded response of the installation token (a hand-written fixture only where no recorded one exists, said in the test's display name): an installation token with `public_repos` 0 and no `total_private_repos` answers incomplete, not COMPLETE with an empty list; one with the public count met and no private count answers incomplete; a user token that receives both counts and meets them answers COMPLETE; `orgReposOutsideTheInstallation` is replaced by the fixture a real installation token produces. Each new test fails at `ad823100`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **A granted read carries the narrowed organisation token and no wider credential.** (a) Verify first. Read `InstallationTokens.organisationToken` and `organisationTokenSource` (`:140-161`), `GitHubOperation.GRANTED_READ` and `LABELS_READ`, `GitHubCiProvider` for the four granted reads (`orgRepos`, `codeSearch`, the repository file read and the labels read), `GitHubClient`'s token source per call, and `InstallationTokensTest` (it asserts the mint bodies only). `git grep` over `src/main` finds no caller of the four names at `ad823100`; confirm it. Say in the progress note how each of the four reads picks its credential now. (b) Each granted read takes its token through `organisationTokenSource` with the operation class that names it, for an App credential; a foreign read (a target outside the grant) carries no wider credential than its target and a user-token credential is left as it is; the grant check of PLAN-CL-69 stays outside this plan (Owed outside). (c) The tests, through the provider with `@EnableMockWebServer`: for each of the four reads, the request carries the organisation-scoped installation token minted with the permission set of its operation class (the mint request omits `repositories` for the organisation, the read's `Authorization` header is that token), and a read with an App credential and no organisation installation is refused, not served by a repository token; each fails at `ad823100` (the replacement of the source by the repository token turns each red).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
4. **The GitLab head-owner narrowing fails closed and compares the owner it means.** (a) Verify first. Read `GitLabCiProvider.findPullRequests` (`:398-417`, the narrowing around `:402`), `GitLabClient.MergeRequestRow` (`:207-210`), the row reader (`:862`) and `sourceOwner` (`:1169`, derived from `web_url`), the Javadoc that says the URL "names the source project, also for a fork", and `GitLabClientTest` and `GitLabCiProviderTest` for the fixture (`alice` and `bob` are hand-written). Say in the progress note what a recorded merge-request list of GitLab shows for a fork: whether `web_url` names the target or the source project, and whether the row carries `source_project_id`; where no recorded response shows it, the fixture is a hand-written one and the test says so. (b) A row whose source owner cannot be determined is not admitted as a match: the read answers incomplete (or the row is reported unattributed), never "none found, complete"; the owner is compared as the contract means it (a head owner of a user or a group path, a subgroup included, against the source project's namespace, never against the whole-path of the target); with no `headOwner` given a merge request of a fork with the same branch name is not counted as the branch's pull request. If `web_url` names the target project, the owner is read from the source project (`source_project_id`, one lookup per distinct source project, bounded) and the ADR records it. (c) The tests: a row without `web_url` is not admitted and the answer is not "none found, complete"; a subgroup head owner matches its own merge request; a fork's merge request of the same branch name is not the branch's pull request when no `headOwner` is given; with `web_url` under the target (the fixture of a fork) the fork's `headOwner` finds its merge request. Each fails at `ad823100`. The ADR: a new ADR in the GitLab module for the owner rule.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
5. **A retry after a failed close posts the reason once.** (a) Verify first. Read `GitHubCiProvider` (`commentThenClose` `:483-492`, the state read before it, `:470-482`) and `GitLabCiProvider` (`:439-447`), `PullRequestClosure` (`commentPostedCloseFailed`), the contract Javadoc (`CiProvider:268-270`), ADR `provider-ci/021` (the narrow rule: a retry reads the state first, which holds only when the close took effect). (b) The retry looks for the reason comment it already posted before it posts a second one: the comment carries a marker that names the operation and the reason (the outline picks the form; no secret, no plan id beyond what the caller passes), and the comment read is bounded and reports a cut read as incomplete, in which case the retry posts nothing new and answers `COMMENT_POSTED_CLOSE_FAILED` again with the comment unknown, never a second post on a guess. The contract Javadoc and ADR `021` state what is true. (c) The tests (GitHub and GitLab): a close refused (4xx), rate-limited and failed (5xx) leaves the pull request open and the retry posts no second comment and closes; a retry whose comment read is cut posts nothing; the first close of a pull request without a reason comment still posts one. Each fails at `ad823100`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
6. **The tests of the write rules can fail on the rule they name.** (a) Verify first. Read `GitHubCiOperationsTest` (`:144`, every new-operation test builds the provider with `forToken`; `:430-449`), `GitLabCiOperationsTest` (the close tests: `closePostsNoteThenCloses`, `alreadyClosedChangesNothing`, `mergedIsRefused`, `closeNoteFailurePropagates`; `anotherOriginIsRejected` covers checks and cancel only), and the four user-client call sites of `GitHubCiProvider` for create, edit, close and cancel (`:400`, `:416`, `:458`, `:494` at the staging of PLAN-PV-04; the outline names them at `ad823100`). (b) Tests, no production change unless a test shows a defect: through `forApp()` with a distinct user client and a distinct installation client, create, edit, close and cancel each send their request with the user client's credential (the specification's rule: a write takes the user access token, never an installation token); on GitLab, the close of another origin is `REJECTED`, a close whose note failed propagates, a close that failed after its note answers `COMMENT_POSTED_CLOSE_FAILED`, and the retry posts no second note (the retry clause is deliverable 5's code). (c) The proof: each App-path test is shown red by a named mutation in the progress note (the user client replaced by the installation client at the call site), and each new GitLab test by the production line it guards; a test that stays green under its mutation is reported as met by form.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
7. **GitLab `mergeable` makes no claim about ancestry.** (a) Verify first. Read `GitLabCiProvider.STATUS_ANSWERS` (`:747-749`: `mergeable` maps to `Boolean.FALSE`) and `behindOf` (`:776-785`), ADR `provider-ci/014` and its recorded "fallback considered, not taken", `GitLabMergeStatusTest`, the specification of PLAN-PV-11 deliverable 2 as it stands (the fallback: "if the documentation shows nothing, `FALSE` is dropped for every status and only `TRUE` for `need_rebase` remains"; `FALSE` only for a status the documentation shows is reported after the rebase requirement was evaluated), and the GitLab documentation of `detailed_merge_status`. Say in the progress note whether the documentation shows an evaluation order (the lane found none). (b) Unless the documentation shows the order, `mergeable` answers `behind` unknown (`null`), like every other status except `need_rebase`: under the merge-commit method a head behind the base is still `mergeable`, so `FALSE` would overclaim ancestry. The two places that name `mergeable` as `FALSE` (the table and the `behindOf` Javadoc at `:776-777`, and the class Javadoc at `:66`) are corrected, and ADR `014` records the fallback as taken. If the documentation does show the order, the plan says so and builds nothing but the record. (c) The tests: `mergeable` answers `behind` unknown; `need_rebase` still answers `true`; a refusal row that read `mergeable` is unchanged. The test that pinned `FALSE` is replaced. Each new test fails at `ad823100`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
8. **The two majors that the analysis could not show are shown or refuted.** (a) Verify first, both rest on the forge's behaviour. (i) The search scope: `GitHubCiProvider.codeSearch` appends ` org:X` to the raw query (`:580`) and refuses a foreign `org:`, `repo:` or `user:` qualifier by a regular expression bounded by whitespace or the start (`:112`, `:640-646`); a query such as `(org:other`, one with an unclosed quote or one with `a OR b` may swallow or half-bind the appended qualifier. Read the GitHub search documentation for grouping, quoting and `OR` with a qualifier, and say in the progress note what a recorded response shows; where none does, say it is an assumption. (ii) The symlink refusal: `GitHubClient` refuses on the response `type` `symlink` (`:1391`) while GitLab classifies from the parent tree mode; the lane conceded that a link can come back typed `file`. Read the GitHub contents API documentation and `RepositoryFile`'s refusal. (b) (i) The scope is not left to the parser of the forge: a query is accepted only in a form in which the appended qualifier cannot be swallowed (an allow-list of what a granted query may hold: plain terms and quoted phrases with the quotes balanced, no grouping, no `OR` or `NOT`, no qualifier of the organisation, repository or user kind; the outline fixes the list, ADR records it), and any other query is refused before a request is sent. (ii) If the documentation or a recorded response shows that a link can come back typed `file`, the GitHub path adds the second signal (the object mode from the Git trees read of the parent, one bounded read) and refuses a link on either; if it shows that `type` is reliable, the plan says so, builds nothing and records the assumption in the ADR. (c) The tests: each query form named in (a)(i) is refused before any request is sent and the plain query is served with the qualifier appended; a link typed `file` by the recorded response is refused (or the recorded response showing `symlink` is the pin, if the documentation settles it); each new test fails at `ad823100`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `ad823100`, 2026-12-14; PLAN-PV-05 is running and edits `pm-provider-forgejo` and, as it finds smaller, files of `pm-provider-ci`; drop what a merge since then settled and name the commit).
- D1: a complete read with no check is not green and says no check was seen; every cut read of the list is not complete at the level the rule names, on both forges; the rule is written once (each new test fails at `ad823100`).
- D2: a GitHub organisation list read with an installation token is never COMPLETE from a count the token cannot see, an empty list included (each fails at `ad823100`).
- D3: each of the four granted reads carries the organisation-scoped token of its operation class for an App credential (each fails at `ad823100`; the replacement by the repository token turns each red).
- D4: a merge request without an attributable source owner is never "none found, complete"; a subgroup owner and a fork are answered as the contract means (each fails at `ad823100`).
- D5: a retry after a close that left the pull request open posts no second reason, on both forges, and a cut comment read posts nothing (each fails at `ad823100`).
- D6: every App-path write test and every new GitLab close test is shown red by its named mutation or reported as met by form.
- D7: `mergeable` answers `behind` unknown unless the documentation shows the order; the record says which (the new test fails at `ad823100`).
- D8: each of the two points is shown or refuted with the evidence named; a refuted one builds nothing and the assumption is recorded.
- **No claim that outruns the evidence:** a forge behaviour that no recorded response shows is listed as an assumption in the ADR and the landing message; a Done-when met by form (a fixture the code cannot fail) is reported as met by form.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` green; per-module `test -pl` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- A new operation, a renamed operation, a changed credential model (the user token for writes, the installation token for reads), the grant check (`PLAN-CL-69`), and the Forgejo adapter (PLAN-PV-05 builds it, PLAN-PV-08 completes it).
- The minors of the landing records, and the `actions: write` gap of the App list for `ci.cancel-run`.

Owed outside (R24):

- `plan-marshall/plan-marshall-mcp` (the assembly): the exhaustive switches over `Result.Outcome` that name `UNSUPPORTED`, the registration of the providers and the reading of the corrected completeness by the pre-merge barrier.
- The grant check and the `pm-operator grant-access` command line (`PLAN-CL-69`, closure epic): deliverable 3 selects the organisation token; whether the operator granted the organisation is checked there.

Operator decisions owed (R07): none. Settled and not open at the outline: the placing of the items (operator word of 2026-12-14); deliverable 1's rule for `Result.complete` and deliverable 7's fallback are orchestrator decisions at about 75 % and 80 %, overridable by the operator at the outline; deliverables 4 and 8 name their own evidence conditions and build only what the evidence shows.

- **A read that did not see everything is never green and never complete;** a check that was not seen is never green.
- **No new dependency or plugin;** no `pom.xml` is edited. Doubles are EasyMock, provider tests use `@EnableMockWebServer`; no new hand-written double. Test data from `cui-test-generator`, a literal only where it is the contract and the test says so.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The ADR rule (R11):** each new ADR takes the next free number of its module's directory at the outline, renumbered against `origin/main` before finalize and after every rebase. An amended ADR keeps its number. Never assume a number.
- **Condense and point (R05):** a document this plan corrects is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar, read the analysis over plain HTTP (`pullRequest=N`, never `branch=<feature>`). An open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker. Do not suppress a finding inline in place of this route unless the operator has confirmed it.

## Claim Labels

Read at the merges of PLAN-PV-04 (`320e89bb`), PLAN-PV-07 (`6801a58b`) and PLAN-PV-11, and re-checked at `ad823100` (origin/main, 2026-12-14) where stated; the points marked re-read were re-read by the orchestrator at their lines, the rest are the analysis leaves' reading.

- OBSERVED (re-read at `ad823100`): `CheckRuns.green()` is `completeness == Completeness.COMPLETE && checks.stream().allMatch(CheckRuns::passes)` (`CheckRuns.java:170-171`), true for an empty list; `orgRepos` and `codeSearch` of GitHub answer `Result.ok(<value carrying completeness>)` (`GitHubCiProvider.java:562`, `:593`), so `Result.complete` is true beside a cut value; `RepositoryFile.read` answers `Result.ok(...)` (`RepositoryFile.java:125`, `:134`) for the capped and the whole read.
- OBSERVED (re-read at `6801a58b`, partly re-checked at `ad823100`): COMPLETE is `listed >= public_repos + total_private_repos` with `total_private_repos` read by `orElse(0)` (`GitHubClient:1231-1235`), and the Javadoc says the field may be absent for an installation token (`:1219`); no caller of `organisationToken`, `organisationTokenSource`, `GRANTED_READ` or `LABELS_READ` exists in `src/main` (the definitions are `InstallationTokens.java:140-161`).
- OBSERVED (re-read at `320e89bb`, `GitLabCiProvider` lines re-checked at `ad823100`): the GitLab narrowing admits a row without `web_url` and compares the whole namespace path (`GitLabCiProvider:402`, `GitLabClient:910-931`; `sourceOwner` at `GitLabClient:1169`); `commentThenClose` posts the comment, then closes, and folds a failed close into `COMMENT_POSTED_CLOSE_FAILED` (`GitHubCiProvider:483-492`, `GitLabCiProvider:443`); the GitLab test file has no retry-after-failed-close, no `COMMENT_POSTED_CLOSE_FAILED` and no close-origin test; every new-operation test of GitHub builds the provider with `forToken` (`GitHubCiOperationsTest:144`).
- OBSERVED (re-read at `ad823100`): `STATUS_ANSWERS` maps `mergeable` to `Boolean.FALSE` (`GitLabCiProvider.java:747-749`) and the class Javadoc says so (`:66`); the specification's fallback drops `FALSE` for every status when the documentation shows no order (`landings/PLAN-PV-11.md` L2-1).
- OBSERVED (re-read at `6801a58b`): the provider appends ` org:X` to the raw query and refuses foreign qualifiers by a whitespace-or-start-bounded regular expression (`GitHubCiProvider:580`, `:112`, `:640-646`); GitHub refuses a link by the response `type` `symlink` (`GitHubClient:1391`).
- HYPOTHESIS: GitLab's merge-request list gives `web_url` under the TARGET project, so a fork's `headOwner` drops every row (the leaf's reading, not shown by any recorded response); confirm or refute (verify-first, deliverable 4).
- HYPOTHESIS: GitHub's search parser can swallow or half-bind an appended qualifier after an unclosed quote, a group or an `OR`; and the contents API can type a link as `file` (not shown by reading); confirm or refute (verify-first, deliverable 8).
- HYPOTHESIS: the GitLab documentation gives no evaluation order for `detailed_merge_status` (the lane's report); confirm or refute (verify-first, deliverable 7).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts. A point that a merge since then settled is dropped, with the commit named.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CheckRuns.java`
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java`
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/RepositoryFile.java`
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/PullRequestClosure.java`
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/CheckRunsTest.java`
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/ReadCompletenessTest.java`
- `pm-providers/pm-provider-http/src/main/java/de/planmarshall/provider/http/Result.java` (the Javadoc of completeness, deliverable 1)
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubCiProvider.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubClient.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/InstallationTokens.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubCiProviderTest.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubCiOperationsTest.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubClientTest.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/InstallationTokensTest.java`
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabCiProvider.java`
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabClient.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabCiProviderTest.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabCiOperationsTest.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabClientTest.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabMergeStatusTest.java`
- `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc`
- `pm-providers/pm-provider-github/doc/developer/provider-github.adoc`
- `pm-providers/pm-provider-gitlab/doc/developer/provider-gitlab.adoc`
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/014-behind-is-three-valued.adoc`
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/020-an-incomplete-check-read-is-never-green.adoc`
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/021-the-comment-precedes-the-close-and-a-retry-reads-first.adoc`
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/023-a-cut-read-is-incomplete-with-its-bound-and-never-whole.adoc`
- ADRs, one per decision (new; the `NNN` are the next free numbers at the outline, renumbered per R11; the slugs are the outline's):
  - HYPOTHESIS: `pm-providers/pm-provider-gitlab/doc/adr/provider-gitlab/NNN-the-head-owner-is-read-from-the-source-project.adoc` (deliverable 4)
  - HYPOTHESIS: `pm-providers/pm-provider-github/doc/adr/provider-github/NNN-a-granted-query-holds-no-scope-of-its-own.adoc` (deliverable 8)
- HYPOTHESIS: `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubOperation.java` (deliverable 3, if an operation class needs a permission change; none is expected)
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core`, `pm-workflow`, `pm-runtime`, `pm-provider-git`, `pm-provider-forgejo` (PLAN-PV-05's and PLAN-PV-08's), `pom.xml`, `doc/implementation-watch/`, `doc/plans/`.

## Dependencies and Sequencing

- Depends on: PLAN-PV-04, PLAN-PV-07, PLAN-PV-11
- Edge note: this plan corrects the types and operations those three plans merged (`320e89bb`, `6801a58b` and the merge of PLAN-PV-11), which are shipped.
- Overlap: PLAN-PV-05 (running) builds the Forgejo module on the contract types; a shared contract file (`CheckRuns.java`, `CiProvider.java`) is the one place the two meet, and PLAN-PV-08 reads the corrected types when it maps Forgejo's checks. The orchestrator pairs this plan with PLAN-PV-05 only by the disjointness gate (`corpus cross-check`), at the emit.
- PLAN-PV-08 is built after this plan: the orchestrator adds this plan to the dependency bullet of PLAN-PV-08.
- Waits outside this epic: none.
- It unblocks nothing else by itself.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-14-ci-completeness-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
