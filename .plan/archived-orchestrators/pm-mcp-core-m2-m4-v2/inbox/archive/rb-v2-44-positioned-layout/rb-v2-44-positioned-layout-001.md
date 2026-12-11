envelope_version=1
sender_type=plan
sender_id=rb-v2-44-positioned-layout
epic=pm-mcp-core-m2-m4-v2
kind=landing
created=2026-12-11T08:34:50Z

```landing-facts
schema=landing-facts/1
plan_id=rb-v2-44-positioned-layout
epic=pm-mcp-core-m2-m4-v2
pr=#852
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=opencode
model=deepseek-v4.1-flash/high
effort=high
plugin_version=unknown
executor_version=0.1.2266
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=0
review_body_findings_handled=0
sonar_open_new_issues=0
step.sonar-roundtrip.open_issue_rules=none
step.sonar-roundtrip.quality_gate_status=ok
```

guard: none on this harness (unenforced)

# Landing — PLAN-V2-44 (the positioned layout of a unit and of a graph of modules)

Standing rules read: **r8** (2026-12-03) at HEAD, with the **r9** (2026-12-08) revision-log entry; the spec's First
Instruction names r4, the file at HEAD is r8/r9 — recorded as read at HEAD. Rules applied: R01, R02, R03, R04, R05, R06,
R07, R08, R09, R10, R11, R12, R13, R15, R17, R18, R19, R20 (R14 and R16 out of scope, `pm-workflow` only; R12 no record
added; R17 void per its r8 amendment).

Spec copy read: `spec_source: ledger_worktree` (the shared ledger worktree's copy), `spec_differ` absent — the main
checkout holds no second copy. `executor-skew: match` (executor 0.1.2266, lane 0.1.2266).

## Deliverables

Every Done-when clause met. `order` per the lane's Evidence rule; the failing-run log paths are relative to the
repository root and exist.

| Done-when | Verdict | Test | order | Failing run | Commit |
|---|---|---|---|---|---|
| (a) a graph of the fixtures is laid out to the form of the specification | met | `PositionedLayoutTest.laysEveryFixtureOut` (7 goldens) | mutation-after | `d2e0fb8a`, `…/build-results/pm-workflow/maven-2026-12-10-183145.log` (field name mutated) | `fd445510` |
| (b) two layouts in one JVM and one in a fresh JVM under another default locale are byte-identical | met | `PositionedLayoutTest.isDeterministic` (fresh `tr-TR` JVM) | none (the guard is the deliverable) | — | `53b70135` |
| (c) an equal barycentre and a non-alphabetical declaration order are broken by declaration order | met | `breaksEqualBarycentreByDeclarationOrder`, `breaksNonAlphabeticalOrderByDeclarationOrder`, `emitsLayoutOrderNotDeclarationOrder`, `averagesOnlyAdjacentNeighbours` | mutation-after | `41fcc99f` `…/maven-2026-12-10-185238.log` (layer sorted by id); `3496acfd` `…/maven-2026-12-10-185911.log` (declaration index emitted); `f6213012` `…/maven-2026-12-11-072302.log` (adjacent-layer filter dropped) | `53b70135`, `41fcc99f`, `3496acfd`, `f6213012` |
| (d) a label wraps at word boundaries, a too-long word is cut with an ellipsis, the width table is checked against characters of every class | met | `TextWidthTest.measuresWideAndNarrowCharacters`, `sumsTheAdvanceWidths`, `cutsATooLongWord` | mutation-after | `d2e0fb8a` `…/maven-2026-12-10-183041.log` (width of `W` 944 → 900) | `796efd51` |
| (e) 200 nodes are laid out and 201 answers `too_large` with its count | met | `PositionedLayoutTest.appliesTheBound` (record **and** document) | mutation-after | `d2e0fb8a` `…/maven-2026-12-10-183111.log` (`MAX_NODES` 200 → 201) | `fd445510`, `41fcc99f` |
| (f) the guide, `package-info.java`, the ADR and the specification change are written | met | — | none | — | `d2e0fb8a`, `f6213012` |

Per-head test runs: `pm-workflow` 3430 at `53b70135`; full reactor `verify` 15 179 at `d2e0fb8a` (+ `-Pcoverage`);
`pm-workflow` 3431 at `41fcc99f`, 3434 at `3496acfd`, 3437 at `f6213012`; full reactor `verify` and `verify -Pcoverage`
15 183 at `3496acfd`, 15 183 at `c9385fdc`, 15 186 at `f6213012` and at `9af52854`, 15 420 at `454fb34b` after the base
merge. Every pushed head carries a green run.

## Personas and skills

- D1–D3 `persona-implementer`; D4 `persona-module-tester`; D5 `persona-documenter`; every self-review round and every
  PR comment `persona-code-reviewer`.
- Domain skills per deliverable, as the spec declares them: D1–D3 `pm-dev-java:java-core`, `java-null-safety`,
  `javadoc`, `junit-core`, `pm-dev-java-cui:cui-testing`; D4 `java-core`, `junit-core`, `cui-testing`; D5
  `pm-documents:ref-asciidoc`, `ref-documentation`.
- `skills added: none` — no deliverable left the spec's Expected Surface. The two files the spec named that the cut
  moved out (the unit adapter and the facade method) were not written.

## Hypotheses

- "A layout input independent of the process tree and of the change map is enough for both callers" — **confirmed**:
  `LayoutGraph.Node` carries `id`/`kind`/`label` and `Edge` `from`/`to`/`kind`/`label`, so both adapters fit without an
  `attributes` member; recorded in ADR `workflow-diagram/013`.
- "A unit of the composed plan instance has no pruned states left, so the adapter needs no code" — not exercised here
  (the adapter is PLAN-V2-292's); the specification keeps the rule that a pruned state is left out.
- "`WorkflowDiagramGenerator` gets one added method for the unit layout" — **not this plan's**; the binding cut moved it
  to PLAN-V2-292, so the facade is unchanged (its guide row now states the six methods it has).

## Findings

- Self-review round 1 (10, all confirmed and fixed in `41fcc99f`): boxes not in layout order (medium); the tie tests
  vacuous because of it (medium); the `too_large` answer never written as a document (medium); ADR source links one
  level short (medium); `width`/`height` Javadoc inverted; three dead members; the self-loop's `back` marker
  undocumented; a tautological box assertion; an ADR provenance self-contradiction; an "outcome transitions" nit.
- Self-review round 2 (1, fixed in `3496acfd`): the order guard could not fail — no fixture distinguished declaration
  order from layer order; the `layer-order` fixture and its golden close it.
- Self-review round 3: nothing open.
- Sonar on `c9385fdc` (4, all fixed in `c9385fdc`): S6878 ×2 record pattern, S9435 negated ternary, S3776 cognitive
  complexity. Sonar on `f6213012` (1, fixed in `9af52854`): S1905 redundant cast.
- CodeRabbit on `c9385fdc` (4 minor inline, all fixed in `f6213012`, each answered and resolved): the specification
  had lost the not-yet-implemented adapter requirements; the barycentre averaged non-adjacent neighbours; the ellipsis
  search was quadratic; the fixture names mirrored a dispatch list.
- No finding was dismissed by the lane; none needed the operator.

## Reviewers

- **coderabbit** (required, quota-limited, `review_complete_after_handling`): refused on its own quota four times on
  PR #848 (19:11, 20:48, 22:19, 23:53 Z) with no review on record; the lane waited 90 minutes between triggers as the
  policy requires. On the operator's instruction PR #848 was closed unmerged and PR #852 opened from the same branch,
  where the review landed at 07:19 Z covering `c9385fdc` (`kind=reviewed`); its four findings were fixed in
  `f6213012` and every thread answered and resolved. No re-trigger was posted for the later heads, per the
  `review_complete_after_handling` clause.
- **sourcery** (optional, quota-limited): refused on its monthly quota at 19:10 Z (reviews resume 2026-12-21); no gate
  impact.

## Operator questions

1. Asked at 00:40 Z: "The lane is blocked: the GitHub CLI lost its authentication … State of PR #848 … How should I
   proceed?" — options: "Re-authenticate, then continue (Recommended)" / "Stop and write the landing". The operator
   answered in **free text**: "recreate pr and try again". That is the quota policy's own step 2, so PR #848 was closed
   unmerged and PR #852 opened from the same branch and triggered again; no reviewer was skipped and no rule was bent.
   No other question was asked. No free-text message other than that one was received.

## Rule check

`guard: none on this harness (unenforced)` — the resolve result reported `guard: none` for opencode, and no guard log
exists, so nothing was enforced and nothing is claimed.

The run's own actions, counted: **one rule break** — a `sleep 45` issued once while waiting for the self-review
sub-agent, which the lane forbids. No shell file operation (`cat`, `ls`, `grep`, `find`, `head`, `sed`) was issued;
every build went through the resolved build commands; every CI action through `ci`; every script through the executor.
No `git stash`, `git restore`, `git checkout --`, rebase or forced push. Two mutations of committed code were made to
capture `mutation-after` evidence and reverted by the same edit tool (the working tree was clean before each push and
is clean now). Two test runs used the golden-regeneration property and the regenerated files were reviewed by hand and
committed. The `pr comments` output was read after every push.

`executor-skew: match` (0.1.2266 / 0.1.2266). `spec_source: ledger_worktree`, `spec_differ` absent.

## Build server

Setup preflight: **down** (`unreachable`), and it stayed down for the whole run. Every build — 21 in all — resolved
`requested=auto, resolved=in_process, mechanism=in_process_fallback, reason=unreachable`, so no job reached the daemon;
no build fell back from a routed attempt and no launch fault was retried. No `killed` job. The per-build `[BUILD-SERVER]
resolved build` line named the same mechanism every time.

## Residue

- The unit adapter, the facade method and the change-map adapter stay with PLAN-V2-292 and PLAN-V2-78, as the spec's
  binding cut decides; the specification keeps their requirement.
- `plugin_version` is `unknown`: the resolve result carried no plugin version on this harness.
- The browser half of `PM-WATCH-DSL-38` remains open in `doc/implementation-watch/workflow-dsl.adoc` and is the web
  app's in `pm-mcp-clients`.
