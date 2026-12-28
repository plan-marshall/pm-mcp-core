# PLAN-CL-108: Leftovers of the chat subjects and of the open watches: no chat without resource tools, a moved chat record, a refused row start, a lost envelope task

epic: pm-mcp-core-closure
workstream: WS-12-chat
lane: runbook
runner: land-spec
package: none (leftovers of a landed plan; no package file is opened)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It is full (eight deliverables, R22 item 3); a later leftover goes to PLAN-CL-114 or PLAN-CL-115.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R13, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: deliverable 6 (f) changes a description in `web-devices.schema.json`, deliverable 7 adds a value to `consents.schema.json` and deliverable 8 removes four from `queue-row.schema.json`, version 1 of each replaced in place with its pin; R14 and R15: engine code.)

Plan parameters:

- R06 developer documentation: `workflow-chat.adoc` and `workflow-epic.adoc` of `pm-workflow/doc/developer/`, and `core-store.adoc` of `pm-core/doc/developer/`, where they name the behaviour; one ADR per decision in the directory of its package.
- R12 log message holder: none expected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The landing of PLAN-CL-76 left three faults. A chat is offered on a harness that cannot read the resources the chat's worker is given by URI, although the State Catalogue says it is not. The rule that no transcript is readable through a source or a task input is shown by two tests that pass whatever the code does. And a chat opened again over a record that moved with its start may replace a file the store's digest covers, which the next start of the daemon would report as tampering.

The pass over the open watches on 2026-12-25 added three points. An epic offers a row whose start is refused again in every pass and records no reason. A lost envelope task hands the plan back only when no other task can run, although the specification names no such condition. And some registers and watch texts name work that is done or has another owner. The operator also decided how unenforced egress is accepted for a machine; the engine's part is built here. And four statuses of an epic's row that nothing writes are dropped.

## Provenance

- Deliverable 1: `landings/PLAN-CL-76.md` M3 with false claim 1.
- Deliverable 2: `landings/PLAN-CL-76.md` M1 and M2 with minor 3.
- Deliverable 3: `landings/PLAN-CL-76.md` minor 1 with false claims 2 and 3.
- Deliverable 4: `PM-WATCH-STORE-55`, decided 2026-12-25 (`epic.md`, Decisions); seen in `landings/PLAN-CL-12.md`.
- Deliverable 5: point 2 of the message `spec-code-deltas-001` (the contradictions listed in #1246), decided there at 82 % and re-read by this epic on 2026-12-25. The link in a write path, which stood here, is PLAN-CL-109 D4.
- Deliverable 6: `PM-WATCH-DISP-39`, `PM-WATCH-DISP-54`, the task-lease half of `PM-WATCH-GEN-64`, the title rule of ADR `core-store/100` and the JGit override of 2026-12-21; P-1 of `input_from_clients.adoc` (plan-marshall-documentation), the operator's answer of 2026-12-25.
- Deliverable 7: the operator's answer of 2026-12-25 to the open question `unenforced-egress-acceptance` of plan-marshall-documentation (option 1, the consent store).
- Deliverable 8: `PM-WATCH-STORE-53`, the operator's answer of 2026-12-25 (option 1, drop the four).

## Deliverables

Eight deliverables, one pull request, one commit per concern, in this order.

1. **A harness without resource tools is offered no chat (tests first, R10).** (a) Verify first: re-read `ChatRouting` (`route`, `ReadOnlyContract`, `DisabledReason`), `DecisionScopes` (`ChatOffer` and the switch over the routing's results), `HeadlessBlock.resourceTools`, `LaunchComposer` where it adds them, `ProfileValidator` for `resource_tools`, State Catalogue § Routing and the entry _Pulled by URI_, and ADR `workflow-model/005` at the head of `main`. (b) The routing asks its contract whether the effective harness declares resource tools. Where it declares none, that configuration does not qualify for a chat, and the chat is disabled with the existing reason `role_unqualified`, whose detail names the harness (#1267 of 2026-12-26 says so in the State Catalogue; it replaces the fifth reason this plan named before). The check runs last, after the `read_only` class and the tool set, so an earlier reason is not hidden. A chat inside a decision carries the reason too. (c) The State Catalogue keeps its four closed reasons; its _Routing_ entry says beside `role_unqualified` that a harness without resource tools counts too, as _Pulled by URI_ already does, and the guide says the same. The row of `owed-outside.adoc` for the reasons the clients show names the operator's remedy for this case, another harness; the row of the assembly's wiring says that the contract has the new question. (d) The Javadoc of `DecisionScopes.ChatOffer` names every reason it can carry.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The tests of the transcript's place can fail.** (a) Verify first: re-read `ChatTranscriptLocationTest.noLocationIsReadableAsASource`, `ChatTranscriptInputTest`, `EndedWorkFollowUpTest.noLessonIsOffered`, `ChatTranscriptLocation` (`of`, `directory`, `transcriptPath`), `PendingEntryStore` where it places an entry's sources, `SourceManifest.SourceFile` and `PathRules` at the head of `main`. (b) The source test takes the transcript's path from `ChatTranscriptLocation` for the row's subject and scope, and the sources directory from the class that owns it where there is one; it then holds that the transcript lies outside every sources directory and that a source file naming it is refused. (c) The input test holds what the location decides: the transcript of every subject lies below the project's store. That a path which leaves the checkout is refused is the rule of `PathRules` and stays in its own test. (d) `noLessonIsOffered` drives the apply path: a proposal of another kind about ended work is refused and creates nothing. If nothing in this repository can carry such a proposal, the constant `EndedWorkChat.PROPOSALS`, which no production code reads, is removed with the test, and the pull request says so. (e) For each changed test the pull request names one temporary change of the main source that turns it red, made once, run and not committed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
3. **A chat record that moved with its start stays consistent, and two statements are true (tests first, R10, R14).** (a) Verify first: re-read `ChatRecordStore` (`current`, `open`, `closeChat`, `closeLocked`), `PendingEntryCreation` where it copies the entry's chats and its decision store, `ScopeTransaction.create`, `ScopeIntegrity.verifyAll`, `EntryAbandonment.abandon`, `PendingEntryRecordsSweep` and ADR `core-store/112` at the head of `main`. (b) The creation copies a closed chat record through the scope's transaction, so the digest of the new plan or epic covers it. A chat opened later over that record replaces the file outside a transaction. Show with a test that uses the real move whether `verifyAll` then reports a mismatch. If it does, the store keeps chat records out of what the digest covers, or the moved record is laid aside as history under a name no chat is opened at. Choose at outline and say why in an ADR; the chat of the entry stays readable in either case. If it does not, the pull request says so with the test, and nothing else changes. (c) Say whether a decision of a start can still be open after the creation, with the state that allows or prevents it. (d) The Javadoc of `closeChat` says what the retry of an unforced close answers. State Catalogue 09 says that the entry's record goes in the transaction and its directory, with the sources and the transcript, after the commit, and that the sweep of the next start removes what a crash left.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **A row whose start is refused is held with its reason and served again by itself (tests first, R10, R14).** (a) Verify first: re-read `EpicNextWork` (`startFailed`, `plannedStarts`), `EpicRowSourceRead.Refused`, `EpicLaunchability`, `StartGate`, the class that lifts a dependant's hold (`PrerequisiteHolds`, built by PLAN-CL-106), State Catalogue 09 (`start.open`, `start.source-epic-row`, `start.launch`), State Catalogue 01 § Holds and Model Work 08 § Git-Distributed Epic Ledger at the head of `main`. (b) The State Catalogue already says that a refused start marks the row `held` with the reason; no code here writes it, and `startFailed` only offers the row again. The report of a refused start takes the refusal's reason and writes `held {reason, at}` under the epic's lock; a start that failed without a refusal keeps today's behaviour. (c) At each run of `epic.next-work` a row held for a refused start is checked again against the fact that refused it. When the fact no longer holds the hold is lifted and the row is admitted like any other; while it holds, nothing is started and nothing is written. The operator's act `retry` lifts it as well. No new verb. (d) The list of reasons in State Catalogue 01 § Holds names the refusals of the start gate beside `row_unknown`, `row_not_launchable` and `spec_unreadable`; Store Schemas 04 says how such a hold ends; Model Work 08 § Git-Distributed Epic Ledger and State Catalogue 06 (`epic.ingest`) no longer say that the operator alone lifts a hold `prerequisite_ended`: `PrerequisiteHolds.lift` does it as well (#1267 brought the sentence in); `PM-WATCH-STORE-55` is deleted with its links, and an ADR records the decision. The caller's half is a row of `owed-outside.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **A lost envelope task always hands the plan back (tests first, R10, R14).** (a) Verify first: re-read `EnvelopeReturn` as PLAN-CL-106 left it, `EnvelopeReturnTest.lostWithoutHandBack`, ADR `workflow-envelope/006`, Phase Workflows 03 § Task Envelope Execution item 1 and State Catalogue 03 (`execute.envelope-ready`), and search the readers of `handBack()`. (b) Both places that answer `LOST` set the exit `hand_back`, also while another plan task could run, because the specification names no condition. (c) The test that pins the condition is replaced, and ADR 006 and the class comment say it without the condition.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **The registers and watch texts say what is true.** (a) Verify first: each point below against the head of `main`; one that no longer holds is reported and left out. (b) `PM-WATCH-DISP-39`: the engine half is covered by `DecompositionSubmitsTest`; the scenario over the entities is owed to plan-marshall-mcp. `PM-WATCH-DISP-54`: the check runs over `epic.pmwf`, which is compiled only and lies in plan-marshall-mcp. Both guards say so, and `owed-outside.adoc` gets a row for each. (c) The row of `owed-outside.adoc` on the task-lease half of `PM-WATCH-GEN-64` goes: a task's lease has no expiry (`QueueTaskRecord.Lease`), so no check can move one. (d) The title of a workflow status belongs to plans only, as the schema says; an epic's title is its header's. `WorkflowStatus` refuses a title on another scope, as it refuses `terminal_reason` outside an epic, and ADR `core-store/100` says that the rule is settled. (e) The property `version.jgit` of the root `pom.xml` goes with its comment, because the parent in use pins the same JGit 8 version; the resolved version is the same before and after. (f) The description of `paired_by` in `web-devices.schema.json` says what the operator decided: the terminal client's entry issues codes as `open` on the desktop and as `pair` in an SSH session; the two values stay, and the schema's pin follows (its ADR names the new digest, Standing Constraints).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
7. **The operator accepts unenforced egress through the consent store (tests first, R10, R13, R14).** (a) Verify first: re-read `ConsentKind`, `ConsentStore`, `ConsentGate`, `ConsentCodec`, `consents.schema.json` with its pin, `RunConsents`, `ProfileWorkerEligibility` (`unenforcedEgressAccepted`), `SelfCheckResult` (`egress_unenforced`) with the place that refuses a `build` or `project_script` job, ADR `runtime-worker/015`, Store Schemas 12 § Consent Before Acting, and Job Runtime 02 § Worker Egress and § Build Egress at the head of `main`. (b) A new closed kind, `accept_unenforced_egress`, remembered for the machine: what the operator allows is that a worker's shell and a build reach every host on a machine that cannot enforce egress. It is offered with `yes_remember` and `no` only, and `auto_run` never includes it. With _no_ the worker or the job stays refused. (c) The acceptance is read from the store at each start and not once at the construction of the gate, so a withdrawal stops the next worker and the next job, and changes nothing recorded. An unreadable store counts as not accepted. A job admitted by it records `egress: unenforced`. (d) The runtime status shows the acceptance for as long as it holds, through the value this repository hands to the assembly. (e) Job Runtime 02 and the guard of the watch item on the eligibility gate name the consent in place of the open question; ADR 015 gets the sentence. The consent state that asks where the first worker would be refused, the texts and the machine settings are owed to plan-marshall-mcp and pm-mcp-clients (`owed-outside.adoc`); the open question itself is closed by the documentation's own pull request.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
8. **The row statuses nobody writes are gone (tests first, R10, R13).** (a) Verify first: re-read `EpicQueueRow.Status`, `queue-row.schema.json` with its pin, Store Schemas 04 § Queue Row, Model Work 08 § Launchable Plans, § Disjointness and § Git-Distributed Epic Ledger, and `PM-WATCH-STORE-53` at the head of `main`, and search every writer of a row status again; a status that has got a writer or an act since stays and is reported. (b) `parked`, `superseded`, `split` and `resolved` leave the enum, the schema with its description, and every sentence of the specifications that names them as a row status. `retired` and `transferred` stay: the first is written by `DecompositionCommit`, the second has a specified writer. The follow-up kind `split` and the lesson states `superseded` and `resolved` are other vocabularies and are not touched. (c) A row file that carries one of the four is refused like any unknown status; no migration, because no release wrote one. (d) `PM-WATCH-STORE-53` is deleted with its links, and an ADR says that a status comes back together with the act that sets it.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A routed role whose harness declares no resource tools gives a disabled chat with `role_unqualified` and a detail that names the harness, for a plan, an epic, a start, ended work and a decision; the closed reasons of the code and of the State Catalogue are the same four; controls: a harness with resource tools is offered the chat, and one without a `read_only` class keeps `role_unqualified`. (2) Each of the changed tests is red under the temporary change the pull request names for it, and green without it. (3) A chat opened over a record that the real creation moved leaves the scope's integrity check without a mismatch; the entry's closed chat is still readable; control: a closed record that did not move is followed by a new chat as today. (4) A start refused by the gate leaves the row `held` with the gate's reason, and the next run neither starts nor writes it while the reason holds; once it is gone, one run lifts the hold and starts the row; controls: a start that failed without a refusal is offered again as today, and a row held for an ended prerequisite is not touched. (5) A lost task gives `hand_back` while another task can run; control: an attempt within the re-offer budget is offered again without it. (6) A status document of an epic that carries a title is refused; the dependency tree names the same JGit version before and after; no watch or register row names an owner this plan showed to be wrong. (7) On a machine without enforced egress a worker, a `build` job and a `project_script` job are refused `egress_unenforced` without the consent, admitted with it and recorded `unenforced`, and refused again at the next start after its withdrawal; an unreadable store refuses; an automatic onboarding run does not list the kind; control: with enforced egress the consent is neither read nor needed. (8) A row document with any of the four statuses is refused by the schema and by the codec, and the enum and the schema name the same twelve values; control: a row that is `retired` or `transferred` is still read, and a follow-up of kind `split` is still written.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **A schema that changes under its version (since #1289):** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes. This binds deliverable 6 (f) (`web-devices.schema.json` has no ADR yet), 7 (`consents.schema.json`) and 8 (`queue-row.schema.json`, whose pin names ADR `core-store/158` today).
- **A start refused because the project is being released is not held (Orchestrator, 2026-12-27, ~82 %):** since PLAN-CL-13 `StartGate.open` answers `lifecycle_closed` while a release waits for a landing, and the release can still be refused. Deliverable 4 writes nothing for that refusal; the row is offered again.
- Landed since this spec was written: PLAN-CL-80 (the chat's budget, idle end and narrative) and PLAN-CL-13 (the end of an entry's chat at a release).
- Out of scope: the end at `start-epic.create` (package `start-from-clients`), a journal for the epic ledger (ADR `core-store/095`), the wiring of the contract (`plan-marshall-mcp`, `pm-mcp-clients`; `owed-outside.adoc`).
- **Settled (Orchestrator, 2026-12-25):** the missing resource tools are answered `role_unqualified` (deliverable 1; the operator's text of #1267 replaced the reason decided here first). the State Catalogue keeps the rule and the code follows it, because a worker primed with URIs it cannot read answers from its core alone (~90 %); a refused start is held and checked again by the server without a new verb, as the watch recommends and as PLAN-CL-106 does for a dependant's hold (~80 %); the title rule is the schema's (~85 %).
- **Operator (2026-12-25, handle-open, option 1 of 4, recommended at 70 %):** unenforced egress is accepted through a consent kind of the machine's consent store, remembered for the machine, asked where the first worker would be refused, and withdrawn in the machine settings of both clients. Settled by the orchestrator beside it: `auto_run` never includes the kind, because it widens what every later worker can reach (~85 %).
- **Operator (2026-12-25, handle-open, option 1 of 4, recommended at 72 %):** the row statuses `parked`, `superseded`, `split` and `resolved` are dropped; no act to set a single plan aside is built.
- **Operator (2026-12-25, handle-open, option 1 of 4, recommended at 82 %):** the request for a pairing code carries `verb` with `pair` or `open`; the entry sends `open` on the desktop and `pair` in an SSH session.
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is edited only for deliverable 6 (e). No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read by the orchestrator at `752fcac1e` (2026-12-25); the plan re-grounds each claim at its start.

- OBSERVED: `ChatRouting.route` checks the role, the qualification, the `read_only` class and the advisory tool set, and `ReadOnlyContract` has no question about resource tools.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ChatRouting:85-93, :118; no question about resource tools
- OBSERVED: `ProfileValidator` accepts an empty `resource_tools` for a profile without a `tool_result_limit_chars`.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ProfileValidator:691-697, empty list allowed without the limit
- OBSERVED: `ChatTranscriptLocationTest.noLocationIsReadableAsASource` builds the transcript's path from its own expected text and uses neither its subject nor its scope.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ChatTranscriptLocationTest:168
- OBSERVED: `ChatTranscriptInputTest` places the store and the checkout as sibling directories, so the relative path always leaves the checkout.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ChatTranscriptInputTest:40, two sibling directories
- OBSERVED: `PendingEntryCreation` writes the copied chat files through `ScopeTransaction.create`, and `ChatRecordStore.open` replaces a closed entry record without a transaction.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PendingEntryCreation:585; ChatRecordStore:294-311
- OBSERVED: `EntryAbandonment.abandon` calls `discard` after the commit.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EntryAbandonment:33, :122
- OBSERVED: `EpicNextWork.startFailed` removes the row from the planned starts and records nothing; the only writer of `held` is the reaction to an ended prerequisite.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EpicNextWork:193-196; EpicEndedPlanReaction:371, lifted by PrerequisiteHolds:85-95
- OBSERVED: `EnvelopeReturn` answers `LOST` in two places with `handBack(!hasWork)`, and no production code reads `handBack()` (`402609c59`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EnvelopeReturn:204, :209; no caller in src/main
- OBSERVED: `pm-mcp-parent` 0.1.4, the parent in use, pins the JGit version the root `pom.xml` overrides.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: pm-mcp-parent 0.1.4 pom:92; root pom:67
- HYPOTHESIS: no caller starts an epic's scope with a title; confirm at the callers of the engine's start.
  - verdict: unverifiable | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: for the plan: the callers of the engine's start
- HYPOTHESIS: `ScopeIntegrity.verifyAll` reports a mismatch after such a replacement; confirm with the first test of deliverable 3.
  - verdict: unverifiable | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: for the plan: first test of deliverable 3
- HYPOTHESIS: a decision asked during a start can still be open when the creation has moved the entry; confirm in the start's units, and report the state that prevents it otherwise.
  - verdict: unverifiable | checked_at: 402609c59 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: for the plan: the start's units are in the assembly

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/NarrativeLines.java`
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
- `doc/specification/state-catalogue/06-setup-epic-other.adoc`
- `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicNextWork.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicNextWorkTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/PrerequisiteHolds.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicLaunchability.java`
- `pm-workflow/doc/adr/workflow-epic/` (one new ADR; next free number at outline)
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeReturn.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/EnvelopeReturnTest.java`
- `pm-workflow/doc/adr/workflow-envelope/006-the-return-evaluation-is-a-pure-precedence.adoc`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-core/doc/adr/core-store/100-the-scope-members-are-typed-and-the-terminal-reason-is-epic-only.adoc`
- `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc`
- `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- `doc/implementation-watch/store-schemas.adoc`
- `doc/implementation-watch/model-work.adoc`
- `pom.xml`
- `pm-runtime/src/main/resources/de/planmarshall/runtime/security/web-devices.schema.json`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/ConfigFileKindPinTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/EpicQueueRow.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/queue-row.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/store/EpicQueueRowTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/EpicQueueRowSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ResumeAnchorTest.java`
- `pm-core/doc/adr/core-store/` (one new ADR; next free number at outline)
- `doc/specification/model-work/08-epic-coordination.adoc`
- `pm-core/src/main/java/de/planmarshall/core/config/ConsentKind.java`
- `pm-core/src/main/resources/de/planmarshall/core/config/consents.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-core/src/test/java/de/planmarshall/core/config/ConsentStoreTest.java`
- `pm-core/src/main/java/de/planmarshall/core/config/RunConsents.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ProfileWorkerEligibility.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ProfileWorkerEligibilityTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SelfCheckResult.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- `pm-runtime/doc/adr/runtime-worker/015-the-gate-checks-the-records-five-facts.adoc`
- `doc/specification/store-schemas/12-machine-stores.adoc`
- `doc/specification/job-runtime/02-confinement-and-environment.adoc`
- `doc/implementation-watch/harness-profiles.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]
- Read only: `pm-core/src/main/java/de/planmarshall/core/store/ScopeIntegrity.java`, `pm-core/src/main/java/de/planmarshall/core/profile/ProfileValidator.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/start/EntryAbandonment.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/launch/LaunchComposer.java`

## Dependencies and Sequencing

- Depends on: PLAN-CL-76, PLAN-CL-106
- Waits outside this epic: none.
- Overlaps: `PendingEntryCreation` and State Catalogue 09 with `PLAN-CL-60`; `workflow-chat.adoc` and `NarrativeLines.java` with `PLAN-CL-114`; `workflow-epic.adoc`, `EpicIdentityActs` and State Catalogue 09 with `PLAN-CL-115`. The gate decides at emit; the later plan merges `main` first.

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
