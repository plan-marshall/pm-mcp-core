# PLAN-CL-14 landing — plan activity, pause and start

PR #895, merge commit `f797d85852cba966f0b9a6ba3c72563595576522` (2026-12-14). Review gate: 0 unresolved threads,
0 body findings, `merge_allowed: true`. Lane plan id: `rb-cl-14-plan-activity-pause-and-start`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read F1, F2, F3, F4 and F5 at the merge
commit. Build and mutation evidence of the landing message was not re-run.

## Verdict

Not clean: five majors against deliverables reported met, no blocker. Placed in PLAN-CL-17 (deliverables 6 and 7) and
PLAN-CL-16 (deliverable 5).

## Surface

52 files, +4431/-96. Declared and touched 26; declared and untouched 2 (`PlanPause.java`, `StoredPlanPause` was added
beside it; `TaskProtocolOfferTest`, the offer clause went into the new `StoredPlanPauseTest`). One declared name differs
(`TaskProtocolIntegrityHeldTest` became `TaskProtocolIntegrityHoldTest`). About 24 undeclared touches, all justified:
new `PlanActRefusal`, `ScopeIntegrityHold`, `StoredScopeIntegrityHold`; new tests; positional-constructor fixes after
`WorkflowStatus` grew; ADRs workflow-task/006 and 007, runtime-start/015; `implementation-watch/workflow-dsl.adoc`. One
real widening: `ScopeTransaction.Step`, `StepHook` and `open(..., hook)` became public for a test seam (disclosed, R19).

## Majors (placed)

- **F1 (verified), PLAN-CL-17 D6:** the integrity gate fails open. `StoredScopeIntegrityHold.condition` catches
  `StoreRefusal | UncheckedIOException` and answers empty (`:84`), so a damaged or tampered status document means "not
  held"; `unreadableStatusIsNotHeld` (`StoredScopeIntegrityHoldTest.java:216-227`) pins it. `StoredPlanPause.java:75`
  does the same for the pause. One operator decision at the outline: an unreadable status reads as paused
  (recommended).
- **F5 (verified), PLAN-CL-17 D7:** `ConsultationService.open` never asks `ScopeIntegrityHold`, so a held scope can
  still set a task `CONSULTING` (the landing names it as residue 4 and still reports deliverable 5 as met); the
  inventory test lists `TaskProtocol` only.
- **F2 + F3 + F4 (verified), PLAN-CL-16 D5:** the `now` pause act discards the worker-end port's `EndResult.Refused`
  and returns `Done` (`PlanActivityActs.java:141-144`, no test returns `Refused`); it withdraws tasks, ends workers and
  cancels every non-settled job of the plan (`PlanWorkerEnding.cancelling`) without reading the state, while the engine
  lets the merge section drain (`WorkflowEngine.java:845,854`), so a merge-sync job is cancelled mid-flight; and the
  merge section is `startsWith("finalize.merge")` (`:203,899-900`), which also matches the waiting states
  `merge-evidence-wait`, `merge-queue-wait`, `merge-queue-exit`, `merge-refused`, `merge-lease-interrupted`.

## Minors (kept in this record only)

- F6: the integrity check sits in `TaskProtocol.onLeasedTask` before the lease check (`:937`), so a caller without a
  lease gets `integrity_held` rather than `job_scope_mismatch`, and server-side `report` (`worker_lost`) and `fallback`
  are blocked on a held scope; the ADR names the order, not that effect (stated in PLAN-CL-17 D7).
- F7: `PlanWorkerEnding.ending` and `.cancelling` hold the real selection and have no test (placed with PLAN-CL-16 D5).
- F8: a concurrent `start` between commit and withdrawal makes `pausePlan`, `workers.end` and `jobs.cancel` hit a
  running plan and cancel the job the start re-entered; a crash after the commit leaves a PAUSED record with leased
  tasks and no retry.
- F9: each candidate task of `TaskProtocol.select` costs one or two status reads inside the queue transaction, about
  2N reads per `wait` poll with N queued tasks.
- F10: an `after_task` or `after_phase` pause on a plan with nothing running stays `pausing` until some later advance
  (the assembly's advance, unverified).
- F11 (cosmetic): `TaskProtocol.answer` delivers answers on a held scope; the catalogue says an operator wait cannot be
  answered until the hold is released.

Callers: no other pm-core, pm-workflow or pm-runtime code switches on `TaskRefusal` or the `WorkflowStatus`
constructor.
