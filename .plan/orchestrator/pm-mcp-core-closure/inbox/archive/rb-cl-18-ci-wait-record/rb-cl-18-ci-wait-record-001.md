envelope_version=1
sender_type=plan
sender_id=rb-cl-18-ci-wait-record
epic=pm-mcp-core-closure
kind=landing
created=2026-12-17T12:03:46Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-18-ci-wait-record
epic=pm-mcp-core-closure
pr=#1031
merge_state=merged
cleanup_owed=false
deliverables_total=2
deliverables_done=2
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

Standing rules: s4 (2026-12-14), R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20 — read completely before the outline as the spec's First Instruction requires, and named in the first progress note.

Guard: none on this harness (unenforced).

## 1. Deliverables

Spec re-read at head of `main`: at the drafting read `d9f4aa11` no CI-wait member existed; at this run's head `ab102e91f` `status.schema.json` had `facts`, `merge_outcome` and `active_jobs` only and `WorkflowStatusCodec.MEMBERS` was the closed member list; the claims are confirmed. The `completed` head is `8825ffe2a`; merged in `e865dfca90919f7778adc205ce4f14b5baa83621` (PR #1031).

- **D1 — The record, its codec and its schema members: met.** `CiWaitRecord` is a new immutable record in `core.store` with `RETRY_AFTER_CAP = 3600 s`, construction refusals (negative or sub-second expected duration, last observed change before `since`, observation before last change, deferral beyond the cap), and `observe(observedAt, changed, statedRetryAfter)` which keeps `last_change` on an observation that saw no change (`PM-WATCH-GEN-64`), moves it on a change, clamps a stated deferral to the cap and refuses a regressing observation. `WorkflowStatus` carries the typed top-level member `ci_waits` keyed by the wait state id and `ciWait(stateId)`; `WorkflowStatusCodec` reads/writes it strictly in schema order (and omits an empty map); `status.schema.json` declares it in place at format version 1; `WorkflowStatusSchemaParityTest` pins emitted order and codec-accepted required fields; `WorkflowStatusCodecTest` and `CiWaitRecordTest` cover round trip, absent-as-empty, null deferral, refusals and observations (including below-cap deferral). Membership maps to `awaited{kind,id,since,duration,last_change}`: key = `id`, kind = wait, `expectedDuration` = `duration`, `since` = `since`, `lastObservedChange` = `last_change`; `observed_at` and `retry_after` are the record's own. Tests: `CiWaitRecordTest`, `WorkflowStatusCodecTest.CiWaits`, `WorkflowStatusSchemaParityTest.ciWaitMembersEqualSchema`. Order: `test-first` for the base-sha evidence (`d9f4aa11`, log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-17-065223.log`: compile-red naming `CiWaitRecord` missing, satisfying "no record exists"; executed tests green at `3bbfe3b63` and `20076f6ae`). Parity mutation: order `mutation-after`, log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-17-065546.log` (adding `ci_wait_extra` to the schema alone failed `membersEqualSchema` at `3bbfe3b63`; restored green). Commits: `3bbfe3b63`, `1c8e2a0e7`, `70b509709`, `20076f6ae`, `39ebeadf7`, `5a6e37324`, `31560f700`, `8825ffe2a`.
- **D2 — The store, the read-back after a restart, and the statements: met.** `WorkflowStatusStoreTest.CiWaitRestart.ciWaitRecordSurvivesRestart` writes a record through the plan's transaction and reads it back identically from a new store; `crashBeforeRenameLeavesOldContentReadable` crashes at `Step.JOURNAL` (after the temporary file, before `apply()`'s rename), reads the old content with a new store, then recovers and reads the new record. Base-sha evidence at `d9f4aa11` (log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-17-070131.log`, compile-red naming missing `CiWaitRecord`/`ciWait`/`ciWaits`; green at `21344dc2b` and later). Tests: `WorkflowStatusStoreTest.CiWaitRestart.ciWaitRecordSurvivesRestart`, `WorkflowStatusStoreTest.CiWaitRestart.crashBeforeRenameLeavesOldContentReadable`; order `test-first`. `core-store.adoc` documents `CiWaitRecord`/`ci_waits` and how a writer adds and observes one; ADR `pm-core/doc/adr/core-store/123-the-ci-wait-record-is-a-typed-member.adoc` records the typed top-level member, rejected `active_jobs`-extension and retained-member alternatives, cap/refusal and observation transition (next free number 123 against `origin/main`); `store-schemas/02-workflow-state-store.adoc` condensed the composite-wait statement with its anchor kept and a link to the workflow-status developer entry (R05); `doc/Traceability.adoc` has the `PM-WF-13` and `PM-WF-15` lines; `doc/plans/ci-contract-finalize-operations.adoc` was deleted, its README row and `Depends on` mentions removed, and links in `epic-auto.adoc`, `process-and-overview.adoc`, `plan-and-epic-control.adoc`, `stall-clocks-and-overdue-waits.adoc`, `finalize-pipeline-and-merge.adoc` re-pointed (`forgejo-provider.adoc` is already absent at head). `PM-WATCH-LIFE-2` and `runtime-lifecycle.adoc` were not touched. **Conditional retirement: the "PLAN-PV-04 landed first" case applied** (the package file recorded tasks 1 to 4 built and task 5 the remainder), so this plan retired the package. Commits: `21344dc2b`, `1c8e2a0e7`, `39ebeadf7`, `31560f700`, `8825ffe2a`.
- **Build:** `verify -Ppre-commit -pl pm-core -am` green at `8825ffe2a` (8497 tests, `maven-2026-12-17-112513.log`); `verify -Pcoverage -pl pm-core -am` green (8497 tests, `maven-2026-12-17-112840.log`); `verify -Pintegration-tests -pl pm-core -am` green (22 tests, `maven-2026-12-17-113015.log`). Per-head green runs also: `20076f6ae` `072908/073410/073737`; `39ebeadf7` `080752/081012/081147`; `5a6e37324` `083346/083629/083816`; `b47f74ede` `085020/091243/091736`; `e1227567b` `095842/100537/100750`; `7ff7bb0d6` `102237/102631/103207`; `31560f700` `110811/111055/111231` (all under `.plan/local/plans/NO_PLAN/build-results/pm-core/`); `test-compile` was not run separately (the project split's gate canonical is `verify`, and `verify` runs test compilation). Transient failures resolved before the final head: pre-commit failures at `070314`/`070727` (assertion message, schema digest pin), `ConfigFileKindPinTest` pin conflict resolution `102051`, coverage timeout/flaky `DiagnosticCollectorRedactionTest.hostileUrlFloodThroughTheStoredSeam` at `085551`/`090131` (unrelated environment-dependent test, green on retry `091243`), CI `SettingsStubProviderTest` flake at `b47f74ede` (unrelated pm-runtime timing test, rerun green).
- **Sonar:** at `8825ffe2a` confirmed open new-code findings `0` (`analysis_revision=head_revision=8825ffe2a`), quality gate `OK` (new coverage 94.2%, 0 hotspots, duplication 0.0%). Earlier reads: 11 at `20076f6ae` fixed in `39ebeadf7`, 1 at `39ebeadf7` fixed in `5a6e37324`, 1 at `31560f700` fixed in `8825ffe2a`. No dismissal was selected by the operator.
- **No claim outruns the evidence / owed:** writer that opens and observes the record with `PLAN-AR-05` deliverable 4's expected-duration value: `PLAN-CL-55` deliverable 5; `Retry-After` provider report: `PLAN-PV-02`.

## 2. Personas and skills

- Setup/self-review: `persona-code-reviewer` loaded for the sub-agent self-review (2 rounds, same session).
- D1: persona `implementer` (`persona-implementer`), skills `pm-dev-java:java-core`, `java-null-safety`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing` — read as standards before/while implementing; `pm-documents:ref-asciidoc` read for D2's documentation. `skills added: none` beyond the spec declarations; undeclared files in the same modules: `ConfigFileKindPinTest` (schema digest pin), `WorkflowStatusBuilderContractTest`, `WorkflowStatusInstanceVersionTest` (direct canonical constructor arity), and the pre-commit gate rewrites in `EnrichmentFile.java`, `DriftReport.java`, `ModuleGraph.java`, `PathAttributionMergeTest.java`, `DeriveVerificationTest.java` (committed separately in `332b0c0f6` as the spec requires).
- D2: persona `module-tester` (unit/module tests), skills `pm-dev-java:java-core`, `java-null-safety`, `junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`; documentation work also applied the documenter persona standard.

## 3. Hypotheses and claims

- OBSERVED no member recorded CI-wait facts at head `ab102e91f`: **confirmed** (`WorkflowStatus.java` typed members, `WorkflowStatusCodec.java:184` closed `MEMBERS` and retained refusal, `status.schema.json` properties only `facts`/`merge_outcome`/`active_jobs`).
- OBSERVED `WorkflowStatusCodec.MEMBERS` closed list / retained refusal: **confirmed** (`WorkflowStatusCodec.java:184`, `:254`); new `ci_waits` added in schema order.
- OBSERVED `HttpClient` returns `Outcome.RATE_LIMITED` with `resetAt`: **confirmed** after merge (`pm-providers/pm-provider-http/src/main/java/de/planmarshall/provider/http/HttpClient.java:262-270`); nothing stores the instant.
- OBSERVED `Awaited{kind,id,since,duration,last_change}` and `StalledHold` nullable: **confirmed** (`pm-runtime/.../start/Awaited.java:38-39`; mapping recorded above).
- OBSERVED compiled fallback expected duration `3600` and `Retry-After` cap `3600`: **confirmed** (`doc/specification/timeouts/01-job-budgets-and-waits.adoc`, CI Wait and `Retry-After` Cap rows); `CiWaitRecord.RETRY_AFTER_CAP = Duration.ofSeconds(3600)`.
- DECIDED typed top-level member keyed by the wait's state id (not `active_jobs` extension): implemented; alternative recorded in ADR `core-store/123`.
- DECIDED expected duration stored as a value, decided nowhere here: implemented (`expected_duration_seconds`, value passed to the writer); writer owed to `PLAN-CL-55` D5.

## 4. Findings

- **Self-review round 1 (sub-agent):** major — `observe` accepted an `observedAt` before the previous observation and could move `last_change` backwards, contradicting its Javadoc; fixed in `20076f6ae` (refusal naming `ci_waits.observed_at`, `CiWaitRecordTest.Observation.observationBeforePreviousRefused`, ADR/guide/Javadoc corrected). Infos: undeclared `ConfigFileKindPinTest` and gate rewrites (reported above), extra `observed_at` baseline documented in ADR 123, stale provider-doc package mentions remain informational outside the six files fixed, codec Javadoc wrapping corrected, `ref-asciidoc` loaded. Round 2: no open code findings; gates rerun at the fix head. Disposition: all fixed or declared.
- **PR comments (coderabbit, required):** four inline threads at `20076f6ae` fixed/replied/resolved in `39ebeadf7` — provider doc link paths (`epic-auto.adoc`, `finalize-pipeline-and-merge.adoc`), ADR developer-guide path, parity test now derives emitted member order and required set from codec output; `WorkflowStatusCodec.MEMBERS` kept as the closed schema-order list with stated reason (ADR core-store/001, runtime schema loading out of scope). Review body at `10:17` on `e1227567` (partially issued while we pushed; raw review contains architecture rollback major and one nitpick): **major addressed in `31560f700`** — canonical writer omits an empty `ci_waits` map, so a status without a CI-wait record is written as before and older codecs still read it; only a non-empty record needs the new reader (no writer exists yet, owed to `PLAN-CL-55` D5; format version remains 1 per R13). **Nitpick fixed** — `CiWaitRecordTest.Observation.deferralBelowCapRecorded` asserts a below-cap stated deferral is stored exactly and leaves `last_change` unchanged. Both answered in PR comment `7804113310`. `review-gate` at `8825ffe2a`: `merge_allowed=true`, `unresolved_review_threads=0`, `review_body_findings_total=0`, `review_body_findings_handled=0`.
- **Sourcery (optional):** triggered at `07:43` and `09:19` on the branch; refused both times (open-source monthly line quota exhausted), never gating. Recorded.
- **CI:** flaky unrelated `SettingsStubProviderTest.theStubReadBoundIsTheFixturesOwnContract` failed at `b47f74ede`; workflow rerun green at the same head. Later CI was green at `31560f700` and at the final head `8825ffe2a` (build run `50041787944`, integration run `50041787997`, SonarCloud success).
- **Queue ejection:** PR was enqueued after `7ff7bb0d6`; queue entry became `UNMERGEABLE` and was removed (`wait-for-queue-settle` timeout; queue-state no entry). Reported to the operator; operator selected re-enqueue; re-enqueued at `8825ffe2a`, went `QUEUED -> AWAITING_CHECKS -> merged` (merge_group run `50046065909` success).

## 5. Reviewers

- `coderabbit` — required, `review_complete_after_handling=true`, `quota_limited=true`; trigger comment `@coderabbitai review`, escalated `@coderabbitai full review` read from resolve. Triggered at `2026-12-17T07:40Z` on `20076f6ae`; qualifying review on record (`final_review_risk_coverage` `kind=reviewed`, `coveredCommitId=20076f6ae`); later review at `10:17` on `e1227567` (COMMENTED) had its findings dispositioned above; no re-trigger required after later heads because the qualifying review exists and the flag is `review_complete_after_handling`. Final `review-gate` read at `8825ffe2a` allowed.
- `sourcery` — optional; triggered at `07:40`/`07:43` on `20076f6ae` and `09:19` on `b47f74ede`; refused on free OSS quota; not required, does not gate. No standing authorization issue applies (not required, no qualifying review).

## 6. Operator questions

- One question asked (queue ejection): text stated the PR/head `8825ffe2a`, queue entry became UNMERGEABLE and was removed, all gates/CI/Sonar/review-gate green, and asked how to proceed; options: "Re-enqueue PR #1031", "Leave PR open and stop", "Close PR #1031" — operator selected **"Re-enqueue PR #1031"**. Action taken: re-enqueued and merged. No other questions; no free-text operator messages were needed.

## 7. Rule check

- **Guard:** `guard: none on this harness (unenforced)` per resolve; no guard log exists at `.plan/temp/guard.log`, so this is the unenforced case, not an "all kept" claim.
- **spec read:** `resolve` reported `spec_source: ledger_worktree`; no `spec_differ` marker (the read copy is the ledger copy; the other copy did not differ at resolve). Resolve re-run at landing time: harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, plugin version `unknown`, executor version `0.1.2268`.
- **Executor-skew:** `match` at session start (executor `.plan/execute-script.py` 0.1.2266, lane 0.1.2266); `executor_in_worktree: present` at setup; `build-routing: auto`.
- **Restarts/sessions:** one server restart during a background queue wait (`09:29:58Z`); the lane text was re-read in full and recorded in the progress file; the interrupted wait was completed by checking `ci checks wait` again; no completed step was redone. Two self-review rounds in one sub-agent session.
- **Own shell/file actions and breaks:** all scripts through `python3 .plan/execute-script.py`; builds through the resolved `build` commands; CI through the `ci` executor; no CI CLI, no `git grep`, no `cat/ls/grep/find/head/sed` file operations. Breaks/notes: (a) two `rm -f` shell deletions for the base-evidence copy and its owner marker under the detached base tree, as the base-sha cleanup recipe requires (worktree returned clean, removed with non-forced `git worktree remove`; `cleanup_owed=false`), and (b) one accidental stray invalid command `python3 .plan/execute-tool-search:noop` (failed immediately, no effect; not a project script). No spec or `.plan/orchestrator/` file was edited (the merge of `origin/main` brought orchestrator ledger commits unchanged).
- **Base tree:** created detached at `d9f4aa11a6019322a8e86be116151e3aa5901ada` once under `.plan/local/worktrees/cl-18-ci-wait-record-base` with owner marker `rb-cl-18-ci-wait-record`; tests copied/corrected there for D1 and D2 base runs, restored to tracked state with file tools, owner marker removed, clean status confirmed, removed with `git worktree remove` (no force). `cleanup_owed=false`.
- **Mailbox:** all reads returned `no_mailbox` (`never_delivered`, count 0) — not reported as an empty mailbox; no delivered items needed dispositions.
- **Queue/main sync:** main was merged three times during the run (`b0cf96a7`, then `f63dc757` transcribe feature with pin conflict resolved, then `893f0758` ledger-only); builds and reviews were rerun at each resulting head; final `origin/main` matched the merged parent when enqueuing. Worktree removed, local/remote refs pruned, `switch-and-pull` pulled one merge commit to `e865dfca90919f7778adc205ce4f14b5baa83621`; main checkout clean.

## 8. Build server

- Setup preflight: `down` (reason `unreachable`); daemon never became reachable. All 44 build invocations resolved as `requested=auto, resolved=in_process, reason=unreachable, mechanism=in_process_fallback` (0 `daemon_longpoll`); no launch-fault retries; `build-routing` answered `auto` with worktree executor present. Build counts by mechanism: `in_process_fallback: 44` (including base worktree runs). No killed job.
- Transient build failures are listed in §1 and §4; final head gates are green.

## 9. Residue

- Writer opening/observing the record (`PLAN-CL-55` D5) and provider `Retry-After` report (`PLAN-PV-02`) are owed as designed; `PM-WATCH-LIFE-2` is left to `PLAN-CL-19`.
- Informational: some provider ADRs/provider guide history still mention the retired package in plain text (not links); the six named package files' links are fixed. CodeRabbit's rollback major is mitigated for scopes without records; a non-empty record still requires a compatible reader once the owed writer lands (R13 in-place version 1).
- Sonar open issues 0; quality gate OK; CI green; review-gate allowed; PR #1031 merged; cleanup done.
