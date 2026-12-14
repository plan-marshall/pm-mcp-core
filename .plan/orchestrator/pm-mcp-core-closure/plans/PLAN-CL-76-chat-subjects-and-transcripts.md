# PLAN-CL-76: The chat's subjects: where the transcript lives, and what a chat may change for an epic, a decision, a start and ended work

epic: pm-mcp-core-closure
workstream: WS-12-chat
lane: runbook
package: chat, start-from-clients, decision-engine (Task 7)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-76-chat-subjects-and-transcripts.md` and is queued as one row file, `queue/PLAN-CL-76.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20.

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-chat.adoc` (created by PLAN-CL-75, extended) and `pm-core/doc/developer/core-store.adoc`; ADR directories `pm-workflow/doc/adr/workflow-chat/` and `pm-core/doc/adr/core-store/`; the next free number at outline time (R11).
- R12 log message holders: `WorkflowLogMessages` and `CoreLogMessages`, only where a deliverable needs a log record.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `cui-logging`, `junit-core`, `cui-testing`; say in the first progress note which you read.

## Objective

A chat changes its subject only through the path the subject already has, after the operator accepted the change in a read-back. This plan builds, for the chat engine of PLAN-CL-75, the rules of where each subject's transcript is kept (over the location resolver PLAN-CL-78 builds in `core.store`) and how it ends with its subject, and the four subject paths: an epic's staged rows (and the decomposition draft and a register item through the paths their callers pass in), a decision (a proposed answer reaches the decision only as the operator's own words), a start's entry (the one change is a description stored as a new source), and ended work (read-only, with a follow-up plan as the one proposal). A plan's revision is PLAN-CL-77's. The `chat.pmwf` text, the routes and the entry's `chat/` stay as the specification and other repositories have them.

## Provenance

- PLAN-V2-29 D5 (apply by subject: an epic's staged rows under the epic's checks, the draft by the path its caller passes in, a register item by the review's path): deliverable 2.
- PLAN-V2-29 D8 (chat inside a decision, UC-PLN-2): deliverable 3, with package `decision-engine` Task 7 (room for chat before answering; E-4).
- PLAN-V2-29 D9 (chat while starting) with PLAN-V2-24 D7 (the entry's `chat/` transcript moved at creation and deleted with an abandoned entry; merged, a duplicate): deliverable 4.
- PLAN-V2-29 D10 (chat about ended work): deliverable 5.
- PLAN-V2-29 D11 (the transcript kept with its subject, never sent elsewhere, the role reading content as data): deliverable 1.
- Carried by other plans, not here: D2 to D4 by PLAN-CL-75; D6 (a plan's chat proposes no revision) is a negative note, dropped; D7 (the endpoints) is owed to `plan-marshall-mcp`.

## Deliverables

1. **The transcript is kept with its subject (tests first, R10).** (a) Verify first, at the head of `main`: read `PendingEntryStore` (`chatDirectory`, `remove`, `discard`), `PendingEntryCreation.copyChat`, the specification "Transcript" and the filesystem-layout specification of the plan, the epic, the entry and the archive; say in the progress note whether the machine store's `epics/<epic_id>/chat/` is distinct from the git-tracked epic ledger. (b) The location of each subject's transcript is one resolver, built by PLAN-CL-78 in `pm-core` `core.store` beside its `ChatTranscriptStore` (Operator (2026-12-11, grilling pass 3, I12)); this deliverable owns its rules and refusals and their tests against that resolver: a plan's in `plans/<plan_id>/chat/`, an epic's in `epics/<epic_id>/chat/` of the machine store, a decision's with the decision, an entry's in `pending/<entry_id>/chat/`, ended work's beside the archived record; never in a ledger, never sent elsewhere, never read by a model of the plan as a source, and the transcript window reaches the chat's own worker only. Where PLAN-CL-78's resolver lacks a rule or a refusal stated here, this deliverable adds it in that `core.store` class with its test. Done when: each subject resolves its location through PLAN-CL-78's resolver, a location below an epic ledger is refused, and no transcript is readable through a source or a task input, each shown by a test that fails at `820d9a5c` (no resolver exists) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **An epic's staged rows, the draft and a register item (tests first, R10).** (a) Verify first: read the epic staging checks (`workflow.epic`, the queue-row records of `core.store`), the specification "Staging-Time Surface Disjointness", and the decomposition path of PLAN-CL-10 (the review path of PLAN-CL-11 is passed in by its caller and is no prerequisite here); say which check this plan calls. (b) `chat.apply` for an epic applies an accepted change as staged rows through the epic's checks (surfaces disjoint, dependencies without a cycle) and changes only staged rows, never a plan that runs; the decomposition draft is applied by the path its caller passes in and a register item by the review's path (`chat.carried`, the exits `proposed` and `ended` of the called chat); a change that fails its path's checks is `refused` with the finding. Done when: an accepted change is a staged row that passed its checks, one that breaks disjointness or makes a cycle is refused with its finding, a running plan's row is not changed, and the draft's and an item's proposals exit `proposed` through `chat.carried` to a fixture caller, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **Chat inside a decision (tests first, R10).** (a) Verify first: read the decision read-back and interpretation of PLAN-CL-33 and the specification "Chat inside a decision". (b) The chat never answers: an answer it proposes is offered as the operator's own words and passes `decision.interpret` and `decision.read-back` unchanged, the interpretation never seeing the recommendation or the votes; the scope waits during the chat with no time limit and the transcript is kept with the decision; that the answer followed a chat is said by the question record's shipped `afterChat` + `chat` pair (`QuestionRecord.Answer`, #850), which the shipped answer transaction writes (#850, `DecisionAnswerEndpoint.java:500`, from `request.afterChat()`/`request.chat()`) and this plan only reads, and in the decision log by the `after_chat` member whose new shape is PLAN-CL-79 deliverable 5's (B-24); a waiver request offers no chat, an answer in another channel closes the decision and ends the chat, and a decision of the machine scope offers no chat. This deliverable removes Task 7 (_Room for Chat before answering_) from `doc/plans/decision-engine.adoc`; whichever of PLAN-CL-34, PLAN-CL-37 and this plan lands last flips the `decision-engine` row of the index and deletes the package file (E-4). Done when: a proposed answer reaches the decision only through interpretation and read-back, a waiver request and a machine-scope decision offer no chat, and an answer in another channel ends the chat, each shown by a test that fails at `820d9a5c` with a failing run id; Task 7 is gone from `doc/plans/decision-engine.adoc` (and, where this plan lands last of the three, the row is flipped and the file deleted).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **Chat while starting, and the transcript's end with the entry (tests first, R10).** (a) Verify first: read `PendingEntryCreation` (the copy of the chat directory into the target at creation, `:153`, `:314`), `PendingEntryStore.remove` and `discard`, and the specification of `start.sources`, `start-epic.sources` and `start.store-description`; say what the move and the removal already do. (b) Chat is offered at `start.sources` and `start-epic.sources` once at least one source is stored and every source from outside the machine is screened (a derived lesson counts as a screened source and is marked untrusted), disabled with the reason while the role does not qualify, never for a recipe; the one change is the description, a rewrite or an addition, stored as a new source (`description-<n>.md` in the source directory) through `start.store-description` by the main workflow; starting never waits for a chat. A chat still open at `start.create`, `start-epic.create`, the abandonment, or the deletion of the entry by the release of its project is ended first in the same step: a running turn's task is withdrawn, an unaccepted proposal dropped and the transcript written complete before the entry's directory moves or is deleted; the transcript moves into the plan's or the epic's machine store at creation (never into a ledger) and goes with an abandoned or a deleted entry. At `start.create` and `start-epic.create` the end-first step is placed inside PLAN-CL-82's `CreateScopeSequence`, before its write "the entry's source directory and transcript moved into the scope", called there and not run as a sequence of its own; the transcript's move is the shipped `PendingEntryCreation.copyChat`, which that sequence calls, so this deliverable adds the end-first step only (K-14). At the release of a project, PLAN-CL-13 (`pm-runtime`) asks for the end-first step through a `core.spi` port the engine implements: this deliverable implements it in `pm-workflow`; if PLAN-CL-13 has not landed the port, this deliverable declares it in `core.spi` (declare-if-absent, C-9 pattern, name and shape at outline) and PLAN-CL-13 calls it; whichever lands second adds the `implements` or the call. Done when: the offer rule, the one change, the move at creation, the end-first rule for each of the four events (the release's through the port, asserted with EasyMock on the caller's side) and the deletion with the entry are each shown by a test that fails at `820d9a5c` where it is not already built (the copy at creation is built; the end-first rule and the offer are not) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **Chat about ended work (tests first, R10).** (a) Verify first: read PLAN-CL-15's archive reader (PLAN-CL-24's `EndedWork` list), PLAN-CL-59's `StartGate` (the gate of `start.open`) and the specification "Ended work" and `start.open` (`follow_up`, `state-catalogue/09-bootstrap-and-lessons.adoc:32`, `:46`). (b) A chat on an ended plan or epic is read-only: it reads the archived record by its URI and never changes the archive; its one proposal is a follow-up plan, a description drafted in the chat and read back, which opens the start of a new plan in the project with that description stored and the ended plan (for an ended epic, the epic, and the plan of it the chat was about where there was one) named in it; this deliverable owns the `follow_up` outcome of `start.open` (an entry opened from a chat about ended work, its description stored, `-> start.sources`), added beside PLAN-CL-59's `ready`/`refused` and PLAN-CL-08's `epic_row`; the chat goes on after `applied`; no lesson is offered; the transcript is kept beside the archive entry, outside the archived record. Done when: the archive is byte-identical after a chat, the follow-up entry carries the stored description and the named subject, `start.open` answers `follow_up` for it and leads to `start.sources`, no lesson is offered, and the transcript lies outside the archived record, each shown by a test that fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when (plan level):**
- Re-read first at the head of `main` (the spec was written at `820d9a5c`; drop what a merge since then settled and name the commit).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** a plan's revision and the plan's `chat.apply` (PLAN-CL-77), the turn record, the transcript store and its location resolver class, and the reply (PLAN-CL-78), the chat worker and the origin records (PLAN-CL-79), the narrative (PLAN-CL-80), any act of the operator (a chat names an act, never performs it).
- **Owed outside (recipients):** `start.chat`, `start-epic.chat`, `decision.chat`, `decomposition.chat`, `review.chat` and the `chat.pmwf` unit text (`plan-marshall-mcp` default units); the chat routes and endpoints per subject (`plan-marshall-mcp`); the clients' chat views and the offered choice Chat in `start.sources` (`pm-mcp-clients`); the archive writer that gives ended work its directory is PLAN-CL-15's.
- **Operator decisions still owed (R07), added 2026-12-14 from the `ui-improvements` finding (the operator chose to state them as decisions of the owning specs, handle-open item 1):** three answers the clients' PLAN-193 needs from this plan's outline, each asked with the item already placed. (1) Deliverable 5: what the accepted follow-up of ended work returns, that is the id of the new entry, the event it announces itself with and the listing a client reads to find it (`start.open` answers `follow_up` and leads to `start.sources`, but names none of the three). (2) Deliverable 2: the wire address of the chat of a draft and of a review, either below the epic or as the epic's route with the draft or the review as the subject's scope; the routes themselves stay plan-marshall-mcp's. (3) The chat subject of the project setup run, before and after enrolment, and what `chat_disabled_reason` says while no subject exists; `PLAN-CL-34` deliverable 2 makes the setup question decidable in the workspace scope and this plan only reads that scope, so the answer is stated here. The orchestrator's reply to the `ui-improvements` epic is sent once the outline has answered all three.
- Operator (2026-12-11, grilling pass 3, I12): the transcript-location resolver lives in `pm-core` `core.store`, built by PLAN-CL-78 beside `ChatTranscriptStore`; deliverable 1 keeps the rules and refusals and their tests against it.
- Orchestrator (2026-12-11, grilling pass 3, B-2, ~85 %): PLAN-CL-13 reaches deliverable 4's end-first chat step only through a `core.spi` port the engine implements; this plan implements it (declare-if-absent where PLAN-CL-13 has not landed it).
- Orchestrator (2026-12-11, grilling pass 4, B-22, ~80 %): PLAN-CL-82's `CreateScopeSequence` and its test are in this plan's Expected Surface: deliverable 4 adds the end-first step only to that sequence; the transcript's move is the shipped `PendingEntryCreation.copyChat`, which PLAN-CL-82 calls (grilling pass 5, K-14).
- Orchestrator (2026-12-11, grilling pass 4, B-23, ~75 %): the origin members on the changes this plan applies (staged rows, the draft, an item's disposition, a description) are PLAN-CL-79 deliverable 5's; whichever of this plan and PLAN-CL-79 lands second writes the origin `{kind: chat, chat_id, turn_id}` of the accepted proposal on each of those changes in this plan's apply paths, with the test that a chat-applied change carries it.
- Orchestrator (2026-12-11, grilling pass 4, B-24, ~70 %): deliverable 3 no longer says the decision record's shape is PLAN-CL-79's: the question record's shipped `afterChat` + `chat` pair is written by the shipped answer transaction (#850) and read here; only the decision-log `after_chat` is PLAN-CL-79's.
- Orchestrator (2026-12-11, grilling pass 5, E-4, ~75 %): deliverable 3 removes Task 7 of `doc/plans/decision-engine.adoc`; PLAN-CL-34 removes Task 6 and the rest of Task 2, the later of PLAN-CL-34 and PLAN-CL-37 removes Task 5, and the last of PLAN-CL-34, PLAN-CL-37 and this plan to land flips the `decision-engine` row and deletes the file.
- Orchestrator (2026-12-11, grilling pass 5, L-11, ~75 %): deliverable 5 owns the `follow_up` outcome of `start.open`, added to PLAN-CL-59's `StartGate`; the archive read is PLAN-CL-15's reader (PLAN-CL-24's `EndedWork` list).
- Orchestrator (2026-12-11, grilling pass 5, L-12, ~70 %): PLAN-CL-11 stays no edge; deliverable 2 tests the draft's and an item's exit `proposed` through `chat.carried` against a fixture caller (edge policy G4).
- **ADR rule (R11):** one ADR per design decision (the transcript location rules; the end-first rule); the next free number per directory at outline time, never assumed.
- Nothing changes without the operator's accept of each proposed change in a read-back; the operator's messages are not interpreted; an untrusted item stays marked untrusted; a transcript is never a source of a plan and never in a ledger.
- Format versions stay 1 (R13). Quality must not fall; no new hand-written double (EasyMock); no dependency or plugin added.
- Where the project analyses its pull requests with Sonar: an open Sonar issue is fixed in a pushed commit, or dismissed only on the operator's selection, transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: the entry's transcript directory and its copy at creation exist: `PendingEntryStore.CHAT` (`PendingEntryStore.java:78`), `chatDirectory` (`:165`), `PendingEntryCreation.copyChat` (`PendingEntryCreation.java:153`, `:314`), and `PendingEntryStore.remove` and `discard` (`:283`, `:310`).
- OBSERVED: no class of `pm-*/src/main` implements `start.store-description`, `follow_up`, a transcript resolver, or an end-first rule for an open chat (path query at `820d9a5c`); the resolver is PLAN-CL-78's (`core.store`, I12); `workflow.epic` holds `EpicTokens` only, so no staging check of an epic is built there.
- OBSERVED: the specification of the subject paths is `state-catalogue.adoc:132-138` (apply paths) and the transcript locations `:173`; the chat in a decision is `state-catalogue/16-decision.adoc`.
- HYPOTHESIS: the epic staging checks arrive with PLAN-CL-07 (epic-surface-and-ended-acts), reached through PLAN-CL-10's dependency, so deliverable 2 calls them and builds none (verify-first, D2(a)).
- HYPOTHESIS: `epics/<epic_id>/chat/` of the machine store and the git-tracked ledger `.marshall/epics/<epic_id>/` are distinct trees (verify-first, D1(a): `filesystem-layout/`).
- HYPOTHESIS: the decision read-back of PLAN-CL-33 is reachable from `workflow.chat` without a new dependency between `pm-workflow` packages the architecture tests forbid (verify-at-outline: `ArchTest` rules of `pm-workflow`).
- Verify-first clause: the outline reads the classes named in each (a) at the head before it scopes; a refutation loops back to re-scope.

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/ChatTranscriptLocation.java` (created by PLAN-CL-78; a rule or refusal it lacks is added here)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the end-first chat port PLAN-CL-13 calls (new only if PLAN-CL-13 has not landed it; name at outline)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/EpicChatApply.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/DecisionChat.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/StartChat.java` (new)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/chat/EndedWorkChat.java` (new)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryCreation.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryStore.java`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/start/CreateScopeSequence.java` — created by PLAN-CL-82; the end-first step only placed in it here (B-22, K-14)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/start/CreateScopeSequenceTest.java` — created by PLAN-CL-82; the end-first tests at `start.create` and `start-epic.create` added here (B-22, K-14)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartGate.java` — created by PLAN-CL-59; the `follow_up` outcome of `start.open` added here (L-11)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/StartGateTest.java` — created by PLAN-CL-59; the `follow_up` test added here (L-11)
- HYPOTHESIS: the records, codecs and tests of the changes this plan applies (staged rows, the draft, an item's disposition, a description), only where this plan lands after PLAN-CL-79 and writes the origin member (B-23)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/ChatTranscriptLocationTest.java` (created by PLAN-CL-78; this plan adds the rule and refusal tests)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/EpicChatApplyTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/DecisionChatTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/StartChatTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/chat/EndedWorkChatTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/PendingEntryCreationTest.java`
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-chat.adoc` (created by PLAN-CL-75)
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `doc/specification/state-catalogue.adoc`
- OBSERVED: `doc/plans/chat.adoc`, `doc/plans/start-from-clients.adoc`
- OBSERVED: `doc/plans/decision-engine.adoc` (Task 7 removed; the file deleted where this plan lands last of PLAN-CL-34, PLAN-CL-37 and this plan, E-4)
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: the generated listings `doc/log-messages/pm-workflow.adoc` and `doc/log-messages/pm-core.adoc`, regenerated by the holder test (R12), only where a record is added

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/store/QuestionRecord.java` and the decision record (landed by PLAN-V2-23, #850; PLAN-CL-75, PLAN-CL-32 and PLAN-CL-79 own their changes), the `.pmwf` default units, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-75, PLAN-CL-59, PLAN-CL-24, PLAN-CL-33, PLAN-CL-10, PLAN-CL-82, PLAN-CL-78
- Waits outside this epic: none. PLAN-V2-23 (old epic: decision engine) has landed (#850); re-read the decision's read-back seam at the head of `main`.
- PLAN-CL-82 is a hard edge (Orchestrator (2026-12-11, grilling pass)): deliverable 4's end-first transcript move is placed inside its `CreateScopeSequence`.
- PLAN-CL-78 is a hard edge (Operator (2026-12-11, grilling pass 3, I12)): deliverable 1's rules and refusals are tested against the transcript-location resolver PLAN-CL-78 builds in `core.store`.
- PLAN-CL-13 is no edge: it calls deliverable 4's end-first step through a `core.spi` port; whichever of the two lands second adds the `implements` or the call.
- PLAN-CL-11 is no edge (L-12): deliverable 2 tests the review's exit through `chat.carried` against a fixture caller.
- Overlaps with PLAN-CL-34 and PLAN-CL-37 on `doc/plans/decision-engine.adoc` (E-4): the later plan merges `main` first, and the last of the three to land flips the row and deletes the file.
- Overlaps with: PLAN-CL-77 (the plan's `chat.apply` path; the primitive `chat.apply` of PLAN-CL-75 dispatches by subject and each plan adds its own subject's path, so neither edits the other's class) and PLAN-CL-79 (the origin members on staged rows, the draft, an item and a description are PLAN-CL-79's and are written beside the changes this plan applies; no edge either way: whichever of the two lands second writes the origin of the accepted proposal on each change this plan's paths apply, with its test, B-23).
- Adjacent to: PLAN-CL-59 (start from clients; `start.sources` and `start.store-description` are built there) and PLAN-CL-15 (the archive layout and the archive reader deliverable 5 reads, reached through PLAN-CL-24).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-76-chat-subjects-and-transcripts.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
