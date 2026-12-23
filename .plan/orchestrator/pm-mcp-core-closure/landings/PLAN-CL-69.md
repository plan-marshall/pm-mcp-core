# Landing Analysis: PLAN-CL-69 — Access grants: the record, its stores, the act and the check

epic: pm-mcp-core-closure
workstream: WS-10
pr: #1208 (merged by the merge queue as 300bc92df, 2026-12-23)

> Landing record for PLAN-CL-69, a `land-spec` run (sender `rb-cl-69-access-grants-record-and-check`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1208 is merged at `300bc92df`; review gate `all_handled`, no open thread. `total_tokens` unknown (not a defect). Gate builds, Sonar and failing runs are as the run states them, not re-read.
- The verb, the web act, the act of the hold and the wiring of the access paths are the assembly's and stand in `owed-outside.adoc`.

## Deliverable Fidelity vs Spec

The run claims 4 of 4.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 record, codec, parity | met | schema unchanged; negative controls in the parity test |
| D2 three stores and the move | met | a moved line grants the plan nothing; a move that would is refused |
| D3 act, refusals, audit | **partial** | `plan_ended` is not reached in the normal case (M2) |
| D4 check and hold | met as a function | every missing, changed or unreadable store holds |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `300bc92df`; the orchestrator re-read both majors, the requirement and the act.
- **Verdict:** 0 blockers, 2 majors. No way was found by which a missing or damaged grant opens an access.
- **M1 (layer 1):** Credentials 01 `:94` says a start's grant also covers the plan it creates, a project's grant every read by the project's plans, and that the operator can withdraw it. Requirement PM-SEC-2, Store Schemas 15 `:36` and the code say the opposite of all three. The run reported the second.
- **M2 (layer 2):** a plan that ended lies in `archive/`, and `grantToPlan` reads `plans/` only (`GrantAct.java`, the `orElseThrow`), so the act throws that the plan does not exist. The test writes an ended status below `plans/`, a state that lasts only until the archive move.

## Minors kept here (no deliverable)

- A record the audit sink refuses leaves its line in the file; it grants nothing until the recovery (ADR `core-store/156`). Accepted.
- `AccessGrantCheck` reads without a lock, so an open journal of the scope turns a valid grant into a short hold.
- The name of a repository target drops its host, so the log cannot tell two forges apart.
- `GrantLog.forStart` has no caller; the epic layout does not list `grants.jsonl`; four texts still say "four stores".
- The rule that a moved line grants nothing needs the instant handed in to equal the status's `created_at`; only the Javadoc says so.

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1 and M2: **PLAN-CL-105 deliverable 4**.
