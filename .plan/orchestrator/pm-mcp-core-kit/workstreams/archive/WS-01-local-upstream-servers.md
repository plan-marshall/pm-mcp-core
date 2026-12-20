# WS-01: Local upstream servers

epic: pm-mcp-core-kit

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-01-local-upstream-servers.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

Item 10 of the message (Z1, D4, Milestone 13): a local MCP server is started only from a record of the catalogue of
local server templates, as a confined pool process like a warm language server, and ends with its owner. The workstream
is done when the template records are read through `core.catalogue`, a `template_id@version` reference resolves against
the effective record, and a fixture template starts through `pm-exec` under the confinement of a job of its project,
reaches only its `egress_hosts`, takes no job record, and ends with its worker, its worktree, the 900 s idle time, the
drain or a closed `stdin`.

## Scope

- In scope: the record family `server-templates` (schema `server-template-v1`, validator, shipped file) and the kit item
  reference; the pool process of an upstream server (launch, confinement, egress, ownership, idle timeout, crash end).
- Out of scope: the offer of an upstream server's tools through the job relay and the operator's endpoints (the assembly,
  MCP Tools Specification); the intake of a server item and the screening of its tool descriptions (kits, PLAN-KIT-03
  and PLAN-KIT-04); a remote upstream server (already on the closed outbound list); which servers the release ships.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-KIT-01-server-template-catalogue | staged | The records, the validator, the shipped file and the item reference |
| PLAN-KIT-02-upstream-server-pool | staged | The pool process of a template: launch, confinement, egress, owner end, idle time |

## Sequencing and Surface Notes

- KIT-02 reads the effective template record KIT-01 builds, so KIT-01 lands first.
- KIT-01 rides on `core.catalogue` (PLAN-CL-93, landed as #991). The catalogue digest in `config_hash` and
  `EffectiveConfiguration.catalogues` have no production caller yet (closure Open Defect M2); KIT-01 does not add one.
- KIT-02 touches `runtime.job` (`PmExecLauncher`, `JobConfinementComposer`, `JobEnvironmentComposer`,
  `WorkerEgressProxy`), which running closure plans also change; `corpus cross-check` decides at the emit.
