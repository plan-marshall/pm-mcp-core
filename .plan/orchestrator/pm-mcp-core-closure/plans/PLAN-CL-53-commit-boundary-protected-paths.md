# PLAN-CL-53: The protected paths of the commit check: every family and the hold

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
package: commit-boundary (Task 1 and the remaining families of Task 2)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R14, R19, R20. (R10: every claim is proved by a test that fails first; R14: `core.store` change.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` § Protected Paths and `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc`; ADR directories `pm-core/doc/adr/core-store/` and `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/` (next free number at outline time, R11).
- R12 log message holder: `CoreLogMessages` or the provider's holder, next free identifier of its level, and `doc/LogMessages.adoc` [append]; a record only where a deliverable needs one.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A worker that changes harness configuration, CI configuration, an editor auto-run file, a hook definition or `.marshall/**` acts outside the plan once the change is merged, so the specification holds such a commit for one operator decision on the diff of exactly those paths. At `820d9a5c` the matcher `ProtectedPaths` knows only the hook family and has no caller, and the footprint check of `git.stage-and-commit` never asks it. This plan completes the matcher's families and makes the footprint check hold a plan's commit (`ScopeType.PLAN`) that touches a protected path (condition `footprint_violation`, kind `protected_path`), covering exactly the diff the operator accepted; the server's own epic and workspace commits are not held. It builds no operator route, no unit text and no `fix` task.

## Provenance

- `commit-boundary` Task 1 (the protected-path decision at the commit check): deliverable 2 builds the in-repo part (the check, the facts, the covered diff); the operator's `accept` and `refuse` act, the `fix` task and the question's text are owed outside.
- Task 2 (the lift removal): done at `820d9a5c` (`ProtectedPaths` takes no declaration, ADR `core-store/091`) and not carried; its `references.schema.json` description is done (`references.schema.json:29`).
- `PM-WATCH-PHASE-130` and `PM-WATCH-PHASE-131` (the other families and the commit check over them): deliverables 1 and 2.
- regr carry W9 (`ProtectedPaths` has no caller): closed by deliverable 2.
- The package's "Left out" paragraph (the main-checkout clause not conditional on confinement) is stale: `CommitSite.mainCheckoutBreaches` is the commit site's decision and is empty under enforced confinement (`CommitSite.java:116-133`, ADR `provider-git-primitive/012`); deliverable 2 corrects the package file.
- Owed outside: the operator act and route that end the hold, the `fix` task and the question's unit text, and the `CommitSite` implementation that reads the changed paths and the confinement: `plan-marshall-mcp`; the harness integration table's rows as data, if the outline finds them in the client contract: `pm-mcp-clients`; the re-pinning of the committed golden copy of the Harness Integration Table when `pm-mcp-clients` changes the table (F-10): listed in `PLAN-CL-01`'s owed-outside register.

## Deliverables

Two deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The matcher knows every family of the specification (tests first, R10).** (a) Verify first: read `ProtectedPaths` and `ProtectedPathsTest`, Phase Workflows § Protected Paths (`03-q-gate-and-execute.adoc#protected-paths`), `PM-WATCH-PHASE-130` and `-131`, the Harness Integration Table of `pm-mcp-clients` (`harness-integration/01-harness-detection.adoc`, read with `git show origin/main:<path>` there), `GitConfigurationListing` and `GitWorkTreeStatus` of `pm-runtime` (the effective `core.hooksPath`), and ADR `core-store/071` and `091`; the harness rows are compiled into `pm-core` (Operator decision (2026-12-11, grilling G12)) as the single compiled harness-integration table, which holds per harness both its protected project-configuration paths and its instruction files (Operator (2026-12-11, grilling pass 2, H19)); the matcher reads the first, `PLAN-CL-60` the second. (b) `ProtectedPaths` also matches: `.marshall/**` (admitting exactly the server-written sanity team file, a path-and-content digest the caller passes in), the project configuration of every harness row of the table whichever harness the plan's workers run on (and the project skill directories), the forge CI files (`.github/workflows/**`, `.github/actions/**`, `.gitlab-ci.yml`, `.gitlab/ci/**`), the editor files (`.vscode/tasks.json`, `.vscode/settings.json`, `*.code-workspace`, `.devcontainer/**`, `.envrc`) and every tracked file of the directory the effective `core.hooksPath` names (handed in as a value; the matcher reads no file). Matching stays case-insensitive and NFC-normalised, and `CLAUDE.md` and `AGENTS.md` stay unprotected. (c) The tests: one row per family and per path of `PM-WATCH-PHASE-131` (`.github/workflows/ci.yml`, `.gitlab-ci.yml`, `.vscode/tasks.json`, `.envrc`, `.CLAUDE/settings.json`, `.GITHUB/workflows/ci.yml`, a skill under `.agents/skills/`, an NFD form), each failing at `820d9a5c` with a failing run id, and the matched controls (`.github/ISSUE_TEMPLATE/bug.md`, `docs/vscode-tasks.md`, `CLAUDE.md` are not protected), and one test that pins the compiled table, both its project-configuration paths and its instruction files, against the text of the Harness Integration Table, read from a committed golden copy of the table's block in `pm-core` test resources that names its source (the `pm-mcp-clients` path and the commit it was copied from; F-10), never from the sibling checkout at test time; no other test of the repository pins that table. Re-pinning the golden copy when `pm-mcp-clients` changes the table is owed outside (`PLAN-CL-01`'s owed-outside register). An ADR amends `core-store/071`; `core-store.adoc` § Protected Paths is rewritten to the full family list.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The footprint check holds a commit that changes a protected path, covering exactly the accepted diff (tests first, R10).** (a) Verify first: read `FootprintBoundary`, `GitStageAndCommitPrimitive` (the footprint check at its start, the `footprint_violation` reason and its facts), `CommitSite`, `OutcomeReason.MAPPABLE_CONDITION_KINDS`, `WorkflowStatus.PendingCondition`, State Catalogue § Conditions (`condition-footprint_violation`) and Workflow DSL § Six-Stage Execution Contract, Stage 4; say in the note where the acceptance of a diff is kept (HYPOTHESIS below). (b) `CommitSite` reports the protected paths the commit's change touches and the diff digest the operator accepted for each; `FootprintBoundary.check` judges them for a commit of a plan's scope only (`ScopeType.PLAN`, read from `CommitSite.scopeType`; F-2): a protected path with no acceptance covering its current diff is a breach of kind `protected_path`, with the diff of exactly those paths in the facts, bounded like the offending files, and an epic commit (`.marshall/epics/**`) or a workspace commit (`.marshall/config/**`) is never such a breach; `GitStageAndCommitPrimitive` fails with `footprint_violation` before anything is staged; a later different change of an accepted path asks again; a path the outline declares lifts nothing. The matcher of deliverable 1 is the check's only reader of the protected family (closing W9). (c) The tests of the Done When: the touched protected path blocks the commit; the same path accepted passes (the control); a declared path still raises unless accepted; a later different change of an accepted path raises again; nothing is staged on a breach; the matched controls of the scope rule, an epic commit of `.marshall/epics/**` and a workspace commit of `.marshall/config/**` passing; each failing at `820d9a5c`, with a failing run id. `provider-git-primitive.adoc`, an ADR in `provider-git-primitive` (a protected path is a breach of a plan's commit only, with the scope rule and its controls), the `doc/Traceability.adoc` rows and `doc/plans/commit-boundary.adoc` (the corrected "Left out" paragraph) state what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1: each family and each path of `PM-WATCH-PHASE-131` is matched and each control is not, shown by tests that fail at `820d9a5c` with a failing run id.
- D1: the pin test reads the committed golden copy that names its source path and commit.
- D2: a plan's commit touching a protected path is held with the diff of exactly those paths, passes on the operator's accepted diff, and asks again on a different one, and an epic commit of `.marshall/epics/**` and a workspace commit of `.marshall/config/**` pass, each shown by a test that fails at `820d9a5c` with a failing run id; `ProtectedPaths` has a production caller.
- Watch: `PM-WATCH-PHASE-130` and `-131` are deleted where a named test covers the guard, otherwise rewritten to what the assembly still owes (the operator's act, the `fix` task); `PM-WATCH-JOB-48` keeps its launcher half (`pm-exec`'s).
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the operator act, the `fix` task, the `CommitSite` implementation and the re-pinning of the golden copy on drift are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the operator's `accept`/`refuse` act and route, the `fix` task and its facts, the question's unit text (all outside); the main-checkout guard's confinement input (the site's decision); `PM-WATCH-JOB-48`'s launcher half; the sanity-check team-file write itself (`PLAN-CL-57`).
- Owed outside: see Provenance (`plan-marshall-mcp`, `pm-mcp-clients`).
- Operator decisions still owed (R07): none.
- Operator decision (2026-12-11, grilling G12): the harness integration table's rows are compiled into the matcher and pinned by a test against the table's text (copied from `pm-mcp-clients` with `git show origin/main:<path>` into the committed golden copy, F-10); they are not read from the harness profile.
- Orchestrator (2026-12-11, grilling pass 3, F-2, ~85 %): Deliverable 2 applies the protected-path breach to a plan's commit (`ScopeType.PLAN`) only; the matched controls, an epic commit of `.marshall/epics/**` and a workspace commit of `.marshall/config/**`, pass. Stated in the `provider-git-primitive` ADR.
- Orchestrator (2026-12-11, grilling pass 3, F-10, ~75 %): Deliverable 1(c)'s pin test reads a committed golden copy of the Harness Integration Table block in `pm-core` test resources that names its source (the `pm-mcp-clients` path and commit); re-pinning it on drift is owed outside (`PLAN-CL-01`'s register).
- Operator (2026-12-11, grilling pass 2, H19): deliverable 1's compiled harness-integration table (from `harness-integration/01-harness-detection.adoc` of `pm-mcp-clients`) is the single compiled table of the repository, in `pm-core`; it holds both the protected project-configuration paths and the instruction files of every harness row, and one test pins it against the table text. `PLAN-CL-60` reads its instruction files and compiles no table of its own.
- ADR rule: the next free number of `pm-core/doc/adr/core-store/` and `provider-git-primitive/` at outline time (R11); never assume a number.
- The matcher stays pure: it decides over the paths it is given and reads no file. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Dependency rules hold: `pm-provider-git` reads `ProtectedPaths` from `pm-core` only. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: `ProtectedPaths` holds the hook family only (`HOOK_DIRECTORIES` and `HOOK_FILES`, `ProtectedPaths.java:38-42`) and its Javadoc owes the other families to `PM-WATCH-PHASE-130` and `-131` (`:28-30`); it has no caller outside its test (`grep` finds `ProtectedPaths.java` and `ProtectedPathsTest.java` only).
- OBSERVED: `FootprintBoundary.check` takes the staging set, the pinned files and the main-checkout breaches and no protected path (`FootprintBoundary.java:52-68`); `GitStageAndCommitPrimitive` runs it first and fails `footprint_violation` (`:239-243`); `CommitSite` has `pinnedFilesChanged` and `mainCheckoutBreaches` and no protected-path method (`CommitSite.java:113-133`).
- OBSERVED: `footprint_violation` is a mappable condition kind (`OutcomeReason.java:39-46`) and `WorkflowStatus` knows it (`WorkflowStatus.java:126`); the state catalogue defines kind `protected_path` with the diff in `facts` and `accept` covering exactly that diff (`state-catalogue/01-conventions-generic-conditions.adoc`, `condition-footprint_violation`).
- OBSERVED: the schema description of `unplanned_changes` already says a protected-path change waits for the operator's decision (`references.schema.json:29`); the lift removal is documented (`core-store.adoc` § Protected Paths).
- OBSERVED: the package's "Left out" paragraph (`commit-boundary.adoc:18`) says the main-checkout check ignores confinement; ADR `provider-git-primitive/012` ("the main-checkout check holds only without confinement") and `CommitSite.java:116-133` say the site reports no breach under confinement, so the paragraph is stale.
- OBSERVED: `core.hooksPath` is read in `pm-runtime` (`GitWorkTreeStatus`, `GitConfigurationListing`), which `pm-core` cannot call; the directory enters the matcher as a value.
- OBSERVED: the harness profile schema carries no project-configuration paths (`harness-profile-v1.schema.json` holds skill-loading and settings capabilities, no protected list); the rows are compiled into one table in `pm-core` and pinned by a test against the table's text (G12, H19).
- OBSERVED (2026-12-11): the Harness Integration Table is `doc/specification/harness-integration/01-harness-detection.adoc` at `origin/main` of `pm-mcp-clients`; the documentation repository holds no such file.
- OBSERVED (2026-12-11 at `5e1cef34e`): `CommitSite` reports the scope of the commit (`ScopeType scopeType(WorkflowExecutionContext)`, `CommitSite.java:45`), and `ScopeType` has `PLAN`, `EPIC` and `WORKSPACE` (`ScopeType.java:23-27`), so the scope rule of Deliverable 2 needs no new site method.
- HYPOTHESIS: the acceptance of a diff (path and diff digest) is kept with the pending condition or the plan's decision records, not in a new store; verify first, and if no place exists the matcher's caller passes the accepted digests in and the keeping of them is owed to the assembly.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/store/ProtectedPaths.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ProtectedDiffAcceptance.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/HarnessIntegrationTable.java` (new, the single compiled table, H19; name and package at outline)
- `pm-core/src/test/java/de/planmarshall/core/store/HarnessIntegrationTableTest.java` (new, the one pin test against the table text)
- `pm-core/src/test/resources/de/planmarshall/core/store/harness-integration-table.golden.adoc` (new, the committed golden copy naming its source path and commit, F-10; name at outline)
- `pm-core/src/test/java/de/planmarshall/core/store/ProtectedPathsTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ProtectedDiffAcceptanceTest.java` (new)
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/FootprintBoundary.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/CommitSite.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/GitStageAndCommitPrimitive.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/FootprintBoundaryTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/GitStageAndCommitPrimitiveDeclarationsTest.java`
- `pm-core/doc/developer/core-store.adoc`
- `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc`
- `pm-core/doc/adr/core-store/NNN-the-protected-families-are-one-matcher.adoc` (new; number at outline, R11)
- `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/NNN-a-protected-path-is-a-breach-of-the-footprint-check.adoc` (new; number at outline, R11)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/commit-boundary.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`, `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc`, `pm-runtime/src/main/java/de/planmarshall/runtime/job/GitConfigurationListing.java`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none to build; the operator act and the `CommitSite` implementation (`plan-marshall-mcp`) are needed for the hold to run in the daemon and are owed.
- Soft order before `PLAN-CL-57` (no edge since grilling pass 3, F-8): the server-written `.marshall/sanity/<check>.json` is admitted through the path-and-content parameter of deliverable 1.
- Gate for `PLAN-CL-47` (H16): its task-level boundary check reads the completed protected families and `ProtectedDiffAcceptance`.
- Gate for `PLAN-CL-60` (H19): its deliverable 5 reads the instruction files of the compiled harness-integration table of deliverable 1.
- Overlaps: `pm-provider-git` files `GitStageAndCommitPrimitive` and `CommitSite` with `PLAN-PV-01` (the new git contract operations, in `GitOperations`, not these files); `doc/plans/README.adoc` and `doc/Traceability.adoc` with every plan that closes a package. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-53-commit-boundary-protected-paths.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
