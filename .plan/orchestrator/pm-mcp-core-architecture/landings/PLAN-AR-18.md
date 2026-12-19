# Landing Analysis: PLAN-AR-18 — The architecture queries, leftovers of PLAN-AR-08 and PLAN-AR-15

epic: pm-mcp-core-architecture
workstream: WS-01
pr: #1100 (merge `8165b13ec59aefdc49de86de6ff2cbe3a8d9c568`, on `origin/main`, merged 2026-12-19T18:35:44Z, its parent `f0c60d421` is the land #1104)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-19 from the inbox message `rb-ar-18-architecture-queries-leftovers-001.md` (a runbook-lane landing, stamped 2026-12-19T18:49:26Z, harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`), after verifying each claim against git, the CI abstraction and the provider. A claim of the lane is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1100 is `merged` at `8165b13ec` (`ci pr queue-state`: no queue entry, merge group run 50524501409 completed with success), an ancestor of `origin/main`; 48 files, +3082/-577 (net against its parent): `core.architecture` (`EnrichmentFile`, `PathAttributionMerge`, the schema), `core.discovery` (`ModuleDiscovery`, `ModuleGraph`, `ImpactClosure`, `ArchitectureQueries`, `FileNeighbours`, `OwningModule`, `QueryResult`, `DiscoveryParsers`), `core.build.IgnoredPathSource`, the eight `core.domain` edge resolvers, their tests and fixtures, and the guides, ADRs, specifications, watch, traceability and owed-outside register. The lane reports `deliverables_done=5` of 7 and marks every lettered item "met" except D1(c) and D3(e), "not met as written".

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 The enrichment file: secure read, closed schema, one reader | shipped-modified: the no-follow claim is neither proved nor reworded (L2-1); the schema-parity and guard claims are overstated (L2-2, L2-3) | `EnrichmentFile.java:318,344,385,390`; `EnrichmentFileSecureReadTest`, `EnrichmentFileSchemaParityTest`, `EnrichmentFileReaderArchTest` with `EnrichmentSecondReaderFixture` |
| D2 Schema alignment, the repository-wide test module, the command order, the empty impact request | shipped-as-specified; the spec's order premise was false at the parent and no returned value changed (L1-1) | `DeriveVerification.COMMAND_ORDER` (`DeriveVerification.java:56-61`, not in the diff); `ArchitectureQueriesImpactDriftTest.refusesAnEmptyImpactRequest`; ADR core-discovery/011 |
| D3 Overview serialisation, indeterminate on a failed resolver, the unknown adjacent module, the refused build map | shipped-as-specified; the edge resolver list is now reflective (L3-1) | `ArchitectureQueriesOverviewTest`, `ArchitectureQueriesGraphTest`, `EdgeDerivationAxisTest`; `EdgeDerivationAxis.java:77-90` |
| D4 Linear layers, sentinel selection, long `./` runs, path refusals | shipped-as-specified for the named paths; `transitiveReverseDependents` stays O(waves x edges) (L3-3) | `ModuleGraph`, `ImpactClosureTest`, `PathAttributionMergeTest`, `DeriveVerificationTest` |
| D5 Tests of the derived plan and of the shared route precedence | shipped-modified: (b) fails only with high probability, (c) guards one API (L2-5) | `DeriveVerification.java:152`, `DeclarativeBuildSystemAxisBTest.java:218,244` |
| D6 Reactor-only discovery: excluded fixture reactors, nested roots, a throwing or null source, case variants | shipped-as-specified in code; the statements about the seam are false in part (L2-7, L2-8) | `ModuleDiscovery.java:130-141,214-222,470-558`, `ModuleDiscoveryReactorOnlyTest`, `IgnoredPathSource.java` |
| D7 Listing-sourced verification, complete listings, one ownership algorithm, one provenance vocabulary | shipped-modified: the ownership algorithm is one for one overload only (L2-6), the provenance vocabulary is broken in the same landing (L2-9) | `ImpactClosure.java:96-103,143`, `ArchitectureQueries.java:231,630` |

## Three-Layer Analysis

The landing was read on three layers — the spec, the deliverable trace and the merged code — by one read-only leaf (`execution-context-level-3`, resolved on the `orchestrator.analyze` surface), and the orchestrator re-read the points recorded below as `re-read` at their `file:line` at the merge commit (`git show 8165b13ec:path`). The reading is **by reading, no build, no test run, no write**: what only a run could show is tagged `not shown by reading`, never left as clean.

- **Dispatch:** one read-only leaf per landing — reason: 48 files across five packages against seven deliverables and some forty lettered conditions is the depth the dispatch rule exists for. The spec and the lane's narrative reached it as plain data copies outside `.plan/`; the leaf did not open the progress or log files, so every evidence-order claim of the narrative (test-first, mutation-after) is taken from the narrative's own text.
- **Verdict:** layer 1 findings — 4 (minor); layer 2 findings — 11 (three of them record only); layer 3 findings — 6 (1 major, 4 minor, 2 info) and 3 not shown by reading.
- **Re-read by the orchestrator at the merge commit:** `EdgeDerivationAxis.java:68-92` and its diff, `ModuleGraph.java:340-352`, the `META-INF` listing of `pm-core`; `EnrichmentFile.java:66-74,312-322,340-346,380-394`; `IgnoredPathSource.java:30-40` at the parent; the diff stat for any `pm-workflow` path; `ArchitectureQueries.java:488-500,625-633`; `ImpactClosure.java:96-103`; `PathAttributionMerge.java:55-60,250-268`; `core-architecture.adoc:197-200`; `ModuleDiscovery.java:204-222`; ADR 035 line 139; the spec's line 41. The remaining `checked` rows are the leaf's (the test line ranges are approximate; the test bodies the leaf skimmed are named in its notes).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | D2(c) premise: the base comparator ordered MODULE before WHOLE_TREE | checked | refutes | `VerificationPlan.java:44` is the `Scope` enum (MODULE first), not a comparator; the ranking is `DeriveVerification.COMMAND_ORDER` (`:56-61`, WHOLE_TREE first), not in the diff; the lane's reading (no returned value changed) is right |
| L1-2 | D6(d) names the change of `ignoredPaths()` to `throws IOException` as a compile-level change of this plan | checked | refutes | `IgnoredPathSource.java:37` at `f0c60d421` already declares it (re-read) |
| L1-3 | the spec says "Five deliverables, the cap of a plan staged from scratch" and lists seven, with D6 and D7 as stubs and their Done-whens in one detached paragraph | checked | refutes | spec line 41 (re-read) |
| L1-4 | the blanket clause "each code claim fails at the head with a failing run id" | checked | refutes | cannot be met by pin-only items whose code was already right (D1 a, c, e; D3 e; D4 d); this produced `deliverables_done=5` |

**Layer 1 verdict:** findings — 4, all minor; no premise blocks the landing. The layer-1 claims of the spec's Claim Labels carry their verdicts already; L1-1 refutes the D2(c) premise recorded in the spec and persists nothing further (the spec is archived with this landing).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `EnrichmentFile.java:244,306,318-345,380-434` | `EnrichmentFileSecureReadTest` cannot detect a dropped no-follow option (L2-1) | the "fails when the reader does not know a property" claim (L2-2) | checked, with findings |
| D2 | `DeriveVerification.java:56-61`, `ImpactClosure.java` | `guideOrderTableMatchesComparator` pins the guide table, reads it relative to the process directory | none | checked |
| D3 | `EdgeDerivationAxis.java`, `ArchitectureQueries.java` | the named tests | none | checked |
| D4 | `ModuleGraph.java`, `PathAttributionMerge.java` | `computesAChainLinearly`, `selectsTheSentinelLinearly` | none | checked |
| D5 | `DeriveVerification.java:152`, `DeclarativeBuildSystemAxisBTest.java:218` | (b), (c) can pass despite the defect (L2-5) | none | checked, with findings |
| D6 | `ModuleDiscovery.java:130-141,214-222` | `ModuleDiscoveryReactorOnlyTest` | the statements of the seam (L2-7, L2-8) | checked, with findings |
| D7 | `ImpactClosure.java:96-103`, `ArchitectureQueries.java:231,630` | `ImpactClosureTest`, `ArchitectureQueriesOverviewTest` | the ownership and vocabulary claims (L2-6, L2-9) | checked, with findings |

- **L2-1 (major, re-read)** D1(a) "secure no-follow read proved or reworded" is neither: `read` resolves the path to its real path (`EnrichmentFile.java:318`) and re-opens that real path through the secure stream (`:344`, `:385`, `:390`), so no test can make `NOFOLLOW_LINKS` decide anything and dropping it passes every test of `EnrichmentFileSecureReadTest` (leaf). The Javadoc (`:66-73`), the guide and ADR core-architecture/007 still say a component replaced by a link after the containment check is refused; that behaviour is unexercised. Only the no-`SecureDirectoryStream` refusal is proved (a jar file system). The matched control for the symlinked `.marshall` directory is missing for the inside-root case (leaf). PLAN-AR-25 deliverable 2(a), (b).
- **L2-2 (minor)** the ADR, the guide and the parity-test Javadoc say a property added to the schema fails the build when the reader does not know it; the reader derives properties, types, enum, required and items from the schema (`EnrichmentFile.java:404-434`, leaf), so a new property is always known, and the parity test fails only for a new keyword the reader ignores that a sample violates; the generated samples never do. PLAN-AR-25 deliverable 2(c).
- **L2-3 (minor)** the narrative's "Hypothesis 2 refuted" is wrong as stated: `JsonValue.parse` (`JsonValue.java:137`, leaf) opens `StrictJson.factory()`, a Jackson factory with its default read constraints, and the spec asked to confirm or refute at that factory; the Jackson version and limit were not read. Not shown by reading. PLAN-AR-25 deliverable 2(d). Also `INVALID_PATH` is reachable only through a mock `Path` and the public `relativePath(module)` is unvalidated (leaf). Deliverable 2(e).
- **L2-4 (minor)** the narrative marks D1(a), D1(b), D1(e), D2(a) and D4(d) "met" with evidence order `none`, and D1(c) and D3(e) "not met as written" for the identical evidence; `deliverables_done=5` is neither the strict nor the lenient count (leaf). Recorded here; no deliverable.
- **L2-5 (minor)** the two guards of the plan see only their own API: `EnrichmentFileReaderArchTest` (`:46`) flags the reader's own constants and `relativePath`/`read` calls, not a second reader with its own literal path nor `repositoryWideTestModuleOverride` callers (`ImpactClosure.java:171`); `DeclarativeBuildSystemAxisBTest` (`:218,244`) flags direct calls of `BuildMapRoute.claims` only. D5(b)'s `ordersTheDerivedPlan` fails only with high probability (the plan is a `HashSet` of records hashed with enum identity hashes, `DeriveVerification.java:152`). PLAN-AR-25 deliverable 4.
- **L2-6 (false claim)** D7(d) "one ownership algorithm" and ADR core-discovery/011 ("a path claim can move a whole-tree test to the claimed module") hold for the four-argument selection only; the two- and three-argument overloads and `isRepositoryWideTestModule` build `OwningModule` with an empty `AttributionTable` (`ImpactClosure.java:96-103`, re-read). PLAN-AR-25 deliverable 3(c). The public four-argument method carries no Javadoc (`:143`, leaf; 3(f)).
- **L2-7 (false claim, re-read)** the Javadoc (`IgnoredPathSource.java:23-24`), the guide (`core-discovery.adoc` near `:52`) and the owed-outside row state the change of `ignoredPaths()` to `throws IOException`, which this landing did not make (`:37` at the parent). The register row also omits the removal of the public two-argument `ModuleDiscovery.discover` (`ModuleDiscovery.java:130-141` has the three-argument form), a source break for the assembly that the guide states. PLAN-AR-25 deliverable 3(a), (b).
- **L2-8 (false claim, re-read)** `core-architecture.adoc` (`:199`) says `normalizeSpelling` "trims"; the normalizer preserves significant whitespace (`PathAttributionMerge.java:250-267`; `core-discovery.adoc` near `:437` and ADR core-discovery/008 say so). PLAN-AR-25 deliverable 3(d).
- **L2-9 (false claim, re-read)** D7(c) "one provenance vocabulary" is broken in the same landing: `whichModule` puts the free-text refusal diagnostic into the source slot of a provenance row (`ArchitectureQueries.java:630`) and `FILE_LISTING_INCOMPLETE_REASON` (`:231`) fuses the closed id with prose. PLAN-AR-25 deliverable 3(e).
- **L2-10 (record only, re-read)** the narrative says eight `pm-workflow` files were touched by formatter rewrites; the merge diff contains no `pm-workflow` path (`git diff --stat f0c60d421 8165b13ec`, count 0), so a commit of the branch changed them and the squash absorbed it, or the statement is wrong. Every other changed file is explained by a deliverable or a review fix (`DiscoveryParsers`, six resolver classes, `ConfigFileKindPinTest`, `ModuleDiscoveryTest`, `ModuleDiscoveryFactTest`, ADR 035, ADR core-discovery/011 and the new test and fixture classes are not on the spec's Expected Surface and are explained).
- **L2-11 (record only)** test-first and mutation-after evidence cannot be shown by reading: the failing-run logs and mutants sit under `.plan/`, and the leaf did not open them. The cited failing-run commit of D1(d) `3521338fc` is the land #1097, the base of the branch before the queue rebased it onto `f0c60d421`.

**Layer 2 verdict:** findings — 11 (L2-1 to L2-11; L2-4, L2-10 and L2-11 record only).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `EdgeDerivationAxis.java:77-90`, `ModuleGraph.java:348` (re-read) | any edge query over a workspace of N modules | `all()` reflects over `getPermittedSubclasses()` and `getDeclaredConstructor().newInstance()` for eight permits, and `edgesKnownFor` calls it once per module: about 8N reflective constructions per query for `allEdgesKnown`, `graph`, `neighbours`, `impact` and `fileNeighbours`; `pm-core` registers resources only for the native image (`META-INF/native-image/de.planmarshall/pm-core-catalogues/resource-config.json`), and CLAUDE.md says a class's native-image metadata travels with its module; in the native `pm-mcpd` an unregistered constructor becomes the `IllegalStateException` of `instantiate` (`:88-90`) on every edge query. The native effect is not shown by reading; the missing metadata and the per-module cost are | major |
| L3-2 | `ArchitectureQueries.java:493` (re-read, leaf) | `impactFootprint(emptyList)` or a footprint of unowned paths | no seeds, yet a successful closure of the repository-wide test modules plus a derived plan: the defect D2(d) fixed only for `impact` (`:466-469`) | minor |
| L3-3 | `ModuleGraph.java:316` (leaf) | a 10,000-module chain | `transitiveReverseDependents` is O(waves x edges) with a full edge scan per wave, about 10^8 steps per impact; D4(a) fixed `layers()` only and the guide's linear sentence covers the repository-wide selection only | minor |
| L3-4 | `PathAttributionMerge.java:58` (re-read) | a tracked file `a:b/x` | `DRIVE_LETTER` `^[A-Za-z]:.*$` rejects every first segment of the form `<letter>:`, a valid POSIX name; the claim is dropped and the path reported unverified | minor |
| L3-5 | `ModuleDiscovery.java:491-493,556-558` (leaf) | a module under `Build/`, `Out/`, `Target/` or `Fixtures/` on a case-sensitive tree | excluded unless a reactor names it; the guide documents case-insensitive matching, so it is stated behaviour | minor |
| L3-6 | `ImpactClosure.java:168`, `EnrichmentFile.java:265-271` (leaf) | a refused enrichment file (subject mismatch, malformed, wrong member type) | falls back to the suffix convention silently; the impact answer's provenance names the override but not its refusal; ADR core-discovery/011 states it as intended | info |
| L3-7 | `ModuleDiscovery.java:214-222` (re-read) | the new `catch (IOException \| RuntimeException)` | ADR 035 (`:139`) says each of the 29 sites "carries a `@SuppressWarnings` with its reason"; the method carries one for another rule (`java:S2583`) and the catch a rewrite-recipe comment: a nit, not a false claim | info |
| L3-8 | `ModuleDiscovery.java:420,497-500,525` (leaf) | a large monorepo | `exclusion`/`isModuleDescriptor` recurse without a memo, `reactorOnlyTree` runs several times per descriptor and re-parses the pyproject test roots per ancestor probe; cost not shown by reading | minor, not shown |
| L3-9 | `ArchitectureQueriesImpactDriftTest.java:402,405`, `ImpactClosureTest.java:80`, `ArchitectureQueriesGraphTest` (leaf) | a loaded CI runner | three- and ten-second wall-clock bounds over 250,000 paths or 10,000 modules; flake risk not shown by reading | info, not shown |

**Layer 3 not shown by reading:** the native-image effect of L3-1 (the native build of `pm-mcpd` in `plan-marshall-mcp` decides it; PLAN-AR-25 labels it a HYPOTHESIS), L3-8 and L3-9.

**Layer 3 verdict:** findings — 6 (L3-1 major, L3-2 to L3-5 minor, L3-6 and L3-7 info); not shown by reading — 3 (the native effect of L3-1, L3-8, L3-9). A "no defect found" read: `EnrichmentFile`'s module-id grammar equals the discovery-emitted ids (`^[A-Za-z0-9][A-Za-z0-9_.-]{0,56}$`, `:244`) and the numeric `format_version` spellings `1.0` and `1e0` agree with the schema's `const: 1` through a `BigDecimal` comparison (`:503-505`).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | absence is `Optional`, never a `@Nullable` return | conforms | `@Nullable` only on parameters and record components; `EnrichmentFile` returns `Optional` |
| CLAUDE.md Code Standards | a record of four or more components carries `@Builder` | conforms | `WhichModule`, `SchemaNode` |
| CLAUDE.md Code Standards | `package-info` with `@NullMarked` per production package | conforms | no new production package in the diff |
| CLAUDE.md Code Standards | every public type documented | deviates (minor) | `ImpactClosure.java:143`, the public four-argument `repositoryWideTestModules`, has no Javadoc |
| CLAUDE.md Code Standards | no Mockito or Hamcrest, no new hand-written double | conforms | EasyMock; `EnrichmentSecondReaderFixture` and `AxisBPrivateCopyFixture` are negative controls of the guards |
| CLAUDE.md Dependencies | no new dependency or plugin; pre-1.0 no shims | conforms | no `pom.xml` in the diff; the two-argument `discover` and the production `IgnoredPathSource` factories removed outright |
| CLAUDE.md Build Rules | native-image metadata of a class travels with its module | not_shown_by_reading | `EdgeDerivationAxis.all()` reflects; no reflect-config in `pm-core` (L3-1) |
| CLAUDE.md Code Standards | assertion messages of 20 to 60 characters | not_shown_by_reading | the messages read were in range; two tests append runtime values |
| CLAUDE.md Code Standards | test data from `cui-test-generator`; a literal only where it is the contract | conforms | `Generators.letterStrings`; literals are fixture paths, wire codes and JSON documents |
| Spec PLAN-AR-18 R10 | each code claim fails at the head with a failing run id | deviates | D1 (a, b, c, e), D2(a), D3(e), D4(d) are order `none` by the narrative's own record; D5 (a to c) are mutation-after; the blanket clause is unsatisfiable for pin-only items (L1-4) |

## Minors kept here (no deliverable)

Which severities stay in this record is the `default` profile's decision (**Handling leftovers**: "minors and infos stay in the landing record"); R22 point 1 agrees. What the profile admits is carried by PLAN-AR-25.

| Finding | Severity | File:line |
|---------|----------|-----------|
| L3-2 `impactFootprint` of an empty or all-unowned footprint answers a successful closure | minor | `ArchitectureQueries.java:493` |
| L3-3 `transitiveReverseDependents` is O(waves x edges) | minor | `ModuleGraph.java:316` |
| L3-4 `DRIVE_LETTER` rejects every `<letter>:` first segment | minor | `PathAttributionMerge.java:58` |
| L3-5 case-insensitive exclusion of `Build`, `Out`, `Target`, `Fixtures` (documented) | minor | `ModuleDiscovery.java:491-493` |
| L3-6 a refused enrichment file falls back silently (stated as intended) | info | `ImpactClosure.java:168` |
| L3-7 the ADR 035 sentence against the new catch | info | `ModuleDiscovery.java:214-222` |
| L3-8 the unmeasured cost of `reactorOnlyTree` (not shown) | minor | `ModuleDiscovery.java:420` |
| L3-9 the wall-clock bounds of the linearity tests (not shown) | info | `ArchitectureQueriesImpactDriftTest.java:402` |
| L2-4 the inconsistent accounting of unmet clauses; L2-10 the `pm-workflow` statement; L2-11 unverifiable test-first claims; L1-3 and L1-4 the spec's own size and blanket clause | record only | (see Layers 1 and 2) |

## Metrics and Anomalies

- Tokens: `unknown` (the lane measured none; recorded as an unobserved fact, not a zero). `plugin_version` is `unknown` too.
- Duration: the first failing run is stamped 2026-12-19 13:23 and the merge 18:35:44Z, about 5.2 hours of wall time over seven deliverables.
- Anomalies: executor skew at the start (`0.1.2266` against `0.1.2304`), answered by the operator-approved regeneration; the first Maven build failed on the Sonar quality gate (12 issues, fixed) and the second on `pm-runtime` `CatchAuditAdrTest` after merging new `main` (ADR 035 row drift, fixed); three self-review rounds and three CodeRabbit rounds; the local full `verify` red only on untouched `pm-provider-git` `EpicWorktreeTest.deletedWorktreeRecreated` (`ALREADY_EXISTS`, host-local), CI green on the merged head. The completeness check reports the landing incomplete: `total_tokens` and `plugin_version` are `unknown`.

## Routing and Merge Behavior

- Review: required reviewer `coderabbit` (qualifying reviews at `d70e29e63`, `78b9722db`, `0053bfcdf`); `sourcery` refused (the PR exceeds 150,000 diff characters). The lane reports 0 unresolved threads, 0 body findings, `merge_allowed`. Re-read by the orchestrator at 2026-12-19T19:00Z with `runbook_lane review-gate --pr-number 1100 --required-reviewer coderabbit`: `unresolved_review_threads=0`, `review_body_findings_total=0`, `review_body_findings_handled=0` (complete), `merge_allowed: true`, `all_handled` — equal to the landing's numbers, so no difference needs a time classification. The lane says the gate's parser read 0 body findings for the summary layout while it dispositioned each body finding by hand in its progress file; `review_body_findings_handled` is **not re-verified** (the progress file is not readable here). The lane declined three CodeRabbit comments with reasons (a direct-I/O ArchUnit guard, a generated suffix-list single source, reflective query invocation); the declined guard is the L2-5 limit.
- CI/merge: through the merge queue as `8165b13ec` on top of the land #1104, PR head `d47338360`; merge-queue run 50524501409 green.
- Halt-answer provenance: one operator question was asked and answered (the executor-skew regeneration, "Regenerate, then continue"); it is not a halt answer; the guard is `none on this harness (unenforced)`, so no "all kept" claim is made.
- Sonar: the landing says `sonar_open_new_issues=0`, gate `ok`. Re-read: `gate-status` for PR 1100 reports `OK` (new coverage 83.4, new duplication 0.8) and `read_open_issues` returns `undecidable` (`head_revision_unavailable`; analysed revision `d47338360`, the lane's head), so the open count is **not re-verified**, not a difference.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-18 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-AR-18 --field pr --value 1100`
- [x] row `landing` stamped — `orchestrator queue --set-row PLAN-AR-18 --field landing --value landings/PLAN-AR-18.md`
- [x] row `plan_marshall_plan_id` stamped — `ar-18-architecture-queries-leftovers` (the lane name the sender `rb-ar-18-architecture-queries-leftovers` carries)
- [x] epic.md narrative reconciled against the queue rows (Shipped line, the AR-08 and AR-15 defect entries retired, the AR-18 findings entry, the incomplete-landing defect)
- [x] PLAN-AR-25 staged (WS-01, four deliverables) and its five observed claims persisted as `corroborated` through `corpus set-verdict`
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated

## Follow-Ups

The routing applied is R22 point 3 and the `default` plan profile (`standards/plan-profiles/default.md`, **Handling leftovers** and **Creating plans**): a layer-3 defect is reported to the operator in the same turn and never fixed inline; a major, a false claim and a test that cannot fail become a deliverable; minors stay in this record.

- **PLAN-AR-25** (new, WS-01, `architecture-queries-second-leftovers`, staged, four deliverables): 1 the edge resolver list built once and registered or listed for the native image (L3-1); 2 the enrichment reader's no-follow, parity, depth and path claims exercised by tests that can fail (L2-1, L2-2, L2-3); 3 the statements of the Javadoc, guides, ADRs and the register against the code (L2-6 to L2-9, L1-2); 4 the two guards and the order test that can fail for the defect they name (L2-5). No staged plan held the location (PLAN-AR-22 is running and is not appended to; PLAN-AR-23 holds `core.build` baseline work, PLAN-AR-24 `core.domain.documentation`), so one specialised leftover plan, none asked, no design question owed.
- Owed outside (R24), to `plan-marshall-mcp`: the native build of `pm-mcpd` against the resolver list (L3-1), and the recompile for the removed two-argument `discover` (L2-7); the enrichment writer and the `IgnoredPathSource` adapter notes of the lane's residue are already in the register.
- Landing completeness: `total_tokens` and `plugin_version` unknown, recorded as an Open Defect in `epic.md`.
