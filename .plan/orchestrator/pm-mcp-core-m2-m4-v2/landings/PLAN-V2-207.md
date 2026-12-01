# Landing Analysis: PLAN-V2-207 — The landing message of `finalize.land-main` from the bound subject

epic: pm-mcp-core-m2-m4-v2
workstream: WS-01
pr: #688 (squash-merged as `aae07cfa`, runbook lane, plan `rb-v2-207-landing-main-message-from-the-bound-subject`)

> Landing record for one shipped plan, written by the `analyze` verb on 2026-12-01 (sixtieth run) after the claims of the inbox message `rb-v2-207-landing-main-message-from-the-bound-subject-001.md` were checked against git, the pull request and the code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. The call site reads the bound subject (subject first line, server sections as the body after one blank line; `Params` without `prTitle`; the other call sites unchanged) | shipped-as-specified, with a hook the spec did not name (L1-2) | `GitResolveMessagePrimitive.java:122-129` (`stepOrFallback` routes a bound message through `callSite.withBoundMessage`), `:203-215` (`FINALIZE_LAND_MAIN` composes `message.stripTrailing() + "\n\n" + body`), the default hook returns `Optional.of(message)` for the other eight call sites (re-read) |
| 2. The developer documentation (the bound `message`, the optional `body`, ADR, Traceability) | shipped-as-specified, partly: the developer document's "Decisions" list omits the new ADR and its Testing entry is not updated (L2-7) | `provider-git-primitive.adoc`, new ADR `provider-git-primitive/013` (next free number, unique), `doc/Traceability.adoc:908-932` (`Verified by` gains `GitResolveMessagePrimitiveCallSiteTest`, `Documentation` gains ADR 013) |
| Done-when "Companion: grep the assembly" | met as the stated obligation only; the grep was not run (the lane's boundary rule), and the spec's own claim label records it as unverifiable | the PR and the narrative state it; owner-register E32 now records it |
| Done-when "fails at `90505ad2`" | met at `3e281ff6` (the base, same pre-fix code), not at the literal sha: a reported deviation | the narrative; the red job logs were not read |
| Done-when (gates, Sonar) | shipped-as-specified | the lane's `verify` heads; Sonar read by this analysis (below) |

The 6 changed files of the squash commit: five are explained by D1 or D2; `pm-runtime/.../icon/IconStoreTest.java` (3 lines) is a pre-commit OpenRewrite rewrite (a fully-qualified `org.junit.jupiter.api.Assumptions` made an import) of a file that arrived with `main` (`e9540494`), committed on its own as `cd92892c` (the gate-rewrite rule); no deliverable owns it and it has no behaviour effect. The new ADR is not in the spec's Expected Surface but is required by R06.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only: no build, no test run, no write. The orchestrator re-read at their lines the points recorded here as `checked` and decisive: `GitResolveMessagePrimitive.java:118-150, 196-218` (`stepOrFallback`, `ready`, `needsInteractive`, `FINALIZE_LAND_MAIN` and its hook), `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc:271, 303` (the two contradicting sentences), and the merge commit's single parent. Not re-read, so leads only: the test file's assertions and counts, ADR 013's Consequences text, the developer document's list and Testing entry, `Traceability.adoc:908-932`, the merge commit `ad00d99d` of the narrative's anomaly, and the validator's `commit.body-separation` and 2000-code-point limit.

- **Dispatch:** one read-only leaf per landing — reason: the depth rule reads one production class, its tests and four documents, and one landing's read does not share context with another's.
- **Verdict:** layer 1 findings (three minor, one not shown by reading); layer 2 findings (six minor, three info); layer 3 findings (two minor, one not shown by reading); no blocker, no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | Before the merge `FINALIZE_LAND_MAIN` built its message from `prTitle`; the spec's `:194-205` is +4 lines at the base; after it `Params` has no `prTitle` component and at `8f780970` the word occurs only in ADR 013 | checked | confirms | `GitResolveMessagePrimitive.java:203-215` (diff `-` lines, leaf) |
| L1-2 | The spec says the call site reads the bound message "under `step_or_fallback` the same way every bound message is read" and "changes the call site only": the old `stepOrFallback` returned the bound message BEFORE consulting the call site, so a call-site-only change would have dropped the body whenever a subject was bound; the landing added the `withBoundMessage` hook for all nine call sites and changed `stepOrFallback`. The hook is identical for the other eight (the default returns `Optional.of(message)`) but exceeds "the call site only" | checked | refutes | `GitResolveMessagePrimitive.java:122-129` (re-read) |
| L1-3 | `doc/specification/workflow-dsl/06-reusable-sub-workflows.adoc:303` still ends "No call site in the table binds `message` or `files`" while `:271` says only `finalize.land-main` binds it: `main` carries a self-contradicting statement the primitive now implements; the lane recorded it as residue and did not edit it | checked | refutes | `06-reusable-sub-workflows.adoc:271, 303` (re-read) |
| L1-4 | The R11 number holds: `001` to `012` exist at the base, `013` is the next free and the only one at `origin/main`; the ADR's relative links and anchors resolve | checked | confirms | the ADR directory (leaf) |
| L1-5 | The Done-when "Companion: grep the assembly" is unmet (the lane skipped it by its boundary rule); whether `plan-marshall-mcp` binds `prTitle` is not shown by reading this repository, and an assembly built against this `SNAPSHOT` with `prTitle` does not compile | not_shown_by_reading | none | spec D2; the narrative |
| L1-6 | The "fails at `90505ad2`" clauses were proven at `3e281ff6`, not at the literal sha; by reading, the base code does build the subject from `prTitle`, so the substance holds | not_shown_by_reading | none | the narrative; the red job logs were not read |

**Layer 1 verdict:** findings — 3 (minor L1-2, minor L1-3, minor L1-5 as not shown) with confirmations; the spec's claim verdicts stand as persisted, nothing downgraded and no `set-verdict` call owed.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `GitResolveMessagePrimitive.java:122-129, 203-215` | `fixedMessage(FINALIZE_LAND_MAIN)` asserts the exact `subject + "\n\n" + body` and fails on the old code (it returned the bound message alone); `noPullRequestTitle` fails on the old record; `subjectWithTrailingLineFeed` fails without `stripTrailing` (the validator refuses `\n\n\n`); `boundMessageWins` exercises one other call site (`LAND_SETUP` plus a body) | the IconStoreTest rewrite above | checked |
| 2 | ADR 013, `provider-git-primitive.adoc`, `Traceability.adoc` | none (documents) | none | checked |

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L2-1 | `landMainWithoutSubject` and `refusedBoundSubject` assert only `NEEDS_INTERACTIVE` and an empty fact map: `Outcome` carries no reason, so the spec's "names the call site" and "refusal asserted by reason, not by type" cannot be met; an absent subject and a validator-refused subject are indistinguishable, and both tests would also pass on the old code | checked | refutes | `GitResolveMessagePrimitiveCallSiteTest.java:118-136` (leaf; not re-read) |
| L2-2 | No test pins the composed-message refusal, the new failure surface: a body that starts with a line break (`subj\n\n\nbody` is `commit.body-separation`), a body with a `Co-Authored-By:` line, a composition over 2000 code points, an empty-string body, CRLF subjects; the only refusal test varies the subject | checked | refutes | `GitResolveMessagePrimitiveCallSiteTest.java:118-136` (leaf) |
| L2-3 | `noPullRequestTitle` pins the ordered list of 13 `Params` components: any legitimate new component, or a reorder, fails it; its comment "a title input under any name fails here" overstates it | checked | refutes | `:138-148` (leaf) |
| L2-4 | ADR 013 Consequences says the test pins "the body-append of no other call site" while only `boundMessageWins` exercises one other call site, and says the closed `Params` list holds no title while `Params` still has the deliverable `title` component | checked | refutes | ADR 013 `:52-58` (leaf) |
| L2-5 | The narrative's "origin/main was merged into the branch (`cd92892c`)" is wrong: `cd92892c` is the one-file `IconStoreTest` rewrite and the merge commit is `ad00d99d` (parents `a61f5a56`, `e9540494`); its "repo-wide search finds `prTitle` only in the test's contract literal" is wrong too: the test has no such literal (it checks a component list) and four occurrences remain in ADR 013 prose; the Traceability claim is right | checked | refutes | `Traceability.adoc:908-932` (leaf) |
| L2-6 | The `IconStoreTest` hunk and the new ADR are explained (a gate rewrite committed on its own; R06) | checked | confirms | `IconStoreTest.java:432` (leaf) |
| L2-7 | D2 is incomplete in the developer document: the "Specification Tracing, Decisions" list ends at ADR 012 (and `workflow-verify` 043) and omits ADR 013 (only an inline link at the `step_or_fallback` paragraph), and the Testing entry for `GitResolveMessagePrimitiveCallSiteTest` still describes the old coverage | checked | refutes | `provider-git-primitive.adoc:430` (leaf) |
| L2-8 | The red runs, the scratch-mutation job logs, the test counts (13,298 and 6,759) and the green builds cannot be shown by reading; the code is consistent with them | not_shown_by_reading | none | the narrative |

**Layer 2 verdict:** findings — 8 (six minor: L2-1 to L2-5, L2-7; one info L2-6; one not shown L2-8).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `GitResolveMessagePrimitive.java:211-215` | `message="feat: x"`, `body="\nmore"` composes `feat: x\n\n\nmore` | the subject's trailing line break is stripped and the body's leading one is not: the validator refuses the composition as `commit.body-separation` and every landing whose server sections start with a line break goes to `NEEDS_INTERACTIVE` silently; `body=""` composes `feat: x\n\n` (valid, harmless: `withTrailer` strips it) and `body="   "` composes a valid message; a CRLF bound message plus a body gives mixed line endings (`CommitMessages` says messages are delimited by line feeds) | minor |
| L3-2 | `GitResolveMessagePrimitive.java:142-150` | a subject of 80 characters and a body of 1,950 characters | `NEEDS_INTERACTIVE` conflates three causes: no subject bound (a lane fault), a refused subject, a refused server body (a leading line break, a `Co-Authored-By:` line, or a composition over 2,000 code points); the outcome carries no reason, so the composing task and the operator cannot tell a server-side body fault from a lane fault; whether the real server sections exceed about 1,900 characters is not shown by reading (their content is defined outside this repository) | minor (not shown by reading as an effect) |
| L3-3 | `GitResolveMessagePrimitive.java:199-202, 214` | `message="feat: x\n"` with `body == null` | returned unstripped (`stripTrailing` runs only on the body branch), harmless because `withTrailer` strips again; the Javadoc statements ("subject as the first line, body after one blank line", "the eight other call sites keep precedence byte for byte", "read only under `step_or_fallback`", "no subject goes to the composing task") are otherwise true of the code | info |
| L3-4 | `GitResolveMessagePrimitive.java:142-147` | a `Co-Authored-By:` line, a NUL, ESC or C1 control, a lone surrogate, a blank message or more than 2,000 code points in the body | all end as `NEEDS_INTERACTIVE` with an empty fact map; a leading dash or `--` cannot occur (the header regex needs a letter-only type); the class builds no command line and no path, so no injection or path-handling defect | info |

**Layer 3 verdict:** findings — 4 (two minor, two info); no blocker, no major, no defect of behaviour a landing can fail on today except the silent `NEEDS_INTERACTIVE` of a body that starts with a line break (L3-1); not shown by reading — 1 (the real server sections' length, L3-2).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | `Optional` only as a return, `@Nullable` for absent parameters and components; no generic exception; no logging added | conforms | `GitResolveMessagePrimitive.java:122-129, 211-215`; `Params` keeps 13 components with `@Builder` (leaf) |
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters; JUnit 5; data from generators; a literal only where it is the contract | conforms | the new messages are 40 to 50 characters; the `\n\n` and component-name literals carry comments (leaf) |
| CLAUDE.md and R11 | one ADR per decision, numbered per directory, linked from Traceability | conforms | ADR 013 follows 012, unique at `origin/main`, linked from `Traceability.adoc` and the developer document |
| R06 | the developer documentation of the changed package, one ADR | deviates | the "Decisions" list omits ADR 013 and the Testing entry is not updated (L2-7) |
| Gate rewrites in their own commit | a file the pre-commit gate rewrites outside the plan's scope goes in its own commit | conforms | `cd92892c` is a single-file chore commit |
| Spec Done-when | companion grep | not_shown_by_reading | L1-5 |

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none; recorded as unobserved, never as zero — owner-register E27). `plugin_version` is `unknown` too.
- Harness and model: `opencode`, `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2216`.
- Duration: the merge is at 06:26:54Z; the base moved six commits before the enqueue and `origin/main` was merged into the branch (`ad00d99d`); the run's wall time is not recorded.
- Anomalies: (1) the narrative's two inaccuracies of L2-5. (2) The "fails at `90505ad2`" evidence was taken at `3e281ff6` (L1-6). (3) The companion grep was skipped by the lane's boundary rule (L1-5). (4) The unexplained `IconStoreTest` file is a gate rewrite committed on its own. (5) Of the five Sourcery threads two were answered (the companion change is owed outside this checkout; the rollout order is the companion obligation) and three were fixed (`cc99e7be`, `7e34c5b8`, `da592c7d`); the one CodeRabbit finding, on a subject ending in a line feed, was confirmed against `RULE_BODY_SEPARATION` and fixed in `a61f5a56` with `stripTrailing`; all six threads are resolved.

## Routing and Merge Behavior

- Review (re-read 2026-12-01 07:22Z by `runbook_lane review-gate --pr-number 688`): `unresolved_review_threads: 0` (landing 0, same), `review_body_findings_total: 0` (landing 0, same), `merge_allowed: true`, `reason: all_handled`. No difference to classify.
- CI/merge: PR #688 `state: merged`, `merge_commit_sha aae07cfa19df7318a908d27bb981a3cba4aa165b` (a single parent, `e9540494`), head branch `fix/v2-207-landing-main-message-from-the-bound-subject`, base `main`; commit date 06:26:54Z; on `origin/main` before the ledger land #694.
- Sonar (re-read by plain HTTP, `pullRequest=688`): `0` open issues and `0` hotspots; the landing's `sonar_open_new_issues=0` agrees.
- Completeness: `landing-check` is `complete: false` with `missing_keys: total_tokens, plugin_version` (the recurring E27 pair); recorded as an Open Defect in `epic.md`, the landing is reconciled in full.

## Reconciliation Actions

- [x] row `status` → `shipped` (the row was `running`, recorded on the operator's word)
- [x] row `pr` stamped `#688`
- [x] row `landing` stamped `landings/PLAN-V2-207.md`
- [x] row `plan_marshall_plan_id` stamped `rb-v2-207-landing-main-message-from-the-bound-subject` (the sender)
- [x] epic.md: Open Defect for the incomplete landing and the layer-3 findings, queue annotation for PLAN-V2-239, the Decisions line; owner-register E32 for the assembly's binding of `message` and `body`
- [x] resume anchor updated, `queue-view.md` regenerated
- [x] message `rb-v2-207-landing-main-message-from-the-bound-subject-001.md` archived, then the pair of PLAN-V2-207 archived

## Follow-Ups

- Layer 1 L1-2, L1-3, layer 2 L2-1 to L2-5 and L2-7, layer 3 L3-1 to L3-3: staged with the leftovers of PLAN-V2-196 as **PLAN-V2-239** (WS-01, four deliverables, one ask-at-refine: whether the refusal carries a reason (A) or the documents state that three causes are one outcome (B), recommendation B, confidence 60).
- Owed outside this repository: the assembly binds `message = slot.landing_message` and the optional `body` and stops passing `prTitle` (owner-register E32).
- Reported to the operator at once: the layer-3 findings above (none is a defect a caller can reach except L3-1, a landing whose server sections start with a line break).
