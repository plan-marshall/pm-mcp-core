# WS-08: A registered item stays what was checked, and its updates

epic: pm-mcp-core-kit

> Charter document for one workstream, tracked in the `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

An item is checked at its intake; this workstream covers what happens to it afterwards: it is taken out of use when it is no
longer what was checked, and it is replaced by a newer release with the operator's confirmation or under a remembered
consent. The workstream is done when no changed skill, server or program is used unnoticed and an update without a question
is applied only where its intake raised nothing. Cut on the operator's word of 2026-12-29. Since 2026-12-30 it also covers the
fixed environment values of a server template, which are part of what an item pins.

## Scope

- In scope: `pm-runtime` `runtime.kit` and `runtime.upstream`; the consents, report kinds and attention kinds of `pm-core`; the
  server template catalogue of `pm-core` and the environment of a local server.
- Out of scope: the relay, the units and the local API (`plan-marshall-mcp`), the clients (`pm-mcp-clients`), the runtime's own
  upgrade (blocked outside, `closing-register.md` of `pm-mcp-core-closure`).

## Plans

| Plan | Notes |
|------|-------|
| PLAN-KIT-20-a-registered-item-is-refused-when-it-changed | shipped 2027-01-01 (#1374); leftovers in PLAN-KIT-22, 23 and 24 |
| PLAN-KIT-21-updates-under-a-remembered-consent | shipped 2027-01-02 (#1391); leftovers in PLAN-KIT-24: the consents, the pin of a release, what a licence was read from, what a remote call sends |
| PLAN-KIT-22-fixed-environment-values-of-a-server-template | runs since 2027-01-02; also the licence a template states, and the leftovers of PLAN-KIT-20 at the launcher |
| PLAN-KIT-24-the-unattended-update-of-an-item | after PLAN-KIT-22 and PLAN-CL-121; also the leftovers of PLAN-KIT-21; cut out of PLAN-KIT-21 on 2026-12-30 |
