# PLAN-CL-32 landing — the decision log writer: one decider-kind set, the decision record and codec, the log in the deciding transaction, the facts snapshot

epic: pm-mcp-core-closure
workstream: WS-06
pr: #1058

PR #1058, merge commit `6b1c7b772` (squash through the merge queue, 2026-12-18T17:38:31Z). Lane plan id: `rb-cl-32-decision-log-writer`. Four deliverables, all reported met (`deliverables_done=4` of 4). Review gate re-read: 0 unresolved threads, 0 body findings, `merge_allowed` true (`all_handled`), matching the lane. Sonar is `undecidable` on a merged pull request, so the lane's 0 open findings at head `16585e192` is not re-verified here. PLAN-CL-78 (#1067) merged first, at 17:36Z, and took the ADR numbers this plan also took.

Analysis: one read-only level-3 leaf over the merge (no build, 57 reads), then the orchestrator re-read the ADR directory at `origin/main`, the sweep's facts selection, the counter guard, the codec's empty-member omission and the register search. The surface delta was computed against the 47 declared entries.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 one closed set of decider kinds, typed counters and amendments | **shipped; the counter guard is partial** | `DeciderKind` with a subset per record, `IdentifierCounters`, `Amendment`/`AmendmentAppender`, the typed status members live in `WorkflowStatusCodec` and `WorkflowStatusSchemaParityTest` pins the counter kinds, the amendment members and the source enum to `status.schema.json`, which is untouched (R13 kept). The "never decremented" rule is in `with()` only (`IdentifierCounters.java:79-93`); the constructor, `withCounters` and `WorkflowStatusStore.update` and `write` accept a lower value |
| D2 decision record and strict codec | **shipped** | both forms, duplicates, unknown members and enums, the other form's members, required-but-nullable members, `votes` null versus absent, `intOf` range, id and size bounds all refused naming the member; `head_sha` on a corrected line is refused by the record while the schema only calls the members "decided only" |
| D3 decision log in the deciding transaction | **shipped; one line per log per transaction** | append as a target of the caller's `ScopeTransaction`, allocation under the caller's lock, a rollback leaves the counter unchanged, per-transaction allocation marking, a staged copied log is read, a lagging counter repaired up to the highest readable id, a corrected line and `follows` must name a held decided line. The transaction refuses a second target for the same store (`ScopeTransaction.java:460`), so a decided and a corrected line cannot share a transaction; the spec says "its lines" |
| D4 facts snapshot, statements and package close | **shipped; one leak** | `DecisionFacts` written once per distinct content (hex SHA-256 name, no traversal), `StatusAmendmentSource`, `PM-WF-19` in Traceability, the watch row amended (the guard also covers the export), the `decision-log-renames` row `done` without a link and the package file deleted (matches Project Setup). ADR numbers collide (below) |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 53 files, four deliverables.
- **Verdict:** layer 1 holds at drafting and fails at merge for the ADR numbers; layer 2 has one major and minors; layer 3 has no durability defect in the log, counter or facts paths. 0 blockers.

### Layer 1 — Specified

Every base premise holds: `IntentRecord.Decider` had four values and no `server_rule`; `counters` and `amendments` were retained untyped; `decision-record.schema.json` is 110 lines with two forms; `DecisionVote`, `QuestionLog` and `PendingEntryStore.DECISION_LOG` exist; `PendingEntryCreation` copied the entry log raw with no counter update; `PM-WF-19` was absent. **One premise failed at merge:** the spec and the landing take `core-store/126` and `/127` as free numbers, and PLAN-CL-78 (#1067) took them two minutes earlier.

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| ADR `core-store/126` and `/127` exist twice at the head of `main` (`126-one-decider-kind-type-with-subsets-per-record` beside `126-the-chat-turn-is-one-strict-record-per-line-of-the-transcript-file`; `127-the-decision-log-appends-in-the-deciding-transaction` beside `127-the-transcript-location-reuses-the-chat-record-mapping`); the next free number is 128. The references are now ambiguous: `Traceability.adoc` (this plan's rows beside the chat rows), `core-store.adoc` (the two sections), ADR `081` ("ADR core-store/126 replaced the former `IntentRecord.Decider`"). The directory already holds older duplicates at 104 and 121 and no test catches a new one (re-listed at `origin/main`) | checked, **refutes (major, R11)** — **placed** (CL-43 D6(a)) |
| `StoreResidueSweep.decisionSelection` derives `factsToDelete` only from the workspace decision rows being removed (`:311-323`, re-read) and `PendingEntryCreation.copyDecisionFacts` copies a snapshot into the plan and never deletes the workspace original, so an entry decision's snapshot is referenced by no row and is never removed; with an unreadable pending directory `pendingDigests.isEmpty()` gives `Set.of()` while the removable decision rows are still removed, so a kept snapshot is orphaned; `unreadablePendingEntryLogKeepsFacts` asserts only that the snapshot exists | checked, minor — **placed** (CL-43 D7) |
| the never-decreases rule is in `IdentifierCounters.with` only (re-read); duplicate decision ids are still blocked by the log's highest-id check (`DecisionLog.java:294`) and duplicate amendment ids by the existing-id check (`AmendmentAppender.java:54`) | checked, minor — **placed** (CL-43 D6(b)) |
| `WorkflowStatusCodec` now omits an empty `counters` or `amendments` (`:398-415`, re-read): a stored `"counters":{}` or `"amendments":[]` was retained raw and is now rewritten without it, so its digest changes; the landing does not name it | checked, minor — **placed** (CL-43 D6(c)) |
| `WorkflowStatusStore.write` now refuses a transaction of another scope (`requireOwnScope`); before it wrote the transaction scope's `mcp/status.json`. A hardening of a shared store the landing names only as a "composable status update" | checked, minor — **placed** (CL-43 D6(c)) |
| `WorkflowStatus` silently defaults a null `counters` or `amendments` (`:266-267`) where every other required component uses `requireNonNull` | checked, minor — **placed** (CL-43 D6(c)) |
| statements: `core-store.adoc` says "no line is rewritten or removed" and the `DecisionLog` Javadoc "appended and never changed", while Store Schemas 18 excepts the sweep's removal of old workspace rows; `DecisionFacts.write` documents `IllegalArgumentException` and calls `requireOpen`, which throws `IllegalStateException` (`:81`, `:100`) | checked, minor — **placed** (CL-43 D6(d)) |
| the promotion split window (owed to the assembly per ADR `core-store/086`) is recorded in ADR 127's consequences and the Traceability section only; `owed-outside.adoc` holds the corpus-export row (older than this plan) but no promotion-window row (searched at `origin/main`) | checked, minor, a landing claim not borne out — **placed** (CL-43 D6(f)) |
| red-first evidence: D1 to D3 each cite a compile failure naming missing classes ("no executed assertion red"); each deliverable is one commit holding tests and code together; the same log is cited as the failing base run for D1, D2 and D3 and is dated after the green runs; the landing headlines each "met" | checked (the log content is not_shown_by_reading), minor — **placed** (CL-43 D6(g)) |
| tests the landing lacks: a crash after the log append and before the status replace (the crash test stops after `Step.JOURNAL` only), a second append to one log in one transaction, the wrong-id refusal in an entry log (`DecisionLog.java:298-302`), the entry copy with a higher plan counter or an absent snapshot, `server_rule` through `IntentCodec` | checked — **placed** (CL-43 D6(e)) |
| the ADR 081 change is an edit of an existing file (the wording `IntentRecord.Decider` to `DeciderKind` and the dead link), not a new ADR | checked, confirms |
| R13: no `.json` or `.properties` file is in the 53 merged files; `status.schema.json` and `decision-record.schema.json` are untouched | checked, confirms |

### Layer 3 — Correct

Checked, no defect: the status and the log are targets of one journalled transaction, so the pair commits or rolls back together (the shared `ScopeTransaction` path); allocation is serialised by the caller's lock and a rollback leaves the counter unchanged; a copied log staged as a REPLACE target is read; a lagging counter is repaired up to the highest readable id; a log with a refused line refuses both allocation and append (fail-closed, a missing plan status is skipped silently); the facts snapshot is named by the hex SHA-256 of its content, so there is no path traversal and no collision; the strict codec's separators are safe (lines split on byte `0x0A`, Jackson escapes control characters).

| Defect | File:line (re-read at the merge) | Effect | Severity |
|--------|----------------------------------|--------|----------|
| the facts snapshot of an entry decision is never removed | `StoreResidueSweep.java:311-323` | see Layer 2 | minor — **placed** (CL-43 D7) |
| `DecisionFacts.write` runs `Files.createDirectories` before `transaction.create` | `DecisionFacts.java:104` | a rollback leaves an empty directory; a symlinked parent is followed before `resolveWithoutLinks` refuses the target; an existing file at the digest path is never verified against the digest (a test pins it deliberately, `DecisionFactsTest:138-155`) | minor — kept here |
| `read()` follows a symlinked `decision-log.jsonl` | `DecisionLog.java:187-192` | appends refuse links; the same pattern as `QuestionLog` | info — kept here |
| id allocation formats `D-%04d` without bound while the record's id pattern is `D-\d{4,7}` | `DecisionLog.java:58-59` | the append throws after the allocation at the 10,000,000th decision | info — kept here |
| the entry log is copied raw: a refused line makes the plan log fail closed for good | `PendingEntryCreation.java:372-377` | the allocation repair and its test cover the missing-status case | info — kept here |
| a rollback between the log append and the status replace is shown only through the journal step | `DecisionLogTest.java:496-509` | roll-forward of a half-applied journal is the shared `ScopeTransaction` path | not shown by reading — **placed** as a test (CL-43 D6(e)) |
| extreme `BigDecimal` exponents in a measurement, Jackson string limits for the unbounded strings of the record (`decision_point`, `subject.ref`, `options[]`, `uris[]`) | `DecisionRecordCodec.java:301-379` | as in the schema | not shown by reading — kept here |

### Surface delta: undeclared files

53 files merged against 47 declared entries: 13 undeclared, 7 declared and untouched. Undeclared, behaviour-neutral: `IntentAcceptance.java` (an exhaustiveness case for `SERVER_RULE`, unreachable because `Decision` refuses it), `JsonlStoreFile.java` (`parse` private to package-private), `ScopeTransaction.java` (added members and `requireOpen` made package-private; the commit, stage and apply code is untouched, so no other store's durability or ordering changed), the tests and `generated-builder-refusal-exceptions.txt` (four added lines). Undeclared, a real change: `WorkflowStatusStore.java` (above) and `StoreResidueSweep.java` (the retention of snapshots a live pending entry log references; the landing names it). Declared and untouched: `DecisionVote`, `PendingEntryStore`, `QuestionLog` and both schemas are only read or reused; no clause depended on a change to them; the two ADR placeholders became 126 and 127.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| `@Builder` at 4+ components; `Optional` as a return only; `@UtilityClass`; `@NullMarked` package-info; no pom change; LogRecord rules | conforms | `DecisionRecord`, `Decider`, `Measurement`, `Amendment`, `Snapshot` and `Draft` carry `@Builder`; no new package; no pom or resource file; no logging added |
| no compatibility shim | conforms | `IntentRecord.Decider` is removed; the null default of `WorkflowStatus` is the one leniency (above) |
| generators; no hand-written double; `ShouldHandleObjectContracts` | conforms | only the existing `RecordingLockManager` and `AuditSinkDoubles`; no hand-written `equals` |
| assertion messages of 20 to 60 characters | not_shown_by_reading | the scanner runs in the build, CI reported green; some messages are dynamic |
| ADR next free number (R11) | **violated** | `core-store/126` and `/127` exist twice |
| R10 each Done-when shown by a test that fails first | partial | D1 to D3 compile-first only; D4 cites assertion failures at an intermediate state |
| R13 shipped formats byte-stable | conforms for the schemas; one wire change not named | the empty-member omission |
| package close (Project Setup) | conforms | row `done`, no link, package file deleted, row kept |
| owed-outside registered (R08) | partial | the promotion window is not a row |
| the removed CLAUDE.md rule on generic exceptions | not reported | removed 2026-12-17 |

## Placement of the Leftovers

- PLAN-CL-43 (staged, re-planning; claims `DecisionLogPort`, `AmendmentPort`, `WorkflowStatusCodec` and `core-store.adoc`; now 7 deliverables): D6 (the ADR numbers, the counter guard on every construction path, the stated wire changes, the statements, the missing tests, the promotion-window row, the red-first evidence) and D7 (the residue sweep's facts snapshots). PLAN-CL-31 owns `StoreResidueSweep` but already holds 8 deliverables, the cap for an addition, so D7 sits in PLAN-CL-43.
- Owed outside (recorded by the lane, to the assembly `plan-marshall-mcp`): the decision points and their deciders, the corpus export and the `pm://plan/{plan_id}/decision-log` binding, the promotion split window (a register row is CL-43 D6(f)).
