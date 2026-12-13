# Landing Analysis: PLAN-CL-39 — The self-review's submission in its specified shape

epic: pm-mcp-core-closure
workstream: WS-07
pr: #879 (merge commit `661750a0d`)

> Landing record, written by `analyze` on 2026-12-13 from the inbox message `rb-cl-39-self-review-submission-shape-001.md`
> (revision 0) after the claims were checked against git, the CI abstraction and the merged files. `landing-check`:
> `complete: false` — `total_tokens` and `plugin_version` are `unknown` in the lane's facts, so those two figures are not
> measured here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the submission of `review-requirement` as `criteria`, `unclaimed`, `conflicts`, with its statements | shipped-as-specified, met by form | `SelfReviewSubmission.java` carries `CriterionItem`, `UnclaimedItem`, `ConflictItem`, `RoundOutcome`, `validate(submission, intentRecord, ownCallIds)`; the old `ItemKind`/`Verdict`/`Round`/`Status` are gone; `SelfReviewSubmissionTest` holds 31 cases (29 annotated methods, one three-value `ValueSource`); ADR `core-spi/022` is new and `004` is marked superseded; the package file is deleted and its README row reads `done`. The failing run is a test-compile failure at the base (no row's assertion was observed failing); the lane says so itself. |
| No claim that outruns the evidence | shipped-as-specified | own-call conflicts are refused until the id set names them (tested both ways, `test:296-318`); the filing through `PLAN-CL-51`'s seam is stated owed in the watch item, ADR 022 and the PR body. |

Surface delta (`landing-check`, declared 14 / realized 9, `expansion_detected`): the one added path is the new ADR
`core-spi/022-…` (the spec's `NNN` placeholder, filled as R11 requires); the six declared-but-untouched paths are the
four read-only specification and type files, the `NNN` placeholder entry and `ValidationFixtures.java`, which the lane
reports it did not need to touch. Nothing outside the declaration was changed.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, target resolved from `orchestrator.analyze`), by reading only:
no build, no test run, no write. The orchestrator re-read at `661750a0d`: `SelfReviewSubmission.java:160` (`clean()`),
`:222-235` (`outcome()`), `:264-282` (`hasFinding` / `hasNotVerified`), `:308-316` (`MET` branch), `:325-336` (unclaimed
refusals), `SelfReviewSubmissionTest.java:222-236` and `:338-362`, the test-method count, and
`05-finalize-review-metrics-descriptor.adoc:265-271`. Points not re-read are unverified leads. The Sonar figure, the run
ids, the 7178 and 21 test counts and the coverage numbers are the lane's, `not_shown_by_reading`.

- **Verdict:** layer 1 — 1 minor; layer 2 — 6 minor; layer 3 — 3 minor, 2 info. No blocker, no major.

### Layer 1 — Specified

- **L1-1 (minor, checked):** the spec's premise 1(a) says the specification table fixes "the file, the effect and the
  severity" of an unclaimed behaviour. The table row says only that such an item "is filed as a finding at the severity
  of its effect" and names `file` and what it does (`05-finalize-review-metrics-descriptor.adoc:269-271`). The spec's own
  settlement E-7 and its Done-when ("unclaimed items carry `severity`") repair the premise; as written it is false.
- The `OBSERVED` claims about the base type held (`record SelfReviewSubmission(List<ItemResult> results)`, no caller
  outside the test); ADR number 022 is the next free one.

### Layer 2 — Implemented

- **L2-1 (minor, checked):** the specification text still omits the `severity` member that the code requires on every
  unclaimed item (`SelfReviewSubmission.java:332-334`). The plan declared the specification read-only; the developer
  guide, the watch item and the PR body attribute the member to E-7, but no plan or owner for the specification edit is
  named. The specification lives in this repository (ADR 007), so a plan must change it.
- **L2-2 (minor, checked):** `unclaimedBehaviourCarriesItsSeverity` is named for the severity guard of
  `PM-WATCH-PHASE-112` but asserts only `Accepted` and `FINDINGS` with `BLOCKER` (`test:222-236`); no severity value is
  asserted, so the effect-to-severity half of the guard is covered by form only.
- **L2-3 (minor, checked by the leaf, test file only partly re-read):** no test combines a finding with a `not_verified`
  criterion. `outcome()` tests `hasFinding()` first (`:227-231`), so the code is right, but a mutant that swapped the two
  checks passes the cases the test lists.
- **L2-4 (minor, lead):** the narrative counts two unreachable null guards in `hasFinding()` / `hasNotVerified()`; the
  methods hold four null checks (`:268-282`), and whether each is unreachable depends on `validate` (`:249-262`, not
  re-read). The coverage figure itself is not shown by reading.
- **L2-5 (minor, lead):** `CriterionItem` carries `@Builder` (four components) with no builder-contract test, which
  neighbouring `@Builder` records have.
- **L2-6 (info, checked by the leaf):** the nine changed files all trace to the declaration; no file is unexplained.

### Layer 3 — Correct

- **L3-1 (minor, checked):** `RoundOutcome.clean()` returns `this != FINDINGS` (`:160`), so `CLEAN_UNVERIFIED` is "clean"
  while the specification says a `clean_unverified` round is never reported as clean (`04-finalize-step-bands.adoc:195`,
  not re-read). The Javadoc concedes the narrower reading and the test pins it deliberately (`test:349`). No caller yet;
  a naming trap for `PLAN-CL-50` and `PLAN-CL-51`, which build on this type.
- **L3-2 (minor, checked):** a criterion `met` with the reason `two_readings` is accepted; the `MET` branch checks only
  the evidence (`:313`) although the type's Javadoc says such a criterion is never `met` or `unmet`. The lane lists it as
  residue; the specification's refusal list does not name it either.
- **L3-3 (minor, not shown by reading):** a null list element or a null item member throws `NullPointerException` where
  the specification says `invalid_link_args` naming the item; whether a null can reach the type depends on the wire
  decoder, which does not exist in this repository.
- **L3-4 (info):** an unclaimed item with a blank file is refused with a message that names no item (`:327`).
- **L3-5 (info, lead):** `held()` accepts any string in `ownCallIds` without the `D-<n>` shape check; the set is the
  caller's input, empty until `PLAN-CL-48`.
- **L3-6 (info, not shown by reading):** `EVIDENCE` and `REASON` are drawn in static initialisers, outside the per-test
  seed; they are only checked for presence.

### Conformance to the Project's Own Rules

The leaf reports 10 of 11 rules conforming (`@Nullable`/`Optional`, `@Builder` at four components, no generic catch,
Javadoc with `@since`, assertion messages 20–60 characters, no AAA comments, no shim, ADR and developer guide, no
dependency or `pom.xml` change, `Optional.get()` guarded) and one deviation (`junit-core`: the severity-named test and
the missing combination case, both minors above). One rule, test data from `cui-test-generator`, is
`not_shown_by_reading`.

## Minors kept here (no deliverable)

All of L1-1, L2-1 to L2-5, L3-1 to L3-6 stay in this record: the default plan profile keeps minors and infos here, and
no follow-up becomes a spec without the operator's word. Two of them carry forward by name:

- the specification text for the unclaimed `severity` member (L2-1) is owed to a plan of this repository; none exists;
- `PLAN-CL-50` and `PLAN-CL-51` should read `RoundOutcome.clean()` as "continues", never as "reported clean" (L3-1).

## Metrics and Anomalies

- Lane harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2268`; `total_tokens` and
  `plugin_version` `unknown`.
- Review gate (`runbook_lane review-gate --pr-number 879`): 0 unresolved threads, 0 body findings, `merge_allowed: true`.
  Sonar: 0 open new-code issues and quality gate `ok` per the lane (not re-read).
- Rule check by the lane: no guard on this harness; 17 builds, all `in_process_fallback` (build daemon unreachable).

## Routing and Merge Behavior

PR #879 merged as `661750a0d` through the merge queue; `coderabbit` reviewed the merge head after two quota refusals and
one escalated full review; `sourcery` was refused on quota and is optional. No operator question was asked.

## Reconciliation Actions

- [x] queue row `PLAN-CL-39` → `shipped`; `pr` 879; `landing` `landings/PLAN-CL-39.md`;
  `plan_marshall_plan_id` `cl-39-self-review-submission-shape`.
- [x] inbox message archived; row and spec archived with `archive-plan`.
- [ ] no spec corrected: the layer-1 premise (L1-1) sits in a spec that has shipped.

## Follow-Ups

None staged. Open for the operator's word: whether the specification edit of L2-1 and the `two_readings` refusal of L3-2
become a deliverable of an existing staged plan (`PLAN-CL-50` reads this type) or a cleanup plan.
