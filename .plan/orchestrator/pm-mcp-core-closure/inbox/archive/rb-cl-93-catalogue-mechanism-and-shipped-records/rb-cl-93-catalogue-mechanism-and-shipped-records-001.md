envelope_version=1
sender_type=plan
sender_id=rb-cl-93-catalogue-mechanism-and-shipped-records
epic=pm-mcp-core-closure
kind=landing
created=2026-12-16T10:19:39Z
revision=1
amended=2026-12-16T12:14:30Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-93-catalogue-mechanism-and-shipped-records
epic=pm-mcp-core-closure
pr=#991
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-CL-93 landing — merged (PR #991, merge 42444d1079276d14f4a52501db272989e1f713e5)

Standing rules: s2, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20.

## Deliverables

- D1: met — `UpdateCatalogueLoaderTest`, `CatalogueNativeImageTest`, docs/ADRs/plan/traceability/watch/owed-outside. Order `test-first`; failing at base `c49620c4c`, run `maven-2026-12-16-091426.log` (test compile, package absent); commits `fe6abcc7d`, `1ed43c059`, `ceb965f47`, `99b3176ce`, `9ef7f2fdb`, `54dba9b78`, `a9b8c5793`.
- D2: met — `ReviewBotCatalogueTest`, `RemovedSchemaMembersTest`, `ConfigFileKindPinTest`. Order `test-first`; failing at base `c49620c4c`, runs `maven-2026-12-16-091426.log` and `maven-2026-12-16-091916.log`; commits `1ed43c059`, `ceb965f47`, `16e1f41ca`, `99b3176ce`, `9ef7f2fdb`, `a9b8c5793`.
- D3: met — `ProviderCatalogueTest`, `ProviderListsParityTest`, codec/schema tests. Order `test-first`; failing at base `c49620c4c`, run `maven-2026-12-16-091519.log`; commits `15d34bf5e`, `ceb965f47`, `16e1f41ca`, `99b3176ce`, `9ef7f2fdb`, `b901ecfe0`, `54dba9b78`, `27254ac10`, `05c4514dd`.
- D4: met — `ShippedProfilesTest` (index, unindexed omitted, missing resource refused, JAR without directory entry). Order `test-first`; failing at base `c49620c4c`, run `maven-2026-12-16-091426.log`; commit `110027e48`.
- D5: met — `UpstreamMcpRemovalTest`, `CompiledDefaultsTest`, `EffectiveConfigurationResolverTest`, `ConfigFileReaderTest`, `RemovedSchemaMembersTest`. Order `test-first`; failing at base `c49620c4c`, run `maven-2026-12-16-091916.log`; commits `1ed43c059`, `ceb965f47`, `99b3176ce`, `9ef7f2fdb`.

All evidence lines are also in PR #991's Test evidence section (the order survives a squash merge). Per-head targeted test runs on the final content: `ConfigFileKindPinTest` at `a9b8c5793` (`maven-2026-12-16-105815.log`), `MachineConfigurationCodecTest`/`MachineConfigurationStoreTest`/`ProviderCatalogueTest` 49 tests at `27254ac10` (`maven-2026-12-16-111152.log`), `ProviderCatalogueTest` 18 tests at `05c4514dd` (`maven-2026-12-16-113601.log`), `ReviewBotCatalogueTest` 8 tests at `18cba6ae1` (`maven-2026-12-16-114619.log`); CI Maven Build (verify) and Integration Tests passed on `18cba6ae1`.

## Personas and skills

Persona: implementer; skills loaded as standards: `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `java-security`, `javadoc`, `junit-core`; `pm-dev-java-cui:cui-testing`; `pm-documents:ref-asciidoc`. No surface drift added.

## Hypotheses

- HMAC sidecar reuses `core.profile`/`EnrolmentSidecar` — confirmed (`CatalogueLoader.validSidecar`).
- `pm-api` `SNAPSHOT` carries `META-INF/pm-api/profiles.index` — confirmed by `ShippedProfilesTest`.
- Schema bounds tied to `ReviewBotWindows.MAX_ATTEMPT_CEILING` (12) and `MAX_RATE_INTERVAL_SECONDS` (86400) — confirmed in `ReviewBotCatalogue.validateBounds`.
- Native-image resource metadata form `resource-config.json` — confirmed by both module catalogue native-image tests.
- Provider readers touching codec/defaults/states — confirmed and updated.

## Findings

- Self-review sub-agent was not dispatched (token/time budget exhausted); self-review state is reported as `budget-exhausted`.
- CI run 1: Sonar had 59 new-code issues (S6213, S1192, S3776, etc.); fixed in commit `ceb965f47`, then 0 open issues; quality gate failed on coverage 78.8%; added validator branch tests in `16e1f41ca`, CI run 3 passed with Sonar gate OK and 85.1% coverage.
- First CodeRabbit review on `110027e48` raised 21 inline threads; handled in commits `ceb965f47`, `99b3176ce`, `9ef7f2fdb`, `b901ecfe0` (watch anchors, owed-outside pipes, native-image assertions, `projectId` validation, release-level guard, bounded reads, sidecar-before-parse, REPLACE switch inheritance, `ci_provider` pattern validation, provenance wildcard exclusion, `validated_on_prs` minimum, `config_verdicts` item validation, schema footer description, `Locale.ROOT` fixtures, provider defaults and keyed audit wiring). Two threads were answered with stated reasons: validator metadata derives from the schema only at test time by the domain contract; the local-config integrations membership check is recorded as owed outside in `doc/plans/owed-outside.adoc`.
- Later CodeRabbit threads handled: sidecar TOCTOU and malformed-provider-record parameterization (`54dba9b78`), preservation baseline derived from the shipped catalogue (`05c4514dd`), `footer_patterns` description states removal is not implemented yet (`a9b8c5793`), audit sink null-checks for Sonar S2583 (`27254ac10`, `18cba6ae1`). All threads were replied to and resolved; final `review-gate` on `18cba6ae1` reported `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `merge_allowed: true`.
- Later Sonar S2583 findings: six in `MachineConfigurationCodec`/`MachineConfigurationStore` fixed in `27254ac10`; one in `ReviewBotCatalogue` fixed in `18cba6ae1`; final read at `18cba6ae1` confirmed 0 open new-code issues and gate OK (81.2% coverage).

## Reviewers

- `coderabbit` (required, quota_limited, review_complete_after_handling): reviewed `110027e48`, later `27254ac10` with summary marker `kind=reviewed`; re-triggered after pushes; trigger at `10:58Z` and `11:28Z` produced the review covering `27254ac10`; the trigger on `18cba6ae1` hit the account rate limit at `11:47Z` and was recorded; the `review_complete_after_handling` review-gate exemption covered the head once all findings were handled.
- `sourcery` (optional): refused — pull request exceeds the 150,000 diff-character limit.

## Operator questions

None asked. Free-text operator messages: "land it / finalize" (after the review findings were handled).

## Rule check

- `executor-skew`: match (executor 0.1.2266, lane 0.1.2266); resolve re-run at landing reported `executor_version: 0.1.2268`.
- `spec_source`: ledger_worktree, no `spec_differ`.
- Guard: none on this harness (unenforced); no guard log lines for the run.
- Shell file operations: earlier session used `cp`/`rm`/`mkdir` for base-evidence test copies and cleanup instead of file tools; this session used `find`, `ls`, `grep` for read-only inspection instead of dedicated tools.
- Routed builds: every build resolved `in_process_fallback` (build server down/unreachable); 0 `daemon_longpoll`; no killed jobs or retries.
- Model/effort: no switch recorded.

## Build server

Setup preflight `down` (reason `unreachable`). Every build in the run used `in_process_fallback`; 0 `daemon_longpoll`; no degraded or retry fallbacks; no killed jobs.

## Residue

- PR #991 merged through the merge queue at `42444d1079276d14f4a52501db272989e1f713e5` (merge_group run `49791824743` success). Worktree was clean and removed; local and remote branch refs pruned; main switched and pulled to the merge commit.
- CodeRabbit's summary body carried architecture observations (disabled provider blocking machine-config reads, provider-ID verification binding, rollback compatibility of codec, keyed vs keyless store paths) that were not raised as inline threads; `review-gate` counted 0 review-body findings.
- Owed outside remains recorded in `doc/plans/owed-outside.adoc` for wiring `ProviderCatalogue.checkIntegrations` into the local-config read path; `footer_patterns` removal remains owed to `plan-marshall-mcp` as stated in the review-bot schema.
