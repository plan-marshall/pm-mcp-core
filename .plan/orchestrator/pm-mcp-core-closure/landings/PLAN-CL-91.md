# PLAN-CL-91 landing — message identity, duplicates and the fallback

PR #938, merge commit `4f0358488` (2026-12-14). Lane plan id: `rb-cl-91-epic-message-identity-duplicates-and-fallback`. Harness
`opencode`, model `deepseek-v4.1-flash/high`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read the claimed majors at the merge commit (ADRs
`core-store/113` and `114` against `core-store/019` and `git grep` for the cited principle, `MailboxDelivery.java:45,295-330,374-395`,
`core-store.adoc:2486`, `08-epic-coordination.adoc:353`, `LandingDeliveryTest.java:228-262`, `Traceability.adoc:1835`). Build,
coverage, Sonar and the "failing at base" log claims were not re-run. The leaf traced every new test against the base behaviour and
found no test that cannot fail.

## Verdict

D1 to D4 are implemented as the operator decided (option A both times): a repeated message id makes the log unreadable naming the
failing line, the fallback identity ignores a nested id and treats trailing text as unparseable, a corrupt landing line is
indeterminate, and an unreadable or absent target status is refused `target_undeliverable`. The documents of that change contradict
the code in three places. 0 blockers, 3 majors, 10 minors. D1 to D4 are met in behaviour.

## Majors, placed in a staged plan (PLAN-CL-84, now 5 deliverables)

- M1: ADRs `core-store/113:23` and `114:18` cite "ADR core-store/019" for "absence of a fact is indeterminate, never ok";
  `core-store/019` is the enrolment schema and says nothing of the kind, and no other document of the repository carries the
  principle. The spec's "ADR-019" is a product ADR in another repository. Placed: **PLAN-CL-84 deliverable 5**.
- M2: a readable status now yields `running` and an absent or unreadable one is refused, so a successful write never reports
  `not_running` (`liveness(StatusRead)`, `:312-318`; only `liveness(planId)` can answer it). `MailboxDelivery.java:45` and
  `:378-381`, `core-store.adoc:2486` and `08-epic-coordination.adoc:353` still say the write reports `running` or `not_running` and
  that `not_running` never withholds delivery. Placed: **PLAN-CL-84 deliverable 5**.
- M3: `reconcile` throws `IllegalStateException` naming the plan when a landing line cannot be attributed; `Traceability.adoc:1835`
  says it "skips a plan it cannot establish", the display name of `corruptStoreSkipsAndNamesThePlan` (`LandingDeliveryTest.java:232`)
  says "skipped" while the test asserts the exception, and the spec's Done-when says "skips the plan and reports it". A caller looping
  over plans is aborted. Placed: **PLAN-CL-84 deliverable 5** (the choice between a skip with a typed report and rewording is the
  operator's, at the outline).

## Surface

Undeclared files touched, named by the landing: ADR `core-store/114` (the D4 decision) and a correction in
`08-epic-coordination.adoc`; both inside the `core-store` domain.

## Minors (kept in this record only)

- ADR 113 uses `&amp;` in AsciiDoc source at lines 18 and 61; ADR 101 uses a plain `&`.
- `04-epic-and-change-ledger.adoc:24` ("Store-Assigned Identity"), which ADR 113 cites as its source, says nothing of a repeated id.
- The `PM-WATCH-STORE-32` text still says "no test builds a merged ledger"; the duplicate tests simulate the merged-ledger result.
- `EpicLedgerIds.messageIdOf` Javadoc says it is shared by the fold and the allocator's fallback; the allocator calls `lineIdentity`
  directly. The `lineIdentity` Javadoc links the private `MessageLog#messageIdOf`.
- The `EpicLedgerIds` class Javadoc says a nested value "is never an identity"; the raw-text fallback on an unparseable line is not
  top-level aware (pre-existing).
- In the accepted window of D4, `deliver` re-reads the status after `originRefusal` and can report `indeterminate` or `not_running` for
  a message it delivered; the `Sent` docs do not say so.
- `corruptStoreSkipsAndNamesThePlan` and `corruptLineIsIndeterminate` do not pin the line number the Javadoc promises.
- `sameIdAcrossLogsIsNotDuplicate` hard-codes `msg-0001` for both logs (a control, not labelled as contract);
  `LandingStoreTest.generatedPlanId` prefixes a literal and `corruptLineIsIndeterminate` writes the literal "not a record".
- `reconcile` calls `store.find(...).isPresent()` (equivalent to `contains`); the unlocked check-then-append race stays, as the spec
  allowed.
- The lane's own rule check lists a shell `diff`, two `rm`, two `mv` and a `cp`; no repository file outside the plan was touched.
