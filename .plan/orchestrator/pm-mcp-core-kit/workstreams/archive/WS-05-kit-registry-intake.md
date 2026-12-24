# WS-05: The kit's registry and intake

epic: pm-mcp-core-kit

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-05-kit-registry-intake.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

The machine's kit registry stores and codecs (`store-schemas/12-machine-stores.adoc#kit-registry`, `kits/01`), the hardening
of the fetchers PLAN-KIT-03 built, and the intake driver (`kits/02-intake.adoc`) that runs fetch, level 1, screening,
labelling and the operator's confirmation over ports. The second `decompose` of the epic for `roadmap.adoc:902` and `:903`,
with the KIT-03 minors (the security one first). The workstream is done when an item can be taken in through the ports and
recorded in the registry, with the model calls and the unit text owed outside.

## Scope

- In scope: `pm-runtime` package `runtime.kit` (registry store, vocabulary store, check and update data, imports; fetcher
  hardening; the intake driver on ports); the decision where a source's release URL comes from.
- Out of scope: the git fetch of a pin (the providers epic); the model-call adapters, the role artifact `kit-labeller`, the
  server-fixed prompt and the intake units' call states (`plan-marshall-mcp`); the operator's acts and forms
  (`pm-mcp-clients`).

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-KIT-07-kit-fetch-hardening | staged | KIT-03 minors, the credential in an exception message first |
| PLAN-KIT-09-kit-registry-stores | staged | item record, store, vocabulary store, check, update diff, imports |
| PLAN-KIT-11-kit-intake-driver | staged | the driver, the release-source decision, the lookup comparison |

## Sequencing and Surface Notes

- KIT-07 before KIT-11 (one package, the driver builds on the hardened fetchers); KIT-09 depends on KIT-06's vocabulary.
