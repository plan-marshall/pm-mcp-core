# Landing Analysis: PLAN-CL-101 — Shared leftovers, six

epic: pm-mcp-core-closure
workstream: WS-11
pr: #1167 (merged by the merge queue as b848a69310877038a27b0eac92c972f80323e01f, 2026-12-23)

> Landing record for PLAN-CL-101, a `land-spec` run (sender `rb-cl-101-shared-leftovers-six`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1167 is merged at `b848a6931` (36 files). `total_tokens` unknown (not a defect). Gate builds, Sonar (0 open) and the review count (7, counted by hand) are as the run states them, not re-read.
- The new entry points have no caller in `src/main` and are registered; nothing that runs is affected.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 footprint tests, status read once | met | generators in the three classes; `PlanNeedsOperatorTest` counts `Records.status()` |
| D2 owed rows of PLAN-CL-87 | **partial** (the run says done) | rows for all six entries; two of them are false (M1) |
| D3 adoption writes, lease release | met as re-scoped on the operator's answer | `AdoptionWritePort`, `MergeRefusalRouting.Decision.leaseReleased`; a missing base head is refused before any port call |
| D4 queue observation, push step-out, watch items | met | an unknown queue state ends only as waiting or `TIMED_OUT`, never as success |
| D5 leftovers of PLAN-CL-54 and -55 | met | two-thread test, parity tests, `released` in store schema 13 |

Carried majors: PLAN-CL-87 M7, PLAN-CL-100 M1 and PLAN-CL-55 M1 to M5 closed; PLAN-CL-87 M6 closed but for M1 below. The corrected premise holds: State Catalogue 07 releases the lease on every refusal, and every branch of the routing agrees.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `b848a6931`; the orchestrator re-read the major on `341eb5d7a`.
- **Verdict:** 0 blockers, 1 major.
- **M1 (layer 2):** `owed-outside.adoc:1508` and `:1514` (lines at `341eb5d7a`) say that no class in `src/main` calls `ReferencesStore.write` or `snapshot`; `UnplannedChanges.java:109,129` calls both since PLAN-CL-47, and `TaskSubmitVerification.java:413` calls that. What has no caller is `TaskSubmitVerification.settle`.

## Minors kept here (no deliverable)

- Phase Workflows 06 (`:255`) still gives the holder slot only to "the head of the FIFO"; store schema 13 and the code give it to the first entry that is not released.
- The three restored watch items have no back-links in the specification.
- The adapter row releases every lease with its position kept, hand-back and merged included; it names a route `finalize.adopt-pr` the gate entry does not have. Rows for D3 and D4 have the PLAN-CL-55 major numbers swapped.
- An unread base head ends `evaluate` in `IllegalArgumentException`, with no closed outcome.
- The byte-identical assertion of `MergeGateEntryTest` cannot fail; the property test compares a value with itself by construction.

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311. Two operator questions (the lease control, CI red from `main`).
- `main` moved five times during the gates; the merge queue dropped the first enqueue (Maven Central, 429).
- `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` is flaky on CI (also seen by PLAN-CL-44's run).

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1: **PLAN-CL-48 deliverable 6 (g)**, which changes the same register rows and code.
