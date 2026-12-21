envelope_version=1
sender_type=plan
sender_id=rb-cl-38-quorum-roles-calibration-and-corrections
epic=pm-mcp-core-closure
kind=landing
created=2026-12-21T16:42:03Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-38-quorum-roles-calibration-and-corrections
epic=pm-mcp-core-closure
pr=#1141
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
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

# Landing report — PLAN-CL-38

## 1. Deliverables

- Done-when: re-read first at the head of `main` (drafting `d9f4aa11`, drop what settled, name the commit) — met; order `none`. The head read was `7a5d9a50e`; settled items from `PLAN-CL-36` (`a2ab99cdc`, #869), `PLAN-CL-37` (`e3ce8f650`, #1129), `PLAN-CL-34` (`f61e4f525`) and `PLAN-CL-33` (`289177514`) were recorded in the progress file. (PR #1141 Test evidence.)
- Done-when: D1–D4 behaviours fail at `d9f4aa11` — met; order `test-first`. Failing run at `d9f4aa11`: `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-21-084848.log` and `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-084922.log` (compile-red, no calibration code exists there); per-deliverable red runs at `7a5d9a50e` (`081505`), `0e3ae39d4` (`083023`) and `9c8bd2d48` (`083512`). Tests: `DecisionCalibrationReaderTest` (6), `QuorumCalibrationRunTest` (12), `QuorumCalibrationValidityTest` (13), `LiveCorrectionsTest` (13), `CalibrationCheckTest` (13). Commits: D1 `e2bd1aa02`, D2 `0e3ae39d4`, D3 `9c8bd2d48`, D4 `927663287`. (PR #1141 Test evidence.)
- Done-when: D4 row `decision-quorum-and-calibration` reads `done` without a link and `doc/plans/decision-quorum-and-calibration.adoc` is deleted — met; order `none`; commit `927663287`. (PR #1141 Test evidence.)
- Done-when: no claim outruns evidence; shipped roles/records, release calibration, run commands and clients listed as owed — met; order `none`; the owed list is under Owed outside and in the Residue section. (PR #1141 Test evidence.)
- Done-when: `verify -Ppre-commit`, `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green — met; order `none`. Final-head (`9ecc972c3`) logs: quality-gate `pm-workflow -am` `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-155557.log` (15,359 tests) and remaining modules `.plan/local/plans/NO_PLAN/build-results/pm-runtime,pm-corpus,pm-providers/pm-provider-git,pm-providers/pm-provider-http,pm-providers/pm-provider-ci,pm-providers/pm-provider-github,pm-providers/pm-provider-gitlab,pm-providers/pm-provider-forgejo,pm-providers/pm-provider-sonar/maven-2026-12-21-160119.log` (7,140); coverage `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-160907.log` (15,359), `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-git,pm-providers/pm-provider-http,pm-providers/pm-provider-ci,pm-providers/pm-provider-github,pm-providers/pm-provider-gitlab,pm-providers/pm-provider-forgejo,pm-providers/pm-provider-sonar/maven-2026-12-21-161126.log` (2,298), `.plan/local/plans/NO_PLAN/build-results/pm-runtime,pm-corpus/maven-2026-12-21-161316.log` (4,842); integration `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-21-161715.log` (21). (PR #1141 Test evidence.)
- Done-when: Sonar open-finding read at the head is `0` or operator-selected and the quality gate is green before ready — met; order `none`. At `9ecc972c3`, `read_open_issues` confirmed `0` open issues and `0` security hotspots; `gate-status` OK (84.4% new-code coverage); `sonar-gate merge_allowed: true reason: no_open_issues`; no dismissal was needed. (PR #1141 Test evidence.)
- Done-when: D5 two-question revisit cases (alpha/beta no correction; first different exactly one; both differ exactly one) — met; order `test-first`. Tests: `AdjudicationRecordTest.revisitJudgedOncePerSet` (three parameterized cases); failing run at `e3ce8f650` in `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-085259.log` (2 failures; the earlier test method names were `revisitComparesFirstPartOnly` and `bothQuestionsDifferentAddOneCorrection`), red at parent `927663287` in `084238.log`, green in `084348.log`; fix commit `84e003457` (revisit logic `927663287`). (PR #1141 Test evidence.)
- Done-when: none-fits-and-later decision-log assertion fails when the production path appends a line — met; order `mutation-after`. Mutating the production-path probe failed `NoneFitsAndLaterTest.laterConsumedByRecordPathChangesNoLog` and `noneFitsConsumedByRecordPathRevisesQuestionLog` in `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-21-084435.log`; mutation reverted, green in `084507.log`; fix commit `84e003457`. (PR #1141 Test evidence.)
- Done-when: the test no longer swallows `IllegalStateException` and the ADR number is unique — met; order `none`. `NoneFitsAndLaterTest` uses `assertThrows(IllegalStateException.class, write::commit, ...)`; `workflow-decision/011` is unique in `pm-workflow/doc/adr/workflow-decision/`; commit `84e003457`. (PR #1141 Test evidence.)

Per-head test runs: `e2bd1aa02`/`0e3ae39d4`/`9c8bd2d48`/`927663287`/`84e003457`/`1684d4fad` targeted red/green runs as recorded in `progress.md` (logs `081505`, `081625`, `082715`, `083023`, `083140`, `083512`, `083753`, `084238`, `084348`, `084435`, `084507`, `084848`, `084922`, `085259`); `08ac4f06e` targeted green `102605.log`; `f6f6b8fc5` quality-gate `102656.log` (15,092), coverage `103106.log` (15,092); `b63403499` quality-gate `141506.log` (15,287), coverage `142011.log` (15,287), remaining quality-gate `142209.log` (7,140), coverage `142933.log` (2,298)/`143116.log` (4,842), integration `143518.log` (21), CI green; `6aa42f415`/`676f49f61` quality-gate `145127.log` (15,296), coverage `145651.log` (15,296), integration `145904.log` (21), CI green; `9ec1ab0a3` quality-gate `151034.log` (15,296), coverage `151540.log` (15,296) (CI build failed on unrelated flaky `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` in `pm-runtime`); `3a91ec4f8` quality-gate `153012.log` (15,298), coverage `153608.log` (15,298), CI green; final merged head `9ecc972c3` quality-gate `155557.log` (15,359), remaining `160119.log` (7,140), coverage `160907.log` (15,359)/`161126.log` (2,298)/`161316.log` (4,842), integration `161715.log` (21), CI run `50839742748` green.

## 2. Personas and skills

- Orchestration and planning: `persona-plan-marshall-agent` applied for setup, scope, evidence and lane discipline.
- Deliverables D1–D5: `Persona: implementer` from the spec; production code followed `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing` and, for D4 documentation, `pm-documents:ref-asciidoc` (the first six were read before the outline and recorded in the progress file).
- Self-review rounds 1–3 and PR-comment triage: `persona-code-reviewer` loaded as a standard in the self-review sub-agent and applied with its adversarial-refute lenses by the main context.
- Global skills: none declared. Surface drift: none; `skills added: none`.

## 3. Hypotheses

- HYPOTHESIS: the corpus owner had already built a reader for `decision-kind:<kind>` items — refuted at `7a5d9a50e`; no reader existed in `pm-*/src/main`, so this plan defines `CalibrationCorpus` (`pm-core/src/main/java/de/planmarshall/core/role/qualification/CalibrationCorpus.java`) and reads it through the port in `QuorumCalibrationRun`.
- HYPOTHESIS: a decision's corrections are readable from the decision log as `corrected` lines and archived plans through the plan location — confirmed; `DecisionLog.Lines.records()`/`DecisionLog.read()` (`pm-core/.../store/DecisionLog.java:76-94,190-195`) expose the records and `ProjectDecisionLogs` reads `plans/`, `archive/` and `epics/` (`pm-workflow/.../decision/ProjectDecisionLogs.java:56-99`).
- OBSERVED claims confirmed at head: `max_false_auto_percent` bound `0..10` with default `5`; `qualification.skip_decisions` exists; no calibration code existed at `d9f4aa11`.

## 4. Findings

- Self-review round 1: L3-1 advisory revision-2 record counted in the window, M-2 nullable return, M-3 harness close on refused runs, M-4 DecisionLogs doc, T-1 weak tests — all fixed in `08ac4f06e` (with new red→green tests and red log `102530.log` → green `102605.log`). Round 2: no open defects. Round 3: no open defects after the Sonar refactor.
- CodeRabbit review 1 (`b63403499`, 14:27): 3 inline threads (usage lost on unoffered choice; unvalidated choice branch keys and >500 rationale; question text outside 10–500) — fixed in `6aa42f415`/`676f49f61`, threads replied and resolved; 5 architecture findings (zero auto-share accepted; role resolution drift; duplicate plan log on archive; incomplete history; unreadable log escaping typed escalation) — fixed in `6aa42f415` and hardened in `3a91ec4f8`; 11 additional comments (generator/fixture hygiene, ADR package, derived kinds, derive voters) — addressed in `6aa42f415` and `3a91ec4f8`.
- CodeRabbit review 2 (`9ec1ab0a3`, 15:25): 4 inline findings (moved plan marked collected; rounded-zero auto-share false rejection; duplicate generated role names; declaration type check) — fixed in `3a91ec4f8` and threads replied/resolved; 3 architecture findings (archive handoff, discovery failure, unreadable project record) — fixed in `3a91ec4f8`.
- Sonar: 36 open new-code code smells at `08ac4f06e` — fixed in `f6f6b8fc5`; 3 `java:S7467` unnamed-catch smells at `676f49f61` — fixed in `9ec1ab0a3`; final read at `9ecc972c3`: `0` open issues, `0` hotspots.
- CI: green on the heads `08ac4f06e`, `f6f6b8fc5`, `b63403499`, `6aa42f415`/`676f49f61`, `3a91ec4f8` and `9ecc972c3`; head `9ec1ab0a3` hit an unrelated flaky `SpeechTranscriptionTest.interruptedWaitRemovesStderrFile` in `pm-runtime`, rerun and next head green.
- `review-gate` reports `review_body_findings_total=0` for CodeRabbit's newer review-body layout; all rendered review-body findings were nevertheless triaged and fixed as above.

## 5. Reviewers

- `coderabbit` (required, `quota_limited=true`, `review_complete_after_handling=true`): refused at `08ac4f06e` and `f6f6b8fc5` for 324 files > 100-file limit; quota notice at 11:09:30Z, waited 90 minutes and re-triggered at 12:40, refused again for file size; operator selected splitting the mechanical rewrites to PR #1144 (`skip-bot-review` label), merged at `0395cddc2`; CodeRabbit then reviewed `b63403499` at 14:27 and `9ec1ab0a3` at 15:25. All its findings were handled; review-gate at `9ecc972c3` reports `merge_allowed: true reason: all_handled`, required review satisfied; qualifying review covers `9ec1ab0a3` and its findings are handled, so no re-trigger was posted for the final merge head per `review_complete_after_handling`.
- `sourcery` (optional, `quota_limited=true`): refused at `08ac4f06e` because 324 files > 300-file limit; skipped thereafter; not gating.

## 6. Operator questions

- One question-tool call: "Required reviewer CodeRabbit cannot obtain a review on PR #1141 at head f6f6b8fc5: ... How should the run proceed?" Options: (1) "Operator waives CodeRabbit review and authorizes merge queue"; (2) "Split mechanical rewrites into a separate chore PR"; (3) "Stop here, leave PR open". Selected: **"Split mechanical rewrites into a separate chore PR"**. Free text accompanying the selection: "and the mechanical rewrites pr should use skip-bot-review as pr label" — followed with label `skip-bot-review` on PR #1144.
- No other question-tool calls and no other free-text operator messages.

## 7. Rule check

- `guard: none on this harness (unenforced)` (`guard: none`, guard_log `.plan/temp/guard.log`); there is no guard record to take an "all kept" answer from.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ`. Executor skew: `match` (executor `0.1.2304`, lane `0.1.2304`).
- No session restarts, no killed sub-agents, no re-dispatch; self-review sub-agent rounds 1, 2 and 3 all completed.
- Run deviations reported by the run's own actions: early shell `ls`/`wc`/`grep` file inspection and one inline Python edit; shell `cp`/`install`/`rm`/`chmod` for the base-sha evidence test copies/restores; `LANG=C.utf8 LC_ALL=C.utf8` override for the pre-existing locale-sensitive `PathConfinement`/`AsciidocLinkChecker` tests; shell output redirection of `ci pr comments` into `.plan/temp/cl-38-review-comments.txt` to read the full CodeRabbit body; raw `git branch switch`/`cherry-pick` in the worktree for the separate chore PR #1144; `git worktree remove` as the cleanup step prescribes. No guard refusal was raised because no guard is installed.

## 8. Build server

- Setup preflight and landing resolve: `build_server: down`, reason `unreachable` (`build_server_reason: unreachable`).
- Mechanism: `in_process_fallback` for every build; `daemon_longpoll` count 0; no routed build reached the daemon.
- Fallback: every build reported `resolved build ... mechanism=in_process_fallback reason=unreachable`; no launch-fault retry and no degraded daemon job. One early full-reactor `verify -Ppre-commit` hit the 570s local bound after 16,329 tests passed at `pm-provider-github`; the gate was run as per-module green runs instead (`094236`/`092332`/`094550`). No daemon-killed job.
- Runtime stamp: harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, plugin_version `unknown`, executor_version `0.1.2304`; no `runtime_stamp_reason` was present.

## 9. Residue

- Merged through the merge queue: PR #1141 merge commit `a552a5aea642e508068028c8b10d936eeedb3142`; split chore PR #1144 merged at `0395cddc243b617eb65a07cc0022f500269635fc`; feature/chore branches pruned; worktree removed; main pulled to `a552a5aea642e508068028c8b10d936eeedb3142`.
- Open items: none inside this repository. Owed outside: shipped `quorum-a`/`quorum-b` artifacts and skills; shipped records under `classpath:/roles/qualification/decisions/` and release calibration on the release corpus; setup run's consent prompt; `pm-operator roles qualify --decisions` and `roles show --decisions` (`plan-marshall-mcp`); clients' roles view (`pm-mcp-clients`); corpus export tagging items (`pm-operator decision-log export`, `PLAN-CL-32`).
- Build server remains down/unreachable at the landing read; guard is none on this harness.
