# PLAN-KIT-05: The data of the kit's selection: `ecosystems`, the project `kit` and its default

epic: pm-mcp-core-kit
workstream: WS-03

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off.
> Lives at `plans/PLAN-KIT-05-kit-selection-data.md` and is queued as one row file, `queue/PLAN-KIT-05.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT: the emitted command is a one-line pointer and carries no brief.
> Weak merge: deliverable 3 rests on inputs two other plans build; it is licensed to split back at outline.

## Objective

Carry the two stores the kit's levels read and the default that holds while the project has chosen nothing: the
machine's `ecosystems` in `machine-config.json` (always holding `general`), the project's `kit` in `local-config.json`,
and the rule that an absent `kit` means the shipped items whose labels match the project's detected ecosystems and
technologies, never an item from outside the release. This is item 9 (the `ecosystems` half, `PM-WATCH-STORE-68`) and
item 16 (D6) of the message `pm-mcp-core-closure-001`. The `transcribe` half of STORE-68 is PLAN-CL-74 D1 of the closure
epic; the write of `kit` at the project's onboarding is unit text (item 18, owed outside).

## Deliverables

1. **`ecosystems` in the machine configuration: the schema and the codec, always holding `general` (tests first, R10, R13).**
   - Done when: (a) `machine-config.schema.json` (`additionalProperties: false`) gains the member `ecosystems` (an array of ecosystem ids by the id grammar the specification fixes at the verify-first, unique, `general` always present) and `MachineConfigurationCodec` reads and writes it; the value read back always holds `general`, whether the file lists it or not, and a write that omits it stores it (`store-schemas/12-machine-stores.adoc#machine-config`, `#kit-registry`: "`general` is always present"); `format_version` stays 1 and the change replaces it in place (R13); (b) a round-trip test writes `ecosystems` holding `general` and one more through the codec and the schema and reads it back; the guard of `PM-WATCH-STORE-68` for this half holds: `MachineConfigurationSchemaParityTest` shows the schema and the codec carry the same members, and the matched control is a key the section does not name, still refused; (c) an `ecosystems` entry that is no id, a duplicate and a non-array each refuse with their own finding; the empty array is stored as `["general"]` and a file without the member reads as `["general"]` (the consumer-visible value is the same set in both cases, pinned by a test). Holds at `186abed6b` for every other member of the machine configuration (the existing `MachineConfigurationCodecTest` passes unchanged).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **`kit`, the project's whitelist, in the local configuration: the schema and the reader (tests first, R10, R13).**
   - Done when: (a) `local-config.schema.json` gains the member `kit` with the shape of `store-schemas/08-project-configuration-local.adoc#project-kit` — the ids of the registry items the project switched on, per server the tools it allows, and per shipped item switched off or replaced its replacement — and the reader of the local configuration (`ConfigFileReader`) reads it into a typed value; `kit` is absent from a file that never had it and the reader says so by `Optional` (never `null`, never an empty whitelist, because the two differ: an absent `kit` means the default of deliverable 3 and an empty one means the operator chose nothing); (b) the closed schema refuses an item id that is no id, a tool name that is no tool name, a replacement that names no item, a duplicate id and a server entry for an item that is not switched on, each with its own refusing fixture; (c) whether `kit` is also a member of `project_defaults` of the machine configuration (the machine's value of the per-project keys) is read from the specification at the verify-first (`#machine-facts`) and the plan follows it: it neither adds `kit` to the machine's defaults nor leaves it out against the spec; (d) the write of `kit` is the operator's act `pm-operator kit allow|deny` or the project's onboarding form and is not built here; the reader and its schema are, and an unknown member still refuses. Holds at `186abed6b` for every other member of the local configuration (the existing tests pass unchanged).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The default whitelist of a project without `kit`: the shipped items of its detected ecosystems and technologies (tests first, R10).**
   - Done when: (a) a pure function takes the shipped items (each with its ecosystem and technology labels), the project's detected ecosystems and detected technologies, and the machine's `ecosystems`, and returns the default whitelist: the shipped items whose labels match, and nothing else; an item from outside the release (origin `machine` or `project:<id>`) is never in it, however well its labels match (`kits/04-levels-and-selection.adoc#kit-levels`, *Project*, and `#kit-project-adoption`); (b) the match is the per-axis rule the specification fixes for the proposal (`kits/03-labels-and-match.adoc#kit-match-rule`, read at the verify-first) and not a new one: an item labelled `general` matches every project, an item of an ecosystem outside the machine's `ecosystems` matches none, a technology with a parent matches where its parent's items do; (c) the typed result tells apart the three states a caller needs — the project has a `kit` (the whitelist is the operator's and the function is not asked), the project has none and the default is computed (with the matched items), and the default could not be computed because an input was not available (the shipped items could not be read, the detection has not run) — and the third is never an empty default (ADR-019); each is a test, and an empty default of a project that matches nothing is a fourth, distinct, tested case; (d) the consumer-visible edge set is pinned: no shipped items, no detected technology, a technology detected in an ecosystem the machine does not have, two shipped items with the same `provides` (both are listed; the choice between them is the proposal's and the operator's, `PM-WATCH-TOOL-26`'s concern and not this function's). Which types supply the shipped items and the detections is settled at the verify-first (see Claim Labels); if the shipped-item source of PLAN-AR-15 and the template records of PLAN-KIT-01 have not landed, this deliverable splits back out of the plan and the operator is told in the progress note.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope and owed: the machine's kit registry stores and their codecs (`store-schemas/12-machine-stores.adoc#kit-registry`), the labels and the match rule as an engine (`kits/03-labels-and-match.adoc`) and the per-task selection are not an item of the message and no plan of this epic builds them; this plan takes the match rule of the specification as a function over plain label values and does not introduce the registry. The epic's Watches record the gap. Owed outside (R24): the onboarding's write of `kit` and of `ecosystems`, the default units and the call states (item 18), and the aspect `ecosystems` of the machine onboarding.
- The `transcribe` key is not touched; PLAN-CL-74 D1 adds it to the same schema and codec, an overlap the cross-check reports. Whichever of the two lands second re-reads the other's change to the schema's `properties` at its verify-first and does not reformat what the other wrote.
- Documentation (R11): the developer guides `runtime-config.adoc` and `core-config.adoc` and one ADR per design decision (the `Optional` for an absent `kit`, the three states of the default), the next free numbers at outline time and renumbered against `origin/main` before finalize. Log records (R12): none expected.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double; every assertion carries a message of 20 to 60 characters; test data come from `cui-test-generator`, a literal only where it is the contract (a key name, a spec sentence).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` runs and per-module `pm-core` and `pm-runtime` runs, `verify -Pcoverage`, then both integration profiles.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `ecosystems` is not among the top-level properties of `machine-config.schema.json` and not among the codec's field names — read at `pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json` (properties: `format_version` … `project_defaults`) and `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java` at `186abed6b`
  - verdict: corroborated | checked_at: 407e64e83c7357ed2694ae590566c68eb3d1fb71 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ecosystems absent from the schema and codec at the merge parent (git grep over pm-runtime/src/main returns nothing)
- OBSERVED: `local-config.schema.json` has no `kit` member — read at `pm-core/src/main/resources/de/planmarshall/core/config/local-config.schema.json` (a search for `kit` and `ecosystem` finds none) at `186abed6b`
  - verdict: corroborated | checked_at: 407e64e83c7357ed2694ae590566c68eb3d1fb71 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: local-config.schema.json has no kit member at the merge parent; kit added at the root properties (merge :61)
- OBSERVED: no class or schema in `pm-*/src/main` reads a project `kit` — read by a search over `pm-*/src/main` at `186abed6b`
  - verdict: corroborated | checked_at: 407e64e83c7357ed2694ae590566c68eb3d1fb71 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: no ProjectKit or local-config.kit reader in pm-*/src/main at the merge parent
- OBSERVED: the specification of the three keys is `store-schemas/12-machine-stores.adoc#machine-config` (`:20`, `:148`) and `store-schemas/08-project-configuration-local.adoc#project-kit` (`:42`), and the default is the sentence of `kits/04-levels-and-selection.adoc#kit-levels` (*Project*)
  - verdict: corroborated | checked_at: 407e64e83c7357ed2694ae590566c68eb3d1fb71 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: project-kit entry re-read at 08-project-configuration-local.adoc:42 at the merge commit
- OBSERVED: the Guard of `PM-WATCH-STORE-68` is `doc/implementation-watch/store-schemas.adoc:910-922`
  - verdict: corroborated | checked_at: 407e64e83c7357ed2694ae590566c68eb3d1fb71 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: PM-WATCH-STORE-68 exists at store-schemas.adoc:866 at the parent; the cited line range :910-922 had drifted
- HYPOTHESIS: the id grammar of an ecosystem and the form of a technology label are fixed in `kits/01-items-and-registry.adoc` and `kits/03-labels-and-match.adoc` — confirm/refute at `doc/specification/kits/03-labels-and-match.adoc` § `kit-match-rule` and § the label vocabulary (verify-at-outline)
  - verdict: corroborated | checked_at: 407e64e83c7357ed2694ae590566c68eb3d1fb71 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: label grammar ^[a-z][a-z0-9-]{1,31}$ at identifiers/02:202; but the kit item id row :195 contradicts its own shipped:<domain>/<name> form (see landing L1-1)
- HYPOTHESIS: the shipped items are listable as plain values from the shipped domain records' `kit` members (PLAN-AR-15, architecture epic, staged) and the shipped template records (PLAN-KIT-01) — confirm/refute at `pm-core/src/main/java/de/planmarshall/core/domain/` § the descriptor's `kit` members (exist only after PLAN-AR-15 lands) and `pm-core/src/main/java/de/planmarshall/core/catalogue/ServerTemplateCatalogue.java` § the typed reader (exists only after PLAN-KIT-01 lands) (verify-at-outline)
  - verdict: contradicted | checked_at: 407e64e83c7357ed2694ae590566c68eb3d1fb71 | by: pm-mcp-core-kit/analyze | rescoped: yes | evidence: types exist (KitDeclaration, ServerTemplateCatalogue) but server-templates.json holds empty records at the merge commit and shipped domain records are assembly content; the lane cut deliverable 3
- HYPOTHESIS: the project's detected ecosystems and technologies are available as values from the module discovery of the enrolled project — confirm/refute at `pm-core/src/main/java/de/planmarshall/core/architecture/` § the module record's ecosystems and technologies (verify-at-outline)
  - verdict: contradicted | checked_at: 407e64e83c7357ed2694ae590566c68eb3d1fb71 | by: pm-mcp-core-kit/analyze | rescoped: yes | evidence: DiscoveredModuleFacts carries buildSystems and facts only, no ecosystems or technologies; no source under core/architecture names ecosystem; the lane cut deliverable 3
- HYPOTHESIS: `kit` is no member of `project_defaults` — confirm/refute at `doc/specification/store-schemas/08-project-configuration-local.adoc` § `machine-facts` and `pm-core/src/main/resources/de/planmarshall/core/config/local-config.schema.json` § `$defs/settings` (verify-at-outline)
  - verdict: corroborated | checked_at: 407e64e83c7357ed2694ae590566c68eb3d1fb71 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: kit sits at local-config root properties; project_defaults refs local-config $defs/settings (machine-config.schema.json:237-241), which has no kit
- Verify-first clause: deliverable 3 is the weak part of the plan. If the verify-first finds that the shipped items or the detections have no typed source at the head, deliverable 3 is cut from the plan and re-staged by the orchestrator once its inputs exist; deliverables 1 and 2 stand alone.
  - verdict: corroborated | checked_at: 407e64e83c7357ed2694ae590566c68eb3d1fb71 | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: verify-first clause honoured: deliverable 3 cut, 1 and 2 stand alone

## Expected Surface

- OBSERVED: `pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationCodecTest.java` [append]
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationSchemaParityTest.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/config/local-config.schema.json`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/ConfigFileReader.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/config/ProjectKit.java` (new; the typed `kit` value)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/kit/DefaultKitSelection.java` (new package `core.kit`; the pure function of deliverable 3)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/kit/DefaultKit.java` (new; the result with its states)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/kit/package-info.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/config/ProjectKitTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/kit/DefaultKitSelectionTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/resources/de/planmarshall/core/config/kit/` (new; one refusing fixture per rule)
- OBSERVED: `pm-runtime/doc/developer/runtime-config.adoc` [append]
- OBSERVED: `pm-core/doc/developer/core-config.adoc` [append]
- HYPOTHESIS: `pm-core/doc/adr/core-config/NNN-an-absent-kit-is-not-an-empty-kit.adoc` (new; number at outline, R11)
- OBSERVED: `doc/implementation-watch/store-schemas.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- HYPOTHESIS: `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-01
- Waits outside this epic (R23): PLAN-AR-15 of `pm-mcp-core-architecture` (staged) for the shipped skills of the domain records, which deliverable 3 reads; deliverables 1 and 2 do not wait for it. The orchestrator reads that wait from the Queue annotations of `epic.md`, because a plan id of another epic has no row here and the machine-read dependency bullet cannot name it.
- Overlaps with: PLAN-CL-74 (closure, staged) edits `machine-config.schema.json`, `MachineConfigurationCodec.java`, their two tests and `runtime-config.adoc`; five shared files, so the weight asks the operator at the emit if CL-74 is in flight and nothing if it has landed.
- Adjacent to: the kit registry stores and the label match (no plan builds them); `ProjectEnrolment` (read, not changed).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-05-kit-selection-data.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
