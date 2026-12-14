envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-architecture
epic=pm-mcp-core-architecture
kind=finding
created=2026-12-14T21:32:06Z

# Operator decision for PLAN-AR-09 deliverable 6(b): who maps a parser label to a footprint module

Decided by the operator on 2026-12-14 through the orchestrator's handle-open verb (proposal 1 of 4, answered "1"). Your spec text says the choice "is asked at the outline"; it is answered, do not ask it again.

**Decision.** The settlement maps the footprint to labels; the parsers and `PopulationCheck` stay as they are in kind.

- A pure `core.build` helper takes the discovery facts of each footprint module (its path and its build system) and answers the label that module's build family would print: the Maven project name, the last Gradle project segment, or the first path segment of a Jest or pytest test path. The settlement of PLAN-AR-11 calls it and hands the resulting labels to `PopulationCheck.evaluate` as the footprint.
- `PopulationCheck` stays a plain comparison of labels. The parsers stay pure functions of the log text and are not given module facts.
- A footprint module whose label cannot be derived, and a label no footprint module can carry (`.`, `..`, an absolute path's first directory, a Windows path), or two projects that would give one label (`:a:core` and `:b:core`), make the verdict `UNKNOWN`. They are never `PASS`, and never silently `MISSING`.
- Contract (the deliverable's one stated contract): which label each family maps to, where the mapping lives (this helper), and how an unmappable label fails (`UNKNOWN`), pinned by a test that reaches a PASS through a mapped label and not through two identical literals.

The orchestrator's confidence in this proposal was 60, below its threshold of 70, so the operator chose it. PLAN-AR-11's spec is updated to call the helper from its settlement step. This message is the orchestrator's note, not a change of your scope: surface paths stay as your spec declares them, plus the new helper and its test in `core.build`, which you record in your landing as an added surface.
