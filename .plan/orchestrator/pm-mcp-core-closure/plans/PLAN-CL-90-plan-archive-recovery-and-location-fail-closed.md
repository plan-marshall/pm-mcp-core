# PLAN-CL-90: Plan-archive recovery and plan location fail closed

epic: pm-mcp-core-closure
workstream: WS-04-plan-control-and-holds
lane: runbook
package: plan-archive-recovery-and-location-fail-closed

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-90-plan-archive-recovery-and-location-fail-closed.md` and is queued as one row file, `queue/PLAN-CL-90.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. **Staged on the operator's word of 2026-12-13** ("gather all current open issues, distribute them over one or two new plans to fix"), as the fix plan of the two code majors the landing of PLAN-CL-15 reported (`landings/PLAN-CL-15.md`, L3-1 and L3-2; the archived spec is `plans/archive/PLAN-CL-15-plan-archive-writer-and-end-port.md`).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R15, R18, R19, R20. (R10: each behaviour is proved by a test that fails first; R07: the operator decision below is asked at the outline, never assumed.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (exists; the recovery and location sections are corrected) and the ADR directory `pm-core/doc/adr/core-store/` (a new ADR takes the next free number, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core` and `cui-testing` of the coding bundles; say in the first progress note which you read.

## Objective

Two merged readers of the plan store answer "fine" where they could not tell. `PlanArchiveRecovery` leaves an ended plan under `plans/` at every start with no signal when the roll-forward retains its journal, and `PlanLocation` reads an existence it could not determine as absence and lets an unreadable existing status escape as an exception instead of the `Unreadable` answer its own type promises. Both break Missing Is Not Empty and ADR-019. `PLAN-CL-16` (the end acts and its crash test, which depends on recovery healing the plan), `PLAN-CL-31` and `PLAN-CL-59` (the id-availability re-check through the location) build on both, so this plan is run before them.

## Provenance

- `landings/PLAN-CL-15.md` L3-1 (major): `PlanArchiveRecovery.classify` takes an empty branch for `JOURNAL_OPEN`, so an ended plan whose roll-forward retains its journal stays under `plans/` at every start with no signal (`PlanArchiveRecovery.java:155-165`); `PlanArchiveRecoveryTest.journalOpenStays` (`:102`) enshrines "left for the next recovery".
- `landings/PLAN-CL-15.md` L3-2 (major): `PlanLocation.locate` decides absent against present with `Files.exists`, which answers false when existence cannot be determined, and an unreadable existing status throws `UncheckedIOException` instead of answering `Unreadable` (`PlanLocation.java:75-121`).
- Out of this plan: L3-3, `ProjectRecovery.OPTIONAL_STEPS` lets the plan-archive step be left out until the assembly passes `PlanArchiveRecoveryStep` (`ProjectRecovery.java:92`). It is a chosen trade (R16 point 2) and owed to `plan-marshall-mcp`; it is reported as owed, not built here. The minors of the landing stay in its record.

## Deliverables

Two deliverables, one commit per concern, tests first (R10). Each re-reads its points at the head of `main` first and says in its progress note what it found.

1. **A retained journal of an ended plan is a signal, not silence (tests first).** Change `PlanArchiveRecovery.classify` so that `JOURNAL_OPEN` no longer disappears: the plan is named in the pass's outcome, so a plan that stays under `plans/` across starts is visible to the caller and to the log. **Operator decision owed (R07), asked at the outline with the options and a recommendation:** (A) a retained journal is a fault in `Faulted` naming the plan id and the reason, so the start reports it every time until the journal is healed; or (B) it is a distinct third outcome (`Pending`, naming the plans whose journal stays open) that does not fail the pass but is logged and returned, with a documented bound after which it is escalated to a fault. The orchestrator's recommendation is (A) (the plan is un-archived with a journal nobody completes, which is a fault by definition, and a distinct state would give every caller one more arm), at about 65% confidence. The tests: a plan whose journal stays open after the roll-forward is named in the outcome (a matched control: a plan whose journal completes is archived and not named); the outcome is the same on the second pass; `journalOpenStays` is rewritten, not deleted. Documentation inside this deliverable: the recovery section of the guide, a new ADR on the retained journal (next free number, R11), `doc/Traceability.adoc` row of the requirement it implements.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer
2. **`PlanLocation` answers `Unreadable` whenever it could not tell (tests first).** Replace the `Files.exists` probes of `locate`, `statusAnswer` and `archivedAnswer` by a probe that distinguishes present, absent and cannot-be-determined (for example `Files.exists` together with `Files.notExists`, which are both false when the answer is unknown), and answer `Unreadable` for the undetermined case; make the status read answer `Unreadable` for an existing status that cannot be read from the filesystem instead of letting `UncheckedIOException` escape, so the Javadoc's `@throws` is dropped and the sealed answer is total. A double presence stays `Fault`; absent is only two determined-missing directories. The tests, each of which fails at the head where it states new behaviour: a directory whose existence cannot be determined (a path below a component that is a file, or a permission-stripped parent; the root-skip of the driven tests is stated in the display name, as in the epic's watch on `assumeFalse(Files.isWritable(...))`) answers `Unreadable`, never `Absent`; an existing status that cannot be read answers `Unreadable` and does not throw; the matched controls stay (a determined-missing pair is `Absent`, a readable status is `Live`). Documentation inside this deliverable: the location section of the guide and `doc/Traceability.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `5893ee879`); drop what a merge since settled and name the commit.
- D1: a plan with a retained journal is named in the recovery outcome on every pass and the chosen option is stated by the operator's selection (recorded in the progress note); `journalOpenStays` holds the final rule; the new behaviour fails at the drafting head (a failing run id) and passes after, with the matched control of a plan whose journal completes.
- D2: an undeterminable existence and an unreadable existing status each answer `Unreadable`; neither is `Absent` and neither throws; each new behaviour fails at the drafting head and passes after; no `Files.exists` decides absence in the class.
- The guide and the new ADR state the rule; `doc/Traceability.adoc` is current.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` and `verify` of `pm-core` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** `ProjectRecovery.OPTIONAL_STEPS` and the assembly's wiring of `PlanArchiveRecoveryStep` (owed to `plan-marshall-mcp`); `PlanArchive` (the writer), the end port and the end acts (`PLAN-CL-16`); any change to a schema file, the status store or `StoreSnapshot`; the minors of the `PLAN-CL-15` landing.
- **Owed outside:** a caller that lists the recovery outcome (the assembly) needs the new arm of D1; reported as owed, not built here.
- **ADR rule:** the next free number in `pm-core/doc/adr/core-store/` at outline time and again before finalize (R11); never assume one.
- No new hand-written double; EasyMock only. No dependency or plugin is added; no `pom.xml` edit. Format versions stay 1. Pre-1.0: no shim.
- Where the project analyses its pull requests with Sonar (`resolve` reports `sonar: configured`): an open Sonar finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`; a dismissal the run cannot transmit is a blocker. The merge gate reads the open-finding count at the head.

## Claim Labels

At HEAD `5893ee879` (origin/main at drafting). Labels: OBSERVED is VERIFIED by this drafting read.

- OBSERVED: `classify` handles `TARGET_EXISTS` as a fault and `NOT_LIVE, NOT_ENDED, ALREADY_ARCHIVED, JOURNAL_OPEN` in one empty branch whose comment says "it stays, or it is archived already" — `pm-core/src/main/java/de/planmarshall/core/store/PlanArchiveRecovery.java:155-165`.
- OBSERVED: `recover` returns `Done(archived)` unless a fault was collected, so a retained journal never reaches `Faulted` — `PlanArchiveRecovery.java:105,113`.
- OBSERVED: the test `journalOpenStays` is named "an ended plan with an open journal is left for the next recovery, not moved" — `pm-core/src/test/java/de/planmarshall/core/store/PlanArchiveRecoveryTest.java:102`.
- OBSERVED: `locate` probes `Files.exists` on the archive and the live directory, and `statusAnswer` and `archivedAnswer` use `Files.exists` again; only two false probes answer `Absent` — `pm-core/src/main/java/de/planmarshall/core/store/PlanLocation.java:75-121`.
- OBSERVED: `statusAnswer` catches `StoreRefusal` only; the Javadoc of `locate` declares `@throws UncheckedIOException if a status exists and cannot be read` — `PlanLocation.java:67`, `:90-96`.
- HYPOTHESIS: the roll-forward that retains the journal is reachable in a driven test without a crash (the layer-3 leaf named the branch, not the production path to it) — verify-at-outline by reading `PlanArchive.archive` and the transaction journal's roll-forward; if no test can reach it, the deliverable states which seam it uses.
- Verify-first clause: read `PlanArchiveRecovery`, `PlanArchive`, `PlanLocation` and their tests at the head of `main` before naming the rule; if `PLAN-CL-16` or `PLAN-CL-31` has landed since and calls the location or the recovery outcome, read its call and its test, because a change of the answer shape reaches it. A refutation loops back to re-scope.

## Expected Surface

Declared by file.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PlanArchiveRecovery.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/PlanArchiveRecoveryTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PlanLocation.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/PlanLocationTest.java`
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- HYPOTHESIS: `pm-core/doc/adr/core-store/NNN-a-retained-journal-of-an-ended-plan-is-a-fault.adoc` (new; the number is the next free one at outline)
- OBSERVED: `doc/Traceability.adoc` [append]
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/ProjectRecovery.java` (only if the new outcome arm must be mapped by the start; verify-at-outline, otherwise untouched)

Not surface (R19): `PlanArchive.java`, `StoreSnapshot.java`, `WorkflowStatusStore.java`, the schema files.

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: `doc/Traceability.adoc` and `pm-core/doc/developer/core-store.adoc` are edited by every plan of the store family; `PLAN-CL-16`, `PLAN-CL-31` and `PLAN-CL-59` build on the code this plan changes, so run this plan before them.
- Adjacent to: `PlanArchive.java` and `ProjectRecovery.java`, both untouched unless D1's outcome arm needs the start's mapping.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-90-plan-archive-recovery-and-location-fail-closed.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
