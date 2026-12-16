# PLAN-AR-15: The domain, build-system and language-server records, the parser registries and the labels check

epic: pm-mcp-core-architecture
workstream: WS-04-catalogue-records
lane: runbook
package: catalogue-records (new package; no row of `doc/plans/README.adoc` holds it at `be01375cb`, deliverable 1 adds the package file `doc/plans/catalogue-records.adoc` and the row)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-15-catalogue-records-and-parser-registries.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R19, R20, R23, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-domain.adoc`, `core-discovery.adoc` and `core-build.adoc` (exist, extended), a new `pm-core/doc/developer/core-buildsystem.adoc` for the new package, `pm-runtime/doc/developer/runtime-job.adoc`, `runtime-lsp.adoc` and `runtime-enrolment.adoc` (exist, extended); ADR directories `pm-core/doc/adr/core-domain/`, `pm-core/doc/adr/core-buildsystem/` (new) and `pm-runtime/doc/adr/runtime-lsp/` (new if absent). The next free number is read at the outline against `origin/main` (R11), never assumed; PLAN-AR-03 also adds an ADR to `core-domain/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.
- **Format versions (R13).** The document review of 2026-12-15 says the kit members enter the descriptor schema "with a `format_version` bump". R13 (operator decision 2026-10-13) governs: nothing is released, so `format_version` stays 1 and the change replaces version 1 in place, with no reader of an older version and no migration. Decided by the orchestrator (confidence 90); a bump is the operator's word and is not taken from the review's sentence.

## Objective

Build the in-repository share of three catalogues of the review of 2026-12-15 ("catalogues as data", decisions Z1, R4-17a and D8): the domain descriptors as whole-validated records (with `language_servers`, the switch `enabled` and the kit members), the build systems as records with the parsers they name looked up in registries instead of compiled `switch`es, and the language servers as records with the proposal of an executable from the login `PATH`; plus the build check that every optional skill of a descriptor carries a technology. Every record family gets its closed schema, a validator that is handed the registries' ids, a shipped file where this repository ships one, and refusing fixtures per rule. The generic mechanism (levels, merge, switch-off, provenance, the HMAC sidecar, the digest in `config_hash`, the published view) is `core.catalogue` of PLAN-CL-93 in the closure epic and is not built here; neither is the registration of these records with it.

## Provenance

- The document review of 2026-12-15, handed to this epic as `inbox/doc-review-2026-12-15-001.md` (kind `finding`, on `main` through #970; archived at its drain): Z1 domain records and the discovery seeding (deliverables 1 and 3), Z1 build-system records and their parsers (deliverables 2 and 3), Z1 language-server records (deliverable 5), R4-17a kit members (deliverable 1), D8 (deliverable 4). Its decisions landed with #968 (`c60b9a1f3`), `plan-marshall/pm-mcp-clients#857` and `plan-marshall/plan-marshall-documentation#256`.
- Staged by the orchestrator on the operator's word of 2026-12-15 ("Stage a plan for the message to implement"). One plan of five deliverables, the cap of a plan staged from scratch; the cut follows the message's recommendation 1 with one new package, because `domain-extensions-and-architecture` is closed by PLAN-AR-08 and `build-parsers-and-gate-honesty` by PLAN-AR-11.
- Watch items carried by the message: `PM-WATCH-EXT-44` (membership is not activation), `-46` (operator-only members), `-47` (validation degrades, parity of the shipped records with the registries' `ids()`), `-48` (the build-system digest in `config_hash`) and `PM-WATCH-TOOL-29` (D8, `doc/implementation-watch/kits.adoc:16`). `-46` and `-48` belong to the mechanism and are owed to PLAN-CL-93.
- Owed outside, stated in the guide and the landing message: see Standing Constraints.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The domain descriptor takes `language_servers`, `enabled` and the kit members, and is validated whole against the registries handed in (tests first, R10, R13).**
   - Done when: (a) the descriptor schema (`domain-descriptor-v1.schema.json`, `additionalProperties: false`, `format_version` const 1 at `:45`) gains `language_servers` (ids of the language-server catalogue), the reserved switch `enabled` (boolean) and the kit members `kit.ecosystem`, `kit.technology` (with its parent technology and implied concerns) and `kit.skills.<name>` (`concerns`, a narrower `technology`, `use: reference`, `refines`, `provides`), `format_version` stays 1 and the change replaces it in place (R13); a member outside the closed set is still refused, and each new rule has a refusing fixture (`kits/01-items-and-registry.adoc#kit-shipped-labels`, `domain-extensions/01-four-axis-architecture.adoc#kit-labels-of-shipped-skills` `:88-99`, `#domain-records` `:71-83`); (b) `DomainDescriptorValidator` is handed the id sets it validates against, `validate(byte[], String, registries)` and `validate(JsonNode, String, registries)` beside or instead of the two static entry points (`:191`, `:201`): the skills of the kit's registry, the domain verbs, the edge resolvers, the arch-gate engines, the build systems and the language servers; a record whose skill or implementation id is not in the handed set is refused as `unknown_implementation` naming the member and the id; today the sets are compiled (`BUILD_SYSTEMS` `:100-101`, `EDGE_RESOLVERS` `:104-105`, `DOMAIN_VERBS` `:108-109`, the arch-gate engines from the `ArchGateEngine` enum `:160`) and the schema holds the same ids as closed enums (`when.build_system` `:35`, `edge_resolvers` `:145`, `arch_gate.engine` `:96`, `domain_verbs` `:164`), so the schema's enums are replaced by the id grammar and the registry check carries the closed set, with `DomainDescriptorSchemaParityTest` updated to compare the registries' `ids()` with the fixture catalogue (`PM-WATCH-EXT-47`); (c) a descriptor with `enabled: false` is valid and reported as switched off, and membership is not activation (`PM-WATCH-EXT-44`); the description of `enabled` in `config-domains.schema.json:18` says "a domain of the project's effective catalogue" and no longer "a known compiled or project-local domain"; (d) the package file `doc/plans/catalogue-records.adoc` and its row in `doc/plans/README.adoc` exist. Each code claim fails at `be01375cb` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The build-system record, its closed schema, the shipped `build-systems.json` and the three parser registries (tests first, R10, R13).**
   - Done when: (a) a new package `de.planmarshall.core.buildsystem` holds the record `build-system-v1` (`build_system_id`, `served_domain`, `classify_globs`, `wrappers`, default `canonical_templates` and `discovery_templates`, the implementation ids `discovery`, `log_parser` (or `project-script`), `coverage_parser` (or `null`), `enabled`), its schema and a validator that is handed the registries' ids and refuses an id outside them as `unknown_implementation`; each rule has a refusing fixture, and an operator's record names only a compiled parser or `project-script` (`domain-extensions/07-catalogues.adoc#catalogue-build-systems` `:322-357`); (b) `pm-core/src/main/resources/catalogues/build-systems.json` ships `maven`, `gradle`, `npm` and `pyproject`, and a parity test per record shows that every member equals the value compiled today: the wrappers of `ProjectEnrolment.java:175-179`, the default discovery templates of `DiscoveryTemplates.java:40-44`, the descriptor file names of `ModuleDiscovery.java:98-99`, the parser each build system uses today; (c) three registries with `ids()` exist, one for the discovery parsers (`core.discovery`), one for the build-log parsers (`pm-runtime`, `runtime.job`) and one for the coverage parsers, none of which has one today (the registries with `ids()` are `CodeAnalysisProviderRegistry.java:66`, `PrimitiveRegistry.java:111` and `CiProviders.java:76`), each holding the compiled parsers by id, and an unknown id is a refusal that names it and never a default parser; (d) the native-image registration of `catalogues/build-systems.json` and the `pm-e2e` load are not here (owed outside). Each code claim fails at `be01375cb` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The consumers read the records: the parser lookup, the module discovery and its seeding, the default templates and the template source of a build job (tests first, R10, R13).**
   - Done when: (a) `BuildOutputParser` selects the parser by the record's `log_parser` id through the registry and no longer by a `switch` over `ProjectEnrolment.BuildSystem` (`BuildOutputParser.java:168-174`), with the same parsed result for the four build systems (matched controls: the existing `BuildOutputParserTest` cases pass unchanged), and an unknown id refuses with its name; (b) `ModuleDiscovery` takes the descriptor file names from the records' `classify_globs` and the parser from the record's `discovery` id through the registry, in place of the map at `:98-99` and the two `switch`es at `:292-297` and `:477-481`, with the same modules for the four build systems (the existing `ModuleDiscoveryTest`, `ModuleDiscoveryFactTest` and `ModuleDiscoverySnapshotTest` pass unchanged), and the `build_systems` items of `fact-module-discovery.schema.json:21` are the id grammar and no longer a closed enum of the six compiled names; (c) the default discovery templates are the record's `discovery_templates` (`DiscoveryTemplates.java:40-44` reads the record; the enrolment still overrides), and `DefaultTemplates` has an implementation that reads the record's `canonical_templates` (`DefaultTemplates.java:26` is a port that no class implements today); (d) a `build` job record names its template source `enrolled`, `release` or `machine`: `VerifiedJob.java:46-51` holds `enrolled` and `compiled_default` (set at `ArgumentCheck.java:163,171`) and `job-record.schema.json` has no such member, so `compiled_default` becomes `release` (the level of the record that supplied the default), `machine` is in the schema's closed set and reached only when a machine-level record supplied it (the level merge is PLAN-CL-93's, so no code path sets it here, and a test says so), and the member is documented in `store-schemas/10-job-and-lesson-records.adoc:25`; the closed `ProjectEnrolment.BuildSystem` enum (`:281-290`) stays in this cut, because replacing it needs the effective catalogue of the mechanism. Each code claim fails at `be01375cb` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **Every optional skill of a descriptor carries a technology, and a build check refuses one that does not (tests first, R10; D8, `PM-WATCH-TOOL-29`).**
   - Done when: (a) the validator refuses a descriptor with an optional skill, listed in `optionals` per profile (`DomainDescriptorValidator.java:336-337`) or promoted by an applicability rule (`promote_optional_skills_to_default`, `:448-457`), that has no technology, the one its promoting applicability rule detects or a narrower one its `kit.skills.<name>` record declares, naming the descriptor and the skill; today nothing ties an optional skill to a technology; (b) a reusable check of the shipped labels, `ShippedLabelsCheck` (public, in `pm-core`), takes a directory of descriptors and reports every violation, so that the assembly's build test can point it at its shipped records (`kits/01-items-and-registry.adoc#kit-shipped-labels`, *Checked by the build*); its fixture directory holds one clean descriptor (matched control) and one violating descriptor per rule; (c) the delivery of the skill where its technology is detected on a module or introduced by a deliverable is Phase 3's and the assembly's, stated in the guide, and no code here delivers it. Each code claim fails at `be01375cb` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The language-server record, its closed schema, the shipped `language-servers.json` and the proposal of an executable from the login `PATH` (tests first, R10, R13, R14).**
   - Done when: (a) a record `language-server-v1` (`language_id` matching the grammar `[a-z][a-z0-9-]{0,31}` of `ProjectEnrolment.java:97`, `executable`, `args`, `install_hint`, `file_globs`, `enabled`) has a closed schema and a validator, a refusing fixture per rule, and `pm-runtime/src/main/resources/catalogues/language-servers.json` ships one record per language of the four compiled build systems' domains (`java`, `javascript`, `python`; the executables are read from `07-catalogues.adoc#catalogue-language-servers` `:359-380` at the verify-first and written there); (b) a pure function from the records, the `language_id`s of the project's active domains and the entries of the operator's login `PATH` as values (it reads no environment variable and starts no process) returns, per language, the record's executable as found, or the record's `install_hint` when it is not found, and never a path outside a `PATH` entry; (c) the confirmed proposal fits the binding the enrolment already holds (`ProjectEnrolment.LanguageServer(executablePath, sha256, args)` at `:813`, keyed by `language_id` at `:86,:122`), which the pool verifies before every launch (`job-runtime/01-pipeline-and-subprocesses.adoc:194`), and a test shows the proposal becomes that binding without a new member; no code in `runtime.enrolment` or `runtime.lsp` proposes an executable today. This deliverable sits outside the epic's stated code (`runtime.lsp`, `runtime.enrolment`); the review hands it to this epic or to the closure epic, and it is taken here with the build-system records. Each code claim fails at `be01375cb` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. The module set excludes fixture and test-root trees and the git-ignored untracked paths (tests first, R10; PM-EXT-3, PM-WATCH-EXT-49)
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

Done when: (a) a descriptor below a test root of a module whose root is an ancestor of it (the test roots a `pyproject` declares, which `ModuleDiscovery` already reads at the pyproject branch and `PyprojectParser` already returns, and `src/test/` and every other `src/test*/` directory of a Maven or Gradle module), or below a directory named `fixtures` or `testdata`, is a module only when a reactor of its build system names it, exactly like build output today; `BUILD_OUTPUT_DIRECTORIES` (`ModuleDiscovery.java:105`) names only `build`, `out` and `target`, `isBelowBuildOutput` (`:266-273`) is the only reactor-only leg and `exclusionMessage` (`:275-281`) words the diagnostic for build output alone, so the leg is generalised to a reactor-only tree and each descriptor it excludes is a diagnostic that names its path and the tree kind (build output, test root, fixture directory), never dropped silently (`03-module-discovery.adoc#reactor-only-trees`, `PM-EXT-3`); (b) the crawl reads the git-ignored untracked paths once per crawl through a seam and does not descend into them: `descriptorFiles` (`ModuleDiscovery.java:667`) skips only `SKIPPED_DIRECTORIES` (`:102`) and the third-party trees, and the class Javadoc (`:50-51`) says the one git fact the crawl needs is the caller's seam; a tracked path a `.gitignore` matches is still crawled, an untracked path git does not ignore is still crawled, and where the ignored paths cannot be read the crawl walks every path and records a diagnostic naming the cause, never an empty module set (`03-module-discovery.adoc#ignored-paths`); `pm-core` has no dependency on `pm-provider-git`, so the read is a port that a test supplies with values: the existing `core.build.IgnoredPathSource` (its implementation is the git contract's `git.status` with `StatusInput(root, listIgnored)`, `GitOperations.java:62,422`) is reused or moved to a package both `core.build` and `core.discovery` may use, the choice and the package rule it must keep are made at the outline against the ArchUnit tests, and no new hand-written test double is added; (c) the guard of `PM-WATCH-EXT-49` is one test: a fixture project with a `pyproject` root whose test root holds Maven, Gradle and npm fixture reactors, plus an ignored `.opencode/package.json` and no root `package.json`, yields the root module alone, with matched controls that a fixture reactor a reactor names, a tracked path a `.gitignore` matches and an untracked path git does not ignore are each still a module, and the existing `ModuleDiscoveryTest`, `ModuleDiscoveryFactTest` and `ModuleDiscoverySnapshotTest` cases pass unchanged; (d) the owed outside (R24) is stated in the developer guide and the landing message: the assembly's call of `git.status` with ignored paths once per crawl, the CLI variant's `git status --porcelain --ignored`, and the real-repository check of an ignored descriptor; `PM-WATCH-EXT-49` is moved to its owner in `doc/implementation-watch/domain-extensions.adoc` and its row in `doc/Traceability.adoc`. Each code claim fails at the head of `main` with a failing run id.

## Standing Constraints

- Out of scope, owed to the closure epic's `core.catalogue` of PLAN-CL-93 (R24): the registration of the three catalogues with the mechanism, the levels and the merge, the switch-off, the provenance, the owner classes, the HMAC sidecar of the machine file, the digest in `config_hash` (`PM-WATCH-EXT-48`) and the `catalogues[]` view; every member operator-only (`PM-WATCH-EXT-46`). The records, schemas, validators, registries and shipped files here do not call the mechanism.
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp` (`pm-mcp-server`): the shipped domain records with `domains.index`, the shipped records' build test with the fixture projects of the label check (D8), the native-image registration of every catalogue and the `pm-e2e` load; the review routes it to the operator separately, because the assembly has no orchestrator epic.
- Waits outside (R23): none for the start. PLAN-CL-93 may land before or after this plan; whichever lands second reads the other's record types at its verify-first and registers the three catalogues with the mechanism (a one-line descriptor each); the operator checks the order by hand.
- The closed `ProjectEnrolment.BuildSystem` enum, `ArgumentCheck`'s argument checks (they stay compiled) and the `BuildSystem`-keyed `DefaultTemplates` port keep their shape beyond what deliverable 3 names.
- Operator decisions owed (R07): none. Settled by the orchestrator (confidence 90, R13): `format_version` stays 1 and the descriptor change is in place. If the operator wants a bump, deliverable 1 changes at its outline.
- ADR rule (R11): next free number at outline time, renumbered against `origin/main` before finalize; never assume a number.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` and `pm-runtime` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` and `-pl pm-runtime -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: the descriptor schema has no `language_servers`, `enabled` or `kit` member and `additionalProperties: false` (`pm-core/src/main/resources/de/planmarshall/core/domain/domain-descriptor-v1.schema.json`, `format_version` const 1 at `:45`); `DomainDescriptorValidator` holds the compiled sets `BUILD_SYSTEMS`, `EDGE_RESOLVERS` and `DOMAIN_VERBS` (`:100-109`), has the two static entry points `validate(byte[], String)` and `validate(JsonNode, String)` with no ids handed in (`:191`, `:201`), and `FORMAT_VERSION = 1` (`:50`).
  - verdict: corroborated | checked_at: be01375cbe70dc1b89e9d1dac08398e7d9ed3c0a | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: no such member in the schema (grep 0); validator lines read at :50,:100-109,:191,:201
- OBSERVED: no package `de.planmarshall.core.catalogue` or `core.buildsystem` exists in `pm-core` (`ls pm-core/src/main/java/de/planmarshall/core`: analysis, architecture, build, config, discovery, domain, findings, id, log, profile, queue, recipe, role, service, spi, store, text, toon); no `catalogues/` resource directory and no `build-system-v1.schema.json` or `language-server-v1.schema.json` exists in either module's resources.
  - verdict: corroborated | checked_at: be01375cbe70dc1b89e9d1dac08398e7d9ed3c0a | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: package listing read; PLAN-CL-93 (closure epic, staged) creates `core.catalogue` and `catalogues/review-bots.json` and `providers.json`
- OBSERVED: the build-log parser is chosen by a `switch` over `ProjectEnrolment.BuildSystem` (`pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildOutputParser.java:170`); the module discovery maps descriptor file names to a build system at `ModuleDiscovery.java:98-99` and dispatches by `switch` at `:292-297` and `:477-481`; the default discovery templates of `maven` and `gradle` are compiled at `DiscoveryTemplates.java:40-44`, keyed by the closed enum (`ProjectEnrolment.java:281-290`; wrappers `:175-179`); `fact-module-discovery.schema.json:21` closes `build_systems` to six names.
  - verdict: corroborated | checked_at: be01375cbe70dc1b89e9d1dac08398e7d9ed3c0a | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: BuildOutputParser.java:170-172, ModuleDiscovery.java:98-99,292-297,477-481 and DiscoveryTemplates.java:40-44 read
- OBSERVED: `DefaultTemplates` is an interface ported by the caller (`pm-runtime/src/main/java/de/planmarshall/runtime/job/DefaultTemplates.java:26`) that no class implements in `pm-runtime`; `VerifiedJob.java:46-51` has the template sources `enrolled` and `compiled_default`, set at `ArgumentCheck.java:163` and `:171`; `job-record.schema.json` has no template-source member.
  - verdict: corroborated | checked_at: be01375cbe70dc1b89e9d1dac08398e7d9ed3c0a | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: VerifiedJob.java:46-51 and ArgumentCheck.java:163,171 read; template source absent from job-record.schema.json per the review's own read, which the plan re-reads at deliverable 3
- OBSERVED: the enrolment holds the language-server binding keyed by a `language_id` pattern (`ProjectEnrolment.java:97`, `languageServers` at `:86,:122`, record `LanguageServer(executablePath, sha256, args)` at `:813`); no class of `runtime.enrolment` or `runtime.lsp` proposes an executable from the `PATH`.
  - verdict: corroborated | checked_at: be01375cbe70dc1b89e9d1dac08398e7d9ed3c0a | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: ProjectEnrolment.java:86,97,122,813 read; the `lsp` package holds LspClient, LspException and PoolLanguageClient only
- OBSERVED: the validator reads `optionals` per profile (`DomainDescriptorValidator.java:336-337`) and `promote_optional_skills_to_default` per applicability rule (`:448`); nothing ties an optional skill to a technology and no build check of shipped labels exists.
  - verdict: corroborated | checked_at: be01375cbe70dc1b89e9d1dac08398e7d9ed3c0a | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: :336-337 and :448 read; no technology member and no label check in the validator or the test tree
- Settled (orchestrator, 2026-12-15, over 70 %): the new package `catalogue-records` (not a task of a package a sibling plan closes), and R13 over the review's "bump" (see Plan parameters).
  - verdict: corroborated | checked_at: be01375cbe70dc1b89e9d1dac08398e7d9ed3c0a | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: PLAN-AR-08 closes domain-extensions-and-architecture and PLAN-AR-11 closes build-parsers-and-gate-honesty (WS-01 and WS-03 charters); standing-rules.md R13 read

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/domain/DomainDescriptorValidator.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/DomainDescriptor.java`
- `pm-core/src/main/resources/de/planmarshall/core/domain/domain-descriptor-v1.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/config/config-domains.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainDescriptorValidatorTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DomainDescriptorSchemaParityTest.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/ShippedLabelsCheck.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/domain/ShippedLabelsCheckTest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/buildsystem/package-info.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecord.java` (new; names at outline)
- `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecordValidator.java` (new; names at outline)
- `pm-core/src/main/java/de/planmarshall/core/buildsystem/BuildSystemRecords.java` (new; names at outline)
- `pm-core/src/main/resources/de/planmarshall/core/buildsystem/build-system-v1.schema.json` (new)
- `pm-core/src/main/resources/catalogues/build-systems.json` (new)
- `pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemRecordValidatorTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/buildsystem/BuildSystemRecordsParityTest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryParsers.java` (new; names at outline)
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscovery.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryTemplates.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/fact-module-discovery.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/discovery/ModuleDiscoveryTest.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/DiscoveryTemplatesTest.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/job-record.schema.json`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildOutputParser.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildLogParsers.java` (new; names at outline)
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/DefaultTemplates.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/RecordDefaultTemplates.java` (new; names at outline)
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/VerifiedJob.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildOutputParserTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ArgumentCheckTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/VerifiedJobRecordsTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/lsp/LanguageServerRecord.java` (new; names at outline)
- `pm-runtime/src/main/java/de/planmarshall/runtime/lsp/LanguageServerRecordValidator.java` (new; names at outline)
- `pm-runtime/src/main/java/de/planmarshall/runtime/enrolment/LanguageServerProposal.java` (new; names at outline)
- `pm-runtime/src/main/resources/de/planmarshall/runtime/lsp/language-server-v1.schema.json` (new)
- `pm-runtime/src/main/resources/catalogues/language-servers.json` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/lsp/LanguageServerRecordValidatorTest.java` (new)
- `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/LanguageServerProposalTest.java` (new)
- `pm-core/doc/developer/core-domain.adoc` [append]
- `pm-core/doc/developer/core-discovery.adoc` [append]
- `pm-core/doc/developer/core-buildsystem.adoc` (new)
- `pm-runtime/doc/developer/runtime-job.adoc` [append]
- `pm-runtime/doc/developer/runtime-lsp.adoc` [append]
- `pm-runtime/doc/developer/runtime-enrolment.adoc` [append]
- `pm-core/doc/adr/core-domain/NNN-the-descriptor-is-validated-whole-against-the-registries-handed-in.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-buildsystem/NNN-the-build-system-is-a-record-and-its-parsers-are-looked-up-by-id.adoc` (new; number at outline, R11)
- `pm-runtime/doc/adr/runtime-lsp/NNN-the-language-server-is-a-record-and-its-executable-is-proposed-not-resolved.adoc` (new; number at outline, R11)
- `doc/specification/domain-extensions/07-catalogues.adoc` [append]
- `doc/specification/store-schemas/10-job-and-lesson-records.adoc` [append]
- `doc/implementation-watch/domain-extensions.adoc` [append]
- `doc/implementation-watch/kits.adoc` [append]
- `doc/plans/catalogue-records.adoc` (new)
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]

Fixture documents and descriptors live below `pm-core/src/test/resources/` and `pm-runtime/src/test/resources/` and are written for the test (the outline lists each file when it creates it; R19 allows a new fixture file beside its test).

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java` (the closed `BuildSystem` enum and the `LanguageServer` binding are read, not changed), the `pm-core/src/main/java/de/planmarshall/core/catalogue/` package and `catalogues/review-bots.json` of PLAN-CL-93, `pm-core/src/main/resources/META-INF/native-image/`, `pom.xml`.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/discovery/PyprojectParser.java` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/IgnoredPathSource.java` [append]
- OBSERVED: `doc/specification/domain-extensions/03-module-discovery.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-AR-09
- Waits outside this epic: none for the start (R23; see Standing Constraints for the order with PLAN-CL-93).
- Sibling plans: PLAN-AR-09 adds `uncovered_changes` to `job-record.schema.json`, which deliverable 3 also edits, hence the edge. PLAN-AR-03 has landed (#985); PLAN-AR-16 (the documentation-verbs leftovers) changes `DomainNarrowing`, `DomainDetector` and `WorkspaceDiscoveryContext` and shares `core-domain.adoc` with deliverable 1, an append on both sides. PLAN-AR-08 reads `ModuleDiscovery` and `DiscoveryTemplates`, which deliverable 3 changes, so the two are not parallel on those files. PLAN-AR-11 changes `runtime.job` settlement and `VerifiedJob` neighbours; deliverable 3 re-reads `VerifiedJob.java` at the head before it edits it.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-15-catalogue-records-and-parser-registries.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
