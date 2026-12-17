envelope_version=1
sender_type=plan
sender_id=rb-pv-06-github-code-scanning
epic=pm-mcp-core-providers
kind=landing
created=2026-12-17T14:15:17Z

# Landing — PLAN-PV-06 github-code-scanning

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-06-github-code-scanning
epic=pm-mcp-core-providers
pr=#1024
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

The PR #1024 is merged at merge commit `75003f9386f5204abbb3577fdc0d5cc0b9ad7349`. The branch worktree and its local/remote branch after merge were removed cleanly (`cleanup_owed=false`); no base worktree remains. The report below follows the landing contract; the authoritative fail-first and mutation evidence is the **Test evidence** section of the PR body (branch deleted after merge).

## 1. Deliverables

- **D1 — configuration key `integrations.github-code-scanning`:** **met**. Tests: `EffectiveConfigKeysTest.shouldFindCodeScanningIntegrationKeys`, `EffectiveConfigKeysSchemaParityTest.shouldReadTheCodeScanningIntegrationBlock`, `ProjectConfigurationSchemaParityTest` acceptance/refusal cases + `countsToolNameLimitInCodePoints`. `order: test-first`; failing run `5e1cef34` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-16-202501.log`; passing commit `cb602bb71` (reader hardening later `915e1d45`, final code-point fix `ca48ff9d0`). See PR body **Test evidence**.
- **D2 — code scanning reads:** **met**. Tests: `GitHubClientTest.CodeScanningReads` (`readsAlerts`, `readsInstances`, `readsAnalyses`, `refusesMissingRequiredMember`, `distinguishesNotEnabledFromEmpty`, `noAnalysisFoundIsEmptyCompleteList`, `refusesInvalidArguments`, `refusesMalformedPagesAndEntries`, `reportsPageCapIncomplete`, `filtersConfiguredToolsBeforeValidatingAlertMembers`), `GitHubOperationTest` permission checks. `order: test-first`; failing run `5e1cef34` log `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-github/maven-2026-12-16-203446.log`; passing commit `198704cc8`; later filter fix `c1e0e1aa1`. See PR body **Test evidence**.
- **D3 — adapter `analysis.status` and `analysis.issues`:** **met**. Tests: `GitHubCodeScanningProviderTest.Status` and `.Issues`, including the `PM-WATCH-PHASE-120` guard (tool B older commit => undecidable, matched passed/control, no duplicate, base-branch exclusion, unconfigured tool ignored, plus incomplete read and unconfigured null-rule-id cases); `CodeScanningAlertTest`. `order: test-first`; failing run `5e1cef34` log `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-github/maven-2026-12-16-204120.log`; passing commit `3ddae2b4c`; incomplete-analysis-read fix `ca48ff9d0`; filter fix `c1e0e1aa1`. See PR body **Test evidence**.
- **D4 — alert dismissal responder:** **met**. Tests: `GitHubCodeScanningProviderTest.Dismissals` (`claimRefutedDismissesTheAlert`, each SUPPRESS reason sends stated dismissal or none, base-branch alert refused, FIX/ACCEPT transmit nothing, refused outcome, invalid address, failed/incomplete instances read, respond/key delegation); `GitHubOperationTest` `security_events: write` exact permission. `order: test-first`; failing run `5e1cef34` log `.plan/local/plans/NO_PLAN/build-results/pm-providers/pm-provider-github/maven-2026-12-16-204954.log`; passing commit `de896c7aa`. See PR body **Test evidence**.

Per-head test runs (all against pushed heads): `module-tests` (`package`) green at `c1e0e1aa1` (19217 tests), `e894f3073` (19325), `d9c70219f` (19392); `test-compile` green at `c1e0e1aa1`, `e894f3073`, `d9c70219f`, `01b37af8c`; `quality-gate` (`verify`) green at `d59e3911b` (19215), `c1e0e1aa1` (19217), `e894f3073` (19325), `6fbb8dad5` (19369), `01b37af8c` (19392); `verify -Ppre-commit` green at `c96d0812` (19065), `d59e3911b` (19215), `c1e0e1aa1` (19217), `e894f3073` (19325), `d742f9367` (19369), `d9c70219f` (19392); `verify -Pcoverage` green at `c96d0812`, `d59e3911b`, `c1e0e1aa1`, `e894f3073`; `verify -Pintegration-tests -pl pm-core -am` green at `c96d0812`, `d59e3911b`, `c1e0e1aa1`, `e894f3073`, `d9c70219f` (22 tests each). At `d9c70219f` `verify -Pcoverage` failed in untouched `pm-runtime` (branch ratio 0.79 < 0.80; `git diff --stat origin/main HEAD -- pm-runtime` is empty, inherited from origin/main). At `6fbb8dad5` one local `quality-gate` attempt hit an environment-load 120s timeout in `DiagnosticCollectorRedactionTest.hostileUrlFloodThroughTheStoredSeam`; standalone and rerun passed. The merge head `01b37af8c` had `quality-gate` verify green (19392 tests, `maven-2026-12-17-134016.log`), test-compile green, CI green (20 checks), Sonar 0/OK, and review-gate `all_handled`.

## 2. Personas and skills

All four deliverables applied `persona-implementer` (implementer); self-review and review triage applied the `persona-code-reviewer` lenses. Skills read at setup: `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http`, `cui-http-testing`, `ref-asciidoc`. Declared per deliverable: D1 `pm-dev-java:java-core`, `java-null-safety`, `junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`; D2 `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http`, `cui-http-testing`; D3 `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http-testing`; D4 `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http`, `cui-http-testing`. No skill was added for surface drift.

## 3. Hypotheses

- Code scanning reads require `security_events: read` and dismissal `security_events: write` — confirmed: `GitHubOperation.java:86` (`CODE_SCANNING_READ`, `security_events: read`) and `GitHubOperation.java:91` (`CODE_SCANNING_DISMISS`, `security_events: write`); permission lists corrected in `doc/specification/credentials-and-enrolment/01-provider-credentials.adoc`.
- Base-branch exclusion is decided by the alert's first instance — implemented and fixture-backed (hand-authored assumption recorded in ADR provider-github/005; no live capture): `GitHubCodeScanningProvider.java:454-455`, `GitHubClient.java:1447`.
- Analyses are read per tool of a commit reference and carry the commit plus error marker — implemented and fixture-backed: `GitHubClient.java:1501`, `GitHubCodeScanningProvider.java:165-178`.
- Rule id carrier is the finding's `ruleId` member (`<tool>/<rule>`), alert number remains `providerRef.issueKey` — confirmed: `Finding.java:104`; `GitHubCodeScanningProvider.java:342-344`.
- Configured tool filter must run before alert member validation — confirmed during review: `GitHubClient.java:1366,1389-1413`; fixed in `c1e0e1aa1`; test `GitHubClientTest.filtersConfiguredToolsBeforeValidatingAlertMembers` and `GitHubCodeScanningProviderTest.unconfiguredAlertWithNullRuleIdIsIgnored`.
- Alert read is not commit-bound and dismissal PATCH is unconditional — accepted residual limitations (PR ref can move; check-to-write window); documented in ADR provider-github/005 and 007 and the PR reply.

## 4. Findings

- Self-review rounds 1–3: round 1 findings fixed in `915e1d45` (closed reader refuses invalid tools), `136e8c2f3` (bounded `analysis_ref`, corrected fixture/external-text wording), `7b5ed792c` (recorded permission/outcome assumptions); round 2 no new code defect; round 3 clear. Self-review artifact budget: `GitHubCodeScanningProviderTest` 1080+ lines reported per R20; no pre-existing assertion removed or relaxed.
- CodeRabbit review on `c96d0812`: 7 inline threads plus review-body architecture findings. Fixed in `ca48ff9d0`/`14fc06965`/`4f17ce52a`: Unicode code-point tool bound, ADR 007 transmit/respond wording, incomplete analysis read => undecidable, Sonar S1845/S2637/S3776/S1199/S5778/S2326 and duplicated literals; test instance routes derived from fixture, configured tools shared. Declined with stated reasons and resolved: schema-derived effective key table (ADR core-config/004), commit-bound alert read (D2/D3 specified surface/permission), first-instance base-branch rule (D3/D4/ADR 005). All threads replied and resolved.
- CodeRabbit review on `d59e3911b`: 2 inline threads — shared `CONFIGURED_TOOLS` in test helper (minor) and filter configured tools before validating alert members (major, null `rule.id` on unconfigured tool); both fixed in `c1e0e1aa1`, replied and resolved; `review-gate` reported 0 body findings and 0 unresolved threads.
- Sonar open issues: 22 reported on the PR (S5778, S1192, S1845, S3776, S2637, S2326) all fixed in `ca48ff9d0`, `14fc06965`, `4f17ce52a`, `c1e0e1aa1`; final read on `01b37af8c`: `count_status: confirmed`, `open_issue_count: 0`; quality gate OK (reliability 1, security 1, maintainability 1, coverage 95.3, duplication 0.0, hotspots 100). No operator dismissal was needed.
- CI: transient `build / quarkus-alignment` failure on `6fbb8dad5` was Maven Central HTTP 429 fetching `quarkus-bom`; rerun of run 50045828881 succeeded. All other CI runs at pushed heads green.
- Base moves merged cleanly at `d59e3911b`? (main merges: `c96d0812`, `d59e3911b` includes aaedaf474, `da071af36`, `e894f3073`, `d742f9367`, `d9c70219f`, `01b37af8c`), with `ConfigFileKindPinTest` pin conflicts resolved each time (`f3df4407`, `4c5f5660`, `d6669aee`, `f322448e`, `b42fab0d`); pre-commit rewrites on non-plan files committed separately at `14fc06965`, `1ff50fb7c` and the review fix commits.

## 5. Reviewers

- **Required: `coderabbit` (CodeRabbit):** reviewed the PR heads (`c96d0812`, `d59e3911b`, later heads skipped with `review_complete_after_handling` and qualifying review on record); all inline threads answered and resolved; review-gate at merge head `01b37af8c`: `merge_allowed: true`, `reason: all_handled`, `unresolved_review_threads=0`, `review_body_findings_total=0`, `review_body_findings_handled=0`. No quota refusal and no operator question.
- **Optional: `sourcery` (Sourcery):** refused/skipped (PR diff exceeds 150,000-character review limit); optional, not required for merge gate; no trigger beyond setup.

## 6. Operator questions

None asked — no `question` tool call occurred during this run (no operator selection or dismissal was needed).

## 7. Rule check

guard: none on this harness (unenforced). Spec read: `spec_source=ledger_worktree`, `spec_differ` absent. `executor-skew`: `match` (executor 0.1.2266, lane 0.1.2266). Standing rules revision: s4 (2026-12-14), rules R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R13, R18, R19, R20, R24 read and applied. Build routing: all local builds used default `auto` with the project `build_server: disabled`, so every build reported `mechanism=in_process_fallback`, `resolved=in_process`, `reason=disabled`; no daemon-poll build and no degraded/launch-fault retry. Rule exceptions: the branch's full `verify -Ppre-commit`/`verify` exceed the 1,500s host figure, so per-plan instructions were followed with `--timeout` overrides (up to 3600s); one server restart occurred while a background `verify -Ppre-commit` at `e894f3073` was running; it was resumed and completed green; no subagent was killed or re-dispatched. No guard log line is claimed on a guard:none harness.

## 8. Build server

Setup preflight: `disabled` (project not registered). Per-mechanism builds: `daemon_longpoll`: 0; `in_process_fallback`: all builds (the 36 recorded at the first checkpoint plus all later gate/test runs; every one `auto`/`resolved=in_process`/`reason=disabled`), including two explicit timeout retries (`verify -Ppre-commit` at `d742f9367` after the 2400s timeout; `quality-gate` at `6fbb8dad5` after the environment-load `DiagnosticCollectorRedactionTest` timeout) and the base-coverage failure at `d9c70219f` (`pm-runtime` unchanged from origin/main). No `killed` job was left unreported; no `runtime_stamp_reason` was returned (`plugin_version` is `unknown` from resolve).

## 9. Residue

- Accepted residual limitations documented in ADRs/PR: alert-list read is tied to the mutable pull-request ref (PR advance can move evidence), first-instance ordering is a recorded assumption (no live capture), and dismissal PATCH has a check-to-write window (re-read at dismissal, fail-closed, `transmit` exposes `Dismissal`; assembly must call `transmit`).
- Outside this repository (owed outside): registry registration/wiring of `github-code-scanning` and tool configuration in `plan-marshall/plan-marshall-mcp`, and execution of the `gh api` vectors in PLAN-PV-08 deliverable 5.
- Base-inherited local coverage failure at `d9c70219f`: `pm-runtime` branch coverage 0.79 < 0.80; `pm-runtime` is identical to `origin/main` (`git diff --stat origin/main HEAD -- pm-runtime` empty), so not this plan's code. CI and Sonar gates are green on the merge head.
- `Sourcery review` optional refused due PR size; `plugin_version` and `total_tokens` unresolved (`unknown`).
