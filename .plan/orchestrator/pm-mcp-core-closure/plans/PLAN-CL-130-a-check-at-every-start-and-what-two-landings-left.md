# PLAN-CL-130: A check at every start, and what two landings left

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to six deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: a test holds a list of the specification as a literal; a changed section and that literal are changed together. "Tests first" in a deliverable means: every claim is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `runtime-launch.adoc`, `runtime-job.adoc`, `runtime-worker.adoc`, `runtime-start.adoc` and `runtime-question.adoc` of `pm-runtime/doc/developer/`; `core-store.adoc` of `pm-core/doc/developer/`; `workflow-epic.adoc`, `workflow-primitive.adoc` and `workflow-chat.adoc` of `pm-workflow/doc/developer/`. ADRs: amend `runtime-launch/019`, `runtime-job/006`, `core-profile/018` and `030`, `workflow-epic/011`, `workflow-primitive/003`, `runtime-start/039`, `runtime-question/009`, `core-build/027`; a new one for the check of `host-tools.json` and only for a decision none of them holds.
- R12 log message holder: `RuntimeLogMessages`, next free identifiers.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

PLAN-CL-123 keeps a worker from replacing a program its harness runs, but only at one of the two places that start a worker, without the seal of the file that names the tools, and with a stage that can pass without having seen anything. PLAN-CL-129 made the identifier of an epic count, and since then one stray file among the archived epics stops every start of a project, while an epic that came with a clone counts as free. This plan closes both, and with them a secret that still reaches the operator's chat when it stands in a line of its own, the largest tool results that are lost, and a stale agreement to a review that ends in an exception.

## Provenance

- The landings of PLAN-CL-123 (#1393, `49f96b9bd`) and PLAN-CL-129 (#1394, `2db5405a4`), read in three layers at `2db5405a4` on 2027-01-02: `landings/PLAN-CL-123.md` (M1 to M6, the false statements) and `landings/PLAN-CL-129.md` (M1 to M6, minors 1 and 3 to 6, the false statements).

## Deliverables

6 deliverables, one commit per concern, in this order.

1. **No worker starts with a program it can replace, whoever starts it (tests first).** (a) Verify first: re-read Harness Profiles 01 (_Helper executables_), Filesystem Layout 02 (the job-private directories), `WorkerSupervisor.startOne` and `helperWritable`, `StageWorkerJobs.start`, `SubprocessJobRunner.launchWorker`, `JobSettlement`, `SettlementStep`, `JobPrivateDirectories`, ADRs `runtime-launch/019` and `runtime-job/006`. (b) The check `helper_writable` is made for every start of a worker, that of a verification stage too, against the write set that start really gets. (c) A helper counts as writable when the declared path, a link on the way to it, or the file it leads to lies in the write set; the same for the executable and a host tool. (d) The settlement step `JOB_PRIVATE_DIRECTORY` removes the directory of a job when the job settles, with its data home and its cache home, follows no link, and leaves it to the recovery as today where the job's processes still run. (e) Tests reach the refusal through the worktree, the temporary directory and a write path of the enrolment, and the removal through the settlement of a worker. (f) Filesystem Layout 02 and Job Runtime 02 name `cache/` beside `data/`; Model Work 04 and the guide's table name `helper_writable` and `helper_tool_missing`, and that the first counts as a start failure.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The machine's host tools are used only behind their seal (tests first).** (a) Verify first: re-read Store Schemas 12 (_Machine host tools_, _Tampered host tools_), `MachineHostTools` with its callers, `HarnessesSidecarCheck`, `EnrolmentSidecar`. (b) Before a launch takes a tool from `host-tools.json`, the file is verified against `host-tools.json.hmac` under the enrolment key, in the form the check of `harnesses.json` has. (c) A file that fails refuses the start of a worker whose profile takes a helper from it with `host_tools_tampered`, and asks for the `security` record `enrolment_tampered`; a worker that takes none starts. (d) The file is read only for a profile that takes a helper from it, and not under the lock of the supervisor. (e) Store Schemas 12 names `rg` among the tools and the exception to the sentence on model jobs; Filesystem Layout 02 names `rg`. (f) The register says who writes the file and its seal and who hands the key and the audit in.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The stages of the verification measure what they report (tests first).** (a) Verify first: re-read Harness Profiles 04 (`paths`, `isolation`, _The record is closed data_), `PathsStage`, `EgressReport`, `StageTask`, `IsolationStage`, `VerificationStages`, ADR `core-profile/018`. (b) The stage plants a text, a file name and a skill that each hold a value made for the run; the worker answers with what it found, and the runtime compares. A value the task itself names proves nothing. (c) The launch of a stage runs with the environment of its task: where the two homes of the started job are not those the stage lists, the stage is `not_measured` and never passes. A home that is a link or is gone is no empty home. (d) The model check is made for each launch of the stage; a launch that reports no model makes the result `not_measured` unless another one differs. The closed results of `isolation` get the model check, and the record takes it. (e) Harness Profiles 04 names the codes `tree_unreadable`, `helper_answer_missing` and `decoy_model_reported` and the new result. (f) The four tests of `landings/PLAN-CL-123.md` that cannot fail are replaced. (g) Statements: that the check mode of `pm-exec` exists and the two pairs are owed (`PM-WATCH-JOB-45`, `SelfCheckResult`, `ConfinementSelfCheck`, `runtime-job.adoc`), that a `StageTask` carries an environment; the register says who writes the fixture and in which order `pm-exec`, the profiles and the assembly change.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The identifier of an epic is taken where the epic is, and nowhere else (tests first).** (a) Verify first: re-read Phase Workflows 01 (_No Reuse While Live, Archived, or Staged_), State Catalogue 09 (`start-epic.adopt`, `start-epic.ready`), Filesystem Layout 01 (the shared epic worktree), `EpicLedgerResolver.lookupArchivedDirectory` with every caller, `PlanLocation`, `ProjectLocation`, `StartGate.RecheckInput`, `EpicIdentityActs.writeAtCreation`. (b) A plain file among the archived epics is no epic. Any other entry that cannot be read takes the identifiers its name can stand for (`<epic_id>-<date>`) and no others, and the refusal names the entry. (c) Without the shared epic worktree, a directory of that epic in the checkout (`.marshall/epics/`, `.marshall/archived-epics/`) makes the identifier taken; Filesystem Layout 01 says so beside its rule on reads. (d) The start of an epic names an identifier, or says that it adopts one; without either the re-check refuses. (e) An epic whose machine directory holds neither `status.json` nor a tombstone is read from its ledger, as State Catalogue 09 has it. (f) A creation repeated after a stop finds its own ledger and goes on, and is not offered a second name; how it is told from another epic, the outline decides. (g) Statements: Phase Workflows 01 and the Identifier Registry say the same about when a staged row is checked; `start.ready` names the plan whose name an epic has; `core-store.adoc` and `StartGate` describe plans and epics.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
5. **A review answers a stale act with `conflict`, and a withdrawn drain is silent (tests first).** (a) Verify first: re-read `ReviewCommit.commit`, `requireStoredRevisionMatches`, `requireStoredDraftMatches`, `ReviewDraft.propose`, `ReviewProposals`, `RuntimeDrain.pollRunning` and `withdraw`, ADRs `workflow-epic/011`, `core-store/187` and `runtime-start/039`. (b) Whether the agreement is the stored draft, or the one that was committed, is decided before anything of its content is checked; so a stale one is a `conflict` also with a `promote`, and a repeated commit is done. (c) `propose` refuses `move_to_watches` in a review of the watches. (d) Tests: a second proposal over an open one, an answer to another change than the stored one, a commit while a change waits, and that the role's proposals keep a waiting change. (e) No announcement of a drain begins once a withdrawal is accepted. (f) ADR 011 says what 187 and the code do; the statements on a participant that blocks, on the covered watcher (ADR 035) and on the pointer of a refused member (ADR `runtime-question/009`, `AnswerBodyReader`) become true.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
6. **A secret at the start of a line or a block is masked, and a large result is measured (tests first).** (a) Verify first: re-read State Catalogue (_The Reply as It Is Written_), `SecretRedactor.redactTextParts` and `redactGrowingParts`, `ChatReply.text` and `textBlocks`, `ActivityEventMapper.parseObject`, `JsonDocument`, and the bound the log reader sets to a line. (b) A label at the start of a line of a reply is found although the line before had no end, and the reply is shown as today. (c) A label at the start of a block or a line whose value goes on in the next one is masked with its whole value; a value below the shortest length counts with its continuation. What the masking cannot know is said where it is promised. (d) A line of the worker up to the bound of the log reader is mapped, so a tool result above 64 KiB has its entry with its size and its failure flag, and its changed files are looked for; where a bound remains, Harness Profiles 01 names it. (e) `wholeText` goes, with its tests moved to what production calls. (f) The register tells pm-mcp-clients every pointer of `claude` that changes with `blocks` (the text and the two call ids as well), and Harness Profiles 01 no longer speaks as if the shipped profile had them. (g) The time test asks for less than three times the time at twice the lines, in a form that is stable on a loaded machine, and the split tests ask that no piece of the secret stays. (h) `workflow-chat.adoc`, ADRs `core-profile/030` and `core-build/027` and the Javadoc of `feedReply` say what happens.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) a worker of a verification stage whose harness lies in its write set is refused `helper_writable` and runs nothing; a helper that is a link in a write path of the enrolment is refused, whatever it leads to; a write set made by the worktree, by the temporary directory and by the enrolment each refuses; after a worker has settled its job-private directory is gone without a restart, and a directory with a link out of it loses the link alone; (2) a `host-tools.json` with a changed path and a changed digest refuses a worker that takes `rg` from it with `host_tools_tampered` and one `security` record, and a worker that takes none starts; (3) a worker that answers without having searched fails the stage, in a test that gives every word the task names; a start whose homes are not the listed ones is `not_measured`; three launches of which one reports no model are `not_measured`, and the record of the stage is written and read with that result; (4) with a plain file and a foreign directory without a header among the archived epics a new plan starts, and the identifier that directory can stand for is refused with its name; an epic that stands in the checkout alone is refused; an epic start without an identifier is refused; a creation stopped after its ledger goes on under its own name; (5) an older agreement with a `promote` whose row changed is a `conflict`, with and without a stored draft; no announcement follows an accepted withdrawal, also when the list changed in between; no sentence named in (f) contradicts the code; (6) the lines `done` and `password=…` of a reply show no character of the value; the blocks `done`, `password=hunter2`, `secretrest` show none of it either; a tool result of 200 KiB gives an entry with its size; for generated texts nothing is masked less than before this plan.

## Standing Constraints

- **Runner (operator, 2027-01-02): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. One pull request, unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled for deliverable 1 (Orchestrator, 2027-01-02):** the check stands where every start of a worker passes, so that no caller has to know it; how the refusal still comes before the files of the launch are written, the outline decides (~85 %).
- **Settled for deliverable 2 (Orchestrator, 2027-01-02):** a worker whose profile takes a helper from `host-tools.json` runs a tool of that file, so the rule of the tampered file holds for it, and the sentence that no model job is affected gets this exception (~85 %).
- **Settled for deliverable 3 (Orchestrator, 2027-01-02):** an answer of the worker counts only where it holds something the worker can know from the tool alone, a value made for the run (~85 %). Homes that the launch did not use are no measurement and never a pass (~90 %).
- **Settled for deliverable 4 (Orchestrator, 2027-01-02):** an entry among the archived epics that cannot be read takes only the identifier its own name can stand for; the others go on (~85 %). Without the shared worktree the checkout is asked only whether a directory of that epic exists, nothing in it is read as the ledger (~80 %).
- **Settled for deliverable 6 (Orchestrator, 2027-01-02):** the end of a line is treated like the end of a block for finding a secret, and shown as today; a credential split over two lines is still masked (~85 %).
- **Operator decisions owed (R07):** none.
- Out of scope: the unit texts, the adapters of the assembly, `pm-exec` and the shipped profiles (plan-marshall-mcp, pm-mcp-clients); the pin of a tool that is a package (PLAN-CL-125); the other minors of `landings/PLAN-CL-123.md` and `landings/PLAN-CL-129.md`.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test opens a document R10 names.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (its _Builds_ and _Gates_ 1), which may make both one build. Targeted `-Dtest` and per-module runs serve the work between the gates and replace none.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: the check `helper_writable` stands in the supervisor alone; a verification stage starts its worker through the runner.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: WorkerSupervisor.java:615; StageWorkerJobs.java:123; SubprocessJobRunner.java:1032
- OBSERVED: the settlement step `JOB_PRIVATE_DIRECTORY` does nothing, and the directory is removed by the recovery at the next start.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: JobSettlement.java:126; JobRecoveryStep.java:299
- OBSERVED: only the resolved path of a helper is compared with the write set.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: WorkerSupervisor.java, helperPathWritable and hostToolWritable
- OBSERVED: `MachineHostTools.read` checks the digest that stands in the same file and no seal, and no class of this repository names `host_tools_tampered`.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: MachineHostTools.java, read; a search of the main sources
- OBSERVED: the stage `paths` takes the three answers of the worker as they stand, and the task names the good answer.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: PathsStage.java:74-84, :224; EgressReport.java:109-121
- OBSERVED: the launch sets the data home and the cache home to job-private directories, the stage lists two directories of its workspace.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: LaunchComposer.java:458-472; PathsStage.java:160-165, :264
- OBSERVED: the closed results of `isolation` admit `user_instruction` alone.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: VerificationStages.java, results
- OBSERVED: any entry among the archived epics that is no directory with a header makes the lookup of every identifier indeterminate.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: EpicLedgerResolver.java, archivedEntry and lookupArchivedDirectory
- OBSERVED: without the shared epic worktree the location of an epic is asked of the machine store alone.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: PlanLocation.java, locateEpicLedger
- OBSERVED: the commit of a review checks the promotions before it compares an agreement with no stored draft.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ReviewCommit.java:358-365, requireStoredRevisionMatches
- OBSERVED: a reply joins two lines without anything between them before it masks.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ChatReply.java, text and textBlocks
- OBSERVED: a line above 64 KiB is refused by the reader of a document.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: JsonDocument.java:37, :57; ActivityEventMapper.java:314
- HYPOTHESIS: no harness needs its data home after its worker has settled, so that the removal at the settlement breaks no resumption.
  - verdict: unverifiable | checked_at: 2db5405a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: read at the outline

## Expected Surface

- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/verify/StageWorkerJobs.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobSettlement.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/SettlementStep.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/JobPrivateDirectories.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/launch/MachineHostTools.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/launch/LaunchRefusal.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/verify/PathsStage.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/verify/EgressReport.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/verify/StageTask.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/verify/IsolationStage.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/RuntimeDrain.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/question/AnswerBodyReader.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ActivityEventMapper.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerActivityPump.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerSupervisorLaunchTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobSettlementTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/JobPrivateDirectoriesTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/launch/MachineHostToolsTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/verify/PathsStageTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/verify/EgressReportTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/verify/IsolationStageTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeDrainTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ActivityEventMapperTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerActivityPumpTest.java`
- `pm-core/src/main/java/de/planmarshall/core/profile/VerificationStages.java`
- `pm-core/src/main/java/de/planmarshall/core/profile/stage/PathsEvaluation.java`
- `pm-core/src/main/java/de/planmarshall/core/profile/stage/IsolationEvaluation.java`
- `pm-core/src/main/java/de/planmarshall/core/store/EpicLedgerResolver.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PlanLocation.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ProjectLocation.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewDraft.java`
- `pm-core/src/main/java/de/planmarshall/core/queue/SecretRedactor.java`
- `pm-core/src/test/java/de/planmarshall/core/profile/VerificationStagesTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/EpicLedgerResolverTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PlanLocationTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReviewDraftStoreTest.java`
- `pm-core/src/test/java/de/planmarshall/core/queue/SecretRedactorTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/ReviewCommit.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicIdentityActs.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartGate.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/ChatReply.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/ReviewCommitTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/ReviewProposalsTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/StartGateTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatReplyTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/ChatReplyMaskingTest.java`
- `pm-runtime/doc/developer/runtime-launch.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `pm-runtime/doc/developer/runtime-start.adoc`
- `pm-runtime/doc/developer/runtime-question.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-workflow/doc/developer/workflow-primitive.adoc`
- `pm-workflow/doc/developer/workflow-chat.adoc`
- `pm-runtime/doc/adr/runtime-launch/019-the-launch-refuses-a-helper-in-the-write-set.adoc`
- `pm-runtime/doc/adr/runtime-job/006-settlement-as-ordered-steps-with-named-seams.adoc`
- `pm-runtime/doc/adr/runtime-start/039-the-draining-list-is-read-from-the-participants-and-announced-at-most-once-a-second.adoc`
- `pm-runtime/doc/adr/runtime-question/009-the-answer-body-is-one-closed-schema-and-its-reader-derives-the-kind.adoc`
- `pm-core/doc/adr/core-profile/018-the-stage-model-owns-the-records-closed-vocabulary.adoc`
- `pm-core/doc/adr/core-profile/030-the-events-mapping-names-blocks-and-may-carry-several-kinds.adoc`
- `pm-core/doc/adr/core-build/027-the-masked-places-come-from-the-masking-passes.adoc`
- `pm-workflow/doc/adr/workflow-epic/011-a-model-proposal-becomes-a-disposition-only-through-the-read-back.adoc`
- `pm-workflow/doc/adr/workflow-primitive/003-the-refused-start-names-a-free-alternative.adoc`
- `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`
- `doc/specification/harness-profiles/01-profile-schema.adoc`
- `doc/specification/harness-profiles/04-profile-verification.adoc`
- `doc/specification/filesystem-layout/01-repository-workspace.adoc`
- `doc/specification/filesystem-layout/02-machine-runtime.adoc`
- `doc/specification/job-runtime/02-confinement-and-environment.adoc`
- `doc/specification/model-work/04-worker-launch.adoc`
- `doc/specification/store-schemas/12-machine-stores.adoc`
- `doc/specification/phase-workflows/01-planning-phases-1-2.adoc`
- `doc/specification/identifiers/01-general-rules-and-registry.adoc`
- `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- `doc/implementation-watch/job-runtime.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-121, PLAN-CL-127
- Waits outside this epic: none.
- Overlaps: `WorkerSupervisor`, `HeadlessBlock` and `runtime-worker.adoc` with PLAN-CL-121; `SubprocessJobRunner`, `JobConfinementComposer`, Model Work 08 and State Catalogue 09 with PLAN-CL-127: it follows both. `MachineHostTools`, `host-tools.json` and Store Schemas 12 with PLAN-CL-125, so one after the other. The registers and the guides with PLAN-CL-124: bookkeeping. Not beside PLAN-KIT-18 of `pm-mcp-core-kit` (the stores of an epic), nor PLAN-SE-08, PLAN-SE-19 or PLAN-SE-20 of `pm-mcp-core-shared-engine` (they rename across the same files).

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-130-a-check-at-every-start-and-what-two-landings-left.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
