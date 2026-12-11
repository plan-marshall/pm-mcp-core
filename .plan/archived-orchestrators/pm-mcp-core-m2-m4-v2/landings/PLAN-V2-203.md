# Landing Analysis: PLAN-V2-203 — the repeated test helpers become generators of the module artifacts (shipped as two pull requests; all three deliverables built; no blocker, no layer-3 defect, minors and documentation gaps)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #792 and #793 (merge commits `c8006f49b` and `5a7d087d1`, 2026-12-07)

> Landing record, written by the `analyze` verb on 2026-12-07 (thirty-first pass) from the lane's landing message
> `rb-v2-203-generators-for-the-repeated-test-helpers-001` (a lead, not a fact; `total_tokens` and `plugin_version`
> unknown, so `landing-check` reports it incomplete: the recorded runbook-lane defect, no new line), the two merged
> changes (78 and 53 files), the review numbers re-read through `runbook_lane review-gate` for both pull requests (0
> unresolved threads, 0 body findings, `merge_allowed: true` on each: equal to the landing) and one read-only three-layer
> leaf (`execution-context-level-3`). The harness is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`. No build, test
> or mutation run was repeated here; the lane's build, mutation and Sonar job ids are its own and not re-verified. Sonar:
> the lane's `0` issues at `3014e2070` and `2ff065599` with the gate OK are not re-verified at the merged heads.
> **The orchestrator re-read no point of this landing; every finding below is the leaf's reading (the leaf itself
> reproduced the base counts by `git grep` at `c8006f49b^`) and is recorded as an unverified lead.** The landing carries no
> blocker and no major, so no re-read of a load-bearing point was owed.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the new generators in the module artifacts | **shipped as specified** | `RuntimeGenerators.versions()` (`VersionGenerator.java:27-36`, `RuntimeGenerators.java:50`), the pull-request fixture and forge names in `pm-provider-ci:tests` (`PullRequestFixtureGenerator.java:28-45`, `ForgeNameGenerator.java:29-39`), commit ids and repository names in `pm-provider-git:tests` (`CommitIdGenerator.java:32`, `RepositoryNameGenerator.java:34-35`); each has its own many-draw test, and `FailingExitCodeGeneratorTest`, `PlanIdGeneratorTest` and `WordGeneratorTest` are widened to 100 draws with their format assertions kept |
| D2 the pm-runtime test tree switches to the artifacts' generators | **shipped as specified, one count short** | 67 conversions (the lane says 66); the counts reproduced at the base of #792: `letterStrings`+`toLowerCase` 75 lines in 55 files, `"(plan|project)-` 44 lines in 24 files, at HEAD 1 and 11 (each of the 11 is a fixture constant or a contract); no `@Test`, `@ParameterizedTest` or `@Nested` line is removed in either diff (`git diff -G`) |
| D3 the provider sweep | **shipped as specified** | the two `Fixture` records and `fixture()`/`branch()`/`path()`/`unsortedPaths()` are deleted (`GitHubCiProviderTest.java:801`, `GitLabCiProviderTest.java:550`); both adapter POMs declare the `pm-provider-ci` test-jar (`pom.xml:157-162` manages the version; CLAUDE.md lists the consumption); 8 `word()` copies delegate to `CoreGenerators.lowerCaseWords`; commit ids and names come from `GitGenerators` |

The landing's split into two PRs is the operator's word ("Split by module family") and keeps each under the spec's
100-file cap (78 and 53). The lane's report is true on every deliverable; it is wrong or stale on three of its residue
statements (L2-3, L2-4, L2-5 below).

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, role `orchestrator.analyze`) for both pull requests —
  reason: the landing is one plan and the two PRs are one deliverable set cut by module family, so one reading holds the
  whole comparison (the counts, the removed-line scan and the generators' value ranges).
- **Orchestrator re-reads:** none beyond the base-count reproduction; the leaf's points are recorded as leads (see the
  header).
- **Verdict:** layer 1 findings (drift only); layer 2 findings (minors); layer 3 clean (no defect makes a test wrong).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 (info) | the spec's counts were stale at its base (68 lines / 52 files, 39 / 22); the lane re-measured 75 / 55 and 44 / 24 and the leaf reproduced both exactly | checked | confirms | spec Re-Ground Records |
| L1-2 (info) | the spec's Expected Surface says "about 93 files"; the diffs touch 131 (78 + 53), about 21 of them the quality gate's import-order rewrites the spec did not foresee; the 100-file cap holds per PR | checked | refutes | spec Expected Surface |
| L1-3 (minor) | D3 says the `word()` copies are "replaced" but its Done-when counts only classes that declare `word()`; at HEAD 14 private `word()` wrappers remain (8 in providers, 6 in pm-runtime, all delegating) and about 22 further pm-runtime classes keep a private `name()`/`lower()` whose body is `CoreGenerators.lowerCaseWords(3, 12).next()`; the spec never says whether delegating wrappers count as gone | checked | refutes | spec D3 |

**Layer 1 verdict:** findings — 3 (one minor, two infos).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | the five generators (see above) | `VersionGeneratorTest` (`:36` regex, `:54` factory), `PullRequestFixtureGeneratorTest` (sha regex `:46`, descending paths, distinct, positive project id), `ForgeNameGeneratorTest`, `CommitIdGeneratorTest` (`[0-9a-f]{40}`, distinct), `RepositoryNameGeneratorTest` (`[g-z]{4,12}`, 100 distinct); the PR's "no patch" mutation fails `:36` and `:54` | none | checked |
| D2 | `CoreGenerators.lowerCaseWords`, `RuntimeGenerators.{words,shortWords,planIds,projectIds,versions}` | the existing suites, unchanged in assertions (the one exception is an argument change in `JobRecoveryStepTest`) | `FileChangeObserverTest:441` (a comment moved by the gate), `SubprocessProbes.java:32` (two imports swapped), `HeadlessBlockTest` loses its trailing newline | checked |
| D3 | the two POMs, the deleted records, the delegating `word()` bodies | the adapter tests now read `CiGenerators.pullRequests()` | 10 production files that differ only in import order or blank lines (9 of #793 and `SubprocessProbes` of #792), 13 `pm-provider-http` test files, 2 `pm-workflow` tests | checked |

- L2-1 (minor) `VersionGeneratorTest.shouldStayInsideTheSupportedRange` (`:47`) compares against the constant under test (`startsWith(VersionGenerator.MAJOR + '.')`), so it cannot fail on a change of `MAJOR`; the `:36` literal regex and the `:54` factory test catch that, and test 1 uses `\d{1,2}`, so a leading-zero mutation such as `%02d` would pass.
- L2-2 (minor) `ForgeNameGeneratorTest` asserts the 3 to 12 length bound on one draw only (`:53`, inside the factory test), so a MIN/MAX mutation (`ForgeNameGenerator.java:32, 35`) passes almost every run; the first test's name says "never name the target" but asserts only lower case (`:35`; the target check is the second test, `:44`, which hard-codes the five letters of `cuioss`); `CommitIdGenerator` has no test that fails on a narrowed hex alphabet.
- L2-3 (minor) **the lane's "double blank lines inside the import block of nine files" is wrong:** the leaf counts about 21 — four production files in #793 (`HttpClient.java:29-30`, `Json.java:23-24`, `Response.java:15-16`, `Result.java:16-17`), sixteen test files in #793 and `IdentifierGeneratorTest:19-20` in #792 (opened at HEAD for seven of them).
- L2-4 (minor) **the lane's "`RoutingTest` still carries the 15th `private static String word()`" is stale:** `git grep` finds no `word()` there; `RoutingTest` already draws `CoreGenerators.lowerCaseWords` inline (`:56`), done by #780.
- L2-5 (minor) **the lane's "four provider sites lose mixed-case variety" is one short:** a fifth, `OptionalAbsenceContractsTest:40` (pm-runtime, plain `letterStrings` before), changed and was not reported; no case-dependent assertion was found in any of the five.
- L2-6 (minor) the plan-id and project-id conversions change the form from `plan-<word>` to `<n>-<word>`: safe (`LockKey.IDENTIFIER` is `[a-z0-9][a-z0-9-]{1,62}[a-z0-9]`, no production code parses a `plan-` prefix, the one prefix contract `plan-<word>.lock`, `RuntimeLogMessagesTest:337`, was kept).
- L2-7 (minor) **documentation the plan changed but did not write (CLAUDE.md "a plan writes the developer documentation of what it changes"):** `pm-runtime/README.adoc:62` and `testing/generators/package-info.java:13` say "the eleven factory methods" while `RuntimeGenerators` now has twelve (`versions()` added, `RuntimeGenerators.java:50`) and the README's factory list omits it; `pm-provider-ci/README.adoc:26-30` and `provider-ci.adoc:256-257` still describe `pm-provider-ci:tests` as holding only the `RepositoryRef` generator and say the adapters "may consume" it; `pm-provider-git/README.adoc:35-37` lists neither `commitIds()` nor `repositoryNames()`; the new ADR `provider-ci/012` is not in the module's decision list (`provider-ci.adoc:292-298`).
- L2-8 (info) `doc/adr/012-generator-artifacts.adoc` and the new ADR `provider-ci/012` match the code; `doc/adr/026` is not touched; the residue the lane reports for `RelayVersionCheckTest:78` (disjoint majors by design) and `HarnessEnrolmentSchemaParityTest:182` (a two-part `major.minor` string) is true.
- L2-9 (info) `VersionGenerator` fixing the major at 1 weakens no test: `HeadlessBlockTest:107-113` pins the range edges as literals (`1.0.0`, `2.0.0`, `0.9.9`), and the sites that drew another major (`ProviderVerificationTest:77` and five others) only echo the version into a record or an equality; the leaf grepped each `version()` call site and did not exhaustively read every use in all 13 files.

**Layer 2 verdict:** findings — 9 (all minors and infos); the 15 added test methods are consistent with the PR totals rising 14307 → 14322.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `PullRequestFixtureGenerator.java:37` | two independent `letterStrings(3,20)` draws for base and head branch | they can be equal (about 1 in 140,000 at the minimum length); no consuming test requires them to differ (not every test in both adapters was read) | info (not shown by reading) |
| L3-2 | `PullRequestFixtureGenerator.java:31`, `CommitIdGenerator.java:25, 32` | none | the 40-hex expression is written in two artifacts on purpose (the ci and git artifacts may not depend on each other; ADR `provider-ci/012`) | minor |
| L3-3 | `ForgeNameGenerator.java:29` | a changed `OWNER` | the alphabet `abdefghjklmnpqrtvwxyz` (a to z minus `c`, `i`, `o`, `s`, `u`) is coupled to `OWNER='cuioss'` (`GitHubCiProviderTest:87`, `GitLabCiProviderTest:89`) by a literal only | info |
| L3-4 | `WorktreeShaDigestTest.java:90` | none | the names generator narrowed from a-z, 1..10 to g-z, 4..12; the test sorts paths by byte order against an independent digest, so it does not depend on the alphabet or the length | minor |

No generator produces a value its consumers cannot accept: `VersionGenerator` has no leading zero (Java ints concatenated;
major 1, minor and patch 0..99), the head sha is 40 hex characters from the seeded source (the old fixture drew letters,
not hex), and `RepositoryNameGenerator` cannot read as a hex commit id.

**Layer 3 verdict:** clean — no defect that makes a test wrong; two minors and two infos.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Dependencies | never add a dependency or plugin without asking | conforms | only the named `pm-provider-ci` test-jar in two POMs, listed in CLAUDE.md's Generator Artifacts and managed in the root POM (`pom.xml:157-162`); the enforcer admits `pm-provider-ci` (`pom.xml:338-339`); `BuildGuardsIT` not run here |
| CLAUDE.md § Code Standards | JUnit 5 only, data from `cui-test-generator`, no `Random`/`UUID`, no Mockito | conforms | grep of the new files is empty |
| CLAUDE.md § Code Standards | a literal stays only where it is the contract | conforms | `plan-<word>.lock`, `project-a/b`, `1.5.0`, `1.0.0`/`2.0.0`/`0.9.9` kept; contract comments added on the generator regexes |
| CLAUDE.md § Code Standards | assertion messages 20 to 60 characters | conforms (sampled) | shortest read 21; the scanner was not run |
| CLAUDE.md § Code Standards | a record of four or more components carries `@Builder` | conforms | `PullRequestFixture` (7) has it |
| CLAUDE.md § Code Standards | no hand-written fakes | conforms | none added |
| CLAUDE.md § Module Documentation | a plan writes the developer documentation of what it changes | deviates | L2-7 |
| spec Standing Constraints | a repeated expression goes into the module's artifact | deviates (thin) | L1-3: 14 delegating wrappers and about 22 private `name()`/`lower()` helpers remain |
| junit-core | a test must be able to fail | conforms (weak spots minor) | L2-1, L2-2 |

## Minors kept here (no deliverable)

Per the default profile only majors become deliverables, and there is none. The minors are residue; the documentation gaps
(L2-7) and the generator-test weak spots (L2-1, L2-2) belong to the test-design rework and are appended to PLAN-V2-141 (an
open staged plan, R22), per the profile's *Handling leftovers*.

| Finding | Severity | File:line |
|---------|----------|-----------|
| L2-1, L2-2 | minor | `VersionGeneratorTest.java:36, 47`, `ForgeNameGeneratorTest.java:35, 53`, `CommitIdGeneratorTest` |
| L2-3, L2-4, L2-5, L2-6 | minor | the lane's three stale residue statements and the id form change |
| L2-7 | minor | `pm-runtime/README.adoc:62`, `package-info.java:13`, `pm-provider-ci/README.adoc:26-30`, `provider-ci.adoc:256-257, 292-298`, `pm-provider-git/README.adoc:35-37` |
| L1-3 | minor | the 14 delegating `word()` wrappers and about 22 private `name()`/`lower()` helpers |
| L3-2, L3-4 | minor | `PullRequestFixtureGenerator.java:31`, `WorktreeShaDigestTest.java:90` |

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none).
- Duration: not measured by the lane.
- Anomalies: the quality gate's import-order rewrite touched about 25 files the plan does not otherwise change (10 production files); `SubprocessJobRunnerTest.parserReceivesTheCutFact` failed once under load (the job settled after 138 s against its own 2-minute bound while an 18-minute reactor held the machine) and passed alone and in the two later full runs; one `verify -Pcoverage` timed out at the client's learned bound of 435 s with 10776 tests green and passed at `--timeout 1751`; a stale `target/test-classes/META-INF/services` entry for the deleted `RecordingResolverProvider` broke the endpoint tests until `clean verify -Ppre-commit`; the question tool recorded "One PR of 130 files, cap waived" while the operator's later message said "Split by module family", and the lane followed the later word.

## Routing and Merge Behavior

- Review: `coderabbit` (required, `quota_limited`) reviewed both (#792 `3014e2070`, #793 `ebdbfbdd4`; refused #793 on quota at 10:23:47Z and re-triggered after the 90-minute wait), one minor finding answered with a stated reason (the major fixed at 1 by design); `sourcery` quota-limited, not gating. Re-read: 0 unresolved threads, 0 body findings and `merge_allowed: true` on both — equal to the landing. `review_body_findings_handled` (0 of 0) is not re-verified from the progress file.
- CI/merge: both merged through the merge queue (`c8006f49b`, `5a7d087d1`).
- Sonar: `sonar_open_new_issues=0` is the lane's; not re-verified at the merged heads.
- Collisions: the gate predicted three shared test files with the 273 spec (`GitMetadataJobTest`, `EgressJobTest`, `WorkerJobTest`) and two with 268; none surfaced at merge. The lane's standing-rules read at `r8` is the file's revision.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-V2-203 --status shipped`
- [x] row `pr` stamped — `#792, #793`
- [x] row `landing` stamped — `landings/PLAN-V2-203.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-v2-203-generators-for-the-repeated-test-helpers`
- [x] epic.md reconciled: the 203 landing entry, the append to PLAN-V2-141
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated; the message and the pair archived

## Follow-Ups

- No plan is staged for this landing: it carries no major and no layer-3 defect.
- The documentation gaps and the generator-test weak spots are appended to PLAN-V2-141 as residue (R22).
- The 14 delegating `word()` wrappers and about 22 private `name()`/`lower()` helpers (L1-3) are the spec's own open question (do delegating wrappers count as gone?) and stay recorded here; the operator may fold them into 141 on a word.
