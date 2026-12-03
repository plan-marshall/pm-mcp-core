# PLAN-V2-256: The closeout of PLAN-V2-233: the sentence without a verb, the guards that lost a "never" or a scenario, the condition a guard dropped, and the sole statements the condensation deleted

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
origin: the three-layer analysis of the landing of PLAN-V2-233 (`landings/PLAN-V2-233.md`, #715 `382035ee`, the orchestrator's analysis of 2026-12-03, a read-only leaf that compared all 70 watch items and every section of the three specification parts before and after, whose three decisive claims the orchestrator re-read at their lines): the sizes, the 70/30/21/6 anchors, the ids, the fixtures and the inbound links hold, and twenty losses of test intent or of a sole statement remain — four of them major (a sentence of `12-machine-stores.adoc:363` without its verb, DISP-51's re-grade guard made unconditional against `01-roles-and-configuration.adoc:358`, DISP-45's two scenarios, DISP-37's two "never" clauses). The lane ran its self-review after the merge and found five of them. No staged plan owns these files, so they are staged as one regular closeout plan.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-256-closeout-of-233-condensation-losses.md` and is queued as one row file, `queue/PLAN-V2-256.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R01, R05, R07 (the question below), R08, R10, R19, R20.

Plan parameters: R06 — developer documentation none (a documents-only plan); ADR none; layout WS-10. **Read the skills first (R20):** `ref-asciidoc` and `ref-documentation` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-documents/skills/`; say in the first progress note which you read. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-233 condensed four documents and kept every id, anchor and fixture. This plan restores what the condensation cut that was not duplicated text: a clause that says what a test must catch, a "never", a condition, a sole statement. The restoration is judged against the specification and the preservation rules of PLAN-V2-233, which are "not weighed against the ceiling".

**Ask at refine (R07), question 1 — the ceilings.** The watch stands at 84,537 bytes (ceiling 84,585, headroom 48); restoring about ten clauses costs roughly 600 to 900 bytes. (A) *Keep the ceilings and pay for the restoration by cutting narrative elsewhere in the same file:* the `Source::` narrative lines and the history sentences that remain in DISP-77 and DISP-85, the restated Guard text the linked specification states, in the order of the byte count each frees; a restored clause is never traded against another normative clause. (B) *Raise the watch's ceiling* by the restored bytes. **Recommendation: (A), confidence 70** — the ceiling is the operator's number, the leaf found narrative still to cut, and PLAN-V2-233's own rule keeps the preservation rules above it; (B) only if the cuts of (A) would remove a clause that states what a test catches. Below the run threshold; asked at the refine and nowhere else.

## Deliverables

All references are read at `382035ee` (`origin/main` after #715) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

1. **The four major losses.** (a) `doc/specification/store-schemas/12-machine-stores.adoc:363`: "…and the verification with its reasons are specified in link:…[Credentials & Enrolment Specification, Security Audit Trail]", and the `audit_chain_broken` record kind named again or pointed to (`credentials-and-enrolment/03-audit-and-outbound-https.adoc:23`). (b) DISP-51 of `model-work.adoc`: the guard says the next grading run re-grades only that item **while the qualification digest and the corpus revision are unchanged** (as `01-roles-and-configuration.adoc:358`), and the `judge_unfit` refusal writes no qualification record again. (c) DISP-45: the scenarios `quorum-a` unqualified → `escalated`, reason `role_unqualified`, no task; and a vote task past its deadline → open vote tasks `lost`, `escalated`, `role_unavailable`; the assertion on the serialized representation, not on the facts builder; the hazard names "unavailable, cancelled, or refused" vote tasks. (d) DISP-37: the guard's two clauses that a dependent row is not started before the merge and never started after a close without merge (`08-epic-coordination.adoc:302`), and the unit-budget / met-waiver clause.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
2. **The minor losses of the watch.** DISP-60 ("the run is repeated against the job runtime's own launch", the interactive-session fixture condition); DISP-44's matched control and "a generation starts with an empty delivery record"; DISP-68's third false-positive case (`edit_churn` counting the edits of one long planned change); DISP-35's "never marked suspicious", "so the next firing screens them again", "without a second screener task"; DISP-42's "an attempt re-offered first, never closed lost by the fence" with its subject; DISP-29's two hazards stated as two; DISP-16's overlap and no-block-from-outside-the-epic clauses; DISP-3's cost model and its 71.4M figure (its only statement in the repository); DISP-76's "characters/4 undercounted real web pages by 1.4 to 2.2 times"; DISP-86, 22, 84, 28, 27, 25, 19 and 46's small clauses as the leaf listed them in `landings/PLAN-V2-233.md` L3-7; and the eleven `Anchor::` sub-locators of L3-6, with the headings of DISP-75 and DISP-28 whole again. Each restoration is read against the linked specification text first: where the specification states the clause in the same terms, the watch may point to it, and the landing message names which items did.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
3. **The two specification parts.** `12-machine-stores.adoc:311` (the record handed over again carries the same `transaction_id`, a reader drops the duplicate), `:309` (the identity record states what it carries, unambiguously) and `:13` ("nothing merged and nothing overwritten unseen"); `16-task-queue.adoc:65` (the key names `qualification.agreement_level` and `qualification.allowed_gap` and the xref to `08-project-configuration-local#local-config`, or a link to `01` that carries them). The three residual duplications of the lane's residue (`12:62 ↔ :346`, `12:13 ↔ :309/:355`, `16:65 ↔ 01:325-326`) stay out unless the deliverable-3 edit makes one of them wrong.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
4. **The statements of the lane.** The landing message of PLAN-V2-233 says the self-review found the residue and that 48 bytes of headroom could not carry the restoration; the spec says the preservation rules are not weighed against the ceiling. It also states "the PLAN-V2-163 items were not touched" nowhere, and DISP-49 and DISP-51 were condensed. State both once in this plan's landing message; the DISP-49 text is read against `01-roles-and-configuration.adoc:83,137` and restored only where it lost a clause.
   - Skills: pm-documents:ref-documentation
   - Persona: documenter

**Done when:**
- Deliverables 1 to 4 hold at the head of `main`; the answer to question 1 is recorded in the landing message and the pull request.
- `git grep -n "role_unqualified" doc/implementation-watch/model-work.adoc` finds DISP-45's scenario; DISP-51's guard names the unchanged digest and corpus revision; the DISP-37 guard names both "not started" clauses; `12-machine-stores.adoc:363` has its verb.
- The watch stays at or below its ceiling as the answer to question 1 sets it; the 70 `[#PM-WATCH-(DISP|CLI)-n]` anchors, the 20 `Fixture::` lines, the twelve test classes and the `PM-*` id sets are unchanged against `382035ee`, shown by command and not by claim.
- No restored sentence is stronger than the specification it sits beside; every added link and anchor resolves; no leftover tool-call markup in any changed file; `.adoc` files only.
- Build: `verify -Ppre-commit` is a documents-only run (a rewrite of a file that is not this plan's goes in its own commit); the Sonar condition is `unknown` on a documents-only change (no analysis exists), stated as such and never as `0`.

## Standing Constraints

- **Read every cited item at the head first** and drop what a merge settled.
- **Work to the Done-when.** The question is asked at refine and nowhere else.
- **Restore, do not add:** a clause comes back in the words of `382035ee^1` or of the specification; no new rule, value or test is invented.
- **Not reopened:** the condensation that held (the seven large blocks, the cuts at `01:180,201,212,323`, the circular-pointer fix, DISP-71's scan-limit sentence); no id, anchor or fixture changes.
- **Not this plan's:** production code of any module; the specification text beyond the clauses named; the roadmap and the requirements of the documentation repository.
- **No dependency or plugin is added.** No more than 100 files per pull request.
- **Tests that can fail.** A documents-only plan: a clause is a `git grep`, a `git diff` or a `git cat-file -s` observation.

## Claim Labels

All lines read at `origin/main` `382035ee` on 2026-12-03 (the leaf's reading; the orchestrator re-read the three decisive claims at their lines).

- OBSERVED: DISP-45 at `382035ee^1` names `role_unqualified` and "asserted on the serialized representation" and "unavailable, cancelled, or refused"; at `382035ee` none of the three occurs — `doc/implementation-watch/model-work.adoc`
- OBSERVED: DISP-51 guard at `382035ee^1` "re-grades only that item while the qualification digest and the corpus revision are unchanged"; at `382035ee` "and only that item is re-graded"; `01-roles-and-configuration.adoc:358` keeps the condition
- OBSERVED: `12-machine-stores.adoc:363` "…are link:…" without a verb
- OBSERVED: DISP-37 carries one "never" at `382035ee`, two at `382035ee^1`
- OBSERVED: sizes 84,537 / 75,859 / 63,344 / 18,771 against ceilings 84,585 / 76,409 / 63,430 / 18,913 — `git cat-file -s`
- OBSERVED: 70 watch anchors and 20 `Fixture::` lines before and after
- HYPOTHESIS (the leaf's reading, not re-run): the remaining items of L3-7 and L3-8 to L3-10 (`landings/PLAN-V2-233.md`) each lost the clause named; confirm/refute each at the head before restoring (verify-at-outline)
- Verify-first clause: if a merge since `382035ee` settled a statement, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

- OBSERVED: `doc/implementation-watch/model-work.adoc`, `doc/specification/model-work/01-roles-and-configuration.adoc` (only if deliverable 4 finds a lost clause), `doc/specification/store-schemas/12-machine-stores.adoc`, `doc/specification/store-schemas/16-task-queue.adoc`.
- HYPOTHESIS (edited only where the cell is found): `doc/ImplementationWatch.adoc` (a count row only, R19).

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-233 is merged, #715).
- Overlaps with: the gate decides against the in-flight plans at emit. `12-machine-stores.adoc` is also in the surfaces of PLAN-V2-230 and PLAN-V2-243; `model-work.adoc` in PLAN-V2-234's; whichever merges second re-reads its lines.
- Adjacent to: PLAN-V2-255 (the package-text residue of PLAN-V2-232, another documents closeout).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-256-closeout-of-233-condensation-losses.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
