# WS-02: Epic Ledger Records

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-02-epic-ledger-records.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream finishes the records of the epic ledger in `pm-core`'s `core.store`, so that every consumer plan of the epic surface adopts one record per file. The header half is built and merged; this workstream builds the queue row with its store, the inbox and the plan mailbox with their fold, and the findings and watches registers, each with its strict codec, its writer under the epic lock and its schema parity test. It is closed when the package `epic-ledger-records` is done and its file deleted, and every record the schema files describe has a type, a codec and a store.

## Scope

- In scope: `EpicQueueRow`, its codec and `EpicQueueStore`; `MessageEvent`, `MessageLog`, `EpicInbox`, `PlanMailbox` and the allocation of ids; `EpicRegisterItem` and `EpicRegisterStore`; their generators, parity tests, guide section, ADRs, condensed specification sections and Traceability lines; the status-vocabulary decision of the queue row.
- Out of scope: any consumer of the records (transitions, admission, `coordinate`, `epic.analyze-landing`, the claim by a task); the plan mailbox's outbox link, `landings.jsonl` and the kept landing envelope, the shared epic worktree with its resolution seam, the epic landing, `resume_anchor.md` and `spec.md`, the project's `epic` values (no plan of this epic's register owns these; PLAN-CL-06 names them for the orchestrator).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-05-epic-queue-row-record-store | staged | The queue row record, codec, store over `AtomicStoreFile` and the schema parity test, with the status cut if the operator confirms it |
| PLAN-CL-06-epic-inbox-and-registers | staged | The message event, the inbox and the mailbox with their fold, the register item and its store; closes the package |
| PLAN-CL-81-epic-landing-linkage-and-mailbox-seams | staged | The landing envelope schema, the landing store and kept envelope, the epic linkage and two-root enumeration, the mailbox delivery and outbox link with the hidden-character table, the resume anchor |

## Sequencing and Surface Notes

- PLAN-CL-06 depends on PLAN-CL-05: both extend the same guide section of `core-store.adoc`, the same `store-schemas/04` file, `doc/Traceability.adoc`, `CoreGenerators` and the package file. They are code-disjoint, so the dependency orders the shared documents, not the classes; PLAN-CL-06 rebases on the ADR numbers PLAN-CL-05 takes.
- PLAN-CL-05 owns one decision the operator must confirm before the outline writes: the status cut of 2026-10-29 (five unwritten statuses leave the 16-value enum), which also touches `model-work/08` and the package `epic-resource-and-release`.
- The consumer plans of the epic surface (PLAN-CL-07, PLAN-CL-08, PLAN-CL-10 and following) read `EpicQueueRow`, `EpicQueueStore` and the log types; they wait on this workstream. PLAN-CL-08 re-adds `regrounded_at_sha`, `reground_verdict` and `overlap_found` to the row and will change `RemovedSchemaMembersTest`.
- This workstream shares no file with WS-01.
