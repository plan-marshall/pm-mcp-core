# PLAN-CL-113: The code follows the corpus review of 2026-12-26

epic: pm-mcp-core-closure
workstream: WS-03-epic-engine
lane: runbook
runner: land-spec
package: none (leftovers)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It is the shared leftover plan: a later leftover without a similar staged plan is added here, up to eight deliverables.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: deliverable 2 changes `finding-record.schema.json`, its version replaced in place with its pin and an ADR; R14 and R15: engine code.)

Plan parameters:

- R06 developer documentation: `workflow-epic.adoc`, `workflow-classification.adoc` and `workflow-finalize.adoc` of `pm-workflow/doc/developer/`, `core-findings.adoc` of `pm-core/doc/developer/`. One ADR for the one review source (deliverable 2).
- R12 log message holder: none expected.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

The operator's review of the whole corpus (#1267) decided five points that the code does not follow yet. Three of them are this repository's and belong to no other plan: the proposal that opens an epic's review, the one source of a review comment, and the signals of the planning lane. Two sentences of the review are wrong against the code and are put right.

## Provenance

- Pull request #1267 (`57cfe75f0`), _Code that follows_; compared with the code by the orchestrator on 2026-12-26 (`landings/PLAN-CL-60.md`, Follow-Ups).

## Deliverables

Three deliverables, one pull request, one commit per deliverable, in this order. Each deliverable first re-reads its points at the head of `main` and says in the progress note what it found.

1. **The review of an epic takes the planning role's proposals (tests first, R10, R14, R15).** (a) Verify first: re-read `ReviewDraft` (`withProposal`, `acceptRemaining`), `ReviewDraftStore`, `ReviewCommit`, `DecompositionSubmits` (the form of a submit here), `EpicCoreReader`, State Catalogue 17 (`review.open`, `review.propose`, `review.item`) and Model Work 08 § The Review at the head of `main`. (b) A function of `workflow.epic` tells whether an `open` item of the register has no proposal in the review's draft, which is the guard of `review.open`. (c) A second one takes the submit of the role `decompose`: per item one of `keep`, `drop`, `promote`, `move_to_watches` with its rationale; an unknown item, an item that is not open, a second proposal for one item and a disposition the register does not allow refuse the submit by name. It writes the draft in one transaction and never a disposition: that stays the operator's. (d) `infeasible` and `lost` leave the items without a proposal, and the review goes on. (e) The guide says so; the job, its unit text and prompt are a row of `owed-outside.adoc`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A review comment has one source, `review` (tests first, R10, R13).** (a) Verify first: re-read `FindingSourceKind`, `FindingSourceKey`, `Finding`, `FindingCodec`, `BarrierPredicates`, `finding-record.schema.json` with its pin, the exemption in `ProviderNeutralityArchTest`, the waiver keys, and Store Schemas 03 and Phase Workflows 06 and 09 at the head of `main`, and look in plan-marshall-mcp and pm-mcp-clients for the old names. (b) `GITHUB_PR` and `GITLAB_MR` go and `REVIEW` (`review`) takes their place; `provider` is required for it and names the provider, as for `analysis`. The findings of all three forges are then judged by the same barrier. (c) The waiver key is `findings:review`. The old names are not read any more (pre-1.0, no shim). (d) The exemption of the neutrality guard is deleted. (e) The schema with its pin, the ADR and the two guides follow.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The planning lane is routed by two signals, and two sentences are put right (tests first, R10).** (a) Verify first: re-read `LaneRouter`, `LaneRoute`, `LaneRouterTest`, Phase Workflows 01 § Initial Planning-Lane Router and 02, ADR `workflow-plan/037`, `EffectiveConfigurationResolver.addTeamLevels` and `EpicReconciliation.reconciled` at the head of `main`. (b) `S1` goes from the router, the route and its audit record; `S4` and `S5` stay. No plan changes its lane, because `S1` fired only where `S5` fired. (c) Store Schemas 07 names the chain of a team key as the code and ADR `core-config/013` have it: team file, derived value, machine value, compiled default. (d) Model Work 08 § Next Work and State Catalogue 06 say that a pass counts as reconciled for whatever it wrote, a lifted hold and a told end included.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) An open item without a proposal is found, and none once every open item has one; a submit writes the proposals and no disposition; each refusal names its item and writes nothing; control: a review without proposals can still be finished by the operator. (2) A finding of source `review` with a provider is written and read back, one without a provider is refused, and the old names are refused by the schema and by the codec; the barrier holds for an open review finding of each of the three forges; a waiver of `findings:review` lifts it; the neutrality guard is green without an exemption; control: a finding of source `analysis` is judged as before. (3) Over all combinations of source, compatibility and concreteness the lane is the one of today, and the audit record holds `S4` and `S5` alone; a test resolves a team key with a derived and a machine value and gets the derived one, as the specification then says (a control: the code does it today).

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled (operator, 2026-12-26, #1267):** the review starts with the proposals; a review comment is a finding of the source `review` with its provider; the lane follows `S4` and `S5`.
- **Settled (Orchestrator, 2026-12-26):** the chain of a team key is corrected in the document, not in the code (~85 %): the sentence changed without being named among the decisions of #1267, and the ADR keeps the old order.
- Out of scope: the `refused` state of a registered skill (epic `pm-mcp-core-kit`), the link relations of the clients (pm-mcp-clients), the unit text and the prompt of `review.propose` (plan-marshall-mcp).
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records. No test writes below the real home of the machine it runs on.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `ReviewDraft.withProposal` has no caller in production code (`d2a50ae3a`, `ReviewDraft.java:156`).
- OBSERVED: `FindingSourceKind` has `github_pr` and `gitlab_mr` and no value for a third forge (`d2a50ae3a`).
- OBSERVED: `S1` fires only when the request is not concrete, which is when `S5` fires (`d2a50ae3a`, `LaneRouter.java:156-162`).
- OBSERVED: `addTeamLevels` puts the derived value before the machine value, and Store Schemas 07 says the opposite since `57cfe75f0` (`EffectiveConfigurationResolver.java:278-292`).
- HYPOTHESIS: no record of a finding with an old source name must be read after the change (pre-1.0); confirm that no fixture shared with plan-marshall-mcp holds one.

## Expected Surface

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
- `doc/specification/store-schemas/07-project-configuration.adoc`
- `doc/specification/model-work/08-epic-coordination.adoc`
- `doc/specification/state-catalogue/06-setup-epic-other.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-85
- Waits outside this epic: none.
- Overlaps: the package `core.findings` with `PLAN-CL-85`, which lands first; Model Work 08, `workflow-epic.adoc` and State Catalogue 06 with `PLAN-CL-108`; Model Work 08 and `workflow-epic.adoc` with `PLAN-CL-110`. The gate decides at emit; the later plan merges `main` first.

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
