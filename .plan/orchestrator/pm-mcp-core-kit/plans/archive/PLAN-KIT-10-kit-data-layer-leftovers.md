# PLAN-KIT-10: Catalogue verdict, ecosystems codec, ProjectKit and schema parity leftovers

epic: pm-mcp-core-kit
workstream: WS-07

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

A "failing at `<commit>`" in a _Done when_ is met by a test seen to fail without the change; `main` has moved since that commit.

## Objective

Close the minors of PLAN-KIT-01 and PLAN-KIT-05 in the closed-schema data layer: a template verdict that blames the wrong entry, the merge test that cannot tell `replace` from `patch`, an ecosystems codec whose invalid input blocks its own repair, vacuous parity assertions, and unpinned `ProjectKit` rules. Since 2026-12-25 (operator) it also carries four majors of the kit vocabulary: the duplicate rule of PLAN-KIT-06 and the three detection defects of PLAN-KIT-08 (deliverables 6 to 8).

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
6. The duplicate rule of the shipped names compares skills (major L3-1 of `landings/PLAN-KIT-06.md`): `ShippedLabelsCheck.checkShippedNames` keys its owners by the short name and skips a second owner of the same descriptor, so a skill two descriptors list is a false `shipped_name_duplicate` (and one `shipped_name_not_an_id` per listing descriptor), while two skills of one descriptor with the same short name are not reported. Compare the skill ids: two different skills with one short name are a duplicate whoever lists them, one skill listed twice is none and is reported once by the id rule.
   - Done when: tests seen failing first: a skill listed by two descriptors is clean, two skills with one short name inside one descriptor are reported, a listed-twice name outside the grammar is reported once; the existing two-domain collision still is.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
7. The detection rules hold on a crawled project (majors L3-1 and L3-5 of `landings/PLAN-KIT-08.md`): (a) a `file_exists` rule is evaluated against the module's directory during the crawl, for the seed (`oci`, `Dockerfile`) and for an operator's technology, confined to the project and without following links out of it; today `DiscoveredModuleFacts.files` holds only descriptors, source and test directories, plugin names and link targets. Settle in an ADR where the answer is carried: `files` is stored and `DriftReport` compares it (`DriftReport.java:159`), so a probed file put there changes the drift classification. Correct ADR `core-discovery/013` and `core-discovery.adoc`, which say that a `Dockerfile` changes a fresh crawl. (b) the rule of `sveltekit` matches `@sveltejs/kit`. Edges of the same seed, decided and recorded: `requirements` and `plantuml` hold on every `doc/` tree although the specification names the requirements setup, and the substring rules `cui` and `jest` hold on `circuit-breaker` and `@testing-library/jest-dom`.
   - Done when: tests seen failing first, each through `ModuleDiscovery.discover` on a project directory: a Maven and an npm module with a `Dockerfile` show `oci` with the evidence of the file, an operator's `file_exists` technology is detected, a link that leaves the project is not, `@sveltejs/kit` shows `sveltekit` and `svelte`; matched controls without the file or package show none; the existing classifications of the drift report are unchanged; each edge has a test or a recorded decision.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
8. A project's ecosystems come from its build systems and its files (major L3-3 of `landings/PLAN-KIT-08.md`, `doc/specification/kits/03-labels-and-match.adoc:97`): the detected kit of a project of `pom.xml` and `README.md` holds `docs` and the technologies those files are attributed to. Build it on the attribution of a file (`FileAttributor`) and at the level of the project, in `DetectedKit`: the module record keeps the ecosystems of its build systems, because a task starts from its module's ecosystems (`kits/04-levels-and-selection.adoc:68`) and a Java task without a document would get the `docs` items otherwise. Settle in an ADR where the project's file list comes from (bounded, the ignored and third-party trees left out as in the crawl) and what the evidence of such a technology is; a switched-off `docs` stays off and is not named as an unlisted module.
   - Done when: tests seen failing first: `pom.xml` with `README.md` gives `general`, `java` and `docs`; the record of that Maven module still holds `java` alone; without a document there is no `docs`; with `docs` switched off on the machine there is none; a document in an ignored or third-party tree does not count.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13 (schemas change in place, `format_version` stays 1, kind-pin test and ADR); R11 (`core-catalogue`, `core-config`, `runtime-config`, `core-domain`, `core-discovery`, `core-kit` guides, one ADR per decision; next free ADR number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double.
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Owed outside: none.

## Claim Labels

- OBSERVED: `catalogue_unreadable` for an absent template when any entry was refused — `pm-core/src/main/java/de/planmarshall/core/catalogue/TemplateVerdict.java:90-91`.
  - verdict: corroborated | checked_at: 6a308f0be | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: TemplateVerdict.java:90-91 re-read
- OBSERVED: required members are `Set.of` — `pm-core/src/main/java/de/planmarshall/core/catalogue/ServerTemplateCatalogue.java:72-77`; duplicate-key refusal is set on the release schema — `ServerTemplateCatalogue.java:108`; the pin is `CatalogueLoader.digest` — `ServerTemplateCatalogue.java:205-212`.
  - verdict: corroborated | checked_at: 6a308f0be | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ServerTemplateCatalogue.java:72-77,108,212 re-read
- OBSERVED: `ProjectKitTest` registers `https://cuioss.de/planmarshall-mcp/schemas/machine-config.json` and reads `../pm-runtime/src/main/resources/...` — `pm-core/src/test/java/de/planmarshall/core/config/ProjectKitTest.java:53-54`; the same relative read exists in `EffectiveConfigKeysSchemaParityTest.java:73`.
  - verdict: corroborated | checked_at: 6a308f0be | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ProjectKitTest.java:53-54; EffectiveConfigKeysSchemaParityTest.java:73 re-read
- OBSERVED: `ConfigFileReader.projectKit` reads `local-config.kit` without checking the reading's kind — `pm-core/src/main/java/de/planmarshall/core/config/ConfigFileReader.java:244-251`.
  - verdict: corroborated | checked_at: 6a308f0be | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ConfigFileReader.java:244-252 checks the status, not the kind
- OBSERVED: the ecosystems codec — `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java:414-432,490-491,499-515,1292-1314`; ADR `pm-runtime/doc/adr/runtime-config/012-...adoc`.
  - verdict: corroborated | checked_at: 6a308f0be | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: MachineConfigurationCodec.java:414-432,490-491 re-read; PLAN-CL-109, still open, changes this file
- HYPOTHESIS: the schema `$id` is `https://cuioss.de/plan-marshall-mcp/...`, the "spec says replaces as a whole" claim, the vacuous assertion, and the overlap and self-replacement acceptance — carried from the landing analysis; confirm each (verify before you build on it). Re-grounded 2026-12-24 at `6cb93821a`, by reading: the `$id` differs (`machine-config.schema.json:3` has `plan-marshall-mcp`, the test `planmarshall-mcp`), the assertion is vacuous (`MachineConfigurationSchemaParityTest.java:133`) and a self-replacement is accepted (`ProjectKit.java:201-231`); the "spec says replaces as a whole" part is REFUTED (the specification says `patch`), and deliverable 2 is re-worded for it.
  - verdict: corroborated | checked_at: 6a308f0be | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: as reworded: machine-config.schema.json:3 against ProjectKitTest.java:54; MachineConfigurationSchemaParityTest.java:133; ProjectKit.java:201-231; 07-catalogues.adoc:104 says patch
- Verify-first clause: deliverable 2 reads the Domain Extensions catalogue spec for replace versus patch before touching code.
  - verdict: unverifiable | checked_at: 93e3ee58e | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: an instruction; the spec already answers it (patch)
- OBSERVED (deliverable 6): `owners.putIfAbsent(shortName, …)` with the guard `!previous.descriptor().equals(descriptor)` — `pm-core/src/main/java/de/planmarshall/core/domain/ShippedLabelsCheck.java:386-405`; no main code of this repository calls the check, the assembly's build test is owed.
  - verdict: corroborated | checked_at: 6a308f0be | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: ShippedLabelsCheck.java:386-405 re-read
- OBSERVED (deliverable 7): the crawl fills `files` from fixed names — `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryParsers.java:210,248,269,280,298`, `ModuleDiscovery.java:830-843,886-895,998-1008`; `DiscoveredModuleFacts.fileExists` (`:158-160`) asks that set and the rule `WhenPredicate.fileHolds` asks it; `DriftReport.java:159` compares `files`, and `ModuleDiscoveryFact.java:266` stores them; the seed rules are at `KitVocabulary.java:500-516`.
  - verdict: corroborated | checked_at: 6a308f0be | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: DiscoveryParsers.java:210,248,269,280,298; ModuleDiscovery.java:830-843,886-895,1001-1007; DiscoveredModuleFacts.java:158; DriftReport.java:159; ModuleDiscoveryFact.java:266 re-read after #1242
- OBSERVED (deliverable 8): `DetectedKit.of` joins the modules' ecosystems (`pm-core/src/main/java/de/planmarshall/core/kit/DetectedKit.java:77-102`), which come from the build systems (`TechnologyDetector.java:95-102`); no list of a project's files reaches either.
  - verdict: corroborated | checked_at: 6a308f0be | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: DetectedKit.java:77-102; TechnologyDetector.java:95-102 re-read
- HYPOTHESIS (deliverable 7): the domains' applicability rules with `file_exists` (Axis A) read the same `files` and have the same gap; confirm, and record whether the fix covers them or leaves them (verify before you build on it).
  - verdict: corroborated | checked_at: c0e897abe | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: DeclarativeDomainAxisA.java:102-103; left open by ADR core-discovery/014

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
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/domain/ShippedLabelsCheck.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/domain/ShippedLabelsCheckTest.java`
- OBSERVED: `pm-core/doc/developer/core-domain.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/kit/KitVocabulary.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/kit/TechnologyDetector.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscovery.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryParsers.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/domain/DiscoveredModuleFacts.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/kit/`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/discovery/`
- OBSERVED: `pm-core/doc/developer/core-discovery.adoc` [append]
- OBSERVED: `pm-core/doc/developer/core-kit.adoc` [append]
- OBSERVED: `pm-core/doc/adr/core-discovery/`
- OBSERVED: `pm-core/doc/adr/core-kit/`
- OBSERVED: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/kit/DetectedKit.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/kit/ModuleKit.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/kit/FileAttributor.java`

## Dependencies and Sequencing

- Depends on: none
- Overlaps with: PLAN-KIT-13 (package `core/kit`, its guide and ADR directory), the closure epic's PLAN-CL-109 (`MachineConfigurationCodec`, `MachineConfigurationSchemaParityTest`, `ConfigFileKindPinTest` of `pm-runtime`: it refuses an undeclared top-level member; the second to merge takes the other's change over and re-reads deliverables 3 and 4), PLAN-CL-60 (`ConfigFileKindPinTest` of `pm-core`), the architecture epic's PLAN-AR-32 (`MavenDiscoveryOutputParserTest`, ADR `core-discovery/006`), PLAN-KIT-12 (`ProjectKit`, `ConfigFileReader`; PLAN-KIT-12 waits for this), PLAN-KIT-06 (a sentence of `store-schemas/08`)
- Adjacent to: the architecture epic's catalogue-record plans (guess).

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-10-kit-data-layer-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.
