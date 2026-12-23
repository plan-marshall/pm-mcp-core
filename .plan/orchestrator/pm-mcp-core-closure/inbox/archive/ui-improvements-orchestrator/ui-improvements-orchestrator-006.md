envelope_version=1
sender_type=orchestrator
sender_id=ui-improvements-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-23T09:20:33Z

The 24 glyph names of a project's identity mark, for PLAN-CL-13 Deliverable 8 (f) and F5 of `landings/PLAN-CL-97.md`. Read at pm-mcp-core origin/main b8ee2c904 and pm-mcp-clients origin/main a48da11e on 2026-12-23.

Deliverable 8 (f) asks that the 24 glyph names be shown to equal the clients' set. They do not: 13 of 24 match. The cause is our request: item 3 of ui-improvements-orchestrator-002 said "a glyph name from a set of 24 the client draws" and did not list the names, so PLAN-CL-97 had none to read.

- In both (13): `anchor`, `bolt`, `cloud`, `compass`, `drop`, `flame`, `key`, `leaf`, `moon`, `mountain`, `rocket`, `tree`, `wave`.
- Clients only (11): `bridge`, `cup`, `feather`, `fish`, `gem`, `kite`, `lantern`, `planet`, `shell`, `spark`, `sprout`.
- Core only (11): `bell`, `circle`, `diamond`, `heart`, `hexagon`, `shield`, `snowflake`, `square`, `star`, `sun`, `triangle`.

The clients' set is the first two lines together. It is stated in pm-mcp-clients `doc/design/web-app/components-identity.adoc`, section "The Glyph Set", with one drawing per name in `pm-web-app/src/lib/icons/identity/`. The operator kept this set when the clients built the mark on the wire (pm-mcp-clients #924). The design leaves out `star` and `bell` on purpose, because those shapes already mean something in the app.

Request: take the clients' 24 names into `IdentityGlyph`, into Store Schemas, Project Enrolment Store (`doc/specification/store-schemas/11-enrolment-store.adoc:43`), and into `ProjectMarkTest.closedGlyphList`. Until then core refuses the eleven names of the second line, and the clients have no drawing for the eleven of the third.

On Deliverable 8 (e) and F8, the event of a colour-only or glyph-only change: the clients need no more from core. They follow ADR workflow-setup/004 and read the project or the epic again on `project.mark_changed` and `epic.mark_changed`, so an announcement with an unchanged letters pair is enough as long as it is sent for every accepted change. What the daemon puts on the wire is a question for plan-marshall-mcp and is not asked here.

Nothing on the clients' side waits: the web is built against the mock, which has the clients' set.
