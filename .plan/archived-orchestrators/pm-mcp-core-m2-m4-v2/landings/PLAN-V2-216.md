# Landing Analysis: PLAN-V2-216 — The closeout of the runtime job package (the JobLog statements and the entry-form plan id)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
pr: #684 (squash-merged as `3c3706ad`, runbook lane, plan `rb-v2-216-job-package-closeout`)

> Landing record for one shipped plan, written by the `analyze` verb on 2026-11-30 (fifty-seventh run) after the claims of the inbox message `rb-v2-216-job-package-closeout-001.md` were checked against git, the pull request and the code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. The `JobLog` statements say what the code does (a) to (d) | shipped-as-specified | `git show 3c3706ad`: `JobLog.java` changes only the two Javadoc blocks (`:219-228`, `:249-256`), no statement or signature; `runtime-job.adoc` carries the TRUNCATED mid-read cases and the limit; `JobLogTest` adds `secondSizeBelowTheFirstIsTruncated` and `logBackAtTheFirstLengthIsComplete`; the sweep of `WorkerActivityPump.java` and ADR `runtime-worker/014` found no repeat (D1(d)) |
| 2. The entry-form plan id and the question reader, operator answer A | shipped-as-specified | `LockKey.scopeIdentifier` (`LockKey.java:405-417`) refuses exactly the entry form for `plan`, `epic`, `mailbox`; `onboardingEntry` keeps `identifier` (`:176-181`); `QuestionLogRecordReader.resolve` parses the entry before the plan and epic scopes (`:175-196`); `LockKeyTest.entryFormIsReservedForAnEntry`, the two reader tests with a plan and an epic directory; spec rows, `core-store.adoc`, `runtime-question.adoc`, ADR `runtime-question/001` (stamp) and the new ADR `core-store/092` |
| Done-when (3) gates and Sonar | shipped-as-specified | the lane's pre-commit and verify jobs and CI at the head; Sonar read by this analysis (below) |

The 13 changed files of the squash commit are all in the spec's Expected Surface; no file is unexplained.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only: no build, no test run, no write. The orchestrator re-read at their lines the points recorded here as `checked`: `LockKey.java:176-181, 405-417`; `QuestionLogRecordReader.java:92-95, 175-196`; the six grammar copies (`ActivityJournal.java:61`, `QueueTaskRecord.java:201`, `JobRecord.java:122`, `WorkflowStatus.java:113`, `WorkerState.java:91`, `PendingEntryRecord.java:70`); `PmExecLauncher.java:249`; `LockKeyTest.java:61, 410-423`; ADR 092 `:44-58`; `JobLog.java:215-230, 246-278`; `OutcomeDerivation.java:115-117`; `JobRecordStore.java:167-168`; `ProjectResolver.java:67`. Not re-read, so leads only: the content the `logBackAtTheFirstLengthIsComplete` mock returns, `SettlementStep.java:249` and the legacy-directory enumeration.

- **Dispatch:** one read-only leaf per landing — reason: the depth rule reads merged code in two modules and 13 files, and one landing's read does not share context with another's.
- **Verdict:** layer 1 findings (one minor); layer 2 findings (two minor, one info); layer 3 findings (four minor, no defect of behaviour); no blocker.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The spec, the ADR 001 stamp and the guide agree with the code on the entry-first order; the plan_id/epic_id/plan_slug rows and the phase-workflows refusal state the reservation with resolving anchors | checked | confirms | `identifiers/01-general-rules-and-registry.adoc:40`, `runtime-question/001:6-9` (leaf; the code half re-read at `QuestionLogRecordReader.java:175-196`) |
| L1-2 | The spec's three hypotheses: row 5 asks no identity check; `JobRecordStore`'s two call sites receive the refusal as `IllegalArgumentException`; the plan-id derivation lives outside this repository | checked | confirms | `OutcomeDerivation.java:115-117`, `JobRecordStore.java:167-168`, `ProjectResolver.java:67` (all re-read by the orchestrator) |
| L1-3 | The assembly's owed refusal is recorded only in the commit body: no watch, work package or traceability row names it, while the spec rows now say a derived plan_id of that form is refused | checked | confirms | ADR 092 `:48-50` (owner-register E31 now carries it; the repository's own record is deliverable 1(d) of PLAN-V2-236) |

**Layer 1 verdict:** findings — 1 (minor).

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `JobLog.java:219-228, 249-256` (comment-only) | `secondSizeBelowTheFirstIsTruncated` fails if the second guard (`:267-269`) is removed; `logBackAtTheFirstLengthIsComplete` pins the size comparison only (its "changed content" is not modelled: the mock returns random letters nothing compares) | none; lane claim "production code byte-identical" borne out | checked |
| 2 | `LockKey.java:405-417`, `QuestionLogRecordReader.java:175-196` | `entryFormIsReservedForAnEntry` (three `assertThrows` fail on the old code), the plan-directory and epic-directory reader tests (old code answered `Unreadable ... is not in the log`) | none; the lane's cited failing run ids were not read | checked |

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L2-1 | The refusal test draws one value, `"ent-" + "%08x"` (8 digits): no test pins 32 digits refused, or 7 and 33 digits and a non-hex tail accepted, so the rejected wider variant (every `ent-` prefix) would pass it; no test calls `JournalScope.plan` or `epic` with an entry-form id | checked | refutes | `LockKeyTest.java:61, 410-423` (re-read) |
| L2-2 | `PmExecLauncher.java:249` says "a cut of the log is caught by the length check of `JobLog`", the same family as the over-claim the plan corrected; it was not in the plan's sweep | checked | refutes | `PmExecLauncher.java:249` (re-read) |
| L2-3 | ADR 092's Source section deviates from `doc/adr/template.adoc` (a `.plan/orchestrator/...` path in code font, no pull request or work package link) | checked | refutes | ADR 092 `:52-58` (re-read) |

**Layer 2 verdict:** findings — 3 (minor, minor, info).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ActivityJournal.java:61`, `QueueTaskRecord.java:201`, `JobRecord.java:122`, `WorkflowStatus.java:113`, `WorkerState.java:91`, `PendingEntryRecord.java:70` | a record carrying an entry-form plan or epic id | the reservation holds only at `LockKey.plan/epic/mailbox`: six other copies of the grammar decode such a record and the `IllegalArgumentException` comes later, at the lock-key step; ADR 092's "no plan can be created in this repository that the question reader cannot reach" overclaims by that margin (the reader itself is unaffected: the entry wins) | minor |
| L3-2 | `QuestionLogRecordReader.java:92-95` | n/a (comment) | the Javadoc of `requireProjectId` says `LockKey.workspace` is "the one owner of the identifier rule of a project, plan and epic"; plan and epic now carry the entry-form refusal | minor |
| L3-3 | `JobLog.java:249-256` | n/a (comment) | "a shrink is therefore TRUNCATED only when a read returned fewer bytes ... or the second size was below the first" omits the first guard (`size < observedLength`, `:263-265`) in the package-private Javadoc; "the bytes the reads returned against that length" is exact for the uncapped read only (the capped read compares with the head bound, the tail and the probe byte). The limit statement itself is right: the read asks for exactly `size` bytes | minor |
| L3-4 | `LockKey.java:414` | any refused id | the message reads "not a planId" / "not a epicId" (parameter name interpolated); cosmetic | info |

**Layer 3 not shown by reading:** (a) L3-5: a legacy record stored with an entry-form PLAN or EPIC scope would throw `IllegalArgumentException` at `SettlementStep.java:249` (and `SubprocessJobRunner`) inside the settlement transaction; nothing in this repository creates such a scope (the assembly owes the refusal) and legacy data is pre-1.0 with no shim by policy — not re-read, a lead. (b) Whether a legacy `plans/ent-<hex>` or `epics/ent-<hex>` directory makes an enumeration in the assembly throw (`JournalRollForwardStep.Scopes` is implemented outside this repository). (c) Whether the cited failing runs fail as stated; only a run shows it.

**Layer 3 verdict:** findings — 4 (three minor, one info); no blocker, no defect of behaviour; not shown by reading — 2.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | no catch or throw of generic `Exception`/`RuntimeException`; `Optional` only as a return; `@NullMarked`; no logging added | conforms | `LockKey.java:411-414` throws `IllegalArgumentException` only; the reader keeps its existing catch (leaf) |
| CLAUDE.md § Code Standards | JUnit 5, `@DisplayName`, EasyMock only, no AAA comments, assertion messages of 20 to 60 characters, data from `Generators` | conforms | the new tests, messages counted by the leaf; literals (`10L`, `7L`) carry a one-line contract comment |
| CLAUDE.md § Code Standards | compiler `failOnWarning`, no deprecation | not_shown_by_reading | no build run; CI green at the head is the lane's and CI's claim |
| `doc/adr/template.adoc` | Source as links (pull request, work package, specification sections) | deviates | ADR 092 `:52-58` (L2-3) |
| CLAUDE.md § Module Documentation | relative links resolve | conforms | the leaf followed the links from the two specification files, `runtime-job.adoc`, `core-store.adoc` and ADR 001 to ADR 092; one inserted line of `core-store.adoc` near `:1830` is about 126 characters (style only) |

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none; recorded as unobserved, never as zero — owner-register E27).
- Duration: the lane's CodeRabbit and Sourcery triggers began at 12:03Z and the review ran at 16:51Z; the Sonar comment is stamped 17:58Z. The wall time is not otherwise recorded.
- Anomalies: (1) the landing says "merge `007aa036`"; that is the pull request's head, the squash commit on `main` is `3c3706ad` (this analysis stamped the latter). (2) The executor skew at start (0.1.2183 against the lane's 0.1.2209), answered by the operator ("is regenerated"), re-run `match`. (3) Both reviewers were rate-limited for about four hours; CodeRabbit reviewed once, at `2a02a708`. (4) Three lane deviations the landing reports honestly: shell `ls`/pipes for directory listing, the D2 failing run taken at `8d96abc8` with production code byte-identical to `0a47c6ca` (empty `git diff --stat`) instead of a detached base worktree, and quality-gate rewrites of seven files outside the plan on an old base, reverted by hand and not shipped.

## Routing and Merge Behavior

- Review: re-read by `runbook_lane review-gate --pr-number 684`: `unresolved_review_threads: 0` (landing 0, same), `review_body_findings_total: 1` (landing 1, same: CodeRabbit outside-diff 1). `review_body_findings_handled`: the gate reads 0 because it sees no disposition; the progress file still carries the line `finding: coderabbit outside-diff outside-diff-1 — 72da03da`, so the landing's 1 is re-verified from the run's own `finding:` line, and the fix is on `main` (`pm-core/doc/developer/core-store.adoc:3079-3083` now states the entry wins and no plan or epic can shadow it). Sourcery: no review on its account budget, then an `Approved` body at 16:53Z (optional, non-gating).
- CI/merge: PR #684 `state: merged`, `merge_commit_sha 3c3706ad6d0350a0de811172c87d97fa0122d4bd`, head branch `fix/v2-216-job-package-closeout`, on `origin/main` before the ledger lands #686 and #687.
- Sonar: the landing's `sonar_open_new_issues=0` agrees with the SonarQube Cloud comment on the pull request: Quality Gate passed, 0 new issues, 0 accepted, 0 security hotspots, 100.0% coverage on new code, 0.0% duplication. The `open_issue_rules` the landing names is `none`.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped `#684`
- [x] row `landing` stamped `landings/PLAN-V2-216.md`
- [x] row `plan_marshall_plan_id` stamped `rb-v2-216-job-package-closeout` (the sender, as the rows of 147 and 227)
- [x] epic.md: Open Defect for the incomplete landing, queue annotation for PLAN-V2-236, the Decisions line; owner-register E31 for the assembly's owed refusal
- [x] resume anchor updated, `queue-view.md` regenerated
- [x] message `rb-v2-216-job-package-closeout-001.md` archived, then the pair of PLAN-V2-216 archived

## Follow-Ups

- Layer 1 L1-3, layer 2 L2-1 to L2-3 and layer 3 L3-1 to L3-4, with the lane's own residue (the `JobLogTest` detail-message wording): staged as **PLAN-V2-236** (WS-11, three deliverables, one ask-at-refine: do the six grammar copies apply the reservation (A) or does the text state where it holds (B), recommendation B, confidence 60).
- Owed outside this repository: the assembly's plan-id derivation refuses an entry-form id as it refuses `baseline-` (owner-register E31); the legacy-data reading of L3-5 stays a lead.
- Reported to the operator at once: the layer-3 findings above (none is a behaviour defect).
