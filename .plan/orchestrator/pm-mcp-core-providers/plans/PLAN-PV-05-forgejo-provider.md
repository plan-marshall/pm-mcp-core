# PLAN-PV-05: Codeberg and Forgejo as a provider: the module, the issue source, the observation and the host probe

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: forgejo-provider (tasks 1 to 4, the CI-contract half of task 1)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-05-forgejo-provider.md` and is queued as one row file, `queue/PLAN-PV-05.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R06, R07, R08, R10, R11, R12, R13, R18, R19, R20. (R12: a log record only if a deliverable needs one; then `ForgejoLogMessages`, `de.planmarshall.provider.forgejo.log`, prefix `PM_PROVIDER_FORGEJO`, created with its first record and added to `KNOWN_PREFIXES` of `CoreLogMessagesTest`; R13: no `format_version` changes.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-forgejo/doc/developer/provider-forgejo.adoc` (new) and the ADR directory `pm-providers/pm-provider-forgejo/doc/adr/provider-forgejo/` (new, numbering from `001`); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of `/home/oliver/git/plan-marshall/marketplace/bundles/{pm-dev-java,pm-dev-java-cui}/skills/`; say in the first progress note which you read.

## Objective

Codeberg and every Forgejo or Gitea forge are a provider of the product (requirements PM-EXEC-5 and PM-TECH-2, use case UC-STA-4), and the Module Structure Specification lists the module `pm-provider-forgejo`, which does not exist. This plan creates it, implements the issue source and the pull-request reads of the CI contract on the Forgejo REST API (`/api/v1`) with the native variant only, maps `behind` in `ci.pr-observe` for Forgejo, adds the host probe for the derived fact `ci_provider`, and closes the closed lists and the credential key of the package's tasks 3 and 4 by evidence. The findings contract for Forgejo pull-request reviews is not built (operator decision 2026-12-11).

## Provenance

- Old `PLAN-V2-72 D2` (the CI contract over the Forgejo REST API, the findings contract for its reviews): re-cut to the CI-contract half. Deliverable 1 (the module, the issue source, `whoami`) and deliverable 2 (the pull-request read and `ci.pr-observe` with `behind`). The findings half is not built: the operator decided on 2026-12-11 that Forgejo pull-request reviews stay out of the findings contract (accepted in the closure epic's `closing-register.md`).
- Old `PLAN-V2-72 D3` (host detection, the value `forgejo` in the closed lists, the credential key): re-cut at `820d9a5c`. The closed lists and the credential key are already in the code (see Claim Labels); what is left is the probe of `GET /api/v1/version` for a self-hosted host (deliverable 3) and the evidence that every list the package's tasks 3 and 4 name carries the value, with the package retired (deliverable 4).
- Old `PLAN-V2-72 D1` ("Implements Module Structure § Codeberg and Forgejo"): dropped, a statement with no work.
- Package `forgejo-provider` tasks 1 to 4 and its Done When (an issue of a public and of a private repository read against a recorded Forgejo API, Codeberg and a self-hosted Forgejo detected, `ci.pr-observe` mapping `behind` to `true`, `false` and `null`).
- Owed outside: the issue source in the clients (`pm-mcp-clients`, "Left out" of the package); the registration of the `ci_provider` fact kind and the derivation that calls the probes of the three forges (the fact kind "belongs to the CI contract" and "registers its kind when it lands", `DerivedFactKinds.java:27`: no plan of the three epics owns it; reported to the orchestrator); the assembly's wiring of `ForgejoCiProvider` into the `CiProviders` registry.

## Deliverables

Four deliverables, one pull request, one commit per concern, in this order. A deliverable not built is said so in the landing message.

1. **The module `pm-provider-forgejo` and the issue source.** (a) Verify first: read `pm-providers/pm-provider-gitlab/pom.xml` (the pattern of a provider module), the enforcer execution `provider` of the root POM (`pom.xml:321-343`), the Module Structure Specification's section on Forgejo (`git -C ../plan-marshall-documentation show origin/main:doc/specification/module-structure.adoc`, `#forgejo`) and the Forgejo API for `/api/v1/user`, `/repos/{o}/{r}/issues/{n}` and `/issues/{n}/comments`. (b) The new module with its POM (the dependencies of `pm-provider-gitlab` that a provider needs and no other: `pm-core`, `pm-provider-http`, `pm-provider-ci`, the same managed third-party artifacts, no new one), the module entry in `pm-providers/pom.xml`, the version management entry in the root POM `dependencyManagement`, the module README and `pm-providers/README.adoc`, the lists of `CLAUDE.md` that name the modules with tests and the modules that declare Lombok, `package-info.java` with `@NullMarked`. A `ForgejoClient` over the shared origin-pinned HTTP base and `ForgejoCiProvider` implementing `whoami` (the token kind `forgejo_access_token`), `issueView` and `issueComment` with the guard that a number naming a pull request is not read as an issue, and origin pinning like the two existing adapters; a request to another origin or another forge is `REJECTED` before anything is sent. The module relies on no module of the product beyond the three the enforcer allows. Tests with `@EnableMockWebServer` against recorded Forgejo responses: an issue of a public repository and of a private one (the credential read), the comment post, a pull-request number refused as an issue, another origin refused; `BuildGuardsIT` keeps passing (the enforcer rule is unchanged). Each behaviour test fails at `820d9a5c` (the module does not exist).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
2. **The pull-request read and `ci.pr-observe` with the Forgejo mapping of `behind`.** `prView` (the changed paths and their completeness, the head repository, `headWritable`) and the observation of PLAN-PV-02 on Forgejo: `pr_state`, `base_branch` from the pull request's base, `merge_commit_sha`, `head_sha`, `observed_at`; `behind` as `true`, `false` or `null` where Forgejo reports none, derived from the forge's own fields and never guessed; `queue_state` as `not_queued` and `merge_queue_required` as `null` where Forgejo has no merge queue (the outline records what Forgejo's auto-merge changes about that in an ADR). The re-read on every call and the refusal of a response without a required member are the contract's. Forgejo's merge and check operations are not built here (see Standing Constraints). The developer guide `provider-forgejo.adoc` and one ADR per decision taken (the `behind` derivation, the queue values) are written with the code. Tests: `behind` `true`, `false` and `null`, `base_branch`, each `pr_state`, two calls reaching the forge twice, an incomplete response refused; the shared pull-request fixture of `pm-provider-ci:tests` feeds Forgejo as it feeds the other two adapters; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
3. **The host probe for the derived fact `ci_provider`.** (a) Verify first: read `doc/specification/store-schemas/09-derived-facts-and-build-timings.adoc` (the `ci_provider` row: `codeberg.org` is `forgejo` from the host alone, another host is probed by `GET https://<host>/api/v1/version` with the credential whose `url` origin is that host where one exists, no answer is `ci_provider_undetermined`), `ForgeUrl.BUILT_IN_HOSTS` (`ForgeUrl.java:76-79`, which already maps `codeberg.org`) and the closed list of outbound calls (`doc/specification/credentials-and-enrolment/03-audit-and-outbound-https.adoc:44`, "Closed List of Outbound Calls"). (b) A probe in `pm-provider-forgejo` that answers, for a host, a closed detection result: Forgejo or Gitea (the version answer is a Forgejo or Gitea version document), not Forgejo, or undetermined; it goes through the shared HTTP base and `cui-http`, sends the host's credential only to that host's origin, and never follows a redirect to another origin. `codeberg.org` is answered from the table without a request. The probe is the Forgejo half of the derivation; the registration of the fact kind and the calls of the other two forges' probes are not here. Tests with `@EnableMockWebServer`: Codeberg without a request, a self-hosted Forgejo and a Gitea by their version answers, a host answering something else, a host that does not answer, a redirect to another origin refused, a credential not sent to a foreign origin; each fails at `820d9a5c`.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing
   - Persona: implementer
4. **The closed lists and the credential key, closed by evidence, and the package retired.** (a) Verify first: walk every list tasks 3 and 4 of the package name (the project's `ci_provider` override, the machine's provider defaults, a project's integrations, the local configuration's integrations, the audit log's integration records, the credential key `forgejo` with its `url`) at the head and say in the progress note which already carry the value (the code at `820d9a5c` has it in `EffectiveConfigKeys`, `config-project.schema.json`, `local-config.schema.json`, `machine-config.schema.json`, `Provider.FORGEJO` and `credential-file.schema.json`). (b) A list that lacks the value gets it, with its schema parity test, and a parity test walks the lists the tasks name and fails when one of them lacks `forgejo`; no `pm-core` class names the provider as a constant (the neutrality guard `ProviderNeutralityArchTest` keeps passing). (c) The package is retired: `doc/plans/forgejo-provider.adoc` is deleted, its row leaves `doc/plans/README.adoc` and its name leaves every _Depends on_ cell that names it; the watch items the package's Done When names (`PM-WATCH-DISP-19`, `PM-WATCH-PHASE-82`, `PM-WATCH-STORE-50`) are read and each is deleted where a named test covers its guard or rewritten to its remainder; `doc/Traceability.adoc` records PM-EXEC-5 and PM-TECH-2 for the module. The findings half is not a remainder: the operator decided on 2026-12-11 that it is not built, so the package's file records that decision in the retirement and the package is retired.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc, pm-documents:ref-documentation
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `820d9a5c`, the providers and the specifications unchanged at `d9f4aa11`; drop what a merge since settled and name the commit).
- D1: the module builds under the enforcer with the three allowed product dependencies; an issue of a public and of a private repository is read and a comment posted against a recorded Forgejo API; a pull-request number is refused as an issue; another origin is `REJECTED` (each fails at `820d9a5c`).
- D2: `ci.pr-observe` on Forgejo maps `behind` to `true`, `false` and `null` and the forge's own `base_branch`; two calls re-read the forge; a response without a required member is refused (each fails at `820d9a5c`).
- D3: Codeberg is detected without a request, a self-hosted Forgejo and a Gitea by their version answers, an unanswering host as undetermined, a redirect to another origin is refused and no credential reaches a foreign origin (each fails at `820d9a5c`).
- D4: every list the package's tasks 3 and 4 name carries `forgejo`, shown by the parity test; the watch items carry their recorded disposition; the package is retired, with the findings half recorded as not built (operator decision 2026-12-11).
- **No claim that outruns the evidence:** a Forgejo behaviour that no recorded response shows is listed as an assumption; a Done-when met by form is reported as met by form.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` green (minimum 80 % instruction and branch coverage of the new module) and `verify -Pintegration-tests -pl pm-core -am` for `BuildGuardsIT`; per-module runs with `--timeout` (the full `verify` exceeds 1,500 s on this host).
- **Sonar:** the open-finding read at the head (the pull request's open new-code findings, issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

Out of scope:

- The findings contract for Forgejo pull-request reviews, a `FindingSourceKind` value and the change of the neutrality guard's exemption: not built (operator decision 2026-12-11, below).
- Forgejo's merge, enqueue, queue membership, check read, pull-request creation and lookup (PLAN-PV-03 and PLAN-PV-04's operations): the package's Done When asks for the observation only, and no plan of the epic carries the rest on Forgejo; it is reported to the orchestrator.
- The granted reads on Forgejo (`ci.org-repos`, `ci.code-search`, `ci.repo-file`, `ci.labels`, PLAN-PV-07).
- A CLI variant: the module is native only (the Module Structure Specification).

Owed outside:

- `plan-marshall/pm-mcp-clients`: the issue source of Codeberg in both clients.
- `plan-marshall/plan-marshall-mcp`: the wiring of `ForgejoCiProvider` into the registry and the call of the host probe from the derivation of `ci_provider`.

Operator decisions owed (R07):

- **Merge and checks on Forgejo:** whether a follow-up plan maps the finalize operations of PLAN-PV-03 and PLAN-PV-04 for Forgejo (it has no merge queue; its auto-merge is a different act). Settled by the delegated decision below: PLAN-PV-08 carries them.

- **Native variant only; no process is started.** The module opens no connection except through the shared HTTP base.
- **No new third-party dependency or plugin;** the module POM uses the managed artifacts of the other provider modules and `pom.xml` is edited only for the module's version management entry. The module itself is the one the Module Structure Specification names.
- **No `pm-core` class names a provider** (`ProviderNeutralityArchTest`): the value `forgejo` stays a string in `pm-core`.
- **The ADR rule (R11):** the module's ADR directory starts at `001`; the repository's `doc/adr/` is not touched without a repository-wide decision.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar (read it over plain HTTP: `pullRequest=N`, never `branch=<feature>`): an open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker.
- Operator decision (2026-12-11, answer 1 of the open questions): Forgejo pull-request reviews stay out of the findings contract. No `FindingSourceKind` value for Forgejo is added and the exemption of `ProviderNeutralityArchTest` (exactly `GITHUB_PR` and `GITLAB_MR`) is unchanged. Accepted in `pm-mcp-core-closure/closing-register.md`. The outline does not ask again.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the Forgejo finalize operations and granted reads are PLAN-PV-08's; this plan stays at the CI half the package's Done When asks for.

## Claim Labels

- OBSERVED: no `pm-provider-forgejo` directory exists; `pm-providers/pom.xml` lists git, http, ci, github, gitlab and sonar (`pm-providers/pom.xml:19-24`); the root POM's `dependencyManagement` lists the six (`pom.xml:100-130`).
- OBSERVED: the value `forgejo` is already in the closed lists of the code: `project.ci_provider` (`pm-core/src/main/java/de/planmarshall/core/config/EffectiveConfigKeys.java:65`) and `local-config.integrations.forgejo` with its `credential_key` (`:120-121`), `config-project.schema.json:31`, `local-config.schema.json:18`, `machine-config.schema.json:122`, `Provider.FORGEJO` (`pm-runtime/src/main/java/de/planmarshall/runtime/config/Provider.java:33`) and the token kind `forgejo_access_token` (`credential-file.schema.json:14`).
- OBSERVED: `ForgeUrl.BUILT_IN_HOSTS` maps `codeberg.org` to `forgejo` and the grammar knows the Forgejo pull-request tabs (`pm-providers/pm-provider-ci/src/main/java/de/planmarshall/provider/ci/ForgeUrl.java:76-79`).
- OBSERVED: the `provider` enforcer allows a provider module `pm-core`, `pm-api`, `pm-provider-http` and `pm-provider-ci` among the product modules (`pom.xml:333-341`); the Module Structure Specification's `pm-provider-forgejo` section says native only, no CLI variant, and relies on `pm-provider-ci`, `pm-provider-http` and `pm-core` (`plan-marshall-documentation` `origin/main`, `doc/specification/module-structure.adoc:181-183, 595-600`).
- OBSERVED: the `ci_provider` fact kind has no registration: `DerivedFactKinds` registers no concrete kind and names `ci_provider` as the CI contract's to register (`pm-core/src/main/java/de/planmarshall/core/store/DerivedFactKinds.java:27`); the specification's derivation row (`doc/specification/store-schemas/09-derived-facts-and-build-timings.adoc`, the `ci_provider` row) names the three probes.
- OBSERVED: the package's Done When asks for the issue read, the detection of Codeberg and a self-hosted Forgejo, and `ci.pr-observe` mapping `behind` (`doc/plans/forgejo-provider.adoc`, Done When); its index row relies on `ci-contract-finalize-operations` (`doc/plans/README.adoc:102-106`).
- OBSERVED: `FindingSourceKind` has no Forgejo value and the neutrality guard exempts exactly `GITHUB_PR` and `GITLAB_MR` (`pm-core/src/main/java/de/planmarshall/core/findings/FindingSourceKind.java`, `pm-core/src/test/java/de/planmarshall/core/guard/ProviderNeutralityArchTest.java`).
- HYPOTHESIS: Forgejo's pull-request response carries `merge_base`, `base.sha`, `mergeable` and `merged`, so `behind` is derived as "the base branch's head differs from the pull request's `merge_base`", with `null` where a field is absent — confirm or refute against recorded Forgejo responses and the Forgejo API documentation at the outline (verify-first, deliverable 2).
- HYPOTHESIS: Forgejo reports no merge queue, so `merge_queue_required` is `null` and `queue_state` is `not_queued` for an open pull request — confirm or refute at the outline (verify-first, deliverable 2).
- HYPOTHESIS: `GET /api/v1/version` answers a version document without authentication on Codeberg and on most self-hosted instances and with `401` on some private ones; the probe handles both (verify-first, deliverable 3).
- HYPOTHESIS: the specification's remark that the provider modules "each carry a rule of their own" for outbound calls (`03-audit-and-outbound-https.adoc:44`) is met by the shared HTTP base alone, since no provider module declares ArchUnit at `820d9a5c` (`CLAUDE.md`, Dependencies: ArchUnit in `pm-runtime` and `pm-core` only) — confirm at the outline, and report the gap if it is one (verify-first, deliverable 1).
- Verify-first clause: the outline re-reads each point at the head of `main` before it acts; a point settled by a merge since is dropped with the commit named.

## Expected Surface

Declared by file. The new module is a package that does not exist yet, so its files are listed as new.

- `pm-providers/pm-provider-forgejo/pom.xml` (new)
- `pm-providers/pm-provider-forgejo/README.adoc` (new)
- `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/package-info.java` (new)
- `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/ForgejoClient.java` (new)
- `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/ForgejoCiProvider.java` (new)
- `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/ForgejoHostProbe.java` (new)
- `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/ForgejoCiProviderTest.java` (new)
- `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/ForgejoClientTest.java` (new)
- `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/ForgejoHostProbeTest.java` (new)
- `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/AbsenceContractsTest.java` (new)
- `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/testing/AssertionMessageScanTest.java` (new)
- `pm-providers/pm-provider-forgejo/src/test/resources/assertion-message-allow-list.txt` (new)
- `pm-providers/pm-provider-forgejo/doc/developer/provider-forgejo.adoc` (new)
- `pm-providers/pm-provider-forgejo/doc/adr/provider-forgejo/001-behind-is-derived-from-the-forges-own-fields-and-is-null-where-it-reports-none.adoc` (new)
- `pm-providers/pom.xml`
- `pm-providers/README.adoc`
- `pom.xml`
- `CLAUDE.md`
- `pm-core/src/test/java/de/planmarshall/core/config/ProviderListsParityTest.java` (new; the parity walk of deliverable 4 over the `pm-core` lists, the name is the outline's)
- `pm-runtime/src/test/java/de/planmarshall/runtime/config/ProviderListsParityTest.java` (new; the same walk over the `pm-runtime` lists: the machine provider defaults and the credential file)
- `doc/implementation-watch/model-work.adoc`
- `doc/implementation-watch/phase-workflows.adoc`
- `doc/implementation-watch/store-schemas.adoc`
- `doc/plans/forgejo-provider.adoc`
- `doc/Traceability.adoc` [append]
- `doc/plans/README.adoc` [append]

Not surface (R19): `pm-core` production classes (the lists already carry the value; a change there is made only if the walk of deliverable 4 finds a list without it, and the landing names it), `FindingSourceKind` and `ProviderNeutralityArchTest` (the operator's decision), `pm-provider-ci` and the two adapters (PLAN-PV-02 to PLAN-PV-04), the specifications.

## Dependencies and Sequencing

- Depends on: PLAN-PV-02
- Waits outside this epic: none. The package's index row names `ci-contract-finalize-operations` for the `behind` member of `ci.pr-observe`, which PLAN-PV-02 builds.
- Overlap: this plan adds a module and edits no file of PLAN-PV-03, PLAN-PV-04 or PLAN-PV-07 except the shared bookkeeping files; the root `pom.xml`, `pm-providers/pom.xml`, `CLAUDE.md` and `doc/plans/README.adoc` are edited by it alone in this epic. It uses the contract types of PLAN-PV-02 and the shared pull-request fixture of `pm-provider-ci:tests`; the epic sequences it after PLAN-PV-02. The honest dependency for the operations of PLAN-PV-03 and PLAN-PV-04 on Forgejo is a follow-up plan; this plan does not wait for them.
- Milestone: the index row says Milestone 6; the word of 2026-12-10 stages the work, and emitting it is a separate word.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-05-forgejo-provider.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
