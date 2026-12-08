# Landing Analysis: PLAN-V2-259 — the closeout of 209, 216 and 214, parity pins and boundary tests (shipped at six of sixteen: D1 to D6 met; D7 to D16 not delivered by the operator's scoped-PR decision; no blocker, no major)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #804 (merge commit `20bc9b55`, 2026-12-08)

> Landing record, written by the `analyze` verb on 2026-12-08 (thirty-fifth pass, after the cap of five deliverables)
> from the lane's landing message `rb-v2-259-closeout-of-209-216-214-parity-pins-and-boundary-tests-001`
> (`merge_state=merged`, `deliverables_done=6` of `16`; a lead, not a fact; `total_tokens` and `plugin_version`
> unknown), the merged change `20bc9b55` (22 files, parent `d2f8eef1`) and one read-only three-layer leaf
> (`execution-context-level-3`). The orchestrator re-read `pm-core/doc/adr/core-store/092-*.adoc:27-31` and `:54-57`
> (the Decision says the two id spaces are disjoint, the last Consequence says "the order and the disjointness now
> agree"), `LockKey.java:346-349` (`mailbox` passes the parameter name `planId`) and `JobLogTest.java:527`
> ("holds 7 bytes, 10 were already read"). The mutation runs and their log ids, the CI and Sonar numbers and the
> review numbers of the message were not re-read; no build, test or mutation was repeated. The harness is `opencode`
> (`deepseek-v4.1-flash/high`), `guard: none`. The pull request was cut by the operator: "Land 1-6 as a scoped PR"
> (the lane's question 3), and the required reviewer's quota wait was kept ("No: keep waiting").

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---|---|
| 1 (a-f) | met | `PlanInstanceHeaderTest`, `GapRecordSchemaParityTest` (fixed causes list, enum refusal, `causeIsRequired`), the rename of 1(e) because `SchemaValidation` is not in the published test artifact (`SchemaValidation.java:28-31`); test-first order holds for 1(f) |
| 2 (a-d) | met | `OutlineRecordTest.refusesNullMembers`, `OutlineSchemaParityTest` three required-member walks, the `base_branch` and `main_sha` prose pins, the queue-row clause case, `CoverageParseResultTest` |
| 3 (b-d) | met, 3(a) dropped | the stale sentences of the guide and ADR 006 are gone at the head; 3(a) follows the binding re-ground record of 2026-12-04 |
| 4 (answer B) | met, with three minors | ADR `core-store/092`, three `identifiers/01` rows, the `core-store.adoc` paragraph, `PM-WATCH-STORE-42`; F1 to F4 below |
| 5 (a)(b) | met, 5(c) settled at the head | `LockKeyTest` at `:438` and `:464`, `JournalScopeTest:199`; `JournalScope.plan` and `epic` call the `LockKey` factories first, so the pin is real |
| 6 (a)(b)(c)(e) | met, 6(d) unchanged | `QuestionLogRecordReader.java:94-96`, the `JobLog.java:250-257` ordering statement matches `:265-277`, the reworded `LockKey` message; F5, F9 |
| 7 to 16 | not built | the operator's scoped-PR decision of 2026-12-08: composed-vector text and tests (7, 8), the residual fix (9, decided FIX), the residue of 187, 201 and 258 (10, 11(a), 12), the closeout of 265 (13), the landing pin (14, decided A), the parser vocabulary (15), the question-log scope (16) |

The shape differs from the 268 and 273 landings: nothing was built weaker than specified in D1 to D6, and the ten unbuilt
deliverables are a decision, not a failure of the lane. The six built ones are the tested half; the three production
behaviour changes (9, 14, and the parser vocabulary of 15) are in the unbuilt half.

## Findings

No blocker, no major. The `LockKey` entry-form boundary (`EntryId.FORM`, `LockKey.java:411-418`) and `JournalScope` are
correct as read; the schema-parity tests are non-vacuous. Minors, which stay in this record under R22 and are not a
deliverable (all verified by the leaf; F1, F6 and F9 re-read by the orchestrator):

- F1 `core-store/092:29,36-38,56`: the amended ADR contradicts itself. The Decision ("the two id spaces are disjoint")
  and the last Consequence ("the disjointness now agree") claim what the new first Consequence denies: a stored plan
  whose id has the entry form is still shadowed by the entry in the question reader, which answer B keeps.
- F2 `runtime-question.adoc:57-60` and ADR `runtime-question/001:35` still say "disjoint" without the lock-key scoping;
  ADR 092 says 001 "is amended with a stamp", which this pull request does not do.
- F3 `core-store.adoc:1850` is 170 characters; D4(a) asked for the file's width.
- F4 "the entry of the same id shadows it" is imprecise: `QuestionLogRecordReader.java:179-182` treats every entry-form
  id as an entry whether or not a pending entry exists.
- F5 `PmExecLauncher.java:247-250` omits the second-size guard (`JobLog.java:270-273`); the two `JobLog` paragraphs still
  differ.
- F6 `LockKeyTest.java:438-475` matched controls are incomplete (7 and 33 digits check `plan` and `epic` only, the
  non-hex test `plan` and `mailbox`; the refusal text is pinned for `plan` only); `LockKey.mailbox` passes `planId`
  (`:349`), so its refusal text names the wrong parameter; `JournalScopeTest.entryFormRefused` asserts the exception
  type only.
- F7 `GapRecordSchemaParityTest.java:81-97`: the third assertion is implied by the second, the no-result clause added
  after the review is not pinned, and `deliverableRemovedIsAGapCause` keeps a display name that claims what it no longer
  asserts.
- F8 `RemovedSchemaMembersTest.java:38-43,265`: the new queue-row case is not in the class Javadoc and has no keep control.
- F9 `JobLog.java:469-470`, `JobLogTest.java:527`: "10 were already read" names the first `size()` and not bytes the
  runtime read; D6(d) left it untouched and the lane said "holds".
- F10 the failing-run cells of 1(f) and 2(c) cite the same log id `e43c4daf...`; one run at one head may explain it.
- F11 ADR 092's Source says the workstream has no `doc/plans/` package (the template asks for a link), and the ADR 006
  stamp (2026-12-07) and the ADR 092 stamp (2026-12-08) differ by a day.

Scope: all 22 files are on the plan's surface; the only production edits are Javadoc and the `LockKey.scopeIdentifier`
message that D6(e) permits; no schema member, enum value or POM changed; no file the pre-commit gate rewrote is in the
squash (the three the lane reverted in `94c82674` are not in it).

## Residue the lane names

- Deliverables 7 to 16, in this order: 7 and 8, 9, 10 with 11(a) and 12, 13, 14, 15, 16. Their owners in the ledger
  entries: the false statements of the 258 landing (12), the CheckoutScripts gaps (13), the landing pin (14, one ask
  answered A), the parser vocabulary (15, `WorkflowParser.java:145`), the `JobLog` Javadoc residue (16).
- Owed outside: the assembly's plan-id derivation refusing an entry-form id (owner-register E31, `PM-WATCH-STORE-42`).

## Reviewers

CodeRabbit (required) refused on quota four times and reviewed `5de5d69e` at 12:53Z with three minor findings, all fixed
in `90d517b3`; Sourcery (optional) refused on quota until 2026-12-21. Sonar 0 new issues at the merged head by the
message; not re-read.
