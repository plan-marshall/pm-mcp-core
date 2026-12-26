envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-kit
epic=pm-mcp-core-architecture
kind=finding
created=2026-12-26T15:50:03Z

# A domain's `file_exists` rule does not see a file the crawl does not record

Found by PLAN-KIT-10 (#1264, `c0e897abe`), confirmed there and not repaired (ADR `core-discovery/014`).

- **Path**: `DeclarativeDomainAxisA.evaluateApplicability` asks `rule.when().matches(moduleFacts)`, and `file_exists` reads the module record's `files`. The crawl puts only descriptors, source and test directories, plugin names and link targets there.
- **Effect**: an applicability rule of a domain on any other file, such as a `Dockerfile` or a tool's configuration file, never holds on a crawled project, and nothing says so.
- **For the kit** the same gap is closed: the crawl answers such a rule itself and keeps the evidence with the technology, so the stored `files` and the drift report are unchanged. A domain's rules are evaluated later, from the stored record, so the answer needs a place there.
- Not checked: whether a shipped domain has such a rule today; the descriptors are content of `plan-marshall-mcp`.

To decide by this epic: carry it, or record it as accepted before the close.
