envelope_version=1
sender_type=plan
sender_id=rb-ar-14-baseline-and-skipped-test-fixes
epic=pm-mcp-core-architecture
kind=landing
created=2026-12-13T13:27:25Z

```landing-facts
schema=landing-facts/1
plan_id=rb-ar-14-baseline-and-skipped-test-fixes
epic=pm-mcp-core-architecture
pr=#893
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced).

# PLAN-AR-14 landing — the baseline match, the fingerprint kind and the skipped-test label

Standing rules: **s2 (2026-12-11)**, rules R01, R02, R05, R06, R07, R08, R10, R11, R13, R19, R20 (read in full, s2).

PR #893 merged through the merge queue as `fd12d28100182fbb253702d0132c5b64eefd5809`. Base evidence is a detached worktree at `6fa4bed59fa686e67fd80a6cd7b4eb0046670839` (PLAN-AR-04's merge), removed clean.

## 1. Deliverables

`deliverables_done = 2 of 3`: D1 and D2 met in full; **D3 not fully met as written** (see its row). Every line's order is the one §1 defines; the PR body's *Test evidence* section carries the same table.

### D1 — the counted match and the fail-closed coverage attribution (met)

| Done-when | Verdict | Order | Test | Failing run | Commit |
|---|---|---|---|---|---|
| base holds one diagnostic, plan the same fingerprint three times (other lines, once worse) fails at `6fa4bed5` (all three baseline) and passes with one baseline, two plan-caused | met | test-first | `BaselineVerdictMatchTest.repeatsAreConsumedOnce` | `6fa4bed5`, `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-13-102135.log`; red commit `48c5a641`, `maven-2026-12-13-085307.log` | `5fe4d397` |
| existing single-occurrence and mixed cases hold at `6fa4bed5` | met (preservation) | test-first | `BaselineVerdictEngineTest` (18 green at the base) | `6fa4bed5`, `maven-2026-12-13-102135.log` | `5fe4d397` |
| `baseDiagnostics == null` + coverage failure of an untouched module fails at base as `baselineDebt`; passes with no debt and the failure attributed to the plan | met | test-first (base) + mutation-after (the new component) | `BaselineVerdictMatchTest.unobtainableBaseAttributesEverything`; `BaselineVerdictEngineTest.failClosedCarriesEveryFailure` | base `maven-2026-12-13-102135.log`; mutation of `cbcd8643`, `maven-2026-12-13-110346.log` | `5fe4d397`, `cbcd8643` |
| the mixed-case test asserts the lists' contents, not only their sizes | met | none | `BaselineVerdictMatchTest.mixedCaseNamesBothSides` | — (passes at base; a strengthened assertion) | `5fe4d397` |
| a test pairs the verdict's facts with the counts it reports | met | test-first | `BaselineVerdictMatchTest.factsNameTheCounts` | `6fa4bed5`, `maven-2026-12-13-102135.log` | `5fe4d397`, `cbcd8643` |

### D2 — the envelope's kind and message bound (met)

| Done-when | Verdict | Order | Test | Failing run | Commit |
|---|---|---|---|---|---|
| a parameterised test over every `Category` fails at `6fa4bed5` (the category name is no envelope kind) and passes | met | test-first | `FailureFingerprintTest.everyCategoryCarriesTheEnvelopeKind` (15 cases) | `6fa4bed5`, `maven-2026-12-13-102135.log`; red commit `68208c03`, `maven-2026-12-13-090147.log` | `25714f62` |
| a `Category` added without a mapping fails the build, non-vacuous over `values()` | met | none | the `@EnumSource(Category.class)` table plus the `default`-less `switch` in `FailureFingerprint.kindOf` (a new constant stops the compilation) | — | `25714f62` |
| the envelope-side value from `of(String, String, String, String)` equals `of(Diagnostic)`, above the bound and with an absent file | met | test-first | `aMessageAboveTheBoundAgrees`, `theCutPrecedesTheNormalisation`, `anAbsentFileAgrees` | `6fa4bed5`, `maven-2026-12-13-102135.log` | `25714f62` |
| the pinned digests keep their values (the four-argument function holds at `6fa4bed5`) | met (preservation) | test-first | `BaselineVerdictEngineTest` fingerprint fixtures (6 green at the base) | `6fa4bed5`, `maven-2026-12-13-102135.log` | `25714f62` |

### D3 — the skipped-test label (NOT fully met as written)

| Done-when | Verdict | Order | Test | Failing run | Commit |
|---|---|---|---|---|---|
| Jest `PASS /abs/x.test.js` + a skipped test fails at `6fa4bed5` with `IllegalArgumentException` | met | test-first | `JestOutputParserTest.anAbsoluteSuitePathKeepsTheParse` | `6fa4bed5`, `maven-2026-12-13-102135.log` | `c93d7e03` |
| pytest `SKIPPED [1] /abs/test_x.py:3: reason` fails at base with the same exception | met | test-first | `PyprojectOutputParserTest.anAbsoluteSkipPathKeepsTheParse` | `6fa4bed5`, `maven-2026-12-13-102135.log` | `c93d7e03` |
| a Gradle log whose skipped test **name** is a single non-breaking space fails at base with `IllegalArgumentException` | **not met as written** — the spec's HYPOTHESIS is refuted: the parser records `class + " > " + name`, so the class prefix keeps the name non-blank and the test passes at `6fa4bed5`. The log-reachable defect of the same hypothesis is a Unicode-space **project segment**; `GradleOutputParserTest.aUnicodeSpaceOnlyLabelIsDropped` fails at `6fa4bed5` with the same `IllegalArgumentException` and passes after. | none (for the refuted shape) / test-first (for the module shape) | `GradleOutputParserTest.aUnicodeSpaceOnlyLabelIsDropped`, `aNonBreakingSpaceNameIsRecorded` | `6fa4bed5`, `maven-2026-12-13-102135.log` | `c93d7e03` |
| and pass after the change with the rest of the build result intact (diagnostics, counts, the other skipped tests) | met | test-first | all three parser tests assert diagnostics, `testCounts()` and the other skips | `6fa4bed5`, `maven-2026-12-13-102135.log` | `c93d7e03`, `cbcd8643` |
| every existing skipped-test case of the three parsers holds at `6fa4bed5` | met (preservation) | test-first | `TestScopeDivergenceTest` "the run-time skips the parsers record" (13) plus the three parser classes | `6fa4bed5`, `maven-2026-12-13-102135.log` | `c93d7e03` |
| the two parsers share one module derivation | met | none | `SkippedTest.moduleOf` + `TestScopeDivergenceTest.bothParsersDeriveOneModule` | — | `c93d7e03` |

Why not fully met: the Done-when names a trigger the log cannot produce (a blank test **name**), so its base failure cannot be observed. The behaviour the deliverable's headline promises — no parser lets `SkippedTest.recorded` throw for input the log can contain — is implemented and evidenced on the shape that does exist. The criterion, not the code, needs the correction; it is the orchestrator's to amend.

### Gate runs at the pushed heads

`verify` green at `1df3e46e` (16446, `maven-2026-12-13-102532.log`), `fbe0aedb` (16447, `…-113004.log`), `960f342a` (16447, `…-120513.log`), `a9b04242` (16447, `…-124332.log`) and `5fd41b4c` after the `origin/main` merge (16517, `…-125448.log`). `verify -Ppre-commit -pl pm-core` green at `1df3e46e` (7425, `…-100738.log`) and `a9b04242` (7426, `…-122918.log`). `pm-core` module tests green at `cbcd8643` (7426, `…-105856.log`) and `fbe0aedb` (7426, `…-112636.log`). CI green at `fbe0aedb`, `960f342a`, `a9b04242` and `5fd41b4c`; Sonar measured `0` on each of them.

## 2. Personas and skills

Per deliverable: `Persona: implementer` (all three) → the `persona-implementer` standard, plus `persona-module-tester` for the tests and `persona-code-reviewer` for every self-review round and for triaging every PR comment. Domain skills named by all three deliverables: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:javadoc`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing` — read at the start (R20).

`skills added: none` — no deliverable touched a module the Expected Surface did not name. Surface delta, undeclared but explained: `pm-core/src/test/java/de/planmarshall/core/build/TestScopeDivergenceTest.java` (the two `recorded(...)` call sites adapted to the new return type, plus the cross-parser derivation test); the spec lists `TestScopeDivergence.java` only. Everything else maps to an `OBSERVED`/`HYPOTHESIS` surface entry or to R06 bookkeeping.

## 3. Hypotheses

- *baseline membership is set containment* (OBSERVED) — **confirmed**, `BaselineVerdictEngine.java` `evaluate` (the `LinkedHashSet` of base fingerprints, no count).
- *the fail-closed branch returns `baselineDebt(coverageFailures)` and no plan-caused coverage failure* (OBSERVED) — **confirmed**, the pre-change `evaluate` fail-closed branch.
- *`FailureFingerprint.of(Diagnostic)` uses `categoryName()` as the kind* (OBSERVED) — **confirmed**, the pre-change `of(Diagnostic)`.
- *the Gradle parser can hand `SkippedTest` a blank test name or module for a non-`\s` Unicode space* (HYPOTHESIS) — **refuted for the test name** (the class prefix keeps it non-blank), **confirmed for the module** (`> Task :\u2000:test` → `moduleOf`-equivalent blank module → `recorded` threw). Recorded in the PR body, the progress file and ADR `core-build/018`.
- *every `Category` maps to exactly one envelope kind, with `arch_gate` unmapped* (HYPOTHESIS) — **confirmed**: 15 constants → `compile` 5, `test` 1, `quality_gate` 7, `unparsed` 2, `arch_gate` 0.
- *whether severity takes part in the match* (HYPOTHESIS) — **settled as the outcome's decision**: severity is a floor (a worse severity than the base's is plan-caused, a milder one is still the base's), the line stays out; ADR `core-build/017`.

## 4. Findings

- **Self-review round 1** (sub-agent, `persona-code-reviewer`): 17 findings — 2 majors of fact (the D3 criterion; the specification sentence made false), 4 majors on false documentation (ADR 016's match rule, ADR 015's module sentences, no ADR for D3, the specification's missing match rule), 6 minors and 5 infos. All fixed or dispositioned; the two facts only the landing carries are reported here.
- **Self-review round 2**: 8 findings on the fixes (a merged `*/`, a three-level ADR link, the "last non-empty segment" wording, the blank-name claim, a non-fact consequence, "code points" vs "characters", the severity-order citation, the missing npm in the Javadoc). All fixed.
- **Self-review round 3**: `nothing open`.
- **CodeRabbit** (inline, minor, Stability & Availability): the blank-name guard ran before the truncation, so a name whose first 512 code points are Unicode spaces still reached the constructor's throw. Fixed in `a9b04242` with `TestScopeDivergenceTest.aLogFacingRecordNeverThrows`, which fails against the pre-fix guard (`maven-2026-12-13-122842.log`); thread answered and resolved.
- **Sonar** (`java:S135`, minor, `BaselineVerdictEngine`): the nested loop carried a `break` and a `continue`. Fixed in `960f342a` by taking the occurrence through one helper; the read after that head is `0`.
- **Sourcery** (optional): refused on quota, no finding.
- Spec nits recorded, not edited (the spec is the orchestrator's): its Claim Label says `Category` holds fourteen constants (it holds fifteen — `IMPORT_ERROR` arrived after `6fa4bed5`); its D3 Done-when names a trigger no log carries.

## 5. Reviewers

| Reviewer | Required? | Outcome | Head reviewed | History |
|---|---|---|---|---|
| `coderabbit` | required | **reviewed** | `960f342a` (its walkthrough's `final_review_risk_coverage` marker: `sourceCommitId` = `coveredCommitId` = `960f342a`, `kind=reviewed`) | triggered at 11:46 on `fbe0aedb` → refused on quota at 11:48 ("review limit reached", notice said 18 min; the lane's 90-minute floor was kept) → re-triggered after the reset, reviewed `960f342a` with one minor inline finding → finding fixed in `a9b04242`, thread replied and resolved. Heads `a9b04242` and `5fd41b4c` were not re-reviewed: `resolve` marks coderabbit `review_complete_after_handling` and the qualifying review is on record, and `review-gate --required-reviewer coderabbit` answered `merge_allowed: true`. |
| `sourcery` | optional | refused on quota (10,000 reviewed lines this month; resumes 2026-12-21) | — | triggered at 11:46; refused twice with the same notice. Optional, so it gates nothing. |

## 6. Operator questions

None asked — no blocker, no rule that had to bend, and no reviewer that could not be obtained (`coderabbit` reviewed after its own quota reset; `sourcery` is optional). No free-text operator message was received either.

## 7. Rule check

`guard: none on this harness (unenforced)` — nothing was enforced by a pre-tool-use hook, so no guard-log line exists for this run and "all kept" is not claimed either way. The run's own actions, checked against §1:

- **spec read**: `resolve` reported `spec_source: ledger_worktree` and no `spec_differ` marker — the ledger worktree's copy was read, and no second copy disagreed.
- **executor-skew**: `match` (executor `0.1.2266` = lane `0.1.2266`).
- **executor only**: every script through `python3 .plan/execute-script.py`, every build through the resolved Maven seam, every CI action through `ci`, every Sonar action through the Sonar seam; no `gh`/`glab`, no direct wrapper, no `python3 -c`.
- **Shell**: one command per call; file reads and searches through the file tools; temp files only under `.plan/temp/`; repository edits only inside the worktree.
- **`.plan/` state**: written were `.plan/temp/` (progress, landing, saved base originals), the one CI body slot per call from `prepare-body`/`prepare-comment` under `.plan/local/plans/NO_PLAN/work/ci-bodies/`, the base tree's own `.plan/local/base-evidence-owner` marker (twice, both removed), and the build seam's own result logs; the spec and every other file under `.plan/orchestrator/` are untouched.
- **Git**: fetched, branched, committed by path, pushed normally, merged `origin/main` once with the trailer, enqueued; no stash, no restore, no rebase, no forced push, no branch `-D`.
- **Base-sha evidence**: the detached `ar-14-baseline-and-skipped-test-fixes-base` tree at `6fa4bed5`, created twice through the git-workflow verb (`plugin_cache_generation`, `executor_produced: true`), its tracked files restored from `.plan/temp/` before the cleanliness check, removed both times with `git worktree remove`. No clone, no raw `worktree add`, no hand-run generator, no edit of a harness file.
- **Build-gate bound expiries** (recorded, not retried at the same bound): the `pm-core` module test at the 300 s floor (`maven-2026-12-13-092125.log`, 3517 passed / 0 failed at the cut) → re-run with an explicit 900 s bound (green); the whole-reactor `verify -Ppre-commit` at an explicit 1200 s (`…-094707.log`, 14487 passed / 0 failed at the cut) → continued with `verify -Ppre-commit -pl pm-core` and the full `verify`; the full `verify` once at an explicit 1200 s (`…-110536.log`, 14488 passed / 0 failed) → re-run at 1800 s (green).
- **Commit order**: `commit-order: none` — the spec's Standing Constraints carry no red-test-before-fix clause. The tests were nevertheless committed red first per deliverable; the one exception is the new `planCausedCoverageFailures` accessor, whose red state is a compile error, so its evidence is the mutation run.
- **Prose the run made false and then fixed**: ADR 016's match rule and kind, ADR 015's module sentences, the developer guide's fingerprint and skip paragraphs, the specification's item 4. Left standing deliberately: the debt sentences of `phase-workflows/03-q-gate-and-execute.adoc` and watch `PM-WATCH-JOB-17` sit inside the baseline-red proof, which has a usable base by construction, and `03-parsers-and-gates.adoc:82` points at item 4, which now states the fail-closed exception.

## 8. Build server

Setup preflight: **disabled** (project not registered; no daemon probe). Every one of the 28 builds resolved `mechanism=in_process_fallback` with `reason=disabled`, so no build was submitted and no build fell back from a routed attempt. Bound expiries as listed in §7 (three). No `killed` job. `runtime_stamp_reason` was not carried by `resolve`; `plugin_version` reports `unknown` and the stamp is `unknown` there rather than silently absent.

## 9. Residue

- **D3's grading** (`not fully met as written`) — the Done-when names a Gradle trigger the log cannot produce; the criterion needs amending, the code does not. `deliverables_done = 2`.
- **Spec nits** (unfixable here, the spec is the orchestrator's): "fourteen constants" (fifteen); the D3 trigger.
- **Undeclared surface**: `TestScopeDivergenceTest.java` (see §2).
- **Owed outside** (R24): none — the change stays inside `pm-core` and this repository's documents.
- **`plugin_version` `unknown`** — the runtime-info seam returned none; the loader/executor version `0.1.2266` is reported instead.
- **ADR numbering** re-checked against `origin/main` after the pre-enqueue merge: `core-build/017` and `018` are still free (main's new ADRs are in `provider-ci`, `provider-git` and `core-store`).
