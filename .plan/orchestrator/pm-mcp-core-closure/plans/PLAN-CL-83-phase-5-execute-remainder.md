# PLAN-CL-83: Phase 5 execute remainder: the worktree, the chain tail, the verify sweep, its bisection and the exit barrier

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
package: none (the Phase 5 item of Milestone 9 that `PLAN-CL-45` left without a package and asked the operator about)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-83-phase-5-execute-remainder.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20. (R10: each rule is proved by a test that fails first; R12: a refused exit and an indeterminate guard each log a record where the outline finds one owed; R14: the worktree creation and the exit gate survive a crash, and `worktree_path` and `remediation_cause` are typed members of the status; R15: the `pm-workflow` code reaches git and the build only through narrow `pm-core` ports, tested with EasyMock.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-execute.adoc` and `pm-core/doc/developer/core-store.adoc` (the typed status members and the ports); ADR directory `pm-workflow/doc/adr/workflow-execute/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Phase 5 of a plan runs in its worktree: the worktree is created, the chain tail is committed, the sweep verdict is read, a red sweep is bisected to a culprit and the phase is left only through a barrier that knows the tree is clean and the evidence fresh. `PLAN-CL-44` builds the deliverable-build scope, `PLAN-CL-46` and `PLAN-CL-47` the envelope task and the task diff; the states between them have no builder. This plan builds the pure logic of those states: the worktree initialisation, the chain-tail commit (whose commit decision also serves `execute.remediation-commit`, routed by `PLAN-CL-88`) and the fates of the deliverable build, the verdict mapping of the verify sweep, the localising bisection, and the exit barrier's two gates. Git is reached through narrow `pm-core` ports: worktree create and adopt and a detached worktree at a revision through ports this plan declares, the status of the tree through the status read of `PLAN-CL-87`'s one worktree-read port (J4); and the freshness verdict and the baseline-red proof enter as values or through its own ports; every port is tested with EasyMock. It builds no unit text, registers no primitive, changes no build parser and records no answer to a task's question.

## Provenance

- Roadmap Milestone 9, the Phase 5 item (`plan-marshall-documentation/doc/roadmap.adoc:618`), of which `PLAN-CL-44`, `-46` and `-47` carry a part; `PLAN-CL-45` recorded the remainder as uncovered, and the delegated decision of 2026-12-10 made it this plan (staged 2026-12-10).
- Deliverable 1: State Catalogue § `execute.worktree-init`; Filesystem Layout § Worktree Creation and Lifecycle; `PM-WATCH-FS-5`, `-6`, `PM-WATCH-JOB-4`. The answer to a task's question (`execute.task-question`) is not this plan's: its `question.answer` decision-log line is `PLAN-CL-34`'s and its intent amendment goes through `PLAN-CL-32`'s appender (grilling pass 3, E-3).
- Deliverable 2: State Catalogue § `execute.chain-tail-commit` and `execute.deliverable-build`; the commit primitive `git.commit_and_push` with `message_mode=auto_deliverable`.
- Deliverable 3: State Catalogue § `execute.verify-sweep`; the server rule on a baseline-red constituent (the proof is `PLAN-AR-11`'s).
- Deliverable 4: State Catalogue § `execute.localise-sweep`; `PM-WATCH-PHASE-117`.
- Deliverable 5: State Catalogue § `execute.exit-barrier`; `PM-WATCH-PHASE-17`, `-96`, `PM-WATCH-GEN-25`.
- Left out: the fix balance (`net_worse`, the attribution and size of a fix) is built by `PLAN-CL-85` (Operator decision (2026-12-11, grilling G2)), see Standing Constraints.
- Owed outside: see Standing Constraints.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The worktree initialisation, its port and the typed status members (tests first, R10, R14, R15).** (a) Verify first: read State Catalogue § `execute.worktree-init`, Filesystem Layout § Worktree Creation and Lifecycle (`01-repository-workspace.adoc:68-80`), `status.schema.json` (`worktree_path` `:163`, `remediation_cause` `:343`), `WorkflowStatus` and `WorkflowStatusCodec` (both members are retained untyped in `MEMBERS`, `WorkflowStatusCodec.java:166-171`), `LinkedWorktrees`, `GitOperations.worktreeAdd`, `worktreeList`, and the types of `PLAN-CL-44` and `PLAN-CL-46`; say which have landed. (b) The narrow `pm-core` ports this plan declares (`PLAN-PV-01` leaves the ports to their consumers): worktree create and adopt (deliverable 1) and a detached worktree at a revision (deliverable 4); their adapters over the existing `GitOperations.worktreeAdd`, `worktreeList` and `worktreeRemove` are owed to `plan-marshall-mcp` (grilling pass 4, E-10). The git status of the tree (deliverable 5) is the status read of `PLAN-CL-87` D5's one `core.spi` worktree-read port, reused here and not declared again (Operator (2026-12-11, grilling pass 4, J4)); only its provider operation rests on `PLAN-PV-01` D1. `worktree_path` and `remediation_cause` become typed members of `WorkflowStatus`, read and written strictly by `WorkflowStatusCodec` (the parity test keeps them with `status.schema.json`, which stays byte-stable). `WorktreeInit` creates the plan's branch and its worktree at `.marshall/local/worktrees/<plan_id>/` off the plan's base through the worktree port, and records `worktree_path` in one journaled transaction of the plan scope, so the record and the worktree never disagree after a crash: a worktree without the record is adopted, a record whose worktree is gone is recreated from the branch, never a second branch. A re-entry after `loop_back_outline` adopts the existing worktree and changes nothing. (c) Tests over an EasyMock double of the worktree port (no repository fixture): first creation, a stop between the worktree and the record, a stop between the record and the end of the state, re-entry, a deleted worktree; `worktree_path` and `remediation_cause` round-tripping through `WorkflowStatusCodec`; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The chain-tail commit and the fates of the deliverable build (tests first, R10).** `ChainTailCommit` decides the commit at the end of a task chain through `git.commit_and_push` with `message_mode=auto_deliverable`: it returns `{commit?, pushed, clean, landed}`, writes the change ledger's `kind=change` row and its `kind=commit` row (`ChangeLedger.append`; grilling pass 4, D-19/E-11), and leaves the tree it found when the chain changed nothing (`clean: true`, no commit, no row). The commit decision is one function with the message mode as its input: it serves `execute.chain-tail-commit` (`auto_deliverable`) and `execute.remediation-commit` (`interactive`, the message handed in as a value from the `commit-message` task), whose routing is `PLAN-CL-88` D4's; a push refused or a head moved is a returned cause, never a thrown one; `stepped_out` is the state's exit when the commit is deferred to an outer chain. `DeliverableBuildFate` maps the result of the deliverable build of `PLAN-CL-44` to its fates (`green`, `red`, `cancelled`, `indeterminate`), writes the `kind=build` record of the change ledger (`ChangeLedger.append`) and, for a red build, `remediation_cause: deliverable` into the status record (`status.schema.json:343`; the typed member of deliverable 1). The build's scope itself is `PLAN-CL-44` and is read here, not rebuilt. Tests: a chain with a change writing one `change` and one `commit` row, and one without writing none; the same decision in `interactive` mode with a handed-in message; a push refused, a head moved, each fate and its ledger record, the cause set on red and absent on green; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The verdict of the verify sweep (tests first, R10).** `VerifySweepVerdict` maps the constituents of the sweep to the exits `all_green`, `red_interaction` (every constituent green alone and the sweep red), `red` (a constituent red) and `cancelled`; a constituent that ended `cancelled` or `indeterminate` is red, never green; a red constituent whose failure the baseline already shows (the server rule on a baseline-red constituent, applying the proof of `PLAN-AR-11` when it has landed and the recorded `BASELINE_RED` ledger record otherwise) is not charged to the plan and sets `assurance_verdict: degraded` with `triage_required`; a sweep that ran against a stale tree is not `all_green`. The baseline-red proof of `PLAN-AR-11` enters as a value or through a port this plan declares (EasyMock in the tests); the recorded `BASELINE_RED` ledger record is the fallback when no proof is handed in; this plan compiles against no type of `PLAN-AR-11`. Tests: each exit from a table of constituent fates, the cancelled constituent, the baseline-red constituent charged to nobody with the degraded verdict, the matched control of the same failure absent from the baseline charged to the plan; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The localising bisection (tests first, R10).** (a) Verify first: read State Catalogue § `execute.localise-sweep`, `PM-WATCH-PHASE-117`, the verdict of deliverable 3 and the worktree operations of the git contract (and `PLAN-PV-01`); say what the git provider lacks for a detached worktree at a revision (the gap is the port's adapter, owed outside). (b) `LocaliseSweep` reaches the detached worktree through this plan's port and the builds through the existing `core.spi.JobStarter`; it finds the first change that makes a `red_interaction` sweep red by bisection over the plan's commits, in a job-private detached worktree and never the plan's own, with at most ⌈log2 n⌉ + 1 builds and the compiled cap of 8; its fact `sweep_culprit` is `found` (a commit), `not_reproduced` (the sweep is green at the head when re-run) or `indeterminate` (a build that could not be judged, the cap spent, or a commit the worktree could not reach); a skipped step is named, never counted as a pass. Tests over EasyMock doubles of the worktree port and the build port (no fake build, no repository fixture) over a sequence of commits: the culprit found at each position and within the build bound, `not_reproduced`, `indeterminate` at the cap and on an unjudged build, the job-private worktree removed on every exit and the plan's worktree untouched; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The exit barrier and the statements (tests first, R10, R14).** `ExitBarrier` lets the phase end only when two gates agree: the pending-tasks gate with a clean tree (no pending task, no uncommitted path, read through the status read of `PLAN-CL-87`'s worktree-read port, J4) and the freshness gate by `worktree_sha`, whose verdict (`PLAN-AR-09`'s `FreshnessGate`: the evidence of the sweep is bound to the head the tree has now) enters as a value or through a port this plan declares (EasyMock in the tests); this plan compiles against no type of `PLAN-AR-09`. It routes `pass`, `dirty` (an uncommitted path, named), `stale` (with `stale_reasons`), `runnable_open` (a task is runnable) and `none_runnable` (pending tasks, none runnable); a gate that cannot be read is `guard_indeterminate` and never `pass`, whichever gate it is. The developer documentation, one ADR (the exit is the agreement of two gates and an unreadable gate is not a pass), the condensed Phase 5 sections (R05; every anchor stays), `PM-WATCH-PHASE-17`, `-96` and `PM-WATCH-GEN-25` narrowed to what remains, the `doc/Traceability.adoc` lines and the `doc/LogMessages.adoc` records are written with the code. Tests: each route from a table of gate states, a dirty tree with fresh evidence, a clean tree with stale evidence, an unreadable gate, a `worktree_sha` that moved after the sweep; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: the worktree and its record agree after a stop at either point; no second branch is created; `worktree_path` and `remediation_cause` are typed members read and written by `WorkflowStatusCodec`, with `status.schema.json` byte-identical; no class of this plan records an amendment.
- D2: the chain tail commits once or not at all, a commit writing its `change` and `commit` rows; the same decision serves the `interactive` mode of `execute.remediation-commit`; every build fate writes its record.
- D3: each exit follows the table; a cancelled or indeterminate constituent is never green; a baseline-red constituent is charged to nobody and degrades the verdict.
- D4: the culprit is found within the bound or the fact says why not; the plan's worktree is untouched.
- D5: an unreadable gate is never a pass; the stale and dirty cases route as stated.
- **No claim that outruns the evidence:** the git and build operations, the freshness verdict and the baseline-red proof are tested over EasyMock doubles of this plan's ports, and a behaviour that only a real repository, build or adapter shows is listed as owed; a Done-when met by form is reported as such.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the deliverable-build scope and the sweep widening (`PLAN-CL-44`), the envelope task (`PLAN-CL-46`), the task diff record (`PLAN-CL-47`), the protected paths (`PLAN-CL-53`), the freshness derivation itself and the build parsers (`PLAN-AR-09`, `PLAN-AR-04`, `-10`), the baseline-red proof (`PLAN-AR-11`), the remediation units and the round records (`PLAN-CL-41`), the Phase 5 remediation routing (`execute.route-build-cause`, the `sweep` cause of `execute.remediate-build`, `execute.allocate-remediation`, `execute.route-commit-cause` and the routing into `execute.remediation-commit`: `PLAN-CL-88`, J2), the merge path, the answer to a task's question and its amendment (`PLAN-CL-34`, through `PLAN-CL-32`'s appender), the adapters of this plan's ports (`plan-marshall-mcp`, E-10) and the provider's status operation (`PLAN-PV-01` D1), and the **fix balance** below.
- **The fix balance is `PLAN-CL-85`'s, not this plan's:** the specification's `fix_balance[]` and the fact `net_worse` (the attribution and size of each fix, whether it introduced more findings than it closed, `PM-WATCH-PHASE-116`) need the mapping of a finding's line forward to `raised_at_head`, a diff-hunk read between two revisions that `PLAN-PV-09` adds to the git contract, and the remediation round records of `PLAN-CL-41`; `PLAN-CL-85` builds it (Operator decision (2026-12-11, grilling G2)). The field `introduced_by` exists in `finding-record.schema.json:85`.
- Operator (2026-12-11, grilling pass 2, H31(a); its soft order made a hard edge by grilling pass 3, I2): `PLAN-CL-85` deliverable 1 adds the origin `remediation_fix` and the `{class, round}` member at this plan's `ChainTailCommit` (deliverable 2), after this plan lands (`PLAN-CL-85` builds on this plan); deliverable 2 builds neither and keeps the commit's rows open to that addition.
- **Owed outside:** the unit text of the Phase 5 states, the registration of the primitives, the routes and the job wiring, the execution of the builds a sweep and a bisection run, the wiring of this plan's ports to `PLAN-AR-09`'s `FreshnessGate` and `PLAN-AR-11`'s proof, and the adapters of the worktree create/adopt and detached-worktree ports over the existing `GitOperations` worktree operations (E-10): `plan-marshall/plan-marshall-mcp`; the provider operation behind the status read of `PLAN-CL-87`'s worktree-read port: `pm-provider-git` (`PLAN-PV-01` D1), its one adapter owed to `plan-marshall-mcp` (J4); the rendering of the verdict and the culprit: `plan-marshall/pm-mcp-clients`.
- Orchestrator (2026-12-11, grilling pass 3, E-3, ~85 %): `TaskQuestionAmendment` is dropped: `PLAN-CL-34` owns the `question.answer` line and every intent amendment goes through `PLAN-CL-32`'s appender. `worktree_path` and `remediation_cause` are typed in `WorkflowStatus`/`WorkflowStatusCodec` by this plan (deliverable 1).
- Orchestrator (2026-12-11, grilling pass 3, E-4, ~85 %; narrowed by grilling pass 4, J4): this plan declares narrow `pm-core` ports (worktree create/adopt, detached worktree at a revision) and reuses `PLAN-CL-87`'s status read; EasyMock doubles replace the repository fixtures and the fake build; R15 applies.
- Orchestrator (2026-12-11, grilling pass 3, E-5, ~85 %): deliverable 5's freshness verdict (`PLAN-AR-09`) and deliverable 3's baseline-red proof (`PLAN-AR-11`) enter as values or through this plan's own ports; neither wait holds the emit.
- Orchestrator (2026-12-11, grilling pass 4, D-19/E-11, ~75 %): deliverable 2 writes both the `kind=change` and the `kind=commit` row of a commit; its commit decision serves `execute.chain-tail-commit` and `execute.remediation-commit` (whose routing is `PLAN-CL-88` D4's); `PLAN-CL-85` D1 adds the origin `remediation_fix` to it.
- Orchestrator (2026-12-11, grilling pass 4, D-21, ~95 %): the "soft order" wording toward `PLAN-CL-85` is stale since pass 3 (I2) made it a hard edge of `PLAN-CL-85`; the H31(a) line and the Consumers line say so.
- Orchestrator (2026-12-11, grilling pass 4, E-10, ~80 %): the adapters of the worktree create/adopt and detached-worktree ports are owed to `plan-marshall-mcp` (the provider operations exist at the head); only the status read rests on `PLAN-PV-01` D1.
- Orchestrator (2026-12-11, grilling pass 4, E-13, ~75 %): the edge to `PLAN-CL-47` is dropped: the sequencing named no use of its output; this plan is ordered after `PLAN-CL-87` through `PLAN-CL-44`.
- Operator (2026-12-11, grilling pass 4, J4): deliverable 5 reuses the status read of `PLAN-CL-87` D5's one `core.spi` worktree-read port; this plan declares no status port; its worktree create/adopt and detached-worktree ports stay its own (E-10). Narrows pass 3, E-4.
- Operator (2026-12-11, grilling pass 4, J2): the five Phase 5 states of a remediation's routing are `PLAN-CL-88`'s, which builds on deliverable 2's commit decision and on `remediation_cause`, typed by deliverable 1; this plan gates it.
- **Operator decisions still owed (R07):** none (the remainder is this plan, delegated decision of 2026-12-10 on `PLAN-CL-45`; the fix balance is `PLAN-CL-85`, grilling G2).
- **ADR rule:** the next free number of the ADR directory at outline time and again before finalize (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; no `pom.xml` edit. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code. Sonar issues are fixed in a pushed commit or dismissed with a stated reason through `plan-marshall:workflow-integration-sonar:sonar_rest transition`.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`).

- OBSERVED: the specification states the Phase 5 states used above (`state-catalogue/03-plan-phases-4-5-land.adoc:76-200`, `phase-workflows/03-q-gate-and-execute.adoc:172-262`) and the worktree lifecycle (`filesystem-layout/01-repository-workspace.adoc:68-80`).
- OBSERVED: the status schema has `worktree_path` (`status.schema.json:163`), `remediation_cause` (`:343`) and `amendments` (`:357`); `ChangeLedger.append` exists (`ChangeLedger.java:62`) and `ChangeLedgerRecord.Kind` has `BUILD`, `CHANGE`, `COMMIT`, `JOB`, `TASK_DIFF` and `BASELINE_RED` (`ChangeLedgerRecord.java:88-100`).
- OBSERVED: no class implements these states; no source under `pm-*/src/main` names `sweep_culprit`, `red_interaction` or `guard_indeterminate`.
- OBSERVED: `GitOperations` has `worktreeAdd`, `worktreeList`, `worktreeRemove`, `commit`, `push` and no status, merge-base, blame or diff read (`GitOperations.java:54-130`).
- SETTLED (grilling pass 3, E-5): the freshness verdict of `PLAN-AR-09` (`FreshnessGate`, `core.build`) enters deliverable 5 as a value or through this plan's port; the wiring to the real gate is the caller's.
- SETTLED (grilling pass 3, E-5): the baseline-red proof of `PLAN-AR-11` enters deliverable 3 as a value or through this plan's port, with the `BASELINE_RED` ledger record as the fallback, said in the note.
- SETTLED (grilling pass 3, E-4; grilling pass 4, E-10): a detached worktree at a revision is reached through this plan's own `pm-core` port; its adapter (over `worktreeAdd` with a start point, or what the note finds) is owed to `plan-marshall-mcp`.
- SETTLED (grilling pass 4, J4): the git status of the tree is the status read of `PLAN-CL-87` D5's worktree-read port (`git status --porcelain=v1 -z`); this plan declares no status port.
- OBSERVED (`origin/main` `5e1cef34`): `worktree_path` and `remediation_cause` are retained untyped in `WorkflowStatusCodec.MEMBERS` (`:166-171`); `WorkflowStatus` has no component for either.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/WorktreeInit.java` (new; names at the outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/ChainTailCommit.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/DeliverableBuildFate.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/VerifySweepVerdict.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/LocaliseSweep.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/ExitBarrier.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/WorktreeInitTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/ChainTailCommitTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/DeliverableBuildFateTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/VerifySweepVerdictTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/LocaliseSweepTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/execute/ExitBarrierTest.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/package-info.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java` [the typed members `worktree_path` and `remediation_cause`]
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java` [the typed members `worktree_path` and `remediation_cause`]
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/PlanWorktrees.java` (new, name and package at outline; worktree create/adopt and a detached worktree at a revision)
- Read only: `pm-core/src/main/java/de/planmarshall/core/spi/WorktreeGitRead.java` (`PLAN-CL-87` D5's worktree-read port, name as its outline chose it; its status read, J4)
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/FreshnessVerdictSource.java` (new, name at outline; the freshness verdict's port, E-5)
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/BaselineRedSource.java` (new, name at outline; the baseline-red proof's port, E-5)
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/WorkflowGenerators.java` [append]
- `pm-workflow/doc/developer/workflow-execute.adoc` (new)
- `pm-workflow/doc/adr/workflow-execute/NNN-the-exit-is-the-agreement-of-two-gates.adoc` (new; number at outline, R11)
- `doc/specification/state-catalogue/03-plan-phases-4-5-land.adoc`
- `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/LogMessages.adoc` [append]
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]

Not surface (R19): the `pm-core` stores other than `WorkflowStatus`/`WorkflowStatusCodec`, the build package (`PLAN-AR-09`), `GitOperations` and `pm-provider-git` (the adapters of this plan's ports are owed to `plan-marshall-mcp`, the status operation is `PLAN-PV-01` D1's), a status port of this plan's own (J4), `ChangeLedger`, `WorkflowStatusSchemaParityTest` beyond the two members, every `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-44, PLAN-CL-46
- Waits outside this epic: none that holds the emit (H1; grilling pass 3, E-4, E-5). `PLAN-AR-09` (`FreshnessGate`, deliverable 5) and `PLAN-AR-11` (the baseline-red proof, deliverable 3) enter as values or through this plan's own ports; `PLAN-PV-01` D1 adds the provider's status operation behind `PLAN-CL-87`'s status read (deliverable 5); the adapters of this plan's worktree create/adopt and detached-worktree ports are owed to `plan-marshall-mcp` (E-10). This plan compiles against no type of those plans; the pure logic is tested with EasyMock and the adapters are reported owed.
- `PLAN-CL-87` (the worktree-read port whose status read deliverable 5 reuses, J4) lands before this plan through `PLAN-CL-44`, which builds on it. The edge to `PLAN-CL-47` is dropped (grilling pass 4, E-13): no deliverable reads its output.
- Overlaps: `workflow-execute.adoc`, `WorkflowLogMessages`, `WorkflowGenerators` and `doc/Traceability.adoc` are shared with `PLAN-CL-44`, `-46`, `-47` and `-88`; `WorkflowStatus`/`WorkflowStatusCodec` with `PLAN-CL-32` (the typed `amendments`) and the other plans that type a status member (the later plan merges `main` first); `PLAN-CL-53` (protected paths) reads the same worktree and takes append-only edits.
- Consumers: `PLAN-CL-85` deliverable 1 adds the origin `remediation_fix` and the `{class, round}` member at deliverable 2's `ChainTailCommit` (a hard edge of `PLAN-CL-85` since grilling pass 3, I2; H31(a)); `PLAN-CL-12` and the landing record read the fix balance, which `PLAN-CL-85` builds.
- Gate for `PLAN-CL-88` (the Phase 5 remediation routing; Operator (2026-12-11, grilling pass 4, J2)): it routes by the typed `remediation_cause` of deliverable 1 and routes `execute.remediation-commit` into deliverable 2's commit decision.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-83-phase-5-execute-remainder.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
