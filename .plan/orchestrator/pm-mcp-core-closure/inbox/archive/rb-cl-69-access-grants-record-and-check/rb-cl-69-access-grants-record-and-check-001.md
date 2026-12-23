envelope_version=1
sender_type=plan
sender_id=rb-cl-69-access-grants-record-and-check
epic=pm-mcp-core-closure
kind=landing
created=2026-12-23T22:36:14Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-69-access-grants-record-and-check
epic=pm-mcp-core-closure
pr=#1208
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=20
review_body_findings_handled=20
sonar_open_new_issues=0
```

# Landing PLAN-CL-69: access grants, record and check

Pull request #1208, merged through the merge queue as `300bc92df`. Worktree removed, branch pruned locally and on the
remote, `main` pulled.

## Standing rules

Revision s6 (2026-12-22). Rules applied: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20,
R22. Executor `0.1.2311`, lane `0.1.2316`: a skew in the last number only (distance 5), continued as the owner's
decision of 2026-12-22 allows.

## Deliverables

1. Grant record, strict codec, schema parity: done. `GrantRecord`, `GrantCodec`, `GrantCodecTest`,
   `GrantSchemaParityTest`. `grant-record.schema.json` is unchanged.
2. Three stores, the move, the read for a start, torn tail: done. `GrantLog`, the move inside
   `PendingEntryCreation.move`, `GrantLogTest`, `PendingEntryCreationTest`. The move test was seen failing with the
   move switched off.
3. Operator act: done. `GrantAct` with the four refusals, the audit record `access_granted` owed in the transaction,
   idempotence, and the guards that no `Primitive` implementation depends on the store or the act
   (`PrimitiveGrantIndependenceArchTest` in `pm-core`, `PrimitiveGrantIndependenceTest` in `pm-workflow` and the git
   provider).
4. Check and hold: done. `AccessGrantCheck` in `runtime.workspace`, implements `GrantCheckPort`,
   `AccessGrantCheckTest`.

Documentation in the same pull request: ADRs `core-store/155`, `core-store/156`, `runtime-workspace/001`; developer
guides of `core-store`, `runtime-workspace`, `workflow-primitive`; `store-schemas/15`, `01` and `12`;
`doc/Traceability.adoc`; log listings; package `access-grants` retired; `PM-WATCH-CLI-31` trimmed to what remains;
`doc/plans/owed-outside.adoc`.

## Hypotheses

- The check lives in `pm-runtime` (`runtime.workspace`) and the seam is a port: confirmed.
  `pm-core/.../spi/GrantCheckPort.java:27`; raised as `grant_missing` by `StartSources.java:490-492`.
- The hold's act is registered by the assembly: not verifiable in this repository. `Hold.java:75` has the kind
  `precondition_unmet`; the state catalogue names "granting the access". Owed outside.
- The plan-ended refusal reads the status through an existing port: refuted, as the spec's re-ground says. The
  reader is `WorkflowStatusStore`, with `WorkflowStatus.TERMINAL_PHASES` (`WorkflowStatus.java:189`).
- The surface files: as listed, plus the files named under Decisions.

## Findings

- `sonar_open_issues`: 0 at the merged head `4b310c475`, quality gate OK. Sonar listed 4 findings on the first
  analysis, 1 after the second push and 1 after the third; all fixed, none dismissed.
- CI: the Java 27 build leg failed on the first head. `GeneratedBuilderContractTest` of `pm-runtime` built
  `AccessGrantCheck$Question` with other placeholders than the local run did, so the record needed an entry in
  `generated-builder-null-placeholders.txt` beside the one in the refusal list.
- CodeRabbit reviewed three times. Review bodies: 14 findings in the first, 6 in the second; 20 in all, 20 handled
  (19 fixed, 1 answered and recorded as owed). `review-gate` reported 0 body findings each time; the count is my own.
  Six inline threads, all answered and resolved.
- What the reviews found and the pull request fixed: the act and the check now rest on a verified grant store and a
  verified plan status; a plan in a terminal phase is granted nothing; the move without a creation instant refuses a
  plan whose start holds a grant; the audit record names the operator act (`channel`, `device_id`, `os_principal`),
  and `store-schemas/12-machine-stores.adoc` lists them; `Granted.effective` says whether a line grants already.
- Specification finding: `credentials-and-enrolment/01-provider-credentials.adoc` § Cross-Repository Reads says a
  project grant also covers the project's plans. Deliverable 4 and the layout give a plan its own store only; built
  as the deliverable says. The sentence needs a decision.
- Sourcery refused the pull request by size (4,240 changed lines against its limit of 2,500). It is optional.

## Decisions taken without asking

- "A failed audit write leaves no grant line" is met through the journal: the record is owed before the store is
  touched. A record the sink refuses leaves the line in the file, but the journal stays open and the line grants
  nothing until the recovery hands the record over. Named in the pull request body and ADR `core-store/156`.
- A moved line is told from a plan's own grant by `at` against `created_at`; the move of a plan refuses a start
  grant that is not older than the plan.
- Refusal codes `own_project`, `project_not_enrolled`, `plan_ended`, `access_not_read`.
- The entry's grant store is created by the first grant and is a fifth path of `PendingEntryStore.storePaths`.
- The "archived plan" path is the project target; the schema has three target shapes.
- The primitive guard in `pm-workflow` and the git provider reads class files with the JDK's class-file API; no
  ArchUnit was added there, so no dependency was added.
- `Operator` is reused from `WaiverRecord`.
- `PM-WATCH-CLI-31` stays, with a `Remaining` part.
- `grant_missing` is documented in `workflow-primitive.adoc`; no `pm-workflow` ADR was written.
- Stale "four stores" Javadoc was corrected in `CreateScopeSequence` and `PendingEntryRecordsSweep`, outside the
  listed surface.
- After the reviews: the audit record gained the three identity details and the specification line was changed with
  it; `Granted` gained `effective`; `WorkflowStatusStore` gained `readVerified`; a terminal plan is held by the check.
- Commits no reviewer saw: `fddac9f99` (the fixes of the second review), `0e38ff941` (one `throws` clause of a test
  fixture) and the merge of `main` `4b310c475`. CodeRabbit had reached its review limit; the lane marks its review
  complete after handling.
- Builds at the merged head `4b310c475`: `verify -Ppre-commit` green with no rewrite, `verify -Pcoverage` green,
  `verify -Pintegration-tests -pl pm-runtime -am` green. `-pl pm-core -am` on its own last ran at `fddac9f99`.

## Questions asked

None.

## Residue

- Owed to `plan-marshall-mcp` (in `owed-outside.adoc`): the `grant-access` verb and the web act, the registration
  of the hold's act, the wiring of every access path through the check, the admission that tells a start whose plan
  is created from one still pending, and showing the operator a grant whose audit record is owed.
- Not changed: the entry of a creation cut after the plan's commit and before the workspace's keeps its grant store
  until the entry is removed. The check answers what the store says; the caller decides whether it is still a start.
- `GrantLog.forStart` is kept although the check reads the two stores itself.
- Runbook: see the message to the user (builder-contract placeholders differ between local and CI; module test
  patterns; `main` moving during long gates).
