envelope_version=1
sender_type=plan
sender_id=rb-cl-93-catalogue-mechanism-and-shipped-records
epic=pm-mcp-core-closure
kind=landing
created=2026-12-16T10:19:39Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-93-catalogue-mechanism-and-shipped-records
epic=pm-mcp-core-closure
pr=#991
merge_state=open
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:open
unresolved_review_threads=21
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-CL-93 landing — stopped before merge (PR #991 open)

Standing rules: s2, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20.

## Deliverables

- D1: met — `UpdateCatalogueLoaderTest`, `CatalogueNativeImageTest`, docs/ADRs/plan/traceability/watch/owed-outside. Order `test-first`; failing at base `c49620c4c`, run `maven-2026-12-16-091426.log` (test compile, package absent); commits `fe6abcc7d`, `1ed43c059`, `ceb965f47`, `99b3176ce`.
- D2: met — `ReviewBotCatalogueTest`, `RemovedSchemaMembersTest`, `ConfigFileKindPinTest`. Order `test-first`; failing at base `c49620c4c`, runs `maven-2026-12-16-091426.log` and `maven-2026-12-16-091916.log`; commits `1ed43c059`, `ceb965f47`, `16e1f41ca`, `99b3176ce`.
- D3: met — `ProviderCatalogueTest`, `ProviderListsParityTest`, codec/schema tests. Order `test-first`; failing at base `c49620c4c`, run `maven-2026-12-16-091519.log`; commits `15d34bf5e`, `ceb965f47`, `16e1f41ca`, `99b3176ce`.
- D4: met — `ShippedProfilesTest` (index, unindexed omitted, missing resource refused, JAR without directory entry). Order `test-first`; failing at base `c49620c4c`, run `maven-2026-12-16-091426.log`; commit `110027e48`.
- D5: met — `UpstreamMcpRemovalTest`, `CompiledDefaultsTest`, `EffectiveConfigurationResolverTest`, `ConfigFileReaderTest`, `RemovedSchemaMembersTest`. Order `test-first`; failing at base `c49620c4c`, run `maven-2026-12-16-091916.log`; commit `1ed43c059`.

All evidence lines are also in PR #991's Test evidence section (the order survives a squash merge).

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
- CodeRabbit review on `110027e48`: 21 unresolved inline threads; fixes applied for watch anchors, owed-outside pipes, native-image assertion, projectId validation, release-level guard, bounded reads, sidecar-before-parse, REPLACE switch inheritance, ci_provider pattern validation, provenance wildcard exclusion, validated_on_prs minimum, config_verdicts item validation, schema footer description, Locale.ROOT fixtures (commit `99b3176ce`). Remaining threads are not replied/resolved; `review-gate` on the previous head reports `unresolved_review_threads: 21`, `merge_allowed: false`.

## Reviewers

- `coderabbit` (required, quota_limited, review_complete_after_handling): reviewed `110027e48` with marker `kind=reviewed`; later trigger hit rate limit. Findings noted above; threads open.
- `sourcery` (optional): refused — pull request exceeds 150,000 diff-character limit.

## Operator questions

None asked.

## Rule check

- `executor-skew`: match (executor 0.1.2266, lane 0.1.2266).
- `spec_source`: ledger_worktree, no `spec_differ`.
- Build server: preflight `down` (unreachable); all builds `in_process_fallback`; no retries needed.
- Shell/file operations: used `cp`/`rm`/`mkdir` for base-evidence test copies and cleanup instead of file tools — recorded as rule deviations.
- `self-review` not run before PR; review threads unresolved; merge not performed.

## Residue

- 21 CodeRabbit threads unresolved and not replied on PR #991; required reviewer review is on `110027e48` while head is `99b3176ce` (the done-exemption covers the review but the threads must be handled).
- Final head `99b3176ce` CI/Sonar not awaited at stop; Sonar read on `99b3176ce` returned `undecidable` (`stale_analysis`), quality gate status OK for the previous analysis.
- `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` not run locally; CI build and integration-tests workflows passed on `16e1f41ca`.
