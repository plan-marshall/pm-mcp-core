envelope_version=1
sender_type=plan
sender_id=rb-ar-41-the-package-manager-check-stops-npm-alone
epic=pm-mcp-core-architecture
kind=landing
created=2027-01-02T02:44:40Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-41-the-package-manager-check-stops-npm-alone
epic=pm-mcp-core-architecture
pr=#1387
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2371
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Report

### 1. Deliverables

Standing rules read: revision s8 of the epic's standing rules, rules R01, R02, R05, R06, R07, R08, R10, R11, R13, R14, R18, R19, R20, R23, R24. The detailed evidence is in the PR body's **Test evidence** section (checked there after the branch was removed).

- **Done-when (1) — met; order `test-first`**: tests `TreeSetupJobTest.yarnRootStopsNpmAlone` and `TreeSetupJobTest.uncheckablePackageJsonStopsNpmAlone`; failing run at merge base `f2918a3c4`, output `.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-31-170540.log`; commit `3b2a91120`; final-head evidence in PR body Test evidence item 1.
- **Done-when (2) — met; order `mutation-after`**: tests `OtherPackageManagerTest` and `PackageManagerRefusalTest`; failing runs from mutating the committed fix at `f55278e25`, `.plan/local/marshalld/job-logs/21b89bca5f9a4aa8a9877b93a8e750dc.log` (`maven-2027-01-01-095105.log`) and `.plan/local/marshalld/job-logs/e84f45fd85904d589691c7c54245eaf4.log` (`maven-2027-01-01-095245.log`); small-heap run green at `f55278e25` (`.plan/local/marshalld/job-logs/7a9f89745172434c8386042756293a73.log`); commit `e95ea126d`; PR body Test evidence item 2.
- **Done-when (3) — met; order `mutation-after`**: tests `ArgumentCheckTest.NpmRootPackage` and `TreeSetupJobTest.npmRootRecordNamesModule`; failing run from mutating the committed fix at `f55278e25`, `.plan/local/marshalld/job-logs/e84f45fd85904d589691c7c54245eaf4.log` (`maven-2027-01-01-095245.log`); commits `9a88849b4`, `fee6d0e2a`, `e647587a7`, review follow-ups `7a21c6842`, `6317ca022`, `c982d2850`, `a6993c64f`; PR body Test evidence item 3.
- **Done-when (4) — met; order `mutation-after`**: tests `TreePreparationTest.npmTemplate` and `PackageManagerRefusalTest.refusedJobThroughRunnerStartsNothing`; failing run from mutating the committed fix at `f55278e25`, `.plan/local/marshalld/job-logs/e84f45fd85904d589691c7c54245eaf4.log` (`maven-2027-01-01-095245.log`), with both verbatim assertion failures quoted in the PR body; commits `4263aa81d`, `fee6d0e2a`, `e647587a7`, `8d1572216`, `f55278e25`; PR body Test evidence item 4.
- **Per-head test runs**: focused `package` (`module-tests`) runs job `00f18c74e262445db410a7d2b4ba4d5d` (green) and job `2f30786a44af469cb39e0b599d75b2b2` (green; the tree committed as `c982d2850`), plus final-head full `verify -Ppre-commit` job `281823c3d37b46238dde75b26523e075` and `verify -Pcoverage` job `106b1bd748ac4b3984f61e1252404809` at `a6993c64f`; no separate `test-compile` canonical was run on the final head, both full gates compile and run the tests.

### 2. Personas and skills

- Implementer persona `persona-implementer` applied for all four deliverables; setup/PR/review/landing steps followed the runbook lane.
- Skills read: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`; declared skills matched for D1–D4; `skills added: none`.
- Self-review subagent rounds 1–4 (session `ses_d32735350ffeSr1ElRPmB7GbZh`); round 4 ended OPEN only on the missing verbatim mutation-quote lines in the PR body, which were then added; evidence became CLEAR.

### 3. Hypotheses

- Spec HYPOTHESIS "the module of a command arrives at the job as the path of the module — confirm at callers of JobRequest and `VerificationPlan.Command` before deliverable 3": **confirmed with both forms**: `VerificationPlan.Command.module` is the discovered module id returned by `OwningModule.owner` (`pm-core/src/main/java/de/planmarshall/core/discovery/DeriveVerification.java:191`; `OwningModule.java:61-138`), so the job request carries module ids; the implementation covers the path alias `.`/`./` and the discovered root module id carried as `JobRequest.rootModuleId`, with collision-suffixed member ids distinguished from the root.

### 4. Findings

- Self-review round 1: OPEN — root id sanitized, formal param names, contract comment, missing job-record module evidence; fixed in `fee6d0e2a`.
- Self-review round 2: OPEN only evidence/progress pending; polished in `e647587a7`.
- Self-review round 3: OPEN — small-heap run and D2 red-run coverage missing; fixed with small-heap log `7a9f8974...`, mutation logs `21b89bca...`/`e84f45fd...`.
- Self-review round 4: OPEN only on the PR body verbatim failure quotes; fixed in PR body.
- Sourcery (optional, 2 COMMENTED reviews): 15 inline findings triaged; root `pnpm-workspace.yaml` detection, bounded descriptor reads, aggregate pattern/expansion caps, Unicode-safe bounded reasons, brace-range unknown form, root alias membership and test token assertion fixed/replied and resolved in `c6cd75da7`; reasoned dispositions on `TOO_LARGE` fail-closed, duplicate-member id collision and discovery suffix ownership; all threads resolved.
- CodeRabbit: five findings on `f55278e25` fixed in `7a21c6842` (raw pattern length before normalization, newline placement/truncation assertion, root package only at tree root, shared `ModuleDiscovery.moduleId`, empty-parentheses doc scope); follow-up on newline test fixed in `43ad04ea6`, bot later confirmed addressed; blank nested workspace walk fixed in `48d78b45d`; root/member collision identity fixed through `35598dc42`, `6317ca022`, `c982d2850`; body finding `coderabbit additional additional-1` dispositioned `48d78b45d`; all review threads resolved; later reviews reported no actionable comments.
- CI: runs on `e02b042b2` failed Sonar quality gate (`new_coverage` 72.3 < 80) and 7 open Sonar issues; fixed in `5f3eea1a2` and tests raised coverage to 93.3; `48d78b45d` CI failed `CatchAuditAdrTest` after a catch line moved, fixed in `e5843efe7` (ADR 035 row re-derived to line 359); further Sonar S5976 test-duplication issues fixed by parameterizing tests in `5dc27c0f6`, `35598dc42`; final CI on `a6993c64f` green, Sonar open issues 0, quality gate OK.
- Build gate failures: precommit job `8494c929...` failed on `CatchAuditAdrTest` line drift (fixed `ace9778ee`/`e5843efe7`); focused job `731c83c6...` failed compile due missing explicit `IgnoredPathSource` type (fixed `c982d2850` and validated by `281823...`); all final-head gates green.

### 5. Reviewers

- **coderabbit (required, `quota_limited=true`, `review_complete_after_handling=true`)**: qualifying review on record; reviews at `f55278e25` (01:53 trigger refused quota; re-triggered 09:56; review 10:05), later trigger history 11:42 quota refusal, 13:43 review, 14:59 review, 18:12/21:14/01:24 thread re-checks; findings all handled and every thread resolved (`PRRT_kwDOVBd2NM7LF8JU` and `PRRT_kwDOVBd2NM7LI8X0` resolved as addressed); final `review-gate --required-reviewer coderabbit --disposition "coderabbit additional additional-1 — 48d78b45d"` returned `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 1`, `review_body_findings_handled: 1`. Standing review authorization: reviewer reviewed `f55278e25`/`35598dc42` (qualifying review), current head `a6993c64f`, all findings fixed or answered.
- **sourcery (optional, `quota_limited=true`, `review_complete_after_handling=false`)**: triggered 01:53:40, two COMMENTED reviews on `f55278e25`; all 15 inline findings replied/resolved and fixes pushed in `c6cd75da7`; later pushes show `Sourcery review` check skipped (auto-review allowance exhausted); no unresolved Sourcery thread remains.

### 6. Operator questions

- One question-tool call: self-review round limit reached after rounds 1–3; options to continue with evidence or stop; operator selected **"Continue with evidence"**. No other operator questions asked; no free-text operator messages.

### 7. Rule check

- `guard: none on this harness (unenforced)`; guard-log count therefore not used as a compliance claim.
- `spec_source: ledger_worktree`; `spec_differ` not reported.
- `executor-skew`: match (`executor_version 0.1.2371`, lane version 0.1.2371) read at setup; at landing `resolve` reports `executor_in_worktree: absent` with `worktree_not_created` because the worktree was removed after merge.
- Rule deviations by the run's own actions: two accidental invalid CLI invocations returned argparse errors and changed no source (`git-workflow status` early in the run, and `build_server queue --format toon` during waiting); no other rule deviation noted. All required builds, edits, tests and operator interactions were performed through sanctioned executor call paths; shell file operations were read-class commands and one `cp` within `.plan/temp` for the PR body slot, plus `git worktree remove` after clean status.
- Restarts/killed sub-agents: none; self-review subagent completed.

### 8. Build server

- Setup preflight: `build_server: ready`; resolved final builds used `daemon_longpoll` only; fallbacks: none; no `in_process` builds.
- Final-head required builds at `a6993c64f`: quality-gate job `281823c3d37b46238dde75b26523e075` (1538s, success), coverage job `106b1bd748ac4b3984f61e1252404809` (1066s, success), integration-tests pm-core job `9c4ba516325a459e8b5fc1442dd0acf3` (139s, success), integration-tests pm-runtime job `43f983f06a7d42b7b9994dbb01ab3d74` (184s, success).
- Earlier failed/red runs: precommit `8494c929b41942f59923fa250f9e378d` failed `CatchAuditAdrTest` (fixed in `ace9778ee`); focused `731c83c69aa84002bf0093ab660eede0` failed test compile (fixed in `c982d2850`); both superseded by final green runs.
- Killed/cancelled jobs (cancelled explicitly to supersede a changed head or stop a queued build; none used as evidence): `10e6713e75e048988525caea66858191`, `12a5de2b4a844d2c85ecfb91e2c317e3`, `7f5e0e7a4abd4948b2664e4e02a2cd78`, `80ee2d3eb4bf4c61916fc3a288c85756` (killed, running); `8d8ccd31feaa4a5ea5f0a4a8966b103b`, `f4e5550553fe4e089d600c3deb9cca27`, `2a02d765bbf84019aa1580316fb5eea1`, `f5da899079994a9bbaa52af347120b81` (cancelled while queued).
- Merge queue: enqueued at position 1, merge-group run `53235177688` concluded success, merge commit `89d29d7a9d37667fbab4f43310842602785d6deb`.

### 9. Residue

- Base worktree `ar-41-the-package-manager-check-stops-npm-alone-base` had already been removed clean; the feature worktree was clean before `git worktree remove` (no force), local and remote branch pruned, main checkout switched and pulled to `89d29d7a9d37667fbab4f43310842602785d6deb`; `cleanup_owed=false`.
- The daemon assembly in `plan-marshall/mcp` owns the production `JobRequest` construction and must pass `ModuleDiscovery.rootModuleId(snapshot)` into `JobRequest.rootModuleId` for collision-suffixed root packages; the seam and a discovery-to-argument-check handoff regression test are in this repository, but the external assembly call site is not verifiable here. Without the field, path `.` and non-collision-suffix names still work.
- Otherwise none; existing `owed-outside.adoc` row was corrected and no new documentation-repository item is owed.
