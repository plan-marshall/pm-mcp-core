# Landing Analysis: PLAN-CL-129 — a text stalls no supervision

epic: pm-mcp-core-closure
workstream: WS-11
pr: #1394 (`2db5405a4`), merged on 2027-01-02

> Landing record for PLAN-CL-129, a runbook lane on opencode (message `-001` of `rb-cl-129-a-text-that-stalls-no-supervision`). The message is a lead; what the orchestrator re-read is said below. Read at `2db5405a4`.

## Corroborated against ground truth

- 78 files, +3907/−1115, merged by the queue from head `17300c798`. The build on Java 25 and 27, the integration tests, Sonar and Scorecard of the merge commit are green; the deploy of its snapshot still ran when this was read. No review thread is open. The seven findings in review bodies count as handled by the run's own ledger; the provider alone cannot show it.
- `total_tokens` and `plugin_version` are unknown (not a defect). Test totals, coverage and the failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 6 of 6. **The blocker of PLAN-CL-126 is gone:** the search that doubled with every masked place is deleted, and each pass takes its places from its own work. Two deliverables are met, four have a gap.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 masking in a time that grows with the text | partly (M4) | `SecretRedactor.redactTextParts`; `thousandCredentialLinesAreMaskedInLinearTime` |
| D2 a tool result is measured from its content | met up to 64 KiB (M5) | `ActivityEventMapper.resultSize`; `toolResultMeasuresContent` |
| D3 a drain ends whatever one participant does | partly (minors 1 and 2) | `RuntimeDrain`; `RuntimeDrainTest` |
| D4 an act on a draft that is gone is a conflict | partly (M1) | `DecompositionCommit` met, `ReviewCommit` not; their tests |
| D5 the identifier of an epic | partly (M2, M3) | `StartGate`, `PlanLocation`; `StartGateTest`, `PlanLocationTest` |
| D6 the stored proposed change, the registers | met | `ReviewDraft`, `review-draft.schema.json`; `everyQuestionTypeIsStoredThroughItsBody` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] findings placed (Follow-Ups, `closing-register.md`)

## Follow-Ups

- M2, M3 and minors 3 to 5: **PLAN-CL-130 D4**. M1, minors 1 and 6 and false statements 1 to 3: **D5**. M4 to M6 and false statements 4 to 6: **D6**.
- Other minors: `closing-register.md`.

## Three-Layer Analysis

- **Dispatch:** three read-only sub-agents: D1 with D2, D3 with D6, D4 with D5. The orchestrator re-read the lines of M1 to M6 and of the false statements 1, 2 and 6, and that the old search is gone; the minors are the sub-agents' reading. The masking was also compared with its old result by a port outside the build: 60,000 generated texts gave the same answer.
- **Verdict:** layer 1: false statements below. Layer 2: clauses of D1, D3, D4 and D5 are not met. Layer 3: no blocker, six majors. Nothing is masked less than before this plan.
- **Not read:** the adapters of plan-marshall-mcp, the output of a real harness. No build and no test was run.

## Findings

- **M1. A stale agreement to a review can still end in an exception.** The early check of `ReviewCommit.commit` (`requireStoredRevisionMatches`) now acts only while a draft is stored, and the promotions are checked before the draft is compared. An older agreement with a `promote` whose row or section has changed since is answered `review_not_ready` by an `IllegalStateException` and not `conflict`. Before this plan the early check also knew the last number issued. No test of a conflict has a `promote`. Nothing is written.
- **M2. One stray entry among the archived epics stops every start.** `EpicLedgerResolver.lookupArchivedDirectory` calls a plain file, a link or a directory without a header `Indeterminate`, whatever name it has, and the re-check then counts every new identifier as taken: no plan and no epic starts in that project, without an alternative and without the name of the entry. Before this plan no start read that directory.
- **M3. An epic that came with a clone is free.** Without the shared epic worktree `PlanLocation.locateEpicLedger` asks the machine store alone. The worktree is created at the first ledger write, and the re-check runs before it. `PM-WATCH-DISP-38` asks for `plan_id_taken` in just this case. Whether the assembly creates the worktree earlier is not known.
- **M4. A label at the start of a block whose value goes on in the next block is masked in part or not at all.** `done`, `password=hunter2`, `secretrest` as three blocks leaves `secretrest` readable: the joined view misses the label, the view with line ends ends the value too early. New texts only; the code before masked nothing there.
- **M5. A tool result whose line is longer than 64 KiB gives no entry.** `JsonDocument.parse` refuses it (`MAX_BYTES`), so the size, the failure flag and the look at changed files are lost for the largest results. The bound is old; the measuring of D2 now depends on it, and no text names it.
- **M6. Two lines of a reply are glued together before they are masked.** `ChatReply.text` and `textBlocks` continue the last piece without anything between, so a line `done` and a line `password=…` reach the operator's chat unmasked. Older than this plan, but the shipped profile of `claude` gives one text for each line, so this is the way that is taken. The journal is not touched.

## False statements

1. ADR `workflow-epic/011` (accepted) says that `propose` changes no draft and rejects storing the change, which ADR `core-store/187` and the code now do.
2. `RuntimeDrain` says that a participant that blocks holds up neither the drain nor the state; it holds up both (the first read, and `lifecycle`). ADR 035 says that a test covers the watcher.
3. ADR `runtime-question/009` and `AnswerBodyReader` say that every refusal names the pointer of the member; for an unknown or a repeated one it no longer does.
4. `workflow-chat.adoc`, ADR `core-profile/030`, `WorkerActivityPump.feedReply` and `ActivityEventMapper.wholeText` describe the reply as joined text; `wholeText` has no caller in production any more.
5. ADR `core-build/027` contradicts itself about the text the state of a key block is read from.
6. The register tells pm-mcp-clients to name `blocks`, `size` and `is_error` for `claude`. With `blocks` every pointer is read inside the element, so the pointers of the text and the two call ids have to change as well, or every text is lost. Harness Profiles 01 speaks as if the shipped profile did this already.
7. Phase Workflows 01 says that a staged row is checked when its plan starts, the Identifier Registry says when it is staged. `core-store.adoc` describes `locate` for plans alone.

## Tests that cannot fail

- "about twice" of the masking allows four times plus 5 ms; the split test only asks that the whole secret is gone; `throwingRunningCountsAsUnreadable` says "once" and asks for presence.
- `mismatchedCommittedMarkerIsRefused` passes without the comparison of the digest; the exhausted search passes with five attempts.
- Nothing proves that `ReviewProposals` keeps a waiting change.

## Minors

1. An announcement of a drain can still begin after a withdrawal was accepted: `pollRunning` does not ask for it.
2. A participant that never answers its first read stops the whole drain, as before.
3. The re-check lets an epic start without an identifier through.
4. An epic that stopped during its creation, with `identity.json` alone, counts as unreadable and not as adoptable.
5. A creation repeated after its ledger was written is refused and offered a second name.
6. A review of the watches stores a proposal `move_to_watches` that no accept can take.
7. A participant that throws is logged with its stack at every read, about once a second.
8. The mark of a deletion holds the last one only, so an earlier commit repeated after a later draft is a `conflict`.
9. Two refusals of `DecisionAnswerEndpoint` repeat the key of a branch as it was sent.
10. A refused first off-track report at the end drops the later ones of the same entry.
11. The commit of a review with a waiting change goes through and deletes it; no text says whether that is wanted.

## Claims of the message found wrong

- "All six met": see the table.
- It names a test `WorkerActivityPumpTest.replyMaskOfBlocksApartMasksTheLabel`, which does not exist; `ChatReplyTest.textBlocksMaskALabelAtTheBlockStart` proves the point.
