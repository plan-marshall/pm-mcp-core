# PLAN-V2-236: The closeout of PLAN-V2-216: the reservation of the entry form that six other copies of the id grammar do not apply, the boundary tests it lacks, and the sentences and comments the landing left stale

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: the three-layer analysis of the landing of PLAN-V2-216 (`landings/PLAN-V2-216.md`, #684 `3c3706ad`, the orchestrator's analysis of 2026-11-30, a read-only leaf whose points the orchestrator re-read at their lines): no blocker and no behaviour defect; the layer-1 to layer-3 leftovers and the lane's own residue (the `JobLogTest` detail wording), staged by the orchestrator as one small plan. PLAN-V2-216 was delivered as specified (answer A); nothing here reopens it.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-236-closeout-of-216-entry-form-reservation.md` and is queued as one row file, `queue/PLAN-V2-236.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R05, R06, R07, R08, R10, R11 (only if the answer is A: the ADR is amended), R12 (no log message is added), R14 (the specification, the ADR, the Javadoc and the test of the changed rule agree in one commit), R19, R20.

Plan parameters: R06 — developer documentation `pm-core/doc/developer/core-store.adoc`, `pm-runtime/doc/developer/runtime-question.adoc` and `pm-runtime/doc/developer/runtime-job.adoc`; ADR `pm-core/doc/adr/core-store/092` (amended, never replaced); layout WS-11. **Read the skills first (R20):** `java-core`, `javadoc`, `junit-core` and `cui-testing`, and `ref-asciidoc` of `pm-documents`. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-216 reserved the entry form (`ent-` and 8 to 32 lower-case hex digits) for a pending entry: `LockKey.plan`, `epic` and `mailbox` refuse it and the question reader tries the entry first. It was delivered as specified and the merged code has no defect the analysis could show. What it left: ADR 092 says no plan can be created that the reader cannot reach, while six other copies of the id grammar still accept the form; the refusal test pins one 8-digit value; and four statements and comments are stale or imprecise. This plan settles the first, pins the boundary, and corrects the rest. It adds no feature.

**Ask at refine (R07), ONE question, because the answer changes the file set:** do the six other copies of the grammar apply the reservation, or does the text state where it is applied? (A) *Apply it:* the six scope-id checks (`ActivityJournal.SCOPE_ID`, `QueueTaskRecord.Scope.SCOPE_ID`, `JobRecord.SCOPE_ID`, `WorkflowStatus.SCOPE_ID`, `WorkerState.PLAN_ID`, `PendingEntryRecord.EPIC_ID`) refuse the entry form for a plan or epic id, test first (R10), so a record carrying such an id fails at decode and not later at the lock-key step; the ADR is amended. (B) *State it:* no production change; ADR 092 Consequences, the two specification rows and `core-store.adoc` say the reservation is applied at the lock key (`LockKey.plan`, `epic`, `mailbox`) and that a record decoded from a store may still carry the form until a lock key is built for it. **Recommendation: (B), confidence 60.** The records are read from stores this repository wrote and the assembly creates the plan ids; the refusal there is owed (owner-register E31), and six more copies of a regular expression is the duplication the lock key was the one owner of. Below the run threshold: it is put to the operator at the refine and nowhere else.

## Deliverables

All references are read at `3c3706ad` (`origin/main`) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

1. **What ADR 092 and the registry say about where the reservation holds.** (a) Under (B): the Consequences bullet of `pm-core/doc/adr/core-store/092-the-entry-form-is-reserved-for-a-pending-entry.adoc:44-47` ("no plan can be created in this repository that the question reader cannot reach") says what holds: the lock key refuses the form, a record decoded without a lock key may carry it, and the reader is not affected because the entry wins; the `plan_id`, `epic_id` and `plan_slug` rows of `doc/specification/identifiers/01-general-rules-and-registry.adoc` and the paragraph of `pm-core/doc/developer/core-store.adoc` (around `:1830`, a line of about 126 characters, wrapped to the file's width) agree. (b) Under (A): the six grammar checks refuse the form, one parameterized test per record type failing first on the old code (a log id each), and the same four texts say the refusal is at decode. (c) The Source section of ADR 092 follows `doc/adr/template.adoc` (the pull request and the work package as links, the specification sections as links; the `.plan/orchestrator/...` path in code font goes). (d) The assembly's owed refusal is recorded where the repository's own documents can find it: a line in `doc/implementation-watch/` or the traceability row the outline names, citing owner-register E31, so the debt does not survive only in a commit body.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter
2. **The boundary tests of the refusal (tests first, R10, no production change).** (a) `LockKeyTest`: a parameterized test over the digit counts 7, 8, 32 and 33 and a non-hex tail (`ent-` and a letter beyond `f`) — 8 and 32 digits refused by `plan`, `epic` and `mailbox`, 7 and 33 digits and the non-hex tail accepted as a plan id; the ids are drawn (`Generators`), the counts are the contract and the test says so. It holds at `3c3706ad` on the unchanged code (coverage of existing behaviour), so no failing run is claimed; a scratch predicate that refuses every `ent-` prefix fails it, a log id. (b) `JournalScope.plan` and `JournalScope.epic` refuse an entry-form id (ADR 092 states it; no test does). (c) `JobLogTest.logBackAtTheFirstLengthIsComplete` models changed bytes: the first read returns different content than the content the test names, so the display name's "changed content" is what is modelled, or the name says "same length".
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
3. **The stale comments and the imprecise Javadocs (no behaviour change).** (a) `QuestionLogRecordReader.requireProjectId` Javadoc (`:92-95`) says `LockKey.workspace` is "the one owner of the identifier rule of a project, plan and epic": the plan and epic carry the entry-form refusal beside it now; say so. (b) `JobLog.readWhole(FileChannel, long)` Javadoc (`:249-256`): "a shrink is therefore TRUNCATED only when a read returned fewer bytes ... or the second size was below the first" omits the first guard (a log already below the observed length at the first `size()`, `:263-265`); and "the bytes the reads returned against that length" is exact for the uncapped read only, the capped read compares against the head bound, the tail and the probe byte (`capped`, around `:360-365`). The `readWhole(long)` Javadoc scopes the "only when" to a shrink after the size read and stays. (c) `PmExecLauncher.java:249` says "a cut of the log is caught by the length check of {@code JobLog}", the same family as the over-claim 216 corrected and not in its sweep: state what the length check catches. (d) The `JobLogTest` detail-message pin ("...were already read", the lane's residue) says the second guard in its own words: the assertion matches what `truncated(remaining, size)` says for the second guard, and the production message is not changed unless the outline shows the wording false for the first guard, in which case the correction is named and made in one commit with the test. (e) The refusal message of `LockKey.scopeIdentifier` (`:414`) reads "not a planId" / "not a epicId" for the parameter name; word it so it is grammatical for all three names (`plan`, `epic`, `mailbox` parameters), with the test of 2(a) matching the new words.
   - Skills: pm-dev-java:javadoc, pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer

**Done when:**
- Deliverables 1 to 3 hold at the head of `main`.
- The answer to the one question is recorded in the landing message and the pull request; the four texts of 1(a) agree with the code at the head (read line by line in the landing message).
- The boundary test of 2(a) holds at `3c3706ad` and fails on a scratch predicate refusing every `ent-` prefix (a log id); the `JournalScope` test of 2(b) holds at `3c3706ad`.
- Under (A): the six decode tests fail at the head for each record type (a log id each) and pass after.
- `git grep -n "no plan can be created in this repository"` finds no line that is false at the head; no link or anchor the diff adds is dead; no leftover tool-call markup in any changed file.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `test -pl pm-core,pm-runtime -am`; per-module runs with log ids if a full run exceeds the host's bound.
- Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.** The one question is asked at refine and nowhere else.
- **Not reopened:** the operator's answer A of 216 (disjoint id spaces), the entry-first order of the reader, the predicate "exactly the entry form" (`EntryId.parse` present) and the wider variant that was rejected.
- **Not this plan's:** the assembly's plan-id derivation refusal (owner-register E31, owed in `plan-marshall-mcp`); legacy data written before 216 under an entry-named plan or epic directory (pre-1.0, no shim: the settlement of an LLM job whose record carries such a scope would throw at `SettlementStep.java:249`; not shown by reading, and nothing in this repository creates such a scope).
- **Tests and documents, unless (A).** No dependency or plugin is added. No more than 100 files per pull request.
- **Sonar:** an open finding is fixed in a pushed commit, or dismissed ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.

## Claim Labels

All lines read at `origin/main` `3c3706ad` on 2026-11-30 (the leaf's reading; the orchestrator re-read each point at its line).

- OBSERVED: `LockKey.scopeIdentifier` refuses exactly `EntryId.parse(checked).isPresent()` after the identifier grammar, shared by `plan`, `epic` and `mailbox`; `onboardingEntry` keeps `identifier` and accepts the form — `pm-core/src/main/java/de/planmarshall/core/store/LockKey.java:176-181, 405-417`
- OBSERVED: six other copies of the grammar accept an entry-form id — `ActivityJournal.java:61`, `QueueTaskRecord.java:201`, `JobRecord.java:122`, `WorkflowStatus.java:113`, `WorkerState.java:91`, `PendingEntryRecord.java:70` (each `[a-z0-9][a-z0-9-]{1,62}[a-z0-9]`)
- OBSERVED: ADR 092 Consequences say no plan can be created in this repository that the reader cannot reach, and cite the owed assembly refusal as named "in the landing message" — `pm-core/doc/adr/core-store/092-the-entry-form-is-reserved-for-a-pending-entry.adoc:44-51`; its Source lists a `.plan/orchestrator/...` path in code font — `:52-58`
- OBSERVED: the refusal test draws one value only, `"ent-" + "%08x"` (8 digits) — `pm-core/src/test/java/de/planmarshall/core/store/LockKeyTest.java:61`, `entryFormIsReservedForAnEntry` `:410-423`; the reader tests use 16 digits; no test calls `JournalScope.plan` or `epic` with an entry-form id
- OBSERVED: the reader resolves the entry before the plan and epic scopes and keeps the null-id, the ambiguity and the not-an-identifier answers for every other id — `pm-runtime/src/main/java/de/planmarshall/runtime/question/QuestionLogRecordReader.java:175-196`; the Javadoc of `requireProjectId` still says `LockKey.workspace` is the one owner of the rule for project, plan and epic — `:92-95`
- OBSERVED: `readWhole(FileChannel, long)` has three guards, in the order: `size < observedLength` (`:263-265`), second `size()` below the first (`:267-269`), a short read (`:270-272`); the Javadoc at `:249-256` names the second and third as the only ways a shrink is `TRUNCATED` — `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobLog.java`
- OBSERVED: `PmExecLauncher.java:249` says "a cut of the log is caught by the length check of" `JobLog` — `pm-runtime/src/main/java/de/planmarshall/runtime/job/PmExecLauncher.java`
- OBSERVED: the Outcome Derivation row 5 tests only `process.log() != LogState.READABLE` (`OutcomeDerivation.java:115-117`), and `JobRecordStore.lockKey` routes a `PLAN` and an `EPIC` scope to `LockKey.plan` and `LockKey.epic` (`JobRecordStore.java:167-168`), so an entry-form scope throws `IllegalArgumentException` there; `ProjectResolver` knows only the `baseline-` prefix (`:67`) and derives no plan id
- HYPOTHESIS: `JobLogTest.logBackAtTheFirstLengthIsComplete` returns random letters that nothing compares with earlier content, so it pins the size comparison and not "changed content" — confirm/refute at `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobLogTest.java` § `logBackAtTheFirstLengthIsComplete` (verify-at-outline; the leaf read it, the orchestrator did not re-read it)
- HYPOTHESIS: a legacy record that carries an entry-form scope fails at the lock-key step and, for an LLM job, inside the settlement transaction — confirm/refute at `pm-runtime/src/main/java/de/planmarshall/runtime/job/SettlementStep.java` § the `lockKey(scope)` call (`:249`) (verify-at-outline; the leaf could not settle it by reading; it decides only a sentence of 1(a), never code)
- Verify-first clause: if a merge since `3c3706ad` settled a statement, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

- OBSERVED: `pm-core/doc/adr/core-store/092-the-entry-form-is-reserved-for-a-pending-entry.adoc`, `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `doc/specification/identifiers/01-general-rules-and-registry.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LockKey.java`, `pm-core/src/test/java/de/planmarshall/core/store/LockKeyTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/question/QuestionLogRecordReader.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobLog.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/job/PmExecLauncher.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobLogTest.java`
- HYPOTHESIS (swept: each file exists on the main branch; edited only if the operator answers A): `pm-core/src/main/java/de/planmarshall/core/queue/ActivityJournal.java`, `pm-core/src/main/java/de/planmarshall/core/queue/QueueTaskRecord.java`, `pm-core/src/main/java/de/planmarshall/core/store/JobRecord.java`, `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`, `pm-core/src/main/java/de/planmarshall/core/store/WorkerState.java`, `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryRecord.java`
- HYPOTHESIS (the test file for 2(b), swept at the head, to be read at the outline): `pm-core/src/test/java/de/planmarshall/core/store/JournalScopeTest.java`
- HYPOTHESIS (the place of 1(d), to be named at the outline): `doc/implementation-watch/` or `doc/Traceability.adoc`; R19 names `doc/plans/README.adoc` and `doc/Traceability.adoc` as shared bookkeeping and the outline says which it edits
- Read only, not surface: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SettlementStep.java`, `pm-core/src/main/java/de/planmarshall/core/store/JobRecordStore.java`, `OutcomeDerivation.java`.

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-216 is merged, #684).
- Overlaps with: the gate decides against the in-flight plans at emit. `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobLogTest.java` is named by PLAN-V2-205 (additive test methods, whichever merges second re-reads it) and PLAN-V2-217; `pm-core/doc/developer/core-store.adoc` is shared with PLAN-V2-196 and 209 (additive sections).
- Adjacent to: PLAN-V2-208 and 214 (the worker start and the vector check; none is `JobLog`, the reader or `LockKey`).
- Owed outside this repository: the assembly's plan-id derivation refuses an entry-form id as it refuses `baseline-` (owner-register E31).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-236-closeout-of-216-entry-form-reservation.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
