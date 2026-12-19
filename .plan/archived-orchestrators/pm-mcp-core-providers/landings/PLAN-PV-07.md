# Landing Analysis: PLAN-PV-07 — the four granted provider reads

epic: pm-mcp-core-providers
workstream: WS-02
pr: #911 (https://github.com/plan-marshall/pm-mcp-core/pull/911), merged at `6801a58bc940bc9e1c05366be5cb1c958fdae173`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-07-granted-provider-reads-001.md`, after verifying its claims against git, the PR and the merged tree. The message
> is a lead, not a fact.

## Deliverable Fidelity vs Spec

Corroborated: PR #911 reads `merged` through `ci pr view` and `gh` (`2026-12-14T01:47:58Z`), merge commit above, 31 files
(+3119/-74) across `pm-provider-ci`, `pm-provider-github`, `pm-provider-gitlab`, `pm-provider-http`, the watch file, the
specification text and `doc/Traceability.adoc`; no POM in the stat (no dependency or plugin added). `review-gate`: 0
unresolved threads, 0 body findings, `merge_allowed: true` (`all_handled`). The lane is `runbook` (harness `opencode`,
model `deepseek-v4.1-flash/high`); `guard: none`. The self-review ran three rounds and ended `budget-exhausted` with two
items closed by the run's own reading.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the completeness type, the credential narrowing, `ci.org-repos`, `ci.labels` | shipped, with majors (L2-1, L3-1, L3-2) | `CheckRuns.Completeness` was reused and generalised in place (`PAGE_CAP`, `PROVIDER_RESULT_CAP`, `NOT_VISIBLE`); `InstallationTokens.mint` omits `repositories` for an organisation token (`:176-182`, *re-read*), but **no read path asks for that token** (L2-1); a cut list answers `Result.complete` true (L3-1); an organisation list can be COMPLETE with repositories outside the installation (L3-2) |
| D2 `ci.code-search` | shipped; the scope guard is unproven (L3-3 not shown) | the organisation qualifier is appended to the raw query (`GitHubCiProvider:576-582`, *re-read*) and a foreign `org:`/`repo:`/`user:` is refused by regex at whitespace boundaries; GitLab's unavailable group search is `REJECTED` for a `400` with a reason and for `405`/`406`/`409`/`422`, not for every `4xx` (L3-9) |
| D3 `ci.repo-file` and the watch remainder | shipped, with a gap (L3-4 not shown, L3-7, L3-8) | GitLab classifies from the parent tree mode (sound); GitHub reacts to the response `type` only; `PM-WATCH-CLI-31` is rewritten to its grant half and Traceability records `PM-EXEC-5` and `PM-SEC-2` |

Surface deltas the message admits (R19): `HttpClient.getWithHeaders`/`exchange` in `pm-provider-http` (in neither the spec's
surface nor its *Not surface*), `CiOperationValuesTest`, and the new types `CodeSearch`, `OrganisationRepositories`,
`RepositoryLabels`. The grant half (`grant_missing`) belongs to PLAN-CL-69 and is not tested here, as the spec requires.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, resolved by `effort
  resolve-target`) — reason: every full-ship landing gets its own leaf; it ran beside the PLAN-PV-12 leaf with its own
  context. It wrote nothing and ran no build or test.
- **Verdict:** layer 1: sound on the settled premises (PLAN-PV-04's type reused, the grant half left to PLAN-CL-69, no POM
  edit), with 4 minor gaps; layer 2: 1 major, 7 minors; layer 3: 2 majors checked, 2 majors **not shown**, 10 minors, 5
  info. **No blocker; three majors checked and two not shown.** Reported to the operator, not staged (plan profile
  `default`).
- **Re-read by the orchestrator at the cited lines of `6801a58b`:** `InstallationTokens:176-182` (`repositories` put only
  when non-null) and `git grep` over `src/main` for `organisationToken`, `organisationTokenSource`, `GRANTED_READ`,
  `LABELS_READ` (the definitions and `GitHubOperation` only, no caller); `GitHubCiProvider:556-566` and `:576-596`
  (`orgRepos` and `codeSearch` answer `Result.ok(value)`, whose default is `complete: true`, `Result:85`, against
  `ok(value, complete)` at `:95`); `GitHubClient:1198-1240` (the organisation completeness comparison);
  `RepositoryFile:118-136` (the base64 decode into `new String(bytes, UTF_8)`, the non-base64 answer as
  `PROVIDER_RESULT_CAP` inside `Result.ok`); `HttpClient:64-67` (`DEFAULT_RATE_LIMIT_WAIT`, 60 s). Not re-read, kept as
  leads of the leaf: the `getWithHeaders` overload, the later-page failure mapping at `GitHubClient:1158` and
  `GitLabClient:994-996`/`:1036-1040`, the first-page 403 as `NOT_VISIBLE` (`:1155`), the first-fragment-only excerpt
  (`:1336`), the GitLab tree classification (`GitLabClient:1091-1140`), the encoding of user-supplied parts, the test
  budget counts, the ADR 023 sections, and every build, coverage and Sonar result.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | minor | The spec's "settled" permission set (`metadata: read` plus `contents: read`) is not enough for `ci.labels` of a private repository; the landing had to add `LABELS_READ` (`issues: read`; `GitHubOperation:71-78`), and the specification's Cross-Repository Reads text still names only metadata and contents. |
| L1-2 | minor | The spec and `01-provider-credentials.adoc:94` ask for `resetAt` "absent where the forge names none"; `HttpClient` fills a default 60 s wait (`:66`, *re-read*), pre-existing and not caught by the verify-first; PLAN-PV-07 tests only the named-reset case. |
| L1-3 | minor | D2 asks that "a search outside the granted organisation is refused before a request is sent" without saying how a provider can tell; it can only mean query-text qualifiers, and the test is vacuous on GitLab, which scopes by URL path. |
| L1-4 | minor | "Each fails at `5e1cef34`" is satisfied by a compile error for the new types and methods, so it proves no behavioural red; the two failing runs are compile errors by the message's own account. |
| L1-5 | info | The settled premises hold: `CheckRuns.Completeness` exists at the base and was generalised in place; `PullRequest.PathCompleteness` is untouched; a provider takes a checked `GrantedTarget` and depends on no store. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | **major** | **The organisation token is plumbing only.** The message says a granted organisation read "gets its token through `InstallationTokens.organisationToken`"; `git grep` finds no caller of `organisationToken`, `organisationTokenSource`, `GRANTED_READ` or `LABELS_READ` in `src/main` (*re-read*), so no read path selects, mints or enforces the narrowed token; the two `InstallationTokensTest` cases assert only the mint bodies. The guarantee "a foreign read carries no wider credential than its target" is therefore not exercised by any read. |
| L2-2 | minor | D3 asks for "the ref resolved"; `RepositoryFile.ref` is the ref as the read named it (a branch name stays a branch name) and no commit sha is returned, only the blob id (`RepositoryFile:36`). |
| L2-3 | minor | "The result type marks excerpts and file content as external text" is met in Javadoc only: `excerpt`, `content` and label names are plain `String`s with no wrapper or flag a consumer cannot skip. |
| L2-4 | minor | The spec asks for one ADR per decision; ADR `provider-ci/023` bundles the completeness type, the organisation token, the coverage probe, the repo-file refusals and the labels permission; search incompleteness appears only in its Context, and its coverage sections contradict each other ("never answers COMPLETE on a population it could not compare" against "a private repository outside the installation is reported by no field"). |
| L2-5 | minor | The message says the hypotheses were "confirmed by recorded responses"; the responses are author-written literals (`Routing.json`), not recorded forge answers; GitLab's non-base64 "oversized" encoding and GitHub's search `Accept` behaviour are assumptions (some listed in the ADR). |
| L2-6 | minor | Missing negative controls: the GitHub labels page cap, a later-page failure of any paged read, an organisation whose public count equals the list while private repositories are outside the installation, an empty complete list, and `Result.complete` on a cut read — the defect shapes PLAN-PV-04 had. |
| L2-7 | minor | Undeclared surface: `HttpClient.getWithHeaders`/`exchange` in `pm-provider-http` and `CiOperationValuesTest` (admitted in the message). |
| L2-8 | info | Every D1 to D3 case has a committed test that can fail on the behaviour it names (page cap, not visible, rate limit with `resetAt` and one request, labels, other origin, the search flag, directory, link, submodule, ref 404, oversized, traversal; the guards `CiOperationListTest` and `CiOperationConformanceTest`). |
| L2-9 | info | `PM-WATCH-CLI-31` carries its disposition and Traceability its rows; the guard text still advertises "an installation that covers only part of it", which the code can detect only through the public count. |
| L2-10 | not shown | The base-sha runs (`5e1cef34`; two compile errors), the 17 095 tests, coverage and Sonar are run results, not re-shown. |

### Layer 3 — Correct

| # | Severity | Finding |
|---|----------|---------|
| L3-1 | **major** | **`Result.complete` is true on cut reads, repeating PLAN-PV-04's L3-7 in the paged reads.** `Result.ok(value)` sets `complete: true` (`Result:85`, *re-read*) and is used beside `PAGE_CAP`, `NOT_VISIBLE` and `PROVIDER_RESULT_CAP` in `orgRepos` (`GitHubCiProvider:562`, `GitLabCiProvider:518`), in `codeSearch` (`GitHubCiProvider:593`, `GitLabCiProvider:552`) and in `RepositoryFile.read` for `PROVIDER_RESULT_CAP` (`:125`, *re-read*); the message says only "reads that are not paged" keep this, but org-repos and code-search are paged. `RepositoryLabels.read` does it right with `ok(value, pages.complete())`, so the reads are inconsistent. A consumer reading `Result.complete`, documented as "every page was read", gets true on a cut list. |
| L3-2 | **major** | **A GitHub organisation read can be COMPLETE while repositories are outside the installation, an empty COMPLETE list included.** COMPLETE is `listed >= public_repos + total_private_repos` (`GitHubClient:1202-1238`, *re-read*); `total_private_repos` is the owner's field and absent for an installation token (the code says so), so private repositories outside a selected-repositories installation never lower the comparison. An organisation with only private repositories outside the installation reports `public_repos` 0, so `0 >= 0` answers COMPLETE with `[]` — the hazard `PM-WATCH-CLI-31` names; ADR 023's "fails in the safe direction" is false here. The test `orgReposOutsideTheInstallation` (public count 3, list 1) exercises a case a real installation token will not produce. |
| L3-3 | major, **not shown** | **Search scope.** The provider appends ` org:X` to the raw query (`GitHubCiProvider:580`, *re-read*) and refuses foreign qualifiers by a whitespace-or-start-bounded regex (`:112`, `:640-646`); `(org:other` is not matched, and an unclosed quote or `a OR b` may swallow or half-bind the appended qualifier. Whether GitHub's parser then searches outside the granted organisation cannot be read from the repository. Encoding is sound (the whole query goes through `URLEncoder`), so this is a scoping gap, not URL injection. |
| L3-4 | major, **not shown** | **Symlink refusal on GitHub rests on the response `type`** (`GitHubClient:1391`); GitLab classifies from the parent tree mode. The message concedes a link can come back typed `file` and the ADR says GitHub types links as `symlink`; whether the real contents API follows a link to an in-repository file cannot be read here. The refusal is forge-dependent for a closed-refusal requirement. |
| L3-5 | minor | A later-page failure returns the raw outcome: after page 1 succeeds, a 403 or 404 on page 2 becomes `PERMISSION_DENIED`/`NOT_FOUND` and the partial list is dropped (`GitHubClient:1158`, `GitLabClient:994-996`, `:1036-1040`, `RepositoryLabels`) — PLAN-PV-04's L3-6 shape; page 1 with the same status becomes `NOT_VISIBLE` (`:1155`), so the two are inconsistent. Fail-closed, not a false COMPLETE. |
| L3-6 | minor | A first-page 403 or 404 on the organisation or group list is mapped to `NOT_VISIBLE` with an empty OK (`GitHubClient:1155`, `GitLabClient:991`), so a real permission refusal (missing `metadata: read`, SAML) reads as a visibility answer; the spec licenses `not_visible` for a missing installation only. |
| L3-7 | minor | A COMPLETE read can be a corrupted one: base64 bytes are decoded with `new String(bytes, UTF_8)` (`RepositoryFile:134`, *re-read*), so invalid UTF-8 (a binary file) is replaced silently while the read reports COMPLETE and an `objectId` of the original bytes; the spec asked for "the bytes or text" and no binary or size flag is returned. |
| L3-8 | minor | Only the first `text_matches` fragment is kept as the excerpt (`GitHubClient:1336`, `findFirst().orElse("")`); further fragments are dropped without a marker that the excerpt is partial. |
| L3-9 | minor | "The unavailable group search is `REJECTED`" holds only for a `400` with a body reason and for `405`/`406`/`409`/`422` (`GitLabClient:1033`); a `404` gives `NOT_FOUND`, a `403` `PERMISSION_DENIED`, a reasonless `4xx` `FAILED`, although the Javadoc says any `4xx`. |
| L3-10 | minor | Generalising the enum leaves illegal combinations constructible: `CheckRuns` accepts `PAGE_CAP`/`NOT_VISIBLE` with no cause; `OrganisationRepositories`, `CodeSearch`, `RepositoryLabels` and `RepositoryFile` accept `INCOMPLETE`, which the Javadoc says a granted read never answers. The inherited `CheckRuns.green()` (an empty complete read is green) is untouched. |
| L3-11 | minor | The `org|repo|user` qualifier regex and its refusal are copied into `GitLabCiProvider` although GitLab's search has no such qualifiers (the group is the URL path), so it is dead there and can only refuse legitimate text; `organisationRefusal`, `oneRepository` and the 403/404 `NOT_VISIBLE` mapping are duplicated between the providers. |
| L3-12 | minor | Test class budget: `GitHubCiProviderTest` is 2420 lines (1970 before) and `GitLabCiProviderTest` 2147 (1688 before); PLAN-PV-07 appended about 450 lines to each already over-budget class instead of splitting a behaviour cluster. `ReadCompletenessTest:51` asserts the literal enum name list (a mirrored cardinality assertion). |
| L3-13 | info | Encoding of user-supplied parts is sound (per-segment encoding on GitHub, the whole path on GitLab, `ref`, names and the query encoded as values; `RepositoryRef` allows letters, digits, `.`, `-`, `_`; `..`, `.`, empty segments and leading or trailing `/` or backslash are refused before any request). |
| L3-14 | info | GitLab repo-file classification is sound: the entry is looked up in the paged parent tree (`040000` directory, `160000` submodule, `120000` symlink), a cut listing answers `FAILED`, and the tree blob id is compared with the file read's `blob_id`, so a moved ref is refused; the cost is one extra tree read per file. |
| L3-15 | info | Foreign values are not trusted for structure (owner and name are rebuilt through `RepositoryRef`, identifiers URL-encoded, a foreign origin refused before sending); text is returned raw and unmarked (L2-3). PLAN-PV-04's GitLab head-owner fail-open is **not** repeated (`GitLabCiProvider:603`). |
| L3-16 | info | Token narrowing as specified: `GRANTED_READ` is `{metadata: read, contents: read}` and `LABELS_READ` is `{issues: read, metadata: read}`, both read-only; an organisation grant omits `repositories`, a single-repository grant keeps `repositories: [one]`; the cache key separates them (`GitHubOperation:71`, `InstallationTokens:179-181`). Nothing binds a read to the matching token (L2-1). |

### Conformance

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md Dependencies | No new dependency or plugin; no POM edit | conforms (no POM in the 31 files) |
| CLAUDE.md Code Standards | A record of 4+ components carries `@Builder` | conforms (`RepositoryFile` and `SearchHit` carry it; the others have 2 or 3) |
| CLAUDE.md Code Standards | Absence is `Optional`, never a `@Nullable` return | conforms (`@Nullable` on parameters and one record component only) |
| CLAUDE.md Code Standards | No generic exception catch or throw; `package-info` with `@NullMarked`; no new package | conforms |
| CLAUDE.md Code Standards | `LogRecord` holders | conforms (no logging added) |
| CLAUDE.md Code Standards | JUnit 5 only, `@EnableMockWebServer`/`@ModuleDispatcher`, no new fake; no AAA comments | conforms |
| CLAUDE.md Code Standards | Every assertion carries a 20 to 60 character message | not shown by reading (the messages read in the diff are in range; the scanner was not run) |
| CLAUDE.md Code Standards | Generator data; a literal stays only as contract, said so | conforms (`Generators.letterStrings` for labels and excerpts; wire literals carry a contract comment) |
| pm-dev-java:junit-core | 400-line test class budget; no enum-cardinality mirror | deviates (L3-12) |
| plan-marshall:ref-code-quality | One rule in one place | deviates (the qualifier rule, `organisationRefusal`, `oneRepository` and the 403/404 mapping in both providers, L3-11) |
| plan-marshall:ref-code-quality | A function that reports a complete result after dropping part of its work | deviates (L3-1, L3-2, L3-7) |

## Metrics and Anomalies

`total_tokens` and `plugin_version` are `unknown` in the message: `landing-check` reports `complete: false` with those two
keys missing. Sonar: 0 open new issues, quality gate OK at the merge head per the message (six, two and one findings fixed
on earlier heads); not re-verified. `verify -Ppre-commit` and `verify -Pcoverage` are reported green (17 095 tests, new
coverage 84.8 %); not re-run. CodeRabbit: round 1 raised six threads, three fixed in `6fb99085`, the private-count premise
and the GitLab partial group answered with a stated reason, the GitHub symlink typed as a file answered with a stated
reason.

## Routing and Merge Behavior

Merged through the merge queue as a squash. PLAN-PV-07 ran beside PLAN-PV-12 with no shared source file. Owed outside this
epic: the grant check and the operator CLI (PLAN-CL-69 and `plan-marshall-mcp`), the Forgejo mappings of the four reads
(PLAN-PV-08, until then the closed `unsupported`).

## Reconciliation Actions

- Queue row `PLAN-PV-07` transitioned to `shipped`, stamped `pr=911`, `landing=landings/PLAN-PV-07.md`,
  `plan_marshall_plan_id=rb-pv-07-granted-provider-reads`; the inbox message archived.
- PLAN-PV-08 loses one of its three blocks (PLAN-PV-07); it still waits for PLAN-PV-05 and PLAN-PV-06.
- Reported to the operator, not staged (plan profile `default`): the majors L2-1, L3-1, L3-2 and the not-shown L3-3 and
  L3-4. The minors stay in this record. L3-1 and L3-5 are the second occurrence of PLAN-PV-04's L3-7 and L3-6, and L3-10
  inherits `CheckRuns.green()`: one fix plan would close all three landings' completeness defects together.
