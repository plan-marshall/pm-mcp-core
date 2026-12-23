# Landing Analysis: PLAN-CL-66 — A unit placed at project level lands as a short landing

epic: pm-mcp-core-closure
workstream: WS-10
pr: #1195 (merged by the merge queue as 2b9e6304f, 2026-12-23)

> Landing record for PLAN-CL-66, a `land-spec` run (sender `rb-cl-66-process-designer-project-placing`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1195 is merged at `2b9e6304f`; review gate `all_handled`, no open thread. `total_tokens` unknown (not a defect). Gate builds, Sonar and failing runs are as the run states them, not re-read.
- No production caller starts a short landing in this repository; the callers, the wait loop and the credential are registered in `owed-outside.adoc`.

## Deliverable Fidelity vs Spec

The run claims 6 of 6.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 `UnitInForce` | met | verdict over facts for all three landings |
| D2 `ProjectUnitLanding` | met | one `unit` landing, writes no file |
| D3 byte cap | met | UTF-8 bytes, checked before the parse |
| D4 git half | **partial** | clause (e), the leftover, is not met in two windows (M1) |
| D5 wait, hold, view | met | one cause set, observation before command |
| D6 removal by digest | **partial** | one absent document stops the whole removal (M2) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `2b9e6304f`; the orchestrator re-read the lines behind all three majors, the commit adapter, and the libraries' removal and commit in their sources. None is reproduced by a run.
- **Verdict:** 0 blockers, 3 majors. None loses data; each leaves a landing that only a person can bring on.
- **M1 (layer 3):** a stop while the worktree is being added leaves it locked as `initializing`, and a stop or failure after the staging leaves the index changed. `discard` restores files only (`ShortLandingGitPrimitive.java:621-633`), the library refuses to remove a locked or changed worktree, and every retry of that landing ends `worktree_failed`. State Catalogue 18, the Javadoc and the guide say the next prepare clears it.
- **M2 (layer 3):** a removal commits every path of the set (`:496-501`). A document that the base does not have makes the commit fail (`CommitCommand`, an entry that is not found), so the documents that are there are never removed.
- **M3 (layer 3):** the version check compares the unit with the expected old version only (`unitChanged`, `:812-825`), so the repeat of a landing that already took effect is refused `unit_changed`. The guide says it answers `nothing_to_land`. `ProjectUnitLanding` always hands in an expectation.

## Minors kept here (no deliverable)

- State Catalogue 18 calls `commit_failed` a refusal without a hold and sends a stepped-out commit to `.failed`, the hold, whose six causes lack it.
- Workflow DSL 06 `:400` and 04 `:280` still say a landing runs "until it has landed"; 04 `:280` also omits that the base must hold a unit in force.
- `ShortLanding.java:261` drops the leftover of a refused push; `ShortLandingWait.holdOf` drops its `kept`.
- A document with edits from before the move is kept and described as changed after the intake (`:479`).
- After `landing.main` or a pull request the primary checkout is behind until a pull, so a second decision on the unit is refused `unit_changed`.
- `ImplementationWatch.adoc` counts 123 where the file has 115 anchors; the difference is older than the plan.

## Metrics and Anomalies

- Harness `claude`, model `claude-fable-5-2`, plugin 0.1.2311.
- `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` failed twice on the Java 27 leg and passed on the rerun; the plan does not touch it.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1: **PLAN-CL-105 deliverable 1**. M2 and M3: **deliverable 2**.
- The unstable speech test: **PLAN-CL-102 deliverable 6**, the plan that works in that class.
