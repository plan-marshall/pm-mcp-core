# PLAN-PV-20: The git fetch at a pin carries an optional credential: `fetchCommit` reaches a private source over `https` with the credential its caller binds to the source host

epic: pm-mcp-core-providers
workstream: WS-01-git-contract
lane: runbook
package: pm-provider-git (`de.planmarshall.provider.git`: the contract `GitOperations`, its JGit variant `JGitOperations`, their tests, the module's developer guide and ADRs; the staging of the lead D3/F6 of the document review `doc-review-2026-12-15-001`; operator decision of 2026-12-18, `handle-open` item 8, answer "2": stage it now, not when the kit intake is planned)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-20-git-fetch-at-a-pin-credential.md` and is queued as one row file, `queue/PLAN-PV-20.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. **THE EMIT IS HELD** on a prerequisite outside this repository (Dependencies and Sequencing). SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. It holds two deliverables.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s5 at the staging of this plan), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R23, R24. (R10: every correction is proved by a test that fails first at the head of `main`, and a test added for behaviour that is already right is proved by a named mutation that turns it red, with the mutation log written AFTER the last code change; R11: ADR numbers are placeholders `NNN` renumbered against `origin/main`; R12: a log record only where a deliverable logs, then asserted by its constant; R23: the prerequisite outside the repository is named apart and checked by hand.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-git/doc/developer/provider-git.adoc`; the ADR directory `pm-providers/pm-provider-git/doc/adr/provider-git/` (`024` is the highest at `bde9e5ff9`; a new ADR takes the next free number at the outline, R11); layout: workstream WS-01.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing` and `cui-logging` of the skills the project configures for the files below; say in the first progress note which you read.

## Objective

`GitOperations.fetchCommit` (`git.fetch-commit`) fetches exactly one pinned commit by its id from a URL into a cache repository, and it fetches **without credential**: its input `FetchCommitInput(cache, url, commit, policy)` has no credential member, `JGitOperations.fetchCommit` hands the library none, and the library's own `GitFetchCommitInput` has none either. The corpus sources it was built for are public, so that was right. The kit's intake (Milestone 13/14) fetches a source repository at a pinned commit from a host the operator has a login for, and a private repository answers `CREDENTIALS_INVALID` or `UNREACHABLE` to a fetch that cannot present one. The contract's `fetch` and `push` already carry an optional `GitCredential`; the fetch at a pin does not.

This plan gives `FetchCommitInput` an optional credential, makes the facade pass it to the library the way `fetch` and `push` do, refuses to send it anywhere it must not go (a cleartext URL, another host after a redirect), and writes the rule down. **The caller binds the credential to the host:** the entry whose origin is the source host is chosen by the assembly's credential store, never by this module; this module sends what it is given to the URL it is given and refuses the unsafe combinations.

## Provenance

- The lead D3/F6 of the document review `doc-review-2026-12-15-001`, recorded in `epic.md` § Watches on 2026-12-16 ("the kit's git fetch at a pin joins the closed outbound list and carries the credential of the entry whose origin is the host"; it carries `PM-WATCH-TOOL-30` for the credential half). It was to be staged "when the kit intake is planned (Milestone 13/14)"; the operator decided on 2026-12-18 (`handle-open` item 8, answer "2", presented at confidence 65 against the orchestrator's recommendation to wait) to stage it now.
- **Found while staging (re-read 2026-12-18):** `RepositoryOperations.GitFetchCommitInput(cache, url, commit, policy)` of the library `de.cuioss:git-core` (repository `git-document-repository`, at `673930d`, `RepositoryOperations.java:225`) has no credential either, while `GitOutcome.CREDENTIALS_INVALID` is documented for `fetchCommit` and `fetch`, `push` and `cloneIfMissing` take one. So the facade cannot pass a credential the library does not accept, and the module's ADR `provider-git/018` keeps `GitOperations` the facade over the library: this plan does not carry its own transport. The change in the library is **owed outside (R24) and is the prerequisite of this plan**.
- No staged spec of the closure, architecture and kit epics or of `question-loop-corrections` names `fetchCommit` or `FetchCommitInput` (`grep` over `.plan/orchestrator/*/plans` on 2026-12-18); `PLAN-KIT-04` (staged) is the kit's model work and names neither the fetch nor a credential. The shipped `PLAN-V2-…` plans that built the cache operations are history.
- Owed outside: see Standing Constraints.

## Deliverables

Two deliverables, one commit per concern, built in the order 1 to 2. Each one first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **`fetchCommit` carries an optional credential and sends it only where it may go.** (a) Verify first. Read `GitOperations` (`fetchCommit` at `:335`, whose Javadoc says "without credential" at `:327`; `FetchCommitInput` at `:357`, a four-component `@Builder` record with `requireNonNull` on every value; `GitCredential(String username, char[] secret)` at `:821` with its `equals`; `RemoteInput` at `:852`, whose `credential` is `@Nullable`), `JGitOperations` (`fetchCommit` at `:739` builds the library's `GitFetchCommitInput` from four fields; `fetch` at `:703` and `push` at `:718` pass `GitCoreMapping.credentials(input.credential())`), `GitCoreMapping.credentials` (`:77`, `@Nullable` in, `@Nullable CredentialsProvider` out), the library (`RepositoryOperations.GitFetchCommitInput` at `:225`, `JGitRepositoryOperations.fetchCommit` at `:781`, `GitOutcome` at `:55-86`, the library's `RemotePolicy` and what it admits) and the tests `GitOperationsRecordsTest`, `JGitOperationsTransportTest` and `JGitOperationsMockCapabilityTest`. **Say first in the note whether the deployed `SNAPSHOT` of `git-core` that the build resolves accepts a credential on `GitFetchCommitInput`; if it does not, this deliverable is not buildable, is reported as not built and the plan stops, and no transport of this module's own is written in its place.** Say too whether the library refuses a credential on a cleartext URL and whether it follows a redirect to another host with the credential (JGit's `http.followRedirects` setting). (b) `FetchCommitInput` gains a fifth component `@Nullable GitCredential credential` (it keeps `@Builder`; the compact constructor keeps its four `requireNonNull` and adds none for the credential); an absent credential is today's call byte for byte, and the existing tests stay green unchanged. `JGitOperations.fetchCommit` passes `GitCoreMapping.credentials(input.credential())` to the library's input the way `fetch` and `push` do. (c) **A credential is sent only over `https`, and only to the host of the URL:** a credential with a URL whose scheme is not `https` answers `REFUSED_BY_POLICY` with nothing sent (in the facade before the call when the library does not already refuse it, said in the note), and a redirect to another host is not followed with the credential (the library's behaviour is read and, where it follows, the facade or the library setting closes it; if only the library can, say so, and report it as owed outside). (d) **The secret leaves no trace:** a failed fetch's result detail, its log lines (none is added unless a record is, R12) and the string form of the input hold neither the user name nor the secret; `GitCredential`'s string form is read first and, where it prints the secret's array identity or content, it is overridden. (e) Tests, per case, on the module's transport test fixture: no credential (unchanged result), a credential on an `https` URL reaches the server as the `Authorization: Basic` header of the user name and secret, a credential on an `http` URL is refused with no request made, a wrong credential answers `CREDENTIALS_INVALID`, a redirect to another host carries no credential, and a failed fetch shows neither user name nor secret in its detail or its string form. Each new test is red under its named mutation (R10), the mutation log written after the last code change.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The documents state the credential and the host binding, and no document says the fetch is credential-free.** (a) Verify first. Read every sentence of the module that says the fetch at a pin runs "without credential": `GitOperations.fetchCommit` (`:327`), `package-info.java` (`:27`), `provider-git.adoc`, ADR `provider-git/001` and `018`, and `doc/adr/006` and `036` of the repository (the corpus fetch, whose public sources still pass none; say in the note which statements are about the corpus path and stay true). (b) Correct each one to what the code now does and no more (R05): the fetch carries an optional credential that its caller binds to the source host, a cleartext URL with a credential is refused, the module never chooses the credential, and the corpus sources pass none. (c) A new ADR `NNN-the-fetch-at-a-pin-carries-the-callers-credential` (the number the next free one at the outline, R11) records: why the credential is a per-call input (the module holds no credential store), why the caller binds the host (the entry whose origin is the host is the assembly's), the `https`-only and no-foreign-redirect rule, and that the library change it rests on lives in `git-document-repository`. (d) `doc/Traceability.adoc` is appended for the requirement the fetch implements (R19 bookkeeping).
   - Skills: pm-dev-java:javadoc, pm-documents:ref-asciidoc
   - Persona: documenter

Done when: (1) at `bde9e5ff9` `FetchCommitInput` has no credential and a fetch of a pinned commit from a remote that demands a login cannot present one, a test shows it; after this plan a credential on an `https` URL reaches the server as Basic authentication and a wrong one answers `CREDENTIALS_INVALID`, a test shows each; (2) a credential with a cleartext URL answers `REFUSED_BY_POLICY` and no request reaches the server, a test shows it, and a redirect to another host carries no credential; (3) a failed fetch's detail and the input's string form hold neither the user name nor the secret, a test shows it; (4) no sentence of the module's source or documents says that `fetchCommit` is credential-free except where it is about the corpus sources, a search of the module shows none, and the new ADR records the decision; every new test is green and `verify -Pcoverage` holds the 80% per module.

## Standing Constraints

Out of scope:

- The change in the library `git-document-repository` (the credential on `GitFetchCommitInput`; owed outside, the prerequisite), the credential store, the choice of the entry whose origin is the host, the kit intake that calls the fetch (the assembly and `PLAN-KIT-04`'s successors), and the remote lookup of a ref the intake may need (a different operation, not part of this lead's first cut).
- Any other operation of the contract (`fetch`, `push`, `readFile`, `initCache` stay as they are), a new `GitOutcome` member, and the public corpus fetch of `pm-mcp-verification`.

Owed outside (R24):

- **`plan-marshall/git-document-repository` (prerequisite, R23): `RepositoryOperations.GitFetchCommitInput` gains an optional credential (the library's own `CredentialsProvider` shape of its `FetchInput`), `JGitRepositoryOperations.fetchCommit` (`:781`) hands it to the transport, and the `SNAPSHOT` is deployed.** This module's POM names the library by `version.git-document-repository`; the resolution of the newer `SNAPSHOT` needs no POM edit, and a POM or dependency change is asked for first.
- `plan-marshall/plan-marshall-mcp` (the assembly) and `pm-runtime`: the intake's call of `fetchCommit` with the credential of the entry whose origin is the source host, and the closed outbound list's row for the destination class that makes the call (the operator's closed-list decision, `OutboundCallsArchTest`; `PM-WATCH-TOOL-30` for the credential half).

Operator decisions owed (R07): none for the outline. Settled and not open: the credential is per call and optional, the caller binds the host, and the facade stays a facade (operator, 2026-12-18; ADR `provider-git/018`).

- **The credential is never logged, never in a message, never in a string form,** and is sent over `https` only, to the host of its URL.
- **No new dependency or plugin;** no `pom.xml` is edited. Doubles are EasyMock; no new hand-written double. Test data from `cui-test-generator`, a literal only where it is the contract (a header name, an outcome code) and the test says so.
- **The ADR rule (R11):** the new ADR takes the next free number of the module's directory at the outline, renumbered against `origin/main` before finalize and after every rebase. An amended ADR keeps its number.
- **Native-image metadata:** the changed record is checked against the module's `META-INF/native-image/de.planmarshall/` metadata; a change is verified by the native build in the assembly (owed outside).
- **Condense and point (R05):** a document this plan corrects is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar, read the analysis over plain HTTP (`pullRequest=N`, never `branch=<feature>`). An open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker. Do not suppress a finding inline in place of this route unless the operator has confirmed it.

## Claim Labels

- OBSERVED: `GitOperations.FetchCommitInput(Path cache, String url, String commit, RemotePolicy policy)` has no credential member and its Javadoc says the fetch runs without credential — read at `GitOperations.java` (`:327`, `:357`) at `origin/main` `bde9e5ff9`
- OBSERVED: `JGitOperations.fetchCommit` builds the library input from `cache`, `url`, `commit` and `policy` and passes no credential, while `fetch` and `push` pass `GitCoreMapping.credentials(input.credential())` — read at `JGitOperations.java` (`:703-748`) at `bde9e5ff9`
- OBSERVED: the library's `RepositoryOperations.GitFetchCommitInput(Path cache, String url, String commit, RemotePolicy policy)` has no credential member — read at `git-document-repository` `673930d`, `git-core/src/main/java/de/cuioss/git/document/core/RepositoryOperations.java` (`:225`); the resolved `SNAPSHOT` jar of 2026-11-21 in the local repository was not decompiled
- OBSERVED: `GitOutcome.CREDENTIALS_INVALID` is documented for `fetchCommit` — read at the library's `GitOutcome.java` (`:55-86`)
- OBSERVED: `GitCredential(String username, char[] secret)` is the contract's transport credential and `GitCoreMapping.credentials` maps it to a `CredentialsProvider` — read at `GitOperations.java` (`:821`) and `GitCoreMapping.java` (`:77`)
- OBSERVED: no staged spec of the closure, architecture and kit epics and of `question-loop-corrections` names `fetchCommit` or `FetchCommitInput` — read by `grep` over `.plan/orchestrator/*/plans` on 2026-12-18
- HYPOTHESIS: the deployed `SNAPSHOT` of `git-core` does not yet accept a credential on a pinned fetch — confirm/refute at the resolved jar and `git-document-repository`'s history (verify-at-outline; the checkout at `673930d` says it does not)
- HYPOTHESIS: the library follows a redirect to another host with the credential, or refuses a cleartext URL with one — confirm/refute at `JGitRepositoryOperations` (`:149`, `:781`) and JGit's `http.followRedirects` (verify-at-outline; decides where (c) is built)
- HYPOTHESIS: `GitCredential`'s record string form prints the secret's array identity, not its content, so a string form leaks nothing but also needs no override — confirm/refute by reading the compiled record behaviour in a unit test (verify-at-outline)
- Verify-first clause: before scoping, re-read every point above at the head of `main` and say in the progress note which line numbers moved and whether the library carries the credential; a refutation loops back to re-scope.

## Expected Surface

- OBSERVED: `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitOperations.java`
- OBSERVED: `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/JGitOperations.java`
- HYPOTHESIS: `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/GitCoreMapping.java` (only if the mapping of a refusal or the credential needs a line; verify-at-outline)
- OBSERVED: `pm-providers/pm-provider-git/src/main/java/de/planmarshall/provider/git/package-info.java`
- OBSERVED: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/GitOperationsRecordsTest.java` and `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsTransportTest.java`
- HYPOTHESIS: `pm-providers/pm-provider-git/src/test/java/de/planmarshall/provider/git/JGitOperationsMockCapabilityTest.java` (verify-at-outline)
- OBSERVED: `pm-providers/pm-provider-git/doc/developer/provider-git.adoc`
- OBSERVED: `pm-providers/pm-provider-git/doc/adr/provider-git/NNN-the-fetch-at-a-pin-carries-the-callers-credential.adoc` (new; the number is the next free one at the outline, R11)
- HYPOTHESIS: `pm-providers/pm-provider-git/doc/adr/provider-git/001-cache-repository-operations-on-the-shared-git-contract.adoc` and `pm-providers/pm-provider-git/doc/adr/provider-git/018-git-operations-stays-the-facade-over-git-core.adoc` (amended in place where they say the fetch is credential-free; verify-at-outline)
- HYPOTHESIS: `doc/adr/006-corpus-fetch-split-across-pm-core-pm-provider-git-and-pm-runtime.adoc` and `doc/adr/036-corpus-import-in-an-unshipped-module.adoc` (only a sentence, and only if it says the fetch at a pin takes no credential for every caller; verify-at-outline)
- OBSERVED: `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Edge note: no plan of this epic is a prerequisite; the one prerequisite is outside the repository (next bullet).
- **Waits outside this epic (R23, checked by hand): the change in `plan-marshall/git-document-repository` named in Owed outside, deployed as a `SNAPSHOT`. The emit is held until it is.** The orchestrator checks it at the emit by reading the library's `GitFetchCommitInput` at its `main` and says what it found.
- Overlaps with: PLAN-PV-17, PLAN-PV-18 and PLAN-PV-19 share only the append to `doc/Traceability.adoc` (no other file; they work in the CI providers and `pm-core`). Other epics: none known; `PLAN-CL-53` works in this module at `CommitPaths` and the commit primitives, not at `GitOperations.java` or `JGitOperations.java`; the gate decides at the emit.
- Adjacent to: the kit's intake (`PLAN-KIT-04` and its successors), which consumes the credential-bearing fetch and is not a prerequisite of this plan.
- It unblocks the assembly's intake row of the fetch at a pin with a login.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-20-git-fetch-at-a-pin-credential.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
