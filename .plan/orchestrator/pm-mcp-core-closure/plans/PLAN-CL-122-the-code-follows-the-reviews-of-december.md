# PLAN-CL-122: The code follows the reviews of December

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook
runner: land-spec

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to eight deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R15, R18, R19, R20, R24. (R10: a test holds a list of the specification as a literal; a changed section and that literal are changed together. "Tests first" in a deliverable means: every claim is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `workflow-verify.adoc`, `workflow-epic.adoc`, `workflow-task.adoc` and `workflow-model.adoc` of `pm-workflow/doc/developer/`, `core-catalogue.adoc`, `core-role.adoc` and `core-store.adoc`, `runtime-job.adoc`. ADRs: a new one in `core-catalogue`; amend `core-role/008` and `workflow-epic/003`; a new one or an amendment in `core-store` for the changed schema.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The document reviews between 2026-12-27 and 2026-12-29 changed or sharpened the specifications, and at seven places the code does something else. The worst one: the validator refuses the very unit the specification describes, because it knows the end of a cancelled epic under its old name. This plan brings the code to the documents; what they say about waits is PLAN-CL-121.

## Provenance

- plan-marshall-documentation #309 (`cfcf636`), decided by the operator on 2026-12-29: the answer for a catalogue file that is refused as a whole; the message `doc-review-2026-12-29-001` (pm-mcp-core #1348), checked against the code at `3343202a4` (deliverable 2 (e) and (f)).
- pm-mcp-core #1305, #1325, #1335 and #1339, plan-marshall-documentation #292 to #305: every changed sentence was read by the orchestrator on 2026-12-29 and compared with the code at `42d35319c`. What the code does already, what the register names and what another plan carries is left out.
- *(2026-12-30)* Deliverables 5 and 6: the message `doc-review-2026-12-30-001` (#1366), points 1 to 3, on pm-mcp-core #1363 and plan-marshall-documentation #314 (`b011b1f`), compared with the code at `8bb222261`. The message names one place of the wrong provider form; there are five.

## Deliverables

6 deliverables, one commit per concern, in this order.

1. **The end of an epic has the names of the specification (tests first).** (a) Verify first: re-read Workflow DSL 01 (_Ends of a scope_), 02 (_Operator-initiated ends_) and 04 (_Graph Integrity_), State Catalogue 06 (`epic.next-work`, `epic.archive-check`, `epic.review-completion`), Model Work 08, `PlanStructureCheck.checkAbortTerminalTargeting` (`workflow.verify.check`, where PLAN-SE-04 put it), `RuleChecksTest`, `EpicNextWork.Outcome`, `EpicArchiveCheck`. (b) The validator admits `cancel_landed` of `epic.next-work` as the one transition into `epic.aborted`, and refuses `abort_landed` like every other; the Javadoc of the rule, its message, the guide, the fixtures and the golden files of the findings (PLAN-SE-04) follow, and in the golden files only the lines of this rule change. (c) The archive check answers a missing completion review with a result of its own, `completion_review_pending`, before it answers `not_through`; what else is open goes along with it.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **Taking back a value of a catalogue names what comes into force (tests first).** (a) Verify first: re-read Domain Extensions 07 (_Operator Acts_), the bodies of the catalogue acts in the Runtime Model of plan-marshall-documentation (`02-local-api-resources.adoc#catalogue-bodies`, fetched from its `origin/main`), `CatalogueChange`, its audit record. (b) A change at the project level that unsets a member which decides what runs on the host or where data goes carries `expected_overrides`: per such member the value of the level below the operator saw, or that there is none. (c) It is compared under the lock, after the lower level is read there; a difference is a `CONFLICT` that names the members, and nothing is written. A missing entry and one for a member the change does not unset are `INVALID_ARGUMENTS`. (d) No refusal, log line or audit record shows a value. (e) What the contract of a refused file asks and the engine does not answer (documentation #309): the refusal `FILE_REFUSED` says as a value, not only in its text, whether the file can be written again (`rewritable`: false where a directory or a symbolic link stands at the path of the file or of its sidecar), and it always carries the findings of the file; a level without a file whose sidecar path is occupied reads `refused` with a finding, as its change is refused, and not `absent`. (f) The register: the row of the catalogue act routes no longer says that `FILE_REFUSED`, `rewritesRefusedFile` and `Applied.dropped` have no place in the Runtime Model, and names their mapping to `catalogue_file_refused` with `findings[]` and `rewritable`, `rewrite_refused_file`, `dropped[]` and `rewrote_refused_file`; the row on the open question `unenforced-egress-acceptance` and the row on the documentation issue on `depends_on_config` go, both settled there.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **A judge check without a verdict has its own reason and keeps its figures (tests first).** (a) Verify first: re-read Model Work 01 (_Judge Instrument Check_), Store Schemas 16 (_Judge Check Record_), `RoleGrader.judgeCheck`, `JudgeCheck.Record.current` and `Verdict`, ADR `core-role/008`. (b) `GradingOutcome.Refused` gets the reason `judge_no_verdict`; `judge_unfit` stays for a check that failed. (c) A measured check with unscored answers is stored too, so that its figures can be shown; a stored record without a verdict decides nothing, and the next grading measures again. (d) The ADR and the guide say both.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **Three closed lists agree with the documents (tests first).** (a) Verify first: re-read Identifiers 01 (`job_id`), Store Schemas 02 (`active_jobs`, the firings) and 11 (`glyph`), Job Runtime 03 (the gates that claim no tests), and each place below. (b) A job reference of the workflow state (`active_jobs`, the binding `active_job`, the job of a firing) admits the form of a probe, `v-`, with its kind; every other reference keeps its form. The schema changes under its version. (c) A glyph that left the set is refused like any other unknown name; `REMOVED_GLYPHS` goes. (d) `e2e` claims tests: a gate of this verb without a test, or with tests left out, gives no evidence, as with `integration-tests`. `test` is no canonical verb; it leaves the set where no gate can carry it, else the note says which one does.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **A disabled act says why, in the words of the contract (tests first).** (a) Verify first: re-read the Runtime Model of plan-marshall-documentation (`02-local-api-resources.adoc#actions-availability`, fetched from its `origin/main`), Model Work 08 (_An Epic's Actions_), `EpicActGuard` with every caller, `PlanActRefusal`, `EpicScopeEnd.cause`, `LifecycleGate`, ADR `workflow-epic/003`. (b) One closed list holds the four reasons: `plan_ended`, `epic_ended`, `project_released` and `act_not_available`. (c) An ended epic refuses every writing act with `epic_ended`, whichever way it ended; chat stays offered. An act of a released project, on a plan or on an epic, is refused with `project_released`, and that reason goes before the other two; that the project is released is a fact the caller hands in, as `StartGate` has it. `act_not_available` stays for an act a living plan or epic does not offer in its state. (d) `EpicScopeEnd` still reads an ended epic as already ended. The start of new work keeps `lifecycle_closed`: it is no act on a plan or an epic. (e) Model Work 08 says `epic_ended` where it says `act_not_available` for an ended epic; the ADR is amended, the other three that name the code and the two guides follow. (f) The register names the reasons beside the act routes, with the fact the assembly hands in.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
6. **A provider and a version have one form everywhere (tests first).** (a) Verify first: re-read Identifiers 02 (`provider_id`), Harness Profiles 01 (`min_daemon_version`), and each place below. (b) The provider of a finding, of an analysis result and of the plan's overrides (`code_analysis`) has the form of `provider_id`, `^[a-z][a-z0-9-]{0,31}$`: in `finding-record.schema.json`, `analysis-result.schema.json`, `plan-overrides.schema.json`, `FindingSourceKey` and `PlanOverridesCodec`. The three compiled forms of it become one constant. (c) `endpoint-profile.schema.json` admits a pre-release suffix in `min_daemon_version`, as the validator and the schema of the harness profile do.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) a unit with `cancel_landed -> epic.aborted` passes and the same unit with `abort_landed` is refused with the rule's name; every outcome of `EpicNextWork` that ends an epic is one the validator admits, compared by a test; an epic without a completion review answers `completion_review_pending`, also with a finding open beside it, and with the review done it answers `not_through` or `through` as before; (2) an unset with the value the operator saw is written; with a value changed in between it is a conflict and the file is byte for byte the same; the machine level and members that decide nothing need no such entry; no value stands in a refusal or a record; a tampered file is refused as rewritable with its finding, a directory at the path of the file and one at that of the sidecar as not rewritable, also when the change asks for the rewrite, and in all three cases the level reads `refused`; (3) one lost judge task gives `judge_no_verdict`, a stored record with its figures and a new measurement at the next grading; a failed check stays `judge_unfit` and is not measured again; (4) a status with a probe job is written and read back, a change-ledger row with one is refused; an enrolment with the glyph `star` is refused by name; an `e2e` gate whose log shows no test leaves no evidence, and one with tests does; (5) every writing act on an epic ended by its archive, by its cancel and by a release is refused `epic_ended`, and with the released project handed in `project_released`; a plan that ended answers `plan_ended`, one of a released project `project_released`; a pause of a paused plan and a `next plan` that is not possible stay `act_not_available`; the end of an ended epic through the port is still answered as already ended; a test compares the list with its literal; (6) a provider of one, two and 32 characters passes at all five places, one that starts with a digit or has 33 characters is refused at all five; the endpoint profile takes `1.2.0-rc.1` in the schema and in the validator, and refuses `1.2`.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (Orchestrator, 2026-12-29):** the outcome is called `cancel_landed`, as the engine, State Catalogue 06 and Model Work 08 have it; `abort_landed` is the old name (~97 %). The missing completion review is asked first and is an outcome of its own, also where something else is open, because Model Work 08 has the check do so (~85 %). A record of the project store with a glyph that left the set is refused like any other unknown name: the specification dropped the exception, and there is no shim before 1.0 (~80 %). `expected_overrides` is compared under the lock the change holds already (~90 %). An occupied sidecar path makes the level `refused` also without a file, because the reading and the refusal of the change have to agree (~75 %). *(2026-12-30)* An epic ended by the release of its project answers `project_released` only where the project is released now: a project can be enrolled again, and its old epics are then ended and nothing more (~80 %). A provider id that starts with a digit was possible in a finding and is refused now; no shipped provider has one (~90 %).
- **Operator decisions owed (R07):** none.
- Out of scope: the units that name the outcomes, the routes and the display in the clients (`owed-outside.adoc`); the check of the tools of an upstream server (`pm-mcp-core-kit`); the waits (PLAN-CL-121); any rename of a rule or of the enum of the build verbs.
- **A schema that changes under its version:** its pin becomes `Pin.changed(adr, digest)` in the `ConfigFileKindPinTest` of its module, and that ADR names the new digest; no line of `schema-first-digests.txt` changes (`CLAUDE.md`, Code Standards). A new schema adds its line.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test opens a document R10 names.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `PlanStructureCheck.checkAbortTerminalTargeting` admits `abort_landed` alone, while `EpicNextWork.Outcome` and the specification have `cancel_landed`.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: PlanStructureCheck.java:85; EpicNextWork.java:139; workflow-dsl/01:267
- OBSERVED: `EpicArchiveCheck` puts the missing completion review into the list of `NotThrough`; its results are `Through`, `NotThrough` and `Refused`.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EpicArchiveCheck.java:171
- OBSERVED: `CatalogueChange.Refused` tells a file that can be written again from an occupied path in its text alone, and a level without a file beside an occupied sidecar path reads `absent` while its change is refused `FILE_REFUSED` without a finding.
  - verdict: corroborated | checked_at: 3343202a4 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: CatalogueChange.java:327-333; CatalogueLoader.java:232-234
- OBSERVED: `CatalogueChange.Request` has no member for the values the operator saw, and `expected_overrides` occurs in no source file.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: CatalogueChange.java:131; domain-extensions/07:225
- OBSERVED: `RoleGrader` refuses a check without a verdict with `judge_unfit` and does not store it.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: RoleGrader.java:225, :139; model-work/01:369
- OBSERVED: `WorkflowStatus` and `status.schema.json` admit `[bcgp]-` for the three job references, and the kinds of `active_jobs` hold no probe.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: WorkflowStatus.java:248-254; status.schema.json:471, :525; identifiers/01:224
- OBSERVED: `EnrolmentCodec` reads eleven removed glyph names as no glyph.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: EnrolmentCodec.java:112, :457
- OBSERVED: `BuildLogParsers.TEST_VERBS` holds `test` and not `e2e`, and `ChangeLedgerRowStep` decides by it which gate is asked for its tests.
  - verdict: corroborated | checked_at: 42d35319c | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: BuildLogParsers.java:89; ChangeLedgerRowStep.java:115, :454, :536
- HYPOTHESIS: no gate carries the verb `test`; confirm at the gate kinds and `CanonicalBuildVerb`.
  - verdict: unverifiable | checked_at: 42d35319c | by: pm-mcp-core-closure/cleanup | rescoped: n/a | evidence: the enum still holds TEST (CanonicalBuildVerb.java:33); read at outline
- OBSERVED: an ended epic refuses with `act_not_available` in every caller of `EpicActGuard`, and `epic_ended` and `project_released` are no refusal anywhere.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: EpicActGuard.java:43 and its eight callers; AuditEvent.java:165 is an audit event
- OBSERVED: five places hold another form for a provider than `provider_id`.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: finding-record.schema.json:33; analysis-result.schema.json:11; plan-overrides.schema.json:41; FindingSourceKey.java:30; PlanOverridesCodec.java:96
- OBSERVED: the schema of an endpoint profile refuses a pre-release version its validator admits.
  - verdict: corroborated | checked_at: 8bb222261 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: endpoint-profile.schema.json:13; ProfileValidator.java:309

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/check/PlanStructureCheck.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/VerificationRule.java`
- HYPOTHESIS: `pm-workflow/src/test/resources/verify/golden/`
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/verify/RuleChecksTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/AdditionalRulesTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/WorkflowValidatorTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/EngineFixtures.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/engine/WorkflowEngineTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/diagram/UnitLayoutFixtures.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicArchiveCheck.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicArchiveCheckTest.java`
- `pm-core/src/main/java/de/planmarshall/core/catalogue/CatalogueChange.java`
- `pm-core/src/test/java/de/planmarshall/core/catalogue/CatalogueChangeTest.java`
- `pm-core/src/main/java/de/planmarshall/core/catalogue/CatalogueLoader.java`
- `pm-core/src/test/java/de/planmarshall/core/catalogue/CatalogueLoaderTest.java`
- `pm-core/src/main/java/de/planmarshall/core/role/qualification/GradingOutcome.java`
- `pm-core/src/main/java/de/planmarshall/core/role/qualification/JudgeCheck.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/model/RoleGrader.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/model/RoleGraderTest.java`
- `pm-core/src/test/java/de/planmarshall/core/role/qualification/JudgeCheckTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/WorkflowStatus.java`
- `pm-core/src/test/java/de/planmarshall/core/store/WorkflowStatusCodecTest.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/status.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/EnrolmentCodec.java`
- `pm-core/src/test/java/de/planmarshall/core/store/EnrolmentCodecTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/job/BuildLogParsers.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/BuildLogParsersTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/job/ChangeLedgerRowStepTest.java`
- `pm-workflow/doc/developer/workflow-verify.adoc`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-workflow/doc/developer/workflow-model.adoc`
- `pm-core/doc/developer/core-catalogue.adoc`
- `pm-core/doc/developer/core-role.adoc`
- `pm-core/doc/developer/core-store.adoc`
- `pm-runtime/doc/developer/runtime-job.adoc`
- `pm-core/doc/adr/core-role/008-the-judge-check-gates-the-grading.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicActGuard.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicIdentityActs.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicSettingsActs.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicCancel.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicNextWork.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicScopeEnd.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/DecompositionCommit.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/ReviewCommit.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicActGuardTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicIdentityActsTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicSettingsActsTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicCancelTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/EpicNextWorkTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/DecompositionCommitTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/ReviewCommitTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/PlanActRefusal.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/PlanActivityActs.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/PlanActivityActsTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/PlanEndActsTest.java`
- `pm-workflow/doc/developer/workflow-task.adoc`
- `pm-workflow/doc/adr/workflow-epic/003-an-ended-epic-refuses-every-act.adoc`
- `doc/specification/model-work/08-epic-coordination.adoc`
- `pm-core/src/main/resources/de/planmarshall/core/findings/finding-record.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/analysis/analysis-result.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/store/plan-overrides.schema.json`
- `pm-core/src/main/resources/de/planmarshall/core/profile/endpoint-profile.schema.json`
- `pm-core/src/main/java/de/planmarshall/core/findings/FindingSourceKey.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingSourceKeyTest.java`
- `pm-core/src/test/java/de/planmarshall/core/findings/FindingSchemaParityTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/PlanOverridesCodec.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PlanOverridesCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/PlanOverridesSchemaParityTest.java`
- `pm-core/src/test/java/de/planmarshall/core/analysis/AnalysisResultSchemaTest.java`
- `pm-core/src/test/java/de/planmarshall/core/profile/EndpointProfileSchemaParityTest.java`
- `pm-core/doc/developer/core-findings.adoc`
- `pm-core/doc/developer/core-analysis.adoc`
- `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`
- `doc/plans/owed-outside.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. PLAN-SE-04 of `pm-mcp-core-shared-engine` has landed (#1353, `729a6150d`), and this spec was read again at `8bb222261`: the rule stands in `PlanStructureCheck`, its findings in the golden files. The clients' epic `ui-improvements-3` waits for deliverable 5.
- Overlaps: `WorkflowStatus` with its schema and the pins of `pm-core` with PLAN-CL-121 (which adds a typed read there), so not beside it without the operator's word; `BuildLogParsers`, `EnrolmentCodec`, the pins and their guides with the running PLAN-CL-120, so it starts after that has landed; the pins, `core-store.adoc` and the registers with PLAN-CL-119; `EngineFixtures` alone with PLAN-SE-02 of `pm-mcp-core-shared-engine`, which holds nothing back; the pins with PLAN-CL-123 to PLAN-CL-126; `analysis-result.schema.json` and the project's `code_analysis` with PLAN-CL-125.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-122-the-code-follows-the-reviews-of-december.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
