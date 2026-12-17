envelope_version=1
sender_type=plan
sender_id=rb-cl-17-plan-holds
epic=pm-mcp-core-closure
kind=landing
created=2026-12-17T01:40:51Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-17-plan-holds
epic=pm-mcp-core-closure
pr=#1008
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high,muse-ember-1.1-free/max
effort=unknown
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## 1. Deliverables

All 8 deliverables are met. Test evidence is in the PR body's `## Test evidence` section.

- **D1 — hold record and closed kinds:** met; `HoldTest`; order `test-first`; failing at `ed51d715` (`maven-2026-12-15-220031.log`) and base `d9f4aa11` (`maven-2026-12-16-072503.log`); passed `8618c8985`.
- **D2 — stalled acts:** met; `HoldActsTest` + `WorkerRecyclingTest#operatorRecycleRunsOnce`; order `test-first`; failing at `ed51d715` (`maven-2026-12-15-220407.log`) and base `d9f4aa11`; passed `c2852c1b7`.
- **D3 — integrity acts:** met; `HoldActsTest` integrity cases including the wait row; order `test-first`; failing at `ed51d715` (`maven-2026-12-15-220900.log`) and base `d9f4aa11`; passed `5cd3e1e67`.
- **D4 — shared act surface and statements:** met; `HoldActsTest` cancel/audit/report + `HoldTest#eachKindOffersActsAndCancel` + widened-port tests; order `test-first`; failing at `ed51d715` (`maven-2026-12-15-221631.log`) and base `d9f4aa11`; passed `783a44331`.
- **D5 — raisers and cause list:** met; `IntegrityBreachRaiseTest` + raiser tests; order `test-first`; failing at `ed51d715` (`maven-2026-12-15-214707.log`) and base `5e1cef34` (`maven-2026-12-16-072706.log`); passed `f4137eac8`.
- **D6 — integrity gate fails closed (pause port paused per operator choice):** met; rewritten `StoredScopeIntegrityHoldTest.unreadableStatusIsHeld` and `StoredPlanPauseTest.unreadableStatusIsPaused` with missing-status controls; order `test-first`; failing at `ed51d715` (`maven-2026-12-16-070625.log`); passed `58126174e`.
- **D7 — consultation refuses held scope:** met; `ConsultationServiceTest` held open/answer/links + matched control and `TaskProtocolIntegrityHoldTest` inventory; order `test-first`; failing at `ed51d715` (`maven-2026-12-16-070854.log`); passed `04b7dff52`.
- **D8 — plan end proves pull-request choice, report and worker end; PlanWorkerEnding selection:** met; order `mutation-after`; mutations: `workers.end` removed (`maven-2026-12-16-071548.log`), report outcome loosened (`maven-2026-12-16-071622.log`), `protocol.endPlan` removed (`maven-2026-12-16-071738.log`), `ending` loosened (`maven-2026-12-16-072022.log`), `cancelling` loosened (`maven-2026-12-16-072207.log`); passed `87d20b594`.

Pushed-head test runs after review fixes include: 577 tests at `798ac56dc` (`maven-2026-12-17-005226.log`), 91 workflow/runtime guard tests at `9b370c6df` (`maven-2026-12-17-005755.log`), 39 runtime tests at `524dbfb70` (`maven-2026-12-17-011850.log`). CI at the merge head `524dbfb70` is green: Maven Build `build (25)`, `build (27)`, `gate`, `quarkus-alignment`; Integration Tests; SonarCloud Code Analysis; Dependency Review. `verify -Pcoverage` was not run locally (CI-gated; SonarCloud passed with the configured quality gate).

## 2. Personas and skills

- Persona: `implementer` for all deliverables; `persona-code-reviewer` for self-review rounds (4 rounds, 1 operator-approved extra round).
- Deliverable skills: `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing` (D1-D8 as named); `ref-asciidoc` for D4. No skills added for surface drift.

## 3. Hypotheses

- D1 hypothesis that the integrity kinds are `store_tampered`, `enrolment_tampered`, and `git_metadata_changed`: confirmed (`state-catalogue/01-conventions-generic-conditions.adoc:234`, `:287`; `WorkflowStatus` now carries the list).
- D5 hypothesis that one `core.store` raise function can serve the raisers without a new port: confirmed for the store raiser and `JournalRollForwardStep`; enrolment and git raise callers enumerate plans in `pm-runtime`.
- D2 hypothesis that no `core.spi` step-now port existed and `RecycleCause` had no operator cause: confirmed; `ScopeStepNow` and `RecycleCause.OPERATOR_REQUEST` added.
- D8 path (b) was chosen: pull-request choice recorded in `planEnded` audit detail `pull_request`, no schema touch.

## 4. Findings

- Self-review rounds 1-4: all reported must-fix findings fixed in `68bc8e541`, `771d955bb`, `8f8ca6117`, `0d2e6883b`, `2a2e291fa` and later review-fix commits; self-review state remains `budget-exhausted` (no further review round was authorised). Carried minors: `recycle_worker` does not bind the generation id to the hold; `step_refused`/refused acts return before audit while a budget-refused recycle audits `failed`.
- CodeRabbit review on #1008 (`b51b83bec`): 35 findings (8 inline major threads, 3 architecture major, 2 architecture minor, 6 nitpicks, 1 outside-diff, 15 additional). All 8 threads replied to and resolved; all body findings fixed or documented in `2489bf345` and the follow-up commits. Dispositions are in the progress file (`finding:` lines).
- CodeRabbit follow-ups: 4 new concerns fixed in `9b370c6df` (older-baseline git cause superseded on rebaseline; stalled cancel after integrity raise aborts under end lock; resolution guard shared across instances; `GitMetadataGuard` compare-and-write seam) and replied/resolved.
- Sonar: 25 code smells at the first head fixed in `246916ab2`; 17 new smells after review fixes fixed in `798ac56dc`; final read at `524dbfb70` is `confirmed` with 0 open issues and 0 hotspots; quality gate passed.
- CI scan guards: assertion-message and hand-written-double scan failures fixed in `93a74154d`, `798ac56dc`, `524dbfb70`.

## 5. Reviewers

- **coderabbit (required, quota-limited):** qualifying review at `b51b83bec` on 2026-12-16T23:21:42Z; `review_complete_after_handling=true`, so no re-trigger after later heads. Earlier quota history: refused at 10:31Z, 14:36Z, 16:08Z, 17:49Z, 19:31Z; waited 90-minute windows with `ci pr wait-for-comments`; then reviewed after retry 4. All findings handled; final `review-gate` at `524dbfb70`: `unresolved_review_threads=0`, `review_body_findings_total=0`, `review_body_findings_handled=0`, `merge_allowed=true`, `reason=all_handled`.
- **sourcery (optional):** refused on its 150,000-character PR diff limit at 14:36Z and 14:37Z; optional and not gating.

## 6. Operator questions

- Question tool: "PLAN-CL-17 D6: how should an unreadable status read at the pause port?" options `Paused (fail-closed) (Recommended)`, `Running`, `refusal logged`; selected **Paused (fail-closed) (Recommended)**.
- Question tool: "Continue fixing another round?" options `Continue one more review round (Recommended)`, `Proceed to PR with open findings`, `Stop the run`; selected **Continue one more review round (Recommended)**.
- Free-text messages: asked whether a timer was running for the next review try; instructed "recreate pr and check again. on a quota issue use the 90 minutes sleep procedure" (PR #1008 recreated from the same branch; quota windows waited with `ci pr wait-for-comments`).

## 7. Rule check

- `guard: none on this harness (unenforced)`; guard log absent.
- `spec_source=ledger_worktree`; no `spec_differ`; executor-skew verdict `match` (executor 0.1.2266 / lane text 0.1.2266 at start; resolve later reported executor_version 0.1.2268).
- Self-reported deviations: one shell `sleep 1` call (not via the wait command) and shell `git mv`/`ls-tree` file operations were used; other shell reads/lists were also used where Grep/Glob were preferred. No dependency, plugin, or direct merge was added; every merge went through the merge queue.
- No new hand-written test double was added (the failing audit sink uses EasyMock); no assertion was weakened.

## 8. Build server

- Setup preflight: `down` (reason `unreachable`).
- Local build count: all local lane builds resolved `in_process_fallback` (reason `unreachable`), none `daemon_longpoll`; no degraded launch retries recorded. CI runs on GitHub Actions outside the local build server.

## 9. Residue

- Deferred to `plan-marshall-mcp`: assembly adapters/wiring for `ScopeStepNow`, `StalledWorkerEnd`, `CurrentHold`, `EnrolmentRebaseline`, `GitBaseline` (use `GitMetadataGuard.rebaseline(projectRoot, store, shown)`), `EnrolmentCheck` raiser, `ConsultationService` integrity port; endpoints, verbs and client rendering.
- Owed in-epic: acts of `condition`/`held`/`landing_failed`; derivation of `overdue` (`PLAN-CL-19`); `needs_operator` source (`PLAN-CL-24`).
- Accepted residuals: `recycle_worker` generation-id binding; refused-act audit asymmetry; failed release reports pending only in memory after a process restart; rollback compatibility documented in ADR `core-store/122` (old readers fail open on the list shape; resolve causes before rolling back a binary).
- `verify -Pcoverage` not run locally; CI/SonarCloud coverage gate passed.
