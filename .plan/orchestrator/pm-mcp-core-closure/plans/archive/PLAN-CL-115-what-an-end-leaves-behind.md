# PLAN-CL-115: What an end leaves behind: workers, reports, ended epics, the time of a wait and the reading of a forge

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to eight deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R14 and R15: engine code and trust boundaries.)

Plan parameters:

- R06 developer documentation: `workflow-plan.adoc`, `workflow-epic.adoc`, `workflow-task.adoc`, `workflow-chat.adoc` and `workflow-primitive.adoc` of `pm-workflow/doc/developer/`, `runtime-worker.adoc` of `pm-runtime/doc/developer/`, `core-store.adoc` of `pm-core/doc/developer/`, `provider-gitlab.adoc`. ADRs only for a design decision the constraints below do not settle.
- R12 log message holder: `WorkflowLogMessages` and `RuntimeLogMessages`, if no record fits.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

PLAN-CL-13, PLAN-CL-111 and PLAN-CL-112 landed on 2026-12-27. Their own clauses are built; what they rest on has gaps, most of them older. A plan without a worktree keeps its worker when it ends, an abort can lose its report, a released epic is missing from the ended work, some waits are dated or counted wrongly, and a forge can hide a changed file or refuse the project's own issue.

## Provenance

- `landings/PLAN-CL-13.md` majors M1 to M5, `landings/PLAN-CL-111.md` majors M1 to M3, `landings/PLAN-CL-112.md` major M1, with the minors each deliverable names; merge commits `9773083d5`, `c39000e9a`, `6189ee934` and `2d3784973`. Every major was re-read by the orchestrator on 2026-12-27.

## Deliverables

Four deliverables, one pull request, one commit per deliverable, in this order. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **An end reaches every worker of its plan, and its report is never lost (tests first, R10, R14, R15).** (a) Verify first: re-read `PlanWorkerEnding` (`serves`, `epicTask`), `SupervisorCalls.planPaused`, `WorkerGeneration` (`planId`), `ChatWorkerBinding.start`, `EpicCancel.integrityAbort`, `EpicRelease` (how it makes a report good), `EpicTerminal`, `PlanEndActs` (`end`, `completeRelease`, the order of archive and `endWork`), `LifecycleGate.decideLanding`, `ShortLanding`, Phase Workflows 03 (when the worktree is made), Model Work 04 (where a worker runs before it) and ADRs `runtime-worker/045` and `workflow-epic/019` at the head of `main`. (b) A plan's worker that runs without a worktree, in refine and outline or for the plan's chat, is found by the scope of the task it holds (a chat: the last one it served), as an epic's worker is since PLAN-CL-13. Today only a generation with a `planId` is found, so a cancel or a release reports the plan ended while its worker runs on. The pause at once uses the same rule and still spares the chat. (c) A repeated integrity abort of an epic that ended `cancelled` in `epic.aborted` makes the withdrawal and the report `epic.ended` good, once, as `EpicRelease` does; today an unreadable queue record loses the report for good. The operator's end of a plan makes `plan.ended` and the end of its lesson claim good the same way. (d) A plan whose archive is refused still ends its tasks and workers in the same call. (e) `decideLanding` looks at the running release first and reads the enrolment after it, so no landing is admitted into a project released in between. (f) The owed rows say that an opening asks the gate under the workspace lock, and that an epic whose end was written is settled again at the start of the daemon.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The end of an epic is read where it was written, and two epics never share their letters (tests first, R10, R14).** (a) Verify first: re-read `EndedWork` (`items`, `endedEpics`), `EpicCoreReader.ended`, `EpicTime.endOf` (which does it right), `EpicTerminal`, Filesystem Layout 03 § _Enumeration_, Runtime Model § Ended Work, `EpicIdentityActs` (`setAtStart`, `ProjectEpic`, `changeInSettings`), State Catalogue 09 (`start.create-scope` for an epic) and ADRs `workflow-epic/013`, `workflow-epic/019` and `core-store/165` at the head of `main`. (b) A released epic and one aborted for a breach have no `archived_at` in their ledger, which the release must not touch. The list of ended work and the chat's core take the outcome and the instant from the epic's machine status where the header has none. Today the list leaves such an epic out, and its chat says that it is active. (c) The owed row on the header lookup says what the reader does by itself. (d) Two starts of an epic can choose the same letters, because neither sees the other. The pair is checked again in the creation, under one lock of the project, and a pair taken meanwhile refuses the creation with the reason the mark's own act gives; nothing is written. State Catalogue 09 and the owed row name the check, and that two changes in the settings are made one after the other.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **Where the time went, for every wait that has a record (tests first, R10).** (a) Verify first: re-read `PlanNeedsOperator.classifyPlan`, `OpenDecisions.deliveredAt`, Store Schemas 14 § _Delivery_, Runtime Model § What Needs the Operator, `PlanEndActs.endedStatus`, `PlanActivityActs.start` (how it closes the row of a pause), `HoldActs.appendWaitRow`, `PlanTimeReading` (`standing`, `isRecorded`, `reasonOf`), `WorkflowEngine.waitReasonOf`, `CatalogueWaits`, Timeouts 01 (`replan.await-prerequisite`) and `PM-WATCH-STORE-70` at the head of `main`. (b) A decision waits for the operator since the `delivered` line of its revision in force, as the list of open decisions says, and not since it was asked. A decision that is not delivered yet is not one of the operator's; the summary and the list agree. (c) The end of a plan closes the row of a pause and of an integrity hold in its own transaction. Today that time counts as `runtime` or `build` in the report. The Known Limit goes. (d) The builds of composite states (`execute.verify-sweep`, `land.verify-sweep`, `finalize.pre-push-quality-gate`) and the gathering of a remediation have no writer: the owed row and the watch item name them, beside the six reasons they list. A row is recognised as the engine's by more than its reason, so a row another writer adds for one job of a composite does not make the rest of the state count as recorded. An open composite counts from the start of its job, and the time before it is `unmeasured`. (e) A breach raised after the end of a plan gives no wait. (f) The watch item no longer names `replan.await-prerequisite`, which Timeouts 01 binds to a settled job. The owed row on the wire form lists what the form has no place for: a wait without a group, the nodes of an unmeasured wait, the kind of a subject, and a plan that waits for something its state does not tell; and that `PlanFacts.now` must be filled. `PM-WF-14` in `Traceability.adoc` names `RunningWork`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **A forge is read by its own rules, also a self-hosted one, and a list it cut is never complete (tests first, R10, R15; security).** (a) Verify first: re-read `GitLabClient` (`CHANGES_COUNT_CAPPED`, `mergeRequest`, `mergeRequestDiffs`), `GitLabCiProvider`, the same reads of GitHub and Forgejo, `PullRequestFlags`, `StartSources` (`forgeOf`, `Repository`, `ResolvedReference`, `names`, the resolution of a number and of a URL), `SourceUrl`, `ForgeUrl`, Domain Extensions 06 § _Derived Providers_ (`ci_provider`), State Catalogue 09 (`source-<kind>.failed`, `source-pr.observe`) and `workflow-primitive.adoc` at the head of `main`. (b) GitLab writes `<n>+` as `changes_count` for every overflow of its limits (files, lines or bytes; its own `diff_collection.rb`) and leaves it empty while it still counts. The adapter knows `1000+` alone, so a merge request cut at 87 files reads as complete, and a changed instruction file behind the cut raises no flag. Only a plain number that is not greater than the number of entries read is complete; every other answer is `PROVIDER_RESULT_CAP`. The guide says so. (c) The project's own forge comes from its derived provider and not from the host name, so that a project on a self-hosted GitLab or Forgejo can start from its own issue or pull request, by number and by URL. A URL of another unknown host stays what it is today. The comparison of the answered reference uses the same forge. (d) The closed causes of the State Catalogue list what the start answers, `grant_missing`, `not_readable` and the four causes of a URL included. (e) A flagged source whose `flagged-changes.json` is damaged is answered as a changed file and can not be accepted.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A cancel and a release each end a plan's worker that runs in the project checkout, and the worker of the plan's chat; controls: a worker of another plan and one of an epic go on, and a pause at once spares the chat. An integrity abort beside an unreadable queue record reports `epic.ended` once after the record is repaired and the abort repeated, and a third call reports nothing; the same for `plan.ended`. A plan whose archive is refused has no open task and no worker after the first call. A landing that read the enrolment before a release ended is refused. (2) A released epic and one aborted for a breach are in the list of ended work with outcome and instant, and the chat's core says the outcome; control: an archived epic reads as before. Of two starts with the same letters the second creation is refused and writes nothing; control: other letters pass. (3) A decision asked at 10:00 and delivered at 10:20 waits since 10:20 in the summary and in the list, a revised one since its last delivery, and an undelivered one is in neither. A plan cancelled in a pause of three days reports three days `paused`; one cancelled in an integrity hold reports the hold as the operator's; the groups still add up to the span. A row of one job in a composite leaves the rest of the state `unmeasured`; a breach after the end adds no reason. (4) `87+`, `3000+`, an empty and an absent count, and a number above the entries read are each a cut list, and the start flags it; control: `3` with three entries is complete. A project on `gitlab.example.com` starts from its own issue by number and by URL, and one on a self-hosted Forgejo from its own pull request; an answer that names another repository is still refused. A damaged `flagged-changes.json` refuses the acceptance.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-27):** a plan's worker is found by its task as an epic's is, because the worktree does not exist before Phase 5 (~90 %). A lost report is made good by the repeated act and not by a new store (~82 %). An undelivered decision is left out of the summary, because the list of open decisions leaves it out and nothing waits for the operator yet (~76 %). The rows of a pause and of a hold are closed in the end's transaction, as the start closes one (~88 %). The builds of composite states stay the assembly's to record, because it runs their jobs (~75 %). An unknown or missing count is a cut list, because the hold must not depend on when GitLab has finished counting (~88 %); the operator can still accept what was shown. The pair of an epic is checked at the creation as `enrol` does it for a project (~78 %).
- Out of scope: the wire form of the time (plan-marshall-documentation), the writers of the six reasons and of the composite builds (`owed-outside.adoc`), the restore of a released project.
- **Operator decisions owed (R07):** none.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards).
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `PlanWorkerEnding.serves` compares `planId` alone for a plan, and `WorkerGeneration` allows a `planId` only with `PLAN_WORKTREE`.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: PlanWorkerEnding `serves`; WorkerGeneration:84; SupervisorCalls:295
- OBSERVED: `integrityAbort` commits, then withdraws and reports, and a repeated call is refused `already_ended`.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: EpicCancel:214-245; EpicCancelTest `integrityAbortEndsTheWorkersBesideAnUnreadableTask` expects no report
- OBSERVED: `EndedWork.items` leaves out an epic without `archivedAt`, and `EpicCoreReader.ended` reads the header alone.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: EndedWork:173, :318; EpicCoreReader:126-137; EpicTime:108 falls back
- OBSERVED: `PlanNeedsOperator` takes `since` from the first `asked` line; Store Schemas 14 and `OpenDecisions` take the `delivered` line.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: PlanNeedsOperator:208-222; OpenDecisions:254-270; Store Schemas 14:139
- OBSERVED: `endedStatus` clears `pause` and `pendingCondition` and writes no wait row.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: PlanEndActs:460-487; Store Schemas 05:74 names it a known limit
- OBSERVED: `waitReasonOf` answers no reason for a composite job that awaits neither the time nor a waiver.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: WorkflowEngine:1480-1490; CatalogueWaits:48-50
- OBSERVED: The adapter knows a cut list by `changes_count` equal to `1000+` alone.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: GitLabClient:83, :555; provider-gitlab.adoc:96, :114-119
- OBSERVED: `forgeOf` knows three hosts and answers the host name for every other one.
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: StartSources:1144-1156; `names` at :752
- HYPOTHESIS: `delivered` lines exist for the question classes `setup` and `ask` as they do for a decision; confirm at Store Schemas 14, else only a decision changes its instant.
- HYPOTHESIS: the caller of `StartSources` knows the project's derived provider; confirm at the input records and name what the owed row must hand in.
- HYPOTHESIS: the `/diffs` list of GitLab names no file behind an overflow by lines or bytes; confirm at GitLab's documentation.

## Expected Surface

- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/PlanWorkerEnding.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/PlanWorkerEndingTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/SupervisorCalls.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/SupervisorCallsTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicCancel.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicCancelTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/PlanEndActs.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/PlanEndActsTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/LifecycleGate.java`
- `pm-core/src/test/java/de/planmarshall/core/store/LifecycleGateTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/land/ShortLanding.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/land/ShortLandingTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/EndedWork.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/EndedWorkTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/EpicCoreReader.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicIdentityActs.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicIdentityActsTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanNeedsOperator.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanNeedsOperatorTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanTimeReading.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanTimeTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CatalogueWaits.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/CatalogueWaitsTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/HoldActs.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/HoldActsTest.java`
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabClient.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabClientTest.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabCiProviderTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartSources.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/StartSourcesTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/StartSourceFetchTest.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/SourceUrl.java`
- `pm-core/src/test/java/de/planmarshall/core/spi/SourceUrlTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/screening/SourceScreening.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/screening/SourceScreeningTest.java`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-workflow/doc/developer/workflow-task.adoc`
- `pm-workflow/doc/developer/workflow-chat.adoc`
- `pm-workflow/doc/developer/workflow-primitive.adoc`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-providers/pm-provider-gitlab/doc/developer/provider-gitlab.adoc`
- `pm-core/doc/adr/core-service/003-a-summary-says-since-when-its-oldest-item-waits.adoc`
- `pm-workflow/doc/adr/workflow-plan/047-where-the-time-of-a-plan-went-is-one-computed-answer.adoc`
- `pm-runtime/doc/adr/runtime-worker/045-an-epics-worker-is-found-by-the-scope-of-its-queue-task.adoc`
- `pm-workflow/doc/adr/workflow-epic/019-a-released-epic-turns-terminal-in-the-machine-store-alone.adoc`
- `doc/specification/store-schemas/05-metrics-and-quality-report.adoc`
- `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- `doc/implementation-watch/store-schemas.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: `workflow-epic.adoc`, `EpicIdentityActs` and State Catalogue 09 with `PLAN-CL-108`; `workflow-epic.adoc` and the worker's guide with `PLAN-CL-110`; `core-store.adoc`, `ShortLanding.java` and `workflow-epic.adoc` with `PLAN-CL-113`; the owed register with every plan. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-115-what-an-end-leaves-behind.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
