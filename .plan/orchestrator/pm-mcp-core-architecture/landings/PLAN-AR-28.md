# Landing Analysis: PLAN-AR-28 — Closing leftovers: docs, tests, registration, debt-only red

epic: pm-mcp-core-architecture
workstream: WS-05
pr: #1178 (merge `d2ef3cde528f0e3849cd99c56b9a25090927589c`, on `origin/main`, its parent is #1179 `4b16b169a`)

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-23 from the inbox message `rb-ar-28-closing-leftovers-docs-tests-and-registration-001.md` (the first `/land-spec` run of this epic, stamped 2026-12-23T02:06:55Z, harness `claude`, model `claude-fable-5-2`), after verifying its claims against git, the CI abstraction and the merged code. A claim of the run is a lead, never a fact.

## Deliverable Fidelity vs Spec

PR #1178 is `merged` at `d2ef3cde5` (`ci pr view`, `ci pr queue-state`; merge-group run 51222445105 succeeded); 23 files, +925/-189. The run reports `deliverables_done=7` of 7. The reading agrees: 27 of 27 lettered conditions met.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 Probe-count test demonstrated, end-to-end test renamed | shipped | `PathConfinementTest.java:677-700` (the short control has its own bound), `AsciidocLinkCheckerTest.java:1042` |
| D2 Two documentation-verb tests can fail | shipped; one premise of the spec was wrong (L1-1) | `AsciidocLinkCheckerTest.java:918-941`, `AsciidocFormatterTest.java:761-793` |
| D3 Traceability states what the code does | shipped | `doc/Traceability.adoc:6904-6954` |
| D4 The registration names what `src/main` loads | shipped, with more than the Done-when asked: the reason of the exemptions is guarded too | `resource-config.json`, `CatalogueNativeImageTest.java:70-205,300-325`, ADR `core-catalogue/005` |
| D5 The narrowing caller's obligation is a row | shipped | `owed-outside.adoc:1500-1504` at `origin/main` |
| D6 A debt-only red needs the supplied fact | shipped | `ChangeLedgerRowStep.java` (`GateInput.coverageOnlyFailure`, `failedRowOfUnexplainedRed`), `BaselineRedRow.java:161-179,195-214`, ADR `core-build/024` |
| D7 What PLAN-AR-23 left open | shipped; (a) needed a package-private seam the spec did not foresee (L1-2) | `ChangeLedgerRowStepTest.java:672-755`, the register rows, `doc/Traceability.adoc:4409-4481` |

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze` surface) at the merge commit, by reading, no build, no test run, no write. The spec and the run's narrative reached it as data; it opened no `.plan/` path and fetched nothing.

- **Dispatch:** one read-only leaf per landing — reason: seven deliverables with 27 lettered conditions over 23 files.
- **Verdict:** layer 1 findings — 1 minor, 1 info, both defects of the spec; layer 2 — clean but for infos; layer 3 findings — 2 minors, 1 of them older than this plan.
- **Re-read by the orchestrator at the merge commit:** `ChangeLedgerRowStep.java:95-235,495-690`, `BaselineRedRow.java:30-55,145-214`, `CatalogueNativeImageTest.java:55-345`, ADR `core-catalogue/005` (whole), `AsciidocLinkChecker.java:680-712`, the three changed documentation and confinement tests, `concurrentSettlementsStampOnce`, the folded register rows, the PLAN-AR-21, -24 and -28 entries of `doc/Traceability.adoc`, and `BarrierEvaluator.java:335-397`, which the leaf did not name. The rest of the `checked` rows are the leaf's.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | D2(a): "the generated id is then still reachable" when the attribute value becomes a pending explicit id | checked | refutes | `AsciidocLinkChecker.java:703` adds no generated id beside a pending one; the run found and corrected it. A defect of the orchestrator's spec, minor |
| L1-2 | D7(a) asks for a fault inside the population check, which no `GateInput` value can raise; the Expected Surface lacks ADR `core-build/022` and ADR `doc/adr/035`, both forced by D6 | checked (leaf) | refutes | `ChangeLedgerRowStep.java:108-124`; info |
| L1-3 | every other claim label, both HYPOTHESIS claims included | checked (leaf) | confirms | parent `4b16b169a`; `plan-marshall-mcp` at `3fd928b` |

**Layer 1 verdict:** findings — 1 minor, 1 info, both of the spec.

### Layer 2 — Implemented

No condition is unmet and no file of the diff is unexplained. Outside the declared surface, each disclosed: `pm-core/README.adoc`, ADR `core-build/022`, ADR `doc/adr/035` (six line numbers), unused lambda parameters in three touched tests.

| Finding | Severity | What is wrong | Evidence |
|---------|----------|---------------|----------|
| L2-1 | info | `concurrentSettlementsStampOnce` fails when the duplicate check is removed, but not when the ledger lock is: the second settlement runs whole while the first waits before its transaction | `ChangeLedgerRowStepTest.java:702-755` |
| L2-2 | info | the context of ADR `core-catalogue/005` lists two callers of the accessor; this commit adds a third, the guard itself (a test, so the reason "by tests only" holds) | ADR `core-catalogue/005`, `CatalogueNativeImageTest.java:91` |

**Layer 2 verdict:** clean but for two infos. The mutation runs and the failing-at-base runs are not shown by reading; by reading, each described mutation makes its test fail.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ChangeLedgerRowStep.java:528-540` (`stampRed`), the same at the parent; reported by the run as its finding b | a second all-baseline red of the same gate on the same tree whose accepted failures, base commit or proof source differ from the recorded row | nothing is appended and the report says the row is present, so the new fingerprints are lost. `BarrierEvaluator.coveredByBaseline` (`BarrierEvaluator.java:386-397`) takes the union of all baseline rows of the tree (`baselineRowsUnionCoverCheck` pins it), which this writer never supplies: a failure present on the base can end the barrier `ci_failed`. It fails closed, a merge is held and none is let through. The merge base practically cannot differ, because `HEAD` is an input of the tree digest; a repeat run is rare, because the recorded row makes the tree fresh; the step has no production caller yet | minor |
| L3-2 | `CatalogueNativeImageTest.java:308-325` | `CompiledDefaults` or `ConfigFileReader` hands its constant to a loader in another class | the guard stays green. ADR 005 names the limit itself ("outside that scan ... caught by the native build owed outside"), so it is no false claim | minor |

No defect was introduced by the split of `stampRed`, `GateReading`, `PopulationEvaluator` or the new component. No wrong suppression across kinds or outcomes: a failed `build` row does not suppress a later `baseline_red` row, nor the reverse.

**Layer 3 verdict:** findings — 2 minors. The leaf rated L3-1 by the freshness gate alone; the reader at the merge barrier was found on the orchestrator's re-read and does not change the severity, because the effect fails closed and the trigger is rare.

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` and `effort`; the operator's word of 2026-12-21 covers both, no defect is recorded.
- Review gate re-read 2026-12-23: 0 unresolved threads, 0 body findings, `merge_allowed: true`. The run counts 5 body findings (1, 2, 2) and answered each on the pull request; the gate's parser does not count findings that only stand in a CodeRabbit body.
- Sonar re-read: `count_status: undecidable` (`head_revision_unavailable`, the branch is deleted), the analysis stands at the merge head `801df2dc4`; the run's `0` is **not re-verified**.
- Disclosed by the run: no reviewer saw `b97c6dc8b` (unused lambda parameters) and the merge `801df2dc4`; the five local builds ran to the end at `b97c6dc8b`, not at the merge head, whose evidence is the checks and the merge-group run. The stricter review clause of the spec is therefore met up to `b25a2af6e` only.
- No `Co-Authored-By` trailer, on an instruction of the run's session against `CLAUDE.md`.
- First `/land-spec` run: `verify -Ppre-commit` took 30 to 48 minutes and finished only with `--timeout 4800`; a local cycle of about 80 minutes did not converge while `main` moved four times.
- `guard.log` does not exist, so no guard entry could be read.

## Routing and Merge Behavior

Merged through the merge queue. One conflict with `main` in `doc/plans/owed-outside.adoc` (both sides appended rows, both kept), which the overlap prompt of 2026-12-22 had predicted; the predicted overlap with PLAN-CL-82 in `ChangeLedgerRowStep.java` gave no conflict of text but moved the lines ADR 035 pins. No declared surface is to be corrected for a live plan.

## Reconciliation Actions

- No blocker, no major, no false claim, no test that cannot fail: nothing is staged (R22 points 1 and 4).
- L3-1 and L3-2 join the layer-3 minors that are staged only on the operator's word.
- Findings of the run that belong to others, listed in the anchor for the operator: (c) ADR 035 pins catch sites by line number, so every plan that edits a listed file pays for it; (d) `verify -Ppre-commit` still rewrites files on `main` (`ShortLandingTest`, `ShortLandingGitPrimitive` and its test, three tests of `runtime/ingest`), from closure plans; (e) four tests fail on macOS on `main` (`UnitPlacementTest` three, `EpicWorktreeTest.deletedWorktreeRecreated`), green on Linux. (a), how the phase caller tells a temporary domain from a held one, is named in the register row as the recipient's decision.
- PLAN-AR-23, -24 and -26 finding entries and the PLAN-AR-07 owed row of `epic.md` close with this landing; WS-05 has no live row left.
