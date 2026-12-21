# PLAN-KIT-06: Kit labels, match rule and the plain-name id

epic: pm-mcp-core-kit
workstream: WS-04

> Staged plan spec, one shippable unit; the orchestrator emits the hand-off line below and never runs it inline.

## Objective

A shipped skill's id is its plain name (operator decision 2026-12-21); `shipped:<domain>/<name>` is a display form only. This plan corrects the specification, then builds the pure label vocabulary, the match rule with layer order and the `provides` check as plain values in `pm-core`, and adds the plain-name rules to the shipped-labels build check. Items, stores and intake build on it.

## Deliverables

1. Specification correction (documenter).
   - Done when: each failing at `2e4b02acc`: `identifiers/02-registry-stores-to-web.adoc` row `id-kit-item` gives the shipped skill's plain name as its id and `shipped:<domain>/<name>` only as display form, and says an extension skill of a shipped plain name is refused `name_taken`; `kits/04-levels-and-selection.adoc` and `store-schemas/08-project-configuration-local.adoc#project-kit` state that `items`, `switched_off` and `replacements` hold plain-name ids; `doc/plans/README.adoc` row `kit-selection-data` says its deliverable 3 (default whitelist) is built by the row of PLAN-KIT-12 and no longer reads as wholly done; cross-repository cells go to owed-outside. The id grammar and the three `kit` schema patterns are NOT widened.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter
2. Plain-name rules in `ShippedLabelsCheck`: rules `shipped_name_not_an_id` (a short name outside `^[a-z][a-z0-9-]{1,47}$`) and `shipped_name_duplicate` (one short name in two descriptors).
   - Done when: failing at `2e4b02acc`: a fixture descriptor with a name starting with a digit, one of 49 characters, and a short name shared by two domains each yields its violation naming descriptor and skill; the matched control with a valid unique name yields none.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. `KitVocabulary` (plain values, `de.planmarshall.core.kit`): the compiled seed built from `KitDeclaration`s plus operator technologies and aliases; refuses a label on two axes, a technology of two ecosystems, a parent outside its ecosystem, a technology without a detection rule (an `ApplicabilityRule`), an alias that is a second label, and an operator technology shadowing a compiled one.
   - Done when: failing at `2e4b02acc`: each refusal has a fixture and a matched control; the seed over the six compiled ecosystems is valid.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. Match rule: `TaskLabels` closure (parents and implied concerns added; nothing implies an ecosystem or technology), per-axis `matches` (a `general` item passes the ecosystem axis, an unlabelled item matches none, a universal item is flagged), and the layer order general, ecosystem, technology with a refining item after the item it refines.
   - Done when: failing at `2e4b02acc`: the six rows of the example table of `kits/03-labels-and-match.adoc#kit-match-rule` are parameterised fixtures; a generator-driven property test over random vocabularies and items asserts no kit holds an item of an ecosystem that is neither `general` nor the task's.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. `provides` check over an enabled set: `provides_conflict` naming the other holder, replacement of an item (shipped included) for one level, re-check of a whole enabled set when a vocabulary or item changes, items without `provides` and a `refines` never in conflict.
   - Done when: failing at `2e4b02acc`: a conflicting switch-on is refused at registry, project and epic level; the replacement case and the matched controls pass.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13 (schema changes in place, `format_version` stays 1, kind-pin test and an ADR name it); R11 (developer guide `pm-core/doc/developer/core-kit.adoc` and one ADR per design decision in this PR; next free ADR number at outline); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` runs and per-module runs, `verify -Pcoverage`, then both integration profiles. Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is 0, or each remaining finding's key is selected for dismissal by the operator; `unknown` for a failed read, never 0.
- Owed outside: the shipped descriptors' real labels, `provides` and short names and the assembly's build test with the fixture projects (`plan-marshall-mcp`); cross-repository spec cells (`plan-marshall-documentation`). Record in `doc/plans/owed-outside.adoc`.
- The staged KIT-05 spec's wording (D2(b): the schema refuses grammar, uniqueness and closedness, the typed reader refuses cross-member rules; D1(b): the matched control is true of the schema, `MachineConfigurationSchemaParityTest.undeclaredTopLevelMemberIsAClosedDeviation`) is corrected by the orchestrator in the ledger, not here.

## Claim Labels

- OBSERVED: the cell says `shipped:<domain>/<name>` — `doc/specification/identifiers/02-registry-stores-to-web.adoc:195`; no other file under `doc/specification` holds that literal.
- OBSERVED: a shipped skill reference's short name grammar is `[a-z0-9][a-z0-9-]{0,63}`, wider than the item id grammar — `identifiers/02-registry-stores-to-web.adoc:230` against `:195`.
- OBSERVED: an extension skill's second item of one name is refused `name_taken` — `identifiers/02-registry-stores-to-web.adoc:237`.
- OBSERVED: `ShippedLabelsCheck` keys skills as `skill://pm/domain/<domain>/<short>`, so no rule stops one short name in two domains — `pm-core/src/main/java/de/planmarshall/core/domain/ShippedLabelsCheck.java:206-208`.
- OBSERVED: `ProjectKit.ITEM_ID_PATTERN` equals the id grammar — `pm-core/src/main/java/de/planmarshall/core/config/ProjectKit.java:52`.
- OBSERVED: `KitDeclaration` carries ecosystem, optional technology (name, parent, concerns) and per-skill concerns, technology, use, refines, provides — `KitDeclaration.java:34-91`; no `core/kit` package exists at the head.
- OBSERVED: README row `kit-selection-data` is `done` while naming the cut — `doc/plans/README.adoc:517-521`.
- HYPOTHESIS: the real shipped short names fit the id grammar and are unique across domains — not shown by reading; the descriptors live in `plan-marshall-mcp`. The new rules decide: OPERATOR DECISION 2026-12-21, the build check FAILS on a violation and the assembly renames the skill; the owed-outside row says that the assembly's next build fails if an existing name violates.
- HYPOTHESIS: the package is `de.planmarshall.core.kit` — confirm at `doc/specification/module-structure.adoc` in the documentation repository (verify-at-outline).
- Verify-first clause: deliverables 3-5 hold no claim a Done-when rests on as "holds at".

## Expected Surface

- OBSERVED: `doc/specification/identifiers/02-registry-stores-to-web.adoc`
- OBSERVED: `doc/specification/kits/04-levels-and-selection.adoc`
- OBSERVED: `doc/specification/store-schemas/08-project-configuration-local.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/domain/ShippedLabelsCheck.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/ShippedLabelsCheckTest.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/kit/` (new package, with its package documentation and `@NullMarked`) and `pm-core/src/test/java/de/planmarshall/core/kit/`
- HYPOTHESIS: `pm-core/doc/developer/core-kit.adoc` and `pm-core/doc/adr/core-kit/` (new)
- OBSERVED: `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc`, `doc/Traceability.adoc`, `doc/implementation-watch/kits.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: PLAN-KIT-10 (`store-schemas/08-project-configuration-local.adoc` if it edits the `kit` rules)
- Adjacent to: `pm-core/src/main/java/de/planmarshall/core/domain/` descriptor validation stays untouched.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-06-kit-labels-and-match-engine.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.