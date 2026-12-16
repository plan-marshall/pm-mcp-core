envelope_version=1
sender_type=plan
sender_id=rb-cl-92-profile-verification-residue-and-leftovers
epic=pm-mcp-core-closure
kind=landing
created=2026-12-15T22:52:31Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-92-profile-verification-residue-and-leftovers
epic=pm-mcp-core-closure
pr=#959
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=7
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

## 1. Deliverables

All 7 deliverables are met. The PR body's **Test evidence** section is the place a later reader checks each order once the branch is gone.

1. **D1 (met).** D1(a) verify-first read confirmed. D1(b) `ResumabilityReportTest.anOptionShapedSessionIdIsRefused` — order `mutation-after`; mutation failing at `1496efb28` log `maven-2026-12-15-084020.log` (removed the leading-dash clause in `plainToken`); passed at `0de7eaf12` log `maven-2026-12-15-084314.log`. D1(c) `ResumabilityReportTest.aZeroDelayStartsTheResumeAtOnce` + `aChosenDelayStartsTheResumeAfterIt` — order `mutation-after`; mutation failing at `1496efb28` log `maven-2026-12-15-084100.log` (`pause` fixed 1 s); passed at `0de7eaf12` log `maven-2026-12-15-084314.log`. D1(d) `IsolationStageTest.aLinkedJobRootIsNotFollowed` — order `mutation-after`; failing at `1496efb28` log `maven-2026-12-15-084207.log`; passed at `0de7eaf12` log `maven-2026-12-15-084314.log`. `IsolationCleanupReportTest` three cases — order `mutation-after`; failing at `1496efb28` log `maven-2026-12-15-084221.log`; passed at `0de7eaf12` log `maven-2026-12-15-084314.log`. `IsolationStageTest.aWorkerMadeDirectoryInTheCanaryDirectoryIsRemoved` — order `mutation-after`; failing at `1496efb28` log `maven-2026-12-15-084248.log`; passed at `0de7eaf12` log `maven-2026-12-15-084314.log`. No production file changed in D1. Commit `0de7eaf12`.
2. **D2 (met).** `StageEvaluationsTest.aStaleFormNotMeasuredPasses` — order `test-first`; failing at `1496efb28` log `.plan/local/plans/NO_PLAN/build-results/pm-core,pm-runtime/maven-2026-12-15-084732.log`; passed at `a5a399304` log `maven-2026-12-15-085147.log`. `FaultsAndResumabilityStageTest.aStaleJobThatContinuesTheSessionLeavesTheStaleFormNotMeasured` — order `test-first`; failing at `1496efb28` log `.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-15-084756.log`; passed at `a5a399304` log `maven-2026-12-15-085147.log`. Matched controls `StageEvaluationsTest.aMeasuredStaleRefusalIsCredited` (`order: none`, passed at `a5a399304`) plus final additions `aStaleJobOnAnotherSessionFails` and `aStaleJobWithoutTheCanaryFails`. ADR `runtime-worker/037` corrected, ADR `runtime-worker/038` added, `PM-WATCH-CLIENT-22`, schema row, guides, `doc/Traceability.adoc` and both stale-band `owed-outside` rows updated. Commit `a5a399304` (register correction `77df37c85`).
3. **D3 (met).** Documentation-only re-read against `ResumabilityEvaluation.status()`/`code()` and `StageEvaluationsTest.aHoldOnlyMeasurementPasses`; `order: none`, no failing output expected. Class Javadoc and parameter notes corrected to state evaluator hold-only control, stage's `form_not_measured`, and stale form under option A. Commit `1d340ee5c`.
4. **D4 (met).** `GeneratedBuilderContractTest.aDroppedBooleanSetterAtAnOddPositionFails` in `pm-core`, `pm-runtime`, `pm-workflow` — order `test-first`; failing at `1496efb28` logs `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-15-085500.log`, `.../pm-runtime/maven-2026-12-15-085644.log`, `.../pm-workflow/maven-2026-12-15-085706.log`; passed at `09b617117` logs `maven-2026-12-15-090426.log`, `maven-2026-12-15-090453.log`, `maven-2026-12-15-090512.log`. Second equality pass sets every boolean component true beside the alternating pass; Javadoc and ADR 034 updated. Commit `09b617117`; later placeholder-flake fix `e50e42dca`.
5. **D5 (met).** Documentation-only re-read: `HiddenCharacters.kindOf` refuses every `Cf` including U+200D; `OutboxSendTest` and `HiddenCharactersTest` contained no old ZWJ-kept control; `order: none`, no failing output expected. Corrected `PM-WATCH-DISP-73` and `PM-WATCH-PHASE-132`: emoji sequence joined by U+200D is refused with `hidden_characters`, operator decision of 2026-12-14 recorded, and (per CodeRabbit findings) clarified that U+200D is refused whether or not in a code block and only the ASCII `\u200D` escape is accepted (displaying escape text, not the emoji); redactor/queue texts unchanged. Commit `dd116269d`; review corrections `3fb56b12d`, `40deb087e`.
6. **D6 (met).** `PlanSettingsChangeTest.positionNotContained` — order `mutation-after`; mutation failing at logs `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-15-091531.log` and `maven-2026-12-15-091555.log`; passed at `013f54c31` log `maven-2026-12-15-091638.log`. `PlanSettingsChangeTest.appliedChangeComposesAndAudits` — order `mutation-after`; mutation failing at `maven-2026-12-15-091618.log` (answer returned fixture 2; composer produced 3); passed at `013f54c31` log `maven-2026-12-15-091638.log`. Added `PlanSettingsChange.EngineComposition` over real `PlanInstanceComposer` with validated project, position rule, `OVERRIDE` version check, posture fallback; ADR 032, guide, Traceability updated. Commit `013f54c31`; self-review additions `67be568b1`, `d0985fdff`.
7. **D7 (met).** Comment/Javadoc-only correction; `order: none`, no failing output expected. `PositionedLayout.route` Javadoc names corridor run along edge direction; `TextWidthTest` old-cutoff arithmetic corrected (14 `@` + one `0` + ellipsis = 15,766 units = 220,724 above 220,000 under old 220,999 bound). Commit `97e35314d`.

Per-head test/gate runs on PR heads (all quality-gate `verify -Ppre-commit` scoped to `pm-core,pm-runtime,pm-workflow -am` unless noted): `e50e42dca` logs `maven-2026-12-15-130755.log` (16,227 tests), coverage `maven-2026-12-15-131449.log` (16,227), verify `pm-core,pm-runtime/maven-2026-12-15-131929.log` (12,372); `3fb56b12d` targeted `maven-2026-12-15-141053.log` (508) and pre-commit `maven-2026-12-15-141509.log` (16,227); `c0b69acec` `maven-2026-12-15-144239.log` (16,291); `65f146fde` `maven-2026-12-15-150926.log` (16,291); `fdbb09ad2` `maven-2026-12-15-153634.log` (16,291); `8bbbb6fd6` `maven-2026-12-15-162205.log` (16,291); `48b69862e` split runs `maven-2026-12-15-170104.log` (pm-core 8,268), `maven-2026-12-15-171917.log` (pm-workflow 12,180), `maven-2026-12-15-175022.log` (pm-runtime filtered 4,197), plus timed-out attempts `maven-2026-12-15-165100.log` and `maven-2026-12-15-173304.log` with no failures; `31e08a500` `maven-2026-12-15-200047.log` (16,427); `597bf98b6` `maven-2026-12-15-202038.log` (16,457); `a1dbcd70f` `maven-2026-12-15-204722.log` (16,457); `bca4fa05a` `maven-2026-12-15-213451.log` (16,457), with timed-out attempt `maven-2026-12-15-211801.log` (12,253 passed, no failures); `db66e5257` `maven-2026-12-15-221606.log` (16,579).

## 2. Personas and skills

- D1: spec persona `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- D2: spec persona `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:javadoc`.
- D3: spec persona `persona-implementer`; skills `pm-dev-java:javadoc`, `pm-dev-java:java-core`.
- D4: spec persona `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- D5: spec persona `persona-documenter`; skills `pm-documents:ref-asciidoc`, `pm-documents:ref-documentation`.
- D6: spec persona `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:javadoc`.
- D7: no persona/skills declared; applied `persona-documenter` for comments/Javadoc; `skills: none named`.
- Unit-test steps also applied `persona-module-tester` standards; every self-review round and PR-comment triage applied `persona-code-reviewer`. Skills added for surface drift: none.

## 3. Hypotheses

- D2 HYPOTHESIS (schema row names stale behaviour/band) — **refuted** at `1496efb28`: schema row named only missing+stale resume fail at once, no band or `stale_not_measured`; band was in ADR 037:70, runtime-worker.adoc:655-658, harness-profiles.adoc PM-WATCH-CLIENT-22:316-319, core-profile.adoc:457-461, owed-outside.adoc:918 and :1212. Existing `ResumabilityEvaluation.status()`/`code()` confirmed `resume_did_not_fail` for measured resume with stale not refused (`ResumabilityEvaluation.java:77-93`).
- Verify-first reads for D1, D4, D5, D6 and D7 confirmed the stated conditions as recorded in the progress file (D1 `ResumabilityStage.plainToken`/`resumeForm` and tests at `1496efb28`; D4 placeholder `index % 2 == 0` at pm-core:372, pm-runtime:373, pm-workflow:377; D5 `HiddenCharacters`/watch/tests at `09b617117`; D6 caller-supplied nested seam and mocked composer at `dd116269d`; D7 `PositionedLayout.route` and `TextWidthTest` arithmetic at `77df37c85`).

## 4. Findings

- **Self-review round 1:** F1 major nested seam not engine port (operator chose option A; recorded ADR 032/Traceability), F2 major preview overload (fixed with validated project `compose(request, project)`), F3 major posture clearing (fixed `basePosture`), F4 minor `OVERRIDE` event unpinned (constructor now requires `OVERRIDE` plus test), F5 minor stale Javadoc fixed, F6 minor `staleContinued` outcome-only fixed to session+canary, F7 minor hardcoded 100 ms bound (kept as documented test contract), F8 info two-pass Javadoc overbroad (qualified). Fix commit `67be568b1`.
- **Self-review round 2:** no blockers; minor ADR 038 contradiction fixed, minor continued branches untested added `FaultsAndResumabilityStageTest.aStaleJobOnAnotherSessionFails`, minor `basePosture` untested added `factsWith` package-private and `PlanSettingsChangeTest.clearingPostureUsesLowerLevel`. Fix commit `d0985fdff`.
- **Self-review round 3:** only minor canary clause untested; added `FaultsAndResumabilityStageTest.aStaleJobWithoutTheCanaryFails` in commit `6690e1144`; operator continued to round 4.
- **Self-review round 4:** nothing open; all Done-when D1–D7 met; `open: none`.
- **CodeRabbit 2026-12-15T14:07Z on `e50e42dca` (6 inline Minor):**
  - `coderabbit inline PRRC_kwDOVBd2NM8AAAABJeRL8w` — `3fb56b12d` (epic-ledger and outbound-text specs name hidden-character table with no exception; left `09-sanity-check.adoc` `added-lines` guard unchanged as separate `PM-WATCH-PHASE-122` rule).
  - `coderabbit inline PRRC_kwDOVBd2NM8AAAABJeRMAA` — `3fb56b12d` (watch entry states U+200D emoji refused in or out of code block; only ASCII escape accepted and displays escape text).
  - `coderabbit inline PRRC_kwDOVBd2NM8AAAABJeRMCg` — `3fb56b12d` (positive durations drawn from `Generators.integers(1, 600).next()`).
  - `coderabbit inline PRRC_kwDOVBd2NM8AAAABJeRMGg` — `3fb56b12d` (both fixture records in all three `GeneratedBuilderContractTest` copies reduced to `name`+`flag`, `flag` remains index 1).
  - `coderabbit inline PRRC_kwDOVBd2NM8AAAABJeRMJA` — `3fb56b12d` (other-session id and helper output texts generated with `words()`/`SESSION_ID`).
  - `coderabbit inline PRRC_kwDOVBd2NM8AAAABJeRMMA` — Not changed: D1(c) requires the 100 ms slice assertion and D1 forbids production code changes, so no clock or sleeper seam is added to `ResumabilityStage` here; delay-2 control asserts at least 2 s minus 50 ms tolerance. All six threads replied and resolved.
- **CodeRabbit 2026-12-15T16:38Z on `8bbbb6fd6` (2 inline Minor):**
  - `coderabbit inline PRRC_kwDOVBd2NM8AAAABJggSQQ` — `40deb087e` (replaced literal U+200B sample in matched control with ASCII `\u200B` escape text in a code block).
  - `coderabbit inline PRRC_kwDOVBd2NM8AAAABJggSTQ` — `40deb087e` (narrowed `OutboxSendTest` coverage claim to field/summary/body and summary position; no body-position claim). Both threads replied and resolved. CodeRabbit pre-merge title check was inconclusive (not a blocking finding; title unchanged); no review-body findings were reported by `review-gate` on the merge head (`review_body_findings_total=0`).
- **Sonar new-code findings:** 5 findings fixed in commit `130627569`; final read on merge head `db66e5257` confirmed 0 open issues, 0 hotspots, quality gate `OK`.
- **CI incident:** build (25) on `fdbb09ad2` failed only on pre-existing unrelated `SettingsStubProviderTest.theStubReadBoundIsTheFixturesOwnContract` (seed `-7197118680107669876L`, elapsed bound assertion; file unchanged from `origin/main`); rerun of run `49579778618` succeeded with build/integration/SonarCloud green. No code change made.

## 5. Reviewers

- **coderabbit (required):** triggered `2026-12-15T12:21:56Z` on `e50e42dca`; refused at `12:21:56Z` on free OSS review limit; waited 90 minutes, re-triggered `2026-12-15T13:52:40Z`; reviewed `e50e42dca` at `14:07:16Z` (formal `COMMENTED` review with commit id plus summary marker `kind=reviewed` covering `e50e42dca`, 6 inline Minor findings). All six findings handled in `3fb56b12d` (five fixed, one answered with the D1(c) reason) and threads resolved. Resolve marks `quota_limited=true`, `review_complete_after_handling=true`; per §6.6/§7 no re-trigger was required on later heads once findings were handled, and review-gate verified the qualifying review on record. A later CodeRabbit auto-review at `16:38:29Z` on `8bbbb6fd6` produced 2 inline Minor findings; both fixed in `40deb087e`, replied and resolved. Head reviewed: `8bbbb6fd6` (not final `db66e5257`), covered by `review_complete_after_handling` with all findings handled; `review-gate` at `db66e5257` reports `merge_allowed=true`, `all_handled`, unresolved threads 0, body findings 0/0.
- **sourcery (optional):** triggered `2026-12-15T12:22:06Z` on `e50e42dca`; refused monthly free-line quota, optional and not gating. Re-triggered after each later pushed head per cycle; every response was the same monthly quota refusal (last trigger on `db66e5257`). No review obtained.

## 6. Operator questions

1. **D2 stale-refusal form:** "PLAN-CL-92 Deliverable 2 stale-refusal form: option A (not_measured, recommended) or option B (keep band, document it)?" Options: Option A (Recommended), Option B. Selected: **Option A (Recommended)**.
2. **D6 composition seam design:** "PLAN-CL-92 Deliverable 6 composition seam design: option A keep values-carrying settings seam as second entry point with production EngineComposition, or option B extend engine InstanceComposition port." Options: Option A (Recommended), Option B. Selected: **Option A (Recommended)**.
3. **Self-review round limit:** self-review reached the 3-round limit with the remaining canary-coverage minor; asked whether to continue to round 4 or stop with open items. Options: Continue with round 4 (Recommended), Stop. Selected: **Continue with round 4 (Recommended)**. Round 4 then reported nothing open.
4. **Repeated base movement before enqueue:** asked at head `48b69862e` (playing back the facts read then: CI green run 49609748714; local build gate green with pm-core 8,268 / pm-workflow 12,180 / pm-runtime 4,197 tests; Sonar 0 confirmed gate OK; review-gate `merge_allowed=true` 0 unresolved threads; CodeRabbit last reviewed `8bbbb6fd6`, not current `48b69862e`, but review_complete_after_handling and findings fixed/resolved; sourcery optional quota-refused; `origin/main` had moved to `a1b1d1ea4` with production PLAN-AR-06 and closure ledger; sixth mechanical movement). Options: Continue merge/build/CI loop (Recommended), Enqueue now on cleared head, Stop before merge. Selected: **Continue merge/build/CI loop (Recommended)**. The loop continued until `origin/main` was stable and the merge queue accepted the PR.

No other operator questions were asked; no free-text operator messages.

## 7. Rule check

- **guard: none on this harness (unenforced).** No guard log attestation is claimed. Counted from the run's own actions:
- Shell file-operation rule breaks: the run issued shell `ls` on an ADR directory, shell `find` for jars, shell `grep`/window check in `ResumabilityEvaluation` (recorded in progress line 45); no `cat`/`ls`/`grep`/`find` shell file operations were used after that. A `date` command was used for UTC timestamps. All source/doc edits were through file tools inside the worktree; no shell redirection, pipes, loops, or chained separators were used.
- Git handling incident: parallel git add/commit attempts earlier collided on `index.lock`; recovered without lasting harm. No stash, restore, checkout -- path, rebase, or forced push was used. Merge commits carried the resolved trailer.
- Build gate per base movement: ten base movements were merged and the quality-gate rerun at each merged head (`c0b69acec`, `65f146fde`, `fdbb09ad2`, `8bbbb6fd6`, `48b69862e`, `31e08a500`, `597bf98b6`, `a1dbcd70f`, `bca4fa05a`, `db66e5257`), with the final merge head `db66e5257` green before enqueue. The full reactor `verify -Pcoverage` run `maven-2026-12-15-094159.log` was red only in `pm-provider-git` JGit signing-host tests (`UnsupportedSigningFormatException`), the known base-branch environment condition not caused by this branch.
- Restarts and re-dispatches: one server restart occurred at `2026-12-15T20:20:13Z`; the lane text was re-read in full and work resumed at the interrupted CI wait without repeating completed steps. Self-review subagent rounds 1–4 were dispatched and completed; none killed. No review or build step was skipped for budget or context. Build timeouts were recorded and rerun/split rather than skipped.
- Spec read: `spec_source: ledger_worktree` (no `spec_differ` marker). Executor-skew verdict read in this run: `match` (executor 0.1.2266, lane 0.1.2266); resolve's landing-time runtime stamp reported `executor_version: 0.1.2268`. Runtime stamp: harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, plugin version `unknown`; no model/effort switch occurred.

## 8. Build server

Setup preflight: **down** (reason `unreachable`). Every observed build resolved with `mechanism=in_process_fallback` (requested auto, resolved in_process, reason unreachable); no `daemon_longpoll` build was admitted. Progress file records 41 build invocations, plus the three `09fa9c985` gate runs cited in the PR body; all fell back in-process solely because the daemon was unreachable. No launch-fault retry occurred. Timeout/killed-job dispositions: local executor bound expiries were `48b69862e` combined verify at 580 s (`maven-2026-12-15-165100.log`), `48b69862e` pm-runtime at 1000 s (`maven-2026-12-15-173304.log`, 8,268 core tests passed, no failures), and `bca4fa05a` combined verify at 1000 s (`maven-2026-12-15-211801.log`, 12,253 passed, no failures); each was re-run (with split module runs for `48b69862e`) and green. No daemon job was killed. The repeated gates after merge-base updates are listed in section 7.

## 9. Residue

- None blocking this plan: all 7 deliverables met, PR #959 merged through the queue as `b7f0507a40f24d65cda1350f56f2fade88850c2e`, worktree removed, refs pruned, main checkout pulled to the merge commit, `cleanup_owed=false`, landing written.
- Carried-forward environment/review notes: full-reactor local `verify -Pcoverage` remains red only on this signing host in `pm-provider-git` signing tests (known base condition; CI is green); optional Sourcery did not review because its monthly quota is exhausted; CodeRabbit's final review covered `8bbbb6fd6` rather than the final merge head, with its two later findings fixed in `40deb087e` and all threads resolved under `review_complete_after_handling`.
- Out-of-scope watch items left intentionally: `PLAN-CL-57` submit-path hidden-character refusal remains owed; `PM-WATCH-PHASE-122` `added-lines` emoji exception remains a separate guard rule.
