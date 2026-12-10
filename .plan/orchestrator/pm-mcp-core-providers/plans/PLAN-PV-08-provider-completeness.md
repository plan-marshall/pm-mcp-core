# PLAN-PV-08: Provider completeness: Forgejo's finalize operations and granted reads, the `ci_provider` derivation and the GitHub CLI variant

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: none (new work; the "Open work without a plan" of the charter of WS-02: Forgejo's finalize operations and granted reads, the GitHub CLI variant, the registration and derivation of the `ci_provider` fact)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-08-provider-completeness.md` and is queued as one row file, `queue/PLAN-PV-08.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R06, R07, R08, R10, R11, R12, R18, R19, R20. (R10: every claim is proved by a test that fails first; R12: a log record only where a refusal is logged, then asserted by its constant.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc`, the guides `provider-forgejo.adoc`, `provider-github.adoc`, `provider-gitlab.adoc`; the ADR directories `pm-providers/pm-provider-ci/doc/adr/provider-ci/`, `pm-providers/pm-provider-forgejo/doc/adr/provider-forgejo/` and `pm-providers/pm-provider-github/doc/adr/provider-github/` (next free number of each at the outline, R11); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

After PLAN-PV-02 to PLAN-PV-07 the CI contract is complete on GitHub and GitLab and Forgejo carries the issue source, the pull-request read, the observation and the host probe. Four things stay without a plan: Forgejo does not implement the finalize operations (merge, checks, create, find, close, cancel) nor the granted reads, the derived fact `ci_provider` has no registration and no derivation for the self-hosted hosts, and the GitHub integration has no CLI variant although the one-variant-per-integration rule asks for it. This plan completes the providers: Forgejo's operations and reads, the fact's registration and its derivation over a closed probe interface, and the `gh` command vectors beside the existing `GlabCommands`. The execution of a CLI job and the wiring of a variant are the assembly's.

## Provenance

- New work, no old deliverable: the open-work bullet of the charter of WS-02 and the three "owed to the orchestrator" notes of PLAN-PV-05, PLAN-PV-06 and PLAN-PV-07 (Forgejo merge, enqueue, queue membership, checks, create, find, the granted reads; the registration and derivation of `ci_provider`; `GhCommands`).
- Deliverable 1: the Forgejo mappings of PLAN-PV-03 (`ci.merge`, `ci.enqueue`, `ci.queue-membership`) and PLAN-PV-04 (`ci.checks`, `ci.cancel-run`).
- Deliverable 2: the Forgejo mappings of PLAN-PV-04 (`ci.pr-create`, the body edit, `ci.pr-find`, `ci.pr-close`).
- Deliverable 3: the Forgejo mappings of PLAN-PV-07 (`ci.org-repos`, `ci.code-search`, `ci.repo-file`, `ci.labels`).
- Deliverable 4: Store Schemas § Derived Facts and Build Timings (`ci_provider`, `store-schemas/09:48`); the neutrality of `pm-core`; `DerivedFactKind.CI_PROVIDER` (`DerivedFactKind.java:37`) with no registered kind (`DerivedFactKinds.java:27`).
- Deliverable 5: requirement PM-EXEC-5 (`requirements/06-execution.adoc:64-78`, exactly one variant per integration, native or CLI) and the Module Structure Specification (`module-structure.adoc:173,595-600`: `pm-provider-github` is the native adapter and the `gh` CLI adapter).
- Owed outside: see Standing Constraints.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **Forgejo: merge, checks and the run cancel.** (a) Verify first: read the types PLAN-PV-03 and PLAN-PV-04 landed (the head-bound merge input, the closed refusal class of twelve, the queue-membership answer, the check read with its completeness, the run cancellation result), `pm-provider-forgejo` as PLAN-PV-05 built it, and the Forgejo API for `POST /repos/{o}/{r}/pulls/{n}/merge` (with `head_commit_id`), `GET /repos/{o}/{r}/commits/{ref}/statuses` and the repository's actions runs; say in the progress note which of these PLAN-PV-05 and the types already settle and which Forgejo behaviour no recorded response shows. (b) `ForgejoCiProvider` implements `ci.merge` bound to the head through `head_commit_id` (a head that moved is `head_moved`, not merged; Forgejo's refusals are mapped into the closed class of PLAN-PV-03, an unmappable one is `unknown`, never a guessed class), `ci.enqueue` and `ci.queue-membership` as the contract answers for a provider without a merge queue (the refusal PLAN-PV-03 fixes for an absent queue, never an invented queue), `ci.checks` from the commit statuses with the completeness rule of PLAN-PV-04 (an incomplete read is never green; a page cap is incomplete), and `ci.cancel-run` over the runs of a head if the Forgejo version offers an endpoint for it, otherwise the contract's answer for an operation the provider cannot perform. The write operations take the credential of the key `forgejo` with its `url` origin pinned and are `REJECTED` against another origin. The guide section and one ADR per decision (the Forgejo refusal mapping, the absent queue) are written with the code. Tests with `@EnableMockWebServer`: a merge with a head that moved, each refusal mapped to its class, an unmapped refusal `unknown`, the checks complete and incomplete, the absent queue, another origin `REJECTED`; each fails at `d9f4aa11` (the operations do not exist on Forgejo).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
2. **Forgejo: pull-request create, body edit, find and close.** `ci.pr-create` over `POST /repos/{o}/{r}/pulls` and the re-render of a body over `PATCH /repos/{o}/{r}/pulls/{n}` with the contract's rule that an existing open pull request of the head is `REJECTED` and no second one is created; `ci.pr-find` over the pull-request list with the head filter, listing none, one and several with their state and reporting a cut list as incomplete (whether Forgejo's list filters by head, and by a fork's owner prefix, is not known and is read from the documentation and a recorded response at the outline, and where it does not, the operation filters the list itself and says so in the ADR); `ci.pr-close` closes after the comment naming the reason, the branch staying, a merged pull request `REJECTED`, a retry reading the state first and posting no second comment (the contract of PLAN-PV-04 deliverable 5). Tests with `@EnableMockWebServer`: each operation's request and response, the existing open pull request refused, a cut list incomplete, a close after its comment, a retry posting one comment; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **Forgejo: the four granted reads.** (a) Verify first: read PLAN-PV-07's contract types (the four reads with their completeness and rate-limit members and the grant check they sit behind) and the Forgejo endpoints for the organisation's repositories, the code search (`GET /repos/{o}/{r}/...` or the instance's search, which a Forgejo instance may not offer), a file at a revision (`/repos/{o}/{r}/contents/{path}?ref=`) and the labels. (b) `ForgejoCiProvider` implements `ci.org-repos`, `ci.repo-file` and `ci.labels` with the completeness and the rate-limit report of PLAN-PV-07 and `ci.code-search` only if the instance offers a search (otherwise the operation answers the contract's "not supported by this provider", never an empty result); a response without a required member is refused, not defaulted. Tests with `@EnableMockWebServer`: each read complete and cut at a page cap, a rate-limit answer reported, the search unsupported, a malformed response refused; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
4. **The derived fact `ci_provider`: its registration and its derivation.** (a) Verify first: read `doc/specification/store-schemas/09-derived-facts-and-build-timings.adoc:48` (the rule: `github.com` is `github`, `gitlab.com` is `gitlab`, `codeberg.org` is `forgejo` from the host alone; another host is probed, GitHub Enterprise by `GET https://<host>/api/v3/meta`, GitLab by `/api/v4/version`, Forgejo or Gitea by `/api/v1/version`, with the credential whose `url` origin is that host where one exists; no answer is `ci_provider_undetermined`), `DerivedFactKind.CI_PROVIDER`, `DerivedFactKinds.java:27` (the kind belongs to the CI contract and none is registered), `ForgeUrl.BUILT_IN_HOSTS`, the host probe of PLAN-PV-05 deliverable 3 and the closed list of outbound calls (`credentials-and-enrolment/03-audit-and-outbound-https.adoc:44`); say in the progress note whether the registration belongs to `pm-provider-ci` or to the provider modules. (b) The kind's registration (its spec, the value schema `github`, `gitlab`, `forgejo` and the undetermined outcome as its own recorded fact, never a default) and the derivation `CiProviderDerivation` in `pm-provider-ci` over a closed interface `HostProbe` (a host and the credential origin in, `Detected(provider)`, `NotThisProvider` or `Undetermined` out): the three built-in hosts answer from the host alone without a call, another host is asked by each probe in a fixed order and the first `Detected` wins, two probes answering `Detected` for one host is `Undetermined` (a conflict is reported, not decided), and no answer is `ci_provider_undetermined`. The probes are implemented where the provider is: the GitHub Enterprise probe in `pm-provider-github`, the GitLab probe in `pm-provider-gitlab`, the Forgejo probe of PLAN-PV-05 adapted to the interface in `pm-provider-forgejo`; each sends no credential to a host whose origin is not the credential's, and each call stays inside the closed list of outbound calls. The project's own override `project.ci_provider` is the caller's and read nowhere here. Tests with `@EnableMockWebServer`: each built-in host without a call, each probe's detection and refusal, the fixed order, a conflict, no answer, a credential of another origin not sent; the registration's parity test; each fails at `d9f4aa11`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
5. **`GhCommands`: the GitHub CLI variant's command vectors, and the statements.** (a) Verify first: read `GlabCommands` (its vectors: merge, merge train add, discussions, reply, resolve, job trace, token identity, create merge request), the requirement PM-EXEC-5 and the Module Structure Specification's lines on `pm-provider-github` (native and the `gh` CLI adapter), `GitHubCiProvider` and PLAN-PV-06's reads, and the operations after PLAN-PV-02 to PLAN-PV-04; say in the progress note which operations the CLI variant must cover and whether the specification states a subset. (b) `GhCommands` in `pm-provider-github` composes the `gh` argument vectors, as `GlabCommands` does for `glab`: a vector is a list of arguments, never a shell string, with the repository and the numbers validated before they are placed in it and no value that starts with `-` accepted as an argument value; the vectors mirror `GlabCommands` (merge with the head bound by `--match-head-commit`, enqueue, the review threads read, reply and resolve, the run's log read, the token identity, `pr create`) and the contract operations of PLAN-PV-02 to PLAN-PV-04 (`pr view` with the observation fields, `pr list --head`, `pr close --comment`, `run cancel`, the check read) and the code-scanning reads of PLAN-PV-06 over `gh api`; the CLI variant is selected only by the integration's one-variant setting and never alongside the native one. It runs nothing: the execution of a CLI job is the assembly's. The guide section, the ADR (the vector validation; why the variants stay exclusive) and the module README are written with the code. Tests: each vector's exact argument list, a value starting with `-`, a path-like repository and an overlong value refused, the head binding present on merge, the matched negative control that a native-only operation is not given a CLI vector; each fails at `d9f4aa11` (`GhCommands` does not exist).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `d9f4aa11`; the plans PLAN-PV-02 to PLAN-PV-07 are staged and not built then; drop what a merge since settled and name the commit).
- D1: Forgejo's merge is bound to the head, each refusal is mapped or `unknown`, the checks never report an incomplete read as green and the queue operations answer as the contract states (each fails at `d9f4aa11`).
- D2: Forgejo creates, edits, finds and closes as the contract states; an existing open pull request is `REJECTED` (each fails at `d9f4aa11`).
- D3: the granted reads on Forgejo carry completeness and the rate limit and an unsupported search is never an empty result (each fails at `d9f4aa11`).
- D4: the fact is registered, each probe and the fixed order hold, a conflict and no answer are `ci_provider_undetermined`, and no credential goes to another origin.
- D5: the vectors are exact, validated and refuse an option-like value; no variant is chosen alongside the other.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a Forgejo behaviour that no recorded response shows (the head filter, the merge refusals, an actions-run cancel, the search) is listed as an assumption; nothing here is said to run a CLI job.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` green; per-module `test -pl` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- The contract types and the GitHub and GitLab mappings (PLAN-PV-02 to PLAN-PV-07); the Forgejo module, the issue source, the pull-request read, the observation and the closed lists (PLAN-PV-05); the git contract (WS-01).
- The consumers of the fact (the project's override, the machine defaults, the derived-fact refresh) and the callers of the operations.

Owed outside:

- `plan-marshall/plan-marshall-mcp`: the execution of a CLI job, the wiring of the chosen variant of an integration, the registration of the providers in the assembly's provider registry and the issue source in the clients' reading.
- The Forgejo findings half of PLAN-PV-05 (the pull-request review contract) stays with the operator decision recorded there.

Operator decisions owed (R07):

- (1) Whether `GhCommands` mirrors `GlabCommands` in full and adds the contract operations and the code-scanning reads (recommended: PM-EXEC-5 asks one variant per integration, so the CLI variant must be able to do what the native one does), or covers the code-scanning reads alone.
- (2) Whether a self-hosted host that two probes both detect is `ci_provider_undetermined` (the draft) or is decided by the project's override, which the specification does not say.

- **The write credential is pinned to its origin.** No operation sends a credential to another origin; a refusal is `REJECTED` and nothing is sent.
- **A response without a required member is refused, not defaulted;** an unsupported operation answers as unsupported and is never an empty result.
- **No new hand-written double.** Doubles are EasyMock, provider tests use `@EnableMockWebServer`; no dependency or plugin is added; `pom.xml` is not edited.
- **The ADR rule (R11):** each ADR takes the next free number of its directory at the outline, renumbered against `origin/main` before finalize and after every rebase. Never assume a number.
- **Shipped `.properties` and `.schema.json` files stay byte-stable** except the schema that registers the fact if the outline finds it must carry the kind.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): `GhCommands` mirrors the whole of `GlabCommands`, not only the code-scanning reads (PM-EXEC-5, module structure) (~75 %).

## Claim Labels

Read at `d9f4aa11` (providers at `820d9a5c`; the plans PLAN-PV-02 to PLAN-PV-07 are staged, so the types deliverables 1 to 3 implement do not exist).

- OBSERVED: `CiProvider` carries `whoami`, `issueView`, `issueComment` and `prView` only (`pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java:55-107`); `pm-provider-forgejo` does not exist (PLAN-PV-05 builds it).
- OBSERVED: there is no `GhCommands`; `GlabCommands` exists in `pm-provider-gitlab` with the vectors merge, merge train add, discussions, reply, resolve, job trace, token identity and create merge request (`pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GlabCommands.java`).
- OBSERVED: requirement PM-EXEC-5 asks exactly one variant per integration, native or CLI (`../plan-marshall-documentation/doc/requirements/06-execution.adoc:64-78`), and the Module Structure Specification lists `pm-provider-github` as the native adapter and the `gh` CLI adapter (`doc/specification/module-structure.adoc:173,595-600`), Forgejo as native only.
- OBSERVED: `DerivedFactKind.CI_PROVIDER` exists (`pm-core/src/main/java/de/planmarshall/core/store/DerivedFactKind.java:37`) and `DerivedFactKinds.java:27` says the kind belongs to the CI contract and registers none; `project.ci_provider` is an enumeration of `github`, `gitlab`, `forgejo` (`EffectiveConfigKeys.java:65`); `ForgeUrl.BUILT_IN_HOSTS` maps the three public hosts.
- OBSERVED: the derivation rule is specified (`doc/specification/store-schemas/09-derived-facts-and-build-timings.adoc:48`).
- HYPOTHESIS: the Forgejo API serves the merge with `head_commit_id`, the commit statuses, the pull-request create, edit and close, a head filter on the pull-request list and an actions-run cancel; each is confirmed against the documentation and a recorded response at the outline, and a missing one is the contract's "not supported" or a filtering in the operation, stated in the ADR (verify-first, deliverables 1 and 2).
- HYPOTHESIS: Forgejo offers no code search the contract's `ci.code-search` can use on every instance; verify at the outline (deliverable 3).
- HYPOTHESIS: the closed list of outbound calls admits the three probe requests of deliverable 4 or can be extended by the plan's own row in the list; verify first and, if the list lives in the specification, report the addition for the operator.
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts, and the types of PLAN-PV-02 to PLAN-PV-07 where they have landed; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file.

- `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/ForgejoCiProvider.java`
- `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/ForgejoClient.java`
- `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/ForgejoHostProbe.java`
- `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/ForgejoCiProviderTest.java`
- `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/ForgejoClientTest.java`
- `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/ForgejoHostProbeTest.java`
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/HostProbe.java` (new; the closed probe interface, the name is the outline's)
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProviderDerivation.java` (new)
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/CiProviderDerivationTest.java` (new)
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GhCommands.java` (new)
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubHostProbe.java` (new)
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GhCommandsTest.java` (new)
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubHostProbeTest.java` (new)
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabHostProbe.java` (new)
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabHostProbeTest.java` (new)
- `pm-core/src/main/java/de/planmarshall/core/store/DerivedFactKinds.java`
- `pm-core/src/test/java/de/planmarshall/core/store/DerivedFactKindsTest.java`
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/CiOperationConformanceTest.java`
- `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc`
- `pm-providers/pm-provider-forgejo/doc/developer/provider-forgejo.adoc`
- `pm-providers/pm-provider-github/doc/developer/provider-github.adoc`
- `pm-providers/pm-provider-gitlab/doc/developer/provider-gitlab.adoc`
- `pm-providers/pm-provider-github/README.adoc`
- `pm-providers/pm-provider-forgejo/doc/adr/provider-forgejo/NNN-the-forgejo-refusals-map-into-the-closed-class.adoc` (new; number at the outline, R11)
- `pm-providers/pm-provider-ci/doc/adr/provider-ci/NNN-the-ci-provider-fact-is-derived-over-a-closed-probe-interface.adoc` (new; number at the outline, R11)
- `pm-providers/pm-provider-github/doc/adr/provider-github/NNN-the-cli-variant-is-argument-vectors-and-never-alongside-the-native-one.adoc` (new; number at the outline, R11)
- `doc/specification/store-schemas/09-derived-facts-and-build-timings.adoc`
- `doc/Traceability.adoc` [append]
- `doc/plans/README.adoc` [append]

Not surface (R19): the contract types of PLAN-PV-02 to PLAN-PV-07 (read, not changed), `pm-workflow`, `pm-runtime`, the git contract, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-PV-02, PLAN-PV-03, PLAN-PV-04, PLAN-PV-05, PLAN-PV-06, PLAN-PV-07
- Waits outside this epic: none.
- Overlap: edits `GitHubCiProvider.java`'s neighbours and the Forgejo files PLAN-PV-05 creates, `provider-ci.adoc`, `CiOperationConformanceTest.java` (PLAN-PV-04's guard: this plan adds the Forgejo implementation rows it walks), `doc/Traceability.adoc` and `doc/plans/README.adoc`; it runs after every plan it relies on, and the epic's scope of 2 does not pair it with PLAN-PV-05 or PLAN-PV-07.
- Consumers: the closure epic's finalize and plan-end plans that call the operations on Forgejo (`PLAN-CL-16`, `PLAN-CL-19`, `PLAN-CL-54` to `PLAN-CL-56`) need only the contract; the orchestrator adds PLAN-PV-08 under the charter's open-work bullet and drops the bullet.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-08-provider-completeness.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
