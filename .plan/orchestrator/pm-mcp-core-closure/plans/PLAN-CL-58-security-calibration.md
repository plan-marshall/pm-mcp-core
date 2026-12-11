# PLAN-CL-58: The security audit calibration: severity caps, the threat-model and history facts, and the removed security guards

epic: pm-mcp-core-closure
workstream: WS-09-finalize-and-merge
lane: runbook
package: security-audit-and-code-scanning (Task 3)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20. (R10: every claim is proved by a test that fails first; R13: no `format_version` changes; R14: `core.store` change; R15: `pm-workflow` code.)

Plan parameters:

- R06 developer documentation: `pm-workflow/doc/developer/workflow-verify.adoc` (the declaration bounds), `pm-workflow/doc/developer/workflow-finalize.adoc`, `pm-core/doc/developer/core-findings.adoc`, `pm-core/doc/developer/core-spi.adoc` (deliverable 3's reader port, F-21); ADR directories `pm-workflow/doc/adr/workflow-verify/`, `workflow-finalize/` and `pm-core/doc/adr/core-findings/` (next free number at outline time, R11).
- R12 log message holder: `WorkflowLogMessages` or `CoreLogMessages`, next free identifier of its level, and `doc/LogMessages.adoc` [append]; a record only where a deliverable needs one.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-lombok`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The security audit is a model's review whose findings are never waivable, so an inflated severity costs a loop-back and a finding without a path to it costs a fix of nothing. The server therefore caps each finding's severity from facts it checks, gives the review the team's threat model and the project's own security history, and files a guard that an earlier security fix added and the plan removed as a blocking finding only a restoring `FIX` resolves. At `820d9a5c` none of this exists: the finding record has no security members (`PLAN-CL-51` adds them) and no cap, fact or removal rule is built. This plan builds the calibration as pure, tested logic over the finding members of `PLAN-CL-51` and the finding-type member of `PLAN-CL-52`, and adds the "only `FIX`" rule of a removed guard to `PLAN-CL-51`'s disposition seam. It builds no security-audit task text, no removed-guard detector and no code-scanning provider.

## Provenance

- `security-audit-and-code-scanning` Task 3 (the security audit calibration): evidence level and severity caps (deliverable 1), threat model (deliverable 2), security history (deliverable 3), removed security guards (deliverable 4). Tasks 1 and 2 (the record's security members, located grounding) are `PLAN-CL-51`'s; Task 4 (the `github-code-scanning` provider) is `PLAN-PV-06`'s.
- `PM-WATCH-PHASE-121` (the caps never raise and never reach a tool's severity): deliverable 1.
- Owed outside: the security-audit task's text and its facts' rendering, the removed-guard detector of the self-review surfacer (`domain-extensions` § Removed Guards: a surfacer of the domain extension, not this repository's engine), the shipped value of `security_severity_caps` in the unit `phase-6-finalize.pmwf`: `plan-marshall-mcp`; the git blame at the plan's base commit: `PLAN-PV-01` D4 builds `git.blame` (Waits outside), and the adapter of deliverable 4's blame port over it is owed to `plan-marshall-mcp` (F-21); the adapter of deliverable 3's archive reader port, where it cannot be built in `pm-core`: `plan-marshall-mcp` (F-21).

## Deliverables

Four deliverables, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **The severity caps and the evidence level at filing (tests first, R10).** (a) Verify first: read Phase Workflows § Security Audit Calibration (items 2 and 3), the finding record with the members of `PLAN-CL-51` (`submitted_severity`, `security` with `attacker_position`, `privileges_required`, `evidence_level`, `cap_rule`; say in the note whether it has landed), `DeclarationBounds` and its declaration kinds, Workflow DSL § Unit Declarations, `PM-WATCH-PHASE-121`. (b) `SecurityCalibration.calibrate(finding, caps, planBuildJobs)`: `test_reproduced` is accepted only when `evidence.ref` names a build job of the plan's run whose failing test reproduces the weakness, otherwise the server records `reasoned`; the severity becomes the lowest of the submitted severity and every cap whose condition holds, `security.cap_rule` carries the rule of the lowest cap, `submitted_severity` keeps the submitted value; the shipped table (`evidence_level: reasoned` and `privileges_required: low` and `attacker_position: adjacent` or `local` at `major`, `privileges_required: high` and `attacker_position: trusted_operator` at `minor`) is a default of the declaration, not code. The declaration `security_severity_caps` of the unit `phase-6-finalize` is added to the declaration bounds with its compiled bounds: a cap never raises a severity, a condition names only fields and values of the `security` object, a cap is a value of the severity enumeration, and a project's unit may lower, raise or remove a cap within them. A finding of a tool's source keeps its mapped severity. (c) The tests: each cap alone and the lowest of several, the submitted value kept, a cap never raising, `test_reproduced` without a build job of the plan recorded `reasoned`, a bound violated by a unit declaration refused, a tool finding untouched; each failing at `820d9a5c`, with a failing run id. The declaration's value kind is a hypothesis (below); the ADR states the shape chosen.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The threat-model facts (tests first, R10).** (a) Verify first: read Phase Workflows § Security Audit Calibration item 4, Store Schemas § Project Configuration (the team file class of `.marshall/config/`), `ProjectConfigurationStore` or its nearest reader in `core.store` and the task facts' builder of the security audit's task. (b) `ThreatModelFacts.read(checkoutReader)`: when `.marshall/config/threat-model.adoc` is present its content is handed to the task as given (the trust boundaries with entry points, the exposure of each component `exposed`, `internal` or `privileged`, the assets with availability tier `critical`, `standard` or `low`), read from the plan's worktree at `HEAD` through a port and size-bounded; when it is absent the facts state `threat_model: absent`, and a file that is present and cannot be read is named unreadable, never rendered as absent. The server parses nothing of the document. (c) The tests: present, absent, unreadable and oversized, each failing at `820d9a5c` (no class), with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The security history (tests first, R10).** (a) Verify first: read Phase Workflows § Security Audit Calibration item 5, the archive layout and the end-of-plan port of `PLAN-CL-15` (`archive/<plan_id>/`, say in the note where an archived plan's findings are read), the finding record's `resolution`, `file`, `line`, the plan's realized footprint, and `PLAN-CL-41` deliverable 5's per-round record (per charged fix the ids of the findings the round carried and the fix commit; the finding record has no fix-commit member of a resolved finding, `introduced_by` names the fix that introduced one). (b) This deliverable declares its own reader port in `pm-core` (`core.spi`, name at outline; F-21) for the archived plans' findings and `PLAN-CL-41`'s per-round records; its adapter over `PLAN-CL-15`'s archive layout (a hard dependency, so landed) is built here in `pm-core` where that layout lets `pm-core` read both, otherwise it is owed to `plan-marshall-mcp` and said so; until `PLAN-CL-41` has landed the round-record half answers through the port alone (EasyMock in the tests) and is reported as waiting. `SecurityHistory.read(footprintFiles, archiveReader)`: without a model, from the archived plans' `security_audit` findings resolved `fixed` on the files of the plan footprint, each entry carrying summary, file, line, plan and fix commit, the fix commit derived from `PLAN-CL-41`'s per-round record of the round that carried the finding (read through that port; no edge, F-4), newest first, at most `20` with the remainder counted; an archive that cannot be read is named in the facts and never rendered as no history, and a finding whose round record names no fix commit is listed with the commit stated as unknown. (c) The tests: more than twenty entries counted, newest first, only `fixed` on footprint files, the fix commit taken from the round record, an unreadable archive named, an empty history stated as empty; each failing at `820d9a5c`, with a failing run id.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The removed security guards file a blocking finding (tests first, R10) and the statements.** (a) Verify first: read Phase Workflows § Security Audit Calibration item 6, Domain Extensions § Removed Guards, Store Schemas § Findings (type, `blocking`, `resolution`), the finding-type member `PLAN-CL-52` deliverable 3 adds, `DispositionSeam` of `PLAN-CL-51` (say in the note how a refused disposition shows), `PLAN-CL-41` deliverable 5's per-round record (the fix commit of an earlier finding) and `GitOperations`; say in the note whether `PLAN-PV-01` D4's `git.blame` and `PLAN-CL-41` have landed. (b) `SecurityGuardRemoved.file(candidate, blame)`: when the removed lines of a surfacer's removed-guard candidate were added by the fix commit of an earlier security finding (the fix commit derived from `PLAN-CL-41`'s per-round record read through deliverable 3's reader port, the blame at the plan's base commit read through a blame port this plan declares; no edge to `PLAN-CL-41`, F-4), the server files a blocking `self_review` finding instead, writing `security_guard_removed` into `PLAN-CL-52`'s finding-type member (F-3), naming the earlier finding and its plan, with the earlier finding's severity; it is triaged like a security finding, never suppressed and never waivable (`PLAN-CL-56` deliverable 1 refuses a waiver over that type), and only `FIX`, which restores the guard, resolves it: this plan adds that rule to `DispositionSeam`, which refuses any other disposition of that type with `invalid_link_args` naming the finding. Detection of the removed guard itself stays the surfacer's. `core-findings.adoc`, `workflow-finalize.adoc`, the ADRs of the decisions taken, `doc/Traceability.adoc` and `doc/plans/security-audit-and-code-scanning.adoc` state what is built. (c) The tests: a removal of a guard a fix commit added files the finding with the type `security_guard_removed` and the earlier severity, a removal of any other guard files none, `SUPPRESS` and `ACCEPT` refused by `DispositionSeam` with the finding named (the control: a finding of another type keeps its dispositions), `FIX` resolving it, an unreadable blame leaving the candidate unchanged and reported; each failing at `820d9a5c`, with a failing run id. The blame is read through a port (EasyMock in the tests); its adapter over `PLAN-PV-01` D4's `git.blame` is owed to `plan-marshall-mcp` (`pm-workflow` cannot call `GitOperations`; F-21) and listed as owed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1 to D4: each behaviour of the Deliverables' part (c) is shown by a test that fails at `820d9a5c` with a failing run id; a row the code already holds is reported as held.
- Watch: `PM-WATCH-PHASE-121` is deleted where a named test covers its guard, otherwise rewritten to its remainder.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the removed-guard detector, the blame adapter (`plan-marshall-mcp`), the archive reader's adapter where it is not built in `pm-core`, the shipped caps in the unit and the task text are listed as owed.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the finding record's security members and the located grounding (`PLAN-CL-51`), the `github-code-scanning` provider (`PLAN-PV-06`), the surfacer and its removed-guard detector, the archive writer (`PLAN-CL-15`), the barrier's treatment of a security finding as never waivable (`PLAN-CL-56`; this plan only marks the type).
- Owed outside: see Provenance (`plan-marshall-mcp`).
- Operator decisions still owed (R07): none. `git.blame` is built by `PLAN-PV-01` D4 (Orchestrator (2026-12-11, grilling pass)).
- Operator (2026-12-11, grilling pass 2, H18): `PLAN-CL-54` is no longer a prerequisite of this plan; this spec states no use of it.
- Operator (2026-12-11, grilling pass 2, H1): the wait on `PLAN-PV-01` D4 does not hold the emit: deliverable 4 takes the blame as a value through a port, and no code of this plan calls `git.blame` or compiles against a type of that plan.
- Orchestrator (2026-12-11, grilling pass 3, F-3, ~70 %): the finding type is carried by `PLAN-CL-52` deliverable 3's member; this plan is ordered after `PLAN-CL-52` (a prerequisite); Deliverable 4 writes `security_guard_removed` into that member and adds the "only `FIX`" rule for that type to `PLAN-CL-51`'s `DispositionSeam`; `PLAN-CL-56` deliverable 1 refuses a waiver over it.
- Orchestrator (2026-12-11, grilling pass 3, F-4, ~75 %): Deliverables 3 and 4 derive the fix commit of an earlier finding from `PLAN-CL-41` deliverable 5's per-round record, read through the existing archive and blame ports; no edge to `PLAN-CL-41`.
- Orchestrator (2026-12-11, grilling pass 4, F-20, ~85 %): the sequencing prose names no dependency on `PLAN-CL-56`; there is no edge either way (the type is written here, the waiver refused there).
- Orchestrator (2026-12-11, grilling pass 4, F-21, ~80 %): the blame adapter over `PLAN-PV-01` D4's `git.blame` is owed to `plan-marshall-mcp`; deliverable 3 declares its own reader port (in `pm-core`) for the archived findings and the round records, whose adapter is built here in `pm-core` or owed, and deliverable 4 reads the fix commit through it.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- A cap never raises a severity; a tool's severity is never calibrated. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

Read at `d9f4aa11` (`820d9a5c` plus #847); every file cited is identical at `820d9a5c`.

- OBSERVED: the finding record has no `submitted_severity`, `security` or `reading` member at `820d9a5c` (`Finding.java:80-119`); `PLAN-CL-51` adds them, which is why this plan relies on it.
- OBSERVED: the declaration `security_severity_caps` is not in the declaration bounds' schema map (`DeclarationBounds.java`, the `SCHEMAS` map holds the adjudication, replan and method units' declarations).
- OBSERVED: the cap table, the compiled bounds, the threat-model file name and the history's limit of twenty are in `phase-workflows/05-finalize-review-metrics-descriptor.adoc:415-441`.
- OBSERVED: `GitOperations` offers no blame operation at `820d9a5c`; `PLAN-PV-01` D4 builds `git.blame`; no code of the calibration exists in `pm-*/src/main`.
- HYPOTHESIS: a cap table is a list of condition-and-severity rows, which the declaration kinds of `DeclarationBounds` (integer ranges, enumerations) cannot hold as a value; verify first, and if so a table value kind is added to the bounds within their closed shape and stated in the ADR.
- OBSERVED (2026-12-11 at `5e1cef34e`): the finding record carries no fix commit of a resolved finding (`introduced_by.commit_sha` names the fix that introduced a finding, `finding-record.schema.json:85-95`); `PLAN-CL-41` deliverable 5 adds the per-round record with the carried finding ids and the fix commit.
- HYPOTHESIS: the archived findings of a plan are readable through the layout `PLAN-CL-15` fixes, so the adapter of deliverable 3's reader port can be built in `pm-core`; verify first, and if that plan leaves the findings out of the archive the adapter is owed to `plan-marshall-mcp` (the history reads the port either way, F-21).

## Expected Surface

- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/SecurityCalibration.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/verify/DeclarationBounds.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/ThreatModelFacts.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/SecurityHistory.java` (new)
- `pm-workflow/src/main/java/de/planmarshall/workflow/finalize/SecurityGuardRemoved.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/SecurityCalibrationTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/verify/DeclarationBoundsTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/ThreatModelFactsTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/SecurityHistoryTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/finalize/SecurityGuardRemovedTest.java` (new)
- `pm-workflow/src/test/java/de/planmarshall/workflow/testing/generators/WorkflowGenerators.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/ArchivedFindingsReader.java` (new, name at outline; deliverable 3's reader port of the archived findings and round records, F-21)
- `pm-core/src/main/java/de/planmarshall/core/store/ArchivedFindingsStoreReader.java` (new, name at outline; its adapter over `PLAN-CL-15`'s layout, only if it can be built in `pm-core`)
- `pm-core/src/test/java/de/planmarshall/core/store/ArchivedFindingsStoreReaderTest.java` (new, with the adapter)
- `pm-core/doc/developer/core-spi.adoc` (the reader port)
- `pm-core/src/main/java/de/planmarshall/core/findings/DispositionSeam.java` (`PLAN-CL-51`'s; the "only `FIX`" rule of `security_guard_removed`, F-3)
- `pm-core/src/test/java/de/planmarshall/core/findings/DispositionSeamTest.java`
- `pm-workflow/doc/developer/workflow-verify.adoc`
- `pm-workflow/doc/developer/workflow-finalize.adoc`
- `pm-core/doc/developer/core-findings.adoc`
- `pm-workflow/doc/adr/workflow-verify/NNN-the-security-caps-are-a-declaration-table.adoc` (new; number at outline, R11)
- `pm-workflow/doc/adr/workflow-finalize/NNN-the-removed-guard-finding-reads-a-blame-port.adoc` (new; number at outline, R11)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/security-audit-and-code-scanning.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- `doc/LogMessages.adoc` [append]
- Read only: `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`, `doc/specification/domain-extensions/05-recipes-and-extension-points.adoc`, `doc/specification/store-schemas/03-findings-and-review-records.adoc`.

## Dependencies and Sequencing

- Depends on: PLAN-CL-51, PLAN-CL-15, PLAN-CL-52
- Waits outside this epic: PLAN-PV-01 D4 (deliverable 4, `git.blame` at the base commit, for the removed-guard rule); it does not hold the emit (H1): `SecurityGuardRemoved.file(candidate, blame)` takes the blame as a value through a port (`pm-workflow` cannot call `GitOperations`), and the blame adapter is reported as owed until that plan has landed.
- Sequencing: deliverable 1 first (the finding members of `PLAN-CL-51` are consumed there); 2 and 3 are independent of each other; 4 last, because it needs the disposition seam of `PLAN-CL-51`, the finding-type member of `PLAN-CL-52` and deliverable 3's reader port. This plan has no edge to `PLAN-CL-56` (F-20): the type is written here and `PLAN-CL-56` deliverable 1 refuses a waiver over it, reading it as a value; neither plan waits for the other.
- `PLAN-CL-41` (the per-round record with the fix commit) is read through deliverable 3's own reader port with no edge (F-4, F-21); until it has landed, the round-record half answers through the port alone and is reported as waiting.
- Overlaps: `DeclarationBounds` with `PLAN-CL-40` and `-44` (declaration bounds of other units); `DispositionSeam` and its test with `PLAN-CL-51` (ordered by the edge); `core-findings.adoc` with `PLAN-CL-51`, `-54`, `-56`; `workflow-finalize.adoc` with `PLAN-CL-54` to `-57`. The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-58-security-calibration.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
