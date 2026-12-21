# PLAN-CL-99: The fourth shared leftover plan: what the needs-operator summary and the scope event stream still get wrong after PLAN-CL-98

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
package: process-and-overview (open items; the package row stays `open` until this plan lands)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-99-shared-leftovers-four.md` and is queued as one row file, `queue/PLAN-CL-99.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. This is the successor of `PLAN-CL-98` as the epic's ONE shared leftover plan (operator rule of 2026-12-13): `PLAN-CL-98` shipped and its landing left majors that sit on no staged plan's location.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R15: `pm-workflow` and `pm-runtime` code.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-service.adoc`, `pm-workflow/doc/developer/workflow-plan.adoc`, `pm-runtime/doc/developer/runtime-web.adoc`; ADR directories `pm-core/doc/adr/core-service/`, `pm-workflow/doc/adr/workflow-plan/`, `pm-runtime/doc/adr/runtime-web/` (the next free number at outline time, R11).
- R12 log message holders: only where a deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `javadoc`; say in the first progress note which you read.

## Objective

One deliverable, two defects the `PLAN-CL-98` landing (`landings/PLAN-CL-98.md`, merge `cb1013a73`) left in merged code, both on the needs-operator summary and its event stream: the workspace setup count is still multiplied by the number of plans (the lane's message says it fixed this), and the test that stands for "a paused plan adds no needs-operator item" calls no production code and cannot fail; the scope event stream's `resume()` still spends a sequence number, which the `PLAN-CL-98` Done-when forbade. Later leftovers that fit no staged plan on a similar location are appended here (cap 8 for additions, 8 as staged: a further addition needs a new shared plan) until it is launched.

## Provenance

- Deliverable 1: the `PLAN-CL-98` landing, three-layer read at merge `cb1013a73`; the first two points are re-read by the orchestrator at that commit: `PlanNeedsOperator.contributions` (`PlanNeedsOperator.java:148-166`) puts the plan's own setups and the workspace setups into one list (`classifyWorkspace` `:183-192`), emits `Entry(SETUP, addresses.size(), addresses.getFirst())`, and `NeedsOperator.mergeContributions` (`NeedsOperator.java:178-190`) merges counts per address with `Math::max`, so two plans with an own setup each (different first addresses) and one shared workspace setup add up to 4 where the truth is 3; `RunningWorkTest.pausedPlanAddsNoItem` (`RunningWorkTest.java:198-209`) builds a `PlanFacts` with an empty needs-operator and asserts it is empty; `ScopeEventStream.resetEvent` (`ScopeEventStream.java:185`) does `lastResetSeq = ++lastSeq`.
- Owed outside: the assembly's wiring of the event stream and the needs-operator sources (see `doc/plans/owed-outside.adoc`).

## Deliverables

One deliverable, tests first. It re-reads its points at the head of `main` first and says in the progress note what it found. A part not built is said so in the landing message and the pull request. Every "Done when" below says "fails at `{sha}`" only for behaviour this plan introduces, and "holds at" for a preservation clause.

1. **The workspace setup is counted once per project, the paused-plan test can fail, and a reset does not spend a sequence number (tests first, R10, R15).** (a) Verify first, at the head of `main`: read `PlanNeedsOperator` (`contributions`, `classifyWorkspace`), `NeedsOperator` (`mergeContributions`, `fitsScope`, `summarize`), `PlanNeedsOperatorTest` and `NeedsOperatorTest` (`workspaceSetupNotMultiplied`, `twoPlanSourcesShareOneWorkspaceSetup`, which cover plans with no own setup only), `RunningWorkTest.pausedPlanAddsNoItem`, `ScopeEventStream` (`resume`, `resetEvent`, `close`) and its test, and `WorkflowStatus.Activity.PAUSED` with its consumers; say in the progress note what the head covers now and build only the rest. (b) A plan source reports only its own setups under the address of its own first setup, and the workspace setups once, under the workspace address, so that the project summary counts a workspace setup once however many plans a project has; the merge keeps its same-address dedupe. (c) The paused-plan clause is proved against production code: either `PlanNeedsOperator` has the paused handling the clause names (a paused plan adds no item) and a test builds a plan source from a paused plan's records and asserts the contributions, or the clause is struck from the specification and the ADR with the reason; state which in the ADR (the orchestrator's recommendation: build it, about 60 %; if the operator-facing behaviour of a paused plan is unclear, ask once at the outline). The vacuous test is replaced, never kept. (d) `ScopeEventStream.resume()` and the reset it answers do not advance the sequence used by published events (the reset carries the last sequence, or its own counter the stream documents); the class Javadoc and `runtime-web.adoc` state the thread-safety, the `stream.closed` event and the refusal after close, and `core-service.adoc` names `unavailableKinds`, `ownedKinds()` and the scope filter (the `PLAN-CL-98` landing's R06 gaps). One ADR records the counting rule and the paused decision.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:** a project with one open workspace setup and two plans that each hold one own setup reports a setup count of 3, not 4 (fails at `cb1013a73`: each plan source reports 2 under its own first address and the merge sums them); the same project with one plan reports 2, and a project with only the workspace setup reports 1 (matched controls); the paused-plan test builds the production source and asserts its contributions, and fails when the paused handling is removed (fails at `cb1013a73`: the existing test calls no production code); two consecutive events published around a `resume()` carry consecutive sequence numbers (fails at `cb1013a73`: the reset consumes one); the developer guides name what is stated above; the ADR number is unique in its directory.

## Standing Constraints

- Out of scope: the routes and transport of the overview, the web app, and every wiring the register names as owed to the assembly.
- Owed outside: see Provenance.
- Orchestrator (2026-12-21, ~80 %): this plan is the fourth shared leftover plan, opened because `PLAN-CL-98` shipped and no staged plan sits on the location of its majors; later leftovers that fit no staged plan on a similar location are appended here (cap 8 for additions, 8 as staged) until it is launched.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read from the `PLAN-CL-98` landing at `cb1013a73` (2026-12-21) by a read-only leaf and re-read by the orchestrator; the plan re-grounds each claim at its emit.

- OBSERVED: `PlanNeedsOperator.contributions` groups the plan's setups and the workspace setups into one list and reports its size under its first address (`PlanNeedsOperator.java:148-166`, `:183-192`); `NeedsOperator.mergeContributions` merges counts per address with `Math::max` (`NeedsOperator.java:178-190`).
- OBSERVED: `RunningWorkTest.pausedPlanAddsNoItem` builds a plan fact with an empty needs-operator entry and asserts it is empty (`RunningWorkTest.java:198-209`).
- OBSERVED: `ScopeEventStream.resetEvent` increments the last sequence (`ScopeEventStream.java:185`).
- HYPOTHESIS: `PlanNeedsOperator` has no paused handling at all — confirm or refute at `PlanNeedsOperator.java` § `contributions` and its consumers of `WorkflowStatus.Activity.PAUSED` (verify-at-outline).

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanNeedsOperator.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanNeedsOperatorTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/RunningWorkTest.java`
- `pm-core/src/main/java/de/planmarshall/core/service/NeedsOperator.java`
- `pm-core/src/test/java/de/planmarshall/core/service/NeedsOperatorTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/web/ScopeEventStream.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/web/ScopeEventStreamTest.java`
- `pm-core/doc/developer/core-service.adoc`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-runtime/doc/developer/runtime-web.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (the assembly's wiring is owed outside and does not block the engine's deliverables).
- Overlaps: `doc/plans/README.adoc` and `doc/Traceability.adoc` with every plan that closes a package; `NeedsOperator.java` with `PLAN-CL-82` and `PLAN-CL-76`. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-99-shared-leftovers-four.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
