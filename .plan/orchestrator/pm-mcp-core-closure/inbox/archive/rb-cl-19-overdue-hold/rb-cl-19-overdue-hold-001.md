envelope_version=1
sender_type=plan
sender_id=rb-cl-19-overdue-hold
epic=pm-mcp-core-closure
kind=landing
created=2026-12-18T04:50:19Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-19-overdue-hold
epic=pm-mcp-core-closure
pr=#1039
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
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

guard: none on this harness (unenforced)

# Landing report — PLAN-CL-19: the hold `overdue` of a stall-watched wait, its record and its acts

Merged PR #1039 (`feature/cl-19-overdue-hold`) into `main` through the merge queue; merge commit `bde9e5ff93814579fb0755064bdb62b919617c66`. Cleanup: the branch worktree was clean and removed with `git worktree remove` (no force), local and remote branch refs pruned, and the main checkout switched and pulled to the merge commit. `cleanup_owed=false`.

## Deliverables

Every Done-when is reported against the PR body's **Test evidence** section, which carries the per-Done-when order and log identifiers.

- **Re-read first at the head of `main`** — met. Base `d9f4aa11`; later landers `PLAN-CL-08` (`f475d8519`), `PLAN-CL-17` (`46c5c5340`), `PLAN-CL-18` (`e865dfca9`) confirmed in `origin/main`. Order `none`; commit `00b2278e6` (base read at start; branch rebased on landed prerequisites through the base branch; final merge with `origin/main` `9199b4ea7` in `b2b70bd77`).
- **D1: record `plan_overdue` and the two keys** — met. Tests `AuditEventTest.planOverdue`, `planOverdueWithoutIds`, `planOverdueRefusesMissingValues`; `OverdueWaitDetectorTest.Limits.overdueFactorReadFromResource`, `longWaitFactorReadFromResource`, `missingFactorKeyFailsLoad`, `nonNumericFactorValueFailsLoad`, `factorConstantsFollowLoadedResource`, `stalledThresholdBlockStaysByteIdentical`. Order `test-first`; failing run at `d9f4aa11`, `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-17-142502.log` (and per-deliverable red run `08c060bb6`, `.../pm-core/maven-2026-12-17-134106.log`). Commit `59f898de5`.
- **D2: detection cases (a)–(i), `NeedsOperatorSource`, stall tests untouched** — met. Tests `OverdueWaitDetectorTest` (`Thresholds`, `Exclusions`, `Episodes`, `NeedsOperator`, `Limits`, plus post-review `overflowExpectedDurationNeverThrows` and `differentWaitStartsNewEpisode`); `StalledScopeDetectorTest` and `StalledScopeDetectorRecordsTest` untouched and green. Order `test-first`; failing run at `d9f4aa11`, `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-17-142607.log` (and per-deliverable red run `59f898de5`, `.../pm-runtime/maven-2026-12-17-134800.log`). Commit `75402a4b2` (fixes `ed893fbec`, `f74b7d972`, `00b2278e6`, `966eb8991`).
- **D3: scenarios against the real record, clock and `awaited`; prerequisite commits named** — met. Tests `OverdueWaitDetectorTest.Scenarios` (learned/operator/fallback duration, repeated `Retry-After`, changing check runs, matched control, sleep spans, no-change observation). Order `test-first` (passing scenarios; failing run at `59f898de5`, `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-17-135732.log`). Prerequisite commits read: **`PLAN-CL-18` `e865dfca9`** (`CiWaitRecord`, codec, schema) and **`PLAN-CL-17` `46c5c5340`** (`Hold`/`HoldKind`/`HoldActs`, the declared `overdue` kind and acts); `PLAN-CL-08` `f475d8519` confirmed landed for C-9 close. Commit `75402a4b2` code, docs `cb2a805f0`.
- **D4: acts over ports, Task 6 test, package close** — met. Tests `OverdueActsTest` (each act, confirmation refusal, cleared-hold `released`, port refusal, untouched route control, `refreshFailureAfterPerformKeepsSuccessAudit`), `HoldActsTest.overdueHoldDispatchesObserveNow`, `OperatorFlowsAreNotWorkflowStatesTest` (Task 6). Order `test-first`; failing run at `75402a4b2`, `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-17-140421.log`. Since `PLAN-CL-08` (`f475d8519`) landed, the row of `plan-and-epic-control` in `doc/plans/README.adoc` is `done` with no link, the package is dropped from dependency columns and `doc/plans/plan-and-epic-control.adoc` is deleted; the remaining acts stay specified in State Catalogue § Holds and Their Acts and owned by the plans named in its removed task. Commit `e424831fd` (gate rewrite `fb64f3410`, review fix `966eb8991`).
- **D5: integrity hold acts always answer** — met as written. Tests `HoldActsTest.acceptEditDeletedStoreRefuses`, `acceptEditStaleStoreRefused`, `acceptEditStaleEnrolmentRefused`, `acceptEditStoreRefusalAnswersRefusal`, `acceptEditUnreadableStoreRefusedUnreadable`, `unreadableStatusAnswersCancel`, `refusedActAuditedAsFailed`, `swallowedReleaseReportFailuresLogWarn`. Order `test-first`; failing run at `e424831fd`, `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-17-141503.log`; base compile-red run at `d9f4aa11`, `.../pm-core/maven-2026-12-17-142502.log`. Commit `0d9960654` (refactors `70b25e3b7`, `966eb8991`, `679a0732b`).
- **D6: CI-wait refusals and near-maximum instant** — met. Tests `CiWaitRecordTest.observedAtBeforeLastChangeRefused`, `subSecondExpectedDurationRefused`, `observedAtBeforeLastChangeRefusedThroughRead`, `fractionalExpectedDurationRefusedThroughRead`, `nearMaxRetryAfterDoesNotLeakDateTimeException`, `nearMaxObservedAtRefusedThroughRead`, `observeNearMaxDoesNotLeakDateTimeException`. Order `test-first` for the overflow refusal (failing run at `0d9960654`, `/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-17-141956.log`, 3 failures, `DateTimeException` leak) and `mutation-after` for the two pre-existing checks at `0fa06b5cc` (`.../pm-core/maven-2026-12-17-142158.log` `observed_at` check deleted; `.../pm-core/maven-2026-12-17-142233.log` sub-second duration check deleted; both restored). Commit `0fa06b5cc`.
- **No claim that outruns the evidence** — met. The assembly adapters of `WaitObservation` and `RunCancelPort`, the endpoints and the clients' rendering are stated as owed to `plan-marshall-mcp` / `pm-mcp-clients`; no claim of their implementation is made.
- **Build** — met at final head `679a0732b`: `verify -Ppre-commit -pl pm-core,pm-runtime,pm-workflow -am` green (`/home/oliver/git/pm-mcp-core/.plan/local/plans/NO_PLAN/build-results/pm-core,pm-runtime,pm-workflow/maven-2026-12-18-041139.log`, 17365 tests), `verify -Pcoverage` green (`.../maven-2026-12-18-041845.log`), `verify -Pintegration-tests -pl pm-runtime -am` green (`.../pm-runtime/maven-2026-12-18-042343.log`), `verify -Pintegration-tests -pl pm-core -am` green (`.../pm-core/maven-2026-12-18-042536.log`); CI green at that head (Maven Build run 50222806753, Integration Tests run 50222806796, SonarCloud SUCCESS). Earlier per-head runs against pushed heads: `00b2278e6` (pre-commit `maven-2026-12-17-151900.log`, coverage `...-152648.log`, integrations `...-153134.log`/`...-153331.log`), `70b25e3b7` (pre-commit `...-160020.log`, coverage `...-161655.log`, integrations `...-162152.log`/`...-162359.log`), `966eb8991`/`a9e157d49` (targeted tests `.../pm-runtime/maven-2026-12-18-033945.log`, `.../pm-workflow/maven-2026-12-18-034029.log`, pre-commit at `b2b70bd77` content `maven-2026-12-18-034449.log`, coverage `...-035306.log`, integrations `...-035810.log`/`...-040009.log`), `679a0732b` (targeted `.../pm-runtime/maven-2026-12-18-041107.log`, gates above).
- **Sonar** — met. `read_open_issues` confirmed `open_issue_count: 0` at head `679a0732b` (`analysis_revision` = `head_revision`, no hotspots); quality gate `OK` (coverage 84.9%, duplication 2.1%, reliability/security/maintainability A); `sonar-gate` `merge_allowed: true`, reason `no_open_issues`. The first CI run at `00b2278e6` had 33 open new-code findings, all fixed in `70b25e3b7`; the one follow-up `S7467` at `a9e157d49` was fixed in `679a0732b`.

## Personas and skills

- Setup, implement and build-gate: persona `implementer`. Self-review: `implementer` with code-reviewer adversarial-refute lenses in the review sub-agent. PR, review triage and merge: `implementer` with `persona-code-reviewer` triage lenses; every PR comment and review thread was triaged before fixing or reasoning.
- Per-deliverable declared skills: D1 `pm-dev-java:java-core`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; D2 `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; D3 `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`; D4 `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; D5 and D6 `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`. Skills read at the match step: `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`; `skills added: none`.

## Hypotheses

- **Confirmed:** `PLAN-CL-18`'s record carries the expected duration, the wait's beginning, the last observed change and the deferral/observation facts readable without a second store — `CiWaitRecord`, `WorkflowStatus.ciWait(String)` (read and used by `OverdueWaitDetector.detect(View, Instant)`).
- **Confirmed:** the hold record carries the kind `overdue` and its causes `no_change`/`long_running` as declared by `PLAN-CL-17` — `HoldKind` and `Hold.Cause` (`NO_CHANGE`/`LONG_RUNNING`); this plan adds no kind.
- **Confirmed:** the observation and the cancel of a run were not operations of the CI contract at `d9f4aa11`; `WaitObservation` and `RunCancelPort` are declared in `pm-runtime/start` and their adapters remain owed to `plan-marshall-mcp` (no provider module depends on `pm-runtime`).
- **Confirmed during D2 verification:** no pre-existing `overdue` code existed at head `08c060bb6`/`d9f4aa11`; `stalled-scope.properties` held only `stalled-threshold-seconds`.

## Findings and dispositions

- **Self-review round 1** (review sub-agent, read-only): A audit-sink failure lost the episode record — fixed (`append` before storing episode, retry test); B false documents claiming this plan writes `observed_at` — fixed (now `PLAN-CL-55` writes, this plan reads); C unbounded per-key anchors — fixed (per-scope/instant map, pruned/released); D nested audit details half-widened and pre-existing `{"x":{}}` refusal relaxed — fixed (both readers/writers widened, refusal restored, display name fixed); E factor tests could not fail on constants — fixed (constants and alternate-resource loader assertions); F dropped `PlanOutcome#classify` link — fixed; G D5 assertions missing channel/device/cancel-offered/single-WARN checks — fixed; I Task 6 test too weak — expanded; K `@Builder` on a 3-component `View` — removed. All in `f74b7d972`.
- **Self-review round 2:** new regression from C fix (below-threshold read dropped the anchor) — fixed with `release(key, false)` and an evicted-sleep-span test; remaining Javadocs for nested owed details/loader updated; nested owed detail round-trip and empty-map refusal tests added (`00b2278e6`). Residual minors acknowledged in the review: one generic overdue twin rather than one per exclusion variant, the no-write control checks status equality and record components in memory, `OverdueNeedsOperator` is exercised through its injected `HoldSource`, Task 6 checks the closed answer type shape, and the `reportOtherReleased` WARN site is not separately tested.
- **Self-review round 3:** no major or moderate findings; code clear to open PR.
- **CI/Sonar findings:** first CI at `00b2278e6` failed the Sonar quality gate with 33 new-code issues (`S5778`, `S6213`, `S1192`, `S3776`, `S2147`, `S1141`, `S7467`, `S2583`, `S1117`, `S107`, `S1854`, `S1481`, `S6126`, `S5785`) — all fixed in `70b25e3b7`; later one `S7467` at `HoldActs.java:368` — fixed in `679a0732b`.
- **CodeRabbit review** (formal review and summary marker `kind=reviewed` covering `70b25e3b7`, submitted 2026-12-18T03:33:35Z; 7 inline threads + 5 review-body architecture findings + 1 major minor-risk note in summary):
  - Inline 1 (README `plan-and-epic-control` close removes tracking of `held`/`landing_failed` remaining acts) — **reasoned, no change**: PLAN-CL-19 D4/C-9 mandates the `done` row and deletion once `PLAN-CL-08` landed; the acts remain in State Catalogue § Holds and Their Acts and are owned by `PLAN-CL-08`/`-12`/`-82`/`-84`. Thread resolved after reply.
  - Inline 2 (`HOLD_RELEASE_REPORT_FAILED` wording promised retry for stalled holds) — fixed in `966eb8991`; replied and resolved.
  - Inline 3 (overdue action list must derive from dispatch) — fixed in `966eb8991` with one `Act` enum population in `OverdueActs`, `Hold.offeredActs()` and exhaustive dispatch derived from it; replied and resolved.
  - Inline 4 (post-action refresh failure reported as no-effect refusal) — fixed in `966eb8991`: pre-action catch only; after a performed act/success audit, refresh failure answers `StillHeld(presented, presented.cause())` without a failed audit, tested by `refreshFailureAfterPerformKeepsSuccessAudit`; replied and resolved.
  - Inline 5 (unreadable store content reported as stale) — fixed in `966eb8991`: `staleStore`/`staleEnrolment` return `Optional<Outcome.Refused>` mapping read failures to `store_unreadable` and demonstrated differences to `rebaseline_stale`; tested by `acceptEditUnreadableStoreRefusedUnreadable`; replied and resolved.
  - Inline 6 (expected duration threshold overflow) — fixed in `966eb8991`: overflow-safe `reached` division comparison and excess multiplication only after reaching threshold; tested by `overflowExpectedDurationNeverThrows`; replied and resolved.
  - Inline 7 (hardcoded method filter in Task 6 test) — fixed in `966eb8991`: filters and name list removed so all public non-synthetic methods of the three act classes are checked; replied and resolved.
  - Review-body architecture 1 (provider handoff lacks wait-occurrence identity) — fixed in `966eb8991`: `holdId` added to both `WaitObservation.Request` and `RunCancelPort.Request`; live head resolution/verification remains with the owed assembly adapter.
  - Review-body architecture 2 (post-action refresh failure) — fixed by the same `HoldActs` change in `966eb8991`.
  - Review-body architecture 3 (durable provider action evidence before cancel completes) — **reasoned**: durable provider-action intent/reconciliation belongs with the assembly adapters owed outside this plan's surface; the shared act surface records the operator action's audit after dispatch.
  - Review-body architecture 4 (nested audit compatibility boundary) — **accepted**: pre-1.0 the repository keeps no backward-compatibility shims, and nested `awaited` details are the shape D1 requires; record/codec and owed-event reader/writer were widened together.
  - Review-body architecture 5 (previous episode carried across a different wait) — fixed in `966eb8991`: episodes carry a wait-occurrence key; a changed occurrence releases the old episode and opens/records the new one; tested by `differentWaitStartsNewEpisode`.
  - Dispositions were posted as a PR comment; final `review-gate` at `679a0732b`: `merge_allowed: true`, `reason: all_handled`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`.
- **Optional Sourcery:** refused with a hard quota notice at 2026-12-17T15:36:58Z (pull request larger than 150,000 diff characters); optional, not re-triggered.

## Reviewers

| Reviewer | Kind | Outcome | Head reviewed | Trigger and wait history |
| --- | --- | --- | --- | --- |
| coderabbit | required | reviewed (`COMMENTED`, summary marker `kind=reviewed`; all findings handled) | `70b25e3b7` | Triggered at `2026-12-17T15:37Z`; quota refusal at `15:37:16Z`; waited 90 min (`wait-for-comments` 5416 s); re-triggered `17:30:46Z`, refusal `17:31:03Z`; waited 90 min (5415 s); escalated `@coderabbitai full review` `19:11:04Z`, refusal `19:11:10Z`; waited 90 min (5431 s); re-triggered `20:42Z`, refusal `20:42:19Z`; waited 90 min (5401 s); re-triggered `22:22Z`, refusal `22:22:15Z`; waited 90 min (5429 s); re-triggered `00:02Z`, refusal `00:02:35Z`; waited 90 min (5409 s); re-triggered `01:42Z`, refusal `01:42:35Z`; waited 90 min (5411 s); re-triggered `03:22Z`; review in progress, then qualifying review at `03:33:35Z` covering `70b25e3b7`. Because resolve marks it `quota_limited: true` and `review_complete_after_handling: true` and a qualifying review is on record, it was not re-triggered after later heads; every finding was handled. |
| sourcery | optional | refused | n/a | Triggered at `2026-12-17T15:37:14Z`; hard quota refusal at `15:37:21Z` (larger than 150,000 diff characters); not re-triggered. |

Standing review authorization: coderabbit's qualifying review is on record and all its findings were handled; the merge head is `679a0732b` and the reviewed head is `70b25e3b7`, with the later commits being review fixes, gate rewrite, `main` merge and the unnamed-pattern catch fix; no review requirement was waived.

## Operator questions

None asked. Free-text operator messages: none beyond the initial task request; no model switch occurred.

## Rule check

- **guard: none on this harness (unenforced)** — the resolve result reported `guard: none` (guard_log `.plan/temp/guard.log`), so no guard-log line is claimed. Every rule violation below is counted from the run's own actions.
- Spec read facts: `spec_source: ledger_worktree`; no `spec_differ` marker. The lane read the spec from the orchestrator ledger copy.
- Rule violations and deviations observed in this run: (1) `git add -A` was used once while preparing D4 (violating "never stage everything at once"); later commits used explicit paths only; (2) one parallel `git add`/`git commit` lock race occurred during D4; (3) detached base-worktree evidence cleanup at `d9f4aa11` used `git checkout-index`/`rm` in the detached tree instead of a plain `git worktree remove`; the base tree was removed; (4) shell file read/list operations (`grep`, `sed`, `ls`, `cat`-equivalent inspection) were used in places where dedicated file tools were requested; the `/home/oliver/git/pm-mcp-core` checkout was never edited outside the worktree, the worktree was not touched after its final gate, and `.plan/orchestrator/` was never written except the landing inbox message sent by the sanctioned command; (5) a `git commit --amend` was used once to strip the auto-generated conflict-comment lines from the merge commit message so the trailer ends the message. No dependency, plugin, `pom.xml`, or schema change was made; no generic `Exception`/`RuntimeException` catch was introduced in production code; pre-existing stall tests were not edited; no new hand-written test double was added (EasyMock only).
- All routed builds: executed through `plan-marshall:build-maven:maven`; failures encountered during the run: initial red test runs recorded in the evidence above, the first CI run at `00b2278e6` (`build / build (25)` failed the Sonar quality gate with 33 new-code issues), and the `S7467` follow-up at `a9e157d49`; all four required local gates and CI are green at final head `679a0732b`. Build-server routing resolved `in_process` with reason `unreachable` throughout; no build-server fallback beyond the recorded mechanism.
- Mailbox: three reads (`inbox read --slug pm-mcp-core-closure --plan-id rb-cl-19-overdue-hold`) all answered `mailbox_state: no_mailbox`, `delivery_state: never_delivered`; the mailbox could not look, and this landing does not claim it was empty.
- Restarts/sub-agents: no session restarts; no sub-agent was killed; the self-review sub-agent was dispatched for round 1 and re-dispatched on the same session for rounds 2 and 3 (same read-only review task over the changed diff). The reviewer waits were done with the sanctioned `wait-for-comments` calls; no `sleep` was used.
- Surface note: in addition to the listed Expected Surface, this plan widened nested audit detail handling in `AuditRecord`, `AuditCodec`, `OwedAuditEvents` and `ScopeTransaction`/`EnrolmentStore` Javadocs as required by the nested `awaited` detail shape of D1; added the companion test updates and the log-message listing update required by the repository logging rule; updated link/prose references in the closed package's neighbouring documents and ADRs to remove dead links; and merged `origin/main` `9199b4ea7` with a conflict resolution in `doc/plans/README.adoc`. All are accounted for in the PR body and commits.
