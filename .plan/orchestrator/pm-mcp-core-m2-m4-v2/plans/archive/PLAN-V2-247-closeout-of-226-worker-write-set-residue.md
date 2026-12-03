# PLAN-V2-247: The closeout of PLAN-V2-226: the three sentences the sweep missed, the two resolution helpers that disagree, the probe that gets no caches, and the tests that can still collide or pass on one segment

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
origin: the three-layer analysis of the landing of PLAN-V2-226 (`landings/PLAN-V2-226.md`, #707 `de590ba5`, the orchestrator's analysis of 2026-12-03, a read-only leaf whose decisive points the orchestrator re-read at their lines): D1 to D3 hold, no layer-3 blocker and no layer-3 major; what is left is three residual sentences of the class D1 corrected (the lane's repeat of the sweep covered only the patterns it listed), a real-path helper that does not resolve a missing root the way the containment helper does, a `forJob` Javadoc that describes the caller and not the method, two cells that cannot fail on the shape they guard, the probe under-supply the lane reported as a lead, and the lane's own residue (a symlink-reached `requireOutside`). No staged plan owns `JobConfinementComposer`, so the leftovers are staged as one regular closeout plan.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-247-closeout-of-226-worker-write-set-residue.md` and is queued as one row file, `queue/PLAN-V2-247.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07 (the question below), R08, R10 (every new test fails on the scratch mutation it names, by log id; a mutation that does not fail the test is reported, the test is not kept), R11, R13, R14, R18, R19, R20.

Plan parameters: R06 — developer documentation `pm-runtime/doc/developer/runtime-job.adoc` (read and corrected where it names a behaviour that changed); ADR directory `pm-runtime/doc/adr/runtime-job/` (ADR 020 is amended, not replaced); layout WS-06. **Read the skills first (R20):** `java-core`, `junit-core`, `javadoc` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-dev-java/skills/` and `cui-testing` of `pm-dev-java-cui`, `ref-asciidoc` of `pm-documents`; say in the first progress note which you read. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-226 stated the temp exception in every passage its sweep found and made the worker write set follow a symlinked layout. The analysis read the merged code and found no defect that opens a write: the real-path decision is sound and every new test fails at the base. What remains is small and specific. Three sentences of the same class were not in the sweep's pattern list, so the lane's "a repeat of the sweep finds no such sentence" holds only for the patterns it named. `projectUnderSystemTemp` resolves a missing root to itself while `contains` resolves it through its longest existing ancestor, so a root that does not exist yet below a link into the temp directory is caught by the one and not by the other. `requireOutside` still compares normalized paths. `forJob` carries a `PROBE` branch no caller reaches and a Javadoc that describes the caller. One test draws two names from a generator that can collide, and one pins an ancestor walk with a single missing segment. And the probe is started without the caches and harness paths the specification names. This plan states, closes or pins each; it adds no dependency.

**Ask at refine (R07), question 1 — the probe's caches and harness paths.** `SubprocessJobRunner.startProbe` calls `confinementComposer.forProbe(first.jobId(), checkoutRoot, List.of(), candidate.kind() != ProbeCandidate.Kind.SCRIPT, List.of())`, so a script probe gets only its checkout root and a harness probe none of its profile's writable paths nor its data directory, while `02-confinement-and-environment.adoc:131` gives a checkout's script the build set and caches and a harness probe its `headless.writable_paths` plus data directory, and `forProbe`'s contract names both. The guide (`runtime-job.adoc:345`) states the gap and says the caller owes the lists, but the caller is `SubprocessJobRunner` in this same module. (A) *Supply them:* `startProbe` reads the toolchain caches and the harness profile's writable paths where it already reads the enrolment and passes them, and a cell pins each; the guide's gap sentence goes. (B) *State the under-supply as the specification of today:* `02-confinement-and-environment.adoc:131` and the guide say a probe runs with its checkout root alone until a plan supplies the lists, and no code changes. **Recommendation: (A), confidence 60** — the lists exist on the enrolment and the specification names them; the cost is the read of the harness profile in the probe path, which this plan reads first. Below the run threshold: it is put to the operator at the refine and nowhere else.

## Deliverables

All references are read at `de590ba5` (`origin/main` after #707) and re-read at the head of `main` before editing; drop what a merge since then settled (PLAN-V2-252 and 246 also edit `pm-runtime/job` and `start` and are staged) and name the commit.

1. **The sentences the sweep missed, and the Javadoc that describes the caller.** (a) `doc/specification/workflow-dsl/05-primitives.adoc:81` ("under confinement the worker's write set holds only its plan worktree and `.marshall/local/temp/`") omits the `write_paths` entries inside the root that `02-confinement-and-environment.adoc:18`, `02-planning-lanes-phases-3-4.adoc:241` and `06-reusable-sub-workflows.adoc` now state; `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc:240` ("Under confinement a worker cannot write the main checkout, so neither check reads it") is the absolute claim `02-confinement-and-environment.adoc:18` carried before #707; `doc/implementation-watch/phase-workflows.adoc:225` ("a `writer` worker's write to the main checkout is refused by its write set") has the same shape. Run the sweep again with the patterns `cannot write the main checkout`, `refused by its write`, `holds only its plan worktree`, `write set` beside `main checkout`, record the patterns and the hit count with an outcome per hit, and correct each sentence that gives the main checkout to no worker without the `write_paths` exception. (b) The Javadoc of `JobConfinementComposer.forJob` says a probe "composes its own set (`forProbe`) and does not reach this method"; the method still has a `case PROBE` branch (`JobConfinementComposer.java:235-238`) that no caller reaches (`SubprocessJobRunner.java:625` and `:1031` never pass the probe kind). Either the branch goes and the method refuses a probe kind with an `IllegalArgumentException` that names `forProbe`, or the Javadoc says the branch exists for the kind switch and is unreached; the outline names which, and a cell pins the choice.
   - Skills: pm-documents:ref-asciidoc, pm-dev-java:javadoc, pm-dev-java:java-core
   - Persona: documenter
2. **The two resolution helpers and the two cells.** (a) `projectUnderSystemTemp` (`JobConfinementComposer.java:344-349`) resolves through `realPathOrNormalized`, which returns the path itself when `toRealPath` throws; `resolvedThroughExistingAncestor` (`:311-327`), used by `contains`, climbs to the longest existing ancestor. A project root that does not exist yet and lies below a link into the system temp directory is therefore dropped by the containment filter and not recognised by `projectUnderSystemTemp`, so a worker keeps the system temp. Make the two use one helper and add the test (a root below a link, the root itself absent) that fails on the old code; assert both the write set and `workerTemp`. (b) `nonWriterDropsMissingEntryBelowALink` (`JobConfinementComposerTest`, about `:560-573`) uses one missing name, so a mutant that reverses `missing.addFirst` to `addLast` passes; add a case with two missing segments below the link and run that mutation. (c) `buildJobKeepsSystemTempInSymlinkedLayouts` (about `:490-515`) draws two link names from `words()` into one `@TempDir`; a collision raises `FileAlreadyExistsException` and fails the test nondeterministically (about 0.2 %): draw the second name until it differs, or derive both from one draw. (d) `requireOutside` (`:420-428`) compares normalized paths, so a `write_paths` entry that is a symlink to the runtime base or to `~/.plan-marshall` passes the refusal and the Landlock rule then covers the base inode; the spec of PLAN-V2-226 named this a lead only. Read it at the head; if the refusal can be made real-path without a design choice, do so with a cell that fails on the old code, otherwise record the reason in the landing message and in ADR 020 and leave it.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The probe's lists (the answer to question 1).** Apply the answer: under (A) `startProbe` passes the toolchain caches and the harness profile's writable paths and data directory, a cell per kind (a script probe reaches the caches, a harness probe its profile paths, a harness probe's data directory) fails on a scratch mutation that passes `List.of()` again, and `runtime-job.adoc:345` and its gap sentence are corrected; under (B) the specification line and the guide say what the runner supplies today and a cell pins the empty lists so a later change is a decision.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer

**Done when:**
- Deliverables 1 to 3 hold at the head of `main`; the answer to question 1 is recorded in the landing message and the pull request.
- A repeat of the sweep of 1(a) at the end finds no sentence that gives the main checkout to no worker, or the system temporary directory to every job, without its exception; the patterns and the hit count are recorded with an outcome per hit.
- Every new or changed test of 2(a), 2(b), 2(c), 2(d) where it is changed, and 3 fails on the scratch mutation it names (a log id each); a mutation that does not fail its test is reported.
- No sentence of a changed Javadoc, ADR, guide or specification is stronger than the code or the test it names.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit — read the four files #707 had rewritten, `WorkflowValidator`, `RoleKeywordsSpecificationParityTest`, `OnboardRunSchemaParityTest`, `ConfigKeyRegistryTest`, and say whether the gate leaves them untouched at the head), `verify -pl pm-runtime -am`, each with a log id, targeted `-Dtest` where a full verify exceeds the host's budget.
- Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.** The question is asked at refine and nowhere else.
- **Not reopened:** the temp exception itself (ADR 020), the `write_paths` filter of #707, the role-class write set.
- **Not this plan's:** the owner of `.marshall/local/temp` (a writer can start with a `TMPDIR` that does not exist until the assembly creates it; owner-register E28), the specification of a plan that already shipped.
- **No dependency or plugin is added.** No more than 100 files per pull request.
- **Sonar:** an open finding is fixed in a pushed commit, or dismissed ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
- **Tests that can fail.** A new test fails on the code it guards (a failing run or a mutation, by log id); a test of a refusal asserts the reason, not only the type (`CLAUDE.md`, R20); a symlink test carries `@EnabledOnOs({LINUX, MAC})` and uses `@TempDir`.

## Claim Labels

All lines read at `origin/main` `de590ba5` on 2026-12-03 (the leaf's reading; the orchestrator re-read each decisive point at its line).

- OBSERVED: `projectUnderSystemTemp` resolves through `realPathOrNormalized`, which falls back to the unresolved path, while `resolvedThroughExistingAncestor` climbs to the longest existing ancestor — `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java:311-327,344-362`
- OBSERVED: `forJob` still has a `case PROBE` branch and its callers do not pass the probe kind — `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java:235-238`, `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java:625,1031`
- OBSERVED: `startProbe` passes `List.of()` for the toolchain caches and for the harness writable paths — `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java:768-769`
- OBSERVED: three sentences of the corrected class remain — `doc/specification/workflow-dsl/05-primitives.adoc:81`, `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc:240`, `doc/implementation-watch/phase-workflows.adoc:225`
- OBSERVED: nothing in a `src/main` tree of this repository creates `.marshall/local/temp`; the constant and its Javadoc are the only hits — `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java:91,276,378`
- HYPOTHESIS (the leaf's reading, not re-run): `requireOutside` compares normalized paths and a symlink to the runtime base passes it — confirm/refute at the head (verify-at-outline) — `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java:420-428`
- HYPOTHESIS: a mutant that reverses `missing.addFirst` to `addLast` passes `nonWriterDropsMissingEntryBelowALink` and the two-name draw of `buildJobKeepsSystemTempInSymlinkedLayouts` can collide — confirm/refute by the scratch mutation and the draw range (verify-at-outline)
- Verify-first clause: if a merge since `de590ba5` settled a statement or a cell, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobConfinementComposerTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/SubprocessJobRunnerTest.java`, `pm-runtime/doc/developer/runtime-job.adoc`, `doc/specification/job-runtime/02-confinement-and-environment.adoc`, `doc/specification/workflow-dsl/05-primitives.adoc`, `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc`, `doc/implementation-watch/phase-workflows.adoc`.
- HYPOTHESIS (edited only where the cell is found, or by the answer to a question): `pm-runtime/doc/adr/runtime-job/020-the-worker-write-set-follows-the-role-class.adoc`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobEnvironmentComposerTest.java`.

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-226 is merged, #707).
- Overlaps with: the gate decides against the in-flight plans at emit. `SubprocessJobRunner` is also edited by the closeouts PLAN-V2-252 (slot release) and PLAN-V2-246 (stall clocks); whichever merges second re-reads its lines.
- Adjacent to: owner-register E28 (the assembly creates the writer's `TMPDIR`).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-247-closeout-of-226-worker-write-set-residue.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
