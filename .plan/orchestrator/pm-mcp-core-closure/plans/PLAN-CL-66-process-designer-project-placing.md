# PLAN-CL-66: The process designer: a unit placed at project level lands as a short landing

status: staged — un-parked by Operator decision (2026-12-11, grilling G1): PLAN-CL-82 builds the short-landing family (`git.land-unit` among it) with its prepare, commit, wait and hold; the unit text of `git.land-unit` stays owed to plan-marshall-mcp

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
runner: land-spec
package: process-designer

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-CL-66-process-designer-project-placing.md` and is queued as one row file, `queue/PLAN-CL-66.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R19, R20, R22.

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-unit.adoc` and `pm-workflow/doc/developer/workflow-plan.adoc`; ADRs in `pm-workflow/doc/adr/workflow-unit/` and `pm-workflow/doc/adr/workflow-plan/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

A unit placed or removed at project level is written to `.marshall/config/` (a recipe's workflow to `.marshall/recipes/`) and landed by one commit through the short landing `git.land-unit`, by the project's landing (`landing.pull-request`, `landing.main`, or left uncommitted with `landing.files`). The short landing itself (the change set per landing variant, the prepare and commit, the wait for the merge, the hold `landing_failed` and its acts) is PLAN-CL-82's (deliverables 1 and 2) and is called here, not rebuilt. This plan builds what is specific to a unit: when a landed unit is in force for a new plan and for a running one, and the glue from a project-level placing decision (PLAN-CL-64) to a short landing of kind `unit`. The short landing's unit text stays owed to plan-marshall-mcp.

## Provenance

- Old `PLAN-V2-69` D9 (project level as a short landing): its in-force rule = deliverable 1; its unit-specific glue = deliverable 2. Its change set per landing variant (the old deliverable 1 of this spec) and its hold of a failed landing (the old deliverable 3) are PLAN-CL-82 deliverables 1 and 2 and left this plan (Operator decision (2026-12-11, grilling G1)).
- Package `process-designer` T5 (project level as a short landing).
- The part of the old text that names `git.land-unit` and the hold `landing_failed`: the instance's unit text is owed to plan-marshall-mcp; the hold is PLAN-CL-82's.

## Deliverables

1. **When a project unit is in force.** A pure verdict over facts passed in (the unit's level, the landing in force, whether the base branch's commit holds the unit, whether a running plan's worktree holds it after its sync): a new plan starts from the base branch and takes a project unit only once it has landed there; a running plan is due to adopt it once its worktree has it, at its next sync with the base branch; with `landing.files` no plan takes it until it is committed; a machine unit is in force from its placing. The verdict reads no git and raises nothing: raising `config_drift` at the phase handshake is owed outside (with the `config_hash` recomputation `PLAN-CL-86` already owes), and the adoption itself is the shipped `PlanInstanceComposer` path. Done when: for each of the three landing variants the verdict names the unit in force for a new plan only after the landing (before it the next level), and due for a running plan only after its sync (fails at `820d9a5c`: no such verdict exists); a `landing.files` unit is never in force for a plan before a commit contains it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The glue from a project-level placing to the unit landing (verify first, tests first R10).** (a) Verify first: read PLAN-CL-82's `ShortLanding` and `ShortLandingWait` at the head of `main` (the kind `unit`, its change set below `.marshall/config/` and `.marshall/recipes/`, its hold `landing_failed` with `retry` only) and PLAN-CL-64's placing decision; say in the progress note what they already cover and build only the rest. (b) From an accepted project-level placing or removal decision of PLAN-CL-64, one landing of kind `unit` handed to `ShortLanding` (one landing per decision, never a batch of units): under `landing.files` the unit's file is written to or deleted from its confined path (PLAN-CL-63) in the primary checkout before the landing, whose prepare finds it there and leaves it uncommitted; under `landing.pull-request` and `landing.main` the primary checkout is not written, and the unit's text (or its removal) with its confined path is passed as the landing's change set, which `PLAN-CL-82`'s prepare writes in its short-lived worktree; a decision refused by PLAN-CL-64 starts no landing. Listing a landing in flight in the project's running work is not this plan's: PLAN-CL-24 deliverable 2's `RunningWork` lists short landings of all kinds. Done when: a placing and a removal at project level each start exactly one `unit` landing whose change set is the unit's file (fails at `820d9a5c`: no such logic exists); under `landing.pull-request` and `landing.main` the primary checkout is byte-equal before and after and the change set carries the unit's text, under `landing.files` the file is written there; a refused decision and a unit outside the confined directories start none (matched control).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. Validation and placing enforce the unit-file size cap the loaders enforce (leftover of PLAN-CL-64, verify first, tests first R10). (a) Verify first: re-read UnitValidation.validate (UnitValidation.java:301-327), UnitPlacement.decide and apply, ProjectUnitLoader.java:275-288 and MachineUnitLoader.java:97-110 at the head of main; say in the progress note what they cover now and build only the rest. (b) validate refuses a text above the byte limit of the level's loader (ProjectUnitLoader.MAX_UNIT_FILE_BYTES, value read once from the unit limits) with the loader's own finding code unit_too_large, before parse, for the project and the machine level, and counts bytes of the UTF-8 encoding; decide and apply never produce an Accepted decision or a write for such a text. (c) The documentation that says validation is exactly as the level loads it names the cap (workflow-unit.adoc, validation section) and one ADR records it (R11).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

Done when: a unit text of MAX_UNIT_FILE_BYTES plus one byte validates to a finding unit_too_large for the project target and for the machine target, with no parse and no dry run, and a text of exactly MAX_UNIT_FILE_BYTES passes the check (matched control) (fails at 0231fc817: UnitValidation.validate has no byte check); a placing decision for the oversized text is a refusal, never Accepted, and apply writes no file for it (the directory is byte-equal before and after); a multi-byte text whose character count is below the cap and whose UTF-8 size is above it is refused (the cap is bytes, not characters); the loaders' refusal code and the validation finding carry the same constant (one source, no second literal).

Documentation inside the deliverables (R06): the placing section of `workflow-unit.adoc`, one ADR per decision, the Traceability rows (PM-WF-22, PM-WF-16), the package file `process-designer.adoc` deleted when T1 to T6 are built (T7, the routes, stays owed outside), the index row.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` per module. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end. The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- Out of scope: the decision of a placing (PLAN-CL-64), the confinement (PLAN-CL-63), the levels (PLAN-CL-62); the short landing's change set per landing variant, prepare, commit, wait, hold `landing_failed` and its acts (PLAN-CL-82 deliverables 1 and 2); the listing of a short landing in flight in the project's running work (PLAN-CL-24 deliverable 2, `RunningWork`, all kinds).
- **Owed outside (plan-marshall-mcp):** the unit text of the compiled sub-workflow `git-land-unit` (state catalogue 18), its routes and wiring; the registration of any primitive it needs; the raise of `config_drift` at the phase handshake from deliverable 1's verdict (with `PLAN-CL-86`'s owed `config_hash` recomputation).
- Operator decision (2026-12-11, grilling G1): the plan is un-parked to `staged`, builds on PLAN-CL-64 and PLAN-CL-82, and is cut to the in-force rule plus the unit-specific glue PLAN-CL-82 does not cover.
- Operator decisions still owed (R07): none.
- Operator (2026-12-11, grilling pass 3, I15): the clause "list the short landing in running work" is dropped; PLAN-CL-24 deliverable 2's `RunningWork` lists short landings of all kinds.
- Orchestrator (2026-12-11, grilling pass 4, G-19, ~75 %): deliverable 1 is a pure in-force verdict over passed-in facts; the raise of `config_drift` at the handshake is owed outside.
- Orchestrator (2026-12-11, grilling pass 4, G-2, ~75 %): deliverable 2 writes the primary checkout only under `landing.files`; under `landing.pull-request` and `landing.main` it passes the unit's text as the change set, and `PLAN-CL-82`'s prepare writes it in the short-lived worktree.
- ADR rule (R11): the next free number of each directory at outline time.
- No dependency or plugin is added; no audit record is written by a placing.

## Claim Labels

- OBSERVED (at `820d9a5c`): no class implements a short landing or a `git-land-<kind>` state; no code names `landing_failed` (`pm-*/src/main` has none); the specification defines both (`doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc:113-150`, `01-conventions-generic-conditions.adoc:281`). PLAN-CL-82 builds them (`ShortLanding`, `ShortLandingWait`); re-read at the head of `main`.
- OBSERVED: the specification's prepare of a short landing writes the unit in the primary checkout only for `landing.files` and otherwise prepares in a short-lived worktree of the base branch (`doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`, state `git-land-<kind>.prepare`).
- HYPOTHESIS: the engine side of D9 left here is a pure in-force function plus the glue from a placing decision to a `unit` landing. Verify-first: read the specification's item 5 of Designing a Process, `PlanInstanceComposer`'s `config_drift` path and PLAN-CL-82's landing at the head of `main`; reduce deliverable 2 to what PLAN-CL-82 does not build.

## Expected Surface

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitInForce.java` (new) — deliverable 1
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/ProjectUnitLanding.java` (new) — deliverable 2
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java` — `config_drift` and `config_adopted`, read
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/land/ShortLanding.java` (PLAN-CL-82) — called, read
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitInForceTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/ProjectUnitLandingTest.java` (new)
- OBSERVED: `pm-workflow/doc/developer/workflow-unit.adoc` — the placing section
- OBSERVED: `doc/plans/process-designer.adoc` — deleted when T1 to T6 are built
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append] — only where the outline finds a record owed
- HYPOTHESIS: `doc/log-messages/pm-workflow.adoc` [append] — the generated listing of the module's log messages, regenerated by the holder test (R12), only with a record
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitValidation.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitPlacement.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitValidationTest.java` [append]
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitPlacementTest.java` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-64, PLAN-CL-82
- Waits outside this epic: the unit text of `git.land-unit` (plan-marshall-mcp); the engine logic does not block on it.
- Sequencing: runs after PLAN-CL-64 (the placing decision it lands) and PLAN-CL-82 (the short landing it calls); builds on PLAN-CL-62 (levels) through PLAN-CL-64. PLAN-CL-24 lists the `unit` landing in flight in the running work (I15); no edge.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-66-process-designer-project-placing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
