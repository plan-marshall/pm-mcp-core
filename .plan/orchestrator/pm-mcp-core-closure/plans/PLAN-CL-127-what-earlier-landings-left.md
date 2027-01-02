# PLAN-CL-127: What earlier landings left at the working trees, the engine and the epics

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It was the epic's ONE shared leftover plan (R22 item 3) and is full with six deliverables: a later leftover that fits no other staged plan opens a new one.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: a test holds a list of the specification as a literal; a changed section and that literal are changed together. "Tests first" in a deliverable means: every claim is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `runtime-job.adoc` and `runtime-workspace.adoc` of `pm-runtime/doc/developer/`; `workflow-execute.adoc`, `workflow-primitive.adoc`, `workflow-engine.adoc`, `workflow-diagram.adoc`, `workflow-task.adoc` and `workflow-epic.adoc` of `pm-workflow/doc/developer/`; `runtime-web.adoc`; `core-catalogue.adoc`. ADRs: amend `runtime-job/042`, `045` and `046`, `workflow-execute/003`, `workflow-engine/042`, `runtime-web/002`, `core-catalogue/008`, `core-analysis/003` and `core-store/184`; a new one only for a decision none of them holds.
- R12 log message holder: `RuntimeLogMessages`, next free identifiers.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

Four landings left points that are wrong or say something false, and none of them stops a plan today. The largest group is the working trees: a tree whose setup failed can be used half set up after a restart, the secret files of a tree set aside become readable to a worker, the plan of a split would begin without the commits kept for it, and the runner reinstalls the packages in the operator's own checkout at every start. The others are a waiting state whose refused composition is never asked for again, diagrams that show two different links alike, two ends of an epic that settle a deleted one again, acts on an ended plan that throw instead of saying why, a test gate that passes without a test, and a closed connection that a reconnect would close again.

## Provenance

- Deliverables 1 and 2: the analysis of PLAN-CL-120 (`landings/PLAN-CL-120.md`), read at `614279637` on 2026-12-30. Findings 1, 2 and 5 to 7 with false statements 3 to 6 are deliverable 1; findings 3, 4 and 8 with false statements 1, 2 and 7 are deliverable 2.
- Deliverable 3: the operator's decision of 2026-12-30 (`epic.md`, Decisions) on a question from the same analysis.
- Deliverable 4: `landings/PLAN-CL-117.md`, false statement 1, minors 1 and 3 and the unstable test. Deliverable 5: `landings/PLAN-CL-118.md`, false statements 1 and 2.
- Deliverable 6: `landings/PLAN-CL-122.md`, findings 1 to 3, false statement 2 and minors 1 to 3, read at `f2918a3c4` on 2026-12-31; its clause (e) is the answer to the clients' point E-2 in plan-marshall-documentation #316 (`eea975a`).
- Cut on 2026-12-30 (operator: at most six deliverables) from PLAN-CL-121 (its former deliverables 5, 6 and 8) and PLAN-CL-124 (its former deliverables 5 and 6), text unchanged.

## Deliverables

6 deliverables, one commit per concern, in this order.

1. **What PLAN-CL-120 left at the planning tree (tests first where code changes).** (a) Verify first: re-read Filesystem Layout 01 (_Planning Tree_), Phase Workflows 08 (the follow-up plan of a split), `WorktreeInit` with its `Start`, `EpicQueueRow` (`splitRef`), `PlanningTreeSweep`, `WorktreeRemovals` with ADR `runtime-workspace/002`, `GitMetadataGuard.advance`, `SubprocessJobRunner.occupied` and `isLeft`, and the two rows of `owed-outside.adoc` on the planning tree and on the pool of upstream servers. (b) The plan that a split started has a start of its own beside `AtBase` and `AtSnapshot`: the preserved ref, with the commit it names. Its branch begins there and never at `main_sha`, where the preserved commits would be missing without a word; its planning tree goes as for `AtBase`; a missing ref is a failure of its own. The Javadoc of `AtBase` and the row say which plan has which start, that a plan of the lane `adopt` creates no branch, and who runs the rebase the queue row's schema promises. (c) `PlanningTreeSweep` reports each tree it removed through `WorktreeRemovals`, so that no shared upstream server of that tree goes on; the row of the pool names `PlanWorktrees.discardDetached`, and `runtime-workspace.adoc` no longer calls `WorkerGradingHarness.release` the one removing site of the module. (d) The row of the planning tree also says: who creates or discards a worktree in the process moves the baseline of the git metadata with the guard of the runner, else the next check reads the change as tampering and stops the project; a tree in which a job runs is not discarded, which the runner answers in one question together with the surviving group (today `occupied` knows the group alone); and who maps the lane and the state of a plan to `PlanningWorktreePlan.Need`. (e) `BaseStamp.baseRef` has no caller here, while `workflow-primitive.adoc` and ADR `workflow-execute/003` say that every other step takes its base from it: both say who does and who still has to (`sync-baseline`, the baseline worktree). What of the package's task _The readers of the planning tree_ is work of this repository is built; the rest is named in the register, so that the row can close. (f) Store Schemas 13 lists the planning tree among what the periodic sweep removes, and Identifiers 01, rule 7, names it and says that its sweep reads the plan id from the name and trusts the plan's record alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-documents:ref-asciidoc
   - Persona: implementer
2. **What PLAN-CL-120 left at a tree its script sets up (tests first where code changes).** (a) Verify first: re-read Job Runtime 02 (_What else a new tree needs_, _What a worker still reads_), ADRs `runtime-job/042`, `046` and `047`, `TreeRequirements.hasBegun`, `TreeSetup.decide`, `SubprocessJobRunner.settleUnprepared`, `copyLog` and `isLeft`, `ExecutableCheck.projectScript`, `GitTreeRenewal.moveAside`, `JobConfinementComposer`. (b) A build that waited for a tree whose script or preparation failed never counts as work in that tree, also when the runtime ends between the copy of the log and the record: after the start the tree is created anew as before, and is not used half set up. The log alone no longer tells a job that ran from one that waited. (c) What stands in `.marshall/local/set-aside/` is closed to every worker: a tree moved there has lost its `.git` link, so a secret file git ignored in it, withheld until then, would be readable. The text of Job Runtime 02 and the guide say so. (d) A tree whose commit has no script at the enrolled path has none to run: it is used, and a `WARN` says so. One with another version of the script is refused as today; ADR `runtime-job/046` and the guide say that such a plan first takes the present base. (e) The real path of a tree is known before the admission lock is taken, so that no file system is asked under it, as ADR `runtime-job/042` promises. (f) Statements: Job Runtime 01 (_Job status_) no longer says that a job without a slot is `running` from its creation, since a short disk holds one; the Javadoc of `LONGEST_TERMINATION` counts the sweep of the tree or says that it does not; the Javadoc of `TREE_SET_ASIDE` names every cause; ADR `runtime-job/042` says that a group the recovery itself could not end is not noted either; the guide says that a repository with a filter driver cannot use `tree_setup` and why. (g) `owed-outside.adoc`: the proof with the real `pm-exec` that the script cannot write into the checkout, since the test here has a stand-in and is skipped without bubblewrap.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The operator's own checkout keeps its `node_modules` (operator decision of 2026-12-30; tests first).** (a) Verify first: re-read ADR `runtime-job/045`, `TreePreparation.needOf`, `TreeRequirements`, the guide (_The Preparation of a Tree_), and npm's own documentation of `npm ci`, `npm link` and the file `node_modules/.package-lock.json`. (b) In the checkout the npm step `prepare` is due only when `node_modules` is missing or does not fit the lockfile. While it fits, no run starts there, also not at the first build after a start of the runtime. (c) It fits when what is installed has the versions the lockfile names; a package the operator linked by hand counts as fitting, and an optional package npm left out for this machine is no difference. A package without a lockfile is prepared only when `node_modules` is missing. What cannot be read or decided counts as not fitting. (d) A worktree the product creates is prepared as today. (e) The files are read before the admission lock is taken. (f) Statements: Job Runtime 02 (_Server-only `prepare` verb_) gets the sentence on the checkout; the guide no longer says "in a worktree and in the checkout alike"; ADR `runtime-job/045` is amended and names the cost: a damaged `node_modules` that still fits the lockfile is not noticed, and the operator deletes it by hand.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **What PLAN-CL-117 left (tests first where code changes).** (a) Workflow DSL 03 (_Fallback end_) says that the engine records every begun, unsettled step `failed`; it says whose it is, as ADR `workflow-engine/042` and the register do. (b) A composition refused at the entry of a state that waits for the operator is asked for again like every other: such a state only rests today. Where the verifier can show that no server event enters such a state, that is said in ADR 042 and in the Javadoc of `InstanceComposition` instead, with the check. (c) The Mermaid diagram and the text table show the configuration clause of a guard, as the table in AsciiDoc does. (d) `JGitOperationsLeftoverTest.unstageReadsTheFileOfAnAssumedEntry` no longer rests on the length and the timestamp of a generated text; the cause is shown first, by a text of the same length written in the same instant.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **What PLAN-CL-118 left (tests first where code changes).** (a) Model Work 08 and State Catalogue 09 (_Starting an epic from the clients_, the sentence on a ledger without machine scope) call an epic adoptable when its directory holds no `status.json`; they add "and no tombstone `deleted.json`", as the re-check of the adoption and ADR `workflow-epic/013` have it. (b) A deletion that stopped behind its tombstone leaves the status beside it. `EpicRelease.release` and `EpicCancel.integrityAbort` read the status alone and settle that end again, while the register says that behind the tombstone no repeat finds an end. They ask for the tombstone first, as `EpicArchiveLedger.settleTerminal` does, and are refused `unknown_scope`; where a caller needs another answer, the register's sentence says what holds instead.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **What PLAN-CL-122 left, and the end of an event stream (tests first).** (a) Verify first: re-read Runtime Lifecycle 02 (_Plan Pause_, the refusals), Model Work 08 (_An Epic's Actions_), Job Runtime 03 (_Gate Honesty Verification_, points 1 and 2), Store Schemas 12 (_Catalogue Level Files_, _Integrity_), the Runtime Model of plan-marshall-documentation (`02-local-api-resources.adoc#event-streams`, _Ending a stream_, fetched from its `origin/main`), ADRs `runtime-web/002` and `003`, and each class below. (b) A pause, a start and the preparation of an end answer `plan_ended` for a plan that lies in the archive, and `project_released` before it where the project is released; only a plan found nowhere stays an error. The end itself, the cancel of a plan and the cancel of an epic through `ScopeEnd` take the released fact too, so that an act prepared before a release does not go through after it; the caller hands it in, as `HoldActs` has to. (c) A gate of `e2e` or of `integration-tests` gets its row only with measured tests, as one of `module-tests` does. (d) A level file that holds a deciding member and whose sidecar cannot be read, because something else stands at its path, is reported `catalogue_tampered` with its `security` record, and stays refused and not rewritable. (e) `stream.closed` speaks of one connection: it is handed to the connection that ends, takes no number of the scope's stream, stands in no buffer, and a resume never answers it. A revoked device ends its own connections and not the stream of the scope. (f) Small ones in the same files: the conflict over an expected value carries the revision of the file; ADRs `core-analysis/003` and `core-store/184` say what the records had before; Store Schemas 12 names the path of the sidecar beside that of the level file; five messages of `EpicSettingsActsTest` name the right reason; a test holds the kinds of a job in the status as a literal.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) the branch of a plan with a preserved ref starts at that commit and one without starts at `main_sha`, over a real repository; a ref that is gone creates nothing; a listener is told each planning tree the sweep removed and none it kept; the runner's question is answered yes for a running job, for a surviving group and while the tree is created anew, and no otherwise; no sentence named in (c), (e) and (f) contradicts the code any more; (2) a runtime that ends after the copy of the log and before the record finds the tree due for renewal at its start, and a build that really ran there still keeps it; the composed read set of a worker does not open a secret file of a tree set aside, and the file stays readable for the operator; a tree without the script starts its build with one `WARN`, one with another version is refused; a mount that does not answer, shown by a path whose resolution blocks, stops no start in another tree; no sentence named in deliverable 2 (f) contradicts the code any more; (3) in a checkout with a fitting `node_modules` the first build after a start of the runtime starts with no `prepare` job, and a package linked by hand is still a link afterwards; one `prepare` runs when `node_modules` is missing, when one version differs from the lockfile, and when the installed state cannot be read; a new worktree of the product gets its `prepare` as before; (4) the sentence of Workflow DSL 03 agrees with the ADR; a refused composition at a waiting state is composed after its condition clears, or a check shows that there is none; two links that differ in the clause alone differ in all three forms; the test fails for a text that really is not read; (5) both sentences exclude a deleted epic; a release and an integrity abort behind a tombstone with the status still beside it end no worker, withdraw no task and report nothing; (6) a plan ended through its act, so that it lies in the archive, answers `plan_ended` to a pause, a start and a second end, and `project_released` with the released project handed in; an epic and a plan behind a hold of a released project are not cancelled and nothing is written; a Maven log with a compiled module and no test leaves no row at `e2e` and at `integration-tests`, and one with tests does at both; a sealed catalogue file with a directory at the path of its sidecar gives `catalogue_tampered` and one `security` record, an unsealed one is refused as today; after a close no resume answers `stream.closed`, the events after it have consecutive numbers, and a second connection to the same scope goes on.

## Standing Constraints

- **Runner (operator, 2027-01-02): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. One pull request, unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled for deliverable 1 (Orchestrator, 2026-12-30):** the preserved ref is a start of its own and not a use of `AtSnapshot`, whose planning tree stays by design (~85 %). The baseline of the git metadata is the assembly's to move, because the ports run no job of the runner; this plan only says it and offers the call (~75 %).
- **Settled for deliverable 2 (Orchestrator, 2026-12-30):** a tree without the script is used, because the script is a convenience of the project and no protection, and a refusal would stop every plan made before the script (~75 %). How `set-aside/` is closed, by the read set or by a place outside the project root, is decided at the outline; the operator must still find the files where the log line says (~80 %).
- **Decided by the operator (2026-12-30) for deliverable 3:** the runner prepares the operator's own checkout only when `node_modules` is missing or does not fit the lockfile.
- **Settled for deliverable 3 (Orchestrator, 2026-12-30):** a worktree the operator added outside `.marshall/local/worktrees/` is treated like the checkout, because `tree_setup` draws the same line (~75 %). A `prepare` the operator enrolled for another build system runs as today, since only npm's installed state can be compared (~80 %).
- **Settled for deliverable 6 (Orchestrator, 2026-12-31):** a plan in the archive is asked for its end there and not told apart by a new reason (~85 %). `verify` and `coverage` are not asked for measured tests, because they claim more than tests and a project without any has to pass them; tests left out are named there as today (~75 %). An unsealed file beside an occupied path is no tampering (~80 %). What ends the whole stream of a scope is the end of the scope or of the runtime alone (~80 %).
- **Operator decisions owed (R07):** none.
- Out of scope: the start window of a CI run, the usage limit and the open waits (PLAN-CL-121); the mutation step (PLAN-CL-124). The row of the package `worktree-build-and-wait-gaps` stays `open` until its last task has landed; whichever of this plan and PLAN-CL-121 lands last closes it.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test opens a document R10 names.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (its _Builds_ and _Gates_ 1), which may make both one build. Targeted `-Dtest` and per-module runs serve the work between the gates and replace none.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `WorktreeInit.Start` permits `AtBase` and `AtSnapshot`, and its Javadoc calls `AtBase` the start of every plan but one of the lane `land`; the schema of the queue row lets the plan of a split begin from its preserved ref.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: WorktreeInit.java:73-81; queue-row.schema.json:54; owed-outside.adoc:1858
- OBSERVED: `PlanningTreeSweep` removes a tree and tells `WorktreeRemovals` nothing.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PlanningTreeSweep.java:97; ADR runtime-workspace/002:48
- OBSERVED: `GitMetadataDigest` reads every record below `.git/worktrees`, and the runner alone advances the baseline.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: GitMetadataDigest.java:264; SubprocessJobRunner.java:2195
- OBSERVED: `BaseStamp.baseRef` has no production caller.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: BaseStamp.java:75, no other hit in pm-*/src/main
- OBSERVED: `copyLog` gives a waiting build a log before its record is written, and `hasBegun` takes a log for proof of a process.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SubprocessJobRunner.java:2047-2060; TreeRequirements.java:287-294
- OBSERVED: A tree moved to `.marshall/local/set-aside/` loses its `.git` link, and nothing in the main sources names that directory for a worker's read set.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: GitTreeRenewal.java:335-343; no other hit in pm-*/src/main
- OBSERVED: The digest of a project script is read in the job's working directory.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ExecutableCheck.java:94
- OBSERVED: `isLeft` resolves the real path of the tree while it holds the admission lock.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SubprocessJobRunner.java:2164-2176; OccupiedTrees.java:182
- OBSERVED: `needOf` makes no difference between a checkout and a worktree, and what was prepared is held in memory alone, so each start of the runtime prepares the checkout again.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: TreePreparation.java:185-190, class Javadoc; runtime-job.adoc:217-220
- HYPOTHESIS: `node_modules/.package-lock.json` names the installed versions and marks a package linked by hand, so that it can be compared with the lockfile.
  - verdict: unverifiable | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: npm's behaviour, not in this repository; read at the outline
- OBSERVED: `EngineWalk.resume` lets a state with links or a question rest and enters no composition there.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EngineWalk.java:109, EngineWalk.java:214, StatePassage.java:201
- OBSERVED: `StateTransitions.Edge.guard` gives the expression without the clause, and the text table and the Mermaid diagram print it.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: StateTransitions.java:315
- OBSERVED: Workflow DSL 03 says that the engine records the begun steps `failed` at the entry of the hand-back.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: workflow-dsl/03:310
- HYPOTHESIS: no server event of the composition enters a state that waits for the operator; confirm over Workflow DSL 09 and the state catalogue.
  - verdict: unverifiable | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: needs a pass over the state catalogue; deliverable 5 (b) makes it

- OBSERVED: a pause, a start and the preparation of an end throw for a plan whose directory was moved into the archive.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PlanActivityActs.java:182, :249, :294; PlanEndActs.java:248; PlanArchive.java move
- OBSERVED: the cancel of an epic through the port hands in no released fact.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EpicCancel.java:226-235; EpicScopeEnd.java:70; HoldActs.java:436
- OBSERVED: only a gate of `module-tests` is asked for measured tests.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ChangeLedgerRowStep.java:470-472
- OBSERVED: a level file beside an occupied sidecar path is refused before its sidecar is asked for, without a `security` record.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: CatalogueLoader.java:229-243
- OBSERVED: `ScopeEventStream.close` numbers `stream.closed`, keeps it in the buffer and refuses every later publish.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ScopeEventStream.java, close, publish; ADR runtime-web/002

## Expected Surface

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
- `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/StateTransitions.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/AsciiTableRenderer.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/diagram/MermaidRenderer.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/diagram/WorkflowDiagramGeneratorTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsLeftoverTest.java`
- `pm-workflow/doc/developer/workflow-engine.adoc`
- `pm-workflow/doc/developer/workflow-diagram.adoc`
- `pm-workflow/doc/adr/workflow-engine/042-the-engine-clears-a-queued-revision-where-the-plan-leaves-its-window.adoc`
- `doc/specification/workflow-dsl/03-reference-excerpt.adoc`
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
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TreeRequirements.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TreeSetup.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TreePreparation.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/TreePreparationTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/PreparedBuildTest.java`
- `pm-runtime/doc/adr/runtime-job/045-the-runner-prepares-a-tree-before-its-first-build.adoc`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/OccupiedTrees.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/TerminationProtocol.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ExecutableCheck.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/TreeSetupJobTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/OccupiedTreesTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ExecutableCheckTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobConfinementComposerTest.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitTreeRenewal.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`
- `pm-runtime/doc/adr/runtime-job/042-a-process-that-outlives-sigkill-occupies-its-tree.adoc`
- `pm-runtime/doc/adr/runtime-job/046-a-project-script-sets-a-new-tree-up.adoc`
- `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc`
- `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`
- `doc/specification/job-runtime/02-confinement-and-environment.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/PlanActivityActs.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/PlanActivityActsTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/PlanEndActs.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/PlanEndActsTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicScopeEnd.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/ScopeEnd.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/HoldActs.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/HoldActsTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ChangeLedgerRowStep.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- `pm-core/src/main/java/de/planmarshall/core/catalogue/CatalogueLoader.java`
- `pm-core/src/test/java/de/planmarshall/core/catalogue/CatalogueLoaderTest.java`
- `pm-core/src/main/java/de/planmarshall/core/catalogue/CatalogueChange.java`
- `pm-core/src/test/java/de/planmarshall/core/catalogue/CatalogueChangeTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/web/ScopeEventStream.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/web/ScopeEventStreamTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicSettingsActsTest.java`
- `pm-core/doc/developer/core-catalogue.adoc`
- `pm-runtime/doc/developer/runtime-web.adoc`
- `pm-workflow/doc/developer/workflow-task.adoc`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-runtime/doc/adr/runtime-web/002-the-scope-event-stream-checks-an-injected-catalogue-and-holds-1000-events.adoc`
- `pm-core/doc/adr/core-catalogue/008-an-unset-names-the-lower-value-and-a-refusal-says-whether-it-is-rewritable.adoc`
- `pm-core/doc/adr/core-analysis/003-the-analysis-provider-grammar-is-provider-id.adoc`
- `pm-core/doc/adr/core-store/184-the-plan-overrides-provider-grammar-is-provider-id.adoc`
- `doc/specification/store-schemas/12-machine-stores.adoc`
- `doc/plans/worktree-build-and-wait-gaps.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. PLAN-SE-02 of `pm-mcp-core-shared-engine` landed on 2026-12-30 (#1354 and #1361, `25aecabc7`), and this spec was read again at `614279637`: the entry into a state now stands in `StatePassage.entered`, a waiting state rests in `EngineWalk.resume`, and `WorkflowEngine` holds the public calls and their Javadoc. `EngineImportsTest` refuses an import of `workflow.plan` in the engine; `InstanceComposition` stays in `plan` behind the port `engine.VersionComposition`. The status and the history of every advance are pinned in golden files (`DefaultUnitsAdvanceGoldenTest`): a golden line changes only where a deliverable names the change.
- Overlaps: Landed since this spec was written and to be read again at the start: PLAN-CL-129 (#1394: the Identifier Registry, Model Work 08, State Catalogue 09, Store Schemas 13, `workflow-epic.adoc`, `workflow-primitive.adoc`, `RuntimeLogMessages`), PLAN-AR-41 (#1387: `TreeRequirements`, `TreePreparationTest`, `TreeSetupJobTest`, ADR `runtime-job/045`), PLAN-AR-38 (#1392: `ChangeLedgerRowStep` with its test, a gate of several jobs), PLAN-CL-123 (#1393: `JobConfinementComposer`, Job Runtime 02), PLAN-AR-39 (#1375), PLAN-KIT-20 (#1374), PLAN-CL-126 (#1377), PLAN-CL-128 (#1386) and PLAN-SE-09 (#1385), which changed Job Runtime 01, Model Work 08, State Catalogue 09, ADR 035, `RuntimeLogMessages`, `ChangeLedgerRowStepTest` and the developer guides this plan changes. Further: the engine and its guide with PLAN-SE-03, PLAN-SE-06 and PLAN-SE-14 to PLAN-SE-18 of `pm-mcp-core-shared-engine`, none of which may run beside this plan (the diagrams are PLAN-SE-17, the deletion of the moved code PLAN-SE-07); `TreePreparation` with PLAN-AR-40 of `pm-mcp-core-architecture`, the later one reads it again; `ExecutableCheck` and `JobConfinementComposer` with PLAN-CL-125, so one after the other; `SubprocessJobRunner`, `JobConfinementComposer` and `PlanLocation`, whose neighbours it changes, with PLAN-CL-130, which comes after this plan; Job Runtime 02 and `runtime-job.adoc` with PLAN-CL-124, which runs: bookkeeping; `RuntimeLogMessages`, `WorkflowStatusCodecTest`, Store Schemas 12 and the package document with PLAN-CL-121, in other sections: it may run beside this plan, and the later one merges `main`. PLAN-CL-122 has landed (#1379, #1380); `EpicCancel` was read again at `f2918a3c4`: `integrityAbort` still reads the status alone.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-127-what-earlier-landings-left.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
