# Landing Analysis: PLAN-AR-08 — The architecture queries

epic: pm-mcp-core-architecture
workstream: WS-01
pr: #1001 (merge `ab102e91ff829d26f5fa236dacc0801086b0a57c`, on `main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-17 from the inbox message `rb-ar-08-architecture-queries-001.md` (a runbook-lane landing, no plan directory), after verifying the claims against git, the read-side CI abstraction and the merged code. The facts block is complete except `total_tokens` and `plugin_version`, both `unknown`; the operator's word of 2026-12-13 ("ignore all the token numbers") applies and they are not recorded as a defect.

## Deliverable Fidelity vs Spec

PR #1001 is `merged` at `ab102e91f`, an ancestor of `origin/main`; the merge diff is 42 files, all in `pm-core`, the specification, the watch, the traceability, ADRs and the developer guides. No `pom.xml` and no file of `pm-runtime` is in it.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. Overview, modules/{id}, files, which-module | shipped-as-specified | `ArchitectureQueries.overview` `:288-315`, `module` `:324-367`, `whichModule` `:546-568`; `FileInventory`, `FileInventorySource`; the refusal test covers `files()` only (L2 gap) |
| 2. Graph and neighbours | shipped-as-specified | `ModuleGraph.graph/neighbours/layers` `:169-230`; empty-graph Indeterminate rule |
| 3. File neighbours | shipped-modified | `FileNeighbours` pairs Maven and Gradle files, but from `files()` fields real discovery never fills with sources (L3-1) |
| 4. Impact, drift, documentation | shipped-modified | `ImpactClosure`, `DriftReport`, ADRs core-discovery/009 and 010; derived from the same `files()` data (L3-1); the footprint form has no test |
| 5. Owning-module lookup refuses repository-escaping paths | shipped-as-specified | `PathAttributionMerge.isRepositoryRelative` `:240-245`, `OwningModule.owner` `:110-118`, `DeriveVerification.derivePath`; the bare-slash cases fix a real base bug |
| 6. Write-path text, command order, widening | shipped-modified | the false sentence corrected, `COMMAND_ORDER` documented, but the comparator was flipped (a returned value changed) and the NONE test cannot pin the widening |
| 7. Route precedence determinism | shipped-as-specified | `LinkedHashMap` fixtures, literal expected claims, ArchUnit guard without a negative control |
| 8. Enrichment file | shipped-modified | `EnrichmentFile` `:239-334`, closed schema, typed `enrichmentRefusal`; the required members were chosen by the lane, the secure read is never exercised |

Surface delta (`landing-check` against the declared surface): the lane's own report names the undeclared files; the leaf's trace confirms them. Added, none a defect: `core/domain/EdgeDerivationAxis.java`, `MarkdownCrossRefResolver.java`, `ProjectScriptEdgeResolver.java` (R19 forbids them in the spec's "Not surface"; review-driven applicability metadata), `04-setup-state-machine.adoc` (the `module_path` sentence), the ADR `core-architecture/007` and `core-architecture.adoc`, ADR `core-discovery/010`, `VerificationPlan.java` (Javadoc), `ConfigFileKindPinTest` and `generated-builder-refusal-exceptions.txt` (bookkeeping the new schema forced). `doc/plans/README.adoc` is untouched, which resolves the spec's own contradiction (L1-2).

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`), by reading only: no build, no test run, no write. The orchestrator re-read at the merge commit: `ArchitectureQueries.pathsOf` (`:512-525`), `ImpactClosure.isRepositoryWideTestFile` and `isRepositoryWideTestModule` (`:55-80`), the files `ModuleDiscovery` records (`:490-500`), `DriftReport`'s `Optional` parameter and record component (`:96-97,178`), `ModuleGraph.layers` (`:187-212`), `ModuleSummary` and the overview's `TreeSet` (`:136-146,292-297`), and the absence of any `outside_project_root`, `unreadable_document` or symlink test in `EnrichmentFileTest` with the `SingleReader` scan (`:266-283`). The rest of the leaf's `checked` points are recorded on the leaf's word.

- **Dispatch:** one read-only leaf — reason: eight deliverables and 42 files read against a spec, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 findings (12, none blocking); layer 2 findings (every deliverable met or partly met, gaps in the tests); layer 3 findings (no blocker, no confinement escape; one defect the orchestrator confirms as major, three test gaps rated major by the leaf).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The spec says no Java source names `project-architecture` / `enriched.json` at base | checked | refutes | `StagingSets.java` of `pm-provider-git` names the tree; it only stages, so D8(d) "no other reader" holds |
| L1-2 | The Expected Surface and "Not surface (R19)" both list `doc/plans/README.adoc` | checked | refutes | spec lines 133, 149 |
| L1-3 | D6(c) asks each new test to fail at the head and to fail when the branch is removed; the behaviour existed at base | checked | refutes | the lane admits it (landing B6) |
| L1-4 | D6(b) says the order the guide and ADR 008 state; at base they stated none, and the comparator ordered `MODULE < WHOLE_TREE` | checked | refutes | `VerificationPlan.java:44-50`; the lane flipped `DeriveVerification.COMMAND_ORDER` |
| L1-5 | "Repository-wide test module" is undefined in the spec | checked | refutes | the lane invented the suffix list (`ImpactClosure.java:41-42,69-75`), no ADR records it |
| L1-6 | D8 names no required members; the lane made `module_path` and `responsibility` required, and ADR core-architecture/007 attributes the design to handle-open, which settled only placement and the typed member | checked | refutes | `enriched.schema.json`; the writer is outside the Java modules |
| L1-7 | "With seven, this plan proceeds unsplit" over eight deliverables | checked | refutes | spec lines 46, 84 |
| L1-8 | "Each fails at `820d9a5c`" for D1 to D4 and D8 | checked | refutes | a compile failure at base makes every new test fail |
| L1-9 | D4 and D5 bundle unrelated concerns | checked | refutes | spec lines 60, 65 |
| L1-10 | R06 names only `core-discovery.adoc`; D8's code lives in `core.architecture` | checked | refutes | `core-architecture.adoc` and ADR 007 are not on the surface |
| L1-11 | The footprint form of impact has no Done-when | checked | refutes | spec D4 |
| L1-12 | The D5 line numbers match the base | checked | confirms | diff context |

The spec of PLAN-AR-08 is archived with this landing, so no verdict is persisted on its claims; the points that still matter are placed in PLAN-AR-18 (L1-4, L1-5, L1-6).

**Layer 1 verdict:** findings — 11 refutations, none blocking.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Gap | Verdict |
|-------------|------------|--------------------|-----|---------|
| 1 | `ArchitectureQueries.java:288-374,546-568`, `FileInventory.java:148-169` | `answersTheOverview`, `reportsAnHonestZero`, `rendersIndeterminate`, `answersUnattributed` | `refusesUnenrolled` is titled for every query and covers `files()` | met, under-tested |
| 2 | `ModuleGraph.java:169-243` | `answersEdgesAndLayers`, `answersIndeterminateOverAnEmptyGraph`, `answersNotFound` | compares `NotFound.CODE` to its own literal; no cycle test; `neighbours()` has no Indeterminate test | met |
| 3 | `FileNeighbours.java:133-196` | pairs across build systems with matched controls, adjacency Indeterminate cases | fixtures put source paths in `files()`, which real discovery never does | met, fixtures unrealistic |
| 4 | `ArchitectureQueries.java:418-480`, `ImpactClosure`, `DriftReport.java:79-113` | closure, Indeterminate, drift cases | `assertFalse(commands().isEmpty())` is the only verification check; `impactFootprint` untested; drift for a snapshot-only module untested | met, partly |
| 5 | `PathAttributionMerge.java:240-263`, `OwningModule.java:110-118` | `refusesARepositoryEscapingPath` with matched control, `refusesEveryAbsoluteRootSpelling`, `keepsUnnormalisedSpellings` | no test for `//x`, `..\x`, `a/b/..`, `C:x` | met |
| 6 | `DeriveVerification.java:~55-62` | `sortsByDomainScopeModuleVerbAndKind`; `widensAPathWithNoOwningModule` | `routesANonePathInAWidenedDomain` cannot fail on removing the widening (the NONE branch ignores it); `ordersTheDerivedPlan` may survive a removed `.sorted()` | partly |
| 7 | `RoutePrecedenceTest`, `DeclarativeBuildSystemAxisBTest` | permutation-invariance against a literal | the structural guard passes if Axis B keeps a private copy beside a call | met on (a), partly on (b) |
| 8 | `EnrichmentFile.java:239-492,498-525` | the listed refusal codes, `answersTheModuleWithARefusedEnrichment`, `refusesEnrichmentForAReassignedModuleId` | `outside_project_root`, `unreadable_document`, symlinks, the secure stream, nested `key_packages` rules and the schema agreement are untested; `SingleReader` is a source-text scan | met on the listed rules |

The lane's claims on the mutation logs, the gate runs, the test counts and Sonar cannot be checked by reading (not shown by reading). Its report omits that D6 changed a returned value (the command order) and words "schema-derived validation" and "secure no-follow read" more strongly than the tests prove.

**Layer 2 verdict:** findings — every deliverable met or partly met; the gaps are tests that cannot fail or are not written.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ArchitectureQueries.java:512-525`, `ImpactClosure.java:60-63`, `FileNeighbours.java:191` | real `DiscoveredModuleFacts.files()`, which `ModuleDiscovery` fills with descriptor and probe names only (`pom.xml`, `src/main/java`, `src/test/java`, `build.gradle`) | `impact` derives from descriptor names, a module with no probe file derives nothing and is answered as a successful, possibly empty plan; `isRepositoryWideTestFile` can never match a directory name; the tests pass only because their fixtures put source filenames into `files()` | major (confirmed by the orchestrator) |
| L3-2 | `ArchitectureQueries.java:390,446-480,546` | an unenrolled read of `drift`, `module`, `fileNeighbours`, `whichModule`, `neighbours`, `impactFootprint` | the refusal exists and is untested; `impactFootprint` has no test | major (test gap) |
| L3-3 | `EnrichmentFile.java:239-334` | a symlink inside the root, to outside the root, a symlinked `.marshall`, a file swapped for a FIFO | the confinement reads correct, but `outside_project_root`, `unreadable_document` and the secure stream are untested; a FIFO would block the open; without `SecureDirectoryStream` every present file is refused as `unreadable_document`; the FIFO race is `not_shown_by_reading` | major (unproven security claim) |
| L3-4 | `EnrichmentFile.java:226-229,246` | a module id with `/` or `..` | `relativePath` does no confinement to the enrichment directory; not reachable from real discovery (ids are sanitised); an `InvalidPathException` is reported as `not_regular_file` | minor |
| L3-5 | `EnrichmentFile.java:339-525` | a future schema property | the Java validator accepts any value; `const 1` and `additionalProperties` are hard-coded; nothing checks schema against code | minor |
| L3-6 | `enriched.schema.json` | a file without `module_path` or `responsibility` | refused (`missing_member`), conflating a refused file with an unenriched module (see L1-6) | minor |
| L3-7 | `DriftReport.java:147-150,182` | any snapshot entry with non-empty `job_facts` | always `indeterminate`, with a reason that reads as a changed digest | minor |
| L3-8 | `DriftReport.java:96-97,178` | — | `Optional` as a parameter and a record component (confirmed by the orchestrator) | minor (conformance) |
| L3-9 | `ArchitectureQueries.java:136-146,294-296` | — | `buildSystems` is a `TreeSet` copied through `Set.copyOf`, which loses the order (confirmed); `refusedFiles` follows the caller's order: the overview is not byte-stable | minor |
| L3-10 | `ModuleGraph.java:187-212` | a chain of N modules | O(layers × nodes × edges), roughly 1e9 at N=1000 (confirmed) | minor |
| L3-11 | `ImpactClosure.java:104-118` | many modules × many tracked paths | O(modules × tracked) with a string per path; a root module is always "repository-wide" | minor |
| L3-12 | `ModuleGraph.java:217-243` | a failed resolver on a non-empty graph | `impact` and `adjacent` answer `graph_edges_unknown`, `graph()` and `neighbours()` a determinate graph | minor |
| L3-13 | `FileNeighbours.java:148-176` | — | two unreachable switch arms, a suppressed unchecked cast, edges to unknown modules dropped silently | minor |
| L3-14 | `ArchitectureQueries.java:560-566` | a refused build map | `buildMapClaim` is `null`, the same as "no claims"; only the provenance string differs | minor |
| L3-15 | `OwningModule.java:110-118`, `PathAttributionMerge.java:253-263` | an empty or blank path; `./` repeated; `C:x` | a blank path is owned by the root module; the `./` loop is O(n²) (predates the plan); `C:x` is not refused | minor |
| L3-16 | `QueryResult.java:117,140` | — | `NotFound.CODE` and `Unattributed.CODE` are carried by nothing | info |
| L3-17 | `EdgeDerivationAxis.java:~58-76` | a new permitted resolver | `all()` is a hand-kept list of the sealed permits | minor |
| L3-18 | `DeriveVerification.java:~55-62` | — | the order is now whole-tree first: a behaviour change not covered by the landing text | info |

**Layer 3 not shown by reading:** the FIFO race, Jackson's nesting-depth limit and whether `StrictJson.factory()` changes it, the Windows behaviour of the secure stream, and the Unicode and `%2e` spellings (the URI layer is owed to the assembly).

**Layer 3 verdict:** findings — 18 (no blocker; L3-1 confirmed major; L3-2 and L3-3 major for the leaf, the orchestrator keeps them major as unproven claims)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | `Optional` only as a return type | deviates | `DriftReport.java:96-97,178` (L3-8) |
| CLAUDE.md § Code Standards | no generic `Exception`; `@NullMarked`; records of four or more carry `@Builder`; EasyMock only; no `pom.xml` or log record | conforms | `EnrichmentFile` catches `IOException`, `InvalidPathException`, `MalformedJson`; the diff has no `pom.xml` |
| CLAUDE.md § Code Standards | Javadoc on public types | conforms, two gaps | `ModuleGraph.transitiveReverseDependents` no `@param`, `ModuleGraph.of` no `@throws` |
| junit-core | no hardcoded set or cardinality, no source-text scan | deviates | `SingleReader.noOtherReaderExists`, `isClosedAtEveryLevel`, the `NotFound.CODE` tautology |
| CLAUDE.md § Code Standards | every assertion carries a message of 20 to 60 characters | not_shown_by_reading | about 25 spot-checked clean; the build's scanner (ADR 012) was part of the green `verify` |
| R19 | the surface | deviates, explained | `core/domain/*` touched, named by the lane |

## Minors kept here (no deliverable)

The profile (`default`) keeps minors and infos in the landing record. R22 point 3 (revision s3) places a major, a false claim and a test that cannot fail in a staged plan; L3-1 and L3-2 went into PLAN-AR-15 (deliverables 7 and 8), the rest of the placed findings into PLAN-AR-18. What nothing plans:

| Finding | Severity |
|---------|----------|
| the spec contradictions L1-2, L1-3, L1-7, L1-8, L1-9, L1-10 and the missing footprint Done-when L1-11 (the spec is archived) | info |
| the `@param`/`@throws` gaps of `ModuleGraph` | info |
| the fixture-realism remark of D3 (rebuilt by PLAN-AR-15 deliverable 7) | minor |
| the landing's unverifiable counts: the mutation logs, test counts, gate runs and Sonar | not shown by reading |

## Metrics and Anomalies

- Tokens: `unknown` (not recorded; the operator's word of 2026-12-13).
- Duration: not stated by the lane; the run spans 2026-12-16 about 08:30Z to 2026-12-17 06:05Z.
- Anomalies: self-review reached the three-round limit and the operator approved a fourth (`budget-exhausted` carried for D6); CodeRabbit was quota-limited and needed an escalated trigger; Sourcery refused on the diff size; main advanced twice during the run (two merges, one pin recomputed); one `verify` failed on stale `target/classes` after a merge and passed on `clean verify`; the lane lists shell deviations (`cp`, `rm`, `mkdir`, `cat`, `grep`, `ps`, `kill`) that its unenforced guard did not stop.

## Routing and Merge Behavior

- Review: CodeRabbit (required), qualifying review at `a677900`; 11 inline threads and the review-body findings were handled in `d238c1f9` and `1bc15788d`. The re-read through `runbook_lane review-gate --pr-number 1001 --required-reviewer coderabbit` returns `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `merge_allowed: true`, `reason: all_handled`: no difference. Sourcery was refused on its size quota and is non-gating.
- CI/merge: merged through the merge queue at `ab102e91f` after about 575 s; main was merged into the branch twice, no conflict recorded. Surface collisions with sibling plans: none observed.
- Sonar: the landing says `sonar_open_new_issues=0`, quality gate `ok`, after 8 findings cleared in `4fc08c8e5`; this analysis did not re-read Sonar (not re-verified).

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-08 --status shipped`
- [x] row `pr` stamped — `1001`
- [x] row `landing` stamped — `landings/PLAN-AR-08.md`
- [x] row `plan_marshall_plan_id` stamped — `ar-08-architecture-queries` (the lane name of the sender `rb-ar-08-architecture-queries`)
- [x] epic.md narrative reconciled: the open-question and queue-annotation entries for AR-08 closed, the AR-08 leftover entry added, the AR-11 mid-flight watch added
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated

## Follow-Ups

Routing applied under the `default` profile and standing rule R22 point 3 (revision s3, 2026-12-13), none asked. **Folded into the staged PLAN-AR-15** (same location, `core.discovery`; now eight deliverables, the cap): deliverable 7, impact and file neighbours read the tracked listing and not the descriptor probe names (L3-1); deliverable 8, the architecture queries pinned where the landing left them unpinned (L3-2, L3-7, L3-8, L3-16, L1-11). **Staged as the new specialised leftover plan PLAN-AR-18** (WS-01, runbook, five deliverables, depends on PLAN-AR-15 because both rewrite `ArchitectureQueries`, `ImpactClosure` and `FileNeighbours`): d1 the secure enrichment read and the closed schema exercised (L3-3, L3-4, L3-5); d2 the three decisions the lane took silently settled and recorded (L1-4, L1-5, L1-6, L3-6, L3-18); d3 byte-stable, consistent and honest answers (L3-9, L3-12, L3-13, L3-14, L3-17); d4 linear closures (L3-10, L3-11, L3-15); d5 the D6 and D7 tests pin what they are named for. Two design questions are the operator's and are carried in the anchor's OPERATOR DECISIONS for `handle-open` before PLAN-AR-18 is emitted (R22 point 3e): which members of the enrichment file are required, and the definition of a repository-wide test module. The command order (whole tree first) was settled by the orchestrator at confidence 80 and is reversible.
