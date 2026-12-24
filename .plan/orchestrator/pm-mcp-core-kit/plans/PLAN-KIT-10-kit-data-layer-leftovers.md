# PLAN-KIT-10: Catalogue verdict, ecosystems codec, ProjectKit and schema parity leftovers

epic: pm-mcp-core-kit
workstream: WS-07

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Close the minors of PLAN-KIT-01 and PLAN-KIT-05 in the closed-schema data layer: a template verdict that blames the wrong entry, the merge test that cannot tell `replace` from `patch`, an ecosystems codec whose invalid input blocks its own repair, vacuous parity assertions, and unpinned `ProjectKit` rules.

## Deliverables

1. `TemplateVerdict`: `catalogue_unreadable` only when a refused entry could be the template's own (names its key or names no key); a refusal of an unrelated or retired key leaves `template_unknown`. The pin form is decided: the registry's pin is exactly `CatalogueLoader.digest` (64 lowercase hex, no algorithm prefix), pinned by a test.
   - Done when: failing at `2e4b02acc`: an absent template with an unrelated refused key answers `template_unknown`; the matched control with its own refused key answers `catalogue_unreadable`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. Catalogue merge: specification and code both say `patch` (`doc/specification/domain-extensions/07-catalogues.adoc:104-106,279`, re-grounded 2026-12-24); "replaces as a whole" is only the display name of `ServerTemplateCatalogueTest.java:216`, which cannot tell the two apart. Change no merge semantics; correct that test's name and make the test tell them apart (a record with an omitted member); the required-member check reports the same absent member on every run (ordered set); duplicate-key refusal is tested at release level and with the flag off.
   - Done when: failing at `2e4b02acc`: each case has a test; the specification and code agree.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. Ecosystems codec: tests for an on-disk `[]` and an invalid or duplicate set through `writeEcosystems`/`createEcosystems`; an invalid `ecosystems` member in a file no longer blocks the write that repairs it; the exception type for an invalid in-memory set versus the refusal of a file is one documented rule; the tolerant read that leaves a schema-invalid file until a write normalises it is recorded as chosen (ADR runtime-config/012), no change. The compiled default of an absent `ecosystems` member stays `["general"]` (OPERATOR DECISION 2026-12-21): the Kits spec (`kits/03-labels-and-match.adoc`, The Machine's Ecosystems) gets one sentence saying that "`docs` is chosen by default" is the onboarding's proposal and an absent member compiles to `general` alone, and a test pins it.
   - Done when: failing at `2e4b02acc`: the repair write succeeds on a file with a bad member; the three tests exist; the spec sentence on the compiled default is written and a test pins that an absent member reads as `general` alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. Schema parity tests: the vacuous `assertFalse(properties.containsKey("ecosystems_unlisted"))` is replaced by a document validated against the `ecosystems` node (valid and invalid); the `$id` in `ProjectKitTest` equals the schema's `$id`; the `pm-core` test no longer reads `../pm-runtime/...` by relative path (moved to a module that may see both, or to a classpath resource); `ProjectKit.ITEM_ID_PATTERN` and `TOOL_NAME_PATTERN` equal the schema patterns by test.
   - Done when: failing at `2e4b02acc`: each test fails when its schema or pattern is changed.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
5. `ProjectKit` rules: `refusingFixture` asserts the finding code, pointer and reason; an item in both `items` and `switched_off`, and a replacement whose key equals its value, are decided (recommended: refused) and tested; `ConfigFileReader.projectKit` checks `reading.kind()` is local-config.
   - Done when: failing at `2e4b02acc`: each rule has a refusing fixture and a matched control.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13 (schemas change in place, `format_version` stays 1, kind-pin test and ADR); R11 (`core-catalogue`, `core-config`, `runtime-config` guides, one ADR per decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Owed outside: none.

## Claim Labels

- OBSERVED: `catalogue_unreadable` for an absent template when any entry was refused — `pm-core/src/main/java/de/planmarshall/core/catalogue/TemplateVerdict.java:90-91`.
  - verdict: corroborated | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: core/catalogue/TemplateVerdict.java:89-91
- OBSERVED: required members are `Set.of` — `pm-core/src/main/java/de/planmarshall/core/catalogue/ServerTemplateCatalogue.java:72-77`; duplicate-key refusal is set on the release schema — `ServerTemplateCatalogue.java:108`; the pin is `CatalogueLoader.digest` — `ServerTemplateCatalogue.java:205-212`.
  - verdict: corroborated | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: core/catalogue/ServerTemplateCatalogue.java:74-77, :108, :211-212
- OBSERVED: `ProjectKitTest` registers `https://cuioss.de/planmarshall-mcp/schemas/machine-config.json` and reads `../pm-runtime/src/main/resources/...` — `pm-core/src/test/java/de/planmarshall/core/config/ProjectKitTest.java:53-54`; the same relative read exists in `EffectiveConfigKeysSchemaParityTest.java:73`.
  - verdict: corroborated | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: core/config/ProjectKitTest.java:52-54; EffectiveConfigKeysSchemaParityTest.java:73
- OBSERVED: `ConfigFileReader.projectKit` reads `local-config.kit` without checking the reading's kind — `pm-core/src/main/java/de/planmarshall/core/config/ConfigFileReader.java:244-251`.
  - verdict: corroborated | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: core/config/ConfigFileReader.java:244-251
- OBSERVED: the ecosystems codec — `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java:429,488,496,1280-1299`; ADR `pm-runtime/doc/adr/runtime-config/012-...adoc`.
  - verdict: corroborated | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: MachineConfigurationCodec.java:429,488,496-512,1280-1301; ADR runtime-config/012
- HYPOTHESIS: the schema `$id` is `https://cuioss.de/plan-marshall-mcp/...`, the "spec says replaces as a whole" claim, the vacuous assertion, and the overlap and self-replacement acceptance — carried from the landing analysis; confirm each (verify before you build on it). Re-grounded 2026-12-24 at `6cb93821a`, by reading: the `$id` differs (`machine-config.schema.json:3` has `plan-marshall-mcp`, the test `planmarshall-mcp`), the assertion is vacuous (`MachineConfigurationSchemaParityTest.java:133`) and a self-replacement is accepted (`ProjectKit.java:201-231`); the "spec says replaces as a whole" part is REFUTED (the specification says `patch`), and deliverable 2 is re-worded for it.
  - verdict: contradicted | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: yes | evidence: the part 'spec says replaces as a whole' is refuted: 07-catalogues.adoc:104-106,279 say patch, the wording is the name of ServerTemplateCatalogueTest.java:216; the other three parts hold by reading; claim and deliverable 2 reworded
- Verify-first clause: deliverable 2 reads the Domain Extensions catalogue spec for replace versus patch before touching code.
  - verdict: unverifiable | checked_at: 6cb93821a | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: an instruction of the plan's verify-first

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/catalogue/TemplateVerdict.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/catalogue/ServerTemplateCatalogue.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/ProjectKit.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/ConfigFileReader.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/catalogue/`, `pm-core/src/test/java/de/planmarshall/core/config/`, `pm-runtime/src/test/java/de/planmarshall/runtime/config/`
- OBSERVED: `pm-core/doc/developer/core-config.adoc`, `pm-core/doc/developer/core-catalogue.adoc`, `pm-runtime/doc/developer/runtime-config.adoc` [append]
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/owed-outside.adoc`, `doc/implementation-watch/store-schemas.adoc` [append]
- OBSERVED: `doc/specification/kits/03-labels-and-match.adoc` [append] (the sentence of deliverable 3; the heading there is "Ecosystems First")
- HYPOTHESIS: `pm-core/src/test/resources/de/planmarshall/core/config/` (the refusing fixtures of deliverable 5)
- HYPOTHESIS: `pm-core/doc/adr/core-config/`, `pm-core/doc/adr/core-catalogue/`, `pm-runtime/doc/adr/runtime-config/` (the decisions of deliverables 1, 3 and 5)

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: PLAN-KIT-12 (`ProjectKit`, `ConfigFileReader`; PLAN-KIT-12 waits for this), PLAN-KIT-06 (a sentence of `store-schemas/08`)
- Adjacent to: the architecture epic's catalogue-record plans (guess).

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-10-kit-data-layer-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.