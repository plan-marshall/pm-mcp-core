envelope_version=1
sender_type=plan
sender_id=rb-v2-243-closeout-and-remainder-of-161-workflow-engine-and-dsl-residue
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-04T06:23:23Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-243-closeout-and-remainder-of-161-workflow-engine-and-dsl-residue
epic=pm-mcp-core-m2-m4-v2
pr=#725
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

# PLAN-V2-243 — landing (runbook lane)

Merged as #725, merge commit `6fe9547542fb4babb22b40459ff355b9638658df`. The operator's answer to question 1 (R07) is **(A)**: the landing check runs only for `start`, `override` and `config_adopted`; `outline` and `realized` are skipped. The operator then authorised this run to deliver the remainder, and at the end selected "merge now, remainder open".

## Deliverables

| # | Verdict | Evidence | Order |
|---|---|---|---|
| 1 The cells that cannot fail | met | `refusedStartReturnsTheRefusal` (committed step), `unverifiedVersionRefused` (commit + log line), `refusesADefaultOutsideALongEnumType`, `shouldPersistTheStepOutThroughTheTransactionalOverload`, `countsTheWindowBackFromTheReadDay`, `landingImmuneSetIsTheDecision` + derived skip/check cases, `abort-terminal-not-terminal.pmwf`, `ConfigKeyRegistryTest` generator | `mutation-after` for 1(a)-(f); `none` for 1(g) (test-data conformance) |
| 2 The landed defects | met | `LANDING_IMMUNE` + Javadoc + ADR 021; `setFavourites` prune + lock + test; `composeStart` `Optional`; INV-REM-1 message + specification; ADR 045 heading + citing test; `Long.parseUnsignedLong`; `Unset`/`Empty` contract | `none` (item 2(e) was already settled by a merge) |
| 3 The false statements | met | ADR `workflow-dsl/018`, `01-grammar.adoc`, `workflow-dsl.adoc`, `workflow-ast.adoc`, `09-plan-instance.adoc`, `workflow-engine.adoc` (ADR 028 + entry address), `workflow-plan.adoc`, ADR `workflow-engine/015` | `none` |
| 4 Group A | **not met** | delivered: 34(c)'s INV-GEN-1 cases (optional form, default, fallback, added input, reorder) and its reader rows; 34(g); 83 (closed in the guide). Not delivered: 12(a), 54(d)-(j), the rest of 34(c), 52(b)-(d), 79(a)-(j), 80(e) | — |
| 5 Group B | **not met** | not started (38(d)(e)(g)(h), 51(a)-(h), 53(c)-(g), 40(c)-(h)) | — |
| 6 Group C | **not met** | not started (71(a)-(e), 78(a)-(g), 84(a)-(f)(h)(i)) | — |

Failing-run identifiers of the mutation evidence: `159f00b763cf4522afb01a6b69130268` (1(a)-(d), abort pin), `d686674995e24e2780941ac82e293e52` (1(e)), `0a50ccbdd1b947de8a178d576d9ecf8c` (1(f) set pin). Build: `verify` at `3d913df7` job `9deec3029b6141a5bb768f3ef463469c` (and `54bcf00b` job `77a2f7a4c9f94d2da3006eaef068217b`); CI Maven Build green on `02ec1da0`.

## Items of the archived spec (PLAN-V2-161)

Met: 12(c) (settled by #556, guide list names 045), 34(a) (echo + test), 34(b) (message + specification), 34(f) (constructor refusal + test), 34(g), 47's validator pin (with the clause met only through ADR 015 — see below), 53(a)'s read-day window (settled before this run; pinned by 1(e)), 79's `Unset` contract, 83.
Cut or left, with reasons: **12(a)** cut — execute is entered from the land lane *and* from the finalize re-entry, so no plan-phase state dominates every execute target even in the reference; a corridor that exempts the land entry still leaves the re-entry, and the item does not settle what a re-entry must pass. **54(d)** left — the two threads on merged #503; answering them adds no review value. **54(e)** recorded — `recordKept` is the caller's seam; the config-drift detection that calls it is the assembly's (Traceability "Not implemented yet"). **54(i)** recorded — the two misstated facts live in a merged PR body; no living document repeats them. **54(j)** partially read, left. **34(c)** partly delivered (see above). **52(b)** owed to PLAN-V2-15's spec at its outline (the ledger, not this repository). **52(c)/(d)**, **79(a)-(j)**, **80(e)**, **38/40/51/53/71/78/84** left — not reached in this run.

Item 47's "Test first" clause is **unmeetable as written**: ADR `workflow-engine/015` (the operator's decision of 2026-11-09) keys the end phase on the outcome id `aborted`, so `start.abandoned`, `start.refused` and the onboarding `abandoned` end `completed` by decision, and no test can pin the opposite. ADR 015 now names each of those ends.

## Personas and skills

Personas: `persona-module-tester` (D1 tests), `persona-implementer` (D2/D4 code), `persona-documenter` (D3), `persona-code-reviewer` (the review round). Skills read: `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc` — `skills: none named` beyond the spec's declarations; no skill added for surface drift.

## Hypotheses

- "`outline` and `realized` do not bind the `LANDING` axis" — **confirmed**: `PlanInstanceComposer.java:165` reads `facts.bound(Axis.LANDING)` for every event and the composer reads no store.
- "no shipped unit persists the end phase of an abort-like terminal" — **not shown by reading this repository**: the entry states delete the entry (State Catalogue 09); the product's units are the assembly's.

## Findings

Self-review round 1 (sub-agent, `persona-code-reviewer`) reported 11 findings; 9 were taken in `95be5f51`/`54bcf00b`, 1 was answered (the major landing-binding hole — it needs a persisted landing variant, a header/schema or request-contract change), 1 was a design note (the package-private constant). CodeRabbit: 1 major (answered as above), 6 minor (all fixed in `95be5f51`), 1 nitpick (fixed: an act is seeded and the arguments hoisted). Sonar: 4 issues at `3d913df7` (S6126 ×2, S5778, S3415), all fixed; 0 open at `02ec1da0`. Every thread was replied to before it was resolved.

## Reviewers

`coderabbit` (required): reviewed `3d913df7` with 1 major / 6 minor / 1 nitpick, re-checked green on `02ec1da0`; every finding disposed. `sourcery` (optional): refused on its own review budget ("250,000 diff characters for the last 7 days"), recorded, not gating.

## Operator questions

1. "Should the landing-variant check run for the running plan's own outline and realized compositions?" — options A (skip, recommended) / B (keep and state why) → **A**.
2. "The spec requires deliverables 4-6 in full and its valve does not apply. How do you want the remainder handled?" — options deliver now / authorise the cut / stop → **deliver the remainder now**.
3. "How should the pull request end?" — options merge now / leave open (recommended) / close → **merge now, remainder open**.

## Rule check

`guard: none on this harness (unenforced)`. The spec was read from the shared ledger worktree (`spec_source: ledger_worktree`, no `spec_differ`). `executor-skew` reported `skew` at the start (0.1.2228 vs 0.1.2235); the operator selected regeneration and `generate_executor` wrote 0.1.2235, re-checked `match`. The mailbox reports `no_mailbox` / `never_delivered` at all three reads — not read as "no mail". Every build was routed (`daemon_longpoll`); two routed submissions waited in the queue (389 s and 1017 s) and both completed. No shell file operation, no direct CI CLI, no forced push, no `git checkout`/`restore` was used; two base-sha-style mutations were reverted byte-exact (`git status` empty before each commit).

## Build server

`build_server: ready` at setup; 6 routed builds (`daemon_longpoll`), 0 fallbacks, 0 retries, 0 killed. One mutation run shared a single job id for four tests (`159f00b7…`), recorded as such rather than as four separate runs.

## Residue

The open major finding (outline/realized immunity cannot be enforced because the version persists no landing variant), the D4 remainder, and deliverables 5 and 6 — all named above for the next closeout.
