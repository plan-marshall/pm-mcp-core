envelope_version=1
sender_type=plan
sender_id=rb-cl-57-finalize-sanity-check-phase
epic=pm-mcp-core-closure
kind=landing
created=2026-12-18T01:28:43Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-57-finalize-sanity-check-phase
epic=pm-mcp-core-closure
pr=#1045
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=6
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

# PLAN-CL-57 landing report — The sanity check: run, steps, team files, surfacer selection

guard: none on this harness (unenforced)

Merged as PR #1045 at merge commit `9199b4ea7e1a69280eb965c8b622c3382e79a048` (head `ed28fb178`).
The standalone base-evidence tree `cl-57-finalize-sanity-check-phase-base` at `820d9a5c` was removed with
`git worktree remove`; the plan worktree was removed, the branch refs pruned, and the main checkout is at the
merge commit.

## 1. Deliverables

All six deliverables are met. The PR body's **Test evidence** section is the durable record a later reader checks
for each Done-when's order, test name and failing-run output identifier.

- **D1 — run engine, item model, team-file stores** (`81d930574`, review fixes in `515fa0b6c`, `3b0bf115f`,
  `8f0dd013c`, `aa1ebcdc0`): **met**. Order `test-first`. Tests `SanityRunTest` and `SanityTeamFilesTest`; failing
  run at `820d9a5c` in base worktree logs `maven-2026-12-17-170209.log` (pm-core compile failure naming
  `SanityTeamFiles` absent) and `maven-2026-12-17-170310.log` (pm-workflow compile failure naming `SanityRun` absent);
  passing on the final head `ed28fb178` (build logs below). Includes stable item keys, decision filter, `FIX_OPEN`
  state (FIX-answered items stay out of the question), indeterminate budget/retry tests, contributed step and
  duplicate refusal, schema-derived team-file readers, numeric version spellings, size guard and refusal fixtures.
- **D2 — `markers`, `added-lines`, `LedgerTextCheck`** (`0d02618ea`, fixes through `ed28fb178`): **met**. Order
  `test-first`. Tests `LedgerTextCheckTest`, `MarkersStepTest`, `AddedLinesStepTest`; failing run at `820d9a5c` in
  `maven-2026-12-17-170209.log` / `maven-2026-12-17-170310.log`; passing at `ed28fb178`. `PLAN-CL-10` had landed
  (`9a112dd56`), so this plan wired `LedgerTextCheck` into `EpicSpec`, `DecompositionDraftStore` and
  `ReviewDraftStore`, and `LedgerTextCheckTest.draftWriterWritesNothingWhenRefused` proves nothing is written when
  refused. The plan's optional "emoji sequence accepted" control was resolved in favour of the product specification
  (Model Work § Epic Coordination "with no exception") and the operator decision recorded in `PM-WATCH-DISP-73`:
  `LedgerTextCheck` refuses the whole `HiddenCharacters` table while the `added-lines` step keeps its own
  emoji-sequence and file-start-BOM exceptions. Added 2026-12-16 marker list and negative controls (`exit(`,
  `benefit(`) are covered by `MarkersStepTest`; failing at `820d9a5c` log `maven-2026-12-17-170310.log`, passing at
  `ed28fb178`.
- **D3 — `dependencies` step and baseline** (`b9714688f`, fixes in `515fa0b6c`, `3b0bf115f`): **met**. Order
  `test-first`. Test `DependenciesStepTest`; failing at `820d9a5c` in `maven-2026-12-17-170310.log`; passing at
  `ed28fb178`. Covers added direct/transitive grouping via `group`, removed, plugin, changed version, accepted
  baseline passing later, failing listing indeterminate, empty-group refusal at listing construction and
  delimiter-safe coordinate keys.
- **D4 — `fix-proof` step and documentation** (`a4cc9410c`, fixes in `515fa0b6c`, `3b0bf115f`, `8f0dd013c`,
  `aa1ebcdc0`): **met**. Order `test-first`. Test `FixProofStepTest` plus `BuildRowMembers` coverage; failing at
  `820d9a5c` in `maven-2026-12-17-170310.log`; passing at `ed28fb178`. Covers proving red run, changed test, no red
  run, another test, other criterion's deliverable, `D-1`/`1`/`-1` deliverable-id forms, `fix_red_missing`,
  unreadable ledger/missing intent or outline, and surefire/package-path failed-test identity resolution; docs and
  ADRs updated (`workflow-sanity.adoc`, `workflow-finalize.adoc`, `core-store.adoc`, ADRs workflow-finalize/006,
  core-store/125, core-text/001, watch and traceability).
- **D5 — surfacer and retrospective-aspect selection** (`0241a0e23`, fixes in `515fa0b6c`, `aa1ebcdc0`): **met**.
  Order `test-first`. Test `SurfacerSelectionTest`; failing at `820d9a5c` in `maven-2026-12-17-170310.log`;
  passing at `ed28fb178`. Covers detected-domain selection, `not_run` matched control, `not_covered` reasons,
  `zero_detectors`, AsciiDoc own class, `other`-only footprint excluding `OTHER` from applicability, mixed-footprint
  uncovered classes, and re-round invariance. `PM-WATCH-EXT-13` rewritten to its detector remainder.
- **D6 — sanity team files closed schema and consequence class** (`a83140c47`, pin updated in `7522eb321`):
  **met**. Order `test-first`. Tests `SanityTeamFilesTest` per-rule refusing fixtures, `ConfigConsequenceClassTest`
  population and `ConfigFileKindPinTest`; failing at `820d9a5c` in `maven-2026-12-17-170209.log`; passing at
  `ed28fb178`. Schemas live beside the writer in `pm-core` `core/store/` (`sanity-dependencies.schema.json`,
  `sanity-markers.schema.json`; the spec's Expected Surface note mentions `core/config/` only as an observation;
  `core/store/` is where the writer and ADR 125 live). Both kinds carry `REFUSE_LIFECYCLE`; pin count 74 and PIN
  `320fa820a74a3847a6cf6bc25588a5437c892911f1c235447327fdbd991f0172`. Watch items `PM-WATCH-PHASE-60`, `-122`,
  `-123`, `-124`, `PM-WATCH-EXT-13`, `PM-WATCH-EXT-43` and `PM-WATCH-DISP-73` are rewritten to their remainders.
- **No claim outrunning evidence** — order `none` — **met**: the phase and sub-workflow units/question text, git
  read adapter, offline listing job, instruction-rule port implementation, `sanity.item` writer (`PLAN-CL-32`),
  operator `accept` act, push credential barrier, `fix_test_changed` item and surfacer detectors/report engine are
  listed as owed outside in the PR body.
- **Build** — order `none` — **met** (targeted/per-module runs as the spec permits; full `verify` exceeds the
  host's 1,500 s bound): final head `ed28fb178`:
  - `verify -Ppre-commit -pl pm-core,pm-workflow -am -DskipTests`: green, `maven-2026-12-18-005821.log`
  - `verify -Pcoverage -pl pm-core,pm-workflow -am`: green, 12,954 tests, `maven-2026-12-18-010051.log`
  - `verify -Pintegration-tests -pl pm-core -am`: green, 21 tests, `maven-2026-12-18-010232.log`
  - merge commits were also built locally: `d3fdec0ab` (`maven-2026-12-18-003203.log`, `003442.log` 12,954 tests,
    `003655.log` 21 tests), `77d155b6d` (`000610.log`, `000811.log` 12,903 tests, `001026.log` 21 tests),
    `aa1ebcdc0` (`233923.log`, `234151.log` 12,903 tests, `234407.log` 21 tests), `8f0dd013c`
    (`224651.log`, `224926.log` 12,900 tests, `225216.log` 22 tests).
- **Sonar** — order `none` — **met**: read at final PR head `ed28fb178`: `confirmed`, 0 open new-code issues
  (no open issue keys, no hotspots), quality gate `OK` (new reliability 1, new coverage 92.6%, duplication 0.0%).
  CI and the merge-group run passed.
- **Re-read at head of main** — order `none` — **met**: branch base and later merges are recorded in the progress
  file; `PLAN-CL-10` had landed; `PLAN-CL-32` had not landed.

## 2. Personas and skills

- Personas: `persona-implementer` for all production/test work, `persona-code-reviewer` for the three self-review
  rounds and PR-comment triage, `persona-documenter` standards for guide/ADR/watch updates, `persona-module-tester`
  standards for JUnit tests.
- Domain skills loaded: `pm-dev-java:java-core`, `java-lombok`, `java-null-safety`, `junit-core`,
  `pm-dev-java-cui:cui-testing`; D4 also used `pm-dev-java:javadoc` and `pm-documents:ref-asciidoc`.
- Declared skills per deliverable are unchanged; `skills_note: declared`.
- Surface drift: review fixes touched `pm-core` `core.build/BuildRowMembers.java` and
  `core.role.corpus/JsonValue.java` (both in the already-covered `pm-core` module, no new domain skill needed).
  `pm-workflow` and `pm-core` skills above applied throughout.

## 3. Hypotheses

- D1: no sanity-check class existed at the base — **confirmed** (no `SanityTeamFiles`/`SanityRun`/`LedgerTextCheck`
  in `pm-core`/`pm-workflow` at `820d9a5c`; base-evidence compile failures).
- D2: offline dependency listing is an assembly job, no build operation here — **confirmed**; port is the whole
  in-repo share (`SanityRun.DependencyListing`).
- D3: `sanity.item` decision writer needs `PLAN-CL-32` — **confirmed** not landed; decisions arrive through
  `SanityRun.ItemDecisions` port.
- D6: no writer/reader of `.marshall/sanity/<check>.json` and no schema under `core/config` before this plan —
  **confirmed**; schemas placed in `pm-core/src/main/resources/de/planmarshall/core/store/` per ADR 125.
- `PLAN-AR-07` (`domain-detect`) not called: detected domains passed into `SurfacerSelection` as values —
  **confirmed** (spec H1).
- `PLAN-CL-10` landed (`9a112dd56`): this plan wired `LedgerTextCheck` into its three writers and tested
  "nothing written" — **confirmed**.

## 4. Findings and dispositions

- **Self-review**: round 1 found 9 issues, fixed in `29796b5f3`; round 2 found 5 low issues, fixed in
  `ca5e48298`; round 3 reported **no open findings** — `self-review: clear`.
- **CodeRabbit** (required; `review_complete_after_handling: true`): reviews on heads `493b92cd6`, `7522eb321`,
  `5f2e66272`, `d3fdec0ab` found 34 inline threads total (19 + 9 + 4 + 2). All threads were fixed or answered and
  resolved:
  - 19 at `493b92cd6` → fixed in `515fa0b6c` (FIX items out of question/`FIX_OPEN`, schema-derived member sets,
    numeric version spellings, writer size guard, malformed-number handling, emoji variation/ZWJ rules, coordinate
    key encoding, credential path redaction, SurfacerSelection `other`/mixed uncovered, enum-derived test
    populations, marker/provider cases derived from production, docs); retry-loop thread answered with stated
    reason citing PLAN-CL-57 Deliverable 1(b)/(c) and the owed retry-wait state; marker-list mirror thread answered
    with stated reason (AsciiDoc contract cannot generate Java constant).
  - 9 at `7522eb321` → fixed/answered in `3b0bf115f` and `8f0dd013c` (qualified-class test-path resolution with
    explicit path precedence, `NumberFormatException` → `MalformedJson`, provider token full redaction, O(n)
    code-point scan, marker path redaction, nullable test parameters); marker-list thread answered with stated
    reason.
  - 4 at `5f2e66272` → fixed in `aa1ebcdc0` (explicit diagnostic path precedence, surfacer selection-vs-execution
    wording, full variable-length token redaction, exact documented-example comparison).
  - 2 at `d3fdec0ab` → fixed in `ed28fb178` (overlapping redaction spans merged over the original path; removed
    handwritten provider-table mirror and kept derived cases).
  - Summary architecture findings (occurrence-rank key binding across deletions/insertions, FixProofStep
    historical/module-scope evidence, surfacer selection as plan rather than execution evidence, dependency scoped
    listing scope, BuildRowMembers module attribution, supervision signature normalization, scoped-listing
    replacement) were triaged and are recorded as assembly/owed-outside concerns; no open inline thread or
    review-gate body finding remains.
- **Sourcery** (optional; `quota_limited: true`): refused at 17:53 with "pull request is larger than the review
  limit of 150,000 diff characters"; optional and non-gating.
- **Sonar**: gate initially failed at `ca5e48298` with 34 open new-code issues (fixed in `3464d798e`); 1 remaining
  at `3464d798e` (fixed in `8062e0abe`); later 11 new at `7522eb321` (fixed in `3b0bf115f`); 6 at `3b0bf115f`
  (fixed in `8f0dd013c`); final read at `ed28fb178`: 0 open new issues, gate OK. No operator dismissal needed.
- **CI**: green on final head `ed28fb178` (Maven build 25/27, integration tests, SonarCloud); merge-group run
  `50199574775` completed `success`.
- **Mailbox**: all three reads returned `mailbox_state: no_mailbox`, `delivery_state: never_delivered`, count 0
  (never an empty mailbox). No delivered items to dispose.
- **Operator questions**: none asked.

## 5. Reviewers

| Reviewer | Required? | Result | Head(s) reviewed | History |
|---|---|---|---|---|
| `coderabbit` | required (`quota_limited: true`, `review_complete_after_handling: true`) | reviewed; all findings handled | `493b92cd6`, `7522eb321`, `5f2e66272`, `d3fdec0ab` (final review on `d3fdec0ab`; fixes on `ed28fb178`) | Quota-limited refusal at 17:53, 18:23:39 and 20:10:41; waited the 90-minute policy windows with `ci pr wait-for-comments`, re-triggered after each window; CodeRabbit then reviewed every developed head; all 34 threads replied/resolved; `review-gate` at `ed28fb178`: `merge_allowed: true`, `reason: all_handled`, unresolved threads 0, review-body findings 0/0 |
| `sourcery` | optional | refused | — | "pull request is larger than the review limit of 150,000 diff characters"; non-gating |

Standing review authorization was not relied on in place of handling findings: every CodeRabbit finding was fixed or
answered with a stated reason and its thread resolved; the final `review-gate` on `ed28fb178` is `all_handled`.
`sonar-gate` at `ed28fb178`: `merge_allowed: true`, `reason: no_open_issues`, open count 0.

## 6. Operator questions

None asked. Reviewer quota waits followed the policy (§6 step 7): refusals recorded in progress, 90-minute wait via
`ci pr wait-for-comments`, no `sleep`, re-trigger only after the window; no quota question was put to the operator.

## 7. Rule check

- `guard: none on this harness (unenforced)`; no guard log lines apply (guard state reported as prose, not a
  facts-fence line).
- `executor-skew`: `match` (executor 0.1.2266, lane 0.1.2266). `spec_source: ledger_worktree`; no `spec_differ`
  marker was reported. The spec was read from the ledger worktree (read-only).
- No stale or main-checkout source edits; all implementation, commits and pushes happened in the plan worktree.
- No forced pushes, no `git branch -D`, no direct `gh`/`glab`/build-tool calls, all CI/build actions through the
  resolved `ci`/`maven` entrypoints; temporary files under `.plan/temp/`; landing message written once.
- No rule violations recorded; one concurrent reply attempt produced pending review records, which were published
  with `submit-review` and then cleaned up; all diagnostics recorded above.

## 8. Build server

- Setup preflight: `build_server: down` (reason `unreachable`).
- Every build in the run resolved `in_process_fallback` (requested `auto`, resolved `in_process`, reason
  `unreachable`); no `daemon_longpoll` builds. Degraded fallbacks were logged with reason `unreachable` during
  daemon-down streaks (e.g. 20:16Z, 21:09Z, 22:12Z, 22:29Z, 23:29Z, 00:58Z); no launch-fault retries; no `killed`
  jobs. No `runtime_stamp_reason` was reported.
- Final and merge-head build evidence logs are listed under Deliverables §1 above.

## 9. Residue

None. Worktree removed cleanly, local and remote branch refs pruned, main checkout switched and pulled to
`9199b4ea7e1a69280eb965c8b622c3382e79a048`; base-evidence detached tree removed. Optional Sourcery refusal is
recorded; all remaining work is the already-listed owed outside (`plan-marshall-mcp`, `pm-mcp-clients`,
`PLAN-AR-07`) and does not block this plan.
