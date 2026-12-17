# PLAN-PV-06: GitHub code scanning as a code analysis provider

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: security-audit-and-code-scanning (task 4)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-06-github-code-scanning.md` and is queued as one row file, `queue/PLAN-PV-06.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R13, R18, R19, R20, R24. (R24: the foreign work is listed under Owed outside. R10: the guard of the watch item is proved by tests that fail first and carry their matched controls; R13: no `format_version` changes; R12: a log record only where a deliverable logs.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-github/doc/developer/provider-github.adoc` (a section on the adapter) and the ADR directory `pm-providers/pm-provider-github/doc/adr/provider-github/` (new, numbering from `001`); for the configuration key the developer guide of `core.config` of `pm-core` (path at the outline); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

GitHub code scanning holds the results of every tool that uploads SARIF to it (CodeQL, Semgrep, a model-driven review pipeline that runs outside the operator's machine). PM-MCP reads those results and never runs the tool: the adapter `github-code-scanning` of `pm-provider-github` implements the code analysis contract of `pm-core` and is polled by the analysis round trip like every code analysis provider. This plan builds it, the first reference implementation of `CodeAnalysisProvider` in the repository: the configuration key, the reads, the status and the issues, and the dismissal of an alert the plan raised. A configured tool that did not report is never read as clean.

## Provenance

- Package `security-audit-and-code-scanning` task 4 (the code scanning provider), with its Done When test (a recorded code-scanning fixture of two tools, one without an analysis of the head commit, and a refuted alert the pull request raised) and the watch item `PM-WATCH-PHASE-120`: deliverables 2 to 4. The configuration key the specification names and the schema lacks is deliverable 1.
- Tasks 1 to 3 of the package (the finding record's security members, the located finding grounding, the security audit calibration) are PLAN-CL-51 and PLAN-CL-58's; the re-enabling of `FindingSchemaParityTest` is PLAN-CL-51's.
- Owed outside: the execution of the `gh api` vectors of the CLI variant (PLAN-PV-08 deliverable 5 builds the vectors, `GhCommands`, including the code-scanning reads; running a CLI job is the assembly's); the registration of the adapter in `CodeAnalysisProviderRegistry` and the wiring of the configured tools into it: `plan-marshall/plan-marshall-mcp` (the assembly).

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. A deliverable not built is said so in the landing message.

1. **The configuration key `integrations.github-code-scanning`.** (a) Verify first: read `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc` (`#code-scanning-provider`, step 1: `project.json` `integrations.github-code-scanning` with `tools`, the non-empty list of SARIF tool names whose alerts count), `doc/specification/store-schemas/07-project-configuration.adoc` (it names no such key; the `integrations` object of `config-project.schema.json:34-49` has `additionalProperties: false` and lists `sonar` alone), `EffectiveConfigKeys.java:66-69` (the keys of `integrations.sonar`) and the schema parity test that reads the specification block. (b) The key is added where the Sonar coordinates are: the schema block of the Store Schemas part (the specification names the key, the schema must carry it), `config-project.schema.json`, `EffectiveConfigKeys` (`project.integrations.github-code-scanning` and `.tools`) and the parity test; `tools` is a non-empty list of tool names with a bound on count and length stated in the schema; an empty list or an unknown member is refused. This is the one deliberate change of a shipped `.schema.json` in this plan, with its parity test; the developer guide of the configuration package names the key. Tests: a project configuration with the key and a non-empty list is valid; an empty list, a missing `tools`, an unknown member and a non-string tool are each refused; the parity test reads the new block; each fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The code scanning reads.** (a) Verify first: read `GitHubClient` (the REST call pattern and `graphql`), `GitHubOperation` and `InstallationTokens` (the narrowed permission sets), and the GitHub code scanning REST documentation for the alerts of a reference, an alert's instances and the analyses of a reference. (b) `GitHubClient` gains the reads of the alerts of a pull request's reference (open alerts, the tool name, the rule id, the most recent instance's path and line, the security severity and the rule's level, the alert number), the first instance of an alert (to tell an alert the pull request raised from one the base branch has) and the analyses of a commit per tool (the tool name, the commit, whether the analysis reports errors). A repository without code scanning enabled is its own answer and is not an empty list. Two new `GitHubOperation` classes carry the narrowed permission sets (settled, below): the read class `security_events: read`, minted as an installation token like the other read classes, and the dismissal class `security_events: write`, used only by deliverable 4's dismissal with the user access token and never by a read. The reads page with the `Link` pagination of the shared base and report a cut list as incomplete. Recorded responses for two tools are the fixture. Tests with `@EnableMockWebServer`: each read parses its recorded response, a response without a required member is refused, code scanning not enabled is distinguished from no alerts, a page cap is incomplete, the permission set of each new operation class is exact (the read class carries no write); each fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **The adapter: `analysis.status` and `analysis.issues`.** A class in `pm-provider-github` implementing `CodeAnalysisProvider` under the id `github-code-scanning`, bound to one repository and the configured tools. `analysis.status` for the pull request and its head commit: `running` while a configured tool has no analysis of the head commit and the head's CI is not complete (the signal comes from PLAN-PV-04's `ci.checks` read of the head commit, which the adapter calls through the `CiProvider` of its module and never re-reads check runs privately; a `ci.checks` answer that is `incomplete` is never read as the head's CI being complete, PLAN-PV-04's completeness rule); `findings` when an issue of `analysis.issues` is open; `passed` when every configured tool has an analysis of the head commit and no issue is open; `undecidable` naming the tool when the head's CI completed and a configured tool uploaded no analysis of the head commit, when an analysis reports errors, or when code scanning is not enabled for the repository. The adapter never answers `not_run`: a configured tool that did not report is never read as clean. `analysis.issues` returns the open alerts of the configured tools on the pull request that the base branch does not have, each as a finding of the source `analysis` with the provider `github-code-scanning`: the rule id as `<tool>/<rule id>` in the finding's `ruleId` member (PLAN-CL-51 D1; settled below; the alert number stays `providerRef.issueKey`), the path and line of the alert's most recent instance, the severity mapped from the alert's security severity (`critical` to `critical`, `high` to `major`, `medium` to `minor`, `low` to `info`) and else from the rule's level (`error` to `major`, `warning` to `minor`, `note` to `info`), and the alert number as the provider's issue key; a re-run of the tool that keeps the alert number files no duplicate; an alert of an unconfigured tool is ignored; the alert's message and its rule's help are external text and stay marked as such for the screening that precedes any model. The guard of `PM-WATCH-PHASE-120` is built as the test: tool A uploaded for the head commit with one new alert, tool B only for an older commit; after the CI completes the status is `undecidable` naming B, never `passed`; matched controls: with B's upload for the head and A's alert fixed the status is `passed`, a second poll after a re-run files no duplicate, an alert of an unconfigured tool is ignored, a finding on an alert whose first instance is on the base branch is absent from the issue set. The developer guide section and one ADR per decision taken (the status rules, the severity map, the base-branch exclusion, the carrier of the rule id in `providerRef`) are written with the code. Each fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
4. **The responses: a dismissal of an alert the plan raised.** The adapter's `FindingResponder` (registered under the same key as its findings) transmits only a finding resolved `SUPPRESS`, as a dismissal carrying the plan id and the reason: `claim_refuted` as `false positive`; `rule_exception`, `generated_code` and `tool_limitation` as `won't fix`; `duplicate` is not transmitted. A dismissal closes the alert for the whole repository, so the responder dismisses only an alert whose first instance lies on the plan's pull request, read at the moment of the dismissal, and refuses any other without a request. A `FIX` and an `ACCEPT` transmit nothing: the alert closes when the tool's next analysis no longer reports it. The write uses the credential the specification names for writes, the user access token of the GitHub App, under the dismissal operation class `security_events: write` of deliverable 2 (the only use of the write permission). Tests: each `SUPPRESS` reason sends the stated dismissal or none, an alert the base branch also has is refused and no request is sent, a `FIX` and an `ACCEPT` send nothing, a refused dismissal is its transmit outcome and never a silent success; each fails at `5e1cef34`. With this deliverable the watch item `PM-WATCH-PHASE-120` is deleted where its guard is covered by the named tests (its matched controls among them) or rewritten to its remainder, and `doc/Traceability.adoc` records PM-WF-9 for the adapter. The App permission list of `doc/specification/credentials-and-enrolment/01-provider-credentials.adoc` (about line 67) is corrected in this deliverable's commit: `security_events` read and write, the write marked as used by the dismissal of D4 alone.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `5e1cef34`, the findings and analysis contracts and the provider unchanged at `5e1cef34`; drop what a merge since settled and name the commit).
- D1: the key and its non-empty `tools` list are valid and each invalid shape is refused, shown by tests that fail at `5e1cef34`; the parity test reads the new block.
- D2: the three reads parse their recorded responses for two tools, distinguish code scanning not enabled from no alerts and report a cut list as incomplete (each fails at `5e1cef34`); the read operation class carries exactly `security_events: read`, and the dismissal class `security_events: write` exists for D4 alone.
- D3: with tool A uploaded for the head commit and tool B only for an older commit, the status is `undecidable` naming B and never `passed` once `ci.checks` reports the head's CI complete, and `running` while it does not or reports `incomplete`; the matched controls hold (each fails at `5e1cef34`).
- D4: a `SUPPRESS` with `claim_refuted` transmits one dismissal for A's alert; a finding on an alert whose first instance is on the base branch is not dismissed; a `FIX` transmits nothing; `PM-WATCH-PHASE-120` is deleted or rewritten to its remainder (each fails at `5e1cef34`).
- **No claim that outruns the evidence:** a GitHub behaviour that no recorded response shows is listed as an assumption; a Done-when met by form (a fixture the code cannot fail) is reported as met by form.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` green, and `verify -Pintegration-tests -pl pm-core -am` for the schema change; per-module `test -pl` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- The finding record's security members, the located finding grounding and the security audit calibration (PLAN-CL-51, PLAN-CL-58); the re-enabling of `FindingSchemaParityTest` (PLAN-CL-51); the wait that polls the provider (`finalize-pipeline-and-merge`, closure epic).
- A tool's own run: PM-MCP reads code scanning and never runs a SARIF tool.
- The `gh api` argument vectors: the GitHub CLI variant has no composer in this repository at `5e1cef34`, so the specification's "native REST or `gh api`" is served natively only here; PLAN-PV-08 deliverable 5 builds `GhCommands` with the code-scanning reads over `gh api`.

Owed outside:

- `plan-marshall/plan-marshall-mcp`: the registry registration and the wiring of the configured tools; the execution of the `gh api` vectors that PLAN-PV-08 composes.

Operator decisions owed (R07):

- None open. The App permission and the home of the rule id are settled below (grilling of 2026-12-11).

- **A configured tool that did not report is never clean;** the adapter has no `not_run` answer.
- **A plan never dismisses an alert it did not raise;** a dismissal is repository-wide.
- **No new hand-written double.** Doubles are EasyMock, provider tests use `@EnableMockWebServer`; no dependency or plugin is added; `pom.xml` is not edited.
- **Shipped `.properties` and `.schema.json` files stay byte-stable,** except `config-project.schema.json` (deliverable 1, on purpose, with its parity test).
- **The ADR rule (R11):** the ADR directory of `pm-provider-github` holds `001` and `002` at `446ae469e` (PLAN-PV-16 added `002`), so this plan's ADR takes the next free number at the outline (`003` at `446ae469e`); the module ADR of `pm-core` for the configuration key takes the next free number of its directory at the outline, renumbered against `origin/main` before finalize and after every rebase.
- **Condense and point (R05 as carried):** the implemented prose of the Phase Workflows section is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the GitHub App permission list of the specification (`01-provider-credentials.adoc`) gains `security_events`, corrected by this plan, because the code-scanning reads need it (~85 %); the grilling of 2026-12-11 widened it to read and write (below).
- Settled at the grilling of 2026-12-11: (1) this plan builds on PLAN-PV-04: the "head CI complete" signal of deliverable 3 (`running` against `undecidable`) comes from PLAN-PV-04's `ci.checks`, not from a private re-read of check runs. (2) The App permission is `security_events` read AND write; the write is used only by deliverable 4's dismissal with the user access token, and `01-provider-credentials.adoc` (about line 67) lists it accordingly with that mark; no operator question remains and deliverables 2 and 4 are built against the two named operation classes. (3) REVISED by the operator (2026-12-11, providers grilling, Q1 option A; replaces the earlier `providerRef` carrier, which had no slot for a rule id): the rule id `<tool>/<rule>` is the finding's `ruleId` member, which PLAN-CL-51 deliverable 1 adds, and the alert number stays `providerRef.issueKey`; this plan changes neither `Finding` nor `ProviderRef`. PLAN-CL-51 deliverable 1 was a wait outside this epic that held this plan's emit (this plan compiles against `ruleId`); it has landed (#981, `Finding.java:104`), so the hold is released; if CL-51 lands without a `rule_id` member (its own HYPOTHESIS), this plan stops and reports it (R07) and does not invent a carrier. The verify-first read of deliverable 3 reads the length and format CL-51 puts on `ruleId`.

## Claim Labels

- OBSERVED: no implementation of `CodeAnalysisProvider`, `FindingSource` or `FindingResponder` exists in the repository outside tests; `pm-provider-sonar` holds `SonarClient` and the id constant `SonarProvider.ID` (`grep` over `--include=*.java` at `5e1cef34`; `pm-providers/pm-provider-sonar/src/main/java/de/planmarshall/provider/sonar/SonarProvider.java:26`).
  - verdict: corroborated | checked_at: 446ae469e | by: pm-mcp-core-providers/analyze | rescoped: n/a | evidence: re-read at 446ae469e: SonarProvider.java:26 ID sonar; no implementer of CodeAnalysisProvider, FindingSource or FindingResponder in main sources (grep of pm-core and pm-providers)
- OBSERVED: `CodeAnalysisProvider` has `id()`, `status(FindingScope)` and `issues(FindingScope)` (`pm-core/src/main/java/de/planmarshall/core/analysis/CodeAnalysisProvider.java:43,52`); `AnalysisStatus` has `running`, `passed`, `gate_failed`, `findings`, `undecidable` and `not_run` (`AnalysisStatus.java`); `FindingResponder.respond(Finding, Disposition, String)` is keyed by `FindingSourceKey` (`pm-core/src/main/java/de/planmarshall/core/findings/FindingResponder.java:22,31`); `FindingScope` carries a commit and a pull-request number and no repository (`FindingScope.java`), so the adapter is bound to its repository at construction.
  - verdict: corroborated | checked_at: 446ae469e | by: pm-mcp-core-providers/analyze | rescoped: n/a | evidence: re-read at 446ae469e: CodeAnalysisProvider.java:34,43,52; FindingResponder interface at :19, respond at :31; claim text lines unchanged in substance
- OBSERVED: the `integrations` object of the project configuration has `additionalProperties: false` and the one member `sonar` (`pm-core/src/main/resources/de/planmarshall/core/config/config-project.schema.json:34-49`); `EffectiveConfigKeys` has `project.integrations.sonar` and its two members (`EffectiveConfigKeys.java:66-69`); `doc/specification/store-schemas/` names no `github-code-scanning` (`grep` of the directory at `5e1cef34`).
  - verdict: corroborated | checked_at: 446ae469e | by: pm-mcp-core-providers/analyze | rescoped: n/a | evidence: re-read at 446ae469e: config-project.schema.json:34-49 sonar alone with additionalProperties false; EffectiveConfigKeys.java:66-69; no github-code-scanning under store-schemas
- OBSERVED: the specification of the adapter is `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc:401-413` (configuration, status, issues, responses, severity); the watch item is `PM-WATCH-PHASE-120` (`doc/implementation-watch/phase-workflows.adoc:1761-1778` at `446ae469e`, re-read 2026-12-16).
  - verdict: corroborated | checked_at: 446ae469e | by: pm-mcp-core-providers/analyze | rescoped: n/a | evidence: re-read at 446ae469e: code-scanning-provider anchor at 05-finalize-review-metrics-descriptor.adoc:401 with steps 1-5; PM-WATCH-PHASE-120 at phase-workflows.adoc:1761-1778 (shifted); claim text updated
- OBSERVED: `Finding.ProviderRef` has the five components `prNumber`, `threadId`, `commentId`, `commentKind` and `issueKey` and no member for a rule id (`Finding.java:713-714` at `446ae469e`); the rule id is carried by `Finding.ruleId` (`Finding.java:104`, `FindingCodec` member `rule_id`), which PLAN-CL-51 deliverable 1 added and which has landed (#981): the wait of the decision below is released. `ProviderRef` is not changed.
  - verdict: corroborated | checked_at: 446ae469e | by: pm-mcp-core-providers/analyze | rescoped: n/a | evidence: re-read at 446ae469e: ProviderRef five components at Finding.java:713-714; Finding.ruleId at :104 (PLAN-CL-51 landed, #981); claim text updated, the CL-51 wait is released
- OBSERVED: `FindingSchemaParityTest.componentsInSchemaOrder` was `@Disabled` until PLAN-CL-51; at `446ae469e` it is enabled (`FindingSchemaParityTest.java:145`, no `@Disabled` in the file) and `Finding` has the `ruleId` component (`Finding.java:104`) beside `providerRef.issueKey`; the premise that `Finding` has no rule id no longer holds (settled by PLAN-CL-51, #981).
  - verdict: contradicted | checked_at: 446ae469e | by: pm-mcp-core-providers/analyze | rescoped: yes | evidence: re-read at 446ae469e: no @Disabled in FindingSchemaParityTest, componentsInSchemaOrder enabled at :145, Finding has ruleId; premise settled by PLAN-CL-51. Absorbed: the claim text states the current state
- OBSERVED: `GitHubClient` reads REST through the shared base and GraphQL through `graphql` (`GitHubClient.java:466`); `GitHubOperation` has fifteen classes at `e2505bb4` (`REVIEW_THREADS_READ` to `LABELS_READ`: the seven first ones, then `CHECKS_READ`, `PULL_REQUEST_WRITE`, `PULL_REQUEST_CLOSE`, `RUNS_CANCEL`, `GRANTED_READ` and `LABELS_READ` among those the CI plans added) and none for code scanning (`GitHubOperation.java:24-78`); the graphql helper is at `GitHubClient.java:1673` and `GitHubOperation` still has fifteen constants (`GitHubOperation.java:27-81`; PLAN-PV-16 widened `PULL_REQUEST_READ` with `checks` and `statuses` read and added none), none for code scanning. Re-grounded 2026-12-15 at `55d2a6db` by `cleanup` and again 2026-12-16 at `446ae469e` by `analyze`: the point that matters holds.
  - verdict: corroborated | checked_at: 446ae469e | by: pm-mcp-core-providers/analyze | rescoped: n/a | evidence: re-read at 446ae469e: GitHubOperation.java:27-81 fifteen constants none for code scanning (PV-16 widened PULL_REQUEST_READ, added none); graphql helper GitHubClient.java:1673; claim text updated
- HYPOTHESIS: the code scanning alert read needs the `security_events` permission (or a fine-grained token's "Code scanning alerts: read") and the dismissal needs write — the decision to list read and write is settled (above); the outline confirms the exact permission names against the GitHub documentation and, if a name differs, corrects the operation classes and the specification list and says so (verify-first, deliverable 2).
  - verdict: unverifiable | checked_at: 446ae469e | by: pm-mcp-core-providers/analyze | rescoped: n/a | evidence: GitHub permission model, not shown by reading; security_events appears nowhere in pm-providers or the credentials specification at 446ae469e
- HYPOTHESIS: an alert "the base branch does not have" is decided by the alert's first instance (`GET .../code-scanning/alerts/{n}/instances`) being on the pull request's reference and not on the base's — confirm or refute against the documentation and a recorded response (verify-first, deliverable 2).
  - verdict: unverifiable | checked_at: 446ae469e | by: pm-mcp-core-providers/analyze | rescoped: n/a | evidence: live GitHub API behaviour; no code-scanning read or recorded response in the repository at 446ae469e
- HYPOTHESIS: the head commit's analyses are read per tool by `GET .../code-scanning/analyses?ref=<pull-request ref>&tool_name=<tool>` and an analysis carries its commit SHA and an error count — confirm or refute (verify-first, deliverable 2).
  - verdict: unverifiable | checked_at: 446ae469e | by: pm-mcp-core-providers/analyze | rescoped: n/a | evidence: GitHub REST contract; nothing in the repository records it at 446ae469e
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.
  - verdict: unverifiable | checked_at: 446ae469e | by: pm-mcp-core-providers/analyze | rescoped: n/a | evidence: a process instruction, not a statement of fact

## Expected Surface

Declared by file.

- `pm-core/src/main/resources/de/planmarshall/core/config/config-project.schema.json`
- `pm-core/src/main/java/de/planmarshall/core/config/EffectiveConfigKeys.java`
- `doc/specification/store-schemas/07-project-configuration.adoc`
- `pm-core/src/test/java/de/planmarshall/core/config/EffectiveConfigKeysTest.java`
- `pm-core/src/test/java/de/planmarshall/core/config/EffectiveConfigKeysSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/config/ProjectConfigurationSchemaParityTest.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubClient.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubOperation.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubCodeScanningProvider.java` (new; the adapter, `CodeAnalysisProvider` and `FindingResponder`)
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/CodeScanningAlert.java` (new; the read model, the name is the outline's)
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubCodeScanningProviderTest.java` (new)
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubClientTest.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubOperationTest.java`
- `pm-providers/pm-provider-github/src/test/resources/de/planmarshall/provider/github/code-scanning/two-tools-alerts.json` (new; the recorded fixture, with its siblings under the same directory)
- `pm-providers/pm-provider-github/doc/developer/provider-github.adoc`
- `pm-providers/pm-provider-github/doc/adr/provider-github/003-a-configured-tool-that-did-not-report-is-never-clean.adoc` (new; the number is the next free one of the directory at the outline)
- `pm-providers/pm-provider-github/README.adoc`
- `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`
- `doc/specification/credentials-and-enrolment/01-provider-credentials.adoc` (the App permission list, about line 67: `security_events` read and write, the write marked as D4-only)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core/src/main/java/de/planmarshall/core/findings/Finding.java` and `FindingSchemaParityTest.java` (PLAN-CL-51; `Finding` gets no new member from this plan), `pm-provider-ci` (PLAN-PV-04's `ci.checks` is called, not changed), the `core.analysis` contract, `pm-workflow`, the specifications of the security audit calibration.

## Dependencies and Sequencing

- Depends on: PLAN-PV-04
- Edge note: Its `ci.checks` is the head-CI-complete signal of deliverable 3
- Waits outside this epic: PLAN-CL-51 deliverable 1 (the `Finding` members `ruleId` and `domain`; `FindingSchemaParityTest` re-enabled). It HOLDS this plan's emit (operator, 2026-12-11, Q1 option A): this plan builds each finding with `ruleId` and compiles against it, so CL-51 deliverable 1 lands first. CL-51 declares no edge to this plan, so no cycle arises. The decision of the earlier grilling (rule id in `providerRef`) is replaced.
- Overlap: `GitHubClient.java`, `GitHubOperation.java` and their tests are also edited by PLAN-PV-02, PLAN-PV-03, PLAN-PV-04 and PLAN-PV-07; with the dependency on PLAN-PV-04 this plan runs after PLAN-PV-02 to PLAN-PV-04 and is sequenced with PLAN-PV-07 by the gate on those two files. `config-project.schema.json`, `EffectiveConfigKeys.java` and `store-schemas/07-project-configuration.adoc` are shared with no plan of this epic; no plan of the closure epic is known to edit them (the gate decides).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-06-github-code-scanning.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
