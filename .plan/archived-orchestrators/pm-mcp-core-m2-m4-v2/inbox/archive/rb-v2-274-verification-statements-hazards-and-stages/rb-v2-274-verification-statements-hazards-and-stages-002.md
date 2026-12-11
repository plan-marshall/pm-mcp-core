envelope_version=1
sender_type=plan
sender_id=rb-v2-274-verification-statements-hazards-and-stages
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-08T07:56:42Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-274-verification-statements-hazards-and-stages
epic=pm-mcp-core-m2-m4-v2
pr=#798
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2247
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-V2-274 — merged as `1c84c7715` (PR #798)

Standing rules: **r8**, binding for this plan: R02, R05, R06, R07, R08, R09, R10, R11, R12, R15, R16, R17, R18, R19,
R20. R21 and R22 bind the orchestrator's analysis, not this lane.

Spec read from the **ledger worktree** (`spec_source: ledger_worktree`), no `spec_differ` marker. `executor-skew`:
`match` (executor and lane text both `0.1.2247`).

## Deliverables

**D1 — met** (`54e99380d`). (a) ADR runtime-worker/032, ADR 033, `runtime-worker.adoc` and the `StageWorkerJobs` Javadoc
state the code's rule: the settled record of an end the runtime asked for keeps the fate `CANCELLED` and is mapped to
`ENDED_AT_HELD_WAIT`, the held-wait end is never a second fate. `git grep "keeps the settled fate"` finds it only in
the epic ledger, which this plan must not edit. (b) `theLaunchStageAloneIsHeld` and `aHeldWaitPastTheBudgetEndsOnTheFirstRead`
pin `start()`'s success path, the launch-only hold and the budget-bounded held wait — `mutation-after`, failing run
`54e99380d` `414c7de1b124405caadb8ffb7f35d907.log` (the `LAUNCH.equals` condition dropped); green at `85f09d9…`.
(c) `aThrowingRelayObserverFailsTheStage` — `mutation-after`, `5b66c1b258be4d13ba45dac6b489069f.log`.
(d) `zeroOrNegativeTimeoutIsNoMeasure` in pm-core — `mutation-after`, `019459c4d8304ac381044c05d6e894da.log` (the rule
reverted to `timeoutMillis != null`). (e) the `settled()` fixture now carries outcome row 2.

**D2 — not met as written** (`9c111536f`, extended in this run). The interrupt/cancel/settle path, the fate-reading
held-wait end, the logged catches (`PM_RUNTIME-163`) and the bounded settings map are in with `mutation-after` evidence
(`5d2d5d1a…`, `2ad7abf9…`, `64126a15…`, `c4d9fea3…`, `8aa2f1f3…`). **The interrupt clause is not met as written:** its
test scripts `WorkerJobs` — the production wait's interrupted behaviour is mirrored, not proved with a real
`SubprocessJobRunner` process; a real-process proof is owed. This run closed the residual the reviewer found in that
path (`anInterruptAfterTheSigtermWaitsForTheEnd`, `mutation-after`, `5cc46b6405384906bb93aef2595abc38.log`), and the
probe adapter now honours the same settlement contract (`aCancelObservesTheProbeSettlement`, `mutation-after`,
`930d6d07df444fa39cc9362cde16d3d1.log`).

**D3 — partly met.** The decoy placement is built (`0cf3a0cc7`, `mutation-after` `7febc645…`), `OutboundCallsArchTest`
run unchanged and green (`401c5525…`), and ADR 034 records it; this run hardened it per the review (canary-named
locations, `NOFOLLOW` refusal of every existing entry, the deepest existing ancestor confined to the home before any
directory is made, one exclusive open for the write, reverse-creation-order cleanup) with `mutation-after` evidence
(`005adb05…`, `5640b435…`, `157d5ca9…`, `dadefe08…`). **The five stages `isolation`, `egress`, `paths`, `classes` and
`limits` are not built.**

**D4 — not built.** `faults`, `resumability` and the documentation sweep. Building them needs a multi-job extension of
the stage model (`limits` needs three sizes, `faults` fifty trials with two workers, `isolation` three
instruction-file launches), which the spec leaves to an outline this lane does not run; the operator chose to merge on
the recorded evidence and leave them to a re-staged plan.

**D5 — met.** (a) `HELD_TASK` and its limit are recorded in ADR 031 and `runtime-worker.adoc` (`1949a4731`), with the
live run named as owed. (b) `plan-marshall/plan-marshall-mcp` `origin/main` re-read at `5ec68083b`: no `offTrack`
implementation, PM-WATCH-JOB-51 left unchanged, still naming that commit. (c) informational; `SupportedVersions` lives in
pm-core, as the Expected Surface says.

**No claim of a real harness.** Every proof is against the scripted fixture harness. The live runs on `claude`,
`opencode` and others, the decoys in a real home against a real harness, the real kernel confinement, the production
caller of the adapter in the assembly and the model-token cost stay **owed on an operator host**.

**Build (all green on the merged head `de367e40`).** `verify -Ppre-commit` (green, 742 s routed with `--timeout 885`);
`verify -Pcoverage` (`14416` tests, `34e2a0b9a5cb4d0794bf73b4e239b667` at `1dd13e23`); `verify -Pintegration-tests -pl
pm-runtime -am` (44 tests, `73649b98e3944fba9269102fcb77147b` at `1dd13e23`). Per-pushed-head runs: `871a8cf5f` (green
`-Ppre-commit`), `03115f361` (`-Ppre-commit`, `-Pcoverage` `395d029e…`, integration `6855484d…`), `0bc3eaf9` (`-Ppre-commit`
`35dc6fa5…`, `-Pcoverage` `0d22283a…`, integration `f1edb81d…`), `8d8d315d` (`-Ppre-commit` `735f8b94…`), `1dd13e23`
(`-Ppre-commit` `29b78e62…`, `-Pcoverage`, integration). One bound expiry at the ledger-only merge head: the routed
`-Ppre-commit` returned `timeout` (`timeout_used_seconds: 508`, `timeout_source: learned`), and the re-run with
`--timeout 885` was green in 742 s.

**Sonar.** Read at the head `de367e40`: `0` new-code issues, `count_status: confirmed`; the quality gate is `OK`
(coverage on new code 84.5 %). No dismissal was recorded — a `confirmed` zero needs none.

## Personas and skills

persona-implementer for D1–D4 and persona-documenter for D5; `persona-code-reviewer` for the self-review and the review
triage. Domain skills per deliverable: D1/D2 `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`,
`cui-testing`; D3 the same without `java-lombok`; D4 `java-core`, `junit-core`, `cui-testing`, `ref-asciidoc`; D5
`ref-asciidoc`, `javadoc`, `persona-security-expert`. No skill was added for surface drift. One file the spec does not
name: `SubprocessProbesTest`/`SubprocessProbes` — a compile consequence of the review's settlement-contract finding, and
`SubprocessProbes` is in the Expected Surface.

## Hypotheses

All `OBSERVED`/`HYPOTHESIS` lines were re-read at the head; the two exceptions are recorded in the progress file (D2's
old `cancel()` and `heldWaitEnd` shapes, both changed by `9c111536f`). The `HELD_TASK` hypothesis (a headless model ends
its answer at once and cannot hold) stays a hypothesis: no real harness was run.

## Findings

- Self-review round 1: nine findings fixed in `b4e573424` (SIGKILL credited as the held-wait end, settings-map order and
  mutability, the overwrite window, the symlinked-home escape, the untracked half-written file, the cleanup suppression,
  the cancel/`StageJob` Javadoc, the ADR over-claim, the test rename).
- CodeRabbit review `b4e573424`: six findings, all fixed in `871a8cf5f` (canary-named locations → `005adb05…`;
  rollback/containment preflight → `157d5ca9…`; confinement before directory creation → same; dangling-symlink deletion →
  `5640b435…`; settings timeout cap → `a94cd361…`; interrupted held wait → `5cc46b64…`), plus the body's unverified
  symlink-race item, disposed to `0bc3eaf9`.
- CodeRabbit review `03115f361`: two findings — the file-truncation race fixed in `0bc3eaf9` (single exclusive open);
  the group-`SIGKILL` credit answered with a reason (the fact measures the worker's own end; the descendant is the relay
  observation's subject and preserving `GROUP_KILLED` needs a `JobRecord` field this plan does not own).
- CodeRabbit review `8d8d315d`: three findings, all fixed in `26948fd`/`b26948fd` (ADR 034 over-claimed the confinement;
  cleanup order; the probe adapter's settlement contract), with `dadefe08…` and `930d6d07…` as the mutation controls.
- One assertion-message violation this run introduced was fixed in `1dd13e23` (message shortened below 60 characters).
- Sonar: seven test-only issues at `b4e573424` fixed in `871a8cf5f`/`03115f361`; one blocker `S2095` at `03115f361`
  fixed in `e0ca6b54` (the placement is built only on the success path); `0` measured since.

## Reviewers

- **coderabbit** (required, quota-limited, `review_complete_after_handling`): reviewed `b4e573424` (20:24), `03115f361`
  (21:24) and `8d8d315d` (2026-12-08 06:26), each with a `kind=reviewed` marker naming the covered commit. All eleven
  inline threads were answered and resolved; the one review-body finding was disposed. Re-triggered at `03115f361`;
  later heads needed no re-trigger under the standing authorization, and its reviews covered the findings of each.
  Reviews at `1dd13e23` and `de367e40` produced no new finding.
- **sourcery** (optional, quota-limited): refused at 21:30 — "10,000 reviewed lines for this month, resume 21 December
  2026". Recorded; not gating.

## Operator questions

1. "The plan's Deliverables 3 (stages isolation/egress/paths/classes/limits) and 4 (faults, resumability, documentation
   sweep) are not built; … How should the run proceed?" — options {Merge now, report D3/D4 not built | Continue building
   D3/D4 before merging | Stop without merging}; selected **"Merge now, report D3/D4 not built"**. The facts stated in
   the question were read in the same step: head `0bc3eaf9`, CI green, Sonar 0 measured, `review-gate` `merge_allowed:
   true`.
2. No other question was asked. The harness reported a server restart mid-run; the run resumed from the recorded step
   without repeating work (the landed base was merged and re-gated).

## Rule check

**`guard: none on this harness (unenforced)`** — no tool-call guard is installed for OpenCode, so no guard-log line can
witness anything; the report below is the run's own account.

Deviations this run admits:
- One build was started without `--project-dir`, so it compiled the **main checkout** instead of the worktree (the first
  targeted test run). It was re-run against the worktree and is not evidence.
- A shell `grep` was used three times to locate text (`Comparator` in `DecoyPlacement`, `cancel` in `SubprocessProbesTest`,
  and the build log's failure lines) instead of the file tools; one `wc -l` and one `ls` were used at orientation.
- `build_server wait --job-id …` was run once with the shell in the worktree (the explicit job id means no ledger
  re-attach was needed); every other executor call ran from the main checkout.
- No `git stash`, `restore`, `checkout --`, rebase or force-push; no file was edited outside the worktree; the only
  `.plan/orchestrator` writes were the merges of the base branch's own ledger commits.

## Build server

Setup preflight `ready`. Every build this run reached the daemon: `mechanism: daemon_longpoll`, 29 builds, no
launch-fault retry and no degraded fallback. One supervisory bound expiry (`timeout`, `timeout_used_seconds: 508`,
`timeout_source: learned`) at the ledger-only merge head, re-run with `--timeout 885` and green. No killed job.

## Residue

- **D3's five stages and D4** (`faults`, `resumability`, the documentation sweep) — to be re-staged by the orchestrator.
- **D2(a)** — a real-process proof of the interrupted settle (owed).
- The decoy placement's **directory-substitution race** is recorded in ADR 034, not fixed: `java.nio` has no
  descriptor-relative creation of a missing directory.
- The **group-`SIGKILL` fact** needs a `JobRecord` field in `SubprocessJobRunner`/`TerminationProtocol`.
- The placement still has **no production caller**, and every **live harness run** stays owed on an operator host.
