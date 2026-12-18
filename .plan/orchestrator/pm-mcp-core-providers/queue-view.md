<!-- GENERATED FILE — never hand-edit. Rendered from this epic's ledger (status.json, resume_anchor.md, queue/*.json) by `orchestrator regenerate-view --slug pm-mcp-core-providers`. On a merge conflict in this file, do not merge it by hand: merge the source files, run `orchestrator regenerate-view --slug pm-mcp-core-providers`, and `git add` the result. -->

# Queue view: pm-mcp-core providers and git contract

## START HERE

**Resume anchor**: RUNNING since 2026-12-17 (operator word '8 is running'): PLAN-PV-08 (provider-completeness, 8 deliverables, unsplit by the operator's answer, 9 claims re-grounded at 75003f938), 1 of 2 launch slots in use; command was: /plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-08-provider-completeness.md . Do not edit its spec while it runs; its landing arrives as an inbox message (analyze). Expect a rebase against PLAN-AR-11 on 09-derived-facts-and-build-timings.adoc. It is the last queued plan: nothing else is startable. PLAN-PV-06 SHIPPED (#1024, 75003f938; landings/PLAN-PV-06.md) and PLAN-PV-16 SHIPPED (#1003); FINDINGS UNPLACED in Open Defects, waiting for the operator's word: PV-06 L3-1 (zero-check CI answers undecidable instead of running), L2-1 (duplicate ADR pm-core core-config/014), small items, and PV-16 L2-1 (untested observation document), L1-2/L2-5 (PULL_REQUEST_READ widening and the token). Proposed: ONE specialised leftover plan PLAN-PV-17 on pm-provider-github; it must not run beside PLAN-PV-08 (same provider-github files), so stage it now but emit it after PV-08 lands. DESIGN QUESTION for handle-open before any emit: FindingResponder.respond is void so a refused dismissal is silent on the contract path (pm-core outcome-bearing respond, or the assembly calls transmit(), ADR provider-github/007). WATCHES armed: PV-06 L3-3/L3-4 (first-instance rule, analyses ref=sha; live GitHub), PV-16 L3-1 (rollup covers all checks), GitLab enqueue 409 and L3-17, D3/F6 of the document review. Resume: (1) when PLAN-PV-08's landing arrives, run analyze; (2) decide the placement of the PV-06 and PV-16 findings (stage PLAN-PV-17 on the operator's word); (3) the epic then has no staged plan left. Owed outside: doc/plans/owed-outside.adoc (#967), the assembly token-minting row, the recorded live GitHub responses, the registration of github-code-scanning and the transmit() call in plan-marshall-mcp. Standing rules on s4. Inbox: empty. Ledger landed through #1041; this anchor lands with the next land.
**Phase**: orchestrating
**Archived**: 16 rows in queue/archive/, 16 files in plans/archive/ and 2 charters in workstreams/archive/
**Queue** (staged, in order):
- (empty)

## Ordered Queue

| # | Plan | Workstream | Status | Surface (expected) | Lane |
|---|------|------------|--------|--------------------|------|
| — | (empty) | — | — | — | — |
