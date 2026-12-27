# Landing Analysis: PLAN-CL-114 — leftovers of the chat narrative landing

epic: pm-mcp-core-closure
workstream: WS-12
pr: #1301 (merged as 6d9143beb, 2026-12-27)

> Landing record for PLAN-CL-114, a `land-spec` run (sender `rb-cl-114-leftovers-of-the-chat-narrative-landing`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below. Read at `6d9143beb`.

## Corroborated against ground truth

- #1301: 65 files, +2729/−371, 5 threads: checks green, every review thread resolved, the builds of the merge group green. `total_tokens` is unknown (not a defect). Coverage, the open Sonar findings and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 4 of 4. D4 is met; D1, D2 and D3 are met with a gap each.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 the window of a revision stays closed | partly: a plan returned at its adoption keeps the window open (M3), and so does one that rests before its hand-back (minor 1) | `RevisionWindow.contains`, `.left`; `WorkflowEngine.enter`, `takeForce`; ADR `core-store/175` |
| D2 a held task is withdrawn after the commit | met for `awaiting_answer` and for a stop of the process; M1 and M2 beside it | `PlanChatApply.settleWait`; `TaskProtocol.withdrawForRevision`, `.withdrawRevised` |
| D3 the history tells the lines the chat told | met in code; the guide promises more than it holds (minor 3) | `NarrativeLines.java:272-292, 327-354, 415-421`; `SubjectHistory` |
| D4 the masking hides values and never lines | met; one masking that worked is lost (M4) | `WorkerActivityPump.java:566-666`; `JobLog.readRawLines`; `SecretRedactor.appendMasked` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] majors placed, minors dispositioned (Follow-Ups, `closing-register.md`)
- [x] `epic.md`, charters, resume anchor and view

## Follow-Ups

- M1 and M2: **PLAN-CL-116 D5**. M3 and minors 1, 2 and 4: **PLAN-CL-116 D6**. M4 and minors 5 to 7: **PLAN-CL-116 D7**. Minor 3: **PLAN-CL-116 D3**.
- Minors 8 to 10: `closing-register.md`.

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents: D1 and D2; D3 and D4. The orchestrator re-read the code of all four majors and of minors 1, 3 and 5. M3 and M4 were reported as minors and raised here: M3 because the spec asks for the returned plan by name, M4 because a key that was masked before can reach the journal.
- **Verdict:** layer 1: a suspended task was in no sentence of the spec (M1). Layer 2: D1(b) is not reached for one way out (M3). Layer 3: no blocker, four majors. No shipped role holds or suspends today and the assembly calls none of the withdrawal acts, so M1 to M3 are without effect yet; M4 acts as soon as the pump runs.
- **Not read:** the assembly beyond a search for the callers, the real output of a harness, Traceability beyond its diff. No build and no test was run.

## Majors

- **M1. A suspended asker keeps the envelope the revision made stale** (`TaskProtocol.holds`, `PlanChatApply.java:485`). A hold that passes its limit becomes `suspended` (Model Work 06, _Order_). The live withdrawal and the recovery ask for `awaiting_answer` alone. The answer then resumes the old session on the old envelope, and no check of a resume looks at the plan. The Javadoc says that no task waits in such an envelope. Phase Workflows 08 names the held form only.
- **M2. A withdrawal that fails while the daemon lives is made good at its next start only** (`PlanChatApply.java:397-401`). The commit stands, the queue's write fails and is logged. The operator answers, the task acknowledges and works on the old envelope, and a later recovery passes over it. `withdrawForRevision` answers an unreadable record and nothing to do alike, and the withdrawal runs last among the actions after the commit, so a failure of an earlier one that is no I/O failure skips it.
- **M3. A plan returned at its adoption can still take a revision** (`InstanceComposition.serverEventAt(String)`, `WorkflowEngine.composeAtEntry`). `finalize.adopt-pr` with `pr_not_open` goes to `finalize.next-step`, whose transaction composes the returned version (State Catalogue 04). The port is asked by the state entered alone, and every plan enters that state, so nobody can tell the return: no such version takes force and `post_run_only` stays unset. The class comment, ADR 042 and the owed row name the return as covered.
- **M4. A private key that spans two reads of a worker's log can reach the journal** (`WorkerActivityPump.java:566-572`). The mark that a key block is open is cleared with every read. Before, a read that began inside the log masked everything up to the `END` line. Now the text behind the boundary holds no marker, and its key lines are written as they are. `runtime-job.adoc` says that a key stands in a value whole or not at all. The shipped mappings give whole messages, so it needs a harness that splits one.

## Minors

1. A plan that pauses `after_phase` and leaves execute for the hand-back rests at the call of the hand-back while its phase is still `phase-5-execute`: the window is open there, although the only way on is the hand-back.
2. State Catalogue 18 lets `finalize.land-files` (`not_applicable`) and `finalize.land-main` (`local_only`) complete their step on the way into `finalize.hand-back`; Rule 9 records such a step `failed` and allows no `completes` there. The run named the first.
3. `workflow-chat.adoc` says that of two lines of one instant neither is lost. A line the caller keeps after the commit (`plan_paused`, `replan_triggered`) can be younger in the store than a line with a later instant, so a reader between the two never gets it; a stop between the commit and the keeping loses it.
4. The class comment of `RevisionWindow`, ADR 042 and the guide say that a verified unit never completes a step on a transition into `finalize.hand-back`; Rule 9 ends a firing at `finalize.merge-gate`, and behind it one can. The owed row looks the held task up by the plan task in `active_tasks`, whose key for an envelope is the envelope.
5. A bare carriage return at the edge of a masked key block meets the line feed behind it, and two line ends become one; `textOfAnyPartsKeepsItsLineEnds` compares the characters and not the number of lines, so it cannot see it.
6. The closing quote of the literal `"Bearer "` counts as the opener of a credential, so `"Bearer "+getToken()` loses its expression; ADR 009 says that such a quote is none.
7. The class comment of `JobLog` says that nothing leaves the pump unmasked; the whole text of a reply does, by contract.
8. A sink that throws on every text lets the pump advance one line per pass, and the signals behind it wait.
9. `ReplyFeed.replyOf` is asked without the attempt, so the tail of a lost generation could join the reply of the next one.
10. The pump calls the reply under its monitor and the reply calls its stop port under its own; no owed row forbids an adapter that comes back to the pump.

## Claims of the message found wrong

- H2 "confirmed" holds for a held task and not for a suspended one.
- The residue of the key block is named, but not that the read before masked it.
