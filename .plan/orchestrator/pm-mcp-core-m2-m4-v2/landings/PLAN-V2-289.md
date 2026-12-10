# Landing Analysis: PLAN-V2-289 — the seed order of the providers and the hub guards

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #834 (merge `2f503b08`, runbook lane, harness opencode, model deepseek-v4.1-flash/high)

> Analyzed 2026-12-10 on operator order "analyze landed", together with 141. The message was checked against the PR
> (merged, merge sha equal), the review numbers (re-read through `review-gate`: 0 unresolved threads, 0 body findings,
> equal to the landing; `merge_allowed: true`) and the merged diff (15 test files, +789 -227, no production file, no pom).
> `landing-check` read `complete: false` (`total_tokens`, `plugin_version` unknown: the standing recurrence of the
> runbook lane, epic.md Open Defects).

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 a provider draws nothing before the seed | shipped-as-specified | the six providers of four classes yield enum discriminators or keep lazy suppliers (`RoleValidationTableTest:75`, `RoleDigestTest:62, 113`); display names reproduce through `toString`, case counts unchanged and asserted (18/7/10/5/9/5); `providersDrawNothing` × 4; the literal D1(b) search is clean |
| D2(a) an independent comparison | shipped-as-specified | `DefaultUnitLoaderTest.writtenAuthor` and `ProjectStepBindingTest.agreeingTriple` compare the loaded author with the text's author, the hub read through the token and a redrawn author; "independent" holds for loaded-vs-text and the freshness draw only (text-vs-seed derives from the same static through `writeUnits`) |
| D2(b) `requireSeeded()` refuses a stale value | shipped-as-specified | `UnitFixtures.requireSeeded` (`:114-119`) refuses null, a replaced token and a cleared hub; `reseed()` returns a per-reseed token that `writeUnits`, `writeProject` and every accessor take |
| D2(c) a guard per hub | shipped-modified | `unseededHubRefused` × 5 exist, each a single sentinel `== null`: **unset only**, as the narrative states; stale detection exists only for the unit hub |

## Three-Layer Analysis

Read on three layers by one read-only leaf (`execution-context-level-3`, by reading, no build, no test run, no write);
the orchestrator re-read the points marked "re-read" at their lines.

- **Dispatch:** one read-only leaf per landing — reason: one landing's read must not share context with the other's.
- **Verdict:** layer 1 findings (5 minors, 1 info); layer 2 findings (4 minors; 2 points not shown by reading); layer 3 findings (4 minors; 2 points not shown by reading). No blocker and no major on any layer.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 (minor) | `reuseForks=true` is at root `pom.xml:182` (surefire `pluginManagement`), not `pm-workflow/pom.xml:182` (111 lines, no surefire block); the fact holds: a module run reuses one JVM | checked | refutes | `pom.xml:182` |
| L1-2 (minor) | D2(c) asks for guards of the shape of `unseededHubRefused` (unset-only) while the spec's own bullet says an unset-only guard is met by form; D2(c) can never be met clean as worded | checked | refutes | spec D2(c) |
| L1-3 (minor) | The hub count is incomplete: `ConsultationFixtures` has a `reseed()` hub (`:53`, used by `ConsultationServiceTest`) and no guard; the spec counts 3 guarded and 5 unguarded hubs and omits this ninth | checked, re-read | refutes | `ConsultationFixtures.java:35, 53` |
| L1-4 (minor) | The Expected Surface omits the host test classes the `ValidationFixtures` and `TaskFixtures` guards need (`SelfReviewSubmissionTest`, `TaskProtocolSubmitTest`) | checked | refutes | spec Expected Surface |
| L1-5 (minor) | D2(a) "a test that fails at the head when the static is stale" is unsatisfiable as worded: the head has no token and a constant static passes any units-text comparison | checked | refutes | spec D2(a) |
| L1-6 (info) | The spec's provider line references match the parent's hunks | checked | confirms | `RoleValidationTableTest.java:71-73` and the others |

**Layer 1 verdict:** findings — 5 minors

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `RoleValidationTableTest:75`, `RoleDigestTest:62, 113` | `providersDrawNothing` × 4 (only the digest guard checks the argument shape; the other three fail only if a `reseed()` is re-added) | L2-1 (minor): the objective "draws nothing" is not enforced: no guard can see a draw that leaves the hub statics alone (`Generators.next()`, an eager `valid().artifact()`) | checked |
| D1 (L2-2, minor) | `PathRulesTest.java:142-147`, `ActivityEntryValidationTest.java:133-134`, `ProfileValidatorTest.java:927-929` | — | the D1 title "a provider draws nothing before the seed" is not true tree-wide: `generatedPaths()` draws six identifiers in provider scope; outside the literal D1(b) scope, so the Done-when holds | checked, re-read (`PathRulesTest`) |
| D1 (not shown) | nine further classes matched a provider-draw regex and were not read (`VerificationRecordWriterTest`, `TestPrimitives`, `IntentFixtures`, …) | — | a complete remaining-draw census is not shown by reading | not_shown_by_reading |
| D2(b) (L2-3, minor) | `DefaultUnitLoaderTest` ~318-340 | `staleHubRefused` | the narrative's claim that weakening `requireSeeded` to the null check "fails `staleHubRefused` and `unseededHubRefused`" is not borne out: `unseededHubRefused` still passes under a null check (the cleared hub is null and the message names the reseed call); only `staleHubRefused` separates the token; the cited log `075652` is credited to two claims | checked |
| D2(c) (L2-4, minor) | `RoleFixtures.java:75-93` | `unseededHubRefused` × 5 | the five guards call `clearFixtures()` and then the factory: they prove the guard exists, not that each consumer reseeds; mitigation verified by search (every consumer class has a `@BeforeEach` reseed); `ConsultationFixtures` is left outside D2(c) | checked |
| Surface | 15 test files, no production file, no pom | — | only `SelfReviewSubmissionTest` (+13) and `TaskProtocolSubmitTest` (+14) are outside the declared surface; both host a hub guard (the narrative names them) | checked |

**Layer 2 verdict:** findings — 4 minors; 1 point not shown by reading

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ProjectStepBindingTest.java:128-134`, `DefaultUnitLoaderTest` ~170 | any later hub read in the same test after the `assertAll` | `redrawnAuthor()` reseeds the hub inside an assertion argument and so invalidates the caller's token: order-coupled side effect, works only because it is last (re-read `:128-134`) | minor |
| L3-2 | `UnitFixtures.java` ~68-82; `RoleValidationTableTest:195, 205`, `RoleDigestTest:99` | a future direct read of the package-visible, non-final statics | "every reader goes through the guard" is a fact of the current readers, not an enforced invariant; `ValidationFixtures` fields are private, so the residue note overstates for it | minor |
| L3-3 | `QuestionRecordCodecTest.java:99-118` | reordering the draws in `reseed()` | `decisionJson()` is guarded by `requireSeeded()` on `AT`, which `reseed()` assigns first; a reorder makes `reseed` throw its own refusal (re-read) | minor |
| L3-4 | `RoleValidationTableTest.java:185-186` | — | `Row` carries `Optional` components; `CLAUDE.md`: `Optional` is a return type only, an absent component is `@Nullable` (carried from the old provider's parameters; re-read) | minor |
| not shown | `UnitFixtures.java` ~84 | parallel class execution | `token` and the author statics are plain statics: correct under sequential class execution (`reuseForks=true`), a concurrent reseed would cause spurious refusals; the parent POM's surefire parallel settings were not read | not_shown_by_reading |
| not shown | `DefaultUnitLoaderTest` ~159-173 | seed replay | the freshness draw can collide at about 1/52⁴ per run; seed-deterministic | not_shown_by_reading |

**Layer 3 verdict:** findings — 4 minors; 2 points not shown by reading. **Nothing is reported to the operator as a layer-3 defect.**

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md | assertion messages of 20 to 60 characters | conforms | all added messages 33 to 57 characters |
| CLAUDE.md | no Mockito, no new hand-written double | conforms | only fixtures and enums |
| CLAUDE.md | `@DisplayName`, no AAA comments | conforms | the diff |
| CLAUDE.md | a record of 4+ components carries `@Builder` | conforms | `RoleValidationTableTest.Row` (6), `JudgeCheckTest.Row` (4) |
| CLAUDE.md | `Optional` is a return type only | deviates | `RoleValidationTableTest.java:185-186` |
| CLAUDE.md | test data from `cui-test-generator` | conforms | hub values drawn in `reseed` |
| junit-core | no cannot-fail assertion, no state left behind | deviates | the guards are unset-only, so a stale static still passes (`RoleFixtures.java:75-93`) |

## Minors kept here (no deliverable)

L1-1 to L1-6, L2-1 to L2-4, L3-1 to L3-4 — all minor or info, kept in this record (profile `default`, **Handling leftovers**).
The narrative's own Residue stands beside them: the five D2(c) guards refuse an unset hub only; three in-test
`RoleFixtures.reseed()` calls remain in `RoleDigestTest`; the gate rewrites the `Row` continuation line of
`RoleValidationTableTest`.

## Metrics and Anomalies

- Tokens: `unknown`. Duration: not reported.
- Anomalies: build server down (`unreachable`), 25 builds ran `in_process_fallback`; Sourcery quota refusal (resumes 2026-12-21); CodeRabbit quota refusals at 09:15, 09:16 and 10:59Z before the review of `dc96b1ca` at 12:40Z; the merge commit `085d98c5` brought `origin/main` `2ee7d70c` in before the enqueue; the lane records three shell-rule breaches of its own (a piped `ls`, a read-class `grep`, a `/tmp` copy, removed).

## Routing and Merge Behavior

- Review: CodeRabbit (required) reviewed `dc96b1ca`, one minor finding handled (`3f6cd44f`); Sourcery refused (optional). `review-gate --pr-number 834` at 2026-12-10: 0 threads, 0 body findings, `merge_allowed: true`, equal to the landing.
- CI/merge: merged through the queue as `2f503b08`; PR state `merged`.
- Sonar: landing 0 open new issues, quality gate OK, `step.sonar-roundtrip.quality_gate_status=ok`; not re-read at the merge head by this analysis (open item).

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr` 834, `landing`, `plan_marshall_plan_id` v2-289-the-seed-order-providers-and-the-hub-guards stamped (from the sender)
- [x] epic.md Decisions entry; message archived, pair archived, view regenerated

## Follow-Ups

Routed under profile `default`: all findings are minors or infos and stay in this record. The one structural gap, the
unguarded ninth hub (`ConsultationFixtures`, L1-3) and the unset-only guards (L2-4), is named in the cleanup proposal of
the 141 landing (`landings/PLAN-V2-141.md` Follow-Ups) as optional scope; no plan without the operator's word.
