# PLAN-CL-04 landing — the generic-catch sweep and the closing minors

PR #944, merge commit `59935bcf0` (2026-12-15; PR #941 was closed unmerged under the reviewer-quota policy before #944 was opened from the
same branch). Lane plan id: `rb-cl-04-conformance-sweep-and-closing-minors`. Harness `opencode`, model `deepseek-v4.1-flash/high`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read the claimed majors at the merge commit
(`git grep "last-resort|last resort"` over `doc/specification`, ADR `doc/adr/035:36-42,90-96`, `JobSettlement.java:213-221`,
`git grep "catch (RuntimeException | Error"` over `pm-runtime/src/main`). Build, coverage, Sonar and the "failing at base" log claims of the
landing message were not re-run. The leaf counted the generic catches in both directions: exactly 23 sites in `src/main` and 23 rows of the
ADR table; every site is a row, every row a site.

## Verdict

The sweep is complete and honest in its count: 23 kept sites, each with a `@SuppressWarnings` and a reason, one narrowed site
(`GitConfigurationListing`, now fail-closed on a malformed `PATH` entry), the SVG declaration check and the transient-failure path of
`IconStore`, the fail-closed `~user` include, the survivor tests and the lock wording of the decoy placement, and the out-of-band edit
refusal of `QuestionLogRecordReader`. The ADR that records the sites says two things the code does not support. 0 blockers, 2 majors, 16
minors. D2, D3 and D4 are met; D1 is met by the letter, its text claims are wrong.

## Majors, placed in a staged plan (PLAN-CL-27, now 6 deliverables)

- M1: ADR `035` class (c) is "a last-resort handler that a specification names", and the `@SuppressWarnings` reasons and Javadoc cite a
  specification section per site (`JobSettlement.java:217-219` "required by the specification's fixed write order at job end";
  `SubprocessJobRunner.java:1534, 1601, 1860, 1891, 2061, 2285`; `StageRunner.java:208, 431, 510`; `IsolationStage.java:197`;
  `StageWorkerJobs.java:437, 453`). `git grep -i "last-resort|last resort"` over `doc/specification` finds nothing; Job Runtime § Write
  order at job end (`01-pipeline-and-subprocesses.adoc:199-215`) and Process Termination (`:120-135`) hold no catch or sink fault, and
  Harness Profiles § How it runs (`01-profile-schema.adoc:367`) none either; only `RoleGrader` got spec text (this PR) and four sites have
  ADRs `runtime-worker/027` and `033`. About thirteen sites carry a citation that does not support "a specification names it"; the
  pre-plan Javadoc of `JobSettlement` said "not one the specification names" and the plan reversed the text, not the fact. Placed:
  **PLAN-CL-27 deliverable 6**.
- M2: ADR `035:93-94` rejects "swallowing the faults" because a last-resort handler "never hides a programming fault from the caller";
  eight `SubprocessJobRunner` sites catch `RuntimeException | Error` (`:1546, 1615, 1865, 1874, 1900, 2072, 2080, 2294`), five of them log
  a WARN and continue (`:1546, :1615, :2072, :2080, :2294`; `:1900` is left to the recovery), and `StageWorkerJobs:445, 461` and
  `WorkerGradingHarness:299, 378` swallow the fault as well, an `Error` such as `OutOfMemoryError` included. The ADR classifies them as
  `RuntimeException` sites and never says `Error`; the Javadocs of `RoleGrader:183-186` and `JobSettlement:214-220` say an `Error` is not
  caught. Placed: **PLAN-CL-27 deliverable 6**.

## Surface

Undeclared files touched, named by the landing: `QuestionLogRecordReaderReadTest.java` and `QuestionFixtures.java` (the spec listed
`QuestionLogRecordReaderTest.java`), `doc/specification/model-work/01-roles-and-configuration.adoc`, ADR `core-role/009`, and
`pm-runtime/src/test/resources/generated-builder-null-placeholders.txt` (`PartAnswer`, to keep the merge-head build green).

## Minors (kept in this record only)

- ADR 035 table: `RoleGrader.java:191` is `:192` (the marker is at `:191`); the narrowed-site locator `:273` is the `Path.of` line, the
  catch is at `:274`. The Context's "eighteen RuntimeException or IOException|RuntimeException sites" includes the eight `| Error` sites.
- The marker `cui-rewrite:disable InvalidExceptionUsageRecipe` still sits on non-generic catches: `DecoyPlacement.java:269, 505, 525, 536,
  557, 595, 686, 706, 839, 862, 1033, 1039`, `StageRunner.java:196`, `BootTimeTicker.java:134`; the spec said the marker stays only on a
  kept site.
- The added `@SuppressWarnings("java:S112")` (`JobSettlement:218`, `StageRunner:208, 431, 510`, `IsolationStage:197`,
  `StageWorkerJobs:437, 453`) suppresses a rule (generic throw) those catches do not trigger; the rule for them is S1181. `StageRunner:510`
  has the reason only in a comment above.
- Stale comments: `SubprocessJobRunner.java:1549` and `:1616` ("listed under PLAN-V2-94") predate ADR 035.
- `includePaths` now keeps resolvable sibling includes beside an unresolvable value, not only `~user`; this has its own test but ADR
  029 and the landing do not record it (`GitMetadataDigest.java:745-757`).
- The SVG encoding regex matches only literal `utf-16`, `utf-32` and the LE/BE suffixes, not aliases (UTF16, UnicodeBig, UCS-2); the
  declaration check copies the whole candidate into a `String` (the 256-byte prefix of an earlier self-review is gone). ADR runtime-launch/015's
  claim that an ASCII-start UTF-16 declaration would hide a DOCTYPE is not verifiable here.
- `resolveProgram` fails closed on any `InvalidPathException` (a quoted PATH entry on Windows would disable the git listing; not a target).
- `QuestionLogRecordReader`: the catch branch `UncheckedIOException | StoreRefusal | IllegalArgumentException` and the journal-exists branch
  have no test; ADR `runtime-question/003` says the check-then-open race is bounded by the writers' scope lock, which a lock-free reader's
  race with a same-user swap is not.
- The new `IconStore` transient-failure test is skipped as root (`assumeFalse`), and `remove()` propagation (ADR 015) is untested;
  `JobConfinementComposerTest.writerKeepsAnInsideWorktreeLinkEntry` has a second assertion on the test's own fixture that cannot fail.
- The landing reports D3(c) as `mutation-after` without saying the test body was strengthened in the same commit
  (`ProfileWorkerEligibilityTest.java:270-294`).
- Not verifiable here: the failing-at-base logs, the scratch-mutation runs, coverage and Sonar.
