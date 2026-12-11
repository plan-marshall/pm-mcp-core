# PLAN-V2-292: The unit adapter of the positioned layout: the graph of a verified unit with a caller-supplied node id (second half of PLAN-V2-44)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-02
origin: the cut of PLAN-V2-44 (six deliverables, one over the cap of five), on the operator's word of 2026-12-10 ("1, 2 yes"). PLAN-V2-44 keeps the neutral graph, the layered layout, the text width, the form and bound, the golden tests and the documents; this plan is its old Deliverable 4.
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-292-the-unit-adapter-of-the-positioned-layout.md` and is queued as one row file, `queue/PLAN-V2-292.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: every claim is proved by a test that fails first; R12: no log record expected; R14 and R16 do not apply: `pm-workflow` only.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-diagram.adoc` (a section on the unit adapter, beside the layout PLAN-V2-44 documents); no new ADR unless a decision is taken; layout: workstream WS-03.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Adapt a verified unit to the neutral graph PLAN-V2-44 ships: the graph of its states as nodes and its outcome transitions as edges, so that the layout of PLAN-V2-44 can draw a plan unit or a phase sub-workflow. The adapter is a pure function of the unit and of one caller-supplied function that gives each state its `node_id`; the process tree of PLAN-V2-26 (`process-and-overview`) owns the form of the id and this plan fixes only that the id is opaque and carried through. The change-map adapter (modules as nodes, `kept`/`added`/`removed` edges) is not built here: it is the plan that computes the change map (PLAN-V2-78), which calls the same neutral graph. This plan waits on PLAN-V2-44 (the neutral graph and the layout entry point).

## Deliverables

Two deliverables, one pull request, one commit per concern, in this order. A deliverable not built is said so in the landing message.

1. **The unit adapter (tests first, R10).** From a verified `WorkflowDefinition` (the unit of the plan instance in force: the plan unit or one phase sub-workflow) the graph of its states as nodes `{id, kind, label}`, the kind taken from `StateKind` and the `node_id` given by the caller-supplied function (opaque, carried through unchanged), and its outcome transitions as edges `{from, to, kind, label}` labelled with the outcome. A state pruned from the composed unit is not in the unit and so not in the graph (`PlanInstanceComposer.java:266,430` build the unit from `pruned.states()`; `InstancePruner.java:396` `Pruned` keeps the pruned elements apart). The adapter is a pure function of the unit and the function: two calls return equal graphs. One new facade method of `WorkflowDiagramGenerator` (six public static methods at `:57,69,83,99,113,127` at `2ee7d70c`) hands the unit graph to the layout of PLAN-V2-44; the fixtures are a new fixtures class, not `DiagramFixtures.java`, so the two plans do not collide.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The guide section.** `workflow-diagram.adoc` gains a section on the unit adapter (the graph of a unit, the opaque `node_id` function, what is pruned, the one facade method); the statement that the facade has three methods is corrected if PLAN-V2-44 has not already corrected it.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:**
- Re-read first at the head of `main` (the leaf read `2ee7d70c` on 2026-12-10); drop what a merge since settled and name the commit.
- D1: a fixture unit yields one node per state with the kind of its `StateKind` and the id the supplied function gave it, and one edge per outcome transition labelled with the outcome; a state pruned from the composed unit is absent; two calls over one unit return equal graphs; the node id reaches the layout unchanged.
- D2: the guide section exists and every link resolves (R17).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-workflow -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **No change-map adapter and no `node_id` form here:** the id is whatever the caller's function returns; PLAN-V2-26 decides its shape.
- **No edit of the files PLAN-V2-44 owns beyond the one facade method and the guide section:** the layout, the text width and the form are PLAN-V2-44's.
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

The points are the findings of the re-ground of PLAN-V2-44 at `2ee7d70c` (2026-12-10, a read-only leaf); the outline re-reads each.

- OBSERVED: `PlanInstanceComposer.java:266` builds the unit from `pruned.states()` and `:430` passes `.states(pruned.states())`; `InstancePruner.java:396` `record Pruned(Map states, List pruned, ...)` keeps the pruned elements apart from the states.
- OBSERVED: `WorkflowDiagramGenerator.java:46` is the only public type of `workflow/diagram` and has six public static methods (`:57,69,83,99,113,127`); `workflow-diagram.adoc:21` still says three.
- OBSERVED: `node_id` is absent from the main trees of `pm-core`, `pm-workflow` and `pm-runtime`; `doc/plans/process-and-overview.adoc:23,39` specify it and its row (`README.adoc:78-81`) is `open`.
- OBSERVED: no layout or positioned type exists in `workflow/diagram` (the eleven files there are the generators and renderers).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/UnitLayoutGraph.java` (new, exact name at the outline) and its test under `pm-workflow/src/test/java/de/planmarshall/workflow/diagram/`.
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/WorkflowDiagramGenerator.java` (one method added), `pm-workflow/doc/developer/workflow-diagram.adoc`.

Not surface (R19): `doc/plans/README.adoc`. The files PLAN-V2-44 creates (`PositionedLayout`, `TextWidth`, the layout goldens) are read, not edited.

## Dependencies and Sequencing

- Depends on: PLAN-V2-44, PLAN-V2-83
- PLAN-V2-83 is shipped; PLAN-V2-44 (staged) ships the neutral graph, the layout and the form this plan feeds. PLAN-V2-26 (`process-and-overview`, parked) supplies the real `node_id` function and PLAN-V2-78 (`change-map`, parked) the second caller of the neutral graph.
- Overlaps with: `WorkflowDiagramGenerator.java` and `workflow-diagram.adoc` are also edited by PLAN-V2-44; this plan follows it.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-292-the-unit-adapter-of-the-positioned-layout.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
