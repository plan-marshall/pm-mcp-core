# Landing Analysis: PLAN-CL-103 — The knowledge search

epic: pm-mcp-core-closure
workstream: WS-10
pr: #1220 (merged by the merge queue as 13eaeb58f, 2026-12-24)

> Landing record for PLAN-CL-103, a `land-spec` run (sender `rb-cl-103-knowledge-search`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1220 is merged at `13eaeb58f`, 13 checks green, none failing; review gate `all_handled`, no open thread. `total_tokens` unknown (not a defect). Builds, Sonar and failing runs are as the run states them, not re-read.

## Deliverable Fidelity vs Spec

The run claims 5 of 5.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 ADRs read into records | met | `AdrFiles`, `AdrRecord`; the file-name pattern shared with `AdrLandingNumbers` |
| D2 sources and index | **partial** | a stray directory ends every search (M3); a lesson whose file is gone is not named |
| D3 query, bounds, ranking | met | order and bounds as specified; the excerpt of a pulled-in successor is M2 |
| D4 the record in force first | **partial** | a chain that leaves the project names a replaced record (M1) |
| D5 redaction, mark, documents | met | redaction before the index and before the cut; register row, watch item `PM-WATCH-STORE-69` |

## Three-Layer Analysis

- **Dispatch:** one read-only sub-agent; the orchestrator re-read the lines behind every major. None is reproduced by a run.
- **Verdict:** 0 blockers, 3 majors.
- **M1 (layer 3):** `AdrFiles.supersededBy` answers "no successor" also for a "Superseded by" that names no ADR of the project, and `KnowledgeSearch.inForce` takes such a record as the end of the chain. In this repository a hit on `doc/adr/006` names `036` as the ruling in force, although `036` was replaced in `pm-mcp-verification`.
- **M2 (layer 3):** `KnowledgeSearch.list` gives a pulled-in successor an empty set of query words. Where the successor matches the query and only ranks lower, its excerpt is the head of the file and not the match, and it is not listed again.
- **M3 (layer 3):** `ProjectDecisionLogs.revision` and `readChild` build a scope from every directory name, and `LockKey.scopeIdentifier` throws for one outside the grammar. One directory such as `plans/plan-x.bak` ends every search, also one for lessons only.

## Minors kept here (no deliverable)

- A lesson the sidecar records and whose file is gone is left out without a word. Taken into PLAN-CL-106 D6, because the specification forbids it.
- One changed log, lesson or ADR makes all of its kind be read again; the answer stays right. Accepted for the decision logs (ADR `workflow-knowledge/003`); the permanent case, a torn line, is in PLAN-CL-106 D6.
- The link of a lesson and of an archived log is relative to the machine's store and nothing says so. Taken into PLAN-CL-106 D6.
- `= 2-phase commit` as a title loses its beginning; only an ADR without a number of its own is affected.
- Every word of a query must occur in a record, so a query in whole sentences often finds nothing. The specification leaves the rule open.

## Claims of the message found wrong

- That a lesson with a missing file needs a new listing in `pm-core`: `LessonStore.list()` names it.

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311. No `Co-Authored-By` trailer: the session's instruction was against it.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1 to M3: **PLAN-CL-106 deliverable 6**.
- The resource `pm://project/knowledge` may be wired in plan-marshall-mcp; until PLAN-CL-106 has landed it can name a replaced ADR as the ruling in force.
