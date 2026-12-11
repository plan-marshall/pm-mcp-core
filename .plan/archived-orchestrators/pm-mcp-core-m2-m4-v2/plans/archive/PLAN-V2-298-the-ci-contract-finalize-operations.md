# PLAN-V2-298: The CI contract of the finalize operations: the pull-request observation, the merge and the enqueue bound to the head, the refusal class and the checks (tasks 1 to 4 of the package `ci-contract-finalize-operations`)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-09
origin: the finding of the fourth act of 2026-12-10 that tasks 1 to 4 of the package `ci-contract-finalize-operations` are unbuilt and had no owner (task 5, the CI-wait record, is PLAN-V2-293), staged on the operator's word of 2026-12-10 ("yes"), with the open-ended "every other operation" clause of task 4 closed first, as the operator's question put it.
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-298-the-ci-contract-finalize-operations.md` and is queued as one row file, `queue/PLAN-V2-298.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: every claim is proved by a test that fails first; R11: ADR numbers renumbered against `origin/main`; R12: a log record is expected only where a refusal is logged, and then asserted by its constant; R14 and R16 do not apply: the contract and the two providers only.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-ci/doc/developer/` (a guide of the contract's finalize operations; the module's README links it) and the ADR directory of `pm-provider-ci` (next free number at the outline), one ADR per decision taken (the closed class as a type, the head-bound merge). The package file `doc/plans/ci-contract-finalize-operations.adoc` and its index row are edited by Deliverable 1 only, in this plan's own pull request. Layout: workstream WS-09.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Build tasks 1 to 4 of the package `ci-contract-finalize-operations`, the operations the finalize phase calls on a forge: `CiProvider` today carries four operations (`whoami`, `issueView`, `issueComment`, `prView`, `CiProvider.java:55,67,83,107`) and none of the pull-request observation, the merge, the enqueue, the queue membership, the refusal class or the check read that the specification names. Deliverable 1 closes the open-ended clause of task 4 before any code: the package says "every other operation a finalize state names at the act that tasks 1 to 3 do not build, which this package's trace matrix lists", and the trace matrix does not exist yet, so the outline of this plan would otherwise decide the scope of the whole package by reading. The list is made closed and checked against the state catalogue; each operation it leaves out names the package that owns it. The CI-wait record (task 5) is PLAN-V2-293's and the routing of the refusal class to its states and the choice of `ci.enqueue` or `ci.merge` are `finalize-pipeline-and-merge`'s task 3 (see "Left out" in the package).

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order; the document first, then the observation, the merge and the enqueue, the class and the checks. A deliverable not built is said so in the landing message.

1. **Close the clause of task 4 (document only, before any code).** Read the state catalogue (`doc/specification/state-catalogue/04-plan-finalize-terminal.adoc`, `07-plan-finalize-merge-post-run.adoc`, `08-remediation-units.adoc`, `09-bootstrap-and-lessons.adoc`) and the phase workflow `06-finalize-re-entry-and-merge.adoc` for every `ci.` operation a finalize state names at the act, and replace task 4 of `doc/plans/ci-contract-finalize-operations.adoc` by a CLOSED list: `ci.checks` and each further operation, with the specification section each is named in, plus the operation names it excludes, each with the package that owns it. At the head `2ee7d70c` the names found are `ci.pr-observe`, `ci.merge`, `ci.enqueue`, `ci.queue-membership` (tasks 1 and 2), `ci.checks` (`01-provider-credentials.adoc:65`), `ci.pr-create` (`04-plan-finalize-terminal.adoc:180`, `finalize.open-pr`), `ci.watch-checks` (`08-remediation-units.adoc:207`, a remediation unit) and `ci.pr-view` (`prView`, shipped); the outline settles which of `ci.pr-create` and `ci.watch-checks` is a finalize operation of this package and which another package's, and states the reason. The trace matrix of the package lists the closed set, the Done When of the package says "the operations of the list", and the index row of the package says the same. Where the reading finds an operation the specification names without a section that defines its result, the deliverable stops and reports it to the operator instead of inventing the result.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
2. **The pull-request observation `ci.pr-observe` (task 1).** A new operation of `CiProvider` and its result type with `pr_state`, `base_branch`, `queue_state`, `behind`, `merge_queue_required`, `merge_commit_sha`, `head_sha` and `observed_at`, mapped for GitHub and for GitLab, `behind` as `true`, `false` or `null` where the forge reports none and `base_branch` from the forge's own base; the Forgejo mapping is `forgejo-provider`'s and is not built. The observation re-reads the forge on every call (no cache): it is the re-observing primitive of the Workflow DSL.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **The merge `ci.merge`, the enqueue `ci.enqueue` and the queue membership `ci.queue-membership` (task 2).** Both acts are bound to the expected head SHA: a head that moved since the barrier is refused, not merged; the enqueue is not counted by the call's return value but by a separate read of the pull request's own queue membership (GitHub: the repository's `mergeQueue.entries` containing the pull request, through the existing `enqueue-pull-request.graphql` and a new read), never inferred from a merge call.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
4. **The provider refusal mapped into its closed class (task 3).** The twelve members `conflict`, `behind`, `queue_required`, `checks_pending`, `checks_failed`, `review_required`, `blocked`, `draft`, `method_not_allowed`, `closed`, `merged` and `unknown` as one closed type of the contract, each GitHub and GitLab refusal of the merge and the enqueue mapped to one member, an unrecognised refusal to `unknown`, and `closed` and `merged` among the mapped ones. The mapping is a table the tests walk, so a refusal added to a provider without a row fails.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
5. **The check read `ci.checks` and the operations of the closed list, with the guide and the watch (task 4, the rest of the list).** The read of the check runs at the head of the base branch that the pre-merge barrier makes, with the `completeness` it reports: a credential that cannot read check runs yields `completeness: incomplete`, which never counts as a green check; every further operation Deliverable 1's list names, built the same way; the developer guide of the contract's finalize operations; the watch items of the package's Done When each read and given its disposition (deleted where a named test covers its guard, rewritten to its remainder, or kept for another package), the five the package names.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the leaf read `2ee7d70c` on 2026-12-10); drop what a merge since settled and name the commit.
- D1: task 4 of the package names a closed list; every `ci.` operation a finalize state of the catalogue names at the act is either in the list or named as excluded with its owning package; the index row, the trace matrix and the Done When say the same; every link resolves (R17).
- D2: for GitHub and for GitLab a fixture response yields each of `behind` `true`, `false` and `null` and the forge's own `base_branch`; two calls re-read the forge (no cached result); a response without a required member is refused, not defaulted.
- D3: a merge and an enqueue with a head that is not the expected one are refused and call nothing further; queue membership is read by its own operation and an enqueue whose membership read is empty is not counted as enqueued; no test reads membership from the merge call's return.
- D4: each refusal fixture of GitHub and GitLab maps to its member of the closed class; `closed` and `merged` are mapped; an unrecognised refusal maps to `unknown`; the table-walking test fails when a provider refusal has no row.
- D5: `ci.checks` against a credential that cannot read check runs reports `completeness: incomplete` and the barrier does not read it as green; every operation of the list of D1 has a test of its mapping; each of the five watch items carries its recorded disposition; the guide exists and every link resolves (R17).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **The document first.** No code of Deliverables 2 to 5 is written before the closed list of Deliverable 1 is committed; an operation the specification names without defining its result is reported to the operator, not invented.
- **Left out, as the package says:** the routing of every class of `merge.route-refusal` to its state, the choice of `ci.enqueue` or `ci.merge` at `merge.dispatch` and the sync decision over the realized footprint (`finalize-pipeline-and-merge`, task 3); the Forgejo mapping to `behind` (`forgejo-provider`); the CI-wait record (PLAN-V2-293). The package retires when its five tasks are done; whichever of this plan and PLAN-V2-293 lands last retires it, per Project Setup § Planning the Work.
- **The merge and the enqueue stay read-checked acts.** Each is bound to the expected head SHA; no operation merges on a branch name alone.
- **No new hand-written double.** Doubles are EasyMock and the provider tests use `@EnableMockWebServer`; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable** unless a parity test of this plan changes them in the same pull request.
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

The points are the findings of the fourth act of 2026-12-10 (a read-only leaf at `2ee7d70c`) and the reading of this staging; the outline re-reads each.

- OBSERVED: `CiProvider` declares `id`, `whoami`, `issueView`, `issueComment` and `prView` and nothing else (`pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java:45,55,67,83,107`); `pm-provider-github` holds `enqueue-pull-request.graphql`.
- OBSERVED: the package `doc/plans/ci-contract-finalize-operations.adoc` lists five tasks; task 4 names `ci.checks` and "every other operation a finalize state names at the act that tasks 1 to 3 do not build, which this package's trace matrix lists"; its index row is `open`, Milestone 10, dependencies "nothing" (`doc/plans/README.adoc:282-286`).
- OBSERVED: the specification names `ci.pr-observe` (34 places), `ci.merge`, `ci.enqueue`, `ci.queue-membership`, `ci.checks` (`credentials-and-enrolment/01-provider-credentials.adoc:65`), `ci.pr-create` (`state-catalogue/04-plan-finalize-terminal.adoc:180`) and `ci.watch-checks` (`state-catalogue/08-remediation-units.adoc:207`); the closed class is in `state-catalogue/07-plan-finalize-merge-post-run.adoc` § `finalize.merge-refused`.
- HYPOTHESIS: `ci.pr-create` belongs to `finalize.open-pr`, which another package may own; `ci.watch-checks` is a remediation unit's operation. Deliverable 1 settles both with the reason.
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- OBSERVED: `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java` (operations added), `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubCiProvider.java`, `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabCiProvider.java`, and the tests beside them.
- HYPOTHESIS: new types in `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/` for the observation, the head-bound result, the queue membership, the closed refusal class and the check result (names at the outline), a GraphQL read of the queue membership under `pm-providers/pm-provider-github/src/main/resources/de/planmarshall/provider/github/graphql/`, and the module documentation `pm-providers/pm-provider-ci/doc/developer/` with the module README and one ADR.
- OBSERVED: `doc/plans/ci-contract-finalize-operations.adoc` and its row in `doc/plans/README.adoc` (Deliverable 1 only).
- HYPOTHESIS: `doc/implementation-watch/phase-workflows.adoc`, `doc/implementation-watch/runtime-lifecycle.adoc`, `doc/implementation-watch/credentials-and-enrolment.adoc`, `doc/implementation-watch/store-schemas.adoc` (the dispositions of the five watch items), `doc/Traceability.adoc` (PM-WF-13 and PM-WF-15).

Not surface (R19): `pm-core` (the CI-wait record is PLAN-V2-293's); the finalize states and the merge routing (`finalize-pipeline-and-merge`).

## Dependencies and Sequencing

- Depends on: PLAN-V2-83
- PLAN-V2-83 is shipped. The package's index row says "nothing"; this plan keeps that and waits only on the coding-skill conformance family already on `main`.
- Overlaps with: PLAN-V2-293 (the CI-wait record) shares the package file `doc/plans/ci-contract-finalize-operations.adoc` and its index row, which this plan edits in Deliverable 1 and 293 retires when it lands; the two are otherwise disjoint (`pm-provider-*` against `pm-core`). Whichever lands second rebases the package file.
- Milestone: the index row says Milestone 10, which the operator's decision of 2026-11-10 (Q11) put outside the window; the word of 2026-12-10 stages this plan, and emitting it is a separate word.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-298-the-ci-contract-finalize-operations.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
