# PLAN-KIT-02: Local upstream MCP servers as pool processes

epic: pm-mcp-core-kit
workstream: WS-01

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off.
> Lives at `plans/PLAN-KIT-02-upstream-server-pool.md` and is queued as one row file, `queue/PLAN-KIT-02.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT: the emitted command is a one-line pointer and carries no brief.

## Objective

Start a local MCP server from the effective record of the catalogue of server templates (PLAN-KIT-01) as a pool process
like a warm language server: through `pm-exec`, with the record's argument vector and environment allowlist, in its own
process group, under the confinement of a job of its project and with network only to the record's `egress_hosts`
through an egress proxy; speaking MCP over `stdio`, with no job record, no `job_id` and no slot. It ends with its owner:
a `per_worker` instance with its worker, a `shared` instance when its worktree is removed or after 900 s without a call,
every instance on drain and stop, and after a runtime crash when its `stdin` closes. This is item 10 of the message
`pm-mcp-core-closure-001` (Z1, D4), second half, and the Guard of `PM-WATCH-JOB-52`.

## Deliverables

1. **The launch of an upstream server from its template: through `pm-exec`, confined, with its egress hosts, `stdio` only, no job record (tests first, R10).**
   - Done when: (a) a launcher takes a `TemplateRef` (KIT-01) and the project, resolves the effective record, and refuses before any spawn a template the catalogue does not hold (`template_unknown`) and an item at `update_available`, each as its own typed refusal naming the template, with no process started (matched control: a held template at `current` starts); (b) the process is started through `PmExecLauncher` with the record's `argv` and an environment built from the record's `env` allowlist only (`JobEnvironmentComposer`: a variable outside the list is absent in the child, the telemetry switches of `argv` are the record's), in its own process group, with the filesystem and exec confinement of a job of its project (`JobConfinementComposer`) and its network through `WorkerEgressProxy` admitting exactly the record's `egress_hosts` as for a build job (`job-runtime/02-confinement-and-environment.adoc#build-egress`): a connection to an egress host succeeds and one to another host is refused by the proxy; (c) it speaks MCP over the child's `stdin` and `stdout` and opens no listening TCP socket (a test lists the child's sockets and finds none), and the launcher hands the caller the streams and the instance's id and writes no job record, takes no build or model slot and allocates no `job_id` (a test over the stores and the slot counts before and after). The consumer-visible set of the handle — instance id, template ref, owner, the two streams, the state — is pinned by one test per member and per edge (a second start of a `shared` template while the first lives returns the same instance; a `per_worker` template started for a second worker starts a second instance).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The ownership of an instance and its end with the owner, on drain and on stop (tests first, R10).**
   - Done when: (a) an instance has exactly one owner, a worker for `per_worker` and a worktree for `shared`, and a registry of live instances ends the instances of an owner when that owner ends: a `per_worker` instance when its worker ends (the worker's end event of `runtime.worker`), a `shared` instance when the worktree it serves is removed (the removal event of `runtime.workspace`), each with `SIGTERM` to the group and then `SIGKILL` after the grace period (`timeouts/01-job-budgets-and-waits.adoc#grace-period`, the existing `TerminationProtocol`); (b) every instance ends when the runtime drains and when it stops, and a drain that is waiting for an instance to end reports it rather than finishing silently; (c) a second end of an instance already ended is a no-op and an instance whose owner ended while it was starting is ended once it has started (the two orders are each a test). The owner events of `runtime.worker` and `runtime.workspace` are read, not changed; where an event is not available the plan says which one at the verify-first and adds the narrowest listener seam, with its own test.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The idle timeout of a `shared` instance and the end after a runtime crash (tests first, R10).**
   - Done when: (a) the fixed compiled constant `900` seconds is the idle time of a `shared` instance (`timeouts/02-runtime-leases-operator-web.adoc#upstream-server-idle-timeout`): an instance with no call for that long is ended (`SIGTERM`, then `SIGKILL` after the grace period) and the next call starts a new instance; a call resets the time, and a `per_worker` instance has no idle time (matched control: it is not ended by silence); a fixture clock drives every test, none sleeps; the constant is no configuration key and the key table of the effective configuration does not gain one; (b) after a simulated runtime crash — the runtime side of the pipes closed, the process not signalled — the instance ends when its `stdin` closes, which a fixture server that exits on `stdin` end shows, and a launch is arranged so the instance does not inherit any descriptor that keeps its own `stdin` open (a test checks the child's descriptors); (c) the clock and the end are the injected types the module's other pools use, and no new hand-written fake is added.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The integration guard of `PM-WATCH-JOB-52` with a fixture template, and the documents (tests first, R10, R12).**
   - Done when: (a) integration tests with a fixture template (`@EnabledOnOs` for Linux and macOS) show, in one scenario each: the argument vector and environment allowlist reach the child and nothing else does, in its own process group, under the confinement of a job of its project; a connection to an egress host succeeds and to any other host is refused by the proxy; no listening TCP socket; no job record and no slot; a `per_worker` instance ends with its worker, a `shared` instance on worktree removal and after the idle time with the fixture clock, every instance on drain and on stop, and after a simulated crash on `stdin` close; the matched controls are a template the catalogue does not hold, refused before spawn, and a remote upstream server, called without a pool process (the guard of the watch item names them); (b) the developer guide of the package, one ADR per design decision (the owner events used, the handle's shape), the status line of `PM-WATCH-JOB-52` and the rows of `doc/Traceability.adoc` are written in the same pull request, and the new `LogRecord`s sit in `RuntimeLogMessages` with `doc/log-messages/pm-runtime.adoc` regenerated and each asserted by its constant with `LogAsserts`. The integration profile of `pm-runtime` is green. The macOS leg is a test that the CI of the repository runs where it has the host; where it has none, the test says so by `@EnabledOnOs` and the landing records that the macOS leg was not run, never that it passed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java:junit-integration, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-documents:ref-asciidoc
   - Persona: module-tester

## Standing Constraints

- Out of scope and owed (R24): the offer of the upstream server's tools through the job relay and the operator's endpoints, the call that `tools/list` fetches at the intake, and the wiring of the pool into the daemon belong to the assembly (`pm-mcp-server`, plan-marshall-mcp) and to PLAN-KIT-03 and the intake units; this plan hands the streams to a caller and registers no endpoint. The native-image reachability of any new reflection is verified by the native build of `pm-mcpd` in plan-marshall-mcp against the deployed `SNAPSHOT`; no `reflect-config` is written here without that build.
- The existing `runtime.job` types are read before they are changed: `PmExecLauncher`, `JobConfinementComposer`, `JobEnvironmentComposer`, `WorkerEgressProxy`, `TerminationProtocol` and `ProcessGroupSignals` each keep their shape beyond the narrowest seam the deliverables name; a change to one is listed in the progress note with the reason.
- No class of `pm-runtime` opens a connection except the exemption map of `OutboundCallsArchTest`: the pool's child process opens connections, the runtime does not, and the egress proxy is the class that already holds the exemption. If the guard fails on a new class, the plan changes the design and does not widen the guard.
- Documentation (R11): the developer guide of the package and one ADR per decision, the next free number at outline time and renumbered against `origin/main` before finalize. Formats (R13): any new document keeps `format_version` 1.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double; every assertion carries a message of 20 to 60 characters; test data come from `cui-test-generator`.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` runs and per-module `pm-runtime` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-runtime -am`.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: no class starts an upstream server today — read at `pm-runtime/src/main/java/de/planmarshall/runtime/` at `186abed6b` (no symbol `upstream` outside configuration keys)
  - verdict: corroborated | checked_at: 285b83d413655e5b6aa779282901d99d1802d2c2 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: pm-runtime/src/main at 186abed6b holds no symbol upstream outside configuration lines (re-grepped); wider hits are lesson-store fields in pm-core, outside the named path
- OBSERVED: `PmExecLauncher`, `JobConfinementComposer`, `JobEnvironmentComposer`, `WorkerEgressProxy`, `TerminationProtocol` and `ProcessGroupSignals` exist in `runtime.job` — read at `pm-runtime/src/main/java/de/planmarshall/runtime/job/` at `186abed6b`
  - verdict: corroborated | checked_at: 285b83d413655e5b6aa779282901d99d1802d2c2 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: all six runtime.job types present in the merge tree listing (leaf read, orchestrator saw the changed ones in the diff stat)
- OBSERVED: the warm language server pool is `runtime.lsp` (`LspClient`, `PoolLanguageClient`) and holds no process ownership model a template can reuse as is — read at `pm-runtime/src/main/java/de/planmarshall/runtime/lsp/` at `186abed6b`
  - verdict: unverifiable | checked_at: 285b83d413655e5b6aa779282901d99d1802d2c2 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: runtime.lsp holds no idle, clock or ownership symbol (grep empty), but the package was not read whole; reusability of its model not shown by reading
- OBSERVED: the rules of the launch, the owners and the idle time are the sentences of `job-runtime/01-pipeline-and-subprocesses.adoc#local-upstream-servers`, `timeouts/02-runtime-leases-operator-web.adoc#upstream-server-idle-timeout` and the Guard of `PM-WATCH-JOB-52` — read at `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc:197` and `doc/implementation-watch/job-runtime.adoc:186-212`
  - verdict: corroborated | checked_at: 285b83d413655e5b6aa779282901d99d1802d2c2 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc:197 carries the launch, owner, idle and crash sentences; the watch Guard lines 186-212 were not re-read
- HYPOTHESIS: the confinement and the egress proxy of a build job compose for a process that is not a job (no `JobRequest`) without a new abstraction — confirm/refute at `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java` § the compose entry point and `pm-runtime/src/main/java/de/planmarshall/runtime/job/WorkerEgressProxy.java` § its start (verify-at-outline)
  - verdict: corroborated | checked_at: 285b83d413655e5b6aa779282901d99d1802d2c2 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: JobConfinementComposer.forUpstreamServer:225-245, JobEnvironmentComposer.forUpstreamServer:170-199, PmExecLauncher.launchPiped and WorkerEgressProxy.startForBuild compose with no JobRequest; caveat: confinement is the enumerated read set, not the build job's listed set
- HYPOTHESIS: the end events of a worker and of a worktree are available to a listener in `runtime.worker` and `runtime.workspace` — confirm/refute at `pm-runtime/src/main/java/de/planmarshall/runtime/worker/` § the worker end path and `pm-runtime/src/main/java/de/planmarshall/runtime/workspace/` § the worktree removal path (verify-at-outline)
  - verdict: contradicted | checked_at: 285b83d413655e5b6aa779282901d99d1802d2c2 | by: pm-mcp-core-kit/analyze | rescoped: yes | evidence: WorkerEnding.exited has no event or listener, its only caller is SupervisionPass.java:313, and runtime.workspace has no removal path; the plan absorbed the refutation with UpstreamServerRegistry.workerEnded and worktreeRemoved, which no producer calls (git grep empty outside runtime/upstream)
- HYPOTHESIS: the injected clock the other pools use is a type of `pm-core` or `pm-runtime` that can drive an idle timer without a sleep — confirm/refute at `pm-runtime/src/main/java/de/planmarshall/runtime/lsp/PoolLanguageClient.java` § its idle handling (verify-at-outline)
  - verdict: corroborated | checked_at: 285b83d413655e5b6aa779282901d99d1802d2c2 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: the clock is JDK InstantSource driven by pm-runtime WorkerTimers (runtime.worker) and VirtualClock, no sleep needed; the locator is wrong: runtime.lsp/PoolLanguageClient holds no idle handling or clock (grep empty)
- Verify-first clause: `PmExecLauncher` may require a job context a pool process does not have; re-read it at the head before scoping deliverable 1, and if it does, name the narrowest change in the progress note and take the matching decision to the operator only when it changes a public type of `pm-api`.

## Expected Surface

- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerLauncher.java` (new package `runtime.upstream`)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerInstance.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerRegistry.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerOwner.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamIdleTimer.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamRefusal.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/package-info.java` (new)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/PmExecLauncher.java` (read; changed only by the narrowest seam)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java` (read; changed only by the narrowest seam)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobEnvironmentComposer.java` (read; changed only by the narrowest seam)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/WorkerEgressProxy.java` (read; changed only by the narrowest seam)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/upstream/` (new; one test class per type; the fixture server lives under `pm-runtime/src/test/resources/upstream-fixture/`)
- HYPOTHESIS: `pm-runtime/src/test/resources/upstream-fixture/` (new; the fixture MCP server that exits on `stdin` end)
- HYPOTHESIS: `pm-runtime/src/it/java/de/planmarshall/runtime/upstream/UpstreamServerIT.java` (new; the integration profile's layout decided at the verify-first)
- OBSERVED: `pm-runtime/doc/developer/runtime-job.adoc` [append]
- HYPOTHESIS: `pm-runtime/doc/developer/runtime-upstream.adoc` (new)
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-upstream/NNN-the-owner-ends-the-instance.adoc` (new; number at outline, R11)
- OBSERVED: `doc/implementation-watch/job-runtime.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- HYPOTHESIS: `doc/plans/owed-outside.adoc` [append]
- OBSERVED: `doc/log-messages/pm-runtime.adoc` (regenerated by the holder test, R12)

## Dependencies and Sequencing

- Depends on: PLAN-KIT-01
- Waits outside this epic (R23): none for the start.
- Overlaps with: running and staged closure plans that edit `runtime.job` (`JobSettlement`, `JobConfinementComposer`, `WorkerEgressProxy`; PLAN-CL-73 build egress); the cross-check at the emit decides, and a shared file is re-read at the head before it is edited.
- Adjacent to: `runtime.lsp` (the pool this one is modelled on, not edited) and `OutboundCallsArchTest` (a launched child's connections are no connection of the runtime; the test stays unchanged).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-02-upstream-server-pool.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
