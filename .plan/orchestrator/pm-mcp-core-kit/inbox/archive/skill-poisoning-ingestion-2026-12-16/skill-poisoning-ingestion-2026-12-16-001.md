envelope_version=1
sender_type=orchestrator
sender_id=skill-poisoning-ingestion-2026-12-16
epic=pm-mcp-core-kit
kind=finding
created=2026-12-16T15:32:31Z

# Kit intake: the server's flag on an absolute address in a skill (code follow-ups)

## Where it comes from

The ingestion of the CVERC skill-poisoning report, analysed in plan-marshall-documentation
`doc/articles/skill-poisoning-cverc.adoc`. The documents landed as pm-mcp-core#1011 (merge `7fd00a538`) and
plan-marshall-documentation#263 (merge `3ff6f435`). No code was touched.

## Decision: an absolute address in a skill's text makes it suspicious at intake

Milestone 13 (the kit's intake, pulled forward from Milestone 14). At level 2 of the intake, the server marks every
absolute address that level 1 leaves in a skill's text as a span of its file with the reason `absolute_url`. Such an
address is a scheme followed by `://`, written bare in prose or inside code; a link to one is already refused at level
1. A skill with such a span is `suspicious` whatever the screener's verdict. The flag is computed on every intake from
the cleaned text, is never taken from the verdict cache, and its spans are shown beside the screener's. The operator
chose a flag over a refusal.

Specification:

- `doc/specification/kits/02-intake.adoc#kit-intake` (_Level 2_)
- `doc/specification/model-work/07-untrusted-text-screening.adoc#kit-screening` (_The server's flag_)
- `doc/specification/state-catalogue/14-machine-onboarding.adoc#state-catalogue-kit-intake` (`kit-intake.screen`: a
  `clean` verdict with a flag span goes to `kit-intake.suspicious`)
- Watch item `doc/implementation-watch/kits.adoc#PM-WATCH-TOOL-31`

_Built today_ (pm-mcp-core `origin/main` at `7fd00a538`):

- No kit intake code exists in this repository: `git grep -i "kit-intake\|KitIntake\|absolute_url" -- '*.java'` finds
  nothing.
- `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/IngestionValidator.java:73` builds its `commonmark` parser
  without the autolink extension (`Parser.builder().build()`), so a bare address stays plain text and only a `Link`
  node is checked (`checkLink`, `:117`). This is the gap the flag closes for skills.
- `pm-core/src/main/java/de/planmarshall/core/role/qualification/Topic.java:22` has no `kit-item` member yet;
  PLAN-KIT-04 deliverable 3 adds it.

## Recommended actions

1. Take the scan into the plan that builds the intake's level 2 in this repository. The scan finds the absolute
   addresses in a skill's cleaned files and returns the spans with their offsets; a `clean` verdict plus a span makes
   the skill `suspicious`. If no staged plan owns level 2, decide whether it joins PLAN-KIT-04 (model work) or waits
   for the intake plan. The route of `kit-intake.screen` (a `clean` verdict with a flag span goes to
   `kit-intake.suspicious`) is unit content of `pm-mcp-server` in plan-marshall-mcp. It belongs with the route of
   `role_unqualified` that PLAN-KIT-04's "Out of scope and owed" already names there (item 18).
2. The plan that builds the flag carries `PM-WATCH-TOOL-31`. Its guard uses a screener stub that returns `clean`, the
   address in prose, in inline code, in a fenced block of language `text` and in a supporting file, the same items with
   a cached `clean` verdict, and the matched twins without the address.
3. The `kit-item` corpus items, which now name the dropper shapes as matched pairs (roadmap, Milestone 14 pulled into
   13), belong to plan-marshall-mcp `test/model/verification/`. That repository has no orchestrator epic, so they stay
   on the roadmap item and are not sent anywhere.
