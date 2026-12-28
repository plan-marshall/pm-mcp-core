# PLAN-CL-113: The code follows the corpus review of 2026-12-26

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
runner: land-spec
package: none (leftovers)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It is a shared leftover plan and full with eight deliverables; the next leftover opens a new one.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: deliverable 2 changes `finding-record.schema.json`, its version replaced in place with its pin and an ADR; R14 and R15: engine code.)

Plan parameters:

- R06 developer documentation: `workflow-epic.adoc`, `workflow-classification.adoc`, `workflow-finalize.adoc` and `workflow-land.adoc` of `pm-workflow/doc/developer/`, `core-findings.adoc`, `core-catalogue.adoc` and `core-store.adoc` of `pm-core/doc/developer/`. One ADR for the one review source (deliverable 2) and one for the writer of a catalogue level file (deliverable 6).
- R12 log message holder: none expected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The operator's review of the whole corpus (#1267) decided five points that the code does not follow yet. Three of them are this repository's and belong to no other plan: the proposal that opens an epic's review, the one source of a review comment, and the signals of the planning lane. Two sentences of the review are wrong against the code and are put right.

The later leftovers stand beside them: a refused short landing without an end of its own (4), what a client needs from a catalogue and cannot read (5), a catalogue level file nobody can write (6), the tests that close a package, with three tests that fail by chance (7), and the figures on fixes that are wrong or silently absent (8).

## Provenance

- Pull request #1267 (`57cfe75f0`), _Code that follows_; compared with the code by the orchestrator on 2026-12-26 (`landings/PLAN-CL-60.md`, Follow-Ups).
- Added on 2026-12-26 from the inbox, each point re-read at `9d2fbb661`: `doc-review-2026-12-25-001` (deliverables 3 (e), 4 and 7), `clients-input-2026-12-26-001` (deliverables 1 (f) and 5; the missing writer of deliverable 6 was found while checking it) and `pm-mcp-core-kit-003` (deliverable 7).
- Added on 2026-12-26 from the landing of PLAN-CL-85 (`landings/PLAN-CL-85.md`, M1 to M4 and minors 1, 4, 8 and 9; read at `6bb81fd8a`): deliverable 8, and point (f) of deliverable 7.

## Deliverables

Eight deliverables, one pull request, one commit per deliverable, in this order. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The review of an epic takes the planning role's proposals (tests first, R10, R14, R15).** (a) Verify first: re-read `ReviewDraft` (`withProposal`, `acceptRemaining`), `ReviewDraftStore`, `ReviewCommit`, `DecompositionSubmits` (the form of a submit here), `EpicCoreReader`, State Catalogue 17 (`review.open`, `review.propose`, `review.item`) and Model Work 08 § The Review at the head of `main`. (b) A function of `workflow.epic` tells whether an `open` item of the register has no proposal in the review's draft, which is the guard of `review.open`. (c) A second one takes the submit of the role `decompose`: per item one of `keep`, `drop`, `promote`, `move_to_watches` with its rationale; an unknown item, an item that is not open, a second proposal for one item and a disposition the register does not allow refuse the submit by name. It writes the draft in one transaction and never a disposition: that stays the operator's. (d) `infeasible` and `lost` leave the items without a proposal, and the review goes on with the reason shown. (e) The guide says so; the job, its unit text and prompt are a row of `owed-outside.adoc`. (f) `ReviewDraft.acceptRemaining` accepts the `keep` and `drop` proposals and leaves an item proposed as `promote` or `move_to_watches` undecided; its answer names the items left open. Today one such item refuses the act for all. The list the operator confirmed still names every undecided item that has a proposal, and a proposal that changed since still refuses the whole act. Where every item stays open, nothing is written and the answer names them all. ADR `workflow-epic/011` and the guide `core-store.adoc` follow State Catalogue 17 (`review.item`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A review comment has one source, `review` (tests first, R10, R13).** (a) Verify first: re-read `FindingSourceKind`, `FindingSourceKey`, `Finding`, `FindingCodec`, `BarrierPredicates`, `finding-record.schema.json` with its pin, the exemption in `ProviderNeutralityArchTest`, the waiver keys, and Store Schemas 03 and Phase Workflows 06 and 09 at the head of `main`, and look in plan-marshall-mcp and pm-mcp-clients for the old names. (b) `GITHUB_PR` and `GITLAB_MR` go and `REVIEW` (`review`) takes their place; `provider` is required for it and names the provider, as for `analysis`. The findings of all three forges are then judged by the same barrier. (c) The waiver key is `findings:review`. The old names are not read any more (pre-1.0, no shim). (d) The exemption of the neutrality guard is deleted. (e) The schema with its pin (`Pin.changed`, the new ADR names the digest and takes the place of `core-findings/010` there), the ADR and the two guides follow.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The planning lane is routed by two signals, and three sentences are put right (tests first, R10).** (a) Verify first: re-read `LaneRouter`, `LaneRoute`, `LaneRouterTest`, Phase Workflows 01 § Initial Planning-Lane Router and 02, ADR `workflow-plan/037`, `EffectiveConfigurationResolver.addTeamLevels` and `EpicReconciliation.reconciled` at the head of `main`. (b) `S1` goes from the router, the route and its audit record; `S4` and `S5` stay. No plan changes its lane, because `S1` fired only where `S5` fired. (c) Store Schemas 07 names the chain of a team key as the code and ADR `core-config/013` have it: team file, derived value, machine value, compiled default. (d) Model Work 08 § Next Work and State Catalogue 06 say that a pass counts as reconciled for whatever it wrote, a lifted hold and a told end included. (e) Store Schemas 13 (_Lock Manager_) says that every acquisition goes through the one lock manager. Three leaf locks of its own list do not: the chat record's, the chat transcript's and the git metadata baseline's are taken by their stores (`ChatRecordStore`, `ChatTranscriptStore`, `GitMetadataBaselineStore`; ADRs `core-store/112` and `/126`). The sentence names the three with the reason, that nothing is acquired under them and the order therefore needs no check there; confirm that first at the actions run under each lock. Where one takes another lock, the run says so and puts it to the operator. (f) Search the sources for every other lock a store takes on its own; one that the list does not name is reported.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **A refused short landing has an end of its own (tests first, R10, R14).** (a) Verify first: re-read `ShortLandingWait` (`Exit`, `WaitInput`, `settle`, `holdOf`), `ShortLandingStates.ended`, `ShortLanding` (`Refused`, `PULL_REQUEST_HEAD_MISMATCH`), State Catalogue 18 (`git-land-<kind>.commit`, `.await-merge`, `.refused`) and ADR `workflow-land/003` at the head of `main`. (b) The closed exits get `REFUSED`, so a landing that was refused leaves the in-flight view under its own name and never as `FAILED`, which means the hold. (c) During the wait, a merge the provider refuses because the pull request has another head ends the landing as refused with the cause `pull_request_head_mismatch` and without a hold. Today the wait knows only that the merge was refused, and answers the hold with `refused_merge`. The observation still decides first: a pull request observed merged is landed. (d) Every other refused merge and every refused push hold as before. The guide, the ADR and the rows of `owed-outside.adoc` on the callers and the wait loop say what a caller hands in and which end it records. (e) Since PLAN-CL-13 a landing is also refused `lifecycle_closed`; State Catalogue 18 and the table of the guide name it among the closed causes. A refused landing that stayed in the in-flight view would now also hold up the release of the project, which waits for that view.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The effective catalogue tells what an operator's client shows (tests first, R10).** (a) Verify first: re-read `CatalogueLoader` (`validLevelShape`, `applyRecord`, `digest`), `Catalogue`, `EffectiveRecord`, the readers of `Catalogue.records` (`ReviewBotCatalogue`, `ServerTemplateCatalogue`, `ProviderCatalogue`), Domain Extensions 07 § The Published View, Store Schemas 12 § Catalogue Level Files and Runtime Model § _The Bodies of the Configuration Check and the Catalogue Acts_ of plan-marshall-documentation at the head of `main`. (b) The answer carries the `revision` of each level's file it read; a level without a file, and one whose file was refused, say so and give no number. (c) A record switched off with `enabled: false` is handed out apart from the records in force, with its members and their levels. No reader that asks for the records in force sees it. (d) A member set above another level carries the value of the level below it; a catalogue with the merge mode `replace` says the same about the record it replaced. (e) The digest of a catalogue stays the one of today, so no `config_hash` changes.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **A catalogue level file has its writer (tests first, R10, R13).** (a) Verify first: re-read Domain Extensions 07 (§ Operator Acts, § Owner Classes per Member), Store Schemas 12 (_Operator files and their revision_, § Catalogue Level Files), 13 (`locks/catalogues.lock`, the journal), the Runtime Model section of deliverable 5, `EnrolmentSidecar` and `EnrolmentSidecars`, `LockKey.catalogues`, and how another operator file is written with its revision (for example `KitRegistryStore`). Search plan-marshall-mcp as well: on 2026-12-26 no code there or here wrote a level file. (b) A framework-free act in `core.catalogue` sets members of one record and unsets them, at the machine or the project level; switching a record on or off is the member `enabled`. (c) The change names the revision it is based on. An older one is refused `conflict`, and so is one against a file that appeared or went away since. (d) The whole change is checked by the loader's own rules before anything is written, so nothing is stored that the next read would refuse. A member that is settable by the team, a level the catalogue does not have and a retired key are refused by name. (e) A member that decides what runs on the host or where data goes is written only when the change names it as confirmed; without that the change is refused and names the member. Such a file is written with its HMAC sidecar. (f) The file and its sidecar are written in one transaction under `locks/catalogues.lock`, with the revision raised by one; a stop between the two leaves the old or the new state and never a file that reads as tampered. A file that reads as tampered is written again only by an act that names it. (g) The audit record is handed to the port the loader uses. The row of `owed-outside.adoc` names the routes, the confirmation the operator sees and the channel and device of the audit record as the daemon's part; the guide and an ADR state the act.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java:java-security
   - Persona: security-expert
7. **The missing tests of the sanity items' keys, and four tests that fail by chance (R10).** (a) Verify first: re-read the package file `doc/plans/finalize-pipeline-and-merge.adoc`, `AddedLinesStepTest`, Phase Workflows 09 § `added-lines` and § Storage, `BuildLogBoundsTest` (`colouredLogOf`) and `OffTrackDetectorTest` (`editChurn`) at the head of `main`. (b) Three tests: the key of a model instruction stays when a commit above shifts its line; the key of a hidden character changes when the redacted line changes; the key of a model instruction changes when the redacted line changes. Where one shows a defect in `AddedLinesStep`, the defect is corrected here. (c) With them the package `finalize-pipeline-and-merge` is done: the index says so and its file goes, as for every package that is done; the seventeen ADRs that link to it and `Traceability.adoc` link to the index instead, and nothing else in them changes. (d) `colouredLogOf` cuts its log at a fixed length, and a cut directly behind the carriage return of a line leaves an empty last line, so the excerpt counts 49 lines (seed `-2926314963060185132`). The log ends at a complete line, and its length still reaches the cap. (e) In `editChurn` the second file name can be equal to the first (seed `8947026320465393895`); it is made different by construction. (f) `ArchiveFetcherTest.bodyTimedOutLeavesNothingBehind` failed once on Java 27: a transfer that ran into its bound was answered `UNREACHABLE` instead of `TIMED_OUT`. The request carries the same bound as the fetcher's own watchdog, and `ArchiveFetcher.copyAndHash` knows a timeout only by that watchdog or by its own clock. An `IOException` of the transfer whose cause chain holds an `HttpTimeoutException` counts as `TIMED_OUT`; any other one stays as it is. The case is tested without waiting for a clock. (g) `GitMetadataJobTest.worktreeJobAdvancesTheBaseline` starts a second job and compares the digest while the script of that job still writes `gitdir` and `commondir`; it failed in three full builds of other runs. It awaits the end of the second job first, as the push test beside it does.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester
8. **The figures of a fix are measured right or said to be unknown (tests first, R10).** (a) Verify first: re-read `FixBalance` (`derive`, `beforeFix`, `Measure`), `PlanFixBalance.read`, `FixCommits.of`, `FixAttribution.attribute`, Store Schemas 03 § Fix Attribution and § Fix Size, and ADRs `core-store/162`, `core-findings/012` and `/013` at the head of `main`. (b) `size_before_fix` is measured from the merge base of the base and the parent of the first fix commit, not from that of the landed head. Lines a later merge of the base brought in are then never the plan's. (c) The first fix commit is the earliest row of the first round whose commit the head holds, so a round with two commits puts none of its lines into the size before it. Where the head holds no commit of the first round, the size stays `unknown`. (d) A base that holds the head means "changed nothing" only for a plan whose commits are all its own. For a plan of the lane `adopt` or `land` both sizes are `unknown` then. (e) A finding is compared with every `commit` row of the origin `remediation_fix`, the latest first, not with the latest row of each round. A commit a rebase replaced is no ancestor of the finding's head and drops out as today. The rounds of the balance stay one row each. (f) A finding with a path and a line and no `raised_at_head` answers `Unread` and names the missing head. One without a path or a line stays `NotIntroduced`. (g) Store Schemas 03, the three ADRs and the guide say the same. The rows of `owed-outside.adoc` say further: every located finding gets its head; `binary_files` counts as a missing fact when a size is `unknown`; `commit-fix` attaches its commit also when it ends `stepped_out` with the commit made; which function charges a `fix` that runs in the caller; and a remediation commit without class and round is an ordinary change, so both are stored with the envelope id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) An open item without a proposal is found, and none once every open item has one; a submit writes the proposals and no disposition; each refusal names its item and writes nothing; control: a review without proposals can still be finished by the operator. With one `keep`, one `drop`, one `promote` and one `move_to_watches` proposal, `acceptRemaining` decides the first two and names the other two as left open; a list that leaves one of the four out is refused, and so is a changed proposal. (2) A finding of source `review` with a provider is written and read back, one without a provider is refused, and the old names are refused by the schema and by the codec; the barrier holds for an open review finding of each of the three forges; a waiver of `findings:review` lifts it; the neutrality guard is green without an exemption; control: a finding of source `analysis` is judged as before. (3) Over all combinations of source, compatibility and concreteness the lane is the one of today, and the audit record holds `S4` and `S5` alone; a test resolves a team key with a derived and a machine value and gets the derived one, as the specification then says (a control: the code does it today); Store Schemas 13 names the three leaf locks. (4) A refused landing leaves the in-flight view with the exit `REFUSED`; a merge refused for another head ends as refused with `pull_request_head_mismatch` and offers no act; controls: any other refused merge and a refused push hold as before, and an observed merge is landed whatever the command said. (5) A catalogue with a machine and a project file gives both revisions; a level without a file and one with a refused file give none; a record switched off is handed out apart, with its members, and no reader of the records in force sees it; an overridden member names the value below; control: the digest of each fixture catalogue is the one before the change. (6) A set and an unset change the file and raise its revision by one, and the loader reads the result without a finding; an older revision is refused `conflict` and writes nothing; a record the loader would refuse is not written; an unconfirmed host-deciding member is refused by name, and a confirmed one is written with a sidecar that verifies; a stop injected between the file and its sidecar leaves no file that reads as tampered; control: the file of the other level is unchanged. (7) The three new tests are green and each fails with the behaviour it names switched off; `BuildLogBoundsTest` and `OffTrackDetectorTest` are green with the two seeds, which fail at the merge base; the index has the package `finalize-pipeline-and-merge` as `done` and no link leads to its file; a transfer that ends in an `IOException` caused by an `HttpTimeoutException` before the bound is `TIMED_OUT`, and one with another cause stays `UNREACHABLE` (control). (8) With the base merged into the branch after the first fix, `size_before_fix` counts the lines of the plan alone; a first round with two commits puts neither into it; an `adopt` and a `land` plan whose base holds the head have two `unknown` sizes, and a plan of another lane without a commit has `+0 -0` as today (control); a finding on a line that only the earlier commit of a round wrote is attributed to that round, and so is one raised at a head before the rebase; a located finding without a head is `Unread` and is filed with `introduced_by: null`; control: every case of `FixBalanceTest` and `FixAttributionTest` that names none of these stays as it is.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (operator, 2026-12-26, #1267):** the review starts with the proposals; a review comment is a finding of the source `review` with its provider; the lane follows `S4` and `S5`.
- **Settled (Orchestrator, 2026-12-26):** the chain of a team key is corrected in the document, not in the code (~85 %): the sentence changed without being named among the decisions of #1267, and the ADR keeps the old order.
- **Settled (Orchestrator, 2026-12-26), from the inbox:** the text on the lock manager is corrected and not the three stores (~85 %), because Store Schemas 13 lists the three as leaf locks already, two ADRs decide it, and the baseline's bounded wait is a rule of its own. A merge refused for another head is a refusal and no hold (~88 %), as State Catalogue 18 says. The writer of a catalogue level file belongs to this repository (~82 %): it needs no framework, and the routes stay the daemon's. A record that is switched off is handed out apart from the records in force (~84 %), so that no reader takes it for one.
- **Settled (operator, 2026-12-26, the answers to the clients):** `accept_remaining` leaves `promote` and `move_to_watches` open and names them (R-1); the answer on a catalogue carries `revision`, the records that are off and `overrides` (K-1).
- **Settled (Orchestrator, 2026-12-26), from the landing of PLAN-CL-85:** the two lanes answer `unknown` rather than every plan whose base holds its head (~78 %), because a plan of another lane without a commit really changed nothing; a finding is compared with every fix row (~88 %), which takes back what ADR `core-store/162` accepted; a finding without a head is reported and not refused (~85 %).
- Out of scope: the `refused` state of a registered skill (epic `pm-mcp-core-kit`), the link relations of the clients (pm-mcp-clients), the unit text and the prompt of `review.propose` and every route of the catalogue acts (plan-marshall-mcp), `web-devices.schema.json` (PLAN-CL-108, deliverable 6).
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `ReviewDraft.withProposal` has no caller in production code (`d2a50ae3a`, `ReviewDraft.java:156`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ReviewDraft withProposal, no caller in src/main
- OBSERVED: `FindingSourceKind` has `github_pr` and `gitlab_mr` and no value for a third forge (`d2a50ae3a`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: FindingSourceKind, both values, no third forge
- OBSERVED: `S1` fires only when the request is not concrete, which is when `S5` fires (`d2a50ae3a`, `LaneRouter.java:156-162`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: LaneRouter:158, :162
- OBSERVED: `addTeamLevels` puts the derived value before the machine value, and Store Schemas 07 says the opposite since `57cfe75f0` (`EffectiveConfigurationResolver.java:278-292`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EffectiveConfigurationResolver addTeamLevels; Store Schemas 07
- OBSERVED: `ShortLandingWait.Exit` has `LANDED`, `FAILED`, `LEFT` and `GIVEN_UP`, `ShortLandingStates.ended` takes no other, and `WaitInput` knows a refused merge only as a boolean (`9d2fbb661`, `ShortLandingWait.java:61-91`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ShortLandingWait Exit, WaitInput
- OBSERVED: `ReviewDraft.fromProposal` throws for `promote` and `move_to_watches`, so one such item refuses `acceptRemaining` for all (`9d2fbb661`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: ReviewDraft fromProposal
- OBSERVED: `CatalogueLoader` checks the revision and drops it, and it leaves out every record that is not enabled; `EffectiveRecord` holds the level of a member and no overridden value (`9d2fbb661`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: CatalogueLoader; EffectiveRecord
- OBSERVED: `LockKey.catalogues` is taken by `CatalogueLoader.load` alone, and no code of this repository or of plan-marshall-mcp writes a catalogue level file (`9d2fbb661`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: one caller, CatalogueLoader.load
- OBSERVED: `AddedLinesStepTest` tests the key of a hidden character across a line shift and none of the three cases of deliverable 7 (`9d2fbb661`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: AddedLinesStepTest
- OBSERVED: `colouredLogOf` cuts with `setLength`, and `other` in `editChurn` is drawn from the generator of `target` (`9d2fbb661`, `BuildLogBoundsTest.java:384`, `OffTrackDetectorTest.java:342`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: BuildLogBoundsTest colouredLogOf; OffTrackDetectorTest editChurn
- OBSERVED: `FixBalance.beforeFix` takes the merge base of the landed head for the size before the first fix (`6bb81fd8a`, `FixBalance.java:188-204`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: FixBalance:188-204
- OBSERVED: `PlanFixBalance.read` takes a ledger without a `commit` row as a plan that made no commit, whatever its lane (`6bb81fd8a`, `PlanFixBalance.java:85-91`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: PlanFixBalance:85-91
- OBSERVED: `FixCommits.of` keeps the latest row of a class and round, and `FixAttribution.attribute` answers `NotIntroduced` for a finding without a `raised_at_head` (`6bb81fd8a`).
  - verdict: corroborated | checked_at: eb6aad3ed | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: FixCommits:55-65; FixAttribution:112-125
- HYPOTHESIS: from Java 26 on the request timeout of the JDK's HTTP client also covers the body, so its timer can end the transfer just before the fetcher's own; confirm in the release notes of the JDK and at the failed run 51997505876 before the change.
- HYPOTHESIS: nothing is acquired under the three leaf locks; confirm at `ChatRecordStore.locked`, `ChatTranscriptStore.locked` and `GitMetadataGuard.locked`.
- HYPOTHESIS: no record of a finding with an old source name must be read after the change (pre-1.0); confirm that no fixture shared with plan-marshall-mcp holds one.

## Expected Surface

- `doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/GitMetadataJobTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewDraft.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReviewDraftStoreTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/ReviewProposals.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/ReviewProposalsTest.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/FindingSourceKind.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/FindingSourceKey.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/Finding.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/FindingCodec.java`
- `pm-core/src/main/resources/de/planmarshall/core/findings/finding-record.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingSourceKeyTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/guard/ProviderNeutralityArchTest.java`
- `pm-core/src/test/java/de/planmarshall/core/testing/generators/FindingGenerator.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/BarrierPredicates.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/BarrierPredicatesTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/WaiverLookupTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/LaneRouter.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/classification/LaneRoute.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/classification/LaneRouterTest.java`
- `pm-workflow/doc/adr/workflow-plan/037-the-initial-lane-is-routed-from-values.adoc`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-workflow/doc/developer/workflow-classification.adoc`
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-core/doc/developer/core-findings.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/land/ShortLandingWait.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/land/ShortLandingStates.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/land/ShortLandingWaitTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/land/ShortLandingStatesTest.java`
- `pm-workflow/doc/adr/workflow-land/003-the-observation-decides-a-short-landing-and-one-set-names-its-causes.adoc`
- `pm-workflow/doc/adr/workflow-epic/011-a-model-proposal-becomes-a-disposition-only-through-the-read-back.adoc`
- `pm-workflow/doc/developer/workflow-land.adoc`
- `pm-core/src/main/java/de/planmarshall/core/catalogue/Catalogue.java`
- `pm-core/src/main/java/de/planmarshall/core/catalogue/EffectiveRecord.java`
- `pm-core/src/main/java/de/planmarshall/core/catalogue/CatalogueLoader.java`
- `pm-core/src/main/java/de/planmarshall/core/catalogue/CatalogueChange.java`
- `pm-core/src/test/java/de/planmarshall/core/catalogue/CatalogueLoaderTest.java`
- `pm-core/src/test/java/de/planmarshall/core/catalogue/CatalogueChangeTest.java`
- `pm-core/doc/developer/core-catalogue.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-workflow/src/test/java/de/planmarshall/workflow/sanity/AddedLinesStepTest.java`
- `pm-core/src/test/java/de/planmarshall/core/build/BuildLogBoundsTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/OffTrackDetectorTest.java`
- `doc/plans/README.adoc`
- `doc/plans/finalize-pipeline-and-merge.adoc`
- `pm-core/doc/adr/core-findings/008-the-full-verb-is-selected-only-as-the-no-new-commits-remedy.adoc`
- `pm-core/doc/adr/core-findings/011-the-review-participation-record.adoc`
- `pm-core/doc/adr/core-store/125-the-sanity-team-files.adoc`
- `pm-core/doc/adr/core-store/130-step-records-are-typed-over-the-status-member.adoc`
- `pm-core/doc/adr/core-store/140-the-waiver-lookup-computes-the-consumption-line.adoc`
- `pm-core/doc/adr/core-store/144-the-merge-mutex-is-a-machine-store.adoc`
- `pm-core/doc/adr/core-text/001-the-ledger-text-check.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/016-the-branch-sync-state-probe-reads-the-git-contract.adoc`
- `pm-workflow/doc/adr/workflow-finalize/009-verdict-currency-is-a-pure-evaluator.adoc`
- `pm-workflow/doc/adr/workflow-finalize/010-the-shared-phase-exit-completeness-evaluator.adoc`
- `pm-workflow/doc/adr/workflow-finalize/011-the-composite-wait-matrix-is-total.adoc`
- `pm-workflow/doc/adr/workflow-finalize/012-the-landing-message-facts-enter-as-values.adoc`
- `pm-workflow/doc/adr/workflow-finalize/013-a-sanity-step-reads-only-values.adoc`
- `pm-workflow/doc/adr/workflow-finalize/015-the-barrier-decides-over-ports.adoc`
- `pm-workflow/doc/adr/workflow-finalize/018-the-merge-path-decides-over-observed-values.adoc`
- `pm-workflow/doc/adr/workflow-finalize/019-an-operator-path-names-a-directory-as-git-does.adoc`
- `pm-workflow/doc/adr/workflow-finalize/020-the-merge-path-states-its-writes-and-its-lease.adoc`
- `doc/specification/store-schemas/13-leases-integrity-testing.adoc`
- `doc/specification/store-schemas/07-project-configuration.adoc`
- `doc/specification/model-work/08-epic-coordination.adoc`
- `doc/specification/state-catalogue/06-setup-epic-other.adoc`
- `pm-core/src/main/java/de/planmarshall/core/findings/FixBalance.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/FixAttribution.java`
- `pm-core/src/main/java/de/planmarshall/core/findings/RemediationFixes.java`
- `pm-core/src/main/java/de/planmarshall/core/store/FixCommits.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PlanFixBalance.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FixBalanceTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FixAttributionTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingGroundingTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/FixCommitsTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PlanFixBalanceTest.java`
- `pm-core/doc/adr/core-store/162-the-fix-commit-is-an-origin-of-the-commit-row.adoc`
- `pm-core/doc/adr/core-findings/012-the-fix-attribution-reads-git-through-a-port.adoc`
- `pm-core/doc/adr/core-findings/013-the-balance-of-the-fixes-is-derived-on-read.adoc`
- `doc/specification/store-schemas/03-findings-and-review-records.adoc`
- `pm-runtime/src/main/java/de/planmarshall/runtime/kit/ArchiveFetcher.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/kit/ArchiveFetcherTest.java`
- `pm-core/doc/adr/core-findings/002-provider-neutrality-guard-with-one-exemption.adoc`
- `pm-core/src/test/java/de/planmarshall/core/findings/DispositionSeamTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingBuilderContractTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingRegistryTest.java`
- `pm-core/src/test/java/de/planmarshall/core/guard/fixtures/ExemptionScopeFixture.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/BarrierEvaluatorTest.java`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-85
- Waits outside this epic: none.
- Overlaps: `core-store.adoc`, `ShortLanding.java` and `workflow-epic.adoc` with `PLAN-CL-115`; `ArchiveFetcher.java` with later plans of the epic `pm-mcp-core-kit` (`PLAN-KIT-12` landed and left the file as it was); Model Work 08, `workflow-epic.adoc` and State Catalogue 06 with `PLAN-CL-108`; Model Work 08, `workflow-epic.adoc`, `AddedLinesStepTest`, Store Schemas 13 and the index with `PLAN-CL-110`. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-113-the-code-follows-the-corpus-review.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
