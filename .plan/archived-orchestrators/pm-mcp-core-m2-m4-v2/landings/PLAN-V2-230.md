# Landing Analysis: PLAN-V2-230 — The closeout of PLAN-V2-218 and PLAN-V2-219: the awaiting-bounds check inspects every row, and the stalled hold's texts say one thing

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
pr: #718 (merge commit `5a526202955d952a76fc9469bce33350089e34ef`, 2026-12-03)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, seventh pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-230-closeout-of-218-and-219-awaiting-bounds-and-stalled-hold-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the check inspects every row; the pins are each failed by their own mutation | shipped-as-modified (the clause "fails at `e58c761a`" is not evidenced by a run; the operator directed it) | `AwaitingBoundsCheck.java:59-68` (one `for` over the table groups no registered primitive used, an `inspectedGroups` set), `AwaitingBoundsCheckTest` (new, 197 lines: spare rows, matched control, row order, shared row, mixed references, `HOLDER_LEASE`, the three null arguments), `AwaitingBoundsBuilderContractTest:40-100`; the clause is satisfiable by reading (the check was unchanged since `e58c761a` and returned no violation for a spare defective row) |
| D2 — the texts say one thing | shipped-as-modified (one half of 2(e) not landed; some sentences left unconditional) | ADR `core-spi/019`, `core-spi.adoc:231-240`, DSL-49 `Guard`, the package text and the Javadoc agree on the spare row; the hold's and the record's `transaction_id` agree across `AuditEvent`, `CorrelationIds`, `runtime-start.adoc:195-197`, `core-service.adoc:162-165` and ADR `runtime-start/018` (stamp at decisions 2 and 4, alternative 4, the consequence on the ids; `core-spi/019` at three places); the greps `awaiting-bounds` and "bound table is another plan" 1 line before, 0 after |
| D3 — the test evidence of PLAN-V2-219 | shipped-as-modified (the premise "`execute.review` stays a commented fixture" holds in one class of three) | eleven literal lines at `5a526202^1` (AuditEventTest 4, RecordsTest 1, DetectorTest 6), none after; `RuntimeGenerators.words()` and `Generators.letterStrings(3,12)` used; display names and the episode-key comment say what the spec asked |

Files outside the Expected Surface: none; the 19 changed files equal the 19 paths of the surface one for one. No POM, dependency, log message or stored-format change; the production diff is the loop plus Javadoc.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the diff and the spec; the orchestrator re-read the decisive claims at their lines (`state-catalogue/01:274`, the `execute.review` literals per class, the ordering sentence in `AwaitingBoundsCheck`, the `transaction_id` wording of `stall-clocks-and-overdue-waits.adoc:15`, the check loop `:58-63`) and re-read the review gate and Sonar. By reading: no build, no test run, no write.

- **Dispatch:** one leaf — a 19-file code-and-documents diff with eleven mutation claims to reason through from the code.
- **Verdict:** layer 1 two minor; layer 2 one unmet half; layer 3 minors only, no defect in the loop.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | "a stamp in the Status line, as `core-spi/002:33` shows": `002:33` is a Consequences bullet, its Status section untouched; the spec contradicts its own precedent (the lane followed the precedent line, inline stamps) | checked | refutes | spec D2, `core-spi/002:33` |
| L1-2 | The premise "`execute.review` is a commented fixture and stays" holds in `StalledScopeDetectorTest` only; it is an uncommented literal in `AuditEventTest` (three lines) and `StalledScopeDetectorRecordsTest` (three), against the CLAUDE.md "a literal stays only where it is the contract and the test says so" | checked | refutes | grep per class at `5a526202` |
| L1-3 | The Done-when "fails at `e58c761a`" is satisfiable in logic; the lane could not show it because the base tree would not bootstrap | checked | confirms | `AwaitingBoundsCheck` unchanged since `e58c761a` |

**Layer 1 verdict:** findings — 2 (minor)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | the loop reads every registry id once and every unused table group once; the `orElseThrow` is unreachable through the public table | all eleven named mutations are falsified by reading (guard removed → the shared-row and row-without-source tests see a defect twice; `anyMatch`→`allMatch` twice → the mixed-row tests fail; `HOLDER_LEASE` → `NAMED_SOURCE_WITHOUT_NAME`; the contract builder without `.hold` → `assertEquals(canonical, built)` fails; `requireNonNull` removals → the message assertions fail) | the lane's "`WorkflowEngine#finish()` at `:2045-2048`": `finish()` is a private method of the inner class `Run` (class at `:1076`), the one-builder claim is true, and a third callStack-only builder, `Run.unwindAll()` at `:2042` (reached by `unwindToFallback` `:879`), is omitted from the list; the conclusion stands | checked (the symbol and the list are imprecise) |
| D2(e) | `runtime-start.adoc` states `call_path` REQUIRED and the builder refusal pinned by `StalledScopeDetectorRecordsTest` | none | the first half, `state-catalogue/01:274` saying the hold's list is empty where the Call-Path Breadcrumb is absent, did not land: the sentence reads "an empty list at the root frame" before and after; the landing does not claim it | checked (refutes) |
| D3 | the draws are accepted by `CallFrame` (`WorkflowStatus.java:232-237`, non-blank only) and are never blank | the draws are not vacuous: two `words()` draws collide with probability about 1.6e-4 and a collision leaves every assertion valid | none | checked |

**Layer 2 verdict:** findings — 2 (the unmet half of 2(e); the engine cite)

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `AwaitingBoundsCheck.java:48-51` | swapping `addRowViolations` and the `EVENT_OUTSIDE_ROW` check in `violationsOf` | the Javadoc "the row's own violations before the primitive's event check" (and the order among the three row violation kinds) is pinned by no test; no test has a row both defective and outside the event set | minor |
| L3-2 | `AwaitingBoundsCheck.java:22-23`, `package-info` | the class's first Javadoc sentence ("that the row is bounded", the rows of registered primitives) and the package text ("of a registry and of a table whose awaiting primitives are not bounded") | a defective spare row has no primitive: both sentences are weaker than the code, paragraph 3 and the `@return` are exact | minor |
| L3-3 | `doc/plans/stall-clocks-and-overdue-waits.adoc:15`, `store-schemas/12-machine-stores.adoc:359`, ADR `runtime-start/018` decision 2 (`:43-44`) | "the `plan_stalled` record still carries its own `transaction_id`" | no stall record carries one today (the detector passes `null`, ADR 018 `:90-94`); the sentences are unconditional, the `planStalled` Javadoc says "when the caller issues one" (`AuditEvent.java:383`) | minor |
| L3-4 | `pm-core/doc/developer/core-service.adoc:160-165`, `AuditEvent.java:367-370` | the amended sentence | still says the factory writes "the correlation ids the scope's status names", then says `transaction_id` is the record's own | minor |
| L3-5 | `AwaitingBoundsCheckTest:359-362` | the display name of the mixed-reference test ("a named reference without its name and an unnamed source…") | the `OPERATOR` source is a source that takes no name, not "unnamed"; the assertion is correct | minor |
| L3-6 | `AuditEventTest:95-96` | the display name embeds "until PLAN-V2-221" | becomes false when PLAN-V2-221 lands; intended by the spec's 3(b), will rot | info |
| L3-7 | the `execute.review` literals | see L1-2 | uncommented contract-ambiguous literals remain in two classes | minor |

**Layer 3 not shown by reading:** the 13,570-test run, the four failures against `0212b36d`, the eleven mutation logs, the build logs; whether the audit reader accepts a `plan_stalled` record with no `details.transaction_id` (`store-schemas/12:297` says every record a scope transaction owes carries one).

**Layer 3 verdict:** findings — 7 (5 minor, 1 info, 1 re-statement of L1-2); no blocker, no major, no defect in the loop

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | conforms | a scan of the five changed test files found no violator |
| CLAUDE.md § Code Standards | literals only where the contract, said by the test | deviates | L1-2 |
| CLAUDE.md § Code Standards | no generic exception, no new LogRecord, Optional rule, `@NullMarked`, JUnit 5/EasyMock, no AAA comments | conforms | none changed |
| CLAUDE.md § Dependencies | no dependency, plugin or POM change | conforms | `git diff --stat` |
| CLAUDE.md § Module Documentation | developer docs and ADRs amended in the plan's own PR | conforms | amended in place with inline stamps |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` `unknown`; executor 0.1.2235.
- Duration: queue waits of 494, 1,506, 300, 392 and 212 seconds on the machine-global build queue; one CI failure (`quarkus-alignment`, HTTP 429 from Maven Central) re-run green on the same head.
- Anomalies: the lane stopped twice for the operator (the executor skew 0.1.2216 → 0.1.2228, regenerated on the operator's word; the base tree that would not bootstrap, "continue, report the clause as not evidenced"); `sourcery` refused on its own diff budget (optional).

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed after the quota wait (refused 13:17Z, reviewed 14:57Z), five findings all fixed and resolved; three self-review rounds, the last open-free. Re-read: `review-gate --pr-number 718` answers `merge_allowed: true`, `all_handled`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, equal to the landing.
- CI/merge: merged through the merge queue as `5a526202`.
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=718` (issues 0, hotspots 0, quality gate ok in the landing): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `718`; `landing` `landings/PLAN-V2-230.md`; `plan_marshall_plan_id` `v2-230-closeout-of-218-and-219-awaiting-bounds-and-stalled-hold`
- [x] epic.md narrative reconciled
- [x] the leftovers staged as PLAN-V2-257 (the surface is 230's own, so one closeout rather than a split over 250 and 255)
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- The unmet half of 2(e), the unpinned ordering, the two weaker-than-code sentences, the unconditional `transaction_id` wording, the `core-service` tension, the display name, the `execute.review` literals and the engine cite: PLAN-V2-257.
- The assembly `plan-marshall-mcp` still owes the registry test, the rows and the groups (ADR `core-spi/019`, PM-WATCH-DSL-49); the owner of that repository decides it.
