envelope_version=1
sender_type=plan
sender_id=rb-cl-63-process-designer-designable-set-and-validation
epic=pm-mcp-core-closure
kind=landing
created=2026-12-20T02:22:29Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-63-process-designer-designable-set-and-validation
epic=pm-mcp-core-closure
pr=#1110
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```
guard: none on this harness (unenforced)

# PLAN-CL-63 landing — rb-cl-63-process-designer-designable-set-and-validation

PR #1110 merged into `main` with merge commit `19ea739759236c4088484e620a7a5482ee8034f7`.

## 1. Deliverables

- **D1 — designable set and INV-AXIS-1:** met. Tests `DesignableUnitsTest`, `CompiledInvariantsTest` axis cases (`landingWithoutGitCallViolatesAxisInvariant`, `methodDroppingTaskViolatesAxisInvariant`, `askingRemovingWaitViolatesAxisInvariant`, plus added `landingAddedGitCallViolatesAxisInvariant`, `landingLinkActionCommitViolatesAxisInvariant`, `askingAddedSurfaceViolatesAxisInvariant`). Order `mutation-after`; failing run at `5b501f627`/`06009e6cd`, log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-19-202602.log` (assertion failures, 5 tests); passed at `06009e6cd`/`87ef2a5d2`. Commits `d0ea8d3ab`, `5b501f627`, review fixes `e02f00c71`, `91679a6e5`; PR body Test evidence records the order.
- **D2 — changed machine-level unit adoption:** met by form. Order `none`; `PlanInstanceComposerTest$Adoption.configAdoptsChangedMachineUnit` and `configRefusesChangedMachineUnitWithoutPosition` pass on first run at `54bc3d545`; no failing run captured (machine level is PLAN-CL-62's; D2 carries no base-sha clause). Commit `54bc3d545`.
- **D3 — installed-units read model:** met. Tests `InstalledUnitsTest`, `RecipeCompositionTest#recipeTemplateOriginFromResolver`, `InstalledUnitsTest#refusesNullCopy`. Order `mutation-after`; failing run at `316868de5`/`06009e6cd`, log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-19-202627.log` (assertion failures, 1 test/4 failures); earlier level mutation `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-19-194516.log`; passed at `06009e6cd`/`87ef2a5d2`. Commits `7d700ce3c`, `316868de5`, `2e87a237d`, `bcff37794`.
- **D4 — path confinement and unit-name refusals:** met. Test `UnitNamesTest` (plus added staging, in-store link, failure-preservation cases). Order `mutation-after`; failing run at `cd7dbcf76`/`06009e6cd`, log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-19-202649.log` (assertion failures, 11 tests); passed at `06009e6cd`/`87ef2a5d2`. Commits `3b4eb4177`, `cd7dbcf76`, `4ca8fd165`, `b9b4453b1`, `e91973a7b`; PR body records the order.
- **D5 — call-graph keys by unit and state:** met. Test `CallGraphExpansionTest`, plus existing `CompiledInvariantsTest`/`DefaultPlanUnitTest`. Order `test-first`; base worktree at `820d9a5c` failed on the `finalize.hand-back` collision and owners (assertion failures, 2 tests), log `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-19-194334.log`; fixed at `c8e38feec`; base worktree removed. PR body Test evidence cites the order.
- **D6 — PLAN-CL-62 leftovers (a)–(g):** met. (a) verify-first read recorded in progress; (b)–(f) tests listed in PR body Test evidence; order `mutation-after`, failing runs at `582e267a2` with assertion failures in `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-19-194738.log`, `.plan/local/plans/NO_PLAN/build-results/pm-workflow,pm-core/maven-2026-12-19-194707.log`, `.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-19-194900.log`; passed at `87ef2a5d2`; (g) documentation row appended, order `none`. Commits `582e267a2`, `53ff89705`, `964450eff`, `e02f00c71`, `fb4b05da8`, `a68208d86`.

Per-head local test runs: `06009e6cd` canonical module-tests `test` 14,106 green (`.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-19-202733.log`) and test-compile `package -DskipTests` green (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-19-202924.log`); `53ff89705` `verify -Dtest=*Test,!AsciidocLinkCheckerTest` 20,937 green (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-19-210441.log`); `87ef2a5d2` verify 20,937 (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-19-203353.log`) and coverage 14,106 (`.plan/local/plans/NO_PLAN/build-results/pm-workflow/maven-2026-12-19-204007.log`); `acf9811be` after main merge 21,295 (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-20-002314.log`); `bd0ca329c` 21,295 (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-20-004414.log`); `fb4b05da8` 21,298 (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-20-010212.log`); `a68208d86` 21,298 (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-20-011511.log`); `7a7abc8c4` after second main merge 21,338 (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-20-012828.log`); `dea72270b` merged head 21,347 (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-20-014958.log`). Plain `verify -Ppre-commit` at `964450eff` had only the two pre-existing environment `AsciidocLinkCheckerTest` failures (9,449 passed; `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-20-001000.log`), also seen at earlier heads (`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-19-202956.log`, `...-001000.log`, `...-210130.log`). Verify-filtered runs exclude those two base-env tests and are green.

## 2. Personas and skills

- Setup/implementation persona: `persona-implementer` for D1, D2, D3, D5, D6; `persona-security-expert` for D4; `persona-code-reviewer` for self-review rounds and all PR comment triage.
- Skills read and named: `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-security` (D4), `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`. No skills added outside the deliverables' named skills.

## 3. Hypotheses

- Identifier grammar had no Java type at base; verified from `core/id` absence and built in `UnitNames` — confirmed.
- D5 bare-key collision in fixture corpus — confirmed: `plan.pmwf` call state `finalize.hand-back` and `finalize.pmwf` real state share local id; `CallGraphExpansion` `putIfAbsent` merged them and owners named one unit; fixed by `<unit>/<localState>` keys in `CallGraphExpansion`/`UnitGraph`/`CompiledInvariants` (`CallGraphExpansionTest` base failure log above).
- D6(a) leftovers verified at `main` head: early returns, leaf-only recipe confinement, untyped resolver/loader maps, weak tests, default `HeaderJson.origin`, silent `MachineUnitLoader` refusals, unchecked `RecipeStart` recipe/title, 4-arg `ProjectUnitLoader` and old `compose(request)` — all confirmed and addressed.

## 4. Findings

- Self-review round 1 (`persona-code-reviewer`): F1 canonical unit id/file name, F2 recipe keys in installed units, F3 stale `compose(request)` docs, F4 invariant count, F5 stale comments/Javadoc, F6 watch 39 control, F7 recipe controls, F8 designable order, F9 `titleRefusal` Optional, F10 axis literals, F11 progress paths, F12 spec-mandated recipe test — fixed in `5b501f627`, `316868de5`, `cd7dbcf76`, `06009e6cd`, `87ef2a5d2`; re-review rounds 2–3 closed all.
- Sonar: initial 31 open issues in changed files fixed (`0e5b8f3ba`, `2e87a237d`, `4e32a78ca`, `53ff89705`, `bf519fd2d`); later 3 (`bf519fd2d`), 4 (`e91973a7b`, `bd0ca329c`, `fb4b05da8`), and 1 (`a68208d86`) cleared; final read on `dea72270b` confirmed 0.
- CodeRabbit first full review (8 inline threads, 12 additional comments, 2 architecture findings, security notes): all 8 threads answered and resolved (`4ca8fd165`, `964450eff`, `e02f00c71`); additional/architecture dispositions recorded in progress (`finding:` lines and review-body disposition notes); architecture notes on canonical alias ownership, recipe-pair removal and ancestor TOCTOU documented in ADR `workflow-unit/015` and dev guide as PLAN-CL-64/assembly concerns; staging/atomic/confinement hardening added in `4ca8fd165`, `b9b4453b1`.
- CodeRabbit follow-up review (4 threads + body finding): POSIX-test guard `fb4b05da8`, doc qualification `91679a6e5`, owner-qualified dominator missing-state report `91679a6e5`, recipe root bypass owner translation `91679a6e5`; all threads replied/resolved; review body findings 2/2 disposed (`finding: coderabbit unclassified unclassified-1 — 964450eff`, `finding: coderabbit unclassified unclassified-2 — 91679a6e5 b9b4453b1 fb4b05da8`). `review-gate` on merged head: unresolved 0, handled 2/2, `merge_allowed: true`.
- CI/Sonar: all CI checks green on `dea72270b` (run 50567629125); Sonar read 0 confirmed and gate status OK (90.2% new coverage, 0.0% duplication, 100% hotspots).

## 5. Reviewers

- `coderabbit` (required, quota_limited=true, review_complete_after_handling=true): triggered 2026-12-19T20:43Z on `bf519fd2d` → refused quota; re-triggered 22:13:27Z → refused quota (next trigger not before 23:43:36Z); escalated trigger `@coderabbitai full review` 23:44:03Z → full review arrived 2026-12-19T23:56:20Z on `bf519fd2d`, formal review plus marker-bearing summary; subsequent review on `bd0ca329c` at 00:57Z; standing authorization applies; all findings handled; later pushes made only after handling and review-gate remains clean on `dea72270b`.
- `sourcery` (optional): triggered 2026-12-19T20:43Z and again 2026-12-20T00:30Z; refused each time because PR exceeds the 150,000-diff-character limit; non-gating.

## 6. Operator questions

none asked. No free-text operator messages were received during the run.

## 7. Rule check

- guard: none on this harness (unenforced); `{guard_log}` `.plan/temp/guard.log` has no enforcement for this run (harness has no guard).
- `spec_source`: `ledger_worktree`; no `spec_differ` marker. Executor skew: match (`executor_version 0.1.2304`).
- Rule deviations by this run: shell file/search operations were used for some reads/searches instead of file tools (`grep`, `sed`, `cat`, `ls`, `find`, `tail`, `head`), command chaining with `&&` was used in some git add/commit and similar shell invocations, and one inline `python3 - <<` was used to inspect the review-parser output; these are reported as violations of the shell/executor rules even though the guard was absent. Temp files were kept under `.plan/temp/`; no repository files were created or edited outside the lane worktree. No rebase/forced push/stash/restore/branch-delete was used. Base worktree was removed cleanly before landing; `cleanup_owed=false`.

## 8. Build server

- State: `down`, reason `unreachable`.
- Every build in this run resolved through `in_process_fallback` (mechanism `in_process_fallback`, reason `unreachable`); daemon_longpoll count: 0; fallback entry: every routed build, reason `unreachable`; no killed jobs.
- Build commands used: canonical quality-gate, verify, module-tests, test-compile; plain `verify -Ppre-commit` environment AsciidocLinkCheckerTest failures recorded above.

## 9. Residue

- None in the repository; PR #1110 merged, local and remote branch deleted, worktree removed, main switched/pulled to `19ea739759236c4088484e620a7a5482ee8034f7`.
- Documented architecture follow-ups remain with `PLAN-CL-64` (placing route ownership/content validation and assembly recipe-pair consistency) and ADR `workflow-unit/015`.
- Base worktree for D5 removed; no cleanup owed.
