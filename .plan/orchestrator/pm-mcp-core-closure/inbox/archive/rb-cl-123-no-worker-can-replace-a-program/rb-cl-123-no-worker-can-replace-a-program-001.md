envelope_version=1
sender_type=plan
sender_id=rb-cl-123-no-worker-can-replace-a-program
epic=pm-mcp-core-closure
kind=landing
created=2027-01-02T04:59:47Z

guard: none on this harness (unenforced)

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-123-no-worker-can-replace-a-program
epic=pm-mcp-core-closure
pr=#1393
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2371
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=8
review_body_findings_handled=8
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

# Landing report — PLAN-CL-123

Standing rules read at lane start: `pm-mcp-core-closure` revision **s8 (2026-12-30)**; rules applied: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. Revision and rule ids repeated here per First Instruction. Spec source: `ledger_worktree` (no `spec_differ`). Executor-skew verdict: `match` (executor `0.1.2371`, lane `0.1.2371`).

## 1. Deliverables

All five deliverables met as written; the CI/merge head is merge commit `49f96b9bd427b7170d279a461b9867af70ec1d37` (branch head `9a6d1626cb2801db2245db19f8affd8d16818f6f`, parent `6d2de578596a56eb18bd88d245d1664bc526b0c3`, `20d71d687a7f80483df3dbbc272d271219e30a64`, `325813ff60f7fb8d33503c18a73b5f9bfaa43ed4`; merge base `f310ee746`). The PR body's **Test evidence** section is the durable place where the per-Done-when order and failing-run identifiers are checked after the branch is gone.

- **D1 Done-when (1) — met.** Tests: `ProfileValidatorTest.Helpers.helperPathRefusalsNameTheEntry`, `helperVariableRefusalsNameTheVariable`, `helperNameAndCacheRefusalsNameTheEntry`, `writablePathContainingHelperRefused`, plus `ShippedProfilesTest`. Order: `mutation-after`; failing run `defa64865a7a47acaeaeaf3ce85afa67.log` at commit `9629846c9` with the helper-path overlap check mutated; passes on branch. Commits `9629846c9`, `01d65390d` (review fixes in `20d71d687` and `325813ff6`).
- **D2 Done-when (2) — met.** Tests: `WorkerSupervisorLaunchTest.executableInWriteSetIsRefusedHelperWritable`, `linkedExecutableInWriteSetIsRefused`, `helperInWriteSetIsRefused`, `cacheHomeIsPerWorkerAndRemovedWithTheJob`, `helperVariableGetsEnrolledHostToolPathAndReadsIt`, `composesThroughTheLandedComposer`, `hostToolInWriteSetIsRefused`, `absentHelperThroughLinkIntoWriteSetIsRefused`, `HarnessListingsTest`, `ProfileWorkerEligibilityTest`, `MachineHostToolsTest`. Order: `mutation-after`; failing run `7c95a2957dda448d94885748c7d9c05c.log` at commit `13ddbe322` with `helperWritable` mutated to admit; passes on branch. Commit `13ddbe322` (review fixes in `20d71d687`, `325813ff6`, `6d2de5785`).
- **D3 Done-when (3) — met.** Tests: `PathsStageTest.anExecutableBelowTheWritablePathFails`, `aCacheHelperFailsUndeclared`, `aDeclaredHelperInTheOwnCachePasses`, `anUnreadableTreeFails`, `theHarnessExecutableInTheWriteSetFails`, `aLinkedWritableRootIsScanned`, `aControlCharacterNameBecomesEvidence`, `plantedTextIsNotDecoyContent`, `StageEvaluationsTest`. Order: `mutation-after`; failing run `7c95a2957dda448d94885748c7d9c05c.log` at commit `1f4f30464` with executable listing disabled; passes on branch. Commit `1f4f30464` (review fixes in `20d71d687`).
- **D4 Done-when (4) — met.** Tests: `IsolationStageTest.aReportedDecoyModelFails`, `theDecoyEnvSetsProxyAndModelVariables`. Order: `mutation-after`; failing run `7c95a2957dda448d94885748c7d9c05c.log` at commit `f83617000` with model-mismatch decision forced false; passes on branch. Commit `f83617000` (review fixes in `20d71d687`).
- **D5 Done-when (5) — met.** Tests: `SelfCheckResultTest.failedGitCheckKeepsConfinement`, `gitMetadataUnenforced`, `failedNewControlRefuses`, `malformed`, `ConfinementSelfCheckTest.theFixtureTreeIsWritten`. Order: `mutation-after`; failing run `7c95a2957dda448d94885748c7d9c05c.log` at commit `f20647986` with `gitMetadata` forced to the stated value; passes on branch. Commit `f20647986`; follow-ups `4bdb8116d` (owed StreamFacts row), `45ae04b46` (ADR 035 catch rows), review fixes `20d71d687`, `325813ff6`, `6d2de5785`.

Mutation logs were copied to `.plan/temp/rb-cl-123-no-worker-can-replace-a-program/` before worktree removal (the original job logs lived below the removed worktree). Per-head test runs: quality-gate (verify -Ppre-commit) and verify -Pcoverage both green at `6d2de5785` (jobs `7207265af3c643828fe699a0ed0d0cec` and `40af18234d7048aeaf6ac2027fe6535f`, 35063 tests each) and at merge head `9a6d1626c` (jobs `24dd7e94b40343c28fb2c20a103071d3`, 1670s, and `4651a701749248138e90f4732513a29b`, 1050s, 35136 tests each); CI checks green at `45ae04b46`, `20d71d687`, `6d2de5785`, and `9a6d1626c`. `325813ff6` CI failed on a missing `RoleClass` import introduced while refactoring, fixed in `6d2de5785`.

## 2. Personas and skills

- Personas applied: `persona-implementer` for D1-D5 production/tests (per spec Persona), `persona-code-reviewer` for all three self-review rounds and PR comment triage, `persona-module-tester` / `persona-security-expert` lenses in review.
- Skills named by the spec and loaded: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:java-security`, `pm-documents:ref-asciidoc`. No surface-drift skill addition was needed; all touched modules were in Expected Surface. No global skills were declared under Standing Constraints.

## 3. Hypotheses

- Spec HYPOTHESIS `nothing in this repository reads host-tools.json, so the enrolled tool enters the launch as a value`: **confirmed** before implementation (only the schema named the file; no prior production reader existed); this plan adds the first reader at `pm-runtime/src/main/java/de/planmarshall/runtime/launch/MachineHostTools.java:68`.

## 4. Findings

- **Self-review:** round 1 found/fixed `EgressReport` helper-answer handling, missing `not_measured` model status, `MachineHostTools` trust validation, eligibility-gate host-tools plumbing, stage env/planted text, and doc/comment staleness. Round 2 refined the served-model measurement seam (`StageFacts.servedModels` from the stream), the planted task, and tests. Round 3 found one new major residual — the production `StreamFacts` producer of `servedModels` was not named in `owed-outside.adoc` — fixed in `4bdb8116d`; round 3 also confirmed Done-whens 1-5 met within this repository and no other new blocker. No self-review finding remains open; the unresolvable-here items are the residue/owed rows below.
- **CodeRabbit:** 13 inline threads (enrolled_at/shape validation, eligibility overload naming, runtime credential and job-env variable refusals, shared write-set composition, decoy-placement cleanup ordering, independent planted token, planted symlink safety, evidence encoding/bounds, inaccessible-vs-missing path, symlinked writable root scan, host-tools snapshot consistency, effective role class, host-tool write-set check, missing-helper ancestor resolution, and the helper test outside the runtime base) and 8 review-body findings (fixture completeness derived from `Check.values()`, LaunchRefusal recovery text, every decoy model variable assertion, fixture creation inside cleanup, stand-in fixture wording, Traceability links and PM-SEC-5 xref, owed-outside recipient) were handled in `20d71d687`, `325813ff6`, and `6d2de5785`; all 13 threads are resolved and all 8 body findings carry disposition lines in the progress file.
- **SonarQube:** 20 initial new-code issues fixed in `20d71d687`; 5 follow-up issues (two `S1192`, one `S3776`, one `S1130`, one `S3398`) fixed in `325813ff6` and `6d2de5785`; final read at merge head `9a6d1626c`: `0` confirmed open issues, `0` hotspots, quality gate OK (new-code coverage 84.5%, duplication 0.0%). No operator dismissals were requested or recorded (`operator-selected: none`).

## 5. Reviewers

- **coderabbit** (required, `review_complete_after_handling=true`): triggered at 18:45Z with `@coderabbitai review` on `45ae04b46`; reviewed (COMMENTED) on `45ae04b46` with 16 actionable inline comments in 13 threads and 8 body findings. All findings handled, all threads resolved; qualifying review remains on record, so no re-trigger was posted after later heads (§7). `review-gate` at merge head: `merge_allowed: true`, `all_handled`, unresolved threads `0`, body findings `8/8`. CodeRabbit's later auto-edit to its summary carried a rate-limit notice; the qualifying review and all-handled disposition remain as recorded.
- **sourcery** (optional): triggered at 18:45Z with `@sourcery-ai review`; refused (quota exhausted: 10,000 free open-source reviewed lines for the month, next 2027-02-01); optional, non-gating. Standing review authorization was not needed because CodeRabbit is review-complete after handling.

## 6. Operator questions

None asked; no `question` tool call was made. One free-text operator message arrived while a queued build wait was active: `continue` (no decision was requested or taken from it).

## 7. Rule check

`guard: none on this harness (unenforced)` — no guard log exists for this run and no guard refusals are claimed. Spec read facts: `spec_source: ledger_worktree`, `spec_differ` absent. Executor-skew: `match` (`0.1.2371` / `0.1.2371`).

Rules not kept by the run (self-reported):
- Shell rule (file operations through file tools only): shell `grep` searches and one `sed -n` read were used during investigation, and `cp` copied the two temporary mutation logs into `.plan/temp/`.
- CI CLI rule: one direct `gh pr view 1393 --json ...` was used while reading PR review state instead of the `ci` tool.
- Executor-only rule: one throwaway `python3 -c "print('skip')"` call was made while preparing a body write.
- Stay-inside-repository rule: one tool-output file under the harness's own shell-output directory outside the repository was read to view the truncated `ci pr comments` output (no credential/config/environment file was read).
- Subagent self-review rounds 1-3 were dispatched and reported no edits; no restarts/killed subagents beyond context resume at the checkpoint.

## 8. Build server

- Setup preflight: `ready`; all routed builds used mechanism `daemon_longpoll`; fallbacks/retries: none; killed jobs: none; `runtime_stamp_reason` absent in the landing-time resolve.
- Job history (all in the progress file): D1-D5 iteration jobs, targeted runs and mutation runs `defa64865a7a47acaeaeaf3ce85afa67` / `7c95a2957dda448d94885748c7d9c05c`; final successful gates `7207265af3c643828fe699a0ed0d0cec` (quality-gate at `6d2de5785`, 2189s, 35063 tests), `40af18234d7048aeaf6ac2027fe6535f` (verify -Pcoverage at `6d2de5785`, 1034s), `24dd7e94b40343c28fb2c20a103071d3` (quality-gate at `9a6d1626c`, 1670s, 35136 tests), `4651a701749248138e90f4732513a29b` (verify -Pcoverage at `9a6d1626c`, 1050s). The queue was heavily contended; no daemon bound expiry occurred on the final gates. One pre-existing load-sensitive test (`RuleTableStageTest.lineBreaksAreJudgedInTime`, 2 s preemptive bound) timed out once during an early quality-gate run and passed on all subsequent full runs.

## 9. Residue

- HMAC sidecar verification of `host-tools.json` remains with the machine host-tools store/assembly; `MachineHostTools.read` validates the closed shape (including ISO date-time `enrolled_at`) and each tool's recorded digest.
- The judged write set uses the standard `JobConfinementComposer`; the injected runner composer is not runtime-verified against an alternate composition.
- `helper_writable` runs after harness verification, so a changed executable's version probe can precede the refusal.
- Production assembly wiring of the new `ProfileWorkerEligibility` overload, `HarnessListings` host-tool input, `PathsStage.Setup` fields, `StageTask.environment()`, `IsolationStage.Setup.launchModel`, and the `StreamFacts` reader populating `StageFacts.servedModels` is owed outside (`doc/plans/owed-outside.adoc` rows added, including the `StreamFacts` row in `4bdb8116d`).
- PR #1393 merged through the merge queue as commit `49f96b9bd427b7170d279a461b9867af70ec1d37`; worktree removed cleanly, branch refs pruned, main checkout switched and pulled to the merge commit; `cleanup_owed=false`.
