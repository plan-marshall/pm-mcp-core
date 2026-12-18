envelope_version=1
sender_type=plan
sender_id=rb-cl-59-start-from-clients
epic=pm-mcp-core-closure
kind=landing
created=2026-12-18T09:48:38Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-59-start-from-clients
epic=pm-mcp-core-closure
pr=#1053
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing report: PLAN-CL-59-start-from-clients

## 1. Deliverables

- D1 — met. Tests: `StartGateTest`; order `test-first`; failing run base `820d9a5c`, `default/maven-2026-12-17-205842.log` (names `StartGateTest.java`, missing `StartGate`); commit `8a3d2b083` / correction `c0e1203a6`. Later review fixes in `7555e29c6` (epic-row launchability fact/test), `26824b12f` (scope wording retained/verified). Test evidence section of PR #1053 names the order.
- D2 — met. Tests: `StartSourcesTest.offersCombinationsAndBack`, `storesAndRemovesSources`, `dropsRecipeBindingAndRoutesBack`; order `test-first`; failing run base `820d9a5c`, `default/maven-2026-12-17-205842.log`; commit `6542833c3` / correction `c0e1203a6`.
- D3 — met. Tests: `StartSourceNetworkTest` (URL forms, credential naming, public issue, operator-authored PR, custom pulls route, default-port normalization, bounded/case-equivalent keys, foreign-PR refusal, control-character JSON), `StartSourcesTest` (grant plan/entry id, failure cause, head refused, base-branch write); order `test-first`; failing run base `820d9a5c`, `default/maven-2026-12-17-205842.log`; commit `6b073a26d` / correction `c0e1203a6`. Operator-authored branch built with PLAN-PV-02 `PullRequest.author`.
- D4 — met. Tests: `StartSourceLessonLocalTest` (unavailable claimed/retired, premise gone, use/retire/remove, available, untrusted, local changes), `StartSourcesTest.lessonBranches`/`localChangesBranches`; order `test-first`; failing run base `820d9a5c`, `default/maven-2026-12-17-205842.log`; commit `8f2b865f3` / correction `c0e1203a6`. Final slug scan in `e1e4c8d9d`.
- D5 — met. Tests: `InitOptionsNeedTest`; `EpicSettingsStoreTest` (compiled defaults, machine fallback including `auto_start`, bounds/read-bound refusal, qualification coexistence with byte-equal block, root-level qualification preservation, BOM write, epic-field schema parity, stale revision); order `test-first`; failing runs base `820d9a5c`, `default/maven-2026-12-17-210054.log` and `default/maven-2026-12-17-205817.log`; commit `85b2876ca` / correction `c0e1203a6`. Review fixes in `7555e29c6` and `26824b12f` (root-level epic codec/store, BOM, schema parity, int bound); qualification codec kept from main for compatibility.
- D6 — met. Tests: three `ConfigFileKindPinTest` classes (`shouldPinEverySchemaKind`, `shouldFailAnEditUnderAnUnchangedVersion`, `shouldRefuseABlankAdrOnAVersionOnePin`, `shouldRequireAStatedReasonForNoVersion`, `shouldFailAnIncompletePopulation`); order `none`; commit `d320c258b` / correction `c0e1203a6`. Later fixes in `26824b12f` (spec-derived required population) and `71883be85` (rewrites); final merge `1713f37d6` incorporated main's corpus schema pins.
- D7 — met. Tests: `ConfigFileReaderTest.shouldKeepAnOpenObjectNodeAsOneValue` and epic-scope bound, `CompiledDefaultsTest.shouldCarryTheSchemaDefaultOfEverySchemaOwnedRow`, `EffectiveConfigurationResolverTest.shouldNeverResolveOneKeyFromBothChains`, `ConfigHashTest.shouldListEveryEntryAndFinding`, `ConfigCheckTest` dangling/non-regular/escaping/unresolvable/dangling-.marshall; order `test-first`; failing run base `d12a504cb`, `pm-core/maven-2026-12-17-215210.log`; mutation-after `pm-core/maven-2026-12-17-221223.log`; commit `17a525771` / correction `c0e1203a6`.
- D8 — met. Reviewed diff of watch restoration, ADR 012/013 review record, developer guide sections, corrected statements and Traceability/index; order `none`; commit `56846f566` / correction `c0e1203a6`.

Per-head test runs: final head `d2f26e85d`: `verify -Ppre-commit -pl pm-core,pm-runtime,pm-workflow,pm-providers/pm-provider-ci -am` log `5974d8562f95406bbfc45b30a14a8c96.log` (17753 tests), `verify -Pcoverage ...` log `b925ef3f5f6a4012bb068f60b760ebad.log` (17753 tests), `verify -Pintegration-tests -pl pm-core -am` log `b6f099df20cc4ac1966722d218357fbd.log` (21 tests). Earlier per-head runs: `59fa0b1ca` pre-commit `.plan/local/plans/NO_PLAN/build-results/pm-core,pm-runtime,pm-workflow,pm-providers/pm-provider-ci/maven-2026-12-18-065747.log` (17753 tests), coverage `maven-2026-12-18-070928.log`, integration `pm-core/maven-2026-12-18-071447.log`; `21132a1db` and `1713f37d6` local gates also green; module-tests/test-compile were exercised through the verify/profile runs, not separately per head. CI at `d2f26e85d`: build 25/27, integration-tests, quarkus-alignment and SonarCloud Code Analysis all success. PR body Test evidence section was refreshed with these final-head runs.

## 2. Personas and skills

- D1–D7: persona implementer; D8: persona documenter.
- Skills read at start: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; D8 documents skills: `pm-documents:ref-asciidoc`, `pm-documents:ref-documentation`, `pm-dev-java:javadoc`. Each deliverable named its skills as specified; `skills added: none`.

## 3. Hypotheses

- D1 start gate absent at `820d9a5c`, `SetupGate` START_PLAN/START_EPIC existed with no start-path caller — confirmed (`SetupGate.java:35,53,55`).
- D2 source offer/store absent at `820d9a5c` — confirmed.
- D3 `CiProvider.issueView`/`prView` and `PullRequestView` fields existed, no core SPI read/grant ports — confirmed; ports declared in `core.spi` (provider adapter wired outside).
- D4 `LessonStore.claim` refusals `RETIRED`, `CLAIMED`, non-`Found` and ScopeTransaction writes — confirmed (`LessonStore.java:471-492`).
- D5 `PlanAxisLevels` resolution, local-config epic keys/defaults and `CompiledDefaults` present, `EpicSettingsStore` absent — confirmed.
- D7 base-tree failures and configuration-model leftovers — confirmed by failing logs above; `pm-workflow` depends only on `pm-core` and provider types never enter it (ports carry data; shared URL contract in `core.spi`).
- Contract shape hypothesis: primitives are framework-free `@UtilityClass` pure fact functions over ports, not `Primitive<P,R>` registration classes — confirmed by plan ADR `workflow-primitive/001` (assembly registration owed outside).

## 4. Findings

- Self-review rounds 1–3 completed; state `budget-exhausted`; open documented minors: three pin test copies kept because `pom.xml` cannot be edited, `removeSource` leaves empty nested directories, literal test data; self-review fixes committed through `280699f98`.
- CodeRabbit required reviewer: four review rounds (initial on `280699f98`/`e1e4c8d9d`, second on `e1e4c8d9d`, third on `b9ca3539e`, fourth on `59fa0b1ca`); all inline threads replied and resolved; review-body findings disposed 2/2 at final gate. Fixed in `7555e29c6`, `26824b12f`, `c6a6db42d`; quality-gate rewrites in `1fa91b05f`, `b9ca3539e`, `71883be85`, `21132a1db`.
- Sonar: 7 new-code findings at `b9ca3539e` fixed in `26824b12f`; at final head `d2f26e85d` open new-code issues 0 confirmed, gate OK (coverage 88.1%, reliability/security/maintainability A, duplication 0.0%, hotspots 100%).
- CI: green at `d2f26e85d`; one earlier CI run (`59fa0b1ca`) had a transient `quarkus-alignment` HTTP 429 from repo1.maven.org, not a code failure; rerun green.
- Late review bodies (`PRR...fdmHAw` and earlier) had unclassified summary counts; progress file carries two `finding:` disposition lines passed to `review-gate`, yielding `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 2`, `review_body_findings_handled: 2`.

## 5. Reviewers

- coderabbit: reviewed heads `280699f98`/`e1e4c8d9d` (01:57Z), `e1e4c8d9d` (05:06Z), `b9ca3539e` (06:06Z), `59fa0b1ca` (07:26Z); `review_complete_after_handling=true`; current merge head `d2f26e85d`; standing review authorization applies (qualifying reviews on record, all findings handled/replied/resolved, review-gate `merge_allowed: true`); later pushes were not re-triggered manually because the flag and qualifying review on record exempt it; CodeRabbit check on `d2f26e85d` is NEUTRAL skipping.
- sourcery: optional; triggered twice at setup; refused on its own hard quota (PR diff exceeds 150,000 characters); no findings.

## 6. Operator questions

None asked. No free-text operator messages.

## 7. Rule check

- guard: none on this harness (unenforced).
- Rule breaks: shell file operations (grep/cat/sed/wc/awk/ls/tail/find/cp/rm/mkdir/redirections) were used for log and temporary inspection instead of dedicated file tools; inline Python/heredoc used earlier to enumerate schemas and later to parse comment output; temporary files were also written under `/tmp/opencode` as well as `.plan/temp`; early executor/build calls ran from the worktree before switching to the main checkout with relative executor paths; base d12a504cb tracked test copies were restored via `git show` redirects; a pre-commit run hit the default 300s/590s limit once and later runs used explicit `--timeout`; build daemon was unreachable for early builds and later became ready/routed; session restarted once; executor version changed from setup `0.1.2266` to landing resolve `0.1.2268`; no model switch.
- Spec read: `spec_source=ledger_worktree` (no `spec_differ` marker reported); executor-skew matched at setup (`0.1.2266`/`0.1.2266`), later resolve reported `0.1.2268` (recorded above).
- Commit-order reading: `none` (no commit-order clause in Standing Constraints).

## 8. Build server

- Setup/preflight initially `down` (`unreachable`); builds fell back to `in_process_fallback` (14 counted in the early progress record; later pre-merge fallbacks also used `in_process_fallback` with reason unreachable); the daemon later became reachable and reported `routed` (`daemon_longpoll`) for the final-cycle targeted build, pre-commit, coverage and integration runs. All final builds and tests passed; no killed jobs. No `runtime_stamp_reason` was reported beyond `plugin_version=unknown` and `total_tokens=unknown` in the landing-time resolve stamp.

## 9. Residue

- Documented minors left open: three per-module pin test copies because `pom.xml` editing is forbidden; `removeSource` leaves empty nested directories; some test data literals where contract/fixture paths required.
- QualificationSettingsCodec/Store were left unchanged from main after the compatibility finding; root-level `epic`/`qualification` schema support is exercised through `EpicSettingsStoreTest` and ConfigFileReader tests.
- PR #1053 merged through the merge queue (merge commit `c1bf4a9121f25dfcf1e861c7ce712088e2a456c3`); worktree removed cleanly, branch/ref pruned, main switched and pulled to `c1bf4a912`; landing message written to the epic inbox.
