# PLAN-KIT-20: A registered item is refused when it is no longer what was checked

epic: pm-mcp-core-kit
workstream: WS-08

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13, R24) are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

## Objective

An item of the kit is checked once, at its intake. This plan takes it out of use when it is no longer what was checked: a skill whose files changed, a server that offers a recorded tool differently or no longer (`tools_changed`), and a local server whose program is not what its template pins (`program_unverified`). All three write one status, `refused`, which no production code writes today, and all three need one way back, a new intake. The refused items are counted among what needs the operator (`kit_refused`). Sources: deliverable 6 of PLAN-KIT-16 (operator, 2026-12-26), the messages `t3-code-ingestion-2026-12-28-001` and `agent-supply-chain-ingestion-2026-12-29-001` (decision 1); the cut is the operator's of 2026-12-29.

## Deliverables

1. The write of `refused` and the way back, once for all three reasons. `KitRegistryStore.changeStatus` (`:158-163`) goes through `withReplacing` (`:271-280`), which refuses with `replacement_invalid` where the item takes the place of a shipped one; `kits/01-items-and-registry.adoc:70` says such an item can be refused like every other and the shipped item is then in force again (`KitRegistry` does that by itself, `:85-92,189-192`). Build one write that sets `refused` with its reason under `locks/kit.lock` without that check, and only if the entry is still the one that was checked: a write that meets another revision reads again. An item that is already refused is not written again. The way back: `KitIntake` answers `pin_unchanged` (`:279-282`) without a look at the status, although `kits/02-intake.adoc:29` says a refused item always reaches the confirmation; the confirmation makes it `active`.
   - Done when: tests seen failing first: an item that replaces a shipped one becomes `refused` and the shipped one is offered again; a concurrent change of the entry keeps the other writer's entry; a second refusal leaves the revision; a refused skill and a refused server added again unchanged reach the confirmation and end `active`. Matched controls: an unchanged `active` server is still `pin_unchanged`; the operator's replacement of a shipped item by an unusable one is still `replacement_invalid`. `KitRegistryStoreTest.replacingItemStaysValid` (`:327`), which pins the old answer, says the new one.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
2. A registered skill becomes `refused` on the read that refuses it (operator 2026-12-26; findings `pm-mcp-core-closure-002` and `doc-review-2026-12-25-001`, `doc/specification/kits/01-items-and-registry.adoc:63,70`, `store-schemas/12-machine-stores.adoc:151`): `KitRegistryStore.changeStatus` can write the state, no production code does. Build the read of a registered skill in `runtime.kit`: it compares the files in the machine skill directory with the recorded digests and applies the level 1 rules of the running release, answers the skill or the refusal with its reason, and on a refusal writes the status under `locks/kit.lock`. The checks in this repository are those of `KitLevelOne` (bounds, ingestion, links); the rule checker is the port `SkillRules`, whose adapter is owed. The caller that serves `skill://pm/ext/` has no owed row yet: add it. Reuse `KitLevelOne.read` and `check`, the comparison of `CheckoutSkills.sameContent`, `KitIntakeRecorder.skillDirectory` and the reasons of `KitLevelOneReport`. Settle in an ADR: (a) a write that meets another revision reads again and writes only if the entry still has the digests that were refused; the read refuses either way, and a held lock is waited for; (b) an unreadable directory refuses the read and writes no status, a missing directory or file counts as changed; (c) the RACE WITH THE INTAKE: `KitIntakeRecorder.commit` (`:241-245`) writes the registry first and moves the files afterwards, so a read in between would refuse the item just updated; the read must not write `refused` in that window; (d) that a refused item loses the pin its `update_available` held (`KitStatus`), so its update names the pin again. A refused item is in no bound set and in no task kit until `kit update` replaced it, and a plan that had bound it sees it as drift (PLAN-KIT-16 deliverable 3).
   - Done when: tests seen failing first: a changed, a missing and an added file, and content the level 1 rules refuse, each refuse the read and leave the entry `refused` with the reason; the matched control, an unchanged skill, is answered and the registry's revision stays; a concurrent change of the registry leaves the other writer's entry and the read still refuses; a second read of a refused item writes nothing; `kit update` makes it `active` again, also where its files were restored by hand and the pin is the recorded one; a read between the registry write and the file move of an intake leaves the item as the intake recorded it; the owed row names the caller.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
3. A server becomes `refused` with `tools_changed` (`kits/01-items-and-registry.adoc:70`; MCP Tools Specification, _Only the Checked Tools_, and `PM-WATCH-TOOL-32`, both in `plan-marshall-documentation`). Build in `runtime.kit` one entry point that takes a registered server and the tools it offers now and compares each recorded `KitTool` by its name: a missing one, or another description, input schema, output schema or annotation is a change. A tool the server adds is none, so the digest of the whole list is never compared; the order of the members of a schema is none either, so the values are compared and not their text. A change refuses the server through deliverable 1 and writes one audit record that names the tools. The caller is owed outside: the relay fetches `tools/list` before the first call of a worker generation or a workflow step and on `list_changed`, and ends every further call with `upstream_unavailable`; add the row to `doc/plans/owed-outside.adoc`, which has none.
   - Done when: tests seen failing first: a changed description, a changed input schema, a changed output schema, a changed annotation and a removed tool, each alone, refuse the server with `tools_changed` and write one audit record with the tool's name. Matched controls: the unchanged list, a list with one tool more and a schema whose members stand in another order write nothing. The owed row names the caller and the end of the running calls.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
4. The program of a local server is verified against its pin before every start (`job-runtime/01-pipeline-and-subprocesses.adoc#upstream-program-pin`, `domain-extensions/08-catalogue-records.adoc#server-template-pin`, `PM-WATCH-JOB-52`). `UpstreamServerLauncher.start` (`:218`) evaluates the template and hashes no file. Compute, after the template's verdict and before the spawn, the digest of what `ServerTemplate.PackagePin` names: for an `executable` the file behind `argv[0]`, links resolved; for a `package` the installation, as the specification writes the listing. The computation is one class of `runtime.job`, usable from other packages: `runtime.upstream` depends on `runtime.job` and not the other way round, and PLAN-CL-125 of `pm-mcp-core-closure` uses it there for a host tool that is a package. Another digest, a file that cannot be read and an `argv[0]` that is no absolute path are the refusal `program_unverified` of `UpstreamRefusal`, and every registered item of that template and pin becomes `refused` through deliverable 1. `runtime.upstream` knows no item and does not depend on `runtime.kit`: the refusal crosses by a port that `runtime.kit` implements. A `package` whose installation prefix is a shared directory is refused with `program_unverified` before a file is read (operator, 2026-12-29): a system directory such as `/usr`, the home or a directory above it, and a shared directory of the home such as `~/.local`; the message says to install the server in a directory of its own or to pin the single executable. The ADR fixes the closed list, and `08-catalogue-records.adoc#server-template-pin` states the rule. An element of `argv` after the first that names an existing regular file outside what the pin covers is refused with `program_unverified` (operator, 2026-12-29): the script of an interpreter would else be replaced unseen. A relative element is resolved against the working directory of the start; a directory is no such file; a data file is refused too, because it cannot be told from a script, and the message names the file and says to start the server by the start script of its installation. `08-catalogue-records.adoc#server-template-pin` states the rule. A running instance that is reused is no start. An ADR settles what the specification leaves open: a bound of the walk, a special file and an unreadable directory below the prefix, the encoding behind "byte order", and what remains between the check and the spawn. The description of `sha256` in `server-template-v1.schema.json:20` says what is hashed, and `:48` no longer says "owed to PLAN-KIT-02".
   - Done when: tests seen failing first: each fixture of `PM-WATCH-JOB-52` (a changed executable; a package with a dependency's file changed, with a file added, with a link retargeted; a bare name as `argv[0]`) and a package below each kind of shared directory, and a script named outside the pin, absolute and relative, for an executable and for a package, is refused before the spawn, shown by a launch seam that saw no call, and the item reads `refused`; an unreadable file is refused. Matched controls: an unchanged executable and an unchanged package start, also with a directory outside the pin and with a file below the prefix in `argv`; a template the catalogue does not hold is `template_unknown` and writes no item. The existing launcher tests run with real digests of their fixtures. The _Remaining_ of the watch no longer names the verification as open.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
5. A refused item needs the operator: the kind `kit_refused` (Runtime & Interaction Model Specification, _What Needs the Operator_, in `plan-marshall-documentation`). The closed list of the kinds is here (`NeedsOperatorSource.Kind`, `pm-core`, `:68-98`) and has no such kind. Add it with its producer in `runtime.kit`: an item of the origin `machine` counts for the machine, a skill of the origin `project:<project_id>` for its project. Its act, which opens the intake, is owed outside.
   - Done when: tests seen failing first: an item refused for each of the three reasons counts under `kit_refused` in its scope. Matched controls: an `active` and an `update_available` item count nothing, and a project's skill does not count for the machine. The owed row names the act.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

6. Two leftovers of PLAN-KIT-15 (F2 and F7 of `.plan/orchestrator/pm-mcp-core-kit/landings/PLAN-KIT-15.md`), folded under the operator's leftovers rule. (a) A forced end lists a leader that has not exited 5 s after `SIGKILL` as terminated and logs nothing (`UpstreamServerRegistry.java:667-673`, `UpstreamServerInstance.java:540-561`), while ADR `runtime-upstream/008:39` says the drain names nothing as terminated whose kill failed: count such a leader as failed. (b) The index line of ADR `004` in `pm-runtime/README.adoc:182-183` asks for "a proxy variable"; it says `HTTPS_PROXY`, as the line of ADR `007`.
   - Done when: a test seen failing first: a leader that outlives the wait after `SIGKILL` is named among the failed and not among the terminated. Matched control: one that exits is named as terminated. The two documents say what the code does.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (one ADR per decision, next free number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double (EasyMock).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- The consents are PLAN-KIT-21 and the unattended update PLAN-KIT-24; nothing here updates an item.
- Owed outside: the relay's comparison call and `upstream_unavailable`, the caller that serves `skill://pm/ext/`, the act of `kit_refused` (`plan-marshall-mcp`).

## Claim Labels

- OBSERVED: no production code sets the status `refused`: `KitRegistryStore.changeStatus` (`:158-163`) and `KitStatus.refused` have no caller in the main sources of any module.
- OBSERVED: a refused item is offered to nobody and brings the shipped item back without further code — `pm-runtime/src/main/java/de/planmarshall/runtime/kit/KitRegistry.java:85-92,189-192`.
- OBSERVED: `pin_unchanged` does not look at the status — `KitIntake.java:279-282`; `installed` (`:332-342`) answers true for every server.
- OBSERVED: `UpstreamServerLauncher.start` computes no digest, and `UpstreamRefusal.Reason` has no `program_unverified` — `UpstreamServerLauncher.java:218-290`, `UpstreamRefusal.java:37-65`.
- OBSERVED: no digest of an installation exists; `KitDigests.treeDigest` writes another line format and `FileDigest` of `runtime.job` reads one file and is package-private.
- OBSERVED: `NeedsOperatorSource.Kind` (`:68`) ends with `DISK_SHORT` (`:98`), which PLAN-CL-120 added.
- HYPOTHESIS: the audit record needs a factory in `AuditEvent` and no schema change, because `event` is a free string — confirm/refute at `pm-core/src/main/resources/de/planmarshall/core/store/audit-record.schema.json` § `event` (verify-at-outline)
- Verify-first clause: none is open. The two questions on deliverable 4 (a package below a shared directory; a file of `argv` outside the pin) were answered by the operator on 2026-12-29 and stand in the deliverable.

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/upstream/`
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/job/InstallationDigest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/job/InstallationDigestTest.java` (the names are the plan's)
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-job/`, `pm-runtime/doc/developer/runtime-job.adoc` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/service/AuditEventTest.java`, `pm-core/src/test/java/de/planmarshall/core/service/AuditEventBuilderContractTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/service/NeedsOperatorSource.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/service/NeedsOperatorSourceTest.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/service/NeedsOperator.java` (deliverable 5)
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/catalogue/server-template-v1.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- HYPOTHESIS: `pm-core/doc/adr/core-catalogue/`, `pm-core/doc/adr/core-service/`
- OBSERVED: `pm-runtime/doc/adr/runtime-kit/`, `pm-runtime/doc/adr/runtime-upstream/`
- OBSERVED: `pm-runtime/doc/developer/runtime-kit.adoc`, `pm-runtime/doc/developer/runtime-upstream.adoc`
- OBSERVED: `doc/implementation-watch/kits.adoc` [append]
- OBSERVED: `doc/implementation-watch/job-runtime.adoc` [append]
- OBSERVED: `doc/specification/kits/01-items-and-registry.adoc`
- OBSERVED: `doc/specification/store-schemas/12-machine-stores.adoc` [append]
- HYPOTHESIS: `doc/specification/domain-extensions/08-catalogue-records.adoc` [append], `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/owed-outside.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-runtime.adoc` [append]
- HYPOTHESIS: `doc/LogMessages.adoc` [append]
- OBSERVED: `pm-runtime/README.adoc` [append]
- HYPOTHESIS: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc` [append] (it cites `KitIntakeRecorder.java:253` and `:449`)

## Dependencies and Sequencing

- Depends on: none
- Overlaps with (read 2026-12-30): PLAN-KIT-23 works in the same package `runtime.kit`, and a test of PLAN-KIT-16 calls `KitRegistryStore.changeStatus`: one after the other, in either order. PLAN-CL-120 of `pm-mcp-core-closure` has landed (#1351, #1359, #1365). PLAN-CL-119 of the same epic runs (part 2 is #1369) and shares `ConfigFileKindPinTest.java` of `pm-core`, `doc/Traceability.adoc` and `doc/plans/owed-outside.adoc`: the second to land merges them. No file of `pm-workflow` is touched.
- Adjacent to: PLAN-KIT-21 builds on deliverable 1, and PLAN-CL-125 of `pm-mcp-core-closure` waits for deliverable 4. Nothing more is added to this plan, so that both can start.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-20-a-registered-item-is-refused-when-it-changed.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.
