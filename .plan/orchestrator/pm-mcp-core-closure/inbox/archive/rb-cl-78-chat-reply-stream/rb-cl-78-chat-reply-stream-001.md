envelope_version=1
sender_type=plan
sender_id=rb-cl-78-chat-reply-stream
epic=pm-mcp-core-closure
kind=landing
created=2026-12-18T17:47:52Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-78-chat-reply-stream
epic=pm-mcp-core-closure
pr=#1067
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing report — PLAN-CL-78 chat-reply-stream

PR #1067 merged at merge commit `8dc2b736ee4c4ade844fe2d01a099f081d9d48b4`.

## 1. Deliverables

All four deliverables are met. The PR body's **Test evidence** section is the place a later reader checks the test-first order once the branch is gone.

- **D1 — turn record, operator message and pages: met.**
  Tests: `ChatTurnCodecTest`, `ChatTurnSchemaParityTest`, `ChatTranscriptStoreTest`, `ChatTranscriptLocationTest`.
  order: `test-first`; failing run: commit `820d9a5c`, output identifier `a1b1ea5636a445bd9bbbf08c5b038c99` (compile at the base tree has no `ChatTurn`/transcript store); passed at `39f2f32d5` (47 tests).
  Commit: `39f2f32d5` (plus schema/spec/docs).
- **D2 — reply written into its turn: met.**
  Tests: `ChatReplyTest`.
  order: `test-first`; failing run: commit `820d9a5c`, output identifier `8303bee023654ba1b867df7643537d01` (compile at the base tree has no `ChatReply`/`ChatReplyStopPort`/`ChatTurn`); passed at `84b06e300`; hardening/fixes at `4d481161b`, `0a2fcdce7`, `84ff972bc`, `fd782c872`, `7b3091edc` (17 tests at final code head).
  Commit: `84b06e300`.
- **D3 — stop and failed reply: met.**
  Tests: `ChatReplyTest`.
  order: `test-first`; failing run: commit `820d9a5c`, output identifier `8303bee023654ba1b867df7643537d01` (same base compile); passed at `84b06e300`; stop/failed/bound and mask fixes in the follow-up commits above.
  Commit: `84b06e300`.
- **D4 — writing on while a proposal is open: met.**
  Tests: `ChatReadBackTest`.
  order: `test-first`; failing run: commit `820d9a5c`, output identifier `f4a4b39494df47c79da225c68275521c` (compile at the base tree has no `ChatReadBack`/`ChatTranscriptStore`); passed at `247c75faf`.
  Commit: `247c75faf`.

Per-head test runs against pushed heads:
- `de495421b`: `module-tests` (`package`) green, job `d15ea762067246078e3975a66a975712`, 387 s; `test-compile` green, job `a38df890ca064857973057eb2a7832cd`; quality-gate split: pm-core 8848 tests green job `ba442314c05647f49d39caa8cf93b957`, pm-workflow 13240 tests green job `0e01d3ccb72b4a8ca7b0e820d3fc5b85`; coverage pm-core 8848 job `47a290b0e64845a59530296f6ab04eb7`, coverage pm-workflow job `23c8a64b3182484cae7d9c29c2dde82e`; integration-tests pm-core 21 tests job `e647f94fd15248b9af7c761b494289b9`.
- `84ff972bc`: coverage pm-core 8849 tests green job `5cf5d63b13954fd5bd73593f0186ade2`; coverage pm-workflow 13246 tests green job `7f1df588be744d5cafb7643861116361`; `module-tests` (`package`) green job `9c05b7361cbb4b06adb17d82ce163f22`, 390 s.
- `7b3091edc`: coverage pm-workflow 4399 tests green job `613af77cbeb546f994bccd100db6f25f`; quality-gate pm-workflow 4399 tests green job `3327c13a2705426899f6b1fc91fe4386`; pm-core installed with `-DskipTests` job `0f37cb4227e9455c86a81cb9ec15d4d7` so the workflow module could run against the local core (local base `AsciidocLinkCheckerTest` failure below).
- `6df653215` (merge head): CI Maven build, integration tests and SonarCloud green; merge brought only orchestrator/ledger/docs from `main`, no source changes, so no local `module-tests` rerun was made after that merge.

## 2. Personas and skills

- D1: persona `persona-implementer`; skills: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- D2: persona `persona-implementer`; skills: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-security`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- D3: persona `persona-implementer`; skills: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- D4: persona `persona-implementer`; skills: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- Additional skill loaded for surface check: `pm-dev-java-cui:cui-logging` (no log record added); no spec skill drift otherwise.

## 3. Hypotheses

- D1 confirmed: PLAN-CL-75 had already landed on `main` (#930, `9e7d36fe2`, after the spec base `820d9a5c`); `ChatRecord.java:38` carries the chat record fields, `ChatRecordStore.java:82,117` owns the subject-to-directory mapping, `PendingEntryStore.java:263` uses `chatDirectory`, and `doc/specification/store-schemas/19-chat-records.adoc` carries the chat-record section with schema parity.
- D2 confirmed: `ActivityEventMapper.java:106-133` maps worker lines to `TEXT`/`TOOL_CALL`/`TOOL_RESULT`/`FILE_CHANGED`/`TURN`; `WorkerActivityPump.java:141-170` feeds the mapped entries to the journal; `SecretRedactor.java:513` only had whole-text redaction, no streaming carry-over window.
- D3 confirmed: the Implicit Links / job-state rules (`workflow-dsl/02-units-jobs-decisions.adoc:109-113`) and `state-catalogue.adoc:196-202` declare the implicit `stop` link and `cancelled`; `JobStarter` has no cancel, so the `core.spi.ChatReplyStopPort` was declared.
- D4 confirmed: `state-catalogue.adoc:212-218` declares `chat.read-back` outcomes and the replaced-proposal `conflict`; `state-catalogue.adoc:141` declares the proposal states; `ChatRoutePrimitive.java:37-40` answers `proposal_open`/`no_proposal`.
- No hypothesis was refuted.

## 4. Findings

- Self-review: reply masking is held to complete tokens/whitespace with a trailing-token hold, a credential-quote hold that only starts after credential labels/flags (prose contractions stream), and an incomplete ANSI escape hold; masking strips ANSI before `SecretRedactor`; the 64 KiB bound applies to masked and raw text; `SecretRedactor.isWhiteSpace` was made public for the boundary.
- CI: on `0a2fcdce7` Sonar Cloud reported two new issues on `ChatReply` (`java:S2259`, `java:S127`), fixed in `84ff972bc`; on `fd782c872` it reported three more (`java:S135`, `java:S3776`, `java:S5843`), fixed in `7b3091edc`. CI was green at `7b3091edc` and at merge head `6df653215`; final Sonar open new issues = 0 and gate OK (new coverage 83.0, duplicated lines 0.4).
- PR comments (CodeRabbit): first round 11 threads handled/resolved; dispositions included fixes in follow-up commits and answered-not-fixed items where the behavior is owed outside this deliverable (stop durability/reconciliation, activity truncation bound, proposal persistence in later plans, operator-message masking outside the spec) or where the finding was a style/parameterization/sample-data preference. Second round 3 threads (`ChatTranscriptStore.java:416`, `ChatReply.java:272`, `ChatReply.java:345`): stop durability answered as owed outside; incomplete ANSI escape and credential-quote hold fixed in `fd782c872` with `ChatReplyTest` coverage. All threads resolved; `review_body_findings_total=0` at merge head.
- Sourcery: optional reviewer refused by hard quota (150,000 diff characters); recorded as non-gating.

## 5. Reviewers

- **coderabbit** (required, `review_complete_after_handling=true`): reviewed head `4d481161b` (marker `kind=reviewed`, `coveredCommitId=4d481161b`). Quota refusal at `13:42:08Z`; waited 90 minutes; re-triggered at `15:12:31Z`; reviewed `4d481161b`. Later heads are exempt from re-trigger by the required bot's `review_complete_after_handling`; later thread rounds handled and resolved as above.
- **sourcery** (optional): refused/rate-limited (`hard_quota`), message "Sorry @plan-marshall-oliver, your pull request is larger than the review limit of 150,000 diff characters"; trigger `@sourcery-ai review` was posted; treated as optional/non-gating.

## 6. Operator questions

None asked — no question-tool call was made.

Free-text operator messages in order:
1. Initial request to run the `plan-marshall` runbook lane for PLAN-CL-78 to completion.
2. "regenerate executor" (executor regeneration to lane version).

No model switch occurred; model stayed `deepseek-v4.1-flash/high`.

## 7. Rule check

- guard: none on this harness (unenforced); resolve reported `guard: none` and `guard_log: .plan/temp/guard.log`, and that log is absent, so no guard-log lines were recorded.
- Own shell file operations issued: `ls -la` on the transient git `index.lock`; `find` lookups for the PLAN-CL-78 spec and runbook-lane skill path; `grep` reads of surefire output and progress/skill files; `rm -f` of the base-evidence owner marker before removing the base worktree. No file content was written via shell; edits used the edit/write tools and scripts ran through `execute-script.py`.
- Routed builds: all observed builds used mechanism `daemon_longpoll`; `in_process_fallback` count: 0; no `degraded`, `executor_absent_from_worktree`, or `launch-fault-retry` observed. Exact total build count was not retained after worktree cleanup.
- Spec read: `spec_source: ledger_worktree`; no `spec_differ` marker.
- Executor skew: `match` after preflight regeneration from `0.1.2266` to `0.1.2304`.
- No sub-agent was dispatched; no restart, killed sub-agent, or re-dispatch. A parallel `git add`/`git commit` race briefly created `index.lock`; the commit was re-run sequentially after the lock cleared, with no lost content.
- Operator messages: the two free-text messages above; no model switch.

## 8. Build server

- Preflight state: `ready` (`build_server: ready`), executor version `0.1.2304`; plugin version `unknown`; no `runtime_stamp_reason` was returned.
- Mechanism: every resolved build reported `mechanism=daemon_longpoll`, serialization `daemon-scheduled`; `in_process_fallback` = 0. Exact per-run count not retained (per-worktree job logs were removed with the worktree).
- One build reached the 330 s daemon timeout bound: full-reactor `verify -Ppre-commit` job `132555ecfa0f440c92c24aa3d55b252e`; it was abandoned in favor of split per-module runs. No other build was killed; one `module-tests` client wait returned running and succeeded at 390 s (`9c05b7361cbb4b06adb17d82ce163f22`).
- Fallbacks/retries: none observed (no degraded, executor-absent, or launch-fault retry entries).

## 9. Residue

- Sourcery remains refused by its hard quota; optional/non-gating.
- Owed outside (recorded in the PR body / `doc/plans/owed-outside.adoc`): worker-pump wiring and worker-stop wiring in the assembly, recovery after a failed directory force, proposal persistence owned by later plans, and operator-message masking outside this spec.
- Local environment note: `AsciidocLinkCheckerTest` has two pre-existing failures reproduced on base `c7dc6fffa` (job `7d7b035de33444eaaedf6f36a4210e49`), unrelated to this branch; CI and Sonar were green.
- Cleanup: feature worktree removed (clean status), local and remote branch pruned, `main` switched and pulled to merge commit `8dc2b736ee4c4ade844fe2d01a099f081d9d48b4`; `cleanup_owed=false`.
