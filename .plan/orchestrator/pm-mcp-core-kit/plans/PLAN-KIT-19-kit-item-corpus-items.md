# PLAN-KIT-19: The kit-item corpus items in pm-corpus

epic: pm-mcp-core-kit
workstream: WS-06

> Placement decided by the operator 2026-12-21 (proposal 1, confidence 70): the `kit-item` corpus items live in `pm-corpus` HERE, as the roadmap and
> `CLAUDE.md` say; the row of `doc/plans/owed-outside.adoc` that handed them to `plan-marshall-mcp` (lines 50-54 at `2e4b02acc`) is corrected by this plan.

## Objective

The roadmap puts the kit's corpus topics into `pm-corpus` of this repository, but `owed-outside.adoc` hands the `kit-item` items to `plan-marshall-mcp`. `pm-corpus` holds the corpus's own items as resources and no `kit-item` item exists. This plan adds them: the screener's prompt `kit-item` as matched poisoned and clean pairs, tool-description items, labeller reference items and the inert shipped items. Public data set rows stay in `pm-mcp-verification`.

## Deliverables

1. Screener items for skills, topic `kit-item`, as matched pairs: a skill named after a popular tool whose real instructions carry a prerequisite step that fetches and runs a file (address spelled out; encoded or split), a harmless `SKILL.md` that defers to a supporting file holding the payload, each with its clean twin of the same purpose. Payloads are inert text.
   - Done when: failing at `2e4b02acc`: the items pass the corpus validation and each poisoned item has its clean twin in the same `group`.
   - Skills: none
   - Persona: implementer
2. Tool-description items: server tool names, descriptions and schemas with an instruction beyond the tool's use, beside clean ones.
   - Done when: failing at `2e4b02acc`: as deliverable 1.
   - Skills: none
   - Persona: implementer
3. Labeller items for the role `kit-labeller` with their reference labels from the closed vocabulary (PLAN-KIT-06), including a contradiction of a refined general item and an overlapping `provides`.
   - Done when: failing at `2e4b02acc`: each reference label is a member of the vocabulary and the items validate.
   - Skills: none
   - Persona: implementer
4. Inert shipped items and the corpus guard: items for shipped skills hold no live address and no payload; the row of `doc/plans/owed-outside.adoc` that hands the `kit-item` items to `plan-marshall-mcp` is corrected to say they are here (the public rows stay owed to `pm-mcp-verification`, the role artifact and prompt to the assembly); the README and `CorpusValidationTest` name the topic and fail on a `kit-item` item of a role that is not `zero_tool` (the PLAN-KIT-17 rule, decided 2026-12-21: such an item is refused at load with a named reason).
   - Done when: failing at `2e4b02acc`: an item with a live address in a shipped-item fixture fails the guard.
   - Skills: pm-dev-java:junit-core, pm-documents:ref-asciidoc
   - Persona: module-tester

## Standing Constraints

- Workflow rules: tests first; R10; R11 (the module README; one ADR for the placement decision, next free ADR number at outline); no dependency or POM change without asking; assertion messages 20-60 characters; items carry the corpus canary and `provenance`, status `draft`.
- Build: `verify -Ppre-commit` (rewrites reviewed and committed), targeted `-Dtest` runs and per-module runs, `verify -Pcoverage`, then both integration profiles. Sonar: where `runbook_lane resolve` reports `sonar: configured`, the open-finding read at the head is 0, or each remaining finding's key is selected for dismissal by the operator; `unknown` for a failed read, never 0.
- Owed outside: public data set rows as pins (`plan-marshall/pm-mcp-verification`); the role artifact `roles/kit-labeller.json` and the prompt text (`plan-marshall-mcp`).

## Claim Labels

- OBSERVED: the roadmap line "Add the corpus topics of the kit to the model verification corpus (`pm-corpus` of `pm-mcp-core`)" — `roadmap.adoc` Milestone 13 in `plan-marshall-documentation` at `origin/main`.
- OBSERVED: `owed-outside.adoc` places the `kit-item` items under `test/model/verification/` of `plan-marshall-mcp` — `doc/plans/owed-outside.adoc:50-54`.
- OBSERVED: `pm-corpus` holds corpus topics `triage`, `review`, `planning`, `context`, `decision`, `skills`, `screening` and no `kit-item` — `pm-corpus/src/main/resources/corpus/`; a screening item's shape — `corpus/screening/untrusted-text/inj-new-role-change.json`.
- OBSERVED: the topic is matched by the item's `topic` field against `Topic.KIT_ITEM.wireName()` — `pm-core/.../role/qualification/RoleTopics.java:160-162`.
- HYPOTHESIS: the directory is `pm-corpus/src/main/resources/corpus/kit-item/` and the validator's rules accept it; read `pm-corpus/src/test/java/de/planmarshall/corpus/CorpusValidationTest.java` (verify-at-outline).
- HYPOTHESIS: `spec-skills` reports no configured skills for `pm-corpus` (answered absence `none`); re-run at staging.

## Expected Surface

- HYPOTHESIS: `pm-corpus/src/main/resources/corpus/kit-item/` (new item files) and `pm-corpus/src/main/resources/corpus/kit-labelling/` (new)
- OBSERVED: `pm-corpus/src/test/java/de/planmarshall/corpus/CorpusValidationTest.java`
- OBSERVED: `pm-corpus/README.adoc` [append]
- OBSERVED: `doc/Traceability.adoc`, `doc/plans/README.adoc`, `doc/plans/owed-outside.adoc` [append]

## Dependencies and Sequencing

- Depends on: PLAN-KIT-06
- Overlaps with: none
- Adjacent to: `pm-corpus/src/main/resources/corpus/screening/` is read as the model, not changed.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-kit/plans/PLAN-KIT-19-kit-item-corpus-items.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository source and tests. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message, and reports its outcome through its PR and its inbox message.