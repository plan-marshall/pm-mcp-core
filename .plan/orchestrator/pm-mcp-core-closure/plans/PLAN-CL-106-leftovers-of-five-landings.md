# PLAN-CL-106: Leftovers of five landings: infeasible tasks, a left git lock, the end of a project's grant, the change map, the completion report

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
runner: land-spec
package: none (leftovers of landed packages; no package file is opened)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. This is the epic's shared leftover plan (R22 item 3 b) since PLAN-CL-105 landed: a later leftover without a similar staged plan is added here while it is staged.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: format versions stay 1; R14 and R15: engine code.)

Plan parameters:

- R06 developer documentation: `workflow-engine.adoc` and `workflow-finalize.adoc` of `pm-workflow/doc/developer/`, `core-discovery.adoc` and `core-store.adoc` of `pm-core/doc/developer/`, `provider-git-primitive.adoc` of `pm-providers/pm-provider-git/doc/developer/` where they name the behaviour; one ADR per decision in the directory of its package.
- R12 log message holder: only if a record is needed.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The landings of 2026-12-24 left five behaviours that are wrong or missing. A plan can be asked again and again about an infeasible task whose deliverable it has already dropped, and a new outline can count such a task as settled although nothing replaces it. A git lock file left by a killed daemon stops a short landing until a person deletes it. A grant given for a project survives the project's unenrolment. The change map shows a module that the plan did not add where the documentation folder is a link. The completion report and the landing record leave out what the specification says they carry.

## Provenance

- Deliverable 1: `landings/PLAN-CL-104.md` M2 and M3. Its M1 is `PLAN-CL-83` deliverable 5.
- Deliverables 2 and 3: `landings/PLAN-CL-105.md` M1 and M2.
- Deliverables 4 and 5: `landings/PLAN-CL-50.md` M1 and M2, with three of its minors on the same renderers.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order.

1. **Every infeasible task ends in an answer that did something, and none asks twice (tests first, R10, R14, R15).** (a) Verify first: re-read `RevisionGuards` (`unanswered`, `answered`, `unknownOrChanged`), `ReplanApply.precheck`, `ReplanTriggers`, `EnvelopeReturn.evaluate`, `WorkflowStatus.answeredInfeasibleTasks`, `TaskDerivation.deriveAfterLoopBack` (`classifyExisting`, `planMissingProfiles`, `presentProfiles`, `profileOf`), Phase Workflows 08 § the five actions and ADR `workflow-engine/038` at the head of `main`. (b) An infeasible task whose deliverable the outline no longer holds as active (removed or deferred by an earlier revision, whatever its trigger) is settled by that: it is no evidence of a trigger, it does not hold the plan, and no revision has to name it. (c) After a re-entry at the outline every infeasible task the trigger named has a successor of its own, or its deliverable is gone. The derivation writes that successor also where another task of the deliverable has the same profile, and for a `documentation` task. A task that got neither is not answered, and the trigger is raised again. (d) An infeasible task that a loop-back of another cause meets, and that no re-planning has answered, keeps its place in the chain. (e) Phase Workflows 08, the guide and ADR 038 say what the code does.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A lock file that git left behind does not stop a short landing (tests first, R10, R14).** (a) Verify first: re-read `JGitOperations.unstage`, `stagedOnly` and `fileBlob`, `ShortLandingGitPrimitive` (`prepareWorktree`, `clearLeftover`, `discard`), JGit's `ResetCommand.resetIndexForPaths` in the version the build resolves, State Catalogue 18 and ADR `provider-git-primitive/018` at the head of `main`. (b) A daemon killed while git writes the index of the landing's worktree leaves `index.lock`. The reset then fails with an exception that `unstage` does not map, so every later prepare throws. `unstage` answers a held index lock as a `GitResult` like every other refusal, by asking for the lock or by reading the cause, with no catch of `RuntimeException`. (c) A leftover whose index is locked is treated like one the library still holds as `initializing`: the prepare walks around it into the next directory, names it in its result, and removes it once it is unlocked and clean. The lock file itself is never deleted, because it does not say who holds it. (d) `fileBlob` compares what git would store for the file (its line-ending filters applied), so a landing in a repository with `text=auto` clears its own leftover. (e) State Catalogue 18, the guide and ADR 018 say so.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **A grant given for a project ends with its enrolment (tests first, R10, R13, R15).** (a) Verify first: re-read `AccessGrantCheck.grants`, `GrantLog` (`ofWorkspace`, `forStart`, `grantedSince`), `GrantAct`, `Enrolments.enrol` and `unenrol`, `ProjectStore` with `store.json` (Store Schemas 11 § Project Store Identity), Store Schemas 15 § Access Grant Record, Credentials 01 § Cross-Repository Reads and PM-SEC-2 at the head of `main`. (b) Today every line of `workspace/grants.jsonl` admits a read, and unenrolling keeps the store, so the grants of an earlier enrolment open access again after the project is enrolled anew. A project grant counts only when it was given under the enrolment in force. The lines stay, because the log is append-only and there is no revoking record. (c) The proposed way: the transaction that enrols a store again records the instant of the enrolment in `store.json`, and a line at or before it grants nothing, as `grantedSince` already says for a plan. A store that was never unenrolled keeps its grants. A store that cannot tell gives none. (d) Every reader follows the one rule, `GrantLog.forStart` included. The release of a project (`PLAN-CL-13`) ends the grants by the same rule: say in the guide what it has to call. (e) The specifications name the cut; their statement when a grant ends stays.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java:java-security
   - Persona: security-expert
4. **A linked documentation or bundle folder is no added module (tests first, R10).** (a) Verify first: re-read `DocumentationScan.documentationModule`, `MarshallPluginScan`, `ModuleCrawl`, `RevisionTree.entriesNotRead` with `WorktreeGitRead.treeAt`, `ChangeMapDelta`, Phase Workflows 05 § Change Map item 1 and ADR `workflow-finalize/026` at the head of `main`. (b) The worktree side follows a `doc` or `docs` link, and a linked bundle folder, to its target and names the module by the target; the side at `base_ref` cannot. So an unchanged link shows as an added module in every plan's map. A module that either side reaches only through a linked directory is named in `modules_not_comparable[]` and is neither added nor removed. A link that the plan itself adds or removes is said the same way. (c) Module discovery outside the change map stays as it is: a project may keep its documentation behind a link. (d) Phase Workflows 05, the ADR and the guide agree with each other and with the code.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The completion report and the landing record carry what the specification names (tests first, R10, R13).** (a) Verify first: re-read `PlanCompletionReport`, `CompletionSections`, `LandingEnvelope` with its codec and schema, `OwnCallsSection`, `UnplannedChangesSection`, `ChangeMap.asFacts`, `OwnCalls.read`, Phase Workflows 05 § Landing Envelope and, in `plan-marshall-documentation`, Runtime Model § Completion Report, at the head of each `main`. (b) The completion report gets the writers' own calls, shortcuts first and apart from the decisions, and the change map, each as a section through a port of `CompletionSections`; a section without a reader is reported as not built, never as empty. The count of the unplanned changes stands with the size of the change, as the specification says. (c) The unplanned changes with their provenance enter the landing envelope under `waivers_and_gaps`, which the specification lists and the schema leaves open; the data is `UnplannedChangesSection.asFacts`. (d) The own calls and the change map in the landing record are named by no specification and are not built. (e) An own call with a hidden character is refused at the submit with `invalid_link_args`, where the writer can still correct it; today it is stored and its section can never be rendered. The three sections print paths as code, so `__init__` is shown as written, and an unmeasured footprint is said and not left out. (f) The row on these contents in `owed-outside.adoc` names what is left and its recipient, `plan-marshall-mcp`; no operator decision is owed for it. ADR `core-store/145`, ADR `workflow-finalize/025` and `doc/Traceability.adoc` are corrected where they say otherwise or still measure a task's changes from its predecessor's end.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A plan with an infeasible task whose deliverable an earlier revision removed, and one where it was deferred, raise no trigger for it and can complete; a re-entry at the outline for an infeasible second implementation task, and for an infeasible documentation task, writes a successor for each; control: an infeasible task of an active deliverable still raises the trigger and still refuses an untouched revision. (2) A leftover with an `index.lock` is walked around and named and the landing lands; `unstage` on it answers a result and throws nothing; a CRLF file under `text=auto` left after the staging is cleared; control: a person's staged edit still refuses. (3) A project grant, an unenrolment, a new enrolment of the same root: the read is refused and held, and a grant given afterwards admits it; controls: a grant in a store that was never unenrolled still admits, a plan's grant is unchanged. (4) A repository with `docs` linked to `content`, and one with a linked bundle folder, give a map without an added or removed module and with the folder named as not comparable; control: a real new documentation folder is an added module. (5) The completion report of a plan with three own calls and a change map carries both, and one without readers says not built; the envelope of a plan with two unplanned changes carries both with their provenance and passes the codec and the schema; an own call with a hidden character is refused at the submit; a path `pkg/__init__.py` is rendered as code.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit (`820d9a5c`, `5e1cef34e` or a landing's merge), the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: the exit barrier (`PLAN-CL-83` deliverable 5), the project release (`PLAN-CL-13`), the wiring of the grant check, of the change map and of the report's readers (the assembly's, `owed-outside.adoc`), the fix balance in the report (`PLAN-CL-85`).
- **Settled (Orchestrator, 2026-12-24):** a dropped deliverable settles its infeasible task, because the plan no longer promises that work (~92 %); each infeasible task gets its own successor, because a finished task with the same profile did other work (~85 %); a locked index is walked around and never deleted, as the operator's constraint "nothing is removed by force" asks (~86 %); a project grant is cut by the instant of the enrolment in force, because the log is never rewritten (~88 %); a module behind a link is not comparable and not hidden (~85 %).
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read by the orchestrator at `6cb93821a` (2026-12-24); the plan re-grounds each claim at its start.

- OBSERVED: `RevisionGuards.answered` reads `passed.changes()` only, and `unknownOrChanged` refuses a deliverable that is not active.
- OBSERVED: `TaskDerivation.presentProfiles` collects the profiles of all tasks of the deliverable that are neither removed nor infeasible, `planMissingProfiles` derives only profiles outside that set, and `profileOf` is empty for `DOCUMENTATION`.
- OBSERVED: `JGitOperations.unstage` catches `GitAPIException`, `IOException` and `JGitInternalException`; `ResetCommand.resetIndexForPaths` wraps an `IOException` of `lockDirCache()` in a plain `RuntimeException` (7.8.0 source; the 8.0.0 class creates the same exception).
- OBSERVED: `AccessGrantCheck.grants` takes `GrantLog.ofWorkspace(...).records()` with no cut; `Enrolments.enrol` writes `unenrolled_at` back to `null`; no enrolment instant is stored.
- OBSERVED: `DocumentationScan.documentationModule` names the module by `root.relativize` of the resolved directory.
- OBSERVED: `PlanCompletionReport.Built` has no section for own calls or the change map; `landing-envelope.schema.json` types `waivers_and_gaps` as an open object.
- HYPOTHESIS: the head side of the crawl can tell that a module was reached through a linked directory without a change of module discovery for its other callers; confirm at outline.
- HYPOTHESIS: `EnvelopeReturn` and `ReplanTriggers` can be handed which deliverables are active without a new read of the outline inside them; confirm at outline.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RevisionGuards.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanTriggers.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeReturn.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/validation/TaskDerivation.java`
- `pm-core/src/test/java/de/planmarshall/core/spi/validation/TaskDerivationTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/ReplanInfeasibleAnswerTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/RevisionGuardsTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/ReplanTriggersTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/EnvelopeReturnTest.java`
- `pm-workflow/doc/developer/workflow-engine.adoc`
- `doc/specification/phase-workflows/08-dynamic-re-planning.adoc`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitOperations.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/ShortLandingGitPrimitive.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/ShortLandingGitPrimitiveRecoveryTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsLeftoverTest.java`
- `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/018-a-short-landing-works-detached-in-one-worktree-per-landing.adoc`
- `doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`
- `pm-runtime/src/main/java/de/planmarshall/runtime/workspace/AccessGrantCheck.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/workspace/AccessGrantCheckTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/Enrolments.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/EnrolmentsTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/GrantLog.java`
- `pm-core/src/test/java/de/planmarshall/core/store/GrantLogTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ProjectStore.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ProjectStoreIdentity.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ProjectStoreIdentityCodec.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ProjectStoreTest.java`
- `doc/specification/store-schemas/11-enrolment-store.adoc`
- `doc/specification/store-schemas/15-screening-and-grants.adoc`
- `pm-core/src/main/java/de/planmarshall/core/discovery/DocumentationScan.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/MarshallPluginScan.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleCrawl.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/ModuleCrawlTest.java`
- `pm-core/doc/developer/core-discovery.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/ChangeMapDelta.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/ChangeMapDeltaTest.java`
- `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/PlanCompletionReport.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/report/CompletionSections.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/report/PlanCompletionReportTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/LandingEnvelope.java`
- `pm-core/src/main/java/de/planmarshall/core/store/LandingEnvelopeCodec.java`
- `pm-core/src/test/java/de/planmarshall/core/store/LandingEnvelopeCodecTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/OwnCalls.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/OwnCallsTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/OwnCallsSection.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/UnplannedChangesSection.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/OwnCallsSectionTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/UnplannedChangesSectionTest.java`
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]
- Read only: `pm-core/src/main/java/de/planmarshall/core/store/GrantAct.java`, `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`, `doc/specification/credentials-and-enrolment/01-provider-credentials.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-CL-104, PLAN-CL-105, PLAN-CL-50
- Waits outside this epic: none.
- Overlaps: `TaskDerivation` with `PLAN-CL-83` (its deliverable 7); `PlanCompletionReport` with `PLAN-CL-85`; the short landing and the release with `PLAN-CL-13`; `core-store.adoc` with most plans. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-106-leftovers-of-five-landings.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
