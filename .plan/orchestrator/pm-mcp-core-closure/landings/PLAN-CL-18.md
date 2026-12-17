# PLAN-CL-18 landing — CI wait record

epic: pm-mcp-core-closure
workstream: WS-04
pr: #1031

PR #1031, merge commit `e865dfca9` (squash through the merge queue). Lane plan id: `rb-cl-18-ci-wait-record`. Two deliverables, both reported met. Review gate re-read: 0 unresolved threads, 0 body findings,
`merge_allowed` true, reason `all_handled`: matches the landing. Sonar: the landing says 0 open at `8825ffe2a` (quality gate OK, new coverage 94.2%); the read is `undecidable` (merged PR) with `analysis_revision` `8825ffe2a`, the lane's
revision: **not re-verified**. Self-review `clear`. The message was `complete: false` (`total_tokens`, `plugin_version`), the R09 recurrence.

Analysis: one read-only level-3 leaf over the merge (no build), then the orchestrator re-read the constructor and `observe()` of `CiWaitRecord` at the merge commit, the ancestry of the commit the landing cites, and the surface.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 record, codec and schema members | shipped-as-specified | `CiWaitRecord` (5 components, `@Builder`), construction refusals, `observe()` keeping `last_change` on a no-change observation, clamping to the 3600 s cap from the stating observation, refusing a regressing observation; `WorkflowStatus.ciWaits`, the codec's `ci_waits` before `active_jobs`, the schema member; each clause has a test that can fail (leaf); two construction refusals have none (below) |
| D2 store, read-back after restart, statements | shipped-as-specified | `ciWaitRecordSurvivesRestart` reads through a new store; `crashBeforeRenameLeavesOldContentReadable` stops at `Step.JOURNAL` (partly overlaps the generic `stoppedWrite` test, its added value is the roll-forward of the record); `core-store.adoc` § The CI-Wait Record, ADR `core-store/123`, the `store-schemas/02` paragraph, Traceability lines, task 5 removed, the package file deleted, links of 5 of 6 files re-pointed (`forgejo-provider.adoc` absent at head, as the landing says) |

Surface delta: 22 realized paths, 25 declared entries, 4 undeclared (ADR `core-store/123` — the spec's `NNN` placeholder — and three tests that changed with the new constructor arity and the schema digest pin), 7 declared and not touched
(`WorkflowStatusStore` and `HttpClient` are read-only premises; `forgejo-provider.adoc` is absent at head; `NNN-…` is the placeholder; the others are documentation of retired text). Nothing unexplained.

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 22 files, two deliverables.
- **Verdict:** layer 1 clean; layer 2 findings (1 false claim, 1 minor); layer 3 findings (1 minor, infos); 0 blockers, 0 majors.

### Layer 1 — Specified

Clean. `WorkflowStatusCodec.MEMBERS` was a closed list; the timeouts specification's `ci-wait` row and `retry-after-cap` row (cap 3600 s, measured from the observation that stated the deferral) exist; `Awaited` has the five fields; the parity test
`membersEqualSchema` is enabled, so the spec's "parity not met" fallback does not apply. The conditional retirement premise held. The spec's `HttpClient.java:244-249` cite has drifted to `:264-269` (cosmetic).

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| the landing says the gate rewrites of `EnrichmentFile`, `DriftReport`, `ModuleGraph`, `PathAttributionMergeTest` and `DeriveVerificationTest` were "committed separately in `332b0c0f6` as the spec requires"; none of the five is in the 22-file merge and `332b0c0f6` is **not an ancestor** of `main` (re-read). The same five rewrites reached `main` inside PLAN-CL-74's merge (`f63dc7576` is the last commit to touch `DriftReport`), a different plan's scope | checked, **refutes (a false claim; no behaviour effect)** — kept in the record |
| the constructor refusals "`observed_at` before `last_change`" (`CiWaitRecord.java`, re-read at the merge) and "expected duration must be whole seconds" have no test; deleting either check passes the suite | checked, **test cannot fail** — **placed** (CL-19 D6 (1)) |
| the crash test overlaps the generic `stoppedWrite` boundary test | checked, info |
| the failing-at-base evidence, Sonar 0, coverage and integration runs | not_shown_by_reading |

### Layer 3 — Correct

| Defect | File:line | Effect | Severity |
|--------|-----------|--------|----------|
| `observedAt.plus(RETRY_AFTER_CAP)` for an `observed_at` near `Instant.MAX` | `CiWaitRecord.java` constructor and `observe()` (the `plus` call, re-read) | throws `DateTimeException`, which the codec's `IllegalArgumentException` catch does not wrap: a hand-edited document would escape `read()` as a raw runtime exception instead of a `StoreRefusal`. Reasoned from `Instant.plus`, not run | minor — **placed** (CL-19 D6 (2)) |
| a stated deferral already in the past is stored as given | `CiWaitRecord.observe` | the spec is silent | info |
| `observed_at` is a fifth member beyond the spec's four | `CiWaitRecord.java:32`, schema | needed as the cap baseline; ADR 123 and the Javadoc say so; the consumers (CL-19, CL-55 D5) must write and read it | info — **placed** (CL-19 D6 (3)) |
| nothing removes a closed wait's entry from `ci_waits`; the map key is only checked non-blank | `WorkflowStatus.java:~248` | the owed writer (CL-55 D5) | info |
| rollback under format version 1 | `WorkflowStatusCodec.java:491` | an empty member is omitted on write, so an old codec still reads; a non-empty record is refused by an old codec (fail closed); no writer exists yet | info |

Checked, no defect: the clamp at the boundary (`isAfter(cap) ? cap : stated`, exactly the cap kept), instant ordering (equal admitted), record-generated `equals`/`hashCode`, a null or empty map, an old document without the member, `observe(.., null)` clearing the deferral.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| `@Builder` at 4+ components, Optional for absence, `package-info`, no generic catch added, no pom change, ADR and guide, format version 1 | conforms | leaf |
| assertion messages of 20 to 60 characters | conforms (hand count of the new messages, longest 59) | leaf |
| a rewrite of a file that is not this plan's goes in its own commit | not met in the merge: the rewrites are absent from it (see the false claim) | |
| the generic-catch rule | not reported: removed from CLAUDE.md on 2026-12-17 | |

## Minors kept here

The cosmetic Javadoc "and", the past-deferral note, the key-not-named refusal text, the missing lifecycle removal (CL-55 D5's), the `HttpClient` line drift and the overlap of the crash test stay in this record.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`, effort `high`; two self-review rounds; 11 Sonar issues on an early head fixed in later commits; standing rules s4 named by the lane (the ledger is at s5 since 2026-12-17: no rule of the lane's list changed).

## Routing and Merge Behavior

`review-gate`: 0 unresolved, 0 body findings, `merge_allowed` true. `pr_state: merged`, `merge_commit_sha: e865dfca9…`. Sonar: see above.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1031`; `landing` `landings/PLAN-CL-18.md`; `plan_marshall_plan_id` `rb-cl-18-ci-wait-record`
- [x] the untested refusals and the overflow minor placed in PLAN-CL-19 as D6 (now 6)
- [x] anchor and view regenerated; message and pair archived

## Follow-Ups

PLAN-CL-19 (overdue hold, a reader and writer of the record) carries D6. The writer that opens and observes the record is `PLAN-CL-55` deliverable 5 (outside wait); `Retry-After` from the provider is `PLAN-PV-02`.
