# PLAN-CL-129: A text stalls no supervision, and what two landings left

epic: pm-mcp-core-closure
workstream: WS-11-worker-and-job-runtime
lane: runbook

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later leftover on a similar location is added here while it is staged, up to six deliverables (R22 item 3).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. (R10: a test holds a list of the specification as a literal; a changed section and that literal are changed together. "Tests first" in a deliverable means: every claim is proved by a test that fails first.)

Plan parameters:

- R06 developer documentation: `core-store.adoc` of `pm-core/doc/developer/` and the guide there that describes `SecretRedactor`; `runtime-worker.adoc`, `runtime-start.adoc` and `runtime-question.adoc` of `pm-runtime/doc/developer/`; `workflow-epic.adoc` and `workflow-primitive.adoc` of `pm-workflow/doc/developer/`. ADRs: one for the places a masking names (beside the ADRs of the redactor); amend `core-store/185`, `workflow-epic/021`, `workflow-primitive/003` and `runtime-start/039`, whose statements the deliverables change.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

Since PLAN-CL-126 each text a worker writes is masked by a search whose time doubles with every masked place. A worker that prints thirty lines with a password stops the supervision of every worker, and it takes no intent to do so. This plan removes that first. It also puts right what the landings of PLAN-CL-126 and PLAN-CL-128 left: a tool result of a real harness that never becomes an entry, a drain that one failing participant ends with everything still running, a commit of a decomposition that is refused for ever after an unrelated change, a stale act that brings a committed draft back, an identifier of an epic that is never checked, and a proposed change the clients are promised and nobody stores.

## Provenance

- The landings of PLAN-CL-126 (#1377, `8651bbdae`) and PLAN-CL-128 (#1386, `4a82cc25e`), read in three layers at `4d3f4aab5` on 2027-01-01: `landings/PLAN-CL-126.md` (B1, M1 to M4) and `landings/PLAN-CL-128.md` (M1 to M3, the false statements).

## Deliverables

6 deliverables, one commit per concern, in this order. Deliverable 1 comes first because it is a blocker on `main`.

1. **Masking a text takes a time that grows with the text, and keeps what is no secret (tests first; blocker).** (a) Verify first: re-read `SecretRedactor.redactText`, `redactTextParts`, `redactionSpans`, `alignRedacted`, `redactKeyBlockContinuation`, `redactKeyBlockParts`, and in `ActivityEventMapper` `blockTexts`, `admittedLine` and `wholeBlockText`. (b) `redactTextParts` gets the places of the masked spans from the masking itself, pass by pass, and maps them to the parts; `redactionSpans` and `alignRedacted` go. (c) A text in one part is answered exactly as `redactText` answers it, behind the end of a key block left open before it. (d) A secret over several lines (a key block, a quoted value), and a text that holds the word `[redacted]` itself beside a secret, mask the secret alone; what stands before and behind it stays, in every part. (e) Nothing is masked less than today: a credential split over two parts is masked in both. (f) The whole text of a line, which the reply of a chat and the state of an open key block are fed from, keeps the blocks apart, so that a label at the start of one block is not glued to the end of the one before (`done` and `password=…`), and a credential split over two blocks is still masked; how both hold, the outline decides. (g) `redactKeyBlockParts` and `redactKeyBlockContinuation` stay only if production code calls them. The Javadoc of `ActivityEventMapper.map`, `redactTextParts` and `WorkerActivityPump.finish` and `runtime-worker.adoc` say what happens: a report of an off-track signal that fails at the end of an attempt is not made again.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A tool result is measured where the harness gives no size (tests first).** (a) Verify first: re-read Harness Profiles 01 (_Events, mapped per harness_), `ActivityEventMapper.toolResult`, `ProfileValidator` (the events), the schema's `tool_result`, and the shipped profiles of pm-mcp-clients, whose `claude` names `/size`. (b) The pointer `size` may name the size, a whole number as today, or the content: of a text the runtime takes the length of its UTF-8 form, of an array or an object that of its JSON form. The content itself goes nowhere, neither into the entry nor into a log. (c) Harness Profiles 01 says so, with the lines of a real `claude` `user` message as the example (`type`, `tool_use_id`, `content`, `is_error`). (d) The register names for pm-mcp-clients the pointers of the `claude` profile: the member `blocks`, `size` on the content, `is_error`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
3. **A drain ends its participants whatever one of them does (tests first).** (a) Verify first: re-read Runtime Lifecycle 01 (the drain), `RuntimeDrain` (`runningSnapshot`, `pollRunning`, `watchRunning`, `lifecycle`, `runOnce`, `call`), `DrainParticipant.running`, and the announcer `RuntimeControl` hands in. (b) A participant whose `running()` throws counts as one that cannot be read: the list is incomplete, one log record names the participant, and every phase of the drain runs for it and for the others. This holds for the first read, the watcher and the status. (c) The announcement is made without the lock of the drain: a listener that blocks holds up neither the drain's timeout nor a withdrawal nor a read of the state. No announcement begins after the end of the drain or a withdrawal; one that had begun may finish. (d) The participants are read outside that lock as well. (e) The time between two announcements is measured by a clock that does not go backwards. (f) The Javadoc of the port and ADR `runtime-start/039` say what holds. The catch of (b) follows the form `call` has; a new site is recorded in ADR 035.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
4. **An act on a draft that is gone is a `conflict`, and a commit that ended stays ended (tests first).** (a) Verify first: re-read `DecompositionDraftStore.write`, `delete`, `committedMatches`, `ReviewDraftStore.write`, `DecompositionCommit.commit`, `ReviewCommit.requireStoredDraftMatches`, and ADRs `core-store/185` and `workflow-epic/021`. (b) While no draft is stored, a write names `0`; any other revision is refused `conflict` with the last revision and no draft, in both stores. The new draft takes the number after the last one, as today. A client that was open over a committed draft therefore brings nothing back. (c) A decomposition whose commit deleted the draft is read as done when it is repeated with the same draft, whatever changed in the ledger since (the automatic mode, a row that started, a follow-up in `spec.md`); the mark of the deletion says that a commit made it. The digest over the ledger and the comparison with it go. A draft discarded without a commit is never read as done. (d) Every other agreement to a draft that is not stored is a `conflict` and no `IllegalStateException`, in both commits; so is a review draft of the same revision and another content. (e) The ten tests of `DecompositionCommitTest` that say "is not read as applied" cannot fail for what they name: each is replaced by one that can, or goes with the code it was for. (f) Filesystem Layout 03 and Store Schemas 13 name the files `decomposition-revision`, `review-revision` and `decomposition-committed`, Store Schemas 04 the rule of the revision and what outlives a draft; the ADRs and `core-store.adoc` no longer contradict themselves about the first write.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The identifier of an epic is checked like that of a plan (tests first).** (a) Verify first: re-read the Identifier Registry (the rows `plan_id` and `epic_id`, the link identifiers), State Catalogue 09 (`start-epic.ready`, `start-epic.create`), Phase Workflows 01 (_No Reuse While Live, Archived, or Staged_), `StartGate.recheck`, `PlanLocationPort`, and where this repository lists the live and the archived epics of a project. (b) The re-check takes the identifier of an epic as well: one a live, archived or deleted plan or epic or a waiting row has is refused `plan_id_taken`, with a free alternative. A plan is refused, and offered no alternative, whose name an epic has. An epic place that cannot be read counts as taken, without an alternative. (c) The port says that it answers for plans and epics; what this repository can answer is built here and not left to the assembly. (d) `start-epic.ready` names the alternative and `commit_refused` as `start.ready` does. (e) Phase Workflows 01 says that an identifier a waiting row holds is refused `epic_pointer_mismatch` and gets no alternative. (f) The Identifier Registry and Hypermedia Format 02 say that the link of a consent state carries the consent kind behind the colon. (g) Tests hold an alternative that is unreadable half-way and the exhausted search.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer
6. **The proposed change of a review is stored, and the registers say what is there (tests first).** (a) Verify first: re-read Local API 02 of plan-marshall-documentation (_Reading_ of a register, `read_back`), Model Work 08 (_The operator's dispositions_), `ReviewDraft.propose`, `accept`, `discard`, `instructAgain`, and the codec and the schema of the draft. (b) The draft holds the one proposed change that waits for the operator's answer, with its item and the proposed disposition; `propose` stores it, the three answers remove it, and each raises the revision. The schema changes under its version (R11: the ADR names the new digest, the pin follows). (c) `owed-outside.adoc`: the row of `review.pmwf` names the stored member; the row of PLAN-CL-128 names `onboard_run` as the retained member the store has (`WorkflowStatus` has no `onboardRun()`) and, for the two new members of the state representation, the closed schemas of `pm-api` (pm-mcp-clients); the change of `SettingsConflict.currentValue()` to an `Optional`; the optional `remember` of a runtime upgrade and the reading of a closed decision (`status`, the answer, `already_answered`); the adapter of the location of an epic; that `WorkerProtocol.offTrack` returns for a final refusal and throws only for a failure worth repeating. (d) One test per type of question sends a whole body through `AnswerBodyReader` and `DecisionAnswerEndpoint` and reads the record it stored; no refusal repeats the operator's words, also where they stand in the name of a member.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:java-security, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:** (1) a text with 1,000 lines `password=…` is masked line by line within a bound the test states, as one part and as many; the time of twice the lines is about twice; the text `Here:`, a key block over three lines, `Done.` keeps `Here:` and `Done.`; for generated texts the one-part answer equals `redactText`, and no secret of a split text stays readable; `done` and `password=…` in two blocks reach the reply masked; (2) a recorded `user` line with two results gives two entries with the length of their contents and the failure flag, a whole number still counts as the size, and the content stands in no entry and no log; (3) a participant that throws at each of its reads leaves a drain in which every other one was stopped, ended and closed, and the state says the list is incomplete; a listener that never returns leaves the drain to end within its timeout, a withdrawal to succeed and the state readable; (4) an act with the revision of a committed draft is a `conflict` and stores nothing; a commit repeated after its last step is read as done after the automatic mode, a row and `spec.md` changed; an older agreement after the commit is a `conflict`; (5) the identifier of a live epic is refused for an epic and for a plan, and no offered name belongs to an epic; (6) a proposed change survives a restart and is gone after each of the three answers; every type of question is stored through its body.

## Standing Constraints

- **Runner (operator, 2026-12-30): the runbook lane** (`plan-marshall:runbook-lane`). "At outline" or "at refine" in this spec means before the code that builds on the point is written; "the first progress note" is the lane's progress file. One pull request; if the change would pass the 100 files a review covers, the lane asks the operator before it splits it. No deliverable is left out: where a "Done when" cannot be met as written, the lane asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit, the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- **Settled for deliverable 1 (Orchestrator, 2027-01-01):** the masking tells where it masked; the places are never worked out afterwards by comparing two texts, because that is where the run time comes from and what gives up on a secret over several lines (~90 %).
- **Settled for deliverable 2 (Orchestrator, 2027-01-01):** the runtime measures the content the pointer names, because a real result line of `claude` carries its content and no size; only the number leaves the mapper (~85 %). If a recorded line in this repository or in pm-mcp-clients shows a size after all, the run says so and builds the measuring all the same.
- **Settled for deliverable 4 (Orchestrator, 2027-01-01):** `0` names that there is no draft, whether or not there ever was one, and any other number needs a stored draft; so a fresh first write and an act of a client left open differ (~85 %). The mark a commit leaves at the deletion proves the commit, since the deletion is its last step; what the ledger became afterwards is not asked (~85 %).
- **Settled for deliverable 6 (Orchestrator, 2027-01-01):** the draft of a review holds the proposed change that waits for the operator, because the contract of the clients reads it from `review.json` and a restart would lose it otherwise (~80 %).
- **Operator decisions owed (R07):** none.
- Out of scope: the unit texts, the routes, the adapters of the assembly and the shipped profiles (plan-marshall-mcp, pm-mcp-clients); the other minors of `landings/PLAN-CL-126.md` and `landings/PLAN-CL-128.md`; `SupervisionPass` (PLAN-CL-121).
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number, and look at the open pull requests for one that takes it.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin. No `catch` of `Exception` or `RuntimeException` in production code beyond the sites ADR 035 records; a cited line that moves is derived again. No test writes below the real home of the machine it runs on, and no test opens a document R10 names.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gate run as the lane says (its section _Build gate_): a full `verify` outlasts the shell's bound on this host, so its split form is used where the bound expires. Targeted `-Dtest` and per-module runs serve the work before the gate and replace none of it.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

- OBSERVED: `alignRedacted` goes on after its first solution to prove that there is no second, and for n equal lines tries every subset: 18 masked lines take 131,072 calls.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: SecretRedactor.java:1103-1137; the search counted with the same rule outside the build
- OBSERVED: every text of a worker runs through it, also with a profile that names no `blocks`.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ActivityEventMapper.java:206, :220; WorkerActivityPump.java:605, :649; SupervisionPass.java:256
- OBSERVED: a text that cannot be aligned, or that holds `[redacted]` itself, is masked whole.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: SecretRedactor.java:1063-1068
- OBSERVED: `toolResult` gives no entry unless the pointer names a whole number, and the shipped profile of `claude` names `/size`.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ActivityEventMapper.java:436-440; pm-mcp-clients origin/main, profiles/claude.json, headless.events
- OBSERVED: `runningSnapshot` calls `participant.running()` without the guard every other phase has, before the first `stopAdmitting`.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: RuntimeDrain.java:320, :635
- OBSERVED: the listener is called while the monitor of the drain is held.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: RuntimeDrain.java:352-380
- OBSERVED: with no draft stored, a write is compared with the last number issued, which is that of the deleted draft.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: DecompositionDraftStore.java:119-132; ReviewDraftStore.java:112-125; DecompositionDraftStoreTest.java:259
- OBSERVED: a commit whose draft is gone is read as done only if the header, the rows and `spec.md` are byte for byte those it left.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: DecompositionCommit.java:219-222, ledgerWitness
- OBSERVED: the identifier of an epic is `null` in the re-check, which then asks nothing, and `PlanLocation` reads the directories of plans alone.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: StartGate.java:411, :637; PlanLocation.java, locate
- OBSERVED: `ReviewDraft.propose` returns a value and changes no draft; no schema has a member for it.
  - verdict: corroborated | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: ReviewDraft.java:195-198; review-draft.schema.json
- HYPOTHESIS: nothing in this repository but the re-check needs the location of an epic by its identifier.
  - verdict: unverifiable | checked_at: 4d3f4aab5 | by: pm-mcp-core-closure/analyze | rescoped: n/a | evidence: read at the outline

## Expected Surface

- `pm-core/src/main/java/de/planmarshall/core/queue/SecretRedactor.java`
- `pm-core/src/test/java/de/planmarshall/core/queue/SecretRedactorTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/ActivityEventMapper.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/ActivityEventMapperTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/worker/WorkerActivityPump.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/worker/WorkerActivityPumpTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/RuntimeDrain.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeDrainTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/DrainParticipant.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/start/RuntimeControl.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/start/RuntimeControlTest.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java`
- `pm-runtime/src/main/java/de/planmarshall/runtime/question/AnswerBodyReader.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/question/AnswerBodyReaderTest.java`
- `pm-runtime/src/test/java/de/planmarshall/runtime/question/DecisionAnswerEndpointTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/DecompositionDraftStore.java`
- `pm-core/src/test/java/de/planmarshall/core/store/DecompositionDraftStoreTest.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewDraft.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewDraftCodec.java`
- `pm-core/src/main/java/de/planmarshall/core/store/ReviewDraftStore.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReviewDraftStoreTest.java`
- `pm-core/src/test/java/de/planmarshall/core/store/ReviewDraftSchemaParityTest.java`
- `pm-core/src/main/resources/de/planmarshall/core/store/review-draft.schema.json`
- `pm-core/src/test/java/de/planmarshall/core/config/ConfigFileKindPinTest.java`
- `pm-core/src/main/java/de/planmarshall/core/spi/PlanLocationPort.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/DecompositionCommit.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/DecompositionCommitTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/ReviewCommit.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/ReviewCommitTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/epic/ReviewProposals.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/epic/ReviewProposalsTest.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/primitive/StartGate.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/primitive/StartGateTest.java`
- `pm-core/doc/developer/core-store.adoc`
- `pm-runtime/doc/developer/runtime-worker.adoc`
- `pm-runtime/doc/developer/runtime-start.adoc`
- `pm-runtime/doc/developer/runtime-question.adoc`
- `pm-workflow/doc/developer/workflow-epic.adoc`
- `pm-workflow/doc/developer/workflow-primitive.adoc`
- `pm-core/doc/adr/core-store/185-the-epic-drafts-carry-a-revision-and-refuse-a-stale-write.adoc`
- `pm-workflow/doc/adr/workflow-epic/021-the-decomposition-commit-reads-the-stored-draft-at-the-agreed-revision.adoc`
- `pm-workflow/doc/adr/workflow-primitive/003-the-refused-start-names-a-free-alternative.adoc`
- `doc/specification/harness-profiles/01-profile-schema.adoc`
- `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- `doc/specification/filesystem-layout/03-project-store.adoc`
- `doc/specification/identifiers/01-general-rules-and-registry.adoc`
- `doc/specification/hypermedia-format/02-link-grammar.adoc`
- `doc/specification/phase-workflows/01-planning-phases-1-2.adoc`
- `doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc`
- `doc/plans/owed-outside.adoc`
- `pm-runtime/doc/adr/runtime-start/039-the-draining-list-is-read-from-the-participants-and-announced-at-most-once-a-second.adoc`
- `doc/specification/store-schemas/13-leases-integrity-testing.adoc`
- `doc/adr/035-the-generic-catch-sweep-narrows-or-records-every-site.adoc`
- `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none.
- Overlaps: `harness-profiles/01`, `runtime-worker.adoc` and the register with PLAN-CL-123, in other sections, so it may run beside it and the later one merges `main`; `core-store.adoc`, the register and the pins with PLAN-CL-124, which runs: bookkeeping. The Identifier Registry, `workflow-epic.adoc`, `workflow-primitive.adoc` and `RuntimeLogMessages` with PLAN-CL-127, so one after the other. `WorkerActivityPump` stands beside `SupervisionPass`, which PLAN-CL-121 changes: the later one reads it again. Not beside PLAN-KIT-18 of `pm-mcp-core-kit` (the same stores), PLAN-SE-08, PLAN-SE-19 or PLAN-SE-20 of `pm-mcp-core-shared-engine` (they rename across the same files). Store Schemas 04 (_Epic Drafts_ here, _Build Rows_ there) and the pins with PLAN-AR-38 of `pm-mcp-core-architecture`, which was emitted on 2027-01-01: one document in two sections and bookkeeping, so they may run together and the later one merges `main`.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-129-a-text-that-stalls-no-supervision.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
