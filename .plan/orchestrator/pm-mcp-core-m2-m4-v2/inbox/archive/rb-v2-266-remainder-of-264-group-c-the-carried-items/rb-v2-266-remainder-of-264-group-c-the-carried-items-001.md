envelope_version=1
sender_type=plan
sender_id=rb-v2-266-remainder-of-264-group-c-the-carried-items
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-05T22:27:27Z
revision=1
amended=2026-12-05T22:27:52Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-266-remainder-of-264-group-c-the-carried-items
epic=pm-mcp-core-m2-m4-v2
pr=#764
merge_state=merged
cleanup_owed=false
deliverables_total=1
deliverables_done=1
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2241
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Deliverables

One deliverable, "The carried items" (71(a)-(e), 78(a)-(g), 84(a)-(f)(h)(i)).

**Done-when: every item is delivered as its text says, or the landing message names the part not delivered and why — met**, with the one named exception below.

| Item | Disposition | Evidence |
|---|---|---|
| 71(a) | delivered | `ReasonConditionTest.clearedConditionRunsAgain` now reads the history and pins the second `entered` line; `compositeJobRestsAfterTheClear` and `operatorLinkRestsAfterTheClear` added (commit `958187bd2`) |
| 71(b) | delivered | `refusesAnInvalidConditionKind` pins the `IllegalArgumentException` naming the kind (the settlement builds the raised exit before the condition is set; the site moved after PLAN-V2-19, recorded in `history.md`); `raisesPreconditionUnmet`; `PrimitiveRegistryTest.acceptsTheLongest` / `refusesOneOverTheLongest` for the 32/33 boundary |
| 71(c) | delivered | `workflow-engine.adoc` § Reasons and Conditions states the second `entered` line and the primitive's second run after a clear (an idempotency hazard), and the two parked cases |
| 71(d) | **not delivered, named** | The test that a raise merges no fact of the result into the frame's result record cannot fail: the record lives one advance and a raise ends it, so a test would pass on either order. The guide states why (its "Not observable by a test" bullet). The deliverable's Done-when permits this named non-delivery |
| 71(e) | delivered | `WorkflowEngine.advance` Javadoc names the reason-raised condition; the undeclared-reason fault no longer reads two ways (`with no reason` vs `with the reason 'x'`), its test retargeted |
| 78(a) | delivered | `CommandId` Javadoc, `core-id.adoc` and the identifier registry say the id is drawn per primitive run as well as per pushed frame |
| 78(b) | delivered | `shouldCarryTheFrameCorrelation` proves the command's correlation equals the pushed frame's; `shouldPersistNeitherCommandNorSettlement` proves no command id reaches the status/history; `shouldWriteNothingOnAFault` proves a faulting chain stages no write; the guide cites them |
| 78(c) | delivered | `05-primitives.adoc` § The Command and its Settlement states the persisted command log is not implemented yet (R05 r7 wording, no "Remaining:" paragraph) |
| 78(d) | delivered | `PrimitiveOutcome.WIRE_NAME_GRAMMAR` and `OutcomeReason.WIRE_NAME_GRAMMAR` are the single definitions; `PrimitiveRegistry` and `CommandSettlement` read them; the settlement's messages print `pattern()`; ADR `core-spi/020`, ADR `core-spi/017` amended, `core-spi.adoc` |
| 78(e) | settled on `main` | the guide's Decisions list already runs ADR 001 to 028, including 019 to 022 |
| 78(f) | delivered | every moved line re-read at the head |
| 78(g) | not edited | history, as the item says |
| 84(a) | delivered | `workflow-plan.adoc` testing section states revision `3`, as the shipped file and `CompositionRulesTest` |
| 84(b) | delivered | `workflow-engine.adoc` lists `realized` among the server events |
| 84(c) | delivered | ADR `core-store/071` and ADR `workflow-plan/008` carry "Amended by" with what stands; ADR 029 and the guide say "amends" |
| 84(d) | delivered | `PlanFacts` Javadoc and `workflow-plan.adoc` state that `empty` and `unset` are refused on `realized_footprint`, so the admitted operators treat absence as indeterminate |
| 84(e) | delivered | Traceability: PM-WF-11 Documentation names ADR `core-store/091`; PM-WF-25 names ADR `workflow-plan/029` and `workflow-verify/044` and the `realized` event; the ADR ranges run to 029 and 044; the alignment block names `realized` and the footprint. The obsolete 3022-3023 range reading was settled by #755 |
| 84(f) | delivered | `commit-boundary.adoc` states the lift is removed and names ADR 091; the matcher's coverage is limited to the hook family |
| 84(h) | delivered | `PlanFacts.realizedFootprintDigest()` and `digest()` sort the footprint; `realizedFootprintDigestIgnoresOrder` proves it |
| 84(i) | delivered | `workflow-plan.adoc` states why a malformed request is a constructor refusal while a refused version is a value (ADR 029) |

**Done-when: every new test fails on the scratch mutation of the code it guards (a log id each) — met** (each `mutation-after`):

| Test | Failing run (mutation) |
|---|---|
| `refusesOneOverTheLongest` | `c366e52e9d9140f1bf24146830d65a6a` (bound 31→32) |
| `acceptsTheLongest` | `8718bd354f594d6c8de5eeaf3db9128f` (bound 31→30) |
| `refusesAnInvalidConditionKind` | `51e66fbd84b0455c8ea26cf3a44d64f1` (settlement accepts `config_drift`) |
| `raisesPreconditionUnmet` | `51e66fbd84b0455c8ea26cf3a44d64f1` (`runPrimitive` hard-codes `footprint_violation`) |
| `shouldCarryTheFrameCorrelation` | `51e66fbd84b0455c8ea26cf3a44d64f1` (command draws its own correlation) |
| `shouldPersistNeitherCommandNorSettlement` | `aa9ab078d4f84ca7855504f64c4d2585` (`settle` records the command id into the history) |
| `shouldWriteNothingOnAFault` | `aa9ab078d4f84ca7855504f64c4d2585` (`recordHistory` at the chain head) |
| `compositeJobRestsAfterTheClear` | `aa9ab078d4f84ca7855504f64c4d2585` (`advance` chains parked states) |
| `operatorLinkRestsAfterTheClear` | `aa9ab078d4f84ca7855504f64c4d2585` (`advance` chains link states) |
| `clearedConditionRunsAgain` | `fce4c56e2318486fad529df725fd3089` (`enter()` writes no `entered` line; expected `[ENTERED, ENTERED, LEFT, ENTERED]`, was `[LEFT]`) |
| `realizedFootprintDigestIgnoresOrder` | `51e66fbd84b0455c8ea26cf3a44d64f1` (sorting removed) |

Per-head test runs: `module-tests` at `48e35e498` (13 972 tests, build `5719817c`), at `8710caa91` (13 972, `56b7bfea`), at `cc027ef8` (13 984, `9243ca41`), at `a5d5c85d2` (14 022, `57c40a40`).

**Done-when: no changed sentence is stronger than code/tests; no behaviour outside the items — met** after the self-review fixes (round 1 found three major and five minor statement defects; all fixed in `48e35e498`).

**Done-when: `verify -Ppre-commit`, `verify`, `verify -Pcoverage` green — met** at the merge head `a5d5c85d2`: pre-commit `c7c32d6c` (14 022 tests, no rewrite), verify `57c40a40` (14 022), coverage `24a6d450` (14 022).

**Done-when: the self-review round ran — met** (two rounds, `persona-code-reviewer` read-only sub-agent; round 2 clear).

**Done-when: Sonar open-finding read is `0` or operator-selected — met**: `count_status: confirmed`, 0 at `a5d5c85d2`, quality gate `ok`; no dismissal was needed.

## Personas and skills

- Production code: `persona-implementer`; unit and module tests: `persona-module-tester` applied as a standard; documentation: `persona-documenter`; every review and every PR-comment triage: `persona-code-reviewer` (standard only).
- Skills read: `java-core`, `junit-core` (pm-dev-java), `cui-testing` (pm-dev-java-cui), `ref-asciidoc` (pm-documents).
- `skills added: none` — no surface drift beyond the spec's Expected Surface (the five extra files are 78(d) and R06: `PrimitiveOutcome`, `PrimitiveRegistry`, ADR `core-spi/017`, ADR `core-spi/020`, `core-spi.adoc`).

## Hypotheses

- HYPOTHESIS (the surface is that of the archived items 71, 78 and 84) — **corroborated** at the head: all 23 files exist; `git log 55ca80ef1..HEAD` shows only #755 touching `Traceability.adoc`, `workflow-engine.adoc`, `workflow-plan.adoc` and `PlanInstanceComposerTest.java` of them, and each was re-read at the head.
- Verify-first clause — no merge since `55ca80ef1` settled an item; #755 and #762 (PLAN-V2-125) touched the test trees, both merged in before the final head.

## Findings

- Self-review round 1: 3 major, 5 minor, all fixed in `48e35e498` (ADR 020's false message claim; `PrimitiveOutcome`'s false history-line claim; two missing 84(e) Traceability fixes; ADR 008/029 "superseded" vs "amended"; `core-spi.adoc` "declared once"; ADR 020's test-binding overclaim; a test display name; two tests missing the raise guard).
- Self-review round 2: no open findings.
- CodeRabbit (review of `48e35e4`): 2 minors — `commit-boundary.adoc:16` stated the matcher covers every protected path (fixed: the hook family only, the other families owed) and `ReasonFixtures` duplicated outcome route literals (fixed: derived from `CheckOutcome`); both fixed in `8710caa91`, replied-to and resolved. CodeRabbit's review of `cc027ef8` reported no actionable comments.
- Sonar `java:S5778` on the new `assertThrows` lambda (a status computed inside it) — fixed in `07f48688c`.
- `71(d)` named as not delivered (see the table).

## Reviewers

- `coderabbit` (required): reviewed `48e35e4` (2 minor inline findings, fixed in `8710caa91`), re-reviewed `cc027ef8` with no actionable comments and a `kind=reviewed` marker, and its check passed on the merge head. `review-gate --required-reviewer coderabbit` = `merge_allowed: true` at `a5d5c85d2`.
- `sourcery` (optional): refused on its monthly quota ("Reviews resume on 21 December 2026"); optional, so it gated nothing.
- Reviews awaited: `ci checks wait` three times (496 s, 481 s, 505 s) after each pushed head; one CodeRabbit rate-limit refusal on the second trigger resolved by the automatic review of the next head.

## Operator questions

None asked. No free-text operator messages in this run.

## Rule check

- `guard: none on this harness (unenforced)`; the resolve result reported `guard: none`.
- `spec_source: ledger_worktree`, no `spec_differ` marker.
- `executor-skew`: `match` (executor and lane both `0.1.2241`).
- Stated rule breaks of this run: several shell file operations — `ls` (a directory listing of `.plan/orchestrator/.../plans/`, `ls` of an ADR directory, `ls -t` of the build log directory, `ls` of a test package), `wc -l` (three times), `grep` over repository files and build logs, and `date` in a path; one read outside the repository of the harness's own saved skill-tool output. No build, test, git-grep or CI CLI was called outside its resolved command; no temp file outside `.plan/temp/`.
- Application behaviour change beyond 84(h): `PlanFacts.digest()` is now also order-insensitive for `realized_footprint` (documented at `workflow-plan.adoc`; keeps the two header digests coherent). No other behaviour changed.

## Build server

- Setup preflight: `ready` (registered). All local builds were routed (`mechanism=daemon_longpoll`, `requested=auto, resolved=routed, reason=None`), count: module-tests × 8, verify × 6, `verify -Ppre-commit` × 5, `verify -Pcoverage` × 4, test-compile × 1.
- Fallbacks/retries: one bound expiry on `module-tests` (`timeout_used_seconds 323`, learned, job `b76b802e…`) — re-run with `--timeout 900`, no result-code fallback; one bound expiry avoided by raising the timeout on every later build; one CI `quarkus-alignment` failure (Maven Central 404 for `quarkus-bom:3.40.1`, independent of the diff) re-run with `ci checks rerun` and green. No `killed` job.

## Residue

None open. The working tree is clean, the branch and its remote ref are pruned, and the main checkout is at `4c7578b2`. Every build ran with the shell in the main checkout against the plan worktree, which is now removed.
