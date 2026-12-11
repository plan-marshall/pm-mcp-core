# pm-mcp-core architecture, domains and build chain

epic: pm-mcp-core-architecture

> Hand-written narrative only. START HERE and the Ordered Queue are generated into `queue-view.md`; nothing generated is pasted here. The ledger files are the machine authority.

## Vision

This epic closes two packages: `domain-extensions-and-architecture` and `build-parsers-and-gate-honesty`. That covers:
- The axis contracts and merges, the resolvers and the architecture queries.
- The build map and derive-verification.
- The documentation-domain verbs and domain-detect.
- The pure gate facts, the adaptive timeout, freshness, failure evidence and uncovered changes, the examined population with the untracked side state, and the baseline separation.

Its code lives in `core.architecture`, `core.discovery`, `core.domain` and `core.build` of pm-core, and in the settlement steps of `runtime.job`. It runs in parallel with the closure epic `pm-mcp-core-closure` and the providers epic `pm-mcp-core-providers`. The analysis and the old → new register are in `../pm-mcp-core-closure/restructure/`. The epic is done when both packages are `done`, or `blocked` on a named outside dependency.

## Queue annotations

- **Lane and land:** every emit uses the runbook lane (`/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-NN-<slug>.md`). The ledger is landed before an emit. `parallelization_scope` is 2.
- **Waits outside (R23):**
  - The predecessor's running PLAN-V2-14 (module discovery) has to land before AR-06, and before the documentation half of AR-02.
  - PV-01 (git status, merge-base and tree listing) has to land before AR-05's ignored-file count, AR-10 and AR-11.
  - PV-04 (`ci.checks`) has to land before AR-11.
- **Startable at once:** AR-01, AR-03 and AR-04.
- **Gates the closure epic's planning and finalize plans:** AR-02, AR-07 and AR-11 (CL-44, CL-56, CL-57).

## Decisions

- 2026-12-10 — **Epic created** as the architecture part of the split of `pm-mcp-core-m2-m4-v2` (operator: "Main + providers + architecture"; scope 2, profile `default`).
  - It carries PLAN-V2-30, 35, 61, 79, 80, 37, 51, 55 and 290: 39 old deliverables, with 290's two minors folded into the baseline plan.
  - It adds new work: domain-detect (domain-extensions-and-architecture T7) and build-parsers T2, T4 and T5.
  - The standing rules are s1.

## Open Defects

- None.

## Watches

- **The Maven/Gradle discovery job's output** (`dependency:tree`) has no producer in this repository. AR-06 builds the resolvers as pure functions over that output, and running the job is owed to the runtime or the assembly (R24).
