# Plan register of the three successor epics (authoritative for drafting)

Operator decisions of 2026-12-10:
- Three epics:
  - `pm-mcp-core-closure` (prefix PLAN-CL, scope 4).
  - `pm-mcp-core-providers` (PLAN-PV, scope 2).
  - `pm-mcp-core-architecture` (PLAN-AR, scope 2).
- All three use plan profile `default`, with a hard cap of 5 deliverables per plan.

Notation:
- "old NN Dk" is deliverable k of `PLAN-V2-NN`. Its spec is in `/home/oliver/git/pm-mcp-core/.plan/local/worktrees/_orchestrator/.plan/archived-orchestrators/pm-mcp-core-m2-m4-v2/plans/`.
- "pkg X Tn" is task n of `doc/plans/X.adoc`.
- "new" is work no old spec carried; the re-grounding reports `regr-*.md` describe it.
- Dep = an in-epic `Depends on:` plan id.
- Out = a prerequisite outside this epic. It goes in prose, never in `Depends on:`.

## pm-mcp-core-closure (PLAN-CL-NN)

### WS-01 closure-and-index-truth
- CL-01 index-truth-and-package-closures — new; doc only, no test and no Java. Contents:
  - D1: close the two built packages worker-activity and supervision-scenarios (rows `done`, files deleted, tails to the register).
  - D2: correct the rows and package files to the code: mark phase-sub-workflows T10 obsolete, record the blocked tails of client-profile-measured-values and job-confinement-and-environment, fix the stale `Relies on` cells (regr-F NOTES 1).
  - D3: write the owed-outside register in `doc/plans/owed-outside.adoc` (settled), a list of every FOREIGN item with its recipient repository (regr-A…G). CL-70 to CL-74 write their own tails; any plan may append its own lines, and a plan landing before CL-01 names them in its pull request for CL-01 to collect (grilling pass 5, A-3).
  - Not this plan's: the close of decision-log-renames (CL-32 D4, H3).
  - Dep: none.
- CL-02 harness-names-in-code — pkg harness-names-in-code T1-T4. Dep: none. Run when few plans touch runtime.worker.
- CL-03 generated-builder-check-and-doubles — old 297 D1-D4, plus the stale CLAUDE.md sentence "until PLAN-V2-125 and PLAN-V2-126" (regr-G D20). Dep: none.
- CL-04 conformance-sweep-and-closing-minors — new (regr-G). Contents:
  - D1: the generic-catch sweep over all 24 production sites at the head (the 10 of the register: JobSettlement:227, StageRunner:436,514, StageWorkerJobs:445,461, SubprocessJobRunner:1546,1615,1865,1874, GitConfigurationListing:273; plus 14 found at the head), each narrowed, kept with its reason or removed, in one repository ADR.
  - D2: the icon-store and SVG-sanitiser minors (SvgSanitiser:152-169, IconStore:288, IconStore:339-342).
  - D3: GitMetadataDigest:778-783 `~user`, the JobConfinementComposer:478-484 link entry (pinned, watch stays open), the mutation check of ProfileWorkerEligibilityTest:261.
  - D4: the three closing leads of the predecessor (PLAN-V2-279 D3 remainder, PLAN-V2-284's survivor test and lock wording, the QuestionLogRecordReader/ScopeIntegrity lead).
  - Dep: none.

### WS-02 epic-ledger-records
- CL-05 epic-queue-row-record-store — old 291 D1-D4, plus the V2-03 carry (D4). Dep: none.
- CL-06 epic-inbox-and-registers — old 07, re-cut to 4, plus the Wa26 carry. Dep: CL-05.

### WS-03 epic-engine
- CL-07 epic-surface-and-ended-acts — pkg epic-surface-and-ended-acts T1-T3. Dep: CL-05.
- CL-08 epic-next-work-and-toggle — old 38 D2, 27 D3 (= 38 D3), 27 D4 (= 38 D4), 38 D5 and 21 D5. Carries regrounded_at_sha, reground_verdict and overlap_found (regr-G D12). Dep: CL-05, CL-06, CL-07, CL-14, CL-16.
- CL-09 epic-archive-cancel-and-through — old 27 D5, 27 D6 and 38 D8. Dep: CL-08, CL-15, CL-16.
- CL-10 epic-decomposition — old 32 D2, D5 and D7, plus pkg epic-decomposition T6 (source_claims) and T7 (redraft keeps edits, PM-WATCH-DISP-86). Carries PM-WATCH-GEN-64. Dep: CL-05, CL-07.
- CL-11 epic-review — old 64 D2 (engine side only) and 64 D4. Dep: CL-06, CL-10.
- CL-12 epic-reactions — old 38 D6, D7 and D9, plus the follow-up row of a re-plan. Dep: CL-08, CL-10, CL-43, CL-81. Out: PV ci.pr-observe (PLAN-PV-02).
- CL-13 project-release — old 27 D7, cut into 3. Dep: CL-09, CL-16, CL-15, CL-22, CL-82.

### WS-04 plan-control-and-holds
- CL-14 plan-activity-pause-and-start — old 21 D2, with D6 merged in. Dep: none.
- CL-15 plan-archive-writer-and-end-port — new. Contents: the `finalize.archive-plan` writer, the `archive/<plan_id>/` layout, and the pm-core port through which pm-runtime ends a plan or epic. Dep: none.
- CL-16 plan-ends-and-settings — old 21 D3 and 21 D4. Dep: CL-14, CL-15, CL-22.
- CL-17 plan-holds — old 21 D7, without `overdue`; D5 (grilling pass 5, M2) the raisers of `integrity_breach` (`store_tampered`, `enrolment_tampered`, `git_metadata_changed`) and the in-place change of `status.schema.json`'s `integrity` object to a list of causes (R13, version 1). Its release wait row goes through `MetricsStore.append` with CL-26's typed `wait` row (C-8). Dep: CL-14, CL-16, CL-26.
- CL-18 ci-wait-record — old 293, with D1 and D2 merged. Dep: CL-22.
- CL-19 overdue-hold — old 221 D1-D5. Carries PM-WATCH-GEN-64 where it applies. Dep: CL-18, CL-17.

- CL-86 configuration-model — new (grilling G15): compiled-defaults table, effective-configuration resolver, `config_hash`. Dep: none.

### WS-05 operator-surfaces
- CL-20 operator-report-store — old 41 D2, D3 (no `epic.overlap_found`), D4 (writer seam only), D5 and D6. Dep: none.
- CL-21 operator-report-read-and-completion — old 41 D7 (logic only), D8 and D9. Dep: CL-20, CL-15, CL-22, CL-26 (the typed `wait` row, D-12).
- CL-22 plan-status-parity — old 26 D9, plus the wire fix `not_in_this_plan` → `not_in_plan`. Dep: none.
- CL-23 plan-process-tree-and-events — old 26 D2 and D3, plus pkg process-and-overview timeline, counters with caps, job elapsed vs budget, and tokens.changed. Dep: CL-22, CL-18, CL-14, CL-26.
- CL-24 needs-operator-overview-and-ended-work — old 26 D4, D5, D6 (+ D8) and D7. Dep: CL-23, CL-15, CL-17.
- CL-25 positioned-layout-unit-adapter — old 292, plus the V2-44 carry (D3). Dep: none.
- CL-26 runtime-metrics — old 42 D2-D5 (OpenMetrics dropped, L-86; add `work.waits`). Micrometer: seam only, the adapter is the server's (reconciled 2026-12-11). Dep: none. Its held figure needs CL-17's hold record, its paused figure CL-14's pause record. Its `pm-runtime` wait rows are `build`, `model_job` and `git`; `merge_mutex` is CL-55 D1's, `server_retry` CL-23 D5's, `review_bot_window` CL-51 D5's (D-6, D-7).
- CL-27 runtime-control — old 73 D2, D3 (+ D4), D5 and D8, plus pkg runtime-control T8 (not responding). Dep: none.
- CL-28 runtime-update — old 73 D6 and D7. Transferred out of the epic 2026-12-11 (project milestone planning; open question `registry-credential`).
- CL-29 cleanup-residue-sweeps-and-settings — old 74 D2, D3 and D8. Dep: CL-26.
- CL-30 cleanup-journal-and-decisions — old 74 D5 and D6, plus D3 (grilling pass 5, M6): the recurring-waiver count, a `pm-core` reader over the `waiver_waived` audit records of 90 days (pkg cleanup T9). Dep: none.
- CL-31 cleanup-deletion-and-due-check — old 74 D7 (per kind) and D4. Dep: CL-30, CL-20, CL-15, CL-29, CL-26.

- CL-85 fix-balance — new (grilling G2): `fix_balance[]` and `net_worse`. Dep: CL-21, CL-41, CL-83, CL-81, CL-88 (the `{remediation_class, round}` value of the commit decision, G-7). Out: PV-09 (diff hunks).

### WS-06 decisions-roles-qualification
- CL-32 decision-log-writer — new. Contents: the `decision-log.jsonl` record writer for plan, entry, setup and epic scopes, and the decision-log-renames source names. Dep: none.
- CL-33 decision-unit-read-back-and-waiver — old 295 D1-D3. Dep: CL-32.
- CL-34 decision-setup-and-entry-scopes — old 295 D4 and D5. Dep: CL-33.
- CL-35 qualification-digest-binds-harness-profile — old 300 D1-D3. Dep: none.
- CL-36 decision-calibration-record — old 60 D1-D4. Operator or spec question: "its codec" vs "no codec of its own". Dep: none.
- CL-37 quorum-adjudication — pkg decision-quorum-and-calibration T1-T5. Dep: CL-32, CL-33, CL-36.
- CL-38 quorum-roles-calibration-and-corrections — pkg decision-quorum-and-calibration T6, T7 and T9. Dep: CL-37, CL-36, CL-15.

### WS-07 planning-phases-lanes-replanning
- CL-39 self-review-submission-shape — pkg self-review-submission-shape T1. Dep: none.
- CL-40 phase-sub-workflows-sanity-phase-and-land-lane — pkg phase-sub-workflows T1, T2, T4, T5 and T9. Dep: none.
- CL-41 remediation-units — pkg remediation-units T1-T4. Dep: CL-40, CL-51. Out (holds emit): AR-09 D2 (`FailureEnvelope`). `decision.blocks` is built by V2-23 (#850); its decision records go through CL-32's writer by a port (G4).
- CL-42 initial-lane-router — pkg initial-lane-router T1-T4 and T7. Dep: CL-40.
- CL-43 re-planning — pkg re-planning T1-T4 and T6. Dep: CL-40, CL-46, CL-87. Out: PV-09 (trial merge).
- CL-44 qgate-build-scope-and-lane-gate — pkg phase-sub-workflows T7 and T8, initial-lane-router T5 and T6. Dep: CL-40, CL-42, CL-51, CL-87. Out: the AR build map and derive-verification (PLAN-AR-02), domain-detect (PLAN-AR-07) and the module graph (PLAN-AR-01, PLAN-V2-14).

### WS-08 task-path-own-calls-change-map
- CL-45 task-envelope-and-diff-packages — old 294 D1-D3 (document only). Dep: none.
- CL-46 task-envelope-execution — new code package, tasks as 294 D1 defines them. Dep: CL-45.
- CL-47 task-diff-record — new code package, tasks as 294 D2 defines them. Dep: CL-45, CL-46, CL-52, CL-53, CL-87.
- CL-48 own-calls — old 77 D2-D4, plus the Wa52 carry. Dep: CL-46, CL-47, CL-32.
- CL-49 change-map — old 78 D2-D5 (D4's placement half goes to CL-50). Dep: CL-47, CL-32, CL-33, CL-57, CL-87. Out (ports, no emit hold): PV tree listing (PLAN-PV-01), AR-06 D1 (edge resolvers).
- CL-50 own-calls-and-change-map-read-and-judged — old 280 D1 and D2. Dep: CL-48, CL-49, CL-21, CL-54, CL-39, CL-87.
- CL-87 phase-4-remainder-and-footprint-record — new (grilling pass 3, E-1, E-2, I6): `TaskGraphValidator`, the task derivation and its dry-run in `OutlineValidator`, the logic of `plan.describe-tasks`/`revise-tasks`/`qgate`, the `references.json` record and codec, the realized-footprint capture and the three-way reconciliation. Dep: CL-46, CL-40.
- CL-88 phase-5-remediation-routing — new (grilling pass 4, E-12, J2): `execute.route-build-cause` with the `sweep` cause, `execute.allocate-remediation` and `plan.allocate-remediation-tasks`, `execute.route-commit-cause`, the routing into `execute.remediation-commit`. Dep: CL-83, CL-41.

### WS-09 finalize-and-merge
- CL-51 findings-seam-and-security-members — pkg remediation-units T6 and security-audit-and-code-scanning T1 and T2 (re-enable FindingSchemaParityTest). Dep: none.
- CL-52 finalize-prune-and-step-order — pkg finalize-prune-and-land-files T1 and T3. Dep: CL-51.
- CL-53 commit-boundary-protected-paths — pkg commit-boundary T1, plus the remaining protected-path families (PM-WATCH-PHASE-130/131) and the W9 carry. Dep: none.
- CL-54 finalize-pipeline-records — pkg finalize-pipeline-and-merge T1, T2, T6, T7+T8 and T9. Dep: CL-40. Out (no emit hold): AR-09 D1 (build-neutral derivation), PV-01 (merge-base).
- CL-55 finalize-merge-path — pkg finalize-pipeline-and-merge T3, plus the full closed outcome list of `merge.gate-entry` (H-1). Dep: CL-54, CL-18. Out (holds emit): PV-01 (merge-base, `GitBranchSyncStatePrimitive`). Out (no emit hold): PV-09 D2 (`git.diff`), PV CI operations (PLAN-PV-02, PLAN-PV-03), AR-05 D4 (seeded CI wait budget).
- CL-56 finalize-pre-merge-barrier — pkg finalize-pipeline-and-merge T4 and T11. Dep: CL-54. Out: AR baseline separation (PLAN-AR-11), PV ci.checks (PLAN-PV-04).
- CL-57 finalize-sanity-check-phase — pkg finalize-pipeline-and-merge T5 and T10. Dep: CL-40, CL-81. Out: AR domain-detect (PLAN-AR-07).
- CL-58 security-calibration — pkg security-audit-and-code-scanning T3. Dep: CL-51, CL-15, CL-52. Out (no emit hold): PV-01 D4 (`git.blame`).

### WS-10 start-sources-units-lessons-grants
- CL-59 start-from-clients — old 24 D3, D4, D5, D6 and D8 (D2's Javadoc fix folds in; D7 is merged with CL-76). Dep: none.
- CL-60 source-intake-external-sources — old 133 D1-D5, plus the Wa89 carry. Dep: CL-59, CL-82, CL-53.
- CL-61 source-intake-documents-and-ledger — old 296 (D3 merged into D2; D4 is addressing logic only). Dep: CL-59, CL-05, CL-82.
- CL-62 unit-levels-and-recipes — old 54 D2 and D3, plus 69 D3 (the shared level resolver). Dep: CL-59.
- CL-63 process-designer-designable-set-and-validation — old 69 D2, D4, D5 (data read), D10 and, folded from CL-65 (H23), D13. Dep: CL-62.
- CL-64 process-designer-catalogue-and-placing — old 69 D6, D7 and D8. Dep: CL-63, CL-23.
- CL-65 call-graph-keys-by-unit — superseded 2026-12-11 (grilling pass 2, H23): folded into CL-63 as its D5; row and spec archived.
- CL-66 process-designer-project-placing — old 69 D9, cut to the in-force rule and the unit glue (grilling G1; the short landing is CL-82's). Dep: CL-64, CL-82. Out: the unit text of `git.land-unit` (plan-marshall-mcp).
- CL-67 lesson-lifecycle-submit-and-audience — pkg lesson-lifecycle T1-T3. Dep: none.
- CL-68 lesson-lifecycle-maintenance-and-acts — pkg lesson-lifecycle T4-T7. Dep: CL-67, CL-29 (the sweep's list-apply contract, K-4).
- CL-69 access-grants-record-and-check — pkg access-grants T1-T4. Dep: CL-61.

### WS-11 worker-and-job-runtime
- CL-70 profile-verification-job-root-and-hold — old 299 D1-D3. Note: the DecoyPlacement:254 tmpdir manifest stays operator-deferred. Dep: CL-01.
- CL-71 host-resident-surface-inventory — old 70 D1-D3, plus the `tools.idioms` span form (grilling G14) and PM-WATCH-CLIENT-1/-2. Dep: CL-01.
- CL-72 question-continuation-resume-gate-and-inline-settings — pkg question-continuation T3, T5 and T6, plus client-profile-measured-values T2. Dep: CL-01, CL-70 (A-13).
- CL-73 build-egress-and-read-set — pkg job-confinement-and-environment T10, the T3 gaps and the 146 minors, plus the Op29 carry (the job record's egress field and the WorkerEgressProxy production caller). The W4 consent is recorded as blocked on pm-mcp-clients exec-hardening. Dep: CL-01.
- CL-74 transcribe — pkg transcribe T1-T4. Dep: CL-01.

### WS-12 chat
- CL-75 chat-engine — old 29 D2, D3 and D4. Dep: CL-40.
- CL-76 chat-subjects-and-transcripts — old 29 D5, D8, D9 (+ 24 D7), D10 and D11. Dep: CL-75, CL-59, CL-24, CL-33, CL-10, CL-82, CL-78.
- CL-77 chat-plan-revision — old 75 D2-D5. Dep: CL-75, CL-43, CL-78, CL-08.
- CL-78 chat-reply-stream — pkg chat-reply-stream T1-T6 (≤5 deliverables). Dep: CL-75.
- CL-79 chat-context — pkg chat-context T1-T8 (≤5 deliverables). Dep: CL-78, CL-77, CL-11, CL-32, CL-34 (L-8; the `after_chat` writer is CL-34 D1's answer transaction, which makes the CL-32 edge redundant; the spec keeps it as an explicit statement of the record's owner).
- CL-80 chat-narrative — pkg chat-narrative T1-T6 (≤5 deliverables). Dep: CL-79, CL-43.

### Added after the register (2026-12-10/11)
- CL-81 epic-landing-linkage-and-mailbox-seams. Dep: CL-05, CL-06.
- CL-82 short-landings-and-create-scope-sequence. Dep: CL-59, CL-84, CL-81. CL-55's merge dispatch through a port (G4).
- CL-83 phase-5-execute-remainder. Dep: CL-44, CL-46, CL-52 (the widened `StartRequest` for the bisection, G-3).
- CL-84 epic-worktree-and-landing-job. Dep: CL-05, CL-06. CL-55's merge dispatch through a port (G4). Out: PV-01, PV-02..04, PV-09.

## pm-mcp-core-providers (PLAN-PV-NN)

### WS-01 git-contract
- PV-01 git-status-merge-base-and-tree-listing — new. Contents: `git.status` (with `--ignored`), merge-base, and tree listing at a ref, in pm-provider-git `GitOperations` and its native variant. These are needed by AR-10, AR-11, AR-05 and CL-49. Dep: none.

### WS-02 ci-contract-and-providers
- PV-02 ci-operation-list-and-pr-observe — old 298 D1 (complete the list: pr-find, labels, repo-file, org-repos, code-search) and D2. Dep: none.
- PV-03 ci-merge-enqueue-and-refusals — old 298 D3 and D4. Dep: PV-02.
- PV-04 ci-checks-and-remaining-operations — old 298 D5, cut into ≤5. Dep: PV-02.
- PV-05 forgejo-provider — old 72 D2 (CI contract half; the findings half is decided at the outline) and D3 (the ci_provider probe only). Dep: PV-02.
- PV-06 github-code-scanning — pkg security-audit-and-code-scanning T4. Dep: none. Out: CL-51 (the Finding members).
- PV-07 granted-provider-reads — pkg access-grants T5. Out: CL-69.
- PV-08 provider-completeness — see its spec.
- PV-09 git-trial-merge-diff-hunks-and-path-log — new (grilling G3): trial merge (CL-43), diff hunks (CL-85), path-limited log of unpushed commits (CL-84). Dep: none.

## pm-mcp-core-architecture (PLAN-AR-NN)

### WS-01 architecture-graph-and-queries
- AR-01 axis-contracts-and-merges — old 30 D1-D3, D4 folded, plus the Axis D adapter. Dep: none.
- AR-06 architecture-resolvers — old 79 D1-D3 (pure functions over job output). Dep: AR-01. Out: PLAN-V2-14 (old epic, running).
- AR-08 architecture-queries — old 80 D1-D4 (D3 without the import scanners). Dep: AR-01, AR-02, AR-06.

### WS-02 build-map-and-domain-verbs
- AR-02 build-map-and-derive-verification — old 35 D1-D4. Dep: AR-01 (only D3 needs it). Out: PLAN-V2-14 (doc overlap).
- AR-03 documentation-domain-verbs — old 61 D1-D3. Dep: none.
- AR-07 domain-detect — pkg domain-extensions-and-architecture T7 (widen-only detection, tie rule, PM-WATCH-PHASE-67). Dep: AR-01.

### WS-03 gate-honesty-and-build-chain
- AR-04 gate-coverage-facts — old 37 D2 and D3, plus 55 D1 (the pure verdict engine). Dep: none.
- AR-05 adaptive-timeout — old 51 D1-D4. Out: PV-01 for D2's ignored-file count.
- AR-09 build-parsers-freshness-evidence-uncovered — pkg build-parsers-and-gate-honesty T2, T4 and T5. Dep: AR-02.
- AR-10 gate-population-and-side-state — old 37 D1 and D4. Dep: AR-02, AR-04. Out: PV-01.
- AR-11 baseline-separation — old 55 D2-D4, plus 290 D1-D2 folded in. Dep: AR-04, AR-10. Out: PV-01, PV-04 (ci.checks).

Grilling pass 2 (2026-12-11): the `Dep:` lines above follow each spec's `Depends on:` after the answers H1–H31 (`decisions-2026-12-10.md` § grilling pass 2).

Grilling pass 4 (2026-12-11): the `Dep:` lines above follow each spec's `Depends on:` after the answers J1–J5 (`decisions-2026-12-10.md` § grilling pass 4).

Grilling pass 5 (2026-12-11): the `Dep:` lines above follow each spec's `Depends on:` after the settlements and the answers M1–M8 of pass 5. New hard edges: CL-72→CL-70 (A-13), CL-17→CL-26 (C-8), CL-21→CL-26 (D-12), CL-85→CL-88 (G-7), CL-68→CL-29 (K-4), CL-83→CL-52 (G-3), CL-79→CL-34 (L-8); all acyclic. CL-17 gains D5 (M2) and CL-30 D3 (M6). Rows CL-01 and CL-04 (A-4), CL-41 (F-1), CL-54, CL-55 and CL-58 (H-18) and CL-26 (D-4) are corrected to their specs. The sibling-epic findings are handed over, not applied (M8, `restructure/pass5-sibling-handover.md`).
