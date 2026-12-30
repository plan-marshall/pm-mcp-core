# PLAN-KIT-22: Fixed environment values of a server template

epic: pm-mcp-core-kit
workstream: WS-08

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

## Objective

A record of the catalogue of local server templates can fix a value for a variable of the server's own (`env_values`), and such a value never replaces a variable of the runtime and never carries a secret. The record also states the licence of its server (deliverable 5). Source: item 1 of the message `tools-and-sandboxes-ingestion-2026-12-29-001` (documents landed as #1355). The rules are stated in `domain-extensions/08-catalogue-records.adoc#server-template-environment` and `job-runtime/01-pipeline-and-subprocesses.adoc#local-upstream-servers`, and nowhere here; the watch is `PM-WATCH-TOOL-34`.

## Deliverables

1. The rules a fixed value is checked against have one home in `pm-core`, because the validator of a template lives there and two of them live above it today. (a) The names of the variables the runtime composes itself or sets for a launch: they stand inline in `JobEnvironmentComposer.forUpstreamServer` (`:170-199`) and `locale` (`:382-394`): `PATH`, `HOME`, `USER`, `LOGNAME`, `LANG`, `LC_ALL` and every other `LC_` name, `TMPDIR`, `HTTPS_PROXY`, `HTTP_PROXY`, `NO_PROXY`, and `PM_MCP_JOB_ID` and `PM_MCP_JOB_TOKEN` of a job. (b) `JobEnvironmentComposer.isCredential` (`:418-428`). (c) The compiled credential pattern table of `AddedLinesStep` in `pm-workflow` (`PROVIDER_PREFIXES`, `DOCUMENTED_EXAMPLES`, the header of a PEM private key, `:125-175`). The two callers use the moved rules and behave as before. `SecretRedactor` of `pm-core` is no replacement for (c): it masks labels and assignments too and would refuse a harmless value. An ADR says where the rules live.
   - Done when: `AddedLinesStepTest` and `JobEnvironmentComposerTest` pass with no changed expectation; no second copy of the table, of the names or of the credential rule is left; a test seen failing first proves that the list of composed names holds every name `forUpstreamServer` can compose, so that a variable added there and not to the list fails.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
2. The member `env_values` of a record: `ServerTemplate` (`:34,45,153`), the closed lists and `validateArrays` of `ServerTemplateCatalogue` (`:72-75`, `:308-349`), and `server-template-v1.schema.json` with its pin (`ConfigFileKindPinTest.java:211-213`). It is a list of entries `name` and `value`, not an object: `JsonDocument` refuses a document whose object names a member twice (`:106`), so only a list lets a repeated name be refused at its entry while the record of the level below stays in force. It is required like `env` and may be empty; a record without it is refused (R13, no migration). Refused at the pointer of the entry: a name the runtime composes or sets (deliverable 1, compared without regard to case, because many programs read `https_proxy` as they read `HTTPS_PROXY`), whether or not `env` names it; a name that is repeated or stands in `env`; a credential variable; a variable that makes a program load code from outside the pin (below); a name outside the grammar of `env`; a value with a token of the pattern table, a value over the bound, and one with a control character. The detail of a refusal names the entry and the rule and never the value. `08-catalogue-records.adoc` states the form, the bounds and the comparison. The variables that load code are a closed list (operator, 2026-12-30), kept beside the names of deliverable 1 and compared without regard to case: every name that starts with `LD_`, `DYLD_` or `PYTHON`; `NODE_OPTIONS`, `NODE_PATH`; `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS`, `_JAVA_OPTIONS`, `CLASSPATH`; `RUBYOPT`, `RUBYLIB`, `GEM_HOME`, `GEM_PATH`; `PERL5OPT`, `PERL5LIB`, `PERLLIB`; `BASH_ENV`, `ZDOTDIR`. The pin covers the server's installation and not what such a variable names, so the check before a start would not see that code change. The name alone is refused, whatever the value: an operator sets a harmless option, such as a memory limit, in `argv`. `08-catalogue-records.adoc` states the list, the reason and its limit, that a variable missing from the list passes. The digest needs no code: `CatalogueLoader.digest` (`:540-549`) hashes every member. For a record the machine alone holds the loader answers `unknown_catalogue_record` (`:431-437`) and not `catalogue_record_invalid`: correct the sentence of the specification and leave the loader's rule.
   - Done when: tests seen failing first: each fixture record of `PM-WATCH-TOOL-34` but that of the redaction registry is refused with `catalogue_record_invalid` at the pointer of its entry, the record of the level below stays in force, and no refusal contains the value; `PM_MCP_JOB_TOKEN` and `https_proxy` are refused as names; every name of the list of variables that load code, one name per prefix and `node_options` are refused at the pointer of their entry; two records that differ in one fixed value have different digests, and `TemplateVerdict` reads `update_available` for an item pinned to the first. Matched controls: a record with an empty `env_values` and one with a harmless entry are valid; a documented example of the table is no secret; `NODE_ENV` and `JAVA_HOME` are no variables that load code. The parity test of the schema holds.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
3. A value that holds an exact value of the redaction registry is refused when the catalogue is loaded. The registry has no implementation in this repository; its values are handed in, as `SanityRun.Input.redactionValues` takes them (`pm-workflow`, `:399`). The load of the server templates takes them as a parameter without a default, so that no caller forgets them unnoticed; the refusal names the entry and not the value. An ADR settles that the check stands at the load and what follows from it: a value that enters the registry later refuses the record at the next load. The caller that hands the registry in is owed outside: add the row to `doc/plans/owed-outside.adoc`.
   - Done when: tests seen failing first: a fixed value equal to a registered value, and one that contains it, are refused with `catalogue_record_invalid` at the pointer of the entry, and neither the finding nor a log line contains the value. Matched controls: the same record loads without that registered value; an empty registered value refuses nothing. The owed row names the caller.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
4. The launch environment: `JobEnvironmentComposer.forUpstreamServer` takes the record's fixed values beside its allowlist, and `UpstreamServerLauncher` (`:278`) passes them. The server gets the runtime's variables `env` names and the fixed values, and nothing else. The composer refuses a fixed value whose name the runtime composes or that loads code, as it refuses a credential today, so that a record that reached it unchecked still cannot set one. A value that names a path adds nothing to the read or write set.
   - Done when: tests seen failing first: a launch from a valid record hands the server exactly the allowlisted variables and the fixed values, read from the environment of the fixture process; a composer called with a fixed `PATH`, `HTTPS_PROXY` or `NODE_OPTIONS` throws and nothing is spawned; the confinement of a record with a fixed path equals that of the same record without it. Matched control: a record with an empty `env_values` starts with the environment it has today. The _Remaining_ of `PM-WATCH-TOOL-34` names nothing of this plan as open.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
5. The member `licence` of a record (operator, 2026-12-30): the runtime has no text of a local server that names its licence, so the template states it, and an unattended update compares it (PLAN-KIT-21 deliverable 4). It is required and may be `null`, which means not stated. An object has the members of the registry's licence (`name`, `notice`, `reserved_name`) and `read_from` with the closed values `artefact` and `source_repository` (`kits/02-intake.adoc#kit-licence`). Like every member it is operator-only and enters the digest, so a changed licence alone makes an item `update_available`. `ServerTemplate`, the validator, the schema and its pin change with deliverable 2; `08-catalogue-records.adoc` gets the row and says that whoever changes the version of a record states its licence anew, because the runtime cannot see a licence that was forgotten. The comparison and the registry are not here.
   - Done when: tests seen failing first: a record with a licence of each `read_from` and one with `null` are valid and read back; a record without the member, one with another `read_from`, one without a `name` and one with an unknown member are refused at their pointer; two records that differ in the licence alone have different digests. The parity test of the schema holds; the specification has the row.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (one ADR per decision, next free number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double (EasyMock).
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- `pm-core` depends on `pm-api` alone: the rules move down, nothing of `pm-runtime` or `pm-workflow` is reached from there.
- Owed outside: the caller that hands the redaction registry to the load (`plan-marshall-mcp`).

## Claim Labels

- OBSERVED: `ServerTemplate` has nine components and none for a fixed value; `MEMBERS` and `REQUIRED` of `ServerTemplateCatalogue` (`:72-75`) neither.
- OBSERVED: `isCredential` answers false for `PM_MCP_JOB_ID` and `PM_MCP_JOB_TOKEN` (`JobEnvironmentComposer.java:419-421`), so the credential rule alone would admit both as fixed names.
- OBSERVED: `forUpstreamServer` has one caller in the main sources, `UpstreamServerLauncher.java:278`.
- OBSERVED: no main source of this repository loads the server template catalogue; `UpstreamServerLauncher` is handed one.
- OBSERVED: the shipped resource `server-templates.json` is the release level; a machine record replaces a member as a whole (`CatalogueLoader`, merge mode `PATCH`), so a machine's `env_values` replaces the release's list and does not add to it.
- HYPOTHESIS: `PROVIDER_PREFIXES` and `DOCUMENTED_EXAMPLES`, both public, have no user in another repository — confirm/refute at `plan-marshall-mcp` (verify-at-outline)
- OBSERVED: `env` is no second way in for a variable that loads code: `forUpstreamServer` hands out only the variables it composes itself (`:170-199`), so such a name in `env` passes nothing.
- OBSERVED: `ProfileValidator` (`:298-300`, `:1661`) refuses `NODE_OPTIONS`, `JAVA_TOOL_OPTIONS` and the prefixes `LD_`, `DYLD_` and `PYTHON` in a harness profile. It keeps its own shorter list here: PLAN-CL-123 of `pm-mcp-core-closure` changes that file, and what a profile refuses is not decided by this plan.
- No question is open.

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/CredentialShapes.java`, `pm-core/src/test/java/de/planmarshall/core/service/CredentialShapesTest.java` (names and package are the plan's)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/RuntimeVariables.java`, `pm-core/src/test/java/de/planmarshall/core/service/RuntimeVariablesTest.java` (names and package are the plan's)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/catalogue/ServerTemplate.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/catalogue/ServerTemplateCatalogue.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/catalogue/server-template-v1.schema.json`
- HYPOTHESIS: `pm-core/src/main/resources/catalogues/server-templates.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/catalogue/ServerTemplateCatalogueTest.java`, `pm-core/src/test/java/de/planmarshall/core/catalogue/TemplateVerdictTest.java`
- OBSERVED: `pm-core/src/test/resources/de/planmarshall/core/catalogue/server-templates/`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobEnvironmentComposer.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobEnvironmentComposerTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerLauncher.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/upstream/`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/AddedLinesStep.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/sanity/AddedLinesStepTest.java`
- OBSERVED: `pm-core/doc/adr/core-catalogue/`
- HYPOTHESIS: `pm-core/doc/adr/core-service/`, `pm-runtime/doc/adr/runtime-job/`
- OBSERVED: `pm-core/doc/developer/core-catalogue.adoc`
- HYPOTHESIS: `pm-core/doc/developer/core-service.adoc` [append]
- OBSERVED: `pm-runtime/doc/developer/runtime-job.adoc` [append]
- HYPOTHESIS: `pm-runtime/doc/developer/runtime-upstream.adoc` [append]
- OBSERVED: `pm-workflow/doc/developer/workflow-sanity.adoc` [append]
- OBSERVED: `doc/implementation-watch/kits.adoc` [append], `doc/implementation-watch/phase-workflows.adoc` [append]
- OBSERVED: `doc/specification/domain-extensions/08-catalogue-records.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-20
- Overlaps with (read 2026-12-30): PLAN-KIT-20 changes the launcher, its tests and the schema first, which is why this plan waits for it. PLAN-CL-125 of `pm-mcp-core-closure` (staged) changes `JobEnvironmentComposer` and perhaps `UpstreamServerLauncher`: one after the other, in either order. PLAN-CL-122 shares `core-catalogue.adoc` and the pins of `pm-core`, PLAN-CL-124 `workflow-sanity.adoc` and the pins, PLAN-AR-38 of `pm-mcp-core-architecture` `08-catalogue-records.adoc` and the pins, PLAN-KIT-21 the pins and `kits.adoc`.
- Adjacent to: PLAN-KIT-21 waits for this plan, because its deliverable 4 compares the licence of deliverable 5. The cap of 5 deliverables is reached.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-22-fixed-environment-values-of-a-server-template.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.
