# Landing Analysis: PLAN-CL-23 — The plan's process as a tree, its events, its timeline and its counters

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
pr: #1101 (merged by the merge queue as 442b96c11529ea549de0ec2b5dcc81e81cf8f644, 2026-12-19)

> Landing record for PLAN-CL-23, a runbook-lane run (sender `rb-cl-23-plan-process-tree-and-events`, message `-001`).
> The lane's message is a lead: PR state, merge commit and the surface were re-read against git and the `ci` abstraction.

## Corroborated against ground truth

- PR #1101: `pr_state: merged`, `merge_commit_sha` 442b96c11, merge-group run 50528898045 `completed` / `success` (`ci pr queue-state`).
- The squash is 49 files in `git diff 8165b13ec 442b96c11` (+5870 / -432 over the whole diff).
- `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (both `unknown`: nothing was measured, a failed read and not an answered absence). The landing is still reconciled; the incompleteness is an Open Defect.
- The review numbers (0 unresolved threads, 0 body findings, Sonar 0 open / gate OK at `ac70b284e`) are the lane's own. `review-gate` was not re-run in this pass, so they are recorded as **not re-verified**. The lane itself reports the post-merge Sonar read as `undecidable` (`head_revision_unavailable`).
- Harness `opencode`, model `deepseek-v4.1-flash/high`, build server unreachable (every build `in_process_fallback`), self-review `budget-exhausted`, guard unenforced on this harness. The lane reports breaking the file-tool rule repeatedly (shell `rg`/`sed`/`cat`/`ls`/`find`, `cp`/`rm`).
- `steps` split on the last colon: `setup:done`, `implement:done`, `build-gate:done`, `self-review:budget-exhausted`, `pr:done`, `reviews:done`, `merge:done`. `cleanup_owed=false` (worktree and branches removed, confirmed by the lane).
- `deliverables_done=1` of 8 is the lane's count and is an **evidence artefact**, not a measure of what was built (see layer 2).

## Surface delta (declared 29, realized 49)

`expansion_detected`: 24 added, 4 missing.

- **Added (24, never declared):** ADRs core-store 108, runtime-metrics 002 and workflow-plan 036; `MetricsRegistry`, `InMemoryMetricsRegistry` and `MetricsRegistryTest` (the measured-zero increment); `ModelWindows`, `ModelWindowsTest`, `SubprocessJobRunner`, `IsolationStage`, `GitMetadataJobTest`, `CatchAuditAdrTest`, `runtime-metrics.adoc`; `PlanActivityActs`, `PlanActivityActsTest`, `WorkflowEngineRecordsTest`, `AdrNumberUniquenessTest`; `MutationStepTest`, `SurvivingMutantsSectionTest`, `AddedLinesStepTest`, `MarkersStepTest`, `SanityRunTest`; the two `generated-builder-*.txt` resources. About 13 of them are pre-commit gate rewrites that no deliverable explains.
- **Missing (4, declared and not changed):** `doc/Traceability.adoc`, `doc/specification/store-schemas/02-workflow-state-store.adoc`, the ADR `workflow-plan/NNN-…` (written as 036 under its real name, so it is not missing), and `WorkflowGenerators.java`. The lane disclosed the first two only as "residue", not in the PR's not-built list.
- `declaration-currency` against the 36 other staged specs: 17 collide with the new footprint. Most are directory claims over `core/spi/` (PLAN-CL-13, 24, 60, 61, 69, 76, 79, 82) that now also contain `HoldIntervals` and `SleepSpans`. The file-level collisions are `workflow-plan.adoc` (CL-24, 41, 42, 43, 44, 77), `workflow-engine.adoc` (CL-41, 43, 44), `runtime-metrics.adoc` (**CL-31, running**), `PlanActivityActs` (CL-12), `PlanProcessStates` (CL-64) and `SubprocessJobRunner` (CL-95). Nothing was mispredicted: CL-23 ran alone against these specs.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 process tree | shipped-as-specified in code, **not met as written** (evidence clause) | `PlanProcessTree`, `ProcessNode`, `ProcessContext`, ADR workflow-plan/036; `PlanProcessTreeTest`; node ids unique; the "fails at `820d9a5c`" clause was not evidenced |
| D2 events | shipped, **not met as written** (evidence clause) | `ProcessEvents` with the closed list, coalesced token burst, pausing→paused `activity.changed`; `ProcessEventsTest` |
| D3 timeline | shipped | `PlanTimeline` merges history, step firings, jobs, attempts and wait rows; cursor paging has the stability defect in L3-1 |
| D4 counters | shipped, **not met as written** (evidence clause) | `PlanCounters`, `JobProgress`; caps are partly literals (L3-9) |
| D5 wait slices | shipped, **not met as written** (evidence clause) | `WaitSlices` with all six remaining reasons through the seam; no production caller (L2-3) |
| D6 wait rows by one writer | shipped, **not met as written** | `WaitSlices` is the sole `pm-workflow` wait-row writer apart from `HoldActs` (`integrity_hold`); rows are appended inside the leaving transaction. `work.waits` is no longer incremented live (L3-2); a separate red run for the build/model_job/git tests is missing |
| D7 unit and level on every node | shipped, **not met as written** (evidence clause) | `ProcessNode` names the owning unit, not the called unit (L3-10); `PlanProcessStatesUnitLevelTest` |
| D8 layout | shipped, **not met as written** (evidence clause) | `PlanProcessLayout`; wire names live only in Javadoc and docs, the layout has no serializer; it copies the back-edge and edge logic instead of using `PositionedLayout` and `UnitLayoutGraph` |

The "1 of 8" is not a measure of the build. D3 was reported met although its red run was a working tree at `a7c5bc38a`, which is not `820d9a5c` either, so by the lane's own standard D3 would fail too. Test classes with failing-capable assertions exist for the functional clause of every deliverable.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf per landing (`execution-context-level-3` on `orchestrator.analyze`), by reading only: no build, no test run, no write. The leaf did not open the lane's log files.
- **Verdict:** layer 1 not consistent (spec defects, below); layer 2 mostly traced with gaps; layer 3 defects found, **no blocker**, two majors and several minors. The orchestrator re-read at `442b96c11`: the timeline numbering (`PlanTimeline.java:58-69`, `:188-214`, `:250-283`), the recorder (`MetricsRecorder.java:78-107`), the absence of a production caller (`git grep` of `new WaitSlices`, `.waits(`, `restoreGauges`, `.restore()` in `src/main` found none apart from an unrelated `unit.restore()`), the Traceability grep (only an unrelated `ReviewBotWaitSlices` hit), `PlanCounters.java:170-179`, `WorkflowEngine.java:1404-1432` and `:1452-1462`, and `PlanProcessTree.java:279-282`. The other points are the leaf's reading and are recorded as such.

### Layer 1 — Specified

- **L1-1 The spec contradicts itself.** It says "Five deliverables" and lists eight; D7 and D8 are bare titles with no Skills or Persona, and their Done-whens sit inside the global "Done when (all)" bullet mixed with D6's text. Standing Constraints put the layout of a unit (PLAN-CL-25) out of scope while D8 builds the plan layout; the Objective names the `pm-runtime` waits as PLAN-CL-26's while D6 moves `build`, `model_job` and `git` into the engine. Eight deliverables exceed the operator's hard cap of five. The spec is shipped; this stays in the record.
- **L1-2 Three Expected Surface entries marked OBSERVED did not exist at the head** (`PlanProcessLayout`, `PlanProcessLayoutTest`, `PlanProcessStatesUnitLevelTest`); the re-grounding note concedes it.
- **L1-3 The Done-when pins a base that cannot be built.** `each fails at 820d9a5c` is in the Done-when of CL-23's D1 and D2 and in about 30 other staged specs. The lane could not run tests at `820d9a5c` because the detached tree fails to compile in `RoleGrader`, so the clause is unmeetable as written for every plan that carries it and each lane will again report "not met as written". Recorded as an Open Defect, not fixed here: the correction is a sweep over the staged corpus and waits for the operator.

### Layer 2 — Implemented

- **L2-1 Traceability and the state-store schema were not touched** although the spec declares both (`doc/Traceability.adoc [append]`, `02-workflow-state-store.adoc`); `doc/Traceability.adoc` has no entry for any new type. CLAUDE.md says a plan changes the traceability in its own pull request. Placed as D7 of PLAN-CL-24.
- **L2-2 About 13 files are gate rewrites with no deliverable** (indentation in `SubprocessJobRunner`, `throws IOException` widened to `throws Exception` in two ADR tests, import churn in sanity/finalize tests, a new `cui-rewrite:disable InvalidExceptionUsageRecipe` marker at `IsolationStage:266`). The lane says commit `a6cf1c732` held "unrelated finalize rewrites" but it was squashed in. `ModelWindows` also changes semantics (aggregate rows outside the week are skipped; the HOUR window is dropped when an aggregate has a row today). ADR 108 and runtime-metrics/002 were edited in place.
- **L2-3 The D6 "production caller" exists only inside code nothing activates.** No main code constructs `WaitSlices`, sets `Ports.waits`, or calls `MetricsRecorder.restore()` / `restoreGauges()`; with `waits == null`, `recordWaitOnLeave` returns silently. The lane lists the assembly wiring as owed outside; the absence of a caller in this repository is therefore the same absence D6 set out to remove, moved to the assembly.
- **L2-4** Six wait reasons (`ci`, `merge_queue`, `merge_mutex`, `provider_rate_limit`, `prerequisite`, `review_bot_window`) are seam-ready and their callers are not built (owed to PLAN-CL-55, 43, 51). `pm-api` `ProcessNode` `unit`/`unit_level` and the `/plans/{id}/process/layout` route are owed outside.

### Layer 3 — Correct

- **L3-1 (major, placed) The timeline cursor is not stable** (`PlanTimeline.java:188-214`). `numbered` sorts every source by instant and assigns seq 1..n, so an entry appended later with an earlier instant (a wait row whose `startedAt` is the wait's start), a job that ends and moves from `createdAt` to `endedAt` (`:250`), or an open attempt that closes (`:268`) lands mid-list and shifts every later seq; `page(5, n)` then repeats or skips entries. D5's late-appended wait rows make this routine. `PlanTimelineTest` pages a frozen fixture and cannot fail on it. Placed as D6 of PLAN-CL-24.
- **L3-2 (major) `work.waits` is no longer incremented live.** The old `WaitHandle.end` counted into the registry; waits are now written only through `WaitSlices` and `MetricsRecorder` only reads rows in `restore()` (`MetricsRecorder.java:78-100`), which nothing calls. Any wait that ends after start appends a store row and leaves the counter unchanged until a restart restores it. The PR says live increments are not built but does not call this a regression of an existing figure. Recorded as an Open Defect; its fix is the assembly wiring the lane lists as owed.
- **L3-3 (major) Repeated units are conflated.** History `call_path` holds sub-workflow unit ids, not call-site state ids. One unit called from two call sites gives both subtrees the same history (`PlanProcessTree.java:279`), and `ProcessEvents` (`:429`), `PlanTimeline` (`:321`) and `PlanProcessLayout` (`:242`) attribute the second call's events to the first node id. The node ids stay unique, but the derived state is wrong for a repeated unit. ADR workflow-plan/036 discloses the limit; the fix needs a history-schema change and is an operator decision. Recorded as an Open Defect.
- **L3-4 (minor)** Overlapping wait rows: `operator_wait` spans an operator pause that `PlanActivityActs.start` also appends as a `paused` row, so the same minutes count twice.
- **L3-5 (minor)** `recordWaitOnLeave` (`WorkflowEngine.java:1404-1432`) returns silently when `waits`, `transaction` or `history` is null or the ENTERED line is missing; the no-history `advance` overloads therefore write no row. `build`/`git` are classed by the first character of the job id (`:1458-1462`) instead of `JobId.Kind`; a job with another prefix is silently no wait.
- **L3-6 (minor)** `ProcessEvents` from `Cursor.empty()` emits a spurious `activity.changed` and `tokens.changed`; step events carry the bare step id as `nodeId`; the step-close instant is `status.updatedAt()`.
- **L3-7 (minor)** Pruned nodes break the node-id form: a pruned state keeps the bare id, a pruned call is `<call_site>/<subworkflow_id>`, and `roots()` drops a pruned node silently when its bare id is already taken.
- **L3-8 (minor)** `PlanProcessLayout` duplicates the back-edge search and the edge enumeration instead of building on `PositionedLayout`, `StateTransitions` and `UnitLayoutGraph`; it lays out `instance.version()` where the tree uses `instanceVersionInForce()`; equal `InteractiveLinks` edges are listed twice.
- **L3-9 (minor)** `PlanCounters.java:170-175`: caps `1L` and `3L` are literals, and the `default` branch gives every other `RetryRule` the server-rule budget of 2, so a new rule silently gets a possibly wrong cap; `cappedOrUncapped` (`:179`) takes `Optional` as a parameter.
- **L3-10 (minor)** D7's "unit it runs" is the unit that owns the state (`PlanProcessTree.java:313`), not the called unit, so a project override of a called unit shows only on the children.
- **Not shown by reading:** whether production uses the no-history engine overloads; how the completion report treats overlapping rows; whether the layout's back edges equal the positioned layout's when the start state is not first-declared.

### Conformance to the Project's Own Rules

- **Conforms:** `@UtilityClass`, `@Builder` on records of four or more components, `package-info`, no new logging, no Mockito or Hamcrest, no AAA comments, assertion messages (approximate script), `pm-workflow` depends on `pm-core` alone with no pom edit, no compatibility shims, wait rows appended inside the leaving transaction by one writer.
- **Deviates:** private helpers return `@Nullable` (`WorkflowEngine.waitReasonOf`, `PlanProcessTree.callOf`, `prunedNode`, `leafJobId`, `PlanProcessLayout.nextEntered`, `blankToNull`, `PlanProcessStates.currentState`) where the rule is `Optional`; `PlanCounters.cappedOrUncapped` takes an `Optional` parameter; `PlanCountersTest`, `PlanProcessLayoutTest` and `WaitSlicesTest` contain no `Generators.` call (literal instants, ids and budgets; the contract literals were not separated); Javadoc `@param` mismatches in `JobProgress.of`, `ciWait`, `Ports` and `PlanTimeline.of`.

## Metrics and anomalies

- Tokens `unknown`; the lane model `deepseek-v4.1-flash/high`. Local gates on the merged head tree: pre-commit 21074 tests 690 s, coverage 434 s, `pm-core` integration 97 s, all green; one unrelated `JGitOperationsTrialMergeTest.deleteAgainstModify` flake in `pm-provider-git` (isolated and full reruns green).
- Sonar failed the first CI run (20 open issues, 79.5% new coverage) and was driven to 0 and 84.2%.
- CodeRabbit reviewed three times (17, 3 and 5 findings); the lane fixed 14 of the first and all later ones and answered eight with stated reasons (call-site and schema limits).
- The host locale needed `LC_ALL=C.UTF-8` for the pre-commit gate (a localized `AsciidocLinkChecker` ENAMETOOLONG).

## Routing and merge behavior

Merged through the queue (no manual merge). No branch cleanup is owed. The landing message carries no operator question.

## Reconciliation actions

- Row `PLAN-CL-23` transitioned to `shipped`, `pr` 1101, `landing` `landings/PLAN-CL-23.md`, `plan_marshall_plan_id` `rb-cl-23-plan-process-tree-and-events`; the pair archived.
- Placed in PLAN-CL-24 (now 7 deliverables): D6 stable timeline cursor (L3-1), D7 traceability and state-store schema for the CL-23 types (L2-1).
- Open Defects recorded in `epic.md`: L3-2 live `work.waits`, L3-3 call-site conflation, L1-3 the `820d9a5c` pin, L2-3 unwired production callers, the incomplete landing, and the unverified review numbers.
- Minors L3-4 to L3-10 and the gate rewrites stay in this record.
