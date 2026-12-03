# PLAN-V2-248: The closeout of PLAN-V2-228: the draws that can collide, the precedence the Routing contract does not state, the PUT and DELETE the test assumes, and the generated rules copy that was edited by hand

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: the three-layer analysis of the landing of PLAN-V2-228 (`landings/PLAN-V2-228.md`, #708 `b5c964c3`, the orchestrator's analysis of 2026-12-03, a read-only leaf whose decisive points the orchestrator re-read at their lines): both deliverables delivered, no production change and no layer-3 defect above minor; what is left is two tests that draw two values independently where the spec asked for two distinct ones, a Javadoc contract that omits the queue-before-branch precedence the test pins, a PUT and DELETE test that calls the dispatcher's methods directly and so assumes the library's method mapping, the lane's own residue (a generated rules file edited by hand whose header hash cannot match, an ADR index line that omits the 2026-12-02 amendment) and one sentence of the lane's narrative that its diff does not bear out. No staged plan owns `Routing`, so the leftovers are staged as one regular closeout plan.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-248-closeout-of-228-routing-test-residue.md` and is queued as one row file, `queue/PLAN-V2-248.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R05, R06, R08, R10 (every new test fails on the scratch mutation it names, by log id; a mutation that does not fail the test is reported, the test is not kept), R13, R16 (`Routing` is a published signature of `pm-core:tests`: a Javadoc change only), R19, R20.

Plan parameters: R06 — developer documentation none (a test-and-documents plan; the guides that name a test are read and corrected where they name one that changed); ADR directory `doc/adr/` (ADR 017 and the index are edited, no new ADR); layout WS-11. **Read the skills first (R20):** `junit-core`, `java-core`, `javadoc` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-dev-java/skills/`, `cui-testing` and `cui-http-testing` of `pm-dev-java-cui`, `ref-asciidoc` of `pm-documents`; say in the first progress note which you read. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

PLAN-V2-228 made the routing helper's tests fail for what they name and made the documents agree on the six poms that declare the mock web server. The analysis read each cell by a mutation argument: they hold. Four things are left. `answersABranchFromTheRequest` (`RoutingTest.java:95-98`) and `leavesAnotherTargetUnanswered` (`:116-118`) draw their two words independently although the spec asked for two distinct draws, so a collision makes the first fail. The `Routing.on(method, target, Function)` Javadoc says the branch "answers every request of the given method and target", while `answer()` serves a queued answer for the same key first and the branch only after the queue is empty, which `answersTheBranchAfterTheQueue` pins and no sentence states. `servesTheFourMethods` calls `handleGet`, `handlePost`, `handlePut` and `handleDelete` through the test's own switch, so that the library maps PUT and DELETE to those methods is assumed. And the residue: `.opencode/rules/plan-marshall-standing-rules.md` is generated from `CLAUDE.md` (its header says "edit the baseline, not this file") and carries `source-sha256: ef205657…`, yet the lane edited its body by hand and it still differs from `CLAUDE.md` in three bullets, and the ADR index line of ADR 017 omits the 2026-12-02 amendment. This plan pins, states or regenerates each; it changes no production code.

## Deliverables

All references are read at `b5c964c3` (`origin/main` after #708) and re-read at the head of `main` before editing; drop what a merge since then settled (PLAN-V2-206 merged after #708 and edited `CLAUDE.md`) and name the commit.

1. **The tests and the contract of `Routing`.** (a) `RoutingTest` `answersABranchFromTheRequest` and `leavesAnotherTargetUnanswered`: draw the second word until it differs from the first, or derive both from one draw, so no draw can make the test fail; a scratch mutation that makes the two equal fails neither test afterwards. (b) The Javadoc of `Routing.on(String, String, Function)` (`Routing.java:62-63`) states the precedence of `answer()` (`:129-142`): a queued answer of the key is served first, one per request, and the branch answers once the queue is empty; `reset()` and the class Javadoc agree. A Javadoc change only; no code line changes. (c) `servesTheFourMethods` either drives PUT and DELETE through the library's own mapping (a request through the dispatcher the `HttpMethodMapper` selects, not the test's `handle` switch) or says in its display name and Javadoc that it pins the `Routing` answers and assumes the mapping, so no sentence of the spec's hypothesis is claimed as proved; the `default -> throw` arm of the helper is removed if it stays unreachable.
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http-testing, pm-dev-java:javadoc
   - Persona: module-tester
2. **The generated rules copy and the index.** (a) `.opencode/rules/plan-marshall-standing-rules.md` is generated from `CLAUDE.md` by the OpenCode bridge (its header names `source: CLAUDE.md` and a `source-sha256`); the lane edited the body by hand, and the file differs from `CLAUDE.md` in the `assertAll`-heading exemption of the assertion bullet, the sentence "The six above" of the dependency bullet and the ArchUnit bullet. Re-emit the file through the bridge at the head of `main` (the command is the bridge's own; find it by the header and the plan-marshall documentation, and name it in the landing message) so that the body and the hash equal what the bridge writes; if the bridge cannot be run in the lane, say so, make no hand edit, and report the three differences as the lead. (b) `doc/adr/README.adoc:44`: the ADR 017 index line lists the 2026-12-02 amendment as the ADR 012 line (`:48`) lists each of its amendments, and the ADR 010 line (`:36`) names its amendment of the same plan.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter
3. **The statement of the lane.** The landing message of PLAN-V2-228 says the formatter's split of a joined line in `pm-workflow/.../WorkflowValidator.java` was "committed separately as `b12baf38`"; `b12baf38` is not an ancestor of the merge, the 12-file diff does not contain that file, and the line is already split at the parent. State the correction once in this plan's landing message (a squash merge hides whether the commit existed on the branch); change no file for it.
   - Skills: pm-dev-java:junit-core
   - Persona: module-tester

**Done when:**
- Deliverables 1 to 3 hold at the head of `main`.
- Every new or changed test of 1(a) and 1(c) fails on the scratch mutation it names (a log id each); a mutation that does not fail its test is reported.
- `Routing.java` changes by Javadoc only (a `git diff` of the file shows no code line), and no `src/main` file of any module changes.
- After 2(a), the body and the `source-sha256` of `.opencode/rules/plan-marshall-standing-rules.md` are what the bridge writes from `CLAUDE.md` at the head, or the landing message names why they are not and no hand edit exists.
- No sentence of a changed Javadoc, ADR or comment is stronger than the code or the test it names; every assertion message is 20 to 60 characters; no leftover tool-call markup in any changed file; test data from generators with the contract literals marked.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -pl pm-core -am` and the provider modules that load `Routing`, each with a log id, targeted `-Dtest` where a full verify exceeds the host's budget.
- Sonar: the open-finding read at the head is `0` or each key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.**
- **Not reopened:** the six-pom statement of CLAUDE.md, ADR 010 and the OpenCode copy (verified true at `b5c964c3`), the `MAXIMUM_PAGE_SIZE` constant and the status-code `500` literal of `SonarClientTest`, the Sonar boundary pins of PR 1 and 0.
- **Not this plan's:** production code of any module; the OpenCode bridge itself.
- **No dependency or plugin is added.** No more than 100 files per pull request.
- **Sonar:** an open finding is fixed in a pushed commit, or dismissed ONLY ON THE OPERATOR'S SELECTION through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`.
- **Tests that can fail.** A new test fails on the code it guards (a failing run or a mutation, by log id); a test of a refusal asserts the reason, not only the type (`CLAUDE.md`, R20).

## Claim Labels

All lines read at `origin/main` `b5c964c3` on 2026-12-03 (the leaf's reading; the orchestrator re-read each decisive point at its line).

- OBSERVED: the two words of `answersABranchFromTheRequest` are drawn independently, as are the target and the other target of `leavesAnotherTargetUnanswered` — `pm-core/src/test/java/de/planmarshall/core/testing/routing/RoutingTest.java:95-98,116-118`
- OBSERVED: the Javadoc of the branch overload says it answers every request of the method and target, while `answer()` polls the queue of the key first and applies the branch only when the queue is empty — `pm-core/src/test/java/de/planmarshall/core/testing/routing/Routing.java:62-63,129-142`
- OBSERVED: `servesTheFourMethods` calls the dispatcher's `handleGet`, `handlePost`, `handlePut` and `handleDelete` through the test's own `handle` helper and not through a server — `pm-core/src/test/java/de/planmarshall/core/testing/routing/RoutingTest.java:60-69,226-242`
- OBSERVED: the generated rules file keeps the header `source-sha256: ef205657d4522bba…` and the instruction not to edit it, and its body differs from `CLAUDE.md` in the assertion bullet, "The six above" and the ArchUnit bullet — `.opencode/rules/plan-marshall-standing-rules.md:3-4,137,140`, `CLAUDE.md:130,134,205`
- OBSERVED: the ADR 017 index line ends "amended 2026-11-29 (PLAN-V2-204)" and the ADR 012 line lists each of its amendments — `doc/adr/README.adoc:44,48`
- OBSERVED: `b12baf38` is not an ancestor of `b5c964c3`, the merge's 12 files do not include `WorkflowValidator.java`, and the line is split at the parent — `git merge-base --is-ancestor b12baf38 b5c964c3`, `pm-workflow/src/main/java/de/planmarshall/workflow/verify/WorkflowValidator.java:1447-1448` at `b5c964c3^1`
- HYPOTHESIS (the leaf's reading, not re-run): `MockResponse.getBody()` is a nullable `MockResponseBody` and the library maps PUT and DELETE to `handlePut` and `handleDelete` — confirm/refute at the head (verify-at-outline)
- HYPOTHESIS: the bridge that generates the OpenCode rules file can be run from the lane — confirm/refute (verify-at-outline)
- Verify-first clause: if a merge since `b5c964c3` settled a statement or a cell, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/routing/Routing.java`, `pm-core/src/test/java/de/planmarshall/core/testing/routing/RoutingTest.java`, `.opencode/rules/plan-marshall-standing-rules.md`, `doc/adr/README.adoc`.
- HYPOTHESIS (edited only where the cell is found, or by the answer to a deliverable): `doc/adr/017-http-tests-through-mock-response-config-and-module-dispatcher.adoc`, `CLAUDE.md`.

## Dependencies and Sequencing

- Depends on: none (PLAN-V2-228 is merged, #708).
- Overlaps with: the gate decides against the in-flight plans at emit. `CLAUDE.md` is also edited by PLAN-V2-253 (the Lombok statement), and `doc/adr/README.adoc` by every plan that adds an ADR; whichever merges second re-reads its lines.
- Adjacent to: PLAN-V2-125 (consumes the routing helper).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-248-closeout-of-228-routing-test-residue.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
