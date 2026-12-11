# WS-01: Architecture graph and queries

epic: pm-mcp-core-architecture

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-01-architecture-graph-and-queries.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream owns the module dependency graph of the domain-extension architecture: the contracts of the two remaining axes and the merge algorithms (Axis C edge derivation, Axis D path attribution), the eight Axis C edge resolvers as pure functions over discovery output, and the read-only queries behind the `pm://architecture/*` resources. It closes when every `pm://architecture/*` computation answers a fixture project with its facts' provenance, and an empty graph over two or more modules is `indeterminate`, never an empty edge set.

## Scope

- In scope: `pm-core` packages `core.domain` (the axis contracts, the Axis D adapter), `core.architecture` (the merges) and `core.discovery` (the queries, as the consumer of the build map); the specifications `domain-extensions/01..03`, the watch items PM-WATCH-EXT-3, -4, -5, -8, -10, -25, -42 (script half) and the developer guides `core-architecture.adoc`, `core-domain.adoc` and `core-discovery.adoc`.
- Out of scope: the build map, `derive-verification` and the resolver enablement (WS-02, PLAN-AR-02); the documentation domain verbs and domain detection (WS-02); the gate honesty chain (WS-03); module discovery (PLAN-V2-14, landed #849; its hardening PLAN-AR-12, WS-02); the `pm://architecture/*` resource routing and the discovery jobs (the assembly); import scanning (dropped by the operator).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-AR-01-axis-contracts-and-merges | staged | The Axis C and D contracts, result types, the Axis D adapter and the two merge algorithms |
| PLAN-AR-06-architecture-resolvers | staged | The eight Axis C resolvers as pure functions over recorded discovery output |
| PLAN-AR-08-architecture-queries | staged | The `ArchitectureQueries` service behind `pm://architecture/*`, with provenance and zero-result semantics |

## Sequencing and Surface Notes

- Chain: PLAN-AR-01 first; PLAN-AR-06 after it; PLAN-AR-08 last, after PLAN-AR-01, PLAN-AR-02 (WS-02) and PLAN-AR-06. The three are not parallel with each other.
- PLAN-AR-01 and PLAN-AR-06 both edit `EdgeDerivationAxis.java`, `core-architecture.adoc` and `domain-extensions/02-merge-algorithms.adoc`; the later plan merges the base first. PLAN-AR-01 decides how the sealed `permits` clause compiles while no resolver exists (verify first, recommended: unsealed until PLAN-AR-06 seals it).
- PLAN-AR-08 extends `core-discovery.adoc` and the `core.discovery` package that PLAN-V2-14 created (#849). PLAN-AR-06 and PLAN-AR-08 depend on PLAN-AR-12 (WS-02): the widened `DiscoveredModuleFacts`, the `module_discovery` fact and its per-module descriptor hash (grilling 2026-12-11). It shares `core.discovery` and the guide with PLAN-AR-02 (WS-02), file-disjoint classes, a later-merging plan merges the base.
- Surface overlap with WS-02: PLAN-AR-07 (domain-detect) and PLAN-AR-03 append to `core-domain.adoc` and PLAN-AR-01 edits `core.domain`; sections differ, but the same files are touched, so the disjointness check treats them as overlapping.
- Operator or specification questions that touch this workstream: the sealed-permits reading (PLAN-AR-01), the maven/gradle discovery-job output that no plan owns (PLAN-AR-06, stop and report if no input exists) and the owner of `derived-facts.json` (PLAN-AR-08).
