# Landing Analysis: PLAN-V2-168 — The closeout of the harness icon store and the harness rename (the sanitiser corners, the store's recovery, the rename's remainder, the grammar copies)

epic: pm-mcp-core-m2-m4-v2
workstream: WS-04
pr: #690 (squash-merged as `e9540494`, runbook lane, plan `rb-v2-168-harness-icon-and-rename-closeout`)

> Landing record for one shipped plan, written by the `analyze` verb on 2026-12-01 (fifty-ninth run) after the claims of the inbox message `rb-v2-168-harness-icon-and-rename-closeout-001.md` were checked against git, the pull request and the code.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| 1. The sanitiser corners (pixel bound, `iCCP`/`sPLT`, UTF-16 DOCTYPE, unsigned sniffer, U+0130 slice, `style` deny-list, ADR 012) | shipped-as-specified, with one part met in form only (the StAX behaviour for UTF-16 was asserted, never measured) | `PngSanitiser.java:43, 166-171` (`MAX_PIXELS`, `(long) width * height`, `STRIPPED` now holds `iCCP` and `sPLT`); `SvgSanitiser.java:112, 145-154, 296-360, 393`; `IconSanitiserTest` `refusesHugeDimensions`, `boundsPixelsAtTheBoundary`, `stripsIccpAndSplt`, `refusesHighByteLead`, `refusesIndexShiftedUrl`, `refusesStyleSourceAndFixed` |
| 2. The store (unreadable index, write order, userinfo, echoed id, race note, tests) | shipped-as-specified; the new `recover()`/`remove()` carry three behaviours the ADR does not state (L3-2, L3-3, L3-4 below) | `IconStore.java:205-259` (`recover`, `remove`, `quarantineUnreadableIndex`, `sweep`), `:210-212` (icon, then index, then other media), `:364` (`isHttpsUrl`); `IconStoreTest` `refusesSourceWithUserinfo`, `recoversAnUnreadableIndex`, `quarantinesAnUnreadableIndex`, `sweepsOrphansAndStaged`, `removesOneHarness`, `excludesTwoAccepts` |
| 3. The rename's remainder (wording, neither-member pointer, listing order, missing tests, fixtures) | shipped-as-specified; the wording sweep of test Javadoc and names is partial (the narrative calls the rest incidental) | `VerificationRecord.java:235` (`/harness_id`, names both spellings); `HarnessListings.java:64` (the replaced row keeps its position); `VerificationRecordTest.neitherIdMemberPointsAtTheCanonicalMember`, `HarnessListingsTest.missingRowKeepsTheOrder`, `AuditEventTest.harnessEventsNameTheHarnessId`, `ProfileValidatorTest.harnessIdIsRead`, `EndpointProfileSchemaParityTest.bothIdMembersRefused` |
| 4. The identifier grammar (operator: align all six against the registry) | shipped-as-specified for the code; the per-copy test claim is partly met (L2-5) | `ProfileValidator.java:277, 285` (`HARNESS_ID`, `BUNDLED_ICON` = `HarnessId.PATTERN`), `ShippedProfiles.java:45`, `RoleArtifactValidator`, `GradedConfiguration`; the three schemas carry `^[a-z][a-z0-9-]{1,31}$` byte-equal |
| Done-when (gates, Sonar) | shipped-as-specified | CI at the head per the lane; Sonar read by this analysis (below) |

The diff has 54 files (the narrative says 54, under the 100-file watch). The spec's Expected Surface omits five files the diff carries: `endpoint-profile.schema.json` (a seventh copy of the grammar, forced by the shared-block parity test and declared in the PR body), `pm-core/doc/adr/core-id/001-one-definition-of-the-name-grammar.adoc`, the new `HarnessIdGrammarParityTest`, `RoleFixtures` and `EndpointProfileGenerator`; each is explained by a deliverable, so none is unexplained, and the spec is archived with the plan.

## Three-Layer Analysis

The landing was read on three layers by one read-only leaf (`execution-context-level-3`, `orchestrator.analyze`), by reading only: no build, no test run, no write. The orchestrator re-read at their lines the points recorded here as `checked` and decisive: `SvgSanitiser.java:296-360` (the style stripper, `copyQuoted`, `skipComment`, `requireSafeStyle`), `IconStore.java:205-310` (`accept` tail, `recover`, `remove`, `quarantineUnreadableIndex`, `quarantine`, `sweep`), `IconSanitiserTest.java:133, 298-307`, `IconStoreTest.java:116-136, 170-179`, `ProfileValidator.java:277, 285`, `ShippedProfiles.java:45`, the two test files named for the D4 coverage, and the PR body's carried-item paragraph. Not re-read, so leads only: the pixel arithmetic and the `iCCP`/`sPLT` chunk handling (leaf, not re-read), the JDK `URI` behaviour for an empty userinfo and `%40`, the Turkish-dotted-I claim for `requireLocalUrls`, `HarnessListings.java:64`, `VerificationRecord.java:235`, and everything a run would show (13,366 tests, CI run, the cited failing runs).

- **Dispatch:** one read-only leaf per landing — reason: the depth rule reads merged code of two modules in 54 files, and one landing's read does not share context with another's.
- **Verdict:** layer 1 findings (two minor); layer 2 findings (seven minor, three info); layer 3 findings (five minor, one not shown by reading); no blocker, no major.

### Layer 1 — Specified

| Finding | Claim | Verdict | Polarity | Evidence (file:line) |
|---------|-------|---------|----------|----------------------|
| L1-1 | The spec's premises hold at the base `3983c90f`: the PNG header had no pixel bound, `STRIPPED` lacked `iCCP`/`sPLT`, the signed sniffer, the U+0130 slice, the `/client_id` pointer, the remove-and-append and the `{0,31}` copies all show on the base side of the diff; the 2026-11-25 binding record matches | checked | confirms | `PngSanitiser.java:166` (leaf); the spec's own OBSERVED claim is already `corroborated` |
| L1-2 | The spec states six grammar copies and omits the endpoint-profile schema `icon.bundled`, the ADR `core-id/001`, the new parity test, `RoleFixtures` and `EndpointProfileGenerator` from its Expected Surface: the surface was understated and the spec's own parity test forced the seventh copy | checked | refutes | `endpoint-profile.schema.json:20` (leaf); a spec gap, not a landing fault |
| L1-3 | D1 says to measure what StAX does with a UTF-16 DOCTYPE under `SUPPORT_DTD=false`; the landing never measured it and asserts "a DOCTYPE or a parse failure", so that part of the Done-when is met in form only (the LEAD of the spec stays `unverifiable`: only a run settles it) | checked | refutes | `SvgSanitiser.java:145` (leaf), `IconSanitiserTest.java:298-307` (re-read) |

**Layer 1 verdict:** findings — 2 (minor, minor); the spec's claim verdicts stand as persisted (the OBSERVED claim `corroborated`, the LEAD `unverifiable`), nothing downgraded and no `set-verdict` call owed.

### Layer 2 — Implemented

| Deliverable | Code trace | Test that can fail | Unexplained file / unborne claim | Verdict |
|-------------|------------|--------------------|---------------------------------|---------|
| 1 | `PngSanitiser.java:43, 166-171`, `SvgSanitiser.java:112, 145-154, 296-360, 393` | `refusesHugeDimensions` and `boundsPixelsAtTheBoundary` fail without the bound; `stripsIccpAndSplt`; `refusesHighByteLead`; `refusesIndexShiftedUrl`; but `refusesBomlessUtf16Doctype` cannot fail on the byte scan (L2-1) | none | checked |
| 2 | `IconStore.java:205-259, 364` | `refusesSourceWithUserinfo`, `recoversAnUnreadableIndex`, `removesOneHarness` can fail; the echoed-id removal has no test; `excludesTwoAccepts` is not deterministic (L2-2) | none | checked |
| 3 | `VerificationRecord.java:235`, `HarnessListings.java:64` | `neitherIdMemberPointsAtTheCanonicalMember` fails on `/client_id`; `missingRowKeepsTheOrder` fails on the old order; `harnessEventsNameTheHarnessId` pins the key but not its value | none | checked |
| 4 | `ProfileValidator.java:277, 285`, `ShippedProfiles.java:45` | `HarnessIdGrammarParityTest` (registry, two schemas, graded configuration), `oneCharacterHarnessIdRefused`, `oneCharacterHarnessRefused`; no test refuses one character at `ShippedProfiles` or at the Java `BUNDLED_ICON` (L2-5) | none | checked |

| Finding | Claim | Verdict | Polarity | Evidence |
|---------|-------|---------|----------|----------|
| L2-1 | `refusesBomlessUtf16Doctype` builds a UTF-16LE document with no XML declaration and accepts `SVG_DOCTYPE` or `SVG_MALFORMED`: StAX refuses it as malformed whatever the byte scan does, so a regression of the decoding cannot fail it; the narrative's "BOM-less variant refused, asserted" proves nothing about the DOCTYPE scan | checked | refutes | `IconSanitiserTest.java:298-307` (re-read) |
| L2-2 | `excludesTwoAccepts` runs four accepts on a fast path and asserts only that all four entries are recorded, which unlocked code may also pass, and nothing asserts that the lock is taken; `refusesTravellingHarnessId` asserts the code and that nothing is written, so a re-added echo of the caller's id passes; untested: the sweep branch for a file whose entry names the other media type, the skipped `index.json.corrupt`, `remove` of an unknown id or of an unreadable index, `remove`'s `false` return, and the empty-userinfo and `%40` cases of `isHttpsUrl` | checked | refutes | `IconStoreTest.java:116-136, 170-179` (re-read) |
| L2-3 | `removesOneHarness` and `deletesTheOtherMediaInANonEmptyDirectory` draw two ids from `shipWords` (2-10 letters): a collision, about 1 in 10,000, makes the first fail when the second accept overwrites the first | checked | confirms | `IconStoreTest.java:401` (leaf) |
| L2-4 | The narrative maps deliverables, not the carried items a to r: items e (ADR list and style gaps), f (`id`/`class` allow-listed, a lead for the client), q (the earlier message's claims) have no recorded outcome in the message; the PR body's "Carried items" paragraph states a to r as "adopted into D1-D4" plus (p) and (q), and f stays a LEAD in the spec | checked | refutes | the landing narrative and the PR body (re-read); minor, the PR carries the outcome in one sentence |
| L2-5 | D4 asked for a test per copy that fails on `{0,31}`: covered are `ProfileValidator.HARNESS_ID`, `RoleArtifactValidator`, `GradedConfiguration`, the harness-profile and role-artifact schemas (and the endpoint schema through the shared-block parity); not covered are `ShippedProfiles.HARNESS_ID` and the Java `ProfileValidator.BUNDLED_ICON` (its only bundled case is `"Acme"`); "all six now read the registry" is true of the code, not of the tests | checked | refutes | `HarnessIdGrammarParityTest.java:40-73`, `ProfileValidatorTest.java:71, 353`, `ShippedProfiles.java:45` (re-read) |
| L2-6 | Fixture literals `other-harness` (`ProfileValidatorTest.harnessIdIsRead`) and `local-runner` (the endpoint both-refused case) carry no display-name or one-line comment saying they are contract fixtures, which CLAUDE.md asks for | checked | refutes | `ProfileValidatorTest.java:63` (leaf) |
| L2-7 | The wording sweep is partial: "client id" remains in test Javadoc and names (`EndpointFixtures`, `LaunchFixtures:35`, `SupervisorTestFixture:85`, `HarnessEnrolmentStoreTest:314`) and `LaunchFixtures.profileForClient` keeps the old name; the narrative calls it incidental, the spec named items and not a global sweep | checked | refutes | `LaunchFixtures.java:66` (leaf) |
| L2-8 | The narrative's "sweep deletes only orphan icons and `.staged` leftovers" is broader than true: any regular file named `*.svg` or `*.png` the index does not name is deleted (a name outside the harness-id grammar, a user file `logo.svg`), and any entry ending in `.staged` | checked | refutes | `IconStore.java:300-310` (re-read) |
| L2-9 | `recover()`/`remove()` have no production caller (confirmed, and wider: no main class outside the icon package references `IconStore` at all, `accept` included); the write order icon, index, other media is as claimed and the Javadoc and ADR 013 state the crash outcomes | checked | confirms | `IconStore.java:210-212, 225` |
| L2-10 | The pixel bound, `iCCP`/`sPLT`, the neither-member pointer, the listing order, the single definition of the grammar and the audit-key test trace to code and to tests that fail on the old code | checked | confirms | leaf (`PngSanitiser.java:171`, `VerificationRecord.java:235`, `HarnessListings.java:64`, `ProfileValidator.java:277`, `AuditEventTest.java:64`); not re-read |

**Layer 2 verdict:** findings — 10 (seven minor refutations or gaps: L2-1, L2-2, L2-4 to L2-8; three confirmations or info: L2-3, L2-9, L2-10).

### Layer 3 — Correct

| Defect | File:line | Triggering input | Effect | Severity |
|--------|-----------|------------------|--------|----------|
| L3-1 | `SvgSanitiser.java:296-360` (`requireSafeStyle`, `copyQuoted`) | `style="font-family:&quot;x&#10;;position:/*&quot;*/fixed"` — the attribute value keeps the newline, `copyQuoted` runs from the first quote to the quote inside the comment as one string (it never ends a string at a newline), the rest is `*/fixed`, and the compact text lacks `position:fixed` | a CSS parser ends the string at the unescaped newline (a bad string), drops that declaration and reads `position:/*...*/fixed` as `position:fixed`: the overlay the check meant to deny passes, so "quote- and CSS-whitespace-aware" is not complete. Limited: the `style` deny-list is a reviewed deny-list and matters only where a client inlines the icon; `url(`, `@import`, `src(` and the backslash check run on the unstripped text; the backslash branches of `copyQuoted` are dead code because any backslash is refused first; no test covers a newline in a quoted string | minor |
| L3-2 | `IconStore.java:225-231, 289-298` (`recover` then `sweep`) | an index that is unreadable for any reason (one malformed entry, a transient read error mapped to `UncheckedIOException`) | the index is moved aside and `sweep` runs with an EMPTY index, so every `.svg`/`.png` in the directory is deleted, intact ones included; the source URLs survive only in `index.json.corrupt`, and a second recovery overwrites that file (`REPLACE_EXISTING`, `:282-283`), losing the earlier evidence; the Javadoc says the monogram is shown, ADR 013 does not name the total loss from one bad entry | minor |
| L3-3 | `IconStore.java:242-259` (`remove`) | `remove(id)` on an unreadable index | the index is quarantined, the entries are empty, only that harness's files are deleted and nothing rewrites the index: the other harnesses' files stay orphaned and unserved until `recover()`; it returns `true` because a file was removed; the order file-then-index leaves an entry without a file after a crash (safe: `find` returns empty) | minor |
| L3-4 | `IconStore.java:300-305` (`sweep`) | a directory entry named `x.staged` (non-empty) | `Files.deleteIfExists` on the directory throws `DirectoryNotEmptyException`, `recover()` aborts with `UncheckedIOException` before the regular-file check, and the rest of the sweep is not done | minor |
| L3-5 | `SvgSanitiser.java:154` (the DOCTYPE byte scan) | BOM-less UTF-16 that starts with an XML declaration (StAX detects `3C 00 3F 00`), UTF-32 (the BOM `FF FE 00 00` is read as UTF-16LE), or an encoding the declaration names | a `<!DOCTYPE` in those reaches StAX undetected by the scan; the check then rests on `SUPPORT_DTD=false` and the render's DTD-event refusal; entities are never expanded and external entities are off, so no exploit shows by reading, but ADR 012's "a document that declares a DOCTYPE is refused before the reader sees it" is stronger than the code | minor (not shown by reading as a bypass) |
| L3-6 | `PngSanitiser.java:171` | a PNG whose IDAT is a 2-byte zlib stub and whose header says 4096 by 4096 (what `boundsPixelsAtTheBoundary` builds) | accepted, stored and served; a client that decodes it allocates about 64 MiB (RGBA8); ADR 012's "a 256 KiB file cannot claim a huge canvas it never carries" is stronger than a bound with no inflate check (the spec allowed either) | info |
| L3-7 | `ProfileValidator.java:372` | a stored one-character harness id or bundled icon name in an operator-added profile or role artifact | refused with `/harness_id`, `/harness` or `/icon/bundled` after the alignment; no stored format version changed and no migration or warning path exists; the operator chose the alignment | info |

**Layer 3 not shown by reading:** (a) the JDK `URI` behaviour behind the `isHttpsUrl` reading (`https://@host` refused through an empty userinfo, `%40` forms): read from memory of `java.net.URI`, and no test pins it (L2-2); (b) whether `FileLockManager` blocks across processes or across threads of one JVM (the spec's lead; `recover`, `remove` and `accept` take the same `LockKey.icons` transaction under try-with-resources); (c) the claims that need a run: 13,366 tests, CI run `46544486719`, the two mutation-after failing runs, the absence of a pre-commit rewrite; (d) whether `doc/Traceability.adoc` owes a row for `HarnessIdGrammarParityTest`; (e) the leaf's reading that the Turkish dotted I and the JDK locale give no new over- or under-match in `requireLocalUrls` (`SvgSanitiser.java:393`) — read by the leaf, not re-read.

**Layer 3 verdict:** findings — 7 (five minor, two info); no blocker, no major, no defect of behaviour that the merged tests or a client can reach today (the store has no caller, the style bypass reaches only an inlining client); not shown by reading — 5.

### Conformance to the Project's Own Rules

| Rule source | Rule | Verdict | Evidence |
|-------------|------|---------|----------|
| CLAUDE.md § Code Standards | no catch or throw of generic `Exception`/`RuntimeException`; `Optional` only as a return; no `@Nullable` return | conforms | `IconStore.recover/remove/quarantine` throw `UncheckedIOException` and `IconRefusal`; `catch (IconRefusal)` and `catch (UncheckedIOException _)` are specific (`:270-277`, re-read) |
| CLAUDE.md § Code Standards | every public type and method documented; package-private over public | conforms | `recover()`/`remove()` carry Javadoc with `@throws`; `MAX_PIXELS` is package-private (leaf) |
| CLAUDE.md § Code Standards | assertion messages of 20 to 60 characters; JUnit 5, `@DisplayName`, no Mockito, no AAA comments | conforms | the leaf counted the new messages; the scanner test guards the tree and CI is the lane's claim |
| CLAUDE.md § Code Standards | test data from `cui-test-generator`; a literal stays only where it is the contract and the test says so | deviates | `other-harness`, `local-runner`, `orphan.svg`, `a.svg.123.staged` carry no contract note (L2-6); minor |
| CLAUDE.md § Dependency Rules | no new dependency or plugin | conforms | no `pom.xml` in the 54-file diff (leaf) |
| CLAUDE.md § Module Documentation | the plan corrects its ADRs and developer documentation in its own PR | conforms | `runtime-icon.adoc`, ADR `runtime-launch/012` and `013`, `core-id.adoc`, `core-config.adoc`, `core-profile.adoc` and ADR `core-id/001` are in the diff; no ADR added (the spec said none) |
| Spec R20 / standing constraints | a test of a refusal asserts the reason; a new test fails on the code it guards | deviates | `refusesBomlessUtf16Doctype` accepts either of two codes and cannot fail on the guarded code (L2-1); the echoed-id removal has no test; `excludesTwoAccepts` is not deterministic (L2-2) |
| Spec Standing Constraints | every carried item gets an outcome in the landing message and the pull request | deviates | items e, f, q have none in the message; the PR body carries a one-sentence a-to-r outcome (L2-4) |
| Spec D1 Done-when | measure the StAX behaviour for UTF-16 and add negative controls | deviates | controls added; nothing measured, and the narrative says so (L1-3) |

## Metrics and Anomalies

- Tokens: `unknown` (the runbook lane measured none, `total_tokens=unknown`; recorded as unobserved, never as zero — owner-register E27). `plugin_version` is `unknown` too (the second recurring E27 key); the landing-check names both.
- Harness and model: `opencode`, `deepseek-v4.1-flash/high`, effort `high`, executor `0.1.2216`.
- Duration: the CodeRabbit trigger at 20:58Z (rate-limited once), the review at 21:36Z, the second review at 22:37Z, the Sonar comment at 00:40Z and the merge at 00:48:42Z (the commit date of `e9540494`); the wall time of the whole run is not recorded.
- Anomalies: (1) the PR body says the gates were green at `2084268f` with 13,324 tests, the landing says 13,366 tests at the merged head `ab340af7` after an `origin/main` merge; both are the lane's claims, not re-run. (2) The executor skew at start (0.1.2209 against 0.1.2216) was regenerated to `match`. (3) One local `verify` failed two unrelated `DiagnosticCollectorRedactionTest` performance tests under load and passed on the re-run: environment-dependent, not this change. (4) The first full `package` ended `timeout` at the daemon's 915 s learned bound and was re-run with `--timeout 1196`, then `1808`. (5) Sourcery refused on quota ("3 days 21 hours"); optional, non-gating.

## Routing and Merge Behavior

- Review (re-read 2026-12-01 06:28Z by `runbook_lane review-gate --pr-number 690`): `unresolved_review_threads: 0` (landing 0, same: all four review threads are `resolved`), `review_body_findings_total: 5` (landing 5, same). `review_body_findings_handled`: the gate reads 0 because it sees no disposition (`body_findings_undisposed`, as it does for every landing); the run's progress file is readable and carries five `finding:` lines (`inline-1` to `inline-3` at `0c31639b`, `inline-4` and `nitpick-1` at `aa5011ba`), so the landing's 5 is re-verified from the run's own lines and no difference is classified. The GitHub comment listing shows `unresolved: 9` over 17 records, but the nine are the two CodeRabbit review bodies and seven issue comments (the bots' triggers and summaries), which are not review threads. All 17 records predate the merge (the last, the Sonar comment, is 00:40:27Z against the merge at 00:48:42Z).
- CI/merge: PR #690 `state: merged`, `merge_commit_sha e9540494c419e26136abea46b18bbfe6ff2515c6`, head branch `fix/v2-168-harness-icon-and-rename-closeout`, base `main`; the commit is on `origin/main` before the ledger land #691.
- Sonar (re-read by plain HTTP, `pullRequest=690`): `0` open issues and `0` hotspots to review; the SonarQube Cloud comment reports the quality gate passed. The landing's `sonar_open_new_issues=0` and `quality_gate_status=ok` agree.
- Completeness: `landing-check` is `complete: false` with `missing_keys: total_tokens, plugin_version` (the recurring E27 pair); recorded as an Open Defect in `epic.md`, the landing is reconciled in full.

## Reconciliation Actions

- [x] row `status` → `shipped` (the row was `running`, recorded on the operator's word)
- [x] row `pr` stamped `#690`
- [x] row `landing` stamped `landings/PLAN-V2-168.md`
- [x] row `plan_marshall_plan_id` stamped `rb-v2-168-harness-icon-and-rename-closeout` (the sender)
- [x] epic.md: Open Defect for the incomplete landing and for the layer-3 findings, queue annotation for PLAN-V2-238, the Decisions line
- [x] resume anchor updated, `queue-view.md` regenerated
- [x] message `rb-v2-168-harness-icon-and-rename-closeout-001.md` archived, then the pair of PLAN-V2-168 archived

## Follow-Ups

- Layer 1 L1-2 and L1-3, layer 2 L2-1 to L2-8 and layer 3 L3-1 to L3-6, with the lane's own residue (the partial wording sweep, `HarnessListings` placing an enrolment with no scan candidate at the end): staged as **PLAN-V2-238** (WS-04, four deliverables, one ask-at-refine: whether the DOCTYPE scan is extended to the encodings it cannot see (A) or ADR 012 states what the scan decides and what the parser decides (B)).
- Owed outside this repository: the wiring of `recover()`/`remove()` and of the store into the assembly (the store has no caller at all); the leads of the spec that need a run (StAX for UTF-16, DOM clobbering by the allow-listed `id` and `class`) stay leads.
- Reported to the operator at once: the layer-3 findings above (none is a defect a caller can reach today; L3-1 is the one a client that inlines an icon could meet).
