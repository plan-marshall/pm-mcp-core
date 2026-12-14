# PLAN-PV-08: Provider completeness: Forgejo's finalize operations and granted reads, the `ci_provider` derivation and the GitHub CLI variant

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: none (new work; the "Open work without a plan" of the charter of WS-02: Forgejo's finalize operations and granted reads, the GitHub CLI variant, the registration and derivation of the `ci_provider` fact)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-08-provider-completeness.md` and is queued as one row file, `queue/PLAN-PV-08.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R24. (R24: the foreign work is listed under Owed outside. R10: every claim is proved by a test that fails first; R12: a log record only where a refusal is logged, then asserted by its constant.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc`, the guides `provider-forgejo.adoc`, `provider-github.adoc`, `provider-gitlab.adoc`; the ADR directories `pm-providers/pm-provider-ci/doc/adr/provider-ci/`, `pm-providers/pm-provider-forgejo/doc/adr/provider-forgejo/` and `pm-providers/pm-provider-github/doc/adr/provider-github/` (next free number of each at the outline, R11); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

After PLAN-PV-02 to PLAN-PV-07 the CI contract is complete on GitHub and GitLab and Forgejo carries the issue source, the pull-request read, the observation and the host probe. Four things stay without a plan: Forgejo does not implement the finalize operations (merge, checks, create, find, close, cancel) nor the granted reads (it answers each with the closed `unsupported` answer of PLAN-PV-04 deliverable 5(b) until now), the derived fact `ci_provider` has no derivation for the self-hosted hosts, and the GitHub integration has no CLI variant although the one-variant-per-integration rule asks for it. This plan completes the providers: Forgejo's operations and reads, the fact's derivation over a closed probe interface and its spec constants in `pm-provider-ci` (the registration itself is the assembly's), and the `gh` command vectors beside the existing `GlabCommands`. The execution of a CLI job and the wiring of a variant are the assembly's.

## Provenance

- New work, no old deliverable: the open-work bullet of the charter of WS-02 and the three "owed to the orchestrator" notes of PLAN-PV-05, PLAN-PV-06 and PLAN-PV-07 (Forgejo merge, enqueue, queue membership, checks, create, find, the granted reads; the registration and derivation of `ci_provider`; `GhCommands`).
- Deliverable 1: the Forgejo mappings of PLAN-PV-03 (`ci.merge`, `ci.enqueue`, `ci.queue-membership`) and PLAN-PV-04 (`ci.checks`, `ci.cancel-run`).
- Deliverable 2: the Forgejo mappings of PLAN-PV-04 (`ci.pr-create`, the body edit, `ci.pr-find`, `ci.pr-close`).
- Deliverable 3: the Forgejo mappings of PLAN-PV-07 (`ci.org-repos`, `ci.code-search`, `ci.repo-file`, `ci.labels`).
- Deliverable 4: Store Schemas § Derived Facts and Build Timings (`ci_provider`, `store-schemas/09:48`); the neutrality of `pm-core`; `DerivedFactKind.CI_PROVIDER` (`DerivedFactKind.java:37`), whose kind no module of this repository registers: `DerivedFactKinds` registers no concrete kind in `pm-core` and names the CI contract as the kind's owner, each consumer registering its kind with the value schema when it lands (`DerivedFactKinds` Javadoc, ADR `core-store/053`).
- Deliverable 5: requirement PM-EXEC-5 (`requirements/06-execution.adoc:64-78`, exactly one variant per integration, native or CLI) and the Module Structure Specification (`module-structure.adoc:173,595-600`: `pm-provider-github` is the native adapter and the `gh` CLI adapter).
- Owed outside: see Standing Constraints.

## Deliverables

Five deliverables, one pull request, one commit per concern, in this order. Each re-reads its points at the head of `main` first and says in the progress note what it found. A deliverable not built is said so in the landing message and the pull request.

1. **Forgejo: merge, checks and the run cancel.** (a) Verify first: read the types PLAN-PV-03 and PLAN-PV-04 landed (the head-bound merge input, the closed refusal class of twelve, the queue-membership answer, the check read with its completeness, the run cancellation result), `pm-provider-forgejo` as PLAN-PV-05 built it, and the Forgejo API for `POST /repos/{o}/{r}/pulls/{n}/merge` (with `head_commit_id`), `GET /repos/{o}/{r}/commits/{ref}/statuses` and the repository's actions runs; say in the progress note which of these PLAN-PV-05 and the types already settle and which Forgejo behaviour no recorded response shows. (b) `ForgejoCiProvider` implements `ci.merge` bound to the head through `head_commit_id` (a head that moved is `head_moved`, not merged; Forgejo's refusals are mapped into the closed class of PLAN-PV-03, an unmappable one is `unknown`, never a guessed class), `ci.enqueue` and `ci.queue-membership` as the contract answers for a provider without a merge queue (the refusal PLAN-PV-03 fixes for an absent queue, never an invented queue; Forgejo's auto-merge stays `unobservable` as PLAN-PV-05 settled), `ci.checks` from the commit statuses with the completeness rule of PLAN-PV-04 (an incomplete read is never green; a page cap is incomplete), and `ci.cancel-run` (PLAN-PV-04 deliverable 4) over the runs of a head if the Forgejo version offers an endpoint for it, otherwise the closed `unsupported` answer that PLAN-PV-04 deliverable 5(b) defines (this plan defines no answer of its own; where PLAN-PV-05 already answers an operation `unsupported`, this plan replaces that answer by the mapping). The write operations take the credential of the key `forgejo` with its `url` origin pinned and are `REJECTED` against another origin. The guide section and one ADR per decision (the Forgejo refusal mapping, the absent queue) are written with the code. Tests with `@EnableMockWebServer`: a merge with a head that moved, each refusal mapped to its class, an unmapped refusal `unknown`, the checks complete and incomplete, the absent queue, another origin `REJECTED`; each fails at `5e1cef34` (the operations do not exist on Forgejo).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
2. **Forgejo: pull-request create, body edit, find and close.** `ci.pr-create` over `POST /repos/{o}/{r}/pulls` and the re-render of a body over `PATCH /repos/{o}/{r}/pulls/{n}` with the contract's rule that an existing open pull request of the head is `REJECTED` and no second one is created; `ci.pr-find` over the pull-request list with the head filter, listing none, one and several with their state and reporting a cut list as incomplete (whether Forgejo's list filters by head, and by a fork's owner prefix, is not known and is read from the documentation and a recorded response at the outline, and where it does not, the operation filters the list itself and says so in the ADR); `ci.pr-close` (PLAN-PV-04 deliverable 4) closes after the comment naming the reason, the branch staying, a merged pull request `REJECTED`, a retry reading the state first and posting no second comment (the contract of PLAN-PV-04 deliverable 4). Tests with `@EnableMockWebServer`: each operation's request and response, the existing open pull request refused, a cut list incomplete, a close after its comment, a retry posting one comment; each fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **Forgejo: the four granted reads.** (a) Verify first: read PLAN-PV-07's contract types (the four reads with their completeness and rate-limit members and the grant check they sit behind) and the Forgejo endpoints for the organisation's repositories, the code search (`GET /repos/{o}/{r}/...` or the instance's search, which a Forgejo instance may not offer), a file at a revision (`/repos/{o}/{r}/contents/{path}?ref=`) and the labels. (b) `ForgejoCiProvider` implements `ci.org-repos`, `ci.repo-file` and `ci.labels` with the completeness and the rate-limit report of PLAN-PV-07 and `ci.code-search` only if the instance offers a search (otherwise the operation answers the closed `unsupported` answer of PLAN-PV-04 deliverable 5(b), never an empty result); a response without a required member is refused, not defaulted. Tests with `@EnableMockWebServer`: each read complete and cut at a page cap, a rate-limit answer reported, the search unsupported, a malformed response refused; each fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
4. **The derived fact `ci_provider`: its spec constants and its derivation.** (a) Verify first: read `doc/specification/store-schemas/09-derived-facts-and-build-timings.adoc:48` (the rule: `github.com` is `github`, `gitlab.com` is `gitlab`, `codeberg.org` is `forgejo` from the host alone; another host is probed, GitHub Enterprise by `GET https://<host>/api/v3/meta`, GitLab by `/api/v4/version`, Forgejo or Gitea by `/api/v1/version`; no answer is `ci_provider_undetermined`; PLAN-PV-05 has already corrected the probe to unauthenticated), `DerivedFactKind.CI_PROVIDER`, the `DerivedFactKinds` Javadoc and ADR `core-store/053` (no kind is registered in `pm-core`), `ForgeUrl.BUILT_IN_HOSTS`, the host probe of PLAN-PV-05 deliverable 3 with its module-local result type, and the closed list of outbound calls (`credentials-and-enrolment/03-audit-and-outbound-https.adoc:44`). (b) No `pm-core` production file is edited. The `ci_provider` kind is a spec constant in `pm-provider-ci` that the assembly registers (the registration is the assembly's, Owed outside): `CiProviderDerivation` exposes the kind and its value set `github`, `gitlab`, `forgejo` (equal to the enumeration of `project.ci_provider` in `EffectiveConfigKeys`, proved by a test), and the fact has these three values only. `ci_provider_undetermined` is a derivation outcome (`09-derived-facts-and-build-timings.adoc` ~line 50: no answer, the override is required), never a stored value. The derivation `CiProviderDerivation` in `pm-provider-ci` runs over a closed interface `HostProbe` (a host in, `Detected(provider)`, `NotThisProvider` or `Undetermined` out; PLAN-PV-05's module-local result is adapted to it): the three built-in hosts answer from the host alone without a call; for another host ALL three probes are asked, and: exactly one `Detected` is the answer, two or more `Detected` is `Undetermined` (fail closed: a conflict is reported, never decided, never by order), none `Detected` is `Undetermined` with the outcome `ci_provider_undetermined`. Each probe needs a provider signature, never a bare `200` (the GitHub Enterprise `meta` document or its version header, GitLab's version document, a Forgejo or Gitea version document), and a `401` is `Detected` only on a provider signature, otherwise `NotThisProvider`. The probes are implemented where the provider is: the GitHub Enterprise probe in `pm-provider-github`, the GitLab probe in `pm-provider-gitlab`, the Forgejo probe in `pm-provider-forgejo`; all three keep the discipline PLAN-PV-05 settled for Forgejo (unauthenticated, HTTPS only, never a cross-origin redirect). The project's own override `project.ci_provider` is the caller's and read nowhere here. The closed list of outbound calls (a specification list) gets a row for each of the three probe requests (the Forgejo row is deferred here by PLAN-PV-05): the list is an operator-owned specification, so this plan drafts the three rows in its pull request body and reports them as an operator item (Owed outside) and does not edit the list. Tests with `@EnableMockWebServer`: each built-in host without a call, each probe's detection by signature and refusal of a bare `200`, a `401` with and without a signature, all three probes asked for an unknown host, exactly one `Detected` winning, two `Detected` giving `Undetermined`, no answer giving the undetermined outcome, no credential and no cross-origin redirect followed; the parity test of the value set against `EffectiveConfigKeys`; each fails at `5e1cef34`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
5. **`GhCommands`: the GitHub CLI variant's command vectors, and the statements.** (a) Verify first: read `GlabCommands` (its vectors: merge, merge train add, discussions, reply, resolve, job trace, token identity, create merge request), the requirement PM-EXEC-5 and the Module Structure Specification's lines on `pm-provider-github` (native and the `gh` CLI adapter), `GitHubCiProvider` and PLAN-PV-06's reads, and the operations after PLAN-PV-02 to PLAN-PV-04; say in the progress note which operations the CLI variant must cover and whether the specification states a subset. (b) `GhCommands` in `pm-provider-github` composes the `gh` argument vectors, as `GlabCommands` does for `glab` (settled below: it mirrors all of `GlabCommands` and adds the operations `GlabCommands` lacks): a vector is a list of arguments, never a shell string, with the repository and the numbers validated before they are placed in it and no value that starts with `-` accepted as an argument value; the vectors mirror `GlabCommands` (merge with the head bound by `--match-head-commit`, enqueue, the review threads read, reply and resolve, the run's log read, the token identity, `pr create`) and the contract operations of PLAN-PV-02 to PLAN-PV-04 (`pr view` with the observation fields, `pr list --head`, `pr close --comment`, `run cancel`, the check read) and the code-scanning reads of PLAN-PV-06 over `gh api`; GitLab's equivalent vectors for the operations `GlabCommands` lacks are OUT of scope here and recorded in Owed outside; the CLI variant is selected only by the integration's one-variant setting and never alongside the native one. It runs nothing: the execution of a CLI job is the assembly's. The guide section, the ADR (the vector validation; why the variants stay exclusive) and the module README are written with the code. Tests: each vector's exact argument list, a value starting with `-`, a path-like repository and an overlong value refused, the head binding present on merge, the matched negative control that a native-only operation is not given a CLI vector; each fails at `5e1cef34` (`GhCommands` does not exist).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the drafting read `5e1cef34`; the plans PLAN-PV-02 to PLAN-PV-07 are staged and not built then; drop what a merge since settled and name the commit).
- D1: Forgejo's merge is bound to the head, each refusal is mapped or `unknown`, the checks never report an incomplete read as green, the queue operations answer as the contract states and an operation Forgejo cannot perform answers PLAN-PV-04's closed `unsupported` (each fails at `5e1cef34`).
- D2: Forgejo creates, edits, finds and closes as the contract states; an existing open pull request is `REJECTED` (each fails at `5e1cef34`).
- D3: the granted reads on Forgejo carry completeness and the rate limit and an unsupported search is never an empty result (each fails at `5e1cef34`).
- D4: no `pm-core` production file is edited; the kind and its three-value set are spec constants of `pm-provider-ci` equal to `project.ci_provider`; all three probes are asked, exactly one `Detected` wins, two `Detected` and no answer are the derivation outcome `ci_provider_undetermined`, a probe needs a signature and a `401` counts only on one, no probe carries a credential or follows a cross-origin redirect; the three closed-list rows are drafted for the operator.
- D5: the vectors are exact, validated and refuse an option-like value; no variant is chosen alongside the other.
- **No claim that outruns the evidence:** a Done-when met by form is reported as met by form; a Forgejo behaviour that no recorded response shows (the head filter, the merge refusals, an actions-run cancel, the search) is listed as an assumption; nothing here is said to run a CLI job.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` green; per-module `test -pl` runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- The contract types and the GitHub and GitLab mappings (PLAN-PV-02 to PLAN-PV-07); the Forgejo module, the issue source, the pull-request read, the observation and the closed lists (PLAN-PV-05); the git contract (WS-01).
- The consumers of the fact (the project's override, the machine defaults, the derived-fact refresh) and the callers of the operations; any edit of `pm-core` (the `ci_provider` kind is registered by the assembly, not in `pm-core`); a new `unsupported` answer (PLAN-PV-04 deliverable 5(b) defines it); GitLab's CLI vectors for the operations `GlabCommands` lacks.

Owed outside:

- `plan-marshall/plan-marshall-mcp`: the execution of a CLI job, the wiring of the chosen variant of an integration, the registration of the providers in the assembly's provider registry, the registration of the `ci_provider` fact kind with the spec constants of `CiProviderDerivation` (the `DerivedFactKinds` registry, ADR `core-store/053`) and the call of the derivation, and the issue source in the clients' reading.
- Operator item (R24, the closed list of outbound calls is an operator-owned specification, `credentials-and-enrolment/03-audit-and-outbound-https.adoc:44`): the rows for the three host-probe requests (GitHub Enterprise `GET /api/v3/meta`, GitLab `GET /api/v4/version`, Forgejo and Gitea `GET /api/v1/version`, each unauthenticated, HTTPS only); this plan drafts them in its pull request body and does not edit the list.
- GitLab's equivalent CLI vectors for the operations `GlabCommands` lacks (`mr view`, `mr list`, run cancel, the check read, and a code-analysis read): not built here; recorded for a follow-up of `pm-provider-gitlab`, the owner of which the orchestrator names.
- The Forgejo findings half of PLAN-PV-05 (the pull-request review contract) stays with the operator decision recorded there.

Operator decisions owed (R07): none open; both points of the draft are settled below (grilling of 2026-12-11).

- **The write credential is pinned to its origin.** No operation sends a credential to another origin; a refusal is `REJECTED` and nothing is sent.
- **A response without a required member is refused, not defaulted;** an unsupported operation answers with the closed `unsupported` answer of PLAN-PV-04 deliverable 5(b) and is never an empty result.
- **No new hand-written double.** Doubles are EasyMock, provider tests use `@EnableMockWebServer`; no dependency or plugin is added; `pom.xml` is not edited.
- **The ADR rule (R11):** each ADR takes the next free number of its directory at the outline, renumbered against `origin/main` before finalize and after every rebase. Never assume a number.
- **Shipped `.properties` and `.schema.json` files stay byte-stable;** the kind is no `pm-core` registration, so no schema carries it here.
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): `GhCommands` mirrors the whole of `GlabCommands`, not only the code-scanning reads (PM-EXEC-5, module structure) (~75 %).
- Settled at the grilling of 2026-12-11: (1) detection asks ALL three probes; two `Detected` is `Undetermined` (fail closed), there is no order and no "first `Detected` wins"; each probe needs a provider signature, never a bare `200`, and a `401` is `Detected` only on a provider signature. (2) No `pm-core` production edit: the `ci_provider` kind is a spec constant in `pm-provider-ci` (`CiProviderDerivation`) that the assembly registers (ADR `core-store/053`, the `DerivedFactKinds` Javadoc); `DerivedFactKinds.java` and its test leave the surface; `ci_provider_undetermined` is a derivation outcome, not a stored value, and the fact has the three values `github`, `gitlab`, `forgejo` only. (3) The `unsupported` answer is PLAN-PV-04 deliverable 5(b)'s, `ci.cancel-run` and `ci.pr-close` are PLAN-PV-04 deliverable 4's; this plan adds none. The host-probe rows of the closed list of outbound calls are drafted here and reported to the operator (a specification list). (4) `GhCommands` mirrors all of `GlabCommands` and adds `pr view`, `pr list`, `run cancel`, the check read and the code-scanning reads; GitLab's equivalent vectors are out of scope and recorded under Owed outside. (5) The plan builds on PLAN-PV-05 (the Forgejo module and its probe), PLAN-PV-04 (the closed `unsupported`, the completeness rule, the operations of its D5) and PLAN-PV-07 (the granted reads), and still on PLAN-PV-02, PLAN-PV-03 and PLAN-PV-06 for the types and reads it maps; it stays at five deliverables.

## Claim Labels

Read at `5e1cef34` (providers at `5e1cef34`; the plans PLAN-PV-02 to PLAN-PV-07 are staged, so the types deliverables 1 to 3 implement do not exist).

- OBSERVED: `CiProvider` carries `whoami`, `issueView`, `issueComment` and `prView` only (`pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProvider.java:55-107`); `pm-provider-forgejo` does not exist (PLAN-PV-05 builds it).
- OBSERVED: there is no `GhCommands`; `GlabCommands` exists in `pm-provider-gitlab` with the vectors merge, merge train add, discussions, reply, resolve, job trace, token identity and create merge request (`pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GlabCommands.java`).
- OBSERVED: requirement PM-EXEC-5 asks exactly one variant per integration, native or CLI (`../plan-marshall-documentation/doc/requirements/06-execution.adoc:64-78`), and the Module Structure Specification lists `pm-provider-github` as the native adapter and the `gh` CLI adapter (`doc/specification/module-structure.adoc:173,595-600`), Forgejo as native only.
- OBSERVED: `DerivedFactKind.CI_PROVIDER` exists (`pm-core/src/main/java/de/planmarshall/core/store/DerivedFactKind.java:37`) and `DerivedFactKinds.java:27` says the kind belongs to the CI contract and registers none, the consumer registering its kind with the value schema when it lands (ADR `core-store/053`: the registry is an instance the composition owns); `project.ci_provider` is an enumeration of `github`, `gitlab`, `forgejo` (`EffectiveConfigKeys.java:65`); `ForgeUrl.BUILT_IN_HOSTS` maps the three public hosts.
- OBSERVED: the derivation rule is specified (`doc/specification/store-schemas/09-derived-facts-and-build-timings.adoc:48`).
- HYPOTHESIS: the Forgejo API serves the merge with `head_commit_id`, the commit statuses, the pull-request create, edit and close, a head filter on the pull-request list and an actions-run cancel; each is confirmed against the documentation and a recorded response at the outline, and a missing one is the contract's "not supported" or a filtering in the operation, stated in the ADR (verify-first, deliverables 1 and 2).
- HYPOTHESIS: Forgejo offers no code search the contract's `ci.code-search` can use on every instance; verify at the outline (deliverable 3).
- OBSERVED: the closed list of outbound calls is a specification list (`credentials-and-enrolment/03-audit-and-outbound-https.adoc:44`), so its rows for the three probe requests are drafted by this plan and reported for the operator, not edited (settled above); verify first that no probe request is already named there.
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
- `pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/CiProviderDerivation.java` (new; it carries the `ci_provider` kind and its three-value set as spec constants)
- `pm-providers/pm-provider-ci/src/test/java/de/planmarshall/provider/ci/CiProviderDerivationTest.java` (new)
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GhCommands.java` (new)
- `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubHostProbe.java` (new)
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GhCommandsTest.java` (new)
- `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubHostProbeTest.java` (new)
- `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabHostProbe.java` (new)
- `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabHostProbeTest.java` (new)
- `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/HostProbeResult.java` (PLAN-PV-05's module-local result, adapted to `HostProbe`)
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

Not surface (R19): the contract types of PLAN-PV-02 to PLAN-PV-07 (read, not changed), `pm-core` (including `DerivedFactKinds.java`: no production edit), the closed list of outbound calls (`03-audit-and-outbound-https.adoc`, drafted for the operator), `pm-workflow`, `pm-runtime`, the git contract, `pom.xml`.

## Dependencies and Sequencing

- Depends on: PLAN-PV-02, PLAN-PV-03, PLAN-PV-04, PLAN-PV-05, PLAN-PV-06, PLAN-PV-07, PLAN-PV-14
- Edge note: PLAN-PV-14: the completeness rule (an empty or cut read is never green and never complete) that deliverable 1 maps onto Forgejo's checks and deliverable 3 onto its granted reads, as corrected there; PLAN-PV-05: the Forgejo module and its probe; PLAN-PV-04: the closed `unsupported`, `ci.cancel-run`, `ci.pr-close`; PLAN-PV-07: the granted reads Forgejo maps; PLAN-PV-02, PLAN-PV-03 and PLAN-PV-06: the types, merge operations and code-scanning reads D1 and D5 map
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
