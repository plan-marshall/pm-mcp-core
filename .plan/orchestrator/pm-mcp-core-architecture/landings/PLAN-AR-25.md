# Landing Analysis: PLAN-AR-25 — The architecture queries, second round (leftovers of PLAN-AR-18)

epic: pm-mcp-core-architecture
workstream: WS-01
pr: #1111 (merge `77d48b3d4a05547b344d55e39e924e108a9b9151`, on `origin/main`, merged 2026-12-20T01:30:34Z, its parent is `f61e4f525`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-20 from the inbox message `rb-ar-25-architecture-queries-second-leftovers-001.md` (a runbook-lane landing, stamped 2026-12-20T01:43:36Z, harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`), after verifying each claim against git, the CI abstraction and the provider. A claim of the lane is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1111 is `merged` at `77d48b3d4` (`ci pr queue-state`: no queue entry), an ancestor of `origin/main`; 25 files, +543/-109: seven under `pm-core/src/main` (the resolver holder, `EdgeDerivationAxis`, `DeriveVerification`, `EnrichmentFile`, `IgnoredPathSource`, `ImpactClosure`, the discovery guide anchors), twelve under `pm-core/src/test` (three of them new fixtures) and six documentation files. The lane reports `deliverables_done=4` of 4, every Done-when met. The merge parent is `f61e4f525`, a descendant of the land `0112a7456`; the narrative's failing runs at `0112a745` therefore name an earlier branch point.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 The edge resolver list built once, native-image safe | shipped-modified: (a) the listed holder was built, the query-level construction count was not (L3-1); (b) built, the listed-permits branch; (c) built | `EdgeDerivationAxis.java:66-80`, `EdgeDerivationAxisResolvers.java:14-34`, `EdgeDerivationAxisTest.buildsTheResolverListOnce` / `listsEveryPermittedResolver` |
| D2 The enrichment reader's claims | shipped-modified: (a) and (c) are statement rewordings, no test makes `NOFOLLOW_LINKS` decide; (b) and (d) are pins; (e) is a statement | `EnrichmentFile.java:66-75`, `EnrichmentFileSecureReadTest.readsASymlinkedMarshallDirectoryInsideTheRoot`, `EnrichmentFileTest.refusesADeeplyNestedDocument` |
| D3 The statements match the code | shipped-as-specified, as statements; (e) took the statement branch because the provenance record has no detail slot (L1-11) | `IgnoredPathSource`, `core-discovery.adoc`, `owed-outside.adoc`, `core-architecture.adoc` |
| D4 The guards and the order test can fail | shipped-modified: (a), (b) built with controls; (c) built with a production seam, its wiring covered only by a probabilistic test (L3-2) | `EnrichmentFileReaderArchTest`, `DeclarativeBuildSystemAxisBTest`, `DeriveVerification.ordered` |

## Three-Layer Analysis

The landing was read on three layers — the spec, the deliverable trace and the merged code — by one read-only leaf (`execution-context-level-3`, resolved on the `orchestrator.analyze` surface), and the orchestrator re-read the points recorded below as `re-read` at their `file:line` at the merge commit (`git show 77d48b3d4:path`). The reading is **by reading, no build, no test run, no write**: what only a run could show is tagged `not shown by reading`, never left as clean.

- **Dispatch:** one read-only leaf per landing — reason: four deliverables with fifteen lettered conditions over twenty-five files, each a claim about a test that can or cannot fail. The spec and the lane's narrative reached it as plain data copies outside `.plan/`; the leaf did not open the progress or log files, so every evidence-order claim of the narrative (test-first, mutation-after) is taken from the narrative's own text. The leaf wrote two scratch copies in the scratchpad (not in the repository).
- **Verdict:** layer 1 findings — 14 (11 confirm, 2 refute, 1 partly); layer 2 findings — 4 unborne statements and 11 items reported as pins or statements; layer 3 findings — 0 blocker, 0 major, 5 minor, 4 info.
- **Re-read by the orchestrator at the merge commit:** `EdgeDerivationAxisResolvers.java:14-34` and `EdgeDerivationAxis.java:66-80`; `ArchitectureQueriesGraphTest.java:112-133`; the file list of the merge diff for an ADR; the parent's `DeriveVerification.java:153,158,168-170`. The remaining `checked` rows are the leaf's.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | `EdgeDerivationAxis.all()` built the list by reflection on every call and `ModuleGraph.edgesKnownFor` calls it once per module | checked | confirms | the parent's `getPermittedSubclasses` plus `newInstance` per call; `ModuleGraph.java:348` unchanged |
| L1-2 | `pm-core` carries native-image metadata for resources only | checked | confirms | only `pm-core-catalogues/resource-config.json` under `META-INF/native-image` |
| L1-3 | `EnrichmentFile.read` resolves the real path before the secure open, so `NOFOLLOW_LINKS` cannot decide a test; the Javadoc claims a post-check replacement is refused | checked | confirms | the parent's `EnrichmentFile.java:318,344,385,390`, Javadoc `:69`; no link-swap test (established by reading the tests) |
| L1-4 | `IgnoredPathSource.ignoredPaths()` already declared `throws IOException` before #1100 | checked | confirms | `f0c60d421:IgnoredPathSource.java` |
| L1-5 | the two-argument `ModuleDiscovery.discover` is gone and has no consumer here | checked | confirms | `git grep` finds only three-argument callers; `IgnoredPathSource.of(` and `.unreadable(` have no callers |
| L1-6 | the two- and three-argument `ImpactClosure.repositoryWideTestModules` build `OwningModule` with an empty `AttributionTable` | checked | confirms | the parent's `ImpactClosure.java:101` |
| L1-7 | `core-architecture.adoc` says `normalizeSpelling` trims, and the code preserves whitespace | checked | confirms | `PathAttributionMerge.java:250-267` |
| L1-8 | the parity statement "a new property fails the build when the reader does not know it" overreaches | checked | confirms (partly) | the reader derives the keywords (`EnrichmentFile.java:404-434`); the spec's example keywords `minLength`, `pattern`, `minItems` appear nowhere in `enriched.schema.json`, so feeding violating samples would have been vacuous and the narrowing branch was the only sound one |
| L1-9 | HYPOTHESIS: Jackson's default nesting limit refuses a 1 MiB `[[[` document before the recursive reader overflows | checked (code), not_shown (the number) | confirms | `JsonValue.parse` opens `StrictJson.factory()` (`StrictJson.java:412`, `new JsonFactory()` at `:62`), no depth guard in `JsonValue.java:178-214`; the Jackson version cannot be read from the repository (the parent POM manages it); the lane's narrative that the AR-18 "refuted" statement is wrong is supported by the code |
| L1-10 | D2(e): `relativePath` is unvalidated and `INVALID_PATH` is reachable only through a mock `Path` | checked | confirms | `EnrichmentFile.java:252-255` |
| L1-11 | D3(e) remedy: "the free text moves to the detail slot" | checked | refutes (the remedy) | `QueryResult.Provenance` is `(fact, source)` only (`QueryResult.java:42`); the first branch needed a record change, only the statement branch was open |
| L1-12 | D3(f): the four-argument `repositoryWideTestModules` has no Javadoc | checked | confirms | the parent's `ImpactClosure.java:143` |
| L1-13 | D4: the reader guard sees only constants, `relativePath` and `read`; the precedence guard imports only Axis B; the order test relies on a `HashSet` hashed with enum identity | checked | confirms | the parent's `DeriveVerification.java:152,157`, `DeclarativeBuildSystemAxisBTest.java:249` (the spec's `:244`) |
| L1-14 | the spec's Expected Surface is complete | checked | refutes | it omits `DeriveVerification.java`, a new holder class, `EnrichmentFileTest`, `ArchitectureQueriesGraphTest`, `core-domain.adoc` and `02-merge-algorithms.adoc`, and lists five files the plan did not touch |

**Layer 1 verdict:** findings — 14; 11 confirm, 2 refute (L1-11, L1-14), L1-8 partly; one number (the Jackson default) not shown by reading.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|----------------------------------|---------|
| D1 | `EdgeDerivationAxis.java:74-76` returns `EdgeDerivationAxisResolvers.ALL`; the holder lists eight resolvers in resolver-id order (the leaf checked each `RESOLVER_ID`) | `buildsTheResolverListOnce` fails at the parent (each parent call built a new list); `listsEveryPermittedResolver` fails when a permit is added to the `permits` clause without a list entry; the spec's query-level construction count was not built (L3-1) | no ADR for the listed-holder decision (R11) | checked, (a) shipped-modified |
| D2 | `EnrichmentFile.java:66-75` reworded; guide, ADR 007 and the watch reworded | (b) the inside-root test is a pin; (d) the nesting test is a pin that pins Jackson's message text; no test makes `NOFOLLOW_LINKS` decide, and the text says so | the guide does not state the nesting bound or the Jackson version | checked, statements and pins |
| D3 | `IgnoredPathSource`, `core-discovery.adoc`, `owed-outside.adoc`, `core-architecture.adoc`, `02-merge-algorithms.adoc:42` | none possible for statement items; no test pins each overload or either provenance exception | `core-discovery.adoc:~321-330` names the two exceptions | checked |
| D4 | closed `ALLOWED_CALLERS` map, package-wide precedence guard, package-private seam `DeriveVerification.ordered` | the three negative controls can fail for their defect (the leaf checked each); `ordersTheDerivedPlan` fails deterministically if `.sorted` leaves `ordered`; a second reader from its own literal path has no control (the spec allowed stating the limit, which the Javadoc and the guide do) | the wiring `derive()` to `ordered()` is covered by a test that is still hash-order driven | checked, (c) shipped-modified |

False or unborne statements and items reported as pins or statements:

- **U-1 (re-read)** the display name of `ArchitectureQueriesGraphTest.answersManyModuleQueryWithTheBuiltResolverList` ("answers a query over many modules without constructing resolvers again") is unborne: the test collects the instances of its own two `all()` calls around `graph()` and never observes a construction inside the query (`ArchitectureQueriesGraphTest.java:112-133`).
- **U-2** the display name of `derivedPlanCarriesTheDocumentedOrder` ("derives the plan through the ordered seam") is unborne: no assertion separates the seam from any other sort, and `ordersTheDerivedPlan` now tests the seam, not the derived plan.
- **U-3** the statement "the closed rules are held by `EnrichmentFileReaderArchTest`" (`core-architecture.adoc`) is true only for the `pm-core` main classes; the scope limit is not stated.
- **U-4** the `IgnoredPathSource` Javadoc narrates a removal ("were removed ... R24") in a public contract (change-history prose).
- **Pins and statements reported as met:** D1(b), D2(b) and D2(d) are labelled pins in the narrative, which is honest; D2(a), D2(c) and D3(a) to D3(f) are statement rewordings, with no failing run and none possible. No Done-when marked met lacks code.
- **Not verifiable by reading:** the failing-run logs and mutation-after injections of D1(a), D4(a), D4(b), D4(c); the test-first order (commit `68fa67bfa` holds the D1 test and the production change together, `1c09ed2af` the D4 seam with all three D4 test changes); the CI, Sonar, CodeRabbit and Sourcery statuses beyond what the orchestrator re-read; the progress-note statements.

**Layer 2 verdict:** findings — 4 unborne statements (U-1 to U-4) and 11 items reported as pins or statements; 0 not built.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ArchitectureQueriesGraphTest.java:112-133` (re-read) | a change that makes `ModuleGraph.edgesKnownFor` or any query path build its own resolvers while `all()` stays cached | the test still passes; it duplicates `buildsTheResolverListOnce`; the spec's "counting the constructions of a query" is not met | minor |
| L3-2 | `DeriveVerificationTest.ordersTheDerivedPlan`, `DeriveVerification.java:158` (re-read) | `derive()` stops calling `ordered()` (for example `List.copyOf(commands)`) | the deterministic test passes; only the hash-order test, which holds no MODULE command, would catch it | minor |
| L3-3 | `DeclarativeBuildSystemAxisBTest.java:~222-240` (leaf) | a private copy through a method reference such as `BuildMapRoute::claims`, or in `core.discovery` | not flagged; the reader guard got method-reference handling in this plan and this guard did not; the guide states the "another API" limit and not this variant or the package scope | minor |
| L3-4 | `JsonValue.java:~140-150` (leaf) | a depth exception (not a `JsonParseException`) | falls into `catch (IOException)`, so the `malformed_document` detail is `getMessage()`, not `getOriginalMessage()`; the message may carry a location and, in some Jackson versions, a source excerpt; the version cannot be read | minor, not shown by reading |
| L3-5 | `EnrichmentFileTest.java:~245-257`, `StrictJson.java:62` (leaf) | a Jackson upgrade that changes the default nesting limit or the message text | the test fails, it does not fail safe; the bound is a third-party default relied on by the guide, the code and the test | info |
| L3-6 | `EdgeDerivationAxisResolvers.java:18-31` (re-read) | n/a | a hand-written private constructor on a static-only holder; every sibling holder of `core.domain` is a Lombok `@UtilityClass`, which CLAUDE.md prescribes | minor |
| L3-7 | `EnrichmentFile.java:252-255` (leaf) | a caller outside `pm-core` passes `../x` | `relativePath` is public and unvalidated; nothing outside `pm-core` references `EnrichmentFile` | info |
| L3-8 | `ArchitectureQueries.java:630` (leaf, inferred) | a refused build map whose diagnostic is long or has odd characters | free text sits in `Provenance.source`, documented as an exception; `BuildMapRefusal.diagnostic()` was not read for sanitising | info |
| L3-9 | `EnrichmentFileSecureReadTest`, the new test (leaf) | n/a | `Files.createSymbolicLink` is not `@EnabledOnOs`; the sibling tests have the same pattern | info |
| L3-10 | `doc/Traceability.adoc` (leaf) | n/a | listed `[append]` in the Expected Surface and untouched; the new class `EdgeDerivationAxisResolvers` and the fixtures are not traced | minor |

**Layer 3 not shown by reading:** the message text of the Jackson depth failure (L3-4), and the native-image effect of the listed holder, which is the owed build.

**Layer 3 verdict:** findings — 10 (0 blocker, 0 major; L3-1, L3-2, L3-3, L3-4, L3-6, L3-10 minor; L3-5, L3-7, L3-8, L3-9 info); not shown by reading — 2. The resolver sharing is safe: none of the eight resolver classes has an instance field, `List.of` is immutable and `EdgeDerivationAxis` has no static initialiser, so no init cycle with the holder.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | a class that holds only static members is a Lombok `@UtilityClass` | deviates (minor) | `EdgeDerivationAxisResolvers.java:18-31` (L3-6) |
| CLAUDE.md Module Documentation | one ADR per design decision of the package | deviates | the decision to list the resolvers in a holder (over the `reflect-config.json` branch) is in no ADR (re-read: the diff holds none) |
| CLAUDE.md Code Standards | assertion messages of 20 to 60 characters | conforms | every added message checked, the shortest has 33 characters |
| CLAUDE.md Code Standards | no new hand-written fake, no Mockito or Hamcrest, no AAA comments | conforms | the new fixtures are ArchUnit negative-control classes |
| CLAUDE.md Dependency Rules | no `pom.xml` edit | conforms | not in the diff |
| CLAUDE.md Build Rules | native-image statements are hypotheses until the native build | conforms | the guide and the owed-outside row say so |
| Traceability and watch | the watch appended, traceability appended | partly deviates | traceability untouched (L3-10) |
| CLAUDE.md Build Rules | `failOnWarning` compiler gate | not_shown_by_reading | needs a run |

## Minors kept here (no deliverable)

Which severities stay in this record is the `default` profile's decision (**Handling leftovers**: "minors and infos stay in the landing record"); R22 point 1 agrees. What the profile admits is carried by PLAN-AR-27.

| Finding | Severity | File:line |
|---------|----------|-----------|
| L3-7 `relativePath` is public and unvalidated (no caller outside `pm-core`) | info | `EnrichmentFile.java:252-255` |
| L3-8 free text in `Provenance.source` (documented; sanitising not read) | info | `ArchitectureQueries.java:630` |
| L3-9 the symbolic-link test is not `@EnabledOnOs` (the siblings are the same) | info | `EnrichmentFileSecureReadTest` |
| L1-8, L1-11, L1-14 spec-premise and surface notes | minor | (Layer 1) |
| the evidence orders of the narrative cannot be shown by reading | record only | (Layer 2) |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; recorded as an unobserved fact, not a zero). `plugin_version` is `unknown` too.
- Anomalies: the lane's local `pm-provider-git` `EpicWorktreeTest.deletedWorktreeRecreated` fails with `ALREADY_EXISTS` in the untouched module (reproduced targeted; host-local, CI green); the lane's note that the PLAN-AR-18 landing narrative still says the Jackson hypothesis was refuted is right and is corrected in `landings/PLAN-AR-18.md` by this record (layer 1, L1-9). The completeness check reports the landing incomplete: `total_tokens` and `plugin_version` are `unknown`.

## Routing and Merge Behavior

- Review: required reviewer `coderabbit`; `sourcery` is optional. The lane reports 0 unresolved threads, 0 body findings, `merge_allowed`. Re-read by the orchestrator at 2026-12-20 with `runbook_lane review-gate --pr-number 1111 --required-reviewer coderabbit`: `unresolved_review_threads=0`, `review_body_findings_total=0`, `merge_allowed: true`, `all_handled` — equal to the landing's numbers. `review_body_findings_handled` is not re-verified (the progress file is not readable here).
- CI/merge: through the merge queue as `77d48b3d4`, head `f2dcfd251`; `ci pr queue-state`: merged, no entry.
- Halt-answer provenance: the narrative records no operator question; the guard is `none on this harness (unenforced)`, so no "all kept" claim is made.
- Sonar: the landing says `sonar_open_new_issues=0`, gate `ok`. Re-read: `gate-status` for PR 1111 reports `OK` (new coverage 100.0, new duplication 0.0) and `read_open_issues` returns `undecidable` (`head_revision_unavailable`, analysed revision `f2dcfd251`, the lane's head), so the open count is **not re-verified**, not a difference.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-25 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-AR-25 --field pr --value 1111`
- [x] row `landing` stamped — `landings/PLAN-AR-25.md`
- [x] row `plan_marshall_plan_id` stamped — `ar-25-architecture-queries-second-leftovers`
- [x] epic.md narrative reconciled against the queue rows (Shipped line, the AR-18 defect entry retired, the AR-25 findings entry, the incomplete-landing defect, the AR-18 narrative correction)
- [x] PLAN-AR-27 staged (WS-01, three deliverables) and its four observed claims persisted as `corroborated`
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated

## Follow-Ups

The routing applied is R22 point 3 and the `default` plan profile: a layer-3 defect is reported to the operator in the same turn and never fixed inline; a major, a false claim and a test that cannot fail become a deliverable; minors stay in this record.

- **PLAN-AR-27** (new, WS-01, `architecture-queries-third-leftovers`, staged, three deliverables): 1 the two tests whose display names state what they cannot observe (U-1, U-2, L3-1, L3-2); 2 the guards that miss variants, and the scope statement (L3-3, U-3); 3 the ADR of the listed holder, the `@UtilityClass` rule, the traceability rows, the Javadoc history prose and the nesting-bound statement (U-4, L3-4, L3-5, L3-6, L3-10, L1-9). No staged plan held the location; none asked, no design question is owed.
- **Correction to the PLAN-AR-18 record:** its statement that the Jackson nesting hypothesis was refuted is wrong as the lane says; the code shows the limit comes from the default read constraints of the Jackson factory behind `StrictJson` (L1-9). Deliverable 3(e) of PLAN-AR-27 states the bound in the guide.
- Owed outside (R24), to `plan-marshall-mcp`: the native build of `pm-mcpd` against the listed resolver holder, and the recompile for the removed two-argument `discover` and the removed `IgnoredPathSource` factories.
- Landing completeness: `total_tokens` and `plugin_version` unknown, recorded as an Open Defect in `epic.md`.
