# PLAN-KIT-16: Task tools[], plan kit, adopt and delivery rules

epic: pm-mcp-core-kit
workstream: WS-06

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Give the selection a place to live: a `tools` field on the task record that the envelope allocator reads (PM-WATCH-DISP-90), the plan instance's bound set and plan kit with digests, the reach of a kit change into a running plan only through `config_drift` and `adopt`, and the delivery rules of `kits/05-delivery.adoc` as far as they are decidable here. Since 2026-12-25 (operator) it also stores the labels of a deliverable and the reasons of a task's kit (deliverable 5). Since 2026-12-27 (operator) it carries the leftovers of PLAN-KIT-12 (deliverable 6) and two gaps of the intake's screening (deliverable 7). The read that sets a registered skill to `refused` moved to PLAN-KIT-20 (operator, 2026-12-29).

## Deliverables

1. `tools` on the plan task record: `task-record.schema.json` changes in place (R13), `PlanTaskRecord` and its codec carry the set, and `EnvelopeAllocator.summary` passes it into `PlannedTaskSummary` instead of `Set.of()`. `declared_paths` of `PlanTaskCodec` is the pattern of an optional member. The pin of the schema in `pm-core`'s `ConfigFileKindPinTest` is a changed one already: it needs a new ADR that names the new digest, and no line of `schema-first-digests.txt` changes. Correct `PM-WATCH-DISP-90`.
   - Done when: failing at `2e4b02acc`: a task with two tools packs apart from a task with none and from one with others; a record without `tools` reads as empty; `EnvelopePackerTest` stays green (the existing cases hold at `2e4b02acc`; `EnvelopePacker.java` is unchanged since, read 2026-12-28 at `92e3b0558`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. Plan instance records: the bound set at the plan's start (the epic's selection, or the project's whitelist for a plan without an epic) with the items' digests, and the plan's kit (the union of the task kits with digests) once Phase 4 derived the tasks. The sources exist since PLAN-KIT-12: for an epic `EpicSelectionStore.Selection.level(project, offer)`, where no file means the project's level (ADR `runtime-kit/019`), for a project `ProjectKitStore` with `KitLevelOperations` and `KitRegistry.offerTo`. `pm-workflow` may not use `pm-runtime`, so the bound set enters as a value of `core.kit` with the composition; `PlanKit.Item` is a stored shape with id, digest and tools. The specification puts the kit into the instance's header (`workflow-dsl/09-plan-instance.adoc:26`), so `plan-instance-header.schema.json` changes in place (R13): its pin in the `ConfigFileKindPinTest` of `pm-workflow` becomes a changed one with a new ADR in `pm-workflow/doc/adr/workflow-plan/`.
   - Done when: failing at `2e4b02acc`: round trip and a plan without a kit reads as the start set only.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. Kit change reaches a running plan only through `config_drift` and `adopt`: a changed digest or switched-off item of the bound set is reported as drift; nothing changes the recorded set but `adopt`. Drift is a pure comparison of the recorded set with the level as it stands, adopted through `CompositionEvent.CONFIG_ADOPTED`; the row of PLAN-KIT-12 in `owed-outside.adoc:102-106` names this plan for it.
   - Done when: failing at `2e4b02acc`: a changed level leaves the plan's record unchanged; drift is reported; adopt replaces it; an item of the bound set that is `refused` in the registry (set in the test through `KitRegistryStore.changeStatus`) is reported as drift.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. Delivery rules as pure decisions: a warm worker whose generation received an item with the same `provides` but another item does not take the offer; a task's `tools[]` must be a subset of the generation's launch set; upstream tools recorded per generation. Read 2026-12-27: no offer path of this repository knows `provides` or `tools[]`, so each rule is a pure function (the precedent is `WarmServing`), and the call and the record per generation are owed outside; `runtime.worker` is not changed, because no rule needs a change there (PLAN-KIT-14, which held the package, has landed as #1306).
   - Done when: failing at `2e4b02acc`: fixtures for each rule, with a matched control; an owed-outside entry that names the caller of each.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. The labels of a deliverable and the reasons of a task's kit are stored (gap F6 of `landings/PLAN-KIT-13.md`, operator 2026-12-25): (a) the outline store holds per deliverable the labels with their sources and the ecosystems left out (`DeliverableLabels` of `core.kit`), as `phase-workflows/02-planning-lanes-phases-3-4.adoc`, Deliverable Labels, says; they are server-owned, so they stand where the role's submission cannot set them (`outline.schema.json`, which holds the server-owned `deliverable_status` beside the role's record `outline-record-v1.schema.json`; an ADR records it, its pin becomes a changed one, and it says what `OutlineStore.accept` does with the labels at a new revision, proposed: compute them again); (b) the task record carries `kit_reasons`, per item the labels that matched with their trace (`LabelMatch`), which `store-schemas/06-task-and-references.adoc:18` already names beside `skills[]` and `tools[]`; (c) correct the row of `doc/plans/owed-outside.adoc:114-118` (the callers of the deliverable labels and the task's kit): the records are here, only the calls of Phase 3 and Phase 4 are owed to `plan-marshall-mcp`.
   - Done when: tests seen failing first: a round trip of the labels with every kind of source and of `kit_reasons` with a trace; a record without either reads as empty; a submission of the role `outline` that names a derived label, an ecosystem, an activity or a source is refused, while a concern or an introduced technology, which `phase-workflows/02:203` lets the role add, is accepted; the schema pins and the parity tests hold; the owed row names the calls alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. Leftovers of PLAN-KIT-12 in the kit's levels (F1 to F5 of `landings/PLAN-KIT-12.md`, operator 2026-12-27): (a) OPERATOR DECISION 2026-12-27: a skill the project itself brought stays in effect in an epic that holds it when the project denies it, as ADR `runtime-kit/019` and `KitOffer.forEpic` have it; correct the sentence of `kits/04-levels-and-selection.adoc:51` that says the opposite and the Javadoc of `EpicSelectionStore.java:42-43`. (b) One link in a checkout must not make the listing of all its skills fail: `CheckoutSkills.present` (`:199-210`) rethrows an access refused behind a link that leads out of the checkout and a target name that is too long, and two links that lead through each other (`a -> b/x`, `b -> a/y`) are not seen as a circle; such an entry is left out and named in the listing, while a directory of the checkout itself that cannot be read still fails it. (c) An invalid `kit` member of `local-config.json` is repaired by the store's write, as `MachineConfigurationStore` does for `ecosystems` (ADR `runtime-config/014`): `ProjectKitCodec.read` refuses it first, so `allow` and `deny` are blocked until a hand edit. (The schema list of `domain-extensions/06-configuration.adoc`, once (d) here, was corrected by #1335.)
   - Done when: tests seen failing first: a checkout with a link to a directory outside that may not be entered, one with a target name over 255 characters and one with two links through each other each list the other skills and name the entry; the matched control, an unreadable skill directory of the checkout itself, fails the listing; a `kit` with an overlap is repaired by a write at the document's revision with every other member unchanged; the matched controls, another invalid member and an outdated revision, are refused and the file is unchanged. The specification, the ADR and the Javadoc say the same about the skill of a project.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
7. Two gaps of the intake's screening (OPERATOR DECISIONS 2026-12-27; finding `pm-mcp-core-closure-003` and L1-1 of `landings/PLAN-KIT-11.md`): (a) level 1 runs stages 1 to 3 in refusing mode over the texts inside a tool's input schema, output schema and annotations as well, not over its name and description alone. `KitLevelOne.checkTools` (`:220-243`) checks them for their length only, while `job-runtime/03-parsers-and-gates.adoc:299` promises the stages for schemas; `kits/02-intake.adoc:21` and `runtime-kit.adoc` say bounds and are corrected. Exempt are the technical values, which no model reads as prose (`$schema`, `$id`, `$ref`, `pattern` and the like): an ADR gives the closed list and says what holds for `enum`, `const`, `default` and `examples` and for a description of several lines, checked against real server schemas, so that legitimate servers are not refused in numbers. (b) the verdict cache is keyed by the text and the declared purpose of the item (its id and description) together: `KitVerdictCache` (`:62,77`) keys by the text's digest alone, although `model-work/07-untrusted-text-screening.adoc:96-97` judges a text against that purpose. Correct the two sentences that key by the text alone (`kits/02-intake.adoc:29`, `model-work/07-untrusted-text-screening.adoc:98`), `runtime-kit.adoc:95,323-324`, ADR `runtime-kit/014` and the Javadoc of `KitVerdictCache`. No verdict is stored under the old key: the cache is in memory and ends with its instance (`KitVerdictCache.java:34`). For a server the description is its id, so its purpose is the id alone.
   - Done when: tests seen failing first: a tool with a refused character or instruction shape in the `description` of a nested schema property, in the output schema and in an annotation is refused with the tool's name and the place; the matched controls, the same text without it and a schema with `$schema`, `$ref` and `pattern`, pass; the same text in an item of another purpose is screened again, and the matched control, the same text and purpose, uses the stored verdict. The three specification places say the same.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (`workflow-envelope`, `workflow-plan` guides and one ADR per decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- The closure plan PLAN-CL-38, which this plan waited for, landed as #1141 (`a552a5aea`): re-read the files it changed on `origin/main`.
- Owed outside: the producer calling selection in Phase 4 and the task-record write (`plan-marshall-mcp`); the `kit explain` screens (`pm-mcp-clients`).

## Claim Labels

- OBSERVED: the allocator passes an empty tool set — `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeAllocator.java:272`; the watch — `doc/implementation-watch/model-work.adoc:294-307`.
  - verdict: corroborated | checked_at: 880d70013 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: EnvelopeAllocator.java:272 Set.of(); model-work.adoc:294-307 (moved)
- OBSERVED: `PlanTaskRecord` has `skills` and no `tools` — `pm-core/src/main/java/de/planmarshall/core/store/PlanTaskRecord.java:74-81` (`skills` at `:78`; #1223 added the optional `declared_paths`, a pattern for deliverable 1).
  - verdict: corroborated | checked_at: 880d70013 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: PlanTaskRecord.java:74-81 unchanged, skills :78, no tools
- OBSERVED: delivery rules — `doc/specification/kits/05-delivery.adoc:17-20`.
  - verdict: corroborated | checked_at: 880d70013 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: kits/05-delivery.adoc:17-20 unchanged
- OBSERVED (by reading, 2026-12-27): the plan instance record is in `pm-workflow/src/main/java/de/planmarshall/workflow/plan/`, and `config_drift` and `adopt` exist there for the configuration alone (`plan-instance-header.schema.json:19`, `CompositionEvent.java:49`, since PLAN-SE-02 in the package `workflow.engine`, `InstanceComposition.java`, still in `workflow.plan`); no kit set exists, and raising `config_drift` is the assembly's.
  - verdict: corroborated | checked_at: 880d70013 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: plan-instance-header.schema.json:19; CompositionEvent.java:49; InstanceComposition.java:115 (was :111); no kit member
- OBSERVED (by search of `runtime.worker` and `runtime.launch`, 2026-12-27): no offer path with `provides` or `tools[]` exists; `SupervisorCalls.answerTo` offers whatever task the transport names, and `WorkerGeneration` has no launch tool set.
  - verdict: corroborated | checked_at: 880d70013 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: SupervisorCalls.java:196; WorkerGeneration.java:59-63 has no tool set; no provides in runtime.worker or runtime.launch
- Verify-first clause: deliverables 2 and 3 settle where `adopt` lives.
  - verdict: unverifiable | checked_at: 880d70013 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: an instruction
- OBSERVED (landing of PLAN-KIT-13, #1241, `71bbc472e`): the types deliverables 1 and 2 store exist in `pm-core`, `de.planmarshall.core.kit`: `TaskKitResolver.dryRun` returns a `PlanKit` with the kits, `items` (the union with each item's digest and tools) and the findings; `SelectedTool.id` is the upstream tool name; `BoundSet` is the set the plan bound. Nothing of the engine calls them. `doc/plans/owed-outside.adoc:114-118` books the recording as owed to `plan-marshall-mcp`, although the records are here: `OutlineRecord.Deliverable` (`pm-core/src/main/java/de/planmarshall/core/store/OutlineRecord.java:270-273`) has no labels and `PlanTaskRecord` (`:74-81`) no `tools` and no explanation. Deliverable 5 (operator, 2026-12-25) stores the labels and the explanation and corrects that row.
  - verdict: corroborated | checked_at: 880d70013 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: core.kit has no caller outside it; OutlineRecord.java:270-273 no labels; owed-outside.adoc:114-118 unmoved
- OBSERVED: `TaskProtocol$NextAnswerKey` stands in `pm-workflow/src/test/resources/generated-builder-null-placeholders.txt:13` with the reason "scope has no placeholder", which is false since PLAN-KIT-17 (#1255) gave `QueueTaskRecord.Scope` a placeholder (F2 of `landings/PLAN-KIT-17.md`). Delete the entry when the file is touched; no deliverable needs it.
  - verdict: corroborated | checked_at: 880d70013 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: generated-builder-null-placeholders.txt:13; GeneratedBuilderContractTest.java:569-570 supplies the Scope

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PlanTaskRecord.java`, `pm-core/src/main/resources/de/planmarshall/core/store/task-record.schema.json`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopeAllocator.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PlanTaskCodec.java` (deliverable 1: the codec carries the set; it writes `skills` at line 180)
- HYPOTHESIS: `pm-workflow/src/main/resources/de/planmarshall/workflow/plan/plan-instance-header.schema.json` (deliverable 2)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/` (instance record, drift/adopt), with its tests in `pm-workflow/src/test/java/de/planmarshall/workflow/plan/`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/`
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/diagram/` (deliverable 2: fixtures that build a `PlanInstanceHeader`)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/kit/`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/OutlineRecordTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/OutlineRecordBuilderContractTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/OutlineStoreBuilderContractTest.java` (deliverable 5)
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-plan/`, `pm-workflow/doc/adr/workflow-envelope/`
- HYPOTHESIS: `pm-workflow/doc/developer/workflow-envelope.adoc`, `pm-workflow/doc/developer/workflow-plan.adoc`
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/model-work.adoc`, `doc/implementation-watch/kits.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/OutlineStore.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/OutlineStoreFile.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/OutlineCodec.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/OutlineSchemaParityTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/OutlineFixtures.java`
- OBSERVED: `pm-core/doc/adr/core-store/`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/InstanceHeaderReader.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/ast/InstanceInputs.java`
- HYPOTHESIS: `doc/specification/store-schemas/14-plan-instance-waivers-questions.adoc`, `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc` [append]
- OBSERVED: `pm-workflow/src/test/resources/generated-builder-null-placeholders.txt`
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
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ProjectKitStore.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ProjectKitCodec.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ProjectKitStoreTest.java`
- OBSERVED: `doc/specification/kits/04-levels-and-selection.adoc`
- OBSERVED: `doc/specification/kits/02-intake.adoc`
- OBSERVED: `doc/specification/job-runtime/03-parsers-and-gates.adoc` [append]
- OBSERVED: `doc/specification/model-work/07-untrusted-text-screening.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/kit/` (deliverable 2: `PlanKit.Item` as a stored shape and the bound set as a value; deliverable 4: the pure rules)
- HYPOTHESIS: `pm-core/doc/adr/core-kit/`, `pm-core/doc/developer/core-kit.adoc` [append] (if the code of deliverable 4 or 5 lands there)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/OutlineRecord.java`, `pm-core/src/main/resources/de/planmarshall/core/store/outline-record-v1.schema.json` (deliverable 5: the concern or introduced technology the role may add has no member in its submission; the schema is pinned in `ConfigFileKindPinTest`)
- HYPOTHESIS: `pm-workflow/src/main/resources/de/planmarshall/workflow/plan/` (deliverable 2, if the bound set gets a schema of its own)
- HYPOTHESIS: `doc/LogMessages.adoc` [append] (a new record of deliverable 6)

## Dependencies and Sequencing

- Depends on: PLAN-KIT-13
- Overlaps with (read 2026-12-29): PLAN-KIT-20 of this epic works in the same package `runtime.kit`: the two run one after the other, in either order. PLAN-SE-02 of `pm-mcp-core-shared-engine` has landed (#1354, #1361): `CompositionEvent` and `InstancePosition` are in `workflow.engine`, `EngineImportsTest` refuses an import of `workflow.plan` there, and what the engine asks of a composition stands behind its port `VersionComposition`. PLAN-SE-06 of the same epic (staged) reworks `pm-workflow`: this plan lands before it or starts after it; deliverable 2 is the one that meets it. PLAN-CL-120 of `pm-mcp-core-closure` has landed (#1351, #1359, #1365); PLAN-CL-119 runs and shares `ConfigFileKindPinTest.java` of `pm-core` and `core-store.adoc` (deliverables 1 and 5). PLAN-CL-117 (#1332), PLAN-CL-118 (#1334) and PLAN-KIT-15 (#1323) have landed.
- Adjacent to: `EnvelopePacker.java` is read only.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-16-kit-task-delivery-and-plan-kit.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.
