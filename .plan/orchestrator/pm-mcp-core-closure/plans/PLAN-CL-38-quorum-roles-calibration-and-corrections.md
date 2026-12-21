# PLAN-CL-38: The quorum's shipped set, its calibration, its validity and its live corrections

epic: pm-mcp-core-closure
workstream: WS-06-decisions-roles-qualification
lane: runbook
package: decision-quorum-and-calibration (Tasks 6, 7 and 9)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R12: a log record only where a deliverable needs one; R14: the calibration record is written atomically; R15: the `pm-workflow` code of deliverables 2 to 4. R16 does not apply: the plan changes no `pm-runtime` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-decision.adoc` (the calibration run, its validity and the live corrections) and `pm-core/doc/developer/core-role.adoc` (the calibration reader and the corpus port); ADR directories `pm-workflow/doc/adr/workflow-decision/` (the run, the validity, the window) and `pm-core/doc/adr/core-role/` (the reader and the corpus port) (next free number of each at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-lombok`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A quorum that decides on its own is trusted only as far as it was measured. This plan builds what makes a quorum declaration earn that trust and keep it: the read of the record of a declaration from the project set, else the shipped set; the calibration run that measures a declaration on the corpus items of its kind through ports; the validity read at every check, so that a declaration that is uncalibrated, or whose false automatic share is above the level or does not beat the constant baseline by the margin, escalates every question of its kind with `calibration_failed`; and the live corrections, so that a calibrated declaration whose automatic decisions the operator corrects too often is demoted with `live_corrections`. The shipped quorum roles' artifacts and skills, the shipped calibration itself and the clients' display are release content and clients, not this repository's.

## Provenance

- Package `decision-quorum-and-calibration`: Task 6 (the shipped quorum roles: their in-repo half is the read of the shipped set) is deliverable 1; Task 7 (the quorum calibration) is deliverables 2 and 3; Task 9 (live corrections) is deliverable 4. Task 8 (the record) is `PLAN-CL-36`; the refusals `quorum_not_diverse`, `role_unqualified` and `quorum_invalid` are built with the declarations in `PLAN-CL-37`.
- Carried watch: `PM-WATCH-DISP-69` (live corrections count only the declaration's own decisions since its calibration; deliverable 4) and the validity half of the calibration's guard, `PM-WATCH-DISP-45` for the missing vote in a calibration item.
- Owed outside: the artifacts and skills of the shipped roles `quorum-a` and `quorum-b`, the shipped records under `classpath:/roles/qualification/decisions/` and the release calibration on the release's corpus, the setup run's consent prompt, `pm-operator roles qualify --decisions` and `roles show --decisions` and the clients' roles view (`plan-marshall-mcp`, `pm-mcp-clients`).

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The record of a declaration, read from the project set, else the shipped set (tests first, R10).** (a) Verify first: read `ShippedRoles`, `RoleSets`, `RoleSetKind`, `DecisionCalibrationStore` of `PLAN-CL-36`, `DeclarationBounds` (the shipped values of the default unit's table) and Model Work § Decision Declarations, *Shipped unit*. (b) A reader returns the record of a declaration digest from the project role set (`qualification/decisions/<digest>.json`), else from the shipped set (`classpath:/roles/qualification/decisions/<digest>.json`, supplied by the assembly and read like `ShippedRoles` reads its documents), else its absence; a shipped record that is refused when read is a fault of the release and is reported with its file and member, never skipped. A test with a fixture copy of the default unit's table (`ask` for four kinds, `quorum(quorum-a, quorum-b, 90)` for five) shows every shipped declaration passes the compiled bounds. (c) Tests that fail at the head: the project record winning over the shipped one, the shipped one read when the project has none, absence, and the refused shipped record naming its file.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The calibration run through ports (tests first, R10, R14).** For a quorum declaration (or every one the project's unit or the default unit uses and that has no valid record) the run takes the corpus items tagged `decision-kind:<kind>` with `review.status` `draft` or `confirmed` and a closed answer, from a corpus port; per item every listed role answers one task in the form of a vote task and the form of its artifact (a listed asking role included, because its production vote is its own judgment), a warm role takes the items in order on one worker; the decision rule of `PLAN-CL-37` applies with the declared score; the tasks run through the grading ports of `core.role.qualification` and not a worker runtime of this repository (ADR `core-role/004`). `QuorumCalibrationRun` lives in `pm-workflow` (`de.planmarshall.workflow.decision`) beside `PLAN-CL-37`'s `QuorumRule`, which it applies, because `pm-core` may not depend on `pm-workflow`; the corpus port `CalibrationCorpus` stays in `pm-core` (`core.role.qualification`). The record stores the items graded, the automatic share, the false automatic share (of the decided items, those whose agreed option is neither `target.answer` nor one of `target.alternatives`), the constant baseline and, per item, the votes, the tokens and the time, never a pass flag, and is written through `PLAN-CL-36`'s store. Tests that fail at the head, with EasyMock ports and a test clock: one record per declaration, the measurements on a fixture corpus with known answers, a missing vote counted as undecided, a warm role's item order, an unknown-kind or empty corpus refusing with its reason (and `external_fact` never calibrated), and the steered item (an externally authored comment stating one option) counting in the false automatic share.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The validity of a calibration, read at every check (tests first, R10).** `QuorumCalibrationValidity` lives in `pm-workflow` (`de.planmarshall.workflow.decision`) beside `DeclarationBounds` and `QuorumRule`. A quorum declaration decides only while its record is valid: a record exists for the declaration's digest, its `corpus_revision` equals the shipped corpus revision, at least one item was graded, its false automatic share is at most `max_false_auto_percent` (read from the unit at every check, so a changed level applies to the existing record at once; the compiled bound is `0..10`, default `5`, `DeclarationBounds.java:127`) and its agreement on the automatically decided items (`100` minus the false share) exceeds the record's constant baseline by the qualification margin read at every check (`ConstantBaseline` and the margin of `core.role.qualification`). Otherwise every question of the kind escalates with the reason `calibration_failed` until the declaration is calibrated again; a changed declaration or qualification digest has another digest and so no record (reported as uncalibrated); `qualification.skip_decisions` (shipped in `local-config`) only excludes the calibration from the setup run and never makes a declaration valid. Tests that fail at the head: each condition at its edge and one past it, the level changed after the record was written, a corpus revision change, a changed qualification digest of a listed role, a declaration that decides what the most frequent answer would decide (not calibrated), and the matched control of a valid record deciding.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The live corrections and the statements (tests first, R10).** The window is the last `20` (compiled) `question.adjudicate` records of the declaration's digest decided with the reason `agreement`, in the project's plan, epic and workspace decision logs, archived plans included, taken after the record's `graded_at`; all of them while fewer were taken. A record is corrected when its folded corrections include one of cause `reverted` or `answered_differently`; `replanned` and `overridden` do not count. The producers of these lines are `PLAN-CL-34` deliverable 1 (`answered_differently` of an operator's answer), `PLAN-CL-37` deliverable 5 (`answered_differently` of a quorum-decided answer, `reverted` of a later adjudication of the same question) and `PLAN-CL-43` deliverable 4 (`replanned`) (Operator, grilling pass 5, M4); this plan reads them and writes none. When the corrected records are more than `max_false_auto_percent` of the window, read at every check, the check escalates every question of the kind with `live_corrections`; a new calibration record lifts the demotion because the window counts only the decisions after it. The figure (the corrected share with the window's size) is offered as a value for the roles view, which is the clients'. The developer guides, one ADR per design decision (the corpus and the logs are read through ports; the run and the validity sit in `pm-workflow` beside the quorum rule; the window is compiled), the `doc/Traceability.adoc` lines of `PM-WORK-6` and `PM-WORK-1`, the disposition of `PM-WATCH-DISP-69` (deleted where a named test covers the guard, otherwise amended) and the close of the package `decision-quorum-and-calibration` (this plan builds on `PLAN-CL-36` and `PLAN-CL-37`, which remove Tasks 8 and 1 to 5, so it always lands last: it removes Tasks 6, 7 and 9, sets the package's row in `doc/plans/README.adoc` to `done` without a link, drops the package from every dependency column that names it, and deletes `doc/plans/decision-quorum-and-calibration.adoc`) are written with their code. Tests that fail at the head: a correction `answered_differently` among the first 19 decisions demotes with the shipped level and two among the last 20 do, `replanned` and `overridden` do not count, a decision before `graded_at` or of another declaration digest is outside the window, an archived plan's log counts, and a new record lifts the demotion.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. A revisit is judged once per decision set, and the none-fits-and-later proof can fail (leftover of PLAN-CL-37, verify first, tests first R10). (a) Verify first: re-read AdjudicationRecord.planQuestion (AdjudicationRecord.java:287, :293-296, :316-319, :329-338) at the head of main: the revisits member is read from the first asked line only and then compared per question against the revisited record's single choice, so a set of more than one question appends an answered_differently correction for every question that differs from a choice that belongs to the first part only; and NoneFitsAndLater.recordOutcome (NoneFitsAndLater.java:~270), which has no caller in src/main and never touches its decisionLog argument, with NoneFitsAndLaterTest.laterConsumedByRecordPathChangesNoLog; say in the progress note what the head covers now and build only the rest. (b) A revisit is compared once per set, for the part the revisited decision answered (the first part), and a correction is appended at most once per revisited decision and cause; the other questions of the set carry no correction of their own for it. (c) The decision-log half of the none-fits-and-later test can fail: it asserts on a real decision log written by the production path (an AdjudicationRecord write or the entry-log path the unit really uses), or the clause is restated in the specification and ADR as a statement about the question log only; state which in the ADR (recommendation: assert on the real log). The swallowed IllegalStateException on commit in the test is removed. (d) One ADR records the once-per-set rule (R11: the next free number of the directory at outline time); the developer guide of the package is updated.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; drop what a merge since then settled and name the commit).
- D1 to D4: each behaviour above, shown by tests that fail at `d9f4aa11` (no calibration code exists in `pm-*/src/main`).
- D4: the row of `decision-quorum-and-calibration` reads `done` with no link and `doc/plans/decision-quorum-and-calibration.adoc` is deleted.
- **No claim that outruns the evidence:** a Done-when met by form and not by a failing run is reported as met by form; the shipped roles and records, the release calibration, the run's commands and the clients' display are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (`pm-workflow` has no integration-tests profile and is covered by `verify -Pcoverage`) (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.
- a set of two questions whose first carries revisits D-0001 (choice alpha), decided alpha and beta, appends no correction to D-0001 (fails at e3ce8f650: a corrected line with cause answered_differently and choice beta is appended for the second question); a set whose first question is decided differently appends exactly one correction; a set where both questions differ appends exactly one (fails at e3ce8f650: two); the none-fits-and-later decision-log assertion fails when the production path appends a line to the decision log (fails at e3ce8f650: the argument is never touched, the assertion cannot fail); the test no longer swallows IllegalStateException; the ADR number is unique in its directory.

## Standing Constraints

- Out of scope: the record, its codec and store (`PLAN-CL-36`), the declarations, adjudication and rule (`PLAN-CL-37`), the corpus export that tags the items (`pm-operator decision-log export`, owed to plan-marshall-mcp; see `PLAN-CL-32`), the shipped role artifacts, skills and calibration, the clients and the setup run's prompt.
- Owed outside: see Provenance; and the corpus export that tags the items.
- Operator decisions still owed (R07): none.
- Operator (2026-12-11, grilling pass 2, H2): `QuorumCalibrationRun` and `QuorumCalibrationValidity` are in `pm-workflow` (`de.planmarshall.workflow.decision`), beside `PLAN-CL-37`'s `QuorumRule` and `DeclarationBounds`; the calibration reader `DecisionCalibrationReader` and the corpus port `CalibrationCorpus` stay in `pm-core` (`core.role.qualification`).
- Operator (2026-12-11, grilling pass 5, M4): the `corrected` lines deliverable 4 counts are produced by `PLAN-CL-34` deliverable 1 and `PLAN-CL-37` deliverable 5 (`answered_differently`, `reverted`) and `PLAN-CL-43` deliverable 4 (`replanned`); this plan cites them and writes none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- No wall-clock assertion and no real sleeping: the run and the window use a test clock. A measurement is stored and never a pass flag; the level and the margin are read at every check and are never stored in the record.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847, which touches only the epic-header files of `core.store`); every file cited here is identical at `820d9a5c`.

- OBSERVED: `max_false_auto_percent` is a compiled declaration `0..10` with the default `5` (`DeclarationBounds.java:127`, test `DeclarationBoundsTest.java:586`); `qualification.skip_decisions` exists (`local-config.schema.json:152`, `EffectiveConfigKeys.java:169`, `QualificationSettingsCodec.java:55`).
- OBSERVED: `ShippedRoles` reads the shipped role set from `classpath:/roles/` as documents the assembly supplies (`ShippedRoles.java:29`); no code reads `classpath:/roles/qualification/decisions/`.
- OBSERVED: `ConstantBaseline`, `Scoring`, `GradingPlan`, `GradingOffer` and `GradingOutcome` exist in `core.role.qualification`; no calibration run, validity check or correction window exists in `pm-*/src/main`.
- HYPOTHESIS: the corpus items are read through a port that this plan defines, because the corpus export that tags them (`decision-kind:<kind>`) is owned elsewhere; verify first (deliverable 2), and if the corpus owner has built a reader, use it.
- HYPOTHESIS: a decision's folded corrections are readable from `PLAN-CL-32`'s log as `corrected` lines naming the decision, and an archived plan's log through `PLAN-CL-15`'s `PlanLocation` (both precede this plan by its dependency line); verify at the head (deliverable 4).

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/role/qualification/DecisionCalibrationReader.java` (new, name at outline)
- `pm-core/src/main/java/de/planmarshall/core/role/qualification/CalibrationCorpus.java` (new, the corpus port)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/QuorumCalibrationRun.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/QuorumCalibrationValidity.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/role/qualification/package-info.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/LiveCorrections.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/CalibrationCheck.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/decision/package-info.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/DeclarationBounds.java`
- `pm-core/src/test/java/de/planmarshall/core/role/qualification/DecisionCalibrationReaderTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/QuorumCalibrationRunTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/QuorumCalibrationValidityTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/LiveCorrectionsTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/decision/CalibrationCheckTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/DeclarationBoundsTest.java`
- `pm-core/doc/developer/core-role.adoc`
- `pm-workflow/doc/developer/workflow-decision.adoc` (created by `PLAN-CL-33`)
- `pm-core/doc/adr/core-role/NNN-the-calibration-corpus-is-a-port.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-decision/NNN-the-calibration-run-and-its-validity-sit-beside-the-quorum-rule.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-decision/NNN-the-live-correction-window-is-compiled.adoc` (new; number at outline, R11)
- `doc/implementation-watch/model-work.adoc`
- `doc/plans/decision-quorum-and-calibration.adoc` (deleted)
- `doc/plans/README.adoc` [the package's row]
- `doc/Traceability.adoc` [append]
- Read only: `pm-core/src/main/java/de/planmarshall/core/role/ShippedRoles.java`, `pm-core/src/main/java/de/planmarshall/core/role/qualification/ConstantBaseline.java`, `doc/specification/model-work/10-decision-quorum.adoc`.
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/AdjudicationRecord.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/decision/NoneFitsAndLater.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/decision/AdjudicationRecordTest.java` [append]
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/decision/NoneFitsAndLaterTest.java` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-37, PLAN-CL-36, PLAN-CL-15
- Waits outside this epic: none blocking. The corpus export that tags the items is owed to plan-marshall-mcp; deliverable 2 builds against a port. `PLAN-V2-23` (the answer transaction `PLAN-CL-37` writes into) landed (#850).
- `PLAN-CL-15` supplies the location of archived plans (`PlanLocation`) whose decision logs deliverable 4 reads.
- Overlaps: the package `core.role.qualification` (the reader and the corpus port) with `PLAN-CL-35` and `PLAN-CL-36`; `pm-workflow/.../workflow/decision/` (the run, the validity, the corrections) and `workflow-decision.adoc` with `PLAN-CL-33`, `PLAN-CL-34` and `PLAN-CL-37`; `doc/plans/decision-quorum-and-calibration.adoc`, `doc/implementation-watch/model-work.adoc` and `doc/Traceability.adoc` with `PLAN-CL-36` and `PLAN-CL-37`, each deleting only its own lines. Deliverable 4 reads `PLAN-CL-32`'s decision log, and, for archived plans, `PLAN-CL-15`'s location, so it merges `main` after both.
- This plan closes the package `decision-quorum-and-calibration`: it builds on `PLAN-CL-36` and `PLAN-CL-37`, so it always lands last of the three, flips the row to `done` without a link and deletes `doc/plans/decision-quorum-and-calibration.adoc` (deliverable 4).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-38-quorum-roles-calibration-and-corrections.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
