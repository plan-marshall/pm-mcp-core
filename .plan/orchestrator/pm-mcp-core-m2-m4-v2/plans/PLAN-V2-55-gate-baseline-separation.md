# PLAN-V2-55: Baseline separation of a red gate and the settlement step that stamps the gate's ledger row

epic: pm-mcp-core-m2-m4-v2
workstream: WS-07
origin: PLAN-139 of the epic pm-mcp-core-m2-m4

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-55-gate-baseline-separation.md` and is queued as one row file, `queue/PLAN-V2-55.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names:
> the emitted command is a one-line pointer and carries no brief, so every per-plan carry is
> authored here and the epic-wide rules are in `standing-rules.md`, read first.
> See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and
> hand-off contract.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`; from another repository: `/home/oliver/git/pm-mcp-core/.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md`). They bind this plan exactly as if they were written below, and a rule that is not named here does not apply. Say in your first progress note that you read them, with their revision (`r4`), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R01, R02, R03, R04, R05, R06, R07, R08, R09, R10, R11, R12, R13, R14, R16, R17, R18, R19, R20. Package bookkeeping (R01, R05): this plan is 7 of 7 plans of the package `build-parsers-and-gate-honesty` (`doc/plans/build-parsers-and-gate-honesty.adoc`). It deletes from the package file the bullets of _What_ and the _Done When_ paragraphs it delivers and drops its deliverables from the covered sections of the specification and watch items; the plan that delivers the last bullet removes the package's row from `doc/plans/README.adoc` and deletes the package file. The plans of the package edit different sections of the same documents; whichever merges second merges the base branch (the lane's step 7) before the merge gate. R14 and R16 apply: the plan changes `pm-runtime`. This is the last plan of the package: it removes the package's row from `doc/plans/README.adoc` and deletes the package file, and drops the package from every _Depends on_ cell that names it (none names it at `a8da4104`).

Plan parameters (the values the rules ask for):

- R06 — developer documentation: `pm-runtime/doc/developer/runtime-job.adoc` (extended); `pm-core/doc/developer/core-build.adoc` (extended); ADR directory: `pm-runtime/doc/adr/runtime-job/` and `pm-core/doc/adr/core-build/` (the next free numbers); layout: workstream WS-10.
- R12 — log message holder: `RuntimeLogMessages` (`PM_RUNTIME`) for `runtime.job`; `CoreLogMessages` (`PM_CORE`) for `core.build`; next free identifier of the level.

## Objective

Implement the fourth honesty check, baseline separation, and the settlement step that applies all five checks before a gate is marked `fresh` in `change-ledger.jsonl`, in the work package `build-parsers-and-gate-honesty`: a red gate is checked, by a server rule with no model judgment, for failures already present on the base; located diagnostics on both sides are `baseline`, a coverage threshold failure in a module the plan did not change is `baseline_debt`, an all-baseline red writes a `baseline_red` ledger row bound to the gate's `worktree_sha`, and a base result that cannot be obtained attributes every diagnostic to the plan. The provider's CI result on the base (the primary proof) needs the CI contract, which has no module: it is a declared interface here and its implementation is an open operator decision.

## Deliverables

1. **The verdict engine** (pure, `core.build`): the failure fingerprint (SHA-256 over class, kind, file and the normalised message, the same value as the failure envelope's `fingerprint`), the comparison of the plan's diagnostics with the base's by fingerprint into `baseline` and plan-caused, `baseline_debt` for a coverage failure in a module whose main sources the plan did not change (one non-blocking `info` finding per module, never fanned out), and the fail-closed rule: a base run or result that cannot be obtained or parsed attributes every diagnostic to the plan and says so in the gate's facts. Tests: all-baseline, mixed, none-baseline, unobtainable base, a fingerprint that differs by one normalised character.
2. **The proof sources.** `BaseResultSource`, an interface declared in `pm-core` with the provider's CI result of the same check on the merge base (or on the latest base-branch commit that contains it and has a result) as the primary proof; its implementation is the CI contract and is not built here. The fallback proof, a local build of the merge base in the plan's baseline scratch worktree (`.marshall/local/worktrees/baseline-<plan_id>-<sha12>`, detached, created with `git.worktree-add`, reused while the merge base is unchanged, replaced when it moves, removed when the plan leaves `finalize` or ends, clean before each reuse, a job that dirties it reported as dirtying the base and the worktree replaced): the lifecycle over `GitOperations` and a status check through a `git` job. Tests with a real temporary git repository for the lifecycle.
3. **The `baseline_red` row and the freshness rule.** The row (the kind `BASELINE_RED` and its `baseline` proof object exist in `ChangeLedgerRecord`) is written with the gate's `worktree_sha`, the merge base, the base commit, the proof source and the digest of the accepted diagnostics. The freshness gate does not exist in code yet (`ChangeLedger` only keeps the rows in order): build it as a pure rule over the ledger — a gate is `fresh` for a `gate_kind` when its latest row is a pass for the current `worktree_sha`, and a `baseline_red` row counts as a pass for that same `worktree_sha` only; the gate step completes `done` with `assurance_verdict: degraded`; both build jobs keep their own outcomes. Tests against the real `ChangeLedger`: a `baseline_red` row for another `worktree_sha` does not make a gate fresh.
4. **The settlement step `CHANGE_LEDGER_ROW`** (new class implementing `SettlementStep`, registered through the seam delivered by PLAN-V2-36 (`failed-unparsed-and-parser-wiring`)): applies the five checks of PLAN-V2-37 (`gate-honesty-facts`) and the verdict engine, persists `gate_facts` in the job record, and stamps the gate's `fresh` row or the `baseline_red` row. A red that is not provably baseline-only goes to the build or CI remediation policy (the routing is `remediation-units`; the step records the plan-caused remainder).
5. **Documentation and package close.** Extend the guides, the ADRs (the fail-closed attribution; the proof sources and the open CI contract), delete the implemented § Baseline Separation bullets and PM-WATCH-JOB-8, -17, -25 where covered, and close the package: remove the row of `build-parsers-and-gate-honesty` from `doc/plans/README.adoc`, delete its package file, and drop it from every _Depends on_ cell that names it.

**Done when:** A failure present on the base with the same fingerprint is `baseline` and, for coverage, one `baseline_debt` finding per module; the all-baseline red writes its `baseline_red` row for the same `worktree_sha` only and completes `done` with `assurance_verdict: degraded`; a red that is not provably baseline-only is plan-caused; a base run or result that cannot be obtained attributes every diagnostic to the plan and says so; the baseline worktree is reused while the merge base is unchanged, replaced when it moves and when it is dirty, and removed at the end of the plan; a formatter that rewrites committed files there is reported as dirtying the base; the package row is gone from the index and the package file is deleted. **Sonar:** the SonarCloud search of the pull request (`pullRequest=<N>&resolved=false`) lists no open issue other than one dismissed with its reason, and its quality gate is green, before the pull request is reported ready. **Build:** `verify -Ppre-commit` (its rewrites reviewed and committed), then `verify` of every module the plan changes (`pm-core`, `pm-runtime`; where a full run does not finish inside the host's bound, the targeted `-Dtest` runs of the changed classes and the per-module run, each reported in the pull request body), `verify -Pcoverage` and the integration tests of every changed module with tests (`verify -Pintegration-tests -pl <module> -am`, only on `pm-core` and `pm-runtime`; here: `pm-core`, `pm-runtime`) are green. **Links:** run the links check (R17) from the main checkout against the documentation checkout at its `origin/main` (`git -C ../plan-marshall-documentation fetch origin main`, then `trace.py` over a checkout of that revision, or fast-forward the sibling first): a `BROKEN LINKS` count that names an item deleted in the sibling is the sibling's own links, not a defect of this change.

**Trace starting set** (the requirements, use cases and roadmap live in `../plan-marshall-documentation`; the specifications and watch documents of the engine in this repository, `doc/specification/` and `doc/implementation-watch/`):

- Requirements: PM-SVC-1, PM-EXEC-6
- Specification: `doc/specification/job-runtime/03-parsers-and-gates.adoc` § Gate Honesty Verification (item 4); `doc/specification/store-schemas/04-epic-and-change-ledger.adoc` § Change Ledger Record; `doc/specification/filesystem-layout/01-repository-workspace.adoc` § Worktree Lifecycle
- Watch: `doc/implementation-watch/job-runtime.adoc` PM-WATCH-JOB-8, PM-WATCH-JOB-17, PM-WATCH-JOB-25

## Standing Constraints

Plan-specific constraints (the epic-wide rules are in `standing-rules.md`, named in the First Instruction above):

- **Open operator decision, not a choice for the lane:** the primary proof needs the provider's CI result on the base, i.e. the CI contract (`ci.*`), which has no module and no package (the `pm-provider-ci` module was removed by #156). R07 applies: if the outline finds two readings that change the file set, ask at refine. Until the operator decides, only the fallback proof is implemented and `BaseResultSource` has no production implementation.
- Format versions stay 1 (R13); a change to the `baseline` object of the ledger record replaces version 1 in place.
- **Fixtures, not the sibling checkout.** Expected values are derived from the original and committed as plain files; the commit of the `plan-marshall` checkout they were derived from is recorded in the fixture directory (the checkout is the sibling `../plan-marshall`, never read by a test; no Python runs in the build).

## Claim Labels

- OBSERVED: the package file and its index row (`open`, depends on nothing) — `doc/plans/build-parsers-and-gate-honesty.adoc` (What, Trace, Done When) and `doc/plans/README.adoc` at `origin/main` `a8da4104`; the package is cut into seven plans because its _What_ has six bullets with about twenty testable parts
  - verdict: contradicted | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: doc/plans/build-parsers-and-gate-honesty.adoc exists, row open (README.adoc:246-250) but it waits on domain-extensions-and-architecture (README.adoc:249), not nothing; the file has Tasks :11 (5 numbered), Trace, Done When, no What. Correction: cite the five Tasks; drop the six-bullets basis of the 7-plan cut.
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/build/package-info.java` is the only file of the package `core.build` (15 lines, Javadoc naming `doc/specification/job-runtime/03-parsers-and-gates.adoc`) — read at `a8da4104`
  - verdict: contradicted | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: pm-core core/build holds 42 files (41 classes plus package-info.java, 56 lines): MavenOutputParser, JacocoReportParser, Diagnostic, ParsedBuild, CoverageVerdict, UnparsedEvidence. Correction: only the fingerprint, verdict engine, BaseResultSource and baseline proof types are absent; the new classes join a populated package.
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java` line 81 `BASELINE_RED("baseline_red")`, line 45 the `baseline` parameter, line 373 `'baseline' is set exactly for the kind 'baseline_red'`, line 325 the check that the baseline's `gate_kind` is a gate — the row type and its proof object exist; nothing writes one (`grep -rn 'BASELINE_RED' pm-runtime/src/main` finds none)
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: ChangeLedgerRecord.java:100 BASELINE_RED, :63 baseline param, :421-422 baseline set exactly for kind baseline_red, :347; nothing writes one (BASELINE_RED only at :100 and :421); the cited line numbers are stale.
- OBSERVED: `SettlementStep.java` line 60 names `CHANGE_LEDGER_ROW`; `JobSettlement.java` lines 78-83 map it to `notImplemented`; `ChangeLedger.java` (Javadoc line 24) only preserves the order of the rows — `grep -rln 'freshness\|isFresh' pm-*/src/main` finds the name in `ChangeLedger`, `ChangeLedgerRecord` and `WorkflowStatusCodec` as text, no freshness rule exists
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: SettlementStep.java:68 CHANGE_LEDGER_ROW; JobSettlement.java:119 maps it to SettlementStep.notImplemented, of(store, lockManager, replacements) :105-107 is the replacement seam; no freshness rule in main; cited line numbers stale.
- OBSERVED: `pm-providers/pm-provider-git/.../GitOperations.java` offers `worktreeAdd` (line 53), `worktreeList` (61) and `worktreeRemove` (71) and no `status`, no ignored listing and no merge-base — the lifecycle uses the first three, the rest needs a `git` job or a new operation (a new operation is PLAN-V2-78's file `GitOperations.java`, parked)
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: GitOperations.java declares worktreeAdd :54, worktreeList :62, worktreeRemove :72; no status, ignored-listing or merge-base method (methods :35-163); no merge-base in pm-provider-git/src/main.
- OBSERVED: there is no `ci.*` implementation: `grep -rn 'ci.whoami\|ci.issue-view' pm-*/src/main` finds only a Javadoc mention in `GitLabClient`; the epic ledger records the gap (Open Defects, "The CI contract has no module")
  - verdict: contradicted | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: yes | evidence: A CI contract module exists: pm-provider-ci CiProvider.java:30-31,48,58 (whoami, ci.issue-view), issueComment :83, prView :107; CiProvider has no checks or base-commit result operation. Correction: ci.* exists; the gap is narrower: no operation returns a CI check result on the merge base, so BaseResultSource has no contract method to call.
- HYPOTHESIS: the merge base is obtainable through JGit in `pm-provider-git` or a `git merge-base` job; which one is for the outline (a new `GitOperations` method would add `GitOperations.java`, `JGitOperations.java` and `JGitOperationsTest.java` to the surface and overlap PLAN-V2-78)
  - verdict: corroborated | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: pm-provider-git/pom.xml:45-46 depends on org.eclipse.jgit; JGitOperations.java imports RevWalk :47 and uses it (:210,:469,:595); no merge-base operation; JGit versus a git merge-base job stays for the outline.
- Verify-first clause: before editing, confirm that PLAN-V2-37 (`gate-honesty-facts`), PLAN-V2-36 (`failed-unparsed-and-parser-wiring`) and the parsers are merged, list the open pull requests touching `ChangeLedger*`, `runtime/job/` or `GitOperations`, and ask whether the operator has decided the CI contract; a refutation loops back to re-scope.
  - verdict: unverifiable | checked_at: 1b9e4e91f8ea8264c4d152a247f99ca61340462a | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Procedural clause (open pull requests, the operator CI-contract decision, merge order); context: PLAN-V2-36, 83 and 66 shipped; PLAN-V2-37 parked, gate_facts/GateFacts nowhere in main.

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/build/` new classes: the fingerprint, the verdict engine, `BaseResultSource`, the baseline proof types (exact names at the outline) and their tests
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/job/` new classes: `BaselineWorktrees` (the lifecycle), `GateLedgerStep` implementing `SettlementStep`, and their tests under `pm-runtime/src/test/java/de/planmarshall/runtime/job/`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedger.java` and `ChangeLedgerRecord.java` — read; the freshness rule is a new class that reads them; edited only if an accessor is missing (to verify at the outline)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerTest.java` — read; extended only if `ChangeLedger` changes
- OBSERVED: `doc/plans/build-parsers-and-gate-honesty.adoc` (deleted), `doc/plans/README.adoc` (row removed: bookkeeping), `doc/specification/job-runtime/03-parsers-and-gates.adoc` (§ Gate Honesty, item 4), `doc/implementation-watch/job-runtime.adoc` (PM-WATCH-JOB-8, -17, -25)

## Dependencies and Sequencing

- Depends on: PLAN-V2-36, PLAN-V2-37, PLAN-V2-83, PLAN-V2-290
- Dependency notes (cleanup 2026-12-10, the previous wording of the bullet above, moved because the bullet is machine-read; plans of the earlier epic and packages without a ledger row are named here only): PLAN-V2-83 (`skills-conformance-foundation`: the dependencies and rule R20); and then: PLAN-V2-37 (`gate-honesty-facts`), PLAN-V2-36 (`failed-unparsed-and-parser-wiring`) (the settlement seam) and transitively the parsers.
- Sequenced 2026-10-29 by the cross-check: shares `ProcessTreeTracker` and its tests with PLAN-V2-66 (`process-tree-sweep-pid-reuse`); run after PLAN-V2-66 has merged.
- Overlaps with: code-disjoint from PLAN-V2-51 (`adaptive-timeout-learning`) (a different step class). `ChangeLedger.java`/`ChangeLedgerRecord.java` are named in the text of PLAN-42, PLAN-V2-32, PLAN-V2-41, PLAN-73, PLAN-V2-64, PLAN-V2-77, PLAN-104, PLAN-105 but in the declared surface of none of the staged specs read for this draft: no declared overlap with PLAN-46, PLAN-105, PLAN-V2-39, PLAN-V2-43. If a `GitOperations` method is added, 3 entries overlap the parked PLAN-V2-78 (`change-map`).
- Adjacent to: the CI contract (no package; an operator decision); `remediation-units` (the routing of the plan-caused remainder); `finalize-pipeline-and-merge` (the merge path that reads the `baseline_red` row).

## Re-ground record (cleanup 2026-11-17, BINDING over any contradicting older text of this spec)

Written by `pm-mcp-core-m2-m4-v2/cleanup`, measured against `main` at `3d453e6c`. The verdicts are stamped on the claims above (`checked_at: 3d453e6c`). Where this section and an older text of this spec differ, this section is the later reading; the outline re-reads every cited line at `main` before it relies on it. The evidence is the re-ground leaf's one-line reading, not a re-derivation.

- Claim 5 no longer holds: the CI contract exists as `pm-provider-ci` `CiProvider`, implemented by `GitHubCiProvider` and `GitLabCiProvider`.
- Claim 0 (the package file and its index row (open, depends on nothing) — doc/plans/build-parsers-and-gate-honesty.adoc (What, Trace, Done When) and doc/pl…) is contradicted at HEAD: build-parsers-and-gate-honesty.adoc at HEAD has 4 Tasks, not six What bullets; row still open and nothing; spec has no re-ground section
- Claim 1 (pm-core/src/main/java/de/planmarshall/core/build/package-info.java is the only file of the package core.build (15 lines, Javadoc naming doc/speci…) is contradicted at HEAD: core/build/ now holds about 43 files, parsers and coverage parsers (5de1f9bc, 99199666, f97bc7f2); package-info.java is 53 lines, not 15
- Claim 5 (there is no ci.* implementation: grep -rn 'ci.whoami\|ci.issue-view' pm-*/src/main finds only a Javadoc mention in GitLabClient; the epic ledger…) is contradicted at HEAD: pm-provider-ci CiProvider.java:30-31 names ci.whoami and ci.issue-view, implemented by GitHubCiProvider:70 and GitLabCiProvider:61; history.md:55 marks the gap resolved

## Re-ground record (cleanup 2026-11-17, second pass at `d506e818`, BINDING over any contradicting older text of this spec)

Written by the orchestrator from the verdicts of a read-only leaf (its statements are not re-read here; the executing plan re-reads each at its outline). Since the first pass of the day (`3d453e6c`) the docs review #484 changed 128 documentation files (package files now carry Tasks, Trace and Done When instead of What; the index dependency sets changed; schema blocks are included JSON files); code under `pm-*/src` is unchanged. Each contradicted claim below is stamped `rescoped: yes` with this section as its record; where a claim and this section differ, this section is the later reading.

- Claim 0 (contradicted): doc/plans/build-parsers-and-gate-honesty.adoc now has sections Tasks (4 numbered tasks), Trace, Done When: no What section and no six bullets; README row (open, nothing) still holds Correction: Cite the package file's Tasks section (four tasks); drop the six-bullets/twenty-parts basis for the seven-plan cut.
- Claim 1 (contradicted): pm-core core/build/ holds 40+ classes (parsers, coverage parsers, BuildStatus, TestCounts ...), not only package-info.java Correction: core.build already holds the result model, the output parsers and the coverage parsers; only gate evaluation and the artifact pattern table are absent.
- Claim 5 (contradicted): The CI contract exists: pm-provider-ci CiProvider.java:30-58 (ci.whoami, ci.issue-view), GitHubCiProvider.java:46, GitLabCiProvider.java:40, ProviderVerification.java:43 in pm-runtime Correction: ci.* is implemented by pm-provider-ci with GitHub and GitLab implementations; the gap is only a Forgejo provider and whatever the operator has still to decide, not a missing CI contract module.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-55-gate-baseline-separation.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.

## Re-Ground Record of 2026-11-29 (cleanup, forty-ninth run, at `e3a62554`, BINDING over any contradicting older text of this spec)

Read by read-only leaves (R21) from the head; each contradicted claim is absorbed here (`rescoped: yes`); the claim bullets are not rewritten. Where a claim above and this record disagree, the record is what is true at the head.

- Claim 0: doc/plans/build-parsers-and-gate-honesty.adoc at dd9fc0ab has == Tasks (:11, 5 numbered :15-19), == Trace (:23), == Done When (:31); no What section and no six bullets; README.adoc:258-262 row is open, depends on domain-extensions-and-architecture (build map).
- Claim 1: pm-core/src/main/java/de/planmarshall/core/build/ holds 42 entries at dd9fc0ab (parsers, coverage parsers, BuildStatus, TestCounts...), not only package-info.java.
- Claim 5: CI contract exists: pm-provider-ci CiProvider.java:30-31,48,58 (ci.whoami, ci.issue-view), GitHubCiProvider.java:46, GitLabCiProvider.java:40, runtime ProviderVerification.java:43.

## Re-Ground Record of 2026-11-30 (cleanup, fifty-fifth run, at `3fbf2389`, BINDING over any contradicting older text of this spec)

Read by a read-only leaf (R21) from the head; each contradicted claim above is absorbed here (`rescoped: yes`); the claim bullets are not rewritten. Where a claim above and this record disagree, the record is what is true at the head.

- Claim 0: build-parsers-and-gate-honesty.adoc has == Tasks :11 (5 numbered :15-19), == Trace :23, == Done When :31, no What; README.adoc:252-256 row open and depends on domain-extensions-and-architecture (the build map), not on nothing. Claim 1: pm-core core.build holds 42 entries (41 classes, e.g. MavenOutputParser, JacocoReportParser, BuildStatus, TestCounts, ParsedBuild) plus package-info.java. Claim 5: ci.* exists: pm-provider-ci CiProvider.java:30-58, GitHubCiProvider.java:46, GitLabCiProvider.java:40; a lane must use the CI contract, not treat it as missing.

## Re-Ground Record of 2026-12-10 (cleanup, forty-first pass, at `1b9e4e91`, BINDING over any contradicting older text of this spec)

Read by a read-only leaf (R21) from the head of `origin/main`; each contradicted claim above is absorbed here (`rescoped: yes`). Where a claim above and this record disagree, the record is what is true at the head.

- Package: `doc/plans/build-parsers-and-gate-honesty.adoc` has five numbered Tasks (no What bullets); index row `open` and it WAITS ON `domain-extensions-and-architecture` (README.adoc:246-250). `core.build` holds 42 files (parsers, `ParsedBuild`, `CoverageVerdict`); only the fingerprint, the verdict engine, `BaseResultSource` and the baseline proof types are absent.
- `pm-provider-ci` exists but `CiProvider` has no CI-check-result-on-the-merge-base operation: `BaseResultSource` has no contract method to call, and whether to add one stays the operator's open decision. `CHANGE_LEDGER_ROW` is still the `notImplemented` seam (`JobSettlement.java:119`); `BASELINE_RED` has no writer.
- Dependencies: PLAN-V2-83, 36, 66 shipped. PLAN-V2-37 (gate-honesty-facts) is NOT shipped (parked), so deliverable 4 cannot be built before it. Six deliverables (over the cap of five by one), none built; the PLAN-V2-192 residue of deliverable 6 is still open in each part.

## Cut of 2026-12-10 (forty-first pass, operator "1", BINDING over any contradicting older text of this spec)

The spec held six deliverables, one over the cap of five. Its Deliverable 6 (the residue of the PLAN-V2-192 landing in the change-ledger record, codec, schema and parity test, items (a) to (e)) is now PLAN-V2-290, and its Expected Surface line for that deliverable went with it. PLAN-V2-55 keeps Deliverables 1 to 5 (the verdict engine, the proof sources, the `baseline_red` row and the freshness rule, the settlement step, documentation and package close). PLAN-V2-55 waits on PLAN-V2-290 because both edit `ChangeLedgerRecord`, its codec and the parity test: read the record at the head after PLAN-V2-290 has landed. Wherever the text above says "deliverable 6" or "six", read it with the cut.
