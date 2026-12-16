envelope_version=1
sender_type=plan
sender_id=rb-cl-51-findings-seam-and-security-members
epic=pm-mcp-core-closure
kind=landing
created=2026-12-16T00:04:05Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-51-findings-seam-and-security-members
epic=pm-mcp-core-closure
pr=#981
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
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

guard: none on this harness (unenforced)
Standing rules: s2 (2026-12-11), R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20

## 1. Deliverables

All 5 deliverables are `met` (`deliverables_done=5`). PR #981's **Test evidence** section records the `order` and evidence for each deliverable so it survives squash merge (`merge_commit_sha=fea164a12f81a9635527eb2369185fa56d1f88be`, Merge group run 49677999773 success; head before merge 6b54d9c47):

- **D1 (Finding record security and triage members; `evidence.class` decision):** `met` — `Finding` carries `submittedSeverity`, `security` (`Security`/`Ingress` with wire-named enums), `reading` (`Reading`), `ruleId`, `domain` in schema order; schema and Store Schemas 03 gain `rule_id`/`domain`; `FindingSchemaParityTest.componentsInSchemaOrder` re-enabled and green; ADR `core-findings/003` records `evidence.class` stays `none`; `PM-WATCH-STORE-4` rewritten to remainder. `order: test-first`; failing run at base `820d9a5c` (`maven-2026-12-15-154520.log`, missing `Reading`/`Security`); passing at `5e3f65a8f` and final head. Commit `5e3f65a8f` (+ review/Sonar follow-ups).
- **D2 (strict codec and versioned ledger):** `met` — `FindingCodec` (`core.findings`, JSON only, strict closed member list/required members/schema defaults/offset instants normalized/date-time shape checked on read and output, no production schema validator), `FindingNestedCodec`, `FindingLedger` (`core.store`, plan/workspace `findings.jsonl`, append through caller's `ScopeTransaction` with live-plan check and new `updated_at`, current last readable line, history); `FindingGenerator` in `pm-core:tests`; schema pinned in test scope; ADR `core-store/119` (renumbered from 116 at merge because main holds ADR 116). Minor residual: schema date-time patterns cannot reject calendar-invalid values; codec is stricter than schema, safe at runtime. `order: test-first`; failing run at `820d9a5c` (`maven-2026-12-15-155444.log`, `FindingLedgerTest` missing class; `FindingCodecTest` copied before compile abort); passing at `d44be74ee`. Commit `d44be74ee` (+ fixes).
- **D3 (located finding grounding at filing):** `met` at port level; working-tree-deleted control is mocked-port by form and the adapter over `GitOperations.readFile` with `commonDir` plus filing wiring remain owed to `plan-marshall-mcp`. `CommitFileReader` port and `FindingGrounding` LF-line check (`self_review`, `security_audit`, `code_review`, `qgate`; `file_path`/`line` and `security.ingress`; unlocated unchecked; refusal `invalid_link_args` naming finding/cause); `PM-WATCH-STORE-57` rewritten to adapter remainder. `order: test-first`; failing run at `820d9a5c` (`maven-2026-12-15-155807.log`); passing at `da2092782`. Commit `da2092782`.
- **D4 (disposition write seam and statements):** `met` — `DispositionSeam` with five ports (`JobRecordLookup`, `FindingLookup`, `RuleExceptionLookup`, `GeneratedCodeLookup`, `StandingDecisionLookup`), contradiction refusal, closed suppression reasons, `claim_refuted` job/file/URL derivation, `duplicate` place/rule and no duplicate-of-duplicate, `rule_exception`/`generated_code`/`tool_limitation`, `ACCEPT` scope/standing decision, `FIX` reply gate; security findings accept `FIX` only; `claim_refuted` record accepts `rejected` or `suppressed`; ADR `core-findings/004`; `PM-WATCH-PHASE-33` deleted with inbound link removed; `PM-WATCH-STORE-31` rewritten to remainder; `core-findings`, Traceability and both package files updated. N7: job executed-at/raised-head ordering is delegated to the owed job-record adapter by contract (`JobRecordLookup`). `order: test-first`; failing run at `820d9a5c` (`maven-2026-12-15-160331.log`); passing at `8c8f3318e`. Commit `8c8f3318e`.
- **D5 (review-bot rate-window claims and statements):** `met` on enumerated tests; open minor residuals: `handoverId` uses epoch milliseconds, wait-past-ETA record and trigger posting are owed to `plan-marshall-mcp`; by-form: `eta_unparsed` marker returned by `recordRefusal` but not persisted; slice end uses persisted `reset_at` so retry payload is identical under the same id. `ReviewBotWindows` pure decisions (ETA precedence, interval/floor fallback from `CompiledDefaults.REVIEW_RATE_WINDOW_FLOOR_SECONDS`, `eta_unparsed`, closed-window refusal, processed-refusal replay never restarting, attempt ceiling/`unproven`, `auto_on_push`, remainder from `reset_at`, wait slice), `ReviewBotWindowCodec` strict codec (rejects duplicate parsed attempt keys), `ReviewBotWindowStore` (`state/review-bot-windows.json` under `locks/review-bot.lock`, `wait_started_at` and `processed_refusals`, at-least-once hand-over with stable id, idempotent adapter contract), `ReviewBotWaitSlices` port in `core.spi`; `CompiledDefaultsOwnerPinTest` pins floor read; ADR `core-store/118` (renumbered from 117 at merge); four floor statements corrected; `PM-WATCH-PHASE-27` rewritten to remainder; Store Schemas 13 and core-store doc updated. `order: test-first`; failing run at `820d9a5c` (`maven-2026-12-15-161503.log`); passing at `8420ed130`. Commit `8420ed130`.

### Build gates and CI

- Final local pre-commit gate at head `6b54d9c47`: `verify -Ppre-commit -pl pm-core -am` green, 8551 tests (`maven-2026-12-15-234002.log`); earlier local coverage `verify -Pcoverage -pl pm-core -am` green (8424 tests, `maven-2026-12-15-220113.log`) and integration `verify -Pintegration-tests -pl pm-core -am` green (21 tests, `maven-2026-12-15-220258.log`) at `860443572`; pushed-head module-tests (`maven-2026-12-15-220456.log`, 8424 tests) and test-compile (`maven-2026-12-15-220659.log`) green at `860443572`.
- CI on final head `6b54d9c47`: all checks `SUCCESS` (`build/build(25)`, `build/build(27)`, `build/quarkus-alignment`, `integration-tests/test`, `SonarCloud Code Analysis`, `dependency-review`); merge-group run `49677999773` completed `success` and merged PR #981.
- Full-reactor `verify -Ppre-commit` on the initial tree failed only in the untouched `pm-provider-git` module's 8 environment-dependent Tink/GPG-SSH tests (`UnsupportedSigningFormatException: No signer for ssh signatures`, `gpg.format=ssh`; `default/maven-2026-12-15-161848.log`); full-reactor `package` showed the same 8 (`default/maven-2026-12-15-201958.log`). The plan's module (`pm-core`) gates are green and CI's full build is green.

### Owed outside (`plan-marshall-mcp`) and loose ends

- Commit-file adapter for `CommitFileReader` over `GitOperations.readFile` with `commonDir`, and filing-path wiring of `FindingGrounding` and `DispositionSeam`.
- Adapters for `DispositionSeam`'s five ports (job records including executed-at/raised-head ordering, findings ledger, delivered-skills rule exception, git attributes, standing decisions).
- Posting of a review trigger against the window claim, record of a wait past the ETA with its reason, idempotent adapter of `ReviewBotWaitSlices` (per stable handover id) wired onto `PLAN-CL-23` deliverable 5's wait-slice writer seam, `refused_awaitable` routing remainder of `PM-WATCH-PHASE-27`.
- Not built here: re-review completion allowance `600`/re-review timeout; `PLAN-CL-58` severity cap; `PLAN-CL-41` remediation units; `PLAN-PV-06` code scanning provider.
- Accepted minor residuals: schema date-time patterns cannot reject calendar-invalid values (codec stricter); `handoverId` epoch-millisecond precision; `DispositionSeam` delegated job-order predicate to owed adapter; by-form tests (mocked working-tree control, outcome-level disposition control, returned-not-persisted `eta_unparsed` marker).
- Files touched beyond the declared Expected Surface as required by deliverables: `ConfigFileKindPinTest` digest pin, `CompiledDefaultsOwnerPinTest`, `FindingBuilderContractTest`, `FindingNestedCodec` (Sonar split), ADR `core-findings/003`, ADR `core-store/116`/`117` renumbered `119`/`118`, and read-only-surface spec files `04-finalize-step-bands.adoc` and `13-leases-integrity-testing.adoc`.

## 2. Personas and skills

- **Implementation (D1–D5):** `plan-marshall:persona-implementer`; declared domain skills loaded per deliverable in `progress.md`: `pm-dev-java:java-core`, `pm-dev-java:java-lombok`, `pm-dev-java:java-null-safety`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`, `pm-dev-java-cui:cui-logging` (D2), `pm-dev-java:javadoc` and `pm-documents:ref-asciidoc` (D4/D5). Skills added for surface drift: none.
- **Self-review rounds and PR comment triage:** `plan-marshall:persona-code-reviewer`.

## 3. Hypotheses

- **D1:** Confirmed — `rule_id`/`domain` are the record's triage grouping key and were absent from `Finding` and the schema; added to both plus Store Schemas 03. `evidence.class` stays the one-valued `none` (ADR 003).
- **D4:** Confirmed — "the finding's own detail classification" is the recorded combination of `disposition`, `suppress_reason`, `evidence` and `scope_class` (the record has no `detail` member); implemented in `DispositionSeam`.
- **D3:** Port-level confirmed, adapter owed — `GitOperations.readFile` is addressed through `commonDir` from `open` as `PLAN-PV-01` deliverable 3 documents on a project repository; no linked-worktree test was added here and the adapter remains owed to `plan-marshall-mcp`; the seam is tested over `CommitFileReader` with EasyMock only.
- **D5:** Confirmed — the other machine lease stores (`ModelSlotStore`) carry no schema file, so no `review-bot-windows.schema.json` was added; the strict codec is the store's shape.

## 4. Findings

- **Self-review Round 1:** F1–F11 (F1 wait-slice state in memory; F2 `claim_refuted` arbitrary ref; F3 timing vs `created_at`; F4 `ACCEPT` standing decision missing; F5 codec/schema pin mismatches; F6 false `600` claim; F7 `generated_code` null `raised_at_head`; F8 stale docs/PM-WATCH-PHASE-33 link; F9 test scope; F10 progress evidence claim; F11 by-form tests) — fixed in `726c430f9`; by-form controls recorded here/PR.
- **Self-review Round 2:** N1–N8 and F1/F5/F11 residuals — fixed in `066cdc6dd`, `5f16ca4ed`, `f656e716a`, `da707d9e4`; wait hand-over now at-least-once with stable `handoverId`, adapter idempotent per id; schema bounds/date-time tightened.
- **Self-review Round 3:** R3-1 (hand-before-write duplicate wait-slice hazard) resolved in `5f16ca4ed` via idempotency key/at-least-once contract; R3-2 date-time residual accepted (codec stricter than schema); N6 current-head gates recorded. Operator selected "Continue one more round" at the 3-round limit.
- **Self-review Round 4:** CLEAR for PR/landing gate (no blocker/major); minor R4-1 duplicate word and R4-2 stale "once" wording fixed in `0d65c432f`; accepted minor R4-3/R4-4 residual; no assertion removed/weakened.
- **CodeRabbit PR review round 1 (6 inline threads on `0d65c432f`):** all addressed in `ae364a9dc` and replied/resolved — security findings `FIX` only; `claim_refuted` record representable as rejected or suppressed; codec input/output timestamp shape/range enforced; `FindingLedger` uses `ScopeTransaction` and refuses archived plan without recreating directory; ledger sidecar covered; `processed_refusals` retained so earlier refusal replay never restarts window.
- **CodeRabbit PR review round 2 (13 inline threads on `959287b0b`):** 12 fixed in `5dfe97b31` and replied/resolved (doc wording; seven nullable readers return `Optional`; duplicate parsed attempt keys refused; sub-millisecond `remainingSeconds` rounding; stable hand-off payload via persisted `reset_at`; schema `transmit_outcome` omission condition; `@Nullable` annotations; generated reply text; generated timestamp/identifier fixtures in three test classes; assertion-message length); 1 kept by stated reason — deriving `MEMBERS`/`REQUIRED` from the schema conflicts with PLAN-CL-51's settled contract (hand-enforced strict codec, schema never consulted at run time, no plugin/dependency, test-scope pin), replied and resolved.
- **SonarCloud:** 37 open new-code issues at `ae364a9dc` fixed in `860443572` (codec split to `FindingNestedCodec`, regex simplification, Optional/switch/exception/format/test fixes); 1 remaining complexity issue `java:S3776` at `5dfe97b31` fixed in `6b54d9c47`; final read at `6b54d9c47` = 0 confirmed, 0 hotspots, quality gate `ok`.
- **CI/merge:** transient `quarkus-alignment` Maven Central HTTP 429 rerun success; early merge-group failure caused by a nondeterministic offset-instant test in `FindingCodecTest` fixed in `2fe00905a`; repeated `origin/main` merges resolved `ConfigFileKindPinTest` digest conflicts and ADR number collisions (our `core-store/116` → `119`, `117` → `118`, main keeps `116`/`117`); final merge-group run `49677999773` success.
- **`review-gate` at final head `6b54d9c47`:** `merge_allowed=true` (`reason=all_handled`, `unresolved_review_threads=0`, `review_body_findings_total=0`, `review_body_findings_handled=0`).

## 5. Reviewers

- **`coderabbit` (required, `quota_limited=true`, `review_complete_after_handling=true`):** triggered `2026-12-15T20:26Z` on `0d65c432f` (comment 7748713492); reviewed there (6 inline threads, handled in `ae364a9dc`) and later on `959287b0b` (13 inline threads, handled in `5dfe97b31`); all 19 threads replied and resolved; `review-gate` `all_handled` at final head `6b54d9c47`; no standing review authorization needed.
- **`sourcery` (optional, `quota_limited=true`, `review_complete_after_handling=false`):** triggered `2026-12-15T20:26Z` on `0d65c432f` (comment 7748717457); skipped by provider; optional.

## 6. Operator questions

- At the 3-round self-review limit the operator was asked; operator selected **"Continue one more round"** (round 4, CLEAR). No other operator question was required; `inbox read` at setup, before self-review and before merge all answered `mailbox_state=no_mailbox`, `delivery_state=never_delivered`, `count=0`.

## 7. Rule check

- `guard: none on this harness (unenforced)` — no guard log line exists because nothing was enforced.
- `spec_source=ledger_worktree`, `spec_differ=true` (`.plan/local/worktrees/_orchestrator/.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-51-findings-seam-and-security-members.md` read-only).
- `executor-skew: match` at session start (`executor=0.1.2266`, `lane=0.1.2266`); landing-time `resolve` reports `executor_version=0.1.2268`.
- All edits/commits/pushes targeted `.plan/local/worktrees/cl-51-findings-seam-and-security-members`; main checkout stayed clean until the post-merge fast-forward. `.plan/temp/` holds temp artifacts only; no `.plan/orchestrator` edits were made except those brought by base-branch merges.
- Rule deviations to report honestly: two shell `ls` calls earlier in the run (worktree root and config package) and, during PR triage, shell `sed -n`/`git grep` line inspection and a few redirections/`rm` of temp files under `.plan/`; no guard refusal occurred and no repository source was altered by those commands.
- Minor self-corrected command rejections (no source effect): `ci pr edit` initially called without `--for edit` prepared body; one `thread-reply` without a fresh prepared body; a mistyped executor path; two stray temp paths were removed after writing.

## 8. Build server

- Setup preflight: `down` (`unreachable`); all Maven builds resolved `in_process_fallback`, mechanism recorded on each build; no launch-fault retries, fallbacks: `none` beyond the degraded daemon state.
- `runtime_stamp_reason` absent; landing-time `resolve`: `harness=opencode`, `model=deepseek-v4.1-flash/high`, `effort=high`, `plugin_version=unknown`, `executor_version=0.1.2268`.

## 9. Residue

- None owed (`cleanup_owed=false`): worktree `.plan/local/worktrees/cl-51-findings-seam-and-security-members` removed clean; feature branch `feature/cl-51-findings-seam-and-security-members` pruned locally and remotely; main checkout fast-forwarded from `b7f0507a4` to `fea164a12f81a9635527eb2369185fa56d1f88be`. All three `inbox read` checks reported `no_mailbox`/`never_delivered` (0 items). Loose ends/owed adapters are listed in §1.
