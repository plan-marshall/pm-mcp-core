# Landing Analysis: PLAN-CL-50 — Own calls and the change map are read and judged

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1213 (merged by the merge queue as 94702df8a, 2026-12-24)

> Landing record for PLAN-CL-50, a `land-spec` run (sender `rb-cl-50-own-calls-and-change-map-read-and-judged`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1213 is merged at `94702df8a`; review gate `all_handled`, no open thread. `total_tokens` unknown (not a defect). Gate builds, Sonar and failing runs are as the run states them, not re-read.

## Deliverable Fidelity vs Spec

The run claims 4 of 5 and names D1 as not fully met.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the three sections in the three texts | **partial** | the renderers are there and the body's composer is the assembly's; the completion report and the landing record carry nothing (M2). (d) is done in Store Schemas 04 |
| D2 the shortcuts as facts of `simplify` | met | a proposal over a standing shortcut's file is refused with the shortcut named; no caller here |
| D3 the self-review's facts | met | intent record, own calls and map; the own-call ids reach the check |
| D4 no false difference in the map | **partial** | matched by path, submodules and links not compared; a linked directory still differs (M1) |
| D5 the libraries against the baseline at `base_ref` | met | new facts, a reason for each part not computed |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`); the orchestrator re-read the lines behind both majors, the specification and the requirement of the completion report. None is reproduced by a run.
- **Verdict:** 0 blockers, 2 majors.
- **M1 (layers 1 and 3):** Phase Workflows 05 (`:322`) says neither crawl follows a symbolic link to a directory. `DocumentationScan` (`:141-166`) resolves `doc` and `docs` to their target and names the module by it, and the bundle scan does the same. Where `docs` is a link, the base side has no such module, so every plan's map shows an added documentation module. The Javadoc and ADR `workflow-finalize/026` state the limit, against the specification.
- **M2 (layer 2):** Runtime Model § Completion Report names the own calls and the change map, and Phase Workflows 05 § Landing Envelope names the unplanned changes under _Waivers & Gaps_, whose member is an open object. `PlanCompletionReport` and the envelope carry none of it. The row in `owed-outside.adoc` asks the operator for a specification change that two of the three do not need. Only the own calls and the change map in the landing record are in no specification.

## Minors kept here (no deliverable)

- ADR `core-store/145` (`:58-61`) and `doc/Traceability.adoc` (`:7218`) still measure a change set from the predecessor's end. Taken into PLAN-CL-106 D5.
- `OwnCalls.read` checks no hidden character, so a call that holds one is stored and its section can never be rendered. Taken into PLAN-CL-106 D5.
- `UnplannedChangesSection` and `OwnCallsSection` print paths outside code spans, so `__init__` reads as bold; the first is omitted even where the footprint is unmeasured. Taken into PLAN-CL-106 D5.
- `ChangeMap.asFacts` gives empty lists beside a `state` that says the trees were unreadable.
- A linked descriptor hides every new module at or below its directory; a linked root `pom.xml` hides all added ones in a `complete` map.
- One partial module suppresses the dependents of the whole reach.
- No store records an ended shortcut, so its file stays closed to proposals for the whole plan (registered as owed).

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311. One runner timeout, passed on the rerun.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1: **PLAN-CL-106 deliverable 4**. M2: **PLAN-CL-106 deliverable 5**.
- The change map may be wired in plan-marshall-mcp; until PLAN-CL-106 a repository with a linked `docs` shows one false module.
