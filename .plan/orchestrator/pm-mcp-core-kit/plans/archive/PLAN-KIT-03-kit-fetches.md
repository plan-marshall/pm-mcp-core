# PLAN-KIT-03: The kit's fetches on the closed outbound list

epic: pm-mcp-core-kit
workstream: WS-02

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall` hand-off.
> Lives at `plans/PLAN-KIT-03-kit-fetches.md` and is queued as one row file, `queue/PLAN-KIT-03.json`,
> in the epic ledger. The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT: the emitted command is a one-line pointer and carries no brief.

## Objective

Give the kit's intake the fetches it makes and put their destination classes on the outbound-call guard's allow-list:
the archive download, bounded and checked against its SHA-256, and the lookup of a newer release of an item's source,
each made only on the operator's act, sending nothing beyond the request, carrying the credential of the entry whose
origin is the source's host and no other. The git fetch of a pin is the providers epic's. Deliverable 5 adds the server's
flag on an absolute address in a skill's cleaned text (level 2 of the intake, `PM-WATCH-TOOL-31`), the other pure rule of
the intake that lives in `pm-runtime`, from the inbox message `skill-poisoning-ingestion-2026-12-16-001`. This is item 11 of the message
`pm-mcp-core-closure-001` (D3, `PM-ARCH-2`) and the Guard of `PM-WATCH-TOOL-30`.

## Deliverables

1. **The archive download: bounded, checked against its SHA-256, nothing partial left behind (tests first, R10).**
   - Done when: (a) a fetcher takes a source URL, the expected SHA-256, a size bound and a time bound, downloads over `https` through `de.cuioss:cui-http`'s client (TLS 1.2+, HTTPS-only redirects, the validated URL pipeline of `de.cuioss.http.security`), hashes while it reads, and returns the bytes' location only when the digest equals the expected one; (b) a digest that differs, a body larger than the size bound, a transfer beyond the time bound, a redirect to a non-HTTPS URL and a connection failure each end with their own typed refusal (`digest_mismatch`, `too_large`, `timed_out`, `redirect_refused`, `unreachable`) and leave nothing behind in the destination directory — the download goes to a temporary file in the intake directory and is moved into place only after the digest check, and a test lists the directory after each refusal; (c) the request carries nothing about the machine (a recording fixture server asserts the request line, the header names and the absence of a body, and the `User-Agent` is the compiled client name and no host fact), and the fetcher has no entry point that runs by itself: it is a plain class called by the operator-act path, and no start-up, plan-run or schedule code references it (an ArchUnit rule over the callers, with the matched control that the intake's own caller is allowed). The download of an archive whose source needs no credential and one whose host has a credential entry are both covered in deliverable 3.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
2. **The lookup of a newer release of an item's source on `kit check` (tests first, R10).**
   - Done when: (a) the lookup takes the item's source and its recorded pin and returns what `kit check` reports, read-only: a newer release or none, with the age of the recorded pin; it makes one request to the source's host and nothing else, sends nothing beyond the request, and writes nothing; (b) a failed lookup is `unreachable` or `malformed_response`, never "no newer release" (ADR-019: a lookup that did not happen is not a finding that nothing is newer); (c) the credential rule of deliverable 3 applies unchanged. The verify-first of this deliverable decides which sources the lookup serves: `kits/01-items-and-registry.adoc#kit-registry` (*Check*) speaks of "a newer commit or release"; the lookup of a commit of a git source is a bounded operation of kind `git` and is the providers epic's, so this deliverable serves the release of an archive or release-asset source only and names in its progress note what it left to the providers epic. If the specification names no release lookup at the verify-first, the deliverable shrinks to the allow-list entry of deliverable 3 and says so.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
3. **The credential of the source's origin, and the kit's destination classes on the allow-list of the outbound-call guard (tests first, R10).**
   - Done when: (a) a request to a host with a credential entry carries that entry's credential and a request to a host without one carries none, and no request carries the credential of another origin, shown with a fixture source whose host has an entry and the same source on a host without one, and with a redirect from the entry's host to another host (the credential is dropped at the cross-origin hop, `Authorization` stripped); (b) `OutboundCallsArchTest.DESTINATION_CLASSES` gains exactly the kit's destination classes — one entry per class, each with the sentence of `credentials-and-enrolment/03-audit-and-outbound-https.adoc#kit-fetches` and `#closed-outbound-list` it implements — and nothing else new (the Guard of `PM-WATCH-TOOL-30`: the allow-list is joined, never widened); the matched control is a class that uses the `cui-http` client and is on no entry, which rule B still refuses, and a test that the exemption map did not grow; (c) the developer guide `runtime-guard.adoc` lists the new classes with their sentences and the ADR records the decision that the fetcher classes are destination classes of the closed list and not a new exemption.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-http, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The integration guard of `PM-WATCH-TOOL-30` for the archive source, with a recording fixture server (tests first, R10).**
   - Done when: an integration test against a recording fixture archive server (`@EnableMockWebServer`, `@MockResponseConfig` or `@ModuleDispatcher`, an injected `URIBuilder`, no hand-written dispatcher) shows: the fetch of an archive at its pin makes the one request to the source's host and nothing else; the lookup makes only the lookup; a start of the runtime, a plan run and a project onboarding without a kit act make no request (the fixture sees none); an archive whose SHA-256 differs and a fetch beyond its bound each end `refused` with nothing written; a local directory and a checkout path are read in place without a request (matched control — these are read by the intake, so the test calls the fetcher's front door with a local source and the fixture sees none). The git half of the Guard (a recording fixture git host) belongs to the providers epic and is named as such in the status line of the watch item, which this plan updates for the archive half only.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java:junit-integration, pm-dev-java-cui:cui-http-testing, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: module-tester
5. **The server's flag on an absolute address in a skill's text, level 2 of the intake (tests first, R10; `PM-WATCH-TOOL-31`).**
   - Done when: (a) a pure scan takes a skill's cleaned files (path to text) and returns, per file, the spans (offset, length, matched text, reason `absolute_url`) of every absolute address, that is a scheme followed by `://`, written bare in prose or inside inline code, a fenced block of any language (`text` included) or a supporting file; it returns spans and decides nothing else, so a link to such an address, which level 1 refuses, is not its concern; (b) a verdict function takes the screener's verdict and the scan's spans and returns `suspicious` for a `clean` verdict with at least one span and for a verdict that is already `suspicious`, and `clean` only for a `clean` verdict without a span; the flag is computed from the cleaned text on every call and never from a cached verdict, and the spans are returned beside the screener's spans, never merged into them; (c) the guard of `PM-WATCH-TOOL-31` uses a screener stub that returns `clean` and shows each of: the address in prose, in inline code, in a fenced block of language `text` and in a supporting file, each making the skill `suspicious`; the same items with a cached `clean` verdict still `suspicious`; and the matched twins without the address `clean` with no span; (d) the scan is a plain `pm-runtime` class with no caller until the intake driver exists, and the landing says so (the lesson of closure M2): the route of `kit-intake.screen` (a `clean` verdict with a flag span goes to `kit-intake.suspicious`) is unit text of plan-marshall-mcp, owed outside with item 18 (R24), and the status line of `PM-WATCH-TOOL-31` names what this plan built and what is owed. The verify-first decides whether the scan is a text scan or a use of the `commonmark` tree of `IngestionValidator` (`:73` builds its parser without the autolink extension, so a bare address stays plain text and only a `Link` node is checked, `:117`); the deliverable says which and why in its progress note.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer

## Standing Constraints

- Out of scope and owed: the git fetch of a pin and its destination class (the providers epic, `pm-mcp-core-providers`, native git transport); the intake driver that calls the fetcher, the `kit add`, `kit update` and `kit check` acts and their screens (the assembly and the clients); the registry stores the fetched item is recorded in. Owed outside (R24): the intake's call states and units (item 18), including the route of `kit-intake.screen` that sends a `clean` verdict with a flag span to `kit-intake.suspicious`; the `kit-item` corpus items with the dropper shapes (plan-marshall-mcp `test/model/verification/`).
- Where the credential entry is read: the plan reads `runtime.credentials` and adds no new store; a credential is never logged, never in an exception message and never in the refusal types.
- `pm-core` stays free of `cui-http` (a build rule); the fetcher is a `pm-runtime` class.
- The allow-list is joined by name: each entry is a fully qualified class name; a rename of a class without its entry fails the guard, which is the intended coupling.
- Documentation (R11): developer guide and ADR numbers read at outline and renumbered against `origin/main` before finalize. Log records (R12): a new `LogRecord` goes to `RuntimeLogMessages` with the listing regenerated and each asserted by its constant.
- No dependency or plugin is added; `pom.xml` is not edited; no new hand-written test double; every assertion carries a message of 20 to 60 characters; test data come from `cui-test-generator`, a literal only where it is the contract (a digest of a fixture archive, a spec sentence).
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` runs and per-module `pm-runtime` runs, `verify -Pcoverage`, `verify -Pintegration-tests -pl pm-runtime -am`.
- Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is `0`, or each remaining finding's key is selected for dismissal by the operator and transmitted with `sonar_rest transition`; `unknown` for a failed read, never `0`.

## Claim Labels

- OBSERVED: the allow-list names three destination classes — `EndpointClient`, `HuggingFaceSourceRepository`, `LfsBatchClient` — read at `pm-runtime/src/test/java/de/planmarshall/runtime/guard/OutboundCallsArchTest.java:165-176` at `186abed6b`
  - verdict: contradicted | checked_at: 8ca532125a5201e2ac84d15cfeb26609d1890b9e | by: pm-mcp-core-kit/analyze | rescoped: yes | evidence: True at 186abed6b but not at the merge parent: the allow-list there is EndpointClient and SpeechProviderClient, HuggingFaceSourceRepository and LfsBatchClient are gone. The Done-when (one entry per kit class, nothing else new) still holds.
- OBSERVED: no kit class exists in `pm-*/src/main` — read by a search for `kit` over `pm-*/src/main/java` at `186abed6b` (three unrelated hits only: `WorkflowStatus`, `WorkflowStatusCodec`, `LoopBackBudget`)
  - verdict: corroborated | checked_at: 8ca532125a5201e2ac84d15cfeb26609d1890b9e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: No kit intake, fetch or credential code and no runtime.kit package at the merge parent; literally KitDeclaration in pm-core domain and Javadoc mentions exist, so the three-hit count is stale, the substance holds.
- OBSERVED: the spec sentences are `credentials-and-enrolment/03-audit-and-outbound-https.adoc#kit-fetches` (`:46`) and `#closed-outbound-list`, and the Guard text is `doc/implementation-watch/kits.adoc` § `PM-WATCH-TOOL-30` (`:55-72`)
  - verdict: corroborated | checked_at: 8ca532125a5201e2ac84d15cfeb26609d1890b9e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: kit-fetches and closed-outbound-list anchors exist at the parent; the PM-WATCH-TOOL-30 text sits at kits.adoc:78 not :55-72 (line anchor drifted, substance present).
- HYPOTHESIS: the credential entry of a host is readable through a type of `runtime.credentials` by the host name — confirm/refute at `pm-runtime/src/main/java/de/planmarshall/runtime/credentials/` § the lookup by origin (verify-at-outline)
  - verdict: contradicted | checked_at: 8ca532125a5201e2ac84d15cfeb26609d1890b9e | by: pm-mcp-core-kit/analyze | rescoped: yes | evidence: SecretStore.get takes a CredentialAccount(project,key); runtime.credentials has no host or origin lookup. The plan added SourceCredential.Entry(origin, account) and refuted the hypothesis itself.
- HYPOTHESIS: the existing `HuggingFaceSourceRepository` and `LfsBatchClient` are the pattern for a bounded download over `cui-http` and a candidate to share a helper with the fetcher — confirm/refute at `pm-runtime/src/main/java/de/planmarshall/runtime/corpus/HuggingFaceSourceRepository.java` § its download and its bounds (verify-at-outline)
  - verdict: contradicted | checked_at: 8ca532125a5201e2ac84d15cfeb26609d1890b9e | by: pm-mcp-core-kit/analyze | rescoped: yes | evidence: HuggingFaceSourceRepository, LfsBatchClient and the runtime corpus package are absent at the merge parent; the plan refuted the hypothesis itself.
- HYPOTHESIS: the specification names a release lookup for archive sources and no more — confirm/refute at `doc/specification/kits/01-items-and-registry.adoc` § `kit-registry` (*Check*) and `doc/specification/credentials-and-enrolment/03-audit-and-outbound-https.adoc` § `kit-fetches` (verify-at-outline)
  - verdict: contradicted | checked_at: 8ca532125a5201e2ac84d15cfeb26609d1890b9e | by: pm-mcp-core-kit/analyze | rescoped: no | evidence: The registry spec says a newer commit or release and lists only an archive with its SHA-256 as source form; it names no release URL, no release-asset source form and no release document format. The plan's limit to archive or release-asset and ReleaseLookup's latest_release JSON document are its own reading, not the spec's.
- OBSERVED: `IngestionValidator.java:73` builds its `commonmark` parser without the autolink extension (`Parser.builder().build()`) and `checkLink` (`:117`) checks only a `Link` node, at `origin/main` `dfb8d5d5f`; no Java source mentions `kit-intake` or `absolute_url`
  - verdict: corroborated | checked_at: 8ca532125a5201e2ac84d15cfeb26609d1890b9e | by: pm-mcp-core-kit/analyze | rescoped: n/a | evidence: IngestionValidator.java:73 builds Parser.builder().build() with no autolink extension and checkLink is at :117, confirmed at the merge parent; the text scan was the right outcome.
- HYPOTHESIS: the scan reads the cleaned text of a skill's files, which level 1 of the intake produces; the type that holds them does not exist yet — confirm/refute at `doc/specification/kits/02-intake.adoc` § `kit-intake` (*Level 1*, *Level 2*) and fix the scan's input type there (verify-at-outline)
  - verdict: contradicted | checked_at: 8ca532125a5201e2ac84d15cfeb26609d1890b9e | by: pm-mcp-core-kit/analyze | rescoped: yes | evidence: The spec fixes no cleaned-text type: 07-untrusted-text-screening.adoc:93 only says the level-1-cleaned files of one skill, and IngestionValidator.validate returns a Report with no cleaned text. The plan fixed the scan input as a path-to-text map itself.
- Verify-first clause: the archive's pin form (a URL plus an expected SHA-256) is the source record of `kits/02-intake.adoc#kit-intake` and `store-schemas/12-machine-stores.adoc#kit-registry`; read both before fixing the fetcher's signature.

## Expected Surface

- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/ArchiveFetcher.java` (new package `runtime.kit`)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/ArchiveFetchRefusal.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/ReleaseLookup.java` (new)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/SourceCredential.java` (new; the origin rule over `runtime.credentials`)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/package-info.java` (new)
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `pm-runtime/src/test/java/de/planmarshall/runtime/guard/OutboundCallsArchTest.java` [append]
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/kit/` (new; one test class per type)
- HYPOTHESIS: `pm-runtime/src/it/java/de/planmarshall/runtime/kit/KitFetchIT.java` (new; the integration layout decided at the verify-first)
- OBSERVED: `pm-runtime/doc/developer/runtime-guard.adoc` [append]
- HYPOTHESIS: `pm-runtime/doc/developer/runtime-kit.adoc` (new)
- HYPOTHESIS: `pm-runtime/doc/adr/runtime-guard/NNN-the-kit-fetchers-are-destination-classes.adoc` (new; number at outline, R11)
- OBSERVED: `doc/implementation-watch/kits.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `doc/plans/README.adoc` [append]
- HYPOTHESIS: `doc/plans/owed-outside.adoc` [append]
- OBSERVED: `doc/log-messages/pm-runtime.adoc` (regenerated by the holder test, R12)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/AbsoluteAddressScan.java` (new; deliverable 5)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/kit/IntakeVerdict.java` (new; deliverable 5)

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic (R23): none for the start.
- Overlaps with: PLAN-CL-74 (closure, staged) adds the speech provider client to the same `DESTINATION_CLASSES` list and edits `OutboundCallsArchTest.java` and `runtime-guard.adoc`; an append on both sides, so the weight is half a file each.
- Adjacent to: the providers epic's native git transport and its destination class (not touched); `HuggingFaceSourceRepository` and `LfsBatchClient` (read as the pattern).

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-03-kit-fetches.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
