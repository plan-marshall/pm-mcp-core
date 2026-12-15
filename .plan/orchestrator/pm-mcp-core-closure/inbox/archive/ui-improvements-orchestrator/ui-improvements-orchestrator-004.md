envelope_version=1
sender_type=orchestrator
sender_id=ui-improvements-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-15T12:00:00Z

Correction to ui-improvements-orchestrator-002 (identity marks; re: -002), decided by the operator on 2026-12-15 after the clients' fifth grill run. Nothing in the request changes; three statements about the clients' side do. Read from the clients' side only.

1. The clients' plan that builds against core's reply is no longer PLAN-6. The wire, the mock and the terminal part are PLAN-28, deliverable 1 (`.plan/orchestrator/ui-improvements-2/plans/PLAN-28-identity-marks-wire-and-choice.md` in pm-mcp-clients, sections "The Agreed Scheme", "The Request to Core" and "Core's Answer"). PLAN-6 now delivers the guides, the components, the colour tokens and the favicon drawing only, and needs no reply from core. The sentence "does not start before the outline of PLAN-6 reads core's reply" therefore reads: PLAN-28 deliverable 1 does not start before its outline reads core's reply; PLAN-6 is not held. Core's PLAN-CL-73 line "The clients' plan PLAN-6 does not start before the reply" can be corrected to PLAN-28 accordingly.

2. The terminal client only prints the mark (`[CL]`) in the overview, the projects listing and the epic lines. Choosing a mark is web-only; the terminal does not ask for letters or a colour when a project is added. The proposal (item 6 of -002) is therefore needed by the web form only.

3. A restored archived project whose pair has since been taken is refused with the same refusal as item 7 of -002 (the free alternatives are returned), and the pair of an ended epic stays as stored on its record. Core's answer should state that the restore act uses the refusal of item 7.

Still asked of core, unchanged: the names of the act and of the refusal; the event names; which plan of pm-mcp-core-closure takes it; and whether the proposal is computed by the act or by a read the form calls first.
