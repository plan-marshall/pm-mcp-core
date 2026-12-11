# Landing Analysis: PLAN-V2-286 — the git-metadata lock hold ends, the shipped landing pin (shipped: D1 and D2 built; the hold still reaches the sink, the pin is still blind for a plan on the shipped default; one latent layer-3 major)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-06
pr: #829 (merge commit `13a11420`, squash through the merge queue, 2026-12-10)

> Landing record, written by the `analyze` verb on 2026-12-10 (thirty-ninth pass) from the lane's landing message
> `rb-v2-286-git-metadata-lock-hold-and-the-shipped-landing-pin-001` (`merge_state=merged`, `deliverables_done=2` of `2`;
> a lead, not a fact; `total_tokens` and `plugin_version` unknown, `self-review: clear` after three rounds, sonar 0 new
> issues, 0 unresolved threads, CodeRabbit "No actionable comments" on `2f4570f4`), the merged change `13a11420` and one
> read-only three-layer leaf (`general-purpose`, read-only brief; it ran no build, so none of the lane's red-test logs
> was re-run). PR #829 was read as merged through the `ci` abstraction, `review-gate` re-read: 0 threads, 0 body findings,
> `merge_allowed: true`. The orchestrator re-read, at `origin/main`: `PlanInstanceComposer.java:498-516` and `:534-557`
> (the shipped-variant skip at `:547-548`), `SubprocessJobRunner.java:600-608` (a git target whose `verify` reads
> `Changed` is refused) and `:2008-2014` (the worker-end `verify` reports `Changed` to the change sink), `:1360-1365` (the
> write-ahead `record` at an LLM spawn) and `LandingStepComposition.java:91` with `git grep` finding no caller of
> `merge` in any `src/main`. The harness is `opencode` (`deepseek-v4.1-flash/high`), `guard: none`, build server `down`.

## Deliverable Fidelity vs Spec

| D | Verdict | Evidence |
|---|---------|----------|
| 1 | shipped-modified (a) and (b) met; (c) one control vacuous; (d) partly | (a) the guard clears the hold at the next operation that obtains the lock and reads a consistent state, a refused or withheld baseline keeps it (`GitMetadataGuard:161-179`, `:288-300`); (b) the interrupt is `LockNotTakenException` with the flag restored (`GitMetadataBaselineStore:168-186`), routed to the lock hold, not `unwritten` (`GitMetadataGuard:591-593`); (c) see L2-1; (d) see L2-2 |
| 2 | shipped-modified | the skip stays by branch (c); the Javadoc and ADR `workflow-plan/021` say why; the pin test fails when the skip is removed (`PlanInstanceComposerTest:1964-1982`); the cause named in 283 L3-1 is refuted from the specification, the effect is not (L3-1) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf per landing, a fresh context.
- **Verdict:** layer 1 findings (one major spec premise); layer 2 findings (a vacuous control, an untested path, a statement the diff does not bear out); layer 3 findings (one latent major, minors). The orchestrator re-read the points named above and the leaf's line-level reading of the guard stands as its own.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (major, spec defect) | the Objective and D1(a) say the hold "ends without the operator"; the guard ends only its own set. A git job refused on `Changed` reports to the change sink (`SubprocessJobRunner:605` via `settleRefused`, `:1300`) and a worker-end `verify` reports `WORKER_END` (`:2012-2013`) while the hold is set; the sink lives in the assembly and raises the project-level hold, which only a rebaseline releases. ADR 027 says so openly ("not the sink's") | checked | refutes | `SubprocessJobRunner:605,2012` |
| L1-2 (minor, spec defect) | D1(c) "each able to fail when the clearing is made unconditional" is satisfiable for control 2 (a stored baseline replaced by a valid one after the second record separates a kept hold from a wrongly cleared one) and not for control 3 | checked | refutes | leaf, `GitMetadataGuardTest` |
| L1-3 | D2's 55-60% premise (the phase declares the states itself) was the right one to test and is true for the cause | checked | confirms | `04-plan-finalize-terminal.adoc:160-166`, `LandingStepComposition` (declared twice refused) |

**Layer 1 verdict:** findings — one major and one minor spec defect

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1(a) | `GitMetadataGuard.recordLocked/advanceLocked` | `shouldEndALockHoldByTheNextRecordThatObtainsTheLock`, `shouldKeepALockHoldWhileTheLockStaysUntaken` | none | checked |
| 1(b) | `GitMetadataBaselineStore.awaitLock` | `GitMetadataBaselineLockTest.shouldReportAnInterruptedWaitAsLockNotTaken` (store level only, L2-3) | "the catch no longer spans the action" is not borne out: the `IOException` catch (`:139`) and the guard's `UncheckedIOException` catch (`:594`) still span `action.run()`, as before | checked |
| 1(c) | the three controls | control 2 `shouldKeepALockHoldOverAnUnreadableStoredBaseline` | vacuous (L2-1) | checked |
| 1(d) | ADR `runtime-job/027`, `runtime-job.adoc`, `package-info` | n/a | "for that operation only" (L2-2) | checked |
| 2 | `PlanInstanceComposer` Javadoc, ADR `workflow-plan/021` | `PlanInstanceComposerTest:1964-1982` fails when the skip is removed (the fixture declares `finalize.push-barrier`) | none; all nine changed files lie inside the Expected Surface | checked |

- L2-1 (minor): control 2 passes whether or not the hold was cleared, because `verify` answers `unreadable()` for an unreadable stored baseline (`GitMetadataGuard:204`) and for a held key (`:200`) alike; the withheld branch (`:163`, `:293`) has no test at all (removing `held.withheld()` fails nothing). The lane's report that this cannot be done through the public API is refuted for control 2.
- L2-2 (minor): "for that operation only" outruns the code in the field Javadoc (`GitMetadataGuard:115`), `locked()` (`:582`), `runtime-job.adoc:462` and ADR 027 (`:144`), and the ADR header (`:11`) still carries "holds one operation instead of the project" beside the amendment; the hold persists across operations until a later record or advance clears it. The spec D1(d) named exactly this sentence family.
- L2-3 (minor): no guard-level test shows that an interrupt yields the retried hold rather than `unwritten`; that rests on the catch order alone (`:591-596`).

**Layer 2 verdict:** findings — minors

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| **L3-1** (latent) | `PlanInstanceComposer.java:502-515`, `:547-548` | a previous version bound to `landing.pull-request` by the phase's own steps, no landing call in the plan unit or composed files, and an immune event (a waiver or an outline) whose facts carry `landing.main` | `previousLandingVariant` is empty (`landingVariantIn` finds no call, `mergedLandingVariant` skips the shipped variant), so `landingImmuneFacts` returns the facts unchanged and the landing axis rebinds from `pull-request` to `main` mid-plan, which the immunity of ADR 021 forbids. Inert today because `LandingStepComposition.merge` (`:91`) has no caller in any `src/main`. The lane's "the defect is refuted" and ADR 021's new bullet overclaim: the cause named in 283 L3-1 is refuted, the effect is not | major (latent) |
| L3-2 | `GitMetadataGuard.java:288-300` | a lock miss inside `advance()` after a successful git worktree or push job | the baseline stays un-advanced; the next record ends the hold, `verify` then reports `Changed` for the legitimate job's parts and git jobs stay refused until a rebaseline; fail-closed and correct, but the availability gain is limited to misses with no legitimate change pending, and ADR 027 does not say so | minor |
| L3-3 | `GitMetadataDigest.java:762-783` | an include `~user/x` | resolved under the including file's directory, not marked unresolvable (278 L3-2, file untouched, still present) | minor |
| L3-4 | `GitConfigurationListing.java:273` | any `Path.of` refusal | `catch (RuntimeException _)` under a rewrite-disable comment (278 L3-3, file untouched, still present) | minor |
| L3-5 | `GitMetadataGuard.java:161`, `:184` | any record | the store is read twice (`recordLocked`, `acceptedUnreadable`); under the store lock, harmless | info |

Checked, no defect: the clear point (`recordLocked` and `advanceLocked` run under the monitor and the store lock; a refused or withheld baseline returns before `lockNotTaken.remove`; `unwritten` is checked first, so the sticky storage-fault hold is untouched; a write failure after the clear adds `unwritten`), the changed-while-held tree cannot be blessed away (`:167-179`), the interrupt wait (flag restored `:181`, `FileChannel` and `held` released on every path, no retry loop, no busy loop, the 10 s bound unchanged).

**Layer 3 not shown by reading:** the 10 s bound at guard level (the tests hold the lock in the same JVM and hit `OverlappingFileLockException`, not the timeout); `verify` unsynchronised against the clear answers `Changed`, never `Unchanged`.

**Layer 3 verdict:** one latent major (L3-1), reported to the operator at once and staged only on the operator's word (R22); L3-2 to L3-5 minors, none a major. L1-1 is a layer-1 spec defect whose effect (the sink hold) is the assembly's.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | no generic `Exception`/`RuntimeException` catch or throw | conforms for the new code; the pre-existing `GitConfigurationListing:273` deviates (L3-4) | `LockNotTakenException` only |
| CLAUDE.md Code Standards | `Optional` returns, `@Nullable` | conforms | `awaitLock` still returns `Optional<FileLock>` |
| CLAUDE.md Code Standards | `LogRecord` rules | conforms | `locked()` reuses `GIT_METADATA_STORAGE_FAULT`, exception first (`:592`); no distinct message tells an interrupt from a timeout |
| CLAUDE.md Code Standards | assertion messages 20-60 characters, EasyMock only, no AAA comments | conforms | the diff |
| CLAUDE.md Code Standards | test data from the generators, a literal only where it is the contract | not shown by reading | the new guard tests use literals (`.git/config`, a torn JSON) without a one-line comment naming them contract |
| CLAUDE.md Code Standards | statements true to the code (D1(d)) | deviates | L2-2 |

## Minors kept here (no deliverable)

| Finding | Severity | File:line |
|---------|----------|-----------|
| M-1: L2-1 (vacuous control 2, untested withheld branch) and L1-2 | minor | `GitMetadataGuardTest` |
| M-2: L2-2 (the "for that operation only" family, the ADR header) | minor | `GitMetadataGuard:115,582`, `runtime-job.adoc:462`, ADR 027 `:11,:144` |
| M-3: L2-3 (no guard-level interrupt test) | minor | `GitMetadataGuardTest` |
| M-4: L3-2 (stale baseline after a lost advance, undocumented) | minor | `GitMetadataGuard:288-300` |
| M-5: L3-3 and L3-4, the 278 minors still present | minor | `GitMetadataDigest:762-783`, `GitConfigurationListing:273` |
| M-6: the 278 minors L2-1, L2-2, L2-3 and the 283 L3-3, L3-4 that the spec allowed to stay (not touched, "only where the file is already open") | minor | per the 278 and 283 records |

## Metrics and Anomalies

- Tokens: unknown (the tracked defect). Duration: staged 2026-12-09, merged 2026-12-10, two CodeRabbit quota waits.
- Anomalies: the lane's own incident, four repository files edited in the main checkout by mistake and restored from the worktree copies (reported in its rule check, main confirmed clean); the server restarted once mid-run; the first `-Ppre-commit` hit the default 300 s bound and was rerun with a raised timeout.

## Routing and Merge Behavior

- Review: CodeRabbit refused on quota twice, then reviewed `2f4570f4` with no actionable comments; Sourcery refused (quota). `review-gate` re-read: 0 threads, 0 body findings, equal to the landing.
- CI/merge: merged through the queue as `13a11420`. Sonar: the landing says 0 new issues; not re-read against the merge head.

## Reconciliation Actions

- Queue row `PLAN-V2-286`: `running` to `shipped`, `pr` `#829`, `landing` `landings/PLAN-V2-286.md`, `plan_marshall_plan_id` `rb-v2-286-git-metadata-lock-hold-and-the-shipped-landing-pin`.
- `epic.md`: the 278 landing entry (L3-1, the sticky lock hold) is closed by D1 for the guard's own set and still open for the sink's hold (L1-1, the assembly's); the 283 landing-pin entry is half closed (the cause refuted, the effect latent, L3-1 above); the minors of both entries are carried in this record.
- The inbox message consumed and archived, then the pair archived.

## Follow-Ups

- L3-1 (latent major) is reported to the operator and staged only on the operator's word. The smallest sound fix is the leaf's open question: whether the header's pruned `plan_default` state records (`PlanInstanceComposer:257`) distinguish a merged shipped variant from an unmerged one; until the merge has a caller the effect is inert.
- L1-1 belongs to the assembly's change sink (`plan-marshall-mcp`), owed outside.
