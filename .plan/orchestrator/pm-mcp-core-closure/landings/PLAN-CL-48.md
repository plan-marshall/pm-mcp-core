# Landing Analysis: PLAN-CL-48 — Own calls of a writer

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1199 (merged by the merge queue as 487cea98f, 2026-12-23)

> Landing record for PLAN-CL-48, a `land-spec` run (sender `rb-cl-48-own-calls`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1199 is merged at `487cea98f`; review gate `all_handled`, no open thread. `total_tokens` unknown (not a defect). Gate builds, Sonar and failing runs are as the run states them, not re-read.
- No class of `src/main` calls the submit verification or the own-call checks; the route is the assembly's and is registered in `owed-outside.adoc`. `TaskProtocol` is live code: M1 and M2 concern running behaviour.

## Deliverable Fidelity vs Spec

The run claims 6 of 7 and names D4 as partly met.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 schema `own-call` | met | `OwnCall`, `OwnCalls`, `SchemaRegistry.defaults()` |
| D2 checks at the submit | met at the engine types | proved over a fixture intent record and outline, never the real stores |
| D3 records | met at the engine types | `OwnCallRecords`; the 64-character cut of `choice` is stated in the specification |
| D4 answer survives a restart | **partial** | the restart before the offer is covered; M1, M2 |
| D5 off-track report as a value | met | the entity calls no sink |
| D6 held submit | met at the engine types | durable hold, `unverified`, job-named acceptance |
| D7 a task answers for its own changes | **partial** | the code is right; one specification still says the old rule (M3) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `487cea98f`; the orchestrator re-read the lines behind all three majors.
- **Verdict:** 0 blockers, 3 majors.
- **M1 (layer 3):** a failed write of the offer still marks the answer as handed on (`TaskProtocol.java:294-299`, the `finally`), and the next wait of any role deletes the only durable copy (`:373-375`). Needs a failed disk write and then a restart.
- **M2 (layers 1 and 3):** the offer's transaction deletes the durable answer, so a restart between the offer and its acknowledgement loses it (`:445`, `:337`, `carriedAnswers` `:109`). ADR `workflow-task/010` names it as open. The clause of the spec asked for the deletion at the offer and for an answer that is still delivered at the start; both cannot hold. The run followed the letter.
- **M3 (layer 1):** Store Schemas 04 `:189` and `:192` still measure a task from the previous task's snapshot and complete a task without a row when the predecessor's snapshot is missing. `TaskChangeSet` and Phase Workflows 03 measure from the task's own start.

## Minors kept here (no deliverable)

- ADR `core-store/145` `:15`, `:37-39`, `:75-76` still describes the old measure (corrected with M3).
- Phase Workflows 03 `:225` "every task that ends records its end snapshot" is false for a removed task in progress (`TaskDerivation.java:702`).
- `EnvelopeEntity.java:590`: an entity built before the submit erases the hold on a yield or an off-track end; the owed row does not say to rebuild it.
- `EnvelopeEntity.java:366`: `ask` is allowed while a submit is held; the settlement completes the task and `settled` refuses it.
- An unreadable predecessor record is skipped at the offer without a sign; a task whose record is corrupt never falls back.
- `task-record.schema.json` is looser than its codec in more than the three places the run names (the pairing of `worktree_sha` and its failure, blank strings).
- `PlanTaskWriter.end` trusts the caller's list of tasks for the order of the ends.

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311. The run asked the operator about the length of `choice` and went on with its recommendation without an answer; the choice is sound and stated in the specification.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1 and M2: **PLAN-CL-105 deliverable 3**. M3 with ADR 145: **PLAN-CL-50 deliverable 1**, the first reader of the attribution.
