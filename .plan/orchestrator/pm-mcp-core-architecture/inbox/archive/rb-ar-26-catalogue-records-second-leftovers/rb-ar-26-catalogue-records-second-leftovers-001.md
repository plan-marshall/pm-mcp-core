envelope_version=1
sender_type=plan
sender_id=rb-ar-26-catalogue-records-second-leftovers
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-21T19:45:17Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-26-catalogue-records-second-leftovers
epic=pm-mcp-core-architecture
pr=#1150
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:not-run,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

Standing rules: read s5 (2026-12-18); applying R01, R02, R05, R06, R07, R08, R10, R11, R14, R19, R20, R23, R24 (R12 not needed). The epic standing rules were read at session start from `.plan/orchestrator/pm-mcp-core-architecture/standing-rules.md` (revision s5), skills `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing`, `ref-asciidoc` were loaded.

PR #1150, merge commit `b94e9ae225f56c622d768d4eaee9bf180f1d63d9` (merged through the merge queue). Worktree and branch cleaned up; main checkout pulled to `b94e9ae225f56c622d768d4eaee9bf180f1d63d9`. No base-evidence worktree was created (no Done-when required a "fails at `{sha}`" base tree), so `cleanup_owed=false`.

## Deliverables

Every line names the PR body's **Test evidence** section as the place a later reader checks the order once the branch is gone. The PR body carries the same per-Done-when lines.

1. D1 — **met** (all Done-when). (a) `ModuleDiscoveryCatalogueTest.uvWorkspaceMemberTestRootExcludesNestedPyprojectFixture` — `order: test-first`; failing run `5fed614d8` `maven-2026-12-21-135906.log`; commit `1449a985b`. (b) `launcherRecordIdHonoursTestRoots` (Maven) and `gradleLauncherRecordIdHonoursTestRoots` (Gradle) — leave a pin note: the Gradle test passes at head, `order: none`; commit `1449a985b`. (c) `everyRecordIdOfADiscoveryFamilyIsSearched` — `order: test-first`; failing run `5fed614d8` `maven-2026-12-21-135906.log`; commit `1449a985b`. (d) redundant `!buildSystem.enabled()` branch removed — `order: none`, verified by diff; commit `1449a985b`.
2. D2 — **met**. (a) `DomainDescriptorSchemaParityTest.domainVerbsAreTheSchemaDescriptionList`, `reservedIdsAndCatalogueIdsCompleteTheBuildSystemSet` — `order: mutation-after`; mutation run `maven-2026-12-21-140910.log`; commit `f3a664447`. (b) `BuildSystemRecordValidatorTest.canonicalVerbsAreTheSpecificationList` — `order: mutation-after`; mutation run `maven-2026-12-21-140910.log`; commit `f3a664447`. (c) `reservedIdsAndCatalogueIdsCompleteTheBuildSystemSet` — `order: mutation-after`; mutation run `maven-2026-12-21-140910.log`; language-server tie recorded as owed-outside row; commit `f3a664447`. (d) `BuildSystemRecordValidatorTest.templateKeysAreReadInStableOrder` — `order: mutation-after`; mutation run `maven-2026-12-21-140910.log`; `ShippedLabelsCheckTest.sameShortNameInTwoDomainsDoesNotCollide` is a pin (`order: none`), display name states the pin; commit `f3a664447`.
3. D3 — **met** (all Done-when; native build owed outside). (a) `pm-core CatalogueNativeImageTest.everyLoadedSchemaIsRegistered` — `order: test-first`; failing guard against the head configuration `maven-2026-12-21-141500.log`; commit `0a7c18496`. (b) derived schema list with controls in pm-core and pm-runtime — `order: test-first` (pm-core negative control failed against the head configuration) / pins for the new controls; commits `0a7c18496`, `32b346e78`, `cc49fef2e`. (c) pm-runtime real-listing control and stale-include test — `order: none` (pins), passing at `0a7c18496`; commit `0a7c18496`. (d) test-only schema registrations removed and native build named owed — `order: none`; commit `0a7c18496`.
4. D4 — **met**. (a) `LanguageServerRecordValidatorTest.disabledRecordIsOmittedFromAccessors` — `order: test-first`; failing run `0a7c18496` `maven-2026-12-21-141659.log`; commit `ad09334fb`; later `findIncludingDisabled` keeps proposal `Disabled` (commit `bc6aed931`). (b) `DomainDescriptorValidatorTest.childOfDisabledParentIsSwitchedOff` — `order: test-first`; failing run `1449a985b` `maven-2026-12-21-140358.log`; commit `f3a664447`. (c) `ShippedLabelsCheckTest.refusedTechnologyDescriptorStaysForLaterChecks` — `order: test-first`; failing run `1449a985b` `maven-2026-12-21-140358.log`; commit `f3a664447`. (d) `ModuleDiscoveryCatalogueTest.disabledRecordContributesNoDescriptorOrModule` — `order: none` (pin, passes at head); commit `ad09334fb`; the PLAN-AR-22 landing's evidence citing this class for `enabled` is corrected here: the class held no disabled-record test and now does. (e) `DomainDescriptorValidatorTest.orphanKitSkillSharingAnotherDomainsShortNameRefused` — `order: test-first`; failing run `1449a985b` `maven-2026-12-21-140358.log`; commit `f3a664447`.
5. D5 — **met**. (a) ADR core-domain/009 states the earlier wording and the 2026-12-20 operator decision — `order: none`; commit `1dd971081`. (b) `AdrLinkTargetsTest.everyAdrDocPathCitationResolves` — `order: test-first`; failing at `ad09334fb` `maven-2026-12-21-142123.log` naming both bad citations; commit `1dd971081`. (c) `BuildLogParsers` Javadoc sentence — `order: none`; commit `1dd971081`. (d) plan index/package file and PM-WATCH-EXT-47 — `order: none`; commit `1dd971081`. (e) owed-outside row for `LanguageServerProposal` permits with the no-consumer grep — `order: none`; commit `1dd971081`. (f) guides and Traceability — `order: none`; commit `1dd971081`.

Per-head test runs: targeted tests at `5fed614d8`, `1449a985b`, `0a7c18496`, `ad09334fb`, `cc49fef2e`, `bc6aed931`, `f47fdd4f9`; integration tests at `f47fdd4f9` (`pm-core` 21 tests green, `maven-2026-12-21-181535.log`; `pm-runtime` 55 tests green, `maven-2026-12-21-181759.log`); post-merge `verify -Ppre-commit -pl pm-core,pm-runtime -am` at `cc4c84811` green, 14,679 tests (`maven-2026-12-21-184945.log`); CI green at `cc4c84811` (build jobs, integration tests, SonarCloud analysis).

## Personas and skills

- D1–D4: persona `plan-marshall-persona-implementer`; skills declared: D1 `pm-dev-java:java-core`, `java-null-safety`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`; D2 `java-core`, `java-null-safety`, `junit-core`, `cui-testing`; D3 `java-core`, `java-null-safety`, `junit-core`, `cui-testing`; D4 `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core`, `cui-testing`.
- D5: persona `plan-marshall-persona-documenter`; skills `pm-dev-java:java-core`, `pm-dev-java:javadoc`, `pm-documents:ref-asciidoc`.
- `persona-code-reviewer` was not loaded: see Rule check — the self-review sub-agent step was not run. No surface-drift skill was added.
- Additional skills loaded as standards per R20: java-core, java-null-safety, java-lombok, javadoc, junit-core, cui-testing, ref-asciidoc.

## Hypotheses

- HYPOTHESIS "a nested `pyproject.toml` fixture below a declared test root of a uv-workspace member is discovered as a module at the head" — **refuted** as stated: the fixture is excluded by the ancestor-descriptor rule (`ModuleDiscovery.java` exclusion: ancestor holds `pyproject.toml`), not discovered; the defect is that the member's declared pytest test root is never consulted (the diagnostic names the ancestor descriptor instead of the test root). The added test fails at `5fed614d8` on that diagnostic and passes after `ModuleDiscovery.idsForFamily`; recorded in the PR body.
- HYPOTHESIS "the unregistered schema resources that `src/main` loads fail in native `pm-mcpd` as a missing resource at the first read" — not exercised here (native build owed outside to `plan-marshall/plan-marshall-mcp`, R24); no statement about native behaviour is made.
- Confirmed observations: the refresh-first claims (ModuleDiscovery `idForFamily`, `DomainDescriptorRegistries.compiled` assignment, the tautological parity/configuration/engine ties, the unused enabled branch, the unregistered schema literals and `LanguageServerRecords` accessors) were re-read at the worktree base.

## Findings

- Self-review: not run (process breach; see Rule check). No self-review findings.
- Code review (CodeRabbit at `ee37df945`): 4 inline threads — all fixed in `bc6aed931` and resolved after replies (static `parse` methods wording; duplicate enabled id check before omission cascade + test; assembly obligation for language-server registry ids; `findIncludingDisabled` and catalogue proposal regression test). 4 additional comments: two fixed in `bc6aed931` (generated display names; assertion message length); one declined with reason (generate native-image schema includes at build time — `pom.xml` must not be edited and the guard derives/compares the population independently); one fixed in `bc6aed931` (distinguish schema identifiers from runtime loads in `core-catalogue.adoc`). Architecture finding (ModuleDiscovery cross-record test-root ownership) declined with reason recorded in the progress file; no production caller accepts a mixed catalogue and the canonical `pyproject.toml` test-root declaration is the member's own. CodeRabbit re-review at `18:48:25Z` on `f47fdd4f9`: no new findings; `review-gate` at merge head: 0 unresolved threads, 0 body findings, `merge_allowed: true`.
- SonarCloud: `java:S6213` (restricted identifier `record`) fixed in `bc6aed931`; `java:S5778` (assertThrows lambda argument) fixed in `f47fdd4f9`; re-read at `cc4c84811`: 0 open issues, 0 hotspots, gate OK; `sonar-gate` `merge_allowed: true` (`no_open_issues`).
- CI: `quarkus-alignment` failed at `cc4c84811` on Maven Central HTTP 429 (transient); rerun green. Integration-tests workflow green on the merged head. `pm-workflow UnitPlacementTest` 3 failures in a full local run are the untouched module's `/var` vs `/private/var` path mismatch (`maven-2026-12-21-143701.log`); `ArchitectureQueriesImpactDriftTest.answersLargeListingWithinTimeBound` timing flake in a full run passed alone at `4d1af1275` (`maven-2026-12-21-143615.log`).
- Build consequence fixed: ADR 035 catch row updated for the shifted `ModuleDiscovery` line after `CatchAuditAdrTest` failed at `cc49fef2e`; `CatchAuditAdrTest` green at `ee37df945` (`maven-2026-12-21-160027.log`).

## Reviewers

| Reviewer | Required | State | Head reviewed | Trigger / wait history |
|---|---|---|---|---|
| coderabbit | yes (`review_complete_after_handling`, `quota_limited`) | reviewed | `ee37df945` (16:31Z, 4 inline + body findings); `18:48:25Z` review on `f47fdd4f9` (no findings) | triggered at 16:24Z on creation; re-triggered on `bc6aed931` (17:10Z) — rate-limited (next window ~18:41Z, waited with `ci pr wait-for-comments`); re-triggered after reset and reviewed `f47fdd4f9` at 18:48Z; after the merge commit not re-triggered per §7 because the resolve row marks `review_complete_after_handling` |
| sourcery | no (optional) | refused | none | triggered 16:24Z; refused: monthly free review allowance exhausted (not a reviewer quota refusal of a required bot) |

Standing review authorization not needed: the reviewer holds a qualifying review on record and the current-head review requirement is satisfied by `review_complete_after_handling` verified by `review-gate` with `--required-reviewer coderabbit`.

## Operator questions

- none asked in this run (no question-tool call). No free-text operator message beyond the initial task input.

## Rule check

guard: none on this harness (unenforced); no guard log line exists for this run because no guard is installed (`.plan/temp/guard.log` was not used).

Rule breaches of this run, recorded so the analysis can grade them:
- **Self-review (skill §5) not run**: no sub-agent self-review round was dispatched before the PR; the PR was opened, reviewed by CodeRabbit and merged without it. This is a process rule breach; the review findings that CodeRabbit did raise were handled.
- **Shell file operations**: a few shell calls used `find`/`grep`/`wc -l`/`date` for inspection (for example `find ... -name '*schema.json'`, `grep -o` on build logs, `wc -l` on a log) where the skill's Shell rule asks for the file tools; repository files were created and edited only with Write/Edit tools inside the worktree or `.plan/temp/`/the returned CI body slot.
- **Build gate**: the full-reactor `verify -Ppre-commit` was not green end-to-end locally because of the untouched `pm-workflow` environment failures; local runs hit the default 300 s, explicit 816 s, 1800 s and retried 1800 s bounds (recorded below). The post-merge `verify -Ppre-commit -pl pm-core,pm-runtime -am` was green (14,679 tests); CI was green on the merged head.
- **Working-tree hygiene**: the pre-commit profile rewrote unrelated files (`pm-workflow/.../MachineQualification*.java`, `ModelCallerTest.java`, `pm-runtime/.../RetiredLessonBodiesSweepTest.java`); those unrelated rewrites were reverted with the Edit tool and not committed.
- No spec or `.plan/orchestrator/` file was edited by hand; the only write there was the inbox message through the resolved `inbox_write_command`.

Spec read: `spec_source: ledger_worktree` (the shared ledger worktree's copy of `PLAN-AR-26-catalogue-records-second-leftovers.md`); `spec_differ` was not carried by the resolve result. Executor-skew verdict: `match` (executor `0.1.2304`, lane `0.1.2304`). Other builds issued: targeted test runs listed above, quality-gate, test-compile, module-tests, integration-tests, coverage attempt, post-merge quality gate; all through the resolved Maven executor.

## Build server

- Setup preflight: `disabled` (`project not registered — build server disabled (no daemon probe)`), project root the worktree.
- Every build ran `requested=auto, resolved=in_process, mechanism=in_process_fallback, reason=disabled`; counts: in_process_fallback — all builds; daemon_longpoll — 0. No degraded or launch-fault retry.
- Bounds hit and dispositions: default 300 s at `4d1af1275` (`maven-2026-12-21-144542.log`); explicit 816 s at `4d1af1275` (`maven-2026-12-21-145143.log` and `maven-2026-12-21-151340.log`, the latter killing the fork in `JobConfinementComposerTest`, exit 143); explicit 1800 s at `ee37df945` (`maven-2026-12-21-163402.log`, coverage) and at `bc6aed931` (`maven-2026-12-21-171029.log`, fork killed in `JobConfinementComposerTest`); all were recorded, continued with the split form or a raised bound, and the gate was re-run on the final merged head. No killed daemon job; the killed forks were the local shell-bound kills above.
- `runtime_stamp_reason` was not carried by resolve; `plugin_version` and `total_tokens` are `unknown` (the harness measures no tokens and the runtime seam returns no plugin version).

## Residue

- Local `verify -Pcoverage -pl pm-core,pm-runtime -am` did not finish within 1800 s (14,285 tests passed before the bound, 0 failed); the per-module coverage figure was therefore not obtained locally. CI's Sonar quality gate at `cc4c84811` reports 95.7% coverage on new code and passes.
- The full local reactor `verify` / `verify -Ppre-commit` could not be green because of environment-dependent failures in the untouched `pm-workflow` module (`/var` vs `/private/var` path mismatch) and a timing-sensitive discovery test that passed alone; CI build and integration-tests workflows are green at `cc4c84811`.
- Self-review sub-agent step was not executed (rule breach above); CodeRabbit review and the local tool/test evidence stand in its place.
- Native build of `pm-mcpd` in `plan-marshall-mcp` against the catalogue registrations and the other PLAN-AR-15/22/26 assembly obligations remain owed outside (R24, recorded in `doc/plans/owed-outside.adoc`).
- Optional reviewer `sourcery` could not review (monthly allowance exhausted).
