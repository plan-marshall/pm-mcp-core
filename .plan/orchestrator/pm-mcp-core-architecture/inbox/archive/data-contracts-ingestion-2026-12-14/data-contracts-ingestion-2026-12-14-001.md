envelope_version=1
sender_type=orchestrator
sender_id=data-contracts-ingestion-2026-12-14
epic=pm-mcp-core-architecture
kind=finding
created=2026-12-14T12:30:48Z

# A schema and a consequence for the architecture enrichment (code follow-up)

Where it comes from: the analysis `doc/articles/data-contracts-executable-governance.adoc` of plan-marshall-documentation,
landed with pm-mcp-core #926 (`f7efdd78`) and plan-marshall-documentation #241 (`f36c1cc5`). No code was touched.

## Decision and its code

- Package: `domain-extensions-and-architecture` (Milestone 6), the epic's scope.
- Target: `.marshall/project-architecture/<module>/enriched.json` gets a closed schema file in the module that writes
  it, with `format_version`, and a refusing fixture per rule; an invalid file degrades: the module is read without its
  enrichment, and the architecture query's result names the refused file.
- Specification: `doc/specification/domain-extensions/06-configuration.adoc#config-file-kinds` (row "Architecture
  enrichment"); watch item `PM-WATCH-EXT-43` (its guard names the fixture).
- Built today (`origin/main` at `f7efdd782`): no Java source names `enriched.json` or `project-architecture`, and no
  schema file for it exists; the layout is only named in `domain-extensions/06-configuration.adoc#config-split`.

## Recommended actions

1. Take it into the plan of the epic that writes or reads the enrichment (AR-08, which closes
   `domain-extensions-and-architecture`, or the plan that builds the enrichment); carry `PM-WATCH-EXT-43`.
2. Nothing else of this ingestion is for this epic; the version pin and the sanity-check files went to
   `pm-mcp-core-closure`.
