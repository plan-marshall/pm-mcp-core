# PLAN-SE-08: The unit files are called .cwf

epic: pm-mcp-core-shared-engine
workstream: WS-04-the-switch
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R08, R10, R11, R13, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `7f4df28` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `7f4df28` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: every guide that names a unit file; one repository ADR. R12: the Javadoc of `WorkflowLogMessages` names the suffix in examples.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The core's format has the suffix `.cwf`. pm's unit files get it, with their content unchanged: fixtures, the files of a plan instance, the project's copies, the machine's units and the workflow of a recipe. The change is mechanical and stands alone, so that no review of behaviour has to look through it.

## Deliverables

One pull request unless a deliverable or the file limit says otherwise, one commit per deliverable. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The code reads and writes `.cwf` alone.** One constant for `pm-workflow`, taken from the core's `TextFormat`; `RecipeRegistry.WORKFLOW_SUFFIX` in `pm-core`, which does not see the core, is a constant of its own, and a test of `pm-workflow` holds the two equal. The names of an instance's files, of the stored units, of the default units and of the designable ones follow. No file with the old suffix is read (R13).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The files are renamed with their content byte-identical.** The 206 unit files (at `256b12047`) of the test resources move with `git mv`; a check over the commit shows no changed byte. A reviewer refuses a pull request above 100 files, so the plan is several of them, each green: first the fixtures that only a test loads by its path (`dsl`, then `verify/refused` in two parts, then `verify/passing`, `reasons`, `fuzz`, `diagram`, `chat`, `plan`, `task`, `unit-fixtures/product-registries`), each with the paths in its tests (`UnitFiles` of the package `dialect` lists the units by their suffix, so a renamed fixture would drop out of the comparison without a word: the first part makes it take both suffixes, the last one only `.cwf`); then the default units with the code of deliverable 1; last the documents, a part of their own, because the units, the code, the specification and the guides together pass 100 files. Seven golden files below `verify/golden/` name fixture files: in the part that renames a fixture its name follows there, and the diff shows the suffix alone. A unit file that names another in a comment (four do) keeps its bytes in the commit of the rename; the comment follows in a commit of its own.
   - Skills: none
   - Persona: module-tester
3. **The documents and the schema text say `.cwf`.** The specification, the watch, the guides, Javadoc and the ADR that decides it. `status.schema.json` names the file of an instance in a description: its pin is `Pin.changed` already and gets the new ADR and the new digest. In `plan-marshall-documentation` the requirements, use cases and the page of the resource addresses follow in their own pull request.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
4. **The other repositories are told.** `owed-outside.adoc` names for `pm-mcp-clients` the texts of the designer in `pm-api` (two languages), the path and the file filter in `ProcessDesigner.svelte` and their tests, and for `plan-marshall-mcp` the names of the default units. Until the clients follow, their file filter offers the old suffix; `text/plain` stays accepted.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:** no file and no text of this repository names `.pmwf` outside `.plan/`, accepted ADRs, the rows of `owed-outside.adoc` that tell other repositories of the old suffix, and the ADR of this plan; `git show --find-renames` of each commit that renames shows every unit file as a pure rename; the full verify is green; the rows for the two repositories exist.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk. The lane writes in this repository alone: before its last part it asks the operator who opens the pull request in `plan-marshall-documentation` that deliverable 3 names.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** **the rename also changes `pm-core`**: one constant, two comments and the description in the schema. `RecipeRegistry` reads the workflow of a recipe by its suffix. WFP-5 allows it since cuioss/cui-workflow#70: `pm-core` changes only where it names the suffix of a unit file and never sees the core, and the production code of `pm-runtime` and the providers does not change. **No plan is carried over:** WFP-3 asks that a running plan goes on after the upgrade, and one stored under the old names would not find its files. The assembly does not depend on `pm-workflow` yet and nothing is released, so no such plan exists (R13; ~95 %). It is last, because every plan before it would otherwise fight with 200 moved files.
- **Operator decisions owed (R07):** none. If the assembly uses `pm-workflow` when this plan is emitted, the orchestrator asks first.
- Out of scope: the content of any unit; a reader of both suffixes.
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **The pull requests of this plan** are decided above and need no question. The lane goes through its sections 2 to 7 once for each, one after another, each from the merged `main`; the progress file runs on, and the one landing message is filed after the last and names them all. Where one would pass the 100 files a review covers, the lane asks the operator before it splits it further; each part is green on its own.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: `RecipeRegistry` of `pm-core` finds the workflow of a recipe by the suffix `.pmwf`.
  - verdict: corroborated | checked_at: f6eb2576a | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: RecipeRegistry.java:67, 278-279; file unchanged from 256b12047 to f6eb2576a
- OBSERVED: `status.schema.json` names `instance/plan.v<N>.pmwf` in a description.
  - verdict: corroborated | checked_at: f6eb2576a | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: status.schema.json:79; file unchanged from 256b12047 to f6eb2576a
- OBSERVED: `pm-mcp-clients` names the suffix in `pm-api` and in the web app.
  - verdict: corroborated | checked_at: f6eb2576a | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: pm-mcp-clients@dc9ebe32 designer.de.properties:9, designer.en.properties:10; ProcessDesigner.svelte:2148-2149, 2429
- OBSERVED: No daemon runs this engine: the assembly depends on `pm-core`, `pm-runtime` and four providers, not on `pm-workflow`.
  - verdict: corroborated | checked_at: f6eb2576a | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: plan-marshall-mcp@96abd43 pm-mcp-server/pom.xml: no pm-workflow

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/recipe/RecipeRegistry.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/MachineUnitStore.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/ReplanDeclarations.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/onboarding/package-info.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/ComposedUnit.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/InstanceUnits.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstance.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceHeader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceStore.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceVersions.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/SubUnitText.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/SanityStepRegistry.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/DefaultUnitLoader.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/DesignableUnits.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`
- OBSERVED: `doc/specification/domain-extensions/04-setup-state-machine.adoc`
- OBSERVED: `doc/specification/domain-extensions/05-recipes-and-extension-points.adoc`
- OBSERVED: `doc/specification/domain-extensions/06-configuration.adoc`
- OBSERVED: `doc/specification/filesystem-layout/01-repository-workspace.adoc`
- OBSERVED: `doc/specification/filesystem-layout/02-machine-runtime.adoc`
- OBSERVED: `doc/specification/filesystem-layout/03-project-store.adoc`
- OBSERVED: `doc/specification/hypermedia-format/03-composite-wait-and-encoder.adoc`
- OBSERVED: `doc/specification/identifiers/01-general-rules-and-registry.adoc`
- OBSERVED: `doc/specification/identifiers/02-registry-stores-to-web.adoc`
- OBSERVED: `doc/specification/model-work/08-epic-coordination.adoc`
- OBSERVED: `doc/specification/model-work/09-completion-usage-and-spend.adoc`
- OBSERVED: `doc/specification/model-work/10-decision-quorum.adoc`
- OBSERVED: `doc/specification/model-work/11-decision-records.adoc`
- OBSERVED: `doc/specification/phase-workflows.adoc`
- OBSERVED: `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc`
- OBSERVED: `doc/specification/phase-workflows/04-finalize-step-bands.adoc`
- OBSERVED: `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`
- OBSERVED: `doc/specification/phase-workflows/08-dynamic-re-planning.adoc`
- OBSERVED: `doc/specification/phase-workflows/09-sanity-check.adoc`
- OBSERVED: `doc/specification/state-catalogue.adoc`
- OBSERVED: `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc`
- OBSERVED: `doc/specification/state-catalogue/02-plan-phases-1-3.adoc`
- OBSERVED: `doc/specification/state-catalogue/03-plan-phases-4-5-land.adoc`
- OBSERVED: `doc/specification/state-catalogue/04-plan-finalize-terminal.adoc`
- OBSERVED: `doc/specification/state-catalogue/05-git-commit-and-push.adoc`
- OBSERVED: `doc/specification/state-catalogue/06-setup-epic-other.adoc`
- OBSERVED: `doc/specification/state-catalogue/07-plan-finalize-merge-post-run.adoc`
- OBSERVED: `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- OBSERVED: `doc/specification/state-catalogue/10-entity-units.adoc`
- OBSERVED: `doc/specification/state-catalogue/12-re-planning.adoc`
- OBSERVED: `doc/specification/state-catalogue/13-question-adjudication.adoc`
- OBSERVED: `doc/specification/state-catalogue/14-machine-onboarding.adoc`
- OBSERVED: `doc/specification/state-catalogue/15-project-onboarding.adoc`
- OBSERVED: `doc/specification/state-catalogue/16-decision.adoc`
- OBSERVED: `doc/specification/state-catalogue/17-epic-decomposition-and-review.adoc`
- OBSERVED: `doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`
- OBSERVED: `doc/specification/state-catalogue/20-sanity-check.adoc`
- OBSERVED: `doc/specification/store-schemas/01-format-and-session-log.adoc`
- OBSERVED: `doc/specification/store-schemas/07-project-configuration.adoc`
- OBSERVED: `doc/specification/store-schemas/08-project-configuration-local.adoc`
- OBSERVED: `doc/specification/store-schemas/13-leases-integrity-testing.adoc`
- OBSERVED: `doc/specification/store-schemas/14-plan-instance-waivers-questions.adoc`
- OBSERVED: `doc/specification/timeouts/03-retention-harness-config.adoc`
- OBSERVED: `doc/specification/timeouts/04-supervision-and-remediation.adoc`
- OBSERVED: `doc/specification/workflow-dsl.adoc`
- OBSERVED: `doc/specification/workflow-dsl/01-grammar.adoc`
- OBSERVED: `doc/specification/workflow-dsl/02-units-jobs-decisions.adoc`
- OBSERVED: `doc/specification/workflow-dsl/03-reference-excerpt.adoc`
- OBSERVED: `doc/specification/workflow-dsl/04-ast-node-model.adoc`
- OBSERVED: `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc`
- OBSERVED: `doc/specification/workflow-dsl/07-loop-back-diagrams-verification.adoc`
- OBSERVED: `doc/specification/workflow-dsl/08-remediation-units.adoc`
- OBSERVED: `doc/specification/workflow-dsl/09-plan-instance.adoc`
- OBSERVED: `doc/implementation-watch/domain-extensions.adoc`
- OBSERVED: `doc/implementation-watch/model-work.adoc`
- OBSERVED: `doc/implementation-watch/phase-workflows.adoc`
- OBSERVED: `doc/implementation-watch/workflow-dsl.adoc`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-core/src/test/java/`
- OBSERVED: `pm-providers/pm-provider-git/src/test/java/`
- OBSERVED: `pm-workflow/src/test/java/`
- OBSERVED: `pm-core/doc/developer/`
- OBSERVED: `pm-runtime/doc/developer/`
- OBSERVED: `pm-workflow/doc/developer/`
- OBSERVED: `pm-workflow/src/test/resources/`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-07
- Waits outside this epic: none.
- Overlaps: every plan that adds or changes a unit fixture; it is emitted into an empty running set of `pm-workflow`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-08-the-unit-files-are-called-cwf.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
