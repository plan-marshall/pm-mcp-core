# WS-05: Operator surfaces

epic: pm-mcp-core-closure

## Charter

Build the logic behind what the operator sees and does in either client, as far as it needs no framework: the reports to the operator, the plan's process and the overview of running work, the layout adapter of a unit, the runtime's metrics, the operator's control of the runtime and the one cleanup of work history. Each plan builds the stores, the derivations and the acts in `pm-core`, `pm-workflow` and `pm-runtime`; the routes, the event transport, the `pm-operator` verbs and the renderings are the assembly's and the clients' and are named as owed outside in every plan. Nothing here stores a second copy of a fact: the process tree, the timeline, the summary of what needs the operator and the completion report are derived on read, and every figure that cannot be measured says `unavailable`, never `0`.

## Scope

In scope:

- The report journal, its catalogue and read acts, the read side and the completion report of an ended plan (PLAN-CL-20, PLAN-CL-21).
- The status store's parity with its schema and the wire name of a pruned node (PLAN-CL-22); the plan's process tree, events, timeline and counters (PLAN-CL-23); the `needs_operator` summary, the overview, the events of a scope and ended work (PLAN-CL-24).
- The unit adapter of the positioned layout (PLAN-CL-25).
- The runtime's metrics registry seam, catalogue and snapshot (PLAN-CL-26).
- The operator's control of the runtime: stop, withdraw, restart and the unresponsive report (PLAN-CL-27); the runtime's own update was PLAN-CL-28, deferred out of this epic to the project's milestone planning (operator 2026-12-11; open question `registry-credential` of the documentation repository, revisited after the runtime's first usage).
- The residue sweeps and the cleanup settings (PLAN-CL-29), the cleanup journal and decisions (PLAN-CL-30), and the due check and deletion of work history (PLAN-CL-31).

Out of scope:

- The routes, the SSE transport, the `pm-api` representation types, the event catalogue and the `reports.en`/`reports.de` texts, the `pm-operator` verbs and the clients' renderings (`plan-marshall/plan-marshall-mcp` and `plan-marshall/pm-mcp-clients`).
- The Micrometer adapter and its dependency (an operator decision, owed).
- The sources of the report kinds other than `plan.hold_released` and `system.cleanup_due`: each belongs to the plan that owns its transition.
- The navigation figures of the reports (L-40) and the OpenMetrics exposition (L-86).
- The own calls and the change map of the completion report (PLAN-CL-48 to PLAN-CL-50, WS-07) and the change-map layout adapter (PLAN-CL-49).

## Plans

| Plan | Status | Notes |
| --- | --- | --- |
| PLAN-CL-20 operator-report-store | staged | Package `operator-reports`, tasks 1, 2, 4, 5 and the writer seam of task 3; no dependency. |
| PLAN-CL-21 operator-report-read-and-completion | staged | Read side and completion report with its Tokens section; depends on PLAN-CL-20 and PLAN-CL-15. Placed in `pm-workflow`. |
| PLAN-CL-22 plan-status-parity | staged | Seven members of the status codec and the wire name `not_in_plan`; no dependency. |
| PLAN-CL-23 plan-process-tree-and-events | staged | Tree, events, timeline, counters; depends on PLAN-CL-22. |
| PLAN-CL-24 needs-operator-overview-and-ended-work | staged | Summary, overview, scope events, ended work; depends on PLAN-CL-23, PLAN-CL-15 and PLAN-CL-17. |
| PLAN-CL-25 positioned-layout-unit-adapter | staged | Waits on PLAN-V2-44 of the previous epic merging to `main`. |
| PLAN-CL-26 runtime-metrics | staged | Seam, catalogue and snapshot without the Micrometer adapter (operator word owed). |
| PLAN-CL-27 runtime-control | staged | Stop, withdraw, restart, unresponsive report; no dependency. |
| PLAN-CL-28 runtime-update | transferred | Deferred out of this epic to the project's milestone planning (operator 2026-12-11; open question `registry-credential` of the documentation repository, revisited after the runtime's first usage). |
| PLAN-CL-29 cleanup-residue-sweeps-and-settings | staged | Residue steps, the sweep run surface, the settings resolver, the unenrolment record; no dependency. |
| PLAN-CL-30 cleanup-journal-and-decisions | staged | Journal and decisions; no dependency. |
| PLAN-CL-31 cleanup-deletion-and-due-check | staged | Due check and deletion; depends on PLAN-CL-30, PLAN-CL-20 and PLAN-CL-15; reads the settings of PLAN-CL-29. |

## Sequencing and Surface Notes

- The cleanup chain is PLAN-CL-29, then PLAN-CL-30, then PLAN-CL-31. PLAN-CL-31 reads `CleanupSettings` and the unenrolment record of PLAN-CL-29, which the register does not list as an edge; the orchestrator should add it.
- The reports chain is PLAN-CL-20, then PLAN-CL-21. PLAN-CL-31 adds a journaled rewrite to the report journal PLAN-CL-20 builds, so PLAN-CL-20 precedes PLAN-CL-30 and PLAN-CL-31 in the disjointness gate.
- The process chain is PLAN-CL-22, then PLAN-CL-23, then PLAN-CL-24. PLAN-CL-23 needs the CI-wait record of PLAN-CL-18 for the open wait's expected duration; the register has no edge, so the plan reports that half not built unless PLAN-CL-18 has landed.
- Shared files: `LockKey.java`, `LockKeyTest.java`, `LockOrderTest.java`, `CoreGenerators.java`, `core-store.adoc` and `12-machine-stores.adoc` among PLAN-CL-20, PLAN-CL-30 and PLAN-CL-31; `PlanProcessStates.java` and `workflow-plan.adoc` among PLAN-CL-22, PLAN-CL-23 and PLAN-CL-24; the `runtime-start` package, `runtime-start.adoc` and `01-startup-recovery-drain.adoc` among PLAN-CL-27, PLAN-CL-29 and PLAN-CL-31 (and `PeriodicSweep.java` between PLAN-CL-29 and PLAN-CL-31); `RuntimeLogMessages.java` and `RuntimeGenerators.java` among PLAN-CL-26, PLAN-CL-27, PLAN-CL-29 and PLAN-CL-31 (append-shaped); `MetricsEventInterval.java` between PLAN-CL-23 and PLAN-CL-26; `doc/plans/operator-reports.adoc` between PLAN-CL-20 and PLAN-CL-21; `WorkflowDiagramGenerator.java` and `workflow-diagram.adoc` with PLAN-V2-44.
- Cross-plan reads through ports: PLAN-CL-26 reads usage rows through a port PLAN-CL-31's row store implements and the machine-store size through a port PLAN-CL-29's sweep fills; the held and paused labels need PLAN-CL-14. Until each owner lands, the figure is `unavailable`.
- Placement follows the dependency rules: the report views, the process views and the overview are `pm-workflow` (they need `EntityAddress` and `PlanTokens`), the stalled-scope provider and the scope events are `pm-runtime`, and the `needs_operator` composer and its port are `pm-core` so that neither module depends on the other.
- Unplaced in the register: the machine-wide `needs-operator` list and the completion report's fix balance have no plan; PLAN-CL-24 builds the machine summary and leaves the list to the assembly, and PLAN-CL-21 reports the fix balance not built.
- Operator decisions owed: the Micrometer dependency (PLAN-CL-26), and whether the machine-wide `needs_operator` list is in scope (PLAN-CL-24).
