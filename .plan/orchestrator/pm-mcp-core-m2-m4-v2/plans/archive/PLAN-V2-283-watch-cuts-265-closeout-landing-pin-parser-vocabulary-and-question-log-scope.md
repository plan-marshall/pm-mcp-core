# PLAN-V2-283: The closeouts of PLAN-V2-258, 265 and 262: the model-work watch cuts, the refusal branches, the landing pin, the parser vocabulary and the question-log scope

epic: pm-mcp-core-m2-m4-v2
workstream: WS-11
origin: PLAN-V2-259 Deliverables 12 to 16, not built when 259 shipped Deliverables 1 to 6 (#804); the operator's decision of 2026-12-08 to land the tested half and leave the rest to a follow-up, staged in two plans of at most five deliverables (standing rules r9); the landings of PLAN-V2-258, 265 and 262 and the handle-open answers of 2026-12-08 on Watch 227
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-283-watch-cuts-265-closeout-landing-pin-parser-vocabulary-and-question-log-scope.md` and is queued as one row file, `queue/PLAN-V2-283.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names:
> the emitted command is a one-line pointer and carries no brief, so every per-plan carry is
> authored here and the epic-wide rules are in `standing-rules.md`, read first.
> See `persona-plan-orchestrator/standards/orchestration-model.md` for the tier and
> hand-off contract.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`; from another repository: `/home/oliver/git/pm-mcp-core/.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md`). They bind this plan exactly as if they were written below. Say in the first progress note that you read them.

Rules that apply to this plan: R05, R06, R08, R10, R11 (only if an ADR is amended), R12 (no message), R14, R19, R20.

Plan parameters: R06 developer documentation `pm-core/doc/developer/core-store.adoc`, `pm-runtime/doc/developer/runtime-question.adoc`, `pm-workflow/doc/developer/workflow-plan.adoc` and `workflow-scenario.adoc`; ADR `pm-workflow/doc/adr/workflow-plan/021` (amended with a stamp if deliverable 14 changes the pin) and `workflow-verify/047`; layout WS-11. R12 — none.

**Read the skills first (R20).** `java-core`, `javadoc`, `junit-core`, `cui-testing`, `java-null-safety` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read. R20 applies to every test line this plan touches.

## Objective

**Residue of PLAN-V2-259 (cut from it on 2026-12-08, standing rules r9; 259 shipped Deliverables 1 to 6 as #804).** Five small closeouts of landings that no plan owns: the cuts PLAN-V2-258 made to the model-work watch (deliverable 12), the refusal branches no test reaches in the closeout of the PLAN-V2-265 landing (deliverable 13), the landing pin that does not see a variant merged without a sub-workflow call (deliverable 14, the operator decided answer A), the parser's question-class vocabulary spelled a second time beside the enum (deliverable 15), and the scope of the question log read (deliverable 16, with the `JobLog` Javadoc residue and the `ent-` lead, which the operator narrowed on 2026-12-08: the `ent-` half is delivered by `LockKey.scopeIdentifier` since PLAN-V2-216 and only the `JobLog` Javadoc residue is left of it). The text of each deliverable keeps its original number from PLAN-V2-259.

## Deliverables

All references are read at `fa361838` or the head named in the claim and re-read at the head of `main` before editing; drop what a merge since then settled and name the commit.

12. **The cuts PLAN-V2-258 made to the watch for headroom the later ceiling made moot (residue of PLAN-V2-258, `landings/PLAN-V2-258.md`, #737 `6743a0fd9`; added on the thirteenth pass under R22).** Read each line at the head first; drop what a merge since then settled and name the commit. (a) **A normative clause cut and its pointer false.** The `PM-WATCH-DISP-85` Guard at `17ef8c5d1` (`doc/implementation-watch/model-work.adoc:608-616`) said "Matched control: every template shape of the fixture profile and every profile `pm-api` ships still conforms"; the merged Guard (`:580`) says "the remaining shapes, the `argument_rejected` guard and the matched control are stated at the ADR and § Launch Contract", but ADR `runtime-launch/014`, `04-worker-launch.adoc` and `01-profile-schema.adoc` hold no such clause (`git grep -i "matched control\|template shape"` over them finds none). Read which test pins the control (`pm-core` `ShippedProfilesTest`, `pm-runtime` `WorkerVectorCheckTest`; name it), restore the clause in the Guard, and make the pointer say only what the ADR and the section hold. Q2(A) of 258 allowed cutting narrative, never a clause of the guard. (b) **Two more clauses of a Guard.** The `PM-WATCH-DISP-29` Guard lost "a decision is announced on the event stream of its scope" and "however long it waits" (merged `:436-448`); read whether `doc/specification/model-work/06-envelopes-questions-deadlines.adoc` states them in these terms, and restore what it does not. (c) **The provenance the Source lines lost.** The condensation cut the repository path and the `link:…evaluation.adoc#results[Evaluation Reference]` link from the `Source::` lines that read `model-work/01-roles-and-configuration.adoc § The Model Caller` and `requirements/02-workflow.adoc § PM-WF-15`, and the intro sentence "Many items carry measured plan-marshall data that the PM-MIG-5 cost comparison …"; the watch is 87,914 bytes at `c5f1627a5` against a ceiling of 100,000 that is recorded nowhere in the repository, so the space is there: restore each path and link, and say in the watch's header where its size limit is recorded or that it has none (the operator's word of 2026-12-04 is not a repository text). The anchor set (the 70 of `382035ee^1` plus `PM-WATCH-DISP-87`, added by #741 `f7a67ff05`, so 71 at `c5f1627a5`) and the `Fixture::` lines (20) stay equal to `382035ee^1` plus that one anchor.
   - Skills: pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: documenter
13. The closeout of the PLAN-V2-265 landing (#755, landings/PLAN-V2-265.md): the refusal branches no test reaches and the specification wording the lane weakened (tests first, R10; documents; no production behaviour change except a seam a test needs, which is R07: ask at refine)
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: implementer
14. The landing pin sees a landing variant that is merged without a sub-workflow call (latent layer-3 defect of the PLAN-V2-265 landing; production fix, test first; one ask at refine, R07)
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java:javadoc
   - Persona: implementer
15. The parser's question-class vocabulary is derived from the enum, not spelled a second time (CodeRabbit's outside-diff finding of the PLAN-V2-262 landing; one production line and its parity test)
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
16. The scope of the question log read: a plan id of the entry form is no longer read as an entry (the ent- prefix lead), and the JobLog Javadoc that repeats the three size comparisons
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Not in this plan:** Deliverables 7 to 11 of PLAN-V2-259 (they are PLAN-V2-282); the minors of the 259 landing (`landings/PLAN-V2-259.md`, F1 to F11, R22).

**Done when:**
- Build: `verify -Ppre-commit` (rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `test -pl pm-core,pm-runtime -am`; per-module runs with log ids if a full run exceeds the host's bound.
- Deliverable 12 holds at the head of `main`: the `PM-WATCH-DISP-85` Guard states the matched control and every pointer of the three Guards names a place that holds the clause (`git grep -i "matched control"` over the watch finds the clause, and none of the three pointers names a file that lacks it); the two `PM-WATCH-DISP-29` clauses are in the watch or in the section the Guard names; the `Source::` lines carry their paths and the evaluation link again; the anchor set and the `Fixture::` count equal `382035ee^1`; `git cat-file -s` of the watch is below the limit the header names.
- Deliverable 13: Each item is re-read at the head of main first and dropped when already met (the items marked lead were not re-read by the analysis). (a) CheckoutScripts.requireRegularFile: a test for the FIFO and device refusal and one for the view == null branch, and a test that fails when the after-open re-read is deleted (CheckoutScriptsTest.refusesWhatIsNoRegularFile has no FIFO case; R10 holds for the first check only); the failing scratch run of each is reported; if the after-open re-read cannot be reached without a seam, ask at refine (R07) or state in the Javadoc why it cannot be tested, and do not delete it; the minor L3-2 (the re-read looks at the name through the parent handle, not the opened channel) and M-1 (a file deleted between check and open now reads as 'is a regular file') are stated in the Javadoc or fixed. (b) SetupRunDerivationTest: the two changed combinations (recorded ASPECT with entry INTEGRATIONS, and no config directory) each have a case that fails when its branch is reverted (lead). (c) The specification wording: the lane weakened 'every path into Phase 5' to a statement about paths that pass the plan phase in 04-ast-node-model.adoc:206 and 03-q-gate-and-execute.adoc, which deliverable 1(a) of PLAN-V2-265 did not ask for: restore the sentence or record the operator's decision to weaken it with its reason in the same file; ADR workflow-verify/047 gives two reasons the verifier's LaneEntryIds precedent contradicts (it cites a test fixture as 'the specification's own plan unit' with an elided path, and it rejects the sub-graph guard because 'the compiled invariant reads no lane' although LaneEntryIds encodes lanes statically): correct both (lead). (d) The two CodeRabbit threads left unresolved on the merged PR #755: state the INV-PLAN-1 scope limit at 03-q-gate-and-execute.adoc:95, and give the restart descriptions for a consultation task at workflow-scenario.adoc:203; each is read first and answered with the change or a reason. (e) The lane's report named a MachineConfigurationStore production change and a lone-CR behaviour change that the diff does not hold: no action here beyond the landing record; the correction of any document that repeats either claim is part of this item. The Done-when of the plan is met when each of (a) to (d) is a pushed change or a stated reason and every new test is reported against its failing scratch run.
- Deliverable 14: Re-read first at the head of main (the analysis re-read PlanInstanceComposer.java:511-519 at the merge commit a55b18b08; PLAN-V2-266 edits the same test class and workflow-plan.adoc, so read what it left). landingVariantIn finds a variant only through a SubWorkflowCall, while LandingStepComposition merges the bound variant's finalize.* states without a call: for such an instance version the pin returns empty and the landing facts pass unpinned at the seven landing-immune events, so the immunity of ADR workflow-plan/021 is inert for that shape. The ask at refine (R07), one question with the evidence: (A) the pin also finds a variant that the composition merged without a call, so the immunity holds for the merged shape and the limit paragraph of workflow-plan.adoc (275-276: the limit travels with the merge's wiring into the assembly, which is owed) is rewritten to say what is pinned; (B) the pin stays as is and the paragraph and ADR 021 state the limit as a decided one with the reason. The implementation of the answer, test first: under (A) a test with an instance version whose landing variant is merged without a call and a changed variant at one of the seven immune events, which fails at the head (the failing run is reported) and passes with the change; a separate control with a called variant holds at the head and must keep holding; under (B) a test that pins the documented limit so a later change cannot drop it silently. The tests of PlanInstanceComposerTest for the seven events keep their count; no other behaviour changes.
- Deliverable 15: Re-read first at the head of main (the finding is the landing's, landings/PLAN-V2-262.md, #741 f7a67ff05; the orchestrator read only the line named here; drop what a merge since then settled). WorkflowParser.java:145 spells QUESTION_CLASSES = Set.of("clarification", "review", "task", "setup", "ask") a second time beside the enum QuestionRecord.QuestionClass (CLARIFICATION, REVIEW, TASK, SETUP, ASK; pm-core) and the QuestionClassRegistry of pm-workflow; the outline reads all three and picks the one source the parser derives from (the enum's wire names through WireName, or the registry), and says why. The parser derives its set from that source, with no second spelling. Test first with a matched control: a test fails on a scratch mutation that adds a member to the enum (or removes one) while the parser is unchanged, and the existing parser tests keep their count and stay green; a question class the enum does not name is still refused with the parser's existing refusal reason. Scope-bloat rationale: this is one production line and one test in a plan that is otherwise parity pins; it is appended to 259 because it is the only staged plan about question records, and the outline may cut it into its own plan.
- Deliverable 16: Re-read first at the head of main (the lead is from the 2026-11-28 handle-open, operator answer 2; the orchestrator read QuestionLogRecordReader.java:175-196 at c02b698e7; drop what a merge since then settled). (a) QuestionLogRecordReader.resolve (:175) parses the scope id as an EntryId first (:179-182); a plan or epic whose id has the entry form (ent- followed by hex, EntryId.parse) is therefore read as a workspace entry and never reaches the plan and epic directories (:184-196). The outline reads EntryId.parse and the plan-id grammar, finds out whether such a plan id can be created at all (a plan id the grammar forbids closes the lead with a test that pins the refusal at the creation site, no change here), and otherwise decides the order of the two reads or a refusal of the colliding id, and says why. Test first, with the matched control: a plan directory whose id has the entry form is (read as its plan, or refused with the named reason) and a workspace entry id still reads as an entry; the test fails on the scratch mutation that restores the entry-first order (a log id). (b) The JobLog Javadoc at JobLog.java:218-226 and :248-252 states the three size comparisons (the length the channel reported first against the observed length, the bytes the reads returned against that length, a second size() against the first) once, and the other place points to it; the sentence about a log that shrank and grew back to at least the first length is kept where it is true. No behaviour change in (b). Scope-bloat rationale: one small production decision and one Javadoc edit, appended to 259 (the staged plan whose surface names JobLog) on the operator's word of 2026-12-06; the outline may cut it into its own plan.

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled (name the commit). Deliverables 13 to 16 each open with a re-read clause; the items marked lead were not re-read by the analysis.
- **Tests first (R10)** for every behaviour pin; the failing run id of each is in the progress note.
- **Work to the Done-when.** Do not stop to ask the operator which part to continue with. Deliverable 14's question was answered A (pin the merged variant) on 2026-12-08 and is not reopened.
- **Every carried item gets an outcome** in the landing message and the pull request: adopted, split off to a NAMED plan, or dropped, each with its reason.
- **Not reopened:** the predicate "exactly the entry form" (`EntryId.parse` present) and the entry-first order of the reader (ADR `core-store/092`, amended by PLAN-V2-259 #804); the assembly's plan-id derivation refusal (owner-register E31) is owed in `plan-marshall-mcp`.
- **No dependency or plugin is added.** No more than 100 files per pull request. Sonar: an open finding is fixed in a pushed commit, or dismissed ONLY ON THE OPERATOR'S SELECTION through `sonar_rest transition`.

## Claim Labels

**Part B (from PLAN-V2-236).**

- OBSERVED: the reader resolves the entry before the plan and epic scopes and keeps the null-id, the ambiguity and the not-an-identifier answers for every other id — `pm-runtime/src/main/java/de/planmarshall/runtime/question/QuestionLogRecordReader.java:175-196`; the Javadoc of `requireProjectId` still says `LockKey.workspace` is the one owner of the rule for project, plan and epic — `:92-95`
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: QuestionLogRecordReader.java:175-198 resolve parses EntryId first (:179-182); requireProjectId Javadoc :92-95 unchanged
- HYPOTHESIS: a legacy record that carries an entry-form scope fails at the lock-key step and, for an LLM job, inside the settlement transaction — confirm/refute at `pm-runtime/src/main/java/de/planmarshall/runtime/job/SettlementStep.java` § the `lockKey(scope)` call (`:249`) (verify-at-outline; the leaf could not settle it by reading; it decides only a sentence of 4(a), never code)
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: SettlementStep.java:245-249 withTerminalWorker acquires store.lockKey(job.scope()) for a Kind.LLM job; JobRecordStore.java:164-168 throws for the entry form

**Part B (from PLAN-V2-214).**

- OBSERVED: The sweep-test and BuildOutputParser lines hold as quoted, but WorkerSupervisor.java:327-336 moved (register :427, spacing().ended in the !started finally :432-436; re-scoped at 69595c5c5 after #761) and StartSpacingInterleavingTest has no wall-clock thresholds (HarnessStartSpacing(Duration,LongSupplier) :82, LONG_BOUND :64), so deliverable 11(b) is settled. (re-scoped at 4e0ee0cfb)
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Now matches main: WorkerSupervisor.java register :427 and spacing().ended in the !started finally :433-434; HarnessStartSpacing :82; StartSpacingInterleavingTest injected clock so 11(b) is settled

- Verify-first clause: if a statement of deliverable 12 was corrected by a merge since `11ec6b72`, the deliverable shrinks to what is left; say so in the landing message.
  - verdict: corroborated | checked_at: 236d18bf35275a5c378d19aa59838215134523aa | by: pm-mcp-core-m2-m4-v2/cleanup | rescoped: n/a | evidence: Condition not met: ADR 014 unchanged since #641; 04-worker-launch.adoc:162 and Traceability.adoc:1301 still say names each tool once

## Expected Surface


- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/config/CheckoutScriptsTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/config/CheckoutScripts.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/setup/SetupRunDerivationTest.java`
- OBSERVED: `doc/specification/phase-workflows/03-q-gate-and-execute.adoc`
- OBSERVED: `doc/specification/workflow-dsl/04-ast-node-model.adoc`
- OBSERVED: `pm-workflow/doc/developer/workflow-scenario.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-verify/047-the-plan-entry-start-guard-is-cut-over-the-land-lane.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/plan/PlanInstanceComposer.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/plan/PlanInstanceComposerTest.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-plan.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-plan/021-the-landing-variant-is-checked-where-the-composition-binds-it.adoc`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/dsl/WorkflowParser.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/dsl/WorkflowParserTest.java`
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/question/QuestionLogRecordReaderTest.java`
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/question/QuestionLogRecordReader.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/job/JobLog.java`
- OBSERVED: `doc/implementation-watch/model-work.adoc`

Not surface (R19): `doc/plans/README.adoc`, `doc/adr/README.adoc`

## Dependencies and Sequencing

- No dependency: PLAN-V2-259 (Deliverables 1 to 6) is merged (#804); the entry-form reservation it states is at the head.
- Overlaps with: PLAN-V2-282 (the other half of the cut; the watch `doc/implementation-watch/model-work.adoc` is the one file both may touch); PLAN-V2-266 edits `PlanInstanceComposerTest` and `workflow-plan.adoc` (deliverable 14 reads what it left). The gate decides at emit.
- Owed outside this repository: the assembly's plan-id derivation refuses an entry-form id (owner-register E31).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-283-watch-cuts-265-closeout-landing-pin-parser-vocabulary-and-question-log-scope.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source, tests and documents. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
