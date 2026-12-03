# PLAN-V2-249: The closeout of PLAN-V2-206: the seam Javadoc stronger than its test, the 1300-line test class, the literals no comment names, the close waits the ADR states as two, and the fourteen private constructors nobody read

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: the three-layer analysis of the landing of PLAN-V2-206 (`landings/PLAN-V2-206.md`, #710 `9f26cdea`, the orchestrator's analysis of 2026-12-03, a read-only leaf whose decisive points the orchestrator re-read at their lines): the one production change is a package-private seam and the isolated-loader test fails on a hard-coded threshold; no layer-3 defect above minor. What is left is one Javadoc sentence stronger than its test, a test class that grew to 1301 lines against the 400-line budget the `junit-core` skill cites, two literals the test-data rule wants named, a loader whose class-name strings fail with an unreadable message, an ADR that states two waits where `close()` has three, a population of fourteen private-constructor test classes the lane did not account for, a stale dependency sentence of `CLAUDE.md`, and three statements of the lane's narrative its diff does not bear out. No staged plan owns the stalled-threshold test, so the leftovers are staged as one regular closeout plan.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-249-closeout-of-206-test-infrastructure-residue.md` and is queued as one row file, `queue/PLAN-V2-249.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R05, R06, R07 (the question below), R08, R10 (every new test fails on the scratch mutation it names, by log id; a mutation that does not fail the test is reported, the test is not kept), R13, R16 (the three helpers are classes of the published `pm-runtime:tests`), R19, R20.

Plan parameters: R06 — developer documentation none (a test-and-documents plan; the guides that name a test are read and corrected where they name one that changed); ADR directory `pm-runtime/doc/adr/runtime-lsp/` and `runtime-start/` (ADR 025 of `runtime-start` and ADR 002 of `runtime-lsp` are amended, not replaced); layout WS-11. **Read the skills first (R20):** `junit-core`, `java-core`, `javadoc`, `java-lombok` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-dev-java/skills/` and `cui-testing` of `pm-dev-java-cui`; say in the first progress note which you read. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-206 made the stalled threshold provable, aligned three test helpers with the utility-class rule and recorded the LSP bound. The analysis read the merged code: `StalledScopeDetector.THRESHOLD` follows its resource and the isolated-loader test fails on a constant of 600; the diff is one production file. What remains: the Javadoc of `StalledScopeDetector.threshold(String)` (`:66`) calls the method "the one production seam the threshold test needs", but the loader test never calls it, the seam is exercised only by `theSeamReadsTheResourceItIsGiven`, and ADR 025's "Alternatives Considered" says the loader alone proves the same. `StalledScopeDetectorTest` is 1301 lines at the merge (1218 before it; the lane said 1297), 59 of the added 83 a nested loader. The two new tests repeat `42` and the alternate resource path (`:917`, `:926`, also `:877`) with no note that they are the contract of `alternate-limits.properties`. The loader lists two class names in `ISOLATED` (`:1249`) and a later initializer that touches another package-private type would fail across the two loaders with an unreadable `IllegalAccessError`. ADR `runtime-lsp/002` says `close()` "spends it twice, up to about 10 s", and `LspClient.close()` has three bounded waits (`:242`, `:248`, `:252`). The lane's D2 scan accounted for ten of the 24 private-constructor classes left in `pm-runtime/src/test`; fourteen (for example `LaunchFixtures`, `QuestionFixtures`, `PngFixtures`, `FixtureHarness`, `ProviderLeaseStores`) were not read for the static-only shape. This plan states, extracts or pins each; it changes no production code beyond the Javadoc sentence.

**Ask at refine (R07), question 1 — the Lombok sentence of `CLAUDE.md`.** `CLAUDE.md` (Dependencies and Versions) allows `org.projectlombok:lombok` "in `pm-workflow` and `pm-provider-sonar`", yet `pm-core` (`LimitProperties.java:17,30`) and `pm-runtime` (`StalledScopeDetector.java:22`) already use it; the plan added no dependency, so the sentence is stale and not a breach. (A) *State the fact:* the sentence names the modules that use it (`pm-core`, `pm-workflow`, `pm-runtime`, `pm-provider-sonar`, and any other the Grep of the poms finds) and says the operator's word of 2026-10-30 covers the four; the poms are not changed. (B) *Leave `CLAUDE.md`:* the landing message records the divergence and no file changes. **Recommendation: (A), confidence 70** — `CLAUDE.md` is the rule file the lanes read, and an allowance list that names two of four modules sends the next lane to ask the operator about a dependency that is already in use. Below the run threshold, and `CLAUDE.md` is the operator's rule file: it is put to the operator at the refine and nowhere else.

## Deliverables

All references are read at `9f26cdea` (`origin/main` after #710) and re-read at the head of `main` before editing; drop what a merge since then settled (PLAN-V2-245 and 246 edit `pm-runtime/start`, `StalledScopeDetector` among them) and name the commit.

1. **The seam, the loader and the literals.** (a) The Javadoc of `StalledScopeDetector.threshold(String)` says what the seam is for: it initialises `THRESHOLD` and is called directly by `theSeamReadsTheResourceItIsGiven`; the isolated-loader test proves the constant follows the loaded resource without calling it; ADR 025 states the same. A Javadoc sentence only; no code line of the production file changes. (b) `AlternateLimitsLoader` moves out of `StalledScopeDetectorTest` into its own test-tree file (59 lines), and its `ISOLATED` set is derived (the class under test and the reader's class by `.class.getName()`, not by a string literal) so a renamed class fails to compile; when the loader finds the constant at its default 600 instead of 42 the assertion message names the cause (the isolated class was not loaded by the alternate loader). (c) The two new tests carry a one-line comment or a display-name statement that `42` and the resource path are the contract of `alternate-limits.properties` (and the same for `:877`), so the literals the rule allows are marked. (d) A scratch mutation (the constant hard-coded to 600, by log id) fails the moved loader test, as it did before the move.
   - Skills: pm-dev-java:junit-core, pm-dev-java:javadoc, pm-dev-java-cui:cui-testing
   - Persona: module-tester
2. **The ADR and the lane's counts.** (a) ADR `pm-runtime/doc/adr/runtime-lsp/002-one-waited-bound-for-initialize-and-requests.adoc` states the three bounded waits of `close()` (the shutdown await, the wait for the process, the wait after `destroy`) and which of them the `stubborn` fixture reaches, so "spends it twice" is true of that fixture and the general sentence names the third; the claim that the `die` half of `startFailures` fails because the process exits (and not because the bound runs out) is stated as the cause lsp4j's end-of-stream handling gives and as not separable by the test (a timeout also becomes `START_FAILED`, `LspClient.java:135-138`), or the test is made to separate them. (b) The landing message of this plan corrects the lane's counts once: 24 private-constructor classes remain in `pm-runtime/src/test` (27 at the base), 4 in the provider test trees, `StalledScopeDetectorTest` 1301 lines, `close()` three waits, `THRESHOLD`'s seam at `:73-75`.
   - Skills: pm-documents:ref-asciidoc, pm-dev-java:javadoc
   - Persona: documenter
3. **The fourteen private constructors and the answer to question 1.** (a) Read the fourteen private-constructor classes of `pm-runtime/src/test` the lane did not account for; each that holds only static methods becomes `@UtilityClass` (R16: the class is published through `pm-runtime:tests`; the conversion is source- and binary-compatible for a caller, and the landing message declares each), each that is a guard fixture or holds instance state keeps its constructor and the landing message names the reason, so the population of 24 is accounted for entry by entry. (b) Apply the answer to question 1 to `CLAUDE.md`.
   - Skills: pm-dev-java:java-lombok, pm-dev-java:java-core, pm-dev-java:junit-core
   - Persona: implementer

**Done when:**
- Deliverables 1 to 3 hold at the head of `main`; the answer to question 1 is recorded in the landing message and the pull request.
- The scratch mutation of 1(d) fails the moved loader test (a log id); the new or changed tests of 2(a) where a test is made fail on a scratch mutation by log id; a mutation that does not fail its test is reported.
- The production change is the Javadoc of `StalledScopeDetector` only (a `git diff` of `src/main` shows no code line).
- Every one of the 24 private-constructor classes of `pm-runtime/src/test` is either `@UtilityClass` or named with its reason in the landing message.
- No sentence of a changed Javadoc, ADR or comment is stronger than the code or the test it names; every assertion message is 20 to 60 characters; no leftover tool-call markup in any changed file; test data from generators with the contract literals marked.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -pl pm-runtime -am`, each with a log id, targeted `-Dtest` where a full verify exceeds the host's budget.
- Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.** The question is asked at refine and nowhere else.
- **Not reopened:** the seam itself and the alternate resource (the operator allowed the production seam; ADR 025), the 5 s initialize bound and the decision to keep one bound for both roles (ADR `runtime-lsp/002`), the stalled threshold's value.
- **Not this plan's:** the 1218 lines `StalledScopeDetectorTest` already carried at the base beyond the extracted loader, the specification of PLAN-V2-206 (its test-count constraint and its 26-class scan were wrong and are stated in the landing message only), production code beyond the Javadoc.
- **No dependency or plugin is added.** No more than 100 files per pull request.
- **Sonar:** an open finding is fixed in a pushed commit, or dismissed ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
- **Tests that can fail.** A new test fails on the code it guards (a failing run or a mutation, by log id); a test of a refusal asserts the reason, not only the type (`CLAUDE.md`, R20).

## Claim Labels

All lines read at `origin/main` `9f26cdea` on 2026-12-03 (the leaf's reading; the orchestrator re-read each decisive point at its line).

- OBSERVED: the Javadoc of `threshold(String)` calls it "the one production seam the threshold test needs", `THRESHOLD` is initialised by it, and the loader test reads the constant without calling it — `pm-runtime/src/main/java/de/planmarshall/runtime/start/StalledScopeDetector.java:60,65-75`, `pm-runtime/src/test/java/de/planmarshall/runtime/start/StalledScopeDetectorTest.java:915-933`
- OBSERVED: ADR 025 lists "the isolated class loader alone, with no production seam" as an alternative that "proves the same thing" — `pm-runtime/doc/adr/runtime-start/025-the-stalled-threshold-is-read-through-a-test-seam.adoc:40-44`
- OBSERVED: `StalledScopeDetectorTest` has 1301 lines at the merge and 1218 at its parent — `pm-runtime/src/test/java/de/planmarshall/runtime/start/StalledScopeDetectorTest.java`
- OBSERVED: `LspClient.close()` awaits the shutdown, waits for the process, and waits again after `destroy` — `pm-runtime/src/main/java/de/planmarshall/runtime/lsp/LspClient.java:242,248,252`
- OBSERVED: the merge of #710 contains 15 files and not `WorkflowValidator.java`; the lane's "one declared exception to no production change" is therefore not in this merge — `git show --stat 9f26cdea`
- OBSERVED: `CLAUDE.md` allows Lombok for `pm-workflow` and `pm-provider-sonar`, while `pm-core` and `pm-runtime` use it — `CLAUDE.md` (Dependencies and Versions), `pm-core/src/main/java/de/planmarshall/core/config/LimitProperties.java:17,30`, `pm-runtime/src/main/java/de/planmarshall/runtime/start/StalledScopeDetector.java:22`
- HYPOTHESIS (the leaf's reading, not re-run): the loader's `ISOLATED` set names two classes and a later package-private reference from the initializer would fail across the loaders with an `IllegalAccessError`; the scan finds 24 classes with a private no-argument constructor at the head and 27 at the base, of which the lane's narrative explains ten — confirm/refute at the head by the scan (verify-at-outline) — `pm-runtime/src/test/java/de/planmarshall/runtime/start/StalledScopeDetectorTest.java:1247-1300`
- HYPOTHESIS: the `die` half of `startFailures` fails because the process exits and not because the bound runs out — confirm/refute at `LspClient.java:128-138` (verify-at-outline)
- Verify-first clause: if a merge since `9f26cdea` settled a statement or a cell, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/start/StalledScopeDetector.java`, `pm-runtime/src/test/java/de/planmarshall/runtime/start/StalledScopeDetectorTest.java`, `pm-runtime/doc/adr/runtime-lsp/002-one-waited-bound-for-initialize-and-requests.adoc`, `pm-runtime/doc/adr/runtime-start/025-the-stalled-threshold-is-read-through-a-test-seam.adoc`, `CLAUDE.md`.
- HYPOTHESIS (edited only where the cell is found, or by the answer to a question): the fourteen private-constructor classes of `pm-runtime/src/test/java/de/planmarshall/runtime/` (named at the head by the scan), the new test-tree file of the extracted loader.

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-206 is merged, #710).
- Overlaps with: the gate decides against the in-flight plans at emit. `StalledScopeDetector` is named by the closeout PLAN-V2-246 (stall clocks) and `CLAUDE.md` by PLAN-V2-248; whichever merges second re-reads its lines.
- Adjacent to: PLAN-V2-125 and PLAN-V2-126 (convert the remaining hand-written doubles), PLAN-V2-244 (the test residue of 217).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-249-closeout-of-206-test-infrastructure-residue.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
