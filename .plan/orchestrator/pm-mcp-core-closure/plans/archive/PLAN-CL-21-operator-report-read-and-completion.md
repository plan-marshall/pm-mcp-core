# PLAN-CL-21: The operator report read side and the completion report

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: operator-reports (tasks 6, 7 and 8)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-21-operator-report-read-and-completion.md` and is queued as one row file, `queue/PLAN-CL-21.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R06, R07, R08, R10, R11, R12, R13, R15, R18, R19, R20. (R10: every claim is proved by a test that fails first; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-report.adoc` (new, one file for the new package) and ADR directory `pm-workflow/doc/adr/workflow-report/` (new); layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Make the stored reports readable and give an ended plan its completion report. The read side lists the unread reports newest first, grouped by project, then epic and plan, with their count; it pages through the read ones, marks reports read, announces what changed, and marks a report read when its detail is opened. The completion report is a view of an ended plan built from its archive entry and its records: outcome, reason, pull request, deliverables done, size of change, re-planning records, decisions, duration and its section of tokens. The Tokens section shows usage only, every figure the unified one of `UsageAggregate`, with no cost, limit or budget. The routes, the event stream and the `pm-api` representation are the assembly's; this plan is the logic they call.

## Provenance

- PLAN-V2-41 D7 (the endpoints; package task 6), the logic only (list, grouping, count, marking, the two event payloads, the `detail` link, addressing through `EntityAddress`): deliverable 1. The routes are owed outside.
- PLAN-V2-41 D8 (the completion report and the detail; package task 7): deliverable 2. The own calls and the change map the spec names are PLAN-CL-50 (they extend this view); the fix balance (`net_worse`, `fix_balance[]`, PM-WATCH-PHASE-116) is built by PLAN-CL-85 (G2), which fills the seam deliverable 2 offers.
- PLAN-V2-41 D9 (the Tokens section; package task 8): deliverable 3.
- PLAN-V2-41 D10 (navigation figures, deferred as L-40): dropped, the package's _Left out_.

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The read side of the reports (tests first, R10).** A `ReportService` over the journal of PLAN-CL-20: the unread list, newest first, grouped by project then epic and plan, with the count of unread reports; the paged list of all states by cursor; marking one, marking exactly the ids named, marking all shown, each by calling PLAN-CL-20's one marking act, `ReportJournal.markRead(transaction, auditSink, List<ReportId>, ReportChannel, deviceId)` (it returns `Optional<ReportEvent>`, appends only the still-unread ids and does nothing when all are read; the paging, the grouping and the "all shown" id set are this plan's, `Fold.unread()` and `Fold.report(id)` are the journal's only read helpers), which owns the marking's semantics (once per machine, only still-unread reports, never one that arrived since); the payloads of the two events `report.sent` and `report.read` (the ids); the representation of a report with the addresses of its project, epic and plan and its `detail` link, resolved through `EntityAddress`; opening a detail marks the report read through the same call. A report whose subject was deleted by the cleanup resolves to "deleted" with the date. Developer guide section and one ADR for the package placement go with it. Done when: the list returns unread reports only, newest first, grouped, with their count; each way of marking and the opening of a detail calls PLAN-CL-20's `markRead` once with the ids, channel and device it was given (a wiring test over the real journal; the act's own properties are PLAN-CL-20's tests and are not proved again here); each of these fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The completion report of an ended plan (tests first, R10).** `PlanCompletionReport`, built read-only from the plan's archive entry, located through `PlanLocation.locate(planId)` of PLAN-CL-15 (`Archived(Path directory)` or `Deleted(Path tombstone)`), and from its records read by path: the outcome (one of the eight: `merged`, `no_change`, `handed_back`, `returned`, `cancelled`, `abandoned`, `released`, `aborted`) with its reason; the sections the deliverables done of the total (or none yet with the phase it ended in), the pull request with the size of its change and the count of unplanned changes (`ChangeSize`), the re-planning records and the decisions taken, each read through a port this plan declares in `workflow.report` (EasyMock in the tests; the assembly wires the owner's reader), each section reported as not built, never empty, until its owner's reader lands behind the port; and its duration (from the status's `created_at`, typed by PLAN-CL-22, to the end instant) with the pause it was held. The pause figure reads the metrics `wait` rows through PLAN-CL-26's typed `WaitRow` (landed: `MetricsCodec.readWaitRow`, `Document.waitRows`), written by PLAN-CL-26, PLAN-CL-23 and the other wait owners, when present, and is otherwise reported as not built, never as zero; the slicing by sleep spans is `PauseSlices` of `pm-core` (`core.store`), which this plan uses and does not copy. A plan that has not ended is refused `not_ended` with its state; a plan the cleanup deleted answers its tombstone. The view is the same for an archived plan. The report offers one seam for the fix balance per remediation round, which PLAN-CL-85 fills; until then the section is reported as not built, never as an empty balance. Done when: one fixture per outcome yields its report; each of the four port-read sections shows its content from an EasyMock-filled port and is shown as not built when the port has nothing behind it; an archived plan yields the same report as when it ended; an unended plan is refused; a deleted plan answers "deleted"; the fix-balance seam with nothing behind it shows the section as not built (an EasyMock-filled seam shows its rounds); a plan with metrics `wait` rows shows the pause they sum to and a plan without them shows the pause figure as not built; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The Tokens section (tests first, R10).** Inside the completion report: the total with its split (input, output) and the plan's wall time; per phase; per role with the harness, model and effort the role pins; per model and harness; the waste (the tokens of tasks of spend class `no_product`, and of retries and remediation by cause class); the coverage (tasks unmeasured with their reasons, the total shown as a floor). Every figure is the one of `UsageAggregate` (`byPhase`, `byRole`, `byModelAndHarness`, `bySpendClass`, `byCauseClass`), from the one derivation of `PlanTokens`; there is no cost, no limit, no budget line, no projection. Done when: each grouping equals the aggregate of the same rows computed directly; a plan with an unmeasured task shows its total as a floor with the reason; a test asserts the section has no member named cost, limit, budget or projection; the figures of a plan are the same before and after a restart.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `test -pl pm-workflow -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a section of the report this plan could not build is listed as not built.

## Standing Constraints

- **Out of scope:** the record, catalogue and journal (PLAN-CL-20); the own calls and the change map of the completion report (PLAN-CL-50); the fix balance `net_worse` and its fix-attribution records (PLAN-CL-85); the epic's completion review and landing record; the cleanup's deletion; the navigation figures (L-40).
- **Placement is forced by the dependency rules:** the view needs `EntityAddress` and `PlanTokens` (`pm-workflow`) and the journal (`pm-core`), and `pm-runtime` may not depend on `pm-workflow`, so the logic is `pm-workflow`; the package file's wording "pm-runtime" is superseded.
- **Owed outside:** the routes `GET /api/v1/reports*`, `GET /api/v1/plans/{plan_id}/completion` and the stream `reports/events` (`pm-mcp-server` of `plan-marshall/plan-marshall-mcp`); the representation types (`PlanCompletionReport`, `ReadReportsRequest`, `ReadReportsResponse`, `ReportFrom` of `pm-api` in `plan-marshall/pm-mcp-clients`) and the mapping onto them; the rendering in both clients.
- **Operator decisions still owed (R07):** none.
- Operator decision (2026-12-11, grilling G2): the fix balance (`net_worse`, `fix_balance[]`, PM-WATCH-PHASE-116) is built by PLAN-CL-85 (WS-05), which builds on this plan; this plan leaves `net_worse` to it and offers only the completion report's seam that PLAN-CL-85 fills.
- Orchestrator (2026-12-11, grilling pass 3, D-8, ~70 %): `PLAN-CL-22` becomes a hard edge (the duration reads the typed `created_at`); the "pause it was held" figure reads the metrics `wait` rows (typed by PLAN-CL-26, written by PLAN-CL-26 and PLAN-CL-23) when present, else it is reported as not built; `PauseSlices` (`pm-runtime`) is not used from `pm-workflow`. No edge to PLAN-CL-23; the edge to PLAN-CL-26 is added by pass 5 (D-12).
- Orchestrator (2026-12-11, grilling pass 4, D-2, ~75 %): deliverable 2's sections deliverables done, pull request with unplanned changes, re-planning records and decisions are read through ports declared in `workflow.report` (EasyMock in the tests, the assembly wires the owners' readers); each is reported as not built until its owner lands behind its port; no edge is added.
- Orchestrator (2026-12-11, grilling pass 4, D-3, ~70 %): deliverable 1 calls PLAN-CL-20's read acts for every marking and for the opening of a detail; its tests prove the wiring only, the acts' semantics staying PLAN-CL-20's tests.
- Orchestrator (2026-12-11, grilling pass 5, D-12, ~75 %): hard edge PLAN-CL-21 → PLAN-CL-26, revising pass 3's D-8 "no edge": the code keeps a `wait` row as raw JSON until PLAN-CL-26 types it (`MetricsCodec.java:50-51`), so the pause figure reads PLAN-CL-26's typed row; a plan with no `wait` rows still shows the pause as not built.
- **ADR rule (R11):** the next free number in `pm-workflow/doc/adr/workflow-report/` at outline time (the directory is new, so `001`), renumbered against `origin/main` before finalize.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited. Shipped `.properties` and `.schema.json` files stay byte-stable.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `PlanTokens.java:39` is the record of a plan's token facts derived from `MetricsRow`s through `UsageAggregate`; `UsageAggregate.java:303,316,324,333,341` carry `byPhase`, `byRole`, `byModelAndHarness`, `byCauseClass`, `bySpendClass`.
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PlanTokens.java:39, UsageAggregate.java:303-341
- OBSERVED: `pm-workflow/.../engine/EntityAddress.java` exists; `pm-runtime` relies on `pm-core` and `pm-api` alone (`CLAUDE.md` Dependency Rules), so the view cannot sit in `pm-runtime`.
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EntityAddress record exists; pm-runtime depends on pm-core and pm-api alone
- OBSERVED: `pm-workflow/.../finalize/ChangeSize.java` holds the size of a plan's change at one capture.
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ChangeSize record in finalize
- OBSERVED (re-grounded 2026-12-14 at `9b78d1727`): no `ReportService` and no `PlanCompletionReport` exist in `pm-core`, `pm-workflow` or `pm-runtime` main. `pm-core` `core.store` now holds `PlanLocation` (locates a plan as live, archived or deleted) and `PlanArchive` (PLAN-CL-15), and `ReportJournal`, `ReportEvent` and `ReportSink` (PLAN-CL-20).
  - verdict: contradicted | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: no | evidence: PlanLocation and PlanArchive, ReportJournal/ReportEvent/ReportSink now exist; claim corrected in place
- OBSERVED: the Runtime Model § Completion report (documentation repository, `origin/main`) names the sections of the report; the plan's outcomes are the eight listed in § Ended Work.
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: runtime-model/01-processes-and-transport.adoc:472 completion-report, :431 Ended Work
- OBSERVED (re-grounded 2026-12-14 at `9b78d1727`): PLAN-CL-15 landed no archive read port; it landed `PlanLocation.locate(planId)`, answering `Archived(Path directory)` or `Deleted(Path tombstone)`, so the archive entry's records are read by path. The four schemas exist in `core.store` resources. The records behind the four port-read sections remain read by the adapters the assembly wires behind this plan's ports (D-2). The records behind the four port-read sections (pull request, deliverables done, re-planning, decisions; likely `references.schema.json`, `task-record.schema.json`, `replan-record.schema.json` and `decision-record.schema.json` of `core.store`) are read by the adapters the assembly wires behind this plan's ports (D-2), not by this plan.
  - verdict: contradicted | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: PLAN-CL-15 landed PlanLocation.locate (Archived/Deleted path), no archive read port; claim and deliverable 2 corrected in place
- DECIDED (grilling pass 3, D-8; pass 5, D-12): the plan's duration comes from the typed `created_at` (PLAN-CL-22) and the end instant; the pause from the metrics `wait` rows (PLAN-CL-26's typed row, a hard edge) when present, else not built.
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: WorkflowStatus.createdAt typed Instant at :113; typed WaitRow landed in #892
- OBSERVED (re-grounded 2026-12-14 at `9b78d1727`): PLAN-CL-26 landed (#892): the codec owns the `wait` row and reads it typed (`MetricsCodec.java:52-54`, `readWaitRow`, `Document.waitRows`, the typed `WaitRow(phase, waitReason, deliberate, durationMs, startedAt)`); only `phase_close` and `served_read` stay raw. `PauseSlices` lives in `pm-core` `core.store.PauseSlices` (ADR core-store/108), so `pm-workflow` may use it.
  - verdict: contradicted | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: MetricsCodec reads wait rows typed; PauseSlices is in pm-core core.store; claim and deliverable 2 corrected in place
- Verify-first clause: the outline reads the archive port, the records and the aggregate methods above at the head of `main` before it scopes; a refutation loops back to re-scope.
  - verdict: unverifiable | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: a procedural instruction, not a fact; its re-scope trigger fired for claims 5 and 7

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/report/ReportService.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/report/ReportList.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/report/ReportLinks.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/report/PlanCompletionReport.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/report/CompletionTokens.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/report/CompletionSections.java` (new, name at outline; the ports of the four port-read sections of deliverable 2, D-2)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/report/package-info.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/report/ReportServiceTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/report/PlanCompletionReportTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/report/CompletionTokensTest.java` (new)
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/WorkflowGenerators.java` [append]
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-report.adoc` (new)
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-report/001-the-report-views-live-in-workflow.adoc` (new)
- OBSERVED: `pm-workflow/README.adoc`
- OBSERVED: `doc/plans/operator-reports.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): the journal and codec of PLAN-CL-20 (read through their public API), `PlanTokens.java`, `UsageAggregate.java`, `ChangeSize.java`, `EntityAddress.java` (read only), `doc/plans/README.adoc`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-20, PLAN-CL-15, PLAN-CL-22, PLAN-CL-26
- Waits outside this epic: none.
- The metrics `wait` rows are read through PLAN-CL-26's typed row (a hard edge, D-12); PLAN-CL-26, PLAN-CL-23 and the other wait owners write them, and with none the pause figure is reported not built, so PLAN-CL-23 is no edge.
- PLAN-CL-50 extends the completion view with the own calls and the change map and follows this plan; PLAN-CL-85 fills its fix-balance seam and follows it as well. PLAN-CL-24 reads the archive for ended work through the same PLAN-CL-15 port; the two do not share files.
- Overlaps with PLAN-CL-20 in `doc/plans/operator-reports.adoc` and `doc/Traceability.adoc`; this plan follows it. The `WorkflowGenerators.java` edit is append-shaped and shared with the other `pm-workflow` plans of this workstream.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-21-operator-report-read-and-completion.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
