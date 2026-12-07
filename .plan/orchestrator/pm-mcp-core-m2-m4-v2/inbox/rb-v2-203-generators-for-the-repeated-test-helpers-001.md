envelope_version=1
sender_type=plan
sender_id=rb-v2-203-generators-for-the-repeated-test-helpers
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-07T13:26:38Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-203-generators-for-the-repeated-test-helpers
epic=pm-mcp-core-m2-m4-v2
pr=#792,#793
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2247
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# PLAN-V2-203 — the repeated test helpers become generators of the module artifacts

Standing rules: **r8 (2026-12-03)**, read in full before the work; the spec names r7, the file is at r8, and R22
binds the orchestrator only. Rule ids read and applied: **R05, R06, R07, R10, R16, R19, R20** (the spec's own list).
R17's links check is void per its amendment of 2026-11-23 and no Done-when asks for it.

The plan landed as **two pull requests** because its standing constraint caps one pull request at 100 files and
prescribes the cut by module family (see § Operator questions):

* **#792** — the pm-runtime family: `RuntimeGenerators.versions()` and the whole runtime test tree's switch to the
  artifacts' word, plan-id, project-id and version generators (78 files). Merge commit
  `c8006f49b96ec3b75a576d1678f02f3c592b7e74`.
* **#793** — the providers: the pull-request fixture, the forge name, the commit id and the repository name in
  `pm-provider-ci:tests` and `pm-provider-git:tests`, the two adapter POMs and the whole provider test sweep
  (53 files). Merge commit `5a7d087d18e725c13a9420aab2c7a9d44c1aa8d1`.

## 1. Deliverables

Per Done-when, with the `order` §1 of the lane defines and the artifact behind it. The per-line evidence is in the
**Test evidence** section of each pull request body (that is where the order survives the squash).

* **Deliverables 1 to 3** — met. D1: five generators, each with its own test that draws many times
  (`VersionGeneratorTest`, `PullRequestFixtureGeneratorTest`, `ForgeNameGeneratorTest`, `CommitIdGeneratorTest`,
  `RepositoryNameGeneratorTest`), plus `FailingExitCodeGeneratorTest`, `PlanIdGeneratorTest` and `WordGeneratorTest`
  widened from one draw to 100. D2: 66 runtime test files converted. D3: the two `Fixture` copies and their
  `fixture()`/`branch()`/`path()`/`unsortedPaths()` helpers deleted, `pm-provider-ci:tests` declared in both adapter
  POMs, 8 `word()` copies delegating to `CoreGenerators.lowerCaseWords`, commit ids and names from `GitGenerators`.
  `order: none` for the conversions themselves (they are the diff, proven by the suites).
* **The counts before and after are in the pull request body** — met. #792 carries the two runtime rows with their
  `git grep` commands; #793 carries the two provider rows. Measured at the plan's base head of `main`, not at the
  spec's `3ba79c4f`: `letterStrings`+`toLowerCase` in `pm-runtime/src/test` 75 lines in 55 files → 1 (the
  `WordGenerator`'s own body, which R16 keeps); `"(plan|project)-` 44 lines in 24 files → 11 (fixed fixture constants,
  one lock-file name and one distinctness marker); provider `static String word()` 8 declarations → 8 delegating
  bodies; provider `Fixture` records 2 → 0. `order: none`.
* **The two provider `Fixture` copies are gone / each new generator has a test / the suites keep their per-class test
  counts** — met. No test method is removed anywhere in either diff (the review sub-agent scanned every `-` line); the
  three single-draw generator tests were replaced by strictly stronger many-draw forms. `order: none`.
* **A scratch mutation of one converted site fails its test where the format is the contract (reported)** — met.
  `order: **mutation-after**`: `VersionGenerator.next()` was mutated to yield `1.<minor>` (no patch) at commit
  `820f909c8`; `VersionGeneratorTest` failed at `VersionGeneratorTest.java:34` and `:54`, output identifier
  `.plan/local/plans/NO_PLAN/build-results/pm-runtime/maven-2026-12-07-080406.log` (the file exists and records
  `BUILD FAILURE`, 2 of 4 tests failed). The mutation was reverted; the tree is clean.
* **Build** — met, all green on the merge heads. #792 (`3014e2070`): `verify -Ppre-commit` (job
  `c4169f56244b4f9a9fdbdaa55fb27e76`), `verify` (14307 tests, job `109bb7cd96494160a384b47feae8965d`), `verify
  -Pcoverage` (14307, job `e0f3181787904c908385b5fb3aa2f7ce`), `verify -Pintegration-tests -pl pm-runtime -am` (44,
  job `29020270a97a4fab98a4f1629db94cc2`). #793 (`2ff065599`): `clean verify -Ppre-commit` (job
  `533d27a4f2bd45a981262ca1e65b8c4f`), `verify` (job `17a207c9e6b645cdb93380d0ff631701`), `verify -Pcoverage` (14352
  tests, job `ad8b324bf5ac4ba691cb3b8cda29ad64`). The six modules' own `verify` is part of each reactor run, and the
  per-head test runs are those runs. `order: none`.
* **Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator** — met,
  measured: `count_status: confirmed`, `open_issue_count: 0` at `3014e2070` (#792) and at `2ff065599` (#793); the
  quality gate is `OK` on both; no dismissal was recorded (`operator-selected: none`). `order: none`.

## 2. Personas and skills

* production code (the five generators): `persona-implementer`; module tests: `persona-module-tester` was not named by
  the spec, whose deliverables all declare `Persona: implementer`, so `persona-implementer` was applied throughout and
  the test-writing rules were taken from the declared domain skills; documentation: `persona-documenter` for the two
  ADRs; every self-review round and every PR comment: `persona-code-reviewer`.
* D1 declared `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and
  `pm-dev-java-cui:cui-testing`; D2 and D3 declared `java-core`, `junit-core` and `cui-testing`.
* `skills added: none` — the sweep stayed inside the modules the spec's Expected Surface names (`pm-runtime`,
  `pm-providers`); the one file outside it (`doc/adr/012-generator-artifacts.adoc`) is the repository-level generator
  convention the plan extends, which R19 counts as shared bookkeeping, not surface.

## 3. Hypotheses

* "new generator classes in `CiGenerators`, `GitGenerators`, `RuntimeGenerators` and their tests" — **confirmed** at the
  plan's base head: `RuntimeGenerators` had eleven factories and no `versions()`; `CiGenerators` held `repositoryRefs`
  only; `GitGenerators` held `credentials`, `trailers`, `commitMessages`; no version, pull-request-fixture, commit-id,
  repository-name or forge-name generator existed.
* The spec's OBSERVED counts were stale (39 lines in 22 files for `"(plan|project)-` at `3ba79c4f`; 68 lines in 52
  files for the lower-cased word): at the plan's base head they were 44/24 and 75/55. The report states the re-measured
  numbers; the spec's Re-Ground Records already say the counts move.

## 4. Findings

* **Self-review (round 1, `persona-code-reviewer`, adversarial lenses)** — six findings, all disposed of:
  1. *major* — D2 incomplete: `EndpointVerificationTest:93` and `HeadlessBlockTest:106` (versions) and
     `UnservedWantTest:37` (commit id) still hand-built. Fixed in `7e667c97f` (the version sites now use
     `versions()`, and `HeadlessBlockTest.minor()` is deleted as it lost its only caller).
  2. *major* — the branch was 128 files against the spec's 100-file cap. Fixed by the split into #792 and #793 after
     the operator's instruction.
  3. *minor* — the PR body announced "the commands below" and printed none. Fixed: both bodies carry the `git grep`
     commands.
  4. *minor* — two claims were false: `ForgeNameGenerator` said the owner carries "eight letters" (it carries five) and
     `VersionGenerator`/ADR 012 attributed the `>=1.0.0 <2.0.0` range to the product's profiles (it is the profile
     fixtures' range). Both corrected in `7e667c97f`.
  5. *minor* — the `word()` row of the counting table compared 14 declarations with "0 copies of the arithmetic".
     Fixed: both cells now measure the same thing.
  6. *info* — the quality gate's import-order rewrite touches ~25 files the plan does not otherwise change (10 of them
     production code of `pm-provider-http`, `pm-provider-sonar` and `pm-provider-gitlab`). Kept and committed, as
     `CLAUDE.md`'s quality-gate rule prescribes ("rewrites files … review every resulting diff and commit it"); the
     rewrite also leaves double blank lines inside the import block of nine files, which is the recipe's own output and
     is reported as residue rather than hand-edited.
* **PR comments** — one finding: CodeRabbit, `pm-runtime/.../ProviderVerificationTest.java:77`, *minor*: `toolVersion`
  no longer varies the major version. Disposition: answered in the thread with the stated reason —
  `versions()` fixes the major at 1 because the harness-profile fixtures' range is `>=1.0.0 <2.0.0`, the site is one of
  the spec's cited version expressions, and the probe branches on no major — and the thread was resolved. The narrowing
  is recorded as a bounds exception beside `HarnessListingsTest` (the `.0.0` shape) and `RelayVersionCheckTest` (which
  keeps its own helper because its callers need disjoint majors). Progress line:
  `finding: coderabbit inline inline-1 — stated reason (major fixed at 1 by design), thread resolved`.
* **No pre-existing assertion was removed or relaxed** (review sub-agent's scan of every `-` line).
* **Load-induced flake, not a defect**: `SubprocessJobRunnerTest.parserReceivesTheCutFact` failed once inside the very
  first quality-gate run of #792 (the job settled after 138 s against its own 2-minute bound while an 18-minute reactor
  held the machine); the class passes alone (107 tests, 55 s) and the two later full runs are green.

## 5. Reviewers

| reviewer | role | result | head reviewed | trigger history |
|---|---|---|---|---|
| coderabbit | required, `quota_limited`, `review_complete_after_handling` | **reviewed** | #792 `3014e2070`; #793 `ebdbfbdd4` | triggered on both; refused #793 on quota at 10:23:47Z, re-triggered after the 90-minute wait and reviewed; no re-trigger after the later push, because its qualifying review covers every head of #793 |
| sourcery | optional, `quota_limited` | **refused** (quota: 10,000 reviewed lines for the month, resets 21 December 2026) | — | triggered on both; not a gate |

Standing review authorization was not needed: both PRs carry a qualifying review. `review-gate` reported
`merge_allowed: true` on both heads (`required_review_missing` never fired).

## 6. Operator questions

1. **Asked** (with the facts of the 100-file cap): "The spec's Standing Constraints say 'No more than 100 files per
   PR …'. The branch now changes 130 files … How should the delivery be shaped?" — options: *Split by module family
   (Recommended)*, *One PR of 130 files, cap waived*, *One PR without the quality-gate rewrite*.
   **The question tool returned "One PR of 130 files, cap waived"; the operator then sent the message "Split by module
   family", and the run followed that later instruction**: #792 carries the pm-runtime family, #793 the providers.
2. **Free text**: "Split by module family" — taken as the authoritative answer to question 1 (it contradicts the option
   the tool recorded, and it is the later of the two).

No other question was asked; no rule was bent on an unselected option.

## 7. Rule check

* `guard: none` on this harness (OpenCode has no pre-tool-use hook) — **unenforced**, so "all kept" is not claimed and
  no guard-log line exists for the run. The run's own actions were checked against §1: every script went through
  `.plan/execute-script.py`; every build through the resolved `build` commands (the routed daemon submitted each one);
  every CI action through `ci`; no `gh`/`glab`, no build wrapper, no test binary, no `python3 -c`, no `sleep`. Files
  were read and searched with the file tools only (no shell `cat`/`ls`/`grep`/`find`/`sed`, no `git grep`); the only
  shell writes were git's own (`git apply`, `git -C … add/commit/merge/fetch`), each a single command with no pipes.
  Temp state went to `.plan/temp/` and the one `ci` body slot.
* **Three sub-agents edited the worktree** for the mechanical sweep (one per package partition), each given §1 verbatim
  as its rules and told to run no build and no git state command; their output was checked by the compiler, by the
  module suites, by the self-review sub-agent's line-by-line reading and by the diff review. That delegation is
  reported here because §1's rules bind a sub-agent's actions as the run's.
* **Spec read**: `spec_source: ledger_worktree` (the shared ledger worktree's copy), no `spec_differ` marker.
* **Executor skew**: `match` (executor 0.1.2247, lane 0.1.2247).
* **Build-bound expiries**: the first `verify -Pcoverage` of #792 came back `timeout` at the client's learned bound of
  435 s with 10776 tests already green; it was resubmitted with `--timeout 1751` and passed (683 s). Recorded, not
  retried blindly.
* **One `merge` before the gate of #793** left a stale `target/test-classes/META-INF/services` entry for a class main
  had deleted (`RecordingResolverProvider`), so the endpoint tests errored at setup; the gate was re-run as
  `clean verify -Ppre-commit` and passed. No source change was made to silence it.

## 8. Build server

* Setup preflight: **down** (`unreachable`) at the plan's start; every early build ran `in_process_fallback`
  (mechanism recorded on each `[BUILD-SERVER] resolved build` line). The daemon came up during the run and the rest
  routed (`daemon_longpoll`): #792's four gates, #793's pre-commit, verify and coverage runs, and the `clean` re-run.
  Fallback entries: one `in_process_fallback` chain until the daemon appeared (7 builds), then routed only; no
  `degraded` results, no `launch-fault-retry`, no `killed` job.
* `runtime_stamp_reason`: none reported by resolve; `plugin_version` is `unknown` (the seam reports no bundle version for
  this flat install) and is written as such.

## 9. Residue

* The quality gate's import-order rewrite leaves **double blank lines inside the import block** of nine files
  (`pm-provider-http` `Json`/`Response`/`Result`/`HttpClient`, `pm-provider-sonar` `SonarIssue`, and the provider test
  generators). It is the recipe's output, identical on both branches; a later plan that owns those files should fix it
  or the gate's configuration should stop producing it.
* `pm-core/src/test/java/de/planmarshall/core/routing/RoutingTest` still carries the 15th `private static String word()`;
  it is outside this plan's Expected Surface and outside its counting population.
* `RelayVersionCheckTest` keeps its own `version(int, int)` helper by design (disjoint majors); a `versions(int, int)`
  overload would let a later plan convert it.
* The two providers' `word()` helpers now draw lower-case words only; the four sites that previously drew mixed-case
  letters lose that case variety (noted, no assertion depends on it).
* `pm-runtime/src/test/.../HarnessEnrolmentSchemaParityTest:182` still builds a two-part `major.minor` version; the
  record documents that field as `major.minor`, so it is not a `versions()` site.
