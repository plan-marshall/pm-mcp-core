envelope_version=1
sender_type=plan
sender_id=rb-v2-150-worker-activity-observation-and-signals
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-05T09:56:35Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-150-worker-activity-observation-and-signals
epic=pm-mcp-core-m2-m4-v2
pr=#747
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

## Deliverables

- **D1 — met (mutation-after).** The observation behind the port, plus the review-hardened invocation (bounded output/content,
  unreadable/large/symlink digests, repository-location variables removed, configured filter commands neutralised, a git
  that overruns its bound ended). `FileChangeObserverTest` (dedup, ignored path, no-observation, hostile fsmonitor + hook
  canaries, sanitised args/env, C-quoted paths, real eight writes, real clean-filter canary, WARN). Failing run
  `4e08ca73e`, log `266a461de7714c819e56561f34db7fff.log`; the final head's gate is green.
- **D2 — met (mutation-after).** The removals and the closed-set names; `edit_churn`; and `failing_again` from the
  change-ledger build rows once PLAN-V2-192 (#745) merged — the dependency the spec named. `OffTrackDetectorTest`
  (`failingAgain` firing + signature/success/expect-red/digest/unparsed controls, `editChurn` + the four-before-yield
  reset), `OffTrackScenarioTest` (`failing_again` and `edit_churn` scenarios), `QueueTaskRecordCodecRefusalTest`,
  `RoleArtifactValidatorTest`. Failing runs `f7344d225` (log `6a515d76f28d49f295fe2fbb95e02452.log`) and `0056e7046`
  (logs `cbe58b1f7a004650a2f79d395c9b9860.log`, `bee49d33add24a39b043181ff79af306.log`).
- **D3 — met (mutation-after).** `EditChurnGuardScenarioTest` (eight shell writes, harness dedup, ignored path,
  no-write). Failing run `9e8974516`, log `8ded9fc439834297bc8dc7b70359f6ae.log`.
- **D4 — met (none).** ADRs `runtime-worker/028`, `core-queue/012`, `core-queue/013`; amendments to `runtime-worker/010`,
  `023`, `026` and `core-profile/017`; both guides; the `PM-WATCH-DISP-68` re-check; Traceability PM-WORK-7; the package
  `Remaining` list; the specification sentence at `01-profile-schema.adoc:315` (in this PR, not a PR of its own).
- **D5 — not met as written.** The four behaviours are met and pinned by mutation-after
  (`WorkerActivityPumpTest.noModelLineCommitsNoPendingChange`, `closingAttemptServedModelsStayReadable`,
  `aReleaseFailureAfterTheEndAppendsOneEnd`; `ServedModelWatchTest.launchModelBounds`; failing run `b6cf5b156`, log
  `77293954c8a64f6cbe9f558482edb93d.log`). The two clauses that name a base sha (`bd4926f6`, `2adcbc2a`) are **not
  evidenced at that sha**: the detached tree answered `executor_in_worktree: absent` at both and was removed. The order
  is `mutation-after`, not test-first.
- **D6 — met (mutation-after).** `MetricsStoreTest.refusedRowWithModels`, `servedModelsShapes[1..4]`,
  `ServedModelsContractTest`, ADR `core-profile/017` tightened, `ServedModels` class with `Optional measured()`,
  `SecretRedactor.isRedactionOf` package-private, both tables parameterized. Failing run `31f877718`, log
  `95daebee335f41b980a8f20b309d3320.log`.

Merge commit `bd13a7c19069fcbbfdcf7bdd2ef5a0a57212051b`. Final head `a7d691e21`. Gates at `a7d691e21`:
`verify -Ppre-commit`, `verify`, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-runtime -am` — green (13,871
tests; 44 integration tests). The changed `pm-runtime` and `pm-core` files were covered by the pre-commit rewrites
(committed) and the full gate after the last merge.

## Personas and skills

- D1/D2/D5/D6: `persona-implementer`; D3: `persona-module-tester`; D4: `persona-documenter`; every self-review round:
  `persona-code-reviewer`; D1's trust boundary: `persona-security-expert`.
- Skills read: `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`,
  `pm-dev-java-cui:cui-testing`; D4 `pm-documents:ref-asciidoc`. No skill added for surface drift.
- Standing rules read at r8; the plan names R02, R05–R09, R11–R13, R15–R20.

## Hypotheses

- `FileChangeObserver` is new and no runtime observation exists: **confirmed**.
- `failing_again` reaches the runtime as task-record entries: **refuted** at the first head; the change-ledger build
  rows are its data path, and PLAN-V2-192 merged during the run (`#745`, `3a5bfefe`), so the half was implemented.

## Findings

- Self-review rounds 1–3: the observation hardening (bounds, unreadable/quoted/long paths, WARN, runtime-source ADR),
  the git read bound and its process termination, and the `edit_churn`/`failing_again` scoping; all blockers/majors
  fixed; the one open item is the process deviation (the specification sentence is in this PR).
- CodeRabbit round on `0ac4f13b0`: 15 inline threads (two majors: the `edit_churn` stale maximum and the configured
  clean filter; several minors). All replied to and resolved; the fixes are `da1cb76ed` (with the real clean-filter
  canary) and the tests.
- CodeRabbit round on `627fc4266`: 6 threads (filter includes, truncated inventory, lost changes on a failed write,
  failed-status baseline, WARN detail, edits before the first pump) and 1 body finding. The five fixed in `a7d691e21`;
  the pre-pump one answered with a stated reason; the body finding disposed with `a7d691e21`. `review-gate` on the final
  head: 0 unresolved, 1/1 body findings handled, `merge_allowed: true`.
- Merge queue: first entry dequeued on an external `repo1.maven.org` HTTP 429 in `quarkus-alignment`; re-enqueued and
  merged on the second run (`47506072452`, success). Not a code failure.

## Reviewers

- **coderabbit** (required, quota-limited, review_complete_after_handling): first trigger 19:19Z was refused on quota;
  after the 90-minute window it reviewed `0ac4f13b0` (2 majors + minors) and later `627fc4266` (6 threads + 1 body).
  Every finding was handled; the final `review-gate` is `merge_allowed: true` on `a7d691e21`. Its standing review
  authorization was not needed.
- **sourcery** (optional): refused the PR size (>150,000 diff characters); it does not gate.

## Operator questions

1. "D1 git invocation" — (a) sanitised git, (b) only where `git_metadata` enforced, (c) directory walk; **selected (a)**.
2. "D2 `failing_again` blocked on PLAN-V2-192" — (a) land the independent half, (b) stop, (c) borrow a path;
   **selected (a)**; the half was later completed when 192 merged.
3. "Merge with stale Sonar" at `1b9c55291` — (a) re-run until the analysis refreshes, (b) merge on the analysed head's
   read, (c) stop; **selected (b)**. `main` then moved to `8ad978bf` (production code), the head was merged again, and
   the final head `a7d691e21` received a fresh `confirmed 0` read with a green gate, so option (b) was not exercised.

## Rule check

- `guard: none on this harness (unenforced)`.
- `spec_source: ledger_worktree`; no `spec_differ`. `executor-skew: match` (0.1.2235 / 0.1.2235).
- Rule breaks by the run itself: shell file operations (`ls`, `cat`, `grep`, `sed -n`, `cp`, `mkdir`, `perl -pi`) where
  the file tools were required; one inline `python3` here-document; one `git commit --amend` to correct the D5 test in
  its own commit. No build outside the seam; no `gh`/`glab`; no `git checkout`/`restore`/`rebase`/force-push; every
  commit staged by name.
- Base-sha evidence was attempted at `bd4926f6` and `2adcbc2a`; both answered `executor_in_worktree: absent`, removed
  clean, and the clauses are reported not met as written.
- The self-review sub-agent was given section 1's rules verbatim and made no edits.

## Build server

- Setup preflight `ready`; all builds `daemon_longpoll`, no `in_process_fallback`, no launch-fault retry. One bound
  expiry (`module-tests` at `df279f8d`, 612 s) recorded and re-run with `--timeout 1800`. The per-build
  `[BUILD-SERVER] resolved build` lines are the routing record.
- `plugin_version` is `unknown` (the resolve result did not supply it); no `runtime_stamp_reason`.

## Residue

- D5's two base-sha clauses remain not evidenced at the named shas (the lane's detach recipe answered
  `executor_in_worktree: absent`); the behaviours are pinned by mutation-after.
- The specification sentence is in this PR, not a separate pull request (lane constraint).
- Owed: the live observation against a real harness (all proofs are fixture-based) and the compiled-threshold check
  against recorded envelope tasks (`PM-WATCH-DISP-68`).
- Cleanup: worktree removed, branch pruned locally and remotely, `main` switched and pulled to
  `bd13a7c19069fcbbfdcf7bdd2ef5a0a57212051b`.
