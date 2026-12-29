# WS-08: A registered item stays what was checked, and its updates

epic: pm-mcp-core-kit

> Charter document for one workstream, tracked in the `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

An item is checked at its intake; this workstream covers what happens to it afterwards: it is taken out of use when it is no
longer what was checked, and it is replaced by a newer release with the operator's confirmation or under a remembered
consent. The workstream is done when no changed skill, server or program is used unnoticed and an update without a question
is applied only where its intake raised nothing. Cut on the operator's word of 2026-12-29.

## Scope

- In scope: `pm-runtime` `runtime.kit` and `runtime.upstream`; the consents, report kinds and attention kinds of `pm-core`.
- Out of scope: the relay, the units and the local API (`plan-marshall-mcp`), the clients (`pm-mcp-clients`), the runtime's own
  upgrade (blocked outside, `closing-register.md` of `pm-mcp-core-closure`).

## Plans

| Plan | Notes |
|------|-------|
| PLAN-KIT-20-a-registered-item-is-refused-when-it-changed | first; takes over deliverable 6 of PLAN-KIT-16 |
| PLAN-KIT-21-updates-under-a-remembered-consent | after PLAN-KIT-20 |
