# WS-07: Hardening of the shipped kit plans

epic: pm-mcp-core-kit

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-07-kit-hardening.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

The open defects and watches of PLAN-KIT-01 to KIT-05 that are this repository's: the three layer-3 majors of the upstream
pool (owner-end hooks, confinement, proxy), its lifecycle minors, the data layer's leftovers (the catalogue verdict, the
`ecosystems` codec, `ProjectKit` and the schema parity), and the two gate rewrites the lanes dropped. Nothing here adds a
feature. The workstream is done when every item of the landing records' minors is either fixed, pinned by a test, recorded
as chosen, or owed outside with its call site named.

## Scope

- In scope: `pm-runtime` `runtime.upstream`, `runtime.worker`, `runtime.workspace`, `runtime.job`; `pm-core` `core.catalogue`
  and `core.config`; `pm-runtime` `runtime.config`; the gate rewrite of the three test trees.
- Out of scope: the registration of the owner-end listeners and the drain participant (`plan-marshall-mcp`); real egress and
  confinement enforcement (`pm-exec`, `pm-mcp-clients`); the five `landing incomplete` defects (a runbook-lane collector
  gap, not this repository).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-KIT-10-kit-data-layer-leftovers | staged | KIT-01 and KIT-05 minors; KIT-12 depends on it (`ProjectKit`) |
| PLAN-KIT-14-upstream-ownership-and-confinement | staged | KIT-02 majors M-A, M-B, M-C |
| PLAN-KIT-15-upstream-lifecycle-hardening | staged | KIT-02 minors |
| PLAN-KIT-18-kit-gate-rewrite-cleanup | staged | the dropped 288- and 291-file rewrites in their own commit; run alone; the closure rewrite landed as #1144, so it starts with the gate run and closes without a commit if nothing is left (decided 2026-12-21); admitted only when the live closure branches CL-38, CL-41, CL-87 and CL-99 (49 shared test files) have landed |
