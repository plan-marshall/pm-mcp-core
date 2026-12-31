# Landing Analysis: PLAN-AR-36 — No test reads the specification, and a guard keeps it so

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1358 (merge `256b12047a69426ec6288722a6f0f5129379a2e9`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-30 from the inbox message `rb-ar-36-no-test-reads-the-specification-001.md` (a `/land-spec` run), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1358 is `merged` at `256b12047`; 70 files, +1756/-1135. The run reports 5 of 5 deliverables as written. The reading finds one condition not met: 5(d) names the guide `core-config.adoc`, and the diff does not touch it.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 The tests of `pm-core` hold their lists | shipped | eight classes with literals, `KitSpecificationTest` deleted, its schema test in `ProjectKitTest` |
| D2 The schema pins against the schema files alone | shipped | `SchemaPins`, `SchemaPinsTest`, three `ConfigFileKindPinTest`; watch `PM-WATCH-STORE-65` |
| D3 The tests of `pm-workflow` | shipped | six classes with literals, `IdentityMarkSpecificationTest` deleted, each name pinned elsewhere |
| D4 `pm-runtime` and `pm-provider-ci` | shipped, 4(c) with a named deviation | `RuleTableStageTest`, `OutboundCallsArchTest`, `CiOperationListTest` |
| D5 The guard, the build list and the documents | shipped but for one guide of 5(d) | `DocumentReads`, eleven `DocumentReadScanTest`, `.github/project.yml`, ADR 012, 015 and 016 |

Every literal equals the section it names and is compared with the code, by the sub-agent's reading. No assertion about the code was lost beyond the two the spec orders.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no test run, no write — reason: 70 files and a new scan over source text, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 four minors, one info; layer 2 one major (a false claim in a guide), one minor, two info; layer 3 two minors, three info. No blocker.
- **Re-read by the orchestrator:** the guide, the line of the ADR, the scan with its rules for a base, the comment and list of `project.yml`, the decision of ADR 016, both rows of the watch, the guide of the CI operations, `OperatorFlowsAreNotWorkflowStatesTest` and `AdrLinkTargetsTest`, each at its lines.

### Layer 1 — Specified

| Finding | Severity | Claim | Verdict | Evidence |
|---------|----------|-------|---------|----------|
| L1-1 | minor | one code mutation for each literal cannot be done for the operator steps: the test compares its literal with fixture units, not with production code | checked, refutes | `OperatorFlowsAreNotWorkflowStatesTest.java:46-68`; the pull request shows a dash, the landing message does not say so |
| L1-2 | minor | 4(c) asks the CI list test to spare rows the specification spells, which it cannot know without reading it; the run asks each row for a link or a citation | checked, refutes | `CiOperationListTest.everyRowIsClassedAndCited` |
| L1-3 | minor | 5(b) names the tests that read guides incompletely: `DeriveVerificationTest` reads `core-discovery.adoc` too. The pattern covers it | checked, refutes | `.github/project.yml:31`, ADR 015 |
| L1-4 | minor | the step of the runtime guard's guide to which 4(d) points speaks of destination classes, not of CI operations | checked, refutes | `provider-ci.adoc:161-176` |
| L1-5 | info | a copy below `.plan/temp` hides a reader that walks up the directories; the run found it itself | checked, refutes | landing message, Residue |

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | major (false claim) | the guide still says that a kind of the table without a pin fails; deliverable 2 removed that check | `core-config.adoc:394-396` |
| L2-2 | minor (false claim) | ADR `workflow-model/005` says `ChatRoutingTest` holds the enum against the State Catalogue. This plan made it a literal, although the pull request says that no left-over sentence names a class it touched | line 73 |
| L2-3 | info | the watch says the same of `CatalogueWaitsTest` | `store-schemas.adoc:856` |
| L2-4 | info | ADR 012 says `pm-corpus` has one test class; it has two since | line 156 |

### Layer 3 — Correct

| Defect | Severity | File | Triggering input | Effect |
|--------|----------|------|------------------|--------|
| L3-1 | minor | `DocumentReads.java:74` | a test that opens `doc/Specification.adoc` or `doc/ImplementationWatch.adoc` | no hit, although a pull request that changes only that file skips the build |
| L3-2 | minor | `DocumentReads.formOfTheRest` | `Files.walk(root.resolve("doc"))` | no hit, while `Path.of("..", "doc")` is one; the test reads the whole specification |
| L3-3 | info | `DocumentReads` | `List.of("doc", "specification")`, `getPath(…)`, a path kept in a resource file | not found |
| L3-4 | info | `DocumentReads` | two classes of one simple name | they share an exception; no such pair today |
| L3-5 | info | `AdrLinkTargetsTest` | a document an ADR links to is moved by a pull request that skips the build | `main` turns red; ADR 016 names it. Twelve links go into `.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2`, none into a live epic, so the archive of this epic breaks none |

No test at this commit reads a file that skips the build, `AdrLinkTargetsTest` excepted, which only asks whether it exists.

**Not shown by reading:** the builds, the counts of tests and mutations, the proof of 5(e), and how the reusable workflows read `**`.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| `AGENTS.md` | no dependency without asking; no new double; no pin changed | conforms | the diff; the `test-jar` of `pm-corpus` by the operator's word, reported by the run |
| R06 | the guides in the same pull request | deviates | L2-1 |

## Minors kept here (no deliverable)

L1-1 to L1-3, L1-5, L2-4, L3-3 to L3-5. The others go along with PLAN-AR-37 deliverable 5.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` alone; the operator's word covers it.
- The checks of the pull request are green. `sonar_open_new_issues=0` and the review gate are taken from the run, **not re-verified**.
- PLAN-CL-120, whose three shared files were accepted at the emit, landed first (#1351); the run merged it without a loss the reading could find.
- PLAN-SE-01 has turned its own reader into a literal (`5f71666f9`), so no open pull request trips the scan.

## Residue of the run, dispositioned

- **Section and literal can part unseen:** the duty stands in rule R10 since s7. A check beside `trace.py` would belong to the documentation repository; ADR 016 names it as not taken.
- **Sentences of other plans** in `workflow-plan.adoc` and `core-spi.adoc` that say or imply a comparison: left as they are; the one of ADR `workflow-model/005` was this plan's and goes along.
- **`RuleTableStageTest.lineBreaksAreJudgedInTime`** missed its two seconds once on a loaded machine: older than the plan, not repeated.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1358, `landing` and `plan_marshall_plan_id` stamped
- [x] The Open Defect of the tests that read the specification closed and moved to `history.md`
- [x] PLAN-AR-37 got deliverable 5; PLAN-AR-37 and PLAN-AR-38 grounded again. Since the split of 2026-12-30 these findings are PLAN-AR-39 deliverables 4 and 5
- [x] Standing rule R10 changed (s7)
- [x] `closing-register.md` and `epic.md` reconciled, anchor written, view regenerated, message, row and spec archived
