envelope_version=1
sender_type=plan
sender_id=rb-v2-250-closeout-of-205-draws-statements-and-pairs-residue
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-04T01:39:34Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-250-closeout-of-205-draws-statements-and-pairs-residue
epic=pm-mcp-core-m2-m4-v2
pr=#730
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2235
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

Standing rules of epic `pm-mcp-core-m2-m4-v2`: revision **r7**; rules that apply and were read: R05, R06, R08, R10, R13, R16, R19, R20. Skills read before the work: `pm-dev-java:junit-core`, `pm-dev-java:java-core`, `pm-dev-java:javadoc`, `pm-dev-java-cui:cui-testing`.

## 1. Deliverables

Spec read from the **ledger worktree** (`spec_source: ledger_worktree`; no `spec_differ` marker). Every reference re-read at the head; no merge since `ad349079` had settled one of them.

**D1 — the draws that stayed in field initializers.** Met.
- `ProviderDefaultBuilderContractTest` — the draw moved into the test body. Order `mutation-after`: `ProviderDefault`'s canonical guard changed to never refuse; the test failed. Failing run `a1f1863ced27425aa92bbe810bbbf21c`; passing at `d9d63f69`. Commit `c5cedeb9`.
- `VerificationResultTest` — `LOCATION` became an instance field drawn in `@BeforeEach`. Order `mutation-after`: `List.copyOf` removed; `shouldCopyViolations` failed (`a59935383dcf4d018581e69b42c934de`). Commit `c5cedeb9`.
- `PendingEntryCreationTest` — all nine field draws moved into `@BeforeEach`. Order `mutation-after`: `composeRequest` no longer copies the description; five tests failed (`8d258c069daf47ad988432fe1fc56345`). Commit `c5cedeb9`.
- `RelayVersionCheckTest` — the three version draws and the check moved to `@BeforeEach`; `MutableClock`'s instant draw moved to its constructor. Order `mutation-after`: truncation dropped; `shouldTruncateLongVersion` failed (`af4bbace6a5345709dd3da20a03fe561`). Commit `c5cedeb9`.
- The sweep found a fifth class, `ModelCatalogueCodecTest`, and converted it (commit `c5cedeb9`), named as the one surface addition under R19.
- `JobEnrolmentFixture` and `SupervisorTestFixture` keep their field draws and now state in their Javadoc that they are field initializers by design, consumed in `@BeforeEach` (commits `c5cedeb9`). Order `none` for these two: no behavioural mutation applies to a Javadoc sentence.
- Sweep command (named here, its output in §"Sweep output"): `rg -n -U --pcre2 '^\s{4}(?:(?:private|protected|public)\s+)?final\s+[A-Za-z][^=;]*=\s*[^;]*?\.next\(\)' pm-core/src/test/java pm-workflow/src/test/java pm-runtime/src/test/java pm-providers/pm-provider-git/src/test/java`.

**D2 — the statements that contradicted their code.** Met.
- `EnrolmentFileCheckTest` — the `@CsvSource` cell is now a boolean and the foreign owner is the generated `foreignUser`; the Javadoc ("the foreign user … are generated") is now true. Order `mutation-after`: the owner check dropped; the foreign-owner row and `foreignOwner` failed (`af4bbace6a5345709dd3da20a03fe561`). Commit `3e2190d3`.
- `WorkerSupervisorLaunchTest`, `WorkerDrainParticipantTest` — `@EnableGeneratorController` added. Reason: read against the ~40 sibling worker tests, every one carries it and builds the fixture in `@BeforeEach`, so the controller costs the class nothing and its draws become replayable. Order `mutation-after`: role skills dropped in `PromptComposer` → `composesThroughTheLandedComposer` failed; `endIdle` emptied → `idleWarmWorkerEndsOnEndIdle` failed (both `6644edc2c80e4a63ba4607cfaa8ef339`). Commit `3e2190d3`.
- `TestBases` — Javadoc states the suffix is drawn without a controller and is not replayable. Order `none` (a statement; the integration profile was run because `TestBases` changed). Commit `3e2190d3`.

**D3 — the weaker draws.** Met.
- `JGitSourceRepositoryTest.text()` — always carries a comma and a double quote, never begins or ends with a space; CSV cells are quoted and the JSON diff escaped; a backslash and a line break are left out with the reason (the same draw names a path segment, which the commit-path rule refuses). Order `mutation-after`: escaping dropped → `complete`, `changedFile`, `removedRepository`, `unservedCommit` failed (`66dcd01337ba41f3be45d9ff8222f15f`); and after CodeRabbit's round-trip finding the imported item is compared exactly, failing under a reader that doubles an embedded quote (`a5ec9ba340c149a081662716a1c36295`). Commits `8b5aef86`, `ed6c3c33`.
- `WorkerGenerationContractTest.equalityNeedsTheGenerationId` — `otherId = generationId + "-other"`. Order `mutation-after`: `equals` compares `role` → the test failed (`6644edc2c80e4a63ba4607cfaa8ef339`). Commit `8b5aef86`.
- `StalledScopeDetectorTest` — one statement in the class Javadoc. Order `mutation-after`: the detector's awaited predicate dropped → `shouldNotHoldScopeAwaitingAnEvent[3]` failed (`6644edc2c80e4a63ba4607cfaa8ef339`). Commits `8b5aef86`, `d9d63f69`.

**D4 — the statement of the lane.** Met by this message, no file change. The correction: the four files the PLAN-V2-205 landing named as its own pre-commit rewrites (`RoleKeywordsSpecificationParityTest`, `WorkflowValidator`, `OnboardRunSchemaParityTest`, `ConfigKeyRegistryTest`) and the "committed as `a83c9eba`" story are residue of **#707**, not of that PR — `git show --stat ad349079` contains none of them; and the claim that three allow-list entries were removed is not borne out: `pm-runtime/src/test/resources/assertion-message-allow-list.txt` is not in `ad349079` and was last touched by #703. A squash merge hides whether a branch commit existed.

**D5 — the guard, the control and the statements of PLAN-V2-231.** Met.
- (a) `UnreadRuntimeSchemaFilesTest` scans `src/test/resources` too (binary files skipped), states that the guard is a substring match over `src/test/java` sources and `src/test/resources` files and that a run-time-assembled name is out of reach, and says "no parity test" instead of "no reader"; ADR 018 states the same scope. Order `none` (the guard's behaviour is pinned by the parameterized checks; its mutations are 5(b)'s). Commit `21291493`, reworded in `d9d63f69` and `72139066`.
- (b) The matched control gained a non-https id with a valid host, an id without a host, an absent `$id`, and a document whose only violation is the top-level `required` of `format_version`. Order `mutation-after`: scheme test dropped → failed (`5f8dde29ad8a4e9d9753fcf644389ca0`); host test dropped → failed (`c12cb3572ad1465e896acc199d8f29ec`). Commit `21291493`.
- (c) `CredentialFileSchemaDeviationTest` guards the two store-writing tests with `@EnabledOnOs({LINUX, MAC})` (the control still runs on every OS), and takes the file name from `FileSecretStore.path(account)`. Order `none` (mechanical). Commits `21291493`, `d9d63f69`.
- (d) Met by this message: PLAN-V2-231 (#716, `a518d937`) landed **five** changed files, the fifth being `doc/adr/README.adoc` (the index line its D2(a) requires), not four; its spec's two clauses (no unread name in another test class; the pin names `credential-file.schema.json`) pulled against each other and the two-path exemption is the disclosed resolution; its lane's "65 tests" is not settled by reading — a run settles it; the assembly-side facts (`SocketBinding.writeRecord` omits `format_version` while `runtime.schema.json:6` requires it; `RuntimeRecord` reads `pid`, `start_instant`, `version`) are that lane's reading of the assembly and the client repository and were not re-read here.

**Sweep output.** The command above over the four modules' test trees returns only the eight draws of the two documented fixtures — `JobEnrolmentFixture:125,134,137` and `SupervisorTestFixture:105,107,109,112` — each with its Javadoc reason. It matches non-static instance field initializers (per-test draws). The operator selected that scope; the narrowing and its residue are in §9.

## 2. Personas and skills

- Persona `persona-module-tester` for every deliverable (the spec declares `Persona: module-tester`), applied as a standard; `persona-code-reviewer` for the two self-review rounds and for triaging the PR comment.
- Domain skills per deliverable, as declared: D1 `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; D2 `pm-dev-java:junit-core`, `pm-dev-java:javadoc`; D3 `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`; D4 `pm-dev-java:junit-core`; D5 `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`. `pm-dev-java:java-core` was also read (production-code adjacency for the mutations).
- Skills added for surface drift: none. The one class outside the declared surface, `ModelCatalogueCodecTest`, belongs to `pm-core`, whose skills the deliverable already named.

## 3. Hypotheses

- D1: field-initializer draws remain in the four named classes — **confirmed** at `ProviderDefaultBuilderContractTest:31-32`, `VerificationResultTest:44`, `PendingEntryCreationTest:71-82`, `RelayVersionCheckTest:62-66,359`; the sweep also confirmed the `Expected Surface` hypothesis that a further class exists (`ModelCatalogueCodecTest:50-54`).
- D3(c): the idle span of years does not change the clock logic's outcome — **confirmed**: the detector reads `updatedAt` only as the idle anchor (`StalledScopeDetector.java:279,321-335`), so the fixed instant changes only the size of the span.
- D3(a): a path guard accepts `data/<text>.absent` — **confirmed for a comma and a quote** (`CommitPaths.java:38-44` admits both) and **refuted for a backslash or a control character** (both refused), which is why `text()` carries neither; the segment rename is a read path, not a commit path, so the grammar is the one that applies.
- D5(a): the naming guard reads `.java` files below `src/test/java` and matches by `String.contains` — **confirmed** (`testSources()`), and now also reads `src/test/resources`.
- D5(a): the `required` rule inherits every ancestor's `properties` and `idsAreUnique` skips a file with no `$id` — **confirmed by reading** (`collectRequiredViolations` threads `enclosing`; `idsAreUnique` guards on `instanceof String id`), and both are now stated by the matched control rather than the Javadoc.

## 4. Findings

- Self-review round 1 (sub-agent, `persona-code-reviewer`): F1 (DW3 scope read literally — high) → the operator selected the per-test instance-field scope; F2 (DW2 unsatisfiable for annotation/Javadoc-only changes — medium) → reported as `none` above; F3–F7 (low: guard wording, duplicated rationale, `@EnabledOnOs` at class level, unmarked control literals, mis-described `instanceVersions`) → fixed in `d9d63f69`. Round 2: one residual (a message at `:216` still said "test class") → fixed in `72139066`; nothing else open.
- CI: no finding.
- PR comment (CodeRabbit, review body, `nitpick`): "Assert the imported text as well as its validity" on `JGitSourceRepositoryTest` — triaged as a real gap (a reader could drop an embedded character and still produce a valid item). Fixed by comparing the imported item's `input.question` and `target.answer` exactly with the drawn values (`ed6c3c33`); the mutation that doubles an embedded quote now fails the test (`a5ec9ba340c149a081662716a1c36295`). Disposition: `finding: coderabbit nitpick nitpick-1 — ed6c3c33`.
- PR comment (Sourcery): quota refusal (see §5); no finding to triage.
- `review-gate` on the merge head: 0 unresolved threads, 0 review-body findings, `merge_allowed: true`.

## 5. Reviewers

| Reviewer | Required | Outcome | Head reviewed | History |
|---|---|---|---|---|
| coderabbit | yes | reviewed | `72139066` (its `final_review_risk_coverage` marker: `sourceCommitId`/`coveredCommitId` = `72139066…`, `kind=reviewed`) | triggered once with `@coderabbitai review`; its one nitpick handled in `ed6c3c33`; marked `review_complete_after_handling`, so the qualifying review stands for the later heads and no re-trigger was posted (§7). Its check is `NEUTRAL/skipping` on the later heads, as expected. |
| sourcery | no | refused (quota) | — | triggered once with `@sourcery-ai review`; it answered that the budget of 250 000 diff characters is spent and a review is possible in ~17 h. Optional bot: no gate, no quota policy. |

No standing-authorization gap: the required reviewer's qualifying review is on record and every finding of it is handled.

## 6. Operator questions

1. Asked before the PR: "Deliverable 1's sweep and its Done-when say … How should the sweep be scoped?" — options: (a) keep the per-test instance-field scope; (b) extend to static-final draws too; (c) report DW3 not met and stop. Selected: **"Keep the per-test instance-field scope"**. No option was marked recommended.
No other question was asked; no free-text operator message was used as a decision.

## 7. Rule check

- Guard: `none on this harness (unenforced)` — the resolve result reports `guard: none` for opencode, so nothing was enforced and `{guard_log}` carries no line for this run; this is not a claim that all rules were kept.
- One rule breach by this run, recorded rather than hidden: a single shell `sed -i`/`grep` pair was used to rename `LOCATION`→`location` in `VerificationResultTest` while editing D1. Every other file operation used the file tools; the rename is otherwise correct and is in `c5cedeb9`.
- Spec read: `spec_source: ledger_worktree`; no `spec_differ` marker was reported.
- `executor-skew`: `match` (executor 0.1.2235, lane 0.1.2235).
- Routing: every build used the default routing; `build-routing` answered `auto` with `executor_in_worktree: present`; no build fell back and none was retried.
- Git: no stash, no restore, no rebase, no force-push; the base branch was brought in by one merge commit carrying the trailer.

## 8. Build server

- Setup preflight: `ready` (registered, verified handshake).
- Builds: `daemon_longpoll` 23, `in_process_fallback` 0. Mechanisms per the client's `[BUILD-SERVER] resolved build` line (`mechanism=daemon_longpoll` on every submit).
- Fallbacks: none; no degraded result, no launch-fault retry, no `killed` job; one scratch mutation failed to compile before it was corrected and is replaced, not evidence.
- Log ids: `1299e839…` (verify), `96a4edb0…` (verify -Ppre-commit), `3b726f2b…` (pm-runtime integration profile), `1325a30a…`, `8153f2f2…`, `cca977b4…`, `8cb5a7fd…`, `86894799…` (head verifies), plus the mutation runs `a1f1863c…`, `af4bbace…`, `8d258c06…`, `a5993538…`, `6644edc2…`, `66dcd013…`, `5f8dde29…`, `c12cb357…`, `a5ec9ba3…`.
- `runtime_stamp_reason`: not reported; `plugin_version` is `unknown` because the resolve seam returned no bundle version.

## 9. Residue

- **The static-final population (disclosed narrowing).** The sweep's literal wording also matches `static final` field draws; `pm-core` alone has 292 of them (`ProfileLoaderTest:52-67`, `AstNodeModelTest:51`, `TaskProtocolContinuationTest:52-53`, …), `pm-workflow` about 30, plus `pm-runtime` and `pm-provider-git`. They are drawn once per JVM at class initialisation, are not per-test data, and were left untouched by PLAN-V2-205 as well. The operator selected the per-test instance-field scope for this plan; converting or commenting the static population is a follow-up of its own, and it would exceed this spec's 100-file bound.
- **D4 and D5(d)** are statements, carried in §1; no file was changed for either, as their text requires.
- **One scratch mutation did not compile** (a `SkillSource`/`List` type mix in `LaunchComposer`) and was replaced by a `PromptComposer` mutation that did; the failed compile produced no evidence.
- **Sourcery** could not review (quota); optional, no gate.
- Nothing else is open; `cleanup_owed=false` (no base worktree was created, the plan worktree was removed cleanly, the branch and its remote ref were pruned).

## Sweep output

```text
JobEnrolmentFixture.java:125  private final ProjectEnrolment drawn = CoreGenerators.projectEnrolments().next();
JobEnrolmentFixture.java:134  final String scriptId = "script-" + Generators.longs(100, Long.MAX_VALUE).next();
JobEnrolmentFixture.java:137  final String module = "module-" + Generators.longs(100, Long.MAX_VALUE).next();
SupervisorTestFixture.java:105  final String project = RuntimeGenerators.projectIds().next();
SupervisorTestFixture.java:107  final String plan = RuntimeGenerators.planIds().next();
SupervisorTestFixture.java:109  final String sha = RuntimeGenerators.sha256Digests().next();
SupervisorTestFixture.java:112  final String generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
```

Each has its one-line reason: the fixture is constructed in the consumer's `@BeforeEach`, so the draw is under the per-test seed (`JobEnrolmentFixture:64-68`, `SupervisorTestFixture:84-88`).
