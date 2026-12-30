# WS-06: The kit's delivery to the task, and its model-work leftovers

epic: pm-mcp-core-kit

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-06-kit-delivery-and-corpus.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

What carries the selected kit to a running task and keeps the kit's model work honest: the task record's `tools[]` source
(`PM-WATCH-DISP-90`), the plan kit in the plan instance, a change reaching a running plan only through `adopt`; the
leftovers of PLAN-KIT-04 (the `kit-item` topic rule, the machine qualification checks); and the `kit-item` items of the
model verification corpus. The workstream is done when a task's `skills[]` and `tools[]` reach the envelope and the kit's
corpus topics are in `pm-corpus`.

## Scope

- In scope: `pm-core` task record and schema, `pm-workflow` envelope and plan instance; role qualification and topic rule;
  `pm-corpus` items for the topic `kit-item`.
- Out of scope: the assembly's adaptation to `ModelJob` and `ModelQueue`, the artifact-set record writer, the `ModelCaller`
  adapters of the intake ports (`plan-marshall-mcp`); the public data set rows (`pm-mcp-verification`).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-KIT-16-kit-task-delivery-and-plan-kit | staged | `tools[]` producer, plan kit, adopt; PLAN-SE-02 has landed; its read of a refused skill moved to PLAN-KIT-20 |
| PLAN-KIT-17-kit-model-work-leftovers | staged | `kit-item` topic rule, machine qualification checks; waits outside on PLAN-CL-38 |
| PLAN-KIT-19-kit-item-corpus-items | staged | placement decided 2026-12-21: `pm-corpus` here (the 2026-12-16 decision is superseded); corrects the owed-outside row |
| PLAN-KIT-23-the-screening-of-an-intake-and-the-kits-levels | staged | cut out of PLAN-KIT-16 on 2026-12-30; works in `runtime.kit` alone |

## Sequencing and Surface Notes

- KIT-16 and KIT-17 share `EnvelopePacker` tests in `pm-workflow` and both overlap the closure epic's PLAN-CL-38 branch
  (`EnvelopeAllocator`, `EnvelopePacker`, `ModelCaller`, `MachineQualification`): start after CL-38 has landed; KIT-16 also shares `PlanTaskRecord` and the task schema with PLAN-CL-87 and files with CL-41 and CL-99.
