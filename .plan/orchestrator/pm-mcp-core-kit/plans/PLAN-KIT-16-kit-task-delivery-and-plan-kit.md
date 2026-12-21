# PLAN-KIT-16: Task tools[], plan kit, adopt and delivery rules

epic: pm-mcp-core-kit
workstream: WS-06

## Objective

Give the selection a place to live: a `tools` field on the task record that the envelope allocator reads (PM-WATCH-DISP-90), the plan instance's bound set and plan kit with digests, the reach of a kit change into a running plan only through `config_drift` and `adopt`, and the delivery rules of `kits/05-delivery.adoc` as far as they are decidable here.

## Deliverables

1. `tools` on the plan task record: `task-record.schema.json` changes in place (R13), `PlanTaskRecord` and its codec carry the set, and `EnvelopeAllocator.summary` passes it into `PlannedTaskSummary` instead of `Set.of()`.
   - Done when: failing at `2e4b02acc`: a task with two tools packs apart from a task with none and from one with others; a record without `tools` reads as empty; `EnvelopePackerTest` stays green (holds at `2e4b02acc` for the existing cases once the verify-first confirms the packer is unchanged by CL-38).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. Plan instance records: the bound set at the plan's start (the epic's selection, or the project's whitelist for a plan without an epic) with the items' digests, and the plan's kit (the union of the task kits with digests) once Phase 4 derived the tasks.
   - Done when: failing at `2e4b02acc`: round trip and a plan without a kit reads as the start set only.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. Kit change reaches a running plan only through `config_drift` and `adopt`: a changed digest or switched-off item of the bound set is reported as drift; nothing changes the recorded set but `adopt`.
   - Done when: failing at `2e4b02acc`: a changed level leaves the plan's record unchanged; drift is reported; adopt replaces it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. Delivery rules as pure decisions: a warm worker whose generation received an item with the same `provides` but another item does not take the offer; a task's `tools[]` must be a subset of the generation's launch set; upstream tools recorded per generation. Verify-first: confirm which of these have a decision point in this repository (a `runtime.worker` offer path) or are the assembly's alone; record the rest owed outside.
   - Done when: failing at `2e4b02acc`: fixtures for each rule that has one; an owed-outside entry for each that has not.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (`workflow-envelope`, `workflow-plan` guides and one ADR per decision; next free ADR number at outline); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` runs and per-module runs, `verify -Pcoverage`, then both integration profiles. Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is 0, or each remaining finding's key is selected for dismissal by the operator; `unknown` for a failed read, never 0.
- Waits outside this epic: the closure plan on branch `feature/cl-38-quorum-roles-calibration-and-corrections` changes `EnvelopeAllocator.java` and `EnvelopePacker.java` (OBSERVED by branch diff at the head); start after it lands.
- Owed outside: the producer calling selection in Phase 4 and the task-record write (`plan-marshall-mcp`); the `kit explain` screens (`pm-mcp-clients`).

## Claim Labels

- OBSERVED: the allocator passes an empty tool set — `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeAllocator.java:262`; the watch — `doc/implementation-watch/model-work.adoc:303-317`.
- OBSERVED: `PlanTaskRecord` has `skills` and no `tools` — `pm-core/src/main/java/de/planmarshall/core/store/PlanTaskRecord.java:46-49`.
- OBSERVED: delivery rules — `doc/specification/kits/05-delivery.adoc:15-18`.
- HYPOTHESIS: the plan instance record is in `pm-workflow/src/main/java/de/planmarshall/workflow/plan/` (`PlanInstance`, `PlanInstanceHeader`) and `config_drift`/`adopt` exist there; confirm (verify-at-outline).
- HYPOTHESIS: no offer path with `provides` or `tools[]` exists in `pm-runtime/.../worker/` — not shown by reading.
- Verify-first clause: deliverable 4 settles its own scope; deliverables 2 and 3 settle where `adopt` lives.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PlanTaskRecord.java`, `pm-core/src/main/resources/de/planmarshall/core/store/task-record.schema.json`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeAllocator.java`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/` (instance record, drift/adopt), tests under `pm-workflow/src/test/` and `pm-core/src/test/`
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-envelope.adoc`, `pm-workflow/doc/developer/workflow-plan.adoc`, ADRs
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/model-work.adoc`, `doc/implementation-watch/kits.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-13
- Overlaps with: PLAN-KIT-17 (`EnvelopePacker` tests)
- Adjacent to: `EnvelopePacker.java` is read only.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-16-kit-task-delivery-and-plan-kit.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.