envelope_version=1
sender_type=orchestrator
sender_id=clients-input-2026-12-26
epic=pm-mcp-core-closure
kind=finding
created=2026-12-26T15:57:36Z

# The clients' seven wire questions are answered: what follows in the engine

Origin: the operator decided I-1, K-1, P-1, N-1, A-1, R-1 and T-1 of plan-marshall-documentation `doc/input_from_clients.adoc` on 2026-12-26. The answers stand in `runtime-model/01-processes-and-transport.adoc` there and land with this message (branch `docs/answers-to-the-clients`). I-1, N-1 and A-1 change nothing in the engine's code.

## 1. `accept_remaining` skips what it cannot accept (R-1)

- Target: `ReviewDraft.acceptRemaining` accepts the `keep` and `drop` proposals and leaves the items proposed as `promote` or `move_to_watches` undecided; the caller learns which. The list the operator confirmed still names every undecided item with a proposal, and a proposal that changed since still refuses the whole act.
- Today: `ReviewDraft.fromProposal` throws for these two kinds, so one such item refuses the act for all.
- Specification: `state-catalogue/17-epic-decomposition-and-review.adoc`, `review.item`, corrected with this message; _The Review of a Register_ in the runtime model.
- PLAN-CL-113 builds `review.propose` and is the natural place.

## 2. A description in `web-devices.schema.json` (P-1)

- The description of `paired_by` says that the terminal client's entry issues codes as `pair` does. Decided: the entry sends `open` on the desktop and `pair` in an SSH session. Only the text changes.

## 3. The wire form for PLAN-CL-111 (T-1)

- _Where the Time Went_ states it: the groups and the separate unmeasured part are those of the plan. The plan needs no change. Its row in `owed-outside.adoc` for the wire form can name the section, and the event is `plan.wait_changed`.

## 4. What a catalogue's reader needs and the engine does not hand out (K-1)

- Target: _The Bodies of the Configuration Check and the Catalogue Acts_: the answer carries the `revision` of the level's file, a record that is switched off with `enabled: false`, and per member `overrides`, the value of the level below.
- Today, in `core.catalogue`: `CatalogueLoader.validLevelShape` reads the revision and drops it; `Catalogue.records` holds the enabled records only, so a client could not show a record that is off and switch it on again; `EffectiveRecord` holds the level of a member and not the value it overrides. `host_deciding` is there (`CatalogueDescriptor.sealedMembers`).
- The routes stay the daemon's (`owed-outside.adoc`, the row on the served `catalogues[]`).

## Recommended actions

1. Give 1 to PLAN-CL-113, and 2 to the next plan that touches the schema.
2. Record that T-1 is answered at PLAN-CL-111.
3. Find a plan for 4 before the daemon builds the catalogue routes.
