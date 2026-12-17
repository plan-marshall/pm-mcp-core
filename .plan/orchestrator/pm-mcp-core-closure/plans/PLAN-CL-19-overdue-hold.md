# PLAN-CL-19: The hold `overdue` of a stall-watched wait, its record and its acts

epic: pm-mcp-core-closure
workstream: WS-04-plan-control-and-holds
lane: runbook
package: stall-clocks-and-overdue-waits (Task 3); plan-and-epic-control (the acts of the hold `overdue`, Task 5; Task 6 and the close of the package if this plan lands later than `PLAN-CL-08`)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R16, R19, R20. (R10: every claim is proved by a test that fails first; R12: the one audit record `plan_overdue` is the record this plan needs; R16: the detector, the acts and the ports live in `pm-runtime` `runtime.start`.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-start.adoc`; ADR directory `pm-runtime/doc/adr/runtime-start/` (one ADR per design decision of the outline; next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A CI wait has no deadline and a scope resting in it is never `stalled`, so a run no runner picks up, a provider that keeps deferring with `Retry-After`, or checks that keep changing without end hold a plan for days without a signal. This plan builds the hold `overdue`: a scope resting in a stall-watched wait is `overdue` with cause `no_change` after no observed change for the overdue factor (3) times the expected duration recorded with the wait, or with cause `long_running` after the wait lasted the long-wait factor (10) times it, whatever changed; time a provider deferred counts toward both. The hold is derived on read, never stored, the route of the wait is unchanged, and the first detection of an episode appends one `plan_overdue` record. The hold's acts `observe_now` and `cancel_run` are this plan's (G12) and are built here over ports.

## Provenance

- `PLAN-V2-221 D1` (the failing tests first): not a deliverable of its own; its tests are written first in each of the deliverables below (R10).
- `PLAN-V2-221 D2` (the record `plan_overdue` and the two factors): deliverable 1.
- `PLAN-V2-221 D3` (the detection): deliverable 2.
- `PLAN-V2-221 D4` (the wiring to the CI-wait record, the awake-time clock and the hold record): deliverable 3. Of its three prerequisites, two have landed: the hold record's `awaited` and position (`PLAN-V2-219`) and the awake-time stall clocks (`PLAN-V2-220`); the CI-wait record is `PLAN-CL-18`, a hard edge of this plan.
- `PLAN-V2-221 D5` (the developer guide and the ADR): folded into deliverables 2 and 3 as the statements of the code they document (R06).
- The acts `observe_now` and `cancel_run` (package task 5 of `plan-and-epic-control`, Done When): in no old deliverable; this plan's by the operator's decision (2026-12-11, grilling G12), deliverable 4. Task 6 of `plan-and-epic-control` (operator acts over the local API, never workflow states) and the close of the package go to the later of `PLAN-CL-08` and `PLAN-CL-19` (grilling pass 5, C-9; `PLAN-CL-14`, `-16` and `-17` always land before this plan): deliverable 4.
- Carried watch: `PM-WATCH-LIFE-2` and `PM-WATCH-GEN-64` (a re-check only brings a deadline closer: an observation that saw no change does not restart the stall clock).
- Owed outside: the adapters of this plan's ports `WaitObservation` and `RunCancelPort` over the provider operations (the observation of check runs of `PLAN-PV-02`, `ci.cancel-run` of `PLAN-PV-04` deliverable 4): `plan-marshall-mcp` (assembly), entered in the owed-outside register of `PLAN-CL-01`; the endpoints and the clients' rendering: `plan-marshall-mcp` and `pm-mcp-clients`.

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The record `plan_overdue` and the two factors (tests first, R10).** (a) Verify first: read `AuditEvent.PLAN_STALLED` and `planStalled`, `AuditEventTest`, `StalledScopeDetector` (`LIMITS`, `THRESHOLD_KEY`), `stalled-scope.properties` and the timeouts rows of the overdue factor and the long-wait factor. (b) `AuditEvent` gains the name `plan_overdue`, the detail names it needs beside those `plan_stalled` has (`wait_reason`, `awaited`, `overdue_since`) and the factory `planOverdue`, a `transition` record of outcome `warning` with `scope_type`, `scope_id` and `details{state, cause, wait_reason, awaited, overdue_since}`, a missing component refused with a `NullPointerException`, its `awaited` equal to the value the hold carries; `stalled-scope.properties` gains the two keys of the factors `3` and `10`, read like the stalled threshold (a resource, a key or a value that is absent or not an integer is a fault of the build, never defaulted), and the block between `tag::stalled-threshold[]` and `end::stalled-threshold[]` stays byte-identical because `timeouts/02-runtime-leases-operator-web.adoc` includes it. (c) Tests that fail at the head: each detail of the record, the refusal of a missing component, the two keys read and a missing key a fault; the byte-stability of the stalled block holds at `d9f4aa11` and is kept.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The detection, derived on read (tests first, R10).** A new detector class beside the stall's, with its own port (G12; the stall's detector is not extended), derives the hold from the scope's view and the wait's spans, on a fixture of the wait (its expected duration, the span since the last observed change, the span since the wait began, the time a provider deferred). (a) No observed change for 3 times the expected duration is `overdue` with cause `no_change`, one second below is not; the value exactly at the threshold follows the stalled threshold's rule. (b) A wait that lasted 10 times its expected duration, with changes meanwhile, is `long_running` until the wait ends. (c) Two waits with different expected durations become overdue at different spans. (d) Time a provider deferred counts. (e) A paused or pausing plan, a scope in an operator wait and a scope under an integrity hold are never overdue, each with an otherwise overdue twin. (f) One `plan_overdue` record per episode: a second detection appends nothing, a `no_change` hold clears with the next observed change and a later stall is a new episode, a `long_running` hold stands until the wait ends, and the release is announced as `plan.hold_released`. (g) The matched control: a wait that changes within the span and ends within the long-wait span is never overdue. (h) Derived on read: nothing is written and `WorkflowStatus` gains no member. (i) Three rules where the specification is silent, each pinned by a test and recorded in the ADR: the value exactly at a threshold follows the stalled threshold's rule; when both conditions hold, the cause is `long_running`; a change of cause continues the same episode and appends no second `plan_overdue` record. The pull request adds the three rules to `runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc`. The hold takes the kind `overdue` and its causes `no_change` and `long_running` as `PLAN-CL-17` declared them (this plan adds no kind) and counts in `needs_operator`: this deliverable implements `NeedsOperatorSource` (`PLAN-CL-24`'s port in `pm-core`) for the kind `overdue`, the port declared here only if `PLAN-CL-24` has not landed it, tested with EasyMock, with no hard edge (G4).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The wiring to the CI-wait record, the awake clock and the hold's `awaited` (tests first, R10).** The inputs the detection took from a fixture come from their real sources: the expected duration, the beginning, the last observed change and the deferral from the record of `PLAN-CL-18`; the spans on awake time from the clock seam (`ProgressAwakeStamps`, `SleepSpanObserver`), so that no sleep span makes a wait overdue and an open hold stays open over one; `awaited` from the hold record. The scenario tests of `PM-WATCH-LIFE-2` run on a test clock: a CI wait whose check runs stay unchanged past 3 times the expected duration (the learned figure, else the operator budget, else the compiled fallback `3600`) is overdue with cause `no_change` and writes one record; a repeated `Retry-After` reaches it the same way; check runs that keep changing past 10 times it are `long_running`; the matched control; the clock-gap controls (an overdue wait stays overdue over a sleep span, a sleep span alone makes none overdue). An observation that saw no change does not restart the clock (`PM-WATCH-GEN-64`). The developer guide section beside "The Stalled-Scope Detection", the ADRs of the design decisions (the three rules of deliverable 2(i) among them), the `doc/Traceability.adoc` lines of `PM-WF-8`, the disposition of `PM-WATCH-LIFE-2` (amended, not deleted: its guard names both clients) and the closing of Task 3 (and with the built tasks 1, 2 and 4, the package row) are written with the code.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The acts `observe_now` and `cancel_run` over ports (tests first, R10).** `observe_now` makes the wait observe what it awaits at once, within the provider's re-poll cadence; `cancel_run` (confirmed first) cancels the runs of the head, and the wait then observes the cancelled run and routes it as any other failed run; both are offered beside the scope's cancel, audited with channel and device, and answered with the hold as it then stands. The route of the wait is unchanged until an act is taken. The provider side is two ports in `pm-runtime`, `WaitObservation` (the observation) and `RunCancelPort` (the cancel of a run), whose types are built here; a provider module may not depend on `pm-runtime`, so no provider implements them: the assembly (`plan-marshall-mcp`) adapts the operations of `PLAN-PV-02` and `PLAN-PV-04` to them (owed outside). Tests that fail at the head, with EasyMock ports: each act, the confirmation refusal, an act on a hold already cleared answered `released`, the route unchanged without an act, and the matched control of a hold left untouched keeping the wait's route. **The later lander's close (C-9):** when the pull request is prepared (after `main` is merged in), if `PLAN-CL-08` has landed (`PLAN-CL-14`, `PLAN-CL-16` and `PLAN-CL-17` always land before this plan), this plan also builds Task 6 of `plan-and-epic-control` (State Catalogue § Operator Flows That Are Not Workflow Units): a test that no act of the package is a workflow state (no step name the section maps, `plan.actions` to `plan.inform-epic`, is a state of a unit, and each act answers synchronously with the resource as it stands); the routes stay owed to `plan-marshall-mcp`. It then closes the package: the row of `plan-and-epic-control` in `doc/plans/README.adoc` is set to `done` without a link, the package is dropped from every dependency column that names it, and `doc/plans/plan-and-epic-control.adoc` is deleted. Otherwise it removes only the acts of `overdue` from Task 5, leaves Task 6 and the close to `PLAN-CL-08`, and says so in the landing message.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. The integrity hold's acts always answer: a deleted or unreadable store, a stale accept-edit and the cancel (from the PLAN-CL-17 landing)
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1: the record and the two keys, shown by tests that fail at `d9f4aa11` (no `overdue` code exists in `pm-*/src`).
- D2: each case (a) to (i), shown by tests that fail at `d9f4aa11`, and the three rules of (i) stated in the specification; this plan does not edit the existing stall tests (`StalledScopeDetectorTest`, `StalledScopeDetectorRecordsTest`; `PLAN-CL-14` and `PLAN-CL-17` edit them before this plan lands), and they pass at its head; the `NeedsOperatorSource` implementation for `overdue` yields one item per overdue hold and none without one, shown by its test.
- D3: the scenarios pass against the real record, clock and `awaited`, and the landing message names the commit of each prerequisite it read.
- D4: each act with its refusal and the unchanged route, shown by tests that fail at `d9f4aa11`. If this plan landed later than `PLAN-CL-08`: the Task 6 test passes, the row of `plan-and-epic-control` reads `done` with no link and the package file is deleted; otherwise the landing message names `PLAN-CL-08` as the plan still to land.
- **No claim that outruns the evidence:** a Done-when met by form and not by a failing run is reported as met by form; the assembly's adapters of the two ports, the endpoints and the clients are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-runtime -am` and `-pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready; Added 2026-12-17 from the PLAN-CL-17 landing (landings/PLAN-CL-17.md; layer-2 and layer-3 findings; the operator's standing word of 2026-12-13 for leftovers and 2026-12-17 'do as proposed, where over 70% confident'). Verify first, at the head of main: read HoldActs (acceptEdit, its rebaseline of a store and of the enrolment, integrityHold and answerAfter, the audit of a refused act, the two swallowed hold_released hand-offs), ScopeIntegrity.rebaseline (it throws IllegalArgumentException for a store that does not exist), IntegrityBreachRaise.storeTampered (it models a deletion) and the class Javadoc link to PlanOutcome#classify. Done when, tests first (R10), each failing at the head of main with a failing run id: (1) accept-edit of a store deleted out of band answers a refusal with its reason and leaves the hold standing with cancel still offered, instead of throwing IllegalArgumentException out of act(); a StoreRefusal of the rebaseline answers the same way. (2) A scope whose status document is unreadable (the case the integrity gate now holds closed) still answers cancel: act() never throws StoreRefusal or UncheckedIOException, and a test shows the operator an act. (3) accept-edit refuses when the file's current digest is not the one the cause shows (a rebaseline_stale-style refusal, as the git act has); an enrolment file edited again between display and confirm is not accepted unseen. (4) A refused act is audited like a failed one, or the asymmetry is recorded in the spec with its reason (the spec says an act is audited with channel and device); the two swallowed plan.hold_released hand-off failures log a WARN through the holder. (5) The Javadoc of the cancel names the classification the class really performs (PlanEndActs under the end lock), with the link resolved. Honest limit: a tampered status.json that does not parse cannot take the breach (IntegrityBreachRaise.raise reads the store): the finding is recorded for the operator, who decides whether the integrity condition may be raised without reading it.

## Standing Constraints

- Out of scope: the CI-wait record (`PLAN-CL-18`) and its observing writer (`PLAN-CL-55` deliverable 5), the hold record and its closed kinds, `overdue` with its causes included (`PLAN-CL-17`), the provider operations (`PLAN-PV-02`, `PLAN-PV-04`), the merge-queue landing wait's stall deadline (`PLAN-CL-55` deliverable 5), the clients' rendering. The detection of the hold `overdue` and `PM-WATCH-LIFE-2` are this plan's alone.
- Owed outside: the adapters of the ports `WaitObservation` and `RunCancelPort` over the operations of `PLAN-PV-02` and `PLAN-PV-04` (`plan-marshall-mcp` assembly; in the register of `PLAN-CL-01`), the endpoints and the rendering: `plan-marshall-mcp`, `pm-mcp-clients`.
- Settled by the operator, not reopened: the CI-wait record is owned by the CI-contract package (decision L3, 2026-11-28); the time a provider deferred counts toward the stall clock and is never a timeout.
- Operator decisions still owed (R07): none.
- Operator decision (2026-12-11, grilling G12): the overdue detection is a new detector class beside the stall's, with its own port (the stall's precondition is the opposite, a scope that awaits no event); the acts `observe_now` and `cancel_run` are this plan's. The provider's cancel of a run is `PLAN-PV-04` deliverable 4's `ci.cancel-run`, reached through the port `RunCancelPort` that the assembly adapts. This plan implements `NeedsOperatorSource` (`PLAN-CL-24`'s port) for the kind `overdue`, with no hard edge (G4; wording revised by grilling pass 3, C-6).
- Orchestrator (2026-12-11, grilling pass 2): `WaitObservation` and `RunCancelPort` stay ports in `pm-runtime`; the assembly (`plan-marshall-mcp`) adapts the provider operations to them, because a provider module may not depend on `pm-runtime`. The adapters are owed outside.
- Operator (2026-12-11, grilling pass 2, H13): deliverable 2 states three rules where the specification is silent: the value exactly at the threshold follows the stalled threshold; when both conditions hold, `long_running` wins; a change of cause continues the same episode with no second `plan_overdue` record. The pull request adds them to the specification.
- Operator (2026-12-11, grilling pass 2, H1): a sibling-epic wait holds an emit only where this plan's own code calls the operation or compiles against what the sibling plan builds; the waits on `PLAN-PV-04` (and likewise on `PLAN-PV-02`, whose observation also enters through a port the assembly adapts) do not hold the emit.
- Orchestrator (2026-12-11, grilling pass 3, C-5, ~75 %): this plan does not add the kind `overdue`; `PLAN-CL-17` declares it with its causes `no_change` and `long_running`, and this plan derives the hold. `HoldKind.java` is not in this plan's surface.
- Orchestrator (2026-12-11, grilling pass 3, C-6, ~70 %): deliverable 2 implements `NeedsOperatorSource` for `overdue`; it makes no call of it.
- Orchestrator (2026-12-11, grilling pass 3, F-1, ~85 %): this plan owns the detection of the hold `overdue` and `PM-WATCH-LIFE-2`; `PLAN-CL-55` deliverable 5 is only the observing writer of `PLAN-CL-18`'s CI-wait record and the merge-queue landing wait's stall deadline, and does not rewrite `PM-WATCH-LIFE-2`.
- Orchestrator (2026-12-11, grilling pass 4, C-5, ~70 %): Task 6 of `plan-and-epic-control` (a test that no act is a workflow state; routes owed) and the close of the package belong to whichever of `PLAN-CL-08`, `PLAN-CL-14`, `PLAN-CL-16`, `PLAN-CL-17` and `PLAN-CL-19` lands last; deliverable 4 carries the clause. Narrowed by the grilling-pass-5 C-9 entry below.
- Orchestrator (2026-12-11, grilling pass 5, C-9, ~85 %): `PLAN-CL-14`, `PLAN-CL-16` and `PLAN-CL-17` always land before this plan (`PLAN-CL-16` builds on `PLAN-CL-14`, `PLAN-CL-17` on `PLAN-CL-16`, this plan on `PLAN-CL-17`), so Task 6 of `plan-and-epic-control` and the close of the package are the later of `PLAN-CL-08` and this plan; deliverable 4 carries the clause, conditioned on `PLAN-CL-08` alone.
- Orchestrator (2026-12-11, grilling pass 4, C-9, ~70 %): the port of the cancel of a run is named `RunCancelPort` (renamed from `RunCancellation`, the name `PLAN-PV-04` gives the result type of `ci.cancel-run` in `pm-provider-ci`, so the assembly's adapter would import two types of one name); its shape and its adapter owed to the assembly are unchanged.
- Orchestrator (2026-12-11, grilling pass 4, C-17, ~85 %): R16 applies (the detector, the acts and the ports are `pm-runtime` code).
- ADR rule: the next free number of the ADR directory at outline time (R11); never assume a number.
- A hold is never a state: episodes live in memory, nothing is stored, the status gains no member, nothing is decided by time, and `overdue`, its cause, the expected duration and `plan_overdue` appear in no model-facing representation. No wall-clock assertion and no real sleeping: tests use instants and a test clock.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` files stay byte-stable; the `.properties` file changes only by the two new keys. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: no code of the overdue hold exists: `git grep -i overdue` over `pm-*/src` finds no class or constant (the word appears in comments of the stall's detector and in ADR text).
- OBSERVED: `AuditEvent.PLAN_STALLED` (`AuditEvent.java:244`) and the factory `planStalled` (`:406-426`); `stalled-scope.properties` holds the stalled threshold alone between the tags `stalled-threshold`; the detector reads it through `LIMITS` and `THRESHOLD_KEY` (`StalledScopeDetector.java:52-56`).
- OBSERVED: the stall excludes a scope with `awaitsExternalEvent` (`StalledScopeDetector.java:263`) and a paused scope (`:262`), keeps its episodes in memory keyed by project, scope type and scope id, and announces `plan.hold_released` (`:64`).
- OBSERVED: the awake-time seam exists (`ProgressAwakeStamps.progressed` and `lastAwake`, `ProgressAwakeStamps.java:35-40`; `SleepSpanObserver`); it offers awake stamps, not "since the last observed change".
- OBSERVED: `doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc` states the definition, the causes, the episode rule and the tests of the hold `overdue`; it states neither the equality case, nor the cause when both conditions hold, nor the episode on a change of cause (deliverable 2(i) states them, H13).
- HYPOTHESIS: the record of `PLAN-CL-18` carries the expected duration, the beginning, the last observed change and the deferral readable without a second store; confirm at its landing (deliverable 3 only).
- HYPOTHESIS: the hold record of `PLAN-CL-17` carries the kind `overdue` and its causes `no_change` and `long_running` as declared there, so this plan uses them unchanged; confirm at its landing.
- HYPOTHESIS: the observation and the cancel of a run are not operations of the CI contract at `d9f4aa11` (`CiProvider` has `whoami`, `issueView`, `issueComment`, `prView`); deliverable 4 defines the ports in `pm-runtime`, and the assembly adapts `PLAN-PV-02`'s observation and `PLAN-PV-04` deliverable 4's `ci.cancel-run` to them.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java`
- `pm-core/src/test/java/de/planmarshall/core/service/AuditEventTest.java`
- `pm-runtime/src/main/resources/de/planmarshall/runtime/start/stalled-scope.properties`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/OverdueWaitDetector.java` (new, name at outline)
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/OverdueActs.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/WaitObservation.java` (new, the port of the observation)
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/RunCancelPort.java` (new, the port of the cancel)
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/Hold.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/OverdueNeedsOperator.java` (new, name at outline; the `NeedsOperatorSource` implementation for `overdue`)
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/package-info.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/OverdueWaitDetectorTest.java` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/OverdueActsTest.java` (new)
- `pm-runtime/doc/developer/runtime-start.adoc`
- `pm-runtime/doc/adr/runtime-start/NNN-the-overdue-hold-is-derived-beside-the-stall.adoc` (new; number at outline, R11)
- `doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc` (the three rules of deliverable 2(i))
- `doc/implementation-watch/runtime-lifecycle.adoc`
- `doc/plans/stall-clocks-and-overdue-waits.adoc`
- `doc/plans/plan-and-epic-control.adoc` (the acts of `overdue` removed from Task 5; deleted with the close if this plan lands later than `PLAN-CL-08`, C-9)
- `doc/plans/README.adoc` [append; the row of `stall-clocks-and-overdue-waits`, and, only if this plan lands later than `PLAN-CL-08`, the row of `plan-and-epic-control` and the dependency columns naming it, C-9]
- The Task 6 test that no act of the package is a workflow state (new, module and name at outline; only if this plan lands later than `PLAN-CL-08`, C-9)
- `doc/Traceability.adoc` [append]
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/NeedsOperatorSource.java` (`PLAN-CL-24`'s port; declared here only if that plan has not landed it, name as in that spec)
- Read only: `pm-runtime/src/main/java/de/planmarshall/runtime/start/StalledScopeDetector.java` (not extended, G12), `pm-runtime/src/main/java/de/planmarshall/runtime/start/ProgressAwakeStamps.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/start/SleepSpanObserver.java`, `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`, `doc/specification/timeouts/02-runtime-leases-operator-web.adoc`.
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/HoldActs.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/HoldActsTest.java` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-18, PLAN-CL-17
- Waits outside this epic: none. The acts reach `PLAN-PV-02`'s observation and `PLAN-PV-04` deliverable 4's `ci.cancel-run` only through the ports `WaitObservation` and `RunCancelPort`, which the assembly adapts; this plan neither calls those operations nor compiles against them, so neither holds the emit (H1).
- Overlaps: `AuditEvent` with `PLAN-CL-14`, `PLAN-CL-16`, `PLAN-CL-17` and `PLAN-CL-73` (its two network constants; the later lander rebases); `Hold.java` and `HoldKind.java` are `PLAN-CL-17`'s, which declares the kind `overdue` with its causes, so this plan lands after it and derives the hold without adding a kind; `doc/plans/plan-and-epic-control.adoc`, `doc/plans/README.adoc` and `doc/Traceability.adoc` with the other plans of the workstream, each deleting only its own task; the row of `plan-and-epic-control` and the deletion of its file belong to the later of `PLAN-CL-08` and this plan (C-9).
- `PLAN-CL-55` deliverable 5 writes the observations of the CI-wait record this plan reads and owns the merge-queue landing wait's stall deadline; the detection and `PM-WATCH-LIFE-2` stay here. `PLAN-CL-24` (the overview's `needs_operator` count) receives the hold through this plan's implementation of `NeedsOperatorSource` (a port, no hard edge).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-19-overdue-hold.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
