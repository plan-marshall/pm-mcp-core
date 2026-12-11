# PLAN-CL-81: The landing record and its store, the epic linkage, the plan mailbox's delivery and outbox link, and the resume anchor

epic: pm-mcp-core-closure
workstream: WS-02-epic-ledger-records
lane: runbook
package: epic-ledger-records (the "Left out" paragraph: `landings.jsonl`, the kept landing envelope, the mailbox's outbox link, `resume_anchor.md`); no package row owns the epic linkage, the sibling-epic enumeration or the shared hidden-character table

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-81-epic-landing-linkage-and-mailbox-seams.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R18, R19, R20, R24. (R10: the schema file, the records and their parity tests change in one pull request; R12: a record only where a deliverable logs a repair or a refusal; R13: format version 1; R14: the landing store, the kept envelope and the anchor are durable files; R24: the foreign halves are listed under Owed outside; R20: read `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` first and say so.)

## Objective

Five seams the epic ledger needs and no plan of the register builds sit in the "Left out" paragraph of `epic-ledger-records` or in no package at all. This plan builds the in-repository logic of four of them and splits the epic landing job with the shared epic worktree off to `PLAN-CL-84`: the landing envelope schema that `landing-record.schema.json` references and no resource holds, the landing store `landings.jsonl` and the kept envelope with their delivery rules; the derived epic linkage and the enumeration of epics over both roots; the plan mailbox's delivery and the plan-scope outbox link over the logs of `PLAN-CL-06`, with the one hidden-character table; and the rendering of `resume_anchor.md`. It builds no unit text, no route, no `emit-landing` step and no consumer of a landing.

## Provenance

- Package `epic-ledger-records` "Left out" (`epic-ledger-records.adoc:19`): `landings.jsonl` and the kept landing envelope: deliverables 1 and 2; the plan mailbox's outbox link: deliverable 4; `resume_anchor.md`: deliverable 5. The shared epic worktree, its resolution seam and the epic landing: `PLAN-CL-84`. `spec.md`: built by `PLAN-CL-10` (`EpicSpec`). The project's `epic` values: built by `PLAN-CL-59` deliverable 5 (`EpicSettingsStore`; `PLAN-CL-08` reads it through `EpicSettingsSource`); not carried here.
- New work, no old deliverable: the epic linkage resolver (Store Schemas § Origin and Epic Linkage) and the enumeration over the active and the archived root (Filesystem Layout § Plan & Epic Archives, _Enumeration_), which `PLAN-CL-09` (`detached`), `PLAN-CL-07` (`sibling-epic enumeration` is out of its scope), `PLAN-CL-12` and the outbox link need: deliverable 3.
- Carry from `PLAN-CL-06`: the three states of a message (`unconsumed`, `consumed`, `unknown`) and the leaf lock are built there; the delivery view, `target_undeliverable` and the liveness read are here: deliverable 4.
- The shared hidden-character table (`03-parsers-and-gates.adoc:170`): this plan is its single owner (`core/text/`, Orchestrator (2026-12-11, grilling pass)); deliverable 4 builds it once for the outbox refusal, and `PLAN-CL-57` (the `hidden_characters` refusal of a submit) and `PLAN-CL-82` (stage 1 of the validator) consume it.
- Watch: `PM-WATCH-DISP-13`, `-14`, `-15`, `-73`, `PM-WATCH-STORE-30`, `-32` (message id allocation; its outbox-link half, which `PLAN-CL-06` leaves narrowed), `PM-WATCH-PHASE-101` (the read-back half): tested where the in-repository half exists. `PM-WATCH-DISP-26` (the mailbox leaf lock) is `PLAN-CL-06`'s.
- Owed outside: see Standing Constraints.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The landing envelope schema and the landing record (tests first, R10).** (a) Verify first: read `landing-record.schema.json` (`$ref` to `landing-envelope.json`), Phase Workflows § Landing Envelope (`05-finalize-review-metrics-descriptor.adoc:147-170`), Model Work § Server-Derived Landing Facts (the fact states), Store Schemas § Landing Record and `SchemaValidation` (cross-file `$ref` from a map of schemas), and say in the progress note which member of the envelope the specification states a shape for and which it names only (the steps, the waivers and gaps, the fix balance, the review facts). (b) `landing-envelope.schema.json` (`$id` `https://cuioss.de/plan-marshall-mcp/schemas/landing-envelope.json`, closed, `additionalProperties: false`) holds the members of the specification's bullets: identity and merge facts, figures, the step record, waivers and gaps, review facts, the fix balance, late findings and the quality report, the plan's findings, the narrative and amendments, completeness. A fact is a typed value, `"n/a"` or `"unknown"`, every fact carries `provenance` (`derived`, or `recovered_by_hand` with a required `verified_by`), `complete: false` only with a non-empty `missing_facts`, and the merge facts are absent, never `n/a`, when nothing merged. No production JSON-Schema validator exists (`com.networknt:json-schema-validator` is test scope in `pm-core/pom.xml`, `SchemaValidation` lives in `src/test`), and none is added: `LandingRecord` and `LandingRecordCodec` (`core.store`, strict, public `MEMBERS` and `REQUIRED`) read and write `format_version`, `plan_id` and the envelope as one document, and the envelope passes a hand-written strict envelope codec (`LandingEnvelopeCodec`, name at the outline) that enforces the closed top level (an unknown member refused), the fact rule (a typed value, `"n/a"` or `"unknown"`), the provenance rule (`derived`, or `recovered_by_hand` with a required `verified_by`), the `complete`/`missing_facts` rule and the absent merge facts when nothing merged; the codec holds the members whose shape the specification does not state as open objects, not as a typed tree. A document the codec refuses is "refused by the strict codec"; the schema file is pinned to the codec by the parity test, never consulted at run time. A later writer (`PLAN-CL-85`) adds or shapes a member by changing the codec, the schema and the parity test together (grilling pass 3, A-1). A member whose shape the specification does not state stays an object bounded only by its closed top level and is listed in the pull request body as a specification gap, never guessed. The fix-balance member is one of them here: its shape is filled by `PLAN-CL-85` in this codec, schema and parity test after this plan lands (`PLAN-CL-85` holds the edge to this plan; grilling pass 3, I2). `LandingRecordSchemaParityTest` (test scope, through `SchemaValidation` and the `schemas` map) validates the record's schema against the envelope's, checks that every document the codec writes validates and every refusal of the codec is a document the schema refuses, and fails when the codec or either schema file changes alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The landing store, the kept envelope and the delivery rules (tests first, R10, R14).** `LandingStore` appends one record per `plan_id` to `landings.jsonl` through `JsonlStoreFile` under the epic lock, refuses a second record of one `plan_id` and a record refused by the strict codec (deliverable 1), and answers `contains(planId)` and `list()` lock-free with a torn tail ignored and an unreadable line named. `KeptLandingEnvelope` is the plan-side file `plans/<plan_id>/landing-envelope.json` (`{format_version, envelope}`): written and replaced only under the plan lock and covered by the plan's digest sidecar, a late finding appended to the envelope's carried messages by a replace, never deleted by any writer here. `LandingDelivery` classifies a read-back of an appended record as `verified`, `incomplete` (a record truncated) or `failed` (refused by the strict codec), and decides keep or retry against the retry budget the caller passes in (`pending` when the budget is spent, never `verified` for an unvalidated record); `reconcile` delivers a kept envelope unchanged and skips one whose `plan_id` the store already records. The guide, one ADR (the store of a plan-keyed append-only log and the keep rule) and the `generators` belong here. Tests: two appends of one plan, a torn tail then a record, a read-back truncated and one refused by the strict codec each retried and then kept, a kept envelope replaced twice with its late findings in order, an envelope skipped when recorded, a plan whose linkage is `not_orchestrated` or `detached` keeping none; each fails at `d9f4aa11` (no class exists).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The epic linkage and the enumeration of epics (tests first, R10).** `EpicLinkage` derives from `origin.epic_id` and the two roots the caller passes in (the active root `.marshall/epics/` and the archived root `.marshall/archived-epics/`, as directories, resolved by `PLAN-CL-84`'s `EpicLedgerResolver` and never resolved here): `not_orchestrated` iff `origin.epic_id` is null; `detached` iff it names an epic whose header `epic.json` is readable in the archived root (an epic is identified only by the `epic_id` in its header, never by the dated suffix of its directory); `indeterminate` iff it is set and the header is readable in neither root; otherwise `orchestrated`. An unreadable header is `indeterminate`, never `not_orchestrated`. `EpicEnumeration` lists the epics of both roots and reports per root `root`, `exists`, `listed`, `entries_scanned` and `unreadable`, so "zero epics" differs from "root not scanned"; `siblings(epicId)` leaves out every archived snapshot whose `epic_id` equals the enumerating epic's own. It reads headers through `EpicHeaderStore`. Tests (`PM-WATCH-STORE-30`): a plan whose epic is archived and one whose epic is aborted while the plan is in flight keep `origin.epic_id` and resolve `detached`; the four states each; an unreadable header; two archived snapshots of one epic and the sibling listing without them; a root that does not exist reported `exists: false`. Fails at `d9f4aa11`: no linkage or enumeration class exists.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The mailbox's delivery, the outbox link and the hidden-character table (tests first, R10).** (a) `HiddenCharacters` (a new `pm-core` package, name at the outline) is the one code of the table of `03-parsers-and-gates.adoc:170` (the tag block, variation selectors, `Cf`, `Co`, `Cn`, controls but line feed and tab, lone surrogates, ANSI sequences) with two policies, detect with positions and remove; it is the single code of the table (`PLAN-CL-57` and `PLAN-CL-82` build on this plan and consume it, building none of their own). (b) `MailboxDelivery` over `PlanMailbox` of `PLAN-CL-06`: `mailbox_send` writes only for an existing queue row whose child plan exists and is not archived (`target_undeliverable` otherwise, and the message is written nowhere else), only for the epic named in the plan's `origin.epic_id`, reports the target's liveness (`running`, `not_running`, `indeterminate` when `mcp/status.json` is unreadable, none of them withholding delivery), and reads the plan's own mailbox as `facts.mailbox` data (`unconsumed_count`, `mailbox_state: unreadable` and `delivery_state` `unmeasured` fail-open, `never_delivered`, `delivered_unconsumed`, `consumed`); `ack` appends `consumed` under the leaf lock. (c) `OutboxSend` validates `kind` (`blocker_report`, `process_finding`, `landing_notification`), `summary` (1 to 200) and `body` (1 to 16384), is offered only where `origin.epic_id` is set and the linkage is `orchestrated` (not under `not_orchestrated`, `detached` or `indeterminate`: an unreadable header cannot take an append, and the facts name the linkage; Operator decision (2026-12-11, grilling G12)), derives the target inbox from `origin.epic_id` and the sending plan (the caller supplies no path or epic id), refuses a `body` or `summary` holding a hidden character as `invalid_link_args` with the detail code `hidden_characters` naming field and position and writes nothing, and appends one `message` event returning its `message_id`. Tests: the round trip of `PM-WATCH-DISP-13` over rows whose ordinal differs from the plan id (`epic_pointer_mismatch`, `row_unknown`, never re-routed); `PM-WATCH-DISP-14` (a plan-id scan of a payload excludes the sender); `PM-WATCH-DISP-15` (a `spec_amendment` to a running plan changes no state, scope or task); `PM-WATCH-STORE-32` (distinct ids from two sends of one plan, also after a restart; the watch item is deleted when this test covers its outbox-link half); `PM-WATCH-DISP-73` (U+200B and U+202E refused, the inbox unchanged); each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The resume anchor (tests first, R10, R14) and the statements.** `ResumeAnchor` renders `resume_anchor.md`, the human- and clone-readable queue overview and resumption summary, from the queue rows (`EpicQueueStore.list()`) and the header, and writes it by atomic replace under the epic lock; `regenerate` refuses with an explicit diagnostic naming the file when any `queue/<plan_id>.json` is unreadable, and writes nothing then. The specification names the file, its readers and the refusal and no content (Claim Labels): the file holds the sections the rows by partition and status, the held rows with their reason, the prerequisites and the last landing, derived and never a second store (Operator decision (2026-12-11, grilling G12)), and this plan states them in `model-work/08`. The guide sections of deliverables 1 to 5, the ADRs (at most three), the condensed Landing Record, Kept Landing Envelope and ledger sections of the specification (R05; every anchor and schema include stays), `PM-WATCH-PHASE-101` narrowed to its unit-text half, the `doc/Traceability.adoc` lines of `PM-WF-15` and `PM-WF-30`, and the "Left out" paragraph and tasks of `doc/plans/epic-ledger-records.adoc` (`PLAN-CL-06` neither flips the row nor deletes the file) are written with the code; where `PLAN-CL-84` has landed before this plan, this plan flips the `epic-ledger-records` row to `done` and deletes the package file (the flip is the later of the two plans'). Tests: an anchor rendered from rows of every partition, one regenerated after a conflict-free change equal byte for byte to the first, and one refused for a torn row file with the other rows untouched.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: a record of a valid envelope is accepted by the strict codec, and an unknown envelope member, a `complete: false` without `missing_facts`, a `recovered_by_hand` fact without `verified_by` and a merge fact present as `n/a` when nothing merged are each refused by the strict codec; no production class validates against a JSON schema; the parity test fails when the codec or either schema file is changed alone (scratch mutation, failing run id in the pull request body); every test fails at `d9f4aa11`.
- D2: the properties of the deliverable hold; a read-back is never `verified` for a record the strict codec refuses.
- D3: the four linkage states and the per-root report hold; a plan keeps its epic through archive and abort (`PM-WATCH-STORE-30`).
- D4: the delivery states, the refusals and the five watch guards (`PM-WATCH-DISP-13`, `-14`, `-15`, `-73` and `PM-WATCH-STORE-32`) hold; no hidden character reaches `inbox.jsonl` (`PM-WATCH-DISP-73`), the matched control being the same text without it.
- D5: the anchor is deterministic and a torn row refuses it.
- **No claim that outruns the evidence:** a Done-when met by form is reported as such; `emit-landing`, the unit text and the assembly's wiring are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`); `pm-workflow` tests for the link part.
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the shared epic worktree, the resolution seam, the ledger commit and the epic landing (`PLAN-CL-84`); `spec.md` (`PLAN-CL-10`); the project's `epic` values (`PLAN-CL-59` deliverable 5, `EpicSettingsStore`; `PLAN-CL-08` reads it through `EpicSettingsSource`); the reconciliation that moves a landing notification from the inbox into `landings.jsonl` and every consumer of a landing (`PLAN-CL-08`, `PLAN-CL-12`); the `coordinate` task and its `mailbox_send` submit; the routes, `pm://epic/**` and `pm://plan/**` resources; any change to a record of `PLAN-CL-05` or `PLAN-CL-06`.
- **Owed outside:** the `emit-landing` step and the unit text of `finalize.emit-landing-failed` and `epic.analyze-landing`, the registration of `outbox:send` and `mailbox_ack` on the task entities and of the resources, and the routes: `plan-marshall/plan-marshall-mcp`; the two ledger roots come from `PLAN-CL-84`'s `EpicLedgerResolver` and are passed in by the caller; the rendering of the anchor and of the mailbox facts in the clients: `plan-marshall/pm-mcp-clients`.
- Operator decision (2026-12-11, grilling G12): `resume_anchor.md` holds the sections of deliverable 5; `outbox:send` is not offered under the linkage `indeterminate`; an envelope member the specification only names is an open object, bounded by the closed top level, and recorded as a specification gap in the pull request body.
- Orchestrator (2026-12-11, grilling pass 2): the open fix-balance member of deliverable 1's `landing-envelope.schema.json` is filled by `PLAN-CL-85`, which edits this plan's schema after it lands (soft order: this plan first); this plan leaves it the open object of G12. (Revised by grilling pass 3, I2: `PLAN-CL-85` now holds a hard edge to this plan, and it changes the codec, the schema and the parity test together, A-1.)
- Orchestrator (2026-12-11, grilling pass 3, A-1, ~90 %): no production JSON-Schema validator exists (networknt is test scope in `pm-core/pom.xml`) and none is added; deliverable 1 builds a hand-written strict envelope codec (the closed top level, the fact, provenance and `complete`/`missing_facts` rules); "fails the schema" reads "refused by the strict codec" in deliverable 1, `LandingStore`'s refusal and `LandingDelivery`'s `failed`; the schema is pinned by the parity test; a later writer (`PLAN-CL-85`) adds a member by changing codec, schema and parity test together.
- Operator (2026-12-11, grilling pass 3, I2): `PLAN-CL-85` declares a hard edge to this plan (its deliverable 4 edits this plan's `landing-envelope.schema.json`); the former soft order is void.
- **Operator decisions still owed (R07):** none.
- **ADR rule:** the next free number of `pm-core/doc/adr/core-store/` at outline time and again before finalize (R11); never assume a number.
- Format version stays 1 (R13). No new hand-written double; no dependency or plugin; no `pom.xml` edit; shipped `.schema.json` files stay byte-stable except `landing-record.schema.json` if the parity test finds its `$ref` unresolvable. No `catch` of `Exception` or `RuntimeException` in production code. Sonar issues are fixed in a pushed commit or dismissed with a stated reason through `plan-marshall:workflow-integration-sonar:sonar_rest transition`.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`).

- OBSERVED: `landing-record.schema.json` requires `format_version`, `plan_id` and `envelope` and references `https://cuioss.de/plan-marshall-mcp/schemas/landing-envelope.json`; no resource of that `$id` exists in `pm-core/src/main/resources` and no class reads or writes `landings.jsonl` or `landing-envelope.json` (`landing-record.schema.json:3-13`; `epic-ledger-records.adoc:19`).
- OBSERVED: `status.schema.json` has `landing_delivery` (`verified`, `incomplete`, `failed`, `pending`, null) at `:387` and `origin.epic_id` at `:57`; no class derives `epic_linkage`, and `ProjectStore.Directory.EPICS` (`:57`) is the machine-side `epics/<epic_id>/` and not the ledger root.
- OBSERVED: the leaf lock of a plan's mailbox and the epic lock exist (`LockKey.mailbox` `:347`, `LockKey.epic` `:108`); `EpicHeaderStore` takes a ledger directory and says the resolution of it is the consumer's (`EpicHeaderStore.java:24-26`, ADR `core-store/095`).
- OBSERVED: no class holds the hidden-character table; `IngestionValidator` is stage 2 only (`IngestionValidator.java:28-37`), and no source under `pm-*/src/main` names `hidden_characters`.
- OBSERVED: the specification fixes the landing record and the kept envelope (`store-schemas/04:105-121`), the linkage (`store-schemas/02:28`), the enumeration (`filesystem-layout/03:223`), the outbox link and the mailbox (`model-work/08:333-350`) and names `resume_anchor.md` without content (`model-work/08:324`).
- HYPOTHESIS: `PlanMailbox`, `MessageLog`, `EpicInbox` and `EpicQueueStore` exist when this plan runs (`PLAN-CL-05`, `PLAN-CL-06`); verify first, and stop and report when their API differs from deliverable 4's use.
- HYPOTHESIS: the closed top level of the envelope can be written from the specification's bullets without a gap that blocks strictness; verify first (deliverable 1(a)) and list each member the text only names.
- HYPOTHESIS: the retry budget of the read-back is the compiled server-rule retry budget of `timeouts/01-job-budgets-and-waits.adoc#server-rule-retry`, passed in by the caller and read nowhere here.

## Expected Surface

- `pm-core/src/main/resources/de/planmarshall/core/store/landing-envelope.schema.json` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/LandingRecord.java` (new; names at the outline)
- `pm-core/src/main/java/de/planmarshall/core/store/LandingRecordCodec.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/LandingEnvelopeCodec.java` (new; the hand-written strict envelope codec, name at the outline)
- `pm-core/src/test/java/de/planmarshall/core/store/LandingEnvelopeCodecTest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/LandingStore.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/KeptLandingEnvelope.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/LandingDelivery.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/EpicLinkage.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/EpicEnumeration.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/MailboxDelivery.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/ResumeAnchor.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/text/HiddenCharacters.java` (new; the package and `package-info.java` at the outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/OutboxSend.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/LandingRecordCodecTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/LandingRecordSchemaParityTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/LandingStoreTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/KeptLandingEnvelopeTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/LandingDeliveryTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/EpicLinkageTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/EpicEnumerationTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/MailboxDeliveryTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/ResumeAnchorTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/text/HiddenCharactersTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/OutboxSendTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java` [append]
- `pm-core/src/main/java/de/planmarshall/core/store/package-info.java`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-core/doc/adr/core-store/NNN-the-landing-store-is-a-plan-keyed-append-only-log.adoc` (new; number at outline, R11)
- `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`
- `doc/specification/model-work/08-epic-coordination.adoc`
- `doc/implementation-watch/model-work.adoc`
- `doc/implementation-watch/store-schemas.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/epic-ledger-records.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]

Not surface (R19): `EpicQueueRow`, `MessageEvent`, `MessageLog`, `EpicRegisterItem` and their stores (`PLAN-CL-05`, `PLAN-CL-06`), `EpicHeader`, every `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-05, PLAN-CL-06
- Waits outside this epic: none. The unit text, routes and wiring are owed outside, not prerequisites.
- Overlaps: `core-store.adoc`, `store-schemas/04`, `CoreGenerators`, `doc/Traceability.adoc` and `doc/plans/epic-ledger-records.adoc` are shared with `PLAN-CL-05` and `PLAN-CL-06` (run first). `PLAN-CL-06` neither flips the `epic-ledger-records` row nor deletes the package file; the later of this plan and `PLAN-CL-84` does both (Orchestrator (2026-12-11, grilling pass)).
- Consumers: `PLAN-CL-12` names this plan as a hard edge (`LandingStore.contains`, `EpicLinkage`); `PLAN-CL-09` consumes `EpicLinkage` through a port with no hard edge (edge policy, Operator decision (2026-12-11, grilling G4)); `PLAN-CL-08` takes the landing-recorded and landing-analysed facts as input values (no edge, no port); the assembly fills them from `LandingStore`; `PLAN-CL-57` and `PLAN-CL-82` build on this plan for `HiddenCharacters` (their edges); `PLAN-CL-84` has no edge to it and includes the landing store in its write-location test only when this plan has landed; `PLAN-CL-85` fills the fix-balance member's shape in the strict envelope codec, `landing-envelope.schema.json` and the parity test together, and holds a hard edge to this plan (grilling pass 3, I2, A-1).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-81-epic-landing-linkage-and-mailbox-seams.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
