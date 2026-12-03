# Landing Analysis: PLAN-V2-232 — The closeout of PLAN-V2-224: the package texts (the findings write seam, the late ACCEPT, the surfacers, `domain-detect`, the CI contract) say what the specification says

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
pr: #714 (merge commit `fbe2bedd501b5b4c3455cc62c5a3c273ab021535`, 2026-12-03)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, fifth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-232-closeout-of-224-package-owners-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version`, `sonar_open_new_issues` unknown), folded into the standing recurrence.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the findings write seam (task 6), the late `ACCEPT` (task 11), the surfacers, `domain-detect` (task 8) | shipped-as-specified (one Done-when count the spec could not meet) | `remediation-units.adoc:8,20-24,36`; `phase-sub-workflows.adoc:21`; `finalize-pipeline-and-merge.adoc:24,25,39`; `domain-extensions-and-architecture.adoc:22,36,37`; the strings "states no section", "no package here builds", "stay with their packages" have 0 hits at `fbe2bedd`; `PM-WATCH-PHASE-54` and `-67` exist and the tests they name are stated |
| D2 — the CI contract's tests and watch lists, the channel sentence | shipped-as-specified | `ci-contract-finalize-operations.adoc:29,33,34` (stall-clock request dropped, five watch dispositions each read against its watch item); `store-schemas/14-plan-instance-waivers-questions.adoc:57` one hunk, consistent with `store-schemas/04:27` and `model-work/08:205`; `store-schemas/02` untouched and its line 129 reported |

Files outside the Expected Surface: none beyond `doc/plans/README.adoc` (the shared bookkeeping, R19). The README changed at two cells (`:235` the domain row, `:277` the finalize row); the lane's message names only `:277`.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), and the orchestrator re-read the decisive points at their lines (the two README hunks, `git grep -c domain-detect` at `fbe2bedd`, `domain-extensions-and-architecture.adoc:22`, `finalize-pipeline-and-merge.adoc:25,39`, `store-schemas/02:129`, the one hunk of `store-schemas/14:57`). By reading: no build, no test run, no write.

- **Dispatch:** one read-only leaf per landing — reason: seven documents had to be read against a dozen watch items and anchors, which is the breadth the dispatch rule exists for.
- **Verdict:** layer 1 findings (two minor, internal to the spec); layer 2 clean but for one unborne claim; layer 3 findings (minor only; no blocker).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The Done-when "`git grep domain-detect` finds one more line after" cannot be met: the README row edit that R19 allows adds a second | checked | refutes | `doc/plans/README.adoc:235`, `domain-extensions-and-architecture.adoc:22`; three files carry one line each at `fbe2bedd` |
| L1-2 | The Done-when has no Sonar clause; every clause is a `git grep` or `git diff` | checked | confirms | spec Done-when |
| L1-3 | The premise (the seam and task 7 of `phase-sub-workflows`) holds at main | checked | confirms | `phase-sub-workflows.adoc:21` |

**Layer 1 verdict:** findings — 2 (minor)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | as the table above | none (documents) | the lane says the README changed only at `:277`; it also changed at `:235` | checked (refutes the narrative) |
| D2(d) | `store-schemas/02` diff empty | none | the lane's report of `02:129` (three parts) is right: the sentence restates the selection `model-work/08:383` states, adds a fallback to the observation's `merge_commit_sha`, and adds a third case with no `merge_outcome`, `merge_state` or gap cause, against the sentence's own "The table leaves no observation unmapped" | checked (confirms) |
| Cross-cutting | the added links and anchors | none | all resolve (`#_widen_only_domain_re_merge`, `#_landing_envelope_emit_landing`, `#_normative_step_catalogue_across_ordering_bands`, `#four-axis-architecture`, `#epic-inbox-record`, every `PM-WATCH-*`); no tool-call markup; the squash diff is exactly the 7 `.adoc` files and no ledger path | checked |

**Layer 2 verdict:** findings — 1 (the README claim)

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `finalize-pipeline-and-merge.adoc:39` against `:25` | the Done When deletes `PM-WATCH-PHASE-54` on task 11's test, while task 11 says the test runs once the landing producer exists and `emit-landing` is "owed to a package not cut yet" | the package cannot show the guarded test, so its deletion condition is unsatisfiable by this package alone | minor |
| L3-2 | `domain-extensions-and-architecture.adoc:22` against `initial-lane-router.adoc:20` | task 8 builds the tie rule of ambiguous detection and the narrowing; task 6 of `initial-lane-router` builds the same behaviour | two packages name one behaviour, neither cross-references the other | minor |
| L3-3 | `domain-extensions-and-architecture.adoc:22,36-37` against `01-planning-phases-1-2.adoc:414` | "a result resting only on `always_on` legs reported `floor_only`" | drops the specification's "with zero matches" qualifier, so the sentence is stronger than the rule | minor |
| L3-4 | `remediation-units.adoc:36` | "`PM-WATCH-PHASE-54` is built by task 11" | a watch item is deleted or kept, its guard is built; `finalize-pipeline-and-merge.adoc:39` says "deleted" correctly | info |
| L3-5 | `store-schemas/14-plan-instance-waivers-questions.adoc:57` | the sentence adds the "live epic" / `origin.epic_id` qualifier and that a server's own write appends nothing | consistent with `store-schemas/04:27` and `model-work/08:205`, slightly more than "make the subject explicit" | info |

**Layer 3 not shown by reading:** whether the removed-guard detector of `finalize-pipeline-and-merge.adoc:24` is the detector `security-audit-and-code-scanning.adoc:8,14-18` already owns (the roadmap items it rests on are in the documentation repository); the Sonar condition (no PR analysis exists on a documents-only change); the asciidoc validation script.

**Layer 3 verdict:** findings — 5 (3 minor, 2 info); no blocker

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| the spec's Standing Constraints | documents only; `.adoc` only; no more than 100 files | conforms | 7 files, 20 added and 16 removed lines |
| the spec's Done-when | `store-schemas/02` diff empty; the stall package not edited | conforms | neither is in the diff |
| ref-documentation | one concept, one owner across a document set | deviates | L3-2 |
| ref-documentation | no sentence stronger than the neighbouring specification | deviates | L3-3 |
| ref-documentation | a document describes only what can exist | deviates | L3-1 |
| spec Done-when | `domain-detect` count | deviates | L1-1 |

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none).
- Duration: five builds, two of them waited 764 s and 406 s behind the build directory's holder.
- Anomalies: Sonar had no analysis on this documents-only PR (`undecidable_read`, `analysis_revision_unavailable`); the lane put the question to the operator and merged on the operator's selection, with `sonar_open_new_issues=unknown`. A plain-HTTP `pullRequest=714` read answers 0 issues, which is not a confirmed zero (no analysis exists). The lane regenerated the executor on the operator's word (0.1.2216 to 0.1.2228).

## Routing and Merge Behavior

- Review: `coderabbit` reviewed `5c1b1215` and `d3a69612` (six inline findings: five fixed in `e1053a2d`, one declined with the spec's reason, one fixed in `ceac5606`), `sourcery` reviewed twice and approved. Re-read: `runbook_lane review-gate --pr-number 714` answers `merge_allowed: true`, `unresolved_review_threads: 0`, `review_body_findings_total: 0`, equal to the landing's numbers.
- CI/merge: merged through the merge queue as `fbe2bedd` (`pr view` `state: merged`).
- Sonar: `unknown`, as the landing states and the analysis shows; recorded, not read as clean.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `714`; `landing` `landings/PLAN-V2-232.md`; `plan_marshall_plan_id` `v2-232-closeout-of-224-package-owners`
- [x] epic.md narrative reconciled
- [x] the minor findings and the lane's residue staged as PLAN-V2-255
- [x] the `store-schemas/02:129` sentence put to the operator with a recommendation (the specification is the operator's to change)
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- The deletion condition of `PM-WATCH-PHASE-54`, the double ownership of the tie rule, the `floor_only` qualifier, the "built by task 11" wording, the stall package's one-sided `LIFE-2` share list: PLAN-V2-255.
- `store-schemas/02:129`: the operator's decision (keep, cut back to the operator's words, or give the third case an outcome).
