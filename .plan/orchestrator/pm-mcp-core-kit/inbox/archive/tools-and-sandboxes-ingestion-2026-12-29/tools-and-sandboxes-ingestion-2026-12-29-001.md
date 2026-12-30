envelope_version=1
sender_type=orchestrator
sender_id=tools-and-sandboxes-ingestion-2026-12-29
epic=pm-mcp-core-kit
kind=finding
created=2026-12-29T23:00:17Z

# Fixed environment values of a server template, the source of a licence, and what a call sends (code follow-ups)

From the ingestion of ten sources on tools, sandboxes and MCP servers: analyses `twelve-mcp-projects.adoc` and `deepwiki-mcp.adoc` in `doc/articles/` of `plan-marshall-documentation`. The specifications landed with pm-mcp-core #1355 (`c3bae9e28`) and plan-marshall-documentation #312 (`a8c512d`). No code and no schema file was touched. "Built today" is read at `c3bae9e28`.

## 1. Fixed environment values of a server template

Target: the member `env_values` beside the allowlist `env`, its refusals with `catalogue_record_invalid`, its part in the effective record's digest, and the launch environment of a local upstream server. Stated in `doc/specification/domain-extensions/07-catalogues.adoc#server-template-environment` and `doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc#local-upstream-servers`; watch `PM-WATCH-TOOL-34`.

Built today: `pm-core/src/main/java/de/planmarshall/core/catalogue/ServerTemplate.java` holds `env` as a list of names (line 34); `ServerTemplateCatalogue.java:72-74` has the closed member sets without `env_values`; `server-template-v1.schema.json` has no such member, so the schema the specification includes is behind its prose; `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobEnvironmentComposer.java:170` (`forUpstreamServer`) passes allowlisted names only.

## 2. What a licence was read from

Target: `read_from` (`artefact` or `source_repository`) in the intake request, the confirmation and `kit/registry.json`. Stated in `doc/specification/kits/02-intake.adoc#kit-licence` and `doc/specification/store-schemas/12-machine-stores.adoc`.

Built today: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/KitLicence.java:22` is `record KitLicence(name, notice, reservedName)`, without a source; `KitItemRecord.java:52` stores it.

## 3. What a call to a remote server sends

Target: the confirmation of a remote server shows the host and, per recorded tool, the parameter names of its input schema; the registry records `sends_confirmed`; an unattended update requires unchanged parameter names. Stated in `doc/specification/kits/02-intake.adoc#kit-call-sends`, `doc/specification/kits/01-items-and-registry.adoc#kit-registry`, and the row `kit-intake.confirm` of `doc/specification/state-catalogue/21-kit-intake-and-harnesses.adoc`.

Built today: nothing is derived from the tools' input schemas at the intake.

## 4. No remote server shipped

Target: a release ships no active remote server (`doc/specification/kits/01-items-and-registry.adoc#kit-shipped`). No code follows from it beyond a check of the shipped set, if the epic wants one.

## Recommended actions

1. The new condition of an unattended update (item 3) touches what PLAN-KIT-21 builds; take it into that plan or a row after it.
2. Items 1 and 2 are a new plan or new rows; the plan of item 1 carries `PM-WATCH-TOOL-34` and the schema member.
3. The clients' share (the display in the intake of both clients, an argument or prompt for the licence source) is not sent yet: the operator names its epic.
