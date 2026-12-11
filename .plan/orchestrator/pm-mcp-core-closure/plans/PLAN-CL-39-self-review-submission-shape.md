# PLAN-CL-39: The self-review's submission in its specified shape

epic: pm-mcp-core-closure
workstream: WS-07-planning-phases-lanes-replanning
lane: runbook
package: self-review-submission-shape (Task 1)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R13, R19, R20. (R10: the new shape is proved by tests that fail first; R11: the ADR that supersedes `core-spi/004` is numbered against `origin/main`.)

Plan parameters:

- R06 developer documentation: `pm-core/doc/developer/core-spi.adoc` (the section on `SelfReviewSubmission`, near l. 530) and the ADR directory `pm-core/doc/adr/core-spi/` (next free number at outline time, R11).
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `junit-core` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

The specification now fixes the submission of the `review-requirement` task as three parameters: `criteria` (one item per criterion), `unclaimed` (required, may be empty) and `conflicts` (optional); the older shape, one result per constraint, non-goal and decision beside the criteria, is gone from it. The code still builds the older shape. This plan replaces `SelfReviewSubmission` with the specified one and removes the per-item result lists and everything that served them. It builds no change map and no Criterion Evidence Check.

## Provenance

- `self-review-submission-shape` Task 1: deliverable 1 (the package's only task; the package file loses it).
- `phase-sub-workflows` Task 10 (the self-review results per constraint, non-goal and decision): obsolete, contradicted by this package; dropped here and marked obsolete by `PLAN-CL-01`.
- `PLAN-V2-280 D2` (the self-review judges each own call): not this plan; its half "the submission has `conflicts`" is deliverable 1, the judging is `PLAN-CL-50`.
- Owed outside: the guidance of the `review-requirement` role skill and the corpus fixtures of `PM-WATCH-PHASE-112`: `plan-marshall-mcp`.

## Deliverables

One deliverable, one commit per concern. It re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message.

1. **The submission of `review-requirement` as `criteria`, `unclaimed` and `conflicts` (tests first, R10), with its statements.** (a) Verify first: read `SelfReviewSubmission`, `SelfReviewSubmissionTest`, `IntentRecord.holds`, `Severity`, the specification table (`phase-workflows/05-finalize-review-metrics-descriptor.adoc`, section `#self-review-submission`) and watch item `PM-WATCH-PHASE-112`; say in the note which of the three parameters' members the specification fixes (`id`, `result` with `evidence` or `reason`; `file` and the effect of an unclaimed behaviour; `item`, `against` with file and line, `severity`) and where an own call is named as a conflict item (the plan's own-call records do not exist before `PLAN-CL-48`; until then an item that is no `CN`, `NG` or `DC` of the intent record is refused as one the records do not hold). (b) `SelfReviewSubmission` carries the three parameters. `criteria` holds one item per criterion `AC-<n>`: `met` with its evidence, `unmet`, or `not_verified` with a `reason` (`two_readings` names both readings); a criterion omitted, judged twice or unknown is refused. `unclaimed` is required: absent is refused, empty states that the review found none. `conflicts` is optional: absent or empty states that it found none; each item names a record the plan holds (`CN`, `NG`, `DC`), `against` and a `severity` of the findings' enumeration, and an `item` the records do not hold is refused. Every refusal is `invalid_link_args` with the item named in `rejected.detail`. The result lists per constraint, non-goal and decision, `Round`, the per-kind verdict table and their tests are removed with the code that read them. (c) The tests: one row per row of the specification table, each refusal with the item named; a submission without `conflicts` accepted as none found; a conflict naming an item the records do not hold refused; an unclaimed behaviour that deletes data or changes a default carries the severity of its effect (the guard of `PM-WATCH-PHASE-112`); no test or type left of the removed result lists — each of the new rows fails at `820d9a5c` (the type has no `unclaimed` and no `conflicts`). (d) The statements, written with the code: `core-spi.adoc` describes the new shape; ADR `core-spi/004` is superseded by one new ADR (next free number, R11) that says why constraints are now judged through `conflicts`; `doc/Traceability.adoc` (the row that names `SelfReviewSubmission`) and `doc/implementation-watch/phase-workflows.adoc` (`PM-WATCH-PHASE-112` kept, its guard now covered by the named test) are updated; the package row and file are removed.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`, which is `820d9a5c` plus #847; #847 touches only the epic-header files of `core.store`; drop what a merge since then settled and name the commit).
- D1: each row of the specification table is shown by a test that fails at `820d9a5c` with a failing run id; no `ItemKind`, `Verdict`, `Round` or `Status` of the removed shape is left, and `SelfReviewSubmissionTest` holds no assertion of them. "A row that the old type already refused the same way" is reported as held, not as new.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; the own-call item of `conflicts` is reported as refused-unknown until `PLAN-CL-48` records own calls.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- Out of scope: the change map and the removed coordinates (they are items of the sanity check's `dependencies` step; `PLAN-CL-49`, `PLAN-CL-57`), the Criterion Evidence Check, the judging of own calls (`PLAN-CL-50`), the facts of `review-requirement` and the simplify review.
- Owed outside: the role skill text of `review-requirement` and the corpus fixtures of `PM-WATCH-PHASE-112`: `plan-marshall-mcp`. The route that receives the submission: `plan-marshall-mcp`.
- Operator decisions still owed (R07): none. The new type has no caller in this repository besides its test, so the decision to keep or drop `ItemResult` in a form other than the specified one is not open.
- ADR rule: the next free number of `pm-core/doc/adr/core-spi/` at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. Shipped `.schema.json` and `.properties` files stay byte-stable. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit or dismissed with a stated reason `{issue-key}: {reason}` through `plan-marshall:workflow-integration-sonar:sonar_rest transition`; a dismissal the run cannot transmit is a blocker.

## Claim Labels

- OBSERVED: `SelfReviewSubmission` is the older shape: `record SelfReviewSubmission(List<ItemResult> results)` (`SelfReviewSubmission.java:37`), the enums `ItemKind` (`:40`) and `Verdict` (`:52`), `Round` with `status()` (`:122`) and `validate(submission, intentRecord)` (`:207`); no member `unclaimed` or `conflicts` exists in the file.
- OBSERVED: the specification's table has three parameters `criteria`, `unclaimed`, `conflicts` (`05-finalize-review-metrics-descriptor.adoc:265-273`); `PM-WATCH-PHASE-112` is at `implementation-watch/phase-workflows.adoc:1626`.
- OBSERVED: `SelfReviewSubmission` has no caller outside its test and the documents (`git grep` of `pm-*/src` finds only `SelfReviewSubmission.java` and `SelfReviewSubmissionTest.java`); `doc/Traceability.adoc:803` and `core-spi.adoc:530` name it; ADR `core-spi/004` records the older shape.
- OBSERVED: no plan-own-call record exists at `820d9a5c` (`workflow/decision` holds `package-info.java` only), so a conflict item that names an own call has nothing to be checked against.
- HYPOTHESIS: the identifier grammar of an own call as a conflict item is fixed by the specification of the own-call record; verify first at the outline, otherwise the item is refused unknown and the gap is listed as owed to `PLAN-CL-48`/`PLAN-CL-50`.

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/spi/validation/SelfReviewSubmission.java`
- `pm-core/src/test/java/de/planmarshall/core/spi/validation/SelfReviewSubmissionTest.java`
- `pm-core/src/test/java/de/planmarshall/core/spi/validation/ValidationFixtures.java`
- `pm-core/doc/developer/core-spi.adoc`
- `pm-core/doc/adr/core-spi/NNN-the-self-review-submission-states-conflicts-beside-criteria.adoc` (new; number at outline, R11)
- `pm-core/doc/adr/core-spi/004-the-self-review-judges-constraints-beside-criteria.adoc` (status line only: superseded)
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/plans/self-review-submission-shape.adoc`
- `doc/plans/README.adoc` [append]
- `doc/Traceability.adoc` [append]
- Read only: `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`, `pm-core/src/main/java/de/planmarshall/core/store/IntentRecord.java`, `pm-core/src/main/java/de/planmarshall/core/findings/Severity.java`.

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- `PLAN-CL-50` waits on this plan (it judges own calls through `conflicts`). `PLAN-CL-01` marks `phase-sub-workflows` Task 10 obsolete, which touches the same README rows; the later plan merges `main` first. No overlap with the other plans of `WS-07`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-39-self-review-submission-shape.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
