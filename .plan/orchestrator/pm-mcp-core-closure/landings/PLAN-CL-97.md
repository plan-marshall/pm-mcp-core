# PLAN-CL-97 landing — identity marks: the project mark on the enrolment, the epic mark on its machine record, the acts and events

epic: pm-mcp-core-closure
workstream: WS-05-operator-surfaces
pr: #1072

PR #1072, merge commit `cc9ae901d` (squash through the merge queue, 2026-12-19T00:29:35Z). Lane plan id: `rb-cl-97-identity-marks`. Three deliverables, all reported met (`deliverables_done=3` of 3). Review gate re-read: it matches the lane (0 body findings, `merge_allowed: true`, every review predates the merge). Sonar `sonar_open_new_issues=0` per the lane.

Analysis: one read-only level-3 leaf over the merge (67 reads, no build), then the orchestrator re-read the ADR directories at `origin/main`, the `Enrolments.asEnrolled` copier and the production callers. The surface diff is 55 files. Lane telemetry: harness opencode, model `deepseek-v4.1-flash/high`, `total_tokens` and `plugin_version` `unknown` (the R09 watch).

## Deliverable Fidelity vs Spec

| Deliverable | Verdict | Evidence |
|-------------|---------|----------|
| D1 project mark on the enrolment, proposal, refusal | **shipped as a library, two clauses not borne** | optional mark on the record, written only when set, closed colour and glyph sets, partial mark refused on read; "pair of an archived project is free again" and the restore clause are not borne (F1, F2) |
| D2 epic mark on its machine-side record | **shipped as a library** | the plan's hypothesis (an existing record) was refuted and a new `epics/<id>/identity.json` was created with a strict closed codec; the ended-epic clause is borne only as a settings-act refusal (F1) |
| D3 acts, events, spec, traceability, guides | **shipped, doc-only** | spec, state rows, traceability, ADRs and guides present; `EpicSettingsActs.setIdentityMark` and `ProjectOnboardingStart.*` have no production caller |

## Three-Layer Analysis

- **Dispatch:** one read-only level-3 leaf, 55 files, three deliverables.
- **Verdict:** layer 1 holds except the "free again" and restore clauses; layer 2 finds a library with no caller; layer 3 finds three majors and minors. 0 blockers.

### Layer 1 — Specified

- **F1 (major):** "the pair of an archived project or ended epic is free again" and the uniqueness are borne by nothing in the engine. The acts take a caller-supplied list of active projects or epics and never filter by state; the tests pass `List.of()` or a hand-built list and cannot fail if the behaviour is removed. `Enrolments.enrol` accepts any mark with no uniqueness check, so the authoritative write path is fail-open for duplicates (`ProjectMarkActs.java:223-240`, `EpicIdentityActs.java:158-171,208-216`; `Enrolments.asEnrolled` only carries the mark through, re-read).
- **F2 (major):** the "restore act of an archived project" has no counterpart in this repository. `restoreArchived` is a second spelling of `setAtIdentity`, so `restoreUsesTheSameRefusal` is near-tautological, and the lane's D1(e) citation of `ProjectOnboardingStartTest` for the refusal is off (that test has only applied-path delegation tests).

### Layer 2 — Implemented

- **F3 (major):** no code in `pm-core`, `pm-workflow` or `pm-runtime` main calls the acts, the proposals, `IdentityMarkRules` or `EpicIdentityStore` apart from the delegation chain. Nothing writes a mark to the enrolment or writes `identity.json` at epic creation. State row 09 says `start.create-scope` writes the identity mark, while the lifecycle spec says the assembly writes it: the two specs contradict each other. The lane discloses the wiring as owed; the Expected Surface had no creation writer, so this is a planned gap.

### Layer 3 — Correct

- **F4 (minor):** ADR numbers collide. `core-config/015-the-identity-mark-proposal-and-its-closed-sets` duplicates `015-the-github-code-scanning-key-is-an-integration`, and `core-store/126-the-identity-mark-lives-on-the-enrolment-and-the-epic-machine-record` is the third 126 (verified at `origin/main`). R11 was not met; the next free numbers were 016 and 128.
- **F5 (minor):** the 24 glyph names appear in no file before this merge; `ProjectMarkTest.closedGlyphList` pins the enum to the lane's own spec line (circular). Whether they equal the clients' set is not shown.
- **F6 (minor):** uniqueness is check-then-act on a stale snapshot; the epic lock is per epic and the project acts take no lock; no test observes lock use.
- **F7 (minor):** the event is announced before the owning write at the project act and at the epic start.
- **F8 (minor):** the event carries letters only, so a colour-only or glyph-only change announces `old == new`.
- **F9 (minor):** the two older-arity `ProjectEnrolment` constructors remain and pass `null` for the mark, though the spec forbids a compatibility constructor (carried by CL-95 D5(e)).
- **F10 (minor):** `ProjectEnrolmentGenerator` was not touched, so generated enrolments never carry a mark.
- **F11 (minor):** weak assertions (`enrolmentStoreStatesTheClosedSets` substring check, `refusedSettingsChangeLeavesOldMark`, `freePairAccepted`, `identityMarkDelegates`).
- **F12 (minor):** most new test classes use literals with no generator and no contract note.
- **Infos (F13 to F15):** the enrolment `format_version` stays 1 with optional members (an older reader refuses a marked record; ADR core-store/126 states the boundary); letters are `[A-Z][A-Z0-9]` by a full-match regex, colour, glyph and tone are closed enums; the proposal rule matches the spec.

### Surface

Undeclared files were all needed (specs, ADRs, guides, the new types, `Enrolments.asEnrolled`, two mechanical test fixes for the constructor arity). `ProjectEnrolmentGenerator` and the epic settings and intent codecs are declared but untouched; the codec files are untouched because the plan's own hypothesis was refuted.

### Overlap with PLAN-CL-95

The canonical `ProjectEnrolment` is now 20 components with the nullable `mark` last; any CL-95 code written positionally against the 19-argument constructor needs a trailing `null`. The two older-arity constructors (15 and 16 arguments) still exist, so CL-95 D5(e) and D8(e) still apply. Mark validation lives in `ProjectMark` and the codec, not in `ProjectEnrolment`, so CL-95's `egress_hosts` edits do not collide. `EnrolmentCodecTest` gained a nested `IdentityMark` class; CL-95 must re-read it before editing.

### Unchecked

The mutation evidence and the lane logs, CI and Sonar, the clients' glyph set, the assertion-message lengths, whether `identity_mark_in_use` and `set_identity_mark` need identifier-registry rows.

### Placement

The three majors and the minors that can be built are carried by **PLAN-CL-13 deliverable 8** (the staged plan that already owns the enrolment codec and the qualification record). The wiring is an owed-outside row.
