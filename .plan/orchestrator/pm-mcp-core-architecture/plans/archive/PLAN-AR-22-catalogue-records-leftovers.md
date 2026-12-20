# PLAN-AR-22: The catalogue records, finished: the native-image registration, the optional-skill rule pinned to its specification, one source for every closed id set, and the template provenance

epic: pm-mcp-core-architecture
workstream: WS-04-catalogues-and-enrolment
lane: runbook
package: catalogue-records (the records and registries of PLAN-AR-15; the package file `doc/plans/catalogue-records.adoc` is extended where it names scope)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-22-catalogue-records-leftovers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s5), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run. Re-trigger the required reviewer after the last code commit and read the review gate again after the last push (`runbook_lane review-gate`) before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R19, R20, R23, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: the guides of the modules the plan changes (`pm-core/doc/developer/` for `core.buildsystem`, `core.catalogue` and `core.domain`; `pm-runtime/doc/developer/` for `runtime.lsp`, `runtime.job` and `runtime.enrolment`); ADR directories `pm-core/doc/adr/…` and `pm-runtime/doc/adr/…` (next free number per directory at outline time, R11; the ADRs of PLAN-AR-15 are extended where they hold the decision).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the merge commit of the code PR of PLAN-AR-15 (`1e7c6c616eef510dcabec25271646426ab77baf3`, #1040); re-read each point at the head of `main` before you scope on it, and say in the progress note what you found.

## Objective

Close what the three-layer reading of the landing of PLAN-AR-15 (`landings/PLAN-AR-15.md`) found in the catalogue records, registries, language-server proposal and job template provenance: the shipped `catalogues/build-systems.json` and `catalogues/language-servers.json` are read in static initialisers and are not registered for the native image (the in-repository guard was silenced by an exemption instead of satisfied); the other clauses of the Kits specification's optional-skill paragraph (the technology belongs to the ecosystem, every technology has a detection rule) have no test of their own; the closed id sets are copied beside their validators and tied to each other by tests that compare a literal with a copy of itself; and the template provenance `machine` cannot be produced by the port that is meant to supply it.

## Provenance

- `landings/PLAN-AR-15.md` of this epic (the drain of 2026-12-18, code PR #1040 and documentation PR #1047), three-layer analysis by two read-only leaves (one per half of the landing); the native-image gap, the exemption and the optional-skill rule were re-read by the orchestrator at the merge commit. The discovery and query defects of the same landing are in PLAN-AR-18 (deliverables 6 and 7), which holds their location.
- Staged by the orchestrator under standing rule R22 point 3 (revision s3): no staged plan holds `core.buildsystem`, `core.domain` validation or `runtime.lsp` (PLAN-AR-19 holds `core.build` and `runtime.job` and is running), so one specialised leftover plan; none asked. Four deliverables.

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first, captures its failing run at the head where it claims a defect, and says in the progress note what it found.

1. **The shipped catalogues are registered for the native image, and the guard is satisfied, not exempted (tests first, R10; PLAN-AR-15 landing L3-1, L1-3).**
   - Done when: (a) re-read at the head first: `pm-core/src/main/resources/META-INF/native-image/de.planmarshall/pm-core-catalogues/resource-config.json` lists `catalogues/review-bots.json` only; `ModuleDiscovery` (`:103,107`), `DiscoveryTemplates` (`:39`) and `BuildOutputParser` (`pm-runtime`, `:34`) read `catalogues/build-systems.json` in static initialisers and `BuildSystemRecords` (`:136-146`) throws when the resource is absent, so a native image without the resource fails class initialisation; `LanguageServerRecords` throws the same way for `catalogues/language-servers.json`, which `pm-runtime`'s `resource-config.json` does not name; `CatalogueNativeImageTest` carries `OWED_OUTSIDE = List.of("catalogues/build-systems.json")` (a permanent exemption added by PLAN-AR-15 because its own spec put the registration out of scope while shipping the file): both shipped catalogues and their schemas are named in the `resource-config.json` of their module, the exemption is deleted, and the guard test fails at the head for the unregistered `language-servers.json` and the exempted `build-systems.json`; (b) `pm-runtime` has a guard test of the same kind as `CatalogueNativeImageTest` over its own `catalogues/` directory and the JSON schemas it loads, with a matched control (a catalogue resource that is registered passes); (c) the schemas that the validators load by classpath name (`build-system-v1.schema.json`, `language-server-v1.schema.json`, `domain-descriptor-v1.schema.json`, `job-record.schema.json`) are checked by the same guard where a module's static initialiser loads them; (d) the owed-outside row of PLAN-AR-15 for the native-image registration of these two files is removed from `doc/plans/owed-outside.adoc` (R24: the registration travels with its module, `CLAUDE.md` Build Rules), and the native build of `pm-mcpd` in `plan-marshall-mcp` is named as the verification owed outside. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The optional-skill technology rule is pinned to the Kits specification as built, and the shipped-labels check uses real registries (tests first, R10; PLAN-AR-15 landing L3-7, L3-10, L1-6).**
   - Done when: (a) the rule is the Kits specification's, which the lane built and the orchestrator re-read on 2026-12-19 (operator's check against `pm-mcp-core-kit`): every optional skill carries a technology, the descriptor's own when the descriptor is a technology (`kit.technology`; its applicability rules are that technology's detection rule, so the rule that promotes the skill detects it: `kits/01-items-and-registry.adoc#kit-shipped-labels`, `domain-extensions/01-four-axis-architecture.adoc#kit-labels-of-shipped-skills`) and otherwise a narrower technology its `kit.skills.<name>` record declares; `checkOptionalSkillTechnologies` (`DomainDescriptorValidator.java:438-466`) and its tests (`optionalSkillWithoutTechnologyRefused`, `promotedOptionalSkillWithoutTechnologyRefused`, `optionalSkillWithDeclaredTechnologyValidates`, `optionalSkillOfTechnologyDescriptorValidates`) already implement and pin it, so no rule changes; the orchestrator's first reading of this as a loose rule (landing L3-2) was a misreading and is retired; what is owed is the other clauses of the same specification paragraph, each a test that fails at the head if unimplemented, with a matched control: every technology of a skill belongs to the skill's ecosystem, every technology has a detection rule (a technology descriptor with no applicability rule is refused), and a `kit.skills.<name>` technology is narrower than, not foreign to, the descriptor's; the spec sentence of PLAN-AR-15 D4(a) ('the one its promoting rule detects') is replaced in `catalogue-records.adoc` and the guide by the placement wording above; (b) the key grammar of `kit.skills` (`^[a-z][a-z0-9.-]{0,63}$`) and the skill short names (`[a-z0-9][a-z0-9-]*`) agree, a short name that starts with a digit can have a record, the same short name in two domains does not collide, and an orphan `kit.skills` entry (no listed skill names it) is refused or named, a test per case; (c) `ShippedLabelsCheck` (`:129-132,158,165`) takes the skill and language-server registries from the catalogues or the assembly's skill index, not from the descriptors under check (so `unknown_implementation` can fire), and classifies a violated rule by a typed reason of the refusal, not by `refusal.detail().contains("the optional skill")`, a test that renames the message and still gets the same classification; (d) the guide of `core.domain` states the rule as the specification words it, with its examples. Each code claim fails at the head with a failing run id where it claims a defect; a clause that only pins existing behaviour is reported as a pin test.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **Every closed id set has one source and a real tie, and the record grammars agree (tests first, R10; PLAN-AR-15 landing L3-3, L3-4, L3-12, L3-13, Layer 2, PM-WATCH-EXT-47).**
   - Done when: (a) the copies that sit beside their validators are tied to the definition they mirror by a test that compares two different things: `BuildSystemRecordValidator.CANONICAL_VERBS` (`:94`) against `EffectiveConfigKeys.BUILD_VERB` (`:50-52`, private: widen or expose a read), `BuildSystemRecords.COMPILED_LOG_PARSERS` (`:51`) against `BuildLogParsers.compiled().ids()` (each side is asserted against a literal copy today, so editing one breaks nothing), `DomainDescriptorValidator.BUILD_SYSTEMS`, `EDGE_RESOLVERS` and `DOMAIN_VERBS` (`:115`) against `BuildSystemRecords.ids()`, `DiscoveryParsers.ids()` and the language-server catalogue plus the file-tree systems (`none`, `documentation`, `marshall-plugin`), each a test that fails at the head when one side gains an entry; (b) the tautological tests are replaced: `registriesAgreeWithTheFixtureCatalogue` (`DomainDescriptorSchemaParityTest`) compares a test constant built from the same fixtures with literal copies, the coverage-ids test compares `CoverageFormat.values()` with a registry built from `CoverageFormat.values()`, the parity of globs, discovery templates and coverage parsers after PLAN-AR-15 D3 compares literal with literal, and `assertEquals(3, TemplateSource.values().length)` is a hard-coded cardinality: each is rewritten against an independent source or removed with the reason; the dead registry bodies (`DiscoveryParsers.Parser.parseOutput` and `CoverageParsers.parse` are never called in `src/main`) are exercised or removed; (c) the build-system id grammar of `BuildSystemRecordValidator` (`:79`, `^[a-z][a-z0-9_-]{0,31}$`) and the budget-key grammar of `JobRecord` (`:131`, `[a-z][a-z0-9_]{0,31}:…`) agree, so a record that validates can be recorded as a job (`marshall-plugin` and any id with a hyphen cannot today); the reserved ids `none`, `documentation` and `marshall-plugin` are refused as record ids; two records claiming one glob are refused; a glob is a bare file name (`ModuleDiscovery` matches by file name only, `:749`), a test per rule; (d) an operator record `{id: mvnd, discovery: maven, glob: pom.xml}` files its modules under the id the crawl looks up (`ModuleDiscovery.java:113`, `DiscoveryParsers` hard-code the attributed id): a test, and the spec sentence 'a Maven-compatible launcher is a record, never code' holds or the guide narrows it; (e) an operator template with a forbidden free flag (`-D`, `-f`, `-s`, `--file`) is refused by `BuildSystemRecordValidator.templates()` as the specification's sentence requires, or the guide says the flags are refused only on caller module arguments; the `canonicalTemplates` and record lists are read in a stable order (`Map.copyOf` has none); (f) the Javadoc of the cut-log population rules and ADR references that `BuildOutputParser` carried and PLAN-AR-15 dropped is re-homed in `BuildLogParsers`. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The template provenance is real, and the language-server proposal and the `enabled` flag mean what the records say (tests first, R10; PLAN-AR-15 landing L3-5, L3-6, L3-8, L3-9, L3-11, L3-14).**
   - Done when: (a) the `DefaultTemplates` port reports its level so `release` and `machine` are real (`ArgumentCheck.java:171` labels every fallback `release`, whatever the port supplied; no code path can set `machine` and `ArgumentCheckTest.machineSourceIsInTheClosedSet` only asserts enum membership), `JobRecord` and the schema tie `template_source` to `kind=build` (a non-build record with a source is refused today only by documentation), and the codec round trip of `ENROLLED` and `MACHINE` is tested; the port change is named in the guide as a change for the assembly (R24); (b) `LanguageServerProposal` rejects a relative PATH entry (`:156`, `Path.of(entry).toAbsolutePath()` resolves against the daemon's working directory, so a proposal may point into a project tree against 'never a path outside a PATH entry'), states its symlink policy (`isRegularFile` follows links, the in-entry path is returned), answers a record with `enabled=false` as 'disabled', not 'install it' (`:129-131`), and names an active id without a record (`:104-108`, silently omitted today); the test 'never a path outside a PATH entry' reaches the `startsWith` guard (`:158`), which a bare name never does; (c) `enabled` means something wherever a record carries it: `ModuleDiscovery`, `BuildOutputParser`, `RecordDefaultTemplates`, `DiscoveryTemplates` and `DomainDescriptor.active()` (no caller in `src/main`) honour it, or the records and the schema drop it with the reason; the builder default of the primitive `boolean enabled` on `DomainDescriptor` is `true` where the validator defaults it to `true` (`false` today for any non-validator builder user); (d) `install_hint` is checked for control and escape characters before an operator sees it (`LanguageServerRecordValidator.java:106-111`); `kit.skills.<name>` entries that no listed skill names do not pass silently (deliverable 2(b)). Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Not taken here, kept in `landings/PLAN-AR-15.md`: the spec defects of PLAN-AR-15 (eight deliverables under a 'five deliverables' sentence, D6 to D8 as title-only items, drifted `ProjectEnrolment` anchors, the 07-catalogues pointer for the language-server executables, the contradiction on registering with the mechanism), the unrelated `pm-runtime` coverage tests the lane added, the unverifiable test-first claims of a squashed merge, and the local `verify -Pcoverage` failure of `pm-runtime` (branch ratio 0.79824 at the merged head, an inheritance of PLAN-CL-73, not repaired by the lane).
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp`: the rows of PLAN-AR-15 in `doc/plans/owed-outside.adoc` stay except the native-image registration of the two catalogues (deliverable 1(d)); the `DefaultTemplates` port change (deliverable 4(a)) is a new row.
- Out of scope: the discovery and query defects of PLAN-AR-15 D6 to D8 (PLAN-AR-18 deliverables 6 and 7), `core.build` and `runtime.job` defects of PLAN-AR-19 (landed, #1080; PLAN-AR-23, staged), the catalogue level merge and published view of PLAN-CL-93, and the delivery of optional skills (owed to the assembly).
- Operator decisions (R07): none owed. The question what 'the technology its promoting applicability rule detects' means was put through `handle-open` on 2026-12-19; the operator answered 'in general proposal 1 (a per-skill technology), but verify it against `pm-mcp-core-kit`'. The orchestrator verified it: the Kits specification derives an optional skill's technology from the placement (the descriptor's technology when it is one, else a narrower per-skill record), which is the rule the lane built, and a per-skill technology as the only source would contradict `kits/01-items-and-registry.adoc#kit-shipped-labels` and make every skill of a technology descriptor repeat its descriptor's label; so no rule is changed, which keeps the operator's intent for ecosystem-only descriptors (they need a per-skill technology today). Decided by the orchestrator at confidence 90, reversible by the operator.
- ADR rule (R11): the ADRs of PLAN-AR-15 are extended where they hold the decision; a new record only for a new decision (the rule of deliverable 2(a) is one), numbered at outline against `origin/main`.
- No dependency or plugin is added; no `pom.xml` is edited; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), targeted `-Dtest` and per-module `pm-core` and `pm-runtime` runs, `verify -Pcoverage` (the `pm-runtime` branch ratio is at 0.79824 at the merged head of PLAN-AR-15: this plan's own tests must leave it at or above 0.80, say so in the progress note), `verify -Pintegration-tests -pl pm-core -am` and `-pl pm-runtime -am` green.
- Review: re-trigger the required reviewer after the last code commit and wait for its review of that head; every thread is replied to and resolved before the merge.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `pm-core`'s `resource-config.json` names `catalogues/review-bots.json` only; `CatalogueNativeImageTest` exempts `catalogues/build-systems.json`; `pm-runtime`'s `resource-config.json` names no `language-servers.json` (read at the merge commit by the orchestrator and the leaf).
  - verdict: corroborated | checked_at: 1e7c6c616eef510dcabec25271646426ab77baf3 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: pm-core resource-config.json (git show at the merge commit) lists review-bots.json only; CatalogueNativeImageTest.java:38,53 OWED_OUTSIDE skips catalogues/build-systems.json; pm-runtime catalogues resource-config.json carries no language-servers.json; read by the orchestrator
- OBSERVED: `checkOptionalSkillTechnologies` accepts any optional skill when the descriptor declares `kit.technology`, and never consults the promoting rule (`DomainDescriptorValidator.java:438-466` at the merge commit, re-read by the orchestrator).
  - verdict: corroborated | checked_at: 1e7c6c616eef510dcabec25271646426ab77baf3 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: DomainDescriptorValidator.java:438-466 checkOptionalSkillTechnologies: throws only when descriptorTechnology == null && declaredTechnology == null; the promoting rule is read for the pointer only; read by the orchestrator at the merge commit
- OBSERVED: the closed id sets `CANONICAL_VERBS`, `COMPILED_LOG_PARSERS`, `BUILD_SYSTEMS`, `EDGE_RESOLVERS` and `DOMAIN_VERBS` sit beside their validators and are asserted against literal copies (found by reading).
  - verdict: corroborated | checked_at: 1e7c6c616eef510dcabec25271646426ab77baf3 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: CANONICAL_VERBS (BuildSystemRecordValidator:94), COMPILED_LOG_PARSERS (BuildSystemRecords:51), BUILD_SYSTEMS/EDGE_RESOLVERS/DOMAIN_VERBS (DomainDescriptorValidator:115) are asserted against literal copies in the tests; read by the analysis leaf at the merge commit, not re-read by the orchestrator
- OBSERVED: `ArgumentCheck` labels every fallback `release` and no code path sets `machine` (`ArgumentCheck.java:171`; the landing message says so itself).
  - verdict: corroborated | checked_at: 1e7c6c616eef510dcabec25271646426ab77baf3 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: ArgumentCheck.java:171 labels every fallback RELEASE; no src/main path sets MACHINE; the landing message states the same; read by the analysis leaf
- HYPOTHESIS: a record `{id: mvnd, discovery: maven, glob: pom.xml}` files its modules under `maven` while the crawl looks them up under `mvnd` (`ModuleDiscovery.java:113` with `DiscoveryParsers`) — confirm or refute by a run before deliverable 3(d) scopes on it (verify-at-outline).
- HYPOTHESIS: a relative PATH entry in `LanguageServerProposal` resolves against the daemon's working directory (`:156`) — confirm or refute by a test before deliverable 4(b) scopes on it (verify-at-outline).

## Expected Surface

- `pm-core/src/main/resources/META-INF/native-image/de.planmarshall/pm-core-catalogues/resource-config.json` [append]
- `pm-runtime/src/main/resources/META-INF/native-image/de.planmarshall/pm-runtime-catalogues/resource-config.json` [append]
- `pm-core/src/test/java/de/planmarshall/core/catalogue/CatalogueNativeImageTest.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainDescriptorValidator.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainDescriptor.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/KitDeclaration.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/ShippedLabelsCheck.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainDescriptorRefusal.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainDescriptorRegistries.java`
- `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecordValidator.java`
- `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecords.java`
- `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecord.java` [append]
- `pm-core/src/main/java/de/planmarshall/core/build/CoverageParsers.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryParsers.java`
- `pm-core/src/main/java/de/planmarshall/core/store/JobRecord.java`
- `pm-core/src/main/java/de/planmarshall/core/store/JobRecordCodec.java` [append]
- `pm-core/src/main/resources/de/planmarshall/core/store/job-record.schema.json`
- `pm-runtime/src/main/java/de/planmarshall/runtime/lsp/LanguageServerRecordValidator.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/lsp/LanguageServerRecords.java` [append]
- `pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/LanguageServerProposal.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildLogParsers.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/DefaultTemplates.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/RecordDefaultTemplates.java` [append]
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainDescriptorValidatorTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainDescriptorSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemRecordValidatorTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/LanguageServerProposalTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ArgumentCheckTest.java`
- `pm-core/doc/developer/core-domain.adoc` [append]
- `pm-runtime/doc/developer/runtime-job.adoc` [append]
- `doc/plans/owed-outside.adoc`
- `doc/plans/catalogue-records.adoc` [append]
- `doc/implementation-watch/domain-extensions.adoc` [append]
- `doc/Traceability.adoc` [append]

Fixture documents and expected outputs live below the test resources of the module and are written for the test (R19 allows a new fixture file beside its test).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Sibling plans: PLAN-AR-15 has landed (#1040, #1047). PLAN-AR-19 has landed (#1080); PLAN-AR-23 (staged) holds the `core.build` and `runtime.job` defects of that landing and appends to `doc/plans/owed-outside.adoc`: appends on both sides, and `runtime.job` files (`ArgumentCheck`, `DefaultTemplates`) are named here for the template provenance only; the lane reads the head of `main` first. PLAN-AR-18 (staged) holds `core.discovery`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-22-catalogue-records-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
