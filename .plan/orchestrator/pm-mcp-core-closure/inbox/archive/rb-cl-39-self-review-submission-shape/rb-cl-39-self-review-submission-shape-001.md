envelope_version=1
sender_type=plan
sender_id=rb-cl-39-self-review-submission-shape
epic=pm-mcp-core-closure
kind=landing
created=2026-12-12T21:10:43Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-39-self-review-submission-shape
epic=pm-mcp-core-closure
pr=#879
merge_state=merged
cleanup_owed=false
deliverables_total=1
deliverables_done=1
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

## Deliverables

One deliverable, one commit per concern. Commit `38e6c2b3c` (red tests), `ceb061d74` (the new submission),
`c37fdb83c` (statements), `6f290fb7e` (self-review round 1), `db7c47351` (Sonar S1612), `116836780` (merge of
`origin/main`, ledger-only). The PR body's Test evidence is the record that survives the squash merge.

- **Re-read first at the head of `main`** — met, order `none`. Re-read at `origin/main` `7f966590a`; the two files are
  unchanged since `820d9a5c`; the highest `core-spi` ADR on the head is `021`, so the new ADR is `022`. No merge since
  the drafting read had settled any of this plan's work.
- **D1, the submission's rows and the round outcome** — met, order `test-first`. Test `SelfReviewSubmissionTest`
  (31 cases). The failing run is commit `38e6c2b3c` at base `820d9a5c`, output
  `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-12-153057.log`: a test-source compilation failure
  because the base type has no `CriterionItem`, `CriterionResult`, `UnclaimedItem`, `ConflictItem` or `RoundOutcome` —
  the absence the spec's own parenthetical predicts. The row-level evidence is therefore **met by form** (no row's
  assertion was observed failing); it passes at `6f290fb7e`
  (`.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-12-155631.log`, 31 tests) and the final head
  `116836780` carries the same cases in its 7178-test gate. No `ItemKind`, old `Verdict`, per-kind `Round`/`Status` or
  their assertions remain; the outcome is derived from the new shape; unclaimed items carry a severity; the index row
  of `self-review-submission-shape` reads `done` without a link and `doc/plans/self-review-submission-shape.adoc` is
  deleted.
- **No claim that outruns the evidence** — met by form. A conflict naming an own call is refused as unknown until the
  given set of decision-log record ids names it (tested both ways); the filing of the items as findings through
  `PLAN-CL-51`'s seam is reported as owed, not built, in the watch item, ADR 022 and the PR body.
- **Build** — met. At the final head `116836780`: `verify -Ppre-commit -pl pm-core -am`
  (`maven-2026-12-12-175047.log`, 7178 tests), `verify -Pcoverage -pl pm-core -am`
  (`maven-2026-12-12-205749.log`, 7178 tests) and `verify -Pintegration-tests -pl pm-core -am`
  (`maven-2026-12-12-205917.log`, 21 tests), all green. The merge of `origin/main` into the branch was ledger-only.
- **Sonar** — met. The read at `116836780` is `0` confirmed (issues and security hotspots); the quality gate is `OK`
  (98.1% new coverage, 0.0% duplication).

Per-head test runs: `6f290fb7e` 31 targeted tests (`maven-2026-12-12-155631.log`), 7178 pre-commit/coverage tests;
`db7c47351` 31 targeted and 7178 tests; `116836780` 7178 pre-commit/coverage tests and 21 integration tests. CI ran the
full build and integration tests green on every pushed head.

## Personas and skills

- Persona applied: `plan-marshall-persona-implementer` as a standard for the production code and tests; the
  documentation was written under the deliverable's declared persona with `pm-documents:ref-asciidoc`.
- Skills named by the deliverable: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`,
  `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`; each
  `SKILL.md` was read before the work and the relevant standards were read as used.
- Skills added for surface drift: none. The plan touched only the expected surface (the type and its test); the
  expected `ValidationFixtures` edit was not needed and the fixture hub was left as it was.

## Hypotheses

No `HYPOTHESIS` line in the spec. The `OBSERVED` claims were confirmed by reading:

- `SelfReviewSubmission` was `record SelfReviewSubmission(List<ItemResult> results)` at `:37`, with `ItemKind` `:40`,
  `Verdict` `:52`, `Round.status()` `:122` and `validate(submission,intentRecord)` `:207`, and no `unclaimed` or
  `conflicts` member — confirmed at `820d9a5c` before the change.
- The specification table has the three parameters at
  `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc:265-273`; `PM-WATCH-PHASE-112` is at
  `doc/implementation-watch/phase-workflows.adoc:1626` — confirmed.
- No caller outside the test and the documents; no plan-own-call record at `820d9a5c` — confirmed.

The `SETTLED` decisions were applied: a round outcome derived from the new shape (`E-7`), unclaimed items carrying a
severity, and an own call named by its decision-log record id with the ids as an input value (`E-8`).

## Findings

- Self-review round 1 (sub-agent): 6 open items, all fixed in `6f290fb7e` — the developer guide no longer claims the
  specification table fixes `unclaimed.severity` (attributed to `E-7`); the watch item's covered members are narrowed
  and the filing is stated owed; the tautological severity assertion was removed; the reseed-guard test was restored
  (plus a no-constraints row); `RoundOutcome.clean()` is asserted both ways; `outcome()` is private; the constructor
  Javadoc and the criterion Javadoc were corrected; `TWO_READINGS` is used; the four unexercised refusals and the wire
  names are tested; the README's Depends-on cell was restored (the "outside the window" sentence was refuted as
  index boilerplate kept by sibling done rows).
- Self-review round 2: all round-1 items resolved; N1 (stale PR-body draft) fixed by rewriting the body; N2 (gate
  logs/integration currency) confirmed (`maven-2026-12-12-160044.log`).
- Self-review round 3: `OPEN` empty — `self-review: clear`.
- Sonar: `java:S1612` at `SelfReviewSubmission.java:288` (MINOR) fixed in `db7c47351` by replacing the
  `criterion -> criterion.id()` lambda with `IntentRecord.Criterion::id`; the read after the push is `0`.
- PR comments: none actionable. CodeRabbit reported "No actionable comments were generated"; Sourcery refused on
  quota (optional); no review threads.

## Reviewers

- **coderabbit** (required): triggered `@coderabbitai review` at 16:07 on `6f290fb7e`; refused on quota at
  16:08:05Z. Re-triggered after the 90-minute floor at 17:38:18Z; reviewed at 17:47:07Z with the summary marker
  `kind=reviewed`, `coveredCommitId=db7c47351`, "No actionable comments", Merge Risk Minimal. After the base merge it
  carried the files forward (`kind=unchanged_files_carry_forward` at `116836780`), which the `review-gate` did not
  credit, so the escalated `@coderabbitai full review` was posted; it refused once more on quota, then a full review at
  20:50 on `116836780` produced the `kind=reviewed` marker. The final `review-gate` read: `merge_allowed: true`,
  `all_handled`, 0 unresolved threads, 0 body findings. It reviewed the merge head `116836780`.
- **sourcery** (optional): refused on quota (10,000 reviewed lines used; resumes 2026-12-21). Not gating.

## Operator questions

None asked. The initial invocation carried the operator's decision to run the plan.

## Rule check

- Guard: none on this harness (unenforced). The check below is the run's own report.
- Shell file operations: `git status`, `git fetch`, `git cat-file`, `git rev-parse`, `git merge-base`, `git log` and
  `date` (read-class); `cp` twice (the committed test into the base tree, then the original restored from the main
  checkout); `rm` twice (the base tree's owner marker and the deleted package file); `git worktree remove`, the branch
  prune and the switch-and-pull through their verbs. No `cat`, `ls`, `grep`, `find`, `head` or `sed` was used to read a
  file; the `.plan/temp/` rule was kept (the progress and landing files, the CI body slots).
- Executor: every script ran through `python3 .plan/execute-script.py …`; every build through
  `plan-marshall:build-maven:maven`; every CI action through `plan-marshall:tools-integration-ci:ci`.
- Sub-agents: three self-review dispatches (rounds 1-3, `general` with `persona-code-reviewer`), all completed; no
  restart, no killed agent, no re-dispatch beyond the review rounds.
- Spec read: `spec_source=ledger_worktree`; no `spec_differ` marker.
- Executor skew: `match` (executor 0.1.2266, lane 0.1.2266).
- Builds: 17 in total, every one `in_process_fallback`; one failed build (the assertion-message scanner on the first
  pre-commit run, fixed by shortening one message); one expected base-run failure (the red evidence). No launch-fault
  retries, no killed jobs.
- The self-review added tests after the fix; no pre-existing assertion is left removed (the reseed guard was restored).
- `git diff --check`-class hygiene: the pre-commit gate's rewrite and javadoc steps were green; the rewrites were
  reviewed and committed.

## Build server

- Setup preflight: `down` (`unreachable`, registered). Every build used the default routing and fell back
  `in_process_fallback` (`unreachable`); `daemon_longpoll` 0, `in_process_fallback` 17. No build was submitted to the
  daemon, no launch fault, no killed job.
- `runtime_stamp_reason`: none; `plugin_version` is `unknown` (the resolve result carries no stamp for it).

## Residue

- The specification table (`05-finalize-review-metrics-descriptor.adoc:269-271`) fixes `file` and the effect of an
  unclaimed behaviour; the plan's settlement `E-7` makes the severity a required member of every item. The
  specification is a read-only surface for this plan, so the text still omits that member; the developer guide, the
  watch item and the PR body attribute it to `E-7`.
- Two defensive null guards in `hasFinding()`/`hasNotVerified()` are unreachable after validation (4 of 95 branches
  missed; the coverage gate is green). Surplus, not a defect.
- A `met`/`unmet` criterion carrying a `two_readings` reason is accepted (the type documents that such a criterion is
  never `met`/`unmet` but does not refuse it); the specification's refusal list does not name it.
- The PR body's build lines cite the implementation head `6f290fb7e`; the final head `116836780`'s gates are recorded
  here (`maven-2026-12-12-175047`, `-205749`, `-205917`).
- The asciidoc validator reports the repository-wide missing-header policy (`:toc:`, `:sectnums:`, …) on every touched
  file; the new ADR matches the existing ADR style and its links verify clean (3/3).
- No base worktree remains; the plan worktree was removed after a clean status; the branch was pruned; `main` is at
  the merge commit. `cleanup_owed=false`.
