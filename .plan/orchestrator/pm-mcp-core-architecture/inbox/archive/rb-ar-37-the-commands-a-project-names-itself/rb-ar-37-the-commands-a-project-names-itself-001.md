envelope_version=1
sender_type=plan
sender_id=rb-ar-37-the-commands-a-project-names-itself
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-31T13:20:01Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-37-the-commands-a-project-names-itself
epic=pm-mcp-core-architecture
pr=#1376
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
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

# Landing PLAN-AR-37: the commands a project names itself

Pull request #1376, merge commit `9799d9192c6fecfa2d9aceaaaed04fa2e498c82a` on `main` (2026-12-31), through the merge
queue. Run by the runbook lane on `deepseek-v4.1-flash/high`, effort high.

Guard: none on this harness (unenforced).

Spec read: `spec_source=ledger_worktree` with `spec_differ=true` at setup (main checkout copy differs).
Executor skew at setup: match (executor 0.1.2360, lane 0.1.2360); landing-time resolve reports executor 0.1.2371.

## Deliverables

All five met. Evidence also in PR #1376's **Test evidence** section.

1. Done-when (1) met; order: test-first; commit `44c96d013`. `BuildSystemRecordsParityTest.noShippedTemplateCallsAProjectCommandName`
   fails at merge base `afdc60c68c5c10d45c71df7cf1e8fee4e32552e4` (module-tests job `dd877a741d6d41c685347a75ce030478`,
   log `maven-2026-12-30-225436.log`). `ArgumentCheckTest.shippedDefaultsRefuseGuessedCommands` covers the refusal; ADR
   `core-buildsystem/004` names the schema digest.
2. Done-when (2) met; order: mutation-after; commit `5a42f6047`; failing output from reverting `TomlSubsetReader` at
   `5a42f6047` (module-tests job `a745aee82b53459f86edb62001ffe083`, log `maven-2026-12-30-220757.log`); tests
   `TomlSubsetReaderTest` and `PyprojectParserTest.readsAliasesBesideRealDescriptors`.
3. Done-when (3) met; order: mutation-after; commit `271387d25`; failing output from mutating `CommandNameLookup` at
   `271387d25` (job `51926cf56b1f45989023151fa4ceb02e`, log `maven-2026-12-30-221323.log`); tests
   `CommandNameLookupTest` and `PyprojectWrapperArgumentParserTest`.
4. Done-when (4) met; order: mutation-after; commit `8a0fbdd39`; failing output from mutating `OtherPackageManager` at
   `8a0fbdd39` (job `0581ede02b5544899b2cafe4dc5e1823`, log `maven-2026-12-30-224013.log`); tests
   `OtherPackageManagerTest` and `PackageManagerRefusalTest`.
5. Done-when (5) met; order: none; commit `2e4249a6b`; verified by reading `core-build.adoc`, ADR `core-build/017`,
   `PM-WATCH-EXT-51`, `worktree-build-and-wait-gaps.adoc`, ADR `runtime-job/045`, `owed-outside.adoc` rows and
   Traceability lines.

Per-head test runs (pushed heads):
- `bf2d70611` `test-compile` green (job `77a5d6f85dee4abe92a19401e573d6a8`).
- `188735905` `test-compile`, `module-tests`, `coverage`, integration pm-core/runtime all green.
- Final head `0a39e7166` (merged by queue): `quality-gate` green (job `c2da0ca58ef94e5e9d5d303ad34d9337`),
  `module-tests` green (job `a4c818289df74dbdaa72dd925c98924d`), `test-compile` green (job
  `ec7df54c13664954891fd6e4296826ce`), `coverage` green (job `6b37e96633d44608bfb7616a749e6b77`), integration pm-core
  green (job `0c39225184594b7290b4947bac370cb2`), integration pm-runtime green (job `e472d34c64ef4866b3eefd653014b075`).

## Scope expansion

Operator-selected: "Fix pm-workflow drift in this PR". The branch merged `origin/main` twice (`a3253eb32`, then
`91a5b36f1`) and carried fixes for the untouched `pm-workflow` drift against the newer `workflow-core` SNAPSHOT:
`PlanStepKind`/`Canonical`/`Projection`/`WorkflowPrinter` adaptations, generic-rule and dialect test expectations,
enum-list default printed in bracket form (ADR `workflow-dsl/018` amended), `Projection` entry location and
`SourceLocation` import restored, `owed-outside.adoc` and workflow-dialect docs reconciled. Details in git history
and `progress.md`.

## Personas and skills

- Personas: implementer for deliverables 1–4; documenter for deliverable 5.
- Skills named: `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core`,
  `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`; for deliverable 5 `pm-documents:ref-asciidoc` only.
- Skills added for surface drift: none beyond the spec's declared skills; `plan-marshall:workflow-integration-sonar`
  and `plan-marshall:build-server-client` used operationally.

## Hypotheses

- The schema and the validator admit a record without any canonical template — CONFIRMED
  (`BuildSystemRecordValidator.java:343-363`: an empty `canonical_templates` object is accepted; schema likewise).

## Findings

- Self-review round 1: 12 findings (1 blocker assertion message, 1 major stale guide statements, minors dead code,
  TOML quote run, OS alias test, test gaps, stale docs) — all fixed in `653b53196`; round 2: clear.
- CodeRabbit review 1 (`bf2d70611`): 14 findings (`major-1`, `minor-1..14`, `additional-1`, `additional-2`) — all
  fixed in `182d7292c`, `38f2512ea`, `1d735fc6e`, `facd57dd4`, `db751ca42`, `d64c37dd2`, `3a8ec028b`; all threads
  resolved.
- CodeRabbit review 2 (`9931c879e`): 6 minor findings (`minor-r2-1..6`) — fixed in `004d94848` and `2e291bc5a`;
  threads resolved.
- CodeRabbit review 3 (`d51ca9bfb`): 5 minor threads — fixed in `f6aef2bb8` (4) and `48ad8e7ea` (1); resolved.
- CodeRabbit concern thread `PRRT_kwDOVBd2NM7KtXyQ` (indentless pnpm YAML list) — fixed in `d9944225b`; resolved.
- CodeRabbit review 4 (`d9944225b`): 6 minor threads — fixed in `f92038e3a` (3), `1ac5b453a` (2), `804a2d66a` (1);
  resolved. Body findings: `coderabbit additional additional-1 — 38f2512ea`, `additional-2 — 1d735fc6e`.
- Sonar: 16 open code smells at `188735905` fixed in `d9944225b`; 3 new issues at `804a2d66a` fixed in
  `fc884bd92`; read at `0a39e7166`: 0 open confirmed, quality gate OK.
- CI: failed at `e9f7f7f9c` on pm-workflow compilation against workflow-core SNAPSHOT — fixed in `0b20f14c3` and
  `188735905`; failures after merge `3b08ae5ab` (`SourceLocation` import) fixed in `0a39e7166`; final head all
  checks green.

## Reviewers

- CodeRabbit (required; quota-limited, review_complete_after_handling): reviewed `bf2d70611`, `9931c879e`,
  `d51ca9bfb`, `d9944225b`; every finding handled and every thread resolved. Final head `0a39e7166` covered by
  `review_complete_after_handling`; `review-gate`: `merge_allowed: true`, 0 unresolved threads, 2/2 body findings
  handled, required coderabbit satisfied.
- Sourcery (optional): refused — open-source quota exhausted until 2027-01-01.

## Operator questions

- Asked: "PR #1376 blocked from merge ... How should I proceed?" Options: Wait for upstream fix (Recommended), Stop
  and report blocked, Merge despite blocked gates, Fix pm-workflow drift in this PR. Selected: "Fix pm-workflow drift
  in this PR". No other free-text operator messages.

## Rule check

- guard: none on this harness (unenforced).
- Spec read: `spec_source=ledger_worktree`, `spec_differ=true` (recorded at setup).
- Executor skew: match at setup.
- All build invocations routed through the build server; no rule bending. Pre-commit rewrote
  `pm-workflow/src/test/java/de/planmarshall/workflow/verify/AdditionalRulesTest.java` (upstream file) during the
  final quality-gate run; reverted so the pushed head `0a39e7166` stayed untouched.

## Build server

- Setup preflight: ready.
- Mechanism: all builds used `daemon_longpoll` (routed); 0 `in_process_fallback`; fallbacks: none.
- Killed/timed-out job: `7b5481a04a1b481fb7a7e59c48e8b499` (pm-workflow test hit daemon floor 300 s) — rerun with
  `--timeout 900` succeeded as job `b104ee98ec464ccf95c330ee07b707e5`.

## Residue

- No open items for the plan. Scope-expanded `pm-workflow` drift fixes and workflow-core adaptations are part of this
  PR. `review_body_findings_total=2` counts the two body findings listed above.
