# PLAN-V2-231: The schema files of pm-runtime that no parity test reads are pinned by one structural test, the credential file's disagreement with its writer is a named deviation, and the decision to keep them is on record

epic: pm-mcp-core-m2-m4-v2
workstream: WS-12
origin: item 123(d) of PLAN-V2-217's "Remaining after this plan" (`plans/PLAN-V2-217-test-residue-closeout.md:158`: "The 7 unread `runtime` schema files ... the orchestrator decides which plan implements those stores ... or whether the schema files are retired"), analysed on 2026-11-30 at `origin/main` `e58c761a`; staged on the operator's word of 2026-11-30 ("Stage the cleanup"). WS-12 (schema files) fits better than WS-11 (where PLAN-V2-217 sits): the subject is the schema files and their placement, ADR 018's case. Two new test classes and documents; no production code changes.
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-231-runtime-schema-files-without-a-reader.md` and is queued as one row file, `queue/PLAN-V2-231.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R18, R19, R20. (R12: no log message; R13: no stored format changes; R10: no test here reads a specification and the plan edits none; R11: an amendment takes no number; R17 is lifted.)

Plan parameters: R06: developer documentation `pm-runtime/doc/developer/runtime-credentials.adoc`; ADR directory `doc/adr/` (repository scope: the amendment of ADR 018, see deliverable 2); layout WS-12. R12: none.

**Read the skills first (R20).** `java-core`, `junit-core` of `pm-dev-java`, `cui-testing` of `pm-dev-java-cui` and `ref-asciidoc` of `pm-documents`; say in the first progress note which you read.

## Objective

`pm-runtime` ships 14 schema files; no production class reads any, and five are read by a parity test. Nine are read by nothing here: eight have neither codec nor test, and `credential-file.schema.json` has a writer (`FileSecretStore`) whose format disagrees with it, with no test that says so (the ledger's "7 unread files" misses two files). This plan guards the nine: one structural test whose table is derived from the directory, so a new schema file cannot go unlisted and a file that gains a parity test must leave the table; the credential file's disagreement pinned as a named deviation; the decision and its owners written into ADR 018. No codec, validator, dependency or retirement.

Settled (not reopened): the operator's words of 2026-11-30 ("Stage the cleanup") and 2026-11-28 (PLAN-V2-217's origin: a leftover goes into a regular staged plan); the epic decision of 2026-11-08 (`epic.md:46`): "the schema files serve the tests; no run-time validation of a stored record; `networknt` stays test-scope". Decided at staging (above 75%): the credential-file disagreement is pinned, not removed (`FileSecretStore` is unchanged until the PM-CRED-3 operator verbs exist).

## Deliverables

All references are read at `e58c761a` and re-read at the head of `main` before editing; name the commit of any merge that settled one.

1. **The structural test of the unread files and the credential-file deviation pin (failing test first, R10 spirit).** Two NEW test classes in `pm-runtime`, assertion messages of 20 to 60 characters, no new dependency (`SchemaResource` of `pm-core:tests` is on the classpath already, ADR 016). (a) `UnreadRuntimeSchemaFilesTest` in package `de.planmarshall.runtime.testing`, modelled on `pm-core`'s `UnreadSchemaFilesTest` (checks of `:84` parse, `:92` required names, `:130` local references, `:164` unique ids). A constant set `TESTED` names, by resource path, the five files a parity test reads (`machine-config`, `harnesses`, `credential-store-move`, `launch-report`, and `project-script-input-v1`, whose test pins two members only and is PLAN-V2-217 D5(c)'s, not touched here). A table `UNREAD` lists the other nine, each with its owner and specification line as plain contract data (a named plan, a roadmap item, an owner outside this repository, or "none yet"). The table is DERIVED: the directory listing of the 14 files minus `TESTED` must equal the keys of `UNREAD`; each `TESTED` file name must occur in a test class other than this one under `src/test/java` and no `UNREAD` name may, so the plan that builds a reader moves its file out of the table (the failure message says so). Per `UNREAD` file: the text parses through `SchemaResource.parse` (duplicate members refused); every `required` name is declared in the `properties` of its own schema object OR of an enclosing schema object (the `pm-core` rule, own `properties` only, would flag `credential-file.schema.json:38`); every local `$ref` resolves; `$id` is an `https` URI, unique across all 14 files; the top-level object is closed (`additionalProperties: false`); and `format_version` is `const: 1` and a top-level `required` member wherever the file declares it (R13; `log-parser-facts-v1` declares none, being the sub-document `facts` of the output, and its row says so). A matched control runs the same checks over deliberately broken documents (a duplicate member, an undeclared `required` name, a dangling `$ref`, `const: 2`, an open top-level object) and requires each to be reported. (b) `CredentialFileSchemaDeviationTest` in package `de.planmarshall.runtime.credentials` pins the deviation by name: the schema requires `credential_key`, `url`, `auth_type`, `written_at`, `verified_at`, which the slice's file lacks, and the slice writes `value`, which the schema does not declare. The written members come from a file `FileSecretStore.put` writes into a `@TempDir` (secret from `Generators`), the required and declared members from the schema; both differences are asserted equal to named constants `NOT_YET_WRITTEN` and `UNDECLARED_IN_SCHEMA`, the owner (the PM-CRED-3 operator verbs) in the display name, so the pin fails when either side changes alone. A matched control over a written set equal to the required set requires an empty difference.
   - Skills: pm-dev-java:junit-core, pm-dev-java:java-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
2. **The decision on record (documents only).** (a) Amend `doc/adr/018-placement-of-schema-files-without-a-codec-of-their-own.adoc` (its Date section carries earlier amendments): the runtime's schema files that no codec and no parity test read stay until their owner builds the codec and writes the parity test beside the file (the rule of its Consequences, `:90-97`, extended from `pm-core` and `pm-workflow`); name `UnreadRuntimeSchemaFilesTest` as what pins them; state the record whose codec lies outside this repository (`start/runtime.schema.json`) by the answer to the question below; state the credential-file deviation, its pin and owner; point to the decision of 2026-11-08 (`doc/implementation-watch/store-schemas.adoc:835-836`) that no run-time validator reads them. One amendment, no new ADR; the index line in `doc/adr/README.adoc` follows (R19). (b) `pm-runtime/doc/developer/runtime-credentials.adoc` (the `FileSecretStore` paragraph near `:309`): the slice's file is `{"format_version":1,"value":"<secret>"}`, narrower than `credential-file.schema.json`; `CredentialFileSchemaDeviationTest` pins the difference; the PM-CRED-3 verbs extend it. (c) REPORTED, NOT EDITED: `doc/specification/domain-extensions/05-recipes-and-extension-points.adoc:135` and `:144` say the two project-script schema files lie "beside the project-script codec of `de.planmarshall.runtime.job`"; that codec does not exist. The specification is the operator's to change: the landing reports both lines as a lead (soften to the present tense, or leave until the job type is built), and `12-machine-stores.adoc:193` ("beside the runtime lifecycle that writes it") likewise, as the writer of `runtime.json` is the assembly.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Ask at refine (R07), one question: where does a schema whose codec lies outside this repository belong (`start/runtime.schema.json`)?** (A) Keep the file here, in the table, with a "codec elsewhere" clause in ADR 018 (writer in the assembly, reader in the client binary, the specification includes the file, this repository's test pins its structure): recommended, confidence 70%. (B) Move or retire the file: the file set changes (the file, the `include::` at `12-machine-stores.adoc:197`, the table). Not settled at staging (70% is below the 75% line); the lane asks at refine; the surface below is that of (A).

**Owed outside this plan, reported and not created:** the assembly's writers of `upgrade`, `login-environment`, `host-tools`, `web-devices` and `install-records` are unconfirmed (only `runtime.json` was found).

**Done when** (against `origin/main` `e58c761a`): at `e58c761a` neither test class exists; the first run of the completeness check with an empty table fails and names the nine files (new behaviour), and holds after the table lists them; the 14-file listing minus `TESTED` equals the nine table keys and no table file name occurs in another test class (holds at `e58c761a`); each matched control reports its broken document and the credential-file control an empty difference; the pin asserts the five required members the slice does not write and `value` as the one undeclared member (holds at `e58c761a`); ADR 018 names `UnreadRuntimeSchemaFilesTest` and the guide names the pin; the landing message names the leads of deliverable 2(c) with their lines and the answer to the question; `verify -Ppre-commit` (rewrites reviewed; those of a file that is not this plan's not shipped) and `test -pl pm-runtime -am` are green, targeted `-Dtest` where a full verify exceeds the host's budget; the open Sonar issues of the pull request are fixed or dismissed with a reason.

## Standing Constraints

- **Read every cited line at the head first** (the lines are those of `e58c761a`).
- **Tests first** (R10 spirit): the completeness check fails against an empty table before the table is filled, with the run id in the progress note.
- **Work to the Done-when.** Do not stop to ask which part to continue with; the one question above is asked once, at refine.
- **Every carried item gets an outcome** in the landing message: adopted, split off to a NAMED existing plan, or dropped, each with its reason.
- **Not this plan's work:** a run-time validator or any dependency or plugin; a codec or reader for any file; retiring a file (every file has a requirement behind it, the specification includes each by `include::`); the comments naming "the work package `runtime-schema-validation`" and `ProjectScriptInputSchemaParityTest` (PLAN-V2-217 D5(a), D5(c)); changing `FileSecretStore`, its tests or any schema file; PLAN-V2-146's question on the source of the login environment (the table only names it as owner).
- **No new ADR, no more than 100 files per pull request.**
- Sonar (R18): an open finding is fixed in a pushed commit, or dismissed only on the operator's selection through `sonar_rest transition`; the lane never records a dismissal of its own, and an `undecidable` read blocks the merge gate.

## Claim Labels

All lines read at `e58c761a` on 2026-11-30, except the HYPOTHESIS items.

- OBSERVED: 14 `*.schema.json` files lie below `pm-runtime/src/main/resources/de/planmarshall/runtime/` (`config` 1, `credentials` 2, `job` 4, `launch` 3, `security` 1, `start` 3)
- OBSERVED: no production class of `pm-runtime` reads a schema file (`git grep "schema\.json" -- pm-runtime/src/main/java` finds only `LaunchComposer.java:63`, the job file name `result-schema.json`)
- OBSERVED: five files are named by a parity test: `MachineConfigurationSchemaParityTest.java:41`, `HarnessEnrolmentSchemaParityTest.java:56`, `CredentialStoreMoveRecordParityTest.java:50`, `LaunchReportSchemaParityTest.java:41`, `ProjectScriptInputSchemaParityTest.java:35`; the other nine file names occur in no test of `pm-runtime`, `pm-core` or `pm-workflow` (`git grep` of the nine names)
- OBSERVED: `ProjectScriptInputSchemaParityTest` pins only `worker_kind` and `format_version` (`:40-56`) and says "No class writes this payload at the head" (`:28-29`)
- OBSERVED: `credential-file.schema.json` requires six members and is closed (`:6-7`); its third `allOf` branch requires `client_id`, `private_key`, `refresh_token` with a `properties` object that holds `credential_key` only (`:38`); it declares no member `value`
- OBSERVED: `FileSecretStore` writes `{"format_version":1,"value":"<secret>"}` (`:222-224`), refuses any other member (`:243`), and says the full schema "extends it with the operator verbs" of PM-CRED-3 (`:39-41`); the constructor and `put` are public (`:65`, `:75`); `FileSecretStoreTest.java:89,317` pin the written bytes and a file with `url` as invalid, and no test relates the file to `credential-file.schema.json`
- OBSERVED: the specification says the credential file has a closed schema and refuses an undeclared field (`doc/specification/store-schemas/12-machine-stores.adoc:157,159`) and includes the full schema (`:163-170`)
- OBSERVED: the nine are specified at `12-machine-stores.adoc` `:110-121` (`host-tools`), `:179-188` (`install-records`), `:190-198` (`runtime`; "beside the runtime lifecycle that writes it" is `:193`, the `include::` `:197`), `:200-208` (`upgrade`), `:210-218` (`login-environment`), `:247-256` (`web-devices`), and at `domain-extensions/05-recipes-and-extension-points.adoc` `:144,:148` (`project-script-output-v1`), `:154-159` (`log-parser-facts-v1`); `:135` and `:144` name a project-script codec "of `de.planmarshall.runtime.job`" and no such codec exists
- OBSERVED: this repository only deletes `state/runtime.json` (`RuntimeDrain.java:41`, `StartupSequence.java:31`)
- OBSERVED: the owner "the work package `runtime-schema-validation`" in `MachineConfigurationSchemaParityTest.java:204-209` and `HarnessEnrolmentSchemaParityTest.java:162-165` is no plan but the epic decision of 2026-11-08 (`epic.md:46`, `doc/implementation-watch/store-schemas.adoc:835-836`); PLAN-V2-217 D5(a) owns those comments (`plans/PLAN-V2-217-test-residue-closeout.md:41`), and its `:80` ("a content search finds no reader of them") is false for `credential-file`
- OBSERVED: PLAN-V2-146 deliverable 4 says "`login-environment.schema.json` exists and no reader does" (`plans/PLAN-V2-146-worker-read-set-and-confined-probes.md:45`) and declares that file in its surface (`:88`)
- OBSERVED: precedent `pm-core/src/test/java/de/planmarshall/core/store/UnreadSchemaFilesTest.java` (parse `:84`, required `:92`/`:104`, refs `:130`, ids `:164`), whose required-names rule reads only the object's own `properties`; ADR 018 `:90-97` (the package that builds the codec writes it beside the file and adds the parity test; the file stays); the named-deviation precedent `pm-core/src/test/java/de/planmarshall/core/profile/HarnessProfileSchemaParityTest.java:55,117`; `Lsp4jNativeMetadataTest.java:60` of `pm-runtime` reads `src/main/resources` through `Path.of`
- HYPOTHESIS: the writer of `runtime.json` is `SocketBinding.writeRecord` (`plan-marshall-mcp`, `pm-mcp-server/.../runtime/SocketBinding.java:91`) and its reader `RuntimeRecord` (`pm-mcp-clients`, `pm-api/.../runtime/RuntimeRecord.java:25`): read in local sibling checkouts, not at their `origin/main` — confirm/refute there (verify-at-outline)
- HYPOTHESIS: the roadmap owners are `roadmap.adoc:438` (credential provider with the `pm-operator credentials` verbs), `:443` (the `project_script` job type) and `:763` (the device store) of `plan-marshall-documentation`, whose local checkout lags: fetch `origin/main` and re-read before the table names them (verify-at-outline)
- HYPOTHESIS: no writer of `upgrade`, `login-environment`, `host-tools`, `web-devices` or `install-records` exists in the assembly (an asserted absence): confirm/refute by `git grep` in `plan-marshall-mcp` and `pm-mcp-clients` (verify-at-outline); the table says "none yet" until then
- Verify-first clause: if a merge since `e58c761a` added a reader, a parity test or a schema file below the directory, the table and the nine shrink or grow to what is true at the head, and the landing message says so.

## Expected Surface

- OBSERVED: `doc/adr/018-placement-of-schema-files-without-a-codec-of-their-own.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-credentials.adoc`
- NEW, the first of two test classes of deliverable 1 (the package testing exists): `pm-runtime/src/test/java/de/planmarshall/runtime/testing/UnreadRuntimeSchemaFilesTest.java`
- NEW, the second (the package credentials exists): `pm-runtime/src/test/java/de/planmarshall/runtime/credentials/CredentialFileSchemaDeviationTest.java`

Not surface (R19): `doc/adr/README.adoc`, `doc/plans/README.adoc`, `doc/Traceability.adoc`. Read only and edited by no deliverable: the 14 schema files and the five parity tests named in the claims, the class FileSecretStore and its test, and the specification parts the leads name (the machine-stores part and the domain-extensions recipes part), which are reported and not edited. Under answer (B) of the question, the surface gains the machine-stores specification part and the deleted or moved file runtime.schema.json.

## Dependencies and Sequencing

- Depends on: none. PLAN-V2-217 (staged) touches no file of this plan: its D5(a) and D5(c) edit comments and a constant in three parity tests this plan only names, and its scan guard binds the new assertion messages (20 to 60 characters).
- Overlaps with: PLAN-V2-125 (staged) names `doc/adr/018-placement-of-schema-files-without-a-codec-of-their-own.adoc` in its surface: whichever lands second rebases the amendment. PLAN-V2-146 (staged) declares `login-environment.schema.json` in its surface and owns its reader: if its parity test lands first, this plan's completeness check requires the entry to leave the table; if this plan lands first, the reader's plan moves the entry in its own pull request. PLAN-V2-149 (staged) names `launch-report.schema.json` and `12-machine-stores.adoc`: this plan edits neither, except under answer (B).
- Adjacent to: PLAN-V2-205 (edits `FileSecretStoreTest`, which the pin does not use), PLAN-V2-161 (names `machine-config.schema.json`, a tested file); the ledger text of PLAN-V2-217 `:80` and `:158` is the orchestrator's to correct, not surface.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-231-runtime-schema-files-without-a-reader.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
