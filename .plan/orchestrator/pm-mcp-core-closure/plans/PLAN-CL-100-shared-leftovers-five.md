# PLAN-CL-100: The fifth shared leftover plan: what a paused plan still owes the operator, and the workspace setup source nobody owns

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
package: process-and-overview (open items; the package row stays `open` until the owed-outside rows it names land)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-100-shared-leftovers-five.md` and is queued as one row file, `queue/PLAN-CL-100.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. This is the successor of `PLAN-CL-99` as the epic's ONE shared leftover plan (operator rule of 2026-12-13): `PLAN-CL-99` shipped and its landing left majors that sit on no staged plan's location.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-plan.adoc`, `pm-core/doc/developer/core-service.adoc`; ADR directory `pm-workflow/doc/adr/workflow-plan/` (the next free number at outline time, R11).
- R12 log message holders: only where a deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `javadoc`; say in the first progress note which you read.

## Objective

One deliverable, two defects the `PLAN-CL-99` landing (`landings/PLAN-CL-99.md`, merge `916b5fc7e`) left in merged code, both on the needs-operator summary: a paused plan now hides everything it owes the operator, although the lifecycle specification keeps a paused plan's operator waits open and answerable, and the owed-outside register has no row for the workspace-scope source the ADR and the lane's message rely on. Later leftovers that fit no staged plan on a similar location are appended here (cap 8 for additions, 5 as staged: a further addition needs a new shared plan) until it is launched.

## Provenance

- Deliverable 1: the `PLAN-CL-99` landing, three-layer read at merge `916b5fc7e`; both points are re-read by the orchestrator at that commit. `PlanNeedsOperator.contributions` (`PlanNeedsOperator.java:164-166`) returns an empty list for a plan whose stored status derives the activity `PAUSED`, before it reads the plan's questions (`classifyPlan`), the workspace setups (`classifyWorkspace`) or the waiver requests, so a paused plan's open decisions, operator waits, waiver requests and the project's workspace setups all vanish from the plan, project and epic summaries and from the `needs_operator.changed` counts. The specification text the clause came from (`runtime-model/01-processes-and-transport.adoc:394`, "A paused plan is no kind: ... shows by its activity") says a pause adds no item of its own; `runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc:21` says "the plan's operator waits stay open and can be answered, its holds keep their acts" and `:77` that an answer to a paused plan's operator wait is recorded. ADR `workflow-plan/041` cites that lifecycle section as a source and states the opposite of its "What a pause keeps" bullet. The second point: `doc/plans/owed-outside.adoc` was not touched by the merge and no row names a workspace-scope `NeedsOperatorSource` (the needs-operator rows are the routes, machine list and event set, and the publisher), although ADR `workflow-plan/041` Alternatives item 1, the lane's message and the review disposition all say the workspace-level source is owed outside.
- Owed outside: the assembly's wiring of the event stream and the needs-operator sources (see `doc/plans/owed-outside.adoc`).

## Deliverables

One deliverable, tests first. It re-reads its points at the head of `main` first and says in the progress note what it found. A part not built is said so in the landing message and the pull request. Every "Done when" below says "fails at `{sha}`" only for behaviour this plan introduces, and "holds at" for a preservation clause.

1. **A paused plan keeps contributing what it owes the operator, and the workspace-scope source is a register row (tests first, R10, R15).** (a) Verify first, at the head of `main`: read `PlanNeedsOperator` (`contributions`, `StoredRecords.paused`, `classifyPlan`, `classifyWorkspace`), `PlanNeedsOperatorTest.pausedPlanContributesNothing`, ADR `workflow-plan/041` and the two specification passages named in Provenance; say in the progress note what the head covers now and build only the rest. (b) A paused plan contributes its own open decisions, operator waits and waiver requests and the workspace setups exactly as a running plan does, because the pause itself adds no item (the orchestrator's decision, about 75 %: the lifecycle specification keeps the operator waits of a paused plan answerable; if the plan finds the specification says otherwise at the head, it says so in the ADR and asks the operator once at the outline). The `paused()` read and the `waiverRequests()` read of one `contributions()` call do not disagree: the status is read once per call. A plan with an absent status and a plan with an unreadable status keep their present behaviour (absent is not paused; unreadable throws and the composer reports the kind unavailable). (c) The superseded rule is replaced, not layered: ADR `workflow-plan/041` is amended (or a new ADR supersedes the paused bullet and says so), the `PlanNeedsOperator` Javadoc and `workflow-plan.adoc` state the new rule, and the test that stands for the old rule is rewritten to assert the new one against production code. (d) `doc/plans/owed-outside.adoc` gains one row, "a workspace-scope `NeedsOperatorSource` that reports the project-owned workspace setups without a plan", owner `plan-marshall-mcp` (the assembly) or a follow-up here, package `process-and-overview`, so that a project with no plan shows no workspace setup only by a stated debt.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:** a paused plan that holds one open decision contributes a decision count of 1, and the same plan with its pause record removed contributes the same (fails at `916b5fc7e`: the paused plan contributes an empty list); a project whose only plan is paused and which has one open workspace setup reports a setup count of 1 (fails at `916b5fc7e`: it reports none); a plan in the activity `PAUSING` contributes as a running plan does (matched control; holds at `916b5fc7e`); the status is read once per `contributions()` call (a test counts the reads on a recording source); a plan with an absent status contributes as a running plan and a plan with an unreadable status is reported unavailable by the composer (holds at `916b5fc7e`); the test that stood for "a paused plan adds no item" now asserts the new rule against the production source and fails when the early return is put back (fails at `916b5fc7e`); ADR `workflow-plan/041` no longer states the opposite of the lifecycle specification and the ADR number is unique in its directory; `owed-outside.adoc` carries the workspace-scope source row.

## Standing Constraints

- Out of scope: the routes and transport of the overview, the web app, the event stream, and every wiring the register names as owed to the assembly.
- Owed outside: see Provenance.
- Orchestrator (2026-12-21, ~80 %): this plan is the fifth shared leftover plan, opened because `PLAN-CL-99` shipped and no staged plan sits on the location of its majors; later leftovers that fit no staged plan on a similar location are appended here (cap 8 for additions, 5 as staged) until it is launched.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read from the `PLAN-CL-99` landing at `916b5fc7e` (2026-12-21) by a read-only leaf and re-read by the orchestrator; the plan re-grounds each claim at its emit.

- OBSERVED: `PlanNeedsOperator.contributions` returns `List.of()` for a `StoredRecords` whose `paused()` is true, before any question, waiver request or workspace setup is read (`PlanNeedsOperator.java:164-166`).
- OBSERVED: `doc/plans/owed-outside.adoc` carries no row for a workspace-scope `NeedsOperatorSource`; `owed-outside.adoc` is not in the merge's file list.
- HYPOTHESIS: the lifecycle specification's "operator waits stay open and can be answered" for a paused plan (`runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc:21`, `:77`) governs the needs-operator summary too — confirm at the head and at the documentation repository's `origin/main` (its checkout lags, see the project memory) before building (verify-at-outline).

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanNeedsOperator.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanNeedsOperatorTest.java`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-core/doc/developer/core-service.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (the assembly's wiring is owed outside and does not block the engine's deliverables).
- Overlaps: `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc` and `doc/Traceability.adoc` with every plan that closes a package. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-100-shared-leftovers-five.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
