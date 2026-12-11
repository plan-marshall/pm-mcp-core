REGROUNDING-D (condensed)
07 RECUT ->4 (messages+fold, inbox, registers, parity+docs+pkg close): D1 OPEN M, D2 OPEN M, D3 OPEN S-M, D4 OPEN M, D5 OPEN S (gaps a-c notes), D6 OPEN S bookkeeping. real dep 03 only (+291 ordering). Stale: SpecificationDocument.jsonBlockAfter gone; kind enum 15.
291 KEEP: D1 OPEN M, D2 OPEN M, D3 OPEN S, D4 OPEN S (fold). dep 03.
300 KEEP: D1 OPEN M, D2 OPEN S-M, D3 OPEN S. no dep. (serves no README pkg; PM-WORK-6)
60 RECUT: D1 OPEN M, D2 OPEN S (byte form open -> R07 question), D3 OPEN S, D4 OPEN S (parity vs schema file). deps stale (06,23,83 not needed). codec contradiction (16-task-queue:79 vs pkg task 8) -> operator/spec question. Could defer.
42 RECUT ->3: D1 JUNK, D2 OPEN M (micrometer dep needs CLAUDE.md line/operator word), D3 OPEN M (+work.waits), D4 OPEN L (held/paused needs plan-and-epic-control; models hourly needs cleanup), D5 OPEN M logic / routes FOREIGN / OpenMetrics OBSOLETE L-86, D6 FOREIGN/JUNK.
73 RECUT: D1 JUNK, D2 OPEN M, D3 PARTLY M (RuntimeDrain), D4 OPEN S, D5 OPEN M, D6 BLOCKED-OUTSIDE (runtime-update, registry credential), D7 BLOCKED-OUTSIDE L, D8 PARTLY S; add pkg task 8 not-responding (port done, report foreign). keep D2-5,D8.
37 RECUT split: D1 OPEN M (needs build map 35/v2-14), D2 OPEN M (startable now), D3 OPEN M, D4 OPEN M-L (needs git.status op, unowned), D5 JUNK fold.
51 RECUT: D1 OPEN S, D2 OPEN M (needs git.status; cold start FOREIGN), D3 OPEN S-M, D4 OPEN S (fold into CI-wait record plan 293), D5 JUNK. deps stale (35 not needed, 36/83 shipped). shares JobSettlement with 55, 42.
55 RECUT: D1 OPEN M startable, D2 OPEN M-L (needs ci.checks from ci-contract-finalize-operations + git.status/merge-base), D3 OPEN M (freshness = pkg task 2 unowned), D4 OPEN M (needs 37), D5 must not close package. dep 290 artificial.
290 DROP / fold into 55 D3: D1 S JUNK minors, D2 PARTLY S JUNK.
297 not package work: D1 OPEN M, D2 OPEN S-M real test quality; D3 JUNK docs; D4 operator decisions.
UNOWNED: git.status(--ignored)+merge-base ops in GitOperations (blocks 37 D4, 51 D2, 55 D2); build-parsers-and-gate-honesty tasks 2 (freshness), 4 (failure evidence per class), 5 (uncovered_changes) no spec.
Domains: epic ledger records (03->291->07, serialize, shares docs); qualification (300, 60); build gate chain (B1 37 D2/D3 + 55 D1; B2 37 D1/D4, 55 D2-4; B3 51); runtime ops (73, 42 file-disjoint); test hygiene 297 standalone.
Operator items: registry credential (runtime-update); Micrometer dependency; 60 codec contradiction; 297 standing constraints.
