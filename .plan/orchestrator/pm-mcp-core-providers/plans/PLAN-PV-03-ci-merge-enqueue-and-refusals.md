# PLAN-PV-03: The merge and the enqueue bound to the head, the queue membership and the closed refusal class

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: ci-contract-finalize-operations (tasks 2 and 3)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-03-ci-merge-enqueue-and-refusals.md` and is queued as one row file, `queue/PLAN-PV-03.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R06, R07, R08, R10, R11, R12, R18, R19, R20. (R10: every claim is proved by a test that fails first; R12: a log record only where a refusal is logged, then asserted by its constant.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc` and the provider guides `provider-github.adoc` and `provider-gitlab.adoc`; the ADR directory `pm-providers/pm-provider-ci/doc/adr/provider-ci/` (next free number at the outline, R11), one ADR per decision taken (the head-bound merge, the closed refusal class as a type); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The merge path of the finalize phase calls `ci.merge` or `ci.enqueue`, each bound to the head the pre-merge barrier evaluated, counts an enqueue only from a separate read of the pull request's queue membership, and routes a refusal by one of twelve closed classes. The contract has none of these. This plan builds them on GitHub and GitLab: the clients already hold the forge calls (`GitLabClient.merge` and `mergeTrainAdd`, `GitHubClient.enqueue`), no contract operation wraps them, and no queue-membership read or refusal type exists.

## Provenance

- Old `PLAN-V2-298 D3` (the merge, the enqueue, the queue membership): cut into deliverables 1 (the merge) and 2 (the enqueue with the membership read) because the old item mixed two acts and a read.
- Old `PLAN-V2-298 D4` (the refusal mapped into its closed class): deliverable 3.
- Package `ci-contract-finalize-operations` tasks 2 and 3.
- Owed outside: the routing of every class of `merge.route-refusal` to its state, the choice of `ci.enqueue` or `ci.merge` at `merge.dispatch` and the sync decision over the realized footprint: `finalize-pipeline-and-merge` task 3, PLAN-CL-55 of the closure epic (reads this plan's operations and class).
- Dropped from old 298 D3: the wording "refused and call nothing further" as a separate negative clause; it is the Done when of deliverable 1.

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order. A deliverable not built is said so in the landing message.

1. **`ci.merge`, bound to the expected head SHA.** (a) Verify first: read `GitLabClient.merge` and `GitHubClient`'s REST access (`GitHubClient.java`; no merge call exists there), the specification of `finalize.merge-dispatch` and its outcomes (`doc/specification/state-catalogue/07-plan-finalize-merge-post-run.adoc:121`), and say in the progress note which forge answer means "the head moved" on each forge. (b) A new operation of `CiProvider` taking the pull request, the expected head SHA and the merge method (`squash`, `merge`, `rebase`, the value domain of the project key `merge_method`, `EffectiveConfigKeys.java:72`, as a type of the contract), answering one closed result: merged (with the merge commit id), head moved, or not mergeable with a reason. The expected SHA travels to the forge in the merge request itself where the forge accepts it (GitHub's `sha` of the merge call, GitLab's `sha`), so the bind is the forge's and not a check followed by a call; a forge answer that says the head moved is the head-moved outcome, never a merge. No operation merges on a branch name alone and none merges with an administrator override (the spec's "Deliberate change vs. `plan-marshall`"). A merge method the repository does not allow is a refusal the next deliverable's class names. The developer guide section and the ADR of the head-bound merge are written with the code. Tests with `@EnableMockWebServer`: a merge with the expected head merges; a forge answer for a moved head gives the head-moved result and the mock sees no further request; each merge method reaches the forge as its own request; a pull request on another origin is `REJECTED` before anything is sent; each fails at `820d9a5c` (the operation does not exist).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
2. **`ci.enqueue` and `ci.queue-membership`.** (a) Verify first: read `GitHubClient.enqueue` (`:236`) and `enqueue-pull-request.graphql`, `GitLabClient.mergeTrainAdd` (`:191`), and the Phase Workflows § Cross-Plan Merge Mutex text for what "enqueued" and "enqueued_indeterminate" mean. (b) `ci.enqueue` wraps the existing calls with the same head bind as the merge (GitHub: the pull request's node id and `expectedHeadOid`; GitLab: the merge train with the `sha`). `ci.queue-membership` is its own operation: whether the pull request is in the base branch's queue now (GitHub: the repository's `mergeQueue` entries, a new GraphQL read under `graphql/`, paged; GitLab: the merge train's cars). The result of an enqueue is closed: enqueued (the membership read found the pull request), enqueued_indeterminate (the forge accepted the call and the membership read is empty or failed), head moved, or not mergeable with a reason. An enqueue is counted only from the membership read and never from the return value of the enqueue call, and no test reads membership from the enqueue's answer. The new GitHub operation class `GitHubOperation` gains the read permission set the membership read needs, with its test in `GitHubOperationTest`. Tests with `@EnableMockWebServer`: an accepted enqueue whose membership read lists the pull request is enqueued; an accepted enqueue whose membership read is empty is enqueued_indeterminate; a moved head is refused with no membership read; a membership read of a pull request that is not queued is empty; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **The provider refusal mapped into its closed class.** The twelve members `conflict`, `behind`, `queue_required`, `checks_pending`, `checks_failed`, `review_required`, `blocked`, `draft`, `method_not_allowed`, `closed`, `merged` and `unknown` (`doc/specification/state-catalogue/07-plan-finalize-merge-post-run.adoc:129`) as one closed type of the contract; each GitHub and GitLab refusal of the merge and of the enqueue maps to exactly one member, `closed` and `merged` among the mapped ones, an unrecognised refusal to `unknown`. The mapping is a table per forge that the tests walk, so a refusal added to a provider without a row fails; the not-mergeable results of deliverables 1 and 2 carry the member. The ADR of the closed class as a type is written here, and the guides name the table. `doc/Traceability.adoc` records PM-WF-13 and PM-WF-15 for the three operations. Tests: each recorded refusal fixture of GitHub and of GitLab maps to its member; `closed` and `merged` are mapped; an unrecognised refusal maps to `unknown`; a table-walking test fails when the provider's refusal set has a row too few or too many; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `820d9a5c`, the providers and the CI specifications unchanged at `d9f4aa11`; drop what a merge since settled and name the commit).
- D1: a merge with a head that is not the expected one is refused as head moved and the mock server sees no further request; every merge method reaches the forge; a pull request on another origin is `REJECTED` before anything is sent (each fails at `820d9a5c`).
- D2: queue membership is read by its own operation; an enqueue whose membership read is empty is `enqueued_indeterminate` and not counted as enqueued; no test reads membership from the enqueue's answer (each fails at `820d9a5c`).
- D3: each refusal fixture of GitHub and GitLab maps to its member of the closed class; `closed` and `merged` are mapped; an unrecognised refusal maps to `unknown`; the table-walking test fails when a provider's refusal has no row (each fails at `820d9a5c`).
- **No claim that outruns the evidence:** a forge answer that no recorded response shows (a refusal text) is listed as an assumption in the ADR and the landing message, never as met by a fixture written to fit.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` green; per-module `test -pl` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- The observation (PLAN-PV-02); `ci.checks`, `ci.pr-create`, `ci.pr-find` (PLAN-PV-04); the Forgejo provider (PLAN-PV-05, which has no merge queue to map and decides its own refusals).
- The routing of the refusal class into finalize states, the dispatch choice and the sync decision (PLAN-CL-55).

Owed outside:

- None to another repository.

Operator decisions owed (R07): none. If the outline finds that a forge has no way to bind the expected head to the merge call (a check-then-call race), the deliverable stops for that forge and reports it; it does not weaken the bind.

- **The merge and the enqueue stay head-bound acts.** Each carries the expected head SHA; none acts on a branch name alone; none merges with an administrator override.
- **No new hand-written double.** Doubles are EasyMock, provider tests use `@EnableMockWebServer`; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable;** the new GraphQL document is a new resource.
- **The ADR rule (R11):** the next free number of `pm-providers/pm-provider-ci/doc/adr/provider-ci/` at the outline (after PLAN-PV-02's), renumbered against `origin/main` before finalize and after every rebase. Never assume a number.
- **Condense and point (R05 as carried):** a specification section this plan implements is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `GitLabClient.merge(long iid, String sha)` and `mergeTrainAdd(long iid, String sha)` exist (`pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabClient.java:174,191`); `GlabCommands.merge` and `mergeTrainAdd` compose the CLI vectors (`GlabCommands.java:77,86`).
- OBSERVED: `GitHubClient.enqueue(String pullRequestId, String expectedHeadOid)` posts `enqueue-pull-request.graphql` (`GitHubClient.java:236`, resource at `graphql/enqueue-pull-request.graphql`); `GitHubOperation.MERGE_QUEUE_ENQUEUE` exists (`GitHubOperation.java:37`); no merge call and no queue-membership read exists in `GitHubClient`.
- OBSERVED: no `CiProvider` method or type names merge, enqueue, queue membership or a refusal (`CiProvider.java:55-107`); the project key `merge_method` has the value domain `squash`, `merge`, `rebase` (`pm-core/src/main/java/de/planmarshall/core/config/EffectiveConfigKeys.java:72`).
- OBSERVED: `finalize.merge-dispatch` decides `ci.enqueue` or `ci.merge`, both bound to the expected head, counts "`merged` only from `ci.pr-observe`, an enqueue only from the observed `ci.queue-membership`" and has the outcomes `merged`, `enqueued`, `enqueued_indeterminate`, `head_moved`, `not_mergeable{reason}` (`doc/specification/state-catalogue/07-plan-finalize-merge-post-run.adoc:121-122`); the closed class is at `:129`.
- OBSERVED: `Result.Outcome` has `OK`, `NOT_FOUND`, `REJECTED`, `AUTH_FAILED`, `PERMISSION_DENIED`, `RATE_LIMITED` and `FAILED`; a provider refusal for a stated reason is `REJECTED` (`pm-providers/pm-provider-http/src/main/java/de/planmarshall/provider/http/Result.java:38-58`).
- HYPOTHESIS: GitHub's REST merge call (`PUT /repos/{o}/{r}/pulls/{n}/merge`) accepts `sha` and answers `409` for a moved head and `405` for a method or check refusal — confirm or refute against the GitHub documentation and a recorded response (verify-first, deliverable 1).
- HYPOTHESIS: GitLab's merge-request `merge` answers `409` for a moved `sha` and `405` or `406` for the other refusals, and a merge-train car list gives the membership — confirm or refute against `GitLabClient` and a recorded response (verify-first, deliverables 1 and 2).
- HYPOTHESIS: the GitHub merge-queue entries are readable by `repository.mergeQueue(branch:).entries` with the credential the finalize phase holds — confirm or refute at the outline; if the read needs a permission the spec's App list lacks, the deliverable reports it (verify-first, deliverable 2).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java`
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/MergeMethod.java` (new)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/MergeOutcome.java` (new; the merge and enqueue result, the name is the outline's)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/MergeRefusal.java` (new; the closed class of twelve)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/QueueMembership.java` (new)
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/MergeRefusalTest.java` (new)
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubCiProvider.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubClient.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubOperation.java`
- `pm-providers/pm-provider-github/src/main/resources/de/planmarshall/provider/github/graphql/merge-queue-entries.graphql` (new)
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
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/014-the-merge-and-the-enqueue-carry-the-expected-head-to-the-forge.adoc` (new; the number is the next free one at the outline)
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/015-the-refusal-class-is-one-closed-type-with-a-table-per-forge.adoc` (new; the number is the next free one at the outline)
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core`, `pm-workflow`, the finalize states and the merge routing (PLAN-CL-55), `pom.xml`, the package file and the index row (PLAN-PV-02 edits them; PLAN-PV-04 retires the package).

## Dependencies and Sequencing

- Depends on: PLAN-PV-02
- Waits outside this epic: none.
- PLAN-PV-02 supplies the closed list and the observation types; this plan reads the observation only through the contract (it does not re-derive `queue_state`).
- Overlap: `CiProvider.java`, `GitHubCiProvider.java`, `GitLabCiProvider.java`, `GitHubClient.java` and `GitLabClient.java` are also edited by PLAN-PV-02, PLAN-PV-04 and PLAN-PV-07; the epic runs PV-03 and PV-04 one after the other (parallelization scope 2 would otherwise pair them: the gate refuses the pair). PLAN-CL-55 (the merge path) consumes this plan's operations and class.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-03-ci-merge-enqueue-and-refusals.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
