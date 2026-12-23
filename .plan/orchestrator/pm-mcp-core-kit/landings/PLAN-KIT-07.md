# Landing Analysis: PLAN-KIT-07 — Hardening of the kit's fetchers and credential rule

epic: pm-mcp-core-kit
workstream: WS-05
pr: #1192 (https://github.com/plan-marshall/pm-mcp-core/pull/1192), merge commit `0d00ff09ccffd4007c642f0e8cf8a0d64c3df2ba`

> Landing record for one shipped plan. Written by the `analyze` verb on 2026-12-23 after verifying the
> run's claims against ground truth (the merge commit, the PR state through the CI abstraction, the review gate,
> Sonar over HTTP). Source: inbox message `rb-kit-07-kit-fetch-hardening-001` (a `/land-spec` run,
> harness `claude`, model `claude-fable-5-2`, executor `0.1.2311`, lane `0.1.2313`).

## Deliverable Fidelity vs Spec

PR #1192 reads `merged` through `ci pr queue-state`; the merge-group run concluded `success`. The commit touches 23 files,
+1502 / -131, no `pom.xml`. `inbox landing-check` reported `surface_delta: unmeasured`; the figures are from `git show --stat`.
Paths: `K/` = `pm-runtime/src/main/java/de/planmarshall/runtime/kit/`, `T/` = `pm-runtime/src/test/java/de/planmarshall/runtime/kit/`.

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 credential rule | shipped-as-specified | `K/SourceCredential.java:61-72` (message names scheme and host only), sealed `Lookup` (`Found`, `None`, `StoreFailed`), WARN `PM_RUNTIME-171`; `T/SourceCredentialTest.java:252,294,407` |
| D2 `ArchiveFetcher` | shipped-as-specified | time bound `K/ArchiveFetcher.java:270` (`time_bound_invalid`, 24 h), digest shape `:171`, name `<sha256>.archive` `:398`, hard link that never replaces `:412`; `K/OperatorProxySelector.java` (new) with `T/OperatorProxySelectorTest.java:129`; `T/ArchiveFetcherTest.java:436,455,485,504` |
| D3 `AbsoluteAddressScan` | shipped-as-specified | one pass, `K/AbsoluteAddressScan.java:107-130`; `T/AbsoluteAddressScanTest.java:204,285` (5 s bound), `:317` (UTF-16 code units) |
| D4 the test that could not fail | shipped-as-specified, in its literal reading | matched control `T/KitFetchIT.java:255` (one fetch inside the section, both counters read 1); the zero counts of the guard itself still cannot fail (L1-3) |
| Added, not a deliverable | added-unplanned (explained) | `K/ReleaseLookup.java:211-212` and its test, files of PLAN-KIT-11, at the `credentialFor` call site only: the same defect lived there. Five ADRs `pm-runtime/doc/adr/runtime-kit/006` to `010`, `ArchiveFetchRefusal` (the new code) |

Declared surface against the diff: every file is on the declared surface or explained above; `doc/LogMessages.adoc` was
declared and `doc/log-messages/pm-runtime.adoc` (which it includes) was changed.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`), by reading only: no build, no test run, no write. The
orchestrator re-read the points marked "re-read" at `0d00ff09c` before recording them.

- **Dispatch:** one read-only leaf for this landing — reason: reading merged code is the depth the Dispatch Decision Rule exists for.
- **Verdict:** no blocker and no major. Findings on all three layers, all minor or info.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| — | claims 0, 1, 2, 3, 6, 8 (the premises at the base) | checked | confirms | persisted `corroborated` |
| — | claim 5 (`cui-http` 3.2 sets no proxy) | not shown by reading | none | the bytecode is not in this repository; the run reports a recorded `CONNECT`; persisted `unverifiable` |
| L1-1 (minor, re-read) | the spec did not see that the setting's schema admits an `https://` proxy address | checked | refutes | `pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json:74` (`^https?://`) against `K/OperatorProxySelector.java:82-89`, which refuses it; recorded by the run in ADR 009 and in the owed-outside row |
| L1-2 (info) | D3's offsets condition says "failing at `2e4b02acc`" | checked | refutes | the unit was UTF-16 already, so that test could not fail first; the run says so |
| L1-3 (minor, re-read) | D4 is weaker than its title | checked | refutes | `T/KitFetchIT.java:248-249`: no part of the section receives the fixture's address, so the two zero counts hold whatever production code does; only the matched control can fail |

**Layer 1 verdict:** sound, with gaps — claims persisted — 7 (6 `corroborated`, 1 `unverifiable`); claims 4, 7 and 9 were not read in this run.

### Layer 2 — Implemented

Every deliverable has a trace and a test that can fail (table above); no file of the diff is unexplained.

- L2-1 (minor, re-read; the leaf's "major", lowered): the PR body's heading "Branches no input reaches" names
  `withoutBrackets` for a host with an opening bracket only (`K/OperatorProxySelector.java:128-130`) and `placeArchive`
  for an `IOException` other than a taken name. Both are reachable by input: a `no_proxy` entry `[::1]:8443`, a
  filesystem without hard links (ADR 007 says so). Read as "no test input reaches" the sentence is true, and that is
  how the landing's Residue uses it; no behaviour is wrong. Lowered by the orchestrator for that reason.
- L2-2 (info, leaf): the PR table lists `longSchemeRunBeforeAddressIsOneSpan` as seen failing first; by reading, the old pattern matched it in one pass.
- L2-3 (info, leaf): the bot-written summary in the commit body says configured proxies are now used; nothing here installs the selector (owed outside, as the run's own text says).
- Not shown by reading: the 21 failures before the change, the guard failing with an inserted fetch, the green builds, coverage.

**Layer 2 verdict:** findings — 1 minor, 2 info

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `K/SourceCredential.java:69-70`, `K/OperatorProxySelector.java:87-88` | an address without a scheme, `alice:s3cret@host` | `URI` reads `alice` as the scheme, so the message says "scheme alice, host null": the user part is shown, the password is not | minor (re-read) |
| L3-2 | `T/OperatorProxySelectorTest.java:138` | a source with a credential entry fetched through the proxy | no test asserts that the `CONNECT` carries no `Authorization`; the tests use `SourceCredential.none()` | minor, not shown by reading |
| L3-3 | `K/OperatorProxySelector.java:107-109` | `https_proxy` set, `select("https://127.0.0.1:9000")` | loopback is sent to the proxy unless it is in `no_proxy`; consistent with the documented rule | info (re-read) |
| L3-4 | `K/OperatorProxySelector.java:82-88` | `http://my_proxy:3128`; `no_proxy` entries `host:443`, `.example.com`, `*.example.com` | the first is refused with "host null", the others are accepted and never match (whole-name rule, documented) | info (leaf) |
| L3-5 | `K/ArchiveFetcher.java:72`, `K/ReleaseLookup.java:52`, `pm-runtime/README.adoc:140-141` | — | stale Javadoc ("moved into place"; `UNREACHABLE` omits the store failure); the README's ADR summary lacks 006 to 010 | info (re-read the first two) |
| L3-6 | `T/OperatorProxySelectorTest.java:259-270` | the four templates without `%s` | the two "message omits the part" assertions cannot fail for them; `assertThrows` still can | info (re-read) |
| L3-7 | `K/ReleaseLookup.java:251,289` | a huge `Duration` as the lookup's bound | the two conversions D2 guarded in `ArchiveFetcher` are unguarded here; the file is PLAN-KIT-11's, as the spec said | minor (orchestrator, re-read), input of PLAN-KIT-11 |

**No defect found, with evidence** (leaf): the new scan is equivalent to the old pattern plus trim, linear, no index out of range (`K/AbsoluteAddressScan.java:130`); no secret reaches a detail or a log, `StoreFailed` returns before a request (`K/ArchiveFetcher.java:355-366`); the hard link fails atomically on a taken name and the temporary file is removed on every path (`:298-305`, `:410`); the bound is checked before any conversion (`:270`, re-read).

**Layer 3 not shown by reading:** the handler's acceptance of an 86400 s timeout, hard links on the host filesystem, the timing bounds of the scan tests.

**Layer 3 verdict:** findings — 3 minor, 4 info

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md Code Standards | `@NullMarked`, `Optional` as return only, `@Builder` from four components | conforms | `runtime/kit/package-info.java:21`; `of(@Nullable URI, ...)` |
| CLAUDE.md Code Standards | `LogRecord` in the module's holder, WARN range, documented, asserted with `LogAsserts` | conforms | WARN 171; `doc/log-messages/pm-runtime.adoc`; `T/SourceCredentialTest.java:252,294` |
| CLAUDE.md Code Standards | JUnit 5, parameterised tests, messages of 20 to 60 characters, generator data, EasyMock, `@EnableMockWebServer` | conforms | the new tests (leaf); one literal seed `pin` at `T/ArchiveFetcherTest.java:419` |
| CLAUDE.md Dependency Rules | no new connection-opening class, no new dependency | conforms | `OperatorProxySelector` only answers a route; no POM in the diff |
| CLAUDE.md Module Documentation | developer guide and one ADR per decision | conforms | `runtime-kit.adoc`; ADRs 006 to 010 |
| CLAUDE.md Build | `failOnWarning`, 80 % coverage | not shown by reading | needs a build |

## Metrics and Anomalies

- `inbox landing-check`: `complete: false`, missing `total_tokens` only (`unknown`); ignored by the standing rule of 2026-12-21. Effort: none named in the call, as the emit format says.
- Executor 0.1.2311 against lane 0.1.2313 (`skew`, distance 2); the run continued and named it.
- `origin/main` moved before the merge; the run merged it as `a138e675a` and repeated its gates.
- Commits no required reviewer saw: `72d7dbb58`, `858bd929c` and the merge `a138e675a` (CodeRabbit reviewed `2ef05adc4`).

## Routing and Merge Behavior

- Review gate re-read on 2026-12-23 14:03 UTC: 0 unresolved threads, `review_body_findings_total: 0`, `merge_allowed: true`, reason `all_handled`. The landing says 11 body findings (6 CodeRabbit, 5 Sourcery), all handled, and names the difference itself: the gate's parser counts none. The handled count was not re-verified against the provider; the progress file was read and names the decisions, not the single findings.
- Sonar re-read on 2026-12-23 over HTTP for pull request 1192: 0 open issues, quality gate `OK` — equal to the landing.
- Overlap at launch: the shared documents only. No collision reported by the run.

## Reconciliation Actions

- [x] row `status` → `shipped`; `pr`, `landing`, `plan_marshall_plan_id` stamped
- [x] seven claim verdicts persisted on the spec
- [x] PLAN-KIT-11: three claims added (the new `credentialFor` outcome, the unguarded `Duration` calls of `ReleaseLookup`, the refusal codes of the fetcher), line numbers of two claims corrected; no surface change
- [x] `epic.md`, resume anchor and `queue-view.md` updated
- [x] inbox message archived, then `archive-plan` for the pair

## Follow-Ups

Routing applied: the `default` plan profile, Handling leftovers. No major, so nothing is staged.

- L3-7 and the new outcomes of the fetchers: inputs of PLAN-KIT-11, named in its spec.
- L1-1, L1-3, L2-1 to L2-3, L3-1 to L3-6: stay in this record and in one Watch.
- Owed outside (the run's row in `doc/plans/owed-outside.adoc`): `plan-marshall-mcp` installs `ProxySelector.setDefault(OperatorProxySelector.of(...))` at the daemon's start, before any `HttpHandler` is built, and reports an `https://` proxy address; until then no destination class takes the operator's route. Owed to the milestone exit: the user documentation of the `proxy` setting and of `time_bound_invalid`.
