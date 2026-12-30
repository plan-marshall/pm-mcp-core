# Landing Analysis: PLAN-SE-01 — The dependency and the plan dialect that reads and prints every unit

epic: pm-mcp-core-shared-engine
workstream: WS-01
pr: #1352 (merge commit `f6eb2576a`, 2026-12-30T11:28:47Z, 41 files, +4,811 / -5); plan-marshall-documentation#307 (`b2f5e2aae`, merged first)

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1 the publication of the core is written down | shipped-as-specified | documentation#307, two parts of the module structure |
| 2 the dependency and its guards | shipped-modified | `pom.xml:71,378`; `BuildGuardsIT.java:64-86` over three fixtures; `AGENTS.md` in the place of `CLAUDE.md` (said). The conformance kit is a test dependency that no test uses yet; PLAN-SE-05 is the first |
| 3 words, clauses, options | shipped-modified | 78 productions, each with its row; five without a place, asked for in cuioss/cui-workflow#73 (said). The checks of `UnitFrontmatterReader` are called and not part of the dialect (not said, F5) |
| 4 step kinds, atoms, actions | shipped-modified | for reading only, as asked. An action declares every parameter as required (not said, F1) |
| 5 every unit is read and printed the same | partial | reading: 171 units and 35 malformed ones. Printing: equal for the units of the test resources, not for every text (F2). Composed versions: one of five fixture compositions, one posture (F6) |

## Three-Layer Analysis

By reading, no build, no test run, no write.

- **Dispatch:** two read-only leaves (`execution-context-level-3`), one for the landing, one for what it changes in the staged specs — reason: 14 new classes against the parser, the printer and the core, apart from the reading of five specs. The orchestrator re-read every point marked (r) at `f6eb2576a` and `cui-workflow@280eeb8`.
- **Verdict:** layer 1 findings; layer 2 findings; layer 3 findings. Nothing in the product uses the package, so no finding reaches a user today; PLAN-SE-03, -05 and -06 inherit them.

### Layer 1 — Specified

| Finding | Claim | Verdict | Evidence (file:line) |
|---------|-------|---------|----------------------|
| F6 (major for PLAN-SE-03) (r) | "the versions `PlanInstanceComposer` composes, one for each lane and variant the tests know" | partial | `ComposedUnitsGenericRulesTest.java:44-55` composes the merged fixture alone, at `START`, where nothing is pruned by lane. `ComposedVersionsGoldenTest.java:58-71` knows five compositions and every posture. The landing names the landing and the asking variants as left out, not `template`, `per-lane` and the postures. So the outcome without a route, which the spec expected, was not seen through the core |
| F7 (minor) (r) | "`verify.outcomes` twice at `remediation-merge-conflict`": a difference between the two verifiers | refuted | The verifier of pm refuses the same unit in the same place under the same registry (`verify/golden/defaults.golden:47-48`). With the evaluation the engine's tests use (`DefaultUnitsAdvanceGoldenTest.java:402`) the outcomes are not there. The guide (`workflow-dialect.adoc`, _The Generic Rules_) and `PlanUnitVerifierTest` present it as a unit the product admits |

### Layer 2 — Implemented

Every deliverable has code and a test that can fail. The lists match their sources: 78 names, nine gap lines, 212 altered lines, the orders of `Canonical` and `Projection`. No class outside `dialect` names the core.

- **F5 (minor) (r).** `PlanUnitVerifier.verify` and `PlanUnitReader.print` do not call `UnitFrontmatterReader`, so they take a unit whose frontmatter only pm refuses (four of the malformed units, `PlanUnitReaderTest.java:63-70`, rule `plan.frontmatter`).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| F1 (r) | `dialect/PrimitiveAction.java:104` | `link submit choose [submit] (…, comment: text?)`, `verify/passing/every-construct.pmwf:51`, a unit pm admits | The core compares the optional flag of a parameter (`BindingCheck.act`), pm its name and bounds alone, and an action does not know the text. `verify.binding` refuses the unit, so it does not run | major for PLAN-SE-03 and -05 |
| F2 (r) | `dialect/PlanUnitReader.java:92`, core `UnitPrinter.tokens` | `declare wait_after=[]` | `WorkflowPrinter` writes the canonical blanks, the core keeps the distance of the text. Another text is another digest (PLAN-SE-06, deliverable 1) | major for PLAN-SE-06 |
| F4 (r) | core `Characters.hidden`; pm `UnitFrontmatterReader.java:1055-1064` | a no-break space in a description or a comment | pm reads the unit, the core refuses it; neither the guide nor cuioss/cui-workflow#73 has the case | major for PLAN-SE-06 |
| F3 (r) | `dialect/Projection.java:225` | `do setup . proceed ()` | The search for the id misses, so the empty parentheses pm refuses are read | minor |
| F8 | | `exit: job`; `predicate:in_worktree` | refused by the core and read by pm; refused by both under different rules | minor |

**Not shown by reading:** none of these inputs was run.

**The findings of the generic rules, for the plans that follow:**

- `verify.graph` at `finalize` 10:1, 11:1, 12:1 (r): an exit has the name of a state (`GraphCheck.java:106`). It refuses the unit in every lane. The units of the product name these states `finalize.handed-back` and so on (`workflow-dsl/03-reference-excerpt.adoc:288-298`), so the fixture is hit and the product, as far as its specification says, is not.
- `verify.calls` in the lane LAND (r): the rule `land-lane` binds `actions = ["retry"]` at every call, and the Q-Gate unit takes `list<enum[fix]>`, in the fixture and in the catalogue (`state-catalogue/08`, `fix` and `request_waiver`). pm does not see it, because it verifies the composed plan unit and not the composed files of the phases (`PlanInstanceComposer.java:367`, ADR workflow-plan/020).

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| R06, R08, R11, R15, AGENTS.md | conforms | guide, ADR 038 and workflow-dialect/001, tests; no new double |
| "A production without a place is reported before code is written around it" | conforms | #73 is older than the commits; the one workaround (`consult`) is named there |
| R18 | conforms | read again 2026-12-30: 0 open for the pull request |

## Minors kept here (no deliverable)

F3, F5, F7 and F8 are named in the specs that touch the place; none is chased for itself.

## Metrics and Anomalies

- Tokens: unknown, so `inbox landing-check` answers `complete: false` for `total_tokens` alone; no defect (operator, 2026-12-21).
- Models: claude-opus-5-6 and claude-fable-5-2; plugin 0.1.2361.
- `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` (`pm-core`, untouched) failed once in CI: 48 lines where 50 are expected. By reading a flaw of the test's data (r): the excerpt is bounded to 50 lines and to 4,096 bytes, and 50 generated lines of up to 120 letters, the last one longer, can pass the bytes. Told to `pm-mcp-core-closure`.

## Routing and Merge Behavior

- Review: 15 threads, 0 unresolved, read again 2026-12-30. The review gate answered `thread_concern_remains` for two threads; the operator allowed the merge on 2026-12-30, by the landing's word.
- CI/merge: the three runs of `f6eb2576a` on `main` are green.
- Sonar: 0 open.

## Reconciliation Actions

- [x] row `status` → `shipped`, `pr` 1352, `landing`, `plan_marshall_plan_id` stamped
- [x] PLAN-SE-03, -05, -06, -07 and -08 corrected at `f6eb2576a`, verdicts written
- [x] `epic.md`, resume anchor, `queue-view.md`; the pair archived

## Follow-Ups

- F1, F2, F4, F6 and the two verifier findings are folded into PLAN-SE-03, -05 and -06, each where its surface is. A plan of its own before them is a question to the operator (epic, _Open Defects_).
- The order lists of `Canonical`, `Projection` and `WorkflowPrinter` become one definition: PLAN-SE-06, deliverable 1.
- What cuioss/cui-workflow#73 frees turns tests of this plan red: epic, _Open Defects_.
