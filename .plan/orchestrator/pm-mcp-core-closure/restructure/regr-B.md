REGROUNDING-B (condensed by orchestrator)
General: none of 41,77,78,280,294,295,296 DONE. .pmwf units, /api routes, subject texts = FOREIGN (asm/clients). In flight branches: v2-23 (Decision* core/store, runtime/question, DecisionEnvelopeReader), v2-14 (core/discovery), v2-44 (workflow/diagram).
UNOWNED: decision-log.jsonl writer (needed by 77 D4, 295 D5); git tree-listing seam (78 D2); plan archive entry (41 D8; plan-and-epic-control?); landing-record Java class + PR-body writer (280 D1; finalize-pipeline-and-merge?).
Index stale: project-onboarding-unit, phase-sub-workflows, stall-clocks-and-overdue-waits partly shipped but `open`.
41 RECUT 10->: D1 JUNK, D2 PARTLY S, D3 PARTLY S (fix kinds, no epic.overlap_found), D4 JUNK except writer seam S, D5 OPEN M, D6 OPEN S, D7 OPEN M (routes foreign), D8 OPEN L (needs plan archive), D9 PARTLY M, D10 OBSOLETE (L-40). Split: 41a store/record/catalogue/read (D2,D3,D4seam,D5,D6) independent; 41b D7 logic, D8, D9.
77 RECUT: D1 JUNK, D2 OPEN M (needs task-envelope-execution), D3 OPEN M (needs task-diff-record), D4 OPEN M (needs decision-log writer), D5-D7 JUNK/FOREIGN. 3 real.
78 RECUT: D1 JUNK, D2 OPEN L (needs v2-14 + git tree listing), D3 OPEN M, D4 OPEN M (half dup 280 D1), D5 PARTLY S. 4 real. stale deps 96,43,83 shipped.
280 keep as tail: D1 OPEN M (needs 77,78,41 D8, landing record, PR body), D2 PARTLY S-M (overlaps self-review-submission-shape t1).
294 KEEP doc-only runnable now: D1,D2,D3 OPEN S (creates task-envelope-execution, task-diff-record packages, each L code).
295 RECUT after 23: D1 OPEN L, D2 PARTLY M, D3 PARTLY S, D4 OPEN M, D5 PARTLY M (needs log writer). Not fully disjoint from 23.
133 RECUT: D1 PARTLY S, D2 PARTLY L, D3 OPEN M, D4 PARTLY M (needs phase-sub-workflows landing), D5 OPEN S. add dep start-from-clients (24).
296 RECUT: D1 PARTLY M, D2 OPEN M, D3 dup of D2 (merge), D4 FOREIGN mostly S, D5 OPEN S-M. add dep 24.
221 KEEP: D1 OPEN M, D2 OPEN S, D3 OPEN M, D4 needs 293 M, D5 OPEN S. 219/220 shipped -> unpark D1-3,5 now.
Domains: (1) decisions 23->295 + log writer; (2) task path 294 -> task-envelope-execution, task-diff-record -> 77 -> 78 -> 280; (3) source intake 133,296 after 24; (4) liveness 221 (+293); (5) reports 41a independent, 41b after 2 + plan-and-epic-control.
