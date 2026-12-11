# PLAN-CL-48: Own calls of a writer: the parameter schema, the submission, the server checks and the decision records

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
package: own-calls

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: format versions stay 1; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-task.adoc` and `workflow-verify.adoc`, `pm-core/doc/developer/core-store.adoc`; ADR directories `pm-workflow/doc/adr/workflow-task/` (last `005`), `workflow-consult/` (last `005`) and `pm-workflow/doc/adr/workflow-verify/` (next free number of each at outline time, R11).
- R12 log message holder: `WorkflowLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append].
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A writer settles choices the plan left open (which of two remedies, a replaced dependency, a bounded buffer, a deliberate shortcut), and nobody reads them in the diff of a large change. This plan makes the writer state them: `submit:TASK-NNN` carries a list of own calls, the server checks them against the task's diff and the plan's records, and the accepting transaction turns each into a decision-log record at the decision point `execute.own-call`. It builds the submission, the checks and the records; the reading of the calls in the pull-request body, the landing record, the completion report and the self-review is `PLAN-CL-50`.

## Provenance

- `PLAN-V2-77 D1` ("Implements" the package): dropped, no deliverable of its own.
- `PLAN-V2-77 D2` (the schema `own-call` and the submission parameter, at most ten items): deliverable 1.
- `PLAN-V2-77 D3` (the server checks of the items): deliverable 2.
- `PLAN-V2-77 D4` (the records at `execute.own-call`, in the accepting transaction): deliverable 3.
- `PLAN-V2-77 D5` to `D7` (the guidance of the `implement` role skill, the writer scenarios, the clients' rendering): the assembly's and the clients' work, listed under Owed outside, not carried.
- The package's task 1 (the schema) and task 2 (the submission parameter) are deliverable 1; task 3 deliverable 2; task 4 deliverable 3. The package file's tasks are removed by deliverable 3.
- Owed outside: the guidance of the `implement` role skill and the writer scenarios: `plan-marshall-mcp`; the rendering in the clients: `pm-mcp-clients`; the reading side: `PLAN-CL-50`.

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The schema `own-call` and the submission parameter (tests first, R10).** (a) Verify first: read the specification (`phase-workflows/03-q-gate-and-execute.adoc#own-calls` Submission, `hypermedia-format/02-link-grammar.adoc#named-parameter-schemas`, `state-catalogue/10-entity-units.adoc` for `submit:TASK-NNN`), `SchemaRegistry.defaults()` (`pm-workflow/.../verify/SchemaRegistry.java:64-71`, which has no `own-call`) and `TaskProtocol.submit` (`:397`). The named schema `own-call` lives in `SchemaRegistry` (`pm-workflow`, registered in `SchemaRegistry.defaults()`), beside the other named schemas (Orchestrator (2026-12-11, grilling pass 2)). (b) The named schema `own-call` registered in `SchemaRegistry.defaults()` with its closed members: `call` (10 to 500 characters), `options` (one to four alternatives of 1 to 200 characters), `reason` (10 to 500 characters), `touches` (identifiers `AC-<n>`, `CN-<n>`, `NG-<n>`, `DC-<n>` or a deliverable number, may be empty), `kind` (`design` or `shortcut`), and for a shortcut `site` (a path with a line), `limit` and `ends_when`; the submission parameter `own_calls:list<schema[own-call]>` required on `submit:TASK-NNN`, at most ten items, an empty list meaning the task settled nothing the plan left open; a submit without the parameter, a list over ten, an unknown `kind` and a member beyond its bounds refused with `invalid_link_args` naming the item (`PLAN-CL-46` declared the parameter and refused a non-empty list as unknown until this plan). (c) The tests: a submit without the parameter; an empty list accepted; eleven items refused; each bound at its edge; a shortcut without `site`, `limit` or `ends_when` refused — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The server checks of the items (tests first, R10).** (a) Verify first: read the specification (Server checks), the intent record and the outline record (`IntentRecord`, `OutlineRecord`, `pm-core` `core.store`, at the head), the decision-record schema (`decision-record.schema.json`) with its decider values (`operator`, `quorum`, `role`) and the Task Diff Record (`PLAN-CL-47`). (b) Each item is checked in the transaction that would accept the submit, a violation refused with `invalid_link_args` and `rejected.detail` naming the item: every identifier of `touches` exists in the plan's current intent record or outline; a shortcut's `site` is a path of the task's Task Diff Record; a call may not choose against a decision of the intent record whose decider is `operator` or `quorum` (the choice is a task question, `ask:TASK-NNN`, never an own call), checked mechanically: an own call whose `touches` names a `DC-<n>` decided by `operator` or `quorum` is refused. The plan writes that sentence into the Server checks item of `phase-workflows/03-q-gate-and-execute.adoc` (`:163`) with the code. The ordering problem is named in the progress note: the Task Diff Record is appended with the accepting transaction (`PLAN-CL-47` deliverable 4), so the `site` check reads the changed paths the verification of the same submit has just computed, not a record already stored; build it on those paths and say so. (c) The tests: an unknown `touches` identifier; a shortcut site outside the task's changed paths; an own call whose `touches` names a `DC-<n>` decided by `operator` and one decided by `quorum`, each refused naming the item; the matched control of an own call touching a `DC-<n>` decided by a role, accepted — each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The records at `execute.own-call` and the statements (tests first, R10).** (a) Verify first: read the specification (Records; `model-work/11-decision-records.adoc#decision-points`), the decision-log writer that `PLAN-CL-32` builds and `pm-workflow/.../decision/` (`package-info.java` only at `820d9a5c`), and `TaskProtocol` with ADR `workflow-consult/004` (the Wa52 carry: a consultation task is closed through `answer` only, and `submit` and `infeasible` refuse it with `link_not_available`); this plan reads that carry before it touches `TaskProtocol.submit`. (b) In the transaction that accepts the submit, each own call becomes a decision-log record at the decision point `execute.own-call` with the decider `role`, its `options`, its `choice` (the `call`), its `rationale` (the `reason`) and, for a shortcut, the `site`, `limit` and `ends_when` as the record's evidence; a task that ends without its submit records no own call; a re-offer submits its own; a refused submit records none. The identifier of that decision-log record (`D-<n>`, given by `PLAN-CL-32`'s scope counter) is the name of the own call: `PLAN-CL-39`'s `conflicts[].item` and `PLAN-CL-50` D3 name an own call by it, and the writer's result returns it to the caller. (c) The tests: the records written with the accepting transaction and not before; each own call's record id returned and resolvable to its record; a task ended without submit leaving none; a re-offer recording its own once; a refused submit recording none; a consultation task still refused by `submit` — each fails at `820d9a5c`. (d) The statements of the three deliverables, written with their code: the developer guides, one ADR per design decision (the home of the named schema, the check's order against the Task Diff Record), `doc/Traceability.adoc` rows of `PM-WF-11`, `PM-WF-19` and `PM-TEST-6`, the watch item `PM-WATCH-PHASE-113` deleted where a named test covers its guard, and the removal of the four tasks from `doc/plans/own-calls.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D3: each behaviour named in the deliverable is shown by a test that fails at `820d9a5c` with a failing run id.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a check proved over a fixture intent record is reported as such, with the real stores' integration listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the reading of own calls (`## Own Calls` of the pull-request body, the landing record, the completion report, the self-review's `conflicts[]`, the `simplify` review's facts: `PLAN-CL-50`), the guidance of the `implement` role skill and the writer scenarios (`plan-marshall-mcp`), the clients' rendering, the Task Diff Record itself (`PLAN-CL-47`) and the envelope entity unit (`PLAN-CL-46`), the decision-log writer (`PLAN-CL-32`).
- Owed outside: see Provenance.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass 3, E-8, ~85 %): deliverable 3's decision-log record id (`D-<n>`) names an own call; `PLAN-CL-39` (`conflicts[].item`) and `PLAN-CL-50` D3 name an own call by it.
- Orchestrator (2026-12-11, grilling pass 3, E-11, ~85 %): deliverable 2 refuses an own call whose `touches` names a `DC-<n>` decided by `operator` or `quorum`; the plan writes that sentence into `phase-workflows/03-q-gate-and-execute.adoc` (`:163`, Server checks).
- Orchestrator (2026-12-11, grilling pass 2): the named schema `own-call` lives in `SchemaRegistry` (`pm-workflow`, `SchemaRegistry.defaults()`); the plan touches no `pm-runtime` file.
- Orchestrator (2026-12-11, grilling pass 4, E-24, ~70 %): the edge to `PLAN-CL-42` is dropped: it consumed nothing, because the intent record and the outline record deliverable 2 reads exist at the head (`IntentRecord`, `OutlineRecord`).
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: `SchemaRegistry.defaults()` lists eight schema names and not `own-call` (`SchemaRegistry.java:64-71`); no `own_calls`, `own-call` or `execute.own-call` symbol exists in `pm-*/src/main`.
- OBSERVED: `TaskProtocol.submit` is the generic submit (`TaskProtocol.java:397`), and its Javadoc records that a consultation task is closed through `answer` only and that `submit` and `infeasible` refuse it with `link_not_available` (`:61-62`; ADR `workflow-consult/004`).
- OBSERVED: `pm-workflow/.../workflow/decision/` holds `package-info.java` only; the schema `decision-record.schema.json` exists in `pm-core/.../core/store/`.
- OBSERVED: the specification fixes the submission, the three checks and the records (`phase-workflows/03-q-gate-and-execute.adoc:157-168`), and `PM-WATCH-PHASE-113` is in `implementation-watch/phase-workflows.adoc`.
- HYPOTHESIS: the decision-log writer of `PLAN-CL-32` accepts a record at the decision point `execute.own-call` without further registration; verify first (Deliverable 3(a)).
- HYPOTHESIS: the intent record's decider is stored per decision where the check reads it (`IntentRecord`); verify first (Deliverable 2(a)).

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/SchemaRegistry.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/OwnCall.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/OwnCallChecks.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/OwnCallRecords.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/OwnCallDecision.java` (new, name at outline)
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/SchemaRegistryTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/TaskProtocolTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/OwnCallChecksTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/OwnCallRecordsTest.java` (new)
- `pm-workflow/doc/developer/workflow-task.adoc`
- `pm-workflow/doc/developer/workflow-verify.adoc`
- `pm-workflow/doc/adr/workflow-task/NNN-the-own-call-schema-lives-in-the-schema-registry.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-task/NNN-the-site-of-a-shortcut-is-checked-against-the-computed-diff.adoc` (new; number at outline, R11)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/specification/phase-workflows/03-q-gate-and-execute.adoc` (the Server checks sentence of `#own-calls`, `:163`; E-11)
- `doc/plans/own-calls.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/hypermedia-format/02-link-grammar.adoc`, `doc/specification/model-work/11-decision-records.adoc`, `doc/specification/state-catalogue/10-entity-units.adoc`, `pm-core/src/main/resources/de/planmarshall/core/store/decision-record.schema.json`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-46, PLAN-CL-47, PLAN-CL-32
- Waits outside this epic: none to build.
- No edge to `PLAN-CL-44` (edge policy G4, Operator decision (2026-12-11, grilling G4)) and none to `PLAN-CL-42` (grilling pass 4, E-24): the checks need the intent record and the outline record, which exist at the head (`IntentRecord`, `OutlineRecord`, `pm-core` `core.store`), and read them there; what of the Q-Gate and execute parts of `phase-sub-workflows` the index row of `own-calls` names is read through a port declared here (EasyMock in the tests). The `own-calls` row's wait on `phase-sub-workflows` stays in the index; this plan's landing names what it consumed through the port.
- Gate for `PLAN-CL-50` (`PLAN-CL-49` builds on `PLAN-CL-47`, not on this plan, H18).
- Overlaps: `TaskProtocol` with `PLAN-CL-46` and `PLAN-CL-72`; `SchemaRegistry` with every plan that adds a named parameter schema (`PLAN-CL-39`, `PLAN-CL-51`); `doc/implementation-watch/phase-workflows.adoc` with several plans. The gate decides at emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-48-own-calls.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
