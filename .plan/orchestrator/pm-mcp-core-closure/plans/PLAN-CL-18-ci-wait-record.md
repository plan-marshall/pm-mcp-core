# PLAN-CL-18: The CI-wait record: expected duration, last observed change and the Retry-After deferral

epic: pm-mcp-core-closure
workstream: WS-04-plan-control-and-holds
lane: runbook
package: ci-contract-finalize-operations (Task 5)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20. (R10: a schema change, the record, the codec and the parity test change in one pull request; R12: no log record expected; R13: the format version stays 1 and `status.schema.json` changes in place; R14: the record is written to a durable store and survives a crash.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (the workflow-status entry, extended); ADR directory `pm-core/doc/adr/core-store/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A CI wait has no deadline, and the hold `overdue` (`PLAN-CL-19`) measures it against what the wait expected and when anything about it last changed. Nothing stores those facts. This plan builds the record of a CI wait in the workflow state store `mcp/status.json`: its expected duration, the instant the wait began, the instant of the last observed change and the deferral a provider's `Retry-After` states, capped. The record is read back identically after a restart. The record is a typed top-level member of the status keyed by the wait's state id. It builds no writer: the writer is `PLAN-CL-55` deliverable 5's, which opens the record on entry into the wait (taking the expected duration that `PLAN-AR-05` deliverable 4 computes as a value) and records each observation (last observed change, deferral up to the cap), and the provider that reports `Retry-After` is `PLAN-PV-02`'s.

## Provenance

- `PLAN-V2-293 D1` (the record and its codec) and `D2` (the store and the read-back after a restart): merged into deliverables 1 and 2, as the register directs.
- `PLAN-V2-293 D3` (documentation and bookkeeping): folded into deliverables 1 and 2 as the statements of the code they document (R06), not a deliverable of its own.
- Package task 5 of `ci-contract-finalize-operations` (tasks 1 to 4 stay with `PLAN-PV-02`, `PLAN-PV-03` and `PLAN-PV-04`).
- Guarded here, not dispositioned: `PM-WATCH-GEN-64` (a re-check only brings a deadline closer: an observation that saw no change must not move the last observed change), tested at the record by deliverable 1. `PM-WATCH-LIFE-2` and its disposition are `PLAN-CL-19`'s alone (grilling pass 4, C-8).
- Owed elsewhere: the writer of this record, which opens it on entry into the wait with `PLAN-AR-05` deliverable 4's expected-duration figure as a value and records each observation (last observed change, deferral up to the cap): `PLAN-CL-55` deliverable 5; the `ci.pr-observe` operation and the provider that reports `Retry-After` into it: `PLAN-PV-02`.

## Deliverables

Two deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The record, its codec and its schema members (tests first, R10, R13).** (a) Verify first: read `WorkflowStatus` (typed members and `retained`), `WorkflowStatusCodec`, `status.schema.json` (the free-form `facts` object, `merge_outcome`, `active_jobs`), ADR `core-store/001` (typed versus retained), the CI Wait and `Retry-After` Cap rows of `timeouts/01-job-budgets-and-waits.adoc`, and the hold record's `awaited{kind, id, since, duration, last_change}`; the record sits as a typed top-level member of the status keyed by the wait's state id (not an extension of `active_jobs`); say in the progress note how its members map to `awaited`. (b) A new immutable record in `core.store` holding the expected duration, the instant the wait began, the instant of the last observed change and the deferral instant with its cap constant (`3600` seconds), validated at construction (a negative duration, a deferral beyond the cap and a last change before the beginning are refused); an observation is one transition of the record, and an observation that saw no change leaves the last observed change exactly as it was (`PM-WATCH-GEN-64`); the typed top-level member of `WorkflowStatus` keyed by the wait's state id, the codec members in schema order through the strict reader, an absent record read as absent and a malformed one refused with the member named, and the members in `status.schema.json`, changed in place with the record, the codec and the parity test in this one pull request. (c) Tests that fail at the head: the refusals above, an observation without change leaving the stamp, an observation with a change moving it, the codec round-trip, and the parity test failing when a member of the schema changes alone. If `membersEqualSchema` is still `@Disabled` at the head (`PLAN-CL-22`'s stated fallback), the new member is pinned by a targeted codec-vs-schema assertion instead, and the parity clause is reported as not met.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The store, the read-back after a restart, and the statements (tests first, R10, R14).** `WorkflowStatusStore` writes and reads the record under the plan's lock by the atomic write-and-rename it already uses; a record written, the store closed and a new store opened over the same directory read it back identically (the expected duration, the beginning, the last observed change and the deferral); a crash injected after the temporary file and before the rename leaves the old content readable. The workflow-status entry of `pm-core/doc/developer/core-store.adoc` names the record and how a writer adds one, one ADR records the decisions (a typed top-level member keyed by the wait's state id, with the rejected alternatives of an extension of the `active_jobs` entries and a retained member, the cap and why a deferral beyond it is refused, the observation transition), the paragraph of `store-schemas/02-workflow-state-store.adoc` that names the composite wait facts is condensed per R05 to the one statement of what the specification requires of the record, followed by a link to the workflow-status entry of the developer guide, its anchor kept (no "implemented by" or "remaining" prose; what is built is recorded in `doc/Traceability.adoc`), the `doc/Traceability.adoc` lines of `PM-WF-13` and `PM-WF-15` are appended, and Task 5 is removed from `doc/plans/ci-contract-finalize-operations.adoc`. Tests that fail at the head: the read-back by a second store, and the crash before the rename.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1: the refusals, the observation rule and the round-trip, shown by tests that fail at `d9f4aa11` (no record exists; `grep -i "expected_duration|retry_after|CiWait"` finds nothing in `pm-*/src/main`); the schema, the record and the codec change together and the parity test fails when a schema member changes alone (or, if `membersEqualSchema` is still `@Disabled` at the head, the targeted codec-vs-schema assertion pins the member and the parity clause is reported as not met).
- D2: a record written to `mcp/status.json` is read back identically by a new store, and a crash before the rename leaves the old content readable, each shown by a test that fails at `d9f4aa11`. `PM-WATCH-LIFE-2` is left untouched (`PLAN-CL-19`'s).
- **No claim that outruns the evidence:** a Done-when met by form (a fixture the code cannot fail) and not by a failing run is reported as met by form; the writer that opens and observes the record (`PLAN-CL-55` deliverable 5, with `PLAN-AR-05` deliverable 4's figure) and the provider's report (`PLAN-PV-02`) are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: any writer, any observation of a wait, `ci.pr-observe` and the other operations of tasks 1 to 4 of the package (`PLAN-PV-02` to `PLAN-PV-04`), the stall clock and the hold `overdue` (`PLAN-CL-19`), and the `Retry-After` parsing of the HTTP client (it already returns `RATE_LIMITED` with `resetAt`).
- Owed outside: none from other repositories; the writer is owed in-epic and to `PLAN-PV-02`.
- Orchestrator (2026-12-11, providers grilling round 3, ~85 %): conditional retirement of the package `ci-contract-finalize-operations`. If `PLAN-PV-04` has landed first and reduced the package to its remainder (the file records that tasks 1 to 4 are built and its index row names task 5 as the remainder), this plan, after its own task, retires the package as `PLAN-PV-04` deliverable 5(d) describes: it deletes `doc/plans/ci-contract-finalize-operations.adoc`, removes its row from `doc/plans/README.adoc`, drops it from every `Depends on` cell of that README that names it, and fixes the links of the six other package files that link it (`epic-auto.adoc`, `process-and-overview.adoc`, `plan-and-epic-control.adoc`, `stall-clocks-and-overdue-waits.adoc`, `forgejo-provider.adoc`, `finalize-pipeline-and-merge.adoc`), deleting the file only when every link is fixed. If this plan lands first, it only deletes its own task and `PLAN-PV-04` retires the package. The landing states which case applied. This adds no deliverable and no code: it is the closing act of the package's last lander (the surface entries below are conditional).
- Operator decisions still owed (R07): none.
- Operator (2026-12-11, grilling pass 3, I9): `PLAN-CL-22` is a hard edge of this plan: `PLAN-CL-22` re-enables the parity test that deliverable 1 changes with the new member.
- Orchestrator (2026-12-11, grilling pass 3, C-12, ~80 %): the record is a typed top-level member of the status keyed by the wait's state id, not an extension of the `active_jobs` entries; the ADR records the alternative. Not decided at the outline.
- Orchestrator (2026-12-11, grilling pass 3, F-1, ~85 %): the observing writer of this record (last observed change, deferral up to the cap) is `PLAN-CL-55` deliverable 5's; the detection of the hold `overdue` and `PM-WATCH-LIFE-2` stay `PLAN-CL-19`'s.
- Orchestrator (2026-12-11, grilling pass 4, C-7, ~75 %): the record's opening write is `PLAN-CL-55` deliverable 5's: it opens the record on entry into the wait with the expected-duration figure of `PLAN-AR-05` deliverable 4 as a value; this plan stores the value and decides none.
- Orchestrator (2026-12-11, grilling pass 4, C-8, ~80 %): this plan gives `PM-WATCH-LIFE-2` no disposition and does not edit `doc/implementation-watch/runtime-lifecycle.adoc`; the watch item is `PLAN-CL-19`'s alone.
- Orchestrator (2026-12-11, grilling pass 2): the condensing of the `store-schemas/02` paragraph (deliverable 2) follows R05: the one statement of what the specification requires and a link to the developer guide, with no "implemented by" or "remaining" prose.
- ADR rule: the next free number of `pm-core/doc/adr/core-store/` at outline time (R11); never assume a number.
- Format version stays 1 (R13): the schema of `status.json` changes in place. `BuildTimingsCodec`'s `last_observed_at` belongs to the build-timings store and is not reused.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.properties` and `.schema.json` files stay byte-stable except `status.schema.json`, which deliverable 1 changes on purpose. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: no member records a CI wait's expected duration, beginning, last observed change or deferral: `status.schema.json` has `facts` (`:498`), `merge_outcome` (`:190`) and `active_jobs` (`:430`) with `job_id`, `kind`, `status` and `started_at` only; `JobEntry` mirrors them (`WorkflowStatus.java:390`).
- OBSERVED: `WorkflowStatusCodec.MEMBERS` (`:166`) is the closed member list and a field outside it and `RETAINED_MEMBERS` is refused (`:560`); a new member joins `MEMBERS` in schema order.
- OBSERVED: `HttpClient` returns `Outcome.RATE_LIMITED` with `resetAt` from `Retry-After` (`HttpClient.java:244-249`); nothing stores the instant.
- OBSERVED: `StalledScopeDetector.Awaited` is `awaited{kind, id, since, duration, last_change}` (`Awaited.java`, record) and `StalledHold` carries it nullable (`StalledScopeDetector.java:195`); nothing fills it for a CI wait.
- OBSERVED: the compiled fallback of the expected duration is `3600` and the learned figure and the operator budget seed it first (`timeouts/01-job-budgets-and-waits.adoc`, CI Wait row); the deferral cap `3600` is a compiled constant (Retry-After Cap row).
- DECIDED (grilling pass 3, C-12): the record is a typed top-level member keyed by the wait's state id; the extension of `active_jobs` entries is the rejected alternative, recorded in the ADR against ADR `core-store/001`.
- DECIDED (grilling pass 4, C-7): the expected duration is computed by `PLAN-AR-05` deliverable 4 (the adaptive timeout) and written into the record as a value by `PLAN-CL-55` deliverable 5 when it opens the record on entry into the wait; this plan stores a value and decides none.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusStore.java`
- `pm-core/src/main/java/de/planmarshall/core/store/CiWaitRecord.java` (new, name at outline)
- `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/store/CiWaitRecordTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusStoreTest.java`
- `pm-core/doc/developer/core-store.adoc`
- `pm-core/doc/adr/core-store/NNN-the-ci-wait-record-is-a-typed-member.adoc` (new; number at outline, R11)
- `doc/specification/store-schemas/02-workflow-state-store.adoc`
- `doc/plans/ci-contract-finalize-operations.adoc`
- `doc/plans/README.adoc` (only if this plan retires the package: its row and the `Depends on` cells that name it)
- `doc/plans/epic-auto.adoc` (only if this plan retires the package: the link)
- `doc/plans/process-and-overview.adoc` (only if this plan retires the package: the link)
- `doc/plans/plan-and-epic-control.adoc` (only if this plan retires the package: the link)
- `doc/plans/stall-clocks-and-overdue-waits.adoc` (only if this plan retires the package: the link)
- `doc/plans/forgejo-provider.adoc` (only if this plan retires the package: the link)
- `doc/plans/finalize-pipeline-and-merge.adoc` (only if this plan retires the package: the link)
- `doc/Traceability.adoc` [append]
- Read only: `pm-providers/pm-provider-http/src/main/java/de/planmarshall/provider/http/HttpClient.java`, `doc/specification/timeouts/01-job-budgets-and-waits.adoc`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-22
- Waits outside this epic: none. `PLAN-PV-02` to `PLAN-PV-04` edit other tasks of `doc/plans/ci-contract-finalize-operations.adoc`; `PLAN-PV-02` and `PLAN-PV-03` delete only their own task. `PLAN-PV-04` deliverable 5(d) retires the package when this plan has landed before it, and otherwise reduces it to its remainder; in that second case this plan retires it (the retirement line is in Standing Constraints). Whichever of this plan and `PLAN-PV-04` lands last retires the package; `PLAN-PV-02` can never be the last.
- Overlaps: `WorkflowStatus`, `WorkflowStatusCodec`, `status.schema.json` and `WorkflowStatusSchemaParityTest` are shared with `PLAN-CL-14` (`pause`), `PLAN-CL-16` (typed outcome), `PLAN-CL-17` (deliverable 5: the `integrity` causes, nested in `pending_condition`; no edge between the two plans) and `PLAN-CL-22` (the other schema members and the re-enabled parity test): the codec's member list must stay in schema order, so each of them merges `main` first and re-reads the list. `PLAN-CL-22` lands first (the parity test this plan's deliverable 1 relies on is re-enabled by it); the gate decides the rest at emit.
- `PLAN-CL-19`, `PLAN-CL-23` and `PLAN-CL-55` depend on this plan; `PLAN-CL-55` deliverable 5 is the writer that opens and observes the record (with `PLAN-AR-05` deliverable 4's figure as a value); `PLAN-CL-19` reads it and owns `PM-WATCH-LIFE-2`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-18-ci-wait-record.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
