# Landing Analysis: PLAN-CL-102 — Local speech as it really is, withheld secret files, the start deadlock, the call id

epic: pm-mcp-core-closure
workstream: WS-11
pr: #1229 (merged by the merge queue as 2459646ab) and #1231 (as 37d5984cb), both 2026-12-25

> Landing record for PLAN-CL-102, a `land-spec` run (sender `rb-cl-102-transcribe-real-program-and-withheld-files`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- Both pull requests are merged; review gate `all_handled` on both, no open thread. `total_tokens` unknown (not a defect). Builds, Sonar and failing runs are as the run states them, not re-read. The split in two follows the 100-file limit.

## Deliverable Fidelity vs Spec

The run claims 8 of 8.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 to D4 speech program, model, language, silence | met | `SpeechStart`, `SpeechModelCheck`, `SpeechTranscription`; shown over a stand-in, the real program is owed to the operator |
| D5 withheld secret files | met as specified | listed and logged, not refused before the launcher knows the option (registered); nested repositories are missed (minor 1) |
| D6 leftovers | met | the defect found in (f), a transcript left in the job log after an interrupt, is repaired |
| D7 start deadlock | met | an offer takes no monitor of the supervisor; the queue lock takes none either |
| D8 call id | met | left out instead of masked when masking would change it; the specification and the ADR say so |

## Three-Layer Analysis

- **Dispatch:** one read-only sub-agent; the orchestrator re-read the lines behind the major and the minors 1, 5 and 6. Nothing is reproduced by a run.
- **Verdict:** 0 blockers, 1 major. It is older than this plan.
- **M1 (layer 3):** `StartFailureGuard.clear` holds the guard's monitor and calls `retireFailures`, which takes the supervisor's (`WorkerSupervisor.forgetStartFailures`). A refused start holds the supervisor's monitor and calls `startFailed`, which takes the guard's. An operator who enrols a harness again while a start of it is being refused can stop both threads for good, and with them the worker calls of the project. ADR `runtime-worker/024` and the guide record the cycle and name no owner. It needs the callback the assembly wires. The listing of deliverable 5 runs under the same monitor and makes the window longer.

## Minors

1. An untracked nested repository or a submodule is neither entered nor listed by `WorktreeStatusReader.ignoredEntries` (JGit names such a directory a git link), so an ignored `.env` in it is missed and nothing says so. A privacy gap once the launcher refuses the listed files. PLAN-CL-107.
2. A directory that vanishes during the walk fails the worker's start. PLAN-CL-107.
3. A listing that fails every time stops every start of the project, and the start-failure guard does not count it, so the role is never held and its tasks wait without an end. PLAN-CL-107.
4. `closeHeld` takes its mark before the close; a close that throws leaves the tasks open. The stale close after a cleared hold (residue of the message) is real as well. PLAN-CL-107.
5. Where the pump cannot read the log at a warm worker's handover, the next pass reads on from the old offset and stores lines of the next task under the previous one (residue of the message, real). PLAN-CL-107.
6. `SpeechTranscription.outcome` ignores the error output and takes an empty output of a successful job as "nothing heard". A recording the program cannot decode would be answered as silence. That `whisper-cli` ends with 0 there is not verified. The local method is still refused in public. PLAN-CL-107.
7. Phase Workflows 02 and Hypermedia Format 02 still promise that an edit from outside is found at the next call; Store Schemas 13 says otherwise (residue of the message, true). PLAN-CL-107.
8. ADR `runtime-worker/042` says the close runs outside every monitor, but `closing` is held; ADR `runtime-job/039` says an offer waits for the listing, which 042 denies. PLAN-CL-107.

## Claims of the message found wrong

- None of substance. The two false premises it reports in the spec (D7(d), D8(e)) are right.

## Metrics and Anomalies

- Harness `claude`, model `claude-opus-5-6` (the spec names Fable), plugin 0.1.2311. 89 and 26 files. One CI job hung for 28 minutes and was rerun; one merge-queue run ran into its time limit while downloading.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `epic.md`, resume anchor and view

## Follow-Ups

- M1 and the minors: **PLAN-CL-107**.
- `GitWithheldFiles` may be given to the job runner in plan-marshall-mcp; the callback of the start-failure guard should wait for PLAN-CL-107 deliverable 3.
