envelope_version=1
sender_type=plan
sender_id=rb-v2-271-git-baseline-advance-window
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-07T12:02:28Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-271-git-baseline-advance-window
epic=pm-mcp-core-m2-m4-v2
pr=#794
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2247
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

# Landing: PLAN-V2-271 — the git-metadata advance takes only what the job derives

Merged through the merge queue as `1f5734f43b300d9c2ea8f39d2a56c84cd7b086c5` (PR #794, head `ffe1e6971`).
Standing rules: read `standing-rules.md` at revision **r8** (2026-12-03); applicable R05, R06, R07, R08, R09, R10,
R11, R12, R13, R14, R15, R16, R17, R19, R20. Guard: `none on this harness (unenforced)`. The spec was read from the
ledger worktree (`spec_source: ledger_worktree`).

## 1. Deliverables

| Deliverable / Done-when | Verdict | Order | Test | Failing run |
|---|---|---|---|---|
| D1 the same-line header vector is a difference; a failing run shows it blessed without the change | met | test-first | `GitMetadataGuardTest.shouldNotAdvanceBehindASameLineHeader[1,2,4]` | pre-fix `e72d1b9d7^`, `maven-2026-12-07-065709.log` (5 failures) |
| D1 a legitimate `push -u` advances; a `pushRemote`/unconfigured remote is a difference; `*#stable` is compared | met | test-first | `shouldAdvanceTheConfigurationPartsOfAPush`, `shouldNotAdvanceAPushRemoteOrAnUnconfiguredRemote`, `shouldCompareAPartNamedLikeTheStableSuffix` | pre-fix `e72d1b9d7^`, same log |
| D2 each `worktree add -b`/`--detach`/`prune`/`move` form tested; a worker-created `commondir`/`config.worktree` is a difference; a stale record is digested | met | mutation-after | `GitMetadataJobTest.worktreeTargetIsTheSubcommandsPositional`, `GitMetadataGuardTest.shouldNotAdvanceAWorkerCreatedWorktreePart`, `GitMetadataDigestTest.shouldDigestAStaleRecordsAdministrationFiles` | mutation at `efe8b59f2^`, `job-logs/467339a0556846c7bb5496dffde2ddb0.log` (2 failures) |
| D3 gate, monitor, unreadable advance, accepted-unreadable, torn `rebaseline` each fail when removed; a storage fault logs its constant | met | mutation-after | `unsuccessfulGitJobDoesNotAdvance`, `shouldSerialiseTwoGuardsUnderTwoThreads`, `shouldWithholdWhenTheTreeBecomesUnreadableBeforeAnAdvance`, `shouldKeepAnAcceptedUnreadableBaselineThroughAnAdvance`, `shouldExitARefusedDocumentOnRebaseline`, `shouldLogAStorageFault` | mutations at `6ecccad33^`: `maven-2026-12-07-072421.log`, `maven-2026-12-07-072505.log` |
| D4 the old sentence is gone; the layout entry and core-store section exist; every named test exists | met | none | `git grep "between the pre-check and the advance"` finds only ADR 026's Alternatives paragraph | — |
| D5 the documents are written and the log listing regenerated | met | none | `RuntimeLogMessagesTest` with `-Dplanmarshall.log-messages.regenerate=true` | — |
| No claim that the guard enforces where the confinement is absent; kernel confinement and a real worker's write owed | met | none | ADR 027 Consequences, package file, PR body | — |
| A deliverable not built is said so | met | none | all five built | — |
| Build: `verify -Ppre-commit`, `-Pcoverage`, both integration profiles | met | none | 14329 / 14329 / 44 / 21 tests, green at `ad3526b41`; CI `build (25)` full verify green at `ffe1e6971` | — |
| Sonar: the head read is `0` or every key operator-selected; the gate green | met | none | read at `ffe1e6971`: 0 issues, gate OK | — |

## 2. Personas and skills

Production code: `persona-implementer`; tests: `persona-module-tester`; the untrusted-file reading: `persona-security-expert`;
self-review and comment triage: `persona-code-reviewer`. Skills read per R20: `java-core`, `java-null-safety`, `javadoc`,
`junit-core`, `cui-testing`, `java-security`, `persona-security-expert`, `ref-asciidoc`. Per deliverable the spec's
`Skills:` lines: D1-D3 `pm-dev-java:{java-core,java-null-safety,java-security,javadoc,junit-core}` and
`pm-dev-java-cui:cui-testing`; D4 those plus `pm-documents:ref-asciidoc`; D5 `pm-documents:ref-asciidoc`,
`pm-dev-java:javadoc`. `skills added: none`.

## 3. Hypotheses

- HYPOTHESIS "git accepts several headers on one line": confirmed, `GitMetadataDigest.java:95` (old) and the `git config -f`
  run of the orchestrator; the new reader makes the remainder a `#raw:` entry.
- HYPOTHESIS "option (ii) needs a pre-job digest of the target part set": confirmed; implemented as
  `GitMetadataDigest.Configuration` taken in `SubprocessJobRunner.start` before the pre-check.

## 4. Findings

- Self-review round 1: 15 findings (read-ordering of the persisted part, derivation by name, move source parts, upgrade
  hold undocumented, untested branches, log by string, `OverlappingFileLockException`, lossy read, snapshot cost, missing
  pm-core lock test, doc layout) — fixed in `efe8b59f2`, `f5442f613`.
- Self-review round 2: N1 the snapshot sat after the pre-check (reopened the window), N2 `InvalidPathException` out of
  settlement, N3 unbounded derivation reads, plus N4-N12 — fixed in `1db5eb549`, `ccc7b0451`.
- Self-review round 3: the bypass class is closed; doc findings fixed in `ed315a0a0`; residual lows reported open (see §9).
- CodeRabbit: 9 threads, all fixed in `ad3526b41`/`03170262f`/`ffe1e6971` and answered with the commit; resolved.
- Sonar: 9 new-code issues then 1 then 0, fixed in `a0e19c204`, `7fcbe3a50`, `03170262f`, `ffe1e6971`.

## 5. Reviewers

- `coderabbit` (required, `quota_limited`, `review_complete_after_handling`): one rate-limit refusal at 10:29Z, then a
  qualifying review at `a0e19c204` (marker `final_review_risk_coverage`, `kind=reviewed`), 9 findings all handled; no
  re-trigger was owed after the later heads.
- `sourcery` (optional): quota refusal ("10,000 reviewed lines for this month; resumes 21 December 2026"); not gating.

## 6. Operator questions

1. D1(a): full git-grammar scanner vs pre-job snapshot — options (i)/(ii); selected **"Pre-job snapshot digest"**.
2. D1(b): branch keys — options "only push -u keys"/"wholesale"; selected **"Only push -u keys"**.
3. D3(b): serialisation — options "advisory file lock"/"in-process monitor only"; selected **"Advisory file lock"**.
4. D4(f): `RecordingResolverProvider` — options "remove it"/"amend ADR 026"; selected **"Remove it"**.
No free-text operator messages.

## 7. Rule check

- Guard: `none on this harness (unenforced)` — no pre-tool-use hook exists, so nothing was enforced; the guard log
  `{guard_log}` has no line for the run.
- Shell file operations the run issued: `ls .plan/orchestrator/.../plans/`, `ls .plan/temp/...`, `ls .plan/`,
  `ls pm-core/src/test/.../ | grep`, `grep -c/-n` over `core-store.adoc`, `sed -n` over `SupervisionPassTest.java`,
  `find .plan/local -name`, `rm -f` of two stale build artifacts under `pm-runtime/target/test-classes/`. Each was an
  exploratory read or a build-artifact cleanup; every repository file was read and written with the file tools.
- Builds: routed (`daemon_longpoll`) after the daemon recovered; the early builds fell back in-process
  (`in_process_fallback`, `reason=unreachable`). No launch-fault retry, no killed job.
- The executor skew was `match` (0.1.2247 both sides).
- Spec read: `spec_source=ledger_worktree`; no `spec_differ` marker.

## 8. Build server

Setup preflight: `down` (`unreachable`). The daemon returned during the run; every later build was routed
(`daemon_longpoll`) and the earlier ones ran `in_process_fallback` with `reason=unreachable`. No build fell back for
`executor_absent_from_worktree`; the worktree's executor was `present`. No `runtime_stamp_reason`.

## 9. Residue

Reported open (low, from self-review round 3): a `worktree repair` cannot advance an already-digested stale record's
`gitdir`/`commondir`; the pre-upgrade baseline holds no stale-record administration parts, so the upgrade hold has that
second cause; `worktree add --orphan` is not in the option table (fail-closed); `administration()` reads a link file
unbounded; `GitBaseline` is a four-component record without `@Builder`; the baseline parity test does not check the
`parts` pattern. `GitMetadataDigest.STABLE` is removed and `advance` gained a parameter — the assembly `plan-marshall-mcp`
must be re-read against the deployed `SNAPSHOT`.
