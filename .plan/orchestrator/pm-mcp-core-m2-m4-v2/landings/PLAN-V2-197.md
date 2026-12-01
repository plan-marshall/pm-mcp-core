# Landing Analysis: PLAN-V2-197 — The assembly-visible worker port changes

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #693 (squash-merged as `1e7f3275`, runbook lane, plan `rb-v2-197-assembly-visible-worker-port-changes`)

> Landing record for one shipped plan, written by the `analyze` verb on 2026-12-01 (sixtieth run) after the claims of the inbox message `rb-v2-197-assembly-visible-worker-port-changes-001.md` were checked against git, the pull request and the code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. 48(b): a replacement starts after an ended worker; the contamination test's outcome decided | shipped-as-specified, with the count-1 limit the ADR text does not state (L3-5) | `WorkerGradingHarness.java:118, 249` (the `ended` set; `room()` is computed before the rotation); `laterItemStartsAfterTheEndedWorker` pins that with count 1 the item that triggers the rotation is still ungraded and only the next one starts |
| 2. 48(c): `ItemWorktrees.release`, controls, the writer's item checkout as its write root | shipped-as-specified; two self-review fixes are not pinned by a test (L2-2) and the released set drops a second release of an equal path (L3-1) | `WorkerGradingHarness.java:117-128, 205-235, 293-317`; `freshItemReleasesItsWorktree`, `throwingReleaseKeepsTheAnswer`, `refusedCheckoutReleasesNothing`, `gradedWriterWritesInTheItemWorktree`, `readerCarriesNoPlanWorktree`, `writerCheckoutOutsideTheProjectLeavesTheItemUngraded` |
| 3. 48(d): the closing reason scores a model close zero, a runtime close stays ungraded | shipped-as-specified | `RoleGraderTest.aModelReasonIsScoredZero` (4 reasons) with the matched control `aRuntimeReasonStaysUngraded` (2), `ClosingReasonTest` |
| 4. 55(b): the task an answer names; a stray, late or wrong-task answer arms nothing | shipped-as-specified; the test asserts no reason and mixes two arms (L2-4), and the narrowing it carries is a layer-3 point (L3-2) | `SupervisorCalls.java:239-254` (`answerDelivered` acts only in `HOLDING` with the held task, re-read); `SupervisorCallsTest.aStrayOrWrongTaskAnswerArmsNothing` |
| 5. 48(e): the minor points | **not met as written** (the lane's own report): `CORPUS_CONTEXT` maps to the project checkout is implemented as "the item is left ungraded", because a corpus-context item runs in an empty job-private directory with its context in-band and the corpus item format does not carry `input.context` yet; ADR `runtime-worker/027` and the test `corpusContextLeavesTheItemUngraded` record the decision; the leaf found the premise unsound (L1-2) | `WorkerGradingHarness.java:184`; `RoleGrader.checkout` (`:433`) only ever returns `ITEM_COMMIT` or `CURRENT`, so `CORPUS_CONTEXT` is never produced by the engine; the bullet "a warm run shares the checkout for CURRENT items" has no diff line, test or outcome (L2-1) |
| 6. Documents, two ADRs (`core-role/009`, `runtime-worker/027`, the next free numbers), Traceability, the companion named | shipped-as-specified; the companion is "owed", not opened (the re-grep of `plan-marshall-mcp` `a4b5aaf` found no reference) | the PR body and the narrative; owner-register E33 now records it |
| Done-when (gates, Sonar) | shipped-as-specified | the lane's `verify`, coverage and integration runs per module; Sonar read by this analysis (below) |

Files outside the spec's Expected Surface are explained: `WorkerSupervisor` (the `GradingWorkers` implementation), `RuntimeLogMessages` and `doc/log-messages/pm-runtime.adoc` (the two new WARN records `PM_RUNTIME-154`, `-155`), `SupervisorTestFixture`, `doc/plans/question-continuation.adoc` (D4); no file is unexplained.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only: no build, no test run, no write. The lane's own self-review ended `budget-exhausted` (three rounds, no finding known open), which is why the leaf was told to look for what a self-review would have caught. The orchestrator re-read at their lines the points recorded here as `checked` and decisive: `WorkerGradingHarness.java:108-130, 205-250, 286-320` (`fresh`, `release`, `insideProject`, `startWarm`, `rotate`), `SupervisorCalls.java:215-262` (`holdClosed`, `answerDelivered`), and the counts of the six deliverables' tests as the narrative states them. Not re-read, so leads only: the test files' assertions and counts (L2-3), `RoleGrader.java:160, 276, 433`, `WorkerJudgeScorer.java:144`, `WorkerSupervisor.java:563`, `ClosingReason.java:22`, the schema line `qualification-record.schema.json:53`, the PR body's statements about the planted item, the assembly's call order, and everything a run would show.

- **Dispatch:** one read-only leaf per landing — reason: the depth rule reads 35 files of three modules, and one landing's read does not share context with another's.
- **Verdict:** layer 1 findings (two minor); layer 2 findings (seven minor, two info); layer 3 findings (one major confirmed by reading, one major not shown by reading, nine minor, one info); no blocker.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The operator decisions are carried: 48(d) changes the port (`ItemTaskOffers` answers `Optional<GradingHarness.Result>`) and a graded writer starts as `PLAN_WORKTREE` with the item checkout as its write root; PR body and ADR `runtime-worker/027` give the choice and its reason (a new worktree kind refused, the confinement text left to PLAN-V2-226) | checked | confirms | `WorkerGradingHarness.java:338-363` (leaf) |
| L1-2 | The 48(e) bullet "`CORPUS_CONTEXT` maps to the project checkout" contradicts Model Work Grading item 2 (an item with context files runs in an empty job-private directory with the files in-band): the spec's premise was unsound and the landing deviated openly, explaining why | checked | refutes | `doc/specification/model-work/01-roles-and-configuration.adoc`; `RoleGrader.java:433` (leaf) |
| L1-3 | The Dependencies sentence "the assembly build is red against the new `SNAPSHOT` until its pull request merges" is stated as fact, while the spec's own OBSERVED claim says `plan-marshall-mcp` references none of the ports; if no reference exists the build cannot go red; the landing took the latent reading and opened no companion | not_shown_by_reading | none | spec Dependencies; the other repository is outside this checkout |

**Layer 1 verdict:** findings — 2 (minor L1-2, minor L1-3 as not shown); the spec's claim verdicts stand as persisted, nothing downgraded and no `set-verdict` call owed.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `WorkerGradingHarness.java:118, 249` | `laterItemStartsAfterTheEndedWorker` (fails on the old `room()`); the test-first failing run at `3983c90f` is a claim of the lane | none | checked |
| 2 | `WorkerGradingHarness.java:117-128, 225-235, 293-317` | five of the six tests can fail; the `finally` release on a throwing offer and the shared-checkout handover have none (L2-2); D2's failing run at `3983c90f` was a compile error (`ItemWorktrees.release` does not exist there), not a behavioural failure, which the narrative concedes for D3, D4 and D5 but not for D2 | none | checked |
| 3 | `RoleGrader` closing-reason branch | `aModelReasonIsScoredZero` with `aRuntimeReasonStaysUngraded` as the matched control | none | checked |
| 4 | `SupervisorCalls.java:239-254` | `aStrayOrWrongTaskAnswerArmsNothing` asserts only that no end was requested (L2-4) | none | checked |
| 5 | `WarmServing`, `WorkerGradingHarness`, `WorkerJudgeScorer` | `aPrefixIdIsNoName`, `closingTheHarnessEndsTheLastWarmWorker`, `aThrowingCloseIsReported`, `aLongItemIdStillOffersItsTask`, `corpusContextLeavesTheItemUngraded` | the bullet of L2-1 | checked |

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L2-1 | The narrative says 11 of 12 bullets of 48(e) are met; the spec lists 11 bullets and one has two parts; the bullet "a warm run shares the checkout for CURRENT items" has no diff line, no test and no outcome (adopted, split or dropped), which the spec requires for every carried item | checked | refutes | the narrative; the diff (leaf) |
| L2-2 | Two behaviours the self-review fixed have no failing test: (a) the release in the `finally` of `fresh()` when `offers.offer` throws, (b) the handover of a shared checkout in `rotate(retained)`; `contaminationStartsAReplacementInTheSharedDirectory` uses a release mock with `anyObject().anyTimes()` and no `verify`, so a rotation that releases the shared directory still passes | checked | refutes | `WorkerGradingHarnessTest.java:336` (leaf; the production side re-read) |
| L2-3 | The narrative's test counts do not match the tree: `WorkerJudgeScorerTest` went 6 to 8 (narrative 7 to 8), `ClosingReasonTest` has 4 methods (narrative 7); "same count per class" was not computed from the tree; "four converted" test classes to generators is not borne out one to one (`WarmServingTest` already carried the extension) | checked | refutes | the test files (leaf; not re-read) |
| L2-4 | `aStrayOrWrongTaskAnswerArmsNothing` is one method with two arms (wrong task while `HOLDING`, a task answered in the non-holding state) and asserts only that no end was requested: no reason, and the late arm is not separated from the stray arm; the narrative calls it `mutation-after` | checked | refutes | `SupervisorCallsTest.java:449` (leaf) |
| L2-5 | The PR body says the planted item's discrimination now lives in the corpus item; it still decides in a score lambda (`namesTheConstraint`) on the hand-written `GraderFixtures.Judge`, the EasyMock judge having been replaced by that fake, away from the EasyMock rule (the fake pre-existed and is not new) | checked | refutes | `PlantedCnItemTest.java:114-124` (leaf) |
| L2-6 | `laterItemStartsAfterTheEndedWorker` pins that with count 1 the second item (differing directory) is still ungraded and only the third starts: the fix covers the item after the next, not the item that triggered the rotation | checked | confirms | `WorkerGradingHarnessTest.java:260` (leaf) |
| L2-7 | The files outside the Expected Surface and the two ADR numbers (`core-role/009`, `runtime-worker/027`) are explained and are the next free ones | checked | confirms | the diff (leaf) |

**Layer 2 verdict:** findings — 7 (minor L2-1 to L2-5, info L2-6, info L2-7).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `WorkerGradingHarness.java:225-228` (`release`) | an `ItemWorktrees` whose `checkout` returns the same path for the same repository and commit (items of one project commit are common) and a fresh form: item 1 checks out and is released (the path enters `released`), item 2's checkout returns the same path, and `released.add` is false | the second release returns early and never calls the port: the second checkout leaks, which is exactly what deliverable 2 removes; the tests hide it because their mock returns one fixed path and only one fresh item runs; the port Javadoc does not say that paths must be unique per call; a fix clears the path from the set when `checkout` returns it | **major** (a leak under a port the assembly implements; the condition is a port that repeats a path) |
| L3-2 | `SupervisorCalls.java:239-254` (`answerDelivered`) | a transport that calls `holdClosed` (`HOLDING` to `EXECUTING`) before `answerDelivered` for the same answer | the call is ignored silently (the lifecycle is no longer `HOLDING`), so the answer's acknowledgement deadline is never armed and a worker that stops after the answer is not caught at `ack_deadline`; the old gate also accepted `EXECUTING` and `CONSULTING`; ADR `runtime-worker/012` records the narrowing as "late" and neither it nor the developer guide tells the transport to call `answerDelivered` first; the real call order lives in the assembly, so the effect is not shown by reading, but the gate is: it acts only in `HOLDING` | **major** (not shown by reading as an effect; the code half re-read) |
| L3-3 | `WorkerGradingHarness.java:118` | a fresh role at the count bound with item N+1 offered before the supervision pass registers the exit of an earlier fresh worker | the 48(b) fix reads only the generations the run rotated; `WorkerSupervisor.existing()` (`:563`) counts every non-terminal generation of the role and form, so the start is declined and the item stays ungraded; no test runs a fresh role at the count bound; timing needs a run | minor (not shown by reading) |
| L3-4 | `WorkerGradingHarness.java:184` | any `CORPUS_CONTEXT` item, a zero-tool role included | left ungraded; a zero-tool role already runs in a job-private directory as the specification requires, so ungrading it is stricter than the specification asks; the branch is unreachable today because the engine never emits `CORPUS_CONTEXT` | minor |
| L3-5 | `WorkerGradingHarness.java:249` | count 1, item B names item A | `room()` is computed before the rotation, so the ended worker still counts and B gets no replacement (only the next item starts one): the documented #567 behaviour the test pins, which does not match the ADR 027 text "a replacement starts in the same call and the later item is graded" | minor |
| L3-6 | `WorkerGradingHarness.java:232, 308` | any `RuntimeException` of a port | `catch (RuntimeException)` carries only a `cui-rewrite:disable` comment where CLAUDE.md asks for a specification-named last-resort handler with `@SuppressWarnings` and its reason; the repository has 16 uses of the comment (`SubprocessJobRunner` and others), so it is precedent, and the ports are implemented in the assembly | minor |
| L3-7 | `WorkerGradingHarness.java:293` | `rotate()` of an owned writer checkout | the checkout is released right after `forceEnd`, without waiting for the exit; ADR 027's statement that removing a live process's working directory is safe on all supported platforms is stronger than anything the code or a test shows (CodeRabbit raised it and the lane answered with the ADR line); the effect is not shown by reading | minor (not shown by reading) |
| L3-8 | `WorkerGradingHarness.java:404` | a choice containing `\|` or `]` | the enum answer type `enum[` + choices joined by `\|` + `]` is changed, and with it the type the worker is offered; the test uses `clean` and `defective` only | minor |
| L3-9 | `WorkerJudgeScorer.java:144` | two long item ids that agree in their first 250 characters | both map to one judge task id (before 197 they threw `IllegalArgumentException`); no test covers a collision or the trailing-hyphen trim; whether the task protocol needs unique judge ids is not shown here | minor (not shown by reading) |
| L3-10 | `RoleGrader.java:160` | a `harness.close()` that throws, after an exception of the form loop | the close in the `finally` would mask the original exception or the refused outcome; the default is a no-op and `WorkerGradingHarness` catches `RuntimeException`, but the port Javadoc does not say `close` must not throw | minor |
| L3-11 | `RoleGrader.java:276`; `qualification-record.schema.json:53` | a model-reason close | recorded with `TokenTotal.unmeasured()` and no duration; the tokens of attempts that ended in `attempts_spent` are lost from the form's total, so the cost measure is understated; the schema description still reads "null when the task closed lost" | minor |
| L3-12 | `ClosingReason.java:22`, ADR `core-role/009` | the Javadoc and ADR list "a refusal" as a model reason | the enum has no refusal member; the task protocol's other lost reasons (`role_undefined`, `class_mismatch`, `role_unqualified`, `deadline_expired`) are declared "not reasons of a grading item's close" in the ADR without a check; the mapping is left to the assembly (an unmapped close is an empty result and the item stays ungraded) | info |

**Layer 3 not shown by reading:** (a) L3-2's effect, which rests on the assembly's call order; (b) L3-3, L3-7 and L3-9 as stated; (c) the claims that need a run (per-head test counts, the daemon timeouts, the failing runs `62edc537…`, `7c0305ad…`, `9c71f7d7…`, `cb586bf6…`, `1a5eaf02…`, CI `46591553506`); (d) whether the assembly implements the changed ports at all.

**Layer 3 verdict:** findings — 12 (two major, nine minor, one info); no blocker; the two majors are reported to the operator at once: L3-1 is a leak the tests cannot show under a port that repeats a path, L3-2 is a silent ignore the old gate did not have.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | no catch or throw of generic `Exception` or `RuntimeException` unless a specification names the last-resort handler and `@SuppressWarnings` carries the reason | deviates | `WorkerGradingHarness.java:232, 308` (L3-6) |
| CLAUDE.md § Code Standards | `LogRecord` constants in the module holder, next free identifier per level, documented, asserted by constant | conforms | `PM_RUNTIME-154`, `-155` follow `-153`, documented in `doc/log-messages/pm-runtime.adoc` and asserted in `WorkerGradingHarnessTest`; exception first in `LOGGER.warn` |
| CLAUDE.md § Code Standards | `Optional` only as a return, `@Nullable` for absent parameters; a record of four or more components carries `@Builder` | conforms | `startFresh`, `startWarm`, `started` return `Optional<String>`; `Result.Submitted(1)`, `Result.Closed(1)`, `WarmWorker(3)` |
| CLAUDE.md § Code Standards | JUnit 5, EasyMock doubles, no new hand-written fake, generators for test data, assertion messages of 20 to 60 characters | conforms | no new fake class; the planted-item test moved from an EasyMock judge to the existing `GraderFixtures.Judge` (L2-5); sampled messages 31 to 60 characters |
| CLAUDE.md § Code Standards | pre-1.0: no shim, no backward-compatibility overload | conforms | the old `Submitted` and `Outcome` records are gone; the new `WorkerSupervisor.start(request, Collection)` sits beside `start(List)`, an addition and not a shim |
| Spec Done-when | each outcome table has a matched control | conforms | `aModelReasonIsScoredZero` with `aRuntimeReasonStaysUngraded` |
| Spec Standing Constraints | every carried item gets an outcome in the landing message and the PR | deviates | the bullet of L2-1 has none |

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none; recorded as unobserved, never as zero — owner-register E27). `plugin_version` is `unknown` too.
- Harness and model: `opencode`, `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2216`.
- Duration: the merge is at 06:34:35Z; CodeRabbit refused on quota at 04:08 and reviewed at 05:23; the run's wall time is not recorded.
- Anomalies: (1) `self-review: budget-exhausted` after three rounds, no finding known open (the landing steps carry it; the leaf found what the layers above record). (2) `deliverables_done` is 5 of 6 for the `CORPUS_CONTEXT` bullet. (3) The daemon timed out two routed builds (892 s and 473 s) and one at the build's 300 s default; the split form `package -DskipTests -Ppre-commit` plus `package -Ppre-commit` is the run that is green for `pm-runtime`. (4) A pre-existing `DiagnosticCollectorRedactionTest` flood test timed out at its 120 s bound in one coverage run and was green alone. (5) The lane named two shell rule breaks of its own (a `python3 -` heredoc edit and two `cat >>` appends to the progress file).

## Routing and Merge Behavior

- Review (re-read 2026-12-01 07:22Z by `runbook_lane review-gate --pr-number 693`): `unresolved_review_threads: 0` (landing 0, same), `review_body_findings_total: 0` (landing 0, same), `merge_allowed: true`, `reason: all_handled`. The five CodeRabbit inline findings are review threads, not body findings: two fixed (`b29ee066`), three answered with a recorded reason; all resolved. No difference to classify.
- CI/merge: PR #693 `state: merged`, `merge_commit_sha 1e7f3275d5a39295385dd45ef8eae0a0addd29f3`, head branch `feature/v2-197-assembly-visible-worker-port-changes`, base `main`; commit date 06:34:35Z; on `origin/main` before the ledger land #694.
- Sonar (re-read by plain HTTP, `pullRequest=693`): `0` open issues and `0` hotspots; the landing's `sonar_open_new_issues=0` agrees (the four issues at `264ff272` were fixed in `e91f4fa3` and `20272f4b`).
- Completeness: `landing-check` is `complete: false` with `missing_keys: total_tokens, plugin_version` (the recurring E27 pair); recorded as an Open Defect in `epic.md`, the landing is reconciled in full.

## Reconciliation Actions

- [x] row `status` → `shipped` (the row was `running`, recorded on the operator's word)
- [x] row `pr` stamped `#693`
- [x] row `landing` stamped `landings/PLAN-V2-197.md`
- [x] row `plan_marshall_plan_id` stamped `rb-v2-197-assembly-visible-worker-port-changes` (the sender)
- [x] epic.md: Open Defect for the incomplete landing and the layer-3 findings, queue annotation for PLAN-V2-240, the Decisions line; owner-register E33 for the assembly's implementations; `PM-WATCH-DISP-77` stays open (the lane's own statement)
- [x] resume anchor updated, `queue-view.md` regenerated
- [x] message `rb-v2-197-assembly-visible-worker-port-changes-001.md` archived, then the pair of PLAN-V2-197 archived

## Follow-Ups

- Layer 1 L1-2, L1-3, layer 2 L2-1 to L2-5 and layer 3 L3-1 to L3-12: staged as **PLAN-V2-240** (WS-06, four deliverables, one ask-at-refine: whether `answerDelivered` accepts the same held task again after `holdClosed` (A) or the documents state the call order (B), recommendation B, confidence 60).
- Owed outside this repository: the assembly implements `ItemTaskOffers.offer`'s `Result`, `ItemWorktrees.release` (a distinct path per `checkout`), `ClosingReason` (`asked`, `infeasible`, `attempts_spent`, `input_too_large` score zero; `role_unavailable`, `withdrawn` stay ungraded; an unmapped reason returns empty), `GradingWorkers` and `GradingHarness.close`, and calls `answerDelivered(generationId, queueTaskId, at)` while the generation is still `HOLDING`, before `holdClosed` (owner-register E33).
- Reported to the operator at once: the two layer-3 majors above (L3-1 confirmed by reading, L3-2 by the gate and not by an effect).
