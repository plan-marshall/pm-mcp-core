envelope_version=1
sender_type=plan
sender_id=rb-cl-91-epic-message-identity-duplicates-and-fallback
epic=pm-mcp-core-closure
kind=landing
created=2026-12-14T22:23:46Z
revision=2
amended=2026-12-14T22:24:15Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-91-epic-message-identity-duplicates-and-fallback
epic=pm-mcp-core-closure
pr=#938
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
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

guard: none on this harness (unenforced)

Standing rules: s2 (2026-12-11), R01, R02, R05, R06, R07, R08, R10, R11, R15, R18, R19, R20 (read before starting; the first progress note records s2 and every rule id). Skills read first: `java-core`, `java-null-safety`, `java-lombok`, `junit-core`, `cui-testing`, `javadoc`, `persona-implementer`, `persona-code-reviewer`.

## Deliverables

All four deliverables are fully met. The PR body's **Test evidence** section carries these same per-Done-when order lines and the failing/passing log identifiers so they survive a squash merge.

- **Re-read** — met; re-read at main head `4805bf456` (files unchanged since drafting read `5893ee879`). order: none.
- **D1** — met; tests `MessageLogTest.RepeatedMessageIds{duplicateMessageIdMakesLogUnreadable,distinctMessageIdsStayReadable,processedAfterDuplicateClosesNeither,sameIdAcrossLogsIsNotDuplicate}`; order `test-first`; failing run `4805bf456` log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-14-203756.log` and base `5893ee879` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-205610.log`; passed at `80e3ecee9` log `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-14-204059.log`; commit `80e3ecee9`. Operator selected option A (unreadable with failing line); watch guard sentence restored; ADR 101 corrected.
- **D2** — met; tests `EpicLedgerIdsTest.{nestedIdentityIsIgnored,parsedLineWithoutTopLevelIdIgnoresNestedIdentity}` and `MessageLogTest.parsedRefusedLineWithoutTopLevelIdYieldsNoMessageId`; order `test-first`; failing run `80e3ecee9` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-204540.log` and base `5893ee879` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-205610.log`; passed at `b4ff78a2f` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-204753.log`; commit `b4ff78a2f`. Shared `lineIdentity` reader; trailing-text defect from PR review fixed in `b17998ac7` with `EpicLedgerIdsTest.trailingTextAfterObjectIsUnparseable`.
- **D3** — met; tests `LandingStoreTest.{corruptLineIsIndeterminate,readableRecordBesideCorruptLineIsFound,absentWithoutCorruptLineAppends}` and `LandingDeliveryTest.Reconcile.{corruptStoreSkipsAndNamesThePlan,corruptOtherLineKeepsRecordedSkip}`; order `test-first`; failing run `b4ff78a2f` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-204913.log` and base `4805bf456` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-205908.log`; passed at `d4ea06508` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-205014.log`; commit `d4ea06508` (assertion-message fix `220c2790d`).
- **D4** — met; tests `MailboxDeliveryTest.{unreadableStatus,missingStatus}`; order `test-first`; failing run `d4ea06508` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-205128.log` and base `4805bf456` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-205908.log`; passed at `8402298f4` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-205216.log`; commit `8402298f4`. Operator selected option A (refuse `target_undeliverable`); specification corrected in `21e1a3fe4`/`8a80d41b0`; ADR 114 added.
- **Build** — met; order: none; `verify -Ppre-commit -pl pm-core -am` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-215832.log`, `verify -Pcoverage -pl pm-core -am` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-220134.log`, `verify -pl pm-core -am` log `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-220306.log` at merged head `1f3be6001` — all green (8005 tests); earlier gate runs on `220c2790d`, `21e1a3fe4`, `8a80d41b0`, `b17998ac7` green. No rewrites remained after `-Ppre-commit`.
- **Sonar** — met; order: none; open-finding read at merged head `1f3be6001`: `count_status: confirmed`, `open_issue_count: 0`, `open_keys[]` empty, no operator-selected dismissals; quality gate OK (90.2% new-code coverage, 100% hotspots reviewed, 0 duplication, 0 new issues).
- **Per-head test runs** — pushed heads tested: `80e3ecee9` (full `module-tests` log `maven-2026-12-14-204059.log`, pm-core green; 3 untouched pm-provider-git SSH-signing failures); `b4ff78a2f` (`maven-2026-12-14-204753.log`); `d4ea06508` (`maven-2026-12-14-205014.log`); `8402298f4` (`maven-2026-12-14-205216.log`); `220c2790d` (`maven-2026-12-14-210315.log`, plus 210348/210627/210747); `21e1a3fe4` (`maven-2026-12-14-211831.log`); `8a80d41b0` (`maven-2026-12-14-212145.log`); `b17998ac7` (`maven-2026-12-14-214301.log`, plus 214451/214704/214822); `1f3be6001` (`maven-2026-12-14-215832.log`, 220134, 220306). `test-compile` is supplied by the resolved build map; full `verify` compiles tests on each head tested.

## Personas and skills

- **Personas applied:** implementation, tests and docs — `plan-marshall-persona-implementer` (spec's declared persona for all four deliverables); self-review rounds 1–3 and PR-comment triage — `plan-marshall-persona-code-reviewer`.
- **Skills per deliverable:** D1, D2, D3, D4 each declared `pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc`; all were loaded before the work.
- **Surface drift / skills added:** ADR `pm-core/doc/adr/core-store/114-a-mailbox-refuses-an-unreadable-target-status.adoc` is new outside the declared Expected Surface (required by R06 for the D4 operator decision), and `doc/specification/model-work/08-epic-coordination.adoc` was corrected for the D4 specification claim (R05); both are in the already-loaded `core-store` domain, so `skills added: none, reason: same core-store domain already covered by declared skills`.

## Hypotheses

- `MessageLog.fold` is reached by a single reader for both directions, so one change covers inbox and mailbox — **confirmed**, `EpicInbox.java:60` and `PlanMailbox.java:74` both construct `MessageLog` and delegate `fold()`.
- Claim labels re-read at branch base `4805bf456`/`d4ea06508`: all OBSERVED claims corroborated at their cited files; `PM-WATCH-STORE-32` at `store-schemas.adoc:263-276` lacked the guard sentence; `nestedIdentityIsIgnored` at `EpicLedgerIdsTest.java:129-138` never reached the fallback.
- Expected-Surface HYPOTHESIS `NNN-a-repeated-message-id-is-a-fault-of-the-log.adoc` realized as `113-a-repeated-message-id-is-a-fault-of-the-log.adoc` after R11 renumbering against `origin/main` (main added the 112 chat-record ADR); ADR 114 added for D4.

## Findings

- **Self-review round 1:** spec `08-epic-coordination.adoc:353` fail-open claim, residual MailboxDelivery Javadocs/guide/test Javadoc, stale `EpicLedgerIdsTest` class Javadoc, progress-head notes — all fixed in `21e1a3fe4`/progress; disclosed relaxed assertion `MailboxDeliveryTest.unreadableStatus` is required by operator option A; ADR 114 surface delta justified.
- **Self-review round 2:** spec 08 residual `indeterminate` wording — fixed in `8a80d41b0`; build evidence at current head re-run green.
- **Self-review round 3:** no code/spec/doc defect open (`self-review: clear`); Sonar evidence completed after PR creation.
- **Assertion-message scanner:** first red run flagged a 13-character `assertNull` message in `MessageLogTest`; fixed before commit, and a 19-character message in `LandingDeliveryTest` was fixed in `220c2790d`.
- **CodeRabbit PR comments (5 inline, all fixed in `b17998ac7`, replied and resolved):** trailing text after top-level JSON object treated as `Missing` instead of `Unparseable`; `Liveness` Javadoc absent-vs-unreadable liveness contract; literal plan ids in new `LandingStoreTest` tests; literal summary in new `MailboxDeliveryTest`; literal summaries in new `MessageLogTest` tests.
- **Sourcery (optional):** refused on monthly free-review quota (`IC_kwDOVBd2NM8AAAABy8-2pA`); re-triggered after merge, refusal remains; optional bot not gating.
- **Sonar:** open new-code issues 0 (confirmed) at `1f3be6001`, quality gate OK; no dismissals.

## Reviewers

- **coderabbit (required):** reviewed `8a80d41b0` (COMMENTED review; marker `kind=reviewed` with `coveredCommitId=8a80d41b0`; qualifying review on record); `review_complete_after_handling: true`, so no re-trigger obligation on later heads. All 5 findings fixed/replied/resolved. `review-gate` at merged head `1f3be6001`: `merge_allowed: true`, `all_handled`. Trigger history: `@coderabbitai review` posted after PR creation on `8a80d41b0`; no quota wait triggered.
- **sourcery (optional):** refused quota at `8a80d41b0` and on re-trigger at `1f3be6001`; no review; optional bot does not gate the merge.

## Operator questions

1. Asked: "PLAN-CL-91 D1 owes an operator decision (R07): when a log holds a second message event with an id already known, how should the fold behave? (A) The duplicate makes the log's state unreadable with the failing line ... (B) The duplicate is quarantined..." Options: A, B. Selected: **"A: unreadable with failing line (Recommended)"**.
2. Asked: "PLAN-CL-91 D4 owes an operator decision (R07): MailboxDelivery.originRefusal currently skips the epic-ownership gate when the target's status cannot be read ... How should the mailbox delivery treat an unreadable target status? (A) Refuse as TARGET_UNDELIVERABLE ... (B) Keep the delivery open..." Options: A, B. Selected: **"A: refuse TARGET_UNDELIVERABLE (Recommended)"**.

No other question-tool calls; no free-text operator messages directed a decision.

## Rule check

- **Guard:** `guard: none on this harness (unenforced)`; guard log `.plan/temp/guard.log` is absent, so the rule check is from the run's own actions and carries no guard-log lines.
- **Rule deviations / shell file operations (own actions):**
  - One shell `diff` compared the main-checkout and ledger-worktree spec copies at start (read-class shell file operation; no writes).
  - Two shell `rm` calls deleted the base-evidence owner markers before cleanliness checks; two shell `mv` calls renamed ADR files during the R11 renumbering.
  - One accidental shell command used a separator and redirect: `python3 .plan/execute-tool.py 2>/dev/null; python3 .plan/execute-script.py ... ci pr view ...`; the first path did not exist and no repository file was touched.
  - One shell `cp` staged the amended landing payload `.plan/temp/amend-cl-91-epic-message-identity-duplicates-and-fallback.md` for `inbox amend` revision 1.
- No `cat`, `ls`, `grep`, `find`, `head`, `sed`, `python3 -c`, direct `mvnw`, `gh`/`glab`, `sleep`, `git stash`/`restore`/`checkout --`/`rebase`/force-push, stage-all, or out-of-repository reads by the run; no sub-agent reported a rule break.
- **Spec read:** `spec_source: ledger_worktree`, `spec_differ: true` (main checkout copy differed; ledger copy used for D1 ADR-citation/Done-when rescope).
- **Executor skew:** `executor-skew` verdict `match` (executor `0.1.2266`, lane `0.1.2266`); landing-time resolve reported `executor_version: 0.1.2268`, `plugin_version: unknown`.
- **Session/re-dispatch record:** no restarts, no killed sub-agents; self-review sub-agent dispatched once and re-queried twice (rounds 2 and 3, same session); every re-dispatch reviewed the updated worktree diff.

## Build server

- Setup preflight: `down` (`reason: unreachable`), server registered, project worktree.
- Per-mechanism build count: all builds ran `in_process_fallback` (0 `daemon_longpoll`); each result reported `requested=auto, resolved=in_process, reason=unreachable`.
- Fallbacks: none beyond the down-server routing; no launch-fault retries; no `killed` jobs.
- `runtime_stamp_reason`: none supplied by resolve; `plugin_version` is `unknown` (the stamp fact could not be measured).

## Residue

Nothing open. PR #938 merged as `4f03584889a79c514e0e3d7213e6c6dff4f508ee`; both base worktrees removed cleanly (`cleanup_owed=false`); worktree removed, branch pruned locally and remotely, main checkout pulled to the merge commit. `plugin_version` remains `unknown` (runtime-info seam).
