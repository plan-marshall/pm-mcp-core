# Epic: The kit: registry, intake, ecosystems, levels, local upstream servers and its fetches

slug: pm-mcp-core-kit

> Hand-written narrative for one epic under `.plan/orchestrator/pm-mcp-core-kit/`. The layout and
> authority contract live in the central standard — see
> `persona-plan-orchestrator/standards/orchestration-model.md`. The ledger JSON files
> (`status.json`, the `queue/{PLAN-ID}.json` rows) and `resume_anchor.md` are the machine
> authority; any statement here that conflicts with them is stale prose.
>
> START HERE and the Ordered Queue are not in this file. They live in the generated,
> git-tracked `queue-view.md` next to it. `queue-view.md` is never hand-edited. A merge conflict in
> it is never merged by hand: merge the source files, run
> `python3 .plan/execute-script.py plan-marshall:plan-orchestrator:orchestrator regenerate-view --slug pm-mcp-core-kit`
> on the merged tree, and `git add` the result.

## Vision

The code of pm-mcp-core that the kit (Milestone 13 of the hub roadmap) needs: the kit's registry and its levels, the
intake with its screening and qualification, the ecosystems, local MCP server templates and local upstream servers as
pool processes, and the kit's fetches on the closed outbound list. It is its own epic, split out of
`pm-mcp-core-closure` on the operator's word of 2026-12-16, because the closure epic's Vision counts only index
packages and the kit is milestone work that also reaches the providers, the server assembly and the clients. The epic
is done when each item below is built in this repository, verified against the specifications named in it, and the
parts owed outside this repository are delivered there. Staging has not started: no plan exists yet, and the first
step is `decompose`.

The sources are the message `doc-review-2026-12-15-001` (the adversarial document review of 2026-12-15, landed as
pm-mcp-core#968, merge `c60b9a1f3`), items 9 (the `ecosystems` half), 10, 11, 15, 16, 18 and 19, which the
orchestrator of `pm-mcp-core-closure` re-sends here as inbox message `pm-mcp-core-closure-001`. The decision ids are
the review's own (D3, D4, D5, D6, D7, R4-5, Z1). The "Built today" claims of those items were read at pm-mcp-core
`c7e7ec9b6`; every plan re-grounds them at its emit.

## Queue annotations

_None yet._

## Decisions

- 2026-12-16 — The kit work is its own epic, not a workstream of `pm-mcp-core-closure` (operator, 2026-12-16).
  Alternative: a kit workstream in the closure epic; rejected because of the Vision of that epic and the
  deliverable caps of its leftover plans. `parallelization_scope` 1 and plan profile `default` (operator, at `init`).
- 2026-12-16 — Not in this epic: the kit's git fetch of a pin (the providers epic, `pm-mcp-core-providers`), the
  `pm-e2e` native catalogue test and the D5 corpus items (plan-marshall-mcp), the kit's client side
  (`PM-WATCH-CLIENT-24`, `PM-WATCH-CLI-33`, in pm-mcp-clients). The catalogue mechanism the kit's templates ride on
  (item 1 of the message) is `PLAN-CL-93` of `pm-mcp-core-closure`: the kit's item 10 depends on it.

## Open Defects

_None._

## Watches

- The catalogue mechanism of `PLAN-CL-93` (`pm-mcp-core-closure`, running) is a prerequisite of item 10 (server
  templates) — re-check at its landing; `decompose` here must not start before the mechanism's shape is known.
- `PM-WATCH-JOB-52`, `PM-WATCH-TOOL-28` and `PM-WATCH-TOOL-30` are carried by items 10, 15/18 and 11.
