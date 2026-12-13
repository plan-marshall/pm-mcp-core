# Landing Analysis: PLAN-AR-12 — Module discovery confined, its module set decided, its snapshot written as the derived fact

epic: pm-mcp-core-architecture
workstream: WS-02
pr: #876 (merge commit 147c62098e6f93ca5bc6c7f693f67f2e79b49ae2, on `main`)

> Landing record for one shipped plan. Written by `analyze` from the inbox message `rb-ar-12-module-discovery-hardening-and-fact-001.md`, corroborated against git, the PR and the merged code. Profile: `default`.

## Deliverable Fidelity vs Spec

Corroborated first: PR #876 is `merged` with merge commit `147c6209` (`ci pr queue-state`: `pr_state merged`, merge-group run `49016209172` concluded `success`), an ancestor of `origin/main`; `runbook_lane review-gate --pr-number 876` re-reads `unresolved_review_threads 0`, `review_body_findings_total 0`, `review_body_findings_handled 0` — equal to the landing's facts. One narrative inconsistency: the prose says "4 body findings" were fixed while the facts block and the provider read say `0` (the provider counts the findings still carrying no disposition; the prose counts all). Not a difference of the facts. `inbox landing-check`: `complete: false`, missing `total_tokens` and `plugin_version` (both `unknown`: the harness reports no token total and the lane did not measure the plugin version). Folded into the existing Open Defect of the incomplete landings.

Surface delta (`landing-check --declared-paths --realized-paths`, base `origin/main` at `22b33623`): declared 17, realized 25, `expansion_detected`. Added (12): `doc/Traceability.adoc`, `doc/plans/domain-extensions-and-architecture.adoc` (repo-mandated bookkeeping), `09-derived-facts-and-build-timings.adoc`, ADR `core-discovery/005` (the declared `NNN`, numbered at finalize), `DocumentationScan.java`, `PyprojectParser.java`, `ThirdPartyTrees.java` (new), `fact-module-discovery.schema.json`, `ConfinedFilesTest.java` (new), `DiscoveryFixtures.java`, `DocumentationScanTest.java`, `SkillLoadingAxisTest.java`. Missing (4): `DerivedFactKinds.java`, `DerivedFactStore.java` (read-only by the spec), `ModuleDiscoverySnapshot.java`, ADR `004`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 every read of the crawl confined and bounded | shipped-as-specified | `ConfinedFiles.readBounded` (`ConfinedFiles.java:84-109`, re-read) is the only `Files.newInputStream` of the package; callers `MarshallPluginScan`, `DocumentationScan`, `ModuleDiscovery`; link tests in `MarshallPluginScanTest` (`refusesSymlinkedMarketplace`), `ModuleDiscoveryTest` (descriptor, document, plugin manifest), `ConfinedFilesTest`; `DocumentationScanTest` builds 2049 documents so the `MAX_FILES` cut is observable |
| D2 the module set decided by a stated rule | shipped-modified | `ModuleDiscovery.isModule` (reactor, then build-output rule, then ancestor descriptors), `reactorMembers` for Maven, Gradle, npm and pyproject, `ThirdPartyTrees` for `pyvenv.cfg` and `node_modules`; `ModuleDiscoveryTest.ModuleSetRule` holds the Done-when cases; the rule is stated once at `03-module-discovery.adoc:58`. "A vendored tree" is not implemented: the specification defines only `node_modules` and `pyvenv.cfg` (L1-4, L2-3) |
| D3 the snapshot written as the derived fact `module_discovery` | shipped-modified | `ModuleDiscoveryFact.write` goes through `DerivedFactStore.refresh` with `input_digest` = the descriptor tree hash; `ModuleDiscoveryFact.kinds()` builds the registry and registers the kind — **not** `DerivedFactKinds`, which the spec named and which only documents an instance registry (L1-1); `ModuleDiscoveryFactTest` reads the stored value back and validates it; parent and coordinates of a Maven child, a descriptor hash per module, a second write with an unchanged tree keeps `derivedAt` |
| Added, unplanned | — | `PyprojectParser` also catches `UncheckedIOException` (harmless hardening); `09-derived-facts-and-build-timings.adoc` redefines `input_digest` (see L2-4) |

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only. The orchestrator re-read at `file:line`, at the merge commit, the points marked **re-read**; every other point is the leaf's reading and is recorded as an **unverified lead**.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for, and one landing's read must not share context with another's.
- **Verdict:** layer 1 findings (2 minor premise gaps, plus 2 minors on the spec's own text); layer 2 findings (6 minor); layer 3 findings (**1 major**, ~9 minor, 1 not shown by reading).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| none | `MarshallPluginScan` read `marketplace.json` unconfined and `ConfinedFiles` held only `canonicalUnder` at the base | checked (leaf) | confirms | `MarshallPluginScan.java:128,134` at `fc58134d` |
| none | the module set was every descriptor at any depth minus eight names; no class wrote `module_discovery`; `refresh` skips an unchanged digest | checked (leaf) | confirms | `ModuleDiscovery.java:95`; `DerivedFactStore.java:164,305-317` |
| L1-1 | D3 asks for the value schema to be registered in `DerivedFactKinds`; the class is an instance registry whose Javadoc says no concrete kind is registered in production code and each kind registers when it lands, so the Expected Surface entry was dead and the lane rightly left it untouched | checked (re-read) | refutes | `DerivedFactKinds.java:25-33` |
| L1-2 | D2 Done-when "each case fails on the any-depth crawl" is false for two cases: a `package.json` with no ancestor is a module on the any-depth crawl too, and `node_modules` was already skipped by name | checked (leaf) | refutes | `ModuleDiscoveryTest.java:489` |
| L1-3 | The spec's `descriptor tree hash` now has two meanings: `03-module-discovery.adoc:61` still says the hash covers every file a job reads, while the digest covers the module-set descriptors and the two manifests | checked (leaf) | refutes | `03-module-discovery.adoc:61` |
| L1-4 | D2 names "a vendored tree" as third-party; the specification defines no such tree, so it could not be implemented | checked (leaf) | refutes | `03-module-discovery.adoc:64` |
| L1-5 | D3 premise "the digest is cheap, so the skip check needs no crawl" is not realised: `write` takes a finished crawl and the digest is computed from the same walk, so the skip saves only the JSON build and validation | checked (leaf) | refutes | `ModuleDiscoveryFact.java:90` |

**Layer 1 verdict:** findings — 4, all minor. The layer-1 verdicts are **not persisted** by `corpus set-verdict`: the spec these claims belong to is archived in this same reconciliation (item 8), so no prep-ready read will consume them.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `ConfinedFiles.java:84-109` | `MarshallPluginScanTest`, `ModuleDiscoveryTest` link cases, `ConfinedFilesTest` | the narrative "the confinement test fails when a class opens a file around `ConfinedFiles`" is only partly borne: `ReadGuard` is a source-text regex that misses `FileChannel.open`, `RandomAccessFile`, static-imported `Files` methods and `Files.walk`, and depends on the surefire cwd | checked (leaf) |
| D1 | size bound | `refusesAnOversizedFile` passes while either of the two guards is intact (`sizeWithin`, `read`); no test pins the per-call-site bounds | — | checked (leaf) |
| D2 | `ModuleDiscovery.java:232-310` | `ModuleSetRule` | "a vendored tree" not implemented (follows the specification, not the deliverable's wording) | checked (leaf) |
| D3 | `ModuleDiscoveryFact.java:75-90` | `ModuleDiscoveryFactTest` | the narrative "descriptor_hash per module required" is not borne by the schema: `module.required` is `module_id, build_systems, path, facts` and only `descriptor_tree_hash` is required; the per-module hash is enforced by the `DiscoveredModuleFacts` constructor and a test (re-read) | checked (re-read) |
| none | `09-derived-facts-and-build-timings.adoc:120` | — | undeclared and substantive: it redefines `input_digest` to fit the code, and leaves `03-module-discovery.adoc:61` inconsistent (L1-3) | checked (leaf) |

**Layer 2 verdict:** findings — 5 minor. The other undeclared files each trace to a deliverable (D1 reads, D2 third-party skip and pyproject reactor, D3's new required builder fields); the declared surface was incomplete, nothing else is unexplained. "Test-first" and "failing at `106e1848`/`76ded854`" are run-only and **not shown by reading**; the lane's own base-sha evidence names its logs.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ModuleDiscovery.java:316-318` (`mavenMembers`, re-read) | `pom.xml` with `<modules><module>/</module></modules>` (or `/..`): `base.resolve("/")` is the filesystem root, `normalize()` keeps it, `declared.getFileName()` is `null` | `NullPointerException` out of `mavenMembers`; only `DescriptorParseException` is caught (`:302`), so `discover()` throws instead of reporting a diagnostic — a hostile descriptor aborts the whole crawl | **major** |
| L3-2 | `MarshallPluginScan.java:367-369` vs `ModuleDiscovery.java:888-891` (re-read) | a bundle or documentation root that resolves to the project root (`marketplace.json` `plugins[0].source` of `..`) | `MarshallPluginScan.repositoryPath` returns `""` where `ModuleDiscovery.repositoryPath` maps it to `.`; the empty path reaches `DiscoveredModuleFacts.requireText` and `IllegalArgumentException` escapes `discover()`; pre-existing at the base | minor |
| L3-3 | `MarshallPluginScan.java:161-164`, `ModuleDiscovery.java:618` (leaf; the missing `try/catch` re-read at `:615-640`) | an unreadable `skills/` or `agents/` directory of a bundle | the `skeleton()` fallback lists the same directories and throws again; `marshallPlugins` has no `try/catch` (unlike `documentation()`), so one unreadable bundle directory aborts the crawl | minor |
| L3-4 | `MarshallPluginScan.java:260-261` (leaf) | a skill directory symlinked outside the root | dropped silently, where `markdownPackages` and the directory check report a diagnostic; D1 says refused *with a diagnostic*; no test | minor |
| L3-5 | `ConfinedFiles.java:86-109` (re-read) | a local writer swaps the canonical file or a parent for a symlink between `toRealPath` and `newInputStream`; the same bytes are read twice (`marketplace.json`, `plugin.json`), so the hashed bytes can differ from the parsed bytes | check-then-use, no `NOFOLLOW_LINKS` on the final component, no post-open identity check; needs a local writer racing the crawl | minor |
| L3-6 | `DocumentationScan.java:196-202` (re-read) | more than `MAX_FILES` documents; an unreadable subdirectory | `MAX_FILES` bounds the result, not the work (walks, canonicalises and sorts every file, then `subList`), and the truncation is silent with no diagnostic; one unreadable subdirectory fails the whole scan | minor |
| L3-7 | `ModuleDiscovery.java:863` (leaf) | a rule or extractor change, or PLAN-AR-13's new fields | `input_digest` has no derivation-version component and omits excluded descriptors and directory-derived facts, so a stored fact stays `current` after the rule changes until a descriptor byte changes | minor |
| L3-8 | `ModuleDiscovery.java:166,688,696,701`, `MarshallPluginScan.java:276,305` (leaf) | any root or I/O failure | absolute filesystem paths and raw `IOException` text reach the persisted `diagnostics[].message`; `module_discovery` is not operator-only, so it is model-facing and machine-specific | minor |
| L3-9 | `ModuleDiscovery.java:793` (leaf) | duplicate coordinates; a POM whose declared parent is itself | `parent` is the module whose coordinate equals the child's declared `<parent>`, first-wins, not the aggregating reactor parent that `DiscoveredModuleFacts.java:34,47,92` and the schema describe; cycles are possible | info (read by AR-06 and AR-08) |
| L3-10 | `ModuleDiscovery.java:193,342-351,667` (leaf) | a large tree with many build-output descriptors | resource bounds are per file only: every descriptor, `build/out/target` ones included, is read into memory before the rule decides; no cap on count or depth | not shown by reading |

**Layer 3 not shown by reading:** L3-10 — how large the resource use gets on a real tree needs a run. The rest of the leaf's minors (reactor edge cases the rule does not model: Maven `<modules>` inside `<profiles>`, npm negated globs, case-insensitive filesystems; `ModuleDiscovery` is 1008 lines of mixed responsibilities; stale Javadoc of `ModuleDiscoverySnapshot` and `DiscoveryDiagnostic`) are kept in the table below.

**Layer 3 verdict:** findings — 1 major (L3-1), 8 minor, 1 info, 1 not shown by reading.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | `@NullMarked` on every production package; absence as `Optional`; no generic `Exception` catch or throw; Lombok `@Builder` at 4+ components, `@UtilityClass` for static-only classes; no logger or `System.out` in the package | conforms | `discovery/package-info.java:30`; `domain/package-info.java:34`; `DiscoveredModuleFacts` (11 components) carries `@Builder` |
| CLAUDE.md § Code Standards | test doubles are EasyMock; no new hand-written fake | conforms | `ModuleDiscoveryFactTest` mocks `LockManager`/`LockTransaction` |
| CLAUDE.md § Code Standards | test data from `cui-test-generator`; a literal only where it is the contract | deviates | no new discovery test uses `Generators`; fixture names, artifact ids and `LIMIT=1024` are literals without a contract note (the pre-existing tests share the pattern, which CLAUDE.md says is not a precedent) |
| ref-code-quality / java-core | SRP and class size; Javadoc accuracy | deviates | `ModuleDiscovery.java` is 1008 lines mixing the walk, four reactor parsers, glob matching, id assignment, hashing and plugin/document merging; `ModuleDiscoverySnapshot` and `DiscoveryDiagnostic` Javadoc no longer describe their use |

## Minors kept here (no deliverable)

Per the `default` profile, minors and infos stay in the landing record and are not separately chased. Every layer-1, layer-2 and layer-3 minor above stays here: L1-2 to L1-5, the five layer-2 minors, L3-2 to L3-9, and the leaf's reactor-edge-case, class-size and stale-Javadoc notes. The lane's own accepted follow-ups (removed descriptor-less Gradle include not in the digest — operator Q4; a `SecureDirectoryStream` follow-up for the TOCTOU; workspace-membership O(n²); descriptor bytes retained through the pass) are the same population as L3-5, L3-10 and L3-7.

## Metrics and Anomalies

- Tokens: `unknown` — the `opencode` harness reports none; recorded as unobserved, never as zero.
- Duration: not measured by the lane.
- Anomalies: the lane's own rule breaks — five `grep -n` over build logs, two `ls`, two chained diagnostic calls, all read-class shell operations the guard-less harness (`guard: none`) did not refuse. Self-review hit the 3-round limit; the operator chose a confirmation round 4. One narrative inconsistency on the number of body findings (above).

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed at four heads; 35 inline findings and 4 body findings, all handled and every thread resolved (`review-gate` re-read: 0 unresolved, 0 body findings undisposed). `sourcery` (optional) was refused on its monthly quota until 2026-12-21; not gating. The re-read counts equal the landing's, so no difference to classify under the landing-payload spec.
- CI/merge: merged through the merge queue as `147c6209`; the merge-group run succeeded. The full reactor `verify` is red locally on pre-existing macOS failures reproduced on `main`; CI on Linux is green.
- Sonar: `sonar_open_new_issues 0`, `quality_gate_status ok`, `open_issue_rules none` — as claimed; no measured read of this analysis contradicts it.
- Collision observed: none with a running plan. The footprint touches `03-module-discovery.adoc`, `core-discovery.adoc`, `core-domain.adoc` and `Traceability.adoc`, which AR-02, AR-03, AR-06, AR-07, AR-08 and AR-13 declare; `corpus declaration-currency` reports those overlaps as expected, and `ModuleDiscoveryFact.java` overlaps AR-13 by design (AR-13 depends on this plan).

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-12 --status shipped`
- [x] row `pr` stamped — `876`
- [x] row `landing` stamped — `landings/PLAN-AR-12.md`
- [x] row `plan_marshall_plan_id` stamped — `ar-12-module-discovery-hardening-and-fact`
- [x] epic.md narrative reconciled (queue annotations, Open Defects, Watches)
- [x] defects opened: L3-1 (NPE on a hostile `<module>`); recurrence on the incomplete-landing defect
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

Routing applied per `standards/plan-profiles/default.md` (Handling leftovers): no follow-up became a spec without the operator's word.

- **L3-1 (major, layer 3)** — reported to the operator in the same turn; not fixed inline. Recorded as an Open Defect in `epic.md`; becomes a fix plan only on the operator's word. The code is `ModuleDiscovery.mavenMembers`, which PLAN-AR-13 and PLAN-AR-06 read around.
- **L3-9 (`parent` semantics)** — recorded as a Watch for PLAN-AR-06, PLAN-AR-08 and PLAN-AR-13: they read `parent` as the declared-parent coordinate match, not the aggregator, and must guard against a cycle.
- **L3-7 (digest without a derivation version)** — recorded as a Watch for PLAN-AR-13, which adds `job_facts` and the outcome of a job to the same fact: after its landing a stored fact stays `current` until a descriptor byte changes.
- **L1-3 (`03-module-discovery.adoc:61`)** — recorded as a Watch; PLAN-AR-02 and PLAN-AR-13 edit that file and can correct the sentence in the same edit.
- **Owed outside (R24)** — the call of `ModuleDiscoveryFact.write` from `setup.discover-modules` and the composition that registers `ModuleDiscoveryFact.kinds()` (plan-marshall-mcp); the concept and user documentation of module discovery (plan-marshall-documentation). Already recorded in the Watch of the discovery jobs.

## Addendum 2026-12-13 (operator's standing rule for leftovers, R22 s3)

- L3-1 (the `NullPointerException` on a module of `/`) is placed in PLAN-AR-02 deliverable 5 (staged, same package `core.discovery`); PLAN-AR-13 is started and cannot take it.
- The minors of this record stay here; none is a leftover under R22 point 1.

