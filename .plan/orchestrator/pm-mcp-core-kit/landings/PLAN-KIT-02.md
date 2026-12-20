# Landing Analysis: PLAN-KIT-02 — Local upstream MCP servers as pool processes

epic: pm-mcp-core-kit
workstream: WS-01
pr: #1114 (https://github.com/plan-marshall/pm-mcp-core/pull/1114), merge commit `285b83d413655e5b6aa779282901d99d1802d2c2`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-20 after verifying the
> lane's claims against ground truth (the merge commit, the PR state through the CI abstraction, the
> review gate). Source: inbox message `rb-kit-02-upstream-server-pool-001` (runbook lane, harness
> `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2304`).

## Deliverable Fidelity vs Spec

PR #1114 reads `merged` through `ci pr view`, merge commit `285b83d41` (squash on `main`). The diff touches 35
files, +4928 / -21, and no `pom.xml`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 launch from template: through `pm-exec`, confined, egress hosts, `stdio`, no job record | shipped-with-gaps | `UpstreamServerLauncher`, `PmExecLauncher.Piped`/`launchPiped`, `JobConfinementComposer.forUpstreamServer:225`, `JobEnvironmentComposer.forUpstreamServer:170`, `WorkerEgressProxy.startForBuild`. Refusals before spawn, argv, env allowlist and the proxy's CONNECT answer are covered. Confinement and the network rule are NOT enforced by this code (L1-3, L3-1, L3-2) |
| D2 ownership and end with the owner, on drain and on stop | shipped-with-gaps | `UpstreamServerRegistry.ownerEnded`, `workerEnded`, `worktreeRemoved` (`:178-196`), `DrainParticipant`. Drain and stop are wired; the worker-end and worktree-removal events reach the registry only by a direct call in tests (L1-1, L1-2, L2-1) |
| D3 idle timeout (900 s) and the end after a runtime crash | shipped-as-specified, with caveats | `UpstreamIdleTimer.java:102-116`, injected `InstantSource` and `WorkerTimers`; `UpstreamServerInstance` ends on `stdin` close. The crash end is the server exiting on EOF, not pool code surviving the crash (L2-6) |
| D4 integration guard and the documents | shipped-as-specified | `UpstreamServerIT` (10 tests, `@EnabledOnOs(LINUX, MAC)`), `runtime-upstream.adoc`, ADRs `runtime-upstream/001` and `002`, `PM_RUNTIME-42` and `-43`, `doc/log-messages/pm-runtime.adoc`, Traceability and watch rows |
| Added, not a deliverable | added-unplanned (explained) | `TerminationProtocol` (public clock/pause constructor, `groupAlive`, `killGroupNow`), `VirtualClock` widened, `pm-runtime/README.adoc`, `generated-builder-refusal-exceptions.txt` (one line for `PmExecLauncher$Piped`), and a `WRITE_PATHS` constant in `JobConfinementComposer` that also replaces literals inside the unchanged `forJob` |

Touched outside the declared Expected Surface (5 files): `TerminationProtocol.java`, `VirtualClock.java`,
`pm-runtime/README.adoc`, `generated-builder-refusal-exceptions.txt`, and `UpstreamServerIT.java` sits in
`src/test/java`, not the declared `src/it/java` (the spec left the layout to the verify-first, and every existing
`*IT` of the repository is under `src/test/java`). No other staged spec of this epic (KIT-03, -04, -05) declares
any of them, so no declaration needs correcting. The `surface_delta` of `inbox landing-check` was `unmeasured`;
the figure is measured from `git show --stat` at the merge commit.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, the
`orchestrator.analyze` surface), by reading only: no build, no test run, no write. The orchestrator re-read the
points marked "re-read" at their `file:line` at `285b83d41` before recording them. Points not re-read are the
leaf's `checked` findings on test and trace lines, recorded as the leaf's reading.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for, and the landing is a single full ship.
- **Verdict:** layer 1 findings (3 major, 1 info); layer 2 findings (1 major, 3 minor, 4 info); layer 3 findings (2 major, 8 minor, 1 info) and 4 points not shown by reading. No blocker.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-0..6 | the seven `## Claim Labels` claims (4 OBSERVED, 3 HYPOTHESIS) | checked | mixed | persisted on claims 0-6: 0, 1, 3, 4, 6 `corroborated`; 2 `unverifiable`; 5 `contradicted` (`rescoped: yes`, the plan absorbed it). Claim 0 holds for the path it names (`pm-runtime/src/main`, re-grepped); the word occurs in `pm-core` lesson-store fields, outside that path. Claim 3: `job-runtime/01-pipeline-and-subprocesses.adoc:197` carries the sentences, the watch lines 186-212 were not re-read |
| L1-1 | claim 5 HYPOTHESIS: the end events of a worker and of a worktree are available to a listener | checked | refutes | re-read: `workerEnded` and `worktreeRemoved` have no caller outside `runtime/upstream` (git grep empty); `WorkerEnding.exited` has no listener, its only caller is `SupervisionPass.java:313`; `runtime.workspace` has no removal path |
| L1-2 | D2(a) Done-when says "ends when its worker ends (the worker's end event of `runtime.worker`)" and says the owner events are "read, not changed", yet the fallback sentence licenses "the narrowest listener seam" | checked | refutes | the two do not fit: a seam that only receives is not a seam an event can reach, since the producer side needs a hook in `runtime.worker` / `runtime.workspace`, which the spec forbids changing. The landing took the receiving half and owed the rest to the assembly (`doc/plans/owed-outside.adoc`), but the assembly cannot observe a supervisor-internal end without a hook in `runtime.worker` |
| L1-3 | D1(b) and D4(a) say "network only to `egress_hosts` … a connection to another host is refused" | checked | refutes | the integration launcher `pm-exec-fixture.py` applies no confinement flag and no network rule; the proxy's own CONNECT answer and the argv comparison are all that is shown. The spec does not say real `pm-exec` enforcement is owed outside (the landing's docs say so) |
| L1-4 | claim 6 locator: "`PoolLanguageClient` § its idle handling" | checked | confirms, locator wrong | the clock is JDK `InstantSource` driven by `WorkerTimers` (`runtime.worker`) and `VirtualClock`; `runtime.lsp` has no idle handling or clock (re-grepped) |

Claim 4 holds with one caveat: the upstream confinement is the enumerated read set, not a build job's listed set
(see L3-1).

**Layer 1 verdict:** findings — 4 (3 major, 1 info)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1(a) | `UpstreamServerLauncher`, `UpstreamRefusal` | `UpstreamServerLauncherTest` (unknown, outdated, matched control) | none | checked |
| D1(b) | `forUpstreamServer` ×2, `startForBuild` | argv compared with `forJob(CI)` launcher arguments; proxy CONNECT 200 / 403 | the fixture launcher sets its own process group and applies no confinement (L2-2) | checked, weak |
| D1(c) | `PmExecLauncher.launchPiped` | `listensOnTcp == false` against a shell-script fixture that never listens | cannot fail on a production change (L2-2) | checked, weak |
| D2(a) | `UpstreamServerRegistry.ownerEnded`, `workerEnded`, `worktreeRemoved` | `UpstreamServerRegistryTest`, `UpstreamServerOwnerTest`, by direct calls | no event reaches the registry (L2-1) | not met end to end |
| D2(b),(c) | `DrainParticipant`, `beginStart` / `endStart`, `StartMark` | `ownerEndDuringLoadRefusesClaim`, both orders of end during a start | none | checked |
| D3(a) | `UpstreamIdleTimer.IDLE_TIMEOUT_SECONDS = 900` | `UpstreamIdleTimerTest` on `VirtualClock`, per-worker matched control | the "no new config key" test checks only the machine schema, top-level keys, for a name containing `upstream` (L2-3) | checked, weak |
| D3(b) | `UpstreamServerInstance` exit watcher | `instance.stdin()` closed inside a live runtime; child holds one descriptor | after a real runtime crash the in-process watcher is gone; ADR 001 and the traceability row say so and owe the orphan-group cleanup to `pm-exec` (L2-6) | checked |
| D3(c) | `InstantSource`, `WorkerTimers`, `TerminationProtocol` | `VirtualClock`, EasyMock `ProcessGroupSignals` | none | checked |
| D4 | `UpstreamServerIT` | 10 `@Test` methods, matching the narrative; both matched controls present | the macOS leg was not run (stated) | checked |

- L2-1 (major): the narrative "all four deliverables met" is not borne out for D2(a); see L1-2. The delivered code ends an instance only when a caller invokes `workerEnded` or `worktreeRemoved`, and the tests do exactly that.
- L2-2 (minor): the D1(b) own-group, D1(c) no-socket and D3(b) descriptor tests run against `pm-exec-fixture.py` (`os.setsid()` at line 29) and a `/bin/sh` script, so they prove the fixture, not that the production launcher gives the child its own group or that a real server opens no socket.
- L2-3 (minor): the "key table gains no key" test (`UpstreamIdleTimerTest.java:95`) would pass a key named `idle_ttl`.
- L2-4 (minor): the narrative says the pre-commit profile rewrote a handful of existing files "committed separately"; the 35-file diff shows no formatting-only rewrite, so the claim is not visible in the diff (reverted or squashed away; harmless).
- L2-5 (info): the five files outside the declared surface are explained above; no pom, `.plan` or `OutboundCallsArchTest` change is in the stat (re-read: the stat lists none).
- L2-6 (info): D3(b) crash end, as above.
- L2-7 (info): "no new hand-written test double" holds for Java (EasyMock for `ProcessGroupSignals`, `Resolver`, `TunnelConnector`); the pm-exec stand-in is a Python resource script.
- L2-8 (info): `owed-outside.adoc` gained two rows, both inside the declared surface; the first assigns the "worker end call site" to the assembly, which L1-2 says cannot be bound there.
- Test-first order ("failing run `04a888bb4`, `maven-2026-12-19-225300.log`") cannot be established from a squashed diff and no run is allowed here: **not shown by reading**. The PR body's Test evidence section is where a later reader checks it.

**Layer 2 verdict:** findings — 8 (1 major, 3 minor, 4 info); not shown by reading — 1 (test-first order)

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `JobConfinementComposer.java:225-245`, `denied` at `:892-903` | any template | `forUpstreamServer` returns the ENUMERATED read set with `denied()` listing only the runtime base, the session bus socket and the container sockets; a build job gets the LISTED set (`:308-316`). The upstream server can therefore read the user's home (`~/.ssh`, `~/.aws`, `~/.config/gh`) and send it to the record's `egress_hosts`, unless `pm-exec` hides credentials separately (not read) | major (re-read) |
| L3-2 | `JobEnvironmentComposer.java:170-199` | a server that ignores `HTTPS_PROXY`, or a record whose `env` omits it | the proxy is reached only through `HTTPS_PROXY`/`HTTP_PROXY`/`NO_PROXY`, which reach the child only when the allowlist names them; `JobConfinement` carries no network option; "network only to `egress_hosts`" is advisory. The docs record real enforcement as owed to `pm-exec`. The proxy itself fails closed | major (re-read) |
| L3-3 | `UpstreamServerRegistry.java:152-159` | `workerEnded(w)` completes, then a `per_worker` start for `w` begins | `ownerEnded` counts an end only while an owner has an open start (the tracking entry is removed at `starts == 0`), so the late start runs with no owner and no idle timer until drain or stop | minor (re-read) |
| L3-4 | `UpstreamIdleTimer.java:102-116` | a shared instance idles out while the assembly passes the supervisor's `WorkerTimers` | `end()` (up to a 5 s grace) runs on the single timer thread, so worker deadlines are delayed per expiring instance; tests use `VirtualClock`, which runs the callback inline | minor (re-read of `expired`) |
| L3-5 | `UpstreamServerInstance.java:376`, `UpstreamIdleTimer.java:112` | a tool call longer than 900 s on a shared instance; a touch in the window after `active = false` | the deadline is touched only on a write, flush or completed read, so the instance is ended mid-call; a touch after `active = false` is ignored (re-read: `touch` does nothing when not active) | minor |
| L3-6 | `UpstreamServerInstance.java:342-358`, `:262-275` | `killpg` returns `EPERM` for a group member | state is already `ENDED`, `finished` is false, `processExited` returns with `ending` reset; streams and the egress proxy are not closed, the instance stays tracked and `awaitQuiet` reports it on every drain | minor (re-read of `:350-354`) |
| L3-7 | `UpstreamServerInstance.java:310-315`, `UpstreamServerRegistry.terminateRemaining` | the drain deadline passes for an instance whose group is gone and whose pid was recycled as another group leader | `killGroupNow` runs unconditionally, without the `leaderMayLive` guard `end()` uses; SIGKILL to an unrelated group (needs a pid wrap) | minor (re-read) |
| L3-8 | `UpstreamServerRegistry.java:401`, `:470-478` | one `end()` throws among several (for example the `IllegalArgumentException` for a bad pid) | `toEnd.forEach(...)` and the `close()` loop stop at the first exception; later instances stay running, with nothing logged on the virtual thread | minor (re-read) |
| L3-9 | `UpstreamServerLauncher.java:228-240` | an exception between `registry.launch` and `registry.register` | cleanup is `spawned.destroyForcibly()`, which kills only the `pm-exec` leader, not its group | minor (re-read) |
| L3-10 | `UpstreamServerRegistry.java:291`, `UpstreamServerLauncher.java:213-219` | a slow exec or filesystem | the spawn, with its environment and confinement composition, runs under the registry monitor, so `findActive`, `ownerEnded`, `activeEnded` and `awaitQuiet` block meanwhile; the ADR chooses this to close the stop-versus-spawn race | minor |
| L3-11 | `UpstreamServerLauncher.java:277` | a shared server whose worktree lies outside the project root | the cwd is `Path.of(owner.id())`, not checked to exist or lie inside the project; outside the write set it is the cwd but not writable | not shown by reading |
| L3-12 | `UpstreamServerInstance.java:255-273` | a handle holder during the grace period | `state()` reports `RUNNING` for up to 5 s after the end started; reuse is blocked by `ending()` | info |
| L3-13 | `UpstreamServerLauncher.java:182` | two callers share one `shared` instance | the handle carries one `stdin`/`stdout` pair, with no framing or multiplexing; concurrent callers would interleave. The relay is out of scope; whether the wiring serialises callers is not shown | not shown by reading |
| L3-14 | `PmExecLauncher.java:251` | any server diagnostics | `launchPiped` sends stderr to `DISCARD` and reads no launch report; a server that blocks on a full stdout pipe depends on the caller draining it | not shown by reading |
| L3-15 | `UpstreamServerOwner.java:26` | `workerEnded(String)` | the worker id is a free string; `WorkerEnding` works per `generationId`; which id the assembly passes is undefined, and a mismatch silently ends nothing | not shown by reading |

**Layer 3 not shown by reading:** whether `pm-exec` itself denies credential locations and enforces the network
rule (the whole of L3-1 and L3-2 rests on it); the macOS leg; the assertion-message scanner; `OutboundCallsArchTest`
(the diff leaves it unchanged and the new package greps clean for sockets and HTTP clients); the full verify.

**Layer 3 verdict:** findings — 11 (2 major, 8 minor, 1 info); not shown by reading — 4 (L3-11, L3-13, L3-14, L3-15)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | `@NullMarked` `package-info.java` in every production package | conforms | `upstream/package-info.java` |
| CLAUDE.md Code Standards | absence as `Optional`; `Optional` only as a return type | conforms | `UpstreamServerOwner.Type.fromWireName`, `Registry.findActive`; absent parameters are `@Nullable` |
| CLAUDE.md Code Standards | record of four or more components carries `@Builder` | conforms | `PmExecLauncher.Piped` carries it and its line is in `generated-builder-refusal-exceptions.txt` |
| CLAUDE.md Code Standards | INFO `LogRecord`s in `RuntimeLogMessages`, next free id, documented | conforms | `UPSTREAM_SERVER_STARTED` 42 and `UPSTREAM_SERVER_ENDED` 43; `doc/log-messages/pm-runtime.adoc` gains both |
| CLAUDE.md Code Standards | every logged record asserted by its constant with `LogAsserts` | conforms | `UpstreamServerLauncherTest:225`, `UpstreamServerInstanceTest:174` |
| CLAUDE.md Dependency Rules | no `pom.xml` edit, no dependency | conforms | not in the stat (re-read) |
| CLAUDE.md Dependency Rules | no `pm-runtime` class outside the exemption map opens a connection; `OutboundCallsArchTest` unchanged | conforms | git grep for `HttpClient`, `Socket`, `ServerSocket`, `URLConnection` in `runtime/upstream` is empty; the arch test is not in the diff; its result was not run |
| CLAUDE.md Code Standards | EasyMock only, no new hand-written double | conforms | Java side; the Python stand-in is a resource |
| CLAUDE.md Code Standards | assertion messages of 20 to 60 characters | not shown by reading | the read messages are in range; the scanner test was not run |
| CLAUDE.md Code Standards | test data from `cui-test-generator`; a literal only where it is the contract | conforms | literals are protocol strings, the control IP and the 900 s constant, named in the IT Javadoc |
| CLAUDE.md Code Standards | package-private over public where possible | deviates | `TerminationProtocol` constructor and `Pause`, `WorkerEgressProxy.Connections`, `startForBuild(..., Connections)` and the public launcher constructor widen the production API for tests (minor; declared in `runtime-job.adoc`) |
| CLAUDE.md Code Standards | timeouts are compiled constants, no new key | conforms | `IDLE_TIMEOUT_SECONDS = 900`; the test that pins it is weak (L2-3) |
| CLAUDE.md Module Documentation | developer guide and one ADR per decision | conforms | `runtime-upstream.adoc`, ADRs `001` and `002`, `runtime-job.adoc`, README |
| CLAUDE.md Build Rules | integration profile green; macOS leg recorded as not run | not shown by reading | taken from the narrative |

## Minors kept here (no deliverable)

Per the `default` plan profile (Handling leftovers) every minor and info stays in this record and none is
chased: L3-3 to L3-10, L3-12, L2-2 to L2-8, L1-4. They are recorded as one Watch in `epic.md`.

The majors are NOT minors and are reported to the operator in the same turn (default profile: a layer-3 defect is
reported at once and never fixed inline; it becomes a staged fix-plan spec only on the operator's word):

- **M-A (L1-1, L1-2, L2-1, L3-15):** no producer reaches `workerEnded` / `worktreeRemoved`. A `per_worker` instance ends only on drain, stop or stdin close, and a `shared` one on idle, drain or stop. The owed row points at the assembly, which cannot see a supervisor-internal end without a hook in `runtime.worker` (and a removal path in `runtime.workspace`).
- **M-B (L3-1):** upstream confinement is the enumerated read set; the home credentials are readable.
- **M-C (L3-2, L1-3):** the egress boundary is advisory without `pm-exec` enforcement; the tests prove the fixture.

M-B and M-C hinge on one unread fact (what real `pm-exec` enforces), and the landing owes that to
`pm-mcp-clients`. M-A is a gap inside this repository.

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; an unobserved fact, not a zero)
- Duration: not supplied; the first red run is `maven-2026-12-19-225300.log` and the landing message is stamped 2026-12-20T07:44:19Z, roughly nine hours
- Anomalies: the plugin version is `unknown` (executor `0.1.2304`, lane `0.1.2304`); the build server was `down` (`unreachable`), so all 55 routed builds ran in process; a Maven Central 429 on `quarkus-alignment` (rerun green); 21 Sonar findings on `05522f520` and a `S2273`/`S2274` regression on `52b0b824a` fixed on the PR; two pre-existing German-locale `AsciidocLinkCheckerTest` failures in untouched `pm-core`; the diff is large enough that optional reviewer `sourcery` refused twice (over 150,000 diff characters)

## Routing and Merge Behavior

- Review: required reviewer `coderabbit` reviewed `fa5159638`, `abdab7b8f` and `cc07080e5` (quota refusals earlier). Optional `sourcery` refused twice and does not gate. Re-read on 2026-12-20 after the merge with `runbook_lane review-gate --pr-number 1114`: `unresolved_review_threads` 0, `review_body_findings_total` 1 — equal to the landing. `review_body_findings_handled` read 0 (`body_findings_undisposed`) without a disposition record, and 1 (`merge_allowed: true`) once the lane's own `finding:` line from its progress file was supplied; the first reading is the missing record, not a difference.
- CI/merge: merged through the merge queue as `285b83d41`; CI green at head `c03bbe7cd` per the landing. Not re-read by this analysis.
- Halt-answer provenance: none (the landing records no operator question and no halt answer).
- Sonar: the landing reports `sonar_open_new_issues=0`, quality gate `ok`. **Not re-verified here**: this analysis did not run the Sonar read.
- Overlap at launch: the operator accepted a weighted 3.0 overlap with PLAN-CL-31 (the log-message holder and its generated document). The landing reports no collision; `RuntimeLogMessages.java` took ids 42 and 43 on the PR itself.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-KIT-02 --status shipped`
- [x] row `pr` stamped — `1114`
- [x] row `landing` stamped — `landings/PLAN-KIT-02.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-kit-02-upstream-server-pool`
- [x] seven layer-1 verdicts persisted on the spec (`corpus set-verdict`, claims 0-6)
- [x] epic.md narrative reconciled (queue annotations, Open Defects for the incomplete landing and the unwired owner events, Watch for the minors)
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated and committed with the row change
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile (`standards/plan-profiles/default.md`), Handling leftovers. No
follow-up became a spec; none is staged without the operator's word.

- M-A, M-B, M-C: reported to the operator in the turn that wrote this record. Candidate shapes for the operator to choose (not staged): a fix plan in this repository for the `runtime.worker` / `runtime.workspace` end hook and its wiring to `UpstreamServerRegistry` (M-A) together with the read-set change (M-B), with M-C owed to `pm-mcp-clients`; or folding M-A and M-B into a staged plan on a similar location, if the operator names one.
- L3-3 to L3-10, L3-12, L2-2 to L2-8, L1-4: stay in this record. One Watch in `epic.md`.
- The landing is incomplete (`total_tokens`, `plugin_version` unknown): an Open Defect in `epic.md`.
- Owed outside, as the spec says: the daemon assembly wiring and the shipped template content (`plan-marshall-mcp`), and the real-launcher `pm-exec` network enforcement and crash / orphan-group cleanup (`pm-mcp-clients`), both in `doc/plans/owed-outside.adoc`.
- PLAN-KIT-03 and the intake units start from a handle that carries one `stdin`/`stdout` pair per shared instance (L3-13); whoever wires the relay serialises callers.
