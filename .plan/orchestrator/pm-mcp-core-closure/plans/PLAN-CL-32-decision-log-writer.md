# PLAN-CL-32: The decision log writer and the one set of decider kinds

epic: pm-mcp-core-closure
workstream: WS-06-decisions-roles-qualification
lane: runbook
package: decision-log-renames (all four tasks and the close of the package: its refusal test, its index row and the deletion of its package file); decision-quorum-and-calibration (the record store its Task 5 writes into)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20. (R10: a record, its codec and the parity test change together and each claim is proved by a test that fails first; R13: the schema file is already shipped and stays byte-stable; R14: an append is made in the deciding transaction and survives a crash.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc`; ADR directory `pm-core/doc/adr/core-store/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Every decision a scope takes at a decision point is one line of the scope's `decision-log.jsonl`, in one format, whoever takes it. The schema of the record has shipped (`decision-record.schema.json`) and the entry's store has a file name for it, but no class writes or reads the log, and three plans wait for one: the decision unit's setup and entry scopes, the quorum's record, and a task's own calls. This plan builds the record and its codec, the log that appends it in the deciding transaction for the plan, the entry, the setup (workspace) and the epic scope, the facts snapshot of a judgment decision, the one closed set of decider kinds that the log, an intent record's choices and an intent amendment share, the typed status member `counters` with the allocator of the scope's identifiers, and the typed status member `amendments` with its `A-<n>` appender, through which every writer of an intent amendment (the operator's answer, the quorum, `replan.apply`) appends. It builds no decision point and no decider.

## Provenance

- New work: the owner register of the old epic lists the `decision-log.jsonl` record writer as unowned; it blocks `PLAN-V2-77 D4` and `PLAN-V2-295 D5` (regr-B).
- Package `decision-log-renames`: Task 2 (the decision log is written with the new names from the start) is deliverable 3; Task 1's code half (the decider kinds of an amendment's `source`) is deliverable 1; Task 4 (module documents name the decider kinds) is deliverable 4; Task 3 (`integrity_pause` named nowhere, and `integrity_hold` and `integrity_held` named by the package that builds them: the hold `integrity_hold` by `PLAN-CL-17`, the engine refusal `integrity_held` by `PLAN-CL-14` deliverable 5) has no code of its own here and closes as having no code, naming those two owners. The close of the package (the refusal test of an old stored amendment source `user`, `model`, `refutation`, the closing of Task 3, the index row set to `done` and the deletion of the package file `doc/plans/decision-log-renames.adoc`) is deliverable 4 (Operator (2026-12-11, grilling pass 2, H3); it was `PLAN-CL-01`'s D3 before).
- Carried watch: `PM-WATCH-DISP-46` (the decision log: one format, written in the deciding transaction).
- Not built here: the decision points themselves, each written by the state that takes the decision (`PLAN-CL-34`, `PLAN-CL-37`, `PLAN-CL-48`, the engine's rules), and the producers of `corrected` lines (`answered_differently` by `PLAN-CL-34` deliverable 1 and `PLAN-CL-37` deliverable 5, `reverted` by `PLAN-CL-37` deliverable 5, `replanned` by `PLAN-CL-43` deliverable 4; grilling pass 5, M4); this plan builds the form of a correction line only. Owed outside: the decision export to the corpus (`pm-operator decision-log export`, `doc/specification/model-work/11-decision-records.adoc:249`) and the binding of the resource `pm://plan/{plan_id}/decision-log` (Task 2 of `decision-log-renames`), whose engine read is deliverable 3's fail-closed read, both owed to plan-marshall-mcp.

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The one closed set of decider kinds and the typed `amendments` member (tests first, R10).** (a) Verify first: read `IntentRecord.Decider` (four values: `operator`, `quorum`, `role`, `fact`), `IntentCodec`, `ClarifiedRequestRenderer`, `BuilderCheck`, the Decider Kind section of `store-schemas/18-decision-records.adoc`, the `amendments[].source` enum of `status.schema.json` (`:357-375`), and how `WorkflowStatus`/`WorkflowStatusCodec` keep `amendments` today (retained untyped, `WorkflowStatusCodec.java:172`). (b) One type holds the five kinds `operator`, `quorum`, `role`, `server_rule` and `fact`; each record admits its own subset (the decision log: every kind but `fact`; an intent choice and an amendment: `operator`, `role`, `quorum`, `fact`), and a value outside the subset is refused naming it. That type replaces `IntentRecord.Decider` (no mapping, no second type; pre-1.0), and `IntentCodec`, `ClarifiedRequestRenderer` and `BuilderCheck` name it; one ADR records it. The old stored names `user`, `model` and `refutation` are read by no reader (ADR `core-store/081`). (c) The typed status member `counters` (the scope's identifier counters of `status.schema.json:216`, retained untyped at the head) with its allocator: every counted kind of the schema is read and written strictly, and the next identifier of a kind is counter + 1, allocated and counted as a target of the caller's `ScopeTransaction`, so a rolled-back transaction leaves the counter unchanged and an identifier that committed is never reused (`amendment_id` and `decision_id` are the kinds this plan allocates). (d) The typed status member `amendments`: a record of one amendment (`amendment_id`, `at`, `phase`, `source` of the amendment subset of the new type, `question_id`, `text`, `supersedes`, `changes`) read and written strictly by `WorkflowStatusCodec` as a typed member of `WorkflowStatus` (no longer retained text), and the appender that adds one amendment as a target of the caller's `ScopeTransaction`, taking the next `A-<n>` from the allocator's `amendment_id` counter; `supersedes` names an amendment the status holds; `changes` holds `AC`/`DC`/`CN`/`NG` ids or `null`. Every writer of an intent amendment (`PLAN-CL-34`'s operator answer, `PLAN-CL-37`'s quorum, `PLAN-CL-43`'s `replan.apply`) appends through this appender; none has its own writer. `WorkflowStatusSchemaParityTest` keeps the records, the codec and `status.schema.json` (byte-stable) in step. (e) Tests that fail at the head: `server_rule` is a kind, `fact` is refused by the log's subset and `server_rule` by the intent's, the old names are refused with the value named; `counters` round-trips and an unknown kind or a negative value is refused naming it; an allocation in a rolled-back transaction leaves the counter unchanged and the next committed allocation takes counter + 1; an amendment round-trips through `WorkflowStatusCodec` and a source outside the subset is refused by the codec naming it; the appender takes `A-1`, `A-2` in order and refuses a `supersedes` the status does not hold.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The decision record and its codec (tests first, R10).** The record in its two forms, `decided` and `corrected`, with the members and the conditional requirements of the schema (`decision_id`, `state_id` (required for `decided`, `decision-record.schema.json:107`), `decision_point` of the closed form, `subject`, `decision_kind` of the nine kinds, `decider` with the members its kind admits (a quorum's `votes` are `List<DecisionVote>`, the type `PLAN-V2-23` shipped in #850; no new vote type) and the operator answer's `channel`, `device_id`, `answer` and `after_chat` (written as the shipped boolean or null, Operator decision (2026-12-11, grilling G7)), `evidence`, `options`, `confidence`, `measurements` with threshold and source, `choice`, `reason`, `rationale`, `head_sha`, `follows`, `declaration_digest` (`:52`, a `question.adjudicate` record's, which `PLAN-CL-37` deliverable 5 writes); and a correction's `cause`, `ref`), a record of four or more components carrying `@Builder`; a strict codec that refuses an unknown member, a member of the other form and a missing required member naming it; a schema parity test that reads `decision-record.schema.json` (the file stays byte-stable) and fails when the record or the codec departs from it. Tests that fail at the head (no record, codec or parity test exists): a round-trip per form and per decider kind, each refusal, the `@Builder` contract test, and the parity test.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The decision log, appended in the deciding transaction (tests first, R10, R14).** A log of one scope, modelled on `QuestionLog`: an append adds its lines as targets of the caller's `ScopeTransaction`, so a decision that took effect has its record and a rolled-back transaction leaves none. The scope-wide identifier `D-0001` is the next value of the scope's `decision_id` counter, taken through deliverable 1's allocator in the same transaction (a committed identifier is never reused; a rolled-back append leaves the counter unchanged); a pending entry, which has no status and no `counters`, takes the highest identifier its own log holds plus one; a `corrected` line names a decision the log holds and carries no identifier of its own; `follows` names a decision the log holds; a log that holds a line refused when read refuses every append (fail closed, as `QuestionLog` does), and a read reports a torn tail and refused lines with their line numbers while the lines around them stay readable; this read is the engine read of the resource `pm://plan/{plan_id}/decision-log` (Task 2 of the package; the binding of the URI is the assembly's, owed to plan-marshall-mcp). The scopes are the plan (`plans/<plan_id>/`), the epic (`epics/<epic_id>/`), the workspace (the project's setup) and a pending entry (`pending/<entry_id>/decision-log.jsonl`, named `PendingEntryStore.DECISION_LOG`); the entry's log is copied into the plan's scope at creation as `PendingEntryCreation` already does; the copied ids are kept and the new scope's `decision_id` counter is set at creation to the highest copied identifier, so the next append continues after it (Operator decision (2026-12-11, grilling G12)). Tests that fail at the head: an append per scope, the counter across appends and across a rolled-back transaction (unchanged by the rollback), the entry's next identifier from the highest in its log, each refusal, the fail-closed read, the crash between the target and the commit, the entry copy keeping its lines and ids with the plan's counter set to the highest copied one, and the first append after a copy taking the id after it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The facts snapshot of a judgment decision, the statements and the close of `decision-log-renames` (tests first, R10, R01).** The facts of a judgment decision are written once per distinct content to `decision-facts/<facts_digest>.toon` of the scope's store, where the digest is the SHA-256 of the canonical TOON text the file holds; the file is immutable, an existing file is never written again, a snapshot of a task that closed without a decision is kept, and the record's `evidence.facts_digest` names it. The developer guide entry of the log and its record, one ADR per design decision (the one decider type, the counter, the entry copy), the `doc/Traceability.adoc` section of `PM-WF-19`, which this plan creates (`[#PM-WF-19]` between `PM-WF-18` at `:1006` and `PM-WF-20` at `:1036`; it does not exist at `5e1cef34`, R08; `PLAN-CL-34` and `PLAN-CL-37` append to it), and the disposition of `PM-WATCH-DISP-46` (deleted where a named test covers its guard, otherwise amended to name what is owed) are written with their code. The close of the package `decision-log-renames`: the refusal test runs against the real reader, `WorkflowStatusCodec` with the typed `amendments` member of deliverable 1: a test `StatusAmendmentSourceTest` (a) reads, through `WorkflowStatusCodec`, a status document whose amendment `source` is each of `user`, `model`, `refutation` and is refused naming the value; (b) accepts each of `operator`, `role`, `quorum`, `fact` as the matched positive control; (c) pins the `amendments[].source` enum of `status.schema.json` to the wire names of the amendment subset of the type that replaces `IntentRecord.Decider` (deliverable 1), derived from that type at run time. Then Task 3 is closed as having no code here, naming its owners (the hold `integrity_hold`: `PLAN-CL-17`; the refusal `integrity_held`: `PLAN-CL-14` deliverable 5), the row of `decision-log-renames` in `doc/plans/README.adoc` is set to `done` without a link, the package is dropped from every dependency column of the index that names it, and the package file is deleted. Tests that fail at the head: the snapshot is written once and a second write of the same content writes nothing, a different content writes another file, and the digest of the record names the file; `StatusAmendmentSourceTest` fails while the typed `amendments` member and the type of deliverable 1 do not exist.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1: the five kinds with their subsets and the refusals, shown by tests that fail at `d9f4aa11` (`server_rule` is not a kind there); the typed `counters` member with its allocator (a rollback leaves the counter unchanged) and the typed `amendments` member read and written by `WorkflowStatusCodec` with the `A-<n>` appender, shown by tests that fail at `d9f4aa11` (`counters` and `amendments` are retained untyped there); `WorkflowStatusSchemaParityTest` green with `status.schema.json` byte-identical (preserved).
- D2: the record, the codec and the parity test, shown by tests that fail at `d9f4aa11` (none exists); the schema file is byte-identical to its text at `d9f4aa11` (preserved).
- D3: the append, the counter and the fail-closed read, shown by tests that fail at `d9f4aa11`.
- D4: the snapshot written once, shown by a test that fails at `d9f4aa11`; `doc/Traceability.adoc` holds a `[#PM-WF-19]` section; `StatusAmendmentSourceTest`, through `WorkflowStatusCodec`, refuses the three old names naming each, accepts the four kinds, and pins the enum to the new type; Task 3 is closed naming `PLAN-CL-17` and `PLAN-CL-14` deliverable 5 as the owners of its names; the index row of `decision-log-renames` reads `done` with no link and `doc/plans/decision-log-renames.adoc` is deleted.
- **No claim that outruns the evidence:** a Done-when met by form and not by a failing run is reported as met by form; the decision points and their deciders are listed as owed to the plans that build them.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: every decision point and decider (a rule, a role, the quorum, the operator's answer), the corpus export, the question record's answer transaction (`PLAN-V2-23`, landed #850), the unit of the decision (`PLAN-CL-33`, `PLAN-CL-34`), the change of `after_chat` to `chat_id` with `turn_id` (`PLAN-CL-79` D5).
- Owed outside: the corpus export (`pm-operator decision-log export`) and the binding of `pm://plan/{plan_id}/decision-log` (its engine read is deliverable 3's), owed to plan-marshall-mcp.
- `PLAN-V2-23` landed (#850, merge `62684419`): it edited `QuestionRecord`, `QuestionRecordCodec`, `pm-core/doc/developer/core-store.adoc` and `doc/Traceability.adoc` and added the answer transaction that names a decision by id; re-read them at the head of `main`.
- `after_chat` (Operator decision (2026-12-11, grilling G7)): this plan writes the shipped boolean (or null) of `decision-record.schema.json:43` and keeps the schema byte-stable, although `model-work/11:40` says `chat_id` with `turn_id` and the landed question line carries a `ChatReference`; `PLAN-CL-79` D5 changes the member. No reconciliation of schema and text is done here.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass 2): deliverable 1 replaces `IntentRecord.Decider` with the one new type; no mapping and no second type (pre-1.0, no shim).
- Operator (2026-12-11, grilling pass 2, H3): deliverable 4 owns the close of the package `decision-log-renames`, including the refusal test that was `PLAN-CL-01` D3: `StatusAmendmentSourceTest` refuses `user`, `model`, `refutation`, accepts `operator`, `role`, `quorum`, `fact`, and pins the enum to the wire names of the new type. The index row is set to `done` without a link and the package file is deleted. (Its reader is set by grilling pass 3, C-2/E-3, below.)
- Orchestrator (2026-12-11, grilling pass 3, C-2/E-3, ~85 %): this plan owns the typed status member `amendments` (the record, its codec in `WorkflowStatusCodec`, the `A-<n>` appender with the `amendment_id` counter, `supersedes`, `changes`, and the source subset of its new decider type), folded into deliverable 1; the deliverable count stays 4. `PLAN-CL-34` (operator amendments), `PLAN-CL-37` (quorum amendments), `PLAN-CL-43` (`replan.apply`) and `PLAN-CL-83` append through it and build no writer of their own. Deliverable 4's `StatusAmendmentSourceTest` runs against this real reader, not against `SchemaValidation`.
- Orchestrator (2026-12-11, grilling pass 4, C-6, ~70 %): Task 3 of `decision-log-renames` closes here as having no code, naming its owners: the hold `integrity_hold` is `PLAN-CL-17`'s and the engine refusal `integrity_held` is `PLAN-CL-14` deliverable 5's.
- Orchestrator (2026-12-11, grilling pass 4, C-11, ~75 %): deliverable 1 types the status member `counters` with its allocator (counter + 1 in the caller's transaction; a rollback leaves the counter unchanged, a committed id is never reused); a pending entry's next decision id is the highest in its log plus one, and a plan's `decision_id` counter is set at creation to the highest copied id.
- Orchestrator (2026-12-11, grilling pass 4, C-12, ~85 %): `PLAN-CL-83` is no appender of intent amendments; the appenders are `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-43`. The tests the decider type replacement and the entry copy touch are in the Expected Surface (`BuilderCheckTest`, `ValidationFixtures`, `IntentSchemaParityTest`, `IntentRecordBuilderContractTest`, `PendingEntryCreationTest`). This narrows the grilling-pass-3 C-2/E-3 entry above.
- Orchestrator (2026-12-11, grilling pass 4, B-27, ~90 %): `PLAN-CL-79` builds on this plan (its deliverable 5 changes `after_chat` in the record this plan builds). Since grilling pass 5 (L-8) it also builds on `PLAN-CL-34`, whose answer transaction writes the member.
- Orchestrator (2026-12-11, grilling pass 3, C-10, ~90 %): deliverable 2's `decider.votes` is `List<DecisionVote>` (shipped by #850); no new vote type.
- ADR rule: the next free number of `pm-core/doc/adr/core-store/` at outline time (R11); never assume a number.
- No backward-compatibility shim before 1.0: a stored old name is refused, not mapped.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the writer covers the epic scope as well as the plan, entry and setup scopes (~70 %).

- Carry note (2026-12-11): `decision-record.schema.json:43` keeps `after_chat` boolean or null while `model-work/11:40` says `chat_id` with `turn_id`; the landed question line carries a `ChatReference` (predecessor landing analysis, 2026-12-11, `.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/landings/PLAN-V2-23.md`). Settled by grilling G7 above: the boolean is written here, `PLAN-CL-79` D5 changes it.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: no class `DecisionRecord`, `DecisionRecordCodec` or `DecisionLog` exists in `pm-*/src/main`; `decision-record.schema.json` (110 lines) is read by `RemovedSchemaMembersTest.java:398` only, and `PendingEntryStore.DECISION_LOG = "decision-log.jsonl"` (`PendingEntryStore.java:75`) names the entry's file.
- OBSERVED: `IntentRecord.Decider` has four values, `operator`, `quorum`, `role`, `fact` (`IntentRecord.java:488-496`) and no `server_rule`; the schema's `decider.kind` enum is `server_rule`, `role`, `quorum`, `operator` (`decision-record.schema.json`, `$defs.decider`).
- OBSERVED: `status.schema.json` `amendments[].source` is `operator`, `role`, `quorum`, `fact` (`status.schema.json:368`); no code reads an amendment's source (the member is retained text: `WorkflowStatusCodec.java:172` lists `amendments` among the retained members; re-confirmed at `origin/main` `5e1cef34`).
- OBSERVED (`origin/main` `5e1cef34`): `status.schema.json:216-236` declares `counters` (one integer per counted identifier kind, `amendment_id` and `decision_id` among them; counter + 1 allocated in the same transaction, never decremented); `WorkflowStatusCodec` lists `counters` in `MEMBERS` but not in `TYPED_MEMBERS` (`WorkflowStatusCodec.java:169`, `:178`), and no class allocates from it; `QuestionLog` allocates no counter.
- OBSERVED (`origin/main` `5e1cef34`): `IntentRecord.Decider` is used by the tests `IntentRecordTest`, `IntentFixtures`, `IntentSchemaParityTest`, `IntentRecordBuilderContractTest`, `BuilderCheckTest` and `ValidationFixtures`.
- OBSERVED: `DecisionVote` (`pm-core` `core.store`, `DecisionVote.java:41`) and `DecisionSupport` exist (#850); `WorkflowStatusSchemaParityTest` exists.
- OBSERVED: `QuestionLog` is the pattern: appends as targets of a `ScopeTransaction`, a fail-closed read, a torn tail and refused lines reported (`QuestionLog.java`); `PendingEntryCreation` copies the entry's decision store at creation (`PendingEntryCreation.java:52`).
- HYPOTHESIS: `PLAN-V2-23` (landed #850) added no decision-log writer (its diff names `DecisionAddress`, `DecisionBlocks`, `DecisionPart`, `DecisionStructure`, `DecisionSupport`, `DecisionVote` and `OptionSupport` only); verify-first at the head of `main`.
- HYPOTHESIS: the canonical TOON text for the facts digest is producible with `core.toon`; verify first (deliverable 4).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/DeciderKind.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/store/IntentRecord.java`
- `pm-core/src/main/java/de/planmarshall/core/store/IntentCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ClarifiedRequestRenderer.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/validation/BuilderCheck.java`
- `pm-core/src/main/java/de/planmarshall/core/store/DecisionRecord.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/DecisionRecordCodec.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/DecisionLog.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/DecisionFacts.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryCreation.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java` [the typed `amendments` member]
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java` [the typed `amendments` member]
- `pm-core/src/main/java/de/planmarshall/core/store/Amendment.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/store/AmendmentAppender.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/store/IdentifierCounters.java` (new, name at outline; the typed `counters` member and its allocator)
- `pm-core/src/test/java/de/planmarshall/core/store/IdentifierCountersTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/AmendmentAppenderTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/IntentSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/IntentRecordBuilderContractTest.java`
- `pm-core/src/test/java/de/planmarshall/core/spi/validation/BuilderCheckTest.java`
- `pm-core/src/test/java/de/planmarshall/core/spi/validation/ValidationFixtures.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PendingEntryCreationTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/DeciderKindTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/DecisionRecordCodecTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/DecisionRecordSchemaParityTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/DecisionRecordBuilderContractTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/DecisionLogTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/DecisionFactsTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/IntentRecordTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/IntentFixtures.java`
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/DecisionRecordGenerator.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java`
- `pm-core/doc/developer/core-store.adoc`
- `pm-core/doc/adr/core-store/NNN-one-decider-kind-type-with-subsets-per-record.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-store/NNN-the-decision-log-appends-in-the-deciding-transaction.adoc` (new; number at outline, R11)
- `pm-core/src/test/java/de/planmarshall/core/store/StatusAmendmentSourceTest.java` (new)
- `doc/implementation-watch/model-work.adoc`
- `doc/plans/decision-log-renames.adoc` (deleted)
- `doc/plans/README.adoc` [the package's row]
- `doc/Traceability.adoc` [append]
- Read only: `pm-core/src/main/resources/de/planmarshall/core/store/decision-record.schema.json`, `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`, `pm-core/src/main/java/de/planmarshall/core/store/DecisionVote.java`, `pm-core/src/main/java/de/planmarshall/core/store/QuestionLog.java`, `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryStore.java`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. `PLAN-V2-23` landed (#850); re-read at the head of `main`.
- Overlaps: `pm-core/doc/developer/core-store.adoc`, `doc/Traceability.adoc`, `doc/implementation-watch/model-work.adoc` and the generator factory `CoreGenerators` with the other plans of the epic that extend `pm-core`; this plan owns `doc/plans/decision-log-renames.adoc` and its row (the close of the package, deliverable 4); `IntentRecord` with the epic-intent plans (`PLAN-CL-05`, `PLAN-CL-10`); `WorkflowStatus`/`WorkflowStatusCodec` with `PLAN-CL-83` (which types `worktree_path` and `remediation_cause` there) and the other plans that type a status member; `pm-core/src/test/java/de/planmarshall/core/spi/validation/ValidationFixtures.java` with `PLAN-CL-39` (deliverable 1 replaces `IntentRecord.Decider`, which the fixture imports at `:20` and uses at `:109` and `:126`; the later plan merges `main` first).
- `PLAN-CL-33`, `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-48` read the log this plan builds; `PLAN-CL-40`, `-41`, `-43`, `-55` and `-57` append records through ports they declare (no edge, G4); `PLAN-CL-44` declares no such port and returns its record contents for its caller to append (grilling pass 5, F-15); `PLAN-CL-34`, `PLAN-CL-37` and `PLAN-CL-43` append intent amendments through this plan's appender; `PLAN-CL-79` builds on this plan (its deliverable 5 changes `after_chat`; it also builds on `PLAN-CL-34`, grilling pass 5, L-8). `PLAN-CL-34` asserts the entry copy end to end and edits no `PendingEntryCreation` code (this plan's).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-32-decision-log-writer.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
