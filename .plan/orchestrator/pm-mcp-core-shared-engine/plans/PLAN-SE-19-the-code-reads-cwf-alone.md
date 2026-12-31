# PLAN-SE-19: The code reads .cwf alone

epic: pm-mcp-core-shared-engine
workstream: WS-04-the-switch
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R08, R10, R11, R13, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `60b736b` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `60b736b` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: the guides follow in PLAN-SE-20; one repository ADR. R12: the Javadoc of `WorkflowLogMessages` names the suffix in examples.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

pm reads and writes unit files with the suffix `.cwf` alone: the files of a plan instance, the project's copies, the machine's units, the default units and the workflow of a recipe.

## Deliverables

One pull request. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The code reads and writes `.cwf` alone.** One constant for `pm-workflow`, taken from the core's `TextFormat`; `RecipeRegistry.WORKFLOW_SUFFIX` in `pm-core`, which does not see the core, is a constant of its own, and a test of `pm-workflow` holds the two equal. The names of an instance's files, of the stored units, of the default units and of the designable ones follow. No file with the old suffix is read (R13).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The default units are renamed with their content byte-identical.** The 18 files of `unit-fixtures/defaults` move with `git mv`, in a commit that shows no changed byte; `UnitFiles` takes only `.cwf` from here on.
   - Skills: none
   - Persona: module-tester
3. **The schema text and the decision.** `status.schema.json` names the file of an instance in a description: its pin is `Pin.changed` already and gets the new ADR and the new digest. The ADR decides the suffix.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The other repositories are told.** `owed-outside.adoc` names for `pm-mcp-clients` the texts of the designer in `pm-api` (two languages), the path and the file filter in `ProcessDesigner.svelte` and their tests, and for `plan-marshall-mcp` the names of the default units. Until the clients follow, their file filter offers the old suffix; `text/plain` stays accepted.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:** (1) a file with the old suffix is not found by any reader, which a test shows for each of the five places, and the two constants are held equal; (2) `git show --find-renames` shows every default unit as a pure rename, and no file of this repository ends in `.pmwf`; (3) the pin test is green with the new digest; (4) the rows for the two repositories exist; the full verify is green.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** **the rename also changes `pm-core`**: one constant, two comments and the description in the schema. `RecipeRegistry` reads the workflow of a recipe by its suffix. WFP-5 allows it since cuioss/cui-workflow#70: `pm-core` changes only where it names the suffix of a unit file and never sees the core, and the production code of `pm-runtime` and the providers does not change. **No plan is carried over:** WFP-3 asks that a running plan goes on after the upgrade, and one stored under the old names would not find its files. The assembly does not depend on `pm-workflow` yet and nothing is released, so no such plan exists (R13; ~95 %). The rename (PLAN-SE-08, PLAN-SE-19, PLAN-SE-20) is last, because every plan before it would otherwise fight with 200 moved files.
- **Operator decisions owed (R07):** none. If the assembly uses `pm-workflow` when this plan is emitted, the orchestrator asks first.
- Out of scope: the content of any unit; a reader of both suffixes; the specification, the watch and the guides (PLAN-SE-20).
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **One pull request.** The 100 files a review covers are its limit: where the estimate passes them, the lane asks the operator before the first commit. About 100 test classes name the old suffix today; those that name a fixture alone have followed in PLAN-SE-08.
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
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-core/src/test/java/`
- OBSERVED: `pm-providers/pm-provider-git/src/test/java/`
- OBSERVED: `pm-workflow/src/test/java/`
- OBSERVED: `pm-workflow/src/test/resources/`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-08
- Waits outside this epic: none.
- Overlaps: every plan that adds or changes a unit fixture; it is emitted into an empty running set of `pm-workflow`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-shared-engine/plans/PLAN-SE-19-the-code-reads-cwf-alone.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests, and the pull request in another repository that a deliverable names. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
