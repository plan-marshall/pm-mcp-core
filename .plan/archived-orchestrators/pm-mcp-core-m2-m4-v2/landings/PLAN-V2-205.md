# Landing Analysis: PLAN-V2-205 — Test statements, draws and pairs: every statement true per datum, draws under the seed, pairs that cannot be equal, the restored diagnostics

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #709 (merge commit `ad349079964d8ebec953da90b1db0ca814da454c`, 2026-12-03)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-205-test-statements-draws-and-pairs-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — per-class table of the 26 statement files, with its counting command | shipped-as-specified | 26 files carry "every datum" at `ad349079^1`, 23 at `ad349079`; the three that lost it are `EnrolmentFileCheckTest`, `WorkerDrainParticipantTest`, `WorkerSupervisorLaunchTest`, equal to "3 statements qualified". The table and command live in the PR body, which the leaf did not read |
| D2 — each statement true per datum, literals drawn | shipped-as-modified (one literal left beside a sentence that says it is generated) | `EnrolmentFileCheckTest.java:80-90` (one drawn base, six distinct suffixes, `foreignUser` is `USER + "-" + letters`); `WorkerGenerationContractTest.java:78-79` uses `RuntimeGenerators.queueTaskIds()` (`RuntimeGenerators.java:68`); `ActivityEventMapperTest.java:72-77` narrowed to what is drawn; `DbusConnectionTest.java:36,73` corrected, `:1.7` named as the `FakeBus` contract. Left: `EnrolmentFileCheckTest.java:241` `"rw-------, someone-else"` against its Javadoc `:46-49` ("the foreign user … are generated") |
| D3 — controllers draw or lose the annotation; draws under the seed | shipped-as-modified (four field-level draws remain outside the classes the plan scanned) | eight annotations removed (`ProbeBudgetTest`, `RemotePolicyTest`, `GitHubOperationTest`, `SonarProviderTest` and the four `*KilledRuntimeIT`); every one of the 30 classes with moved draws keeps `@EnableGeneratorController`; `UnservedWantTest.java:37-38` draws a 40-hex id the classifier `JGitOperations.WANT_REFUSED` accepts for every draw. Remaining field-initializer draws: `ProviderDefaultBuilderContractTest.java:31-32`, `VerificationResultTest.java:34-35` (pm-workflow), `PendingEntryCreationTest.java:71` (pm-core), `RelayVersionCheckTest.java:62-64` and `:359` |
| D4 — the pairs cannot be equal; a scratch mutation fails the paired test | shipped-as-specified | `FileSecretStoreTest.java:64-72` (`secretTwo = secret + "-second"`, `projectValue = value + "-project"`, `storedValue = value + "-stored"`; `replace()` and `project()` assert by content, so a put that keeps the first value and a global-first resolution fail) |
| D5 — the diagnostics restored, counted by the command | shipped-as-specified | 16 `assertAll(<detail>, …)` headings (GitIdentity 2, JGitCacheRepository 10, EndpointHarness 1, WeightsReader 2, VerifyNotResolvePipeline 1), every restored message 30 to 46 characters |

Suites keep their test counts: no `@Test`, `@ParameterizedTest` or source annotation line changes in the 56-file diff; `WorkerGradingHarnessTest` 26 and `EnrolmentFileCheckTest` 16 methods giving 24 invocations equal the lane's counts.

Files outside the Expected Surface: 56 changed files outrun the spec's "about 40, about 50 if the scan finds more" and "about a dozen" instance-field classes (30 classes had draws moved, none named individually); all under `src/test`, no production file.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), and the orchestrator re-read the decisive points at their `file:line` (the allow-list and formatter files absent from the diff, `EnrolmentFileCheckTest.java:46-49,241`, the field draws of `ProviderDefaultBuilderContractTest`, `VerificationResultTest`, `PendingEntryCreationTest` and `RelayVersionCheckTest`, the missing controller of the two worker tests, `JGitSourceRepositoryTest.java:105-108`). By reading: no build, no test run, no write.

- **Dispatch:** one read-only leaf per landing — reason: 56 files and five deliverables are the breadth the dispatch rule exists for.
- **Verdict:** layer 1 findings (2 soft premises); layer 2 findings (3 claims of the lane the diff does not bear out); layer 3 findings (minor only).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The count of 26 statement files and "3 statements qualified" hold | checked | confirms | `git grep` at `ad349079^1` and `ad349079` |
| L1-2 | The premise that the four killed-runtime ITs carry a controller and no draw is incomplete: all four call `TestBases.create`, which draws `Generators.integers().next()` | checked | refutes | `pm-runtime/src/test/java/de/planmarshall/runtime/test/TestBases.java:38` |
| L1-3 | The spec leaves the statement set open ("about a dozen" instance-field classes) while 56 files changed; the draw-moved classes are covered only by the hypothesis bullet | checked | confirms | spec Expected Surface |
| L1-4 | "Suites keep their test counts" and "a class may gain tests" do not contradict (Done-when against Standing Constraint) | checked | confirms | spec |

**Layer 1 verdict:** findings — 2 (minor)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1–D5 | as the table above | the pair tests fail under the named mutations by reading; the lane's mutation log ids are not shown by reading | the lane's claim that four formatter-rewritten files (`RoleKeywordsSpecificationParityTest`, `WorkflowValidator`, `OnboardRunSchemaParityTest`, `ConfigKeyRegistryTest`, "committed as `a83c9eba`") are residue of this PR: none is in `ad349079`'s diff; they are in #707 | checked (refutes the narrative) |
| D5 | the allow-list | — | the claim that three assertion-message allow-list entries were removed: `pm-runtime/src/test/resources/assertion-message-allow-list.txt` is not in the merge, last touched by #703; its 19 entries cover classes #709 does not change | checked (refutes the narrative) |
| D2 | `EnrolmentFileCheckTest.java:241` | — | one literal left beside a Javadoc that says the foreign user is generated | checked |
| D3 | the two worker tests | — | `WorkerSupervisorLaunchTest` and `WorkerDrainParticipantTest` now say the fixture draws four ids (`SupervisorTestFixture.java:104-111` does), yet neither carries `@EnableGeneratorController`, so those draws are not under the seed (unchanged by the merge) | checked |
| D3 | field-initializer draws | — | five classes outside the 26 statement files and the moved set still draw in a field initializer | checked |

**Layer 2 verdict:** findings — 3

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `JGitSourceRepositoryTest.java:105-108` | `text()` alphabet `abc…0-9 .:;_-()[]`, 3 to 20 characters | carries none of the CSV/JSON-significant characters (comma, double quote, backslash, newline) the spec asked the round trip to survive; a leading, trailing or all-space draw (about 1e-5 for 3 characters) can hit a blank-text rule | minor |
| L3-2 | `WorkerGenerationContractTest.java:92-97` | `equalityNeedsTheGenerationId` draws `other` independently of `generationId` | a pair that must differ has no distinctness guard; collision negligible (16 hex digits) | minor |
| L3-3 | `ProviderDefaultBuilderContractTest.java:31-32`, `VerificationResultTest.java:34-35`, `PendingEntryCreationTest.java:71`, `RelayVersionCheckTest.java:62-64,359` | field-initializer draws under a class that carries the controller | not reproduced by a `@GeneratorSeed` replay (the lane's own scratch result: an instance-field draw differs between methods) | minor |
| L3-4 | the two worker tests; the four `*KilledRuntimeIT` through `TestBases.create` | draws without a controller | not under the seed; harmless for a directory-name suffix | minor |
| L3-5 | `StalledScopeDetectorTest.java:309-338,450-457` | rows built in the `@MethodSource` use a fixed 2020-01-01 `updatedAt` while tests detect at `lastProgress + overThreshold` | the idle span is years rather than minutes; whether the clock logic treats it as the old rows is not shown by reading | minor |

**Layer 3 not shown by reading:** whether surefire configures parallel execution (`@TestInstance(PER_CLASS)` on `StalledScopeDetectorTest` and `JobRecoveryStepTest` with shared instance fields would break under it; no `junit-platform` parallel property found in `pm-runtime` or `pm-core` test resources); the seed-replay behaviour of a static `@MethodSource` body (the lane ran a scratch test for the instance-field case); whether the path guard refuses the `data/<text>.absent` segment of `JGitSourceRepositoryTest.java:300`; `AssertionMessageScanTest` as a run.

**Layer 3 verdict:** findings — 5 (all minor); no test that cannot fail, no resource leak, no draw outside what the production code accepts.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | conforms | 16 restored messages 30 to 46 characters; allow-list untouched |
| CLAUDE.md § Code Standards | generators; no `Random`/`UUID`; a literal only where it is the contract and the test says so | deviates | `EnrolmentFileCheckTest.java:241` `someone-else` |
| CLAUDE.md § Code Standards | test data under the seed (`@EnableGeneratorController`) | deviates | the two worker tests and L3-3 |
| CLAUDE.md § Code Standards | no new fakes beyond ADR 026; no AAA phase comments; `@DisplayName` | conforms | `CopyReconciler` (`RecoveryStepFixtures.java:194-212`) is an extended record |
| CLAUDE.md § Code Standards | a record of four or more components carries `@Builder` | conforms (documented) | `CopyReconciler` has four components without it; the Javadoc `RecoveryStepFixtures.java:196-199` says Lombok is not in `pm-runtime` |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none).
- Duration: the lane waited on CodeRabbit quota three times (00:06, 02:04, 03:36) and reached its review at 05:43; one daemon bound expiry on the first `package` run (300 s default), re-submitted with `--timeout 2093`.
- Anomalies: the lane's report states two things its diff does not contain (the four formatter files, the three allow-list entries); the same pattern as the lanes of PLAN-V2-206 (`WorkflowValidator` exception) and PLAN-V2-228 (`b12baf38`).

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed `377d9b0e`, one minor fixed in `c4adacf8`, thread resolved; `sourcery` optional, refused for size (over 150,000 diff characters). Re-read: `runbook_lane review-gate --pr-number 709` answers `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, equal to the landing's numbers.
- CI/merge: merged through the merge queue as `ad349079` (`pr view` `state: merged`).
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=709` (issues 0, hotspots 0): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `709`; `landing` `landings/PLAN-V2-205.md`; `plan_marshall_plan_id` `v2-205-test-statements-draws-and-pairs`
- [x] epic.md narrative reconciled
- [x] the minor findings and the lane's residue staged as PLAN-V2-250
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- The remaining field draws, the literal and the two controller-less worker tests, the weaker punctuation alphabet, and the narrative correction: PLAN-V2-250.
