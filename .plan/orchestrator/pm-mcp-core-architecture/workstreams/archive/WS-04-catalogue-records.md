# WS-04: Catalogue records

epic: pm-mcp-core-architecture

> Charter document for one workstream — a coherent slice of the epic with its own goal
> and surface. Lives at `workstreams/WS-04-catalogue-records.md` and is tracked in the
> `workstreams[]` field of the epic header, `status.json`. See
> `persona-plan-orchestrator/standards/orchestration-model.md` for the tier contract.

## Charter

This workstream owns the in-repository share of the catalogues of the document review of 2026-12-15 (decisions Z1, R4-17a, D8): the domain descriptors as whole-validated records, the build systems as records with their parsers looked up in registries, the language servers as records with the proposal of an executable from the login `PATH`, and the build check of the shipped labels. It closes when each of the three record families has its closed schema, a validator handed the registries' ids, refusing fixtures per rule, and (where this repository ships one) a shipped file whose members equal the values compiled today.

## Scope

- In scope: `pm-core` packages `core.domain` (the descriptor schema and validator, the labels check), the new `core.buildsystem`, `core.discovery` (the parser registry, the discovery and template consumers) and the schemas `fact-module-discovery.schema.json` and `job-record.schema.json` (the template source); `pm-runtime` packages `runtime.job` (the build-log parser registry, the record-backed default templates, the template source), `runtime.lsp` and `runtime.enrolment` (the language-server record and the proposal); the specifications `domain-extensions/07-catalogues.adoc` and `store-schemas/10-job-and-lesson-records.adoc` where the code contradicts them.
- Out of scope: the generic catalogue mechanism (`core.catalogue`: levels, merge, switch-off, provenance, the HMAC sidecar, the digest in `config_hash`, `catalogues[]`) and the registration of these records with it (PLAN-CL-93 of `pm-mcp-core-closure`); the shipped domain records with `domains.index`, the shipped records' build test, the native-image registration and the `pm-e2e` load (`plan-marshall/plan-marshall-mcp`, owed outside); replacing the closed `ProjectEnrolment.BuildSystem` enum.

## Plans

| Plan | Status | Notes |
|------|--------|-------|
| PLAN-AR-15-catalogue-records-and-parser-registries | staged | The descriptor members and whole validation, the build-system record and parser registries with their consumers, the labels check and the language-server record |

## Sequencing and Surface Notes

- PLAN-AR-15 follows PLAN-AR-09 (both edit `job-record.schema.json`). It shares `core-domain.adoc` with PLAN-AR-03 (an append on both sides) and `ModuleDiscovery` and `DiscoveryTemplates` with PLAN-AR-08 (a reader), so the gate decides the pairing on the disjointness count; PLAN-AR-08 closes `domain-extensions-and-architecture`, PLAN-AR-11 closes `build-parsers-and-gate-honesty`, and this workstream's package `catalogue-records` is closed by PLAN-AR-15 itself.
- Order with PLAN-CL-93 (closure epic) is a cross-epic fact checked by hand (R23): whichever plan lands second registers the three catalogues with the mechanism.
