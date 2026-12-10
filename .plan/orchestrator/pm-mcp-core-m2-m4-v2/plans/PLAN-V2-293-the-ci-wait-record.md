# PLAN-V2-293: The CI-wait record: expected duration, last observed change and the Retry-After deferral, kept in the workflow state store

epic: pm-mcp-core-m2-m4-v2
workstream: WS-09
origin: task 5 of the work package `ci-contract-finalize-operations` (`doc/plans/ci-contract-finalize-operations.adoc`), which no plan built. It is what PLAN-V2-221 (`overdue-hold-and-plan-overdue-record`) and the package `stall-clocks-and-overdue-waits` wait on. Staged on the operator's word of 2026-12-10 ("3: find / attach to an owner"); the provider tasks 1 to 4 of the package stay unowned (see the owner register).
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-293-the-ci-wait-record.md` and is queued as one row file, `queue/PLAN-V2-293.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: a schema change, the record, the codec and the parity test change in one pull request; R11: ADR numbers renumbered against `origin/main`; R12: no log record expected; R13: format version stays 1 and the schema changes in place; R14: the record is written to a durable store; R15 and R16 do not apply, only `pm-core` changes.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (the workflow-status entry, extended) and the ADR directory `pm-core/doc/adr/core-store/` (next free number, 094 at `2ee7d70c`); layout: workstream WS-10.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Build task 5 of the package `ci-contract-finalize-operations`: the record of a CI wait, kept in the workflow state store `mcp/status.json` and read back identically after a restart. The record holds a CI wait's **expected duration**, its **last observed change**, and the **`Retry-After` deferral** (an instant, capped), as `Timeouts § CI Wait` (`timeouts/01-job-budgets-and-waits.adoc#ci-wait`), `§ Retry-After Cap` (`#retry-after-cap`) and the composite wait facts of `Store Schemas § Workflow State Store` (`store-schemas/02-workflow-state-store.adoc`) specify. The package's `Where` line names `pm-core` package `core.store`; the members of the record are named at the outline. **Nothing writes the record yet and this plan builds no writer**: the finalize step that observes the wait and the provider that reports `Retry-After` (`HttpClient.java:269-276` already returns `RATE_LIMITED` with `resetAt`) are other plans'. The consumers are PLAN-V2-221 (the hold `overdue`), `stall-clocks-and-overdue-waits`, `plan-and-epic-control` and `process-and-overview`.

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order. A deliverable not built is said so in the landing message.

1. **The record and its codec (tests first, R10).** A new immutable record in `core.store` (name at the outline) holding the expected duration, the last observed change and the `Retry-After` deferral instant with its cap constant (3600 s, `#retry-after-cap`), validated at construction (a negative duration and a deferral beyond the cap are refused); the typed member of `WorkflowStatus` that replaces the free retention of the CI-wait members (`WorkflowStatus.java:41-45,75-94`: unknown members are kept verbatim in `retained`; a typed member moves out of it, ADR `core-store/001`); the codec members in `WorkflowStatusCodec` in schema order, strict reading through `StrictJson`, an absent record read as absent and a malformed one refused with the member named; the members in `status.schema.json` (the file has no CI-wait member and a free-form `facts` object at `:498`; `merge_outcome` already names `ci.pr-observe` as its source at `:190-193`), changed in place with the record, the codec and the parity test in this one pull request.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The store and the read-back after a restart (tests first, R10, R14).** `WorkflowStatusStore` writes and reads the record under the plan's lock by the atomic write-and-rename the store already uses; a record written, the store closed and a new store opened over the same directory reads it back byte-identically (an expected duration, a last observed change and a deferral instant); a crash injected after the temporary file and before the rename (R14 (5), (8)) leaves the old content readable; the parity test pins the schema members to the codec (the pattern of the existing status-schema parity test). The read-back is the part of `PM-WATCH-LIFE-2` this package owns (`implementation-watch/runtime-lifecycle.adoc#PM-WATCH-LIFE-2`): its disposition is recorded (deleted where a named test covers its guard, rewritten to its remainder, or kept for the package that owns the rest).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
3. **Documentation and bookkeeping.** The workflow-status entry of `pm-core/doc/developer/core-store.adoc` names the record and its members and how a writer adds one; one ADR in `pm-core/doc/adr/core-store/` (the typed member versus `retained`, the cap constant and why a deferral beyond the cap is refused); condense and point (R05, as amended) in `store-schemas/02-workflow-state-store.adoc` (the composite wait facts the code implements become a paragraph that opens "Implemented by ..." and says "Remaining: ..." with who writes the record); `doc/Traceability.adoc` lines of `PM-WF-13` and `PM-WF-15` for the record; the package file `doc/plans/ci-contract-finalize-operations.adoc` loses task 5 (its tasks 1 to 4 stay).
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:**
- Re-read first at the head of `main` (the leaf read `2ee7d70c` on 2026-12-10); drop what a merge since settled and name the commit.
- D1: a record with a negative duration or a deferral beyond the cap is refused; the codec writes the members in schema order and reads an absent record as absent; the schema, the record and the codec change together and the parity test fails when a member of the schema changes alone.
- D2: a record written to `mcp/status.json` is read back identically by a new store over the same directory; a crash before the rename leaves the old content readable; the disposition of `PM-WATCH-LIFE-2` is recorded.
- D3: the guide entry, the ADR and the condensed paragraph exist; the package file lost its task 5; every link resolves (R17).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **No writer, no observation, no provider operation:** the finalize step that observes a CI wait, `ci.pr-observe` and the other operations of tasks 1 to 4 of the package are other plans'; this plan builds the record, its codec, its schema members and its read-back only.
- **Format version stays 1** (R13): the schema of `status.json` changes in place.
- **No new dependency; `pom.xml` is not edited.**
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

The points are the findings of the survey of the package `ci-contract-finalize-operations` at `2ee7d70c` (2026-12-10, a read-only leaf); the outline re-reads each.

- OBSERVED: `WorkflowStatus.java:41-45,75-94` types the position, counters, waiver requests, bindings and `slots` and keeps every other member verbatim in `retained`; it has no CI-wait member.
- OBSERVED: `status.schema.json` has a free-form `facts` object (`:498`), `watch_restarts` (`:321`) and no CI-wait member; `:190-193` names `ci.pr-observe` as the source of `merge_outcome`.
- OBSERVED: `HttpClient.java:269-276` parses `Retry-After` and returns `RATE_LIMITED` with `resetAt` (`Response.java:28`, `Result.java:27`); `BuildTimingsCodec.java:60` has a `last_observed_at` that belongs to the build-timings store, not to the wait record.
- OBSERVED: the ADR set of `core-store` is at 093; ADR `core-store/001` sets the typed-members versus retained rule.
- OBSERVED: `doc/plans/ci-contract-finalize-operations.adoc` task 5 names the record and says its members are named at the code plan's outline; the index row (`README.adoc:282-287`) is `open` and depends on nothing.
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`, `WorkflowStatusCodec.java`, `WorkflowStatusStore.java`, `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`.
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/CiWaitRecord.java` (new, name at the outline) and its tests, and the existing status-schema parity and store tests under `pm-core/src/test/java/de/planmarshall/core/store/`.
- OBSERVED: `pm-core/doc/developer/core-store.adoc`, `doc/specification/store-schemas/02-workflow-state-store.adoc`, `doc/Traceability.adoc`, `doc/implementation-watch/runtime-lifecycle.adoc` (`PM-WATCH-LIFE-2`), `doc/plans/ci-contract-finalize-operations.adoc`.
- HYPOTHESIS: `pm-core/doc/adr/core-store/` (a new ADR, next number 094).

Not surface (R19): `doc/plans/README.adoc`. No provider module changes.

## Dependencies and Sequencing

- Depends on: PLAN-V2-83
- PLAN-V2-83 is shipped. PLAN-V2-221 (`overdue-hold-and-plan-overdue-record`, parked) and the package `stall-clocks-and-overdue-waits` wait on this plan for the CI wait their `awaited` names; PLAN-V2-21 and PLAN-V2-26 (parked) read it.
- Overlaps with: `WorkflowStatus.java`, `WorkflowStatusCodec.java` and `status.schema.json` are shared with any plan that adds a typed member to the workflow status; the gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-293-the-ci-wait-record.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
