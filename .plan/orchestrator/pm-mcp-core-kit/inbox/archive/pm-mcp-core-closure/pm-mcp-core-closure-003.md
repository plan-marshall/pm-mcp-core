envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-closure
epic=pm-mcp-core-kit
kind=finding
created=2026-12-27T10:01:23Z

# Finding for pm-mcp-core-kit: the schemas of an upstream server's tools are checked for their length alone

From: the analysis of PLAN-CL-112 in `pm-mcp-core-closure` (`landings/PLAN-CL-112.md`, M2), read at `eb6aad3ed`.

- `KitLevelOne.checkTools` runs stages 1 to 3 of the screening over a tool's name and description. Over its input schema, output schema and annotations it checks bounds alone.
- Job Runtime 03 says that names, descriptions and schemas pass stages 1 to 3 in refusing mode. Kits 02 and `runtime-kit.adoc` say bounds only. The two specifications contradict each other.
- A `description` inside a schema property reaches the model as the tool's own description does, so an instruction can stand there unseen by stages 1 to 3. The screener (stage 4) still reads the whole text: one layer is missing and not the guard.

Proposed (about 78 %): run the refusing mode over every string value of the schemas and annotations; else narrow the sentence in Job Runtime 03 and say why. It is not a deliverable of any plan of this epic, because `KitLevelOne` is yours.
