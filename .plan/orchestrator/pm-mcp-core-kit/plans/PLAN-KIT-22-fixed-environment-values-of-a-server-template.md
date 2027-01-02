# PLAN-KIT-22: Fixed environment values of a server template

epic: pm-mcp-core-kit
workstream: WS-08

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

## Objective

A record of the catalogue of local server templates can fix a value for a variable of the server's own (`env_values`), and such a value never replaces a variable of the runtime and never carries a secret. The record also states the licence of its server (deliverable 5), and four leftovers of PLAN-KIT-20 at the same launcher are closed (deliverable 6). Source: item 1 of the message `tools-and-sandboxes-ingestion-2026-12-29-001` (documents landed as #1355). The rules are stated in `domain-extensions/08-catalogue-records.adoc#server-template-environment` and `job-runtime/01-pipeline-and-subprocesses.adoc#local-upstream-servers`, and nowhere here; the watch is `PM-WATCH-TOOL-34`.

## Deliverables

1. The rules a fixed value is checked against have one home in `pm-core`, because the validator of a template lives there and two of them live above it today. (a) The names of the variables the runtime composes itself or sets for a launch: they stand inline in `JobEnvironmentComposer.forUpstreamServer` (`:170-199`) and `locale` (`:382-394`): `PATH`, `HOME`, `USER`, `LOGNAME`, `LANG`, `LC_ALL` and every other `LC_` name, `TMPDIR`, `HTTPS_PROXY`, `HTTP_PROXY`, `NO_PROXY`, and `PM_MCP_JOB_ID` and `PM_MCP_JOB_TOKEN` of a job. (b) `JobEnvironmentComposer.isCredential` (`:418-428`). (c) The compiled credential pattern table of `AddedLinesStep` in `pm-workflow` (`PROVIDER_PREFIXES`, `DOCUMENTED_EXAMPLES`, the header of a PEM private key, `:125-175`). The two callers use the moved rules and behave as before. `SecretRedactor` of `pm-core` is no replacement for (c): it masks labels and assignments too and would refuse a harmless value. An ADR says where the rules live.
   - Done when: `AddedLinesStepTest` and `JobEnvironmentComposerTest` pass with no changed expectation (only the names they reach the moved rules by may change); no second copy of the table, of the names or of the credential rule is left in `JobEnvironmentComposer` and `AddedLinesStep` (`ProfileValidator`, `EnrolmentPolicy` and `SecretRedactor` keep lists of their own, which serve other rules; they are not touched); a test seen failing first proves that the list of composed names holds every name `forUpstreamServer` can compose, so that a variable added there and not to the list fails.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
2. The member `env_values` of a record: `ServerTemplate` (`:34,45,153`), the closed lists and `validateArrays` of `ServerTemplateCatalogue` (`:72-75`, `:308-349`), and `server-template-v1.schema.json` with its pin (`ConfigFileKindPinTest.java:247-249`), which becomes `Pin.unversionedChanged` and names the ADR. It is a list of entries `name` and `value`, not an object: `JsonDocument` refuses a document whose object names a member twice (`:106`), so only a list lets a repeated name be refused at its entry while the record of the level below stays in force. It is required like `env` and may be empty; a record without it is refused (R13, no migration). Refused at the pointer of the entry: a name the runtime composes or sets (deliverable 1, compared without regard to case, because many programs read `https_proxy` as they read `HTTPS_PROXY`), whether or not `env` names it; a name that is repeated or stands in `env`; a credential variable, compared without regard to case as well, here alone (`isCredential` itself keeps its comparison); a variable that makes a program load code from outside the pin (below); a name outside the grammar of `env`; a value with a token of the pattern table, a value over the bound, and one with a control character. The detail of a refusal names the entry and the rule and never the value. `08-catalogue-records.adoc` states the form, the bounds and the comparison. The variables that load code are a closed list (operator, 2026-12-30), kept beside the names of deliverable 1 and compared without regard to case: every name that starts with `LD_`, `DYLD_` or `PYTHON`; `NODE_OPTIONS`, `NODE_PATH`; `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS`, `_JAVA_OPTIONS`, `CLASSPATH`; `RUBYOPT`, `RUBYLIB`, `GEM_HOME`, `GEM_PATH`; `PERL5OPT`, `PERL5LIB`, `PERLLIB`; `BASH_ENV`, `ZDOTDIR`. The pin covers the server's installation and not what such a variable names, so the check before a start would not see that code change. The name alone is refused, whatever the value: an operator sets a harmless option, such as a memory limit, in `argv`. `08-catalogue-records.adoc` states the list, the reason and its limit, that a variable missing from the list passes. The digest needs no code: `CatalogueLoader.digest` (`:562-571`) hashes every member. For a record the machine alone holds the loader answers `unknown_catalogue_record` (`:442-446`) and not `catalogue_record_invalid`: correct the sentence of the specification and leave the loader's rule.
   - Done when: tests seen failing first: each fixture record of `PM-WATCH-TOOL-34` but that of the redaction registry is refused with `catalogue_record_invalid` at the pointer of its entry, the record of the level below stays in force, and no refusal contains the value; `PM_MCP_JOB_TOKEN` and `https_proxy` are refused as names; every name of the list of variables that load code, one name per prefix and `node_options` are refused at the pointer of their entry; two records that differ in one fixed value have different digests, and `TemplateVerdict` reads `update_available` for an item pinned to the first. Matched controls: a record with an empty `env_values` and one with a harmless entry are valid; a documented example of the table is no secret; `NODE_ENV` and `JAVA_HOME` are no variables that load code. The parity test of the schema holds.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
3. A value that holds an exact value of the redaction registry is refused when the catalogue is loaded. The registry has no implementation in this repository; its values are handed in, as `SanityRun.Input.redactionValues` takes them (`pm-workflow`, `:399`). The load of the server templates takes them as a parameter without a default, so that no caller forgets them unnoticed, and they go into the descriptor of the catalogue: `CatalogueChange` validates with that descriptor (`:289`), so an operator's change that the next load would refuse is refused as well; the refusal names the entry and not the value. An ADR settles that the check stands at the load and what follows from it: a value that enters the registry later refuses the record at the next load. The caller that hands the registry in is owed outside: add the row to `doc/plans/owed-outside.adoc`.
   - Done when: tests seen failing first: a fixed value equal to a registered value, and one that contains it, are refused with `catalogue_record_invalid` at the pointer of the entry, and neither the finding nor a log line contains the value. An operator's change that brings a registered value is refused and writes nothing. Matched controls: the same record loads without that registered value; an empty registered value refuses nothing. The owed row names the caller.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
4. The launch environment: `JobEnvironmentComposer.forUpstreamServer` takes the record's fixed values beside its allowlist, and `UpstreamServerLauncher` (`:338`) passes them. The server gets the runtime's variables `env` names and the fixed values, and nothing else. The composer refuses a fixed value whose name the runtime composes or that loads code, as it refuses a credential today, so that a record that reached it unchecked still cannot set one. A value that names a path adds nothing to the read or write set.
   - Done when: tests seen failing first: a launch from a valid record hands the server exactly the allowlisted variables and the fixed values, read from the environment of the fixture process; a composer called with a fixed `PATH`, `HTTPS_PROXY` or `NODE_OPTIONS` throws and nothing is spawned; the confinement of a record with a fixed path equals that of the same record without it. Matched control: a record with an empty `env_values` starts with the environment it has today. The _Remaining_ of `PM-WATCH-TOOL-34` names nothing of this plan as open.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
5. The member `licence` of a record (operator, 2026-12-30): the runtime has no text of a local server that names its licence, so the template states it, and an unattended update compares it (PLAN-KIT-24 deliverable 3). It is required and may be `null`, which means not stated. An object has the members of the registry's licence (`name`, `notice`, `reserved_name`) and `read_from` with the closed values `artefact` and `source_repository` (`kits/02-intake.adoc#kit-licence`), `LicenceReadFrom` of `core.kit` (PLAN-KIT-21). `KitLicence` is in `pm-runtime`, so the template has a record of its own in `pm-core`; its `name` may not be `null`, unlike the registry's, because the whole member says "not stated". Like every member it is operator-only and enters the digest, so a changed licence alone makes an item `update_available`. `ServerTemplate`, the validator, the schema and its pin change with deliverable 2; `08-catalogue-records.adoc` gets the row and says that whoever changes the version of a record states its licence anew, because the runtime cannot see a licence that was forgotten. The comparison and the registry are not here.
   - Done when: tests seen failing first: a record with a licence of each `read_from` and one with `null` are valid and read back; a record without the member, one with another `read_from`, one without a `name` and one with an unknown member are refused at their pointer; two records that differ in the licence alone have different digests. The parity test of the schema holds; the specification has the row.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. Leftovers of PLAN-KIT-20 (F1, F3, F8 and F12 of `.plan/orchestrator/pm-mcp-core-kit/landings/PLAN-KIT-20.md`), folded under the operator's leftovers rule. (a) An element of `argv` after the first that names a file only because the project or the worktree holds one of that name (`UpstreamServerLauncher.java:486-497`) refuses that start alone (operator, 2027-01-01): `program_unverified` as today and nothing is spawned, but `UpstreamProgramRefusal` is not told, so the item stays usable in every other project. The line is the element itself: a relative one depends on the working directory and never marks the item; an absolute one names the same file everywhere and marks it as before, as does everything about `argv[0]` and the digest. The absolute elements are checked first, so that the order of `argv` does not decide whether the item is marked. The message names the file and says that the project holds it. The sentences that say every `program_unverified` marks the item follow: `08-catalogue-records.adoc:206-209`, `kits/01-items-and-registry.adoc:70`, `job-runtime/01-pipeline-and-subprocesses.adoc:203`, `store-schemas/12-machine-stores.adoc:160`, `runtime-kit.adoc:534-535` with ADR `runtime-kit/023`, the watch in `doc/implementation-watch/job-runtime.adoc:214`; an ADR records the decision and its cost. (b) `UpstreamServerRegistry.killPending` (`:686-694`) ignores the answer of `endUnended` and names a process as terminated that outlived `SIGKILL`: count it as failed, as `UpstreamServerInstance` does since PLAN-KIT-20; `runtime-upstream.adoc` and ADR `runtime-upstream/008` are then true. (c) The constructors of `UpstreamServerLauncher` that take no `UpstreamProgramRefusal` use `NONE` (`:138,164,212`), so an assembly can forget the port unnoticed: the port becomes a parameter without a default, and a row in `doc/plans/owed-outside.adoc` names the wiring of `KitProgramRefusal`. (d) The three cases of `UpstreamProgramPinTest.sharedHomePrefixesRefused` (`:232`) pin a random digest and stay green without the rule: they assert the message of the shared directory.
   - Done when: tests seen failing first: a server whose `argv` holds `stdio` is refused in a project with a file `stdio`, nothing is spawned, its item stays `active`, and it starts in a project without that file; `argv` with such an element before an absolute file outside the pin marks the item. Matched controls: an absolute file outside the pin and a changed program mark the item `refused` as before; `node server.js` with a file of the project is refused and not started. Also seen failing first: a pending start and the leader of a failed end that outlive the wait after `SIGKILL` are named among the failed and not among the terminated; the cases of (d) fail where the rule for shared prefixes is taken out of the launcher. Matched control: a pending process that exits is named as terminated. The owed row names the wiring; no constructor of the launcher is left that refuses a start and tells nobody.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (one ADR per decision, next free number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double (EasyMock).
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- `pm-core` depends on `pm-api` alone: the rules move down, nothing of `pm-runtime` or `pm-workflow` is reached from there.
- Owed outside: the caller that hands the redaction registry to the load (`plan-marshall-mcp`).

## Claim Labels

- OBSERVED: `ServerTemplate` has nine components and none for a fixed value; `MEMBERS` and `REQUIRED` of `ServerTemplateCatalogue` (`:72-75`) neither.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: ServerTemplate.java:44-46; ServerTemplateCatalogue.java:72-75
- OBSERVED: `isCredential` answers false for `PM_MCP_JOB_ID` and `PM_MCP_JOB_TOKEN` (`JobEnvironmentComposer.java:419-421`), so the credential rule alone would admit both as fixed names.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: JobEnvironmentComposer.java:419-421
- OBSERVED: `forUpstreamServer` has one caller in the main sources, `UpstreamServerLauncher.java:338`.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: one main caller, UpstreamServerLauncher.java:338
- OBSERVED: no main source of this repository loads the server template catalogue; `UpstreamServerLauncher` is handed one.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: no main caller of ServerTemplateCatalogue.load
- OBSERVED: the shipped resource `server-templates.json` is the release level; a machine record replaces a member as a whole (`CatalogueLoader`, merge mode `PATCH`), so a machine's `env_values` replaces the release's list and does not add to it.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: ServerTemplateCatalogue.java:107; server-templates.json holds no record
- HYPOTHESIS: `PROVIDER_PREFIXES` and `DOCUMENTED_EXAMPLES`, both public, have no user in another repository — confirm/refute at `plan-marshall-mcp` (verify-at-outline)
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: no use on origin/main of plan-marshall-mcp 96abd43 and pm-mcp-clients 20f115c6e as last fetched
- OBSERVED: `env` is no second way in for a variable that loads code: `forUpstreamServer` hands out only the variables it composes itself (`:170-199`), so such a name in `env` passes nothing.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: JobEnvironmentComposer.java:174-196
- OBSERVED: `ProfileValidator` (`:305-308`, `:1831-1834`) refuses `NODE_OPTIONS`, `JAVA_TOOL_OPTIONS` and the prefixes `LD_`, `DYLD_` and `PYTHON` in a harness profile. It keeps its own shorter list here: PLAN-CL-123 of `pm-mcp-core-closure` (#1393) changed that file and left the list, and what a profile refuses is not decided by this plan.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: ProfileValidator.java:305-308,1831-1834
- No question is open. F1 of PLAN-KIT-20 was answered by the operator on 2027-01-01 (deliverable 6 (a)).
  - verdict: unverifiable | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: a statement that no question is open

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/CredentialShapes.java`, `pm-core/src/test/java/de/planmarshall/core/service/CredentialShapesTest.java` (names and package are the plan's)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/RuntimeVariables.java`, `pm-core/src/test/java/de/planmarshall/core/service/RuntimeVariablesTest.java` (names and package are the plan's)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/catalogue/ServerTemplate.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/catalogue/ServerTemplateCatalogue.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/catalogue/server-template-v1.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/catalogue/ServerTemplateCatalogueTest.java`, `pm-core/src/test/java/de/planmarshall/core/catalogue/TemplateVerdictTest.java`
- OBSERVED: `pm-core/src/test/resources/de/planmarshall/core/catalogue/server-templates/`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobEnvironmentComposer.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobEnvironmentComposerTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerLauncher.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/upstream/`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerRegistry.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamProgramRefusal.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamRefusal.java` (deliverable 6)
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-upstream/` (deliverable 6)
- OBSERVED: `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc` [append]
- OBSERVED: `doc/specification/kits/01-items-and-registry.adoc` [append], `doc/specification/store-schemas/12-machine-stores.adoc` [append]
- OBSERVED: `pm-runtime/doc/developer/runtime-kit.adoc` [append], `pm-runtime/doc/adr/runtime-kit/`
- OBSERVED: `doc/implementation-watch/job-runtime.adoc` [append]
- OBSERVED: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc` (a line of `UpstreamServerLauncher` is cited there and moves)
- HYPOTHESIS: `pm-core/src/test/resources/generated-builder-refusal-exceptions.txt`, `pm-core/src/test/resources/generated-builder-null-placeholders.txt` (deliverable 5: the licence has four components)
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

- Depends on: PLAN-KIT-20, PLAN-KIT-21
- Runs beside (read 2027-01-02): no production source is shared with PLAN-CL-124 (#1389, #1390), PLAN-SE-10 (#1395), PLAN-AR-42 (#1399), PLAN-CL-121 (#1400) and PLAN-CL-127; shared are registers (`ConfigFileKindPinTest.java` of `pm-core`, where the pins of #1389 stand on the lines beside this plan's, the table of ADR 035, `doc/Traceability.adoc`, `doc/plans/owed-outside.adoc`) and other sections of the same documents. Whoever merges second merges `main` in. `EnrolmentPolicy.java` stays out: #1389 changes it. #1389 calls `AddedLinesStep.redactedDisplayPath` and `redactedDigest`: both stay.
- Overlaps with (read 2027-01-02): PLAN-KIT-20 (#1374), PLAN-KIT-21 (#1391) and PLAN-AR-38 (#1392) have landed. PLAN-CL-125 of `pm-mcp-core-closure` (staged) changes `JobEnvironmentComposer` and perhaps `UpstreamServerLauncher`: one after the other, in either order.
- Adjacent to: PLAN-KIT-24 waits for this plan, because its deliverable 3 compares the licence of deliverable 5. PLAN-KIT-23 may run beside it.
- Size: 6 deliverables, the soft cap of 2026-12-30; 60 to 70 files, below the limit of 100 that would split it.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-22-fixed-environment-values-of-a-server-template.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.
