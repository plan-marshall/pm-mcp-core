envelope_version=1
sender_type=orchestrator
sender_id=atlas-ingestion-2026-12-22
epic=pm-mcp-core-closure
kind=finding
created=2026-12-22T21:21:50Z

# The successor of a replaced record in the knowledge search (code follow-ups)

From the ingestion of Atlas, a memory server whose search answered questions about replaced records with the old record
(analysis `doc/articles/atlas-local-mcp-server-repository.adoc` of plan-marshall-documentation), on the operator's
decision. The specification landed in plan-marshall-documentation #279 (`a32a6c4`). No code was touched, and nothing
changed in the documents of this repository. The anchors below state the rules; this message restates none beyond the
target. Built today is read at `c6cdb5efb`.

## 1. A replaced record names its successor (Milestone 12, no package yet)

- Target: a hit of `pm://project/knowledge` on a superseded ADR, or on a lesson retired as merged or superseded, names the
  record that replaced it, and that record is listed ahead of it, so that a planning role reads the ruling in force first.
- Specification: plan-marshall-documentation `doc/specification/mcp-tools/03-resource-uris.adoc#knowledge-resource`;
  requirement `PM-TOOL-3`; the roadmap item of Milestone 12 for the knowledge search. No watch item.
- Built today:
  - The knowledge search itself is not built: no class under `src/main` of this repository or of plan-marshall-mcp names
    it, and no package of `doc/plans/` and no plan of this epic was found that holds it.
  - A lesson's successor is stored: `Retired.into` in
    `pm-core/src/main/java/de/planmarshall/core/store/LessonFrontMatter.java:665`, set exactly for `merged` and
    `superseded` (`:688`).
  - An ADR's successor stands only in the text of its status section, and nothing parses it. The 21 superseded ADRs of this
    repository write it in several forms: a link, "ADR 036", "ADR workflow-task/009", "in part", more than one successor, or
    a work package instead of an ADR.
    `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/AdrLandingNumbers.java` holds patterns for links and
    mentions of ADR numbers, for the renumbering at landing.

## Recommended actions

1. Decide where the knowledge search is built: a new package for the Milestone 12 item, or a named dependency outside this
   repository. The successor rule is a part of it and no plan of its own.
2. The plan that builds it tests the forms above, a chain of two replacements, a successor that does not match the query
   itself, and a status that names no ADR.
3. Sent elsewhere: nothing; no other repository has a share.
