# PLAN-CL-78 landing — the chat's reply as it is written: the turn record and transcript, the reply stream with its masking window, stop and failure, writing on while a proposal is open

epic: pm-mcp-core-closure
workstream: WS-12
pr: #1067

PR #1067, merge commit `8dc2b736e` (squash through the merge queue, 2026-12-18T17:36:21Z). Lane plan id: `rb-cl-78-chat-reply-stream`. Four deliverables, all reported met (`deliverables_done=4` of 4). Review gate re-read: 0 unresolved threads, 0 body findings, `merge_allowed` true (`all_handled`), matching the lane. Sonar is `undecidable` on a merged pull request, so the lane's 0 open findings and gate OK at `6df653215` are not re-verified here.

Analysis: one read-only level-3 leaf over the merge (no build, 48 reads), then the orchestrator re-read `flushMasked` and the credential-label set at the merge, the sink's parameter type, the package row and the package file, and searched `owed-outside.adoc` for the items the landing says it registered. The surface delta was computed against the 26 declared entries.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 turn record, operator message and pages | **shipped** | `ChatTurn` (strict codec: version first, duplicates, unknown and missing members, wrong types, content after the document, unknown enum, null in a required member), `ChatTranscriptStore` (in-process lock plus a sibling file lock and an atomic rename, turn id allocated under the lock), `ChatTranscriptLocation` delegates to `ChatRecordStore.relativeDirectory` (no second table; ten subject rows compared with the record store); no traversal (the file name comes from `ChatId`, the directory from `Subject.id` and `Scope.id`); the pages are a read window over one JSONL file, so there is no page-count bound or rollover race; the new schema is format version 1 with a new pin in `ConfigFileKindPinTest` (no digest rebaselined; R13) |
| D2 reply written into its turn | **shipped; the masking has holes** | the carry-over window holds complete tokens and whitespace, the 64 KiB bound applies to raw and masked text, ANSI is stripped before redaction (so an escape cannot hide a secret). The credential-quote hold and the terminal flush do not mask what they claim to (Layer 3) |
| D3 stop and a failed reply | **shipped; the stop path is thinly tested** | `stop()` asks the port, persists `STOPPED` with the text so far and announces (strict EasyMock with a verify on the exact `StopRequest`); `failed('infeasible'\|'lost')` keeps its text and reason; the `too_long` path asks the port. The post-terminal guard is tested for `too_long` only; the `Refused` path has no test |
| D4 writing on while a proposal is open | **shipped in memory only** | the outcomes of `chat.read-back` and the replaced-proposal conflict; the proposals and the open id live in the object, no turn member holds a proposal, so the spec line "a proposal is a turn of its own after the reply that made it" is unbuilt; `APPLIED`, `REFUSED` and `LAPSED` are never produced; `ChatRoutePrimitive` takes a plain boolean and is not wired to `openProposal()` |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 27 files, four deliverables.
- **Verdict:** layer 1 holds; layer 2 has majors in the package close, the register and the activity bound; layer 3 has two security majors in the masking of the stored reply. 0 blockers.

### Layer 1 — Specified

Every premise holds: PLAN-CL-75's `ChatRecord`, `ChatRecordStore.relativeDirectory` (`:82`) and `PendingEntryStore.chatDirectory` (`:263`) exist; `ActivityEventMapper` and `WorkerActivityPump` exist; `SecretRedactor.redactText` is whole-text only at the base; the Workflow DSL carries the implicit `stop` link and the `cancelled` outcome; the `chat.reply`, `chat.route` and `chat.read-back` states exist. Three citations in the spec are off by one to two lines (`state-catalogue.adoc:141`, `:174`, `:217`); the content matches.

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| the package close is wrong: the row `chat-reply-stream` of `doc/plans/README.adoc:133` is `done` but keeps `link:chat-reply-stream.adoc[...]`, and `doc/plans/chat-reply-stream.adoc` still exists at the merge (re-read: `package file still present`). Project Setup (Planning the Work) requires a `done` row without a link and the package file deleted, the row staying. The same diff also removed `chat-reply-stream (the turns and their ids)` from the chat-context dependency cell, which a `done` row must keep so that a dependency on it still resolves | checked, **refutes (major)** — **placed** (CL-80 D6(b)) |
| the landing says the owed items are recorded "in the PR body / `doc/plans/owed-outside.adoc`"; the file is not in the 27-file diff and a search of it at the merge finds no text for stop durability, the orphaned `streaming` turn, the activity truncation bound or operator-message masking (re-searched). The one chat-reply-stream entry (`:659-662`) pre-exists and lists routes, wiring and registration. Under R08 the register is where they belong | checked, **refutes (major)** — **placed** (CL-80 D6(c)) |
| the spec says the reply is "not cut to the activity's bound", but `ChatReplySink.accept` takes `ActivityEntry` (`core/spi/ChatReplySink.java:35`, re-read), whose text the mapper already cut to 2000 code points (`ActivityEntry.TEXT_BOUND`); `ChatReply` ignores `truncated()`, `attempt` and `seq` and joins the cut pieces (`ChatReply.java:176`), so the remainder of a longer text event is lost and a secret across the cut leaves a prefix glued to the next piece. The lane chose the type that carries the cut and then declared "the activity truncation bound" owed outside: a clause the spec requires, declared owed. The tests build entries with `truncated(false)` only | checked, **refutes (major)** — **placed** (CL-80 D6(a)) |
| `stable.startsWith(emitted)` returns silently on a mismatch (`ChatReply.java:293`): the stream freezes for the rest of the reply with the stored text stale (`Authorization: Bearer ` with a trailing space is masked as `Authorization: [redacted] `, the later value as `Authorization: Bearer [redacted] `; a PEM header released token by token); `ChatReplyTest:126` passes only because `submitted()` replaces the text, its tail deltas are never asserted. A stall, not a leak | checked, minor — **placed** (CL-80 D5(c)) |
| `escapeEnd` treats an ESC that `stripAnsi` does not strip as incomplete for ever (`:391`: `ESC ( B`, `ESC 7`, `ESC c`, a byte of 0x80 or above, an OSC with an inner ESC not followed by a backslash): every later piece is held and the reply can end `too_long` | checked, minor — **placed** (CL-80 D5(d)) |
| `SecretRedactor.isWhiteSpace` is made public as the landing says (a Javadoc-only change); it has no test of its own (`SecretRedactorTest` is untouched); `ChatReply` mixes it with `Character.isWhitespace` (`:353`, `:358`), which is narrower than the redactor's `\s` (U+00A0) | checked, minor — **placed** (CL-80 D5(a)) |
| a crash between the stop and the persist leaves the turn `streaming` for ever (`streamingReply()` has no reader); a failed `forceDirectory` after the rename makes `writeTurns` throw although the file was replaced (`ChatTranscriptStore.java:397`), the in-memory turn stays old and a retry asks the stop port twice | checked, minor — **placed** (CL-80 D6(c), a register row) |
| tests the landing lacks: `accept`, `submitted` and `stop` after `stop()`, after `failed()` and after an answer; the `Refused` path; a non-string or null `text`, content after the document and out-of-order turn ids (`ChatTranscriptStore.java:386`); `ChatTurnCodecTest` uses two `assertAll` blocks of five and seven cases where the project rule asks for `@ParameterizedTest` at three or more | checked — **placed** (CL-80 D6(d)) |
| R10: every cited failing run is a compile failure at the base (no `ChatTurn`, `ChatReply`, `ChatReplyStopPort`, `ChatReadBack`); D2 and D3 share one run id; the hardening commits (masking window, ANSI hold, quote hold) carry no stated red | not_shown_by_reading (the run ids) — **placed** (CL-80 D6(e)) |
| ADR numbers: `core-store/126` and `/127` and `workflow-chat/003` are the next free numbers at the base; ADR `workflow-chat/003` is stale in two places (a compile-time window constant that does not exist; "the held part is never stored") | checked, minor — **placed** (CL-80 D5) |
| `ConfigFileKindPinTest` adds one pin for the new `chat-turn.schema.json` and rebaselines no digest; the two `generated-builder-refusal-exceptions.txt` lines classify `ChatTurn` as `null` although its constructor validates heavily | checked, confirms (the exception is accepted by the build) |

### Layer 3 — Correct

Checked, no defect: the hold never grows without limit (the 64 KiB bound caps the raw text, then the reply ends `too_long`) and never flushes raw text before that; a secret split across chunks is masked because the whole prefix is re-masked each time; ANSI is stripped before redaction, so an escape sequence cannot hide a secret and stripping cannot create an unmasked one (the unstripped-ESC case above is a stall); a multi-byte character cannot be split (pieces are `String`s and the release boundaries are whitespace); CR-only line ends are whitespace in the redactor's set; the transcript location has no traversal and no name derived from free text.

| Defect | File:line (re-read at the merge) | Effect | Severity |
|--------|----------------------------------|--------|----------|
| the terminal flush stores the secret prefix | `ChatReply.java:327` | `flushMasked`, used by `stop()`, `failed()` and `failTooLong()`, stores the whole raw tail, including the held trailing token and an open credential quote; it adds only `redactCutTokenTail`, `redactCutUrlHead` and `redactKeyBlockTail`, so a stop or failure mid-token (or the 64 KiB cut) leaves a prefix of any secret that has a minimum length: a Bearer value under 8 characters, a `key=value` value under 4, a bare `sk-` under 12. `ChatReplyTest:299` pins it with a 300-character token. The ADR claim that the held part is never stored is false for the three terminal paths | **major** — **placed** (CL-80 D5(b)) |
| the credential-quote hold does not mask a multi-line quoted credential | `ChatReply.java:444`, `:72` | the hold only delays the text until the closing quote; `SecretRedactor` masks the first line of a quoted assignment and at most one line end of a quoted flag value, so a credential over two or more line ends (three or more for a flag) has its later lines released unmasked after the quote closes, in the turn and the delta. `ChatReplyTest:187` covers only the one-line-end flag. The hold's `CREDENTIAL_LABELS` is a closed list of fourteen words matched on the whole word, where the redactor matches the label as a word suffix: `client_secret`, `github_token`, `accesstoken`, `authtoken`, `clientsecret` and `otp` are never held. A no-break space between label and quote defeats the hold. The regex behaviour is reasoned from the patterns and was not run | **major** — **placed** (CL-80 D5(a)) |
| the operator's message is stored verbatim | `ChatTranscriptStore.java:107` | the spec does not require masking it ("not interpreted", recorded for audit), but a credential typed by the operator lands in plain text in the transcript; the landing's "owed outside" wording has no register row | info — **placed** (CL-80 D6(c)) |
| cost per piece | `ChatReply.java:255`, `:459` | each piece masks the whole raw text, then the stable prefix again, then rewrites the whole transcript file with an fsync and a directory force; `credentialQuoteStart` does `lastIndexOf('\n')` per quote (quadratic for a long line of quotes); no cap on the transcript size or turn count; every read copies the file twice. Scalability only, not measured | minor — kept here |
| a lone surrogate in worker text may make the Jackson UTF-8 generator refuse the write | `ChatReply.java:176` | `persist` would throw out of `accept()` mid-reply and leave the turn `streaming`; Jackson's behaviour was not confirmed | not shown by reading — kept here |
| dead code | `ChatReply.java:364` | `while (label.startsWith("-"))` cannot run because `replace("-","")` runs on the line above | minor — kept here |
| `LOCKS` grows one entry per path and is never cleared | `ChatTranscriptLocation.java:60` | the same as the record store | info — kept here |

### Surface delta: undeclared files

27 files merged against 26 declared entries: 8 undeclared, 7 declared and untouched. Undeclared: `core/spi/ChatReplySink.java` and `ChatReplyStopPort.java` (the real spi files; the landing names the stop port only), ADRs `core-store/126`, `/127` and `workflow-chat/003`, `ConfigFileKindPinTest` (the new pin), and two `generated-builder-refusal-exceptions.txt` entries. Declared and untouched: `pm-core.adoc`, `pm-workflow.adoc`, `CoreLogMessages`, `WorkflowLogMessages` and `pom.xml` (nothing needed: no log record was added and the reply text is never logged), `SecretRedactorTest` (see above) and `chat-reply-stream.adoc` (which had to be deleted).

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| `@Builder` at 4+ components; `Optional` as a return only; `@UtilityClass`; `@NullMarked` package-info; no pom change; no shim; no logging of the reply text | conforms | `ChatTurn` (11), `ChatTurn.Ref` (4) and `ChatReadBack.Proposal` (4) carry `@Builder`; `ChatTurnCodec` is a `@UtilityClass`; `pm-workflow` imports `core` only |
| generators; a literal only as the contract | partial | `ChatReplyTest` and `ChatTranscriptStoreTest` use arbitrary literals (`alpha `, `please revise`, `hello`, `message N`, `client-1`); ids and tool names come from generators |
| `@ParameterizedTest` at three or more variants | partial | `ChatTurnCodecTest`'s two `assertAll` blocks |
| package close and register (Project Setup, R08) | **violated** | row link and file kept; owed items not registered |
| spec D2(b), "not cut to the activity's bound" | **not met** | see Layer 2 |
| R10 test-first for a behaviour reason | not_shown_by_reading | compile-only reds |
| assertion messages of 20 to 60 characters | not_shown_by_reading | the scanner runs in the build; CI reported green |
| the removed CLAUDE.md rule on generic exceptions | not reported | removed 2026-12-17 |

## Placement of the Leftovers

- PLAN-CL-80 (staged, chat narrative; claims `ChatTurn`, `ChatTurnCodec`, `ChatTurnCodecTest`, Traceability and the README; now 6 deliverables): D5 (the masking: multi-line credentials, the label set, the terminal flush, the frozen stream, the unstripped ESC, the redactor's own gap, the stale ADR) and D6 (the activity bound, the package close, the register rows, the missing tests, the red-first evidence).
- Owed outside, unregistered (CL-80 D6(c)): stop durability and the orphaned `streaming` turn, recovery after a failed directory force, the activity truncation bound, proposal persistence, operator-message masking, the worker-pump and worker-stop wiring in the assembly.
