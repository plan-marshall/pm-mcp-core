# PLAN-CL-83: Phase 5 execute remainder: the worktree, the chain tail, the verify sweep, its bisection and the exit barrier

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
package: none (the Phase 5 item of Milestone 9 that `PLAN-CL-45` left without a package and asked the operator about)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-83-phase-5-execute-remainder.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R18, R19, R20. (R10: each rule is proved by a test that fails first; R12: a refused exit and an indeterminate guard each log a record where the outline finds one owed; R14: the worktree creation and the exit gate survive a crash.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-execute.adoc`; ADR directory `pm-workflow/doc/adr/workflow-execute/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Phase 5 of a plan runs in its worktree: the worktree is created, the chain tail is committed, the sweep verdict is read, a red sweep is bisected to a culprit and the phase is left only through a barrier that knows the tree is clean and the evidence fresh. `PLAN-CL-44` builds the deliverable-build scope, `PLAN-CL-46` and `PLAN-CL-47` the envelope task and the task diff; the states between them have no builder. This plan builds the pure logic of those states: the worktree initialisation, the chain-tail commit and the fates of the deliverable build, the verdict mapping of the verify sweep, the localising bisection, and the exit barrier's two gates. It builds no unit text, registers no primitive and changes no build parser.

## Provenance

- Roadmap Milestone 9, the Phase 5 item (`plan-marshall-documentation/doc/roadmap.adoc:618`), of which `PLAN-CL-44`, `-46` and `-47` carry a part; `PLAN-CL-45` recorded the remainder as uncovered, and the delegated decision of 2026-12-10 made it this plan (staged 2026-12-10).
- Deliverable 1: State Catalogue § `execute.worktree-init` and `execute.task-question`; Filesystem Layout § Worktree Creation and Lifecycle; `PM-WATCH-FS-5`, `-6`, `PM-WATCH-JOB-4`.
- Deliverable 2: State Catalogue § `execute.chain-tail-commit` and `execute.deliverable-build`; the commit primitive `git.commit_and_push` with `message_mode=auto_deliverable`.
- Deliverable 3: State Catalogue § `execute.verify-sweep`; the server rule on a baseline-red constituent (the proof is `PLAN-AR-11`'s).
- Deliverable 4: State Catalogue § `execute.localise-sweep`; `PM-WATCH-PHASE-117`.
- Deliverable 5: State Catalogue § `execute.exit-barrier`; `PM-WATCH-PHASE-17`, `-96`, `PM-WATCH-GEN-25`.
- Left out: the fix balance (`net_worse`, the attribution and size of a fix) is built by `PLAN-CL-85` (Operator decision (2026-12-11, grilling G2)), see Standing Constraints.
- Owed outside: see Standing Constraints.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The worktree initialisation and the task question (tests first, R10, R14).** (a) Verify first: read State Catalogue § `execute.worktree-init` and `execute.task-question`, Filesystem Layout § Worktree Creation and Lifecycle (`01-repository-workspace.adoc:68-80`), `status.schema.json` (`worktree_path` `:163`, `amendments` `:357`), `LinkedWorktrees`, `GitOperations.worktreeAdd`, `worktreeList`, and the types of `PLAN-CL-44` and `PLAN-CL-46`; say which have landed. (b) `WorktreeInit` creates the plan's branch and its worktree at `.marshall/local/worktrees/<plan_id>/` off the plan's base, and records `worktree_path` in one journaled transaction of the plan scope, so the record and the worktree never disagree after a crash: a worktree without the record is adopted, a record whose worktree is gone is recreated from the branch, never a second branch. A re-entry after `loop_back_outline` adopts the existing worktree and changes nothing. `TaskQuestionAmendment` records the answer to a question an executing task asked as an `amendments[]` entry with its `source`, so the pull request body and the landing record list it. (c) Tests on a repository fixture: first creation, a stop between the worktree and the record, a stop between the record and the end of the state, re-entry, a deleted worktree; the amendment entry with its source; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The chain-tail commit and the fates of the deliverable build (tests first, R10).** `ChainTailCommit` decides the commit at the end of a task chain through `git.commit_and_push` with `message_mode=auto_deliverable`: it returns `{commit?, pushed, clean, landed}`, stamps the change ledger with a `kind=change` record carrying the commit, and leaves the tree it found when the chain changed nothing (`clean: true`, no commit, no record); a push refused or a head moved is a returned cause, never a thrown one; `stepped_out` is the state's exit when the commit is deferred to an outer chain. `DeliverableBuildFate` maps the result of the deliverable build of `PLAN-CL-44` to its fates (`green`, `red`, `cancelled`, `indeterminate`), writes the `kind=build` record of the change ledger (`ChangeLedger.append`) and, for a red build, `remediation_cause: deliverable` into the status record (`status.schema.json:343`). The build's scope itself is `PLAN-CL-44` and is read here, not rebuilt. Tests: a chain with a change and one without, a push refused, a head moved, each fate and its ledger record, the cause set on red and absent on green; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The verdict of the verify sweep (tests first, R10).** `VerifySweepVerdict` maps the constituents of the sweep to the exits `all_green`, `red_interaction` (every constituent green alone and the sweep red), `red` (a constituent red) and `cancelled`; a constituent that ended `cancelled` or `indeterminate` is red, never green; a red constituent whose failure the baseline already shows (the server rule on a baseline-red constituent, applying the proof of `PLAN-AR-11` when it has landed and the recorded `BASELINE_RED` ledger record otherwise) is not charged to the plan and sets `assurance_verdict: degraded` with `triage_required`; a sweep that ran against a stale tree is not `all_green`. Tests: each exit from a table of constituent fates, the cancelled constituent, the baseline-red constituent charged to nobody with the degraded verdict, the matched control of the same failure absent from the baseline charged to the plan; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The localising bisection (tests first, R10).** (a) Verify first: read State Catalogue § `execute.localise-sweep`, `PM-WATCH-PHASE-117`, the verdict of deliverable 3 and the worktree operations of the git contract (and `PLAN-PV-01`); say what is missing for a detached worktree at a revision. (b) `LocaliseSweep` finds the first change that makes a `red_interaction` sweep red by bisection over the plan's commits, in a job-private detached worktree and never the plan's own, with at most ⌈log2 n⌉ + 1 builds and the compiled cap of 8; its fact `sweep_culprit` is `found` (a commit), `not_reproduced` (the sweep is green at the head when re-run) or `indeterminate` (a build that could not be judged, the cap spent, or a commit the worktree could not reach); a skipped step is named, never counted as a pass. Tests with a fake build over a sequence of commits: the culprit found at each position and within the build bound, `not_reproduced`, `indeterminate` at the cap and on an unjudged build, the job-private worktree removed on every exit and the plan's worktree untouched; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The exit barrier and the statements (tests first, R10, R14).** `ExitBarrier` lets the phase end only when two gates agree: the pending-tasks gate with a clean tree (no pending task, no uncommitted path) and the freshness gate by `worktree_sha`, which reads `FreshnessGate` of `PLAN-AR-09` (the evidence of the sweep is bound to the head the tree has now). It routes `pass`, `dirty` (an uncommitted path, named), `stale` (with `stale_reasons`), `runnable_open` (a task is runnable) and `none_runnable` (pending tasks, none runnable); a gate that cannot be read is `guard_indeterminate` and never `pass`, whichever gate it is. The developer documentation, one ADR (the exit is the agreement of two gates and an unreadable gate is not a pass), the condensed Phase 5 sections (R05; every anchor stays), `PM-WATCH-PHASE-17`, `-96` and `PM-WATCH-GEN-25` narrowed to what remains, the `doc/Traceability.adoc` lines and the `doc/LogMessages.adoc` records are written with the code. Tests: each route from a table of gate states, a dirty tree with fresh evidence, a clean tree with stale evidence, an unreadable gate, a `worktree_sha` that moved after the sweep; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: the worktree and its record agree after a stop at either point; no second branch is created.
- D2: the chain tail commits once or not at all; every build fate writes its record.
- D3: each exit follows the table; a cancelled or indeterminate constituent is never green; a baseline-red constituent is charged to nobody and degrades the verdict.
- D4: the culprit is found within the bound or the fact says why not; the plan's worktree is untouched.
- D5: an unreadable gate is never a pass; the stale and dirty cases route as stated.
- **No claim that outruns the evidence:** the git and build operations are tested against a repository fixture and fake builds, and a behaviour that only a real build shows is listed as an assumption; a Done-when met by form is reported as such.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the deliverable-build scope and the sweep widening (`PLAN-CL-44`), the envelope task (`PLAN-CL-46`), the task diff record (`PLAN-CL-47`), the protected paths (`PLAN-CL-53`), the freshness derivation itself and the build parsers (`PLAN-AR-09`, `PLAN-AR-04`, `-10`), the baseline-red proof (`PLAN-AR-11`), the remediation allocation and the round records (`PLAN-CL-41`), the commit and the merge path, and the **fix balance** below.
- **The fix balance is `PLAN-CL-85`'s, not this plan's:** the specification's `fix_balance[]` and the fact `net_worse` (the attribution and size of each fix, whether it introduced more findings than it closed, `PM-WATCH-PHASE-116`) need the mapping of a finding's line forward to `raised_at_head`, a diff-hunk read between two revisions that `PLAN-PV-09` adds to the git contract, and the remediation round records of `PLAN-CL-41`; `PLAN-CL-85` builds it (Operator decision (2026-12-11, grilling G2)). The field `introduced_by` exists in `finding-record.schema.json:85`.
- Operator (2026-12-11, grilling pass 2, H31(a)): `PLAN-CL-85` deliverable 1 adds the origin `remediation_fix` and the `{class, round}` member at this plan's `ChainTailCommit` (deliverable 2), after this plan lands (soft order: this plan first); deliverable 2 builds neither and keeps the commit's record open to that addition.
- **Owed outside:** the unit text of the Phase 5 states, the registration of the primitives, the routes and the job wiring, and the execution of the builds a sweep and a bisection run: `plan-marshall/plan-marshall-mcp`; the rendering of the verdict and the culprit: `plan-marshall/pm-mcp-clients`.
- **Operator decisions still owed (R07):** none (the remainder is this plan, delegated decision of 2026-12-10 on `PLAN-CL-45`; the fix balance is `PLAN-CL-85`, grilling G2).
- **ADR rule:** the next free number of the ADR directory at outline time and again before finalize (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; no `pom.xml` edit. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code. Sonar issues are fixed in a pushed commit or dismissed with a stated reason through `plan-marshall:workflow-integration-sonar:sonar_rest transition`.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`).

- OBSERVED: the specification states the Phase 5 states used above (`state-catalogue/03-plan-phases-4-5-land.adoc:76-200`, `phase-workflows/03-q-gate-and-execute.adoc:172-262`) and the worktree lifecycle (`filesystem-layout/01-repository-workspace.adoc:68-80`).
- OBSERVED: the status schema has `worktree_path` (`status.schema.json:163`), `remediation_cause` (`:343`) and `amendments` (`:357`); `ChangeLedger.append` exists (`ChangeLedger.java:62`) and `ChangeLedgerRecord.Kind` has `BUILD`, `CHANGE`, `COMMIT`, `JOB`, `TASK_DIFF` and `BASELINE_RED` (`ChangeLedgerRecord.java:88-100`).
- OBSERVED: no class implements these states; no source under `pm-*/src/main` names `sweep_culprit`, `red_interaction` or `guard_indeterminate`.
- OBSERVED: `GitOperations` has `worktreeAdd`, `worktreeList`, `worktreeRemove`, `commit`, `push` and no status, merge-base, blame or diff read (`GitOperations.java:54-130`).
- HYPOTHESIS: the freshness gate reads `FreshnessGate` of `PLAN-AR-09` deliverable 1 (`core.build`); verify first, and if it has not landed deliverable 5 takes the freshness verdict as an input and reports the adapter.
- HYPOTHESIS: the baseline-red proof of `PLAN-AR-11` is a type deliverable 3 can call; verify first, and fall back to the `BASELINE_RED` ledger record, said in the note.
- HYPOTHESIS: a detached worktree at a revision can be made with `worktreeAdd` and a start point; verify first, and report what `PLAN-PV-01` must add.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/WorktreeInit.java` (new; names at the outline)
- `pm-workflow/src/main/java/de/planmarshall/workflow/execute/TaskQuestionAmendment.java` (new)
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

Not surface (R19): `pm-core` stores and the build package (`PLAN-AR-09`), `GitOperations` (a read it lacks is `PLAN-PV-01`'s), `ChangeLedger`, every `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-44, PLAN-CL-46, PLAN-CL-47
- Waits outside this epic: `PLAN-AR-09` (deliverable 1, `FreshnessGate`) for deliverable 5; `PLAN-AR-11` (the baseline-red proof) for deliverable 3; `PLAN-PV-01` (status, merge base, worktree reads) for deliverables 1, 4 and 5. None blocks the pure logic, which is tested against ports; the adapters are reported.
- Overlaps: `workflow-execute.adoc`, `WorkflowLogMessages`, `WorkflowGenerators` and `doc/Traceability.adoc` are shared with `PLAN-CL-44`, `-46` and `-47`; `PLAN-CL-53` (protected paths) reads the same worktree and takes append-only edits.
- Consumers: `PLAN-CL-85` deliverable 1 adds the origin `remediation_fix` and the `{class, round}` member at deliverable 2's `ChainTailCommit` (soft order: this plan first; Operator (2026-12-11, grilling pass 2, H31(a))); `PLAN-CL-12` and the landing record read the fix balance, which `PLAN-CL-85` builds.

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
