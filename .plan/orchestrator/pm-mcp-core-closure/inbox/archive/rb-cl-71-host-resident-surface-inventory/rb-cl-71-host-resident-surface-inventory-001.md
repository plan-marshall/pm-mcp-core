envelope_version=1
sender_type=plan
sender_id=rb-cl-71-host-resident-surface-inventory
epic=pm-mcp-core-closure
kind=landing
created=2026-12-15T00:13:53Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-71-host-resident-surface-inventory
epic=pm-mcp-core-closure
pr=#928
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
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

# PLAN-CL-71 — the host-resident surface inventory and the `tools.idioms` span

Standing rules: s2, R01–R24 (plan rules R02, R05, R06, R07, R08, R10, R11, R13, R18, R19, R20).
PR #928 merged into main as `62aaa8838493e0d98b2f14510ac6d89e858436b3` (merge-group run 49425107473 success).
The per-Done-when evidence also lives in the PR body's **Test evidence** section, which survives a squash merge.

## 1. Deliverables

All four deliverables are met as written. Commit chain: `9e89a6241` (D1), `ef453ea0d` (D2), `6a1a0f4b4` (D3),
`ac5d3aafd` (D4), fix commits `476b0bb3b` (self-review R1), `7448b2ef4` (self-review R2), `dd8071527` (Sonar),
`da11470dc` (PR review R1), `323a361c3` (PR review R2); six `origin/main` merge commits `54940b74f`, `1c19fceca`,
`f6db48646`, `134a10855`, `72bdc3f86`, `54e96068e`.

- **D1 — the calculator.** Met. `ResidentSurfaceTest.measuresTheResidentSubset` (per-shipped-profile per-component bytes,
  total and population) and `residentAndOnDemandDiffer` — order `test-first`; failing run base `820d9a5c`, log
  `maven-2026-12-14-133810.log` (`Package ResidentSurface ist nicht vorhanden`); commit `9e89a6241` (later extended in
  `476b0bb3b`, `da11470dc`).
- **D2 — derived bounds and derivation.** Met, including the body clause that both the length and the shape bound come
  from the measured distribution. `SurfaceBoundTest.checksAgainstTheDerivedBound`, `refusesABoundWithoutItsDerivation`
  — order `test-first`; failing run base `820d9a5c`, log `maven-2026-12-14-135155.log` (`Package SurfaceBound ist nicht
  vorhanden`); commit `ef453ea0d`.
- **D3 — named runtimes and models.** Met. `DescriptionShapeRuleTest` — order `test-first`; failing run base `820d9a5c`,
  log `maven-2026-12-14-133853.log` (`Symbol: Variable DescriptionShapeRule`); commit `6a1a0f4b4`. Owed items listed in
  the PR body (`Owed outside`).
- **D4 — the `tools.idioms` span and the package's closing.** Met. Renderer tests
  (`HarnessProfileRendererTest.rendersEachIdiomDisposition`, `rendersTheCanonicalTextForAnUndeclaredIdiom`) — order
  `test-first`; failing run at worktree head `59c1b2d9a` before the renderer change, log
  `maven-2026-12-14-125815.log` (4 idiom tests fail with `RenderRefusal`, the span was an unknown token); refuse tests
  `HarnessProfileRendererRefusalTest.refusesAMalformedIdiomMarker`, `refusesARewriteWithoutAReplacement` (order
  `test-first`, same log); the matched control `leavesATemplateWithoutAnIdiomSpanUnchanged` and the schema/validator
  stability (`none`; the validator's idiom rule is the named exception, `da11470dc`); package file deleted, index row
  `done` without a link, tails in `doc/plans/owed-outside.adoc`; commit `ac5d3aafd`.

Per-head test runs: `verify -Ppre-commit`, `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green
at every pushed head after the first fix (7856/7856/21 at `7448b2ef4`, 7890/7890/21 at `54940b74f`, 7993/7993/21 at
`da11470dc`, 8064/8064/21 at `323a361c3`, 8120/8120/21 at `54e96068e`); the final head's CI is green and Sonar reports
0 open new-code issues with the quality gate OK.

## 2. Personas and skills

- Personas: `persona-implementer` for all four deliverables (engineering), `persona-code-reviewer` for the three
  self-review rounds and the PR-comment triage.
- Domain skills loaded and applied: `pm-dev-java:java-core`, `java-null-safety`, `java-lombok`, `javadoc`,
  `junit-core`, `pm-dev-java-cui:cui-testing`, `pm-documents:ref-asciidoc`.
- Per deliverable: D1 and D2 named java-core, java-null-safety, java-lombok, javadoc, junit-core, cui-testing; D3 named
  java-core, java-null-safety, junit-core, cui-testing, pm-documents:ref-asciidoc; D4 named those six plus
  pm-documents:ref-asciidoc.
- Skills added for surface drift: none — the change touched only `pm-core` `core.profile`, its developer guide, ADRs,
  the specification/watch/Traceability and the work-package index.

## 3. Hypotheses and claim labels

- All five `OBSERVED` claim labels were corroborated at `59c1b2d9a` (`ResidentSurface` absent; `HarnessProfileRenderer`
  `e2d1bcae1` with the technique markers and closed refusal set; schema `skill_loading` and `tools.idioms`;
  `ProfileValidator` `tools` and `skillLoading`; PM-WATCH-CLIENT-3 at `harness-profiles.adoc:457-472`).
- `HYPOTHESIS` PM-WATCH-CLIENT-6/-EXT-23 hold no guard this repository can measure beyond the head: **confirmed** —
  the matched render test is `HarnessProfileRendererTest` (`pm-core/.../HarnessProfileRendererTest.java`); the
  enumeration over the whole ported population is owed to `plan-marshall-mcp` (`doc/plans/owed-outside.adoc`).
- Verify-first note (D4(a)): the head held the technique markers, the closed refusal set, the optional `tools.idioms`
  validation (with the rule corrected: only `disposition` required) and ADR 024; only the idiom span was built.

## 4. Findings

- **Self-review round 1** (sub-agent, read-only): M1 minimum documented as a quarter of the median but computed as
  median/16 and unrecorded — fixed `476b0bb3b`; M2 the shape bound was hard-coded though the spec/ADR say derived —
  fixed (`SurfaceDistribution` carries `maximumLines`/`controlCharacters`); M3 ADR 026 asserted a name grammar the
  validator does not enforce — fixed (non-blank key, no grammar); m1/m2/m4/i1/i4/i5 fixed; m3/m5/m6/m7/i2/i3 accepted
  with reasons (unreachable exception; specification requirement wording; catalogue entries measured by
  `worker-surface-tools`; rebase forbidden; clamp; mirror mitigated by independent cases).
- **Self-review round 2**: N1 a trailing line terminator evaded the one-line bound — fixed `7448b2ef4`; N2 input lists
  completed; I1/I2/I3/I5 fixed; I4 accepted.
- **Self-review round 3**: nothing open — `self-review: clear`.
- **Sonar**: first PR analysis reported 5 issues on the new code (`java:S127`, `java:S3776`, `java:S1481`, twice
  `java:S5778`); all fixed in `dd8071527`; every later read is 0 confirmed, 0 hotspots.
- **PR reviews** (CodeRabbit): first review on `4016ea4ee` raised 11 minor findings in 10 threads — all fixed in
  `da11470dc`, each answered with the commit and resolved; second review on `72bdc3f86` raised 4 minor findings in 4
  threads (`IdiomDisposition` shared vocabulary, both forms of unclosed idiom marker, parameterized malformed-marker
  and disposition-only tests) — all fixed in `323a361c3`, answered and resolved. Final `review-gate`: 0 unresolved
  threads, 0 body findings.
- **Validator rule named** (D4): `ProfileValidator` now requires only `disposition` for a `tools.idioms` member and
  keeps `replacement` optional, matching the schema; the schema file is unchanged.

## 5. Reviewers

- **coderabbit** (required, quota-limited, `review_complete_after_handling`): triggers at 13:54, 15:27 and 17:05 on
  14 December were refused on the account quota (its notice named 13, 11 and 52 minutes); after the mandated 90-minute
  windows and the operator's selection to wait, it reviewed `4016ea4ee` (20:31) and `72bdc3f86` (22:41), both with a
  qualifying `kind=reviewed` marker; it did not re-review the later heads (`323a361c3`, `54e96068e`) — no re-trigger is
  owed for a `review_complete_after_handling` reviewer with a qualifying review on record and every finding handled.
  Standing review authorization: reviewed head `72bdc3f86`, current merge head `54e96068e`; all 15 findings fixed in
  pushed commits and their threads resolved.
- **sourcery** (optional): triggered 13:54, refused on its monthly allowance (10,000 free lines), no gate; recorded.

## 6. Operator questions

1. Question tool (14 December, before the next CodeRabbit window): "CodeRabbit last refused on quota at
   2026-12-14T17:06:53Z. The runbook-lane quota policy says re-trigger no sooner than 90 minutes after a refusal (next
   allowed: 2026-12-14T18:36:53Z). A retry now would bend that rule; the reviewer still has to produce the review
   either way. Which do you want?" — options "Wait until 18:36:53Z (Recommended)" and "Retry CodeRabbit now"; the
   operator selected **"Wait until 18:36:53Z (Recommended)"**.
2. Free-text message from the operator: "retry coderabbi tnow" — answered by the question above, not acted on as
   permission.

## 7. Rule check

- **Shell file operations the run issued**: one `wc -l` on five files at the start (read-class; should have used the
  file tools), `cp` of test files into detached base trees and of the PR body into the prepared ci-body slot, `rm` of
  the deleted package file, of the copied base-tree tests and of the base-tree owner markers, `date -u` (clock read),
  and `git` commands (worktree remove, merge, push, ls-remote, log, rev-list, fetch). No `cat`, `ls`, `grep`, `find`,
  `head` or `sed` was used.
- **Guard**: this harness reported `guard: none`; nothing was enforced, so the rule check rests on the run's own
  accounting and no guard-log line exists to misread.
- **Sub-agents**: one `general` sub-agent served the three self-review rounds (read-only; no edits, no builds, no
  writes). No sub-agent was killed or re-dispatched; the session was re-used, not restarted.
- **Restarts / model switches**: none; the runtime stamp is a single model and effort (`deepseek-v4.1-flash/high`,
  effort `high`).
- **Spec read**: `spec_source=ledger_worktree`; `spec_differ=true` (the main checkout's copy differed and the ledger
  worktree copy was read; the difference was not reconciled because the lane never edits under
  `.plan/orchestrator/`).
- **Executor skew**: `match` — executor 0.1.2266 and lane 0.1.2266 at the start; the landing-time resolve reports
  `executor_version: 0.1.2268`.
- **Build server**: setup preflight `down` with reason `unreachable` (the project is enrolled); 55 builds ran in the
  run (targeted tests, gates, base-evidence runs), all resolved `mechanism: in_process_fallback`; no launch-fault
  retries, no `killed` jobs.
- **Commit-order**: spec carries no commit-order clause (`commit-order: none`); the deliverables were built test-first
  as the evidence shows.
- **`.plan/` writes**: only `.plan/temp/` (progress, PR-body draft, landing), the ci body slot paths the prepare verbs
  returned, the base trees' `.plan/local/base-evidence-owner` markers (deleted with the trees), and the inbox message.
  No spec or orchestrator file was edited.

## 8. Build server

- Setup preflight: `down`, reason `unreachable`, registered `true`.
- Builds: 55 in total; per `mechanism`: `in_process_fallback` 55, `daemon_longpoll` 0.
- Fallbacks: every build fell back in-process because the daemon was unreachable (the routing reported
  `reason: unreachable` on each); no build degraded for another reason and no build needed a launch-fault retry.
- Killed jobs: none.
- `runtime_stamp_reason`: not present.

## 9. Residue

- **Owed outside** (in `doc/plans/owed-outside.adoc`, recipients named): the served-set measurement and the published
  PM-MIG-5 baseline (`plan-marshall-mcp` `worker-surface-tools`, `plan-marshall`); the build-time `SurfaceBound.check`
  test over the served set (`worker-surface-tools`); the PM-TEST-6 measurement of PM-WATCH-CLIENT-1/-2
  (`pm-conformance`); the enumeration over the ported population for PM-WATCH-CLIENT-6/-EXT-23 (`worker-surface-tools`,
  `pm-conformance`); the idiom span's use in the canonical templates (`plan-marshall-mcp`).
- **Undeclared files touched** (R19 observations, not failures): `pm-core/src/test/resources/generated-builder-refusal-exceptions.txt`
  (the project's builder guard requires the `@Builder` records to be named there) and
  `doc/implementation-watch/domain-extensions.adoc` (PM-WATCH-EXT-23's state line, required by deliverable 4's
  closing).
- **CI environment notes**: `quarkus-alignment` failed twice on an external `HTTP 429` fetching the Quarkus BOM and
  `build (27)` failed once on a stochastic `pm-runtime` `GeneratedBuilderContractTest` (`PartAnswer`); reruns passed,
  and neither touches this plan's files.
- **Open items**: none owned by this plan. The `plans/README.adoc` row of `client-profile-rendering` is `done`; the
  package file is gone.
