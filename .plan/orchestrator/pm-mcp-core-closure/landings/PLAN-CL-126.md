# Landing Analysis: PLAN-CL-126 — what the clients wait for, and a text that grows

epic: pm-mcp-core-closure
workstream: WS-11
pr: #1377 (`8651bbdae`), merged on 2027-01-01

> Landing record for PLAN-CL-126, a runbook lane on opencode (message `-001` of `rb-cl-126-what-the-clients-wait-for-and-a-text-that-grows`). The message is a lead; what the orchestrator re-read is said below. Read at `4d3f4aab5`.

## Corroborated against ground truth

- 75 files, +4656/−277, merged by the queue from head `22ebf5e3d`. Every check run of the merge commit on `main` that ran is green (build on Java 25 and 27, integration tests, Sonar, Scorecard). No review thread is open. The two findings in review bodies count as handled by the run's own ledger; the provider alone cannot show it.
- `total_tokens` and `plugin_version` are unknown (not a defect). Test totals, coverage and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 5 of 5. Two are met, three have a gap.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 a growing text takes nothing back | met | `SecretRedactor.java:682-748`; `SecretRedactorTest` (both fixed texts, 20,000 texts per start); `BuildLogBoundsTest` |
| D2 one line gives several activities | partly (B1, M1, M2) | `ActivityEventMapper`, `WorkerActivityPump`; their tests |
| D3 the body of an answer has names | partly (minor 1) | `AnswerBodyReader`, `answer-body` schema; `AnswerBodyReaderTest` |
| D4 what a drain waits for, where a piece belongs | partly (M3, M4) | `RuntimeDrain`, `RuntimeLifecycle`, `ChatReply`; their tests |
| D5 the registers | partly (false statement 1) | `owed-outside.adoc` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] findings placed (Follow-Ups, `closing-register.md`)

## Follow-Ups

- B1, M1 and minor 4: **PLAN-CL-129 D1**. M2: **D2**. M3 and M4: **D3**. False statement 1 and minor 1: **D6**. False statements 2 and 3: D1.
- Other minors: `closing-register.md`.

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents: D1 with D2, D3 to D5. The orchestrator re-read the lines of B1, M1 to M4 and false statement 1, counted the calls of the search of B1 with a small program of the same rule, and read the shipped profiles of pm-mcp-clients for M2; the minors are the sub-agents' reading.
- **Verdict:** layer 1: three false statements. Layer 2: clauses of D2, D3 and D4 are not met. Layer 3: one blocker, four majors. B1 runs today in every worker.
- **Not read:** the adapters of plan-marshall-mcp, the output of a real harness. No build and no test was run.

## Findings

- **B1 (blocker). Masking a worker's text can take for ever.** `SecretRedactor.redactTextParts` works out the masked places by comparing the text before with the text after (`alignRedacted`, `:1103-1137`), and after its first solution goes on to prove that there is no second. With n lines `password=…` it tries every subset: 512 calls for 10 lines, 131,072 for 18, about 5·10^8 for 30. `ActivityEventMapper.java:206` and `:220` call it for every text, also where the profile names no `blocks`. It runs inside `WorkerActivityPump.pump` and `SupervisionPass.advanceAll`, both synchronized, so the supervision of every worker stops. No clause asked for this method, and no test has more than two masked places.
- **M1. A secret over several lines masks the whole text.** The line ends of a masked key block stay, so the text behind it is not found in the original, and `maskAllParts` masks everything (`:1063-1068`), in all blocks of the line. The same for a text that holds `[redacted]` itself. Nothing leaks, but the words of the worker are gone, and a profile without `blocks` no longer gives what it gave before.
- **M2. A tool result of a real harness gives no entry.** `toolResult` needs a whole number at the pointer `size` (`ActivityEventMapper.java:437`). A `tool_result` of `claude` has its content and no size; the shipped profile points at `/size`. The test of "a user line gives two results" has an invented field.
- **M3. A participant whose `running()` throws ends the drain.** `runningSnapshot` (`RuntimeDrain.java:320`) calls it without the guard of `call`, the first time before any `stopAdmitting` (`:635`): no participant is stopped, and the lock of the runtime is given free while jobs and workers still run. The three participants of this repository do not throw; those of the assembly are not known. New with this plan.
- **M4. The listener is called under the lock of the drain** (`:352-380`). One that blocks holds up the change to `stopping`, a withdrawal and the status, so the timeout bounds nothing.

## False statements

1. The row of `review.pmwf` in `owed-outside.adoc` takes `read_back` from `ReviewDraft.ProposedChange`; that is a passing value, and the store has no member for it, while Local API 02 promises it from `review.json`.
2. The Javadoc of `ActivityEventMapper.map` and `redactTextParts` says that what follows a key block stays (M1); `runtime-worker.adoc:1286` names `redactKeyBlockContinuation`, which no production code calls any more.
3. The Javadoc of `WorkerActivityPump.finish` and a comment in `SupervisionPass.completeEnd` say that a pending off-track report is made again; the pump is removed and the report is lost, as before this plan.

## Minors

1. No test sends a body through `DecisionAnswerEndpoint`; the refusals are not all tested for the operator's words, and a member name the client made up stands in the pointer and the message.
2. The schema of the answer body has no `uniqueItems` for `branch_keys`, which the reader asks for.
3. `scope` has another form for each kind of running item, which the specification does not tell the clients.
4. `wholeText` joins the blocks without anything between them, so `done` and `password=…` reach the reply as one word that is not masked.
5. The seeds of `BuildLogBoundsTest` are 1,000 draws of one seed.
6. Lone surrogates in an answer are accepted.
7. ADR `runtime-start/039` says that the status and the listener use one reading; each makes its own.
8. `OffTrackReportFailure` and the changed end of a supervision pass stand in no clause; the review of the pull request led to them.

## Claims of the message found wrong

- "All five deliverables are met": see the table.
- The review round named the "listener call inside monitor" as fixed; it still is inside.
