# WS-02: The kit's intake, fetches and model work

epic: pm-mcp-core-kit

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-02-intake-and-model-work.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

Items 11, 15 and 19 of the message (D3, D5, R4-5, Milestone 13): what the kit's intake needs from the engine. The fetch
of an archive source on the closed outbound list, the qualification rules of the intake's model tasks (the labeller is
exempt, the screener of a kit item has its own topic, a task in the machine scope is qualified against the machine's
levels), the envelope that closes on a different `tools[]`, and the server's flag on an absolute address in a skill's text
(level 2 of the intake). The workstream is done when each is built in
`pm-runtime`, `pm-core` or `pm-workflow` and verified against the spec sentence it implements.

## Scope

- In scope: the archive download with its SHA-256 check and the kit's destination classes on the outbound-call guard's
  allow-list; the `absolute_url` flag on a skill's cleaned text; `kit-labeller`, the machine-scope qualification lookup,
  the topic `kit-item`; `tools[]` in the envelope packer.
- Out of scope: the git fetch of a pin (the providers epic, `pm-mcp-core-providers`); item 18, the call states and the
  default units of the intake (`pm-mcp-server` in plan-marshall-mcp, owed outside, R24); the server-fixed prompt
  `kit-item`, the shipped role artifact `kit-labeller` and the corpus items (content of the assembly).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-KIT-03-kit-fetches | staged | The archive download, the release lookup, the allow-list entries and the `absolute_url` flag |
| PLAN-KIT-04-kit-model-work | staged | `kit-labeller` exempt, the machine scope, the topic `kit-item`, `tools[]` in the packer |

## Sequencing and Surface Notes

- The two plans touch no common file and may run in either order.
- KIT-03 appends to `OutboundCallsArchTest.DESTINATION_CLASSES` and to `runtime-guard.adoc`; other plans of the other
  epics append to the same list (PLAN-CL-74's speech provider client), an append on every side.
- KIT-04 rewrites `EnvelopePacker.java`, which PLAN-CL-46 (closure, staged) also declares: one shared file, no prompt.
