EMITTED 2026-12-20 (fifth pass), awaiting the operator's word that it runs: CL-37 via /plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-37-quorum-adjudication.md (spec-skills emit_allowed true, unmapped_count 1). RUNNING (3 of 4 slots): CL-67, CL-98 (shared leftover plan, 8 deliverables) and CL-46. Ledger landed as #1126 (41b99328d): CL-64 (#1121) landed and reconciled (landings/PLAN-CL-64.md), no blocker; one major (UnitValidation has no unit-file size cap, re-read) -> PLAN-CL-66 deliverable 3 (CL-66 now has 3 deliverables, still waits on CL-82). CL-98 asks two operator decisions at its outline: D3(c) (recommendation: refused, ~65%) and D8(d) (its own cause, ~70%). Next: when the operator says CL-37 runs, transition it to running (4 of 4); then wait for the CL-67, CL-98, CL-46 or CL-37 PRs and `analyze`. Other admitted candidates: CL-41 (overlap 5.0), CL-55 (5.5), CL-56 (5.0; the PLAN-AR-11 wait is cleared, BaseResultSource is on main), CL-82 (8.0 with CL-67; it opens CL-66, -60, -61 and -76). Waiting for the operator: the 820d9a5c Done-when pin sweep (also CL-31 D6), the call-site history schema, and a `cleanup` because epic.md is over the 80 KB warning.

LANDED and reconciled 2026-12-19 (twenty-second pass): CL-33 (#1081), CL-97 (#1072), CL-84 (#1087), CL-54 (#1083); landings/PLAN-CL-33.md, -97.md, -84.md, -54.md. No blocker. Majors: CL-97 (pair-free and uniqueness built nowhere, no restore act, ADR numbers collide), CL-84 (resolver takes any root, same-head block unread at landing composition), CL-54 (skip_basis written nowhere). Placed before any emit: CL-34 D4, CL-13 D8 (now 8 = cap), CL-82 D6, CL-55 D6. Every staged spec has verdicts at the current head, stale 0, blocking 0. CL-41 and CL-42 must follow the new WorkflowStatus shape (codec MEMBERS :228-236). CL-95 must re-read ProjectEnrolment (20 components) and EnrolmentCodecTest. Reply to ui-improvements-orchestrator for -002 and -004 is due (recommendation: the proposal is a read, about 70 %); -003 after the CL-64 and CL-23 outlines.

Admitted by dependencies after the CL-24 and CL-95 landings: CL-37, CL-41, CL-46, CL-55, CL-56, CL-82, CL-98 (CL-64 and CL-67 running; CL-44 still needs CL-87; CL-76 needs CL-82; CL-60, -61, -66 need CL-82). CL-82 overlaps the architecture epic's PLAN-AR-21 (6.0) and CL-67 (8.0): ask the overlap prompt before emitting it. CL-41 and CL-42 shapes: new plans must follow the WorkflowStatus shape (codec MEMBERS :228-236). CL-98 deliverables 1 to 5 must re-read ProjectEnrolment (20 components) and EnrolmentCodecTest.

OWED: whether to pull the CL-78 masking fixes (CL-80 D5) forward into a fix plan (chain CL-79, CL-34, CL-77, CL-43 stands in front). Outside waits: CL-41, -55, -56 (recheck with CL-54 landed); ProjectRecovery.OPTIONAL_STEPS (plan-marshall-mcp); the PM-WF-15 documentation PR (CL-12 D4); the registry pin versus the executor; the architecture and providers orchestrators amend their standing-rules copies to s5. Kit epic pm-mcp-core-kit emits are its own orchestrator's. The CL-78 security majors (ChatReply.flushMasked, credential-quote hold) are placed in CL-80 D5 and D6. epic.md is 77.9 KB of the 80 KB warning, so a `cleanup` is due soon.

Inbox: empty. After the operator confirms launches, record each with queue --transition --status launched, then run land.











