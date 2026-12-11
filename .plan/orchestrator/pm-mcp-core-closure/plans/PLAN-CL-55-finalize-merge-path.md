# PLAN-CL-55: The merge path: the cross-plan merge mutex, the sync decision, the refusal routing, the gate entry and the stall-watched waits

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
package: finalize-pipeline-and-merge (Task 3)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R14: `core.store` change; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-finalize.adoc`, `pm-core/doc/developer/core-store.adoc` and `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc`; ADR directories `pm-workflow/doc/adr/workflow-finalize/`, `pm-core/doc/adr/core-store/` and `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/` (next free number at outline time, R11).
- R12 log message holder: `WorkflowLogMessages`, `CoreLogMessages` or the git provider's holder, next free identifier of its level, and `doc/LogMessages.adoc` [append]; a record only where a deliverable needs one.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

`default:branch-cleanup` at order 70 serialises the plans of one repository through a merge mutex, syncs only when required, observes the pull request before it merges and routes every refusal of the provider to a state. At `820d9a5c` the retry counters of that path exist and nothing else does: no mutex, no sync probe, no routing, no gate entry. This plan builds the decisions of the merge path as pure, tested logic over the git and CI operations the contract plans provide: the mutex with its FIFO admission queue, the branch-sync-state probe with the lease push after a foreign head and the sync decision, the routing of a refusal and the choice of the dispatch with their budgets, the gate entry with the adoption of a pull request, the opening and observing writer of the CI and analysis waits' record with their wait slices, and the stall deadline of the merge-queue landing wait. It builds no barrier (`PLAN-CL-56`), no CI operation and no unit text.

## Provenance

- `finalize-pipeline-and-merge` Task 3 (the merge path as its chain of states, with the cross-plan merge mutex): cut into five deliverables.
  - The mutex and its FIFO queue: deliverable 1.
  - `git.branch-sync-state`, the explicit lease after an integrated foreign head and the `merge.sync-base` decision: deliverable 2.
  - `merge.route-refusal`, `merge.dispatch` and the server-rule retry budget: deliverable 3.
  - `merge.gate-entry`, `finalize.adopt-pr` and the merged case of `finalize.open-pr`: deliverable 4.
  - The stall-watched CI and analysis waits: deliverable 5 builds the writer of their record, opening it on entry into the wait and observing it after (F-1; C-7), their wait slices `ci`, `merge_queue` and `provider_rate_limit` through `PLAN-CL-23`'s wait-slice seam (D-6, D-7), and the merge-queue landing wait's stall deadline.
- Its part on the barrier (item 5) and the ADR number at landing: `PLAN-CL-56`; the waits' record is `PLAN-CL-18`'s, and the detection of a stall, the hold `overdue` and `PM-WATCH-LIFE-2` are `PLAN-CL-19`'s.
- Owed outside: the states and routes of `finalize.merge-*` as unit text, the adapters of the CI operations, the daemon's wiring of the mutex file and its plan-liveness read: `plan-marshall-mcp`; the provider operations `ci.pr-observe`, `ci.merge`, `ci.enqueue`, the refusal class and `ci.checks`: `PLAN-PV-02`, `PLAN-PV-03`, `PLAN-PV-04`.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The cross-plan merge mutex and its FIFO admission queue (tests first, R10, R14).** (a) Verify first: read Phase Workflows § Cross-Plan Merge Mutex & FIFO Admission Queue, `LockKey.mergeQueue`, `LeaseStore`, `LeaseRecord`, `JournalScope`, `RuntimeDrain` (merge-queue leases stay in place), `PM-WATCH-PHASE-44`, `-45`, `-78`, `-83` and `plan-marshall:manage-locks` as the model of the semantics (read only); say in the note which of the machine stores this repository already has and that no `MergeMutexManager` exists. (b) `MergeMutex` over the machine-store `state/merge-queue.json` under `locks/merge.lock`: enqueue in FIFO order, acquire the holder slot, release the slot while an asynchronous wait is open and keep the queue position, a lease whose plan is no longer live is reclaimed, every update a short transaction; the lease's interruption outcomes record the job outcome and the FIFO position. (c) The tests: two plans admitted in FIFO order, a release that keeps the position, a dead holder reclaimed, a concurrent update not lost; each failing at `820d9a5c` (no class), with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The branch-sync-state probe, the explicit lease and the sync decision (tests first, R10).** (a) Verify first: read State Catalogue § `git.check-branch-parity`, `git.push-with-lease`, `git.sync-required`, Workflow DSL § Six-Stage Execution Contract (Stage 6), `GitOperations.push` and `PushInput.expectedRemoteHead`, `SubWorkflowInvariants` and `FinalizeInvariants` (which name the primitives), `PM-WATCH-PHASE-18` and `-74`, and Phase Workflows § Merge Path item 3. (b) The probe `git.branch-sync-state` with its closed state list (`synced`, `ahead`, `behind`, `diverged`, `never_pushed`, `remote_absent_unverified`, `remote_absent_landed`, as the specification lists them), the push decision (`first_push`, `rewritten_by_rebase`, `refire`, `sync_required`, `synced`, `landed`, `push_state_unknown`), the lease the push takes (the last recorded push, or the remote head a server rebase integrated, never the remote-tracking ref), and `merge.sync-base`: rebase after a `behind` refusal, after a base change to a path of the realized footprint, after a followed base that is no ancestor of `HEAD` and after `baseline_cleared`; push without a rebase when the local `HEAD` differs from the last recorded push or the remote head; `foreign_head` on a remote head the plan has not pushed; `not_required` otherwise. (c) The tests: one case per state of the probe, the lease after an integrated foreign head, each decision of the sync with the control of a `checks_failed` refusal on a branch the provider does not report behind and whose footprint the base did not change ending `not_required`; each failing at `820d9a5c`, with a failing run id. The probe `GitBranchSyncStatePrimitive` calls the merge-base operation of `PLAN-PV-01` in `GitOperations`, so that plan's landing holds this plan's emit; the changed paths between refs come from `PLAN-PV-09` D2 (`git.diff`) and enter the sync decision as a value, their adapter reported as owed until that plan has landed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The routing of a refusal and the choice of the dispatch (tests first, R10).** (a) Verify first: read State Catalogue § `finalize.merge-refused` and `finalize.merge-dispatch`, Timeouts § Server-Rule Retry Budget, `RetryCounters.RetryRule` (`merge_refused_re_enter`, `merge_head_moved`, `merge_barrier_indeterminate`), the closed refusal class of `ci-contract-finalize-operations`, `PLAN-CL-54`'s `CompositeWaitEvaluator` (its outcome `all_green`) and the findings ledger of `PLAN-CL-51` (say in the note whether it has landed). (b) `merge.route-refusal` routes every class of the closed refusal class (`conflict`, `behind`, `queue_required`, `checks_pending`, `checks_failed`, `review_required`, `blocked`, `draft`, `method_not_allowed`, `closed`, `merged`, `unknown`) to its state; `merge.dispatch` chooses `ci.enqueue` when `ci.pr-observe` reports `merge_queue_required: true` or the last dispatch was refused `queue_required`, else `ci.merge`; the first `checks_pending` refusal at a `HEAD` is free and routes to `finalize.merge-evidence-wait` with the lease released, a repeat after `all_green` (the outcome of `PLAN-CL-54`'s `CompositeWaitEvaluator` for that `HEAD`, read as the routing's input) charges `merge_refused_re_enter`, and a repeat that finds the budget spent hands the plan back with the gap `cause: provider_refused` naming the checks the provider called pending; `checks_failed` keeps its route, and one whose red check carried only a non-blocking finding routes `ci_failed` and makes the finding blocking through a findings-write port this plan declares (the caller wires `PLAN-CL-51`'s ledger; EasyMock in the tests; edge policy G4, no edge); a moved head charges `merge_head_moved`; the four hand-back forms and the `returned` end. (c) The tests: every class routed, `queue_required` dispatched again as `ci.enqueue`, the budgets charged and spent as stated (a repeated `checks_pending` after an `all_green` outcome of the evaluator charged), the non-blocking finding of a red check written blocking through the port; each failing at `820d9a5c`, with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The gate entry, the adoption of a pull request and the merged case of `finalize.open-pr` (tests first, R10).** (a) Verify first: read Phase Workflows § Merge Path item 1, State Catalogue § `finalize.merge-gate`, `finalize.adopt-pr` and `finalize.open-pr`, `PlanOverrides` (the base branch and its server channel: "no code writes them yet"), `WorkflowStatus` (`main_sha`) and the decision-log writer of `PLAN-CL-32` (reached through a port, G4). (b) `merge.gate-entry` observes every plan's recorded pull request through `ci.pr-observe`, follows a retargeted base as `finalize.adopt-pr` does and routes `closed` (`pr_closed`), `merged` with the plan's `HEAD` (`pr_merged`), `pr_merged_unlanded` and an observation that cannot be made, which decides neither; `finalize.adopt-pr` puts the worktree on the pull request's head, reads the base with the head, writes a retargeted base as the plan's `base_branch` in the adoption's transaction with a decision-log record naming both bases and re-stamps `main_sha`; `finalize.open-pr` observing a merged pull request routes to `finalize.merge-gate`. (c) The tests: the routes of each observation, a retargeted pull request giving the plan the observed base and a stamped `main_sha`, the control of an unchanged base leaving `overrides.json` as the start wrote it; the decision-log record naming both bases written through the port to `PLAN-CL-32`'s writer (EasyMock); each failing at `820d9a5c`, with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The writer of the CI-wait record, the waits' slices and the merge-queue landing wait's stall deadline (tests first, R10) and the statements.** (a) Verify first: read Timeouts § Bounds of Awaiting Primitives (the row of these constituents), § CI Wait, § `Retry-After` Cap and § Merge-Queue Landing Wait, the CI-wait record of `PLAN-CL-18` (a typed top-level status member keyed by the wait's state id), `AwaitingBounds`, `PLAN-AR-05` deliverable 4 (the seeded CI wait budget: the learned figure, else the operator budget, else `3600`; say in the note whether it has landed), Job Runtime § Wait Attribution (`job-runtime/01-pipeline-and-subprocesses.adoc:164-177`: `ci`, `merge_queue`, `provider_rate_limit`), `PLAN-CL-23` deliverable 5's wait-slice writer seam (say in the note whether it has landed), and, read only, the stall detection and hold `overdue` of `PLAN-CL-19` and `PM-WATCH-LIFE-2` (both `PLAN-CL-19`'s). (b) `CiWaitObservation` (name at outline) is the writer of `PLAN-CL-18`'s record: on the entry into a CI or analysis wait it opens the record with the instant the wait began and the expected duration, taken as a value from `PLAN-AR-05` deliverable 4's seeded figure (which this plan does not compute); after that it writes each observed change of the head's check runs (of the provider's analysis for the analysis wait) as the record's last observed change, and a stated `Retry-After` as a deferral honoured up to the cap `3600`; the CI and analysis waits keep no deadline and their route unchanged. Through a port this plan declares onto `PLAN-CL-23`'s wait-slice writer seam (edge policy G4; EasyMock in the tests; the caller wires the seam), the CI and analysis waits open and close a slice of reason `ci`, the merge-queue landing wait one of reason `merge_queue`, and the time a `Retry-After` or a rate-limit reset defers the next observation of these waits one of reason `provider_rate_limit` (this plan owns that reason's slices, D-7). The stall detection over the record, the hold `overdue` and `PM-WATCH-LIFE-2` stay `PLAN-CL-19`'s, which reads what this writer records. The merge-queue landing wait keeps its stall-based deadline and enters `finalize.merge-queue-exit` on `timed_out`. (c) The tests: the record opened on entry with the beginning and the expected duration handed in; an observed change of the runs written as the last observed change and an unchanged observation leaving it as it was; a `Retry-After` recorded as a deferral and one above the cap deferred `3600`; the slices `ci` and `merge_queue` opened on entry and closed on leaving, and a deferral recorded as a `provider_rate_limit` slice, each through the port; the wait keeping its route and no deadline throughout; a merge-queue landing wait past its stall deadline entering `finalize.merge-queue-exit`, with the control of one that changes within the deadline and stays; each failing at `820d9a5c`, with a failing run id. `workflow-finalize.adoc`, `core-store.adoc`, the ADRs, `doc/Traceability.adoc` and `doc/plans/finalize-pipeline-and-merge.adoc` state what is built; `PM-WATCH-LIFE-2` is not this plan's to rewrite.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D5: each behaviour of the Deliverables' part (c) is shown by a test that fails at `820d9a5c` with a failing run id; a row the code already holds is reported as held.
- Watch: the items anchored to the sections Task 3 names (`PM-WATCH-PHASE-18`, `-44`, `-45`, `-74`, `-78`, `-83`) are each deleted where a named test covers the guard, kept or rewritten to the remainder; `PM-WATCH-PHASE-79` is `PLAN-CL-54`'s and `-80` is `PLAN-CL-56`'s (F-9); `PM-WATCH-DSL-47` and `-48` (Stages 1, 3 and 4 of `git.commit_and_push`) are not this plan's (F-12).
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the states and routes as unit text, the CI adapters, the mutex wiring, the wiring of the findings-write and wait-slice ports and the seeded figure's adapter are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the barrier and the waivers (`PLAN-CL-56`), the sanity check and its re-run (`PLAN-CL-57`), the CI contract operations and the git contract operations (`PLAN-PV-01` to `-04`), the review-bot rate-window claims (a separate lease of the same family, `PLAN-CL-51` deliverable 5's, J3), the landing variants' own states, the stall detection over the CI-wait record, the hold `overdue` and `PM-WATCH-LIFE-2` (`PLAN-CL-19`).
- Owed outside: see Provenance (`plan-marshall-mcp`).
- Operator decisions still owed (R07): none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Dependency rules hold: `pm-workflow` relies on `pm-core` alone, no JGit and no `cui-http`; the probe is in `pm-provider-git`. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

- Operator (2026-12-11, grilling pass 2, H1): a wait on a sibling epic's plan holds the emit only where this plan's own code calls the operation or compiles against a type that plan builds. `PLAN-PV-01`'s merge-base holds it (`GitBranchSyncStatePrimitive` calls it); the changed paths between refs (`PLAN-PV-09` D2, `git.diff`), `ci.pr-observe` (`PLAN-PV-02`) and `ci.merge`, `ci.enqueue` and the refusal class (`PLAN-PV-03`) enter as values or through ports tested with EasyMock and do not hold it.
- Orchestrator (2026-12-11, grilling pass 2): the wait for the changed paths between refs re-points from `PLAN-PV-01` to `PLAN-PV-09` D2 (`git.diff`); `PLAN-PV-01` keeps the merge-base. Deliverable 4 reaches `PLAN-CL-32`'s writer through a port (G4), so `PLAN-CL-32` is no prerequisite of this plan.

- Orchestrator (2026-12-11, grilling pass 3, F-1, ~85 %): Deliverable 5 is cut to the observing writer of `PLAN-CL-18`'s CI-wait record (the last observed change, the deferral up to the cap), the route unchanged, and the merge-queue landing wait's stall deadline entering `finalize.merge-queue-exit`. The stall detection and `PM-WATCH-LIFE-2` stay `PLAN-CL-19`'s; this plan no longer rewrites `PM-WATCH-LIFE-2`.

- Orchestrator (2026-12-11, grilling pass 3, follow-up of F-1, ~80 %): `PLAN-CL-19` is no longer a prerequisite: deliverable 5 writes `PLAN-CL-18`'s record, which `PLAN-CL-19` reads; nothing here calls `PLAN-CL-19`'s detection.
- Orchestrator (2026-12-11, grilling pass 4, C-7, ~75 %): deliverable 5 also opens `PLAN-CL-18`'s CI-wait record on the entry into the wait, taking the expected duration from `PLAN-AR-05` deliverable 4's seeded figure as a value (a wait outside the epic that does not hold the emit).
- Orchestrator (2026-12-11, grilling pass 4, D-6, ~75 %): deliverable 5 calls `PLAN-CL-23`'s wait-slice writer seam through a port this plan declares for the `ci` and `merge_queue` waits; no edge to `PLAN-CL-23`.
- Orchestrator (2026-12-11, grilling pass 4, D-7, ~70 %): the wait reason `provider_rate_limit` (a provider's `Retry-After` or reset deferring the next observation) is recorded by deliverable 5 through the same port.
- Orchestrator (2026-12-11, grilling pass 4, F-9, ~80 %): `PM-WATCH-PHASE-79` is `PLAN-CL-54`'s and `PM-WATCH-PHASE-80` is `PLAN-CL-56`'s; both leave this plan's watch list.
- Orchestrator (2026-12-11, grilling pass 4, F-11, ~75 %): deliverable 3 makes a non-blocking finding of a red check blocking through a findings-write port this plan declares (G4); no edge to `PLAN-CL-51`.
- Orchestrator (2026-12-11, grilling pass 4, F-12, ~75 %): `PM-WATCH-DSL-47` and `-48` (Stages 1, 3 and 4 of `git.commit_and_push`) leave this plan; `doc/implementation-watch/workflow-dsl.adoc` leaves the Expected Surface.
- Orchestrator (2026-12-11, grilling pass 4, F-13, ~85 %): `PLAN-PV-01` builds four operations (status, merge base, tree listing, blame); the probe's hypothesis counts four.
- Orchestrator (2026-12-11, grilling pass 4, F-14, ~75 %): the edge to `PLAN-CL-54` stays; its use is stated: deliverable 3 reads the outcome of `CompositeWaitEvaluator` (`all_green`).
- Orchestrator (2026-12-11, grilling pass 4, F-15, ~80 %): the unit's state evaluates `PLAN-CL-56`'s barrier under this plan's lease; no code of this plan calls the evaluator.
- Carry (2026-12-11, routing of the predecessor's open items, R48): the lease-refresh half of PM-WATCH-GEN-64 (the merge holder's lease and the task leases) is read and closed or reported in deliverable 1 (`LeaseStore`); CL-18 and CL-19 carry the re-check half.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: no `MergeMutex`, `branch-sync-state`, `merge.route-refusal`, `merge.dispatch`, `merge.gate-entry` or `adopt-pr` code exists in `pm-*/src` (`grep` finds only the invariants' mention of the push primitives, `SubWorkflowInvariants.java:50,69`, `FinalizeInvariants.java:44,97`); `LockKey.mergeQueue` names the lock (`LockKey.java:268-271`).
- OBSERVED: the push takes an expected remote head (`GitOperations.java:130`, `PushInput.expectedRemoteHead` `:372`).
- OBSERVED: the merge counters exist (`RetryCounters.java:54-61`: `merge_barrier_indeterminate`, `merge_head_moved`, `merge_refused_re_enter`).
- OBSERVED: `PlanOverrides` documents that the server's writes of the base ("`finalize.adopt-pr` ... the merge path's gate entry") have no code yet (`PlanOverrides.java:26-31`).
- OBSERVED: the CI operations, the refusal class and the CI-wait record are other plans' (`ci-contract-finalize-operations.adoc:15-20`; `PLAN-PV-02` to `-04`, `PLAN-CL-18`).
- HYPOTHESIS: the mutex and its queue belong in `pm-core` (`core.store`) beside `LeaseStore`, with the decision logic in `pm-workflow`; verify first, and record the placement in an ADR.
- HYPOTHESIS: the probe `git.branch-sync-state` is a primitive of `pm-provider-git` over `GitOperations` (a fetch, the refs and the ancestry) and needs the merge-base read of `PLAN-PV-01`; verify first, and if it needs an operation `GitOperations` lacks beyond that plan's four, the orchestrator is told.
- OBSERVED (2026-12-11 at `5e1cef34e`): `PM-WATCH-DSL-47` and `-48` are anchored to Stages 3, 1 and 4 of the Six-Stage Execution Contract (`workflow-dsl.adoc:772-793`), and no watch item is anchored to its Stage 6; the Wait Attribution mapping names `ci` for a CI wait, `merge_queue` for the merge-queue landing wait and `provider_rate_limit` for a provider's deferral of a `ci`, review-bot or merge-queue observation (`job-runtime/01-pipeline-and-subprocesses.adoc:167`, `:172`, `:175`).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/MergeMutex.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/MergeQueueCodec.java` (new)
- `pm-core/src/main/resources/de/planmarshall/core/store/merge-queue.schema.json` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/MergeMutexTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/GitBranchSyncStatePrimitive.java` (new)
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/GitBranchSyncStatePrimitiveTest.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/MergeSync.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/MergeRefusalRouting.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/MergeGateEntry.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/CiWaitObservation.java` (new, name at outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/FindingsWritePort.java` (new, name and placement at outline; deliverable 3, F-11)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/WaitSlicePort.java` (new, name and placement at outline; deliverable 5, D-6)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/MergeSyncTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/MergeRefusalRoutingTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/MergeGateEntryTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/CiWaitObservationTest.java` (new)
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc`
- `pm-workflow/doc/adr/workflow-finalize/NNN-the-merge-path-decides-over-observed-values.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-store/NNN-the-merge-mutex-is-a-machine-store.adoc` (new; number at outline, R11)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/finalize-pipeline-and-merge.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/06-finalize-re-entry-and-merge.adoc`, `doc/specification/state-catalogue/07-plan-finalize-merge-post-run.adoc`, `doc/specification/state-catalogue/05-git-commit-and-push.adoc`, `doc/specification/timeouts/01-job-budgets-and-waits.adoc`, `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-54, PLAN-CL-18
- Waits outside this epic: `PLAN-PV-01` (the merge-base, for deliverable 2): **holds the emit** (H1), because `GitBranchSyncStatePrimitive` in `pm-provider-git` calls that operation of `GitOperations`. `PLAN-PV-09` D2 (`git.diff`, the changed paths between refs, for deliverable 2), `PLAN-PV-02` (`ci.pr-observe` and the operation list, for deliverables 3 and 4) and `PLAN-PV-03` (`ci.merge`, `ci.enqueue` and the refusal class, for deliverable 3): do not hold the emit (H1); each enters as a value or through a port tested with EasyMock, and its adapter is reported as owed until that plan has landed. `PLAN-AR-05` deliverable 4 (the seeded CI wait budget, for deliverable 5): does not hold the emit (H1); its figure enters as a value when the record is opened.
- `PLAN-CL-54` is a prerequisite because deliverable 3 reads the outcome of its `CompositeWaitEvaluator` (`all_green`) to charge a repeated `checks_pending` (F-14).
- `PLAN-CL-51` (the findings ledger) takes the blocking write of deliverable 3 through a findings-write port this plan declares (EasyMock in the tests), with no edge (edge policy G4, F-11).
- `PLAN-CL-23` deliverable 5 (the wait-slice writer seam) takes the slices `ci`, `merge_queue` and `provider_rate_limit` of deliverable 5 through a port this plan declares (EasyMock in the tests), with no edge (edge policy G4, D-6, D-7).
- `PLAN-CL-32` (the decision-log writer) takes the base-retarget record of deliverable 4 through a port this plan declares (EasyMock in the tests; the caller wires CL-32's writer), with no hard edge (edge policy, Operator decision (2026-12-11, grilling G4): the plan only appends records through the writer's seam).
- `PLAN-CL-84` and `PLAN-CL-82` consume this plan's merge dispatch through ports (edge policy G4); neither has an edge to this plan.
- Sequencing: deliverable 1 first (the others call the lease); the unit's state `finalize.merge-barrier` evaluates `PLAN-CL-56`'s barrier under the lease of this plan's mutex (unit text, owed), and no code of this plan calls `PLAN-CL-56`'s evaluator (F-15); `PLAN-CL-58` is independent.
- Overlaps: `PLAN-CL-56` and `PLAN-CL-57` share `workflow-finalize.adoc`, `doc/plans/finalize-pipeline-and-merge.adoc` and the finalize package; `pm-provider-git` files with `PLAN-PV-01` and `PLAN-PV-09` (`GitOperations` there, a new primitive here). The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-55-finalize-merge-path.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
