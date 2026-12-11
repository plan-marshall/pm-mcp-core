envelope_version=1
sender_type=plan
sender_id=rb-v2-197-assembly-visible-worker-port-changes
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-01T06:56:22Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-197-assembly-visible-worker-port-changes
epic=pm-mcp-core-m2-m4-v2
pr=#693
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2216
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-V2-197 — the assembly-visible worker port changes

Branch `feature/v2-197-assembly-visible-worker-port-changes`, PR #693, merged through the merge queue as `1e7f3275d5a39295385dd45ef8eae0a0addd29f3` (merge-group run `46591553506`, success) on top of `main` `e9540494`.

## 1. Deliverables

| # | Done-when | Verdict | Test | Order | Failing run | Commit |
|---|---|---|---|---|---|---|
| 1 | 48(b) replacement start after an ended worker; the contamination test's outcome decided | met | `WorkerGradingHarnessTest.laterItemStartsAfterTheEndedWorker`, `contaminationStartsAReplacementInTheSharedDirectory` | test-first | `3983c90f` log `62edc537fd7549038de8533540d59f06` | `be360935` |
| 2 | 48(c) `ItemWorktrees.release`, controls, writer's item checkout as its write root (2026-11-30 carried item) | met | `WorkerGradingHarnessTest.freshItemReleasesItsWorktree`, `throwingReleaseKeepsTheAnswer`, `refusedCheckoutReleasesNothing`, `gradedWriterWritesInTheItemWorktree`, `readerCarriesNoPlanWorktree`, `writerCheckoutOutsideTheProjectLeavesTheItemUngraded` | test-first, then mutation-after for the outside-checkout guard | `3983c90f` log `7c0305ad7707458587791e91f4470ecd` | `5186553d`, `cfa86d09`, `cd439148`, `b29ee066` |
| 3 | 48(d) closing reason, table test with matched control | met | `RoleGraderTest.aModelReasonIsScoredZero` (4 reasons), `aRuntimeReasonStaysUngraded` (2 reasons), `ClosingReasonTest` | mutation-after | `0cc08c7c` log `9c71f7d7883e4d218af76504bbb4ab58` | `0cc08c7c` |
| 4 | 55(b) the task an answer names; stray/late/wrong-task arms nothing | met | `SupervisorCallsTest.aStrayOrWrongTaskAnswerArmsNothing` | mutation-after | `6a3f44f6` log `cb586bf602764e55a0bffcb3174d82de` | `6a3f44f6` |
| 5 | 48(e) the minor points | **not met as written** (11 of 12 bullets met) | `WarmServingTest.aPrefixIdIsNoName`, `WorkerGradingHarnessTest.envelopeOffersChoicesAndSchema`, `closingTheHarnessEndsTheLastWarmWorker`, `aThrowingCloseIsReported`, `WorkerJudgeScorerTest.aLongItemIdStillOffersItsTask`, `RoleGraderTest.closesTheHarness` | mutation-after | `d61f853a` log `1a5eaf0281a84aec88f40831f8880fe1` | `d61f853a`, `cd439148`, `264ff272` |
| 6 | Documents, two ADRs, Traceability; the companion named | met | n/a (documents) | none | — | `0431f303`, `264ff272` |

Not met as written: 48(e)'s "`CORPUS_CONTEXT` maps to the project checkout". The bullet is implemented as **the item is left ungraded**, because `Checkout.CORPUS_CONTEXT` and Model Work § Grading (item 2) run such an item in an empty job-private directory with its context files in-band, and the corpus item format does not carry `input.context` yet; running it in the project checkout would grade something the record does not claim. The decision is in ADR `runtime-worker/027`, the developer guide and the test `corpusContextLeavesTheItemUngraded`. `deliverables_done` counts 5 of 6 for that reason.

Done-when "each new behaviour test fails at head of main after #567, with the sha recorded by the outline and a failing run id": the staged spec carries no outline sha or run id, so I recorded the branch point `3983c90f` (the head of `main` the branch was cut from) and the failing run ids above. The test-first runs were taken there before any fix was committed; D3, D4 and D5's guards are `mutation-after` because their tests cannot compile against the old port signatures.

Done-when "existing suites green, same test count per class": no test was removed (`git diff origin/main...HEAD` deletes no `@Test`); one test was rewritten by design (`contaminationBlocksTheSharedDirectory` → `contaminationStartsAReplacementInTheSharedDirectory`, strictly more assertions). The touched classes' counts: `WorkerGradingHarnessTest` 13 → 26, `WorkerJudgeScorerTest` 7 → 8, `WarmServingTest` 3 → 4, `RoleGraderTest` 27 → 30, `PlantedCnItemTest` 2 → 2, `ClosingReasonTest` new (7 methods). Per-head test runs: `verify -Ppre-commit` pm-core 5967 / pm-workflow 9140 / pm-runtime 8937, plain `verify` per module, coverage per module, both integration-test profiles; log ids in §8.

Builds named by the Done-when, at `264ff272` and after the `main` merge at `a0078149`, are in §8. The `pm-runtime` routed pre-commit run hit the daemon's learned bound twice, so its split form (`package -DskipTests -Ppre-commit` + `package -Ppre-commit`) is the run that is green; the plain `verify` and the coverage run of `pm-runtime` were routed whole.

## 2. Personas and skills

Per deliverable the spec names `Persona: implementer` (D1–D5) and `Persona: documenter` (D6); the work applied `persona-implementer` for the production code and tests (with `persona-module-tester`'s rules for the tests), `persona-security-expert` for the confinement-facing write-root decision, and `persona-documenter` for D6. The domain skills the spec names were applied: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing` (D1, D2, D3, D5), `pm-dev-java:java-core`, `pm-dev-java:junit-core` (D4), and `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc` (D6). No skill was added for surface drift: the files touched beyond the Expected Surface are `WorkerSupervisor` (the `GradingWorkers` implementation), `RuntimeLogMessages`/`doc/log-messages/pm-runtime.adoc` (the two new WARN records) and the four test classes, all inside `runtime.worker`'s and `core.role.qualification`'s declared domains.

## 3. Hypotheses

- 48(b) timing — confirmed: `WorkerGradingHarness.room()` counted the ended generation and `WorkerSupervisor.admitted` counted it, so `started()` returned null (reproduced by the test-first run at `3983c90f`).
- 48(d) engine contract — confirmed: `ItemTaskOffers.offer` answered `Optional<Submitted>` and `RoleGrader.offer` built an ungraded result for every empty answer.
- 38(c)/writer write set — confirmed: `WorkerSupervisor.startWorker` passed the worktree as write root only for `PLAN_WORKTREE`, so a graded writer wrote neither its checkout nor a plan path.
- 48(e) `RoleGrader.judgeCheck` returning `@Nullable` — refuted by reading: it returns the sealed `JudgeCheckOutcome`; the `@Nullable` the spec names is the record component `QualificationRecord.JudgeCheckResult`, which R20 permits as a field.
- `GradingOutcome.JUDGE_UNCHECKED` — confirmed absent at the head (retired already); the `QualificationSchemaParityTest` line was fixed by #492.

## 4. Findings

Self-review round 1 (12): writer checkout outside the project aborting the run; a replacement starting in a released checkout; a close that could mask the outcome; a fresh checkout leaking on a throwing offer; the default no-op release; dead null tests; the duplicated `Outcome`/`Result` types; four false doc statements; the 17-character assertion message that failed the pm-core scan. All fixed (`cfa86d09`).

Self-review round 2 (2 + 4 docs): a warm closed/unanswered offer leaked its checkout; `PM_RUNTIME-155` unasserted. Both fixed (`cd439148`).

Self-review round 3: no code defect; four low documentation drifts, fixed (`264ff272`). Round limit reached; `self-review: budget-exhausted` with no finding known open.

Sonar at `264ff272`: four new-code issues (`java:S6878`, `S1192`, `S8786`, `S3358`), fixed in `e91f4fa3` and `20272f4b`; read at `20272f4b` and `a0078149`: `0 confirmed`, gate OK.

CodeRabbit (review at `20272f4b`, merge risk "moderate", 5 inline minor findings): two fixed (`b29ee066` — the ADR 012 narrowing and the release in the rotation's `finally`); three answered with reasons recorded in ADR 012/027 (the boundary alphabet is the item grammar's set; the machine one-writer-per-plan cap can defer a same-item replacement; the checkout is released without waiting for the exit). All five threads replied to and resolved.

Sourcery: optional reviewer, refused on review budget (250k diff characters for the window); no disposition was owed for the merge.

## 5. Reviewers

| Reviewer | Required | Outcome | Head reviewed | History |
|---|---|---|---|---|
| coderabbit | yes | reviewed | `20272f4b` (marker names the covered commit) | refused on quota at 2026-12-01T04:08 (review limit, 49-minute notice); the quota policy's 90-minute wait was not needed because the bot picked up the next head automatically and reviewed at 05:23; 5 findings, all disposed |
| sourcery | no | refused | — | quota refusal (budget), optional |

Standing review authorization: coderabbit is `quota_limited` and `review_complete_after_handling`; its review at `20272f4b` is the qualifying review, every finding is handled, and `review-gate --required-reviewer coderabbit` answered `merge_allowed: true` on the merge head.

## 6. Operator questions

None asked. The only operator interaction was the plan start. No dismissal was requested, and no Sonar key needed one.

## 7. Rule check

- `guard: none on this harness (unenforced)` — the resolve result reported `guard: none`; no guard log exists for the run, and this section therefore counts the run's own actions rather than a guard log.
- Shell rule breaks by the run itself: one `python3 -` heredoc edit of `WorkerGradingHarnessTest.java` (path rewrite inside the worktree; corrected), and two `cat >>` heredoc appends to `.plan/temp/…/progress.md`. Everything else used one command per call with the file tools.
- The split-form build (`package`) for the pm-runtime pre-commit gate is named in §8 as a deviation from the `verify` phase, caused by the daemon's learned bound.
- The executor-skew verdict was `match` (executor 0.1.2216, lane 0.1.2216).
- The spec read came from the shared ledger worktree (`spec_source: ledger_worktree`); no `spec_differ` marker was reported at setup.
- No sub-agent broke §1: the three self-review leaves read only.
- Restarts/killed jobs: the daemon timed out two routed builds (`892s` and `473s` learned bounds) and once at the build's own `300s` default; each is recorded in §8 with its split-form or raised-timeout continuation. No sub-agent was killed.
- `subagent` re-dispatches: three self-review rounds, no restart.

## 8. Build server

- Setup preflight: `ready` (registered, version 1). Routing for every build: `auto`.
- Mechanisms: all builds reported `mechanism=daemon_longpoll`; none fell back to `in_process_fallback`. No launch fault, no `killed` job.
- Bound expiries: the full-reactor `verify` timed out at the daemon's 892s bound (10400 tests passed, 0 failures); `verify -Ppre-commit -pl pm-runtime -am` timed out at 473s and again at 300s (the build's default). The split form replaced the pm-runtime pre-commit run; the full-reactor verify became per-module verifies.
- Gates at `264ff272`: `verify -Ppre-commit` pm-core (5967, `dda2ca6e…`), pm-workflow (9140, `60a14a9c…`), pm-runtime split (`93cd3277…` `-DskipTests` + `e1033887…`, 8937); `verify` pm-core (`0e150fa0…`), pm-workflow (`7e918ec0…`), pm-runtime (`da0aa333…`); `verify -Pcoverage` pm-core (`6ad551d6…`, after the pre-existing `DiagnosticCollectorRedactionTest` flood test timed out at its 120s wall-clock bound in `252a9f24…` and was green alone in `69f26e49…`), pm-workflow (`bc414058…`), pm-runtime (`c2fee91f…`); integration pm-runtime (43, `5a4910f3…`), pm-core (21, `a028c4cc…`). After the `main` merge (`a0078149`): `verify -Ppre-commit` pm-runtime (`9f3434a7…`), pm-core (`20f2516e…`), pm-workflow (`058cec65…`), and CI green on `a0078149` (build shards 1183s / 1150s, integration tests, Sonar analysis).
- `runtime_stamp_reason` was not reported.

## 9. Residue

- **Companion pull request owed in `plan-marshall-mcp`.** The re-grep of its `origin/main` `a4b5aaf` finds no reference to any changed type, so none could be opened here; after this repository's `SNAPSHOT` deploys, the assembly must implement `ItemTaskOffers.offer`'s `Result`, `ItemWorktrees.release`, `ClosingReason`, `GradingWorkers` and the named `answerDelivered`, and run its build against the new `SNAPSHOT`.
- `PM-WATCH-DISP-77` stays open with a reason: the engine side is covered, the assembly's reason mapping is owed.
- `CORPUS_CONTEXT` remains ungraded until the corpus item format carries `input.context`.
- The `WorkerGradingHarness` releases an ended worker's checkout without waiting for its exit; ADR 027 records the trade-off.
- No cleanup is owed: the worktree was removed after a clean `status --porcelain`, the branch and remote ref pruned, and `main` switched and pulled to the merge commit.

Standing rules read: **r7** (R05, R06, R10, R14, R16, R19, R20 bind this plan; R21 binds the orchestrator, not the lane).
