# PLAN-KIT-04: Qualification at the kit's intake and the envelope that closes on `tools[]`

epic: pm-mcp-core-kit
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off.
> Lives at `plans/PLAN-KIT-04-kit-model-work.md` and is queued as one row file, `queue/PLAN-KIT-04.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT: the emitted command is a one-line pointer and carries no brief.

## Objective

Four rules of the model work the kit's intake and delivery lean on, in the engine: the model caller skips *Qualify* for
the role `kit-labeller`; a task in the machine scope, where no project exists, looks its qualification record up in the
set of the artifact alone and reads the levels from `machine-config.json` `project_defaults.qualification` else the
compiled defaults; the screener of a kit item has the corpus topic `kit-item` beside `own`; and plan tasks share an
envelope only when they carry the same `tools[]`. This is items 15 (D5) and 19 (R4-5) of the message
`pm-mcp-core-closure-001`. The `role_unqualified` route at `kit-intake.screen` is unit text (item 18, owed outside).

## Deliverables

1. **The role `kit-labeller` is exempt from qualification (tests first, R10).**
   - Done when: (a) `ModelCaller` takes a task of the role `kit-labeller` without the *Qualify* step, as it takes `judge` and `steward` (`model-work/01-roles-and-configuration.adoc#model-caller`, step *Qualify*; `07-untrusted-text-screening.adoc#kit-labeller`), through a named constant of the role in `RoleCatalog` and not a string literal at the call site; (b) matched controls: a role that is none of the three is still qualified (a test per rule that `skipsQualification` of `screener` and of a custom role is `false`), and the `kit-labeller` is not given the steward's resolver (`resolver(String)` keeps choosing the steward's only for `steward`); (c) the exemption is a statement about the model caller only: a record for `kit-labeller` is not made unnecessary for grading, and the corpus items of the role grade it as a measurement (`07-untrusted-text-screening.adoc#kit-labeller`), which a test over `RoleTopics` shows is unchanged for a `zero_tool` role with items of its own. The shipped artifact `roles/kit-labeller.json` is content of the assembly and owed there (R24).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **Qualification in the machine scope: the set of the artifact alone, the machine's levels (tests first, R10).**
   - Done when: (a) a task whose scope names no project — the screener of a kit intake started from the machine's settings (`model-work/01-roles-and-configuration.adoc#qualification-records`, *In the machine scope*) — looks its record up in the set of the role's artifact alone, never in a project set, and reads `qualification.agreement_level` and `qualification.allowed_gap` from `machine-config.json` `project_defaults.qualification` and otherwise the compiled defaults (`80` and `5`); a task with a project keeps the project's levels and its project-set-first lookup, unchanged (matched control: `RecordedQualificationTest` passes unchanged at the head); (b) the scope is decided by the task's own scope and not by a flag the caller passes: how a task's scope reads "no project" is settled at the verify-first and the deliverable names the type; (c) the field and edge set of what `QualificationLookup` returns is pinned for the machine scope — a record in the project set of some project is not seen, a record in the artifact's set is seen, a machine `project_defaults.qualification` with only one of the two keys falls back per key to the compiled default for the other, an absent `machine-config.json` falls back to both compiled defaults, and an unreadable one is a refusal and never a silent default (ADR-019) — each pinned by a test; (d) a machine-scope task whose role is unqualified closes with `role_unqualified` and takes the conservative fallback exactly as a project task does, so `kit-intake.screen` can route it (the unit text is owed outside).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The corpus topic `kit-item` of the screener (tests first, R10, R13).**
   - Done when: (a) `Topic` gains the third member with the wire name `kit-item` and `RoleTopics` gives the topic to a `zero_tool` role whose corpus items name the prompt `kit-item`, beside `own` (`01-roles-and-configuration.adoc#qualification-topics`: "the screener's record holds beside `own` and must meet like every topic of a role"); a role without such items does not get it, and a role with only `kit-item` items and none of its own is still not qualifiable on `kit-item` alone (the `own` topic stays required; a test pins that); (b) the qualification record schema and codec carry the topic: a record with a `kit-item` result is read and written (`format_version` stays 1, R13, a change in place and no reader of an older form), a topic name outside the three is still refused (matched control), and the `QualificationCheck` requires a result for `kit-item` whenever the role's topics hold it and judges it by the same level, margin and constant baseline as every topic; (c) how an item is known to name the prompt `kit-item` is the corpus item's own field and is read at the verify-first; the plan changes no item and no corpus loader beyond reading that field, and the screener's server-fixed prompt `kit-item` and the items themselves are content of the assembly (owed outside, R24).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **An envelope closes on a different `tools[]` (tests first, R10).**
   - Done when: (a) `EnvelopePacker.PlannedTaskSummary` carries `tools` (a set of tool names, copied and unmodifiable like `skillUris`) and the packer closes the open envelope when the next task carries another `tools` set, besides another module, another role or the budget, and a sealed `PackedEnvelope` carries the set its tasks share (`model-work/06-envelopes-questions-deadlines.adoc` item 5, *Envelope Sharing*; `kits/05-delivery.adoc#kit-delivery`: "an envelope packs only tasks with the same `tools[]`"); (b) the below-minimum merge (`MIN_JOB_TOKENS`) merges only adjacent envelopes of the same module, the same role and the same `tools`, and an envelope with no such neighbour stays alone and reports `belowMinimum()` as before; (c) the consumer-visible edge set is pinned by one test each: two tasks with equal sets in a different order share an envelope (the comparison is set equality), an empty set equals an empty set, an empty set differs from a non-empty one, a task whose own cost exceeds the budget still sits alone, the input order and the dependency order are kept, and the ids are `envelope-1`, `envelope-2`, … as before; (d) matched control: every existing `EnvelopePackerTest` case passes at the head with `tools` empty. Nothing in either epic yet supplies a task's `tools[]` (PLAN-CL-46's task record carries none and the kit's per-task selection is not built), so the rule has no production caller until that source exists; the landing and the watch say so and the plan adds no caller.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope and owed (R24): the default units, the call states `project.kit`, `setup.checkout-skills`, `start-epic.kit` and `settings.kit-intake`, the `kit-intake.screen` route of `role_unqualified` to `suspicious`, the role artifact `kit-labeller`, the server-fixed prompt `kit-item` and the corpus items of the topic, and `StateCatalogueDriftTest` are content of `pm-mcp-server` in plan-marshall-mcp (item 18; `PM-WATCH-TOOL-28`). No engine work was found for item 18 in this repository.
- The source of a task's `tools[]` is not built by this plan; deliverable 4 adds the packer's rule only, and says in the landing that its input is empty until the task record carries the field. The decision that item 19 stays in this epic and does not travel to PLAN-CL-46 is the orchestrator's (confidence 85, logged 2026-12-16); PLAN-CL-46 declares `EnvelopePacker.java` too, one shared file, and whichever of the two lands second re-reads the other's `PlannedTaskSummary` at its verify-first.
- Documentation (R11): the developer guides `core-role.adoc` and `workflow-envelope.adoc` and one ADR per design decision (the machine-scope lookup, the third topic), the next free numbers at outline time and renumbered against `origin/main` before finalize. Log records (R12): none expected.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double; every assertion carries a message of 20 to 60 characters; test data come from `cui-test-generator`, a literal only where it is the contract (a wire name, a spec sentence).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` runs and per-module `pm-core` and `pm-workflow` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am`.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `skipsQualification` exempts `judge` and `steward` only — read at `pm-workflow/src/main/java/de/planmarshall/workflow/model/ModelCaller.java:120-122` at `186abed6b`
  - verdict: corroborated | checked_at: 14a8ae7283958361e22d6d0eb1bb6777cc368b1d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ModelCaller.java:120-122 at e3ce8f650 exempted judge and steward only (leaf read, orchestrator re-read the merged skipsQualification at :134-136)
- OBSERVED: `RecordedQualification` reads the project's settings and looks in the project set first, and has no machine-scope form — read at `pm-workflow/src/main/java/de/planmarshall/workflow/model/RecordedQualification.java` (class Javadoc and `qualifiedForm`) at `186abed6b`
  - verdict: corroborated | checked_at: 14a8ae7283958361e22d6d0eb1bb6777cc368b1d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: RecordedQualification.java:81,93 at the merge: project settings, project set first, no machine-scope form; the class is unchanged by the diff
- OBSERVED: `Topic` has two members, `own` and `generic` — read at `pm-core/src/main/java/de/planmarshall/core/role/qualification/Topic.java` at `186abed6b`
  - verdict: corroborated | checked_at: 14a8ae7283958361e22d6d0eb1bb6777cc368b1d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: Topic.java at e3ce8f650 held OWN and GENERIC only
- OBSERVED: `kit-labeller` and `kit-item` occur nowhere in `pm-*/src/main` — read by a search over `pm-*/src/main` at `186abed6b`
  - verdict: corroborated | checked_at: 14a8ae7283958361e22d6d0eb1bb6777cc368b1d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: git grep at e3ce8f650 over pm-core, pm-workflow, pm-runtime and pm-providers src/main finds neither kit-labeller nor kit-item
- OBSERVED: `EnvelopePacker` closes on another module, another role or the budget, and `PlannedTaskSummary` has no `tools` — read at `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopePacker.java:24-27` and `:72` at `186abed6b`
  - verdict: corroborated | checked_at: 14a8ae7283958361e22d6d0eb1bb6777cc368b1d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: EnvelopePacker.java:24 and canShareEnvelope at the parent closed on module, role, budget; PlannedTaskSummary:72 had no tools
- OBSERVED: `machine-config.schema.json` has a `project_defaults` member that references the `settings` of the local configuration schema — read at `pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json:197-201`
  - verdict: corroborated | checked_at: 14a8ae7283958361e22d6d0eb1bb6777cc368b1d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: machine-config.schema.json:228-232 (not the cited 197-201) holds project_defaults as a $ref to the local-config settings; content holds, the cited lines are wrong
- OBSERVED: PLAN-CL-46's staged surface lists `EnvelopePacker.java` and no `tools` — read in `pm-mcp-core-closure/plans/PLAN-CL-46-task-envelope-execution.md` § Expected Surface
- HYPOTHESIS: a task in the machine scope is a `ModelJob` whose scope carries no project id, which is how the lookup decides — confirm/refute at `pm-workflow/src/main/java/de/planmarshall/workflow/model/ModelJob.java` § its scope members (verify-at-outline)
  - verdict: contradicted | checked_at: 14a8ae7283958361e22d6d0eb1bb6777cc368b1d | by: pm-mcp-core-kit/analyze | rescoped: yes | evidence: ModelJob.java:37 carried a nullable scopeId where null means the workspace scope; the machine scope needed QueueTaskRecord.Scope carried by ModelJob and ModelQueue (ScopeType.MACHINE, ModelCaller.java:126-127); the lane rescoped the plan and the expected surface omitted ModelJob and ModelQueue
- HYPOTHESIS: a corpus item names its prompt in a field of `ImportedItem` that `RoleTopics` can read — confirm/refute at `pm-core/src/main/java/de/planmarshall/core/role/corpus/ImportedItem.java` § its members (verify-at-outline)
  - verdict: corroborated | checked_at: 14a8ae7283958361e22d6d0eb1bb6777cc368b1d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ImportedItem.topic() is the readable field naming the prompt, used at RoleTopics.java:160-161; it is the item's directory, not a separate prompt member
- HYPOTHESIS: the qualification record schema enumerates the topic names, so the new member is a schema change as well as an enum change — confirm/refute at `pm-core/src/main/resources/de/planmarshall/core/role/qualification/qualification-record.schema.json` § the topics member (verify-at-outline)
  - verdict: corroborated | checked_at: 14a8ae7283958361e22d6d0eb1bb6777cc368b1d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: qualification-record.schema.json:86 enumerates the topics in a closed object; kit-item added there beside the enum change
- HYPOTHESIS: `PackedEnvelope` has no consumer outside `pm-workflow/src/main` that a new `tools` component breaks — confirm/refute at `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopePacker.java` § `PackedEnvelope` and a search for its users (verify-at-outline)
  - verdict: corroborated | checked_at: 14a8ae7283958361e22d6d0eb1bb6777cc368b1d | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: EnvelopeAllocator.java:260,274 is the only main consumer of PackedEnvelope and PlannedTaskSummary in this repository; the assembly in another repository was not readable
- Verify-first clause: PLAN-CL-46 may have landed or changed `PlannedTaskSummary` by the emit; re-read both at the head before deliverable 4, and if CL-46 added a `tools` source, deliverable 4 consumes it instead of the empty set.

## Expected Surface

- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/model/ModelCaller.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/model/RecordedQualification.java`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/model/MachineQualification.java` (new, or a form inside `RecordedQualification`; decided at the verify-first)
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/envelope/EnvelopePacker.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/RoleCatalog.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/qualification/Topic.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/qualification/RoleTopics.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/qualification/QualificationCheck.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/role/qualification/QualificationRecordCodec.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/role/qualification/qualification-record.schema.json`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/model/ModelCallerTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/model/RecordedQualificationTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/envelope/EnvelopePackerTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/role/qualification/RoleTopicsTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/role/qualification/QualificationCheckTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/role/qualification/QualificationRecordCodecTest.java`
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/model/MachineQualificationTest.java` (new)
- OBSERVED: `pm-core/doc/developer/core-role.adoc` [append]
- OBSERVED: `pm-workflow/doc/developer/workflow-envelope.adoc` [append]
- HYPOTHESIS: `pm-core/doc/adr/core-role/NNN-the-kit-item-topic.adoc` (new; number at outline, R11)
- HYPOTHESIS: `pm-workflow/doc/adr/workflow-model/NNN-qualification-in-the-machine-scope.adoc` (new; number at outline, R11)
- OBSERVED: `doc/implementation-watch/kits.adoc` [append]
- OBSERVED: `doc/implementation-watch/model-work.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- HYPOTHESIS: `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic (R23): none for the start.
- Overlaps with: PLAN-CL-46 (closure, staged) declares `EnvelopePacker.java` and `workflow-envelope.adoc`; one rewrite and one append, so the weight is one file and no prompt.
- Adjacent to: the grading harness and the corpus loader (`GradingHarness`, `ImportedItem`; read, not changed beyond the one field read), and `pm-mcp-server`'s role artifacts and prompts (content of the assembly).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-04-kit-model-work.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
