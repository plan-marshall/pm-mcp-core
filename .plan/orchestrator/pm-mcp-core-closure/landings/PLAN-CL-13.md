# Landing Analysis: PLAN-CL-13 — project release

epic: pm-mcp-core-closure
workstream: WS-03
pr: #1283 (part 1, merged as 9773083d5, 2026-12-26) and #1289 (part 2, merged as c39000e9a, 2026-12-27)

> Landing record for PLAN-CL-13, a `land-spec` run (sender `rb-cl-13-project-release`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below. Read at `eb6aad3ed`.

## Corroborated against ground truth

- #1283: 100 files, 10 threads. #1289: 100 files, 7 threads. Both: checks green, every review thread resolved, Sonar 0 issues, 0 hotspots, quality gate OK. `total_tokens` is unknown (not a defect). Builds, coverage and failing runs are as the run states them.
- The engine knows exactly the 24 glyph names of `IdentityGlyph`, equal to Store Schemas 11 and to the clients' table. No ADR number is used twice in any of the 88 ADR directories.

## Deliverable Fidelity vs Spec

The run claims 8 of 8, and every "Done when" is met. The majors lie beside the clauses; M1, M2 and most of M4 are older than the plan.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the release act, the wait and the record | met | `ProjectRelease.java:122-143`; `Enrolments.java:332-337` |
| D2 the ends `released` | met as an act; readers of the end: M3; workers: M1 | `ReleaseEnds`; `EpicRelease` |
| D3 entries, setup, report, closed lifecycle | met | `ReleaseEntries`; `ReleaseEntriesTest` |
| D4 the worker end of an epic | met for epics; the same gap for plans: M1 | `PlanWorkerEnding.java` |
| D5 `epic.ended` behind the commit | met for archive and cancel; the abort: M2 | `EpicTerminal`; `EpicCancel.java:241-243` |
| D6 the start gate, the sources, the pins | met; M4 beside it | `SchemaPins`; `StartGate`; `StartSources` |
| D7 the qualification settings at the root | met | `QualificationSettingsCodec` |
| D8 the identity mark and the ADR numbers | met for projects; epics: M5 | `Enrolments.enrol`; `EpicIdentityActs` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] majors placed, minors dispositioned (Follow-Ups, `closing-register.md`)
- [x] `epic.md`, charters, resume anchor and view

## Follow-Ups

- M1, M2 and minors 1 to 3: **PLAN-CL-115 D1** (new, WS-03). M3 and M5: its D2. M4 and minor 6: its D4.
- Minors 4, 5 and 7 to 9: `closing-register.md`.
- The glyph set of message `-006` can be answered to the clients now.

## Three-Layer Analysis

- **Dispatch:** three read-only sub-agents: D1 and D2; D3 to D5; D6 to D8. The orchestrator re-read the code of every major. Nothing was reproduced by a run.
- **Verdict:** layer 1: sound; the premises that did not hold are named by the run. Layer 2: one test cannot fail for its name (minor 7). Layer 3: no blocker, five majors.
- **Not read:** the adapters of the assembly, real timing of the races, the lock order inside the end of a chat.

## Majors

- **M1. The end of a plan does not reach a worker without a worktree** (`PlanWorkerEnding.serves`, `SupervisorCalls.java:295`). A plan's worker is found by `planId`, which only a worktree launch carries. In refine and outline, and for the plan's chat, the worker runs in the project checkout. A cancel or a release then answers "0 ended" and `project.released` is reported while the worker runs on.
- **M2. An integrity abort can lose `epic.ended` for good** (`EpicCancel.java:241-245`). An unreadable queue record makes the withdrawal throw behind the commit; the repeated abort is refused `already_ended`. The operator's end of a plan has the same shape.
- **M3. A released epic is missing from the ended work, and its chat calls it active** (`EndedWork.java:173, 318`, `EpicCoreReader.java:126-137`). Both read the ledger's `archived_at`, which a release must not write. Filesystem Layout 03 asks for these epics by name.
- **M4. A project on a self-hosted GitLab cannot start from its own issue or merge request** (`StartSources.java:752, 1144`). Any host but three is read by the rules of GitHub. The URL form was refused before; since #1289 the number form is refused as well. A pull request by number on a self-hosted Forgejo fails too.
- **M5. Two epics of a project can get the same letters** (`EpicIdentityActs.setAtStart`). Two open starts do not see each other, and the creation does not check again. Low impact.

## Minors

1. `LifecycleGate.decideLanding`: a landing that read the enrolment before the release ended is admitted.
2. `PlanEndActs.java:273-275`: a refused archive leaves the workers until the next call.
3. The owed rows lack that an opening asks the gate under the workspace lock, and who settles an ended epic again.
4. `Enrolments.java:334-336`: a stop between the end of the grants and `released_at` ends the grants of a project that is not released (fails closed).
5. `ProjectRelease.java:143`: a plan end owed from an overtaken release can be reported with the next release's reason.
6. `StartSources.java:651-658`: `grant_missing` is not in the closed list of State Catalogue 09.
7. `ProjectReleaseTest.keepsTheWorkspaceScope` cannot fail for its name; `empty_shell` has no refusal test.
8. `EndedWorkFollowUp.apply` writes an entry into a released project; the start is refused later.
9. `TaskProtocol.endEntry` misses consultation tasks (not reachable today); the refusal after a rename on the forge does not name the act that helps.

## Claims of the message found wrong

- None. The message names its own limits.
