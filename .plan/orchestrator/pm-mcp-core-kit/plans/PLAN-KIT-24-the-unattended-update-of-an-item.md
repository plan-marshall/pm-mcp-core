# PLAN-KIT-24: The unattended update of an item

epic: pm-mcp-core-kit
workstream: WS-08

## First Instruction

Read `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` before the rest of this spec. The kit epic has no rules file of its own; the rule ids this spec cites (R10, R11, R12, R13, R24) and the ids `land-spec` cites are defined there, and those rules bind this plan. The other rules of that file do not. Note its revision and these ids in the progress file and in the landing.

## Objective

Where the operator has remembered a consent for the type of an item, the runtime looks for newer releases once a day and replaces an item by itself, but only where the intake raises nothing, and it reports what it did. Cut out of PLAN-KIT-21 on 2026-12-30, which builds the consents, the pin of a release and the recorded facts this plan compares. Source: decisions 2 and 3 of the message `agent-supply-chain-ingestion-2026-12-29-001` (operator, 2026-12-29, documents landed as #1343). The rules are stated in `kits/01-items-and-registry.adoc#kit-unattended-update` and `store-schemas/12-machine-stores.adoc#update-consents`, and nowhere here.

## Deliverables

1. The daily lookup while `check_kit_updates` is remembered (`timeouts/02-runtime-leases-operator-web.adoc#kit-check-interval`, `PM-WATCH-TOOL-30`): a compiled interval of 86400 seconds, one lookup per item with a release source, and none again before the next interval where one failed. "At most once a day" holds across a restart only if the instant of the last lookup is stored; an ADR says where. `KitCallersArchTest` and its display name say today that nothing runs on a schedule: they say what holds now. So do `kits/01-items-and-registry.adoc:63,70` and `store-schemas/12-machine-stores.adoc:151`, which name `kit check` alone as the writer of `update_available`: the lookup writes it too, through `KitIntake.check()` (`:207-252`). The start of the schedule is owed to `plan-marshall-mcp`.
   - Done when: tests with a fixture clock seen failing first: with the consent exactly one request per item and interval; a restart inside the interval sends none; a failed lookup is not repeated early. Matched controls: without the consent, and after it was withdrawn, no request; the operator's `kit check` runs at once.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. The conditions of an unattended update as one pure rule (`#kit-unattended-update`, `PM-WATCH-TOOL-33`): it takes the item, its new version as the intake read it and the consent, and answers that the update may go on or names every condition that stops it. The item is `update_available` with a pin and not `refused`; it is not marked untrusted; its name and declared purpose are what the registry records; a server offers every recorded tool a project or an epic has switched on; the parameter names of a remote server's tools are unchanged (`KitCallSends.namesUnchanged` as deliverable 6 leaves it). No route makes a remote server `update_available` today, because only an `archive` or a `release_asset` has a release URL and only a template server a template: the condition is proven on the rule alone, and the specification says so; no role names the item; its licence is unchanged (deliverable 3). Three conditions need data from outside `runtime.kit` and get a seam each: the tools a project or an epic has switched on, the roles that name the item (`RoleArtifact.skills`; a `RoleAssignment` names no skill), and the effective record of a local server's template, which `KitIntakePorts` has no access to. That record also says whether a local server is `update_available` at all (`TemplateVerdict`): no code stores it for a template, and the run asks the verdict and takes the record's pin. The pure condition behind `kit_update_due` is here, the event is owed. An ADR settles where the declared purpose comes from, which the registry does not record.
   - Done when: tests seen failing first: an untrusted item, a changed name, a changed declared purpose, a dropped tool a project has switched on, one an epic has switched on, a changed parameter name of a remote server, an item a role names, a `refused` item and a status without a pin, each alone, stop the update and are named; two at once are both named. Matched controls: a clean update goes on; a dropped tool nobody has switched on stops nothing.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
3. The licence of an update. The licence is compared by what the item itself contains (operator, 2026-12-29): a skill whose licence file (`LICENSE`, `LICENCE`, `COPYING`, `NOTICE`, with any suffix) was added, removed or changed between the installed and the new version, or whose `license` member in the frontmatter of `SKILL.md` differs, waits for the confirmation; the port `SkillRules` reads the member beside the description, and its adapter is owed. For a local server the licence is the member `licence` of its template's effective record (operator, 2026-12-30; PLAN-KIT-22 deliverable 5): an update waits where it differs from the recorded one in any member, `read_from` included, or is `null`; the record of `pm-core` is mapped to `KitLicence`. The intake of a template server takes the licence from the record where the request states none. A server without a template has no such statement and always waits. `kits/01-items-and-registry.adoc:82` states the rule.
   - Done when: tests seen failing first: a changed licence is shown for a licence file added, one removed, one changed and for the member of the frontmatter, each alone, and for a local server whose template states another licence, one whose template states none and one without a template; the intake of a template server without a stated licence records the one of the template. Matched controls: a skill whose other files changed, and a server whose template states the recorded licence, have no changed licence.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
4. The unattended update and `confirm_remember`: the confirmation of an update can remember the consent of the item's type; with that consent `KitIntake` runs on an item that is `update_available` with a pin and replaces it without the confirmation only where level 1 passes, the screening is `clean` with no span of the server's flag and the rule of deliverable 2 stops nothing, without the labeller. Anything raised is recorded on the item with the pin that was tried, and that pin is not tried again. A later release with another pin takes the place of the tried one and clears what was raised (deliverable 6 (a)). A refusal of another item, or a check, that is written between the entry and the replacement of a confirmation leaves no item recorded half done (`KitIntakeRecorder.java:353-371,455-470`, F6 of `landings/PLAN-KIT-20.md`, F10 of `landings/PLAN-KIT-21.md`), which an update without the operator makes likely; the registry's status has no member for it (`kit-registry.schema.json:123-135`), so the schema changes in place with its pin and ADR.
   - Done when: tests seen failing first: with the consent a fixture update that raises nothing replaces the item. A refusal of level 1, a `suspicious` verdict, a lost screening, a span of the server's flag and one condition of deliverable 2 each leave the item and its files as they were; where the intake ran, what was raised stands on the item and a second run on the same pin starts none. `update_kit_skill` updates no server and no project skill, `update_project_skill` no skill of another project, and a withdrawn consent waits again. Matched control: without a consent the same clean update waits for the confirmation. Another item refused in the middle of a confirmation is refused, and the confirmed item is recorded whole or not at all. With deliverables 2 and 3 every fixture of `PM-WATCH-TOOL-33` is proven, and its _Remaining_ names nothing of this plan as open.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert
5. The report `kit.updated` and the audit record of an applied update: `ReportKind` with `report-event.schema.json` (`:17`), its pin and the detail of a kit item, for which `ReportDetailKind` has no kind. Its members are defined: `item` and `release`, `from` the machine or the project, and as detail the item with the change against what it replaced (Runtime & Interaction Model Specification, _Reports to the Operator_, `runtime-model/02-local-api-resources.adoc:261` in `plan-marshall-documentation`). The one audit record goes the way of PLAN-KIT-20, as an intent owed with the write of the registry (`KitRegistryStore`, `AuditIntentFile`). The report names the item and the release or else the pin; no name of a release is stored today (`ReleaseLookup.Result.Newer` has it, `recordUpdate` drops it), so it is kept with the pin, beside the instant of publication of deliverable 6 (a). Correct with it the sentences of the specification that disagree: `kits/01-items-and-registry.adoc:17` ("Nothing moves without the operator's act") and `:85` ("role assignment"), the writers named in `kits/01:63,70` and `store-schemas/12:151` (which also still says that only a read writes `refused`), and `state-catalogue/21-kit-intake-and-harnesses.adoc:16,66` ("nothing written") against `state-catalogue/14-machine-onboarding.adoc:191`.
   - Done when: tests seen failing first: an applied update writes exactly one report and one audit record, for a project's skill from its project. Matched controls: an update that raised something, one that was rejected and one that waits write no report. The schema pin and the parity test hold; the specification places say the same.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. Leftovers of PLAN-KIT-21 (`.plan/orchestrator/pm-mcp-core-kit/landings/PLAN-KIT-21.md`), folded under the operator's leftovers rule; built before deliverables 1 to 4, which use the same code. (a) F1: a check that finds a newer release with another pin writes it over the pin an item already waits with (`KitIntake.recordUpdate`, `:238`, writes only an `active` item), as `kits/01#kit-release-pin` says; a `refused` item stays untouched. The instant a release was published is kept with its pin, and an item that was updated from such a pin is compared with that instant and not with the moment of its confirmation, so that a release published in between is found; an item whose pin the operator named keeps the comparison of today. `kits/01#kit-release-source` and ADRs `runtime-kit/011` and `024` say so; the schema changes with deliverable 4. (b) F2, F4, F6 and F7: `KitCallSends` names the members of a nested object as well (`request.file_contents`), in the confirmation and in the rule, and marks a nested object that admits unnamed members; `namesUnchanged` answers true where a tool's schema is the same but for its descriptions, whatever it admits, and where it differs only if every level can be read and names the same members; a tool that one side alone has does not stop the rule, because an added one is switched on nowhere and a dropped one is the condition of deliverable 2. ADR `runtime-kit/026` is amended. (c) F8 and F9: a write of the registry that fails for one item ends neither the check nor its report, and an update that was found and not recorded is logged. (d) F3, F11 and F12: rows in `doc/plans/owed-outside.adoc` for the state `settings.kit-check-consent`, the display of `read_from` and of what a call sends, and the prompt for the source of a licence; `kits/02#kit-call-sends` says what `sends_confirmed` holds after an unattended update; "on another host" in `kits/01#kit-release-pin` and the Javadoc of `ReleaseLookup` says host and port.
   - Done when: tests seen failing first: an item that waits with the pin of one release gets the pin of a later one; a release published between the check and the confirmation is reported by the next check; a field added inside a nested parameter is refused and the confirmation shows it; a schema without `additionalProperties` compared with itself passes; a tool that was added and one that was dropped each leave the rule true; the test of a changed schema that admits unnamed members fails where that clause is taken out; a failed write for one item leaves the report of the others. Matched controls: a `refused` item keeps its status; the same pin again writes nothing. The owed rows name their callers.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security
   - Persona: security-expert

## Standing Constraints

- Workflow rules: tests first; R10; R13; R11 (one ADR per decision, next free number on `origin/main`); R12; no dependency or POM change without asking; assertion messages 20-60 characters; generator test data; no new hand-written test double (EasyMock).
- Build: `land-spec`, _Gates_ 1: `verify -Ppre-commit` (rewrites reviewed and committed), then `verify`, then `verify -Pcoverage`, and `verify -Pintegration-tests` for `pm-core` and `pm-runtime` where the change touches the module. Sonar: `land-spec`, _Gates_ 5: 0 open findings and a green quality gate at the final head; a dismissal or a merge on a red gate is the operator's word.
- The consent takes the place of the operator's question and of no check: no condition of the intake is relaxed.
- Owed outside: the units `onboard.kit-update` and `settings.kit-check-consent` with the event `kit_update_due` (the message asks that the plan which builds the units runs them through the workflow verification), the link `confirm_remember`, the start of the schedule, the adapters of the three seams and of `SkillRules`, the report's detail in the local API (`plan-marshall-mcp`); the clients' share was sent to `pm-mcp-clients` by the message's author.
- The unattended upgrade of the runtime (decision 4 of the message) is not here: `closing-register.md` of `pm-mcp-core-closure` holds it as blocked outside.

## Claim Labels

- OBSERVED: `KitIntake.confirm` (`:171`) is the only way to a record. `KitIntake.check()` stores `update_available` since PLAN-KIT-21 (`recordUpdate`, `:231-251`); `KitUpdate.status` (`:58-60`) and `CheckoutSkills.statusOf` compute it and have no caller that writes it.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: claim rewritten after PLAN-KIT-21; KitIntake.java:171,231-251; KitUpdate.java:58-60; CheckoutSkills.java:290
- OBSERVED: `ReportKind` ends with `SYSTEM_CLEANUP_DUE` (`:63`).
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: ReportKind.java:63
- OBSERVED: the registry's status holds `state`, `reason` and `new_source` alone — `pm-runtime/src/main/resources/de/planmarshall/runtime/kit/kit-registry.schema.json:123-135`.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: kit-registry.schema.json:123-135
- OBSERVED: a `RoleAssignment` holds harness, model and effort and names no item — `pm-core/src/main/java/de/planmarshall/core/role/RoleAssignment.java:25`.
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: RoleAssignment.java:25
- HYPOTHESIS: `KitItemUsers` has no implementation here and returns no tools, so the switched-on tools need a seam of their own — confirm/refute at `pm-runtime/src/main/java/de/planmarshall/runtime/kit/KitItemUsers.java` § `KitItemUsers` (verify-at-outline)
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: KitItemUsers.java:21-28; KitItemUser.java:22
- OBSERVED: an update without a stated licence keeps the recorded one, so a change is never seen — `KitIntakeRecorder.java:575`; the licence enters by `KitIntakeRequest.licence` alone (`:39`).
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: KitIntakeRecorder.java:575; KitIntakeRequest.java:39
- OBSERVED (at `6e1fbab64`): `KitCallersArchTest` says in its display name that the kit fetcher has no schedule caller (`:39`).
  - verdict: corroborated | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: KitCallersArchTest.java:39
- Verify-first clause: none is open. The licence of a skill (operator, 2026-12-29) and of a server (operator, 2026-12-30) stand in deliverable 3.
  - verdict: unverifiable | checked_at: 54d157c50 | by: pm-mcp-core-kit/cleanup | rescoped: n/a | evidence: a statement that no clause is open

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/`
- OBSERVED: `pm-runtime/src/main/resources/de/planmarshall/runtime/kit/kit-registry.schema.json`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/ConfigFileKindPinTest.java`
- HYPOTHESIS: `pm-runtime/src/test/resources/generated-builder-refusal-exceptions.txt`
- OBSERVED: `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc` (two lines of `KitIntakeRecorder` are cited there and move)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ReportKind.java`, `pm-core/src/main/java/de/planmarshall/core/store/ReportDetailKind.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/report-event.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ReportKindTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/ReportEventSchemaParityTest.java`, `pm-core/src/test/java/de/planmarshall/core/store/ReportEventCodecTest.java`, `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/testing/generators/ReportEventGenerator.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/service/AuditEventTest.java`, `pm-core/src/test/java/de/planmarshall/core/service/AuditEventBuilderContractTest.java`
- OBSERVED: `pm-core/doc/adr/core-store/`, `pm-runtime/doc/adr/runtime-kit/`
- OBSERVED: `pm-core/doc/developer/core-store.adoc` [append]
- OBSERVED: `pm-runtime/doc/developer/runtime-kit.adoc`
- OBSERVED: `doc/implementation-watch/kits.adoc` [append]
- OBSERVED: `doc/specification/kits/01-items-and-registry.adoc`, `doc/specification/kits/02-intake.adoc`
- HYPOTHESIS: `doc/specification/timeouts/02-runtime-leases-operator-web.adoc` [append]
- OBSERVED: `doc/specification/store-schemas/12-machine-stores.adoc`
- OBSERVED: `doc/specification/state-catalogue/14-machine-onboarding.adoc`, `doc/specification/state-catalogue/21-kit-intake-and-harnesses.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/owed-outside.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-runtime.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-21, PLAN-KIT-22
- Overlaps with (read 2027-01-02): PLAN-KIT-23 works in the same package `runtime.kit`: one after the other, in either order. PLAN-CL-121 of `pm-mcp-core-closure` (#1400, open) changes `report-event.schema.json` with its pin and tests, `AuditEvent` and `store-schemas/12`: this plan starts after it has landed and pins the schema anew. Free WARN identifiers of `RuntimeLogMessages` are few: take the next free one after merging `main` in.
- Size: 6 deliverables, the soft cap of 2026-12-30.
- Order: deliverable 6 first, then 1, then 2 and 3 before 4. PLAN-KIT-21 (#1391) brought the consents, the pin, `read_from` and the rule of the parameter names, PLAN-KIT-22 brings the licence of a template.
- Adjacent to: `ReleaseLookup` stays on the closed list of outbound calls; no destination class is added.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-24-the-unattended-update-of-an-item.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.
