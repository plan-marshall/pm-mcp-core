2026-12-11 (after grilling pass 5): passes 1 (G1-G15), 2 (H1-H31), 3 (I1-I18), 4 (J1-J5) and 5 (M1-M8) are applied. Pass 5 also settled about 150 findings at the operator's 70 % threshold (operator: "all as proposed"). Every pass is recorded in restructure/decisions-2026-12-10.md.

Pass 5:
- Ten reviewers re-read all 86 specs against origin/main 5e1cef34e and returned 158 findings; eleven editors applied them.
- Edges added: CL-72->70, CL-17->26, CL-21->26, CL-85->88, CL-68->29, CL-83->52, CL-79->34.
- CL-17 now has 5 deliverables (M2: integrity raisers and the cause-list schema).
- CL-30 now has 3 deliverables (M6: the recurring-waiver count).
- Standing rules are at s2.

Sibling epics: the pass-5 findings were applied in PV-01, PV-04, PV-09, AR-05, AR-07 and AR-11 on the operator's word, and standing-rules s2 is copied into both sibling epics (restructure/pass5-sibling-handover.md, status: applied).

Epic state: 86 plans, graph acyclic (depth 7), register Dep fields equal every spec's Depends on, no operator question owed.

Waits that hold an emit are unchanged: CL-41 (AR-09 D2), CL-55 (PV-01 merge-base), CL-56 (AR-11 D2).

All five passes' ledger edits are committed (45812f3b9) and are being landed. Before the first emit: the land PR must have merged and `land resync` run, because the lane reads specs from main.

Next: emit up to 4 with the runbook lane ONLY (operator 2026-12-11 dismissed the plan-marshall wave; choose the wave afresh at emit). Gate-check the candidates against each other and against the sibling epics' running plans, and check every 'Waits outside this epic' bullet by hand (R23).

Recommended first wave:
- CL-01 (index truth; gates CL-70 to CL-74);
- CL-40 (Phase enum; gates CL-87);
- CL-22 (status members; gates CL-13, CL-16, CL-18, CL-21);
- CL-32 (decision log; gates CL-33, CL-37, CL-79).
