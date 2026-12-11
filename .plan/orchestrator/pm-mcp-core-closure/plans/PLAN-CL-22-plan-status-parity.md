# PLAN-CL-22: The status store carries the members of its schema, and the node state has its wire name

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: process-and-overview (task 8, and the wire name of the node states of task 1)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-22-plan-status-parity.md` and is queued as one row file, `queue/PLAN-CL-22.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R06, R07, R08, R10, R11, R13, R14, R15, R18, R19, R20. (R10: every claim is proved by a test that fails first; R13: `format_version` stays `1`, a format change replaces version 1 in place; R14: the status store is a durable `core.store` protocol; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (the status section) and `pm-workflow/doc/developer/workflow-plan.adoc` (the node states); ADR directories `pm-core/doc/adr/core-store/` and `pm-workflow/doc/adr/workflow-plan/`; layout: workstream WS-05.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Two readings of the specification are false at the code today, and the process resource of PLAN-CL-23 and the overview of PLAN-CL-24 read both. First, the status store's schema declares seven members that `WorkflowStatusCodec` neither reads nor writes, two of them (`created_at`, `phase_entered_at`) required, so `WorkflowStatusSchemaParityTest.membersEqualSchema` is `@Disabled`. Second, a node pruned from a plan is `not_in_this_plan` on the wire where the specification says `not_in_plan`. The plan brings the codec and its writers to the schema for five of the seven members (`pause` is PLAN-CL-14's, `outline_review_revisions` PLAN-CL-42's), runs the parity test over the rest, and renames the wire value.

## Provenance

- PLAN-V2-26 D9 (schema parity of the status store; package task 8): deliverable 1. At `820d9a5c` the missing members are seven, not eight: `onboard_run` and `onboard_steps` have since been added; the missing ones are `title`, `created_at`, `phase_entered_at`, `pause`, `terminal_reason`, `setup_aspect` and `outline_review_revisions`. Of these, `pause` goes to PLAN-CL-14 and `outline_review_revisions` to PLAN-CL-42 (Orchestrator (2026-12-11, grilling pass): single owners); this plan builds the other five.
- The wire fix `not_in_this_plan` to `not_in_plan` (the orchestrator's carry from the re-grounding of PLAN-V2-26 D2): deliverable 2.
- PLAN-V2-26 D1 ("Implements ..."): dropped, a statement. D2 to D8: PLAN-CL-23 and PLAN-CL-24.

## Deliverables

Two deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The status codec carries five of the seven members (tests first, R10, R14).** `WorkflowStatusCodec.MEMBERS` gains `title`, `created_at`, `phase_entered_at`, `terminal_reason` and `setup_aspect` in the schema's order; all five are typed on `WorkflowStatus` (the overview of PLAN-CL-24 reads `title`, `created_at` and `phase_entered_at`). The engine writes three of them: `created_at` once at the start and never again, `phase_entered_at` at every change of the phase value, and `title` at the plan's creation (the engine start of a plan scope, `WorkflowEngine.initialStatus`, `:371` at `5e1cef34`, with the title the creating caller hands in). The other writers are not this plan's: `terminal_reason` is written by the epic's archive and cancel of PLAN-CL-09 (`completed`, `cancelled`) and by the release of PLAN-CL-13 (`released`), each calling the typed member; the replacement of `title` by the refine or outline phase (`status.schema.json:27`) is owed to the route that receives `submit:refine` and `submit:outline` (`plan-marshall-mcp`, as PLAN-CL-40 records), and is named as owed in the landing; `setup_aspect` (workspace scope, `setup_run` aspect, `status.schema.json:86`) is typed and round-trips, and no writer of it is built here. `terminal_reason` is an epic member only (`status.schema.json:71`): the codec refuses a non-null `terminal_reason` on a scope that is not an epic, with the member named, on read and on write; a plan's end writes `outcome`, never `terminal_reason`. `pause` (with the pause act, PLAN-CL-14) and `outline_review_revisions` (with the outline review, PLAN-CL-42) are not built here. `membersEqualSchema` loses its `@Disabled` and runs with a documented exclusion of exactly those of `pause` and `outline_review_revisions` that are not yet in the codec at the head (a member PLAN-CL-14 or PLAN-CL-42 already added is not excluded), each named with the plan that adds it and removes it from the exclusion; if the outline finds the exclusion cannot be stated without weakening the test, the test stays `@Disabled` with a reason naming PLAN-CL-14 and PLAN-CL-42, and the landing says which. Developer guide section and, if the typing is a design decision, one ADR go with it. Done when: each of the five members round-trips as a typed member of `WorkflowStatus`; a status document without `created_at` or `phase_entered_at` is refused as the schema requires; a plan, workspace or machine status carrying a non-null `terminal_reason` is refused with the member named while an epic status carrying it round-trips (matched control); the engine start writes `created_at`, `phase_entered_at` and the plan's `title` and a phase change moves only `phase_entered_at`; `membersEqualSchema` runs with the exclusion (at most those two members) and passes (it is skipped at `820d9a5c`, so the claim holds by a failing run id of a deliberately removed member outside the exclusion), or stays `@Disabled` as above, reported so.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The node state `not_in_plan` (tests first, R10).** The pruned node's state is `not_in_plan` on the wire with its prune reason; the Java constant, its Javadoc, the tests that name it and the developer guide follow. Done when: a pruned call and a pruned state each yield the wire value `not_in_plan` with their reason (fails at `820d9a5c`, where the value is `not_in_this_plan`); no source, test or document below `pm-*/` and `doc/` names `not_in_this_plan` after the change (archived ledgers and the orchestrator's files below `.plan/` keep the old name and are not checked).
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when (all):**
- Re-read first at the head of `main` (the staging read `820d9a5c` on 2026-12-10; drop what a merge since settled and name the commit).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form.

## Standing Constraints

- **Out of scope:** the process tree, the events and the timeline (PLAN-CL-23); the overview (PLAN-CL-24); the member `pause` and the pause act (PLAN-CL-14; Operator (2026-12-11, grilling pass 3, I9): if this plan lands first, `pause` stays in the exclusion and PLAN-CL-14 removes it; if PLAN-CL-14 landed first, this plan enables the test without excluding `pause`); the member `outline_review_revisions` and the outline review (PLAN-CL-42) (Orchestrator (2026-12-11, grilling pass)); the terminal-reason writers of the epic plans (they call the member this plan adds). `phasesEqualSchema` and `scopeTypesEqualSchema` are already enabled and stay so.
- **Format version stays `1` (R13):** the codec change replaces version 1 in place; no reader of an older document.
- **Owed outside:** the replacement of a plan's `title` by the refine or outline phase, on the route that receives `submit:refine` and `submit:outline` (`plan-marshall/plan-marshall-mcp`; D-4 of grilling pass 4). The `pm-api` enum of the node states already carries `NOT_IN_PLAN` (`NodeState.java:28` in `plan-marshall/pm-mcp-clients`), and the specification already says `not_in_plan` (Runtime Model § The Plan's Process as a Structure, documentation repository).
- **Operator decisions still owed (R07):** none.
- Operator (2026-12-11, grilling pass 2, H9; its reason revised by grilling pass 3, D-4): PLAN-CL-13 and PLAN-CL-16 take a hard edge on this plan for the status codec: PLAN-CL-13 writes the epic's `terminal_reason` `released`, and PLAN-CL-16's plan end writes `outcome` into a status whose codec refuses `terminal_reason` on a plan scope; this plan lands before both.
- Orchestrator (2026-12-11, grilling pass 3, D-3, ~95 %): deliverable 2's absence check is limited to `pm-*/` and `doc/`; archived ledgers and orchestrator files keep the old name. The owed line to `pm-api` is void (`NodeState.NOT_IN_PLAN` exists).
- Orchestrator (2026-12-11, grilling pass 3, D-4, ~85 %): the codec refuses `terminal_reason` on a scope that is not an epic; a plan's end writes `outcome` and its reason, never `terminal_reason`.
- Orchestrator (2026-12-11, grilling pass 4, D-4, ~80 %): deliverable 1 types all five members on `WorkflowStatus`; the engine writes `created_at`, `phase_entered_at` and `title` at creation; `terminal_reason`'s writers are PLAN-CL-09 (`completed`, `cancelled`) and PLAN-CL-13 (`released`); the refine/outline replacement of `title` is named owed to `plan-marshall-mcp`'s `submit:refine`/`submit:outline` route.
- **ADR rule (R11):** at most one ADR in `pm-core/doc/adr/core-store/`, at the next free number at outline time, renumbered against `origin/main` before finalize and after every rebase.
- Quality must not fall; no assertion is weakened to make a merge fit. No new hand-written double (EasyMock); no dependency or plugin is added; `pom.xml` is not edited. `status.schema.json` stays byte-stable.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `status.schema.json:6` requires `created_at` and `phase_entered_at`; the schema properties not in `WorkflowStatusCodec.MEMBERS` (`:166-172`) are exactly `title`, `created_at`, `phase_entered_at`, `pause`, `terminal_reason`, `setup_aspect` and `outline_review_revisions` (computed by comparing the schema's property names with the member list).
- OBSERVED: `WorkflowStatusSchemaParityTest.java:84-91` carries `@Disabled` on `membersEqualSchema`; `phasesEqualSchema` (`:181`) and `scopeTypesEqualSchema` (`:190`) are enabled.
- OBSERVED: `WorkflowEngine.java:372-391` (`initialStatus`) is the one production builder of a `WorkflowStatus` besides the codec read, and sets neither `created_at` nor `phase_entered_at`.
- OBSERVED: `PlanProcessStates.java:229` declares `NOT_IN_THIS_PLAN("not_in_this_plan")`; the wire name appears in `PlanProcessStatesTest.java:100`, `PlanInstanceComposerTest.java:1324,1345` and `pm-workflow/doc/developer/workflow-plan.adoc:669`; `doc/specification/workflow-dsl/04-ast-node-model.adoc:278` and the documentation repository's Runtime Model say `not_in_plan`.
- HYPOTHESIS: the phase value changes at the engine sites that set `.phase(...)` (`WorkflowEngine.java:911,1352,1489,2049`), so `phase_entered_at` is written there — verify-first by reading each site; a site in another class is added to the surface.
- Verify-first clause: the outline reads the codec, the engine builders and the schema at the head of `main` before it scopes; a refutation loops back to re-scope.

## Expected Surface

Declared by file. Exact names are settled at the outline.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatusCodec.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusSchemaParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/WorkflowEngine.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/engine/WorkflowEngineTest.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanProcessStates.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanProcessStatesTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceComposerTest.java`
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc`
- OBSERVED: `doc/specification/store-schemas/02-workflow-state-store.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json` (byte-stable), `doc/plans/README.adoc` (the row `process-and-overview` stays `open`; PLAN-CL-01 corrects the index), `doc/plans/process-and-overview.adoc` (its task 8 is narrowed by the plan that closes the package, PLAN-CL-24).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- PLAN-CL-21, PLAN-CL-23 and PLAN-CL-24 read the members this plan adds; they follow it (PLAN-CL-21 with a hard edge, D-8). PLAN-CL-13 (the release, which writes the released epic's `terminal_reason`) and PLAN-CL-16 (the plan ends, which write `outcome` and never `terminal_reason`) follow this plan with a hard edge for the status codec (grilling pass 2, H9; grilling pass 3, D-4). PLAN-CL-18 follows it too: its new status member joins the parity test this plan re-enables, and if the test stays `@Disabled` it pins its member by a targeted assertion instead (C-10). PLAN-CL-17 deliverable 5 changes the nested `integrity` member of `pending_condition` in the same codec and schema; it lands after this plan through PLAN-CL-16. PLAN-CL-14 adds the member `pause` and PLAN-CL-42 the member `outline_review_revisions` to the codec this plan extends; each removes its member from the parity test's exclusion if this plan landed first, and if one of them landed first this plan leaves its member out of the exclusion (or, if the test stayed `@Disabled`, the later of the two re-enables it).
- Overlaps with PLAN-CL-23 in `PlanProcessStates.java` and its tests (this plan renames the constant, PLAN-CL-23 reads it) and with every plan that builds a `WorkflowStatus` in a test; run this plan before PLAN-CL-23. A test fixture that builds a status gains the two required members; that edit is a mechanical rewrite of fixtures of other plans' packages.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-22-plan-status-parity.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
