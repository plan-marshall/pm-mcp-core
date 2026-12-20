# Landing Analysis: PLAN-AR-22 — The catalogue records, leftovers of PLAN-AR-15

epic: pm-mcp-core-architecture
workstream: WS-04
pr: #1108 (merge `e7d79169194dc38f82aac7a2389502832fc2c287`, on `origin/main`, merged 2026-12-19T22:19:37Z)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-20 from the inbox message `rb-ar-22-catalogue-records-leftovers-001.md` (a runbook-lane landing, stamped 2026-12-19T22:33:34Z, harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`), after verifying each claim against git, the CI abstraction and the provider. A claim of the lane is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1108 is `merged` at `e7d791691` (`ci pr view`: merged, merge commit as stated), an ancestor of `origin/main`; 82 files, +2170/-603: `pm-core` (`buildsystem`, `catalogue`, `discovery`, `domain`, `store`, `config`) and `pm-runtime` (`lsp`, `job`, `enrolment`, `catalogue`) sources and tests, the two `resource-config.json` registrations, five specification files, the ADRs and guides of six packages, the watch, traceability and owed-outside files and `doc/plans/README.adoc`. The lane reports `deliverables_done=4` of 4, every Done-when "met as written".

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 Native-image registration of the catalogues and schemas, the guard, the owed row | shipped-modified: (a), (b), (d) built; (c) is built on a false premise, the four registered schemas are loaded by no production class and the schemas production does load stay unguarded (L1-5, D-3) | `resource-config.json` of `pm-core` and `pm-runtime`; both `CatalogueNativeImageTest` classes; `owed-outside.adoc` |
| D2 The optional-skill technology rule, the skill key grammar, the caller-supplied registries | shipped-modified: (a) rests on a false spec premise and rewrote the specification (L1-6); (b) one pin reported as test-first; (c) built | `DomainDescriptorValidator.checkTechnologyDetectionRule`, `ShippedLabelsCheck.check(Path, Set, Set)`, `DomainDescriptorRefusal.Reason` |
| D3 Closed id sets tied to real definitions, grammars, `mvnd`, forbidden flags | shipped-modified: (a) partly built, three ties compare a set with itself (D-2); (d) built with a regression (D-1); (b), (c), (e), (f) built | `DomainDescriptorSchemaParityTest.java:193`, `ModuleDiscovery.java:566` |
| D4 Template provenance, language-server proposal, `enabled`, install hint | shipped-modified: (c) holds for the build-system and domain accessors and not for the language-server ones (D-10); (a), (b), (d) built | `BuildSystemRecords.java:160-190`, `DomainCatalog.java:55-57`, `LanguageServerRecords.java`, `LanguageServerProposal` |

## Three-Layer Analysis

The landing was read on three layers — the spec, the deliverable trace and the merged code — by one read-only leaf (`execution-context-level-3`, resolved on the `orchestrator.analyze` surface), and the orchestrator re-read the points recorded below as `re-read` at their `file:line` at the merge commit (`git show e7d791691:path`). The reading is **by reading, no build, no test run, no write**: what only a run could show is tagged `not shown by reading`, never left as clean.

- **Dispatch:** one read-only leaf per landing — reason: 82 files over two modules and four deliverables with some twenty lettered conditions is the depth the dispatch rule exists for. The spec and the lane's narrative reached it as plain data copies outside `.plan/`; the leaf reported that two of its `git grep` calls printed lines from tracked `.plan/orchestrator` files and said it used none of that text as evidence. It did not open the progress or log files, so every evidence-order claim of the narrative (test-first, mutation-after) is taken from the narrative's own text.
- **Verdict:** layer 1 findings — 17 (1 major refuting, L1-6 refuting the wording, 5 minor or info refuting); layer 2 findings — 11 false or unborne statements and 5 partly built items; layer 3 findings — 1 regression (major), 2 further majors (one test tautology, one guard scope), 9 minor, 5 info.
- **Re-read by the orchestrator at the merge commit:** `ModuleDiscovery.java:70-80,138-144,549-575,668-680,1147-1155` and the parent's `reactor.names("pyproject", ...)` (L3 D-1); `DomainDescriptorRegistries.java:56,58`, `DomainDescriptorValidator.java:123,127` and `DomainDescriptorSchemaParityTest.java:193` (D-2); the grep of both `src/main` trees for the four schema names (L1-5, D-3); the ADR citations of `job-runtime/04-` and `03-confinement-and-environment.adoc` against the directory listing; the `pm-workflow` count of the merge diff; the `README.adoc` diff and the watch file list; `git diff` of the two specification files. The remaining `checked` rows are the leaf's.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | `pm-core`'s `resource-config.json` lists `review-bots.json` only | checked | refutes (minor) | `server-templates.json` was already listed at the parent |
| L1-2 | the static initialisers of `ModuleDiscovery`, `DiscoveryTemplates` and `BuildOutputParser` read `build-systems.json`, and `BuildSystemRecords` throws when it is absent | checked | confirms | `ModuleDiscovery.java:~103-107`, `DiscoveryTemplates.java:39`, `BuildOutputParser.java:34` |
| L1-3 | the guard carries `OWED_OUTSIDE = List.of("catalogues/build-systems.json")` | checked | confirms | the parent's `CatalogueNativeImageTest.java:~38,53` |
| L1-4 | the guard "fails at the head for the unregistered `language-servers.json`" | checked | refutes (minor) | only `pm-core`'s guard existed and `language-servers.json` lives in `pm-runtime`; no `pm-runtime` guard existed |
| L1-5 | D1(c): the four schemas (`build-system-v1`, `language-server-v1`, `domain-descriptor-v1`, `job-record`) are "loaded by classpath name" by validators or static initialisers | checked | refutes (major) | no class under `src/main` of either module loads any of the four (re-read: the grep finds Javadoc mentions, the `resource-config.json` lines and the schema files); the schemas production does load by classpath name are `EnrichmentFile.java:94,440`, `ModuleDiscoveryFact.java:60,222`, `SanityTeamFiles.java:83,86,594`, `ConfigFileReader.java:79-87`, `CompiledDefaults.java:54-57`, `CorpusValidator.java:304-305` (leaf) |
| L1-6 | D2(a): the Kits specification "derives the technology from the placement"; the lane built that rule and the orchestrator re-read it | checked | refutes the wording (not the meaning) | the parent's `kits/01-items-and-registry.adoc` said an optional skill's technology is "the one its applicability rule detects when the rule promotes it, or a narrower technology declared beside it"; `domain-extensions/01-four-axis-architecture.adoc` said "the one the applicability rule that promotes it detects or a narrower `technology` of its per-skill record"; the merge diff rewrites both to "the descriptor's own when the descriptor is a technology (`kit.technology`, whose applicability rules are that technology's detection rule), and otherwise a narrower technology its `kit.skills.<name>` record declares" (re-read, word diff). The new wording is the orchestrator's own Q3 paraphrase of 2026-12-19 (`epic.md` Decisions), which the spec carried as if the specification held it; the two readings are close in meaning, and the lane changed a shared specification text without being asked |
| L1-7 | the checker `checkOptionalSkillTechnologies` and the four named pin tests already exist | checked | confirms | `DomainDescriptorValidator.java:436-468`, `DomainDescriptorValidatorTest.java:772,787,824,833` |
| L1-8 | `ShippedLabelsCheck` takes its registries from the descriptors and classifies by `detail().contains("the optional skill")` | checked | confirms | `ShippedLabelsCheck.java:~129-132,158,165` |
| L1-9 | `CANONICAL_VERBS`, `COMPILED_LOG_PARSERS`, `BUILD_SYSTEMS`, `EDGE_RESOLVERS`, `DOMAIN_VERBS` sit beside their validators, asserted against literals | checked | confirms | the parent's tests |
| L1-10 | D3(a) ties `DOMAIN_VERBS` "against `BuildSystemRecords.ids()`, `DiscoveryParsers.ids()` and the language-server catalogue" | checked | refutes (minor) | `DOMAIN_VERBS` has no counterpart in that list; the language-server catalogue is in `pm-runtime` and cannot be read from `pm-core` tests |
| L1-11 | `DiscoveryParsers.Parser.parseOutput` and `CoverageParsers.parse` are never called in `src/main` | checked | confirms | no `.parseOutput(` call at the parent |
| L1-12 | `ArgumentCheck.java:171` labels every fallback `release` and no path sets `machine` | checked | confirms | `source = TemplateSource.RELEASE;` |
| L1-13 | HYPOTHESIS: an operator record `mvnd` files modules under `maven` | checked | confirms | `DiscoveryParsers` hard-coded the four wire ids; the diff threads the record id |
| L1-14 | HYPOTHESIS: a relative PATH entry resolves against the daemon's working directory | checked | confirms | the parent's `LanguageServerProposal`: `Path.of(entry).toAbsolutePath().normalize()` |
| L1-15 | D3(c) (duplicate globs refused) with D3(d) (`mvnd` with glob `pom.xml`) | checked | refutes (minor) | the two are in tension: `mvnd` and the shipped `maven` cannot coexist in one catalogue, and a disabled record still claims its glob (`BuildSystemRecords.java:113-127`) |
| L1-16 | the Provenance says PLAN-AR-19 "is running" and the Dependencies section says it "has landed" | checked | refutes (info) | spec-internal |
| L1-17 | "each code claim fails at the head with a failing run id" | not_shown_by_reading | none | the logs are not readable by the leaf |

**Layer 1 verdict:** findings — 17; 9 confirm, 7 refute (L1-5 major; L1-6 refutes the wording of the premise, not its meaning), 1 not shown by reading. The premise of L1-6 came from the orchestrator's own Q3 paraphrase, and the lane changed two shared specification texts to match it: an operator decision (below).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|----------------------------------|---------|
| D1 | `resource-config.json` (both), `CatalogueNativeImageTest` (both), `owed-outside.adoc:1156-1158` | the `pm-core` guard reads the real listing and the real registration by path and fails for a new unregistered file; the `pm-runtime` control exercises only the pure helper `unregistered()`; `pm-runtime` has no stale-include test | (c) the schema registration is inert; the `SCHEMAS` lists are hand-kept literals (D-3) | checked, shipped-modified |
| D2 | `DomainDescriptorValidator.checkTechnologyDetectionRule`, `ShippedLabelsCheck.descendsFrom`, `kit.skills` grammar, `ShippedLabelsCheck.check(Path, Set, Set)` | `sameShortNameInTwoDomainsDoesNotCollide` is a pin, reported test-first (the parent keyed skills by domain already, `ShippedLabelsCheck.java:191-203`); every test but `registriesComeFromTheCaller` reads its registry through `skillsIn(directory)`, the scan D2(c) removed | the Kits specification rewrite; the orphan check compares short names across domains | checked, shipped-modified |
| D3 | `DomainDescriptorSchemaParityTest`, `BuildLogParsersTest.compiledLogParserIdsAreTheCatalogueSet`, `BuildSystemRecordValidator`, `JobRecord.BUDGET_KEY_PATTERN`, `ModuleDiscovery.Catalog.idForFamily` | three ties compare a set with itself (D-2); `canonicalVerbsAreTheConfigurationBuildVerbs` compares one `BUILD_VERB` object with itself; `templateKeysAreReadInStableOrder` passes by chance about one time in six | `RESERVED_IDS` is a third literal untied to `BUILD_SYSTEMS`; the language-server tie is not built | checked, partly built |
| D4 | `DefaultTemplates`, `LanguageServerProposal`, `BuildSystemRecords` accessors, `DomainCatalog.of`, `INSTALL_HINT_PATTERN` | `startsWithGuardRefusesEscapingPath` reaches the guard through a package-private call only; the narrative's `ModuleDiscoveryCatalogueTest` has no test of a disabled record | `LanguageServerRecords.ids()` and `records()` still list a disabled record | checked |

False or unborne statements of the landing (leaf, the first three re-read):

- **L2-1 (re-read)** the narrative's "six `pm-workflow` test files remain in the PR as commit `e11ef2eee`": the merge diff holds no `pm-workflow` path (count 0, 82 files); the commit exists locally and is not an ancestor of the merge. Same shape as the AR-18 statement.
- **L2-2 (re-read)** ADR runtime-enrolment/008 cites `doc/specification/job-runtime/04-confinement-and-environment.adoc` and ADR runtime-job/034 cites `.../03-confinement-and-environment.adoc`; neither exists (the directory holds `01-pipeline-and-subprocesses.adoc`, `02-confinement-and-environment.adoc`, `03-parsers-and-gates.adoc`).
- **L2-3 (re-read)** `doc/plans/README.adoc` flips `catalogue-records` from `open` to `done` and keeps the row's link and the package file, against Project Setup (`project-setup.adoc:96`); the spec's Expected Surface named the `domain-extensions.adoc` watch append and `kits.adoc` was changed instead (`PM-WATCH-EXT-47` not updated).
- **L2-4** ADR core-domain/009 Context repeats the premise ("the earlier wording contradicted the specification"); the parent's wording was less precise, not contradictory, and the lane rewrote the Kits and four-axis specification wording to the code rule (L1-6).
- **L2-5** ADR core-buildsystem/003's title "honoured by every consumer" and the narrative's `ModuleDiscoveryCatalogueTest` evidence for `enabled` are unborne (D-10).
- **L2-6** the `BuildLogParsers` Javadoc says no production code branches on the result's `testCounts()`; `BuildLogParsers.java:219` and `ChangeLedgerRowStep.java:350,604` branch on `ParsedBuild.testCounts()`. The leaf could not settle which type the sentence means.
- **L2-7** `sameShortNameInTwoDomainsDoesNotCollide` is reported test-first with a failing run; it passes at the parent (pin).
- **L2-8** the new sealed permits of `LanguageServerProposal` carry no owed-outside row for the assembly callers, although ADR runtime-enrolment/008 says "callers switch exhaustively"; the guides of `core.discovery`, `core.store` and `core.build` do not name the changed behaviour.
- **L2-9 (process, from the narrative)** CodeRabbit reviewed `3768c44ac` and `85b5b4e4b` only; the later code commits `2396797ff` (which carries `Catalog.idForFamily`, the site of D-1) and `c6e5b1e33` were never re-reviewed; the lane's reading ("no re-trigger required under `review_complete_after_handling`") conflicts with the spec's re-trigger rule after the last code commit.
- **L2-10 (record only)** no `verify -Pcoverage` figure for `pm-runtime` is reported although the spec requires the branch ratio of 0.80 to be stated; test-first and mutation-after evidence cannot be shown by reading (the logs sit under `.plan/`).

**Layer 2 verdict:** findings — 11 false or unborne statements (L2-1 to L2-10 above, with the last two process or record-only) and 5 partly built items; no Done-when marked met lacks code.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| D-1 | `ModuleDiscovery.java:566`, constant `:75`, `idForFamily:138-144` (re-read) | a uv-workspace member with a declared pytest test root that contains a `pyproject.toml` fixture | `idForFamily("pyproject.toml")` matches no record (the shipped `discovery` value is `pyproject`) and returns its argument, so `reactor.names("pyproject.toml", ...)` is always false (the members are keyed by the record id; the parent asked `names("pyproject", ...)`); `isBelowPyprojectTestRoot` is then false and the fixture is discovered as a module; no test covers it (`launcherRecordIdHonoursTestRoots` is Maven only); the defect entered in `2396797ff`, a commit no review read. The code is read; the effect is inferred, not run | major |
| D-2 | `DomainDescriptorRegistries.java:56,58`, `DomainDescriptorSchemaParityTest.java:193` (re-read) | an edit of `DOMAIN_VERBS` or `ARCH_GATE_ENGINES` | `compiled` assigns the registry from the same constants, so the equality cannot fail; the arch-gate comparison is enum-derived on both sides; D3(a) is partly built | major (layer 2) |
| D-3 | both `CatalogueNativeImageTest.SCHEMAS`, `pm-core` `resource-config.json` (re-read) | a schema read by production at run time and absent from the literal list | the guard cannot fail for the schemas production loads; the registered four are read by tests only; the native effect is not shown by reading | major |
| D-4 | `DomainCatalog.java:55-57`, `chainOfAParent:136-146` (leaf) | a disabled domain that is the `additive_to` parent of an enabled one | `IllegalArgumentException` "names no held parent": one switch-off fails the whole catalogue | minor |
| D-5 | `BuildSystemRecords.java:113-127` (leaf) | a disabled record's glob | it still claims the glob; an operator record cannot take `pom.xml` while the shipped `maven` exists | minor |
| D-6 | `BuildSystemRecordValidator` glob check `:237-247` against `ModuleDiscovery.Catalog.isDescriptor` (leaf) | glob `*.csproj` | validates and never discovers (exact file-name match) | minor |
| D-7 | `BuildSystemRecordValidator.rejectForbiddenFlag` `:~381-393` (leaf) | canonical template arg `-fae`, `-fn`, `-ff` | the prefix rule refuses them; the specification's list and `ArgumentCheck` agree | info |
| D-8 | `ModuleDiscovery.Catalog.idForFamily` (leaf) | two enabled records of one `discovery` family | only the first record's id gets the test-root handling | minor |
| D-9 | `DiscoveryParsers`, `DomainDescriptorValidator.BUILD_SYSTEMS` (leaf) | operator record `mvnd` | module facts carry `mvnd`; a descriptor cannot name it in `when.build_system` (compiled set) | minor, inferred |
| D-10 | `LanguageServerRecords.ids()/records()` (leaf) | a record with `enabled: false` | it still feeds `DomainDescriptorRegistries.languageServers`, so a descriptor can name a disabled server | minor |
| D-11 | `LanguageServerRecordValidator.INSTALL_HINT_PATTERN` (leaf) | a hint with a TAG-block character (U+E0000 to U+E007F) | accepted; the pattern is BMP-only | minor |
| D-12 | schema `install_hint.pattern` (leaf) | a hint ending in `\n` | `$` may match before the final terminator; schema and validator differ | minor, not shown by reading |
| D-13 | `LanguageServerProposal.resolveWithin:~210` (leaf) | a bare name | the `startsWith` guard is dead in production because `findExecutable` refuses separators and `..` first | info |
| D-14 | `ShippedLabelsCheck.validateDescriptors` (leaf) | a technology descriptor refused for an empty rule list | it is dropped, so later checks cascade into spurious `technology_ecosystem` and `provides_missing` violations (the old code kept it checked) | minor, inferred |
| D-15 | `DomainDescriptorValidator.checkKitSkillsListed` (leaf) | `kit.skills.x` where another domain's skill shares the short name | the orphan passes | info |
| D-16 | `ModuleDiscovery.Catalog.of:~113` (leaf) | the enabled check | a dead branch after the accessor filter | info |
| D-17 | `ArgumentCheck.java:~292,297`, `BuildOutputParser`, two tests (leaf) | n/a | inline fully qualified names against the Code Standards | info |

**Layer 3 not shown by reading:** the native-image effect of D-3, the schema/validator difference of D-12, and the discovered-module effect of D-1 and D-9 (a test run decides them).

**Layer 3 verdict:** findings — 17 (D-1 regression, D-2 and D-3 major; D-4, D-5, D-6, D-8, D-9, D-10, D-11, D-12, D-14 minor; D-7, D-13, D-15, D-16, D-17 info); not shown by reading — 3.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Dependency Rules | no `pom.xml` edit, no new dependency | conforms | no `pom.xml` in the diff; `pm-runtime` depends on `pm-core` only |
| CLAUDE.md Module Documentation | the developer documentation of the packages a plan changes | deviates (minor) | the guides of `core.discovery`, `core.store`, `core.build` were not updated although their code changed |
| CLAUDE.md Code Standards | assertion messages of 20 to 60 characters | conforms | a scan of the added assertions found no value out of range |
| CLAUDE.md Code Standards | no AAA comments, no Mockito, no new hand-written fake | conforms | lambda `DefaultTemplates` ports reused |
| CLAUDE.md Code Standards | test data from generators, a literal only where it is the contract | deviates (minor) | `"mvnd"`, `"app"`, `"fixture"`, `"ghost"` are data, not contract |
| CLAUDE.md Code Standards | fully qualified names inline | deviates (info) | D-17 |
| CLAUDE.md Build Rules | `verify -Pcoverage` minimum | not_shown_by_reading | no figure for `pm-runtime` reported |
| Project Setup (`project-setup.adoc:96`) | a done row keeps no link and the package file is deleted | deviates | L2-3 |
| Spec R14 / the spec's own rule | re-trigger the required reviewer after the last code commit | deviates | L2-9 |
| Tool usage | shell reads where a dedicated tool fits | deviates (self-reported) | the narrative lists `find .github`, `grep`, `head`, `shasum` reads |

## Minors kept here (no deliverable)

Which severities stay in this record is the `default` profile's decision (**Handling leftovers**: "minors and infos stay in the landing record"); R22 point 1 agrees. What the profile admits is carried by PLAN-AR-26.

| Finding | Severity | File:line |
|---------|----------|-----------|
| D-5 a disabled record still claims its glob | minor | `BuildSystemRecords.java:113-127` |
| D-6 a wildcard glob validates and never discovers | minor | `BuildSystemRecordValidator.java:237-247` |
| D-7 the prefix rule refuses `-fae`, `-fn`, `-ff` (matches the specification) | info | `BuildSystemRecordValidator.java:~381-393` |
| D-9 a descriptor cannot name an operator record in `when.build_system` | minor | `DomainDescriptorValidator.BUILD_SYSTEMS` |
| D-11 the install-hint pattern is BMP-only | minor | `LanguageServerRecordValidator.INSTALL_HINT_PATTERN` |
| D-12 the schema `$` may match before a final line terminator (not shown) | minor | `language-server-v1.schema.json` |
| D-13 the `startsWith` guard is dead in production | info | `LanguageServerProposal.java:~210` |
| D-17 inline fully qualified names | info | `ArgumentCheck.java:~292,297` |
| L1-1, L1-4, L1-10, L1-15, L1-16 spec-premise minors | minor | (Layer 1) |
| L2-1 the `pm-workflow` statement; L2-10 the missing coverage figure | record only | (Layer 2) |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; recorded as an unobserved fact, not a zero). `plugin_version` is `unknown` too.
- Anomalies: the lane's first overbroad local verification (`-Dtest=!EpicWorktreeTest`) failed 21 `BuildGuardsIT` fixture tests because `-Dtest` overrode the surefire selection and was not used as evidence; Sonar reported 23 new code smells at `85b5b4e4b`, fixed in `2396797ff`; `CatchAuditAdrTest` failed twice from the moved `ModuleDiscovery.ignoredPaths` catch line and was re-derived; the local full `verify` was red only on the untouched `pm-provider-git` `EpicWorktreeTest.deletedWorktreeRecreated` (`ALREADY_EXISTS`, reproduced on the base). The completeness check reports the landing incomplete: `total_tokens` and `plugin_version` are `unknown`.

## Routing and Merge Behavior

- Review: required reviewer `coderabbit` (qualifying reviews of `3768c44ac` and `85b5b4e4b`); `sourcery` refused (the PR exceeds its diff limit). The lane reports 0 unresolved threads, 0 body findings, `merge_allowed`. Re-read by the orchestrator at 2026-12-20 with `runbook_lane review-gate --pr-number 1108 --required-reviewer coderabbit`: `unresolved_review_threads=0`, `review_body_findings_total=0`, `merge_allowed: true`, `all_handled` — equal to the landing's numbers. The two code commits after the last review are L2-9; `review_body_findings_handled` is not re-verified (the progress file is not readable here).
- CI/merge: through the merge queue as `e7d791691`, head `c6e5b1e33`; full CI (Maven Build Java 25/27, Integration Tests, SonarCloud) green per the lane.
- Halt-answer provenance: no operator question was asked ("None asked", narrative section 6); the guard is `none on this harness (unenforced)`, so no "all kept" claim is made.
- Sonar: the landing says `sonar_open_new_issues=0`, gate `ok`. Re-read: `gate-status` for PR 1108 reports `OK` (new coverage 94.8, new duplication 0.0) and `read_open_issues` returns `undecidable` (`head_revision_unavailable`, analysed revision `c6e5b1e33`, the lane's head), so the open count is **not re-verified**, not a difference.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-22 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-AR-22 --field pr --value 1108`
- [x] row `landing` stamped — `landings/PLAN-AR-22.md`
- [x] row `plan_marshall_plan_id` stamped — `ar-22-catalogue-records-leftovers`
- [x] epic.md narrative reconciled against the queue rows (Shipped line, the AR-15 defect entry retired, the AR-22 findings entry, the incomplete-landing defect, the operator decision)
- [x] PLAN-AR-26 staged (WS-04, five deliverables) and its five observed claims persisted as `corroborated`
- [x] resume anchor updated in `resume_anchor.md`, with the operator decision
- [x] `queue-view.md` regenerated

## Follow-Ups

The routing applied is R22 point 3 and the `default` plan profile: a layer-3 defect is reported to the operator in the same turn and never fixed inline; a major, a false claim and a test that cannot fail become a deliverable; minors stay in this record.

- **PLAN-AR-26** (new, WS-04, `catalogue-records-second-leftovers`, staged, five deliverables): 1 the pyproject test-root lookup (D-1, D-8, D-16); 2 the ties that compare a set with itself and the pins reported as test-first (D-2, L1-10, L2-7); 3 the native-image registration of schemas the code loads (L1-5, D-3); 4 the `enabled` flag for every consumer (D-4, D-10, D-14, D-15 and the unborne evidence); 5 the statements: the Kits placement rule (operator decision), the two wrong ADR citations, the `BuildLogParsers` sentence, the plan index, the watch, the owed row and the guides (L1-6, L2-2 to L2-6, L2-8). No staged plan held the location; none asked.
- **Operator decision (R07), carried to `handle-open` before PLAN-AR-26 is emitted:** the lane rewrote `doc/specification/kits/01-items-and-registry.adoc` and `doc/specification/domain-extensions/01-four-axis-architecture.adoc` so that the technology of an optional skill is the descriptor's own where the descriptor is a technology, else the one its `kit.skills.<name>` record declares. The wording before was looser ("the one its applicability rule detects when the rule promotes it, or a narrower technology declared beside it"). My Q3 decision of 2026-12-19 paraphrased the rule in the new words as if the specification already held them: that was the orchestrator's imprecision, now corrected in `epic.md`. Keep the rewrite as a clarification, or restore the earlier wording and make the code follow it? The kit epic's `PLAN-KIT-05` reads these labels, so the answer is the operator's.
- Owed outside (R24), to `plan-marshall-mcp`: the native build of `pm-mcpd` against the catalogue registrations (D-3), the `DefaultTemplates` port change, the `LanguageServerProposal` switch for the new permits, and the existing PLAN-AR-15 assembly rows.
- Landing completeness: `total_tokens` and `plugin_version` unknown, recorded as an Open Defect in `epic.md`.
