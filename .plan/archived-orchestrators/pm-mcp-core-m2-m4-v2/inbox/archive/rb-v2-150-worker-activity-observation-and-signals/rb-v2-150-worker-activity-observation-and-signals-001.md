envelope_version=1
sender_type=plan
sender_id=rb-v2-150-worker-activity-observation-and-signals
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-04T19:28:17Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-150-worker-activity-observation-and-signals
epic=pm-mcp-core-m2-m4-v2
pr=#747
merge_state=open
cleanup_owed=false
deliverables_total=6
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:blocked,merge:blocked
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=unknown
step.sonar-roundtrip.open_issue_rules=unknown
```

## Deliverables

- **D1 — met (mutation-after).** `FileChangeObserver`, `WorkTreeStatus`, `GitWorkTreeStatus`, `Source.RUNTIME`, the
  pump integration; the tests are `FileChangeObserverTest` (dedup, ignored path, no-observation, hostile `.git` with
  fsmonitor and hook canaries, sanitised args and environment including `core.hooksPath=` and `diff.external=`, the
  quoted-path decode, the unreadable-path marker, the long-path skip, the WARN record). Failing run `4e08ca73e`,
  build-server log `266a461de7714c819e56561f34db7fff.log`; passed in the green gate at `bb180772e`.
- **D2 — not fully met.** The removals and the closed-set names are met (`RoleArtifact`, `QueueTaskRecord`, the three
  schemas, the validator, the codec refusal, the `edit_churn` firing fixture and its controls: `OffTrackDetectorTest`,
  `OffTrackScenarioTest`, `EditChurnGuardScenarioTest`). The `failing_again` firing fixture and its matched control are
  **not met**: its data path, the failed-test identities of the change-ledger build rows, belongs to PLAN-V2-192, which
  is still `staged`; the operator chose option (a), land the independent half. Failing runs `0056e7046`
  (`cbe58b1f7a004650a2f79d395c9b9860.log` for the removed signals, `bee49d33add24a39b043181ff79af306.log` for
  `edit_churn` and the runtime write).
- **D3 — met (mutation-after).** `EditChurnGuardScenarioTest`: eight shell writes raise `edit_churn`, a harness line
  dedups, an ignored path and a no-write attempt raise nothing. Failing run `9e8974516`, log
  `8ded9fc439834297bc8dc7b70359f6ae.log`.
- **D4 — met (none).** ADRs `runtime-worker/028`, `core-queue/012`, `core-queue/013`; amendments to
  `runtime-worker/010`, `023`, `026` and `core-profile/017`; `runtime-worker.adoc`, `core-queue.adoc`; the
  `PM-WATCH-DISP-68` re-check (the observation and `edit_churn` guards are now covered; `failing_again` stays open for
  PLAN-V2-192; the compiled threshold has not yet been checked against recorded envelope tasks); `doc/Traceability.adoc`
  PM-WORK-7 (the observer, the three evaluated signals, the two waiting); the package file's `Remaining` list; the one
  specification sentence at `01-profile-schema.adoc:315` (deviation: in this PR, not a PR of its own).
- **D5 — not met as written.** The four behaviours are met and pinned by mutation-after (`WorkerActivityPumpTest`
  `noModelLineCommitsNoPendingChange`, `closingAttemptServedModelsStayReadable`, `aReleaseFailureAfterTheEndAppendsOneEnd`;
  `ServedModelWatchTest.launchModelBounds`; failing run `b6cf5b156`, log
  `77293954c8a64f6cbe9f558482edb93d.log`). The two Done-when clauses that name a base sha are **not evidenced at that
  sha**: the detached `-base` worktree at `bd4926f6` and at `2adcbc2a` each answered `executor_in_worktree: absent`
  (generation wrote nothing new), and both trees were removed clean before any run. D5's "tests first" is recorded as
  `mutation-after`, not test-first.
- **D6 — met (mutation-after).** `MetricsStoreTest.refusedRowWithModels`, `servedModelsShapes[1..4]`,
  `ServedModelsContractTest`, ADR `core-profile/017` tightened, `ServedModels` class with `Optional measured()`,
  `SecretRedactor.isRedactionOf` package-private, the two parameterized tables. Failing run `31f877718`, log
  `95daebee335f41b980a8f20b309d3320.log`.

Gates at `bb180772e`: `verify -Ppre-commit` (its rewrites committed as `e01674450` and `bb180772e`), `verify`,
`verify -Pcoverage`, `verify -Pintegration-tests -pl pm-runtime -am` — all green; 13,748 tests and 44 integration tests.
`OutboundCallsArchTest` is unchanged and green in those runs. Per-head test runs: `4e08ca73e`, `0056e7046`, `9e8974516`,
`b6cf5b156`, `31f877718`, `8aa971087`, `663b33497`, `b1ff13a50`, `bb180772e`.

## Personas and skills

- D1/D2/D5/D6: `persona-implementer`; D3: `persona-module-tester`; D4: `persona-documenter`; every self-review round:
  `persona-code-reviewer`. D1 also as the security standard: `persona-security-expert`.
- Skills named by the spec and read: `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `javadoc`,
  `junit-core`, `pm-dev-java-cui:cui-testing` (D1, D2, D5, D6); D3 the same Java core/junit/cui set; D4
  `pm-documents:ref-asciidoc` and `pm-dev-java:javadoc`. No skill was added for surface drift.
- Standing rules read at r8; the plan names R02, R05–R09, R11–R13, R15–R20.

## Hypotheses

- `FileChangeObserver` is new and no runtime observation exists: **confirmed** (`ActivityRecorder` journals only what
  it is given; `Kind.FILE_CHANGED` was harness-only; the only `ProcessBuilder` under `worker/` was
  `VerifyingBinaryCheck`).
- `failing_again` reaches the runtime as task-record entries: **refuted** at the head — `ActivityEntry.Result` is
  `(bytes, failed)` and the change ledger has no failed-test identities; the data path waits on PLAN-V2-192.

## Findings

- Self-review round 1 (12 findings): F1 unreadable/long paths, F2 unbounded read, F3 quoted paths, F4 attempt-scoped
  `edit_churn`, F5 guide wording, F6 under-asserted invocation and hook canary, F7 dead environment map, F8
  `edit_churn` floor, F9 unasserted WARN, F10 missing runtime-source ADR — all fixed in `8aa971087`. F11 (spec sentence
  in this PR) accepted as a process deviation. F12 (no evidence artifact in the repository) is a false positive: the
  mutation logs are the build server's own, exist at `/home/oliver/.plan-marshall/marshalld/job-logs/`, and were copied
  to `.plan/temp/evidence/` for verification.
- Self-review round 2: F2's read-phase timeout and TOCTOU, F3's quoted rename, F5's ADR wording, N1 `edit_churn`
  re-raising across attempts, N2 duplicated path bound — fixed in `663b33497`.
- Self-review round 3: a new major — the read timeout did not destroy the git process — fixed in `b1ff13a50`; round
  limit reached, so the remaining item (F11) is reported open.
- CI bots: Sourcery refuses the PR because it exceeds its 150,000-character limit (optional, no gate); CodeRabbit is
  rate-limited (required, see Reviewers). No workflow checks were observed on the head in the `checks wait` snapshot.

## Reviewers

- **coderabbit** (required, quota-limited): triggered at 19:19Z on `bb180772e`; **refused**, "review limit reached",
  next included review in 11 minutes. No qualifying review on record; `review-gate` answers
  `required_review_missing`. The 90-minute policy puts the next trigger not before **20:49Z**. The run stops here rather
  than sleeping.
- **sourcery** (optional): triggered at 19:19Z; **refused** the PR size; it does not gate.

## Operator questions

1. "D1 git invocation" — options (a) sanitised git, (b) only where `git_metadata` enforced, (c) directory walk;
   **selected (a)**.
2. "D2 `failing_again` data path blocked on PLAN-V2-192" — options (a) land the independent half, (b) stop until 192
   merges, (c) borrow a different data path; **selected (a)**.

## Rule check

- `guard: none on this harness (unenforced)`.
- `spec_source: ledger_worktree`; no `spec_differ` was reported. `executor-skew: match` (0.1.2235 / 0.1.2235).
- Rule breaks by the run itself (recorded, not hidden): shell file operations were used where the file tools were
  required — `ls`, `cat`, `grep`, `find`, `sed -n`, and one `perl -pi` edit; one inline `python3` here-document counted
  log identifiers; `cp`/`mkdir` copied the evidence logs. No build was run outside the build seam; no `gh`/`glab` was
  invoked; no `git checkout`/`restore`/`rebase`/`force-push` was used. The Git rule's "never stage everything" was kept
  (every commit staged by name). One `git commit --amend` corrected the D5 test in the same commit.
- Base-sha evidence: attempted at `bd4926f6` and `2adcbc2a`; both answers were `executor_in_worktree: absent`, so both
  trees were removed and the clauses are reported not met as written.
- The self-review sub-agent was given section 1's rules verbatim; no edits were made by it.

## Build server

- Setup preflight: `ready`. Builds: 22 `daemon_longpoll`, 0 `in_process_fallback`; no launch-fault retry. One bound
  expiry: `module-tests` at `df279f8d` hit 612 s, recorded, and was re-run with `--timeout 1800` (green). The setup
  preflight's `ready` and each build's `[BUILD-SERVER] resolved build` line are the routing record.
- `runtime_stamp_reason` was not present; `plugin_version` is `unknown` (the resolve result did not supply it).

## Residue

- The PR is open at `#747` on `bb180772e`; it is **not merged**. Blockers: the CodeRabbit quota (next trigger not
  before 2026-12-04T20:49Z) and the Sonar read `undecidable` (`analysis_revision_unavailable` — no analysis on the head
  yet). No Sonar dismissal was selected or transmitted.
- Open from self-review: F11 (the specification sentence is in this PR rather than its own).
- Owed: the `failing_again` data path (PLAN-V2-192) and the compiled-threshold check against recorded envelope tasks
  (`PM-WATCH-DISP-68`); the live observation against a real harness (all proofs are fixture-based).
