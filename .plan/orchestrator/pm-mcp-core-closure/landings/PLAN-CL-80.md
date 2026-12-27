# Landing Analysis: PLAN-CL-80 — chat narrative

epic: pm-mcp-core-closure
workstream: WS-12
pr: #1274 (merged as 9e8148d17, 2026-12-26) and #1287 (merged as eb6aad3ed, 2026-12-27)

> Landing record for PLAN-CL-80, a `land-spec` run (sender `rb-cl-80-chat-narrative`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below. Read at `eb6aad3ed`.

## Corroborated against ground truth

- #1274: 77 files, 8 threads. #1287: 8 files, 3 threads. Both: checks green, every review thread resolved, Sonar 0 issues, 0 hotspots, quality gate OK. `total_tokens` is unknown (not a defect). Builds, coverage and failing runs are as the run states them.
- #1287 repairs a regression of the masking that #1274 had on `main` for eight hours; the repair does what it states.

## Deliverable Fidelity vs Spec

The run claims 8 of 8; the reading finds three met, five met in part.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 narrative lines and the notice turn | met | `ChatTranscriptStore.java:188-202`; closed catalogue of 28 keys |
| D2 `since_last_turn` and the history | partly: M3 | `SubjectHistory.java:57-59`; `NarrativeLines.java:262-275` |
| D3 lapse and restart of the queued revision | partly: M1 | `RevisionWindow.java:56-61` |
| D4 `lapsed`, `refused`, `conflict` | met for the states; the window behind `lapsed`: M1 | `PlanChatApply.java:237-276, 436` |
| D5 masking of a streamed reply | met for the reply; M4 outside the chat | `SecretRedactor.java:749`; `ChatReply` |
| D6 the rest of PLAN-CL-78 | partly: M5 | `owed-outside.adoc:1670`; `ActivityEventMapper.java:145` |
| D7 a chat's revision at its boundary | met except the transaction: M2 | `PlanChatApply.java:458-472` |
| D8 a chat's worker is bounded | met | `ChatWorkerBinding`, `WorkerRecycling`, `ChatWorkerBindingTest` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] majors placed, minors dispositioned (Follow-Ups, `closing-register.md`)
- [x] `epic.md`, charters, resume anchor and view

## Follow-Ups

- M1 to M5, minors 1, 2, 4 and 6 to 8: **PLAN-CL-114** (new, WS-12). Minors 3 and 5: `closing-register.md`.
- The assembly must not wire the feed of a chat's reply before PLAN-CL-114 D4, nor the held task's withdrawal before its D2.

## Three-Layer Analysis

- **Dispatch:** three read-only sub-agents: D1 to D4; D5, D6 and #1287; D7 and D8. The second one ran a transcription of the redactor in Python on made-up texts. The orchestrator re-read the code of every major. Nothing was reproduced by a run.
- **Verdict:** layer 1: Store Schemas 01 forbids what D7 (c) asked for, one transaction over plan and queue. Layer 2: the test of the history uses made-up lines and cannot fail for M3. Layer 3: no blocker, five majors.
- **Not read:** the assembly, the run ids, real timings in Java.

## Majors

- **M1. The window of a revision is open again after a hand-back or a return** (`RevisionWindow.java:56-61`). It excludes the state `finalize.hand-back` and a landing step that is `done`. After the hand-back the plan goes on through the post-run band with the landing step `failed`; a returned plan never enters that state. An accept there is queued, and its boundary re-enters execute on a plan whose worktree is removed. After a restart a lapsed revision is told `refused`.
- **M2. A held task cannot be withdrawn in the plan's transaction** (`PlanChatApply.java:458-472`, its port `DecisionWaitPort`, ADR `workflow-chat/005`). The queue is another store with its own lock. A failed plan commit leaves the worker without its hold; a stop behind the commit leaves the task held, and nothing withdraws it. It has no effect until the adapter exists.
- **M3. The history loses the pause** (`NarrativeLines.java:262-275`, `PlanActivityActs.java:265`). The lines `plan_pausing` and `plan_paused` are read from a status member that the start clears; the same holds for `replan_triggered` after a step-out. A pause and a start within one reply are never told.
- **M4. The masking swallows whole lines** (`SecretRedactor.java:749-765`, `JobLog.redacted`). A quoted value is masked up to the next closing quote over any number of lines, and `JobLog` masks a whole window before it splits it. An open quote behind a credential label in one event of a worker's output removes the events up to the next quote, uncounted; in a build log it removes the error lines. New with #1274.
- **M5. The uncut text of a reply cannot be fed as the owed row says** (`owed-outside.adoc:1670`, `ActivityEventMapper.java:145`). The only read of the stream masks the line first, which can break its JSON; the piece is then lost.

## Minors

1. `SinceLastTurn.java:30-32`: a notice between the composing and the start of a reply is hidden from the role. PLAN-CL-114 D3.
2. `NarrativeLines.java:374-384`: `row_failed` is dated before the outcome it waits for; lines of one instant. PLAN-CL-114 D3.
3. `NarrativeLines.java:479-481`: any lower-snake word passes as a reason code; no writer of an outside word was found.
4. `PhaseExitCompleteness.java:117-126`: the landing record lacks `work_performed`, so the recovery of a lesson claim stays undecided. PLAN-CL-114 D1.
5. `ReplanApply.java:656-667`: a chat revision that re-enters at the outline leaves the decision of a task open that the derivation removes later; `ChatWorkerBinding.causeOfNone` names `changed_paths` for a lost generation; the cost of `ChatReply.appendText` per piece.
6. `SecretRedactor.java:212-216`: a credential in quotes or back quotes behind `Bearer` stays readable, although `core-queue.adoc` claims it is masked. Older than this plan. PLAN-CL-114 D4.
7. `ChatWorkerBinding.turnsWithoutWorker` can name a turn whose task has closed; stale owed rows of PLAN-CL-77 to -79. PLAN-CL-114 D2, D4.
8. `ChatReplyMaskingTest.anEndInsideASecretKeepsNoPrefix[7]` fails by chance (about one run in 180). PLAN-CL-114 D4.

## Claims of the message found wrong

- "8 of 8 done": not for M1 to M5 above.
- "The one effect outside the transaction is the epic's record" (class comment): not for the held task (M2).
