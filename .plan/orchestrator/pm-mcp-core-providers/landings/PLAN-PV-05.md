# Landing Analysis: PLAN-PV-05 — Codeberg and Forgejo as a provider

epic: pm-mcp-core-providers
workstream: WS-02
pr: #918 (https://github.com/plan-marshall/pm-mcp-core/pull/918), merged at `5ea6163d6a3051dabfe2ba611c116b4170fe07c5`

> Landing record for one shipped plan. Written by `analyze` (inbox scan) from the message
> `rb-pv-05-forgejo-provider-001.md`, after verifying its claims against git, the PR and the merged tree. The message
> is a lead, not a fact. PLAN-PV-05 creates the module `pm-provider-forgejo`.

## Deliverable Fidelity vs Spec

Corroborated: PR #918 reads `merged` through `ci pr view` (merge commit above, squash), 31 files (+4208/-55). The tree holds
the new module `pm-providers/pm-provider-forgejo` (4 production classes, 4 test classes, 2 ADRs, the guide, the README, the
POM), `ProviderListsParityTest` in `pm-runtime`, one line of `ProviderNeutralityArchTest`, `CLAUDE.md`, `pm-providers/pom.xml`,
the root `pom.xml`, the specification row `store-schemas/09`, three watch files, `doc/Traceability.adoc` and the package
file `doc/plans/forgejo-provider.adoc` (deleted). `review-gate`: 0 unresolved threads, 0 body findings, `merge_allowed:
true` (`all_handled`), the same as the message states. The lane is `runbook` (harness `opencode`, model
`deepseek-v4.1-flash/high`); `guard: none`. The self-review ran three rounds and ended `clear`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 the module and the issue source | shipped | `ForgejoClient` issue read, comment that reads the issue first, pull-request number refused through the `pull_request` member; `ForgejoCiProvider` refuses another origin or forge before a request. The POM carries the three allowed product dependencies and no version literal; the `CLAUDE.md` lists agree with it (leaf, re-read in part). The private-repository test is the public one plus an `Authorization` assertion (L2-2) |
| D2 `prView`, `ci.pr-observe`, author, operator login, closed `unsupported` | shipped, with two spec premises refuted (L1-1, L1-2) | `behindOf` (`ForgejoCiProvider:277`, *re-read*) is `true`/`false`/`null`; `NOT_QUEUED` and a `null` queue requirement; every other `CiProvider` operation answers `UnsupportedOperation` and the test derives the set from the interface. Auto-merge has no member to carry `unobservable` (L1-1), and the auto-merge test cannot fail on its claim (L2-3) |
| D3 the unauthenticated host probe | shipped; **its two safety properties are not tested on the production factory** (L2-1, major) | HTTPS only, port range, cross-origin redirect refused, a `401` on a signature (`ForgejoHostProbe:185-245`, *re-read*). The tests build their own clients (`ForgejoHostProbeTest:70-90`, *re-read*) |
| D4 closed lists by evidence, package retired | shipped, with a residue (L2-5) | `ProviderListsParityTest` derives the expected sets from `Provider.values()` and carries a negative control; `PROVIDER_NAMES` gains `forgejo`; the three watch items carry a `Remaining:` line; the package file is deleted. `owed-outside.adoc` still names `forgejo-provider` in three cells (*re-read*) |
| no claim outruns the evidence | met by form | the guide's `== Assumptions` lists what no response shows; no recorded Forgejo response exists beyond Codeberg's version answer (L1-3) |
| build and Sonar | reported met | 17 447 tests, coverage, 0 open Sonar issues and the gate OK are the message's; not re-run |

Process notes recorded in the message, none a defect of the code: CodeRabbit reviewed three heads (15 inline threads and 2
body findings, each fixed or answered with a reason); Sourcery refused on size; two launch-fault `pm-runtime` surefire forks
were retried green. The message states two own rule breaks (`perl -pi` edits and shell reads of files against the tool rule,
one redirect to `/tmp`), the standing rules moving from s2 to s3 during the run (the plan followed s2; R22 point 3 binds the
orchestrator, not the lane), and a mailbox that was never delivered at all three reads.

## Three-Layer Analysis

- **Dispatch:** one read-only leaf (`execution-context-level-3`, `orchestrator.analyze` surface, resolved by `effort
  resolve-target`) — reason: every full-ship landing gets its own leaf. It wrote nothing and ran no build or test. The spec
  was handed over as data from a scratch file outside the ledger.
- **Verdict:** layer 1: the premises match `main`, three Done-when wordings cannot be met as written (2 minors, 3 info);
  layer 2: all four deliverables trace to code and a test, **one major** (D3's tests) and four minors; layer 3: **no
  blocker, no major**, six minors. **One major.** Placed under the leftover rule (see Reconciliation Actions).
- **Re-read by the orchestrator at the cited lines of `5ea6163d6`:** `ForgejoHostProbe:95-150` (constructors, `probe`),
  `:185-245` (`refusalSignature`, `httpsUrl`, `unauthenticated`); `ForgejoHostProbeTest:70-90`, `:335-352`;
  `ForgejoClient:355-425` (`pullRequestFiles`, `endsRead`, `FilesPage`); `ForgejoCiProvider:270-282` (`behindOf`),
  `:325-336` (`completeness`); `ForgejoCiProviderTest:440-470`; `doc/plans/owed-outside.adoc:821-1022`; the merge diff
  stat and the two undeclared files. Not re-read, kept as leads of the leaf: `HttpClient` of `pm-provider-http`
  (`:96`, `:173`, `:188`, `:192`: the redirect and token behaviour), the `PAGE_SIZE` value and its Javadoc, ADR 001 lines
  `:20-24`, `:40-42`, the sets of `ProviderListsParityTest`, the `CLAUDE.md` list edits against the POM, the three watch
  files, and every build, coverage and Sonar result.

### Layer 1 — Specified

| # | Severity | Finding |
|---|----------|---------|
| L1-1 | minor | D2 asks auto-merge to be "reported as `unobservable`", but the observation has no member that can carry it; ADR 001 settles it as prose, so the Done-when is met in the ADR alone. |
| L1-2 | minor | The spec expects `mergeable` to be `null` while pending; ADR 001 says Forgejo sends `mergeable: false` with no `merge_base`. The code's guard (`ForgejoCiProvider:277`, *re-read*) fires on an absent member, so pending detection rests on a missing `merge_base`. The spec premise and the ADR disagree. |
| L1-3 | info | D1 and D2 ask for tests "against recorded Forgejo responses"; none exist beyond Codeberg's version answer (ADR 002). The guide says the shapes are those the tests construct. The message reports the evidence clause as met by form. |
| L1-4 | info | "Each fails at `5e1cef34`" is vacuous for a new module: the recorded failure is the reactor error "Could not find the selected project". |
| L1-5 | info | D3 does not say what an `http` or `ssh` remote of `codeberg.org` answers; the probe tests the scheme first, so such a remote is `UNDETERMINED` (`ForgejoHostProbe:221-234`, *re-read*). The caller contract is PLAN-PV-08's. |

### Layer 2 — Implemented

| # | Severity | Finding |
|---|----------|---------|
| L2-1 | **major** | **D3's no-credential and no-redirect properties are shown only on clients the tests build themselves.** `ForgejoHostProbeTest:70-90` (*re-read*) injects a factory that builds `new HttpClient(..., TokenSource.NONE, Map.of())` and ignores the `origin` argument; `sendsNoCredential` (`:341-352`, *re-read*) and the `AbsenceContractsTest` cases read that test-built client. No test calls `new ForgejoHostProbe()` or the production `unauthenticated(origin)` (`:240-242`, *re-read*), so replacing `TokenSource.NONE` there with a token, or building the origin wrongly (`:141-142`), leaves every probe test green. The production wiring is correct by reading. |
| L2-2 | minor | The private-repository test is the public one plus an `Authorization` assertion; the mock does not require the credential (`ForgejoClientTest:182`). |
| L2-3 | minor | `reportsAutoMergeAsUnobservable` (`ForgejoCiProviderTest:447-465`, *re-read*) asserts only the two values the code hard-codes (`NOT_QUEUED`, `null`); the `String.replace` that injects `auto_merge` silently no-ops if the fixture text changes. Nothing tests "unobservable". |
| L2-4 | minor | The `unsupported` test derives the set from `CiProvider.class.getMethods()` as the spec asks, but `implemented` is a hand-listed set and its argument builder throws for a parameter type it does not know, so a later operation with a new type needs a test edit; it asserts the outcome, not the operation name. |
| L2-5 | minor | "No reference to the retired package dangles" is not borne out: `forgejo-provider` is still named in `doc/plans/owed-outside.adoc` at `:824`, `:929` and `:1022` (*re-read*), and the three "staged `PLAN-PV-05`" cells beside them are stale. The message names the register as the orchestrator's residue. |
| L2-6 | info | Undeclared files confirmed: `doc/plans/ci-contract-finalize-operations.adoc` (+3/-3) and `UnreadRuntimeSchemaFilesTest.java` (+1/-3, `credential-file.schema.json` moved to the tested set); both disclosed in the PR body. No other undeclared file. |
| L2-7 | info | `ProviderListsParityTest` does not check the `credential_key` of `local-config.integrations.forgejo`, and its token-kind check is "some kind starts with `<provider>_`". The three watch items were rewritten to a remainder, none deleted; none concerns Forgejo. |
| L2-8 | not shown | The base-sha run, the 17 447 tests, coverage, `BuildGuardsIT` and Sonar are run results, not re-shown. |

### Layer 3 — Correct

| # | Severity | Finding |
|---|----------|---------|
| L3-1 | minor | The `401` signature is `swaggerUrl \|\| tokenRequired` (`ForgejoHostProbe:203-204`, *re-read*), so a body `{"message":"token is required"}` alone is `DETECTED` on any host. The class Javadoc says "and", ADR 002 says "or"; no test has one field alone. |
| L3-2 | minor | Every `4xx` other than `401` (403, 408, 425) is `NOT_THIS_PROVIDER` (`reportsA403`); a Forgejo behind a WAF answering 403 is decided as "not a forge". The spec reserves `UNDETERMINED` for what "cannot be decided". `429` and a `403` with `Retry-After` are rate-limited and so `UNDETERMINED`. |
| L3-3 | minor | **Completeness can fail open.** `endsRead` (`ForgejoClient:~389-404`, *re-read*) ends the read at the first page that is not full against `PAGE_SIZE`, and `completeness` (`ForgejoCiProvider:325-336`, *re-read*) answers `COMPLETE` when neither `X-Total-Count` nor `changed_files` is present. The method Javadoc says Forgejo serves at most 50 per page; with a limit of 100 a first page of 50 reads as short. The `PAGE_SIZE` value is the leaf's (*not re-read*); the Javadoc and the guide describe a short-page rule the header-driven code does not follow. |
| L3-4 | minor | The provider's `origin` is not bound to the `HttpClient` endpoint: a wiring pairing origin A with a client on origin B validates repositories against A and sends the token to B. The shape is the same as `GitLabCiProvider`'s; the guide's "pinned to the provider's origin" claims more than the code checks, and the spec's instruction to report the gap is met only here. The message already names it (accepted minor, binding owed to the assembly). |
| L3-5 | minor | `ForgejoClient.FilesPage` (`:416`, *re-read*) is a private record of four components without `@Builder`, against the repository rule. |
| L3-6 | info | `behindOf` is `!mergeBase.equals(baseSha)` only when `mergeable`, `merge_base` and `base.sha` are present (*re-read*); with `mergeable: false` and a stale non-blank `merge_base` the pending state reads as settled. Not shown by reading: Forgejo's real wire behaviour, since no recorded response exists. |
| L3-7 | info | The probe's client is closed in `finally` (`:143-148`, *re-read*); a cross-origin redirect is refused because the endpoint carries no redirect hosts (leaf, `HttpClient` *not re-read*); what `cui-http` counts as the same origin (a different port) is not shown. |
| L3-8 | info | `HostProbeResult` has a static `detected(String)` and an instance `detected()` of the same name: legal, easy to misread. |

### Conformance

| Rule source | Rule | Verdict |
|-------------|------|---------|
| CLAUDE.md Code Standards | `Optional` is a return type only; `@NullMarked` in the package | conforms |
| CLAUDE.md Code Standards | No generic `Exception`; no `System.out`; `CuiLogger` only | conforms (the module logs nothing; no holder needed) |
| CLAUDE.md Code Standards | A record of four or more components carries `@Builder` | deviates, minor (`ForgejoClient.FilesPage`, L3-5) |
| CLAUDE.md Dependencies | Provider depends on `pm-core`, `pm-provider-http`, `pm-provider-ci` only; no version literal | conforms |
| CLAUDE.md Code Standards | JUnit 5 only; no Mockito; no new hand-written fake; no AAA comments | conforms |
| CLAUDE.md Code Standards | HTTP tests use `@EnableMockWebServer` with a `@ModuleDispatcher`; no hand-written `Dispatcher` | conforms |
| CLAUDE.md Code Standards | Generator data, a contract literal said so | conforms |
| CLAUDE.md Code Standards | Assertion messages of 20 to 60 characters | not shown by reading (sampled in range; the scan test was not run) |
| CLAUDE.md Module Documentation | Docs say what the code does | deviates, minor (the Javadoc at `ForgejoClient:39-41`, `:51` and the guide's last assumption describe a paging rule the code does not follow, L3-3) |
| pm-dev-java:junit-core | A test can fail on the behaviour it names | deviates (L2-1 major; L2-3 minor) |
| CLAUDE.md Build | Coverage 80 %, `BuildGuardsIT`, `failOnWarning`, pre-commit gate | not shown by reading |

## Metrics and Anomalies

`total_tokens` and `plugin_version` are `unknown` in the message: `landing-check` reports `complete: false` with those two keys
missing, as for every landing of this epic so far; the incompleteness is logged in this reconciliation's
decision line and is not a new defect. Sonar: 0 open new issues, quality gate OK per the message (`S1068`, `S1192`, `S5998` and `S6353`
were fixed on the way); not re-verified. `review-gate` re-read at 0/0/0. The message's `harness`, `model` and
`executor_version` match the lane's earlier landings. The message states `guard: none on this harness (unenforced)`, so "all
kept" is not claimed.

## Routing and Merge Behavior

Merged through the merge queue as a squash. PLAN-PV-05 ran alone in WS-02 beside no plan that touched `pm-provider-forgejo`;
the root `pom.xml`, `CLAUDE.md` and `pm-providers/pom.xml` it shares with PLAN-PV-10 had landed before it. No collision.
`origin/main` moved during the run and was merged in. Owed outside this epic (from the plan and the message):
`plan-marshall-documentation` (the line of `module-structure.adoc` that still says Forgejo implements the findings contract),
`pm-mcp-clients` (the Codeberg issue source), `plan-marshall-mcp` (registering `ForgejoCiProvider`, calling the host probe from
the `ci_provider` derivation, and binding the provider's endpoint to its origin).

## Reconciliation Actions

- Queue row `PLAN-PV-05` transitioned to `shipped`, stamped `pr=918`, `landing=landings/PLAN-PV-05.md`,
  `plan_marshall_plan_id=rb-pv-05-forgejo-provider`; the inbox message archived. The row was `running`, operator-confirmed.
- **Unblocks:** PLAN-PV-08 loses its PLAN-PV-05 block (it still waits on PLAN-PV-06, which waits on PLAN-CL-51 D1, and on
  PLAN-PV-14). One launch slot is free for PLAN-PV-13 or PLAN-PV-14.
- **Placed under the leftover rule (R22 point 3, s3):** the one major (L2-1) and the `401` signature inconsistency beside it
  (L3-1, same class and same test file) became **deliverable 6 of the staged PLAN-PV-08** (`corpus append-deliverable`;
  PLAN-PV-08 already declares every Forgejo source and test file and its D4 adapts this probe). No new plan, none asked
  of the operator.
- Kept in this record (plan profile `default`; minors are not fixed or staged): L1-1 to L1-5, L2-2 to L2-7, L3-2 to L3-8.
  Of these, L3-3 (completeness fail open) is the one with an effect on data; PLAN-PV-08 D1 and D3 map Forgejo's checks and
  granted reads onto the completeness rule and are the natural place to read it again.
- `doc/plans/owed-outside.adoc` (L2-5) is shared bookkeeping outside this epic's tree; the orchestrator does not edit it.
