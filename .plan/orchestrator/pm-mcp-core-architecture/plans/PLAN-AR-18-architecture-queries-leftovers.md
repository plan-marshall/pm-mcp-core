# PLAN-AR-18: The architecture queries, second round: the secure enrichment read, the decided enrichment contract, the byte-stable answers and the linear closures

epic: pm-mcp-core-architecture
workstream: WS-01-architecture-and-queries
lane: runbook
package: domain-extensions-and-architecture (task of the architecture queries; PLAN-AR-08 landed and the package stays open for its owed-outside remainder, so this plan does not touch the package row of `doc/plans/README.adoc`)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-18-architecture-queries-leftovers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R19, R20, R23, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-architecture.adoc` and `pm-core/doc/developer/core-discovery.adoc` (both exist, extended); ADR directories `pm-core/doc/adr/core-architecture/` and `pm-core/doc/adr/core-discovery/` (next free number of each at outline time, R11; ADR core-architecture/007 and core-discovery/008 are extended where they hold the decision).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the merge commit of PLAN-AR-08 (`ab102e91f`, #1001); re-read each point at the head of `main` before you scope on it, and say in the progress note what you found.

## Objective

Close what the three-layer reading of the landing of PLAN-AR-08 (`landings/PLAN-AR-08.md`) found in the enrichment file and the architecture queries that are not the data-source and test-gap defects PLAN-AR-15 takes (its deliverables 7 and 8): the secure no-follow read and the closed schema are claimed and never exercised, three decisions the lane took silently (the required members of the enrichment file, the definition of a repository-wide test module, the flipped command order) are settled and recorded, the overview is not byte-stable, the closures of the graph and the impact are quadratic, and four tests pin less than they say.

## Provenance

- `landings/PLAN-AR-08.md` of this epic (the drain of 2026-12-17, PR #1001, merge `ab102e91f`), three-layer analysis by one read-only leaf; every `checked` point below was re-read by the orchestrator at the merge commit or is recorded in the landing on the leaf's word. Points this plan does not take stay in that record.
- Staged by the orchestrator under standing rule R22 point 3 (revision s3): the majors went into PLAN-AR-15 as far as its cap of eight deliverables allowed (the data source and the test gaps, which share its files); the rest is no location of any other staged plan, so one specialised leftover plan; none asked. Five deliverables, the cap of a plan staged from scratch.

## Deliverables

Five deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found.

1. **The secure enrichment read and the closed schema are exercised (tests first, R10; PLAN-AR-08 landing L3-3, L3-4, L3-5).**
   - Done when: (a) `EnrichmentFile.read` (`EnrichmentFile.java:239-334`) is tested for the refusals the lane's tests never reach: a symlink to a file inside the root (matched control: the same file unlinked reads), a symlink to a file outside the root (`outside_project_root`), a symlinked `.marshall` directory, an unreadable document (`unreadable_document`, with `@EnabledOnOs` where the operating system decides), and the behaviour where the file system has no `SecureDirectoryStream` (stated in the guide: refused as `unreadable_document` or read through a named fallback — the choice is made at the outline and recorded in ADR core-architecture/007); the claims "secure no-follow read" and "schema-derived validation" of the landing are either proved by these tests or reworded in the guide and the ADR to what holds; (b) the rules the lane states as "closed at every level" are each a test: a `key_packages` entry with an undeclared member, a missing `package`, a missing `description` and a non-string component, a `purpose` of the wrong type, and a top level that is no object, each with its refusal code; (c) one differential test feeds the same documents to `EnrichmentFile` and to the JSON Schema (`enriched.schema.json` through the schema validation `pm-core` already has) and asserts they agree on accept and refuse, so a property added to the schema that the Java validator does not know fails the build; the hard-coded `const 1`, `additionalProperties:false` and `purpose`/`key_packages` logic (`:339-492`) is read from the schema where it can be, and the remainder named in the guide; (d) a module id that carries `/`, `..` or a character outside the identifier grammar is refused before `relativePath(module)` (`:226-229`) builds a path, and an `InvalidPathException` is reported as its own rule, not as `not_regular_file`; (e) `EnrichmentFileTest.SingleReader.noOtherReaderExists` (a source-text scan with a hard-coded `assertEquals(1, readers.size())`) is replaced by a class-level architecture check that fails when a second class reads `enriched.json`, with a negative control. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The three decisions the lane took silently are settled and recorded (R07, R11; PLAN-AR-08 landing L1-4, L1-5, L1-6, L3-6, L3-18).**
   - Done when: (a) the required members of the enrichment file: `enriched.schema.json` requires `module_path` and `responsibility`, the setup specification (`04-setup-state-machine.adoc`) defines an unenriched module as one without `responsibility`, and the writer of the file is outside the Java modules; the operator's decision (see Standing Constraints) is applied: the schema, the refusal of a file without the members, the sentence in `04-setup-state-machine.adoc` and ADR core-architecture/007 say the same thing, and the attribution of the design in that ADR names what handle-open settled (the placement and the typed member), not the required members; (b) the definition of a repository-wide test module (`ImpactClosure.WHOLE_TREE_TEST_SUFFIXES`, `:41-42,69-75`) is the operator's decision applied: the list is recorded in an ADR (core-discovery, next free number) with the rule that picks a module, the guard of `PM-WATCH-EXT-10` ("a standard in A checked by a test in B selects B") is tested against what the list actually does, and a parent or root module is not repository-wide only because a nested module carries such a test (`ImpactClosure.java:104-118`); (c) `DeriveVerification.COMMAND_ORDER` runs the whole tree before a module (the comment, the guide and ADR 008 state it; the lane flipped the comparator, which compared `MODULE < WHOLE_TREE` at the base, `VerificationPlan.java:44-50`): ADR core-discovery/008 records that the returned order changed and why, the guide's order table is derived from the comparator by a test, and the landing text of this plan states the change of a returned value; (d) `impact(emptyList)` (`ArchitectureQueries.java:418`) is a refused request, not a successful closure made of the repository-wide test modules. Done-when (c) is a decision of the orchestrator at confidence 80, the direction the lane's own comment and the guide state, reversible by the operator before the plan is emitted or through the mailbox once it runs.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The answers are byte-stable, consistent and honest about what failed (tests first, R10; PLAN-AR-08 landing L3-9, L3-12, L3-13, L3-14, L3-17).**
   - Done when: (a) `ModuleSummary.buildSystems` is built as a `TreeSet` and then `Set.copyOf`-ed (`ArchitectureQueries.java:136-146,294-296`), which loses the order, and `Overview.enrichment.refusedFiles` follows the caller's module order: both are sorted collections, a test serialises the overview of two differently ordered inputs and asserts equal bytes; (b) `graph()` and `neighbours()` answer the same `graph_edges_unknown` as `impact` and `FileNeighbours.adjacent` when a resolver failed (`ModuleGraph.java:217-243`, `ArchitectureQueries.java:260-280`), or the guide states why they do not and the answer carries the failed resolvers; a test per query with a matched control; (c) the unreachable `Unattributed` and `Refused` arms of the switch in `FileNeighbours` (`:148-176`) and the suppressed unchecked cast are removed, and an edge whose far end is no known module (`:160-163`) is reported, not dropped silently; (d) a refused build map is not `null` (`ArchitectureQueries.java:560-566`): `whichModule` carries the refusal reason beside the provenance string; (e) `EdgeDerivationAxis.all()` (`EdgeDerivationAxis.java:~72-76`) is derived from the sealed permits, and `mayDeriveEdgesFor` (`~58-60`) does not depend on the resolver id equalling a build-system name; a test fails when a permitted resolver is omitted. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The closures are linear (tests first, R10; PLAN-AR-08 landing L3-10, L3-11, L3-15).**
   - Done when: (a) `ModuleGraph.layers` (`ModuleGraph.java:187-210`) is linear in the nodes and edges (the edges indexed by `fromModule`), and a test builds a chain of 10 000 modules under `assertTimeoutPreemptively` and asserts the layer count, so a skipped computation cannot pass; (b) `ImpactClosure`'s search for a test under a module prefix (`:104-118`) indexes the tracked paths per prefix once and allocates no string per path and module; a test with many modules and many tracked paths under the same timeout asserts a sentinel closure; (c) the `while (startsWith("./"))` loop of `PathAttributionMerge.normalizeSpelling` (`:253-263`) is linear on a path of `./` repeated to the bound, and a blank path is refused by the owning-module lookup, not owned by the root module (`OwningModule.java:110-118`); a drive-relative `C:x` is refused as the absolute spellings are, or the guide states why it is not (decided at the outline); (d) the pinned doc claim "a `//` after the complete root spelling still matches" has a test. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The tests of D6 and D7 pin what they are named for (tests first, R10; PLAN-AR-08 landing L2 D6, D7, L3-16).**
   - Done when: (a) `routesANonePathInAWidenedDomain` cannot fail on removing the widening, because the NONE branch ignores `widenedDomains` (`routeToDomainVerbs`): it is renamed to what it pins, and a test that the widening changes the answer for a path that is not NONE is added, each with a failing run at the head against a mutant; (b) `ordersTheDerivedPlan` fails when `.sorted()` is removed from a plan built from a `HashSet`: the input is built so that a missing sort changes the result deterministically; (c) the structural guard `DeclarativeBuildSystemAxisBTest.callsTheSharedRoutePrecedenceRule` fails when Axis B keeps a private copy of the rule beside a call, with a negative control; (d) the fixtures of `ArchitectureQueriesFileNeighboursTest` stay as PLAN-AR-15 rebuilt them (deliverable 7 there); this plan does not touch them. Each code claim fails at the head with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Not taken here, kept in `landings/PLAN-AR-08.md`: the spec contradictions of the archived PLAN-AR-08 (L1-2, L1-3, L1-7, L1-8, L1-9, L1-10), the observation that the base-failure evidence of D1 to D4 and D8 was a compile failure, the Javadoc `@param`/`@throws` gaps on `ModuleGraph.transitiveReverseDependents` and `ModuleGraph.of`, the fixture-realism remark of D3 (rebuilt by PLAN-AR-15 deliverable 7), and the lane report's unverifiable counts.
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp`: unchanged from PLAN-AR-08 (the discovery job registration and lazy start, the write-path call, the writer of `enriched.json`, which must carry `module_path` and `responsibility` once deliverable 2(a) settles them).
- Out of scope: `pm-runtime`, the writer of the enrichment file, URI decoding (`%2e`, owed to the assembly), and the secure read on Windows beyond the stated behaviour.
- Operator decisions owed (R07), carried in the anchor's OPERATOR DECISIONS and put to the operator by `handle-open` before this plan is emitted, not at its outline: (1) which members of the enrichment file are required (`module_path`, `responsibility`, both, neither) and what a file without them means for "unenriched"; (2) the definition of a repository-wide test module (the suffix list the lane invented, a different rule, or a declared field). Settled by the orchestrator: deliverable 2(c) at confidence 80, reversible.
- ADR rule (R11): ADR core-architecture/007 and core-discovery/008 are extended where they hold the decision; the repository-wide test module rule is a new ADR in core-discovery, numbered at outline against `origin/main`.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-core -am` green.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `EnrichmentFileTest` exercises the refusal codes of the document content and none of `outside_project_root`, `unreadable_document`, a symlinked file or directory, or the secure stream; `SingleReader.noOtherReaderExists` is a source-text scan with `assertEquals(1, readers.size())` (landing Layer 2, D8).
  - verdict: corroborated | checked_at: ab102e91ff829d26f5fa236dacc0801086b0a57c | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: no outside_project_root, unreadable_document or symlink test in EnrichmentFileTest; SingleReader scan at :266-283, read at ab102e91f
- OBSERVED: `ModuleGraph.layers` is O(layers × nodes × edges) (`ModuleGraph.java:187-210`), `ModuleSummary.buildSystems` is a `TreeSet` copied through `Set.copyOf` (`ArchitectureQueries.java:136-146,294-296`), `DeriveVerification.COMMAND_ORDER` sorts the whole tree first while the base comparator ordered `MODULE < WHOLE_TREE` (`VerificationPlan.java:44-50`).
  - verdict: corroborated | checked_at: ab102e91ff829d26f5fa236dacc0801086b0a57c | by: pm-mcp-core-architecture/analyze | rescoped: n/a | evidence: layers() :187-212 O(layers*nodes*edges); ModuleSummary TreeSet then Set.copyOf at :136-146,292-297, read at ab102e91f
- HYPOTHESIS: a file system without `SecureDirectoryStream` refuses every present enrichment file as `unreadable_document` — confirm or refute by the secure read's own code path and a test with `@EnabledOnOs` (verify-at-outline).
- HYPOTHESIS: Jackson's default nesting-depth limit bounds the document an enrichment file may carry and `StrictJson.factory()` does not change it — confirm or refute at `StrictJson` before deliverable 1 states a bound (verify-at-outline).
- Settled (orchestrator, 2026-12-17, 80): the whole tree runs before a module (deliverable 2(c)).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/architecture/EnrichmentFile.java`
- `pm-core/src/main/java/de/planmarshall/core/architecture/PathAttributionMerge.java`
- `pm-core/src/main/resources/de/planmarshall/core/architecture/enriched.schema.json`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ArchitectureQueries.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ModuleGraph.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/ImpactClosure.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/FileNeighbours.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/OwningModule.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/DeriveVerification.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/VerificationPlan.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/EdgeDerivationAxis.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/EnrichmentFileTest.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/PathAttributionMergeTest.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/ArchitectureQueriesOverviewTest.java` [append]
- `pm-core/src/test/java/de/planmarshall/core/discovery/ArchitectureQueriesGraphTest.java` [append]
- `pm-core/src/test/java/de/planmarshall/core/discovery/ArchitectureQueriesImpactDriftTest.java` [append]
- `pm-core/src/test/java/de/planmarshall/core/discovery/DeriveVerificationTest.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/RoutePrecedenceTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DeclarativeBuildSystemAxisBTest.java`
- `pm-core/doc/adr/core-architecture/007-the-enrichment-file-is-closed-by-a-schema-and-degrades-by-a-typed-refusal.adoc`
- `pm-core/doc/adr/core-discovery/008-route-precedence-and-the-derived-verification-value.adoc`
- `pm-core/doc/developer/core-architecture.adoc` [append]
- `pm-core/doc/developer/core-discovery.adoc` [append]
- `doc/specification/domain-extensions/04-setup-state-machine.adoc` [append]
- `doc/implementation-watch/domain-extensions.adoc` [append]
- `doc/Traceability.adoc` [append]

Fixture documents live below `pm-core/src/test/resources/` and are written for the test (R19 allows a new fixture file beside its test). The new ADR of deliverable 2(b) is a new file under `pm-core/doc/adr/core-discovery/`, numbered at outline.

## Dependencies and Sequencing

- Depends on: PLAN-AR-15
- Waits outside this epic: none (R23).
- Sibling plans: PLAN-AR-15 (staged) rewrites `ArchitectureQueries.java`, `ImpactClosure.java`, `FileNeighbours.java` and the three query test classes in its deliverables 7 and 8, so this plan follows it rather than runs beside it. PLAN-AR-08 has landed (#1001). Appends to `doc/Traceability.adoc` and `doc/implementation-watch/domain-extensions.adoc` are appends on both sides.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-18-architecture-queries-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
