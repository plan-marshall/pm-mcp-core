# PLAN-CL-51: The findings seam: the security members, the ledger codec, located grounding and the disposition write seam

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
package: remediation-units (Task 6), security-audit-and-code-scanning (Tasks 1 and 2)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20. (R10: every claim is proved by a test that fails first; R13: `format_version` stays 1 and the schema gains members; R14: `core.store` and `core.findings` changes, the machine store `review-bot-windows.json` of Deliverable 5 among them.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-findings.adoc`, `pm-core/doc/developer/core-store.adoc`; ADR directories `pm-core/doc/adr/core-findings/` and `pm-core/doc/adr/core-store/` (next free number at outline time, R11).
- R12 log message holder: `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append]; a record only where a deliverable needs one.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The findings ledger record `Finding` lacks five members the specification already states: `submitted_severity`, `security` and `reading` (in the schema, not in the record) and `rule_id` and `domain` (in neither), so `FindingSchemaParityTest.componentsInSchemaOrder` has been disabled since the security calibration was specified. Nothing writes or reads the ledger yet, and nothing checks a located finding or a triage disposition at filing. This plan completes the record, gives it its codec and its versioned ledger, and builds the two checks the specification places at the write seam: the grounding of a located finding at the commit it was raised at, and the refusal or derivation of a disposition. It also builds the review-bot rate-window claims of the machine store `review-bot-windows.json` (no trigger inside a closed window, the ETA's precedence, the attempt ceiling), which no plan held (Operator (2026-12-11, grilling pass 4, J3)). It builds no security cap (`PLAN-CL-58`), no remediation unit (`PLAN-CL-41`) and no code scanning provider (`PLAN-PV-06`).

## Provenance

- `remediation-units` Task 6 (the findings write seam): deliverables 1, 2 and 4. Its OPEN question (whether `evidence.class` stays) is decided in deliverable 1.
- `security-audit-and-code-scanning` Task 1 (the finding record with its security members): deliverable 1 (the members) and, for the writing and reading of them, deliverable 2.
- `security-audit-and-code-scanning` Task 2 (located finding grounding): deliverable 3.
- Not carried: the ledger codec and ledger store appear in no package task; deliverable 2 builds them because Task 6's round-trip test (`PM-WATCH-STORE-4`) and every seam check need a record that can be read and written (`core-findings.adoc:34`: "It has no codec"). Reported to the orchestrator as an ownership gap.
- The review-bot rate-window claims (`review-bot-windows.json`; Store Schemas § Machine Lease Stores, Phase Workflows § Refusals & Rate Windows, Timeouts § Review-Bot Rate Windows; the guard of `PM-WATCH-PHASE-27` without the matrix routing): deliverable 5. No package task carries them; placed here by Operator (2026-12-11, grilling pass 4, J3). `PLAN-CL-54` deliverable 3 rewrites `PM-WATCH-PHASE-27` to this remainder and never deletes it; `PLAN-CL-86` keeps only the pin of the floor `3600` in its compiled default table.
- Owed outside: the adapter that reads a file at a commit for the grounding port (over the blob read at a revision of `PLAN-PV-01` deliverable 3, which does not hold the emit), and the wiring of the seam into the daemon's filing path: `plan-marshall-mcp`. The `FIX` reply's transmission itself is the providers' (`FindingResponder`). The posting of a review trigger, its wiring to the window claim, and the record of a wait past the ETA with its reason: `plan-marshall-mcp` (the automatic review).
- Left to others: `PM-WATCH-PHASE-120` and the code scanning provider (`PLAN-PV-06`); the severity cap (`PLAN-CL-58`).

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The finding record carries the security and triage members (tests first, R10, R13).** (a) Verify first: read `Finding`, `finding-record.schema.json`, `FindingSchemaParityTest`, `FindingTest`, `FindingBuilderContractTest` and Store Schemas § Findings Ledger Record (Immutable Severity, Closed Suppression Reason); say in the note which member the specification states and which only the schema holds. (b) `Finding` gains `submittedSeverity`, `security` (a nested record: `ingress` with `filePath` and `line`, `attackerPosition`, `privilegesRequired`, `evidenceLevel`, `capRule`, each enumeration with its `wireName`) and `reading`, in schema order, with the schema's rules (`security` present exactly for source `security_audit`, `submitted_severity` set only there); the schema and the specification text gain `rule_id` and `domain` (the grouping key of triage), and the record gains them. The OPEN question is decided and recorded in an ADR: `evidence.class` stays the one-valued `none` unless the outline finds an operator verb that writes another value (`evidenceClassListsNoRemovedValue` asserts it stays). `FindingSchemaParityTest.componentsInSchemaOrder` is re-enabled. (c) The tests: the re-enabled parity test and a record built with every new member, each failing at `820d9a5c` (the record has no such member), with a failing run id; `PM-WATCH-STORE-4` is rewritten to its remainder in the same commit.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The ledger codec and the versioned ledger (tests first, R10, R14).** (a) Verify first: read `JsonlStoreFile`, `EpicHeaderCodec` and `EpicHeaderStore` (the closest codec and store of this repository), `JobRecordStore`, `SchemaValidation` (test scope: `pm-core/src/test/java/de/planmarshall/core/SchemaValidation.java`; `com.networknt:json-schema-validator` is a test dependency of `pm-core/pom.xml`) and Store Schemas § Findings Ledger Record (Versioned lines: the current record of a finding is the last readable line with its `finding_id`); say in the note that no codec and no ledger of findings exist and that no production schema validator exists. (b) `FindingCodec` (in `core.findings`, JSON only, a strict codec: the closed member list in schema order, the required members, the schema's rules enforced by hand, an unknown or malformed member refused; no production schema validator is added) and `FindingLedger` (in `core.store`, over `JsonlStoreFile`: append the full record with a new `updated_at`, read the current record of a finding, read the history) with a generator in `pm-core:tests`. The schema is pinned to the codec in test scope through `SchemaValidation`: every document the codec writes validates, every refusal of the codec is a document the schema refuses, and the check fails when the codec or the schema changes alone; the schema is never consulted at run time. (c) The tests: a round trip of every member, the new ones included; a record the strict codec refuses is not written; the test-scope schema check; the last readable line is the current record and an unreadable last line falls back to the previous one; each fails at `820d9a5c` (no such class), with a failing run id. The ledger's file location is the scope's `findings.jsonl` as Filesystem Layout states it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging
   - Persona: implementer
3. **Located finding grounding at filing (tests first, R10).** (a) Verify first: read Store Schemas § Located Finding Grounding, `PM-WATCH-STORE-57`, `GitOperations.readFile` and `ReadFileInput` (`cache`, `commit`, `path`); say in the note whether the read of a blob at a commit can be addressed at a worktree's git directory (HYPOTHESIS below) and whether `PLAN-PV-01` deliverable 3 (the blob read of a path at a revision of a project repository) has landed. (b) A port in `core.findings` reads a file's lines at a commit (its adapter, over `PLAN-PV-01` deliverable 3, is owed to `plan-marshall-mcp`; the seam is tested over the port with EasyMock); `FindingGrounding` refuses, with `invalid_link_args` naming the finding and the cause, a finding of source `self_review`, `security_audit`, `code_review` or `qgate` whose `file_path` does not exist at its `raised_at_head`, whose `line` lies beyond the file's last line there (a file without a final newline accepts its last line; the line count follows the line-ending rule the finding was cited under), or whose `security.ingress` fails the same way; a finding without `file_path` is not checked; a refusal files nothing. (c) The tests, one per case of `PM-WATCH-STORE-57` with its matched controls (a file deleted in the working tree after `raised_at_head` is filed; no `file_path` is filed), each failing at `820d9a5c`, with a failing run id. `PM-WATCH-STORE-57` is deleted where its guard is covered, else rewritten to the part owed to the adapter.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The disposition write seam (tests first, R10) and the statements.** (a) Verify first: read Store Schemas § Server-Written Resolution, § Closed Suppression Reason and § A `FIX` Reply Follows the Fix, Phase Workflows § Normative Step Catalogue (Unified Triage row, "checked at the write seam"), `Disposition`, `Resolution`, `SuppressReason`, `ScopeClass`, `JobRecord` and `PM-WATCH-PHASE-33`; say in the note what "the finding's own detail classification" is in a record that has no `detail` member (HYPOTHESIS below). (b) `DispositionSeam` over a stored `Finding` and a submitted disposition: refuses with `invalid_link_args` naming the finding a `SUPPRESS` without a reason or one whose reason contradicts the record (`claim_refuted` only with an `evidence.ref` that is a job of the plan executed at or after `raised_at_head`, resolved through a port over the job records; `duplicate` only where the named finding shares `file_path` and `line` or `rule_id` and is not itself a duplicate), derives `resolution` by the specification's table (`fixed`, `rejected`, `suppressed`, `accepted`, `taken_into_account`, `pending`), and reports a `FIX` reply as not transmittable until the finding resolves `fixed`. The rules that need delivered skills or git attributes (`rule_exception`, `generated_code`) are ports whose adapters are owed. (c) The tests: a contradicting disposition refused with the finding named and the matched control of a consistent one written (`PM-WATCH-PHASE-33`); `claim_refuted` with a resolvable job id resolves `rejected` and a `file:line` reference resolves `suppressed`; a `FIX` transmits nothing before `fixed`; each fails at `820d9a5c`, with a failing run id. `PM-WATCH-PHASE-33` is deleted with its inbound references, `PM-WATCH-STORE-31` rewritten to its remainder. `core-findings.adoc`, an ADR for the write seam and for the ledger placement, the `doc/Traceability.adoc` rows and the two package files `doc/plans/remediation-units.adoc` and `doc/plans/security-audit-and-code-scanning.adoc` state what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The review-bot rate-window claims (tests first, R10, R14) and their statements.** (a) Verify first: read Store Schemas § Machine Lease Stores (`review-bot-windows.json`, `store-schemas/13-leases-integrity-testing.adoc:31`, and its lock `locks/review-bot.lock`, `:103`), Phase Workflows § Refusals & Rate Windows items 4 to 6 and 10 (`phase-workflows/05-finalize-review-metrics-descriptor.adoc:69-71`, `:75`), Timeouts § Review-Bot Rate Windows (`timeouts/01-job-budgets-and-waits.adoc:261-269`), `LockKey.reviewBotWindows` (`LockKey.java:318`), `LeaseStore`, `ModelSlotStore` and `ModelSlotCodec` (the closest machine store whose document holds more than the common lease), `review-bot-registry.schema.json` (`trigger_semantics`, `rate_interval_seconds`, `attempt_ceiling`) and `PM-WATCH-PHASE-27`; say in the note that only the lock key and its test exist, and no store, codec or decision of the windows. (b) `ReviewBotWindowStore` (name at outline) in `core.store` with a strict codec over `state/review-bot-windows.json` under `locks/review-bot.lock`, `format_version` 1 (R13): a window keyed by `<org>/<bot_kind>` holds `owner`, `claimed_at`, the absolute `reset_at`, `attempts` keyed by `(repository, pr_number, bot_kind)` and `answers_trigger_id`; every update is one short transaction; a contended claim returns `reason`, `holder` and `seconds_remaining`. The pure decisions beside it: `reset_at` is the published and parsed ETA (a floor to re-check, which beats every derived value), else `claimed_at + rate_interval_seconds`, else the compiled floor `3600`; a detected but unparsed ETA records `eta_unparsed` and falls back to the interval; no trigger is allowed inside a closed window; re-reading the same refusal (the same `answers_trigger_id`) never restarts a window already waited out; the remainder of a wait is computed from `reset_at`, so a restart resumes it; the triggers per `(repository, pr_number, bot_kind)` stop at `attempt_ceiling` (compiled default `6`), where the bot resolves `unproven`; a bot registered `trigger_semantics: auto_on_push` is never allowed a trigger. The registry fields enter as values (the registry reader is `PLAN-CL-54` deliverable 4's; no edge). (c) The tests: a trigger refused inside a closed window and allowed at `reset_at`; the ETA beating `claimed_at + rate_interval_seconds` and the floor, and the floor `3600` for a record without an interval; `eta_unparsed` recorded and falling back; the same refusal re-read not restarting the window; a store closed and reopened resuming the remainder; the attempt ceiling reached giving `unproven`, one pull request's attempts not counted against another's; `auto_on_push` never triggered; a contended claim with its holder and remainder; each failing at `820d9a5c` (no class), with a failing run id. `PM-WATCH-PHASE-27` is rewritten to its remainder (the matrix's `refused_awaitable` routing where `PLAN-CL-54` deliverable 3 has not covered it, the posting of a trigger and the wait past the ETA recorded with a reason, owed to `plan-marshall-mcp`); `core-store.adoc`, an ADR in `core-store` and the `doc/Traceability.adoc` row state what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1: the parity test is enabled and green, and the record carries every schema member; the decision on `evidence.class` is in an ADR.
- D2: the record round-trips through the strict codec, the schema is pinned to the codec by the test-scope check, and the ledger returns the current record, each shown by a test that fails at `820d9a5c` with a failing run id; no production schema validator is added.
- D3: every case of `PM-WATCH-STORE-57` is refused or filed as stated, with its matched control.
- D4: the contradiction, the `claim_refuted` resolution and the `FIX` gate are shown by tests that fail at `820d9a5c`; the two watch items are deleted or rewritten as stated.
- D5: no trigger inside a closed window, the ETA's precedence over the derived values and the floor, the unrestarted window, the resumed remainder and the attempt ceiling are each shown by a test that fails at `820d9a5c` with a failing run id; `PM-WATCH-PHASE-27` is rewritten to its remainder, not deleted.
- **No claim that outruns the evidence:** a Done-when met by form (a fixture the code cannot fail) is reported as met by form; what only the assembly can wire (the commit reader, the filing path, the posting of a trigger against the window claim) is listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the severity cap and the calibration facts' checks (`PLAN-CL-58`), the six remediation units and their call sites (`PLAN-CL-41`, `PLAN-CL-44`), the Q-Gate's calls into the seam (`PLAN-CL-44`), the code scanning provider (`PLAN-PV-06`), every provider's `FindingResponder` and the change ledger's attribution (`introduced_by`, `PM-WATCH-PHASE-116`, `-126`: no part of the seam).
- Owed outside: the commit-file adapter (over `PLAN-PV-01` deliverable 3), the filing route and the wiring of the seam: `plan-marshall-mcp`; the delivered-skills adapter of `rule_exception`: `plan-marshall-mcp`; the posting of a review trigger against the window claim of deliverable 5 and the record of a wait past the ETA: `plan-marshall-mcp`.
- Operator decisions still owed (R07): none. The findings ledger lives in `core.store`, at the scope's `findings.jsonl` as Filesystem Layout states it (Orchestrator (2026-12-11, grilling pass)).
- ADR rule: the next free number of `pm-core/doc/adr/core-findings/` and `core-store/` at outline time (R11); never assume a number.
- Orchestrator (2026-12-11, grilling pass 4, F-1, ~85 %): `FindingCodec` is a strict codec with no production schema validator (`SchemaValidation` and networknt are test scope); the schema is pinned to the codec by a test-scope check through `SchemaValidation`, as grilling pass 3, A-1 settled for the landing envelope.
- Orchestrator (2026-12-11, grilling pass 4, F-2, ~70 %): the commit-file adapter of deliverable 3's port is owed to `plan-marshall-mcp` over `PLAN-PV-01` deliverable 3 (the blob read at a revision); that wait does not hold the emit (H1).
- Operator (2026-12-11, grilling pass 4, J3): the review-bot rate-window claims of `review-bot-windows.json` (no trigger inside a closed window, the ETA's precedence, `attempt_ceiling`) are this plan's deliverable 5 (four deliverables become five); `PLAN-CL-54` rewrites `PM-WATCH-PHASE-27` to this remainder and never deletes it; `PLAN-CL-86` keeps only the pin of the floor `3600`.
- `format_version` stays 1; no other shipped `.schema.json` or `.properties` changes (deliverable 5 adds a schema file for `review-bot-windows.json` only if the outline finds the other machine lease stores carry one; at `5e1cef34e` `ModelSlotStore` has none). No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: `Finding` has 39 components and none of `submittedSeverity`, `security`, `reading`, `ruleId`, `domain` (`Finding.java:80-119`); the schema holds `submitted_severity` (`finding-record.schema.json:63`), `security` (`:64`) and `reading` (`:121`) and neither `rule_id` nor `domain`.
- OBSERVED: the parity test is disabled with the reason "re-enabled by the work package security-audit-and-code-scanning" (`FindingSchemaParityTest.java:143-146`); `evidenceClassListsNoRemovedValue` asserts `none` stays (`:206-218`).
- OBSERVED: no findings codec or ledger exists in `pm-*/src` (`grep` for `FindingCodec`, `FindingStore`, `findings.jsonl` finds only `AuditEventTest` and `JsonlStoreFileTest`); `core-findings.adoc:34` states "It has no codec".
- OBSERVED: `GitOperations.readFile(ReadFileInput)` reads a blob at a commit of a cache repository (`GitOperations.java:163`); `JobRecord` and `JobRecordStore` exist (`JobRecordStore.java:71`).
- OBSERVED: the specification names `rule_id` as the second key of the triage grouping and of the `duplicate` check (`state-catalogue/08-remediation-units.adoc`, Store Schemas § Closed Suppression Reason) without the record holding it.
- HYPOTHESIS: `rule_id` and `domain` are members of the finding record; the schema is the single statement and lacks them (verify first in Store Schemas and the producers' descriptors; if the specification places them elsewhere, the grouping key is read from there and deliverable 1 does not add them).
- HYPOTHESIS: "the finding's own detail classification" means the combination of `disposition`, `suppress_reason`, `evidence` and `scope_class` (the record has no `detail`); verify first, and if the specification reads otherwise, `PM-WATCH-PHASE-33` is rewritten to the part it cannot yet guard.
- HYPOTHESIS: `GitOperations.readFile` can be addressed at a worktree's git directory; verify first. Either way the port's adapter is owed to `plan-marshall-mcp` (over `PLAN-PV-01` deliverable 3, F-2) and the seam is tested over the port only.
- OBSERVED (2026-12-11 at `5e1cef34e`): no production schema validator exists: `SchemaValidation` is in `pm-core/src/test/java/de/planmarshall/core/SchemaValidation.java` and `com.networknt:json-schema-validator` is `test` scope (`pm-core/pom.xml:85-88`).
- OBSERVED (2026-12-11 at `5e1cef34e`): of the review-bot windows only the lock key exists (`LockKey.reviewBotWindows`, `LockKey.java:318`; `LockKeyTest.java:116-117`); no store, codec or decision reads or writes `review-bot-windows.json` in `pm-*/src/main`; the registry schema holds `trigger_semantics`, `rate_interval_seconds` and `attempt_ceiling` (default `6`) (`review-bot-registry.schema.json:18`, `:43-44`); `ModelSlotStore` has no schema file of its own.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/findings/Finding.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/FindingCodec.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/findings/FindingGrounding.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/findings/CommitFileReader.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/findings/DispositionSeam.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/findings/package-info.java`
- `pm-core/src/main/java/de/planmarshall/core/store/FindingLedger.java` (new)
- `pm-core/src/main/resources/de/planmarshall/core/findings/finding-record.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingCodecTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingGroundingTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/findings/DispositionSeamTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/FindingLedgerTest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewBotWindowStore.java` (new, name at outline; deliverable 5)
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewBotWindowCodec.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewBotWindows.java` (new, name at outline; the pure decisions)
- `pm-core/src/test/java/de/planmarshall/core/store/ReviewBotWindowStoreTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/ReviewBotWindowsTest.java` (new)
- `pm-core/src/main/resources/de/planmarshall/core/store/review-bot-windows.schema.json` (new, only if the outline finds the machine lease stores carry a schema file; with its parity test)
- `pm-core/doc/adr/core-store/NNN-the-review-bot-windows-are-a-machine-lease-store.adoc` (new; number at outline, R11)
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/FindingGenerator.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java`
- `pm-core/doc/developer/core-findings.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-core/doc/adr/core-findings/NNN-the-disposition-seam-derives-the-resolution.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-store/NNN-the-findings-ledger-reads-the-last-readable-line.adoc` (new; number at outline, R11)
- `doc/specification/store-schemas/03-findings-and-review-records.adoc`
- `doc/implementation-watch/store-schemas.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/remediation-units.adoc`
- `doc/plans/security-audit-and-code-scanning.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/04-finalize-step-bands.adoc`, `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`, `doc/specification/store-schemas/13-leases-integrity-testing.adoc`, `doc/specification/timeouts/01-job-budgets-and-waits.adoc`, `pm-core/src/main/java/de/planmarshall/core/store/LockKey.java`, `pm-core/src/main/java/de/planmarshall/core/store/ModelSlotStore.java`, `pm-core/src/main/resources/de/planmarshall/core/findings/review-bot-registry.schema.json`, `pm-core/src/test/java/de/planmarshall/core/SchemaValidation.java`, `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: `PLAN-PV-01` deliverable 3 (the blob read at a revision) for the owed commit-file adapter of deliverable 3; it does not hold the emit (H1): the seam reads through its own port, tested with EasyMock. Nothing else in the other repositories is needed to build the seam and the window claims.
- Gate for `PLAN-CL-41`, `PLAN-CL-44`, `PLAN-CL-52` and `PLAN-CL-58`: they call into the seam and the record. Run it first of `WS-09`.
- `PLAN-CL-54` deliverable 4 (the registry reader) is no prerequisite: deliverable 5 takes the registry fields as values; `PLAN-CL-54` deliverable 3 rewrites `PM-WATCH-PHASE-27` to deliverable 5's remainder (J3), whichever lands first.
- `PLAN-CL-52` follows this plan (Operator (2026-12-11, grilling pass 2, H22)): both edit the finding schema (`finding-record.schema.json`), `PLAN-CL-52` adding the member for a surviving mutant's producer and class.
- Overlaps: `finding-record.schema.json`, `FindingPhase` and `FindingSchemaParityTest` are shared with `PLAN-CL-40` (the phase value of the sanity check) and with `PLAN-CL-52` (its dependent, H22); `CoreGenerators` with every plan that adds a generator; `doc/plans/remediation-units.adoc` with `PLAN-CL-41`; `PM-WATCH-PHASE-27` in `doc/implementation-watch/phase-workflows.adoc` with `PLAN-CL-54` (each rewrites its own half, J3); the compiled floor `3600` with `PLAN-CL-86` (its pin, J3); `core-store.adoc` with every `core.store` plan. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-51-findings-seam-and-security-members.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
