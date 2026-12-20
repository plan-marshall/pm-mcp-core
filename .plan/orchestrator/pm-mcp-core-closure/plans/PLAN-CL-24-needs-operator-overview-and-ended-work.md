# PLAN-CL-24: What needs the operator, the overview of running work, the scope events and the ended work

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: process-and-overview (tasks 3, 4 (the overview), 5 and 6)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-24-needs-operator-overview-and-ended-work.md` and is queued as one row file, `queue/PLAN-CL-24.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R18, R19, R20. (R10: every claim is proved by a test that fails first; R15: `pm-workflow` code; R16: `pm-runtime` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-plan.adoc` and `pm-runtime/doc/developer/runtime-web.adoc`; ADR directories `pm-workflow/doc/adr/workflow-plan/` and `pm-runtime/doc/adr/runtime-web/`; layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Tell the operator, from the stores alone, what needs them. The `needs_operator` summary names, per plan, epic, project and machine, what waits for the operator in the closed order of the specification's 14 kinds, and a change event announces it. The overview lists the projects with running work, each with its running plans and epics. The events of a scope carry a closed envelope, resume after a reconnect within the buffer or answer `reset`, and end with a reason. The ended work is read from the archive, a page at a time. Every figure is derived on read; the routes, the transport and the `pm-api` types are the assembly's.

## Provenance

- PLAN-V2-26 D4 (the `needs_operator` summary; package task 3): deliverable 1.
- PLAN-V2-26 D5 (running work and the overview; package task 4, the overview half) and D8 (the rest of the plan resource's context, the project detail): deliverable 2. The plan's counters and elapsed time of task 4 are PLAN-CL-23.
- PLAN-V2-26 D6 (events per scope; package task 5): deliverable 3. The `tokens.changed` event (package task 7) is PLAN-CL-23.
- PLAN-V2-26 D7 (ended work; package task 6): deliverable 4.
- PLAN-V2-26 D1 (statement): dropped. D2 and D3: PLAN-CL-23. D9: PLAN-CL-22.

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The `needs_operator` summary (tests first, R10, R15, R16).** A `NeedsOperator` composer and a port in `pm-core` (`NeedsOperatorSource`) that each store owner implements for the kinds it owns, because the stalled kind lives in `pm-runtime` and the plan kinds in `pm-workflow`, neither of which may depend on the other. The summary of a plan, of an epic (its own and its plans'), of a project and of the machine: the closed 14 kinds in the specification's order (`decision`, `waiver_request`, `operator_wait`, `integrity_hold`, `stalled`, `overdue`, `condition`, `held`, `landing_failed`, `findings`, `setup`, `credential`, `bundle_drift`, `cleanup_due`; Runtime Model `01-processes-and-transport.adoc` § What Needs the Operator, at a Glance; a test pins the order), each with its count and the address of the first; a paused plan is no kind (`:388`: it shows by its activity). This plan implements `NeedsOperatorSource` twice. `HoldNeedsOperator` (`pm-runtime` `runtime.start`, beside PLAN-CL-17's hold record, which `pm-workflow` may not read) answers the five hold kinds (`held`, `stalled`, `integrity_hold`, `condition`, `landing_failed`); PLAN-CL-17 makes no call of the port, and no separate `StalledNeedsOperator` is built. `PlanNeedsOperator` (`pm-workflow` `workflow.plan`) answers `decision`, `waiver_request` and `operator_wait` from the plan's own question and decision records, and `setup` where the setup scope's record is readable from `pm-workflow` at the head (verify-first; otherwise this plan appends `setup` to the owed-outside register `doc/plans/owed-outside.adoc`, or names the line in its pull request if PLAN-CL-01 has not landed, and lists it as contributing its empty state). `findings` is PLAN-CL-11's (deliverable 1 there implements the port for it). A kind whose store is not yet landed contributes its empty state and is listed as not built. It is derived on read, never stored, and an event `needs_operator.changed` carries the scope and the new summary when it changes. Developer guide section and one ADR for the port go with it. Done when: a fixture with one open item of each landed kind yields the summary in the closed order at each of the four scopes; a hold of each of PLAN-CL-17's five kinds yields one item of its kind through `HoldNeedsOperator`, and a cleared hold none; an open decision, waiver request and operator wait each yield one item through `PlanNeedsOperator`, and an answered one none; a count the store cannot give is `unavailable`, never `0`; resolving an item changes the summary and yields exactly one change event; a paused plan adds no item; each fails at `820d9a5c`, where `StalledScopeDetector.Activity.needsOperator()` is the only trace.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **Running work and the overview (tests first, R10, R15).** `RunningWork` lists the projects that have running work, in a stable order, each with its running plans (phase, state, activity, `needs_operator`, tokens so far), running epics and in-flight short landings of all three kinds (`git.land-removal`, `git.land-unit`, `git.land-setup`), read through the in-flight landing-state port in `pm-core` `core.spi` that this plan shares with PLAN-CL-82 (the first lander of the two names and declares it; the later takes the landed one; tested with EasyMock; no edge); `ProjectDetail` gives the project's plans, epics, onboarding state and `needs_operator`; a plan's `title`, `created_at` and `phase_entered_at` come from the members of PLAN-CL-22. A project with nothing running is absent; nothing reads another project's store through an unenrolled path. Done when: two enrolled projects with running work are listed in stable order with their plans and epics; an in-flight short landing of each kind is listed through the port, and a project whose only running work is a short landing is present; a project whose plan ended disappears; the answer after a restart is the same; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The events of a scope (tests first, R10, R16).** `ScopeEventStream` in `pm-runtime/.../web`: the envelope (name, scope, sequence id, instant, data); the stream treats event names as opaque and checks each against a set of names the assembly injects, the union the assembly composes of its producers' closed lists (PLAN-CL-23's process events, `needs_operator.changed` of deliverable 1 and the others the producers name; `pm-runtime` may not read them from `pm-workflow`), refusing a name outside the injected set; resume from `Last-Event-ID` within the last 1000 events held per stream (the event buffer), `reset` when the id is no longer held or the runtime started since, `stream.closed` with its reason (`device_revoked`, `device_expired` and the others of the catalogue). It follows the precedent of `ActivityPage` and `ActivityStream` (ADR runtime-web/001). Done when: a name outside the injected set is refused and a name inside it passes (matched control); a client resumes after a reconnect and receives exactly the missed events; an id older than the buffer and an id of a previous runtime each yield `reset`; a closed stream yields its reason; the buffer holds 1000 events and no more; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **Ended work (tests first, R10, R15).** `EndedWork`: the plans and epics that ended, newest first by cursor, each with its outcome, its end instant and its completion address (PLAN-CL-21); a plan or epic the cleanup deleted (its tombstone `deleted.json`) is left out of ended work (`timeouts/03-retention-harness-config.adoc:76`; use case `07-system.adoc:234`). Ended plans are read through the archive port of PLAN-CL-15; ended epics are read from the epic scope's status (`terminal_reason`) and the epic header's `archived_at` (`EpicHeader`, `EpicHeaderCodec`), with no edge to PLAN-CL-09. Done when: a fixture archive pages in order with a stable cursor; a fixture epic with `terminal_reason` and `archived_at` set is listed with its end and an epic without them is not; a plan and an epic with a tombstone are absent from every page and the cursor skips them; nothing is written; the list after a restart is the same; each fails at `820d9a5c`. The documentation of the package ends the deliverable: `doc/plans/process-and-overview.adoc` is narrowed to what is built, and `doc/plans/README.adoc` records the package `done` only if every task is built, else it names the remainder.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. The overdue hold's acts and detector prove what the landing says they prove (tests first, R10, R15, R16). From the PLAN-CL-19 landing: (a) `untouchedHoldCallsNoPort` verifies two ports the detector never receives, so the control that an untouched hold keeps its route is replaced by a test that drives `HoldActs` with no act and fails when a port is called; (b) the progress-stamp path of `awakeSpan` (the span uses the engine's awake stamp when `from` equals the stored `updated_at`) has a scenario with a stamped `ProgressAwakeStamps` and one where a recorded progress inside the wait does not silence the overdue hold, or the span is derived without the stamp; (c) `acceptEditDeletedStoreRefuses` uses a cause with a digest and a size, while a hold raised for a deleted store has none, so a test with a null-digest cause pins the `rebaseline_stale` answer and fails when the catch is removed; (d) `derivedOnReadNoMember` compares a builder with itself and `missingFactorKeyFailsLoad` and `nonNumericFactorValueFailsLoad` test `LimitProperties` and not the detector's load, so each is replaced by a test of the detector that can fail, and a deferral test discriminates the real-record path (setting the deferred span to zero fails one); (e) a port's `UncheckedIOException` during an overdue act is answered as `store_unreadable`: it gets its own refusal cause or a stated contract, and an overdue episode of a scope that vanished from the sweep is released; a wait with an expected duration of zero is not overdue on its first read; (f) `core-store.adoc` states what an audit detail may be (a string, an integer, a list of strings or one nested object), and the claim of the landing that an unreadable status answers cancel is stated as a refusal.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer
6. Make the timeline cursor stable under late rows and closing jobs (L3 major of the PLAN-CL-23 landing)
7. Record the PLAN-CL-23 types in the traceability and the workflow state store schema (L2 major of the PLAN-CL-23 landing)
8. Retire a reopened postponed cleanup job and record the assembly wiring of the due check and the engine (L3 and L2 majors of the PLAN-CL-31 landing)

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a kind of `needs_operator` whose store has not landed is listed as not built; Each test named in (a) to (d) fails when the behaviour it names is removed, shown by one mutation per test named in the PR body (the port call in (a), the stamp branch in (b), the catch in (c), the factor read and the deferral in (d)); matched controls pass on the unmutated code. A port failure during an overdue act is answered with a cause that is not `store_unreadable`, a scope that vanished from the sweep has no overdue episode in `currentHolds()` after the next sweep, and an expected duration of zero produces no hold on its first read, each with a test that fails at the head of `main`. `core-store.adoc` names the nested-object detail wherever it lists the admissible detail types.
- PlanTimeline.numbered (PlanTimeline.java:188-214 at 442b96c11) no longer hands out seq as the position in a list sorted by instant, so that an entry appended later with an earlier instant (a wait row whose startedAt is the start of the wait), a running job that ends and moves from createdAt to endedAt, or an open queue attempt that closes and moves from offeredAt to endedAt never changes the cursor value of an entry a client already holds; a PlanTimelineTest case pages a fixture with cursor=5, then adds each of the three late changes and pages again, and the second walk neither repeats nor skips an entry (it fails on 442b96c11 and passes after); the existing stable-and-complete paging case still holds.
- doc/Traceability.adoc names, for the requirements PLAN-CL-23 implements, PlanProcessTree, ProcessNode, ProcessContext, ProcessEvents, PlanTimeline, PlanCounters, JobProgress, StepFirings, PlanProcessLayout and WaitSlices with the tests that verify them (PlanProcessTreeTest, ProcessEventsTest, PlanTimelineTest, PlanCountersTest, WaitSlicesTest, PlanActivityActsTest, PlanProcessStatesUnitLevelTest, PlanProcessLayoutTest) and the developer guide and ADRs (workflow-plan/036, core-store/108, runtime-metrics/002) that document them; 02-workflow-state-store.adoc states the wait row as WaitSlices writes it (reasons, start from the ENTERED line, one writer, the integrity_hold exception); both entries resolve through the repository link check, and the files list no type the code does not have.
- CleanupCheck.reopenedItems (CleanupCheck.java:218-231 at e3440303e) no longer selects a POSTPONED job whose items were already reopened as a later job, so that the line `reopened != null ? reopened : dueItems(...)` (:208) does not shadow newly due items for ever and does not re-offer items a delete decision already removed; a CleanupCheckTest case runs three checks in a row (remind, reopen after remind_at, ignore or delete the reopened job, then a new due item) and the third check forms a job of the new item only, with no job for the kept or deleted items and no second system.cleanup_due report for them (it fails on e3440303e and passes after; matched control: a postponed job that has not been reopened still reopens once after its remind_at). doc/plans/owed-outside.adoc carries one row that names the assembly's duties which have no production caller in this repository (register CleanupCheck as a sweep step and as a NeedsOperatorSource, and call CleanupEngine.run after a delete decision and again at the start), its recipient plan-marshall-mcp and its package cleanup.

## Standing Constraints

- **Out of scope:** the process tree, timeline and counters (PLAN-CL-23); the completion report (PLAN-CL-21); the writers of each kind's store (the plans that own the question, decision, hold, condition, merge-authorization, overdue and cleanup stores); the machine-wide `needs-operator` list (the assembly's, owed to plan-marshall-mcp; the delegated decision below).
- **The producers of the kinds:** this plan implements `NeedsOperatorSource` for PLAN-CL-17's hold kinds (`held`, `stalled`, `integrity_hold`, `condition`, `landing_failed`; `HoldNeedsOperator`), PLAN-CL-17 making no call of it, and for `decision`, `waiver_request`, `operator_wait` and, where readable, `setup` (`PlanNeedsOperator`); PLAN-CL-11 implements it for `findings` (its deliverable 1), PLAN-CL-19 for `overdue` and PLAN-CL-31 for `cleanup_due`; the pause of PLAN-CL-14 adds no kind, because a paused plan is no kind (`01-processes-and-transport.adoc:388`); a kind with no producer in this epic (`credential`, `bundle_drift` and any other the outline finds) goes to the owed-outside register `doc/plans/owed-outside.adoc` (Orchestrator (2026-12-11, grilling pass)), which this plan appends itself (grilling pass 5, A-3), and this plan lists it as contributing its empty state.
- **Owed outside:** the routes (`GET /api/v1/overview`, `/projects/{id}`, `/ended`, `/needs-operator` and every `/events` stream), the transport and the event catalogue types (`pm-mcp-server` of `plan-marshall/plan-marshall-mcp`; `pm-api` of `plan-marshall/pm-mcp-clients`); the renderings in both clients; the correction of `roadmap.adoc:706` ("a deleted one as its tombstone"), which contradicts the specification and the use case: a deleted plan or epic leaves ended work (`plan-marshall/plan-marshall-documentation`, entered in the owed-outside register `doc/plans/owed-outside.adoc`).
- **Operator decisions still owed (R07):** none.
- **ADR rule (R11):** the next free number in each ADR directory at outline time, renumbered against `origin/main` before finalize and after every rebase.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited. Shipped `.properties` and `.schema.json` files stay byte-stable.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the machine-wide needs-operator list is the assembly's (owed to plan-marshall-mcp, R24); this plan builds the machine summary only (~75 %).
- Orchestrator (2026-12-11, grilling pass 3, C-6/D-5, ~70 %): this plan implements `NeedsOperatorSource` for PLAN-CL-17's hold kinds (`held`, `stalled`, `integrity_hold`, `condition`, `landing_failed`) in a new `HoldNeedsOperator` in `pm-runtime` `runtime.start`, beside PLAN-CL-17's hold record (`runtime/start/Hold.java`), because `pm-workflow` may not read `pm-runtime` (follow-up settlement, ~85 %); PLAN-CL-17 makes no call.
- Operator (2026-12-11, grilling pass 3, I16): ended epics are read from the epic scope's status (`terminal_reason`) and the epic header's `archived_at`, fixture-tested, with no edge to PLAN-CL-09; ended plans from PLAN-CL-15's port.
- Orchestrator (2026-12-11, grilling pass 3, D-7, ~70 %): `ScopeEventStream` treats event names as opaque and checks them against a set the assembly injects; PLAN-CL-23's closed list is the only list (the injected set is widened to the producers' union by grilling pass 4, D-10).
- Operator (2026-12-11, grilling pass 3, I15): `RunningWork` lists in-flight short landings of all three kinds through a port over PLAN-CL-82's landing state (no edge; the port is PLAN-CL-82's own `core.spi` port since grilling pass 4, G-8/D-9).
- Orchestrator (2026-12-11, grilling pass 4, D-8, ~85 %): `HoldNeedsOperator` answers the five hold kinds; `PlanNeedsOperator` answers `decision`, `waiver_request` and `operator_wait`, and `setup` where readable (else owed); `StalledNeedsOperator` is dropped (`stalled` is a hold kind).
- Orchestrator (2026-12-11, grilling pass 4, B-7, ~75 %): the producer of `findings` is PLAN-CL-11 deliverable 1, which implements `NeedsOperatorSource` for it (a port, no edge).
- Orchestrator (2026-12-11, grilling pass 4, G-8/D-9, ~85 %): deliverable 2 reads in-flight short landings through PLAN-CL-82's `core.spi` in-flight landing-state port (declared here only if PLAN-CL-82 has not landed it, with that spec's name and shape; since pass 5, D-13, the first lander names it); the own port `ShortLandingsInFlight` is dropped.
- Orchestrator (2026-12-11, grilling pass 4, D-10, ~70 %): the event-name set `ScopeEventStream` checks against is the union the assembly composes of its producers' closed lists; PLAN-CL-23's list is one of them.
- Orchestrator (2026-12-11, grilling pass 5, A-3, ~75 %): this plan appends its own owed-outside lines (`setup` if unreadable, `credential`, `bundle_drift` and any other kind the outline finds without a producer, the roadmap correction) to `doc/plans/owed-outside.adoc` as shared bookkeeping (R08); if it lands before PLAN-CL-01, it names the lines in its pull request and PLAN-CL-01 collects them.
- Orchestrator (2026-12-11, grilling pass 5, D-13, ~75 %): the first lander of this plan and PLAN-CL-82 names and declares the `core.spi` in-flight landing-state port; the later lander takes the landed one.
- Orchestrator (2026-12-11, grilling pass 2): the kinds are the specification's 14 in its order; the pause is no kind. A plan or epic the cleanup deleted is left out of ended work; the roadmap's "as its tombstone" is a correction owed to the documentation repository.

## Claim Labels

- OBSERVED: Re-grounded 2026-12-18 at `a69fa7afc` (cleanup): `needs_operator` code is no longer only `StalledScopeDetector`: the port `NeedsOperatorSource` (`pm-core/.../service/NeedsOperatorSource.java:30`, a 14-kind `Kind` enum, `:43-65`), `OverdueNeedsOperator` (`:26`, PLAN-CL-19) and `EpicRegisters` (`:56`, findings) exist. Still no summary composer, overview or ended-work type in `pm-core`, `pm-workflow` or `pm-runtime`.
  - verdict: corroborated | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf
- OBSERVED: `pm-runtime/.../runtime/web/` holds `ActivityService`, `ActivityPage`, `ActivityStream`, `ActivityLinks`, the cursor-page and pull-stream precedent (ADR `runtime-web/001`).
  - verdict: corroborated | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf
- OBSERVED: the Runtime Model sections `needs-operator` (14 kinds in a closed order, `:376-386`; a paused plan is no kind, `:388`), `overview`, `ended-work` and `event-streams` (documentation repository, `origin/main`, `01-processes-and-transport.adoc`), and the event buffer of 1000 events (`doc/specification/timeouts/02-runtime-leases-operator-web.adoc:114`), fix the contract.
  - verdict: contradicted | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf; claim bullet corrected in place
- OBSERVED: `ProjectStore.Directory.ARCHIVE` exists, and the archive writer exists: `PlanArchive.archive()` (`PlanArchive.java:129`, PLAN-CL-15 landed); the only reader of archived content is `ArchivedFindingsStoreReader`, a findings-only reader (re-grounded 2026-12-18 at `a69fa7afc`, cleanup).
  - verdict: corroborated | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf
- OBSERVED: the closed order and the 14 names are those listed in deliverable 1 (documentation repository `origin/main` `c7f4686`, `01-processes-and-transport.adoc:378-386`); the outline re-reads them at the head and a test pins them.
  - verdict: contradicted | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: yes | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf; claim bullet corrected in place
- OBSERVED: ended work leaves a deleted plan or epic out (`doc/specification/timeouts/03-retention-harness-config.adoc:76`; use case `07-system.adoc:234`); `roadmap.adoc:706` says "as its tombstone" and is the statement to correct.
  - verdict: corroborated | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf
- HYPOTHESIS: Re-grounded 2026-12-18 at `a69fa7afc` (cleanup): two of the sources landed — `overdue` (`OverdueNeedsOperator.java:26`, PLAN-CL-19) and `findings` (`EpicRegisters.java:56`, PLAN-CL-11) — and a held producer exists (`Hold.java:85-93`, `HoldActs`); `cleanup_due`, `credential`, `bundle_drift` and `setup` have no source. The deliverables compose the sources that exist and leave the rest to their owners.
  - verdict: corroborated | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf
- HYPOTHESIS: the setup scope's record that `setup` needs is readable from `pm-workflow` — verify-first; if not, this plan enters `setup` in the owed-outside register `doc/plans/owed-outside.adoc` (D-8, A-3).
  - verdict: unverifiable | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: not decidable by reading at 6ea9abe1f (the leaf's report)
- Verify-first clause: the outline reads the specification sections and the landed stores at the head of `main` before it scopes; a refutation loops back to re-scope.
  - verdict: corroborated | checked_at: 6ea9abe1f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: re-read at the head 6ea9abe1f by the re-grounding leaf

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/NeedsOperator.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/NeedsOperatorSource.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/service/NeedsOperatorTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanNeedsOperator.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/HoldNeedsOperator.java` (new; `NeedsOperatorSource` for PLAN-CL-17's hold kinds, grilling pass 3) and its test `pm-runtime/src/test/java/de/planmarshall/runtime/start/HoldNeedsOperatorTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/RunningWork.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/ProjectDetail.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/EndedWork.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/RunningWorkTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/EndedWorkTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanNeedsOperatorTest.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the in-flight landing-state port shared with PLAN-CL-82 (declared here if this plan lands first, named here then; otherwise PLAN-CL-82's landed port is read; G-8/D-9, D-13)
- OBSERVED (read only): `pm-core/src/main/java/de/planmarshall/core/store/EpicHeader.java`, `EpicHeaderCodec.java` (`archived_at`, `EpicHeaderCodec.java:69`)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/web/ScopeEventStream.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/web/ScopeEvent.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/web/ScopeEventStreamTest.java` (new)
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/WorkflowGenerators.java` [append]
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/testing/generators/RuntimeGenerators.java` [append]
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-web.adoc`
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-plan/NNN-needs-operator-is-a-port-of-the-store-owners.adoc` (new; NNN the next free number at outline)
- OBSERVED: `doc/plans/process-and-overview.adoc`
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `StalledScopeDetector.java` (read through its public API), `ActivityStream.java`, `ActivityPage.java` (precedent, read only), the archive reader of PLAN-CL-15.

- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/OverdueActsTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/OverdueWaitDetectorTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/HoldActsTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/OverdueWaitDetector.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/HoldActs.java`
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanTimeline.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanTimelineTest.java`
- OBSERVED: `doc/specification/store-schemas/02-workflow-state-store.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/CleanupCheck.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/CleanupCheckTest.java`
- OBSERVED: `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-23, PLAN-CL-15, PLAN-CL-17
- Waits outside this epic: none.
- PLAN-CL-23 supplies the context slot of the process; PLAN-CL-15 the archive read; PLAN-CL-17 the hold records over which this plan implements the source of the kinds `held`, `stalled`, `integrity_hold`, `condition` and `landing_failed`. The kinds of PLAN-CL-11 (`findings`), PLAN-CL-19 and PLAN-CL-31 are added by those plans, each of which implements `NeedsOperatorSource` (a port, no hard edge), so this plan does not wait for them. Ended epics are read from the epic status and header (no edge to PLAN-CL-09); short landings in flight through the `core.spi` in-flight landing-state port, named and declared by the first lander of this plan and PLAN-CL-82 (no edge to PLAN-CL-82, which exposes that state in its deliverable 2). Kinds with no producer in this epic are entered by this plan in the owed-outside register `doc/plans/owed-outside.adoc` (named in its pull request if PLAN-CL-01 has not landed).
- Overlaps with PLAN-CL-23 and PLAN-CL-22 in `workflow-plan.adoc`; this plan follows both. Overlaps with PLAN-CL-27 in `runtime-web` and the `runtime-start` package only by the `HoldNeedsOperator` adapter. Overlaps with PLAN-CL-82 in the `core.spi` in-flight landing-state port when this plan declares it first; the later plan takes the landed one.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-24-needs-operator-overview-and-ended-work.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
