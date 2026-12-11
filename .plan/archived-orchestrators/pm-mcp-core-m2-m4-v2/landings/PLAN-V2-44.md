# Landing Analysis: PLAN-V2-44 — lay a graph out as positioned data for the client

epic: pm-mcp-core-m2-m4-v2
workstream: WS-02
pr: #852 (merge `502e754f`, runbook lane, harness opencode, model deepseek-v4.1-flash/high)

> Analyzed 2026-12-11 on the operator's order "analyze landed first", from the inbox message
> `rb-v2-44-positioned-layout-001.md`. PR checked (`ci pr view`: merged, merge sha `502e754f4f6d…` equal).
> `landing-check` read `complete: false` (`total_tokens`, `plugin_version` unknown: the standing recurrence).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the layered layout | shipped-as-specified | `PositionedLayout` (DFS back edges, layering, integer barycentre, bound) |
| D2 text width | shipped-as-specified | `TextWidth` (Helvetica/Arial advance tables) |
| D3 the form and its writer | shipped-modified | `LayoutForm`, `DiagramFormWriter`; edges in declaration order, read as "layout order" (unrecorded in the ADR) |
| D4 determinism and the bound | shipped-as-specified | `PositionedLayoutTest` (the determinism guard cannot fail by construction) |
| D5 goldens and documentation | shipped-as-specified | seven goldens, guide, ADR workflow-diagram/013; Traceability omits `LayoutForm`, `LayoutResult`, `LayoutDirection` |

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, by reading only; the leaf disclosed one search whose output
touched `.plan/archived-orchestrators/` lines, unused). The orchestrator re-read `PositionedLayout.java:381-401`.

- **Verdict:** layer 1 minors; layer 2 minors (untested self-loop and RIGHT back edge); layer 3 one major (edge
  routing). No blocker.

### Layer 1 — Specified

Minors: the spec body still describes the unit adapter, the facade and a node-kind enum (the cut overrides them); the
condensing deleted the not-implemented sentence "a client joins it with the states of the process answer by node_id".

### Layer 2 — Implemented

Minors: no fixture has a self-loop or a RIGHT back edge (`selfLoop()` untested); Traceability incomplete; the
`PM-WATCH-DSL-37` order guard for the adapters has no home after its deletion.

### Layer 3 — Correct

- **Major (re-read):** `route` (`:381-401`) places one bend in the gap above each crossed layer and draws a straight
  segment between bends with no dummy nodes, so an edge that crosses two or more layers runs through the boxes of the
  layers it crosses, and a back edge overlaps the forward edges of its chain. The goldens pin it
  (`layout-long-edge.json`: a→e through box c; `layout-back-edge.json`: γ→β through box α). Spec-literal ("one bend per
  crossed layer"), so a design defect; the client draws lines through labels.
- Minors: the ellipsis U+2026 measured at 556/1000 em instead of 1000 (a cut label can overflow 220 px); boxes have no
  padding; a self-loop's end overlaps the outgoing edge origin; edge labels are neither measured nor placed.

### Conformance to the Project's Own Rules

Conforms on every production rule. Deviates (minor): test-only static classes without `@UtilityClass`; arbitrary
literals in three tests.

## Minors kept here (no deliverable)

Box padding, the self-loop overlap, the edge labels (the adapters place them), Traceability completeness, the
test-class style deviations, the stale spec body.

## Metrics and Anomalies

- Tokens: `unknown`. Anomalies: none beyond the standing recurrence.

## Routing and Merge Behavior

- Review: re-read 2026-12-11 by `review-gate --pr-number 852`: 0 unresolved threads, 0 body findings, `merge_allowed:
  true` — equal to the landing.
- CI/merge: merge queue; squash `502e754f`. Sonar: landing 0; not re-measured.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` #852; `landing` landings/PLAN-V2-44.md; `plan_marshall_plan_id` v2-44-positioned-layout
- [x] inbox message archived; plan archived
- [x] residue routed (Follow-Ups)

## Follow-Ups

- **Edge routing through boxes, the untested self-loop and RIGHT back edge, the ellipsis width → PLAN-CL-25**
  (`pm-mcp-core-closure`, the positioned layout's unit adapter), new deliverable 3, folded 2026-12-11 on the operator's
  order to distribute the findings. The adapter of PLAN-CL-25 also carries the declaration-order and
  start-state-first guards PM-WATCH-DSL-37 held, and the node_id join sentence (note).
- Owed outside (pm-mcp-clients): the browser half of PM-WATCH-DSL-38 checks sub-pixel overflow.
