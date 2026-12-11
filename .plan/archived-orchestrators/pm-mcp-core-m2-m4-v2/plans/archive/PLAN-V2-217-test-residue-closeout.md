# PLAN-V2-217: The test-conformance residue of the converted pm-runtime and provider tests that no staged plan carries: tests that cannot fail, the hand-written doubles of pm-runtime, the unmeasured-message allow-lists, the parity residue and the evidence the landings asked for

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: the "Carried Open Items" of PLAN-V2-126 (the operator cut 126 to its D1 plus pull request #612, merge `1ae69d3f`, on 2026-11-25; the items it "absorbed" and the later carried bullets were never delivered); staged on the operator's decision of 2026-11-28 (settled): the carried items of 126 go into ONE regular leftovers plan, by the standing rule "leftovers go into a staged plan, none fits, so a cleanup plan". Every item was re-read at `0a47c6ca`; what a merge settled or another staged plan owns is in `## Not carried`.
lane: runbook
> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-217-test-residue-closeout.md` and is queued as one row file, `queue/PLAN-V2-217.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R06, R07, R10, R11, R14, R16, R18, R19, R20. (R05: no specification part changes; R12: no log message is added; R13: no stored format changes. R10: the parity tests of D5 read the `.schema.json` files and D4 reads `doc/log-messages/pm-runtime.adoc`; both stay byte-stable. R14: D5 and D6 edit tests of durable protocols, so the expected path is derived independently (item 9). R16: `pm-runtime:tests` is consumed by the assembly, so no published signature changes.)

Plan parameters: R06 developer documentation none (no production package changes); ADR directory `doc/adr/` (D4 amends ADR 012 by the amendment convention of `doc/adr/README.adoc`, no new number, R11); layout WS-11. R12 none.

**Read the skills first (R20).** `junit-core`, `java-core`, `java-null-safety` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-dev-java/skills/`, `cui-testing` of `pm-dev-java-cui`, `ref-asciidoc` of `pm-documents`; say in the first progress note which you read.

## Objective

The conversion of the `pm-runtime` and provider tests shipped green, and the analyses of its landings left residue that PLAN-V2-125, 141 and 203 to 206 do not own. Tests pass against the defect they name (the machine configuration store, the supervisor end path, the process-tree tracker, the provider absence contracts, the GitLab tab refusals); 21 hand-written doubles of the `pm-runtime` baseline await conversion; eleven unmeasured assertion messages carry their reasons only in pull-request bodies; two parity tests hold a gap comment on an unrelated helper; several landings asked for a run nobody recorded. This plan makes each test fail for the thing it names (a scratch mutation of the production code, reverted), converts what the baseline allows, records the allow-lists and the runs, and changes no production behaviour.

## Deliverables

All references are read at `0a47c6ca` and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit. Each new case fails under a named scratch mutation of the production code (reverted; run id in the PR body).

1. **The `pm-runtime` tests that cannot fail get the assertion that drives the code.** (a) `MachineConfigurationStoreTest.foreignPath` (`:273`) asserts in its second member a property of `MachineConfigurationStore.file(base)` that the refusal does not read; `variantOmitted` (`:292`) checks `contains("git")` on the `github` message, so it cannot tell the two apart: draw provider names that cannot contain one another and assert the refusal names its own. `MachineConfigurationStoreRootLockTest:63` compares `getClass()` after `assertThrows`: delete it; the POSIX-root assumption is stated or `@EnabledOnOs`. (b) Supervisor end path (PLAN-V2-165): `WorkerTerminationTest.aForcedEndRecordsTheCoarseMappingOfItsFate` (`:119-138`) uses `reason` only in `assertNotEquals`: bind each reason to its recorded end reason; `SupervisionPassTest` `:623-629` compares the value with itself through `.orElse(attemptEnd)`: assert the recorded reason and add the null guard case of `LossReason.recording`; `WorkerEndingTest.aRetryResumesAtTheFailedEffect` (`:316-339`) binds the fence once and `revoked()` is a boolean: count the revokes; `SupervisionPassTest.aFailingYieldIsReportedBesideAFailingGeneration` (`:1057`) puts no exception in flight: add the pass-level case where an exception outside the four caught types leaves `advanceReported` and the throwing yield does not replace it (PLAN-V2-154's Done-when); each literal of `failingYield`, `releaseFailingOnce` and the `20_000` at `:1066` is drawn or says it is the contract. (c) `ProcessTreeTrackerTest`: the nullable `rootStartedAt` (unreadable at construction and at refresh), the PID-keyed survivor filter (a survivor whose `Member` instance differs from the swept one), a `destroy()` that returns false, a survivor with an empty command. (d) `LaunchComposerTest.tokenAndRecord` asserts `idle_wakeups` with the literal `3` (`:182`): move it into a test of its own and draw the bound; `ColdStartComparisonTest` `describe(0, 300)` (`:65,85,104,125`) names 0 and 300 projects for data that has none; the `BOOT.minusSeconds(1)` row of `JobRecoveryStepTest` (`:458`) has no contract comment. (e) The `RUNS` lock of `CredentialStoreCheck` (`:60,179`) is asserted by no test: add one that serialises two runs.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-core
   - Persona: module-tester
2. **The absence contracts and the provider boundaries.** (a) The four provider `AbsenceContractsTest` classes (`-http`, `-github`, `-git`, `-gitlab`) build the record with `null` and read it back, so they pass before and after the `Optional` conversion: give each an assertion that drives the production code that sets the component (the `GitHubClient` thread and author mapper, the HTTP missing-ETag mapper, `JGitOperations` for `RepositoryInfo`, `Worktree`, `RefUpdate`, the glab command builder); the literals of those four and of `OptionalAbsenceContractsTest` (`github`, `line`, `5L`, `/base`, `ok`, `test`, `id`, `body`, `now`, `/worktree`) are drawn or say they are the contract. (b) `GitHubClient.isPullRequest` (`:338-348`): the not-JSON branch (`:344-346`) gets a test through `issueComment`. (c) `ForgeUrlTest`: the negatives of the GitLab arm (an unknown tab on a merge request, which passes today if the `!GITLAB_PULL_REQUEST_TABS.contains(...)` disjunct at `ForgeUrl.java:333` is deleted; two trailing segments; a zero and a padded number with a tab), a path of 23 segments with a tab (`ForgeUrl.java:256-258`), Forgejo `issues/N/files`; `GitHubCiProviderTest.refusesCommentOnPullRequest` (`:547-559`) draws the number and derives the request target from it.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-null-safety
   - Persona: module-tester
3. **The hand-written doubles of `pm-runtime` and the `AssertionError` the runner swallows.** (a) 21 of the 89 entries of `hand-written-doubles.txt` are the population PLAN-V2-136 and #416 named: four anonymous `ProcessGroupSignals` in `SubprocessJobRunnerTest` and one in `ProjectRecoveryTest`, the anonymous `RecoveryStep` of `PeriodicSweepTest`, `ManualTimers` in `WorkerEndingTest` and `WorkerLossDetectionTest`, ten typed `AuditSink` lambdas, three `ProcessCall` lambdas. Convert each to an EasyMock double (or the closed-list `AuditSinkDoubles` where ADR 026 lists it) and delete its baseline line in the same commit; a site that cannot be converted keeps its line and the PR body gives the reason. (b) `SubprocessJobRunner` catches `RuntimeException | Error` around protocol, process and audit calls (`:1226,1295,1545,1554,1580,1718,1726,1936`), so the `AssertionError` of an unexpected call on a mock is swallowed: every mock standing inside such a call carries `verify` or a one-line reason for a nice stub; one mutation run (an unexpected call) settles whether `verify` reports it with the EasyMock version the parent manages. (c) `SupervisorTestFixture.releasedPlans` (`:141,418`) is written and read by no test: assert it in the test that releases, or drop the recorder. (d) `SubprocessJobRunnerPidReuseTest` writes the four-row table of `pidReused` as four `@Test` methods (`:113-143`; the fourth row, differing readable instants, is the rare one) and its helpers take `Optional<Instant>` parameters (`:86,98,108`): one `@ParameterizedTest`, `@Nullable` parameters.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-core, pm-dev-java:java-null-safety
   - Persona: module-tester
4. **The guards: allow-lists and the listing control.** (a) `AssertionMessageScanTest` of `pm-runtime` (`:45-56`) writes the unmeasured list and asserts nothing on it: the 11 messages (`OutboundCallsArchTest` x8 with `withReport(...)`, `SocketOwnerTest:57`, the scan test itself, `HandWrittenDoubleScanTest:123`) carry their reasons only in pull-request bodies. Record each reason in an allow-list resource of the module and fail when the list grows; the six provider guards are in the same position and get the same. The comparison logic is published once in `pm-core:tests` (ADR 012; never copied per module). **Ask-at-refine (R07), ONE question:** if the ratchet helper of PLAN-V2-125 item 68(b) is not on main when the lane starts, does this plan add it to `pm-core:tests` (`AssertionMessages`) and let 125 consume it, or wait for 125? Recommendation: add it (65%); a `pm-core` file enters the surface only then. Amend ADR 012 by its convention. (b) The control `byteCheckNamesAChangedListing` of `RuntimeLogMessagesTest` (`:295-307`) compares a tampered copy with the same text, so it proves `LogMessageListing.same`, not `generatedListingIsCurrent` (`:283-293`): drive the check of the committed file against a changed copy, as PLAN-V2-125 does for the core and workflow holders.
   - Skills: pm-dev-java:junit-core, pm-dev-java:java-core, pm-documents:ref-asciidoc
   - Persona: module-tester
5. **The parity residue of PLAN-V2-123.** (a) `MachineConfigurationSchemaParityTest` (`:204-209`) and `HarnessEnrolmentSchemaParityTest` (`:163-164`) carry a "gap" comment (the rejecting case; owner "the work package `runtime-schema-validation`", a name that is no plan) that sits on a helper: verify at the codec whether the strict reader accepts an undeclared top-level member of `machine-config`; if so pin it as a named deviation with a test and move the comment to that test. No validator dependency is added (CLAUDE.md) and no staged plan owns the rejecting case: say so in the comment. (b) `CredentialStoreMoveRecordParityTest` (`:53-78`) lost the assertion that `format_version` is the first written member: restore it as a check of the written bytes. (c) `ProjectScriptInputSchemaParityTest` (`:54-55`) compares the schema `const` with `ProjectEnrolment.FORMAT_VERSION`, an unrelated record's constant, while its Javadoc (`:29`) says the version stays 1: compare with the contract value and say so.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester
6. **The lock tests and the evidence the landings asked for.** (a) `FileLockManagerTwoProcessIT` repeats one four-probe block in five tests (`:227-230,258-261,289-292,321-324,354-357`; setup and final assertion differ): a helper or a `@ParameterizedTest` where the setup allows; the literal `"qt-"` (`:348`) says it is the contract; `LockHolderProcess.Mode.of` (`:112`) turns an unknown argument silently into the plan mode (`:130`): refuse it. (b) `DerivedFactStoreLockTest.planLockAndConcurrentRefresh` (`:209`, the `LOCK_ORDER_VIOLATION` half): run once with the lock order broken and record the failing run. (c) A recorded mutation run of each of the `OutlineCodec`, `RoleAssignmentValue`, `RunningJob(latest)` and `requireAsked` tests of PLAN-V2-158 (they pin existing refusals; no failing-first run exists). (d) The audit PLAN-V2-140 asked for: since `reuseForks` is true (`pom.xml:182`) the classes of `pm-runtime` share a JVM, and the only evidence that none leaks static state (the JUL handler of `@EnableTestLogger`, `Locale.setDefault`, a process-global reader, threads) is green runs: audit the `pm-runtime` test classes for static fields, thread leaks and unrestored defaults; a finding only, unless a leak is found (then it is fixed in both arms).
   - Skills: pm-dev-java:junit-core, pm-dev-java:java-core
   - Persona: module-tester

**Done when:**
- D1 to D6, each case with its scratch-mutation run id; no production file changes (production code is unchanged against `0a47c6ca`).
- D1: a provider pair that can contain one another cannot be drawn; the PID-keyed filter mutated back to `Member` equality, a null root start treated as present, and an end reason mapped to another each fail a test. D2: setting `ReviewComment.author`, `ReviewThread.line`, `Response.etag` or a git record component from the wrong member fails its absence test; deleting the GitLab tab disjunct fails a case.
- D3: the baseline has 89 entries at `0a47c6ca` and 68 after the plan, or each unconverted entry is named with its reason in the PR body; a scratch unexpected call on a mock inside a swallowing catch fails its test.
- D4: a scratch growth of the unmeasured list fails the guard of `pm-runtime` and of a provider; the listing control fails against a changed copy of `doc/log-messages/pm-runtime.adoc`. D5/D6: the first-member check fails with `format_version` written second; `Mode.of("typo")` is refused; the recorded runs and the audit result are in the PR body.
- The suites keep their test counts per class as at `0a47c6ca` (a class may gain tests; D3(d) turns four methods into one four-row method and says so). Build: `verify -Ppre-commit` (rewrites reviewed; files the gate rewrites outside this plan's scope in their own commit), `verify` of `pm-runtime` and the provider modules touched, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-runtime -am`; per-module and targeted `-Dtest` runs with log ids where a full run exceeds the host's bound. Sonar: the open-finding read of the pull request is `0`, or each key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Substance, not form:** a test is accepted when a scratch mutation of the thing it names fails it, not when it calls `Generators`. A literal stays only where it is the contract and says so.
- **No production change, no new dependency or plugin, no more than 100 files per pull request.** No new hand-written double; no published signature of `pm-runtime:tests` changes (R16). Pre-1.0: no shim. Assertion messages carry 20 to 60 characters; no AAA comments.
- **Read every cited line at the head first** and drop what a merge settled (name the commit). **Every carried item gets an outcome** in the landing and the pull request: adopted, split to a NAMED plan, or dropped with the reason.
- **Sonar** (`resolve` reports `sonar: configured`): an open finding is fixed in a pushed commit, or DISMISSED ONLY ON THE OPERATOR'S SELECTION, recorded as `operator-selected: {issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`; the lane records no dismissal of its own and an `undecidable` read blocks.

## Claim Labels

All lines read at `origin/main` `0a47c6ca`.

- OBSERVED: `foreignPath` second assertion and `variantOmitted` `contains("git")` — read at `MachineConfigurationStoreTest.java:273-309`; the redundant `getClass()` — `MachineConfigurationStoreRootLockTest.java:63`
- OBSERVED: `ProcessTreeTrackerTest` pins a changed root start only (`:158-170`), `member()` always records the root start (`:116`), every handle answers `destroy()` true (`:109,128`) and only `Optional.of(command)` is answered (`:125-126,219-220`); the filter is `ProcessTreeTracker.java:218-220`, `rootStartedAt` `:134,161,170`
- OBSERVED: the end-path defects at `WorkerTerminationTest.java:119-138`, `SupervisionPassTest.java:623-629` and `:1057-1079`, `WorkerEndingTest.java:316-339`; `SupervisionPass.java:108-114,125,134-139`
- OBSERVED: `LaunchComposerTest.java:167-184` (literal `3` at `:182`); `ColdStartComparisonTest.java:65,85,104,125`; `JobRecoveryStepTest.java:458`
- OBSERVED: `CredentialStoreCheck.java:60,179-183` (`RUNS`); `CredentialStoreCheckTest.java` uses no thread or concurrency
- OBSERVED: the four provider `AbsenceContractsTest` classes and `OptionalAbsenceContractsTest` pass `null` and read it back (read in full); `GitHubClient.java:338-348` (not-JSON at `:344-346`); `ForgeUrl.java:256-258,333`; `ForgeUrlTest.java:131-173` has no unknown tab on a GitLab merge request; `GitHubCiProviderTest.java:547-559` (literal `7`)
- HYPOTHESIS: no test answers the guard read of `issueComment` with 200 and a non-JSON body (`GitHubCiProviderTest.java:533-602` read in part) — confirm at that class (verify-at-outline)
- HYPOTHESIS: the production sites that set the absent components are the `GitHubClient` thread and author mapper, the HTTP missing-ETag mapper (`Response.java:69` is one), `JGitOperations` and `GlabCommands.java:157` — confirm each below `pm-providers/*/src/main` (verify-at-outline)
- OBSERVED: `hand-written-doubles.txt` of `pm-runtime` has 89 entries (lines 4-92), the 21 named are lines 11, 22, 24, 25, 31, 34, 36, 39, 45-48, 67, 68, 70, 76-78, 85, 91, 92; `SubprocessJobRunner.java` catches `RuntimeException | Error` at `:1226,1295,1545,1554,1580,1718,1726,1936`; `SupervisorTestFixture.java:141,418` and no other file names `releasedPlans`; `SubprocessJobRunnerPidReuseTest.java:86,98,108,113-143`; four anonymous `ProcessGroupSignals` at `SubprocessJobRunnerTest.java:977,1088,1208,1511`, none throws
- HYPOTHESIS: the parent POM manages EasyMock 3.5 or later (the local repository holds 5.6.0 and 5.7.0), so `verify` reports an unexpected call a catch swallowed — settled by the mutation run of D3(b)
- OBSERVED: `AssertionMessageScanTest.java:45-56` of `pm-runtime` writes `UNMEASURED` (`:48`) and asserts nothing on it; `RuntimeLogMessagesTest.java:283-307`
- HYPOTHESIS: the counts 11 (runtime) and 6 (providers) are the landing of PLAN-V2-160's; recount with the guard output at the outline
- OBSERVED: gap comments at `MachineConfigurationSchemaParityTest.java:204-209` and `HarnessEnrolmentSchemaParityTest.java:163-164`; `CredentialStoreMoveRecordParityTest.java:53-78` has no first-member check; `ProjectScriptInputSchemaParityTest.java:29,54-55`
- HYPOTHESIS: the strict reader of `MachineConfigurationCodec` accepts an undeclared top-level member of `machine-config` — confirm at that class (verify-at-outline; if refuted the comment becomes a statement and no deviation test is added)
- OBSERVED: the 7 unread schema files (credential-file, host-tools, install-records, web-devices, login-environment, runtime, upgrade) exist below `pm-runtime/src/main/resources/de/planmarshall/runtime/`; a content search finds no reader of them in main or test code, and `MachineConfigurationCodec` is the module's only codec class
- OBSERVED: `FileLockManagerTwoProcessIT.java:227-230,258-261,289-292,321-324,354-357,348`; `LockHolderProcess.java:112,130`; `DerivedFactStoreLockTest.java:165-210`; `pom.xml:182`
- HYPOTHESIS: the tests of PLAN-V2-158 named in D6(c) live in `pm-core` and `pm-workflow` (`requireAsked` is in `QuestionRecord.java`) — locate at the outline
- Verify-first clause: before editing, list the open pull requests for one that touches these files (PLAN-V2-193 edits `OptionalAbsenceContractsTest`; 203, 204, 205 edit `GitHubCiProviderTest`); a refutation loops back to re-scope.

## Expected Surface

- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationStoreTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationStoreRootLockTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/WorkerTerminationTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/SupervisionPassTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerEndingTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerLossDetectionTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/SupervisorTestFixture.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ProcessTreeTrackerTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/launch/LaunchComposerTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/ColdStartComparisonTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/JobRecoveryStepTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/credentials/CredentialStoreCheckTest.java`
- OBSERVED: `pm-providers/pm-provider-http/src/test/java/de/planmarshall/provider/http/AbsenceContractsTest.java`
- OBSERVED: `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/AbsenceContractsTest.java`
- OBSERVED: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/AbsenceContractsTest.java`
- OBSERVED: `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/AbsenceContractsTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/OptionalAbsenceContractsTest.java`
- OBSERVED: `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/ForgeUrlTest.java`
- OBSERVED: `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubCiProviderTest.java`
- OBSERVED: `pm-runtime/src/test/resources/hand-written-doubles.txt`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/SubprocessJobRunnerTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/SubprocessJobRunnerPidReuseTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/ProjectRecoveryTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/PeriodicSweepTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/ServiceUnitInstallerTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/start/StartupSequenceTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/credentials/CredentialStoreAspectTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/credentials/CredentialStoreChoiceTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/credentials/CredentialStoreMoveTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/EnrolmentCheckTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/EnrolmentSidecarsTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/enrolment/HarnessesSidecarCheckTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/JobEnrolmentFixture.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/testing/AssertionMessageScanTest.java`
- OBSERVED: `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/testing/AssertionMessageScanTest.java`
- OBSERVED: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/testing/AssertionMessageScanTest.java`
- OBSERVED: `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/testing/AssertionMessageScanTest.java`
- OBSERVED: `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/testing/AssertionMessageScanTest.java`
- OBSERVED: `pm-providers/pm-provider-http/src/test/java/de/planmarshall/provider/http/testing/AssertionMessageScanTest.java`
- OBSERVED: `pm-providers/pm-provider-sonar/src/test/java/de/planmarshall/provider/sonar/testing/AssertionMessageScanTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/log/RuntimeLogMessagesTest.java`
- OBSERVED: `doc/adr/012-generator-artifacts.adoc`
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/testing/assertions/AssertionMessages.java`, only if the answer to the D4 question is "add the helper here" (the file exists; the edit is conditional)
- HYPOTHESIS: the allow-list resources, one per scanning module below its test resources directory (seven NEW files, named at the outline)
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationSchemaParityTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/launch/HarnessEnrolmentSchemaParityTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/credentials/CredentialStoreMoveRecordParityTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/job/ProjectScriptInputSchemaParityTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/lock/FileLockManagerTwoProcessIT.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/lock/LockHolderProcess.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/lock/DerivedFactStoreLockTest.java`
- Read only, not surface: the production classes named above, the scan test HandWrittenDoubleScanTest, ADR 026, the schema files and the pm-runtime log message listing are read and cited, none is edited.

## Not carried

Every carried item this plan does not adopt, with its reason (re-read at `0a47c6ca`).

- Wa73 C1, C2, `RuntimeDrainTest:124` order; Wa75 C6, C7; Wa77 C1, C2: shipped by #612 D1(a) to (c) (`1ae69d3f`, `history.md#PLAN-V2-126`).
- Wa73 C8, Wa75 C2, Wa77 C3 (lost failure details): 32 sites restored by #612 D1(d); the sites it missed are PLAN-V2-205 D5.
- Wa73 I3, Wa75 C1, Wa77 C4 and C7, Wa83 (2) (helper copies, `Fixture`, commit ids, versions, generator tests): PLAN-V2-203 D1 to D3.
- Wa73 I4, I2/S3/I8, Wa75 C3, C4, C5 and the classes with a controller and no draw, Wa77 I6/I7, Wa83 (4), (5): PLAN-V2-205 D1, D3, D4. Wa83 (1), (3), (6) and the Wa75 C4 statements: PLAN-V2-205 D2 (`SupervisorEnvironmentTest:36` is in its Claim Labels); Wa83 (7): its D1 table.
- The `TestBases` note, Wa77 I4 (`HostToolCalls`, `ProcessLiveness`, `JsonDocuments`, `README.adoc`, generators `package-info.java`), the `LspClientTest.stubborn` flake and PLAN-V2-140(a) (`WAITED_BOUND`), the coverage runs of Wa75 and Wa77, Wa82 (`StalledScopeDetectorTest` constant): PLAN-V2-206 D1 to D5.
- Wa79 findings 1 to 6, the table and the ADR 017 rationale: PLAN-V2-204. Wa79 finding 7 (the Sonar `projects` parameter, bearer authentication) is a production behaviour question for the operator, stays open; finding 8: `JudgmentEndpointRemoteTest` is deleted by PLAN-V2-129, the unused `@Builder` of `GitHubClientTest.ThreadData` (`:181`) is the four-component rule, the `HttpGenerators` rewrite is a gate artifact.
- Assertion messages outside 20 to 60 characters (Wa73 I6, Wa75 C9, Wa77 C8, Wa79 f5, Wa83 L3-5, Wa80/81, the PLAN-V2-99 sites): met and enforced by `AssertionMessageScanTest` (PLAN-V2-103, 105, 160; #532, #533); PLAN-V2-104 is superseded.
- The pm-core and pm-workflow halves of Wa80 to 82, the `AuditSchemaParityTest` and `MetricsSchemaParityTest` items, the core and workflow log-message byte controls, the static-state audit of those two modules, the `HoldingEverything`, `GraderFixtures`, `RoleResolver` and `StepHook` doubles and the pm-core ratchet (item 68(b)): PLAN-V2-125.
- Shipped owners: `RecordingProcessCall`, `FakeParticipant`, provider fakes (PLAN-V2-106); the `Dispatcher` conversion (PLAN-V2-93); `issueComment` and `ForgeUrl.issue()` (PLAN-V2-128; its L2-3 is adopted in D2 except the GitHub, Forgejo and GitLab-issue tab cases `ForgeUrlTest:131-173` tests); the lock-manager specification (PLAN-V2-124; its nits are PLAN-V2-156 item 14); the judgment endpoint classes (PLAN-V2-129).
- PLAN-V2-136: the `ActivityRecorderTest:129` message, ADR 026's surface sentence, the scan test and the `WorkerProtocol` check were done by #416; the `StartFailureGuardTest` nice stub documents itself (`:349-355`); classification and widening of the scan are PLAN-V2-141. PLAN-V2-66: the throwing anonymous `ProcessGroupSignals` is gone (four remain, none throws); the cooperative-and-stubborn sweep is pinned by `ProcessTreeTrackerTest.throwingMemberDoesNotStopTheOthers` (`:215-240`).
- Landing notes L1-2 and L3-3 of PLAN-V2-126 (one-sided pins): info, history. The unverified lead on the native `stalled-scope.properties` registration (register E9): only the native build in `plan-marshall-mcp` shows it.

## Remaining after this plan

- The 7 unread `runtime` schema files of PLAN-V2-123's bullet (d): no codec or reader exists in `pm-runtime`, so no parity test can be added and no staged plan owns them; the orchestrator decides which plan implements those stores (and then owns the parity tests) or whether the schema files are retired. **[Corrected 2026-11-30 (handle-open): the set is eight files without a reader (`host-tools`, `install-records`, `runtime`, `upgrade`, `login-environment`, `web-devices`, `project-script-output-v1`, `log-parser-facts-v1`), and `credential-file` HAS a reader (`FileSecretStore`) whose format disagrees with its schema, so "a content search finds no reader of them" in D5 is false for it. They are owned by the staged PLAN-V2-231 (one structural test, the credential deviation pinned, the decision on record); this plan touches none of its files.]**
- The 68 baseline entries of `hand-written-doubles.txt` this plan leaves (the credential `Keyrings` and `MemoryStore` doubles, `FakeTime`, `RecordingLocks`, `LockedKeyring` and others): conversion debt once PLAN-V2-141 classifies the baselines; the CLAUDE.md sentence "until PLAN-V2-125 and PLAN-V2-126 convert it" still names 126, which shipped only D1 (PLAN-V2-141 (e) aligns it).

## Scope rationale

Six deliverables, about 32 KB, is over the soft cap of about six and is kept whole on the operator's word of 2026-11-30 (handle-open, answer "1"): the deliverables are independent test-residue fixes in one module family, and a split would cost a second plan, a second re-ground and a second land over shared files. The lane's outline cuts D6(c), D6(d) or D2(c) if its budget needs it; whatever it cuts goes into a staged plan, never into silence.

## Dependencies and Sequencing

- Depends on: none hard (#612 is merged). D4 consumes PLAN-V2-125's ratchet helper if it is on main (the ask-at-refine question).
- Overlaps with (file level, the gate decides): PLAN-V2-193 (running; `OptionalAbsenceContractsTest`); 203 (`GitHubCiProviderTest`, `LaunchComposerTest`, `FileLockManagerTwoProcessIT`, `DerivedFactStoreLockTest`); 204 (`SubprocessJobRunnerTest`, `GitHubCiProviderTest`); 205 (`MachineConfigurationStoreTest`, `SupervisorTestFixture`, `GitHubCiProviderTest`); 150, 168 and 197 (`SupervisorTestFixture`); 141 (the baselines, the scan test); 125 (`AssertionMessages`). Serialise after 203 to 205 where one class is edited; the later plan re-reads the file.
- Adjacent to: PLAN-V2-208 and 214 (the start-spacing and `WorkerSupervisor` tests, not touched here).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-217-test-residue-closeout.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
