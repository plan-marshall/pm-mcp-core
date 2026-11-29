# Landing Analysis: PLAN-V2-193 — a worker's write set follows its role class and the main-checkout check holds only without confinement

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #653 (https://github.com/plan-marshall/pm-mcp-core/pull/653), merge `dd9fc0ab` (squash through the merge queue; 37 files, +1006/-109; plan-marshall lane), analysed on the forty-ninth run, 2026-11-29

> Landing record. Source: the plan's inbox messages `plan-v2-193-worker-write-set-main-checkout-guard-003` (landing; landing-facts present, `merge_state=merged`; `total_tokens=45187194`, `effort`, `unresolved_review_threads` and `review_body_findings_*` all `unknown`, see Metrics) and `-001`, `-002` (two candidate lessons, both about plan-marshall components, routed), read against git (`git diff dd9fc0ab^ dd9fc0ab`) by one read-only leaf (`execution-context-level-3`, R21) that was given the spec and the messages as data and ran no build. The orchestrator re-read at the line: `JobConfinementComposer.java:116-121,284-312`, `WorkerSupervisor.java:395-408`, `WorkerGradingHarness.java:190-202`, `doc/implementation-watch/job-runtime.adoc:210-222,412-415`, `OptionalAbsenceContractsTest.java:74-92`, `GitStageAndCommitPrimitiveFixtures.java:100-131` and a `git grep` for `expectScope(`, for `marshall/local/temp` and `PROJECT_TEMP`, and the launcher source in `pm-mcp-clients` (`pm-exec/.../LinuxConfinement.java:23`).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the composer takes the role class and the plan worktree | shipped as specified, with a carve-out the spec does not name | `JobConfinementComposer.forJob(..., roleClass, planWorktree, ...)` `:179-235`; `workerProjectWrites` `:253-277` (writer: plan worktree, `<root>/.marshall/local/temp`, `write_paths` entries that do not contain the root; read_only/zero_tool: only `write_paths` entries outside the root); `WorkerStart` carries `roleClass` and `@Nullable planWorktree`; `WorkerSupervisor.java:399-405` fills them; tests `JobConfinementComposerTest` `WorkerWriteSet`, `WorkerStartRecordsTest`, `WorkerSupervisorLaunchTest`, `JobEnvironmentComposerTest`; the system-temp omission and the `TMPDIR` rule (`JobConfinementComposer.java:200-203,289,305`, `JobEnvironmentComposer`) are the operator's decision in the run, documented in ADR `runtime-job/020` |
| D2 the main-checkout check holds only without confinement | shipped as specified, documents and tests only | `FootprintBoundary` and `CommitSite` Javadoc, `GitStageAndCommitPrimitive`, `status.schema.json` `entry_baseline`, the provider-git guide, ADR `provider-git-primitive/012`; the condition itself lives in the assembly `CommitSite`, as the spec's hypothesis said |
| D3 documentation and ADRs | shipped, plus passages the spec did not list | ADRs `runtime-job/020` and `provider-git-primitive/012` new; ADRs 014, 006 and 019 amended (019 not listed); `runtime-job.adoc:350-375`, `package-info.java:67-72`, Traceability, the watch |

## Three-Layer Analysis

### Layer 1 — Specified

All three deliverables hold. Spec inconsistencies: the spec never mentions the system-temp carve-out or `TMPDIR`; the lane edited `job-runtime/02` itself (`:20,46,220`), `harness-profiles/01` and `filesystem-layout/02`, and the pull request text says the specification "already states" the role set (true for the role set, not for the carve-out); `job-runtime/02:18` says "a change in the main checkout is therefore never a worker's" while `:19` and the code (`:270`) keep `write_paths` entries inside the root for writers (ADRs 020 and 012 name the residual); `job-runtime/02:220` says `TMPDIR` is "inside the Landlock write set" and the same row says a read_only/chat/zero_tool worker under `/tmp` keeps `TMPDIR=/tmp` with no writable temp (the rule and its exception disagree); `.marshall/local/temp` is a required grant with no stated creator.

### Layer 2 — Implemented

37 files. Outside the spec's Expected Surface (the leaf counts twelve, the message says ten): `doc/implementation-watch/job-runtime.adoc`, `job-runtime/02-confinement-and-environment.adoc`, `harness-profiles/01-profile-schema.adoc`, `filesystem-layout/02-machine-runtime.adoc`, `pm-runtime/README.adoc`, `pm-provider-git/README.adoc`, ADR `runtime-job/019`, `runtime-worker.adoc`, `JobConfinement.java` (Javadoc), `JobEnvironmentComposer.java` (`TMPDIR`), `GitStageAndCommitPrimitive.java` (Javadoc), `ProbeWorkspace.java` (Javadoc), `WorkerSupervisorLaunchTest`. The message's rebase that was started and dropped is not visible: the merge commit has one parent (`2e0677bd`) and the PR's stat.

### Layer 3 — Correct

No major finding.

| Defect | File:line | Reading | Effect | Severity |
|--------|-----------|---------|--------|----------|
| L3-1 | `job-runtime.adoc:414`, `:213-236` | **re-read:** the watch still says "because `/tmp` is in every write set"; PM-WATCH-JOB-21 keeps its positive control "the same job writes into ... `/tmp`" (`:221-222`), false for a worker under `/tmp` | stale remnants of the superseded rule | minor |
| L3-2 | `JobConfinementComposer.java:67,117-118`, `SubprocessJobRunner.java` (the twin comment), `package-info.java:72` | **re-read:** `systemTemp` "inside the write set"; /tmp "in every job's write set"; "every other kind writes the project root" (`forProbe` does not) | stale or inexact comments | minor |
| L3-3 | `JobConfinementComposer.java:289-291`, `:119-121` | **re-read:** `projectUnderSystemTemp` compares `toAbsolutePath().normalize()` paths, not real paths: a symlinked project root (or system temp) makes it false while the launcher's inode-level rule still covers the project, so the whole project is writable for a worker; `standard()` hardcodes `/tmp`; neither alias is tested | a confinement gap through a symlink | minor |
| L3-4 | `WorkerGradingHarness.java:197-200`, `WorkerSupervisor.java:399-405` | **re-read:** a graded non-zero-tool worker starts with `PROJECT_CHECKOUT`; `planWorktree` is null unless the kind is `PLAN_WORKTREE`, so a graded writer-class role no longer writes its working directory (only `.marshall/local/temp` and `write_paths`); ADR 020 covers "a start in the project checkout", not grading | a behaviour change for graded writers; whether they must write is unknown | minor (owner question) |
| L3-5 | `WorkerSupervisor.java:403`, `LaunchComposer.java:83-85` | the supervisor keys on `request.workdirKind()`, the launch composer forces `JOB_PRIVATE` for zero_tool: a zero_tool request gets the job-private cwd as `planWorktree`; the composer ignores it for non-writers | harmless | info |
| L3-6 | `JobConfinementComposer.java:269`; `LinuxConfinement.java:23` (clients) | **re-read:** `<root>/.marshall/local/temp` is granted, nothing in this repository creates it (`git grep` finds the composer, docs and tests only); the launcher SKIPS a rule whose path cannot be opened ("only withholds access"), so a start is not refused, but a writer of a project under `/tmp` has `TMPDIR` pointing at a path that does not exist and is not writable | a writer of a `/tmp` project has no usable temp unless the directory exists | minor (cross-repository) |
| L3-7 | `GitStageAndCommitPrimitiveFixtures.java:125`; `FootprintBoundaryTest`; `WorkerSupervisorLaunchTest` | **re-read (first):** the five-argument `expectScope(..., mainCheckoutBreaches)` has no caller but the delegation at `:118` with `List.of()`: dead, and the primitive-level `Violated`-by-main-checkout path is not exercised; the leaf: `confinedPlanCommitIsWithin` and `unconfinedPlanCommitWithBreachIsViolated` repeat the existing tests (the judge is confinement-blind), and the first assertion of the new launch test is tautological (`WorkerStart` enforces the equality) | tests that guard nothing | minor |
| L3-8 | `OptionalAbsenceContractsTest.java:77-91` | **re-read:** literals ("role", "prompt", "token", "digest", "claude", "1.0.0", "frontier", `Path.of("/tmp/role")`, `"{}"`) are not marked as contracts; `WorkerStartRecordsTest.workerLaunch()` already builds a launch from generators; the assertion (`assertNull` of a value passed as null) is nearly vacuous | the known advisory | minor |
| L3-9 | `JobConfinementComposer.java:280-283` | both composers claim "one decision" but are built with their own `systemTemp`; nothing enforces they match; `JobEnvironmentComposer` tolerates a null role class where the confinement composer refuses it | drift is possible | info |
| L3-10 | ADR `runtime-job/020`, `provider-git-primitive/012` | both are dated 2026-11-27, the work finished 2026-11-29 | a date | info |
| L3-11 | ADR `runtime-job/020:87` | **re-read (the launcher):** the ADR says a launcher that cannot open a missing `.marshall/local/temp/` "refuses a writer's start"; `LinuxConfinement.java:23-26` and `addRule` `:77-81` of `pm-mcp-clients` (`bac0222a`) skip an unopenable path and only withhold access | a false sentence in the decision record | minor |

**Layer 3 verdict:** findings — 11 points (seven minor, four info). The question "can a worker whose project root lies under the system temp directory now write outside its role's set": it cannot write `systemTemp` through the grant (`:202-203`), the `/tmp`-containing `write_paths` entries are dropped for writers and non-writers (`:270,273`); the remaining reach is the documented residuals (writer `write_paths` inside the root, a trusted plan worktree below the root) and the symlink gap L3-3. Not shown by reading — every build, coverage, integration, Sonar and `-Ppre-commit` result, review rounds and thread counts, the `deliverables_met_with_residuals=1` record (the leaf's inference is D2, whose behaviour lives in the assembly; unverified), whether `pm-exec` accepts read-only paths outside the write set, the assembly's `CommitSite`, the sibling documentation repository and `pm-mcp-clients` specs for the old rule. No major finding, nothing reported at once.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | test data from the generators, literals only as contracts | deviates | L3-8 |
| CLAUDE.md Code Standards | no new hand-written fake; assertion messages 20-60 characters; `@NullMarked` | conforms | the sample read |
| Standing rule R19 | undeclared surface reported | conforms | the lane lists the ten files; the leaf counts twelve and a test |

## Metrics and Anomalies

- Harness claude, model `claude-sonnet-5-5`, `effort=unknown` (the stamp was absent), plugin `0.1.2184`, executor `0.1.2184`; `total_tokens=45187194` over `total_wall_seconds=123265`; `unresolved_review_threads`, `review_body_findings_total` and `_handled` are `unknown` because no lifecycle step records them (the pre-merge barrier found 0 pending pr-comment findings and complete required-bot participation; coderabbit participated, sourcery optional and quota-refused); `sonar_open_new_issues=0` (the sonar-roundtrip count of new-code issues; hotspots are not counted).
- The code review took six rounds (the operator granted rounds four to six), each finding a new passage that still stated the old rule (a45678, eb233c, 6ed2b2); a rebase onto the base was started at the branch-cleanup gate and dropped at the operator's request (queue route chosen).
- Retrospective (per the lane's lesson messages): finalize took 58 percent of the tokens, the code review fired 8 times and the functional review 9 times; all 24 `record-dispatch-boundary` rows are keyless and carry no context-load totals.
- Two advisories stand: the literal test data in `OptionalAbsenceContractsTest` (L3-8) and the freshness gate's `scope_cross_check: required_coverage_unknown` caveat.

## Routing and Merge Behavior

- Merge: through the merge queue as `dd9fc0ab`.
- Two candidate lessons, both about plan-marshall components (`plan-marshall:phase-6-finalize`, `plan-marshall:plan-marshall`), forwarded verbatim to the plan-marshall `lessons-routing` inbox as `pm-mcp-core-m2-m4-408` and `-409` (uncommitted in that ledger until its land): sweep the repository once for a superseded rule before the next review round; forward `--step-id` and the context-load totals on every dispatch-boundary row.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `#653`; `landing` `landings/PLAN-V2-193.md`; `plan_marshall_plan_id` `plan-v2-193-worker-write-set-main-checkout-guard`
- [x] the three messages archived
- [x] L3-1 to L3-3, L3-7 to L3-11 are carried by the staged cleanup plan PLAN-V2-226; L3-4 (graded writers) and L3-6 (the uncreated temp directory) are Open Defects for the operator, no plan owns them
- [x] the Decisions entry and the Open Defects written; resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- **Open, no decision (owner question for the next handle-open):** whether a graded writer-class role must write its working directory (L3-4); who creates `<root>/.marshall/local/temp` (L3-6: the assembly when it starts a worker, and a statement in `job-runtime/02`).
- **Owed outside this repository:** the assembly `CommitSite` condition of D2; the assembly's creation of the temp directory; the sibling documentation repository and `pm-mcp-clients` specs were not scanned for the old rule.
- **Staged:** PLAN-V2-226.
