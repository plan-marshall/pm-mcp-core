# PLAN-V2-250: The closeout of PLAN-V2-205: the draws that stayed in field initializers, the literal and the two controller-less tests that contradict their own statements, the punctuation alphabet, the lane's two unborne claims, and the guard, the control and the statements of PLAN-V2-231's two new tests

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: the three-layer analysis of the landing of PLAN-V2-205 (`landings/PLAN-V2-205.md`, #709 `ad349079`, the orchestrator's analysis of 2026-12-03, a read-only leaf whose decisive points the orchestrator re-read at their lines): the five deliverables delivered, 56 test files, no production change, no test that cannot fail; what is left is five classes outside the scanned set that still draw in a field initializer, one literal beside a sentence that says it is generated, two worker tests whose Javadoc advertises fixture draws that no controller puts under the seed, a text generator that carries none of the CSV and JSON characters the spec asked the round trip to survive, a pair that must differ with no guard, and two statements of the lane's landing message that its diff does not bear out. No staged plan owns these tests, so the leftovers are staged as one regular closeout plan. Extended on the sixty-fourth run (fifth pass) with deliverable 5, the residue of the analysis of the landing of PLAN-V2-231 (`landings/PLAN-V2-231.md`, #716 `a518d937`): the naming guard, the matched control and the statements of its two new test classes.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-250-closeout-of-205-draws-statements-and-pairs-residue.md` and is queued as one row file, `queue/PLAN-V2-250.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R05, R06, R08, R10 (every changed or new test fails on the scratch mutation it names, by log id), R13, R16 (generator signatures unchanged), R19, R20.

Plan parameters: R06 — developer documentation none (a test-only plan); ADR none; layout WS-11. **Read the skills first (R20):** `junit-core`, `java-core`, `javadoc` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-dev-java/skills/` and `cui-testing` of `pm-dev-java-cui`; say in the first progress note which you read. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-205 made the statements of 26 test classes true per datum, moved the draws of 30 classes under the seed, made the credential-store pairs unable to be equal and restored 16 diagnostics. The analysis found it sound by reading. What is left: (a) five classes outside the set the plan scanned still draw in a field initializer, which a `@GeneratorSeed` replay does not reproduce (the lane's own scratch result); (b) `EnrolmentFileCheckTest.java:241` keeps the literal `someone-else` in a test whose Javadoc (`:46-49`) says the foreign user is generated; (c) `WorkerSupervisorLaunchTest` and `WorkerDrainParticipantTest` now say the fixture draws the project, plan, sha and generation ids, yet neither carries `@EnableGeneratorController`, so those draws are not under the seed; the four `*KilledRuntimeIT` lost the controller but still draw through `TestBases.create`; (d) `JGitSourceRepositoryTest.text()` carries none of the comma, quote, backslash and newline characters the spec asked the round trip to survive, and can draw an all-space text; (e) `WorkerGenerationContractTest.equalityNeedsTheGenerationId` draws two ids that must differ with no guard. And the lane's landing message states two things the diff does not contain.

**Added on the sixty-fourth run (fifth pass), from the analysis of PLAN-V2-231 (#716, `a518d937`; `landings/PLAN-V2-231.md`):** the same kind of residue sits in the two test classes that landing added. `UnreadRuntimeSchemaFilesTest`'s naming guard is a substring match over `src/test/java` and is bypassed by a name built in pieces or kept outside `.java` sources; its matched control leaves the https scheme, the host, the `#/required` branch and an absent `$id` unfalsified; `CredentialFileSchemaDeviationTest` drives the POSIX-only `FileSecretStore.put` without `@EnabledOnOs`; the Javadoc says both classes "are no reader" while the pin reads the schema, and ADR 018 says an unread schema file "cannot go unlisted" while the test covers only `*.schema.json` below `src/main/resources` of `pm-runtime` and counts a name in any test source as read. Deliverable 5 states or pins each.

## Deliverables

All references are read at `ad349079` (`origin/main` after #709) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

1. **The draws that stayed in field initializers.** Move the field-initializer draws of `ProviderDefaultBuilderContractTest.java:31-32` (pm-runtime), `VerificationResultTest.java:34-35` (pm-workflow), `PendingEntryCreationTest.java:71` (pm-core) and `RelayVersionCheckTest.java:62-64,359` into `@BeforeEach` (or the test body), as PLAN-V2-205 did for its sibling `ProviderDefaultTest`; `JobEnrolmentFixture.java:123,132,135` and `SupervisorTestFixture.java:104-111` draw in fixture field initializers by design and are consumed in `@BeforeEach`: state that in each fixture's Javadoc if it is not already stated. Sweep the other test classes of the four modules with a counting command (a field-level `= …Generators.…` on a class with `@EnableGeneratorController`, multi-line initializers included) and fix or list what it finds; name the command in the landing message. A class that keeps a field draw says why in a one-line comment.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
2. **The statements that contradict their code.** (a) `EnrolmentFileCheckTest.java:241`: draw the foreign user of the `@CsvSource` row or move the row to the generated `foreignUser` (a method source), or say in the Javadoc that this row's name is the contract; whichever stays, the Javadoc and the code agree. (b) `WorkerSupervisorLaunchTest` and `WorkerDrainParticipantTest`: either carry `@EnableGeneratorController` (so the fixture's draws are under the seed) or narrow the Javadoc to say the fixture draws are not seed-replayable; decide by what the controller costs the class (read it) and name the reason. (c) The four `*KilledRuntimeIT` and `TestBases.create`: state in `TestBases` Javadoc that the directory suffix is drawn without a controller and is not replayable, or give the four ITs the controller back; the suffix is a directory name, so the statement is the cheaper fix.
   - Skills: pm-dev-java:junit-core, pm-dev-java:javadoc
   - Persona: module-tester
3. **The weaker draws.** (a) `JGitSourceRepositoryTest.text()` (`:105-108`): add the CSV and JSON characters the round trip is meant to survive (comma, double quote, backslash, a line break if the cell allows one) or state in its Javadoc why the alphabet carries none, and trim or fix the draw so it cannot be all spaces or start or end with a space the validation rejects; a scratch mutation that drops the escaping fails the test. (b) `WorkerGenerationContractTest.equalityNeedsTheGenerationId` (`:92-97`): derive `other` from `generationId` (suffix, as the credential-store pairs do) so it cannot be equal. (c) State once, in `StalledScopeDetectorTest`'s Javadoc or the `@MethodSource` comment, why the rows use a fixed 2020-01-01 `updatedAt` and that the detector's clock logic does not read it; if reading shows it does, make the rows relative to `lastProgress`.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
4. **The statement of the lane.** The landing message of PLAN-V2-205 says four files rewritten by the pre-commit gate (`RoleKeywordsSpecificationParityTest`, `WorkflowValidator`, `OnboardRunSchemaParityTest`, `ConfigKeyRegistryTest`) are residue of its PR, "committed as `a83c9eba`", and that three allow-list entries of the assertion-message scan were removed; neither is in the merge `ad349079` (those four files are in #707; the allow-list file is last touched by #703 and untouched here). State the correction once in this plan's landing message (a squash merge hides whether a commit existed on the branch); change no file for it.
   - Skills: pm-dev-java:junit-core
   - Persona: module-tester

5. **The guard, the control and the statements of PLAN-V2-231.** (a) `UnreadRuntimeSchemaFilesTest` (`:441-457`): the no-unread-name guard either closes the bypass it can (a text block or a resource outside `src/test/java` is scanned; a name built in pieces is stated as out of reach) or its Javadoc (`:69-73`) and ADR `doc/adr/018-placement-of-schema-files-without-a-codec-of-their-own.adoc` (`:103-106`) say what it covers: `*.schema.json` below `src/main/resources` of `pm-runtime`, a name occurring in a `src/test/java` source; "are no reader" becomes "are no parity test" (the pin loads the schema and reads its `required` and `properties`). (b) The matched control gains the rows that falsify what it leaves: an id that is not https with a valid host, a document whose only violation is the top-level `required` branch of `format_version`, an absent `$id`; a scratch mutation that drops the scheme or host test fails its row (a log id each). (c) `CredentialFileSchemaDeviationTest` carries `@EnabledOnOs({LINUX, MAC})` as `JobConfinementComposerTest` does for its symlink tests, or its Javadoc names why a POSIX-only `put` needs none; the file name is taken from the package-private `FileSecretStore.path(account)` and not rebuilt. (d) The landing message of this plan states once: PLAN-V2-231 (#716) landed with five changed files, the fifth being `doc/adr/README.adoc` (the index line D2(a) requires) and not four; its spec's two clauses (no unread name in another test class; the pin names `credential-file.schema.json`) pulled against each other and the two-path exemption is the disclosed resolution; the lane's "65 tests" is not settled by reading (a run settles it); the assembly-side facts (`SocketBinding.writeRecord` omits `format_version` while `runtime.schema.json:6` requires it; `RuntimeRecord` reads `pid`, `start_instant`, `version`) are the lane's reading of the assembly and the client repository and are not re-read here.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester

**Done when:**
- Deliverables 1 to 5 hold at the head of `main`.
- Every changed test of 1 to 3 and 5(b) fails on the scratch mutation it names (a log id each); a mutation that does not fail its test is reported.
- The counting command of 1 reports no field-level draw left in a class that carries the controller, or lists each with its comment; its output is in the landing message.
- No `src/main` file of any module changes; no test method or factory row is added or removed except where 3(a) needs a row for a newly drawn character, named in the landing message.
- Every assertion carries a message of 20 to 60 characters; test data from generators with the contract literals marked; no leftover tool-call markup in any changed file.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `test -pl {module} -am` for each module changed, and the integration profile of `pm-runtime` if a `*KilledRuntimeIT` or `TestBases` changes, each with a log id, targeted `-Dtest` where a full verify exceeds the host's budget.
- Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.**
- **Not reopened:** the 23 statement files that still say "every datum" and name contracts or fixture literals, the four GitHub/GitLab `OWNER` sites (the settled contract of the static `@MockResponseConfig` paths), `JobLogTest`, the audit torn-line literals and `EndpointFixtures` (each decided "no change" and supported), the credential-store pair constructions.
- **Not this plan's:** production code of any module; `StalledScopeDetectorTest` structure beyond 3(c) (PLAN-V2-253 owns the 1301-line class and `AlternateLimitsLoader`).
- **No dependency or plugin is added.** No more than 100 files per pull request.
- **Sonar:** an open finding is fixed in a pushed commit, or dismissed ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
- **Tests that can fail.** A changed test fails on the code it guards (a failing run or a mutation, by log id); a test of a refusal asserts the reason, not only the type (`CLAUDE.md`, R20).

## Claim Labels

All lines read at `origin/main` `ad349079` on 2026-12-03 (the leaf's reading; the orchestrator re-read each decisive point at its line).

- OBSERVED: field-initializer draws remain at `pm-runtime/src/test/java/de/planmarshall/runtime/config/ProviderDefaultBuilderContractTest.java:31-32`, `pm-workflow/src/test/java/de/planmarshall/workflow/verify/VerificationResultTest.java:34-35`, `pm-core/src/test/java/de/planmarshall/core/store/PendingEntryCreationTest.java:71` and `pm-runtime/src/test/java/de/planmarshall/runtime/start/RelayVersionCheckTest.java:62-64` (through `version(…)`, `:69-72`), each class carrying `@EnableGeneratorController`, none in the diff of #709
- OBSERVED: `EnrolmentFileCheckTest` keeps `@CsvSource({"rw-r--r--, ", "rwx------, ", "rw-------, someone-else"})` at `:241` while its Javadoc says the foreign user is generated — `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/EnrolmentFileCheckTest.java:46-49,241`
- OBSERVED: neither `WorkerSupervisorLaunchTest` nor `WorkerDrainParticipantTest` carries `@EnableGeneratorController` (`git grep -c` over both returns no match), while `SupervisorTestFixture.java:104-111` draws the four ids — `pm-runtime/src/test/java/de/planmarshall/runtime/worker/`
- OBSERVED: `TestBases.create` draws `Generators.integers().next()` for the directory suffix and the four `*KilledRuntimeIT` of `pm-runtime/.../start/` call it without a controller — `pm-runtime/src/test/java/de/planmarshall/runtime/test/TestBases.java:38`
- OBSERVED: `text()` is `Generators.strings("abcdefghijklmnopqrstuvwxyz0123456789 .:;_-()[]", 3, 20)` — `pm-provider-git/src/test/java/…/JGitSourceRepositoryTest.java:105-108` (the file is found by `git ls-tree`)
- OBSERVED: `equalityNeedsTheGenerationId` draws `other` independently of `generationId` — `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerGenerationContractTest.java:92-97`
- OBSERVED: `pm-runtime/src/test/resources/assertion-message-allow-list.txt` and the four formatter-rewritten files are not in `git show --stat ad349079`
- HYPOTHESIS (the leaf's reading, not re-run): the idle span of years in the `StalledScopeDetectorTest` rows does not change the clock logic's outcome (`:309-338,450-457`); surefire configures no parallel execution; a path guard accepts the segment `data/<text>.absent` of `JGitSourceRepositoryTest.java:300` — confirm/refute at the head (verify-at-outline)
- OBSERVED: the guard reads `.java` files below `src/test/java` and matches by `String.contains`, with the two exempt paths `BASE + '/testing/UnreadRuntimeSchemaFilesTest.java'` and `BASE + '/credentials/CredentialFileSchemaDeviationTest.java'` — `pm-runtime/src/test/java/de/planmarshall/runtime/testing/UnreadRuntimeSchemaFilesTest.java:441-457,74-76` at `a518d937`
- OBSERVED: `CredentialFileSchemaDeviationTest` carries `@EnableGeneratorController` and no `@EnabledOnOs`, and `FileSecretStore` uses `PosixFilePermissions` — `pm-runtime/src/test/java/de/planmarshall/runtime/credentials/CredentialFileSchemaDeviationTest.java:39-41`, `pm-runtime/src/main/java/de/planmarshall/runtime/credentials/FileSecretStore.java:23-24,56`
- OBSERVED: the matched control's failing id is `https://cuioss.de/a b` (it fails on the space) and the valid id is https, so a dropped scheme or host test survives; both `const` documents list `required`, so the `#/required` branch is never exercised — `UnreadRuntimeSchemaFilesTest.java:243-244,315,320-324,344-346`
- OBSERVED: ADR 018 says "a schema file nothing reads cannot go unlisted" — `doc/adr/018-placement-of-schema-files-without-a-codec-of-their-own.adoc:103-106`; the Javadoc says "Both are no reader" — `UnreadRuntimeSchemaFilesTest.java:71`
- HYPOTHESIS (the leaf's reading, not re-run): the `required` rule inherits every ancestor's `properties` and is looser than the applicators need (`:355-373`), and `idsAreUnique` skips a file with no `$id` (`:184`) — confirm/refute at the head and state it in the test's Javadoc if it stays (verify-at-outline)
- Verify-first clause: if a merge since `ad349079` settled a statement or a draw, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

- OBSERVED: the test classes named above in `pm-runtime`, `pm-workflow`, `pm-core` and `pm-provider-git`, and `TestBases`.
- OBSERVED (deliverable 5): `pm-runtime/src/test/java/de/planmarshall/runtime/testing/UnreadRuntimeSchemaFilesTest.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/credentials/CredentialFileSchemaDeviationTest.java`, `doc/adr/018-placement-of-schema-files-without-a-codec-of-their-own.adoc`.
- HYPOTHESIS (edited only where the sweep of 1 finds a cell): further test classes with a field-level draw under a controller, at most 100 files.

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-205 is merged, #709).
- Overlaps with: the gate decides against the in-flight plans at emit. `StalledScopeDetectorTest` is also edited by PLAN-V2-253 and PLAN-V2-230; whichever merges second re-reads its lines.
- Adjacent to: PLAN-V2-125 and PLAN-V2-126 (the hand-written doubles), PLAN-V2-248 (the routing tests).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-250-closeout-of-205-draws-statements-and-pairs-residue.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
