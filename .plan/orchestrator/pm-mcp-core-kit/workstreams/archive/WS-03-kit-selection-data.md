# WS-03: The data of the kit's selection

epic: pm-mcp-core-kit

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-03-kit-selection-data.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

Items 9 (the `ecosystems` half) and 16 of the message (STORE-68, D6): the two stores the kit's levels read and the
default that holds while the project has chosen nothing. The machine's `ecosystems` in `machine-config.json` (always
holding `general`), the project's `kit` in `local-config.json`, and the rule that an absent `kit` means the shipped items
of the project's detected ecosystems and technologies and never an item from outside the release. The workstream is done
when the schemas and codecs carry both keys and the default is a pure, tested function of its inputs.

## Scope

- In scope: `ecosystems` in the machine configuration schema and codec; `kit` in the local configuration schema and
  reader; the default whitelist of a project without `kit`.
- Out of scope: the write of `kit` at the project's onboarding and the call states (item 18, owed outside); the
  machine's kit registry stores and the label match rule (kits/01, kits/03: no item of the message builds them, see the
  epic's Watches); the `transcribe` half of STORE-68 (PLAN-CL-74 D1 of the closure epic).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-KIT-05-kit-selection-data | staged | `ecosystems`, the project `kit`, the default whitelist |

## Sequencing and Surface Notes

- KIT-05 shares the machine configuration schema, codec and their tests with PLAN-CL-74 D1 (closure, staged): five
  shared files, an overlap the operator is asked about if CL-74 is in flight at the emit, otherwise none.
- The default whitelist reads the shipped items: the skills of the shipped domain records (PLAN-AR-15 of the
  architecture epic) and the local servers of the shipped template records (PLAN-KIT-01). It waits for both.
