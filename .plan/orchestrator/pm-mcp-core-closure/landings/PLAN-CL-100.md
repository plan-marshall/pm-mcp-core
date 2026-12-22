# Landing Analysis: PLAN-CL-100 — Shared leftovers five

epic: pm-mcp-core-closure
workstream: WS-11
pr: #1157 (merged by the merge queue as 292a351702232a00e5831a9982e23dbd93ca545e, 2026-12-22)

> Landing record for PLAN-CL-100, a runbook-lane run (sender `rb-cl-100-shared-leftovers-five`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1157 merged: 8 files, +224/-49, all substantive. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (recorded as unknown, not a defect). Harness `opencode`, model `deepseek-v4.1-flash/high`, `self-review:clear`; lane: `deliverables_done=1` of 1.
- The leaf read git only; the lane's red and green logs, coverage, Sonar and the wiring of the summaries (all in the assembly) were not verified.

## Surface delta (declared 7, realized 8)

Declared and realized: seven. Added and warranted: the renamed ADR `workflow-plan/041-…-a-paused-plan-keeps-contributing.adoc` (the spec's Plan parameters and part (c) require the ADR edit but its Expected Surface omitted the path: a spec gap, not creep; the rename updated every link, and the old slug appears nowhere).

## Deliverable Fidelity vs Spec

| Done-when clause | Verdict | Evidence |
|------------------|---------|----------|
| a paused plan with one open decision contributes 1, as without its pause record | met | `pausedPlanContributesLikeRunning` (real store, a `PAUSED` record) asserts count 1 and equal lists; the early return of `PlanNeedsOperator.java:164-166` is gone |
| a project whose only plan is paused reports a setup count of 1 | met | `pausedPlanProjectReportsWorkspaceSetup` through `NeedsOperator.summarize(PROJECT)` |
| a `PAUSING` plan contributes as a running plan | met, weak | `pausingPlanContributesLikeRunning` asserts decision count 1, never compares with a running twin or asserts the derived activity (m5) |
| the status is read once per call, proved on a recording source | **partial** | M1: the recording source counts `waiverRequests()` calls, not status reads |
| an absent status contributes as running; an unreadable status is reported unavailable | met | `absentStatusContributesAsRunning` (`status().map(...).orElse(List.of())`, `PlanNeedsOperator.java:124`), `unreadableStatusIsReportedUnavailable`; no catch was added |
| the old-rule test asserts the new rule against production code | met | `pausedPlanContributesNothing` rewritten to the real-store form, the `paused()` helper deleted |
| ADR 041 no longer contradicts the lifecycle specification; unique number | met | amended in place and renamed; Decision, Alternatives 3 and 4 and Consequences state the new rule; `PlanNeedsOperator` Javadoc, `workflow-plan.adoc` and `core-service.adoc` agree |
| `owed-outside.adoc` carries the workspace-scope source row | met | `owed-outside.adoc:1438-1442`, owner `plan-marshall-mcp`, package `process-and-overview`, wording specific |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`) at `292a35170`; the major was re-read by the orchestrator at the merge.
- **Verdict:** **0 blockers, 1 major, 5 minors.** `PlanNeedsOperator` has no production caller in this repository (the wiring is the assembly's, owed in the register), and no code or test still relies on a paused plan being empty.

### Major

- **M1 (layer 3, re-read) the "status read once per call" clause is not enforced where the defect lived.** `PlanNeedsOperatorTest.contributionsReadStatusOncePerCall` (`:386-415`) builds an EasyMock `Records` and increments `statusReads` inside its `waiverRequests()`; the status document is read in `StoredRecords.waiverRequests()` through `status()` (`PlanNeedsOperator.java:124`, `:132-134`), which the mock never reaches. The test passes at `916b5fc7e` and would pass with a second private status read, which is exactly the defect of PLAN-CL-99 (the removed `paused()`); the clause holds today only because `status()` has one caller. Placed as **PLAN-CL-101 D1(c)**.

### Minors (kept in the record)

- m1 the older tests of `PlanNeedsOperatorTest` still use the literals `"project-fixture"`, `"plan-fixture"`, `"Q-001"` and `"WR-0001"` (the SCOPE and WORKSPACE constants and the `records()` helper tests) without a display name or one-line comment saying they are a fixture path; existing debt in a file this plan owns.
- m2 ADR 041 Consequences says "the activity the summary carries shows the operator that the plan is paused", but a needs-operator `Entry` has only kind, count and address; the activity lives on the plan and running-work resources. Reword.
- m3 the ADR keeps Status "Accepted" and Date 2026-12-21 with no amendment marker; the rename breaks any earlier external reference to the old file name (the PLAN-CL-99 landing text names it).
- m4 `doc/plans/README.adoc` says PLAN-CL-99 "corrected … the paused-plan contribution" and PLAN-CL-100 then reverses it: confusing, not false.
- m5 the `PAUSING` control has no running twin and does not assert the derived activity; a double blank line follows the `AtomicInteger` import.
