# PLAN-AR-25: The architecture queries, second round: resolvers that survive the native image, an enrichment reader whose claims are tested, statements that match the code and guards that can fail

epic: pm-mcp-core-architecture
workstream: WS-01-architecture-graph-and-queries
lane: runbook
package: architecture-graph-and-queries (task of the enrichment file, the discovery queries and the edge resolvers; the package row of `doc/plans/README.adoc` is not touched)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-25-architecture-queries-second-leftovers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s5), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. A Done-when that asks for a failing run at the head of a behaviour that was already right is reported as a pin and says so; it is not counted as met by evidence it cannot have. Self-review runs before each pull request, not once at the end of the run. Code you add after the last bot review is read by the bot again: re-trigger the required reviewer after the last code commit and wait for its review of that head before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-architecture.adoc` and `pm-core/doc/developer/core-discovery.adoc` (both exist, extended); ADR directories `pm-core/doc/adr/core-architecture/` and `pm-core/doc/adr/core-discovery/` (next free numbers at outline time, R11; ADR core-architecture/007 and core-discovery/011 are extended where they hold the decision).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the merge commit of PLAN-AR-18 (`8165b13ec59aefdc49de86de6ff2cbe3a8d9c568`, #1100); re-read each point at the head of `main` before you scope on it, and say in the progress note what you found. Where a claim is about the native image, the native build of `pm-mcpd` in `plan-marshall-mcp` is the only proof: this repository states what it registers and names the build owed outside (R24); a claim about the native image from reading is a hypothesis.

## Objective

Close what the three-layer reading of the landing of PLAN-AR-18 (`landings/PLAN-AR-18.md`) found in the architecture queries and left unsaid: the edge resolver list is now built by reflection over the sealed permits, once per module per query, while the module carries no reflection metadata for the native image; the enrichment reader's "no-follow" claim and its schema-parity claim are not exercised by any test that can fail; four statements of the guides, the ADRs, the Javadoc and the owed-outside register say more than the code holds (a changed `throws` clause that did not change, a removed overload the register omits, an ownership algorithm that is one only for one overload, a normalizer that no longer trims); and two guards of the plan itself see only the one API they were written for.

## Provenance

- `landings/PLAN-AR-18.md` of this epic (the drain of 2026-12-19, PR #1100, merge `8165b13ec`), three-layer analysis by one read-only leaf; the orchestrator re-read each point named here at the merge commit.
- Staged by the orchestrator under standing rule R22 point 3 (revision s5): no staged plan holds `core.architecture`, `core.discovery` or `core.domain` (PLAN-AR-18 has landed, PLAN-AR-22 is running and is not appended to, PLAN-AR-23 and PLAN-AR-24 hold other packages), so one specialised leftover plan; none asked. Four deliverables. The minors of the landing stay in its record.

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first, captures its failing run at the head where it claims a defect, and says in the progress note what it found.

1. **The edge resolver list is built once and survives the native image (tests first, R10; PLAN-AR-18 landing L3-1).**
   - Done when: (a) re-read at the head first: `EdgeDerivationAxis.all()` (`EdgeDerivationAxis.java:77-90`) calls `getPermittedSubclasses()` and `getDeclaredConstructor().newInstance()` for each of the eight permits, and `ModuleGraph.edgesKnownFor` (`ModuleGraph.java:348`) calls it once per module, so `allEdgesKnown`, `graph`, `neighbours`, `impact` and `fileNeighbours` construct the eight resolvers per module per query; `pm-core` carries native-image metadata for resources only (`META-INF/native-image/de.planmarshall/pm-core-catalogues/resource-config.json`), and CLAUDE.md says that the metadata of a class travels with its module: the list is built once (a constant of the interface or a holder, ordered by resolver id as today), a test that fails at the head by counting the constructions of a query over a workspace of many modules; (b) the reflection is removed (the eight permits listed in the interface, with a test that fails when a permit is added to the `permits` clause and not to the list) or the constructors are registered in `META-INF/native-image/de.planmarshall/pm-core-<name>/reflect-config.json` with a test that fails when a permit is missing from that file; the choice is made at the outline and stated in the progress note; (c) the native build of `pm-mcpd` in `plan-marshall-mcp` is owed outside (R24) and the progress note and the owed-outside row say so; a statement about the native behaviour is made only as a hypothesis until that build ran. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The enrichment reader's claims are exercised by tests that can fail (tests first where a behaviour claim is made, R10; PLAN-AR-18 landing D1(a), D1(c), D1(e)).**
   - Done when: (a) re-read at the head first: `EnrichmentFile.read` resolves the requested path to its real path (`EnrichmentFile.java:318`) and re-opens that real path through the secure stream (`:344`, `:385`, `:390`), so no test can make `NOFOLLOW_LINKS` decide anything and dropping it passes every test of `EnrichmentFileSecureReadTest`; the Javadoc (`:66-73`), the guide and ADR core-architecture/007 say that a component replaced by a link after the containment check is refused: a test that replaces a component between the check and the open through a seam (a lambda or EasyMock stream, no hand-written double) and fails when the no-follow option is dropped, or the three statements are reworded to what the tests show (a symbolic link existing at the check is followed when its target lies inside the root; the secure stream is the bound against a later replacement and is not exercised); (b) the symlinked `.marshall` directory of the spec's D1(a) has its matched control: the inside-root link is read, the outside-root link is refused, both asserted (`EnrichmentFileSecureReadTest` near `:109-125` asserts only the outside case); (c) the guide, the ADR and the parity-test Javadoc say that a property added to the schema fails the build when the reader does not know it, while the reader derives properties, types, enum, required and items from the schema (`EnrichmentFile.java:404-434`) and a new property is always known: the parity test feeds a keyword the reader ignores (`minLength`, `pattern`, `minItems`) a sample that violates it, or the statement is narrowed to the keywords the reader derives; (d) the narrative of the landing says the nesting depth of the enrichment document is not bounded by Jackson's `StrictJson` limit and calls the hypothesis refuted; `JsonValue.parse` opens `StrictJson.factory()` (a Jackson factory with its default read constraints) and `JsonValue.read*` are recursive (`JsonValue.java:137,178-214`): read the Jackson version and its default nesting limit, then a test with a 1 MiB `[[[...` document answers `malformed_document` (or the refusal that holds) and says which limit does it, or the guide states the bound; (e) `INVALID_PATH` is reachable only through a mock `Path` (`EnrichmentFile.java:306`, `EnrichmentFileSecureReadTest` near `:193-207`) and the public `relativePath(module)` (`:252-255`) is not validated: the method validates the module id as `read` does, or the guide says the check lives in `read` alone. Each behaviour claim fails at the head with a failing run id; each statement item names the sentence, the file and the evidence.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The statements of the Javadoc, the guides, the ADRs and the owed-outside register match the code (verify first; PLAN-AR-18 landing Layer 2).**
   - Done when: (a) re-read at the head first: `IgnoredPathSource.ignoredPaths()` already declared `throws IOException` at the parent of #1100 (`IgnoredPathSource.java:37` at `f0c60d421`); the Javadoc (`:23-24`), the guide (`core-discovery.adoc` near `:52`) and the owed-outside row for the discovery seam say the change of `ignoredPaths()` to `throws IOException` is a compile-level change of this landing: they say what changed (the production factories `of` and `unreadable` were removed) and nothing more; (b) the owed-outside row for the same landing omits the removal of the public two-argument `ModuleDiscovery.discover(WorkspaceRoots, Path)` (`ModuleDiscovery.java:130-141` has the three-argument form only), a source break for the assembly that the guide states (`core-discovery.adoc` near `:50-51`): the row names it, with the grep over this repository that finds no consumer, and says that the assembly's recompile is owed (R24); (c) ADR core-discovery/011 says a path claim can move a whole-tree test to the claimed module and `ImpactClosure` states one ownership algorithm, while the public two- and three-argument overloads of `repositoryWideTestModules` and `isRepositoryWideTestModule` build `OwningModule` with an empty `AttributionTable` (`ImpactClosure.java:96-103`): the overloads take the claims too (and a test pins each), or the statements name the overloads that answer without claims; (d) `core-architecture.adoc` (near `:199`) says `normalizeSpelling` "trims", while the normalizer preserves significant whitespace (`PathAttributionMerge.java:250-267`; `core-discovery.adoc` near `:437` and ADR core-discovery/008 say so): the guide says what holds; (e) `ArchitectureQueries.whichModule` puts the free-text diagnostic of a refused build map into the source slot of a provenance row (`ArchitectureQueries.java:630`) and `FILE_LISTING_INCOMPLETE_REASON` (`:231`) fuses the closed id with prose, against the statement of one provenance vocabulary: the free text moves to the detail slot and the id stays closed, a test per case that fails at the head, or the statement names the two exceptions; (f) the public `ImpactClosure.repositoryWideTestModules` with four parameters (`ImpactClosure.java:143`) carries Javadoc. Each statement is checked against its code line, and the progress note lists the sentence, the file and the evidence.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The guards and the order test of the plan can fail for the defect they name (tests first, R10; PLAN-AR-18 landing D1(e), D5(b), D5(c)).**
   - Done when: (a) `EnrichmentFileReaderArchTest` (`:46`) flags only reads of the reader's own constants and calls of `relativePath` and `read`: a second reader built from its own literal path, and a caller of `EnrichmentFile.repositoryWideTestModuleOverride` outside the closed list (`ImpactClosure.java:171` is the one today), are not seen: the guard names the allowed callers in a closed list and fails for another, with a negative control per case, or the guide states the limit; (b) `DeclarativeBuildSystemAxisBTest` (`:218`, `:244`) imports only `DeclarativeBuildSystemAxisB` and flags only direct calls of `BuildMapRoute.claims`: a private copy of the precedence rule built through another API or in a helper class passes: the guard covers the package of the axis classes with a negative control for the helper case, or the guide states the limit; (c) `ordersTheDerivedPlan` removes `.sorted()` and fails only with high probability, because the plan is a `HashSet` of records whose hash includes enum identity hashes (`DeriveVerification.java:152`) and the test no longer mixes MODULE and WHOLE_TREE inside one domain: the input is one whose unsorted iteration order is fixed by construction (a `List` input through a seam, or an ordered check on the comparator itself), the same-domain ranking is pinned by a test that does not read the guide, and `guideOrderTableMatchesComparator` reads its guide through a path that does not depend on the working directory of the process. Each test names the defect it would catch; the failing run is recorded where a defect is injected.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Not taken here, kept in `landings/PLAN-AR-18.md` as minors: `impactFootprint` of an empty or all-unowned footprint answers a successful closure without a refusal (the defect D2(d) fixed only for `impact`); `transitiveReverseDependents` is O(waves x edges) where the guide's linear sentence covers the repository-wide selection only (`ModuleGraph.java:316`); `DRIVE_LETTER` rejects every first segment of the form `<letter>:` (`PathAttributionMerge.java:58`); the case-insensitive exclusion of `Build`, `Out`, `Target` and `Fixtures` on a case-sensitive tree (documented); a refused enrichment file falls back to the suffix convention without a note in the impact answer's provenance (ADR core-discovery/011 states it as intended); the unmeasured cost of `reactorOnlyTree` and the pyproject test-root re-parse; the wall-clock bounds of the linearity tests; the ADR 035 sentence "each carries a `@SuppressWarnings` with its reason" against the new generic catch, which carries a method-level suppression for another rule and a rewrite-recipe comment; the lane's statement that eight `pm-workflow` files were formatting rewrites, which the merge diff does not contain; the lane's refuted-hypothesis wording (carried by deliverable 2(d)); the spec's own size ("five deliverables", seven listed) and the blanket failing-run clause that pin-only items cannot meet.
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp`: the native build of `pm-mcpd` against the resolver list of deliverable 1, and the recompile for the removed two-argument `discover`; the rest unchanged from PLAN-AR-18.
- Out of scope: `pm-runtime`, the enrichment file writer, the catalogue records of PLAN-AR-22, `core.build`, and `core.domain.documentation`.
- Operator decisions owed (R07): none. Settled by the orchestrator: none beyond the placement; the choice of deliverable 1(b) between the listed permits and the registered metadata is made at the outline and stated.
- ADR rule (R11): ADR core-architecture/007 and core-discovery/011 are extended where they hold the decision; a new record only for a new decision, numbered at outline against `origin/main`.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double (a lambda seam or EasyMock is not one).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage -pl pm-core -am`, `verify -Pintegration-tests -pl pm-core -am` green.
- Review: re-trigger the required reviewer after the last code commit and wait for its review of that head; every thread is replied to and resolved before the merge, and the gate is read again after the last push (`runbook_lane review-gate`).
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `EdgeDerivationAxis.all()` instantiates the eight permits by reflection on every call, `ModuleGraph.edgesKnownFor` calls it once per module, and `pm-core` registers resources only for the native image (`EdgeDerivationAxis.java:77-90`, `ModuleGraph.java:348` at the merge commit of PLAN-AR-18).
  - verdict: corroborated | checked_at: 8165b13ec59aefdc49de86de6ff2cbe3a8d9c568 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: EdgeDerivationAxis.java:77-90 all() uses getPermittedSubclasses and getDeclaredConstructor().newInstance() (new in the merge diff); ModuleGraph.java:348 edgesKnownFor loops EdgeDerivationAxis.all() per module; pm-core META-INF/native-image holds resource-config.json only; re-read by the orchestrator at the merge commit
- OBSERVED: `EnrichmentFile.read` resolves the path to its real path before it opens it through the secure stream, so the no-follow option cannot decide a test (`EnrichmentFile.java:318,344,385,390`).
  - verdict: corroborated | checked_at: 8165b13ec59aefdc49de86de6ff2cbe3a8d9c568 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: EnrichmentFile.java:318 file.toRealPath(), :344 readBound(canonicalRoot, canonical), :385,:390 NOFOLLOW_LINKS options on the secure stream opened from the real path; Javadoc :66-73 claims replacement after the check is refused; re-read by the orchestrator at the merge commit
- OBSERVED: `IgnoredPathSource.ignoredPaths()` declared `throws IOException` at the parent of #1100 (`IgnoredPathSource.java:37` at `f0c60d421`), and the merge diff contains no `pm-workflow` path.
  - verdict: corroborated | checked_at: 8165b13ec59aefdc49de86de6ff2cbe3a8d9c568 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: IgnoredPathSource.java:37 at f0c60d421 declares throws IOException (javadoc @throws at :35); git diff --stat f0c60d421 8165b13ec lists no pm-workflow path (count 0); re-read by the orchestrator
- OBSERVED: the public overloads of `ImpactClosure.repositoryWideTestModules` that take no claims build `OwningModule` with an empty `AttributionTable` (`ImpactClosure.java:96-103`).
  - verdict: corroborated | checked_at: 8165b13ec59aefdc49de86de6ff2cbe3a8d9c568 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: ImpactClosure.java:96-103 OwningModule.of(roots, new PathAttributionMerge.AttributionTable(List.of(), List.of(), List.of())); re-read by the orchestrator at the merge commit
- OBSERVED: `core-architecture.adoc` says `normalizeSpelling` trims, and the normalizer preserves significant whitespace (`core-architecture.adoc` near `:199`, `PathAttributionMerge.java:250-267`).
  - verdict: corroborated | checked_at: 8165b13ec59aefdc49de86de6ff2cbe3a8d9c568 | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: core-architecture.adoc line 199 says normalizeSpelling trims; PathAttributionMerge.java:250-267 Javadoc and body preserve significant whitespace (no strip); core-discovery.adoc line 437 says whitespace is preserved; re-read by the orchestrator
- HYPOTHESIS: the unregistered reflective constructor of an edge resolver fails in the native `pm-mcpd` as the `IllegalStateException` of `EdgeDerivationAxis.instantiate` on every edge query: the native build in `plan-marshall-mcp` decides it; this repository cannot.
- HYPOTHESIS: a 1 MiB `[[[...` enrichment document is refused by Jackson's default nesting limit before the recursive reader overflows the stack: read the Jackson version and run it before deliverable 2(d) scopes on it.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/domain/EdgeDerivationAxis.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleGraph.java`
- `pm-core/src/main/java/de/planmarshall/core/architecture/EnrichmentFile.java`
- `pm-core/src/main/java/de/planmarshall/core/architecture/PathAttributionMerge.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ImpactClosure.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ArchitectureQueries.java`
- `pm-core/src/main/java/de/planmarshall/core/build/IgnoredPathSource.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/EdgeDerivationAxisTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DeclarativeBuildSystemAxisBTest.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/EnrichmentFileSecureReadTest.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/EnrichmentFileSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/EnrichmentFileReaderArchTest.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/ArchitectureQueriesImpactDriftTest.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/DeriveVerificationTest.java`
- `pm-core/doc/adr/core-architecture/007-the-enrichment-file-is-closed-by-a-schema-and-degrades-by-a-typed-refusal.adoc`
- `pm-core/doc/adr/core-discovery/011-the-repository-wide-test-module-is-a-suffix-convention-with-an-enrichment-override.adoc`
- `pm-core/doc/developer/core-architecture.adoc` [append]
- `pm-core/doc/developer/core-discovery.adoc` [append]
- `doc/implementation-watch/domain-extensions.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

Fixture documents and expected outputs live below `pm-core/src/test/resources/` and are written for the test (R19 allows a new fixture file beside its test). A new `reflect-config.json` below `pm-core/src/main/resources/META-INF/native-image/de.planmarshall/` is part of deliverable 1 if its (b) takes the registered branch.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Sibling plans: PLAN-AR-18 has landed (#1100). PLAN-AR-22 (running) touches the catalogue records and the validators of `core.buildsystem` and `core.domain` and appends to the watch, traceability and owed-outside files: appends on both sides. PLAN-AR-23 and PLAN-AR-24 (staged) touch other packages; both append to the owed-outside, watch and traceability files.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-25-architecture-queries-second-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
