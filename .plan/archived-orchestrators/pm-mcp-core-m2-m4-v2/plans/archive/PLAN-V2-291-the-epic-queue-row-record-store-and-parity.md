# PLAN-V2-291: The epic queue row: its record, codec, store, schema parity and the status cut (second half of PLAN-V2-03)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-05
origin: the cut of PLAN-V2-03 (six deliverables, one over the cap of five), on the operator's word of 2026-12-10 ("1": split the six-deliverable specs 03 and 55 now). PLAN-V2-03 keeps the package and the header half; this plan is the queue-row half. Re-grounded at `024808d3` by a read-only leaf of the forty-first pass.
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-V2-291-the-epic-queue-row-record-store-and-parity.md` and is queued as one row file, `queue/PLAN-V2-291.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R15, R16, R17, R19, R20. (R10: the schema file, the record and the parity test change in one pull request; R11: the ADR numbers are renumbered against `origin/main`; R12: no log record expected; R13: format version 1; R14: the store writes durable files; R15 and R16 do not apply, only `pm-core` changes.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (the epic ledger records section written by PLAN-V2-03, extended with the queue row and its store) and the ADR directory `pm-core/doc/adr/core-store/` (the next free number, 094 at `024808d3`, renumbered against `origin/main`); layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Build the queue-row half of the epic ledger records of the package `epic-ledger-records`: the immutable record `EpicQueueRow` with every member of `queue-row.schema.json`, its strict codec, the store `EpicQueueStore` that writes `queue/<plan_id>.json` under the epic lock, the parity test that pins them to the schema file, and the status cut of the operator's amendment of 2026-10-29. PLAN-V2-03 builds the package file, the header record, its store and its parity test; this plan waits on it. The two halves are independent in code (the schemas are separate files with no cross-reference; the stores share only the pattern of `AtomicStoreFile`, `LockKey.epic` and `StoreLockGuard`); the shared bookkeeping is the package file and the guide, which this plan extends. **No consumer behaviour:** no transition table, no mapping of plan outcomes (that is `plan-and-epic-control`'s and `epic-resource-and-release`'s; the reconciliation of a handed-back plan is `epic-auto`'s).

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. A deliverable not built is said so in the landing message.

1. **The queue row record and its codec** (`core.store`, new; tests first, R10). `EpicQueueRow` with every member of `queue-row.schema.json` in schema order: the 13 required members `format_version` (1), `plan_id` (`^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$`), `ordinal` (a STRING of 1 to 64 characters, display only, never addressed), `workstream_id` (nullable), `status`, `held` (null or `reason` `^[a-z][a-z0-9_]*$` and `at`), `prerequisites` (unique plan ids), `declared_surface` (`paths`, `modules`, non-empty strings), `spec_section` (`^[a-z0-9][a-z0-9_-]{0,127}$`), `done_when` (10 to 300), `staged_at`, `started_at` (nullable) and `updated_at`, and the three optional members `intake` (`source_epic`, `source_plan_id`, `source_location`, `message_id` `^msg-[0-9]{4,}$`), `follow_up` (`source_plan_id`, `follow_up_id` `^FU-[0-9]+$`, `kind` `split`/`deferred`/`prerequisite`, `split_ref` nullable) and `disposition` (`kind` `transferred`/`re-scoped`/`left_alone`, `message_id`, `at`). **`regrounded_at_sha` and `reground_verdict` are NOT members**: the schema no longer has them and `RemovedSchemaMembersTest.java:245-256` asserts they are gone. The prose of `store-schemas/04` (`:62-66`) names `position` and `origin`, which the schema does not have and its `additionalProperties: false` refuses: the record follows the schema file and Deliverable 4 corrects the prose. `EpicQueueRow.Status` holds the 11 values of the amendment (Deliverable 3) with the partition of `model-work/08` § Git-Distributed Epic Ledger (`live`: `staged`, `running`, `pausing`, `paused`, `handed_back`; `terminal.shipped`: `merged`, `completed`; `terminal.closed_unshipped`: `returned`, `cancelled`, `abandoned`, `transferred`) and the one derived fact the specification states: `pausing`, `paused` and `running` count toward `parallelization_scope`. "What a row waits for" is derived on read and never stored. `EpicQueueRowCodec` follows `QualificationSettingsCodec`/`PendingEntryCodec`: public `MEMBERS` and `REQUIRED` constants in schema order, strict reading through `StrictJson` (a first check of `format_version`, an unknown or duplicate member, a value out of its bound, a malformed instant refused with the member named), a writer in schema order with `null` for an unset nullable member.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The queue store** (`core.store`, new; tests first, R10). `EpicQueueStore` owns the `queue/` directory of the ledger: `create(row)` is an exclusive create (`CREATE_NEW`, forced to disk, the directory forced) that refuses an existing `plan_id`; `replace(row)` is the row-local read-modify-write under the epic lock (a changed `plan_id`, an absent row and an unreadable row are refused); `read(planId)` and `list()` take no lock and report an unreadable file with its name while the other rows stay readable; the file name is `<plan_id>.json` and the store's temporary-file names cannot be a legal row name (R14 (6): the plan-id grammar has no dot; a test). The store takes the ledger directory (the directory `epics/<epic_id>/` of the shared epic worktree) and the epic's `LockKey` as parameters and touches neither git, a transaction journal nor a digest sidecar (the ledger's integrity is its git history, `store-schemas/04` § Epic Ledger Records); resolving that directory is the epic ledger resolution seam, which no package builds. The class sits in `core.store` because `SyncedFiles` (`SyncedFiles.java:34`, `writeNew` `:46-47`) and `StoreLockGuard` (`:40`) are package-private there.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The schema parity test and the status cut of the amendment (R10).** `EpicQueueRowSchemaParityTest` reads `queue-row.schema.json` through `SchemaResource` and compiles it through `SchemaValidation` (ADR `doc/adr/016`; there is no `SpecificationDocument` and no `jsonBlockAfter`) in the pattern of `TaskQueueSchemaParityTest` (`:67`, `:103`): the members of the codec equal the schema's `properties` in schema order and its `required` list, every enum equals the codec's wire names, the format version and the length and numeric bounds, and every document the codec writes validates. **The amendment of 2026-10-29 (operator walk, decision 22, PM-WATCH-STORE-53, option 3) is applied here:** the five row statuses that nothing writes, `parked`, `superseded`, `retired`, `resolved` and `split`, are cut from the status enum of `queue-row.schema.json` (still 16 values at `024808d3`), from the description of the `status` member, from the status and partition table of `store-schemas/04` and from the matching cell of `model-work/08-epic-coordination.adoc` (`:302` still says "16-state"); a later consumer that needs one of the five adds it back WITH its writer and its own justification in its own pull request (PLAN-V2-21, 32, 38, 27 and 64 are told so in their Dependencies). This plan deletes `PM-WATCH-STORE-53` (`doc/implementation-watch/store-schemas.adoc:284`; the item says the implementing plan decides and deletes it) and records the result in the specification; `-54` and `-55` stay read, not closed. The schema file changes only together with the code and this test, in this one pull request (a change of the schema alone breaks `main`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **Documentation and bookkeeping.** Extend the section on the epic ledger records of `pm-core/doc/developer/core-store.adoc` (written by PLAN-V2-03) with the queue row and its store (the record, the store, how a consumer adds a member or a writer, the lock and the missing resolution seam, the invariants, links to the specification sections); ADRs in `pm-core/doc/adr/core-store/` (next free numbers, renumbered per R11): the status cut and the writer-less members it leaves (the five cut statuses and the consumer-added members are named, `PM-WATCH-STORE-53` closed, `-54` and `-55` stay); and the decision that the record follows the schema file where the prose of `store-schemas/04` names `position` and `origin`. Condense and point (R05, as amended): in `store-schemas/04` the prose of § Queue Row that the code implements becomes a paragraph that opens "Implemented by `EpicQueueRow` ...", links the developer guide and says "Remaining: ..." (who writes which member), with the stale `position` and `origin` statements corrected; every anchor and every included schema file stays. `doc/Traceability.adoc`: the `Implementation:`, `Verified by:` and `Documentation:` lines of `PM-WF-15` for the queue row only. The package file `doc/plans/epic-ledger-records.adoc` loses the queue-row bullet and its _Done When_ sentence.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:**
- Re-read first at the head of `main` (the leaf read `024808d3` on 2026-12-10); drop what a merge since settled and name the commit.
- D1: a row of every status, with and without each optional member, round-trips; each refusal (the pattern, the bounds, `uniqueItems`, the closed enums, an unknown member, a `regrounded_at_sha` or `reground_verdict` member) is a test per member family; the status wire names and partition are tested against the schema file.
- D2: write/read round trips; a second `create` of one `plan_id` is refused and leaves the first row byte-identical; `replace` of a changed key, of an absent row and of an unreadable row is refused; a write without the epic lock is an internal fault and writes nothing (the `StoreLockGuard` test pattern); a crash injected after the temporary file and before the rename (R14 (5), (8)) leaves the old content readable; `list()` over a directory with one torn row file returns the other rows and names the torn one.
- D3: the parity test fails when a member, an enum value or a bound of `queue-row.schema.json` is changed in the schema alone; the status enum holds 11 values in the schema, the description, the `store-schemas/04` table and the `model-work/08` cell; `PM-WATCH-STORE-53` is gone.
- D4: the guide section, the ADRs and the condensed § Queue Row exist; the package file lost the queue-row bullet; every link resolves (R17).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`):

- **Log messages: none expected.** The store returns values and throws the exceptions the existing stores throw (`StoreRefusal`, `InternalFaultException`, `UncheckedIOException`); if the trace matrix shows a message it goes into `CoreLogMessages` at the next free identifier and the inbox message says so.
- **No consumer behaviour:** no state of the epic workflow, no operator act, no landing, no endpoint, no commit to the shared epic worktree and no project configuration value is written. A decision on a consumer's behaviour that the work seems to need is reported in the inbox message, not built.
- **The shared specification files are touched by section.** `store-schemas/04` and `model-work/08` are also edited by PLAN-V2-03 (the header sections and the `epic.json` row) and by the consumer packages; this plan edits the queue-row sections and the status cell. Condense and point (R05) keeps every anchor.
- Format versions stay 1 (R13); the status cut replaces version 1 in place.
- **Quality must not fall.** No assertion is weakened to make a merge fit.
- **No new hand-written double.** Doubles are EasyMock; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.**
- **The pre-commit gate's canonical output is not undone** (see PLAN-V2-284 Deliverable 3).
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

The points are the findings of the re-ground of PLAN-V2-03 at `024808d3` (2026-12-10, a read-only leaf); the outline re-reads each.

- OBSERVED: `queue-row.schema.json` has 13 required members, `additionalProperties: false` (`:7`), `ordinal` a string of 1 to 64 (`:11`), a 16-value status enum (`:15`) and no `regrounded_at_sha`, `reground_verdict`, `position`, `origin` or `overlap_found`; `RemovedSchemaMembersTest.java:245-256,287,305,309` asserts the removals.
  - verdict: corroborated | checked_at: 024808d39ea670b2bd4296d9f58a7f9089441de5 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: queue-row.schema.json :7 additionalProperties false, :11 ordinal string 1-64, :15 16-value enum, 13 required; no regrounded_at_sha/reground_verdict/position/origin/overlap_found; RemovedSchemaMembersTest.java:245-256,287,305,309 (leaf read of PLAN-V2-03 at 024808d3)
- OBSERVED: no class reads or writes a queue row: `pm-workflow/.../workflow/epic/` holds `EpicTokens.java` and `package-info.java` only and the only `Epic*` class of `pm-core` is `EpicIntent`.
  - verdict: corroborated | checked_at: 024808d39ea670b2bd4296d9f58a7f9089441de5 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: workflow/epic holds EpicTokens.java and package-info.java only; EpicIntent is the only Epic* class of pm-core (leaf read at 024808d3)
- OBSERVED: `StoreLockGuard.java:40` `requireHeld`, `SyncedFiles.java:34` (package-private) with `writeNew` `:46-47` (`CREATE_NEW`), `AtomicStoreFile.java:44,128`, `StrictJson`, `QualificationSettingsStore.java:41,63` and `RecordingLockManager.java:31` exist; `LockKey.java:108-110` has `epic()`.
  - verdict: corroborated | checked_at: 024808d39ea670b2bd4296d9f58a7f9089441de5 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: StoreLockGuard.java:40, SyncedFiles.java:34 and :46-47, AtomicStoreFile.java:44,128, QualificationSettingsStore.java:41,63, RecordingLockManager.java:31, LockKey.java:108-110 (leaf read at 024808d3)
- OBSERVED: no `SpecificationDocument` and no `jsonBlockAfter` exist; `TaskQueueSchemaParityTest.java:67` reads through `SchemaResource.load` and `:103` compiles through `SchemaValidation.compile`.
  - verdict: corroborated | checked_at: 024808d39ea670b2bd4296d9f58a7f9089441de5 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: no SpecificationDocument or jsonBlockAfter in any source; TaskQueueSchemaParityTest.java:67 SchemaResource.load, :103 SchemaValidation.compile (leaf read at 024808d3)
- OBSERVED: `doc/implementation-watch/store-schemas.adoc:284` still holds `PM-WATCH-STORE-53` and `:297` `-55`; `model-work/08-epic-coordination.adoc:302` still says "16-state".
  - verdict: corroborated | checked_at: 024808d39ea670b2bd4296d9f58a7f9089441de5 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: store-schemas.adoc:284 PM-WATCH-STORE-53 present, :297 -55; 08-epic-coordination.adoc:302 still says 16-state (leaf read of PLAN-V2-03 at 024808d3)
- OBSERVED: the package `epic-ledger-records` has no file in `doc/plans/` and no row in `README.adoc` at `024808d3`; PLAN-V2-03 Deliverable 1 creates both.
  - verdict: corroborated | checked_at: 024808d39ea670b2bd4296d9f58a7f9089441de5 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: doc/plans has no epic-ledger-records.adoc and README.adoc has no row for it (leaf read at 024808d3)
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.
  - verdict: unverifiable | checked_at: 024808d39ea670b2bd4296d9f58a7f9089441de5 | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: procedural clause: the outline re-reads at the head

## Expected Surface

Declared by file.

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicQueueRow.java`, `EpicQueueRowCodec.java`, `EpicQueueStore.java` (new, exact names at the outline) and their tests under `pm-core/src/test/java/de/planmarshall/core/store/` including `EpicQueueRowSchemaParityTest.java`.
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/queue-row.schema.json` (the status enum and description change), `pm-core/src/test/java/de/planmarshall/core/store/RemovedSchemaMembersTest.java` (read; edited only if the cut touches its pins).
- OBSERVED: `doc/specification/store-schemas/04-epic-and-change-ledger.adoc` (§ Queue Row prose and status table), `doc/specification/model-work/08-epic-coordination.adoc` (the status cell), `doc/implementation-watch/store-schemas.adoc` (`PM-WATCH-STORE-53` deleted), `pm-core/doc/developer/core-store.adoc`, `doc/Traceability.adoc`, `doc/plans/epic-ledger-records.adoc` (created by PLAN-V2-03).
- HYPOTHESIS: `pm-core/doc/adr/core-store/` (new ADR files, next number 094).

Not surface (R19): `doc/plans/README.adoc` (PLAN-V2-03 adds the row; the second plan of the package removes it). No module other than `pm-core` changes.

## Dependencies and Sequencing

- Depends on: PLAN-V2-03, PLAN-V2-83
- PLAN-V2-83 is shipped; PLAN-V2-03 (staged) creates the package file this plan edits and the guide section it extends. The consumers PLAN-V2-21, 32, 38, 27 and 64 and the second plan of the package, PLAN-V2-07 (`epic-ledger-inbox-and-registers`), wait on this plan as well as on PLAN-V2-03.
- Overlaps with: `store-schemas/04` and `model-work/08` are shared by section with PLAN-V2-03 and PLAN-V2-07; code-disjoint from both.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-291-the-epic-queue-row-record-store-and-parity.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
