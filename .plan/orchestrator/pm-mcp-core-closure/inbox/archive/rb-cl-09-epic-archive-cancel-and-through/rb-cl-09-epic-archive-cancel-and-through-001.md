envelope_version=1
sender_type=plan
sender_id=rb-cl-09-epic-archive-cancel-and-through
epic=pm-mcp-core-closure
kind=landing
created=2026-12-15T16:32:37Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-09-epic-archive-cancel-and-through
epic=pm-mcp-core-closure
pr=#954
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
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

guard: none on this harness (unenforced).

# Landing — PLAN-CL-09 (runbook lane): epic archive, cancel and through

Standing rules: **s2, R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20**. Read at session start;
the plan's skills were read per deliverable: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`,
`pm-dev-java:java-lombok`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:javadoc` and the
`persona-implementer` persona.

Merged through the merge queue as **039671ab02298656a4a3ccbff144980eb2bd4ce5** (PR #954, merge_group run 49588129939
success). The lane worktree was removed cleanly (no force) and its local and remote-tracking feature ref pruned. The
main checkout was left on its active branch `docs/input-from-clients` (unmerged commit `64b07d033`) because another
session is using it; `switch-and-pull` was skipped to avoid disturbing that work, and the local `main` ref remains at
`d4301d467`.

## Deliverables

Three deliverables, one commit per concern, tests first (R10).

1. **Through, the archive check and the completion review's record — met.** `EpicThrough`, `EpicArchiveCheck`,
   `EpicHeader`/`EpicHeaderCodec`/`epic.schema.json`, the optional `completion_review` member (`at` and verdict
   `complete|continue`), the guard/act path, documentation (`workflow-epic.adoc`, `core-store.adoc`, ADR
   `core-store/116`, Traceability), T6 removed from `doc/plans/epic-auto.adoc`; `PLAN-CL-12` is staged, so the
   `epic-auto` package stays open. Tests: `EpicHeaderCompletionReviewTest`, `EpicThroughTest`, `EpicArchiveCheckTest`,
   `EpicHeaderSchemaParityTest`. **Order test-first**; failing run `fadd0963f` compile failure (log
   `.../pm-workflow/maven-2026-12-15-080954.log`), base evidence at `ed0822b27` (log
   `.../pm-workflow/maven-2026-12-15-081713.log`), passed at `755a2477d` (log
   `.../pm-core,pm-workflow/maven-2026-12-15-081435.log`). Commit `755a2477d`.
2. **The archive of the ledger and the outcomes that take it to its end — met.** `EpicArchiveLedger` with the
   resumable protocol, resolver/landing ports in `core.spi`, and `EpicNextWork` archive outcome predicates pinned.
   Tests: `EpicArchiveLedgerTest`, `EpicNextWorkTest`. **Order test-first**; failing run `e9b99064f` compile failure
   (log `.../pm-workflow/maven-2026-12-15-082017.log`), passed at `f4e4c36a1` (log
   `.../pm-core,pm-workflow/maven-2026-12-15-082241.log`). Commit `f4e4c36a1`.
3. **Cancel — met.** `EpicCancel`, the epic-scope withdrawal (`TaskProtocol.endEpic`), `WorkerEndPort` kind `cancel`
   with scoped `EndRequest`, `EpicScopeEnd`, integrity direct entry to `epic.aborted` with machine-status
   `terminal_reason` `cancelled` and no ledger touch, `epic.ended` reporting. Tests: `WorkerEndPortCancelTest`,
   `TaskProtocolEndEpicTest`, `EpicCancelTest`. **Order test-first**; failing run `7f66de266` compile failure (log
   `.../pm-core,pm-workflow/maven-2026-12-15-082656.log`), passed at `cc9d58882` (log
   `.../pm-workflow/maven-2026-12-15-082913.log`). Commit `cc9d58882`.

The D3 design choices are recorded in ADR `workflow-epic/008`: epic-scope withdrawal via `TaskProtocol.endEpic` and
the `cancel` request kind, `EpicScopeEnd` composed beside `PlanEndActs`, and the integrity abort writing the machine
status only.

**Build** — after merging `origin/main` (`5454b6ae9`) and refreshing the schema digest pin (`0a331017c`):
quality gate (`verify -Ppre-commit -pl pm-core,pm-workflow -am`) 12,175 tests, log
`.plan/local/plans/NO_PLAN/build-results/pm-core,pm-workflow/maven-2026-12-15-160035.log`; coverage (`verify -Pcoverage
-pl pm-core,pm-workflow -am`) 12,175 tests, log `.../pm-core,pm-workflow/maven-2026-12-15-160343.log`; `verify -pl
pm-core,pm-workflow -am` 12,175 tests, log `.../pm-core,pm-workflow/maven-2026-12-15-160517.log`; module tests
(`package -pl pm-core,pm-workflow,pm-runtime -am`) 16,344 tests, log
`.../pm-core,pm-workflow,pm-runtime/maven-2026-12-15-160644.log`; test compile (`package -DskipTests`) log
`.../default/maven-2026-12-15-161057.log`. Pre-commit produced no rewrite at the final head. CI green at `0a331017c`
(all 20 checks and SonarCloud Code Analysis success). The initial CI run at `b64b88403` failed `ConfigFileKindPinTest`
because `origin/main` had added the schema digest pin after the branch base; the merge and pin update fixed it.

**Sonar** — read at `0a331017c` is a measured `count_status: confirmed` with **0** open issues and 0 hotspots
(`analysis_revision = head_revision = 0a331017c62e60f1f928c6d785a06a59f7d7c867`), new-code quality gate `ok`;
`sonar-gate` merge_allowed true, reason `no_open_issues`. Earlier new findings on the epic changes were fixed in
`6c48b37a6`.

## Personas and skills

`persona-implementer` for D1–D3 production code and tests; `persona-code-reviewer` for all three self-review rounds
and the CodeRabbit findings; skills `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`,
`javadoc` per deliverable. No skill was added for surface drift: the only unexpected test file is
`pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`, added on `main` after the branch base to
pin schema digests, whose PIN was refreshed for the changed `epic.schema.json`.

## Hypotheses

- D1: no completion-review member in `epic.schema.json`/`EpicHeader`, archive path unbuilt, `EpicActGuard` exists —
  **confirmed**; archived as D1.
- D2: `EpicNextWork` already holds archive outcomes and `selectArchiveOutcome`, no `EpicLedgerResolver`/`LandingOutcome`
  — **confirmed**; ports declared in `core.spi`.
- D3: the epic half of `ScopeEnd` is the `PlanEndActs.endEpic` stub and `WorkerEndPort` has only plan-scoped kinds —
  **confirmed**; decision recorded in ADR `workflow-epic/008`.

## Findings

- **Self-review round 1** (12 findings): fixed in `574ea5636` (after-move resume across UTC dates, terminal status
  bindings, no `WorkerEndPort` shim, settle caller link, completion-review orchestration wiring, schema parity
  assertions, register read, refused plan ends, archived-epic refusal cause; minor tests/docs/traceability).
- **Self-review round 2** (9 findings): fixed in `9d3772def` and `17a1b609f` (archive lock read-check-update, cancel
  precheck, completion-review assembly wiring, binding-clearing test, single register snapshot, stale Javadocs, R20
  literals, state-catalogue surface).
- **Self-review round 3**: medium precheck header-write and vacuous binding assertions fixed in `5d3d5cd63`;
  R20 fixture literals and the state-catalogue surface delta accepted as recorded (R05-permitted surface delta,
  existing module fixture style); open none. Pre-commit rewrite at `d712ef364`.
- **CodeRabbit** (required, `quota_limited`, `review_complete_after_handling: true`): qualifying review on record at
  `6c48b37a6` — one formal review and 19 inline threads, 0 body findings. All 19 threads were replied to and then
  resolved. Fixed in `b64b88403`: model-work guard wording (task-offer protection listed as owed), completion-review
  test valid-JSON missing verdict and assertion, generated review instant, refused listing adds
  `register_unreadable`, header date matches archived directory, cancel reads persisted terminal reason with a
  same-instance after-integrity test, foreign epic id refused `UNKNOWN_SCOPE` with test, report acceptance markers
  set only after `ReportSink` accepts, nullable test parameters, enum-derived parameterized running statuses,
  generated test ids/instants/reasons/settings, and `@UtilityClass` on `TaskFixturesBridge`. Answered with a stated
  reason (not changed): hand-written codec member lists guarded by the parity test (`EpicHeaderCodec`), durable
  audit intent for the ledger-side move and persisted multi-stage retry for integrity side effects (both need a
  durable protocol beyond this engine act; assembly owns retry), and a durable through-entry timestamp (header schema
  records only review time and verdict; a schema change would exceed this plan's decision). These four are recorded
  in the progress file and in Residue below.
- **Sonar**: new-code findings cleared in `6c48b37a6`; final read is 0 confirmed, gate `ok`.
- **Reviewer triggers**: CodeRabbit refusals on quota at 2026-12-15T10:17:23Z on `d712ef364`, 11:50:11Z and
  13:31:50Z on `6c48b37a6`, each retry after the policy's 90-minute wait; it reviewed `6c48b37a6` after the waits.
  Sourcery (optional) refused at 10:17:34Z on `d712ef364` because the diff exceeds 150,000 characters.
- **Review gate** at final head `0a331017c`: `merge_allowed: true`, reason `all_handled`; 0 unresolved threads, 0 body
  findings, required reviewer `coderabbit` satisfied.

## Build server

Setup preflight and every build resolved `in_process_fallback` with reason `unreachable` (`in_process_fallback` only,
no daemon long-poll, no launch-fault retry, no killed job). The full package run before the final merge reached the
untouched `pm-provider-git` host-gpg failure and was replaced by the module-set `package -pl pm-core,pm-workflow,pm-runtime
-am` run above, which is green.

## Operator questions

none asked. No free-text operator messages. Mailbox reads #1, #2 and #3 all returned `mailbox_state: no_mailbox`,
`delivery_state: never_delivered`, count 0 (a could-not-look, not an empty mailbox claim); with no delivered item there
was nothing to disposition.

## Rule check

`guard: none on this harness (unenforced)` — nothing was enforced by a tool-call guard, so no guard-log line is
claimed. Every build went through `plan-marshall:build-maven:maven` (mechanism `in_process_fallback` each time), every
CI action and PR write through `plan-marshall:tools-integration-ci:ci`, Sonar through the Sonar provider verbs, and
every script through the executor notation. `spec_source: ledger_worktree`; `executor-skew: match` at session start
(executor 0.1.2266, lane 0.1.2266), while the landing-time resolve reports executor 0.1.2268. Rule breaks of my own:
shell `grep`/`find`/`sed`/`cat` and piped `head` calls were used for inspection and to append the progress file; all
repository edits went through Edit/Write and commits through git.

## Residue

1. **No durable audit intent for the ledger-side archive move** (CodeRabbit, `EpicCancel.java:167`). The archive move
   is not a `ScopeTransaction` target and `AuditSink` has no caller-owned durable intent store in `pm-workflow`; a
   failed append surfaces to the caller/assembly that owns retry. Follow-up.
2. **No persisted per-stage retry of integrity-abort side effects** (CodeRabbit, `EpicCancel.java:236`). A durable
   multi-stage protocol would exceed the spec's direct-entry requirement and R14's `core.store`/`pm-runtime` scope;
   the assembly owns retry. Follow-up.
3. **No durable through-entry timestamp** (CodeRabbit, `EpicThrough.java:120`). The header schema records only the
   review time and verdict; adding a member would change the schema member set outside this plan's decision.
   Follow-up.
4. **Codec member lists are hand-written** (CodeRabbit, `EpicHeaderCodec.java:93`). They stay guarded by
   `EpicHeaderSchemaParityTest`; build-time derivation would add a generator and change the established codec pattern
   beyond this plan's scope. Declined.
5. **Owed outside** (unchanged from the spec): the routes `POST …/archive`, `POST …/cancel` and
   `pm-operator epic cancel <epic_id> --reason …` (`plan-marshall-mcp`, `pm-mcp-clients`); the message-catalogue texts
   of `epic.through` and `epic.ended` (kinds registered in `ReportKind`); the archive/landing job wiring in the
   assembly; the worker-end `cancel` cause mapping in `PLAN-CL-13`.
