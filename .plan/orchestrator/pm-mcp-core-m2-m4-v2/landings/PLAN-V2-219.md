# Landing Analysis: PLAN-V2-219 — the hold record's position, `awaited` and the correlation ids

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
pr: #673 (merge `1f266282492784a83b8908a24e3b9ed7be642296`), merged through the merge queue; 17 files, +706 -78; runbook lane (opencode, deepseek-v4.1-flash/high), branch `feature/v2-219-hold-record-awaited-and-position`

> Landing record of the fifty-third run (2026-11-30), from the inbox message `rb-v2-219-hold-record-awaited-and-position-001`. The three layers were read by one read-only level-3 leaf from git at `1f266282` (no build, no test run); the orchestrator re-read the load-bearing points (findings 1, 2, 6 and 11 and the R07 question of the spec) at the head. The spec has four deliverables; the landing's nine rows are Done-when clauses: rows 1, 2 and 7 are D1, D2 and D4, rows 3 and 4 the halves of D3, row 5 the guard clause, 6 schema parity, 8 verify, 9 Sonar. The landing's `deliverables_done=3` counts the failed guard clause as a deliverable.

## Deliverable fidelity vs the spec

| Deliverable / Done-when | Verdict | Evidence at 1f266282 |
|---|---|---|
| D1 specification statements | partly | `state-catalogue/01:274` names every key of `awaited` (`kind`, `id`, `since`, `duration`, `last_change`), the form of `call_path` and the rule for the ids; `store-schemas/12:357` the details of `plan_stalled`. Two wording faults: findings 1 and 2. |
| D2 failing tests first | partly | cover the clauses: `StalledScopeDetectorTest.java:264-402`, `StalledScopeDetectorRecordsTest`, `AuditEventTest.java:78-172`. The red run (`f4810dc3`) is a pm-core test-compile error ("required 6, found 12"); the reactor stopped, no pm-runtime test was red. `shouldRecordThePosition`, `shouldCopyTheCallPath`, `awaitedKindsAreTheClosedSet`, `planStalledCopiesTheCallPath` were written after the code (`3ea73222`), never red (finding 4). |
| D3 production code | met | `StalledHold` (`StalledScopeDetector.java:153-166`: `callPath`, `@Nullable instanceVersion`, `awaited`, `correlationIds`), `detect` fills the position at `:226-235`, `AuditEvent.planStalled` takes 12 parameters (`:393-413`), `Awaited.java` and `CorrelationIds.java` are new; the detector passes `null` for all four ids (`:318`) and never sets `awaited` (`shouldCarryNoAwaitedAndNoCorrelationIds`). |
| D4 guide, ADR, Javadoc | partly | `runtime-start.adoc:179-208`, `core-service.adoc:160`, ADR `runtime-start/018` and the amended ADR 015, `package-info.java:98-109`, the "Built:" sentence of `stall-clocks-and-overdue-waits.adoc`; faults: the three definitions of `transaction_id` (finding 1) and the stale task 1 text (finding 9). |
| Done-when 5 (guards unchanged, existing tests pass without edit) | met except the literal "without edit" | verified: the four guard groups are byte-unchanged; only `shouldRefuseMissingValues` had its five `new StalledHold(...)` calls extended (`:777-800`, messages and assertions unchanged). The clause asked for no edit and for no six-argument shim at once: unsatisfiable. |
| Done-when 6 (schema parity) | met | no `*.json` in the diff; `audit-record.schema.json:23` is an open `details` object. |
| Done-when 8 (verify commands) | partly | neither command line was issued; the lane substituted the all-module `verify` canonical and relies on CI for the pre-commit profile. |
| Done-when 9 (Sonar) | met per the landing | the five `S5778` fixed in `57287cc4`; not readable from git. |
| "fails at 0a47c6ca" | plausible, narrow | `git diff --name-only 0a47c6ca f4810dc3` over `AuditEvent.java`, `runtime/start/**`, `WorkflowStatus.java`, `AuditRecord.java` and the audit schema lists only three test files; sound for the compile failure only. |

## Findings (ranked)

1. **`transaction_id` has three definitions on one record (should-fix, re-read):** `AuditEvent.planStalled` parameter Javadoc (`:381-383`) and ADR 018 decision 2 say the stall record's own unique id, distinct from the causing transition's (the audit reader's deduplication key, `AuditSink.java:20`); `CorrelationIds.java:22-24` and `runtime-start.adoc:185-187` say "the transaction of the scope's last transition"; `state-catalogue/01:274` and `store-schemas/12:357` say the id applies only when the status names the object, and the sentence was not amended. PLAN-V2-221 will pass `hold.correlationIds().transactionId()` into the record and silently change the meaning. No stall record carries the id today.
2. **The specification contradicts its cited source (should-fix, re-read):** `state-catalogue/01:274` and ADR 018 decision 1 say `call_path` is "an empty list at the root frame" with a link to the Call-Path Breadcrumb; `hypermedia-format/01:133` says it is "absent at the root frame". The code is consistent (hold: empty list; record: key left out).
3. **Wire encoding unspecified (info):** `duration` and `since` of `awaited`: `AuditRecord.java:228-237` admits no nested object; ADR 018 defers to `plan_overdue` (PLAN-V2-221).
4. **The test-first evidence is weaker than stated (should-fix):** see the table row D2; the landing lists `#shouldRecordThePosition` under "same red run".
5. **"Fails at 0a47c6ca" is plausible (info):** the landing's own command names `c9a2bdd1`, the branch base, not `f4810dc3`.
6. **`LspClientTest` widened outside the plan (should-fix, re-read):** `LspClientTest.java:59` `WAITED_BOUND` 2 s to 5 s with a rewritten Javadoc, on the operator's word during the run (the free-text answer "is main correct ... analyze and fix"). The file is outside the Expected Surface. PLAN-V2-206 D3(b) owns the same flake with three options and a ten-green-runs criterion; the lane took the third option without that evidence. What the tests prove is unchanged (`timeout` and `stubborn` assert `Kind.TIMEOUT` and the terminated process, not the bound's magnitude); the bound serves two roles in one constant (initialize wait and waited request; `LspClient.start` has one timeout); a wider bound adds wall time (LEAD, 10 to 20 s); the 2.0 to 2.7 s measurement's log is not in the repository.
7. **Files outside the Expected Surface (info):** `Awaited.java`, `CorrelationIds.java` (implied by D3, reported), ADR 015 (kept true), `doc/Traceability.adoc` (the spec calls it "Not surface" and also asks it to be brought into agreement), `LspClientTest.java` (finding 6).
8. **The R07 question has no recorded answer (info, decided):** the spec asked whether the record carries the whole hold (A) or what the specification lists (B, recommendation 75%); the landing's two operator questions are other questions; ADR 018 records B as "the answer". The specification governs (`store-schemas/12:357`), so B stands: the orchestrator records the assumption in PLAN-V2-230 and asks nothing.
9. **Task 1 of the package text is half true (info):** `stall-clocks-and-overdue-waits.adoc` still says the hold `stalled` carries `awaited` where the scope awaits something, and keeps the "Open:" sentence after the new "Built:" sentence.
10. **The landing's own claims (info):** the PR body says 13152 tests "on the merge head 97506e97", the landing 13131 at `56f17d22` and 13152 at `a9ad46ac`; the PR body marks Done-when 5 "met, with one recorded deviation", the landing "not met as written".
11. **A builder caller can now throw (should-fix, re-read):** `StalledHold` requires `callPath` in its compact constructor (`:165`) and the Lombok builder has no default; `StalledScopeDetectorRecordsTest` pins the NPE. The spec's hypothesis "a builder caller is unaffected" is false. Every site in this repository was updated (`git grep StalledHold`); no `pm-runtime:tests` fake builds a hold; the assembly is outside.
12. **Code and test observations (info):** `@SuppressWarnings("java:S107")` with a reason on `planStalled` follows existing practice; `DETAIL_JOB_ID` is the third copy of `"job_id"`; call-path state ids are plain literals; `AuditEventTest.java:39-42` adds three static draws (the pattern PLAN-V2-125 D3(c) and 205 remove); `StalledScopeDetectorTest.java` is 850 lines against the 400-line budget.
13. **Detector semantics (info, LEAD):** a repeated detection in one episode keeps the first hold stored (`:236-246`); `shouldKeepOneRecordPerEpisodeAcrossCallPaths` fails if the episode key included the position, but a real call-stack change probably moves `updatedAt` already.

## Scope

Of the squash, `LspClientTest.java` is outside the surface and the subject; `Awaited.java` and `CorrelationIds.java` are the two files the spec's D3 implies. The mutation table by reading (hold drops `call_path`, uses `subworkflowId`, reverses the order, drops `instance_version`; record drops either; detector sets `awaited` or the ids; swapped `job_id`/`queue_task_id`) is covered by named tests; the hold-to-record mapping of the ids cannot be exercised (the detector hard-codes four `null`s). Nothing silently dropped except the spec's verify-first member table (member x source x when absent), whose evidence the landing does not show.

## Other plans

PLAN-V2-220: stale line numbers only (`StalledScopeDetector.java` +1 to +11 lines, `StalledScopeDetectorTest` about +144). PLAN-V2-221: one claim stale (test (i) says the `plan_overdue` `awaited` equals "whatever shape the hold record gave it": the shape is `Awaited` now); `AuditRecord.java` and `AuditCodec.java` are not on its Expected Surface and a nested `awaited` needs them; `last_change` maps to `lastObservedChange`; the `transactionId` trap of finding 1; its line cites are stale. PLAN-V2-222, 205, 125: line numbers. PLAN-V2-206: its `LspClientTest` claims (`WAITED_BOUND = 2 s` at `:57`, `stubborn` at `:128`) are stale and its option 3 is done but unproved. PLAN-V2-224: its claim "219 deletes sentences of `stall-clocks...`" did not happen. PLAN-V2-223: not stale.

## Unverified leads

Whether `plan-marshall-mcp` constructs or builds `StalledHold`; the CI pre-commit run and Sonar; whether the 2.0 to 2.7 s start is the true cause of the flake; where the engine sets `updatedAt`; no end-to-end test sends a `plan_stalled` with `call_path` and `instance_version` through `AuditLogSink` and `AuditCodec` (`AuditRecord.java:228-237` admits `List<String>` and `Integer`).

## Reconciliation Actions

Row PLAN-V2-219 shipped, pr #673, landing `landings/PLAN-V2-219.md`. Findings 1, 2, 4, 9, 11, 12 and 13 are carried by the staged plan PLAN-V2-230 (WS-10, the closeout of 218 and 219); finding 3 is carried by the carried items of PLAN-V2-221; finding 6 by the carried items of PLAN-V2-206; finding 8 is settled (B). Message `rb-v2-219-hold-record-awaited-and-position-001` consumed and archived.
