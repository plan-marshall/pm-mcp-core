# PLAN-CL-15: The plan archive writer, the plan's location by id and the port that ends a plan

epic: pm-mcp-core-closure
workstream: WS-04-plan-control-and-holds
lane: runbook
package: plan-and-epic-control (Task 2, the archive half); epic-resource-and-release (the port half)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R14, R16, R19, R20. (R10: the archive and the resolution are proved by tests that fail first; R14: the archive is a move with a crash window, so a crash is injected between its steps and recovery is shown to finish it; R16: the recovery step in `pm-runtime` `runtime.start` and its place in `ProjectRecovery` (point 2: the assembly wires `ProjectRecovery`); R12: a log or audit record only where a deliverable needs one.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc`, `pm-core/doc/developer/core-spi.adoc` and `pm-runtime/doc/developer/runtime-start.adoc` (the recovery step); ADR directories `pm-core/doc/adr/core-store/` and `pm-core/doc/adr/core-spi/` (next free number of each at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Every plan that ends is archived: `plans/<plan_id>/` becomes `archive/<plan_id>/` of the project's machine store, whatever the outcome, and an ended plan stays resolvable by its id, read-only. No code does this today, and three other plans need it: the end of a plan (`PLAN-CL-16`), the completion report and the cleanup (`PLAN-CL-21`, `PLAN-CL-31`), and the overview of ended work (`PLAN-CL-24`). This plan builds the archive writer, the location of a plan by id (live, archived, deleted, absent) and the pm-core port through which `pm-runtime`, which may not depend on the engine, ends a plan or an epic. It builds no end act and no epic archive.

## Provenance

- New work: the owner register of the old epic lists the plan archive writer (`finalize.archive-plan`) and the port through which `pm-runtime` ends a plan or epic as unowned; it blocks `PLAN-V2-21 D3`, `27 D5`, `D7`, `41 D8` and `74 D7` (regr-A, regr-B).
- Package task: `plan-and-epic-control` Task 2 (the archive half only; the act, the outcomes and the report are `PLAN-CL-16`).
- Carried: `ActivityJournal.archiveInto` already copies one task's journal into a plan's archive (deliverable 1 uses it, not rebuilds it).
- Owed outside: the primitive that registers `finalize.archive-plan` and calls the writer, and the assembly's wiring of the port: `plan-marshall-mcp`. If the recovery step changes a factory method of `ProjectRecovery` without a source-compatible overload, the assembly's follow-up is named in the landing message (R16 point 2).
- The epic side of the port is a contract only here; its implementation is `PLAN-CL-09` deliverable 3 (the epic half of `ScopeEnd`: terminal reason `cancelled` onto its `EpicCancel`, and the integrity direct entry into `epic.aborted`, tested against the request types; grilling pass 5, C-5), whose cancel takes the epic through `epic.archive`. The release of `PLAN-CL-13` ends its epics through its own injected transition, not through this port.

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The plan archive writer (tests first, R10, R14).** (a) Verify first: read `ProjectStore.Directory` (`ARCHIVE`), `JournalScope.plan`, `ScopeTransaction` (it stages stores and never directories), `JournalRecovery`, `JournalRollForwardStep`, `ActivityJournal.archiveInto`, and the Plan Archive paragraph of `filesystem-layout/03-project-store.adoc#archives`; say in the progress note how the directory rename and the transaction journal fit, and who finishes a move a crash left half done. (b) A writer in `core.store` moves a plan's directory to `archive/<plan_id>/` as one rename inside the same store directory, with everything in it (records, `mcp/history.jsonl`, sources, decisions, re-planning records, chat, activity journals of the plan's tasks), after the plan's status has `outcome` non-null and phase `completed` or `aborted`; it refuses a plan that is not ended, a second archive of the same id, and a target that exists; the path carries no date. The recovery of a move a crash cut off sits beside the writer in `core.store` (as `JournalRecovery` beside the journal) and is run at startup by a new `RecoveryStep` in `pm-runtime` `runtime.start` (as `JournalRollForwardStep` runs `JournalRecovery`; its place in the order of `RecoveryStep.Name` verified first against the specification's recovery order, name at outline): it archives every ended plan (outcome non-null, phase `completed` or `aborted`) still under `plans/`, and reports a plan present both under `plans/` and `archive/` as a fault naming the id, never arbitrated and never left silently as two directories. `PLAN-CL-16`'s crash test (a crash between the status write and the move) drives this recovery. (c) Tests that fail at the head (no class exists): the move with every part present afterwards, each refusal, a crash injected before and after the rename, the recovery step archiving an ended plan left under `plans/` and reporting a double presence, a running plan left in place by the step, and the matched control of a plan that is not archived staying in `plans/`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The plan's location by id (tests first, R10).** One resolver answers `live` (`plans/<id>/mcp/status.json` exists), `archived` (`archive/<id>/` exists, read-only), `deleted` (only `archive/<id>/deleted.json`, with its date) or `absent` (`scope_not_found`), in that order, distinguishing an absent path from an unreadable one (`Missing Is Not Empty`); an id that is not in the plan identifier grammar is refused, never looked up. It reads; it writes nothing and rejects nothing itself, so the refusal of a mutating call on an ended plan stays with the callers. Tests that fail at the head: each of the four answers, the order when both `plans/<id>` and `archive/<id>` exist (a fault reported, not arbitrated), an unreadable status answered `unreadable`, and a traversal id refused.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The end port in `core.spi` and the statements (tests first, R10).** A port that `pm-runtime` calls and the engine implements: `end a plan` (plan id, outcome of `cancelled`, `abandoned`, `released`, `aborted`, the reason, the channel and device) and `end an epic` (epic id, terminal reason, reason), each answering `ended` or a refusal with its cause (unknown scope, already ended, not offered). Request types validate their own closed lists and refuse a blank reason where the end is the operator's. No class of `pm-runtime` or `pm-core` implements it. The developer guides, one ADR per design decision (the archive is a rename and not a transaction target; the shape of the port), the `doc/Traceability.adoc` lines of `PM-WF-13`, `PM-WF-23` and `PM-ARCH-10`, and the condensed Plan Archive paragraph (R05) are written with their code. Tests: each request refused for each invalid member, and the build guard (`OutboundCallsArchTest`, `BuildGuardsIT`) still green, showing `pm-runtime` reaches the engine through the port only.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1: an ended plan is moved with all its parts and a crash leaves one directory, each shown by a test that fails at `d9f4aa11` (the class does not exist); each refusal is shown by a test; the recovery step archives an ended plan left under `plans/` and reports a double presence, shown by its test in `pm-runtime`, and its wiring into `ProjectRecovery` keeps the assembly's factory source-compatible or names the follow-up in `plan-marshall-mcp` (R16).
- D2: the four answers and the unreadable answer are shown by tests that fail at `d9f4aa11`.
- D3: the port's requests refuse every invalid member; no module relies on the engine through it (the guards stay green at `d9f4aa11` and after: preserved, not new).
- **No claim that outruns the evidence:** a Done-when met by form and not by a failing run is reported as met by form; the primitive that calls the writer and the assembly's wiring are listed as owed outside, the epic implementation of the port as `PLAN-CL-09` deliverable 3's.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the end acts, their outcomes and the report `plan.ended` (`PLAN-CL-16`), the epic archive and the release (`PLAN-CL-09`, `PLAN-CL-13`), the tombstone writer (`PLAN-CL-31`, the cleanup), the enumeration of live plans (the assembly's reader), the archive of the activity beyond the existing copy.
- Owed outside: the primitive behind `finalize.archive-plan`, the live-plan enumerator and the wiring of the port: `plan-marshall-mcp`.
- Operator decisions still owed (R07): none.
- Orchestrator (2026-12-11, grilling pass 2): no new journal entry kind is admitted; the rename is idempotent and recovery re-checks both directories. The conditional question is answered and is not asked at the outline.
- Orchestrator (2026-12-11, grilling pass 4, C-2, ~70 %): the recovery of a cut-off archive is a new `RecoveryStep` in `pm-runtime` `runtime.start` over a recovery in `core.store` beside the writer: it archives ended plans still under `plans/` and reports a double presence; R16 applies and `PLAN-CL-16` deliverable 2's crash test drives it.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: no class moves a plan directory to the archive: `ProjectStore.java:53` names the `ARCHIVE` directory, `ActivityJournal.java:262` (`archiveInto`) copies one journal, and `RetryCounters.java:72` names `finalize.archive-plan` in a comment; nothing else in `pm-*/src/main` archives a plan.
- OBSERVED: `scope_not_found` exists only as `AddressResolution.Reason.SCOPE_NOT_FOUND` in the engine (`AddressResolution.java:92`) and a Javadoc of `PendingEntryReader`; no resolver reads `archive/<id>/`.
- OBSERVED: ports of this kind live in `core.spi` and are implemented one module away (`QueueTaskCreator`: `pm-runtime` implements it, no class of `pm-core` does).
- OBSERVED: the specification fixes the layout and the order of the location (`filesystem-layout/03-project-store.adoc:211-224`, `:236-243`).
- HYPOTHESIS: the rename plus the existing roll-forward is recoverable without a new journal kind (settled: no new kind is admitted, Standing Constraints); deliverable 1(a) shows how.
- OBSERVED (`origin/main` `5e1cef34`): the startup recovery is a list of `RecoveryStep` implementations in `pm-runtime` `runtime.start` named by `RecoveryStep.Name` in the specification's order and assembled by `ProjectRecovery` (`ProjectRecovery.java:225`, `:253`); `JournalRollForwardStep` runs `core.store`'s `JournalRecovery`, the pattern deliverable 1's step follows; no step archives a plan.
- HYPOTHESIS: the tombstone `deleted.json` has no schema at the head; its date is read only after `PLAN-CL-31` fixes its shape, so deliverable 2 answers `deleted` by presence and leaves the date to the caller; verify first.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/PlanArchive.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/store/PlanLocation.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/store/ProjectStore.java`
- `pm-core/src/main/java/de/planmarshall/core/store/JournalRecovery.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/ScopeEnd.java` (new, name at outline)
- `pm-core/src/test/java/de/planmarshall/core/store/PlanArchiveTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/store/PlanLocationTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/spi/ScopeEndTest.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/PlanArchiveRecoveryStep.java` (new, name at outline)
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/PlanArchiveRecoveryStepTest.java` (new)
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/ProjectRecovery.java` (the step's place in the order)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/start/RecoveryStep.java` (a new `Name`, only if the specification's order gives the archive a step of its own)
- `pm-core/doc/developer/core-store.adoc`
- `pm-core/doc/developer/core-spi.adoc`
- `pm-runtime/doc/developer/runtime-start.adoc`
- `pm-core/doc/adr/core-store/NNN-the-plan-archive-is-a-rename-with-recovery.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-spi/NNN-the-end-port-is-called-by-the-runtime-and-implemented-by-the-engine.adoc` (new; number at outline, R11)
- `doc/specification/filesystem-layout/03-project-store.adoc`
- `doc/plans/plan-and-epic-control.adoc`
- `doc/Traceability.adoc` [append]
- Read only: `pm-core/src/main/java/de/planmarshall/core/queue/ActivityJournal.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/start/JournalRollForwardStep.java`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: `ProjectStore.java` and `JournalRecovery.java` are touched by no sibling plan of this workstream; `ProjectRecovery.java` is touched by no sibling of this workstream; `pm-runtime/doc/developer/runtime-start.adoc` is shared with `PLAN-CL-17` and `PLAN-CL-19` (the hold record and the overdue detector in `runtime.start`), the later plan merging `main` first; `doc/plans/plan-and-epic-control.adoc` is shared with `PLAN-CL-14`, `PLAN-CL-16`, `PLAN-CL-17` and `PLAN-CL-19` (each deletes only its own task) and `doc/Traceability.adoc` is appended by all of them.
- `PLAN-CL-16` (the end acts; its crash test drives deliverable 1's recovery) and `PLAN-CL-31` (the cleanup's deletion) and `PLAN-CL-21` and `PLAN-CL-24` (the report and the overview) build on this plan; `PLAN-CL-09` implements the port's epic half (its deliverable 3, C-5) and `PLAN-CL-13` calls its plan half, both declaring `PLAN-CL-15` in their dependency lists; `PLAN-CL-17` calls both halves for a hold's cancel, and `PLAN-CL-38` reads the archived plans' location through deliverable 2.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-15-plan-archive-writer-and-end-port.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
