# WS-02: Build map and domain verbs

epic: pm-mcp-core-architecture

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-02-build-map-and-domain-verbs.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream owns what the engine derives from the project's own configuration and documents without running a build: the build map and its route precedence, the `derive-verification` set, the resolver enablement, the verbs of the documentation domain, and the domain detector with its match provenance and widen-only union. It closes when a build map is read fail-closed and drives the verification derivation, the three documentation verbs answer their fixtures, and `domain-detect` never reads a zero-match floor result as a confident single-domain answer.

## Scope

- In scope: `pm-core` packages `core.discovery` (the build map reader, the route precedence, `derive-verification`), `core.architecture` (the resolver enablement binding) and `core.domain` (the documentation domain verbs and the domain detector with the `domains.json` overrides); the specifications `domain-extensions/01..03`, `phase-workflows/01` § Widen-Only Domain Re-Merge; the watch items PM-WATCH-PHASE-67 and the build-map items; the guides `core-discovery.adoc` and `core-domain.adoc`.
- Out of scope: the contracts and merges, the resolvers and the queries (WS-01); the gate honesty chain (WS-03); the callers of the detector in the planning phases and the lane router (closure epic, PLAN-CL-42 and PLAN-CL-57); the registration of the verbs, jobs and the documentation review role (the assembly); module discovery itself (PLAN-V2-14, landed #849).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-AR-02-build-map-and-derive-verification | staged | Resolver enablement, the fail-closed build map reader, route precedence and `derive-verification` |
| PLAN-AR-03-documentation-domain-verbs | staged | The documentation domain verbs `verify-links`, `format` and the `validate` parts |
| PLAN-AR-07-domain-detect | staged | `domain-detect` with `domains.json` overrides, match provenance, the tie rule and the widen-only union |
| PLAN-AR-12-module-discovery-hardening-and-fact | staged | Confined reads, the module-set rule, the snapshot written as the `module_discovery` fact |

## Sequencing and Surface Notes

- PLAN-AR-03 depends on nothing and can start at once. PLAN-AR-02 depends on PLAN-AR-01 (WS-01) for its last deliverable only (`derive-verification` reads the merged graph). PLAN-AR-07 depends on nothing since the grilling pass 6, 2026-12-11 (its code is file-disjoint from PLAN-AR-01). PLAN-AR-12 (the hardening of the landed module discovery, staged 2026-12-11) depends on nothing; PLAN-AR-06 and PLAN-AR-08 (WS-01) depend on it.
- PLAN-AR-03 and PLAN-AR-07 share `core-domain.adoc` and the `core.domain` package (new sub-package for the documentation verbs, new detector classes: file-disjoint; the guide sections differ), and PLAN-AR-01 (WS-01) edits `core.domain` as well. The later-merging plan merges the base first.
- Surface overlap with WS-01: PLAN-AR-02 and PLAN-AR-08 both add classes to `core.discovery` and append to `core-discovery.adoc`.
- Settled: the documentation verbs in `core.domain.documentation` with `DocumentFinding` and `DocumentVerbOutcome` (PLAN-AR-03); the Failsafe routing through the route's own `build_class` (PLAN-AR-02); the `narrative` leg as the caller's input (PLAN-AR-07, grilling pass 6, 2026-12-11); the owning-module lookup as `OwningModule` of PLAN-AR-02, reused by PLAN-AR-08 and the caller of PLAN-AR-10 (grilling pass 6, 2026-12-11).
- Owed outside: the assembly registers the three documentation verbs and starts their jobs; the call of the module discovery and its fact write from `setup.discover-modules` (PLAN-AR-12's owed-outside).
