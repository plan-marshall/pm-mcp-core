# PLAN-CL-85: The fix balance: which fix introduced a finding, what each round cleared and introduced, the size of the fixes, and their place in the completion report

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
lane: runbook
package: none (new work; operator decision G2 of 2026-12-11. No package of `doc/plans/` owns the fix attribution or the fix size: `remediation-units.adoc` says that `PM-WATCH-PHASE-116` and `-126` "stay as they are" and are no part of its seam)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-85-fix-balance.md` and is queued as one row file, `queue/PLAN-CL-85.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first. R12: a log record only where a deliverable needs one. R13: the change-ledger schema is changed in place at format version 1. R14: `core.store` code. R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-store.adoc` (the commit row of a fix), `pm-core/doc/developer/core-findings.adoc` (the attribution and the balance) and `pm-workflow/doc/developer/workflow-report.adoc` (the section of the completion report; created by PLAN-CL-21). ADR directories: `pm-core/doc/adr/core-store/`, `pm-core/doc/adr/core-findings/` and `pm-workflow/doc/adr/workflow-report/`, each at the next free number at outline time (R11). Layout: workstream WS-05.
- R12 log message holder: `CoreLogMessages` for `pm-core` and `WorkflowLogMessages` for `pm-workflow`, each at the next free identifier of its level, and only if a deliverable logs.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

A fix can introduce findings as well as clear them, and nothing records which. The specification asks the server for four things. At filing, it attributes a located finding to the latest remediation fix whose changed lines, mapped forward to the finding's `raised_at_head`, contain the finding's line (`introduced_by`). Per remediation round, it counts what the round's fix cleared and what it introduced, and flags a round that introduced more than it cleared as `net_worse`. It reads the size of each fix and of the whole change from git. And it shows all of this in the facts of the next decision task of the same policy unit, in the landing record and in the completion report, where a change that grew through its fixes is visible even when every round cleared more than it introduced. At `5e1cef34` the record has the member `introduced_by` and nothing writes it. The change ledger cannot tell a fix commit from any other commit, and nothing counts or sizes a fix. This plan builds that logic in `pm-core` and puts the result into the completion report of PLAN-CL-21 and the decision facts of PLAN-CL-41. It reads git through a port that it tests with EasyMock (operator decision G4) and whose adapter is the assembly's. The figures decide nothing: no gate, budget or re-planning trigger reads them.

## Provenance

- Operator decision G2 of 2026-12-11 (`restructure/decisions-2026-12-10.md`, § Operator answers of 2026-12-11 (grilling pass)): the fix balance is built, builds on PLAN-CL-21 and PLAN-CL-41, and waits outside on PLAN-PV-09 (diff hunks). The closing-register entry is closed as "folded into PLAN-CL-85". Operator decision G4 (same section): a seam that is only called is a port tested with EasyMock, not a hard edge.
- Earlier deferrals this plan takes over: PLAN-CL-21 left the fix balance not built because "it needs fix-attribution records that no plan of the register builds" (`plans/PLAN-CL-21-operator-report-read-and-completion.md:57`). PLAN-CL-83 hands it here (`plans/PLAN-CL-83-phase-5-execute-remainder.md:33`, `:70`). PLAN-CL-51 leaves `introduced_by` and `PM-WATCH-PHASE-116`/`-126` out of its seam (`plans/PLAN-CL-51-findings-seam-and-security-members.md:64`).
- Specification: Store Schemas § Fix Attribution and § Fix Size (`doc/specification/store-schemas/03-findings-and-review-records.adoc:106-107`); Phase Workflows § Landing Envelope, *Fix Balance* (`doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc:157`); the change-ledger commit rows (`doc/specification/store-schemas/04-epic-and-change-ledger.adoc:165`). Watch: `PM-WATCH-PHASE-116` (`doc/implementation-watch/phase-workflows.adoc:1705-1718`) and `PM-WATCH-PHASE-126` (`:1853-1866`). Requirement `PM-WF-7`.
- Deliverable 1 is the fix commit in the change ledger. Deliverable 2 is the attribution at filing. Deliverable 3 is the per-round balance and the size. Deliverable 4 carries the result into the completion report and the decision facts. Deliverable 5 is the statements.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each one first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **A fix commit names its remediation class and round in the change ledger (tests first, R10, R13, R14).** (a) Verify first. Read the change-ledger commit rows (`store-schemas/04-epic-and-change-ledger.adoc:165`), `ChangeLedgerRecord` (`ChangeOrigin` has `plan_change` and `quality_gate_autofix` only, `ChangeLedgerRecord.java:162-166`), `change-ledger-record.schema.json`, `ChangeLedgerSchemaParityTest`, and the round counting that PLAN-CL-41 landed (`LoopBackBudget`, `policy_counters`). Say in the progress note three things: how a round is numbered (HYPOTHESIS: the class's `fixes` charge in `policy_counters` at the fix); whether any production class appends a `commit` row at the head (none at `5e1cef34`); and whether PLAN-CL-41 records which findings a round carried. (b) The `commit` row of a remediation fix carries the new `change_origin` value `remediation_fix` and a member `remediation` of the shape `{remediation_class, round}`. The shape is the `introduced_by` of `finding-record.schema.json:85` without its `commit_sha`, which is the row's own. The member is required with that origin and absent with every other. The schema, the record, its builder and the codec change in place at format version 1. A reader lists the plan's fix commits in ledger order. A rebase that replays a fix commit appends a new row for the new commit, and the reader takes the latest row per class and round. A recorded commit that no longer resolves is reported as such, never dropped. The append at the commit site of a fix is not built here: if no production class appends `commit` rows at the head, the landing names that writer as unplaced. (c) The tests: a fix commit row round-trips with its class and round; `remediation` with another origin, and `remediation_fix` without `remediation`, are refused; the reader orders the fix commits and keeps the latest row of a replayed round; a row of `plan_change` is not a fix. The schema parity holds. Each test fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The fix attribution at filing: `introduced_by` (tests first, R10).** (a) Verify first. Read § Fix Attribution, `PM-WATCH-PHASE-116`, `Finding.IntroducedBy` (`Finding.java:214-227`), PLAN-CL-51's filing path as landed (`FindingGrounding` and its port `CommitFileReader` in `core.findings`, and `FindingLedger` in `core.store`), and the result type of PLAN-PV-09's `git.diff` (the hunks `(old_start, old_count, new_start, new_count)` with no context) if PLAN-PV-09 has landed. Say in the progress note where the attribution is called at filing. (b) A port in `core.findings` reads what the attribution needs from git: the hunks of a path between two revisions, and whether a fix commit is an ancestor of a revision (through the merge base of PLAN-PV-01). The port has no adapter here; the assembly wires it to the contract. `FixAttribution` takes a located finding (its `file_path`, `line` and `raised_at_head`) and the plan's fix commits from deliverable 1. It considers the fixes that are ancestors of `raised_at_head`. For each such fix, the lines it changed are those on the new side of its hunks against its parent. They are mapped forward through the hunks between the fix and `raised_at_head`: a line after a hunk shifts by the hunk's net count, and a line inside a later hunk is no longer the fix's. The finding takes as `introduced_by` the latest fix whose mapped lines contain its line, and `null` when none does. A finding with no `file_path` or no `line` is not attributed. The filing path of PLAN-CL-51 calls it, and its result is written with the record. (c) The tests, through the port mocked with EasyMock: the guard of `PM-WATCH-PHASE-116` (a finding on a line that round 1 changed and a later commit moved records round 1); a line changed by two fixes takes the later one; a fix after `raised_at_head` is not considered; a line inside a later commit's hunk is no longer attributed; and the matched controls, a finding on an untouched line with `introduced_by: null` and an unlocated finding. Each test fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The balance per round and the size of the fixes (tests first, R10).** (a) Verify first. Read § Fix Attribution (the per-round figures), § Fix Size, the *Fix Balance* member of the landing envelope (`05-finalize-review-metrics-descriptor.adoc:157`) and `PM-WATCH-PHASE-126`. Say in the progress note where the specification stores the per-round figures. It names no store, so this plan derives them on read and stores no second copy (the workstream charter). (b) `FixBalance` derives on read, from the findings ledger, the fix commits of deliverable 1 and the port of deliverable 2. It gives one row per class and round with a landed fix commit: `remediation_class`, `round`, `commit_sha`, `findings_cleared`, `findings_introduced`, `net_worse` (introduced greater than cleared), `lines_added` and `lines_removed`. `findings_introduced` counts the findings whose `introduced_by` names the round. `findings_cleared` counts the findings the round's fix resolved `fixed`, taken from the round's carried findings as PLAN-CL-41 records them. If no record says which round's fix resolved a finding, the figure is `unknown` and the gap is reported. It is never `0`. Beside the rows come `size_before_fix` (merge base to the parent of the first fix commit), `size_at_landing` (merge base to the landed `HEAD`) and `binary_files`. A binary file counts no lines and is named. A figure that could not be read (an unresolvable commit, a failed port read) is `unknown`, never `0`. A round with no landed commit has no row. A plan with no fix has an explicit empty list and equal sizes. (c) The tests: two rounds with cleared and introduced figures, one of them `net_worse`; a round without a landed commit having no row; the guard of `PM-WATCH-PHASE-126` with a replaying rebase (the rows name the current commits, and the sizes count only the plan's own lines); an unreadable commit giving `unknown`; a binary file named with no lines; a plan with no fix giving the empty list and equal sizes. Each test fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The balance in the completion report and in the next decision task's facts (tests first, R10, R15).** (a) Verify first. Read PLAN-CL-21's `PlanCompletionReport` as landed (`workflow.report`) and the facts PLAN-CL-41's decide and choose render for a decision task of a policy unit (`workflow.engine`), and say in the progress note where each figure is added. (b) The completion report of an ended plan gains its Fix Balance section: the rows of deliverable 3, the two sizes and the binary files, with `net_worse` rounds named, an explicit empty section when no fix landed, and `unknown` shown as `unknown`. It is built from the same derivation, so an archived plan shows the same section. The facts of the next decision task of the same policy unit carry the round's cleared and introduced figures and the sizes, with the sentence the specification asks for: attribution states a location, not a cause. No guard, budget or trigger reads any of them. (c) The tests: a report with two rounds, one `net_worse`; a report with no fix; an archived plan giving the same section; the decision facts naming the previous round's figures; and the matched control of `PM-WATCH-PHASE-126`, in which the same plan with fixes ten times as large takes the same transitions. Each test fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The statements (R05, R06).** The developer guide sections of `core-store`, `core-findings` and `workflow-report`. One ADR per design decision: the fix commit as a change-ledger origin with its round; the attribution through a port mocked in tests; the per-round figures derived on read with `unknown` for a cleared count with no record. The condensed § Fix Attribution and § Fix Size, and the commit rows of `04-epic-and-change-ledger.adoc`, which gain the `remediation_fix` origin. The block included at `:162` is the schema file itself. Every anchor stays. `PM-WATCH-PHASE-116` and `-126` are deleted where a named test covers their guard and otherwise rewritten to their remainder (the landing envelope's member and the adapter of the port, both owed outside). The `doc/Traceability.adoc` lines of `PM-WF-7`.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:**
- Re-read first at the head of `main` (the staging read `5e1cef34`, 2026-12-11); drop what a merge since then settled and name the commit.
- D1: a fix commit row carries its class and round, and the reader keeps the latest row of a replayed round, shown by tests that fail at `5e1cef34`.
- D2: the guard and the matched controls of `PM-WATCH-PHASE-116` hold through the mocked port, shown by tests that fail at `5e1cef34`.
- D3: the guard and the matched controls of `PM-WATCH-PHASE-126` hold. No figure that could not be read is `0`.
- D4: the completion report and the decision facts show the balance, and a test shows that no transition reads it.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form. The port is tested with EasyMock only, so what only the real `git.diff` can show (the hunks of a real fix) is listed as owed to the assembly's adapter. A `findings_cleared` with no source record is reported as `unknown` and as a gap, never as built.
- Build: `verify -Ppre-commit`, `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green. The rewrites of `verify -Ppre-commit` are reviewed and committed, a rewrite of a file that is not this plan's goes in its own commit, and the gate's canonical shape is not undone. The full `verify` exceeds 1,500 s on this host, so use targeted `-Dtest` and per-module runs (`test -pl pm-core -am`, `test -pl pm-workflow -am`) with `--timeout`.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings: issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or the operator has selected every remaining finding's key for dismissal. The quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** the git operations themselves (PLAN-PV-09 `git.diff`, PLAN-PV-01 `git.merge-base`); the findings filing seam and its grounding (PLAN-CL-51); the remediation units, their rounds and budgets (PLAN-CL-41); the completion report's other sections (PLAN-CL-21, PLAN-CL-50); the `findings_self_seeded` counts of the Q-Gate rounds and loop-back iterations (`PM-WATCH-PHASE-12`), which read `introduced_by` and belong to the plans that count those rounds; the size of a change at one capture (`ChangeSize`, read only).
- **Placement is forced by the dependency rules.** The attribution and the balance need the findings ledger and the change ledger, so they live in `pm-core` (`core.findings`). The report section and the decision facts live in `pm-workflow`, where their owners are. Git is reached only through the port, because neither module may depend on `pm-provider-git` or JGit.
- **Owed outside (R24).** To `plan-marshall/plan-marshall-mcp`: the adapter of the port onto `git.diff` and `git.merge-base`, and the wiring at filing; the landing envelope's `fix_balance[]`, `size_before_fix` and `size_at_landing` (the closed schema `landing-envelope.json` and `emit-landing` are not in this repository: `landing-record.schema.json` only references it by `$id`); and the unit text that commits a remediation fix with its class and round. To `plan-marshall/pm-mcp-clients`: the rendering of the section.
- **Operator decisions still owed (R07):** none. The member that marks a fix commit is the one reading that changes no other file set, because the specification reads the fix commits from `change-ledger.jsonl` and the ledger has no other place to name them. The ADR records it.
- **ADR rule:** the next free number of each ADR directory at outline time and again before finalize (R11); never assume a number.
- Quality must not fall, and no assertion is weakened. Doubles are EasyMock; no new hand-written double. No dependency or plugin is added; `pom.xml` is not edited. `change-ledger-record.schema.json` changes in place at format version 1 (R13). Every other shipped `.schema.json` and `.properties` stays byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Where the project analyses its pull requests with Sonar, read the analysis over plain HTTP (`pullRequest=N`, never `branch=<feature>`). An open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `5e1cef34` (origin/main, 2026-12-11).

- OBSERVED: `finding-record.schema.json:85` declares `introduced_by` `{remediation_class, round, commit_sha}`, and `Finding` carries it as `IntroducedBy` (`Finding.java:97`, `:214-227`) beside `raisedAtHead` (`:107`). No class of `pm-*/src/main` writes it, and none names `findings_cleared`, `findings_introduced`, `fix_balance`, `net_worse`, `lines_added`, `size_before_fix` or `size_at_landing`.
- OBSERVED: `ChangeLedgerRecord.ChangeOrigin` has `PLAN_CHANGE` and `QUALITY_GATE_AUTOFIX` only (`ChangeLedgerRecord.java:162-166`). The record has no member that names a remediation class or round. No production class outside `core.store` refers to `ChangeLedger`.
- OBSERVED: the finding record's `evidence` holds `class`, `ref` and `claim_refuted` (`finding-record.schema.json:124-134`). No member names the commit or round whose fix resolved a finding `fixed`.
- OBSERVED: the specification reads the fix commits from `change-ledger.jsonl` and maps them "forward to the finding's `raised_at_head`" (`store-schemas/03-findings-and-review-records.adoc:106`). It names the landing envelope's `fix_balance[]` (`phase-workflows/05-finalize-review-metrics-descriptor.adoc:157`), and it names no store for the per-round figures.
- OBSERVED: `landing-record.schema.json` references the envelope by `$id` (`https://cuioss.de/plan-marshall-mcp/schemas/landing-envelope.json`). No envelope schema file exists in this repository.
- OBSERVED: `GitOperations` has no diff and no merge base (`GitOperations.java:35-163`). PLAN-PV-09 (diff) and PLAN-PV-01 (merge base) are `staged` in `pm-mcp-core-providers`.
- OBSERVED: PLAN-CL-41 builds on PLAN-CL-51 (`plans/PLAN-CL-41-remediation-units.md`, Dependencies). Once PLAN-CL-41 has landed, the filing path of PLAN-CL-51 (`FindingGrounding`, `CommitFileReader`, `FindingLedger`) exists.
- HYPOTHESIS: a round's number is the class's `fixes` charge in `policy_counters` at the time of its fix, as PLAN-CL-41 counts it. Verify first (deliverable 1).
- HYPOTHESIS: PLAN-CL-41 records which findings a round carried, so `findings_cleared` is derivable. Verify first (deliverable 3). If it does not, the figure is `unknown` and the gap is reported.
- HYPOTHESIS: the decide and choose facts of PLAN-CL-41 are a typed value that this plan can extend with the previous round's figures. Verify first (deliverable 4).
- Verify-first clause: the outline re-reads each point at the head of `main` before it scopes. A point that a merge since then settled is dropped, with the commit named. A refutation loops back to re-scope.

## Expected Surface

Declared by file. Exact names of new types are settled at the outline.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerRecord.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/ChangeLedgerCodec.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/change-ledger-record.schema.json`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerCommitRowTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerSchemaParityTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/ChangeLedgerRecordBuilderContractTest.java`
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/FixCommits.java` (new; the reader of the fix commits)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/findings/FixDiffReader.java` (new; the port)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/findings/FixAttribution.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/findings/FixBalance.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/findings/FindingGrounding.java` (PLAN-CL-51's; the call at filing)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/findings/FixAttributionTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/findings/FixBalanceTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java` [append]
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/report/PlanCompletionReport.java` (PLAN-CL-21's)
- HYPOTHESIS: `pm-workflow/src/test/java/de/planmarshall/workflow/report/PlanCompletionReportTest.java` (PLAN-CL-21's)
- HYPOTHESIS: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/RemediationOffer.java` (PLAN-CL-41's; the decision facts, name at the outline)
- OBSERVED: `doc/specification/store-schemas/03-findings-and-review-records.adoc`
- OBSERVED: `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- OBSERVED: `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`
- OBSERVED: `doc/implementation-watch/phase-workflows.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]

Not surface (R19): the developer guides `core-store.adoc`, `core-findings.adoc` and `workflow-report.adoc` and their ADR directories (additive sections of existing packages); `ChangeSize.java`, `Finding.java` and `finding-record.schema.json` (read only); `GitOperations.java` (PLAN-PV-09's and PLAN-PV-01's); `pom.xml`; `doc/plans/README.adoc`. No test reads the three specification parts at `5e1cef34` (R10, searched in `pm-*/src/test`); `change-ledger-record.schema.json` is included at `04-epic-and-change-ledger.adoc:162` and read by `ChangeLedgerSchemaParityTest`, so the two change together.

## Dependencies and Sequencing

- Depends on: PLAN-CL-21, PLAN-CL-41
- Waits outside this epic: PLAN-PV-09 (diff hunks)
- PLAN-PV-09 settles the shape of the port's hunk read (deliverables 2 and 3). The port is mocked in the tests (G4), so the wait is for the shape and not for the behaviour. The merge base of PLAN-PV-01 is read through the same port; its result shape is fixed by its spec, so it is no wait. Deliverables 1 and 4 need neither.
- PLAN-CL-51 is reached through PLAN-CL-41, which builds on it.
- Overlaps: `ChangeLedgerRecord.java`, `ChangeLedgerCodec.java` and `change-ledger-record.schema.json` with the other specs that declare the change-ledger record or its schema (PLAN-CL-47, PLAN-CL-57 and PLAN-CL-83 of this epic, PLAN-AR-09 and PLAN-AR-11 of `pm-mcp-core-architecture`); `FindingGrounding.java` with PLAN-CL-51 (which precedes); `PlanCompletionReport.java` with PLAN-CL-50 (which extends the same view); `RemediationOffer.java` with PLAN-CL-41 (which precedes) and PLAN-CL-43; `phase-workflows.adoc` (watch) with most plans of the epic. The gate decides at emit, and the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-85-fix-balance.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
