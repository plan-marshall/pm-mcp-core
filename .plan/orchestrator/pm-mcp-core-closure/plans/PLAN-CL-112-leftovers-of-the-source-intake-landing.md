# PLAN-CL-112: Leftovers of the source intake landing

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
runner: land-spec
package: start-source-intake (stays open with its two tasks)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It repairs what the landing analysis of PLAN-CL-60 found.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R14 and R15: engine code and trust boundaries.)

Plan parameters:

- R06 developer documentation: `workflow-screening.adoc` and `workflow-start.adoc` of `pm-workflow/doc/developer/`, `core-store.adoc` of `pm-core/doc/developer/`, `runtime-ingest.adoc` of `pm-runtime/doc/developer/`. ADRs only for a design decision the constraints below do not settle.
- R12 log message holder: `CoreLogMessages` for a held document move (deliverable 4), if no record fits.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

PLAN-CL-60 built the screening of outside sources, the hold on a foreign pull request, the end of a claimed lesson and the move of documents. Five promises of it do not hold in every case: a source can enter a plan unscreened, an acceptance is not tied to what was shown, a renamed protected file passes, a lesson can come back although it was applied, and one rule takes hours on a hostile text.

## Provenance

- `landings/PLAN-CL-60.md`, majors M1 to M8 and minors 1 to 4; pull requests #1254 (`2fe268f19`) and #1263 (`d2a50ae3a`). Every major was re-read by the orchestrator on 2026-12-26.

## Deliverables

Five deliverables, one pull request, one commit per deliverable, in this order. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **What enters a plan and what is accepted is what was judged (tests first, R10, R14, R15).** (a) Verify first: re-read `CreateScopeSequence` (`run`, `createScope`), `StartGate` (`recheck`, `sourceRefusal`), `PendingEntryCreation.moveInto`, `SourceScreening` (`accept`, `open`, `read`), `StartSources.nextSourceId` and Model Work 07 § Screened Once Stored at the head of `main`. (b) `createScope` checks the manifest it reads under the workspace lock with the source rule of the gate, before the first write. A source that is `unscreened` or `suspicious` there refuses the creation with the reason the gate gives; nothing is written and the entry stays. (c) Every answer that asks for an acceptance (`Flagged`, `Unscreened`) carries the digest of the source it shows, and `accept` takes that digest. A source that has another one under the lock is refused and not changed. (d) The owed row on the routes says that the client sends the digest back.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A renamed or linked file does not pass the hold on a foreign pull request (tests first, R10, R15).** (a) Verify first: re-read the changed-files read of `GitHubClient`, `GitLabClient` and `ForgejoClient`, `PullRequest.changedPaths`, `PullRequestView.changedPaths` with every reader, `PullRequestFlags`, `InstructionFiles`, `ProtectedPaths`, and Store Schemas 13 § the realized footprint at the head of `main`. (b) A renamed file counts with its old and its new path, as the realized footprint counts it; the port says so. Every other reader of the changed paths is looked at, and the progress note says what the second path does there. (c) A changed path that is itself a directory of the instruction-file patterns, at any depth, or a protected directory is flagged: a link or a submodule is listed as that path alone. (d) Model Work 07 and the guide say both.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **The hold still works once the plan exists (tests first, R10, R14, R15).** (a) Verify first: re-read `SourceScreening.recheck`, `FlaggedChanges`, `PendingEntryCreation` (what of an entry reaches the plan), the plan's `sources/` with its manifest, and Model Work 07 § A Pull Request That Changes a Protected Path at the head of `main`. (b) A second form of `recheck` reads the manifest and `flagged-changes.json` of a plan's `sources/`, live or archived, and answers by the same rule; the form over the entry stays for the time before the creation. A file that is missing or fails its digest releases nothing. (c) The operator can accept a later diff that was flagged again: for a plan the acceptance is added to the plan's record in one transaction, tied to the digest of the diff that was shown and audited like the first; for an entry the way stays the removal and a new read. A flag without a diff stays uncovered. (d) The Javadoc, Model Work 07 and the owed row say which form is called when.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **What a start leaves behind ends as recorded (tests first, R10, R14).** (a) Verify first: re-read `LessonClaimEnd` (`recordedEnd`, `statusEnd`, `reconcile`), Store Schemas 10 § A Claimed Lesson Ends with the Landing, Store Schemas 02 (`merge_outcome` `no_pr`, `entry_baseline`), State Catalogue 04 (`finalize.land-files`), `MovedDocumentsCompletion` (`completeRecorded`, `keeping`, `holds`), `DocumentsIntake.read` and ADR `core-store/160` and `/161` at the head of `main`. (b) A plan `handed_back` with `no_pr` whose status records the write of `landing.files` retires its lesson, in the recovery as in `ended`. Where the status does not say whether the files were written, the recovery keeps the claim and logs it once; a hand-back of any other landing releases as today. (c) The owed row names all of it: `landed` in every landing step, the one of `landing.files` included; `ended` after the plan is archived, for `returned`, `no_change` and `handed_back`; and that the reconciler is not registered before both calls are wired. It also says that the recovery of the entry's deletion runs before the reconciler of the moved documents. (d) An original whose real path is no longer the recorded one, because a directory above it became a link, is kept and logged, as the intake does. (e) A move that waits because its entry still exists is logged like the other holds. (f) The move with an epic as its target gets the tests that a plan has.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **No rule of the cleaning can be made slow, and nothing it reports as removed is delivered (tests first, R10, R15).** (a) Verify first: re-read `RuleTableStage`, Job Runtime 03 § Ingestion Validator with the rule table, `MarkdownCleaner` (links and reference definitions), `HtmlTags`, `KitLevelOne.content` and the generator of hostile Markdown at the head of `main`. (b) `role_override` starts with `(^|\n)[^\S\n]*` in place of `(^|\n)\s*`, in the code and in the specification's table. It finds the same texts: the line break before the role is always there. (c) A test runs every rule of the table over 1 MiB of each repeated character class a rule can loop on and bounds the time by a comparison with a tenth of the text, not by a clock value alone. (d) The title of a link is removed and reported in cleaning mode; today a removed reference definition still delivers its title through the link. (e) A `<plaintext>` element and a CDATA section inside `svg` or `math` count as unreadable, so what follows is treated as hidden; the Javadoc of `HtmlTags` no longer claims more than the class does.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A source stored, or removed and added again, between the gate's re-check and the first write refuses the creation, and no file of a plan exists; control: the same sequence with a clean source creates the plan. An acceptance with the digest of a replaced source is refused and audited nowhere; control: with the current digest it is accepted. (2) For each of the three forges a pull request that renames a workflow file or an instruction file away is flagged with its old path; a changed path `sub/.claude` and `sub/.claude/rules` is flagged; controls: a rename between two ordinary files is not flagged, and a path that only starts with such a name is not. (3) After a creation, a head with the accepted diff passes and one with another diff is flagged; the later diff can be accepted and then passes; a plan without the record flags everything; control: the form over the entry answers as before. (4) The recovery retires the lesson of a crashed `landing.files` plan that wrote its files, keeps the claim where the status does not say, and releases the lesson of a plan handed back before any landing; an original below a directory that became a link is still there after the completion and is logged; the epic move deletes its originals only once the epic holds the copies. (5) Every rule stays linear on the texts of (c); 1 MiB of line breaks is judged in under two seconds; both forms of `role_override` match the same generated texts; a link built from a removed definition carries no title; text hidden behind `<plaintext>` or CDATA is not delivered as visible; the comparison of the table with the code is green.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-26):** the check under the lock uses the gate's own rule and no second one (~92 %). The digest is the source's, not one per file, because the diffs are a file of the source (~85 %). A rename counts with both paths (~90 %): the specification asks for the matching of the footprint check. A later diff is accepted on the plan's record, because otherwise an honest pull request that moved on is held for good (~76 %). An undecided claim is kept, because a lesson that comes back is worse than one the operator has to release (~80 %). The new `role_override` pattern is no change of the operator's list of 2026-12-23: it finds the same texts (~88 %).
- Out of scope: the import of further files by an instruction file (the watch item `PM-WATCH-DISP-75` keeps it), the open question `foreign-pr-team-configuration`, the bound of a list item, every route and unit text (`owed-outside.adoc`).
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `createScope` verifies the digests of the entry and reads no verdict; the manifest of the re-check is the caller's (`d2a50ae3a`, `CreateScopeSequence.java:274, 370-400`).
- OBSERVED: `accept` takes the entry, the source id, a reason and the operator, and no digest (`d2a50ae3a`, `SourceScreening.java:330-349`).
- OBSERVED: `GitHubClient` reads `filename` alone, and no client of the three names the old path of a rename (`d2a50ae3a`, `GitHubClient.java:1128-1140`).
- OBSERVED: `recheck` reads the acceptance from the pending entry, which the creation deletes (`d2a50ae3a`, `SourceScreening.java:401-405`).
- OBSERVED: `recordedEnd` knows a landing by `merge_outcome` `merged` or the outcome `merged` alone, while Store Schemas 10 also names the write of `landing.files` (`d2a50ae3a`, `LessonClaimEnd.java:225-300`).
- OBSERVED: `MovedDocumentsCompletion.holds` checks the last path component for a link; `DocumentsIntake.read` compares the real path (`d2a50ae3a`).
- OBSERVED: `role_override` begins with `(^|\n)\s*`; the time grows with the square of the number of line breaks, 3.4 s for 16,000 in Python (`d2a50ae3a`, `RuleTableStage.java:74-75`).
- HYPOTHESIS: `entry_baseline` in the status tells whether `finalize.land-files` wrote its files; confirm at Phase Workflows 06 and Store Schemas 02, else use the record that does and name it.
- HYPOTHESIS: GitLab and Forgejo answer the old path of a rename in the list the clients already read; confirm at their API documentation.

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/start/CreateScopeSequence.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/start/CreateScopeSequenceTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartGate.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/screening/SourceScreening.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/screening/SourceScreeningTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/screening/PullRequestFlags.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/screening/PullRequestFlagsTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/screening/InstructionFiles.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/screening/FlaggedChanges.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ProtectedPaths.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/PullRequestView.java`
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/PullRequest.java`
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubClient.java`
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubClientTest.java`
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabClient.java`
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabClientTest.java`
- `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/ForgejoClient.java`
- `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/ForgejoClientTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/LessonClaimEnd.java`
- `pm-core/src/test/java/de/planmarshall/core/store/LessonClaimEndTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/MovedDocumentsCompletion.java`
- `pm-core/src/test/java/de/planmarshall/core/store/MovedDocumentsCompletionTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/RuleTableStage.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/MarkdownCleaner.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/ingest/HtmlTags.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/ingest/HostileMarkdownTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/ingest/IngestionValidatorTest.java`
- `pm-workflow/doc/developer/workflow-screening.adoc`
- `pm-workflow/doc/developer/workflow-start.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-runtime/doc/developer/runtime-ingest.adoc`
- `doc/specification/model-work/07-untrusted-text-screening.adoc`
- `doc/specification/job-runtime/03-parsers-and-gates.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: single files with `PLAN-CL-13` (`StartGate.java`, `core-store.adoc`, `owed-outside.adoc`). The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-112-leftovers-of-the-source-intake-landing.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
