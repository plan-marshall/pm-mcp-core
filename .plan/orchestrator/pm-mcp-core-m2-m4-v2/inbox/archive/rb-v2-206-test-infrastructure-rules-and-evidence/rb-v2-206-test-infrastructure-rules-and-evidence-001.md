envelope_version=1
sender_type=plan
sender_id=rb-v2-206-test-infrastructure-rules-and-evidence
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-03T05:01:02Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-206-test-infrastructure-rules-and-evidence
epic=pm-mcp-core-m2-m4-v2
pr=#710
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2216
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-V2-206 — landing

Merge commit `9f26cdea6540b8c2c1ef60353a84e5ced856f0b7` (PR #710). Standing rules: **r7**, rule ids
**R05, R06, R19, R20** (R21 binds the orchestrator's analysis, not this plan).

## 1. Deliverables

Every Done-when is met. `order` is the lane's evidence order; job logs live under
`/home/oliver/.plan-marshall/marshalld/job-logs/<id>.log`, maven logs under
`.plan/local/plans/NO_PLAN/build-results/`.

| Done-when (spec 42–50) | Verdict | Test | order | Failing run / commit |
|---|---|---|---|---|
| Deliverables 1–5 | met | — | — | commits `cd6041f3`, `f20bd728`, `2e9e4042`, `e89cdc92`, `22840ea6`, `c1b891c7`, `46c119d3`, `b467c4db`, merge `8ff565a6` |
| A scratch constant hard-coded to 600 fails the new test (log id) | met | `theThresholdConstantFollowsTheLoadedResource` | `mutation-after` | at `cd6041f3` with `THRESHOLD = Duration.ofSeconds(600)`: expected `<PT42S>`, was `<PT10M>`, job log `24efda86d91e48d9aadf5a442418b417`, reverted |
| No `public final class` + private ctor + static-only among the three; scan in the PR body | met | `HostToolCalls`, `ProcessLiveness`, `JsonDocuments` | `none` | scan 27 → 24 in `pm-runtime/src/test`, 4 private-ctor helpers in the providers (0 of the utility shape) |
| `LspClientTest` ten consecutive runs, log ids | met | `LspClientTest` (6 tests per run) | `none` | ten green at `46c119d3`: `5e5f0e22308243f08ea6c033c79b742d`, `8e9a8b1862d743f2b3056ea43edf38ec`, `0021da7de55241e4bfc66a900a212048`, `b979e30587fb47cca3b6c30d66f1b454`, `194c2d11dbfc4f2c9f86f95ca08b443d`, `bbe6c47ca743493c89fe301343696572`, `1b1cae7dd6824209a5c02d822d0c75f3`, `8e9f0cd34c884a7391ac28f545a927f1`, `2a9567d28f2f4c2ab886aa08ae1a072e`, `49a3ce2ba7fd4e08be6163fe3468e460` |
| Both documents name the right content; ADR 012 and CLAUDE.md carry the sentence | met | `pm-runtime/README.adoc`, generators `package-info.java`, `doc/adr/012`, `CLAUDE.md` § Generator Artifacts | `none` | — |
| Coverage per module and the integration results in the PR body | met | `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-runtime -am` | `none` | instruction/branch: `pm-core` 93/86, `pm-workflow` 93/85, `pm-runtime` 92/84, `pm-provider-http` 96/93, `-ci` 97/90, `-git` 95/86, `-github` 98/89, `-gitlab` 98/88, `-sonar` 100/94 |
| Build: `verify -Ppre-commit` (rewrites committed), `verify`, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-runtime -am` | met | as listed | `none` | all green (below) |
| Sonar: 0, or each key selected, or `unknown` | met | `sonar read_open_issues --pr 710` | `none` | `count_status: confirmed`, `open_issue_count: 0` at `b467c4db` and at the merge head `8ff565a6` |

Per-head test runs: full `verify` at `46c119d3` (job `fbdd317f21f240d0912220d0f6574c02`,
`maven-2026-12-02-224449.log`, 13 572 reported / 36 skipped / 13 536 executed), at `b467c4db` (job
`e156b8facdb9499492e6cc7d28a23a6f`, `maven-2026-12-03-032817.log`, 13 536 executed) and at the merge
head `8ff565a6` after merging `origin/main` (job `5ab23df3a962400594430344a597c60b`,
`maven-2026-12-03-035526.log`, 13 558 executed). `verify -Pcoverage` at `46c119d3`
(`maven-2026-12-02-232102.log`), integration at `46c119d3` (`pm-runtime/maven-2026-12-03-000115.log`,
47 reported / 2 skipped / 45 executed), `verify -Ppre-commit` at `46c119d3`
(job `235076ca1ee243f5b31c90e9226ac875`) and before it (job `b5ac7783eeaf418285a03f06ca3f6780`, which
produced the rewrites committed as `22840ea6`).

## 2. Personas and skills

- D1: `persona-implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:junit-core`,
  `pm-dev-java-cui:cui-testing`.
- D2: `persona-implementer`; `pm-dev-java:java-lombok`, `pm-dev-java:java-core`,
  `pm-dev-java:junit-core`.
- D3: `persona-module-tester`; `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- D4: `persona-documenter`; `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc`.
- D5: `persona-module-tester`; `pm-dev-java:junit-core`.
- Self-review and PR triage: `persona-code-reviewer`.
- skills added: none (no surface drift); the plan's own R06 work added `pm-dev-java:javadoc` judgement
  to the ADR/developer-doc writing, already declared in D4.

## 3. Hypotheses

- *The seam plus an alternate class loader makes a hard-coded `THRESHOLD` fail* — **confirmed**:
  `StalledScopeDetector.java:60` (`THRESHOLD = threshold(LIMITS)`) and `:66-71` (the seam);
  `pm-core/.../config/LimitProperties.java:47` resolves the resource through `LimitProperties.class`'s
  own loader. The mutation run is the evidence.
- *The `stubborn` flake is caused by the fixed initialize bound* — **not shown by reading** (the spec
  says so too). Consistent with the measurement the test Javadoc records (fixture JVM start 2.0–2.7 s
  under load); the ten green runs at the head are the evidence that the 5 s bound holds. The decision
  (one bound for both roles) is ADR `runtime-lsp/002`.

## 4. Findings

Self-review round 1 (15 items) and round 2 (9 items), plus one CodeRabbit finding. All fixed except the
five recorded below.

- CodeRabbit inline `inline-1` (minor, functional correctness): the ADR understated `close()`'s two
  waits — **fixed** in `b467c4db`, thread `PRRT_kwDOVBd2NM6-9aT2` replied and resolved.
- Self-review, fixed: the artifact enumerations named ten of eleven factories and dropped
  `ResolvedSkill`; ADR `runtime-lsp/002` carried a false cost sentence; the `runtime.start` developer
  guide and `doc/Traceability.adoc` still described the un-failable threshold check; ADR 012's
  Status/Date, the ADR index row, the `LspClientTest` Javadoc, ADR 025's precision and the loader
  constructor's `@param`s.
- Self-review, recorded: the `-Ppre-commit` profile rewrote four out-of-surface files, one of them a
  whitespace-only line split in the production file
  `pm-workflow/.../WorkflowValidator.java` — **the one declared exception to the spec's "no production
  change" clause**; the gate produces it and is idempotent with it, so reverting would make the gate
  non-idempotent. Two pm-workflow test imports carry the formatter's blank-line placement.
- Self-review, recorded: `StalledScopeDetectorTest` is 1297 lines — R20's 400-line budget **reported,
  not enforced**. The isolated-loader test fails closed on a renamed resource or a changed reader class.
- Round-1 findings 1–3, now answered: the evidence cites existing log paths; every build was re-run at
  the final head; the Sonar read and the PR-body obligations were completed after the PR opened.

## 5. Reviewers

| Reviewer | Role | Outcome | Head | History |
|---|---|---|---|---|
| `coderabbit` | required | reviewed | `46c119d3` | triggered 00:16Z → refused (rate limit); re-triggered 01:50Z → refused; escalated `@coderabbitai full review` 03:22Z → **full review finished 03:26Z**; one minor finding, fixed in `b467c4db`. Marked `review_complete_after_handling`: its marker-bearing review (`kind=reviewed`, `coveredCommitId=46c119d…`) stands for the later heads, so no re-trigger after the fix or the `origin/main` merge |
| `sourcery` | optional | reviewed (not gating) | merge head | refused twice on its own budget, then the `Sourcery review` check reported success; no finding was raised |

Standing review authorization: not needed — the reviewer's own qualifying review exists and every
finding of it is handled.

## 6. Operator questions

none asked. No free-text operator messages were received during the run.

## 7. Rule check

- Guard: `guard: none on this harness (unenforced)` — the opencode harness has no pre-tool-use hook, so
  nothing was enforced and no guard-log line exists for this run.
- Deviations of the run's own actions:
  - the first routed builds were submitted before the `build-routing` check was run (ordering slip; the
    check answered `auto` afterwards and every build stayed routed) — recorded, no effect on any result;
  - the `verify -Ppre-commit` gate rewrote a whitespace-only line split in
    `pm-workflow/.../WorkflowValidator.java`, a production file the spec's constraint did not
    anticipate; committed as `22840ea6` and declared above;
  - commit `22840ea6`'s message calls all five files "import-order rewrites" while one of them is a
    line split — the message is imprecise, the diff is not.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ` marker (both copies absent/equal at the
  read). `executor-skew`: `match` (executor and lane text both `0.1.2216`) — recorded, no question.
- Shell/file rules: every script ran through the executor, every build through `build-maven`, every CI
  action through `ci`; no `gh`/`glab`, no build wrapper, no inline python, no `sleep` (the waits used
  `ci pr wait-for-comments` / `build_server wait`).
- Restarts: none. Killed sub-agents: none. Re-dispatches: the self-review was run as two rounds
  (`ses_dc7b523…`, `ses_dc740b6…`) on the same diff evolution.

## 8. Build server

- Setup preflight: `ready` (registered). Every build ran `daemon_longpoll`; no build fell back, no
  launch fault, no `killed` job. `build-routing` answered `auto` (`executor_in_worktree: present`).
- Mechanism counts: `daemon_longpoll` 24, `in_process_fallback` 0. Queued waits of several minutes are
  the daemon's slot contention, not a degradation.
- `runtime_stamp_reason`: none; `plugin_version` is `unknown` (the runtime-info seam returned none).

## 9. Residue

- Nothing open. No base-sha Done-when existed, so no `{plan}-base` tree was created and `cleanup_owed`
  is false; the worktree was removed, the branch pruned locally and remotely, and the main checkout is
  at the merge commit.
- For the orchestrator's layer-1 analysis: the spec's Standing Constraints "test counts per class as at
  3ba79c4f" is unsatisfiable beside D1 (46 → 48 tests in `StalledScopeDetectorTest`), and D2 says the
  scan finds 26 private-constructor classes while the measured population is 27 at the base.
  `CLAUDE.md`'s Lombok-module list names only `pm-workflow` and `pm-provider-sonar` although `pm-core`
  and `pm-runtime` use Lombok too; this plan adds no dependency.
