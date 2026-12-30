envelope_version=1
sender_type=plan
sender_id=rb-se-04-the-validator-is-split-into-checks
epic=pm-mcp-core-shared-engine
kind=landing
created=2026-12-30T09:00:09Z

```landing-facts
schema=landing-facts/1
plan_id=rb-se-04-the-validator-is-split-into-checks
epic=pm-mcp-core-shared-engine
pr=#1353
merge_state=merged
cleanup_owed=false
deliverables_total=3
deliverables_done=3
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2361
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=3
review_body_findings_handled=3
sonar_open_new_issues=0
```

# Landing: PLAN-SE-04, the validator is split into checks

Pull request #1353, merge commit `729a6150d`, 96 files. Worktree removed, branch pruned, main checkout on `main` at the
merge commit.

## Standing rules

`pm-mcp-core-closure/standing-rules.md`, revision s6 (2026-12-22): R02, R05, R06, R07, R08, R10, R11, R13, R15, R18,
R19, R20.

## Deliverables

1. Golden files pin each finding (`f10d907df`): eight files below `pm-workflow/src/test/resources/verify/golden/`, three
   golden tests (`VerifierGoldenTest`, `UnitGoldenTest`, `ComposedVersionsGoldenTest`). No commit after `f10d907df`
   changed a golden file (`git log f10d907df..HEAD -- '*.golden'` is empty).
2. One class for each rule, the general part apart from the plan part (`5fff58585`, ADR workflow-verify/057): 19 checks
   in `verify.check` and the adapter `ConfigReachabilityCheck`; `WorkflowValidator` runs the list in the old order.
   `RuleChecksTest` derives the rules from `VerificationRule` and finds each one implemented.
3. The verifier names no package that calls it (`4fa739bbc`, ADR workflow-verify/058). `VerifyImportsTest` failed on
   nine lines before the turn and reports a planted import of `engine`, `plan`, `finalize` and `setup`.

All three "Done when" are met as written.

## Hypotheses

- "The two types of the engine that `RemediationInvariants` reads can move below both packages": confirmed.
  `RemediationAction` and `RemediationOutcome` moved from `workflow.engine` to `workflow.verify`; `units()` became
  public for `RemediationCallSitesTest`.
- Surface `verify/check/` and `verify/golden/`: both created as the spec names them.
- `doc/plans/owed-outside.adoc` [append]: nothing appended. `plan-marshall-mcp` at `origin/main` uses none of the moved
  or changed types and has no `new WorkflowValidator(` call.

## Findings

- sonar_open_issues: 0, quality gate OK at `bfbe211a7` (coverage on new code 92.5 %, duplicated new lines 0.0 %). The
  first analysis listed 19 findings and 5.9 % duplicated new lines; all fixed, none dismissed.
- `SecretRedactorTest.growingTextOfAnyPartsIsStable` of `pm-core` (not changed here) failed once in a local gate build,
  on the drawn text `--password "a token='-----BEGIN PRIVATE KEY----------BEGIN '` ("a later answer goes on from the
  one before"). The next run of the same head was green. The test draws new texts in every run; the input is a defect
  of the redactor or of the test that somebody has to look into.
- Three rules are violated by no fixture file (`QUESTION_CLASS_BINDING`, `FACT_KIND_BINDING`, `INPUT_DECLARATION`);
  their tests write the units in the test. `RuleChecksTest` names them.
- The regeneration switch of `GoldenFindings` asserts nothing when it is on.
- Executor: regenerated on the user's word at the start (0.1.2350 to 0.1.2361). At the end `executor-skew` reads
  executor 0.1.2361, lane 0.1.2365.

## Decisions taken without asking

- `TYPE_FITS` lists the scopes of a type in the order of `WorkflowScope` (an `EnumSet`): the message printed a hash set
  whose order changed from one JVM run to the next and could not be pinned.
- The relations the engine owns (`consult`, `abort`) stay in the general `LinkFormCheck`, although the design table
  gives them to the plan: `AdditionalRulesTest.linkCompatibilityDefects` pins them first of their link.
- Within one state and one rule constant a general finding is now written before a plan finding (Rules 6, 9, 12 wrote
  them mixed). No golden file and no test holds a unit with both; ADR 057, point 7.
- `OutcomeClassCheck`, a general check, reads the entity kinds.
- `plan` and `setup` read two names from `verify.check.PlanVocabulary` (`MACHINE_RESTING_STATE`, `ADOPT_LANE`).
- `UnitGraph`, `WorkflowCatalog.calledOnlyFromPlanUnits`, `CompiledInvariants.GIT_UNIT` became public; `verify` and
  `verify.check` depend on each other.
- For Sonar: `RuleCheck` is an abstract class (duplication), and the widest constructor of `WorkflowValidator` takes
  `WorkflowValidator.Reads(configKeys, factKinds)` (`java:S107`); twelve call sites follow.
- Three lines added to `pm-workflow/src/test/resources/engine-caller-imports.txt`, the baseline of `EngineImportsTest`
  that #1354 (PLAN-SE-02, part 1) brought to `main` and that is meant to lose lines only: `RemediationCallSites`,
  `RemediationChoice` and `RemediationOffer` import `workflow.verify.RemediationAction`.
- A golden entry for `PlanFixtures.composerWithoutRules()`, asked for by the reviewer, was not added, since it would
  change a golden file this plan keeps byte-identical; the Javadoc names the exclusion and the reviewer withdrew the
  finding.
- Older ADRs (workflow-verify 034, 040, 045, 052, 055 and `doc/adr/029`) still name methods of `WorkflowValidator` that
  moved; they are left as records.
- Merge order agreed with other sessions by message: #1354 (PLAN-SE-02) went first on its request, then #1353;
  PLAN-CL-119 (#1341), PLAN-AR-36 (#1358) and PLAN-CL-120 part 2 (#1359) waited for #1353.
- Commits no reviewer saw: the two merges of `main` after the review, `6bc5ac8fd` (#1351) and `bfbe211a7` (#1354, with
  the three baseline lines). CodeRabbit reviewed `b2c49fe58` and verified `f0c6e7f0b` in its thread; `resolve` marks it
  `review_complete_after_handling`.
- Sourcery, the optional reviewer, declined by size (9,382 changed lines).
- No commit and no pull request body carries an attribution line: the session forbids them.

## Questions asked

- Executor skew of 11 at the start: the user answered "regenerate".

## Residue

- PLAN-SE-02, part 2 turns the engine's imports of `verify` around. With the two remediation enumerations in
  `workflow.verify` the engine imports `verify` again; its session proposes `workflow.ast` as their home and has put
  the question to the operator. A move there passes `VerifyImportsTest` unchanged. An engine-owned interface that
  `verify` imports would fail that test: its allowed set and ADR 058 are what such a turn has to change.
- A golden entry for the composer without rules (follow-up, above).
- The unstable input of `SecretRedactorTest` (above).
- Runbook: the build queue of the machine was the largest cost of the run, waits of 20 to 60 minutes before nearly
  every build; `build_server cancel` exists and needs `--force` when called from the main checkout, where the runbook
  says there is no such verb.
