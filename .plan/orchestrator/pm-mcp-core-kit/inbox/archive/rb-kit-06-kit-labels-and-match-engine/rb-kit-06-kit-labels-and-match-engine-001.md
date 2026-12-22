envelope_version=1
sender_type=plan
sender_id=rb-kit-06-kit-labels-and-match-engine
epic=pm-mcp-core-kit
kind=landing
created=2026-12-22T01:47:37Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-06-kit-labels-and-match-engine
epic=pm-mcp-core-kit
pr=#1151
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2304
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing report: PLAN-KIT-06 (PR #1151, merge commit b08c54128a4dec21a4e26722aa265ba1c6c7a385)

## 1. Deliverables

The PR body's **Test evidence** section is where a later reader checks each order once the branch is gone.

- **D1 specification correction — met.** Order `test-first`; test `KitSpecificationTest`; failing run `2e4b02acc` (base worktree) output identifier `pm-core/maven-2026-12-21-155928.log`; commit `2e2c09983` (test commit `648cdfe01`). The id grammar and `kit` schema patterns are unchanged and pinned by the test; owed-outside rows are present and asserted.
- **D2 plain-name rules in `ShippedLabelsCheck` — met.** Order `test-first`; test `ShippedLabelsCheckTest`; failing run `2e4b02acc` (base worktree) output identifier `pm-core/maven-2026-12-21-160014.log`; commit `ad885e629` (test commit `bc33f85bb`). Both `shipped_name_not_an_id` (digit-start, 49-char) and `shipped_name_duplicate` have fixtures and matched controls. The pre-existing `sameShortNameInTwoDomainsDoesNotCollide` assertion was intentionally reversed to `sameShortNameInTwoDomainsIsReported` as the spec requires; the merged main fixture test was reconciled in `0704d496e` for the new rule.
- **D3 `KitVocabulary` — met.** Order `test-first`; test `KitVocabularyTest`; failing run `2e4b02acc` (base worktree) output identifier `pm-core/maven-2026-12-21-160045.log`; commit `a48cec7ec` (test commit `a56dbf73d`). Each refusal has a fixture and matched control; the seed over the six compiled ecosystems is valid. Review fixes added duplicate-definition refusal and single-source seed definitions in `0bddff369`/`e2fc38d86`.
- **D4 match rule and layer order — met.** Order `test-first`; test `TaskLabelsTest`; failing run `2e4b02acc` (base worktree) output identifier `pm-core/maven-2026-12-21-160103.log`; commit `7b98fb8be` (test commit `b4e955f6e`). The six example table rows are parameterized fixtures, the closure/per-axis/universal controls pass, and the generator-driven property test asserts no matched item comes from another ecosystem.
- **D5 `provides` check — met.** Order `test-first`; test `ProvidesCheckTest`; failing run `2e4b02acc` (base worktree) output identifier `pm-core/maven-2026-12-21-160123.log`; commit `cbac317e4` (test commit `31756f3d1`). Conflicting switch-on at registry/project/epic levels, replacement, whole-set re-check, complete pair ordering and the no-`provides`/`refines` controls pass; review fixes in `e2fc38d86` added effective replacement candidate and globally sorted conflict checks.

Per-head test runs (`module-tests` = `package`, `test-compile` = `package -DskipTests`): `0ba56b5a5` logs `default/maven-2026-12-21-170004.log` and `...-170745.log`; `cdaada603` `...-175855.log` and `...-180545.log`; `6e385fbe8` `...-184203.log` and `...-184915.log`; `0704d496e` `default/maven-2026-12-22-002430.log` and `...-003108.log`; `e2fc38d86` `default/maven-2026-12-22-011511.log` and `...-012159.log`. `0bddff369` and `24710c342` had targeted kit tests and a pre-commit run that hit a pre-existing local JGit classpath failure in untouched `pm-provider-git` (also reproduced at base `2e4b02acc`); full verify was green on `0704d496e`, `6644d68cb` and the final head `e2fc38d86` (`default/maven-2026-12-22-005932.log`), with coverage green (`...-012211.log`) and both integration profiles green (`pm-core/maven-2026-12-22-012906.log`, `pm-runtime/maven-2026-12-22-013049.log`).

## 2. Personas and skills

- **D1:** persona `documenter` (`persona-documenter`), domain skill `pm-documents:ref-asciidoc`; **D2–D5:** persona `implementer` (`persona-implementer`), domain skills `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:java-lombok`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`. No deliverable declared `skills: none`; no surface-drift skills were added.
- **Honest note:** the main context did not explicitly load these declared skill/persona skills with the `skill` tool before working; their standards were applied from the repository `CLAUDE.md` conventions. The self-review sub-agent was instructed to load `persona-code-reviewer`. This is recorded under §7.

## 3. Hypotheses

- **HYPOTHESIS: shipped short names fit the id grammar and are unique across domains — not shown by reading.** Confirmed as undecidable here: the descriptors live in `plan-marshall-mcp`; the new build check rules (`ShippedLabelsCheck.java:84,379-410`) decide it and the owed-outside row records that the assembly build test is owed there.
- **HYPOTHESIS: the package is `de.planmarshall.core.kit` — confirmed.** The package was created and used as specified in `pm-core/src/main/java/de/planmarshall/core/kit/` (the documentation repository's `module-structure.adoc` was not read because the stay-inside-repository rule forbids reading outside this checkout; the plan and repository ledger reference `core.kit`).

## 4. Findings

- **Self-review round 1:** 9 findings (stale `core-domain.adoc`, KitLayer/ADR wording, refusal Javadocs, duplicated patterns/ecosystems, weak spec assertions). All fixed in `a151596d3`; round 2 reported "no open findings".
- **CodeRabbit first review (6e385fbe8):** 3 inline threads (fresh-clone test command, replacement-key candidate, all-pairs conflicts) and 13 additional comments plus 2 architecture findings (existing-extension/shipped-name reconciliation; stale replacement suppression). All code/test/doc items were fixed in `0bddff369`; existing-extension reconciliation and replacement divergence were documented in ADR `core-kit/005`/`ProvidesCheck` and the replacement divergence was fixed with effective replacement tests. All 3 threads were replied to with commit evidence and resolved.
- **CodeRabbit second review (6644d68cb):** 4 inline threads (ItemLabels caller precondition wording, replacement preconditions doc, effective replacement candidate, sorted complete conflict list). All fixed in `e2fc38d86` with tests; all 4 threads replied to and resolved.
- **Sonar:** 25 issues on `0ba56b5a5` fixed in `cdaada603`/`6e385fbe8` (remaining 11 `S1192` fixed by constants; `S1845`/`S3776`/`S2583`/`S2589`/`S5778` fixed), one `S135` fixed in `6644d68cb`; final read at `e2fc38d86` confirmed 0 open issues and gate OK.
- **CI:** first run failed Sonar Quality Gate (reliability rating); fixed by `cdaada603`/`6e385fbe8`; final CI run `50940100369` on `e2fc38d86` was green (all build and integration checks, Dependency Review, SonarCloud).
- **Additional comments after merge:** `ShippedLabelsCheckTest` on merged main was reconciled in `0704d496e` for the new duplicate-name rule (distinct fixture names in `refusedTechnologyDescriptorStaysForLaterChecks`, expected duplicate rule on `no-rule.json`).

## 5. Reviewers

- **coderabbit (required; `quota_limited: true`, `review_complete_after_handling: true`):** triggered `2026-12-21T16:50:33Z`; refused on quota repeatedly (next allowed windows waited 90 minutes each per policy); re-triggered `18:41:58Z`, `20:12:08Z`, `21:44:46Z`, escalated `@coderabbitai full review` `23:17:20Z`; reviewed `6e385fbe8` at `23:28:06Z` and `6644d68cb` at `00:50:35Z`; all findings handled and threads resolved; qualifying review on record, so the standing `review_complete_after_handling` exemption applied to later heads; final `review-gate --required-reviewer coderabbit` on `e2fc38d86`: `merge_allowed: true`, `all_handled`.
- **sourcery (optional; `quota_limited: true`, `review_complete_after_handling: false`):** triggered `16:50:46Z`; refused (`16:50:51Z`) because the monthly reviewed-lines allowance was exhausted; optional and not gating; no qualifying review exists.

## 6. Operator questions

None asked; no free-text operator messages beyond the run invocation.

## 7. Rule check

- **Guard:** `guard: none on this harness (unenforced)`; no guard log is available to cite. The checks below count the run's own actions.
- **Shell / file operations:** used shell read/search commands (`grep`/`cat`-class `grep -o`, `grep -n`, `grep -rn`) where the file tools were required; used shell `cp`/`rm` for the base-tree evidence copies and cleanup, and an accidental shell invocation with `2>/dev/null || true` (a non-existent `execute-tools` typo) violating one-command/no-separator rules; used `date`/`git` shell commands for status/log/fetch/merge as needed. No guard refusal occurred.
- **Executor/builds:** all Maven builds went through `python3 .plan/execute-script.py plan-marshall:build-maven:maven run`; `env LC_MESSAGES=C` was prepended as a locale workaround for two pre-existing locale-dependent `AsciidocLinkCheckerTest` failures (the same workaround noted by PLAN-KIT-05); no `javac`, direct Maven wrapper, `gh`/`glab`, `python3 -c`, or `sleep`. One pre-commit run hit the learned timeout bound (`status: timeout`, 706s, log `default/maven-2026-12-21-173927.log`) and was followed by a split/re-run; a later pre-commit run failed in untouched `pm-provider-git` with the local JGit `RefStorageFormat` classpath failure that also fails on base `2e4b02acc`, then the full verify at the merged head was green.
- **Personas/skills:** declared persona and domain skills were not explicitly loaded with the `skill` tool in the main context before work (standards applied from `CLAUDE.md`); self-review sub-agent was instructed to load `persona-code-reviewer`. No skill was dropped from a report.
- **Git/worktree:** used worktree-create, push, merge `origin/main` with the required trailer, merge queue, `git worktree remove` (never force), and the sanctioned prune/switch-and-pull verbs; no stash/restore/checkout/rebase/force push. `.plan/temp` and returned CI body slots were the only `.plan/` writes besides the base-evidence owner marker and progress file; the merge commit brought main's tracked ledger changes without editing `.plan/orchestrator`.
- **Spec read / skew:** `spec_source: ledger_worktree`; no `spec_differ` marker; `executor-skew: match` (executor `0.1.2304`, lane `0.1.2304`); build-routing `auto` with executor present.
- **Sub-agents/restarts:** one self-review sub-agent session (rounds 1 and 2; round 1 findings fixed in `a151596d3`, round 2 none open); no killed sub-agent, no session restart, no model switch (deepseek-v4.1-flash/high throughout).

## 8. Build server

Setup preflight: `down`, reason `unreachable`; resolve also reported `down`/`unreachable`. `build-routing` answered `auto` (executor present). Every build's `[BUILD-SERVER] resolved build` line reported `requested=auto, resolved=in_process, reason=unreachable, mechanism=in_process_fallback`: all builds (including targeted and base-evidence runs) were `in_process_fallback` with reason `unreachable`; no `daemon_longpoll`, no `degraded` result, no `launch-fault-retry`, no `executor_absent_from_worktree`, no killed jobs. One pre-commit run reached the learned timeout bound (706s, log `default/maven-2026-12-21-173927.log`); no `runtime_stamp_reason` was carried by resolve.

## 9. Residue

- None open. The base worktree was removed cleanly before landing, the plan worktree and branch were removed/pruned, and main was updated through `switch-and-pull` to merge commit `b08c54128a4dec21a4e26722aa265ba1c6c7a385`.
- Owed outside recorded in `doc/plans/owed-outside.adoc`: the shipped descriptors' real labels/provides/short names and the assembly build test (`plan-marshall-mcp`); cross-repository specification cells (`plan-marshall-documentation`).
- Raw evidence logs remain under `.plan/local/plans/NO_PLAN/build-results/`.
