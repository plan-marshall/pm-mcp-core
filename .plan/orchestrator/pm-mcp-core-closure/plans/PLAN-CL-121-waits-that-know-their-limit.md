# PLAN-CL-121: Waits that know their limit

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to eight deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R03 and R04 as well, for deliverable 2; R10: a test holds a list of the specification as a literal; a changed section and that literal are changed together. "Tests first" in a deliverable means: every claim is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `workflow-finalize.adoc`, `workflow-plan.adoc`, `workflow-task.adoc`, `workflow-report.adoc`, `workflow-engine.adoc` and `workflow-diagram.adoc` of `pm-workflow/doc/developer/`, `provider-http.adoc`, `core-store.adoc`, `core-queue.adoc` and `core-profile.adoc`, `runtime-worker.adoc` and `runtime-launch.adoc`. ADRs: new ones in `workflow-finalize`, `runtime-worker` and `core-store`; amend `workflow-engine/042`.
- R12 log message holder: `RuntimeLogMessages`, next free identifiers.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

Four waits decide too early or never. A CI run that has not started yet is taken for a failed one and starts a repair of a defect that does not exist. A forge's second limit, told by its text alone, reads as a missing permission. An account at its usage limit counts as a broken worker until the role is shut. And a report once read can never be marked unread. The plan is also the shared place for later leftovers on waits and reports; deliverables 5 and 6 take what the landings of PLAN-CL-117 and PLAN-CL-118 left, and deliverable 7 what the document reviews of 2026-12-27 to 2026-12-29 say about waits and the code does not do.

## Provenance

- Deliverable 8: the analysis of PLAN-CL-120 (`landings/PLAN-CL-120.md`), read at `614279637` on 2026-12-30.
- Message `t3-code-ingestion-2026-12-28-001` (points 3, 4, 7 and 8); the operator decided every point on 2026-12-28 (#1328). Package `doc/plans/worktree-build-and-wait-gaps.adoc`, tasks 5, 6, 9 and 10. The sections it links are the only statement of each rule.
- `landings/PLAN-CL-117.md`: false statement 1, minors 1 and 3, the unstable test (deliverable 5). `landings/PLAN-CL-118.md`: false statements 1 and 2 (deliverable 6), the audit record nothing writes (deliverable 3 g).
- The document reviews #1305 of this repository and #303 of plan-marshall-documentation (its decision D2: the order of the open waits, the closed kinds of a subject, one wait per reviewer), compared with the code by the orchestrator on 2026-12-29 at `42d35319c` (deliverable 7).
- plan-marshall-documentation #309 (`cfcf636`), decided by the operator on 2026-12-29: `unmeasured.nodes[]` and `unmeasured: true` in `now`; the message `doc-review-2026-12-29-001` (pm-mcp-core #1348), checked against the code at `3343202a4` (deliverable 7 (c), (f) and (h)).
- Read for this cut at `8d15d4173` by a read-only sub-agent; the claims below were re-read by the orchestrator.

## Deliverables

8 deliverables, one commit per concern, in this order.

1. **A CI run that starts late is no CI failure (tests first; `PM-WATCH-PHASE-137`).** (a) Verify first: re-read Timeouts 01 (_CI start window_), Hypermedia Format 03 (row `not_triggered`), `CompositeWaitEvaluator.evaluate` and its `Input`, the status member `branch_pushed_at`. (b) `Input` carries the instant of the push of the head that was read, and the instant of the read. Within 900 s of the push a read without any run keeps waiting, `no_checks` as well as `not_triggered`; at the end of the window it is the failure it is today. (c) The push counts only where its commit is the head that was read; without a recorded push the window is closed. (d) `branch_pushed_at` gets a typed read, and the register says who fills the input.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A rate limit told by its text alone (tests first).** (a) Verify first: re-read Timeouts 03 (_Provider rate-limit reset instant_), `HttpClient.isRateLimited` and `resetAt`, `GitHubClient`'s use of the outcome. (b) A `403` whose error message names a rate limit or the abuse detection mechanism, compared without case over a bounded part of the message, is `RATE_LIMITED` with the time of the answer plus 60 s. The text is used for nothing else. Every other `403` stays a missing permission. (c) Timeouts 03 says for such an answer that carries a reset header beside a rest of requests which of the two instants holds.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **A role at the usage limit of its harness waits for the reset (tests first; `PM-WATCH-DISP-91`).** (a) Verify first: re-read Model Work 03 (_Usage-Limit Hold_), Harness Profiles 01 (_A Usage Limit_), Timeouts 04 (_Usage-limit hold_), the start-failure guard as PLAN-CL-118 (#1334) left it, `SupervisionPass`, `WorkerEnding`, `QueueTaskRecord.AttemptEnd`, `TaskProtocol`. (b) The profile member `headless.usage_limit`, optional, so that the shipped profiles stay valid. (c) At the end of a worker without a result the last such line of its output is read; a refusal with a reset time that lies ahead and within the bound holds the role on that harness. (d) The hold: no worker of the role starts there, the end counts nothing in the guard, the attempt ends in a value that spends no re-offer, no task is closed for it, a vote still ends at its deadline. From the reset on one worker is the probe; its first call ends the hold, a later reset renews it, every other end ends it and is handled as it is. A changed configuration of the role and a new enrolment end it at once. It is held in memory. (e) The audit log records it, and the assembly can read the hold with its reset time and the harness's own text. (f) The guide (`runtime-worker.adoc`) and the Javadoc of `StartFailureGuard` no longer name the gap PLAN-CL-118 left open. (g) Store Schemas 12 names an audit record `worker_starts_stopped` for a role the guard stops, and nothing writes it: the guard writes it where its hold begins, with the members the text lists.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-logging, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **A report can be marked unread again (tests first).** (a) Verify first: re-read Store Schemas 12 (_Report Journal_), `ReportJournal` (the fold, `markRead`, the rewrite of the cleanup), `ReportEvent`, `ReportMarking`, ADR `core-store/110`. (b) The event `unread` with the ids, the channel and the device; the state of a report is that of its last event, and one taken back counts for the cleanup as never read. An id that is unknown or deleted is passed over, one that is unread already writes nothing. (c) The schema changes under its version. (d) The service offers it beside the marking; the route is the assembly's.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **What PLAN-CL-117 left (tests first where code changes).** (a) Workflow DSL 03 (_Fallback end_) says that the engine records every begun, unsettled step `failed`; it says whose it is, as ADR `workflow-engine/042` and the register do. (b) A composition refused at the entry of a state that waits for the operator is asked for again like every other: such a state only rests today. Where the verifier can show that no server event enters such a state, that is said in ADR 042 and in the Javadoc of `InstanceComposition` instead, with the check. (c) The Mermaid diagram and the text table show the configuration clause of a guard, as the table in AsciiDoc does. (d) `JGitOperationsLeftoverTest.unstageReadsTheFileOfAnAssumedEntry` no longer rests on the length and the timestamp of a generated text; the cause is shown first, by a text of the same length written in the same instant.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **What PLAN-CL-118 left (tests first where code changes).** (a) Model Work 08 and State Catalogue 09 (_Starting an epic from the clients_, the sentence on a ledger without machine scope) call an epic adoptable when its directory holds no `status.json`; they add "and no tombstone `deleted.json`", as the re-check of the adoption and ADR `workflow-epic/013` have it. (b) A deletion that stopped behind its tombstone leaves the status beside it. `EpicRelease.release` and `EpicCancel.integrityAbort` read the status alone and settle that end again, while the register says that behind the tombstone no repeat finds an end. They ask for the tombstone first, as `EpicArchiveLedger.settleTerminal` does, and are refused `unknown_scope`; where a caller needs another answer, the register's sentence says what holds instead.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

7. **What the reviewed documents say about waits (tests first).** (a) Verify first: re-read Hypermedia Format 03 (_Short-Circuit Matrix_, the rows `all_green` and `findings_open`), the Runtime Model of plan-marshall-documentation (`02-local-api-resources.adoc#plan-time`, fetched from its `origin/main`), Store Schemas 05 (_Open Waits_), `CompositeWaitEvaluator.passedCi`, `PlanTimeReading`, `PlanTime.OpenWait` and `PlanTime.Subject`, ADRs of `workflow-plan` on the time. (b) Without a required review bot and with an open finding of an optional one, the composite wait ends `findings_open` and not `all_green`. (c) An `overdue` hold adds no open wait any more; it stands in `needs_operator` alone. A condition the server remedies by itself adds none either: it is no hold, and its reason is no wait reason. So every open wait has a group, that of its reason, and `OpenWait.group` is no longer absent. The open waits keep their order, the group first and then the older one, over the whole list, so that the first one is always the wait whose group counts now. (d) The kind of a subject comes from the closed list of the contract (`task`, `job`, `decision`, `hold`, `pr`, `reviewer`, `plan`, `lease`, `provider`, `state`, `machine`), as a type and no text: a blocking hold is a `hold`, a waiver request a `decision`, a state without a better subject a `state`. A subject may carry a display name. (e) A wait of the reason `review_bot_window` gives one open wait per awaited reviewer, with its name; where the state of the plan does not name them, it stays one wait, and the register says who hands them in. (f) `PlanTime.Now` says whether the plan waits for something no writer recorded: true where the state waits, no open wait is known, for the state or above it, and the present second therefore counts as unmeasured. The row of running work (`RunningWork.PlanEntry`) carries the same, so that such a plan is told apart from one that works. (g) The time of a plan is not changed by it: groups, sums and rows stay. (h) The register: the row "Where the time went: what has no writer, and what the wire form has no place for" keeps the missing writers and loses its four things without a place, which documentation #303 and #309 and this deliverable settle; the row of the wire form names `unmeasured.nodes[]` (`Unmeasured.nodeIds`) and `unmeasured` of `now`, of the row and of `plan.wait_changed`. (i) The Javadoc of `OverdueWaitDetector` no longer says that the specification is silent on its three rules: Timeouts 04 states them, and it names the section.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

8. **What PLAN-CL-120 left at the planning tree (tests first where code changes).** (a) Verify first: re-read Filesystem Layout 01 (_Planning Tree_), Phase Workflows 08 (the follow-up plan of a split), `WorktreeInit` with its `Start`, `EpicQueueRow` (`splitRef`), `PlanningTreeSweep`, `WorktreeRemovals` with ADR `runtime-workspace/002`, `GitMetadataGuard.advance`, `SubprocessJobRunner.occupied` and `isLeft`, and the two rows of `owed-outside.adoc` on the planning tree and on the pool of upstream servers. (b) The plan that a split started has a start of its own beside `AtBase` and `AtSnapshot`: the preserved ref, with the commit it names. Its branch begins there and never at `main_sha`, where the preserved commits would be missing without a word; its planning tree goes as for `AtBase`; a missing ref is a failure of its own. The Javadoc of `AtBase` and the row say which plan has which start, that a plan of the lane `adopt` creates no branch, and who runs the rebase the queue row's schema promises. (c) `PlanningTreeSweep` reports each tree it removed through `WorktreeRemovals`, so that no shared upstream server of that tree goes on; the row of the pool names `PlanWorktrees.discardDetached`, and `runtime-workspace.adoc` no longer calls `WorkerGradingHarness.release` the one removing site of the module. (d) The row of the planning tree also says: who creates or discards a worktree in the process moves the baseline of the git metadata with the guard of the runner, else the next check reads the change as tampering and stops the project; a tree in which a job runs is not discarded, which the runner answers in one question together with the surviving group (today `occupied` knows the group alone); and who maps the lane and the state of a plan to `PlanningWorktreePlan.Need`. (e) `BaseStamp.baseRef` has no caller here, while `workflow-primitive.adoc` and ADR `workflow-execute/003` say that every other step takes its base from it: both say who does and who still has to (`sync-baseline`, the baseline worktree). What of the package's task _The readers of the planning tree_ is work of this repository is built; the rest is named in the register, so that the row can close. (f) Store Schemas 13 lists the planning tree among what the periodic sweep removes, and Identifiers 01, rule 7, names it and says that its sweep reads the plan id from the name and trusts the plan's record alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) with a fixed clock an empty read one second before the end of the window settles nothing and the same read at its end is `ci_failed` with its class; a run inside the window ends it, a second push starts a new one, and the window counts from the push after a restart; (2) a `403` with each of the two texts is a rate limit with an instant 60 s ahead, in any case of the letters; a `403` that names a missing permission stays one, also when the words stand beyond the bound; (3) a refusal two hours ahead and an exit without a result holds the role, closes no task and spends no re-offer, for a worker before its first call, one that holds its task and a `zero_tool` worker; the probe starts at the reset and not before; the same line of a worker that submits, the same reset reported again, a reset that is missing, past or beyond the bound, and a text that only mentions a limit hold nothing; the third start failure in a row leaves one record `worker_starts_stopped`, and the probe that fails leaves none beside it; (4) read, unread and read again fold to read, a report taken back is kept by the cleanup, and a journal written before is read as before; (5) the sentence of Workflow DSL 03 agrees with the ADR; a refused composition at a waiting state is composed after its condition clears, or a check shows that there is none; two links that differ in the clause alone differ in all three forms; the test fails for a text that really is not read; (6) both sentences exclude a deleted epic; a release and an integrity abort behind a tombstone with the status still beside it end no worker, withdraw no task and report nothing; (7) an answered empty set of required bots with one open finding ends `findings_open`, and with none `all_green`; a plan with an overdue wait has that one open wait with its own reason; a plan held by a stall and waiting for CI names the stall first; no subject has a kind outside the list; two awaited reviewers give two waits with their names, and the split of the time is the same with one and with two; an open condition the server remedies, and an overdue hold over unmeasured time, give no open wait; a composite state between two jobs is marked as waiting for something unrecorded, in `Now` and in the row of running work, and the same plan is not marked while its job runs, while it is paused or held, and in a state that waits for nothing; (8) the branch of a plan with a preserved ref starts at that commit and one without starts at `main_sha`, over a real repository; a ref that is gone creates nothing; a listener is told each planning tree the sweep removed and none it kept; the runner's question is answered yes for a running job, for a surviving group and while the tree is created anew, and no otherwise; no sentence named in (c), (e) and (f) contradicts the code any more.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-29):** the window is judged in the evaluator, from two instants handed in, so that a restart changes nothing (~80 %). Without a recorded push the read is judged as today, because an open window without a beginning would never end (~80 %). The message of the forge is read from the member `message` of its answer (~75 %), and for a limit told by its text the 60 seconds hold even beside a reset header, which then speaks of another limit (~65 %; the run may show otherwise from GitHub's documentation). The usage line is read once, from the output at the end of the worker, and not while it runs, because the line alone ends no worker (~80 %). An end at the limit is no start failure (~90 %). A report that is unknown is passed over and not refused, as the interface of the documentation has it (~90 %).
- **Settled for deliverable 7 (Orchestrator, 2026-12-29):** the wire contract of the documentation is newer than our answer of 2026-12-27 to the clients (one line for several reviewers) and was decided by the operator, so it holds (~90 %). `finalize.concurrent-wait` keeps its one wait `ci`, because the contract splits the reviewers of `review_bot_window` alone (~85 %). The address stays what the engine knows; the path of a resource is made by the assembly (~80 %). The message `doc-review-2026-12-29-001` calls the wait without a group and the kinds of a subject undecided; both follow from the contract as #303 left it, which has a closed list of kinds and a group on every wait (~85 %). A condition the server remedies is left out and not given a group, because the contract gives an open wait to the three blocking holds alone (~80 %).
- **Settled for deliverable 8 (Orchestrator, 2026-12-30):** the preserved ref is a start of its own and not a use of `AtSnapshot`, whose planning tree stays by design (~85 %). The baseline of the git metadata is the assembly's to move, because the ports run no job of the runner; this plan only says it and offers the call (~75 %).
- **The fixture of the usage limit:** no recorded output of a limited account exists. The tests use a line built from the specification's description and say so; the profile's declaration for `claude` stays provisional and is pm-mcp-clients'. Nobody provokes a limit for it.
- **Operator decisions owed (R07):** none.
- Out of scope: what fills the input of the composite wait, the route `reports/unread`, the display of the hold (`owed-outside.adoc`); the errors GitHub's GraphQL answers with status 200; the tasks PLAN-CL-120 has built. The package's row stays `open` until its last task has landed; whichever plan lands last closes it.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards). A new schema adds its line.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test opens a document R10 names.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `CompositeWaitEvaluator.evaluate` turns `NOT_TRIGGERED` into a CI failure at once, and its `Input` carries no instant.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: CompositeWaitEvaluator.java:503
- OBSERVED: `CompositeWaitEvaluator.passedCi` answers `NOT_CONFIGURED` with `all_green` and does not read the open findings there.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: CompositeWaitEvaluator.java:525
- OBSERVED: `PlanTime.Now` holds the node, the instant of its entry and the waits, and is the same for a state that works and for one that waits for something unrecorded; `RunningWork.PlanEntry` takes the first wait from it alone.
  - verdict: corroborated | checked_at: 3343202a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: PlanTime.java:162; RunningWork.java:151, :293; PlanTimeReading.java:318-324
- OBSERVED: `PlanTimeReading.holds` adds every other open hold behind the sorted waits, and the subjects carry the kinds `condition`, `waiver_request` and `node`, which the contract does not know.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PlanTimeReading.java:159, :272-291, :330
- HYPOTHESIS: the state of a plan or its review records name the reviewers a rate window is waited for; confirm at `ReviewParticipationRecord` and the state `finalize.review-window-wait`.
  - verdict: unverifiable | checked_at: 42d35319c | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: neither WorkflowStatus nor the plan package names them; read at outline
- OBSERVED: `HttpClient.isRateLimited` reads the status and two headers and never the body.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: HttpClient.java:283
- OBSERVED: `usage_limit` occurs in no main source and no schema, and `AttemptEnd` has thirteen values, none of them for it.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: no usage_limit in pm-*/src/main; StartFailureGuard.java:51 names the gap
- OBSERVED: `report-event.schema.json` admits `report`, `read` and `deleted`, and `ReportJournal.markRead` refuses an unknown id.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: report-event.schema.json:14
- OBSERVED: `EngineWalk.resume` lets a state with links or a question rest and enters no composition there.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: EngineWalk.java:109, EngineWalk.java:214, StatePassage.java:201
- OBSERVED: `StateTransitions.Edge.guard` gives the expression without the clause, and the text table and the Mermaid diagram print it.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: StateTransitions.java:315
- OBSERVED: Workflow DSL 03 says that the engine records the begun steps `failed` at the entry of the hand-back.
  - verdict: corroborated | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: workflow-dsl/03:310
- HYPOTHESIS: the output of a worker is still readable at its end for the last usage line, after its bound; confirm at the job log and `WorkerEnding`.
  - verdict: unverifiable | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: needs the worker output path; read at outline
- HYPOTHESIS: no server event of the composition enters a state that waits for the operator; confirm over Workflow DSL 09 and the state catalogue.
  - verdict: unverifiable | checked_at: 4b2c0ac2b | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: needs a pass over the state catalogue; deliverable 5 (b) makes it
- OBSERVED: `WorktreeInit.Start` permits `AtBase` and `AtSnapshot`, and its Javadoc calls `AtBase` the start of every plan but one of the lane `land`; the schema of the queue row lets the plan of a split begin from its preserved ref.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: WorktreeInit.java:73-81; queue-row.schema.json:54; owed-outside.adoc:1852
- OBSERVED: `PlanningTreeSweep` removes a tree and tells `WorktreeRemovals` nothing.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: PlanningTreeSweep.java:97; ADR runtime-workspace/002:48
- OBSERVED: `GitMetadataDigest` reads every record below `.git/worktrees`, and the runner alone advances the baseline.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: GitMetadataDigest.java:264; SubprocessJobRunner.java:2195
- OBSERVED: `BaseStamp.baseRef` has no production caller.
  - verdict: corroborated | checked_at: 614279637 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: BaseStamp.java:75, no other hit in pm-*/src/main

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/CompositeWaitEvaluator.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/CompositeWaitEvaluatorTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReportEvent.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReportEventCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReportJournal.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkerState.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkerStateCodec.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReportEventCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReportEventSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReportJournalTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReportJournalRewriteTest.java`
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/ReportEventGenerator.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/report-event.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/store/job-record.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-providers/pm-provider-http/src/main/java/de/planmarshall/provider/http/HttpClient.java`
- `pm-providers/pm-provider-http/src/test/java/de/planmarshall/provider/http/HttpClientTest.java`
- `pm-providers/pm-provider-http/doc/developer/provider-http.adoc`
- `pm-core/src/main/resources/de/planmarshall/core/profile/harness-profile-v1.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/queue/queue-task.schema.json`
- `pm-core/src/main/java/de/planmarshall/core/queue/QueueTaskRecord.java`
- `pm-core/src/test/java/de/planmarshall/core/queue/QueueTaskRecordCodecTest.java`
- `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/launch/HeadlessBlock.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/launch/HeadlessBlockTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/UsageLimitLine.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/UsageLimitHold.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/SupervisorEnvironment.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/SupervisionPass.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerEnding.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/EndCause.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/StartFailureGuard.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/StartFailureGuardTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/UsageLimitLineTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/UsageLimitHoldTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/SupervisionPassTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerEndingTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerSupervisorStartFailureTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/TaskProtocolReOfferTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/ReportMarking.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/ReportService.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/ReportServiceTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/EngineWalk.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/StatePassage.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/InstanceVersionEngineTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/InstanceComposition.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicRelease.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicCancel.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicReleaseTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicCancelTest.java`
- `doc/specification/model-work/08-epic-coordination.adoc`
- `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanTime.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanTimeReading.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanTimeTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/RunningWork.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/RunningWorkTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/WaitSlicesTest.java`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/StateTransitions.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/AsciiTableRenderer.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/MermaidRenderer.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/diagram/WorkflowDiagramGeneratorTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsLeftoverTest.java`
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-workflow/doc/developer/workflow-task.adoc`
- `pm-workflow/doc/developer/workflow-report.adoc`
- `pm-workflow/doc/developer/workflow-engine.adoc`
- `pm-workflow/doc/developer/workflow-diagram.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-core/doc/developer/core-queue.adoc`
- `pm-core/doc/developer/core-profile.adoc`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `pm-runtime/doc/developer/runtime-launch.adoc`
- `pm-workflow/doc/adr/workflow-engine/042-the-engine-clears-a-queued-revision-where-the-plan-leaves-its-window.adoc`
- `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`
- `doc/specification/workflow-dsl/03-reference-excerpt.adoc`
- `doc/specification/timeouts/03-retention-harness-config.adoc`
- `doc/specification/store-schemas/12-machine-stores.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/implementation-watch/model-work.adoc`
- `doc/plans/worktree-build-and-wait-gaps.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/OverdueWaitDetector.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/WorktreeInit.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/WorktreeInitTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/PlanningTreeSweep.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/PlanningTreeSweepTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/PlanWorktrees.java`
- `pm-runtime/doc/developer/runtime-workspace.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-workflow/doc/developer/workflow-primitive.adoc`
- `pm-workflow/doc/developer/workflow-execute.adoc`
- `pm-workflow/doc/adr/workflow-execute/003-the-branch-starts-at-the-commit-the-plan-was-made-on.adoc`
- `doc/specification/store-schemas/13-leases-integrity-testing.adoc`
- `doc/specification/identifiers/01-general-rules-and-registry.adoc`
- `doc/implementation-watch/filesystem-layout.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-CL-118
- Waits outside this epic: none. PLAN-SE-02 of `pm-mcp-core-shared-engine` landed on 2026-12-30 (#1354 and #1361, `25aecabc7`), and this spec was read again at `614279637`: the entry into a state now stands in `StatePassage.entered`, a waiting state rests in `EngineWalk.resume`, and `WorkflowEngine` holds the public calls and their Javadoc. `EngineImportsTest` refuses an import of `workflow.plan` in the engine; `InstanceComposition` stays in `plan` behind the port `engine.VersionComposition`. The status and the history of every advance are pinned in golden files (`DefaultUnitsAdvanceGoldenTest`): a golden line changes only where a deliverable names the change.
- Overlaps: PLAN-CL-120 and PLAN-SE-02 of `pm-mcp-core-shared-engine` have landed; the engine and its guide with PLAN-SE-03 and PLAN-SE-06 of that epic, which must not run beside this plan; the Mermaid text of a unit with PLAN-SE-07, which follows whatever has landed; `SubprocessJobRunner` and `runtime-job.adoc` with PLAN-CL-124, so one after the other; `WorkflowStatus` and the pins of `pm-core` with PLAN-CL-122; `HeadlessBlock` with its test, the profile schema, `core-profile.adoc` and `WorkerSupervisor` with PLAN-CL-123 and the profile schema with its validator with PLAN-CL-126, so not beside either: one after the other, in any order.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-121-waits-that-know-their-limit.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
