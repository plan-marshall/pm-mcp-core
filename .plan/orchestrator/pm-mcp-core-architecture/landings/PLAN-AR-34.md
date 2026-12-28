# Landing Analysis: PLAN-AR-34 — A domain rule on a file is answered, and the weak tests pin their rule

epic: pm-mcp-core-architecture
workstream: WS-06
pr: #1313 (merge `0a4367dafa56d4eb6392cfe92f896bca949b100e`, on `origin/main`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-28 from the inbox message `rb-ar-34-domain-file-rules-and-tests-that-pin-their-rule-001.md` (a `/land-spec` run), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1313 is `merged` at `0a4367daf`; 41 files, +2402/-625. The run reports `deliverables_done=4` of 4, and the reading agrees: 26 of the 26 lettered conditions of deliverables 1 to 3 are met, and deliverable 4 drops no case.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 A domain rule on a file is answered from the module's directory | shipped | `ModuleFiles` (moved out of `ModuleDiscovery`, called by both), `ArchitectureQueries.withAskedFiles` and `fileRulesUnanswerable`, `DomainCatalog.askedFiles`, ADR `core-discovery/014` amended, row in `owed-outside.adoc` |
| D2 Tests of the merges, the discovery and the overrides | shipped | test code only; each point (a) to (j) failed under its mutation (`d2-mutation-trial.txt`, `d3-mutation-trial.txt` of the run) |
| D3 Tests of the gate, the catalogues, the runtime and the formatter | shipped | test code only; (h), second half, was met at the base already |
| D4 Generator test data in eight classes | shipped | test code only; two example paths of the Javadoc are no longer asserted (L2-4) |

Outside the declared surface: `FileInventorySource.java`, Javadoc alone, explained by D1(d). Declared and not touched: `asciidoctor-block-cases.tsv`, because its column was asserted already.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no test run, no write. The spec and the run's narrative reached it as data.

- **Dispatch:** one read-only leaf per landing — reason: 26 lettered conditions over 41 files, and the read must not share context with the reconciliation.
- **Verdict:** layer 1 two false premises of the orchestrator's spec, without effect; layer 2 one false claim in two documents, one reference without a target, four minors; layer 3 no defect.
- **Re-read by the orchestrator:** all changed production code, the documents, and each point of the leaf at its line. One point was dropped: the display name "never by the artifact id alone" of `matchesMavenOutputByItsCoordinate` is true of the real parser's output, which is what it speaks of.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | 1(a) asks for the promoted skills to show in `module` | checked | refutes | `ModuleAnswer.skillUris` is the union of defaults and optionals, so a promotion is not visible there; the run pinned it on `DomainCatalog` and said so |
| L1-2 | the recorded class of `asciidoctor-block-cases.tsv` is unused (claim 6, marked corroborated) | checked | refutes | `asciidoctorBlockLineCases` compared it at the parent already |

**Layer 1 verdict:** findings — 2 false premises the run handled.

### Layer 2 — Implemented

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | false claim | the guide and the ADR say that the package `core.domain` reads no working tree; `CrossRefDocuments`, `DomainOverridesReader`, `BoundedDocumentRead` and `ShippedLabelsCheck` of that package read files. True is: the evaluation of a rule reads none | `core-domain.adoc:131`, ADR `core-discovery/014` line 112 |
| L2-2 | false claim | the ADR leaves a probe bound to a directory handle "to the follow-up on the confined traversal"; no such follow-up is planned anywhere | ADR `core-discovery/014` lines 87 and 88 |
| L2-3 | minor | each contender in `tellsEveryContender` has one attributor, so a merge that tells only the first attributor of a module passes | `PathAttributionMergeTest.java:217` |
| L2-4 | minor | `docs/build/local.cfg` and `src/main/dist/seed.json`, the examples of the Javadoc, are generated names now; a rule for exactly these directories would pass unseen | `ArtifactPatternTableTest.java:86`, `SideStateFilterTest.java:214` |
| L2-5 | minor | the seed guard sees static fields and three named fields, not a new instance field drawn at construction | `DeriveVerificationTest.java:90` |
| L2-6 | minor | no test asks the lookup for a file below a test root or a build output, so the rule of the file list (ADR 015) could creep into it unseen | `ModuleFiles.java:132` |

**Layer 2 verdict:** findings — 2 false claims, 4 minors.

### Layer 3 — Correct

No defect found. Against the parent the crawl's lookup refuses one name more (a step to a parent directory, ADR amendment), checks that the file lies below the root before the ignored paths are asked, and answers "no file" for a module path the platform refuses.

**Layer 3 verdict:** clean by reading.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| standing rules R13 | format versions stay 1 | conforms | no schema in the diff |
| standing rules R20, `CLAUDE.md` | generators, assertion messages, no new double | conforms | the planted classes are fixtures of the structural guards |
| standing rules R06 | guides and ADR amended with the code | conforms | two guides, one ADR, the specification |

## Minors kept here (no deliverable)

L2-3 to L2-6, and the holes of the guards the run names (`Files.mismatch`, a `FileSystemProvider`, `ZipFile`, an overload of an owning method, a schema literal put together from parts). They are in `closing-register.md`.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` alone; the operator's word of 2026-12-13 covers it.
- Review gate re-read on 2026-12-28: 0 unresolved threads, 14 body findings, as the run says. The gate counts none as handled because it was asked without the run's dispositions; the run's progress file records `merge_allowed: true` with all 14.
- Sonar: the check of the pull request is green; the run's count of 0 open findings is **not re-verified**. The five workflow runs of the merge commit on `main` are green.
- No reviewer saw the last merge of `main` (`d859dc503`) and three lines of indentation (`db018f58d`).
- Later merges of `main` had no full local build, because one took 60 to 80 minutes on the loaded machine; the checks of the pull request are their evidence. The full `verify -Ppre-commit` ran at `d859dc503`.
- No related pull request in another repository; the renderer of the assembly has its row in `owed-outside.adoc`.

## Residue of the run, dispositioned

- **The malformed stored job entry (D2(j)):** it is carried on, because `SchemaSubset` evaluates `additionalProperties` only where it is `false`, as its Javadoc says, so the store never checks the shape of a `job_facts` entry. No class here reads such an entry, and the next job of that template writes it anew. The older record (PLAN-AR-13: "keeps the fact stale on every later write") is thereby refuted. No repair needed.
- **Three points of the shared lookup, all older than this plan:** an ignored name with a backslash or of blanks alone, a link put in place between two checks, a linked `pyvenv.cfg`. Each needs an unusual name or a writer inside the project, and at worst a rule sees one file too many or too few. Recommended for acceptance in `closing-register.md`.
- **The renderer that answers `technique_preconditions`:** owed to `plan-marshall-mcp`, row in `owed-outside.adoc`.
- **macOS:** `CreateScopeMovedDocumentsTest.completes` and `stoppedAndReconciled` (`pm-workflow`, #1263, closure epic) fail there and pass on Linux; reported to the operator, not staged here.

## Reconciliation Actions

- [x] Queue row: `shipped`, `pr` 1313, `landing` and `plan_marshall_plan_id` stamped
- [x] L2-1 and L2-2: no staged plan exists; held as an Open Defect for the leftovers of PLAN-AR-33 (R22 point 3b)
- [x] `closing-register.md`: what PLAN-AR-34 carried is marked landed; the residue and the five unchecked points entered
- [x] `epic.md` narrative reconciled; anchor written
- [x] `queue-view.md` regenerated, message, row and spec archived; the charter WS-06 stays for PLAN-AR-33
