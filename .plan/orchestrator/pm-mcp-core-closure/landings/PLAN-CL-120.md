# Landing Analysis: PLAN-CL-120 — a new tree, a short disk and a process that stays

epic: pm-mcp-core-closure
workstream: WS-11
pr: #1351 (`dbc559af7`), #1359 (`59d9b712a`), #1365 (`614279637`), all merged on 2026-12-30

> Landing record for PLAN-CL-120, a `land-spec` run in three pull requests (message `-001` of `rb-cl-120-a-new-tree-a-short-disk-and-a-process-that-stays`). The message is a lead; what the orchestrator re-read is said below. Read at `614279637`.

## Corroborated against ground truth

- 91, 75 and 43 files; +6154/−333, +6175/−322, +2332/−45. Maven Build, Integration Tests and Scorecard of the three merge commits on `main` green. All 46 review threads resolved (21, 20, 5).
- `total_tokens` is unknown (not a defect). Test totals, coverage, the Sonar counts and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 5 of 5. All five are built.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the wait for a killed process ends | met | `TerminationProtocol`, `OccupiedTrees`; `KillSettleTest`, `OccupiedTreesTest` |
| D2 a short disk holds what writes | met | `DiskSpace`, `QueuedJob`, `ShortDiskStep`; `HeldJobTest`, `ShortDiskStepTest` |
| D3 `prepare` before the first build | met for the package at the root; the standalone packages stay with `pm-mcp-core-architecture` | `TreePreparation`; `PreparedBuildTest`, `TreePreparationTest` |
| D4 `tree_setup` | met, with one crash window (finding 3) | `TreeRequirements`, `TreeSetup`, `GitTreeStatus`, `GitTreeRenewal`; `TreeSetupJobTest`, `GitTreeRenewalTest` |
| D5 the planning tree | met; the two readers and the base ref of `sync-baseline` stay open | `PlanningWorktreePlan`, `PlanningTreeSweep`, `WorktreeInit`, `BaseStamp`; `PlanningTreeRepositoryTest` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] findings placed (Follow-Ups, `closing-register.md`)

## Follow-Ups

- Findings 1, 2, 5 to 7 and false statements 3 to 6: **PLAN-CL-127 D1** (until the cut of 2026-12-30 PLAN-CL-121 D8).
- Findings 3 and 4, the script of an older tree (8) and false statements 1, 2 and 7: **PLAN-CL-127 D2** (until the cut of 2026-12-30 PLAN-CL-124 D5).
- Minors: `closing-register.md`.
- A question to the operator: `npm ci` in the operator's own checkout (`epic.md`, Watches).

## Three-Layer Analysis

- **Dispatch:** three read-only sub-agents, one for each pull request. The orchestrator re-read the lines of findings 1 to 8 and of the false statements; the minors are the sub-agents' reading.
- **Verdict:** layer 1: seven false statements. Layer 2: no missing code. Layer 3: no blocker, and no major in what runs today. Findings 1, 2, 5 and 6 become majors when the assembly is wired as the register now says; nothing is wired yet.
- **Not read:** how `pm-exec` enforces a read-only path, macOS, plan-marshall-mcp, some test bodies. No build and no test was run. One sub-agent ran `git fetch` against its brief; it moved remote-tracking refs alone.

## Findings

1. **The plan a split started loses the preserved commits.** `WorktreeInit.Start` knows `AtBase` and `AtSnapshot` (`WorktreeInit.java:73-81`), and the register hands every plan but one of the lane `land` to `AtBase`. The queue row's schema lets such a plan begin from its preserved ref.
2. **A removed planning tree is reported to nobody.** `PlanningTreeSweep.java:97` does not call `WorktreeRemovals`; a shared upstream server of that tree goes on until its idle timeout.
3. **A failed setup can count as work.** The runtime copies the log of the failed script to the waiting build and then writes that build's record (`SubprocessJobRunner.java:2047-2060`). After an end in between, `TreeRequirements.hasBegun` takes the log for proof of a process, and the tree is used half set up.
4. **A tree set aside opens its secrets.** `GitTreeRenewal.moveAside` removes the `.git` link and moves the tree to `.marshall/local/set-aside/`, a directory git ignores as a whole. A `.env` that was withheld in the worktree is readable there for every worker of the project.
5. **The baseline of the git metadata.** `GitMetadataDigest.java:264` reads every worktree record, and the runner alone advances the baseline. An adapter that creates or removes planning trees in the process, as the register asks, makes the next check read tampering. The register does not say so.
6. **A tree in which a job runs.** `occupied(Path)` answers for surviving groups alone; the register names it as the guard of `discardDetached`.
7. **Who maps lane and state to `PlanningWorktreePlan.Need`** stands nowhere.
8. **A script that is enrolled later than a tree's commit** is refused `executable_digest_mismatch` for every build and worker there (`ExecutableCheck.java:94`), while ADR `runtime-job/046` says that it runs in the trees created afterwards.

## False statements

1. Job Runtime 01, line 73: a job that needs no slot is `running` from its creation. A short disk holds one (line 75 of the same part).
2. ADR `runtime-job/042`: the tree is not read under the admission lock. `isLeft` does since part 2.
3. `workflow-primitive.adoc:191` and ADR `workflow-execute/003`: every other step takes its base from `baseRef`. Nothing calls it.
4. `runtime-workspace.adoc:150`: `WorkerGradingHarness.release` is the one removing site of the module.
5. Store Schemas 13, line 147: the list of the periodic sweep lacks the planning trees; Runtime Lifecycle 01 has them.
6. Identifiers 01, rule 7: a worktree path is never parsed back. `PlanningWorktreePlan.planOf` does.
7. The Javadoc of `TreeRequirements.hasBegun`, of `RuntimeLogMessages.TREE_SET_ASIDE` and of `TerminationProtocol.LONGEST_TERMINATION`.

## Minors

1. A recovery that ends a live group settles the job without the bounded wait and without noting the tree as occupied (`JobRecoveryStep.java:387`); PLAN-CL-127 D2 states it in ADR 042.
2. A held job whose admission was written while the closing of its transaction threw stays waiting until a cancel or a restart.
3. The log of a preparation another scope began is not found for the copy; the build then fails without diagnostics.
4. A stage of the verification is refused on a short disk or an occupied tree and not asked again (`StageWorkerJobs.java:128`).
5. `OccupiedTrees` normalizes a path before it resolves links, so `link/../x` can miss; such paths come from the server alone.
6. `heldJobs()` is public without a caller and in no row.
7. ADR `runtime-job/043` and the guide say that the end of a build asks the held jobs; the end of every job does.
8. `base_not_fetched` is never taken back.
9. The four ends of the planning tree: the older text also removed it at the archive and the abort of a plan, now the sweep alone does.

## Claims of the message found wrong

- "Every Done when is met as written": the refusal of a script that writes into the checkout is shown with a stand-in of `pm-exec` and only where bubblewrap runs.
- `PM-WATCH-EXT-51` names no language server; task 1 of the package does.
