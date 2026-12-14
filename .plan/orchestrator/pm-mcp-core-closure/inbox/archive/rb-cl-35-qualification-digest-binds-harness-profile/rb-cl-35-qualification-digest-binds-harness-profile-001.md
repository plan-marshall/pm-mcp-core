envelope_version=1
sender_type=plan
sender_id=rb-cl-35-qualification-digest-binds-harness-profile
epic=pm-mcp-core-closure
kind=landing
created=2026-12-14T11:41:25Z

## Landing — PLAN-CL-35: the qualification digest binds the harness profile

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-35-qualification-digest-binds-harness-profile
epic=pm-mcp-core-closure
pr=#917
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=2
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Standing rules: **s2 (2026-12-11)**, rule ids read and applied: R02, R05, R06, R07, R08, R10, R11, R12, R13, R19, R20.
guard: none on this harness (unenforced).

Merge commit `12dc076726b90b912385c55f3f1e22a0a266b145`; branch and worktree removed; `main` fast-forwarded to the merge commit. The spec was read from the ledger worktree (its copy; no `spec_differ`). `executor-skew`: `not_applicable` (a source checkout; the lane text this run executed is the installer's copy).

### 1. Deliverables

**D1 — the qualification digest carries the profile digest: met** (commit `a1fee861e`, formatter `4d90ff578`).

- (a) The note named where the resolution lives: the assembly's `RoleEnvironment` implementation resolves the effective profile set and projects it through `HarnessProfile.of(LoadedProfile)`; in this repository `ProfileWorkerEligibility` (`pm-runtime`, `:129`) makes the same projection, and `RoleCatalog.effective` (`:113`) reads it through the port. `HarnessProfile` can carry the digest — the HYPOTHESIS held (`HarnessProfile.java:144` receives the `LoadedProfile`, whose `digest()` is `CanonicalJson.digest(document)`, `LoadedProfile.java:90`), so `RoleCatalog` needed no new input.
- (b) `EffectiveRole` carries `profileDigest` (from the profile), `RoleDigests.qualification` puts `profile_digest` into `configuration`, and `RoleDigests.configuration` is untouched. Every in-repository caller passes the profile through `EffectiveRole.of`; the assembly caller is recorded as owed.
- (c) `RoleDigestTest.profileChangesQualificationOnly` — order `test-first`; failing at `ad823100e` (`.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-14-075145.log`, the two qualification digests equal, the configuration digests equal as the matched control); met.

**D2 — the qualification record carries `profile_digest`: met** (commit `7926e9ddd`).

- `GradedConfiguration` carries `profileDigest` (`sha256:` form, validated), the codec writes and reads it inside `configuration`, the schema requires it, the format version stays 1 (R13).
- Verify-first refuted the HYPOTHESIS: `QualificationRecordStore.lookup` (`:62`) throws `StoreRefusal` and its caller `RecordedQualification.qualifiedForm` did **not** catch it, so a refusal escaped the lookup. It now counts as no valid record (ADR `core-role/002`, operator J1).
- Tests: `QualificationRecordCodecTest.profileDigest` / `.profileDigestRequired` and `QualificationRecordSchemaParityTest.configurationMembersAreTheFiles` — order `test-first`, failing at `a1fee861e` (`maven-2026-12-14-081057.log`); `RecordedQualificationTest.recordWithoutProfileDigestCountsAsNoValidRecord` — order `mutation-after`, failing with the catch reverted (`maven-2026-12-14-081914.log`); the matched control `RecordedQualificationTest.freshQualifies` stays green — order `none`. Met.

**D3 — the guard of PM-WATCH-DISP-88 and the statements: not fully met (one Done-when clause not met as written)** (commit `643878d94`, corrected in `6474095cc`, `cfd32940f`, `8c2caa936`, `bccc0fb03`).

- Three resolutions: `RoleProfileDigestGuardTest.resolutionCarriesItsDocumentDigest` (a `@ParameterizedTest` table) and `.threeResolutionsAreDistinct` — order `mutation-after`, failing with the `RoleDigests` `profile_digest` line reverted (`maven-2026-12-14-082550.log`). Other-harness control: `.otherHarnessIsOutside` — the same mutation run. Both met.
- **The connection override: not met as written.** `machine-config.json`'s `harness_profiles.<harness_id>.connection` is not modelled in this repository — `MachineConfiguration` carries only `defaultHarness`, and no code merges a `harness_profiles` block (no Java source names it) — so no test can change an override; a test that invented one would exercise no code path. What the repository can show is guarded instead: each resolution carries its document's digest, and `machineConfigurationCarriesNoProfileFact` pins the projection's shape so a future member cannot enter the digest unnoticed. The point is named as owed, in the watch item, the traceability and the register.
- `RoleGraderTest.writesRecord` asserts the written record carries the plan's profile digest — order `mutation-after`, the same mutation run.
- Statements: ADR `core-role/002` (member list and the refusal rule), `core-role.adoc` (§ The Two Digests), `doc/Traceability.adoc` (PM-WORK-6 implementation and tests), `doc/implementation-watch/model-work.adoc` (PM-WATCH-DISP-88 amended, not deleted: the role side is guarded; the job record and the connection override are owed), and `doc/plans/owed-outside.adoc` (the assembly's `RoleEnvironment`). Met.

Per-head test runs: `pm-core` 7759/7817 tests, `pm-workflow` 11406/11509, `pm-runtime` 11843/11901 at the heads `8c2caa936`, `bccc0fb03` and the merge head `0f787338b`; integration tests 21 at each.

### 2. Personas and skills

- Persona `implementer` (the spec's `Persona:` for all three deliverables) throughout; `persona-code-reviewer` for every self-review round and for triaging every PR comment; `persona-documenter` judgement for the documentation parts of D3.
- Skills read before working (R20): `pm-dev-java:java-core`, `pm-dev-java:java-null-safety`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java:javadoc`, `pm-documents:ref-asciidoc`.
- Skills added for surface drift: none (the domain skills the spec named cover every touched file).

### 3. Hypotheses

- "`HarnessProfile.of(LoadedProfile)` can carry the digest" — **confirmed** (`HarnessProfile.java:144`, `LoadedProfile.java:90`).
- "A codec refusal reaches the check through `lookup` without being counted as a valid record" — **refuted** (`QualificationRecordStore.java:62`, `RecordedQualification.java`); fixed.
- "The grading path launches no workers, so the run-start digest is the assembly's" — **partly refuted**: `RoleGrader.grade` writes `GradedConfiguration.of(plan.role())` (`RoleGrader.java:169-173`), so the record's digest is built here; the job record's `profile_digest` is this repository's `LaunchComposer` worker block and is `PM-WATCH-JOB-46`'s.
- Spec premise "owed outside: the assembly's wiring of the digest into the grading run's start and the job record, if deliverable 1 finds the resolution there" — **partly refuted**: the resolution is `HarnessProfile.of`, so the projection carries the digest unchanged; only a caller that builds `HarnessProfile` itself must supply it, and the job record is this repository's.

### 4. Findings

Self-review round 1 (15 findings, all fixed): false "changes both"/"into both digests" statements; the vacuous machine-configuration control (replaced by the table plus the shape guard, the override named as not modelled); the job-record attribution (moved to `LaunchComposer`/`PM-WATCH-JOB-46`); a `null` return in a `@NullMarked` package; the pm-workflow guide; a duplicated fixture; contract-literal comments; absent-digest refusals. Round 2 (3 minors + 1 info, all fixed): fixture Javadoc, present-tense job record, mixed owed-outside row. Round 3 (2 open, both fixed): the owed-outside exemplar and the builder claim, and the job-record tense. At the round limit the operator selected a fourth round; round 4: both closed, "nothing open".

PR comments (CodeRabbit, 4 minor inline findings): the profile digest of `RoleAssignmentProposalTest` and `RoleAssignmentValidationTest` and of `ModelFixtures`, and the fixture document's fixed bounds — all fixed in `bccc0fb03` (drawn values, seeded bounds, drawn launch), each thread answered and resolved.

SonarCloud: 6 new issues on the first head (four `java:S5778`, `java:S6213`, `java:S7467`) — fixed in `0a35ba26e` (hoisted lambda arguments, the method renamed out of the restricted identifier, an unnamed catch pattern); measured 0 afterwards.

### 5. Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling`): reviewed `8c2caa936` — a formal review with its 4 inline findings and the marker-bearing summary whose `final_review_risk_coverage` names that commit with `kind=reviewed`. Every finding handled in `bccc0fb03`; every thread answered and resolved. No re-trigger after the later heads: the resolve flag plus that qualifying review make it the review at any head of this PR. A rate-limit notice for the next head was posted; no review is owed by it.
- `sourcery` (optional): refused on quota — "used all 10,000 of your reviewed lines for this month; reviews resume on 21 December 2026". Recorded; it gates nothing.

### 6. Operator questions

One question asked: "The lane's self-review has reached its 3-round limit … How should the run proceed?" with options {Run a fourth review round, Proceed with budget-exhausted}; the operator selected **Run a fourth review round**. No other question was asked; no free-text operator messages.

### 7. Rule check

- Guard: **none on this harness (unenforced)** — every shell file operation the run issued is listed here, not read from a guard log: reads and searches went through the file tools; the only shell commands were `git` (status/fetch/worktree/merge/commit/push/rev-parse/log/rev-list), `date -Iseconds`, and the executor/`mvnw` calls.
- Every script went through `python3 .plan/execute-script.py …`; every build through the resolved Maven wrapper; every CI action through `plan-marshall:tools-integration-ci:ci`. No CI CLI, no `gh`/`glab`, no direct `pytest`/`ruff`, no `python3 -c`, no `sleep`.
- Section 1's shell rules: no `&&`, `;`, pipe or heredoc; repository files edited only in the worktree; the CI body slot written only at the path a `prepare-*` verb returned; temp files only under `.plan/temp/`.
- One rule came close: two early `git add` calls listed a path that the pre-commit run then rewrote (committed as `05d54a45f`); the rewrites were reviewed and committed, so no rule broke.
- Spec read: `spec_source: ledger_worktree`, no `spec_differ`. `executor-skew`: `not_applicable` (source checkout), recorded here and never asked about.
- No sub-agent broke a rule (three read-only rounds; they read only the repository and its worktree).
- Restarts, killed sub-agents, re-dispatches: none.

### 8. Build server

Preflight at setup: **down (unreachable)**, registered. Every build therefore ran with the default routing and resolved `in_process_fallback` with reason `unreachable` — 20 builds, all in-process; no retry and no degraded-launch fallback was needed. One pm-runtime run at `8c2caa936` failed a flaky `de.planmarshall.runtime.testing.GeneratedBuilderContractTest` case on the untouched `question.PartAnswer` (a generated null placeholder); the immediate re-run was green. `runtime_stamp_reason` was not reported; `plugin_version` is `unknown` (the resolve result carries none).

### 9. Residue

- D3's connection-override clause is reported **not met as written** (section 1); `deliverables_done` counts 2.
- Owed: the assembly's `RoleEnvironment` construction of `HarnessProfile` (register row), and the job record's `profile_digest`/`profile_source` in `LaunchComposer` (`PM-WATCH-JOB-46`) — the watch item stays for both.
- Spec issue for the orchestrator: D3(a)'s connection-override clause should read "…where the override is modelled" so the next reader does not re-litigate a clause this repository cannot exercise; and D2's HYPOTHESIS should name `pm-workflow`'s `RecordedQualification` instead of `pm-core`'s store/check, which is where the refusal actually escaped.
- Surface delta (R19): the plan edits, beyond the Expected Surface, `pm-workflow` production `RecordedQualification`, its test, `RoleGraderTest`, `CompositionChecksTest`, eight `pm-runtime` test files and eight more `pm-core` test files — all compile- or consequence-driven, and named in the PR body.
- No base worktree was created (no Done-when says "fails at `{sha}`" against a base commit); `cleanup_owed=false`.
