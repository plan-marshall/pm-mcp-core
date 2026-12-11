# PLAN-CL-05: The epic queue row: its record, codec, store and schema parity

epic: pm-mcp-core-closure
workstream: WS-02-epic-ledger-records
lane: runbook
package: epic-ledger-records (task 1, the queue row)

> Staged plan spec, one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off. Lives at `plans/PLAN-CL-05-epic-queue-row-record-store.md` and is queued as one row file in the epic ledger (lane `runbook`). The orchestrator EMITS the command below and never launches the plan inline. SELF-SUFFICIENT together with the standing rules its First Instruction names; the emitted command carries no brief.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-closure/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with the revision the file states, and repeat the revision and the rule ids in your landing message. **A deliverable you did not build is reported as not built in the landing message and the pull request, never as met. Self-review runs before each pull request, not once at the end of the run.**

Rules that apply to this plan: R01, R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R18, R19, R20. (R10: the schema file, the record and the parity test change in one pull request; R11: ADR numbers are renumbered against `origin/main`; R12: no log record expected; R13: format version 1; R14: the store writes durable files; R20: read `java-core`, `java-null-safety`, `java-lombok`, `javadoc`, `junit-core` and `cui-testing` first and say so.)

## Objective

The epic ledger holds one file per staged plan, `queue/<plan_id>.json`, and nothing reads or writes it yet. This plan builds, on the pattern the header half set (`EpicHeader`, `EpicHeaderCodec`, `EpicHeaderStore`, ADR `core-store/094` to `096`): the immutable record `EpicQueueRow` with every member of `queue-row.schema.json`, its strict codec, the store `EpicQueueStore` that creates and replaces rows under the epic lock, and the parity test that pins record and codec to the schema file. It cuts no status: it builds the statuses the specification and the schema name at the head of `main` and reports the cut of 2026-10-29 as unlocated (Standing Constraints). It also gives the header store its one read-modify-write, `EpicHeaderStore.update(...)`, which PLAN-CL-08 and PLAN-CL-10 consume. It builds no consumer behaviour: no transition table, no mapping of plan outcomes, no admission.

## Provenance

- Old `PLAN-V2-291 D1` (record and codec) — deliverable 1.
- Old `PLAN-V2-291 D2` (the queue store) — deliverable 2, re-grounded on ADR `core-store/095`: the store writes through `AtomicStoreFile` under the epic lock, as the header store does, not through a bespoke exclusive create.
- Old `PLAN-V2-291 D3` (parity test and the status cut) — deliverable 3, without the cut (the delegated decision of 2026-12-10: the cut is reported as unlocated).
- Old `PLAN-V2-291 D4` (documentation and bookkeeping) — folded into deliverables 1 to 3 (R06): each carries the guide section, the ADR, the condensed specification text and the Traceability lines of what it builds.
- Package `epic-ledger-records` task 1 (the queue row) — this plan; tasks 2 and 3 are PLAN-CL-06.
- Old `PLAN-V2-03` (the header half, the package file and the guide section) landed (`d9f4aa11`, #847); re-read at the head of `main`. This plan builds on it and waits on nothing. Its landing carry is deliverable 4.
- Owed outside: none. What consumers write into a row (the status transitions, `held`, `prerequisites`, `declared_surface`, `intake`, `disposition`) is PLAN-CL-07 to PLAN-CL-12 and PLAN-CL-14 to PLAN-CL-17.

## Deliverables

1. **The queue row record and its codec (tests first, R10).** `EpicQueueRow` (`core.store`, `@Builder`, a record of 14 required and three optional members) holds every member of `queue-row.schema.json` in the schema's order, after this deliverable adds `position` to the schema: `format_version` (1), `plan_id` (`^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$`), `ordinal` (a string of 1 to 64, display only, never addressed), `position` (new: a required integer; the store's `create` assigns it, one past the greatest `position` of the epic, under the epic lock, and the caller never passes it; its uniqueness within the epic is a read-side invariant, not a write-side refusal; the specification's _Staging Order_), `workstream_id` (nullable), `status`, `held` (null or `reason` `^[a-z][a-z0-9_]*$` and `at`), `prerequisites` (unique plan ids), `declared_surface` (`paths`, `modules`, non-empty strings), `spec_section`, `done_when` (10 to 300), `staged_at`, `started_at` (nullable), `updated_at`, and the optional `intake`, `follow_up` and `disposition`. `regrounded_at_sha` and `reground_verdict` are NOT members: the schema has neither and `additionalProperties: false` refuses them. `origin` is absent from the schema at the head and is not built here: PLAN-CL-79 adds it (grilling pass 4, A-7). `EpicQueueRowCodec` follows `EpicHeaderCodec`: public `MEMBERS` and `REQUIRED` in schema order, strict reading through `StrictJson` (a first check of `format_version`, an unknown or duplicate member, a value out of its bound, a malformed instant, each refused with the member named), a writer in schema order with `null` for an unset nullable member. The status enum, its partition (`live`, `terminal.shipped`, `terminal.closed_unshipped`) and the one derived fact the specification states (`pausing`, `paused` and `running` count toward `parallelization_scope`) are in the record; what a row waits for is derived on read and never stored. A consumer changes a group of members through a copy method, as `EpicHeader` does. The guide section of `core-store.adoc` is extended with the row.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:java-lombok, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
2. **The queue store (tests first, R10).** `EpicQueueStore` owns the `queue/` directory of an epic's ledger and takes the ledger directory, the epic's `LockKey.epic` and the `LockManager`, as `EpicHeaderStore` does (ADR `core-store/095`; no journal, no digest sidecar, no git). `create(row)` writes only when no row of that `plan_id` exists and refuses an existing one without changing it; it assigns `position` itself, one past the greatest `position` of the epic's rows, inside the same epic-lock transaction, and the caller never passes it (the create input carries no `position`; its exact form is settled at the outline); `replace(row)` is the row-local read-modify-write under the epic lock and refuses a changed `plan_id`, an absent row and an unreadable row; it writes that one row only, so PLAN-CL-10's re-order, which rewrites `position` row by row through `replace`, stays crash-resumable row by row; `read(planId)` and `list()` take no lock and name an unreadable file while the other rows stay readable, and `list()` reports two rows sharing a `position` (a crash window of a re-order) as a duplicate position without refusing either row; PLAN-CL-08's admission breaks such a tie by `plan_id`. The file name is `<plan_id>.json`; the store's temporary files (`<name>.tmp.<uuid>`) cannot be a legal row name because the plan-id grammar has no dot, and `list()` ignores them. Tests: round trips; `create` places a new row one past the greatest `position` of the existing rows; a second `create` of one `plan_id` leaves the first row byte-identical; a write without the epic lock is an `InternalFaultException` and writes nothing; a write failure the test causes on the filesystem (for example a ledger directory made non-writable before the temporary file is staged) leaves the old row byte-identical and no temporary file behind; `list()` over a directory with one torn row file returns the other rows and names the torn one; `list()` over two rows of one `position` returns both and reports the duplicate. The rename window itself is covered by `AtomicStoreFile`'s own crash guarantee (`AtomicStoreFileTest`, "a write that fails leaves the store as it was and no temporary file"), cited in the pull request and not re-tested; no test seam is added to `AtomicStoreFile`. The guide, one ADR (the store of a directory of files and what `create` means: the absent-check under the epic lock, not `CREATE_NEW`, Standing Constraints) and the generator `EpicQueueRowGenerator` registered in `CoreGenerators` belong to this deliverable.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:javadoc, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing
   - Persona: implementer
3. **The schema parity test (R10).** `EpicQueueRowSchemaParityTest` reads `queue-row.schema.json` through `SchemaResource` and compiles it through `SchemaValidation` (ADR `doc/adr/016`), in the pattern of `EpicHeaderSchemaParityTest`: the codec's members and required members equal the file's in order, every enumeration equals the file's closed set (the 16 statuses at the head, `parked` and `split` included), the record accepts each length and numeric bound at the file's boundary and refuses one past it, the patterns equal the file's, and every document the codec writes validates. No status is cut: the amendment of 2026-10-29 (decision 22, `PM-WATCH-STORE-53`, option 3) has no located decision, so the enum, the record and the watch stay, and the pull request body reports the cut as unlocated. The same deliverable corrects only the sentence of `store-schemas/04` § Queue Row that the code makes stale, "created with `CREATE_NEW`" (`:73`), to the absent-check under the epic lock; the _Staging Order_ sentence on `position` stays (the member now exists), and the sentence _A Row Staged from a Chat_ (`origin: {kind: chat …}`, `:78`) stays as written, because its member is owed to PLAN-CL-79 D5 (grilling pass 4, A-7), and condenses what the code implements to the one statement of what the specification requires with a link to the guide (R05; no "Implemented by" or "Remaining" text, every anchor and included schema file stays); `doc/Traceability.adoc` gets the lines of `PM-WF-15` for the queue row, and `doc/plans/epic-ledger-records.adoc` loses its queue-row task and its _Done When_ sentence.
   - Skills: pm-dev-java:java-core, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-documents:ref-asciidoc
   - Persona: implementer
4. **The epic header's read-modify-write under the epic lock and a driven crash test (landing carry of PLAN-V2-03, #847).** `EpicHeaderStore` gains `update(UnaryOperator<EpicHeader>)` that reads, applies and writes inside one lock transaction, so a settings, decomposition and archive writer cannot overwrite each other's change through a lock-free `read()` followed by `replace()`. This is the single owner of the header's read-modify-write: PLAN-CL-08 and PLAN-CL-10 consume it and add no method of their own. The guide and ADR core-store/095 state the hazard and the protocol; a crash test drives a filesystem failure the test can cause (for example a non-writable ledger directory before the temporary file) into the write of the header store and of the queue store of this plan and asserts the old document stays byte-identical and readable and no temporary file remains; the rename window is covered by citing `AtomicStoreFile`'s own crash guarantee (`AtomicStoreFileTest`), not re-tested, and no seam is added to `AtomicStoreFile`; the codec and parity tests round-trip a non-null source reference, several sources and an empty workstream list.
   - Skills: pm-dev-java:java-core, pm-dev-java:java-null-safety, pm-dev-java:junit-core, pm-dev-java-cui:cui-testing, pm-dev-java:javadoc
   - Persona: implementer

**Done when:**
- Re-read first at the head of `main` (the staging read `d9f4aa11`); drop what a merge since settled and name the commit.
- D1: a row of every status, with and without each optional member, round-trips; each refusal (the pattern, the bounds, `uniqueItems`, the closed enums, an unknown member, a `regrounded_at_sha` member) is a test per member family; the status wire names and partition equal the schema file; every test fails at `d9f4aa11` (the class does not exist).
- D2: the properties of the Provenance and the tests above hold (`create` assigns `position`; `list()` reports a duplicate `position`; the crash test is driven by a filesystem failure the test causes); the store's tests fail at `d9f4aa11` for the same reason.
- D3: the parity test fails when a member, an enum value or a bound of `queue-row.schema.json` is changed in the schema alone (shown by a scratch mutation, failing run id in the pull request body); the parity test pins all 16 statuses, `PM-WATCH-STORE-53` stays, and the pull request body reports the 2026-10-29 cut as unlocated.
- D4: two writers interleaving read and `update` keep both changes (a test that fails on the replace-only path); a filesystem failure the test causes before the temporary file leaves the old header and the old queue row byte-identical and no temporary file (the rename window cited from `AtomicStoreFileTest`; `AtomicStoreFile` unchanged); a non-null reference and multi-item sources round-trip and validate against the schema.
- Documentation: the guide section, the ADRs and the condensed § Queue Row exist; the package file lost its queue-row task; every link resolves.
- Build: `verify -Ppre-commit` (its rewrites reviewed and committed; a rewrite of a file that is not this plan's goes in its own commit; the gate's canonical shape is not undone), `verify -Pcoverage` and `verify -Pintegration-tests -pl pm-core -am` green (the full `verify` exceeds 1,500 s on this host: targeted `-Dtest` and per-module runs, with `--timeout`).
- **Sonar:** the open-finding read at the head (issues plus the security hotspots still to review; `unknown` for a failed read and never `0`) is `0`, or every remaining finding's key is selected for dismissal by the operator; the quality gate is green before the pull request is reported ready.

## Standing Constraints

- **Out of scope:** any consumer behaviour (transitions, the mapping of plan outcomes, admission, `epic.next-work`); the inbox and the registers (PLAN-CL-06); the epic ledger resolution seam; no commit to the shared epic worktree; no endpoint.
- **Owed outside:** none. The assembly resolves the ledger directory and passes it (ADR `core-store/095`).
- **Operator decisions still owed (R07):** none. The sentence "created with `CREATE_NEW`" (`store-schemas/04:73`) is corrected to the absent-check under the epic lock in deliverable 3.
- Orchestrator (2026-12-11, grilling pass): `EpicHeaderStore.update(...)` (deliverable 4) is the single owner of the header's read-modify-write; PLAN-CL-08 and PLAN-CL-10 consume it.
- Orchestrator (2026-12-11, grilling pass 4, A-7, ~85 %): deliverable 3 keeps the sentence _A Row Staged from a Chat_ of `store-schemas/04` § Queue Row (its member is owed to PLAN-CL-79 D5) and corrects only `CREATE_NEW`; deliverable 1 states `origin` as absent at the head and added by PLAN-CL-79, and drops the `RemovedSchemaMembersTest` cite.
- **ADR rule:** the next free number of `pm-core/doc/adr/core-store/` is read at outline time and renumbered against `origin/main` before finalize (R11); no number is assumed here.
- Format version stays 1 (R13). No new hand-written double; no dependency or plugin; no `pom.xml` edit; shipped `.properties` and `.schema.json` files stay byte-stable except `queue-row.schema.json` (the new member `position` only).
- `store-schemas/04` and `model-work/08` are also edited by PLAN-CL-06 (inbox and register sections) and by the consumer plans; this plan edits the queue-row sections and the status cell only.
- Operator-delegated decision (2026-12-10, operator: "decide all where you are more than 70% confident"): the store uses an absent-check under the epic lock (ADR core-store/094-096), not `CREATE_NEW` (~80 %). No status is cut without a located decision: the plan builds the statuses the specification and schema name at the head of `main` (`parked` and `split` included), and reports the 2026-10-29 cut as unlocated (~75 %).

- Operator decision (2026-12-11, open question 3, option A): the admission order is a stored `position`. PLAN-CL-05 adds `position` to `queue-row.schema.json` (a required integer, unique within the epic; a staged row is placed last), PLAN-CL-08 admits in `position` order, and an applied re-cut that re-orders rows (PLAN-CL-10 deliverable 4) rewrites it. The specification's _Staging Order_ sentence stays. The outline does not ask again. (Refined by grilling pass 3, A-3: uniqueness is a read-side invariant, below.)
- Orchestrator (2026-12-11, grilling pass 3, A-3, ~85 %): `create` assigns `position` (one past the greatest) under the epic lock and the caller never passes it; uniqueness is a read-side invariant: `list()` reports a duplicate `position`, and PLAN-CL-08's admission breaks ties by `plan_id`; `replace` keeps a row-local write so PLAN-CL-10's re-order stays crash-resumable row by row.
- Orchestrator (2026-12-11, grilling pass 3, A-10, ~85 %): the crash tests of deliverables 2 and 4 are driven by a filesystem failure the test can cause (for example a non-writable ledger directory before the temporary file): the old document stays byte-identical and no temporary file remains; the rename window is covered by citing `AtomicStoreFile`'s own crash guarantee (its test), not re-tested; no seam is added to `AtomicStoreFile`.

## Claim Labels

- OBSERVED: `queue-row.schema.json` has 13 required members, `additionalProperties: false` (`:6-7`), `ordinal` a string of 1 to 64 (`:11`), a 16-value status enum (`:15`) and no `regrounded_at_sha`, `reground_verdict`, `position`, `origin` or `overlap_found`.
- OBSERVED: no class reads or writes a queue row at `d9f4aa11`; the only `Epic*` classes of `pm-core/.../core/store/` are `EpicHeader`, `EpicHeaderCodec`, `EpicHeaderStore`, `EpicIntent`, `EpicIntentCodec`.
- OBSERVED: the header store writes through `AtomicStoreFile` under one `LockManager` transaction on the epic key and refuses a second `create` with an `IllegalStateException` (`EpicHeaderStore.java:81-91`); `AtomicStoreFile.write` stages `<store>.tmp.<uuid>` and renames (`AtomicStoreFile.java:81-84`); ADR `core-store/095` says "the queue-row, inbox and register stores follow the same shape".
- OBSERVED: `PM-WATCH-STORE-53` is at `doc/implementation-watch/store-schemas.adoc:284-285`; `model-work/08-epic-coordination.adoc:302` says "closed 16-state plan vocabulary"; `store-schemas/04:73,77,78` say "created with `CREATE_NEW`", describe `position` and a chat `origin` the schema lacks.
- OBSERVED: the guide section is titled `The Epic Ledger Records (Header)` and says the queue-row, inbox and register halves extend it (`core-store.adoc:1782-1794`).
- OBSERVED: PLAN-CL-08 (`epic-next-work`) does NOT re-add `regrounded_at_sha`, `reground_verdict` or `overlap_found`: it closes that carry with nothing built. This plan builds none of them and `RemovedSchemaMembersTest` stays as it is.
- Verify-first clause: the outline re-reads the schema, the header classes and the specification sections at the head of `main` before it writes; a refutation loops back to re-scope.

## Expected Surface

- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicQueueRow.java` (new; exact names at the outline)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicQueueRowCodec.java` (new)
- HYPOTHESIS: `pm-core/src/main/java/de/planmarshall/core/store/EpicQueueStore.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/EpicQueueRowTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/EpicQueueRowCodecTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/EpicQueueStoreTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/store/EpicQueueRowSchemaParityTest.java` (new)
- HYPOTHESIS: `pm-core/src/test/java/de/planmarshall/core/testing/generators/EpicQueueRowGenerator.java` (new)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/generators/CoreGenerators.java` [append]
- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/package-info.java`
- OBSERVED: `pm-core/src/main/resources/de/planmarshall/core/store/queue-row.schema.json` (the new member `position` only; the status enum stays)
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/RemovedSchemaMembersTest.java` (read only)
- OBSERVED: `doc/specification/store-schemas/04-epic-and-change-ledger.adoc`
- OBSERVED: `doc/specification/model-work/08-epic-coordination.adoc`
- OBSERVED: `doc/implementation-watch/store-schemas.adoc`
- OBSERVED: `pm-core/doc/developer/core-store.adoc`
- OBSERVED: `doc/plans/epic-ledger-records.adoc`
- OBSERVED: `doc/Traceability.adoc` [append]
- HYPOTHESIS: `pm-core/doc/adr/core-store/NNN-the-epic-queue-store-and-its-create.adoc` (new; NNN is the next free number read at the outline, R11)

Not surface (R19): `doc/plans/README.adoc` (the later of PLAN-CL-81 and PLAN-CL-84 flips the row), the inbox and register files, `pom.xml`.

- OBSERVED: `pm-core/src/main/java/de/planmarshall/core/store/EpicHeaderStore.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/store/EpicHeaderStoreTest.java`
- OBSERVED: `pm-core/src/test/java/de/planmarshall/core/testing/generators/EpicHeaderGenerator.java`
- OBSERVED: `pm-core/doc/adr/core-store/095-the-epic-ledger-store-takes-a-directory-and-the-epic-lock.adoc`

## Dependencies and Sequencing

- Depends on: none
- Waits outside this epic: none. PLAN-V2-03 of the old epic (the header half) landed (`d9f4aa11`, #847); re-read at the head of `main`.
- Overlap: PLAN-CL-06 builds the second half of the package on the same guide section, the same spec file `store-schemas/04` and the same package file, and runs after this plan; the two are code-disjoint. PLAN-CL-07, PLAN-CL-08 and PLAN-CL-10 consume `EpicQueueRow` and `EpicQueueStore` and wait on this plan. `EpicQueueRowGenerator` joins `CoreGenerators`, which PLAN-CL-06 and the later epic plans extend by append.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-closure/plans/PLAN-CL-05-epic-queue-row-record-store.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates
and edits NO file under `.plan/orchestrator/` other than its own
`inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports
its outcome through its PR and its inbox message. The inbox exception's qualifiers and the
sole sanctioned write mechanism are stated in
`persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
