# WS-12: Chat

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-12-chat.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream builds the engine side of the operator's chat with the planning role, none of which exists at `820d9a5c` beyond the entry's transcript directory and a boolean `after_chat`. It owns the subject, the routing and the chat identity with the states as primitives; the transcript's places and the apply path per subject; the chat on a plan with its revision; the turns and the streamed reply; the chat worker, its context and the origin of what a chat changes; and the narrative that tells the chat what the subject did meanwhile. It closes when the six plans have landed and the packages `chat`, `chat-plan-revision`, `chat-reply-stream`, `chat-context` and `chat-narrative` carry what is built and what is owed to `plan-marshall-mcp` and `pm-mcp-clients`, by name.

## Scope

- In scope: `pm-workflow` (a new package `workflow.chat`, the chat primitives of `workflow.primitive`, the proposal window and apply of a plan), `pm-core` (the chat and turn records, `ChatId` and `TurnId`, the origin members of the existing records, the status member `queued_revision`), `pm-runtime` (the chat worker's binding), and the store-schema part that specifies the chat and turn records.
- Out of scope: the `.pmwf` unit text including `chat.pmwf` and the drift tests, the routes, events and `pm://` resources, the chat skill's content (all `plan-marshall-mcp`); the clients' views, the contract and the mock runtime (`pm-mcp-clients`); the decision engine and its records (PLAN-V2-23, PLAN-CL-32, PLAN-CL-33) and the start from clients (PLAN-CL-59), which this workstream uses and does not change except for the origin member of PLAN-CL-79.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-75-chat-engine | staged | The closed set of chat subjects with routing and disabled-with-reason, `chat_id` and `turn_id`, the chat record (in a new store-schemas part with the next free number), the primitives `chat.open`, `chat.route`, `chat.apply`, `chat.end`, and the unit contract (called or hosted); depends on PLAN-CL-40. |
| PLAN-CL-76-chat-subjects-and-transcripts | staged | The transcript's location and lifecycle per subject, the apply for an epic, a draft and an item, chat inside a decision, chat while starting with the transcript's end first, and ended work; depends on PLAN-CL-75, -59, -24, -33, -10 and -82. |
| PLAN-CL-77-chat-plan-revision | staged | The proposal window (a new proposal replaces the open one, G6), the apply of an accepted revision at the next task boundary, the chat inside a plan's decision, the change of intent; writes the minimal `queued_revision`; depends on PLAN-CL-75, -43 and -78. |
| PLAN-CL-78-chat-reply-stream | staged | The turn record and its pages, the operator's message as its own turn, the streamed and masked reply, stop and a failed reply, writing on while a proposal is open; depends on PLAN-CL-75. |
| PLAN-CL-79-chat-context | staged | The chat worker, the `read_only` class, the pushed core and the context summary, the act named and never performed, the origin of every change a chat leads to (D5 changes `after_chat` to `chat_id`+`turn_id`, G7); depends on PLAN-CL-78, -77 and -11. |
| PLAN-CL-80-chat-narrative | staged | The `chat.line.*` catalogue and the notice turn, `since_last_turn`, the queued revision's behaviour, and `lapsed`, `refused` and `conflict`; depends on PLAN-CL-79 and -43. |

## Sequencing and Surface Notes

- The chain is CL-75 first (it needs PLAN-CL-40 of WS-07), then CL-78 and CL-76, then CL-77 (after CL-78), then CL-79 (after CL-78, CL-77 and CL-11), then CL-80 (after CL-79 and CL-43). The declared dependencies are CL-76 on CL-75, CL-59, CL-24, CL-33, CL-10 and CL-82, CL-77 on CL-75, CL-43 and CL-78, CL-78 on CL-75, CL-79 on CL-78, CL-77 and CL-11, CL-80 on CL-79 and CL-43.
- The turn record is PLAN-CL-78's; PLAN-CL-77 depends on it (declared edge). PLAN-CL-76's transcript lifecycle builds against the port of PLAN-CL-75. The proposal window follows PLAN-CL-78 D4's reading: a new proposal replaces the open one; PLAN-CL-77 D1 is aligned and the outline verifies against State Catalogue `chat.read-back` (G6).
- The status member `queued_revision` is first needed by PLAN-CL-77's apply and fully specified in the package `chat-narrative` (PLAN-CL-80, T5): PLAN-CL-77 writes the minimal member, PLAN-CL-80 extends it; they edit `WorkflowStatusCodec` and `status.schema.json` in turn.
- PLAN-CL-75 and PLAN-CL-78 both add records in `core.store` beside each other (`ChatRecord`, `ChatTurn`) and the store-schema part for them; PLAN-CL-75 writes the part and PLAN-CL-78 extends it.
- PLAN-CL-79 deliverable 5 changes `QuestionRecord.Answer.afterChat` and `decision-record.schema.json` (from the shipped boolean PLAN-CL-32 writes to `chat_id`+`turn_id`, G7), which the landed PLAN-V2-23 (#850) edited and PLAN-CL-32 and PLAN-CL-33 also edit; it re-reads them at the head of `main` and merges the base branch. It changes the drafts and the register item of PLAN-CL-05, -06, -10 and -11, hence its edge to PLAN-CL-11.
- PLAN-CL-76 deliverable 4 builds on the entry store (`PendingEntryStore`, `PendingEntryCreation`), shared with PLAN-CL-59; the copy at creation is built, the end-first rule is not.
- The package `re-planning` T5 (the apply of a revision from a chat) is not in PLAN-CL-43 and is carried by PLAN-CL-77.
- The chat records and turns have no store-schema specification at `820d9a5c`; PLAN-CL-75 writes a new store-schemas part with the next free number, and PLAN-CL-78 and PLAN-CL-80 extend it (delegated decision of 2026-12-10; no question open).
