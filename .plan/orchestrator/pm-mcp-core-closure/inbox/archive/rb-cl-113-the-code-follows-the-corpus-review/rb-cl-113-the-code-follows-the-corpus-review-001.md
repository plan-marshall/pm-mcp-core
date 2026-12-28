envelope_version=1
sender_type=plan
sender_id=rb-cl-113-the-code-follows-the-corpus-review
epic=pm-mcp-core-closure
kind=landing
created=2026-12-28T09:53:56Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-113-the-code-follows-the-corpus-review
epic=pm-mcp-core-closure
pr=#1314
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2350
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=10
review_body_findings_handled=10
sonar_open_new_issues=0
```

# Landing: PLAN-CL-113, the code follows the corpus review of 2026-12-26

## Standing rules

Revision s6 (2026-12-22). Rules R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. Executor and
lane at 0.1.2350, no skew.

## Deliverables

All eight are met. The plan landed in two pull requests, because the whole change passed 100 files:

- #1304, part 1, merged as `4cb2e1f19` (2026-12-27): deliverables 1 to 8 except the closing of the work package.
- #1314, part 2, merged as `520c43946` (2026-12-28): deliverable 7c, the work package `finalize-pipeline-and-merge` is
  closed. Its file is deleted, the index has it as `done` without a link, and the seventeen ADRs and the row of
  `doc/Traceability.adoc` link it at the fixed commit `dbd7535`.

The workflow runs on `main` are green for both merge commits (Maven Build, Integration Tests, Scorecard). The worktree
and both branches are removed; the main checkout is on `main` at `520c43946`.

## Hypotheses

- plan-marshall-mcp has no user of the changed constructors: confirmed by `git grep` in its checkout.
- The Java 26 request-timeout hypothesis: not confirmed.
- Premise not reproduced: the seeds the spec names ("fail at the merge base") did not fail at the merge base with the
  seed system property.
- Premise corrected: Domain Extensions 07 § The Published View here does not yet name the revision and the overridden
  value; the body is in the Runtime Model of the documentation repository.

## Findings

- `sonar_open_issues`, part 1 (#1304, every source change of the plan): 0 open at `473a272c5`, quality gate OK, new
  coverage 95.2 %. The first analysis had listed 13 findings no local build shows; all fixed in `1c29a6345`, none
  dismissed.
- `sonar_open_issues`, part 2 (#1314): **no analysis exists**. The pull request changes AsciiDoc only, the docs-only
  skip of `.github/project.yml` leaves out the build legs, and the analysis runs inside one. `read_open_issues` answered
  `undecidable` (`analysis_revision_unavailable`), `gate-status` HTTP 404. The count of 0 in the facts block is the one
  of part 1; for part 2 it is unknown. The user decided on 2026-12-28 to merge all the same.
- Review bodies: 10 findings in part 1 (1 architecture, 1 outside the diff, 8 additional comments), all answered, plus
  9 inline threads; `review-gate` counted the 10 only once the "Additional comments" were present (1 before). Part 2: 0
  body findings, 2 inline threads, both followed.
- A fresh agent's reviews of the fix commits found a real TOCTOU defect and regressions in each round of part 1, and in
  part 2 an index row that read `done` and still named open work.
- Lock audit: the decoy manifest lock (`DecoyPlacement.java:1349`), the leaf key `LockKey.evidenceFailures` missing in
  the list of Store Schemas 13, and the baseline lock held across `git config` subprocesses.
- CodeRabbit was rate-limited five times (2026-12-27 15:57, 17:11/17:26, 17:41, 22:04 UTC; 2026-12-28 02:47 UTC).
  Sourcery refused part 1 for its size.

## Decisions taken without asking

Deliverable 6 (the writer of a catalogue level file):

- A revision of null means no file; the first write has revision 1; the revision starts again after a deleted file.
- `confirmed` must equal the sealed members the change names; the confirmation covers an unset too.
- The audit record is handed over before staging and holds no values.
- A refused file is written again only with `rewritesRefusedFile` and keeps none of its records; refused entries are
  dropped on a change.
- Findings are compared without their pointer; the machine journal is not used; the refusal enum has no wire names.
- A missing project store is refused; a load without a lock manager does not settle a staged pair.
- An empty companion is a torn write; "no sidecar" has its own marker. The first entry of a repeated key is kept. The
  bound of `StagedPair` is the reader's bound.
- The base of an unset must hold the value shown below the member (`EffectiveRecord.overrides`), checked under the lock
  with the write (owed-outside row 62).

Deliverable 8: the lane goes through the port `CommitOwnership`; no new ADR, three amended; the fixture of
`replayedFixNamesTheCurrentCommit` corrected; `Unread` for headless located findings also without a fix.

Deliverable 7 and the pull requests:

- The split into two pull requests.
- The package is linked at the fixed commit `dbd7535`. My first version linked the index, read from "no link leads to
  its file"; CodeRabbit asked for the fixed commit, which leads to no file of the tree and is the form of the other
  closed packages.
- Conflict resolutions: `08-epic-coordination.adoc` in part 1; in part 2 the sentence of `doc/Traceability.adoc` that
  #1317 (PLAN-CL-116) rewrote, taken in its wording with the fixed-commit link.
- Five suggestions of CodeRabbit in part 1 kept with reasons (items 2, 4, 5, 7, 8); it withdrew them.
- Two holds of the merge queue agreed with other sessions (PLAN-CL-108 #1303, PLAN-CL-116 #1317).
- Commits no reviewer saw. Part 1: `cbe1453c8`, `e5759e953`, `9635afa1c`, `59a5d7e4b` and the merges `52994ac76`,
  `473a272c5` (CodeRabbit reviewed `a456cd901`). Part 2: `0b2b9e772` (the fix it asked for) and the merges
  `b093884c1`, `9e7cc5008`, `c3b9a6c20` (it reviewed `f473f414c`).

## Questions asked

- Whether #1314 may be merged although Sonar has no analysis of it. Answer of the user, 2026-12-28: yes.

## Residue

- Sonar never analysed part 2 (above).
- The waiver key `findings:review` overlaps in its grammar with a provider id.
- An unset is not bound to the inherited value beyond the check of owed-outside row 62.
- Readers without a lock manager (`MachineConfigurationCodec`) are owed to the assembly.
- `StagedPair.write` does not check that the sidecar matches the content; a write that fails after staging is completed
  by the next load.
- A directory at the path of a level file reads as absent; a staged name that is no regular file stays forever; a file
  at revision `Long.MAX_VALUE` is frozen; `FileLockManager` creates the lock directory before a refusal.
- The three notes of the lock audit under Findings.
- Runbook: a docs-only last part of a split gets no Sonar analysis, so gate 5 cannot be met as written; the rule of the
  fixed-commit link and the spec's "no link leads to its file" read as a contradiction until a reviewer resolved it;
  `ci pr create` from the main checkout needs `--head`; a closed package's index row can still carry an "Open:" clause.
