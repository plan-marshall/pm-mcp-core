# PLAN-CL-65: The call-graph expansion qualifies its state keys by unit

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
package: process-designer

> **Superseded 2026-12-11 (grilling pass 2, H23):** folded into PLAN-CL-63 as its deliverable 5. Do not emit this spec.

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-65-call-graph-keys-by-unit.md` and is queued as one row file, `queue/PLAN-CL-65.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R08, R10, R11, R14, R15, R19, R20, R22. (R10: the collision is reproduced by a test before any change.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-verify.adoc` and the amended ADR `pm-workflow/doc/adr/workflow-verify/033-invariants-over-the-call-resolved-graph.adoc`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

`CallGraphExpansion` keys the states of the expanded unit graph by their bare id, so a call state and a real state of the same name in two units are one key. The specification defines such duplicates by design (the plan unit calls `phase-6-finalize` at its entry `hand_back` in a call state `finalize.hand-back`, and the phase unit has a real state of that name), so the fix is not a refusal: the key is qualified by unit. The plan first reproduces the collision at the head of `main`; where the expansion proves correct for the real default plan, only a test that pins the keys is kept.

## Provenance

- Old `PLAN-V2-69` D13 (the call-graph expansion qualifies its keys by unit, folded in by the operator's decision of 2026-10-29): this is the plan's single deliverable, detached from the process designer (the regrounding found it independent). Source: the landing analysis of PLAN-43 and the scenarios lead of 2026-10-29.
- The ADR amendment named by the old item (033, the conservative direction) is part of the deliverable.

## Deliverables

1. **The expansion's states, edges and owners are keyed by unit and state (verify-first).** (a) Reproduce: a new `CallGraphExpansionTest` builds the expansion of the fixture units `plan.pmwf` and `finalize.pmwf` (both hold `finalize.hand-back`) and shows what happens to the call state: the real state is dropped by `putIfAbsent`, the call state's edges are seeded and then replaced, the owners map names one unit. (b) If the collision merges two states, qualify the key by unit (the unit id plus the local state id), keep the local id for the diagnostics, and change `CallGraphExpansion`, its two users `UnitGraph` and `CompiledInvariants`, and the test `DefaultPlanUnitTest.walk`, which reads `expansion.states().get(current)` by bare id. (c) If the expansion is correct for the real default plan, keep only the test that pins the keys and record that in the progress note and the ADR. ADR `workflow-verify/033` is amended, not replaced, with the keying decision. Done when: the new test fails at `820d9a5c` on the collision (or, in case (c), passes and pins the keys, then reported as met by form), the qualified expansion keeps both states of `finalize.hand-back` with the call state's edges intact, every existing `CompiledInvariantsTest` and `DefaultPlanUnitTest` case passes unchanged in meaning (holds at `820d9a5c`), and each violation still names the unit and the state it reports.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

Documentation inside the deliverable (R06): the amended ADR 033, the compiled-invariants section of `workflow-verify.adoc`, a Traceability row where the invariants' implementation is recorded, the package file `process-designer.adoc` trimmed of the item, the index row.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` for `pm-workflow` (targeted `-Dtest`, with `--timeout`). The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- Out of scope: any change to the invariants' meaning, the verifier's rules and the units' text.
- **Owed outside:** none (the fixtures are test resources of this repository; the default units are plan-marshall-mcp's and are not touched).
- Operator decisions still owed (R07): none.
- ADR rule (R11): ADR 033 is amended; a new ADR takes the next free number of `pm-workflow/doc/adr/workflow-verify/` at outline time only if the keying is a decision separate from 033.
- Pre-1.0: no compatibility shim for the old keys; the two users and the test change together.
- The expansion stays context-insensitive (ADR 033); only the key changes.

## Claim Labels

- OBSERVED: the states and owners are collected with `putIfAbsent` by bare id (`pm-workflow/.../verify/CallGraphExpansion.java:130-136`), the edges are seeded with `successors.put(state.id(), targets)` (`:237`) and a call state's edges are cleared and replaced (`:253-254`).
- OBSERVED: the collision is in the fixture corpus: `pm-workflow/src/test/resources/unit-fixtures/defaults/plan.pmwf:114` is a call state `finalize.hand-back` (call `phase-6-finalize entry hand_back`) and `.../finalize.pmwf:59` is a real state of the same name.
- OBSERVED: users of the expansion's maps: `UnitGraph`, `CompiledInvariants` (`:378-417`, `:502-546`) and `DefaultPlanUnitTest.java:223-240`; no test is named `CallGraphExpansionTest`.
- OBSERVED: ADR `workflow-verify/033-invariants-over-the-call-resolved-graph.adoc` states the context-insensitive reading and the owners.
- HYPOTHESIS: the self-loop or the merge the old finding expected was read from the code, not run. Verify-first (a): run the expansion on the fixture corpus; the outcome decides between the fix and the pinning test.
- HYPOTHESIS: the names `completed`, `handed_back` and `returned`, which the old finding listed as colliding, are terminals of the plan unit and of the phase units, not states with a call. Verify-first: list the actual duplicate keys of the corpus in the progress note.

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CallGraphExpansion.java` — the keys
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/UnitGraph.java` — a user of the keys
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/verify/CompiledInvariants.java` — a user of the keys
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/CallGraphExpansionTest.java` (new)
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/DefaultPlanUnitTest.java` — reads the keys by bare id
- OBSERVED: `pm-workflow/src/test/resources/unit-fixtures/defaults/plan.pmwf` — read
- OBSERVED: `pm-workflow/src/test/resources/unit-fixtures/defaults/finalize.pmwf` — read
- OBSERVED: `pm-workflow/doc/adr/workflow-verify/033-invariants-over-the-call-resolved-graph.adoc` — amended
- OBSERVED: `pm-workflow/doc/developer/workflow-verify.adoc` — the expansion's keys
- OBSERVED: `doc/plans/process-designer.adoc` — trimmed
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Sequencing: independent and small; runs at any time. `CompiledInvariants.java` is also edited by PLAN-CL-62 (a recipe invariant) and PLAN-CL-63 (`INV-AXIS-1`): the key change touches the accessors at `:502-546`, those plans the check bodies; the gate decides the order, and the plan that lands second rebases on the new key form.
- Overlap: `CompiledInvariants.java` with PLAN-CL-62, PLAN-CL-63, PLAN-CL-40 and PLAN-CL-42 (the planning-phases workstream also edits invariants).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-65-call-graph-keys-by-unit.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
