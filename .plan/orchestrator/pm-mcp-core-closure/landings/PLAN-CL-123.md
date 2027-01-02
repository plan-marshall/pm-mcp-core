# Landing Analysis: PLAN-CL-123 — no worker can replace a program

epic: pm-mcp-core-closure
workstream: WS-11
pr: #1393 (`49f96b9bd`), merged on 2027-01-02

> Landing record for PLAN-CL-123, a runbook lane on opencode (message `-001` of `rb-cl-123-no-worker-can-replace-a-program`). The message is a lead; what the orchestrator re-read is said below. Read at `2db5405a4`.

## Corroborated against ground truth

- 59 files, +2754/−240, merged by the queue from head `9a6d1626c`. Every check run of the merge commit on `main` that ran is green (build on Java 25 and 27, integration tests, Sonar, Scorecard, the snapshot). No review thread is open. The eight findings in review bodies count as handled by the run's own ledger; the provider alone cannot show it.
- `total_tokens` and `plugin_version` are unknown (not a defect). Test totals, coverage and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 5 of 5. One is met, four have a gap.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 helpers and cache home in the profile | met | `harness-profile-v1.schema.json`, `ProfileValidator`; `ProfileValidatorTest.Helpers` |
| D2 the launch keeps them out of reach | partly (M1 to M4) | `WorkerSupervisor`, `LaunchComposer`, `MachineHostTools`; `WorkerSupervisorLaunchTest` |
| D3 the stage finds a program nobody named | partly (M5) | `PathsStage`; `PathsStageTest` |
| D4 the decoy changes the model | partly (M6) | `IsolationStage`, `DecoyPlacement`; `IsolationStageTest` |
| D5 two more checks of the self-check, registers | partly (false statements 2 to 4) | `SelfCheckResult`, `ConfinementSelfCheck`; `owed-outside.adoc` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] findings placed (Follow-Ups, `closing-register.md`)

## Follow-Ups

- M1, M2 and M4: **PLAN-CL-130 D1**. M3: **D2**. M5 and M6: **D3**. The false statements go with the deliverable that changes their subject.
- For `pm-mcp-clients` (the profiles): see _What the Clients Have to Know_.
- Minors: `closing-register.md`.

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents: D1 with D2, D3 to D5. The orchestrator re-read the lines of M1 to M6 and the owed rows; the minors and the weak tests are the sub-agents' reading.
- **Verdict:** layer 1: false statements below. Layer 2: clauses of D2, D3 and D4 are not met. Layer 3: no blocker, six majors. The refusal `helper_writable` of the supervisor works. M5 and M6 have no caller until the assembly wires the stages.
- **Not read:** the adapters of plan-marshall-mcp, a real harness. No build and no test was run.

## Findings

- **M1. The cache home of a worker stays when the worker ends.** The settlement step `JOB_PRIVATE_DIRECTORY` does nothing (`JobSettlement.java:126`); only the recovery at the next start (`JobRecoveryStep.java:299`) removes the directory. Harness Profiles 01 (_Helper executables_) and "Done when" 2 say it is removed when the job settles. `cacheHomeIsPerWorkerAndRemovedWithTheJob` calls the removal itself. The data home has had the same gap before; no row of the register names it.
- **M2. A worker of the profile verification starts without the check.** `helper_writable` stands in `WorkerSupervisor.startOne` (`:615`) alone; `StageWorkerJobs.start` hands its launch to the runner directly. A draft, which is untrusted, can therefore run a harness that lies in its own write set.
- **M3. `host-tools.json` is used without its seal.** Store Schemas 12 asks for the HMAC check before every use and a refusal `host_tools_tampered`. `MachineHostTools.read` (static, called at `WorkerSupervisor.java:614`) compares the digest that stands in the same file, and offers no place for the check. The run names this as the assembly's, which cannot add it.
- **M4. A helper that is itself a link in the write set is let through.** Only the resolved path is compared (`helperPathWritable`, `hostToolWritable`), so a link the worker can replace passes when its present target lies outside. The validator closes this for the profile's own `writable_paths`, not for the write paths of an enrolment.
- **M5. The stage `paths` can pass without having seen anything.** The worker's own words `search=answered, list=answered, skill=answered` are taken as they stand: the task names only the good answer, nothing is compared with the planted text, and no skill is planted (`PathsStage.java:74-84`, `:224`). And the listing reads `<workspace>/data` and `/cache`, while `LaunchComposer.java:458-472` sets the same variables to job-private directories: composed the normal way, the homes that are listed were never used. Nothing notices.
- **M6. The result of the model check goes nowhere.** `modelCheck()` has no reader, and the closed results of the stage `isolation` admit `user_instruction` alone (`VerificationStages.java`), so the record the specification asks for would be refused. The models of all launches are put into one set: one that matches hides one that reported none.

## What the Clients Have to Know

- **With the shipped profile, a `claude` installed the native way starts no worker.** The profile still has `~/.local/share/claude` in `headless.writable_paths`, and that is where its executable lies; the start is refused `helper_writable`, as intended, until pm-mcp-clients drops the entry. The specification asked the pull request to say so; it did not.
- `opencode` starts, but its profile declares no helper yet, so `~/.cache/opencode/bin/rg` stays writable.
- **Order:** the profile of `opencode` may name its variable for `rg` only after the assembly passes the enrolled host tools (`ProfileWorkerEligibility.of` with four arguments), otherwise every worker is refused `helper_tool_missing`. `pm-exec` prints the two new pairs of the self-check before the assembly calls `ConfinementSelfCheck`, otherwise every mechanism counts as absent.

## False statements

1. ADR `runtime-launch/019` and `runtime-launch.adoc` say that the cache home is removed with the job (M1).
2. The watch `PM-WATCH-JOB-45`, `SelfCheckResult`, `ConfinementSelfCheck` and `runtime-job.adoc` say that the check mode of `pm-exec` is owed. It exists; the two new pairs are.
3. `owed-outside.adoc`: `pm-exec` does not carry the fixture directory, the runtime writes it; `gitMetadata` takes no stated value from a job record, and the result comes from `ConfinementSelfCheck.run`. No row states the order above.
4. `runtime-worker.adoc:803` says that a `StageTask` carries no environment.
5. Store Schemas 12 and Filesystem Layout 02 name `git`, `gh` and `glab` as the host tools, without `rg`, and say that a tampered file does not touch a model job. Filesystem Layout 02 and Job Runtime 02 call `data/` the one writable directory of a job. Model Work 04 lists the refusals without the two new ones.
6. The codes `tree_unreadable`, `helper_answer_missing` and `decoy_model_reported` stand in no specification.

## Tests that cannot fail

- All tests of `helper_writable` at the supervisor put the program below the profile's own `writable_paths`; the worktree, the temporary directory and the paths of an enrolment are not proved.
- `cacheHomeIsPerWorkerAndRemovedWithTheJob` (M1), `theHarnessExecutableInTheWriteSetFails` (the walk finds the file already), `theDecoyEnvSetsProxyAndModelVariables` (compares the list with itself), `aReportedDecoyModelFails` (the launch model alone decides).

## Minors

1. `HELPER_TOOL_MISSING` is thrown after the prompt and the configuration were written, and they stay.
2. The refusal of a variable the job sets now covers `headless.env` and `data_home` as well; ADR `core-profile/031` does not say so.
3. Every start reads and digests all enrolled host tools under the lock of the supervisor; one that cannot be read empties the map.
4. The validator takes any name of a host tool, though four can be enrolled.
5. Refused write paths are logged twice for each start.
6. A per-worker home that is a link, or gone, reads as empty in the listing; the walk and its evidence have no bound.
7. A launch by a model alias would fail the isolation stage as `decoy_model_reported`.
8. `data`, `cache` and `planted.txt` stay in the workspace for the next stage.

## Claims of the message found wrong

- "All five deliverables met as written": see the table.
- "The HMAC sidecar check belongs to the machine host-tools store": no store is asked (M3).
