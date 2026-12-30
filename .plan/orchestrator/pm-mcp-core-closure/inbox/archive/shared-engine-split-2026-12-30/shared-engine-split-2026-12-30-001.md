envelope_version=1
sender_type=orchestrator
sender_id=shared-engine-split-2026-12-30
epic=pm-mcp-core-closure
kind=finding
created=2026-12-30T20:11:20Z

# The plans of pm-mcp-core-shared-engine are cut smaller

On 2026-12-30 the operator asked for plans of at most six deliverables. The six staged plans of `pm-mcp-core-shared-engine` became seventeen; nothing of them runs, and none is emitted before cuioss/cui-workflow#73 has landed. Where a spec of your epic names one of ours, read it like this:

- **PLAN-SE-06** (the switch of `pm-workflow` to the core) is now PLAN-SE-06 (loading, instance store, composition), PLAN-SE-14 (the readers, `PlanFacts` and the process view of `plan` among them), PLAN-SE-15 (the verification) and PLAN-SE-16 (the engine). "Not beside PLAN-SE-06" holds for all four, and for PLAN-SE-17, PLAN-SE-07 and PLAN-SE-18 behind them.
- **PLAN-SE-07**: the diagrams, the Mermaid text of a unit among them, are PLAN-SE-17 now; the deletion stays PLAN-SE-07.
- **PLAN-SE-09** changes only the package `dialect` now. The part that shares files with PLAN-CL-122 (5), PLAN-KIT-16 (6) and PLAN-KIT-18 (15) is PLAN-SE-10.
- **PLAN-SE-08** (`.pmwf` becomes `.cwf`) is PLAN-SE-08 (fixtures), PLAN-SE-19 (code) and PLAN-SE-20 (documents), the last three of the epic.

Specs known to name one of them: PLAN-CL-125, PLAN-CL-127 and PLAN-KIT-16. Nothing has to be built because of this message; it corrects the names in the overlap notes.
