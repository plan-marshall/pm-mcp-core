# PLAN-PV-04: The check read, the pull-request create, edit, find and close, the run cancel, and the retirement of the package

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: ci-contract-finalize-operations (task 4, and the retirement with PLAN-CL-18 for task 5)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-04-ci-checks-and-remaining-operations.md` and is queued as one row file, `queue/PLAN-PV-04.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R06, R07, R08, R10, R11, R12, R18, R19, R20. (R10: every claim is proved by a test that fails first; R12: a log record only where a refusal is logged, then asserted by its constant.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc` (the table of the operations, completed) and the provider guides `provider-github.adoc` and `provider-gitlab.adoc`; the ADR directory `pm-providers/pm-provider-ci/doc/adr/provider-ci/` (next free number at the outline, R11); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The rest of the closed list that PLAN-PV-02 fixed: the check read `ci.checks`, which the pre-merge barrier calls at the head of the base branch and which must never report a green it could not see; the pull-request creation with the re-render of its body, which `finalize.open-pr` calls; and the pull-request lookup by head branch, which the push barrier decision calls. It adds the two write operations no plan named: closing a pull request with a comment that names the reason (the plan end's confirmation lets the operator choose it, the branch staying) and cancelling the runs of a head (the hold `overdue` acts `cancel_run`). The plan then holds every provider to the list with one conformance test, gives each of the package's watch items its recorded disposition and, if the CI-wait record has landed, retires the package.

## Provenance

- Old `PLAN-V2-298 D5` (`ci.checks` and "every other operation of the list", open-ended, with the guide and the watch): cut into deliverables 1 (`ci.checks`), 2 (`ci.pr-create` with the body edit), 3 (`ci.pr-find`) and 4 (the conformance guard, the watch dispositions and the retirement).
- Package `ci-contract-finalize-operations` task 4 (`ci.checks` and the operations of the list).
- New work, no old deliverable: `ci.pr-close` and `ci.cancel-run` (deliverable 5), which `state-catalogue/04-plan-finalize-terminal.adoc:337-342` (the plan end's confirmation: the operator chooses whether an open pull request of the plan is closed with a comment naming the reason, the branch staying) and `state-catalogue/01-conventions-generic-conditions.adoc:277` (the hold `overdue` and its acts `observe_now` and `cancel_run`) need and no list of PLAN-PV-02 names. Consumers: PLAN-CL-16 (the plan end, which asks which plan owns the close operation) and PLAN-CL-19 (the overdue acts, which wait on a cancel operation).
- Operations the old D5 left open and the re-grounding named: `ci.pr-create` and `ci.pr-find` (deliverables 2 and 3); `ci.watch-checks` is excluded by PLAN-PV-02's list (owner: `remediation-units` and `finalize-pipeline-and-merge`, PLAN-CL-41 and PLAN-CL-54) and the four granted reads are PLAN-PV-07's.
- Owed outside: the requiredness read of a check that `default:ci-verify` needs (the merge-refused text at `state-catalogue/07-plan-finalize-merge-post-run.adoc:130`) is decided at the outline: where `ci.checks` carries it, it is built here; where the specification places it elsewhere, it is reported to the closure epic's `finalize-pipeline-and-merge` plans.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order (deliverable 5 is built before deliverable 4, whose conformance walk covers its operations; the numbering follows the list of this spec). A deliverable not built is said so in the landing message.

1. **`ci.checks`: the check read with its completeness.** (a) Verify first: read `doc/specification/credentials-and-enrolment/01-provider-credentials.adoc:65` (_Check visibility_), the Pre-Merge Review Barrier text of `finalize-pipeline-and-merge` that calls the read, and `GitHubOperation` (it carries no check or status permission set). (b) A new operation of `CiProvider` that reads the checks of a commit of a repository (the commit the barrier names, the head of the base branch among them): per check its name, its state and its conclusion, and the read's `completeness` as a closed value, `complete` or `incomplete` with the cause. GitHub always attempts the check-run read first; a credential that cannot read check runs (a fine-grained personal access token cannot call the Checks API) gets it refused, and the operation then reads what the credential can see, the commit statuses and the check suites, and answers `incomplete`, which never counts as a green check. GitHub gains the operation class with the permission set `checks: read` and `statuses: read` of the specification's App list; GitLab maps the commit's pipeline jobs and external statuses. A response without a required member is refused, not defaulted; a check run's page cap is `incomplete`, never complete. The guide section and the ADR of the completeness rule are written with the code. Tests with `@EnableMockWebServer`: a credential that can read check runs gives `complete`; one the forge refuses for the Checks API gives `incomplete` from statuses and suites; an all-green but `incomplete` read is not reported as green by the result type's own accessor; a page cap gives `incomplete`; each fails at `820d9a5c` (the operation does not exist).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
2. **`ci.pr-create` and the re-render of a pull request's body.** (a) Verify first: read the `finalize.open-pr` text (`doc/specification/state-catalogue/04-plan-finalize-terminal.adoc:180`: the pull request with the persisted title and body, `edit_pr_body` for a re-fire, a new pull request for one observed closed unmerged, a draft pull request in `finalize.hand-back`), `GitHubCiProvider`'s write path (the user access token of a GitHub App, `userHttp`) and `GlabCommands.createMergeRequest` (`:139`, the CLI vector). (b) Two new operations of `CiProvider`: create a pull request (repository, head branch, base branch, title, body, draft or not) answering the new pull request's reference and URL, and edit the body of a recorded pull request; both write with the credential the specification names for writes (a GitHub App's user access token) and are refused as `REJECTED` on another origin before anything is sent. A create for a branch that already has an open pull request is the forge's refusal, mapped to `REJECTED` with its detail and never to a second pull request. The outbound-text check (a title or body that is credential-shaped) is the server's and is not adapter work. GitLab gains the native create and edit on the merge-request endpoints; the `glab` vector stays as it is. Tests: a created pull request returns its number and URL, a draft one is created as a draft, an existing open pull request is `REJECTED`, an edited body reaches the forge, a write on another origin is `REJECTED` with no request sent; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **`ci.pr-find`: the pull request of a head branch.** (a) Verify first: read the push barrier decision (`doc/specification/state-catalogue/05-git-commit-and-push.adoc:134`) for what it asks (`never_pushed` for a `remote_absent_unverified` branch "for which `ci.pr-find` found no pull request"; a merged pull request makes the branch `remote_absent_landed`) and `workflow-dsl/06-reusable-sub-workflows.adoc:291`. (b) A new operation of `CiProvider`: the pull requests of one head branch of one repository in any state, each as the existing `PullRequest` value's state and reference, the list complete or cut by the page cap with the completeness stated; none found is an empty list, never `NOT_FOUND`. GitHub reads `pulls?head=<owner>:<branch>&state=all`, GitLab the merge requests of the source branch. A fork's head is addressed by its owner. Tests: none, one, and several pull requests of a branch (open, closed unmerged and merged among them) are listed with their state; a page cap is reported as incomplete; a branch on another origin is `REJECTED` before a request is sent; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
4. **The conformance guard, the watch dispositions and the retirement of the package.** (a) A test walks the closed list of the guide's table (PLAN-PV-02 deliverable 1): every operation classed "built by this package" has a method on `CiProvider`, an implementation on `GitHubCiProvider` and `GitLabCiProvider`, and a mapping test on each, and a method on `CiProvider` that the list does not name fails the test; it holds for the shipped four and the operations of PLAN-PV-02, PLAN-PV-03 and this plan. (b) Each watch item of the package's Done When is read at the head and given its recorded disposition (deleted where a named test covers its guard, rewritten to its remainder, or kept for another package): `PM-WATCH-LIFE-2`, `PM-WATCH-CLI-7`, `PM-WATCH-STORE-3`, `PM-WATCH-STORE-48`, `PM-WATCH-STORE-51`, and the items of `doc/implementation-watch/phase-workflows.adoc` anchored to the sections the tasks name. (c) The package: if the CI-wait record (PLAN-CL-18) has landed at the head, this deliverable deletes `doc/plans/ci-contract-finalize-operations.adoc`, removes its row from `doc/plans/README.adoc` and drops the package from every row's _Depends on_ cell that names it; if it has not, the package file records that tasks 1 to 4 are built and the row names task 5 as the remainder, and the landing says which. The module guide `provider-ci.adoc` is completed and `doc/Traceability.adoc` records PM-WF-13 and PM-WF-15 for the package. Tests: the conformance test with its matched negative controls (a list row naming an operation `CiProvider` lacks fails; a `CiProvider` method no row names fails); it is a coverage guard, green at the end of the plan, and is reported as such.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: implementer

5. **`ci.pr-close` and `ci.cancel-run`: the two write operations of the plan end and of the overdue hold.** (a) Verify first: read `state-catalogue/04-plan-finalize-terminal.adoc:337-342` and `01-conventions-generic-conditions.adoc:277` for what each caller needs (the reason text, whether the branch stays, which runs a cancel names), the closed list of PLAN-PV-02 deliverable 1 (add the two rows, "built by this package"), the write-credential rule of the operations of PLAN-PV-03 (the App's user access token, the origin pinned, `REJECTED` on another origin), and `GitHubOperation`/`GitLabClient` for the existing write path; say in the progress note whether the specification already names either operation (the claim labels say it does not). (b) `CiProvider` gains `ci.pr-close` over a pull request number and a reason text: the comment naming the reason is posted first, then the pull request is closed, never merged, and the head branch is left alone; a pull request already closed is answered as that and changes nothing; a merged one is `REJECTED` and not touched; a comment that was posted and a close that failed is reported as such and a retry posts no second comment (the retry reads the state first). `ci.cancel-run` over a head commit cancels the runs of that head that are still in progress or queued and answers the runs it cancelled, the runs already finished and the runs it could not cancel with their cause; it cancels no run of another head and none of a finished run. GitHub: the pull request is closed with `PATCH /repos/{o}/{r}/pulls/{n}` and `state: closed` after the comment (`POST .../issues/{n}/comments`), runs are cancelled with `POST /repos/{o}/{r}/actions/runs/{id}/cancel` over the runs listed for the head; GitLab: the merge request is closed with `PUT .../merge_requests/{iid}` and `state_event: close` after the note, pipelines are cancelled with `POST /projects/{id}/pipelines/{id}/cancel`. Both operations are write operations with the permission set of the specification's App list (the outline names the member the list lacks, if any, and reports it to the operator, R07). The guide section and the ADR (the comment precedes the close; a retry reads first) are written with the code. Tests with `@EnableMockWebServer`: a pull request closed after its comment, an already closed one, a merged one refused, a retry after a failed close posting no second comment, a cancel over three runs of two heads touching only the named head's unfinished runs, a run that cannot be cancelled reported with its cause, a call against another origin `REJECTED`; each fails at `820d9a5c` (the operations do not exist).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `820d9a5c`, the providers and the CI specifications unchanged at `d9f4aa11`; drop what a merge since settled and name the commit).
- D1: `ci.checks` against a credential that cannot read check runs reports `completeness: incomplete` and the result is never read as green; a page cap is `incomplete` (each fails at `820d9a5c`).
- D2: a pull request is created and its body edited on GitHub and on GitLab; an existing open pull request for the branch is `REJECTED` and no second one is created (each fails at `820d9a5c`).
- D3: `ci.pr-find` lists none, one and several pull requests of a branch with their state and reports a cut list as incomplete (each fails at `820d9a5c`).
- D4: the conformance test is green over the whole list (the rows of D5 included); each of the package's watch items carries its recorded disposition; the package is retired or its remainder is named, as the landing states; every link resolves.
- D5: a pull request is closed with its reason comment and its branch left, a retry posts no second comment, a merged one is refused; a cancel touches only the unfinished runs of the named head (each fails at `820d9a5c`).
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a forge behaviour that no recorded response shows (what the Checks API answers for a fine-grained token) is listed as an assumption.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` green; per-module `test -pl` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- The pre-merge barrier's use of `ci.checks` and the baseline comparison (PLAN-CL-56 and PLAN-AR-11); the composite wait `ci.watch-checks` (PLAN-CL-54); the four granted reads (PLAN-PV-07); the Forgejo mapping (PLAN-PV-05).
- The CI-wait record (PLAN-CL-18); the Forgejo mapping of `ci.pr-close` and `ci.cancel-run` (PLAN-PV-08); the plan end's and the overdue hold's own logic (PLAN-CL-16, PLAN-CL-19).

Owed outside:

- None to another repository.

Operator decisions owed (R07): none expected. If the specification places the requiredness of a check in `ci.checks`'s result and no section defines its shape, the deliverable stops for that member and reports it.

- **A check that was not seen is never green.** The result type has no accessor that reads an `incomplete` read as passing.
- **No new hand-written double.** Doubles are EasyMock, provider tests use `@EnableMockWebServer`; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The ADR rule (R11):** the next free number of `pm-providers/pm-provider-ci/doc/adr/provider-ci/` at the outline (after PLAN-PV-02's and PLAN-PV-03's), renumbered against `origin/main` before finalize and after every rebase. Never assume a number.
- **Condense and point (R05 as carried):** a specification section this plan implements is reduced to what the code does not state; watch items follow D4.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `CiProvider` carries no check, create or find operation (`pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java:55-107`); `GitHubOperation` has no check or status permission set (`pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubOperation.java:27-40`).
- OBSERVED: the check visibility rule (`doc/specification/credentials-and-enrolment/01-provider-credentials.adoc:65`): `ci.checks` always attempts the Checks read, a refused read falls back to statuses and check suites and reports `completeness: incomplete`, "which never counts as a green check"; the App's permission list includes `checks: read` and `statuses: read` (`:67`).
- OBSERVED: `finalize.open-pr` creates the pull request with the persisted title and body, re-renders a recorded open one with `edit_pr_body` and appends a new pull request for one observed closed unmerged (`doc/specification/state-catalogue/04-plan-finalize-terminal.adoc:180`); the push barrier decision names `ci.pr-find` (`state-catalogue/05-git-commit-and-push.adoc:134`).
- OBSERVED: `GlabCommands.createMergeRequest` composes the CLI create vector (`GlabCommands.java:139`); `GitLabClient` has no native create or edit of a merge request (`GitLabClient.java`, public methods at `:174-429`).
- OBSERVED: the package's Done When names the watch items `PM-WATCH-LIFE-2`, `PM-WATCH-CLI-7`, `PM-WATCH-STORE-3`, `PM-WATCH-STORE-48` and `PM-WATCH-STORE-51` (`doc/plans/ci-contract-finalize-operations.adoc`, Done When).
- HYPOTHESIS: the requiredness of a check ("the requiredness read at `default:ci-verify`", `state-catalogue/07-plan-finalize-merge-post-run.adoc:130`) is a member of the `ci.checks` result or of another operation — confirm or refute against `doc/specification/phase-workflows/06-finalize-re-entry-and-merge.adoc` and the state catalogue (verify-first, deliverable 1).
- HYPOTHESIS: GitHub's REST `POST /repos/{o}/{r}/pulls` and `PATCH /repos/{o}/{r}/pulls/{n}` serve create and body edit with the App's user access token, and GitLab's `POST /projects/:id/merge_requests` and `PUT .../merge_requests/:iid` serve GitLab — confirm or refute against the documentation and a recorded response (verify-first, deliverable 2).
- HYPOTHESIS: neither `ci.pr-close` nor `ci.cancel-run` is in the specification's operation list (`doc/specification/` names the closing and the cancelling in the plan end and the hold only as acts); verify first (deliverable 5) and, if a list does name them, take its row.
- HYPOTHESIS: GitHub's `PATCH .../pulls/{n}` with `state: closed` and `POST .../actions/runs/{id}/cancel`, and GitLab's `PUT .../merge_requests/{iid}` with `state_event: close` and `POST .../pipelines/{id}/cancel`, serve the two operations with the App's user access token; confirm against the documentation and a recorded response (verify-first, deliverable 5).
- HYPOTHESIS: GitHub's `GET /pulls?head=owner:branch&state=all` finds a fork's pull request by the head owner prefix — confirm at the outline (verify-first, deliverable 3).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java`
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CheckRuns.java` (new; the check read's result, the name is the outline's)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/PullRequestCreation.java` (new; the create input)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/PullRequestLookup.java` (new; the find result)
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/CiOperationConformanceTest.java` (new; deliverable 4)
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/CheckRunsTest.java` (new)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/RunCancellation.java` (new; the result of `ci.cancel-run`, the name is the outline's)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/PullRequestClosure.java` (new; the result of `ci.pr-close`)
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubCiProvider.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubClient.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubOperation.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubCiProviderTest.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubClientTest.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubOperationTest.java`
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabCiProvider.java`
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabClient.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabCiProviderTest.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabClientTest.java`
- `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc`
- `pm-providers/pm-provider-github/doc/developer/provider-github.adoc`
- `pm-providers/pm-provider-gitlab/doc/developer/provider-gitlab.adoc`
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/016-an-incomplete-check-read-is-never-green.adoc` (new; the number is the next free one at the outline)
- `doc/plans/ci-contract-finalize-operations.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/implementation-watch/runtime-lifecycle.adoc`
- `doc/implementation-watch/credentials-and-enrolment.adoc`
- `doc/implementation-watch/store-schemas.adoc`
- `doc/Traceability.adoc` [append]
- `doc/plans/README.adoc` [append]

Not surface (R19): `pm-core` and `pm-workflow` (the CI-wait record and the finalize states), `pm-provider-forgejo`, `pom.xml`, the specifications.

## Dependencies and Sequencing

- Depends on: PLAN-PV-02, PLAN-PV-03
- Sequencing note: deliverable 5 reads the write-credential and origin rule PLAN-PV-03 fixes for the merge operations.
- Waits outside this epic: PLAN-CL-18 (the CI-wait record, task 5) only for the retirement in deliverable 4; the plan runs without it and names the remainder.
- Overlap: PLAN-PV-03 and PLAN-PV-07 edit the same provider files; PV-03 and PV-04 are sequenced (the epic's scope of 2 must not pair them). The package file and its index row are shared with PLAN-PV-02 (edited first) and PLAN-CL-18; whichever of this plan and PLAN-CL-18 lands last retires the package.
- It gates PLAN-CL-56 (the barrier reads `ci.checks`) and PLAN-AR-11 (the baseline separation reads the provider's result on the base). Its deliverable 5 gates PLAN-CL-16 (`ci.pr-close` for the plan end's choice) and PLAN-CL-19 (`ci.cancel-run` for the overdue act `cancel_run`): the orchestrator adds both edges and drops their open question of who owns the operation.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-04-ci-checks-and-remaining-operations.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
