# Landing Analysis: PLAN-CL-49 — The change map

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1197 (merged by the merge queue as f730282ae, 2026-12-23)

> Landing record for PLAN-CL-49, a `land-spec` run (sender `rb-cl-49-change-map`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1197 is merged at `f730282ae`; review gate `all_handled`, no open thread. `total_tokens` unknown (not a defect). Gate builds, Sonar and failing runs are as the run states them, not re-read.
- Nothing in this repository calls the map; its adapters and triggers are registered in `owed-outside.adoc`. No running behaviour is affected.

## Deliverable Fidelity vs Spec

The run claims 4 of 4.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 two trees and the crawl | **partial** | built and tested; M1, M5, M6 |
| D2 delta, reach, third party | **partial** | M2, M3 |
| D3 rendering, hard to undo | met | golden file; fixture records only |
| D4 result and documents | **partial** | the members follow the specification, which lacks three (M4); the triggers are met by form |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `f730282ae`; the orchestrator re-read the lines behind all six majors.
- **Verdict:** 0 blockers, 6 majors. Each lets the map say something false once it is wired; M3 and M4 let it say "nothing changed".
- **M1 (layer 3):** the note that a descriptor is no module counts as a failed descriptor when its directory holds another module (`ModuleCrawl.java:347-362`, note from `ModuleDiscovery.java:389`). A Maven directory with an unlisted `package.json` makes every map partial.
- **M2 (layer 3):** modules are matched by id, and the id of two modules with one name follows the path order (`ModuleDiscovery.assignIds`). A new `a/core` beside `b/core` shows `b/core` as added.
- **M3 (layer 1):** the baseline is the worktree's, which `accept_kind` changes in the plan's own commit (`ChangeMap.Input`, Phase Workflows 09 `:35`). An accepted new library is not in the map.
- **M4 (layer 1):** the result has no member for an added or removed library, nor for `edges_partial` (`ChangeMap.asFacts`, Phase Workflows 05 item 7).
- **M5 (layer 3):** the base lists regular files only, the head walk also reads submodules and symbolic links (`WorktreeGitRead.RevisionTree`). Not shown by a run: no adapter exists.
- **M6 (layers 1 and 3):** the edge port names npm and pyproject only; documentation and marketplace cross references are neither fed nor marked partial (`ModuleEdgeSource`).

## Minors kept here (no deliverable)

- A module directory that cannot be read shows its module as removed (not shown by reading).
- A corrected decision with the outcome `replanned` keeps the old choice as standing.
- A tracked name with a backslash makes the base unreadable.
- `isReadByNoGate` cannot fail. Two garbled sentences: `core-discovery.adoc:434`, ADR `core-discovery/012:31`.
- The scratch tree and the lists are unbounded; a case-insensitive disk may merge two files.
- Ties of the hard-to-undo list sort by the text of the URI.

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1, M2, M5, M6: **PLAN-CL-50 deliverable 4**; M3, M4, the unread logs and the empty section: **deliverable 5** (now 5). PLAN-CL-50's stale references are corrected in its spec.
