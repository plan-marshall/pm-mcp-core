# PLAN-CL-72: The continuation after a question: the resume gate, the losses of a continuing worker, and the inline settings

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
package: question-continuation, client-profile-measured-values

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-72-question-continuation-resume-gate-and-inline-settings.md` and is queued as one row file, `queue/PLAN-CL-72.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R18, R19, R20.

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-worker.adoc` and `runtime-launch.adoc`, `pm-core/doc/developer/core-profile.adoc`, `pm-workflow/doc/developer/workflow-question.adoc`; ADR directories `pm-runtime/doc/adr/runtime-worker/`, `pm-runtime/doc/adr/runtime-launch/`, `pm-core/doc/adr/core-profile/`; the next free number per directory at outline time (R11).
- R12 log message holder: `RuntimeLogMessages` (`de.planmarshall.runtime.log`, prefix `PM_RUNTIME`), only where a deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `cui-logging`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

A task that asks a question can continue in three forms (hold, suspend and resume, fallback); the library decides the form and the supervisor carries the hold, but nothing starts a resumed generation from the stored session, nothing produces six of the eight fallback reasons (`session_missing`, `resume_expired`, `configuration_changed`, `harness_changed`, `worktree_moved`, `resume_unacknowledged`), and the losses of a continuing worker and the restart sweep of a suspended task are not covered. This plan builds the resume gate and its refusals, the losses and the restart sweep, and the scenarios of the package's Done When, and adds the profile member `headless.inline_settings` (validated by `core.profile`, merged into the launch's inline configuration) so every bound a harness keeps is a declared one. It then flips the rows of its two packages (`question-continuation` to `done`, or `blocked` naming its recipient if a tail remains; `client-profile-measured-values` to `blocked` naming its recipient) and writes their tails into the register `doc/plans/owed-outside.adoc`.

## Provenance

- Package `question-continuation` T3 (the resume: launch of a resumable role, suspension, the resumed generation started from the stored session and leased the task, with the refusals): deliverable 1.
- Package `question-continuation` T6 (the losses of a continuing worker and the restart sweep): deliverable 2.
- Package `question-continuation` T5 (the fallback and the answer in the next task) and the scenario matrix of its Done When: deliverable 3.
- Package `client-profile-measured-values` T2 (`headless.inline_settings` validated and merged by the launch): deliverable 4.
- Package `question-continuation` T1, T2, T4, T7, T8: built, not carried. Package `client-profile-measured-values` T1, T3, T4, T5 (the measured values of the shipped profiles and of the OpenCode 2.x profile, the `questions` values of the shipped roles, the values handed to `pm-api`): blocked outside, the section _Blocked outside_ written by PLAN-CL-01; the values come from `plan-marshall-mcp` / `question-loop-follow-up` and land in `pm-mcp-clients`.
- The row flips of `question-continuation` and `client-profile-measured-values` and their register lines: this plan's own act (grilling pass 3, A-5), deliverable 3 (c).

## Deliverables

1. **The resume gate (tests first, R10).** (a) Verify first, at the head of `main`: read `LaunchComposer.mayResume`, `WorkerStartRequest.resumeSessionId`, `WorkerSupervisor` (the start with a resume session), `WorkerRecycling` (the suspension at the end of a hold) and the specification paragraph "Resume refused"; say in the progress note which part of the resume already exists and which `FallbackReason` has a producer. (b) A suspended task is resumed by a new generation started from the stored harness session and leased the task; the resume falls back, with the reason recorded on the task, when the stored session is missing (`session_missing`) or older than its limit (`resume_expired`), the role's configuration digest changed (`configuration_changed`), the enrolled harness version changed (`harness_changed`), the plan's worktree is no longer at the head it had at the suspension (`worktree_moved`), or the resumed generation does not acknowledge within its deadline (`resume_unacknowledged`). Done when: each of the six reasons is produced from a fixture state and recorded on the task, and a resume of an intact suspension continues in a new generation; each fails at `820d9a5c` (the six constants have no producer in `pm-*/src/main`) with a failing run id; a hold that continues after `ack` is the matched control.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The losses of a continuing worker and the restart sweep (tests first, R10).** (a) Verify first: read `LossDetection`, `WorkerProtocol.holdEnded`, `WorkerRecycling` and the specifications "Missing answer acknowledgement" and "Worker budget"; say which of the losses below already has a test. (b) A continuing worker that does not acknowledge the answer within the harness's acknowledgement deadline (where the acknowledgement is not informational) is a loss; a hold that reaches the role's token budget ends and the task is suspended where it may resume, else falls back; the hold time lies outside the worker budget; a restart of the runtime finds a suspended task and sweeps it (resumes it or falls back with its reason) and never leaves it leased to a generation that no longer exists; usage after a continuation is marked `continuation`. Done when: each of the five behaviours is shown by a test with a fixture harness that fails at `820d9a5c` where it is not already built (a failing run id) and by a matched control where it is.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java-cui:cui-logging, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The fallback, the answer in the next task, the scenario matrix and the two package rows (tests first, R10).** (a) Verify first: read `workflow.question.QuestionContinuation`, `workflow.hypermedia.Answers` and `AnswerFact`, and the specification "The Answer in the Next Task"; say what the fallback and `facts.answers` already do. (b) The remaining behaviour of the fallback: the task closes `asked` with its reason and the answer reaches the next task as `facts.answers`; `ask fresh` and a role without `questions` never continue; the last offered `ask` is kept per state entry and per plan task. These behaviours are `pm-workflow`'s and are tested there, in `QuestionContinuationTest` and `AnswersTest` (`pm-workflow/src/test/.../workflow/question/`, `.../workflow/hypermedia/`), not in a `pm-runtime` scenario (grilling pass 4, A-12). The scenarios of the package's Done When are covered end to end on a fixture harness and role in `SupervisorScenarioTest` or its successor: a hold continuing after `ack`, a resume in a new generation, each fallback reason, a missing answer acknowledgement, the token budget reached while holding, a restart with a suspended task, and the hold time outside the worker budget; the stage `resumability` is PLAN-CL-70's and is not tested here (Operator (2026-12-11, grilling pass 2, H26)): the package's Done-When item "the stage on a fixture harness" (`question-continuation.adoc:42`) is met by PLAN-CL-70's tests (`FaultsAndResumabilityStageTest`, `IsolationStageTest`), which the pull request cites, and the item is removed from the package's Done When. Documentation: `workflow-question.adoc`, `runtime-worker.adoc`, PM-WATCH-DISP-28 of `doc/implementation-watch/model-work.adoc` amended to what is covered, and `doc/Traceability.adoc` rows of PM-WORK-2 and PM-WF-12 brought to what is built. (c) The two rows (grilling pass 3, A-5): the tails of both packages (the transport that calls the supervisor's entries and the adapter that suspends or falls back, `plan-marshall-mcp` assembly; the live resume on a real harness, an operator host; the measured values of `client-profile-measured-values` T1, T3, T4, T5, `plan-marshall-mcp` / `question-loop-follow-up` and `pm-mcp-clients` `pm-api`) are written by this plan into `doc/plans/owed-outside.adoc`, each with its recipient; then `question-continuation` is flipped to `done` without a link and its file deleted, or, if a tail of it remains that this repository still owes to the package, to `blocked` naming the recipient; and `client-profile-measured-values` is flipped to `blocked` naming its recipient (`plan-marshall-mcp` / `question-loop-follow-up`), its file keeping the section _Blocked outside_ that PLAN-CL-01 wrote. Done when: each scenario passes against a harness that can fail it (a failing run id for each behaviour not built at `820d9a5c`); the stage item is gone from the package's Done When with PLAN-CL-70's tests cited; every tail is a register line with its recipient; `question-continuation` reads `done` (file gone) or `blocked` with a named recipient, and `client-profile-measured-values` reads `blocked` with a named recipient.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester
4. **`headless.inline_settings`: validated by `core.profile`, merged by the launch (tests first, R10).** (a) Verify first: read the member in `harness-profile-v1.schema.json`, `ProfileValidator`, `HeadlessBlock`, `LaunchComposer.inlineAgent` and the specification paragraph "Inline settings", and say in the progress note where the merge belongs. (b) The member is validated as `null` or an object; a key `{{provider}}` is replaced by the provider of the worker's model (the part before its first `/`); the launch merges the object into the inline configuration document it renders into `{{agent}}`, beside the agent and the MCP configuration, which stay the server's and are never part of the member (a key that would overwrite them is refused). A profile whose `inline_settings` is `null` launches as before. (c) Documentation: `core-profile.adoc`, `runtime-launch.adoc`, and PM-WATCH-CLIENT-17 states the member as built, the checked OpenCode 2.x values staying owed. Done when: a profile with an object, with `null`, and with a key that collides with the agent or the MCP configuration each take their path, and the merged inline configuration of a launch carries the provider-resolved keys, each shown by a test that fails at `820d9a5c` (the launch merges nothing: `LaunchComposer.inlineAgent` builds the agent alone).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- **No claim that outruns the evidence:** a Done-when met by form (a fixture harness that cannot fail) and not by a failing run is reported as met by form; the live runs stay owed.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-runtime -am` and `-pl pm-core -am`, and `test -pl pm-workflow -am` (deliverable 3 (b)) green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the `.pmwf` units of the question loop, the tool `ask`'s routes, the question bound (T7, built), the measured values of the shipped profiles and the shipped profile documents (`pm-api`), the parsing of `headless.resumability`, the stage `resumability` (`ResumabilityStage`, PLAN-CL-70).
- Operator (2026-12-11, grilling pass 2, H26): the scenario "the stage `resumability` on a fixture harness" leaves deliverable 3's matrix; PLAN-CL-70 alone owns that stage's behaviour and tests.
- **Owed outside (recipient):** the transport that calls the supervisor's hold entries and the adapter that suspends or falls back (`plan-marshall-mcp`, assembly); the checked OpenCode 2.x `inline_settings` values and the measured `headless.resumability` values (`pm-mcp-clients` `pm-api`, measured by `plan-marshall-mcp` / `question-loop-follow-up`); the live resume on a real harness (an operator host). This plan writes each into `doc/plans/owed-outside.adoc` (deliverable 3 (c)).
- Orchestrator (2026-12-11, grilling pass 3, A-8, ~95 %): the resume gate produces six fallback reasons, not five (`session_missing`, `resume_expired`, `configuration_changed`, `harness_changed`, `worktree_moved`, `resume_unacknowledged`); the Objective, deliverable 1 and its Done when say six.
- Orchestrator (2026-12-11, grilling pass 3, A-5, ~90 %): deliverable 3 flips `question-continuation` (`done`, or `blocked` naming the recipient if a tail remains) and `client-profile-measured-values` (`blocked`, recipient named) and writes their tails into `doc/plans/owed-outside.adoc`; the package's "stage on a fixture harness" item is met by PLAN-CL-70's tests, cited, and removed from the package's Done When.
- Orchestrator (2026-12-11, grilling pass 3, A-6, ~90 %): this plan overlaps PLAN-CL-73 on `WorkerSupervisor.java` and `WorkerSupervisorStartTest.java` (never run concurrently) and PLAN-CL-02 on `ProfileValidator` and `ProfileValidatorTest`.
- **Operator decisions still owed (R07):** none for the code; the format of the stored session record is settled at the outline from the specification, and a contradiction is reported through the inbox, not chosen.
- **ADR rule (R11):** an ADR for each design decision (the resume gate's order of refusals; the merge rule of `inline_settings`); the next free number per directory at outline time, never assumed.
- A resume is never started for a harness whose resume of a missing session starts a new session (`resume: null`); no generation resumes without the context it is resumed for.
- `pm-runtime` opens no connection outside the exemption map. No new hand-written double (EasyMock); no dependency or plugin added; the pre-commit gate's canonical output is not undone.
- Where the project analyses its pull requests with Sonar: an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection, transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.
- Orchestrator (2026-12-11, grilling pass 3, follow-up of A-4/A-5, ~90 %): this plan writes its tails into `doc/plans/owed-outside.adoc`, which `PLAN-CL-01` creates, so `PLAN-CL-01` is a prerequisite, as for `PLAN-CL-70` and `PLAN-CL-71`.
- Orchestrator (2026-12-11, grilling pass 4, A-12, ~75 %): the fallback, `facts.answers` and the last offered `ask` of deliverable 3 (b) are tested in `pm-workflow` (`QuestionContinuationTest`, `AnswersTest`), and the build runs `test -pl pm-workflow -am`.

## Claim Labels

- OBSERVED: `FallbackReason` declares eight constants (`NOT_ALLOWED`, `HOLD_EXPIRED`, `RESUME_EXPIRED`, `SESSION_MISSING`, `CONFIGURATION_CHANGED`, `HARNESS_CHANGED`, `WORKTREE_MOVED`, `RESUME_UNACKNOWLEDGED`; `QueueTaskRecord.java:511-527`); only `NOT_ALLOWED` and `HOLD_EXPIRED` have a producer in `pm-*/src/main` (path query at `820d9a5c`).
- OBSERVED: `WorkerStartRequest` carries `resumeSessionId` (`WorkerStartRequest.java:38-44`), `WorkerSupervisor` passes it on (`:617`) and `LaunchComposer.mayResume` reads `resumeWithinSeconds` and `resumeArgv` (`:361`); the Traceability row of PM-WORK-2 says the supervisor that starts the resumed generation from the stored session and the launch of a resumable role are not wired.
- OBSERVED: `workflow.hypermedia.Answers` and `AnswerFact`, and `workflow.question.QuestionContinuation` and `QuestionBound`, exist; `WorkerProtocol.holdEnded` (`WorkerProtocol.java:84`) and the suspension in `WorkerRecycling` (`:243`) exist.
- OBSERVED: `headless.inline_settings` is a schema member (`harness-profile-v1.schema.json:263`) read by the verification stage (`SettingsStage`, `ProfileWorkerEligibility.java:322`), and no class under `launch/` merges it: `LaunchComposer.inlineAgent` (`:365`) builds the agent object only.
- HYPOTHESIS: the restart sweep of a suspended task has no implementation (verify-first, D2(a): `worker/` for a startup scan of suspended tasks).
- HYPOTHESIS: the last offered `ask` per state entry and per plan task is not yet kept (verify-first, D3(a): `QuestionContinuation`, `TaskProtocol`).
- Verify-first clause: the outline reads the classes named in each deliverable's (a) at the head before it scopes; a refutation loops back to re-scope.

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerRecycling.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerProtocol.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/LossDetection.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ResumeGate.java` (new; the refusals of D1, exact name at the outline)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/launch/LaunchComposer.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/launch/HeadlessBlock.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/profile/ProfileValidator.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/question/QuestionContinuation.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/question/QuestionContinuationTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/hypermedia/AnswersTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/SupervisorScenarioTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerSupervisorStartTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerLossDetectionTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerRecyclingTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/launch/LaunchComposerTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/profile/ProfileValidatorTest.java`
- OBSERVED: `pm-runtime/doc/developer/runtime-worker.adoc`, `pm-runtime/doc/developer/runtime-launch.adoc`, `pm-core/doc/developer/core-profile.adoc`, `pm-workflow/doc/developer/workflow-question.adoc`
- OBSERVED: `doc/implementation-watch/model-work.adoc`, `doc/implementation-watch/harness-profiles.adoc`
- OBSERVED: `doc/plans/question-continuation.adoc` (deleted if the row flips to `done`), `doc/plans/client-profile-measured-values.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` (the rows of `question-continuation` and `client-profile-measured-values` only)
- HYPOTHESIS: `doc/plans/owed-outside.adoc` [append] (created by PLAN-CL-01)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `doc/LogMessages.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/profile/stage/` (the evaluations), the shipped profile documents, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-01
- Nothing in this plan uses the short landings or the create-scope sequence of PLAN-CL-82, so it has no edge to it (Orchestrator (2026-12-11, grilling pass)).
- Waits outside this epic: none. PLAN-V2-52 (old epic) has landed (#851) its edits of `pm-core/.../core/profile/`; deliverable 4 edits `ProfileValidator`, so it re-reads the class at the head of `main`. PLAN-CL-71 deliverable 4 edits `HarnessProfileRenderer` in the same package, a different class.
- Overlaps with: PLAN-CL-73 (`WorkerSupervisor.java` and `WorkerSupervisorStartTest.java`, also edited there; never run concurrently with PLAN-CL-73); PLAN-CL-02 (`ProfileValidator.java` and `ProfileValidatorTest.java`, whose refusal message and test PLAN-CL-02 changes, and its renames in `runtime.worker`; run CL-02 first or last, never concurrently); PLAN-CL-70 (`runtime.verify` and `ProbeWorkspace`, other classes; the stage `resumability` and its tests are PLAN-CL-70's alone, H26, and deliverable 3 cites them). Ordered after PLAN-CL-01 (a prerequisite, grilling pass 3), which creates `doc/plans/owed-outside.adoc` and the _Blocked outside_ section of `client-profile-measured-values.adoc` that deliverable 3 (c) relies on; `doc/plans/README.adoc` and the register are shared with every plan that flips its own row: rebase, never hold. PLAN-CL-04 edits `worker`-adjacent `catch (RuntimeException ...)` sites in `job/` and `verify/` only.
- Adjacent to: PLAN-CL-14 (plan pause and start) uses the same supervisor entries for a pause `now`; no shared class is expected.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-72-question-continuation-resume-gate-and-inline-settings.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
