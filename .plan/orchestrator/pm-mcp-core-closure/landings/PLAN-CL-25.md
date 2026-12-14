# PLAN-CL-25 landing — the positioned layout of a unit, its adapter

PR #921, merge commit `fb86ac173` (2026-12-14). Lane plan id: `rb-cl-25-positioned-layout-unit-adapter`. Harness `opencode`,
model `deepseek-v4.1-flash/high`.

Analysis: one read-only level-3 leaf over the merged code; the orchestrator re-read both majors at the merge commit
(`PositionedLayout.java:386-388` against `:404-410,448`; `TextWidthTest.java:133-134` against the old `ellipsise` of
`TextWidth.java` at `fb86ac173^1:227`, bound `220,999`). Build, coverage, Sonar and the `ref-asciidoc` validator counts of the
landing message were not re-run.

## Verdict

The unit adapter (`UnitLayoutGraph`, the facade entry `renderLayout`), the obstacle-free edge routing (a free corridor per crossed
layer, axis-aligned runs, a back edge drawn against its direction, self-loops), the ellipsis at its real advance and the re-pinned
goldens are implemented as specified and tested; the edge-routing test clips every segment against every box over 11 fixtures and
can fail. Two comments claim what the code does not do. 0 blockers, 2 majors, 11 minors. Deliverable 2 is counted as not fully met,
as the landing says (`deliverables_done=2` of 3): the `ref-asciidoc` clause is met by form only (4 header errors and 4 warnings,
three warnings and all errors identical in the sibling `workflow-verify.adoc`; the fourth warning is this plan's `[horizontal]`
list). The disclosure is honest and in the headline.

## Majors, placed in a staged plan

- F1: the Javadoc of `PositionedLayout.route` (`:386-388`) says "one horizontal run per crossed layer through a free corridor", but
  the corridor points are `point(corridor, entryBoundary)` and `point(corridor, exitBoundary)` with `point(across, along)` =
  `Point(across, along)` for a DOWN graph (`:448`): the run is vertical for DOWN, horizontal for RIGHT. The landing reports the
  inverted wording as fixed "in three documents" (class Javadoc, ADR `workflow-diagram/013`, the guide); the one method that
  describes the algorithm kept it. Placed: **PLAN-CL-92 deliverable 7** (a comment-only correction).
- F2: the comment of `TextWidthTest.keepsTheEllipsisInsideTheMaximum` (`:133-134`) and the landing say the old cut-off keeps two
  more `0`s (16,322 giving 228,508). The old bound `(MAX+1)*EM-1 = 220,999` with the fallback advance 556 keeps exactly one `0`
  (214,508 kept, 222,292 over), so the old output is 14 `@` plus one `0` plus the ellipsis, 220,724 above 220,000. The assertion
  still discriminates both the old bound and the old advance; only the reasoning is wrong. Placed: **PLAN-CL-92 deliverable 7**
  (92 now has 7).

## Surface

All 31 changed paths are inside the Expected Surface or its declared modules. The merge carries five unrelated gate rewrites
(`plan/PlanSettings.java`, `PlanSettingsChange.java`, `PlanSettingsTest.java`, `PlanCompletionReportTest.java`,
`PlanEndActsTest.java`: imports and indentation) in separate commits (`0630dab44`, `a5597137b`), which the landing does not name.

## Minors (kept in this record only)

- F3: the new `[horizontal]` list at `pm-workflow/doc/developer/workflow-diagram.adoc:217` adds one validator warning ("quality must
  not fall" is touched; the landing treats it as the validator's heuristic).
- F4: routed polylines share segments: `layout-back-edge.json` `gamma->beta` begins on the last segment of `alpha->gamma` and ends on
  the first of `beta->alpha`; `layout-right-back-edge.json` the same; `layout-long-edge.json` `a->e` overlaps `c->d` and `c->e`;
  parallel edges `build.compile->diagram.failed` `:failed` and `:cancelled` have identical polylines. A span-1 back edge is the
  reversed forward polyline, told apart by the `back` flag only, which is all ADR 013 promises.
- F5: landing section 9 says the self-loop's last point "still coincides" with the forward edge's first point; in
  `layout-self-loop.json` a 16 px segment `[63,36]->[63,20]` lies on the forward edge, so the residue is understated.
- F6: `TextWidth.java:246` tightens the bound from `(MAX+1)*EM-1` to `MAX*EM`: labels of 220.x px are cut earlier. A behaviour
  change beyond "the ellipsis at its real advance", named in neither ADR 013 nor the guide.
- F7: `UnitLayoutGraph.java:94-99`: the branch `startState == null` (a unit that binds entries) is untested, so the Javadoc claim "a unit
  that binds entries keeps its declaration order" has no test; `start != null` (`:96`) is a dead defensive branch.
- F8: `UnitLayoutGraph.of` (`:55-70`) has no `@throws`: a non-injective `nodeId` throws `IllegalArgumentException` in `LayoutGraph`, a
  null identity throws a `NullPointerException` (untested), and unknown names in `prunedStates` are ignored silently.
- F9: `WorkflowDiagramGenerator.java:155`: `Objects.requireNonNull(definition, ...)` is redundant with `UnitLayoutGraph.of`.
- F10: `UnitLayoutFixtures.java:69-88`: the abort-terminal unit is not run through the verifier (the validator is private to
  `DiagramFixtures`); consistent with `WorkflowValidator.java:1398-1411` by reading only.
- F11: `UnitLayoutGraphTest.java:25` double blank line; `PositionedLayoutTest.java` is 434 lines (above the 400-line budget, reported
  in the landing).
- F12: `LayoutFixtures.java` is a `final class` with a private constructor, not a Lombok `@UtilityClass` (pre-existing); only
  `UnitLayoutFixtures` got the round-1 fix. `LayoutFixtures.unit()` now builds through `UnitLayoutGraph.of`, so `layout-unit.json`
  also pins the adapter.
- F13: the "fails at the head of `main`" proof for D1 is a compile failure (`UnitLayoutGraph` absent), a weak red; the 220 px clamp
  test has no red-run artifact of its own (the landing says so).
