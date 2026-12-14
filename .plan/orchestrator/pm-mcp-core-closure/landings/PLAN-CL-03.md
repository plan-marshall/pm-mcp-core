# PLAN-CL-03 landing — generated builder check and doubles baselines

PR #909, merge commit `88e1d73ff` (2026-12-14). Review gate: 0 unresolved threads, 0 body findings,
`merge_allowed: true`. Lane plan id: `rb-cl-03-generated-builder-check-and-doubles`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read M1 and m5 at the merge commit.
The mutation runs on `01f3ad2cd` and the 15111-test figure of the landing message were not re-run.

## Verdict

Substantively met, one major, no blocker. Placed in PLAN-CL-92 (deliverable 4).

## Surface

23 files touched. Declared 17, declared and touched 15, declared and untouched 2 (`doc/adr/README.adoc` and ADR 007,
both already true as the spec's own hypothesis says). Undeclared 8, all justified: the six `generated-builder-*.txt`
data files, the pm-runtime `assertion-message-allow-list.txt`, and the generated
`.opencode/rules/plan-marshall-standing-rules.md` copy of `CLAUDE.md`. No production code or pom touched.

Verified: the three `GeneratedBuilderContractTest` copies differ only in package, imports and
`WITHOUT_LOMBOK_BUILDER`; ADR 034's figures reproduce (2765 added, 3392 deleted, 627 net); none of the 24 retention-row
records is in a refusal or null-placeholder exception file; the two stale test names are replaced; the ADR 025 xrefs
are fixed.

## Major (placed)

- **M1 (verified), PLAN-CL-92 D4:** the alternating boolean placeholder `index % 2 == 0`
  (`GeneratedBuilderContractTest.java:372`, three copies) is `false` at every odd index, the builder default, so a
  dropped setter of a boolean at an odd position builds equal to the constructor value and the check stays green; the
  old all-`true` placeholder caught it. The spec asked for alternation, so this is a trade-off the plan never reported;
  ADR 034 names the loss for `WebState` only.

## Minors (kept in this record only)

- m1: a container whose element type has no placeholder (`Map<String,Object>`, `List<JsonNode>`) is generated empty,
  so it is neither populated (D1) nor detected as the null case (D2).
- m2: the D4 clause "reads the repository root ... if it still reads `src/test/java` relative to the cwd" is built for
  the production roots only; `src/test/java`, `BASELINE` and `isDataEnum` stay cwd-relative (fails closed by throwing
  from the wrong cwd).
- m3: pm-runtime `FROZEN_DEBT` still lists the two `ManualTimers` entries that moved to `CLOSED_LIST`
  (`WorkerEndingTest`, `WorkerLossDetectionTest`), so the pinned set is not the pure frozen debt.
- m4: the data-type class admits any `*Outcome` or `*Reason` enum from a baseline line alone; neither statelessness nor
  an ADR amendment is checked, and `CLOSED_LIST` is an editable set with no tie to ADR 026.
- m5: `assertEquals(closed + dataTypes + frozenDebt sizes, baseline().size())` is tautological (the three sets come
  from one `if / else if / else`); it can never fail.
- m6: the `null`/`validated` reasons and null component names in the refusal and null-placeholder resource files are
  never read; the null exception exempts the whole record, so a second null component passes; a stale entry is not
  detected; 125 pm-core records are covered by refusal parity only.
- c1, c2 (cosmetic): the class Javadoc sentence on a nested record deeper than four levels is true only when the
  constructor refuses; "this plan deletes no further test" sits in an ADR, and ADR 026's old text stands beside the
  pinned-set wording.
