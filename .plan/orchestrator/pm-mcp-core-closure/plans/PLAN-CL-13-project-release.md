# PLAN-CL-13: The release of a project ends its work as the operator ends it

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
package: epic-resource-and-release

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-13-project-release.md` and is queued as one row file, `queue/PLAN-CL-13.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R18, R19, R20. (R14: the release is a durable multi-step protocol that a crash must resume; R12: its audit and log records; R16: the sequencing classes and `EndCause` are `pm-runtime` code.)

Plan parameters:

- R06 developer documentation: the developer guide of the `pm-runtime` package that holds the release's sequencing (named at outline), `pm-core/doc/developer/core-store.adoc` for the record and the enrolment gate, `pm-workflow/doc/developer/workflow-epic.adoc` for the epic's release transition; ADR directories of those packages.
- R12: log records through the holder of the module that logs them, each documented in `doc/LogMessages.adoc`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `cui-logging`; say in the first progress note which you read.

## Objective

The release is the operator's switch-off for the quantitative triggers of the migration: it ends every plan, epic, pending entry and onboarding of a project, records itself, and closes the lifecycle until the project is enrolled again. The specification fixes six steps in order (`credentials-and-enrolment/02-enrolment-and-project-lifecycle.adoc#project-release`). Nothing of the act exists at `d9f4aa11`: only the enrolment member `released_at` and the gate that refuses a start while it is set. This plan builds the act, its ends and its report, as the old plan cut it into three units. It performs no short landing itself: it only waits for a running one. Its sequencing classes stay in `pm-runtime` and reach `pm-workflow` behaviour only through ports (B-2), and it owns the wiring of `LifecycleGate` into the start-entry opening of `PLAN-CL-59` and into the prepare of `PLAN-CL-82`'s `ShortLanding` (B-3); `start.create-scope` picks the gate's new releasing state up through `PLAN-CL-59`'s re-check, which reads the gate (B-12).

## Provenance

- old PLAN-V2-27 D7 (the release of a project: the short landing first, the recorded release, every plan and epic ended `released`, entries and onboarding, the report): cut into the three deliverables below. The old deliverable named a setting `release.landing_wait_seconds`; the specification now fixes the wait as a compiled constant (Timeouts § Release Landing Wait, 600 s), so the setting is dropped.
- pkg `epic-resource-and-release` T6 (release): all three deliverables; T1 to T5 are the other plans of this package (`PLAN-CL-08`, `PLAN-CL-09`) and foreign (routes).
- Watch PM-WATCH-CLI-29 (the guard that the release writes no repository, no ledger commit and no queue row): deliverable 2 holds its guard test; PM-WATCH-CLI-23 (the lifecycle gate of a released project): deliverable 3.
- old PLAN-V2-27 D1, D2 (the epic resource and its endpoints), D3, D4 (`PLAN-CL-08`), D5, D6 (`PLAN-CL-09`): not carried.

## Deliverables

Three deliverables, one commit per concern, tests first (R10). Each re-reads its points at the head of `main` first and says in its progress note what it found.

1. **The release act, the short-landing wait and the record.** `ProjectRelease` runs steps 1 and 2 and then calls the ends of deliverables 2 and 3 in order (R14: a crash after the record resumes from the record; a second release of an already released project changes nothing). It lets a running short landing of the project (`git.land-removal`, `git.land-unit`, `git.land-setup`, the family `PLAN-CL-82` builds) finish within the compiled 600 s constant; it never performs or drives a landing, it only observes one through `PLAN-CL-82` deliverable 2's in-flight landing-state port in `core.spi` (the port `PLAN-CL-24` also reads; tested with EasyMock) and declares no port of its own for it (B-11). While it waits the gate refuses a new start and a new short landing `lifecycle_closed`: this deliverable adds a releasing state to `LifecycleGate` (which today knows only `released_at`), held in-process by the running release and never persisted (B-13), so a crash before the record loses it with nothing ended and the release is asked for again, not resumed. It wires the gate call only into `PLAN-CL-59`'s start-entry opening (`StartGate`) and the prepare of `PLAN-CL-82`'s `ShortLanding`, each with a test that a closed and a releasing lifecycle refuse there; `start.create-scope` takes the releasing state through `PLAN-CL-59`'s re-check, which reads the lifecycle gate, so `CreateScopeSequence` gets no call of its own (B-12); a landing that does not finish refuses the release `release_landing_pending` (`409`, naming the landing), ends nothing, and the project admits starts again. The release then writes `released_at` into the project's enrolment file and appends an `operator` audit record with the operator's reason. Documentation inside this deliverable: guide section, ADR on the releasing state and the resume order, Traceability rows of PM-MIG-5, the watch item CLI-29 read.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The ends: plans and epics `released`.** `ReleaseEnds` ends every plan of the project that has not ended, whatever its state (running, pausing, paused, waiting for the operator, held), through the plan end of `PLAN-CL-15`/`PLAN-CL-16` with the outcome `released` and the operator's reason, archived like a completed plan; its open decisions and waiver requests are closed `cancelled` and its lesson claims released (`LessonStore.release`). A plan's end writes its `outcome` `released` and the reason, never a `terminal_reason`. Every epic of the project that has not ended is ended by its own engine transition into `epic.aborted` with the terminal reason `released` (an injected port the assembly fills from `pm-workflow`), bypassing `epic.archive`: the epic is archived in the project's machine store only, its ledger stays in `.marshall/epics/<epic_id>/` untouched, nothing is committed or landed, and no queue row is changed. The workers of the ended plans are ended with an end cause of their own: where `EndCause` (`pm-runtime`) has no cause for a release or for a cancel, this deliverable adds them (one for `released`, one for `cancelled`, onto which the assembly maps `PLAN-CL-09`'s `core.spi` `WorkerEndPort` request of kind `cancel`), each mapped to the existing `end_reason` `withdrawn` (no change of `job-record.schema.json` or `WorkerState.EndReason`), each with a test that the worker of an ended plan ends with it. This plan writes `terminal_reason` `released` for an ended EPIC only, into the epic scope's machine-store status through the status codec member of `PLAN-CL-22`. A guard test proves the ledger bytes, the queue rows and the repository are unchanged after a release (PM-WATCH-CLI-29), with a matched control in which the archive path of `PLAN-CL-09` does change them. Documentation: guide section, ADR on the epic's release transition.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
3. **Entries, onboarding, the report and the closed lifecycle.** `ReleaseEntries` deletes the project's pending entries with their sources, each first ended as a scope, a running task withdrawn `withdrawn`; a chat still open on an entry is ended first, before the entry's directory is deleted, through the `core.spi` end-first chat port the engine implements (`PLAN-CL-76` deliverable 4): this deliverable declares the port in `core.spi` if `PLAN-CL-76` has not (declare-if-absent, name and shape at outline) and calls it, tested with EasyMock; whichever of the two lands second adds the call or the `implements`; it ends a running onboarding or setup run of the project through a `core.spi` port the engine implements (the runs are `pm-workflow`'s, `workflow.onboarding` and `workflow.setup`), declared here if no plan has declared it (declare-if-absent, name and shape at outline; EasyMock) (B-15); the release then writes the report `project.released` once, after its last transaction committed and outside it, through `PLAN-CL-20`'s port `core.service.ReportSink` (EasyMock in the tests, no hard edge; declared here only if `PLAN-CL-20` has not landed it, with that spec's name and shape). The lifecycle stays closed while `released_at` is set: the opening of a start entry refuses `lifecycle_closed` through the gate call deliverable 1 wires and `start.create-scope` through `PLAN-CL-59`'s re-check, the workspace scope and the orthogonal services stay available (a test per refusal and per allowed service), and enrolling the project again clears `released_at` and offers the lifecycle again: the clearing is built (`Enrolments.asEnrolled` of `pm-runtime` `runtime.enrolment`, `Enrolments.java:485`), so this deliverable pins it with a test in `EnrolmentsTest` and changes nothing of it (B-10). Documentation: guide section, the package task closed, the Traceability rows.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: a release with a running short landing waits and refuses a new start and landing `lifecycle_closed` meanwhile; a landing that outlasts the bound refuses `release_landing_pending` and ends nothing (the project admits starts again); the landing is observed, never performed (EasyMock on `PLAN-CL-82`'s in-flight landing-state port); the start-entry opening and `ShortLanding`'s prepare each refuse `lifecycle_closed` while the lifecycle is closed or releasing, and `LifecycleGate` decides `lifecycle_closed` in its releasing state (the decision `PLAN-CL-59`'s re-check of `start.create-scope` reads); a release lost to a crash during the wait leaves no releasing state and nothing ended; a finished landing lets the release record `released_at` and the `operator` audit record; a crash injected after the record resumes to the same end state, and a release of a released project changes nothing. Fails at `d9f4aa11` (no release act exists), passes after.
- D2: every non-terminal plan, in each of its states, ends with `outcome` `released` (no `terminal_reason` written on a plan) and is archived like a completed plan with its decisions and waiver requests `cancelled` and its lesson claims released; every non-terminal epic ends `released` in the machine store with the ledger bytes, the queue rows and the repository unchanged (the guard test); every ended epic carries `terminal_reason` `released` in its epic-scope status; an already ended plan or epic is untouched; `EndCause` holds a release and a cancel cause, both with `end_reason` `withdrawn`, and a worker of a released plan ends with the release cause.
- D3: pending entries are deleted with their sources (a running task `withdrawn`, an open chat ended first through the end-first chat port before the deletion, EasyMock), a running onboarding or setup run is ended through its `core.spi` port (EasyMock), the report `project.released` is handed to `ReportSink` once (EasyMock); each refusal and each allowed service of the closed lifecycle is a test; re-enrolling clears `released_at` and offers the lifecycle again, pinned by a test in `EnrolmentsTest` (built behaviour, passes at the head).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed), `verify -Pcoverage` and `verify` of each changed module green, `verify -Pintegration-tests -pl pm-runtime -am` green; the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`.
- **Sonar:** the open-finding read at the head (open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the plan end and the plan archive themselves (`PLAN-CL-15`, `PLAN-CL-16`, called here); the epic archive and cancel (`PLAN-CL-09`); the onboarding workflow's own end semantics beyond ending a running run; the route `POST /api/v1/projects/{project_id}/actions/release`, `pm-operator project release`, the confirmation listing and the error registrations (`release_landing_pending`, `lifecycle_closed` mapping); the report registration of `project.released`.
- **Owed outside:** the routes and the client command to `plan-marshall-mcp` and `pm-mcp-clients`; the unit text; the assembly's wiring of the release with the build server and the daemon's scheduler.
- **Operator decisions still owed (R07):** none. The module split is settled by the delegated decision below: the act's record and gate (releasing state, audit) in `pm-core`, the enrolment write through `Enrolments` of `pm-runtime` `runtime.enrolment` (B-10), the sequencing classes `ProjectRelease`, `ReleaseEnds` and `ReleaseEntries` in `pm-runtime`, the epic transition an injected port the assembly fills from `pm-workflow`; the sequencing reaches every other `pm-workflow` behaviour (the running short landing, the chat end, the onboarding or setup run) only through ports as well.
- Operator decision (2026-12-11, grilling G4): `PLAN-CL-82` is a hard edge of this plan, because the release needs the real short-landing family to wait on (it stays for ordering after pass 3's B-2: the release waits for a landing, never performs one, and reaches it through a port).
- Operator (2026-12-11, grilling pass 2, H9): `PLAN-CL-22` is a hard edge of this plan: the release writes `terminal_reason` through the status codec member that `PLAN-CL-22` adds (revised by D-4 below: for an epic only).
- Operator (2026-12-11, grilling pass 2, H10): deliverable 2 adds the worker end causes for a cancel and a release to `EndCause` in `pm-runtime` where they are missing, instead of reporting them; `PLAN-CL-09` reaches the cancel cause through its `core.spi` `WorkerEndPort` request (kind `cancel`) that the assembly maps onto it, with no edge.
- Orchestrator (2026-12-11, grilling pass 3, B-2, ~70 %): `ProjectRelease`, `ReleaseEnds` and `ReleaseEntries` stay in `pm-runtime` and reach `pm-workflow` behaviour only through ports: a running short landing is observed through `LiveWork` or a `core.spi` port (settled by pass 4, B-11: `PLAN-CL-82` deliverable 2's port); the chat end (`PLAN-CL-76` deliverable 4's end-first step) is asked through a `core.spi` port the engine implements. This plan performs no short landing; it only waits.
- Orchestrator (2026-12-11, grilling pass 3, B-3, ~70 %): this plan owns the `LifecycleGate` wiring: it adds the gate call (refusal `lifecycle_closed`) to `PLAN-CL-59`'s start-entry opening and to `PLAN-CL-82`'s `CreateScopeSequence` and `ShortLanding` (prepare) (narrowed by pass 4, B-12: no call in `CreateScopeSequence`).
- Orchestrator (2026-12-11, grilling pass 3, B-4, ~70 %): H10's cancel and release `EndCause`s map to the existing `end_reason` `withdrawn`; no schema change of `job-record.schema.json` or `WorkerState.EndReason`.
- Orchestrator (2026-12-11, grilling pass 3, D-4, ~85 %): a plan's end writes `outcome` and its reason, never `terminal_reason`; this plan writes `terminal_reason` `released` for a released epic only.
- Orchestrator (2026-12-11, grilling pass 4, B-3/D-1, ~85 %): `project.released` is written through `PLAN-CL-20`'s `core.service.ReportSink` after the transaction committed (EasyMock, no edge); declared here only if `PLAN-CL-20` has not landed it, with that spec's name and shape.
- Orchestrator (2026-12-11, grilling pass 4, B-10, ~90 %): `Enrolments` is `pm-runtime` `runtime.enrolment`, and clearing `released_at` on re-enrolment is built (`Enrolments.asEnrolled`, `:485`); deliverable 3 pins it with a test and builds nothing of it.
- Orchestrator (2026-12-11, grilling pass 4, B-11, ~80 %): the release observes a running short landing through `PLAN-CL-82` deliverable 2's in-flight landing-state port; it declares no port of its own for it.
- Orchestrator (2026-12-11, grilling pass 4, B-12, ~70 %): deliverable 1 adds the releasing state to `LifecycleGate` and calls the gate only in `PLAN-CL-59`'s `StartGate` and `PLAN-CL-82`'s `ShortLanding` prepare; `PLAN-CL-59`'s re-check of `start.create-scope` reads the gate and picks the state up, so `CreateScopeSequence` is no surface of this plan (narrows B-3 of pass 3).
- Orchestrator (2026-12-11, grilling pass 4, B-13, ~70 %): the releasing state is held in-process by the running release and never persisted; a crash before the record ends nothing and the release is asked again.
- Orchestrator (2026-12-11, grilling pass 4, B-14, ~85 %): R16 applies (`pm-runtime` code); the machine-store terminal marker that carries `released` is an epic's only (a plan's end writes `outcome`).
- Orchestrator (2026-12-11, grilling pass 4, B-15, ~75 %): the onboarding and setup runs live in `pm-workflow` (`workflow.onboarding`, `workflow.setup`), so deliverable 3 ends a running one through a `core.spi` port the engine implements, declared here if absent (EasyMock).
- **ADR rule:** the next free number in each touched module's ADR directory at outline time and again before finalize (R11); never assume one.
- No new hand-written double; no dependency or plugin; no `pom.xml` edit; format versions stay 1; pre-1.0, no shim.
- Where the project analyses its pull requests with Sonar: an open finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the act's record and gate live in `pm-core`, the sequencing in `pm-runtime`, and the epic transition is an injected port (~80 %).

## Claim Labels

At HEAD `d9f4aa11` (origin/main; its one change since `820d9a5c` is the epic header record, #847).

- OBSERVED (`origin/main` `5e1cef34`): `ProjectEnrolment` (`pm-core` `core.store`) carries `releasedAt` and the codec the member `released_at`; enrolling again clears it — `Enrolments.asEnrolled` sets `releasedAt(null)`, `pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/Enrolments.java:482-485` (`Enrolments` is `pm-runtime`, not `pm-core`; its test is `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/EnrolmentsTest.java`); `LifecycleGate.decide` refuses `lifecycle_closed` when `isReleased()` and has no state for a release in progress — `pm-core/src/main/java/de/planmarshall/core/store/LifecycleGate.java:80-85`.
- OBSERVED: no release act exists: no `release_landing_pending`, no operator audit record of a release and no `EndCause` for it; `EndCause` holds `TASK_DONE`, `RECYCLE`, `DRAIN`, `PAUSE_AT_ONCE`, `LOST`, `OFF_TRACK`, `START_FAILURE` — `pm-runtime/src/main/java/de/planmarshall/runtime/worker/EndCause.java`.
- OBSERVED: the release landing wait is a compiled 600-second bound; the stale setting name `release.landing_wait_seconds` is not a project value — `doc/specification/timeouts/01-job-budgets-and-waits.adoc` § Release Landing Wait; `EffectiveConfigKeys.java`.
- OBSERVED: `LiveWork.Kind` holds `PLAN`, `EPIC` and `JOB`, and `LiveWork.of(projectId)` lists a project's live work; `AuditEvent` and `QueueTaskRecord.WITHDRAWN` exist — `pm-core/src/main/java/de/planmarshall/core/service/LiveWork.java`, `pm-core/src/main/java/de/planmarshall/core/queue/QueueTaskRecord.java:320`.
- OBSERVED: `EpicHeader.TerminalReason` holds `completed` and `cancelled` only; the released epic is marked in the machine store and never in the ledger header, which the specification forbids to touch — `EpicHeader.java:230`; `epic.schema.json` (`terminal_reason`).
- OBSERVED: `LessonStore.release(transaction, lessonId, planId)` exists — `pm-core/src/main/java/de/planmarshall/core/store/LessonStore.java:506`.
- HYPOTHESIS: the machine-store scope has a terminal marker that can carry the reason `released` for an epic (a plan's end writes `outcome`, never a terminal reason; B-14), which `PLAN-CL-07`'s ended-act guard reads — confirm/refute at the scope store of `pm-core` and `PLAN-CL-07`'s landed code (verify-at-outline).
- Settled (pass 4, B-11): a running short landing is observed through `PLAN-CL-82` deliverable 2's in-flight landing-state port (`core.spi`, I15); `LiveWork` is not used for it and no port of this plan's own is declared.
- OBSERVED (`origin/main` `5e1cef34`): the onboarding and setup runs are `pm-workflow` code (`pm-workflow/src/main/java/de/planmarshall/workflow/onboarding/OnboardRun.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/setup/ProjectOnboardingStart.java`), out of `pm-runtime`'s reach except through a port (B-15).
- OBSERVED: `EndCause` maps `PAUSE_AT_ONCE` and `OFF_TRACK` to `WorkerState.EndReason.WITHDRAWN`, so a new cause can take the existing `withdrawn` without a schema change — `EndCause.java:39, 45`.
- HYPOTHESIS: the start-entry opening of `PLAN-CL-59` and `ShortLanding` of `PLAN-CL-82` call no `LifecycleGate` when they land, and `PLAN-CL-59`'s re-check of `start.create-scope` reads it — confirm/refute against their landed code (verify-at-outline); a call already present is reported and not duplicated, and a re-check that does not read the gate is reported (B-12).
- Verify-first clause: the plan end of `PLAN-CL-15`/`PLAN-CL-16` and `PLAN-CL-09`'s epic end are read at the head before the deliverables are scoped; a refutation loops back to re-scope.

## Expected Surface

Declared by file; new files marked. The module split is the delegated decision of 2026-12-10 (Standing Constraints): record and gate in `pm-core`, sequencing and the enrolment write in `pm-runtime`.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LifecycleGate.java` (the releasing state, B-12)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/LifecycleGateTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/Enrolments.java` (read; the release writes `released_at` through it; the clearing at re-enrolment is built, B-10)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/EnrolmentsTest.java` (the pinning test of the clearing, B-10)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/<package>/ProjectRelease.java` (new; the package is named at the outline)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/<package>/ReleaseEnds.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/<package>/ReleaseEntries.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/<package>/ProjectReleaseTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/<package>/ReleaseEndsTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/<package>/ReleaseEntriesTest.java` (new)
- HYPOTHESIS: `pm-runtime/doc/developer/runtime-<package>.adoc` (the guide of that package)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/EndCause.java` (the release and cancel causes, where missing)
- HYPOTHESIS: the test of `EndCause`'s consumers in `pm-runtime/src/test/java/de/planmarshall/runtime/worker/` (the worker ended with the release cause; the class is named at the outline from the existing worker-ending tests)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicRelease.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartGate.java` — created by `PLAN-CL-59`; the `LifecycleGate` call of the start-entry opening added here (B-3)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/StartGateTest.java` — created by `PLAN-CL-59`; the `lifecycle_closed` refusal test added here
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/land/ShortLanding.java` — created by `PLAN-CL-82`; the `LifecycleGate` call of its prepare added here
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/land/ShortLandingTest.java` — created by `PLAN-CL-82`; the `lifecycle_closed` refusal test added here
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the end-first chat port (new only if `PLAN-CL-76` has not landed it; name at outline, B-2)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the end port of a running onboarding or setup run (new only if no plan has declared it; name at outline, B-15)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/ReportSink.java` (new only if `PLAN-CL-20` has not landed it, with that spec's name and shape)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicReleaseTest.java` (new)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/log/CoreLogMessages.java` or `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append] — only if a record is logged, in the holder of the module that logs it
- OBSERVED: `doc/LogMessages.adoc` [append] — only with the line above
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-epic.adoc`
- HYPOTHESIS: `pm-core/doc/adr/core-store/NNN-a-release-in-progress-closes-the-lifecycle-before-it-ends-anything.adoc` (new; the number is the next free one at outline)
- OBSERVED: `doc/specification/credentials-and-enrolment/02-enrolment-and-project-lifecycle.adoc`
- OBSERVED: `doc/implementation-watch/credentials-and-enrolment.adoc`
- OBSERVED: `doc/plans/epic-resource-and-release.adoc`
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): the plan end, the epic archive and cancel, `queue-row.schema.json`, the routes, the status codec's `terminal_reason` member (`PLAN-CL-22`), `job-record.schema.json` and `WorkerState.EndReason` (the new causes take the existing `withdrawn`), the short landing's own logic (`PLAN-CL-82`; only the gate call of the prepare is added), `CreateScopeSequence` and the in-flight landing-state port (`PLAN-CL-82`; the releasing state reaches the creation through `PLAN-CL-59`'s re-check, B-12; the port is read, B-11), `WorkerEndPort` (`PLAN-CL-09`), the onboarding and setup classes of `pm-workflow` (reached through the port).

## Dependencies and Sequencing

- Depends on: PLAN-CL-09, PLAN-CL-16, PLAN-CL-15, PLAN-CL-22, PLAN-CL-82
- Waits outside this epic: none.
- Overlaps with: `PLAN-CL-09` (`EpicHeader` and `doc/plans/epic-resource-and-release.adoc`, which this plan closes last; its `core.spi` `WorkerEndPort` request of kind `cancel` is mapped by the assembly onto the cancel cause this plan adds to `EndCause`, with no edge — H10, B-4), `PLAN-CL-59` (`StartGate` and its test: this plan adds the `LifecycleGate` call; its re-check of `start.create-scope` reads the gate's releasing state; ordered after it through `PLAN-CL-82`), `PLAN-CL-82` (`ShortLanding`'s prepare and its test: this plan adds the gate call; its in-flight landing-state port is read here), `PLAN-CL-20` (`ReportSink`, through its port, no edge), `PLAN-CL-76` (the end-first chat port in `core.spi`: whichever of the two lands second adds the call or the `implements`), the WS-04 plan-end plans (`PLAN-CL-15`, `PLAN-CL-16`) for the plan end it calls, and the other WS-03 plans for the guide `workflow-epic.adoc` and `doc/Traceability.adoc`.
- Sequencing finding for the orchestrator: `LifecycleGate`'s releasing state also touches the start paths of WS-10; this plan owns the gate's wiring into the start-entry opening and the short landing's prepare (B-3, B-12) and is ordered after `PLAN-CL-59` and `PLAN-CL-82`, whose classes it extends and whose landing-state port it reads; a later plan that adds a start entry calls the gate the same way.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-13-project-release.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
