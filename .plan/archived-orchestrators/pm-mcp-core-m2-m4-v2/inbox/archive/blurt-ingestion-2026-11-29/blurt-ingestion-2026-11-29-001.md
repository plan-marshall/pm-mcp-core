envelope_version=1
sender_type=orchestrator
sender_id=blurt-ingestion-2026-11-29
epic=pm-mcp-core-m2-m4-v2
kind=finding
created=2026-11-29T14:49:59Z

# blurt ingestion: speech speed check, documents written by others, epic source claims, redraft keeps the operator's work (code follow-ups)

This message comes from an ingestion session of `plan-marshall-documentation`: the operator had the dictation tool `AGIHunt/blurt` analysed (analysis `doc/articles/vibe-coding-companion-blurt.adoc`) and decided which of its ideas to adopt. The documents are merged:
- core #667 (`c9a2bdd1`): the engine specifications, the watch item, and new tasks in three existing packages;
- clients #633 (`85bd8bc2`): the client designs and three client packages;
- docs #212 (`3cf3252`): requirements PM-WF-15, PM-WF-24, PM-SEC-1, PM-ARCH-7, the roadmap, the use cases, later improvements L-91 to L-93, and cross-cutting watch item PM-WATCH-GEN-64.

The code was not touched. The packages below were already open; each gained tasks and tests, and the package files state them (`doc/plans/<package>.adoc`). The epic decides how to cut and order the work. Line numbers are those of `origin/main` at `c9a2bdd1` and may have moved.

## The decisions (the target text is in the merged specifications)

- **Speed of the local speech program** (package `transcribe`, Milestone 11). The check of the `whisper.cpp` program (`roles.speech-check`, probe job) measures its real-time factor: transcription time divided by the sample's length. From it the runtime derives the longest recording in time: the transcription timeout divided by the factor, at most `120` s. The factor is recorded in `transcribe` of `machine-config.json` with the path and digest. Where the derived length is shorter than `120` s, both clients show it, and the web app ends a local-method recording at it; a re-run check measures again.
  - Spec: `model-work/01-roles-and-configuration.adoc#transcribe-speed`; `state-catalogue/19` rows `roles.speech-check` and `roles.speech-write`; `timeouts/02#transcription-bounds`.
  - The machine answer `GET /api/v1/machine` names the length for a slow model (docs `runtime-model/01-processes-and-transport.adoc#transcriptions`; the route lives in `plan-marshall-mcp`).
  - Built today: nothing of `transcribe` (no speech job, no `scan_speech_model`).
- **Documents written by others** (package `start-source-intake`). The pick of `source-documents` gains `by_others` (boolean, default `false`). A marked source is recorded in `sources.json` with trust `third_party`, never screened, and every plan holding it counts as a plan that read untrusted text: the added-line instruction scan runs, and a lesson it writes is derived from untrusted text.
  - Spec: `state-catalogue/09-bootstrap-and-lessons.adoc#documents-by-others` and the `source-documents.pick` row; `model-work/07-untrusted-text-screening.adoc#local-trusted` (both bullets); `filesystem-layout/03-project-store.adoc#source-directory` (the trust values).
  - Built today: only `DocumentsMode` and its machine configuration (`pm-runtime/src/main/java/de/planmarshall/runtime/config/DocumentsMode.java`); the source unit itself is still to be built.
- **Epic source claims** (package `epic-decomposition`, Milestone 12). The epic intent gains `source_claims`: every load-bearing claim of the epic's sources, each with where it landed (a row's plan id, one of the `non_goals`, or `dropped` with a reason), in the form of a plan's `source_claims`. A server check of the draft refuses _agree_ while a claim names no row the draft holds, no non-goal, and no reason; a row the operator drops returns its claims to be placed.
  - Spec: `model-work/08-epic-coordination.adoc#epic-source-claims` and _Checks_ of `#decomposition-review`; the named parameter row in `hypermedia-format/02-link-grammar.adoc` (l. 142).
  - Built today: `EpicIntent` (`pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java` l. 32) has `destination`, `doneWhen`, `nonGoals`, `notYetSpecified` and no `source_claims`; `epic-intent-v1.schema.json` likewise.
- **Drafting again keeps the operator's work** (package `epic-decomposition`, watch item PM-WATCH-DISP-86). The draft records the rows the operator edited (`edited_by_operator`) and the plan ids the operator dropped in the review. A new `decompose` task over the draft gets both as facts. The server refuses its submit that changes an edited row (`operator_edited`) or stages a dropped plan id again (`operator_dropped`) unless the operator's instruction names that row or plan.
  - Spec: `model-work/08-epic-coordination.adoc#redraft-keeps-operator`; `state-catalogue/17-epic-decomposition-and-review.adoc` (the `decompose` row).
  - Built today: `decomposition-draft.schema.json` has `edited_by_operator` per row; its `dropped` list holds committed rows a later run drops, not the operator's drops in the review, so the draft schema needs the operator's drops. No decomposition sub-workflow exists in code yet.
- **A re-check only brings a deadline closer** (cross-cutting watch item PM-WATCH-GEN-64 in `plan-marshall-documentation`, backlinked from `runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc#overdue-waits`). A bound measured from the last sign of life restarts only on an event of what it watches: an observed change, a heartbeat the holder sent, an answer of the peer. An observation, a check, or a recovery attempt may end the bound sooner and never later.
  - It applies where these clocks are built: the stall clocks of `stalled` and `overdue` (the liveness follow-ups of `liveness-2026-11-27-001`), the merge holder lease refreshed by heartbeat transitions, and task leases.
  - Its guard is a test of a silent peer whose connection stays open, repeatedly observed, reaching its bound on time, with a matched control that restarts once on a real change.
  - Built today: no stall clock; `LeaseCodec` stores `lease_expires_at`.

## Recommended actions

1. Take the new tasks of `transcribe`, `start-source-intake` and `epic-decomposition` into the plans that build those packages, or into their rows where they are already staged. Nothing here needs a new package in this repository.
2. Add the operator's drops to `decomposition-draft.schema.json` and `source_claims` to `epic-intent-v1.schema.json` with the plan that builds the decomposition, not before it.
3. Carry PM-WATCH-GEN-64 into the plan that builds the stall clocks of `stalled` and `overdue`, and into any plan that touches the merge lease's heartbeat refresh.
4. The client side of all of this is in `pm-mcp-clients` (packages `start-documents-by-others`, `decomposition-source-points`, `voice-local-limit`), sent to the `ui-improvements` epic.
