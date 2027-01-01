# PLAN-SE-08: The unit files are called .cwf: the fixtures

epic: pm-mcp-core-shared-engine
workstream: WS-04-the-switch
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` completely (from the root of the `pm-mcp-core` checkout). This epic has no rules file of its own. The rules named here bind this plan as if they were written below; say in your first progress note that you read them, with the revision the file names, and repeat both in your landing message.

Rules that apply to this plan: R02, R05, R06, R08, R10, R11, R13, R18, R19, R20, R24.

**Then read the design of the move** at `cuioss/cui-workflow`, commit `60b736b` or later: `doc/clients/pm-design.adoc`, `doc/clients/pm-requirements.adoc` (WFP-1 to WFP-14), and `workflow-core/doc/design.adoc`, `types.adoc`, `usage.adoc`, `extending.adoc`. Where a page and this spec disagree, this spec says so and holds; where the page is newer than `60b736b` and changes a point, report it before you build on it.

Plan parameters:

- R06 developer documentation: none; no ADR. R12: none.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The core's format has the suffix `.cwf`. The fixtures that only a test loads by its path get it, with their content unchanged. The change is mechanical and stands alone, so that no review of behaviour has to look through it.

## Deliverables

**Three pull requests, one for each deliverable**, because a reviewer refuses one above 100 files and the same mechanical step is not worth three plans. 188 of the 206 unit files (at `256b12047`) of the test resources move here, the 18 default units with the code in PLAN-SE-19. Each file moves with `git mv`, each fixture with the paths in its tests; a check over the commit shows no changed byte. Seven golden files below `verify/golden/` name fixture files: in the part that renames a fixture its name follows there, and the diff shows the suffix alone. A unit file that names another in a comment (four do) keeps its bytes in the commit of the rename; the comment follows in a commit of its own. One commit per deliverable, unless one says otherwise. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The first half of `verify/refused`** (60 of 119 files, in the order of their names). `UnitFiles` of the package `dialect` lists the units by their suffix, so a renamed fixture would drop out of the comparison without a word: this part makes it take both suffixes, PLAN-SE-19 only `.cwf`.
   - Skills: none
   - Persona: module-tester
2. **The second half of `verify/refused`, then `verify/passing`, `verify/reasons` and `verify/fuzz`** (59 and 14 files).
   - Skills: none
   - Persona: module-tester
3. **The other fixtures:** `dsl` (42 files), `diagram`, `chat`, `plan`, `task` and `unit-fixtures/product-registries`, and `unit-fixtures/routed` of PLAN-SE-10.
   - Skills: none
   - Persona: module-tester

**Done when:** (1) to (3) `git show --find-renames` of each commit that renames shows every unit file as a pure rename; the number of units each test reads is the one before, which the pull request states; the full verify is green for each part; no file below `src/test/resources` but the default units ends in `.pmwf`.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" in this spec means before the code that builds on the point is written; "the progress note" is the lane's progress file. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge. The pages and the code of `cuioss/cui-workflow` are public and are read on the web at the commit this spec names, because the lane reads nothing outside this repository from the disk.
- **What must not change (WFP-1, -3, -4, -5):** every unit reads, verifies, prints and runs the same; `status.json` and the golden files are byte-identical; `pm-core`, `pm-runtime` and the providers do not see the core.
- **A dead end is reported and not built around.** If the core would have to know what a job, a role or a phase is, the plan stops and the decision "one core" goes back to the operator (cui-workflow ADR-0001). A missing piece of the core is asked for in `cuioss/cui-workflow` and named in the landing.
- **Settled (Orchestrator, 2026-12-27):** **the rename also changes `pm-core`**: one constant, two comments and the description in the schema. `RecipeRegistry` reads the workflow of a recipe by its suffix. WFP-5 allows it since cuioss/cui-workflow#70: `pm-core` changes only where it names the suffix of a unit file and never sees the core, and the production code of `pm-runtime` and the providers does not change. **No plan is carried over:** WFP-3 asks that a running plan goes on after the upgrade, and one stored under the old names would not find its files. The assembly does not depend on `pm-workflow` yet and nothing is released, so no such plan exists (R13; ~95 %). The rename (PLAN-SE-08, PLAN-SE-19, PLAN-SE-20) is last, because every plan before it would otherwise fight with 200 moved files.
- **Operator decisions owed (R07):** none. If the assembly uses `pm-workflow` when this plan is emitted, the orchestrator asks first.
- Out of scope: the content of any unit; the code that reads a suffix and the default units (PLAN-SE-19); the documents (PLAN-SE-20).
- Where this spec asks that a test fails without the change, the failing run is made at the merge base with `origin/main`; no old commit is built.
- ADR rule: the next free number of each ADR directory at outline time (R11); look at the open pull requests for one that takes it.
- **The pull requests of this plan** are decided above and need no question. The lane goes through its sections 2 to 7 once for each, one after another, each from the merged `main`; the progress file runs on, and the one landing message is filed after the last and names them all.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin beyond what a deliverable names. No `catch` of `Exception` or `RuntimeException` beyond the sites ADR 035 records.
- Build: `verify -Ppre-commit` (its rewrites reviewed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green, the full `verify` at the head included. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** issues are fixed in a pushed commit. The open-finding read at the head (issues plus security hotspots to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator before the merge.

## Claim Labels

- OBSERVED: 206 unit files stand below `pm-workflow/src/test/resources`: 119 in `verify/refused`, 42 in `dsl`, 18 default units, 27 in eight other places (counted at `6e1fbab64`).
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-shared-engine/cleanup | rescoped: n/a | evidence: git ls-tree of pm-workflow/src/test/resources: 206 units, 119 verify/refused, 42 dsl, 18 defaults

## Expected Surface

- OBSERVED: `pm-workflow/src/test/java/`
- OBSERVED: `pm-workflow/src/test/resources/`
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-SE-18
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
