# Landing Analysis: PLAN-V2-270 — the profile verification successor (shipped partly: D6 met in code, D1, D2 and D5 partly, D3 and D4 not built; one layer-3 blocker for the wiring, four majors)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
pr: #786 (merge commit `4b06b010a`, 2026-12-07)

> Landing record, written by the `analyze` verb on 2026-12-07 (thirtieth pass) from the lane's landing message
> `rb-v2-270-profile-verification-successor-001` (a lead, not a fact; `total_tokens` and `plugin_version` unknown), the merged
> change `4b06b010a`, the review numbers re-read through `runbook_lane review-gate --pr-number 786` (0 unresolved threads,
> 0 body findings, `merge_allowed: true`: equal to the landing) and one read-only three-layer leaf. The orchestrator re-read
> the launch-row path (`StageWorkerJobs.java:228-241`, `StageJobSupport.java:40-50`, `StandardStages.java:180-190`,
> `OutcomeDerivation.java:105`) and the settings stage (`SettingsStage.java:90-112`) at the merge commit. The harness is
> `opencode` (`deepseek-v4.1-flash/high`), `guard: none`. No build, test or mutation run was repeated here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the settings row, the statements, the stage facts | **partly** (core met) | the settings row reads the runtime timeout only, the block can no longer raise it; the three controls exist; `StageFacts` drops a bad name and an unknown kind at construction; the dead branch is gone. Unmet: the slow-stream test still feeds its own elapsed figure (`SettingsStubProviderTest.java:108-149`); the spec premised a closed settings code list that does not exist (the Claim Labels were silent, not wrong: the 269 landing had marked it not read); the run-level and range tests partly pin (L2-3) |
| D2 the worker adapter | **partly** | `StageWorkerJobs` exists with ADR 033, no production caller in this repository (verified by `git grep`); the `launch` row cannot pass through it (L3-1) |
| D3 the decoys and five stages, D4 `faults`, `resumability` and the documentation | **not built** | nothing leaked into the diff |
| D5 the 267 closeout | **partly** | five of seven tests delivered; the `SupervisionPass.begin` once-per-generation WARN test and the JVM-unmappable-path test are not |
| D6 the failing baseline | **met in code, overstated** | the log is read regardless of the baseline, the `PM_RUNTIME-161` WARN fires once per attempt; the spec's `repeating`-signal case is absent and the once-per-attempt claim is unpinned; the lock-order verdict is not a verdict (L3-7) |

The lane's "D6 fully met" and "refuted for the checked-out assembly" are overstated.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, role `orchestrator.analyze`).

### Layer 1 — Specified

- L1-1 (minor) no closed settings code list exists in any specification file (the codes live in `VerificationStages.java:145-146`; `core-profile.adoc:353` says the guide enumerates none); the parity test the spec named is missing.
- L1-2 **major** the slow-stream bullet is unmet (above).
- L1-3 **major** D6 lacks the `repeating` case; the lock-order verdict was read from `plan-marshall-mcp` at `a4b5aaf` (2026-11-17, a documentation-only commit): "no `offTrack` reference" refutes nothing, and `WorkerActivityPump.pump` is `synchronized` and runs git takes while `ActivityRecorder` reaches `offTrack` under that monitor.
- L1-4 (minor) the spec said the declaration of whether a key bounds a timeout comes from the profile's settings row; the code decided "every key needs a measured timeout" on the operator's answer of 2026-12-06 (recorded in the lane's questions).

### Layer 2 — Implemented

- L2-1 the settings timeout is the runtime's, never the block's (`SettingsEvaluation.java:60,71`, `SettingsStage.java:97-109`); `SettingsStageTest` has the three controls (`:77`, `:99`, `:121`) and each fails if the check is removed.
- L2-2 ADR 031, ADR 032, `runtime-worker.adoc:552-554` and the specification row agree on the timeout rule; but `SettingsEvaluation.java:31-32` and ADR 032 `:37-38` say "the block can only lower this verdict", false for settings (effect and control are the model's block, `SettingsStage.java:101-104`) (minor).
- L2-3 (minor) `SupportedVersions` has no test of its own and the 65-character range test is no valid range anyway; `StageFactsTest` covers names and kinds.
- L2-4 the run-level malformed-report test selects `DETECTION` and `EVENTS` and fails if the report gate is removed; the missing-evaluator and `bound()` tests exist.
- L2-5 (minor) leftovers the lane's "git grep finds none" does not hold for: `FileChangeObserver.java:133-134`, `SupervisionPass.java:400`, `ProbeReport.java:29`; the unreachable `previous == null` branch (`FileChangeObserver.java:180-186`); the ignored `harness.workingDirectory()` (`StandardStages.java:105`, `SubprocessProbes.java:101`); `StageJobSupport` is not a `@UtilityClass`.
- L2-6 **major** the once-per-attempt WARN is unpinned (`WorkerActivityPumpTest.aMissingBaselineLeavesTheLogRead` has one failing pump, so dropping `baselineWarned` is not caught).
- L2-7 ADR 033 matches the code on its three facts but omits the CANCELLED/report gate; its Consequences (`:68-74`) imply a hold plus `Relays` is enough for `launch`.

### Layer 3 — Correct

- L3-1 **blocker for the wiring (re-verified by the orchestrator)** `launch` cannot pass through any production path: `StageWorkerJobs.await` sends the held-wait SIGTERM with `CancelCause.ENGINE_CANCEL` (`:228-241`), which settles `Fate.CANCELLED` whatever the exit status (`OutcomeDerivation.java:105`; `SubprocessJobRunner.java:980-981, 2018`); `StageJobSupport.outcome` gives `CANCELLED`; `StandardStages.report()` (`:186-190`) returns `ProbeReport.absent()` for anything but `SUCCEEDED`; so `LaunchEvaluation` is `FAILED` with `result_unparsed`. Every launch-pass test supplies `SUCCEEDED` with the SIGTERM fact (`StandardStagesTest.java:130,152-161,173-175`, `StageRunnerTest.java:316`) and `heldWaitSendsTheSigterm` (`:182-201`) asserts `CANCELLED`: the two halves are never composed in one test. ADR 033 `:42-45,68-74`, ADR 032 `:41-46`, `runtime-worker.adoc:546,558-562` and the adapter's Javadoc describe `launch` as working once wired; only the PR body and the landing message say otherwise (the lane staged the design question).
- L3-2 (minor) a harness that handles SIGTERM and exits 0 gets `sigterm_did_not_exit`; a job that finishes before the hold gets no fact; the compiled base task finishes quickly, which conflicts with a held wait.
- L3-3 confirmed: only the exit code (`SubprocessProbes.java:194`) and `StageWorkerJobs.measuredFacts` (`:131-146`, merging the assembly's `StreamFacts` and `Relays` seams, which nothing here implements) fill `StageFacts`; `launch`, `detection`, `events`, `usage` and `settings` cannot pass in code that runs here.
- L3-4 (minor) the effect and control of a settings key are the model's; no member bounds the timeout value (`SettingsEvaluation.java:60` accepts zero or negative); `usageFigures` is unbounded.
- L3-5 **major (re-verified by the orchestrator)** one `settingsTimeoutMillis` is applied to every key (`SettingsStage.java:97-109`): with keys A and B one measured timeout passes both; `firstFailingKeyIsNamed` uses one 120 ms value for both.
- L3-6 (minor) `environmentMeasured()` is true after every name was dropped, so a bad-named variable reads as compared and passes with empty `declaredSignals`.
- L3-7 **major** the lock-order verdict (see L1-3).
- L3-8 (minor) adapter hazards: the probe workspace is deleted while a worker may still be alive when `await` ends unsettled (`cancel()` is asynchronous); `streamFacts.read` on the untrusted log is unguarded (a throwing seam aborts the run); `holdWait` is not checked against the budget; `WorkerJob.exitCode()` and `signal()` lack `@Nullable`; no leak found; whether a throwing `cancel()` in the `finally` masks the original exception was not read (open since the 269 landing).

**Layer 3 verdict:** one blocker for the wiring, two majors in the code (the single timeout, the stale lock-order verdict), two in the tests, several minors. Reported to the operator at once; **staged on the operator's word ("One successor plan PLAN-V2-272, six deliverables") as PLAN-V2-272**, with the decoys and the faults stages (270's unbuilt D3 and D4) as its Deliverables 3 and 4.

### Conformance to the Project's Own Rules

- Lane rule breaks it reports itself: shell `grep` and shell reads of build logs where the file tools were prescribed; a `commit --amend` of an unpushed commit; `webfetch` for the Sonar duplication API.
- Sonar: the lane's final head reads 0 open issues, quality gate OK, coverage 80.6 %; the re-read after the merge is `undecidable` (merged pull request; analysis revision `e34e20c12` is not the merge head): **not re-verified**.
- CodeRabbit: sixteen threads handled (fifteen fixed, one answered with the staged-design reason: the launch/held-wait major, which the analysis confirms real); Sourcery quota-blocked until 2026-12-21.

## Metrics and Anomalies

- `total_tokens` and `plugin_version` unknown; the build server was unreachable and every build ran in process; one full `verify -Ppre-commit` hit the learned 998 s bound with 6180 tests passed.
- The lane's self-review was three rounds, `budget-exhausted`, with recorded items open (the launch policy, the absent code list, the slow-stream reader, the seam delegation).

## Routing and Merge Behavior

Merged through the merge queue as `4b06b010a`; the review gate re-read is 0 and 0 with `merge_allowed: true`.

## Reconciliation Actions

- [x] row PLAN-V2-270 transitioned to `shipped`, stamped `pr` 786, `landing`, `plan_marshall_plan_id` `rb-v2-270-profile-verification-successor` (the `sender_id` of the message)
- [x] epic.md: the 270 landed entry, the 269 defect entry closed into the new 272 entry, the 267 entries re-pointed
- [x] message `rb-v2-270-profile-verification-successor-001` archived; pair archived
- [x] the layer-3 blocker and the majors reported to the operator; PLAN-V2-272 staged on the operator's word

## Follow-Ups

- PLAN-V2-272 carries L1-1 to L3-8 (six deliverables); the production caller of the adapter and the `StreamFacts` and `Relays` seams are owed in `plan-marshall-mcp`.
- Sonar at the merge head is not re-verified.
