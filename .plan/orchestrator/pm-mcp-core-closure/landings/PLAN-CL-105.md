# Landing Analysis: PLAN-CL-105 — Landing, answer and grant leftovers

epic: pm-mcp-core-closure
workstream: WS-10
pr: #1212 (merged by the merge queue as 23abd8098, 2026-12-24)

> Landing record for PLAN-CL-105, a `land-spec` run (sender `rb-cl-105-landing-answer-and-grant-leftovers`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1212 is merged at `23abd8098`; review gate `all_handled`, no open thread. `total_tokens` unknown (not a defect). Gate builds, Sonar and failing runs are as the run states them, not re-read.
- The run reported one major itself, the grant that outlives the unenrolment. It is confirmed (M2).

## Deliverable Fidelity vs Spec

The run claims 4 of 4.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 a short landing can be repeated after a stop | **partial** | walks around `initializing`, puts the index back; a left `index.lock` is not handled (M1) |
| D2 the removal and the repeat | met | `kept`, `nothing_to_land`, `left`, checked before the expected version |
| D3 an answer kept until it is received | met | the offer binds, the acknowledgement deletes; one narrow window below |
| D4 the grant to an ended plan, the sentence on grants | **partial** | `plan_ended` is right; the sentence says what the code does not do (M2) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`); the orchestrator re-read the lines behind both majors, and JGit's reset in the 7.8.0 source and the 8.0.0 class. None is reproduced by a run.
- **Verdict:** 0 blockers, 2 majors.
- **M1 (layer 3):** a daemon killed while git holds the leftover worktree's `index.lock` leaves that file. `JGitOperations.unstage` calls `ResetCommand` with paths, whose failed `lockDirCache()` is thrown as a plain `RuntimeException`; the `catch` (`GitAPIException | IOException | JGitInternalException`) does not take it. Every later prepare of that landing throws until a person deletes the file. A kill during the staging was cleared before this change.
- **M2 (layer 3, opening of access):** `AccessGrantCheck.grants` (`:211-219`) takes every line of the workspace's grant log. `Enrolments.unenrol` keeps the store and `enrol` clears its mark, so after unenrolling and enrolling the same project an old project grant admits a read with the operator's credential. PM-SEC-2, Credentials 01 and Store Schemas 15 end it at the release or unenrolment. The check is not wired yet, so nothing is open today.

## Minors kept here (no deliverable)

- An offer whose binding was not written before the daemon died is repeated without the answer; the message and the guide say so.
- `JGitOperations.fileBlob` hashes the raw bytes: with `text=auto` and a CRLF file the staged blob matches neither side, and the leftover stays `WORKTREE_DIRTY`. Taken into PLAN-CL-106 D2, the same method.
- A half checkout is never removed; four of them refuse the landing and are named.
- `StoreResidueSweep` keeps a closed task with an undelivered answer until its scope ends.
- The title of ADR `workflow-task/010` still says "until the Successor's Offer".

## Claims of the message found wrong

- "After a stop at any moment" (M1), and the answer to the reviewer that `unstage` already catches the library's exception.

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1: **PLAN-CL-106 deliverable 2**. M2: **PLAN-CL-106 deliverable 3**.
- The grant check must not be wired in plan-marshall-mcp before PLAN-CL-106 has landed.
