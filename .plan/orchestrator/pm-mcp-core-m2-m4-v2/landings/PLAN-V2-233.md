# Landing Analysis: PLAN-V2-233 — Condense the model-work specification and watch files

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
pr: #715 (merge commit `382035ee2e1afa9a6fdb7500c50f39f916896c39`, 2026-12-03)

> Landing record for one shipped plan. Written by the `analyze` verb (inbox scan, the sixty-fourth run, sixth pass) after verifying the lane's claims against ground truth. The lane's message is `inbox/rb-v2-233-condense-the-model-work-specification-and-watch-files-001.md`; the lane is the runbook lane (harness `opencode`, model `deepseek-v4.1-flash/high`, guard unenforced). The landing is incomplete (`total_tokens`, `plugin_version`, `sonar_open_new_issues` unknown), folded into the standing recurrence.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the watch under its ceiling | shipped-as-modified (size and structure met; test intent lost in 15 items) | `doc/implementation-watch/model-work.adoc` 100,479 → 84,537 (ceiling 84,585), checked by `git cat-file -s`; 70 anchors before and after; 20 `Fixture::` lines identical; `PLAN-V2-(162\|200\|202)` 0 hits; seven large blocks each smaller (DISP-85, 19, 68, 45, 60, 37, 16) |
| D2 — `01-roles-and-configuration.adoc` | shipped-as-specified | 77,357 → 75,859 (ceiling 76,409); anchors 30 before and after; the cuts at `:180,:201,:212,:323` are duplicates whose statements stand at `01:169`, `:40`, `:52-60` and in the state catalogue |
| D3 — the two store-schema parts | shipped-as-modified (one sentence lost its verb, one sole statement lost) | `12-machine-stores.adoc` 69,168 → 63,344 (ceiling 63,430); `16-task-queue.adoc` 19,649 → 18,771 (18,913); anchors 21 and 6 unchanged; no `include::` line or schema block touched |
| D4 — the closing check | shipped-as-specified, not shown by reading | the census is in the PR body, which was not read; the two PLAN-V2-50 leftovers were "found neither" |

Files outside the Expected Surface: none; the diff is exactly the four `.adoc` files. `doc/ImplementationWatch.adoc` is untouched and its row says 70, as the watch has 70 items.

## Three-Layer Analysis

One read-only leaf (`execution-context-level-3`, `orchestrator.analyze`) compared all 70 watch items and every section of the three specification parts before and after by word diff; the orchestrator re-read the three decisive claims at their lines (`DISP-45`, `DISP-51`, `12:363`) and re-derived the sizes, anchors and fixtures by command. By reading: no build, no test run, no write.

- **Dispatch:** one leaf, because 70 items and three parts had to be compared item by item.
- **Verdict:** layer 1 two minor findings; layer 2 clean but for edits the spec said to leave; layer 3 findings, three of them major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 | The ceilings and the preservation rules are jointly satisfiable: the landed sizes are 84,537 / 75,859 / 63,344 / 18,771, headroom 48 / 550 / 86 / 142 bytes | checked | confirms | the four sizes |
| L1-2 | The lane's argument that restoring about 150 bytes for DISP-37 and DISP-60 "would breach" the ceiling does not follow the spec, which says the preservation rules are not weighed against the ceiling; narrative left to cut exists (Source lines, history sentences in DISP-77 and DISP-85) | checked | refutes | spec Standing Constraints |
| L1-3 | The spec names `16:65` as the owner of the qualification record's lookup and `01:323` as the linker; the landing inverts it (consistent, not circular, but not the specified direction) | checked | refutes | `16:65`, `01:323` |

**Layer 1 verdict:** findings — 3 (minor)

### Layer 2 — Implemented

| Deliverable | Claim | Verdict | Evidence |
|-------------|-------|---------|----------|
| all | exactly four files; PM-id sets and counts identical in all four; the twelve test classes and the 6 + 1 pointer lines identical; 128 inbound targets resolve (two pre-existing pinned-commit links excluded) | checked (confirms) | the leaf's scripts |
| spec "do not redo PLAN-V2-163" | DISP-49 (1,260 → 1,081) and DISP-51 (2,199 → 1,760) were condensed though the spec says read and leave them; the DISP-51 edit changed meaning | checked (refutes) | spec Standing Constraints; L3-2 |
| lane's residue 1 to 4 | all four confirmed; the sub-locator loss is wider (eleven `Anchor::` texts, not about eight) | checked | L3 table |
| lane's "self-review ran after the merge" | a process deviation the lane states; it found 5 of the 20 losses | checked | landing section 7 |
| review gate | the landing says one body finding handled; a plain `review-gate --pr-number 715` answers `body_findings_undisposed` (`additional-1`, coderabbit): the lane passed its disposition as an argument the gate does not store, so the re-read cannot reproduce it; the finding's text fix (DISP-71 now ends with the queue-scan batch sentence) is verified | not reproduced | `review-gate` output; DISP-71 |

**Layer 2 verdict:** findings — 2 (the edits against the spec's "leave them", the unreproducible disposition)

### Layer 3 — Correct (the text read, item by item)

| Id | File:line | Defect | Severity |
|----|-----------|--------|----------|
| L3-1 | `store-schemas/12-machine-stores.adoc:363` | "…and the verification with its reasons are link:…[Credentials & Enrolment Specification, Security Audit Trail]" has no verb ("are specified in"); the `audit_chain_broken` record kind was dropped from `12` (still specified at `credentials-and-enrolment/03-audit-and-outbound-https.adoc:23`) | major |
| L3-2 | `implementation-watch/model-work.adoc` DISP-51 | the guard "the next grading run re-grades only that item while the qualification digest and the corpus revision are unchanged" became "only that item is re-graded": unconditional, stronger than `01-roles-and-configuration.adoc:358`, which keeps the condition; "writes no qualification record" also dropped from the `judge_unfit` refusal | major |
| L3-3 | DISP-45 | the guard lost two scenarios (`quorum-a` unqualified → `escalated`, `role_unqualified`, no task; a vote task past its deadline → open vote tasks `lost`, `escalated` `role_unavailable`), the assertion "on the serialized representation, not on the facts builder", and the hazard "unavailable, cancelled, or refused" vote tasks (only "lost" is kept) | major |
| L3-4 | DISP-37 | the guard lost "a row that depends on it is not started before" (merged case) and "is then never started" (closed-without-merge case) and the unit-budget / met-waiver clause; the hazard still names the dependent row, no clause tests it (rule at `08-epic-coordination.adoc:302`) | major (the lane's residue 2) |
| L3-5 | DISP-60 | the eligibility lost "the run is repeated against the job runtime's own launch" (stated nowhere else), the interactive-session fixture condition and the `(Per-worker data home)` sub-locator | minor (the lane's residue 3) |
| L3-6 | eleven watch items | `Anchor::` sub-locators lost (DISP-53, 59, 60, 68, 72, 73, 84, 86, 20, 22 and CLI-1); fifteen headings shortened; DISP-75 and DISP-28 lost their ending clauses | minor (the lane's residue 4) |
| L3-7 | DISP-44, 68, 35, 42, 29, 16, 3, 76, 86, 22, 84, 28, 27, 25, 19, 46 | test-intent clauses lost: DISP-44's matched control, DISP-68's third false-positive case, DISP-35's "never marked suspicious" and "never closed lost by the fence" (DISP-42, its subject also lost), DISP-29's two hazards merged into one garbled sentence, the cost model of DISP-3 (`cost = resident_context x turns`, "71.4M billing tokens") deleted from its only statement, and small losses in the others | minor |
| L3-8 | `12-machine-stores.adoc:311` | the store-removal record lost the only statement that a `pending_entry_removed` record handed over again after a stop carries the same `transaction_id` and a reader drops the duplicate (the credential-move record keeps it at `:220`) | minor |
| L3-9 | `12-machine-stores.adoc:309,13` | the identity record reads "No record carries an identity a client declared: details{…}", ambiguous; `:13` lost "nothing merged and nothing overwritten unseen"; the cleanup journal lost its event list | minor |
| L3-10 | `16-task-queue.adoc:65` | the config key names `qualification.agreement_level`, `qualification.allowed_gap` and the xref to `08-project-configuration-local#local-config` dropped; the keys survive in `01` | minor |

**Layer 3 not shown by reading:** `asciidoc validate` of the four files (delimiters balance: `|===` 8/8, `----` 4/4; table rows and code blocks identical); the PR body's census.

**Layer 3 verdict:** findings — 20 losses (4 major, 16 minor); every loss is test intent or a clause the linked specification mostly still states; no schema block, include or id lost.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| spec Standing Constraints | keep every normative sentence and every "never" | deviates | L3-3, L3-4, L3-7 |
| spec Standing Constraints | do not redo PLAN-V2-163 | deviates | DISP-49, DISP-51 |
| project | a document carries no sentence stronger than the neighbouring specification | deviates | L3-2 |
| spec Done-when | anchors, ids, fixtures, test classes kept; no tool-call markup; `.adoc` only | conforms | counts equal |

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` unknown; executor 0.1.2235 against the lane's 0.1.2228 (no lane text changed).
- Duration: five builds of about 1,020 s each; CodeRabbit refused on quota at 11:04Z and reviewed at 12:07Z.
- Anomalies: the merge went through on the operator's selection with the Sonar condition undecidable (no analysis on a documents-only PR); the plain-HTTP read `pullRequest=715` answers 0 issues, which is not a confirmed zero.

## Routing and Merge Behavior

- Review: `coderabbit` reviewed `56aa0350` (two findings, both fixed in `ee2fd40c`, text verified), `sourcery` raised nothing. Re-read: `review-gate --pr-number 715` answers `merge_allowed: false`, `body_findings_undisposed` (see Layer 2).
- CI/merge: merged through the merge queue as `382035ee`; the head moved to `383c07db` after `origin/main` was merged in and the operator's word covered the merged head.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `715`; `landing` `landings/PLAN-V2-233.md`; `plan_marshall_plan_id` `v2-233-condense-the-model-work-specification-and-watch-files`
- [x] epic.md narrative reconciled
- [x] the losses staged as PLAN-V2-256 (one regular closeout plan; the ceiling question is its ask)
- [x] resume anchor updated; `queue-view.md` regenerated

## Follow-Ups

- Every loss L3-1 to L3-10 and the two edits against the spec: PLAN-V2-256.
