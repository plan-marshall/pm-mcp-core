# PLAN-CL-30: The cleanup journal and the operator's decisions

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: cleanup (tasks 4 and 5: the journal and the decisions; task 9: the recurring waivers)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-30-cleanup-journal-and-decisions.md` and is queued as one row file, `queue/PLAN-CL-30.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R06, R07, R08, R10, R11, R12, R13, R14, R18, R19, R20. (R10: every claim is proved by a test that fails first; R13: `format_version` stays `1`; R14: the journal is a durable `core.store` protocol.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (a section on the cleanup journal); ADR directory `pm-core/doc/adr/core-store/`; layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Give the cleanup its journal and its decisions. Work history goes only on the operator's word, so the machine keeps one append-only journal of the cleanup (`state/cleanup.jsonl`, its own leaf lock like the report journal) whose events are the job with its items, the decision taken, the deletion of each item and its failure, and the kept items and their release. A job's state (`open`, `postponed`, `deleting`, `done`), its summary counts and the kept list are the fold of those events. The three decisions, delete, remind and ignore, are taken once: the first wins, a later one is answered with the decision taken. The plan also counts the recurring waivers over the audit log's `waiver_waived` records of the last 90 days, a count no deletion lowers. The deletion itself and the check that forms a job are PLAN-CL-31.

## Provenance

- PLAN-V2-74 D5 (the cleanup journal, its record, codec, store and fold; package task 4): deliverable 1.
- PLAN-V2-74 D6 (the decisions delete, remind and ignore, the kept list and its release; package task 5): deliverable 2.
- Package task 9 (the recurring waivers counted over the audit log; no old deliverable carried it; Operator (2026-12-11, grilling pass 5, M6)): deliverable 3.
- PLAN-V2-74 D1, D4, D7, D8, D9, D10: PLAN-CL-29, PLAN-CL-31 or dropped (see those plans).

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The cleanup journal (tests first, R10, R14).** The records of `cleanup-event.schema.json` (`job`, `decided`, `deleted`, `delete_failed`, `kept`, `released`) as records with a strict codec, the id `cln-NNNN` (allocated after the highest id of the journal), and `CleanupJournal` over `state/cleanup.jsonl` with its own leaf lock (`LockKey.cleanup`) and the JSONL append path. A job event carries its items (kind, id, project, title, outcome, ended at, size, the duration and its source); the fold gives each job its state and its summary counts per kind and the space it frees, and gives the kept list. A schema-parity test pins the members both ways. The documentation of the journal goes with it: the guide section, one ADR for the placement and the lock, the condensed specification section of the Cleanup Journal, the Traceability rows. Done when: each event round-trips and a member outside the schema is refused; the fold after a reload equals the fold before; two concurrent appends allocate two ids; a torn tail is repaired by the next append; `LockKeyTest` and `LockOrderTest` show the key at the leaf level; the parity test fails at `820d9a5c` (no codec exists) and passes after.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The decisions (tests first, R10, R14).** `CleanupDecisions` takes the operator's three acts on a job: _delete_ with the unchecked items (the checked ones are deleted, the unchecked kept for good), _remind_ (nothing deleted; the job is `postponed` with when it comes back) and _ignore_ (nothing deleted; every item kept for good); each appends one `decided` event with the channel, the device and when, and a `kept` event per kept item. The first decision of a job is the one taken; a later one on a decided job is answered with the decision taken, unchanged and appending nothing. The kept list can be written whole: an item left out is released (one `released` event) and is due again at the next check. Remind's reopening after the reminder is the check of PLAN-CL-31. Done when: each act appends its events once; a second decision on a decided job returns the first and changes nothing; a kept item is excluded from a later job's population input; a released item appears again; a decision on an unknown job is refused; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The recurring-waiver count (tests first, R10).** `RecurringWaivers` (`pm-core`, `core.store`, name at outline) is a reader over the `waiver_waived` records of the audit log (`event: waiver_waived`, an `operator` record with the gate and its `reason_class`, `12-machine-stores.adoc:351`) of the last 90 days: per gate identifier, the plans that waived it in the window, and the gates waived in three or more plans, the recurring waivers (`timeouts/03-retention-harness-config.adoc:79`; `phase-workflows/02-planning-lanes-phases-3-4.adoc:237`). It reads the audit log only, never a plan's stores, so a plan the cleanup deleted still counts. Verify first how `AuditLog` (`read`, `snapshot`) and the rotated audit files expose the records of the window; a file outside the Expected Surface stops the plan and is reported (R07). The mirror itself is typed here and written elsewhere: deliverable 3 adds the `operator` audit events `waiver_waived` and `waiver_revoked` with their `details{plan_id, waiver_id, gate, mode, reason_class}` (`12-machine-stores.adoc:351`) to `AuditEvent`, the record this reader reads; no production code of this repository appends a waiver (`WaiverLog.append` has no caller at `5e1cef34e`), so the append of the mirror beside each `waivers.jsonl` line is owed to the waiver act's route (`plan-marshall/plan-marshall-mcp`) and named in the landing and the owed-outside register. The trigger of the `lessons-capture` signal gate and the listing in the project's status are not built here. The package file loses task 9 with this deliverable. Done when: a fixture audit log with one gate waived in three plans and another in two yields the first as recurring and the second not; a record older than 90 days is not counted; the count is the same after the waiving plans' stores are deleted (the audit records kept); each fails at `820d9a5c`, where no reader of `waiver_waived` exists.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. The ended-record sweep keeps what its scope still lists and records before it deletes
5. List and apply share one selection
6. The disk-use port answers the last measurement and never a false zero
7. An id-less decision row is skipped and the audit index is never a rotated file
8. The residue claims say what the sweep does: caches and questions

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; Added 2026-12-14 from the PLAN-CL-29 landing (landings/PLAN-CL-29.md, majors F1 and F5, verified at merge b5f5f3181). Verify first at the head of main: StoreResidueSweep.endedCandidates/sweepQueue (:278-291, :351-387) select every queue task of QueueStore.ofProject whose closedAt is before the cutoff and never read task.scope(), although the queue holds PLAN, EPIC, WORKSPACE and MACHINE tasks and the specification keeps the records its scope still lists; sweepJob/removeJob (:404-453) select every settled job record of JobRecordStore.ofProject (scopes PLAN, EPIC, WORKSPACE, PROJECT, MACHINE and ENTRY) past the window, while the class Javadoc (:73-74) and runtime-start.adoc (:1037-1038) say a job record of a plan or epic is kept; no JobRecord is created in StoreResidueSweepTest and the ended-record tests cover queue tasks of WORKSPACE scope only; sweepQueue (:378-381) and removeJob (:445-447) call deleteRecord before auditSink.append, the reverse of FilesystemResidueSweep.removeRecorded, so a failed append leaves a removed record with no audit record. Done when: a settled PLAN or EPIC job record and a closed queue task still listed by its plan or epic are never selected, listed or removed, and the Javadoc and the guide say exactly that; the ended records of the workspace and machine scope past the window are removed with one audit record each; in both paths the audit record is handed over before the file is deleted, and a test with a failing audit sink shows the record file still present; each case has a test that fails at the head of main by the guard or the order it pins removed locally; Added 2026-12-14 from the PLAN-CL-29 landing (landings/PLAN-CL-29.md, major F2, verified at merge b5f5f3181). Verify first at the head of main: ADR runtime-start/028 and ResidueLister promise one selection used twice, but StoreResidueSweep keeps a listing function (workspaceCandidates, endedCandidates, addJobCandidates, :161-302) and a separate removal function (sweepFindings and the others, sweepQueue, sweepJob, :351-542), and FilesystemResidueSweep does the same (:185-256 against :258-353); they have drifted: sweepJob skips a record whose job-private directory remains (:418-422) while addJobCandidates (:293-302) lists it, and PendingEntryRecordsSweep implements SweepStep only, so SweepRun.list skips it (:144) while apply runs it (:162-163); SweepRunTest lists an empty population only (:90), so the spec's `--apply removes exactly the listed items` has no test. Done when: each lister step derives its listing and its removal from one selection function; a test fills the stores and the filesystem (including a job record whose private directory exists and a pending-entry directory) and asserts that apply removes exactly the ids list names and that a kept candidate is counted in the report; ADR 028 says what the code does; the test fails at the head of main by the divergence it pins; Added 2026-12-14 from the PLAN-CL-29 landing (landings/PLAN-CL-29.md, major F3, verified at merge b5f5f3181). Verify first at the head of main: DiskUse.size (:79-80) answers 0 when Files.isDirectory(root, NOFOLLOW_LINKS) is false, which is also the answer for an unreadable parent and for a symlinked machine directory, so an unmeasurable store is recorded as a measured 0 against the rule `unavailable, never 0` (DiskUseTest:64-71 pins `an absent store measures zero`); DiskUse.measure() walks the store on every call while the port MachineStoreSize is documented as answering the size the periodic sweep measured, and last() is not on the port; SweepRunTest.unmeasuredSizeIsUnavailable (:117-127) mocks measure() to empty and asserts empty, the mock's own answer. Done when: an absent store is told from an unreadable or symlinked one, the latter answer empty and never 0; the port answers the last measurement taken by a sweep pass with its instant, without walking the store on each call; a test fails for an unreadable parent and for a symlinked machine directory, and the SweepRun test measures a real DiskUse instead of a mock; each fails at the head of main; Added 2026-12-14 from the PLAN-CL-29 landing (landings/PLAN-CL-29.md, majors F4 and F7, verified at merge b5f5f3181). Verify first at the head of main: StoreResidueSweep.decisionRow (:527-533) builds a Row with a null id when a decision-log line has no decision_id, and retainReferenced (:274-275) and the decision sweep (:505-506) call row.id().equals(id) on every row, so the first removable decision throws a NullPointerException that the catch at :325 (UncheckedIOException, IllegalArgumentException, IllegalStateException) does not take: the step fails each pass, nothing is removed and SweepRun.list and apply throw, against the rule that a row without readable evidence is skipped and counted (the test covers a missing id for findings only, StoreResidueSweepTest:161-180); FilesystemResidueSweep selects rotated audit files by the prefix audit- and the suffix .jsonl (:245-248, :337-339), which logs/audit-index.jsonl matches, and it is spared only because the checkpoint reader rejects an index line, so every pass reports it as skipped, and no test names the index. Done when: a decision log with an id-less line and one removable decision lists and removes the removable one, reports the id-less line as skipped for no evidence and does not throw; audit-index.jsonl is excluded by name and a test with an index file and a removed rotated file shows the index byte-identical and not reported as skipped; each fails at the head of main; Added 2026-12-14 from the PLAN-CL-29 landing (landings/PLAN-CL-29.md, majors F6 and F8, verified at merge b5f5f3181). Verify first at the head of main: FilesystemResidueSweep (:49-52) and SweepStep.FILESYSTEM_RESIDUE describe `temporary files and caches`, but the step sweeps only the children of the project's .marshall/local/temp, and the landing does not list the caches kind as not built, which the specification demands for an unbuilt kind; the landing says `Metrics and questions use their stores`, but StoreResidueSweep reads workspace/questions.jsonl with its own reader (:191-202, :480-489) and imports neither QuestionLog nor QuestionEvent, and MetricsStore has no removal method, so the metrics file is rewritten directly (the refutation for findings, decisions and screen verdicts holds). Done when: either the cache kinds the specification names are swept, each with one audit record and a link guard and a test that fails at the head of main, or the Javadoc of the step, the SweepStep constant, ADR runtime-start/027 and the guide say that caches are not built and name where they are owed; the guide states that questions and metrics rows are read and rewritten directly and why, or the sweep reads the questions through QuestionLog with a test; no sentence of the guide or the ADRs says a store removes what the sweep removes directly.

## Standing Constraints

- **Out of scope:** the due check, job formation, the `system.cleanup_due` report and the deletion of any item (PLAN-CL-31); the residue sweeps and the settings (PLAN-CL-29); the report journal (PLAN-CL-20).
- **No second append path:** the journal uses `JsonlStoreFile`, which is never rewritten (`JsonlStoreFile.java:38`).
- **Owed outside:** `GET /api/v1/system/cleanup`, `POST .../{job_id}/delete`, `.../remind`, `.../ignore`, `GET` and `PUT .../cleanup/kept` (`pm-mcp-server` of `plan-marshall/plan-marshall-mcp`); the privilege check of each write and the `pm-operator` verbs and the clients' views. The append of the `waiver_waived`/`waiver_revoked` audit mirror beside each `waivers.jsonl` line, on the waiver act's route (`plan-marshall/plan-marshall-mcp`; grilling pass 5, M6 follow-up).
- **Operator decisions still owed (R07):** none.
- Orchestrator (2026-12-11, grilling pass 5, M6 follow-up, ~70 %): nothing writes the `waiver_waived` mirror at the head and no plan of the epic appends a waiver, so deliverable 3 types the two audit events (`AuditEvent`, shared with PLAN-CL-14, -16, -17, -19 and -73; the later lander rebases) and the mirror's append is owed to `plan-marshall-mcp`'s waiver route; the count is tested over fixture records.
- Operator (2026-12-11, grilling pass 5, M6): new deliverable 3, the recurring-waiver count, a `pm-core` reader over the `waiver_waived` audit records of 90 days (`timeouts/03-retention-harness-config.adoc:79`), tested across a deletion; it removes cleanup task 9, so PLAN-CL-31 deliverable 5's "every task built" can fire. The plan goes from two to three deliverables.
- **ADR rule (R11):** one ADR in `pm-core/doc/adr/core-store/` at the next free number at outline time, renumbered against `origin/main` before finalize and after every rebase (PLAN-CL-20 and PLAN-CL-31 also take numbers there).
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited. `cleanup-event.schema.json` stays byte-stable.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `cleanup-event.schema.json` exists in `pm-core` store resources with the events `job`, `decided`, `deleted`, `delete_failed`, `kept`, `released` and the id form `cln-NNNN`; no Java type reads or writes it at `820d9a5c`.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: cleanup-event.schema.json exists with the six events and the cln-NNNN id; no Java type reads or writes it
- OBSERVED: `doc/specification/store-schemas/12-machine-stores.adoc:281-292` holds the Cleanup Journal with its own leaf lock "like `state/reports.jsonl`"; `doc/specification/timeouts/03-retention-harness-config.adoc:43-79` holds the job, the decisions and the kept list.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: Cleanup Journal at 12-machine-stores.adoc:281-292, One Cleanup at timeouts/03:43-80; citations corrected from :278-290 and :43-79
- OBSERVED: `LockKey.java` has no cleanup key; `auditLog` at `:335` is the precedent of a leaf key on a file; `LockLevel.java:47` is `LEAF`.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: LockKey has no cleanup key; auditLog :335 LEAF; LockLevel :47; LockKey.reports :344 is the new precedent from CL-20
- OBSERVED: the precedent of a store with codec and schema parity is `PlanHistory`, `PlanHistoryCodec` and `PlanHistorySchemaParityTest`, and the epic header store of #847.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PlanHistory, PlanHistoryCodec, PlanHistorySchemaParityTest and the epic header store exist; ReportEvent codec and parity tests of CL-20 are a closer precedent
- OBSERVED: `doc/specification/timeouts/03-retention-harness-config.adoc:80` counts the recurring waivers over the `waiver_waived` records of the last 90 days whatever has been deleted since; `12-machine-stores.adoc:351` mirrors each waiver line as an `operator` audit record `waiver_waived`; no Java code writes or reads `waiver_waived` at `5e1cef34e` (grep), so deliverable 3's tests use fixture audit records.
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: waiver_waived counted over 90 days at timeouts/03:80, waiver records at 12-machine-stores:351; no code writes or reads waiver_waived; WaiverLog.append :142 has no caller; citations corrected
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/AuditLog.java` reads the audit log (`read`, `snapshot`).
  - verdict: corroborated | checked_at: e2505bb40 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: AuditLog.read :226 and snapshot :237 return JsonlStoreFile.Content
- HYPOTHESIS: the job's state names (`open`, `postponed`, `deleting`, `done`) are derived only from the events and need no stored member — verify-first against the schema's members.
- Verify-first clause: the outline reads the schema and the specification at the head of `main` before it scopes; a refutation loops back to re-scope.

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/CleanupEvent.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/CleanupEventCodec.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/CleanupJournal.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/CleanupDecisions.java` (new)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/LockKey.java` [append]
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/CleanupEventCodecTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/CleanupEventSchemaParityTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/CleanupJournalTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/CleanupDecisionsTest.java` (new)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java` (the two waiver events; deliverable 3)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/RecurringWaivers.java` (new, name at outline; deliverable 3)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/RecurringWaiversTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/LockKeyTest.java` [append]
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/LockOrderTest.java` [append]
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/testing/generators/CleanupEventGenerator.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java` [append]
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- HYPOTHESIS: `pm-core/doc/adr/core-store/NNN-the-cleanup-journal-is-one-leaf-locked-journal.adoc` (new; NNN the next free number at outline)
- OBSERVED: `doc/specification/store-schemas/12-machine-stores.adoc`
- OBSERVED: `doc/plans/cleanup.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `cleanup-event.schema.json` (read, byte-stable), `JsonlStoreFile.java`, `AuditLog.java` (read only), `doc/plans/README.adoc` (the row stays `open` until PLAN-CL-31).

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/StoreResidueSweep.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/StoreResidueSweepTest.java`
- OBSERVED: `pm-runtime/doc/developer/runtime-start.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/FilesystemResidueSweep.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/PendingEntryRecordsSweep.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/SweepRun.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/SweepRunTest.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-start/028-the-sweep-lists-and-applies-one-evidence-pass.adoc`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/DiskUse.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/metrics/MachineStoreSize.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/DiskUseTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/FilesystemResidueSweepTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/SweepStep.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-start/027-a-retention-step-selects-by-end-evidence-and-age.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- PLAN-CL-31 reads the journal and the decisions built here and follows this plan; with deliverable 3 built, no cleanup task is left without an owner, so its close of the package can fire. The journal sits on the same pattern as the report journal of PLAN-CL-20; no type is shared.
- Overlaps with PLAN-CL-20 and PLAN-CL-31 in `LockKey.java`, `LockKeyTest.java`, `LockOrderTest.java`, `CoreGenerators.java`, `core-store.adoc` and `12-machine-stores.adoc` (all append-shaped except the specification and the guide sections); serialize PLAN-CL-20, then this plan, then PLAN-CL-31.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-30-cleanup-journal-and-decisions.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
