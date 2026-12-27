# PLAN-CL-116: The letters of an epic, the report of an end, and later leftovers

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. The shared leftover plan since PLAN-CL-115 landed: a later leftover is added here while it is staged, up to eight deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: no schema changes; R14 and R15: engine code, and the masking of deliverable 7.)

Plan parameters:

- R06 developer documentation: `workflow-epic.adoc`, `workflow-task.adoc`, `workflow-plan.adoc` and `workflow-primitive.adoc` of `pm-workflow/doc/developer/`, `workflow-chat.adoc` and `workflow-engine.adoc` there, `runtime-start.adoc`, `runtime-job.adoc` and `runtime-worker.adoc` of `pm-runtime/doc/developer/`, `provider-forgejo.adoc`. ADRs only for a design decision the constraints below do not settle.
- R12 log message holder: none expected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

PLAN-CL-115 landed on 2026-12-27. Two of its answers hold only as long as nothing else happens: two epics that are created at the same moment can still get the same letters, and an end is announced again after every start of the daemon once the operator has cleaned up its report. Neither has an effect yet, because the assembly does not call the code; both must be right before it does. PLAN-CL-114 landed on the same day: a task that waits for an answer can still go on in an envelope a revision made stale, one way out of a plan's run leaves the window of a revision open, and a private key that spans two reads of a worker's log can reach the journal.

## Provenance

- Deliverables 5 to 7 and point (f) of deliverable 3: `landings/PLAN-CL-114.md`, majors M1 to M4 and minors 1 to 7; merge commit `6d9143beb`. The four majors were re-read by the orchestrator on 2026-12-27.
- Deliverable 4: message `ui-improvements-orchestrator-010` of the clients' epic, points 3 and 5, read against the code by the orchestrator on 2026-12-27.
- `landings/PLAN-CL-115.md` majors M1 and M2 and minors 1 to 4; merge commit `4abf79d0f`. Both majors were re-read by the orchestrator on 2026-12-27.
- The audit record of the designer: #1305 (`85f4eab1b`), decision D2 of the document review.

## Deliverables

Seven deliverables, one pull request, one commit per deliverable, in this order. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The creation of an epic keeps its letters from the check to the ledger (tests first, R10, R14).** (a) Verify first: re-read `EpicIdentityActs` (`writeAtCreation`, `setAtStart`, `changeInSettings`, `ProjectEpic`), `EpicHeaderStore.create`, `EpicIdentityStore`, State Catalogue 09 (the order of the creation, `start-epic.create`, `start-epic.adopt`), ADRs `workflow-epic/013` and `core-store/165`, the lock order of the workspace and the epic lock, and the row _The end of an epic without an archive, and the letters of two epics_ of `owed-outside.adoc` at the head of `main`. (b) Another epic is seen through its ledger header. The act holds the workspace lock only until `identity.json` is written, and nothing of the epic stands in the ledger by then, so a second creation finds the letters free. The act takes the write of the ledger as a step of its own: under the one workspace lock it reads the epics, checks the pair, has the ledger written, and writes the mark. A refusal comes before the first write. (c) That is also the order State Catalogue 09 asks for, first the ledger and then the machine store: a stop between the two leaves a ledger the start adopts, and never a machine directory without one. An adopted epic whose mark is missing reads as one without a mark, as today. (d) The owed row, the Javadoc and the guide name the step and the order. State Catalogue 09 says that two changes in the settings of one project are made one after the other. ADR `workflow-epic/013` records the check at the creation.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java:java-lombok
   - Persona: implementer
2. **An end is reported once, also after its report was cleaned up (tests first, R10, R14).** (a) Verify first: re-read `EpicTerminal.reported`, `PlanEndActs` (`madeGood`, `reported`, `archivedStatus`), `EpicArchiveLedger.settleTerminal`, `EpicRelease` and `ProjectRelease.resume` (how each makes a report good), `ReportJournal` (`recorded`, `removeRead`), `CleanupCheck.addReadReports`, `CleanupEngine.deleteReport`, Timeouts 03 § _One Cleanup_ and the row _What an end leaves behind_ of `owed-outside.adoc` at the head of `main`. (b) The report is the only proof that the end was reported, and the cleanup removes a read report after 30 days, while the store of the ended epic or plan can stand longer. The daemon repeats the end of every ended epic at each start, so the operator would get `epic.ended` again each time. A read report `epic.ended` or `plan.ended` is not due while the store its end can be repeated from still stands: the machine store of the epic, the live store or the archive entry of the plan. Once that store is gone no repeat finds the end, and the report goes with the next cleanup. The engine checks it again when the item's turn comes and skips it as `no_longer_due`. (c) A store that cannot be looked at keeps the report. (d) Timeouts 03 names the report among what is never due; the guide `workflow-task.adoc` no longer says that an end behind a removed report reports again; the owed row says why the repeat at the start is safe.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **Five statements and one constructor say what the code does (R10 where code changes).** (a) Verify first: each point below at the head of `main`; one that no longer holds is reported and left out. (b) A row of `owed-outside.adoc` says who writes the `delivered` line of a decision: the assembly calls `QuestionLog.deliver` in the transaction that opens the operator's wait, for every question of the set, after the adjudication where a quorum is declared, and again after a revision (`NoneFitsAndLater` writes the `revised` line here). Without it the decision is missing in the list of open decisions and in the summary of what needs the operator. (c) `provider-forgejo.adoc` says that a list without any count is `PROVIDER_RESULT_CAP`. (d) The row _The process designer's routes and units_ names the audit record that placing and removing a unit writes, with the channel and the paired device, as Workflow DSL 04 says since #1305. The run looks whether the audit vocabulary of `pm-core` has an event for it and names what is missing in its landing; it does not build it. (e) `StartSources.Repository` loses its constructor without a provider, so that a caller says that it knows none. (f) `workflow-chat.adoc` and the owed row on the narrative's history say when a line the caller keeps (`plan_paused`, `replan_triggered`) can be missed: a reader that takes a later instant as its point before the line is kept never gets it, and a stop between the commit and the keeping loses it. The owed row asks the adapter to keep the lines of a commit before a history read of that plan is served behind it; the guide no longer says that neither line is lost.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

4. **The counter of the re-offers has its cap, and the votes of a quorum have one reason (tests first where code changes, R10).** (a) Verify first: re-read `PlanCounters`, `CompositeWaitEvaluator.WATCH_RESTART_BUDGET`, Timeouts 04 § _Re-offer budget_, Job Runtime 01 § _Wait Attribution_, `CatalogueWaits.of` and `WorkflowEngine.waitReasonOf` at the head of `main`. (b) The contract of the plan's resource names the re-offers of a running task among the counters that carry their cap, and Timeouts 04 fixes the budget at 3 for every task. `PlanCounters` answers without a cap, with the reason that the budget is an argument of the call. It answers the fixed value from one compiled constant; the callers that pass the budget keep their argument, and the owed row or the guide says that they pass this constant. (c) Job Runtime 01 counts the votes of a quorum under `operator_wait` and, as the tasks of a `job llm` state, under `model_job` too, although every wait has one reason. The code records `model_job`. The text follows it: while models vote the plan waits for models, and the operator is asked only once the adjudication escalates. The code does not change.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

5. **No task goes on in an envelope a revision made stale (tests first, R10, R14).** (a) Verify first: re-read `PlanChatApply` (`boundary`, `settleWait`, `DecisionWaitPort`, `AskedDecision.held`, `lastRevision`), `TaskProtocol` (`withdrawForRevision`, `withdrawRevised`, `holds`, `canFallBack`, `applyFallback`, `suspend`, `restartSweep`, the delivery and the acknowledgement of an answer), `ResumeGate`, `ScopeTransaction` (the actions after the commit), Model Work 06 § _Continuing after a Question_, Phase Workflows 08 § _Revision from a Chat_, ADRs `workflow-chat/005` and `core-queue/016` and the owed row on `ChatApplyPrimitive.ApplyPort` at the head of `main`. (b) A task that is `suspended` with its question is withdrawn as a held one is, by the live act and by the recovery: its session belongs to the old envelope. The boundary asks for a task that waits for the answer, held or suspended, and Phase Workflows 08 says so. (c) A withdrawal that fails while the daemon goes on is made good before an answer reaches the task: the live act answers what it withdrew and what it left, as the recovery does, and the owed row runs the recovery also before the answer to a question of a revised plan is delivered, and not at the start alone. (d) The withdrawal is the first of the actions after the commit, so that a failure of a report or of the epic's notice cannot skip it. (e) The owed row finds the queue task through the record of the question and not through the plan task in `active_tasks`. The Javadoc, the ADRs and the guides say the same and promise no more.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **Every way out of a plan's run closes the window of a revision (tests first, R10, R14).** (a) Verify first: re-read `RevisionWindow`, `WorkflowEngine` (`enter`, `composeAtEntry`, `takeForce`, `pauseHolds`), `InstanceComposition.serverEventAt` and its callers, `CompositionEvent`, State Catalogue 04 (`finalize.adopt-pr`, the exits of execute, `finalize.next-step`), State Catalogue 18 (`finalize.land-main`, `finalize.land-files`), Workflow DSL 04 (Rule 9) and ADRs `workflow-engine/042` and `core-store/175` at the head of `main`. (b) A plan returned at its adoption (`pr_not_open`) composes its version at `finalize.next-step`, a state every plan enters, and the port is asked by the entered state alone. The port gets what tells the return, the state left and its outcome, so that the version takes force and `post_run_only` is set. (c) A plan that rests between the exit `hand_back` of execute and `finalize.hand-back` (a pause `after_phase`) takes no revision either: the fact is set where the exit is taken. (d) State Catalogue 18 follows Rule 9: a transition into `finalize.hand-back` completes no step whose firing is open, so the two exits lose their `completes`. If the re-read shows that the verifier is wrong instead, the run says so and changes neither. (e) The class comment, ADR 042, the guide and the owed row say when a step can be completed on the way into the hand-back (behind `finalize.merge-gate`), and what the assembly answers for the return.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
7. **A key block stays masked over two reads, and the number of lines is held (tests first, R10, R15; security).** (a) Verify first: re-read `WorkerActivityPump` (`appendLines`, `appendLine`, `keyBlockOpenBehind`, the close of an attempt), `SecretRedactor` (`leavesKeyBlockOpen`, `appendMasked`, `CREDENTIAL_OPENER`), `JobLog`, ADR `core-build/009`, `runtime-job.adoc` and `runtime-worker.adoc` at the head of `main`. (b) The mark that a text left a key block open belongs to the attempt and not to one read: it lasts until a text closes the block or the attempt ends, and a pass repeated after a failed append reads it as it was before the line. A block that never closes masks the texts of that attempt to its end; the ADR names that cost. (c) `appendMasked` answers as many lines as it got, also where a carriage return and a line feed meet at the edge of a mask, and the test over random texts compares the number of lines. (d) ADR 009 and the Javadoc name the cost of the opener: an expression behind the literal `"Bearer "` is masked. The guides and the class comment of `JobLog` say what leaves the pump unmasked (the whole text of a reply, to its sink) and that a key can span two texts.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java:java-security
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) With a real lock and a reader that lists the epics from their ledger headers, two creations with the same letters that overlap give one epic and one refusal, and the refused one leaves neither a ledger nor a machine directory; a creation that stops behind the ledger leaves a ledger the reader lists, and no machine directory; the ledger is written before `identity.json`; controls: other letters pass, and a repeated creation is no conflict with itself. (2) A read `epic.ended` that is older than its duration is not due while `epics/<epic_id>/` stands and is due once a tombstone has replaced it, and the same for `plan.ended` with the live store and with the archive entry; an item whose store came back into question between the check and the deletion is skipped as `no_longer_due`; a store that cannot be read keeps the report; an integrity abort repeated after a cleanup reports nothing; controls: a read report of another kind is due as before, and an unread one never. (3) Each statement is found corrected, or reported as no longer false; no caller builds a `Repository` without saying its provider or that it has none. (4) The counter `re_offers.<task>` of a running task carries the cap 3 and no reason for a missing one, and a test holds the constant against the value of Timeouts 04; the text names one reason for the votes, and a control test shows that a plan in `adjudicate.vote` waits for `model_job`. (5) A suspended task of a revised plan is closed `asked` with `plan_revised` and its question, by the live act and by the recovery, and is never resumed; with a queue whose write fails once behind the commit, over a real queue and the real boundary, the recovery before the answer withdraws the task and the answer starts a new one; a report that throws behind the commit does not skip the withdrawal; controls: a task offered after the revision stays, and a second recovery writes nothing. (6) A plan returned at its adoption, standing in `finalize.next-step` and in a post-run state, takes no revision, and an accept is refused `lapsed`; a plan paused at the call of the hand-back neither; controls: an adopted plan whose pull request is open, and a running plan in `finalize.next-step`, take one. (7) A key whose first half and whose end lie in two reads reaches the journal in neither half; a repeated pass masks the same; a text behind the block's end is readable; the number of lines is equal before and after for every random text, a bare carriage return included.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-27):** the ledger is written inside the act and not before it, because a refused creation must write nothing and a half creation must be one the start adopts (~85 %). A lasting proof of a report is the report itself, kept as long as the end can be repeated, and not a new member of the status, because that needs no schema change and ends by itself (~80 %). The constructor goes and gets no replacement (~88 %, no shims before 1.0). The votes count as `model_job` (~85 %): the state is a `job llm` state, and the operator is not asked while it runs. A suspended task is withdrawn and not resumed, because no check of a resume knows the plan (~88 %). The return is told to the port and not guessed from the status, because the status holds no lasting outcome of the adoption (~80 %). A key block that never closes masks the rest of its attempt, because a key in the journal costs more than a lost text (~85 %).
- Out of scope: the callers of these acts in the assembly; two repeated ends that overlap and each write a report; the reason a repeated end carries.
- **Operator decisions owed (R07):** none.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards).
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `ProjectEpic` needs an `EpicHeader`, and `writeAtCreation` releases the workspace lock after `identity.json`.
  - verdict: corroborated | checked_at: a45c501c2 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: EpicIdentityActs:81-86, :240-250
- OBSERVED: State Catalogue 09 writes the ledger first and the machine store second, and the owed row lets nothing of the epic be written before the check.
  - verdict: corroborated | checked_at: a45c501c2 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: State Catalogue 09:393, :467; owed-outside.adoc:2167
- OBSERVED: The reader of the creation tests invents a header for both epics.
  - verdict: corroborated | checked_at: a45c501c2 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: EpicIdentityActsTest:373-379
- OBSERVED: A repeated end asks the report journal alone whether it was reported, and `CleanupCheck.addReadReports` takes every read report.
  - verdict: corroborated | checked_at: a45c501c2 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: EpicTerminal.reported; PlanEndActs:439-445; CleanupCheck:430-445; Timeouts 03:54, :70
- OBSERVED: `QuestionLog.deliver` has no caller in the main sources, and no owed row names its writer.
  - verdict: corroborated | checked_at: a45c501c2 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: git grep at 4abf79d0f; QuestionLog:310; owed-outside.adoc
- OBSERVED: The guide of the Forgejo adapter answers `COMPLETE` for a list without a count; the code answers `PROVIDER_RESULT_CAP`.
  - verdict: corroborated | checked_at: a45c501c2 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: provider-forgejo.adoc:136-139; ForgejoCiProvider.completeness
- OBSERVED: `PlanCounters` answers `re_offers.<task>` without a cap, while Timeouts 04 fixes the budget at 3 and the contract asks for the cap.
  - verdict: corroborated | checked_at: a45c501c2 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: PlanCounters:141-149; Timeouts 04:161-162; Runtime Model 01:192 (documentation)
- OBSERVED: Job Runtime 01 names the votes of a quorum under `operator_wait`, and `CatalogueWaits` and `WorkflowEngine` give every `job llm` state `model_job`.
  - verdict: corroborated | checked_at: a45c501c2 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: Job Runtime 01:168, :170; CatalogueWaits.of; WorkflowEngine.waitReasonOf; State Catalogue 13:33
- OBSERVED: `TaskProtocol.holds` asks for `awaiting_answer` alone, while `canFallBack` knows `suspended` too, and a hold that passes its limit is suspended.
  - verdict: corroborated | checked_at: a45c501c2 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: TaskProtocol `withdrawHeld`, `holds`, `canFallBack`; Model Work 06 § Continuing after a Question; Phase Workflows 08:140
- OBSERVED: `InstanceComposition.serverEventAt` is asked by the id of the entered state alone, and the return of an adopted plan composes at `finalize.next-step`.
  - verdict: corroborated | checked_at: a45c501c2 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: InstanceComposition:43; WorkflowEngine:1834; State Catalogue 04:29
- OBSERVED: `WorkerActivityPump.appendLines` clears `keyBlockOpen` with every new read.
  - verdict: corroborated | checked_at: a45c501c2 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: WorkerActivityPump:566-572; JobLog before the merge masked such a read through `redactKeyBlockTail`
- HYPOTHESIS: the engine knows the state left and the outcome where it enters a state; confirm at `WorkflowEngine.enter` and its callers.
- HYPOTHESIS: the workspace lock may be held while the epic lock is taken for the header and for the mark; confirm at the lock order of `LockLevel` and at the guide.
- HYPOTHESIS: `CleanupCheck` can look up the store of an epic and of a plan from the `ReportFrom` of the report; confirm at `ReportFrom`, and name a report that carries no project.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicIdentityActs.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicIdentityActsTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/CleanupCheck.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/CleanupCheckTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/CleanupEngine.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/CleanupEngineTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartSources.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/StartSourcesTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/StartSourceNetworkTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicCancelTest.java`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-workflow/doc/developer/workflow-task.adoc`
- `pm-workflow/doc/developer/workflow-primitive.adoc`
- `pm-runtime/doc/developer/runtime-start.adoc`
- `pm-providers/pm-provider-forgejo/doc/developer/provider-forgejo.adoc`
- `pm-workflow/doc/adr/workflow-epic/013-the-epic-mark-is-kept-on-its-machine-record.adoc`
- `pm-runtime/doc/adr/runtime-start/033-a-deletion-is-journaled-item-by-item.adoc`
- `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- `doc/specification/timeouts/03-retention-harness-config.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanCounters.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanCountersTest.java`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/PlanChatApply.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/PlanChatApplyTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/TaskProtocolRevisionTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RevisionWindow.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/RevisionWindowTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/RevisionWindowEngineTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/InstanceComposition.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/InstanceVersionEngineTest.java`
- `pm-core/src/main/java/de/planmarshall/core/queue/SecretRedactor.java`
- `pm-core/src/test/java/de/planmarshall/core/queue/SecretRedactorTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerActivityPump.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerActivityPumpTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobLog.java`
- `pm-workflow/doc/developer/workflow-chat.adoc`
- `pm-workflow/doc/developer/workflow-engine.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `pm-workflow/doc/adr/workflow-chat/005-a-chats-revision-is-checked-at-its-accept-queued-and-applied-at-the-boundary.adoc`
- `pm-workflow/doc/adr/workflow-engine/042-the-engine-clears-a-queued-revision-where-the-plan-leaves-its-window.adoc`
- `pm-core/doc/adr/core-queue/016-a-held-task-withdrawn-by-a-revision-falls-back-with-plan-revised.adoc`
- `pm-core/doc/adr/core-store/175-the-status-says-that-the-plan-left-its-run-without-landing.adoc`
- `pm-core/doc/adr/core-build/009-the-redactor-shapes-the-diagnostic-redaction-and-the-input-bounds.adoc`
- `doc/specification/phase-workflows/08-dynamic-re-planning.adoc`
- `doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: `EpicIdentityActs`, `CleanupCheck`, `workflow-epic.adoc`, `workflow-chat.adoc` and State Catalogue 09 with `PLAN-CL-108`; `WorkerActivityPump`, its test and guide and `workflow-epic.adoc` with `PLAN-CL-110`; State Catalogue 18 and `workflow-epic.adoc` with `PLAN-CL-113`; the owed register with every plan. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-116-the-letters-of-an-epic-and-the-report-of-an-end.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
