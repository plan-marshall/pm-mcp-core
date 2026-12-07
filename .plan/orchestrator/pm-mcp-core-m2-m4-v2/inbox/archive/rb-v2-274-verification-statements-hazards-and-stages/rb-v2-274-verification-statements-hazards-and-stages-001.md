envelope_version=1
sender_type=plan
sender_id=rb-v2-274-verification-statements-hazards-and-stages
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-07T20:12:33Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-274-verification-statements-hazards-and-stages
epic=pm-mcp-core-m2-m4-v2
pr=#798
merge_state=open
cleanup_owed=false
deliverables_total=5
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2247
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:pending,merge:pending
unresolved_review_threads=unknown
review_body_findings_total=unknown
review_body_findings_handled=unknown
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```
guard: none on this harness (unenforced)

# PLAN-V2-274 — stopped before the merge gate, PR #798 open

## Deliverables
- **D1 — met.** Statements corrected in ADR 032/033, `runtime-worker.adoc` and the adapter Javadoc (`54e99380d`); the
  launch-only hold, the budget clamp, the throwing relay observer, the zero/negative timeout are tested with
  `mutation-after` evidence (`414c7de1…`, `5b66c1b2…`, `019459c4…`); the `settled()` fixture now carries row 2.
- **D2 — partly met.** Interrupt/cancel/settle, the fate-reading held-wait end, the logged catches and the bounded map
  are in `9c111536f` with `mutation-after` evidence (`5d2d5d1a…`, `2ad7abf9…`, `64126a15…`, `c4d9fea3…`, `8aa2f1f3…`).
  **The interrupt clause is not met as written:** its test scripts `WorkerJobs` instead of proving the settlement with
  the real `SubprocessJobRunner` and a surviving workspace; a real-process test is owed.
- **D3 — partly met.** The decoy placement, its five tests and ADR 034 are in `0cf3a0cc7` (`mutation-after`,
  `7febc645…`), `OutboundCallsArchTest` run green (`401c5525…`). **The five stage plans (`isolation`, `egress`, `paths`,
  `classes`, `limits`) are not built.**
- **D4 — not built** (`faults`, `resumability`, the documentation sweep).
- **D5 — met.** `HELD_TASK` recorded in ADR 031 and `runtime-worker.adoc` (`1949a4731`); the lock-order verdict re-read
  at `plan-marshall-mcp` `origin/main` `5ec68083b` (no `offTrack`), the watch item left unchanged.

## Personas and skills
persona-implementer for D1–D4, persona-documenter for D5; domain skills `java-core`, `java-lombok`, `java-null-safety`,
`javadoc`, `junit-core`, `cui-testing`, `ref-asciidoc`, and `persona-security-expert` for the decoys' home writes.
`SubprocessProbesTest` is a file the spec did not name (a compile consequence of D2(e)).

## Hypotheses
Every `OBSERVED`/`HYPOTHESIS` line of the spec was re-read at `origin/main` `3dfa9c833` and confirmed, with the two
exceptions recorded in the progress file (D2's old `cancel()` and `heldWaitEnd` shapes).

## Findings
Self-review round 1: nine findings, all fixed in `b4e573424` (SIGKILL credited as the held-wait end, settings-map
iteration order and mutability, the overwrite window, the symlinked-home escape, the untracked half-written file, the
cleanup failure replacing the primary failure, the `cancel()` javadoc, the ADR over-claim, the misleading test name).
Open: the D2(a) gap above.

## Reviewers
`coderabbit` triggered once (comment `7494706495`) on `b4e573424`; no review had returned when the run stopped.
`sourcery` was not triggered.

## Operator questions
1. D5(b) read of the sibling checkout — options read-only / leave it; selected **read-only**.
2. Scope of D3/D4 — options stop here / continue / stop without a PR; selected **continue building**.

## Rule check
guard: none on this harness (unenforced). The run's own shell file operations that broke the Shell rule: several
read-class `grep`/`awk` invocations and one `sed -i` on a worktree file (the `Fate` import rename). No `git checkout`,
`restore`, `stash`, `rebase` or forced push. `.plan/` writes: this progress file, the landing and the two CI body slots
only.

## Build server
Setup preflight `ready`; every build routed (`daemon_longpoll`), no fallback and no retry. The three gates ran green on
`b66a751ff` (`95aea1008…`, `8b37946b…`, `cdeeda25…`).

## Residue
The pull request is open and unmerged: CI, the Sonar read, the `review-gate` read and the merge are not done. D3's five
stages, D4 and the D2(a) real-process test are owed.
