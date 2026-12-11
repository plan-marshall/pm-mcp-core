# PLAN-CL-66: The process designer: a unit placed at project level lands as a short landing

status: parked — blocked outside: the short landing `git.land-unit` (a compiled sub-workflow of plan-marshall-mcp and its prepare step, which no plan of the three closure epics owns) and the landing logic shared with the intake's short landing `git.land-removal` (PLAN-CL-61)

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
package: process-designer

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off once its blocker is lifted. Lives at `plans/PLAN-CL-66-process-designer-project-placing.md` and is queued as one row file, `queue/PLAN-CL-66.json`, in the epic ledger (lane `runbook`, status parked). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R19, R20, R22.

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-unit.adoc` and `pm-workflow/doc/developer/workflow-plan.adoc`; ADRs in `pm-workflow/doc/adr/workflow-unit/` and `pm-workflow/doc/adr/workflow-plan/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

A unit placed or removed at project level is written to `.marshall/config/` (a recipe's workflow to `.marshall/recipes/`) and landed by one commit through the short landing `git.land-unit`, by the project's landing (`landing.pull-request`, `landing.main`, or left uncommitted with `landing.files`). The plan builds the engine side of that: the change to land, when a landed unit is in force for a new plan and for a running one, and the hold of a failed landing. The short landing's own unit text and its prepare step are the blocker. It runs when the blocker is lifted.

## Provenance

- Old `PLAN-V2-69` D9 (project level as a short landing) = the three deliverables below (cut into three because the old text carries the change set, the in-force rule and the hold).
- Package `process-designer` T5 (project level as a short landing).
- The part of the old text that names `git.land-unit` and the hold `landing_failed`: the instance's unit text is owed to plan-marshall-mcp.

## Deliverables

1. **The change a project-level placing lands.** From a placing decision (PLAN-CL-64) the change set of one commit: the unit written to or deleted from `.marshall/config/` (a recipe's workflow under `.marshall/recipes/`), with the files and their paths confined as in PLAN-CL-63, in the primary checkout for `landing.files` (uncommitted, left to the operator) and prepared for a short-lived worktree of the base branch otherwise. Done when: a placing and a removal at project level each yield exactly the files and the landing the project's landing variant names, with `landing.files` leaving the working tree changed and no commit requested (fails at `820d9a5c`: no such logic exists); a unit outside the confined directories yields nothing.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **When a project unit is in force.** A new plan starts from the base branch and takes a project unit only once it has landed there; a running plan adopts it through `config_drift` once its worktree has it, at its next sync with the base branch; with `landing.files` no plan takes it until it is committed; a machine unit is in force from its placing. Done when: for each of the three landing variants a fixture shows a new plan taking the unit only after the landing (before it the plan resolves the next level), and a running plan raising `config_drift` only after its sync (fails at `820d9a5c`); a `landing.files` unit never reaches a plan before a commit contains it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **A failed landing is a hold.** Until it has landed, a short landing shows in the project's running work, and a failed landing waits for the operator as the hold `landing_failed` with its cause (`git-land-unit.failed`); a retry returns to the prepare step. Done when: a failed landing yields the hold with the cause and a retry clears it (fails at `820d9a5c`: no `landing_failed` hold exists in code); a landing in flight is listed in the project's running work and not after it landed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

Documentation inside the deliverables (R06): the placing section of `workflow-unit.adoc`, one ADR per decision, the Traceability rows (PM-WF-22, PM-WF-16), the package file `process-designer.adoc` deleted when T1 to T6 are built (T7, the routes, stays owed outside), the index row.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` per module (targeted `-Dtest`, per-module, with `--timeout`). The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- Out of scope: the decision of a placing (PLAN-CL-64), the confinement (PLAN-CL-63), the levels (PLAN-CL-62).
- **Owed outside (plan-marshall-mcp):** the compiled sub-workflows `git-land-unit` and its sibling short landings (state catalogue 18), their routes and wiring; the registration of any primitive they need. **Owed outside (pm-provider-git, PLAN-PV):** any git operation the prepare step needs that the contract lacks (for the worktree of the base branch).
- Operator decisions still owed (R07): who owns the short-landing family (`prepare`, `commit`, `await-merge` of `git-land-<kind>`): the register assigns it to none of the plans of the three epics. The decision unparks this plan.
- ADR rule (R11): the next free number of each directory at outline time.
- No dependency or plugin is added; no audit record is written by a placing.

## Claim Labels

- OBSERVED: no class implements a short landing or a `git-land-<kind>` state; no code names `landing_failed` (`pm-*/src/main` has none); the specification defines both (`doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc:113-150`, `01-conventions-generic-conditions.adoc:281`).
- OBSERVED: `git.commit_and_push` and the commit primitives exist in `pm-provider-git` (`GitStageAndCommitPrimitive`); the short landing's `prepare` step and the worktree of the base branch have no implementation.
- HYPOTHESIS: the engine side of D9 is a pure change-set function plus an in-force function plus a hold record; the landing unit calls them. Verify-first: read the specification's item 5 of Designing a Process and `PlanInstanceComposer`'s `config_drift` path; reduce the deliverables if the blocker's owner builds part of it.
- HYPOTHESIS: the hold kind `landing_failed` has a place in the plan-control hold records of PLAN-CL-17. Verify-first: `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc#holds`.

## Expected Surface

- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/ProjectUnitChange.java` (new) — deliverable 1
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/UnitInForce.java` (new) — deliverable 2
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/unit/LandingHold.java` (new) — deliverable 3
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java` — `config_drift` and `config_adopted`, read
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/ProjectUnitChangeTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/UnitInForceTest.java` (new)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/unit/LandingHoldTest.java` (new)
- OBSERVED: `pm-workflow/doc/developer/workflow-unit.adoc` — the placing section
- OBSERVED: `doc/plans/process-designer.adoc` — deleted when T1 to T6 are built
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-workflow.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-64, PLAN-CL-82
- Waits outside this epic: the short landing `git.land-unit` of plan-marshall-mcp and an owner for its prepare step; the epic register names PLAN-CL-60 for the intake's short landings, but neither PLAN-CL-60 nor PLAN-CL-61 builds it: PLAN-CL-61 deliverable 1 builds only the request of the documents move, so the family has no builder yet (open question).
- Sequencing note: deliverable 3 records its hold in the plan-control hold records of PLAN-CL-17 (a read of the head of that plan, not a declared dependency). The register states no in-epic dependency for this plan; `Relies on: PLAN-CL-64` is added because the placing decision it lands is built there (flagged to the orchestrator).
- Sequencing: runs after the blocker is lifted; builds on PLAN-CL-62 (levels) through PLAN-CL-64.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-66-process-designer-project-placing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
