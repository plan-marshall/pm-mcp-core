envelope_version=1
sender_type=plan
sender_id=rb-cl-36-decision-calibration-record
epic=pm-mcp-core-closure
kind=landing
created=2026-12-12T16:44:10Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-36-decision-calibration-record
epic=pm-mcp-core-closure
pr=#869
merge_state=open
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2268
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:blocked,merge:pending
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

## Standing rules

Read s2 (2026-12-11). Rules that apply: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20.

## Deliverables

All four deliverables are built and committed; every Done-when is met. The failing run of every `test-first` line is one
artifact: the detached worktree `cl-36-decision-calibration-record-base` at `d9f4aa11a6019322a8e86be116151e3aa5901ada`
with the committed test classes copied in, built by the build seam; `pm-core` test-compile fails there because neither the
record nor the codec exists. Output identifier: `.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-12-124614.log`
(lines 149–173 name each class). The order the test evidence survives a squash merge in: the PR body's **Test evidence**
section, https://github.com/plan-marshall/pm-mcp-core/pull/869.

- Re-read at the head of `main` — met; order `none`. Read at `cd9537259`: the schema, the qualification sources,
  `UnreadSchemaFilesTest`, `core-role.adoc`, `adr/core-role`, `store-schemas/16` and the plan file are unchanged since
  `d9f4aa11`; `DecisionPart.DecisionKind` (nine values) exists at the head since `62684419a` (#850) and is reused, so no
  second vocabulary is added.
- D1 — met; order `test-first`; `DecisionCalibrationRecordCodecTest`, `DecisionCalibrationRecordBuilderContractTest`;
  failing run `d9f4aa11`, log `maven-2026-12-12-124614.log`; commit `46c7ebf76`; passed at `46c7ebf76` (pm-core, 7,175).
- D2 — met; order `test-first`; `DeclarationDigestTest`; failing run `d9f4aa11`, same log; commit `cdee5ef78`; passed at
  `cdee5ef78` (7,180).
- D3 — met; order `test-first`; `DecisionCalibrationStoreTest`; failing run `d9f4aa11`, same log; commit `31b276d91`;
  passed at `31b276d91` (7,187).
- D4 — met; order `test-first`; `DecisionCalibrationRecordSchemaParityTest`; failing run `d9f4aa11`, same log; commit
  `e77ce7415`; passed at `e77ce7415` (7,192), `3232413f5` (7,196), `4c3aafff8` (7,196), `a46fb78f7` (7,196).
- No claim that outruns the evidence — met; order `none`; the developer guide and ADR 011 defer the run, the validity and
  the shipped set to `PLAN-CL-38`.
- Build — met; order `none`; `verify -Ppre-commit -pl pm-core -am` green (7,196 tests,
  `.plan/local/plans/NO_PLAN/build-results/pm-core/maven-2026-12-12-135007.log`),
  `verify -Pcoverage -pl pm-core -am` green (7,192 tests, `maven-2026-12-12-124141.log`),
  `verify -Pintegration-tests -pl pm-core -am` green (21 tests, `maven-2026-12-12-124339.log`). The pre-commit formatter's
  rewrite of a file that is not this plan's is its own commit `f443605f7`.
- Sonar — met; order `none`; the pull-request read at `a46fb78f7` is `0` confirmed, the quality gate passed
  (90.9 % coverage on new code, 0 hotspots).

Per-head test runs on pushed heads (all `test -pl pm-core -am` green): `46c7ebf76` 7,175; `cdee5ef78` 7,180;
`31b276d91` 7,187; `e77ce7415` 7,192; `3232413f5` 7,196; `4c3aafff8` 7,196; `a46fb78f7` 7,196.

## Personas and skills

Persona `persona-implementer` for all production and test work; `persona-module-tester` as the standard for the unit and
module tests; `persona-code-reviewer` for both self-review rounds. Domain skills read as standards (R20): `java-core`
(+ `standards/java-core-patterns.md`), `java-lombok` (+ `standards/lombok-core-annotations.md`), `java-null-safety`,
`javadoc`, `junit-core`, `cui-testing`. Skills added for surface drift: none.

## Hypotheses

- H1 (the two sibling stores give the atomic-write pattern unchanged) — confirmed: `JudgeCheckStore.java:69-81` and
  `QualificationRecordStore.java:76-88` both write via `Files.createDirectories` + `lockManager.openTransaction` +
  `AtomicStoreFile.write`; `DecisionCalibrationStore` copies it.
- H2 (the qualification digests are available to the digest function as values) — confirmed:
  `DecisionCalibrationRecord.RoleConfig` carries `qualificationDigest` as a `String`; `DeclarationDigest` resolves no role.

## Findings

Self-review round 1 (sub-agent, read-only; `persona-code-reviewer` lenses) — 10 findings, all fixed in `3232413f5`:
F1 ADR 018 still said "no codec" (fixed: amendment + table row); F2 the store Javadoc named `QualificationRecordStore`
instead of `QualificationRecords#firstOf`; F3 the role/form digest sensitivities were confounded (fixed with isolated
inputs); F4 the generator could draw a zero token total; F5 the "torn write" was only a failed write (fixed with a real
staged residue); F6 the digest could only be computed from a full record (a blocker for `PLAN-CL-37`; fixed with
`of(decisionKind, roles, score)`); F7 the parity test did not tie the digest grammar; F8 the store-test Javadoc
overclaimed; F9 the ADR 010 slug differed from the declared surface (renamed); F10 the digest grammar was duplicated.
Round 2 — `OPEN: none`; its N1 (docs lag) fixed in `4c3aafff8`.

CI: run `48978772845` failed once on `build / quarkus-alignment` with `HTTP 429` from Maven Central for
`quarkus-bom-3.40.1.pom` (environmental, not the change); re-run once, then green.

Sonar: 24 new-code issues on `4c3aafff8` (S5778 in tests, S6213 `record` used as an identifier, S1192 a duplicated
literal), all fixed in `a46fb78f7`; the read at `a46fb78f7` is `0`.

Review comments: none on the code; two quota notices each from coderabbit and sourcery (below).

## Reviewers

- `coderabbit` (required; `quota_limited: true`, `review_complete_after_handling: true`) — **no review on record**, so
  neither the done exemption nor the standing authorization applies. Triggered `@coderabbitai review` at 13:17Z on
  `a46fb78f7`: refused (rate limit). Waited 90 min, then posted the escalated `@coderabbitai full review` at 14:52Z:
  refused again (notice 14:56:55Z). Waited 90 min, re-posted the trigger at 16:28Z: refused again (notice 16:30:27Z).
  Next trigger not before 18:00:27Z (90 min after the refusal, even though the notices name 7–28 minutes). Repetition 2
  of the policy's up-to-10 loop.
- `sourcery` (optional) — triggered at 13:17Z: refused (quota, 10,000 reviewed lines used, resumes 2026-12-21); optional,
  not gating.
- Review surfaces on `a46fb78f7`: 0 review threads, 0 formal reviews, 6–9 issue comments (the triggers and the quota
  notices only). `review-gate` therefore has no finding to dispose of; it would answer `required_review_missing` for
  `coderabbit` until a review exists.

## Operator questions

none asked. The quota policy forbids asking about a quota before its steps 1–3 are spent, and they are not.

## Rule check

- `guard: none on this harness (unenforced)` — the rule check is the run's own count, not a guard-log count.
- Shell file operations the run issued: about 16 read-class `grep` calls (locating code, ADR numbers, the `firstOf`
  signature, the staged-temp marker and the invented `record` identifiers) — a break of the "files are read with the file
  tools, never shell grep" rule, recorded here. No write was made by any of them.
- The base-evidence tree's copy and deletion used `cp` and `rm`: the recipe mandates copying the committed test classes in
  and deleting them again, and the file tools cannot delete. Both ran inside the detached worktree; `status --porcelain`
  was clean before `git worktree remove`.
- One review-only sub-agent, dispatched twice (round 1 and round 2), read-only; no restart, no killed sub-agent.
- Spec read: `spec_source: ledger_worktree`; `spec_differ` was not reported. `executor-skew`: `match` (executor
  0.1.2266, lane 0.1.2266); `resolve` at landing time reports `executor_version: 0.1.2268`.

## Build server

Setup preflight `down` (`unreachable`). Every build — 22 in total — resolved `in_process_fallback` with reason
`unreachable`; 0 `daemon_longpoll`. No degraded retry and no launch fault. No `killed` job. `runtime_stamp_reason` was
not reported.

## Residue

The PR is green and Sonar-clean on `a46fb78f7`; the only unmet merge-gate condition is a review from the required
`coderabbit`, which is rate-limited with no qualifying review on record. Next trigger not before 18:00:27Z; the run
stopped there, as the quota policy allows. Nothing else is open.
