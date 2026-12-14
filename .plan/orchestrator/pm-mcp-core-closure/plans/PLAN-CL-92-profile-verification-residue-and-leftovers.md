# PLAN-CL-92: Profile verification residue, and the shared leftover plan

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
package: profile-verification-residue-and-leftovers

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-92-profile-verification-residue-and-leftovers.md` and is queued as one row file, `queue/PLAN-CL-92.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. **Staged on the operator's standing rule of 2026-12-13** (a leftover goes into a staged plan on a similar location, else into ONE shared leftover plan that later leftovers join): no staged plan owns the profile verification stages (`PLAN-CL-04` declares them out of scope), so this plan is that shared leftover plan, opened with the three majors of the `PLAN-CL-70` landing (`landings/PLAN-CL-70.md`). **This plan takes later leftovers too**: the orchestrator appends a deliverable to it while its row is `staged` (cap 8 for additions), never after it is launched.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R15, R18, R19, R20. (R10: each behaviour is proved by a test that fails first; for a test that is repaired, the proof is a mutation: the rule the test guards is switched off locally and the test is shown to fail, then restored. R07: the operator decision below is asked at the outline, never assumed.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-worker.adoc` (exists; the resumability section is corrected) and `pm-core/doc/developer/core-profile.adoc` (exists; the resumability evaluation is corrected); the ADR directory `pm-runtime/doc/adr/runtime-worker/` (ADR `037` is corrected in place where it states the stale form; a new ADR takes the next free number, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-security`, `junit-core`, `cui-testing` and `javadoc` of the coding bundles; say in the first progress note which you read.

## Objective

`PLAN-CL-70` closed the package `profile-verification-stages`, and its landing found three defects in what it merged. Two tests it added to pin the resume form's residue cannot fail for the rule they name: the leading-dash session id is refused by a second guard as well, and the delay test asserts only that the resume job ran. And the stale-refusal form, as the spec of that plan worded it, fails every real harness whose own session limit is longer than the stage's delay: the stage then reports `resume_did_not_fail` for a harness that behaves correctly. A Javadoc of `pm-core` still states that a hold alone passes, which the same plan made false. This plan repairs the two tests, takes the operator's decision on the stale form, and corrects the Javadoc. It is also the epic's shared leftover plan: later leftovers that fit no staged plan are appended here.

## Provenance

- `landings/PLAN-CL-70.md` L3-1 (major, verified at the merge `15c5f178b`): `ResumabilityReportTest.anOptionShapedSessionIdIsRefused` scripts every non-hold job to answer `FAILED`, so the resume is unmeasured whether or not `plainToken` refuses a leading `-`; deleting that clause leaves the test green. Deliverable 1.
- `landings/PLAN-CL-70.md` L3-2 (major, verified): `ResumabilityReportTest.aZeroDelayStartsTheResumeAtOnce` asserts only `assertNotNull(resumeStarted.get(), …)`; no timing is checked, so any delay passes, and the one timing test runs with the default delay of 1. Deliverable 1.
- `landings/PLAN-CL-70.md` L1-1 (major, verified): the stale job resumes the first job's real session after `delay + 1` seconds (`ResumabilityStage.java:159-172`, default delay 1 at `:114`); a harness whose session limit is hours or days continues it, `staleSessionRefused` is false, and `ResumabilityEvaluation.status()` gives FAILED with `resume_did_not_fail` (`ResumabilityEvaluation.java:77-93`). The lane reported the same finding as residue and disclosed it in ADR `037` and the register. Deliverable 2.
- `landings/PLAN-CL-70.md` L3-8 (minor in the record, a false statement and so taken here): the Javadoc of `ResumabilityEvaluation` says "a draft that declares the hold alone passes on the measured hold", and its window wording is stale since `ResumabilityStage.window` was deleted. The spec of `PLAN-CL-70` declared that package read-only. Deliverable 3.
- Minors of the same landing that travel with deliverable 1 because they sit in the same tests: L2-2 (`IsolationStageTest.aLinkedJobRootIsNotFollowed` never asserts that the link is gone), L3-3 (the three `IsolationCleanupReportTest` cases do not assert `ISOLATION_CLEANUP_NOT_ANCHORED` by its constant), L3-4 (`aWorkerMadeDirectoryInTheCanaryDirectoryIsRemoved` sets `nested` and never reads it).
- Out of this plan: L2-1 of the landing (the lane's undeclared-touch report was incomplete and the `resumability` row of `01-profile-schema.adoc` was rewritten; the rewrite is correct and no repository text is wrong), and the other minors (L3-5 band wording, L3-6 Unicode in `plainToken`, L3-7 the discarded hold job and the three-second tests, L2-3), which stay in the record. The register row that waits on a closed package goes to `PLAN-CL-72` deliverable 6.

## Deliverables

Three deliverables, one commit per concern. Each re-reads its points at the head of `main` first and says in its progress note what it found.

1. **The two session and delay tests can fail for their rule (mutation-proved), and three minors in the same tests are settled.** (a) Verify first: re-read `ResumabilityReportTest` (`anOptionShapedSessionIdIsRefused`, `aZeroDelayStartsTheResumeAtOnce`, `evaluateWithSessionId`), `ResumabilityStage.plainToken` and `resumeForm` at the head of `main`. (b) `anOptionShapedSessionIdIsRefused`: let the scripted resume job succeed and report the same session id, so that the only thing between the id and a measured resume is the refusal; the test then asserts the resume is unmeasured, that the WARN `RESUME_SESSION_ID_REFUSED` was logged by its constant with the id's length and never the id, and that no job's argument vector contains the id. Mutation: remove the `!sessionId.startsWith("-")` clause locally; the test must fail; record the failing run id. (c) `aZeroDelayStartsTheResumeAtOnce` and a new case for a non-default delay: the scripted worker records the instants at which the first job ended and the resume job started; the test asserts the gap is below the stage's slice for delay 0 and at least the chosen delay for a delay of 2, with a tolerance the test states. Mutation: make `pause` ignore its argument; both must fail. (d) Settle the three travelling minors: `aLinkedJobRootIsNotFollowed` asserts the link no longer exists and its target is untouched (the Done-when of `PLAN-CL-70` deliverable 1 asked for both); the three `IsolationCleanupReportTest` cases assert `RuntimeLogMessages.WARN.ISOLATION_CLEANUP_NOT_ANCHORED` by its constant (the rule of the repository); `aWorkerMadeDirectoryInTheCanaryDirectoryIsRemoved` reads `nested` and asserts the worker-made directory and its content are gone, or the unread field is deleted. No production code changes in this deliverable.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The stale-refusal form is decidable, or the stage says it is not (tests first).** (a) Verify first: re-read `ResumabilityStage` (`:114`, `:150-175`, `:280-292`), `ResumabilityEvaluation.status()` and `reason()` (`:64-95`), ADR `runtime-worker/037` and the register rows that disclose the finding, at the head of `main`. (b) The finding: the stage can measure a stale refusal only on a harness whose own session limit lies between the resume delay and about twice it; on any other harness the stale job continues, the stage reports `resume_did_not_fail` and a correct harness fails the verification. **Operator decision owed (R07), asked at the outline with the options and a recommendation:** (A) the stale form is `not_measured` whenever the stale job continued the session, exactly as the hold is for every draft: the stage reports `stale_not_measured` and the stage passes on a measured resume and a refused missing session, and a refusal that was observed still counts; this needs `ResumabilityEvaluation` (`pm-core`) to treat an unmeasured stale form as not required, the way it treats the two refusals as required only when the resume was measured; or (B) the stage keeps the form as it is, the default delay stays 1 s, and the specification, the guide and ADR `037` state that a harness with a session limit outside the band cannot pass the stage and must declare a delay of half its limit, which the draft can already name. The orchestrator's recommendation is (A), at about 70% confidence: ADR-019 says an absent measurement is not a pass and not a fail, and (B) fails a correct harness by default. (c) The tests, each of which fails at the drafting head: with (A), a stale job that continues the session leaves the stage `PASSED` with the stale form reported `not_measured` and a reason that names it; a stale job that fails at once is still credited; a resume that is unmeasured keeps the stage as it was; the matched controls stay (`resume_did_not_fail` is still the verdict for a missing session that was continued, and a measured resume with an unrefused missing session fails). The evaluation's tests are `StageEvaluationsTest`, the stage's `FaultsAndResumabilityStageTest` and `ResumabilityReportTest`. Documentation inside this deliverable: ADR `037` where it states the band, the watch entry `PM-WATCH-CLIENT-22`, the `resumability` row of the schema specification, the developer guides, `doc/Traceability.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
3. **The Javadoc of the resumability evaluation says what the stage does (documentation, re-read against the code).** `ResumabilityEvaluation` (`pm-core`, the class Javadoc around `:17-34`, the sentence at `:25`): replace the statement that a draft that declares the hold alone passes on the measured hold with what the code does since `PLAN-CL-70` (the stage never measures the hold, so a hold-only draft is `FAILED` with `form_not_measured`; the model-level `hold_continued` control of `StageEvaluationsTest` stays), and remove the wording of the deleted `ResumabilityStage.window`. Say in the progress note which sentence of the class and its parameters were stale; the check is a read of the Javadoc against `status()` and `reason()`. If deliverable 2 chose (A), the Javadoc also states the stale form as it then is. No behaviour changes in this deliverable.
   - Skills: pm-dev-java:javadoc, pm-dev-java:java-core
   - Persona: implementer
4. The generated builder check detects a dropped boolean setter at every position (tests first, R10). Added 2026-12-14 from the PLAN-CL-03 landing (`landings/PLAN-CL-03.md`, major M1, verified at merge `88e1d73ff`). (a) Verify first, at the head of `main`: `GeneratedBuilderContractTest.placeholder` answers `index % 2 == 0` for a boolean (`:372`, the same in the three copies of pm-core, pm-runtime and pm-workflow), which is `false` at every odd index, the value a builder defaults to, so a record `R(String a, boolean b, ...)` whose `b` setter was dropped builds equal to the constructor's value and the check stays green; the old check used `true` for every boolean and caught the drop; ADR `doc/adr/034` names this loss for `WebState` (`lan`, `open`) only, not for every record with a boolean at an odd position. (b) The check runs its equality twice, the second time with every boolean inverted (or one pass with all booleans `true` beside the alternating pass), in the three copies; the Javadoc and ADR 034 state what the two passes cover. (c) Add the mutation proof: a fixture record with a boolean at an odd index whose setter is dropped fails the check.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. The watch item of the hidden-character guard says what the table does (documentation only; re-read against the tree). Added 2026-12-14 from the PLAN-CL-81 landing (`landings/PLAN-CL-81.md`, L3-8) on the operator's decision of 2026-12-14 (handle-open item 3, proposal A: keep the refusal). (a) Verify first, at the head of `main`: `HiddenCharacters` refuses every `Cf` character, U+200D (the zero-width joiner) included, so an emoji sequence joined by U+200D in a summary is refused with the `hidden_characters` refusal; `doc/implementation-watch/model-work.adoc` (the item around `:1020-1024`) still lists, as a matched control, that such a sequence is written unchanged, and says the table as defined contradicts it. (b) Correct the watch item: the matched control reads 'refused', the sentence that whether the table wants a ZWJ exception is the operator's decision becomes the recorded decision (the refusal stays, a hidden joiner can disguise text in an operator-facing summary, and an emoji sequence that must be shown goes in a code block, which is written unchanged); re-read `OutboxSendTest` and the guard's tests so that none asserts the old control, and say in the progress note what was found. (c) The other statements that name U+200D as kept (the redactor of ADR core-build/009 and the queue guide) concern a different class and stay unchanged.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
6. A settings change reaches the real composer, and its position refusal is shown through it (tests first, R10). Added 2026-12-14 from the PLAN-CL-16 landing (landings/PLAN-CL-16.md, major F1, verified at merge 7cee5befe). (a) Verify first, at the head of main: PlanSettingsChange.change (:263) calls a caller-supplied nested InstanceComposition lambda, and nothing in the repository maps its values to CompositionEvent.OVERRIDE, calls PlanInstanceComposer or implements the seam (grep finds no caller of PlanSettingsChange but its test); the PlanInstanceComposer check position_not_contained (:248) is therefore not reached by any act, although the landing counts D4 as met and the ADR workflow-plan/032, the guide workflow-plan.adoc and the Traceability text say the change composes the event override; PlanSettingsChangeTest builds the seam with an EasyMock that returns Composed.PositionNotContained or Composed.Version(2) for any argument and then asserts exactly that value back (:110-115, :198-209, :247-262), so neither the refusal nor the composed version of the event override is proved by any test; the plan package already holds the engine's port InstanceComposition (compose(CompositionEvent, InstancePosition, int)), which the nested seam duplicates. (b) The act composes through the real composer: the nested seam is replaced by, or implemented over, the engine's InstanceComposition with the event OVERRIDE and the plan's position (the class and the choice at outline; one operator decision there if the request shape of the composer forces a second entry point), and a settings change that the composer refuses for the position writes nothing. (c) Tests fail at the head: a settings change over a real composer and a stored plan instance is refused position_not_contained for a version that does not contain the plan's position and leaves the document unchanged, and an accepted change answers the version the composer produced (not a fixture's), each by the line it pins removed locally; the ADR, the guide and the Traceability line say what is wired.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `99bd5e2ca`); drop what a merge since settled and name the commit.
- D1: each repaired test fails when the rule it names is switched off locally (a failing run id for each mutation, recorded in the progress note) and passes with the rule; the option-shaped id test asserts the log record by its constant and the argument vectors; the delay tests measure the gap for delay 0 and for a non-default delay; the link is asserted gone; the three cleanup cases assert the constant; no unread field stays. No production file changes.
- D2: the chosen option is stated by the operator's selection (recorded in the progress note); a harness that continues the stale session is judged as that option says, and each new behaviour fails at the drafting head (a failing run id) and passes after; the matched controls pass; ADR `037`, the watch entry, the schema row and the guides say what the code does.
- D3: the Javadoc of `ResumabilityEvaluation` agrees with `status()` and `reason()` and names no deleted method.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` and `verify` of `pm-core` and `pm-runtime` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`; the reactor-wide pre-commit run is red on a host that signs commits, see the landing of `PLAN-CL-70`, and is reported as such).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready; D4: a record with a boolean component at an odd position whose setter is dropped fails the generated check in each of the three modules; a record with its setters kept passes; ADR 034 states what the two passes cover and no loss it still names is false; each fails at the head of `main` before this plan; D5: the watch item of the hidden-character guard states that an emoji sequence joined by U+200D is refused and records the operator's decision of 2026-12-14; no test or document of the guard names the old control as holding; the redactor and queue statements are unchanged; D6: a settings change composes the event override through the real composer, and a version that does not contain the plan's position is refused position_not_contained with the document unchanged, each shown by a test over the real composer that fails when the line it pins is removed locally (a failing run id for each mutation); the composed version the change answers is the composer's, not a fixture's.

## Standing Constraints

- **Out of scope:** the isolation cleanup (`IsolationStage`, closed by `PLAN-CL-70`; its `catch` at `:242` is `PLAN-CL-04`'s), the hold form (never measured by the stage, settled by `PLAN-CL-70`), the specification's harness profile model beyond the stale form, and every minor of the `PLAN-CL-70` landing not named in Provenance.
- **Shared leftover plan:** a deliverable appended later by the orchestrator carries its own Provenance bullet and its own Done-when clause; this plan does not grow past eight deliverables.
- **ADR rule:** the next free number of `pm-runtime/doc/adr/runtime-worker/` at outline time and again before finalize (R11); never assume one. ADR `037` is corrected in place, with the correction stated in its text.
- No new hand-written double; EasyMock only. No dependency or plugin is added; no `pom.xml` edit. Format versions stay 1. Pre-1.0: no shim.
- Where the project analyses its pull requests with Sonar (`resolve` reports `sonar: configured`): an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`; a dismissal the run cannot transmit is a blocker. The merge gate reads the open-finding count at the head.

## Claim Labels

At HEAD `99bd5e2ca` (origin/main at drafting; the code read is identical at the merge `15c5f178b` of `PLAN-CL-70`). Labels: OBSERVED is VERIFIED by this drafting read.

- OBSERVED: `plainToken` refuses a null or empty id, a leading `-` and any character that is no letter, digit or `.`, `_`, `-`; `resumeForm` calls it and, on a refusal, logs `RESUME_SESSION_ID_REFUSED` and returns not measured — `pm-runtime/src/main/java/de/planmarshall/runtime/verify/ResumabilityStage.java:244-246`, `:313-316`.
- OBSERVED: the resumed job must report the first job's session id, or the resume is unmeasured — `ResumabilityStage.java:319`; so a scripted resume job that fails also leaves the resume unmeasured, which is why `anOptionShapedSessionIdIsRefused` cannot fail for the dash rule.
- OBSERVED: `anOptionShapedSessionIdIsRefused` asserts only `assertFalse(evaluation.resume().measured(), …)` — `pm-runtime/src/test/java/de/planmarshall/runtime/verify/ResumabilityReportTest.java:118-124`; `evaluateWithSessionId` answers `job(StageJobOutcome.FAILED, "refused")` for every job that is not the hold — `:168-186`.
- OBSERVED: `aZeroDelayStartsTheResumeAtOnce` asserts `assertNotNull(resumeStarted.get(), …)` and nothing about time — `ResumabilityReportTest.java:126-156`.
- OBSERVED: the stale job runs after `pause(setup.resumeDelaySeconds() + 1, …)` on the session the first job obtained, with the default delay `1` — `ResumabilityStage.java:114`, `:169`; the Javadoc beside it says a harness with a wider limit continues it and "the stage reports no staleness" (`:161-165`).
- OBSERVED: `ResumabilityEvaluation.status()` is `PASSED` only for `!resume.measured()` or both refusals true, and `reason()` is `resume_did_not_fail` for a measured resume with `!staleSessionRefused` — `pm-core/src/main/java/de/planmarshall/core/profile/stage/ResumabilityEvaluation.java:64-95`.
- OBSERVED: the class Javadoc of `ResumabilityEvaluation` still says "a draft that declares the hold alone passes on the measured hold ({@code hold_continued})" — `ResumabilityEvaluation.java:24-26`.
- OBSERVED: `StageEvaluationsTest` and `FaultsAndResumabilityStageTest` reference `ResumabilityEvaluation` — `pm-core/src/test/java/de/planmarshall/core/profile/stage/StageEvaluationsTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/verify/FaultsAndResumabilityStageTest.java`.
- OBSERVED: the watch entries `PM-WATCH-CLIENT-16` and `PM-WATCH-CLIENT-22` exist — `doc/implementation-watch/harness-profiles.adoc:178`, `:297`.
- HYPOTHESIS: the harness-profile schema specification's `resumability` row (`doc/specification/harness-profiles/01-profile-schema.adoc`, rewritten by `PLAN-CL-70`) names the stale form's behaviour and changes with deliverable 2 — verify-at-outline.
- Verify-first clause: read the files above at the head of `main`; if `PLAN-CL-04` or `PLAN-CL-72` has merged a change to `ResumabilityStage`, `StageRunner` or the register since, read its merged diff first and rebase. A refutation loops back to re-scope.

## Expected Surface

Declared by file.

- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/verify/ResumabilityReportTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/verify/IsolationCleanupReportTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/verify/IsolationStageTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/verify/FaultsAndResumabilityStageTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/ResumabilityStage.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/stage/ResumabilityEvaluation.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/stage/StageEvaluationsTest.java`
- OBSERVED: `pm-core/doc/developer/core-profile.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-worker.adoc`
- OBSERVED: `pm-runtime/doc/adr/runtime-worker/037-the-isolation-cleanup-is-anchored-at-its-workspace-root.adoc`
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-worker/NNN-the-stale-refusal-is-measured-or-reported-not-measured.adoc` (new; the number is the next free one at outline)
- OBSERVED: `doc/implementation-watch/harness-profiles.adoc`
- HYPOTHESIS: `doc/specification/harness-profiles/01-profile-schema.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `IsolationStage.java` and `StageRunner.java` (`PLAN-CL-04`'s `catch` sites), the hold form, the schema files, `pom.xml`.

- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/GeneratedBuilderContractTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/testing/GeneratedBuilderContractTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/testing/GeneratedBuilderContractTest.java`
- OBSERVED: `doc/adr/034-the-test-design-rework-follows-the-retention-table.adoc`
- OBSERVED: `doc/implementation-watch/model-work.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanSettingsChange.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanSettingsChangeTest.java`
- OBSERVED: `pm-workflow/doc/adr/workflow-plan/032-a-settings-change-composes-the-event-override.adoc`

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: `doc/Traceability.adoc` is edited by every plan of the family; `PLAN-CL-04` edits `IsolationStage.java` and `StageRunner.java` (this plan does not); `PLAN-CL-72` edits `doc/plans/owed-outside.adoc` (this plan does not).
- Adjacent to: the profile verification stages, closed by `PLAN-CL-70`; the question continuation of `PLAN-CL-72`, which cites the resumability tests.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-92-profile-verification-residue-and-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
