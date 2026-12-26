# Landing Analysis: PLAN-CL-60 — source intake: external sources

epic: pm-mcp-core-closure
workstream: WS-10
pr: #1263 (part 2 of 2, merged as d2a50ae3a, 2026-12-26) and #1254 (part 1, merged as 2fe268f19, 2026-12-25)

> Landing record for PLAN-CL-60, a `land-spec` run (sender `rb-cl-60-source-intake-external-sources`, message `-001`). The run's message is a lead; what the orchestrator re-read is said below.

## Corroborated against ground truth

- #1254: 26 files, all 10 review threads resolved. #1263: 97 files, all 18 threads resolved. Both: Sonar 0 issues, 0 hotspots, quality gate OK. `total_tokens` is unknown (not a defect). Builds, coverage and failing runs are as the run states them.

## Deliverable Fidelity vs Spec

The run claims 8 of 8; the reading finds four met and four partly met.

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 a rate-limited fetch | met | `StartSources.java:573-576, 643-645, 1098-1104` |
| D2 screened once stored | partly: M1 | `SourceScreening.java:356-386, 425-480` |
| D3 fail closed | met; see M2 | `SourceScreening.java:304-346, 488-492` |
| D4 the end of a claimed lesson | partly: M5, M6 | `LessonClaimEnd.java:86-155, 178-300` |
| D5 the hold on a foreign pull request | partly: M3, M4 | `PullRequestFlags.java`; `InstructionFiles.java` |
| D6 the cleaning of hostile Markdown | partly: M8, minors 1 to 3 | `MarkdownCleaner.java`; `LinkRules.java`; `HostileMarkdownTest` |
| D7 the move of documents | met; see M7 and minor 4 | `MovedDocumentsCompletion.java:195-244` |
| D8 `references.json` in the creating transaction | met | `CreateScopeSequence.java:395`; `ReferencesCreatePort` has no caller left and is gone |

## Parallelization Feedback

- The 100-file limit split the plan in two pull requests; the parts were independent.
- PLAN-CL-13 started after the merge of part 2 and holds all of it.

## Orchestration Notes

- The last commit of #1263, `1d176ce44`, was seen by no review bot. It is correct: the file list with its digests is compared under the write lock before a verdict is written.

## Bookkeeping

- [x] row shipped, `pr`, `landing` and plan id stamped; message archived; pair archived
- [x] `PLAN-CL-112` staged for the majors, `PLAN-CL-113` for what #1267 leaves to this repository
- [x] `epic.md`, `closing-register.md`, charters, resume anchor and view

## Follow-Ups

- M1, M2: **PLAN-CL-112 D1**. M3: **D2**. M4: **D3**. M5 to M7 and minor 4: **D4**. M8 and minors 1 and 2: **D5**.
- In plan-marshall-mcp: the documents intake may be wired now. The reconciler of the lesson claims must wait for both calls of `LessonClaimEnd` (M5, M6). The screening routes wait for PLAN-CL-112, because `accept` gets another parameter.
- **#1267 (`57cfe75f0`, documents only) was compared with the code in the same pass.** Its decisions on `review.propose`, on the source `review` and on the lane signals, and two wrong sentences (the chain of a team key, when a pass counts as reconciled) are PLAN-CL-113. The state `refused` of a registered skill goes to `pm-mcp-core-kit` by message. The relations `status`, `web`, `credentials` and `events` exist in `pm-api`; the text and the enum still differ in others, which is the clients'. PLAN-CL-108, -110, -111 and -13 are adapted.

## Three-Layer Analysis

- **Dispatch:** four read-only sub-agents: D6; D1, D2, D3 and D5; D4, D7 and D8; the comparison of #1267 with the six plans. The orchestrator re-read the code of every major. Nothing is reproduced by a run, except M8 in Python.
- **Verdict:** layer 1: the specification names no way to accept a later diff once the plan exists. Layer 2: nothing missing beyond the majors. Layer 3: no blocker, eight majors.
- **Not read:** the review threads, the library `commonmark`, `ShortLanding`, the inside of `ScopeTransaction`, the assembly's side of the ports.

## Majors

- **M1. A source can enter a plan unscreened** (`CreateScopeSequence.java:274, 370-400`). The gate judges a manifest the caller read before; under the lock only the digests are verified. A source stored, or removed and added again, while the chat is being ended goes into the plan with no verdict, and nothing guards the plan's copy. Older than this plan (PLAN-CL-61), but it breaks the promise of D2.
- **M2. An acceptance is not tied to what was shown** (`SourceScreening.java:330-349`). `accept` takes the id alone, and a source that was removed and added again gets the same id. Model Work 07: "An accept covers exactly the diff shown".
- **M3. Two ways past the hold.** A renamed file is known by its new name alone in all three clients (`GitHubClient.java:1135`, `GitLabClient.java:608`, `ForgejoClient.java:460`), so moving a protected file away is not flagged. A link or submodule `sub/.claude` is listed as that path and matches no pattern.
- **M4. `recheck` finds no acceptance once the plan exists** (`SourceScreening.java:401-405`): it reads the entry, which the creation deletes. It fails closed, so an honest pull request would be held at every launch. The run names it as owed; the Javadoc does not.
- **M5. The recovery releases the lesson of a `landing.files` plan that landed** (`LessonClaimEnd.java:225-300`). Such a plan ends `handed_back` with `no_pr`; Store Schemas 10 names it as the exception.
- **M6. The owed row leaves out half** (`owed-outside.adoc:772`): the call of `ended` after the archive, and that the reconciler must not be registered before `landed` is called.
- **M7. A moved original can be deleted through a directory that became a link** (`MovedDocumentsCompletion.java:361-406`). Rare, and the plan holds the copy; the file in the other place is lost there.
- **M8. The rule `role_override` is quadratic and no size limit stands before it** (`RuleTableStage.java:74-75`). 16,000 line breaks take 3.4 s in Python, and the time grows with the square. The author of an issue, a pull request or a third-party skill can send such a text. In Java not measured.

## Minors

1. `MarkdownCleaner.java:246-268`: the title of a removed reference definition is delivered through its link. PLAN-CL-112 D5.
2. `HtmlTags.java:27`: `<plaintext>` and CDATA in `svg` hide text in a browser that the reader takes as visible. PLAN-CL-112 D5.
3. `<template>`, an unused footnote and bare URLs are delivered without a finding; the screener still sees them.
4. `MovedDocumentsCompletion.java:205`: a move that waits for its entry is not logged, although ADR `core-store/160` says so; no test moves with an epic as target. PLAN-CL-112 D4.
5. After a restart the flagged spans of a source are not known any more; `open` answers `suspicious` without them.
6. A late answer to an old batch marks a replaced source `suspicious` although nobody judged it. Safe, but misleading.
7. After `landed` on a running plan each restart logs `PM_WORKFLOW-105` for the claim; a plan cancelled after its merge names no retired lesson, and the Javadoc of `PlanEndActs` still says it releases every lesson.
8. The report of a withheld or changed text (`StartSources.Stored.cleaning`) is read by nobody and named in no owed row. The bound of a list item, the long URL segment and the table of tunnel hosts have a watch item and no owed row.
9. An identical file the operator puts back between the deletion and the rewrite of the record is deleted at the next start.
10. By design, for the operator: an untracked document that was moved lives in the plan alone, and the cleanup of an old plan deletes it. No text warns of it.

## Claims of the message found wrong

- "All 8 are met": not for D2, D4, D5 and D6 (majors above).
- "Retry, removal and acceptance are audited": only the acceptance is. The specification asks for no more.
- The note on `role_override` does not say that no size limit applies and that a kit skill reaches it too.
