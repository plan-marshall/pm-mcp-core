envelope_version=1
sender_type=plan
sender_id=rb-pv-17-forgejo-corrections
epic=pm-mcp-core-providers
kind=landing
created=2026-12-19T03:26:15Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-17-forgejo-corrections
epic=pm-mcp-core-providers
pr=#1089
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

Standing rules: s5 (2026-12-17), read in full at setup; applying R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R24 (and R01/R24 obligations noted below). PR #1089 merged to `main` in merge commit `a925cba6691a2f3334ef27f0d40879ce27b6c4c7`; landing message written.

## 1. Deliverables

All four deliverables are met as written; a later reader checks the order and failing-run identifiers in the PR body's **Test evidence** section (the branch is deleted after merge).

- **D1 (commit `b6d069db2`) — done.** Done-when (1): **met**, order `test-first`; tests `ForgejoCiProviderTest.createReadsOnlyOpenPullRequests`, `ForgejoCiProviderTest.findReadsEveryState`, `ForgejoOperationsTest.createPullRequest`; failing runs at `0e6f367e8` (`maven-2026-12-18-231119.log`) and at detached base `4eab77126` (`maven-2026-12-18-232805.log`); passed at `b6d069db2`. `ForgejoClient.pullRequests(String state)` is the one paging loop; `create` sends `state=open`, `find` `state=all`; >2,500 open still ends `FAILED` (Javadoc, guide, ADR `provider-forgejo/005`).
- **D2 (commit `3ace7dddf`) — done.** Done-when (2): **met**, order `test-first`; tests `ForgejoOperationsTest.merge409ConflictText`, `merge409RereadShowsMovedHead`, `merge409RereadShowsUnchangedHead`, `merge409RereadFails` (plus existing `mergeHeadMoved`); failing run at `0e6f367e8` (`maven-2026-12-18-231241.log`); passed at `3ace7dddf`. Forgejo `409` takes moved-head text/table first (new `409` conflict row), then one follow-up head read (`head_moved`/`conflict`/`unknown`), never status alone; `MergeAnswer` and `PullRequestRow` carry `@Builder`; ADR `provider-forgejo/003`, ADR `provider-ci/017`, guides amended.
- **D3 (commit `2750020bf`, plus docs/comment refinements `28ca9b662`, `9f850f4bd`) — done.** Done-when (0): **met**, order `mutation-after`; `GitLabHostProbeTest.detectsStockGitLab401ByMetaHeader` and `readsStockGitLab401WithoutMetaAsAnotherProvider`; failing mutation runs at `571b23ff0` (`maven-2026-12-18-233436.log`, `-233506.log`). Done-when (3): **met**, order `mutation-after`; production-factory tests `GitHubHostProbeTest.productionFactorySendsNoCredential`, `productionFactoryFollowsNoCrossHostRedirect`; `GitLabHostProbeTest.productionFactorySendsNoCredential`, `productionFactoryFollowsNoCrossHostRedirect`; `ForgejoHostProbeTest.productionFactorySendsNoCredential`, `productionFactoryFollowsNoCrossOriginRedirect`, `readsA401WithTheHeaderAndTheSwaggerUrlTogether`; failing runs from named mutations at `571b23ff0`: M3-cred (`-232959`, `-233033`, `-233108`), M3-redirect (`-233205`, `-233312`, `-233347`), M3-meta-absent (`-233436`), M3-forgejo-sig-false (`-233534`). `HostProbeResult` and its test arm/guide row deleted, Traceability links removed; Forgejo version match documented shape-only in Javadoc/ADR `provider-forgejo/002`/`provider-ci/024`/guides; two-`Detected` rule untouched; trust assumption in ADR `provider-ci/024` and `provider-ci.adoc`; `verify -Ppre-commit` green (20265 tests, `maven-2026-12-18-233643.log`); `verify -Pcoverage` tests 20260 passed with coverage checks met for every touched module (`pm-provider-http`, `pm-provider-ci`, `pm-provider-github`, `pm-provider-gitlab`, `pm-provider-forgejo` SUCCESS), untouched `pm-runtime` 0.79 branch < 0.80 in this environment (`maven-2026-12-19-010340.log`).
- **D4 (commit `571b23ff0`) — done.** Done-when (4): **met**, enqueue tests order `test-first` (failing at `0e6f367e8` `maven-2026-12-18-231440.log`, base `4eab77126` `maven-2026-12-18-232515.log`), merge regression test order `mutation-after` (`maven-2026-12-18-233619.log`); tests `GitLabCiProviderTest.enqueue409FollowUpMovedHead`, `enqueue409FollowUpUnchangedHead`, `enqueue409FollowUpFails`, `merge409StaysHeadMoved`; M4-status-only `maven-2026-12-18-233557.log`; passed at `571b23ff0`; ADR `provider-ci/017` and `provider-gitlab.adoc` updated; watch L3-17 stays armed.
- **Per-head test runs:** local `verify` green at `e57ada8d9` (20406 tests, `maven-2026-12-19-022456.log`) and at `6ead4c3ef` (20489 tests, `maven-2026-12-19-024105.log`); CI green at `2c23d7933`, `9f850f4bd` and `6ead4c3ef` (final merge head); merge-queue merge-group run 50436481942 success.

## 2. Personas and skills

- Personas applied: `persona-implementer` for all four deliverables; `persona-code-reviewer` for three self-review rounds; `persona-module-tester`/`persona-security-expert` judgement applied within implementer steps (HTTP tests and request shapes).
- Declared skills loaded before work: D1/D2/D3 `pm-dev-java:java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `pm-dev-java-cui:cui-http`, `cui-http-testing`, `cui-testing`; D4 adds `pm-documents:ref-asciidoc` (loaded for the ADR/guide edits). `skills added: none`; reason: undeclared surface files (`MergeRefusal.java` row/Javadoc, `MergeRefusalTest.java`, `ForgejoOperationsTest.java`, ADR `provider-forgejo/002`, `GitLabClient` Javadoc, `Traceability.adoc`) are in modules/packages covered by the declared Java/aspect skills.

## 3. Hypotheses

- D1 `state=open` list read: Gitea API docs overview (docs.gitea.com/api/1.22.6) describe a repository pull-request list with filtering; no recorded response in repository — implemented per the Gitea API family and not refuted (test primes `state=open`).
- D2 Forgejo/Gitea `409` for conflict: live-behaviour lead, no recorded response; `unverifiable` here; code does not depend on it (conflict text row is an assumption in ADR `provider-forgejo/003`).
- D3 `X-Gitlab-Meta` on every GitLab instance: one recorded instance (gitlab.com 2026-12-18) only; second instance not reachable (salsa.debian.org behind browser check; invent.kde.org/gitlab.gnome.org unreachable); rule implemented on recorded instance with negative control and recorded as one instance in ADR `provider-ci/024`.
- D3 Forgejo shape-only match: confirmed by code and marker-free Gitea test; no name check in `versionDocument`.
- D4 GitLab merge-train add `409` cause: docs.gitlab.com/api/merge_trains documents the `sha` parameter ("must match HEAD of source branch, otherwise the merge fails") but names no 409 status cause; no recorded answer; remains unverifiable and watch L3-17 stays armed.

## 4. Findings

- **Self-review round 1:** fixed `ForgejoOperationsTest.pullBody` fixture double-brace; tightened stale docs/Javadoc/comment in `MergeRefusal`, `provider-forgejo/002`, `provider-forgejo/003`, `provider-ci/017`, `provider-ci.adoc`, `GitLabCiProviderTest` (`b69fe6fe1`).
- **Self-review round 2:** fixed remaining stale comments/Javadoc and Traceability 409 wording (`28ca9b662`). **Round 3:** nothing open (`self-review: clear`).
- **SonarCloud:** `java:S3776` CRITICAL cognitive complexity on `ForgejoCiProvider.refusalOutcome` fixed by splitting into `refusalOfHead`/`refusalOfState`/`reread` (`2c23d7933`); re-read confirmed 0 open issues and gate `OK` (`new_coverage` 96.3%).
- **CodeRabbit review (head `2c23d7933`):** inline `IP literal` wording fixed in `9f850f4bd` (docs now say DNS-shaped name or IPv4 literal and note same-origin redirect hop); additional body findings (GitHub `409` row-less exception, docs `one read vs one request`, test status derivation) addressed/answered in PR comment 7858996995 with `9f850f4bd` fixes for docs; architecture findings (failed follow-up read -> `unknown`, Forgejo same-head `409` -> `conflict`, open-only create lookup race) dispositioned by reason in the same PR comment (intended by spec deliverables 1(b), 2(b), 4(b); workflow routing/forge-side uniqueness out of scope or pre-existing). Thread `PRRT_kwDOVBd2NM7GZ1FY` replied and resolved.
- **CI:** `quarkus-alignment` failed once on `6ead4c3ef` with `HTTP 429 Too Many Requests` fetching `quarkus-bom-3.40.1.pom` from Maven Central; rerun of run 50433085301 passed; all other checks green.

## 5. Reviewers

- **coderabbit (required, quota-limited, review_complete_after_handling):** reviewed head `2c23d7933` (formal review `COMMENTED` plus marker-bearing summary `coveredCommitId=2c23d7933`, `kind=reviewed`); reviewed, trigger comment 7858436374 at 01:32 then re-trigger 7858753715 after Sonar fix. Every finding handled as section 4; qualifying review on record makes it the review at later heads `9f850f4bd` and `e57ada8d9`/`6ead4c3ef` (doc/main merges only), no re-trigger posted after the exemption. `review-gate` on final head: `merge_allowed: true`, unresolved threads 0, body findings 0/0.
- **sourcery (optional, quota-limited):** refused on quota ("used all 10,000 free open source reviewed lines this month"), skipped; triggered at 01:32:43 and again after later pushes; no review. Optional, does not gate.

## 6. Operator questions

None asked — no `question` tool call was needed. No free-text operator messages.

## 7. Rule check

- Guard: `guard: none on this harness (unenforced)`; `{guard_log}` not consulted because no guard is enforced; this count is the run's own accounting (section 8 lane rule).
- Spec read: `resolve` read `spec_source: ledger_worktree`; no `spec_differ` marker. `executor-skew`: `match` (executor 0.1.2266, lane 0.1.2266), recorded.
- Shell/file operations: `rm` of deleted `HostProbeResult.java`; `cp` of the plan's committed test files into the detached base worktree (sanctioned base-evidence recipe); `rm` of the base evidence owner marker; base test files restored to tracked state with file tools. All other edits used file tools.
- Builds: every build through `plan-marshall:build-maven:maven` via the executor; all routed `in_process_fallback` (build server disabled/not enrolled); no direct `gh`/`glab`/`mvnw`/`ruff`/`pytest` calls; no `python3 -c`, no system temp writes. Pre-commit quality gate rewrote only an import in `ForgejoCiProviderTest` (staged and committed), reviewed diff.
- Git: no `main` push; no `stash`/`restore`/`checkout --`/`rebase`/forced push/`git branch -D`; merge commits carry the resolved trailer; worktree removed with plain `git worktree remove` after clean status; prune and switch-and-pull run through the executor.

## 8. Build server

- Setup preflight: `disabled` (project not registered — build server disabled, no daemon probe). Resolved `build_server: disabled`; no `build_server_reason`.
- Per-mechanism build count: `daemon_longpoll: 0`, `in_process_fallback: 23` (including the first selector miss, red/green test runs, base-tree runs, mutation runs, pre-commit, coverage, and three verify runs). No `degraded` results, no launch-fault retries, no `killed` jobs. Fallbacks: none beyond the default mechanism (`in_process_fallback` with reason `disabled`).
- `runtime_stamp_reason` absent; `plugin_version` is `unknown` (resolve returned unknown), `executor_version` 0.1.2266, model `deepseek-v4.1-flash/high`, effort `high`.

## 9. Residue

- Local `verify -Pcoverage` in this macOS environment reports untouched `pm-runtime` branch coverage 0.79 (< 0.80) while all touched provider modules meet their 80% checks and all 20260 tests pass; `verify -Ppre-commit` and `verify` are green locally on the final head and CI is green.
- `pm-provider-forgejo:005`/`provider-ci:024` assumptions remain owed outside (`plan-marshall-mcp` recordings listed in PR body under Owed outside). Watch L3-17 (`squash=false` on fixed `squash_option`) stays armed. Optional Sourcery remains refused on monthly quota.
- Undeclared surface deltas (R19 observation): `MergeRefusal.java`, `MergeRefusalTest.java`, `ForgejoOperationsTest.java`, ADR `provider-forgejo/002`, `GitLabClient.java` Javadoc, and in-place `doc/Traceability.adoc` edit.
