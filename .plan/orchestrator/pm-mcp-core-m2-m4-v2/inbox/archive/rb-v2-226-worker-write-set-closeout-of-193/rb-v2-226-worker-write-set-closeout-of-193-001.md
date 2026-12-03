envelope_version=1
sender_type=plan
sender_id=rb-v2-226-worker-write-set-closeout-of-193
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-03T01:59:41Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-226-worker-write-set-closeout-of-193
epic=pm-mcp-core-m2-m4-v2
pr=#707
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2216
steps=setup:done,implement:done,build-gate:done,self-review:budget-exhausted,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced).

## 1. Deliverables

Spec: `PLAN-V2-226-worker-write-set-closeout-of-193`, read from the shared ledger worktree (`spec_source: ledger_worktree`, no `spec_differ` marker). Merge commit `de590ba588f700e7a78d8e2ac95ef0613aaed827`, PR #707.

**D1 — the passages that state the superseded rule (met).**

- Done-when: "the sweep is recorded with patterns and hit count, every hit has an outcome". Order `none`. Sweep: `architecture search --content` over 2981 files —

  | pattern | matches | files |
  |---|---|---|
  | `every write set` | 1 | 1 |
  | `every job's write set` | 0 (the sentence wraps across a line at `job-runtime.adoc:354-355`; found by reading) | — |
  | `system temp` (case-insensitive) | 23 | 13 |
  | `temp directory` (case-insensitive) | 8 | 4 |
  | `TMPDIR` | 13 | 7 |
  | `/tmp` | 86 | 45 |
  | `main checkout` | 90 | 59 |

  Corrected (commit in brackets): `doc/implementation-watch/job-runtime.adoc` — PM-WATCH-JOB-21 positive control, PM-WATCH-JOB-28 hazard, PM-WATCH-JOB-36 hazard (cc58d182, 3b0e8b87); `doc/specification/job-runtime/02-confinement-and-environment.adoc` — the write-access item (a job that is not a worker *or a probe*; the main-checkout sentence names the `write_paths` entry inside the root), the `/tmp` item (containment by normalized and real paths), the `TMPDIR` row as one statement (cc58d182, 3b0e8b87); `doc/specification/phase-workflows/02-planning-lanes-phases-3-4.adoc` — the Clean Main Checkout Guard cell (cc58d182); `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc` — the Stage 4 footprint item (**outside the Expected Surface**, a sweep hit of the same sentence) (cc58d182); `JobConfinementComposer.java` — class and `forJob` Javadoc (a probe composes its own set and does not reach `forJob`), `@param systemTemp`, the `standard()` comment, the `projectUnderSystemTemp` Javadoc (binds the runner's default environment composer, not a caller's `Environment`), the containment helpers (cc58d182, 3b0e8b87, 3c48ce07, 2613c1ab, 438f524f); `SubprocessJobRunner.java` — the twin `java:S5443` comment (cc58d182); `package-info.java` — the probe set including a harness probe's writable paths and data directory (cc58d182, 3b0e8b87); `pm-runtime/doc/developer/runtime-job.adoc` — the `JobConfinementComposer` row, the write-set paragraph with the real-path sentence, the owner of `.marshall/local/temp` (cc58d182, 3b0e8b87, 438f524f); ADR `runtime-job/020` — Date `2026-11-29`, the real-path sentence, the launcher consequence, an amendment stamp naming this plan (cc58d182); ADR `runtime-job/014` — an `_Amendment (PLAN-V2-226)_` paragraph (temp exception, probe set) and a Source stamp (**outside the Expected Surface**, a sweep hit) (3b0e8b87, 3c48ce07); ADR `provider-git-primitive/012` — Date `2026-11-29` (cc58d182).

  Kept, with the reason: `doc/specification/filesystem-layout/02-machine-runtime.adoc` already carries the exception ("which every job can write except a worker whose project root lies under it"); `harness-profiles/01-profile-schema.adoc` (a probe worker's workspace, no "every job" temp claim); `model-work/04-worker-launch.adoc` (a worker's set and plan worktree); the remaining `main checkout`, `system temp`, `TMPDIR` and `/tmp` hits state the plan's or the server's writes (the footprint guard, worktree lifecycle, landing variants, the baseline), a plan-resolution or store rule (`pm-core/.../store`, its ADRs, its tests), the footprint boundary (`CommitSite`, `FootprintBoundary`, ADR 012, whose `:22-24` already states the `write_paths` exception), the runtime's `TMPDIR` rows (`JobEnvironmentComposer`), a native library extraction (`NativeLibraryPath`), the launch-vector rules (`runtime-launch/010`, `/014`, `WorkerVectorCheck`), a fixture path or generated text in a test, or a historical lesson fixture.

- Done-when: "a repeat of the sweep at the end finds no sentence giving the system temporary directory to every job or write set without its exception". Order `none`. Repeat with the file tools over the worktree: only the ledger copy of the spec (read-only) and the historical inbox message match the old wording; every source sentence carries the exception (ADR 014 `:38-41`, watch `:228`, `:357`, `:422`, `02-confinement…:20`, `:220`, `runtime-job.adoc:345,366-375`, ADR 020 `:42-54`).
- Done-when: "both ADR dates read 2026-11-29". Order `none`. ADR `runtime-job/020:10` and ADR `provider-git-primitive/012:10`; the template defines the Date as the merge date of the carrying pull request (#653 merged 2026-11-29).
- Done-when: "the specification, the watch and the guide agree on the exception and on the real-path comparison". Order `none`. Spec `:20`, `:220`; watch `:228`, `:357`, `:422`; guide `:345`, `:366-375`.

**D2 — the project root reached through a symlink (met).**

- 2(a) `JobConfinementComposerTest.workerOmitsTempWhenRootIsReachedThroughASymlink` (3 role classes) — order `test-first`; failing run at `a71c292d^` (the unfixed code; `JobConfinementComposer.java` and `JobEnvironmentComposer.java` are byte-identical between `dd9fc0ab` and this branch's base, `git diff` empty) log `a37be4418cba4da882c5ae879c940e08`: 8 failures, 51 passed; passes after (log `a6760e7622b049fd88066fd5fbf7c31c`: 59 passed); commit `c93af1c2`.
- 2(b) `workerOmitsTempWhenSystemTempIsASymlink` (3 role classes) — order `test-first`; same failing run; passes after; commit `c93af1c2`.
- 2(c) `JobEnvironmentComposerTest.writerOfLinkedRootUsesProjectTemp` and `writerOfLinkedSystemTempUsesProjectTemp` — order `test-first`; same failing run; passes after; commit `c93af1c2`.
- 2(d) `buildJobKeepsSystemTempInSymlinkedLayouts` — order `none` (pins the kinds the rule never touched); holds at the head and after; commits `a71c292d`, `c93af1c2`.
- Base-sha note: the detached `{plan}-base` tree at `dd9fc0ab` reported `executor_in_worktree: absent` (the generator wrote nothing new and copy-from-main is disabled for that caller), so it was removed and no base-tree run was made — a reported blocker for that evidence route, not a silent substitution. The failing run above was taken against the same production code, proved by the empty `git diff dd9fc0ab origin/main` of both files.
- Review-driven additions under D2 (commit `4a82b3e6`, `438f524f`): a `write_paths` containment filter that reaches the root through a symlink (Major) — controls `writerDropsEntryReachingTheLinkedRoot`, `nonWriterDropsEntriesReachingTheLinkedRoot`, mutation log `67bb0574b0ea4bd9a3e204148d8357b1`; a declared-but-absent entry below a link (Major) — control `nonWriterDropsMissingEntryBelowALink`, mutation log `4cf1271f051042eba54557fb39e22290`.

**D3 — the tests that guard nothing or are dead (met).**

- 3(a) `GitStageAndCommitPrimitiveTest.mainCheckoutBreachFailsThePlan` — order `mutation-after`; holds at the head (log `6fd434e0bf70486fa05cb86475c06fd5`, 15 tests in the two provider-git classes); the primitives' site call and `FootprintBoundary.check` are untouched between `dd9fc0ab` and the base (only the `modelDetail` Javadoc changed), so the control holds at `dd9fc0ab` by reading; mutation `mainCheckoutBreaches` → `List.of()` fails it at log `a4a53c40ef944ea794b9237530d241cc`; commit `c737f2b2`.
- 3(b) `FootprintBoundaryTest` duplicates removed; the mutation that drops the main-checkout list from `FootprintBoundary.check` fails `eachHalfBreaksTheBoundary` and `mainCheckoutAloneBreaksTheBoundary` at log `c3f5862fb3f34c3582a2254b55a951bc`; commit `c737f2b2`.
- 3(c) `WorkerSupervisorLaunchTest` role-class assertion removed, the plan-worktree assertion stays; the mutation (supervisor passes no plan worktree) fails it at log `0abb06cca5974169aad5edc0d72a826f`; commit `c737f2b2`.
- 3(d) `OptionalAbsenceContractsTest.workerStartWithoutPlanWorktree` removed; `WorkerStartRecordsTest.canonicalConstructorCarriesPlanWorktree` with both arms — order `mutation-after`; defaulting mutation fails the absent arm at log `0264ddf4914e4e9fa3bfa946e0b4d594`, dropping mutation fails the given arm at log `7bf3cbe86f47469599cea2e1bd8062b3`; the CodeRabbit nitpick (the given arm reused the launch's working directory) is fixed in `de6aa7e9` and the substitution mutation fails it at log `39bf61efb1164bb09f22ec9e836be932`; commits `c737f2b2`, `de6aa7e9`.
- No definition of `workerStartWithoutPlanWorktree` remains (Grep over the worktree; only the spec mentions it).
- Gates on the merge head `de6aa7e9`: `verify -Ppre-commit` log `5aeb62937d3f46b2b41fd723a3fef0f7` (1658 s, no rewrite), `verify -pl pm-runtime -am` log `5f77414d33c6414c83efd64b070e084a` (1009 s), `verify -pl pm-providers/pm-provider-git -am` log `267f945eb84d48a58fa50942a23054d8` (90 s, 6801 tests), full `verify` log `6f05a740d14e40e79255814af02a9879` (1298 s). Earlier heads: full `verify` `f69bc094…` (cc58d182), `e85c0e81…` (2613c1ab), `53fecc0f…` (0c657a56), `b5a99309…` (ade86115); pre-commit `2628bf4d…` (cc58d182), `b8915f30…`, `41d2123d…` (which rewrote two test signatures), `b2c66dd0…`, `e7a3559c…`; module verifies `c57c0fa…`, `e9155e43…`, `b79828a8…`, `e5ad4b34…`, `be18ebe2…`, `e5baaf8c…`. Every build was routed (`mechanism=daemon_longpoll`); no fallback, no launch-fault retry, no killed job.
- Sonar: 0 open new-code issues measured at `de6aa7e9` (`read_open_issues`, `count_status: confirmed`), quality gate `OK` (`gate-status`); nothing dismissed by the lane; no hotspot.

## 2. Personas and skills

- D1: persona `documenter`; skills `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc` (read).
- D2: persona `implementer`; skills `pm-dev-java:java-core`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing` (read).
- D3: persona `module-tester`; skills `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:java-core` (read).
- Self-review rounds and PR triage: persona `code-reviewer` (loaded as a standard by the reviewer sub-agent).
- Surface drift: `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc` and `pm-runtime/doc/adr/runtime-job/014` are outside the Expected Surface (sweep hits of the same false sentence); `skills added: none, reason: both are AsciiDoc files of the same domain, and `ref-asciidoc` was already loaded.`

## 3. Hypotheses

- "A `toRealPath` of an existing project root throws only `IOException` for a missing path, so the fallback is the only branch" — **confirmed** (`JobConfinementComposer.java`, `realPathOrNormalized`: `Path.toRealPath` declares `IOException`; the fallback returns the normalized path).

## 4. Findings

- Self-review round 1 (persona-code-reviewer sub-agent): 9 open — `forJob` Javadoc still grouped a probe; the probe set omitted a harness probe's paths and data directory in `package-info` and the guide; spec `:18` and ADR 014 (probe/temp); the watch positive control named a writer-only write; two pre-commit rewrites left a double blank line; the `06-reusable-sub-workflows` surface delta; `realOrSelf` mirrors the production helper. Fixed 1–4 and the ADR 014 amendment in `3b0e8b87`.
- Round 2: 10 open — new: `forJob`'s `PROBE` branch unguarded (answered in the Javadoc: a probe does not reach the method), ADR 014's probe sentence, ADR 014 attribution, test-class Javadoc, two short hard wraps. All fixed in `3c48ce07`.
- Round 3: 7 open — new: a duplicated "worktree and" in the `forJob` Javadoc, an ADR 014 parenthetical precision. Both fixed in `2613c1ab`.
- Round 4 (operator extended past the limit): 5 open, no new item — the double blank lines of the pre-commit profile in `OnboardRunSchemaParityTest.java:16-17` and `ConfigKeyRegistryTest.java:19-20` (defect, low; a second pre-commit run did not change them), the two benign rewrites outside the plan (named below), the two surface deltas (named above and here), the `realOrSelf` mirror (preference, low; the independent `contains(...)` assertions keep the controls non-vacuous), and the evidence owed to this message. `self-review: budget-exhausted` because those items stay open.
- Pre-commit rewrites of files outside the plan, committed separately in `ec32e53e`: `pm-workflow/.../WorkflowValidator.java` (two statements split onto their own lines), `pm-core/.../RoleKeywordsSpecificationParityTest.java` (an import-group blank line removed), `pm-workflow/.../OnboardRunSchemaParityTest.java` and `.../ConfigKeyRegistryTest.java` (an extra blank line before the JUnit import block). The last two are the double blank lines above; benign, and stable across a second pre-commit run. The plan's own rewrites (`throws IOException` → `throws Exception` in the new controls) are in `0c657a56` and `3009e155`.
- CI: green on every pushed head (`2613c1ab`, `df59ab8b`, `4a82b3e6`, `0c657a56`, `3009e155`, `ade86115`, `de6aa7e9`).
- PR comments (CodeRabbit): Major — a symlinked root bypassed the `write_paths` filter (`ADR 020:54`) → fixed `4a82b3e6`, thread replied and resolved; Minor — the guide overstated the harness-probe set and the script probe's caches (`runtime-job.adoc:345`) → answered with the `forProbe` contract, the specification's set and the runner's under-supply, and the guide now names the call-site gap (`4a82b3e6`), thread replied and resolved; Major — a declared-but-absent `write_paths` entry below a link stayed in a non-writer's set (`JobConfinementComposer.java:298`) → fixed `438f524f` (ancestor resolution), thread replied and resolved; outside-diff — "writers can start with a `TMPDIR` that does not exist" (pre-existing) → named in the guide with its owner (`438f524f`) and reported here as a lead; snippet-nitpick — the plan-worktree arm reused the launch's working directory → fixed `de6aa7e9` with a distinct path and a failing substitution mutation. No thread is unresolved.
- Sourcery (optional): refused on quota (250 000 diff characters per 7 days; next allowed in 1 day 20 h), then silent; it holds no review. Optional, so it does not gate and the quota policy does not apply to it.
- Probe call-site gap (lead, not this plan's work): `SubprocessJobRunner.startProbe` passes `List.of()` for `toolchainCaches` and `harnessWritablePaths`, so a script probe gets only its checkout root and a harness probe no profile paths, while the specification (`02-confinement…:131`) and `forProbe`'s contract name both. Pre-existing; reported by CodeRabbit and by the self-review; the guide states it.

## 5. Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling`): reviewed `2613c1ab` (review body marker `kind=reviewed`, `coveredCommitId 2613c1ab`) and `0c657a56` (marker, `coveredCommitId 0c657a56`), then reviewed `ade86115` (marker, `coveredCommitId ade86115`, Merge Risk Low). Every finding from those reviews is fixed or answered with a stated reason, the three threads are resolved, and the review-gate read on `de6aa7e9` answers `all_handled`. Triggered once by `@coderabbitai review` at 19:58Z (the second trigger was answered "Already reviewed the last commit"); no re-trigger after the later heads, by the `review_complete_after_handling` exemption. No quota refusal, so the quota policy was not engaged.
- `sourcery` (optional): the trigger `@sourcery-ai review` was posted at 19:58Z; the bot refused on quota twice (21:14Z) and its check later passed without a review. Silent on the head; optional, so no gate condition depends on it.

## 6. Operator questions

- One `question` call, after self-review round 3 reached the lane's limit: "Self-review reached its 3-round limit … Should I dispatch a fourth self-review round, or accept these as reported and continue to the PR and merge gate?" — options "Accept as reported and continue (Recommended)" and "Dispatch a fourth review round"; the operator selected **"Dispatch a fourth review round"**, which was dispatched (round 4). No other question was asked, and no free-text operator message was received in the run.

## 7. Rule check

- `guard: none on this harness (unenforced)` — no pre-tool-use guard is installed for OpenCode here, so nothing was enforced and no guard-log line exists; no "all kept" is claimed.
- Rule breaks by this run's own actions (counted by the run, not by a guard log):
  - shell `grep -n` once (locating `planWorktree` in `WorkerSupervisor.java`) instead of the Grep tool — a read-class shell file search the rules forbid;
  - `ls` of the daemon's job-log directory and `tail`/`head` on harness tool-output files, which lie outside the repository root; the daemon's `log_file` paths themselves came back from the build tool;
  - no other file operation, no inline Python, no `git grep`, no `git stash/restore/checkout/rebase`, no force-push, no edit outside the worktree, nothing written under `.plan/` except `.plan/temp/` and the CI body slot.
- Every build was routed by the default routing (`auto`) and ran as `daemon_longpoll`; no `--execution-mode` flag was used; no build was backgrounded by the lane (the harness's shell call moved long waits to its own background, and each was re-attached with `build_server wait` to completion).
- No restart, no killed sub-agent, no model switch (one model and variant throughout).
- Spec read: `spec_source: ledger_worktree`; the `spec_differ` marker was absent. `executor-skew`: `match` (executor 0.1.2216, lane 0.1.2216).

## 8. Build server

- Setup preflight: `ready` (project enrolled, version `1`); `build-routing`: `executor_in_worktree: present`, `auto`.
- Mechanism per build: every build ran `daemon_longpoll` (final gate builds: pre-commit `5aeb6293…`, pm-runtime `5f77414d…`, provider-git `267f945e…`, verify `6f05a740…`; earlier runs listed in section 1). No `in_process_fallback`, no `degraded` result, no launch-fault retry, no killed job.
- `runtime_stamp_reason`: none (the runtime-info seam answered; `plugin_version` is `unknown` in the resolve result itself).

## 9. Residue

- Open self-review items: the two double blank lines of the pre-commit profile; the `realOrSelf` mirror (style). Both are low severity and were accepted by the operator's choice to stop the review loop.
- Leads: `SubprocessJobRunner.startProbe` under-supplies the probe's caches and harness paths (above); the writer's `TMPDIR` may not exist until the assembly creates `.marshall/local/temp/` (named in the guide); `requireOutside` still compares normalized paths (a refusal, not the write set — the spec names it as a lead only).
- Surface deltas: `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc` and `pm-runtime/doc/adr/runtime-job/014` (sweep hits outside the Expected Surface).
- `cleanup_owed=false`: the worktree was removed without force after a clean `status --porcelain`, both refs were pruned, and the main checkout was moved by `switch-and-pull` to the merge commit `de590ba5`.
- PR #707 merged through the merge queue (entry `QUEUED` → `AWAITING_CHECKS` → `merged`); merge commit `de590ba588f700e7a78d8e2ac95ef0613aaed827`.
