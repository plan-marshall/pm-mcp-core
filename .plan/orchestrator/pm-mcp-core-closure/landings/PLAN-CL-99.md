# Landing Analysis: PLAN-CL-99 — Shared leftovers four

epic: pm-mcp-core-closure
workstream: WS-11
pr: #1138 (merged by the merge queue as 916b5fc7e5897f461cff66c5b68aaec0043a062a, 2026-12-21)

> Landing record for PLAN-CL-99, a runbook-lane run (sender `rb-cl-99-shared-leftovers-four`). Two messages reached the inbox: `-001` (revision 1, written while the PR was open and blocked on the required reviewer's quota) and `-002` (the merged landing, which supersedes it). The lane's message is a lead.

## Corroborated against ground truth

- PR #1138 merged: 15 files, +438/-96, all substantive. The gate's 292-file import-order rewrite the lane first staged is NOT in the merge (the lane reverted it in `3effa112b`). `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (recorded as unknown, not a defect). Harness `opencode`, model `deepseek-v4.1-flash/high`, `self-review:clear`; lane: `deliverables_done=1` of 1; CodeRabbit (required, quota-limited) reviewed once, at `ff2404206`, after four quota refusals and an operator-directed retry.
- The leaf read git only; the lane's red and green logs, the 10,225-test run, coverage, Sonar and the CodeRabbit state were not verified.

## Surface delta (declared 13, realized 15)

Declared and not realized (three): the spec file itself (a ledger path, not a repository file), `NeedsOperator.java` and `NeedsOperatorTest.java`; leaving the two untouched is correct, because the merge's per-address `Math::max` dedupe holds for the new shape (two own setups at two addresses plus one workspace address give 3; one plan gives 2; the workspace alone gives 1). Added and warranted (five): `NeedsOperatorSource.java` (the contract now allows more than one entry per kind), `ScopeEvent.java` (the `seq < 1` check had to admit the reset), ADR `workflow-plan/041` and `runtime-web/003` (R06, one ADR per decision), ADR `core-service/002` (amended).

## Deliverable Fidelity vs Spec

| Done-when clause | Verdict | Evidence |
|------------------|---------|----------|
| setup count 3 for two plans plus one workspace setup, 2 and 1 as matched controls | met | `PlanNeedsOperator.java:165-190` emits the plan's own setups under the first own address and the workspace setups as a separate SETUP entry under the workspace address; `twoPlansWithOwnAndSharedSetupReportThree` would have failed at `cb1013a73` |
| the paused-plan test builds the production source and can fail | met by form, semantics are M1 | `pausedPlanContributesNothing` writes a real status with a pause record; removing the guard at `:165` fails it; `RunningWorkTest.pausedPlanAddsNoItem` was removed, not repaired |
| consecutive sequence numbers around `resume()` | met | `ScopeEventStream.java:189` reads `lastResetSeq = lastSeq`; `resetDoesNotConsumeSequenceNumber` fails at base; zero stays reserved for the reset event (`ScopeEvent.java:44`) |
| developer guides name the facts | met | `unavailableKinds`, `ownedKinds()`, the scope filter, the stream's thread-safety and `stream.closed` event checked against the code |
| ADR numbers unique | met | `workflow-plan/041` and `runtime-web/003` are the next free numbers |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `916b5fc7e`; both majors were re-read by the orchestrator at the merge.
- **Verdict:** **0 blockers, 2 majors, 5 minors.**

### Majors

- **M1 (layers 1 and 3, about 75 %) a paused plan hides everything it owes the operator (re-read).** `PlanNeedsOperator.java:164-166` returns an empty list for a paused plan before any question, waiver request or workspace setup is read. The specification passage the clause came from (`runtime-model/01-processes-and-transport.adoc:394`) says only that a pause is no kind of its own; `runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc:21` and `:77` keep a paused plan's operator waits open and answerable, and ADR `workflow-plan/041` cites that section and states the opposite of its "What a pause keeps" bullet. Placed as **PLAN-CL-100 D1(b)(c)** (a new shared leftover plan: no staged plan sits on this location), with the orchestrator's decision to keep contributing at about 75 %.
- **M2 (layer 2) the owed-outside row the ADR and the landing rely on does not exist (re-read).** `doc/plans/owed-outside.adoc` is not in the merge and no row names a workspace-scope `NeedsOperatorSource`. Placed as **PLAN-CL-100 D1(d)**.

### Minors (kept in the record)

- m1 `ScopeEventStream.java:120-125`: the eviction branch after a reset (an event after the reset position no longer retained) has no test; the `first.seq() > seq + 1` mutation survives.
- m2 ADR `runtime-web/003` Consequences says an older reset id is treated as the published position it names; not true for position 0 (a resume from `runtime:0` answers a reset again).
- m3 a reset's id equals the id of published event N; a client that de-duplicates by id could drop the reset. Not shown by reading (no client here); a note for the assembly and the clients.
- m4 paused handling is an `instanceof StoredRecords` test on a private nested class, so a caller-supplied `Records` never gets the rule; `status()` is read twice per call (`paused()` and `waiverRequests()`), not atomically; no `PAUSING` control and no test of the absent or unreadable status (the safe behaviour was checked by reading). The last two are folded into PLAN-CL-100 D1(b).
- m5 `PlanNeedsOperatorTest` repeats the literal `"project-fixture"` four times without saying it is a fixture path.
- Residue: the lane's `switch-and-pull` on the main checkout was refused by an unrelated uncommitted `doc/Traceability.adoc` edit (a PLAN-CL-54 link correction); not this plan's, not touched by the orchestrator. The pre-existing `AsciidocLinkCheckerTest` (2) and `BuildGuardsIT` (21) failures on the lane host are environment-dependent and not in this plan's files.
