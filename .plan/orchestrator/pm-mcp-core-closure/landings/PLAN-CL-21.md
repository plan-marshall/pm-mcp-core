# PLAN-CL-21 landing — the operator report read side and the completion report

PR #915, merge commit `97106b0f1a857dbfb3f3e314186e76ce456270cf` (2026-12-14). Lane plan id:
`rb-cl-21-operator-report-read-and-completion`. The plan's landing message reports 0 unresolved threads, 0 body
findings, Sonar quality gate ok.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read F1 at the merge commit
(`ReportJournal.markRead`, `pm-core/.../store/ReportJournal.java:247-275`; `ReportService.open`, `:171-183`;
`ReportServiceTest` Javadoc `:58-66` and `marksOneReport` `:204-226`). Build, coverage and Sonar figures of the landing
message were not re-run; the landing says the local verify is not fully green on this host (provider-git signing) and
CI is green.

## Verdict

All three deliverables exist in code and the named tests exist; the report package is sound. One major (a test claim that
cannot fail), no blocker. Placed in PLAN-CL-85 (deliverable 6): CL-85 is staged, depends on CL-21 and edits
`PlanCompletionReport` and `PlanCompletionReportTest` in the same package.

## Surface

Touched but undeclared: `pm-workflow/src/test/resources/generated-builder-refusal-exceptions.txt` (+6 lines, mechanical
for the new `@Builder` records, disclosed). Declared and untouched: `WorkflowGenerators.java` [append] (disclosed).
New nested types the spec left to the outline: `ReportLinks.Projects`, `ReportService.Page` and `Announcement`,
`PlanCompletionReport.CompletionSection`, `Outcome`, `Refusal`.

## Majors (placed)

- **F1 (verified), PLAN-CL-85 D6:** "each marking calls `markRead` once" is not proved. `ReportJournal.markRead` appends
  only reports still unread and returns empty otherwise, so a second identical call appends nothing.
  `marksOneReport` and `openMarksRead` assert `events.size() == 1`, which cannot tell one call from two: if
  `ReportService.open` marked twice, both stay green. The class Javadoc ("a second marking act would show as a second
  `read` event") is false for them. Only `marksAllShown` (two ids) would catch a per-id loop. Fix: count the calls of
  the journal's marking act.

## Minors (kept in this record only)

- F2: groups are ordered by id, so the list is newest first only inside one plan group, not across groups
  (`ReportList.java:41,86-99`; documented in the Javadoc, unpinned by a test).
- F3: `walksTheStatesByCursor` appends all reports with one fixed clock, so order rests on the id tiebreak; removing the
  `createdAt` comparator of `ReportService.NEWEST_FIRST` leaves it green.
- F4: the outcome fixture passes reason == wire name, so a reader returning the outcome name as the reason passes
  (`PlanCompletionReportTest.java:111,118`).
- F5: `ended()` is "terminal phase and an `outcome` member present", the raw text; a null or unknown outcome yields
  `Built` with `Outcome(null, null)` and is not refused (`PlanCompletionReport.java:140-158`); the landing's "info 18
  fixed" has no proving test.
- F6 (hand-off to the assembly): `unread()`, `page()`, `markAllShown()` and `open()` call `journal.fold()` and ignore the
  fold's state, refused lines and failing line, so a journal with a refused line understates the unread count while
  `markRead` refuses the same journal. Reads fail open, writes fail closed; no test covers it.
- F7 (hand-off, a typed end instant): the end instant is `status.updatedAt()`, the last status write, so a later write
  such as an archive stamp moves the duration and breaks "same as when it ended"; the archived test cannot expose it and
  never asserts that the live read is `Built`.
- F8: `Deliverables.endedPhase` is documented as set when it ended before any deliverable was done, but the constructor
  enforces only `0 <= done <= total`; the "none yet with the phase" form is never exercised.
- F9: the no-cost-member test inspects the section's own records only, not `UsageAggregate` or `Built`.
- F10: `pin()` takes the first non-null over a role's rows without checking that the role pins one value; `byPhase`
  throws on a row with a null phase and would abort the whole report; the per-population split is untested.
- F11: the pause counts PAUSED slices only; a CI-only plan reports a measured `Built(0)` (documented), which differs
  from the spec's literal "sum" and "never zero when rows exist".
- F12: a deleted subject's detail "leads nowhere" per the Javadoc, but `detail()` returns it unchanged for
  `State.DELETED`; no test.
- Cosmetic: the landing section 9 says the spec's Expected Surface listed `doc/plans/README.adoc`; the spec lists it
  under "Not surface". The `sameFiguresAfterRestart` "restart" is a codec round trip, not a process restart.

The reading wiring of the four readers and the fix-balance seam is owed (the landing lists it).
