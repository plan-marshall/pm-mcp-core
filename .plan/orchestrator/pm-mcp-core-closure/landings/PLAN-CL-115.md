# Landing Analysis: PLAN-CL-115 — what an end leaves behind

epic: pm-mcp-core-closure
workstream: WS-03
pr: #1302 (merged as 4abf79d0f, 2026-12-27)

> Landing record for PLAN-CL-115, a `land-spec` run (sender `rb-cl-115-what-an-end-leaves-behind`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below. Read at `4abf79d0f`.

## Corroborated against ground truth

- #1302: 62 files, 9 threads: checks green, every review thread resolved, Sonar quality gate OK. `total_tokens` is unknown (not a defect). Builds, coverage, the open Sonar findings and failing runs are as the run states them.
- The build of the merge commit on `main` failed once (SonarCloud answered 502) and is green after one rerun.

## Deliverable Fidelity vs Spec

The run claims 4 of 4. D1, D3 and D4 are met; D2 is met in part.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the workers and the report of an end | met; M2 beside it | `PlanWorkerEnding`, `SupervisorCalls.planPaused`; `EpicCancel.java:222-264`; `PlanEndActs.java:271-290, 367-373`; `LifecycleGate.decideLanding` |
| D2 the end of an epic, and its letters | partly: (d) does not hold for two creations that overlap (M1), and State Catalogue 09 lacks the sentence on two changes in the settings | `EndedWork.java:326`, `EpicCoreReader.java:139-147`; `EpicIdentityActs.java:228-250` |
| D3 where the time went | met | `PlanNeedsOperator`, `QuestionLog.deliveredAt`; `PlanEndActs.closeWaits`; `PlanTimeReading`, `StateWait.severalJobs` |
| D4 a forge is read by its own rules | met; the start's flag rests on the assembly's mapping, as the run says | `GitLabClient.listsEveryChange`; `StartSources.Repository.forge`; `SourceScreening.diffsLost` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] majors placed, minors dispositioned (Follow-Ups, `closing-register.md`)
- [x] `epic.md`, charters, resume anchor and view

## Follow-Ups

- M1: **PLAN-CL-116 D1**. M2: **PLAN-CL-116 D2**. Minors 1 to 4 and the owed audit record of the designer: **PLAN-CL-116 D3**.
- Minors 5 to 12: `closing-register.md`.

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents: D1 and D3; D2 and D4. The orchestrator re-read the code of both majors, of minors 1 to 5 and of the owed rows. M2 was reported as a minor and raised here, after the retention of the reports was read. Nothing was reproduced by a run.
- **Verdict:** layer 1: sound. Layer 2: one clause is not reached (M1). Layer 3: no blocker, two majors, both new, both without effect until the assembly calls the code as the owed rows ask.
- **Not read:** the assembly, the run's progress file, GitLab's and Forgejo's real answers.

## Majors

- **M1. Two epics can still share their letters** (`EpicIdentityActs.java:228-250`; the owed row at `owed-outside.adoc:2167`). The second creation sees the first only through its ledger header, because `ProjectEpic` needs one. The act holds the workspace lock for the check and `identity.json` alone, and the owed row lets nothing of the epic be written before it. So a second creation that comes between the first one's `identity.json` and its `epic.json` finds the letters free. The order also contradicts State Catalogue 09, which writes the ledger first: a stop between the two leaves a machine directory without a ledger, which nothing adopts. The test hides it, because its reader invents a header for both epics (`EpicIdentityActsTest.java:374`).
- **M2. The end of an epic is announced again after every start of the daemon, once its report was cleaned up** (`EpicTerminal.reported`, `PlanEndActs.reported`; the owed row at `owed-outside.adoc:2159`). The row asks the daemon to repeat the end of every ended epic at each start. The only proof that an end was reported is the report itself, and the operator's cleanup removes read reports after 30 days. The machine store of an aborted epic can stand longer. The guide names the repeat, the row does not.

## Minors

1. No owed row says who writes the `delivered` line of a decision (`QuestionLog.deliver` has no caller here). Since this plan a decision without the line is missing in the summary too, and not in the list of open decisions alone.
2. `provider-forgejo.adoc:136-139` still says `COMPLETE` for a list without any count; `ForgejoCiProvider.completeness` answers `PROVIDER_RESULT_CAP`.
3. State Catalogue 09 does not say that two changes in the settings are made one after the other.
4. `StartSources.Repository` keeps its constructor without a provider, so the assembly compiles without handing one in and keeps the old behaviour.
5. `PlanEndActs.java:285-290`: a repeated end whose archive is refused again throws, and `HoldActs.act` does not turn that into a refusal; two repeats that overlap can meet the same.
6. An end during an integrity hold appends to a `metrics.json` that still parses, so the archived file carries a valid digest whatever the hold was about.
7. No path of this repository reaches the repeated integrity abort; the resettling at the start is the only one.
8. A worker that was started and holds no task yet is not found by an end.
9. `PlanWorkerEnding.ending` ends each worker on the reading it listed, outside the monitor (named by the run).
10. An I/O failure of the archive's move still skips the tasks, the workers and the report of that call; a repeat makes it good.
11. A source that is `suspicious` already and whose diffs are damaged is answered as unscreened, whose act `accept_untrusted` can only be refused.
12. No test holds that an archived epic is read from its header alone; the lock of the creation tests records no release.

## Claims of the message found wrong

- "The report is made before the archive, in the first call and in a repeat": in the first call the archive runs first and its refusal is thrown behind the report. The effect is the one the spec asks for.
- The pull request says that every new test was run once without its fix; the message itself names three that were not.
