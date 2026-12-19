envelope_version=1
sender_type=plan
sender_id=rb-pv-11-ci-queue-state-and-refusal-corrections
epic=pm-mcp-core-providers
kind=landing
created=2026-12-13T10:29:29Z

```landing-facts
schema=landing-facts/1
plan_id=rb-pv-11-ci-queue-state-and-refusal-corrections
epic=pm-mcp-core-providers
pr=#887
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced).

Standing rules: s2, R02, R04, R05, R06, R07, R08, R10, R11, R18, R19, R20 (read in full before any work; the revision and ids are repeated here as the First Instruction asks).

## Deliverables

**D1 — the queue state of a pull request that is no longer open** — met. GitHub takes the state (an entry still listed is `QUEUED`; no entry and not `OPEN` is `NOT_QUEUED` whatever the rules say; `OPEN` keeps its answers) and GitLab does the same on the merge-request side (a found car is `QUEUED` before completeness; no car and not open is `NOT_QUEUED`). Tests: `GitHubCiProviderTest.readsEveryStateEntryAndRuleAnswer`, GitLab's `readsEveryStateSettingAndTrain`/`cutTrainWithCarIsQueued`, both `walksTheSharedObservationTable`. Order `mutation-after`: failing at `bcccd6de` — GitHub 4 of 12 cells (`GitHubCiProviderTest:1468`, log `maven-2026-12-12-182004.log`), GitLab 5 of 15 cells and the capped-page car (`GitLabCiProviderTest:1594`, `:1565`, log `maven-2026-12-12-185648.log`). Commits `b02abe78`, `4ae1afc4`; ADR `provider-ci/018`. Qualification: the matrix cells that pin the *retained* answers pass at `bcccd6de` by design; "each fails" holds for every assertion the correction changed. Verify-first (a): the Merge Outcome Mapping does read the queue state of a closed pull request — the `open` or `closed`, `ejected` row, whose needed value is `ejected` — and no row reads it for a merged one; `UNOBSERVABLE` is that mapping's failed-read row, which held a plan unarchived.

**D2 — GitLab's `behind` answers only what the status proves** — met. `need_rebase` → `true`, `mergeable` → `false`, every other status and an absent member → `null`, from one catalogue that also carries each status's refusal answer. Tests: `GitLabCiProviderTest.mapsBehindThreeValued` (26 statuses), `walksTheCatalogueThroughTheAdapter` (derived from the catalogue), `GitLabMergeStatusTest` (documented answers, coverage and duplication). Order `mutation-after`: failing at `bcccd6de`, 21 parameterized cases (`GitLabCiProviderTest:1503`, log `maven-2026-12-12-182110.log`); the catalogue test cannot exist there. Commit `66bbe496`; ADR `provider-ci/014` amended with the table and the assumption (the documentation lists the values and no order; `FALSE` for `mergeable` rests on its documented definition, and the spec's fallback — drop `FALSE` everywhere — is recorded as a considered alternative).

**D3 — two refusal rows say what the forge means** — met. GitHub's failing-check row is `405` / `" is failing` → `CHECKS_FAILED`, placed before the pending row; GitLab's disabled train is `QUEUE_REQUIRED` on the merge call and `BLOCKED` on the merge-train add through a post-mapping at that call. Tests: `MergeRefusalTest.everyMemberHasARow`/`failingCheckRowPrecedesThePendingRow`/`checkNamedIsFailingStaysPending`, `GitHubCiProviderTest.failingRequiredCheckIsFailed`/`pendingRequiredCheckIsPending`, `GitLabCiProviderTest.mergeDisabledTrainIsQueueRequired`/`enqueueNotMergeable`, both `walksRefusalTable`. Order `mutation-after`: failing at `bcccd6de` (`MergeRefusalTest:77`, `GitHubCiProviderTest:1845`, `GitLabCiProviderTest:807`; logs `-182056` and `-182110`). Commit `5c805201` plus the review fix in `dc1564e8`; ADR `provider-ci/019`, ADR 017's table and accepted-loop paragraph amended.

**D4 — the evidence statements say what the evidence is** — met. Only GitLab's `400` disabled-merge-train row is a recorded response (`GitLabClientTest`); every other row and the GraphQL head-moved texts are listed as assumptions in ADR 017, so ADRs 016 and 017 agree; the blank expected head has a test per forge and per call; `MergeRefusal.Row` carries `@Builder`. Order `mutation-after` (the spec's own substitute: both guards exist at base, so the matched control removed the refusal in the working tree — `maven-2026-12-12-182205.log` and `-182221.log`, two failures each). Commit `005c95ef`.

**No claim that outruns the evidence** — met: the assumption list and the recorded row are named in ADR 017, in the PR body and here.

**Build** — `verify -Ppre-commit` green on every pushed head (last: 428 tests, `maven-2026-12-13-095532.log` on the pre-merge head `0cb99909`); its one rewrite committed (`54a40d7c`). `verify -Pcoverage` green **without any test excluded** (8056 tests, `maven-2026-12-13-090543.log`) — the merged `origin/main` fixed the three environment-dependent classes an earlier run had to leave out. Per-module test runs at every pushed head: `182004`, `185648`, `190923`, `095532`.

**Sonar** — read at the merge head `0cb99909`: 0 confirmed open issues, 0 hotspots, quality gate OK (94.0% new-code coverage). Two findings introduced during the run (S2637, S5785) were fixed in `7f2c3d00`/`4cadf179` and re-read as zero.

## Personas and skills

`persona-implementer` for all four deliverables (the spec's `Persona:` line); `persona-module-tester` applied to the test work of D1–D4; `persona-code-reviewer` for both self-review rounds and for triaging the three PR findings. Domain skills per deliverable as the spec names them: D1–D3 `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http`, `cui-http-testing`; D4 adds `ref-asciidoc` in place of the HTTP pair. No skill was added for surface drift: the two files outside the Expected Surface are test-side (the shared `PullRequestObservationRows` row and `GitLabMergeStatusTest`) and needed no domain skill the plan did not already load.

## Hypotheses

1. "No row of the Merge Outcome Mapping reads the queue state of a MERGED or CLOSED pull request" — **refuted in part**: the `open` or `closed`, `ejected` row (`02-workflow-state-store.adoc:88-90`) reads it for a CLOSED pull request and needs `ejected`; no row reads it for a merged one. The correction is therefore both the forges' consistency and the value the mapping's closed rows need.
2. "GitHub words a failing required status check differently from a pending one" — **confirmed**: GitHub's troubleshooting page states `Required status check "<name>" is failing` for a failing check against `is expected` for a pending one. The failing row is an assumption on the merge endpoint (no recorded response there); the pending rows are unchanged.
3. "GitLab's documentation orders the rebase evaluation before at least `mergeable`" — **not confirmed as an order**: the documentation lists the values and publishes no order of evaluation. `mergeable` ("the branch can merge cleanly into the target branch") is read as past the rebase requirement and recorded as an assumption; the spec's fallback is recorded as the alternative not taken.

## Findings

Self-review round 1 — 16 findings, majors fixed (GitLab taking the state for a non-open request; ADR 014's false GitHub bullet; the D2 fallback recorded; the build exclusions proven at the base tree), minors either fixed or kept with a reason (the `merge_queue_required` read is an observation member, so it is not avoidable; the catalogue test's guard and the package-private accessor are the smallest shape that keeps one vocabulary). Round 2 — no blocker; its two findings (three stale "never `NOT_QUEUED`" statements; the `locked`-as-closed premise) fixed in `23009055`.

PR findings (CodeRabbit, three inline, all Minor, all handled):
- `finding: coderabbit inline 1 — dc1564e8` (ADR 014's evaluation-order claim: no mechanism detects an order; corrected in the ADR and its alternative bullet)
- `finding: coderabbit inline 2 — dc1564e8` (the failing-check fragment now carries the check name's closing quote; `checkNamedIsFailingStaysPending` pins the adversarial case)
- `finding: coderabbit inline 3 — dc1564e8` (a catalogue-derived parity walk added; the independent `CsvSource` and `GitLabMergeStatusTest` kept so the adapter test is not a tautology)
All three threads replied with `dc1564e8` and resolved.

CI findings: `quarkus-alignment` failed once on a Maven Central `429` (an unresolvable check, not a code failure); re-run, green. Sonar found S2637 and S5785 in the new code; fixed and re-read as zero.

## Reviewers

| Reviewer | Outcome | Head | History |
|---|---|---|---|
| `coderabbit` (required, quota-limited, review-complete-after-handling) | reviewed | `228ca1d8` | three quota refusals on #882 (19:15Z, 20:56Z) with the policy's 90-minute waits and one escalated trigger; #882 closed unmerged and #887 opened per the operator's instruction and §6.7 step 2; reviewed #887 with three minor findings; findings handled in `dc1564e8`; no re-trigger for the later heads, which the marker-bearing summary (`kind=reviewed`, `coveredCommitId=228ca1d8`) covers once its findings are handled |
| `sourcery` (optional) | refused on quota | — | "used all 10,000 reviewed lines; reviews resume on 21 December 2026"; optional, not gating |

Standing authorization: the reviewed head `228ca1d8` and the merge head `0cb99909` differ only by the review fixes and one ledger-only merge; every finding of that review is fixed in a pushed commit, every thread is resolved, and `review-gate` answers `merge_allowed: true` (`all_handled`, 0 unresolved threads, 0 body findings) on the merge head.

## Operator questions

None asked with the question tool in this run. Free-text instructions: "recreate pr and check coderabbit again. handle all findings and finalize" (2026-12-13) — acted on as the quota policy's step 2 plus the closing merge; the operator's decision to start the plan is the permission the lane's Git rule names.

## Rule check

`guard: none on this harness (unenforced)`, so no guard log exists to read; this section counts the run's own actions. Every script went through the executor, every build through the resolved build commands (all `in_process_fallback`, the build server being disabled), every CI action through `ci`. Repository files were edited only inside the worktree; `.plan/` writes were the progress file, the landing, the `ci` body slots and one base-tree owner marker (deleted). One rule-adjacent deviation is recorded: the first three builds were pointed at the main checkout instead of the worktree (a missing `--project-dir`); they were voided and re-run against the worktree, and no evidence rests on them. One build hit the runner's 300 s floor and was re-run with `--timeout 1500`. One session restart (the quota pause on 2026-12-12) re-read the lane text at 2026-12-13 and resumed at the recorded point. The spec read was the ledger worktree's copy (`spec_source: ledger_worktree`), with no `spec_differ` marker; `executor-skew` answered `match` (0.1.2266) at both session starts.

## Build server

Setup preflight: `disabled` (project not registered with the daemon); every build reported `mechanism: in_process_fallback`, no fallback or launch-fault retry, and no `killed` job.

## Residue

The provenance minors and leads the spec lists are untouched by design. Two files outside the declared Expected Surface are named above as the test-side surface delta. The `plan-marshall-mcp` assembly's wiring is untouched (no operation changed). `PLAN-PV-04` follows on this corrected table and observation.
