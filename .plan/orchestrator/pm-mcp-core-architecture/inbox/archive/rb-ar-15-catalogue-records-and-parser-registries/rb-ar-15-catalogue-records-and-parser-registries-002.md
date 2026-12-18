envelope_version=1
sender_type=plan
sender_id=rb-ar-15-catalogue-records-and-parser-registries
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-18T20:32:49Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-15-catalogue-records-and-parser-registries
epic=pm-mcp-core-architecture
pr=#1040
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

# PLAN-AR-15 — Catalogue records and parser registries

Split into the code PR #1040, merged through the merge queue as
`1e7c6c616eef510dcabec25271646426ab77baf3` from
`feature/ar-15-catalogue-records-and-parser-registries` at `18a8790e2`, and the stacked documentation PR #1047,
retargeted to `main` and merged as `b91f8c75e98a9ef56bd07e1532e07baefdca3784` from
`feature/ar-15-catalogue-docs` at `5d511cdf7`. The `pr` fact names the code PR; the engine is merged at the
docs merge commit. Guard: none on this harness (unenforced). Standing rules: s4 (2026-12-14); R01, R02, R05, R06,
R07, R08, R10, R11, R13, R14, R19, R20, R23, R24.

## 1. Deliverables

Spec read from the ledger worktree (`spec_source: ledger_worktree`, no `spec_differ` marker). Base-sha evidence was
produced on detached base worktrees with the test files copied in; failing logs are under
`.plan/local/plans/NO_PLAN/build-results/`. Every order is `test-first`; the failing base runs are recorded in the
PR #1040 body (Test evidence).

| # | Done-when | Verdict | Test | order | Failing base run | Commit |
|---|---|---|---|---|---|---|
| D1 | descriptor schema/validator gain `language_servers`, `enabled`, `kit`; registries handed in; id grammars; `DomainDescriptorRegistries`; package file | met | `DomainDescriptorValidatorTest`, `DomainDescriptorSchemaParityTest` | test-first | base `be01375cb`, `maven-2026-12-17-122224.log` | `9829bbbd2`, `8c032c863`, `805ee949d` |
| D2 | `core.buildsystem` record/schema/validator, shipped `build-systems.json`, `DiscoveryParsers`/`BuildLogParsers`/`CoverageParsers` with `ids()` and named `require(id)` refusal; native-image and `pm-e2e` load owed outside | met | `BuildSystemRecordValidatorTest`, `BuildSystemRecordsParityTest` | test-first | base `be01375cb`, `maven-2026-12-17-122314.log` | `a52109697`, `8c032c863` |
| D3 | consumers read records; `VerifiedJob`/`JobRecord` carry template source, `template_source` persisted; `machine` closed but no code path sets it | met | `BuildOutputParserTest`, `RecordDefaultTemplatesTest`, `ArgumentCheckTest`, `SubprocessJobRunnerTest` | test-first | base `be01375cb`, `maven-2026-12-17-122349.log` | `ae8dc1e8a`, `8c032c863` |
| D4 | optional skills require a technology; `ShippedLabelsCheck` clean control and violating fixture per rule; delivery owed outside | met | `DomainDescriptorValidatorTest`, `ShippedLabelsCheckTest` | test-first | base `be01375cb`, `maven-2026-12-17-122511.log` | `4aa22b662`, `8c032c863` |
| D5 | language-server record/schema/validator, shipped `language-servers.json`, pure PATH proposal fitting `ProjectEnrolment.LanguageServer` | met | `LanguageServerRecordValidatorTest`, `LanguageServerProposalTest` | test-first | base `be01375cb`, `maven-2026-12-17-122539.log` | `e838f7a49`, `8c032c863` |
| D6 | reactor-only trees (build output, test roots, fixture directories) excluded with tree-kind diagnostics; ignored untracked paths read through `IgnoredPathSource` with unreadable diagnostic; guard and controls; owed outside stated | met | `ModuleDiscoveryReactorOnlyTest`, existing discovery tests unchanged | test-first | base `cba9fad1f`, `maven-2026-12-17-123317.log` | `6c77af432`, `8c032c863` |
| D7 | impact closure, file neighbours and verification paths read the tracked listing; incomplete listing indeterminate; root-module ownership fixed; fixtures rebuilt with probe-name facts, tracked listing and controls | met | `ArchitectureQueriesImpactDriftTest`, `ArchitectureQueriesFileNeighboursTest` | test-first | base `cba9fad1f`, `maven-2026-12-17-123420.log` | `81012bd15`, `8c032c863` |
| D8 | parameterised every-query unenrolled refusal; `impactFootprint` per outcome; refused-build-map tests for the three build-map-reading queries; verification asserted by content with controls; drift wording; no `Optional` in `DriftReport`; `NotFound`/`Unattributed` carry `code()` | met | `ArchitectureQueriesOverviewTest`, `ArchitectureQueriesImpactDriftTest`, `ArchitectureQueriesGraphTest` | test-first | base `cba9fad1f`, `maven-2026-12-17-123528.log` | `004358f8e`, `8c032c863` |

Final required gates on code head `18a8790e2`:

- `verify -Ppre-commit`: green, 20,005 tests, 0 failures (`maven-2026-12-18-172611.log`; no rewrite diffs).
- `verify -Pintegration-tests -pl pm-core -am`: green, 21 tests (`maven-2026-12-18-201119.log`).
- `verify -Pintegration-tests -pl pm-runtime -am`: green, 39 tests (`maven-2026-12-18-201329.log`).
- `verify -Pcoverage`: green on pre-main-merge head `b8970c43b`, 19,881 tests (`maven-2026-12-18-152728.log`);
  on `18a8790e2` all 20,000 tests ran and passed, but JaCoCo refuses pm-runtime at branch ratio 0.79824
  (9,357/11,722; 21 branches short of 0.80; `maven-2026-12-18-194517.log`). The drop is from the unrelated PLAN-CL-73
  runtime code merged from `main` (the base branch before the last sync was 0.80024); recorded under Residue.

## 2. Personas and skills

`persona-implementer` for D1–D8 production code, `persona-module-tester` for tests, `persona-documenter` for guides,
ADRs, watch and traceability, `persona-code-reviewer` for both self-review rounds and the review triage. Domain skills
read: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`,
`pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`. Skills added for surface drift:
none.

## 3. Hypotheses

- D1: schema lacked `language_servers`/`enabled`/`kit` and validator held compiled sets — confirmed
  (`domain-descriptor-v1.schema.json:1-167`, `DomainDescriptorValidator.java:100-109`).
- D2: no `core.buildsystem` package or catalogues dir; plugins switch in `ModuleDiscovery` and compiled defaults in
  `DiscoveryTemplates` — confirmed (`ModuleDiscovery.java:98-99,292-297,477-481`; `DiscoveryTemplates.java:40-44`).
- D3: `BuildOutputParser` switched over `BuildSystem`; `DefaultTemplates` unimplemented; `VerifiedJob` had
  `compiled_default` and job schema had no `template_source` — confirmed (`BuildOutputParser.java:168-175`,
  `ModuleDiscovery.java:98-99,292-297,477-481`, `DefaultTemplates.java:26`, `VerifiedJob.java:46-51`).
- D4: validator read optionals and promoted optionals without tying any to a technology; no `ShippedLabelsCheck`
  existed — confirmed (`DomainDescriptorValidator.java:336-337,448-457`).
- D5: enrolment held language-server binding; no `runtime.enrolment`/`runtime.lsp` code proposed an executable from
  PATH — confirmed (`ProjectEnrolment.java:86,97,122,813`).
- D6: `BUILD_OUTPUT_DIRECTORIES` held only build/out/target; no ignored-path seam in discovery — confirmed
  (`ModuleDiscovery.java:105,266-281,667-680`).
- D7: impact, file neighbours and verification paths read `DiscoveredModuleFacts.files()` probe names — confirmed
  (`ArchitectureQueries.java:512-525`, `ImpactClosure.java:60-63,97`, `FileNeighbours.java:191`,
  `ModuleDiscovery.java:490-500,530-572`).
- D8: unenrolled refusal and refused-build-map arms were untested; impact verification was only non-empty;
  `DriftReport` used `Optional`; `QueryResult` codes were self-literals — confirmed
  (`ArchitectureQueriesOverviewTest.java:492-499`, `ArchitectureQueriesImpactDriftTest.java:171,277`,
  `DriftReport.java:96-97,178`, `QueryResult.java:117,140`, `ArchitectureQueriesGraphTest.java:256`).

## 4. Findings

- **Self-review round 1** (`persona-code-reviewer`): missing base-sha evidence, unpersisted `template_source`,
  duplicate template-source enum, native-image scope break, tautological parity tests, root-module path ownership,
  arch-gate NPE, missing named registry refusals, incomplete refusing fixtures, grammar drift and a generic catch.
  Fixed in `8c032c863` (with `805ee949d` grammar/schema pin update and `deedc3ce8` import rewrite).
- **Self-review round 2**: `marshall-plugin` hyphen rejected by the build-system id grammar, and the supplied-registry
  arch-gate check was dropped. Both fixed in `805ee949d`; clean final gate.
- **PR #1040 CodeRabbit reviews** across heads `8cc40b575` (1 architecture major, 2 inline major, 6 nitpicks, 31
  additional), `ce230b06b` (3 major, 15 minor, 2 nitpicks, 1 unverified), `8eb6d9485` (4 inline minors) and
  `eb80e8d1c` (5 inline minors/unverified): fixed the actionable findings in `215688fe6`, `1dd5fbf65`, `7a2d777cb`
  and `df7e34369`, replied to every thread and resolved all; one body finding `coderabbit unclassified unclassified-1`
  was dispositioned: POSIX executable-bit fixture and suite target the POSIX CI runners, the unverified OS-permission
  note is declined. No unresolved thread or body finding left.
- **SonarCloud**: 49 → 4 → 0 open issues on PR #1040 after `d681da742`, `864285888`, `ce230b06b` and `8eb6d9485`;
  final read at `18a8790e2` confirmed 0 open issues and quality gate OK. CI on `18a8790e2` all green including
  SonarCloud.
- **Local build failures**: several transient host-load timeouts (StoreSnapshot, DiagnosticCollectorRedaction,
  BuildLogBounds, AsciidocLinkChecker, LspClient); reruns green or isolated as timed-out single tests. The only
  deterministic local gate failure is the pm-runtime branch-ratio regression from main's CL-73 code (Residue).
- **PR #1047 CodeRabbit review** on `a2278f064`: 9 inline findings plus 14 additional comments about overstated
  guides/registers. Fixed in `5d511cdf7` by aligning the guides with actual limits and adding the PLAN-AR-15 rows to
  `doc/plans/owed-outside.adoc`; all 9 threads replied to and resolved. Final `review-gate` on the merge head:
  unresolved threads 0, body findings 0/0, `merge_allowed: true`. All CI checks green except CodeRabbit rate limit
  (NEUTRAL/skipped after its reviewed head); merge-group run 50381725571 success.

## 5. Reviewers

| Reviewer | Required | Reviewed | Head | History |
|---|---|---|---|---|
| CodeRabbit (PR #1040) | yes (`quota_limited: true`, `review_complete_after_handling: true`) | reviewed | `eb80e8d1c` latest qualifying; earlier `8cc40b575`, `ce230b06b`, `8eb6d9485` | triggered on each head; rate-limited on later heads including `18a8790e2`; every inline thread resolved, body finding `unclassified-1` dispositioned (POSIX executable bit), review-gate `merge_allowed: true` |
| Sourcery (PR #1040) | no | skipped | — | optional; skipped on checks, no gate |
| CodeRabbit (PR #1047) | yes | reviewed | `a2278f064`; findings fixed in `5d511cdf7` | triggered 20:11Z after rate-limit reset; 9 inline + 14 additional handled in `5d511cdf7`; all 9 inline threads replied to and resolved; review-gate 0/0/0, `merge_allowed: true` |
| Sourcery (PR #1047) | no | skipped | — | optional; prior Sourcery records from stacked history, latest check skipped |

Standing review authorization: CodeRabbit review is on record for both PRs, all its findings are handled or
dispositioned, and the merge-head review gates both allowed the merges. No operator waiver was needed beyond the
recorded split and "Fix all 49" decisions.

## 6. Operator questions

1. "PR #1040 cannot obtain required reviewer CodeRabbit (106 files > 100-file free-tier limit, org subscription
   cancelled; optional Sourcery over 150k chars)" — options: Waive CodeRabbit / Split the PR / Stop blocked; selected
   **"Split the PR"** (code PR #1040 + stacked docs PR #1047; later retargeted to `main` after #1040 merged).
2. "Sonar reports 49 open code-smell issues on PR #1040…" — options: Dismiss all 49 / Fix all 49 / Stop blocked;
   selected **"Fix all 49"**.

No other operator question was asked in this session.

## 7. Rule check

- Guard: none on this harness (unenforced); the guard log holds no line for this run. This is not a claim that every
  procedural rule was kept — the two items below are disclosed.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker; no file under `.plan/orchestrator/` was edited.
- Executor-skew: `match` (executor `0.1.2266`, lane `0.1.2266`).
- Mailbox: four reads (three earlier, one after merge), each `mailbox_state: no_mailbox`, `delivery_state:
  never_delivered`, count 0 — not read as empty.
- Commit hygiene: commits use the resolved trailer `Co-Authored-By: plan-marshall <noreply@cuioss.de>`; no dependency
  or plugin added; no PR attribution footer.
- Resumed-session deviations: shell diagnostics (`grep`/`sed`/`find`/`git status`/heredoc Python) were used for
  inspection rather than dedicated file tools, and some git/CI bookkeeping used chained shell commands or loops; one
  PR base retarget used the platform CLI as `ci` has no base-edit subcommand. All repository edits were confined to
  the plan worktrees, temp files to `.plan/temp/`, and prepared `ci` comment slots to the paths the `prepare-*` verbs
  returned. No guard enforcement exists on this harness.
- Owed outside (R24) is stated in the developer guides, ADRs, `doc/plans/catalogue-records.adoc`, the register
  `doc/plans/owed-outside.adoc`, the PR bodies and Residue below.

## 8. Build server

Setup preflight: `disabled` (project not enrolled), so every build resolved `in_process_fallback`; there is no
`daemon_longpoll` and no killed job. Final code head gates: `verify -Ppre-commit` green (`maven-2026-12-18-172611.log`,
20,005 tests; earlier load-timeout failures `maven-2026-12-18-091324.log`, `-111602.log`, `-115243.log`,
`-124652.log`, with green reruns `-131414.log` and `-172611.log`); `verify -Pcoverage` green on `b8970c43b`
(`maven-2026-12-18-152728.log`, 19,881 tests) after a timeout retry (`-151055.log`), and on final `18a8790e2` the
only failure is the pm-runtime branch ratio 0.79824 (`maven-2026-12-18-194517.log`, 20,000 tests passed; retry after
LspClient timeout `-183634.log`); integrations green on `18a8790e2`: pm-core 21 tests (`-201119.log`), pm-runtime
39 tests (`-201329.log`). Targeted reruns and intermediate-head gates are recorded in the progress file.
`plugin_version` is `unknown` as reported by resolve; `runtime_stamp_reason` is absent. The docs PR #1047 ran only
CI configuration checks; the code PR #1040 CI was all green (20 checks, including build, integration-tests and
SonarCloud).

## 9. Residue

1. **Local `verify -Pcoverage` on final merged code head `18a8790e2`** fails only the JaCoCo pm-runtime branch ratio:
   0.79824 (9,357/11,722; 21 branches short of 0.80), all 20,000 tests green. The deficit is inherited from the
   unrelated PLAN-CL-73 runtime code merged from `main` after the last green coverage run on `b8970c43b` (0.80024);
   not repaired here because the code PR was already merged and the remaining PR #1047 is documentation-only. CI on
   `18a8790e2` was green including SonarCloud (0 open issues).
2. **Documented limits / owed outside** (recorded in the guides, `doc/plans/owed-outside.adoc` and PR #1047):
   - `plan-marshall-mcp`: shipped domain records with `domains.index`, assembly `ShippedLabelsCheck` build test and
     fixture projects, native-image registration and `pm-e2e` load of `catalogues/build-systems.json` and
     `catalogues/language-servers.json`, assembly discovery job wiring, assembly `IgnoredPathSource` over
     `git.status` with ignored paths once per crawl rebased for nested project roots, CLI `git status --porcelain
     --ignored`, real-repository ignored-descriptor check, `LanguageServerProposal` wiring and binding verification
     before launch, and delivery of optional skills where technology is detected or introduced by a deliverable.
   - Compile-time closed sets that are maintained beside their validators rather than derived at runtime:
     `BuildSystemRecordValidator.CANONICAL_VERBS`, `BuildSystemRecords.COMPILED_LOG_PARSERS`, and
     `DomainDescriptorValidator.DOMAIN_VERBS`/`EDGE_RESOLVERS`/`ARCH_GATE_ENGINES`/`BUILD_SYSTEMS`; documented as
     limits in the guides/ADR.
   - Machine template provenance (`JobRecord.TemplateSource.MACHINE`) remains in the closed enum but no code path
     produces it; it depends on the deferred PLAN-CL-93 catalogue level merge and runtime wiring.
   - `ModuleDiscovery` compares `IgnoredPathSource` paths in project-root-relative coordinates and does not rebase a
     repository-root source for a nested project root; the guide states the required coordinate system for the
     assembly hand-off.
3. No cleanup owed: both worktrees were removed clean, local and remote refs pruned, and `main` switched/pulled to
   `b91f8c75e`. The mailbox is `no_mailbox` / `never_delivered`.
