# Landing Analysis: PLAN-CL-98 — The third shared leftover plan

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
pr: #1130 (merged by the merge queue as cb1013a73e7ceca9ee2e5121b05b7067f1a14dd4, 2026-12-21; it replaced the closed #1124)

> Landing record for PLAN-CL-98, a runbook-lane run (sender `rb-cl-98-shared-leftovers-three`, messages `-001` interim and `-002` final). The lane's messages are leads.

## Corroborated against ground truth

- PR #1130 merged; the merge is 100 files. `landing-check` of `-002`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (Open Defect of the lane). The first PR #1124 was closed (conflicting) and the work re-opened as #1130.
- Harness `opencode`, model `deepseek-v4.1-flash/high`, `self-review:budget-exhausted`. Lane: `deliverables_done=1` of 8. **The count understates the code**: the leaf found D1, D2, D3, D5, D6 and D7 behaviourally built, D4 and D8 partial; what the lane lacks is the "fails at base" and one-mutation-per-test evidence (nearly every deliverable reports `order: none`). Sonar, test counts and CodeRabbit figures are the lane's own, **not re-verified**.
- The lane asked the operator nothing, so the two outline questions were decided by the lane (below).

## Surface delta (declared 76, realized 100)

`expansion_detected`: 36 added, 12 declared paths not in the merge. Omissions: **legitimate** for `MachineConfigurationStore`, `ConfinementSelfCheck`, `LaunchRequest`, `StartupSequence`, `MachineConfigurationStoreTest`, `JobConfinementComposerTest`, `runtime-guard.adoc`, `doc/plans/README.adoc`, `OverdueWaitDetectorTest` (zero-duration case already tested; no test of the new `retireVanished` anchor drop or synchronisation); **minor gaps (R06):** `core-service.adoc` (still says only "marks a failed source as unavailable"), `runtime-web.adoc` (no thread-safety, `stream.closed` or refusal-after-close text), `doc/plans/job-confinement-and-environment.adoc` (probable). Added (36): **no gate rewrite of a foreign file**; ADR 035 and `CatchAuditAdrTest` line re-pins, the `ownedKinds` implementers, test fixtures, a builder baseline, `ProjectDetail` (a behaviour change: it no longer calls `RunningWork.list`, a consequence of the port signature), `HarnessProfileRenderer` (Javadoc). The `EndedWork`, PLAN-CL-24, -46 and -67 files were not rewritten, so the expected conflicts did not occur in this merge.

## Deliverable Fidelity vs Spec

| Deliverable | Built | Partial or not built |
|-------------|-------|----------------------|
| D1 speech job | scrub takes the system temp directory (`SpeechLogs.java:75-80,98-104`); 60 s total deadline (`SpeechProviderClient.java`, `stalledBodyTimesOut`); `startSpeech(SpeechStart, ConsentGate.Decision)` and no one-argument overload; `findOn` refuses a symlink | the startup sweep and the runner share the directory by convention only (`sweepLogs` uses a hard-coded `/tmp`, not `runner.systemTemp()`); the start-failure path is a throwing fixture |
| D2 ssh agent, provider keys, register | missing socket never recorded; raw-span copy of `providers`; 7 register rows | the quoted-path `ssh -G` form is covered by the hand-written test only; the withholding-agent and FIDO-job tests are owed |
| D3 documents, ADR, shims | ADR 036 says the launcher refuses `--listed-read` at parse (exit 64; confirmed: `pm-mcp-clients` `Command.java` has no such constant); both extra `ProjectEnrolment` constructors and the 3-argument `refusalBlock` removed; `WorkerState` defaults replaced by `requireNonNull` | Traceability rows partly shown; `job-confinement-and-environment.adoc` untouched |
| D4 build egress and read set | non-CONNECT audit, 64-bound, URL checks, entry-scoped build (production fix `SubprocessJobRunner.java:~620`), record-mode race, drain-close, `JAVA_HOME` refusal; the 65th host is refused and audited | **not built:** the lease release on a proxy-start failure (ill-defined: no lease is on that path), the pending-`CONNECT` close guard, the job-record 64-host bound; the `JAVA_HOME` grant accepts any absolute path except a credential location or the runtime base |
| D5 register rows, drift pin, surrogate | rows, pin message with `driftPinFailureNamesTheRemedy`, ADR 025 "at least eight" | the surrogate test cannot fail at base (the guard pre-existed: spec defect) |
| D6 timeline and cursor keys | `seqOf` is a salted SHA-256 identity digest; `lateChangesKeepCursorStable`; `EndedWork.Cursor(endedAt, kind, id)` | ADR 040 now says "never a log-order ordinal" |
| D7 `RunningWork` reads its port | port failure throws `PortRefused`; landing `kind` validated; a workspace-only project is absent; 5 register rows | the paused-plan test is vacuous (L3-2) |
| D8 needs-operator, event stream, overdue | kind-level scope filter, `unavailableKinds`, synchronized stream with `stream.closed`, `OverdueActs` own causes, `retireVanished` synchronized | the workspace setup count is still multiplied (L3-1); `resume()` still spends a sequence number (`ScopeEventStream.java:185`); scope composition is a kind filter only |

## The two outline questions the lane decided without asking

- **D3(c): "refused".** ADR 036 and the register row say `pm-exec` refuses a launch carrying `--listed-read`; the rejected alternative "launch without the flag" is recorded. This is the orchestrator's recommendation (about 65 %); the code is consistent with it (the flag is still emitted, `runtime-job.adoc:~722` says so). The ADR's "value-bearing option, absolute path required" and the Linux `--deny-read` detail were not verified.
- **D8(d): "its own cause".** `OverdueActs.java:~92-134` answers `observation_failed` and `cancel_failed` with the detail; ADR 034 and `runtime-start.adoc` are updated and `portFailureDuringOverdueActCarriesOwnCause` exists. This is the recommendation (about 70 %). The two new wire reason codes appear in no specification catalogue and share a name with the unrelated merge-outcome `observation_failed` (`04-finalize-step-bands.adoc`).

Both were decided as recommended, so no re-run is owed; no decision line was recorded by the lane.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`), reading at `cb1013a73`. The orchestrator **re-read** both majors at the merge commit.
- **Verdict:** layer 1 consistent (two spec defects); layer 2 real but partial; layer 3 no security or bound hole and no state corruption found, 2 clause-level majors. **No blocker.**

### Layer 1

- **L1-1 (minor)** D5's Done-when "fails at `4a85c8ef1`" is impossible (D5(a) says the guard already existed). D4(b)'s "lease release when the proxy fails to start" has no lease to release: `launchWithEgress` (`SubprocessJobRunner.java:1562-1596`) throws `UncheckedIOException` and the job is settled by `run`; the clause is ill-defined.

### Layer 3

- **L3-1 (major, D8(b)) The workspace setup count is still multiplied by plans.** Re-read. `PlanNeedsOperator.contributions` (`:148-166`) groups the plan's own setups and the workspace setups (`classifyWorkspace` `:183-192`) in one list and emits `Entry(SETUP, addresses.size(), addresses.getFirst())`; `NeedsOperator.mergeContributions` (`:178-190`) merges per address with `Math::max`, so two plans with different first addresses are summed. A workspace with 1 open setup and two plans with 1 own setup each shows 4, truth 3. The tests cover plans with no own setup only. Falsifies the Done-when "not multiplied by the number of plans"; the lane's message says it fixed it. **Placed:** PLAN-CL-99 deliverable 1.
- **L3-2 (major, D8(b)/R10) A vacuous test stands for a proof.** Re-read. `RunningWorkTest.pausedPlanAddsNoItem` (`:198-209`) builds a `PlanFacts` with an empty needs-operator and asserts it empty; it calls no production code; `PlanNeedsOperator` has no paused handling. **Placed:** PLAN-CL-99 deliverable 1(c).
- **L3-3 (minor, placed with L3-1)** `ScopeEventStream.resume()` spends a sequence number (`:185`), which D8(c) forbade.
- **L3-4 (minor)** `ScopeEventStream.close()` `:161` does not check the injected catalogue contains `stream.closed` and uses `Instant.now()`; `NeedsOperator.fitsScope` is kind-level only (neither of the spec's two options was taken); `RunningWork.list` `catch (RuntimeException)` (forbidden) turns a null-port NPE into "unreadable".
- **L3-5 (minor)** `WorkerEgressProxy.close()` joins every handler and `settle` calls it: a handler blocked in DNS is not interrupted by closing sockets, so settlement can stall. `SpeechProviderClient.call`: a connect timeout (10 s) is reported as `provider_timeout`, "did not answer within 60 seconds". `ConsentGate.Decision` is a public record and `startSpeech` checks only `runs()`, not the consent kind.
- **L3-6 (minor)** The speech wrapper writes stderr to a predictable `/tmp` name with `2>` and no `umask` (pre-existing; D1 fixed only the removal). `SshAgentEnrolment.withoutAmbientAgentFallback` also removes `SSH_AUTH_SOCK` from the recorded environment on a transient miss. The fixture `ssh-g-example-test.txt` embeds the operator's user name and `/home/oliver` paths.
- **L3-7 (minor, hypothesis)** `PlanTimeline.page` now throws `IllegalArgumentException` on an unknown cursor, and the sequences are 63-bit digests above 2^53: a JSON-number cursor through a JavaScript client will not round-trip. The route is owed outside.
- **L3-8 (minor)** `ConfinementSelfCheck` and the `JAVA_HOME` grant accept `/` or `$HOME`.

### Lane message vs code

The lane's "D4 lease-release test not built" and "`resume()` still advances the sequence" and "scope composition is a kind filter" are confirmed. The lane's "workspace setup is not multiplied" is contradicted (L3-1). "D3 is the only fully met deliverable" understates the code. "the quoted `ssh -G` form is parsed against a real capture" holds for the `$VAR` form only.

### Conformance

Deviates: R10 (almost no "fails at base" or mutation evidence; one vacuous test), R06 (two guides stale), `catch (RuntimeException)` in `RunningWork.list`. Conforms: no dependency change, no foreign-file gate rewrite.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`.

## Routing

Both majors and the `resume()` sequence went to the new shared leftover plan PLAN-CL-99 (deliverable 1; no staged plan sits on `PlanNeedsOperator`/`NeedsOperator`/`ScopeEventStream`). The unbuilt D4 clauses (pending-`CONNECT` close guard, job-record 64-host bound), the unwired minors above and the stale guides stay in this record; they were not placed because the standing rule places majors only.
