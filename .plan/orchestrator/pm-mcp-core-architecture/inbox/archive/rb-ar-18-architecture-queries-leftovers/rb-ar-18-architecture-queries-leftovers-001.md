envelope_version=1
sender_type=plan
sender_id=rb-ar-18-architecture-queries-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-19T18:49:26Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-18-architecture-queries-leftovers
epic=pm-mcp-core-architecture
pr=#1100
merge_state=merged
cleanup_owed=false
deliverables_total=7
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-AR-18 landing report

PR #1100 merged in the merge queue as `8165b13ec59aefdc49de86de6ff2cbe3a8d9c568`; worktree removed cleanly and branch pruned. The PR body's **Test evidence** section is the place a later reader checks each Done-when's order and failing-run artifact once the branch is gone.

## 1. Deliverables

Per Done-when: verdict, order, test names, failing-run commit and output identifier, commit. Evidence orders are exactly one of `test-first`, `mutation-after`, `none`.

- **D1(a)** met — order `none` (pins existing refusal behaviour; symlink-inside matched control tightened to equal enrichment); `EnrichmentFileSecureReadTest`; commit `932040217` (later adjustments `01f592d84`, `d70e29e63`, `6880089a3`). The no-`SecureDirectoryStream` case is also green at base; it pins existing refusal behaviour.
- **D1(b)** met — order `none` (pins existing closed-schema refusals); `EnrichmentFileTest.refuses*`; commit `932040217`.
- **D1(c)** met functionally, **not met as written** for the blanket "each code claim fails at the head" clause — order `none`; `EnrichmentFileSchemaParityTest` passes at base because the base reader and schema agreed on the generated documents; the schema-derived validation is exercised by D2's added schema member and the parity test's new numeric-spelling cases (`755a6f0a1`). Commit `932040217`.
- **D1(d)** met — order `test-first`; failing run `3521338fc` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-132330.log`; tests `EnrichmentFileSecureReadTest.refusesAnInvalidModuleId`, `reportsAnInvalidPathAsItsOwnRule`; commit `932040217`.
- **D1(e)** met — order `none` (structural pin; passes at base because no second reader existed); `EnrichmentFileReaderArchTest` with negative control `EnrichmentSecondReaderFixture`; commit `932040217`.
- **D2(a)** met — order `none` (schema/spec/ADR alignment; refusal tests in `EnrichmentFileTest`); commit `f6ddd4ed1`.
- **D2(b)** met — order `test-first`; failing run `932040217` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-133129.log`; tests `ArchitectureQueriesImpactDriftTest.honoursTheRepositoryWideTestOverride`, `selectsTheModuleCarryingTheTest`, `EnrichmentFileTest.refusesAWrongMemberType`; commit `f6ddd4ed1`.
- **D2(c)** met — order `test-first`; failing run `932040217` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-133129.log`; tests `DeriveVerificationTest.guideOrderTableMatchesComparator`, `ordersTheDerivedPlan`; commit `f6ddd4ed1`. **Returned value change:** the whole-tree-before-module order changed against the pre-PLAN-AR-08 comparator (`MODULE` before `WHOLE_TREE`) when PLAN-AR-08's lane flipped it; at the PLAN-AR-18 base `3521338fc` the comparator already returned that order, so this plan keeps it and changes no returned value. ADR core-discovery/008 and the guide record the change and the base correction (`0053bfcdf`).
- **D2(d)** met — order `test-first`; failing run `932040217` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-133129.log`; test `ArchitectureQueriesImpactDriftTest.refusesAnEmptyImpactRequest`; commit `f6ddd4ed1`.
- **D3(a)** met — order `test-first`; failing run `f6ddd4ed1` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-133802.log`; `ArchitectureQueriesOverviewTest.serialisesTheOverviewByteIdentically`; commit `45e00b9bf`.
- **D3(b)** met — order `test-first`; failing run `f6ddd4ed1` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-133802.log`; `ArchitectureQueriesGraphTest.answersIndeterminateForAFailedResolver` (graph and neighbours); commit `45e00b9bf`.
- **D3(c)** met — order `test-first`; failing run `f6ddd4ed1` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-133802.log`; `ArchitectureQueriesGraphTest.reportsAnUnknownAdjacentModule`; commit `45e00b9bf`.
- **D3(d)** met — order `test-first`; failing run `f6ddd4ed1` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-133802.log`; `ArchitectureQueriesOverviewTest.answersNoClaimUnderARefusedBuildMap`; commit `45e00b9bf`.
- **D3(e)** met on implementation, **not met as written** for the blanket "each code claim fails at the head" clause — order `none` (structural pin; base hand list was complete); `EdgeDerivationAxisTest.derivesEveryPermittedResolver`, `statesItsOwnBuildSystemScope`; commit `45e00b9bf`.
- **D4(a)** met — order `test-first`; failing run `45e00b9bf` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-134335.log`; `ArchitectureQueriesGraphTest.computesAChainLinearly`; commit `897960866`.
- **D4(b)** met — order `test-first`; failing run `45e00b9bf` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-134445.log`; `ImpactClosureTest.selectsTheSentinelLinearly`; commit `897960866`.
- **D4(c)** met — order `test-first`; failing run `45e00b9bf` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-134335.log`; `PathAttributionMergeTest.normalizesALongDotSlashRunLinearly`, `DeriveVerificationTest.refusesABlankPath`, `refusesADriveRelativeSpelling`, `returnsEscapingPathsUnverified`; commit `897960866`.
- **D4(d)** met — order `none` (documentation pin); `DeriveVerificationTest.matchesDoubleSlashAfterTheCompleteRootSpelling`; commit `897960866`.
- **D5(a)** met — order `mutation-after`; mutant `scopeOf` without widening at `897960866` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-134957.log`; tests `DeriveVerificationTest.routesANonePathToWholeTreeDomainVerbs`, `wideningChangesTheAnswerForANonNonePath`; commit `862e888a5`. The renamed none-path test pins the NONE branch and is not expected to fail under that widening mutant.
- **D5(b)** met — order `mutation-after`; mutant `planOf` without `.sorted()` at `897960866` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-135117.log`; `DeriveVerificationTest.ordersTheDerivedPlan`; commit `862e888a5`.
- **D5(c)** met — order `mutation-after`; mutant private copy beside the call at `897960866` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-135131.log`; `DeclarativeBuildSystemAxisBTest.callsTheSharedRoutePrecedenceRule`, negative control `failsOnAPrivateCopyBesideACall`; commit `862e888a5`.
- **D5(d)** met — order `none` (fixtures of `ArchitectureQueriesFileNeighboursTest` untouched); commit `862e888a5`.
- **D6(a)** met — order `test-first`; failing run `862e888a5` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-135600.log`; `ModuleDiscoveryReactorOnlyTest` per-build-system excluded-reactor and outside-reactor controls, `rootHoldingFixtureReactorsYieldsRootAlone`; commit `8da4c1994`.
- **D6(b)** met — order `test-first`; failing run `862e888a5` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-135600.log`; `ModuleDiscoveryReactorOnlyTest.nestedProjectRootRebasesRepositoryRelativePaths`; commit `8da4c1994`.
- **D6(c)** met — order `test-first`; failing run `862e888a5` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-135600.log`; `throwingSourceIsDiagnosed`, `nullSourceIsDiagnosed`; commit `8da4c1994`.
- **D6(d)** met — order `none` (seam factories removed; tests use EasyMock; compile-level guide/owed-outside note); `ModuleDiscoveryReactorOnlyTest`; commit `8da4c1994`.
- **D6(e)** met — order `test-first`; failing run `862e888a5` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-135600.log`; `caseVariantsAreExcluded`, `caseVariantTestRootIsExcluded`, `testdataDirectoryIsExcluded`, `gradleSrcTestTreeIsExcluded`; commit `8da4c1994` (case test-root follow-up `c9286d3a5`).
- **D7(a)** met — order `test-first`; failing run `8da4c1994` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-140532.log`; `ArchitectureQueriesImpactDriftTest.answersLargeListingWithinTimeBound`; commit `c93d5c7fd`.
- **D7(b)** met — order `test-first`; failing run `8da4c1994` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-140354.log`; tests `derivesVerificationFromTheTrackedListing`, `ArchitectureQueriesOverviewTest.answersNoneForAPairOnlyInDiscoveredFiles`, `impactFootprintIndeterminateForIncompleteListing`, `reportsJobFactsIndeterminate`; commit `c93d5c7fd`. Extra mutation-after evidence: files-only mutant at `c93d5c7fd` parent output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-140733.log`.
- **D7(c)** met — order `test-first`; failing runs `8da4c1994` outputs `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-140354.log` and `maven-2026-12-19-140434.log`; tests `answersIndeterminateForAnIncompleteListing`, `impactFootprintIndeterminateForIncompleteListing`; commit `c93d5c7fd`.
- **D7(d)** met — order `test-first`; failing run `8da4c1994` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-140354.log`; `ImpactClosureTest.attributesAClaimedTestPathToTheClaimedModule`; commit `c93d5c7fd`.
- **D7(e)** met — order `test-first`; failing run `8da4c1994` output `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-19-140354.log`; tests `ArchitectureQueriesOverviewTest.refusesAnArbitraryOutcomeCode`, `everyQueryRefusesAnUnenrolledProject` (derived query names); commit `c93d5c7fd`.

Per-head test runs against pushed heads: `module-tests` (`package -pl pm-core`) green at `88ad2f6bc` (9430), `c9286d3a5` (9433), `78b9722db` (9492), `5d45f6b53` (9509), `6880089a3` (9512), `0053bfcdf` (9512), `2923cda62` (9514), `d47338360` (9514); `test-compile` green at all corresponding heads; `verify -Ppre-commit -pl pm-core` green at `6880089a3`, `2923cda62`, `d47338360`; `verify -Pcoverage -pl pm-core` green at `6880089a3` and `verify -Pintegration-tests -pl pm-core -am` green at `6880089a3`. Local full `verify` at `78b9722db`/`d47338360` is red only on untouched `pm-provider-git` `EpicWorktreeTest.deletedWorktreeRecreated` (`ALREADY_EXISTS`, host-local environment failure); CI full Maven Build (25)/(27), integration tests and SonarCloud are green on the merged head `d47338360`.

## 2. Personas and skills

- Per deliverable persona: `persona-implementer` (every deliverable declares `Persona: implementer`); `persona-code-reviewer` applied as the standard for all three self-review rounds and every PR-comment triage; `persona-documenter` applied for the documentation and ADR edits; `persona-module-tester` applied for the tests and fixtures.
- Per deliverable declared skills: D1, D2, D6, D7: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`; D3 adds `pm-dev-java:java-lombok`; D4 and D5: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`. No global skills were declared under Standing Constraints. `skills added: none` — the eight `pm-workflow` files are pre-commit formatter rewrites only, not domain logic.

## 3. Hypotheses

- **Hypothesis 1 — confirmed.** A filesystem without `SecureDirectoryStream` refuses a present enrichment file as `unreadable_document`: `EnrichmentFile.readBound` requires `SecureDirectoryStream` and refuses otherwise; `EnrichmentFileSecureReadTest.refusesWithoutASecureDirectoryStream` exercises the jar filesystem and gets `UNREADABLE_DOCUMENT`.
- **Hypothesis 2 — refuted / not relied on.** Jackson's default nesting-depth limit does not bound the enrichment document here: `EnrichmentFile` parses with `JsonValue.parse` (`EnrichmentFile.java:354-356`) and bounds the read by `MAX_BYTES` (`EnrichmentFile.java:90`), not Jackson's `StrictJson`/depth limit.

## 4. Findings

- **Self-review round 1** — stale two-argument `discover` doc, stale shared-`bounds` docs/comments in `core-architecture.adoc`, `core-discovery.adoc`, ADR 008, `PathAttributionMerge` and `OwningModule`, non-deterministic `SchemaNode` `Map.copyOf` order, D1(a) matched-control fidelity; all fixed in `01f592d84`; evidence-gap notes recorded here.
- **Self-review round 2** — 66-character assertion message in `EnrichmentFileSecureReadTest` and doc nits; fixed in `d70e29e63`.
- **Self-review round 3** — clear, no code/test/doc findings open.
- **First Sonar read (12 issues, `d70e29e63`)** — fixed all 12 in `c9286d3a5`: `S1130`, `S3776` (ImpactClosure and ModuleGraph refactors), `S1612`, `S7467`, `S2147`, `S2583` (suppressed with stated seam reason), `S1192`, `S2924` (two), `S5411`, `S5976` (parameterized wrong-member-type test). Re-read at `c9286d3a5` and later heads: 0 confirmed, quality gate OK.
- **CodeRabbit round 1 (`d70e29e63`)** — inline threads fixed in `c9286d3a5`: Traceability test link, impact enrichment provenance (`repository_wide_override`/`enrichment_files`), significant-whitespace path identity (then unified in `6880089a3`). Outside-diff fixed: case-insensitive test-root predicate, fixture-reactor Gradle member exclusion. Additional comments fixed: schema pin names ADR core-architecture/007, ADR 011 wording, complexity claim, assertion message; declined with reason: direct-I/O ArchUnit guard (bytecode cannot observe literal path arguments; D1(e) guard covers EnrichmentFile API and negative control), generated suffix-list single source (documentation prose, list pinned by tests), reflective query invocation (explicit dispatcher keeps query arguments type-safe). Architecture findings: writer rollout note recorded in ADR 011; footprint-only verification contract recorded in ADR 011.
- **CodeRabbit round 2 (`78b9722db`)** — six inline threads fixed in `6880089a3`: `files` incomplete-listing spec wording, descriptorless Gradle include survival, whitespace-preserving normalizer across all ownership consumers, parity assertion message, generated resolver diagnostic prose, generated fixture values. Architecture finding `invalid_module_id` consecutive dots fixed in `EnrichmentFile` (accepts discovery-emitted ids; test added). ADR 035 catch table updated for the moved `PathAttributionMerge` catch and the new `ModuleDiscovery.ignoredPaths` generic catch (`5d45f6b53`).
- **CodeRabbit round 3 (`0053bfcdf`)** — two inline threads fixed in `755a6f0a1`: numeric `format_version` spellings `1.0`/`1e0` now agree with the JSON Schema `const: 1` (parity test added; ADR 007 updated), and descriptorless fixture-reactor Gradle members are removed while eligible descriptorless includes survive (tests for both cases). ADR 008 and guide corrected for the base comparator history and whitespace-preserving normalizer (`0053bfcdf`).
- **Sonar round 2 (`2923cda62`)** — one `S1130` in `EnrichmentFileSchemaParityTest` fixed in `13880d347`; final read at `d47338360`: 0 confirmed, quality gate OK.
- **CI failures** — first Maven Build failed on Sonar quality gate (12 issues, fixed); second failed on `pm-runtime` `CatchAuditAdrTest` after merging new main (ADR 035 row drift and new generic catch, fixed); final CI green on `d47338360`.
- **CodeRabbit review-gate body findings** — the review-gate parser reported `review_body_findings_total: 0` for the summary layout; all inline threads were resolved and every review-body finding was dispositioned manually in the progress file.

## 5. Reviewers

| Reviewer | Required | Outcome | Head reviewed | Trigger and wait history |
|---|---|---|---|---|
| `coderabbit` | yes | reviewed (`review_complete_after_handling=true`) | qualifying reviews at `d70e29e63`, `78b9722db`, `0053bfcdf`; final head `d47338360` | Triggered once at 15:20:10Z with `@coderabbitai review`; reviewed `d70e29e63` (COMMENTED), later reviewed `78b9722db` and `0053bfcdf`; no re-trigger after later pushes per `review_complete_after_handling`; all findings fixed or answered, all threads resolved. |
| `sourcery` | no | refused | none | Triggered once at 15:20:26Z with `@sourcery-ai review`; refused at 15:20:29Z: PR larger than 150,000 diff characters; optional, does not gate. |

Standing review authorization not needed: `coderabbit` has a qualifying review on record and all findings/threads are handled. Final `review-gate` at `d47338360`: `merge_allowed: true`, `reason: all_handled`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`.

## 6. Operator questions

- Question: executor skew at start (executor `0.1.2266` older than lane text `0.1.2304`); options: "Regenerate, then continue (Recommended)" and "Stop the run as blocked"; selected: **"Regenerate, then continue"**. `generate_executor preflight` regenerated the executor to `0.1.2304`; `executor-skew` re-check answered `match`.
- No other operator question was asked; no free-text operator messages were received; no model/effort switch occurred.

## 7. Rule check

- `guard: none on this harness (unenforced)`. No guard log lines were relied on for enforcement.
- `spec_source: ledger_worktree`; no `spec_differ` marker.
- `executor-skew` verdict: `match` after the operator-approved regeneration (`executor_version: 0.1.2304`).
- Rules not kept / own-action disclosure: one read-only `git grep` was used while locating the `CatchAuditAdrTest` failure (the Shell rule forbids git's grep subcommand; no guard refused it); read-only shell inspection also included `git show`, `git ls-files`, `git diff`, `git log`, `git rev-parse`, and earlier `diff`/`shasum` checks. No `git restore`, `git checkout -- <path>`, `git stash`, `git rebase`, forced push, `cat/ls/grep/find/head/sed` file reading, temp redirects, or `sleep` were used. All repository edits were made in the worktree via file tools; all builds went through the resolved build commands; all CI/Sonar actions through the resolved `ci`/`sonar` verbs; all commits carry the resolved trailer `Co-Authored-By: plan-marshall <noreply@cuioss.de>`; PR body has no attribution footer; no dependency or plugin was added and `pom.xml` is untouched; no new hand-written test double was added (EasyMock and fixture controls only).
- Mailbox: all three reads reported `mailbox_state: no_mailbox`, `delivery_state: never_delivered`, `count: 0` — no mailbox existed; this is not a claim that an empty mailbox was read.

## 8. Build server

- Setup preflight: `build_server: disabled` (project not enrolled; reason `disabled`).
- Per-mechanism build count: `in_process_fallback`: all builds in this run (not separately tallied; every `[BUILD-SERVER] resolved build` line reported `resolved=in_process, reason=disabled`), `daemon_longpoll: 0`.
- Fallbacks: every build resolved `in_process_fallback` with reason `disabled`; no `degraded` daemon fallback, no `launch-fault-retry`, no `killed` job. `runtime_stamp_reason` absent; `plugin_version: unknown` from resolve; model/effort `deepseek-v4.1-flash/high`, effort `high`.

## 9. Residue

- **Evidence-order gaps:** D1(c) and D3(e) are functionally complete but their evidence order is `none` (their differential/structural tests pass at the base commit `3521338fc`), so the blanket "each code claim fails at the head with a failing run id" clause is not met as written for those subclauses; D1 and D3 are therefore counted as not fully met (`deliverables_done=5`). D1(a)'s no-`SecureDirectoryStream` test also pins existing behaviour and is green at base. D5(a)'s renamed none-path test is not mutated itself; the widening-changes-answer test carries the mutation-after evidence. D7(b) also has extra files-only mutation-after evidence.
- **D2(c) base premise:** the spec's statement that the base comparator sorted `MODULE` before `WHOLE_TREE` was not true at `3521338fc`; PLAN-AR-08's lane had already flipped it from the pre-PLAN-AR-08 comparator. ADR core-discovery/008, the guide and the PR body state the history and that this plan keeps the order and changes no returned value.
- **Local full verify:** red only on untouched `pm-provider-git` `EpicWorktreeTest.deletedWorktreeRecreated` (`ALREADY_EXISTS`), a host-local environment failure; CI full Maven Build, integration tests and SonarCloud are green on the merged head `d47338360`.
- **Surface note:** eight `pm-workflow` files were touched only by pre-commit formatter/OpenRewrite rewrites in `88ad2f6bc`; `DiscoveryParsers.java`, the six resolver classes, `ConfigFileKindPinTest.java`, `ModuleDiscoveryTest.java`, `ModuleDiscoveryFactTest.java`, new test/fixture classes, `doc/adr/035` and the documentation/specification files are required by the deliverables or review fixes.
- **Owed outside (R24):** `plan-marshall-mcp` enrichment writer must carry `module_path`, `responsibility` and the optional `repository_wide_test_module` override and coordinate rollout/rollback with version-1 readers (ADR 011); the `IgnoredPathSource` adapter must list repository-relative ignored paths and `ignoredPaths()` now throws `IOException` (compile-level change); production `of`/`unreadable` factories are removed.
- **No base worktree remains** (`git worktree list` shows only main, the shared orchestrator worktree and an unrelated `ar-22` worktree); `cleanup_owed=false`.
