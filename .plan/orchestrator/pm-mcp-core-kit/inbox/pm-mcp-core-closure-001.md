envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-closure
epic=pm-mcp-core-kit
kind=finding
created=2026-12-16T09:18:02Z

# The kit items of the document review of 2026-12-15, handed over from pm-mcp-core-closure

Where it comes from: message `doc-review-2026-12-15-001` of the epic `pm-mcp-core-closure` (the adversarial document
review of 2026-12-15, landed as plan-marshall/pm-mcp-core#968, merge commit `c60b9a1f3`; plan-marshall/pm-mcp-clients#857;
plan-marshall/plan-marshall-documentation#256). The operator decided on 2026-12-16 that the kit work is its own epic.
The items below are quoted from that message, not re-read; their "Built today" was read at pm-mcp-core `origin/main`
`c7e7ec9b6` (the code of `c60b9a1f3`), and each plan re-grounds it at its emit. The specification anchors state the
rules; this message restates none of them.

## Items

### 9 (the `ecosystems` half). STORE-68: `ecosystems` in the machine configuration

- Target: `machine-config.schema.json` and `MachineConfigurationCodec` carry `ecosystems` (always holding `general`).
  The `transcribe` half is in `PLAN-CL-74` D1 of the closure epic.
- Specification: `store-schemas/12-machine-stores.adoc#machine-config`. Watch item: `PM-WATCH-STORE-68`.
- Built today: not among the schema's top-level properties (`machine-config.schema.json:9-204`) or the codec's field
  names (`MachineConfigurationCodec.java:62-88`).

### 10. Z1, D4: local MCP server templates and local upstream servers as pool processes (Milestone 13)

- Target: the template records `catalogues/server-templates.json` (schema `server-template-v1`), with kit items named
  `template_id@version`. A local upstream server is a pool process like a warm language server: it runs through
  `pm-exec` with its project's job confinement and the template's egress hosts, has no job record, and ends with its
  owner. A `shared` server ends after the fixed idle time of 900 s.
- Specification: `domain-extensions/07-catalogues.adoc#catalogue-server-templates`;
  `job-runtime/01-pipeline-and-subprocesses.adoc#local-upstream-servers`;
  `timeouts/02-runtime-leases-operator-web.adoc#upstream-server-idle-timeout`. Watch item: `PM-WATCH-JOB-52`.
- Built today: nothing. No class in `pm-*/src/main` starts an upstream server or reads a template; `upstream` occurs
  only in the configuration keys of item 5 of the source message.
- Prerequisite: the catalogue mechanism (`PLAN-CL-93` of the closure epic, running).

### 11. D3: the kit's fetches on the closed outbound list (Milestone 13)

- Target: the outbound-call guard's allow-list gains the kit's destination classes. The archive download is bounded and
  checked against its SHA-256. The git fetch of a pin is the providers epic's.
- Specification: `credentials-and-enrolment/03-audit-and-outbound-https.adoc#kit-fetches` and `#closed-outbound-list`;
  hub requirement `PM-ARCH-2`. Watch item: `PM-WATCH-TOOL-30`.
- Built today: `OutboundCallsArchTest.DESTINATION_CLASSES`
  (`pm-runtime/src/test/.../runtime/guard/OutboundCallsArchTest.java:165-176`) lists `EndpointClient`,
  `HuggingFaceSourceRepository` and `LfsBatchClient`. No kit class exists.

### 15. D5: qualification at the kit's intake (Milestone 13)

- Target: the model caller skips Qualify for `kit-labeller`, as it does for `judge` and `steward`. A task in the machine
  scope looks its record up in the artifact's set alone, against `machine-config.json`
  `project_defaults.qualification` and otherwise the compiled defaults. The screener of a kit item has its own corpus
  topic `kit-item`. `role_unqualified` at `kit-intake.screen` routes to `suspicious`; that route is unit text (item 18).
- Specification: `model-work/01-roles-and-configuration.adoc#model-caller` (Qualify) and `#qualification-records`
  (_In the machine scope_); `model-work/07-untrusted-text-screening.adoc#kit-screening` and `#kit-labeller`. Watch item:
  `PM-WATCH-TOOL-28`.
- Built today: `ModelCaller.skipsQualification` exempts only `judge` and `steward`
  (`pm-workflow/.../workflow/model/ModelCaller.java:120-121`). `RecordedQualification` reads the project's settings and
  looks in the project set first (`RecordedQualification.java:28-35`), and has no form for the machine scope.
  `kit-labeller` and `kit-item` occur nowhere in `pm-*/src/main`.

### 16. D6: an absent project `kit` (Milestone 13)

- Target: an absent project `kit` means the shipped items of the project's detected ecosystems and technologies. An item
  from outside the release is never a default. The project onboarding writes `kit` on confirmation; that write is unit
  text (item 18).
- Specification: `kits/04-levels-and-selection.adoc#kit-levels` (_Project_) and `#kit-project-adoption`.
- Built today: nothing. No class or schema in `pm-*/src/main` reads a project `kit`.

### 18. D7, with the unit text of D5, D6 and D9: the kit intake's terminals and call sites

- Target: `kit-intake` ends `recorded`, `refused` or `rejected`, its states take the caller's phase value, and its call
  states `project.kit`, `setup.checkout-skills`, `start-epic.kit` and `settings.kit-intake` each route all three
  outcomes.
- Specification: `state-catalogue/14-machine-onboarding.adoc#state-catalogue-kit-intake`;
  `state-catalogue/15-project-onboarding.adoc` (`project.kit-intake`, `:104-113`);
  `state-catalogue/06-setup-epic-other.adoc:201-203`. Watch item: `PM-WATCH-TOOL-28`.
- Built today: the default units and `StateCatalogueDriftTest` are content of `pm-mcp-server` in plan-marshall-mcp.
  pm-mcp-core ships no default `.pmwf`; all of its 195 are test fixtures. No engine work was found for this item in
  this repository. It is the owed-outside half of items 15 and 16.

### 19. R4-5: an envelope closes on a different `tools[]`

- Target: plan tasks share an envelope only when they carry the same `tools[]`, besides the same module and role.
- Specification: `model-work/06-envelopes-questions-deadlines.adoc` (item 5, _Envelope Sharing_);
  `kits/05-delivery.adoc#kit-delivery`.
- Built today: `EnvelopePacker` closes on another module, another role or the budget
  (`pm-workflow/.../workflow/envelope/EnvelopePacker.java:24-27`). `PlannedTaskSummary` has no `tools`
  (`EnvelopePacker.java:72`).
- Note: the source message suggests `PLAN-CL-46` (task envelope execution, Milestone 9) once the task's `tools[]` exists,
  with the kit's selection per task pulled forward into Milestone 9. The closure epic's orchestrator sends it here with
  the kit group; `decompose` of this epic decides whether it travels back to `PLAN-CL-46`.

## Not here

The kit's git fetch of a pin is the providers epic's (`pm-mcp-core-providers`). The `pm-e2e` native catalogue test and
the D5 corpus items go to plan-marshall-mcp, and the kit's client side (`PM-WATCH-CLIENT-24`, `PM-WATCH-CLI-33`) to
pm-mcp-clients; both were sent separately.

## Recommended action

Run `decompose` on this epic after the catalogue mechanism (`PLAN-CL-93`, closure epic) has landed, because item 10
rides on it. The owed-outside register (R24, plan-marshall-mcp) carries the default-unit text of item 18.
