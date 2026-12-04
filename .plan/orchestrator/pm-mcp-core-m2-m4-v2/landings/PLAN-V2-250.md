# Landing Analysis: PLAN-V2-250 — The closeout of PLAN-V2-205 and PLAN-V2-231: the draws, the statements and the pairs

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #730 (merge commit `64fdc8dadd76f6d9bda20050dbf45ed784b63e29`, 2026-12-04)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, ninth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-250-closeout-of-205-draws-statements-and-pairs-residue-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence. Under the practice of 2026-12-03 only the findings below marked "carried" leave this record; every other minor stays here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the draws that stayed in field initializers | shipped-as-modified (four places the lane's sweep could not see remain; the sweep claim "only the fixtures" is refuted) | converted and verified by reading: `ProviderDefaultBuilderContractTest:31`, `pm-workflow` `VerificationResultTest` (`location` drawn in `@BeforeEach`), `PendingEntryCreationTest` (nine draws, same order, draw count per test unchanged), `RelayVersionCheckTest` (three disjoint version ranges, `MutableClock` instant in its constructor), `ModelCatalogueCodecTest` (the lane's one R19 addition); both fixtures carry the Javadoc reason and it is true (all 11 `new JobEnrolmentFixture()` sites are in `@BeforeEach`) |
| D2 — the statements that contradicted their code | shipped-as-specified | `EnrolmentFileCheckTest` (boolean cell, generated `foreignUser` = `USER + "-" + letters`, no `someone-else` left), `@EnableGeneratorController` on both worker tests (their only draws are the fixture's, built in `@BeforeEach`), the `TestBases` Javadoc |
| D3 — the weaker draws | shipped-as-specified | `JGitSourceRepositoryTest.text()` (`strings + ',"' + strings + strings`: always a comma and a quote, never a leading or trailing space), CSV cells quoted, JSON escaped; `WorkerGenerationContractTest` (`generationId + "-other"`); `StalledScopeDetectorTest` Javadoc |
| D4 — the statement of the lane | borne out | the four files named by the PLAN-V2-205 landing are residue of #707 (`git show --stat ad349079` contains none), the allow-list was last touched by #703 |
| D5 — the guard, the control and the statements of 231 | shipped-as-specified (one control row missing) | `UnreadRuntimeSchemaFilesTest` scans `src/test/resources` too and states its scope, ADR 018 `:105-110` agrees, five new control rows each trip exactly the rule they name, `@EnabledOnOs({LINUX, MAC})` on exactly the two store-writing methods, `FileSecretStore.path(account)` used |

Files outside the Expected Surface: `AwaitingBoundsBuilderContractTest` and `AwaitingBoundsCheckTest` (whitespace-only, `git diff -w --stat` empty; they look like gate rewrites and the squash hides whether they were their own commit); `ModelCatalogueCodecTest` (disclosed).

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the 19 files; the orchestrator re-read the decisive claims at their lines (the four missed draws), and re-read the review gate (`review-gate --pr-number 730`: 0 threads, 0 body findings, `all_handled`) and Sonar (`pullRequest=730`: 0 issues). By reading: no build, no test run, no write.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The spec cites `VerificationResultTest.java:34-35` under `pm-workflow`, but those lines are the instance field `at` of the `pm-runtime` class `config/VerificationResultTest`; the `pm-workflow` class has `static final LOCATION` at `:44` | checked | refutes | the re-read: `pm-runtime/.../config/VerificationResultTest.java:34-35` |
| L1-2 | DW2 ("each changed test fails on the scratch mutation it names") cannot be met for pure draw moves, Javadoc and annotation changes; the lane's statement that it is unsatisfiable for them is right | checked | confirms | spec Done-when |
| L1-3 | DW3 read literally also covers `static final` draws (292 lines in 70 files in `pm-core`, 33 in 16 files in `pm-workflow`, none in `pm-runtime` or `pm-provider-git`); the operator's instance-only narrowing contradicts it | checked | confirms | the spec should have said instance-only |
| L1-4 | The premise "a path guard accepts `data/<text>.absent`" is moot: `readFile` applies only `TreeWalk.forPath` | checked | refutes | `JGitOperations.readFile` |

### Layer 2 — Implemented

| Claim | Verdict | Evidence |
|-------|---------|----------|
| The lane's sweep returns only the fixtures' eight draws | **refuted** | four places remain, all re-read at the head: `pm-runtime/.../config/VerificationResultTest.java:34-35` (`at`, a class with `@EnableGeneratorController`), `PlanOverridesCodecTest.java:59-60` (`updatedAt`, a two-line initializer), `LeaseCodecTest.java:431-433` (`holder`, `project` of the `@Nested` class `Records`, built before the controller's callbacks), `QualificationFixtures.java:115,117` (`Item.commit`, `Item.denominator`, no controller, no reason stated); the single-line PCRE could not match them |
| "Done-when DW3 met" | not met under the instance-only reading either | the four places above |
| Each converted test can still fail | checked | see Layer 3 |
| D4 | borne out; `a83c9eba` exists in the object store, is not an ancestor of main and holds exactly the four files, so "committed as `a83c9eba`" was true on the lane branch and its content is not in the #709 squash | `git log` |

### Layer 3 — Correct

- **No defect in the changed code.** No changed test lost an assertion or became unable to fail; moving a draw into `@BeforeEach` leaves the draw count per test unchanged (one instance per test) and puts the draws under the controller's seed; `text()` cannot produce a value its consumers refuse and no unquoted use of it remains; the five new control rows each falsify exactly one named rule (`plainHttpId` the scheme test, `hostlessId` the host test, `noId` the `instanceof String` guard, `requiredlessFormatVersion` exactly `["#/required"]`).
- **Carried (one):** a gap in the `#/required` branch: no row has a top-level `required` list that lacks `format_version`; mutating `!required.contains("format_version")` to a bare `instanceof List` check still passes every row (`UnreadRuntimeSchemaFilesTest:367`). Appended to PLAN-V2-253 deliverable 11(b).
- **Minors kept here, no deliverable:**
  - `TestBases.java:26`: "drawn without `@EnableGeneratorController`, so a failing run cannot be replayed" is overbroad: the suffix is seeded whenever a caller carries the controller; only the integration tests lacking one are unreplayable.
  - `JGitSourceRepositoryTest.java:117`: the Javadoc reason "the commit-path rule refuses a backslash and a control character" names a rule `readFile` never applies to `data/<text>.absent`; leaving them out is conservative and harmless; `{@code data/&lt;text&gt;.absent}` renders the entities literally.
  - `UnreadRuntimeSchemaFilesTest.java:486`: the comment "a binary file carries no name a guard could read" is stronger than the code (a stored jar or UTF-16 text is skipped even if it holds the name; a binary that happens to be valid UTF-8 is scanned); ADR 018's "a file that nothing reads cannot go unlisted" is looser than the name match.
  - `StalledScopeDetectorTest.java:89`: "the detector reads that instant only as the anchor of the idle span" is slightly stronger: it also reads `updatedAt` for `overlapNanos`, `idleSince` and the episode key (`StalledScopeDetector.java:279-285,335`); the outcome is unaffected.
  - The `static final` draw population (292 + 33 lines): the operator's scope selection, an information line, not a deliverable.

**Layer 3 not shown by reading:** whether the new JGit round-trip assertions and the five new control rows pass; whether any scratch mutation fails its test (the 17 log ids are the lane's); the full verify and Sonar results beyond the plain-HTTP read.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages 20 to 60 characters (changed or added only) | conforms | 31 to 46 characters |
| CLAUDE.md § Code Standards | generators; no `Random`, no `UUID.randomUUID()`; no AAA comments; `@DisplayName` | conforms | none added |
| junit-core | no field-initializer draw in a class that carries the controller | deviates | the four places in Layer 2 |
| spec D1 | the sweep named with its output; a kept field draw says why | deviates | the sweep missed multi-line and nested-class initializers; `QualificationFixtures.Item` has no reason |
| spec Expected Surface / R19 | files within the surface | partial | `AwaitingBounds*` whitespace-only files outside it |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 equal to the lane's.
- Duration: 23 daemon builds, none in-process, none killed; one scratch mutation failed to compile and was replaced, not evidence.
- Anomalies: one shell `sed -i`/`grep` pair for a rename, reported by the lane; the operator selected the per-test instance-field scope before the PR.

## Routing and Merge Behavior

- Review: `coderabbit` reviewed `72139066`, one nitpick handled in `ed6c3c33` (the imported text is now compared exactly; the quote-doubling mutation fails it); `sourcery` refused on its own budget (optional). Re-read: 0 unresolved threads, 0 body findings, merge allowed, equal to the landing.
- CI/merge: merged through the merge queue as `64fdc8da`.
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=730` (issues 0): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `730`; `landing` `landings/PLAN-V2-250.md`; `plan_marshall_plan_id` `v2-250-closeout-of-205-draws-statements-and-pairs-residue`
- [x] epic.md narrative reconciled
- [x] the refuted sweep claim and the missing control row appended to PLAN-V2-253 as deliverable 11 (no new plan); every minor stays in this record
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- The four missed field draws, the rescan with a multi-line pattern, and the `#/required` control row: PLAN-V2-253, deliverable 11.
- The `static final` draw population is the operator's to extend or not; no plan carries it.
