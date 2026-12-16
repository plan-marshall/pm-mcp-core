envelope_version=1
sender_type=orchestrator
sender_id=brief-ingestion-2026-12-16
epic=pm-mcp-core-kit
kind=finding
created=2026-12-16T14:37:55Z

# Kit: the evidence of a detected technology, shown by kit explain (code follow-ups)

## Where it comes from

The ingestion of `git-pkgs/brief` (analysis `doc/articles/brief-project-detection.adoc` in
plan-marshall-documentation). Its documents have landed: pm-mcp-core #1005 (merge `6146d0f81`) and
plan-marshall-documentation #262 (merge `3b627433a`; `PM-SKILL-6`, and the roadmap's Milestone 13 item on the label
vocabulary, which is pulled forward into Milestone 8). The operator routed this work to this epic on 2026-12-16. No code
was touched.

## Decision: per technology, the module record keeps the evidence, and `kit explain` shows it

Package: the kit work of Milestone 13, pulled forward into Milestone 8 for the deliverable labels.

Target:
- When the module discovery runs a technology's detection rule, the module record keeps two things per detected
  technology: the predicate of the rule that held (build system, packaging, dependency coordinate, module path glob or
  file existence), and what it matched (the build system, the coordinate or the repository-relative path). It is the
  first predicate that held, in the rule's order.
- No confidence grade is derived.
- `kit explain --task <task_id>` shows the evidence beside a matched technology label, so a wrongly detected technology
  can be traced to its cause.

Specification:
- `doc/specification/kits/03-labels-and-match.adoc#technology-evidence` (in _Detection rules_, `#kit-labels`).
- `doc/specification/kits/04-levels-and-selection.adoc#kit-task` (_Resolution_).

Requirement: `PM-SKILL-6`, the bullet on computing a task's kit.

Built today (pm-mcp-core `704e0052b`): nothing to extend yet. No Java source of pm-mcp-core mentions technologies,
technology detection rules or `kit explain` (`git grep -i technolog -- '*.java'` finds nothing). The descriptors'
`kit.technology` fields are specified in `domain-extensions/01-four-axis-architecture.adoc` (_Ecosystems and
technologies_). The descriptor validation of optional skills that carry a technology is planned in PLAN-AR-15 of
`pm-mcp-core-architecture` (its deliverable 4).

## Recommended actions

1. When `decompose` stages the label vocabulary and the technology detection, record the evidence in the same
   deliverable that writes a module's `technologies`. Recording it later would need a second change to the module
   record.
2. Put the display in `kit explain` into the deliverable that records a task's `skills[]` with their reasons.
3. The detection rules run with the module discovery, which belongs to `pm-mcp-core-architecture` (`core.discovery`).
   Where the record's shape is written, align the seam with that epic's plans (PLAN-AR-15 and the module record). The
   discovery follow-ups of the same ingestion went to that epic as `brief-ingestion-2026-12-16-001` (pm-mcp-core
   #1006).
