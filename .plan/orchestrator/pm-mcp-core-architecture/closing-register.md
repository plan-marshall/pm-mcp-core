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

Accepted by the operator on 2026-12-26 ("yes" to the recommendation of the orchestrator). Each is still true of the code unless the line says otherwise; the details are in `landings/PLAN-AR-NN.md`.

- **PLAN-AR-29 L2-1**, the landing message calls a test a pin that fails at the base: a record error without effect on the code.
- **PLAN-AR-29 L3-4**, warning lines that look like test failures can count as proven failing tests (`ChangeLedgerRowStep.unattributedFailingTests`): needs the adapter to state a wrong fact.
- **PLAN-AR-05's feed:** the escalation a killed retry clears, and the throwing probe of `TimingObservationStep`.
- **PLAN-AR-30, residue 1, 3, 4 and 5:** no execution scope and no count for an unmeasured run, a generic result line beside coverage debt, equal totals of two modules, located lines of an erroring test. Each fails closed or needs a cut log.
- **PLAN-AR-31 L3-5, L3-6 and residue:** the separator of a Jest title in a Maven or Gradle failure, `gradle.lockfile` and the wrappers' files outside the discovery key, a Gradle test process that crashes after its count line, included builds, equal test names, unreported Gradle projects.
- **PLAN-AR-32, reused discovery facts and residue on the safe side:** facts recorded before the change stay until a descriptor changes; two Jest runs in one log, a test that repeats Jest's own words, coloured `tsc` output.
- **Needs an input no project here has, and fails closed or loudly:** PLAN-AR-02 L3-2, L3-3, L3-5, L3-6, the raw order of globs, the empty prefix; PLAN-AR-04 L3-5, L3-7, L3-8, L3-11, L3-13, L3-14; PLAN-AR-05 L3-2 to L3-6; PLAN-AR-06 L3-8; PLAN-AR-07 L1-2, L3-2, L3-4, L3-5, L3-7; PLAN-AR-09 L3-1, L3-2, L3-3, L3-5, L3-6 and the `testId` residue; PLAN-AR-10 the reactor and lifecycle rows, the labels of skipped tests, long paths and the spaced Jest suite; PLAN-AR-11 L3-8, L3-10; PLAN-AR-12 L3-2 to L3-6, L3-8, the npm negation; PLAN-AR-13 the `closed` flag, the quadratic depth, the path folding, the `projectDir` join; PLAN-AR-14 L3-2; PLAN-AR-16 M-1, M-2; PLAN-AR-18 L3-2 to L3-5; PLAN-AR-19 L3-6; PLAN-AR-20 L3-14 and the four backticks; PLAN-AR-21 L3-3, L3-4, L3-5; PLAN-AR-22 D-5, D-6, D-9, D-11, D-12; PLAN-AR-23 M-2, M-3, M-4.
- **Documented or decided as it is:** PLAN-AR-12, Maven modules a profile declares (ADR `core-discovery/005`), and L3-7 (the operator's answer Q4); PLAN-AR-02 the refusal rule of `ResolverEnablement` without an ADR; layering, annotations, class size, performance and missing `throws` of PLAN-AR-02, 06, 11, 12, 13 and 26.
- **Of the weak tests, no test to write:** PLAN-AR-04 L2-2 (`GateScope` has no caller yet), PLAN-AR-09 L2-6 (a wrong test name in a spec), PLAN-AR-20 `assumeFalse`, and the literals of `PopulationCheckTest`, which PLAN-AR-33 changes.
- **Fixed since their record, found at `9d2fbb661`:** PLAN-AR-27 M-2, PLAN-AR-15 the shallow template tests, PLAN-AR-13 the lock, PLAN-AR-11 the `modules` and digest tests, PLAN-AR-04 L2-4 the coverage failures, and the literals of PLAN-AR-14 and of `AsciidocLinkCheckerTest`.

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
- **PLAN-AR-32 L3-1 to L3-6 and L2-1 to L2-3**, runs that broke off, the shipped npm and Python commands, Jest's `todo` and deprecation block, and the documents: PLAN-AR-33 deliverables 1 to 4, landed (#1308).
- **PLAN-AR-29 L3-5** (the duty to keep secrets out of a fault's message), **PLAN-AR-05 L1-2** (the example key of `SeededWaitBudget`), and of PLAN-AR-32 **L2-4** (the cut asserted for one case each), **Gradle without the cut** and **the run time in the header of a Jest suite**: PLAN-AR-33 deliverable 7, landed (#1308). The example key was right all along.
- **The finding of the kit epic (`pm-mcp-core-kit-001`)**, a domain rule on a file never holds: PLAN-AR-34 deliverable 1, landed (#1313).
- **The weak tests** (operator, 2026-12-26), PLAN-AR-34, landed (#1313): deliverable 2 takes PLAN-AR-01 L2-3 and L2-4, PLAN-AR-02 L2-5, L2-6, L2-8 and the seed, PLAN-AR-07 L2-5, PLAN-AR-12 the read guard, PLAN-AR-13 the keys and the stored value; deliverable 3 PLAN-AR-04 L2-4, PLAN-AR-05 L2-3 and L2-5, PLAN-AR-20 the nested table and the recorded output, PLAN-AR-26 L2-2 to L2-5, PLAN-AR-27 M-1 and M-4; deliverable 4 the literals of PLAN-AR-06, 10, 11, 12, 21 and 26.

- **PLAN-AR-33 L3-1 to L3-3, L2-1 to L2-6** and the two false sentences of **PLAN-AR-34 (L2-1, L2-2)**: PLAN-AR-35, landed (#1333).
- **PLAN-AR-36 L2-1** (false claim), L2-2, L2-3, L1-4, L3-1 and L3-2: PLAN-AR-39 deliverables 4 and 5, landed (#1375).
- **PLAN-AR-35 L3-1** (older major), L1-3 and L3-3: PLAN-AR-39 deliverables 2 and 3, landed (#1375). **L3-2 and L2-1** (`e2e`): PLAN-CL-122 deliverable 4(d), landed (#1379, #1380).
- **PLAN-AR-37 L1-1 to L1-3, L2-1 to L2-8, L3-1 to L3-7** (three majors, false claims, two tests that cannot fail): PLAN-AR-41, landed (#1387); what it left is PLAN-AR-43.
- **PLAN-AR-39 L3-1 to L3-5** (one major) and **L2-1 to L2-5** (false claims): PLAN-AR-38 deliverables 5(d) and 6, landed (#1392).
- **PLAN-AR-38 L1-2, L1-3, L2-1 to L2-6, L2-8, L2-9, L3-1 to L3-4** (two majors, false claims, a test that cannot fail): PLAN-AR-42, landed (#1399).
- **PLAN-AR-42 L2-1 to L2-5, L3-2, L3-3** (false claims, weak tests, two minors): PLAN-AR-40 deliverable 6, added 2027-01-02.
- **PLAN-AR-41 L2-1 to L2-8, L3-1 to L3-7** (three majors, false claims, two tests that cannot fail): PLAN-AR-43, staged 2027-01-02.

## Dropped

None.

## Blocked outside

- **`plan-marshall-mcp`:** the producer of `DiscoveryJobKey.decision` (PLAN-AR-13), and the native build that shows whether the schema loaders of `LimitProperties` and three others need a registration (PLAN-AR-26; it has no row of its own in `doc/plans/owed-outside.adoc`).

## Accepted by the operator on 2026-12-29

The operator accepted all seven groups as they are (handle-open, question 3, option 1). Read by the orchestrator at `0a4367daf` on 2026-12-28, the last two at the commits they name. No plan carries them.

- **PLAN-AR-12, the reactor on a case-insensitive file system:** a `<module>App</module>` over the directory `app` is not recognised, and a diagnostic says so for the descriptor (`ModuleDiscovery.modulePaths`). The same project does not build on Linux.
- **PLAN-AR-12 L3-10 (resource use) and PLAN-AR-18 L3-8 (cost):** a descriptor holds at most 1 MiB, third-party trees are left out, and the declared test roots are parsed once per descriptor since then. What remains grows with the number of descriptors and the depth of the tree, not with the number of files. Not measured on a very large project.
- **PLAN-AR-13, the malformed carried entry:** carried on and written anew by the next job of its template; nothing here reads it (`landings/PLAN-AR-34.md`, Residue).
- **PLAN-AR-15, the `.gitignore` control:** the crawl reads no `.gitignore`; it is handed the ignored paths (`IgnoredPathSource`), which the assembly supplies, so its test can only hand paths over.
- **PLAN-AR-34, residue and L2-3 to L2-6:** three points of the shared file lookup that are older than the plan, the named holes of three test guards, and four minors of its tests.
- **PLAN-AR-33, residue and minors** (read at `9b1dc6f8f`): pytest's passing summary counts beside a tool that never started, which needs a chain that ignores the failure; `jest --logHeapUsage` may leave the run time in the file of a failure, which then counts as the plan's; literal module paths in `FootprintLabelsTest`.
- **PLAN-AR-35, residue and minors** (read at `4b2c0ac2b`): L1-1 and L1-2, two wordings of its spec; L3-4, a test that prints a line of Jest's report to the console; L3-5, a console line that starts with `●` makes a passing run red; Jest's agent reporter, its block `Multiple configurations found:` and the console form up to Jest 24. All but L3-4 fail closed, and L3-4 needs a contrived output.

## Accepted by the orchestrator on 2026-12-30

Decided in handle-open above the threshold (85), read at `256b12047`; the operator can overrule it. No plan carries them.

- **PLAN-AR-36, residue and minors:** L1-1, a literal of a test that no production code can contradict, because it guards the fixture units; L1-2, the CI list asks each row for a link or a citation; L1-3 and L2-4, two enumerations that are one class short while the rule beside them covers it; L1-5, how the proof was made; L3-3 and L3-4, forms of a path no test uses and two classes of one name, of which there are none; L3-5, a document an ADR links to that is moved by a pull request without a build, which ADR 016 and `land-spec` name; a time limit of two seconds in `RuleTableStageTest` that a loaded machine missed once.

## Accepted by the orchestrator on 2026-12-31

Decided in handle-open above the threshold (85), read at `04f9c027c`; the operator can overrule it. No plan carries them.

- **PLAN-AR-37, minors:** L1-4, a wrong rule number in a spec that has landed; L2-9, a landing message that lists changes another plan had brought; L3-8, a direct npm call that nothing here builds; L3-9, three spellings TOML refuses and the reader accepts, older than the plan and without an effect on a name; an old constructor in the test class `SchemaPins`.

## Accepted by the orchestrator on 2027-01-01

Decided in handle-open above the threshold (80), read at `4d3f4aab5`; the operator can overrule it. No plan carries them.

- **PLAN-AR-39, minors:** L1-1, a suite whose tests ran and whose `afterAll` threw counts as not examined, so its red can lose the base's explanation and stays a failure; L3-6, the same ruff rule twice on one line is filed once, older; L3-7, console text that imitates Jest's own lines, older; the landing message names no file outside the surface.

## Accepted by the orchestrator on 2027-01-02

Decided in handle-open above the threshold (80), read at `2db5405a4`; the operator can overrule it. No plan carries them.

- **PLAN-AR-38:** the unmet clause "no assertion changed" and L1-1, a contradiction of its own spec; L2-7, a message that names one changed assertion of several; L3-5, a required `ci_check` is never fresh, which fails closed and has no writer here.
- **PLAN-AR-41:** L1-1 and L1-2, two labels of its spec.
- **PLAN-AR-42** (read at `2d1f599e2`, threshold 70): L3-1, a major that is older: a Maven run that stops at an old failure of a footprint module proves the whole tree although the modules behind it were skipped (75). ADR `core-build/019` decides it, a test pins it, and the reason is in the landing record. L1-1 and L3-4, minors; the residue of its message.

## Open (to be dispositioned)

None.
