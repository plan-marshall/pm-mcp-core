envelope_version=1
sender_type=plan
sender_id=rb-cl-36-decision-calibration-record
epic=pm-mcp-core-closure
kind=landing
created=2026-12-12T16:44:10Z
revision=1
amended=2026-12-13T00:15:04Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-36-decision-calibration-record
epic=pm-mcp-core-closure
pr=#869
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

## Standing rules

Read s2 (2026-12-11). Rules that apply: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R19, R20.

## Deliverables

All four deliverables are built and committed; every Done-when is met. The failing run of every `test-first` line is one
artifact: the detached worktree `cl-36-decision-calibration-record-base` at `d9f4aa11a6019322a8e86be116151e3aa5901ada`
with the committed test classes copied in, built by the build seam; `pm-core` test-compile fails there because neither the
record nor the codec exists. Output identifier:
`.plan/local/plans/NO_PLAN/build-results/default/maven-2026-12-12-124614.log` (lines 149–173 name each class). The order
the evidence survives a squash merge in: the PR body's **Test evidence** section on #869.

- Re-read at the head of `main` — met; order `none`. Read at `cd9537259`: the schema, the qualification sources,
  `UnreadSchemaFilesTest`, `core-role.adoc`, `adr/core-role`, `store-schemas/16` and the plan file were unchanged since
  `d9f4aa11`; `DecisionPart.DecisionKind` (nine values) exists at the head since `62684419a` (#850) and is reused, so no
  second vocabulary is added.
- D1 — met; order `test-first`; `DecisionCalibrationRecordCodecTest`, `DecisionCalibrationRecordBuilderContractTest`;
  failing run `d9f4aa11`, log `maven-2026-12-12-124614.log`; commit `46c7ebf76`; passed at `46c7ebf76` (pm-core, 7,175).
- D2 — met; order `test-first`; `DeclarationDigestTest`; failing run `d9f4aa11`, same log; commit `cdee5ef78`; passed at
  `cdee5ef78` (7,180).
- D3 — met; order `test-first`; `DecisionCalibrationStoreTest`; failing run `d9f4aa11`, same log; commit `31b276d91`;
  passed at `31b276d91` (7,187).
- D4 — met; order `test-first`; `DecisionCalibrationRecordSchemaParityTest`; failing run `d9f4aa11`, same log; commit
  `e77ce7415`; passed at `e77ce7415` (7,192), `3232413f5` (7,196), `4c3aafff8` (7,196), `a46fb78f7` (7,196),
  `c02ddf364` (7,198), and `1a7381524` after the merge (7,387).
- No claim that outruns the evidence — met; order `none`; the developer guide and ADR 011 defer the run, the validity and
  the shipped set to `PLAN-CL-38`.
- Build — met; order `none`. Before the merge: `verify -Ppre-commit -pl pm-core -am`, `verify -Pcoverage -pl pm-core -am`
  and `verify -Pintegration-tests -pl pm-core -am` all green at each head. After the `origin/main` merge at `1a7381524`:
  pre-commit green (7,387 tests, `maven-2026-12-12-235206.log`), coverage green (7,387, `maven-2026-12-12-235405.log`),
  integration-tests green (21, `maven-2026-12-12-235517.log`). The full-reactor pre-commit fails only in `pm-provider-git`
  (`JGitOperationsTrialMergeTest`, `JGitOperationsRangeLogTest`): `UnsupportedSigningFormatException: No signer for ssh
  signatures`, an environment failure of this host's git signing configuration in main's own tests, in a module this plan
  never touches; CI green on the same head confirms it. The pre-commit formatter's rewrite of a file that is not this
  plan's is its own commit `f443605f7`.
- Sonar — met; order `none`; the pull-request read at `1a7381524` is `0` confirmed, the quality gate passed (0 hotspots,
  90.9 % new-code coverage at the reviewed head).

Per-head test runs on pushed heads (all green): `46c7ebf76` 7,175; `cdee5ef78` 7,180; `31b276d91` 7,187; `e77ce7415`
7,192; `3232413f5` 7,196; `4c3aafff8` 7,196; `a46fb78f7` 7,196; `c02ddf364` 7,198; `1a7381524` 7,387.

## Personas and skills

Persona `persona-implementer` for all production and test work; `persona-module-tester` as the standard for the unit and
module tests; `persona-code-reviewer` for both self-review rounds and the PR-comment triage. Domain skills read as
standards (R20): `java-core` (+ `standards/java-core-patterns.md`), `java-lombok`
(+ `standards/lombok-core-annotations.md`), `java-null-safety`, `javadoc`, `junit-core`, `cui-testing`. Skills added for
surface drift: none.

## Hypotheses

- H1 (the two sibling stores give the atomic-write pattern unchanged) — confirmed: `JudgeCheckStore.java:69-81` and
  `QualificationRecordStore.java:76-88`; `DecisionCalibrationStore` copies it.
- H2 (the qualification digests are available to the digest function as values) — confirmed:
  `DecisionCalibrationRecord.RoleConfig` carries `qualificationDigest`; `DeclarationDigest` resolves no role.

## Findings

Self-review round 1 (read-only sub-agent) — 10 findings, all fixed in `3232413f5`: ADR 018 still said "no codec"; the
store Javadoc named the wrong class; the role/form digest sensitivities were confounded; the generator could draw a zero
token total; the "torn write" was only a failed write; the digest could only be computed from a full record (fixed with
`of(decisionKind, roles, score)`); the parity test did not tie the digest grammar; the store-test Javadoc overclaimed; the
ADR 010 slug differed from the declared surface; the digest grammar was duplicated. Round 2 — `OPEN: none`; its docs-lag
note fixed in `4c3aafff8`.

Sonar at `4c3aafff8` — 24 new-code issues (S5778, S6213 `record` as an identifier, S1192 a duplicated literal), all fixed
in `a46fb78f7`.

Pull-request review (coderabbit, at `a46fb78f7`) — 3 inline minor findings, each replied to and its thread resolved:

- `DecisionCalibrationRecord.java:79` (share scale) — fixed in `c02ddf364`: the shares are normalized in the canonical
  constructor, and `DecisionCalibrationRecordCodecTest.shareScaleNormalized` proves a `50.00` share survives the round
  trip.
- `DecisionCalibrationRecordCodec.java:329` (uncaught `NumberFormatException`) — fixed in `c02ddf364`: `decimal()`
  converts it to a `StoreRefusal`, and the `AN_EXPONENT_THAT_OVERFLOWS` case proves `1e2147483648` is refused.
- `UnreadSchemaFilesTest.java:56` (hardcoded codec-backed entry) — not changed, by design and stated in the thread reply:
  `CODEC_BACKED` is the authoritative inventory of which schema files have a parity test, not a copy of a set defined
  elsewhere, and `tableCoversTheSmallPackages` derives the codec-less list from it; deriving the entries would need a
  test-source scan, a design change outside this plan's scope.

CI: run `48978772845` failed once on `build / quarkus-alignment` with `HTTP 429` from Maven Central for
`quarkus-bom-3.40.1.pom` (environmental); re-run once, then green.

## Reviewers

- `coderabbit` (required; `quota_limited: true`, `review_complete_after_handling: true`) — **reviewed**: its summary at
  23:28Z carries the marker `sourceCommitId = coveredCommitId = a46fb78f7`, `kind=reviewed`, merge risk low. The quota
  refused five triggers (13:17Z, 14:52Z escalated, 16:28Z, 18:02Z, 19:34Z, 21:05Z) before it reviewed on the sixth; next
  trigger times were 14:49Z, 16:26Z, 18:00Z, 19:33Z, 21:04Z and 22:55Z, each 90 minutes after the refusal. After the
  findings were handled the done exemption applies at the later heads, so no re-trigger was posted for `c02ddf364` or
  `1a7381524`.
- `sourcery` (optional) — refused on quota (10,000 reviewed lines used, resumes 2026-12-21); optional, not gating.
- Review surfaces on the merge head: 0 unresolved threads, 0 review-body findings; `review-gate` answered
  `merge_allowed: true` (`all_handled`) with `--required-reviewer coderabbit`.

## Operator questions

none asked. The quota policy forbids asking about a quota before its steps 1–3 are spent; the operator said "continue" at
17:11Z, which resumed the wait loop and is not a permission to merge without the review.

## Rule check

- `guard: none on this harness (unenforced)`.
- Shell file operations the run issued: about 16 read-class `grep` calls (locating code, ADR numbers, the `firstOf`
  signature, the staged-temp marker and the invented `record` identifiers) — a break of the "files are read with the file
  tools, never shell grep" rule, recorded here. No write was made by any of them.
- The base-evidence tree's copy and deletion used `cp` and `rm`: the recipe mandates copying the committed test classes in
  and deleting them again, and the file tools cannot delete. Both ran inside the detached worktree; `status --porcelain`
  was clean before `git worktree remove`.
- Review-only sub-agent dispatched twice (rounds 1 and 2); no restart, no killed sub-agent.
- Spec read: `spec_source: ledger_worktree`; `spec_differ` was not reported. `executor-skew`: `match` (executor
  0.1.2266, lane 0.1.2266); `resolve` at landing time reports `executor_version: 0.1.2268`.

## Build server

Setup preflight `down` (`unreachable`). Every build resolved `in_process_fallback` with reason `unreachable`; 0
`daemon_longpoll`. No degraded retry, no launch fault, no `killed` job. `runtime_stamp_reason` was not reported.

## Residue

None open. The pull request merged through the queue as `c0a4161391b137066c5d1cf7294ab6ef4a2db020`; the worktree was
removed, the local and remote branch refs pruned, and the main checkout switched and pulled to `c0a4161`. The full-reactor
local pre-commit's `pm-provider-git` signing failure is the host's own git configuration, not this repository's code, and
does not appear in CI.
