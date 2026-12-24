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
- **PLAN-AR-04 L3-6** (graded major on 2026-12-24 as PLAN-AR-29 L3-1), a run time in a message makes a base failure plan-caused: PLAN-AR-30 deliverables 1 and 2.
- **PLAN-AR-29 L3-6**, the Javadoc of `PM_RUNTIME-207` says no later step runs (`RuntimeLogMessages`), which `JobSettlement.settle` refutes: PLAN-AR-30 deliverable 4 (folded in 2026-12-24, after PLAN-KIT-07 had landed).

## Dropped

None.

## Blocked outside

None entered yet.

## Open (to be dispositioned)

- **The other minors kept in the landing records of PLAN-AR-01 to PLAN-AR-28** (the sections "Minors kept here" and the layer-1 and layer-2 minors): not walked yet. They are dispositioned here before the epic closes.
- **PLAN-AR-29 L2-1**, the landing message calls a test a pin that fails at the base: a record error without effect on the code. Recommendation: accept.
- **PLAN-AR-29 L3-4**, warning lines that look like test failures can count as proven failing tests (`ChangeLedgerRowStep.unattributedFailingTests`): needs the adapter to state a wrong fact. Recommendation: accept; PLAN-AR-30 deliverable 2(d) changes the same count.
- **PLAN-AR-29 L3-5**, the duty to keep secrets out of a fault's message stands on `GateInputs` and not on `SettlementStep.Outcome.Failed`. Recommendation: one Javadoc sentence with the next change of that file.
- **PLAN-AR-05's feed** (watch in `epic.md`): the `ci:checks` example of `SeededWaitBudget`, the escalation a killed retry clears, and the throwing probe of `TimingObservationStep`. Recommendation: report the example to the closure epic, accept the other two.
