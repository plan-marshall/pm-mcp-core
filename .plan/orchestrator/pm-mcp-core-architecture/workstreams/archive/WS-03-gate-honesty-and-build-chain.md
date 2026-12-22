# WS-03: Gate honesty and build chain

epic: pm-mcp-core-architecture

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-03-gate-honesty-and-build-chain.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream owns the honesty of a build gate end to end: the gate coverage facts and the baseline verdict engine, the adaptive timeout fed from finished runs, the examined population and the side state, the build-neutral freshness derivation, the failure evidence, the changed lines without coverage, and the baseline separation with the `CHANGE_LEDGER_ROW` settlement step that stamps the ledger. It closes when a gate is marked `fresh` only on facts the server derived (a module-scoped run never satisfies a whole-tree gate, a base-only red is `baseline_red` for the same `worktree_sha` only) and the timeout baselines are learned from real runs.

## Scope

- In scope: `pm-core` package `core.build` (the gate facts, the verdict engine, the freshness rule, the coverage line records, the artifact pattern table), `core.store` (the failure envelope, the evidence directory, the build-only members of the ledger record), and `pm-runtime` package `runtime.job` (the timing step, the `CHANGE_LEDGER_ROW` step); the specifications `job-runtime/03-parsers-and-gates.adoc` and `phase-workflows/03-q-gate-and-execute.adoc`, the `job-record` and `change-ledger-record` schemas, the watch items of `job-runtime.adoc` and the guides `core-build.adoc`, `core-store.adoc`, `runtime-job.adoc`.
- Out of scope: the architecture graph and the build map (WS-01, WS-02); routing of a plan-caused red to remediation, the CI-wait record and the metrics row step (closure epic: PLAN-CL-18, -19, -26, -41); the git status, merge-base, ignored-listing and tree-listing operations and the `ci.checks` operation (providers epic: PLAN-PV-01, PLAN-PV-04); the registration of the settlement steps and port implementations (the assembly).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-AR-04-gate-coverage-facts | staged | `GateFacts`, the test-scope divergence with `skipped_tests` and the pure baseline verdict engine |
| PLAN-AR-05-adaptive-timeout | staged | The feed rules, residue classification, the `TIMING_OBSERVATION` step and the seeded CI-wait budget |
| PLAN-AR-09-build-parsers-freshness-evidence-uncovered | staged | The build-neutral freshness derivation, the failure envelope with the `build` gathering and `uncovered_changes` |
| PLAN-AR-10-gate-population-and-side-state | staged | The examined population check and the side state with the artifact pattern table |
| PLAN-AR-11-baseline-separation | staged | Build-only ledger members, the proof sources, the `baseline_red` row and the `CHANGE_LEDGER_ROW` step |

## Sequencing and Surface Notes

- The `core.build` chain is serial, never parallel: PLAN-AR-04 first (it defines `GateFacts`, the fingerprint and the `ParsedBuild` skipped-test extension), then PLAN-AR-10 (population and side state, extends `ParsedBuild` with the module list), then PLAN-AR-09 (freshness, evidence, `uncovered_changes`, adds a member to `GateFacts` and to the closed `gate_facts` schema block), then PLAN-AR-11 (builds on all three). All four edit `core.build`, `core-build.adoc` and `build-parsers-and-gate-honesty.adoc`; the later plan merges the base first.
- Register edges (applied in the plans' `Depends on` bullets, grilling 2026-12-11): PLAN-AR-09 follows PLAN-AR-04 (the fingerprint and `GateFacts`) and PLAN-AR-10 (the chain order); PLAN-AR-11 follows PLAN-AR-09 (the `FreshnessGate` it extends and the derivations its step calls). PLAN-AR-09 follows PLAN-AR-02 (WS-02) for the build map; PLAN-AR-10 takes its footprint-to-module mapping as an input value, so its edge to PLAN-AR-02 is dropped (grilling pass 6, 2026-12-11).
- PLAN-AR-05 is independent of the `core.build` chain in code (it touches `pm-runtime` `runtime.job`); it registers a settlement step through the replacement map like PLAN-AR-11 and PLAN-CL-26, so their code stays file-disjoint. It shares `runtime-job.adoc`, the `runtime-job` ADR directory and the package documents with PLAN-AR-11, and PLAN-AR-11 depends on it, so PLAN-AR-11 closes the package (grilling 2026-12-11). Its seeded CI-wait function has its consumer in the closure epic (PLAN-CL-18).
- Shared surface: `GateFacts.java` and `job-record.schema.json` are touched by PLAN-AR-04 (writes all eight members), PLAN-AR-09 (adds `uncovered_changes`) and read by PLAN-AR-10 and PLAN-AR-11; `ChangeLedgerRecord.java` and `change-ledger-record.schema.json` are PLAN-AR-11's alone.
- Package close: the package `build-parsers-and-gate-honesty` is shared by five plans of this workstream and PLAN-CL-26; PLAN-AR-11 is the named closer (grilling 2026-12-11) and removes its index row and deletes the package file; if PLAN-CL-26 has not landed at its finalize, PLAN-AR-11 rewrites the remaining tasks to the truth and PLAN-CL-26 closes it.
- Operator questions: the CI contract's implementation of the primary base proof (providers epic, PLAN-PV-04). Settled: the residue threshold is a pinned constant (2026-12-10); the build-only ledger members are refused on other kinds (grilling 2026-12-11).
