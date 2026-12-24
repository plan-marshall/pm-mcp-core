envelope_version=1
sender_type=plan
sender_id=rb-cl-103-knowledge-search
epic=pm-mcp-core-closure
kind=landing
created=2026-12-24T17:23:39Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-103-knowledge-search
epic=pm-mcp-core-closure
pr=#1220
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=5
review_body_findings_handled=5
sonar_open_new_issues=0
```

# Landing PLAN-CL-103 knowledge search

Merged as `13eaeb58f` through the merge queue (pull request #1220, head `29b7a1353`). Worktree removed, branch
`feature/cl-103-knowledge-search` pruned locally and on the remote, main checkout at `13eaeb58f`.

## Standing rules

Revision s6 (2026-12-22). Rules of the spec: R02, R05, R06, R07, R08, R10, R11, R12, R15, R19, R20, R24.

- R10: tests written with the code; every behaviour test fails at the merge base `459a49685`, where the package
  `workflow.knowledge`, `DecisionLogs.revision()` and `AdrLandingNumbers.fileNumber/titleText` do not exist (the
  test sources do not compile there).
- R11: `pm-workflow/doc/adr/workflow-knowledge/` did not exist at `origin/main`; ADRs 001 to 006 are its first numbers.
- R12: no log record was needed.
- R19: two files outside the declared surface were changed, see Decisions.
- R20: skills read: persona-implementer, java-core, junit-core, cui-testing, java-null-safety, java-lombok,
  java-security, javadoc, ref-asciidoc; traced-implementation from `origin/main` of the documentation repository.
- Executor skew: executor 0.1.2311, lane 0.1.2316 (last number only, distance 5).

## Deliverables

One pull request: #1220.

1. ADRs read into records: `AdrFiles`, `AdrRecord`, `ModuleMentions`; `AdrLandingNumbers.fileNumber/titleText` shared. Done.
2. Sources and in-memory index: `LessonSource`, `AdrSource`, `DecisionSource`, `KnowledgeIndex`, `FileStamps`;
   `DecisionLogs.revision()`. Done.
3. Query, bounds, ranking: `KnowledgeQuery`, `KnowledgeRanking`, `KnowledgeSearch`, `KnowledgeAnswer`. Done.
4. Record in force ahead of the replaced one. Done.
5. Redaction, untrusted mark (`FactsTrust`), one row in `doc/plans/owed-outside.adoc`, developer guide
   `pm-workflow/doc/developer/workflow-knowledge.adoc`, ADRs `workflow-knowledge/001` to `006`, watch item
   `PM-WATCH-STORE-69` (count 56 to 57), Traceability of PM-TOOL-3, index row `knowledge-search` (`done`), README
   lines. Done.

Builds at the head `29b7a1353`: `verify -Ppre-commit` green with nothing rewritten, `verify -Pcoverage` green.
`pm-workflow`: 6619 tests at `da427dbf6`. The roadmap item of Milestone 12 stays open.

## Hypotheses

- `FileInventorySource` supplies the tracked files: CONFIRMED (`pm-core/.../discovery/FileInventorySource.java:41`).
- A reader of the untrusted mark of a facts snapshot exists: REFUTED. `DecisionFacts`
  (`pm-core/.../store/DecisionFacts.java:86`) only writes. The search takes a port `FactsTrust`; whatever it does not
  answer as trusted is marked. The reader is owed to the assembly (register row).

## Findings

- sonar_open_issues: 0 at the head `29b7a1353`; quality gate OK (new coverage 93.4 %, all ratings 1). Five findings
  appeared on the way and were fixed, none dismissed: `java:S6885`, `S135`, `S3457` (first read), `S8786`, `S2184`
  (second read, caused by the review fixes; `S2184` is typed bug and failed `new_reliability_rating` on `c0b313887`).
- FALSE PREMISE of the spec: one ADR title form. Of 1018 ADR files at `459a49685`, 131 have another title form
  (`= ADR core-architecture/001: …`, `= 008: …`, `= 001 — …`) and 9 give status and date as `Status::`/`Date::`
  lines. The reader takes the first title line and strips the numbering by the shared pattern first, then by a
  general one (ADR `workflow-knowledge/004`); `AdrFilesTest.repositoryAdrsAreReadWithoutReport` reads the real files.
- `DecisionLogs.project` reads all logs at once and tells nothing about change: the decision logs are one index unit,
  and `revision()` was added to the port.
- No `pm://` resource exists for a lesson or an ADR: their links are paths. An archived plan's log has no resource
  either: its link is the path `archive/<id>/decision-log.jsonl`.
- `LessonSubmission` does not screen a lesson for secrets (CodeRabbit): lesson title and body are now redacted by the
  search like decision texts.
- Review-gate reported `review_body_findings_total: 0`; the review body of CodeRabbit held 5 findings (2
  architecture, 3 "low value"), all answered in one comment on the pull request. Own count: 5 of 5.
- The watch counter of `STORE` in `doc/ImplementationWatch.adoc` read 56 while the file held 52 items before this
  plan; it was raised by one to 57 and the older difference left as found.
- The asciidoc link check reports every sibling link into `plan-marshall-documentation` as broken when run in a
  worktree, because no sibling checkout stands beside a worktree; the links have the form of the existing guides.

## Decisions taken without asking

- No `Co-Authored-By` trailer on the commits: the session's instruction forbids attribution lines and overrides
  `CLAUDE.md`, _Git Workflow_, which asks for `Co-Authored-By: plan-marshall <noreply@cuioss.de>`. The squash
  commit `13eaeb58f` on `main` is the queue's.
- R19: `DecisionLogs.java` and `ProjectDecisionLogs.java` (listed read-only by the spec) gained `revision()`,
  because nothing else lets the index skip an unchanged log without a second reader of the store layout.
- Index units: one lesson file, one ADR file, all decision logs together (ADR 003). A reading that names something
  not searched is not kept and is made again by the next query. A lesson stamp holds the stamps of the sidecar and
  journal of its scope; an ADR stamp a SHA-256 of the listed paths and the completeness of the listing.
- `module` blank or above 200 code points is refused like `q`.
- A hit and its record in force are listed together or not at all; when both no longer fit, the list ends.
- `total` counts the matches of the query; a record in force that was pulled in is not counted, and its excerpt is
  the start of its text.
- A hit is marked untrusted also when the successor it names is. A decision of a role or a quorum is marked unless
  its facts are answered as trusted, with or without a rationale (the spec names the rationale only).
- The own id of a record (without scope or directory) is searched as a title word; the scope name is not.
- Against an incomplete listing of the tracked files a successor is named only by a link, not by a number alone.
- The last tie-break is the key of a record (for an ADR its path), not the identifier: 10 ADR identifiers are not
  unique in this repository.
- `WorkflowGenerators` was not extended (the spec allowed an append); the fixture draws words from `CoreGenerators`.
- Commits no reviewer saw: `3b05dc541` (two Sonar fixes), `260abe448` (listing encoding, CodeRabbit's follow-up)
  and the merge of `main` `29b7a1353`. CodeRabbit's review is of `7798faa1d`
  (`review_complete_after_handling`).
- Sourcery (optional) refused the size (3815 changed lines over its limit of 2500); no split.
- `main` moved once during the gates (`1e5cc97ef`, PLAN-AR-30): merged, gates 1 and 3 to 5 passed again.

## Questions asked

None.

## Residue

- A lesson the digest sidecar lists but whose file is gone is neither searched nor named (CodeRabbit, declined in
  the thread): it needs an id-only listing of `LessonStore` in `pm-core`, then `deleted_out_of_band` in
  `notSearched`. Stated in ADR `workflow-knowledge/003`. Follow-up.
- Checkout confinement of the ADR reader is checked before and after the read; a directory exchanged and restored
  within one read is not excluded. A stable checkout for the read is the assembly's to give. Not in the register
  row; follow-up.
- Until the assembly implements `FactsTrust`, every decision of a role is marked untrusted (register row).
- No dedicated test for a path with a newline in the listing digest (`260abe448`).
- Self-review findings left as they are: the title is the first `= ` line also inside a listing block (ADR 004
  states the rule); "two runs give the same order" is shown on one instance in one JVM.
- Runbook: see the message to the user (queue waits, a second Sonar read after review fixes, the worktree link check).
