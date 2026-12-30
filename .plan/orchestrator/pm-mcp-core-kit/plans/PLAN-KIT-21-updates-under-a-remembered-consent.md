# PLAN-KIT-21: Updates of the kit under a remembered consent

epic: pm-mcp-core-kit
workstream: WS-08

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13, R24) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

## Objective

The confirmation of an update stays the default. Where the operator has remembered a consent for the type of an item, the runtime looks for newer releases once a day and replaces an item by itself, but only where the intake raises nothing, and it reports what it did. Source: decisions 2 and 3 of the message `agent-supply-chain-ingestion-2026-12-29-001` (operator, 2026-12-29, documents landed as #1343). The rules are stated in `kits/01-items-and-registry.adoc#kit-release-pin`, `#kit-unattended-update` and `store-schemas/12-machine-stores.adoc#update-consents`, and nowhere here. Deliverables 6 and 7 come from items 2 and 3 of the message `tools-and-sandboxes-ingestion-2026-12-29-001` (documents landed as #1355; placed here by the operator, 2026-12-30): they change the same registry record, and deliverable 4 needs both, so they are built before it.

## Deliverables

1. The five consent kinds `update_kit_skill`, `update_kit_server`, `update_project_skill`, `install_release` and `check_kit_updates` in `ConsentKind`, with the schema `consents.schema.json` (`:19` the kinds, `:30,49` the rule of `project_id`) changed in place (R13) and its pin and ADR. Each is offered with `yes_remember` and `no` alone and never asked by `auto_run`; `update_project_skill` is remembered per project. `check_kit_updates` is asked and withdrawn in the machine's settings (`MachineSettingsStates`). `install_release` is the data alone: its use belongs to the package `runtime-update`, which is blocked outside. In the same change the kind `scan_toolchains` (`store-schemas/12-machine-stores.adoc#consent`, `kits/03-labels-and-match.adoc#kit-ecosystems-first`; message `doc-review-2026-12-30-001`), which the specification has and the code has not: it is no consent to an update but one of the onboarding, remembered for the machine, with a plain `yes` like `scan_harnesses`, and `auto_run` covers it. It is the kind alone: the state `ecosystems.consent` that asks it is not here, and a row in `doc/plans/owed-outside.adoc` names it where none does.
   - Done when: tests seen failing first: each kind refuses a plain `yes`, is not asked by `auto_run` and survives a round trip; `update_project_skill` without a project and `update_kit_skill` with one are refused; `check_kit_updates` is remembered and withdrawn in the settings; `scan_toolchains` survives a round trip, and with a project it is refused. Matched control: `scan_toolchains` takes a plain `yes`. The schema pin and the parity test hold.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. The pin of a release: `ReleaseLookup` (`:340,345`) reads the optional member `pin` with `url` and `sha256`. A newer release with a pin on the host of the recorded source makes the item `update_available` with it, which nothing records today; one without a pin is reported only; a pin on another host is `malformed_response`.
   - Done when: tests seen failing first: a newer release with a pin on the source's host records `update_available` with that pin. Matched controls: no pin leaves the status; a pin on another host and one that is no HTTPS address are `malformed_response` and write nothing; an older `published` with a pin writes nothing; a `refused` item stays `refused`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer
3. The daily lookup while `check_kit_updates` is remembered (`timeouts/02-runtime-leases-operator-web.adoc#kit-check-interval`, `PM-WATCH-TOOL-30`): a compiled interval of 86400 seconds, one lookup per item with a release source, and none again before the next interval where one failed. "At most once a day" holds across a restart only if the instant of the last lookup is stored; an ADR says where. `KitCallersArchTest` and its display name say today that nothing runs on a schedule: they say what holds now. The start of the schedule is owed to `plan-marshall-mcp`.
   - Done when: tests with a fixture clock seen failing first: with the consent exactly one request per item and interval; a restart inside the interval sends none; a failed lookup is not repeated early. Matched controls: without the consent, and after it was withdrawn, no request; the operator's `kit check` runs at once.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. The unattended update and `confirm_remember`: the confirmation of an update can remember the consent of the item's type; with that consent `KitIntake` runs on an item that is `update_available` with a pin and replaces it without the confirmation only under the conditions of `#kit-unattended-update`, without the labeller. Anything raised is recorded on the item with the pin that was tried, and that pin is not tried again; the registry's status has no member for it (`kit-registry.schema.json:117-126`), so the schema changes in place with its pin and ADR. The pure condition behind `kit_update_due` is here, the event is owed. Two conditions need data from outside `runtime.kit` and get a seam each: the tools a project or an epic has switched on, and the roles that name the item (`RoleArtifact.skills`; a `RoleAssignment` names no skill). The licence is compared by what the item itself contains (operator, 2026-12-29): a skill whose licence file (`LICENSE`, `LICENCE`, `COPYING`, `NOTICE`, with any suffix) was added, removed or changed between the installed and the new version, or whose `license` member in the frontmatter of `SKILL.md` differs, waits for the confirmation; the port `SkillRules` reads the member beside the description, and its adapter is owed. For a local server the licence is the member `licence` of its template's effective record (operator, 2026-12-30; PLAN-KIT-22 deliverable 5): an update waits where it differs from the recorded one in any member or is `null`. The intake of a template server takes the licence from the record where the request states none. A server without a template has no such statement and always waits. `kits/01-items-and-registry.adoc:82` states the rule. An ADR settles where the declared purpose comes from, which the registry does not record.
   - Done when: tests seen failing first: with the consent a fixture update that raises nothing replaces the item. Each fixture of `PM-WATCH-TOOL-33` (a `suspicious` verdict, a lost screening, a span of the server's flag, an untrusted item, a changed licence, a changed declared purpose, a dropped tool a project has switched on, a changed parameter name of a remote server (deliverable 7), an item a role names, a `refused` item, a status without a pin) leaves the item and its files as they were; a changed licence is shown for a file added, one removed, one changed and for the member of the frontmatter, each alone, and for a local server whose template states another licence and one whose template states none; where the intake ran, what was raised stands on the item and a second run on the same pin starts none. `update_kit_skill` updates no server and no project skill, `update_project_skill` no skill of another project, and a withdrawn consent waits again. Matched control: without a consent the same clean update waits for the confirmation.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
5. The report `kit.updated` and the audit record of an applied update: `ReportKind` with `report-event.schema.json` (`:17`), its pin and the detail of a kit item, for which `ReportDetailKind` has no kind. The report names the item and the release or else the pin; no name of a release is stored today, so deliverable 2 keeps it or the report names the pin. Correct with it the sentences of the specification that disagree: `kits/01-items-and-registry.adoc:17` ("Nothing moves without the operator's act") and `:85` ("role assignment"), the writers named in `kits/01:63` and `store-schemas/12:151`, and `state-catalogue/21-kit-intake-and-harnesses.adoc:16,66` ("nothing written") against `state-catalogue/14-machine-onboarding.adoc:191`.
   - Done when: tests seen failing first: an applied update writes exactly one report and one audit record, for a project's skill from its project. Matched controls: an update that raised something, one that was rejected and one that waits write no report. The schema pin and the parity test hold; the specification places say the same.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. What a licence was read from (built before deliverable 4; `kits/02-intake.adoc#kit-licence`, `store-schemas/12-machine-stores.adoc:153`): `read_from` with the closed values `artefact` and `source_repository` in `KitLicence` (`:22`), in the request (`KitIntakeRequest.java:39`), in the registry with its schema (`kit-registry.schema.json`, `licence`), and in what the confirmation shows. A stated licence always says what it was read from; one read from the source repository alone is shown as not established for the artefact. An update that states no licence keeps the recorded one with its `read_from`. A registry written before is unreadable and is not migrated (R13). `KitLicence` then has four members and carries `@Builder`. The schema's pin names an ADR (`Pin.changed`); this deliverable, 4 and 7 change the same schema, so one ADR per decision and the pin of the final file. In the same change a `server_id` has 2 to 16 characters (`identifiers/02-registry-stores-to-web.adoc#id-server-id`; message `doc-review-2026-12-30-001`): `KitGrammar.SERVER_ID` (`:38`), which `KitIntake` (`:246`) and `KitItemRecord` (`:99`) use, and the pattern of `credential_key` (`kit-registry.schema.json:136`) admit one character today, and both change, not the schema alone.
   - Done when: tests seen failing first: a licence of each value survives a round trip of the registry; a stated licence without `read_from` and one with another value are refused; a request that states another `read_from` alone states something new and reaches the confirmation; the confirmation of a licence from the source repository says that it is not established for the artefact. a server with an id of one character is refused at the intake and by the record, and the schema refuses its credential key. Matched controls: an item without a licence is recorded as before; ids of 2 and of 16 characters pass. The schema pin and the codec tests hold.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
7. What a call to a remote server sends (built before deliverable 4; `kits/02-intake.adoc#kit-call-sends`, `kits/01-items-and-registry.adoc:69,84`): the confirmation of a remote server shows the host of its URL and, per tool, the names of the parameters of its recorded input schema, the required ones marked, derived from `KitTool.inputSchema` (`:29`) and from no statement of the server; the registry records `sends_confirmed`, the digest of the tool list the confirmation was given for (`KitIntake.toolListDigest`), exactly for a remote server; and the condition of an unattended update that the parameter names of every recorded tool are unchanged is a pure rule deliverable 4 applies. No remote server can become `update_available` today, because its pin is its content and it has no release source: the rule is proven with a fixture. An ADR settles which names count (nested objects, `$ref`, a schema that admits members it does not name, which is shown as such and never as an empty list) and what `sends_confirmed` holds after an unattended update whose tool list has another digest and the same names.
   - Done when: tests seen failing first: the confirmation of a remote server names the host and each parameter with its mark; the record holds the digest of the confirmed list, and adding the server again with another list shows it anew and records the new one; the rule refuses an added, a removed and a renamed parameter, each alone. Matched controls: a changed description with the same names passes the rule; a local server and a skill have no `sends_confirmed`, and a record that has one is refused.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: implementer

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (one ADR per decision, next free number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double (EasyMock).
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- The consent takes the place of the operator's question and of no check: no condition of the intake is relaxed.
- Owed outside: the display of `read_from` and of what a call sends in both clients and the prompt for the source of a licence (`pm-mcp-clients`; the message's author has not sent it, the operator names the epic), the units `onboard.kit-update` and `settings.kit-check-consent` with the event `kit_update_due` (the message asks that the plan which builds the units runs them through the workflow verification), the link `confirm_remember`, the start of the schedule, the adapters of the two seams, the report's detail in the local API (`plan-marshall-mcp`); the clients' share was sent to `pm-mcp-clients` by the message's author.
- The unattended upgrade of the runtime (decision 4 of the message) is not here: `closing-register.md` of `pm-mcp-core-closure` holds it as blocked outside.

## Claim Labels

- OBSERVED: `ConsentKind` ends with `ACCEPT_UNENFORCED_EGRESS` (`:74`) and has none of the five kinds; `consents.schema.json:19` neither.
- OBSERVED: `ReleaseLookup` reads `latest_release` and `published` (`:340,345`) and no `pin`; its one caller is `KitIntake.java:201`.
- OBSERVED: `KitIntake.confirm` (`:166`) is the only way to a record, and no code stores `update_available`: `KitUpdate.status` (`:58-60`) and `CheckoutSkills.statusOf` compute it and have no caller that writes it.
- OBSERVED: `ReportKind` ends with `SYSTEM_CLEANUP_DUE` (`:63`).
- OBSERVED: the registry's status holds `state`, `reason` and `new_source` alone — `pm-runtime/src/main/resources/de/planmarshall/runtime/kit/kit-registry.schema.json:117-126`.
- OBSERVED: a `RoleAssignment` holds harness, model and effort and names no item — `pm-core/src/main/java/de/planmarshall/core/role/RoleAssignment.java:25`.
- HYPOTHESIS: `KitItemUsers` has no implementation here and returns no tools, so the switched-on tools need a seam of their own — confirm/refute at `pm-runtime/src/main/java/de/planmarshall/runtime/kit/KitItemUsers.java` § `KitItemUsers` (verify-at-outline)
- OBSERVED: `KitLicence` is `name`, `notice` and `reservedName` (`:22`), and nothing is derived from the input schema of a tool at the intake.
- OBSERVED: a remote server is pinned by its content (`KitIntake.pinnedByContent`), so a changed tool list is another pin.
- OBSERVED: an update without a stated licence keeps the recorded one, so a change is never seen — `KitIntakeRecorder.java:460`; the licence enters by `KitIntakeRequest.licence` alone (`:39`).
- Verify-first clause: none is open. The licence of a skill (operator, 2026-12-29) and of a server (operator, 2026-12-30) stand in deliverable 4.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/ConsentKind.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/config/consents.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/ConsentKindTest.java`, `pm-core/src/test/java/de/planmarshall/core/config/ConsentSchemaParityTest.java`, `pm-core/src/test/java/de/planmarshall/core/config/ConsentCodecTest.java`, `pm-core/src/test/java/de/planmarshall/core/config/ConsentGateTest.java`, `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ReportKind.java`, `pm-core/src/main/java/de/planmarshall/core/store/ReportDetailKind.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/report-event.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ReportKindTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/ReportEventSchemaParityTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/ReportEventCodecTest.java`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/testing/generators/ReportEventGenerator.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/service/AuditEventTest.java`, `pm-core/src/test/java/de/planmarshall/core/service/AuditEventBuilderContractTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/src/main/resources/de/planmarshall/runtime/kit/kit-registry.schema.json`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/`
- HYPOTHESIS: `pm-runtime/src/test/resources/generated-builder-refusal-exceptions.txt`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineSettingsStates.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineSettingsStatesTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/config/ConfigFileKindPinTest.java`
- OBSERVED: `pm-core/doc/adr/core-config/`, `pm-core/doc/adr/core-store/`, `pm-runtime/doc/adr/runtime-kit/`
- OBSERVED: `pm-core/doc/developer/core-config.adoc` [append], `pm-core/doc/developer/core-store.adoc` [append]
- OBSERVED: `pm-runtime/doc/developer/runtime-kit.adoc`, `pm-runtime/doc/developer/runtime-config.adoc`
- OBSERVED: `doc/implementation-watch/kits.adoc` [append]
- OBSERVED: `doc/specification/kits/01-items-and-registry.adoc`
- HYPOTHESIS: `doc/specification/kits/02-intake.adoc` [append] (deliverables 6 and 7)
- OBSERVED: `doc/specification/store-schemas/12-machine-stores.adoc`
- OBSERVED: `doc/specification/state-catalogue/14-machine-onboarding.adoc`, `doc/specification/state-catalogue/21-kit-intake-and-harnesses.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/owed-outside.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-runtime.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-20, PLAN-KIT-22
- Overlaps with (read 2026-12-29): PLAN-KIT-16 works in the same package `runtime.kit`: one after the other. PLAN-CL-121 of `pm-mcp-core-closure` (staged) changes `report-event.schema.json` with its tests, `AuditEvent` and `store-schemas/12`: this plan lands before it or starts after it. Every staged plan with a schema of `pm-core` shares `ConfigFileKindPinTest.java`.
- Size: 7 deliverables. Five were cut from scratch; 6 and 7 were added to this staged plan on the operator's word (the cap for additions is 8). `scan_toolchains` (deliverable 1) and the length of a `server_id` (deliverable 6) joined two deliverables that change the same files; no file was added to the surface.
- Order: PLAN-KIT-22 first, because deliverable 4 compares the licence its deliverable 5 adds to the template.
- Adjacent to: `ReleaseLookup` stays on the closed list of outbound calls; no destination class is added.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-21-updates-under-a-remembered-consent.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.
