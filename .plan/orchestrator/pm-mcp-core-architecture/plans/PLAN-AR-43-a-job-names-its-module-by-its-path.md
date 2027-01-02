# PLAN-AR-43: A job names its module by its path

epic: pm-mcp-core-architecture
workstream: WS-06-recorded-red-leftovers
lane: runbook
runner: land-spec
package: `worktree-build-and-wait-gaps`, task 1; the row of `doc/plans/README.adoc` stays `open`

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-AR-43-a-job-names-its-module-by-its-path.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s8), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R18, R19, R20, R23, R24.

Plan parameters:

- R06 developer documentation: `runtime-job.adoc`, `core-buildsystem.adoc`, `core-discovery.adoc`, `workflow-dialect.adoc`. ADRs: `core-buildsystem/004` amended (what the check answers, and the path); a new one in `runtime-job` (a build job passes the path of its module).
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.
- **Verify first.** Every claim below was read at `main` `2db5405a4` (2027-01-02), after PLAN-AR-41 (#1387), and no file of the surface changed up to `82a805db5`. Re-read them at your start and again before deliverable 1.
- **Two open pull requests touch the same classes.** #1389 (PLAN-CL-124) changes `ArgumentCheck`, `JobRequest` and `ArgumentCheckTest`, #1402 (PLAN-CL-127) `SubprocessJobRunner` and `TreeSetupJobTest`. The operator had this plan emitted on 2027-01-02 before they merged, so the part they do not touch comes first; see the order of the deliverables.

## Objective

A build job scoped to one module passes the id discovery gave the module. The build tools do not know that id. Maven takes `-pl pm-provider-ci` for a path and finds no such project, because the module lies in `pm-providers/pm-provider-ci`; npm finds no workspace `acme-web` for the package `@acme/web`. So a job of a module in a subfolder fails, in this repository too. The path of the module works with Maven, Gradle and npm alike. After this plan a job passes the path. The plan also repairs what PLAN-AR-41 left in the check for another package manager: a file that still throws, and a version range of npm that is now refused.

## Provenance

- `landings/PLAN-AR-41.md`: L3-1 to L3-7, L2-1 to L2-8. The Maven half of the first deliverable was found on 2027-01-02 while L3-3 was checked; it is older than this epic's plans.

## Deliverables

Three deliverables, one commit per concern, **in the order 2, 1, 3**. Deliverable 2 shares no file with an open pull request. Before deliverable 1, and again before the merge, look at #1389 and #1402:

- Merged: take `main` in first and build on it. #1389 renders the `mutation` template in a place of its own (`MutationTemplateRenderer.render`, called from `ArgumentCheck.build` with the module); it gets the path too.
- Still open: do not wait for it. Keep the changes in the shared classes small, move nothing there that the deliverable does not name, and say in the landing message that the later pull request has to pass the path at that call.

1. **A build job passes the path of its module (tests first).** (a) `{module}` in a template is replaced by the path of the module below the root of the tree, for every build system. The request, the job record, the budget key and the ledger keep naming the module as they do today. (b) `JobRequest` carries the path of each module, as discovery knows it, in place of the bare set of ids and of `rootModuleId`. A module without an entry is refused `argument_rejected`, as an unknown one is today. (c) The package at the root is the module with the path `.`: npm gets no `--workspace` for it, Maven and Gradle get `.`. Guessing it from the name in `package.json` and from the form of an id goes, and so do the constructors of `JobRequest` that only leave a member out (pre-1.0, no shims). (d) The path passes the same check as every build argument, so none is taken for an option. (e) Domain Extensions 06 (_Typed Placeholder Validation_, which allows "path or coordinate") and 08 say that it is the path; `owed-outside.adoc` gets the row for `plan-marshall-mcp`: the assembly hands over the path of each module from its snapshot.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The check for another package manager always answers, and knows npm's own forms (tests first).** (a) No content of `pnpm-workspace.yaml` or `package.json` throws out of `OtherPackageManager`: `!!map x` and `packages: !!str [a]` end in a `ClassCastException` today. Such a file answers `Unchecked`. A generic `catch` needs its row in ADR `doc/adr/035`. (b) `packageManager` is npm's wherever the name before `@` is `npm`, whatever follows: `npm@^10.8.0` is refused since #1387. (c) A pattern that starts with `/` or with `!!` is read as npm reads it; today it counts as no member, and npm runs in another manager's workspace. (d) Where the owner is npm's, the number and the size of its patterns decide nothing; a root with 65 workspaces written out is refused today. (e) A `package.json` whose number is too large is not called "not valid JSON".
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The documents and tests say what holds.** (a) The Javadoc of `Projection` (line 81) no longer says that the lines of `start` are read again. (b) `TreePreparationTest.npmTemplate` reads the template `install` before the lockfile is written, so that it fails without the comparison it stands for. (c) ADR `core-buildsystem/004` (line 80) and the watch entry in `domain-extensions.adoc` say what the check catches. (d) The class Javadoc of `OtherPackageManager` names `pnpm-workspace.yaml`, and that of `inspectInWorkspace` every file the walk stops at. (e) Domain Extensions 08, ADR 004 and `runtime-job.adoc` say that a `pnpm-workspace.yaml` in the directory of the package makes it pnpm's. (f) `TreeSetupJobTest`: "the record names the module" asserts a value the test passed in itself and is replaced by one the runner writes, or dropped; a test covers a root package that becomes npm's and one that stops being it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) for a module `pm-provider-ci` in `pm-providers/pm-provider-ci` the shipped template gives `-pl pm-providers/pm-provider-ci`, for Gradle `-p` with the path, and for a package `@acme/web` in `packages/web` npm gets `--workspace packages/web`; the module at the root gives `-pl .` and `-p .`, and npm no group; an unknown module and a path that starts with `-` are refused; the record and the budget key name the module as before; `rootModuleId` is in no source and no document; the first of these tests fails at the merge base; (2) each file deliverable 2 names gives the answer it names, a start of a Maven job in a tree with such a `pnpm-workspace.yaml` and a setup script runs, and a generated set of YAML texts with every standard tag on a scalar, a list and a mapping throws nothing; (3) no sentence named in deliverable 3 is left, and the tests of 3(b) and 3(f) fail when the code they cover is taken out (said in the pull request, per test).

## Standing Constraints

- **Runner (operator, 2027-01-02): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`). "The progress note" in this spec means its progress file. One pull request. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge.
- **Settled (orchestrator, 2027-01-02):** the path and not the coordinate, because Maven (`-pl libs/web`), Gradle (`-p`) and npm (`--workspace packages/web`) all take it and every module has one; tried with Maven 3.9.16 and npm 9.2.0 (~85 %).
- **Fails closed stays:** what the check cannot decide refuses the npm job alone; the script, the other builds and the workers start (PLAN-AR-41 deliverable 1).
- Out of scope: standalone npm packages (PLAN-AR-40, which builds on the path); the assembly that fills the request (R24).
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- No dependency or plugin is added; no new hand-written test double. No test reads the specification (R10): the scan `DocumentReadScanTest` of each module fails for one, and a list this plan changes in the specification is changed in the test that holds it. Quality must not fall; no assertion is weakened.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `verify -Pintegration-tests -pl pm-runtime -am` green, run as `land-spec` says, the full `verify` at the head included. Where this line and `land-spec` differ on how a build is started, waited for or combined, `land-spec` holds. Every assertion carries a message of 20 to 60 characters.
- Known on `main`, not this plan's: on macOS `UnitPlacementTest` (three tests), `EpicWorktreeTest.deletedWorktreeRecreated` and `CreateScopeMovedDocumentsTest` (`completes`, `stoppedAndReconciled`) fail and pass on Linux; `land-spec` says how a full build is judged there.
- Review: `land-spec` says when a reviewer is triggered; this plan keeps the stricter form of its First Instruction. Every thread is replied to and resolved before the merge.
- Sonar: the open-finding read at the head is `0` and the quality gate is green before the merge; `unknown` for a failed read, never `0`. Issues are fixed in a pushed commit; the run dismisses none without the operator's word.

## Claim Labels

- OBSERVED: `ArgumentCheck.arguments` puts the module as the request names it into the group, and the derived command names the id of discovery — read at `ArgumentCheck.java` and `VerificationPlan.Command`.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the named sources are unchanged between 2db5405a4 and 82a805db5
- OBSERVED: the id of a Maven module is its artifact id and that of an npm package its cleaned name — read at `DiscoveryParsers.java`.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the named sources are unchanged between 2db5405a4 and 82a805db5
- OBSERVED: Maven 3.9.16 answers `Could not find the selected project in the reactor` to `-pl acme-web` for a module in `libs/web`, and takes `-pl libs/web` and `-pl .` — run on 2027-01-02.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the named sources are unchanged between 2db5405a4 and 82a805db5
- OBSERVED: npm 9.2.0 answers `No workspaces found` to `--workspace acme-web` for `@acme/web`, and takes `--workspace packages/web` — run on 2027-01-02.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the named sources are unchanged between 2db5405a4 and 82a805db5
- OBSERVED: SnakeYAML 2.7 throws `ClassCastException` for `!!map x` and for `packages: !!str [a]`, and both catches name `YAMLException` and `IllegalArgumentException` alone — run on 2027-01-02, read at `OtherPackageManager.java`.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the named sources are unchanged between 2db5405a4 and 82a805db5
- OBSERVED: the version after `npm@` has to match a pattern without `^`, `>`, `~` and `*`, else another manager is answered — read at `declaredManager`.
  - verdict: corroborated | checked_at: 82a805db5 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: the named sources are unchanged between 2db5405a4 and 82a805db5

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/buildsystem/OtherPackageManager.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscovery.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobRequest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dialect/Projection.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/buildsystem/OtherPackageManagerTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ArgumentCheckTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/TreePreparationTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/TreeSetupJobTest.java`
- OBSERVED: `doc/specification/domain-extensions/06-configuration.adoc`
- OBSERVED: `doc/specification/domain-extensions/08-catalogue-records.adoc`
- OBSERVED: `doc/implementation-watch/domain-extensions.adoc`

The tests of `pm-runtime` that build a `JobRequest` change with it. Guides, ADR directories, `doc/Traceability.adoc` and `owed-outside.adoc` are shared bookkeeping (R08, R19) and no surface.

## Dependencies and Sequencing

- Waits outside this epic (R23): none. PLAN-CL-124 (#1389) and PLAN-CL-127 (#1402) are open and share classes; the order of the deliverables says what to do.
- PLAN-AR-42 has landed (#1399) and shares no class. PLAN-AR-40 comes after this plan.
- Overlaps with: PLAN-CL-124, PLAN-CL-125 (`ArgumentCheck`, `JobRequest`, `SubprocessJobRunner`), PLAN-CL-127 (`SubprocessJobRunner`, `TreePreparationTest`, `TreeSetupJobTest`), PLAN-CL-130 (`SubprocessJobRunner`), PLAN-KIT-22 (`08-catalogue-records.adoc`), PLAN-SE-20 (`06-configuration.adoc`). The pairing is checked at the emit.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-43-a-job-names-its-module-by-its-path.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
