# PLAN-CL-13: The release of a project ends its work as the operator ends it

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
package: epic-resource-and-release

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-13-project-release.md` and is queued as one row file, `queue/PLAN-CL-13.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20. (R14: the release is a durable multi-step protocol that a crash must resume; R12: its audit and log records.)

Plan parameters:

- R06 developer documentation: the developer guide of the `pm-runtime` package that holds the release's sequencing (named at outline), `pm-core/doc/developer/core-store.adoc` for the record and the enrolment gate, `pm-workflow/doc/developer/workflow-epic.adoc` for the epic's release transition; ADR directories of those packages.
- R12: log records through the holder of the module that logs them, each documented in `doc/LogMessages.adoc`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `cui-logging`; say in the first progress note which you read.

## Objective

The release is the operator's switch-off for the quantitative triggers of the migration: it ends every plan, epic, pending entry and onboarding of a project, records itself, and closes the lifecycle until the project is enrolled again. The specification fixes six steps in order (`credentials-and-enrolment/02-enrolment-and-project-lifecycle.adoc#project-release`). Nothing of the act exists at `d9f4aa11`: only the enrolment member `released_at` and the gate that refuses a start while it is set. This plan builds the act, its ends and its report, as the old plan cut it into three units.

## Provenance

- old PLAN-V2-27 D7 (the release of a project: the short landing first, the recorded release, every plan and epic ended `released`, entries and onboarding, the report): cut into the three deliverables below. The old deliverable named a setting `release.landing_wait_seconds`; the specification now fixes the wait as a compiled constant (Timeouts § Release Landing Wait, 600 s), so the setting is dropped.
- pkg `epic-resource-and-release` T6 (release): all three deliverables; T1 to T5 are the other plans of this package (`PLAN-CL-08`, `PLAN-CL-09`) and foreign (routes).
- Watch PM-WATCH-CLI-29 (the guard that the release writes no repository, no ledger commit and no queue row): deliverable 2 holds its guard test; PM-WATCH-CLI-23 (the lifecycle gate of a released project): deliverable 3.
- old PLAN-V2-27 D1, D2 (the epic resource and its endpoints), D3, D4 (`PLAN-CL-08`), D5, D6 (`PLAN-CL-09`): not carried.

## Deliverables

Three deliverables, one commit per concern, tests first (R10). Each re-reads its points at the head of `main` first and says in its progress note what it found.

1. **The release act, the short-landing wait and the record.** `ProjectRelease` runs steps 1 and 2 and then calls the ends of deliverables 2 and 3 in order (R14: a crash after the record resumes from the record; a second release of an already released project changes nothing). It lets a running short landing of the project (`git.land-removal`, `git.land-unit`, `git.land-setup`, the family `PLAN-CL-82` builds) finish within the compiled 600 s constant; while it waits the gate refuses a new start and a new short landing `lifecycle_closed` (a releasing state of `LifecycleGate`, which today knows only `released_at`); a landing that does not finish refuses the release `release_landing_pending` (`409`, naming the landing), ends nothing, and the project admits starts again. The release then writes `released_at` into the project's enrolment file and appends an `operator` audit record with the operator's reason. Documentation inside this deliverable: guide section, ADR on the releasing state and the resume order, Traceability rows of PM-MIG-5, the watch item CLI-29 read.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The ends: plans and epics `released`.** `ReleaseEnds` ends every plan of the project that has not ended, whatever its state (running, pausing, paused, waiting for the operator, held), through the plan end of `PLAN-CL-15`/`PLAN-CL-16` with the outcome `released` and the operator's reason, archived like a completed plan; its open decisions and waiver requests are closed `cancelled` and its lesson claims released (`LessonStore.release`). Every epic of the project that has not ended is ended by its own engine transition into `epic.aborted` with the terminal reason `released`, bypassing `epic.archive`: the epic is archived in the project's machine store only, its ledger stays in `.marshall/epics/<epic_id>/` untouched, nothing is committed or landed, and no queue row is changed. The workers of the ended plans are ended with an end cause of their own: where `EndCause` (`pm-runtime`) has no cause for a release or for a cancel, this deliverable adds them (one for `released`, one for `cancelled`, which `PLAN-CL-09`'s epic cancel uses through its port or value), each with a test that the worker of an ended plan ends with it. The plan's `terminal_reason` is written through the status codec member of `PLAN-CL-22`. A guard test proves the ledger bytes, the queue rows and the repository are unchanged after a release (PM-WATCH-CLI-29), with a matched control in which the archive path of `PLAN-CL-09` does change them. Documentation: guide section, ADR on the epic's release transition.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
3. **Entries, onboarding, the report and the closed lifecycle.** `ReleaseEntries` deletes the project's pending entries with their sources, each first ended as a scope, a running task withdrawn `withdrawn`; it ends a running onboarding or setup run of the project; the release then writes the report `project.released`. The lifecycle stays closed while `released_at` is set: the opening of a start entry and `start.create-scope` refuse `lifecycle_closed`, the workspace scope and the orthogonal services stay available (a test per refusal and per allowed service), and enrolling the project again clears `released_at` (audited) and offers the lifecycle again. Documentation: guide section, the package task closed, the Traceability rows.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: a release with a running short landing waits and refuses a new start and landing `lifecycle_closed` meanwhile; a landing that outlasts the bound refuses `release_landing_pending` and ends nothing (the project admits starts again); a finished landing lets the release record `released_at` and the `operator` audit record; a crash injected after the record resumes to the same end state, and a release of a released project changes nothing. Fails at `d9f4aa11` (no release act exists), passes after.
- D2: every non-terminal plan, in each of its states, ends `released` and is archived like a completed plan with its decisions and waiver requests `cancelled` and its lesson claims released; every non-terminal epic ends `released` in the machine store with the ledger bytes, the queue rows and the repository unchanged (the guard test); an already ended plan or epic is untouched; `EndCause` holds a release and a cancel cause, and a worker of a released plan ends with the release cause.
- D3: pending entries are deleted with their sources (a running task `withdrawn`), a running onboarding is ended, the report `project.released` is written once; each refusal and each allowed service of the closed lifecycle is a test; re-enrolling clears `released_at` and offers the lifecycle again.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed), `verify -Pcoverage` and `verify` of each changed module green, `verify -Pintegration-tests -pl pm-runtime -am` green; the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`.
- **Sonar:** the open-finding read at the head (open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the plan end and the plan archive themselves (`PLAN-CL-15`, `PLAN-CL-16`, called here); the epic archive and cancel (`PLAN-CL-09`); the onboarding workflow's own end semantics beyond ending a running run; the route `POST /api/v1/projects/{project_id}/actions/release`, `pm-operator project release`, the confirmation listing and the error registrations (`release_landing_pending`, `lifecycle_closed` mapping); the report registration of `project.released`.
- **Owed outside:** the routes and the client command to `plan-marshall-mcp` and `pm-mcp-clients`; the unit text; the assembly's wiring of the release with the build server and the daemon's scheduler.
- **Operator decisions still owed (R07):** none. The module split is settled by the delegated decision below: the act's record and gate (releasing state, enrolment write, audit) in `pm-core`, the sequencing classes `ProjectRelease`, `ReleaseEnds` and `ReleaseEntries` in `pm-runtime`, the epic transition an injected port the assembly fills from `pm-workflow`.
- Operator decision (2026-12-11, grilling G4): `PLAN-CL-82` is a hard edge of this plan, because the release needs the real short-landing family to wait on.
- Operator (2026-12-11, grilling pass 2, H9): `PLAN-CL-22` is a hard edge of this plan: the release writes a plan's `terminal_reason` through the status codec member that `PLAN-CL-22` adds.
- Operator (2026-12-11, grilling pass 2, H10): deliverable 2 adds the worker end causes for a cancel and a release to `EndCause` in `pm-runtime` where they are missing, instead of reporting them; `PLAN-CL-09` consumes the cancel cause through its port or value, with no edge.
- **ADR rule:** the next free number in each touched module's ADR directory at outline time and again before finalize (R11); never assume one.
- No new hand-written double; no dependency or plugin; no `pom.xml` edit; format versions stay 1; pre-1.0, no shim.
- Where the project analyses its pull requests with Sonar: an open finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the act's record and gate live in `pm-core`, the sequencing in `pm-runtime`, and the epic transition is an injected port (~80 %).

## Claim Labels

At HEAD `d9f4aa11` (origin/main; its one change since `820d9a5c` is the epic header record, #847).

- OBSERVED: `ProjectEnrolment` carries `releasedAt` and the codec the member `released_at`; enrolling again clears it — `pm-core/src/main/java/de/planmarshall/core/store/Enrolments.java:485`; `LifecycleGate.decide` refuses `lifecycle_closed` when `isReleased()` and has no state for a release in progress — `pm-core/src/main/java/de/planmarshall/core/store/LifecycleGate.java:80-85`.
- OBSERVED: no release act exists: no `release_landing_pending`, no operator audit record of a release and no `EndCause` for it; `EndCause` holds `TASK_DONE`, `RECYCLE`, `DRAIN`, `PAUSE_AT_ONCE`, `LOST`, `OFF_TRACK`, `START_FAILURE` — `pm-runtime/src/main/java/de/planmarshall/runtime/worker/EndCause.java`.
- OBSERVED: the release landing wait is a compiled 600-second bound; the stale setting name `release.landing_wait_seconds` is not a project value — `doc/specification/timeouts/01-job-budgets-and-waits.adoc` § Release Landing Wait; `EffectiveConfigKeys.java`.
- OBSERVED: `LiveWork.Kind` holds `PLAN`, `EPIC` and `JOB`, and `LiveWork.of(projectId)` lists a project's live work; `AuditEvent` and `QueueTaskRecord.WITHDRAWN` exist — `pm-core/src/main/java/de/planmarshall/core/service/LiveWork.java`, `pm-core/src/main/java/de/planmarshall/core/queue/QueueTaskRecord.java:320`.
- OBSERVED: `EpicHeader.TerminalReason` holds `completed` and `cancelled` only; the released epic is marked in the machine store and never in the ledger header, which the specification forbids to touch — `EpicHeader.java:230`; `epic.schema.json` (`terminal_reason`).
- OBSERVED: `LessonStore.release(transaction, lessonId, planId)` exists — `pm-core/src/main/java/de/planmarshall/core/store/LessonStore.java:506`.
- HYPOTHESIS: the machine-store scope has a terminal marker that can carry the reason `released` for an epic and a plan, which `PLAN-CL-07`'s ended-act guard reads — confirm/refute at the scope store of `pm-core` and `PLAN-CL-07`'s landed code (verify-at-outline).
- HYPOTHESIS: the live short landings of a project can be listed by their job names through `LiveWork` — confirm/refute at `LiveWork.java` (verify-at-outline).
- Verify-first clause: the plan end of `PLAN-CL-15`/`PLAN-CL-16` and `PLAN-CL-09`'s epic end are read at the head before the deliverables are scoped; a refutation loops back to re-scope.

## Expected Surface

Declared by file; new files marked. The module split is the delegated decision of 2026-12-10 (Standing Constraints): record and gate in `pm-core`, sequencing in `pm-runtime`.

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/LifecycleGate.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/Enrolments.java`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/LifecycleGateTest.java`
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

Not surface (R19): the plan end, the epic archive and cancel, `queue-row.schema.json`, the routes, the status codec's `terminal_reason` member (`PLAN-CL-22`).

## Dependencies and Sequencing

- Depends on: PLAN-CL-09, PLAN-CL-16, PLAN-CL-15, PLAN-CL-22, PLAN-CL-82
- Waits outside this epic: none.
- Overlaps with: `PLAN-CL-09` (`EpicHeader` and `doc/plans/epic-resource-and-release.adoc`, which this plan closes last; it uses the cancel cause this plan adds to `EndCause`, through its port or value, with no edge — H10), the WS-04 plan-end plans (`PLAN-CL-15`, `PLAN-CL-16`) for the plan end it calls, and the other WS-03 plans for the guide `workflow-epic.adoc` and `doc/Traceability.adoc`.
- Dependency finding for the orchestrator: `LifecycleGate`'s releasing state also touches the start paths of WS-10; it is a new state of the existing gate, so it should land before any plan that adds a start entry reads the gate in a new way.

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
