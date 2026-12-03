envelope_version=1
sender_type=plan
sender_id=rb-v2-205-test-statements-draws-and-pairs
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-03T07:42:51Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-205-test-statements-draws-and-pairs
epic=pm-mcp-core-m2-m4-v2
pr=#709
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2216
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-V2-205 — landing

Standing rules read: **r7**; applicable ids R05, R06, R14, R16, R19, R20 (R21 binds the orchestrator only). Merge commit `ad349079964d8ebec953da90b1db0ca814da454c` (#709), landed through the merge queue on top of `9f26cdea`; the branch also carried the `origin/main` merge at `636835dd`.

## 1. Deliverables

| # | Done-when | Verdict | order | test / failing run | commit |
|---|---|---|---|---|---|
| 1 | Per-class table before/after with its counting command, all 26 statement files | **met** | `none` | command in the PR body; 26 classes before and after, 3 statements qualified | `6bb7f321`, body |
| 2 | Each statement true per datum; literals drawn | **met** | `none` | `WorkerSupervisorLaunchTest`, `WorkerDrainParticipantTest`, `ActivityEventMapperTest`, `DbusConnectionTest` name their draws; `EnrolmentFileCheckTest` draws its names/user; `WorkerGenerationContractTest` uses `RuntimeGenerators.queueTaskIds()` | `6bb7f321`, `377d9b0e` |
| 3 | Controllers draw or lose the annotation; static and instance draws under the seed | **met** | `none` | 8 annotations removed, `UnservedWantTest` draws inside the provider, 24 classes' instance draws and the named static draws moved; scratch `SeedReplayScratchTest` runs `fa85e987dd4740219aef178270378d57` and `236984b36a42450ca56cb71064b9b9a6` prove the replay behaviour | `324dbb7f`, `d15c635d`, `377d9b0e` |
| 4 | The pairs cannot be equal; a scratch mutation fails the paired test | **met** | `mutation-after` | `FileSecretStoreTest.replace` fails with `1eb758cca8144f74b88f8cd2adf55edf` (put keeps the first); `FileSecretStoreTest.project` fails with `31216d79a1894c5ca2ae6ab92e84fbd3` (resolution global-first) | `819db8bf` |
| 5 | The diagnostics restored, counted by the command, each failing with its diagnostic | **met** | `mutation-after` | 16 sites (`grep -c` command in the body); failing runs: `51d56c51fd8449dd8fe0ae476c1e4c2e`, `5bb683bcfb574cff8ac0dbb32c060c0f`, `2a802a6cf918480b96f579d26582e3d2`, `1febadda30d34388b8cd29fc9919a397`, `b8ebebaab00f4aa9bb4b2260b2682a90`, `3add5fabf0584206abad85c422c80c11`, `d3d6114278154f239967060da8f2d525`, `65ffb45609fe43ff926b2a3cb4cc0ded`, `788593f645ad4e7e9282a770eeca0c5b` | `c8948f8f`, `d15c635d` |
| — | Suites keep their test counts per class | **met** | `none` | no test method or factory row added or removed; `StalledScopeDetectorTest` 70, `WorkerGradingHarnessTest` 26, `UnservedWantTest` 16, `EnrolmentFileCheckTest` 24 | — |
| — | Build: pre-commit, verify, coverage, integration | **met** | `none` | `9250001c4d544567b811e90e84aad673` (pre-commit, 636835dd), `205a96fafe7f452bb75f77c0aebf0d69` (verify), `0ff076bba2024325961cef1bc1ef2139` (coverage), `2f018656d20d4f298f1219df433111df` (integration, 45 tests); earlier full set at 377d9b0e: `dab48af4a3ec448e93b5cba77e0b49d3`, `72d4a80a153045118a4578439bc0caa3`, `290e6f39ad734203ac2d2e4ae9c4805a`, `3415bb6a772745799b68a9fc3cb96b61` | — |
| — | Sonar read `0` at the head | **met** | `none` | `read_open_issues` at `636835dd`: `count_status: confirmed`, `open_issue_count: 0`, no hotspots; gate passed (`SonarCloud Code Analysis` SUCCESS) | — |

## 2. Personas and skills

- `persona-module-tester` for every deliverable (the spec's `Persona:` line), `persona-code-reviewer` for the two self-review rounds and the CodeRabbit triage.
- Domain skills per deliverable: `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, and `pm-dev-java:javadoc` for D2 (as declared). Read as standards: `junit-core`, `cui-testing`, `javadoc`, plus `java-core`/`java-null-safety` for the Java being touched. No surface drift: the four formatter files are not a module this plan changed by design and carried no domain skill.

## 3. Hypotheses

- **HYPOTHESIS "an instance-field draw is not reproduced by a `@GeneratorSeed` replay"** — **confirmed** at `a83c9eba` with the scratch `SeedReplayScratchTest`: with `@GeneratorSeed(2026L)` the instance-field draw differed between the two methods (`RWksUHDM` vs `RoAEAqzD`, failing run `fa85e987dd4740219aef178270378d57`) while the `@BeforeEach` draw replayed (`RuKIQDOl` both times, failing run `236984b36a42450ca56cb71064b9b9a6`; the test was removed after the run). The moved draws follow that result.
- The spec's cleanup-verified claim labels (26 statement files at `3ba79c4f`, the named statement/draw sites) were re-read at the head and held in substance; only line shifts. The four GitHub/GitLab OWNER sites are the settled contract of the static `@MockResponseConfig` paths (#312) and were dropped as such.
- D3's open edge: a static `@MethodSource` body runs before the per-test seed, so `UnservedWantTest`'s provider-body draw cannot be a seed-replay surface; its value cannot change the classification (any 40-hex id is accepted). Recorded as the reason in the PR body.

## 4. Findings

- Self-review round 1 (14 findings, `persona-code-reviewer`): F1 diagnostics put in the message slot (fixed: groups head with the diagnostic, messages restored, three allow-list entries removed); F2 `@MethodSource` vs `@BeforeEach` (fixed: local draw); F3 `@TempDir` under `PER_CLASS` (fixed: per-test parameter); F4 formatter surface (named, second gate run is a no-op); F5 residual instance draws (fixed: plan scope, four same-package classes, `CopyReconciler`); F6–F9, F11 fixed (comments, fixed-instant reason, dangling Javadoc, record with the rule as component, statement sentences). F10 recorded (GitHub/GitLab settled). F12–F14 accepted as reported (`assertAll(<detail>, …)` is the #612 form; punctuation carried through the validator; `JobLogTest` decision recorded).
- Self-review round 2 (one medium, five low): all fixed in `377d9b0e` except the recorded `UnservedWantTest` reason and the formatter files (named).
- CodeRabbit review at `377d9b0e`: one inline minor — `EnrolmentFileCheckTest` fixture names could collide. **Fixed** in `c4adacf8` (one drawn base with distinct suffixes), replied and resolved; rerun green (24 tests, `20da318f2cb243bb9ad91bcd163d7a7c`).
- Sourcery (optional): refused for size, `hard_quota` per PR (>150,000 diff chars); no findings.

## 5. Reviewers

| bot | state | head reviewed | history |
|---|---|---|---|
| coderabbit (required, quota-limited, review_complete_after_handling) | **reviewed** | `377d9b0e` (formal review `COMMENTED`, `final_review_risk_coverage` `kind=reviewed`, `coveredCommitId=377d9b0e`) | refused on quota at 00:06, 02:04 and 03:36; 90-minute waits between; escalated trigger `@coderabbitai full review` once; reviewed at 05:43. Its one finding fixed at `c4adacf8`, no re-trigger needed (review marked complete-after-handling) |
| sourcery (optional) | **refused** | — | `@sourcery-ai review` refused: "larger than the review limit of 150,000 diff characters" (hard quota, per PR) |

## 6. Operator questions

**None asked.** The reviewer quota was handled by the lane's policy (waits and the escalated trigger), not by an operator question; no rule would have had to bend.

## 7. Rule check

- `guard: none` on this harness — nothing enforced, so "all kept" is not claimed.
- Shell file operations the run issued that section 1 forbids (counted from the run's own actions): `ls`/`grep`/`sed` on files under `.plan/` and the build logs, several `git grep` calls for symbol searches, `grep -c` pipelines for the counting commands, and one `rm` of the scratch test. None changed a repository file except the intended `rm` of `.plan/temp`-external scratch test (inside the worktree test tree, then removed before any commit). No `git stash`, `git restore`, `git checkout --`, rebase or force-push; the only `git worktree remove` was the landing's own worktree.
- Sub-agents: two self-review dispatches (rounds 1 and 2); both were ended before the PR, no restart.
- Spec read: `spec_source: ledger_worktree`; no `spec_differ` marker. `executor-skew`: `match` (executor and lane `0.1.2216`).
- Commit trailers: every commit ends with the resolved trailer; the merge commit carries it too.

## 8. Build server

- Setup preflight: `ready` (worktree registered).
- Every build was routed: `mechanism=daemon_longpoll`; no `in_process_fallback`.
- One daemon bound expiry: the first `package` run hit the default 300s (`timeout_used_seconds: 300`, `timeout_source: default`, job `9fe6e247721c410fb4647fa63987012c`); it was recorded and re-submitted with `--timeout 2093`, which then passed. No `killed` job, no launch-fault retry.
- `runtime_stamp_reason`: none carried; `plugin_version` is `unknown` (the seam did not return it).

## 9. Residue

- Four files rewritten by `verify -Ppre-commit` (`RoleKeywordsSpecificationParityTest`, `WorkflowValidator`, `OnboardRunSchemaParityTest`, `ConfigKeyRegistryTest`) are formatter output on pre-existing drift; behaviour-neutral, committed as `a83c9eba`, reported as undeclared surface. `WorkflowValidator` is a production file reflowed only; a second gate run rewrote nothing.
- `JobLogTest` and the audit torn lines: decided, no change (ASCII lines without a line break; the torn shape is the contract).
- `EndpointFixtures`: statement already true (its generated digest is named), no change.
- `UnservedWantTest`: the provider-body draw is not seed-replayable by construction; recorded with its reason.
- Sourcery's per-PR size quota makes it unavailable for this diff; optional, so no gate effect.
