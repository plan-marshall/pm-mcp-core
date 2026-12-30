# Landing Analysis: PLAN-SE-02 — The interpreter is separated from what pm does between two states

epic: pm-mcp-core-shared-engine
workstream: WS-02
pr: #1354 (part 1, merge commit `0bb583327`, 46 files) and #1361 (part 2, merge commit `25aecabc7`, 2026-12-30T14:29:41Z, 72 files)

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1 the engine no longer reaches back into its callers | shipped-modified | #1361; the engine names `ast`, `dsl`, `input`, `finalize`, `verify` and itself; ports `VersionComposition`, `VersionOutcome`, `VersionUnits`, `BoundUnit`, `PlanLane`; ADR workflow-engine/044. The spec asked for the imports of the lower packages to be turned as well; the cycles, which were the aim, are gone |
| 2 what happens between two states has one place | shipped-as-specified | #1354; `StatePassage.java:134` (`left`), `:156` (`entered`) |
| 3 the walk is a type of its own | shipped-as-specified | #1354; `StateWalk`, `EngineWalk.java:45`, `CallBinding`, `SlotFills`, `PlanPause`; 789, 650 and 462 lines |
| 4 the order of an advance is pinned first | shipped-as-specified | #1354; `DefaultUnitsAdvanceGoldenTest`, 18 files, unchanged from `59b3e04a9` to `25aecabc7` |

## Three-Layer Analysis

By reading, no build, no test run.

- **Dispatch:** one read-only leaf (`execution-context-level-3`) — reason: two merges and 72 files of moved types, apart from every other reading. The orchestrator re-read the points marked (r) at `25aecabc7`; `pm-workflow` is unchanged from there to `614279637`. The leaf wrote one status line to `.plan/local/plans/NO_PLAN/logs/work.log` against its instruction; it is left there.
- **Verdict:** layer 1 findings; layer 2 clean with infos; layer 3 clean.

### Layer 1 — Specified

| Finding | Claim | Verdict | Evidence |
|---------|-------|---------|----------|
| L1-1 (minor) | Imports turned with tests and public signatures unchanged | cannot hold | A moved type changes the import of every test that names it: 37 test files, import lines only. The landing says so; the operator chose the turn-around on 2026-12-29 |
| L1-2 (minor) | The list of changed public signatures is complete | refuted (r) | `WorkflowEngine.composeOperatorEvent` (`:386`) takes `CompositionEvent`, whose package changed; neither ADR 044 nor the landing names it. No reader found in `plan-marshall-mcp` or `pm-mcp-clients` |
| L1-3 (minor) | The engine may name `verify`, too | departs from the operator's option A | The landing says so under _Decisions taken without asking_; ADR 044 gives the technical reason only. No cycle comes of it, because `verify` names `ast` and itself |
| L1-4 (minor) | ADR 043: the second part turns the recorded imports around (r) | stale | ADR 043 lines 80-81; `CallBinding` and `SlotFills` still import `input`, as ADR 044 allows |

### Layer 2 — Implemented

- Each deliverable has code and a test that can fail. `EngineImportsTest` (r) catches an import, a static and a wildcard import, a qualified name in code or Javadoc, and nested packages; it misses a name broken by a comment before a dot (info).
- (r) `ast`, `dsl`, `input`, `finalize`, `sanity` and `verify` name neither `engine` nor `plan`, so no cycle runs through the engine.
- No unexplained file; no assertion changed.

### Layer 3 — Correct

- No change of behaviour found: the composition at an entry, the units taken into force, the facts of a refusal, a missing lane.
- Test gap (minor): no test asserts the violations a refused composition hands on (`CompositionResult.refusedBecause`, inferred by grep).
- `VersionOutcome` is not sealed; an implementer that answers empty twice would count as a success (info; the only one is sealed).

### Conformance to the Project's Own Rules

No deviation found by reading (`@NullMarked`, Javadoc, builders, `Optional`, no new double, no cited line of ADR 035).

## Consequence for PLAN-SE-03 (major, folded)

(r) The adapter of PLAN-SE-03 stands in `engine` and needs `dialect`. `EngineImportsTest` refuses `dialect`, and rightly as it stands: `dialect` reads `unit.VerificationContext`, and `unit` reads `engine` and `plan`. `VerificationContext` itself reads `ast`, `verify` and `pm-core` alone. **Decided (~90 %, threshold 70):** it moves to `verify`; `dialect` then reads `ast`, `dsl` and `verify` and counts as below the engine.

## Unstable test named by the landing

`BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` (`pm-core`): the fault is in the data of the test (r). Fifty generated lines of up to 120 letters can pass the 4,096 bytes of the excerpt, which then cuts the earliest line as its Javadoc says. PLAN-CL-126 of `pm-mcp-core-closure` holds it already.

## Metrics and Anomalies

- Tokens: unknown (not measured); by the operator's rule of 2026-12-21 no defect. Model claude-fable-5-2, plugin 0.1.2361.
- Executor skew 0.1.2350 against 0.1.2361: the operator answered "ignore".
- The merge queue dropped #1361 once for the unstable test above.

## Routing and Merge Behavior

- Review gate read again on 2026-12-30: 0 unresolved threads, 0 findings in bodies. Sonar: 0 open issues, 0 hotspots. The runs of `main` at `25aecabc7` are green.
- Collisions: with PLAN-SE-04, settled by the sessions; none new.

## Follow-Ups

- PLAN-SE-03, -06 and -09 are corrected at `614279637`; the move of `VerificationContext` is part of PLAN-SE-03, deliverable 4.
- PLAN-CL-121 of `pm-mcp-core-closure` and PLAN-KIT-16 of `pm-mcp-core-kit` waited for this landing; both epics are told, with the types that moved.
- L1-2, L1-4 and the test gap stay here: PLAN-SE-03 changes ADR 044 and `EngineImportsTest` and takes the two sentences along.
