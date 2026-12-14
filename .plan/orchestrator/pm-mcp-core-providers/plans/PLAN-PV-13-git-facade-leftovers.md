# PLAN-PV-13: The git facade leftovers: the refusal classes in every arm, the range log of a merge, the capture of a directory over a tracked file and the stale branch reservation

epic: pm-mcp-core-providers
workstream: WS-01-git-contract
lane: runbook
package: none (the specialised leftover plan of the git facade, R22 point 3 revision s3: the majors that the landings of PLAN-PV-09, PLAN-PV-10 and PLAN-PV-12 left without an owner; operator word of 2026-12-14: "stage the fix plans", "fix the transport and worktree arm", "incorporate the majors as instructed")

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-13-git-facade-leftovers.md` and is queued as one row file, `queue/PLAN-PV-13.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It touches the module `pm-provider-git` and its documentation only, so it is disjoint from the CI plans. It is the leftover plan of this surface: a later major of the git facade is appended to it while it is staged (R22 point 3a).

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s3 at the staging of this plan), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R24. (R10: every correction is proved by a test that fails first at the head of `main`; R11: ADR numbers are placeholders `NNN` renumbered against `origin/main`; R12 applies only if a deliverable logs a record, none is expected; R03 and R04 do not apply: no HTTP call is added.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-git/doc/developer/provider-git.adoc` (and `provider-git-ported.adoc` and `provider-git-primitive.adoc` only where they state a corrected behaviour); the ADR directory `pm-providers/pm-provider-git/doc/adr/provider-git/` (next free number at the outline, R11; `022` is the highest at `ad823100`); layout: workstream WS-01.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core` and `cui-testing` of the marketplace bundles `pm-dev-java` and `pm-dev-java-cui`; say in the first progress note which you read.

## Objective

The analyses of PLAN-PV-09, PLAN-PV-10 and PLAN-PV-12 left five majors of the git facade without an owner. The refusal classes that PLAN-PV-12 set out to tell apart are conflated again in the transport arm and missing in the worktree and `fetchCommit` arms, so the stable-prefix rule that the class Javadoc, the developer guide and ADR `provider-git/018` state is false. The range log lists a merge of the base into the head with the base's own paths, which `git log head ^base -- prefix` does not. The snapshot capture can hold a file entry and directory entries under one name. A crash during `worktreeAdd` can block a branch for good. This plan corrects them. It adds no contract operation unless deliverable 5 finds that the only smaller correction is one, and it changes no signature of the types the consumers read.

## Provenance

- Operator word of 2026-12-14: "fix the transport and worktree arm" is deliverables 1 and 2; "incorporate the majors as instructed" is deliverables 3 to 5, placed under the standing rule R22 point 3 (revision s3, the leftover rule of 2026-12-13): no staged plan works on this surface, so this is the one specialised leftover plan of the git facade.
- Deliverable 1: `landings/PLAN-PV-12.md` L1-1 (the spec had no rule for the transport arm) and L3-1 (`transportFailure` prefixes every `REFUSED_BY_POLICY` of fetch and push as "remote refused"), re-read by the orchestrator at `0a7eacaa`; the tests of L2-1 and L3-3 of the same record belong to it.
- Deliverable 2: the same record, L3-2 (the capability refusals of `worktreeAdd`, `worktreeList` and `worktreeRemove` and the refused remote of `fetchCommit` carry no prefix), and L2-2 (the two pass-through rows `AMBIGUOUS` and `IDENTITY_MISMATCH` of `GitCoreMappingTest` assert a mapping against itself, a test that cannot fail; R22 point 1).
- Deliverable 3: `landings/PLAN-PV-09.md` L1-1 (the spec contradicts itself on a merge commit), L2-3 (`mergeOfTheBaseSide` is named "not listed" and asserts "listed") and L3-1 (`logRange` reads each commit against its first parent, so a merge of the base into the head is listed with the base's paths).
- Deliverable 4: `landings/PLAN-PV-09.md` L3-2 (`CaptureSnapshots.readPath` returns early for a directory before the arm that removes the tracked entry).
- Deliverable 5: `landings/PLAN-PV-10.md` L3-5 (a lead, not re-read by the analysis: the library reserves a branch with a persistent file, a killed `worktreeAdd` leaves it, and `releaseBranchReservation` was left out of the contract while the developer guide tells the operator to use it).
- Not carried here (kept in the landing records, `default` plan profile): every minor, `landings/PLAN-PV-10.md` L3-4 (the process-wide `SystemReader`; the assembly installs the library's reader, an owed-outside item), and the scan gaps of `landings/PLAN-PV-12.md` L3-5 and L2-4.
- Owed outside (R24): see Standing Constraints.

## Deliverables

Five deliverables, one commit per concern, built in the order 1, 2, 3, 4, 5. Each one first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **The transport arm of fetch and push names a class only where the library proves it.** (a) Verify first. Read `JGitOperations.transportFailure` (`:842-845`) and `withoutValue` (`:829`), the call sites in `fetch` and `push` (`:683`, `:700`), the class Javadoc and the Javadoc of `transportFailure` ("the remote the policy does not admit"), `GitCoreMapping.remoteRefused` and `capabilityRefused`, ADR `provider-git/018` and `provider-git.adoc` (the stable-prefix paragraph near `:49-50`), and in the library `git-core` as the SNAPSHOT jar carries it (the checkout of `git-document-repository` may differ; say which you read) the causes of `REFUSED_BY_POLICY` in the transport: the remote the policy does not admit, a text that is not a URL, the push-destination limit (more than one push destination), a refused capability such as a present pre-push hook, and a redirect. Say in the progress note, per cause, whether the library gives a discriminator the facade can read without matching free text (a distinct outcome, a distinct enumerated cause, or a stable documented detail). (b) The rule (orchestrator decision, about 75 %, overridable by the operator at the outline): the facade prefixes the detail of a transport `REFUSED_BY_POLICY` with a class only for a cause that the library distinguishes by such a discriminator; for every other cause the library's detail is passed through un-prefixed, and the class Javadoc, `transportFailure`'s Javadoc, `provider-git.adoc`, `GitCoreMapping`'s Javadoc and ADR `018` say exactly that ("a `REFUSED_BY_POLICY` of fetch and push names no class; read the detail"). No class is derived by matching the text of a message. Where no discriminator exists for the remote policy, "remote refused" is not produced by the transport arm at all and `remoteRefused` is used only where the facade itself decided the refusal (or is removed if no such place exists; a dead case is not left reported as met). A distinct library outcome for the transport causes is a change request to `git-document-repository` and is recorded under Owed outside, not built here. (c) The tests, through `fetch` and `push` and each cause the library can be made to give in a test: a push with a present pre-push hook is not answered "remote refused"; a push with more than one push destination is not answered "remote refused"; a text that is not a URL is not; a remote the policy does not admit carries the class if and only if (b) found a discriminator for it, else it is passed through un-prefixed; `libraryLimitCarriesNoMappingPrefix` is replaced by a test that reaches the library's own limit through the operation (the present test reads the git directory of a working repository and is served by the facade's fallback, so it passes at the base and cannot fail). Each new test fails at `ad823100`. The ADR: amend `provider-git/018` where it states the prefixes.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The worktree arms and `fetchCommit` carry the classes by the same rule, and no mapping test asserts a function against itself.** (a) Verify first. Read `worktreeAdd`, `worktreeList` and `worktreeRemove` (`:100-107`, `:159-167`, `:580`: they pass the library's bare reason through `withoutValue`, for example `repository_hook`), `fetchCommit` (`:706-718`: the library's refused-URL `REFUSED_BY_POLICY` is returned bare while fetch and push of deliverable 1 treat the same class by the rule), `status` and `commit` (`:141`, `:207`: they prefix a capability refusal through `capabilityRefused`), and `GitCoreMappingTest` (`:58-72`: `AMBIGUOUS` and `IDENTITY_MISMATCH` assert `GitCoreMapping::ambiguous` and the identity mapping against themselves; both mappings have callers in `GitIdentity`). Say in the progress note, per operation, which refusal a caller can get and what the detail reads now. (b) Every operation that can answer a capability refusal prefixes it through the one mapping `capabilityRefused` (`worktreeAdd`, `worktreeList`, `worktreeRemove` included), and `fetchCommit` answers its refused remote exactly as deliverable 1's rule says for fetch and push, so a caller can rely on one rule in every arm, not on knowing the operation. The two pass-through rows are replaced by an assertion on the result of an operation that produces them (`GitIdentity`'s paths), or the rows are deleted where no operation reaches them. The class Javadoc, `provider-git.adoc` and ADR `018` then state what is true. (c) The tests, each through the operation that produces the outcome: a capability refusal on `worktreeAdd`, `worktreeList` and `worktreeRemove`, on fetch and on push (a hook present) carries the capability class; the refused remote of `fetchCommit` is answered as fetch's is; the identity rows are asserted on an operation's result. Each new test fails at `ad823100`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The range log lists what `git log <head> ^<base> -- <prefixes>` lists.** (a) Verify first. Read `ProjectReads.logRange` (`:520-560`: each commit is selected by its diff against its first parent, `changedPaths` `:561-577`), ADR `provider-git/015` (the lines that choose "a merge that brings a change under the prefix is listed"), the archived spec of PLAN-PV-09 deliverable 3 (`.plan/orchestrator/pm-mcp-core-providers/plans/archive/PLAN-PV-09-git-trial-merge-diff-hunks-and-path-log.md`: the premise and the Done-when that the landing L1-1 found contradictory) and the sentence of `doc/specification/phase-workflows/08-dynamic-re-planning.adoc` that names the range log, if it states a merge rule, `JGitOperationsRangeLogTest.mergeOfTheBaseSide` (`:138-151`), and how JGit's `TreeRevFilter` and git's default history simplification treat a merge (a merge that is TREESAME to a parent is not listed and only that parent is followed). Say in the progress note which reading the specification, the owed command-line variant (`git log <head> ^<base> -- <paths>`; requirement PM-EXEC-5 allows one variant per integration, and two variants must answer alike) and the consumer (the stranded-change guard of PLAN-CL-84, which names the paths) need. (b) Orchestrator decision (about 75 %, overridable by the operator at the outline): the native operation answers what the command-line form answers. A merge that is TREESAME to any parent under the prefixes is not listed (a merge of the base into the head, without a conflict, brings nothing the head owns); a merge that differs from every parent under a prefix is listed, with as `changedPaths` the paths under the prefixes in which it differs from every parent (the paths its author decided), never the paths of the parent that brought them. The one reading is written once in the Javadoc of `LogRangeInput`/`logRange`, in `provider-git.adoc` and in a new ADR that supersedes the choice in ADR `015`; if a sentence of the specification states the other merge rule, it is corrected in the same pull request and the file is named in the progress note (R05). (c) The tests: head M with parents (local tip, origin tip), base the origin tip, prefix `.marshall/epics/`, answers an empty list (the false positive of L3-1; it fails at `ad823100`); a merge with a conflict resolved under the prefix is listed with only the resolved paths; a plain commit under the prefix and one outside it keep their present answers; `mergeOfTheBaseSide` is renamed and re-asserted so that its name and its assertion say the same thing. The expected lists are derived by hand from git's rules in the test's comments; no `git` process is started (the facade starts none, and a differential test against the command line is the assembly's, Owed outside).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The capture of a directory that replaces a tracked file is consistent.** (a) Verify first. Read `CaptureSnapshots.readPath` (`:135-160`: it returns early at `:144` for a path whose worktree location is a real directory, before the absent-path arm that removes the entry; only the reverse, a link replacing a directory, is handled at `:151`), `CommitPathRefusals.isRefusedLocation` (`:90-91`, a directory is refused), ADR `provider-git/016` and the "keeps both local, defects named" part of ADR `020`, and `JGitOperationsSnapshotTest`. Say in the progress note what the leaf could not show by reading: whether the present answer is a wrong tree or an exception from the cache or the tree writer; build the failing test first and state which. (b) A tracked entry whose path is now a real directory in the worktree is removed from the stage-0 map before the directory's untracked files are added, so a file entry and directory entries never share a name in the in-core `DirCache`; a gitlink (submodule) entry whose path is a directory is left as it is, and the reverse case (a link replacing a directory) stays as it is. The defect statements of ADR `020` and of the developer guide for this operation are removed or rewritten to what remains. (c) The tests: a tracked file `d` replaced by a directory `d/` holding a new file `d/x` snapshots to a tree that holds `d/x` and no entry `d` (it fails at `ad823100` with the answer the progress note names); a tracked directory replaced by a file keeps its present answer; a gitlink is untouched.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
5. **A crash during `worktreeAdd` does not block the branch for good.** (a) Verify first, this deliverable rests on a lead that no analysis re-read. Read `JGitOperations.worktreeAdd` and its mapping of `BRANCH_CHECKED_OUT`, ADR `provider-git/019` (the reason `releaseBranchReservation` was left out of the contract), `provider-git.adoc` (the text that tells the operator to use it), and in the library the reservation file of `JGitWorktreeOperations`: what it holds, who removes it, whether a reservation of a dead process is recognised and whether `releaseBranchReservation` (or an equivalent) exists in the SNAPSHOT jar. If the lead is refuted (the library recovers a stale reservation by itself, or the guide says nothing of the kind), say so in the progress note, build nothing, correct only the document that is false, and report the deliverable as refuted. (b) If the lead holds, the outline picks the smaller of two corrections and records it in an ADR: the facade offers the library's release as a contract operation (the guide already tells the operator to use it), or the facade answers a stale reservation with a distinct stable detail and the guide stops promising an operation the contract lacks. Either way a branch whose reservation was left by a killed process can be used again without a deletion by hand, or the plan states in the guide that it cannot and how the operator recovers it. If the library offers no way at all, stop and report it (R07, R24: a change request to `git-document-repository`). (c) The tests: a reservation left behind (a fixture file that the library writes) makes the next `worktreeAdd` of the branch answer `BRANCH_CHECKED_OUT` at `ad823100`; after the correction the stated recovery works, or the stated detail is asserted; an unrelated reservation of a live add is not released.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `ad823100`, 2026-12-14); drop what a merge since then settled and name the commit.
- D1: a push refused by a present hook or by the push-destination limit is not answered "remote refused"; the class Javadoc, `transportFailure`'s Javadoc, `provider-git.adoc` and ADR `018` state the rule the code follows; no class is derived from a message text; the replacement of `libraryLimitCarriesNoMappingPrefix` fails at `ad823100` (each new test fails there).
- D2: a capability refusal carries the capability class on every operation that can answer one (`worktreeAdd`, `worktreeList`, `worktreeRemove`, fetch, push, status, commit), `fetchCommit` answers like fetch, and no row of `GitCoreMappingTest` asserts a function against itself (each new test fails at `ad823100`).
- D3: a merge of the base into the head is not listed and a merge with a conflict resolved under the prefix is listed with its own paths only; the test whose name said "not listed" and asserted "listed" says one thing; the developer guide, the ADR and any specification sentence state one merge rule (each new test fails at `ad823100`).
- D4: a directory over a tracked file snapshots to one consistent tree; the progress note states whether the base gave a wrong tree or an exception (the new test fails at `ad823100`).
- D5: the lead is shown or refuted; if shown, a left reservation no longer blocks the branch for good, or the recovery is stated and tested.
- **No claim that outruns the evidence:** a behaviour that no test shows is listed as an assumption in the ADR and the landing message, never as met by a fixture written to fit.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green; per-module `test -pl pm-providers/pm-provider-git` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready. The `java:S6539` suppression of ADR `provider-git/011` stays.

## Standing Constraints

Out of scope:

- A new contract operation other than the one deliverable 5 may find unavoidable, a changed signature of a type the consumers read, any change of the library's types or of `git-core` itself (a missing capability is a change request to `git-document-repository`, R24).
- The minors of the three landing records, the `SystemReader` of the assembly, and the class-dependency count of `JGitOperations` with its `java:S6539` suppression.

Owed outside (R24):

- `plan-marshall/plan-marshall-mcp` (the assembly): the differential test of the range log against the command-line form, the installation of the library's `SystemReader` before any JGit use, and the reading of the corrected details when it consumes the contract.
- `plan-marshall/git-document-repository`: a distinct library outcome (or an enumerated cause) for the causes of a transport `REFUSED_BY_POLICY`, if deliverable 1 finds none (a seventh change request beside the six of `54ce78c`); the plan drafts its text and does not edit that repository.

Operator decisions owed (R07): none. Settled and not open at the outline: the placing of the five items (operator word of 2026-12-14); the transport rule of deliverable 1 and the range-log reading of deliverable 3 are orchestrator decisions at about 75 %, overridable by the operator at the outline; deliverable 5 names its own stop condition.

- **No new dependency or plugin;** no `pom.xml` is edited. Doubles are EasyMock; test data from `cui-test-generator`, a literal only where it is the contract and the test says so.
- **The ADR rule (R11):** each new ADR takes the next free number of `pm-providers/pm-provider-git/doc/adr/provider-git/` at the outline (`022` is the highest at `ad823100`), renumbered against `origin/main` before finalize and after every rebase. An amended ADR keeps its number. Never assume a number.
- **Condense and point (R05):** a document this plan corrects is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar, read the analysis over plain HTTP (`pullRequest=N`, never `branch=<feature>`). An open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker. Do not suppress a finding inline in place of this route unless the operator has confirmed it.

## Claim Labels

Read at `0a7eacaa` and `ad823100` (origin/main, 2026-12-14); the points marked re-read were re-read by the orchestrator at their lines in the merged tree of the landing, the rest are the analysis leaves' reading.

- OBSERVED (re-read at `0a7eacaa`, lines re-checked at `ad823100`): `transportFailure` answers `GitCoreMapping.remoteRefused(detailOf(failed))` for a `REFUSED_BY_POLICY` of `fetch` and `push` and `withoutValue(failed)` otherwise (`JGitOperations.java:842-845`, call sites `:683`, `:700`); `status` and `commit` answer `GitCoreMapping.capabilityRefused(e.getReason())` (`:141`, `:207`); `worktreeAdd`, `worktreeList` and `worktreeRemove` answer through `withoutValue` (`:100-107`, `:159-167`, `:580`).
- OBSERVED (re-read in the library checkout `673930d`, which may differ from the SNAPSHOT jar): the library answers `REFUSED_BY_POLICY` for the push-destination limit (`JGitRepositoryOperations:710`), a text that is not a URL (`:789`), the remote policy (`:1146`) and a refused capability such as a present pre-push hook (`:1149-1151`), and for a redirect.
- OBSERVED (re-read at `0a7eacaa`): `libraryLimitCarriesNoMappingPrefix` reads `info.commonDir()` (`JGitOperationsTreeTest:186-200`); `GitCoreMappingTest:58-72` keeps the `AMBIGUOUS` and `IDENTITY_MISMATCH` rows asserting the mapping against itself; both mappings have callers in `GitIdentity` (`:79`, `:96`).
- OBSERVED (re-read at the merge of PLAN-PV-09): `logRange` selects a commit by the diff against its first parent (`ProjectReads.java:546`, `changedPaths` `:562-577`; still at `:520-577` at `ad823100`); `mergeOfTheBaseSide` asserts `List.of(merged)` under a name that says the merge is not listed (`JGitOperationsRangeLogTest:138-151`).
- OBSERVED (re-read at the merge of PLAN-PV-09): `CaptureSnapshots.readPath` returns before the arm that removes a tracked entry when the worktree location is a real directory (`:142`; `:135-144` at `ad823100`), and `isRefusedLocation` refuses a directory (`CommitPathRefusals.java:90-91`).
- HYPOTHESIS: the library gives no discriminator among the five transport causes beyond the free text (the leaf's reading of `JGitRepositoryOperations`); confirm or refute (verify-first, deliverable 1).
- HYPOTHESIS: the present answer for a directory over a tracked file is a wrong tree or an exception from the cache or the tree writer; which of the two is not shown by reading (verify-first, deliverable 4).
- HYPOTHESIS: the reservation file survives a killed `worktreeAdd` and the library has `releaseBranchReservation` (the lead of `landings/PLAN-PV-10.md` L3-5, not re-read); confirm or refute (verify-first, deliverable 5).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts. A point that a merge since then settled is dropped, with the commit named.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitOperations.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitCoreMapping.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitIdentity.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/ProjectReads.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/CaptureSnapshots.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java` [append] (deliverable 5 only, if it adds an operation; the Javadoc of `LogRangeInput` if it lives there)
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsTransportTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsCapabilityTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsTreeTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsWorktreeTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitCoreMappingTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitIdentityTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsRangeLogTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsSnapshotTest.java`
- `pm-providers/pm-provider-git/doc/developer/provider-git.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git/018-git-operations-stays-the-facade-over-git-core.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git/020-the-project-reads-are-matched-to-the-library-per-operation.adoc`
- ADRs, one per decision (new; the `NNN` are the next free numbers at the outline, renumbered per R11; the slugs are the outline's):
  - HYPOTHESIS: `pm-providers/pm-provider-git/doc/adr/provider-git/NNN-the-range-log-answers-what-the-command-line-form-answers.adoc` (deliverable 3; supersedes the choice in ADR `015`)
  - HYPOTHESIS: `pm-providers/pm-provider-git/doc/adr/provider-git/NNN-a-left-branch-reservation-is-recoverable.adoc` (deliverable 5)
- HYPOTHESIS: `pm-providers/pm-provider-git/doc/adr/provider-git/015-the-range-log-is-its-own-operation-with-path-prefixes.adoc` (deliverable 3: a note that a later ADR supersedes the merge choice)
- HYPOTHESIS: `pm-providers/pm-provider-git/doc/adr/provider-git/019-the-commit-with-paths-and-the-worktree-digest-stay-local.adoc` (deliverable 5, if the release operation changes what ADR `019` left out)
- `doc/Traceability.adoc` [append]

Not surface (R19): `pm-core`, `pm-workflow`, `pm-runtime`, every other provider module, `pom.xml`, `doc/implementation-watch/`, `doc/plans/`, and `doc/specification/` as a whole: deliverable 3 corrects the specification's range-log premise only if the outline finds it contradictory in a named part (the premise of PLAN-PV-09 deliverable 3 is stated in the developer guide and ADR `015` of this module; the orchestrator re-grounds the declared surface before the emit if a specification file must be named, R19).

## Dependencies and Sequencing

- Depends on: PLAN-PV-12
- Edge note: this plan corrects the facade and the ADRs PLAN-PV-12 merged (`0a7eacaa`) and the operations PLAN-PV-09 and PLAN-PV-10 merged, which are shipped.
- It runs beside the CI plans: PLAN-PV-05, PLAN-PV-06, PLAN-PV-08 and PLAN-PV-14 edit `pm-provider-ci`, `-forgejo`, `-github` and `-gitlab`, and this plan edits `pm-provider-git` alone; only `doc/Traceability.adoc` may be shared, as a plain append.
- It holds no other plan.
- Waits outside this epic: none. The stranded-change guard of PLAN-CL-84 (closure epic) reads the corrected range log when it lands; it needs no wait.
- It unblocks nothing by itself.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-13-git-facade-leftovers.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
