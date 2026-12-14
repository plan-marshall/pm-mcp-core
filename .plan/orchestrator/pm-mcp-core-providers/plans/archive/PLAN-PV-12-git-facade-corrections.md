# PLAN-PV-12: The git facade is corrected where the landing of PLAN-PV-10 found it wrong: the empty path that throws, the cache read that opens another repository, the refusal classes the type move collapsed, the start point of an existing branch and the guard of the single opening point

epic: pm-mcp-core-providers
workstream: WS-01-git-contract
lane: runbook
package: none (a fix plan; operator word of 2026-12-13 ("yes") on the question whether to stage a one-answer fix plan for the layer-2 and layer-3 majors reported by the analysis of `landings/PLAN-PV-10.md`)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-12-git-facade-corrections.md` and is queued as one row file, `queue/PLAN-PV-12.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It touches the module `pm-provider-git` and its documentation only, so it is disjoint from the running CI plans.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R24. (R10: every correction is proved by a test that fails first at the head of `main`; R11: ADR numbers are placeholders `NNN` renumbered against `origin/main`; R12 applies only if a deliverable logs a record, none is expected; R03 and R04 do not apply: no HTTP call is added.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-git/doc/developer/provider-git.adoc` (and `provider-git-ported.adoc` and `provider-git-primitive.adoc` only where they state a corrected behaviour); the ADR directory `pm-providers/pm-provider-git/doc/adr/provider-git/` (next free number at the outline, R11; `020` is the highest at `933e4ca8`); layout: workstream WS-01.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core` and `cui-testing` of the marketplace bundles `pm-dev-java` and `pm-dev-java-cui`; say in the first progress note which you read.

## Objective

The analysis of PLAN-PV-10 (merged `933e4ca8`) read the facade that now stands on `de.cuioss:git-core` on three layers and found defects the lane did not. This plan corrects the ones the operator chose: a path that is refused but named by nothing, a cache read that can answer from the wrong repository, two refusal classes that the type move folded into one, a changed behaviour of an existing branch that no record states, and a guard that proves less than it claims. It adds no operation and changes no contract signature; the contract keeps the library's `GitResult` and `GitOutcome`.

## Provenance

- Operator word of 2026-12-13 ("yes"): stage a one-answer fix plan for these findings of `landings/PLAN-PV-10.md`, each re-read by the orchestrator at its line in the merged tree `933e4ca8`: L3-1 (the empty commit path), L3-2 (the cache read), L3-3 (the collapsed refusal classes), L2-1 (the start point of an existing branch, with `GitOperations:436`) and L3-6 (the guard of the single opening point).
- Not carried here (kept in the landing record, `default` plan profile): L3-4 (the library's process-wide `SystemReader` can still start `git` once per JVM; the assembly must install the library's reader, so this is also an owed-outside item of `plan-marshall-mcp`), L3-5 (the branch reservation file after a crash during `worktreeAdd`, and the released-reservation operation the contract does not carry), and every minor (L3-7 to L3-17, L2-2 to L2-9). A deliverable that touches one of them anyway says so in the progress note.
- Not carried either: the PLAN-PV-09 layer-3 majors (the range-log merge rule and the capture directory over a tracked file), which the operator has not ordered fixed; ADR `provider-git/020` keeps both operations local with the defects named.
- Owed outside (R24): the assembly `plan-marshall-mcp` reads the corrected details when it consumes the contract; it is told through the epic's watches, not by an edit of its spec.

## Deliverables

Five deliverables, one commit per concern, built in the order 1, 2, 3, 4, 5 (the guard last, so it guards the final opening code). Each one first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **A refused path is named, and no blank detail reaches the library.** (a) Verify first. Read `JGitOperations.commit` (`:181-216`, `refusedCommitPath` `:519-526`), `CommitPaths.isRefusedText` (`:38-45`), `ProjectReads.readTreeAt` (`:174`) and `blame` (`:226`), and the library's `GitResult.of` (`GitResult.java:56-57`, a blank detail is refused with `IllegalArgumentException`). Say in the progress note which call of this module can reach `GitResult.of` with a blank detail: the path `""` is the known one; sweep every other call that passes a caller-supplied text as the detail. (b) A refused path answers `PATH_REFUSED` with a detail that is never blank and that still names the path where it has one (for the empty path, a fixed wording such as `empty path`; the outline picks it and the ADR states it). The three known sites (`commit`, `readTreeAt`, `blame`) and every further site the sweep finds go through one helper, so the rule has one place. (c) The tests: for `commit`, `readTreeAt` and `blame`, the empty path answers `PATH_REFUSED` with a non-blank detail; one test per further site found. Each fails at `933e4ca8` (an exception or `FAILED`, not `PATH_REFUSED`). The ADR: the detail rule of a refused path, recorded as one decision.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **A cache read opens the cache and nothing around it.** (a) Verify first. Read `JGitOperations.readFileOfWorkingRepository` (`:739-772`, opened through `openRepository` at `:744`), `CommitPathRefusals.open` (`:169-181`, which walks up with `findGitDir` when the root holds no `.git`), and the base `readFile` at `933e4ca8^` (it opened `setGitDir(cache)` only). Say in the progress note which callers pass a cache path that can be absent or empty (`JGitSourceRepository`, the corpus read). (b) The read of a git directory that belongs to a working repository opens that directory itself, on the library's `RefusingFS`, through the single opening point (a second method of `CommitPathRefusals`, or a parameter of `open`, as the outline finds smaller; no second place names a builder). An absent or empty directory below a working tree answers `NOT_A_REPOSITORY`, never the enclosing repository. (c) The tests: a cache path that is no git directory and lies below a working tree answers `NOT_A_REPOSITORY` for `readFile`; the two existing pinning tests of the working-repository read stay green; a matched control: the walk-up restored makes the new test fail. Each new test fails at `933e4ca8`. The ADR: amend `provider-git/018` where it describes the working-repository read.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The refusal classes the type move folded together are told apart again.** (a) Verify first. Read `GitCoreMapping` (`:55-165`: `remoteRefused` `:135`, `capabilityRefused` `:147`), the call sites of both, the library's own `REFUSED_BY_POLICY` causes (the invalid branch name, the 16 MiB limit, more than one push URL), the class Javadoc (`:28-33`) and ADR `provider-git/018` (`:46-51`), which say every lost class keeps a naming prefix. Say in the progress note which former classes (`REMOTE_ORIGIN_MISMATCH`, `CAPABILITY_MISSING`) still have no discriminating detail, and whether a caller (`JGitSourceRepository`, the primitives) reads the text. (b) `remoteRefused` and `capabilityRefused` carry a stable prefix in the detail, as `unknownRevision` and `pathNotFound` do, so a caller can tell a refused remote from a missing capability from a limit of the library; the library's own causes stay un-prefixed. The Javadoc and ADR `018` then state what is true. Where a mapping method has no production caller (`rejected`, `leaseRefused`, `remoteRefused` if so found), the outline either wires it where the library's outcome reaches the facade or removes it; it does not leave a dead case reported as met. (c) The tests: each prefix is asserted at the facade, through the operation that produces the outcome, not by the mapping against itself; the three pass-through rows of `GitCoreMappingTest` that assert an identity function against itself are replaced by an assertion on the result of an operation. Each new test fails at `933e4ca8`. The ADR: amend `provider-git/018`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **The start point of an existing branch is recorded as it now behaves.** (a) Verify first. Read `JGitOperationsWorktreeTest.existingBranch` (`:198-213`, which passed an unknown start point at the base and now passes `HEAD`), `GitOperations.WorktreeAddInput` (`:430-440`, "ignored for an existing branch"), and the library's start-point check (the library refuses an unknown start point even when the branch exists, before the attempt). Say in the progress note what the library does for each combination of an existing or new branch with a known, an unknown and an absent start point. (b) Orchestrator decision (2026-12-13, about 70%): the library's stricter behaviour is kept, no shim is added (pre-1.0, `CLAUDE.md`); the Javadoc of `WorktreeAddInput` is corrected to say the start point is checked even for an existing branch; the behaviour change is recorded as one decision in ADR `provider-git/019` (amended) or a new ADR, as the outline finds smaller. The operator may override it at the outline. (c) The tests: a worktree for an existing branch with an unknown start point answers `NOT_FOUND` (the pin of the new behaviour, which replaces the silent edit); one with a known start point succeeds. The test fails at `933e4ca8` only if the Javadoc claim is read as a contract; the outline states in the progress note what in the repository fails at the base (the missing record is a documentation gap, so the check is the documentation read and the pinned answer).
   - Skills: pm-dev-java:java-core, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
5. **The single opening point is guarded by what it claims.** (a) Verify first. Read `SingleOpeningPointTest` (`:25-77`: four builder substrings at `:38-39`, and `contains("RefusingFS")` at `:65-66`), `CommitPathRefusals.open(Path, FS)` (`:169`, which accepts any `FS`), and the library's `RefusingFS`. Name every way JGit opens a repository that the scan does not see (`Git.init(`, `Git.cloneRepository(`, `new Git(`, `RepositoryCache`, `FileKey`, a submodule open). (b) The scan names every opening construct the outline found, and the "built on `RefusingFS`" check proves the opening point passes the library's file system to the builder, not that the file contains the word; a caller that hands the opening point another `FS` is refused by the type or by the test (the outline picks the smaller). (c) The tests: a matched control for each construct: a source text that names it is refused by the scan; the opening point itself passes. No new dependency (no ArchUnit): the scan stays a JUnit test over the sources.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `933e4ca8`, 2026-12-13); drop what a merge since then settled and name the commit.
- D1: `commit`, `readTreeAt` and `blame` with the empty path answer `PATH_REFUSED` with a non-blank detail, and no site of the module can pass a blank detail to the library (each new test fails at `933e4ca8`).
- D2: `readFile` on a cache path that is no git directory below a working tree answers `NOT_A_REPOSITORY` (the new test fails at `933e4ca8`).
- D2 (kept): the working-repository read of a working repository's git directory is served as before, by the two existing pinning tests unchanged.
- D3: a refused remote and a refused capability carry different stable details at the facade, asserted through an operation; the Javadoc and ADR `018` say what the code does; no mapping method is left without a caller and without a note.
- D4: the Javadoc and the ADR state the start-point behaviour for an existing branch; a test pins the refusal of an unknown start point and the acceptance of a known one.
- D5: the scan refuses a source naming each opening construct of the list, with a matched control, and the opening point is shown to pass the library's file system, not only to name it.
- **No claim that outruns the evidence:** a behaviour that no test shows is listed as an assumption in the ADR and the landing message, never as met by a fixture written to fit.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit), `verify -Pcoverage` green; per-module `test -pl pm-providers/pm-provider-git` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready. The `java:S6539` suppression of ADR `provider-git/011` stays.

## Standing Constraints

Out of scope:

- A new operation, a changed contract signature, any change of the library's types or of `git-core` itself (a missing capability is a change request to `git-document-repository`, R24).
- The leads L3-4 and L3-5, the minors of `landings/PLAN-PV-10.md`, and the PLAN-PV-09 majors.
- The class-dependency count of `JGitOperations` (D4(f) of PLAN-PV-10) and the removal of its suppression.

Owed outside (R24): the `SystemReader` installation of the assembly (`plan-marshall-mcp`), as in the landing record of PLAN-PV-10.

Operator decisions owed (R07): none. Settled and not open at the outline: the fix plan (operator word of 2026-12-13); the keeping of the library's start-point behaviour is an orchestrator decision, overridable by the operator at the outline.

- **No new dependency or plugin;** no `pom.xml` is edited. Doubles are EasyMock; test data from `cui-test-generator`, a literal only where it is the contract and the test says so.
- **The ADR rule (R11):** each new ADR takes the next free number of `pm-providers/pm-provider-git/doc/adr/provider-git/` at the outline (`020` is the highest at `933e4ca8`), renumbered against `origin/main` before finalize and after every rebase. An amended ADR keeps its number. Never assume a number.
- **Condense and point (R05):** a document this plan corrects is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar, read the analysis over plain HTTP (`pullRequest=N`, never `branch=<feature>`). An open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker. Do not suppress a finding inline in place of this route unless the operator has confirmed it.

## Claim Labels

Read at `933e4ca8` (origin/main, 2026-12-13); the first five points were re-read by the orchestrator at their lines, the rest are the analysis leaf's reading.

- OBSERVED: `commit` returns `GitResult.of(PATH_REFUSED, refused.get())` outside the `try` (`JGitOperations.java:183-186`); `refusedCommitPath` returns the refused path text itself (`:519-526`); `CommitPaths.isRefusedText` refuses `""` (`CommitPaths.java:38-39`); the library's `GitResult.of` throws `IllegalArgumentException` for a blank detail (`GitResult.java:56-57`).
- OBSERVED: `readTreeAt` and `blame` return `GitResult.of(PATH_REFUSED, path)` for a refused path (`ProjectReads.java:174`, `:226`); with the path `""` the detail is blank (the leaf's reading that it ends as `FAILED` in the facade catch is not re-read).
- OBSERVED: `readFileOfWorkingRepository` opens through `openRepository` (`JGitOperations.java:744`), which is `CommitPathRefusals.open` and walks up with `findGitDir` when the root holds no `.git` (`CommitPathRefusals.java:169-181`); the base opened `setGitDir(cache)` only (`933e4ca8^`, `JGitOperations.java:1060`).
- OBSERVED: `remoteRefused` and `capabilityRefused` both answer `REFUSED_BY_POLICY` with the bare detail (`GitCoreMapping.java:135-137`, `:147-149`), while `unknownRevision` and `pathNotFound` add a prefix (`:78-80`, `:101-103`).
- OBSERVED: the existing-branch test passed `names.next()` as the start point at the base (`933e4ca8^`, `JGitOperationsWorktreeTest.java:206`) and passes `HEAD` now (`:208-209`); `WorktreeAddInput` still documents the start point as "ignored for an existing branch" (`GitOperations.java:436`).
- OBSERVED: `SingleOpeningPointTest` scans `FileRepositoryBuilder`, `RepositoryBuilder`, `new FileRepository(` and `Git.open(` (`:38-39`) and checks `source.contains("RefusingFS")` (`:65-66`).
- OBSERVED: `CommitPathRefusals.open(Path, FS)` accepts any `FS` (`:169`); `JGitOperations` imports 29 non-JDK types (the leaf's count).
- HYPOTHESIS: the library's `GitResult.of` is reached with a blank detail at more sites than the three named; confirm by the sweep (verify-first, deliverable 1).
- HYPOTHESIS: no production caller passes a cache path that can be absent below a working tree, so deliverable 2 corrects a latent defect; confirm (verify-first, deliverable 2). The correction stays either way, because the contract allows it.
- HYPOTHESIS: `rejected`, `leaseRefused` and `remoteRefused` of `GitCoreMapping` have no production caller (the leaf's reading, `:135`, `:218`, `:229`, not re-read beyond `:135`); confirm (verify-first, deliverable 3).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts. A point that a merge since then settled is dropped, with the commit named.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitOperations.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitCoreMapping.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/CommitPathRefusals.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/CommitPaths.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/ProjectReads.java`
- `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsTreeTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsBlameTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsWorktreeTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitCoreMappingTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/SingleOpeningPointTest.java`
- `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/CommitPathRefusalsTest.java`
- `pm-providers/pm-provider-git/doc/developer/provider-git.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git/018-git-operations-stays-the-facade-over-git-core.adoc`
- `pm-providers/pm-provider-git/doc/adr/provider-git/019-the-commit-with-paths-and-the-worktree-digest-stay-local.adoc`
- ADRs, one per decision (new; the `NNN` are the next free numbers at the outline, renumbered per R11; the slugs are the outline's):
  - HYPOTHESIS: `pm-providers/pm-provider-git/doc/adr/provider-git/NNN-a-refused-path-is-named-by-a-non-blank-detail.adoc` (deliverable 1)
  - HYPOTHESIS: `pm-providers/pm-provider-git/doc/adr/provider-git/NNN-the-start-point-of-an-existing-branch-is-checked.adoc` (deliverable 4)
- HYPOTHESIS: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitSourceRepositoryTest.java` (only if deliverable 2 changes what a source read answers)
- HYPOTHESIS: `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitSourceRepository.java` (the same)
- `doc/Traceability.adoc` [append; lines under the git sections only if a row changes]

Not surface (R19): `pm-core`, `pm-workflow`, `pm-runtime`, every other provider module, `pom.xml`, `doc/specification/`, `doc/implementation-watch/`, `doc/plans/`.

## Dependencies and Sequencing

- Depends on: PLAN-PV-10
- Edge note: this plan corrects the facade and the ADRs PLAN-PV-10 merged (`933e4ca8`), which is shipped.
- It runs beside the CI plans: PLAN-PV-04 edits `pm-provider-ci`, `-github` and `-gitlab`, and this plan edits `pm-provider-git` alone; only `doc/Traceability.adoc` may be shared, as a plain append.
- It holds no other plan. PLAN-PV-05 to PLAN-PV-08 touch no file of `pm-provider-git`.
- Waits outside this epic: none.
- It unblocks nothing by itself; the consumers of the git contract (the closure and architecture plans that read it) read the corrected details when they land.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-12-git-facade-corrections.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
