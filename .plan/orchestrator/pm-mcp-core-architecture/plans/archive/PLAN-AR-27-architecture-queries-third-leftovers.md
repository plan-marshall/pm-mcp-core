# PLAN-AR-27: The architecture queries, third round: tests that can fail for their claim, guards that see every variant and statements that match the code

epic: pm-mcp-core-architecture
workstream: WS-01-architecture-graph-and-queries
lane: runbook
package: architecture-graph-and-queries (task of the edge resolver list, the derived verification plan, the enrichment reader and its guards; the package row of `doc/plans/README.adoc` is not touched)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-AR-27-architecture-queries-third-leftovers.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s5), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. A Done-when that asks for a failing run at the head of a behaviour that was already right is reported as a pin and says so; it is not counted as met by evidence it cannot have. Self-review runs before each pull request, not once at the end of the run. Code you add after the last bot review is read by the bot again: re-trigger the required reviewer after the last code commit and wait for its review of that head before you merge.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24. R12 only if a deliverable needs a log record (none expected).

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-architecture.adoc`, `core-discovery.adoc` and `core-domain.adoc` (all exist, extended); ADR directories `pm-core/doc/adr/core-domain/` and `pm-core/doc/adr/core-architecture/` (next free numbers at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing` and `ref-asciidoc`; say in the first progress note which you read.
- **Verify first.** Every code claim below was read at the merge commit of PLAN-AR-25 (`77d48b3d4a05547b344d55e39e924e108a9b9151`, #1111); re-read each point at the head of `main` before you scope on it, and say in the progress note what you found.

## Objective

Close what the three-layer reading of the landing of PLAN-AR-25 (`landings/PLAN-AR-25.md`) found and left unsaid: two tests carry a display name that states a behaviour the test cannot observe (the construction of resolvers inside a graph query, and the wiring of the derived plan to its ordering seam); the guard of the build-map precedence rule covers one package and one call shape; the decision to list the edge resolvers in a holder instead of reflecting over the permits has no ADR; and four statements about the guards, the nesting bound and the traceability of the new classes say less or more than the code holds.

## Provenance

- `landings/PLAN-AR-25.md` of this epic (the drain of 2026-12-20, PR #1111, merge `77d48b3d4`), three-layer analysis by one read-only leaf; the orchestrator re-read the points named here at the merge commit.
- Staged by the orchestrator under standing rule R22 point 3 (revision s5): no staged plan holds `core.architecture`, `core.discovery` or `core.domain` edges (PLAN-AR-26 holds the catalogue records), so one specialised leftover plan; none asked, no design question. Three deliverables. The landing found no blocker and no major; the items below are the tests that cannot fail for their claim and the statements the standing rules make a deliverable. The minors stay in the landing record.

## Deliverables

Three deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first, captures its failing run at the head where it claims a defect, and says in the progress note what it found.

1. **The two tests observe what their names claim (tests first, R10; PLAN-AR-25 landing U-1, U-2, L3-1, L3-2).**
   - Done when: (a) re-read at the head first: `ArchitectureQueriesGraphTest.answersManyModuleQueryWithTheBuiltResolverList` (display name "answers a query over many modules without constructing resolvers again", `:112-133` at the merge commit) collects the instances that its own two `EdgeDerivationAxis.all()` calls return around `graph()` and never observes a construction inside the query, so a change that makes `ModuleGraph.edgesKnownFor` build its own resolvers while `all()` stays cached passes it, and it duplicates `EdgeDerivationAxisTest.buildsTheResolverListOnce`: the query's construction count is observed through a seam (a counting supplier handed to the graph, a lambda or EasyMock, no hand-written double) with a failing run at the head against an injected per-module construction, or the display name is cut to what the test shows and the duplicate is removed; (b) `DeriveVerificationTest.derivedPlanCarriesTheDocumentedOrder` (display name "derives the plan through the ordered seam") has no assertion that separates the seam from any other sort, and `ordersTheDerivedPlan` feeds the seam `DeriveVerification.ordered` a fixed list, so a `derive()` that stops calling `ordered()` (`DeriveVerification.java:158`, for example `List.copyOf(commands)`) passes the deterministic test and is caught only by the hash-order test, which holds MODULE-free commands (WHOLE_TREE maven plus documentation): the wiring of `derive()` to `ordered()` is pinned by a test whose input mixes MODULE and WHOLE_TREE commands of two domains and fails when the call is dropped, with a failing run at the head against the injected edit; (c) each display name states what its test shows; the progress note lists the edit each test would catch. Each code claim fails at the head with a failing run id or is reported as a pin.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The guards see every variant of the defect they name (tests first, R10; PLAN-AR-25 landing L3-3, U-3).**
   - Done when: (a) re-read at the head first: `DeclarativeBuildSystemAxisBTest` (`:222-249`) flags a direct call of `BuildMapRoute.claims` outside `RoutePrecedenceRule` in the package of the permitted axis classes (`core.domain..`), and the reader guard `EnrichmentFileReaderArchTest` got the method-reference handling in the same plan while this one did not: a private copy of the precedence rule through a method reference (`BuildMapRoute::claims`), through an alias in another package of `pm-core` (`core.discovery`), or through a stream pipeline in a helper is not flagged; the guard covers method references and the packages that may reach the rule, with a negative control per variant (a fixture class each), or the guide (`core-domain.adoc`) names exactly the variants it does not see; (b) the statement "the closed rules are held by `EnrichmentFileReaderArchTest`" (`core-architecture.adoc` near `:273`) is true for the `pm-core` main classes only; the scope limit is stated, with the module that would need its own guard if another module reads the enrichment file (none today); (c) the closed allowed-caller lists name each allowed class and each list entry has a test that fails when the class stops calling (a stale entry of the list is reported), or the guide says the lists are not checked for staleness. Each guard claim fails at the head with a failing run id or is reported as a pin.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The decision, the traces and the statements match the code (verify first; PLAN-AR-25 landing conformance and U-4).**
   - Done when: (a) the decision to replace the reflective `EdgeDerivationAxis.all()` of PLAN-AR-18 by the listed holder `EdgeDerivationAxisResolvers` (and not by a `reflect-config.json` registration) is recorded in an ADR of `pm-core/doc/adr/core-domain/` (R11: one ADR per design decision; the diff of #1111 holds none), with the alternative, the reason (no reflection, no native-image metadata, the permits-clause test as the guard) and the owed native build (R24); (b) `EdgeDerivationAxisResolvers` keeps a hand-written private constructor on a static-only holder, where every sibling holder of `core.domain` is a Lombok `@UtilityClass` (CLAUDE.md): the holder follows the rule or the Javadoc says why a class that holds one constant is not one; (c) `doc/Traceability.adoc` lists `EdgeDerivationAxis` (near line 5623) and does not trace the new class `EdgeDerivationAxisResolvers` and the guard fixtures (`EnrichmentOverrideCallerFixture`, `EnrichmentOverrideReferenceFixture`, `AxisBPrivateCopyHelperFixture`) to their requirement; the rows are added; (d) the Javadoc of `IgnoredPathSource` narrates a removal ("were removed ... R24") in a public contract: the Javadoc states the contract and the history lives in the owed-outside row; (e) the nesting bound of the enrichment document is stated by the guide (`core-architecture.adoc`) as what it is: the default read constraint of the Jackson factory behind `StrictJson` (a third-party default of the version the parent POM manages, read with the version and the limit), the refusal `malformed_document` and the fact that the detail carries the exception's `getMessage()` (`JsonValue.java:140-150`, the `catch (IOException)` branch of a non-`JsonParseException` depth failure), whose text may carry a location and, in some Jackson versions, an excerpt of the source: the detail uses the original message, or the guide states what the message may carry; a test pins the refusal and does not pin the Jackson message text (L3-4, L3-5 of the landing: a Jackson upgrade would fail the test and not fail safe). Each statement item names the sentence, the file and the evidence in the progress note.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Not taken here, kept in `landings/PLAN-AR-25.md` as minors: the spec's Expected Surface listed `ModuleGraph.java`, `PathAttributionMerge.java`, `ArchitectureQueries.java`, `ArchitectureQueriesImpactDriftTest.java` and `Traceability.adoc` and the plan touched none of them (statement branches), while `DeriveVerification.java`, `EdgeDerivationAxisResolvers.java`, `EnrichmentFileTest.java`, `ArchitectureQueriesGraphTest.java`, `core-domain.adoc` and `02-merge-algorithms.adoc` were touched and not listed (all explained); `relativePath` is public and unvalidated and nothing outside `pm-core` references `EnrichmentFile`; the symbolic-link test is not `@EnabledOnOs` (the sibling tests have the same pattern); the free text of a refused build map in `Provenance.source` (`ArchitectureQueries.java:630`) is documented as an exception and its sanitising was not read; the code behind the statement-only items D2(a), D2(c) and D3(a) to D3(f) of the previous plan has no failing run and none was possible; the evidence orders of the narrative (test-first, mutation-after) cannot be verified by reading and the test and production changes of D1 and D4 sit in one commit each (`68fa67bfa`, `1c09ed2af`).
- Owed outside (R24), to `plan-marshall/plan-marshall-mcp`: the native build of `pm-mcpd` against the listed resolver holder, named by the ADR of deliverable 3(a); the rest unchanged from PLAN-AR-25.
- Out of scope: `pm-runtime`, the enrichment file writer, the catalogue records (PLAN-AR-26), `core.build` (PLAN-AR-23) and `core.domain.documentation` (PLAN-AR-24).
- Operator decisions owed (R07): none. Settled by the orchestrator: none beyond the placement.
- ADR rule (R11): deliverable 3(a) writes the one new record, numbered at outline against `origin/main`; ADR core-architecture/007 is extended where it holds the nesting statement.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double (a lambda seam or EasyMock is not one).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; **run it again after the last review commit**), targeted `-Dtest` and per-module `pm-core` runs, `verify -Pcoverage -pl pm-core -am`, `verify -Pintegration-tests -pl pm-core -am` green.
- Review: re-trigger the required reviewer after the last code commit and wait for its review of that head; every thread is replied to and resolved before the merge, and the gate is read again after the last push (`runbook_lane review-gate`).
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: `ArchitectureQueriesGraphTest.answersManyModuleQueryWithTheBuiltResolverList` collects only the instances that its own two `EdgeDerivationAxis.all()` calls return and observes no construction inside `graph()` (`ArchitectureQueriesGraphTest.java:112-133` at the merge commit of PLAN-AR-25).
  - verdict: corroborated | checked_at: 6ba08951cc0aeeab5348b1c6147da156befd8445 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no declared path changed since the anchor 77d48b3d4 (git diff 77d48b3d4 HEAD over the 17 declared paths is empty apart from append-only shared documents)
- OBSERVED: `EdgeDerivationAxis.all()` returns `EdgeDerivationAxisResolvers.ALL`, a `List.of` of eight instances in resolver-id order, and the holder carries a hand-written private constructor (`EdgeDerivationAxis.java:66-80`, `EdgeDerivationAxisResolvers.java:14-34`).
  - verdict: corroborated | checked_at: 6ba08951cc0aeeab5348b1c6147da156befd8445 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no declared path changed since the anchor 77d48b3d4 (git diff 77d48b3d4 HEAD over the 17 declared paths is empty apart from append-only shared documents)
- OBSERVED: `DeriveVerification.derive` collects a `HashSet` (`:153`) and hands it to `ordered(...)` (`:158`), whose body is `commands.stream().sorted(COMMAND_ORDER).toList()` (`:168-170`).
  - verdict: corroborated | checked_at: 6ba08951cc0aeeab5348b1c6147da156befd8445 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no declared path changed since the anchor 77d48b3d4 (git diff 77d48b3d4 HEAD over the 17 declared paths is empty apart from append-only shared documents)
- OBSERVED: the merge diff of #1111 holds no new ADR (the doc files are `core-architecture/007`, `core-discovery/011` and the guides, the watch, the owed-outside register and one specification file).
  - verdict: corroborated | checked_at: 6ba08951cc0aeeab5348b1c6147da156befd8445 | by: pm-mcp-core-architecture/cleanup | rescoped: n/a | evidence: no declared path changed since the anchor 77d48b3d4 (git diff 77d48b3d4 HEAD over the 17 declared paths is empty apart from append-only shared documents)
- HYPOTHESIS: a Jackson depth failure surfaces in the `malformed_document` detail with the library's own message text, which can carry a location and an excerpt in some versions: read the Jackson version the parent POM manages and run it before deliverable 3(e) scopes on it.

## Expected Surface

- `pm-core/src/test/java/de/planmarshall/core/discovery/ArchitectureQueriesGraphTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/EdgeDerivationAxisTest.java`
- `pm-core/src/main/java/de/planmarshall/core/domain/EdgeDerivationAxisResolvers.java`
- `pm-core/src/main/java/de/planmarshall/core/discovery/DeriveVerification.java`
- `pm-core/src/test/java/de/planmarshall/core/discovery/DeriveVerificationTest.java`
- `pm-core/src/test/java/de/planmarshall/core/domain/DeclarativeBuildSystemAxisBTest.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/EnrichmentFileReaderArchTest.java`
- `pm-core/src/test/java/de/planmarshall/core/architecture/EnrichmentFileTest.java`
- `pm-core/src/main/java/de/planmarshall/core/architecture/EnrichmentFile.java`
- `pm-core/src/main/java/de/planmarshall/core/build/IgnoredPathSource.java`
- `pm-core/doc/adr/core-architecture/007-the-enrichment-file-is-closed-by-a-schema-and-degrades-by-a-typed-refusal.adoc`
- `pm-core/doc/developer/core-architecture.adoc` [append]
- `pm-core/doc/developer/core-discovery.adoc` [append]
- `pm-core/doc/developer/core-domain.adoc` [append]
- `doc/implementation-watch/domain-extensions.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/plans/owed-outside.adoc` [append]

A new ADR below `pm-core/doc/adr/core-domain/` is part of deliverable 3(a); new fixture classes below `pm-core/src/test/java/` are part of deliverable 2 (R19 allows a new fixture file beside its test).

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none (R23).
- Sibling plans: PLAN-AR-22 and PLAN-AR-25 have landed. PLAN-AR-26 (staged) touches the catalogue records and `core.domain` registries (`DomainDescriptorRegistries`, `ShippedLabelsCheck`, `DomainCatalog`) and appends to the owed-outside, watch and traceability files: appends on both sides. PLAN-AR-23 and PLAN-AR-24 (staged) touch other packages; both append to the same three files.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-architecture/plans/PLAN-AR-27-architecture-queries-third-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
