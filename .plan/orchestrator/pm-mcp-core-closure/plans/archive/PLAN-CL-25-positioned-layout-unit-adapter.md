# PLAN-CL-25: The positioned layout of a unit, its adapter

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: none

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-25-positioned-layout-unit-adapter.md` and is queued as one row file, `queue/PLAN-CL-25.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R06, R07, R08, R10, R11, R15, R18, R19, R20. (R10: every claim is proved by a test that fails first; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-diagram.adoc`; ADR directory `pm-workflow/doc/adr/workflow-diagram/`; layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Give the positioned layout of PLAN-V2-44 its adapter for a verified unit. The layout algorithm, the positioned-graph types and the facade of the diagram package are PLAN-V2-44's work, landed in #852 (`502e754f`); re-read them at the head of `main`. This plan builds on them. It turns the states and transitions of a verified unit into the layout's input graph, with a node identity the caller supplies as an opaque function, so that a node of the layout is the node of the process tree the operator sees. It also fixes the layout's edge routing so that no routed segment crosses a node box, and covers the layout paths #852 left untested (deliverable 3, the landing carry of PLAN-V2-44). Nothing is rendered here and no `.pmwf` text is read: the route that serves the layout, the web renderer and the model-facing text are the assembly's and the clients'.

## Provenance

- PLAN-V2-292 D1 (the unit adapter): deliverable 1. The change-map adapter the old plan hinted at is PLAN-CL-49 and not built here.
- PLAN-V2-292 D2 (the guide): deliverable 2.

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The unit adapter (tests first, R10).** `UnitLayoutGraph` builds, from a verified `WorkflowDefinition` (and, optionally, the instance's pruned state set), the input graph of the layout: one node per state with the identity a caller-supplied function `node_id` gives it and a kind from `StateKind`, one edge per transition from `StateTransitions` with its outcome label. The adapter carries the edge-label text on the edge; the client places it (Operator decision (2026-12-11, grilling G8)): neither the adapter nor the layout computes a label position. Pruned states are absent, not hidden. The adapter is pure: equal inputs yield equal graphs, in the same order, and it reads no file, clock or store. One new method of `WorkflowDiagramGenerator` names it as its facade entry, beside the six it has, and returns the layout of the unit as JSON text through `DiagramFormWriter.write` (`DiagramFormWriter.java:73`, which has no production caller at `5e1cef34`, only `PositionedLayoutTest` and `LayoutFixtures`; this entry is its first production caller); no layout type (`LayoutGraph`, `LayoutResult`, `PositionedLayout`, `DiagramFormWriter`) changes its visibility. Fixtures for the tests are a class of their own, not `DiagramFixtures`. Done when: a fixture unit yields a graph with exactly its states and transitions; a unit with a sub-workflow call yields the call node with its kind; a pruned state is not in the graph; two builds are equal; the function the caller supplies is the only source of an identity; every edge carries its label text and no label position; the facade entry returns the JSON text `DiagramFormWriter.write` gives for the same graph; no layout type is more visible than at the head (a reflection test or the review compares the modifiers); each fails at the head of `main` before this plan, where the package holds no unit adapter.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The guide (documentation task).** `workflow-diagram.adoc` gains the section of the layout adapter: what the caller supplies, what is absent and why, the one facade entry and the JSON text it returns. The `WorkflowDiagramGenerator` entry of the guide (`workflow-diagram.adoc:21`, "six static methods, three rendering a unit and three rendering a plan instance version") becomes seven methods, adding the unit-layout entry this plan builds, because the line is false once deliverable 1 lands. The carry note's `node_id` join sentence is restated in `doc/specification/workflow-dsl/07-loop-back-diagrams-verification.adoc`. Done when: the section is present and names each public member of the adapter and the facade entry; `workflow-diagram.adoc:21` names seven methods with the unit-layout entry; the join sentence is back in `workflow-dsl/07`; `ref-asciidoc` validation passes.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation, pm-dev-java:javadoc
   - Persona: documenter
3. Edge routing that crosses no box, and the untested layout paths (landing carry of PLAN-V2-44, #852): PositionedLayout routes an edge that crosses two or more layers through a dummy position per crossed layer placed in that layer's order (or an equivalent obstacle-aware rule), so no segment crosses a node box and a back edge is told apart from its chain's forward edges; the goldens layout-long-edge.json and layout-back-edge.json are re-pinned to the new routes; fixtures with a self-loop and a RIGHT-direction back edge are added; TextWidth measures the ellipsis U+2026 at its real advance; ADR workflow-diagram/013 records the routing rule.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit). PLAN-V2-44 landed in #852; the first read is its layout types and facade at the head.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `test -pl pm-workflow -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; D3: a test asserts that no routed segment intersects a node box over every golden (it fails on the routes pinned at 502e754f); the self-loop and RIGHT back-edge fixtures are pinned; a label cut with an ellipsis measures within the 220 px maximum with the ellipsis at its real advance.

## Standing Constraints

- **Out of scope:** the layout algorithm and its types (PLAN-V2-44, landed #852), except the routing fix of deliverable 3; the placement of edge labels (the client's, G8); the change-map adapter (PLAN-CL-49); the process tree and its `node_id` form (PLAN-CL-23); any rendering.
- **Owed outside:** the route that serves a layout, the renderer, and the `pm-api` positioned-graph types (`pm-mcp-server` of `plan-marshall/plan-marshall-mcp`; `pm-api` and the web client of `plan-marshall/pm-mcp-clients`).
- **Operator decisions still owed (R07):** none.
- Orchestrator (2026-12-11, grilling pass 3, D-13, ~70 %): deliverable 1's facade entry returns the JSON text through `DiagramFormWriter.write`, and no layout type changes visibility; deliverable 2 drops the count correction, already done at `origin/main` (`workflow-diagram.adoc:21` says six), and keeps the adapter's section (pass 5, D-2: deliverable 2 updates `:21` to seven methods, because this plan's entry makes "six" false). The plan keeps three deliverables.
- Orchestrator (2026-12-11, grilling pass 4, D-11, ~90 %): wording facts corrected at `5e1cef34`: the diagram package holds 18 files with the layout types, `DiagramFormWriter.write` has no production caller (deliverable 1's facade entry is its first), and the Objective names deliverable 3.
- **ADR rule (R11):** at most one ADR in `pm-workflow/doc/adr/workflow-diagram/` at the next free number at outline time, renumbered against `origin/main` before finalize.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

- Carry note (2026-12-11): the deleted watch PM-WATCH-DSL-37 held the adapter's order guards (the declaration order of a unit's states, the start state first); the adapter of this plan tests them. The sentence "a client joins it with the states of the process answer by node_id" was dropped from `workflow-dsl/07` by #852 though not implemented; restate it with the adapter. Edge labels are not placed by the layout: the adapter carries the label text and the client places it (Operator decision (2026-12-11, grilling G8)). (predecessor landing analysis, 2026-12-11, `.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/landings/PLAN-V2-44.md`).

## Claim Labels

- OBSERVED: `WorkflowDiagramGenerator.java` has six public static methods (`:57,69,83,99,113,127`); `workflow-diagram.adoc:21` says "six" at `origin/main` (the count correction is done; re-read 2026-12-11, grilling pass 3).
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: six public static methods at :57,69,83,99,113,127
- OBSERVED: `DiagramFormWriter` is package-private with `static String write(LayoutResult)` (`DiagramFormWriter.java:39,73`).
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: DiagramFormWriter package-private, write at :73
- OBSERVED (re-read at `5e1cef34`, grilling pass 4, D-11): the `workflow/diagram` main package holds 18 files, the layout types of #852 among them (`LayoutGraph`, `LayoutResult`, `LayoutForm`, `LayoutDirection`, `PositionedLayout`, `TextWidth`, `DiagramFormWriter`) beside the generators, renderers, `StateKind`, `StateTransitions` and `InstanceAnnotations`, and no unit adapter; `DiagramFormWriter` has no production caller (its callers are `PositionedLayoutTest` and `LayoutFixtures`); `PlanInstanceComposer.java` reads `pruned.states()` at `:237,244,266,430` and `InstancePruner.java:436` declares `record Pruned`.
  - verdict: contradicted | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: no | evidence: InstancePruner.Pruned record at :436 not :396; the rest holds (18 files, no unit adapter); corrected in place
- OBSERVED: PLAN-V2-44 landed in #852 (merge `502e754f`, landing record `.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/landings/PLAN-V2-44.md`); its layout types (`PositionedLayout`, `TextWidth` and the positioned-graph types) are in `main` after `820d9a5c`.
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: 502e754f4 is an ancestor of 9b78d1727; layout files exist
- HYPOTHESIS: the layout's input graph type, its node and edge constructors and the facade's name are the ones #852 landed — verify-first: read them at the head of `main`.
  - verdict: corroborated | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: LayoutGraph :49, Node :77, Edge :96, facade WorkflowDiagramGenerator
- Verify-first clause: the outline reads the landed layout types before it scopes; a refutation loops back to re-scope.
  - verdict: unverifiable | checked_at: 9b78d1727 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: a procedural instruction, its premise holds: no diagram change since 502e754f

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/UnitLayoutGraph.java` (new)
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/WorkflowDiagramGenerator.java`
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/diagram/UnitLayoutGraphTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/diagram/UnitLayoutFixtures.java` (new)
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/WorkflowGenerators.java` [append]
- OBSERVED: `pm-workflow/doc/developer/workflow-diagram.adoc`
- OBSERVED: `doc/specification/workflow-dsl/07-loop-back-diagrams-verification.adoc` (the restated `node_id` join sentence, carry note)
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `StateKind.java`, `StateTransitions.java`, `InstanceAnnotations.java`, `InstancePruner.java`, `PlanInstanceComposer.java`, `DiagramFormWriter.java`, `LayoutGraph.java`, `LayoutResult.java` (read only; no visibility change), `DiagramFixtures.java`.

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/PositionedLayout.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/TextWidth.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/diagram/LayoutFixtures.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/diagram/PositionedLayoutTest.java`
- OBSERVED: `pm-workflow/src/test/resources/diagram/layout-long-edge.json`
- OBSERVED: `pm-workflow/src/test/resources/diagram/layout-back-edge.json`
- OBSERVED: `pm-workflow/doc/adr/workflow-diagram/013-positioned-layout.adoc`

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. PLAN-V2-44 (the positioned layout) landed (#852); re-read it at the head of `main`.
- PLAN-CL-23's `node_id` function is the intended caller; the adapter takes it as a parameter, so neither plan waits for the other.
- PLAN-CL-49 builds the change-map adapter beside this one.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-25-positioned-layout-unit-adapter.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
