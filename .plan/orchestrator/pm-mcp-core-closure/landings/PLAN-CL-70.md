# Landing Analysis: PLAN-CL-70 — The profile verification stages: the job-root link, the hollow hold and the resume form's residue

epic: pm-mcp-core-closure
workstream: WS-11
pr: #899 (merge commit `15c5f178b`)

> Landing record, written by `analyze` on 2026-12-13 from the inbox message `rb-cl-70-profile-verification-job-root-and-hold-001.md`
> (revision 0) after the claims were checked against git, the CI abstraction and the merged files. `review-gate`: 0 unresolved
> threads, 0 body findings, `merge_allowed: true`. The lane's facts carry `total_tokens` and `plugin_version` as `unknown`, so
> `complete` is not claimed; the green builds, the Sonar figure (0 open, gate ok) and the CodeRabbit state were not re-measured here.
> The lane ran on `opencode` with a quota-limited reviewer pair; its reactor-wide pre-commit run is red on this host (commit signing),
> which the lane reports as such.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — no delete of the isolation cleanup follows a link at or above the job root | shipped | `IsolationStage` anchors every delete at the workspace root; the leaf read the code (links removed as links, a non-directory component left alone, `PM_RUNTIME-164`). One assertion the Done-when asked for is missing (L2-2). |
| D2 — the hold form is never credited without a measured cycle | shipped | `ResumabilityStage` reports the hold `not_measured` for every draft; `measuredNanos` returns `Optional`; the `window` helper is deleted; the register and the schema row say so. |
| D3 — the resume form's residue and the package's closing | shipped, with a defect and two tests that cannot fail | the plain-token rule, the delay and the first-job session are built; the package file is gone, the index row reads `done`, the register rows exist. The stale form fails a correct harness (L1-1); two of the tests added for it cannot fail (L3-1, L3-2). |

Surface delta: 12 declared, 23 touched, 11 declared and touched, 1 declared and untouched (`ProbeWorkspace.java`, verify-only), 12
undeclared (`doc/Traceability.adoc`, `doc/log-messages/pm-runtime.adoc`, `RuntimeLogMessages.java`,
`doc/plans/job-confinement-and-environment.adoc`, `doc/specification/harness-profiles/01-profile-schema.adoc`, `JGitOperationsTreeTest.java`
(the pre-commit profile's own rewrite), ADR `runtime-worker/037`, `StageJobGroup.java`, `StageRunner.java`,
`StageRunnerMultiJobTest.java` and the two new report tests). `DecoyPlacement.java` carries Javadoc only, as the spec demands.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), no build, no test run. The orchestrator re-read at `15c5f178b`: the
`ResumabilityStage` delay, stale and `plainToken` code, the `resumeForm` session check and `ResumabilityEvaluation.status()`/`reason()`,
the two tests, the rewritten schema row and the register row. Points not re-read are the leaf's and are marked.

- **Verdict:** layer 1 — 1 major; layer 2 — 1 major (reporting), 3 minor; layer 3 — 2 major, 6 minor. No blocker.

### Layer 1 — Specified

- **L1-1 (major, re-read, disclosed):** the clause "the stale refusal runs on the id of the first job" is decidable only for a
  harness whose session limit lies between the resume delay and about twice it. The stale job resumes the first job's real session
  after `delay + 1` seconds (`ResumabilityStage.java:169`, default delay 1 at `:114`); a harness with a limit of hours continues it,
  `staleSessionRefused` is false and `ResumabilityEvaluation.status()` answers FAILED with `resume_did_not_fail` (`:77-93`). Before
  the change an invented id was refused by any harness. The lane disclosed it (ADR `037`, the register, its Residue).
  **Placed:** PLAN-CL-92 deliverable 2 (operator decision at its outline: report the stale form `not_measured`, or keep it and state
  the band; recommendation: not measured, ~70%).

### Layer 2 — Implemented

- **L2-1 (leaf: major; orchestrator: reporting defect, no repository text wrong):** the landing message names two undeclared touches
  and one more in its Residue; the diff has twelve. It also states "no deliverable touched a module the Expected Surface did not
  name" while `pm-provider-git` was touched (the pre-commit rewrite, disclosed in the Residue). The spec's R19 "not surface" line
  names `01-profile-schema.adoc`; the `resumability` row was rewritten (re-read: from "the stage answers after one, two, and the
  longest bounded-wait windows" to "not measured by this stage", and the window sentence narrowed to the resume form). The rewrite
  is the consequence of D2 and is correct; the operator should know that the specification row now says the hold is not measured
  by the stage. **Not placed:** nothing in the repository is wrong; the report is the lane's.
- **L2-2 (minor, leaf):** the Done-when of D1 asks that the link is gone and its target untouched, both asserted;
  `IsolationStageTest.aLinkedJobRootIsNotFollowed` never asserts the link is gone. **Placed:** PLAN-CL-92 deliverable 1.
- **L2-3 (minor, leaf):** `ProbeWorkspace.java` is declared surface, was not changed and the landing does not say so.

### Layer 3 — Correct

- **L3-1 (major, re-read):** `ResumabilityReportTest.anOptionShapedSessionIdIsRefused` (`:118-124`) scripts every non-hold job to
  `FAILED`, so the resume is unmeasured whether or not `plainToken` refuses a leading `-`; it asserts only `assertFalse(…measured())`,
  never the log record and never the argument vector. Deleting the `!startsWith("-")` clause leaves it green: the argv-injection
  guard is unprotected. **Placed:** PLAN-CL-92 deliverable 1 (mutation-proved).
- **L3-2 (major, re-read):** `aZeroDelayStartsTheResumeAtOnce` (`:126-156`) asserts only `assertNotNull(resumeStarted.get(), …)`;
  no timing is checked, and the only timing test runs with the default delay of 1, so no test shows a non-default delay is honoured.
  **Placed:** PLAN-CL-92 deliverable 1.
- **L3-8 (minor in the leaf; false statement, taken):** `ResumabilityEvaluation`'s class Javadoc still says "a draft that declares
  the hold alone passes on the measured hold" (`:25`) and its window wording is stale since `window` was deleted; the spec made that
  package read-only. **Placed:** PLAN-CL-92 deliverable 3. The same finding names ADR `037` as carrying D3's consequences under an
  isolation title (minor, stays here).
- **L3-3 (minor, leaf):** the three `IsolationCleanupReportTest` cases assert the WARN by message text, not by
  `ISOLATION_CLEANUP_NOT_ANCHORED`. **L3-4 (minor, leaf):** `aWorkerMadeDirectoryInTheCanaryDirectoryIsRemoved` sets `nested` and
  never reads it. Both **placed:** PLAN-CL-92 deliverable 1.
- **L3-5 (minor, leaf):** the "about twice the delay" band is stated as fact; a harness that measures a session by last use refreshes
  it with the resume job. **L3-6 (minor, leaf):** `plainToken` accepts any Unicode letter or digit, looser than the Javadoc's
  "letters, digits". **L3-7 (minor, leaf):** a hold-only draft still runs a model job whose result is discarded; each
  `runResumability` test sleeps about three seconds. These stay in this record.

## Leftovers

Placed on the operator's standing rule of 2026-12-13. No staged plan owned the profile verification stages (PLAN-CL-04 declares them
out of scope), so the shared leftover plan **PLAN-CL-92** (WS-11, three deliverables; the plan later leftovers join) was staged:
D1 the two tests that cannot fail with the three minors in the same tests, D2 the stale form (one operator decision at its outline),
D3 the Javadoc. The register row "The stage runner's caller" still names the closed package under "Waits on it" (the lane's
Residue): **PLAN-CL-72 deliverable 6** (six deliverables). The lane's other Residue items are owed outside or are in the minors above.
