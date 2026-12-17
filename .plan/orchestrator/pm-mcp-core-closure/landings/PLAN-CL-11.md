# PLAN-CL-11 landing — epic review

epic: pm-mcp-core-closure
workstream: WS-03
pr: #996

PR #996, merge commit `e3293ee34` (squash through the merge queue, 2026-12-16T22:09:04Z). Lane plan id: `rb-cl-11-epic-review`. Harness `opencode`, model
`deepseek-v4.1-flash/high`, executor 0.1.2268. Three deliverables, all reported met; self-review `budget-exhausted` after three rounds; CodeRabbit required and
quota-limited (qualifying review on `e8d0db90f`, later reviews, `review_complete_after_handling`); Sourcery refused (PR over 150,000 characters); Sonar 0 open at
`428ab3f7d`, gate OK. The lane reports 14 inline threads fixed and resolved, one operator question (CI broken on main by the corpus refactor: "Is fixed. rebase and
continue"), and every build `in_process_fallback` (build server down). Its message was `complete: false` (`total_tokens`, `plugin_version` unknown), a recurrence of the
R09 watch.

Analysis: one read-only level-3 leaf over the merged code (`git show e3293ee34:<path>`, no build run), then the orchestrator re-read the four majors and the
surface at the merge commit.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the semantics of the registers | shipped-as-specified, with one minor | `EpicRegisters`, `NeedsOperatorSource`, `EpicRegistersTest`, `NeedsOperatorSourceTest` exist (leaf). The "(EasyMock)" clause is met only by doubles of the lock and audit collaborators; the port has no consumer here (lane says so). `lastCommittedDisposition` counts any non-open record, so a task's watch closure also ends "new" (m1, below). |
| D2 the review draft and the read-back guard | shipped-as-specified | `ReviewDraft`, `ReviewDraftStore`, `ReviewDraftCodec`, schema extended under format version 1, `ReviewDraftStoreTest`, `ReviewDraftSchemaParityTest` (leaf). Discard and instruct-again are one test method and one identical body (minor). |
| D3 the one-write commit and the promotion | shipped-modified | `ReviewCommit` with the crash-resume test at five write points. It is a sequence of idempotent writes under one lock, not one write; and the register record is written before the queue row (M2, below), against its own Javadoc. |

Surface delta: 41 realized paths, 18 declared file entries, 25 undeclared, 2 declared and not touched (`doc/plans/README.adoc` and an ADR placeholder name).
Undeclared and explained: ADR `workflow-epic/010` to `012` and `core-store/121`, `review-draft.schema.json`, `04-epic-and-change-ledger.adoc`, `ReviewDraftGenerator`,
`CoreGenerators`, two builder-contract text files. Undeclared and **not** explained by any deliverable: eleven files of CL-93's catalogue and config work
(`CatalogueLoader`, `EffectiveRecord`, `ConfigFileReader`, `ReviewBotCatalogue`, `AsciidocLinkChecker`, `AsciidoctorDiagnostics` and six tests), which the
pre-commit gate rewrote (inline qualified names to imports; re-read for `CatalogueLoader` at the merge commit: only `import` lines and the types they shorten). The lane does
not name them as a cleanup, and the squash merge hides any separate cleanup commit. No behaviour change.

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf (`orchestrator.analyze`) — reason: a full ship, 41 files, three deliverables.
- **Verdict:** layer 1 clean beyond one tension (info); layer 2 findings (2 minors, infos); layer 3 findings — 2 majors, 5 minors; 0 blockers.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (info) | "One write" and "a crash between the writes resumes" cannot both hold literally; the landed spec text widens "last review" to include a task's watch closure, beyond the delegated decision "opened after the last committed disposition". | checked | refutes | `08-epic-coordination.adoc:251`; source of m1 |

**Layer 1 verdict:** findings — 1 (info).

### Layer 2 — Implemented

| Deliverable | Finding | Verdict |
|-------------|---------|---------|
| D1, D2 | the conflict tests cover one item with the draft as the last write; no multi-item case and no plan id over 59 characters, so both unresolved defects below pass the suite (`ReviewCommitTest.java:656`; leaf, minor) | checked (leaf) |
| D3 | "every disposition lands in one commit" is overstated: sequential idempotent writes (leaf, info) | checked (leaf) |
| narrative | "all 14 threads resolved": two threads (CodeRabbit, created 22:14:27Z, five minutes **after** the merge) are open at the re-read, 2026-12-17T03:17Z; these are a post-merge change, not a false claim, and they are the same defects as M1 and m3 | classified |

**Layer 2 verdict:** findings — 2 minors.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| **M1** (re-read) | `ReviewCommit.java:383` | the operator sets a disposition on item A, a task edits or promotes A, then the operator updates item B | the guard compares one `draft.updatedAt()` for the whole draft; B's update refreshes it, so A's newer edit passes and `writeRegister` overwrites it (EDIT/DROP replace the newer state, a promoted item loses `promoted_to` and its staged row is orphaned). The single-item test cannot fail on this path. CodeRabbit thread PRRT_…PQQ, open. | major |
| **M2** (re-read) | `ReviewCommit.java:414` before `:417`, Javadoc `:49-52` | a crash between the register write and `queue.create`, then another writer stages the same plan id | the register says `promoted` with no row; `promotionFindings` reports "a queue row of the plan id exists" for ever. Nothing marks the reservation. The Javadoc says the row is staged before the item becomes promoted: the code does it the other way. This is the lane's own residue (reservation/compensation marker). | major |
| m1 (re-read) | `EpicRegisters.java:475` | a task's watch closure (state `DROPPED`) after an unreviewed finding was opened | the closure counts as the last review, so the finding drops out of the `needs_operator` count | minor |
| m2 (re-read) | `ReviewCommit.java:303` and `DecompositionChecks.java:349`, `EpicQueueRow.java:106` | a 60 to 64 character plan id | the ordinal `"PLAN-"+planId` is 65 to 69 characters, `EpicQueueRow` throws, and `promotionFindings`, `doneOffered()` and `commit()` throw instead of returning a finding or `false`. Ledger unchanged (throws before any write). The same defect exists in the decomposition path. CodeRabbit thread PRRT_…PQJ, open. | minor |
| m3 to m6 (leaf, unverified) | `ReviewCommit.java:344`, `:372`; `ReviewDraftStore.java:98`; `ReviewDraft.java:207` | a finding opened after the draft was built is not covered yet ends "new"; no state machine on dispositions (KEEP revives a promoted item); `ReviewDraftStore.read` takes no lock and writes are last-writer-wins; discard and instruct-again are one body | minor each | minor |

**Layer 3 not shown by reading:** the real lock behaviour and lock order (`ReviewCommitTest` uses a mock `LockManager`; reentrancy of `FileLockManager` read as sound), and whether the commit instance is rebuilt per call.

**Layer 3 verdict:** findings — 2 majors (M1, M2), reported to the operator at once.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | records of four or more components carry `@Builder`; Optional only as a return; `@NullMarked` | conforms (leaf) | `ReviewDraft`, `Disposition`, `DraftedRow` |
| CLAUDE.md § Dependency Rules | `pm-workflow` depends on `pm-core` alone | conforms (leaf) | imports of `ReviewCommit`, `EpicRegisters` |
| CLAUDE.md § Code Standards | test data from `cui-test-generator`; EasyMock; no AAA comments | conforms (leaf, sampled) | `ReviewDraftGenerator`, `createMock` |
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | conforms (sampled), not_shown_by_reading for the full tree | 1,800 test lines not scanned |
| lane's own rule | pre-commit gate rewrites outside the plan's scope go in their own commit | not_shown_by_reading | a squash merge hides commit boundaries (eleven out-of-scope files above) |

## Minors kept here (no deliverable)

m1 to m6 above and the layer-2 minors (single-item stale test, discard and instruct-again one method) stay in this record under the default profile; m2 rides with M1 where it
is placed. Each is listed with its file and line.

## Metrics and Anomalies

- Tokens: `unknown`; `plugin_version` `unknown`; effort `high`.
- Duration: lane start 10:20Z (first CodeRabbit trigger) to merge 22:09Z; most of it quota waits (three triggers, two quota refusals, 90-minute windows).
- Anomalies: self-review `budget-exhausted`; the merged base briefly failed `OutboundCallsArchTest` (corpus refactor), the operator answered "Is fixed. rebase and continue"; every build `in_process_fallback`; shell `grep`/`tail` in the run (the lane's own rule deviation).

## Routing and Merge Behavior

- Review: CodeRabbit required, `quota_limited`; 14 inline threads fixed and resolved; `runbook_lane review-gate --pr-number 996` re-read at 2026-12-17T03:17Z: `unresolved_review_threads: 2` (the landing says 0), `review_body_findings_total: 1`, `review_body_findings_handled: 0` (the landing says 1; the handled count is **not re-verified**). The two threads' `created_at` is `2026-12-16T22:14:27Z`, after the merge at `22:09:04Z`: recorded as a **post-merge change, NOT a false claim**.
- CI/merge: `pr_state: merged`, `merge_commit_sha: e3293ee34…`; merged through the queue; no conflict.
- Sonar: the landing says 0 open and gate OK at `428ab3f7d`; the read at 2026-12-17T03:17Z is `undecidable` (`head_revision_unavailable`, the PR is merged) with `analysis_revision` `428ab3f7d`, the revision the lane cites: the `0` is the lane's claim, **not re-verified**.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` `#996`; `landing` `landings/PLAN-CL-11.md`; `plan_marshall_plan_id` `rb-cl-11-epic-review`
- [x] epic.md: the two majors recorded in Open Defects with their placement
- [x] resume anchor updated; `queue-view.md` regenerated; message archived; pair archived

## Follow-Ups

Routing under the `default` profile and the operator's standing leftover rule (R22 point 3, s3/s4): the majors M1 and M2 go to the staged plan whose declared surface holds the same
files, **PLAN-CL-79** (it declares `ReviewDraft`, its codec and schema, `EpicRegisterItem`, `EpicQueueRow`): one deliverable for the per-item reviewed version and the
write order with a reservation marker. m2 (the 65-character ordinal) rides with it. The operator is told where each item went. Both are layer-3 defects: reported at once; the
placement is the operator's standing word of 2026-12-13 and 2026-12-17 ("do as proposed, where more than 70% confident").
