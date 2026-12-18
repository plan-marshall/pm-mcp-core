# PLAN-CL-57 landing — the finalize sanity check: run, steps, team files, surfacer selection

epic: pm-mcp-core-closure
workstream: WS-09
pr: #1045

PR #1045, merge commit `9199b4ea7` (squash through the merge queue, 2026-12-18T01:15:07Z). Lane plan id: `rb-cl-57-finalize-sanity-check-phase`. Six deliverables, all reported met. Self-review `clear`. Review gate re-read: 0 unresolved threads, 0 body findings, `merge_allowed` true, reason `all_handled`: matches the landing. Sonar: the landing says 0 open at head `ed28fb178`; the read is `undecidable` (merged PR), `analysis_revision` `ed28fb178`, the lane's revision: **not re-verified**. The message was `complete: false` (`total_tokens`, `plugin_version`), the R09 recurrence. Surface: 44 realized paths, 53 declared entries, 13 undeclared, 22 declared and untouched by my count (the leaf counts 14 distinct untouched entries and cannot reproduce 22; the spec lists some entries as read-only).

Analysis: one read-only level-3 leaf over the merge (no build, 70 reads), then the orchestrator re-read the ADR directory listing, the consequence-class constant and its test, the emoji-base predicate and the credential key at the merge commit. "A test can fail" means the leaf traced the assertion to the changed line; no test was run.

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 run engine, item model, team-file stores | shipped-as-specified, with a key-collision gap | `SanityRun` with stable item keys, decision filter, `FIX_OPEN`, a bounded indeterminate retry (2 retries, cause named), contributed step and duplicate refusal, schema-derived team-file readers; no check that a contributed step's keys carry its id or are unique across steps (below) |
| D2 `markers`, `added-lines`, `LedgerTextCheck` | shipped-as-specified, with two defects and one overclaim | steps and matched controls exist and can fail; the three draft writers call `LedgerTextCheck.requireClean`, but at base they already called `HiddenCharacters.first` with the same message, so "wired, nothing written when refused" describes pre-existing behaviour; the operator decision PM-WATCH-DISP-73 (keep the whole-table refusal) was followed and disclosed; the spec's "emoji accepted" control is stale text, not a code defect |
| D3 surfacer selection | shipped-as-specified | `SurfacerSelection.select` is pure; `reviewed` is computed from "an applicable surfacer exists", not from one having run (stated in the Javadoc); the spec's 3-argument signature gained `aspects`; "a re-round at an unchanged HEAD" asserts a pure function equals itself (a test that cannot fail) |
| D4 fix-proof step | **shipped-partial** | the clause "the items go in a task of their own that runs first and commits nothing" is two public constants (`TASK_ORDER=0`, `COMMITS_NOTHING=true`, `FixProofStep.java:53-57`) that nothing consumes; the watch text states the task creation is owed; the landing lists D4 as met |
| D5 dependencies step and baseline | shipped-as-specified | whole-listing baseline write only, no single-coordinate accept; a plugin and a dependency with the same coordinates are indistinguishable in the baseline; a `-pl` scoped listing would report every other module's coordinates as removed (the lane lists this as owed) |
| D6 team-file schemas and consequence class | **shipped-partial** | two closed schemas and a reader and writer exist; `consequenceClass()` returns the constant `REFUSE_LIFECYCLE` for every kind (`SanityTeamFiles.java:183-184`, re-read), so `everySanityTeamFileKindHasRefuseLifecycle` compares the constant with itself (`ConfigConsequenceClassTest.java:42-48`, re-read) and cannot fail; `ConfigFileReader.Kind` is unchanged, so the kinds are not in the existing population; nothing consumes a `Refused` reading to refuse a lifecycle |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf — a full ship, 44 files, six deliverables.
- **Verdict:** layer 1 findings (minors); layer 2 findings (1 major by the leaf, minors); layer 3 findings (minors); 0 blockers.

### Layer 1 — Specified

Five premises do not hold exactly: the spec's Expected Surface lists `sanity-check.schema.json` and `SanityCheckFileSchemaTest` as "OBSERVED" under `core/config`, neither exists at base, the lane put the schemas in `core/store` and said so; the spec cites `model-work/08-epic-coordination.adoc:331`, now another row; the D2 "emoji accepted" control contradicts PM-WATCH-DISP-73 (operator decision 2026-12-14, keep the refusal), which the lane followed; `workflow-finalize/006` is not a free ADR number (below); `core-store/125` and `core-text/001` are free.

### Layer 2 — Implemented

| Finding | Verdict |
|---------|---------|
| ADR number collision: `pm-workflow/doc/adr/workflow-finalize/` holds two files numbered 006, `006-a-sanity-step-reads-only-values.adoc` and `006-the-mutation-step-is-non-blocking-and-files-through-the-seam.adoc` (re-read by directory listing at the merge commit); the mutation ADR landed in #1038 before this merge; R11 says next free number | checked, **refutes (a rule violation)** — **placed** (CL-96 D5(a)) |
| D6 consequence class is a label plus a self-comparing test; no lifecycle refusal consumes it; the landing says "met" | checked, **refutes "met"; test cannot fail (major)** — **placed** (CL-96 D5(b)) |
| D4 "own task, runs first, commits nothing" is two unused constants; `fix_test_changed` unbuilt (disclosed) | checked, **refutes "met"** — **placed** (CL-96 D5(b)) |
| D3 test "a re-round at an unchanged HEAD" cannot fail | checked, test that cannot fail — **placed** (CL-96 D5(b)) |
| D2 wiring: `Refusal` (code `invalid_link_args`) and `hiddenOccurrences` are used by tests only; the stores call `requireClean`, which throws a bare `IllegalArgumentException` without the code; four pm-workflow submitters (`DecompositionSubmits`, `EpicRegisters`, `OutboxSend`, `ReviewCommit`) still call `HiddenCharacters` directly with their own `invalid_link_args`: two refusal paths for one rule; `AddedLinesStep` calls `HiddenCharacters.detect` not `LedgerTextCheck.hiddenOccurrences`, although the spec says the same predicate | checked, minor (an inconsistent seam, an overclaim of "wired") — **placed** (CL-96 D5(c)) |
| `PROVIDER_PREFIXES` Javadoc is attached to the private `GITHUB_TOKEN`; `SanityRunTest` carries `@EnableGeneratorController` and uses no generator, and `WorkflowGenerators` was not touched; many tests use non-contract literals | checked, minor — **placed** (CL-96 D5(e)) |
| the 13 undeclared files: three draft stores swap the check (behaviour-neutral), `BuildRowMembers` and `JsonValue` are real changes (below), the rest are tests, resources and documents | checked |
| failing-at-base run ids, the green logs, Sonar, CI | not_shown_by_reading |

### Layer 3 — Correct

| Defect | File:line (re-read at the merge) | Effect | Severity |
|--------|----------------------------------|--------|----------|
| the emoji exemption of `added-lines` accepts digits, `#`, `*` as emoji bases | `AddedLinesStep.java:342-345` (re-read: `Character.isEmoji(codePoint)` first; the leaf reports `isEmoji` is true for `0`-`9`, `#`, `*` and the copyright and registered signs, from knowledge of the Unicode emoji data, not run) | a hidden `U+200D` between two digits, or a variation selector after a digit, passes as "inside an emoji sequence" and raises no item: the covert channel the exception was meant to close; no test uses a digit | minor — **placed** (CL-96 D5(d)) |
| the credential item key embeds the commit sha | `AddedLinesStep.java:207-215` (re-read: `"line:" + commit.commit() + ...` and the message identity) | a finalize rebase or amend changes the sha, so an accepted `credential_shaped` item gets a new key and is asked again: violates "decided once" for a step finalize re-runs after rebases; `markers` and `hidden_characters` keys are rebase-stable; the key also carries a SHA-256 of the whole credential-bearing line (brute-forceable for a low-entropy redaction value); `SanityRun.digest` runs for every added line | minor — **placed** (CL-96 D5(d)) |
| item keys are not checked across steps | `SanityRun.java:545-551`, `:561-570` | `fixKeys` is one global set: a contributed step whose key equals a key answered `fix` in another step has its undecided item dropped from the question; an `accept_kind` decision is honoured for an item with `acceptKind=false`; compiled steps are safe (`SanityItem.of` prefixes the step id) | minor — **placed** (CL-96 D5(d)) |
| one occurrence raises two items | `MarkersStep.java:78-87` | `pytest.skip(` also matches `test.skip`, `unittest.skip` likewise (plain `contains`), so the operator is asked twice and accepting the kind accepts half; `eachMarkerIsFound` asserts only the count of the item that holds the marker | minor — **placed** (CL-96 D5(d)) |
| a team file read through a symlink inside the root, and a malformed document's message echoes content | `SanityTeamFiles.java:635-641`, `:671` | `toRealPath()` is taken before the no-follow check, so a link `.marshall/sanity/dependencies.json -> ../../.env` inside the root is read, and a refusal detail can carry Jackson's "unrecognized token" text from the file's first token (the message content is not shown by reading); a link outside the root is refused and tested; no duplicate-key fixture for the markers file | minor — **placed** (CL-96 D5(d)) |
| numeric spellings and the size boundary are not proven against the schema | `SanityTeamFilesTest.java:141-151`, `:290-299` | `1.0` and `1e0` are accepted by the reader, `+1` refused; no test at exactly the size limit; the "schema-derived" reader derives member sets and required lists only, the rest is hand-coded | minor — **placed** (CL-96 D5(d)) |
| the baseline is written on one line | `SanityTeamFiles.java:502`, `:525` | every accepted coordinate rewrites a single line, so the team's code-like review of the file in the plan's PR is poor | minor — **placed** (CL-96 D5(d)) |
| a failure inside a `@Nested` test class does not resolve | `BuildRowMembers.java:165-202`, regex `([\w.$]+Test)\.(\w+):(\d+)` | failed-test identity became the repository-relative test path when exactly one changed test matches; `FooTest$Inner.method:42` cannot match, so a failure inside a `@Nested` class (the style CLAUDE.md mandates) leaves a false `fix_red_missing` item (whether surefire prints that form is not shown by reading); no `BuildRowMembersTest` in `pm-core`, the change is tested only from `pm-workflow` | minor — **placed** (CL-96 D5(d)) |
| `JsonValue.parse` maps a `NumberFormatException` to `MalformedJson` | `JsonValue.java:148` | a real change of a shared parser, defensive and tested via the out-of-range fixture, reported by the landing only as "malformed-number handling" | minor — kept here |
| hidden characters outside the table | `HiddenCharacters` (PLAN-CL-81's table) | `U+3164` and `U+2800` stay unmatched; the step never checks hidden characters in file paths; no NFD letter control | not this plan's — kept here |

Checked, no defect: the retry is bounded and not a loop; detection runs on the raw text and only the instruction-rule port gets the NFKC copy (the right order); the credential value never reaches a key or evidence (the redaction tests can fail); no previously accepted ledger text is newly refused (the table is unchanged and the stores already refused it), though the refusal message names field and position but not the code point or class, so an operator cannot tell a carriage return from a joiner.

### Conformance to the Project's Own Rules

| Rule | Verdict | Evidence |
|------|---------|----------|
| `@Builder` at 4+ components; `@UtilityClass`; `package-info` with `@NullMarked`; EasyMock only; no hand-written equals outside a private record; no new `LogRecord`; no pom change; no shim | conforms | leaf (each record checked) |
| Optional for absence, `@Nullable` components | conforms | leaf |
| assertion messages of 20 to 60 characters | not shown by reading | sampled in range; the scan test guards the rest |
| test data from `cui-test-generator` | partial | `SanityRunTest` uses no generator; other tests mix literals that are not wire contracts |
| next free ADR number (R11) | **violated** | `workflow-finalize/006` twice |
| the generic-catch rule | not reported: removed from CLAUDE.md on 2026-12-17 | |

## Minors kept here

The `JsonValue` change, the hidden-character table gaps that belong to PLAN-CL-81, the `reviewed` outcome computed from applicability, the `other` content class that no surfacer can cover, the whole-listing baseline write, the scoped `-pl` listing, and the Javadoc placement are kept in this record or placed as listed.

## Metrics and Anomalies

Tokens `unknown`, `plugin_version` `unknown`, effort `high`. Self-review `clear`; the review threads were handled across the heads; Sonar found 0 at the lane's revision (not re-verified). Surface drift is disclosed by the lane for `BuildRowMembers`, `JsonValue` and the three draft stores.

## Routing and Merge Behavior

`review-gate`: 0 threads, 0 body findings, `merge_allowed` true. `pr_state: merged`, `merge_commit_sha: 9199b4ea7e1a69280eb965c8b622c3382e79a048`.

## Reconciliation Actions

- [x] row `shipped`; `pr` `#1045`; `landing` `landings/PLAN-CL-57.md`; `plan_marshall_plan_id` `rb-cl-57-finalize-sanity-check-phase`
- [x] the ADR collision, the two "met" overclaims, the tests that cannot fail and the minors placed in the staged plan PLAN-CL-96 as deliverable 5 (a plan on the same package family and the same ADR number; the cap of 8 for a similar location applies)
- [x] anchor and view regenerated; message and pair archived

## Follow-Ups

PLAN-CL-96 deliverable 5 carries every placed item. Owed outside (`plan-marshall-mcp`): the assembly wiring of the sanity step contributions, the `default:land-files` and surfacer registrations, and the task creation of the fix-proof step.
