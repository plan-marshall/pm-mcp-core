# PLAN-PV-02: The closed list of the CI contract's finalize operations and the pull-request observation

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: ci-contract-finalize-operations (tasks 1 and 4's list; the CI-wait record, task 5, is PLAN-CL-18's)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-02-ci-operation-list-and-pr-observe.md` and is queued as one row file, `queue/PLAN-PV-02.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R06, R07, R08, R10, R11, R12, R18, R19, R20. (R10: every claim is proved by a test that fails first; R11: ADR numbers renumbered against `origin/main`; R12: a log record only where a refusal is logged, then asserted by its constant; R14 and R16 do not apply: the contract and two providers only.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc` (the guide of the contract; its table of the operations is the permanent home of the closed list) and the ADR directory `pm-providers/pm-provider-ci/doc/adr/provider-ci/` (next free number at the outline, R11); the provider guides `provider-github.adoc` and `provider-gitlab.adoc`; layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

`CiProvider` carries four operations (`whoami`, `issueView`, `issueComment`, `prView`) and the finalize phase calls more. This plan first closes the open-ended clause of task 4 of the package `ci-contract-finalize-operations` ("every other operation a finalize state names at the act") into a closed list with an owner for each name, guarded by a test, and then builds the first operation of the list, `ci.pr-observe`: the re-observing read of a pull request that the merge, the queue wait and the hand-back all consume, on GitHub and on GitLab. With it, `PullRequest` gains an `author` member (the forge login of the pull request's author) read by each provider, and the provider reports the login of the operator's credential (the authenticated user), so that the closure epic can tell a pull request the operator authored (consumers `PLAN-CL-59` deliverable 3 and `PLAN-CL-60` deliverable 5, which take both values through ports and do not wait on this plan). The merge, the enqueue and the refusal class are PLAN-PV-03's; the checks and the remaining operations are PLAN-PV-04's.

## Provenance

- Old `PLAN-V2-298 D1` (close the clause of task 4): deliverable 1, re-cut at `820d9a5c`: the old list found eight names; the re-grounding added `ci.pr-find` and the four granted reads `ci.labels`, `ci.repo-file`, `ci.org-repos` and `ci.code-search`. The old "document only, before any code" is kept as an order, and the list gains the guard test that keeps it closed once the package file is gone.
- Old `PLAN-V2-298 D2` (`ci.pr-observe`): deliverables 2 (contract, types, GitHub) and 3 (GitLab).
- Closure epic grilling pass 3, I4 (2026-12-11): the `PullRequest` `author` member and the operator's login, folded into deliverables 2 (contract, GitHub) and 3 (GitLab).
- Package `ci-contract-finalize-operations` task 1 (the observation) and task 4's list; the package's Done When names the tests of both.
- Dropped from old 298 D1: the stale head `2ee7d70c` and the "five watch items read" bullet, which moves to PLAN-PV-04 (the plan that builds the operations they guard).
- Owed outside: the Forgejo mapping of `behind` is PLAN-PV-05's (this epic); the routing of `queue_state` and `behind` into finalize states is PLAN-CL-54 and PLAN-CL-55's (`finalize-pipeline-and-merge`, closure epic).

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order; the list first, then the observation. A deliverable not built is said so in the landing message.

1. **Close the clause of task 4: the closed list of the contract's operations, with its guard (documentation first, then one test).** (a) Verify first, at the head of `main`: read every `ci.` operation name the specification names, in `doc/specification/state-catalogue/04-plan-finalize-terminal.adoc`, `05-git-commit-and-push.adoc`, `07-plan-finalize-merge-post-run.adoc`, `08-remediation-units.adoc`, `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc` and `08-remediation-units.adoc`, `phase-workflows/06-finalize-re-entry-and-merge.adoc` and `credentials-and-enrolment/01-provider-credentials.adoc`; the many `ci.`-looking strings that are the suffix of a state name (`remediation-ci.rerun`, `remediation-ci.decide`, …) are no operation. (b) Replace task 4 of `doc/plans/ci-contract-finalize-operations.adoc` and write the table of the operations in the developer guide `provider-ci.adoc` as one closed list with three classes: shipped (`ci.whoami`, `ci.issue-view`, `ci.issue-comment`, `ci.pr-view`); built by this package, each with the specification section that names it (`ci.pr-observe`, `ci.merge`, `ci.enqueue`, `ci.queue-membership`, `ci.checks`, `ci.pr-create` with the body re-render of `finalize.open-pr`, `ci.pr-find` of the push barrier decision); excluded, each with the package or plan that owns it (the four granted reads `ci.org-repos`, `ci.code-search`, `ci.repo-file`, `ci.labels` to `access-grants` task 5, PLAN-PV-07; `ci.watch-checks`, a composite wait over the observations and the check read, to `remediation-units` and `finalize-pipeline-and-merge`). The deliverable settles and states the reason for `ci.pr-create`, `ci.pr-find` and `ci.watch-checks` (the old spec's HYPOTHESIS), and states what the remediation unit's act `remediation.rerun-checks` is (it names no `ci.` operation) and who owns it. The package's trace matrix, its Done When and its index row in `doc/plans/README.adoc` say "the operations of the list". Where the reading finds an operation that the specification names without a section that defines its result, the deliverable stops and reports it to the operator and does not invent the result. (c) The guard: a test of `pm-provider-ci` reads the table of the guide and the `ci.` operation names of the specification files above, and fails when the specification names an operation that is in none of the three classes, or the list names one the specification does not. Fails at `820d9a5c` for `ci.pr-find` and the four granted reads, which the old list did not carry.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation, pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer
2. **The pull-request observation `ci.pr-observe`: the contract and GitHub.** A new operation of `CiProvider` and its result type with `pr_state` (`open`, `merged`, `closed`), `base_branch` (the forge's own base), `queue_state` (`not_queued`, `queued`, `ejected`, `unobservable`), `behind` (`true`, `false` or `null` where the forge reports none), `merge_queue_required` (`true`, `false` or `null`), `merge_commit_sha`, `head_sha` and `observed_at`. The closed values are types of the contract, not strings. GitHub maps the read: `behind` and `queue_state` from the forge's own fields (the GraphQL pull-request read beside the REST one if the REST one does not carry them; the outline settles which and records it in an ADR), `base_branch` from the pull request's base, `merge_queue_required` from the base branch's rule where the credential can read it and `null` where it cannot. The observation re-reads the forge on every call: no cache, no memo, it is the re-observing primitive of the Workflow DSL. A response without a required member is refused as `FAILED`, never defaulted. The author and the operator's login (I4): `PullRequest` (the result of `ci.pr-view`) gains the member `author`, the forge login of the pull request's author, which GitHub maps from `user.login`; and the contract reports the login of the operator's credential, the authenticated user (verify first: `ci.whoami`'s `Identity` already carries `login` and, for a GitHub App, `operatorLogin`; where it serves, the deliverable states which member is the operator's login and builds nothing more for it, else it adds the read). The developer guide section and one ADR per decision taken (the closed values as types, the tri-state, the GraphQL read) are written with the code. Tests with `@EnableMockWebServer`: each of `behind` `true`, `false` and `null`, each `pr_state`, each `queue_state`, two calls reaching the forge twice, a response without a required member; a pull request's `author` read from a fixture response and a response without it refused as `FAILED`; the operator's login for a personal token and for a GitHub App; each fails at `820d9a5c` (the operation and the member do not exist).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **The pull-request observation on GitLab, with the shared fixture table.** The same operation on `GitLabCiProvider`: `pr_state` from the merge request's state and `merged`, `behind` from the merge request's own rebase indication (`null` where GitLab names none), `queue_state` from the merge train where the project uses one, `merge_queue_required` from the train requirement and `null` where GitLab states none, `base_branch` from `target_branch`; the `author` member of `PullRequest` from the merge request's `author.username`, and the operator's login from the authenticated user (`ci.whoami`'s `login`, verify first). A shared fixture table (the pull-request fixture of `pm-provider-ci:tests`, ADR `provider-ci/012`) feeds both adapters one row per observation, so a row added to one forge without the other fails. The guides `provider-gitlab.adoc` and `provider-github.adoc` and the module guide `provider-ci.adoc` name the mapping; `doc/Traceability.adoc` records PM-WF-13 and PM-WF-15 for the observation. Tests: GitLab's `behind` as `true`, `false` and `null`, its `base_branch`, a merge request's `author`, the re-read, the refusal of an incomplete response, the shared table over both forges (the `author` column included); each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `820d9a5c`, the providers and the CI specifications unchanged at `d9f4aa11`; drop what a merge since settled and name the commit).
- D1: task 4 of the package names the closed list; every `ci.` operation a state of the catalogue names at the act is in a class of the list or excluded with its owning package; the guard test fails when the specification and the table disagree (fails at `820d9a5c` for the names the old list lacked); the index row, the trace matrix and the Done When say the same; every link resolves.
- D2: for GitHub a fixture response yields `behind` `true`, `false` and `null`, the forge's own `base_branch`, each `pr_state` and `queue_state`; two calls reach the forge twice; a response without a required member is `FAILED`; a pull request carries its `author` and the operator's login is reported (each fails at `820d9a5c`, or, for a login `ci.whoami` already serves, is reported met by form).
- D3: the same holds for GitLab, the `author` and the operator's login included, and the shared fixture table drives both adapters (each fails at `820d9a5c`).
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a mapping that no recorded forge response shows is listed as unverified and not as met.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` green; per-module `test -pl` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- The merge, the enqueue, the queue membership and the refusal class (PLAN-PV-03); `ci.checks`, `ci.pr-create`, `ci.pr-find` (PLAN-PV-04); the four granted reads (PLAN-PV-07); the Forgejo mapping (PLAN-PV-05).
- The CI-wait record (PLAN-CL-18) and the routing of the observation into the finalize states (`finalize-pipeline-and-merge`, closure epic).
- The use of `author` and the operator's login (the operator-authored exceptions of PLAN-CL-59 deliverable 3 and PLAN-CL-60 deliverable 5, closure epic); the Forgejo mapping of `author` (PLAN-PV-05, as for `behind`).

Owed outside:

- None to another repository: the CLI variants of the provider operations are composed in the provider modules where they exist (`GlabCommands`); the GitHub CLI variant has no composer in this repository at `820d9a5c` and is not asked for here.

Operator decisions owed (R07): none expected. If deliverable 1 finds an operation that the specification names without defining its result, it reports it and stops for that operation.

- Operator (2026-12-11, closure grilling pass 3, I4): `PullRequest` gains an `author` member (the forge login) read by each provider, and the provider reports the login of the operator's credential (the authenticated user); added to deliverables 2 (contract, GitHub) and 3 (GitLab), no new deliverable. Consumers: PLAN-CL-59 deliverable 3 and PLAN-CL-60 deliverable 5, a non-holding wait for them (they take the values through ports).
- **The observation is read-only and never cached.** No operation of this plan writes to a forge.
- **No new hand-written double.** Doubles are EasyMock, provider tests use `@EnableMockWebServer`; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The ADR rule (R11):** the next free number of `pm-providers/pm-provider-ci/doc/adr/provider-ci/` at the outline, renumbered against `origin/main` before finalize and after every rebase. Never assume a number.
- **Whichever of this plan, PLAN-PV-04 and PLAN-CL-18 lands last retires the package** `ci-contract-finalize-operations` and its index row, per Project Setup § Planning the Work; this plan edits the package file and the index row for the list only.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `CiProvider` declares `id`, `whoami`, `issueView`, `issueComment` and `prView` and nothing else (`pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java:55,67,83,107`).
- OBSERVED: the package `ci-contract-finalize-operations` has five tasks; task 4's second half is the open-ended clause (`doc/plans/ci-contract-finalize-operations.adoc`, Tasks); its index row is `open` and relies on nothing (`doc/plans/README.adoc:288-292`).
- OBSERVED: the specification names `ci.pr-observe` (34 places), `ci.merge`, `ci.enqueue`, `ci.queue-membership`, `ci.checks` (`credentials-and-enrolment/01-provider-credentials.adoc:65`), `ci.pr-create` (`state-catalogue/04-plan-finalize-terminal.adoc:180`), `ci.pr-find` (`state-catalogue/05-git-commit-and-push.adoc:134`, `workflow-dsl/06-reusable-sub-workflows.adoc:291`), `ci.watch-checks` (`state-catalogue/08-remediation-units.adoc:207`, `workflow-dsl/08-remediation-units.adoc:220`) and the four granted reads (`01-provider-credentials.adoc:87-90`).
- OBSERVED: the observation's members and closed values are in `doc/specification/store-schemas/02-workflow-state-store.adoc` § Merge Outcome Mapping (`#merge-outcome-mapping`): `pr_state` `open`, `merged`, `closed`; `queue_state` `not_queued`, `queued`, `ejected`, `unobservable`; `behind` and `merge_queue_required` `true`, `false` or `null`.
- OBSERVED: `PullRequest` carries `state`, `title`, `body`, `baseBranch`, `headBranch`, `headSha`, `headRepositoryRef`, `headWritable`, `changedPaths` and `pathCompleteness`, and no author (`PullRequest.java:43-45`); `Identity` of `ci.whoami` carries `login`, `userId`, `tokenKind` and, for a GitHub App, `operatorLogin` (`Identity.java:27-31`).
- OBSERVED: `PullRequest.State` is `OPEN`, `CLOSED`, `MERGED`; `GitHubClient.pullRequest` reads `state`, `base.ref`, `head.sha` and refuses a response without them (`GitHubClient.java:359-395`); `GitLabClient.mergeRequest` exists (`GitLabClient.java:363`).
- HYPOTHESIS: GitHub's REST pull-request read carries neither `behind` nor the queue entry, so the observation needs the GraphQL read (`mergeStateStatus`, `mergeQueueEntry`) — confirm or refute against a recorded response and `GitHubClient.graphql` (`GitHubClient.java:466`) (verify-first, deliverable 2).
- HYPOTHESIS: GitHub reports an ejected pull request through no field of the pull request itself, so `ejected` may need the timeline or be `unobservable` — confirm or refute against the GitHub documentation at the outline; the value `unobservable` is the stated fallback (verify-first, deliverable 2).
- HYPOTHESIS: GitLab's `detailed_merge_status` (`need_rebase`) and the merge-train endpoints give `behind` and `queue_state` — confirm or refute at `GitLabClient` against a recorded response (verify-first, deliverable 3).
- HYPOTHESIS: a test of `pm-provider-ci` can read the specification files and the guide from the repository root the way the parity tests of `pm-core` do (`pm-core/src/test/java/de/planmarshall/core/id/IdentifierSpecificationParityTest.java`); the outline settles the path resolution and, if it cannot be done in this module, places the guard in `pm-core`'s test tree and says so (verify-first, deliverable 1).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java`
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/PullRequestObservation.java` (new; the name is the outline's)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/PullRequest.java` (the `author` member, I4)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/Identity.java` (read; changed only if the operator's login is not served, I4)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/package-info.java`
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/CiOperationListTest.java` (new; the guard of deliverable 1)
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/PullRequestObservationTest.java` (new)
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/testing/generators/PullRequestFixture.java`
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/testing/generators/PullRequestFixtureGenerator.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubCiProvider.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubClient.java`
- `pm-providers/pm-provider-github/src/main/resources/de/planmarshall/provider/github/graphql/pull-request-observation.graphql` (new)
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubCiProviderTest.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubClientTest.java`
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabCiProvider.java`
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabClient.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabCiProviderTest.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabClientTest.java`
- `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc`
- `pm-providers/pm-provider-github/doc/developer/provider-github.adoc`
- `pm-providers/pm-provider-gitlab/doc/developer/provider-gitlab.adoc`
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/013-the-observation-values-are-closed-types-and-behind-is-three-valued.adoc` (new; the number is the next free one at the outline)
- `pm-providers/pm-provider-ci/README.adoc`
- `doc/plans/ci-contract-finalize-operations.adoc`
- `doc/Traceability.adoc` [append]
- `doc/plans/README.adoc` [append]

Not surface (R19): `pm-core` and `pm-workflow` (the CI-wait record and the finalize states are the closure epic's), the Forgejo module, `pom.xml`, the specifications named above (unchanged by this plan), `doc/implementation-watch/` (PLAN-PV-04 dispositions the watch items).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. The old epic's running plans do not touch `pm-providers`.
- It gates PLAN-PV-03, PLAN-PV-04 and PLAN-PV-05 (they add operations to the same files and need the closed list and the observation types).
- Consumers in the closure epic: PLAN-CL-59 deliverable 3 and PLAN-CL-60 deliverable 5 read `author` and the operator's login through ports; they do not wait on this plan to emit, and report their operator-authored branch not built until it lands (I4).
- Overlap: PLAN-PV-03, PLAN-PV-04 and PLAN-PV-07 edit `CiProvider.java`, `GitHubCiProvider.java` and `GitLabCiProvider.java` too; the epic runs them in sequence (PV-02, then PV-03 and PV-04, then PV-07). PLAN-CL-18 (the CI-wait record) shares only the package file `doc/plans/ci-contract-finalize-operations.adoc` and its index row; whichever lands second rebases the package file.
- Milestone: the index row says Milestone 10, outside the window by the operator's decision of 2026-11-10 (Q11); the word of 2026-12-10 stages the work, and emitting it is a separate word.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-02-ci-operation-list-and-pr-observe.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
