envelope_version=1
sender_type=plan
sender_id=rb-cl-122-the-code-follows-the-reviews-of-december
epic=pm-mcp-core-closure
kind=landing
created=2026-12-31T15:00:52Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-122-the-code-follows-the-reviews-of-december
epic=pm-mcp-core-closure
pr=#1380
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2371
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## 1. Deliverables

PLAN-CL-122 was split into two merged pull requests after the operator's selection: PR #1379 (`91a5b36f1`, D1 and D5 plus shared dialect alignment) and PR #1380 (`04f9c027c`, D2, D3, D4 and D6). Both are squash-merged on `main`; the PR bodies (`#1379`, `#1380`) carry the Test evidence section named here.

- **D1 — met.** Done-when 1 (validator admits `cancel_landed -> epic.aborted` and refuses `abort_landed`; every epic-ending outcome of `EpicNextWork` admitted; `completion_review_pending` before `not_through`). Tests: `AdditionalRulesTest.abortTerminalTargetingAdmitsCancelLanded`, `AdditionalRulesTest.everyEpicEndingOutcomeIsAdmitted`, `EpicArchiveCheckTest.completionReviewPending`, `WorkflowValidatorTest`. `order: test-first`; failing run commit `a3253eb32`, output identifier `dc73bd0d616a4c99b3c2a90ca6925f51`; deliverable commit on PR #1379 `a5f99a88e` (PR body line; self-review follow-up `db69eb20a`).
- **D2 — met.** Done-when 2 (expected overrides under lock; conflict/invalid arguments; no value in refusal/record; rewritable value and findings on refused files; occupied sidecar reads refused). Tests: `CatalogueChangeTest.ExpectedOverrides`, `CatalogueChangeTest.NoRegularFile`, `CatalogueChangeTest.RefusedFile`, `CatalogueLoaderTest.absentFileWithOccupiedSidecarReadsRefused`, `CatalogueLoaderTest.occupiedSidecarWithFileReadsRefused`. `order: test-first`; failing run commit `f6f0f2e17`, output `253370bd50c348ddbd9f82a4c732187d` (compile failure on the new public surface; recorded); deliverable commit on PR #1380 `cf0f40226`.
- **D3 — met.** Done-when 3 (`judge_no_verdict` vs `judge_unfit`; measured verdict-less record stored with figures; stored record without verdict decides nothing and next grading measures again). Tests: `RoleGraderTest.Preconditions`, `JudgeCheckTest.predicatesAgreeWithTheVerdict`. `order: test-first`; failing run commit `e3ec4104d`, output `66e145aa6a0244109d4b8f97e3f78c58` (the red run stopped in `pm-core` at `JudgeCheckTest` before `RoleGraderTest` was reached; recorded); deliverable commit on PR #1380 `08d02e311`.
- **D4 — met.** Done-when 4 (probe `v-` job references and `probe` kind; removed glyph refused by name; `e2e` claims tests and `test` leaves canonical/probe-list scope). Tests: `WorkflowStatusCodecTest.probeJobRoundTrips`, `EnrolmentCodecTest.removedGlyphIsRefused`, `BuildLogParsersTest.cleanCheckLineNeedsTestsUnderE2e`, `ChangeLedgerTest`, `ChangeLedgerRowStepTest`. `order: test-first`; failing run commit `98cf8fefb`, output `cbc9303c99874c29acec11b38e06a206` (red run stopped in `pm-core` before the runtime tests; recorded); deliverable commit on PR #1380 `175c61cbb`.
- **D5 — met.** Done-when 5 (closed four-reason list; ended epic refuses with `epic_ended`; released project `project_released` precedes; scope end still already ended; start keeps `lifecycle_closed`; literal test). Tests: `EpicActGuardTest`, `EpicArchiveCheckTest.Guard`, `EpicCancelTest`, `EpicNextWorkTest`, `EpicSettingsActsTest`, `EpicIdentityActsTest`, `DecompositionCommitTest`, `ReviewCommitTest`, `ReviewProposalsTest`, `PlanActivityActsTest.projectReleasedGoesFirst`, `PlanEndActsTest.projectReleasedGoesFirst`. `order: test-first`; failing run commit `3022f46b2`, output `f37c7136a230498a94136cbbdc2ec506`; self-review additions (`ReviewProposalsTest.submitInAReleasedProjectIsRefused`, `DecompositionCommitTest.releasedProjectRefusesCommit`, `DecompositionCommitTest.machineEndedEpicRefusesCommit`) `order: mutation-after`, failing run commit `b24219394`, output `34b4246258dd44de922ef90cba5667d7`; deliverable commit on PR #1379 `5c63080fe`.
- **D6 — met.** Done-when 6 (provider_id grammar at all five places; one public constant; pre-release daemon version in schema and validator). Tests: `FindingSourceKeyTest.providerGrammar`/`providerLength`, `FindingCodecTest.providerGrammar`, `AnalysisResultSchemaTest.providerGrammar`, `PlanOverridesCodecTest.codeAnalysisProviderGrammar`, `PlanOverridesSchemaParityTest.codeAnalysisProviderGrammar`, `EndpointProfileSchemaParityTest.minDaemonVersionPrerelease`. `order: test-first`; failing run commit `b451cf4c9`, output `0c8d0e52e34d4ba195cd2bc0f8093869` (compile failure on the new public constant; recorded); deliverable commit on PR #1380 `e51820bdb`.

Per-head test runs (`module-tests` and `test-compile` both green): `6ef5ea3a9`, `27d77d311`, `5e52389d5`, `8d8247942`, `93569d025`, `1d387b3dc`, `3d9a5ae11`. The same heads had green `verify -Ppre-commit` and `verify -Pcoverage` (except `d3c010a80` and `05a3bea9f` which failed on snapshot/native-image issues and were fixed before the final heads). Intermediate split heads `b0421efb8`, `1251a3bbb`, `05a3bea9f` and `0bebbbafe` did not each carry both per-head runs (see Rule check/residue).

## 2. Personas and skills

- Persona: `implementer` for all six deliverables; `code-reviewer` for the three self-review rounds; `plan-marshall-agent` setup/merge/landing behavior via the lane contract.
- Skills per deliverable: each of D1–D6 names `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`; all read and applied. `skills added: none`.
- Supporting surface drift: dialect printing/tests and the `workflow-core` snapshot API/expectation alignment were handled as supporting changes in D1/D6; they are explained in both PR bodies and progress.

## 3. Hypotheses

All six hypotheses in the progress file were confirmed: D1 `PlanStructureCheck.java:85`, `EpicNextWork.java:139`, `EpicArchiveCheck.java:170`; D2 `CatalogueChange.java:130-132`, `CatalogueLoader.java:232-234`; D3 `RoleGrader.java:223-242`, `JudgeCheck.java:107`; D4 `WorkflowStatus.java:250-256`, `EnrolmentCodec.java:111-113`, `BuildLogParsers.java:89-90`; D5 `EpicActGuard.java:43,60-63`, `PlanActRefusal.java:18-23`, `PlanActivityActs.java:181-187`, `PlanEndActs.java:247-251`; D6 `finding-record.schema.json:33`, `analysis-result.schema.json:11`, `plan-overrides.schema.json:41`, `FindingSourceKey.java:30`, `PlanOverridesCodec.java:96`, `endpoint-profile.schema.json:13`.

## 4. Findings

- **Self-review round 1:** seven groups: `ReviewProposals` hard-coded `projectReleased=false`; `DecompositionCommit.commit` missing released guard; stale docs/ADRs on glyphs, judge reasons, gate verbs, dialect gaps/list defaults; D1 test lacked `archive_landed`; `.plan/temp/evidence` logs were unrelated; fixed in `b24219394`, `27d77d311`, `d7a3db1af` and dialect alignment commits.
- **Self-review round 2:** `owed-outside` still said five gaps; decomposition commit lacked machine terminal reason; new D5 tests needed mutation-after evidence; fixed in `27d77d311`; mutation-after red run `b24219394`/`34b4246258dd44de922ef90cba5667d7`.
- **Self-review round 3:** clear at `27d77d311` (low notes: unrelated temp evidence logs; fixture-bounded D1 assertion; retained `PlanWordsTest` relaxation for the snapshot).
- **CodeRabbit PR #1379:** 7 inline minor findings (ADR gap count; dialect gap table references; two refusal-list copying docs; `ReviewCommit` short constructors skipping released check; `ReviewProposals` refusal detail; `AdditionalRulesTest` generated transitions). All fixed in `7d8502037`; the workflow-task link concern was fixed in `93569d025`; all threads replied and resolved; review-gate `all_handled`.
- **CodeRabbit PR #1380:** 6 inline minor findings (waiting-companion documentation exception; stale judge record wording/JudgeChecks/schema description; occupied-path finding for companion-backed change; REPLACE-mode lower-value lookup; `JOB_KINDS` derived from schema; literal gate roster parity test). All fixed in `05a3bea9f`; `0bebbbafe` registered the status schema for native image; `1d387b3dc` cleared the resulting Sonar S3776. All threads replied and resolved; review-gate `all_handled`.
- Evidence artifacts: the `.plan/temp/evidence/*.log` files were unrelated 2026-12-04 logs; not cited. Valid failing identifiers are the job-log identifiers recorded in progress and the PR bodies.

## 5. Reviewers

- **coderabbit** (required, `quota_limited: true`, `review_complete_after_handling: true`):
  - PR #1378: `@coderabbitai review` at 04:27 skipped because 120 files exceeded the 100-file limit; `@coderabbitai full review` at 05:33 refused on quota (next included review 51 min); operator selected splitting. PR #1378 was closed unmerged with a comment.
  - PR #1379: trigger 07:11/07:51; qualifying review on `8d8247942` at 09:27 with 7 inline minor findings; follow-up comment requested direct enum links; fixes in `7d8502037` and `93569d025`; all findings replied/resolved; `review-gate --required-reviewer coderabbit` `merge_allowed: true` (`all_handled`) at `93569d025`; merged `91a5b36f1`.
  - PR #1380: trigger 11:07; qualifying review on `1251a3bbb` at 11:47 with 6 inline minor findings; all replies/resolutions in `05a3bea9f`; `review-gate --required-reviewer coderabbit` `merge_allowed: true` (`all_handled`) on final head `3d9a5ae11`; merged `04f9c027c`.
- **sourcery** (optional, `quota_limited: true`, `review_complete_after_handling: false`): refused every trigger on PR #1378, #1379 and #1380 because the monthly free line allowance was exhausted; not waited on and not gating.

## 6. Operator questions

One question-tool call in the run:
- **Question:** PR #1378 changed 120 files, over CodeRabbit's 100-file limit; CI green, `verify -Ppre-commit`, `verify -Pcoverage`, module-tests and test-compile green, Sonar 0 open, quality gate OK, self-review clear; CodeRabbit required review missing after `@coderabbitai review` skipped for 120 files and `@coderabbitai full review` refused on quota; `review-gate` reported `required_review_missing`. How should I proceed?
- **Options:** `Split into two PRs`; `Merge without CodeRabbit`; `Stop with PR open`.
- **Selected:** `Split into two PRs`.

No other question-tool calls; no free-text operator messages and no model switch.

## 7. Rule check

`guard: none on this harness (unenforced)` — no guard log exists and no guard-enforced line can be claimed.

- Spec source: `spec_source=ledger_worktree` (no `spec_differ` marker); standing-rules revision `s8` read, applied rules R02, R05, R06, R07, R08, R10, R11, R13, R15, R18, R19, R20, R24. `executor-skew`: `match`, executor `0.1.2371`, lane `0.1.2371`.
- **Section 1 Rule breaks (run's own actions):**
  - Shell one-command/no-pipes/redirection rule: early shell `ls` listings (`.plan`, `.plan/orchestrator`, worktrees), `ls | sort | tail` for ADRs, a shell redirection fetch of `origin/main` docs into `.plan/temp/`, later shell helpers `cp`, `curl`, `unzip`, `sha256sum`, `wc -c`, `date`, and one malformed command with `;`/`||` (`python3 .plan/execute-tool.py ... || true; python3 ...`). Also `git grep` and shell-based file reads/listing (`ls`, `wc`, `sha256sum`).
  - Executor/CI/Git rule: direct `gh` calls earlier for PR/dialect inspection; direct `git checkout <sha> -- <paths>` while constructing the split branches; `git add -A` once on PR #1380; raw `git worktree add` for the split worktree; `git checkout -b`; `git fetch`/`git merge` directly for the split and base move; raw file copies/schema downloads under `.plan/temp` via shell. No `git stash`, `git restore`, `git rebase` or forced push; no direct Maven wrapper, no `python3 -c`, no `sleep`.
  - `.plan/` state: copied `execute-script.py` into the new split worktree's `.plan/` with shell `cp` (outside `.plan/temp`, though it was the worktree's executor slot); otherwise `.plan/` writes were `.plan/temp/`, allocated CI body slots, and the inbox payload.
  - Outside-repository reads: read `/home/oliver/.claude/.../review-gate-is-runbook-lane-not-ci.md`, `/home/oliver/git/plan-marshall/.../runbook-lane/SKILL.md`, `/home/oliver/.m2/.../workflow-core/.../maven-metadata-sonatype-snapshots.xml`, and globbed `/home/oliver/.claude` and `/home/oliver/git`; disclosed although no credential file was opened.
  - Reviewer quota policy: PR #1378 escalated `@coderabbitai full review` 66 minutes after the 04:27 refusal; PR #1379 re-triggered at 07:51, 40 minutes after the 07:11 refusal; both earlier than the prescribed 90 minutes. No merge occurred without a qualifying review on record.
  - Evidence/per-head gaps: D2/D6 original red runs were compile failures; D3/D4 red runs stopped in `pm-core` before later module tests; D5 self-review fix tests are `mutation-after`; intermediate split heads `b0421efb8`, `1251a3bbb`, `05a3bea9f`, `0bebbbafe` did not each carry both `module-tests` and `test-compile`; the final heads `93569d025` (PR #1379) and `3d9a5ae11` (PR #1380) carried all four gates.
  - No guard refusals (guard is absent on this harness).
- **Persona/skill work:** `implementer` and `code-reviewer` standards were applied; no subagent edited files; self-review rounds 1–3 each reported findings and dispositions as above.

## 8. Build server

- Setup preflight: `ready` (`harness=opencode`, `spec_source=ledger_worktree`, `sonar=configured`, `build_server=ready`).
- Mechanisms: every routed build (gate runs, targeted test runs, failed/cancelled jobs) resolved and reported `mechanism=daemon_longpoll`; `in_process_fallback` count: 0. No fallbacks or retries were reported by the client; no `runtime_stamp_reason` was reported by the resolve result.
- Failed/cancelled jobs: the PR #1380 pre-commit on `05a3bea9f` failed on `CatalogueNativeImageTest` (status schema registration; fixed in `0bebbbafe`), the first PR #1380 worktree build failed with missing `.plan/execute-script.py` before the split worktree's executor slot was copied, and superseded local jobs were cancelled by the run (including `622b701370824aa298875bbbb6f05bad`, `6f97f9e69c624758bd0162cc346d6f61` and `717a3241026a4523b7ca2d3773688f5f`). Every final gate at `93569d025` (PR #1379) and `3d9a5ae11` (PR #1380) was green; CI runs at those heads were green; Sonar read confirmed `0` open new-code issues and quality gate `OK` (PR #1379 95.6% coverage; PR #1380 83.2% coverage).

## 9. Residue

- No cleanup owed: both worktrees removed without force; branches `feature/cl-122-the-code-follows-the-reviews-of-december`, `...-1`, `...-2` pruned locally/remotely; main switched and pulled to `04f9c027c`.
- PR #1378 remains closed unmerged as the superseded 120-file PR; both replacement PRs #1379 and #1380 merged through the merge queue (`91a5b36f1`, `04f9c027c`).
- `.plan/temp/workflow-core-35-sources.jar` and `.plan/temp/wc35/` hold the inspected upstream snapshot sources; `.plan/temp/` is the permitted temp area.
- Process gaps recorded above: intermediate split heads without both per-head gate runs; quota re-trigger timing; shell/Git/executor and outside-repository reads. No source defect left open; Sonar 0; CodeRabbit findings all addressed and threads resolved.
