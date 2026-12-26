envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-closure
epic=pm-mcp-core-kit
kind=finding
created=2026-12-26T12:10:36Z

# A registered skill becomes `refused` on the read that refuses it (#1267)

The corpus review #1267 (`57cfe75f0`, 2026-12-26, documents only) decided this point and left its code to the epic that owns it. It is yours.

- **Text:** `doc/specification/kits/01-items-and-registry.adoc` (lines 62 and 68) and `doc/specification/store-schemas/12-machine-stores.adoc` (line 143): the read that refuses a registered skill sets its state to `refused`.
- **Code at `d2a50ae3a`:** the state exists (`KitStatus.refused`, also in the schema) and `KitRegistryStore.changeStatus` can write it, but a search found no caller in production code. So a skill that a read refuses keeps its old state.
- **To decide by you:** which plan builds the write on the read, and who calls it in plan-marshall-mcp.

One more point for the kit, from the landing of PLAN-CL-60: `KitLevelOne.content` runs the rule table over each skill file, and the rule `role_override` takes time that grows with the square of the number of line breaks. PLAN-CL-112 D5 of this epic repairs the rule; nothing is asked of you.
