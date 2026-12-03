# PLAN-V2-255: The closeout of PLAN-V2-232: the deletion condition no package can meet, the tie rule two packages own, the qualifier a sentence dropped, and the one open sentence of `store-schemas/02`

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
origin: the three-layer analysis of the landing of PLAN-V2-232 (`landings/PLAN-V2-232.md`, #714 `fbe2bedd`, the orchestrator's analysis of 2026-12-03, a read-only leaf whose decisive points the orchestrator re-read at their lines): the seven documents are sound, every added anchor resolves, and no defect is above minor; what is left is a deletion condition in `finalize-pipeline-and-merge` that no package can meet until a producer exists that no package owns, a tie rule that two package texts both build, a `floor_only` sentence that dropped a qualifier of the specification it cites, a watch-item sentence that says "built" where it means "guarded", the one-sided `LIFE-2` share list of the stall package the lane could not edit, and the sentence `store-schemas/02:129` that the lane reported and the operator has to decide. No staged plan owns these package texts, so the leftovers are staged as one regular closeout plan.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-255-closeout-of-232-package-text-residue.md` and is queued as one row file, `queue/PLAN-V2-255.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R01, R05, R07 (the question below), R08, R10, R19, R20.

Plan parameters: R06 — developer documentation none (a documents-only plan); ADR none; layout WS-10. **Read the skills first (R20):** `ref-asciidoc` and `ref-documentation` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-documents/skills/`; say in the first progress note which you read. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-232 corrected the package texts of PLAN-V2-224 and left the specification's one open sentence reported. The analysis read every added line against the specification and the watch items: the claims hold. What is left: (a) the `Done When` of `finalize-pipeline-and-merge` deletes `PM-WATCH-PHASE-54` on task 11's test, while task 11 says the test runs once the landing producer exists and `emit-landing` is "owed to a package not cut yet", so no package can show the guarded test; (b) `domain-extensions-and-architecture` task 8 builds the tie rule of ambiguous detection and the narrowing, and `initial-lane-router` task 6 builds the same behaviour, with no cross-reference; (c) task 8 says a result "resting only on `always_on` legs" is reported `floor_only`, while `01-planning-phases-1-2.adoc:414` says "with zero matches"; (d) `remediation-units.adoc:36` says `PM-WATCH-PHASE-54` "is built by task 11", where a watch item is deleted or kept and its guard is built; (e) `stall-clocks-and-overdue-waits.adoc:35` names `PM-WATCH-LIFE-2` as shared with two packages and not with the CI contract package; (f) `store-schemas/02:129` goes beyond the operator's words of 2026-11-28 and leaves a case unmapped.

**Ask at refine (R07), question 1 — the sentence `doc/specification/store-schemas/02-workflow-state-store.adoc:129`.** The sentence restates the selection `model-work/08-epic-coordination.adoc:383` states, adds a fallback to the observation's `merge_commit_sha`, and adds a case ("a merge for which neither yields a commit is not recorded `landed`, and the plan carries the gap") that has no `merge_outcome`, no `merge_state` and no gap `cause`, against its own "The table leaves no observation unmapped". (A) *Cut it back to the operator's words of 2026-11-28:* "a pull request merged by someone else is recorded `merged`, merge commit read from git"; the unmapped case is already the last row of the table ("any other failed read": `merge_state` `unknown`, the plan not archived, so `archive-plan` re-observes); the `merge_commit_sha` fallback stays only if the operator wants it. (B) *Keep it as it stands.* (C) *Give the third case an explicit outcome:* a `merge_outcome` and a gap `cause`, a schema-level change. **Recommendation: (A), confidence 65** — the sentence is the only one of the closeout the operator did not word, the table already holds the case, and (C) adds an enumerated outcome nobody asked for. Below the run threshold, and the specification is the operator's: it is put to the operator before the emit (the orchestrator asks in chat) and at the refine only if it is still open.

## Deliverables

All references are read at `fbe2bedd` (`origin/main` after #714) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

1. **The package texts.** (a) `finalize-pipeline-and-merge.adoc` `:25` and `:39`: the deletion of `PM-WATCH-PHASE-54` is owed to the package that builds `emit-landing`; this package builds the test and the guard, and the `Done When` says the watch item is deleted when that test runs and not before, or the package names the producer's owner; no clause of a package asks for a test that cannot run. (b) The tie rule and the narrowing of ambiguous detection have one owner: read `domain-extensions-and-architecture.adoc:22` and `initial-lane-router.adoc:20`, say in each which of the two builds it and which calls it, and link the two. (c) `domain-extensions-and-architecture.adoc` `:22`, `:36`, `:37`: "resting only on `always_on` legs with zero matches" as the specification says, or the specification's sentence is quoted. (d) `remediation-units.adoc:36`: "the guard of `PM-WATCH-PHASE-54` is built by task 11", the deletion stays in the finalize package.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
2. **The share list and the open sentence.** (a) `stall-clocks-and-overdue-waits.adoc:35` names `PM-WATCH-LIFE-2` as shared with `plan-and-epic-control`, `finalize-pipeline-and-merge` and the CI contract package (`ci-contract-finalize-operations.adoc:29,33` names it): the two-sided list is two-sided. (b) Read `finalize-pipeline-and-merge.adoc:24` (the removed-guard detector "owed to a package not cut yet") against `security-audit-and-code-scanning.adoc:8,14-18` (the removed-guard finding of the self-review) and say whether they are one detector; if they are, the finalize text names the security package, if not it says why. (c) Apply the answer to question 1 to `store-schemas/02:129`.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
3. **The statement of the lane.** The landing message of PLAN-V2-232 says `doc/plans/README.adoc` changed only at `:277`; it changed at `:235` too (the domain row, the `domain-detect` detector). Its spec's Done-when "`git grep domain-detect` finds one more line after" could not be met (three files carry one line each, the README row edit that R19 allows adds one). State both once in this plan's landing message; change no file for it.
   - Skills: pm-documents:ref-documentation
   - Persona: documenter

**Done when:**
- Deliverables 1 to 3 hold at the head of `main`; the answer to question 1 is recorded in the landing message and the pull request.
- Every clause of a package text named in 1 is satisfiable by that package (no deletion waits on a producer nobody owns), and each of 1(b)'s two texts names the other.
- `git grep -n "zero matches" doc/plans/domain-extensions-and-architecture.adoc` finds the qualifier, or the sentence quotes the specification.
- After 2(c), `store-schemas/02:129` states what the answer says and no case of the table is unmapped; no rule, value or schema block changes beyond the answer.
- Every added link and anchor resolves; no sentence of a changed document is stronger than the neighbouring specification; no leftover tool-call markup in any changed file; `.adoc` files only.
- Build: `verify -Ppre-commit` is a documents-only run (a rewrite of a file that is not this plan's goes in its own commit); the Sonar condition is `unknown` on a documents-only change (no analysis exists), stated as such and never as `0`.

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.** The question is asked at refine and nowhere else (and in chat by the orchestrator before the emit).
- **Not reopened:** the corrections of PLAN-V2-232 that held (tasks 6, 7, 8, 10 and 11, the CI-contract watch dispositions, the `settings_changed` sentence of `store-schemas/14:57`).
- **Not this plan's:** production code of any module; the roadmap and the requirements of the documentation repository.
- **No dependency or plugin is added.** No more than 100 files per pull request.
- **Tests that can fail.** A documents-only plan: a clause is a `git grep` or a `git diff` observation; where a sentence is checked against the code it names, the line is cited.

## Claim Labels

All lines read at `origin/main` `fbe2bedd` on 2026-12-03 (the leaf's reading; the orchestrator re-read each decisive point at its line).

- OBSERVED: the `Done When` of the finalize package deletes `PM-WATCH-PHASE-54` on task 11's test, task 11 says the test runs once the landing producer exists, and `emit-landing` has no hit in `doc/plans` outside that file — `doc/plans/finalize-pipeline-and-merge.adoc:25,39`
- OBSERVED: task 8 builds the tie rule and the narrowing, `initial-lane-router` task 6 builds the same behaviour — `doc/plans/domain-extensions-and-architecture.adoc:22`, `doc/plans/initial-lane-router.adoc:20`
- OBSERVED: the specification says "resting only on `always_on` legs with zero matches"; task 8 drops the qualifier — `doc/specification/phase-workflows/01-planning-phases-1-2.adoc:414`, `doc/plans/domain-extensions-and-architecture.adoc:22,36,37`
- OBSERVED: "`PM-WATCH-PHASE-54` is built by task 11" — `doc/plans/remediation-units.adoc:36`; the finalize `Done When` says "deleted" — `doc/plans/finalize-pipeline-and-merge.adoc:39`
- OBSERVED: the stall package names `PM-WATCH-LIFE-2` as shared with two packages — `doc/plans/stall-clocks-and-overdue-waits.adoc:35`; the CI-contract package names it — `doc/plans/ci-contract-finalize-operations.adoc:29,33`
- OBSERVED: the sentence and the table it sits beside — `doc/specification/store-schemas/02-workflow-state-store.adoc:78-100,129`, `doc/specification/model-work/08-epic-coordination.adoc:383`, the Landing Envelope's "required when merged" — `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc:152`
- OBSERVED: `doc/plans/README.adoc` changed at `:235` and `:277` in #714 — `git diff -U0 fbe2bedd^1 fbe2bedd -- doc/plans/README.adoc`
- HYPOTHESIS (the leaf's reading, not re-run): the removed-guard detector of the finalize text is the one `security-audit-and-code-scanning.adoc:8,14-18` already owns — confirm/refute at the head (verify-at-outline); the roadmap items `:682-683` it rests on are in the documentation repository and are read there at `origin/main`
- Verify-first clause: if a merge since `fbe2bedd` settled a statement, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

- OBSERVED: `doc/plans/finalize-pipeline-and-merge.adoc`, `doc/plans/domain-extensions-and-architecture.adoc`, `doc/plans/initial-lane-router.adoc`, `doc/plans/remediation-units.adoc`, `doc/plans/stall-clocks-and-overdue-waits.adoc`, `doc/specification/store-schemas/02-workflow-state-store.adoc`.
- HYPOTHESIS (edited only where the cell is found): `doc/plans/security-audit-and-code-scanning.adoc`, `doc/plans/README.adoc` (row edits only, R19).

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-232 is merged, #714).
- Overlaps with: the gate decides against the in-flight plans at emit. `doc/plans/README.adoc` and the watch files are edited by every documents plan; whichever merges second re-reads its lines.
- Adjacent to: PLAN-V2-230 (the documents of the stall-clocks package), PLAN-V2-233 (condenses the model-work watch files).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-255-closeout-of-232-package-text-residue.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
