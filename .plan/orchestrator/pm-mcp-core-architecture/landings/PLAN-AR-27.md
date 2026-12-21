# Landing Analysis: PLAN-AR-27 — The architecture queries, third round (leftovers of PLAN-AR-25)

epic: pm-mcp-core-architecture
workstream: WS-01
pr: #1140 (merge `139d4c17f895486c635cba46c184339868369364`, on `origin/main`, merged 2026-12-21T11:08:04Z, its parent is the land #1136 `324888921`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-21 from the inbox message `rb-ar-27-architecture-queries-third-leftovers-001.md` (a runbook-lane landing, stamped 2026-12-21T11:09:24Z, harness `antigravity`, model and effort `unknown`), after verifying each claim against git, the CI abstraction and the provider. A claim of the lane is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1140 is `merged` at `139d4c17f` (`ci pr view`), an ancestor of `origin/main` and the merge-commit subject ends `(#1140)`; 18 files, +425/-69: seven under `pm-core/src/main`/`doc` guides, ten under `pm-core/src/test` (three of them new fixtures) and the traceability file, one new ADR. The lane reports `deliverables_done=3` of 3. `runbook_lane review-gate --pr-number 1140` reads `unresolved_review_threads 0`, `review_body_findings_total 0`, `merge_allowed true`, equal to the landing's numbers (re-read 2026-12-21; the one CodeRabbit "Additional comment" the lane declined was an issue comment, not a body finding). The lane's progress file (`progress.md`, 44 lines, read) agrees with the message on the failing runs, the pins and the self-review rounds.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 The two tests observe what their names claim | shipped-modified: (a) built through a package-private `Supplier<List<EdgeDerivationAxis>>` seam, but the third assertion still observes nothing inside the query (M-1); (b) built, its wiring check is probabilistic (M-2); (c) done | `ArchitectureQueriesGraphTest.java:119-149,152`, `ArchitectureQueries.java:270-278`, `DeriveVerificationTest.java:724-745` |
| D2 The guards see every variant | shipped-as-specified: (a) built with three fixtures, the stream variant is a pin; (b) scope limit stated; (c) a stale-entry test with a negative control | `DeclarativeBuildSystemAxisBTest.java:242-258,318-330`, `EnrichmentFileReaderArchTest.java:200-217`, `core-domain.adoc:414-422` |
| D3 The decision, traces and statements match the code | shipped-as-specified, except (e): the nesting test no longer pins the bound (M-3) | ADR `core-domain/010`, `EdgeDerivationAxisResolvers.java:15-16`, `doc/Traceability.adoc`, `IgnoredPathSource.java:21`, `core-architecture.adoc:280-287`, `EnrichmentFileTest.java:243-253` |

## Three-Layer Analysis

The landing was read on three layers — the spec, the deliverable trace and the merged code — by one read-only leaf (`execution-context-level-3`, resolved on the `orchestrator.analyze` surface), and the orchestrator re-read the points recorded below as `re-read` at their `file:line` at the merge commit (`git show 139d4c17f:path`). The reading is **by reading, no build, no test run, no write**: what only a run could show is tagged `not shown by reading`, never left as clean.

- **Dispatch:** one read-only leaf per landing — reason: three deliverables with eleven lettered conditions over eighteen files, each a claim about a test that can or cannot fail. The spec and the lane's narrative reached the leaf in the prompt as data; it opened no `.plan/` path and fetched nothing. It wrote nothing.
- **Verdict:** layer 1 findings — 5 claims confirmed, 1 `not_shown_by_reading` (the Jackson literals) and 1 minor on the spec; layer 2 findings — 3 minors, the rest traced; layer 3 findings — 0 blocker, 0 major, 2 minor, 3 info (no layer-3 defect rises above minor).
- **Re-read by the orchestrator at the merge commit:** `ArchitectureQueriesGraphTest.java:112-165` (the third assertion), `EnrichmentFileTest.java:235-262` (the nesting test), `ModuleGraph.java:348-388` and the callers of `allEdgesKnown` / `edgesKnownFor` in main and test, `FileNeighbours.java:154`, `IgnoredPathSource.java:18-26` (line 24 is 140 characters), `DeclarativeBuildSystemAxisBTest.java:236-262,318-330`, `core-domain.adoc:412-424`, `DeriveVerificationTest.java:720-748`, and the merge diff's file list against the spec's declared surface. The remaining `checked` rows are the leaf's.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | C0: the old `answersManyModuleQueryWithTheBuiltResolverList` seeded its identity set from its own `EdgeDerivationAxis.all()` calls and observed no construction inside `graph()` | checked | confirms | the parent's `ArchitectureQueriesGraphTest.java:112-133`; the merged test keeps the same shape for its third assertion (M-1) |
| L1-2 | C1: `EdgeDerivationAxis.all()` returns `EdgeDerivationAxisResolvers.ALL`, a `List.of` of eight in resolver-id order, with a hand-written private constructor | checked | confirms | `EdgeDerivationAxisResolvers.java:13-16`; the order by `EdgeDerivationAxisTest.java:61-76` |
| L1-3 | C2: `derive` collects a `HashSet` and hands it to `ordered(...)`, which is `commands.stream().sorted(COMMAND_ORDER).toList()` | checked | confirms | `DeriveVerification.java:158` |
| L1-4 | C3: the merge diff of #1111 held no ADR | checked | confirms | `git show --stat 77d48b3d4` lists none; ADR `core-domain/010` is the first record |
| L1-5 | H4: a Jackson depth failure surfaces in the `malformed_document` detail with the library's own text | checked (the routing), not_shown_by_reading (the version and the limit) | confirms | `JsonValue.java:146-152` (`StreamConstraintsException` is no `JsonParseException`, so it takes the `IOException` branch and `e.getMessage()` is the detail), `EnrichmentFile.java:359`, `StrictJson.java:55` (`new JsonFactory()`); `jackson-core 2.21.7`, "managed by `pm-mcp-parent` 0.1.2" and the limit 1000 are the lane's literals from a `dependency:tree` run and are not shown by reading (the parent POM names no Jackson version directly) |
| L1-6 | Done-when 1(b) says the dropped-sort edit "fails" the test | checked | none (a spec premise that is probabilistic) | `derive` fills a `HashSet` of records whose enum members hash by identity, so a dropped sort passes by chance (about 1 in 720 for six commands, an estimate); the spec states no determinism requirement |
| L1-7 | the other Done-when conditions are consistent with `main` | checked | confirms | `BuildMapRoute.claims` has callers only in `RoutePrecedenceRule` and `BuildMapEntry`; `RoutePrecedence:71` calls `BuildMapEntry.claims`, so the alias variant is real; `owed-outside.adoc:1240,1248` carry the rows |

**Layer 1 verdict:** findings — 1 minor (L1-6); 1 not shown by reading (L1-5, the literals).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1(a) | `ArchitectureQueries.java:270-278`, `ModuleGraph.java:381-388` | `answersManyModuleQueryWithTheBuiltResolverList` (`fetches == 1` fails for a per-module `get()` or a bypass), `consultsSuppliedResolverList` (an `ERROR` report plus a maven-only list); the third assertion cannot fail for the query (M-1) | `ArchitectureQueries.java` and `ModuleGraph.java` are outside the declared surface; the lane named them | checked |
| D1(b) | `DeriveVerification.java:158` | `derivedPlanCarriesTheDocumentedOrder` (mixed MODULE and WHOLE_TREE of two domains); fails for `List.copyOf` only by chance (M-2) | none | checked; the failing run is not shown by reading |
| D1(c) | display names | names now state what the tests show; the method name `answersManyModuleQuery…` is kept and sits slightly off its display name | none | checked |
| D2(a) | `DeclarativeBuildSystemAxisBTest.java:242-264` | `failsOnAMethodReferenceToClaims`, `failsOnAPrivateCopyInAnotherPackage`; the stream-pipeline fixture adds no new detection path (a pin, as the lane said); the whole-class exemption of `BuildMapEntry` hides a copy inside it (M-4); `failsOnAMethodReferenceToClaims` asserts only `contains("claims")` (M-5) | none | checked |
| D2(b), D2(c) | `core-architecture.adoc:273-277`, `EnrichmentFileReaderArchTest.java:176-217` | `allowedCallerListsCarryNoStaleEntry`, `detectsAStaleAllowedCallerEntry`; the branch for a caller absent from the import has no control | none | checked |
| D3(a) | ADR `core-domain/010` | `listsEveryPermittedResolver` fails for a permit not in `ALL` | none | checked |
| D3(b), D3(c), D3(d) | `EdgeDerivationAxisResolvers.java:15-16`, `doc/Traceability.adoc:6147,6191,6314`, `IgnoredPathSource.java:21` | n/a, statements | the traceability rows also trace fixtures the spec did not name; fine | checked |
| D3(e) | `core-architecture.adoc:280-287`, `EnrichmentFileTest.java:243-253` | the refusal and a non-blank detail only: a 1 MiB `[` run is malformed by end of input too, so the test passes with the limit at 1000, 5000 or removed (M-3) | none | checked |

Unborne claims of the lane: none. The failing runs of D1(a), D1(b), D2(a) and the `8c7e2f568` indentation commit are not shown by reading (their log ids sit in the lane's progress file; the orchestrator did not re-run them). The three macOS `UnitPlacementTest` failures in untouched `pm-workflow` are not in the diff.

**Layer 2 verdict:** findings — 3 minors (M-1, M-3 and the D2(a) pair M-4/M-5); the rest traced.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ModuleGraph.java:381` (re-read) | none | the two-argument `allEdgesKnown` has no caller in main or in test; dead overload | minor |
| L3-2 | `FileNeighbours.java:154`, `ArchitectureQueries.java:317` (re-read) | a file-neighbour query | `FileNeighbours` still takes the two-argument `edgesKnownFor` and so builds the resolver list outside the seam; the seam covers graph, neighbours and impact only, and no test pins that `neighbours` and `impactOf` consult it | minor |
| L3-3 | `IgnoredPathSource.java:24` (re-read) | none | the Javadoc line is 140 characters against the file's 120-column wrap | minor (the leaf rated it minor; a style point) |
| L3-4 | `ModuleGraph.java:386` | a `null` from the supplier and an empty module list | a `null` list passes because `requireNonNull` sits only inside `edgesKnownFor`; the seam is package-private and the default is `EdgeDerivationAxis::all`, so no defect in practice | info |
| L3-5 | `core-discovery.adoc:435` | none | the bullet "`RoutePrecedenceRule` is the one precedence rule" is qualified by the guard's scope but does not point to the unseen variants in `core-domain.adoc` | info |

**Layer 3 not shown by reading:** whether `AxisBPrivateCopyOtherPackageFixture` (public, imported across packages) trips another ArchUnit rule that scans test classes; the 20-60 character rule for the dynamic-suffix assertion messages (`DeclarativeBuildSystemAxisBTest.java:305`) and its scanner verdict; whether the build is green; that ArchUnit captures `BuildMapRoute::claims` through `getMethodReferencesFromSelf`.

**Layer 3 verdict:** findings — 0 blocker, 0 major, 3 minor (L3-1, L3-2, L3-3), 2 info; 1 group not shown by reading. Reported to the operator in the same turn, not fixed inline.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | a static-only holder is a Lombok `@UtilityClass` | conforms for `EdgeDerivationAxisResolvers`; deviates for `AxisBPrivateCopyOtherPackageFixture` and `AxisBPrivateCopyStreamHelperFixture` (public final, private constructor); the lane declined the change because the four sibling fixtures do the same, and the rule has no fixture exemption | `EdgeDerivationAxisResolvers.java:15-16`; `AxisBPrivateCopyOtherPackageFixture.java:20-27`, `AxisBPrivateCopyStreamHelperFixture.java:21-24` |
| CLAUDE.md § Code Standards | no new hand-written test double; EasyMock or a lambda | conforms | the counting supplier is a lambda, `ArchitectureQueriesGraphTest.java:130-135` |
| CLAUDE.md § Code Standards | every assertion carries a message of 20 to 60 characters | not_shown_by_reading | static messages read 25-55 characters; the dynamic-suffix cases and the scanner need a run |
| CLAUDE.md § Code Standards | no AAA phase comments; no Mockito, PowerMock or Hamcrest; test data from generators | conforms | no such comment or import in the added code; `Generators.letterStrings` in `consultsSuppliedResolverList` |
| CLAUDE.md § Module Documentation | one ADR per design decision; the developer documentation of a package a plan changes | ADR conforms (`core-domain/010`); deviates (info) for the new seam, which `core-discovery.adoc` does not describe | ADR path; `core-discovery.adoc` |
| CLAUDE.md § Dependencies | no dependency or plugin added without asking; `pom.xml` not edited | conforms | the diff lists no `pom.xml` |

## Minors kept here (no deliverable)

Which severities stay in this record is the epic's plan profile's decision (`default`: "Minors and infos stay in the landing record and are not separately chased"); R22 point 3 of the standing rules makes a major a deliverable, and there is none.

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1 the third assertion of `answersManyModuleQueryWithTheBuiltResolverList` observes nothing inside `graph()`; only `fetches == 1` guards the query, and the spec's alternative (remove the duplicate of `buildsTheResolverListOnce`) was not taken for it | minor | `ArchitectureQueriesGraphTest.java:146` |
| M-2 the dropped-sort check of `derivedPlanCarriesTheDocumentedOrder` is probabilistic (L1-6) | minor | `DeriveVerificationTest.java:725`, `DeriveVerification.java:158` |
| M-3 the nesting test no longer pins the bound: a depth-1000 accepted and depth-1001 refused pair would; the documented `1000` and `2.21.7` are pinned by nothing | minor | `EnrichmentFileTest.java:243-253` |
| M-4 the guard exempts `BuildMapEntry` and `RoutePrecedenceRule` as whole classes; the guide names three unseen variants and not "a copy inside the exempted classes" | minor | `DeclarativeBuildSystemAxisBTest.java:240-244`, `core-domain.adoc:414-422` |
| M-5 `failsOnAMethodReferenceToClaims` asserts `contains("claims")`, weaker than its siblings | info | `DeclarativeBuildSystemAxisBTest.java:327` |
| M-6 the dead two-argument `allEdgesKnown`, the `FileNeighbours` bypass and the seam covering three of four queries (L3-1, L3-2) | minor | `ModuleGraph.java:381`, `FileNeighbours.java:154` |
| M-7 the 140-character Javadoc line (L3-3) | minor | `IgnoredPathSource.java:24` |
| M-8 the two `@UtilityClass` deviations of the new fixtures (aligned with their siblings) and the undocumented seam | info | `AxisBPrivateCopyOtherPackageFixture.java:20`, `core-discovery.adoc` |
| M-9 the guard branch for a caller absent from the import has no negative control; `neighbours` and `impactOf` consultation of the seam is unpinned | info | `EnrichmentFileReaderArchTest.java:179-181`, `ArchitectureQueries.java:317,540` |
| M-10 the lane's declined CodeRabbit comment (`@UtilityClass` on the three fixtures) is the same point as M-8 | info | n/a |

## Metrics and Anomalies

- Tokens: `unknown` (the harness `antigravity` measured none; the operator's word of 2026-12-13 says the number is no defect). `model` and `effort` are `unknown` as well.
- Duration: PR opened 10:41Z, merged 11:08Z on 2026-12-21; the message is stamped 11:09Z.
- Anomalies: none in the run. The lane reports three macOS-only failures of `UnitPlacementTest` (`/var -> /private/var`) in untouched `pm-workflow` during a local `verify -Ppre-commit`, green on Linux CI; the unrelated import-order rewrites were reverted without a commit. The PR body's two build-gate bullets still say "pending local run" for the coverage and integration-test runs, which the lane records as finished green (`maven-2026-12-21-103724.log`, `-104252.log`).

## Routing and Merge Behavior

- Review: CodeRabbit (required, quota-limited) reviewed `bb95034a5`, 0 threads, one Minor "Additional comment" declined with a posted reply; Sourcery (optional) was refused for quota (monthly lines exhausted, resets 2027-01-01). The review-gate re-read at 2026-12-21 agrees (0 threads, 0 body findings, `merge_allowed true`); `review_body_findings_handled` (0) is not re-verified beyond the progress file's `finding:` lines.
- CI/merge: 20 checks green on `bb95034a5` (the lane's statement; the merge-queue run `50785272088` succeeded), merged through the merge queue. No rebase conflict recorded. Surface collisions with sibling plans: none observed; AR-24 (still running) shares only the append-only documentation files at weight 2.0.
- Halt-answer provenance: none (no operator question was asked; the mailbox was `no_mailbox` in all three reads).
- Sonar: the landing reads `sonar_open_new_issues 0`, quality gate `OK`, new coverage 95.5%, read at `bb95034a5`; this analysis did not re-read it (the `sonarqube` MCP server failed to connect this session), so the figure stands as the lane's own and is **not re-verified**.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-AR-27 --status shipped`
- [x] row `pr` stamped — `orchestrator queue --set-row PLAN-AR-27 --field pr --value 1140`
- [x] row `landing` stamped — `orchestrator queue --set-row PLAN-AR-27 --field landing --value landings/PLAN-AR-27.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-ar-27-architecture-queries-third-leftovers`
- [x] epic.md narrative reconciled against the queue rows (the shipped list, the PLAN-AR-25 findings entry retired, a Decisions entry for this analysis)
- [x] one Open Defect for the incomplete landing (`model`, `effort`)
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated and committed with the row change

## Follow-Ups

Routing applied under the `default` plan profile (`standards/plan-profiles/default.md`, Handling leftovers): a layer-3 defect is reported at once and never fixed inline; minors and infos stay in this record; nothing becomes a spec without the operator's word. No major was found, so R22 point 3 of the standing rules stages nothing.

- **Layer-3 minors (L3-1, L3-2, L3-3)** reported to the operator in the same turn; staged only on the operator's word.
- **Layer-2 minors M-1 to M-5** stay here; M-3 (the nesting bound pinned by nothing) and M-1 are the two the operator may want a plan for.
- **Owed outside (R24):** the native build of `pm-mcpd` against the listed resolver holder (`owed-outside.adoc:1248`) and the `IgnoredPathSource` factory removal (`:1240`), unchanged.
