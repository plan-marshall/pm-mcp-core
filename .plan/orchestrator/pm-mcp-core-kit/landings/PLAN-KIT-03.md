# Landing Analysis: PLAN-KIT-03 — The kit's fetches on the closed outbound list

epic: pm-mcp-core-kit
workstream: WS-02
pr: #1119 (https://github.com/plan-marshall/pm-mcp-core/pull/1119), merge commit `8ca532125a5201e2ac84d15cfeb26609d1890b9e`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-20 after verifying the
> lane's claims against ground truth (the merge commit, the PR state through the CI abstraction, the
> review gate, the lane's progress file). Source: inbox message `rb-kit-03-kit-fetches-001` (runbook lane,
> harness `opencode`, model `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2304`).

## Deliverable Fidelity vs Spec

PR #1119 reads `merged` through `ci pr view`, merge commit `8ca532125` (squash on `main`). The commit touches 30
files, +3700 / -7, and no `pom.xml`. The review gate re-read (`runbook_lane review-gate --pr-number 1119
--required-reviewer coderabbit`) gives 0 unresolved threads, 0 review-body findings, `merge_allowed: true` — equal to
the landing.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 archive download: bounded, SHA-256 checked, nothing partial left | shipped-as-specified | `ArchiveFetcher` (`:233-297` fetch, temp file in the intake directory, digest hashed while reading, move into place after the check), `ArchiveFetchRefusal` (five typed refusals), `ArchiveFetcherTest` (one test per refusal listing the directory), `KitCallersArchTest` with its matched control |
| D2 lookup of a newer release on `kit check` | shipped-with-gaps | `ReleaseLookup.lookup:196-243` is read-only, one request, failures are `unreachable` / `malformed_response`, never "none". The comparison is string inequality (L3-1) and the release document format is invented by the plan (L2-3) |
| D3 origin credential, allow-list | shipped-as-specified, with caveats | `SourceCredential`, `OutboundCallsArchTest.java:173-183` (two entries by fully qualified name, each with its sentence), ADR `runtime-guard/001`, `runtime-guard.adoc`. The credential rule is sound as read; one exception message can carry a userinfo password (L3-2) |
| D4 integration guard with a recording fixture server | shipped-with-gaps | `KitFetchIT` has six `@Test` methods, as reported; `noKitActMakesNoRequest` proves no request only by its request counts, which cannot fail (L2-2) |
| D5 absolute-address flag, level 2 | shipped-as-specified | `AbsoluteAddressScan` (text scan, spans with offset, length, text, reason), `IntakeVerdict` (verdict table as specified, unknown verdict fails closed), tests for prose, inline code, `text` fence and supporting file with twins; no caller outside `IntakeVerdict`, stated |
| Added, not a deliverable | added-unplanned (explained) | `pm-core` `WorkerParameters.java` (Javadoc of the acknowledgement deadlines) and `NeedsOperator.java` (comment indentation, a pre-commit rewrite). The lane names both as pre-existing drift it fixed so CI could pass; the diff bears that out. Also the spec edit in `03-audit-and-outbound-https.adoc` naming the two classes (D3) |

Touched outside the declared Expected Surface: `pm-core/.../WorkerParameters.java`, `NeedsOperator.java`, the
`03-audit-and-outbound-https.adoc` edit, `pm-runtime/README.adoc`, `StartCallerFixture`, `IntakeCallerFixture`
(test fixtures), and the integration test sits in `src/test/java`, not the declared `src/it/java` (the spec left the layout to the
verify-first; every existing `*IT` is under `src/test/java`). The staged specs KIT-04 and KIT-05 declare none of
these files, so no declaration needs correcting. `inbox landing-check` reported `surface_delta: unmeasured`; the
figure is measured from `git show --stat` at the merge commit.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, the `orchestrator.analyze`
surface), by reading only: no build, no test run, no write. The orchestrator re-read the points marked "re-read" at
their `file:line` at `8ca532125` (or its parent for layer 1) before recording them.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for, and the landing is a single full ship.
- **Verdict:** layer 1 findings (4 minor, 5 info); layer 2 findings (3 minor, 5 info) and 1 not shown by reading; layer 3 findings (6 minor, 2 info) and 2 not shown by reading. No blocker, no major. The leaf's header said 27 findings; its rows count 28.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-0 | claim 0 OBSERVED: allow-list names `EndpointClient`, `HuggingFaceSourceRepository`, `LfsBatchClient` | checked | refutes (info) | re-read: at the merge parent the list is `EndpointClient` and `SpeechProviderClient` only; the two Hugging Face classes are gone. True at `186abed6b`. The Done-when (one entry per kit class, nothing else new) still holds. Persisted `contradicted`, `rescoped: yes` |
| L1-1 | claim 1 OBSERVED: no kit class in `pm-*/src/main` | checked | confirms (info) | re-read: no intake, fetch or credential code at the parent; `KitDeclaration` (pm-core domain) exists, so "three unrelated hits" is stale and the substance holds. Persisted `corroborated` |
| L1-2 | claim 2 OBSERVED: the spec sentences and the Guard text at `kits.adoc:55-72` | checked | confirms (info) | re-read: `kit-fetches` and `closed-outbound-list` anchors exist; the Guard text of `PM-WATCH-TOOL-30` starts at `kits.adoc:78` at the parent (`:37-59` are `PM-WATCH-TOOL-28` / `-31`), so the line anchor drifted. Persisted `corroborated` |
| L1-3 | claim 3 HYPOTHESIS: a credential entry is readable by host name through `runtime.credentials` | checked | refutes (minor) | re-read: `SecretStore.get(CredentialAccount)` is keyed by account, no origin lookup; the plan added `SourceCredential.Entry(origin, account)` and refuted it itself. Persisted `contradicted`, `rescoped: yes` |
| L1-4 | claim 4 HYPOTHESIS: `HuggingFaceSourceRepository` / `LfsBatchClient` are the download pattern | checked | refutes (info) | re-read: neither class nor the `runtime.corpus` package exists at the parent (`git ls-tree` empty). The plan refuted it itself. Persisted `contradicted`, `rescoped: yes` |
| L1-5 | claim 5 HYPOTHESIS: the spec names a release lookup for archive sources and no more | checked | refutes (minor) | re-read: `01-items-and-registry.adoc:72` says "a newer commit or release of an item's source" and `:64` lists only "an archive with its SHA-256" as the archive form; no release URL, no release-asset source form, no release document format. The plan's "archive or release-asset" limit and `ReleaseLookup.Request(releaseUrl, recordedRelease, recordedAt)` are its own reading. Persisted `contradicted`, `rescoped: no` (the plan did not absorb it; it supplied its own format, L2-3) |
| L1-6 | claim 6 OBSERVED: `IngestionValidator:73` has no autolink extension, `checkLink` checks only a `Link` | checked | confirms (info) | re-read: `:73` `Parser.builder().build()`, `:117` `checkLink`; no `kit-intake` or `absolute_url` in Java. The text scan was the right outcome. Persisted `corroborated` |
| L1-7 | claim 7 HYPOTHESIS: level 1 produces cleaned text and the type is yet to be fixed | checked | refutes (minor) | re-read: `07-untrusted-text-screening.adoc:93` says only "the level-1-cleaned files of one skill"; `IngestionValidator.validate` returns a report of findings, no cleaned text. The plan fixed the scan input as a path-to-text map itself, so the span offsets match the file the operator sees only if the intake driver cleans the same way (`PM-WATCH-TOOL-31` hazard 3). Persisted `contradicted`, `rescoped: yes` |
| L1-8 | D4 Done-when "a runtime start, a plan run and an onboarding without a kit act make no request" | checked | refutes (minor) | no start, plan or onboarding code is pointed at the fixture host, so a zero count holds whatever those paths do; only the structural caller rule carries weight (L2-2). Names no spec claim: nothing persisted |

**Layer 1 verdict:** findings — 9 (4 minor, 5 info)

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| D1(a)-(c) | `ArchiveFetcher.fetch`, `ArchiveFetchRefusal` | `ArchiveFetcherTest` (digest, size, time, body time, cleartext redirect, connection; request line, header names, no body, compiled `User-Agent`), `KitCallersArchTest` (allowed `IntakeCallerFixture`, refused `StartCallerFixture`, non-vacuity of the import) | none | checked |
| D2(a)-(c) | `ReleaseLookup.lookup`, `Result.Failed` | `ReleaseLookupTest` (unreachable, malformed, oversized, stalled, invalid URL, cross-origin redirect, credential rule) | the response format has no specification (L2-3); no test of an older or reformatted latest (L3-1) | checked, weak |
| D3(a) | `SourceCredential` | `SourceCredentialTest` (host with and without an entry, cross-origin strip, origin match) | none | checked |
| D3(b) | `OutboundCallsArchTest.java:173-183` | the existing "allow-list and users are one set" test (`:436`) fails on a rename and on an unlisted user; `exemptionMapDidNotGrow` checks the test's own constant (L2-1) | none | checked, weak |
| D3(c) | `runtime-guard.adoc`, ADR `runtime-guard/001` | documentation | order `none` recorded by the lane | checked |
| D4 | `KitFetchIT` (six `@Test`) | request counts cannot fail; the ArchUnit scan at `:217-232` repeats `KitCallersArchTest.noMainCallerOutsideKit` (L2-2) | the "plan run" is an EasyMock worker end | checked, weak |
| D5(a)-(c) | `AbsoluteAddressScan`, `IntakeVerdict` | `AbsoluteAddressScanTest`, `IntakeVerdictTest` (four placements with twins; the "cached verdict" test has no cache parameter to pass, so the guarantee is the signature) | none | checked |
| D5(d) | `kits.adoc`, `owed-outside.adoc`, `runtime-kit.adoc`, `Traceability.adoc` | documentation | order `none` | checked |

- L2-1 (minor): `exemptionMapDidNotGrow` (`OutboundCallsArchTest.java:454`) asserts `size() == 4` and no `kit.` prefix on the test's own `EXEMPTIONS` constant; it can fail only if someone edits that constant. The real proof is the existing test that the rule fails on exactly the exempt classes (`:348`). The Done-when is met literally.
- L2-2 (minor): `KitFetchIT.noKitActMakesNoRequest` (`:176`) names the start-up, plan-end and onboarding paths but configures none of them to reach the fixture, so `routing.requests() == 0` and `getRequestCount() == 0` cannot fail. The only discriminating part is the ArchUnit scan, which duplicates `KitCallersArchTest`. Re-read: the assertions are as described.
- L2-3 (minor): the release document is a JSON object with a string member `latest_release` (`ReleaseLookup.java:325`), which appears in no specification. A real release endpoint (a forge's `tag_name`) would end `malformed_response` every time: fail-safe but unusable. The lane's report does not flag it as invented; `runtime-kit.adoc` states it as fact.
- L2-4 (info): D1, D2, D3 and the lane's report claims are borne out: six `@Test` in `KitFetchIT`, the watchdog body deadline in `ArchiveFetcher:440-449` and `ReleaseLookup:282-295`, the cross-origin redirect refusal, `Entry` rejecting path, query, fragment and userinfo, no `pom.xml`, no `cui-http` in `pm-core`.
- L2-5 (info): `KitCallersArchTest` is not vacuous; it sees only `de.planmarshall.runtime` main classes, so a caller in the assembly is outside it, and it matches the two top-level class names, not nested types. Both consistent with the owed-outside note.
- L2-6 (not shown by reading): the Javadoc figure "claude declares 15, opencode 270" in `WorkerParameters.java` cannot be checked from this repository's sources.
- Test-first order ("failing run `6ba08951c`, `maven-2026-12-20-092615.log`" and the others) cannot be established from a squashed diff and no run is allowed here: **not shown by reading**. The PR body's Test evidence section carries it. D4, D3(c) and D5(d) recorded order `none`; D4 is an integration guard of D1-D3 that the spec labels "tests first", so the recorded order deviates from the label (the lane states it, as its own self-review finding M-3).

**Layer 2 verdict:** findings — 8 (3 minor, 5 info); not shown by reading — 1 (the pm-core Javadoc figure), plus the test-first order as above

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `ReleaseLookup.java:331` | the source's `latest_release` is older than, or formatted differently from, the recorded pin (`v2.0.0` vs `2.0.0`, a yanked latest, a pin ahead of latest); `recordedRelease` is not trimmed while `latest` is | `latest.equals(recordedRelease)` gives `None`, everything else gives `Newer`: `kit check` reports a "newer release" that is older or merely different. No test covers it | minor (re-read) |
| L3-2 | `SourceCredential.java:61` (the `Entry` compact constructor, the message at `:12` of the re-read block) | an operator origin with userinfo (`https://user:pw@host/`) | `"Not an HTTPS credential origin: " + origin` puts the whole URI, password included, into an `IllegalArgumentException` message, which breaks the repository's "a credential is never in an exception message" rule | minor (re-read) |
| L3-3 | `SourceCredential.java:109`, same collapse in `ReleaseLookup` | the secret store throws `SecretStoreException` | swallowed into `Optional.empty()`; the request goes out with no `Authorization` and ends as an HTTP 401/404 `unreachable`, nothing logged. An unreadable store looks the same as "no entry for this origin"; ADR-019 treats those as two facts. No credential leaks | minor (re-read) |
| L3-4 | `AbsoluteAddressScan.java:47` | a long run of scheme characters (letters, digits, `+`, `.`, `-`) with no `://` | the pattern `[A-Za-z][A-Za-z0-9+.-]*://...` has no anchor before the scheme, so `find()` restarts at every index and backtracks to the end of the run: quadratic CPU, bounded only by level 1's file bound, which this diff does not show | minor (re-read of the pattern; timing not shown) |
| L3-5 | `ArchiveFetcher.java:155` and `:411`, `:442` | a digest with a prefix (`sha256:...`) or an absurdly large `Duration` | `expectedSha256` is checked only for blank, so a malformed digest downloads the full body up to `maxBytes` and ends `digest_mismatch`; `Duration.toMillis()` / `toNanos()` throw `ArithmeticException` for a huge bound, outside the catch at `:326`, so `fetch` throws instead of returning a typed refusal (the temp file is still removed by the `finally` at `:269-277`) | minor (re-read of `:155`, `:410`) |
| L3-6 | `ArchiveFetcher.java:363`, `:372`, `:250`, `:454` | a redirect whose final path segment names an existing file; a refusal after `createDirectories` | the archive's name comes from the last path segment of the final URL after redirects, so the source host chooses it; `Files.move(..., REPLACE_EXISTING)` replaces a differing earlier file of that name (the bytes are digest-checked, so the exposure is the name and the overwrite); a newly created empty intake directory is left behind after a refusal; the temp file is reopened by path after `createTempFile` | minor (re-read of `:360-375`) |
| L3-7 | `ArchiveFetcher.java:416`, `ReleaseLookup.java:245-256` | a host that must go through the operator's proxy | neither handler binds a proxy (re-read: no proxy call on the builder), while `03-audit-and-outbound-https.adoc` says both honour the `machine-config.json` proxy; the host gets `unreachable`, or a direct connection if the runtime default is direct. `runtime-kit.adoc` records the gap as shared with the existing destination classes. Related: `cui-http` drains an intermediate same-origin redirect body without a bounded hook | not shown by reading (the proxy gap is read; the drain behaviour is `cui-http` internals) |
| L3-8 | `ArchiveFetcher.java:299-345` | credential across hops | checked, no defect: the credential rides hop 0 only, every cross-origin hop is a fresh request without `Authorization`, the URL is validated at every hop, details carry class names and statuses, never a URL or secret, the temp file goes on every refusal, thrown exception and interrupt, size is checked per chunk | info |
| L3-9 | `SourceCredential.java:118`, `originKey:35-41` | look-alike host, trailing dot, IDN, IPv6, userinfo | checked, no defect: scheme + lowercase host + effective port, exact map lookup; userinfo and http targets never match; a trailing dot or IDN form misses the entry, which fails closed | info |
| L3-10 | `IntakeVerdict.java:80` | an unknown verdict string; offsets | the verdict table matches the spec and an unknown value fails closed to `suspicious` (tested). The span offsets are UTF-16 char indexes and the Javadoc does not state the unit; whether they match the unit the operator sees is not shown by reading | not shown by reading |

**Layer 3 not shown by reading:** the run-time behaviour of the scan on a hostile input, the proxy and redirect-drain
behaviour of `cui-http`, TLS defaults, Sonar, CI at the merge head, coverage, the macOS leg, the assertion-message
scanner (sampled messages are in range), `OutboundCallsArchTest` and `BuildGuardsIT` results, and whether the
unrelated `pm-core` Javadoc figures are right.

**Layer 3 verdict:** findings — 8 (6 minor, 2 info); not shown by reading — 2 (L3-7, L3-10)

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Dependencies | no dependency or plugin added, `pom.xml` not edited | conforms | not in the 30-file diff (re-read: no `pom.xml` in `git show --stat`) |
| CLAUDE.md Dependency Rules | `pm-core` stays free of `cui-http` | conforms | the only `pm-core` diff is a Javadoc and a comment |
| CLAUDE.md Dependency Rules | allow-list joined by name, exemption map not grown, only destination classes use the client | conforms | `OutboundCallsArchTest.java:173-183` (re-read), `EXEMPTIONS` unchanged, rule B kept |
| CLAUDE.md Code Standards | a credential is never logged, never in an exception message, never in a refusal type | deviates | refusal details and results carry class names and statuses and nothing logs, but `SourceCredential.Entry` puts the origin URI, userinfo included, into an exception message (L3-2) |
| CLAUDE.md Code Standards | absence as `Optional`; `Optional` only as a return type | conforms | `credentialFor` returns `Optional`; the `sslContext` field and parameter are `@Nullable` |
| CLAUDE.md Code Standards | record of four or more components carries `@Builder`; static-only class is `@UtilityClass`; `@NullMarked` package-info | conforms | `AbsoluteAddressScan.Span` carries `@Builder`; `AbsoluteAddressScan` and `IntakeVerdict` are `@UtilityClass`; `kit/package-info.java` carries `@NullMarked` |
| CLAUDE.md Code Standards | logging through `CuiLogger` and `RuntimeLogMessages` | conforms | the diff adds no logging and no `LogRecord` (failures are swallowed unlogged, L3-3) |
| CLAUDE.md Code Standards | JUnit 5, EasyMock, no new hand-written double, no AAA comments | conforms | EasyMock mocks; the only hand-written classes are ArchUnit fixtures |
| CLAUDE.md Code Standards | HTTP tests use `@EnableMockWebServer` with a module dispatcher and an injected `URIBuilder` | conforms | `KitFetchIT` |
| CLAUDE.md Code Standards | test data from `cui-test-generator`, literals only where they are the contract | conforms | the remaining literals are wire or contract values |
| CLAUDE.md Code Standards | assertion messages of 20 to 60 characters | not shown by reading | sampled messages are in range; the scanner test was not run |
| CLAUDE.md Dependency Rules | no class outside the exemption map opens a connection | conforms | `ArchiveFetcher` and `ReleaseLookup` use `HttpHandler` and `java.net.http` response types only |
| Spec Done-when 1(c) | no entry point that runs by itself; ArchUnit caller rule with a matched control | conforms | `KitCallersArchTest:47-99`; scope is `pm-runtime` only |
| Spec `03-audit-and-outbound-https.adoc` | outbound calls honour the operator's proxy setting | deviates | neither handler binds a proxy; `runtime-kit.adoc` records the gap (L3-7) |

## Minors kept here (no deliverable)

Per the `default` plan profile (Handling leftovers), every minor and info stays in this record and none is chased:
L1-3, L1-5, L1-7, L1-8, L2-1 to L2-3, L3-1 to L3-6, and the infos. There is no major and no blocker, so no
layer-3 defect is reported to the operator as an urgent matter and no spec is staged. They are recorded as one Watch
in `epic.md`.

Two of them touch a repository rule or a documented promise and are worth the operator's eye when the intake driver
plan is cut:

- **L3-2:** a credential-bearing origin reaches an exception message (the rule in `CLAUDE.md`).
- **L3-7:** the operator's proxy setting is not honoured by either fetcher (the spec sentence in `03-audit-and-outbound-https.adoc`).
- **L1-5 / L2-3:** the release document format and the source's release URL have no home in the registry spec; the intake driver must decide where `releaseUrl` comes from and what the document looks like before `kit check` can work against a real source.

## Metrics and Anomalies

- Tokens: `unknown` (the harness measured none; an unobserved fact, not a zero)
- Duration: not supplied; the first red run is `maven-2026-12-20-092615.log` and the landing message is stamped 2026-12-20T15:17:00Z
- Anomalies: the plugin version is `unknown` (executor `0.1.2304`, lane `0.1.2304`); the build server was `down` (`unreachable`), so every routed build ran in process; the first CI run failed only Sonar new-code coverage (73.6%), fixed on the PR to 83.0% with the gate OK on `d33f6b36d` (not re-read); a flaky marker test fixed in `a473715ab`; the pre-existing German-locale `AsciidocLinkCheckerTest` failure in untouched `pm-core` (also recorded for KIT-02); optional reviewer `sourcery` refused for quota

## Routing and Merge Behavior

- Review: required reviewer `coderabbit` reviewed `c68bf8728` (5 inline threads and body comments, all replied and resolved, review-body disposition comment posted); optional `sourcery` refused on quota and does not gate. Re-read on 2026-12-20 with `runbook_lane review-gate --pr-number 1119 --required-reviewer coderabbit`: `unresolved_review_threads` 0, `review_body_findings_total` 0, handled 0, `merge_allowed: true`, `reason: all_handled` — equal to the landing. The landing's body-finding count of 0 sits beside five CodeRabbit inline threads the same landing records as resolved; the two are consistent (threads, not body findings).
- CI/merge: merged through the merge queue as `8ca532125`; CI green at head `d33f6b36d` per the landing. Not re-read by this analysis.
- Halt-answer provenance: none (the landing records no operator question and no halt answer).
- Sonar: the landing reports `sonar_open_new_issues=0` and quality gate `ok`. **Not re-verified here**: this analysis did not run the Sonar read.
- Overlap at launch: the weighted 1.5 overlap of each KIT plan with PLAN-AR-22 (`doc/Traceability.adoc`, `doc/plans/owed-outside.adoc`) was below the prompt threshold; both files were touched by this plan and the landing reports no collision.

## Reconciliation Actions

- [x] row `status` → `shipped` — `orchestrator queue --transition PLAN-KIT-03 --status shipped`
- [x] row `pr` stamped — `1119`
- [x] row `landing` stamped — `landings/PLAN-KIT-03.md`
- [x] row `plan_marshall_plan_id` stamped — `rb-kit-03-kit-fetches`
- [x] eight layer-1 verdicts persisted on the spec (`corpus set-verdict`, claims 0-7: 1, 2, 6 `corroborated`; 0, 3, 4, 7 `contradicted` rescoped yes; 5 `contradicted` rescoped no)
- [x] epic.md narrative reconciled (queue annotations, Open Defect for the incomplete landing, Watch for the minors)
- [x] resume anchor updated in `resume_anchor.md`
- [x] `queue-view.md` regenerated and committed with the row change
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile (`standards/plan-profiles/default.md`), Handling leftovers. No follow-up
became a spec; none is staged without the operator's word.

- L3-2, L3-7, L1-5 / L2-3: stay in this record and in one Watch; the intake driver plan (the second decompose, or the assembly) starts from them.
- All other minors and infos: stay in this record.
- The landing is incomplete (`total_tokens`, `plugin_version` unknown): an Open Defect in `epic.md`.
- Owed outside, as the spec says: the git fetch of a pin and its destination class and recording fixture host (`pm-mcp-core-providers`); the intake driver, the `kit add` / `update` / `check` acts and screens, and the registry stores (`plan-marshall-mcp`); the `kit-intake.screen` route of item 18 and the `kit-item` corpus items (`plan-marshall-mcp`), all in `doc/plans/owed-outside.adoc`.
- `AbsoluteAddressScan` has no caller outside `IntakeVerdict` until the intake driver exists; stated by the plan.
