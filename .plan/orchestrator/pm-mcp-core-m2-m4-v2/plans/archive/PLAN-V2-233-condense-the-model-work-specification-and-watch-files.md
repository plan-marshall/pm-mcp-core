# PLAN-V2-233: The model-work watch file and the three specification files that PLAN-V2-50 touched shrink by their duplicated and historical text, to a byte ceiling each, with every requirement, id, anchor and test citation kept

epic: pm-mcp-core-m2-m4-v2
workstream: WS-10
origin: the operator's word of 2026-11-30 (handle-open, answer "2": the PLAN-V2-50 watch stays open and the reduction is wanted) on the open defect "PLAN-V2-50 landed (#504, f19d2a1b, 2026-11-19)", staged by the orchestrator on 2026-11-30 on the operator's instruction "stage the plan". Documents only: NO Java, no schema file, no test.
lane: runbook

> Staged plan spec — one shippable unit of work, ready for `/plan-marshall-runbook-lane` hand-off.
> Lives at `plans/PLAN-V2-233-condense-the-model-work-specification-and-watch-files.md` and is queued as one row file, `queue/PLAN-V2-233.json`,
> in the epic ledger (lane `runbook`). The orchestrator EMITS the command below; it never launches the plan inline.
> This spec is SELF-SUFFICIENT together with the standing rules its First Instruction names.

## First Instruction: Read The Standing Rules

**Before you read the rest of this spec, read the standing rules of the epic completely:** `.plan/orchestrator/pm-mcp-core-m2-m4-v2/standing-rules.md` (from the root of the `pm-mcp-core` checkout; beside this spec's `plans/` directory it is `../standing-rules.md`). They bind this plan exactly as if they were written below. Say in your first progress note that you read them, with their revision (`r7`; R21 binds the orchestrator's analysis and not this plan), and repeat the revision and the rule ids in your landing message.

Rules that apply to this plan: R01, R05, R07, R08, R10, R19, R20. (R02, R11, R12, R13, R14 and R18 concern code, ADRs or schema files and do not apply; R19 names `doc/plans/README.adoc` and `doc/Traceability.adoc` as shared bookkeeping, governed by R08; R10 applies and is answered in Claim Labels: no test reads the four files.)

Plan parameters: R06 none (the specification and watch files are the product); ADR none; layout WS-10. **Read the skill first (R20):** `ref-asciidoc` of `pm-documents`. After the last edit, scan every changed file for leftover tool-call markup (`</content>`, `</invoke>`, `<parameter`, `antml:`): `asciidoc validate` does not report them.

## Objective

PLAN-V2-50 reduced the model-work role sets and set no size criterion, so a net +640 bytes over four files counted as met; since then the four files have grown by 21.4 KB in total (264,732 bytes against 243,337 before #504). The operator wants the reduction: this plan condenses `doc/implementation-watch/model-work.adoc`, `doc/specification/model-work/01-roles-and-configuration.adoc`, `doc/specification/store-schemas/12-machine-stores.adoc` and `doc/specification/store-schemas/16-task-queue.adoc` by removing duplication between them and the sections they link, restated background, and narrative about the plan that added a text, down to a byte ceiling per file. A requirement, a numbered rule, a PM-WATCH item id, an anchor another file cites, a test-class citation and a normative "must" are never removed or renamed. This plan changes no behaviour and no schema file.

## Deliverables

All figures are read at `3fbf2389` (`origin/main` after `git fetch`, 2026-11-30) and re-read at the head of `main` before editing; name the commit and drop what a merge since then settled. The ceilings are those of the answer to the Ask at refine below; the figures given are the recommendation.

1. **The watch file (`doc/implementation-watch/model-work.adoc`; ceiling 84,585 bytes, 99,612 at the head).** Condense the item blocks: a Guard or Remaining paragraph that restates a sentence of the section the item's Anchor links is cut to the part the implementation still owes, with a link; narrative about a plan that added the text goes (`:143-145`, the sentence on PLAN-V2-202 and "no staged plan of this ledger owns it", which the running PLAN-V2-227 rewrites: take its result; and `:675`, the Source line naming PLAN-V2-200, PLAN-V2-162 and #567); the Remaining paragraph of PM-WATCH-DISP-85 (`:663-674`) states the residual that `model-work/04-worker-launch.adoc:144`, ADR `runtime-launch/014` (`:86`) and `doc/Traceability.adoc:1276` already state, so it keeps the owed half and links the rest. The seven item blocks over 2,200 bytes (DISP-85, 19, 68, 45, 60, 37, 16) are each smaller after. A Fixture (measured evidence) is kept verbatim. A retirement of an item whose obligation has shipped and is covered by a named test is allowed only under the rule of `ImplementationWatch.adoc` (the item is deleted with its backlinks, the number is never reused), is NAMED in the plan's pull request with its inbound citations, and lowers the count in the row of `doc/ImplementationWatch.adoc` by the same number; the head offers none (Claim Labels), so none is expected.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter
2. **The roles-and-configuration specification (`doc/specification/model-work/01-roles-and-configuration.adoc`; ceiling 76,409 bytes, 77,357 at the head).** Cut text a neighbouring section already states, keeping each normative sentence once, in the section that owns it: the paragraph on the planning roles taking the chat tasks (`:212`, 966 bytes) restates the routing of State Catalogue "Chatting with the Planning Role" (`state-catalogue.adoc:91`), so it keeps the one sentence the roles need and links; the `replan` and `decompose` rows of the Default Role Set table (`:180`, 661 bytes; `:201`, 605 bytes) enumerate the chat proposals the State Catalogue lists, so they name the role's work and link; the paragraph "A qualification record is ..." (`:323`, 816 bytes) restates the lookup and location that `store-schemas/16-task-queue.adoc:65` owns (and `filesystem-layout/03-project-store.adoc:203` states a third time), so it keeps what the grading owes and links. Any further cut is found by comparing a paragraph with the section it links, and is listed in the pull request with its file and line.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter
3. **The two store-schema specifications (`doc/specification/store-schemas/12-machine-stores.adoc`, ceiling 63,430 bytes, 68,114 at the head; `doc/specification/store-schemas/16-task-queue.adoc`, ceiling 18,913 bytes, 19,649 at the head).** In `16` the paragraph at `:65` (1,901 bytes) is the owner of the qualification record's lookup and location; it loses the text that restates grading and the ungraded-item rule of `model-work/01-roles-and-configuration.adoc` (`#grading`, `#qualification-records`), keeping the record's members and a link. In `12` the three largest sections (Security & Transition Audit Log `:295`, 18,275 bytes; Machine State Records `:175`, 9,393; Consent Before Acting `:32`, 6,862) are compared paragraph by paragraph with the sections they link, and what a linked section states is replaced by the link; the record-kind paragraphs that name an event, a `details` member or a `transaction_id` are normative and are cut only where a sentence repeats another sentence of the same paragraph. The JSON schema files the files include are not touched.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter
4. **The closing check and the record.** After deliverables 1 to 3, run the census of the Done when below and write its figures (bytes before and after per file, ids, anchors, class names, retirements, inbound-link result) in the pull request and the landing message: this closes item 57(e) of the PLAN-V2-50 landing, the re-measure that has no recorded outcome. Any inbound link whose anchor a cut would break is repaired at the citing file (listed in the pull request), or the cut is undone; the plan names the two PLAN-V2-50 leftovers it settles ("two sentences condensed away with no covering class", "one circular guide-to-spec pointer") or says that the condensation found neither.
   - Skills: pm-documents:ref-asciidoc
   - Persona: documenter

**Ask at refine (R07), one question: the size ceiling per file.** (A, recommended, confidence 60) `doc/implementation-watch/model-work.adoc` at most its size before #504, 84,585 bytes, by removing restated specification text and history, and each of the three specification files at most its own size before #504 (76,409; 63,430; 18,913), by the removal of duplicated or plan-narrative text alone. (B) the watch at 84,585 and the three specification files at no more than their size at the head (77,357; 68,114; 19,649), a weaker criterion. (C) the operator's own figures. The 12 file needs 4,684 bytes (6.9 percent) removed under A, in sections that later plans extended with content; if the outline finds that A cannot be met without a requirement or an id, the plan asks again with the figure it reached, it does not weaken a rule.

**Done when** (against `origin/main` `3fbf2389`; every check is a command a reviewer can run; documents only, so no test deliverable and nothing "fails" before the change except the size and sentence clauses marked):
- Size, per file, after the change: `git cat-file -s HEAD:<path>` is at most the ceiling of the answer (A: 84,585 / 76,409 / 63,430 / 18,913); at `3fbf2389` the four figures are 99,612 / 77,357 / 68,114 / 19,649, so each of the four clauses fails at `3fbf2389` and holds after.
- Sentence level (fails at `3fbf2389`): `git grep -n -E 'PLAN-V2-(162|200|202)\b' -- doc/implementation-watch/model-work.adoc` finds the lines `:143` and `:675` at `3fbf2389` and none after (unless PLAN-V2-227 has merged and replaced `:143`: then the clause reads what is left); the block of PM-WATCH-DISP-85 is smaller than its 3,011 bytes and each of the six other blocks named in deliverable 1 is smaller than at `3fbf2389`; `:212`, `:180`, `:201` and `:323` of `01-roles-and-configuration.adoc` and `:65` of `16-task-queue.adoc` are each smaller than their sizes named above, or the pull request says why one stayed.
- Ids (holds at `3fbf2389`): `git grep -c -E '^\[#PM-WATCH-(DISP|CLI)-[0-9]+\]' -- doc/implementation-watch/model-work.adoc` prints 70 at `3fbf2389` and 70 after, or 70 less the retirements named in the pull request, each retired id with no remaining citation (`git grep -n '<id>'` outside the ledger and the archive) and the `doc/ImplementationWatch.adoc` row lowered by the same number.
- Anchors (holds at `3fbf2389`): the ids matched by `\[#([A-Za-z0-9_.-]+)\]` or `\[\[([A-Za-z0-9_.-]+)\]\]` (70 in the watch, 30 in `01`, 21 in `12`, 6 in `16`) are all present after; and for each file, every `<file>#<anchor>` that `git grep -h -o -E '<basename>#[A-Za-z0-9_.-]+'` finds in tracked files outside `.plan/` resolves to an id of that file after. Pinned-commit links (`blob/<sha>/`) are not affected and are not counted.
- Test citations (holds at `3fbf2389`): each of the twelve class names in the watch (RoleCompositionTest, ModelCallerTest, CompositionChecksTest, WorkerJudgeScorerTest, QualificationCheckTest, RoleGraderTest, LaunchComposerTest, WorkerVectorCheckTest, ProfileValidatorTest, ShippedProfilesTest, TaskProtocolSubmitTest, MergeOutcomeMappingTest) is still found by `git grep -c` in the file, and the `_Implementation watch:_` pointer lines of `01` (`:132`, `:147`, `:285`, `:345`, `:357`, `:362`) and of `12` (`:241`) still resolve.
- Rules: no requirement id (`PM-WORK-n`, `PM-SEC-n`, `PM-CRED-n` and the like) that a file names at `3fbf2389` is missing after (compare `git grep -o -h -E 'PM-[A-Z]+-[0-9]+'` of the file before and after); no tool-call markup (`git grep` of `</content>`, `</invoke>`, `antml:`); `asciidoc validate` of the four files is clean; no Java, no schema file and no test is changed.

## Standing Constraints

- **Read every cited line at the head first** and drop what a merge settled; the running plan PLAN-V2-227 and the staged plans under Overlaps with edit the same files.
- **The rules that bind a condensation are not weighed against the ceiling.** A requirement, a numbered rule, a PM-WATCH id, an anchor another file cites, a test-class citation and a normative "must" are kept; a ceiling that cannot be met without breaking one is reported with the figure reached, not met by cutting.
- **Remove only** duplication between a file and the section it links, restated background, narrative about the plan that added a text (and counts that break the count-free rule), and sentences whose content a neighbouring section states. The watch records only what the implementation still owes (ADR 007; `ImplementationWatch.adoc`).
- **A Fixture of the watch is evidence and is kept verbatim** (the guarding test uses it verbatim by the convention).
- **Do not redo PLAN-V2-163** (#554 to #557): DISP-49, DISP-51, `01:83,137` and `core-role.adoc:71` are corrected; read them and leave them.
- **Work to the Done-when.** Do not stop to ask which part to continue with, except the one Ask at refine and a ceiling that cannot be met.
- **Documents only.** No dependency or plugin is added. No more than 100 files per pull request; a link repaired at a citing file is listed.

## Claim Labels

All lines read at `origin/main` `3fbf2389` on 2026-11-30 with `git show origin/main:<path>`; figures measured by `git cat-file -s` or a split of the text.

- OBSERVED: sizes at `3fbf2389` and before #504 (`f19d2a1b^`): watch 99,612 (1,185 lines) vs 84,585; `01` 77,357 (393 lines) vs 76,409; `12` 68,114 (361) vs 63,430; `16` 19,649 (96) vs 18,913
- OBSERVED: the watch holds 70 items (70 `[#PM-WATCH-` lines, 69 `DISP` and 1 `CLI`), 98,756 bytes of item blocks; by field: Guard 41,784, Hazard 21,147, Anchor 18,481, Source 5,193, Fixture 4,740; the seven blocks over 2,200 bytes are DISP-85 (3,011), 19 (2,759), 68 (2,417), 45 (2,395), 60 (2,365), 37 (2,319), 16 (2,221) — read at `doc/implementation-watch/model-work.adoc`
- OBSERVED: only DISP-49, 51, 78 and 85 name a test class that exists at the head, and each carries a "Remaining" half (`:27-32`, `:56-59`, `:138-145`, `:663-674`); DISP-19 names `MergeOutcomeMappingTest` (`:833`), which no file of this repository carries; the other items describe a test still to write. So no item meets the retirement rule at the head
- OBSERVED: every one of the 70 ids is cited by at least one other tracked file (the `_Implementation watch:_` lines of the specification among them), counted by `git grep` outside `.plan/archived-orchestrators`; 18 are cited from the work packages in `doc/plans` and DISP-67 from eleven files
- OBSERVED: history in the watch: `:143` (PLAN-V2-202 and "no staged plan of this ledger owns it") and `:675` (Source: PLAN-V2-200, PLAN-V2-162, #567); the DISP-85 residual ("earliest occurrence of that literal") is also stated at `model-work/04-worker-launch.adoc:144`, ADR `pm-runtime/doc/adr/runtime-launch/014-...adoc:86` and `doc/Traceability.adoc:1276`
- OBSERVED: `01:212` (966 bytes) states the chat routing that `state-catalogue.adoc:91` ("Routing") states; table rows `01:180` (`replan`, 661 bytes) and `01:201` (`decompose`, 605); `01:323` (816 bytes) restates the lookup of `16:65` (1,901 bytes) and of `filesystem-layout/03-project-store.adoc:203`; `01:214` carries `[[chat-skill]]`, cited by the State Catalogue
- OBSERVED: sections of `12` by size: Security & Transition Audit Log `:295` 18,275 bytes, Machine State Records `:175` 9,393, Consent Before Acting `:32` 6,862
- OBSERVED: anchors defined: 70 (watch), 30 (`01`), 21 (`12`), 6 (`16`) by the two regexes of the Done when; lines citing `<file>#<anchor>` outside `.plan/`: 85 (watch), 111 (`01`), 154 (`12`), 48 (`16`), among them Javadoc of `pm-core/src/main` and ADRs and developer guides of `pm-core`, `pm-runtime` and `pm-workflow`
- OBSERVED (R10): no test reads these four files: `git grep` of `*/src/test/java/*` for `specification/` finds only `IdentifierSpecificationParityTest` and `ReservedKeywordsSpecificationParityTest`, which read other files; `doc/ImplementationWatch.adoc:36` carries the watch's item count `70`
- HYPOTHESIS: a further 10 to 15 percent of the watch's bytes are restated specification text in Guard paragraphs, enough to reach 84,585 without a Fixture or a Remaining half — confirm/refute by comparing each Guard of the seven large blocks with its Anchor section at `doc/implementation-watch/model-work.adoc` (verify-at-outline)
- HYPOTHESIS: `12` holds about 4.7 KB of repeated text in the three large sections — confirm/refute at `doc/specification/store-schemas/12-machine-stores.adoc` `:32`, `:175`, `:295` against the sections they link; if not, the ceiling question is asked again (verify-at-outline)
- HYPOTHESIS: the "count-free rule" the leftovers name and the two PLAN-V2-50 leftovers ("two sentences condensed away with no covering class", "one circular guide-to-spec pointer") are findable in the four files — confirm/refute at the four files; if not found, deliverable 4 says so
- Verify-first clause: if PLAN-V2-227, 223, 225, 230, 208, 214, 150 or 149 has merged, re-read the paragraphs they changed and condense the merged text; a ceiling is absolute and does not move with their growth.

## Expected Surface

- OBSERVED: `doc/implementation-watch/model-work.adoc`
- OBSERVED: `doc/specification/model-work/01-roles-and-configuration.adoc`
- OBSERVED: `doc/specification/store-schemas/12-machine-stores.adoc`
- OBSERVED: `doc/specification/store-schemas/16-task-queue.adoc`
- HYPOTHESIS (swept: exists on `main`; edited only if an item retires): `doc/ImplementationWatch.adoc`

Not surface (R19): `doc/plans/README.adoc`, `doc/Traceability.adoc`. A citing file whose link a cut would break is added at outline and named in the landing.

## Dependencies and Sequencing

- Depends on: none.
- Overlaps with, running: PLAN-V2-227 (rewrites the DISP-78 text of the watch). Staged, same watch file: PLAN-V2-223 (DISP-31 and the slot-release text, also edits `12`), PLAN-V2-225, PLAN-V2-208 (DISP-81), PLAN-V2-214 (the vector check, DISP-85), PLAN-V2-150 (DISP-68). Staged, `12`: PLAN-V2-230 (the "Stall and overdue records" paragraph), PLAN-V2-149 (the `egress_refused` record, `:359`). Parked, listing one of the files in their surface: PLAN-V2-29 and 64 (`01`), 41, 72, 73 and 74 (`12`), 42 (the watch), 60 (`16`). Recommended order: emit after PLAN-V2-227 has merged and when no staged plan above is running, so the condensed text is the merged text.
- Adjacent to: PLAN-V2-163 (landed, the corrections of DISP-49, DISP-51 and `01:83,137` stay as they are) and PLAN-V2-232 (the package texts under `doc/plans`, not these files).
- The operator's decisions of 2026-11-28 do not bear on this plan.

## Hand-Off Command

```text
/plan-marshall-runbook-lane plan=.plan/orchestrator/pm-mcp-core-m2-m4-v2/plans/PLAN-V2-233-condense-the-model-work-specification-and-watch-files.md
```

## Write-Boundary

The plan implementing this spec touches only its own repository documents. It creates and edits NO file under `.plan/orchestrator/` other than its own `inbox/{sender}-{seq}` message — the orchestrator owns every other ledger write — and reports its outcome through its PR and its inbox message. See `persona-plan-orchestrator/standards/orchestration-model.md` § Ledger Write-Boundary.
