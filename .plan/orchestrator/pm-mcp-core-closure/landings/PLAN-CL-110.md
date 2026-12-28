# Landing Analysis: PLAN-CL-110 — the configuration a guard needs

epic: pm-mcp-core-closure
workstream: WS-08
pr: #1316 (merged as 18404bcd3) and #1318 (99e415729), 2026-12-28

> Landing record for PLAN-CL-110, a `land-spec` run in two pull requests (message `-001` of `rb-cl-110-the-configuration-a-guard-needs`). The message is a lead; what the orchestrator re-read is said below. Read at `0a4367daf`.

## Corroborated against ground truth

- #1316: 87 files, +2472/−201; #1318: 22 files, +613/−41. Every check green, no open review thread, the runs of both merge commits on `main` green. `total_tokens` is unknown (not a defect). Coverage, the open Sonar findings and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 8 of 8. Five are met; D1, D3 and D8 with a gap each, D7 with a form it does not know.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the value a guard needs | met in the parser and the verifier; the run time ignores the clause (M1) | `ConfigCondition`; `ConfigReachability`; `GuardEvaluator` |
| D2 the order of the commits | met | `AddedLinesStep`; ADR `workflow-finalize/013` |
| D3 kept leftovers hand back | met but for an interrupted attempt (M2) | `RemediationCommit.settleLeftovers` |
| D4 the follow-up's place | met | `EpicAdmission`; `EpicNextWork` |
| D5 a misspelled machine setting | met | `MachineConfigurationCodec`; `SharedSettings` |
| D6 eight texts, a locked leftover | met; seven texts, the eighth said to be unfounded | `ShortLandingGitPrimitive.clearLeftover` |
| D7 the worktrees of a bare repository | met but for a mark git moves (M4) | `GitWithheldFiles`; ADR `provider-git/025` |
| D8 the refused `zero_tool` start | met; the probe's failure is met at the guard alone (M3) | `StartFailureGuard`; `WorkerSupervisor` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] majors placed, minors dispositioned (Follow-Ups, `closing-register.md`)
- [x] `epic.md`, charters, resume anchor and view

## Follow-Ups

- M1: **PLAN-CL-117 D2**. M2 and minor 2: **PLAN-CL-117 D3**. M3 and minors 5 and 6: **PLAN-CL-118 D1**. M4 and minor 7: **PLAN-CL-118 D2**. The statements of minors 3 and 8: with the deliverable of their package.
- Minors 1, 4 and 9: `closing-register.md`.

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents: D1 to D4; D5 to D8. The orchestrator re-read all four majors. M4 was reported as a minor and raised here, because D7 was built for exactly this effect and an ordinary command brings it back; the orchestrator saw git move the key in a scratch repository.
- **Verdict:** layer 1: the grammar says what the run time does not do (M1). Layer 2: a guarantee is shown with a call production never makes (M3). Layer 3: no blocker, four majors.
- **Not read:** the sources of the git library in use (M4 rests on the sub-agent's reading of an older version), macOS. No build and no test was run; the assembly was searched for callers and not read.

## Majors

- **M1. A link is offered whatever its configuration clause says** (`GuardEvaluator`, `WorkflowEngine.linkOf`). Workflow DSL 01 says that the link is active "exactly when" every key has the value beside it, and Rule 3 judges reachability by that. The run time evaluates the expression alone. ADR `workflow-verify/056` admits it as a limit; no register row owes it. No unit uses the clause today.
- **M2. The commit of an interrupted remediation is lost when only kept leftovers remain** (`RemediationCommit.java:258`). The attempt commits and stops before its transition. The next one finds the leftover alone, gets no call and is sent to `settleLeftovers`, which takes no earlier commit and writes no row. The guide owes the recovered rows "with the hand-back".
- **M3. A probe that starts and dies keeps the role shut** (`StartFailureGuard.holds`, `SupervisionPass.java:403`). Only a refused launch reaches `startFailed`. The pass records `START_FAILURE` and does not tell the guard, so the probe counts as under way until a new enrolment, a changed configuration or a restart. The count itself is missing too (`PM-WATCH-DISP-81`), so a role that dies at every start is never held. The gap is older; new is the promise that a failed probe makes an owed close good.
- **M4. `git sparse-checkout set` in a worktree of a bare repository stops every worker again** (`GitWithheldFiles.worktreesOfBare`). Git moves `core.bare` into `config.worktree`; the code asks the repository's `config`, gets "not bare" and fails the listing, and three starts hold the role. It fails closed, so nothing leaks.

## Minors

1. At a scope of 1, two running sources that both wait for a follow-up count each other, and both wait until the wait expires. Older; a raised scope or a confirmed next plan frees them.
2. A rewritten history that puts a new secret before the accepted one gives it the accepted key; ADR 013 says it needs the accepted line to be gone.
3. The diagrams do not show the clause.
4. Pruning can turn an advisory of the template into a refusal of the version. Not shown with a real unit.
5. One owed task whose id is malformed fails every later start of the project (`WorkerSupervisor.closeRefused`).
6. The close of a refused start can hit a task a worker was started for meanwhile.
7. A worktree locked between the first removal and `discard` is restored; a directory whose `.git` is gone can still hold a secret.
8. Statements: `runtime-worker.adoc:453`, ADR `workflow-verify/037:26`, the Javadoc of `VerificationRule`, "512 combinations", the number of rules in `workflow-verify.adoc`.
9. A fault that replaces a started result loses the caller's id: the worker is supervised and wasted.

## Claims of the message found wrong

- "Every 'Done when' is met as written" holds for D8 at the guard alone (M3).
- "Before anything is touched, also for a lock placed after the listing" holds up to the first removal.
- The residue leaves out M1 and M2.
