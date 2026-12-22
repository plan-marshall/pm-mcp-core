# PLAN-CL-61: Source intake of documents, an epic's sources in its ledger, entries addressed like plans, loopback only

epic: pm-mcp-core-closure
workstream: WS-10-start-sources-units-lessons-grants
lane: runbook
runner: land-spec
package: start-source-intake

> Staged plan spec, one shippable unit of work, ready for the `/land-spec` hand-off. Lives at `plans/PLAN-CL-61-source-intake-documents-and-ledger.md` and is queued as one row file, `queue/PLAN-CL-61.json`, in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R16, R19, R20, R22. (R10: every claim is proved by a test that fails first; R13: the `trust` enum of the manifest schema and codec changes in place and the format version stays 1; R16 applies to the listing and the move in `pm-runtime`.)

Plan parameters:

- R06 developer documentation: `pm-runtime/doc/developer/runtime-entry.adoc`, `pm-core/doc/developer/core-store.adoc`; a documents-intake guide in `pm-runtime/doc/developer/` (new file) and ADRs in `pm-runtime/doc/adr/runtime-entry/` and `pm-core/doc/adr/core-store/`.
- **Read the skills first (R20).** `java-core`, `java-null-safety`, `java-security`, `javadoc`, `junit-core` and `cui-testing`; say in the first progress note which you read.

## Objective

Build the second half of the intake of the sources of a start: documents taken into the source directory by copy or move (and documents marked written by others, recorded `third_party`), an epic's sources in its git-tracked ledger so that adoption and every decomposition read them, the entry addressed like a plan or an epic, and the loopback-only restriction of the file listing, a move and documents outside the checkout. Only framework-free logic is built; the routes are owed to plan-marshall-mcp.

## Provenance

- Old `PLAN-V2-296` D1 (documents copy or move) = deliverable 1; `by_others` and the trust `third_party` (the carried item of old 133, package T7) are folded into deliverable 1.
- Old D2 and D3 (the epic-ledger part of the source directory, an epic's sources in its ledger): D3 was a duplicate of D2 and is merged into deliverable 2.
- Old D4 (entries addressed like plans and epics) = deliverable 3, logic only; the routes are owed outside.
- Old D5 (loopback only) = deliverable 4.
- Package `start-source-intake` T4, T6, T7, T12 (logic), T13; T3 is shipped.
- Owner-register Wa89: closed together with PLAN-CL-60 (see there).
- Short landing `git.land-removal` of the move: its request, a `pm-core` value, is built in deliverable 1 and handed to the short-landing family `PLAN-CL-82` builds (`git.land-removal`, `git.land-unit`, `git.land-setup`); the unit text stays owed to `plan-marshall-mcp` (see Standing Constraints).

## Deliverables

1. **Documents, copy or move, and documents written by others (package T6, T7).** The logic of `source-documents`: the pick (files or one directory of the checkout or of the home directory; `by_others`, default `false`), the check of each file (a regular file, readable, within the compiled bounds of size and count, no link followed out of a chosen directory; refusals `not_found`, `not_readable`, `too_large`, `outside_allowed`), the copy or move into `sources/documents/<n>/` with each file's origin, size and SHA-256, and the mode from the machine key `sources.documents_mode` (`copy`, `move`, `ask`; with `ask` the answer _always_ writes the machine's value, _copy_ preselected). A move deletes a file outside git where it was; whether a file is tracked is asked through a `pm-core` port this deliverable declares ("is this path tracked", name at outline; EasyMock in the tests; its git adapter is owed outside this plan and reported so); for a file git tracks it builds the request for the removal short landing (`git.land-removal`, built by `PLAN-CL-82`) as a `pm-core` value that `PLAN-CL-82`'s `ShortLanding` accepts and deletes no tracked file itself: under every landing in force, `landing.files` included, the deletion of a tracked moved document is `PLAN-CL-82`'s prepare (in the primary checkout under `landing.files`, left uncommitted there; in the short-lived worktree otherwise). `pm-runtime` never reaches `pm-workflow`: the request is handed over as that value, and the assembly passes it to `ShortLanding`. A source marked `by_others` is recorded with the trust `third_party` (a new value of `SourceManifest.Trust`, with its codec and schema member), never screened, and counts its plan as one that read third-party content. Done when: each refusal code is returned for its fixture and nothing is written (fails at `820d9a5c`: no documents logic exists); `ask` with _always_ stores the machine's value and a stored `copy` or `move` skips the wait; a move removes the original outside git and, for a path the tracked-path port reports tracked (EasyMock), builds the removal request value for the landing; a source marked `by_others` is recorded `third_party` and the unmarked control `trusted` (the manifest and its codec round-trip the new value); the manifest verifies size and digest of every stored file.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **An epic's sources in its ledger (package T3 epic part, T4).** `PendingEntryCreation` no longer refuses an epic target: the entry's source directory is copied, verified against the manifest, into the epic's ledger (`epics/<epic_id>/sources/` of the shared epic worktree, the path the specification names `.marshall/epics/<epic_id>/sources/`; the ledger directory is taken from `PLAN-CL-84`'s `EpicLedgerResolver`, which this plan reaches through `PLAN-CL-82`, never from a path rule of its own), the epic header lists the sources with kind, reference and digest (`EpicHeader.sources`), and a reader gives adoption and every decomposition the sources from the ledger. Done when: an entry whose target is an epic creates the ledger copy and the header's source list, and the copy of every file verifies against the manifest (fails at `820d9a5c`: `PendingEntryCreation.java:128` refuses an epic target); the copy lands in the directory `EpicLedgerResolver` answers inside the worktree and no file of it appears under the primary checkout's `.marshall/epics/`; a file the manifest does not name or a link in the source directory refuses the move as for a plan; the reader returns the same sources after a restart; the plan target keeps working (preservation holds at `820d9a5c`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The entry addressed like a plan or an epic (package T12, logic).** An entry is created under its project with the kind `plan` or `epic` and addressed at the top level by its id, with its events at its own address; the `POST /api/v1/entries` form is gone from the contract the engine serves. Verify-first: the store (`PendingEntryStore.create`, kind in `PendingEntryRecord`) and the resolver (`AddressResolution.BOOTSTRAP_PLAN`, `BOOTSTRAP_EPIC`) already exist; the outline settles what logic remains, builds exactly that with its tests, and reports a part that is only a route as owed. Done when: an entry created under project A is listed and resolved under A only and by id at the top level (a test per kind, holds at `820d9a5c` for the parts already shipped and fails for the gap the outline names); an id of another project's entry does not resolve under project A.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
4. **Loopback only (package T13).** The listing of files, a move, and documents outside the checkout are admitted only from the terminal client and from a browser on the loopback listener, never from a device on the network. Done when: each of the three acts is refused from a network device and admitted from the terminal client and from the loopback listener (fails at `820d9a5c`: no admission class exists in `pm-runtime`), with the matched control that every other documents act (inside the checkout, copy) is admitted from a network device.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-security, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: security-expert
5. **The write order of `start.create-scope` and its recovery (moved from PLAN-CL-82 deliverable 3, which did not build it; tests first, R10, R14).** At `0b71cd46a` only the ports `CaptureRefPort` and `ReferencesCreatePort` (`core.spi`, no implementation, no caller), the proposed ADR `workflow-start/001` and `workflow-start.adoc` exist. (a) Verify first: read the `start.create-scope` entry of Store Schemas § Writes Outside the Scope, State Catalogue § Starting from the Clients, `PendingEntryCreation.move` and `finish`, `OrderedWrite`, `CrossScopeReconciler`, `CrossScopeReconciliationStep` (the reconcilers are given and none is implemented), `LessonStore.claim` (its shipped refusals `RETIRED`, `CLAIMED`, a resolution that is not `Found`), `EpicQueueStore` (`PLAN-CL-05`), the re-checks and the `overrides.json` base-branch write of `PLAN-CL-59`, the `references.json` factory of `PLAN-CL-87` deliverable 4, the snapshot and capture-ref operations of `PLAN-PV-09` deliverable 4, `ReportSink` of `PLAN-CL-20`, and the end of a claim of `PLAN-CL-60`; say in the note which have landed. (b) `CreateScopeSequence` runs the order as an `OrderedWrite`: `PLAN-CL-59` deliverable 1's re-checks first (refuse before any write; they run the `LifecycleGate` call `PLAN-CL-13` wires into `StartGate`, so this sequence calls no gate of its own), then the new scope (authoritative), whose create targets include the entry's source directory and transcript moved into it by the shipped `PendingEntryCreation.move` (sources, `copyChat` and the other stores of the entry, called as it is; no separate step and no crash window between them), and two further create targets called through ports: `PLAN-CL-59` deliverable 3's base-branch write into `overrides.json` for a `pr` start (I14; `PLAN-CL-59` is a hard edge), and `PLAN-CL-87` deliverable 4's `references.json` factory, which takes `captured_changes` and, for a `local_changes` plan, derives `declared_files` from it (E-2; `PLAN-CL-87` is not an edge); then, for a plan from `local_changes`, the capture ref `refs/pm-mcp/captures/<plan_id>` written at the recorded `captured_changes.snapshot_sha`, which this sequence takes as a value, through a git port (`pm-core`, EasyMock in the tests; its adapter wired by the assembly over `PLAN-PV-09` deliverable 4's capture-ref write; the snapshot commit itself is not made here: `snapshot_sha` arrives recorded in `captured_changes`, and the snapshot operation is `PLAN-PV-09` deliverable 4's; G-7), then, for an entry that came from an epic row, the epic queue row set `running` with `started_at` under the epic lock, then the lesson claim of a lesson-sourced start through the shipped `LessonStore.claim` and its refusals as they are (no refusal state is added; a refusal at this step is recorded, never overridden), then the entry's deletion. After the transaction committed and outside it, the sequence writes the operator report `plan.started` through `PLAN-CL-20`'s `ReportSink` (runtime-model `:454`), consumed as a port (EasyMock; no edge; landed as `core.service.ReportSink`). Three `CrossScopeReconciler`s derive the later writes from the scope after a crash, each with the predicate of Store Schemas § Writes Outside the Scope exactly: `CaptureRefReconciler` (a non-terminal `local_changes` plan whose capture ref is missing gets it re-created at its `snapshot_sha`), `EpicRowStartedReconciler` (a plan with `origin.epic_id` whose epic queue row is still unstarted, `started_at: null`, gets the row set `running` with the plan's creation instant as `started_at`; it is the single owner of the start-crash epic-row recovery, `PLAN-CL-12` builds none) and `LessonClaimReconciler` (a non-terminal plan created from a lesson whose lesson is unclaimed claims it; a lesson claimed by another plan is left and recorded, never taken); a terminal plan is never reconciled; each applies a write only where the derived store does not show it and reports it as `Reconciliation`. The recovery of the entry's deletion (a pending entry directory whose plan exists) is owed to the assembly's `start.create-scope` (ADR `core-store/086`, `PM-WATCH-STORE-42`): this deliverable builds no entry reconciler, and a stop before the deletion leaves the entry, whose repeated creation the shipped create targets refuse. Tests: a stop after each write (`OrderedWrite`'s hook) with the startup reconciliation then yielding the same end state as an uninterrupted run for every window the three reconcilers derive, and, for the window before the entry's deletion, the entry left and a repeated creation refused (the owed recovery named); the capture ref of a `local_changes` plan restored at its `snapshot_sha` by `CaptureRefReconciler` (EasyMock on the git port) and not restored for a terminal plan; a row with `started_at` set left alone; the base branch of a `pr` start in `overrides.json` and the `references.json` record (EasyMock on the factory port) after creation; one `plan.started` report after the commit and none after a refusal (EasyMock on `ReportSink`); a lesson claimed elsewhere not taken; two reconciliations in a row changing nothing the second time; each fails at `0b71cd46a` (no class exists). The unit's own record `mcp/status.json` and the primitive registration are owed outside. (c) Statements: ADR `workflow-start/001` goes from proposed to accepted with what was built, `workflow-start.adoc` describes the built sequence, the Traceability rows say what is built, and `doc/plans/owed-outside.adoc` names the assembly's part (the capture-ref adapter, the `references.json` create adapter, the recovery of the entry's deletion, the registration of `start.create-scope`, the unit's `mcp/status.json`).
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java-cui:cui-logging, pm-documents:ref-asciidoc
   - Persona: implementer

Done when: (deliverable 5) a stop after each write the three reconcilers derive ends, after the startup reconciliation, in the end state of an uninterrupted run (the capture ref at its `snapshot_sha`, the epic row and the lesson claim included), and a second reconciliation changes nothing; a terminal plan is never reconciled; a row with `started_at` set and a lesson claimed by another plan are left alone; the window before the entry's deletion leaves the entry, a repeated creation is refused, and its recovery is in `owed-outside.adoc`; `plan.started` is written once after the commit and never after a refusal; every test fails at `0b71cd46a`, where none of the four classes exists; ADR `workflow-start/001` no longer says proposed.

Documentation inside the deliverables (R06): the developer guides named above, one ADR per decision taken (the third_party trust value; the epic ledger copy path), the Traceability rows (PM-WF-10, PM-SEC-1), the package file `start-source-intake.adoc` trimmed of what is built, the index row, a spec condense of the implemented sections.

Build and Sonar: `verify -Ppre-commit` (its rewrites reviewed, a foreign rewrite in its own commit), `verify -Pcoverage` per module and the integration tests of `pm-core` and `pm-runtime`. The builds of the gates run as `land-spec` says (Builds, Gates 1), the full `verify` at the head included and with no `--timeout`; targeted `-Dtest` and per-module runs serve the work between the gates and replace none. With the build server down a build runs in-process: one that outlasts the 600 s Bash bound is started in the background and its log read to the end. The Sonar open-finding read at the head is `0` or every remaining key is selected for dismissal by the operator (`unknown` for a failed read, never `0`).

## Standing Constraints

- **Runner (operator, 2026-12-22): the project skill `land-spec`** (`.claude/skills/land-spec/SKILL.md`), started by the operator on Fable; it replaces the runbook lane for this plan. "The lane" in this spec means that run, "the first progress note" its progress file, and "at outline" or "at refine" before the code that builds on the point is written. "One pull request" holds unless the 100-file limit of `land-spec` (Setup 1) forces a split. No deliverable is left out: where a "Done when" cannot be met as written, the run asks the operator before the merge; "reported as not built" applies only after the operator's answer.
- Out of scope: fetch, screening, fail closed, the lesson end, the instruction-file flag (PLAN-CL-60); the source stores (PLAN-CL-59); the grants (PLAN-CL-69, which appends the entry's `grants.jsonl` to the move of deliverable 2).
- **Owed outside (plan-marshall-mcp):** `source-documents.pmwf` and its states; the unit text of the `git-land-removal` short landing (its logic is `PLAN-CL-82`'s); the git adapter of the tracked-path port and the hand-over of the removal request value to `ShortLanding`; the `/api/v1/projects/{project_id}/entries` and `/api/v1/entries/{entry_id}` routes and the file-listing route; the machine-settings link of `documents_mode`. **Owed outside (plan-marshall-documentation):** none.
- Orchestrator (2026-12-22, PLAN-CL-82 landing, `landings/PLAN-CL-82.md`): deliverable 5 is PLAN-CL-82 deliverable 3, moved whole; it sits here because deliverable 2 changes `PendingEntryCreation`, which the sequence calls. The decisions that bind it, from PLAN-CL-82's spec: the capture ref is written between the scope and the epic row through a git port (I14); `EpicRowStartedReconciler` is the single owner of the start-crash row recovery (B-1); the shipped refusals of `LessonStore.claim` are called as they are (G-4); the reconcilers' predicates are the specification's (row with `started_at` null; capture ref and lesson claim for a non-terminal plan only); the entry's deletion is recovered by the assembly (ADR `core-store/086`, G-5); `plan.started` goes through `ReportSink` after the commit (G-6); `snapshot_sha` arrives as a value (G-7); the `references.json` factory is called through a port (E-2); the sequence calls no `LifecycleGate` of its own (B-12).
- Operator decisions still owed (R07): none. The short-landing family (`git.land-removal`, `git.land-unit`, `git.land-setup`) is built by `PLAN-CL-82` (Orchestrator (2026-12-11, grilling pass)); deliverable 1 builds the request only.
- Orchestrator (2026-12-11, grilling pass 3, G-8, ~75 %): the removal request is a `pm-core` value that `PLAN-CL-82`'s `ShortLanding` accepts; this plan declares a `pm-core` port "is this path tracked" (EasyMock-tested; the adapter owed outside). No reach from `pm-runtime` into `pm-workflow`. The value's type is declared in `pm-core` by whichever of `PLAN-CL-82` and this plan lands first (`PLAN-CL-82` lands first by the edge and declares it; if it did not, this plan declares it and reports `ShortLanding`'s acceptance owed).
- Operator (2026-12-11, grilling pass 2, H18): `PLAN-CL-40` is dropped from the dependency line; the old spec gave no reason for the edge and this spec states no use of it.
- Orchestrator (2026-12-11, grilling pass 4, G-15, ~75 %): deliverable 2 takes the epic's ledger directory from `PLAN-CL-84`'s `EpicLedgerResolver` (reached through the edge to `PLAN-CL-82`, which builds on `PLAN-CL-84`) and proves by a test that no copy lands in the primary checkout.
- Orchestrator (2026-12-11, grilling pass 4, G-2, ~75 %): the deletion of a tracked moved document is `PLAN-CL-82`'s prepare under every landing in force (under `landing.files` in the primary checkout, left uncommitted); deliverable 1 builds the request value only.
- ADR rule (R11): the next free number of the directory at outline time.
- `.schema.json` stays byte-stable except for the `trust` enum of the manifest (deliverable 1) and the parity test for it; no dependency or plugin is added.
- `pm-runtime` opens no connection: the listing and the move are file operations; the loopback admission is a decision over the listener's identity, not a socket.

## Claim Labels

- OBSERVED: `DocumentsMode` and the machine key exist (`pm-runtime/.../config/DocumentsMode.java`; `machine-config.schema.json:172`); no `source-documents`, `by_others` or `git.land-removal` exists in main code at `820d9a5c` (`git.land-removal` is `PLAN-CL-82`'s).
- OBSERVED: `SourceManifest.Trust` has `TRUSTED` and `UNTRUSTED` only (`SourceManifest.java:235-239`); the specification adds `third_party` (`doc/specification/filesystem-layout/03-project-store.adoc:188`).
- OBSERVED: `PendingEntryCreation.java:127-131` refuses an epic target; `epic.schema.json:6, 13` and `EpicHeader.java:38, 50` carry `sources`; `EpicHeaderStore` takes an `epics/<epic_id>/` ledger directory (`EpicHeaderStore.java:20-60`).
- OBSERVED: the entry directory, the manifest, the move for a plan and `PendingEntrySchemaParityTest` (not disabled) are shipped.
- OBSERVED: no listing or loopback-admission class exists in `pm-runtime/.../web/` or `.../endpoint/`.
- OBSERVED: `pm-core`'s `core.spi` holds no port that answers whether a path is tracked by git (`pm-core/src/main/java/de/planmarshall/core/spi/` at origin/main); `pm-runtime` may not reach `pm-workflow` (CLAUDE.md § Dependency Rules), so the request crosses as a `pm-core` value.
- VERIFIED at `d9f4aa11` (one commit after `820d9a5c`, only epic header files changed): the epic header record, its store and its schema parity exist; PLAN-CL-05 and PLAN-CL-06 build the queue row and the inbox on them.
- HYPOTHESIS: the epic's ledger directory for sources is a sibling of `epic.json` inside `epics/<epic_id>/`. Verify-first: read `doc/specification/filesystem-layout/03-project-store.adoc#source-directory` and `doc/specification/store-schemas/04-epic-and-change-ledger.adoc` for the exact path; ADR `core-store/095` fixes the store's directory.
- HYPOTHESIS: deliverable 3 has little or no logic left (the engine addresses entries already); if the outline finds none, deliverable 3 is reported not built with that evidence and the plan lands with three.

## Expected Surface

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/SourceManifest.java` — `Trust.THIRD_PARTY`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/SourceManifestCodec.java` — the new wire value
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryCreation.java` — the epic target
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/PendingEntryStore.java` — read
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/EpicHeaderStore.java` — read
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicLedgerResolver.java` — read (`PLAN-CL-84`'s; G-15)
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/EpicHeader.java` — the source list
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicSources.java` (new) — the ledger reader and copy
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/config/DocumentsMode.java` — read
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/spi/` the tracked-path port (new; name at outline) — deliverable 1 (G-8)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/` the removal request value (landed by PLAN-CL-82 as `core.spi.RemovalRequest`; read, filled) — deliverable 1 (G-8)
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/entry/DocumentsIntake.java` (new) — deliverable 1
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/entry/DocumentsCheck.java` (new) — the refusals
- HYPOTHESIS: `pm-runtime/src/main/java/de/planmarshall/runtime/entry/LoopbackOnly.java` (new) — deliverable 4
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/entry/PendingEntryDirectoryReader.java` — deliverable 3 (read, extended if the outline finds a gap)
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/engine/EntityAddressResolver.java` — deliverable 3 (read)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/PendingEntryCreationEpicTest.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/SourceManifestCodecTest.java` — the `third_party` round trip
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/entry/DocumentsIntakeTest.java` (new)
- HYPOTHESIS: `pm-runtime/src/test/java/de/planmarshall/runtime/entry/LoopbackOnlyTest.java` (new)
- OBSERVED: `pm-runtime/doc/developer/runtime-entry.adoc` — documents and loopback sections
- OBSERVED: `pm-core/doc/developer/core-store.adoc` — the epic ledger copy and `third_party`
- OBSERVED: `doc/plans/start-source-intake.adoc` — trimmed
- OBSERVED: `doc/plans/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc` [append]
- OBSERVED: `pm-runtime/src/main/java/de/planmarshall/runtime/log/RuntimeLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-runtime.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/start/CreateScopeSequence.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/start/EpicRowStartedReconciler.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/start/LessonClaimReconciler.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/start/CaptureRefReconciler.java`
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/start/package-info.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/start/CreateScopeSequenceTest.java`
- OBSERVED: `pm-workflow/src/test/java/de/planmarshall/workflow/start/CreateScopeReconcilersTest.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/CaptureRefPort.java`
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/spi/ReferencesCreatePort.java`
- OBSERVED: `pm-workflow/doc/developer/workflow-start.adoc`
- OBSERVED: `pm-workflow/doc/adr/workflow-start/001-create-scope-is-an-ordered-write-completed-by-reconcilers.adoc`
- OBSERVED: `doc/implementation-watch/store-schemas.adoc`
- OBSERVED: `doc/plans/owed-outside.adoc` [append]
- OBSERVED: `pm-workflow/src/main/java/de/planmarshall/workflow/log/WorkflowLogMessages.java` [append]
- OBSERVED: `doc/log-messages/pm-workflow.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-CL-59, PLAN-CL-05, PLAN-CL-82
- Waits outside this epic: none to build. PLAN-V2-03 landed (`d9f4aa11`); re-read the epic header and ledger store at the head of `main`. The unit text of the move's short landing is plan-marshall-mcp's.
- Sequencing: PLAN-CL-82's `ShortLanding` accepts the removal request value deliverable 1 fills (G-8) and performs the deletion of a tracked moved document in its prepare (G-2). Deliverable 2 reads `PLAN-CL-84`'s `EpicLedgerResolver`, landed before this plan through PLAN-CL-82 (G-15). PLAN-CL-69 (access grants) appends the entry's grants to the move of deliverable 2 in `PendingEntryCreation.java` and relies on this plan; land this plan first. PLAN-CL-60 shares `SourceManifest.java` and `doc/plans/start-source-intake.adoc` (both append-style edits).
- Overlap: `PendingEntryCreation.java` with PLAN-CL-69 only; `RuntimeLogMessages.java` with every plan that logs (append).

## Hand-Off Command

```text
/land-spec .plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-61-source-intake-documents-and-ledger.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
