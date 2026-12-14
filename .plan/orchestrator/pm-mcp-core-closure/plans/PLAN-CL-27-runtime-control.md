# PLAN-CL-27: The operator controls the runtime: stop, withdraw, restart and the unresponsive report

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: runtime-control (tasks 1 to 4, 7 and 8; tasks 5 and 6 are deferred out of this epic to the project's milestone planning (operator 2026-12-11; open question `registry-credential` of the documentation repository, revisited after the runtime's first usage))

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-27-runtime-control.md` and is queued as one row file, `queue/PLAN-CL-27.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R06, R07, R08, R10, R11, R12, R13, R14, R16, R18, R19, R20. (R10: every claim is proved by a test that fails first; R16: `pm-runtime` code.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-start.adoc`; ADR directory `pm-runtime/doc/adr/runtime-start/`; layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-logging` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Let the operator stop, withdraw and restart the runtime, and see when it does not answer. The drain exists as one drain, started by a signal; this plan gives it the operator's asks: `when` (`drain` or `now`), `then` (`exit` or `restart`), who asked it, whether it can be withdrawn, and a lifecycle state the status reports. A drain the operator asked can be withdrawn while it runs, so participants gain the call that readmits work. A restart starts its successor detached, or exits with code 75 under a service unit. Each act is privileged, audited with its channel and announced. The self-watch's late heartbeat gets its status report "not responding", and a pure classifier gives the client's round trip its answer. Routes, `pm-operator` verbs and event types are the assembly's and the clients'.

## Provenance

- PLAN-V2-73 D1 ("Implements ..."): dropped, a statement.
- PLAN-V2-73 D2 (lifecycle state in the status; package task 1): deliverable 1, without the version-state members, which stay absent (the update check is deferred out of this epic to the project's milestone planning (operator 2026-12-11; open question `registry-credential` of the documentation repository, revisited after the runtime's first usage)).
- PLAN-V2-73 D3 (stop `now`/`drain`, package task 2) and D4 (the withdrawable drain, package task 3): deliverable 2.
- PLAN-V2-73 D5 (restart; package task 4): deliverable 3.
- PLAN-V2-73 D8 (the acts: privileged, audited, announced; package task 7): deliverable 4.
- Package task 8 (the status report "not responding", carried into this plan by the register): deliverable 5.
- PLAN-V2-73 D6 and D7 (update check, upgrade; package tasks 5 and 6): deferred out of this epic to the project's milestone planning (operator 2026-12-11; open question `registry-credential` of the documentation repository, revisited after the runtime's first usage). They stay in the package file as its remainder.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The lifecycle state and the installed version (tests first, R10, R16).** `RuntimeLifecycle` holds the state `running`, `draining` (with who asked: `operator`, `signal`, `service_manager`; whether it can be withdrawn; what follows: `exit`, `restart`; and when the drain timeout ends), or `stopping`, and the installed version; the runtime status reads it. The state `upgrading` and the members of the version state stay absent until the runtime update exists. Done when: a runtime in each of the three states yields its record; the drain's deadline equals the start instant plus the drain timeout; the version is that of `runtime.json`; each fails at `820d9a5c`, where `RuntimeDrain` has `isDraining()` alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **Stop `now` and `drain`, and the withdrawable drain (tests first, R10, R16).** `RuntimeDrain` gains the ask (`when`, `then`, who asked), the cut of its wait to zero for `now` (what still runs is stopped and settled as after the drain timeout: tasks offered again after the next start, jobs recorded `killed`), and the withdrawal: while a drain the operator asked runs, `withdraw()` readmits work, returns the runtime to `running` and announces it. `DrainParticipant` gains the call that readmits (`readmit()`), implemented by `JobDrainParticipant` and `WorkerDrainParticipant`; a drain asked by a signal or the service manager, and a drain whose stop has already begun, refuse with `not_withdrawable`. A stop with `now` during a drain cuts that drain's wait. Done when: `now` settles running jobs as `killed` and tasks as offered again; a withdrawn drain admits jobs again and records one withdrawal; each unwithdrawable drain is refused with `not_withdrawable`; the participants' state after a withdrawal equals the state before the drain; each fails at `820d9a5c`. PM-WATCH-RUN-6, -9 and -13 are re-read first and each guarded by a test.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Restart (tests first, R10, R16).** With `then: restart` the runtime finishes its drain, starts its successor detached through the on-demand start procedure of `pm-api` (`OnDemandStart`), and releases the singleton lock by exiting; a runtime the service manager runs exits with code 75 (`EX_TEMPFAIL`) so that the unit restarts it, and the unit file's restart policy is the one `ServiceUnitInstaller` writes. The successor waits for the lock. Done when: a restart under a service unit exits 75 (a fixture of the manager); a restart outside one starts exactly one detached successor and releases the lock; no second successor results from a repeated ask; each fails at `820d9a5c`, where `EXIT_DRAINED` is the only exit.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The operator's acts: privileged, audited, announced (tests first, R10, R16).** `RuntimeControl` is the logic the three acts call: stop, withdraw, restart each check the caller's privilege through the operator-channel check of the runtime (a port the assembly implements), append an `operator` audit record with the channel (`runtime_stop_requested` with `when` and `then`, `runtime_stop_withdrawn`) and announce the matching event (`runtime.draining`, `runtime.drain_withdrawn`, `runtime.stopping`). An unprivileged caller is refused and nothing is appended. A log record only where a deliverable needs one (R12). Done when: each act appends its audit record with the channel; an unprivileged act is refused with no record and no state change; each event is announced once; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The status report "not responding": the runtime half and a pure classifier (tests first, R10, R16).** Two parts. (a) The runtime half: the runtime's own status answer carries "not responding" with the age of the late heartbeat (`LateHeartbeat(name, age)`) when `RuntimeSelfWatch.late()` reports its drive loop's heartbeat late, and `running` with fresh heartbeats. (b) `RuntimeResponsiveness`, a pure classifier over values: the record of `runtime.json` (pid and start instant), the liveness of that process, and the outcome of the caller's status call (answered with the runtime's own status, or no answer within the runtime start timeout); it yields "not running" (no live runtime recorded; it starts nothing), "not responding" with the recorded pid (a live process that did not answer), "not responding" with the heartbeat's age (an answer that carries it), or `running`. The round trip itself (the status call, its timeout, the reading of `runtime.json` by the client) is the client's and owed to `plan-marshall/pm-mcp-clients`. It documents the end of the sentence of `runtime-start.adoc` that says the report is not built yet. Done when: the runtime's status answer carries the late heartbeat with its age and `running` with fresh heartbeats; the classifier yields each of the four answers from its values; each fails at `820d9a5c`. The documentation of the package goes with it: the guide section, the condensed specification section of Drain, Stop and Restart, the Traceability rows, and the package file narrowed to the tasks built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form.

## Standing Constraints

- **Out of scope:** the update check and the upgrade, their records and failure reasons, and the lifecycle state `upgrading` they set (deferred out of this epic to the project's milestone planning (operator 2026-12-11; open question `registry-credential` of the documentation repository, revisited after the runtime's first usage)); the version-state members of the status; the `pm-operator drain` verb, which stays a signal.
- **Owed outside:** the routes `POST` and `DELETE /api/v1/operator/runtime/stop` and the status route, the operator-channel privilege check's implementation, the events' transport (`pm-mcp-server` of `plan-marshall/plan-marshall-mcp`); the `pm-operator runtime stop` and `status` verbs, the event types and the round trip of the "not responding" report (the status call with its timeout and the reading of `runtime.json`, which feed deliverable 5's classifier) (`pm-api`, the CLI and the web app of `plan-marshall/pm-mcp-clients`); `OnDemandStart` itself is `pm-api` (read, not changed).
- **Operator decisions still owed (R07):** none.
- Operator (2026-12-11, grilling pass 2, H7): the lifecycle state `upgrading` is left out until the runtime-update work exists (the old PLAN-CL-28, moved to the project's milestone planning); the state record holds `running`, `draining` and `stopping`, and no test names `upgrading`.
- Orchestrator (2026-12-11, grilling pass 4, D-14, ~75 %): deliverable 5 builds the runtime half (its status answer with the late heartbeat) and a pure classifier over values; the round trip that probes the runtime is owed to `plan-marshall/pm-mcp-clients`.
- **ADR rule (R11):** the next free number in `pm-runtime/doc/adr/runtime-start/` at outline time (the last seen is `028`, so `029` at the head of 2026-12-14), renumbered against `origin/main` before finalize and after every rebase.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited. `OutboundCallsArchTest` is unchanged: this plan opens no connection. Shipped `.properties` and `.schema.json` files stay byte-stable.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `RuntimeDrain.java:116` (`isDraining()`) and `:128` (`drain()`) are its only public acts, with `EXIT_DRAINED`; it has no `now`, withdrawal, restart, exit 75 or who-asked.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: RuntimeDrain.java:116 isDraining and :128 drain are the only public acts; EXIT_DRAINED 0 the sole exit; no now, withdraw, restart, 75 or who-asked
- OBSERVED: `DrainParticipant` has no readmit call; its implementors are `JobDrainParticipant` (`runtime/start`) and `WorkerDrainParticipant` (`runtime/worker`).
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: DrainParticipant has no readmit; implementors Job and Worker; test implementors FakeParticipant :402 and NeverQuiet in RuntimeChildProcess :506 added to the surface
- OBSERVED: no `runtime_stop_requested` or `runtime_stop_withdrawn` event and no lifecycle-state type exists in main (`doc/specification/store-schemas/12-machine-stores.adoc:361` names the records).
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: no runtime_stop_requested or lifecycle type in code; records named at store-schemas/12-machine-stores.adoc:361, citation corrected from :358
- OBSERVED: `RuntimeSelfWatch.java:250` `late()` returns a list of `LateHeartbeat(name, age)`; `pm-runtime/doc/developer/runtime-start.adoc:711-712` says the status report "not responding" that consumes it is not built yet.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: RuntimeSelfWatch.java:250 late() returns a list of LateHeartbeat; runtime-start.adoc:711-712 says not built yet, citation corrected from :666
- OBSERVED: `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc:61-85` holds the contract of the self-watch (`:61-67`), the drain, stop and restart (`:78-82`) and the status report "not responding" (`:85`); the exit code 75 and the unit's restart policy are stated at `:82`.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: contract at 01-startup-recovery-drain.adoc:61-85, exit code 75 and restart policy at :82; citation corrected from :58-83
- OBSERVED: the unit's restart policy is written by `ServiceUnitFile.java` (launchd template `:59-79` with `KeepAlive` and `SuccessfulExit` false at `:72-75`; systemd template `:81-91` with `Restart=on-failure` at `:87`), which `ServiceUnitInstaller` (`:49`) installs; the policy is present, so neither file needs an edit on this account (read at `e2505bb40`, 2026-12-14).
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: restart policy written by ServiceUnitFile.java launchd :59-79 and systemd :81-91, Restart=on-failure at :87; installer needs no edit
- HYPOTHESIS: the runtime's privilege check is a port the assembly implements and none exists in `pm-runtime` yet — verify-first; if the check exists, the plan calls it.
- Verify-first clause: the outline reads the drain, its participants and the specification points above at the head of `main` before it scopes; a refutation loops back to re-scope.

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/RuntimeDrain.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/DrainParticipant.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/JobDrainParticipant.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerDrainParticipant.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java` [append] (the inverse of `stopAdmitting()` at `:1145` that a readmit needs; added at the re-grounding of 2026-12-14)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java` [append] (the inverse of `stopAdmitting()` at `:276-277`, the `admitting` field `:93`; added at the re-grounding of 2026-12-14)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeChildProcess.java` [append] (the test implementor `NeverQuiet` of `DrainParticipant` at `:506` takes the new call; `RuntimeDrainTest.FakeParticipant` at `:402` is in a listed file)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/RuntimeLifecycle.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/RuntimeControl.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/RuntimeRestart.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/RuntimeResponsiveness.java` (new)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/package-info.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeDrainTest.java`
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeLifecycleTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeControlTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeRestartTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeResponsivenessTest.java` (new)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/testing/generators/RuntimeGenerators.java` [append]
- OBSERVED: `pm-runtime/doc/developer/runtime-start.adoc`
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-start/NNN-the-drain-is-withdrawable-through-its-participants.adoc` (new; NNN the next free number at outline)
- OBSERVED: `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc`
- OBSERVED: `doc/implementation-watch/runtime-lifecycle.adoc`
- OBSERVED: `doc/plans/runtime-control.adoc`
- OBSERVED: `doc/log-messages/pm-runtime.adoc`, the generated listing of the module's log messages, regenerated by the holder test (R12)
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `RuntimeSelfWatch.java`, `StalledScopeDetector.java` (read only), `ServiceUnitInstaller.java` and `ServiceUnitFile.java` (the restart policy is present, read 2026-12-14), `OutboundCallsArchTest.java`, `doc/plans/README.adoc` (the row stays `open`: tasks 5 and 6 stay in the package, deferred out of this epic to the project's milestone planning (operator 2026-12-11; open question `registry-credential` of the documentation repository, revisited after the runtime's first usage)).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps with PLAN-CL-29, PLAN-CL-31 and PLAN-CL-20 in the `runtime-start` package, `runtime-start.adoc` and `01-startup-recovery-drain.adoc`; this plan edits `RuntimeDrain.java` and the two participants, which no other plan of the workstream edits. `RuntimeLogMessages.java` and `RuntimeGenerators.java` are append-shaped and shared with PLAN-CL-26 and PLAN-CL-29.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-27-runtime-control.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
