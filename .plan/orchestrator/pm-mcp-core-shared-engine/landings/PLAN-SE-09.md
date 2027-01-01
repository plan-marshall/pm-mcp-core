# Landing Analysis: PLAN-SE-09 — The dialect follows the core

epic: pm-mcp-core-shared-engine
workstream: WS-02
pr: #1385 (merge commit `4d3f4aab5`, 2027-01-01T08:20:37Z, 14 files, +213 / -104)

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1 the words the core frees are free in the dialect | shipped-as-specified | `PlanWords.java:53,86-95`; `RESERVED_OUTSIDE_LINK_IDS` is gone, `detour:<other>` is read |
| 2 an input of the type `text` | shipped-as-specified | `PlanWords.java` `inputTypes("text", ...)`; the bounds stay with `UnitFrontmatterReader` |
| 3 another format gets a finding of the dialect | shipped-as-specified | `PlanDialect.java:96`; `PlanRules.FORMAT_OUTDATED` and `FORMAT_NEWER` |
| 4 the states the engine enters | shipped-as-specified | `PlanDialect.java:79`, over `PlanVocabulary.ABORT_TERMINALS` |
| 5 what is closed is named nowhere; places from the core | shipped-modified | `Projection.entryBindings` takes `EntryDeclaration.location`; the documents follow, but for the sentences of L3-2 to L3-4 |

## Three-Layer Analysis

By reading, no build, no test run, no write.

- **Dispatch:** one read-only leaf for this landing (`execution-context-level-3`) — reason: the acceptance of two parsers had to be compared in both directions. The orchestrator re-read the points marked (r) at `4d3f4aab5` and the whole diff.
- **Verdict:** layer 1 findings; layer 2 clean; layer 3 findings, all minor. No caller of the product uses the dialect, so nothing of it has an effect today.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 (r) | One difference in what the two parsers read stays, the format | checked | refutes | An exit named with a reserved word: `UnitFrontmatterReader.java:400-405` holds it against `stepped_out`, its form and a repetition alone; the core refuses it (`Declarations.java:143`, `names.name`). For `consult` this is new with this plan, for the other words it was there. The hidden characters in a comment are the second one, known and planned (PLAN-SE-10, deliverable 2) |
| L1-2 (r) | `UnitValidation` gives two answers for another format | checked | refutes | Only the newer one can be reached: the parser refuses format 0 as `STRUCTURE` and the format compiled is 1 (`UnitValidation.java:338-340`). Its finding stands at the header line, that of the dialect at the number |
| L1-3 (r) | The four `OBSERVED` claims of the spec | checked | confirms | The row is closed, so no verdict is written |

**Layer 1 verdict:** findings — 2.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `PlanWords.java:86-95` | `readsAnotherPlaceholderLikeTheParser`, both tests of `PlanWordsTest` | none | checked (r) |
| 2 | `PlanWords.java` | `readsTextInputTypeLikeTheParser` | none | checked (r) |
| 3 | `PlanDialect.java:78,96` | `otherFormatGetsTheDialectFinding`, `gapIsRefusedByTheCore`, the row `bad-header` | none | checked (r) |
| 4 | `PlanDialect.java:79` | `abortTerminalsAreEnteredByTheEngine`: without the change four findings, not two | none | checked (r) |
| 5 | `Projection.java:225-232` | `projectsTheTreeOfTheParser`, which compares the places | `README.adoc` and the link text in `Traceability.adoc` follow the change | checked (r) |

**Layer 2 verdict:** clean.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 (r) | `PlanWords.java:93` | `exit: consult` | L1-1 in the code: pm reads the unit, the dialect refuses it. pm's verifier refuses it later, because no terminal can report such an outcome; a unit with `stopPointsApart` it admits (`StructureCheck.java:173`) | minor |
| L3-2 (r) | `workflow-dialect.adoc:416-425`, ADR workflow-dialect/001, `owed-outside.adoc:2152` | | "one pinned acceptance difference stays" is not true until L1-1 and the characters are closed | minor, a false sentence |
| L3-3 (r) | `workflow-dialect.adoc:200-202,338-340` | | "`Projection` refuses a reserved word": the core refuses it first now | minor, a false sentence |
| L3-4 (r) | `PlanUnitReader.java:99-100`, `PlanRules.java:72` | | `refusingRule` and `refusalRule` leave out the ids `plan.format-*` of the dialect; the class Javadoc has them | minor, a false sentence |

**Layer 3 not shown by reading:** the builds, the recorded failing runs, and L3-1 by a run.

**Layer 3 verdict:** findings — 4.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| AGENTS.md, Testing | messages, contract literals with a comment, no new double | conforms | the diff of the five test files |
| AGENTS.md, Code Standards | null rules, `Optional` as a return type only, no log call | conforms | `PlanDialect`, `PlanRules`, `PlanWords`, `Projection` |
| R05, R06, R08 | guide, ADR, register | conforms | content per L3-2 and L3-3 |
| R18 | Sonar read at the head | conforms | read again on 2027-01-01: 0 open |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1 The verifier of the dialect alone (`PlanUnitVerifier`) never asks `UnitFrontmatterReader`, so it takes `text[5..1]`; PLAN-SE-12, deliverable 4, brings the checks of the frontmatter in | info | `PlanUnitVerifier.java:66` |
| M-2 The register names cui-workflow#73 for `enteredByClient`, which is #74 | info | `owed-outside.adoc:2152` |
| M-3 An abort state that is no terminal is a root for the core, while pm exempts the state alone; pm refuses such a state anyway | info | `PlanDialect.java:79` |

## Metrics and Anomalies

- Tokens and plugin version: unknown; by the operator's rule of 2026-12-21 no defect. Model deepseek-v4.1-flash, harness opencode, executor and lane 0.1.2371.
- One run of `verify` failed in `pm-core` under load (`DiagnosticCollectorRedactionTest.hostileUrlFloodThroughTheDiagnosticConstructor`, its limit of 120 s) and was green when repeated.

## Routing and Merge Behavior

- Review: CodeRabbit (one finding in the body, fixed in `53038d948`) after three refusals for its limit; Sourcery (three threads, fixed in `5e43bee95`). Read again on 2027-01-01, after the merge: 0 threads open, 1 finding in a body. The gate shows it without a disposition, because that stands in the progress file of the lane alone (line 62 there), where it was read.
- CI and merge: green at `a5274bf58`; merge queue; the three workflows of `main` at `4d3f4aab5` are green.
- Collisions: none. The commits of five other plans were merged in without a conflict in `dialect`.

## Follow-Ups

Routed by R22 of the standing rules and the profile `default`.

- L1-1, L3-1 to L3-4 and M-2: PLAN-SE-10, deliverable 2. `UnitFrontmatterReader` refuses a reserved word as the name of an exit, as the specification does for an outcome name, and the sentences become true or are corrected.
- L1-2: PLAN-SE-06, deliverable 1.
