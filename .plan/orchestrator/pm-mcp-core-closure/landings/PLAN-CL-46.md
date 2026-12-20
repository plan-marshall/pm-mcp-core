# Landing Analysis: PLAN-CL-46 — Task envelope execution

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1125 (merged by the merge queue as a655157bb845492b7a14e3339881e70deffc3b40, 2026-12-20)

> Landing record for PLAN-CL-46, a runbook-lane run (sender `rb-cl-46-task-envelope-execution`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1125 merged; the merge is 46 files (6090 insertions, 177 deletions). `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (Open Defect of the lane).
- Harness `opencode`, model `deepseek-v4.1-flash/high`. `self-review:budget-exhausted` after round 3. `deliverables_done=5` of 6 (lane: D6 "not met as written"). Review and Sonar figures (18 CodeRabbit findings handled, 0 open Sonar issues, 14836 tests) are the lane's own, **not re-verified**. The "test-first at `820d9a5c`" claims cannot be verified by reading.
- The lane asked the operator nothing.

## Surface delta (declared 34, realized 46)

`expansion_detected`: 27 added, 15 declared paths not in the merge.

**Missing, none a gap except one minor:** `doc/implementation-watch/model-work.adoc` and `phase-workflows.adoc` (the spec deletes a watch item only where a named test covers it; the package file records "kept open"), both `doc/log-messages/*` (no `LogRecord` added), four specification files (read-only in the spec), `ReportSink.java` (landed by CL-20), `MetricsRow.java` (read-only), `task-record.schema.json` (read, not changed), `EnvelopePacker.java` ("reported as held"), the two ADR placeholders (realized under real numbers). **Gap (minor):** `unit-fixtures/defaults/execute.pmwf`: D2's "tests over a fixture entity unit" was not done; the machine is tested as a pure value, and the lane's message does not say so.

**Added (27):** ADRs `core-queue/014`, `core-store/135`, `workflow-envelope/004-006`, `workflow-question/004,005` (amended), `workflow-task/005` (amended) and `009`; developer guides; `QueueStore`, `MetricsStore`, `DeliveredAnswerCodec/Record`; `ResumeGate`; `EndedWork` (its `catch (RuntimeException)` narrowed to `StoreRefusal | UncheckedIOException | IllegalArgumentException`, a behaviour change the message names only as "conflict/fix", and a file the running PLAN-CL-98 also edits: expect a textual conflict); builder baselines.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 plan-task record and codec | shipped | `PlanTaskRecord.java:46-598`, `PlanTaskCodec.java:67-339`; unknown status refused (`:336-338`); a cycle, including a self-dependency, throws `task_dependency_cycle` |
| D2 envelope entity states and links | partial | state machine, links, `facts.task_id`, refusals in `EnvelopeEntity:285-453`; no fixture-unit test and no `execute.pmwf` edit (pure value only, owed-outside row 464) |
| D3 early ends and closed `yield_reason` | shipped | four reasons (`EnvelopeEntity:540-545`), one `ScopeTransaction` (`:521-533`); the off-track report is placed wrongly (L3-2) |
| D4 return evaluation | shipped | precedence `EnvelopeReturn:179-197`; `hand_back` after a lost task only when no work remains (the spec contradicts itself, L1-2) |
| D5 allocation and statements | shipped | `EnvelopeAllocator:104-156`; a task carrying an envelope id is skipped (`:124`); a cycle throws (`:199`); `EnvelopePacker` unchanged |
| D6 durable delivered answer, task-keyed carried answer, fail-closed gate | shipped, one fallback gap | sidecar and codec written in the deciding transaction, `resumable()` reads it, `restartSweep` sweeps orphans, `ResumeGate` fail-closed; the lane's "not met" is the test-evidence order clause only; the fallback hand-off is L3-1 |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`), reading at `a655157bb`: no build, no test run, no write. The orchestrator **re-read** both majors at the merge commit.
- **Verdict:** layer 1 partial; layer 2 partial; layer 3 defects (2 major, 12 minor), **no blocker**: the new code is an unwired library (the callers are owed outside).

### Layer 1 — Specified

- **L1-1 (minor)** The spec says "five deliverables" and "D1 to D5" in a Done-when, and lists six.
- **L1-2 (minor)** D4 says `hand_back` follows "when no task can run"; `phase-workflows/03-q-gate-and-execute.adoc:224` says lost leads to `hand_back` unconditionally. The code follows D4.
- **L1-3 (minor)** D6(f) asks for a failing run id for a type that cannot compile at the base; a compile error is not a red run, so the lane could evidence only `ResumeGateTest.unknownFacts`. The clause cannot be met as written.

### Layer 2 — Implemented

See the table. The package file and the `doc/plans/README.adoc` row set the package to `done` and describe D6 as delivered while the same message reports it as not met.

### Layer 3 — Correct

- **L3-1 (major, D6) A refused resume hands the answer to a process-local map; a restart then loses it.** Re-read. On the fallback path the sidecar is deleted in the transaction (`TaskProtocol.java:369-390`, `deletes`) or at `:995` (`rememberNextAnswer`) after the answer is merged into `nextAnswers` (`:102`) and then `carriedAnswers` (`:105`, `:313-316`), both in memory. A restart before the successor of that scope, role and kind is offered loses the answer: the operator's D6(b) decision ("not kept in a process-local map that a restart empties") holds for the resume path only. The lane named this as inferred residue; it is confirmed. **Placed:** PLAN-CL-48 deliverable 4 (with the unguarded `StoreRefusal` of `rememberNextAnswer` at `:978`, `:1029`, `:1103`, `:1149` and `acknowledgeAnswer` `:926-958`).
- **L3-2 (major, D3) The off-track report is made before the caller can commit.** Re-read. `EnvelopeEntity.offTrack` (`:442-453`) calls `reportOffTrack` (`:448`) before `endEarly`; `ReportSink`'s Javadoc requires the report "after its own transaction committed and outside it". The caller cannot defer it (`endEarly` is private), so a refused commit leaves a report for an action that never took effect, and `restart` (no state change) reports on every call. **Placed:** PLAN-CL-48 deliverable 5.
- **L3-3 (minor)** `rememberNextAnswer` unguarded against `StoreRefusal`: a corrupt sidecar makes the public close methods throw after the queue commit (`RestartSweep` loses its result) (`TaskProtocol.java:287-307`, `:990`); folded into deliverable 4.
- **L3-4 (minor)** `stageEarlyEnd` (`EnvelopeEntity.java:521-533`) refuses an infeasible end and stages no infeasible task record; `submit` never records `completed`; moved-task `facts` are not persisted.
- **L3-5 (minor)** `liveAnswer` (`TaskProtocol.java:423-436`): a corrupt sidecar yields empty, so a suspended task is never offered, gated or swept; its Javadoc says otherwise.
- **L3-6 (minor)** No `resumeCurrent` reports `CONFIGURATION_CHANGED` (`:224-235`): fail-closed, misattributed.
- **L3-7 (minor)** `EnvelopeAllocator.java:146-155` numbers all segments at once while a yield moves tasks to M+1 (`EnvelopeEntity.nextEnvelopeId` `:273`): a caller that assigns every id collides after a yield. The spec means one envelope at a time.
- **L3-8 (minor)** The chain-tail fallback heuristic (`EnvelopeEntity.java:587-599`) ends the envelope wrongly when the deliverable's tail is in a later envelope; submitting the last task records no `yield_reason`, so the commit is detected only with `endedTaskId` (`EnvelopeEntity:296-298`, `EnvelopeReturn:200-210`).
- **L3-9 (minor)** `EnvelopeReturn.java:188-190`: a pending task behind a removed dependency falls to LOST with `handBack=true`; `ask(..., continues=true, answer!=null)` enters `awaiting_answer` with `ack` already offered (`EnvelopeEntity:332-333`).
- **L3-10 (minor)** The carried-answer match accepts any `TASK-\d{3,}|envelope-\d+` key for an envelope entity, compiling a regex per call (`TaskProtocol.java:328-339`, `:471-480`): not a defect today (one envelope task per scope, role and kind; the `kind` check holds).
- **L3-11 (minor)** `restartSweep` with unknown facts and no answer leaves the suspension unchanged (`:1240-1247`): as D6(d) lists it, but never expired without facts.

### Conformance

Deviates: R10 for the D6 clause the spec cannot satisfy, the package set `done` against a not-met report, `EndedWork` behaviour change outside the surface. Conforms: no dependency change, ADRs numbered uniquely (`core-store/135`, `core-queue/014`, `workflow-task/009`, `workflow-envelope/004-006`), no production caller wired.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`. Build server `down`; in-process builds only (pre-commit 236 s, coverage 153 s).

## Routing

Both majors went to staged PLAN-CL-48 (same `TaskProtocol`/envelope location; 3 to 5 deliverables, at the cap): L3-1 as deliverable 4, L3-2 as deliverable 5. CL-48 still waits on CL-47. Minors stay in this record.
