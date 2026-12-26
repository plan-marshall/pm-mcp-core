# PLAN-KIT-16: Task tools[], plan kit, adopt and delivery rules

epic: pm-mcp-core-kit
workstream: WS-06

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Give the selection a place to live: a `tools` field on the task record that the envelope allocator reads (PM-WATCH-DISP-90), the plan instance's bound set and plan kit with digests, the reach of a kit change into a running plan only through `config_drift` and `adopt`, and the delivery rules of `kits/05-delivery.adoc` as far as they are decidable here. Since 2026-12-25 (operator) it also stores the labels of a deliverable and the reasons of a task's kit (deliverable 5), and since 2026-12-26 (operator) it builds the read that sets a registered skill to `refused` (deliverable 6).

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
5. The labels of a deliverable and the reasons of a task's kit are stored (gap F6 of `landings/PLAN-KIT-13.md`, operator 2026-12-25): (a) the outline store holds per deliverable the labels with their sources and the ecosystems left out (`DeliverableLabels` of `core.kit`), as `phase-workflows/02-planning-lanes-phases-3-4.adoc`, Deliverable Labels, says; they are server-owned, so they stand where the role's submission cannot set them (verify first: `outline.schema.json` holds server-owned members beside the record `outline-record-v1.schema.json`; decide the place and record it in an ADR); (b) the task record carries `kit_reasons`, per item the labels that matched with their trace (`LabelMatch`), which `store-schemas/06-task-and-references.adoc:18` already names beside `skills[]` and `tools[]`; (c) correct the row of `doc/plans/owed-outside.adoc:84-88`: the records are here, only the calls of Phase 3 and Phase 4 are owed to `plan-marshall-mcp`.
   - Done when: tests seen failing first: a round trip of the labels with every kind of source and of `kit_reasons` with a trace; a record without either reads as empty; a submission of the role `outline` that names a label of the server is refused; the schema pins and the parity tests hold; the owed row names the calls alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. A registered skill becomes `refused` on the read that refuses it (operator 2026-12-26; findings `pm-mcp-core-closure-002` and `doc-review-2026-12-25-001`, `doc/specification/kits/01-items-and-registry.adoc:62,68`, `store-schemas/12-machine-stores.adoc:143`): `KitRegistryStore.changeStatus` can write the state, no production code does. Build the read of a registered skill in `runtime.kit`: it compares the files in the machine skill directory with the recorded digests and applies the level 1 rules of the running release, answers the skill or the refusal with its reason, and on a refusal writes the status under `locks/kit.lock`. Verify first which checks of the skill rule checker are in this repository (`KitLevelOne`); the rest is owed outside, and so is the caller that serves `skill://pm/ext/`. Settle in an ADR: a read whose write meets another revision or a held lock still refuses the skill; an unreadable directory against a changed file; an item that replaces a shipped one, which `changeStatus` refuses with `replacement_invalid`. A refused item is in no bound set and in no task kit until `kit update` replaced it, and a plan that had bound it sees it as drift (deliverable 3).
   - Done when: tests seen failing first: a changed, a missing and an added file, and content the level 1 rules refuse, each refuse the read and leave the entry `refused` with the reason; the matched control, an unchanged skill, is answered and the registry's revision stays; a concurrent change of the registry leaves the other writer's entry and the read still refuses; a second read of a refused item writes nothing; `kit update` makes it `active` again; the owed row names the caller.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (`workflow-envelope`, `workflow-plan` guides and one ADR per decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- The closure plan PLAN-CL-38, which this plan waited for, landed as #1141 (`a552a5aea`): re-read the files it changed on `origin/main`.
- Owed outside: the producer calling selection in Phase 4 and the task-record write (`plan-marshall-mcp`); the `kit explain` screens (`pm-mcp-clients`).

## Claim Labels

- OBSERVED: the allocator passes an empty tool set — `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeAllocator.java:262`; the watch — `doc/implementation-watch/model-work.adoc:303-317`.
  - verdict: corroborated | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: EnvelopeAllocator.java:262; model-work.adoc:303-317
- OBSERVED: `PlanTaskRecord` has `skills` and no `tools` — `pm-core/src/main/java/de/planmarshall/core/store/PlanTaskRecord.java:69-75` (`skills` at `:72`; #1223 added the optional `declared_paths`, a pattern for deliverable 1).
  - verdict: corroborated | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: PlanTaskRecord.java:69-75, skills at :72 (moved by #1223)
- OBSERVED: delivery rules — `doc/specification/kits/05-delivery.adoc:15-18`.
  - verdict: corroborated | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: kits/05:15-18
- HYPOTHESIS: the plan instance record is in `pm-workflow/src/main/java/de/planmarshall/workflow/plan/` (`PlanInstance`, `PlanInstanceHeader`) and `config_drift`/`adopt` exist there; confirm (verify before you build on it).
  - verdict: corroborated | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: by reading, for configuration drift only: plan-instance-header.schema.json:19, CompositionEvent.java:49, InstanceComposition.java:79; no kit set
- HYPOTHESIS: no offer path with `provides` or `tools[]` exists in `pm-runtime/.../worker/` — not shown by reading.
  - verdict: unverifiable | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: hypothesis; offer code exists (ItemTaskOffers, ChatWorkerBinding), none with provides or tools[]
- Verify-first clause: deliverable 4 settles its own scope; deliverables 2 and 3 settle where `adopt` lives.
  - verdict: unverifiable | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: an instruction
- OBSERVED (landing of PLAN-KIT-13, #1241, `71bbc472e`): the types deliverables 1 and 2 store exist in `pm-core`, `de.planmarshall.core.kit`: `TaskKitResolver.dryRun` returns a `PlanKit` with the kits, `items` (the union with each item's digest and tools) and the findings; `SelectedTool.id` is the upstream tool name; `BoundSet` is the set the plan bound. Nothing of the engine calls them. `doc/plans/owed-outside.adoc:84-88` books the recording as owed to `plan-marshall-mcp`, although the records are here: `OutlineRecord.Deliverable` (`pm-core/src/main/java/de/planmarshall/core/store/OutlineRecord.java:270-273`) has no labels and `PlanTaskRecord` (`:69-75`) no `tools` and no explanation. Deliverable 5 (operator, 2026-12-25) stores the labels and the explanation and corrects that row.
  - verdict: corroborated | checked_at: 71bbc472e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: TaskKitResolver.java:90-116, OutlineRecord.java:270-273, PlanTaskRecord.java:69-75, owed-outside.adoc:84-88 re-read
- OBSERVED: `TaskProtocol$NextAnswerKey` stands in `pm-workflow/src/test/resources/generated-builder-null-placeholders.txt:12` with the reason "scope has no placeholder", which is false since PLAN-KIT-17 (#1255) gave `QueueTaskRecord.Scope` a placeholder (F2 of `landings/PLAN-KIT-17.md`). Delete the entry when the file is touched; no deliverable needs it.
  - verdict: corroborated | checked_at: 4ad005890 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: generated-builder-null-placeholders.txt:12; TaskProtocol.java:113; GeneratedBuilderContractTest.java:569

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PlanTaskRecord.java`, `pm-core/src/main/resources/de/planmarshall/core/store/task-record.schema.json`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeAllocator.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PlanTaskCodec.java` (deliverable 1: the codec carries the set; it writes `skills` at line 179)
- HYPOTHESIS: `pm-workflow/src/main/resources/de/planmarshall/workflow/plan/plan-instance-header.schema.json` (deliverable 2, if the bound set lives in the header)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/` (instance record, drift/adopt), tests under `pm-workflow/src/test/` and `pm-core/src/test/`
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-envelope.adoc`, `pm-workflow/doc/developer/workflow-plan.adoc`, ADRs
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/model-work.adoc`, `doc/implementation-watch/kits.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/OutlineStore.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/OutlineStoreFile.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/outline.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/OutlineStoreFileTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/PlanTaskRecordTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-core/doc/developer/core-store.adoc` [append]
- OBSERVED: `doc/specification/store-schemas/06-task-and-references.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/doc/adr/runtime-kit/`
- OBSERVED: `pm-runtime/doc/developer/runtime-kit.adoc` [append]
- OBSERVED: `doc/log-messages/pm-runtime.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-13
- Overlaps with: PLAN-KIT-17 (`EnvelopePacker` tests)
- Adjacent to: `EnvelopePacker.java` is read only.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-16-kit-task-delivery-and-plan-kit.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.
