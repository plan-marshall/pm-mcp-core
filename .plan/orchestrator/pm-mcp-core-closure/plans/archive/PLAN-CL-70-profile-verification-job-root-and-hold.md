# PLAN-CL-70: The profile verification stages: the job-root link, the hollow hold and the resume form's residue

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
package: profile-verification-stages

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-70-profile-verification-job-root-and-hold.md` and is queued as one row file, `queue/PLAN-CL-70.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R14, R16, R18, R19, R20. (R10: every fix is proved by a test that fails first; R14 and R16: the isolation stage deletes files in a worker-writable directory next to the operator's home.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-worker.adoc`; the ADR directory `pm-runtime/doc/adr/runtime-worker/` only if a deliverable takes a new design decision (the next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-security`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

The profile-verification stages are built, but two of their measurements say more than the code proves. The isolation cleanup deletes below a job root without ever testing the root itself, so a worker that replaces its own working directory `work` with a link makes the stage delete the operator's files; and the hold form of the `resumability` stage credits any fresh headless run that names the canary, over that run's own elapsed time, although nothing on the stage's job path asks, answers or sees a held generation continue. This plan closes both, corrects the three statements that overclaim them, takes the resume form's residual defects, and closes the package `profile-verification-stages`. **No change outside these defects and the statements about them.**

## Provenance

- PLAN-V2-299 D1 (the job-root link of the isolation cleanup; landing 287 L3-1): deliverable 1.
- PLAN-V2-299 D2 (the hollow hold; landing 287 L3-2 and its layer-2 D2 major): deliverable 2.
- PLAN-V2-299 D3 (the statements): folded into deliverables 1 and 2 (the watch statement and the developer guide with D1 and D2, the `MANIFEST_NAME` Javadoc with D1, the package row and the register lines with D3).
- PLAN-V2-299 "Residue Carried" L3-5 (a worker-made entry in the canary directory): folded into deliverable 1; L3-9 (the `@Nullable` returns): folded into deliverable 2; L3-7, L3-8 and L1-6 (resume form): deliverable 3.
- Regrounding carry `DecoyPlacement.java:254` (the decoy manifest below `java.io.tmpdir`): NOT built, operator-deferred ("Keep /tmp and record it as owed", 2026-12-10); recorded under Standing Constraints.
- Package `profile-verification-stages`: all six tasks are built; this plan flips the row once D1 to D3 have landed.

## Deliverables

1. **No delete of the isolation cleanup follows a link at or above the job root (tests first, R10).** (a) Verify first, at the head of `main`: read `IsolationStage.prepare`, `placeLaunch`, `removeStageFiles`, `deleteBelow` and `ProbeWorkspace.jobDirectory`, and say in the progress note every path component between the workspace root and each deleted entry that a worker can replace, for the fallback job root `job-isolation-N/work` and for the non-fallback root. (b) Every delete is anchored at a directory the stage created and the worker cannot replace without the stage noticing: a job root, or a component between the workspace root and it, that is a link or no longer is the directory the stage created, is removed as the link or left alone and reported, and its target is never entered; the instruction files are deleted the same way. A worker-made non-empty directory in the canary directory no longer makes `close()` throw and lose every stage result (L3-5). (c) Documentation: `doc/implementation-watch/harness-profiles.adoc` (the "follows no link at any component" statement) and `runtime-worker.adoc` say what the cleanup guards, and the Javadoc of `DecoyPlacement.MANIFEST_NAME` names the stages that recover a killed placement (isolation and paths); no other line of `DecoyPlacement` changes. Done when: a fallback `work` replaced by a link to a directory holding `.claude/settings.json` leaves that file in place, fails at `820d9a5c` (the file is deleted) and passes after (a failing run id); the link itself is gone and its target untouched (both asserted); a real `work` is cleaned as before (the matched control); a non-empty worker-made directory in the canary directory is removed or reported without an exception.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The hold form is never credited without a measured cycle (tests first, R10).** (a) Verify first: read `ResumabilityStage` (`HOLD_TASK`, `verdict`, `form`, `window`), `StageWorkerJobs`, `StageObservation` and the `resumability` row of `01-profile-schema.adoc`, and confirm in the progress note that the stage's job path references no `holdOpened` or `answerDelivered` (it cannot observe a worker's ask, answer it after a chosen window and see the same generation continue). (b) The hold is reported unmeasured with the same `notMeasured` the resume form uses; the stage never reports `hold=true`; the live measurement of a hold is owed on an operator host and written into the register `doc/plans/owed-outside.adoc` (grilling pass 3, A-7). Should the verify-first find the head already observing such a cycle, that is a refutation of this deliverable and loops back to re-scope; it is not built here. `ResumabilityStage.window` and `StageObservation.measuredNanos` return `Optional`, not `@Nullable` (L3-9). (c) Documentation: the watch item and `runtime-worker.adoc` state that the hold is unmeasured by the stage after the change, and the live hold, resume and fault measurements are lines of `doc/plans/owed-outside.adoc` with their recipient (deliverable 3 writes them). Done when: a scripted harness whose fresh headless run reads the canary and succeeds, under a hold-only draft, is credited `hold=true` at `820d9a5c` and is reported unmeasured after the change (a failing run id); no draft the stage runs reports `hold=true`, and a hold-only draft does not reach `PASSED`; the resume form's tests of PLAN-V2-287 pass unchanged (the matched control).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
3. **The resume form's residue, and the package's closing (tests first, R10).** (a) Verify first, each at the head: the session id from a worker's result is substituted unescaped into the resume argv (`ResumabilityStage.resumeTask`) (L3-7); the stale-session refusal measures an id it did not obtain again (L3-8); the resume form inserts no delay, so `max_age_seconds` is the runner's latency where the row asks "after the chosen delays" (L1-6). A point the head has settled is reported as settled by name, not rebuilt. (b) What remains: a session id that is no plain token is refused before it reaches an argument vector and leaves the resume unmeasured rather than aborting the run; the stale refusal runs on the id of the first job; the delay is the chosen one. (c) The package's tails (the live hold, resume and fault-matrix measurements on a real harness, PM-WATCH-CLIENT-22, owed on an operator host; the assembly's wiring of `resume.argv` and the session id, `plan-marshall-mcp`) are written by this plan into the register `doc/plans/owed-outside.adoc` (created by PLAN-CL-01), each with its recipient; then the package row `profile-verification-stages` is flipped to `done` without a link in `doc/plans/README.adoc` and the package file is deleted (grilling pass 3, A-4). Done when: each remaining point is shown by a test that fails at `820d9a5c` with a failing run id; every tail is a register line with its recipient; the row reads `done` without a link and the package file is gone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- **No claim that outruns the evidence:** a Done-when met by form (a scripted harness that cannot fail) and not by a failing run is reported as met by form; the live runs on a real harness stay owed on an operator host and are listed so.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the decoy manifest's location (`DecoyPlacement.java:254` stays below `java.io.tmpdir`, operator-deferred 2026-12-10), the stage evaluations of `pm-core/src/main/java/de/planmarshall/core/profile/` (read only; the evaluations are right, the stage's measurement was not), any new stage, any `pom.xml` or shipped `.properties` / `.schema.json` change.
- **Owed outside (recipient):** the live hold, resume and fault-matrix measurements on a real harness (an operator host); the assembly's wiring of `resume.argv` and the session id (`plan-marshall-mcp`). This plan writes each into `doc/plans/owed-outside.adoc` (deliverable 3).
- **Operator decisions still owed (R07):** none for this plan; the tmpdir manifest stays deferred.
- **ADR rule (R11):** an ADR only if D1's anchoring or D2's branch is a new design decision; take the next free number of `pm-runtime/doc/adr/runtime-worker/` at outline time and renumber against `origin/main` before finalize.
- The operator's home is never left changed by a worker: no delete of the stage cleanup enters a link at any component from the workspace root down.
- A stage verdict credits what the runtime measured; a model's output naming the canary is evidence of what the model read, never of a held or resumed generation.
- Operator (2026-12-11, grilling pass 2, H26): this plan alone owns the behaviour of the stage `resumability` (`ResumabilityStage`, deliverable 2's hold crediting: unmeasured, never `hold=true`, and deliverable 3's resume form); PLAN-CL-72 no longer tests that stage on a fixture harness.
- `pm-runtime` opens no connection outside the exemption map; `OutboundCallsArchTest` stays green and no `java.net` import is added under `verify/`.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin added; the pre-commit gate's canonical output is not undone.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

- Owed outside (2026-12-11): the live fault-matrix run is PM-WATCH-CLIENT-22; name it in the landing.
- Orchestrator (2026-12-11, grilling pass 3, A-4, ~90 %): deliverable 3 flips `profile-verification-stages` to `done` with no link, deletes the package file and writes its tails into `doc/plans/owed-outside.adoc` itself; the register exists only after PLAN-CL-01, so this plan is ordered after it (the dependency line).
- Orchestrator (2026-12-11, grilling pass 3, A-7, ~90 %): deliverable 2 is settled on the unmeasured branch: the stage never reports `hold=true`, and the live measurement of a hold is owed (owed-outside register); the former if/else is removed.
- Orchestrator (2026-12-11, grilling pass 4, A-5/A-18, ~90 %): PLAN-CL-04 also edits `IsolationStage.java` (its generic catch at `:242`); the overlap is declared in both specs, soft order PLAN-CL-04 first, and the former line that called it a different file is corrected.
- Orchestrator (2026-12-11, grilling pass 5, A-13, ~80 %): hard edge PLAN-CL-72 → PLAN-CL-70; PLAN-CL-72 closes `question-continuation` on this plan's stage tests only after this plan has landed.

## Claim Labels

- OBSERVED: `removeStageFiles` and `deleteBelow` test only the components below the job root for a link; the canary-directory entries are removed with `Files.deleteIfExists(entry)` (`IsolationStage.java:276-300`, `:306-322`, the entry delete at `:291`); the instruction files are deleted by `deleteBelow(workspaceRoot, ...)` (`:230`).
- OBSERVED: the fallback job root is `job-<stage>-<index>/work` (`ProbeWorkspace.java:176`) and the last fallback launch writes its instruction file into the parent of that root (`IsolationStage.java:260-263`).
- OBSERVED: the hold is `form(observations, 0, canary, window(observations, 0), MAX_HOLD_SECONDS)` (`ResumabilityStage.java:182-185`), and `form` credits a job that `SUCCEEDED` and whose output contains the canary (`:246-260`); `window` and `StageObservation.measuredNanos` return `@Nullable` (`ResumabilityStage.java:267`, `StageObservation.java:68`).
- OBSERVED: no class under `pm-runtime/src/main/java/de/planmarshall/runtime/verify/` references `holdOpened` or `answerDelivered`; they appear only in `worker/` and `start/StalledScopeDetector.java` (path query at `820d9a5c`).
- OBSERVED: the watch statement "cleanup follows no link at any component" is `doc/implementation-watch/harness-profiles.adoc:378`; the `MANIFEST_NAME` Javadoc (`DecoyPlacement.java:83-87`) says recovery happens "by the next run of any stage" while only `IsolationStage:197` and `PathsStage:114` call `manifestFor`.
- OBSERVED: the session id is substituted into the resume argv by `argument.replace(SESSION_ID_PLACEHOLDER, sessionId)` (`ResumabilityStage.java:172`).
- HYPOTHESIS: a worker can replace its own `work` with a link, because the stage writes the launch's parent directory and the confinement grants the worker that write access (verify-first, D1(a): the directory permissions the confinement grants).
- HYPOTHESIS (settled for the design, A-7): nothing on the stage's one-shot job path answers an ask, so the hold is reported unmeasured (verify-first, D2(a): `StageWorkerJobs`, `StageFacts`; a refutation loops back to re-scope).
- HYPOTHESIS: L3-8 and L1-6 are still present at the head (verify-first, D3(a): `ResumabilityStage.verdict`, `resumeForm`, the stale-session branch).

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/IsolationStage.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ProbeWorkspace.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/ResumabilityStage.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/StageObservation.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/verify/DecoyPlacement.java` (the Javadoc of `MANIFEST_NAME` only)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/verify/IsolationStageTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/verify/FaultsAndResumabilityStageTest.java`
- OBSERVED: `doc/implementation-watch/harness-profiles.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-worker.adoc`
- OBSERVED: `doc/plans/profile-verification-stages.adoc` (deleted)
- OBSERVED: `doc/plans/README.adoc` (the row of `profile-verification-stages` only)
- HYPOTHESIS: `doc/plans/owed-outside.adoc` [append] (created by PLAN-CL-01)

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/profile/` (read only), `doc/specification/harness-profiles/01-profile-schema.adoc` (the row is right), `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-01
- Ordering: PLAN-CL-01 creates `doc/plans/owed-outside.adoc`, into which deliverable 3 writes the package's tails; `doc/plans/README.adoc` and the register are shared with every plan that flips its own row or writes its own tails: rebase, never hold.
- Waits outside this epic: none. PLAN-V2-52 (old epic) has landed and touched `pm-core/.../core/profile/`, which this plan only reads; re-read it at the head of `main`.
- Overlaps with: PLAN-CL-02 (`harness-names-in-code`) edits the same `runtime.worker` and `runtime.verify` files by rename; run CL-02 first or last, never concurrently. PLAN-CL-04 sweeps the generic catches, among them `IsolationStage.java:242` (`IOException | RuntimeException`), a file this plan edits: soft order, no edge, PLAN-CL-04 first, never concurrently; whichever lands second rebases.
- Gate for: PLAN-CL-72 (hard edge PLAN-CL-72 → PLAN-CL-70, grilling pass 5, A-13): PLAN-CL-72 D3 removes the package item "the stage on a fixture harness" of `question-continuation` as met by this plan's tests, which hold only once deliverable 2 has landed.
- Adjacent to: PLAN-CL-72 (`runtime.worker` resume gate) and PLAN-CL-73 (`runtime.job`) touch other classes of the same module. PLAN-CL-72 has no scenario of the stage `resumability`; that stage's tests are this plan's (Operator (2026-12-11, grilling pass 2, H26)).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-70-profile-verification-job-root-and-hold.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
