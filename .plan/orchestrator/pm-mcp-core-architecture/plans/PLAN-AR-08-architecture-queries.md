# PLAN-AR-08: The architecture queries: the server-side computation behind pm://architecture/*

epic: pm-mcp-core-architecture
workstream: WS-01-architecture-graph-and-queries
lane: runbook
package: domain-extensions-and-architecture (task 5, and the close of the package)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-08-architecture-queries.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-discovery.adoc` (created by PLAN-V2-14, landed #849; extended here); ADR directory `pm-core/doc/adr/core-discovery/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Implement the read-only computations behind the `pm://architecture/*` resources as an `ArchitectureQueries` service over the discovered modules, the merged edges, the path attribution and the build map. Every answer names the provenance of its facts and keeps the specified zero-result and error semantics: an empty result only for a population actually examined, `indeterminate` otherwise, and the two capability vocabularies never mixed in one answer. The resource routing and the TOON encoding of the URIs are owed to the assembly.

## Provenance

- PLAN-V2-80 D1 (overview, modules, files, which-module): deliverable 1.
- PLAN-V2-80 D2 (graph and module neighbours): deliverable 2.
- PLAN-V2-80 D3 (file neighbours): deliverable 3, **without the import scanners** (regr-E: the spec of `820d9a5c` states the paired test or production file, the owning module descriptor and the adjacent modules; the old "files the file imports" and `unresolved[]` are void, the operator dropped the import scan on 2026-12-10).
- PLAN-V2-80 D4 (impact and drift): deliverable 4.
- PLAN-V2-80 D5 (documentation): folded into deliverable 4 (R06); not a deliverable.
- PM-WATCH-EXT-5, -8, -10 and -25 are covered here.
- PLAN-AR-02 leftovers (landing `landings/PLAN-AR-02.md`, 2026-12-14): deliverable 5 (L3-1, a path that leaves the repository is attributed to a module), deliverable 6 (the false write statements and the untested documented order and widening of the derived plan) and deliverable 7 (the route precedence tests that cannot fail deterministically); `OwningModule` and `DeriveVerification` are called by this plan's `which-module` and file neighbours.
- Finding of the orchestrator session `data-contracts-ingestion-2026-12-14` (inbox message of 2026-12-14, code follow-up of the analysis `data-contracts-executable-governance`): deliverable 8; corroborated at the head of `main`: no Java source names `enriched.json` or `project-architecture`, the specification row and `PM-WATCH-EXT-43` exist. Its two placement choices were decided through handle-open on 2026-12-16 and are written into deliverable 8(d).

## Deliverables

Eight deliverables, one commit per concern, in this order (8 is the architecture enrichment file of the finding of the ingestion of the data-contracts analysis, 2026-12-14, placed here because this plan's queries read the enrichment and close `domain-extensions-and-architecture`; 5 to 7 are leftovers of PLAN-AR-02, placed here by R22 point 3; with seven, this plan proceeds unsplit because the standing rule allows eight and the bot's plans per hour is the limit). Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **overview, modules/{module_id}, files and files?path (tests first, R10).** The project-wide inventory with active domains, the resolver status reports (a `NOT_RUN` reason such as the language-server resolver's appears here) and the enrichment status; the facts of one module with its profiles and resolved `skill://` URIs and its persisted enrichment read as an opaque input; the tier-0 file inventory (categories with counts and the coverage block `{files_scanned, excluded{reason: n}, complete}`, a zero count honest only when `files_scanned > 0` and `complete: true`, otherwise the category is `indeterminate`); `which-module` through the one owning-module lookup of PLAN-AR-02 (`OwningModule`: the longest prefix over the module roots and the claims of `PathAttributionMerge`, a module root winning a tie; operator Q5), which this plan calls and never restates, plus the matching build-map route (`BuildMap`, PLAN-AR-02) (grilling pass 6, 2026-12-11). The file listing arrives through a seam (a value of the tracked and ignored paths), because no module here reads the working tree's git state.
   - Done when: each query answers a fixture project and names its facts' provenance; a zero count is reported only with `files_scanned > 0` and `complete: true`, otherwise `indeterminate` (matched control with both); a path under no module root and no claim answers the closed unattributed outcome; the language-server resolver's `NOT_RUN` reason appears in the overview. Each fails at `820d9a5c` (no `ArchitectureQueries`) with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **graph and neighbours/{module_id} (tests first, R10).** The merged Axis C graph (`MergedDependencyEdge[]` with `resolverIds`) and its topological layers; the direct upstream dependencies and downstream consumers of a module with provenance. With at least two modules and zero edges the answer is `indeterminate` with the resolver status reports, never an empty edge set (PM-WATCH-EXT-5), and a gate reading the graph treats it so.
   - Done when: a fixture graph answers its edges with `resolverIds` and its layers; two modules with zero edges answer `indeterminate` carrying the resolver status reports; a single-module project with zero edges is the one case that answers an empty edge set; an unknown `module_id` is the closed not-found outcome. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **files/{+path}/neighbours (tests first, R10).** The file-level neighbours of one repository-relative file, the same for every language: its paired test or production file by the owning build system's source-set convention (`none` when there is none), the descriptor of its owning module and the modules adjacent to that module in the module graph (direct upstream and downstream); the light gate counts the neighbours from this. No import scanning.
   - Done when: a production file answers its paired test file and a test file its production file by the source-set convention (matched controls over two build systems); a file without a pair answers `none`; a path under no module root and no claim answers the closed unattributed outcome; an empty module graph over two or more modules makes the adjacent-modules part `indeterminate`, not empty. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **impact and drift, and the documentation of the queries (tests first, R10).** The transitive downstream blast radius and the `derive-verification` set (PLAN-AR-02) for given modules or the plan footprint, the closure being the modules, their transitive reverse dependents and every repository-wide test module (PM-WATCH-EXT-10); the drift report against the structural snapshot (the derived fact `module_discovery`, taken as an input value): `changed[]` for modules whose comparison is certified different, `indeterminate[]{module, reason}` for modules the hash surface cannot certify, an uncertifiable comparison being `indeterminate`, never `changed` (PM-WATCH-EXT-25); the certification compares the per-module descriptor hash that PLAN-AR-12 adds to the fact's value, and a fact the digest does not cover (test directory, file sets, plugin lists, as PLAN-AR-12's ADR states) is never certified unchanged (grilling 2026-12-11, operator, Q4); a read of a project that is not enrolled is refused with the closed outcome. Documentation inside this deliverable (R06, R05): the query sections of `core-discovery.adoc`, ADRs for the query result type and the file-inventory seam, the condense of the § Architecture Query Resources bullets of `03-module-discovery.adoc` that the code now states, the amendment or deletion of PM-WATCH-EXT-5, -8, -10 and -25 where covered, the naming of the resource routing as owed to the assembly, and the Traceability rows of PM-TOOL-3 and PM-EXT-3.
   - Done when: the impact closure contains the reverse dependents and every repository-wide test module; an uncertifiable drift comparison is `indeterminate`; an empty graph over two or more modules makes `impact` `indeterminate`; a read of an unenrolled project is refused with the closed outcome. Each fails at `820d9a5c` with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The owning-module lookup never attributes a path that leaves the repository to a module (leftover of PLAN-AR-02, L3-1; tests first, R10)** The leftover is placed here under R22 point 3 (operator 2026-12-13); the design choice named in the Done-when was decided through handle-open on 2026-12-14.
   - Done when: (a) a path that leaves the repository is never owned by a module and never derives a verification of one: `services/auth/../billing/src/main/java/X.java` is not owned by `auth` (today `PathAttributionMerge.bounds` is a prefix test on a spelling that collapses no `..`, so `auth` owns it and `billing` is silently not verified), `../x`, `/x` and `C:/x` are not owned by a root module (today the empty prefix of `OwningModule.java:101` owns them), and each such path is returned as unverified, never as passed (`core-discovery.adoc` Invariants); the lookup refuses a path with a `..` segment or an absolute spelling (a leading `/` or a drive letter) as owned by no module, the rule the claim side already applies in `PathAttributionMerge.normalizePrefix`, and it never collapses `..` (decided through handle-open, 2026-12-14, orchestrator confidence 82: a refused path is returned as unverified, which fails closed, and the owner of a collapsed path would depend on the file system); matched controls `services/auth/src/main/java/X.java` (owned by `auth`) and a root-module path that stays inside the repository (owned by the root module) fail under neither mutation; each new test fails at the head of `main` with a failing run id; (b) the spelling the lookup does not normalise (an interior `//`, a case variant of a module root) is stated in `OwningModule`'s Javadoc and in ADR 008 as kept or refused, and one test pins the stated choice; (c) `derive()` documents what a `null` path element and a blank domain verb raise (`NullPointerException`, `IllegalArgumentException`), or refuses them with a diagnostic, and the `unverified` list holds one entry for `./x` and `x`; (d) `PathAttributionMerge.attributePath` (`:197-206`) has the same policy as the owning-module lookup, one rule stated once for both: a path with a `..` segment or an absolute spelling is attributed to no claim (the claim side already drops such prefixes, `normalizePrefix:254-261`), pinned by a test with the matched control, which is the sixth minor of the PLAN-AR-01 merges (handle-open item 1, operator's answer 1)
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. **The discovery guide and Javadoc state what the write does, and the derived plan's documented order and widening are pinned (leftover of PLAN-AR-02, L2; tests first, R10)** The leftover is placed here under R22 point 3 (operator 2026-12-13).
   - Done when: (a) no text says the two write paths never drop each other's job facts: `core-discovery.adoc:135` ('the two write paths never drop each other's job facts') agrees with `core-discovery.adoc:205-207` (the merge reads the previous value before the store's lock, so two overlapping writes can lose one writer's entry), and the Javadoc of `DiscoveryJobFacts.write` (`:171`) and `ModuleDiscoveryFact.write` (`:88`), which say the result is stored 'under the store's own lock', state that the merge reads before the lock; a grep over `pm-core` for the removed sentence finds none; (b) the command order of a derived plan is the order the guide and ADR 008 state, the comment of `DeriveVerification.COMMAND_ORDER` ('module (whole tree first)') says what the comparator does, and a test fails when `.sorted()` is removed or the comparator is reversed, with the order of `test-compile` and `module-tests` against `compile` and `verify` stated and asserted; (c) a path with no owning module widens to the whole tree (`DeriveVerification.java:149-151`) and a `none` path in a widened domain is handled as the guide states, each pinned by a test that fails when its branch is removed (without the widening, `VerificationPlan.Command` throws); each new test fails at the head of `main` with a failing run id, the documentation clause (a) is `order: none` and says so
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
7. **The route precedence tests fail deterministically under a first-wins or a copied rule (leftover of PLAN-AR-02, L2; mutation tests, R10)** The leftover is placed here under R22 point 3 (operator 2026-12-13).
   - Done when: (a) every fixture of `RoutePrecedenceTest` that orders domains builds its map as an insertion-ordered `LinkedHashMap` (today `Map.of` at `:72`, `:87`, `:99`, `:173` and `:189` iterates in a per-JVM random order), and `isInvariantUnderAPermutation` compares with a literal expected claim and not with a value the code under test computed from the random order; the three one-line mutations first-wins, last-wins and 'first of equal length' each fail at least one test on every run, shown by three failing run ids, each mutation reverted; (b) a test fails when `DeclarativeBuildSystemAxisB` holds its own longest-then-alphabetical copy instead of calling `RoutePrecedenceRule` (today `axisBClassifiesByTheSharedRule` passes equally with a private copy), for example by a classification both rules must agree on being served from one class, or a structural guard in the style of the module's other `*ArchTest` classes; a matched control keeps the current Axis B green; no production file changes in this deliverable
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
8. **The architecture enrichment file has a closed schema, a refusing fixture per rule and a degrading read that names the refused file (PM-WATCH-EXT-43; tests first, R10)**
   - Done when: (a) `.marshall/project-architecture/<module>/enriched.json` has a closed schema file with `format_version` (`additionalProperties` false at every level) in `pm-core`, and a reader that returns the enrichment or a refusal naming the file, never a thrown schema error; the specification row `Architecture enrichment` of `06-configuration.adoc#config-file-kinds` and the guard of `PM-WATCH-EXT-43` name the schema file and the fixture; today no Java source names `enriched.json` or `project-architecture` and no schema file exists; (b) one refusing fixture per rule of the schema (an undeclared member, a missing or unknown `format_version`, a wrong member type, an empty or oversized document, a file that is not regular) fails with the refusal that names the file, each fixture is a generated or written test document, and each fails at the head of main with a failing run id; (c) an invalid file degrades as the specification's `degrade` class states: the `modules/{module_id}` query of deliverable 1 answers the module without its enrichment and its result names the refused file and the rule, proven against the real reader with a matched control where the file is valid; an absent file is no refusal and is told apart from an invalid one; (d) the closed list of file kinds of `06-configuration.adoc` still holds `enriched.json` as a kind with its `degrade` consequence, and no other reader of a file under `.marshall/project-architecture/` exists; the schema file and the reader live in `pm-core` `core.architecture` (decided by the orchestrator through handle-open 2026-12-16, confidence 85: the file is written by a skill outside the Java modules, no Java module writes it, every closed schema of a config file kind and its loader `SchemaResource` live in `pm-core`, and `pm-workflow` and `pm-runtime` read it through `pm-core`), and the refusal travels in the query result as a typed member of the module answer that names the file and the rule, never only as a diagnostics line (decided 2026-12-16, confidence 78: the `degrade` class of the specification says the module is answered without its enrichment and says why, and a diagnostics-only refusal is dropped by a caller that reads the answer alone); a test shows the member present on a refused file and absent on a valid one and on an absent file. Each code claim fails at the head of main with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer


## Standing Constraints

- Package close (grilling pass 6, 2026-12-11, over 70 %): this plan is the named closer of `domain-extensions-and-architecture`. It follows every other plan of the package in this epic (PLAN-AR-01, -02, -03, -06, -07, -12, -13; the edges are under Dependencies and Sequencing), removes the package's row from `doc/plans/README.adoc`, deletes the package file and drops it from every `Relies on` cell. Task 3 (the discovery jobs) is PLAN-AR-13's in this repository, its job start owed to the assembly; a task still open at this plan's finalize is not closed silently: the plan rewrites the package's remaining tasks to the truth instead (R01) and does not delete the file.
- Out of scope: the resource routing, the URI parsing and the TOON encoding (`pm-mcp-server`); module discovery (PLAN-V2-14); the contracts, merges and resolvers (PLAN-AR-01, PLAN-AR-06); the build map and `derive-verification` themselves (PLAN-AR-02); the import scanners and the files-the-file-imports answer (dropped by the operator); the change map (parked PLAN-V2-78).
- Owed outside: to `plan-marshall/plan-marshall-mcp`: the `pm://architecture/*` resource routing; the enrolment check's real implementation and the working-tree listing behind the file-inventory seam (the git listing is PLAN-PV-01's contract operation); the writer of the enrichment status.
- Settled by the orchestrator (2026-12-11, over 90 %): the old question of PLAN-V2-14 on the owner of `derived-facts.json` rested on the claim that no class reads or writes the file, which the re-grounding contradicted. The specification decides it: `derived-facts.json` is a per-project store of owner class *cache* (`store-schemas/09`), read and written by `DerivedFactStore`/`DerivedFactsCodec` in `core.store` (old PLAN-V2-05, operator decision 12 of 18), and `module_discovery` is one of its kinds, written by the server-owned module discovery (`domain-extensions/03`, old PLAN-V2-14, running). This plan reads the snapshot through `DerivedFactStore` as an input value. If the landing of PLAN-V2-14 leaves the fact's write out, the orchestrator stages it as residue; this plan does not build it.
- The two capability vocabularies (`derivable` / `not_derivable` and `available` / `unavailable`) are never mixed in one answer.
- ADR rule (R11): next free number of `core-discovery` at outline time, renumbered against `origin/main` before finalize; never assume a number.
- No dependency or plugin is added; `pom.xml` is not edited; format version 1 stays (R13); no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

- Sequencing note (2026-12-11): the write of `module_discovery` that the decision above named as residue is staged as PLAN-AR-12 (deliverable 3), with the confinement and the module-set rule; read the snapshot as PLAN-AR-12 leaves it. (predecessor landing analysis, 2026-12-11, `.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/landings/PLAN-V2-14.md`).

## Claim Labels

- OBSERVED: the resource table, the Resource Contracts, the Empty Graph rule and the two capability vocabularies are `doc/specification/domain-extensions/03-module-discovery.adoc:82-123`; the resource `files/{+path}/neighbours` is specified as paired file, owning-module descriptor and adjacent modules, with no import list. **Update 2026-12-14 (cleanup, re-grounded at `a6fe02b0`):** the resource table and rules are at `03-module-discovery.adoc:83-119`: `files/{+path}/neighbours` `:101-102`, Resource Contracts `:117`, Empty Graph `:118`, the two capability vocabularies `:119`.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: table and rules now 03-module-discovery.adoc:83-119; neighbours :101-102, Resource Contracts :117, Empty Graph :118
- OBSERVED: no `pm://architecture` string and no `ArchitectureQueries` exist in `pm-*/src/main` at `5e1cef34`; `core.discovery` holds the module discovery of PLAN-V2-14 (#849) and none of this plan's classes; `core.architecture` holds only `EnrichmentOffer.java` and `package-info.java`; `DerivedFactStore` exists in `core.store`. The graph layout of #852 (`LayoutGraph`, `PositionedLayout`) lives in `pm-workflow`, which `pm-core` cannot import; `ModuleGraph` stays a pure query type. **Update 2026-12-13 (cleanup, re-grounded at `1a46e55e`):** `core.architecture` now also holds `AttributorCall`, `DerivationMerge`, `MergeDiagnostics`, `PathAttributionMerge` and `ResolverCall` beside `EnrichmentOffer` (PLAN-AR-01); `pm://architecture` and `ArchitectureQueries` are still absent.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no pm://architecture or ArchitectureQueries in src/main; core.architecture holds the listed classes; DerivedFactStore in core/store; LayoutGraph in pm-workflow
- OBSERVED: `pm-core/doc/developer/core-discovery.adoc` and the ADRs `core-discovery/001` to `004` exist at `5e1cef34` (PLAN-V2-14); PLAN-AR-02 and PLAN-AR-12 take numbers in the same directory.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: core-discovery.adoc and ADRs core-discovery/001-004 exist, now also 005 and 006
- OBSERVED: `GitOperations` of `pm-provider-git` has no tree-listing or ignored-listing operation (`GitOperations.java:35-163`), and `pm-core` has no dependency on a provider, so the file-inventory input is a value passed in. **Update 2026-12-13 (cleanup, re-grounded at `1a46e55e`):** `GitOperations` now offers `status` (changed, deleted, untracked and optional ignored path sets), `readTreeAt` (a tree listing at a revision), `mergeBase`, `diff` and `worktreeSha`; `pm-core` still has no dependency on a provider, so the file-inventory input stays a value passed in.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: GitOperations.java:48 worktreeSha, :61 status, :147 mergeBase, :161 readTreeAt, :217 diff; pm-core has no provider dependency; update holds
- OBSERVED (re-grounding 2026-12-11): the enrichment status (`responsibility`, `purpose`, `key_packages`) is model judgment stored under `.marshall/project-architecture/` and read as an opaque input; its writer is outside the package (`03-module-discovery.adoc:118`, `04-setup-state-machine.adoc:15`). **Update 2026-12-14 (cleanup, re-grounded at `a6fe02b0`):** the enrichment status is at `04-setup-state-machine.adoc:15` and `03-module-discovery.adoc:14`; the `:118` citation moved.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: 04-setup-state-machine.adoc:15 and 03-module-discovery.adoc:14 name the enrichment fields; old :118 citation moved
- Settled (grilling 2026-12-11, over 70 %): the enrolment check is a port answered by the assembly, and a read of an unenrolled project is a closed outcome of the query service (`03-module-discovery.adoc:121`; the specification does not place the check). **Update 2026-12-14 (cleanup, re-grounded at `a6fe02b0`):** the unenrolled-read refusal is at `03-module-discovery.adoc:117`.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: 03-module-discovery.adoc:117 refuses an unenrolled read (moved from :121); no enrolment port in core.architecture
- Settled (grilling 2026-12-11, operator, Q4): the hash surface of drift is the per-module descriptor hash PLAN-AR-12 adds to the `module_discovery` value beside the descriptor-tree hash (`input_digest`); at `5e1cef34` the snapshot carries only `descriptorTreeHash`, so without PLAN-AR-12 every module would be `indeterminate`. **Update 2026-12-13 (cleanup, re-grounded at `1a46e55e`):** the per-module descriptor hash exists now: `DiscoveredModuleFacts.descriptorHash`, written as `facts.descriptor_hash` beside `descriptor_tree_hash` (PLAN-AR-12, #876); the settled decision is realized and the `5e1cef34` premise is stale.
  - verdict: corroborated | checked_at: a6fe02b01cd5c025834af9541fcd2f20444dba99 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: DiscoveredModuleFacts.java:49,56 descriptorHash; ModuleDiscoveryFact.java:196 descriptor_hash beside descriptor_tree_hash; update holds

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/discovery/ArchitectureQueries.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/QueryResult.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/FileInventory.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/FileInventorySource.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleGraph.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/FileNeighbours.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/ImpactClosure.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/discovery/DriftReport.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/ArchitectureQueriesOverviewTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/ArchitectureQueriesGraphTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/ArchitectureQueriesFileNeighboursTest.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/discovery/ArchitectureQueriesImpactDriftTest.java` (new)
- `pm-core/doc/developer/core-discovery.adoc` [append]
- `pm-core/doc/adr/core-discovery/NNN-the-queries-answer-a-closed-result-type.adoc` (new; number at outline, R11)
- `doc/specification/domain-extensions/03-module-discovery.adoc`
- `doc/implementation-watch/domain-extensions.adoc`
- `doc/plans/domain-extensions-and-architecture.adoc`
- `doc/Traceability.adoc` [append]
- `doc/plans/README.adoc` (the close of `domain-extensions-and-architecture`, see Standing Constraints)
- `pm-core/src/main/java/de/planmarshall/core/discovery/OwningModule.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/DeriveVerification.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/DeriveVerificationTest.java`
- `pm-core/doc/adr/core-discovery/008-route-precedence-and-the-derived-verification-value.adoc`
- `pm-core/src/main/java/de/planmarshall/core/discovery/DiscoveryJobFacts.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleDiscoveryFact.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/RoutePrecedenceTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DeclarativeBuildSystemAxisBTest.java`
- `pm-core/src/main/java/de/planmarshall/core/architecture/PathAttributionMerge.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/PathAttributionMergeTest.java`
- `pm-core/src/main/resources/de/planmarshall/core/architecture/enriched.schema.json` (new)
- `pm-core/src/main/java/de/planmarshall/core/architecture/EnrichmentFile.java` (new)
- `pm-core/src/test/java/de/planmarshall/core/architecture/EnrichmentFileTest.java` (new)
- `doc/specification/domain-extensions/06-configuration.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/architecture/` except `PathAttributionMerge.java` (deliverable 5(d)) and the new `EnrichmentFile.java` (deliverable 8), and `core/domain/` (read through their public types), `pm-core/src/main/java/de/planmarshall/core/store/DerivedFactStore.java` (the snapshot arrives as a value), `pm-providers/`, `doc/plans/README.adoc`, `pom.xml`.


## Dependencies and Sequencing

- Depends on: PLAN-AR-01, PLAN-AR-02, PLAN-AR-03, PLAN-AR-06, PLAN-AR-07, PLAN-AR-12, PLAN-AR-13
- Dependency note (grilling pass 6, 2026-12-11): PLAN-AR-03, PLAN-AR-07 and PLAN-AR-13 are edges so that this plan closes the package last; no code of AR-03 or AR-07 is read, and the job facts of AR-13 reach this plan through the graph of PLAN-AR-06.
- Dependency note (grilling 2026-12-11): PLAN-AR-12 writes the `module_discovery` fact this plan reads and adds the per-module descriptor hash the drift report certifies against.
- Waits outside this epic: PLAN-V2-14 has landed (#849). PLAN-PV-01 (providers epic): the tree listing is a seam here, so the landing does not wait on it, but the real answer does.
- Sibling plans: PLAN-AR-02 also adds classes to `core.discovery` (file-disjoint) and appends to `core-discovery.adoc` (the later plan merges the base first). The parked PLAN-V2-78 `change-map` declares `core/discovery/` and follows this plan.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-08-architecture-queries.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
