envelope_version=1
sender_type=plan
sender_id=rb-cl-104-engine-leftovers
epic=pm-mcp-core-closure
kind=landing
created=2026-12-24T00:37:49Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-104-engine-leftovers
epic=pm-mcp-core-closure
pr=#1207
merge_state=merged
cleanup_owed=false
deliverables_total=4
deliverables_done=4
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=9
review_body_findings_handled=9
sonar_open_new_issues=0
```

# Landing: PLAN-CL-104 engine leftovers

## Standing rules

Revision s6 (2026-12-22). Rules applied: R02 R05 R06 R07 R08 R10 R11 R12 R13 R14 R15 R19 R20 R24.

Executor skew: executor 0.1.2311, lane 0.1.2316 (last number only, distance 5; continued as the owner's decision of 2026-12-22 allows).

## Deliverables

One pull request, #1207 (https://github.com/plan-marshall/pm-mcp-core/pull/1207), merged as `86d246ef0`.

1. **A re-planning settles an infeasible task only by doing something about it** — done (`4aaf895ee`).
   - `RevisionGuards` refuses a revision under the trigger `infeasible` that leaves a named task untouched (`infeasible_task_unanswered`, names the tasks); `ReplanApply.precheck` runs the same check.
   - `WorkflowStatus.answeredInfeasibleTasks` counts only records that did something; a landed wait answers nothing and is judged again (`infeasibleJudged`).
   - Tests: `ReplanInfeasibleAnswerTest`, `WorkflowStatusReplanAnswerTest`, `TaskDerivationTest`. Without the fix 8 of 14 cases failed; the other six held.
2. **The plan's history names the calling step** — done (`9ca6b4395`, `513b94ae8`, `518b2f021`).
   - Optional member `caller_path` of a history line (schema, codec, `PlanHistoryLine.callerPath`), written by the engine from the call stack; format version stays 1 (R13), the pin of `ConfigFileKindPinTest` names ADR `workflow-plan/036`.
   - Readers: `PlanProcessTree`, `ProcessEvents`, `PlanTimeline`, `PlanProcessLayout`.
   - With the four readers at the merge base the four two-call-site cases failed; "a history without the member is read and shown as before" held.
3. **Arch-constraint recurrence matches by component and normalised rule** — done (`4646fb1a9`).
   - One comparison: `LessonMaintenance.DuplicateKey` (`ofRule`), used by `ArchConstraintRecurrence` and `UpstreamRelease.duplicates`.
   - Both new cases (`active`, `upstream_pending`) failed without the fix; "the same component and rule raise the count" held.
4. **A free parameter can be marked as a secret** — done (`29db25fba`, `19215251a`).
   - Tests: `SecretParameterTest`, `SecretParameterRenderTest`, `SecretParameterRulesTest`, `SecretParameterEngineTest`; 16 of 17 failed without the behaviour, the one that passed held (a single bound was refused before as an unknown type).

### The answer the clients' epic waits for

**Grammar form.** In both grammars (Hypermedia Format 02 § Free Parameter Descriptor Grammar, Workflow DSL 01):

```
scalar_type = "text" , [ int_range ] | "secret" , [ int_range ] | "int" , [ int_range ] | enum | schema_ref ;
```

- Written `secret` or `secret[8..200]`; optional with `?` like every parameter.
- For the value check it is a text. `list<secret>` is refused.
- It is a type, not a flag: a reader that does not know it refuses the unit or the link.
- What a client does with it (Hypermedia Format 02 § Secret Parameters): no echo, no input history, no log, no draft on disk; sent in the body of the one request and dropped.

**Operator acts that carry the type.** None today: no operator act takes a secret as a free parameter of a link. Each enters it through the credential form of the local API, not through a link:

| Act | State | Where the secret is entered |
|---|---|---|
| `set:<key>` | `providers.credentials` | `PUT /api/v1/credentials/{credential_key}`, loopback listener only; on the LAN listener the form names `pm-operator credentials set <credential_key>` |
| `rotate`, `replace` | `settings.credential` | the same form and terminal command |
| `kit_add` of a server with a credential | `kit-intake` | no place of its own is specified; stored under the server's credential key through the same endpoint |

The form and the terminal command follow the client rules of the type. An act later given its secret as a link parameter declares it `secret` and is added to the table (Hypermedia Format 02, anchor `secret-operator-acts`).

## Hypotheses

- **"No operator act takes a credential as a free parameter of a link today"** — confirmed. `doc/specification/state-catalogue/14-machine-onboarding.adoc:147-152` (`settings.credential`), `19-onboarding-aspects-models-providers.adoc:270-274` (`providers.credentials`), and `cli-and-security/03-web-server.adoc` § Credentials in the Web App of the documentation (the credential endpoint). No `.pmwf` in this repository declares a secret-like link parameter; `onboarding.pmwf` lives in `plan-marshall-mcp` and was not read.
- **The spec's claim "no test names `answeredInfeasibleTasks`"** — false: `QueuedRevisionTest:333,346` and `ReplanApplyTest:1167` did. Corrected in the work, nothing stopped.

## Findings

- `sonar_open_issues`: 0 open at the head `60c3dabc5` (confirmed read, issues and hotspots); quality gate OK. Two analyses listed one finding each, both fixed in a pushed commit: `java:S2637` (bug) on `PlanHistoryLine.callerPath()` in `2fe2d6654`, and `java:S8491` in `1fd41fd67`, a comment my review fix had left above the wrong method in `RevisionGuards`.
- The first run of the Java 25 build leg was cancelled at its 45-minute limit: the log is silent for 8 and then 25 minutes before `pm-core`'s first plugin. It was run again once and then reached the analysis.
- The engine checked no value of a free parameter before this plan; the check of a submitted value against its type is the assembly's route and binder. The engine now checks a `secret` with a range, because only there a refusal must be shown not to repeat the value.
- The spec asks to refuse "a `secret` on a link that a model is offered". Rule 10 already refuses every declared link in a worker unit, so that case existed only as a second reason on an already refused unit; Rule 12 now names it.
- The accepted secret is held in memory by the primitive's parameter record, which `Command.input` of `CommandSettlement` carries. Nothing in this repository writes or prints it; whoever persists a settlement must leave it out (owed-outside row).
- `ConfigFileKindPinTest` pins the digest of every schema; the change of `history-line.schema.json` was caught only by the gate build, not by the targeted runs.
- **Reviews.** CodeRabbit (required) was rate limited at the opening, was triggered once after its wait (`stale: true`) and reviewed `073dd855b`; it reviewed `e2c5df560` on its own. Seven threads, all resolved; nine findings in the two review bodies, answered in one comment. `review-gate` reports `review_body_findings_total: 0`; the 9 are my own count (the gate parsed none of them, so no `--disposition` was attached). Sourcery (optional) did not review: its monthly free lines were used up.
- **Review findings fixed** (each with a test that failed before the fix):
  - an `amended` deliverable answered an infeasible task although it repeated the deliverable — first fixed by comparing title and fields (`702e7de16`), then, on the second review, by the fields alone, because the title beside them is kept by no store (`86a43b6bb`);
  - a re-entry at the outline was accepted although a task that stays depended on a task that is gone by an edge of its own, which the derivation does not repair, so the refusal came after the loop-back budget was spent: `RevisionGuards.unrepairedAtTheOutline` refuses it before (`702e7de16`), and reads the stored tasks and the dropped deliverables instead of the projected removals (`86a43b6bb`);
  - `PlanHistoryCodec` refuses a `caller_path` that is present and empty (`702e7de16`);
  - five minor points of the first review body (`@Nullable` fixture parameters, `@UtilityClass`, `Optional<TextBounds>`, generated texts in my derivation test) in `86a43b6bb`.
- **Review findings answered and not changed:**
  - the route of a landed wait: `replan.done` with no runnable task goes to the verify sweep and the exit barrier, which may accept a terminal infeasible task without the second judgment. The exit barrier's use of the rule is out of this spec's scope (`PLAN-CL-83` deliverable 5) and the routes are unit text of the assembly; what this repository decides holds (`EnvelopeReturn` gives `infeasible_pending`, the trigger is raised again). **`PLAN-CL-83` deliverable 5 must make the barrier ask the trigger.**
  - `PlanTimeline` shows no duration for an exit whose entry was written without `caller_path` and whose exit carries it (a plan resting inside the second call site across the change);
  - four architecture findings about an older build beside this one, or a live plan taken over by it: an older writer may reuse event numbers after a line it cannot read; an older reader refuses a history with `caller_path`; an old outline re-entry recorded as `reauthor` reads as answered; a submission the old engine accepted can be refused at the apply. Pre-1.0, no compatibility shims.
- I first read the review body of `073dd855b` as holding nothing beyond its threads; it held seven findings, found on the second read before the merge.

## Decisions taken without asking

- D1: the check name `infeasible_task_unanswered`; the guard also holds for an outline re-entry; the graph check is skipped for every outline re-entry, under any trigger (the plan phase derives the graph anew; Phase Workflows 08 says so now), except for an edge a task owns to a task that is gone, which refuses the re-entry `task_dependency_unresolved` (review); an amendment answers only by other fields (review); the exit `reauthor` counts as answered; `TaskDerivation.deriveAfterLoopBack` treats an infeasible task like a removed one; ADR `workflow-engine/038` amended, no new ADR.
- D1 surface outside the spec's list: `TaskDerivation.java`, `TaskDerivationTest.java`, `core-spi.adoc`.
- D2: a line without `caller_path` is shown under every call site in the tree and the layout, and under the first call-site prefix in the events and the timeline, as before; in a history with both kinds of lines the old ones stand beside each step's own (Store Schemas 02 says so).
- D3: the existing reinforcing tests now use one generated component per test (they had relied on a random one per add).
- D4: `ParamType.Secret`; `@FreeParam(secret = true)` in `pm-core` (surface outside the spec's list) so that Rule 1 ties the link's type to the parameter record; the two refusals reuse Rule 12 (`LINK_COMPATIBILITY`) and add no rule constant; a `fills` clause that takes a secret is refused as well; `EngineEvent.OperatorAct.toString` prints parameter names only; the link is resolved and the secret checked before the slot is filled; `secret` is no reserved keyword; ADR `workflow-dsl/019`.
- D4: the list of operator acts stands in Hypermedia Format 02, with one pointing sentence in State Catalogue 14.
- Gate: the full `verify` the spec asks for at the head is the green `verify -Ppre-commit` that rewrote nothing (it adds checks to `verify` and skips no test); a plain `verify` ran once, after the gate's first run had rewritten five test files.
- Commits no reviewer saw: `86a43b6bb` (the second round of review fixes; CodeRabbit confirmed its two fixes in their threads, but ran no review of it), `467991bd4` (the import order the gate wrote) and the merge of `main` `60c3dabc5` (PLAN-KIT-11). CodeRabbit is `review_complete_after_handling`, so it was not triggered again.

## Questions asked

None.

## Residue

- **Not tested:** the building-block catalogue's rendering of a secret component (`BuildingBlockCatalogue.freeParams`) has no dedicated test; the fail-first run of D4 does not isolate the value-free text of `OperatorAct`, because without the parser change the unit does not parse.
- **Left from the self-review:**
  - a `secret` without a range gets no engine check (there is no range to check);
  - an infeasible task loses its chain slot in every loop-back derivation, also one that is not the answer to its trigger;
  - a re-planning record written before this change by a revision that did nothing still counts as an answer;
  - whether repeated waits are bounded only by `replan_budget` was not traced.
- **Owed outside** (`doc/plans/owed-outside.adoc`, row "The parameter type `secret`"): the clients' rendering, the route's value check, the persistence of a settled command, the marking of a primitive's secret component, the unit text of an act that takes its secret through a link.
- **What the runbook missed or got wrong:** see the closing report to the operator; in short, the schema pin test and the hand-written-double scan fail only in a full module run; a build that is still running on the build server after the Bash call ended overlaps later edits; `main` moved five times during the gates, each move costing both gate builds again; and a review body is read in full, not by its head.
