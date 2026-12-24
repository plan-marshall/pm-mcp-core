# PLAN-KIT-17: kit-item topic rule, machine qualification checks, generators

epic: pm-mcp-core-kit
workstream: WS-06

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Close the minors of PLAN-KIT-04: a `kit-item` corpus item of a role that is not `zero_tool` is graded nowhere, `MachineQualification` is lenient about its inputs, two tests cannot fail, and a generator for `QueueTaskRecord.Scope` is missing.

## Deliverables

1. `kit-item` topic rule: a corpus item whose topic names the prompt `kit-item` for a role that is not `zero_tool` is today excluded from `own` and given to no topic, except an item of the role `worker`, which is graded as `generic`. OPERATOR DECISION 2026-12-21: refuse such an item at corpus load with a named reason (a `zero_tool` role's `kit-item` item is unchanged); build it, test it, and state it in the ADRs `core-role/012` and `workflow-model/004`'s successors (next free numbers on `origin/main`); correct the sentence of `pm-corpus/README.adoc` that says such an item "would be graded nowhere".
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
4. A generator for `QueueTaskRecord.Scope` in `pm-core:tests` (`CoreGenerators`), and `GeneratedBuilderContractTest` of `pm-workflow` builds a `Scope` placeholder the constructors accept (from that generator, or by its own placeholder rule; decide and record), so that the three records `pm-workflow`'s `generated-builder-refusal-exceptions.txt` gained (`ModelJob`, `ModelQueue$Close`, `ModelQueue$Enqueue`) are removed; the file shrinks. (Re-worded 2026-12-24: the contract test builds placeholders by reflection, so the generator alone changes nothing.)
   - Done when: the three records are removed from `pm-workflow`'s file and `GeneratedBuilderContractTest` passes, having been seen to fail with the records removed and the test unchanged.
   - Skills: pm-dev-java-cui:cui-testing, pm-dev-java:junit-core
   - Persona: module-tester

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (`core-role`, `workflow-model` guides and one ADR per decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- The closure plan PLAN-CL-38, which this plan waited for, landed as #1141 (`a552a5aea`): re-read the files it changed on `origin/main`.
- Owed outside: the artifact-set record writer for a machine-scope task, the assembly adapting to `ModelJob`/`ModelQueue` carrying `Scope` (`plan-marshall-mcp`).

## Claim Labels

- OBSERVED: `own` excludes a `kit-item` item of any role, `KIT_ITEM` is given only to a `ZERO_TOOL` role — `pm-core/src/main/java/de/planmarshall/core/role/qualification/RoleTopics.java:66,91,151`.
  - verdict: corroborated | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: RoleTopics.java:66,72-74,91,151
- OBSERVED: `MachineQualification` names the fields `skip_roles` and `skip_decisions` — `pm-workflow/src/main/java/de/planmarshall/workflow/model/MachineQualification.java:73-74`.
  - verdict: corroborated | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: MachineQualification.java:73-74
- HYPOTHESIS: no type check of those two fields, unknown top-level members ignored, bounds hand-copied without a parity test — confirm in `MachineQualification.java` (verify before you build on it).
  - verdict: unverifiable | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: hypothesis; the reading confirms: MachineQualification.java:131-169, :144-157, bounds :61-62, :186-190
- OBSERVED (re-grounded 2026-12-24 at `6cb93821a`; the first wording placed the file under `pm-core`, refuted): the three exception records are `ModelJob`, `ModelQueue$Close` and `ModelQueue$Enqueue` in `pm-workflow/src/test/resources/generated-builder-refusal-exceptions.txt:32-34` (PLAN-KIT-04, `14a8ae728`); `pm-core`'s file holds none of them. `GeneratedBuilderContractTest` of `pm-workflow` (`pm-workflow/src/test/java/de/planmarshall/workflow/testing/GeneratedBuilderContractTest.java`) builds its placeholders by reflection and consults no generator, so a generator in `CoreGenerators` alone removes no record: the contract test must build a `Scope` its constructor accepts (deliverable 4, re-worded).
  - verdict: contradicted | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: yes | evidence: the three records are in pm-workflow/src/test/resources/generated-builder-refusal-exceptions.txt:32-34, not in pm-core's file; claim and deliverable 4 reworded
- OBSERVED (re-grounded 2026-12-24, by reading): this repository has no loader for own corpus items, only `ImportedItemCodec` (imported items) and `CorpusValidator`; deliverable 1's "refuse at corpus load" is built where own items are read today — name the class in the ADR.
  - verdict: corroborated | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: leaf reading: only ImportedItemCodec and CorpusValidator exist
- HYPOTHESIS: a generator for `Scope` is placed in `de.planmarshall.core.testing.generators` registered by `CoreGenerators` (ADR 012 of the repository).
  - verdict: unverifiable | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: hypothesis; no Scope generator exists there yet
- OBSERVED: a `kit-item` item of the role `worker` would be graded as `generic` for every role that is not `zero_tool`, while `pm-corpus/README.adoc:63` says "graded nowhere" — `RoleTopics.java:69,95-97,150` at `2ea5f79de` (landing of PLAN-KIT-19, F2). No such item exists, and `CorpusValidationTest` fails on one.
  - verdict: corroborated | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: RoleTopics.java:69,95-97,150; pm-corpus/README.adoc:63; CorpusValidationTest.java:325-329
- OBSERVED: `ImportedItem.Target.answer` is a `String`, while the six items of `corpus/kit-labelling/` hold an object there, the only ones of the corpus — `ImportedItem.java:144` at `2ea5f79de` (F7). This repository has no loader for own items: say in the landing whether the load rule of deliverable 1 meets them, and register a needed change of the loader as owed outside.
  - verdict: corroborated | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: core/role/corpus/ImportedItem.java:144; corpus/kit-labelling/*.json:160

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/qualification/RoleTopics.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/model/MachineQualification.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/model/MachineQualificationTest.java`, `pm-workflow/src/test/java/de/planmarshall/workflow/model/ModelCallerTest.java`
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/EnvelopePackerTest.java`, `pm-core/src/test/java/de/planmarshall/core/role/qualification/`, `pm-core/src/test/java/de/planmarshall/core/testing/generators/` and the exceptions file
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/kits.adoc`, `pm-corpus/README.adoc` [append]
- OBSERVED: `pm-workflow/src/test/resources/generated-builder-refusal-exceptions.txt`, `pm-workflow/src/test/java/de/planmarshall/workflow/testing/GeneratedBuilderContractTest.java` (deliverable 4)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/role/corpus/` (deliverable 1, if the refusal is built in `CorpusValidator`)
- HYPOTHESIS: `pm-core/doc/adr/core-role/`, `pm-workflow/doc/adr/workflow-model/` (the ADRs of deliverable 1), `pm-core/doc/developer/core-role.adoc`, `pm-workflow/doc/developer/workflow-model.adoc` [append]
- HYPOTHESIS: `doc/specification/model-work/01-roles-and-configuration.adoc` [append] (deliverable 1: the rule is recorded in the specification)

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: PLAN-KIT-16 (`EnvelopePacker` tests)
- Adjacent to: PLAN-KIT-19 supplies the items the topic rule grades.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-17-kit-model-work-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.