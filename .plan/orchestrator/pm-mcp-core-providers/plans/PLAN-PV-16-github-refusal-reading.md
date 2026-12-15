# PLAN-PV-16: The GitHub refusal reading: a moved head is read from the head, and the ambiguous `405` no longer rests on the wording of the body

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: none (the specialised leftover plan of the GitHub merge and enqueue refusal reading, R22 point 3 revision s3, 3b: two watches of the PLAN-PV-02 and PLAN-PV-03 layer-1 and layer-3 findings that the `handle-open` run of 2026-12-15 placed; operator word of 2026-12-15: item 10 answer "2", item 11 answer "1", "stage plans accordingly")

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-16-github-refusal-reading.md` and is queued as one row file, `queue/PLAN-PV-16.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It is the leftover plan of this surface: a later major of the GitHub refusal reading is appended to it while it is staged (R22 point 3a). It holds two deliverables.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s3 at the staging of this plan), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R24. (R10: every correction is proved by a test that fails first at the head of `main`, and a test added for behaviour that is already right is proved by a named mutation that turns it red; R11: ADR numbers are placeholders `NNN` renumbered against `origin/main`; R12: a log record only where a deliverable logs, then asserted by its constant.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-github/doc/developer/provider-github.adoc`, and `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc` where the closed class's text changes; the ADR directory `pm-providers/pm-provider-ci/doc/adr/provider-ci/` (ADR `017` is amended in place; a new ADR takes the next free number at the outline, R11; `023` is the highest at `c49620c4c`) and `pm-providers/pm-provider-github/doc/adr/provider-github/` (`001` is the highest at `c49620c4c`, and PLAN-PV-06 and PLAN-PV-08 stage ADRs there too, so no number is assumed); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

When GitHub refuses a merge or an enqueue, the adapter decides what to do next from the class of the refusal. Today two of those decisions rest on the wording of a response body that no recorded response shows: a GraphQL enqueue refusal is read as "the head moved" only if its text contains one of two guessed phrases, and an ambiguous `405` becomes `checks_pending`, `review_required` or `queue_required` only if the body matches one of the table's guessed substrings. A miss costs a hand-back instead of a wait or a re-entry. This plan makes the head and the forge's own state decide: a moved head is read by comparing the head the forge reports with the head the caller expected, and the pending check, the missing review and the queue requirement are read from fields of the observation, with the text rows kept as the fast path that the state confirms. It adds no operation and changes no operation's name.

## Provenance

- Placed by R22 point 3b (revision s3): no staged plan fits. PLAN-PV-08 is at its cap of eight deliverables and reads Forgejo completeness, the GitLab and GitHub cut reads and the App organisation read, not the refusal reading; PLAN-PV-06 is held on PLAN-CL-51 and reads code scanning. So this is the one specialised leftover plan of the GitHub refusal reading.
- Deliverable 1: the watch L3-7 of `landings/PLAN-PV-03.md` (the GitHub enqueue's head-moved texts are guessed; ADR `provider-ci/017` lists them as assumptions since PLAN-PV-11 D4). The operator chose the code change over waiting for a recorded response (`handle-open` item 10, 2026-12-15).
- Deliverable 2: the watch L1-1 of `landings/PLAN-PV-03.md` (one follow-up read cannot repair GitHub's ambiguous `405`). The operator placed it here (`handle-open` item 11, 2026-12-15).
- Not carried here (kept in the epic's Watches): the GitLab half of the PLAN-PV-03 L3-7 watch (GitLab `406` and `422` "cannot be merged" for a non-conflict state, any `409` read as `head_moved`, and the effect of `squash=false` on a project with `squash_option`); each needs a recorded GitLab response, not a code change.
- Owed outside: see Standing Constraints.

## Deliverables

Two deliverables, one commit per concern, built in the order 1 to 2. Each one first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **A moved head on a GitHub enqueue is read from the head, not from a guessed phrase.** (a) Verify first. Read `GitHubCiProvider` (`HEAD_MOVED_MARKERS` at `:112-114`, `headMoved(status, reason)` at `:904-910`: a `409` is a moved head, otherwise the lowered reason is searched for the two markers; `refusedOutcome` at `:899-902`; `enqueue` at `:373-402`, which holds the expected head and sends it), `GitHubClient.enqueue` (`:416-430`: a GraphQL refusal is `WriteAnswer.Refused(0, detail)`), the observation document (`pull-request-observation.graphql`: it already selects `headRefOid`, read into `ObservationPayload.headSha` at `GitHubClient.java:278`), ADR `provider-ci/017` Consequences (the two markers are listed as assumptions, `enqueueHeadMoved` exercises them with the REST `409` sentence) and the test at `GitHubCiProviderTest.java:1838-1850` (it feeds the REST sentence "Head branch was modified. Review and try the merge again." as the GraphQL error). Say in the note whether a recorded GraphQL refusal exists by now; if one does, it is a test resource and the two markers are checked against it. (b) For an enqueue refused with status `0` that the table does not classify, the follow-up observation read (the one read ADR `017` allows, taken once) also decides the moved head: when the observation's `headSha` differs from the expected head the outcome is `MergeOutcome.headMoved()`, whatever the text says; when it equals the expected head the refusal is classified from the observation as before, and a text that contains a marker no longer yields `HEAD_MOVED` by itself. When the follow-up read fails, the markers stay the answer (the present behaviour), and the refusal is otherwise `unknown`, never a guessed member. The `409` of the REST merge stays GitHub's moved-head answer with no follow-up read. Orchestrator decision at about 65 %, overridable by the operator at the outline: the head compare is authoritative when the read succeeded, and the markers are the fallback; the alternative is to keep the markers authoritative and add the compare only for a text that matches nothing. (c) Tests, each failing at `c49620c4c` with a failing run id: an enqueue refused with a text that contains neither marker while the observation reports another head answers `HEAD_MOVED` and reads no membership; the same refusal with an observation reporting the expected head answers its class from the observation and not `HEAD_MOVED`; a marker text with an observation reporting the expected head is not `HEAD_MOVED`; a failed follow-up read leaves the marker decision; the mock server sees exactly one further request in each case. A test for the unchanged `409` merge path holds at `c49620c4c` and is proved by a named mutation. (d) Documentation: ADR `provider-ci/017` is amended in place (the two markers leave the list of assumptions or are marked as the fallback; the one-read rule is restated with the compare) and the GitHub guide states the rule once.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The ambiguous GitHub `405` is classified from the forge's state, not from the wording of its body.** (a) Verify first. Read `GitHubCiProvider.refusalOf` (`:917-934`: the table row first, then for `405`, `422` and status `0` one follow-up observation read) and `refusalOf(ObservationPayload)` (`:936-957`: `CLOSED`, `MERGED`, then `BEHIND`, `DIRTY`, `DRAFT`, `BLOCKED`, `UNSTABLE` as `checks_failed`, `HAS_HOOKS` as `blocked`, anything else `unknown`), the table rows `MergeRefusal.java:138-146` (every GitHub row is a body substring: `is failing`, `required status check`, `is expected`, `review required`, `approving review`, `draft`, `merge queue`, `not allowed`), ADR `provider-ci/017` (every GitHub row's text is an assumption; GitHub's merge state cannot separate a pending from a failing check), `ObservationPayload` (`GitHubClient.java:278-279`: `state`, `baseBranch`, `headSha`, `mergeStateStatus`, `inMergeQueue`, `mergeCommitSha`) and the observation document (it selects no review decision and no check rollup), and `GitHubClient.branchRules` (`:578-600`: the base-rules read that the queue state already uses). Say in the note whether GitHub's GraphQL schema offers `PullRequest.reviewDecision` and the head commit's `statusCheckRollup { state }` as the plan assumes (HYPOTHESIS below), and what the mock responses of the existing observation tests carry. (b) Extend the observation document and `ObservationPayload` with the review decision (`REVIEW_REQUIRED`, `APPROVED`, `CHANGES_REQUESTED` or absent) and the rollup state of the head commit (`PENDING`, `EXPECTED`, `SUCCESS`, `FAILURE`, `ERROR` or absent), and classify the `BLOCKED` merge state from them inside the single follow-up read: a review decision `REVIEW_REQUIRED` is `review_required`; a rollup `PENDING` or `EXPECTED` is `checks_pending`; a rollup `FAILURE` or `ERROR` is `checks_failed`; a `BLOCKED` state with neither is `blocked`; the existing `UNSTABLE` and `HAS_HOOKS` rules keep their answers. The table rows stay the fast path, so a body that matches a row is still classified without the read. `queue_required` is decided at the outline: either the observation's own `mergeQueueEntry` and the rules read `branchRules` (a second request, which amends ADR `017`'s one-read rule) or the table row stays its only source; say which and why in the note. A missing field is `unknown`, never a guessed class. (c) The consumer-visible set of the observation, which `ci.pr-observe` also reads and which stays unchanged: the answer's `state`, `baseBranch`, `headSha`, `behind`, `queueState`, `mergeQueueRequired` and `mergeCommitSha` for an open, a closed, a merged and a queued pull request, a missing `mergeStateStatus`, and a `mergeQueueEntry` that is present or absent; one verification per element, and the new members are never read by `ci.pr-observe`. (d) Tests, each failing at `c49620c4c` with a failing run id: a `405` whose body matches no row, with merge state `BLOCKED` and review decision `REVIEW_REQUIRED`, is `review_required`; the same with a rollup `PENDING` is `checks_pending`, with `EXPECTED` `checks_pending`, with `FAILURE` `checks_failed`; `BLOCKED` with neither is `blocked`; a body that matches a row is classified without the read (request count); an absent review decision and an absent rollup are `unknown` or `blocked` as stated and never a pending class; the observation tests of `ci.pr-observe` hold at `c49620c4c` with the two members present and absent. (e) Documentation: ADR `provider-ci/017` is amended in place (the Consequences paragraph on `UNSTABLE` and the text rows), a new ADR of `provider-github` records the two members of the observation and what they decide, and the guide states the mapping once.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

Out of scope:

- A new operation, a renamed operation, a changed credential model, the GitLab and Forgejo refusal tables, the routing of the twelve classes (PLAN-CL-55 reads the class this adapter returns), and the assembly's mapping of `MergeRefusal` onto `MergeRefusalClass`.
- The GitLab half of the PLAN-PV-03 L3-7 watch (see Provenance).

Owed outside (R24):

- `plan-marshall/plan-marshall-mcp` (the assembly): a recorded GitHub GraphQL enqueue refusal and a recorded `405` body per class from a live run, which would settle the text rows themselves; this plan does not wait for them and keeps the rows as the fast path.
- `PLAN-CL-55` (closure epic): it routes the classes this adapter returns; after this plan a pending check answered by the state reaches it as `checks_pending`.

Operator decisions owed (R07): none. Settled and not open at the outline: the code change over a recorded response and the single leftover plan (operator word of 2026-12-15); deliverable 1's rule that the compare is authoritative when the read succeeded is an orchestrator decision at about 65 %, overridable by the operator at the outline; deliverable 2's `queue_required` source is the outline's own decision and says so in its note.

- **The forge's state decides, the body's wording only confirms.** A refusal is never classified into a specific class from a text the state contradicts.
- **A field the answer lacks is never defaulted into a class;** it is `unknown` or the plain `blocked` the rule above names.
- **No new dependency or plugin;** no `pom.xml` is edited. Doubles are EasyMock, provider tests use `@EnableMockWebServer`; no new hand-written double. Test data from `cui-test-generator`, a literal only where it is the contract (a GraphQL document, a status or a reason text) and the test says so.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The ADR rule (R11):** each new ADR takes the next free number of its module's directory at the outline, renumbered against `origin/main` before finalize and after every rebase. An amended ADR keeps its number. Never assume a number.
- **Condense and point (R05):** a document this plan corrects is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar, read the analysis over plain HTTP (`pullRequest=N`, never `branch=<feature>`). An open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker. Do not suppress a finding inline in place of this route unless the operator has confirmed it.

## Claim Labels

- OBSERVED: the head-moved decision of the GitHub adapter reads two guessed phrases and a `409` — read at `GitHubCiProvider.java` § `HEAD_MOVED_MARKERS` (`:112-114`) and `headMoved` (`:904-910`) at `c49620c4c`
- OBSERVED: a GraphQL enqueue refusal reaches the adapter as `WriteAnswer.Refused(0, detail)` and `enqueue` already holds the expected head — read at `GitHubClient.java` § `enqueue` (`:416-430`) and `GitHubCiProvider.java` § `enqueue` (`:373-402`) at `c49620c4c`
- OBSERVED: the observation document already selects `headRefOid`, read into `ObservationPayload.headSha`; it selects no review decision and no check rollup — read at `pull-request-observation.graphql` and `GitHubClient.java` § `ObservationPayload` (`:278-279`) at `c49620c4c`
- OBSERVED: the existing test feeds the REST sentence as the GraphQL error and records no GraphQL body; ADR `provider-ci/017` lists both markers as assumptions — read at `GitHubCiProviderTest.java:1838-1850` and the ADR's Consequences at `c49620c4c`
- OBSERVED: the follow-up read maps only `BEHIND`, `DIRTY`, `DRAFT`, `BLOCKED`, `UNSTABLE` and `HAS_HOOKS`, so a body that matches no row turns a pending check or a missing review into `blocked` or `unknown` — read at `GitHubCiProvider.java` § `refusalOf` (`:917-957`) and `MergeRefusal.java:138-146` at `c49620c4c`
- OBSERVED: `branchRules` reads the base branch's rules and already feeds the queue state — read at `GitHubClient.java` § `branchRules` (`:578-600`) at `c49620c4c`
- HYPOTHESIS: GitHub's GraphQL `PullRequest.reviewDecision` (`REVIEW_REQUIRED`, `APPROVED`, `CHANGES_REQUESTED`, or null when the base requires no review) and the head commit's `statusCheckRollup { state }` (`EXPECTED`, `ERROR`, `FAILURE`, `PENDING`, `SUCCESS`, or null) exist as the plan reads them and are readable with the credential the observation already uses — confirm or refute against GitHub's GraphQL reference and a live read at the outline (verify-at-outline); a refutation loops back to re-scope deliverable 2
- HYPOTHESIS: a `BLOCKED` merge state with a pending required check carries a rollup `PENDING` or `EXPECTED`, and with a missing review carries `REVIEW_REQUIRED`, so the three classes can be told apart from the state — confirm or refute against a live read at the outline (verify-at-outline)
- HYPOTHESIS: no recorded GraphQL enqueue refusal exists in the repository, the documentation repository or the assembly by the outline — confirm or refute by a search at the outline (verify-at-outline)
- Verify-first clause: each deliverable first re-reads its points at the head of `main`; a point already corrected by another plan is reported, not rebuilt. PLAN-PV-08 deliverables 7 and 8 also touch `GitHubCiProvider.java` and `GitHubClient.java`; read the head of `main` for their state before scoping.

## Expected Surface

- OBSERVED: `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubCiProvider.java` and `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubClient.java`
- OBSERVED: `pm-providers/pm-provider-github/src/main/resources/de/planmarshall/provider/github/graphql/pull-request-observation.graphql`
- OBSERVED: `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubCiProviderTest.java` and `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubClientTest.java`
- OBSERVED: `pm-providers/pm-provider-github/doc/developer/provider-github.adoc`
- OBSERVED: `pm-providers/pm-provider-ci/doc/adr/provider-ci/017-the-refusal-class-is-one-closed-type-with-a-table-per-forge.adoc`
- HYPOTHESIS: `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc` (only where the closed class's text changes; verify-at-outline)
- OBSERVED: `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Edge note: the surfaces it corrects are shipped (PLAN-PV-02, PLAN-PV-03 and PLAN-PV-11).
- Overlaps with: PLAN-PV-08 (`GitHubCiProvider.java`, `GitHubClient.java`, `GitHubCiProviderTest.java`, `GitHubClientTest.java`, `provider-github.adoc`, and an append to `doc/Traceability.adoc`) and PLAN-PV-06 (`GitHubClient.java`, `GitHubClientTest.java`, `provider-github.adoc`, and an append to `doc/Traceability.adoc`); neither is in flight. The orchestrator pairs this plan with either only by the disjointness gate (`corpus cross-check`) at the emit, and a later plan re-grounds against this one's merge.
- Adjacent to: `pm-providers/pm-provider-gitlab` and `pm-providers/pm-provider-forgejo` refusal tables, which stay untouched; PLAN-CL-55 (closure epic) routes the classes this adapter returns and is not a prerequisite.
- Waits outside this epic: none.
- It unblocks nothing else by itself.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-16-github-refusal-reading.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
