# PLAN-PV-15: The git facade leftovers, second pass: one reading of the range log, the tested recovery of a left branch reservation, the capability refusal of the worktree digest and the guards that keep the facade's mirrors honest

epic: pm-mcp-core-providers
workstream: WS-01-git-contract
lane: runbook
package: none (the specialised leftover plan of the git facade, R22 point 3 revision s3: the two majors and the minors with an effect that the landing of PLAN-PV-13 left without an owner; operator word of 2026-12-15: "yes", to the proposal to stage one specialised leftover plan on `pm-provider-git` holding the two majors and the minors with an effect)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-15-git-facade-leftovers-2.md` and is queued as one row file, `queue/PLAN-PV-15.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It touches the module `pm-provider-git` and its documentation only, so it is disjoint from the CI plans. It is the leftover plan of this surface: a later major of the git facade is appended to it while it is staged (R22 point 3a).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s3 at the staging of this plan), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R24. (R10: every correction is proved by a test that fails first at the head of `main`, and a clause that no test can fail on is not written; R11: ADR numbers are placeholders `NNN` renumbered against `origin/main`; R12 applies only if a deliverable logs a record, none is expected; R03 and R04 do not apply: no HTTP call is added.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-git/doc/developer/provider-git.adoc` (and `provider-git-ported.adoc` and `provider-git-primitive.adoc` only where they state a corrected behaviour); the ADR directory `pm-providers/pm-provider-git/doc/adr/provider-git/` (next free number at the outline, R11; `024` is the highest at `95926c1b`); layout: workstream WS-01.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core` and `cui-testing` of the marketplace bundles `pm-dev-java` and `pm-dev-java-cui`; say in the first progress note which you read.

## Objective

PLAN-PV-13 corrected the refusal classes, the range log, the snapshot of a directory over a file and the release of a left branch reservation, and its landing record (`landings/PLAN-PV-13.md`) found two majors and a few defects with an effect that nobody owns. The range log has three statements of its merge rule that disagree, and its spec asked for a thing that cannot hold. The recovery of a left reservation, the one behaviour of its deliverable, is executed by no test. The worktree digest reads a capability refusal as "unavailable". A release that deletes a reservation whoever holds it carries no warning. The reason tokens the facade mirrors from the library have no guard that notices drift. This plan closes them and changes no signature of the types the consumers read.

## Provenance

- Operator word of 2026-12-15: staging this plan is the answer "yes" to the orchestrator's question after the analysis of PLAN-PV-13; the placing follows the standing rule R22 point 3 (revision s3, the leftover rule of 2026-12-13): no staged plan works on this surface, so this is the one specialised leftover plan of the git facade (PLAN-PV-13, its predecessor, shipped).
- Deliverable 1: `landings/PLAN-PV-13.md` L1-1 (major: the spec of PLAN-PV-13 deliverable 3 contradicts itself on a clean merge of disjoint changes), L2-5 (the Javadoc, the guide and ADR `provider-git/023` say three things), L3-2 (the facade drops that merge where `git log` lists it), and the untested cases of L3-6 (an octopus merge, several prefixes, a root commit).
- Deliverable 2: `landings/PLAN-PV-13.md` L2-1 (major: the stale-reservation recovery is executed by no test), L1-4 (the premise holds by the leaf's reading of the library, so the test was skippable only by choice) and L3-4 (the release deletes a reservation whoever holds it, and the Javadoc has no warning).
- Deliverable 3: `landings/PLAN-PV-13.md` L3-3 (`worktreeSha` catches the superclass of the capability refusal and answers `FAILED` "unavailable", against the class Javadoc, ADR `provider-git/018` and the guide, which say every operation prefixes a capability refusal).
- Deliverable 4: `landings/PLAN-PV-13.md` L3-1 (the capability set mirrored from the library has no guard; the library documents the tokens only as "e.g."), L2-2 (three tests stub the library with the same two tokens the production set contains) and the conformance row for the literals without a comment.
- Deliverable 5: `landings/PLAN-PV-13.md` L2-3 (the prefix clear of `CaptureSnapshots.insert` is killed by no test).
- Deliverable 6: `landings/PLAN-PV-13.md` L3-5 (`transportFailure` is a pure alias with a Javadoc that describes behaviour it no longer has) and L2-6 (the `PM-EXEC-5` row of the traceability omits the release operation and the new test classes).
- Not carried here (kept in the landing record, `default` plan profile): the L1-2 clauses that no test could fail on (they belong to a finished plan), L1-3, L2-4, L2-7, L2-8, L3-6 as far as deliverable 1 does not name it.
- Owed outside (R24): see Standing Constraints.

## Deliverables

Six deliverables, one commit per concern, built in the order 1 to 6. Each one first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **The range log states one merge rule, and the code, the Javadoc, the guide and the ADR say it.** (a) Verify first. Read `ProjectReads.logRange` and `changedPaths` (`:540-582` at `95926c1b`: the filter, the intersection of the per-parent diffs, the drop of an empty set at `:555`), the Javadoc of `GitOperations.logRange` (`:266-272`), `provider-git.adoc` (`:298-304`), ADR `provider-git/023` (the three merge cases), ADR `015`, and `JGitOperationsRangeLogTest`. Reproduce the case of the landing record by hand: local tip A changes `Y`, origin tip B changes `X`, the merge M of both is clean and holds `X` and `Y`; M differs from A on `X` and from B on `Y`, so the intersection is empty, and `git log M ^B -- prefix` lists M because M is TREESAME to neither parent. State in the progress note what the command line lists for it and what the facade lists. (b) The rule (orchestrator decision, about 70 %, overridable by the operator at the outline): keep the code. A merge is listed when it differs from every parent on a path under the prefixes and is then listed with exactly those paths; a clean merge of disjoint changes is not listed because it brings no change its author decided, and the commits that did carry the changes (A and B's side) are listed on their own. The Javadoc of `logRange`, `provider-git.adoc` and ADR `023` then say the same thing, written once in the Javadoc and pointed to from the other two (R05), and each states the one case where the answer differs from the command line, so that the differential test the assembly owes records an exception and not a defect. The wording "differs from every parent" is replaced by the exact set meaning (the paths in which it differs from each parent), so that it cannot be read as "differs from each parent somewhere". The alternative, listing that merge with the union of its per-parent paths, is rejected in the ADR with its reason (it lists paths the author did not decide and breaks the invariant that a listed commit's paths are its own). If the outline finds that the stranded-change guard of PLAN-CL-84 needs the other reading, stop and report it (R07). (c) The tests: the clean disjoint merge of the case above is not listed and A is (it fails at no head today; it pins the rule, and the progress note says so, R10); a three-parent merge, a commit that touches two prefixes, and a root commit under the new `changedPaths` each answer the paths the rule states, derived by hand in the test's comment. No `git` process is started.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The recovery of a left branch reservation is executed against the real library, and the release says what it deletes.** (a) Verify first. Read `JGitOperations.releaseBranchReservation` (`:185-189`), the release contract in `GitOperations` (`:95-104`), ADR `provider-git/024`, `provider-git.adoc`, and in the library (the SNAPSHOT jar, and say which you read) the reservation: its file name (a deterministic `worktree-branch-<sha1 of refs/heads/branch>.lock` in the common directory), who creates it, who removes it, what `BRANCH_CHECKED_OUT` rests on. Say whether a fixture file with that name can be written from a test; the landing record's leaf found it can. (b) Build the test the plan of PLAN-PV-13 skipped: a reservation file left in the common directory makes the next `worktreeAdd` of the branch answer `BRANCH_CHECKED_OUT`; `releaseBranchReservation` answers `OK` with the branch ref; the next `worktreeAdd` succeeds; a reservation of another branch is not released by it; a live checked-out branch (a registered worktree, no reservation file) still answers `NOT_FOUND` and stays blocked. If the file name cannot be derived from the library without reading its private constants, derive it from the library's own documented behaviour (a `worktreeAdd` that is interrupted), or state the assumption in ADR `024` and the progress note and build the closest test the library allows; never a fixture written to fit. (c) The Javadoc of the release operation and the guide state what it does: it deletes the reservation whoever holds it, so a call while a `worktreeAdd` of the same branch runs can drop a live lock and let a second add pass the check; the guard against that is the caller's (call it only when no add of that branch runs), unless the outline finds a smaller correction in the facade, which it then records in the ADR. The ADR `024` statement "without weakening concurrent worktree serialization" is qualified to the same case.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The worktree digest answers a capability refusal as one.** (a) Verify first. Read `JGitOperations.worktreeSha` (`:134-136` at `95926c1b`: it catches `JGitInternalException`, the superclass of `CapabilityRefusedException`), the arms `status`, `commit` and `captureSnapshot` that catch the refusal before the superclass, `logRange`, `captureRefWrite` and the read-only operations that also catch `JGitInternalException`, and the class Javadoc, ADR `provider-git/018` and the guide (the sentence that every operation prefixes a capability refusal). Say per operation whether the library can answer a capability refusal there (an operation that starts no process cannot). (b) Every operation that can reach a refusing file system catches the refusal before the superclass and answers through `capabilityRefused`; `worktreeSha` is one. An operation that cannot reach it keeps its arm, and the sentence "every operation" in the class Javadoc, ADR `018` and the guide is narrowed to the true set instead of left over-stated. (c) The tests: a repository with a clean filter configured and a same-size modification, so that the digest's status read reaches the refusing file system (the construction of `captureSnapshotCapabilityRefused`), answers `REFUSED_BY_POLICY` with `capability refused: process_execution` through `worktreeSha`; it fails at `95926c1b`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The tokens the facade mirrors are tied to the library by a test, and the wording says what is known.** (a) Verify first. Read `GitCoreMapping.CAPABILITY_REASONS` (`:65`, `:158-162`), its Javadoc (`:34-36`, "closed reason tokens"), `CapabilityRefusedException` and `RefusingFS` in the library (the documentation says "e.g."; the SNAPSHOT jar and the checkout may differ, say which you read), `JGitOperationsMockCapabilityTest` (`:36-104`) and the real-library cases of `JGitOperationsCapabilityTest`. (b) The mirrored set is described as the tokens the library emits at the version the build resolves, not as a closed set the library documents; the class Javadoc, ADR `018` and the guide say so. A test ties each token of the set to the library: for each of `repository_hook` and `process_execution` a real stimulus (a present hook, a configured clean filter) produces the token through an operation and the test asserts the prefix, and where a real stimulus exists for an operation that is only stubbed today (`worktreeList`, `fetchCommit`, the release), the stub is replaced by it; where none can be constructed, the test says it is a stub and why. A token the library emits that the set does not contain is the failure the test must be able to show; the progress note states how it would. (c) The literals `remote.git`, `cache.git` and `second-remote.git` of the transport and mock tests carry the one-line comment the rule asks for, or come from the generator.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **The prefix clear of the snapshot is shown by a test that can fail.** (a) Verify first. Read `CaptureSnapshots.insert` (`:181-190`: `entries.subMap(path + "/", true, path + "0", false).clear()`), `readPath` (`:138-164`: a gitlink returns early, a missing path removes the entry) and `JGitOperationsSnapshotTest.fileReplacingTrackedDirectory`. The landing record found that the case passes without the clear, because each tracked descendant is a missing path removed by its own read; the clear matters only for a descendant that `readPath` skips, for example a tracked gitlink under a directory that the worktree replaces by a file. (b) Build that case: a tracked gitlink (a submodule entry) under a directory `d/`, the worktree replaces `d/` by a file `d`; the snapshot holds the file `d` and no entry beside it (or the stated, tested answer if the library or the cache refuses the shape); the test fails if the clear is removed. If the case cannot be constructed (a gitlink cannot be staged under the cache), say so in the progress note and replace the clear by the simpler code that the case does show, or state the clear as defensive in a comment; never a clear nothing can notice, and never a test written to fit.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
6. **The dead indirection is removed and the traceability row says what is verified.** (a) Verify first. Read `JGitOperations.transportFailure` (`:864-869`: it returns `withoutValue(failed)`; its Javadoc describes a transport-specific prefix it no longer has) and its three call sites (fetch, push, `fetchCommit`), and the `PM-EXEC-5` row of `doc/Traceability.adoc` (`:2262-2270`, `:2302-2314` at `95926c1b`: it names `worktreeAdd`, `worktreeList` and `worktreeRemove` only, no `releaseBranchReservation`, and "Verified by" omits `JGitOperationsMockCapabilityTest`, the release tests and the range-log tests of the new cases; ADR `018` is amended but not linked). (b) `transportFailure` is inlined to `withoutValue` at its call sites and the method is removed (a method whose body is another method's call and whose Javadoc says otherwise is not left), unless the outline finds a caller outside the three that the read missed. The row names every operation the facade delegates and links ADR `018`, `023` and `024`; "Verified by" lists the test classes of this plan and of PLAN-PV-13 that verify it.
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `95926c1b`, 2026-12-15); drop what a merge since then settled and name the commit.
- D1: the Javadoc of `logRange`, `provider-git.adoc` and ADR `023` state the same merge rule, the one case where the answer differs from the command line is named in each, the clean disjoint merge is shown not listed and its authoring commit listed, and the three-parent, two-prefix and root-commit cases are each asserted (a test that pins today's behaviour says so in its display name).
- D2: a left reservation file makes `worktreeAdd` answer `BRANCH_CHECKED_OUT`, the release answers `OK`, the next add succeeds, another branch's reservation is untouched, and a live checked-out branch stays blocked; or the progress note and ADR `024` state why the construction is not possible and which test stands in; the Javadoc and the guide state what the release deletes.
- D3: `worktreeSha` answers `REFUSED_BY_POLICY` with the capability prefix for a refused capability (the new test fails at `95926c1b`), and no document says "every operation" for a set that is smaller.
- D4: each mirrored token is produced through an operation by a real stimulus, the wording no longer says "closed", and the literals carry their comments.
- D5: the prefix clear is shown by a test that fails without it, or is replaced or marked by the stated reasoning.
- D6: `transportFailure` is gone and the traceability row names `releaseBranchReservation`, the new test classes and ADR `018`, `023` and `024`.
- **No claim that outruns the evidence:** a behaviour that no test shows is listed as an assumption in the ADR and the landing message, never as met by a fixture written to fit.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green; per-module `test -pl pm-providers/pm-provider-git` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready. The `java:S6539` suppression of ADR `provider-git/011` stays.

## Standing Constraints

Out of scope:

- A new contract operation, a changed signature of a type the consumers read, any change of the library's types or of `git-core` itself (a missing capability is a change request to `git-document-repository`, R24).
- The minors of the landing records not named above, the `SystemReader` of the assembly, and the class-dependency count of `JGitOperations` with its `java:S6539` suppression.

Owed outside (R24):

- `plan-marshall/plan-marshall-mcp` (the assembly): the differential test of the range log against the command-line form (it records the one case deliverable 1 names as an exception), the installation of the library's `SystemReader` before any JGit use, and the reading of the corrected details when it consumes the contract.
- `plan-marshall/git-document-repository`: a distinct library outcome (or an enumerated cause) for the causes of a transport `REFUSED_BY_POLICY`, and a public enumeration of the reason tokens `RefusingFS` emits (the seventh change request beside the six of `54ce78c`, drafted by PLAN-PV-13's landing; deliverable 4 names it where the mirrored set is documented); the plan drafts its text and does not edit that repository.

Operator decisions owed (R07): none. Settled and not open at the outline: the placing of the items (operator word of 2026-12-15); the range-log rule of deliverable 1 is an orchestrator decision at about 70 %, overridable by the operator at the outline; deliverable 2 names its own fallback, deliverable 5 its own.

- **No new dependency or plugin;** no `pom.xml` is edited. Doubles are EasyMock; test data from `cui-test-generator`, a literal only where it is the contract and the test says so.
- **The ADR rule (R11):** each new ADR takes the next free number of `pm-providers/pm-provider-git/doc/adr/provider-git/` at the outline (`024` is the highest at `95926c1b`), renumbered against `origin/main` before finalize and after every rebase. An amended ADR keeps its number. Never assume a number.
- **Condense and point (R05):** a document this plan corrects is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar, read the analysis over plain HTTP (`pullRequest=N`, never `branch=<feature>`). An open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker. Do not suppress a finding inline in place of this route unless the operator has confirmed it.

## Claim Labels

Read at `95926c1b` (origin/main, 2026-12-15); the points marked re-read were re-read by the orchestrator at their lines in the merged tree of the landing, the rest are the analysis leaf's reading.

- OBSERVED (re-read at `95926c1b`): `logRange` walks with `AndTreeFilter(PathFilterGroup, ANY_DIFF)` and `setRewriteParents(false)`, `changedPaths` is the intersection of the per-parent diffs and a commit whose set is empty is dropped (`ProjectReads.java:545-582`, the drop at `:555`); the Javadoc of `GitOperations.logRange` (`:266-272`) and `provider-git.adoc:301-303` say a merge that differs from every parent is listed and `changedPaths` is never empty.
  - verdict: corroborated | checked_at: 55d2a6dbca052bbd38733824cedc324e1b9b49ca | by: pm-mcp-core-providers/cleanup | rescoped: n/a | evidence: ProjectReads.java:545-546,554-555,570-581; GitOperations.java:268-271 and provider-git.adoc:299-303 say never empty; no commit since 945 touched them.
- OBSERVED (re-read at `95926c1b`): the three release tests reach `NOT_FOUND`, `REFUSED_BY_POLICY`, `NOT_A_REPOSITORY` and an `EasyMock` stub that returns `ok(refName)` (`JGitOperationsWorktreeTest:278-329`); the release contract says only "left behind by a process that ended" (`GitOperations:95-103`).
  - verdict: corroborated | checked_at: 55d2a6dbca052bbd38733824cedc324e1b9b49ca | by: pm-mcp-core-providers/cleanup | rescoped: n/a | evidence: JGitOperationsWorktreeTest.java:278-328 reaches NOT_FOUND, refusal, NOT_A_REPOSITORY and an EasyMock stub; no test writes a reservation lock file.
- OBSERVED (re-read at `95926c1b`): `transportFailure` returns `withoutValue(failed)` (`JGitOperations:867-869`); the mock capability tests stub the library with the two literal tokens (`JGitOperationsMockCapabilityTest:36-60`); the prefix clear is `CaptureSnapshots.java:189`.
  - verdict: corroborated | checked_at: 55d2a6dbca052bbd38733824cedc324e1b9b49ca | by: pm-mcp-core-providers/cleanup | rescoped: n/a | evidence: JGitOperations.java:867-869 transportFailure returns withoutValue; mock tests stub the two literals; CaptureSnapshots.java:189 subMap clear.
- HYPOTHESIS (the analysis leaf's reading of the library checkout `673930d`, not the SNAPSHOT jar): `worktreeSha` catches `JGitInternalException` and answers `FAILED` "unavailable" for a refused capability (`JGitOperations:134-136`); the reservation is a deterministic `worktree-branch-<sha1>.lock` file in the common directory that only the library's release removes, and the release deletes it whoever created it (`LinkedWorktrees:73,192-211`); `CapabilityRefusedException` documents its tokens as "e.g."; confirm or refute (verify-first, deliverables 2, 3 and 4).
  - verdict: corroborated | checked_at: 55d2a6dbca052bbd38733824cedc324e1b9b49ca | by: pm-mcp-core-providers/cleanup | rescoped: n/a | evidence: JGitOperations.java:107-136 worktreeSha catches JGitInternalException and answers unavailable (GitCoreMapping.java:219-220); library checkout 673930d: e.g. tokens, LinkedWorktrees.java:180-226 reservation file; jar not read.
- HYPOTHESIS: a tracked gitlink under a directory that the worktree replaces by a file is the one case where the prefix clear of the snapshot matters; whether a gitlink can be staged under the cache in a test is not shown (verify-first, deliverable 5).
  - verdict: unverifiable | checked_at: 55d2a6dbca052bbd38733824cedc324e1b9b49ca | by: pm-mcp-core-providers/cleanup | rescoped: n/a | evidence: CaptureSnapshots.java:138-139 returns early for a gitlink and the snapshot test already builds a GITLINK entry; whether status reports it as touched needs a run.
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts. A point that a merge since then settled is dropped, with the commit named.
  - verdict: unverifiable | checked_at: 55d2a6dbca052bbd38733824cedc324e1b9b49ca | by: pm-mcp-core-providers/cleanup | rescoped: n/a | evidence: A process instruction, not a statement of fact.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitOperations.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitCoreMapping.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java` [append]
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/ProjectReads.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/CaptureSnapshots.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsRangeLogTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsWorktreeTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsCapabilityTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsMockCapabilityTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsTransportTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsSnapshotTest.java`
- `pm-providers/pm-provider-git/doc/developer/provider-git.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git/018-git-operations-stays-the-facade-over-git-core.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git/023-the-range-log-answers-what-the-command-line-form-answers.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git/024-the-branch-reservation-release-is-exposed-on-the-contract.adoc`
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core`, `pm-workflow`, `pm-runtime`, every other provider module, `pom.xml`, `doc/implementation-watch/`, `doc/plans/`, and `doc/specification/` as a whole: deliverable 1 states a range-log rule that the specification does not contradict; if a specification sentence names the other merge rule the outline names the file and the orchestrator re-grounds the declared surface before the emit (R19).

## Dependencies and Sequencing

- Depends on: PLAN-PV-13
- Edge note: this plan corrects what PLAN-PV-13 merged (`95926c1b`), which is shipped.
- It runs beside the CI plans: PLAN-PV-06 and PLAN-PV-08 edit `pm-provider-github` and the other CI providers, and this plan edits `pm-provider-git` alone; only `doc/Traceability.adoc` may be shared, as a plain append.
- It holds no other plan.
- Waits outside this epic: none. The stranded-change guard of PLAN-CL-84 (closure epic) reads the range log and needs no wait; deliverable 1 names the one case where the log differs from the command line.
- It unblocks nothing by itself.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-15-git-facade-leftovers-2.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
