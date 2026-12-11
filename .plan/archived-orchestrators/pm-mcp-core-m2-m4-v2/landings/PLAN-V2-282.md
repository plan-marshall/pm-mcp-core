# Landing Analysis: PLAN-V2-282 — vector-check text, tests, residual and the 187/201 points (shipped: D7 in substance, D8 to D11 met; no blocker, no major in the code; two Done-whens of D7 were defective in the spec)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #813 (merge commit `2a79f3b1`, squash, 2026-12-09)

> Landing record, written by the `analyze` verb on 2026-12-09 (thirty-seventh pass) from the lane's landing message
> `rb-v2-282-vector-check-text-tests-residual-and-187-201-points-001` (`merge_state=merged`, `deliverables_done=4` of
> `5`, by the lane's own count; a lead, not a fact; `total_tokens` and `plugin_version` unknown), the merged change
> `2a79f3b1` and one read-only three-layer leaf (`execution-context-level-3`). PR #813 was read as merged with that
> merge commit through the CI abstraction. The orchestrator re-read, at `origin/main`: `ProfileValidator.java:1470-1480`
> and `:1530-1545` (`launchArguments` is the one list walker of every launch argument list, and `noAmbiguousSplit` runs
> inside it), `LaunchComposer.java:428-462` (`fill` tracks an `emitted` index list and asks `isFlag` of the TEMPLATE
> element of the last emitted entry) and `BuildOutputParser.java:120-130` (the TAP sentence names "a total present in the
> log that overflows the `long` range" and a total that is not the sum of its parts). The mutation and test-first runs
> and their log ids were not re-read; no build, test or mutation was repeated. The harness is `opencode`
> (`deepseek-v4.1-flash/high`), `guard: none`. The sender is a runbook lane (`rb-v2-282-…`) although the row's `lane` is
> `plan-marshall`: the run went through the runbook lane.

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---------|----------|
| 7 | met in substance; the two Done-whens the lane names are defective in the spec, not unmet in the work | element 0 is stated in `04-worker-launch.adoc`, `runtime-launch.adoc`, both Traceability paragraphs and ADR `runtime-launch/010`; ADR 014 carries an amendment stamp; the adjacency lists match the code (`ProfileValidator`); layer 1 below |
| 8 | met | `WorkerVectorCheckTest` (`knownModelInATwoSlotElement` :207, `touchingSlotsAreRefused` :311, the three-slot, fallback and last-slot tests) and `ProfileValidatorTest`; the narrative's `mutation-after` order is not a property of this diff |
| 9 | met (operator FIX 2026-11-28) | `WorkerVectorCheck.anchoredSpans` (:465), `matchSlot` (:343), `lastSlotSpan`; `ProfileValidator` refuses unknown-literal-unknown; ADR 014, the guide and `PM-WATCH-DISP-85` state both directions |
| 10 | met, except one TAP sentence | `BuildOutputParser` Javadoc: the TAP overflow marks ANY summary count or sum, not only the total (`TapOutputParser.SummarySum`), so the sentence is narrower than the code; `PendingEntryRecordsSweep.run`'s catch sentence holds by reading |
| 11 | met | `WorkerSupervisor.java:414,437` (`spawned` set before `register()`, the turn released only on `!started && !spawned`), `aThrowingRegistrationKeepsTheTurnOfTheLiveWorker` (`StartSpacingInterleavingTest:301`); 11(b) settled: an injected clock and `LONG_BOUND`, no elapsed-time comparison against the spacing bound |

The lane's "four of five" in the facts block is the lane's own count of the Done-whens it graded; the five deliverables
(7 to 11) are all traced to code or text and a test that can fail. `LaunchComposer.java` is touched and named by
deliverable 8(c) only as a possible edit: `fill` is now package-private static and reads the template element, which
**changes behaviour** (a rendered value that looks like a flag before an absent slot used to be dropped and is now kept);
the choice is recorded in no spec, guide or ADR and `LaunchComposerTest` has no case for it.

## Three-Layer Analysis

Read by one read-only leaf per landing; the orchestrator re-read the points named in the header, and every other
`checked` point stands as the leaf's own reading (an unverified lead where not re-read). The leaf read git and the
repository by reading, wrote nothing and ran no build.

- **Dispatch:** one read-only leaf per landing — reason: reading merged code is the depth the dispatch rule exists for, and one landing's read must not share context with another's.
- **Verdict:** layer 1 findings (defective Done-whens, one major); layer 2 findings (minors); layer 3 findings (minors, one not shown by reading).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (major) | D7's Done-when "`git grep enrolled executable` finds none of the three files at `11ec6b72`" is false before the plan: three hits already stood in `runtime-launch.adoc` (rule (a) row "element 0 is the enrolled executable path"); the clause cannot hold as written | checked | refutes | spec line 57 |
| L1-2 (minor) | D7's Done-when "ADR 014 no longer says an empty member was accepted before" contradicts D7(b) (an amendment stamp, "not a rewrite"); the landed ADR keeps the sentence and qualifies it | checked | refutes | ADR 014 :26-28 |
| L1-3 (minor) | D8(c) says "decide which is the specification's reading" of the flag test, but the re-ground record says `02-placeholders.adoc` has no flag statement: the premise was a design decision stated as a spec read | checked | refutes | spec line 39 |
| L1-4 (info) | D9 is headed "R07: ask at refine" while the Standing Constraints say the answer is FIX and is not reopened; the lane took FIX | checked | confirms | spec line 43 |

The spec is archived with this landing; the two Done-when defects are recorded here as the record of why two of D7's
clauses read "not met as written". Nothing is corrected in a live spec.

**Layer 1 verdict:** findings — 1 major, 2 minor, 1 info (spec defects)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 7 | docs listed above; `ProfileValidator` Javadoc | none (documentation) | none | checked |
| 8 | `WorkerVectorCheck` matching | `WorkerVectorCheckTest`, `ProfileValidatorTest` | `skippedFlagShapedElementKeepsTheEarlierArgument` passes at the parent too: the lane's "test-first red" belongs to an intermediate implementation, not to main | checked |
| 9 | `WorkerVectorCheck.java:289-486` | `aLaterOccurrence…` :248, `anEarlierOccurrence…` :286, `ProfileValidatorTest:783` | none | checked |
| 10 | `BuildOutputParser` Javadoc | none (documentation) | one TAP sentence narrower than the code | checked |
| 11 | `WorkerSupervisor.java:414,437` | `StartSpacingInterleavingTest:301` | new ADR `runtime-start/026` documents a `runtime.worker` decision and sits in the `runtime-start/` directory (the spec's plan parameters named it; ADR `runtime-worker/024` is the one it amends) | checked |

`LaunchComposer.java` is the one file no deliverable text lists (see above). The leaf also read `ProfileValidator` and
`ProfileValidatorTest`; the narrative's red-run ids and run counts are not shown by reading.

**Layer 2 verdict:** findings — 3 minor

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ProfileValidator.java:1470-1545` (re-read) | A profile whose probe, login or weights list (never part of the composed vector) has two unknown slots separated by a literal, e.g. `{{prompt_file}}-{{effort}}` | `noAmbiguousSplit` runs inside `launchArguments` for every list, so such a profile is newly refused at load although the "check cannot anchor that split" reason does not apply to lists that never enter the vector; the spec left narrowing to the operator (7(d)), the landing kept the broad scope; no test pins a non-`argv` list; whether a shipped `plan-marshall-mcp` profile has such an item is not readable here | minor |
| L3-2 | `WorkerVectorCheck.java:465`, 289-310 | Template `A-{{model}}-C` with a session value `a-m-b` containing the model pair | The rightmost occurrence anchors the first slot wrong and both slots pass their grammars: the documented residual (ADR 014, the guide, `04-worker-launch.adoc`) | minor (documented) |
| L3-3 | `WorkerVectorCheck.java:477-486`, `ProfileValidator.java:268` | A slot added to `KNOWN_VALUE_SLOTS` without a case in `knownValue` | `check()` throws `IllegalStateException` on every launch of that shape instead of refusing; the two share membership by name only; no live defect (the set and the switch agree on model and cwd) | minor |
| L3-4 | `LaunchComposer.java:434-462` (re-read) | A rendered value that looks like a flag (`--x`) before an absent slot | `fill` now keeps it (reads the template element), where it used to drop it; unrecorded, no `LaunchComposerTest` case | minor |
| L3-5 | `BuildOutputParser.java:126` (re-read) | A TAP log whose `# pass`, `# fail` or `# skipped` count overflows, not only the total | The Javadoc says only the total | minor |
| L3-6 | `WorkerVectorCheck.java:345` vs `ProfileValidator.java:1538` | an unannotated `Match fallback = null` local against a `@Nullable` one | inconsistent null style (CLAUDE.md: absence is `Optional` or `@Nullable`) | info |

**Layer 3 not shown by reading:** the termination and soundness of the right-to-left matching were read as sound (depth is
bounded by the segment count, the memo key is unique) and not run. **Layer 3 verdict:** findings — 5 minor, 1 info; no blocker, no major.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md | No generic catch, `Optional` only as a return, documented types, `@Builder` rule, assertion messages 20-60 characters, JUnit 5 only, no new fake, no POM change, logging | conforms |
| CLAUDE.md | Test data from `cui-test-generator`; a literal stays only where it is the contract | deviates (minor): `claude-sonnet-4`, `m-1`, `x-m-1-` in `WorkerVectorCheckTest` are not marked as contracts |
| CLAUDE.md | One ADR per design decision of the package, in the package's directory | deviates (minor): ADR `runtime-start/026` documents a `runtime.worker` decision |

## Metrics and Anomalies

Sonar 0 open new-code issues and CodeRabbit 0 findings by the message (not re-read); the self-review ended `clear`. The
lane ran through the runbook lane although the row says `plan-marshall`.

## Routing and Reconciliation

- Row `PLAN-V2-282`: `running` to `shipped`; `pr` #813; `landing` `landings/PLAN-V2-282.md`; `plan_marshall_plan_id` `v2-282-vector-check-text-tests-residual-and-187-201-points` (the sender's lane name).
- No follow-up is a spec: L3-1 to L3-6 and the layer-2 minors stay in this record. L3-1 and L3-4 are the two worth a future glance when the `plan-marshall-mcp` profiles are next read.
- Collision: none predicted, none observed beside PLAN-V2-283, which rebased over #813 (the PM-WATCH-DISP-85 Guard of D12 shrank accordingly).
