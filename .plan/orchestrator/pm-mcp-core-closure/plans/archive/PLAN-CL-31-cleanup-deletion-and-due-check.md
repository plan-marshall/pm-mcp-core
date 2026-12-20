# PLAN-CL-31: The cleanup's due check and the deletion of work history

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: cleanup (task 3, the check, and task 6, deleting)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-31-cleanup-deletion-and-due-check.md` and is queued as one row file, `queue/PLAN-CL-31.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R06, R07, R08, R10, R11, R12, R13, R14, R16, R18, R19, R20. (R10: every claim is proved by a test that fails first; R14: the stores a deletion touches are durable `core.store` protocols; R16: `pm-runtime` code.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-start.adoc` (the check and the deletion engine) and `pm-core/doc/developer/core-store.adoc` (the usage-aggregate row and the journaled rewrite); ADR directories `pm-runtime/doc/adr/runtime-start/` and `pm-core/doc/adr/core-store/`; layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-logging` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Make the cleanup find what is due and delete it on the operator's word. The first pass of the periodic sweep after a start and the first of each UTC day compute the work history that is due and form one job with one report. When the operator decides _delete_, the engine deletes the checked items one by one, each in its own journaled transaction with its audit record: the logs of ended jobs and the store of an unenrolled project, an archived plan replaced by a tombstone after its token figures are kept as a usage aggregate row, an archived epic likewise, and read reports through a journaled rewrite of the report journal. The token figures of the system never change by a deletion, which the plan proves across a deletion and a restart.

## Provenance

- PLAN-V2-74 D4 (the due check and the job formation; package task 3): deliverable 1. The settings it reads are PLAN-CL-29's, the journal and the decisions PLAN-CL-30's.
- PLAN-V2-74 D7 (the deletion, per kind; package task 6): deliverables 2 to 5, split by the engine and its first two kinds, the plan, the epic and the read reports.
- PLAN-V2-74 D1, D2, D3, D5, D6, D8, D9, D10: PLAN-CL-29, PLAN-CL-30 or dropped (see those plans).

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The due check and the job formation (tests first, R10, R16).** A sweep step `CLEANUP_CHECK` after the residue steps: in the first pass after the start and the first of each new UTC day it computes the items due (an item is due when its end, its archiving, its reading, or the unenrolment, is older than its duration, by `CleanupSettings` of PLAN-CL-29) and, when there are items not yet in a job and no job is open or postponed, forms one job fixed from then on, appends its `job` event and writes one report `system.cleanup_due` (`from` the machine) with the counts per kind, whose detail is the job (through `ReportSink` of PLAN-CL-20, `core.service.ReportSink`; declared here only if PLAN-CL-20 has not landed it, with that spec's name and shape): one report per job, never one per item. Never due: live work, a pending entry, an unread report, an archived plan with an undischarged owed item, a kept item, an item of an open or postponed job. Items that become due while a job is open wait for the next job. A _remind_ whose `remind_at` has passed reopens as a new job of the same items with a new report. `never` is never due. An open job is offered to the `needs_operator` summary as the kind `cleanup_due` through PLAN-CL-24's port `NeedsOperatorSource` (`pm-core` `core.service`; declared here only if PLAN-CL-24 has not landed it, with the name and shape of that spec), which this plan implements for that kind (a port, tested with EasyMock; no hard edge to PLAN-CL-24). Done when: each rule above has a test; a job forms once per day at most and one report results; a postponed job reopens after `remind_at` with a new report; a due item of a kept list never forms; an open job yields one `cleanup_due` item through `NeedsOperatorSource` and a decided job none; each fails at `820d9a5c`, where no check exists.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The deletion engine, the usage aggregate row, and the first two kinds (tests first, R10, R14, R16).** `CleanupEngine` deletes the checked items of a job `deleting` one by one, each in its own journaled transaction of its scope, appending `deleted` (or `delete_failed` with its reason, and the job continues) and the audit record `cleanup_deleted` (category `store`; kind, id, project, `job_id`, channel, size); an item no longer due when its turn comes is skipped (`no_longer_due`); a stop or crash resumes from the journal and deletes no item twice. `UsageAggregateRow` and its store persist, per plan and per epic, the figures that survive the deletion (`doc/specification/store-schemas/12-machine-stores.adoc:292`), so the system's token windows keep counting a deleted plan or epic; the row carries exactly one of `plan_id` and `epic_id` (the specification names `plan_id` alone today: this plan amends `12-machine-stores.adoc:292` to add `epic_id` with that rule, and the schema it writes for the row carries it), a row with both or neither refused; the store implements PLAN-CL-26's read port `UsageRows`, which PLAN-CL-26 declares in `pm-core` `core.spi` beside this store's module (Orchestrator (2026-12-11, grilling pass and grilling pass 2)), so the models' hourly windows read the rows. The first two kinds: the logs of ended work (`job_log`: the logs of ended jobs and the worker logs of archived plans; a job record stays with its plan) and the machine store of an unenrolled project, whole. Done when: an item is removed with its journal event and audit record; a failing item records `delete_failed` and the next is processed; a resume after a kill removes the remaining items only; a deletion leaves the aggregate rows and the figures read from them equal before and after, and after a restart; the row store answers `UsageRows` with the rows written; a row with `plan_id` and a row with `epic_id` round-trip and a row with both or neither is refused with the members named; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Plan deletion (tests first, R10, R14, R16).** An archived plan is deleted after its usage aggregate row is written: its directory `archive/<plan_id>/` (records, history, decisions, transcripts, metrics rows) is replaced by the tombstone `archive/<plan_id>/deleted.json` (`plan_id`, title, outcome, when it ended, `deleted_at`, `job_id`), so its id is never allocated again, ended work leaves it out (`timeouts/03-retention-harness-config.adoc:76`; PLAN-CL-24 D4 reads the tombstone and skips the plan) and the detail of its reports resolves to "deleted" with the date. This needs the archive layout of PLAN-CL-15. Done when: the directory holds only the tombstone, which validates and is the marker by which ended work leaves the plan out; the aggregate row exists before the first file is removed and a kill between them leaves the plan deletable again; PLAN-CL-15's archive resolver answers the deleted plan's id as deleted (the tombstone), never as absent; a plan with an undischarged owed item is never selected; each fails at `820d9a5c`. The refusal of a new plan that reuses a deleted id is not this plan's: it is PLAN-CL-59 deliverable 1's re-check, or owed where that re-check does not cover it (named in the landing).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **Epic deletion (tests first, R10, R14, R16).** An archived epic's machine store `epics/<epic_id>/` is replaced by the tombstone `epics/<epic_id>/deleted.json` likewise, after its usage aggregate row (the row carries `epic_id`, not `plan_id`). Done when: the same five properties as for a plan hold for an epic (tombstone valid, aggregate first and resumable, the id read as deleted through its tombstone, reports resolve to "deleted", figures unchanged); each fails at `820d9a5c`. The refusal of a reused epic id at creation is likewise not this plan's (PLAN-CL-59 deliverable 1's re-check, or owed).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **Read reports through a journaled rewrite (tests first, R10, R14).** `JsonlStoreFile` is never rewritten (`JsonlStoreFile.java:38`), so the deletion of read reports needs a primitive of its own: `ReportJournal.removeRead(job)` writes the surviving events to a new file under the report journal's leaf lock, records the rewrite in a journal so a crash completes or discards it, replaces the journal atomically and appends one `deleted` event carrying `last_report_id`, so the next id follows the highest ever allocated. An unread report is never removed. One ADR records the primitive. Done when: read reports are gone and unread ones remain with their ids; the id after the rewrite follows `last_report_id`; a kill at each step of the rewrite leaves a journal that the next start completes or rolls back with no report lost; a concurrent append waits on the lock; each fails at `820d9a5c`. The documentation of the package goes with it: the guides, the condensed specification sections (One Cleanup, Cleanup Journal, usage-aggregate row), the Traceability rows, the package file closed and its row in `doc/plans/README.adoc` set to `done` only if every task of the package is built (task 9, the recurring waivers, is PLAN-CL-30 deliverable 3's, landed through the edge; otherwise the landing names the remainder).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. The owed report is owed in truth: the durable claim is made true or restated to its real window (tests first, R10, R14). Added 2026-12-14 from the PLAN-CL-20 landing (`landings/PLAN-CL-20.md`, majors F1 and F2, verified at merge `9b78d1727`). (a) Verify first, at the head of `main`: `ReportJournal.append` writes the intent (`ReportJournal.java:202`) inside the sink call, after the transition has committed, so a stop between the committed transition and the sink call leaves no intent; `StalledScopeDetector.java:87` keeps a stalled hold's release in memory (`pendingReleases`), which ADR core-store/110 names as its own rejected alternative 4; `recoverOwed` has no caller outside `append` and `markRead`, and `fold()` never reads the intent, so a report owed at a stop stays invisible until some other report or read act arrives, while `runtime-start.adoc` itself says the start hook that would call it is plan-marshall-mcp's. (b) The claim and the code must agree. Either make the claim true for the one source that exists (a caller-side durable release record that the next start replays through the sink, and a start entry point that runs `recoverOwed`), or restate every claim to the window the code covers (a stop between the intent write and the journal append) and record the rest as owed outside in `doc/plans/owed-outside.adoc`. Operator decision (2026-12-19, handle-open; the operator: "1"): the claims are restated to the window the code covers (a stop between the intent write and the journal append), the caller-side durable release record and the start entry point that runs `recoverOwed` are not built here, and the rest is recorded as an owed-outside row in `doc/plans/owed-outside.adoc` with its recipient (the start hook is the assembly's, `plan-marshall/plan-marshall-mcp`). (c) The claim appears in `ReportSink` (class and `report` Javadoc), `ReportJournal` (class Javadoc), ADR core-store/110 (the consequences and the sentence that the reports of a stall that clears survive a stop exactly as those of a scope transaction), `core-store.adoc`, `runtime-start.adoc`, the `doc/Traceability.adoc` row and `doc/plans/operator-reports.adoc` ('an owed report written at the next start ... Built'): correct each, and state the retry behaviour of the port (a caller that hands a report over again after a failed append gets a second report, because the intent still holds the first; F6 of the landing).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer
7. The report journal's two Done-when gaps: the created_at test that cannot fail, and the unknown-id refusal that is not its own (tests first, R10). Added 2026-12-14 from the PLAN-CL-20 landing (`landings/PLAN-CL-20.md`, majors F3 and F4, verified at merge `9b78d1727`). (a) Verify first, at the head of `main`: `HoldReleasedReportTest.java:129` asserts `assertNotNull(report.createdAt(), ...)`, which the `Report` record's constructor already guarantees for any value, and the subject arguments (`scope_id`, `state`) and the body argument (`idle_seconds`) that `HoldReleasedReport` writes are asserted nowhere; `created_at` is the append instant, not the instant the hold released (`ReportJournal.java:188,198`), which the spec of PLAN-CL-20 deliverable 3 says it is; `ReportJournal.markRead` refuses an unknown id with a plain `IllegalArgumentException` (`ReportJournal.java:258`), the type `ReportEvent` and `ReportId` throw for a bad argument, so a caller cannot tell 'no such report' from 'bad argument', while deliverable 5 of PLAN-CL-20 asks for 'its own refusal'. (b) Inject a clock into the journal path the test uses and assert `created_at` equals it and the argument maps equal what `HoldReleasedReport` hands over; carry the release instant through the port or state in the Javadoc and the guide that `created_at` is the sink-call instant. Give the unknown-id refusal its own unchecked type that carries the id, and assert the type in `ReportJournalTest`.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
8. The sweep's kept candidates, its machine-store figure and its owed kinds are proved or said as they are
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a kind of deletion this plan could not build is listed as not built; D6: no document or Javadoc states that a report survives a stop in a window the code does not cover; the sentence of ADR core-store/110 that the reports of a stall that clears survive a stop exactly as those of a scope transaction is true or removed; a test stops between the committed transition and the sink call and shows what the chosen answer promises (the report is written once at the next start, or the window is stated as owed); the retry of a failed append is stated and tested (one report or two, as the documents say); each fails at the head of `main` before this plan; D7: `HoldReleasedReportTest` asserts `created_at` against an injected clock and each subject and body argument by name, and fails when the arguments are swapped or dropped; `created_at` is the instant the document says it is; an unknown report id is refused with a type of its own that carries the id, and a bad argument is not that type, each shown by a test that fails at the head of `main` before this plan; Leftover of the PLAN-CL-30 landing (analysis of the merge be09b8445, majors M1 to M5). A candidate whose evidence changed between the listing and the run is kept and counted: a test lists a queue task record and a job record, changes the evidence of each (the record is reopened, the job-private directory appears), applies, and asserts both survive and the report carries '(kept: evidence changed)' for each, shown by a test that fails when the re-judge at StoreResidueSweep.java:538-541 and :575-578 is removed; SweepRunTest.applyRemovesExactlyListedItems no longer claims in its display name and its class Javadoc a kept candidate that is a job record skipped at selection (StoreResidueSweep.java:505-508), and the pending-entry and filesystem steps either count a changed candidate as the other steps do or the ADR runtime-start/028 and the guide say they drop it silently. The figure runtime.disk.machine_store is measured by the periodic pass (PeriodicSweep calls the port's measure() at each pass, shown by a test that fails at be09b8445) or the DiskUse Javadoc (DiskUse.java:30-33), the guide runtime-start.adoc:1073, the spec sentences of 01-startup-recovery-drain.adoc:54 and 13-leases-integrity-testing.adoc:137 say that only the operator's sweep --apply measures it and the owed-outside register names the periodic call; which of the two is the operator's decision at the outline. The Javadoc of MachineStoreSize (lines 17-22) and runtime-metrics.adoc:28-29 stop saying that until PLAN-CL-29 lands the figure is unavailable and describe measure() and last() as built. The cache kinds of the filesystem residue are either built here or named in doc/plans/owed-outside.adoc with the plan that owns them, and FilesystemResidueSweep.java:54, SweepStep.java:77, ADR runtime-start/027 and cleanup.adoc:24 name that plan instead of 'a follow-up plan of the closure epic'. cleanup.adoc:24 names the tasks it means without the numbers 6 and 8, which the auto-numbered list no longer has.

## Standing Constraints

- **Out of scope:** the residue sweeps, the settings and the unenrolment record (PLAN-CL-29); the journal and the decisions (PLAN-CL-30); the report record, catalogue and store (PLAN-CL-20); the models' hourly windows that read the rows (PLAN-CL-26); the archive layout and its writer (PLAN-CL-15).
- **Owed outside:** `GET /api/v1/system/cleanup` and its decision routes; the privilege checks of the writes; the `pm-operator` verbs and the clients' cleanup views (`pm-mcp-server` of `plan-marshall/plan-marshall-mcp`; `pm-mcp-clients`).
- **Operator decisions still owed (R07):** none. The journaled rewrite is a design decision taken inside the plan and recorded in its ADR.
- **Operator decision (2026-12-18, handle-open; the orchestrator, confidence 80 over threshold 70) — deliverable 8, who measures the machine store:** the periodic sweep pass calls `MachineStoreSize.measure()` (`DiskUse.measure`, `DiskUse.java:61`) on every pass, as the specification, ADR core-store/110 and the `MachineStoreSize` Javadoc say; `PeriodicSweep` has no call today (`SweepRun.java:169` is the only caller). The Javadoc sentence that the figure is "unavailable until PLAN-CL-29 lands" is corrected in the same deliverable.
- Orchestrator (2026-12-11, grilling pass 2): the port `UsageRows` is declared by PLAN-CL-26 in `pm-core` (`core.spi`), so the `pm-core` row store of deliverable 2 can implement it; `NeedsOperatorSource` is declared here only if PLAN-CL-24 has not landed it (the clause PLAN-CL-19 carries); a plan the cleanup deleted is left out of ended work, as PLAN-CL-24 D4 reads it.
- Operator (2026-12-11, grilling pass 3, I17): the usage-aggregate row gets `epic_id`, exactly one of `plan_id` and `epic_id` per row; this plan amends `12-machine-stores.adoc:292` and the schema it writes for the row.
- Orchestrator (2026-12-11, grilling pass 3, C-9, ~75 %): `ReportSink` is declared here only if PLAN-CL-20 has not landed it, with PLAN-CL-20's name and shape (`core.service.ReportSink`); PLAN-CL-20 is a hard edge of this plan, so the clause is a guard only.
- Orchestrator (2026-12-11, grilling pass 4, D-16, ~90 %): the aggregate row's figures come from `UsageAggregate`, not `PlanTokens`.
- Orchestrator (2026-12-11, grilling pass 4, D-17, ~70 %): deliverables 3 and 4 prove that PLAN-CL-15's resolver (and the epic's tombstone) answers a deleted id as deleted; the refusal of a new scope that reuses the id is PLAN-CL-59 deliverable 1's re-check, or owed.
- Orchestrator (2026-12-11, grilling pass 4, D-18, ~95 %): the `NeedsOperatorSource` declare-if-absent clause cites PLAN-CL-19 only; PLAN-CL-14 adds no kind.
- Operator (2026-12-11, grilling pass 5, M6): cleanup task 9 (the recurring waivers) is PLAN-CL-30 deliverable 3's, so this plan's close of the package (deliverable 5) can fire once every other task is built.
- **ADR rule (R11):** the next free number in `pm-core/doc/adr/core-store/` and `pm-runtime/doc/adr/runtime-start/` at outline time, renumbered against `origin/main` before finalize and after every rebase.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited. A deletion never follows a link out of the directory it removes.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.
- Re-grounded 2026-12-19 at `6ea9abe1f`: the Expected Surface entry `UnknownReportException.java` of `pm-core/.../core/store/` is absent at the head and the name occurs nowhere in `*/src`. The deliverable that names it re-reads the owed-report refusal first and says in the progress note what it found.

## Claim Labels

- OBSERVED: `doc/specification/timeouts/03-retention-harness-config.adoc:43-79` holds the due rules, the never-due list, the check, the journal's events and the deletion and tombstone rules; `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc:46-57` names the check as the third sweep item.
  - verdict: corroborated | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf
- OBSERVED: `JsonlStoreFile.java:38` states a JSONL store is never rewritten; no usage-aggregate row or store exists (`UsageAggregate` is never persisted, ADR 030); the archive writer exists: `PlanArchive.archive()` (`PlanArchive.java:129`, PLAN-CL-15 landed; layout `archive/<plan_id>/`, `PlanArchive.java:20-35`) (re-grounded 2026-12-18 at `a69fa7afc`, cleanup).
  - verdict: contradicted | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf; claim bullet corrected in place
- OBSERVED: `doc/specification/store-schemas/12-machine-stores.adoc:292` specifies the usage-aggregate row that survives a deletion, with `plan_id` (the deleted plan) and no `epic_id`; this plan amends it (I17).
  - verdict: contradicted | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf; claim bullet corrected in place
- OBSERVED: the machine-scope precedent for a journaled removal is `OwedAuditEvents` and the transaction journal of `core.store`.
  - verdict: corroborated | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf
- HYPOTHESIS: the usage-aggregate row has no schema file at `820d9a5c` and the plan writes one with its parity test (a file of the module that implements it, ADR 016) — verify-first by listing `core/store` schemas; if the specification names a schema, the plan uses it.
  - verdict: corroborated | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf
- HYPOTHESIS: the archived plan's records are enumerable through the PLAN-CL-15 layout, and their metrics rows give the aggregate's figures through `UsageAggregate` (`pm-core` `core.store`), not `PlanTokens` (`pm-workflow`, which `pm-runtime` and `pm-core` may not read) — verify-first at PLAN-CL-15's landing.
  - verdict: corroborated | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf
- Verify-first clause: the outline reads the specification, the journal of PLAN-CL-30 and the archive of PLAN-CL-15 at the head of `main` before it scopes; a refutation loops back to re-scope.
  - verdict: corroborated | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/CleanupCheck.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/CleanupEngine.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/CleanupItemKind.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/PlanDeletion.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/EpicDeletion.java` (new)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/PeriodicSweep.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/SweepStep.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/UsageAggregateRow.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/UsageAggregateRowStore.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ReportJournal.java` (created by PLAN-CL-20; this plan adds the swap)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ArchiveTombstone.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/NeedsOperatorSource.java` (`PLAN-CL-24`'s port; declared here only if that plan has not landed it, name as in that spec)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/ReportSink.java` (`PLAN-CL-20`'s port; declared here only if that plan has not landed it, name and shape as in that spec)
- HYPOTHESIS: `pm-core/src/main/resources/de/planmarshall/core/store/usage-aggregate.schema.json` (new, name at outline; with `plan_id` and `epic_id`, exactly one) and its parity test
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/CleanupCheckTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/CleanupEngineTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/PlanDeletionTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/start/EpicDeletionTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/UsageAggregateRowStoreTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ReportJournalRewriteTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java` [append]
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/testing/generators/RuntimeGenerators.java` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/log/CoreLogMessages.java` [append]
- OBSERVED: `pm-runtime/doc/developer/runtime-start.adoc`
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- HYPOTHESIS: `pm-core/doc/adr/core-store/NNN-the-report-journal-is-rewritten-through-a-journaled-swap.adoc` (new; NNN the next free number at outline)
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-start/NNN-a-deletion-is-journaled-item-by-item.adoc` (new; NNN the next free number at outline)
- OBSERVED: `doc/specification/timeouts/03-retention-harness-config.adoc`
- OBSERVED: `doc/specification/store-schemas/12-machine-stores.adoc` (the usage-aggregate row gains `epic_id`, `:292`)
- OBSERVED: `doc/plans/cleanup.adoc`
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/log-messages/pm-core.adoc` and `doc/log-messages/pm-runtime.adoc`, the generated listings of the modules' log messages, regenerated by the holder tests (R12)
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `CleanupJournal.java` and `CleanupDecisions.java` (PLAN-CL-30's, called through their API), `CleanupSettings.java` (PLAN-CL-29's), `JsonlStoreFile.java` (never rewritten, the swap is its own primitive), the archive writer of PLAN-CL-15.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/JournalReportSink.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/StalledScopeDetector.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ReportJournalTest.java` [append]
- OBSERVED: `pm-core/doc/adr/core-store/110-the-report-journal-is-one-leaf-locked-journal.adoc`
- OBSERVED: `doc/plans/operator-reports.adoc`
- OBSERVED: `doc/plans/owed-outside.adoc` [append]
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/HoldReleasedReportTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/HoldReleasedReport.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/UnknownReportException.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/StoreResidueSweep.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/DiskUse.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/MachineStoreSize.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/StoreResidueSweepTest.java` [append]
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/SweepRunTest.java`
- OBSERVED: `pm-runtime/doc/developer/runtime-metrics.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-CL-30, PLAN-CL-20, PLAN-CL-15, PLAN-CL-29, PLAN-CL-26
- Waits outside this epic: none.
- PLAN-CL-29 supplies the settings and the unenrolment record the check reads; PLAN-CL-26 the port `UsageRows` (`pm-core` `core.spi`) that deliverable 2's row store implements. This plan implements PLAN-CL-24's `NeedsOperatorSource` for `cleanup_due` (a port, no hard edge); PLAN-CL-20's `ReportSink` is present through the edge (declared here only if absent).
- Overlaps with PLAN-CL-20 in `ReportJournal.java` (this plan adds the swap after it) and with PLAN-CL-20 and PLAN-CL-30 in `LockKey.java`, `CoreGenerators.java`, `core-store.adoc` and `12-machine-stores.adoc`; with PLAN-CL-27 and PLAN-CL-29 in the `runtime-start` package, `PeriodicSweep.java` (PLAN-CL-29 first) and `RuntimeLogMessages.java` (append-shaped); run this plan last of the cleanup chain.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-31-cleanup-deletion-and-due-check.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
