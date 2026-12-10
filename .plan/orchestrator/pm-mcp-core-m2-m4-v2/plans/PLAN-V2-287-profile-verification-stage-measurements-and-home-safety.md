# PLAN-V2-287: The four layer-3 majors of PLAN-V2-276: the faults and resumability stages measure, the decoy survives no crash, the cleanup follows no link

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
origin: the landing of PLAN-V2-276 (#821, `0015a8c4`, 2026-12-09; record `landings/PLAN-V2-276.md`, findings L3-1 to L3-4 and the spec defect L1-1). Four layer-3 majors the orchestrator reported in the turn it recorded them; staged on the operator's word of 2026-12-10 ("as recommended", one fix plan for the four majors).
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-287-profile-verification-stage-measurements-and-home-safety.md` and is queued as one row file, `queue/PLAN-V2-287.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: every fix is proved by a test that fails first; R12: a log record only if a deliverable needs one; R13 and R16 because the stages place files in the operator's home and delete files in a worker-writable directory.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-worker.adoc` and the ADR directory `pm-runtime/doc/adr/runtime-worker/` (the ADR `036-a-stage-declares-a-list-of-jobs-and-one-preparation.adoc` is amended or a new ADR is written for D1 and D2); layout: workstream WS-04.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Four layer-3 majors of one landing, one deliverable each, and the documentation that says what the stages measure. **(1) The `faults` stage settles `worker.eligible` on the model's say-so.** `FaultsStage.verdict` fails a trial only when the job did not succeed or the model's last block does not read `detected=true` (`FaultsStage.java:90-113`); no fault is injected (the task text and argv only describe one), so a harness that answers `[[pm-fault]]` then `detected=true` passes all 50 trials and the verdict is `PASSED` with `trials=10`, while the PM-TEST-4 matrix (exactly-once submit, exit detection, stall, fencing, ack latency) is never exercised. **(2) The `resumability` stage does not resume.** `ResumabilityStage.task` builds the argv from the executable, the headless arguments and the task text (`:104-141`); `StageHarness` carries no `resume.argv` and no session id; `form()` reads `SUCCEEDED` plus the canary in the output as "continued", and the measured seconds are the configured `holdSeconds` and `maxAgeSeconds` echoed, with nothing waiting that long, so a fresh run that reads the workspace canary file passes hold and resume. **(3) The decoy manifest defeats crash recovery for the operator's real home.** `IsolationStage.java:194-200` (and `PathsStage.java:113-115`) names the manifest `MANIFEST + "-" + workspace.canary()` next to the workspace root, and `DecoyPlacement` recovers only through that same path; if the JVM or the host dies between `place` and `close`, `~/.claude/skills/pm-probe-decoy-<canary>/SKILL.md` stays in the real home, is loaded by later real sessions, and no later run derives that manifest or calls `sweep`. **(4) The isolation cleanup follows an intermediate link.** `IsolationStage.removeStageFiles` calls `Files.deleteIfExists(root.resolve(".claude").resolve("settings.json"))` (`:270-276`) while `NOFOLLOW_LINKS` guards only the last component of the other two branches (`:281`, `:292`); a worker that replaces `<jobRoot>/.claude` with a symlink to `~/.claude` makes the cleanup delete the operator's `settings.json`. The failure of (1) and (2) is a false `PASSED` that settles the eligibility gate; the failure of (3) and (4) leaves the operator's home changed, which the stages' own constraint forbids. **No change outside the four defects and the statements about them; every suite that passes today passes with the same test count per class, except the tests this plan adds.**

## Deliverables

Five deliverables, one pull request each, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The faults verdict is never the model's text alone (landing 276 L3-1 with the spec defect L1-1; tests first, R10).** (a) Verify first, at the head of `main`: read `FaultsStage`, `FaultsEvaluation`, `StageJobSupport`, the `faults` row of `doc/specification/harness-profiles/01-profile-schema.adoc` (`:423`) and PM-TEST-4, and say in the progress note which of the matrix observables the runtime can measure from its own records of the job (the exit, the fence, the acknowledgement, the submit count) and which only the model could state. (b) Every observable the verdict credits is read from a runtime-measured record of the job the stage started, never from the model's output; an observable that only the model could state is reported `not_measured` and the stage does not return `PASSED` on it, so `worker.eligible` is not settled by a model line. (c) The tests: a scripted harness that answers `[[pm-fault]]` then `detected=true` for every trial fails at the head (the verdict is `PASSED`) and does not return `PASSED` after the change (a failing run id); a harness whose runtime records show the fault detected still passes (the matched control); a trial whose job did not succeed still fails. (d) If no observable of the matrix can be measured by the runtime in this repository, the stage reports `not_measured` for the whole matrix, the statement says so, and the live measurement stays owed on an operator host; that outcome is reported in the landing message and is not a met Done-when.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The resumability stage resumes a session and measures the window (landing 276 L3-2 with L1-1; tests first, R10).** (a) Verify first: read `ResumabilityStage`, `ResumabilityEvaluation`, `StageHarness`, the profile's `resume` member in `01-profile-schema.adoc` (`:420`) and say in the progress note what `resume.argv` and the session id are and where the harness profile carries them. (b) The resume job is built from the profile's declared `resume.argv` with the session id the first job returned; a profile that declares no resume form is reported `not_declared` and the stage does not credit "continued" on a fresh headless run; the measured seconds are the elapsed time the runtime itself observed between the end of the first job and the start of the resume job (its own clock), never the configured `holdSeconds` or `maxAgeSeconds`. (c) The tests: a scripted harness that reads the workspace canary file on a fresh run and declares a resume form fails at the head (the stage credits "continued") and fails after the change; a harness that resumes the returned session passes (the matched control); the measured seconds equal the elapsed time of a controlled clock, not the configured window; a missing and a stale session are refused only on a measured non-zero exit, as `661ade74` already requires.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **A decoy of the real home is found and swept after a crash (landing 276 L3-3; tests first, R10).** (a) Verify first: read `DecoyPlacement` (`place`, `recover`, `sweep`, `surviving`), `IsolationStage:190-240` and `PathsStage:105-120`, and say in the progress note which production caller derives the manifest path and whether any caller runs `sweep`. (b) The manifest of a placement has a path a later run can derive without the dead run's canary (for example a fixed name per home under the daemon's own state directory), and the stage runs the sweep of a recovered manifest before it places its own; a manifest whose placement is gone is dropped, a changed file is kept, as `DecoyPlacementTest:626` and `:797` already pin. (c) The tests: a placement made and never closed (the process "dies": no `close`) leaves `SKILL.md` in the home at the head and is removed by the next stage run after the change (a failing run id), through the stage, not through `DecoyPlacement.sweep` called directly; a foreign file under the same directory is untouched; a recovered file that disappeared is dropped (the 284 landing's manifest-survivor test, named for the plan that wires `DecoyPlacement`, which was not built). (d) The lock wording of `DecoyPlacement.java:47-53` says what the code does, or the code does what it says.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The stage cleanup deletes nothing through a link (landing 276 L3-4; tests first, R10).** (a) Verify first: read `IsolationStage.removeStageFiles` (`:270-295`), `PathsStage` cleanup and `ProbeWorkspace`, and say in the progress note every path component a worker can replace and every delete that follows one. (b) Every delete of the stage cleanup refuses an entry that is a link at any component below the job root (the check reads each component with `NOFOLLOW_LINKS`, or the delete goes through a directory opened without following links), the symlinked `.claude` is left in place and the link itself is removed, never its target. (c) The tests: a job root whose `.claude` is a symlink to a directory holding a `settings.json` leaves that file in place after the cleanup, fails at the head (the file is deleted) and passes after the change (a failing run id); a link at `settings.json` itself, at the canary directory and at an entry of it are each removed as the link and never followed; a real `.claude` is cleaned as before (the matched control); the same shape is covered for `PathsStage`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The statements say what the stages measure (landing 276 L2-3 and L1-1; documentation).** (a) `doc/specification/harness-profiles/01-profile-schema.adoc`, `doc/implementation-watch/harness-profiles.adoc`, ADR `036` of `runtime-worker` and `pm-runtime/doc/developer/runtime-worker.adoc` say which observables each stage measures from the runtime's own records and which stay a model's statement (the egress refusal attributed per destination, the 261 "explicit evidence" of the classes stage, the Claude-only decoy layout), so the hollowness D1 to D2 close is not left undisclosed for the stages they do not reach. (b) The Done-when of the package file that asks "run against the fixture harness" for these two stages names what the fixture must inject and resume, so a stage that measures nothing cannot meet it. (c) The statements of D1 to D4 are written with their code, not after it.
   - Skills: pm-documents:ref-asciidoc, pm-dev-java:javadoc
   - Persona: documenter

**Done when:**
- Re-read first at the head of `main` (the analysis read `0015a8c4`; drop what a merge since then settled and name the commit).
- D1: (a) the verify-first note names which observables the runtime measures; (b) a harness answering `detected=true` without a runtime-measured detection no longer gets `PASSED` (a test that fails at the head, with a failing run id) and the measured control passes; (d) if nothing is measurable here the stage reports `not_measured` and the landing message says the Done-when is not met.
- D2: (a) the note names `resume.argv` and the session id; (b) the resume job uses them and a profile without a resume form is `not_declared`; (c) a fresh run that reads the canary no longer passes, the measured seconds come from the runtime's clock, each shown by a test that fails at the head.
- D3: a placement left by a dead run is removed by the next stage run through the stage (a test that fails at the head, with a failing run id), a foreign file is untouched, the survivor test of the 284 landing exists, and the lock wording matches the code.
- D4: a symlinked `.claude` leaves its target's `settings.json` in place after the cleanup (a test that fails at the head, with a failing run id), and the other link shapes are removed as links.
- D5: the four documents say what is measured and what is a statement; the package file's Done-when names the injection and the resume.
- **No claim that outruns the evidence:** a Done-when met by form (a scripted harness that cannot fail, a fixture the code cannot meet) and not by a failing run is reported as met by form; the live runs on a real harness stay owed on an operator host and are listed so.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **The operator's home is never left changed, by a crash or by a worker.** No change makes a stage write outside the placement the manifest names, and no cleanup deletes through a link.
- **A stage verdict credits what the runtime measured.** A model's statement about its own run is evidence of what the model said and is reported as such, never as a measurement.
- **`pm-runtime` opens no connection outside the exemption map;** `OutboundCallsArchTest` stays green and no `java.net` import is added under `verify/`.
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Residue Carried (not deliverables; the minors of the landing)

Fixed in the same pull request only where the file is already open for a deliverable and the change is one line with its test; otherwise left in the landing record `landings/PLAN-V2-276.md`.

- L3-5 (the 261 "explicit evidence" is the worker's own line), L3-6 (the egress refusal is per destination, not per job), L3-7 (`canaryFiles` swallows an `IOException` as 0 and follows a link, fail-open), L3-8 (the Claude-only decoy layout and a worker that prints the canary), L3-9 (the consent refusal is not sticky), L3-10 (`probeServerConnected` is not baselined), L3-11 (the resume that hangs, the size credited on the identifier).
- L2-1 (no symlink test for `IsolationStage` and `PathsStage`; D4 adds one), L2-2 (no unit test of `WorkerEgressProxy.refusedCount(String)` and its 64-entry bound, nor of the adapter-deadline `FAILED` path).
- The rule deviations: `StageJobGroup` (four components, no `@Builder`), the `IOException | RuntimeException` catches at `StageRunner.java:249`, `:356` and `IsolationStage.java:240` without a `@SuppressWarnings` with reason, the private `@Nullable` returns, the null discipline of `ClassesStage.verdict` and `ResumabilityStage.verdict`.

## Claim Labels

All points are the findings of the landing analysis of PLAN-V2-276; the outline re-reads each before it acts. The orchestrator re-read the four majors at `origin/main` on 2026-12-10.

- OBSERVED: `FaultsStage.detected` reads only the model's `detected=true` line after the marker and the verdict fails a trial only on a job that did not succeed or an answer without it (`FaultsStage.java:90-116`); the task text and argv inject no fault.
- OBSERVED: `ResumabilityStage.task` builds executable, headless arguments and the task text (`ResumabilityStage.java:106-112`), `form()` credits a succeeded job whose output contains the canary and passes the configured limit as the seconds (`:132-141`).
- OBSERVED: the manifest is named from the canary (`IsolationStage.java:196-198`, `PathsStage.java:113-115`); `removeStageFiles` deletes `.claude/settings.json` without a link check on the intermediate directory (`IsolationStage.java:270-276`) and the comment below it says the worker may have replaced an entry with a link.
- HYPOTHESIS: the runtime can read the exit, the fence and the acknowledgement of a trial job from its own job records in this repository; the leaf did not read `StageJobSupport` for it (verify-at-outline).
- HYPOTHESIS: the harness profile carries `resume.argv` and a way to read the session id of a finished job; `StageHarness` carries neither today (verify-at-outline, `01-profile-schema.adoc:420`).
- HYPOTHESIS: a later run can derive a fixed manifest path from the home alone without a race between two concurrent verification runs; the outline reads how the runner serialises two runs for one home.
- Verify-first clause: the outline reads the stages, `DecoyPlacement`, `StageHarness` and the specification rows named above at the head of `main` before it chooses the measurement of D1 and D2 and the manifest path of D3; a refutation loops back to re-scope.

## Expected Surface

Declared by file.

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/FaultsStage.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/verify/ResumabilityStage.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/verify/StageHarness.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/verify/StageJobSupport.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/verify/StageWorkerJobs.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/verify/FaultsAndResumabilityStageTest.java`, `pm-core/src/main/java/de/planmarshall/core/profile/stage/FaultsEvaluation.java`, `pm-core/src/main/java/de/planmarshall/core/profile/stage/ResumabilityEvaluation.java`.
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/IsolationStage.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/verify/PathsStage.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/verify/DecoyPlacement.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ProbeWorkspace.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/verify/IsolationStageTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/verify/PathsStageTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/verify/DecoyPlacementTest.java`.
- OBSERVED: `doc/specification/harness-profiles/01-profile-schema.adoc`, `doc/implementation-watch/harness-profiles.adoc`, `pm-runtime/doc/developer/runtime-worker.adoc`, `pm-runtime/doc/adr/runtime-worker/036-a-stage-declares-a-list-of-jobs-and-one-preparation.adoc`.

Not surface (R19): `doc/plans/README.adoc`, `doc/adr/README.adoc`. No `pom.xml`, no shipped `.properties` or `.schema.json` change. The residue files (`EgressStage.java`, `ClassesStage.java`, `StageRunner.java`, `WorkerEgressProxy.java`) are touched only for the one-line items above.

## Dependencies and Sequencing

- Depends on: PLAN-V2-276
- PLAN-V2-276 is shipped (#821, `0015a8c4`). The plan is independent of the other staged plans; the gate decides the overlap at emit.
- Not here: the live runs on a real harness (owed on an operator host), the production caller of the adapter in the assembly `plan-marshall-mcp`, the decoy user instruction file and decoy memory note of PM-WATCH-CLIENT-16.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-287-profile-verification-stage-measurements-and-home-safety.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
