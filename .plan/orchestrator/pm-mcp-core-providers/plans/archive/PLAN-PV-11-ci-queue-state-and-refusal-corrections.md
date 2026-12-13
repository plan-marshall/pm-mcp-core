# PLAN-PV-11: The merged CI code is corrected where the landings of PLAN-PV-02 and PLAN-PV-03 found it wrong: the queue state of a pull request that left the queue, the GitLab behind answer, two refusal rows and the evidence claims

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: none (a fix plan; operator word of 2026-12-12 ("1: yes") on the layer-3 majors and the layer-2 major reported by the analysis of `landings/PLAN-PV-03.md`, which carry over four findings of `landings/PLAN-PV-02.md`)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-11-ci-queue-state-and-refusal-corrections.md` and is queued as one row file, `queue/PLAN-PV-11.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. **It runs before PLAN-PV-04 and never beside it**: both edit the same provider classes, the same refusal table and the same ADR directory.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R04, R05, R06, R07, R08, R10, R11, R18, R19, R20. (R10: every correction is proved by a test that fails first at the head of `main`; R11: ADR numbers are placeholders `NNN` renumbered against `origin/main`; R12 does not apply unless a deliverable logs a record; R03 does not apply: no new HTTP call is added.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc` and the provider guides `provider-github.adoc` and `provider-gitlab.adoc` (only where they state a corrected behaviour); the ADR directory `pm-providers/pm-provider-ci/doc/adr/provider-ci/` (next free number at the outline, R11); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The analyses of PLAN-PV-02 (merged `08aaecb8`) and PLAN-PV-03 (merged `bcccd6de`) read the merged code on three layers and found defects that the lanes did not. Four are layer-3 majors or the minor beside them, one is a layer-2 major. All sit in `GitHubCiProvider`, `GitLabCiProvider`, `MergeRefusal`, their tests and ADRs `provider-ci/014`, `016` and `017`, which PLAN-PV-04 extends next. This plan corrects them first, so that PLAN-PV-04 builds on a table and an observation that say what they claim. It adds no operation and changes no contract signature.

## Provenance

- Operator word of 2026-12-12: stage a fix plan for the findings, sequenced before PLAN-PV-04. The findings and their evidence are `landings/PLAN-PV-02.md` (L3-1, L3-2, L3-3) and `landings/PLAN-PV-03.md` (L3-4, L3-5, L2-2; also L2-3 and the `@Builder` deviation as residue of the same surface). Each was re-read by the orchestrator at its line in the merged tree `bcccd6de` before it was recorded; the points below carry those lines.
- Not carried here (kept in the landing records as minors or leads, `default` plan profile): the follow-up read that never compares the head (L3-8), a null head throwing instead of `REJECTED` (L3-9), a `200` merge answer without a body read as `FAILED` (L3-10), the default GraphQL error type read as a refusal (L3-11), GitLab `400` read as a refusal (L3-12), the `mergeQueueEntries` null repository (L3-13), the per-project `merge_methods_allowed` (L3-14), `UNSTABLE` and `HAS_HOOKS` (L3-15), and the points not shown by reading (L3-6, L3-7, L3-16, L3-17). A deliverable that touches one of them anyway says so in the progress note.
- Owed outside: the routing of the twelve classes to their states (PLAN-CL-55 of the closure epic), which reads the table this plan corrects; the closure epic is told through the epic's watches, not by an edit of its spec.

## Deliverables

Four deliverables, one commit per concern, built in the order 1, 2, 3, 4 (the evidence statements last, so they describe the final table). Each one first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **The queue state of a pull request that is no longer open, on both forges.** (a) Verify first. Read `GitHubCiProvider.queueState(payload, queueRequired)` (`GitHubCiProvider.java:447-454` at `bcccd6de`, called at `:295`), `GitLabCiProvider.queueState` (`:416-424`) and `queueMembership` (`:326-328`), and the Merge Outcome Mapping that consumes the observation (`doc/specification/store-schemas/02-workflow-state-store.adoc:74-124`, the row for a pull request that is not open). Say in the progress note which row of the mapping reads the queue state of a pull request that is MERGED or CLOSED, and which value that row needs. If no row reads it, the correction is one of contract consistency between the two forges and the note says so. (b) GitHub: the queue state takes the pull request's state; a MERGED or CLOSED pull request with no queue entry is `NOT_QUEUED` whatever the base's rules say (the pull request cannot be waiting in a queue); an OPEN pull request keeps today's answer (`QUEUED` with an entry, `NOT_QUEUED` when the rules were read and need no queue, `UNOBSERVABLE` otherwise: the ejection is not observable, settled at the grilling of 2026-12-11). A merged pull request that still lists an entry stays `QUEUED` only if the forge says so; the test pins what the fixture says. (c) GitLab: a car found on a page-capped read is `QUEUED` (the value is tested before the completeness), as `queueMembership` already answers; only an absent car on an incomplete read is `UNOBSERVABLE`. The two reads of one forge no longer disagree (L3-3). (d) The tests: for each forge, an OPEN, a MERGED and a CLOSED pull request, with and without an entry, on a base that requires the queue, one that does not and one whose rules could not be read; a found car on a capped page. Each fails at `bcccd6de`. The ADR: the queue state of a pull request that left the queue, recorded as one decision; ADR `provider-ci/014` is amended only where it states the old behaviour.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
2. **GitLab's `behind` answers only what the status proves.** (a) Verify first. Read `GitLabCiProvider.behindOf` (`:430-440`) and ADR `provider-ci/014` (behind is three-valued), and read GitLab's published list of `detailed_merge_status` values and their order of evaluation. Say in the progress note, per status, whether GitLab has evaluated the rebase requirement when it reports that status. No recorded GitLab response exists in this repository for any of them; the answer is the documentation's, and it is listed as an assumption in the ADR. (b) `behind` is `TRUE` for `need_rebase`; it is `FALSE` only for a status that the documentation shows is reported after the rebase requirement was evaluated (the candidate is `mergeable`); for every other status (`conflict`, `blocked_status`, `draft_status`, `not_open`, `ci_must_pass`, `discussions_not_resolved` and the rest), and for the unchecked ones as today, it is `null`, because the status says nothing about ancestry. GitHub's `behindOf` already returns `null` for `BLOCKED`, `DRAFT` and `UNKNOWN`; the two forges now agree on what `null` means. (c) The tests walk every `detailed_merge_status` the adapter names, so a status added later without an answer fails. Each fails at `bcccd6de`. The ADR: amend `provider-ci/014` with the table and the assumption.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **Two refusal rows say what the forge means.** (a) Verify first. Read `MergeRefusal.rows()` (`MergeRefusal.java:128-152`; the first matching row of a forge wins, `bySignature` `:107-114`, so a row's place in the list is part of the table), the follow-ups in both adapters, and ADR `provider-ci/017` (`:69-74` accepts the loop). Read GitHub's published merge refusal messages for a pending and for a failing required status check, and GitLab's for the merge train. Say in the progress note what each shows and what is only assumed. (b) GitHub: a refusal whose text says a required check is failing is `CHECKS_FAILED`, in a row placed BEFORE the `"required status check"` row, so a failing check no longer waits as `CHECKS_PENDING`; the pending rows (`"is expected"`) stay. The candidate fragment is the documentation's wording for a failing required check; the outline reads it and states it. (c) GitLab: "merge trains are not enabled" is `QUEUE_REQUIRED` where the MERGE call is refused (the base requires the queue) and a different member where the ENQUEUE call (the merge-train add) is refused (the queue the dispatch chose is not available, which no retry repairs): the member is `BLOCKED` (hand back, not re-enter), so the state no longer re-dispatches `ci.enqueue` until the retry budget is spent. The table carries what a refusal means per call; how it does so (a column of the row that names the call, or a post-mapping in the adapter) is the outline's smallest change, and the ADR records it. (d) The tests: a failing and a pending required check on GitHub give their two members; the merge-train refusal gives `QUEUE_REQUIRED` on the merge call and `BLOCKED` on the enqueue call; the table-walk tests stay green and walk the new rows. Each fails at `bcccd6de`. The ADR: the two corrections as one decision (the closed class keeps its twelve members and the specification's routing is unchanged), amending `provider-ci/017` where it accepted the loop.
   - Orchestrator decision (2026-12-12, ~70%): the enqueue-side member is `BLOCKED`; the alternatives are `UNKNOWN` (also a hand-back, and says less) and a new member (refused: the class of twelve is the specification's, `07-plan-finalize-merge-post-run.adoc:129`). The operator may override it at the outline.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
4. **The evidence statements say what the evidence is, and two residue minors of the same surface.** (a) Verify first. Read `MergeRefusal.java:143` (the comment "recorded from GitLab's wire messages"), ADR `provider-ci/017` (`:5-8` "the wire messages the module already records"; `:114-116` the assumption list), and ADR `provider-ci/016` (that no recorded response was available). Name, per row of the final table, whether a RECORDED response shows it (in `GitHubClientTest` or `GitLabClientTest`) or it is an assumption. (b) Correct the comment and the ADR: only recorded rows are called recorded; the assumption list names every row without a recorded response (the GitHub `405` texts, the GitLab `405`, `406`, `422` and `400 "not mergeable"` rows, and the GitHub GraphQL head-moved texts `"head branch was modified"` and `"expected head oid"` of `GitHubCiProvider.java:96-97`, which the test `enqueueHeadMoved` fits with the REST `409` sentence); the two ADRs no longer contradict each other. (c) Residue, same surface: the blank-expected-head refusal (`GitHubCiProvider.java:306-309`, the GitLab twins) gets a test per forge and per call; `MergeRefusal.Row` (`MergeRefusal.java:93`, four components) carries `@Builder` as the project's code rule asks, with the rows built through it or through the canonical constructor as the outline finds tidier. (d) The tests of (c) fail at `bcccd6de` (the blank-head test is new coverage and is shown to bite by a matched control: a refusal removed makes it fail).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `bcccd6de`, 2026-12-12); drop what a merge since then settled and name the commit.
- D1: a MERGED and a CLOSED pull request without an entry are `NOT_QUEUED` on GitHub on a base that requires the queue; an OPEN one keeps its answers; a found GitLab car on a capped page is `QUEUED`; the two forges answer the same for the same fixture (each fails at `bcccd6de`).
- D2: `behind` is `TRUE` for `need_rebase`, `FALSE` only for the statuses the documentation shows past the rebase evaluation, and `null` for every other status, shown by a test that walks the adapter's statuses (each fails at `bcccd6de`).
- D3: a failing required check on GitHub is `CHECKS_FAILED`, a pending one `CHECKS_PENDING`; the GitLab merge-train refusal is `QUEUE_REQUIRED` on the merge call and `BLOCKED` on the enqueue call; the table-walk tests walk the new rows (each fails at `bcccd6de`).
- D4: no comment or ADR calls a row recorded that no recorded response shows; the assumption list is complete and the two ADRs agree; the blank-head refusal has a test per forge and call; `MergeRefusal.Row` carries `@Builder`.
- **No claim that outruns the evidence:** a forge answer that no recorded response shows is listed as an assumption in the ADR and the landing message, never as met by a fixture written to fit. A correction that rests on documentation alone says so.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green; per-module `test -pl` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- A new operation, a changed contract signature, a new member of `MergeRefusal` (the twelve are the specification's) and any change of the routing of the classes (PLAN-CL-55).
- The residue minors and leads listed under Provenance, except where D4(c) names one.
- The R05 reduction of `doc/specification/state-catalogue/07-plan-finalize-merge-post-run.adoc` that PLAN-PV-03 did not carry out: it is PLAN-PV-04's condense pass (the specification files are its surface).
- The operations PLAN-PV-04 adds, and the Forgejo provider.

Owed outside (R24): none. The consumers (PLAN-CL-54, PLAN-CL-55, PLAN-CL-56) read the corrected table and observation when they land; the closure epic is told through this epic's Watches.

Operator decisions owed (R07): none. Settled and not open at the outline: the fix plan and its order before PLAN-PV-04 (operator word of 2026-12-12); the enqueue-side member `BLOCKED` is an orchestrator decision, overridable by the operator at the outline.

- **No new dependency or plugin;** no `pom.xml` is edited. Doubles are EasyMock; HTTP tests use `@EnableMockWebServer` with the module's existing dispatcher elements.
- **The ADR rule (R11):** each new ADR takes the next free number of `pm-providers/pm-provider-ci/doc/adr/provider-ci/` at the outline (`017` is the highest at `bcccd6de`), renumbered against `origin/main` before finalize and after every rebase. An amended ADR keeps its number. Never assume a number.
- **Condense and point (R05):** a document this plan corrects is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar, read the analysis over plain HTTP (`pullRequest=N`, never `branch=<feature>`). An open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker. Do not suppress a finding inline in place of this route unless the operator has confirmed it.

## Claim Labels

Read at `bcccd6de` (origin/main, 2026-12-12), each point re-read by the orchestrator at its line.

- OBSERVED: `GitHubCiProvider.queueState` takes the payload and the queue requirement and never reads the pull request's state; with no entry it answers `NOT_QUEUED` only when `Boolean.FALSE.equals(queueRequired)`, otherwise `UNOBSERVABLE` (`GitHubCiProvider.java:447-454`; called at `:295`). GitLab answers `NOT_QUEUED` for the same pull request through its membership read (`GitLabCiProvider.java:416-424`).
- OBSERVED: `GitLabCiProvider.behindOf` answers `null` for an absent, `unchecked`, `checking` or `preparing` status, `TRUE` for `need_rebase`, and `FALSE` for every other status (`GitLabCiProvider.java:430-440`).
- OBSERVED: `GitLabCiProvider.queueState` tests `!membership.complete()` before the value (`:420`), so a found car on a capped page is `UNOBSERVABLE`; `queueMembership` reports it as queued (the leaf's reading of `:326-328`, not re-read).
- OBSERVED: the GitHub row `405 "required status check"` is `CHECKS_PENDING` and comes before any failing-check row; no row of either forge maps to `CHECKS_FAILED` (`MergeRefusal.java:135`). The first matching row of a forge wins (`:107-114`).
- OBSERVED: the GitLab rows `405` and `400` "merge trains are not enabled" are `QUEUE_REQUIRED` (`MergeRefusal.java:144`, `:148`); ADR `provider-ci/017:69-74` accepts that the same refusal repeats on the enqueue until the retry budget is spent.
- OBSERVED: the comment above the GitLab rows says "recorded from GitLab's wire messages" (`MergeRefusal.java:143`); ADR `017:5-8` says the rows rest on "the wire messages the module already records"; ADR `017:114-116` lists "the GitHub `405` texts and the GitLab `400`/`422` texts" as assumptions and omits GitLab `405` and `406`.
- OBSERVED: `HEAD_MOVED_MARKERS` are `"head branch was modified"` and `"expected head oid"` (`GitHubCiProvider.java:96-97`); neither ADR lists them as an assumption.
- OBSERVED: `MergeRefusal.Row` is a public record of four components with no `@Builder` (`MergeRefusal.java:93`).
- OBSERVED: the blank-expected-head refusal exists (`GitHubCiProvider.java:306-309`); the leaf found no test that drives a blank head (not re-read).
- HYPOTHESIS: GitHub words a failing required status check differently from a pending one, and the fragment can be told apart from `"is expected"`; confirm against GitHub's published messages (verify-first, deliverable 3). If it cannot, the plan reports it and keeps the pending row, with the assumption named.
- HYPOTHESIS: GitLab's `detailed_merge_status` documentation orders the rebase evaluation before at least `mergeable`; confirm (verify-first, deliverable 2). If the documentation shows nothing, `FALSE` is dropped for every status and only `TRUE` for `need_rebase` remains.
- HYPOTHESIS: no row of the Merge Outcome Mapping reads the queue state of a MERGED or CLOSED pull request, so deliverable 1 is a consistency correction; confirm (verify-first, deliverable 1).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts. A point that a merge since then settled is dropped, with the commit named.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/MergeRefusal.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubCiProvider.java`
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabCiProvider.java`
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/MergeRefusalTest.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubCiProviderTest.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabCiProviderTest.java`
- `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc`
- `pm-providers/pm-provider-github/doc/developer/provider-github.adoc`
- `pm-providers/pm-provider-gitlab/doc/developer/provider-gitlab.adoc`
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/014-behind-is-three-valued.adoc`
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/016-the-merge-and-the-enqueue-carry-the-expected-head-to-the-forge.adoc`
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/017-the-refusal-class-is-one-closed-type-with-a-table-per-forge.adoc`
- ADRs, one per decision (all new; the `NNN` are the next free numbers at the outline, renumbered per R11; the slugs are the outline's):
  - HYPOTHESIS: `pm-providers/pm-provider-ci/doc/adr/provider-ci/NNN-the-queue-state-of-a-pull-request-that-left-the-queue.adoc` (deliverable 1)
  - HYPOTHESIS: `pm-providers/pm-provider-ci/doc/adr/provider-ci/NNN-a-failing-check-and-an-unavailable-queue-are-refusals-of-their-own.adoc` (deliverable 3)
- HYPOTHESIS: `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubClientTest.java` (only if a recorded response is added for a refusal text)
- HYPOTHESIS: `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabClientTest.java` (the same)
- `doc/Traceability.adoc` [append; lines under the PM-WF-13 section only if a row of it changes]

Not surface (R19): `pm-core`, `pm-workflow` and `pm-runtime`, `pom.xml`, `doc/specification/state-catalogue/07-plan-finalize-merge-post-run.adoc` (PLAN-PV-04's condense pass), `doc/implementation-watch/`, `doc/plans/`.

## Dependencies and Sequencing

- Depends on: PLAN-PV-03
- Edge note: this plan corrects the code and the ADRs PLAN-PV-03 merged (`bcccd6de`) and the observation PLAN-PV-02 merged (`08aaecb8`). Both are shipped.
- **It runs before PLAN-PV-04 and never beside it**: PLAN-PV-04 extends the same classes (`GitHubCiProvider`, `GitLabCiProvider`, `MergeRefusal`), their tests and the ADR directory. The spec of PLAN-PV-04 names this plan as its prerequisite.
- It holds no other plan: PLAN-PV-09 and PLAN-PV-10 are module-disjoint (the git contract). PLAN-PV-10 shares `doc/Traceability.adoc` only.
- Waits outside this epic: none.
- It unblocks nothing in the sibling epics by itself; PLAN-CL-54, PLAN-CL-55 and PLAN-CL-56 read the corrected observation and table when they land.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-11-ci-queue-state-and-refusal-corrections.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
