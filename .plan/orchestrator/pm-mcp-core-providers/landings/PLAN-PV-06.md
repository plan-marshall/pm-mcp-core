# Landing Analysis: PLAN-PV-06 — the GitHub code scanning provider

epic: pm-mcp-core-providers
workstream: WS-02
pr: #1024 (https://github.com/plan-marshall/pm-mcp-core/pull/1024), merged at `75003f9386f5204abbb3577fdc0d5cc0b9ad7349`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-06-github-code-scanning-001.md`, after verifying its claims against git, the PR and the merged tree. The message
> is a lead, not a fact. PLAN-PV-06 is the first reference implementation of `CodeAnalysisProvider` in the repository: the
> configuration key `integrations.github-code-scanning`, the code scanning reads of `GitHubClient`, the adapter
> `GitHubCodeScanningProvider` and its dismissal responder.

## Deliverable Fidelity vs Spec

Corroborated: PR #1024 reads `merged` through `ci pr view` (squash, merge commit above) and `ci pr queue-state` (merge-group
run `50070510239` completed with `success`, not in a queue); 45 files (+3,396/-81) in `pm-core`, `pm-provider-github`, the
specifications and the plans doc; no POM is touched. `review-gate` (re-read on #1024): 0 unresolved threads, 0 body findings,
`merge_allowed: true` (`all_handled`), the same as the message states. The lane is `runbook` (harness `opencode`, model
`deepseek-v4.1-flash/high`, effort `high`; `plugin_version` and `total_tokens` are `unknown`); `guard: none on this harness
(unenforced)`. The message counts `deliverables_done=4` of 4. `landing-check`: `complete: false` (`total_tokens`,
`plugin_version`), `surface_delta: unmeasured`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the key `integrations.github-code-scanning` | shipped; two bound branches untested (L2-2) | The schema block (`required: tools`, `minItems 1`, `maxItems 64`, items 1-128), `EffectiveConfigKeys:70-71`, the parity tests and `ProjectConfigurationSchemaParityTest.CodeScanningIntegration` (valid; empty list, missing `tools`, unknown member, non-string refused; 128/129 code points) can fail by reading (leaf). The closed reader refuses the same shapes (`ConfigFileReader:243-250`, `:294-299`, *re-read*). |
| D2 the code scanning reads | shipped as specified; the fixtures are hand-authored | `codeScanningAlerts`, `codeScanningAlertInstances`, `codeScanningAnalyses`, the not-enabled answer (`CodeScanningRead.NotEnabled`), the required-member refusal and the page cap with the incomplete flag trace to code and to `GitHubClientTest.CodeScanningReads` (leaf). `CODE_SCANNING_READ` carries `security_events: read` alone and `CODE_SCANNING_DISMISS` `security_events: write` (`GitHubOperation:86`, `:91`; `GitHubOperationTest` pins both). The spec's "recorded response" cannot be produced by a lane; the fixtures follow the REST documentation and the plans doc was rewritten to "hand-authored" (L1-2). |
| D3 `analysis.status` and `analysis.issues` | shipped; one decision wrong at the edge (L3-1) | Never `not_run`; a configured tool without a head analysis is `running` until `ci.checks` is complete and then `undecidable` naming the tool (`GitHubCodeScanningProvider:205-229`, *re-read*); `<tool>/<rule>` in `Finding.ruleId` (`:342`), alert number as `providerRef.issueKey`, the severity map, the first-instance base exclusion (`:327`, *re-read*). The `PM-WATCH-PHASE-120` guard test exists (`Status.missingToolAfterCiIsUndecidable`, `:266`, *re-read*) and routes through the analyses read before the alerts, so the open alert of tool A is not on its path. |
| D4 the dismissal responder | shipped; the refusal is visible only through `transmit()` (L3-2) | `transmit()` sends only `SUPPRESS` with a mapped reason, re-reads the first instance at dismissal time with the read client and refuses a base-branch alert with no request (`:441-456`, *re-read*); `FIX` and `ACCEPT` send nothing; the PATCH uses the writer client (leaf). The registered `respond()` is `void` and drops the outcome (`:394-396`, *re-read*). |
| Done-when | met by form for the "recorded" clauses | The recorded two-tool fixture and the "recorded response" of D2 are hand-authored; the message states "no live capture" under Hypotheses and "met" under Deliverables. |
| build, review, Sonar | reported met | `verify` 19,392 tests at `01b37af8c`, CI green (20 checks), Sonar 0 open issues and gate OK are the message's; not re-run. One base-inherited local coverage failure in untouched `pm-runtime` is disclosed (branch ratio 0.79). |

Surface: the 21 declared entries were touched but one: **`pm-provider-github/README.adoc` is declared and untouched**, and it
still says "The module has no ADRs of its own yet" while `001`-`007` exist (*re-read*). **Twenty-four files changed that no
declared entry names** (computed by hand, the lane supplied no path lists): the `pm-core` ADR `core-config/014`,
`core-config.adoc`, `ConfigFileReader.java` and `ConfigFileKindPinTest.java` (the closed reader and the byte pin, explained by
D1); ADRs `provider-github/004`-`007` (explained by "one ADR per decision"); `CodeScanningRead.java` (the not-enabled carrier
D2 needs); `CodeScanningAlertTest` and nine fixture siblings (explained by "with its siblings"); `doc/plans/security-audit-and-code-scanning.adoc`
(work-package upkeep; its Done When was loosened by the lane, not by the operator); and five test files with import-order or
exhaustive-enum rewrites only (`AbsenceContractsTest`, `GitHubAppJwtTest`, `GitHubCiOperationsTest`, `GitHubCiProviderTest`,
`InstallationTokensTest`, pre-commit rewrites). `GitHubClient.java` also carries behaviour-preserving Sonar `S1192` constant
replacements outside the code scanning surface.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, resolved by `effort
  resolve-target`) — reason: every full-ship landing gets its own leaf. It wrote nothing and ran no build or test; it did not
  fetch any PR text or call GitHub.
- **Verdict:** layer 1: spec sound in its premises at the merge parent, **one major** (the spec asks for a refusal "as its
  transmit outcome" from a contract whose `respond` is `void`), minors; layer 2: all four deliverables trace to code and to tests
  that can fail, **one major** (a duplicate ADR number), minors, one false narrative claim; layer 3: **two majors settled by
  reading** (the zero-check CI, the silent refusal through the registry) and **two majors that only a live GitHub response can
  settle** (the first-instance rule and the analyses `ref=<sha>` query). No blocker. Nothing is placed (plan profile `default`).
- **Re-read by the orchestrator at the cited lines of `75003f938`:** `GitHubCodeScanningProvider:185-232` (`inspectTool`,
  `inspectAnalyses`), `:258-275` (`ciComplete`), `:320-332` (the issues loop), `:388-400` (`respond`), `:441-458` (the
  dismissal re-read), `CheckRuns:160-190` (`green()` and `hasChecks()`), the two `core-config/014` files at the merge commit and
  at its parent, the five hashes of the narrative against `git cat-file`, `ConfigFileKindPinTest:66-72`, `README.adoc:35-38`,
  `ConfigFileReader:240-250` and `:290-300`, `ProjectConfigurationSchemaParityTest:152-172` and
  `GitHubCodeScanningProviderTest:262-290`. Not re-read, kept as leads of the leaf: `GitHubClient` bodies at `:1366`, `:1447`, `:1501`,
  `:1574-1596`, the ADR bodies, the narrative's off-by-one citation (`:454-455` against `:453-454`), the severity-map lines and every
  build, coverage, mutation and Sonar result.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | **major** | D4 says "a refused dismissal is its transmit outcome", but `FindingResponder.respond(Finding, Disposition, String)` is `void` (`FindingResponder.java:31`) and `FindingRegistry` exposes only that interface. The spec asks for an outcome the contract it must implement cannot carry. The lane built `transmit()` beside `respond()` and ADR `007` says the assembly must call `transmit()`; through the registry a refused dismissal is silent. The contract is `pm-core`'s, so it is a design decision, not a defect of the lane. |
| L1-2 | minor | The Done-when and D2 demand a "recorded" two-tool fixture and a "recorded response", and no step records a live GitHub response. The premise cannot be met; the lane met it with hand-authored fixtures and rewrote the package Done When to "hand-authored" (`doc/plans/security-audit-and-code-scanning.adoc:43`). |
| L1-3 | minor | D1 premise "the schema block of the Store Schemas part" and "the parity test that reads the specification block" do not hold: `07-project-configuration.adoc` has one prose row and no schema block for `integrations`; the parity test reads `config-project.schema.json`. D1 was met by a different reading than the spec names. |
| L1-4 | minor | D3 says "the head's CI is complete" without saying what a complete read with zero checks means, while `CheckRuns` says a complete empty list is never green and leaves the empty case to the caller (`hasChecks()`, `:183`). The gap let the adapter decide it wrongly (L3-1). |
| L1-5 | minor | D2 reads "the analyses of a commit" and the hypothesis names `ref=<pull-request ref>`; the lane queries with `ref=<head commit sha>`. The two disagree on what the analyses query carries. The three hypotheses (the first instance, the analyses query, the permission names) stay `unverifiable` at merge. |
| L1-6 | minor | R11 says the `pm-core` ADR "takes the next free number at the outline, renumbered against `origin/main`"; the lane did not re-read the number and `014` was already taken by #1032 (L2-1). The premise "next free" was a moving target. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | **major** | **Duplicate ADR number:** `pm-core/doc/adr/core-config/014` exists twice at the merge commit, `014-the-github-code-scanning-key-is-an-integration.adoc` and `014-the-transcription-methods-consents-and-provider-binding.adoc` (the latter is on the merge parent; `git ls-tree`, *re-read*). R11 and CLAUDE.md number ADRs per directory; `Traceability.adoc`, `core-config.adoc` and the guide link "ADR core-config/014" ambiguously. |
| L2-2 | minor | D1 test gap: the 64-item bound and an empty-string tool name are asserted as refusals nowhere (`refusesInvalidShape` has four documents, `:152-172`, *re-read*); `ConfigFileReader:294-299` hard-codes `64` and `128` and the `!text.isEmpty()` branch (*re-read*), so each can mutate without a failing test. The bounds are duplicated from the schema with no parity pin for `64`. |
| L2-3 | minor | The `PM-WATCH-PHASE-120` scenario ("A has one new alert, B only for an older commit, CI done, `undecidable` naming B") is shown only incidentally: the test serves no open alert for tool A and the missing tool decides before the alerts read (`:262-290`, *re-read*). The control "a second poll files no duplicate" compares two identical stateless responses and is met largely by form. |
| L2-4 | minor | `README.adoc` is declared and untouched, and states there are no module ADRs (*re-read*). |
| L2-5 | minor | The narrative lists five "commits" for the `ConfigFileKindPinTest` pin conflicts (`f3df4407`, `4c5f5660`, `d6669aee`, `f322448e`, `b42fab0d`); `git cat-file` reports none as an object (*re-read*), and `b42fab0d` is the prefix of the final `PIN` digest (`ConfigFileKindPinTest:70`, *re-read*). They are pin digests mislabelled as commits. |
| L2-6 | minor | The narrative marks the permission-names hypothesis "confirmed" by pointing at `GitHubOperation:86` and `:91`; the code states the permission and ADR `005` names the permission as the credentials specification's statement, not a recorded response. "Confirmed" outruns the evidence. The spec's own verify-first clause asked for a check against GitHub's documentation; none is recorded. |
| L2-7 | minor | `ConfigFileReader` gained a key-literal special case (`"project.integrations.github-code-scanning"`, `:243-249`, *re-read*) and a hard-coded bound table, outside the declared surface. Explained by D1 "an empty list is refused" by the closed reader. |
| L2-8 | info | Every `fails at 5e1cef34`, passing-commit, coverage, CI, Sonar and test-count claim of the narrative is a run or remote state, not shown by reading. All four deliverables trace to code and to tests that can fail by reading. |

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `GitHubCodeScanningProvider:267-270` (*re-read*) | tool B has no head analysis and `ci.checks` answers `CheckRuns.complete(List.of())` (the checks of the head are not registered yet right after the push); `allMatch` over an empty list is `true` | `undecidable` naming B, a terminal answer, while CI has not started; the spec says `running` while the head's CI is not complete. No test uses an empty list (`GitHubCodeScanningProviderTest:249`, `:296` carry one check each) | major |
| L3-2 | `GitHubCodeScanningProvider:394-396` (*re-read*) | `SUPPRESS` of a base-branch alert through the registered `FindingResponder` | no request is sent and nothing reports `BELONGS_TO_OTHER_PR`, a `422` or an unreadable instances read: a refused dismissal is a silent success on the contract path; only `transmit()` is tested for refusals. The consumer must call `transmit()` (owed to the assembly) | major |
| L3-3 (not shown by reading) | `GitHubCodeScanningProvider:327` (*re-read*) | an alert first reported on `refs/heads/<feature>` by a push analysis before the pull request exists, or an instances list that is newest-first or scoped to the default branch | the first element of the list is not on the pull request ref, the alert is excluded, and the status can be `passed`: the fail-open the adapter exists to prevent (the dismissal side is fail-closed). ADR `005` records the first-instance rule as an unproven assumption | major |
| L3-4 (not shown by reading) | `GitHubClient:1501` | the analyses read passes `ref=<head commit sha>` while the alerts use `refs/pull/N/merge`; GitHub's analyses endpoint may not accept a bare SHA for `ref`, or an analysis uploaded for a pull request may carry another `commit_sha` | every tool reads as missing and the status ends `undecidable` for every pull request. A live-API fact | major |
| L3-5 | `GitHubCodeScanningProvider:190-203` (*re-read*) | an analyses page for `tool-b` that holds an analysis whose tool is `tool-a` at the head sha | `tool-b` is counted as reported; `Analysis.tool` is read and never compared, the adapter relies wholly on the server-side `tool_name` filter | minor |
| L3-6 | `GitHubCodeScanningProvider:326-328` (*re-read*), test `:677` | the alerts read lists alert 101 and its instances read returns `[]` | the alert is excluded with no incomplete flag; `passed` is possible with an open configured alert if the instances endpoint is scoped differently from the alerts read. Same root as L3-3 | minor |
| L3-7 (not shown by reading) | `GitHubClient:1589` | GitHub's other wording for code scanning off ("Advanced Security must be enabled for this repository to use code scanning") | the not-enabled match needs a `403` whose message contains `advanced security` or `code scanning` and `not enabled`; another wording surfaces as `PROVIDER_UNAVAILABLE` or `PERMISSION_DENIED` instead of `undecidable`. A wording fact; the fixture is hand-authored | minor |
| L3-8 | `GitHubCodeScanningProvider:470` | a dismissal reason with an emoji across UTF-16 index 279/280 | a lone surrogate in the JSON body; GitHub may refuse (`422`), reported as `NOT_SENT PROVIDER_REJECTED`; fails safe | minor |
| L3-9 | `GitHubCodeScanningProvider:273` | `issues()` called alone for a pull request ref with no analysis (alerts `404` "no analysis found") | `COMPLETE` with an empty list; safe only because `status()` checks the analyses first | info |
| L3-10 | `GitHubCodeScanningProvider:337`, `:345` | a re-poll; a `note` or `low` alert | the finding id is `F-<alert number>` with `createdAt` the poll instant (id allocation is outside this repository); `blocking(true)` is set for every mapped finding, info included, and the spec is silent | info |

**Layer 3 not shown by reading:** the first-instance rule, the analyses `ref=<sha>` query, the not-enabled wording and the
permission names are GitHub behaviour. A recorded live response per case settles them; that is the same owed-outside row as
the recorded `405` body of the epic's list.

**Layer 3 verdict:** findings — 10 (two majors settled by reading, two majors not shown by reading, three minors, one minor not shown by reading, one fail-safe minor and two infos); no blocker.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | no generic `Exception`/`RuntimeException`/`Throwable` caught or thrown | conforms | only `NumberFormatException` is caught (`GitHubCodeScanningProvider:432`) |
| CLAUDE.md § Code Standards | absence as `Optional` return, `@Nullable` for the rest | conforms | `Optional` only as return or local; `@Nullable` on the nullable components |
| CLAUDE.md § Code Standards | a record of four or more components carries `@Builder` | conforms | `CodeScanningAlert` (9 components) is `@Builder` |
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | conforms | heuristic scan of the seven touched test files, not an exhaustive parse of multi-line calls |
| CLAUDE.md § Code Standards | EasyMock only, `@EnableMockWebServer`, no new hand-written fake, no AAA comments, generated test data | conforms | `CiProvider` is `createMock`; the HTTP tests use `@EnableMockWebServer`; the fixture constants are declared contract |
| CLAUDE.md § Code Standards | `LogRecord` rules | conforms | the adapter, the client additions and the reader log nothing |
| CLAUDE.md § Dependency Rules | shipped `.properties` and `.schema.json` byte-stable except `config-project.schema.json` | conforms | only that schema changed among the shipped resources; `pom.xml` untouched |
| CLAUDE.md § Module Documentation | one ADR per decision, numbered per directory (R11) | deviates | `core-config/014` exists twice (L2-1) |
| CLAUDE.md § Work Packages / spec-declared surfaces | the surface a plan names is the surface it touches | deviates | `README.adoc` declared and untouched; 24 files outside the declared list, all explained above |
| CLAUDE.md § Build Rules | `failOnWarning`, build and tests through Maven | not_shown_by_reading | unchecked casts of `CodeScanningRead` to `Available<…>` (`:176`, `:310`, `:325`, `:449`) compiled per the narrative; only a build proves it |

## Minors kept here (no deliverable)

L1-2 to L1-6, L2-2 to L2-7, L3-5 to L3-10 stay in this record; the default profile keeps minors and infos here. The two
minors with an effect on a consumer, L3-5 and L3-6, ride the Open Defect of L3-3.

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; recorded as unobserved, not as a zero). Duration: not supplied.
- Anomalies: `CodeRabbit` reviewed `c96d0812` (7 inline threads and review-body findings, all fixed or declined with a reason and
  resolved) and `d59e3911b` (2 inline threads, both fixed in `c1e0e1aa1`); later heads were skipped with a qualifying review on
  record; `Sourcery` refused (the pull request is over its 150,000-character limit; optional). Sonar reported 22 open issues on
  the pull request, all fixed; the final read at `01b37af8c` is `0` open and the quality gate `ok`. A transient `quarkus-alignment`
  failure (Maven Central `429`) was rerun green. `ConfigFileKindPinTest` pin conflicts were resolved five times against a moving
  `main`. One local `verify -Pcoverage` failed in untouched `pm-runtime` (branch ratio 0.79 against 0.80, inherited from
  `origin/main`); one local `quality-gate` hit the 120 s environment-load timeout in
  `DiagnosticCollectorRedactionTest.hostileUrlFloodThroughTheStoredSeam` and passed alone. Build server `disabled` (every build
  in-process). No operator question was put.
- The landing carries `complete: false` from `landing-check`: `total_tokens` and `plugin_version` are `unknown`, the same gap as the
  earlier runbook landings.

## Routing and Merge Behavior

- Review: CodeRabbit (required) reviewed two heads; **re-read** (`runbook_lane review-gate --pr-number 1024`):
  `unresolved_review_threads` 0 and `review_body_findings_total` 0, `review_body_findings_handled` 0 of 0 (the message says the
  same), `merge_allowed: true`, `reason: all_handled`. No difference.
- CI/merge: squash through the merge queue, merge-group run `50070510239` `success`; CI green at `01b37af8c` (20 checks), per the message.
- Sonar: `sonar_open_new_issues=0`, `quality_gate_status=ok`, `open_issue_rules=none`; not re-verified here (a merged pull request's
  analysis cannot be read as an open set, the same account the earlier landings record). Not an anomaly.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-PV-06 --status shipped`
- [x] row `pr`, `landing` and `plan_marshall_plan_id` (`rb-pv-06-github-code-scanning`) stamped through `--set-row`
- [x] layer-1 verdicts: none persisted on the spec (it is archived with this landing; the leaf's layer-1 findings are about deliverable text, not about a Claim Label, and the three hypotheses stay `unverifiable`)
- [x] `epic.md` narrative reconciled: Queue annotations, the Open Defects entry, the two Watches, the Decisions entry
- [x] resume anchor updated, `queue-view.md` regenerated
- [ ] archive the pair — `archive-plan --plan-id PLAN-PV-06`, after the message is consumed

## Follow-Ups

Routing applied under the `default` plan profile (`standards/plan-profiles/default.md`, § Handling leftovers): a layer-3 defect is
reported to the operator at once and is never fixed inline; no follow-up becomes a spec without the operator's word.

- **One specialised leftover plan is proposed for the operator's word** and carries the placeable items of both landings
  (PLAN-PV-16 and PLAN-PV-06), because both rewrote `pm-provider-github` and the next plan, PLAN-PV-08, is full at 8:
  the untested observation document (PV-16 L2-1) and a token without `checks`/`statuses` read (PV-16 L1-2/L2-5); the zero-check
  CI answer (L3-1) with its test; the duplicate ADR number (L2-1); the `README.adoc` ADR sentence (L2-4); the tool comparison of
  `inspectTool` (L3-5); the empty-instances policy (L3-6); the two bound branches and the PHASE-120 scenario with A's alert (L2-2,
  L2-3). **Not staged: it waits for the operator's word.**
- **A design question, not a plan item (L1-1 / L3-2):** how the refusal of a dismissal reaches a caller that holds only the
  `FindingResponder` contract. The options are a `pm-core` contract change (an outcome-bearing `respond`, a closed change owned by
  the closure epic's findings family), or the assembly calling `transmit()` of the adapter, which is what ADR `007` states.
  Carried in the anchor's OPERATOR DECISIONS for `handle-open`, not asked at a plan outline.
- Owed outside (R24): a recorded live response per class for the first-instance rule, the analyses query with a commit sha, the not-enabled
  wording and the permission names (L3-3, L3-4, L3-7), beside the recorded `405` body; the registry registration and the configured
  tools, and the call of `transmit()`, in `plan-marshall/plan-marshall-mcp`.
- PLAN-PV-08 reads `GitHubClient.java`, `GitHubCiProvider.java`, `GitHubOperation.java` and the guide that this plan rewrote: it is
  re-grounded against `75003f938` at its emit.
