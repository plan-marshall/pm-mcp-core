# Landing Analysis: PLAN-V2-141 — the test-design rework

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #835 (merge `8e294265`, runbook lane, harness opencode, model deepseek-v4.1-flash/high)

> Analyzed 2026-12-10 on operator order "analyze landed". The inbox held two landings, 141 and 289; 287 had not landed.
> The message was checked against the PR (merged, merge sha equal), the review numbers (re-read through `review-gate`:
> 0 unresolved threads, 0 body findings, equal to the landing; `merge_allowed: true`) and the merged diff (66 files,
> +3460 -3425). `landing-check` read `complete: false` (`total_tokens`, `plugin_version` unknown, the standing recurrence
> of the runbook lane, epic.md Open Defects).

## Deliverable Fidelity vs Spec

`deliverables_done=4` of 5 in the lane's own facts; the reading below puts D2 and D5 in the modified column and the
carried scope as not delivered.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 scope read and retention table | shipped-as-specified | ADR 034 and its README row are in `488e2508` before the first deletion `1678e04c`; the table was opened empty-by-design before the first deletion, as the spec allows |
| D2 one generated builder check per module | shipped-modified | `GeneratedBuilderContractTest` in `pm-core`, `pm-runtime`, `pm-workflow`; 25 classes (26 tests) removed = 5 + 7 + 13, 10 kept and named; the check does not carry every assertion of five deleted classes (L2-1) and nothing enforces that a deleted record ran the equality branch (L2-2) |
| D3 shared fixtures | shipped-modified | `ProjectEnrolment` `@Builder(toBuilder = true)` (`ProjectEnrolment.java:73`); five `with…` helpers delegate; `EnrolmentWiring` held by the two twins; "the one home" is overstated (L2-5) |
| D4 `@Nested` merges | shipped-as-specified | 34 and 37 test methods before and after, method-name sets identical; `JobDrainParticipantTest` and `WebTlsTest` on `@TempDir`; `RuntimeDrainTest` and `StartupSequenceTest` kept for the socket |
| D5 the result | shipped-modified | ADR 034 § The Result; the plan-level speed clause is honestly reported as NOT met (median 432 s); figures wrong or missing in places (L2-7) |
| Carried scope (ADR 025 amendment, `README:34` and ADR 007:6 of item 98, baselines and the `CLAUDE.md` sentence of the 2026-11-14 carry, the `java:S5778` count) | dropped | none of these files is in the diff (`doc/adr/025-…` not in the stat); the lane's Residue names none of them (L2-6) |

## Three-Layer Analysis

Read on three layers by one read-only leaf (`execution-context-level-3`, by reading, no build, no test run, no write);
the orchestrator re-read the decisive points at their lines: `GeneratedBuilderContractTest.java:68-76, 118-127, 131,
136-143, 163-175, 224-303, 329`, `EnrolmentCheckTest.java:88-97`, `filesystem-layout.adoc:43`, the `doc/adr/025` absence
from the merge stat, the count of 71 `assertThrows` classes among 77 `*BuilderContractTest` of `pm-core`, and the spec
lines 31-33, 53, 120, 124. A point not re-read is an unverified lead and is marked so.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for, and 141's read must not share context with 289's.
- **Verdict:** layer 1 findings (2 majors, 2 minors); layer 2 findings (3 majors, 5 minors; 4 points not shown by reading); layer 3 findings (6 minors, no defect above minor).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 (major) | The Done-when bounds `verify -Ppre-commit` by the 235 s of ADR 024 (idle host, 10150 tests) while the Objective says the time is only reported; the suite is now 15111 tests and the host was loaded, so the clause could not be met whatever this plan did, and its "not met" says nothing about the plan | checked, re-read | refutes | spec `PLAN-V2-141` lines 33, 53 |
| L1-2 (major) | The ordering decision says D2 owns the 68 `java:S5778` issues "in the classes about to be replaced"; S5778 comes from `assertThrows` lambdas and Open Item 3 keeps every class that asserts a refusal: at the merge 71 of 77 `*BuilderContractTest` classes of `pm-core` hold `assertThrows`, and only 5 pm-core classes (none with `assertThrows`) went; the premise cannot hold | checked, re-read | refutes | spec lines 120, 124; `pm-core/src/test` count 71 of 77 |
| L1-3 (minor) | The Objective demands a break-the-code run per removed test; D2 asks for one run that drops a component from one builder; the lane followed D2 | checked | refutes | spec lines 31, 42 |
| L1-4 (minor) | "Not surface: `doc/Traceability.adoc`" while the plan deletes tests Traceability links; the diff changed it (27 lines) | checked | refutes | spec line 97 |

**Layer 1 verdict:** findings — 4

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D2 (L2-1, major) | `GeneratedBuilderContractTest.java:225-227, 277-288` | the generated check, mutation: one `CoverageMetrics` setter dropped | **"Carries every assertion" is false for container components:** every `List`/`Set`/`Map`/`Optional` placeholder is empty and every boolean `true`, so a crossed setter between two containers is invisible; the deleted classes of `RuntimeDrain.Outcome`, `UnitFrontmatter`, `WorkflowDefinition`, `PlanInstanceComposer.Composed` and `InstancePruner.Pruned` used distinct populated values; ADR 034 keeps `InstanceInputs` and `LinkSpec` for this reason (`:550-554`) but deletes these without naming the loss in their rows | checked, re-read |
| D2 (L2-2, major) | `GeneratedBuilderContractTest.java:74, 118-127, 163-175` | none | nothing enforces that a deleted record runs the equality branch: a record whose constructor refuses the placeholders falls to refusal-message parity and only the display-name suffix `(refused)` shows it; ADR 034 `:528-530` treats the suffix as the guard, but no assertion or named-exception list fails | checked, re-read |
| D2 (L2-3, minor) | ADR 034 `:405, 410-525` | one mutation shared by 24 "as above" rows | the log path is under the gitignored `.plan/`; the ADR cites `b450bd17`, the PR body `608392eb`, and the log stamp precedes `608392eb`, so the final check (distinct placeholders) is not shown mutated | checked |
| D2 (not shown) | `GeneratedBuilderContractTest.java:251, 298, 302, 313-314` | — | which of the 25 deleted records get a null placeholder (nested record whose constructor refuses, final non-record class, empty enum, non-record sealed permit) is not decidable by reading; 321 cases and 164/82/75 are not decidable either | not_shown_by_reading |
| D3 (L2-5, minor) | `EnrolmentWiring.java:23-32, 60-69` | the suite | `EnrolmentCheckTest.java:88-97` still composes store, `FileSecretStore` key, lock manager, check and `Enrolments` by hand; the `USER` constant is written three times | checked, re-read |
| D4 (L2-6a, minor) | ADR 034 `:72-73, 613-614` | the suite | S7 applied to 2 of 12 `TestBases` users; the 7 `*IT` classes and `JobEnrolmentFixture` stay with no recorded reason | checked |
| D4 (not shown) | `JobDrainParticipantTest.java:93-96` | — | the move to `@TempDir` drops `.toRealPath()`; whether a symlinked temp root breaks the verify pipeline is not decidable by reading | not_shown_by_reading |
| D5 (L2-7, minor) | ADR 034 `:636-641, 661-666` | — | "about 985 lines net" against `numstat` −627 of the three test trees; 15110 against the lane's 15111; measurements taken at `4b37927e`, not at the final head; no per-module before/after counts, only one split | checked |
| D5 (not shown) | ADR 034 `:637-638` | — | "adds no measurable time" is an inference | not_shown_by_reading |
| Carried scope (L2-6, **major**) | `doc/adr/025-…` not in the merge stat | — | ADR 025 not amended; `doc/adr/README.adoc:34` and ADR 007:6 (item 98) unchanged; `hand-written-doubles.txt` baselines and the `CLAUDE.md` "until PLAN-V2-125 and 126 convert it" sentence (carried items a-e of 2026-11-14) untouched; the PR body carries no `java:S5778` before/after count | checked, re-read (the ADR 025 absence) |
| Dangling names (L2-8, minor) | `doc/implementation-watch/filesystem-layout.adoc:43`; `pm-core/doc/adr/core-store/040-…adoc:68` | — | name deleted tests (`ProjectResolverEnrolmentTest`, the path of `QuestionLogMalformedTest.java`) after Traceability was repointed | checked, re-read (`filesystem-layout.adoc:43`) |

**Layer 2 verdict:** findings — 3 majors (L2-1, L2-2, L2-6), 5 minors; 4 points not shown by reading

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `GeneratedBuilderContractTest.java:68-76, 133-144, 328-352` | a `target/classes` that is empty, or a builder detection that finds nothing | a `TestFactory` that yields zero cases passes; `exclusionsAreNamed` catches a broken detection only for 4+ records; ADR 034 `:66` "cannot shrink silently" is overstated | minor |
| L3-2 | `…:53-57, 251` | a nested record whose constructor refuses, a sealed interface with a non-record permit, a final non-record class, an empty enum, fewer constants than components | placeholder is `null` or repeats (`index % length`), the Javadoc names only the four-level case | minor |
| L3-3 | `…:136-143` | an unnamed record without a builder | `exclusionsAreNamed` builds the list of names and asserts only `isEmpty`, the message omits them (re-read) | minor |
| L3-4 | `…:329` | the run from the reactor root or an IDE | `Path.of("target", "classes")` is cwd-relative (re-read) | minor |
| L3-5 | `…:318-326, 362-367` | — | a reflective `Proxy` with a hand-written `InvocationHandler` for every interface component (arguably a new hand-written fake; the lane answered CodeRabbit `inline-10`); `Invocation` holds two non-final mutable fields; the ~370-line check exists in three copies against the `CLAUDE.md` rule that shared scan logic is published once in `pm-core:tests` (ADR 034 `:85-86` chooses copies) | minor |
| L3-6 | `ProjectResolverTest.java:109-116` | — | `enrol` still calls the 15-argument constructor although `toBuilder` exists; no defect found in the merged `QuestionLogStoreTest` and `ProjectResolverTest` | info |

**Layer 3 not shown by reading:** the lock-order and platform behaviour of `JobDrainParticipantTest` on a symlinked temp root; the case counts.

**Layer 3 verdict:** findings — 5 minors, 1 info; **no defect above minor, nothing reported to the operator as a layer-3 defect.**

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md | assertion messages of 20 to 60 characters | conforms | `GeneratedBuilderContractTest.java:81-143` |
| CLAUDE.md | JUnit 5 only, `@DisplayName`, no AAA comments | conforms | `:65, 69, 134` |
| CLAUDE.md | no new hand-written double | deviates | `:318-326` (arguable) |
| CLAUDE.md | test data from `cui-test-generator` | conforms | `:254` |
| CLAUDE.md | final fields; a record of 4+ components carries `@Builder` | deviates | `Invocation` `:364, 366`; `verify.StageJobGroup` and `UnitGraph.CycleScope` named in the exclusion set, deferred in ADR 034 `:569-573` |
| CLAUDE.md | shared scan logic published once in `pm-core:tests`, never copied per module | deviates | three copies of the check |
| CLAUDE.md | no pom edit; one ADR per decision | conforms | no pom in the stat; ADR 034 new |
| spec 141 | no assertion weakened to make a merge fit | deviates | the container and boolean distinctness of five deleted classes (L2-1) |
| spec 141 | the count before and after explained module by module | deviates | ADR 034 `:661-666` |
| spec 141 | coverage per module not below ADR 024; figures in the PR body | not_shown_by_reading | the figures are in the ADR at `4b37927e`, the PR body is not readable here |

## Minors kept here (no deliverable)

L1-3, L1-4; L2-3, L2-5, L2-6a, L2-7, L2-8; L3-1 to L3-6 — all minor or info, kept in this record (profile `default`,
**Handling leftovers**: minors and infos are not separately chased).

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane's runtime-info seam reports none).
- Duration: not reported by the lane.
- Anomalies: build server down (`unreachable`), every build ran `in_process_fallback` (17 runs); `verify -Ppre-commit` 432 s median against 235 s in ADR 024, host load 0.5-6.1; the lane answered four operator questions in-run (shared fixtures one class per module; `toBuilder` add; delete only where fully carried; continue with D4 and D5).

## Routing and Merge Behavior

- Review: CodeRabbit (required) reviewed `42f88d7a`, 11 minor findings all handled (9 fixed, 2 answered, 11 threads resolved); Sourcery refused on the diff size (optional). Re-read through `review-gate --pr-number 835` at 2026-12-10: 0 unresolved threads, 0 body findings, `merge_allowed: true`, equal to the landing. `review_body_findings_handled` counts 0; not re-verified (the run's progress file is not read).
- CI/merge: merged through the queue as `8e294265`; PR state `merged`, merge sha equal to the message.
- Sonar: landing 0 open new issues, quality gate passed; not re-read at the merge head by this analysis (open item).

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` 835, `landing`, `plan_marshall_plan_id` v2-141-test-design-rework stamped (from the sender)
- [x] epic.md: Decisions entry, the L2 majors as an Open Defect
- [x] message archived, pair archived, view regenerated

## Follow-Ups

Routed under profile `default` (**Handling leftovers**: no follow-up becomes a spec without the operator's word):

- **Open Defect (epic.md), proposed for one cleanup plan, the operator's word pending:** (1) the container and boolean placeholders of the generated check, so the five deleted classes' assertions are carried or their loss is named in the retention table, and an enforced list of the records that fall to the refusal branch (L2-1, L2-2); (2) the carried scope that was dropped: ADR 025 amendment, `README:34` and ADR 007:6, the doubles baselines and the `CLAUDE.md` sentence, the `java:S5778` count (L2-6); (3) the dangling test names (L2-8) and `EnrolmentCheckTest` onto `EnrolmentWiring` (L2-5).
- **Spec corpus:** L1-1 and L1-2 are spec-side findings of a shipped spec; the spec is archived with this reconciliation, so no verdict is persisted (a claim of a terminal spec, not of a staged one).
