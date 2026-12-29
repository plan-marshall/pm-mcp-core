envelope_version=1
sender_type=orchestrator
sender_id=agent-supply-chain-ingestion-2026-12-29
epic=pm-mcp-core-kit
kind=finding
created=2026-12-29T19:04:05Z

# The pin of a local MCP server verified before every start, and consents to updates (code follow-ups)

## Where it comes from

The ingestion of two articles, analysed in `plan-marshall-documentation` (`doc/articles/agent-supply-chain.adoc`,
`doc/articles/weights-were-clean.adoc`), and the operator's decisions of 2026-12-29 on updates. Landed as documents
only: pm-mcp-core#1343 (merge `ddea2c05b`), pm-mcp-clients#1044 (merge `cd35312d8`), plan-marshall-documentation#308
(merge `308c95d`). No code was touched. "Built today" was read at pm-mcp-core `ddea2c05b`.

## Decision 1: the program of a local upstream MCP server is verified against its pin before every start

Milestone 13, the kit's local upstream servers. Before every start the launcher computes the digest of what the
template record's `package` pins from the files on disk and starts nothing when it differs, when a file cannot be read,
or when the first `argv` element is no absolute path; the refusal is `program_unverified` and makes the item `refused`.

- `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc#upstream-program-pin`
- `doc/specification/domain-extensions/07-catalogues.adoc#server-template-pin` (what the pin of an `executable` and of
  a `package` covers)
- `doc/specification/kits/01-items-and-registry.adoc#kit-registry` (status `refused`, reason `program_unverified`)
- `doc/implementation-watch/job-runtime.adoc#PM-WATCH-JOB-52` (guard fixtures)

_Built today_: `pm-runtime/src/main/java/de/planmarshall/runtime/upstream/UpstreamServerLauncher.java` resolves the
template through `TemplateVerdict.evaluate` (line 229) and computes no digest of any file. `UpstreamRefusal.Reason`
(`UpstreamRefusal.java:37-53`) holds `template_unknown`, `update_available` and `proxy_not_allowlisted` among its
values and no `program_unverified`. The description of `sha256` in
`pm-core/src/main/resources/de/planmarshall/core/catalogue/server-template-v1.schema.json:20` does not say what is
hashed.

## Decision 2: an update of a kit item is confirmed by default, and a consent remembered per type applies it without the question

Milestone 13. The confirmation of an update offers `confirm_remember`, which remembers `update_kit_skill`,
`update_kit_server` or `update_project_skill` (for the item's project). While the consent of an item's type is
remembered, the runtime runs the intake by itself on an item that is `update_available` with a pin and replaces it
only where the intake raises nothing; it writes the report `kit.updated`.

- `doc/specification/kits/01-items-and-registry.adoc#kit-unattended-update` (the conditions, what is never updated)
- `doc/specification/store-schemas/12-machine-stores.adoc#update-consents` and the five rows of the consent table
- `doc/specification/state-catalogue/21-kit-intake-and-harnesses.adoc#state-kit-intake.confirm`,
  `doc/specification/state-catalogue/14-machine-onboarding.adoc#state-onboard.kit-update`
- `doc/implementation-watch/kits.adoc#PM-WATCH-TOOL-33`
- the report kinds: `plan-marshall-documentation/doc/specification/runtime-model/02-local-api-resources.adoc#reports`

_Built today_: `pm-core/src/main/java/de/planmarshall/core/config/ConsentKind.java` ends with
`ACCEPT_UNENFORCED_EGRESS` (line 74) and has none of the five kinds; the `enum` of
`pm-core/src/main/resources/de/planmarshall/core/config/consents.schema.json:19` lacks them, and its `project_id`
rule names three kinds only. `KitIntake.confirm` (`pm-runtime/.../runtime/kit/KitIntake.java:166`) is the only way
to the record. `pm-core/src/main/java/de/planmarshall/core/store/ReportKind.java` ends with `SYSTEM_CLEANUP_DUE`
(line 63), and the `enum` of `report-event.schema.json:17` has neither `kit.updated` nor `system.upgraded`.

## Decision 3: the daily lookup of newer releases under `check_kit_updates`, and the pin of a release

Milestone 13. While `check_kit_updates` is remembered the runtime looks up every item's recorded release source at
most once a day; the release document may carry `pin` (`url` on the host of the recorded source, `sha256`), which
makes the item `update_available` with that pin.

- `doc/specification/kits/01-items-and-registry.adoc#kit-release-pin`, `#kit-registry` (_Check_)
- `doc/specification/timeouts/02-runtime-leases-operator-web.adoc#kit-check-interval`
- `doc/specification/credentials-and-enrolment/03-audit-and-outbound-https.adoc#kit-fetches`
- `doc/implementation-watch/kits.adoc#PM-WATCH-TOOL-30` (amended guard)

_Built today_: `pm-runtime/.../runtime/kit/ReleaseLookup.java` reads `latest_release` and `published` (lines 47, 340)
and no `pin`; nothing calls it on a schedule.

## Decision 4: the unattended upgrade under `install_release`

Outside the kit's scope (runtime lifecycle), sent here with the rest because one decision made all four. The
operator's upgrade may carry `remember: true`; while `install_release` is remembered the runtime upgrades by itself
as soon as no job and no task runs, and writes `system.upgraded`.

- `doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc#unattended-upgrade`

_Built today_: no class of `pm-core` or `pm-runtime` besides `ConsentKind` names `check_updates`.

## Recommended actions

1. Decision 1 into a plan of the local upstream servers' workstream; it carries `PM-WATCH-JOB-52` and adds
   `program_unverified` to `UpstreamRefusal.Reason` and the wording of `sha256` in the template schema.
2. Decisions 2 and 3 into one or two plans that carry `PM-WATCH-TOOL-33`: the consent kinds with schema and codec,
   the unattended path of the intake, the report kinds, the lookup with its interval and the `pin` member.
3. The machine unit leaving its rest on `kit_update_due` was written against the resident-rest rule and not run
   through the workflow verification; the plan that builds it checks it and corrects the state catalogue where the
   verifier refuses it.
4. Decision 4 is for the epic that holds the runtime's lifecycle; re-send it there if it is not this one.
5. The assembly's share (the acts, the local API, `kit_refused` listing `program_unverified`) is owed to
   `plan-marshall-mcp`, which has no epic; record it in `doc/plans/owed-outside.adoc`. The clients' share was sent
   to `ui-improvements-3` of `pm-mcp-clients`.
