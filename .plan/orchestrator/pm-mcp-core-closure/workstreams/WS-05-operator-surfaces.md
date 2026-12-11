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
- The fix balance: the fix commit of a remediation round in the change ledger, the attribution `introduced_by` at filing, the cleared and introduced figures and `net_worse` per round, the size of the fixes, and their section in the completion report and in the next decision task's facts (PLAN-CL-85; operator 2026-12-11, grilling G2).

Out of scope:

- The routes, the SSE transport, the `pm-api` representation types, the event catalogue and the `reports.en`/`reports.de` texts, the `pm-operator` verbs and the clients' renderings (`plan-marshall/plan-marshall-mcp` and `plan-marshall/pm-mcp-clients`).
- The Micrometer adapter and its dependency (settled 2026-11-30: this repository builds the seam only, the adapter is the server's, owed to plan-marshall-mcp).
- The machine-wide `needs-operator` list (decided: the assembly's, owed to plan-marshall-mcp; PLAN-CL-24 builds the machine summary only).
- The sources of the report kinds other than `plan.hold_released` and `system.cleanup_due`: each belongs to the plan that owns its transition and carries the C-9 clause (declares `ReportSink` only if PLAN-CL-20 has not landed it; PLAN-CL-20's owner list names them: PLAN-CL-82, -16, -43, -08, -10, -09, -13, -60, -37, -46; `project.onboarded` is in the owed-outside register).
- The navigation figures of the reports (L-40) and the OpenMetrics exposition (L-86, dropped).
- The own calls and the change map of the completion report (PLAN-CL-48 to PLAN-CL-50, WS-08) and the change-map layout adapter (PLAN-CL-49).

## Plans

| Plan | Status | Notes |
| --- | --- | --- |
| PLAN-CL-20 operator-report-store | staged | Package `operator-reports`, tasks 1, 2, 4, 5 and the writer seam of task 3; no dependency. |
| PLAN-CL-21 operator-report-read-and-completion | staged | Read side and completion report with its Tokens section and the fix-balance seam PLAN-CL-85 fills; depends on PLAN-CL-20 and PLAN-CL-15. Placed in `pm-workflow`. |
| PLAN-CL-22 plan-status-parity | staged | Five of the seven missing members of the status codec (`pause` is PLAN-CL-14's, `outline_review_revisions` PLAN-CL-42's) and the wire name `not_in_plan`; no dependency. |
| PLAN-CL-23 plan-process-tree-and-events | staged | Tree, events, timeline (holds and step firings through ports), counters, the wait-slice writer seam wired for `operator_wait` and the operator's pause; depends on PLAN-CL-22, PLAN-CL-18, PLAN-CL-14 and PLAN-CL-26. |
| PLAN-CL-24 needs-operator-overview-and-ended-work | staged | Summary, `NeedsOperatorSource` port with `HoldNeedsOperator` and `PlanNeedsOperator`, overview (short landings through PLAN-CL-82's `core.spi` port), scope events, ended work; the machine-wide list is the assembly's; depends on PLAN-CL-23, PLAN-CL-15 and PLAN-CL-17. |
| PLAN-CL-25 positioned-layout-unit-adapter | staged | No dependency; PLAN-V2-44 (the positioned layout) landed (#852), re-read at the head of `main`. The adapter carries the edge-label text, the client places it (G8). |
| PLAN-CL-26 runtime-metrics | staged | Seam, catalogue and snapshot; the one `pm-core` enum of the 13 wait reasons, the typed `wait` row and the owner table of the reasons, `PauseSlices` moved to `pm-core`; the Micrometer adapter is the server's (settled); declares the port `UsageRows` (`pm-core` `core.spi`) that PLAN-CL-31 D2 implements and the port `MachineStoreSize` that PLAN-CL-29 implements (H5); no dependency. |
| PLAN-CL-27 runtime-control | staged | Stop, withdraw, restart, unresponsive report; no dependency. |
| PLAN-CL-28 runtime-update | transferred | Deferred out of this epic to the project's milestone planning (operator 2026-12-11; open question `registry-credential` of the documentation repository, revisited after the runtime's first usage). |
| PLAN-CL-29 cleanup-residue-sweeps-and-settings | staged | Residue steps, the sweep run surface, the settings resolver (default source `default`), the unenrolment record, the machine-store figure behind PLAN-CL-26's `MachineStoreSize` (H5); depends on PLAN-CL-26. |
| PLAN-CL-30 cleanup-journal-and-decisions | staged | Journal and decisions; no dependency. |
| PLAN-CL-31 cleanup-deletion-and-due-check | staged | Due check and deletion, the usage row store behind `UsageRows` (D2), its call of `NeedsOperatorSource` for `cleanup_due`; depends on PLAN-CL-30, PLAN-CL-20, PLAN-CL-15, PLAN-CL-29 and PLAN-CL-26. |
| PLAN-CL-85 fix-balance | staged | Fix commit in the change ledger, `introduced_by` at filing, per-round balance and `net_worse`, fix size, completion-report section; depends on PLAN-CL-21, PLAN-CL-41, PLAN-CL-83 and PLAN-CL-81; git read through a port mirroring PLAN-PV-09's per-file diff answer plus the merge base, tested with EasyMock (G4, H1: no emit hold). |

## Sequencing and Surface Notes

- The cleanup chain is PLAN-CL-29 and PLAN-CL-30, then PLAN-CL-31, which also follows PLAN-CL-26 (it implements that plan's `UsageRows` port). PLAN-CL-31 reads `CleanupSettings` and the unenrolment record of PLAN-CL-29 (declared edge). Until PLAN-CL-86 (WS-04) lands, PLAN-CL-29 reads its defaults from the owners.
- The reports chain is PLAN-CL-20, then PLAN-CL-21, then PLAN-CL-85 (which also follows PLAN-CL-41, WS-07). PLAN-CL-31 adds a journaled rewrite to the report journal PLAN-CL-20 builds, so PLAN-CL-20 precedes PLAN-CL-30 and PLAN-CL-31 in the disjointness gate.
- The process chain is PLAN-CL-22, then PLAN-CL-23 (after PLAN-CL-18 too, WS-04, for the open wait's expected duration), then PLAN-CL-24.
- Shared files: `LockKey.java`, `LockKeyTest.java`, `LockOrderTest.java`, `CoreGenerators.java`, `core-store.adoc` and `12-machine-stores.adoc` among PLAN-CL-20, PLAN-CL-30 and PLAN-CL-31; `PlanProcessStates.java` and `workflow-plan.adoc` among PLAN-CL-22, PLAN-CL-23 and PLAN-CL-24; the `runtime-start` package, `runtime-start.adoc` and `01-startup-recovery-drain.adoc` among PLAN-CL-27, PLAN-CL-29 and PLAN-CL-31 (and `PeriodicSweep.java` between PLAN-CL-29 and PLAN-CL-31); `RuntimeLogMessages.java` and `RuntimeGenerators.java` among PLAN-CL-26, PLAN-CL-27, PLAN-CL-29 and PLAN-CL-31 (append-shaped); `MetricsEventInterval.java` between PLAN-CL-23 and PLAN-CL-26; `doc/plans/operator-reports.adoc` between PLAN-CL-20 and PLAN-CL-21; `WorkflowDiagramGenerator.java` and `workflow-diagram.adoc` with the landed PLAN-V2-44 (#852; PLAN-CL-25 edits them only for its routing fix); the completion report between PLAN-CL-21, PLAN-CL-50 (WS-08) and PLAN-CL-85.
- Cross-plan reads through ports: PLAN-CL-26 reads usage rows through its port `UsageRows`, which PLAN-CL-31 D2's row store implements, and the machine-store size through its port `MachineStoreSize`, which PLAN-CL-29 implements (H5; PLAN-CL-29 depends on PLAN-CL-26); the held and paused labels need PLAN-CL-14. Until each owner lands, the figure is `unavailable`. The needs-operator kinds of PLAN-CL-11 (`findings`), PLAN-CL-19 (`overdue`) and PLAN-CL-31 (`cleanup_due`) reach PLAN-CL-24 through each plan's implementation of `NeedsOperatorSource`, a port with no hard edge (G4); the pause is no kind. The `wait` rows of `ci`, `merge_queue` (PLAN-CL-55) and `prerequisite` (PLAN-CL-43) reach PLAN-CL-23's writer seam through their owners' ports; holds and step firings reach PLAN-CL-23's timeline through ports.
- Placement follows the dependency rules: the report views, the process views and the overview are `pm-workflow` (they need `EntityAddress` and `PlanTokens`), the hold kinds' provider (`HoldNeedsOperator`) and the scope events are `pm-runtime`, and the `needs_operator` composer and its port are `pm-core` so that neither module depends on the other.
- Placed: the machine-wide `needs-operator` list is the assembly's (delegated decision 2026-12-10; PLAN-CL-24 builds the machine summary only); the completion report's fix balance is PLAN-CL-85's (G2), which fills PLAN-CL-21's seam.
- Operator decisions owed: none. The Micrometer question is settled (seam only, adapter the server's), the machine-wide list is decided, and the fix balance has its plan.
