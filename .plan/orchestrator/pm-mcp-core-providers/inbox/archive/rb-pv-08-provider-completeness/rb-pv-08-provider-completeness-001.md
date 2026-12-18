envelope_version=1
sender_type=plan
sender_id=rb-pv-08-provider-completeness
epic=pm-mcp-core-providers
kind=landing
created=2026-12-17T18:27:51Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-08-provider-completeness
epic=pm-mcp-core-providers
pr=#1046
merge_state=open
cleanup_owed=false
deliverables_total=8
deliverables_done=0
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:pending,self-review:not-run,pr:done,reviews:pending,merge:pending
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=21
step.sonar-roundtrip.open_issue_rules=java:S1075,java:S1130,java:S1192,java:S1845,java:S3776,java:S5998,javabugs:S6416
```

Standing rules: s4 (2026-12-14); rule ids R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R24 read.
Guard: none on this harness (unenforced).

## Deliverables

The implementation is committed on branch `feature/pv-08-provider-completeness` (PR #1046) and the targeted tests
pass, but the run stopped before merge because CI is red on the SonarCloud quality gate (21 open new-code issues) and
before the self-review, coverage verify and review cycle could complete. No deliverable is claimed fully met: the
plan's Done-when includes the Sonar gate green and `verify -Pcoverage` green.

- D1-D3 Forgejo finalize operations and granted reads: implemented in commits `075c9b532` (probe part), `7eba0484c`;
  tests `ForgejoOperationsTest` pass at head `maven-2026-12-17-180927.log`. Base-sha proof: no `pm-provider-forgejo`
  module exists at `5e1cef34` (PLAN-PV-05 landed later); order `none` (not evidenced by a failing base test run), reported
  not met as written on the failing-at-base clause.
- D4 `ci_provider` derivation and probes: implemented in `075c9b532`, tests `CiProviderDerivationTest`,
  `GitHubHostProbeTest`, `GitLabHostProbeTest`; order `test-first`, base run `5e1cef34` output identifier
  `maven-2026-12-17-175216.log` (compilation fails naming `CiProviderDerivationTest`); passing run
  `maven-2026-12-17-180927.log`. Hypothesis `project.ci_provider` is an enumeration refuted: `EffectiveConfigKeys.java:65`
  is `ConfigValueDomain.Text` (provider-id pattern); the three-value spec constant is kept and tested.
- D5 `GhCommands`: implemented in `f57f034c5`, tests `GhCommandsTest`; order `none` at `5e1cef34` (`GhCommands` did not
  exist), passing run `maven-2026-12-17-180927.log`; not evidenced at base.
- D6 Forgejo probe production wiring and 401 signature one rule: implemented in `075c9b532`; order `mutation-after`:
  mutation 1 (`TokenSource` changed to a leaking source) turned `productionFactorySendsNoCredential` red in
  `maven-2026-12-17-175458.log`; mutation 2 (origin port dropped) turned the port/origin tests red in
  `maven-2026-12-17-175522.log`; restored green in `maven-2026-12-17-180927.log`.
- D7 newest-first close read: implemented in `06ce9b469`; tests `cutNewestFirstCommentRead*` and
  `cutNewestFirstNotesRead*` pass in `maven-2026-12-17-180927.log`; ADR `provider-ci/021` amended with the policy and
  rejected alternatives.
- D8 App organisation completeness proof: implemented in `06ce9b469`; tests `appOrgReposCompleteWhenAllSelected`,
  `appOrgReposSelectedSubsetIsNotVisible`, `appOrgReposAbsentSelectionIsNotVisible` pass in
  `maven-2026-12-17-180927.log`; ADR `provider-ci/023` amended; the `repository_selection` member is an assumption.
- Build: `verify -Ppre-commit` green (`maven-2026-12-17-180122.log`, 13 rewritten files committed in `093061611` and
  the unrelated core rewrites in `11afe5501`); targeted provider test run 719 tests green
  (`maven-2026-12-17-180927.log`); full `verify -Pcoverage` and the full self-review were not completed (CI build
  passes all 4331 tests but fails the Sonar step on the quality gate; log read through `ci checks logs --run-id
  50122862895 --job "build / build (25)"`).

## Personas and skills

Persona `implementer` applied; domain skills read: `pm-dev-java:java-core`, `java-null-safety`, `javadoc`,
`java-lombok`, `junit-core`, `pm-dev-java-cui:cui-testing`, `cui-http`, `cui-http-testing`,
`pm-documents:ref-asciidoc`. `skills: none named` does not apply (declared skills listed per deliverable; all loaded).

## Hypotheses

- Forgejo APIs (`head_commit_id`, `Do`, commit statuses, pull list without head filter, no actions-run cancel endpoint,
  no code-search endpoint): assumptions, no recorded response in this repository.
- `project.ci_provider` enumeration: refuted, it is `ConfigValueDomain.Text` (`EffectiveConfigKeys.java:65`).
- GitHub Enterprise meta/version-header signature and GitLab version/revision + 401 signature and GitHub
  `repository_selection`: assumed documented shapes, recorded in `provider-ci/024` and `provider-ci/023`.

## Findings

Sonar open new-code issues at head `093061611` (read with plan-less `read_open_issues`, count_status `confirmed`,
21 open, 0 hotspots): rules `java:S1075`, `java:S1130`, `java:S1192`, `java:S1845`, `java:S3776`, `java:S5998`,
`javabugs:S6416`; files `CiProviderDerivation.java`, `HostProbe.java`, `MergeRefusal.java`, `ForgejoClient.java`,
`ForgejoOperationsTest.java`, `GhCommands.java`, `GitHubClient.java`. No operator dismissal was requested; no issue was
modified. GitHub build job `build (25)` failed only on the Sonar quality gate; integration tests and the other build
job passed. CodeRabbit review was triggered (`@coderabbitai review`, comment 7815942077) and was still queued; Sourcery
was triggered (`@sourcery-ai review`, comment 7815950709) and skipped.

## Reviewers

- coderabbit (required): triggered at 2026-12-17T18:13Z on `093061611`; pending (queued), no review yet.
- sourcery (optional): triggered at 2026-12-17T18:13Z on `093061611`; skipped/not reviewed.

## Operator questions

none asked.

## Rule check

Guard: none on this harness (unenforced). Section 1 rule checks: no customer operations, no sub-agent self-review
(not reached), no merge. Spec read: `spec_source=ledger_worktree`, no `spec_differ`. `executor-skew`: `match`
(0.1.2266 / 0.1.2266). Mailbox reads at setup: `mailbox_state: no_mailbox` (never delivered, count 0). No credential or
outside-repository read. Base worktree created and removed cleanly (clean `status --porcelain`).

## Build server

Setup preflight: `build_server: disabled` (project not registered; no daemon probe). Every build ran with
`mechanism: in_process_fallback`, requested auto, reason disabled. Fallbacks: none besides the disabled daemon.

## Residue and blockers

- Sonar quality gate red with 21 open new-code issues; fix or operator dismissal required before merge.
- Required reviewer CodeRabbit has not reviewed yet; optional Sourcery skipped.
- Full self-review (3-round cap), `verify -Pcoverage` and full `verify` not completed.
- Base-sha evidence for D1-D3 and D5 is incomplete (`pm-provider-forgejo` absent at `5e1cef34`; `GhCommands` absent),
  reported not met as written.
- Owed outside (also in PR body): `plan-marshall-mcp` CLI job execution, variant wiring, provider registration,
  `ci_provider` kind registration and derivation call, host-table wiring; operator closed-list rows for the three host
  probe requests (`GET https://<host>/api/v3/meta`, `/api/v4/version`, `/api/v1/version`, each unauthenticated HTTPS
  only, no cross-origin redirect); GitLab equivalent CLI vectors (`mr view`, `mr list`, run cancel, check read,
  code-analysis read).
