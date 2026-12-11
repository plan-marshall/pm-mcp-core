envelope_version=1
sender_type=plan
sender_id=rb-v2-282-vector-check-text-tests-residual-and-187-201-points
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-09T01:44:04Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-282-vector-check-text-tests-residual-and-187-201-points
epic=pm-mcp-core-m2-m4-v2
pr=#813
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
```

# PLAN-V2-282 — the composed-vector check's text, its tests, the decided residual, and the wording of 187/201

Merged as #813 (merge commit `2a79f3b1`). Spec read from the shared ledger worktree (`spec_source: ledger_worktree`, no
`spec_differ`), implemented in `.plan/local/worktrees/v2-282-…`, merged through the merge queue, worktree and branch
removed, main at `2a79f3b1`.

## Deliverables

7. **The vector check's text says what the code does — met in substance; two Done-when clauses not met as written.**
   Element 0 (the enrolled executable, not checked) is stated where rule (d) is stated: `04-worker-launch.adoc`,
   `runtime-launch.adoc` (rule table + invariant), both `doc/Traceability.adoc` paragraphs and ADR `runtime-launch/010`.
   ADR 014 carries the empty-member correction as an amendment stamp (as 7(b) demands). The guide's residual example is
   the path pair. The adjacency lists are explicit in `01-profile-schema.adoc`, ADR 014 and `core-profile.adoc`, and the
   `ProfileValidator` Javadoc no longer claims only the composed list enters the vector. `{{tools}}` now reads "names no
   tool twice and no tool outside the set"; `01-profile-schema.adoc` links `PM-WATCH-DISP-85`.
   - Done-when "the grep finds none of them at `11ec6b72` and all three after": **not met as written** — the substantive
     three statements are there, but `runtime-launch.adoc` already carried "enrolled executable" at `11ec6b72` in
     unrelated sentences, so the literal grep cannot be clean before.
   - Done-when "ADR 014 no longer says an empty member was accepted before": **not met as written** — the sentence stays
     and is immediately qualified, exactly as 7(b) requires ("an amendment stamp, not a rewrite").
   - Commit `d784c97b`; order `none` (documentation, verified by reading).
8. **The tests reach the branches the text claims — met.** The known-value branch (`{{model}}-{{effort}}`), the check's
   own adjacent-slot refusal, the three-slot anchor, the anchor's fallback, the last-slot trailing literal, the grammar
   fallback and the presence binding (`fill` vs `keptIndices`, including a flag-looking value and a skipped flag-shaped
   element) each has a test; `ProfileValidatorTest` adds `resume.argv`, `zero_tool.args`, `version_probe`,
   `auth_probe.argv` and the known-then-unknown control. The wrong-accept split is pinned as the documented limit.
   - Orders: `knownModelInATwoSlotElement` mutation-after (red `-210611`); `touchingSlotsAreRefused` mutation-after (red
     `-210728`); `fillAndKeptIndicesAgree[6]` test-first (red `-205857`, green `-210238`);
     `skippedFlagShapedElementKeepsTheEarlierArgument` test-first (red `-232115`, green `-232410`); the three-slot,
     fallback and last-slot tests test-first/mutation-after (`-220614` red, `-220839`/`-222100` green);
     `anEarlierOccurrenceIsTriedWhenTheCandidateFailsItsGrammar` test-first (red `-232115`, green `-232410`); the
     `rule (b)` negative arm and the known-then-unknown control are `none` (they pin refusals that already hold).
   - Commits `42765d72`, `e2c2c72d`, `5c3f2686`, `90d3248d`.
9. **The residual, said truthfully and decided — met (operator FIX, 2026-11-28).** An unknown slot before a known value is
   anchored from the right end: occurrences tried right-to-left, the first whose remaining segments and slot grammars
   match kept, every resolved `(index, cursor)` state memoised; the last slot is bounded by its trailing literals; the
   profile validation refuses an unknown-literal-unknown item. ADR 014, the guide and `PM-WATCH-DISP-85` state both
   directions, the anchor's positional limit and the operator's answer. Tests: `sessionContainingTheSeparatorIsAnchored…`
   and `unknownSlotsSeparatedByALiteralAreRefused` test-first (red `-210956`/`-210936`, green `-211415`); commits
   `6b56078a` (tests) and `36ebc161` (fix + docs).
10. **The wording left by PLAN-V2-187 — met.** The two display names say the literal is the report contract; the
    `BuildOutputParser` Javadoc says the shared rule holds for the measured path, names Maven's cut arm and the cause of
    a negative count (a figure outside the `long` range, read as `-1`); TAP's overflow is qualified to a total present in
    the log; the `run` catch's sentence was re-read against `entryIds()`/`isResidue()` and kept. Commit `c481f6b8` and
    the review-round docs commit; order `none`.
11. **The two points of PLAN-V2-201 — met.** (a) A throwing `register()` after the spawn keeps the spacing turn of the
    live worker; nothing observes an unregistered generation's first call or end, so the next start's bound releases it.
    Test-first (red `-212111`, mutation-after red `-212310`, green `-212237`); commits `044bb129`/`62da6e3d`; new ADR
    `runtime-start/026`, ADR `runtime-worker/024` and `runtime-worker.adoc` amended. (b) Settled by the re-ground record
    and corroborated at HEAD: injected clock, `LONG_BOUND`, no elapsed-time comparison against the spacing bound.

## Personas and skills

- D7: documenter; `pm-documents:ref-asciidoc`, `pm-dev-java:javadoc`.
- D8: module-tester; `pm-dev-java:junit-core`, `pm-dev-java:java-core`, `pm-dev-java-cui:cui-testing`.
- D9: implementer; `pm-dev-java:java-core`, `pm-dev-java:javadoc`, `pm-dev-java-cui:cui-testing`.
- D10: documenter; `pm-dev-java:javadoc`, `pm-dev-java:java-core`.
- D11: implementer; `pm-dev-java:java-core`, `pm-dev-java:junit-core`, `pm-dev-java-cui:cui-testing`.
- The lane's self-review rounds used `plan-marshall:persona-code-reviewer`. Also loaded per the spec's First Instruction:
  `pm-dev-java:java-null-safety`.

## Hypotheses

- The element-0 loop starts at 1 — confirmed, `WorkerVectorCheck.java:182-193`.
- The parent check already refused an empty `{{tools}}` member — confirmed at `35fa6826` and stated in ADR 014.
- `carried()` ended an unknown slot at the earliest literal — confirmed (now replaced by the anchor + residual).
- The false-refusal/wrong-accept residual follows from the code — confirmed by the tests.

## Findings

- Self-review round 1: the anchor only handled a known slot that was the last segment (high) — fixed by the
  right-end occurrence search (`1f63e748`); ADR 024 made false — fixed (`4789d2c2`); the negative arm, the watch Guard's
  omissions, the count cause, the known-then-unknown control and the "cannot anchor unambiguously" wording — fixed.
- Self-review round 2: the anchor took only the last occurrence (structural fallback) — fixed with the occurrence list
  and a grammar-aware fallback (`411c2b6c`); the last slot with a trailing literal was read by `indexOf` — fixed
  (`411c2b6c`); the unobserved first-call claim — fixed (`7dd47e4d`).
- Self-review round 3: no blocking finding; the "one place the check searches" wording was narrowed (`47b27afb`).
- CodeRabbit (`a614bceb`, 6 inline + 1 body): emitted-flag tracking, grammar-aware fallback, shared `KNOWN_VALUE_SLOTS`,
  ADR wording ×2, TAP overflow, memoisation — all fixed in `b7aa285b`/`99a653cd`/`84c43f36`.
- CodeRabbit (`ac57e1d1`, 2 findings): memoisation of every resolved state (the combinatorial stall) and the later
  literal-or-value exception — fixed in `1fe4abf9`.
- `sonar`: 3 × S5778 in this plan's tests fixed by hoisting the `assertThrows` setup (`a614bceb`); S3776 in `matchFrom`
  fixed by the extraction (`84c43f36`); measured 0 at the merge head.

## Reviewers

- `coderabbit` (required, quota-limited, `review_complete_after_handling`): first review `a614bceb` (COMMENTED, coverage
  marker; 6 findings), second `ac57e1d1` (COMMENTED; 2 findings). Every thread replied with its commit and resolved; the
  done-exemption was taken — no re-trigger for `1fe4abf9`, whose changes were the fixes of `ac57e1d1`'s findings.
- `sourcery` (optional): refused on its monthly line quota (10,000 lines; resumes 2026-12-21). Optional, not gating.
- `review-gate`: `merge_allowed: true`, 0 unresolved threads, 0 body findings.

## Operator questions

- None asked. The only R07 decision the spec names (deliverable 9) was answered FIX on 2026-11-28 before the run and is
  recorded in the spec, ADR 014, the guide and the watch.
- Free-text operator messages: none in this run.

## Rule check

- `guard: none on this harness (opencode; unenforced)`. The run's own actions: builds only through
  `plan-marshall:build-maven:maven` (all in-process; the build server was `down` — `unreachable` — and every result
  reported `in_process_fallback`); git operations only; files created/edited with the Write/Edit tools; temporary files
  only under `.plan/temp/` and the prepared CI body slots. One rule deviation by the run: a single `tail` of a background
  command's output file early in setup (a shell read of a file), self-reported here.
- Executor skew: `skew` at start (executor 0.1.2247 < lane 0.1.2266); regenerated via `generate_executor preflight`
  (`executor_action: regenerated`), re-check `match`. `marshal_status: stale` (advisory; the operator should run
  `/marshall-steward`).
- Spec read: `spec_source: ledger_worktree`, no `spec_differ`.
- Build gate at `1fe4abf9`: `verify -Ppre-commit` (14541), `verify` (14541), `verify -Pcoverage` (14541),
  `verify -Pintegration-tests -pl pm-runtime -am` (44) — all green; CI green on every head; Sonar 0.
- The quality gate rewrites `pm-runtime/.../verify/StageRunner.java` and three `pm-workflow` files from `main`; they are
  not this plan's files and were reverted, not shipped. The plan's own rewrites (`WorkerVectorCheck` import/indent) are
  committed.

## Build server

- Setup preflight: `down` (unreachable). Every build: `in_process_fallback`, reason `unreachable`; no daemon build, no
  degraded fallback, no killed job, no retry.

## Residue

- The operator's question of deliverable 9 is answered and implemented; no open question.
- The model-slot leak of the `register()` failure path remains the older defect owned by PLAN-V2-208.
- A minor not fixed: `launchComposer.fill` and the check's presence rule are still two copies (the comparison test binds
  them); `LaunchComposer.java` is a surface delta the spec's Expected Surface did not list.
- Sourcery's monthly quota refused the optional review; it does not gate.
