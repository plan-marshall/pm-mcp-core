envelope_version=1
sender_type=orchestrator
sender_id=tools-and-sandboxes-ingestion-2026-12-29
epic=pm-mcp-core-closure
kind=finding
created=2026-12-29T23:10:08Z

# Local code analysis providers, first Semgrep (code follow-ups)

Second message of this sender; the operator assigned this work to this epic. It comes from the analysis `semgrep.adoc` in `doc/articles/` of `plan-marshall-documentation`. The specifications landed with pm-mcp-core #1355 (`c3bae9e28`) and plan-marshall-documentation #312 (`a8c512d`); the roadmap item is in Milestone 10. No code and no schema file was touched. "Built today" is read at `a2d7967d9`.

## 1. The one implementation `local-analysis` and its step

Target: a local code analysis provider behind the code-analysis contract, implemented once in `pm-runtime` and composed from the provider's catalogue record: a confined `build` job without egress and credential over the files the plan changed, budget key `analysis:<provider_id>`, the mapping of exit codes through the record's `ran_exit_codes`, findings blocking on a changed line, and the step `default:local-analysis` of the end-of-phase verification with its failure into the build remediation. Stated in `doc/specification/job-runtime/03-parsers-and-gates.adoc#local-analysis-provider`, `doc/specification/phase-workflows/03-q-gate-and-execute.adoc#local-analysis-step`, and `doc/specification/module-structure/04-rules-contracts-and-binaries.adoc#findings-analysis-contracts` of `plan-marshall-documentation`; requirement `PM-EXEC-6`; watch `PM-WATCH-EXT-52`, `PM-WATCH-EXT-53`.

Built today: the contract is `pm-core/src/main/java/de/planmarshall/core/analysis/CodeAnalysisProvider.java:28`; its only implementer is `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubCodeScanningProvider.java:76` (severity mapping `severityOf`, line 391). Nothing runs an analysis tool as a job.

## 2. The SARIF 2.1.0 reader

Target: one compiled reader in `pm-core`, stated in `doc/specification/job-runtime/03-parsers-and-gates.adoc#sarif-reader`.

Built today: no file of the repository names SARIF outside the code-scanning adapter.

## 3. The catalogue record `semgrep` and the team coordinate

Target: the member `local_analysis` of a provider record with the shipped record `semgrep`, and `integrations.semgrep.rules` in `project.json`, a directory of the repository and nothing else. Stated in `doc/specification/domain-extensions/07-catalogues.adoc#catalogue-local-analysis`. The record's `SEMGREP_SETTINGS_FILE` is marked provisional and has to be confirmed against the tool.

Built today: `pm-runtime/src/main/resources/de/planmarshall/runtime/config/provider-v1.schema.json` has no `local_analysis`; `pm-runtime/src/main/resources/catalogues/providers.json` has no such record; `pm-core/src/main/resources/de/planmarshall/core/config/config-project.schema.json` has `integrations` (line 34) without `semgrep`.

## 4. The package pin of a host tool

Target: `pin: package` for a host tool that an interpreter runs from an installed package, its digest that of the installation, verified before every job start. Stated in `doc/specification/store-schemas/12-machine-stores.adoc#host-tool-pin`; requirement `PM-EXEC-1`.

Built today: `pm-core/src/main/java/de/planmarshall/core/store/ProjectEnrolment.java:524` is `record HostTool(name, executablePath, sha256, interpreter, …)` with a file digest; `pm-runtime/src/main/java/de/planmarshall/runtime/job/ExecutableCheck.java:52` checks that digest.

## 5. Markers of the sanity check

Target: `nosemgrep` and `nosem` in the marker list (`doc/specification/phase-workflows/09-sanity-check.adoc#sanity-step-markers`), with the four mutation markers of this sender's message 001.

Built today: the list is in `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/MarkersStep.java`.

## Recommended actions

1. Order: item 2 and item 4 first, they have no dependency; item 3 before item 1.
2. The plan of item 1 carries `PM-WATCH-EXT-52` and `PM-WATCH-EXT-53`.
3. Item 5 fits the plan that takes the mutation markers of message 001.
4. Whether a project may name a registry rule pack is an open question of the operator (`open-questions.adoc#analysis-registry-rules` in `plan-marshall-documentation`); build the project's own directory only.
