# Landing Analysis: PLAN-PV-08 — provider completeness

epic: pm-mcp-core-providers
workstream: WS-02
pr: #1046 (https://github.com/plan-marshall/pm-mcp-core/pull/1046), merged at `4eab7712695eb61351fad55a24511c5ef052173a`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the messages
> `rb-pv-08-provider-completeness-001.md` (an interim checkpoint, `merge_state=open`, written when the run stopped on the Sonar
> gate) and `rb-pv-08-provider-completeness-002.md` (the final report of the resumed run, `merge_state=merged`), after verifying
> their claims against git, the PR and the merged tree. The messages are leads, not facts. PLAN-PV-08 is the last plan of the
> epic: the Forgejo operations (D1-D3), the `ci_provider` derivation with three host probes (D4), the `gh` CLI argument vectors
> (D5) and the three leftovers the operator placed in it on 2026-12-16 (D6-D8).

## Deliverable Fidelity vs Spec

Corroborated: PR #1046 reads `merged` through `ci pr view` and `ci pr queue-state` (merge-group run `50181608114`
`success`, not in a queue); 44 files (+5,138/-348), all under `doc/` or `pm-providers/`: **no `pm-core`, `pm-runtime`,
`pm-workflow` or POM file** is in the net diff (`git diff --name-only 4eab77126^1 4eab77126`, *re-read*). `review-gate` (re-read
on #1046): 0 unresolved threads, 0 body findings, `merge_allowed: true` (`all_handled`), the same as message 002 states.
Every commit the narratives cite resolves (`24494c427`, `093061611`, `075c9b532`, `f57f034c5`, `06ce9b469`, `7eba0484c`,
*re-read* with `git cat-file`). The lane is `runbook` (harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`;
`plugin_version` and `total_tokens` are `unknown`); `guard: none on this harness (unenforced)`. `landing-check` on message 002:
`complete: false` (`total_tokens`, `plugin_version`), `surface_delta: unmeasured`.

**`deliverables_done=0` of 8 is the lane's own reading of its evidence rule, not the state of the code.** The lane could
not produce a failing-at-base run for D1-D3, D5, D7 and D8 (the base tree has no `pm-provider-forgejo` module or no
`GhCommands`), and its D6 mutation logs predate the fix commit. The leaf read the code against each deliverable: all eight are
present and trace to tests that can fail by reading. The counts are therefore recorded as stated, the zero as the lane's
evidence verdict, and the deliverables as shipped in form.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 Forgejo merge, checks, run cancel | shipped; one premise false, one defect (L1-1, L3-2) | `ForgejoClient.merge` sends `Do` and `head_commit_id`; refusals map through `MergeRefusal.bySignature`, an ambiguous `405`/`422` takes one pull-request re-read, anything else is `unknown`; enqueue answers `BLOCKED` and `queueMembership` absent without a request; checks reduce to the newest status per context with a page cap that is never green; the origin is pinned (`ForgejoOperationsTest:206-419`, leaf). `headMoved` answers `true` for every `409` (`ForgejoCiProvider:255-258`, *re-read*). |
| D2 Forgejo create, edit, find, close | shipped; one defect (L3-1) | create refuses a draft and an existing open pull request of the head; find filters client-side; close reads the state first, reuses a marker comment and posts one comment (`ForgejoOperationsTest:421-645`, leaf). Create reads the whole `state=all` list, capped at 50 pages of 50 (`ForgejoCiProvider:339-347`, `ForgejoClient:60-63`, `:698-703`, *re-read*). |
| D3 Forgejo granted reads | shipped | `org-repos`, `repo-file` and `labels` carry completeness; code search answers the closed `UnsupportedOperation`, never an empty result (`ForgejoCiProvider:481-519`, leaf). The rate limit is the shared HTTP base's outcome, not a Forgejo member. |
| D4 `ci_provider` derivation and three probes | shipped; the parity premise is false (L1-2) | `CiProviderDerivation`: the table answers without a probe, all probes are asked, exactly one `Detected` wins, two or none give `ci_provider_undetermined`; EasyMock with `verify()` (leaf). **No `pm-core` file is edited** (*re-read*). `project.ci_provider` is `TEXT` (`EffectiveConfigKeys:65`, *re-read*), so the spec's "value set equal to the enumeration, proved by a test" cannot exist; the lane says so and pins the `Text` domain. |
| D5 `GhCommands` | shipped; one test is partly vacuous (L2-6) | exact vectors, validation, the head binding on merge (`GhCommandsTest:78`, `:241-264`, leaf). |
| D6 Forgejo probe wiring and one 401 rule | shipped; evidence partial (L2-4) | the message arm is gone; header alone, swagger url alone, message alone and neither are tested (`ForgejoHostProbeTest:176-210`, leaf). |
| D7 newest-first close read | shipped; a bound gap, a duplicate-comment case (L2-5, L3-3) | `existingId.isEmpty() && !existing.complete()` no longer decides; ADR `provider-ci/021` amended (leaf). |
| D8 App organisation read can be COMPLETE | shipped; no reason member (L2-5) | `repository_selection: all` and `listed >= total_count` is `COMPLETE`; subset, absent member and below-total stay `NOT_VISIBLE` (`GitHubClient:1424-1440`, leaf). |
| Done-when | met by form for the criteria that need a base run | the spec's Done-when has bullets only for D1-D5; D6-D8 criteria sit at the tail of the Sonar bullet (L1-4). |
| build, review, Sonar | reported met | scoped `verify -Pcoverage` 1,178 tests at `6b7f8917f`, CI green, Sonar 21 -> 0 and gate OK are the messages'; not re-run. |

Surface: **eleven files changed that no declared entry names**, all explained: `MergeRefusal.java` and `MergeRefusalTest.java`
(D1, against the spec's own "Not surface", L1-1); `HostProbeTest.java`; `ForgejoOperationsTest.java` (the spec names
`ForgejoClientTest`); the Forgejo `README.adoc`; `GitHubCiOperationsTest.java`; and five ADRs (`provider-ci/024`,
`provider-forgejo/003`-`005`, `provider-github/008`, which the `NNN` entries stand for). **Declared and untouched:**
`doc/plans/README.adoc` (the one real omission, an orchestrator-owned file), `CiOperationConformanceTest`, `ForgeUrl` and
`ForgeUrlTest`, `ForgejoClientTest`, `InstallationTokens` and its test, `PullRequestClosure`; all conditional entries.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface) — reason: every full-ship
  landing gets its own leaf. It wrote nothing and ran no build or test.
- **Verdict:** layer 1: spec sound in intent, **two premises false at the merge parent** (no absent-queue refusal exists; the
  config key is not an enumeration) and an unverified GitLab signature; layer 2: all eight deliverables trace to code and to tests
  that can fail, no major, minors; layer 3: **two defects settled by reading**, weaker points, and live-forge facts. No blocker.
  Nothing is placed (plan profile `default`).
- **Re-read by the orchestrator at the cited lines of `4eab77126`:** `ForgejoCiProvider:250-262`, `:336-352`;
  `ForgejoClient:58-63`, `:536-540`, `:677-681`, `:698-712`; `MergeRefusal:38-66`; `EffectiveConfigKeys:65`;
  `GitHubClient:758-766`; the `pm-core`/`pm-runtime`/`pm-workflow`/POM diff (empty); the six commit hashes; `HostProbeResult`'s
  references; `commentPostedCloseFailedUnknown`'s references. Not re-read, kept as leads of the leaf: the probe test bodies,
  `GitLabHostProbe:157`, the ADR bodies, `GitHubClient:736-751`, the suppression sites, `GhCommandsTest:267-278`,
  `ForgejoCiProviderTest:861-912`, every count, log and Sonar result.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | major (premise) | D1 maps Forgejo's refusals into "the closed class of PLAN-PV-03" and asks for "the refusal PLAN-PV-03 fixes for an absent queue". The class of twelve holds no absent-queue refusal (`MergeRefusal:38-66`, *re-read*: `QUEUE_REQUIRED` means the base requires a queue). The lane chose `BLOCKED` for `ci.enqueue` and ADR `provider-forgejo/004` rejects `queue_required`: defensible, but the premise was false. The spec also forbids changing the contract type while the per-forge table lives in it (the `FORGEJO` rows of `MergeRefusal`, the edit the lane made). |
| L1-2 | major (premise) | D4's "the value set equals the enumeration of `project.ci_provider`, proved by a test" is false: the key is `TEXT` (`EffectiveConfigKeys:65`, *re-read*). **This premise was also in Claim Labels as an OBSERVED claim ("an enumeration of `github`, `gitlab`, `forgejo` (`EffectiveConfigKeys.java:65`)") and the orchestrator's re-grounding of 2026-12-17 marked it `corroborated`: that verdict was wrong** (the line cited does say `project.ci_provider`, and the claim's own wording was not read against the domain). It is persisted `contradicted` now. |
| L1-3 | major, not shown by reading | the unauthenticated `GET /api/v4/version` of GitLab is assumed to answer with a provider signature; a stock self-hosted GitLab that answers a bare `401` leaves the host `undetermined` (`GitLabHostProbe:157`, leaf). No recorded response; ADR `024` states the shape as an assumption. |
| L1-4 | minor | the Done-when has bullets for D1-D5 only; D6-D8 criteria are appended to the Sonar bullet, "it stays at five deliverables" survives in a settled item, D6 has no skills line, and the files D7 and D8 modify are listed under OBSERVED, not in Expected Surface. |
| L1-5 | minor | the Forgejo/Gitea wire behaviours D1-D3 rest on (merge `409`/`405`/`422` bodies, no head filter, unpaged ascending issue comments, status history order, contents shapes) are assumptions with no recorded response (ADR `provider-forgejo/005`); a live forge settles them. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | minor | `HostProbeResult` was to be "adapted to `HostProbe`"; `ForgejoHostProbe` returns `HostProbe.Answer` directly and `HostProbeResult` stays public, used only by `ForgejoHostProbeTest:376` and a guide row (*re-read*): dead production code, and its test passes `null` to a non-`@Nullable` component. |
| L2-2 | minor | `CiProviderDerivationTest:43-51` asserts the value set equals a literal list and that the config domain is `Text`; it proves no equality, and none is possible (L1-2). Reported honestly by the lane. |
| L2-3 | minor | the "no credential, no cross-origin redirect" property of the GitHub and GitLab probes is shown on clients the tests build themselves; `clientOfOrigin` and the production `unauthenticated()` factories (`GitHubHostProbe:161`, `GitLabHostProbe:171`) are referenced by no test. Only the Forgejo production factory is proven. |
| L2-4 | minor | D6: the 401 rule is one rule in code (`ForgejoHostProbe:201-208`) and the four single cases are tested; "both together" is tested as message plus url, not header plus url; the production-redirect test redirects to `127.0.0.1:1` (a port only), so "a different host" is not shown; the named-mutation logs predate the fix commit. |
| L2-5 | minor | D7/D8: no GitHub or GitLab test serves more than the bound (the GitHub tests fake a `Link` to page 12; the GitLab tests use a cross-origin next link; the lane admits the GitLab gap); `commentPostedCloseFailedUnknown()` lost its only production use and stays, used by `CiOperationValuesTest:104` only (*re-read*); `NOT_VISIBLE` carries no reason (`CheckRuns.Completeness` has no reason member). The interim narrative's `appOrgReposSelectedSubsetIsNotVisible` and `appOrgReposAbsentSelectionIsNotVisible` became parameter rows. |
| L2-6 | minor | `GhCommandsTest:267-278` checks the native-only negative control against four hand-listed method names, so a new CLI vector for another native-only operation does not fail it; `ForgejoCiProviderTest:861-912` keeps a hard-coded "implemented" set beside the guide-derived unsupported set. |
| L2-7 | minor, not shown by reading | the lane says three inline suppressions were added; there are four in production (`S1075` at `ForgejoClient:93`, `:96`, `GitHubClient:697`; `S6416` at `GhCommands:358`); the `GitHubClient` one is method-level and wider than the trigger; whether `S6416` is a false positive needs the analyzer. |
| L2-8 | info | The narrative's counts (1,178, 829, 390, 719), log files and failing-at-base runs are runs, not shown by reading. `deliverables_done=0/8` is the lane's evidence rule; by code D1-D8 are present. |

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ForgejoCiProvider:339-347` (*re-read*), `ForgejoClient:60-63`, `:698-703` | `createPullRequest` on a repository with more than 2,500 pull requests (page 50 of limit 50, `state=all`) | the existing-pull-request read ends incomplete and create answers `FAILED` and never creates; only `OPEN` pull requests matter for the duplicate rule, so `state=open` would bound the population. A long-lived busy repository can never get a pull request created through this provider. `find` legitimately needs all states | major |
| L3-2 | `ForgejoCiProvider:255-258` (*re-read*) | a Forgejo or Gitea merge answered with `409` for a merge conflict (the Gitea merge API uses `409` for a conflict as well as for a `head_commit_id` mismatch; a live response settles it) | `headMoved` returns `true` before the table or any follow-up read: a conflict is reported as `head_moved`, a retryable state, instead of `conflict`. The test (`ForgejoOperationsTest:229-243`) feeds only a head-moved `409` | major |
| L3-3 | `GitHubClient:698`, `:736-751` | a pull request with 201 comments whose close marker is comment 200, then one later comment | the "newest-first" read is the first page plus the `Link rel=last` page only; the last page holds the newest `N mod 100`, not the newest 100, so page 2 is skipped, the marker is missed, a second marked comment is posted and the pull request closes: a duplicate comment, no blocked close | minor |
| L3-4 | `GitHubClient:763` (*re-read*) | a `Link` header whose `rel=last` target holds characters illegal in a URI | `URI.create` throws `IllegalArgumentException` out of the `Result` contract; the other malformed-answer paths of the method return `FAILED` | minor |
| L3-5 | `ForgejoHostProbe:187` | a bare `200` `{version: "1.2.3"}` on `/api/v1/version` | `Detected` (shape-only); the class Javadoc (`:39`) says "naming Forgejo or Gitea", which the code does not check; a lone false `Detected` is wrong, a second `Detected` degrades to `undetermined` | minor |
| L3-6 | `HostProbe:118` | a remote that names an internal host or a port 1-65535 | `parseHost` accepts any DNS-shaped name or IP literal; three unauthenticated HTTPS `GET`s go out; `derive()` ignores the port when it looks the host up (`github.com:8443` answers `github` without a probe). No body returned, no credential sent; the closed list of outbound calls still has no rows for the probes (owed to the operator) | minor |
| L3-7 (not shown by reading) | `ForgejoClient:854` | a Forgejo release that paginates issue comments | only the oldest page would be read, the close retry misses its marker and posts a second comment; the "unpaged and ascending" assumption is recorded in ADR `005` with no recorded response | minor |

**Layer 3 verdict:** findings — 7 (two majors settled by reading, four minors, one not shown by reading); no blocker.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | a record of four or more components carries `@Builder` | deviates | `ForgejoClient.MergeAnswer` (`:539`, 4 components) and `PullRequestRow` (`:680`, 4 components) carry none (*re-read*); `ContentEntry` (`:966`) and the private `ListPage` (`:1040`) per the leaf |
| CLAUDE.md § Dependency Rules | no `pm-core` production file, no POM, `.properties` and `.schema.json` byte-stable | conforms | the net diff holds none (*re-read*) |
| CLAUDE.md § Code Standards | absence as `Optional`, `@Nullable` for components | conforms | `HostAddress.port`, `Derivation.provider`, `ContentEntry` are `@Nullable`; `HostProbe.parseHost` returns `Optional` |
| CLAUDE.md § Code Standards | EasyMock, `@EnableMockWebServer`, no new hand-written fake, no AAA comments | conforms | `CiProviderDerivationTest` uses `createMock(HostProbe.class)` with `verify()`; the HTTP tests use `@EnableMockWebServer` and `@ModuleDispatcher` |
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters | not_shown_by_reading | spot reading shows about 25-50 characters; the scanner test enforces it |
| pm-dev-java:junit-core | no hard-coded list mirroring a set defined elsewhere | deviates | `GhCommandsTest:267-278`, `ForgejoCiProviderTest:861-912` (L2-6) |
| CLAUDE.md § Code Standards (removed rule) | no generic `Exception` catch | not applicable | the rule left CLAUDE.md on 2026-12-17 (standing rules s5); the new code catches `IllegalArgumentException` and `NumberFormatException` only |

## Minors kept here (no deliverable)

L1-4, L1-5, L2-1 to L2-8, L3-3 to L3-7 stay in this record; the default profile keeps minors and infos here. The minors with an
effect on a consumer ride the placement proposal in the Open Defects entry of this landing: L3-3 (a duplicate close comment),
L3-4 (an exception out of the `Result` contract), L2-3 (the GitHub and GitLab probe discipline untested on the production
factories) and L2-5 (the D7 bound untested on GitHub and GitLab).

## Metrics and Anomalies

- Tokens: `unknown`; duration: not supplied. `landing-check` `complete: false` (`total_tokens`, `plugin_version`), the same gap as
  the earlier runbook landings.
- **The run was interrupted and resumed by the operator** (message 001, the first run, stopped before the build gate with 21 open
  Sonar issues and CodeRabbit queued; message 002, the resumed run on the operator's free-text input "pickup by fixing all sonar
  issue and continue", fixed the findings and merged). Sonar: 21 open at `093061611` -> 7 -> 2 -> 1 -> 0 at `6b7f8917f`, quality
  gate OK, new coverage 92.3%. CodeRabbit: 27 threads, all replied and resolved, one withdrawn by the reviewer. Sourcery refused
  (diff over 150,000 characters; optional). A self-review ran two rounds and ended `budget-exhausted`; remaining items are the
  evidence gaps above.
- Rule deviations the lane reports: a public GitHub comment JSON was read with `webfetch` to recover review bodies; one shell typo;
  one reply body first written to the wrong slot and corrected. No `.plan/orchestrator/` file was edited.

## Routing and Merge Behavior

- Review: CodeRabbit (required) reviewed `093061611`, `759aca9b9` and `1b3f0f2f4`; **re-read** (`runbook_lane review-gate
  --pr-number 1046`): `unresolved_review_threads` 0 and `review_body_findings_total` 0, `merge_allowed: true`, `all_handled`. No difference.
- CI/merge: squash through the merge queue, merge-group run `50181608114` `success`; CI Maven Build jobs green at `6b7f8917f`.
- Sonar: `sonar_open_new_issues=0`, `quality_gate_status=ok`, `open_issue_rules=none`; not re-verified here (a merged pull request's
  analysis cannot be read as an open set, the same account the earlier landings record). Not an anomaly.

## Reconciliation Actions

- [x] row `status` → `shipped`, `pr` 1046, `landing` and `plan_marshall_plan_id` `rb-pv-08-provider-completeness` stamped
- [x] layer-1 verdict persisted on the spec: claim 3 (the `project.ci_provider` enumeration) `contradicted`, `rescoped: no`, correcting the 2026-12-17 re-grounding that marked it `corroborated`
- [x] `epic.md` narrative reconciled: Queue annotations, the Open Defects entry, the Watches, the Decisions entry
- [x] message 001 (interim checkpoint) and message 002 (final) archived; the standing-rules message archived after the file was brought to s5
- [ ] archive the pair — `archive-plan --plan-id PLAN-PV-08`, after both landing messages are consumed

## Follow-Ups

Routing applied under the `default` plan profile: a layer-3 defect is reported to the operator at once and is never fixed inline;
no follow-up becomes a spec without the operator's word.

- The two majors settled by reading (L3-1, L3-2) and the placeable minors are proposed, with the findings of PLAN-PV-06 and
  PLAN-PV-16, as **one final specialised leftover plan** on `pm-provider-github`, `pm-provider-forgejo` and `pm-provider-ci`
  (and one `pm-core` ADR renumber). The proposal and its split are in the Open Defects entry and the closing report. **Not
  staged: it waits for the operator's word.**
- Owed outside (R24), additions: a recorded live Forgejo/Gitea response for the merge `409`/`405`/`422` bodies, the head filter,
  the unpaged comments and the statuses order (ADR `provider-forgejo/005`), and a recorded unauthenticated GitLab `/api/v4/version`
  response; the three closed-list rows for the probe requests (an operator specification item); the `ci_provider` kind registration and
  the derivation call, the host-table wiring, the CLI job execution and the provider registration in `plan-marshall/plan-marshall-mcp`.
