envelope_version=1
sender_type=plan
sender_id=rb-v2-209-baseline-red-cause-and-adopt-base-branch-in-the-schemas
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-11-29T17:48:40Z
revision=1
amended=2026-11-29T17:50:11Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-209-baseline-red-cause-and-adopt-base-branch-in-the-schemas
epic=pm-mcp-core-m2-m4-v2
pr=#664
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=0.1.2183
executor_version=0.1.2184
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced) — the resolve result reported `guard: none` for opencode, so the guard-log read below is vacuous by construction.

Standing rules: r7, R02, R05, R06, R08, R10, R11, R13, R18, R19, R20 (R21 binds the orchestrator's analysis, not this plan).

# Landing PLAN-V2-209 — baseline-red cause, pull-request causes and the server base writes in the schemas

Merged as #664, merge commit `fa361838ccbe6dc6e160630a8bffca3edfcf3267`; branch
`feature/v2-209-baseline-red-cause-and-adopt-base-branch-in-the-schemas`, pruned local and remote; the worktree removed
clean; main pulled to `fa361838`.

## 1. Deliverables

All five are met. Orders: `test-first` where the test was written and seen failing against the unfixed code,
`mutation-after` where the failing output came from mutating the committed guard, `none` where no failing output exists.

| Done-when clause | Verdict | Order | Test | Failing run | Commit |
|---|---|---|---|---|---|
| the tests of D1 fail at the head and hold after D2 | met | test-first | `GapRecordSchemaParityTest` (4 cases), `PlanInstanceHeaderTest.newMergePathFallbackCausesValidate` | base head `2e0677b`: pm-core 9 failed of 24 (`b9a893d4df2942c59c62f81c889b5053`), pm-workflow 1 failed of 69 (`d057245268f74a21855a146bde3b6901`) | `7e268816` (D1) |
| the two schema files, `CompositionCause` and the specification name the same causes in the same order; the parity pin holds | met | test-first | `PlanInstanceHeaderTest$WireNames#fallbackCausesClosed` (green at `2673303e`, `1d82ed48`), `GapRecordSchemaParityTest` | same run | `2673303e` (D2) |
| `deliverable_removed` has a recorded outcome | met | test-first | `PlanInstanceHeaderTest.deliverableRemovedIsNoFallbackCause` | same run | `2673303e` |
| `pr_closed`/`pr_merged` in the gap cause, the fallback cause and `FallbackCause`, same order, parity holds — fails at `939578b6` | met | test-first | `GapRecordSchemaParityTest.pullRequestEndCausesValidate` (an actual schema validation of a gap document), `newMergePathFallbackCausesValidate` | same run at the plan's base head (`2e0677b`, the spec's "or the head the plan names") | `dec37aec` (D5) |
| `merge_head_moved` in `RetryRule`, the `propertyNames` and the pin — fails at `939578b6` | met | test-first | `RetryCountersTest.closedRuleSet` | same run | `dec37aec` |
| `base_branch` and `main_sha` name the gate entry and the adopt re-stamp | met | test-first | `PlanOverridesSchemaParityTest.serverChannelIsDeclared`, the description pins of D1 | same run | `dec37aec` |
| the `change_type` description no longer says "reconciled…" and its pin pins the new sentence — fails at `88680dd7` | met | test-first | `RemovedSchemaMembersTest.outlineChangeTypeDropsTheRefusal` | same run | `c2c71fec` (D4) |
| the `decision_point` example names `outline.change-type` — fails at `88680dd7` | met | test-first | `RemovedSchemaMembersTest.decisionPointsDropTheClassifyExample` | same run | `c2c71fec` |
| the two `required_check` descriptions say one thing | met | test-first | `RemovedSchemaMembersTest.requiredCheckReadsTheChecksOfThatMoment` | same run | `c2c71fec` |
| the two refusals fail when their guard is removed | met | mutation-after | `OutlineRecordTest.refusesNullMembers` | both `requireNonNull` guards of `OutlineRecord` replaced by coercions, `81be162d62774e8a9e5a77e0eb968b34` | `c2c71fec` (test `7e268816`) |
| the required-member pins hold in both directions | met | none | `OutlineSchemaParityTest.recordMembers`, `deliverableMembers` (codec refusal per removed member vs. the schema's `required`) | — | `7e268816` |
| `verify -Ppre-commit` green, its rewrites reviewed | met | none | `verify -Ppre-commit`: `dec37aec` (`ff2f656b`, rewrote 2 test files → `059760ba`), `2e292ef7` (`4a76edb6`), `3a373119` (`1f34e763`), all green | — | `059760ba`, `3a373119` |
| `verify` green | met | none | `verify` at `059760ba` (`215553f0`), `2e292ef7` (`6585117a`), `0cef3792` (`500e08e0`), `3a373119` (`5d5b4434`), merge head `cbf05079` (`a03329e7`) | — | `cbf05079` |
| no behaviour of another enumeration value changes | met | none | full `verify` green at every head; `package` green at `059760ba`, `2e292ef7`, `3a373119`, `cbf05079` | — | — |

Per-head test runs on pushed heads: `059760ba` (verify + package), `2e292ef7` (verify -Ppre-commit + verify + package),
`0cef3792` (test-compile + package + verify; `verify -Ppre-commit` hit the daemon bound, so its split parts ran),
`3a373119` (verify -Ppre-commit + package + verify), `cbf05079` (verify + package).

**Base-sha evidence, reported as the rule requires.** Three clauses say "fails at `{sha}`". A detached base tree at
`2e0677b` was created through `git-workflow worktree-create --detach`; its answer carried
`executor_in_worktree: absent` ("generation exited 0 but wrote nothing new … copy-from-main is disabled"), which the
lane's rule declares **not evidence**; the tree was removed clean (`status --porcelain` empty) and no base test was run
there. The failing run cited above is the test-first run at the plan's base head, which the spec's own parenthesis
("or the head the plan names") allows. The strong form of the base proof is therefore owed: the clause is graded on the
test-first run only.

## 2. Personas and skills

Per deliverable: D1 `persona-module-tester` with `pm-dev-java:junit-core`, `pm-dev-java:java-core`; D2 and D5
`persona-implementer` with `pm-dev-java:java-core`, `pm-dev-java:javadoc` (D5 also `junit-core`); D3 `persona-documenter`
with `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc`; D4 `persona-implementer` with `java-core`, `javadoc`,
`junit-core`. Self-review and the PR comments were triaged with `persona-code-reviewer`.
**skills added: none, reason: the surface did not drift** — the touched modules are `pm-core` and `pm-workflow`, both
named by the spec. R20's reading was done first: `java-core`, `javadoc`, `junit-core`, `ref-asciidoc`.

## 3. Hypotheses

- "the gap record has no member for the checks and the base commit" — **confirmed**, `gap-record.schema.json:10-25`
  (properties `cause`, `gate`, `policy`, `budget`, …; `additionalProperties: false`) and no `GapRecord` type in
  `pm-core/src/main`. No member was added: the specification names none, which is the plan's verify-first clause; the gap
  carries the checks through `gate` and the evidence through `evidence_uri`, and the description says what the
  specification says the gap lists.
- "`BarrierOutcome` names the passing outcomes alone" — **confirmed**, `InvariantFixtures.java:708-727`: `PASS`,
  `PASS_HAND_BACK`, `outcomeClass()` `SUCCESS` for both, single registration at `:342`, and no failing barrier outcome in
  `pm-workflow/src/test`. No edit (D3(a) and D5(c)'s own condition).
- the verify-first clause (unverifiable in the spec's own reading) — **applied** as above: the refutation would have
  looped back to the orchestrator; it did not occur.

## 4. Findings

Self-review round 1 (one dispatch, closed with nothing open): 13 findings. Fixed: the `queue-row` shorthand (now the
specification's head test, `merged` only for the plan's last recorded push, otherwise `abandoned`); the class Javadoc
count of `RemovedSchemaMembersTest`; the gap test now *validates* documents and its display names match; `core-store.adoc`
no longer contradicts itself and names all three causes; `main_sha` names the four rebases; `PR_CLOSED`'s Javadoc no
longer narrows the cause. Kept with reasons: the `baseline_red` description's "the gap lists the checks and the base
commit" (D2(a) demands that sentence; the record carries them through existing members); the nested required-member
helper (`SchemaParity.requiredByCodec` walks top-level members only).
CodeRabbit (head `0cef3792`): 2 inline findings, both fixed in `3a373119` and their threads replied to and resolved —
(1) the ADR `core-spi/002` clause said coordinates are "not accepted" where the validator simply has no rule; (2)
`core-store.adoc` and `PlanOverrides`' Javadoc claimed the server's base writes in the present tense where no code
performs them — both now marked as the specification's contract, "no code performs these writes yet".
Sonar: 4 open issues on `2e292ef7` (S5778 `OutlineRecordTest:288`, S6213 ×3 `OutlineSchemaParityTest:121/137/156`), all
code smells in the new test code, fixed in `0cef3792` (fixture hoisted out of the `assertThrows` lambdas; the restricted
identifier `record` renamed) — 0 open from `0cef3792` on.

## 5. Reviewers

- **coderabbit** (required, `quota_limited`, `review_complete_after_handling`): first trigger refused on quota at
  12:48:26 ("next included review available in 24 minutes"); re-triggered once after the 90-minute wait at 15:12:18 →
  "Review triggered"; the review landed at 15:20 on `0cef3792` with the marker `kind=reviewed`,
  `sourceCommitId=coveredCommitId=0cef3792` and 2 actionable findings. Both handled in `3a373119`; no re-trigger was
  posted for the later heads (`3a373119`, `cbf05079`) because the reviewer is `review_complete_after_handling` and its
  review is the review at any head. Its check-run on `cbf05079` reports SUCCESS.
- **sourcery** (optional): refused on its 7-day budget at 12:48:40 ("another review in 1 day and 1 hour"); not gating.
- Standing review authorization: not invoked; `review-gate` reported `merge_allowed: true` with the required reviewer
  present.

## 6. Operator questions

none asked. No free-text operator messages were received after the start. The run was given by the invocation only.

## 7. Rule check

`guard: none on this harness (unenforced)` — opencode has no pre-tool-use hook for this repository, so nothing was
enforced and nothing is claimed beyond the run's own record. The spec read: `spec_source: ledger_worktree`, and no
`spec_differ` marker was returned (the main checkout's copy agrees). `executor-skew`: `match` (executor `0.1.2183`, lane
`0.1.2183`).
Rules bent, named: (a) **D4(a)'s "in the same commit"** — the pin in `RemovedSchemaMembersTest` was changed in the
tests-first commit `7e268816` and the description in `c2c71fec`; the pin asserts an absence, so no green state breaks
between them, and the tests-first order is R10's. (b) **the base-sha recipe** — blocked by the detached tree's absent
executor (section 1). (c) `verify -Ppre-commit` was not re-run at the merge head `cbf05079`: its inputs are the
merge of two trees that each passed it (`3a373119` for ours, main for the upstream), and `verify` + `package` ran there.
No shell file operation, no direct `gh`/`glab`, no inline Python, no `git grep`, no temp file outside `.plan/temp/` were
used by me; the sub-agent was instructed with the same rules and reported reading only. Restarts/killed sub-agents:
none. Re-dispatches: the self-review was dispatched once.

## 8. Build server

Setup preflight `ready` (`registered: true`, version 1). Every build was routed (`mechanism=daemon_longpoll`,
`resolved=routed`), 16 in total. Fallbacks and retries, one entry each: **module-tests at `059760ba` degraded to the
daemon's bound** (`timeout`, `timeout_used_seconds: 1087`, `timeout_source: learned`) and was re-submitted once with
`--timeout 1246` → green; **`verify -Ppre-commit` at `0cef3792` hit the explicit bound (1246 s)** and the gate
continued with the split form (test-compile, module-tests, verify — all green); **module-tests at `cbf05079` failed once
on the pre-existing flake `CoverageParseResultTest.namesTheFormatAndReason`** ("a refusal must carry a reason", the
`Generators.nonEmptyStrings()` blank draw, untouched by this plan; green in the `verify` run at the same head minutes
earlier) and passed on the re-run. Queue waits up to 1969 s on a busy daemon. No `killed` job. `runtime_stamp_reason`:
none returned. `plugin_version` is written from the one measurement this harness offered — the bundle version
`executor-skew` read from the install stamp (`0.1.2183`) — because the `runtime-info` seam carries no `bundle_version`
on opencode; `total_tokens` stays `unknown` because a plan-less run has no metrics record to read (`metrics capture`
writes one, it does not measure one), and `inbox landing-check` reports exactly that one key as missing, recorded here
rather than guessed.

## 9. Residue

- `pm-core`'s `CoverageParseResultTest.namesTheFormatAndReason` is flaky by construction: `Generators.nonEmptyStrings()`
  can draw a whitespace-only string that the record refuses. Not this plan's file; worth a staged follow-up.
- The strong base-sha evidence for the "fails at `{sha}`" clauses is owed (the detached tree had no executor).
- `R19` surface delta: `pm-core/src/test/java/de/planmarshall/core/store/PlanOverridesSchemaParityTest.java` is an
  existing test class the spec's Expected Surface does not name (D5's channel pin); everything else named in the spec
  was touched as declared, and `InvariantFixtures`, `queue-row` (before the fix) and `OutlineStore`-adjacent classes were
  read only.
