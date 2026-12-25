# PLAN-CL-108: Leftovers of the chat subjects: no chat without resource tools, tests of the transcript's place that can fail, a moved chat record

epic: pm-mcp-core-closure
workstream: WS-12-chat
lane: runbook
runner: land-spec
package: none (leftovers of a landed plan; no package file is opened)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. This is the epic's shared leftover plan (R22 item 3 b) since PLAN-CL-107 runs: a later leftover without a similar staged plan is added here while it is staged.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R14 and R15: engine code.) R13 does not apply: no shipped schema changes.

Plan parameters:

- R06 developer documentation: `workflow-chat.adoc` of `pm-workflow/doc/developer/` and `core-store.adoc` of `pm-core/doc/developer/`, where they name the behaviour; one ADR per decision in the directory of its package.
- R12 log message holder: none expected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The landing of PLAN-CL-76 left three faults. A chat is offered on a harness that cannot read the resources the chat's worker is given by URI, although the State Catalogue says it is not. The rule that no transcript is readable through a source or a task input is shown by two tests that pass whatever the code does. And a chat opened again over a record that moved with its start may replace a file the store's digest covers, which the next start of the daemon would report as tampering.

## Provenance

- Deliverable 1: `landings/PLAN-CL-76.md` M3 with false claim 1.
- Deliverable 2: `landings/PLAN-CL-76.md` M1 and M2 with minor 3.
- Deliverable 3: `landings/PLAN-CL-76.md` minor 1 with false claims 2 and 3.

## Deliverables

Three deliverables, one pull request, one commit per concern, in this order.

1. **A harness without resource tools is offered no chat (tests first, R10).** (a) Verify first: re-read `ChatRouting` (`route`, `ReadOnlyContract`, `DisabledReason`), `DecisionScopes` (`ChatOffer` and the switch over the routing's results), `HeadlessBlock.resourceTools`, `LaunchComposer` where it adds them, `ProfileValidator` for `resource_tools`, State Catalogue § Routing and the entry _Pulled by URI_, and ADR `workflow-model/005` at the head of `main`. (b) The routing asks its contract whether the effective harness declares resource tools. Where it declares none, the chat is disabled with a fifth closed reason, `no_resource_tools`, whose detail names the harness. The check runs last, after the `read_only` class and the tool set, so an earlier reason is not hidden. A chat inside a decision carries the reason too. (c) The State Catalogue says five closed reasons and describes the new one, and the guide says the same. The row of `owed-outside.adoc` for the reasons the clients show names it with the operator's remedy, another harness; the row of the assembly's wiring says that the contract has the new question. (d) The Javadoc of `DecisionScopes.ChatOffer` names every reason it can carry.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The tests of the transcript's place can fail.** (a) Verify first: re-read `ChatTranscriptLocationTest.noLocationIsReadableAsASource`, `ChatTranscriptInputTest`, `EndedWorkFollowUpTest.noLessonIsOffered`, `ChatTranscriptLocation` (`of`, `directory`, `transcriptPath`), `PendingEntryStore` where it places an entry's sources, `SourceManifest.SourceFile` and `PathRules` at the head of `main`. (b) The source test takes the transcript's path from `ChatTranscriptLocation` for the row's subject and scope, and the sources directory from the class that owns it where there is one; it then holds that the transcript lies outside every sources directory and that a source file naming it is refused. (c) The input test holds what the location decides: the transcript of every subject lies below the project's store. That a path which leaves the checkout is refused is the rule of `PathRules` and stays in its own test. (d) `noLessonIsOffered` drives the apply path: a proposal of another kind about ended work is refused and creates nothing. If nothing in this repository can carry such a proposal, the constant `EndedWorkChat.PROPOSALS`, which no production code reads, is removed with the test, and the pull request says so. (e) For each changed test the pull request names one temporary change of the main source that turns it red, made once, run and not committed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
3. **A chat record that moved with its start stays consistent, and two statements are true (tests first, R10, R14).** (a) Verify first: re-read `ChatRecordStore` (`current`, `open`, `closeChat`, `closeLocked`), `PendingEntryCreation` where it copies the entry's chats and its decision store, `ScopeTransaction.create`, `ScopeIntegrity.verifyAll`, `EntryAbandonment.abandon`, `PendingEntryRecordsSweep` and ADR `core-store/112` at the head of `main`. (b) The creation copies a closed chat record through the scope's transaction, so the digest of the new plan or epic covers it. A chat opened later over that record replaces the file outside a transaction. Show with a test that uses the real move whether `verifyAll` then reports a mismatch. If it does, the store keeps chat records out of what the digest covers, or the moved record is laid aside as history under a name no chat is opened at. Choose at outline and say why in an ADR; the chat of the entry stays readable in either case. If it does not, the pull request says so with the test, and nothing else changes. (c) Say whether a decision of a start can still be open after the creation, with the state that allows or prevents it. (d) The Javadoc of `closeChat` says what the retry of an unforced close answers. State Catalogue 09 says that the entry's record goes in the transaction and its directory, with the sources and the transcript, after the commit, and that the sweep of the next start removes what a crash left.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A routed role whose harness declares no resource tools gives a disabled chat with `no_resource_tools`, for a plan, an epic, a start, ended work and a decision; the closed reasons of the code and of the State Catalogue are the same five; controls: a harness with resource tools is offered the chat, and one without a `read_only` class keeps `role_unqualified`. (2) Each of the changed tests is red under the temporary change the pull request names for it, and green without it. (3) A chat opened over a record that the real creation moved leaves the scope's integrity check without a mismatch; the entry's closed chat is still readable; control: a closed record that did not move is followed by a new chat as today.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: the chat's budget, idle end and narrative (`PLAN-CL-80`), the end of an entry's chat at a release (`PLAN-CL-13`), the end at `start-epic.create` (package `start-from-clients`), a journal for the epic ledger (ADR `core-store/095`), the wiring of the contract and the message of the new reason (`plan-marshall-mcp`, `pm-mcp-clients`; `owed-outside.adoc`).
- **Settled (Orchestrator, 2026-12-25):** the missing resource tools get a reason of their own and not `role_unqualified`, because the role is qualified and the remedy is another harness, the same reasoning ADR `workflow-model/005` gives for `tool_set_advisory` (~85 %); the State Catalogue keeps the rule and the code follows it, because a worker primed with URIs it cannot read answers from its core alone (~90 %).
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read by the orchestrator at `752fcac1e` (2026-12-25); the plan re-grounds each claim at its start.

- OBSERVED: `ChatRouting.route` checks the role, the qualification, the `read_only` class and the advisory tool set, and `ReadOnlyContract` has no question about resource tools.
- OBSERVED: `ProfileValidator` accepts an empty `resource_tools` for a profile without a `tool_result_limit_chars`.
- OBSERVED: `ChatTranscriptLocationTest.noLocationIsReadableAsASource` builds the transcript's path from its own expected text and uses neither its subject nor its scope.
- OBSERVED: `ChatTranscriptInputTest` places the store and the checkout as sibling directories, so the relative path always leaves the checkout.
- OBSERVED: `PendingEntryCreation` writes the copied chat files through `ScopeTransaction.create`, and `ChatRecordStore.open` replaces a closed entry record without a transaction.
- OBSERVED: `EntryAbandonment.abandon` calls `discard` after the commit.
- HYPOTHESIS: `ScopeIntegrity.verifyAll` reports a mismatch after such a replacement; confirm with the first test of deliverable 3.
- HYPOTHESIS: a decision asked during a start can still be open when the creation has moved the entry; confirm in the start's units, and report the state that prevents it otherwise.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatRouting.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatRoutingTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/DecisionScopes.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/DecisionScopesTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/EndedWorkChat.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/EndedWorkFollowUpTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatTranscriptInputTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ChatTranscriptLocationTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ChatRecordStore.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ChatRecordStoreTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryCreation.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PendingEntryCreationTest.java`
- `pm-core/doc/adr/core-store/112-the-chat-record-is-one-file-per-subject-at-the-transcripts-location.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/adr/workflow-model/005-a-writer-role-routed-to-a-chat-is-narrowed-and-an-advisory-tool-set-is-refused.adoc`
- `pm-workflow/doc/developer/workflow-chat.adoc`
- `doc/specification/state-catalogue.adoc`
- `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]
- Read only: `pm-core/src/main/java/de/planmarshall/core/store/ScopeIntegrity.java`, `pm-core/src/main/java/de/planmarshall/core/profile/ProfileValidator.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/start/EntryAbandonment.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/launch/LaunchComposer.java`

## Dependencies and Sequencing

- Depends on: PLAN-CL-76
- Waits outside this epic: none.
- Overlaps: `PendingEntryCreation` and State Catalogue 09 with `PLAN-CL-60`; `workflow-chat.adoc` with `PLAN-CL-80`. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-108-leftovers-of-the-chat-subjects-landing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
