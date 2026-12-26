# Landing Analysis: PLAN-CL-106 — leftovers of five landings

epic: pm-mcp-core-closure
workstream: WS-10
pr: #1242 (`38ecee15e`, 2026-12-25) and #1257 (`9d1ac7aa3`, 2026-12-26), both merged by the merge queue

> Landing record for PLAN-CL-106, a `land-spec` run (sender `rb-cl-106-leftovers-of-five-landings`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- Two pull requests, 88 and 86 files, because one would have passed the limit of 100. No open review thread; the 9 and 4 findings that stand only in the review bodies are answered one by one in a comment of the pull request.
- The public Sonar read answers 0 open issues, 0 hotspots and quality gate OK for both. `total_tokens` is unknown (not a defect). Builds, coverage and failing runs are as the run states them, not re-read.

## Deliverable Fidelity vs Spec

The run claims 8 of 8; the reading confirms it. No test was found that cannot fail and no changed file without a deliverable.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 infeasible tasks | met | `InfeasibleAnswers.java:63-94`; `TaskDerivation.java:474-577`; `RevisionGuards.java:253-305` |
| D2 a locked index | met | `ShortLandingGitPrimitive.java:468-500, 821-842`; `JGitOperations.java:328-381` |
| D3 grants end with the enrolment | met | `ProjectStore.java:286-368`; `GrantLog.java:108-122`; `AccessGrantCheck.java:221-256`; ADR `core-store/159` |
| D4 linked folders | met | `LinkedFolders.java:118-215`; `ChangeMapDelta.java:346-390` |
| D5 report and envelope | met | `CompletionSections`, `LandingGaps`, `OwnCalls.refuseHidden`, `BodySection.code` |
| D6 knowledge search | met | `AdrFiles.java:360-393`, `KnowledgeSearch.inForce`, `ProjectDecisionLogs`, `KnowledgeIndex` |
| D7 reconciliation of an epic | met | `EpicReconciliation.java:549-727`; `PrerequisiteHolds.java:85-130` |
| D8 prerequisite follow-up, the epic told | met as worded; see M1 | `EpicEndedPlanReaction.java:483-529`, `EpicAdmission.java:194-214`, `FollowUpEdges` |

## Parallelization Feedback

- The plan stated no overlap that hurt. Four plans landed within seven hours and shared CodeRabbit's hourly limit: #1257 was refused four times for it.

## Orchestration Notes

- Harness `claude`, model `claude-opus-5-6`, plugin 0.1.2326. No reviewer saw seven commits of #1242 and `1f9851459` of #1257 as a whole; the sub-agents read them and found no major.
- The run asked once and got no answer; the review came with the next request.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `PLAN-CL-110` D4 and D6 added; `PLAN-CL-13` told how the release ends the grants
- [x] `epic.md`, `closing-register.md`, resume anchor and view

## Follow-Ups

- M1: **PLAN-CL-110 D4**. Minors 2, 5, 7, 8 and 10 (false sentences): **PLAN-CL-110 D6**. The release and the grants: **PLAN-CL-13 D1**.

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents, one per pull request. The orchestrator re-read the lines behind M1 and minors 2, 7 and 8. Nothing is reproduced by a run.
- **Verdict:** layer 1: Model Work 08 exempts a waiting source from the overlap and forgets the slot. Layer 2: nothing missing. Layer 3: no blocker, one major.
- **Not read:** every changed test body, the assembly's side of the ports, and which `git-core` build the repository resolves.

## Majors

- **M1. The epic never starts a prerequisite follow-up by itself at the default settings** (`EpicAdmission.java:168-190`, `EpicNextWork.java:528-558`, ADR `workflow-epic/018`, last consequence). A running plan that waits for its follow-up keeps its slot, and `parallelization_scope` is 1 by default, so the follow-up waits with `scope`. With automatic on, nothing reports it. The wait ends after `prerequisite_wait_seconds` (a week) and the source is handed back unfinished. The ADR names two ways out, raising the scope and _next plan_; both start the row with the lowest position, and a follow-up is staged last, so with another launchable row in the queue the wrong plan starts. It bites once the assembly calls `stageFollowUp`; nothing here does yet.

## Minors

1. `InfeasibleAnswers.java:79`: a successor that a later revision removed still counts as the answer. Plausible.
2. `ShortLandingGitPrimitive.java:830-831`: a leftover a person locked that also has an `index.lock` is walked around, where the guide says it refuses the prepare. PLAN-CL-110 D6.
3. The comparison before the removal forgives line ends only; a path under another content filter reads as foreign. Plausible.
4. `ProjectStore.create` takes the creation instant without `cut()`: after `store.json` was deleted by hand and the clock set back, an old grant can count.
5. `GrantAct.java:87-90` and `owed-outside.adoc:862`: "enrolling the project records one" is false for a project without `store.json`. PLAN-CL-110 D6.
6. `LinkedFolders.java:151-156`: a plan that removes a `doc` link beside a real `docs` folder is not told as Phase Workflows 05 promises.
7. Model Work 08 (_The Epic Is Told_): "the row shows its effect" is false for a revision and a change of settings. PLAN-CL-110 D6.
8. `workflow-epic.adoc:217-218` leaves the completed edge out of what makes a pass `reconciled`; Phase Workflows 05:155 reads an empty list as "none" also when the footprint was not measured. PLAN-CL-110 D6.
9. `EpicReconciliation.java:514-531`: two interrupted follow-ups whose edges cross could both pass the check of one pass and close a cycle. Very narrow.
10. `store.json` with `enrolled_at` is not covered by the digest sidecar, and Store Schemas 13 does not say so. The sidecar finds accidents and not a deliberate edit of the same user, so one sentence is enough. PLAN-CL-110 D6.
11. `EpicPlanFollow.java:171`: with an unreadable queue row the end of its plan stays untold and unnamed. A damaged lesson sidecar holds every handed-back row (ADR 017 decides it).
12. `LessonSource.java:77-78`: a `lessons/` directory that is gone as a whole is not named as a gap.
13. The test of the torn log mocks the logs; the schema parity test validates hand-written JSON and not the output of `LandingGaps`.

## Claims of the message found wrong

- The residue on `parallelization_scope` 1 is understated: 1 is the default, and _next plan_ may start another row.
