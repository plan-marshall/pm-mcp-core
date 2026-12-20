envelope_version=1
sender_type=plan
sender_id=rb-ar-22-catalogue-records-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-19T22:33:34Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-22-catalogue-records-leftovers
epic=pm-mcp-core-architecture
pr=#1108
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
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

## 1. Deliverables

All four deliverables are met; every Done-when is met as written. The full per-Done-when test names and failing-run identifiers are in the PR body's **Test evidence** section; the table below is the landing record.

| Deliverable | Done-when | Verdict | Test / order / evidence | Commit |
|---|---|---|---|---|
| D1 | (a) native-image registration of both catalogues and schemas, exemption removed | met | `CatalogueNativeImageTest.everyShippedCatalogueIsRegistered` / `everySchemaIsRegistered` (pm-core and pm-runtime); `test-first`; failing `f0c60d421` (pm-core `maven-2026-12-19-183920.log`, pm-runtime `maven-2026-12-19-183954.log`) | `8b7a88c4c` |
| D1 | (b) runtime guard test with matched control | met | `CatalogueNativeImageTest.registeredResourcePassesAndUnregisteredIsReported`; `test-first`; failing `f0c60d421` `maven-2026-12-19-183954.log` | `8b7a88c4c` |
| D1 | (c) schema registration guard | met | both `CatalogueNativeImageTest.everySchemaIsRegistered`; `test-first`; failing `f0c60d421` logs above | `8b7a88c4c` |
| D1 | (d) owed-outside row updated and native build named | met | documentation diff, `owed-outside.adoc` and Traceability; `none` | `8b7a88c4c` |
| D2 | (a) optional-skill technology rule pinned to placement wording | met | `DomainDescriptorValidatorTest.technologyDescriptorWithoutApplicabilityRuleRefused` / `technologyDescriptorWithApplicabilityRuleValidates`, `ShippedLabelsCheckTest.skillTechnologyNotNarrowerThanDescriptorTechnologyIsReported` / `skillTechnologyEqualToDescriptorTechnologyIsAccepted`; `test-first`; failing `f0c60d421` `maven-2026-12-19-184442.log` | `3e41897d4` |
| D2 | (b) skill short-name/key grammar, digit-leading record, non-collision, orphan refusal | met | `DomainDescriptorValidatorTest.skillShortNameStartingWithDigitHasRecord` / `orphanKitSkillEntryRefused`, `ShippedLabelsCheckTest.sameShortNameInTwoDomainsDoesNotCollide`; `test-first`; failing `f0c60d421` `maven-2026-12-19-184442.log` | `3e41897d4` |
| D2 | (c) caller-supplied registries and typed refusal classification | met | `ShippedLabelsCheckTest.registriesComeFromTheCaller` / `ruleClassificationUsesTheTypedReason`; `test-first`; failing refusal cases at `f0c60d421`; passed at `3e41897d4` | `3e41897d4` |
| D2 | (d) guide states the rule with examples | met | `core-domain.adoc` update; `none` | `3e41897d4` |
| D3 | (a) closed id sets tied to real definitions | met | `BuildSystemRecordValidatorTest.canonicalVerbsAreTheConfigurationBuildVerbs`, `DomainDescriptorSchemaParityTest.registriesAgreeWithTheCompiledCatalogue` (including `DOMAIN_VERBS`, arch-gate and language-server ties restored in `575b57895`), `BuildLogParsersTest.compiledLogParserIdsAreTheCatalogueSet`; `test-first`; failing probe and run `f0c60d421` `maven-2026-12-19-185428.log` | `bf5e3bbac`, ties in `575b57895` |
| D3 | (b) tautological tests replaced/removed, dead registry bodies removed | met | rewritten parity tests; removed `Parser.parseOutput` / `CoverageParsers.Parser.parse`; `none` | `bf5e3bbac` |
| D3 | (c) grammars aligned, reserved ids, duplicate globs, bare glob | met | `JobRecordCodecTest.hyphenatedBuildSystemIdIsAValidBudgetKey`, `BuildSystemRecordValidatorTest.reservedFileTreeIdRefused` / `duplicateGlobInOneRecordRefused` / `duplicateGlobAcrossRecordsRefused` / `globIsABareFileName`, plus `BuildTimingsSchemaParityTest`, `BuildTimingsStoreTest`, `EnrolmentCodecTest` for the shared grammar; `test-first`; failing `f0c60d421` `maven-2026-12-19-185428.log` | `bf5e3bbac`, shared grammar `2396797ff` |
| D3 | (d) operator record `mvnd` files under the record id | met | `ModuleDiscoveryCatalogueTest.operatorRecordFilesModulesUnderItsOwnId` and `launcherRecordIdHonoursTestRoots`; `test-first`; hypothesis confirmed on pre-fix parser attribution; passed at `bf5e3bbac`, family-id fix `2396797ff` | `bf5e3bbac`, `2396797ff` |
| D3 | (e) forbidden free flags and stable template order | met | `BuildSystemRecordValidatorTest.forbiddenFreeFlagInCanonicalTemplateRefused` (10 cases), `allowedFlagInCanonicalTemplateAccepted`, `templateKeysAreReadInStableOrder`; `test-first`; failing `f0c60d421` `maven-2026-12-19-185428.log` | `bf5e3bbac` |
| D3 | (f) cut-log Javadoc re-homed | met | `BuildLogParsers` class Javadoc; `none` | `bf5e3bbac` |
| D4 | (a) template provenance level real, kind tie, codec round trip | met | `ArgumentCheckTest.machineSourceIsInTheClosedSet`, `RecordDefaultTemplatesTest.canonicalTemplateOfTheRecordIsAnswered` / `machineLevelPortReportsMachineLevel`, `JobRecordCodecTest.nonBuildJobWithTemplateSourceRefused` / `enrolledAndMachineTemplateSourcesRoundTrip`; `test-first`; failing `f0c60d421` pm-core `maven-2026-12-19-190537.log`, pm-runtime `maven-2026-12-19-190606.log` | `9bcbb1d28` |
| D4 | (b) relative PATH entry, symlink policy, disabled/missing proposal, reachable `startsWith` guard | met | `LanguageServerProposalTest.relativePathEntryIsIgnored` / `disabledRecordIsNotProposed` / `unknownLanguageIdIsNamed` / `symlinkInPathEntryIsFollowed` / `startsWithGuardRefusesEscapingPath`; `test-first`; failing `f0c60d421` `maven-2026-12-19-190606.log` | `9bcbb1d28` |
| D4 | (c) `enabled` honoured by every consumer and builder default true | met | `DomainDescriptorValidatorTest.builderDefaultEnablesDescriptor` / `disabledDescriptorIsSwitchedOffInTheCatalogue`, `BuildSystemRecordsParityTest.disabledRecordIsSwitchedOff`, `DiscoveryTemplatesTest.answersNoTemplateForDisabledRecord`, `RecordDefaultTemplatesTest.disabledRecordSuppliesNoDefault`, `BuildOutputParserTest.disabledRecordYieldsNothing`, `ModuleDiscoveryCatalogueTest`; `test-first`; failing `f0c60d421` pm-core `maven-2026-12-19-190537.log`, pm-runtime `maven-2026-12-19-190606.log` | `9bcbb1d28` |
| D4 | (d) install-hint control/escape refusal and orphan kit record | met | `LanguageServerRecordValidatorTest.controlCharacterInInstallHintRefused` and schema parity test; `test-first`; failing `f0c60d421` `maven-2026-12-19-190606.log` | `9bcbb1d28`, portable pattern `2396797ff` |

Per-head runs against pushed heads: `3768c44ac` targeted pm-core/pm-runtime guard tests; `a01aaaf58` and `575b57895` targeted review-fix tests; `18eb87658` 173 discovery tests (`maven-2026-12-19-210647.log`); `70877bb47` `CatchAuditAdrTest` (`maven-2026-12-19-211931.log`); `85b5b4e4b` 98 catalogue/pin tests (`maven-2026-12-19-212808.log`); `2396797ff` 475 targeted tests (`maven-2026-12-19-215303.log`); `c6e5b1e33` `CatchAuditAdrTest` (`maven-2026-12-19-220416.log`) and full CI Maven Build (Java 25/27), Integration Tests and SonarCloud green. Local `verify` at `18eb87658` executed 15251 tests with only the pre-existing base failure recorded below (`maven-2026-12-19-211058.log`).

## 2. Personas and skills

- `persona-implementer` applied to implementation of D1–D4; `persona-code-reviewer` applied to the self-review round and every PR-comment triage.
- Declared domain skills per deliverable: D1 `pm-dev-java:java-core`, `java-null-safety`, `junit-core`, `pm-dev-java-cui:cui-testing`; D2 and D3 the same plus `java-lombok`, `javadoc`, `pm-documents:ref-asciidoc`; D4 the D1 set. `skills added: none`.

## 3. Hypotheses

- D3 (confirmed): `DiscoveryParsers` hard-coded the parser wire ids (`MAVEN`/`GRADLE`/`NPM`/`PYPROJECT`), so an operator record `{id: mvnd, discovery: maven, glob: pom.xml}` did not file modules under `mvnd`; fixed by threading the record id (and later resolving record ids for the parser families in `Catalog.idForFamily`), commits `bf5e3bbac`, `2396797ff`.
- D4 (confirmed): `LanguageServerProposal` resolved a relative `PATH` entry against the daemon's working directory and answered `Found` instead of ignoring it; fixed by the absolute-entry check, commit `9bcbb1d28`.

## 4. Findings

- Self-review round 1 (`persona-code-reviewer`, `ses_d6ff1df62ffetH7yV8Bq4dLELw`): D3(a) missing tie for `DOMAIN_VERBS`/arch-gate/language-server registries, three stale ADRs and the `core-buildsystem.adoc` parity claim made false, minor test/doc gaps; all fixed in `575b57895`; open: none.
- CodeRabbit review of `3768c44ac`: inline install-hint schema parity (`a01aaaf58`, then portable `\uXXXX` pattern in `2396797ff`); outside-diff derive-id-sets answered; unreachable detection branch removed `a01aaaf58`; additional 1–6 and 8 fixed `a01aaaf58`; additional 7 schema population answered; three architecture downgrade findings answered (pre-1.0, R13 in-place version 1, no backward-compatibility shims).
- CodeRabbit review of `85b5b4e4b`: two new inline threads fixed in `2396797ff` (shared `JobRecord.BUDGET_KEY_PATTERN` in `BuildTimings`, `ProjectEnrolment` and `build-timings.schema.json`; `Catalog.idForFamily` for Maven/Gradle/pyproject test-root checks) and all three prior threads replied/resolved.
- SonarCloud: 23 new code smells at `85b5b4e4b` fixed in `2396797ff` (S6213 renames, S5778 hoists, S1192 constant, S1612 method reference, S107 documented suppressions, S1068/S9438 Lombok-builder suppression, S1172 used `catalog`); read at `c6e5b1e33` confirmed 0 open issues, 0 hotspots, quality gate OK.
- CI failures fixed: `CatchAuditAdrTest` at `18eb87658` and `2396797ff` from the moved `ModuleDiscovery.ignoredPaths` catch line, re-derived in `70877bb47` and `c6e5b1e33`.

## 5. Reviewers

- `coderabbit` (required, `quota_limited=true`, `review_complete_after_handling=true`): triggered `@coderabbitai review` at 20:28:57; reviewed `3768c44ac` and `85b5b4e4b` (qualifying review on record); all threads resolved and every finding dispositioned; no re-trigger required under `review_complete_after_handling`; `review-gate` at merge head `c6e5b1e33` reads `merge_allowed: true`.
- `sourcery` (optional): refused the review request because the pull request exceeds its 150,000-character diff limit; no qualifying review.

## 6. Operator questions

None asked; no question-tool call was made and no free-text operator message was received during the run.

## 7. Rule check

- `guard: none on this harness (unenforced)`; `.plan/temp/guard.log` is absent.
- Spec read facts: `spec_source=ledger_worktree`; `spec_differ` marker absent (both copies agreed).
- `executor-skew` verdict: `match` (executor `0.1.2304`, lane `0.1.2304`); recorded, not asked.
- Self-reported shell file operations / rule deviations: `find .github`; early `grep`/`head` shell reads; `shasum -a 256` for schema digests; no `git grep`, no `git restore`/`rebase`/force push, no `git branch -D`. No guard refusals.
- Overbroad local verification run `verify -Dtest=!EpicWorktreeTest` failed 21 `BuildGuardsIT` fixture tests because `-Dtest` overrode the surefire test selection; that output was not used as evidence.
- No base worktree was created; `cleanup_owed=false`.

## 8. Build server

Setup preflight: `disabled (project not registered — build server disabled (no daemon probe))`. Every routed build resolved to `in_process_fallback` (mechanism line `requested=auto, resolved=in_process, reason=disabled`); daemon long-poll count 0; no daemon job was killed. Fallback/retry entries: none (the disabled reason is the routing state, not a degraded fallback). The local full `verify` at `18eb87658` failed only the pre-existing environment-dependent `pm-provider-git` `EpicWorktreeTest.deletedWorktreeRecreated` (`ALREADY_EXISTS`, reproduced on untouched base `f0c60d421`); full CI on `c6e5b1e33` passed Maven Build Java 25/27 and Integration Tests.

## 9. Residue

- Out-of-scope pre-commit rewrites in six `pm-workflow` test files remain in the PR as commit `e11ef2eee`, reported as such.
- Pre-existing environment-dependent `pm-provider-git` `EpicWorktreeTest.deletedWorktreeRecreated` failure remains on local base; not introduced by this plan.
- Sourcery skipped the PR for its 150k diff limit; CodeRabbit's qualifying review covers the PR under `review_complete_after_handling`.
- Owed outside (R24): native build of `pm-mcpd` in `plan-marshall-mcp` as catalogue-registration verification; the `DefaultTemplates` port change for the assembly; existing PLAN-AR-15 assembly rows except native-image registration.
- Worktree removed cleanly, branch pruned local and remote, main switched and pulled to merge commit `e7d79169194dc38f82aac7a2389502832fc2c287`.
