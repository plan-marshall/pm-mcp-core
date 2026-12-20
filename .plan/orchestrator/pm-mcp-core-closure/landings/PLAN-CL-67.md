# Landing Analysis: PLAN-CL-67 — Lesson lifecycle: submit, audience, upstream release and arch-constraint recurrence

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
pr: #1120 (merged by the merge queue as 83d41e9e26ff83dc54a75d329d9c92c5b577c687, 2026-12-20)

> Landing record for PLAN-CL-67, a runbook-lane run (sender `rb-cl-67-lesson-lifecycle-submit-and-audience`, message `-001`). The lane's message is a lead.

## Corroborated against ground truth

- PR #1120 merged; the merge is 39 files. `landing-check`: `complete: false`, `missing_keys` = `total_tokens`, `plugin_version` (Open Defect of the lane).
- Harness `opencode`, model `deepseek-v4.1-flash/high`. `steps` all `done`, `self-review:clear`. `deliverables_done=4` of 4. Review and Sonar figures (CodeRabbit threads fixed, 0 open issues, 21,815 tests, coverage 85.3 %) are the lane's own, **not re-verified**. The "test-first at `820d9a5c`" claim cannot be verified by reading.
- The lane asked the operator once: "Allow out-of-scope test update" for `WorkerParametersTest.claude` (a pm-api snapshot drift; main landed the same fix).

## Surface delta (declared 20, realized 39)

`expansion_detected`: 23 added, 4 declared paths not in the merge. **None of the omissions matters:** `CoreLogMessages.java` and `doc/log-messages/pm-core.adoc` (none of the four new classes logs), `LessonFrontMatter.java` (the schema already carries `recurrenceCount` and `lastSeen`), `LessonFixtures.java` (existing helpers suffice).

Added (23): ADRs `core-store/133` and `134`, two specification link edits and `start-from-clients.adoc` (one line), `package-info`, `generated-builder-refusal-exceptions.txt`, `WorkerParametersTest` (comment), `StartSourceLessonLocalTest`, `StartSourcesTest` (forced: `LessonStore.create` is package-private now), and **13 files of PLAN-CL-24's code and tests** (`EndedWork`, `RunningWork`, `ProjectDetail`, `PlanNeedsOperator`, `ScopeEventStream`, `CleanupCheck`, `OverdueWaitDetector` and their tests). The leaf read those edits: **gate rewrites only, no behavioural change** (import reorders, `} catch` moved behind a `cui-rewrite:disable` comment at `EndedWork.java:236-238,275-277`, `.equals` operand swaps, `throws IOException` widened to `throws Exception`). They belong in their own cleanup commit (the gate-rewrite rule), and they touch files the running PLAN-CL-98 edits, so expect a textual conflict there.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 `submit:lesson` creating transition | shipped | every refusal precedes `allocate` and `create` (`LessonSubmission.java:89-101`), tests assert no staged targets; `create` is package-private, pinned by a reflection test |
| D2 audience classification | shipped | `LessonAudiences.classify` is an exact set lookup, table-tested; the "reads no file" test cannot fail (minor) |
| D3 upstream release | shipped | body from the stored record, promotion appended, no provider call, `audience_mismatch` refused with the file untouched, `already_promoted` reported |
| D4 arch-constraint recurrence and quiet window | shipped, **partial** | reinforcement, the quiet-window boundary both ways and the claimed refusal are built; recurrence works for `active` lessons only (L2-1) |

## Three-Layer Analysis

- **Dispatch:** one read-only leaf for this landing (`execution-context-level-3`), reading at `83d41e9e2`: no build, no test run, no write.
- **Verdict:** layer 1 partial; layer 2 partial; layer 3 defects (1 major, 6 minor), **no blocker**: none of the new classes has a production caller (the wiring is owed to plan-marshall-mcp). The orchestrator **re-read** the major at the merge commit; the remaining points are the leaf's reading.

### Layer 1 — Specified

- **L1-1 (minor)** D4 says "active arch-constraint lesson" and does not say whether an `upstream_pending` lesson counts, though the spec lists `status` as active, upstream_pending or retired. D3 defines the `no_duplicate` verdict only; that a duplicate refuses a release is the lane's decision (ADR 134). D1's provenance has no Done-when.

### Layer 2 — Implemented

- **L2-1 (major, D4) An upstream arch-constraint lesson never recurs.** Re-read. `ArchConstraintRecurrence.matches` (`:249-251`) is `status == ACTIVE && category == ARCH_CONSTRAINT && rule != null && normalise(rule).equals(target)`. A lesson on a shipped component is created `upstream_pending`, so a second add with the same rule creates a second `upstream_pending` lesson. `UpstreamRelease.java:92-94` then refuses `DUPLICATE` for both, because the comparison (`:174`) excludes only `RETIRED`: neither can be released until one is retired. `ArchConstraintRecurrenceTest` builds the store with an empty catalogue (every add is `local`) and a random component per add, so no test covers an upstream or same-component recurrence. **Placed:** PLAN-CL-68 deliverable 5 (with the symmetric duplicate refusal).
- **L2-2 (minor)** The duplicate refusal is symmetric even without L2-1; `normalisedTitlesAreDuplicates` releases only the second lesson, so it never shows it. ADR 134 leaves the way out (retiring one) to PLAN-CL-68.

### Layer 3 — Correct

- **L3-1 (minor) ADR number collision (R11).** `core-store/133-the-submit-is-the-single-writer-…` duplicates `133-the-job-record-egress-bound-…` (PLAN-CL-95, #1117, present at the merge parent); 134 is unique. The directory already holds duplicate pairs (127, 131, 132). ADR 133 also calls G-20 "the operator's decision"; the spec says orchestrator, about 70 %.
- **L3-2 (minor)** `LessonSubmission.submit` is a second public entry that skips recurrence: the wiring must call `ArchConstraintRecurrence.add`. The caller-path refusal (`LessonSubmission.java:234-236`) is a heuristic (misses `C:x`, refuses legitimate store paths); `INVALID_LESSON_REFERENCE` is untested.
- **L3-3 (minor)** Untested or weak: `UpstreamRelease.UNAVAILABLE`; "no provider call" is true by absence of a dependency; `releaseWithoutCommit` byte-equality is trivial; `LessonAudiencesTest.readsOnlyTheGivenCatalogue` cannot fail.
- **L3-4 (minor)** PM-WATCH-STORE-19 was deleted in full, including "the precision measure stays the item's" and the confidence/decay hazard text, though only the no-label guard is a test. A rendered issue body does not carry `derived_from_untrusted`.
- **Info** Quiet-window arithmetic is sound (boundary day survives, no clock read); `Optional`/`@Nullable` use is correct; provenance is always caller-supplied.

### Conformance

Deviates: R11 (ADR 133 duplicate), the gate-rewrite rule (13 foreign files in the plan's pull request), R10 for the tests named in L2-1 and L3-3. Conforms: refusals write nothing, reinforcement ORs the untrusted mark, no dependency change.

## Metrics

Tokens `unknown`, plugin version `unknown`, executor `0.1.2304`, model `deepseek-v4.1-flash/high`, effort `high`. Build server `down`; 54 in-process builds.

## Routing

L2-1 and L2-2 become **PLAN-CL-68 deliverable 5** (staged, `LessonStore` location, depends on CL-67; had 4, now 5 = the hard cap). The minors stay here. The ADR 133 duplicate is carried by deliverable 5(d) as a warning only; the colliding file is not renumbered here.

## Reconciliation actions

Row stamped (`pr 1120`, this landing, `rb-cl-67-lesson-lifecycle-submit-and-audience`), `shipped`, archived; inbox message `-001` archived; `epic.md` Open Defect entry written. Dependants: PLAN-CL-68 (now 5 deliverables; depends on CL-67 and CL-29).
