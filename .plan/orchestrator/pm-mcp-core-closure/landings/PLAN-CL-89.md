# Landing Analysis: PLAN-CL-89 — The staging check's members and its population

epic: pm-mcp-core-closure
workstream: WS-03
pr: #901 (merge commit `99bd5e2ca`)

> Landing record, written by `analyze` on 2026-12-13 from the inbox message `rb-cl-89-epic-staging-check-members-and-population-001.md`
> (revision 1) after the claims were checked against git, the CI abstraction and the merged files. `review-gate`: 0 unresolved
> threads, 0 body findings, `merge_allowed: true`. The green builds, the Sonar figure and the test-first failing runs were not
> re-measured here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — an unordered member whose surface cannot be evaluated refuses the candidate, naming every such member (operator: refuse, fail closed) | shipped | `EpicStagingCheck.checkAgainst` collects every unordered live member's undeclarable entries and refuses; an ordered member is skipped in either direction (`isMember`); re-read at `99bd5e2ca`. |
| D2 — the population names its epic, a foreign row is refused (operator: option A) | shipped, by form | `EpicPopulation` and `foreign_population_row` exist and the foreign check runs first (re-read); `EpicPopulation.of` stamps every row with the population's own epic id, so the documented one-queue read cannot produce a foreign row (ADR `workflow-epic/004` says so). |

Surface delta: 11 declared, 15 touched, 4 undeclared (`doc/plans/owed-outside.adoc` and three specification parts that only add
`foreign_population_row` to refusal lists, all named in the lane's Residue), 0 declared and untouched. None of the R19 "not surface"
files (`EpicQueueRow`, the queue schema, `DeclaredSurface.java`, `EpicActGuard.java`) was touched.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), no build, no test run. The orchestrator re-read the mixed-refusal branch of
`EpicStagingCheck.checkAgainst` and the `check` entry at `99bd5e2ca`. Points not re-read are the leaf's and are marked.

- **Verdict:** layer 1 — 1 minor; layer 2 — 1 minor; layer 3 — 6 minor (one cosmetic). No blocker, no major. No test that cannot
  fail: the three new D1 tests, `foreignEpicRowRefused` with its matched control, and `orderedThroughTerminalRow` bite (leaf).

### Findings (all minor, none placed; they stay in this record)

- **L3-1 (minor, re-read, close to major):** in the mixed case — an overlap and an unevaluable member in one population — the
  refusal answers `surface_overlap` with the overlapping plans and the unevaluable members in one sorted list and the paths merged
  (`EpicStagingCheck.java:97-103`, `refusedPlans`/`refusedPaths`). A client cannot tell which plan is to be re-cut and which has an
  undeclarable surface to repair, and the recovery text says nothing about repairing a surface. The spec's "named separately" holds only
  for the non-mixed refusal; ADR `workflow-epic/002` item 4 ("a single repair pass covers it") and the Javadoc overstate this. It is
  a lossy contract, not a fail-open one; `overlapAndUndeclarableMember` pins the merged form. Worth knowing when PLAN-CL-08, -10 and
  -11 call the check.
- **L1-1 (leaf):** the specification (`08-epic-coordination`, § Staging-Time Surface Disjointness item 2) does not say which code a
  mixed refusal carries; only ADR `002` item 4 and the watch entry do.
- **L2-1 (leaf):** the documentation repository's closed refusal table (`mcp-tools/04-errors-and-testing.adoc`, rows 208-212) lists
  only `surface_overlap` and `surface_undeclared`, while four specification parts now say `stage` refuses with
  `foreign_population_row`; `owed-outside.adoc` records only the `plan-marshall-mcp` registration. Owed to the documentation
  repository's register; not a defect of this repository's code.
- **L3-2 (leaf):** the D2 guard is inert on the documented path (`EpicPopulation.of`); the ADR admits it, the record Javadoc ("the epic
  of the queue file it came from") is true only for a caller that builds `Member`s itself, and the landing reports D2 "Met" without
  saying so.
- **L3-3 (leaf):** the `EPIC_ID` pattern is duplicated in `EpicPopulation.java:44` and `pm-core` `EpicHeader.java:61`; only the
  `EpicHeader` copy has a parity test.
- **L3-4 (leaf):** the unconditional claims "whatever its state" (a foreign row of another status) and "before anything is compared"
  (a foreign row plus an overlap, or plus an undeclarable candidate) are untested; an undeclarable member ordered the other way or
  transitively is untested.
- **L3-5 (leaf):** the `PM-WATCH-DISP-16` Guard reports the hazard as covered; an unordered live member with an undeclarable surface
  still refuses every unordered candidate, as ADR `002` Context says.
- **L3-6 (leaf, cosmetic):** `EpicPopulationTest.java:20-21` has a double blank line the lane's round 1 had withdrawn.

## Leftovers

No major, no false claim and no test that cannot fail: nothing is placed under the standing rule. L3-1 is the item to watch: if
PLAN-CL-08 or PLAN-CL-10 needs the two causes told apart, it becomes a deliverable of the plan that calls the check.
