# WS-02: Epic Ledger Records

epic: pm-mcp-core-closure

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-02-epic-ledger-records.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream finishes the records of the epic ledger in `pm-core`'s `core.store`, so that every consumer plan of the epic surface adopts one record per file. The header half is built and merged; this workstream builds the queue row with its store, the inbox and the plan mailbox with their fold, the findings and watches registers, and the seams of the package's "Left out" paragraph that stay in `core.store` (the landing envelope and store, the epic linkage, the mailbox delivery and outbox link, the resume anchor), each with its strict codec, its writer under the epic lock and its schema parity test. It is closed when every record the schema files describe has a type, a codec and a store, and the package `epic-ledger-records` is done and its file deleted (the flip is the later of PLAN-CL-81 and PLAN-CL-84, WS-03).

## Scope

- In scope: `EpicQueueRow` with the new stored `position`, its codec and `EpicQueueStore`; `EpicHeaderStore.update(...)`; `MessageEvent`, `MessageLog`, `EpicInbox`, `PlanMailbox` and the allocation of ids; `EpicRegisterItem` and `EpicRegisterStore`; the landing envelope schema, `landings.jsonl` and the kept envelope, the epic linkage and two-root enumeration, the mailbox delivery and plan-scope outbox link with the one hidden-character table (`core/text/`), and `resume_anchor.md` (PLAN-CL-81); their generators, parity tests, guide section, ADRs, condensed specification sections and Traceability lines.
- Out of scope: any consumer of the records (transitions, admission, `coordinate`, `epic.analyze-landing`, the claim by a task); the shared epic worktree with its resolution seam and the epic landing (PLAN-CL-84, WS-03); `spec.md` (PLAN-CL-10); the project's `epic` values (PLAN-CL-08); unit text, routes and wiring (owed outside).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-CL-05-epic-queue-row-record-store | staged | The queue row record (with the new stored `position`), codec, store over `AtomicStoreFile` (absent-check under the epic lock) and the schema parity test; `EpicHeaderStore.update`; no status cut (reported unlocated) |
| PLAN-CL-06-epic-inbox-and-registers | staged | The message event, the inbox and the mailbox with their fold, the register item (no `task` member; optional drop reason; `rules` bound 512) and its store; depends on PLAN-CL-05; neither flips the package row nor deletes the file |
| PLAN-CL-81-epic-landing-linkage-and-mailbox-seams | staged | The landing envelope schema, the landing store and kept envelope, the epic linkage and two-root enumeration, the mailbox delivery and outbox link with the hidden-character table, the resume anchor; depends on PLAN-CL-05 and PLAN-CL-06 |

## Sequencing and Surface Notes

- PLAN-CL-06 depends on PLAN-CL-05: both extend the same guide section of `core-store.adoc`, the same `store-schemas/04` file, `doc/Traceability.adoc`, `CoreGenerators` and the package file. They are code-disjoint, so the dependency orders the shared documents, not the classes; PLAN-CL-06 rebases on the ADR numbers PLAN-CL-05 takes.
- PLAN-CL-05's open points are settled (decisions of 2026-12-10 and 2026-12-11): no status is cut (the cut of 2026-10-29 is reported as unlocated, the 16 statuses with `parked` and `split` stay); the admission order is a stored `position` that PLAN-CL-05 adds to `queue-row.schema.json`, PLAN-CL-08 admits by and PLAN-CL-10 writes.
- PLAN-CL-81 depends on PLAN-CL-05 and PLAN-CL-06; it shares `workflow-epic.adoc`, `core-store.adoc`, `doc/Traceability.adoc` and `doc/plans/epic-ledger-records.adoc` with PLAN-CL-84 (WS-03). The `epic-ledger-records` row flip and the file deletion are the later of the two plans'.
- The consumer plans of the epic surface (PLAN-CL-07, PLAN-CL-08, PLAN-CL-10 and following) read `EpicQueueRow`, `EpicQueueStore` and the log types; they wait on this workstream. PLAN-CL-08 does not re-add `regrounded_at_sha`, `reground_verdict` or `overlap_found` (closed, nothing built); `RemovedSchemaMembersTest` stays as it is.
- This workstream shares no file with WS-01.
