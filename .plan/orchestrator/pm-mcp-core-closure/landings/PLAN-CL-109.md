# Landing Analysis: PLAN-CL-109 — leftovers of the harness check

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1262 (merged by the merge queue as 8fe36a314, 2026-12-26)

> Landing record for PLAN-CL-109, a `land-spec` run (sender `rb-cl-109-leftovers-of-the-harness-check`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- Merged at 02:19 UTC, 88 files. No open review thread; the 8 findings that stand only in the review body are answered in a comment of the pull request. Sonar: 0 issues, 0 hotspots, quality gate OK. `total_tokens` is unknown (not a defect). Builds and coverage are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 8 of 8; the reading confirms it. Every case of the "Done when" has a test, and no changed file is without a deliverable.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the manifest in the runtime's directory | met | `RecoveryManifest.java:88-134`; `DecoyPlacement.java:1318-1353` |
| D2 the memory note | met | `DecoyPlacement.java:519-533, 718-725`; `ProbeDirectoryRemoval` |
| D3 the user instruction file | met | `DecoyPlacement.java:431, 542-567, 1118-1122` |
| D4 the link in a write path | met | `JobConfinementComposer.java:651-659, 727-738` |
| D5 the self-review's kinds | met | `SelfReviewSubmission.java:57, 111, 384` |
| D6 an undeclared top-level member | met | `MachineConfigurationCodec.java:123-126, 1327-1333` |
| D7 three reports | met; `recordScopes` has no caller yet | `HttpClient.java:268, 291`; `FilesystemResidueSweep`; `MetricsRecorder` |
| D8 `INV-FIN-5` and the texts | met | `FinalizeInvariants.java:259` |

## Parallelization Feedback

- None. The plan merged `main` twice without a conflict in code.

## Orchestration Notes

- Harness `claude`, model `claude-opus-5-6`, plugin 0.1.2326. The unreviewed commits `2c2aaabb9`, `04eb2dc6c` and `886edfb48` were read: sound.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] the message `pm-mcp-core-kit-002` answered below; `PLAN-CL-110` D5 and D6 added
- [x] `epic.md`, `closing-register.md`, resume anchor and view

## Follow-Ups

- The gap below `project_defaults`: **PLAN-CL-110 D5**. Minors 1, 8, 15 and 16: **PLAN-CL-110 D6**.

## Three-Layer Analysis

- **Dispatch:** one read-only sub-agent. The orchestrator re-read the codec, `MachineQualification`, `RecoveryManifest`, the unstable test and the false sentences.
- **Verdict:** layer 1 and 2: nothing missing. Layer 3: no blocker, no major of this plan; one older gap it leaves.
- **No path was found that overwrites or deletes a file of the operator**, apart from a tiny window in minor 6. No reader of a rate limit repeats without waiting. No write path out of the worktree was found when the job is composed; the time between the composition and the launch is registered as owed to `pm-exec`.
- **Not read:** where the real `claude` writes its sessions, the removal on macOS, `ProfileValidator` and `CredentialLocations`.

## Majors

None of this plan. One older gap, raised by `pm-mcp-core-kit-002`:

- **A misspelled setting below `project_defaults` is ignored without a word** (`MachineConfigurationCodec.java:123-126`, `copyMember`; `MachineQualification.java`, `settings()`). With `qualificaton` in place of `qualification` the levels fall back to 80 and 5, so roles qualify at levels the operator did not set. The schema closes the object (`unevaluatedProperties: false`) and Domain Extensions 06 calls such a file invalid. Only ADR `workflow-model/006` names the gap.

## Minors

1. `IsolationStage.java:160, 295-296`: without `instructionFileFallback` the launches share the workspace's root, where `claude` has written its session already, so the placement refuses and the stage is `not_run`. The setup specified for `claude` sets it; the owed row does not say so.
2. `DecoyPlacement.java:350` rolls back on two exception types only; an `IllegalStateException` leaves the decoys until the next sweep.
3. Two daemons with different base directories do not share the manifest; the second records `not_tested`.
4. A worker that still writes while the placement closes can lose the stage's result. Plausible.
5. A partly written `.staged` file of a killed run is never removed.
6. A tiny window between the check and the removal of an instruction file edited at that moment.
7. Every `FileSystemException` is read as "no hard link", without a log line.
8. ADR `runtime-worker/034:141` says a link "at any place of the manifest" is refused; the directory, the file and the lock are checked.
9. A worktree entry that links into the project's temporary directory is dropped, although the spec keeps it. Harmless.
10. A profile's writable paths are checked against the credential places only, not against the runtime's base. Older, plausible.
11. `two_readings` also refuses a reason that is a sentence starting with "Two readings of".
12. `MetricsRecorder.recordScopes` has no production caller.
13. Three weak tests: the cyclic link, the killed run rebuilt by hand, the proxy's pattern.
14. A directory that cannot be listed fails the sweep step in place of `root_unreadable` (declared).
15. `UpstreamReleaseTest.differentTitlesAreNoDuplicates` draws both titles from one generator and compares them without case: about one run in 10,000 fails.
16. `CiProvider.java:23` still says a rate limit comes "with its reset instant".

## Claims of the message found wrong

- `two_readings` is refused "in any spelling": not with two spaces (minor 11).

## The message `pm-mcp-core-kit-002`

The three texts were corrected by the plan itself. `MachineQualification` still tolerates what the codec refuses at the top level, by ADR `workflow-model/006`; the daemon reports such a file. The point below `project_defaults` is PLAN-CL-110 D5, so the kit epic's Watch can end there.
