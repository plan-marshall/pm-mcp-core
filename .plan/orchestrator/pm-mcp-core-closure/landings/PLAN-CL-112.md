# Landing Analysis: PLAN-CL-112 — leftovers of the source intake landing

epic: pm-mcp-core-closure
workstream: WS-10
pr: #1277 (merged as 2d3784973, 2026-12-27)

> Landing record for PLAN-CL-112, a `land-spec` run (sender `rb-cl-112-leftovers-of-the-source-intake-landing`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below. Read at `eb6aad3ed`.

## Corroborated against ground truth

- #1277: 79 files, 6 threads: checks green, every review thread resolved, Sonar 0 issues, 0 hotspots, quality gate OK. `total_tokens` is unknown (not a defect). Builds, coverage and failing runs are as the run states them.
- The build of the merge commit on `main` was red (HTTP 429 of Maven Central). Settled: every later build of `main` is green and deployed, `eb6aad3ed` last.

## Deliverable Fidelity vs Spec

The run claims 5 of 5; all five are met. The eight majors of PLAN-CL-60 are closed.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 what enters a plan is what was judged | met | `CreateScopeSequence.java:398-424`; `SourceScreening.java:346-363` |
| D2 a renamed or linked file | met as asked; M1 beside it | `ChangedFile`; the three clients |
| D3 the hold once the plan exists | met | `PlanSourceScreening.java:228-273` |
| D4 what a start leaves behind | met | `LessonClaimEnd`; `MovedDocumentsCompletion` |
| D5 the cleaning | met | `RuleTableStage`; `readsGrowWithTheText` |

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] majors placed, minors dispositioned (Follow-Ups, `closing-register.md`)
- [x] `epic.md`, charters, resume anchor and view

## Follow-Ups

- M1 and minor 2: **PLAN-CL-115 D4**. Minor 1: **PLAN-CL-114 D1**, the record of the landing step.
- M2: `pm-mcp-core-kit` by message; `KitLevelOne` is that epic's.
- Minors 3 to 7: `closing-register.md`. The unstable `GitMetadataJobTest`: **PLAN-CL-113 D7**.

## Three-Layer Analysis

- **Dispatch:** two read-only sub-agents: D1 and D3; D2, D4 and D5. The orchestrator re-read the code of every major. Nothing was reproduced by a run.
- **Verdict:** layer 1 and 2: sound. Layer 3: no blocker, two majors, both older than the plan.
- **Not read:** a live GitLab, the inside of the Markdown library.

## Majors

- **M1. A list GitLab cut reads as complete** (`GitLabClient.java:83, 555`). Only `1000+` counts as cut, while GitLab writes `<n>+` for every overflow by files, lines or bytes. A foreign merge request with more lines than the limit can hide a changed instruction file behind the cut, and the hold does not apply. An empty count, while GitLab still counts, is read as complete too.
- **M2. The schemas of an upstream server's tools are checked for their length alone** (`KitLevelOne.checkTools`). Job Runtime 03 says that they pass stages 1 to 3 in refusing mode; Kits 02 asks for bounds alone. The screener still reads the whole text, so one layer is missing and not the guard.

## Minors

1. `LessonClaimEnd.claimEnd`: a plan that ends before it writes keeps its claim, because the step records no `work_performed`.
2. `SourceScreening.java:528-587`: a flagged source whose `flagged-changes.json` is damaged is shown without its diffs and can be accepted; the creation refuses it.
3. `StartSources` and `DocumentsIntake` replace a manifest they read unverified, so an edit by hand gets a valid digest; the same for `recordMovedDocuments`.
4. `CreateScopeSequence.java:365-421`: the lesson and the base branch come from the request and not from the judged manifest.
5. An aborted creation leaves `plans/<id>/mcp/` behind, and the id stays taken.
6. The Javadoc of `HtmlTags` still claims that no hidden text passes (`<template>`, plain `<svg>` text, `<div hidden>`).
7. A copied file on GitHub counts its unchanged source.

## Claims of the message found wrong

- None. The message names M2 itself.
