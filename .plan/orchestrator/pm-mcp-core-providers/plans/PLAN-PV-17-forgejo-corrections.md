# PLAN-PV-17: The Forgejo corrections: create reads only open pull requests, a `409` is not a moved head by itself, and the host probes are proven on their production factories

epic: pm-mcp-core-providers
workstream: WS-02-ci-contract-and-providers
lane: runbook
package: none (the specialised leftover plan of the Forgejo provider and the host probes, R22 point 3b: the findings of the layer analysis of PLAN-PV-08, `landings/PLAN-PV-08.md`, that the `handle-open` run of 2026-12-18 placed; operator word of 2026-12-18: item 1, answer "1", two disjoint leftover plans, with PLAN-PV-18)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-PV-17-forgejo-corrections.md` and is queued as one row file, `queue/PLAN-PV-17.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief. A later finding of the same surface is appended to it while it is staged (R22 point 3a). It holds three deliverables.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-providers/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states (s5 at the staging of this plan), and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R02, R03, R04, R05, R06, R07, R08, R10, R11, R12, R18, R19, R20, R22, R24. (R10: every correction is proved by a test that fails first at the head of `main`, and a test added for behaviour that is already right is proved by a named mutation that turns it red, with the mutation log written AFTER the last code change; R11: ADR numbers are placeholders `NNN` renumbered against `origin/main`; R12: a log record only where a deliverable logs, then asserted by its constant.)

Plan parameters:

- R06 developer documentation: `pm-providers/pm-provider-forgejo/doc/developer/provider-forgejo.adoc` and `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc` where the probe text changes; the ADR directories `pm-providers/pm-provider-forgejo/doc/adr/provider-forgejo/` (`005` is the highest at `4eab77126`; ADRs `003` to `005` are amended in place) and `pm-providers/pm-provider-ci/doc/adr/provider-ci/` (`024` is the highest at `4eab77126`; PLAN-PV-18 stages ADRs there too, so no number is assumed); layout: workstream WS-02.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `javadoc`, `java-lombok`, `junit-core`, `cui-testing`, `cui-http` and `cui-http-testing` of the skills the project configures for the files below; say in the first progress note which you read.

## Objective

Two defects of the Forgejo adapter that PLAN-PV-08 shipped are settled by reading and fixed here, and the host probes of the three forges are proven where they run. Creating a pull request on a Forgejo repository reads every pull request of the repository in every state, capped at 2,500, so a long-lived busy repository can never get one created; only the open pull requests matter for the duplicate rule. A merge refused with `409` is reported as a moved head before any follow-up read, so a merge conflict that Gitea or Forgejo answers with `409` reads as a retryable `head_moved` instead of `conflict`. And the property "no credential, no cross-origin redirect" of the host probes is proven on the production factory of the Forgejo probe alone, and only partly. It adds no operation and changes no operation's contract.

## Provenance

- Placed by R22 point 3b (revision s5): no staged plan fits; PLAN-PV-08 shipped on 2026-12-18 (#1046, `4eab77126`) and PLAN-PV-18 reads the GitHub reads and code scanning, not Forgejo.
- Deliverable 1: L3-1 of `landings/PLAN-PV-08.md` (settled by reading, `ForgejoCiProvider:339-347`, `ForgejoClient:60-63`, `:698-703`).
- Deliverable 2: L3-2 of `landings/PLAN-PV-08.md` (settled by reading, `ForgejoCiProvider:255-258`); whether Forgejo answers a conflict with `409` is not shown by reading and is a watch (the Forgejo wire shapes, ADR `provider-forgejo/005`).
- Deliverable 3: L2-1, L2-3, L2-4 and L3-5 of `landings/PLAN-PV-08.md`.
- Not carried here: L3-6 (`HostProbe.parseHost` accepts any DNS-shaped name or IP literal and any port, and the derivation ignores the port in its table lookup; whether internal hosts are to be refused is a design question, not placed, and it stays in the landing record); the minors L2-6 and L2-7 (hand-listed name sets, the inline suppressions) stay in the record; the unverified wire shapes and the unauthenticated GitLab `/api/v4/version` signature stay in the Watches.
- Owed outside: see Standing Constraints.

## Deliverables

Three deliverables, one commit per concern, built in the order 1 to 3. Each one first re-reads its points at the head of `main` and says in the progress note what it found. A deliverable that is not built is reported as not built in the landing message and the pull request.

1. **Creating a Forgejo pull request reads only the open pull requests of the repository.** (a) Verify first. Read `ForgejoCiProvider.createPullRequest` (`:336-352`: it asks `ForgejoClient.pullRequests()` for the existing rows, refuses with `FAILED` when the read is incomplete, and refuses when an open row has the same head ref and owner), `ForgejoClient.pullRequests` (`:698-712`: the path is `/pulls?state=all`, paged by `LIST_PAGE_SIZE` 50 up to `MAX_LIST_PAGES` 50, so the read ends incomplete above 2,500 pull requests), the callers of `pullRequests()` (`find` needs every state and keeps the read as it is) and ADR `provider-forgejo/005`. Say in the note whether the forge's state filter is recorded anywhere by now. (b) Give the client a read of the open pull requests only (a state parameter on the read, not a second copy of the paging loop) and use it for the duplicate rule of `create`; the page cap still ends in `FAILED` for a repository with over 2,500 OPEN pull requests, stated in the Javadoc and the guide. (c) Test: a repository whose listing holds more pages in `state=all` than the cap but fewer open pull requests creates the pull request; a repository with an open pull request of the head is refused as before; the request carries `state=open`; `find` still reads `state=all`. (d) Amend ADR `provider-forgejo/005` and the guide where they name the create read.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **A `409` on a Forgejo merge is classified by the follow-up read, not assumed to be a moved head.** (a) Verify first. Read `ForgejoCiProvider` (`headMoved(status, reason)` at `:255-258`: every `409` answers `true` before the table and before any follow-up read; the arm at `:239-251` re-reads the pull request for an ambiguous `405` or `422`; `merge` at `:215` binds the head with `head_commit_id`), `ForgejoClient.merge` (`:568-581`), `MergeRefusal` (the FORGEJO rows and `bySignature`), the test `ForgejoOperationsTest:229-243` (it feeds only a `409` whose text says the head moved) and ADR `provider-forgejo/003` and `005`. Say in the note whether a recorded Forgejo or Gitea merge answer exists by now; Gitea's merge API documents `409` for a merge conflict as well as for a mismatched `head_commit_id` (a third-party lead, re-read at the outline). (b) A `409` takes the table first (a text that names the moved head or a conflict decides), and a `409` the table does not classify takes the one follow-up read of the pull request, whose head against the expected head decides `head_moved`, `conflict` or `unknown`; never `head_moved` by status alone. (c) Test per case: a `409` with head-moved text, a `409` with conflict text, a `409` with no text whose re-read shows the head moved, one whose re-read shows an unchanged head, and one whose re-read fails; the request count is asserted. (d) The two records `ForgejoClient.MergeAnswer` and `PullRequestRow` have four components and carry no `@Builder`; where this deliverable touches them they gain it (the rule of `java-lombok`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:java-lombok, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The host probes are proven on their production factories, and the dead and overstated parts are removed.** (a) Verify first. Read `ForgejoHostProbe` (`:187` the version-shape match, the class Javadoc `:39`, the `401` rule `:201-208`), `ForgejoHostProbeTest` (`:176-210` the four single cases, `:185` "both together" as message plus url, `:338`, `:356-370` the production redirect to `127.0.0.1:1`, `:376` the only user of `HostProbeResult`), `GitHubHostProbe` (`clientOfOrigin` `:106`, `unauthenticated()` `:161`) and `GitLabHostProbe` (`clientOfOrigin` `:107`, `unauthenticated()` `:171`), their tests (which build their own `HttpClient`), `HostProbeResult` (public, used only by that test and a row of the guide) and ADR `provider-ci/024`. (b) Prove, on the production factory of the GitHub and the GitLab probe as the Forgejo test does, that no credential is sent and that a redirect to another host is not followed; for Forgejo, make the redirect test leave the host (not only the port) and test the `401` rule with the header and the swagger url together. (c) Delete `HostProbeResult` and its test arm and the guide row, or adapt it, as the verify-first read shows; `ForgejoHostProbe` returns `HostProbe.Answer` already. (d) The Forgejo version signature matches a bare `{"version": ...}` document by shape (the Javadoc says "naming Forgejo or Gitea", the code checks no name): state in the Javadoc and ADR `provider-ci/024` what the code does, and keep the rule that two `Detected` answers degrade to `undetermined`; whether to require a marker is NOT decided here (a marker-free Gitea answers exactly this document). (e) Each new test is proved red by a named mutation (R10). (f) **The GitLab probe recognises a stock GitLab's `401`** (operator decision of 2026-12-18, `handle-open` item 4, answer "1"). A recorded response of 2026-12-18 (an unauthenticated `GET https://gitlab.com/api/v4/version`, made by the orchestrator from its own shell): status `401`, no `WWW-Authenticate` header, body `{"message":"401 Unauthorized"}`, headers `content-type: application/json`, `x-gitlab-meta: {"correlation_id":"<id>","version":"1"}`, `x-request-id`, `x-runtime`, `ratelimit-name: throttle_unauthenticated_api`, and, from the front proxy only, `gitlab-lb`, `server: cloudflare`. Verify first: `GitLabHostProbe.refusalSignature` (`:178-184`) accepts a `401` only through a `WWW-Authenticate` containing "gitlab" or a version document in the body, so this answer reads `notThisProvider` (`readVersion` `:145-146`) and a GitLab host outside the host table is never derived. Then: a `401` is `Detected` also when the `X-Gitlab-Meta` header is present (the header's presence only; its value is not parsed and no front-proxy header is a signature); any other `401` stays `notThisProvider`. The recorded response is the fixture of the test (headers and body as above, the correlation id generated), and a `401` with the same body and no `x-gitlab-meta` stays `notThisProvider`. ADR `provider-ci/024` states the rule and the one instance it was recorded from; the outline re-reads the header on a second instance if one is reachable and says in the note what it found.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing
   - Persona: implementer

Done when: (0) a `401` carrying `X-Gitlab-Meta` is `Detected` by the GitLab probe and the same `401` without it is not, a test shows each; (1) at `4eab77126` `createPullRequest` on a repository with more `state=all` pages than the cap fails with `FAILED`, and after this plan it creates the pull request when the open pull requests fit, a test shows both and the request carries `state=open`; (2) a `409` with no classifying text is classified by the follow-up read and never as `head_moved` by status alone, one test per case above with the request count asserted; (3) the production factory of each of the three probes is exercised by a test (no credential, no cross-host redirect) and each test is red under its named mutation; `HostProbeResult` is deleted or used by production code, and no Javadoc claims a name check the code does not make; every new test is green and `verify -Pcoverage` holds the 80% per module.

## Standing Constraints

Out of scope:

- A new operation, a renamed operation, a changed credential model, the refusal table of any forge but the Forgejo `409` of deliverable 2, the GitHub and GitLab close reads and the code scanning provider (PLAN-PV-18), the routing of the twelve classes (PLAN-CL-55 reads the class the adapter returns) and the assembly's mapping of `MergeRefusal`.
- Whether the probes refuse internal hosts and a port (L3-6), and a marker requirement of the Forgejo version signature.

Owed outside (R24):

- `plan-marshall/plan-marshall-mcp` (the assembly): a recorded Forgejo merge `409` answer for a conflict and for a mismatched head, a recorded `state=open` pull request list, and a recorded unauthenticated GitLab `/api/v4/version` response, which would settle the assumptions of ADR `provider-forgejo/005` and `provider-ci/024`; this plan does not wait for them. The three closed-list rows for the probe requests (`GET https://<host>/api/v3/meta`, `/api/v4/version`, `/api/v1/version`) are the operator's.

Operator decisions owed (R07): none.

- **The forge's own state decides, the body's wording only confirms.** A refusal is never classified into a specific class from a status alone when a follow-up read can decide.
- **A field the answer lacks is never defaulted into a class;** it is `unknown`.
- **No new dependency or plugin;** no `pom.xml` is edited. Doubles are EasyMock, provider tests use `@EnableMockWebServer`; no new hand-written double. Test data from `cui-test-generator`, a literal only where it is the contract (a path, a status or a reason text) and the test says so.
- **Shipped `.properties` and `.schema.json` files stay byte-stable.** No `pm-core` file is edited.
- **The ADR rule (R11):** each new ADR takes the next free number of its module's directory at the outline, renumbered against `origin/main` before finalize and after every rebase. An amended ADR keeps its number. Never assume a number.
- **Condense and point (R05):** a document this plan corrects is reduced to what the code does not state.
- **The pre-commit gate's canonical output is not undone.**
- Where the project analyses its pull requests with Sonar, read the analysis over plain HTTP (`pullRequest=N`, never `branch=<feature>`). An open Sonar issue is fixed in a pushed commit, or dismissed with a stated reason recorded as `{issue-key}: {reason}` and transmitted through `plan-marshall:workflow-integration-sonar:sonar_rest transition --issue-key {key} --transition {falsepositive|wontfix}`. A dismissal the run cannot transmit is a blocker. Do not suppress a finding inline in place of this route unless the operator has confirmed it.

## Claim Labels

- OBSERVED: `createPullRequest` reads every pull request of the repository through `ForgejoClient.pullRequests()` and refuses with `FAILED` when that read is incomplete — read at `ForgejoCiProvider.java` § `createPullRequest` (`:336-352`) at `4eab77126`
- OBSERVED: `pullRequests()` lists `/pulls?state=all` in pages of 50 up to 50 pages — read at `ForgejoClient.java` § `LIST_PAGE_SIZE`, `MAX_LIST_PAGES` (`:60-63`) and `pullRequests` (`:698-712`) at `4eab77126`
- OBSERVED: `headMoved(status, reason)` answers `true` for every `409` before any table or follow-up read — read at `ForgejoCiProvider.java` § `headMoved` (`:255-258`) at `4eab77126`
- OBSERVED: `MergeAnswer` and `PullRequestRow` are records of four components without `@Builder` — read at `ForgejoClient.java` (`:539`, `:680`) at `4eab77126`
- OBSERVED: `HostProbeResult` is a public production record that only `ForgejoHostProbeTest` (`:376`) and a row of `provider-forgejo.adoc` use — read at `4eab77126`
- HYPOTHESIS: the Forgejo list endpoint accepts `state=open` and returns only open pull requests, the way the Gitea API documents it — confirm/refute at a recorded response or the forge's API page (verify-at-outline)
- OBSERVED: an unauthenticated GitLab version read answers `401` with `x-gitlab-meta` and no `WWW-Authenticate` — recorded at `https://gitlab.com/api/v4/version` on 2026-12-18 (one instance, behind a CDN)
- HYPOTHESIS: `X-Gitlab-Meta` is sent by every GitLab instance on its API errors, not by gitlab.com's front proxy alone — confirm/refute at a second GitLab instance or GitLab's source (verify-at-outline)
- HYPOTHESIS: a Forgejo or Gitea merge conflict is answered with `409` — confirm/refute at a recorded response or the forge's API page (verify-at-outline); the code does not depend on it once deliverable 2 is built
- Verify-first clause: before scoping, re-read every point above at the head of `main` and say in the progress note which line numbers moved; a refutation loops back to re-scope.

## Expected Surface

- OBSERVED: `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/ForgejoCiProvider.java` and `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/ForgejoClient.java`
- OBSERVED: `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/ForgejoHostProbe.java` and `pm-providers/pm-provider-forgejo/src/main/java/de/planmarshall/provider/forgejo/HostProbeResult.java`
- OBSERVED: `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/ForgejoCiProviderTest.java`, `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/ForgejoClientTest.java` and `pm-providers/pm-provider-forgejo/src/test/java/de/planmarshall/provider/forgejo/ForgejoHostProbeTest.java`
- OBSERVED: `pm-providers/pm-provider-github/src/main/java/de/planmarshall/provider/github/GitHubHostProbe.java` and `pm-providers/pm-provider-github/src/test/java/de/planmarshall/provider/github/GitHubHostProbeTest.java`
- OBSERVED: `pm-providers/pm-provider-gitlab/src/main/java/de/planmarshall/provider/gitlab/GitLabHostProbe.java` and `pm-providers/pm-provider-gitlab/src/test/java/de/planmarshall/provider/gitlab/GitLabHostProbeTest.java`
- OBSERVED: `pm-providers/pm-provider-forgejo/doc/developer/provider-forgejo.adoc`, `pm-providers/pm-provider-forgejo/README.adoc`, `pm-providers/pm-provider-forgejo/doc/adr/provider-forgejo/003-the-forgejo-merge-refusals-map-into-the-closed-class.adoc` and `pm-providers/pm-provider-forgejo/doc/adr/provider-forgejo/005-the-forgejo-request-shapes-follow-the-forges-api.adoc`
- OBSERVED: `pm-providers/pm-provider-ci/doc/adr/provider-ci/024-the-ci-provider-fact-is-derived-over-a-closed-probe-interface.adoc`
- HYPOTHESIS: `pm-providers/pm-provider-ci/doc/developer/provider-ci.adoc` (only where the probe text changes; verify-at-outline)
- OBSERVED: `doc/Traceability.adoc` [append]

## Dependencies and Sequencing

- Depends on: none
- Edge note: the surfaces it corrects are shipped (PLAN-PV-05 and PLAN-PV-08).
- Overlaps with: PLAN-PV-18 on `doc/Traceability.adoc` (append against append) and the ADR directory of `pm-provider-ci` (numbers renumbered against `origin/main`, R11); no source file is shared. The two plans may run together under the epic's scope 2; the orchestrator pairs them only by the disjointness gate (`corpus cross-check`) at the emit.
- Adjacent to: `pm-providers/pm-provider-ci` `HostProbe.java` and `CiProviderDerivation.java` (the derivation and the host parser stay untouched), the GitHub and GitLab close reads (PLAN-PV-18), PLAN-CL-55 (routes the classes this adapter returns, not a prerequisite).
- Waits outside this epic: none.
- It unblocks nothing else by itself.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-providers/plans/PLAN-PV-17-forgejo-corrections.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
