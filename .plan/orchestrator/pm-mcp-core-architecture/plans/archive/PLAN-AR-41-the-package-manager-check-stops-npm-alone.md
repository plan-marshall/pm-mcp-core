# PLAN-AR-41: The package manager check stops npm alone

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
package: `worktree-build-and-wait-gaps`, what the landing of its task 1 left; the row of `doc/plans/README.adoc` stays `open`

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-41-the-package-manager-check-stops-npm-alone.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s8), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R18, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `core-buildsystem.adoc`, `runtime-job.adoc`, `workflow-dialect.adoc`. ADRs: `core-buildsystem/004` amended (the limits of the check, the package at the root), `runtime-job/045` amended (whose preparation is left out), `core-build/017` corrected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.
- **Verify first.** Every claim below was read or tried at `main` `04f9c027c` (2026-12-31), after PLAN-AR-37 (#1376) and PLAN-CL-122 (#1379, #1380) had landed. Re-read them at your start.

## Objective

Since PLAN-AR-37 a package of Yarn, pnpm or Bun is refused by name instead of being installed with npm. The check does more than that: where a project has a setup script, the refused npm step stops every build and every worker of a new worktree for good, Maven's too, and a workspace pattern of 160 bytes makes the daemon build a billion strings. And every npm command scoped to the package at the root carries `--workspace`, which npm refuses there, so a project with one package cannot run a task's verification. This plan confines the check to npm, bounds it, lets the package at the root run, and corrects what the documents say of it.

## Provenance

- The landing analysis of PLAN-AR-37 (`landings/PLAN-AR-37.md`): L1-1 to L1-3, L2-1 to L2-8, L3-1 to L3-7, each re-read by the orchestrator, the behaviour of npm and SnakeYAML tried.
- A plan of its own and not a part of PLAN-AR-40, which already has five deliverables (standing rule R22 point 3), waits for two others, and builds on the same check.

## Deliverables

Four deliverables, one commit per concern, in this order.

1. **A package of another manager stops npm and nothing else (tests first).** (a) The preparation of a tree leaves out npm where the package at the root of the tree belongs to another manager or cannot be checked, by the one check of `OtherPackageManager`: no step is due for it, not before the setup script and not before an npm build. (b) The setup script, the builds of the other build systems and the workers then start as if npm were not enrolled. (c) An npm job there is refused as today, `verb_not_supported` before anything starts. (d) The check is asked at each start, so a tree whose package becomes npm's gets its preparation, and one that stops being npm's holds nobody up.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The check is bounded and says what it found (tests first).** (a) A workspace pattern is compared without building all its expansions, or a pattern beyond a small fixed bound makes the answer "could not be checked"; the time of the whole check is bounded by the size of the files it reads. (b) Whatever the YAML or JSON reader throws for a file's content is "could not be checked", never an exception out of the start of a job. (c) A form of a pattern the check does not know, such as `[ab]` or `+(a|b)`, is never read as "no member": where the directory above belongs to another manager the answer is "could not be checked", and where it is npm's nothing changes. (d) The name of the manager is taken from the field only in the form of a package name of npm with a bounded length; the `@` that parts name and version is not the first character, so `@pnpm/exe@9` is another manager. Any other text answers "another package manager" without repeating it. (e) The reason says why a `package.json` was refused; "not valid JSON" is kept for text that is none, and a member that occurs twice is named as that.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The package at the root runs without `--workspace` (tests first).** (a) A job of npm scoped to the package at the root of the tree leaves the module-argument group out, for every source of the template; npm runs the script of the package it stands in. A job scoped to a member keeps the group. (b) Verify first how the caller names that module, by its path `.` or by its name, and cover each form that can arrive. (c) What the job says of its scope does not change: its record, its budget key and its ledger row name the module as before. (d) Domain Extensions 08, _Commands a Project Names Itself_, states the rule.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The documents and the tests say what is so.** (a) `core-buildsystem.adoc`, `runtime-job.adoc` and the row of `owed-outside.adoc` name the methods that exist and their parameters; the guide says that `pnpm-workspace.yaml` is read and what it decides. (b) They say where the manager's name stands: in the log line of the refusal and in the answer of the lookup, while the job carries the code alone. Domain Extensions 08 says the same, and says that a lockfile counts when it is there, tracked or not. (c) ADR `core-build/017` names PLAN-AR-37 as the source of its amendment. (d) `workflow-dialect.adoc` and the Javadoc of `Projection` list the same places that are read from the text again, those the code reads. (e) The Javadoc of `VerifyNotResolvePipeline` says what bounds the time stage 3 holds the lock. (f) `PM-WATCH-EXT-51` has a guard that names what is tested, and says without a gap who owns what remains. (g) `PackageManagerRefusalTest` proves "nothing was started" with a job that goes through the runner, and `TreePreparationTest.npmTemplate` asserts "another template stays" on `install`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) in a new product worktree with a Maven and a Yarn descriptor at its root, npm and a setup script enrolled, the script runs, a Maven build and a worker start, and an npm build is refused `verb_not_supported`; the first of them fails at the merge base; the same holds for a `package.json` that cannot be checked; (2) a pattern with thirty groups of two is answered within a second in a small heap, `packages: !!int x` is a refusal and no exception, `packages/[ab]` in a pnpm project does not let npm run in `packages/a`, `@pnpm/exe@9` is refused, and no line break or text beyond the bound out of a `package.json` reaches the detail of a refusal; (3) `module-tests` scoped to the root package renders `run test` without `--workspace` for a project of one package and for one with workspaces, and scoped to a member with it; the job's record names the module in both; (4) a search finds no mention of `OtherPackageManager.check`, no sentence of the named documents says otherwise than the code, and each of the two changed tests fails when the behaviour it names is broken in the working tree, with the failure quoted in the pull request.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (the skill `runbook-lane` of `plan-marshall`), not `land-spec`. "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **Settled (Orchestrator, 2026-12-31):** the npm step is left out and not reported as failed, because the project does not build with npm there and an npm job still says so (~80 %). A package that cannot be checked is treated the same way (~75 %). The rule for the root package sits where the template is rendered, so that templates already enrolled follow it (~75 %). The refusal keeps its shape, a code without text, as every other one (~80 %).
- The check stays fail-closed for npm: whatever cannot be checked never runs npm.
- Out of scope: the standalone packages and their templates (PLAN-AR-40); support for pnpm, Yarn or Bun; the reader of JSON itself, whose strictness holds for every descriptor; the onboarding (R24).
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- No dependency or plugin is added; no new hand-written test double. No test reads the specification (R10): the scan `DocumentReadScanTest` of each module fails for one, and a list this plan changes in the specification is changed in the test that holds it. Quality must not fall; no assertion is weakened.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, beside the build gate of the lane at the head. Where this line and the lane differ on how a build is started, waited for or combined, the lane holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests), `EpicWorktreeTest.deletedWorktreeRecreated` and `CreateScopeMovedDocumentsTest` (`completes`, `stoppedAndReconciled`) fail and pass on Linux. A full build on macOS whose log names these alone counts as green; any other failure is judged as the lane says.
- Review: the lane says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: the preparation of a new tree with an enrolled script holds a step for every build system with an enrolled tool, before the script, and nobody asks which package manager the package at the root has — read at `TreeRequirements.of` and `install`.
  - verdict: corroborated | checked_at: 04f9c027c | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: TreeRequirements.java:128-134 and :285-288 read at 04f9c027c
- OBSERVED: a step that was refused is not done, so it is the first one again at the next start, for every build and worker of the tree — read at `TreePreparation.before`, `isDone` and `refused`.
  - verdict: corroborated | checked_at: 04f9c027c | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: TreePreparation.java read at 04f9c027c
- OBSERVED: `expandBraces` builds the whole list of the expansions of a glob before one is compared, and nothing bounds their number — read at `OtherPackageManager.expandBraces` and `matchesPattern`.
  - verdict: corroborated | checked_at: 04f9c027c | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: OtherPackageManager.java read at 04f9c027c
- OBSERVED: SnakeYAML 2.7 throws `NumberFormatException` for `packages: !!int x` and `IllegalArgumentException` for a wrong `!!binary`, and neither is a `YAMLException` — tried.
  - verdict: corroborated | checked_at: 04f9c027c | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: run in jshell against snakeyaml-2.7.jar on 2026-12-31
- OBSERVED: npm 9.2.0 ends `npm run test --workspace .` with `No workspaces found`, with the name of the root package too, in a project with one package and in one with workspaces — tried.
  - verdict: corroborated | checked_at: 04f9c027c | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: run on 2026-12-31 with npm 9.2.0 in both kinds of project
- OBSERVED: `derive-verification` scopes a command to the owning module, and the root of the project owns every path no other module owns — read at `DeriveVerification` and `OwningModule`.
  - verdict: corroborated | checked_at: 04f9c027c | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: DeriveVerification.java:183-206 and OwningModule.java:78-91 read at 04f9c027c
- OBSERVED: a refused job carries the code of its reason alone, and the text with the manager's name goes to the log — read at `SubprocessJobRunner.examine` and `VerifyNotResolvePipeline.refused`.
  - verdict: corroborated | checked_at: 04f9c027c | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: both read at 04f9c027c
- HYPOTHESIS: the module of a command arrives at the job as the path of the module — confirm at the callers of `JobRequest` and at `VerificationPlan.Command` before deliverable 3 (verify-at-outline).

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/buildsystem/OtherPackageManager.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/TreeRequirements.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/VerifyNotResolvePipeline.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/Projection.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/buildsystem/OtherPackageManagerTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ArgumentCheckTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/PackageManagerRefusalTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/TreePreparationTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/TreeSetupJobTest.java`
- OBSERVED: `doc/specification/domain-extensions/08-catalogue-records.adoc`
- OBSERVED: `doc/implementation-watch/domain-extensions.adoc`

Guides, ADR directories, `doc/Traceability.adoc` and `owed-outside.adoc` are shared bookkeeping (R08, R19) and no surface.

## Dependencies and Sequencing

- It needs no other plan. PLAN-AR-37 and PLAN-CL-122 have landed.
- Beside PLAN-AR-39 and PLAN-AR-38: no class in common. PLAN-AR-39 corrects one sentence of `PM-WATCH-EXT-51` too; whoever merges second keeps both.
- Before PLAN-AR-40, which changes `ArgumentCheck` and the preparation of a tree again.
- Overlaps with: PLAN-KIT-20 and PLAN-KIT-22 (`08-catalogue-records.adoc`, another section), PLAN-CL-124 and PLAN-CL-125 (`ArgumentCheck`), PLAN-CL-127 (`TreeRequirements`). The pairing is checked at the emit.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-41-the-package-manager-check-stops-npm-alone.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
