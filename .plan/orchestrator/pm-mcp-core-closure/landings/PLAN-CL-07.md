# Landing Analysis: PLAN-CL-07 — The epic's surface check and its acts on an ended epic

epic: pm-mcp-core-closure
workstream: WS-03
pr: #868 (merge commit `900da1fc9`)

> Landing record, written by `analyze` on 2026-12-12 from the inbox message `rb-cl-07-epic-surface-and-ended-acts-001.md`
> (revision 1) after the claims were checked against git, the CI abstraction and the merged code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — the declared surface of a row, `surface_undeclared` | shipped-as-specified | `DeclaredSurface.java` (467 lines, with its own glob matcher), `WorkspaceView.java`; `DeclaredSurfaceTest` (15 test methods by count) with refusal classes and admitted controls |
| D2 — the staging check and its overlap, `surface_overlap` | shipped-modified | `EpicStagingCheck.java`; direct and transitive ordering, shared-file count, population of live rows. The Done-when clause "a candidate checked against a population that holds another epic's row" is **not built** (see L2-1); the landing marks D2 "met" and names no deviation |
| D3 — an ended epic refuses its acts | shipped-modified | `EpicAct`, `EpicActGuard` (`:40-68`), `EpicActGuardTest`. Chat stays offered by the operator's decision (question 1 of the message); the landing says so and reports D3 "not met as written". The leaf agrees the literal D3 is unsatisfiable (L1-1) |
| Build — quality gate, coverage, verify | not shown by reading | the lane's run ids; no run was made here |
| Sonar — 0 open, gate green | not re-verified | the landing claims `0`; the re-read was not repeated for a merged PR whose head the provider no longer answers |

Surface delta (`landing-check`): `unmeasured` (neither side supplied). By the diff of the squash commit: 17 files. Declared but not
touched: `DeclaredSurfaceGenerator.java`, `WorkflowGenerators.java` (the lane did not need them) and
`doc/plans/epic-surface-and-ended-acts.adoc`. Touched but not declared: three ADRs (`workflow-epic/001`, `002`, `003`; each
deliverable demanded one), `model-work/08-epic-coordination.adoc`'s neighbours are as declared, and
`pm-core/.../GateFactsSchemaParityTest.java`, a one-line reindent from the quality gate, in its own commit on the branch.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), by reading only: no build, no test run, no write. The orchestrator
re-read at `900da1fc9`: `EpicStagingCheck.java:70-165`, `EpicStagingCheckTest.java:215-282`, `DeclaredSurface.java:175-256`,
`EpicActGuard.java:40-70`, `EpicActGuardTest.java:110-118`, the test-method counts of the three test classes, the
`PM-WATCH-DISP-16` entries in `doc/implementation-watch/model-work.adoc` and ADR 002/003. Points not re-read are unverified leads.

- **Dispatch:** one read-only leaf per landing — reason: the glob matcher, the ordering graph and the guard are read for invariants.
- **Verdict:** layer 1 findings (1 major, 3 minor); layer 2 findings (1 major, 4 minor); layer 3 findings (1 major, minors).

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L1-1 (major) | The spec's D3 contradicts itself: the closed list names Chat as read-only, the Done-when says "every act of the closed list refused" | checked | confirms | `state-catalogue.adoc:89` and `runtime-model/01:296` say chat is offered on an ended plan or epic; the operator's decision is the only consistent reading |
| L1-2 | The cited Model Work section lists no Chat; `EpicAct` adds `CHAT` and splits `SETTINGS` from `AUTOMATIC_SWITCH` | checked | refutes | `08-epic-coordination.adoc:212-227` — the enum is not a one-to-one transcription |
| L1-3 | The specification refuses every act on an ended epic | checked | refutes | only "automatic on/off and overlap" is stated refused (`08:222`); the rule for next plan, decompose again, review, archive and cancel comes from the plan's own text |
| L1-4 | HYPOTHESIS: the refusal code on an ended epic is `act_not_available` ("confirmed" by the landing) | checked | refutes | `hypermedia-format/01:274` covers "a link of a state left meanwhile"; an ended plan has its own code `plan_ended` (`runtime-model/01:254`); no code is named for an ended epic. An analogy, not a stated rule; nothing returns the code yet |
| L1-5 | The machine scope's terminal reason is readable (`WorkflowStatus.terminalReason`; `TERMINAL_REASONS`) | checked | confirms | `WorkflowStatus.java:131`; the guard still takes a raw `@Nullable String` |
| L1-6 | `EpicQueueRow.Status` has 16 values, `LIVE` is staged, running, pausing, paused, handed_back, parked | checked | confirms | `EpicQueueRow.java:201-231` |

**Layer 1 verdict:** findings — 1 major (a spec self-contradiction, settled by the operator's decision), 1 refuting premise, 1 refuting hypothesis. Verdict persistence is skipped: the spec moves to `plans/archive/` in this act.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1 | `DeclaredSurface.java:63-257` | `DeclaredSurfaceTest.java:175-262` (each refusal asserts code, entry and an admitted control) | none | checked |
| D2 | `EpicStagingCheck.java:74-100` | `EpicStagingCheckTest.java:163-211` (direct, transitive and reverse ordering fail without transitivity) | foreign-epic population test absent | partly checked |
| D3 | `EpicActGuard.java:43-68` | `EpicActGuardTest.java:63-118` | none | checked |

- **L2-1 (major):** the D2 Done-when asks for a test in which the population holds another epic's row. It is not built:
  `EpicQueueRow` carries no epic id, so the check cannot recognise a foreign row, and `EpicStagingCheckTest.java:218-244` hands in
  only terminal and transferred rows of the same epic. The class and ADR 002 move the boundary to the caller. The landing does not
  report this clause as unmet, while it does so for D3.
- **L2-2 (minor):** the landing's test counts (D1 19, D2 15, D3 8) are not borne out: the merged classes hold 15, 13 and 7 test
  methods (18 for D1 counting the four invocations of the parameterised `outside`).
- **L2-3 (minor):** ADR 002 says `PM-WATCH-DISP-16` was "deleted when this guard landed" (`002:49`), but the merged watch file keeps
  it (`model-work.adoc:701`), rewritten to its start-time remainder. The ADR is stale against the landed watch edit.
- **L2-4 (minor):** ADR 003 is titled "an ended epic refuses every act" and its Alternatives text says the same (`003:1`, `:38`), but
  its Decision keeps chat offered; the file name and the Traceability link carry "every-act".
- **L2-5 (minor):** the spec's Expected Surface listed `DeclaredSurfaceGenerator` and `WorkflowGenerators`; neither was built, the
  lane says they were not needed. `DeclaredSurfaceTest` then uses literal paths and module ids with no generator and no remark that
  they are the contract (R20, borderline).

**Layer 2 verdict:** findings — 1 major, 4 minor.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `EpicStagingCheck.java:84-86` | any other live row whose surface became undeclarable at the current `HEAD` (its directory deleted, its glob matching nothing, its module gone) | the candidate is refused `surface_undeclared` naming that member and the loop returns at once; no row can be staged until the member is repaired, whatever the candidate's own surface. This is the hazard `PM-WATCH-DISP-16` records ("one unrelated indeterminate member blocked every candidate"); ADR 002 states it must not happen, and `EpicStagingCheckTest.java:266-280` enshrines the behaviour. Other overlaps are not reported once the first member ends the scan | **major** |
| L3-2 | `EpicStagingCheck.java:159` | `Refused.paths` is `Set.copyOf(...)`, its Javadoc says "sorted" (`:150`) | iteration order of an operator-visible refusal is unstable; tests compare with `Set.equals` and cannot see it | minor |
| L3-3 | `EpicStagingCheck.java:123-136` | prerequisites A→B and B→A, or a row listing itself | `ordered` terminates through `visited`, but a cyclic pair counts as ordered both ways, so an overlap between them is admitted although neither can start; no cycle test | minor |
| L3-4 | `DeclaredSurface.java:230-254` | entry `src\main\X.java` beside a tracked `src/main/X.java`; control characters and NUL | only a leading `\` and a drive letter are refused (re-read: confirmed at `:253-255`); the entry has no `/`, so its parent is the root, which always counts as tracked, and it is admitted as an untracked path that overlaps nothing | minor |
| L3-5 | `DeclaredSurface.java:179` | a tracked path such as `pages/[id].tsx` | `isGlob` runs before the tracked check, `[id]` is read as a class, nothing matches and the entry is refused `surface_undeclared`; such a path cannot be declared literally | minor |
| L3-6 | `DeclaredSurface.java:350-368` | `a**/b`; `a[!b]c` | `**/` starts a segment run at any earlier position and a negated class matches `/`, so the glob departs from the shell and gitignore forms the guide describes; `{a,b}` is literal. The matcher is linear (`O(tokens × path)`), the "linear-time" claim holds | minor |
| L3-7 | `EpicActGuard.java:43-50`; `EpicActGuardTest.java:114-115` | a new read-only act, or a flag/set mismatch | `EpicAct.readOnly` is never read by the guard; the test hard-codes `remove(CHAT)` instead of deriving it from the flag. Two sources of truth | minor |
| L3-8 | `EpicActGuard.java:65-68` | a blank or unknown machine terminal reason; a header `ACTIVE` with machine reason `cancelled` | any non-null reason reads as ended (documented fail-closed); no test covers `completed`, `cancelled`, blank or unknown | minor |
| L3-9 | `EpicActGuardTest.java:63-81` | a failing loop assertion | one message for every act, so a failure does not name the act | minor |
| L3-10 | `DeclaredSurface.java:457`, `EpicStagingCheck.java:164` | `Undeclared` carries its refusal as an open string; `recovery()` maps every non-overlap code to the undeclared recovery | a design nit | nit |

**Layer 3 not shown by reading:** the lane's failing and mutation runs, `verify` / `-Ppre-commit` / `-Pcoverage` results, the Sonar
`0`, the assertion-message scan's own run, behaviour on a large tracked set (`WorkspaceView.hasTrackedDirectory` and `filesUnder`
are `O(N)` scans), and the cancel-or-archive-while-archiving outcome (no caller exists yet).

**Layer 3 verdict:** findings — 1 major, 8 minor, 1 nit; not shown by reading — 1.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | `@NullMarked`; Optional only as return; `@UtilityClass` for a static class; `@Builder` on 4+ components | conforms | `package-info.java:11`; `DeclaredSurface.normalize` returns `Optional`; the new records have 1–3 components |
| CLAUDE.md § Code Standards | no generic catch or throw | conforms | the only catch is `IllegalArgumentException` (`DeclaredSurface.java:191`) |
| CLAUDE.md § Dependency Rules | `pm-workflow` depends on `pm-core` alone; no pom edit | conforms | no `pom.xml` in the diff |
| CLAUDE.md § Code Standards | every public type documented, Javadoc standard | deviates | `DeclaredSurface.resolve` and `offers` carry no summary sentence; `Refused.paths` says "sorted" and is not |
| CLAUDE.md § Code Standards | test data from generators; literal only where it is the contract | deviates | `DeclaredSurfaceTest` uses no generator and says nothing about its literals (L2-5) |
| CLAUDE.md § Code Standards | EasyMock, no new fake; assertion messages 20–60 | conforms | no double added; the shortest message is 23 characters; the scan's own run is not shown |
| standing rules R10, R15 | tests fail first; completeness test derived from the enum at run time | not shown by reading | the run ids need a build; the expected set is derived from `EnumSet.allOf`, the chat exemption is hard-coded (L3-7) |

## Minors kept here (no deliverable)

L1-2 to L1-6, L2-2 to L2-5, L3-2 to L3-10. Per the `default` plan profile minors stay in this record. The two majors, L2-1 and
L3-1, are reported to the operator and entered as one Open Defect; no fix plan is staged without the operator's word.

## Metrics and Anomalies

- Tokens: `unknown` (unobserved, not zero). Model `deepseek-v4.1-flash/high` on `opencode`; `plugin_version` `unknown`; `complete: false` on those two keys.
- Self-review was `clear` after three rounds; CodeRabbit reviewed head `18a3da6f8` and its four findings were handled; Sourcery refused (monthly quota). The merge head `ae62811b6` ran the gate.
- The lane asked the operator one question (chat on an ended epic) and the answer changed D3's reading.

## Routing and Merge Behavior

- Review: `review-gate --pr-number 868` at 2026-12-12: 0 unresolved threads, 0 body findings, `merge_allowed: true` — equal to the landing. `review_body_findings_handled` **not re-verified**.
- CI/merge: `ci pr view` reads `merged`; `900da1fc9` is on `origin/main`.
- Sonar: the landing claims `0`; **not re-verified**.
- Collision: none reported. PLAN-CL-08, -09, -10 and -11 call these classes and edit the same shared guide and specification files.

## Reconciliation Actions

- [x] row `status` → `shipped`
- [x] row `pr` stamped `868`
- [x] row `landing` stamped `landings/PLAN-CL-07.md`
- [x] row `plan_marshall_plan_id` stamped from the sender `rb-cl-07-epic-surface-and-ended-acts`
- [x] epic.md: an Open Defect for L2-1 and L3-1; recurrence recorded on the `unknown`-keys watch
- [x] resume anchor and `queue-view.md` updated at the end of the pass

## Follow-Ups

- PLAN-CL-08 (admission, shared-file count), PLAN-CL-10 (decompose) and PLAN-CL-11 call `EpicStagingCheck`; L3-1 reaches them. The operator decides whether a fix plan is staged or the first of those plans takes it.
- The owed-outside items the lane lists (the assembly's `WorkspaceView`, the route and refusal registrations, the `pm-mcp-clients` error-table entries) are PLAN-CL-01's to collect.
- No spec is staged or edited by this landing.
