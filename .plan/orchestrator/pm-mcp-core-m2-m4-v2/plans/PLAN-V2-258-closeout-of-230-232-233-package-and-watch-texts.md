# PLAN-V2-258: The closeout of PLAN-V2-230, 232 and 233: the package texts, the condensation's lost clauses, and the awaiting-bounds and stall texts

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
origin: folded on the sixty-fourth run (2026-12-03, the operator's word "do so" of 2026-12-03 after the goal that plans are not to be too small, the limit being the number of code reviews) from PLAN-V2-255, PLAN-V2-256 and PLAN-V2-257, which shared the same surface and are retired as `superseded`. Part A, the origin of PLAN-V2-255, PLAN-V2-256: folded on the sixty-fourth run (2026-12-03, the operator's word "do so" of 2026-12-03 after the goal that plans are not to be too small, the limit being the number of code reviews) from PLAN-V2-255 and PLAN-V2-256, which shared the same surface and are retired as `superseded`. Part A, the origin of PLAN-V2-255: the three-layer analysis of the landing of PLAN-V2-232 (`landings/PLAN-V2-232.md`, #714 `fbe2bedd`, the orchestrator's analysis of 2026-12-03, a read-only leaf whose decisive points the orchestrator re-read at their lines): the seven documents are sound, every added anchor resolves, and no defect is above minor; what is left is a deletion condition in `finalize-pipeline-and-merge` that no package can meet until a producer exists that no package owns, a tie rule that two package texts both build, a `floor_only` sentence that dropped a qualifier of the specification it cites, a watch-item sentence that says "built" where it means "guarded", the one-sided `LIFE-2` share list of the stall package the lane could not edit, and the sentence `store-schemas/02:129` that the lane reported and the operator has to decide. No staged plan owns these package texts, so the leftovers are staged as one regular closeout plan. Part B, the origin of PLAN-V2-256: the three-layer analysis of the landing of PLAN-V2-233 (`landings/PLAN-V2-233.md`, #715 `382035ee`, the orchestrator's analysis of 2026-12-03, a read-only leaf that compared all 70 watch items and every section of the three specification parts before and after, whose three decisive claims the orchestrator re-read at their lines): the sizes, the 70/30/21/6 anchors, the ids, the fixtures and the inbound links hold, and twenty losses of test intent or of a sole statement remain — four of them major (a sentence of `12-machine-stores.adoc:363` without its verb, DISP-51's re-grade guard made unconditional against `01-roles-and-configuration.adoc:358`, DISP-45's two scenarios, DISP-37's two "never" clauses). The lane ran its self-review after the merge and found five of them. No staged plan owns these files, so they are staged as one regular closeout plan. Part B, the origin of PLAN-V2-257: the three-layer analysis of the landing of PLAN-V2-230 (`landings/PLAN-V2-230.md`, #718 `5a526202`, the orchestrator's analysis of 2026-12-03, a read-only leaf whose decisive points the orchestrator re-read at their lines): the loop is correct, all eleven named mutations are falsified by reading, the surface is exact and the review gate and Sonar read clean; what is left is the first half of D2(e) (`state-catalogue/01:274`), an ordering sentence of the check no test pins, two sentences weaker than the code, an unconditional `transaction_id` wording while the detector writes none, an internal tension in `core-service.adoc`, a muddled display name, two classes whose `execute.review` literal is uncommented, and the lane's imprecise engine cite. No staged plan owns this surface, so the leftovers are staged as one regular closeout plan.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-258-closeout-of-230-232-233-package-and-watch-texts.md` and is queued as one row file, `queue/PLAN-V2-258.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names. It folds PLAN-V2-255, PLAN-V2-256 and PLAN-V2-257: Part A (deliverables 1 to 7) and Part B (deliverables 8 to 10).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R01, R05, R07 (the question below), R08, R10, R19, R20.

Plan parameters: R06 — developer documentation none (a documents-only plan); ADR none; layout WS-10. **Read the skills first (R20):** `ref-asciidoc` and `ref-documentation` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-documents/skills/`; say in the first progress note which you read. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

**Part B (from PLAN-V2-256).** Rules that apply to this plan: R01, R05, R07 (the question below), R08, R10, R19, R20.

Plan parameters: R06 — developer documentation none (a documents-only plan); ADR none; layout WS-10. **Read the skills first (R20):** `ref-asciidoc` and `ref-documentation` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-documents/skills/`; say in the first progress note which you read. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

**Part B (from PLAN-V2-257).** Rules that apply to this plan: R01, R02, R05, R06, R08, R10, R13, R18, R19, R20.

Plan parameters: R06 — developer documentation `pm-core/doc/developer/core-spi.adoc` and `core-service.adoc` where a sentence changes; ADR none (a changed sentence of ADR `core-spi/019` or `runtime-start/018` carries the stamp "(amended 2026-12-03 by PLAN-V2-257)"); layout WS-10. **Read the skills first (R20):** `java-core`, `junit-core`, `javadoc` and `cui-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/pm-dev-java*/skills/`, and `ref-asciidoc`, `ref-documentation` of `pm-documents`; say in the first progress note which you read. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`).

## Objective

**Part A (from PLAN-V2-255 and PLAN-V2-256).** **Part A (from PLAN-V2-255).** PLAN-V2-232 corrected the package texts of PLAN-V2-224 and left the specification's one open sentence reported. The analysis read every added line against the specification and the watch items: the claims hold. What is left: (a) the `Done When` of `finalize-pipeline-and-merge` deletes `PM-WATCH-PHASE-54` on task 11's test, while task 11 says the test runs once the landing producer exists and `emit-landing` is "owed to a package not cut yet", so no package can show the guarded test; (b) `domain-extensions-and-architecture` task 8 builds the tie rule of ambiguous detection and the narrowing, and `initial-lane-router` task 6 builds the same behaviour, with no cross-reference; (c) task 8 says a result "resting only on `always_on` legs" is reported `floor_only`, while `01-planning-phases-1-2.adoc:414` says "with zero matches"; (d) `remediation-units.adoc:36` says `PM-WATCH-PHASE-54` "is built by task 11", where a watch item is deleted or kept and its guard is built; (e) `stall-clocks-and-overdue-waits.adoc:35` names `PM-WATCH-LIFE-2` as shared with two packages and not with the CI contract package; (f) `store-schemas/02:129` goes beyond the operator's words of 2026-11-28 and leaves a case unmapped.

**Part B (from PLAN-V2-256).** PLAN-V2-233 condensed four documents and kept every id, anchor and fixture. This plan restores what the condensation cut that was not duplicated text: a clause that says what a test must catch, a "never", a condition, a sole statement. The restoration is judged against the specification and the preservation rules of PLAN-V2-233, which are "not weighed against the ceiling".

**Part B (from PLAN-V2-257).** PLAN-V2-230 made the awaiting-bounds check inspect every row and made its texts agree. The analysis found no defect in the loop; the residue is a pin, a half sentence, and the words around them. No behaviour changes.

**Ask at refine (R07), question 1 — the sentence `doc/specification/store-schemas/02-workflow-state-store.adoc:129`.** The sentence restates the selection `model-work/08-epic-coordination.adoc:383` states, adds a fallback to the observation's `merge_commit_sha`, and adds a case ("a merge for which neither yields a commit is not recorded `landed`, and the plan carries the gap") that has no `merge_outcome`, no `merge_state` and no gap `cause`, against its own "The table leaves no observation unmapped". (A) *Cut it back to the operator's words of 2026-11-28:* "a pull request merged by someone else is recorded `merged`, merge commit read from git"; the unmapped case is already the last row of the table ("any other failed read": `merge_state` `unknown`, the plan not archived, so `archive-plan` re-observes); the `merge_commit_sha` fallback stays only if the operator wants it. (B) *Keep it as it stands.* (C) *Give the third case an explicit outcome:* a `merge_outcome` and a gap `cause`, a schema-level change. **Recommendation: (A), confidence 65** — the sentence is the only one of the closeout the operator did not word, the table already holds the case, and (C) adds an enumerated outcome nobody asked for. Below the run threshold, and the specification is the operator's: it is put to the operator before the emit (the orchestrator asks in chat) and at the refine only if it is still open.

**Ask at refine (R07), question 2 — the ceilings.** The watch stands at 84,537 bytes (ceiling 84,585, headroom 48); restoring about ten clauses costs roughly 600 to 900 bytes. (A) *Keep the ceilings and pay for the restoration by cutting narrative elsewhere in the same file:* the `Source::` narrative lines and the history sentences that remain in DISP-77 and DISP-85, the restated Guard text the linked specification states, in the order of the byte count each frees; a restored clause is never traded against another normative clause. (B) *Raise the watch's ceiling* by the restored bytes. **Recommendation: (A), confidence 70** — the ceiling is the operator's number, the leaf found narrative still to cut, and PLAN-V2-233's own rule keeps the preservation rules above it; (B) only if the cuts of (A) would remove a clause that states what a test catches. Below the run threshold; asked at the refine and nowhere else.



## Deliverables

All references are read at `fbe2bedd` (`origin/main` after #714) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

Part B (deliverables 4 to 7): All references are read at `382035ee` (`origin/main` after #715) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

Part B (deliverables 8 to 10): All references are read at `5a526202` (`origin/main` after #718) and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

1. **The package texts.** (a) `finalize-pipeline-and-merge.adoc` `:25` and `:39`: the deletion of `PM-WATCH-PHASE-54` is owed to the package that builds `emit-landing`; this package builds the test and the guard, and the `Done When` says the watch item is deleted when that test runs and not before, or the package names the producer's owner; no clause of a package asks for a test that cannot run. (b) The tie rule and the narrowing of ambiguous detection have one owner: read `domain-extensions-and-architecture.adoc:22` and `initial-lane-router.adoc:20`, say in each which of the two builds it and which calls it, and link the two. (c) `domain-extensions-and-architecture.adoc` `:22`, `:36`, `:37`: "resting only on `always_on` legs with zero matches" as the specification says, or the specification's sentence is quoted. (d) `remediation-units.adoc:36`: "the guard of `PM-WATCH-PHASE-54` is built by task 11", the deletion stays in the finalize package.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

2. **The share list and the open sentence.** (a) `stall-clocks-and-overdue-waits.adoc:35` names `PM-WATCH-LIFE-2` as shared with `plan-and-epic-control`, `finalize-pipeline-and-merge` and the CI contract package (`ci-contract-finalize-operations.adoc:29,33` names it): the two-sided list is two-sided. (b) Read `finalize-pipeline-and-merge.adoc:24` (the removed-guard detector "owed to a package not cut yet") against `security-audit-and-code-scanning.adoc:8,14-18` (the removed-guard finding of the self-review) and say whether they are one detector; if they are, the finalize text names the security package, if not it says why. (c) Apply the answer to question 1 to `store-schemas/02:129`.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

3. **The statement of the lane.** The landing message of PLAN-V2-232 says `doc/plans/README.adoc` changed only at `:277`; it changed at `:235` too (the domain row, the `domain-detect` detector). Its spec's Done-when "`git grep domain-detect` finds one more line after" could not be met (three files carry one line each, the README row edit that R19 allows adds one). State both once in this plan's landing message; change no file for it.
   - Skills: pm-documents:ref-documentation
   - Persona: documenter

4. **The four major losses.** (a) `doc/specification/store-schemas/12-machine-stores.adoc:363`: "…and the verification with its reasons are specified in link:…[Credentials & Enrolment Specification, Security Audit Trail]", and the `audit_chain_broken` record kind named again or pointed to (`credentials-and-enrolment/03-audit-and-outbound-https.adoc:23`). (b) DISP-51 of `model-work.adoc`: the guard says the next grading run re-grades only that item **while the qualification digest and the corpus revision are unchanged** (as `01-roles-and-configuration.adoc:358`), and the `judge_unfit` refusal writes no qualification record again. (c) DISP-45: the scenarios `quorum-a` unqualified → `escalated`, reason `role_unqualified`, no task; and a vote task past its deadline → open vote tasks `lost`, `escalated`, `role_unavailable`; the assertion on the serialized representation, not on the facts builder; the hazard names "unavailable, cancelled, or refused" vote tasks. (d) DISP-37: the guard's two clauses that a dependent row is not started before the merge and never started after a close without merge (`08-epic-coordination.adoc:302`), and the unit-budget / met-waiver clause.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

5. **The minor losses of the watch.** DISP-60 ("the run is repeated against the job runtime's own launch", the interactive-session fixture condition); DISP-44's matched control and "a generation starts with an empty delivery record"; DISP-68's third false-positive case (`edit_churn` counting the edits of one long planned change); DISP-35's "never marked suspicious", "so the next firing screens them again", "without a second screener task"; DISP-42's "an attempt re-offered first, never closed lost by the fence" with its subject; DISP-29's two hazards stated as two; DISP-16's overlap and no-block-from-outside-the-epic clauses; DISP-3's cost model and its 71.4M figure (its only statement in the repository); DISP-76's "characters/4 undercounted real web pages by 1.4 to 2.2 times"; DISP-86, 22, 84, 28, 27, 25, 19 and 46's small clauses as the leaf listed them in `landings/PLAN-V2-233.md` L3-7; and the eleven `Anchor::` sub-locators of L3-6, with the headings of DISP-75 and DISP-28 whole again. Each restoration is read against the linked specification text first: where the specification states the clause in the same terms, the watch may point to it, and the landing message names which items did.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

6. **The two specification parts.** `12-machine-stores.adoc:311` (the record handed over again carries the same `transaction_id`, a reader drops the duplicate), `:309` (the identity record states what it carries, unambiguously) and `:13` ("nothing merged and nothing overwritten unseen"); `16-task-queue.adoc:65` (the key names `qualification.agreement_level` and `qualification.allowed_gap` and the xref to `08-project-configuration-local#local-config`, or a link to `01` that carries them). The three residual duplications of the lane's residue (`12:62 ↔ :346`, `12:13 ↔ :309/:355`, `16:65 ↔ 01:325-326`) stay out unless the deliverable-3 edit makes one of them wrong.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

7. **The statements of the lane.** The landing message of PLAN-V2-233 says the self-review found the residue and that 48 bytes of headroom could not carry the restoration; the spec says the preservation rules are not weighed against the ceiling. It also states "the PLAN-V2-163 items were not touched" nowhere, and DISP-49 and DISP-51 were condensed. State both once in this plan's landing message; the DISP-49 text is read against `01-roles-and-configuration.adoc:83,137` and restored only where it lost a clause.
   - Skills: pm-documents:ref-documentation
   - Persona: documenter

8. **The pin and the check's own words (`pm-core`, `core.spi`).** (a) A test with a row that is both defective and outside the event set pins that the row's own violations come before the `EVENT_OUTSIDE_ROW` violation, and a second pins the order among the three row violation kinds, each failed by swapping the calls in `AwaitingBoundsCheck.violationsOf` (a scratch mutation, reported by log id, never committed). (b) The first sentence of the class Javadoc of `AwaitingBoundsCheck` and the package text of `core.spi` say what the code does: the check also inspects the rows no registered primitive uses. (c) The display name of the mixed-reference test (`AwaitingBoundsCheckTest:359-362`) says "a source that takes no name", not "an unnamed source".
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:javadoc, pm-dev-java-cui:cui-testing
   - Persona: implementer

9. **The texts that say more or less than the code.** (a) The call path: `state-catalogue/01-conventions-generic-conditions.adoc:274` says the hold's list is empty where the Call-Path Breadcrumb is absent and the audit record leaves the detail out (the half of PLAN-V2-230's 9(e) that did not land; read the neighbouring `runtime-start.adoc` sentence and the hypermedia format first, and say in the landing message whether the sentence was in fact already true). (b) The `transaction_id` of the stall record is stated as the specification and the code have it: the detector passes none today (ADR `runtime-start/018` `:90-94`), so `stall-clocks-and-overdue-waits.adoc:15`, `store-schemas/12-machine-stores.adoc:359` and ADR 018 decision 2 (`:43-44`) say "when the caller issues one", as the `planStalled` Javadoc does (`AuditEvent.java:383`); the audit reader's acceptance of a record without the member is read at `store-schemas/12:297` and the sentence is made consistent, or the landing message names the open case. (c) `core-service.adoc:160-165` and `AuditEvent.java:367-370`: the factory writes the correlation ids the scope's status names, and the record's own `transaction_id` is a separate sentence, not a tension inside one.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation, pm-dev-java:javadoc
   - Persona: documenter

10. **The literals and the statements of the lane.** (a) `"execute.review"` in `AuditEventTest` (three lines) and `StalledScopeDetectorRecordsTest` (three) is either drawn or carries the one-line comment the other class has ("a fixture state name, not a contract value"); the display name of `AuditEventTest:95-96` states what the test covers without naming a plan that will merge. (b) State once in this plan's landing message: the engine cite of PLAN-V2-230's hypothesis (`finish()` is a private method of the inner class `Run`, at `WorkflowEngine.java:2046`, and `Run.unwindAll()` at `:2042` is a third callStack-only builder reached by `unwindToFallback`), the spec's contradicting sentence about the Status line (`core-spi/002:33` is a Consequences bullet), and that D1's "fails at `e58c761a`" clause was reasoned and not run. Change no file for (b).
   - Skills: pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: module-tester

11. **The 404 of the routing guide.** `pm-runtime/doc/developer/runtime-corpus.adoc:107` says "each answering one request, anything else 404", while the routing library's `CombinedDispatcher` answers 418 when nothing handles a request (the flag `endWithTeapot` is set in both constructors; 404 only if it is turned off). Read first whether the live `@EnableMockWebServer` server wires the dispatcher with the default flag (the analysis of PLAN-V2-248 read the library's bytecode, not the wiring), then the sentence says what the server answers, or the landing message names why it stays. Pre-existing, outside PLAN-V2-248's surface (`landings/PLAN-V2-248.md`).
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter

**Done when:**
- Deliverables 1 to 3 hold at the head of `main`; the answer to question 1 is recorded in the landing message and the pull request.
- Every clause of a package text named in 1 is satisfiable by that package (no deletion waits on a producer nobody owns), and each of 1(b)'s two texts names the other.
- `git grep -n "zero matches" doc/plans/domain-extensions-and-architecture.adoc` finds the qualifier, or the sentence quotes the specification.
- After 2(c), `store-schemas/02:129` states what the answer says and no case of the table is unmapped; no rule, value or schema block changes beyond the answer.
- Every added link and anchor resolves; no sentence of a changed document is stronger than the neighbouring specification; no leftover tool-call markup in any changed file; `.adoc` files only.
- Build: `verify -Ppre-commit` is a documents-only run (a rewrite of a file that is not this plan's goes in its own commit); the Sonar condition is `unknown` on a documents-only change (no analysis exists), stated as such and never as `0`.
- Deliverables 4 to 7 hold at the head of `main`; the answer to question 2 is recorded in the landing message and the pull request.
- `git grep -n "role_unqualified" doc/implementation-watch/model-work.adoc` finds DISP-45's scenario; DISP-51's guard names the unchanged digest and corpus revision; the DISP-37 guard names both "not started" clauses; `12-machine-stores.adoc:363` has its verb.
- The watch stays at or below its ceiling as the answer to question 2 sets it; the 70 `[#PM-WATCH-(DISP|CLI)-n]` anchors, the 20 `Fixture::` lines, the twelve test classes and the `PM-*` id sets are unchanged against `382035ee`, shown by command and not by claim.
- No restored sentence is stronger than the specification it sits beside; every added link and anchor resolves; no leftover tool-call markup in any changed file; `.adoc` files only.
- Deliverables 8 to 11 hold at the head of `main`; `runtime-corpus.adoc:107` states the status the live server answers for a request nothing handles, or the landing message says why the sentence stands.
- The two order tests of 8(a) fail under the swap of the two calls in `violationsOf` and pass without it (reported by log id), and no other test changes outcome; `git diff` of `pm-core/src/main` and `pm-runtime/src/main` shows Javadoc only.
- `git grep -n '"execute.review"' pm-core/src/test pm-runtime/src/test` shows each remaining literal under a comment that says why it stays or none.
- Every sentence named in 2 says no more and no less than the code and the specification beside it; every added link and anchor resolves; no leftover tool-call markup; no schema, dependency, POM, stored format or log message changes.
- Build: `verify -Ppre-commit`, the module tests of `pm-core` and `pm-runtime` green at the head; the Sonar condition is read by `pullRequest=N` over plain HTTP and stated as read (0 only if the analysis exists).

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled.
- **Work to the Done-when.** The question is asked at refine and nowhere else (and in chat by the orchestrator before the emit).
- **Not reopened:** the corrections of PLAN-V2-232 that held (tasks 6, 7, 8, 10 and 11, the CI-contract watch dispositions, the `settings_changed` sentence of `store-schemas/14:57`).
- **Not this plan's:** production code of any module; the roadmap and the requirements of the documentation repository.
- **No dependency or plugin is added.** No more than 100 files per pull request.
- **Tests that can fail.** A documents-only plan: a clause is a `git grep` or a `git diff` observation; where a sentence is checked against the code it names, the line is cited.
- **Read every cited item at the head first** and drop what a merge settled.
- **Work to the Done-when.** The question is asked at refine and nowhere else.
- **Restore, do not add:** a clause comes back in the words of `382035ee^1` or of the specification; no new rule, value or test is invented.
- **Not reopened:** the condensation that held (the seven large blocks, the cuts at `01:180,201,212,323`, the circular-pointer fix, DISP-71's scan-limit sentence); no id, anchor or fixture changes.
- **Not this plan's:** production code of any module; the specification text beyond the clauses named; the roadmap and the requirements of the documentation repository.
- **Tests that can fail.** A documents-only plan: a clause is a `git grep`, a `git diff` or a `git cat-file -s` observation.
- **No behaviour changes.** The check's result for any input stays exactly what it is; a mutation made to prove a pin is reverted and reported.
- **Not reopened:** the loop, the eleven pins, the spare-row decision of ADR `core-spi/019`, the D3 draws that held.
- **Not this plan's:** the assembly's registry test, rows and groups (the repository `plan-marshall-mcp`); the detector's issuing a `transaction_id` (PLAN-V2-221); the roadmap and the requirements of the documentation repository.
- **Tests that can fail.** Each new test names the line whose change flips it.

## Claim Labels

**Part A (from PLAN-V2-255 and PLAN-V2-256).**

**Part A (from PLAN-V2-255).**

All lines read at `origin/main` `fbe2bedd` on 2026-12-03 (the leaf's reading; the orchestrator re-read each decisive point at its line).

- OBSERVED: the `Done When` of the finalize package deletes `PM-WATCH-PHASE-54` on task 11's test, task 11 says the test runs once the landing producer exists, and `emit-landing` has no hit in `doc/plans` outside that file — `doc/plans/finalize-pipeline-and-merge.adoc:25,39`
- OBSERVED: task 8 builds the tie rule and the narrowing, `initial-lane-router` task 6 builds the same behaviour — `doc/plans/domain-extensions-and-architecture.adoc:22`, `doc/plans/initial-lane-router.adoc:20`
- OBSERVED: the specification says "resting only on `always_on` legs with zero matches"; task 8 drops the qualifier — `doc/specification/phase-workflows/01-planning-phases-1-2.adoc:414`, `doc/plans/domain-extensions-and-architecture.adoc:22,36,37`
- OBSERVED: "`PM-WATCH-PHASE-54` is built by task 11" — `doc/plans/remediation-units.adoc:36`; the finalize `Done When` says "deleted" — `doc/plans/finalize-pipeline-and-merge.adoc:39`
- OBSERVED: the stall package names `PM-WATCH-LIFE-2` as shared with two packages — `doc/plans/stall-clocks-and-overdue-waits.adoc:35`; the CI-contract package names it — `doc/plans/ci-contract-finalize-operations.adoc:29,33`
- OBSERVED: the sentence and the table it sits beside — `doc/specification/store-schemas/02-workflow-state-store.adoc:78-100,129`, `doc/specification/model-work/08-epic-coordination.adoc:383`, the Landing Envelope's "required when merged" — `doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc:152`
- OBSERVED: `doc/plans/README.adoc` changed at `:235` and `:277` in #714 — `git diff -U0 fbe2bedd^1 fbe2bedd -- doc/plans/README.adoc`
- HYPOTHESIS (the leaf's reading, not re-run): the removed-guard detector of the finalize text is the one `security-audit-and-code-scanning.adoc:8,14-18` already owns — confirm/refute at the head (verify-at-outline); the roadmap items `:682-683` it rests on are in the documentation repository and are read there at `origin/main`
- Verify-first clause: if a merge since `fbe2bedd` settled a statement, the deliverable shrinks to what is left; say so in the landing message.

**Part B (from PLAN-V2-256).**

All lines read at `origin/main` `382035ee` on 2026-12-03 (the leaf's reading; the orchestrator re-read the three decisive claims at their lines).

- OBSERVED: DISP-45 at `382035ee^1` names `role_unqualified` and "asserted on the serialized representation" and "unavailable, cancelled, or refused"; at `382035ee` none of the three occurs — `doc/implementation-watch/model-work.adoc`
- OBSERVED: DISP-51 guard at `382035ee^1` "re-grades only that item while the qualification digest and the corpus revision are unchanged"; at `382035ee` "and only that item is re-graded"; `01-roles-and-configuration.adoc:358` keeps the condition
- OBSERVED: `12-machine-stores.adoc:363` "…are link:…" without a verb
- OBSERVED: DISP-37 carries one "never" at `382035ee`, two at `382035ee^1`
- OBSERVED: sizes 84,537 / 75,859 / 63,344 / 18,771 against ceilings 84,585 / 76,409 / 63,430 / 18,913 — `git cat-file -s`
- OBSERVED: 70 watch anchors and 20 `Fixture::` lines before and after
- HYPOTHESIS (the leaf's reading, not re-run): the remaining items of L3-7 and L3-8 to L3-10 (`landings/PLAN-V2-233.md`) each lost the clause named; confirm/refute each at the head before restoring (verify-at-outline)
- Verify-first clause: if a merge since `382035ee` settled a statement, the deliverable shrinks to what is left; say so in the landing message.

**Part B (from PLAN-V2-257).**

All lines read at `origin/main` `5a526202` on 2026-12-03 (the leaf's reading; the orchestrator re-read each decisive point at its line).

- OBSERVED: the ordering sentence is in the `@return` of `check`; no test has a row both defective and outside the event set — `pm-core/src/main/java/de/planmarshall/core/spi/AwaitingBoundsCheck.java:46-52`, `AwaitingBoundsCheckTest`
- OBSERVED: the class's first sentence and the package text describe the rows of registered primitives only — `AwaitingBoundsCheck.java:22-23`, `pm-core/src/main/java/de/planmarshall/core/spi/package-info.java`
- OBSERVED: `state-catalogue/01:274` reads "an empty list at the root frame" before and after #718 — `git show 5a526202^1:… | sed -n 274p`
- OBSERVED: `"execute.review"` occurs 3 times in `AuditEventTest`, 3 in `StalledScopeDetectorRecordsTest`, once (commented) in `StalledScopeDetectorTest` — `grep -c` at `5a526202`
- OBSERVED: the detector passes no transaction id to `AuditEvent.planStalled` — `pm-runtime/src/main/java/de/planmarshall/runtime/start/StalledScopeDetector.java:425`; `stall-clocks-and-overdue-waits.adoc:15` says "the `plan_stalled` record still carries its own `transaction_id`"
- OBSERVED: the cited engine lines — `WorkflowEngine.java:1076` (class `Run`), `:2042`, `:2046`, `:879`
- HYPOTHESIS (the leaf's reading, not re-run): the audit reader accepts a `plan_stalled` record without `details.transaction_id` — confirm/refute at the head (verify-at-outline), the sentence `store-schemas/12:297` says every record a scope transaction owes carries one
- Verify-first clause: if a merge since `5a526202` settled a statement, the deliverable shrinks to what is left; say so in the landing message.

## Expected Surface

**Part A.**

**Part A.**

- OBSERVED: `doc/plans/finalize-pipeline-and-merge.adoc`, `doc/plans/domain-extensions-and-architecture.adoc`, `doc/plans/initial-lane-router.adoc`, `doc/plans/remediation-units.adoc`, `doc/plans/stall-clocks-and-overdue-waits.adoc`, `doc/specification/store-schemas/02-workflow-state-store.adoc`.
- HYPOTHESIS (edited only where the cell is found): `doc/plans/security-audit-and-code-scanning.adoc`, `doc/plans/README.adoc` (row edits only, R19).

**Part B.**

- OBSERVED: `doc/implementation-watch/model-work.adoc`, `doc/specification/model-work/01-roles-and-configuration.adoc` (only if deliverable 4 finds a lost clause), `doc/specification/store-schemas/12-machine-stores.adoc`, `doc/specification/store-schemas/16-task-queue.adoc`.
- HYPOTHESIS (edited only where the cell is found): `doc/ImplementationWatch.adoc` (a count row only, R19).

**Part B.**

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/AwaitingBoundsCheck.java`, `pm-core/src/main/java/de/planmarshall/core/spi/package-info.java`, `pm-core/src/test/java/de/planmarshall/core/spi/AwaitingBoundsCheckTest.java`, `pm-core/src/test/java/de/planmarshall/core/service/AuditEventTest.java`, `pm-core/src/main/java/de/planmarshall/core/service/AuditEvent.java`, `pm-core/doc/developer/core-service.adoc`, `pm-runtime/src/test/java/de/planmarshall/runtime/start/StalledScopeDetectorRecordsTest.java`, `doc/specification/state-catalogue/01-conventions-generic-conditions.adoc`, `doc/specification/store-schemas/12-machine-stores.adoc`, `doc/plans/stall-clocks-and-overdue-waits.adoc`.
- HYPOTHESIS (edited only where the cell is found): `pm-runtime/doc/adr/runtime-start/018-the-hold-record-carries-position-awaited-and-correlation-ids.adoc`, `pm-core/doc/developer/core-spi.adoc`.

## Dependencies and Sequencing

**Part A (from PLAN-V2-255 and PLAN-V2-256).**

**Part A (from PLAN-V2-255).**

- Depends on: none (PLAN-V2-232 is merged, #714).
- Overlaps with: the gate decides against the in-flight plans at emit. `doc/plans/README.adoc` and the watch files are edited by every documents plan; whichever merges second re-reads its lines.
- Adjacent to: PLAN-V2-230 (the documents of the stall-clocks package), PLAN-V2-233 (condenses the model-work watch files).

**Part B (from PLAN-V2-256).**

- Depends on: none (PLAN-V2-233 is merged, #715).
- Overlaps with: the gate decides against the in-flight plans at emit. `12-machine-stores.adoc` is also in the surfaces of PLAN-V2-230 and PLAN-V2-243; `model-work.adoc` in PLAN-V2-234's; whichever merges second re-reads its lines.
- Adjacent to: PLAN-V2-255 (the package-text residue of PLAN-V2-232, another documents closeout).

**Part B (from PLAN-V2-257).**

- Depends on: none (PLAN-V2-230 is merged, #718).
- Overlaps with: the gate decides against the in-flight plans at emit; `store-schemas/12-machine-stores.adoc` is in the surfaces of PLAN-V2-243 and PLAN-V2-256, `AuditEventTest.java` in PLAN-V2-238's.
- Adjacent to: PLAN-V2-221 (the detector that will issue the `transaction_id`).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-258-closeout-of-230-232-233-package-and-watch-texts.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
