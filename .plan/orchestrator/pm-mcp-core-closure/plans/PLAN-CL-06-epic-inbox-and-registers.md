# PLAN-CL-06: The epic inbox, the plan mailbox and the findings and watches registers

epic: pm-mcp-core-closure
workstream: WS-02-epic-ledger-records
lane: runbook
package: epic-ledger-records (tasks 2 and 3, the inbox with the mailbox and the registers)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-06-epic-inbox-and-registers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R18, R19, R20. (R10: each schema file, record, codec and parity test change in one pull request; R11: ADR numbers are renumbered against `origin/main`; R12: a torn-tail repair is already logged by the shared append path, a new record only where the outline finds one owed; R13: format version 1; R14: both stores are durable files; R20: read `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` first and say so.)

## Objective

The epic ledger holds, beside the header and the queue rows of PLAN-CL-05, two append-only logs: the inbox `inbox.jsonl` of an epic and the mailbox `mcp/mailbox.jsonl` of a plan, which share one message-event record model, and the register `register.jsonl` of findings and watches. Nothing reads or writes them yet. This plan builds both on the shared append path `JsonlStoreFile` and the pattern the header half set (ADR `core-store/094` to `096`): the records, their strict codecs, the fold of a message's events, the store-assigned identities, the writers under the epic lock, and the schema parity tests. It builds no consumer: nothing here decides a message, claims one for a task or maps an outcome.

## Provenance

- Old `PLAN-V2-07 D1` (the message event record and codec) — deliverable 1.
- Old `PLAN-V2-07 D2` (the inbox and the mailbox: the fold, the store-assigned id, the writers) — deliverable 2.
- Old `PLAN-V2-07 D3` (the register item record and codec) — deliverable 3.
- Old `PLAN-V2-07 D4` (the register store) — deliverable 4.
- Old `PLAN-V2-07 D5` (the parity tests and the specification gaps) — folded: the parity test of each record is part of deliverables 1 and 3, and the three gaps of the register block of `store-schemas/04` (the task that opened an item, the drop reason, the `rules` length) are closed in deliverable 3 as decided (G10 and the delegated decision of 2026-12-11).
- Old `PLAN-V2-07 D6` (documentation and bookkeeping) — folded into deliverables 1 to 4 (R06); the end-of-package statements are deliverable 4.
- Old carry Wa26 (the epic key and the mailbox leaf lock): carried in deliverable 2 as a confirmation with a test; settled by ADR `core-store/068` (Claim Labels).
- Package `epic-ledger-records` tasks 2 and 3; task 1 is PLAN-CL-05.
- Owed outside: none. The items the package file lists as left out (the plan mailbox's outbox link, `landings.jsonl` and the kept landing envelope, the epic ledger resolution seam and the shared epic worktree, the epic landing, `resume_anchor.md` and `spec.md`) are owned in this epic by PLAN-CL-81 and PLAN-CL-84; this plan builds none of them.

## Deliverables

1. **The message event record and codec (tests first, R10).** `MessageEvent` (`core.store`, `@Builder`) holds every member of `message-event.schema.json` in the schema's order: `format_version` (1), `event` (`message`, `claimed`, `processed`, `consumed`, `annotation`), `message_id` (`^msg-[0-9]{4,}$`), `at`, and the optional `sender` (`scope` plan or epic, `id` a plan or epic id), `kind` (the 15 values of the file), `summary` (1 to 200), `body` (to 16384), `payload` (an object), `by`, `outcome`, `note` (to 2000). `MessageEventCodec` follows `EpicHeaderCodec`: public `MEMBERS` and `REQUIRED` in schema order, strict reading through `StrictJson` (an unknown or duplicate member, a value out of its bound, a malformed instant, refused with the member named), a writer in schema order that omits an unset optional member. The members that belong to one event only (`sender`, `kind`, `summary`, `body`, `payload` to `message`; `outcome` to `processed`; `note` to `annotation`; `by` to the other four) are held by the record's constructor, so a `claimed` event with a `kind` is refused. `MessageEventSchemaParityTest` reads the schema through `SchemaResource` and `SchemaValidation` (ADR `doc/adr/016`) and holds members, required members, enumerations (the 15 kinds, the five events), patterns and bounds to the file; every document the codec writes validates. The guide section of `core-store.adoc` is extended with the record.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The inbox and the mailbox: the fold and the append (tests first, R10).** `MessageLog` is the one append-and-fold type of both: it appends through `JsonlStoreFile` (a torn tail is repaired first; a malformed complete line stays in place and is reported with its line number while the other lines stay readable), allocates `message_id` as the next number above the highest ever written, ids of lines it cannot parse included, and never takes one from a caller (`EpicLedgerIds` holds the allocation for this log and for the register of deliverable 4). The fold answers the states of the specification: inbox `pending`, `claimed`, `processed`; mailbox `unconsumed`, `consumed` or `unknown` when a referencing line is unreadable; the empty states `no_file`, `empty_file`, `all_processed` and `unreadable` (with the failing line) are distinct and never read as each other. An event of `claimed`, `processed`, `consumed` or `annotation` for an unknown message or for one whose fold is terminal is refused, with the one narrowest reading of the operator's decision of 2026-10-29: refused for a terminal message, allowed for a `processed` one (a correction is an annotation), the tension recorded in the ADR. `EpicInbox` appends under the epic lock (`LockKey.epic`); `PlanMailbox` takes the epic lock and then the mailbox leaf lock (`LockKey.mailbox`) for an epic's append, and the leaf lock alone for the plan's `consumed` event. Carry Wa26: a test that the epic lock and the mailbox leaf lock are distinct files, and that an append and a repair on the mailbox do not release the lock held on its sidecar, with ADR `core-store/068` cited; this is the guard of `PM-WATCH-DISP-26` ("The plan mailbox has its own leaf lock", `model-work.adoc:815`). The read of both is lock-free (`snapshot()`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The register item record and codec (tests first, R10).** `EpicRegisterItem` (`@Builder`) holds every member of `register-item.schema.json` in the schema's order: `format_version`, `item_id` (`^EI-[0-9]+$`), `register` (findings, watches), `statement` (1 to 2000), `rules` (each 1 to 400), `origin` (`kind` landing, message or observation; `ref` nullable), `state` (open, kept, dropped, promoted), `trigger` (nullable; `kind` landing or base_advanced, `plan_id`, `paths`), `promoted_to` (nullable plan id), `opened_at`, `updated_at`. The cross-member rules of the descriptions are held by the record: a watch has a `trigger` and a finding has none; `promoted_to` is set exactly when the state is `promoted`; a `trigger` names no member it does not declare. `EpicRegisterItemCodec` and `EpicRegisterItemSchemaParityTest` follow the pattern of deliverable 1. The three gaps of the register block of `store-schemas/04` are closed here, with the specification, the schema file, the record, the codec and the parity test changed in the same pull request (G10): the task that opened an item gets no `task` member — the `origin` carries a landing, a message or an observation, and the specification statement that an item names its task ("the task that opened it", `model-work/08-epic-coordination.adoc:248`) is corrected; the reason of a drop becomes a new optional member of `register-item.schema.json` (named at the outline), set on a `dropped` item; and the `rules` item bound is raised from 400 to 512 (see the delegated decision below). A schema change is a parity change in the same deliverable (R10).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The register store and the closing statements (tests first, R10).** `EpicRegisterStore` appends through `JsonlStoreFile` under the epic lock: `open(...)` allocates the next `item_id` (the allocation is `EpicLedgerIds`, never reused, ids of unreadable lines counted), a change appends the full record again, and the current record of an item is the last readable line with its `item_id`. Keeping an item as a finding or moving it to the watches is a new record with the other `register`. `current()` returns every item at its last readable line, an unreadable line is named and the others stay readable, and `openFindings()` is the filter the epic's archive and its `needs_operator` summary read (only an `open` finding). The writer refuses a change of an unknown `item_id`, a change that removes the item's identity, and a record with a `state` the register's rules forbid. The end-of-package work goes here, after the code: the guide section and the ADRs of deliverables 1 to 4 (the append-only store of the epic ledger, the fold and the one narrowest reading, the register's current-record rule; at most three ADRs, numbers per the ADR rule), the condensed `store-schemas/04` sections (what each store requires, a link to the guide; no "Implemented by" or "Remaining" text; every anchor and schema include stays, R05), `PM-WATCH-STORE-32` (message id allocation) narrowed to its outbox-link half (the inbox and mailbox allocation is guarded by deliverable 2's tests) and not deleted — `PLAN-CL-81` deletes it when its outbox test covers that half, the `doc/Traceability.adoc` lines of `PM-WF-15` for the inbox, the mailbox and the registers (and of the queue row, if PLAN-CL-05 has not written them), and tasks 2 and 3 removed from `doc/plans/epic-ledger-records.adoc`. The row `epic-ledger-records` is NOT flipped and the package file is NOT deleted: its left-out items are PLAN-CL-81's and PLAN-CL-84's, and the later of the two flips the row and deletes the file (R01).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: an event of every kind of `event` round-trips with and without each optional member; each refusal (a `kind` on a `claimed` event, a bound, an unknown member) is a test per family; every test fails at `d9f4aa11` (the classes do not exist); the parity test fails when a member, enum value or bound of the schema is changed in the file alone (scratch mutation, failing run id in the pull request body).
- D2: the fold answers each state, and the four empty and unreadable states are four different results; an event for an unknown id and for a terminal one is refused and writes nothing; a torn last line is repaired by the next append and a complete malformed line is kept and named; a second append never reuses an id, one that was only in an unparseable line included; the lock-order and Wa26 tests hold.
- D3: every cross-member rule has a refusal test; a record with a `trigger` on a finding, or a `promoted` item without `promoted_to`, is refused; the parity test fails when the schema file alone is changed; the specification no longer says an item names its task, a `dropped` item round-trips its reason through the new optional member, and the `rules` bound is 512 in the schema, the record and the parity test.
- D4: the last readable line of an item is its current record; `openFindings()` returns only open findings; an item moved to the watches reads as a watch; the package file has lost tasks 2 and 3 and its row still reads `open`; every link and anchor resolves.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the outbox link, `landings.jsonl`, the kept landing envelope, `resume_anchor.md`, `spec.md`, the resolution seam, the shared epic worktree, the epic landing, the project's `epic` values; any consumer (`coordinate`, `epic.analyze-landing`, the claim by a task, the mapping of an outcome onto a row); any endpoint; no commit to the shared epic worktree.
- **Owed outside:** none. The left-out items of the Provenance are PLAN-CL-81's and PLAN-CL-84's.
- **Operator decisions still owed (R07):** none.
- Operator decision (2026-12-11, grilling G10): the register item gets no `task` member (the specification statement is corrected); the reason of a drop is a new optional member of `register-item.schema.json`, changed with its codec and parity test in the same pull request.
- Orchestrator (2026-12-11, grilling pass): this plan does not flip the row `epic-ledger-records` nor delete its package file; the flip moves to the later of PLAN-CL-81 and PLAN-CL-84.
- Orchestrator (2026-12-11, grilling pass 4, A-8, ~90 %): deliverable 3 corrects the task sentence at `model-work/08-epic-coordination.adoc:248`; that file is unconditional surface, and the former HYPOTHESIS that located the sentence is OBSERVED.
- **ADR rule:** the next free number of `pm-core/doc/adr/core-store/` is read at outline time and renumbered against `origin/main` before finalize (R11); PLAN-CL-05 takes its numbers first if it lands first, so no number is assumed here.
- Format version stays 1 (R13). No new hand-written double; no dependency or plugin; no `pom.xml` edit; shipped `.properties` and `.schema.json` files stay byte-stable except `register-item.schema.json` (the `rules` bound and the drop-reason member of deliverable 3), and its parity test changes with it.
- `store-schemas/04`, `core-store.adoc`, `doc/Traceability.adoc` and the package file are shared with PLAN-CL-05: this plan edits the inbox, mailbox and register sections only (R08), after PLAN-CL-05 has landed.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): a processed message is annotated in the narrowest reading recorded on 2026-10-29 (~75 %). The left-out items are owned by PLAN-CL-81 and PLAN-CL-84.

- Operator-delegated decision (2026-12-11, open question 6, operator: "decide all where you are more than 70% confident"; ~75 %): the `rules` item bound is 512. The 512 is the submit `submit:register_item` (`rules: list<text[1..512]>`, `model-work/08-epic-coordination.adoc:248`); a rule names a path, a module or a requirement, and the same specification bounds a path at 512 (`surface_paths: list<text[1..512]>`, `:164`). With the schema at 400 a submit the specification accepts would fail at the store, so the schema follows the submit, not the other way round.

## Claim Labels

- OBSERVED: `message-event.schema.json` has five events, 15 `kind` values, four required members and `additionalProperties: false`; `register-item.schema.json` has 11 required members, a `rules` item bound of 400 and the `state` enum open, kept, dropped, promoted.
- OBSERVED: no `MessageEvent`, `MessageLog`, `EpicInbox`, `PlanMailbox`, `EpicRegisterItem` or `EpicRegisterStore` exists at `d9f4aa11`; `JsonlStoreFile` is the shared append path, bound to a `LockKey`, repairing a torn tail before an append and reading lock-free (`JsonlStoreFile.java:34-67`); `LockKey.mailbox(base, projectId, planId)` is a leaf key (`LockKey.java:347-350`) and `LockKey.epic` is a non-leaf key (`:108`).
- OBSERVED: `store-schemas/04` states the store-assigned id and the fold at `:24-25`, the writers at `:26`, the register rules at `:91-96`; `doc/plans/epic-ledger-records.adoc` lists the three tasks and the left-out items (`:15-19`).
- OBSERVED: `PM-WATCH-STORE-32` ("Message id allocation never re-opens"; anchors the inbox record and the outbox link) is at `doc/implementation-watch/store-schemas.adoc:255`; `PM-WATCH-DISP-13` and `-14` at `model-work.adoc:667,680`; `PM-WATCH-DISP-26` (the mailbox leaf lock) at `model-work.adoc:814`; `PM-WF-15` at `doc/Traceability.adoc:736`.
- OBSERVED: ADR `core-store/068` states that a non-leaf key such as the epic key has its lock file elsewhere than the store, so the epic lock is not released by a channel closed on the inbox; this settles Wa26 for the epic key. The mailbox is a leaf key and takes the sidecar.
- OBSERVED: the sentence that says an item names its task is `model-work/08-epic-coordination.adoc:248` ("the task that opened it", section _An Epic's Findings and Watches_; at `5e1cef34`); D3 corrects it (grilling pass 4, A-8).
- HYPOTHESIS: the old specification said the `kind` enum has 16 values; the file has 15, and no member was removed by a landed plan — confirm by `RemovedSchemaMembersTest` before D1 pins the count (verify-at-outline).
- OBSERVED: `PM-WATCH-STORE-32` guards message id allocation (two sends of one plan, also after a restart, yield distinct ids; an existing id is refused; the same for `mailbox_send`), not the fold; D4 narrows it to its outbox-link half and `PLAN-CL-81` deletes it (grilling pass 5, B-7).
- Verify-first clause: the outline re-reads the schemas, `JsonlStoreFile`, the specification sections and PLAN-CL-05's landed classes at the head of `main`; a refutation loops back to re-scope.

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/MessageEvent.java` (new; exact names at the outline)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/MessageEventCodec.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/MessageLog.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicInbox.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/PlanMailbox.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicLedgerIds.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicRegisterItem.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicRegisterItemCodec.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicRegisterStore.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/MessageEventCodecTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/MessageEventSchemaParityTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/MessageLogTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/EpicInboxTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/PlanMailboxTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/EpicRegisterItemCodecTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/EpicRegisterItemSchemaParityTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/EpicRegisterStoreTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/testing/generators/MessageEventGenerator.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/testing/generators/EpicRegisterItemGenerator.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/package-info.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/register-item.schema.json` (the `rules` bound and the new drop-reason member)
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/message-event.schema.json` (read; changed only if the parity test finds the file wrong)
- OBSERVED: `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- OBSERVED: `doc/specification/model-work/08-epic-coordination.adoc` (the findings-and-watches section: the task sentence at `:248`)
- OBSERVED: `doc/implementation-watch/store-schemas.adoc`
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `doc/plans/epic-ledger-records.adoc` (tasks 2 and 3 removed; not deleted)
- OBSERVED: `doc/Traceability.adoc` [append]
- HYPOTHESIS: up to three ADR files in `pm-core/doc/adr/core-store/` (new; numbers read at the outline, R11)

Not surface (R19): `doc/plans/README.adoc` (the later of PLAN-CL-81 and PLAN-CL-84 flips the row), `pm-core/pom.xml`, the queue-row classes, `landing-record.schema.json`, any `pm-workflow` or `pm-runtime` file.

## Dependencies and Sequencing

- Depends on: PLAN-CL-05
- Waits outside this epic: none. PLAN-V2-03 (the header half) landed (`d9f4aa11`, #847); re-read at the head of `main`.
- Sequencing note (orchestrator, 2026-12-10, confirmed 2026-12-11): the package file `doc/plans/epic-ledger-records.adoc` is kept (its row not flipped to `done`) while PLAN-CL-81 and PLAN-CL-84 still build its left-out items; the later of them closes it.
- Overlap: PLAN-CL-05 builds the first half of the same package on the same guide section, spec file, Traceability file, package file and `CoreGenerators`; this plan runs after it and rebases on its numbers and wording. The consumer plans of the epic surface (PLAN-CL-07 and following) read the log and register types built here.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-06-epic-inbox-and-registers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
