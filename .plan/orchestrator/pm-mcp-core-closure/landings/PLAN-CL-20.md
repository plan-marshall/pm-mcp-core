# PLAN-CL-20 landing — the operator report store

PR #908, merge commit `9b78d17272546db5f1b799d41569b6c8308b4406` (2026-12-14). Review gate: 0 unresolved threads,
0 body findings, `merge_allowed: true`. Lane plan id: `rb-cl-20-operator-report-store`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read F1, F2, F3 and F4 at the merge
commit. Build, coverage and Sonar figures of the landing message were not re-run.

## Verdict

Store, codec, catalogue and fold are sound and tested. Three majors (the leaf's five, merged to three) against
deliverables the landing reported as met. No blocker. Placed in PLAN-CL-31 (deliverables 6 and 7).

## Surface

Declared 22, touched 31. Declared and touched 22, declared and untouched 0. Undeclared 9: `ReportChannel`,
`ReportDetailKind`, `ReportFrom`, `ReportId`, `ReportText` (new type names the spec left to the outline),
`generated-builder-refusal-exceptions.txt` (the CI contract on builder records), `doc/plans/owed-outside.adoc` (text
correction), and `ReportIntentFile.java`, `JournalReportSink.java` with the new on-disk file
`state/reports.jsonl.report-intent` (the spec admitted a "sibling record" and the landing names it; the sentence "no
file outside the Expected Surface was added" is wrong, the two classes are undeclared). Not-surface files untouched.

## Majors (placed)

- **F1 + F2 (verified), PLAN-CL-31 D6:** the durable "owed report" claim is false for the window it names.
  `ReportJournal.append` writes the intent (`:202`) inside the sink call, after the transition committed, so a stop
  between the commit and the sink call leaves nothing; `StalledScopeDetector.java:87` keeps releases in memory
  (`pendingReleases`), the rejected alternative 4 of ADR core-store/110; `recoverOwed` has no caller except `append` and
  `markRead`, `fold()` never reads the intent, and the start hook is plan-marshall-mcp's, so "written once at the next
  start" has no start path in this repository. The claim stands in `ReportSink`, `ReportJournal`, ADR 110,
  `core-store.adoc`, `runtime-start.adoc`, the Traceability row and `operator-reports.adoc`. One operator decision at the
  outline: make the claim true (a caller-side durable release record and a start entry point) or restate it to the real
  window and record the rest as owed outside (recommended).
- **F3 + F4 (verified), PLAN-CL-31 D7:** `HoldReleasedReportTest.java:129` `assertNotNull(report.createdAt(), ...)`
  cannot fail (the `Report` constructor requires it), the subject and body arguments are asserted nowhere, and
  `created_at` is the append instant, not the release instant; `markRead` refuses an unknown id with a plain
  `IllegalArgumentException` (`ReportJournal.java:258`), the type `ReportEvent` and `ReportId` also throw, where the
  spec says "its own refusal".

## Minors (kept in this record only)

- F5: the landing's Hypotheses section states no file outside the Expected Surface was added; `ReportIntentFile.java`
  and `JournalReportSink.java` were. The new file `state/reports.jsonl.report-intent` is in neither the Store Schemas
  Report Journal section nor the filesystem-layout and retention specs (documentation repository); check the cleanup
  and retention treatment of `state/*`.
- F6: a retry duplicates a report: after a failed `appendAll` the intent still holds report N, the retry's
  `recoverOwed` writes N and the append adds N+1, so a re-called `holdReleased` yields two unread reports (stated in
  PLAN-CL-31 D6).
- F7: undeclared failure types leak through the port (`IllegalStateException` for a bad journal line, `StoreRefusal`
  for a bad intent); a corrupt report line makes `detect()` throw for every scope with a pending release.
- F8: `recoverOwed`'s `held` set reads `report` lines only, so after PLAN-CL-31's rewrite removes a report line, a
  stale intent could re-append it as unread; a corrupt intent wedges every append and `markRead` (PLAN-CL-31 D5 owns the
  rewrite and should read this).
- F9: `ReportId` equals by text, compares by number: `rep-00001` and `rep-0001` are unequal but count as one number.
- F10: the closed detail kind is enforced on the write path only; the codec accepts a detail on a NONE kind.
- F11 (cosmetic): the PR body says ADR core-store/109 where the file is 110; the tests hard-code the cardinalities 15
  and 6; the journal-empty assertion of `neverEndingHoldWritesNone` is vacuous (the throwing lambda is the proof).

The concurrency test uses `SerializingLockManager`: it proves id allocation under serialization, not the OS lock
(disclosed by the plan).
