# Landing Analysis: PLAN-V2-217 — The test-conformance residue of the converted pm-runtime and provider tests

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #703 (squash-merged as `d78e883b`, runbook lane, plan `rb-v2-217-test-residue-closeout`)

> Landing record for one shipped plan, written by the `analyze` verb on 2026-12-02 (sixty-third run) after the claims of the inbox message `rb-v2-217-test-residue-closeout-001.md` were checked against git, the pull request and the code. The plan was emitted whole (not split) on the operator's answer of 2026-11-30.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 The pm-runtime tests fail for what they name | met, with two partial cells | `MachineConfigurationStoreTest.java:286` `variantOmitted` (quoted wire names; `git` no longer matches inside `github`), `ProcessTreeTrackerTest.java:314` (`survivorIsKeyedByItsPid`, `unreadableRootStartAtRefresh`), `SupervisionPassTest.java:622`; `WorkerTerminationTest` `aForcedEndRecordsTheCoarseMappingOfItsFate` runs four rows over one computation on a fixed `ProcessEnded` and never reads the `reason`, so "reason mapped to another end reason" is not exercised; `WorkerEndingTest.java:325` counts the revoke indirectly (re-register, then `revoked()` false) |
| D2 The absence contracts drive the mappers; the GitLab tab disjunct is pinned | met for the mappers that drive production code (GitLab `GlabCommands`, GitHub `reviewThreads`, git `JGitOperations`, HTTP `HttpClient.get`), partial for the rest | `ForgeUrlTest.java:178` (the `GITLAB_PULL_REQUEST_TABS` disjunct, cap pinned between 23 and 27, not at 24), `GitHubCiProviderTest.java:562` (`failsAGuardReadThatIsNotJson`). Left as before: `failedGitResultAndLocalOnlyPolicy`, `absentRefMember` (null in, literal out), `RefUpdate.newId` for a deleted ref; the GitHub thread JSON carries no sibling member, so a mapper that reads the wrong member also yields null and passes; the old third assertion on `Response.resetAt()` was dropped with no replacement |
| D3 89 → 68, or each unconverted entry named with its reason | **not met in the count arm; the alternative arm is stated in the PR body (not read by this analysis)** | the baseline `pm-runtime/src/test/resources/hand-written-doubles.txt` holds **69** entries at the merged head (88 at the parent, 19 removed: ten `AuditSink` lambdas, three `ProcessCall`, five `ProcessGroupSignals`, one `RecoveryStep`); the lane says 70, the spec said 89. The two `ManualTimers` stay (`WorkerEndingTest`, `WorkerLossDetectionTest`). `HandWrittenDoubleScanTest.enforcesTheClosedList` fails in both directions (a new double, a stale baseline line) and is not changed by the diff |
| D4 A scratch growth fails the runtime and a provider guard; the listing control drives the check | met | `AssertionMessages.java` (`growth`, `allowListKey`, `growthMessage`, `pm-core:tests`) fails on growth and on a stale entry, a reasonless entry is refused, a missing list throws; `AssertionMessagesTest.theRatchetComparesTheAllowListWithTheScan`; `AssertionMessageScanTest.theUnmeasuredMessagesAreTheAllowList` in seven modules; `RuntimeLogMessagesTest.java:295` `byteCheckNamesAChangedListing` reads the committed listing and a tampered copy. The ratchet key is `path assertion` without line or shape, so swapping one unmeasured message for another in the same file with the same assertion name is accepted, and duplicate multiplicity is untested |
| D5 The first-member check fails with `format_version` written second; the deviation is pinned | met | `CredentialStoreMoveRecordParityTest.java:76`, `MachineConfigurationSchemaParityTest.undeclaredTopLevelMemberIsAClosedDeviation` |
| D6 `Mode.of("typo")` is refused; the recorded runs and the audit result are in the PR body | **partly met, and the lane's account of the gap is wrong** | the refusal is delivered and fails on the scratch mutation: `FileLockManagerTwoProcessIT.java:378-389` asserts `LockHolderProcess.modeOf` (no argument is the plan key, `journal`, `typo` throws `IllegalArgumentException`); it does not exercise `main()`, which now calls `modeOf(args)`, and it lives in an `*IT`, so it runs only under `-Pintegration-tests`. **`RunningJob(latest)` DOES exist in this repository**: `SubprocessJobRunner.java:1910` (`Objects.requireNonNull(latest, "latest")`), pinned since PLAN-V2-158 B by `SubprocessJobRunnerTest.refusesMissingRecord` (`:1790`); the lane searched `pm-core` and `pm-workflow` only, so the recorded mutation run it could have made is missing. D6(b): the broken-order run failed at the leaf's own lock acquisition and not at the `LOCK_ORDER_VIOLATION` assertion of `DerivedFactStoreLockTest`, which the lane notes but lists only (c) as the gap. The `OutlineCodec` and `RoleAssignmentValue` refusals: the lane says both mutations passed over the whole `pm-core` suite (not re-run: no build); the leaf read part of `RoleAssignmentValidationTest` and found no length case (not shown by reading either way) |
| Done-when (no production change, gates, Sonar) | the lane's statement; Sonar re-read by this analysis (below) | |

Files the diff touched that the Expected Surface does not list: `AuditSinkDoubles.java` (a new public `recording(Collection)` of a published `pm-runtime:tests` class), `LaunchFixtures`, `GitMetadataJobTest`, `AssertionMessagesTest` (the lane declared the `pm-core` helper tests as surface drift) and `doc/adr/README.adoc` (follows the ADR convention). The 60 changed files contain **no `src/main` change and no `pom` change** (read for production defects: nothing to read).

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the landing against the merged code (`git show d78e883b:…`, `git diff d78e883b^ d78e883b`), no build, no test, no write. The orchestrator re-read at their lines the decisive points recorded here as `checked`: `hand-written-doubles.txt` (69 at the head, 88 at the parent), `SubprocessJobRunner.java:1905-1915` and `SubprocessJobRunnerTest.refusesMissingRecord` (`RunningJob(latest)`), `FileLockManagerTwoProcessIT.java:378-389` and `LockHolderProcess.modeOf` (`:128,144`), and the spec's own wording of item 6(c) (`RunningJob(latest)` named among tests of PLAN-V2-158).

**Layer 3 defects: none.** The diff holds no production change. Two test-code defects of the class "a failure is masked": `CredentialStoreCheckTest.twoRunsAreSerialised` (`:512`) starts two raw non-daemon threads and joins them after `assertAll`, so a failed assertion skips the joins and leaves the threads to run on (they are bounded by the store double's 200 ms wait and finish); and two misleading comments (`OptionalAbsenceContractsTest.java:80` "the device directory a session bus socket lives below" sits on a line that now draws the base path from `word()`; the `globalCredentialAccount` comment calls `github` "the git provider").

**Layer 2:**
- **L2-1 (major):** the lane's statement "`RunningJob(latest)` does not exist in this repository" (D6(c)) is false (`SubprocessJobRunner.java:1910`); the refusal is pinned since #567 and the recorded mutation run the Done-when asks for was not made. The same statement is repeated in the lane's "the spec's claim that the PLAN-V2-158 tests pin their refusals is refuted for two of the four".
- **L2-2 (major):** D3's count arm is not met (69, not 68; the lane says 70) and the lane's "the alternative arm is met" rests on a PR body this analysis does not read; D3(b) `ProjectRecoveryTest.java:586` converted the `ProcessGroupSignals`, `AuditSink` and `ProcessCall` doubles to `anyTimes` stubs and added no `verify`, so the guard "no `kill()` for a queued job" can still be swallowed if the jobs step sits inside a catch that takes an `Error` (not shown by reading); `SupervisorTestFixture.java:436` dropped the `releasePlan` stub and the `releasedPlans` recorder, so any test whose path calls `releasePlan` now receives an `AssertionError` from the mock (the lane accepted this; not shown whether a catch swallows it).
- **L2-3 (minor):** D1(b) `aForcedEndRecordsTheCoarseMappingOfItsFate` runs four rows over one computation; D2(a) leaves `failedGitResultAndLocalOnlyPolicy`, `absentRefMember`, the GitHub `threadWithoutComments` and the `Response.resetAt()` mapping as null-in/null-out or unpinned; the GitHub thread JSON has no sibling members; `ForgeUrlTest` pins the segment cap between 23 and 27 and not at 24.
- **L2-4 (minor):** the D6(a) refusal is asserted at `modeOf`, not at `main()`, and in an `*IT` (not in the default `verify`).
- **L2-5 (minor):** the ratchet key `path assertion` carries no line or shape and no multiplicity test, so a swapped unmeasured message in the same file passes.
- **L2-6 (minor):** `AuditSinkDoubles.recording(Collection)` is a new public method of a published `pm-runtime:tests` class: additive, the assembly is unaffected, but the spec's R16 says no published signature changes and the lane declared only the `pm-core` skill drift. The lane's counts "pm-runtime has 17, each provider 2" are right except for `pm-provider-git` (3: an extra `JGitOperationsPathTest` `assertEquals`) and pm-runtime holds 18 entries with the ratchet's own `fail()`.
- The delivered cells that DO fail on their scratch mutation were read by the leaf and hold: `variantOmitted`, `survivorIsKeyedByItsPid`, `unreadableRootStartAtRefresh`, the `SupervisionPassTest` records, the GitLab and HTTP invocation cells, `failsAGuardReadThatIsNotJson`, `HandWrittenDoubleScanTest.enforcesTheClosedList`, the ratchet in both directions, `byteCheckNamesAChangedListing`, the move-record first-member check, `undeclaredTopLevelMemberIsAClosedDeviation`.

**Layer 1 (the spec's own premises):**
- **L1-1:** D3's "89 → 68" is stale (the baseline was 88 at the parent and 69 after) and unreachable once the two `ManualTimers` stay; the Done-when is a disjunction ("or each unconverted entry named"), which the lane read stricter than the spec does (so "not met as written" is the lane's reading of an arm the spec itself allows).
- **L1-2:** D6(c) puts the PLAN-V2-158 `RunningJob(latest)` test in `pm-core` / `pm-workflow`: `RunningJob` is `SubprocessJobRunner.RunningJob` in `pm-runtime`. The spec labelled the hypothesis verify-at-outline.
- **L1-3:** D4(a)'s premise "unmeasured 11 and 6" is refuted by the merged allow-lists (pm-runtime 17 plus the ratchet's own `fail()`, a provider 1 before the ratchet and 2 after); the spec flagged the count as a recount-at-outline hypothesis.

**Conformance:** deviates at "threads are joined, test failures are not masked" (`twoRunsAreSerialised`) and at the spec's R16 (`AuditSinkDoubles.recording`); conforms at assertion message lengths, no new hand-written double (the baseline loses 19 entries), `LogAsserts` for the new log case, no production change and no dependency, test data from generators with contract literals marked (the literals `refs/heads/a`, `old`, `deleted` of the git `AbsenceContractsTest` are not).

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none; recorded as unobserved, never as zero — owner-register E27). `plugin_version` is `unknown` too.
- Harness and model: `opencode`, `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2216` (executor skew `match`). `deliverables_done=5` of 6.
- Builds: all routed `daemon_longpoll`, no fallback, no killed job; one targeted run hit the daemon's 300 s bound and was rerun with `--timeout 1200`; two runs waited 765 s and 830 s in the queue.
- Anomalies: (1) the lane reports two heredoc edits through `python3 - <<'EOF'` (forbidden by its Shell rule), no repository state written outside the worktree; (2) one rejected `subagent` call (a missing argument), reissued; (3) one operator question (D4(a): add the ratchet helper to `pm-core:tests` or wait for PLAN-V2-125), answered "Add it here"; the helper is on `main` and PLAN-V2-125 can consume it.

## Routing and Merge Behavior

- Review: CodeRabbit (required) reviewed `645fb91f` with 5 findings, fixed in `6a918e53` and each thread answered and resolved; the later heads (`cf5e0773`, `5f58b8f3`, `496472cb`) are test-only changes to those findings and the base merge; Sourcery refused on its diff limit ("larger than the review limit of 150,000 diff characters"). Re-read on 2026-12-02 16:25Z: `review-gate` answers `unresolved_review_threads: 0`, `review_body_findings_total: 0`, `review_body_findings_handled: 0`, `merge_allowed: true`, `all_handled`; the landing's numbers agree.
- CI/merge: PR #703 `state: merged`, `merge_commit_sha d78e883bc7b980e4e8556a6114ab4f05313eda81`, head branch `fix/v2-217-test-residue-closeout`, base `main`; merge-group run 46757871898; the lane names green `verify -Ppre-commit`, `-Pcoverage` and `-Pintegration-tests -pl pm-runtime -am` at the head (their logs are the lane's statement, not re-run).
- Sonar (re-read by plain HTTP, `pullRequest=703`): `0` open issues, quality gate `OK`; the landing's `sonar_open_new_issues=0` agrees (4 findings fixed in `cf5e0773` and `5f58b8f3`).
- Completeness: `landing-check` is `complete: false` with `missing_keys: total_tokens, plugin_version` (the recurring E27 pair), recorded in `epic.md` as an Open Defect; the landing is reconciled in full.

## Reconciliation Actions

- [x] row `status` → `shipped` (the row was `running`, recorded on the operator's word)
- [x] row `pr` stamped `#703`
- [x] row `landing` stamped `landings/PLAN-V2-217.md`
- [x] row `plan_marshall_plan_id` stamped `rb-v2-217-test-residue-closeout` (the sender)
- [x] epic.md: Open Defect for the incomplete landing and the findings, queue annotation for PLAN-V2-244, the Decisions line
- [x] resume anchor updated, `queue-view.md` regenerated
- [x] message `rb-v2-217-test-residue-closeout-001.md` archived, then the pair of PLAN-V2-217 archived

## Follow-Ups

- L2-1 to L2-6, L1-1 to L1-3 and the two test-code defects: staged as **PLAN-V2-244** (WS-11, closeout of 217, 4 deliverables, one ask-at-refine: the two `ManualTimers`, convert to an `Answer` (A) or name them in ADR 026's closed list with their reason (B), rec B 65). The residue the lane handed on (the two `ManualTimers`, the `OutlineCodec` and `RoleAssignmentValue` refusals, D6(b)) is its deliverables 1 and 2.
- Owed outside this repository: nothing.
- Reported to the operator at once: none (no production change, no layer-3 defect).
