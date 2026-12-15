# PLAN-CL-91: Epic message identity: duplicates and the raw-text fallback

epic: pm-mcp-core-closure
workstream: WS-02-epic-ledger-records
lane: runbook
package: epic-message-identity-duplicates-and-fallback

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-91-epic-message-identity-duplicates-and-fallback.md` and is queued as one row file, `queue/PLAN-CL-91.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. **Staged on the operator's word of 2026-12-13** ("gather all current open issues, distribute them over one or two new plans to fix"), as the fix plan of the two findings the landing of PLAN-CL-06 reported (`landings/PLAN-CL-06.md`, L3-2 major and L3-1 minor; the archived spec is `plans/archive/PLAN-CL-06-epic-inbox-and-registers.md`).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R15, R18, R19, R20. (R10: each behaviour is proved by a test that fails first; R07: the operator decision below is asked at the outline, never assumed.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (exists; the message-log section is corrected) and the ADR directory `pm-core/doc/adr/core-store/` (ADR `101` is corrected in place where it states the fallback; a new ADR takes the next free number, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core` and `cui-testing` of the coding bundles; say in the first progress note which you read.

## Objective

The epic inbox and the plan mailbox are append-only JSONL logs folded by `MessageLog`, and their ids are allocated by `EpicLedgerIds`. Two behaviours of the merged code let the log lose or block messages without saying so. A second `message` event with an id already seen is folded into the first, so two ledger branches that each allocated `msg-0005` and were merged read as one message and one `processed` event closes both. And the raw-text fallback of `EpicLedgerIds` runs for any line without a top-level id, so one payload that carries a nested `message_id` such as `msg-99999999999999999999` makes every later allocation throw. Every plan that appends to the epic inbox or a mailbox builds on this code, and `PLAN-CL-11` (the review reads the registers) reads it; this plan is run before the first of them lands more writers.

## Provenance

- `landings/PLAN-CL-06.md` L3-2 (leaf: minor; orchestrator: **major**, graded up for the silent loss): `MessageLog.fold` adds a beginning event's id to a `HashSet` (`MessageLog.java:212`) and puts every event of one id in one list, so a duplicate is discarded and not detected. The `PM-WATCH-STORE-32` guard sentence ("a message event with an existing id is refused", `doc/implementation-watch/store-schemas.adoc:255`) was dropped from the watch with no read-side replacement.
- `landings/PLAN-CL-06.md` L3-1 (minor): the raw-text fallback of `EpicLedgerIds` runs for any line without a top-level id, not only an unparseable one (`EpicLedgerIds.java:73-80`), and `MessageLog.messageIdOf` shares it (`MessageLog.java:65`, its use in the fold). This contradicts the Javadoc, ADR `core-store/101` and the guide, and `EpicLedgerIdsTest.nestedIdentityIsIgnored` (`:130`) never reaches the fallback because its line has a top-level id.
- `landings/PLAN-CL-81.md` L3-1 (major, fail-open) and L3-2 (major, arguable), added on the operator's standing rule of 2026-12-13 (a leftover goes into a staged plan on a similar location): `LandingStore.find` and `contains` drop an unreadable line, so a corrupt landing line reads as absent (deliverable 3); `MailboxDelivery.originRefusal` skips the epic-ownership gate when the target's status is unreadable, where `OutboxSend` refuses (deliverable 4).
- `landings/PLAN-CL-81.md` L2-3 (major, false documentation claim): ADR `core-store/101` says "the deleted watch item" (rejected alternative 2), but `PM-WATCH-STORE-32` was narrowed, not deleted. Re-read at `e2505bb40` (2026-12-14): the ADR already cites the watch item by link (`101-...adoc:19-21`, "whose outbox-link half PLAN-CL-81 covered with `OutboxSendTest`"), so only the false sentence "the hazard the deleted watch item named" (`:56`) is still open. Deliverable 1 corrects that sentence and restores the guard sentence in the watch entry.
- Out of this plan: the other minors of the `PLAN-CL-06` and `PLAN-CL-81` landings stay in their records.

## Deliverables

Four deliverables (two were added on 2026-12-13 from the `PLAN-CL-81` landing), one commit per concern, tests first (R10). Each re-reads its points at the head of `main` first and says in its progress note what it found.

1. **A repeated message id is detected on the read side (tests first).** Make the fold refuse a second `message` event whose id is already known, and restore the guard sentence in `PM-WATCH-STORE-32`. **Operator decision owed (R07), asked at the outline with the options and a recommendation:** (A) the duplicate makes the log's state `unreadable` with the failing line, exactly as an out-of-order transition does today, so no `processed` event can close two messages and the repair is the operator's (the recommendation: ADR-019, and the fold already has this arm); or (B) the duplicate is quarantined: both messages fold to `unknown` and the rest of the log stays readable, with the duplicate named in the fold's result. The orchestrator's recommendation is (A), at about 70% confidence. The tests: a log holding two `message` events of one id folds as the chosen option says and names the failing line; the matched control is a log of distinct ids; a `processed` event after the duplicate does not close either message; a duplicate across the inbox and a mailbox is not a duplicate (the matched control, because each log is one fold). Documentation inside this deliverable: the guide's message-log section, the `PM-WATCH-STORE-32` entry, ADR `101` where it describes the fold, `doc/Traceability.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The raw-text fallback reads only a line that does not parse (tests first).** Change `EpicLedgerIds` so that `topLevelId` distinguishes a line that parses as a JSON object but holds no such member from a line that does not parse, and so that `highest` and `MessageLog.messageIdOf` take the fallback only for the second; a parsed object without a top-level id contributes no identity and never a nested one. One implementation shared by both callers, not a second copy. The tests, each of which fails at the drafting head: a line that parses and carries no top-level `message_id` but a nested `msg-99999999999999999999` leaves the next allocation at the next number and does not throw; the same line read by `messageIdOf` yields no id; the matched controls stay (an unparseable line still holds its number, so `a line the codec cannot read still holds its number` passes unchanged; a top-level id counts). `nestedIdentityIsIgnored` is extended with the case that reaches the fallback, not replaced. Documentation inside this deliverable: the Javadoc of `topLevelId`, the guide and ADR `101` where they state the fallback.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
3. The landing store answers indeterminate, never absent, when a line cannot be read (tests first). Added 2026-12-13 from the PLAN-CL-81 landing, L3-1 (major). (a) Verify first: re-read `LandingStore.find`/`contains` (`:96-107` at merge `b1bd1d555`), `append` (`:84`) and `LandingDelivery.reconcile` (`:228`) at the head of `main`. (b) `find` and `contains` take the readable records of `list()` and so drop a line the strict codec refuses; if the plan's own landing line is the corrupt one, `contains` answers false, `append` admits a second record for the plan and `reconcile` delivers the kept envelope again. Make the answer three-valued (found, absent, indeterminate): while the listing names an unreadable complete line, a plan not found among the readable records is indeterminate, never absent; `append` refuses on indeterminate with nothing written and `reconcile` skips the plan and reports it. The Javadoc of `find` and ADR `core-store/104` say what the code does (the ADR states that `list()` reports an unreadable line, which `contains` and `find` did not honour). (c) The tests, each of which fails at the drafting head: a store whose only line for the plan is corrupt answers indeterminate for the plan, `append` refuses and writes nothing, `reconcile` writes nothing and names the plan; the matched controls stay: a store with a corrupt line of another plan and a readable line of this plan answers found, a store with no corrupt line and no record answers absent and appends. Out of this deliverable: the unlocked `contains` check of `reconcile` (the PLAN-CL-81 landing's L3-7 minor) is taken here only if the three-valued answer already requires moving it under the lock.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
4. The mailbox delivery checks the epic ownership of an unreadable target as closed as the outbox does (tests first). Added 2026-12-13 from the PLAN-CL-81 landing, L3-2 (major, arguable). (a) Verify first: re-read `MailboxDelivery.originRefusal` (`:158-169` at merge `b1bd1d555`), `send` (`:102-109`) and `OutboxSend` (`:111-115`) at the head of `main`. (b) `originRefusal` returns no refusal when the target's status cannot be read, so the epic-ownership gate is skipped and the message is delivered; `OutboxSend` refuses the same case. The row, location and origin checks of `send` run before the lock is taken, with a window before `deliver`. **Operator decision owed (R07), asked at the outline with the options and a recommendation:** (A) an unreadable status is refused as `TARGET_UNDELIVERABLE` (the ownership of the target cannot be shown, ADR-019: absence of a fact is indeterminate, never ok), matching the outbox; or (B) the delivery stays open on an unreadable status because the specification's rule that no failure withholds delivery covers it, and the Javadoc and the developer guide say so. The orchestrator's recommendation is (A), at about 70% confidence. (c) The tests, each of which fails at the drafting head: with (A), a delivery to a target with an unreadable status writes nothing and answers the refusal; a readable status naming this epic still delivers, and one naming another epic still answers `EPIC_POINTER_MISMATCH` (matched controls); the checks that decide the refusal are repeated under the lock of the delivery, or the Javadoc names the window as accepted.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `5893ee879`); drop what a merge since settled and name the commit.
- D1: the chosen option is stated by the operator's selection (recorded in the progress note); a repeated message id is detected as that option says, and no `processed` event closes two messages; each new behaviour fails at the drafting head (a failing run id) and passes after; `PM-WATCH-STORE-32` carries the guard sentence again, and ADR `core-store/101` no longer calls that watch item deleted (the link it already carries stays).
- D2: a parsed line with only a nested identity yields none, in the allocator and in the fold; an unparseable line keeps its number; each new behaviour fails at the drafting head and passes after; the Javadoc, ADR `101` and the guide say what the code does.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` and `verify` of `pm-core` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready; D3: a plan whose landing line cannot be read is indeterminate in the landing store, never absent; `append` refuses and writes nothing, `reconcile` writes nothing and names the plan; the matched controls pass; each new behaviour fails at the drafting head (a failing run id) and passes after; the Javadoc and ADR `core-store/104` say what the code does; D4: the chosen option is stated by the operator's selection (recorded in the progress note); a delivery to a target whose status cannot be read is handled as that option says, in the mailbox and consistently with the outbox; each new behaviour fails at the drafting head (a failing run id) and passes after; the Javadoc and the developer guide say what the code does.

## Standing Constraints

- **Out of scope:** the message event schema and its codec, the register item fold (`EpicRegisterItemCodec`, ADR `core-store/103`), the allocation of item ids beyond the shared fallback of D2, the epic inbox writer in the orchestrator skill, and the minors of the `PLAN-CL-06` landing. A duplicate id that two branches wrote cannot be repaired by this plan; D1 reports it.
- **Owed outside:** the orchestrator skill's `inbox validate` (plan-marshall) does not read the engine's fold; if a duplicate is also to be refused there, that is a plan-marshall lesson, routed to its lessons inbox, not built here.
- **ADR rule:** the next free number in `pm-core/doc/adr/core-store/` at outline time and again before finalize (R11); never assume one. ADR `101` is corrected in place, with the correction stated in its text.
- No new hand-written double; EasyMock only. No dependency or plugin is added; no `pom.xml` edit. Format versions stay 1. Pre-1.0: no shim.
- Where the project analyses its pull requests with Sonar (`resolve` reports `sonar: configured`): an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`; a dismissal the run cannot transmit is a blocker. The merge gate reads the open-finding count at the head.

## Claim Labels

At HEAD `5893ee879` (origin/main at drafting). Labels: OBSERVED is VERIFIED by this drafting read.

- OBSERVED: `fold` keeps `known` as a `HashSet<String>`; a beginning event calls `known.add(event.messageId())` and its return value is not read, and every event of an id goes into one list `messages.computeIfAbsent(id, …)` — `pm-core/src/main/java/de/planmarshall/core/store/MessageLog.java:198-224`, the add at `:212`.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: MessageLog.fold known HashSet :199, add :211-212 return unread, one list per id :222; span :198-224 holds
- OBSERVED: the only out-of-order guard is `!known.contains(event.messageId())` for a non-beginning event, which sets `firstFailing` — `MessageLog.java:218-219`; no line sets it for a second beginning event.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: MessageLog.java:218-219 guard sits in the else branch for non-beginning events; the beginning branch never sets firstFailing
- OBSERVED: `highest` takes `decodedIdentity`, then `topLevelId(...).flatMap(numberOf)`, then `rawNumber(bytes, fallback)`; `topLevelId` returns `Optional.empty()` both for an unparseable line and for a parsed object without the member, so the third arm runs for both — `pm-core/src/main/java/de/planmarshall/core/store/EpicLedgerIds.java:73-80`, `:106-122`.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EpicLedgerIds highest arms :78-80, topLevelId :106-123 returns empty for not-an-object, IOException and no member; raw-text arm runs for both
- OBSERVED: `MessageLog.messageIdOf` calls the same `topLevelId` and then its own `MESSAGE_ID` regex on the whole line — `MessageLog.java` (the method after `belongsToVocabulary`), the pattern at `:65`.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: MessageLog.messageIdOf :274-279 uses topLevelId then MESSAGE_ID over the whole line; pattern :65; fold uses it at :207
- OBSERVED: `EpicLedgerIdsTest.nestedIdentityIsIgnored` appends a line whose top-level `message_id` is `msg-0001`, so it never reaches the fallback — `pm-core/src/test/java/de/planmarshall/core/store/EpicLedgerIdsTest.java:129-138` (the method `nestedIdentityIsIgnored` at `:131`).
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EpicLedgerIdsTest.nestedIdentityIsIgnored :129-138, top-level msg-0001 with a nested payload; citation corrected from :130-139
- OBSERVED: `PM-WATCH-STORE-32` ("Message id allocation never re-opens") exists in `doc/implementation-watch/store-schemas.adoc:263-276` (heading `:264`); the guard sentence the landing names ("a message event with an existing id is refused") is not in the entry, read again at `e2505bb40`: its Guard says two `outbox:send` calls yield two distinct `message_id` values and Remaining names the git merge of the ledger and a mailbox double append.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PM-WATCH-STORE-32 at store-schemas.adoc:263-276; the guard sentence about an existing id is absent; citation corrected from :255
- HYPOTHESIS: `MessageLog.fold` is reached by a single reader for both directions, so one change covers inbox and mailbox — verify-at-outline.
- Verify-first clause: read `MessageLog`, `EpicLedgerIds` and their tests at the head of `main` before naming the rule; if `PLAN-CL-81` (the mailbox seams, which may be running or landed) edits `MessageLog.java` or its tests, read its merged diff first and rebase this plan on it, because both change the fold. A refutation loops back to re-scope.

## Expected Surface

Declared by file.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/MessageLog.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/MessageLogTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/EpicLedgerIds.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/EpicLedgerIdsTest.java`
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `pm-core/doc/adr/core-store/101-the-epic-ledgers-append-only-logs-grow-through-the-shared-jsonl-path.adoc`
- HYPOTHESIS: `pm-core/doc/adr/core-store/NNN-a-repeated-message-id-is-a-fault-of-the-log.adoc` (new; the number is the next free one at outline: `112` at the head of 2026-12-14, and `core-store/` holds two files numbered `104`, the landing store and the pause, so the ADR `104` of deliverable 3 is the landing-store file)
- OBSERVED: `doc/implementation-watch/store-schemas.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `MessageEvent.java`, `MessageEventCodec.java`, `EpicRegisterItemCodec.java`, the schema files.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LandingStore.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/LandingStoreTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LandingDelivery.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/LandingDeliveryTest.java`
- OBSERVED: `pm-core/doc/adr/core-store/104-the-landing-store-is-a-plan-keyed-append-only-log.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/MailboxDelivery.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/MailboxDeliveryTest.java`

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: `doc/Traceability.adoc` and `pm-core/doc/developer/core-store.adoc` are edited by every plan of the store family; `PLAN-CL-81` (mailbox seams) may edit `MessageLog.java` and `MessageLogTest.java`, so run this plan after it lands or sequence it behind it; `PLAN-CL-11` reads the log.
- Adjacent to: the register item fold (ADR `core-store/103`), untouched.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-91-epic-message-identity-duplicates-and-fallback.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
