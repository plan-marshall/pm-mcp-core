# PLAN-KIT-21: What an update under a remembered consent needs recorded

epic: pm-mcp-core-kit
workstream: WS-08

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13, R24) are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

## Objective

The confirmation of an update stays the default. This plan builds what an update without it needs: the consents, the pin of a release, what a licence was read from and what a call to a remote server sends. The daily lookup, the unattended update and its report are PLAN-KIT-24, cut out of this plan on 2026-12-30. Sources: decisions 2 and 3 of the message `agent-supply-chain-ingestion-2026-12-29-001` (operator, 2026-12-29, documents landed as #1343), items 2 and 3 of the message `tools-and-sandboxes-ingestion-2026-12-29-001` (documents landed as #1355), and the message `doc-review-2026-12-30-001`. The rules are stated in `kits/01-items-and-registry.adoc#kit-release-pin`, `kits/02-intake.adoc#kit-licence`, `#kit-call-sends` and `store-schemas/12-machine-stores.adoc#update-consents`, and nowhere here.

## Deliverables

1. The five consent kinds `update_kit_skill`, `update_kit_server`, `update_project_skill`, `install_release` and `check_kit_updates` in `ConsentKind`, with the schema `consents.schema.json` (`:19` the kinds, `:30,49` the rule of `project_id`) changed in place (R13) and its pin and ADR. Each is offered with `yes_remember` and `no` alone and never asked by `auto_run`; `update_project_skill` is remembered per project. `check_kit_updates` is asked and withdrawn in the machine's settings (`MachineSettingsStates`). `install_release` is the data alone: its use belongs to the package `runtime-update`, which is blocked outside.
   - Done when: tests seen failing first: each kind refuses a plain `yes`, is not asked by `auto_run` and survives a round trip; `update_project_skill` without a project and `update_kit_skill` with one are refused; `check_kit_updates` is remembered and withdrawn in the settings, which have no state that asks such a consent today (`state-catalogue/14-machine-onboarding.adoc:95-96,179-185`). The schema pin and the parity test hold.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. The pin of a release: `ReleaseLookup` (`:340,345`) reads the optional member `pin` with `url` and `sha256`. A newer release with a pin on the host of the recorded source makes the item `update_available` with it, which nothing records today: the operator's `kit check` (`KitIntake.check()`, `:199`) records it through `KitRegistryStore.changeStatus`, reads again where the registry moved meanwhile, and leaves a `refused` item as it is. `kits/01-items-and-registry.adoc:74` and the Javadoc of `check()` call the check read-only: they say that it writes this status and nothing else; one without a pin is reported only; a pin on another host is `malformed_response`.
   - Done when: tests seen failing first: a newer release with a pin on the source's host records `update_available` with that pin. Matched controls: no pin leaves the status; a pin on another host and one that is no HTTPS address are `malformed_response` and write nothing; an older `published` with a pin writes nothing; a `refused` item stays `refused`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
3. What a licence was read from (`kits/02-intake.adoc#kit-licence`, `store-schemas/12-machine-stores.adoc:153`): `read_from` with the closed values `artefact` and `source_repository` in `KitLicence` (`:22`), as an enum of `core.kit` in `pm-core`, because the template's licence of PLAN-KIT-22 deliverable 5 uses the same one, in the request (`KitIntakeRequest.java:39`), in the registry with its schema (`kit-registry.schema.json`, `licence`), and in what the confirmation shows. A stated licence always says what it was read from; one read from the source repository alone is shown as not established for the artefact. An update that states no licence keeps the recorded one with its `read_from`. A registry written before is unreadable and is not migrated (R13). `KitLicence` then has four members and carries `@Builder`. The schema's pin names an ADR (`Pin.changed`); this deliverable, 4 and 5 change the same schema, so one ADR per decision and the pin of the final file.
   - Done when: tests seen failing first: a licence of each value survives a round trip of the registry; a stated licence without `read_from` and one with another value are refused; a request that states another `read_from` alone states something new and reaches the confirmation; the confirmation of a licence from the source repository says that it is not established for the artefact. Matched control: an item without a licence is recorded as before. The schema pin and the codec tests hold.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. What a call to a remote server sends (`kits/02-intake.adoc#kit-call-sends`, `kits/01-items-and-registry.adoc:68,84`): the confirmation of a remote server shows the host of its URL and, per tool, the names of the parameters of its recorded input schema, the required ones marked, derived from `KitTool.inputSchema` (`:29`) and from no statement of the server; the registry records `sends_confirmed`, the digest of the tool list the confirmation was given for (`KitIntake.toolListDigest`), exactly for a remote server; and the condition of an unattended update that the parameter names of every recorded tool are unchanged is a pure rule PLAN-KIT-24 applies. No remote server can become `update_available` today, because its pin is its content and it has no release source: the rule is proven with a fixture. An ADR settles which names count (nested objects, `$ref`, a schema that admits members it does not name, which is shown as such and never as an empty list) and what `sends_confirmed` holds after an unattended update whose tool list has another digest and the same names.
   - Done when: tests seen failing first: the confirmation of a remote server names the host and each parameter with its mark; the record holds the digest of the confirmed list, and adding the server again with another list shows it anew and records the new one; the rule refuses an added, a removed and a renamed parameter, each alone. Matched controls: a changed description with the same names passes the rule; a local server and a skill have no `sends_confirmed`, and a record that has one is refused.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
5. Two places where the code is behind the specification (message `doc-review-2026-12-30-001`): (a) the consent kind `scan_toolchains` (`store-schemas/12-machine-stores.adoc#consent`, `kits/03-labels-and-match.adoc#kit-ecosystems-first`), which the specification has and the code has not: it is no consent to an update but one of the onboarding, remembered for the machine, with a plain `yes` like `scan_harnesses`, and `auto_run` covers it. It is the kind alone: the state `ecosystems.consent` that asks it is not here, and a row in `doc/plans/owed-outside.adoc` names it where none does. (b) a `server_id` has 2 to 16 characters (`identifiers/02-registry-stores-to-web.adoc#id-server-id`): `KitGrammar.SERVER_ID` (`:38`), which `KitIntake` (`:248`) and `KitItemRecord` (`:99`) use, and the pattern of `credential_key` (`kit-registry.schema.json:136`) admit one character today, and both change, not the schema alone.
   - Done when: tests seen failing first: `scan_toolchains` survives a round trip and is refused with a project; a server with an id of one character is refused at the intake and by the record, and the schema refuses its credential key. Matched controls: `scan_toolchains` takes a plain `yes`; ids of 2 and of 16 characters pass. The schema pins and the parity tests hold.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (one ADR per decision, next free number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double (EasyMock).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- Nothing here updates an item without the confirmation.
- Owed outside: the display of `read_from` and of what a call sends in both clients and the prompt for the source of a licence (`pm-mcp-clients`; the message's author has not sent it, the operator names the epic).

## Claim Labels

- OBSERVED: `ConsentKind` ends with `ACCEPT_UNENFORCED_EGRESS` (`:74`) and has none of the five kinds; `consents.schema.json:19` neither.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: ConsentKind.java:74; consents.schema.json:19
- OBSERVED: `ReleaseLookup` reads `latest_release` and `published` (`:340,345`) and no `pin`; its one caller is `KitIntake.java:203`.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: ReleaseLookup.java:340,345; KitIntake.java:203
- OBSERVED: `KitLicence` is `name`, `notice` and `reservedName` (`:22`), and nothing is derived from the input schema of a tool at the intake.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: KitLicence.java:22; no parameter names derived in runtime.kit
- OBSERVED: a remote server is pinned by its content (`KitIntake.pinnedByContent`), so a changed tool list is another pin.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: KitIntake.java:477-479
- OBSERVED: an update without a stated licence keeps the recorded one, so a change is never seen — `KitIntakeRecorder.java:575`; the licence enters by `KitIntakeRequest.licence` alone (`:39`).
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: KitIntakeRecorder.java:575; KitIntakeRequest.java:39
- OBSERVED (at `6e1fbab64`): `KitGrammar.SERVER_ID` (`:38`) and `kit-registry.schema.json:136` admit a `server_id` of one character; `ConsentKind` has no `scan_toolchains`.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: KitGrammar.java:38; kit-registry.schema.json:136; no scan_toolchains
- Verify-first clause: none is open.
  - verdict: unverifiable | checked_at: 4d3f4aab5 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: a statement that no clause is open

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/ConsentKind.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/config/consents.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConsentKindTest.java`, `pm-core/src/test/java/de/planmarshall/core/config/ConsentSchemaParityTest.java`, `pm-core/src/test/java/de/planmarshall/core/config/ConsentCodecTest.java`, `pm-core/src/test/java/de/planmarshall/core/config/ConsentGateTest.java`, `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/kit/`, `pm-core/src/test/java/de/planmarshall/core/kit/` (deliverable 3: the enum of `read_from`; the name is the plan's)
- OBSERVED: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc` (two lines of `KitIntakeRecorder` are cited there and move)
- OBSERVED: `pm-runtime/src/main/resources/de/planmarshall/runtime/kit/kit-registry.schema.json`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/`
- HYPOTHESIS: `pm-runtime/src/test/resources/generated-builder-refusal-exceptions.txt`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineSettingsStates.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineSettingsStatesTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-core/doc/adr/core-config/`, `pm-runtime/doc/adr/runtime-kit/`
- OBSERVED: `pm-core/doc/developer/core-config.adoc` [append]
- OBSERVED: `pm-runtime/doc/developer/runtime-kit.adoc`, `pm-runtime/doc/developer/runtime-config.adoc`
- OBSERVED: `doc/implementation-watch/kits.adoc` [append]
- OBSERVED: `doc/specification/kits/01-items-and-registry.adoc`
- HYPOTHESIS: `doc/specification/kits/02-intake.adoc` [append] (deliverables 3 and 4)
- OBSERVED: `doc/specification/store-schemas/12-machine-stores.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/owed-outside.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-runtime.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-20
- Runs beside (read 2027-01-01): PLAN-CL-124 of `pm-mcp-core-closure` changes other entries of `ConfigFileKindPinTest.java`, `doc/plans/owed-outside.adoc` and `doc/Traceability.adoc`; whoever merges second rebases. PLAN-CL-123 and PLAN-CL-129 of that epic (emitted) share registers alone: the pin tests, the table of ADR 035, `RuntimeLogMessages.java` and the same two documents; a new log record takes its identifier when `main` is merged in. PLAN-SE-10 of `pm-mcp-core-shared-engine` (emitted) shares the two documents alone.
- Overlaps with (read 2026-12-30): PLAN-KIT-22 shares the pins and `kits.adoc`, PLAN-KIT-23 and 24 the package `runtime.kit`: one after the other. Every staged plan with a schema of `pm-core` shares `ConfigFileKindPinTest.java`.
- Size: 5 deliverables. Until 2026-12-30 this plan also held the daily lookup, the unattended update and the report (its deliverables 3, 4 and 5), now PLAN-KIT-24; its old deliverables 6 and 7 are 3 and 4.
- Order: PLAN-KIT-20 has landed (#1374). PLAN-KIT-24 waits for this plan. PLAN-KIT-22 runs after it, because its deliverable 5 uses the enum of deliverable 3; if it runs first, that plan creates it.
- Adjacent to: `ReleaseLookup` stays on the closed list of outbound calls; no destination class is added.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-21-updates-under-a-remembered-consent.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.
