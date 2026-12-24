# PLAN-CL-105: Landing leftovers: a short landing that can always be repeated, an answer kept until it is received, two statements on grants

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
runner: land-spec
package: none (leftovers of landed packages; no package file is opened)

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. This is the epic's shared leftover plan (R22 item 3 b) since PLAN-CL-104 runs: a later leftover without a similar staged plan is added here while it is staged.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file names, and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20, R24. (R10: every claim is proved by a test that fails first; R13: format versions stay 1; R14 and R15: engine code.)

Plan parameters:

- R06 developer documentation: `provider-git-primitive.adoc` of `pm-providers/pm-provider-git/doc/developer/`, `workflow-task.adoc` and `workflow-land.adoc` of `pm-workflow/doc/developer/`, `core-queue.adoc` and `core-store.adoc` of `pm-core/doc/developer/` where they name the behaviour; one ADR per decision in the directory of its package.
- R12 log message holder: only if a record is needed.
- **Read the skills first (R20).** Those the deliverables name; say in the first progress note which you read.

## Objective

Three plans landed on 2026-12-23 and left four behaviours that stop work or lose something. A short landing that was interrupted at the wrong moment can never be repeated until a person deletes a directory. One missing document stops the removal of all others, and the repeat of a landing that already took effect is reported as a conflict. An operator's answer is lost when the daemon restarts between the offer of the next task and its acknowledgement. The operator who grants an access to an ended plan is told that the plan does not exist, and one specification describes grants that the engine does not have.

## Provenance

- Deliverable 1: `landings/PLAN-CL-66.md` M1. Deliverable 2: the same record, M2 and M3.
- Deliverable 3: `landings/PLAN-CL-48.md` M1 and M2, the rest of the operator's decision D6 (b) of `PLAN-CL-46` (2026-12-19: a delivered answer is durable).
- Deliverable 4: `landings/PLAN-CL-69.md` M1 and M2.

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order.

1. **A short landing can be repeated after a stop at any moment (tests first, R10, R14).** (a) Verify first: re-read `ShortLandingGitPrimitive` (`prepareWorktree`, `clearLeftover`, `discard`, `restore`), `GitOperations.worktreeAdd`, `worktreeRemove` and `commit` with their implementation in `JGitOperations`, the worktree classes of the library `git-core` that the build resolves, State Catalogue 18, ADR `provider-git-primitive/018` and the developer guide at the head of `main`. Two leftovers are never cleared today: a stop while the worktree is being added leaves it locked as `initializing`, and a stop or a failure after the staging leaves the index changed while `restore` puts back files only. The removal then refuses, and every later prepare of that landing ends `worktree_failed`. (b) The set's paths are put back in the index as well as in the files, so a leftover of the second kind is removed by the next prepare and by the `discard` of the same run. (c) A leftover that the library still holds locked as being initialised is not removed by force. The prepare works in another directory of its own for the same landing, and its result names the directory left behind. The next prepare that finds it unlocked, or that can tell that nothing is in it but the base, removes it. (d) What stays: content that is neither the worktree's head nor the prepared change is somebody's edit, is kept, and refuses `worktree_failed` with `leftover_holds_foreign_content`; nothing is removed by force; a lock with another reason is somebody's lock and refuses. (e) Where a step needs a change of the library, no pull request is opened there: the run asks the operator, with the two ways it sees. (f) State Catalogue 18, the Javadoc, the guide and ADR 018 say what is cleared and what is left.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **A removal lands what is there, and the repeat of a finished landing says so (tests first, R10, R14).** (a) Verify first: re-read `land`, `changedDocuments`, `differs` and `unitChanged` of `ShortLandingGitPrimitive`, `ShortLandingGitPort`, `RemovalRequest`, `DocumentsIntake`, `ShortLanding`, `ProjectUnitLanding`, ADRs `provider-git-primitive/019` and `workflow-unit/021` at the head of `main`. (b) A document of a removal that the base branch does not have is left out of the commit; the others are removed. Where the primary checkout still holds it, the result names it in `kept`, so that the operator sees that this original is still there; where it is in neither place it is done and not named. A removal in which no document is on the base answers `nothing_to_land`. (c) A unit that already is what the request wants (the text in place, or the file gone for a removal) is no conflict: the prepare answers `nothing_to_land` for a landing in a worktree and `left` for `landing.files`. The comparison with the expected version comes after it, and any other content is still refused `unit_changed`. (d) The guide, State Catalogue 18 and the register row on the callers of a short landing say what a repeat answers in each of the three landings.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **An answer handed to the next task is kept until that task has received it (tests first, R10, R13, R14).** (a) Verify first: re-read `TaskProtocol` (`wait`, `offer`, `reconcileDeliveredAnswer`, `answerHeld`, `acknowledge`, `restartSweep`, the maps `carriedAnswers` and `handedOn`), `QueueStore.updateAllAfter`, `DeliveredAnswerRecord` with its codec, Model Work 06 § Continuing after a Question and § The Answer in the Next Task, and ADRs `workflow-task/010` and `core-queue/014` at the head of `main`. Today the transaction of the offer deletes the durable record, so a restart before the acknowledgement loses the answer; and a write of the offer that fails marks the answer as handed on, so the next wait deletes the only durable copy. (b) The offer's transaction no longer deletes the record. It binds it to the task it was handed to, durably, and the transaction that acknowledges the offer deletes it. (c) A bound answer is delivered with every offer of its task until the acknowledgement, before and after a restart, and is never handed to a second task. When its task ends without an acknowledgement, the answer waits again for the next task of its scope, role and kind. (d) A failed write of the offer changes nothing: the answer is still waiting. The two maps go where the durable record says the same. (e) A delivered-answer record written before this change is read as unbound. ADR 010 is amended and Model Work 06 says when the answer is dropped.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **A grant to an ended plan is refused as ended, and one specification stops promising more than a grant gives (tests first, R10).** (a) Verify first: re-read `GrantAct.grantToPlan`, `PlanArchive`, Store Schemas 15 § Access Grant Record, Credentials 01 § Cross-Repository Reads and the requirement PM-SEC-2 at the head of `main`. (b) A plan that lies in the project's `archive/` is an ended plan: the act answers `plan_ended` and writes nothing. A plan that is in neither place is still unknown. (c) Credentials 01 says of a start's source: a grant given once covers that start and nothing after it; a grant given for the project covers the reads of that repository as a source of every later start, until the project is released or unenrolled; a plan reads another repository only under its own grant; no grant is withdrawn. That is what PM-SEC-2, Store Schemas 15 and the code say.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-lombok, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-dev-java:java-security
   - Persona: security-expert

**Done when:** every case below fails at the merge base, unless it is marked as a control. (1) A landing stopped while its worktree is being added, one stopped after the staging and one whose commit fails after the staging are each prepared again and land; the first names the directory left behind; no leftover of the second and third stays; controls: a leftover with a person's edit and one locked for another reason still refuse and are unchanged. (2) A removal of two documents of which one is not on the base removes the other and names the first in `kept` while the primary checkout holds it; the repeat of a placing and of a removal of a unit answers `nothing_to_land` for `landing.main` and `landing.pull-request` and `left` for `landing.files`; control: a unit with a third content is refused `unit_changed`. (3) After an offer without an acknowledgement and a restart, the repeated offer carries the answer; after the acknowledgement the record is gone; a write failure of the offer (the queue directory made unwritable) followed by a restart still delivers it; an offered task that ends unacknowledged gives the answer to the next one, and no two open tasks ever hold it. (4) A grant to a plan that ended and was archived answers `plan_ended` with every file byte-equal; an unknown plan is still refused as unknown (control); no sentence of Credentials 01 lets a start's or a project's grant cover a plan, and none names a withdrawal.

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- **The failing run (Orchestrator, 2026-12-23):** where this spec asks that a test fails at an older commit (`820d9a5c`, `5e1cef34e` or a landing's merge), the failing run is made at the merge base of the branch with `origin/main`. A behaviour that is already there is reported as held, with the test that shows it. No old commit is built.
- Out of scope: the callers of a short landing, its wait loop and its credential (the assembly's, `owed-outside.adoc`), the project release (`PLAN-CL-13`), the change set per task (`PLAN-CL-50`), the wiring of the grant check.
- **Settled (Orchestrator, 2026-12-23):** an answer is kept until the acknowledgement, because the operator's decision asks that it survives, and the deletion at the offer was a clause of a spec and not of that decision (~88 %); a leftover locked by the library is walked around and named, because nothing is removed by force and a landing must not wait for a person (~82 %); a document missing on the base goes to `kept` while the primary checkout holds it, because the operator asked for it to be gone (~85 %); the grants follow PM-SEC-2 (~95 %).
- **Operator decisions owed (R07):** none.
- ADR rule: the next free number of each ADR directory at outline time (R11); never assume a number.
- Quality must not fall; no assertion is weakened. No new hand-written double (EasyMock); no dependency or plugin; `pom.xml` is not edited. No `catch` of `Exception` or `RuntimeException` in production code.
- Sonar issues are fixed in a pushed commit. The run dismisses none: a finding it holds to be wrong is put to the operator with its key and reason before the merge (`land-spec`, _Run on your own_; for this plan this replaces the dismissal clause of R18).
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end.
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Claim Labels

Read by the orchestrator at `300bc92df` (2026-12-23); the plan re-grounds each claim at its start.

- OBSERVED: `ShortLandingGitPrimitive.discard` calls `worktreeRemove`, then `restore`, which writes and deletes files and never touches the index, then `worktreeRemove` again; `clearLeftover` ends in `discard`.
- OBSERVED: the library's `worktreeRemove` answers `WORKTREE_LOCKED` for a locked worktree and `WORKTREE_DIRTY` when the status is not clean, and a new linked worktree is locked `initializing` while it is written (read in the sources of `git-document-repository`, not in the resolved artifact).
- OBSERVED: `land` commits all paths of the set that are not kept, and JGit's commit of named paths throws for a path that is in none of its trees (read in the 7.8.0 sources; the build pins 8).
- OBSERVED: `unitChanged` compares the target with the expected version only; the guide says that a repeat under `landing.main` answers `nothing_to_land`.
- OBSERVED: `TaskProtocol.offer` adds the sources of a matched answer to `deletes`, and the `finally` of `wait` adds them to `handedOn` whether or not a record was written.
- OBSERVED: `GrantAct.grantToPlan` reads the status below `plans/` and throws `IllegalArgumentException` when there is none; `PlanEndActs` moves an ended plan to `archive/` under the same lock.
- HYPOTHESIS: a stop during `worktreeAdd` can be provoked in a test through the library's own files; confirm at outline.
- HYPOTHESIS: the prepare can tell the library's `initializing` lock from a person's; `GitOperations.Worktree` carries `locked` without its reason; confirm at outline.

## Expected Surface

- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/primitive/ShortLandingGitPrimitive.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitOperations.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/ShortLandingGitPrimitiveRecoveryTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/ShortLandingGitPrimitiveTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/primitive/ShortLandingRepository.java`
- `pm-providers/pm-provider-git/doc/developer/provider-git-primitive.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/018-a-short-landing-works-detached-in-one-worktree-per-landing.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git-primitive/019-a-removal-deletes-a-document-only-while-it-holds-the-stored-digest.adoc`
- `pm-core/src/main/java/de/planmarshall/core/spi/ShortLandingGitPort.java`
- `pm-workflow/src/main/java/de/planmarshall/workflow/land/ShortLanding.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/land/ShortLandingTest.java`
- `pm-workflow/doc/adr/workflow-unit/021-a-project-level-decision-starts-one-unit-landing-and-writes-no-file.adoc`
- `pm-workflow/doc/developer/workflow-land.adoc`
- `pm-workflow/doc/developer/workflow-unit.adoc`
- `doc/specification/state-catalogue/18-plan-unit-axes-short-landings.adoc`
- `pm-workflow/src/main/java/de/planmarshall/workflow/task/TaskProtocol.java`
- `pm-core/src/main/java/de/planmarshall/core/queue/QueueStore.java`
- `pm-core/src/main/java/de/planmarshall/core/queue/DeliveredAnswerRecord.java`
- `pm-core/src/main/java/de/planmarshall/core/queue/DeliveredAnswerCodec.java`
- `pm-core/src/test/java/de/planmarshall/core/queue/DeliveredAnswerCodecTest.java`
- `pm-core/src/test/java/de/planmarshall/core/queue/QueueStoreTest.java`
- `pm-workflow/src/test/java/de/planmarshall/workflow/task/TaskProtocolFallbackAnswerTest.java`
- `pm-workflow/doc/adr/workflow-task/010-the-fallback-answer-stays-durable-until-the-successors-offer.adoc`
- `pm-core/doc/adr/core-queue/014-the-delivered-answer-record-is-a-durable-sidecar.adoc`
- `pm-workflow/doc/developer/workflow-task.adoc`
- `doc/specification/model-work/06-envelopes-questions-deadlines.adoc`
- `pm-core/src/main/java/de/planmarshall/core/store/GrantAct.java`
- `pm-core/src/test/java/de/planmarshall/core/store/GrantActTest.java`
- `pm-core/doc/developer/core-store.adoc`
- `doc/specification/credentials-and-enrolment/01-provider-credentials.adoc`
- `doc/plans/owed-outside.adoc` [append]
- `doc/Traceability.adoc` [append]
- Read only: `pm-core/src/main/java/de/planmarshall/core/spi/RemovalRequest.java`, `pm-runtime/src/main/java/de/planmarshall/runtime/entry/DocumentsIntake.java`, `pm-workflow/src/main/java/de/planmarshall/workflow/unit/ProjectUnitLanding.java`, `doc/specification/store-schemas/15-screening-and-grants.adoc`

## Dependencies and Sequencing

- Depends on: PLAN-CL-48, PLAN-CL-66, PLAN-CL-69
- Waits outside this epic: none. Deliverable 1 (e) asks the operator if the library must change.
- Overlaps: `core-store.adoc` with most plans; the short landing with `PLAN-CL-13` (its release and its wait) and `PLAN-CL-60` (the removal request of a move). The gate decides at emit; the later plan merges `main` first.

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-105-landing-answer-and-grant-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
