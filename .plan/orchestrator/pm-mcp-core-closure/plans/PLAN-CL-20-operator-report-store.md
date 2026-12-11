# PLAN-CL-20: The operator report store

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: operator-reports (tasks 1, 2, 4, 5 and the seam of task 3)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-20-operator-report-store.md` and is queued as one row file, `queue/PLAN-CL-20.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R06, R07, R08, R10, R11, R12, R13, R14, R18, R19, R20. (R10: every claim is proved by a test that fails first; R12: a log record only if a deliverable needs one; R13: `format_version` stays `1`; R14: the journal is a durable `core.store` protocol.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (a section on the report journal) and `pm-runtime/doc/developer/runtime-start.adoc` (the one source); ADR directory `pm-core/doc/adr/core-store/`; layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Give the reports to the operator their record, their closed catalogue and their store. A report is an append-only event of the machine scope (`state/reports.jsonl`, one leaf lock) that the runtime writes after the transition it reports has committed; its state, unread or read, is the fold of its events, and its id `rep-NNNN` is never reused. The plan builds the record and its strict codec against the shipped schema, the 15-kind catalogue, the journal with its fold and id allocation, the read acts (one, the ids named, all shown; once, per machine, with channel and device), and the writer seam the transitions call. It wires the one source whose seam already exists, `plan.hold_released` for a stalled hold that clears by itself; every other kind, and `plan.hold_released` for a hold released by an act (PLAN-CL-17), is written by the plan that owns its transition.

## Provenance

- PLAN-V2-41 D1 ("Implements ...", a statement): dropped, it carries no work.
- PLAN-V2-41 D2 (the record and its id; package task 1): deliverable 1.
- PLAN-V2-41 D3 (the catalogue; package task 2), without `epic.overlap_found`: deliverable 2.
- PLAN-V2-41 D4 (the sources; package task 3), the writer seam only plus the one source with a seam at HEAD: deliverable 3. The sources of the other 14 kinds are owed to the plans that own their transitions (Standing Constraints).
- PLAN-V2-41 D5 (the store; package task 4): deliverable 4. The one journaled rewrite of the journal is the cleanup's (PLAN-CL-31).
- PLAN-V2-41 D6 (read; package task 5): deliverable 5.
- PLAN-V2-41 D7, D8, D9 (endpoints logic, completion report, Tokens section): PLAN-CL-21. D10 (navigation figures, deferred as L-40): dropped, the package's own _Left out_.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The report record and its codec (tests first, R10).** The three events of `report-event.schema.json` (`report`, `read`, `deleted`) as records with a strict codec; the `report_id` value type (`^rep-[0-9]{4,}$`, at most 64); `from` as project (or `machine`), epic, plan; `subject` and `body` as message key plus arguments. A reason, a title or a provider text is an argument carried verbatim. A schema-parity test pins the members both ways. Done when: each event round-trips; a member outside the closed schema, a missing required member of an event, and a malformed id are each refused; `ReportEventSchemaParityTest` fails at `820d9a5c` (no codec exists) and passes after.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The closed catalogue (tests first, R10).** `ReportKind`: the 15 kinds of the schema with their wire names, the subject message key (`report.subject.` plus the kind with `.` written `_`), the closed kind of `detail` each carries (completion report, plan, epic, cleanup job, task activity, none) and the owner transition. `epic.overlap_found` is not in it. Done when: a test derives the expected kinds from the schema's `kind` enum at run time (R15 item 4 shape) and equals the enum; a kind outside it is refused by the codec; the subject keys follow the naming rule (the 15 keys of the pm-api `reports.en.properties` are the owed outside half, listed below).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The writer seam and the one source that exists (tests first, R10).** `ReportSink`, the port a server transition calls after its own transaction committed and outside it, taking kind, `from`, the argument maps and the detail; `created_at` is the instant the thing happened, `sent_at` the instant the journal appended it, so a report written at the next start after a stop carries a later `sent_at`. A report a committed transition still owed at a stop is written at the next start from the scope's durable intent. The one source built here is `plan.hold_released`: an adapter over `StalledScopeDetector.OperatorPort.holdReleased` writes exactly one report per released hold, `from` project and plan, or project and epic for an epic scope (the detector covers both, `StalledScopeDetector.java:458,471`). Done when: a released stalled hold writes one report of that kind with its `from`, subject key, `created_at` and `detail` (a test that fails at `820d9a5c`), an epic's released stall writes `from` project and epic, a hold that never ends writes none, and an owed report is written once at the next start (a killed-writer fixture).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The journal and its fold (tests first, R10, R14).** `ReportJournal` over `state/reports.jsonl` with its own leaf lock (`LockKey.reports`, the OS lock on the sidecar like the audit log's); append through the JSONL append path; the fold of events to the state of each report (unread, or read with `read_at`, channel and device); the next id follows the highest id of the journal, which a `deleted` event carries as `last_report_id`, so no id is reused. Unread reports are never removed by this code. The documentation of the store goes with it: the guide section, one ADR for the journal's placement and lock, the condensed Report Journal section of the specification, and the Traceability rows of PM-WF-21. Done when: the fold after a reload equals the fold before; the id after a `deleted` event follows `last_report_id`; two concurrent appends allocate two ids; a torn tail is repaired by the next append; `LockKeyTest` and `LockOrderTest` show the key at the leaf level after every other level.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **Read per machine (tests first, R10).** Mark one report read, mark exactly the ids named (never one that arrived since), mark all shown; each appends one `read` event with channel and device, only for reports still unread, so marking twice changes nothing and a report read on one device is read on every device. Done when: each way sets `read_at` once with channel and device; a second mark returns the same state and appends nothing; an id that does not exist is refused with its own refusal; the fold after a restart keeps the read state.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form.

## Standing Constraints

- **Out of scope:** the sources of the other 14 kinds; the journaled rewrite that deletes read reports (PLAN-CL-31); the list, the read acts' representation and the completion report (PLAN-CL-21); routes and event streams; the navigation figures (L-40).
- **Sources owed to the transition-owning plans of this epic** (each calls `ReportSink` once its transition exists, and each of these plans carries the C-9 clause: it declares `ReportSink` only if this plan has not landed it, with this plan's name and shape, `core.service.ReportSink`): `plan.started` (PLAN-CL-82 deliverable 3, `CreateScopeSequence`, the `start.create-scope` transaction; runtime-model `:454`; carries the clause), `plan.ended` (PLAN-CL-16; carries the clause), `plan.hold_released` for a hold released by an act, and the self-release of every hold kind other than `stalled` (PLAN-CL-17 deliverable 4, which widens `StalledScopeDetector.OperatorPort` to its `Hold` record; carries the clause), `plan.revised` (PLAN-CL-43; carries the clause), `epic.launchable` and `epic.waits_overlap` (PLAN-CL-08; carries the clause), `epic.recut_applied` (PLAN-CL-10; carries the clause), `epic.through` and `epic.ended` (PLAN-CL-09; carries the clause), `project.released` (PLAN-CL-13; carries the clause), `source.flagged` (PLAN-CL-60; carries the clause), `decision.closed_elsewhere` (PLAN-CL-37; carries the clause), `task.off_track` (PLAN-CL-46; carries the clause), `system.cleanup_due` (PLAN-CL-31; carries the clause as a guard only, this plan being its hard edge). `project.onboarded` has no producer in this epic (the onboarding unit `project-onboarding-unit` is no plan of it) and is entered in the owed-outside register of PLAN-CL-01. The package `operator-reports` therefore stays `open` after this plan.
- **Owed outside:** the 15 `report.subject.*` message keys and their arguments are the `pm-api` texts of `plan-marshall/pm-mcp-clients` (`reports.en.properties`, `reports.de.properties`); parity of their keys with `ReportKind` is checked by the assembly that sees both. The routes `GET/POST /api/v1/reports*` and the stream `reports/events` are `pm-mcp-server` of `plan-marshall/plan-marshall-mcp`.
- **No second append path:** the journal uses `JsonlStoreFile`, which is never rewritten (`JsonlStoreFile.java:38`); this plan adds no rewrite.
- **The journal is machine-wide:** no project lock is taken; the leaf lock is the last lock of any transaction (`LockOrder`).
- **Operator decisions still owed (R07):** none.
- Orchestrator (2026-12-11, grilling pass): the report kinds `plan.revised` → PLAN-CL-43, `decision.closed_elsewhere` → PLAN-CL-37, `source.flagged` → PLAN-CL-60, `task.off_track` → PLAN-CL-46; `project.onboarded` → the owed-outside register (PLAN-CL-01).
- Orchestrator (2026-12-11, grilling pass 2): the report kind `plan.started` is owned by PLAN-CL-82 deliverable 3 (`CreateScopeSequence`, the `start.create-scope` transaction; runtime-model `:454`), not by the plan-control plans of WS-04.
- Orchestrator (2026-12-11, grilling pass 4, D-1, ~85 %): every plan that owns a report kind's transition carries the C-9 clause (declare `ReportSink` only if this plan has not landed it, with this plan's name and shape); the owner list above names each kind's plan and its clause, now including PLAN-CL-08, -09, -10, -13, -43, -60 and -82 (`plan.started`); the clause stands in for an edge to this plan for the port (PLAN-CL-31 keeps its hard edge for the journal).
- Orchestrator (2026-12-11, grilling pass 5, D-9, ~70 %): `plan.hold_released` for a hold released by an act is written by PLAN-CL-17 deliverable 4 through `ReportSink`, which also widens `StalledScopeDetector.OperatorPort` to its `Hold` record; this plan's adapter covers the stalled self-release only, and sets `from` to the epic for an epic scope.
- **ADR rule (R11):** one ADR in `pm-core/doc/adr/core-store/` at the next free number at outline time, renumbered against `origin/main` before finalize and after every rebase.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited. Shipped `.properties` and `.schema.json` files stay byte-stable (the schema is read, not changed).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `report-event.schema.json:17` lists exactly 15 kinds without `epic.overlap_found`, and `:6-8` makes the event a closed object with `format_version` `1`; `RemovedSchemaMembersTest.java:283` pins the overlap kind's absence.
- OBSERVED: no `Report*` type exists in `pm-core/src/main/java/de/planmarshall/core/store/` and `LockKey` has no reports factory (the leaf factories are `auditLog` at `LockKey.java:335` and `mailbox`; `LockLevel.java:47` is `LEAF`).
- OBSERVED: `JsonlStoreFile.java:38` states a JSONL store is never rewritten, so the cleanup's rewrite of read reports needs its own decision (PLAN-CL-31).
- OBSERVED: `StalledScopeDetector.java:64` declares `HOLD_RELEASED = "plan.hold_released"`, `:240` the port method `holdReleased(hold, report)`, `:397` its only call; the report record behind it does not exist.
- OBSERVED: `pm-mcp-clients` `origin/main` `6990689a` carries 15 `report.subject.*` keys in `reports.en.properties`, one per kind of the schema.
- OBSERVED: the Runtime Model § Reports to the Operator (documentation repository, `origin/main`) names the catalogue, the fold and `rep-NNNN`; `doc/specification/store-schemas/12-machine-stores.adoc:264-276` names the journal, its leaf lock and its three events.
- HYPOTHESIS: the report an interrupted transition still owes rides the same durable intent as the audit records it owes (`OwedAuditEvents`, the transaction journal) or a sibling record — verify-first at `OwedAuditEvents.java` and `ScopeTransaction.java`; if the answer adds a file outside the Expected Surface, the plan stops and reports (R07).
- HYPOTHESIS: `ReportSink` belongs beside `AuditSink` in `pm-core/.../core/service/` — verify-at-outline.
- Verify-first clause: the outline reads the code and specification points above at the head of `main` before it scopes; a refutation loops back to re-scope.

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ReportKind.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ReportEvent.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ReportEventCodec.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ReportJournal.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/ReportSink.java` (new)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LockKey.java`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ReportKindTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ReportEventCodecTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ReportEventSchemaParityTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ReportJournalTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/LockKeyTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/LockOrderTest.java`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/testing/generators/ReportEventGenerator.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java` [append]
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/HoldReleasedReport.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/HoldReleasedReportTest.java` (new)
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-start.adoc`
- HYPOTHESIS: `pm-core/doc/adr/core-store/NNN-the-report-journal-is-one-leaf-locked-journal.adoc` (new; NNN the next free number at outline)
- OBSERVED: `doc/specification/store-schemas/12-machine-stores.adoc`
- OBSERVED: `doc/plans/operator-reports.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `report-event.schema.json` (read only), `StalledScopeDetector.java` (read only; the adapter wraps its port), `doc/plans/README.adoc` (the row stays `open`), the `pm-api` texts.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- PLAN-CL-21 consumes this plan's journal and read acts and follows it. PLAN-CL-31 adds the journaled rewrite to the same journal class and follows it.
- Overlaps with PLAN-CL-30 and PLAN-CL-31 in `doc/specification/store-schemas/12-machine-stores.adoc` and `core-store.adoc`, and with PLAN-CL-31 in `ReportJournal.java`; run this plan first. The `LockKey.java` and `CoreGenerators.java` edits are append-shaped and also taken by PLAN-CL-30 and PLAN-CL-31.
- Overlaps with PLAN-CL-17 on `StalledScopeDetector.OperatorPort` (PLAN-CL-17 widens it to its `Hold` record) and `HoldReleasedReport.java` (the adapter over that port); no edge, never concurrently, and the later lander adapts `HoldReleasedReport` to the port as it stands then.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-20-operator-report-store.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
