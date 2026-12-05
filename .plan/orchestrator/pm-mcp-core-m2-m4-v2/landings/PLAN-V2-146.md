# Landing Analysis: PLAN-V2-146 — The worker's listed read set, `readable_paths` with the credential rule, the socket list and the residue of the confined probe jobs

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #748 (merge commit `8ad978bf8`, 2026-12-04)

> Landing record for one plan that shipped. Written by the `analyze` verb (inbox scan, the sixty-fourth run, nineteenth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-146-worker-read-set-and-confined-probes-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version` unknown), folded into the standing recurrence. Under R22 (standing-rules r8) only a blocker, major, false claim or test that cannot fail leaves this record; the rest stays here. The majors are carried as deliverable 6 of PLAN-V2-149 (the rest of the confinement package, `depends on 146`).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — `readable_paths` and the credential-location rule | shipped-as-specified | `ProfileValidator` accepts `readable_paths` (`:255`) and passes both readable and writable entries through `CredentialLocations.refusesHomeRelative` (`:1136`); `CredentialLocations.HOME_RELATIVE` (`:41-44`) equals the 16 home paths plus `Library/Keychains` of `job-runtime/02:68`; `ProfileValidatorTest.CredentialRule` fails on revert (`~/.config`, `gradle.properties`, `~/.ssh/x`, `~`, `Library/Keychains`, with the `~/.cache` control accepted); `HeadlessBlock.readablePaths(home)` with `HeadlessBlockRecordsTest` |
| D2 — the listed worker read set | shipped-as-specified, with two named gaps | `WorkerReadSet.compose` (`:103`) grants the existing system locations, resolved executable prefixes reduced to the directory, bundle/profile/grant paths, then applies the credential rule; `WorkerReadSetTest` (home reduction, a symlinked prefix into `.ssh`, profile cache vs `.gradle`, a home grant) fails on revert; the LLM branch composes the listed mode with an empty denial (`JobConfinementComposer:277`), `WorkerJobTest.launchedWithListedReadSet` asserts `--listed-read` first, no `--deny-read` and the base never a `--read`, `JobConfinementTest.listedWithDeniedRefused` pins the constructor refusal. Gaps: the activity entry of a refused grant is a named residue (only `PM_RUNTIME-158` is logged); the supervisor supplies the bundle-managed files and cross-project grants empty |
| D3 — the socket list | shipped-as-specified | `JobConfinementComposerTest.SocketList` cells (no `SSH_AUTH_SOCK` gives no entry, no engine socket without the opt-in or for `project_script`, the bus on no kind, the GPG default and captured home, the daemon store), `JobConfinementTest.socketList`, `WorkerJobTest` `--socket` |
| D4 — the probe residue | shipped-as-specified for the caches, profile paths and captured environment; **the hook flag has no test** | `SubprocessJobRunner:815-824` passes the per-kind write set; `ProbeJobTest.writeSetOfTheRequestPerKind` and `capturedEnvironmentReachesTheEnvironment` fail if the runner passes `List.of()` again; `SubprocessJobRunner:1083` takes `JobRequest.runRepositoryHooks` but no test in `pm-runtime` names the field (L2-6) |
| D5 — documentation and bookkeeping | shipped | JOB-38 (`implementation-watch/job-runtime.adoc:267`) and JOB-36 (`:449`), ADR `runtime-job/021`, `/022`, `core-profile/021`, the guides, the Traceability row and the package README exist in the diff; drifts below |
| D6 — grading harness grammar and checkout leak | shipped | `WorkerGradingHarnessTest` six refused classes plus warm and zero-tool controls and the throwing fresh/warm start cells, each failing when `ENUM_VALUE` or the release is removed |
| D7 — composer boundaries and false sentences | shipped | `absentContainerKeepsTheMissingNameOrder` (real/a/b against real/b/a under the `addLast` mutant), `linkedProjectRootRefused`, `danglingLinkIntoBaseRefused`, `LockHolderProcessTest` (exact `unknown mode: typo`) |

The diff is 44 files, +2438 -156. Files no Expected Surface entry names: `JobRunner.java` (`ProbeRequest` gained `toolchainCaches`, `harnessWritablePaths`, `capturedEnvironment`: the D4 carrier, public `pm-core` API), `JobRequest.java` (`runRepositoryHooks`), `JobEnrolmentFixture.java` (the fixture moves project and tools outside the base for the new overlap refusals), `harness-profiles/01-profile-schema.adoc` (the D4 sentence), `WorkerStartRecordsTest`, `JobConfinementTest`, `WorkerJobTest`, `WorkerGradingHarness(+Test)` and `doc/log-messages/pm-runtime.adoc`; each is explained by D2 to D6. No `pom.xml` and no `OutboundCallsArchTest` file is in the diff.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) read the 44-file diff through git objects against the spec and the lane's message; the orchestrator re-read the decisive points at the merge commit (`JobConfinementComposer` `:270-300`, `:340-380`, `:405-440`; `SubprocessJobRunner:1078-1092`; `WorkerGradingHarness:185-215`; a search of `pm-runtime/src/test` for `runRepositoryHooks`: no hit; `job-runtime/02:64-72`), the review gate (`runbook_lane review-gate --pr-number 748`: 0 threads, 0 body findings, `all_handled`, merge allowed) and Sonar (plain HTTP, `pullRequest=748`: 0 open issues, quality gate OK). By reading: no build, no test run, no write. The mutant and failing-run log ids, the gate counts and the CI states are not shown by reading.

### Layer 1 — Specified

- The premises hold at the parent: `forJob` composing `--write/--read/--deny-read`, `readable_paths` pinned as unimplemented, the closed list copyable (`HOME_RELATIVE` equals the spec's 16 paths plus the macOS one), the D6 grammar premise (`enum_val` is alpha then alpha/digit/underscore/hyphen; the old check refused only `|` and `]`), the D6(b) leak (`startFresh/startWarm` ran outside the `try`), the D7(a), (b), (e) premises. Not shown by reading: the `pm-exec` launch-report members (they live in `pm-mcp-clients`) and that `startProbe` has no production caller.
- L1-1 (minor): the spec header says five deliverables and one commit each while seven are listed.
- L1-2 (minor, the origin of L3-1): the Done-when and D2 name only the worker READ set as never holding a credential location, while `job-runtime/02:68` (the file the spec cites) binds the worker WRITE set too, and no deliverable or test order carried the write-side refusal for enrolment `write_paths`.
- L1-3 (minor): the D4 test-order hint "a version probe writes only tmp and dev" contradicts the specification's own sentence that the composer supplies the data directory for every harness probe; the lane records it as imprecise in the PR body.

### Layer 2 — Implemented

- L2-1 (minor): D2 asks for an entry that would expose a credential location to be left out with a named activity entry; only `PM_RUNTIME-158` is logged (`JobConfinementComposer:313`), the activity entry is a named residue (owed with the activity journal's producer).
- L2-2 (minor): the bundle-managed files and cross-project grants are channelled through `WorkerStart` but `WorkerSupervisor:480` supplies both empty, so a listed worker cannot read its harness settings until the assembly fills them (named residue).
- L2-3 (minor): the D3 re-ground said to reconcile `CONTAINER_SOCKETS` with the specification; the list (`:107`) is unchanged and still holds `/run/docker/docker.sock`, which `job-runtime/02:92` does not name.
- L2-4 (minor): `busNeverListed` feeds only `SSH_AUTH_SOCK`; a captured unix `DOCKER_HOST` naming the bus on an opted-in `build` job has no cell.
- L2-5 (minor, false sentence): the lane says `forJob` "refuses with `CredentialLocations.refuses`" a linked write grant; the code drops and logs only the harness writable paths (`addHarnessWritablePaths`) and never filters enrolment `write_paths`.
- **L2-6 (major, test missing for added behaviour):** D4's "take the git-hook flag from the job" (`JobRequest.runRepositoryHooks` into `forJob` and `JobEnvironmentComposer.of(job, id, true)`, `SubprocessJobRunner:1083`) is covered by no test; reverting the plumbing to `false` stays green.
- L2-7 (minor, drifts): the package file's new Remaining list omits Task 13 (self-check), Task 14 (git identity) and the paths-stage half of Task 2 although the row stays open; `job-runtime/02:131` still ends "A version probe writes nothing else"; `:68` re-adds an implementation gap that D7(b) says belongs in the watch; ADR `runtime-job/021` says the job-private directory is the one `--read` path of the listed mode although `forJob` also adds the project root and every composed grant.

### Layer 3 — Correct

- **L3-1 (major, security): enrolment `write_paths` reach a worker's write set with no credential rule.** `workerProjectWrites` (`JobConfinementComposer.java:405-420`) appends `writePaths` of a writer worker (and of a read-only one when outside the root) unfiltered, so `write_paths=[~/.gradle]` or `[~/.m2]` puts `gradle.properties` or `settings.xml` in the worker's write set, and per ADR 021 in its read set, contrary to `job-runtime/02-confinement-and-environment.adoc:68` ("no entry of a worker's write set may be … or contain … a credential location"; "a declared toolchain cache such as `~/.gradle` stays in the write set of a `build` job and is not readable for a worker"); `gradleCacheIsAWorkerNoReadAndABuildWrite` asserts only the read side.
- **L3-2 (major lead, depends on enrolment validation not read):** `read.add(projectRoot)` (`:283`) is unconditional; an enrolled `project_root` equal to the home or containing `~/.ssh` (enrolment checks only absolute and normalized, as read by the leaf) gives the listed worker the home, breaking the never-the-home invariant.
- L3-3 (minor): the socket values of the captured environment are vetted only against the session bus for `SSH_AUTH_SOCK` (`:364`); `SSH_AUTH_SOCK=/run/docker` or `/tmp` lists a directory that grants every socket below it, and a unix `DOCKER_HOST` naming the bus is listed for an opted-in `build` job (`:354`).
- L3-4 (minor): `forProbe` passes harness writable paths and caches through `addProbeWrite` (base overlap only) while `forJob` resolves links against `CredentialLocations` for workers: a profile writable entry that is a link into `~/.ssh` is granted to a harness probe.
- L3-5 (minor): bundle, profile and grant paths are granted as normalized lexical paths while only executables are real-resolved, so the credential check at compose time and the launcher's open later can differ if a link is retargeted; `CredentialLocations.resolvedThroughExistingAncestor` (`:152`) treats a dangling link as missing, unlike `danglingTargetOverlaps` (`JobConfinementComposer:566`).
- L3-6 (minor, spec-level): the prefix rule widens `~/.local/bin/tool` to `~/.local` and `~/.cargo/bin/tool` to `~/.cargo` (a `credentials.toml` becomes readable) because only the closed 17-entry list guards a prefix.
- L3-7 (not shown by reading): matching is case-sensitive (`~/.SSH` passes `refusesHomeRelative`); whether `toRealPath` canonicalises case on a case-insensitive macOS volume is not shown.
- L3-8 (spec-level): the compiled list grants `/proc`, so a same-uid worker could read other processes' `environ` unless `pm-exec`'s PID namespace hides them (`exec-hardening`, owed).
- **L3-9 (minor, rule break):** `WorkerGradingHarness.warm` (`:196`) catches `RuntimeException` (a generic catch CLAUDE.md forbids in production code, held by `@SuppressWarnings("java:S1181")` and a `cui-rewrite:disable` for a handler no specification names) while `fresh` releases through `finally`; an `Error` from `workers.start` leaks the checkout on the warm path.
- L3-10 (minor): `ProbeRequest` built through its builder with an unset list throws `NullPointerException` while `WorkerStart`'s compact constructor silently defaults null lists: two null contracts for the same kind of component.
- L3-11 (minor): `CredentialLocations.resolvedThroughExistingAncestor` duplicates the composer's copy and `CredentialLocationsTest` has no two-missing-name case, so this copy's `addFirst` order is unpinned.
- Held by reading: base grants dropped by real-path overlap in both directions, a listed mode plus `--deny-read` refused (`JobConfinement.java:92-95`), a symlinked prefix resolved before the reduction (`WorkerReadSet.java:144-161`), component-wise `Path.startsWith` (`~/.sshx` accepted), `PM_RUNTIME-158` logging only the job id and paths.

**Layer 3 verdict:** no blocker; the seven deliverables are delivered and their tests can fail. Two majors on the confinement boundary (L3-1 is confirmed by reading; L3-2 depends on how enrolment validates the project root) and one major test gap (L2-6). The lane's "all 7 deliverables fully met" holds for the specified text; the specified text left the write-side rule out (L1-2).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages 20 to 60 characters | conforms | a scripted scan of the added single-line messages found none outside the range (multi-line forms not exhaustively read) |
| CLAUDE.md § Code Standards | every `LogRecord` asserted by its constant | conforms | `WORKER_READ_SET_ENTRY_REFUSED` (`PM_RUNTIME-158`, next free WARN id) is asserted through `LogAsserts` in the `ListedReadSet` cells and listed in `doc/log-messages/pm-runtime.adoc` |
| CLAUDE.md § Code Standards | `@Builder` at four components; `@NullMarked`; public types documented | conforms | no new package |
| CLAUDE.md § Dependencies | no dependency or plugin added; outbound-call guard unchanged | conforms | no `pom.xml`, no `OutboundCallsArchTest` file, composition only |
| CLAUDE.md § Code Standards | never catch generic `RuntimeException` in production code | deviates | L3-9 |
| CLAUDE.md § Code Standards | test data from generators; a literal states why it stays | deviates (minor) | `ProbeJobTest.capturedEnvironmentReachesTheEnvironment` and `JobEnvironmentComposerTest.capturedRows` use `de_DE.UTF-8` literals with no contract statement |
| CLAUDE.md § Code Standards | JUnit 5, EasyMock, no new hand-written fake, no AAA comments | conforms | only the existing `FakePmExec` is edited |
| CLAUDE.md § Module Documentation | ADR per decision, numbering per directory | conforms | `runtime-job/021`, `/022`, `core-profile/021` follow 020; the text drifts in L2-7 |
| persona-security-expert | untrusted input refused by default at path and socket boundaries | deviates | L3-1 to L3-4 |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 equal to the lane's.
- Anomalies: two operator questions (the probe's captured login environment, answered "from the terminal client's request"; the self-review budget, answered "open the PR now"); the lane's self-review ended `budget-exhausted` after three rounds; one heredoc, shell `grep`/`sed`/`wc` and `cp` (stated rule breaks); one transient CI red (`quarkus-alignment`, a 404 on the Maven Central BOM, rerun green); the inbox could not be read (`no_mailbox`, `never_delivered`) at three reads.

## Routing and Merge Behavior

- Review: `coderabbit` (required) reviewed `ce0e582b0` with 13 inline findings, all handled; the review gate holds at any head (`review_complete_after_handling`); `sourcery` (optional) refused twice on its diff-size limit. Re-read: 0 unresolved threads, 0 body findings, merge allowed, equal to the landing.
- CI/merge: merged through the merge queue as `8ad978bf8`.
- Sonar: `sonar_open_new_issues=0` against the plain-HTTP read `pullRequest=748` (issues 0, gate OK): equal.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `748`; `landing` `landings/PLAN-V2-146.md`; `plan_marshall_plan_id` `v2-146-worker-read-set-and-confined-probes`
- [x] epic.md narrative reconciled
- [x] the majors L3-1, L3-2, L2-6 and the minors L3-3, L3-9, L2-3, L2-7 appended as deliverable 6 of PLAN-V2-149 (WS-06, now six deliverables; it depends on 146, whose package it continues); the rest stays in this record
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- PLAN-V2-149 deliverable 6 (staged): the residue above. No ask at refine added.
- Owed outside: `pm-mcp-clients` owes `exec-listed-read-set`, `exec-socket-list` and `exec-hardening` (the runtime composes `--listed-read` and `--socket`, the deployed `pm-exec` does not parse them yet); the assembly fills `ProbeRequest.toolchainCaches/harnessWritablePaths/capturedEnvironment`, `JobRequest.runRepositoryHooks` and `WorkerStart.bundleManagedFiles/crossProjectGrants`; the concept document _Job Confinement_ is owed in `plan-marshall-documentation`.
