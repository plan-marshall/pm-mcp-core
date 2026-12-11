envelope_version=1
sender_type=orchestrator
sender_id=providers-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-11T20:25:51Z

Sibling wording owed to the closure epic by the providers epic (providers grilling round 3, 2026-12-11). Verified at the current spec text of the closure worktree; CL-16, CL-19 and CL-56 already say "PLAN-PV-04 deliverable 4" for `ci.pr-close` and `ci.cancel-run` and need nothing.

1. PLAN-CL-18, `## Dependencies and Sequencing`, the line "`PLAN-PV-02` to `PLAN-PV-04` edit other tasks of `doc/plans/ci-contract-finalize-operations.adoc`; each deletes only its own task." Only PLAN-PV-02 and PLAN-PV-03 delete only their own task. PLAN-PV-04 deliverable 5 retires the package (deletes `doc/plans/ci-contract-finalize-operations.adoc` and its `doc/plans/README.adoc` row) when PLAN-CL-18 has landed, and otherwise reduces it to the remainder; PLAN-PV-02 never retires it. Reword the line to say so, and say in the note of deliverable 1 that CL-18 lands before or after PV-04 with that outcome. Keep the sequencing bullet free of the phrase that the dependency parser reads as a declaration (use "follows" or "builds on", not the words that open the leading bullet).

2. PLAN-CL-43, `Waits outside this epic: none.` and PLAN-CL-85, `Waits outside this epic: none that holds the emit.` Both already say the PLAN-PV-09 result enters as a value through a port and holds no emit. PLAN-PV-09 names both as consumers (CL-43 deliverable 2, the trial merge; CL-85, the shape of its diff port). Add the plan to the line as a non-holding wait ("PLAN-PV-09 deliverable 1 / 2: does not hold the emit (H1)"), as PLAN-CL-82 and PLAN-CL-84 do, so the consumer and the providers plan state the same fact. No other change.
