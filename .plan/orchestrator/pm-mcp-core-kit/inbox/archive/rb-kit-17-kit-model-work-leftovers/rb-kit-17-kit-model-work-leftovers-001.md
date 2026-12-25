envelope_version=1
sender_type=plan
sender_id=rb-kit-17-kit-model-work-leftovers
epic=pm-mcp-core-kit
kind=landing
created=2026-12-25T21:30:12Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-17-kit-model-work-leftovers
epic=pm-mcp-core-kit
pr=#1255
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

## Standing rules

Revision s6 (2026-12-22). Rules that bind this plan: R10, R11, R12, R13, and those `land-spec` cites: R01, R02, R18, R20.

## Deliverables

One pull request, #1255, merge commit `4ad005890`.

1. **The `kit-item` topic rule: met.** `CorpusValidator` refuses an item of the topic `kit-item` whose role is no shipped `zero_tool` role with `kit_item_role`. Specification `01-roles-and-configuration.adoc#qualification-topics`, ADR `core-role/014` (amends 012), named in ADR `workflow-model/006` (amends 004), sentence of `pm-corpus/README.adoc` corrected. Six test failures seen without the rule.
2. **`MachineQualification`: met.** A wrong-typed `skip_roles` or `skip_decisions` is refused (twelve cases, each seen to fail before). An unknown member outside the qualification block stays tolerated and is documented. The bounds are pinned by `MachineQualificationSchemaParityTest`.
3. **Two tests that cannot fail: met.** Each was seen to fail with its property broken (the scope choice of `ModelCaller`, the set comparison of `EnvelopePacker`).
4. **Generator of `QueueTaskRecord.Scope`: met.** The three records are out of the exceptions file; the contract test was seen to fail for exactly these three with them removed and the test unchanged.

The six items of `corpus/kit-labelling/` (F7): the load rule reads the item as JSON, so their object `target.answer` does not disturb it, and it never refuses them, because their topic is another one. `ImportedItem.Target.answer` is a string and cannot hold the object. The needed change of the loader is a row of `doc/plans/owed-outside.adoc`.

## Hypotheses

- `skip_roles` and `skip_decisions` were not type-checked: confirmed (`MachineQualification`, only their names were compared).
- An unknown top-level member is ignored: confirmed. The codec of `pm-runtime` keeps one too (`MachineConfigurationCodec`, `default -> copyMember`), a deviation from the schema its parity test names.
- No module sees the class and the schema together, so the parity test is owed to the assembly: **false in effect**. `EffectiveConfigKeysSchemaParityTest` of `pm-core` already reads that schema by its path beside the module; the parity test does the same and nothing is owed.
- The other-order test of the packer cannot fail (landing L2-2): **false on the JDK in use**. `Set.of` of two elements keeps the order of its arguments and `Set.copyOf` returns that set, so the old input already had two orders. The test now asserts that.
- No generator of `QueueTaskRecord.Scope` exists: confirmed.

## Findings

- R18: `sonar_open_issues` 0 at the final head `105efd891`, quality gate passed, coverage of new code 100 %.
- Own review by a fresh agent before the first full build: two major findings (the false reason for the tolerance, the parity test that was possible here) and seven smaller ones, all handled.
- CodeRabbit: three inline findings and two in the review body, all minor, all handled. `review-gate` counts the two of the body as 0.
- Sourcery refused the review: its monthly allowance is used up. It is optional.

## Decisions taken without asking

- The rule judges the shipped class of a role, by a closed set in `RoleCatalog`: the corpus is checked before any role set is read. A `zero_tool` role a project defines is refused, and so is a shipped role a project sets to `zero_tool`.
- Only the topic `kit-item` itself is covered, not a topic below it. The test of `pm-corpus` that the validator replaces had also covered topics below.
- The bounds stay a copy, pinned by the parity test.
- The pull request was opened while the gate ran on its head; the head before it had passed the full gate and only tests had changed.
- No reviewer reviewed the commits after `bf1805c50` as a whole: the merge of `main` (#1242) and the two document commits `ca81a1b71` and `105efd891`, which carry the fixes. CodeRabbit checked `ca81a1b71` in its threads and closed all three.
- Executor 0.1.2311 and lane 0.1.2319 differ in the last number by 8; continued under the owner's decision of 2026-12-22.
- No commit and no pull request body carries an attribution line, as the session asks.

## Questions asked

None.

## Residue

- Owed to `plan-marshall-mcp` (`doc/plans/owed-outside.adoc`): the loader of the corpus's own items runs the validator before the grading and reads an object answer; a test compares `RoleCatalog.SHIPPED_ZERO_TOOL_ROLES` with the shipped role artifacts.
- A misspelled member of `machine-config.json` outside the qualification block, such as `project_default`, is reported by no reader of the file, and the levels fall back to 80 and 5. A refusal belongs to the codec of `pm-runtime` first; no plan carries it.
- Still owed as before this plan: the record writer of the artifact set for a machine-scope task, and the assembly's adaptation to `ModelJob` and `ModelQueue` carrying the scope.

The three workflow runs of the merge commit on `main` (Maven Build with the deploy of the `SNAPSHOT`, Integration Tests, Scorecard) are green. The worktree and the branch are removed.
