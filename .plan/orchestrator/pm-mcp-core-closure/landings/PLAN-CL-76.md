# Landing Analysis: PLAN-CL-76 — The chat's subjects: where the transcript lives, and what a chat may change

epic: pm-mcp-core-closure
workstream: WS-12
pr: #1224 (merged by the merge queue as 752fcac1e, 2026-12-25)

> Landing record for PLAN-CL-76, a `land-spec` run (sender `rb-cl-76-chat-subjects-and-transcripts`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- Merged; the merge-group run 51785674080 ended with success. The review gate, read again at 13:36 UTC, answers `all_handled` with no open thread. It counts 0 findings in review bodies where the run counts 19 by hand and says so; that difference is one of counting and is not re-verified.
- The public Sonar read of the pull request answers 0 open issues. `total_tokens` is unknown (not a defect). The builds, the coverage and the failing runs are as the run states them, not re-read.

## Deliverable Fidelity vs Spec

The run claims 5 of 8 as written and names the other three. The operator answered "merge as it is" before the merge.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 transcript kept with its subject | partly | `ChatTranscriptLocation`, `ChatRecordStore`; the rule "no transcript is readable through a source or a task input" rests on two tests that cannot fail (M1, M2) |
| D2 an epic's rows, the draft, a register item | met | `EpicChatApply`, `EpicChatApplyPath`; check and write under one epic lock |
| D3 chat inside a decision | met | `DecisionChat` records no answer; it only closes the record |
| D4 chat while starting | partly, accepted | the end-first step is called at `start.create` and at the abandonment; nothing calls it at `start-epic.create` (no such sequence here) or at a release (PLAN-CL-13) |
| D5 ended work | met, engine side | `EndedWorkFollowUp`; a repeated apply answers the pending start; the archive is not touched |
| D6 the hosted chat | partly, accepted | `HostedChats` removed; a second open answers the open chat |
| D7 entry scope, unforced close | met | `ChatRecordStore`, `ChatRecord.ScopeType.ENTRY` |
| D8 reading tools only | (f) partly, accepted; rest met | `ChatWorkerBinding` refuses the turn; its reason comes from the assembly |

No file of the diff is left unexplained.

## Three-Layer Analysis

- **Dispatch:** one read-only sub-agent. The orchestrator re-read the lines behind the three majors, the three false claims and the four minors. Nothing is reproduced by a run.
- **Verdict:** layer 1: one false sentence of the specification. Layer 2: two tests that cannot fail. Layer 3: no blocker, one major that is older than this plan.
- **Not read:** most bodies of the new workflow tests (`EpicChatApplyPathTest`, `StartChatTest`, `DecisionChatTest`, `CreateScopeChatEndTest` and others), `ChatCore` and the core readers in part, and whether `pm://chat/.../turns` reaches the chat's own worker alone.

## Majors

- **M1. A test of the transcript's place cannot fail** (`ChatTranscriptLocationTest.java:168`, `noLocationIsReadableAsASource`). The transcript is built from the test's own expected text; no class that decides the place is called, and two parameters are unused.
- **M2. The test of the task input cannot fail for what it claims** (`ChatTranscriptInputTest.java:46`). The store and the checkout are sibling directories the test chose, so the path between them always leaves the checkout. No defect of the production code was found behind M1 and M2.
- **M3. A harness without resource tools is offered a chat** (`ChatRouting.java:64-97`). State Catalogue § The Chat Worker (`state-catalogue.adoc:101`) says such a configuration does not qualify and _chat_ is offered disabled with that reason. The routing never asks, and `ProfileValidator.java:697` accepts an empty list. The chat's worker would be primed with URIs it cannot read. No deliverable asked for the rule, and none of the four closed reasons fits it. Whether a shipped profile has an empty list is not shown here.

## False claims

1. `DecisionScopes.java:168` lists three disabled reasons; the record also carries `tool_set_advisory`.
2. `ChatRecordStore.java:346` (`closeChat`) promises an exception for a chat closed in another state; the retry of an unforced close answers that close, and a test holds it so.
3. `state-catalogue/09-bootstrap-and-lessons.adoc:119` says an abandoned entry's sources and transcript go in the transaction. `EntryAbandonment.java:122` discards the directory after the commit; a crash between the two is cleaned by `PendingEntryRecordsSweep`.

## Minors

1. A new chat over a decision's record that moved with its entry replaces the file outside a transaction (`ChatRecordStore.java:294`), while the move wrote it through `ScopeTransaction.create` (`PendingEntryCreation.java:572`). The digest would no longer match and the next start would report `store_tampered`. It needs a decision of the start that is still open after the creation; whether that can happen is not shown. PLAN-CL-108 D3.
2. The rows of one epic change are written one by one (`EpicChatApply.java:237`); a failure in the middle leaves a part of a checked change and escapes `EpicChatApplyPath` as an exception. The ledger has no journal by ADR `core-store/095`, and a repeated apply converges. Accepted in `closing-register.md`.
3. `noLessonIsOffered` (`EndedWorkFollowUpTest.java:461`) asserts a constant no production code reads. PLAN-CL-108 D2.
4. The lock map of the chat record store is never emptied: one lock per record path, no effect. Accepted in `closing-register.md`.

The union of the reading tools over all harnesses, which the run names, lets no writing tool through.

## Claims of the message found wrong

- None of substance. The four findings it lists outside the plan are real, with the weight given above.

## Metrics and Anomalies

- Harness `claude`, models `claude-fable-5-2` and `claude-opus-5-6`, plugin 0.1.2311. 95 files. Two commits no reviewer saw (`bdb80d1d1`, `218ffe59a`), named by the run. One CI run was cancelled after 41 minutes and run again.

## Reconciliation Actions

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `PLAN-CL-13` D3: the port of the chat's end exists and is called, not declared
- [x] `epic.md`, `closing-register.md`, resume anchor and view

## Follow-Ups

- M1 to M3, the false claims and minors 1 and 3: **PLAN-CL-108**, the new shared leftover plan.
- The end of an entry's chat at a release: PLAN-CL-13 D3. The end at `start-epic.create`: the package `start-from-clients`, still open. The wiring: registered in `owed-outside.adoc`.
