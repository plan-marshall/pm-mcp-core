# Landing Analysis: PLAN-V2-191 — the declaration bounds, the review cap and the question class `init` removed

epic: pm-mcp-core-m2-m4-v2
workstream: WS-02
pr: #659 (https://github.com/plan-marshall/pm-mcp-core/pull/659), merge `394e868c` (squash through the merge queue; 24 files, +158/-66), analysed on the forty-eighth run, 2026-11-29

> Landing record. Source: the plan's inbox message `rb-v2-191-declaration-bounds-and-review-cap-removals-001` (landing-facts present, `merge_state=merged`, `complete: false` for tokens and plugin version, both `unknown`; no candidate lesson), read against git (`git diff 394e868c^ 394e868c`) by one read-only leaf (`execution-context-level-3`, R21) that was given the spec and the message as data and ran no build. The orchestrator re-read at the line: `pm-core/pom.xml:76-81` (the JSON-Schema validator in test scope), `SchemaValidation.java` (exists), `InitInvariants.java:72-83`, `CompiledInvariantsTest.java:909-910`, `RemovedSchemaMembersTest.java:433-447`, and the squash's file list (no `pm-runtime` path).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the re-planning record: trigger kinds | shipped, with a weaker control than asked | `replan-record.schema.json:37` enum `[infeasible, merge_conflict, ceiling]`; `status.schema.json:308` untouched; `register-item.schema.json:30` keeps `base_advanced`; the test compares the enum list structurally and validates no document (L3-1) |
| D2 the declaration bounds | shipped | `DeclarationBounds` drops `base_overlap_min_files`, `kind_domain_choice`, `kind_sibling_collision`; seven kept declarations unchanged; three unknown-declaration controls at `DeclarationBoundsTest:617-629` |
| D3 Rule 9 region entries | shipped | `WorkflowValidator.java:97-98` names `finalize.concurrent-wait` and `finalize.merge-evidence-wait`; `WorkflowValidatorTest:700-750` (`concurrentWaitOpensAFiring`, `reviewCapCheckOpensNoFiring`); ADR 002 and 007 stamps |
| D4 the question class `init` | shipped; the invariant control does not discriminate | removed from `QuestionRecord`, `WorkflowParser:134`, `QuestionClassRegistry:77` and the tests; `InitInvariants.java:73-81` now requires `init.options` and checks every transition of it returns to `init.classify`; see L3-2 |

## Three-Layer Analysis

### Layer 1 — Specified

All four deliverables hold at the head. Spec inconsistencies: the spec cannot be met literally for the shipped form of `init.options` (an operator wait of kind `operator_wait`, `state-catalogue/02:32-36`), because a link-form fixture broke the unit loader's skill resolution and the fixture stayed a question; "INV-INIT-1 holds at the head only after D4" cannot be shown red with a question-form fixture (the old check flags the same line); it asks for a schema-level negative control without naming the validator `pm-core` already has; "about 28 files" against 24 merged; it asks `-pl pm-core,pm-workflow -am`, the lane ran the full verify.

### Layer 2 — Implemented

24 files; every touched file is explained by a deliverable except `InvariantFixtures.java:153` (the `BEFORE_SPLIT` rename, a D4 consequence) and `RemovedSchemaMembersTest` (a legitimate D1 carrier). The sweep (`git grep` over `*.java *.json *.adoc *.pmwf *.toon *.md`) finds the removed names only in the new controls, the ADR stamps, `re-planning.adoc:16` (history) and the epic-watch `base_advanced`, which stays.

### Layer 3 — Correct

No major finding.

| Defect | File:line | Reading | Effect | Severity |
|--------|-----------|---------|--------|----------|
| L3-1 | `RemovedSchemaMembersTest.java:433-447`; `pm-core/pom.xml:76-81` | **re-read:** the test pins the enum structurally (so it can fail), validates no document, has no positive control; the lane's claim "this repository holds no JSON-Schema validator" is false: `com.networknt:json-schema-validator` is a test dependency and `SchemaValidation` wraps it | the Done-when "a record carrying `base_advanced` fails the schema" is not shown; the order is brittle | minor |
| L3-2 | `init.pmwf:27-34`, `CompiledInvariantsTest.java:909-910`, `InitInvariants.java:76` | **re-read:** the row mutates `answered -> init.classify` of a state the fixture keeps as a question; the OLD check would flag the same line, so the row does not fail if `InitInvariants` is reverted; no test exercises the type-agnostic behaviour on a link-based wait; nothing removes `init.options` to prove `requirePresent` | INV-INIT-1's new behaviour has no discriminating test | minor |
| L3-3 | `InitInvariants.java:73-81` | INV-INIT-1 narrowed from "every question state of phase init" to one hard-wired id; `requirePresent` reports only when the reference unit has `init.options` | conformant with `workflow-dsl/04:186` | info |
| L3-4 | `InvariantId.java:64` | a 139-character Javadoc line | cosmetic | info |
| L3-5 | `QuestionRecordCodecTest.java:320-329` | the control reuses `askedMembers()` (carries `plan_task_id`, class `task`): at the base the record is refused anyway (`QuestionRecord.java:459`); the control conflates two faults and discriminates only through `contains("init")` on the message (which it does: the plan-task message names no `init`, so it also fails at the base) | a control that conflates two faults | info |
| L3-6 | `workflow-verify.adoc`, `pm-workflow/doc/adr/workflow-verify/` | the design decision (INV-INIT-1 is type-agnostic and requires `init.options`) is in no ADR and no guide text (R06) | a decision without its record | info |
| L3-7 | the landing message | "two `pm-runtime` files rewritten by the pre-commit recipe" is not in the squash (24 files, none under `pm-runtime`); "no JSON-Schema validator" is false | the report is partly inaccurate | info |
| L3-8 | `QuestionRecord` enum, `QuestionClassRegistry` defaults, `WorkflowParser.QUESTION_CLASSES` | equal at the head by hand; no test ties the three vocabularies | drift is possible | info |

**Layer 3 verdict:** findings — 8 points (four minor, four info). Not shown by reading — every "fails at `e451ed04`" clause (the base tree could not be built; the evidence is a revert on the local branch `mutation/v2-191-evidence`, `3fc712e0`, which excludes the INV-INIT-1 change), the 13080-test builds, Sonar and CI, the companion check in the assembly. No major finding, nothing reported at once.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| Standing rule R10 | failing test first | deviates | every clause is `mutation-after`; no `test-first` run; INV-INIT-1 has none at all |
| Standing rule R06 | one ADR per design decision | deviates | L3-6 |
| Standing rule R19 | undeclared surface reported | conforms | the lane lists `RemovedSchemaMembersTest`, `CompiledInvariantsTest`, `InvariantFixtures` |
| CLAUDE.md Code Standards | assertion messages 20-60 characters, no hand-written fake | conforms | the sample read |

## Metrics and Anomalies

- Harness opencode, model `deepseek-v4.1-flash/high`, effort `high`, plugin `unknown`, executor `0.1.2184`; `total_tokens=unknown`, `plugin_version=unknown` (never 0); `review_body_findings_total=0`, `unresolved_review_threads=0`; Sonar 0 open new-code findings, gate ok.
- CodeRabbit refused on quota at 03:02Z and reviewed `e20263b9` at 05:23Z ("No actionable comments"); Sourcery refused on its budget (optional).
- The local, unpushed branch `mutation/v2-191-evidence` (`3fc712e0`) remains in the lane's checkout; not part of the pull request.
- The lane's two environment-dependent `pm-runtime` `LspClientTest` timeouts passed on retry; `pm-runtime` is untouched.

## Routing and Merge Behavior

- Merge: through the merge queue as `394e868c`.
- No candidate lesson in the message; none forwarded.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `#659`; `landing` `landings/PLAN-V2-191.md`; `plan_marshall_plan_id` `rb-v2-191-declaration-bounds-and-review-cap-removals`
- [x] the message archived
- [x] L3-1, L3-2, L3-5, L3-6, L3-8 are carried by the staged cleanup plan PLAN-V2-225 (the controls that cannot fail and the documents that lag)
- [x] the Decisions entry and the Open Defects written; resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- **Owed outside this repository:** the shipped `phase-1-init.pmwf` of plan-marshall-mcp must carry `init.options` and no `question init`: this engine now refuses it at parse time, so the assembly breaks until it is checked; check it before the next deploy.
- **Staged:** PLAN-V2-225.
