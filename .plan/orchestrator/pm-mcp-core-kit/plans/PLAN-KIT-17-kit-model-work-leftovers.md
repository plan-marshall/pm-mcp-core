# PLAN-KIT-17: kit-item topic rule, machine qualification checks, generators

epic: pm-mcp-core-kit
workstream: WS-06

## Objective

Close the minors of PLAN-KIT-04: a `kit-item` corpus item of a role that is not `zero_tool` is graded nowhere, `MachineQualification` is lenient about its inputs, two tests cannot fail, and a generator for `QueueTaskRecord.Scope` is missing.

## Deliverables

1. `kit-item` topic rule: a corpus item whose topic names the prompt `kit-item` for a role that is not `zero_tool` is today excluded from `own` and given to no topic. OPERATOR DECISION 2026-12-21: refuse such an item at corpus load with a named reason (a `zero_tool` role's `kit-item` item is unchanged); build it, test it, and state it in the ADRs `core-role/012` and `workflow-model/004`'s successors (next free numbers at outline).
   - Done when: failing at `2e4b02acc`: the rule is recorded in the spec and an ADR and a fixture with such an item is refused with its named reason; a `zero_tool` role's item still gets `kit-item`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. `MachineQualification`: `skip_roles` and `skip_decisions` are type-checked, an unknown top-level member is refused or its tolerance documented, and the hand-copied required-member bounds are pinned by a parity test against `machine-config.schema.json` where a module sees both (neither pm-workflow nor pm-runtime does; if none does, the test is owed to the assembly and recorded).
   - Done when: failing at `2e4b02acc`: a wrong-typed `skip_roles` is refused; the bounds are pinned or the owed-outside entry exists.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. Two tests that cannot fail: the "artifact set alone" test for the class uses a lookup that fails when consulted; the "other order" set test uses an order-sensitive stand-in so an order-sensitive packer fails it.
   - Done when: each fails when the property it names is broken.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
4. A generator for `QueueTaskRecord.Scope` in `pm-core:tests` (`CoreGenerators`) replaces the three records `generated-builder-refusal-exceptions.txt` gained; the file shrinks.
   - Done when: failing at `2e4b02acc`: the three records are removed and the scan still passes.
   - Skills: pm-dev-java-cui:cui-testing, pm-dev-java:junit-core
   - Persona: module-tester

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (`core-role`, `workflow-model` guides and one ADR per decision; next free ADR number at outline); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` runs and per-module runs, `verify -Pcoverage`, then both integration profiles. Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is 0, or each remaining finding's key is selected for dismissal by the operator; `unknown` for a failed read, never 0.
- Waits outside this epic: the closure plan on branch `feature/cl-38-quorum-roles-calibration-and-corrections` changes `ModelCaller.java`, `MachineQualification.java` and their tests (OBSERVED by branch diff at the head); start after it lands.
- Owed outside: the artifact-set record writer for a machine-scope task, the assembly adapting to `ModelJob`/`ModelQueue` carrying `Scope` (`plan-marshall-mcp`).

## Claim Labels

- OBSERVED: `own` excludes a `kit-item` item of any role, `KIT_ITEM` is given only to a `ZERO_TOOL` role — `pm-core/src/main/java/de/planmarshall/core/role/qualification/RoleTopics.java:66,91,151`.
- OBSERVED: `MachineQualification` names the fields `skip_roles` and `skip_decisions` — `pm-workflow/src/main/java/de/planmarshall/workflow/model/MachineQualification.java:73-74`.
- HYPOTHESIS: no type check of those two fields, unknown top-level members ignored, bounds hand-copied without a parity test — confirm in `MachineQualification.java` (verify-at-outline).
- HYPOTHESIS: the two tests and the three exception records as described; the exceptions file is `generated-builder-refusal-exceptions.txt` under `pm-core/src/test/resources` (locate at outline).
- HYPOTHESIS: a generator for `Scope` is placed in `de.planmarshall.core.testing.generators` registered by `CoreGenerators` (ADR 012 of the repository).

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/qualification/RoleTopics.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/model/MachineQualification.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/model/MachineQualificationTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/model/ModelCallerTest.java`
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/EnvelopePackerTest.java`, `pm-core/src/test/java/de/planmarshall/core/role/qualification/`, `pm-core/src/test/java/de/planmarshall/core/testing/generators/` and the exceptions file
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/kits.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: PLAN-KIT-16 (`EnvelopePacker` tests)
- Adjacent to: PLAN-KIT-19 supplies the items the topic rule grades.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-17-kit-model-work-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.