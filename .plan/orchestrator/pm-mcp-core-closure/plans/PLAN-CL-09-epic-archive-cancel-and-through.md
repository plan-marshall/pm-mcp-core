# PLAN-CL-09: How an epic ends: through, archive and cancel

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
package: epic-resource-and-release, epic-auto

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-09-epic-archive-cancel-and-through.md` and is queued as one row file, `queue/PLAN-CL-09.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20. (R14: the archive move is a durable multi-step protocol; R15: the `pm-workflow` checklist.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-epic.adoc` (additive sections) and `pm-core/doc/developer/core-store.adoc` (the header member of deliverable 1); ADR directories `pm-workflow/doc/adr/workflow-epic/` and `pm-core/doc/adr/core-store/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`; say in the first progress note which you read.

## Objective

An epic ends in one of three ways: the operator archives it once it is through, the operator cancels it, or the release of the project ends it (`PLAN-CL-13`). This plan builds the first two in `pm-workflow`: the through predicate and the archive check with the completion review's record, the move of the ledger to `.marshall/archived-epics/` with the outcomes of `epic.next-work` that take an archive to its landed end, and the cancel with its choice for the epic's plans. An epic ends only after its archived ledger has landed (PM-WATCH-DISP-50). Nothing of it exists at `d9f4aa11`.

## Provenance

- old PLAN-V2-27 D5 (archive: completion review first, the archive check, `epic.archive`, kept findings and watches carried, `terminal_reason` `completed`): deliverables 1 and 2.
- old PLAN-V2-38 D8 (through: the epic is through when every row is shipped or ended; with automatic on the completion review and `epic.through`, with it off the review runs at the archive): deliverable 1.
- old PLAN-V2-27 D6 (cancel with the operator's reason and the choice for its plans; `epic.aborted` with `terminal_reason` `cancelled`): deliverable 3. Its rename of the code value `abandoned` is closed: `EpicHeader.TerminalReason` holds `completed` and `cancelled` only at `d9f4aa11`, nothing to rename.
- pkg `epic-resource-and-release` T4 (archive) and T5 (cancel): deliverables 2 and 3 (and 1); T3 (next plan) is `PLAN-CL-08`, T6 (release) is `PLAN-CL-13`, T1 and T2 (the resource and its endpoints) are foreign.
- pkg `epic-auto` T6 (through): deliverable 1. The close of the package `epic-auto` (row flipped, file deleted) falls to the later of this plan and `PLAN-CL-12` (grilling pass 5, B-5).
- Watch PM-WATCH-DISP-50 (the epic ends only after its archived ledger landed): deliverables 2 and 3.
- The integrity hold's act _abort_ that offers this cancel (old PLAN-V2-21 D7): its offering is the holds plan `PLAN-CL-17`; this plan builds the cancel it offers, including the direct entry into `epic.aborted` that commits nothing from a tampered ledger.

## Deliverables

Three deliverables, one commit per concern, tests first (R10). Each re-reads its points at the head of `main` first and says in its progress note what it found.

1. **Through, the archive check and the completion review's record.** `EpicThrough` answers whether an epic is through (every row shipped or ended, no message pending, every landing analysed, the ledger landed; Model Work § Epic Workflow, _Next work_) and what the mode does then: with `auto_start` on the epic runs `epic.review-completion` and reports `epic.through` (written once after the deciding transaction committed and outside it, through `PLAN-CL-20`'s port `core.service.ReportSink`, EasyMock in the tests, no hard edge; declared here only if `PLAN-CL-20` has not landed it, with that spec's name and shape); with it off it reports that it is through and the completion review runs at the operator's _archive_, before the check. `EpicThrough` is the predicate of the outcome `through` of `epic.next-work`, which this plan adds to `PLAN-CL-08`'s `EpicNextWork` in its fixed place (B-2). `EpicArchiveCheck` is `epic.check-through`; the operator's _archive_ first calls `PLAN-CL-07`'s `EpicActGuard`, so an ended epic refuses it (B-3), and then the check: no plan of the epic running, pausing or paused, every row shipped or ended, no `open` finding, the ledger landed, the completion review done; it answers `through` or `not_through` with what is open, each item leading to it, and lists the kept findings and the watches the archive carries (the open-finding filter is `PLAN-CL-06`'s register read). The completion review's result (its time and verdict) is recorded as a new member of the epic header (`epic.schema.json`, `EpicHeader`, `EpicHeaderCodec` and `EpicHeaderSchemaParityTest` changed together, written through `PLAN-CL-05`'s `EpicHeaderStore.update(...)`; the delegated decision below), and a review that proposed rows (`continue`) is not a completion. A `complete` verdict records the review and never archives. Documentation inside this deliverable: guide section, ADR on the record's carrier, Traceability rows, task T6 removed from `doc/plans/epic-auto.adoc`; if `PLAN-CL-12` has landed, this plan also flips the `epic-auto` row to `done` and deletes the package file (B-5).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **The archive of the ledger and the outcomes that take it to its end.** `EpicArchiveLedger` is `epic.archive-ledger`: it moves the epic's ledger directory inside the shared epic worktree to its archived directory, both answered by `PLAN-CL-84`'s `EpicLedgerResolver` (`.marshall/epics/<epic_id>/` and `.marshall/archived-epics/<epic_id>-<YY-MM-DD>/`, UTC date) through a port this plan declares (EasyMock in the tests; the assembly fills it; no hard edge, G4), so this plan holds no path rule of its own (B-6), and sets the header terminal with `terminal_reason` `completed` and `archived_at` (`EpicHeader.terminated`), as one resumable protocol: a crash between the header write and the move, or after the move, is completed by the next run (R14), and the dated suffix is never parsed for identity. `EpicNextWork` gains the archive outcomes in their fixed place: while `archived_at` is set the epic starts and serves nothing and takes only `archive_uncommitted`, `ledger_unlanded`, `archive_landed`, `cancel_landed` and `idle`; `archive_landed` selects for the `terminal_reason` `completed` and `cancel_landed` for `cancelled` (`model-work/08-epic-coordination.adoc:60-61`), so the epic ends in `epic.archived` only on the landed archive and in `epic.aborted` only on the landed cancel (B-1); a commit that steps out or a landing that fails keeps it non-terminal and resumes at the next ledger commit or default-branch advance. Whether the archive commit stepped out and whether the ledger landed are read from `PLAN-CL-84`'s `LandingOutcome` (the epic landing job and the shared epic worktree) through a port this plan declares and tests with EasyMock, with no hard edge (G4). Documentation: guide section, ADR, and `doc/specification/filesystem-layout/03-project-store.adoc` § Epic Archive condensed to the one statement of what the specification requires with a link to the guide (R05; no "Implemented by … remaining:" prose).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
3. **Cancel.** `EpicCancel` is the operator's cancel of an epic with its reason and its choice for the epic's plans: cancel them too, each with the outcome `cancelled` through the plan end of `PLAN-CL-16`, or let them run on detached (Model Work § Server-Started Plans, _Children of a Terminal Epic_). It refuses on an ended epic (`PLAN-CL-07`), withdraws the epic's open tasks and asks for their workers to be ended through the `core.spi` port `WorkerEndPort` (`pm-core`) that `PLAN-CL-14` declares with its request kind `pause_at_once` (this plan's edge `PLAN-CL-08` builds on `PLAN-CL-14`, so the port exists): this plan adds the request kind `cancel`, never an `EndCause`, and follows `PLAN-CL-14`'s implementation pattern, in which `pm-runtime` implements the port in `runtime.worker` by mapping each kind onto its `EndCause`; the mapping of `cancel` onto the cancel cause, whose `end_reason` is the existing `withdrawn`, is added by `PLAN-CL-13` deliverable 2 together with that cause (H10; `PLAN-CL-13` builds on this plan) (grilling pass 5, C-6); the port is tested with EasyMock. It takes the epic through the archive path (`epic.archive` with the reason, committed and landed; the move's own transaction sets the header `terminal` with `terminal_reason` `cancelled` and `archived_at` through `EpicHeader.terminated`, `epic.schema.json:48-49`) to `epic.aborted` through the outcome `cancel_landed -> epic.aborted` of deliverable 2 (B-1), the reason text going to the audit record and never into the header. It implements the epic half of `PLAN-CL-15`'s `ScopeEnd` (the terminal reason `cancelled` onto `EpicCancel`, and the integrity direct entry below), tested against the port's request types (C-5); `PLAN-CL-17` reaches the epic cancel through that port. This plan is the single writer of the epic's `terminal_reason` for `completed` (deliverable 2) and `cancelled` (this deliverable): in the ledger header through `EpicHeader.terminated` and in the epic scope's machine-store status through the status codec member `PLAN-CL-22` types (it lands before this plan through `PLAN-CL-16`); `released` is `PLAN-CL-13`'s, and a plan's end writes its `outcome`, never a `terminal_reason`. The cancel that resolves an integrity hold enters `epic.aborted` directly and commits nothing from the tampered ledger. Every end is told in the epic's events and reported once as `epic.ended` through `ReportSink`, after the ending transaction committed (as `epic.through` in deliverable 1). Documentation: guide section, ADR, the closing of the package tasks.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: the operator's archive refused by `EpicActGuard` on a terminal and on a released epic and offered on an active one (B-3); `through` selects in its place of `EpicNextWork`'s order; the archive check held by each of its five conditions in turn, with a matched passing control; an open finding holds it and kept findings and watches are listed as carried; through with automatic on and off, `epic.through` handed to `ReportSink` once with automatic on (EasyMock); a `continue` review is no completion; T6 is removed from `doc/plans/epic-auto.adoc`, and the package is closed if `PLAN-CL-12` has landed, otherwise left to it and so reported (B-5). Fails at `d9f4aa11` (no class exists), passes after.
- D2: the move and the header write complete after a crash injected between them (both orders), and a second run changes nothing; the archive outcomes select in the pinned order; while `archived_at` is set no row starts and no task is served; a failing landing and a commit that steps out keep the epic non-terminal and resume. The epic reaches `epic.archived` only on `archive_landed` (`terminal_reason` `completed`) and `epic.aborted` only on `cancel_landed` (`cancelled`), the order of `archive_uncommitted`, `ledger_unlanded`, `archive_landed`, `cancel_landed`, `idle` pinned against the excerpt of Model Work § Epic Workflow, with `epic.ended` handed to `ReportSink` once; both directories of the move come from the resolver port (EasyMock), and no path is composed in this plan.
- D3: cancel with each choice for the plans (the cancelled plans each end `cancelled`, the detached plans run on untouched), refused on an ended epic, the workers of the withdrawn tasks asked to end through `WorkerEndPort` with the kind `cancel` (EasyMock); the header's `terminal_reason` `cancelled` is written with the archive move, and the epic-scope status `terminal_reason` and the state `epic.aborted` follow only the landed archive (`cancel_landed -> epic.aborted`; B-4); the integrity cancel enters `epic.aborted` and the ledger bytes are unchanged and uncommitted; the epic half of `ScopeEnd` answers each of the port's request types (C-5).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed), `verify -Pcoverage` and `verify` of `pm-workflow` and `pm-core` (the header member) green; the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`.
- **Sonar:** the open-finding read at the head (open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the release of a project (`PLAN-CL-13`); next plan and the settings (`PLAN-CL-08`); the plan end itself and the plan archive (`PLAN-CL-15`, `PLAN-CL-16`); the offering of the cancel as a hold's act (`PLAN-CL-17`); the epic landing job, the commit state and the shared epic worktree with its resolution seam (`PLAN-CL-84` builds them; this plan consumes its `LandingOutcome` through a port, G4); the unit text of `epic.pmwf`.
- **Owed outside:** the routes `POST …/archive`, `POST …/cancel` and `pm-operator epic cancel <epic_id> --reason …` (`plan-marshall-mcp`, `pm-mcp-clients`); the registrations of the reports `epic.through` and `epic.ended`; the archive/landing job wiring in the assembly.
- **Operator decisions still owed (R07):** none.
- Orchestrator (2026-12-11, grilling pass; edge policy G4): the epic landing job and the shared epic worktree are `PLAN-CL-84`'s; this plan consumes its `LandingOutcome` through a port tested with EasyMock and declares no hard edge to it. The epic linkage (`PLAN-CL-81` deliverable 3) is read the same way.
- **ADR rule:** the next free number in `pm-workflow/doc/adr/workflow-epic/` and `pm-core/doc/adr/core-store/` at outline time and again before finalize (R11); never assume one.
- No new hand-written double; no dependency or plugin; no `pom.xml` edit; format versions stay 1 (a header member is added to version 1, as the epic header was written); pre-1.0, no shim.
- Where the project analyses its pull requests with Sonar: an open finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.
- Operator (2026-12-11, grilling pass 2, H10): the worker end cause for a cancel that `EndCause` lacks is added by `PLAN-CL-13` deliverable 2 in `pm-runtime`; this plan adds no end cause itself (revised by B-4 below: it reaches that cause only through the `core.spi` request, never as a value).
- Orchestrator (2026-12-11, grilling pass 3, B-4, ~70 %): `pm-workflow` never names `EndCause`; the cancel asks for the worker end through the `core.spi` port `WorkerEndPort` with a request carrying its own end kind `cancel`; `cancel` maps onto `EndCause`'s cancel cause, whose `end_reason` is the existing `withdrawn` (no schema change of `job-record.schema.json` or `WorkerState.EndReason`). (Revised by grilling pass 5, C-6: the port is `PLAN-CL-14`'s, not declared here, and the mapping is `pm-runtime`'s, not the assembly's.)
- Orchestrator (2026-12-11, grilling pass 5, C-6 follow-up, ~75 %): `PLAN-CL-14`'s implementation refuses an unmapped kind; until `PLAN-CL-13` maps `cancel`, the cancel's worker-end request is refused, the withdrawal of the tasks still commits, and the landing reports the worker end of a cancel as not built until `PLAN-CL-13`.
- Orchestrator (2026-12-11, grilling pass 5, C-6, ~75 %): `PLAN-CL-14` declares the one `core.spi` `WorkerEndPort` with the request kind `pause_at_once`, implemented in `pm-runtime` `runtime.worker` by mapping each kind onto its `EndCause`; this plan adds the kind `cancel` and follows that pattern; the `cancel` mapping is added by `PLAN-CL-13` deliverable 2 with its cause (H10).
- Orchestrator (2026-12-11, grilling pass 5, B-2, ~75 %): the predicate of `through` is this plan's deliverable 1, added to `EpicNextWork` here; the archive outcomes, `cancel_landed` included, are deliverable 2's.
- Orchestrator (2026-12-11, grilling pass 3, D-4, ~85 %): this plan writes the epic's `terminal_reason` `completed` and `cancelled` (ledger header and epic-scope status); `released` is written by `PLAN-CL-13` for an epic only; a plan's end writes `outcome` and its reason, never `terminal_reason`.
- Orchestrator (2026-12-11, grilling pass 4, B-6, ~75 %): deliverable 2 takes the ledger and the archived directory from `PLAN-CL-84`'s `EpicLedgerResolver` through a port declared here (EasyMock, no edge); this plan has no path rule of its own.
- Orchestrator (2026-12-11, grilling pass 4, B-3/D-1, ~85 %): `epic.through` and `epic.ended` are written through `PLAN-CL-20`'s `core.service.ReportSink` after the transaction committed (EasyMock, no edge); declared here only if `PLAN-CL-20` has not landed it, with that spec's name and shape.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the completion review is recorded as a member of the epic header (`epic.schema.json`), changing the file set by that schema, its record and codec and their parity test (~70 %).

## Claim Labels

At HEAD `d9f4aa11` (origin/main; its one change since `820d9a5c` is the epic header record, #847).

- OBSERVED: `EpicHeader.terminated(TerminalReason, archivedAt)` sets lifecycle `terminal`, and `TerminalReason` holds `completed` and `cancelled` — `pm-core/src/main/java/de/planmarshall/core/store/EpicHeader.java:130, 230-234`.
- OBSERVED: `epic.schema.json` describes `lifecycle` terminal as set by `epic.archive-ledger` together with `terminal_reason` and `archived_at`, and `archived_at` as the flag while which `epic.next-work` starts and serves nothing; the release never writes the ledger header.
- OBSERVED: the epic header and the register item schema have no member for a completion review; the epic's registers carry `open`, `kept`, `dropped`, `promoted` — `epic.schema.json` (`properties`), `register-item.schema.json` (`state`).
- OBSERVED: the archive path, its dated directory name and the landing-before-terminal rule are stated in `doc/specification/filesystem-layout/03-project-store.adoc` § Epic Archive and `doc/specification/model-work/08-epic-coordination.adoc` § Epic Workflow; no class implements them (`EpicHeaderStore` takes a ledger directory and the epic lock, `EpicHeaderStore.java:49`).
- OBSERVED: the task record has a `WITHDRAWN` outcome and a worker end reason `WITHDRAWN` exists; `EndCause` has no cancel or release cause — `pm-core/src/main/java/de/planmarshall/core/queue/QueueTaskRecord.java:320, 369`, `pm-runtime/src/main/java/de/planmarshall/runtime/worker/EndCause.java`.
- OBSERVED: no resolver of the epic linkage (`orchestrated`, `detached`) and no epic landing code exists in the three modules.
- HYPOTHESIS: the withdrawal of an epic's open tasks reaches their workers through the existing task-queue and worker-ending path — confirm/refute at `pm-runtime/.../worker/WorkerEnding.java` and `WorkerSupervisor.java` (verify-at-outline); `pm-workflow` reaches that path only through `PLAN-CL-14`'s `core.spi` port `WorkerEndPort` (kind `cancel`, added here), whose `pm-runtime` implementation maps it onto the cancel cause `PLAN-CL-13` deliverable 2 adds to `EndCause` (`end_reason` `withdrawn`; grilling pass 2 H10, pass 3 B-4, pass 5 C-6); this plan adds no end cause.
- OBSERVED: `pm-core`'s `core.spi` holds no worker-end port at the head (`JobStarter`, `QueueTaskCreator` and others, no `WorkerEndPort`) — `pm-core/src/main/java/de/planmarshall/core/spi/`; `PLAN-CL-14` declares it before this plan (C-6); `EndCause` maps `PAUSE_AT_ONCE` and `OFF_TRACK` to `WorkerState.EndReason.WITHDRAWN` — `EndCause.java:39, 45`.
- HYPOTHESIS: the plans' cancel is called through the port that `PLAN-CL-15` builds in `pm-core` (`ScopeEnd`), whose epic half this plan implements (C-5) — confirm/refute against that plan's landed code (verify-at-outline).
- Verify-first clause: the register filter of `PLAN-CL-06`, the header-store method `update(...)` of `PLAN-CL-05` and the plan-end port of `PLAN-CL-15`/`PLAN-CL-16` are read at the head before the deliverables are scoped; a refutation loops back to re-scope.

## Expected Surface

Declared by file; new files marked.

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicThrough.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicArchiveCheck.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicArchiveLedger.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicCancel.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicNextWork.java` — created by `PLAN-CL-08`, extended here
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicArchiveCheckTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicArchiveLedgerTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicCancelTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicNextWorkTest.java` — created by `PLAN-CL-08`, extended here
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/WorkerEndPort.java` and its request kind — created by `PLAN-CL-14`, extended here with the kind `cancel` (C-6; names as `PLAN-CL-14` landed them)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/ScopeEnd.java` — created by `PLAN-CL-15`, read here; its epic half implemented by a new `pm-workflow` `workflow.epic` class (name at outline; C-5)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the ledger-directory port of deliverable 2 (new; the ledger and archived directory of `PLAN-CL-84`'s `EpicLedgerResolver`, name at outline; B-6)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the landing-outcome port of deliverable 2 (new; whether the archive commit stepped out and the ledger landed, from `PLAN-CL-84`'s `LandingOutcome`; names no `pm-workflow` type; name at outline; grilling pass 5, B-6)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the epic-linkage port (new; `PLAN-CL-81` deliverable 3's linkage, read for the detached plans of deliverable 3; names no `pm-workflow` type; name at outline; grilling pass 5, B-6)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/ReportSink.java` (new only if `PLAN-CL-20` has not landed it, with that spec's name and shape)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/EpicHeader.java` (the completion review member)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/EpicHeaderCodec.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/epic.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/EpicHeaderSchemaParityTest.java`
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-epic.adoc`
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-epic/NNN-the-archive-moves-the-ledger-in-two-resumable-steps.adoc` (new; the number is the next free one at outline)
- OBSERVED: `doc/specification/model-work/08-epic-coordination.adoc`
- OBSERVED: `doc/specification/filesystem-layout/03-project-store.adoc`
- OBSERVED: `doc/implementation-watch/model-work.adoc`
- OBSERVED: `doc/plans/epic-resource-and-release.adoc`
- OBSERVED: `doc/plans/epic-auto.adoc` (T6 removed; deleted if this plan is the later of it and `PLAN-CL-12`, B-5)
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `pm-runtime` (the worker end, its cancel cause in `EndCause` and the mapping of the kind `cancel` in `PLAN-CL-14`'s `runtime.worker` implementation, both added by `PLAN-CL-13`, and the release), the queue and inbox stores, the plan end of WS-04.

## Dependencies and Sequencing

- Depends on: PLAN-CL-08, PLAN-CL-15, PLAN-CL-16
- Waits outside this epic: none.
- Sequencing note (orchestrator, 2026-12-10, edge policy G4 of 2026-12-11): the epic linkage is PLAN-CL-81 deliverable 3, and the epic landing job with its `LandingOutcome` and the `EpicLedgerResolver` that answers the ledger and archived directories (B-6) are PLAN-CL-84's; all are read through ports this plan declares (EasyMock in tests), with no hard edge. `PLAN-CL-20`'s `ReportSink` is called through its port, no edge.
- Overlaps with: `PLAN-CL-08`, `PLAN-CL-10`, `PLAN-CL-11`, `PLAN-CL-12` (the guide, the specification part, `doc/implementation-watch/model-work.adoc`, and `EpicNextWork`); `PLAN-CL-13` closes the package `epic-resource-and-release` and edits its package file after this plan; `PLAN-CL-12` shares `doc/plans/epic-auto.adoc`, and the later of the two closes it (B-5).
- Adjacent to: `PLAN-CL-17` (offers the cancel as a hold's act) and `PLAN-CL-13` (ends epics `released` by its own transition into `epic.aborted`, bypassing the archive built here; adds the worker end cause for a cancel to `EndCause` and maps this plan's `WorkerEndPort` kind `cancel` onto it in `PLAN-CL-14`'s `pm-runtime` implementation; `PLAN-CL-13` builds on this plan, H10, B-4, C-6), `PLAN-CL-14` (declares `WorkerEndPort`; reached through this plan's edge to `PLAN-CL-08`, C-6) and `PLAN-CL-15` (its `ScopeEnd`, whose epic half deliverable 3 implements, C-5).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-09-epic-archive-cancel-and-through.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
