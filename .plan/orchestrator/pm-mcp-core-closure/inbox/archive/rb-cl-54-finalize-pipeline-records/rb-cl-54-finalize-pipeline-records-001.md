envelope_version=1
sender_type=plan
sender_id=rb-cl-54-finalize-pipeline-records
epic=pm-mcp-core-closure
kind=landing
created=2026-12-19T08:46:02Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-54-finalize-pipeline-records
epic=pm-mcp-core-closure
pr=#1083
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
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

# Landing report: PLAN-CL-54 finalize pipeline records

PR #1083 merged through the merge queue; merge commit `2c640a065e3176b24901b892df92c83bee1f0b94`; final pushed branch head before merge `bb380d53ce3c07e837f13118ff3cc48f47d313da`; worktree and local/remote branch removed; main switched and pulled to `2c640a065e3176b24901b892df92c83bee1f0b94`.

## 1. Deliverables

All Done-when evidence is in the PR body `## Test evidence` section; the final local gate logs are at pushed head `bb380d53c`. Pushed heads with local `module-tests` and `test-compile` runs include `bb380d53c` (module-tests `dc039654992a4ead8374eebc4af23b03.log`, 13937 tests; test-compile `4f12dc0138a94bd1b50becb21b8bdc9b.log`), plus earlier per-head runs at `c6ff30f63`, `b7197e7b3`, `30a2ffb5e`, `1f7f7988a`, `0abdd1137`, `1a358369a`, and `f9c715684` (logs in the run progress record).

- Re-read at head of `main` and name the commit — **met**; order `none`; no test; evidence the progress note names worktree base `origin/main` `a69fa7afc` (contains `820d9a5c` and drafting read `d9f4aa11`); no deliverable commit.
- D1 verdict currency and anchor obligation — **met**; order `test-first`; test `VerdictCurrencyEvaluatorTest`; failing run at base `820d9a5c`, log `pm-workflow/maven-2026-12-18-193453.log` (class absent, compile failure); commit `9627e9e77` (self-review/Sonar/CodeRabbit follow-ups through `bb380d53c`); final log `d81630aecb964510a9e468202c30a5d0.log`.
- D2 typed step records, firings and Phase-Exit Completeness — **met**; order `test-first`; tests `StepRecordTest`, `StepCompletionTest`, `WorkflowStatusCodecTest`; failing runs at `820d9a5c`, logs `pm-core/maven-2026-12-18-194536.log` and `pm-workflow/maven-2026-12-18-194604.log`; commit `785c066bb` (fixes through `bb380d53c`); final log `d81630aecb964510a9e468202c30a5d0.log`.
- D3 composite wait matrix and closed per-bot enumeration — **met**; order `test-first`; test `CompositeWaitEvaluatorTest`; failing run at `820d9a5c`, log `pm-workflow/maven-2026-12-18-195120.log`; commit `614d1a1a9`; final log `d81630aecb964510a9e468202c30a5d0.log`.
- D4 review-bot `full` verb remedy and title bound — **met**; order `test-first`; test `ReviewBotRemedyTest`; failing run at `820d9a5c`, log `pm-workflow/maven-2026-12-18-195309.log`; commit `93afd89d6`; final log `d81630aecb964510a9e468202c30a5d0.log`. Title bound reported **met by form** (`status.schema.json:355`, `metadata.pr_title` maxLength 72), no test; submit `pr_title:text[1..72]` owed outside.
- D5 landing message facts and validation — **met**; order `test-first`; test `LandingMessageTest`; failing run at `820d9a5c`, log `pm-workflow/maven-2026-12-18-195834.log`; commit `8660530c2`; final log `d81630aecb964510a9e468202c30a5d0.log`. Validator rules reported as held at `InputValidator.java:255` and `ConventionalCommitValidator`.
- D6 review-bot catalogue guards and first caller — **met**; order `test-first`; tests `ReviewBotCatalogueTest`, `ReviewBotRemedyTest`, `CatalogueLoaderTest`; failing run at `820d9a5c`, log `pm-workflow/maven-2026-12-18-200927.log`; commit `c1ab0385e`; final log `d81630aecb964510a9e468202c30a5d0.log`.
- Watch items done-when — **met**; order `none`; evidence: `PM-WATCH-PHASE-11`, `-21`, `-71`, `-79`, `PM-WATCH-DSL-11`, `PM-WATCH-HYP-8` rewritten to accurate remainders; `PM-WATCH-PHASE-27` rewritten never deleted; `PM-WATCH-PHASE-22` and `-23` restored with their specification links; `PM-WATCH-PHASE-62` deleted after both-direction `VerdictCurrencyEvaluatorTest` coverage; `PM-WATCH-EXT-45`/`-47` restored with accurate fixed-fixture wording and remaining entries; `PM-WATCH-PHASE-54` untouched.
- No claim outruns evidence — **met**; order `none`; evidence: self-review rounds 1-3, Sonar reads, CodeRabbit reviews/dispositions, and final quality gate/Sonar read recorded; PR body reflects final head and does not claim pre-commit green.
- Build at pushed head `bb380d53c` — coverage `verify -Pcoverage -pl pm-core,pm-workflow -am -Dsurefire.excludes=**/AsciidocLinkCheckerTest.java` **met** green 13937 tests (`d81630aecb964510a9e468202c30a5d0.log`); integration `verify -Pintegration-tests -pl pm-core -am` **met** green 21 tests (`178bc1c85f9d41eca867702f760920ad.log`); `test-compile` green (`4f12dc0138a94bd1b50becb21b8bdc9b.log`); `module-tests` green 13937 tests (`dc039654992a4ead8374eebc4af23b03.log`); `verify -Ppre-commit` **not met as written** only because of two pre-existing untouched `AsciidocLinkCheckerTest` hardening failures (9397 tests: 9369 passed, 2 failed, 26 skipped; log `bcd7aeaeeff1412f809ca9fe1109e062.log`; same failures present at base log `pm-core/maven-2026-12-18-163839.log`; no plan-caused failure). The global build caveat does not mark any of the six implemented deliverables unmet; all D1-D6 Done-when are met.
- Sonar gate on merged head — **met**; `read_open_issues` confirmed `open_issue_count: 0`, `analysis_revision` = `head_revision` = `bb380d53c`; `sonar-facts` lines recorded in facts; SonarCloud Code Analysis check success and quality gate passed.
- CI and reviews — CI green on final pushed head `bb380d53c` (all checks success including build matrix, integration tests, dependency review and SonarCloud Code Analysis; the only transient failure was an external Maven Central 429 on `quarkus-alignment`, rerun succeeded); `review-gate` returned `merge_allowed: true`, `all_handled`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`.

## 2. Personas and skills

- setup/build/merge: `persona-plan-marshall-agent` and `persona-plan-orchestrator` lane contract; no separate skill document loaded for this step.
- implement: per-deliverable `Persona: implementer` (`persona-implementer`). Domain skills named by the spec: D1 `java-core, java-lombok, java-null-safety, junit-core, cui-testing`; D2 `java-core, java-lombok, java-null-safety, junit-core, cui-testing`; D3 `java-core, java-null-safety, junit-core, cui-testing`; D4 `java-core, java-lombok, java-null-safety, junit-core, cui-testing`; D5 `java-core, java-null-safety, junit-core, cui-testing, javadoc, ref-asciidoc`; D6 `skills: none named`. The five initial skills (`java-core`, `java-lombok`, `java-null-safety`, `junit-core`, `cui-testing`) were loaded; `javadoc` and `ref-asciidoc` for D5 were not loaded separately.
- tests: `persona-module-tester` / `persona-integration-tester` conventions applied (assertion-message scan, generators, EasyMock, no new hand-written fakes); the persona skills were not loaded as separate documents beyond `junit-core` and `cui-testing`.
- documentation: `persona-documenter` conventions applied; ADRs/developer guides updated; skill not loaded separately.
- self-review and PR comment triage: `persona-code-reviewer` loaded by the self-review sub-agent across rounds; PR comments triaged and resolved.
- skills added for surface drift: none.

## 3. Hypotheses

- `PLAN-AR-09` D1 fits behind a narrow port — **confirmed**: `core.build.FreshnessGate.isBuildNeutral` has landed (`core/build/FreshnessGate.java:147-153`); `VerdictCurrencyEvaluator.BuildNeutralPort` is tested with EasyMock.
- Task 7's `pr_title` has no in-repo carrier beyond the status member — **confirmed**: no production code reads `metadata.pr_title` and no production schema validator enforces the 72-character bound; title bound is met by form in `status.schema.json:355`; submit is owed outside.

## 4. Findings

- Self-review round 1: fixed skipped head anchor/position, literal `plan_footprint` matching, step-level head propagation, fnmatch escapes, 40/64 head form, proposal code-point bounds, package-private `completeFiring`, `Decision` interruption constituent/fate, non-tautological matrix/bot-table oracles, restored/rewritten watch entries, doc/ADR successor wording and owed `BuildNeutralPort` adapter row, bot-kind/implementation schema parity; commit `f895e7c34`.
- Self-review round 2: aligned 40/64 head patterns across codec/evaluator/schema and pin, non-hex/wrong-length/64 tests, restored watch links/remainders, `waiver_ref_unexpected`, assertion-message fixes; commit `b7197e7b3`.
- Self-review round 3: info-only wording fixes; commit `30a2ffb5e`; self-review clear before PR.
- Sonar rounds: 56 open new-code issues on first head fixed in `e9f9f1b4e`; 10 remaining fixed in `90987d232`; 1 remaining fixed in `c0b3ff529`; final head 0 confirmed. Another Sonar issue S6880 on `bb380d53c` fixed in `bb380d53c` (switch expression in glob validation) and final read 0.
- CodeRabbit first review at `1f7f7988a`: 5 inline findings — per-anchor diff map, `WAIVED` historical anchor restore, leading-literal `]` bracket handling, `auto_on_push` full-trigger refusal, and test `Set.of` collision — all fixed in `a045edd43`; review-body architecture finding on skipped preservation and 10 additional comments answered in PR comment `7862564327` with fixes for generator schema derivation, owed-outside table placement, `decision.preserves()`, core `AnalysisStatus`, mapping keys from `BotState.values()`, and EXT-45/47 `Remaining::` entries; reasoned deferrals recorded for skipped preservation (preserved verdict performs no new completion; owed wiring), positional evidence return, and bot enum generation. All 5 threads replied/resolved.
- CodeRabbit second review at `1a358369a`: inline `satisfiesBarrierPredicate` settled-firing check, glob validation skipping bracket classes, and review-body architecture finding on step-only anchor loss across reopening — fixed in `f9c715684` with tests and thread replies/resolutions; second-review body answered in PR comment `7863574783`.
- Optional Sourcery: refused for pull-request size (150,000 diff characters) on all triggers; optional, no re-trigger requirement; recorded.
- CI: one transient `quarkus-alignment` failure on `0abdd1137` from Maven Central HTTP 429 fetching Quarkus BOM; rerun of workflow succeeded.
- Build caveat: two pre-existing untouched `AsciidocLinkCheckerTest` hardening failures remain in local pre-commit runs (same at base `820d9a5c` log); reported, not changed.

## 5. Reviewers

- `coderabbit` (required, quota_limited, review_complete_after_handling): reviewed head `1f7f7988a` at 2026-12-19T06:35:35Z (qualifying review `6422080817`, `kind=reviewed`), re-reviewed `1a358369a` at 2026-12-19T07:56:40Z; final head `bb380d53c`; all findings handled, threads resolved, `review-gate` `all_handled`, merge allowed under `review_complete_after_handling`. Trigger/retry history: initial trigger `@coderabbitai review` 21:30:47Z; rate-limited retries after 90-minute waits at 00:20:31Z, 01:51:42Z, escalated `@coderabbitai full review` 03:22:55Z, 04:54:44Z, and 06:26:07Z (all refusal times and next-trigger times recorded in progress).
- `sourcery` (optional, quota_limited): refused with hard size quota (`pull request is larger than the review limit of 150,000 diff characters`) at 21:30:24Z, 21:30:56Z, 07:06:21Z, and 07:48:08Z after triggers 21:30:51Z, 07:06:16Z, 07:48:03Z; silent/refused, not required.

## 6. Operator questions

None asked. No free-text operator messages.

## 7. Rule check

- Guard: `guard: none on this harness (unenforced)`.
- `executor-skew`: `match` (executor 0.1.2304, lane 0.1.2304).
- Spec read: `spec_source=ledger_worktree`; no `spec_differ` marker.
- Rule not fully kept: the shell/file-search rule — several shell calls used pipes and shell `grep`/`head`/`sed`/`cat`/`ls` read-class operations instead of only the Read/Grep/Glob tools (including historical steps before the last compaction); no repository files were modified by those reads.
- Persona skills for implementer/module-tester/integration-tester/documenter were not loaded as separate skill documents (only the five domain skills and the reviewer persona in the self-review sub-agent were loaded); their conventions were followed.
- Read-only external HTTP lookups were made to public SonarCloud and GitHub APIs for raw issue messages and the review body; all repository file access stayed inside the repository, and all CI/PR actions used `plan-marshall:tools-integration-ci:ci`.
- No other section-1 rule broken: commits carry the required trailer, no force push/stash/rebase, base branch merged (never rebased), `.plan` writes limited to temp/progress/landing/ci bodies/one inbox message, PR body has no attribution footer, base-evidence worktree removed clean before landing, no `sleep` used.

## 8. Build server

Setup preflight: `ready`; every routed build used mechanism `daemon_longpoll` with `serialization=daemon-scheduled`; no `in_process_fallback` and no degraded/fallback retries. Normal build failures happened (two early compile failures before the first green targeted test, repeated pre-commit failures on the two pre-existing `AsciidocLinkCheckerTest` cases, and the CI `quarkus-alignment` external 429 rerun) and none was a routing fallback. `runtime_stamp_reason` absent; runtime stamp resolved at landing: harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, plugin_version `unknown`, executor_version `0.1.2304`. No killed jobs.

## 9. Residue

- Two pre-existing `AsciidocLinkCheckerTest` hardening tests fail on this host (unchanged from base); local pre-commit is red only on those.
- Sourcery optional review refused on pull-request size; no sourcery verdict.
- Owed outside: `plan-marshall-mcp` units/states/routes for `finalize.create-pr`, `finalize.land-message`, wait region, `BuildNeutralPort` adapter over `core.build.FreshnessGate.isBuildNeutral`, head-read wiring for `done`, merge-base/diff-summary read adapter, five-argument `ConfigHash.compute` call, `EffectiveConfiguration.catalogues` population; and the `pr_title:text[1..72]` submit bound.
- Deferred integration concerns recorded in PR comments: preservation path/wiring for skipped verdicts, positional decision evidence return, and schema-derived bot enum generation.
