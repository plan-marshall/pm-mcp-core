# Landing Analysis: PLAN-V2-196 — The closeout of the commit unit's fourth residue (the caps caller rule, the supplementary-letter statement and its pins)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-01
pr: #692 (squash-merged as `a5ffb49d`, runbook lane, plan `rb-v2-196-commit-unit-fourth-residue-closeout`)

> Landing record for one shipped plan, written by the `analyze` verb on 2026-12-01 (sixtieth run) after the claims of the inbox message `rb-v2-196-commit-unit-fourth-residue-closeout-001.md` were checked against git, the pull request and the code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. The caps caller rule without the contradiction (four places) | shipped-as-specified for the sentences the spec named; unconditional claims of the same family survive elsewhere (L3-4) | `CommitAttemptCaps.java:27-35`, `CommitAttemptCounter.java:30-35`, ADR `core-store/087:47-52`, `core-store.adoc:347-353` carry one rule; "a counting event reads nothing" and the Counter's two named sentences are gone (leaf; `CommitAttemptCaps.java:18-40` re-read) |
| 2. The supplementary-letter statement and its pins | shipped-as-specified, plus a third pin (the closing bracket) the spec's hypothesis did not foresee | `modelDetail` Javadoc `GitStageAndCommitPrimitive.java:343-353` and ADR 011 state the observed outcome; `relativeNameEndingInASupplementaryLetterIsACode` (4 values), `longerNameStartingWithASupplementaryLetterIsKept` (4), `closingBracketAfterASupplementaryLetterIsACode` (3), each outcome, reason and detail |
| Done-when "no production line changes" | shipped-as-specified | every production hunk of `a5ffb49d` is inside a Javadoc block (`CommitAttemptCaps` `:27-35`, `CommitAttemptCounter` `:27-35`, the primitive `:71-79` and `:343-353`); `OutboundCallsArchTest` not in the diff |
| Done-when (gates, Sonar) | shipped-as-specified | the lane's `verify` heads; Sonar read by this analysis (below) |

The 7 changed files of the squash commit are all explained by D1 or D2; `provider-git-primitive.adoc`, listed in the spec's Expected Surface, was left untouched with a reason (no supplementary-letter claim there; a content search finds the statement only in ADR 011, the primitive and its test).

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only: no build, no test run, no write. The orchestrator re-read at their lines the points recorded here as `checked` and decisive: `CommitAttemptCaps.java:18-40` (the "whichever is spent first ends the loop" sentence at `:24`), `GitStageAndCommitPrimitive.java:141-148, 176-182, 343-354` (`NAME_CHARACTER`, `HOST_PREFIX`, `BRACKET_PATH`, the `modelDetail` Javadoc and its bracket sentence), and the three `core-store.adoc` / ADR 087 sentences by search (`ends the loop`). Not re-read, so leads only: the test pins' values and which of them depend on the supplementary character, the pre-existing `modelDetail` code path at `:361-363`, and the Counter's `fixTask` / `failedCommitAttempt` bodies.

- **Dispatch:** one read-only leaf per landing — reason: the depth rule reads merged code of two modules and the regexes behind three statements, and one landing's read does not share context with another's.
- **Verdict:** layer 1 findings (one minor, one info); layer 2 findings (one minor, otherwise info); layer 3 findings (four minor, one not shown by reading); no blocker, no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | "No production line of `GitStageAndCommitPrimitive` or `CommitAttemptCaps` changes" is satisfiable and holds: every production hunk is a Javadoc block | checked | confirms | `a5ffb49d` hunks (leaf) |
| L1-2 | The spec's second hypothesis (a longer segment that starts with a supplementary letter and ends in a BMP name character keeps its name) is over-broad: `refused <U+10400>]/a/b` becomes the code, because no name character the one-unit lookbehind can see precedes the bracket; the spec's label says `corroborated` by reading alone, and its verify-first clause says a refutation re-scopes the text and never the tests, yet the landing added a third test | checked | refutes | spec line 63; `BRACKET_PATH` at `GitStageAndCommitPrimitive.java:180-181` (re-read) |
| L1-3 | D2 asks for a scratch test run through the build to settle the hypothesis before editing, while CLAUDE.md forbids ad-hoc verifier classes: the order rule is only satisfiable by letting the pins be the observation, which is what the landing did | checked | refutes | spec D2, CLAUDE.md Build Rules (leaf) |
| L1-4 | The premise "a failed commit attempt is the `hook_failed` outcome" holds: `failedCommitAttempt` counts and the caller then reads both predicates at the same event | checked | confirms | `CommitAttemptCounter.java:78-85` (leaf) |

**Layer 1 verdict:** findings — 2 (minor L1-2, minor L1-3) with two confirmations; the spec's claim verdicts stand as persisted, nothing downgraded and no `set-verdict` call owed.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | Javadoc `CommitAttemptCaps.java:30-35`, `CommitAttemptCounter.java:30-35`, ADR 087, `core-store.adoc` | none (statements) | the dropped sentences are gone; the exception wording matches the diff exactly (ADR 011 `:47-50`, Javadoc `:349-353`) | checked |
| 2 | `GitStageAndCommitPrimitive.java:71-79, 343-353`, ADR 011 | the pins fail when `HOST_PREFIX` is widened to see a surrogate pair and when letters or `]` leave `NAME_CHARACTER`; dropping `\p{N}` alone is not caught by the new pins (the digit leaks through the surrogate anyway) | none | checked |

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L2-1 | The first three `longerNameStartingWithASupplementaryLetterIsKept` values do not depend on the leading supplementary character (an ASCII letter gives the same outcome), so they pin "a segment ending in a BMP name character is kept", not "starts with"; the stated boundary "at least two more segments" has no negative pin (`refused <U+10400>]/a`, one segment after the bracket, is untested) | checked | refutes | `GitStageAndCommitPrimitiveDeclarationsTest.java:263` (leaf; not re-read) |
| L2-2 | Pin counts match the narrative (4, 4, 3), each is a `@ParameterizedTest` with a one-line ADR 011 comment and asserts outcome, reason and detail | checked | confirms | `GitStageAndCommitPrimitiveDeclarationsTest.java:245-290` (leaf) |
| L2-3 | The assertion message "A supplementary letter before the separator leaks a code" is reused for the digit value; one comment line is about 130 columns against the roughly 120 wrap of its neighbours; reflow leftovers remain in ADR 011 `:51`, ADR 087 `:50-51`, `core-store.adoc:350-352` | checked | none | `:248, :277` (leaf); cosmetic |
| L2-4 | The narrative's "hypothesis settled before the Javadoc and ADR were edited" and its builds (declarations 82/82, 13,377 tests), the Sonar zero and the log names cannot be shown by reading | not_shown_by_reading | none | the narrative; the diff's commit order is not visible in the squash |

**Layer 2 verdict:** findings — 1 (minor L2-1) beside two info rows and one not shown by reading.

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `GitStageAndCommitPrimitive.java:77, 350`, ADR 011 `:48-49` | `refused <U+10400>]/a/b` | "a closing bracket that no path-name character precedes" is literally false here: a supplementary letter (`\p{L}`) does precede the bracket and only the one-unit lookbehind does not see it; ADR 011 adds "to the one-unit lookbehind", the Javadoc does not, and its example `]/a/b` is ASCII, so a Javadoc-only reader is misled | minor |
| L3-2 | `GitStageAndCommitPrimitive.java:351` | `refused <U+10400>]/a/` (one segment and a trailing slash) matches and becomes the code; `refused <U+10400>]/a)/b` does not match and is kept | "followed by at least two more segments" simplifies `BRACKET_PATH` (`]/` + a segment without whitespace, `)`, quotes or `/` + `/` + the rest); the second input is the pre-existing glued-path residual, not a new regression | minor |
| L3-3 | `GitStageAndCommitPrimitive.java:346` | a supplementary `Nl` or `No` character (for example U+10107) | "supplementary letter or digit" understates `\p{N}`; those leak the same way | info |
| L3-4 | `CommitAttemptCaps.java:24`, `core-store.adoc:336, 357-358`, ADR 087 `:78`, `CommitAttemptCounter.java:24-25` | the frame cap spent after the third `git.commit-fix` task | "Whichever is spent first ends the loop" and "the frame counter still ends the loop" read as "ends when spent", while the new rule says nothing ends until the caller reads the predicates after `hook_failed` and no place says whether the attempt after the third task runs: the Done-when "no unconditional claim the counter cannot keep" is met only for the sentences the spec named | minor |
| L3-5 | `GitStageAndCommitPrimitive.java:361-363` | a JVM whose file-name encoding (`sun.jnu.encoding`, a POSIX/C locale) cannot represent the supplementary text | `Path.of(detail)` throws `InvalidPathException` and the code answers, so "keeps its name" is host-locale-dependent and the kept pins would fail while the leak pins pass; fail-closed, not shown by reading alone | minor (not shown by reading) |
| L3-6 | `CommitAttemptCaps.java:30` | the third failed attempt | the new text says both predicates are read only after `hook_failed` without saying the failed attempt is counted first; a reader cannot derive count-then-read | info |

**Layer 3 verdict:** findings — 6 (four minor, two info); the leak statement and the kept-name statement are true of the code (leaf, with the surrogate arithmetic worked and the pattern text re-read); no blocker, no defect of behaviour; not shown by reading — 1 (L3-5).

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters; JUnit 5, `@DisplayName`, `@ParameterizedTest` for three or more variants, no AAA comments | conforms | the leaf counted the new messages (33 to 56 characters) and the three tests |
| CLAUDE.md § Code Standards | a literal stays only where it is the contract and the test says so | conforms | the surrogate literals are the pattern's contract and carry a one-line ADR 011 comment each |
| CLAUDE.md § Module Documentation | ADRs edited in place, no new ADR; the developer document updated | conforms | ADR `core-store/087` and `provider-git-primitive/011` and `core-store.adoc` edited in place |
| PLAN-V2-196 Done-when | no unconditional claim the counter cannot keep | deviates | L3-4 |
| PLAN-V2-196 Done-when | verify, pre-commit, coverage, module verify green; Sonar clean | not_shown_by_reading | builds and Sonar come from the narrative; Sonar re-read below |

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none; recorded as unobserved, never as zero — owner-register E27). `plugin_version` is `unknown` too.
- Harness and model: `opencode`, `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2216`.
- Duration: the merge is at 06:43:07Z; the run's own wall time is not recorded. CodeRabbit was rate-limited twice and the 90-minute quota policy was waited out twice; Sourcery reviewed once and then refused on an account quota (optional, non-gating).
- Anomalies: (1) the lane declined one Sourcery inline comment with a stated reason (the glued-path residual ADR 011 states needs a production change outside the spec's statements-and-tests contract). (2) Six `verify` heads (13,308 to 13,377 tests) are the lane's claims, not re-run.

## Routing and Merge Behavior

- Review (re-read 2026-12-01 07:22Z by `runbook_lane review-gate --pr-number 692`): `unresolved_review_threads: 0` (landing 0, same), `review_body_findings_total: 0` (landing 0, same), `merge_allowed: true`, `reason: all_handled`. No difference to classify.
- CI/merge: PR #692 `state: merged`, `merge_commit_sha a5ffb49dea3774977032e8221aab60c043cbaa48`, head branch `chore/v2-196-commit-unit-fourth-residue-closeout`, base `main`; commit date 06:43:07Z; on `origin/main` before the ledger land #694.
- Sonar (re-read by plain HTTP, `pullRequest=692`): `0` open issues and `0` hotspots; the landing's `sonar_open_new_issues=0` and `quality_gate_status=ok` agree.
- Completeness: `landing-check` is `complete: false` with `missing_keys: total_tokens, plugin_version` (the recurring E27 pair); recorded as an Open Defect in `epic.md`, the landing is reconciled in full.

## Reconciliation Actions

- [x] row `status` → `shipped` (the row was `running`, recorded on the operator's word)
- [x] row `pr` stamped `#692`
- [x] row `landing` stamped `landings/PLAN-V2-196.md`
- [x] row `plan_marshall_plan_id` stamped `rb-v2-196-commit-unit-fourth-residue-closeout` (the sender)
- [x] epic.md: Open Defect for the incomplete landing and the layer-3 findings, queue annotation for PLAN-V2-239, the Decisions line
- [x] resume anchor updated, `queue-view.md` regenerated
- [x] message `rb-v2-196-commit-unit-fourth-residue-closeout-001.md` archived, then the pair of PLAN-V2-196 archived

## Follow-Ups

- Layer 1 L1-2 and L1-3, layer 2 L2-1 and L2-3, layer 3 L3-1 to L3-6: staged with the leftovers of PLAN-V2-207 as **PLAN-V2-239** (WS-01, four deliverables, one ask-at-refine about the landing subject's refusal reason; deliverables 1 and 2 are the statements and pins of this landing).
- Reported to the operator at once: the layer-3 findings above (none is a defect of behaviour; L3-4 is the one that leaves a stated claim false).
