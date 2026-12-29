envelope_version=1
sender_type=orchestrator
sender_id=t3-code-ingestion-2026-12-28
epic=pm-mcp-core-kit
kind=finding
created=2026-12-28T21:01:56Z

# Only the tools that were checked reach a worker (code follow-up)

Source: the comparison with T3 Code (https://github.com/plan-marshall/plan-marshall-documentation/blob/main/doc/articles/t3-code-life-t3code-topics.adoc). The operator decided every point. Documents: pm-mcp-core #1328 (2492d59d3), pm-mcp-clients #1028 (90f341fc2), plan-marshall-documentation #301 (d37323572). No code was touched. The linked sections are the only statement of each rule.

Target (Milestone 13): https://github.com/plan-marshall/plan-marshall-documentation/blob/main/doc/specification/mcp-tools/02-service-and-skill-tools.adoc#kit-server-tools and the status `refused` with the reason `tools_changed` in https://github.com/plan-marshall/pm-mcp-core/blob/main/doc/specification/kits/01-items-and-registry.adoc, watch PM-WATCH-TOOL-32 (in plan-marshall-documentation).

_Built today_ (`97b5f0a9c`): `ServerConnector.tools` reads `tools/list` at the intake only, so a description that changes later would reach a worker unchecked. `KitRegistryStore.changeStatus` and `KitStatus.refused(reason)` exist and have no production caller. `changeStatus` refuses with `replacement_invalid` where the server takes the place of a shipped item (`withReplacing`, `KitRegistryStore.java:270`), and an unchanged server added again ends in `pin_unchanged` without a look at its status; the specification now asks for both to work.

Recommended actions:

1. Fit it to the staged plans: deliverables 6 and 8 of PLAN-KIT-16 touch the same place.
2. The wiring of the server pool stays owed to `pm-mcp-server`, as `doc/plans/owed-outside.adoc` records.
