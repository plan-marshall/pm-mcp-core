envelope_version=1
sender_type=plan
sender_id=rb-v2-204-http-tests-one-routing-shape-and-the-sonar-boundaries
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-11-29T16:39:31Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-204-http-tests-one-routing-shape-and-the-sonar-boundaries
epic=pm-mcp-core-m2-m4-v2
pr=#665
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2184
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-V2-204 landing — the HTTP tests: one routing shape, the static answers on the annotation, the Sonar boundaries pinned, the log records asserted and the hand-made handler gone

Standing rules: revision r7, read in full at session start; rules R04, R05, R06, R11, R16, R19 and R20 apply (R21 binds the orchestrator, not this plan).

## Deliverables

1. **D1 — the helper and the decisions — met.** Order `none` (additive: the helper and its test are new). `Routing` and `RoutingTest` (7 tests) in `pm-core:tests`, `pm-core/pom.xml` (test dependency and test-jar `includes`), ADR 012 and ADR 017 amended (Status, Date, Context, Decision, Alternatives Considered, Consequences, Source), `doc/adr/README.adoc`, `pm-core/README.adoc`, `CLAUDE.md` and `.opencode/rules/plan-marshall-standing-rules.md`. Commit `ef919e78`.
   The placement is the binding Re-Ground Record of 2026-11-28 (operator answer "2"): the helper lives in `pm-core:tests`, not the spec text's `pm-provider-http:tests`, so `pm-runtime` reaches it; the two D1 sub-bullets that fall away (the `pm-provider-http/pom.xml` widening and the `pm-provider-sonar` test-jar) are not done, with the reason in the PR body and ADR 017.
2. **D2 — routing converted — met.** Order `none` (infrastructure move; the acceptance is the mutation evidence below). `new ModuleDispatcherElement` in 12 classes before, 3 after (the helper and the two CI-provider tests, both request-dependent); `@MockResponseConfig` in 5 classes before (57/37/4/2/1), 7 after; 5 classes still without (all generated or overridden answers). The per-class table is in the PR body. Commits `d465c163`, `3a1874fb`.
3. **D3 — the Sonar boundaries — met.** Order `mutation-after` (the committed fix was reverted three ways; each reverted clean). Tests `completesAtOneFullPage`, `completesAtTheCap`, `stopsAtTheCap`, `refusesArguments`; failing runs: job log `1120fc4c6b9e4a67b5dc93b6f029117b` (one page too many), `7f8934b7f06743c8aabba62f253f6ab5` (one too few), `3f0cc2660fd246dba90f4d3c86fe0c9d` (pull request 0 accepted). Commit `b124668a`.
4. **D4 — the records and the handler — met.** Order `mutation-after`: all four `LOGGER.warn` calls removed at once fails `anotherProgramRefused`, `unknownOwnerRefused`, `changedDigestRefused`, `noneStillValidated`, `notReady` and the pre-existing `EndpointHarnessReadinessTest.notReadyEndpointLogs`, job log `8277312e27fa46c0a7d6e193de5cf314`; reverted clean. `extends Handler` is empty; `LoggedWatch` removed and the scan baseline line dropped. Commit `73d45a7b`.
5. **D5 — the documents — met.** Order `none`. The four developer guides cite ADR 017; ADR 010, `CLAUDE.md` and the OpenCode standing rules read the supersession in the past tense; ADR 017's Context names the four classes. Commit `e1345e35`.

Done-when checks:
- **The counts before and after, with the per-class reason — met**; the tables are in the PR body (`:22-41`).
- **The Sonar edges fail against a scratch client (log ids) — met**; the three `mutation-after` runs above.
- **`extends Handler` empty and the dispatcher grep empty — met**; order `none`. `git grep` finds no `extends Handler`, no `setDispatcher`, no `new Dispatcher`, no `extends Dispatcher` outside ADR 017's prose; the records' mutation is above.
- **The suites keep their test counts per class — met for the conversion (no test method removed), with the one D3-mandated rise**: `SonarClientTest` 13 → 15 (`completesAtOneFullPage`, `completesAtTheCap`), `pm-core` gains `RoutingTest` (7), the other eleven classes unchanged. The clause cannot hold literally beside D3's demand for new cases; no test was lost.
- **Build — met**: whole-repository `verify` `db3f6b2ef76f4470b1a5e5b912a54830` (907 s), `verify -Ppre-commit` `660431033e434ae0b00fb04a73cd578c` (938 s), `verify -Pcoverage` `8ee69171b4f44753af06dccda03f753d` (950 s), `verify -Pintegration-tests -pl pm-runtime -am` `1e870748c344439c9a53bef07ed63949` (411 s); the merge head `deb72311` gated by `verify -Ppre-commit` `2b7098ed344b4db4bd33d1274c071911` (917 s). CI green on every pushed head.
- **Sonar — met**: `0` open new-code issues (`confirmed`, no hotspot) at `deb72311`; the quality gate passed; `sonar-gate` `merge_allowed: true` (`no_open_issues`).

## Personas and skills

- D1: `persona-implementer` with `java-core`, `javadoc`, `junit-core`, `cui-testing`, `cui-http-testing`.
- D2/D3: `persona-module-tester` with `java-core`, `junit-core`, `cui-testing`, `cui-http-testing`.
- D4: `persona-module-tester` with `cui-logging`, `junit-core`, `cui-testing`.
- D5: `persona-documenter` with `ref-asciidoc`.
- Self-review and comment triage: `persona-code-reviewer`.
- Skills added for surface drift: none (the helper's home is the binding re-ground, not a new module).

## Hypotheses

- OBSERVED/HYPOTHESIS "ADR 017's Context says a dispatcher answers whatever request reaches it" — confirmed at `doc/adr/017:17`.
- The helper's package and name — decided in D1 as `de.planmarshall.core.testing.routing.Routing` (spec's HYPOTHESIS said "decided at the outline").
- The five `pm-runtime` classes' helper — the operator's 2026-11-28 answer ("2") resolved it: the shared helper reaches `pm-runtime` from `pm-core:tests`.

## Findings

- Self-review round 1 (sub-agent, read-only): clear after fixes — the helper keeps the empty-body semantics of the code it replaced; the Sonar routing is reset per invocation although its nested group is per class; the supervision barrier asserts the record by its constant; the two endpoint Javadocs name the annotation answers; the static readiness and models cases pin the fixture path; `pm-core/README.adoc`, ADR 012's dates and the OpenCode dependency list corrected. Commits `e49a43cf`, `17df33b5`.
- CodeRabbit (review of `e0bc82b5`, marker `kind=reviewed`): one inline finding on `RoutingTest` (the reset test would pass even if `reset()` stopped clearing the queue). Fixed in `5e6b6551` (two answers primed, one consumed before `reset()`), replied and resolved; disposition `coderabbit inline inline-1 — 5e6b6551`.
- Sonar new code: five issues after the first push (S1172, S2925, S9358, S1130 ×2), all fixed in `e0bc82b5` (S2925 suppressed inline with its reason); the re-read is `0`.
- CI: the first `checks wait` timed out once with two matrix jobs still running, then green; no failing check.

## Reviewers

- `coderabbit` (required, `quota_limited`, `review_complete_after_handling`): reviewed `e0bc82b5` with a full review and the `final_review_risk_coverage` marker (`kind=reviewed`, covered `e0bc82b5`); one finding, handled in `5e6b6551`; the review counts for the merge head `deb72311` under the done exemption, so no re-trigger was posted. Trigger history: `@coderabbitai review` at 13:08 (rate-limited), again at 13:56 (reviewed `e0bc82b5`), and the 14:04 reply said the last commit was already reviewed.
- `sourcery` (optional, `quota_limited`): refused at 13:07 and 13:08 on its 7-day budget (250 000 diff characters; next request in 1 day 8 hours). Not gating; recorded.

## Operator questions

None asked. No free-text operator message arrived during the run.

## Rule check

Guard: `guard: none` on this harness (unenforced), so no guard-log line exists for the run; the check below counts the run's own actions.

- **Shell file operations (not kept).** The run used shell `grep`, `git grep`, `find`, `ls`, `sed` and one `cat` heredoc to read and search files, which section 1 forbids (the file tools instead); two `sed -i` calls replaced call sites and one `cat >>` appended to the progress file. No `&&`, `;`, pipes, command substitution or loops were used in build/CI calls.
- **build-routing (not run).** The `runbook_lane build-routing` verb was not called before the first routed build; the build server itself resolved every build `routed` (`auto`), and the worktree reported `executor_in_worktree: present`, so the outcome matches the verb's `auto` answer, but the check was not issued.
- **Re-read cadence (not kept).** The lane text was read in full at session start and once more while reading it; it was not re-read after the long build-queue waits (one wait exceeded 2 400 s), which the re-read rule treats as an idle gap.
- **Base-tree evidence**: not used — no Done-when says "fails at `{sha}`".
- **Kept:** every build through the resolved build commands; every CI action through `ci`; the commit trailer on every commit; no `git stash`/`restore`/`checkout --`/`rebase`/force; the main checkout untouched (all edits in the worktree); `.plan/` writes only in `.plan/temp/` and the `ci` body slots; the spec read from the ledger worktree (`spec_source: ledger_worktree`, no `spec_differ` marker).
- Sub-agents: one self-review sub-agent (read-only). No restarts, no killed sub-agent, no re-dispatch.

## Build server

- Setup preflight: `ready` (the worktree is enrolled).
- Mechanism: `daemon_longpoll` for every build; no `in_process_fallback`.
- Fallbacks/retries: one bound expiry on the first module-tests run (default 300 s, 6271 tests passed before the cut); re-submitted with `--timeout 1246` — a bound change, not a fallback. No launch-fault retry; no `killed` job.
- `runtime_stamp_reason`: none.

## Residue

- The spec's D1 text still names `pm-provider-http:tests`; the binding Re-Ground Record supersedes it, and the PR body and ADR 017 state the real home. A later spec edit could align the text.
- The `cui-test-mockwebserver-junit5` version comes from the parent POM; the operator's 2026-11-28 word is the authorisation for the `pm-core` half.
- Sourcery holds no review (quota); it is optional and does not gate.
