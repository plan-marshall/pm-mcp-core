# PLAN-CL-118: A role that stays shut, a repository that stops every worker, and an epic nobody can adopt

epic: pm-mcp-core-closure
workstream: WS-08-task-path-own-calls-change-map
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to eight deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R14 and R15: engine code and trust boundaries.)

Plan parameters:

- R06 developer documentation: `runtime-worker.adoc`, `runtime-start.adoc` and `runtime-job.adoc` of `pm-runtime/doc/developer/`, `workflow-epic.adoc`, `workflow-chat.adoc`, `workflow-decision.adoc` and `workflow-model.adoc` of `pm-workflow/doc/developer/`, and `core-catalogue.adoc` and `core-store.adoc` of `pm-core/doc/developer/`. ADRs: amend `runtime-worker/042`, `provider-git/025`, `workflow-epic/013`, `runtime-start/033`, `core-store/177`, `core-catalogue/007`; a new one only for a design decision the constraints below do not settle.
- R12 log message holder: `RuntimeLogMessages` and `WorkflowLogMessages`; no new record is expected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

Five things stay shut or stop: a role whose probe started and died is held until the daemon restarts, a bare repository on which someone runs `git sparse-checkout` stops every worker again, an epic whose creation stopped behind its mark can be neither adopted nor run while an ended one makes the start of the daemon fail, an operator whose harness offers no chat is not told why, and one entry without a key blocks every change of a catalogue file.

## Provenance

- `landings/PLAN-CL-110.md`, majors M3 and M4 and minors 5 to 7 (deliverables 1 and 2); `landings/PLAN-CL-116.md`, majors M1 and M2 and minor 1 (deliverable 3); `landings/PLAN-CL-108.md`, majors M1 and M3 and minors 5 to 8 (deliverable 4). Pull requests #1303, #1316, #1317, #1318. Every major was re-read by the orchestrator at `0a4367daf` on 2026-12-28.
- `landings/PLAN-CL-113.md`, majors M1 to M3 and minor 1 (deliverable 5); pull requests #1304 and #1314, re-read by the orchestrator at `c433e025b` on 2026-12-28.
- `PM-WATCH-DISP-81` (deliverable 1), whose owner PLAN-V2-126 landed without it.

## Deliverables

5 deliverables, one pull request, one commit per concern, in this order.

1. **A start that dies before its first call is counted, and a dead probe is over (tests first, R10).** (a) Verify first: re-read `StartFailureGuard`, `SupervisionPass` where it records `START_FAILURE`, `WorkerSupervisor.startOne`, `closeHeld` and `closeRefused`, Model Work 03 (_Start-Failure Guard_), ADRs `runtime-worker/025`, `042` and `044`, `PM-WATCH-DISP-81`. (b) The pass tells the guard once of every worker that ended before its first call, outside its own monitors; the third holds the role and closes its tasks, a failed probe restarts the backoff and leaves an owed close to be made good; a `zero_tool` worker and an exit after the first call count nothing; a guard rebuilt from the registry counts no failure twice. The watch is closed and its row deleted. (c) A `queueTaskId` that is no task id is refused where the start is asked for, so one bad id cannot fail the later starts of other roles. (d) The close of a refused `zero_tool` start asks whether it is still owed, as `closeUnavailable` does, so it never closes a task a worker was started for meanwhile; the contract and the owed row say when such a task leaves the queue. (e) Texts: the guide ("never holds the guard forever", the gap owed to PLAN-V2-126), the Javadoc of `WorkerSupervisor` and the guard, ADR 042, Model Work 03.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A bare repository is recognised wherever git keeps the mark (SECURITY, tests first, R10).** (a) Verify first: re-read `GitWithheldFiles.worktrees`, `worktreesOfBare` and `registered`, ADR `provider-git/025`, Job Runtime 02 (_Worker Read Set_). `git sparse-checkout set` in a worktree of a bare repository moves `core.bare` into `config.worktree` of the common directory and sets `extensions.worktreeConfig` (seen with git 2.53.0 on 2026-12-28). (b) The listing reads the mark there too and lists the worktrees; a file that cannot be read stays a failure and never an empty list. A test builds the layout as git writes it, with the main directory named `.git` and named otherwise. (c) `WORKTREE_LOCKED` is asked again behind the first removal in `ShortLandingGitPrimitive.discard`, so a worktree locked in that moment is not restored. (d) The Javadoc of `registered` says that a directory whose `.git` is gone can still hold a secret and why it is not listed; ADR 025 names the ordinary command that makes the form.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The end and the creation of an epic can be repeated (tests first, R10).** (a) Verify first: re-read `EpicArchiveLedger.settleTerminal`, `EndedWork.endedEpics`, `EpicIdentityActs.writeAtCreation`, `EpicIdentityStore.write`, State Catalogue 09 (`start-epic.adopt`), `EpicDeletion`, `PlanDeletion`, `ArchiveDeletion.deleteChildren`, `CleanupCheck`, Timeouts 03. (b) `settleTerminal` behind the tombstone of the machine store answers empty and reports nothing; a store that lacks its status without a tombstone stays an error, and the Javadoc names it. (c) `start-epic.adopt` and the re-check of `start.create-scope` ask whether `epics/<epic_id>/` holds a `status.json` and not whether it is there; an epic with its mark alone is adopted and keeps the mark; the State Catalogue, the Javadoc of `EpicIdentityActs`, ADR 013 and the owed row say so. (d) A deletion that failed or stopped between the first child and the tombstone is due again at the next job, for an epic and for a plan, and its end report is kept until the tombstone stands. (e) The guide names every call that takes the budget of the re-offers and that the ledger step of a creation runs under the project's workspace lock, must be short and must check whether the header stands.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **An offer that is refused says why, and the register names every caller (tests first, R10).** (a) Verify first: re-read `ChatRouting.Route.Disabled`, `ChatOpenPrimitive`, `StartChat`, `DecisionScopes.ChatOffer`, `SelfCheckResult.refusal`, `ProfileWorkerEligibility.evaluate`, Job Runtime 02 (_Worker Egress_), the rows of `owed-outside.adoc` on the chat's wiring and on `accept_unenforced_egress`. (b) The offers of a chat carry the detail beside the closed reason, so the client can name the harness. (c) `owed-outside.adoc`: the worker's own refusal `SelfCheckResult.refusal(needs, supplier)` is asked at every worker start, because the eligibility gate admits every shipped profile before it looks at egress; and to `pm-mcp-clients`: `headless.resource_tools` is empty for `claude`, `codex` and `antigravity`, which switches the chat off there as soon as it is wired, so whether those harnesses have such tools is measured first, and the text of `role_unqualified` names the other remedy. (d) Texts: `EpicQueueRow`, `core-store.adoc` and Traceability (`transferred` is set by no act here), ADR 177 (the cause of an open record that was laid aside; the transcript of a start chat is not reached through `movedWithEntry`), `workflow-model.adoc` (the causes of `role_unqualified`), the Javadoc of `ConfigFileKindPinTest`, `UnenforcedEgressAcceptance` and ADR `core-config/019` (who asks at a start), and `doc/plans/chat.adoc` (two tasks are built, and a moved record is history).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **A catalogue file can be changed whatever stands in it, and every reader settles it (SECURITY, tests first, R10, R14, R15).** (a) Verify first: re-read `CatalogueChange` (`base`, `newFindings`, `Refusal`, `Refused`), `CatalogueLoader.applyRecord`, `StagedPair.write` and `settle`, `MachineConfigurationCodec.providers`, `MachineConfigurationStore`, `LockKey`, Store Schemas 12 (_Catalogue Level Files_) and 13 (lock order), ADR `core-catalogue/007`, and in plan-marshall-documentation Runtime Model 01 and 02 (the catalogue routes). (b) A finding that was there before and stands on another entry refuses no change, also when that entry has no key; a finding is on the file as a whole when it points at no entry. The index of an entry can move with the change, so it is not what tells two findings apart. (c) An unset, and a set of `enabled` alone, on a key that no level holds is refused with a value of its own, `target_not_found` of the Runtime Model; a refused conflict carries the current revision as a value and not only in its text. (d) `MachineConfigurationCodec` loads the provider catalogue with the lock manager of its store, so a stopped or running write is settled before it is read and never reported as tampered; the locks are taken in the order of Store Schemas 13, also on the paths that write the machine configuration. (e) A path of a level file or a sidecar that holds something other than a regular file is refused before anything is staged, and a staged pair whose target is such a path fails no later load for good. (f) A set on an entry the loader refused names the members it dropped in its answer. (g) Tests: an entry without a key beside a valid one; a stop that leaves the marker of "no sidecar" behind a replaced file. (h) Texts: Domain Extensions 07 § The Published View (revision per level, records switched off, the value below), the link of `core-catalogue.adoc` to the bodies of the catalogue acts, the row of `owed-outside.adoc` (the new refusal; which readers still pass no lock manager; that `FILE_REFUSED` and `rewritesRefusedFile` have no place in the Runtime Model yet), `PM-WATCH-STORE-66`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-security, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: security-expert

**Done when:** (1) three workers of one role that end before their first call, seen by the pass alone, hold the role and close its queued tasks `role_unavailable`; a probe that dies so is followed by another one after the backoff; an owed close is made good after it; the controls count nothing; (2) the worktrees of a bare repository are listed after `git sparse-checkout set`, and an unreadable `config.worktree` fails the listing; (3) `settleTerminal` behind a tombstone answers empty; an epic with ledger and mark and no status is adoptable by the predicate this repository holds, or, where none is here, the State Catalogue and the owed row say it and the landing names that; a deletion that fails at a child is made good by the next job for a plan and an epic; (4) each offer of a disabled chat carries the detail, and the register has both rows; (5) a file with an entry without a key and a valid one takes a set of the valid record and of a new one, while a change that itself yields an entry the loader refuses is still refused; an unset and an `enabled` on an unknown key are refused as not found and an unset of a member a known record does not set as invalid; a refused conflict names the revision; a machine configuration read after a stop between the file and its sidecar finds the provider and writes no `security` record, and no path takes `catalogues` under `machine-config`; a directory in the place of a level file refuses the change with nothing staged, and the next load works.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-28):** the pass reports a start failure to the guard, because only the pass sees it and the watch says so (~92 %). `core.bare` is read as git reads it, `config.worktree` of the common directory included, and the listing is not made to pass over a failure, because a listing that fails must hold the start (~90 %). The repeat of an end behind a tombstone settles nothing and says so with an empty answer (~88 %). An epic whose machine directory holds no `status.json` is adoptable, and its mark is kept: that keeps the order ledger, mark, status and needs no second lock (~80 %). A deletion that failed is due again until its tombstone stands (~88 %; Timeouts 03 says so). The rule that a harness without resource tools offers no chat stays; whether the three shipped harnesses have such tools is measured by `pm-mcp-clients` (~85 %). The catalogue act tells an unknown record from a wrong member, because the Runtime Model and the clients already answer it `404 target_not_found` (~92 %). The reader of the machine configuration gets the lock manager here, because no caller outside can hand it one; the lock order puts `catalogues` before `machine-config`, so it is taken first and never under the other (~85 %).
- **Usage limit (Orchestrator, 2026-12-28, after #1328):** Model Work 03 has the new section _Usage-Limit Hold_ (`PM-WATCH-DISP-91`): a start that ended at the usage limit of its harness's account counts nothing in the guard. This plan does not build the hold; it belongs to the package `doc/plans/worktree-build-and-wait-gaps.adoc` and needs a member of the harness profile. Until then deliverable 1 counts such an exit like every other one before the first call. It leaves that section and the references to it as they stand, and the guide and the Javadoc of the guard name the gap with the package that closes it.
- **Operator decisions owed (R07):** none.
- Out of scope: the routes and the wiring (`owed-outside.adoc`); the profiles themselves (`pm-mcp-clients`); the race of a chat opened during the creation (owed to the caller); the other minors in the closing register.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards).
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `StartFailureGuard.startFailed` has one production caller, the refused launch; the supervision pass records `START_FAILURE` and does not tell the guard.
  - verdict: corroborated | checked_at: 271e64539 | by: pm-mcp-core-closure/next | rescoped: n/a | evidence: WorkerSupervisor.java:661; SupervisionPass.java:403; PM-WATCH-DISP-81
- OBSERVED: A holding guard with a probe under way answers `true` until `firstCall`, `startFailed`, `probeDeclined` or `clear`.
  - verdict: corroborated | checked_at: 271e64539 | by: pm-mcp-core-closure/next | rescoped: n/a | evidence: StartFailureGuard.holds
- OBSERVED: `git sparse-checkout set` in a worktree of a bare repository moves `core.bare` from `config` to `config.worktree`.
  - verdict: corroborated | checked_at: 271e64539 | by: pm-mcp-core-closure/next | rescoped: n/a | evidence: scratch repository, git 2.53.0, 2026-12-28
- OBSERVED: `settleTerminal` throws `IllegalStateException` for an epic without a status document, and the owed row says that the repeat behind a tombstone is refused `unknown_scope`.
  - verdict: corroborated | checked_at: 271e64539 | by: pm-mcp-core-closure/next | rescoped: n/a | evidence: EpicArchiveLedger.java:332; owed-outside.adoc:2233
- OBSERVED: The mark is written before `status.json`, its store creates the directory of the epic, and the adoption asks that the directory is absent.
  - verdict: corroborated | checked_at: 271e64539 | by: pm-mcp-core-closure/next | rescoped: n/a | evidence: EpicIdentityActs.writeAtCreation; EpicIdentityStore.ensureDirectory; state-catalogue/09:475
- OBSERVED: The cleanup passes over a store without a readable status, and a deletion removes the status before the tombstone is written.
  - verdict: corroborated | checked_at: 271e64539 | by: pm-mcp-core-closure/next | rescoped: n/a | evidence: CleanupCheck.addArchivedEpics, addArchivedPlans; EpicDeletion; ArchiveDeletion.deleteChildren
- OBSERVED: Three of the four shipped profiles declare no resource tools.
  - verdict: corroborated | checked_at: 271e64539 | by: pm-mcp-core-closure/next | rescoped: n/a | evidence: pm-mcp-clients origin/main pm-api/src/main/resources/profiles/{claude,codex,antigravity}.json
- OBSERVED: `newFindings` counts every finding without a key at the level as one on the file as a whole, and the loader gives an entry without its key member such a finding.
  - verdict: corroborated | checked_at: 271e64539 | by: pm-mcp-core-closure/next | rescoped: n/a | evidence: CatalogueChange.newFindings; CatalogueLoader.applyRecord
- OBSERVED: `Refusal` has three values, none for a record no level holds, and `Refused` holds the current revision in its text alone.
  - verdict: corroborated | checked_at: 271e64539 | by: pm-mcp-core-closure/next | rescoped: n/a | evidence: CatalogueChange.java:84-94, base, conflict; Runtime Model 01:262
- OBSERVED: `MachineConfigurationCodec` calls `ProviderCatalogue.load` with no lock manager, although its store has one.
  - verdict: corroborated | checked_at: 271e64539 | by: pm-mcp-core-closure/next | rescoped: n/a | evidence: MachineConfigurationCodec.java:1232; MachineConfigurationStore.java:60
- OBSERVED: A settling whose target is a directory throws at the move, on every later locked load again.
  - verdict: corroborated | checked_at: 271e64539 | by: pm-mcp-core-closure/next | rescoped: n/a | evidence: StagedPair.settle; CatalogueLoader.load
- HYPOTHESIS: the git library in use does not read `core.bare` from `config.worktree`; the failing test shows it.
- HYPOTHESIS: this repository holds a predicate for the adoption of an epic; if none is here, the rule is the State Catalogue's and the assembly's.

## Expected Surface

- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/StartFailureGuard.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/StartFailureGuardTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/SupervisionPass.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/SupervisionPassTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerSupervisor.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerProtocol.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerStartRequest.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitWithheldFiles.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitWithheldFilesTest.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/ShortLandingGitPrimitive.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicArchiveLedger.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicArchiveLedgerTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicIdentityActs.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/EpicDeletion.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/EpicDeletionTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/PlanDeletion.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/PlanDeletionTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/ArchiveDeletion.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/ArchiveDeletionTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/CleanupCheck.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/CleanupCheckTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/ChatOpenPrimitive.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/chat/StartChat.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/chat/StartChatTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/DecisionScopes.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/DecisionScopesTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/EpicQueueRow.java`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `pm-runtime/doc/developer/runtime-start.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-workflow/doc/developer/workflow-chat.adoc`
- `pm-workflow/doc/developer/workflow-decision.adoc`
- `pm-workflow/doc/developer/workflow-model.adoc`
- `pm-workflow/doc/developer/workflow-plan.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-runtime/doc/adr/runtime-worker/042-an-offer-waits-for-no-monitor-of-the-supervisor.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git/025-the-withheld-files-come-from-a-walk-of-names.adoc`
- `pm-workflow/doc/adr/workflow-epic/013-the-epic-mark-is-kept-on-its-machine-record.adoc`
- `pm-runtime/doc/adr/runtime-start/033-a-deletion-is-journaled-item-by-item.adoc`
- `pm-core/doc/adr/core-store/177-the-chat-record-of-an-entry-is-laid-aside-in-the-scope-it-created.adoc`
- `pm-core/doc/adr/core-config/019-unenforced-egress-is-accepted-by-a-standing-consent-read-at-every-start.adoc`
- `doc/specification/model-work/03-supervision-and-recycling.adoc`
- `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- `doc/implementation-watch/model-work.adoc`
- `doc/plans/chat.adoc`
- `doc/plans/owed-outside.adoc`
- `pm-core/src/main/java/de/planmarshall/core/catalogue/CatalogueChange.java`
- `pm-core/src/test/java/de/planmarshall/core/catalogue/CatalogueChangeTest.java`
- `pm-core/src/main/java/de/planmarshall/core/catalogue/CatalogueLoader.java`
- `pm-core/src/main/java/de/planmarshall/core/store/StagedPair.java`
- `pm-core/src/test/java/de/planmarshall/core/store/StagedPairTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationCodec.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationCodecTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/config/MachineConfigurationStore.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/MachineConfigurationStoreTest.java`
- `pm-core/doc/developer/core-catalogue.adoc`
- `pm-core/doc/adr/core-catalogue/007-a-level-file-is-written-by-one-act-as-a-staged-pair.adoc`
- `doc/specification/domain-extensions/07-catalogues.adoc`
- `doc/specification/store-schemas/12-machine-stores.adoc`
- `doc/implementation-watch/store-schemas.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: `workflow-epic.adoc`, State Catalogue 09 and the owed register with PLAN-CL-117 (different sections); the owed register with every plan. The gate decides at the emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-118-a-role-that-stays-shut-and-an-epic-nobody-can-adopt.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
