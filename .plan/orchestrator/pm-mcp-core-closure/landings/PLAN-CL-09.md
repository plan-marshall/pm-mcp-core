# PLAN-CL-09 landing — epic archive, cancel and through

PR #954, merge commit `039671ab0` (2026-12-15). Lane plan id: `rb-cl-09-epic-archive-cancel-and-through`. Harness `opencode`, model
`deepseek-v4.1-flash/high`. Three deliverables, all reported "met". Order test-first with failing runs named; three self-review rounds; CodeRabbit
reviewed `6c48b37a6` after quota waits (19 inline threads, all answered and resolved); Sonar 0 open on `0a331017c`. No operator question was asked;
the three outline decisions owed at D3 were recorded in ADR `workflow-epic/008` (epic-scope withdrawal through `TaskProtocol.endEpic` and the
request kind `cancel`, `EpicScopeEnd` beside `PlanEndActs`, the integrity abort writing the machine status only).

Analysis: one read-only level-3 leaf over the merged code (read with `git show 039671ab0:<path>`, no build run); the orchestrator re-read both
majors at the merge commit (`PlanWorkerEnding.java:61-62, :79, :102`, `LaunchRequest.WorkdirKind`, `WorkerGeneration.java:40, :81`,
`EpicNextWork.java:305-306, :386`, `EpicArchiveLedger.java:292`, ADR `workflow-epic/008` lines 20-40, and the specification's "after the
transaction committed"). Build, coverage, Sonar and the failing-at-base logs were not re-run.

## Verdict

D1 (through, archive check, completion review record) is met: `EpicThrough`, `EpicArchiveCheck` (five conditions plus `register_unreadable`),
the optional `completion_review` member with `EpicHeaderSchemaParityTest` over schema, record and codec, ADR `core-store/116`, T6 removed from
`doc/plans/epic-auto.adoc`. D2 (archive ledger and outcomes) and D3 (cancel) are met at unit level, with two majors below. The resumable archive
protocol is sound (header write under the epic lock, move under the lock with a free-target re-check, a rerun reusing the persisted `archived_at`;
both crash windows tested with exact-count EasyMock). The integrity abort writes the machine status only and the test compares the ledger bytes.
0 blockers, 2 majors (confirmed), 12 minors.

## Majors, placed in a staged plan (PLAN-CL-13, now 5 deliverables: D4 and D5)

- M1 (D3, a stated guarantee not reachable, ADR overstated): the epic's workers and jobs cannot be ended. `PlanWorkerEnding.end` passes
  `request.planId()` to both sides and never reads `request.scope()` (`:61-62`); the worker side selects `planId.equals(generation.planId())`
  (`:79`) and `WorkerGeneration.planId` is non-null only for a `PLAN_WORKTREE` launch (`:40, :81`; the other kinds are `PROJECT_CHECKOUT` and
  `JOB_PRIVATE`), the job side filters `Type.PLAN` (`:102`). Once `PLAN-CL-13` D2 maps `cancel`, an epic cancel ends nothing and answers
  `Ended(0)`. ADR `workflow-epic/008` says "The epic's open tasks and workers are therefore reached without bending the plan-scoped port"; the
  landing owes only the cause mapping. CL-13 D2 maps the kind only. Placed: **CL-13 D4**.
- M2 (D2 and D3, an ordering guarantee broken): `EpicNextWork.run` reports `epic.ended` as soon as `archive_landed` or `cancel_landed` is selected
  (`:305-306`, body `:386`), before `EpicArchiveLedger.settleTerminal` (`:292`) commits the terminal status, which throws when the status document
  is absent; the report then goes out for an epic that stays non-terminal. The specification says the report follows the committed transaction;
  the integrity path does it right (`EpicCancel.java:246` commit, `:250` report), the archive path does not, and no test pins the order
  (`EpicArchiveLedgerTest.nextWorkOutcomeSettlesTerminalStatus` runs `next.run` first). Placed: **CL-13 D5**.

## Minors (kept here, not deliverables)

1. `EpicCancel` refuses an already-terminal header (`:147`), so a cancel that crashed between the header write and the move is re-driven only by
   a direct `EpicArchiveLedger.archive` call that nothing in `pm-workflow` makes; the register does not name who resumes.
2. The watch `PM-WATCH-DISP-50` guard was rewritten to say task-offer protection while `archived_at` is set is not built (`TaskProtocol.select` has
   no check); honest in the document, absent from the landing's residue although D2 is reported "met".
3. Residue 1 (`EpicCancel.java:177`): `audit.append` after the ledger move; a throw leaves the ledger moved, the retry refused and the reason lost.
4. Residue 2: the integrity abort commits the terminal status first (`:246`), then withdraws tasks and ends workers (`:248-249`); a retry returns
   `already_ended` (`:226`), so "assembly owns retry" names a retry the API does not offer.
5. `epic.schema.json:49` still says `cancelled` is set "the cancel of an integrity hold included" by `epic.archive`; ADR 008 and the code write no
   header on that path.
6. A cancel with `CANCEL_PLANS` is not retryable once the first plan has ended (`plan_end_refused`); the `planIds` are taken from the caller
   without a check that they belong to the epic.
7. `archivePredicates` does not check `archivedAt != null`; `EpicNextWork.holds` could select `ARCHIVE_UNCOMMITTED` or `LEDGER_UNLANDED` from a
   stray fact outside archiving (the Javadoc states the caller contract).
8. `EpicThrough.reported` and `EpicNextWork.endedReported` are in-memory, so "once" holds per instance and never for a second through point.
9. `WorkerEndPort.EndRequest` keeps a three-argument constructor "source-compatible", against the pre-1.0 no-shim rule, and `planId()` now
   carries an epic id for an epic request; `WorkerEndPortCancelTest` mostly asserts what its constructors set.
10. `EpicArchiveLedger.move` throws `UncheckedIOException` out of `archive()` instead of returning a `Refused`.
11. `settleTerminal` does not refuse an already-terminal status, so it could overwrite `released`.
12. `EpicArchiveLedgerTest`: the `wrongReason` fixture duplicates `landedCancelled`, and date literals are used against R20 (disclosed).

## Residue the landing lists

Items 1 and 2 (no durable audit intent for the ledger-side move, no persisted per-stage retry of the integrity side effects) are not honestly
bounded: the remedy they name, "assembly owns retry", is not offered by the API (minors 3 and 4). Item 3 (no through-entry timestamp) is a weak
rationale, since the plan did change the schema, but guards no specification guarantee. Item 4 (hand-written codec lists) is guarded by the parity
test and is fine. Owed outside is true as listed: the routes `POST …/archive` and `POST …/cancel`, `pm-operator epic cancel`, the catalogue
texts of `epic.through` and `epic.ended`, the archive and landing job wiring; the worker-end `cancel` mapping of `PLAN-CL-13` is incomplete (M1).

## Surface and checks that held

ADR numbers `core-store/116`, `workflow-epic/007` and `008` exist with no collision; the cited `core-store/100` and `core-spi/021` exist; the
Traceability rows (PM-WF-15, PM-WF-23) link files that exist; the `ConfigFileKindPinTest` digest was refreshed after `main` added the pin.