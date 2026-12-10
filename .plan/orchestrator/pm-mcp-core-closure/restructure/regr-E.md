REGROUNDING-E (condensed). AX=domain-extensions-and-architecture, CIF=ci-contract-finalize-operations
30 RECUT: D1 OPEN M (+ Axis D adapter, unowned DeclarativeDomainAxisD), D2 OPEN M, D3 OPEN M, D4 JUNK fold. Startable now (09/83 shipped; 14 only doc overlap).
35 RECUT: D1 PARTLY M (BuildMap reader), D2 PARTLY S, D3 OPEN M (needs 30 D3), D4 PARTLY S (resolver enabled reader, ship first), D5 JUNK. Land after 14 (core-discovery.adoc).
61 KEEP trim: D1 OPEN M, D2 OPEN S, D3 OPEN M (finding shape ADR; `pm-operator project add` not enrol), D4 JUNK. Startable now, no overlap.
79 RECUT: D1 OPEN M (pure fns over job output; running job FOREIGN), D2 OPEN M, D3 OPEN S/M, D4 JUNK. after 30 D1 + 14.
80 RECUT: D1 OPEN L, D2 OPEN M, D3 OPEN M (drop import scanners, stale), D4 OPEN M, D5 JUNK. after 14,30,35.
72 RECUT: D1 JUNK, D2 OPEN L (new pm-provider-forgejo; behind waits 298 D2; findings contract has no reference impl), D3 mostly DONE/OBSOLETE, keep only ci_provider probe S-M.
293 KEEP merge D1+D2: D1 OPEN M, D2 OPEN S, D3 JUNK. consumers parked (221,21,26).
298 RECUT: D1 OPEN S doc (list incomplete: pr-find, labels, repo-file, org-repos, code-search), D2 OPEN M-L pr-observe, D3 PARTLY M merge/enqueue/queue-membership, D4 OPEN M refusal class, D5 OPEN L ci.checks + rest (open-ended).
Real after recut ~22 of 33.
UNOWNED: AX task 7 domain-detect (no spec); maven/gradle discovery-job output; ci_provider derivation; DeclarativeDomainAxisD; findings-contract impl for any provider; "owed to plan-marshall-mcp" lines have no recipient package there.
CIF is Milestone 10 (outside window per 2026-11-10 Q11) but 293/298 staged on 2026-12-10 word.
Domains: ARCH-GRAPH 30->79->80 (core.architecture, core.domain); BUILD-MAP 35 (after 14); DOC-VERBS 61 alone; CI-PROVIDERS 298->72 (pm-provider-*); CI-WAIT 293 (core.store WorkflowStatus).
