envelope_version=1
sender_type=plan
sender_id=rb-cl-14-plan-activity-pause-and-start
epic=pm-mcp-core-closure
kind=landing
created=2026-12-14T00:40:30Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-14-plan-activity-pause-and-start
epic=pm-mcp-core-closure
pr=#895
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Guard: none on this harness (unenforced).

# PLAN-CL-14 — a plan's activity: pause, start and the points where a plan holds

Standing rules: **s2, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20**. Read at session start; the
plan parameters the spec names were used: the developer guides `core-store`, `core-spi`, `workflow-engine`, `workflow-task`
(and `runtime-start`), the ADR directories `core-store` and `workflow-engine` (and `workflow-task`, `runtime-start`).

Merged through the merge queue as **f797d85852cba966f0b9a6ba3c72563595576522** (PR #895, merge_group run 49185343480,
success). The branch, its worktree and the base-evidence worktree are removed; `switch-and-pull` moved the main checkout to
the merge commit.

## Deliverables

Per Done-when: verdict, test, order, and the failing run's commit and log.

1. **The pause record and the activity derived from it — met by form.** `PlanPauseRecord` + `WorkflowStatus.pause` +
   `activity()` + the codec's read/write at format version 1; the parity test's exclusion of `pause` removed
   (PLAN-CL-22 had landed, commit `378f42a3a`). Tests `PlanPauseRecordTest`, `PlanPauseCodecTest`, the codec and parity
   tests. **Order `mutation-after`**, and the spec's "fails at `d9f4aa11`" clause is **met by form**: at that sha the
   document is refused first on `undeclared field 'created_at'` (PLAN-CL-22's members were not typed there), so the base
   cannot reach `pause`. The substantive reds are the mutations of the committed fix `974c30c68` —
   `pm-core/maven-2026-12-13-085938.log` (codec's pause read skipped, 3 red) and `…-090024.log` (validations dropped, 11
   red). Commit `974c30c68`.
2. **The acts `pause` and `start` — met.** `PlanActivityActs`, `PlanActRefusal`, `WorkerEndPort` (`core.spi`),
   `PlanWorkerEnding` (`pm-runtime`), the audit factories, the `ScopeTransaction` hook seam. Tests
   `PlanActivityActsTest`, `PlanWorkerEndingTest`. **Order `mutation-after`** (the classes are new, so no `d9f4aa11` run
   can exist): `pm-workflow/maven-2026-12-13-093830.log` at `316b19202` (4 red), and the refusal and crash clauses at
   `e278d111`: `…-121009.log` (5 of 10 red) and `…-121042.log` (`crashBetweenWriteAndRename`). Commit `316b19202`.
3. **The three pause points — met.** `after_task`, `after_phase`, `now`; `reached_at` stamped by the reaching transition
   and clamped to the request's instant when the clock stands behind it. **Order `test-first`**:
   `pm-workflow/maven-2026-12-13-095013.log` at `316b19202` (6 of 10 red against the unchanged engine, the four matched
   controls green), mutation control `…-100203.log` at `04fb1025c`; 12 pause tests with 4 controls. Commit `04fb1025c`;
   the clock-step test and the merge-section fix are in `66639c67` and `c60163fb3`.
4. **What a paused plan keeps, and the restart — met.** `StoredPlanPause` (lock-free), `StalledScopeDetector.View.paused`
   derived from the record, the restart, the guides, ADR `core-store/104`, Traceability PM-WF-23, Task 1 removed from
   `doc/plans/plan-and-epic-control.adoc`, PM-WATCH-DSL-18's `Covered`/`Kept because`. **Order `test-first`** for the
   offer clause (`…-101018.log` at `04fb1025c`; `…-100958.log` and `…-101206.log` are compile-reds, reported as such) and
   **`mutation-after`** for the restart, stall and port clauses at `6a1c93f9b` (`…-121333.log`, `…-121409.log`,
   `…-121200.log`). Commit `6a1c93f9b`.
5. **The refusal `integrity_held` — met.** `TaskRefusal.INTEGRITY_HELD` after `GENERATION_FENCED`, the withheld offer,
   `ScopeIntegrityHold` + `StoredScopeIntegrityHold`, ADR `workflow-task/006`. **Order `mutation-after`**:
   `…-105809.log` at `6a1c93f9b` (11 of 27 red), `…-121504.log` (5 of 14 red) and `…-121530.log` (`fenceIsAnsweredFirst`)
   at `20d1beaba`; the inventory now names `agent_started` and a test holds it against the protocol's surface
   (`c60163fb3`). Commit `20d1beaba`.

**Build** — the spec's four clauses green at the merge head `2da70d017` (after `main` was merged in): quality gate
`maven-2026-12-14-000547.log` (15,349 tests), coverage `…-001221.log`, `verify -Pintegration-tests -pl pm-core -am`
`…-001637.log` (21), `-pl pm-runtime -am` `…-001807.log` (44). CI green on the head (all 20 checks, SonarCloud success).
The full `verify` exceeds 1,500 s on this host; the per-module split the spec names is the gate. Per-head test runs:
`…-113514.log`, `…-114759.log`, `…-122255.log`, `…-124154.log`, `…-125154.log`, `…-131634.log`, `…-234541.log`,
`…-000547.log` (every pushed head).

**Sonar** — the read at the merge head is a measured `0` (no open new-code issue, no hotspot); the quality gate is `ok`,
87.2 % coverage on new code, 0 % duplication. The first read found 13 issues (S5778 ×5, S6213 ×4, S7467 ×2, S1192 ×1);
all are fixed in `55ec36cac`, and the 79.6 % new-code coverage that failed the gate was raised in `5bc21e1d5`.

## Personas and skills

- Personas applied: `persona-implementer` for D1–D5's production code and their tests, `persona-module-tester` for the
  test authoring, `persona-documenter` for the guides, ADRs, Traceability and the watch item, and `persona-code-reviewer`
  for every self-review round and every PR finding.
- Skills per deliverable: D1, D2, D5 — `java-core`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`; D3 —
  `java-core`, `java-null-safety`, `junit-core`, `cui-testing`; D4 — `java-core`, `junit-core`, `cui-testing`,
  `ref-asciidoc`, `javadoc`. All read before their deliverable. No skill was added for surface drift; the surface matches
  the spec except the entries named under Residue.

## Hypotheses

- "The integrity port of deliverable 5 reads the stored `pending_condition` the same way deliverable 4's implementation
  reads `pause`, so one lock-free status read serves both" — **confirmed**:
  `StoredScopeIntegrityHold.condition` uses `WorkflowStatusStore.read()` (the same lock-free snapshot) and
  `WorkflowStatus::condition`, beside `StoredPlanPause.isPaused` (`StoredPlanPause.java:69-77`).
- The spec's other claims are `OBSERVED` and were re-read at the head; `PLAN-CL-22`'s landing (`378f42a3a`) is the one the
  spec says may have moved the parity exclusion, and it had.

## Findings

- **Self-review, round 1** (14 open): the clock-step hold (`66639c67`), the act's schema before its activity, the stale
  Traceability sentence, the guide's test name, the assertion message, the R06 README revert, the watch item
  (`e278d111`); the evidence gaps were closed by mutation runs at the committed fixes (see the Deliverables); the
  duplicated worker-end loop and the withdrawal's placement were answered as dispositions.
- **Self-review, round 2** (9 open): the plan-only rule's attribution, the ADR for where the acts live, the schema-order
  test, the README invariant (`1b5e59f23`); the ledger's "met by form", the commits per run and D4's two orders were
  corrected in the progress file.
- **Self-review, round 3** (4 open): the ledger's rewrite sentence and the ADR's cancel-mapping owner, a grammar slip and
  a miscount (`7adf5663b`); the operator authorised one verification round, which reported **0 open**.
- **CodeRabbit, 8 inline findings + 1 outside the diff**: fixed — the merge exception limited to a `now` pause, `finish()`
  for a hold that ran transitions, the journal recovery before each act, the start clearing the bindings an immediate
  pause cancelled, the derived link inventory (`c60163fb3`); answered with a reason — the worker selection by worktree
  association (F1), the retry of an unfinished withdrawal (F5), the concurrent-start window (F6), and the consultation
  path that bypasses the hold (outside the diff). All 8 threads are resolved.
- **Sonar**: 13 findings fixed (`55ec36cac`), the new-code coverage raised (`5bc21e1d5`).

## Reviewers

- **coderabbit** (required, `quota_limited`, `review_complete_after_handling`): one qualifying review on record, at
  `5bc21e1` — its summary carries `final_review_risk_coverage{kind=reviewed, coveredCommitId=5bc21e1…}`, and its formal
  review (COMMENTED, 23:38:10Z) is the review the done-exemption credits at any later head. Its 8 inline findings are all
  disposed. Triggers: 13:31Z (refused on quota), 15:03Z (refused), 16:35Z the escalated `@coderabbitai full review`
  (refused), 18:06Z (refused), 19:35Z (refused), 21:06Z (refused), 23:16Z (accepted — the review followed). Each retry
  waited the policy's 90 minutes; the reviewer's own notice named shorter windows (40, 12, 50, 26, 58, 48 minutes) and was
  never taken as the wait.
- **sourcery** (optional): refused — "your pull request is larger than the review limit of 150,000 diff characters"; a
  per-PR size limit with no reset, so no retry.

## Operator questions

1. "Self-review has reached its 3-round limit … how should I proceed?" — options {run one verification round, proceed with
   budget-exhausted}; selected **"Run one verification round"**. It reported 0 open findings.
2. "The required reviewer CodeRabbit has refused every trigger on quota for ~8 hours … how should I proceed?" — options
   {keep retrying coderabbit, close and reopen the PR, stop with the PR open}; selected **"Keep retrying CodeRabbit"**.
   The next trigger (23:16Z) was accepted.

No free-text operator messages. No question-tool call was interrupted.

## Rule check

- `guard: none on this harness (unenforced)` — nothing was enforced by a tool-call guard, so no guard-log line is claimed.
  The run's own count is reported instead: every build went through `plan-marshall:build-maven:maven` (mechanism
  `in_process_fallback` each time, read from the client's `[BUILD-SERVER] resolved build` line), every CI action and PR
  write through `plan-marshall:tools-integration-ci:ci`, every Sonar read and dismissal path through the Sonar provider
  verbs, and every script through the executor notation.
- **Rule breaks of my own**: two shell calls piped the `ci pr comments` output through `head`/`tail` (the Shell rule
  forbids pipes; the second read of the same data used the plain command), and one read used `cat` on a scan-violation
  report file (the Files rule). Both are the run's, recorded here as it says.
- **Spec read**: `spec_source: ledger_worktree` (the `_orchestrator` copy), no `spec_differ` marker at either resolve.
- **executor-skew**: `match` — executor 0.1.2266, lane text 0.1.2266 at session start. The landing-time `resolve` reports
  `executor_version: 0.1.2268`, the executor the worktree seam wrote; the skew verdict is the one the run read.
- **Restarts, killed sub-agents, re-dispatches**: no server restart, no killed sub-agent. Four self-review dispatches (three
  fix rounds and the operator-authorised verification round) and the `executor`-skew/resolve re-runs at landing.

## Build server

- Setup preflight: `down` (unreachable). Every build of the run resolved `in_process_fallback` with the reason
  `unreachable`; none was degraded for an absent worktree executor and none needed a launch-fault retry.
- Builds by mechanism: `in_process_fallback: 26`, `daemon_longpoll: 0` (two of the 26 are the pre-merge and final quality
  gates; the targeted test runs are counted with them).
- No `killed` job.
- `runtime_stamp_reason` was not carried; `plugin_version` is `unknown` because the platform-runtime seam answers no
  version on this harness.

## Residue

1. **A project-checkout reader leased a plan task is not ended by a pause at once** (CodeRabbit, major). The port carries
   a plan id; the association task → generation is what it needs. Widening it is the port's next extension (the pattern
   `PLAN-CL-09` follows) and needs its ADR. Answered on the thread; a follow-up plan is the carrier.
2. **An unfinished withdrawal is not retried without clearing the pause** (CodeRabbit, major). The retry path is `start`
   then a new pause at once; a durable owed-effects record is the follow-up.
3. **A concurrent `start` can clear the pause before the withdrawal runs** (CodeRabbit, major). The window is the one
   transaction; closing it needs the pause's `requested_at` checked inside the queue transaction, which the port pair does
   not carry. The tasks return to `QUEUED`, so nothing is lost.
4. **The consultation path bypasses the hold** (CodeRabbit, outside the diff): `ConsultationService` can still change a
   held task to `CONSULTING`. The `consult` package is outside this plan's surface; the finding belongs to the
   consultation work and to the hold's raisers (`PLAN-CL-17`).
5. **`PlanWorkerEnding`'s two factories have no test of their own**: `ending` and `cancelling` (20 of the file's 31 new
   lines) are exercised only through the port's mapping test and the supervisor's own suite. Not claimed as covered.
6. **The spec's Expected Surface names an existing package as a directory** (`pm-runtime/.../worker/`, contrary to R19).
   Reported, not changed.
7. **Public surface widened for a test seam** (R19): `ScopeTransaction.Step`, `StepHook`,
   `open(lock, scope, auditSink, clock, hook)`. Named in the PR body as owed.
8. `AuditEventTest` was declared in the Expected Surface and is touched after all: its pause and start records are asserted
   there (`5bc21e1d5`), which the new-code coverage needed.
