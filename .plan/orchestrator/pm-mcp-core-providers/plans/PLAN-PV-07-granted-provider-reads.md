# PLAN-PV-07: The granted organisation and foreign-repository reads of the CI contract

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: access-grants (task 5)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-07-granted-provider-reads.md` and is queued as one row file, `queue/PLAN-PV-07.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R06, R07, R08, R10, R11, R12, R18, R19, R20. (R10: the guard of the watch item is proved by tests that fail first, with matched controls; R12: a log record only where a deliverable logs.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc`, `provider-github.adoc` and `provider-gitlab.adoc`; the ADR directory `pm-providers/pm-provider-ci/doc/adr/provider-ci/` (next free number at the outline, R11); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A plan may read beyond its own repository: the repositories of an organisation or group, a code search over it, one file of a foreign repository at a ref, and the label list of a repository. The specification fixes four read operations of the CI provider contract for them, each answered with a `completeness` (`complete`, or `incomplete` with the bound that cut it), each refused for a rate limit with the instant the limit resets, and each run only under an operator grant that names its target. This plan builds the four on GitHub and GitLab in the provider modules. The grant record, its three stores and the check that refuses an access without a grant are PLAN-CL-69's; here the provider takes a target the caller has already checked, and answers what the forge shows, never a cut result as a whole one.

## Provenance

- Package `access-grants` task 5 (the granted provider reads: "the grant check, completeness and rate limit of § Cross-Repository Reads"): re-cut at `820d9a5c`. The grant check belongs to PLAN-CL-69 (`runtime.workspace`, which no provider module may depend on); the provider half is completeness, the rate limit and the narrowing of the credential to the granted repositories: deliverables 1 to 3, cut by operation.
- The four operations were named without an owner by the closed list of PLAN-PV-02 (class: excluded, owner `access-grants` task 5): `ci.org-repos`, `ci.code-search`, `ci.repo-file`, `ci.labels`.
- Watch item `PM-WATCH-CLI-31`: the provider-fake half of its guard (a list beyond the page bound, a search with the provider's incomplete-results flag, an organisation with repositories outside the App's installation, each `completeness: incomplete` with its bound) is deliverables 1 to 3's tests; its grant half (`grant_missing` without a grant, a `--org` grant that opens no other organisation) is PLAN-CL-69's. The item is rewritten to the grant half here and deleted by PLAN-CL-69, or deleted by whichever lands second.
- Owed outside: the Forgejo mappings of the four operations (the specification says "GitHub, Forgejo" for the organisation list): no plan of the three epics carries them (PLAN-PV-05 maps the observation only); reported to the orchestrator. The level-1 validator that file contents, issue texts and search excerpts pass before a model sees them (`PM-SEC-1`) is the consumer's, not an adapter's.

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order. A deliverable not built is said so in the landing message.

1. **The completeness type, the credential narrowing, `ci.org-repos` and `ci.labels`.** (a) Verify first: read `doc/specification/credentials-and-enrolment/01-provider-credentials.adoc` § Cross-Repository Reads (`:81-94`), `InstallationTokens` (a token is minted for one repository name at `InstallationTokens.java:98-110`, `mint` sends `repositories: [one]`), `Result` (`RATE_LIMITED` with `resetAt`, `complete`) and `PagedResult`, and say in the progress note how a granted read of several repositories gets its token. (b) The contract gains the typed target of a granted read (an organisation or group, or one repository, as the grant names it: the value the caller has already checked, never a path string) and one closed completeness of a read: `complete`, or `incomplete` with the bound that cut it, `page_cap` (the server's compiled page bound), `provider_result_cap` (the provider's cap on results or its incomplete-results flag) or `not_visible` (repositories the credential cannot see, where the provider reports them). `ci.org-repos` returns the repositories of an organisation (GitHub) or group (GitLab) with the completeness; `ci.labels` the label list of a repository, which needs no grant for the project's own repository. A GitHub App reads with an installation token narrowed to `metadata: read` and `contents: read` on the granted repositories: `InstallationTokens` mints a token for a list of repositories where the grant names several, and a repository outside the App's installation is `not_visible` and never an error. A read the forge refuses for its rate limit is `RATE_LIMITED` with `resetAt` from the forge's answer and absent where it names none, and is not retried by itself. An `incomplete` result is a value of the type and never an empty list. The guides and one ADR per decision taken (the completeness type, the multi-repository token) are written with the code. Tests with `@EnableMockWebServer`: an organisation list beyond the page bound is `incomplete` with `page_cap`; an organisation with repositories outside the installation is `incomplete` with `not_visible`; a rate-limited read carries `resetAt` and is not retried; the labels of a repository; a target on another origin is `REJECTED` before a request is sent; the token for two granted repositories names both; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
2. **`ci.code-search`.** A code search restricted to an organisation or group, on GitHub (the code search endpoint with the organisation qualifier) and on GitLab (the group's blob search). The result is the matches with their repository, path and excerpt and the completeness of deliverable 1: the provider's incomplete-results flag and its cap on search results are `incomplete` with `provider_result_cap`; a GitLab instance whose group search is unavailable answers `REJECTED` with the provider's reason and never an empty result. The search excerpts are external text and the result type marks them as such. The guides and the ADR of the search's incompleteness are written with the code. Tests: a search with the provider's incomplete-results flag is `incomplete` with `provider_result_cap`; a search cut by the server's page bound is `incomplete` with `page_cap`; a complete search is `complete`; a search outside the granted organisation is refused before a request is sent; GitLab's unavailable group search is `REJECTED`; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **`ci.repo-file` and the watch item's remainder.** One file of a repository outside the project at a named ref, on both forges (GitHub's contents read, GitLab's repository-file read): the bytes or text of the file and its object identity, the ref resolved, a directory, a symbolic link or a submodule answered as a closed refusal and never followed, a file over the size the forge returns inline answered as `incomplete` with `provider_result_cap` (not as a cut file). The file's content is external text and is marked as such. With this deliverable `PM-WATCH-CLI-31` is rewritten to its grant half (the part that is PLAN-CL-69's) or deleted if PLAN-CL-69 has landed, and `doc/Traceability.adoc` records PM-SEC-2 and PM-EXEC-5 for the four reads. Tests: a file at a ref, a ref that does not resolve, a directory, a link, a submodule and an oversized file each give the stated result; a path with a traversal segment is refused before a request is sent; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `820d9a5c`, the providers and the specification of the reads unchanged at `d9f4aa11`; drop what a merge since settled and name the commit).
- D1: an organisation list beyond the page bound, an organisation with repositories outside the installation and a rate-limited read each give the stated `completeness` or `RATE_LIMITED` with `resetAt`; `ci.labels` reads a label list; the token for two granted repositories names both (each fails at `820d9a5c`).
- D2: a search with the provider's incomplete-results flag is `incomplete` with `provider_result_cap`; a complete search is `complete`; GitLab's unavailable group search is `REJECTED` (each fails at `820d9a5c`).
- D3: each case of the file read gives its stated result; `PM-WATCH-CLI-31` carries its recorded disposition and its remainder names the grant half (each fails at `820d9a5c`).
- **No claim that outruns the evidence:** a forge behaviour no recorded response shows (a search cap, an incomplete-results flag) is listed as an assumption; the grant refusal (`grant_missing`) is not tested here and is reported as PLAN-CL-69's.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` green; per-module `test -pl` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- The grant record, the stores, the operator act, the check that refuses an access without a grant and its hold `grant_missing` (PLAN-CL-69 and the workflow engine): a provider module relies on no module that holds the grant, and this plan adds none.
- The Forgejo mappings of the four reads; the level-1 validator of external text; any write operation.

Owed outside:

- `plan-marshall/plan-marshall-mcp`: the operator CLI `pm-operator grant-access` and the wiring that puts the grant check in front of these operations.
- No other repository.

Operator decisions owed (R07): none expected. The permission the GitHub App needs for a code search over an organisation is read from the specification (`metadata: read`, `contents: read`); if the outline finds GitHub's code search needs more, the deliverable stops for that operation and reports it.

- **A cut result is never a whole one.** No operation returns a list that the page bound, the provider's cap or the credential's visibility shortened without saying so in its `completeness`.
- **A foreign read carries no wider credential than its target.** The installation token is narrowed to the granted repositories and to read permissions only.
- **No new hand-written double.** Doubles are EasyMock, provider tests use `@EnableMockWebServer`; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The ADR rule (R11):** the next free number of `pm-providers/pm-provider-ci/doc/adr/provider-ci/` at the outline (after PLAN-PV-02 to PLAN-PV-04's), renumbered against `origin/main` before finalize and after every rebase. Never assume a number.
- **Condense and point (R05 as carried):** the implemented prose of § Cross-Repository Reads is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: the specification fixes four read operations beyond the project's own repository, served by both variants: `ci.org-repos`, `ci.code-search`, `ci.repo-file`, `ci.labels` (`doc/specification/credentials-and-enrolment/01-provider-credentials.adoc:87-90`); every result carries `completeness` with the bounds `page_cap`, `provider_result_cap` and `not_visible`, and a rate-limited read fails with `rate_limited` and `resets_at` (`:94`).
- OBSERVED: `CiProvider` has none of the four (`pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java:55-107`).
- OBSERVED: `InstallationTokens` mints a token for one repository: the cache key holds one repository name and `mint` sends `repositories: [one]` (`pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/InstallationTokens.java:98-110, 132-136`).
- OBSERVED: `Result` carries `complete` and, for `RATE_LIMITED`, `resetAt` (`pm-providers/pm-provider-http/src/main/java/de/planmarshall/provider/http/Result.java:24-58`).
- OBSERVED: the grant check lives in `pm-runtime` package `runtime.workspace` and the record in `core.store` (`doc/plans/access-grants.adoc`, Where), and the rule forbids a provider module to depend on `pm-runtime` (`CLAUDE.md`, Dependency Rules).
- OBSERVED: the guard of the watch item is `PM-WATCH-CLI-31` with provider fakes for both providers and a grant half (`doc/implementation-watch/credentials-and-enrolment.adoc:142-155`).
- HYPOTHESIS: GitHub's organisation repository list pages by `Link` and its code search reports `incomplete_results`; GitLab's group projects list pages by `Link` and its group blob search needs advanced search on some instances — confirm or refute against the forge documentation and recorded responses (verify-first, deliverables 1 and 2).
- HYPOTHESIS: the contents read of GitHub and the file read of GitLab return a file up to a size inline and an indication beyond it, so "oversized" is observable — confirm or refute against recorded responses (verify-first, deliverable 3).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java`
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/GrantedTarget.java` (new; the typed target of a granted read)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/ReadCompleteness.java` (new; the closed completeness with its bound)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CodeSearchMatch.java` (new)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/RepositoryFile.java` (new)
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/ReadCompletenessTest.java` (new)
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubCiProvider.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubClient.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubOperation.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/InstallationTokens.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubCiProviderTest.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubClientTest.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubOperationTest.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/InstallationTokensTest.java`
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabCiProvider.java`
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabClient.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabCiProviderTest.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabClientTest.java`
- `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc`
- `pm-providers/pm-provider-github/doc/developer/provider-github.adoc`
- `pm-providers/pm-provider-gitlab/doc/developer/provider-gitlab.adoc`
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/017-a-cut-read-is-incomplete-with-its-bound-and-never-whole.adoc` (new; the number is the next free one at the outline)
- `doc/specification/credentials-and-enrolment/01-provider-credentials.adoc`
- `doc/implementation-watch/credentials-and-enrolment.adoc`
- `doc/plans/access-grants.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core` (`core.store`, the grant record), `pm-runtime` (`runtime.workspace`, the grant check), `pm-workflow` (the hold), the operator CLI, `pm-provider-forgejo`, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-PV-04
- Waits outside this epic: PLAN-CL-69 (the grant record and its check) is the other half of the package task and the owner of the grant half of `PM-WATCH-CLI-31`; this plan builds without it (the provider takes a target the caller has checked) and the consumer wires the check in front. Whichever of this plan and PLAN-CL-69 lands last retires the package `access-grants` per Project Setup § Planning the Work (the package's other tasks are PLAN-CL-69's).
- Overlap: `CiProvider.java`, the two `*CiProvider.java`, the two clients and `GitHubOperation.java` are also edited by PLAN-PV-02, PLAN-PV-03, PLAN-PV-04 and PLAN-PV-06. The register carries no `Relies on` edge for this plan; the honest order, because the shared files make the gate refuse any pair, is after PLAN-PV-04 (the closed list of PLAN-PV-02 also fixes that these four operations are this plan's). The orchestrator decides whether to add the edge.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-07-granted-provider-reads.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
