# Closing Register of pm-mcp-core-architecture

Standing rule R22 point 7: every minor without a carrier is dispositioned here before the epic closes: accepted (with the reason), dropped, folded into a staged plan, or blocked outside (naming the repository).

## Accepted

The layer-3 minors of PLAN-AR-23, 24, 26, 27 and 28, re-read by the orchestrator at the head of `main` (`87b480802`) on 2026-12-23 and accepted by the operator the same day ("yes" to the orchestrator's recommendation). Each is still true of the code.

- **PLAN-AR-23 L3-4**, recovery names only the first failed settlement step (`JobRecoveryStep.accept`): recovery still ends as failed and names the skipped steps; the step `METRICS_ROW`, which the finding needs, is not implemented here.
- **PLAN-AR-24 L3-1**, the table work budget is per document and is not reported when spent (`BlockTracker.spend`, `AsciidocFormatter`): it needs about 50,000 table cells, far above the largest document of this repository; the effect is a missed blank line, and the degrade is documented.
- **PLAN-AR-26 L3-1**, a disabled descriptor hides an enabled one of the same id (`DomainCatalog.of`): it needs two descriptors with one id, and no production code of this repository or of `plan-marshall-mcp` calls the method yet.
- **PLAN-AR-26 L3-2**, two rules read an optional skill by its short name and by its full name (`DomainDescriptorValidator`): it needs two domains with a skill of the same short name.
- **PLAN-AR-26 L3-3**, another refusal hides the missing detection rule (`ShippedLabelsCheck.validateDescriptors`): the descriptor is refused anyway, and the second violation shows once the first is fixed.
- **PLAN-AR-26 L3-4**, the module fallback looks for the literal `pyproject.toml` (`ModuleDiscovery.isPyprojectModule`): the one shipped record of that family uses that name.
- **PLAN-AR-27 L3-1**, the two-argument `ModuleGraph.allEdgesKnown` has no caller: dead code without effect.
- **PLAN-AR-27 L3-2**, `FileNeighbours` takes the resolver list outside the test seam: the default of the seam is the same list, so the answer is the same.
- **PLAN-AR-27 L3-3**, a Javadoc line of 140 characters (`IgnoredPathSource`): style.
- **PLAN-AR-28 L3-2**, the native-image guard does not see a schema name handed to a loader in another class (`CatalogueNativeImageTest`): ADR `core-catalogue/005` names this limit.

The entries those records grade `info` need no disposition: each states correct behaviour or a point with no effect.

## Folded into a staged plan

- **PLAN-AR-23 L3-2** (graded major since the re-read), a baseline warning withholds the row of a debt-only red: PLAN-AR-29 deliverable 1, landed (#1194).
- **PLAN-AR-28 L3-1**, a second `baseline_red` row with other failures is not written: PLAN-AR-29 deliverable 2, landed (#1194).
- **PLAN-AR-23 L3-3**, the second cause of a failed settlement step is lost: PLAN-AR-29 deliverable 3, landed (#1194).
- **PLAN-AR-04 L3-6** (graded major on 2026-12-24 as PLAN-AR-29 L3-1), a run time in a message makes a base failure plan-caused: PLAN-AR-30 deliverables 1 and 2, landed (#1219).
- **PLAN-AR-29 L3-6**, the Javadoc of `PM_RUNTIME-207` says no later step runs (`RuntimeLogMessages`), which `JobSettlement.settle` refutes: PLAN-AR-30 deliverable 4 (folded in 2026-12-24, after PLAN-KIT-07 had landed), landed (#1219).
- **PLAN-AR-30 L3-4 and L3-5**, a repeated test counted twice and a method only tests call: PLAN-AR-31 deliverable 5, landed (#1230).
- **PLAN-AR-04 L2-3** (graded major on 2026-12-24), a run with a test filter can be stamped fresh, and **PLAN-AR-04 L3-9**, a dimension that did not run is named nowhere: PLAN-AR-31 deliverable 2, landed (#1230).
- **PLAN-AR-13, the junk key of the Maven tree** (graded major on 2026-12-24): PLAN-AR-31 deliverable 3, landed (#1230).
- **PLAN-AR-13, `buildSrc` and `from files` outside the Gradle job key** (graded major on 2026-12-24): PLAN-AR-31 deliverable 4, landed (#1230).
- **PLAN-AR-12, the Javadoc of `ModuleDiscoverySnapshot`**, and **PLAN-AR-27 M-3**, a library version in `core-architecture.adoc` (false claims): PLAN-AR-31 deliverable 5, landed (#1230).
- **PLAN-AR-31 L3-1 to L3-4**, no evidence for npm, Python and several failing Maven modules, a false sentence on the failing count and the Maven tree in other characters: PLAN-AR-32, landed (#1247).
- **PLAN-AR-32 L3-1 to L3-6 and L2-1 to L2-3**, runs that broke off, the shipped npm and Python commands, Jest's `todo` and deprecation block, and the documents: PLAN-AR-33, staged.

## Dropped

None.

## Blocked outside

- **`plan-marshall-mcp`:** the producer of `DiscoveryJobKey.decision` (PLAN-AR-13), and the native build that shows whether the schema loaders of `LimitProperties` and three others need a registration (PLAN-AR-26; it has no row of its own in `doc/plans/owed-outside.adoc`).
- **The closure epic of this repository:** the `ci:checks` example of `SeededWaitBudget` (PLAN-AR-05 L1-2), to be reported on the operator's word.

## Open (to be dispositioned)

- **PLAN-AR-29 L2-1**, the landing message calls a test a pin that fails at the base: a record error without effect on the code. Recommendation: accept.
- **PLAN-AR-29 L3-4**, warning lines that look like test failures can count as proven failing tests (`ChangeLedgerRowStep.unattributedFailingTests`): needs the adapter to state a wrong fact. Recommendation: accept; PLAN-AR-30 deliverable 2(d) changes the same count.
- **PLAN-AR-29 L3-5**, the duty to keep secrets out of a fault's message stands on `GateInputs` and not on `SettlementStep.Outcome.Failed`. Recommendation: one Javadoc sentence with the next change of that file.
- **PLAN-AR-05's feed** (watch in `epic.md`): the `ci:checks` example of `SeededWaitBudget`, the escalation a killed retry clears, and the throwing probe of `TimingObservationStep`. Recommendation: report the example to the closure epic, accept the other two.
- **PLAN-AR-30, residue 1, 3, 4 and 5** (`landings/PLAN-AR-30.md`): no execution scope and no count for an unmeasured run, a generic result line beside coverage debt, equal totals of two modules, located lines of an erroring test. Each fails closed or needs a cut log. Recommendation: accept.

- **PLAN-AR-31 L3-5**, the separator of a Jest title in the text of a Maven or Gradle failure counts as the name of a test (`BuildToolLines.isFailingTest`): no wrong row was found. Recommendation: accept.
- **PLAN-AR-31 L3-6**, `gradle.lockfile` and the wrappers' properties files are outside the discovery key: versions may be old, the edges between modules are not affected. Recommendation: accept.
- **PLAN-AR-31, residue** (`landings/PLAN-AR-31.md`): a Gradle test process that crashes after its count line, the parts of an included build outside the key, a test of the same name in another module, and the plugins and source sets of an unreported Gradle project. The first was not reproduced; the others are stated limits. Recommendation: accept.
- **PLAN-AR-32, discovery facts recorded before the change** are reused until a descriptor, the template or the environment changes (`DiscoveryJobKey`): a Maven tree in other characters that was recorded as empty stays so until then. It needs a project that sets the `tokens` parameter, and the key is part of a stored form. Recommendation: accept.
- **PLAN-AR-32, residue on the safe side** (`landings/PLAN-AR-32.md`): two Jest runs in one log that fail different tests of one file, a Jest header with the run time in the file name, a test whose text repeats Jest's own words, coloured `tsc` output, and L2-4 (the cut is asserted for one case each). Recommendation: accept.
- **PLAN-AR-32, Gradle's parser does not receive the cut** (`BuildLogParsers.compiled`): the failed tasks are named at the end of the log, which a cut keeps; a report longer than the kept tail was not examined. Recommendation: accept.

## Recommended for acceptance, waiting for the operator's word

The minors of PLAN-AR-01 to PLAN-AR-28 without a carrier, re-read at `e04964031` on 2026-12-24 by two read-only leaves; the orchestrator re-read the points that were raised, not each one below. Each is still true of the code and small. Fixed ones, and those that concern only a spec, a count or the narrative of a landing, are not listed.

**Tests that pin less than they could (the code is right):**
- PLAN-AR-01 L2-3 (only upper bounds asserted), L2-4 (one of two collision notes asserted).
- PLAN-AR-02 L2-5, L2-6, L2-8 (untested refusals and one message); test data that is not seed-reproducible.
- PLAN-AR-07 L2-5; PLAN-AR-12 the `ReadGuard` and the oversize test; PLAN-AR-13 the fallback keys, the lock and the corrupt fact; PLAN-AR-15 the shallow template tests.
- PLAN-AR-26 L2-2 to L2-5; PLAN-AR-27 M-1, M-2, M-4.
- Literals or style in the tests of PLAN-AR-06, 09, 10, 11, 14, 19, 21 and 26; PLAN-AR-20 the nested control and `assumeFalse`; PLAN-AR-04 L2-2, L2-4; PLAN-AR-05 L2-3, L2-5; PLAN-AR-09 L2-6.

**Needs an input no project here has, and fails closed or loudly:**
- PLAN-AR-02 L3-2, L3-3, L3-5, L3-6, the raw order of globs, the empty prefix; PLAN-AR-06 L3-8.
- PLAN-AR-07 L1-2, L3-2, L3-4, L3-5, L3-7; PLAN-AR-12 L3-2 to L3-6, L3-8, the npm negation.
- PLAN-AR-13 the `closed` flag, the quadratic depth, the path folding, the `projectDir` join; PLAN-AR-18 L3-2 to L3-5.
- PLAN-AR-22 D-5, D-6, D-9, D-11, D-12; PLAN-AR-04 L3-5, L3-7, L3-8, L3-11, L3-13, L3-14; PLAN-AR-05 L3-2 to L3-6.
- PLAN-AR-09 L3-1, L3-2, L3-3, L3-5, L3-6 and the `testId` residue; PLAN-AR-10 the reactor and lifecycle rows, the labels of skipped tests, long paths and the spaced Jest suite.
- PLAN-AR-11 L3-8, L3-10; PLAN-AR-14 L3-2; PLAN-AR-16 M-1, M-2; PLAN-AR-19 L3-6; PLAN-AR-20 L3-14 and the four backticks; PLAN-AR-21 L3-3, L3-4, L3-5; PLAN-AR-23 M-2, M-3, M-4.

**Documented or decided as it is:**
- PLAN-AR-12, Maven modules a profile declares are no modules, so their files belong to the root module: pinned by a test, stated in ADR `core-discovery/005`, and reported by a diagnostic.
- PLAN-AR-12 L3-7 (`input_digest`, the operator's answer Q4); PLAN-AR-02 the refusal rule of `ResolverEnablement` without an ADR.
- Layering, annotations, class size, performance and missing `throws` of PLAN-AR-02, 06, 11, 12, 13 and 26: no effect on an answer.

**Not checked by the re-read, because each needs a run or was not found:** PLAN-AR-12 the reactor on a case-insensitive file system and L3-10 (resource use); PLAN-AR-13 the malformed carried entry; PLAN-AR-15 the `.gitignore` control; PLAN-AR-18 L3-8 (cost).
