# PLAN-CL-125: A code analysis that runs before the push

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to six deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: a test holds a list of the specification as a literal; a changed section and that literal are changed together. "Tests first" in a deliverable means: every claim is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `core-build.adoc`, `core-analysis.adoc`, `core-config.adoc` and `core-store.adoc` of `pm-core/doc/developer/`; `runtime-config.adoc` and `runtime-job.adoc`; `workflow-plan.adoc`, and the guide of the package the step stands in. ADRs: one in `core-build` for the SARIF reader, one in `runtime-config` for the changed record, one in `runtime-job` for the job and the pin, one for the step.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

A finding of an analysis tool that arrives after the push costs a commit, a CI run and a remediation round. The specification now has the server run such a tool itself, on the plan's worktree, without a credential and without the network, and before the push; the first is Semgrep with the project's own rules. Nothing of it is built. This plan builds the reader, the record, the pin, the job and the step.

## Provenance

- Deliverable 6: the operator's decision of 2026-12-30 (`epic.md`, Decisions) on the address of the vendor's tracker, a question left by the analysis of the specification changes.
- The message `tools-and-sandboxes-ingestion-2026-12-29-001` (pm-mcp-core #1356) on the specifications of pm-mcp-core #1355 (`c3bae9e28`) and plan-marshall-documentation #312 (`a8c512d`). Each point was compared with the code at `a2d7967d9` on 2026-12-30. It carries point 5, whose epic that message leaves open. The second message, `tools-and-sandboxes-ingestion-2026-12-29-002` (#1357), names this epic and lists the same parts; its order (the reader and the pin first, the record before the job and the step) is kept, and its markers stand in PLAN-CL-124. The requirements are `PM-EXEC-6` and, for the pin, `PM-EXEC-1`, with a Milestone 10 item of the roadmap; the watches are `PM-WATCH-EXT-52` and `PM-WATCH-EXT-53`.

## Deliverables

6 deliverables, one commit per concern, in this order.

1. **One reader for every SARIF log (tests first; `PM-WATCH-EXT-52`).** (a) Verify first: re-read Job Runtime 03 (_Native SARIF Reader_), `CoverageReportStream`, `StructuralLimits`, `Finding`, and how the adapter for GitHub's code scanning maps a severity. (b) In `core.build` a pure reader of a SARIF 2.1.0 log gives the mapped results with the counts it left out, or a refusal that names the format. (c) Rule, place, severity, message and the material of the duplicate key are read as the table says; the line itself is read later, in deliverable 5. (d) A log that is missing, empty, cut, older than the job, of another version, over its bound, with a run that failed, with a result without a rule or a place outside the worktree is refused, and one refused run refuses all. (e) Fixes, code flows, help and embedded source are skipped and never held.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The record of a local provider and the team's one value (tests first; `PM-WATCH-EXT-53`).** (a) Verify first: re-read Domain Extensions 08 (_Local Analysis Providers_), Store Schemas 07, `ProviderCatalogue`, `Provider`, `CodeAnalysisProviderRegistry`, `config-project.schema.json`, `EffectiveConfigKeys`. (b) The implementation `local-analysis`, the variant `semgrep` and the member `local_analysis` with its compiled checks: each placeholder once and in its place, `{targets}` last, no other one, exit codes not empty; only such a record has the member, and it has no origins. The member is sealed. The release ships the record of the specification; the variable `SEMGREP_SETTINGS_FILE` is provisional there and is first compared with the tool's own documentation, and a difference corrects the record and the specification in this pull request. (c) `integrations.<provider_id>.rules` in the team file: a directory inside the repository, resolved below the worktree root with links resolved; everything else is `analysis_rules_invalid`, when the file is read and again at each start. (d) `analysis` is no name of a build system.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The pin of a tool that is a package (tests first).** (a) Verify first: re-read Store Schemas 12 (_What a Host Tool's Pin Covers_) and 11, Domain Extensions 08 (_What the pin covers_), `ExecutableCheck`, `ProjectEnrolment.HostTool` with its codec, `host-tools.schema.json`, and `InstallationDigest` of `runtime.job` with ADR `runtime-job/048`, which PLAN-KIT-20 built (#1374). (b) A host tool may be recorded with `pin: package`; its digest is then that of its installation, by the one implementation PLAN-KIT-20 has built, moved to where both can use it if it is not. (c) The check before every start computes the digest the record names; a changed, added or relinked file below the prefix refuses the start as a changed executable does. (d) The proposal at the enrolment: `package` where the file is a script whose interpreter lies below the same prefix. (e) The names of the tools get `semgrep`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The scan is a job without network and without a credential (tests first).** (a) Verify first: re-read Job Runtime 03 (_Local Code Analysis Providers_), Timeouts 01 (the budget key), Identifiers 01, `JobRequest`, `ArgumentCheck`, `JobConfinementComposer`, `JobEnvironmentComposer`, `BuildSlots` or what stands for it. (b) A `build` job with the key `analysis:<provider_id>` whose arguments the server composes from the record, the rule directory, the output file and the targets; no caller hands one in. (c) Its targets are the files of the realized footprint that still exist; none starts no job and is recorded as such; more than one vector holds become several jobs of the step. (d) Its confinement is a build job's with three differences: no host is admitted, whatever the enrolment says; the read set leaves out the `build_credential_files`; it writes only below its own directory. (e) An exit code the record does not name, or a signal, is `provider_unavailable`; a refused log is `malformed_response`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The step `default:local-analysis` (tests first), and the registers.** (a) Verify first: re-read Phase Workflows 03 (_Local Analysis Step_) and 02 (_Prune Predicates_), State Catalogue 03 (`execute.verify-sweep`), Store Schemas 03, `composition-rules.json`, `PlanFacts`, `PlanSettings`, `AnalysisResult`, `FailureEnvelope`, the derivation of `final_verification`. (b) The step stands in the derived default where a local provider is configured, after the builds and before the mutation step, in every lane; without one it is pruned `provider_unconfigured`. A local provider never keeps `default:analysis-roundtrip`, and GitHub's code scanning does, which the rule does not know today. (c) A result on an added or changed line and one without a place block; the others are filed and do not. The key is completed with the redacted line, and a key the ledger holds files nothing. (d) One analysis result for the worktree the job read: `findings`, `passed`, or `undecidable` for any end without a result; the first and the last fail the step with their failure envelopes, whose text is the server's own. (e) `owed-outside.adoc`: the calling unit and its route, the enrolment of the tool and what the onboarding says without it, the display in the clients. The watches say what is built.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

6. **The tracker for a released lesson is a setting of the machine (operator decision of 2026-12-30; tests first).** (a) Verify first: re-read Store Schemas 10 (_Upstream Release_) and 12 (_Machine Configuration Store_), `UpstreamRelease`, `MachineConfigurationCodec` and `MachineConfigurationStore`, `EffectiveConfigKeys`, and ADR `core-store/138`. (b) `machine-config.json` gets the key `lessons.upstream_tracker`; its compiled default is `https://github.com/plan-marshall/plan-marshall-mcp/issues`. (c) A value is an HTTPS address with a host and without user information, query, fragment, whitespace or control characters; a path is allowed. Another value is refused when it is set and when the file is read. Unsetting the key brings the default back. (d) A release that succeeds answers with the address in force beside the issue body; a refused one and one already promoted answer without it. The runtime still calls no tracker: the address is text for the operator. (e) Statements: Store Schemas 10 names the setting and its default where it says "the vendor's tracker"; Store Schemas 12 lists the key. (f) `owed-outside.adoc`: the member `tracker` of `LessonReleaseResult` in `pm-api`, the terminal client that shows it in place of its constant `TRACKER`, the caller in `plan-marshall-mcp` that hands the setting over, and the key in the machine settings of the clients.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) each fixture of `PM-WATCH-EXT-52` is a refusal and none an empty list; a log with two runs, a suppressed and an absent result, and each row of the severity table reads as stated; (2) the shipped record loads and each broken template is refused at its pointer; each fixture of `PM-WATCH-EXT-53` is refused before a job starts, and an existing directory `p/ci` is handed over as its absolute path; (3) a package with a changed dependency, an added file and a retargeted link is refused before the start, an unchanged one starts, a tool that is one file is checked as before; (4) the composed vector and the write, read and egress sets are compared with those of a build job of the same project, one with an open network included; a list that exceeds one vector gives several jobs and one failed job fails the step; a footprint of deletions starts none; (5) with a provider configured the instance holds the step at its place in every lane, a project with code scanning alone keeps the roundtrip; a finding on an old line does not fail the step, one on a new line does; a second run files nothing twice; an end without a log is `undecidable` and never `passed`; (6) a file without the key gives the default, a set value is written, read again and answered by the next release, and an unset one gives the default again; each wrong form is refused when it is set and when the file is read; every other key of the file survives the write; a refused release answers no address.

## Standing Constraints

- **Runner (operator, 2027-01-02): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. One pull request, unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-30):** this epic takes the work: the providers epic is closed, and message `-002` names this one. The rule on `default:analysis-roundtrip` asks for Sonar alone today, although the code scanning provider has landed; the specification sentence this plan implements names all three remote ones, so it is put right here (~85 %). The digest of a package is not built a second time; that is why PLAN-KIT-20 comes first (~88 %). The network stays closed also with `build_network: open`, because the specification says so without an exception (~95 %). No registry rule pack: the documentation keeps that question open and blocks nothing with it (~95 %).
- **Decided by the operator (2026-12-30) for deliverable 6:** the address `https://github.com/plan-marshall/plan-marshall-mcp/issues` is the official one, and it is a configuration.
- **Settled for deliverable 6 (Orchestrator, 2026-12-30):** the setting belongs to the machine and has no level of a project, because the lesson is about plan-marshall and not about the project (~85 %). The name `lessons.upstream_tracker` is provisional; the outline may choose one that fits the names of Store Schemas 12 better (~75 %).
- **Operator decisions owed (R07):** none.
- Out of scope: a rule shipped with the release, a rule pack fetched from a registry, a run of a real Semgrep in the build of this repository, the unit text, routes and display (`plan-marshall-mcp`, `pm-mcp-clients`).
- **A real run:** the confinement of the shipped record stays provisional in the specification until a confined run was seen. It needs the operator's machine with the tool enrolled; the landing names it as open and nobody claims it.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards). A new schema adds its line.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test opens a document R10 names.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (its _Builds_ and _Gates_ 1), which may make both one build. Targeted `-Dtest` and per-module runs serve the work between the gates and replace none.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: No SARIF reader, no local provider and no step `default:local-analysis` stand in the main sources.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: no occurrence in pm-*/src/main; core.analysis holds the contract and the result alone
- OBSERVED: The provider record has five implementations and three CLI variants and refuses an unknown member.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ProviderCatalogue.java IMPLEMENTATIONS, CLI_VARIANTS, MEMBERS; provider-v1.schema.json
- OBSERVED: The team file admits `sonar` and `github-code-scanning` below `integrations` and nothing else.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: config-project.schema.json /properties/integrations
- OBSERVED: The composition rule prunes `default:analysis-roundtrip` when Sonar alone is unset.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: composition-rules.json analysis-provider-unconfigured
- OBSERVED: `host-tools.json` admits `git`, `gh`, `glab` and, since PLAN-CL-123, `rg` with one digest each; `MachineHostTools` reads it for the launch of a worker and checks that digest; an enrolled host tool has one digest of one file.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: host-tools.schema.json; MachineHostTools.java; ProjectEnrolment.java:529
- OBSERVED: The form of the budget key admits `analysis:semgrep` already.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: job-record.schema.json:71
- HYPOTHESIS: the settlement of a job can hand the reader the file below the job's directory before that directory is removed.
  - verdict: unverifiable | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: read at the outline
- OBSERVED: No specification names the tracker; Store Schemas 10 says "the vendor's tracker", and the machine configuration has no key for lessons.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: store-schemas/10:84; machine-config.schema.json, properties
- OBSERVED: `UpstreamRelease.Released` answers the issue body and no address; nothing in the main sources of this repository calls `release` yet.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: UpstreamRelease.java:202; no caller in pm-*/src/main
- OBSERVED: The terminal client holds the address as a constant.
  - verdict: corroborated | checked_at: 2db5405a4 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: pm-mcp-clients LessonSourceCommand.java:54

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/build/SarifReader.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/build/SarifLog.java`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/build/SarifReaderTest.java`
- `pm-core/src/main/java/de/planmarshall/core/analysis/CodeAnalysisProviderRegistry.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/analysis/LocalAnalysis.java`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/analysis/LocalAnalysisTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/config/ProviderCatalogue.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/config/Provider.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/ProviderCatalogueTest.java`
- `pm-runtime/src/main/resources/de/planmarshall/runtime/config/provider-v1.schema.json`
- `pm-runtime/src/main/resources/catalogues/providers.json`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/ConfigFileKindPinTest.java`
- `pm-core/src/main/resources/de/planmarshall/core/config/config-project.schema.json`
- `pm-core/src/main/java/de/planmarshall/core/config/EffectiveConfigKeys.java`
- `pm-core/src/test/java/de/planmarshall/core/config/EffectiveConfigKeysTest.java`
- `pm-core/src/main/java/de/planmarshall/core/config/ConfigFileReader.java`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileReaderTest.java`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java`
- `pm-core/src/main/java/de/planmarshall/core/store/EnrolmentCodec.java`
- `pm-core/src/test/java/de/planmarshall/core/store/EnrolmentCodecTest.java`
- `pm-runtime/src/main/resources/de/planmarshall/runtime/launch/host-tools.schema.json`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ExecutableCheck.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ExecutableCheckTest.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerLauncher.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobRequest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/ArgumentCheck.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ArgumentCheckTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobConfinementComposer.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobConfinementComposerTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobEnvironmentComposer.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobEnvironmentComposerTest.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/job/SubprocessJobRunner.java`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/job/LocalAnalysisJob.java`
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/job/LocalAnalysisJobTest.java`
- `pm-workflow/src/main/resources/de/planmarshall/workflow/plan/composition-rules.json`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/CompositionRules.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/plan/CompositionRulesTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanFacts.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanSettings.java`
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/LocalAnalysisStep.java`
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/execute/LocalAnalysisStepTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationStore.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationCodecTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationStoreTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationSchemaParityTest.java`
- `pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json`
- `pm-core/src/test/resources/de/planmarshall/core/config/machine-config-reference.schema.json`
- `pm-core/src/main/java/de/planmarshall/core/store/UpstreamRelease.java`
- `pm-core/src/test/java/de/planmarshall/core/store/UpstreamReleaseTest.java`
- `pm-core/doc/adr/core-store/138-the-operator-acts-on-a-lesson-rebaseline-retire-unreadable-release-stale.adoc`
- `doc/specification/store-schemas/10-job-and-lesson-records.adoc`
- `doc/specification/store-schemas/12-machine-stores.adoc`
- `pm-core/doc/developer/core-build.adoc`
- `pm-core/doc/developer/core-analysis.adoc`
- `pm-core/doc/developer/core-config.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-runtime/doc/developer/runtime-config.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `doc/implementation-watch/domain-extensions.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. PLAN-KIT-20 of `pm-mcp-core-kit` landed on 2027-01-01 (#1374, `f0d884d3f`): the digest of an installation is `InstallationDigest` in `runtime.job`, beside `ExecutableCheck`; its reasons for a refusal are closed (`shared_prefix`, `unreadable`, `bounds_exceeded`, `special_file`, `not_regular`). It also changed `UpstreamServerLauncher`, `runtime-job.adoc` and Store Schemas 12: read them again.
- Overlaps: the form of a provider id is the constant `FindingSourceKey.PROVIDER_ID` since PLAN-CL-122 (#1380); the enrolment, `ArgumentCheck` and the pins with PLAN-CL-124, so one after the other; landed and to be read again: PLAN-CL-123 (#1393: `host-tools.schema.json` with `rg`, the new reader `MachineHostTools`, `JobConfinementComposer`, the pins), PLAN-AR-41 (#1387: `ArgumentCheck`, `JobRequest`), PLAN-AR-38 (#1392: `core-config.adoc`, `core-build.adoc`); `ArgumentCheck` and the enrolment with PLAN-AR-40 of `pm-mcp-core-architecture`; `MachineHostTools` and `host-tools.json` with PLAN-CL-130, so one after the other; `JobEnvironmentComposer` and `UpstreamServerLauncher` with PLAN-KIT-22 of `pm-mcp-core-kit`; `CompositionRules` with PLAN-SE-06 and `PlanFacts` with PLAN-SE-14 of `pm-mcp-core-shared-engine`; Store Schemas 12 with PLAN-CL-121; `ExecutableCheck`, `JobConfinementComposer` and `SubprocessJobRunner` with PLAN-CL-127, so one after the other; `runtime-config.adoc` and the pins with PLAN-KIT-21, which runs: bookkeeping.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-125-a-code-analysis-that-runs-before-the-push.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
