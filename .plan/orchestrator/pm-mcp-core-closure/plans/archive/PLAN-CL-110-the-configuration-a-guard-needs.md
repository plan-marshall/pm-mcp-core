# PLAN-CL-110: The configuration a guard needs, and later leftovers

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
runner: land-spec
package: none (leftovers; `phase-sub-workflows` was closed by #1267)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It is full (eight deliverables, R22 item 3); a later leftover goes to PLAN-CL-116.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: no schema changes; R14 and R15: engine code.)

Plan parameters:

- R06 developer documentation: `workflow-sanity.adoc` and `workflow-execute.adoc` (deliverables 2 and 3); `workflow-epic.adoc` (4); `runtime-config.adoc` and `workflow-model.adoc` (5); `provider-git-primitive.adoc` (6); `provider-git.adoc` and `workflow-plan.adoc` (7); `runtime-worker.adoc` (8); `workflow-verify.adoc` of `pm-workflow/doc/developer/`, and `workflow-dsl.adoc` there if it describes the clause. The decision goes into a new ADR of `workflow-verify` that replaces ADR 006.
- R12 log message holder: `WorkflowLogMessages`, only if a record is needed.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

A guard of a workflow unit can say which keys of the configuration it reads (`depends_on_config`), but not which value it needs. So the verifier cannot tell under which configuration a link is active, and the check the specification asks for is missing: a state or a transition that no configuration reaches is refused, and one that some configurations miss is reported. The operator decided that the clause names the value beside the key.

The later leftovers stand beside it: an accepted credential line that covers a replaced secret (2), the open end of the remediation of Phase 5 (3), a prerequisite follow-up that its own source keeps from starting (4), a misspelled machine setting that lowers the qualification without a word (5), statements that say more than the code does (6), a git layout that stops every worker of a project (7), and the task of a refused start that nobody ends (8).

## Provenance

- Operator decision of 2026-12-25 on issue #71 of plan-marshall-documentation, option 1 of 4, recommended at 80 %, recorded by the message `spec-code-deltas-003`. Rejected: evaluating the guard per value, dropping the clause until a unit needs it, leaving it open.
- This epic re-read the points at `402609c59` on 2026-12-25.
- Deliverables 2 and 3: the analysis of PLAN-CL-88 (`landings/PLAN-CL-88.md`, M1 to M3, minors 1, 8 and 9), re-read at `19bd9a945` on 2026-12-25.
- Deliverable 4: `landings/PLAN-CL-106.md` M1. Deliverable 5: `landings/PLAN-CL-109.md`, § Majors, raised by the message `pm-mcp-core-kit-002`. Deliverable 6: `landings/PLAN-CL-106.md` minors 2, 5, 7, 8 and 10, and `landings/PLAN-CL-109.md` minors 1, 8, 15 and 16. Re-read at `8fe36a314` on 2026-12-26.
- Deliverables 7 and 8: `landings/PLAN-CL-107.md` M1 and M2, with its minors 1, 2, 5 and 6. Re-read at `d662d87ad` on 2026-12-26.

## Deliverables

One pull request, one commit per deliverable. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **A guard names the value of the configuration it needs, and the verifier checks reachability under it (tests first, R10, R14).** (a) Verify first: re-read `GuardSpec`, `WorkflowParser` (the clause), `GrammarClause`, `WorkflowPrinter`, `UnitGraph`, `VerificationRule`, the seams listed in `WorkflowValidatorTest`, Workflow DSL 01 (grammar, _Configuration-dependent guards_) and 04 (Rule 3), ADRs `workflow-verify/004`, `/006` and `/037`, and where the domain of a configuration key is declared; search the tests for the clause. (b) The clause is `depends_on_config [key=value, …]`, for example `[project.review.mode=strict]`. The form without a value is refused; no unit ships with it, so there is no transition. A value outside the key's domain and a key that is named twice are refused. A guard is active when every key it names has the named value. (c) Rule 3 enumerates the combinations of the values of the keys a unit declares (every value of an enum, `true` and `false` of a boolean) and compares; it evaluates no predicate. A state or an outcome transition that no combination reaches is refused at its line, and one that some combinations miss is reported with them. The number of combinations has a bound, and a unit above it is refused by name, never checked in part. (d) The grammar, Rule 3, the new ADR, the developer guide and the test list of seams state it; ADRs 004 and 006 name their successor; `PM-WATCH-DSL-5` is deleted where a named test covers it; the rows of `owed-outside.adoc` that wait for the issue are closed, and the line of `Traceability.adoc` follows.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **An accepted credential line covers what the operator saw (tests first, R10).** (a) Verify first: re-read `AddedLinesStep` (`markCommits`, `distinguish`, `redactedDigest`), `SanityRun` (`GitInput.commits`, `filterDecided`), `MarkersStep`, `GitOperations.log` (it answers newest first), Phase Workflows 09 (the steps `markers` and _Credential-shaped values_, _Decided Once_, _Credential Barrier_) and ADR `workflow-finalize/013`. (b) The commits of `GitInput` are handed in oldest first. Its Javadoc, the guide `workflow-sanity.adoc` and the row _The sanity-check phase_ of `owed-outside.adoc` say so, with the reason: the first equal redacted line keeps its key and each later one is numbered, so a secret that a later commit puts in its place is asked and not passed by the older acceptance. (c) Phase Workflows 09 says what the code builds: the key of a marker and of a credential-shaped line holds the digest of the redacted line. It also says what an `accept` covers: this occurrence, and not another secret a later commit puts on the line; after a rewritten history in which the accepted line is gone, an equal redacted line keeps the acceptance. ADR 013 says the same.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The remediation of Phase 5 has no open end (tests first, R10).** (a) Verify first: re-read `RemediationCommit` (`call`, and `settle`, which since PLAN-CL-85 also attaches the commit to the round record), `ExitBarrier`, `EnvelopeReturn` and the next envelope, State Catalogue 03 (`execute.remediation-commit`, `execute.exit-barrier`) and 05 (`git.detect-artifacts`, `git.artifact-review`), Phase Workflows 03 § Exit Barrier and the guide § Committing the Fix. Say in the progress note who removes a leftover and when. (b) A dirty tree that holds only leftovers the review keeps ends the state in the phase's exit `hand_back`, with the paths named and no row written; it never returns through the sweep to the same barrier. A leftover the review deletes is no case of this: the tree is clean then. (c) The guide and the owed row _The Phase 5 remediation routing_ say that the mark of a remediation, the stored envelope id, moves to the next envelope together with the open fixes when the envelope ends early, and with it the class and the round of the remediation. Without the two the commit is written as an ordinary change, and the round has no commit in its record and no row in the fix balance. (d) Dropped on 2026-12-26: #1267 closed the package `phase-sub-workflows`; nothing of it is left to do here.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **A prerequisite follow-up gets its place while its source waits for it (tests first, R10, R14).** (a) Verify first: re-read `EpicAdmission.admit` (the count of the running rows, the order, `overlapViolation`), `EpicNextWork.nextPlan` and `startOrReport`, `EpicStagingCheck.dependsOn`, Model Work 08 § Launchable Plans (_Admission_) and § _Overlap at admission_, Phase Workflows 08 § Follow-Up Plans, Store Schemas 04 (what a row waits for) and ADR `workflow-epic/018` at the head of `main`. (b) A running row that relies on the candidate, directly or through other rows, does not count toward `parallelization_scope` for that candidate, because its plan waits for the candidate and neither would ever go on; the exemption from the overlap already says the same. Every other running, pausing or paused row counts as before, and so does the source for every other candidate. (c) Such a candidate comes before the position order, in the automatic start and in _next plan_ alike, so that no other row takes the place first. (d) A row that waits for `scope` while a running row relies on it can no longer occur; the consequence in ADR 018 that names raising the scope and _next plan_ as the way out goes. Model Work 08, Store Schemas 04, ADR 018 and the guide say what the code does.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **A misspelled setting of the machine is refused by its name (tests first, R10, R13).** (a) Verify first: re-read `MachineConfigurationCodec` (`COPIED_MEMBERS`, `copyMember`) as PLAN-KIT-10 and PLAN-KIT-12 of `pm-mcp-core-kit` left it (`readEcosystems` copies the other members through; its Javadoc, ADR `runtime-config/014` and `runtime-config.adoc` say that a copied member is not checked, which this deliverable makes false for `project_defaults` and corrects), `machine-config.schema.json` (`project_defaults`), `$defs/settings` of `local-config.schema.json`, `EffectiveConfigKeys` with its parity test, `MachineQualification.settings`, the other readers of `project_defaults` (`EpicSettingsStore`, `CleanupSettings`), Domain Extensions 06 (the row of the operator files) and ADR `workflow-model/006` at the head of `main`. (b) The schema closes `project_defaults`, and the specification calls a file with an undeclared member invalid. The codec copies the object through unread, so `qualificaton` leaves the qualification at 80 and 5 without a word. The codec refuses a member of `project_defaults` that `$defs/settings` does not declare, on a read and on a write, and names it. The names come from one place in `pm-core` that a test holds against the schema, never from a second list. (c) `MachineQualification` refuses the same member with the same names. At the top level it stays tolerant, as ADR 006 says, because the codec reports that. (d) The run names in its landing every other closed object of the file that is still copied through unread; it does not build those checks. ADR 006 and the guide follow; no schema changes.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **Statements say what the code does, one locked leftover is refused as the guide says, and one test stops failing by chance (tests first where code changes, R10).** (a) Verify first: each point below at the head of `main`; one that no longer holds is reported and left out. (b) Code: a leftover worktree that a person locked refuses the prepare also when it holds an `index.lock`; today `ShortLandingGitPrimitive.discard` answers `leftover_index_locked` and the landing walks around it. (c) Test: `UpstreamReleaseTest.differentTitlesAreNoDuplicates` draws two titles from one generator, and they are compared without case; the second title is made different from the first by construction. (d) Texts: `CiProvider` says a rate limit comes with its reset instant, which may be absent. ADR `runtime-worker/034` says a link at any place of the manifest is refused; the directory, the file and the lock file are checked. Model Work 08 § _The Epic Is Told_ says the row shows the effect of a lost record; that holds for a pause and a start, not for a revision or a change of settings. Phase Workflows 05 says that an empty `unplanned_changes` states none only where the footprint was measured, which `figures.realized_footprint` of the same envelope tells. `GrantAct.Refusal.ENROLMENT_NOT_IN_FORCE` and its row of `owed-outside.adoc` say that enrolling records an instant only for a project whose store has an identity record. Store Schemas 13 says that `store.json` is not covered by the digest sidecar and what follows for `enrolled_at`, which a release sets as well as an enrolment. `provider-git-primitive.adoc` says who can take an index lock late: a second run of the landing, and a person who runs git there. The owed row of the decoys says that the setup for `claude` sets `instructionFileFallback`, so that each launch has a directory of its own; without it the stage ends `not_run`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
7. **A worktree of a bare repository below a root stops no worker, and the named comparison finds every name (tests first, R10).** (a) Verify first: re-read `GitWithheldFiles` (`withheldFiles`, `checkouts`, `read`), `JGitOperations.worktreeList` and git-core's `JGitWorktreeOperations.worktreeList`, `WorktreeStatusReader.ignoredEntries`, Job Runtime 02 § Ignored secret files, ADR `provider-git/025`, and `DeliverableBuildScope.of` at the head of `main`. (b) A repository found below a root can be a linked worktree of a bare repository. The library opens the main worktree for its listing, a bare repository has none, and the whole listing fails, so three starts hold every role with a connection. Such a worktree is listed by its own ignore rules like every other checkout, and so are the other worktrees of its repository below the roots. The same holds for a project root of that form. A repository that is there and cannot be read still fails the listing. Whether the linked worktrees are read here or git-core leaves out the missing main entry is chosen at outline; a change of git-core is a pull request there and is not waited for. (c) The command the caller is told to run for the paths that differ from the base names `-z`: without it git quotes a name outside ASCII, the comparison misses the path, and a stray file could hold no deliverable although it is there. The three texts that name the command follow. (d) The comment that says git answers nothing for some layouts, the ADR and the guide say what the library does.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java:java-security
   - Persona: security-expert
8. **The task of a refused `zero_tool` start ends, and the guard and the pump keep what they promise (tests first, R10, R14).** (a) Verify first: re-read `WorkerSupervisor` (`startFailed`, `declineRefused`, `startOnDemand`), `WorkerProtocol`, `StartFailureGuard` (`closeHeld`, `startFailed`, `clear`), `WorkerActivityPump` (`offered`, `closePrevious`, `passOver`), Model Work 03 § Start-Failure Guard, Model Work 07 § Screener, ADRs `runtime-worker/025`, `/042` and `/044`, and the supervisor as `PLAN-CL-80` left it, at the head of `main`. (b) A `zero_tool` worker makes no call that could clear the guard, so its refused start is not counted. Since then nobody ends the task the start was for, and a screener's, a judge's or a `kit-labeller`'s task waits without an end. A start of such a role that the runtime refused with a report closes that one task `lost` with `role_unavailable`, through a function of `WorkerProtocol` called with no monitor held, and the state takes its conservative fallback. A start that was only put off (no model slot, an ineligible harness, the harness's update evidence) closes nothing. Nothing is counted and no other task of the role is touched. Model Work 03 and 07 say it, and `owed-outside.adoc` names what the assembly implements. (c) A close of a hold that failed is not made good while a probe of the role is under way, because it would close the probe's own task; a probe that fails makes it good, and one that connects forgets it. (d) A pass that runs after a worker's first offer and before that task's facts can be read passes over no line: the start-up lines go to the first task, as ADR 044, the guide and Model Work 04 say. (e) The Javadoc of the guard and the guide no longer say that the supervisor asks the guard only for roles with a connection.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A unit with a link that needs `strict` followed by one that needs `lenient` is refused at the transition no combination reaches; a transition only `strict` reaches is reported with the combinations that miss it; a key without a value, a value outside the domain and a key named twice are refused; a clause with two keys is parsed and printed back unchanged; a unit above the bound of combinations is refused by name; controls: a unit without the clause is verified as before, and the unit that uses every construct passes with its values; (2) A test accepts the key of a credential-shaped line of the first commit, adds a second commit with another secret on the same redacted line, and finds the item of the second commit still asked, its evidence naming that commit (a control: the code does this for this order); the order stands in the Javadoc, the guide and the owed row; Phase Workflows 09 names the redacted line for both keys and says what an `accept` covers, and ADR 013 agrees; (3) A test ends the state on a tree of kept leftovers alone in the phase's exit `hand_back` with the paths named and writes no row, and fails at the merge base; a control ends a tree with a real change as before; the catalogue, the guide and the owed row say where such a tree goes and that the mark of a remediation moves with its open tasks; (4) With a scope of 1, a running source, its prerequisite follow-up staged last and another launchable row before it, the pass admits the follow-up and not the other row, and _next plan_ starts the follow-up without a confirmation; with the follow-up running the other row waits for `scope`; controls: a running row that relies on no candidate still fills the scope, and a paused one as well; (5) A `machine-config.json` with `project_defaults.qualificaton` is refused by the codec, on a read and on a write, and by the reader of the levels, each naming the member; controls: a document with every member `$defs/settings` declares is read and written back unchanged, and an undeclared top-level member is still tolerated by the reader of the levels; (6) A leftover locked by a person that also holds an `index.lock` refuses the prepare as locked, with a test that fails at the merge base; the two titles of the duplicate test differ for every seed; each statement of (d) is found corrected, or reported as no longer false; (7) An ignored `.env` in a worktree of a bare repository below the root is listed, and so is one in a second worktree of it and one in a project root of that form; controls: a worktree of an ordinary repository is listed as before, and a repository whose index is damaged fails the listing. The three texts name `-z`; (8) A `zero_tool` start refused as not enrolled, as tampered and as not composable each closes its task as `role_unavailable` and counts nothing; controls: a start put off for a slot, for an ineligible harness and for the update evidence closes nothing, and a refused start of a role with a connection is counted as before. A close that failed at the third refusal closes no task while the probe runs and is made good when the probe fails. With facts that cannot be read at the first offer, the lines written before it lie under the first task once the facts are there.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: evaluating a guard's predicate, and the units of the product (`plan-marshall-mcp`). The open question `config-reachability` and issue #71 of plan-marshall-documentation are closed there once the specification has the rule; the landing message names that as owed.
- **Settled (Orchestrator, 2026-12-25):** several keys of one clause must all hold (~82 %); a key names one value, because no unit needs more and a list can be added later (~76 %); a value outside the domain is refused (~95 %).
- **Settled (Orchestrator, 2026-12-25), deliverables 2 and 3:** the key of a credential-shaped line gets no digest of the secret, because a digest of a weak secret can be guessed (~78 %); a tree of kept leftovers is handed back and not swept again, because the loop has no bound (~78 %). If the re-reading of 3 (a) shows that a bound exists, the run says so and only the texts change.
- **Settled (Orchestrator, 2026-12-26), deliverables 4 to 6:** a waiting source gives its place to the row it waits for and to no other (~86 %), because the wait would otherwise end in a hand-back after a week; the row a running plan waits for comes before the position order (~84 %); a misspelled member makes the file invalid, as the specification says, in place of a warning (~88 %); `store.json` gets a sentence and no digest, because the sidecar finds accidents and does not stop an edit by the same user (~80 %).
- **Settled (Orchestrator, 2026-12-26), deliverables 7 and 8:** a worktree of a bare repository is listed and not passed over, because a secret in it can reach the model provider like any other (~90 %); a refused `zero_tool` start ends its own task at once and holds nothing, because no later call could open a hold again (~82 %); the task ends as `role_unavailable`, the reason such a refusal had before (~85 %).
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `GuardSpec` carries keys only, and `WorkflowParser` refuses anything behind a key (`402609c59`).
  - verdict: corroborated | checked_at: 4abf79d0f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: GuardSpec; WorkflowParser:657; WorkflowParserRefusalTest:605; no cited line changed since eb6aad3ed
- OBSERVED: ADR `workflow-verify/006` calls the check a seam that waits for issue #71, and `WorkflowValidatorTest` lists it as one (`402609c59`).
  - verdict: corroborated | checked_at: 4abf79d0f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ADR workflow-verify/006, Decision 1; WorkflowValidatorTest:337-340; no cited line changed since eb6aad3ed
- OBSERVED: the clause stands in two unit files, `session-unit.pmwf` and `every-construct.pmwf`, and in three test classes (`402609c59`).
  - verdict: corroborated | checked_at: 4abf79d0f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: session-unit.pmwf:27; every-construct.pmwf:53; git grep of the clause; no cited line changed since eb6aad3ed
- HYPOTHESIS: the domain of every key that may be named (an enum or a boolean, `derived.` keys included) can be read by the verifier; confirm at the configuration's key vocabulary, and report the keys for which it cannot.
  - verdict: unverifiable | checked_at: 19bd9a945 | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: for the plan: the key vocabulary of the configuration
- OBSERVED: `SanityRun.GitInput` names no order of its commits, and `AddedLinesStep` gives the plain key to the first equal redacted line (`19bd9a945`).
  - verdict: corroborated | checked_at: 4abf79d0f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: SanityRun:237-241; AddedLinesStep:206-241; no cited line changed since eb6aad3ed
- OBSERVED: `RemediationCommit.call` answers an empty call for a tree of leftovers alone, and no text names the exit (`19bd9a945`).
  - verdict: corroborated | checked_at: 4abf79d0f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: RemediationCommit:146-153; workflow-execute.adoc:386-; no cited line changed since eb6aad3ed
- OBSERVED: `EpicAdmission.admit` counts every running row toward the scope and orders the candidates by position; the default of `parallelization_scope` is 1 (`8fe36a314`).
  - verdict: corroborated | checked_at: 4abf79d0f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EpicAdmission:167-190; CompiledDefaults:77; no cited line changed since eb6aad3ed
- OBSERVED: `MachineConfigurationCodec` copies `project_defaults` through unread, and `MachineQualification.settings` falls back to the compiled levels where the object has no `qualification` (`8fe36a314`).
  - verdict: corroborated | checked_at: 4abf79d0f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: MachineConfigurationCodec:123-126; MachineQualification:146-154; no cited line changed since eb6aad3ed
- OBSERVED: `ShortLandingGitPrimitive.discard` answers a held index lock before it looks at the lock of a person (`8fe36a314`).
  - verdict: corroborated | checked_at: 4abf79d0f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ShortLandingGitPrimitive:483, :830-831; no cited line changed since eb6aad3ed
- OBSERVED: `GitWithheldFiles` asks for the worktrees of every nested repository that has linked ones, and git-core's `worktreeList` opens the main worktree, which a bare repository lacks (`d662d87ad`).
  - verdict: corroborated | checked_at: 4abf79d0f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: GitWithheldFiles:93-96, :141-152; git-core JGitWorktreeOperations:794-821; no cited line changed since eb6aad3ed
- OBSERVED: `WorkerSupervisor.startFailed` reports a refused `zero_tool` start and calls no guard, and no text says who ends its task (`d662d87ad`).
  - verdict: corroborated | checked_at: 4abf79d0f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: WorkerSupervisor startFailed; Model Work 03:131; no row in owed-outside.adoc; no cited line changed since eb6aad3ed
- OBSERVED: `StartFailureGuard.closeHeld` closes whenever its mark stands, a probe under way included (`d662d87ad`).
  - verdict: corroborated | checked_at: 4abf79d0f | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: StartFailureGuard:284-298; no cited line changed since eb6aad3ed

## Expected Surface

- `pm-runtime/doc/adr/runtime-config/014-a-defect-of-the-ecosystems-is-answered-with-the-revision.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/ast/GuardSpec.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowParser.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/GrammarClause.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowPrinter.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/UnitGraph.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/VerificationRule.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/ast/AstNodeModelTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/WorkflowParserRefusalTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/WorkflowPrinterTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/unit/BuildingBlockCatalogueTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/WorkflowValidatorTest.java`
- `pm-workflow/src/test/resources/dsl/valid/session-unit.pmwf`
- `pm-workflow/src/test/resources/verify/passing/every-construct.pmwf`
- `pm-workflow/doc/adr/workflow-verify/004-rule-3-configuration-reachability.adoc`
- `pm-workflow/doc/adr/workflow-verify/006-rule-3-value-activation-gap.adoc`
- `pm-workflow/doc/developer/workflow-verify.adoc`
- `doc/specification/workflow-dsl/01-grammar.adoc`
- `doc/specification/workflow-dsl/04-ast-node-model.adoc`
- `doc/implementation-watch/workflow-dsl.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/sanity/SanityRun.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/sanity/AddedLinesStepTest.java`
- OBSERVED: `doc/specification/phase-workflows/09-sanity-check.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-finalize/013-a-sanity-step-reads-only-values.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-sanity.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/execute/RemediationCommit.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/execute/RemediationCommitTest.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-execute.adoc`
- OBSERVED: `doc/specification/state-catalogue/03-plan-phases-4-5-land.adoc`
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAdmission.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicAdmissionTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicNextWorkTest.java`
- OBSERVED: `doc/specification/model-work/08-epic-coordination.adoc`
- OBSERVED: `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-epic/018-the-ended-plan-reaction-takes-its-facts-as-values-and-a-follow-up-is-staged-or-stays-a-proposal.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-epic.adoc`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationCodecTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/EffectiveConfigKeys.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/EffectiveConfigKeysSchemaParityTest.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/model/MachineQualification.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/model/MachineQualificationTest.java`
- OBSERVED: `pm-workflow/doc/adr/workflow-model/006-the-machine-qualification-block-is-read-whole-and-other-members-are-tolerated.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-config.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-model.adoc`
- OBSERVED: `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/ShortLandingGitPrimitive.java`
- OBSERVED: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/ShortLandingGitPrimitiveRecoveryTest.java`
- OBSERVED: `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/UpstreamReleaseTest.java`
- OBSERVED: `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-worker/034-the-decoy-placement-writes-only-new-canary-files.adoc`
- OBSERVED: `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/GrantAct.java`
- OBSERVED: `doc/specification/store-schemas/13-leases-integrity-testing.adoc`
- OBSERVED: `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitWithheldFiles.java`
- OBSERVED: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitWithheldFilesTest.java`
- OBSERVED: `pm-providers/pm-provider-git/doc/adr/provider-git/025-the-withheld-files-come-from-a-walk-of-names.adoc`
- OBSERVED: `pm-providers/pm-provider-git/doc/developer/provider-git.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/DeliverableBuildScope.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerSupervisorStartFailureTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerProtocol.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/StartFailureGuard.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/StartFailureGuardTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerActivityPump.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerActivityPumpTest.java`
- OBSERVED: `pm-runtime/doc/adr/runtime-worker/025-a-launch-refused-before-its-spawn-counts-except-the-update-evidence.adoc`
- OBSERVED: `pm-runtime/doc/adr/runtime-worker/042-an-offer-waits-for-no-monitor-of-the-supervisor.adoc`
- OBSERVED: `pm-runtime/doc/developer/runtime-worker.adoc`
- OBSERVED: `doc/specification/model-work/03-supervision-and-recycling.adoc`
- OBSERVED: `doc/specification/model-work/07-untrusted-text-screening.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-CL-80
- Waits outside this epic: none.
- Order: deliverable 8 comes last. `PLAN-CL-114` changes `WorkerActivityPump` and `PLAN-CL-108` changes `WorkerSupervisor`; if one of them has not merged when deliverable 8 begins, the run looks at its pull request, and it merges `main` before it starts that deliverable.
- Overlaps: the worker's guide, `WorkerActivityPump` and its test with `PLAN-CL-114`; `WorkerSupervisor`, Model Work 08, Store Schemas 04 and `workflow-epic.adoc` with `PLAN-CL-108`; `AddedLinesStepTest`, Model Work 08, Store Schemas 13 and `workflow-epic.adoc` with `PLAN-CL-113` (`PLAN-CL-115` landed on 2026-12-27; `PLAN-CL-80` landed on 2026-12-26 and changed neither `WorkerSupervisor` nor `StartFailureGuard`); State Catalogue 03 and the owed register with other plans; `EpicNextWorkTest`, Model Work 08, Store Schemas 04 and `workflow-epic.adoc` with `PLAN-CL-108`; `MachineConfigurationCodec` and `EffectiveConfigKeysSchemaParityTest` with later plans of `pm-mcp-core-kit` (`PLAN-KIT-10` and `-12` landed). The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-110-the-configuration-a-guard-needs.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
