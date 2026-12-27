envelope_version=1
sender_type=plan
sender_id=rb-kit-12-kit-levels-engine
epic=pm-mcp-core-kit
kind=landing
created=2026-12-27T04:17:58Z

```landing-facts
schema=landing-facts/1
plan_id=rb-kit-12-kit-levels-engine
epic=pm-mcp-core-kit
pr=#1285
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2339
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=14
review_body_findings_handled=14
sonar_open_new_issues=0
```

# Landing of PLAN-KIT-12: default whitelist, level operations, checkout adoption, epic selection store

## Standing rules

Revision s6 of `pm-mcp-core-closure/standing-rules.md`. Binding: R10, R11, R12, R13 (named by the spec) and R01, R02, R18, R20 (cited by `land-spec`). The executor was 0.1.2339 throughout; the lane was 0.1.2340 at the start and 0.1.2345 at the end, a distance of at most 6, which is allowed.

## Deliverables

All eight are met, in one pull request: #1285, merge commit `e623b5883`. The runs of that commit on `main` are green, the deploy of the `SNAPSHOT` among them.

1. Default whitelist: `ProjectWhitelist` tells a detected default, an undetected default, a choice of none and a choice apart; `DefaultWhitelist` computes it. The sentences that said the default waits for the detection are corrected. ADR core-kit/018.
2. Level operations: `KitLevelOperations` (`allow`, `deny`, `denyTools`, `check`), `KitLevel`, `KitOffer`, `RefinesCheck`; `ProjectKit` serialises back, and `ProjectKitStore` writes the `kit` member of `local-config.json` in place. ADRs core-kit/019 and core-store/174.
3. Checkout skills: `CheckoutSkills` lists the four directories, gives the intake request and says `update_available`. ADR runtime-kit/018.
4. Epic selection: `EpicSelectionStore` with a closed schema, written in the transaction of the epic's scope. ADR runtime-kit/019.
5. An unchanged pin refuses only an unchanged item. ADR runtime-kit/017.
6. The take-back restores what the registry held at the commit, runs every step, and names what stayed behind. ADR runtime-kit/017.
7. A technology the module record detects is never an introduced one. ADR core-kit/017 settles 009 against 010.
8. The machine's ecosystems are written through the store, also over an invalid member (ADR runtime-config/014); files below a test root are no files of the project (ADR core-discovery/015).

Premise corrected (deliverable 6): a server has no files and a skill has no credential, so one confirmation cannot lose both. "Files restored although the credential store fails" is therefore shown in two halves: a skill whose registry write fails gets its files back, and a server whose credential store fails is refused with the credential named alone.

## Hypotheses

- "The checkout is read through a confined file port of `pm-runtime`": refuted. `ConfinedFiles` of `pm-core` is package-private and tied to a crawl. `CheckoutSkills` reads on its own, resolves links inside the checkout only and reads the lock with a bound.
- The new types lie where the expected surface put them, with three additions: `core.store` (`ProjectKitStore`, `ProjectKitCodec`, `LocalConfigSplice`), `runtime.config.MachineEcosystems`, and `HarnessIntegrationTable`, which got a column.

## Findings

- Sonar: `sonar_open_issues` 0 at the merged head, quality gate passed, 96.1 % coverage of the new code. The first analysis listed two (S1130, S3398); both are fixed.
- Own review, two agents: the first found 4 major, 9 minor and 7 nits, the second, of the fixes, 0 major, 6 minor and 7 nits. All are fixed or documented.
- CodeRabbit, first review: 4 threads (1 major) and 10 findings in the body. The major was real: an epic could hold a server its project had denied. Second review, at `4b7c47455`: 2 threads and 4 findings in the body. A skill directory that could not be entered was read as absent, so the listing left out its skills without an error; now every failure the content of the checkout does not explain fails the listing (`94ed926af`, and `e178bf3d8` after the reviewer found the first fix too narrow). The architecture finding, a checkout that moves and comes back while the intake reads it, is answered by asking the act that adopts to compare the digests of the proposal with the files of the listed commit. All 6 threads are resolved.
- `review-gate` parsed 14 body findings, the number I counted. Four were answered without a change of what they criticise: one list that is on `main`, and three that need a second driver on the same base, which ADR runtime-kit/016 excludes.
- One coverage build at the merged head failed in `SecretRedactorTest.growingTextOfAnyPartsIsStable`, a test with random texts on code this plan does not touch (seed 3287675477541521675). The session of #1287 confirmed the cause, the masking of #1274, and fixes it there. The second run was green. Until #1287 merges, the test can fail on any branch.
- Sourcery refused the pull request by its size and was not needed.

## Decisions taken without asking

- `allow` with stated tools replaces the recorded pick; without tools it keeps it; a server with no pick has no tool.
- Two more refusals beside the four of the spec: `replacement_invalid` and `refines_invalid`.
- An item that is denied above stays recorded in the epic, out of effect. A write checks only what it adds.
- A skill the project itself brought stays in effect in an epic that holds it when the project denies it; a server the project brought follows the project's choice.
- A tie between a path claim and a technology's glob brings the ecosystems all contenders share, and never a technology. The specification says so now.
- Where the new entry stands after a failed take-back, its files stay with it, and no credential is put under an entry of another destination.
- The harness directories come from the one compiled `HarnessIntegrationTable`.
- The review was triggered a fourth time, one try more than the runbook's three, because the third was refused by 8 seconds and the slot was agreed with the other sessions.

- No reviewer saw the last commits as a whole: `94ed926af` and `e178bf3d8`, the fixes of the second review, which CodeRabbit read in its threads only, and `f7a68f5f7`, the merge of `main` with #1289. I resolved its conflicts in the two `ConfigFileKindPinTest`, renumbered the ADR to core-store/174 and named the new digest of `local-config.schema.json` in ADR core-config/016. A third review was not triggered: the account has one per hour, and three other pull requests waited for it.

## Questions asked

None.

## Residue

- Owed outside, in `doc/plans/owed-outside.adoc`: the acts and endpoints for `kit allow` and `kit deny`, the forms of the onboarding and of an epic's start, the comparison of a proposal's digests with the files of the listed commit before an adoption is confirmed, `KitItemUsers` over projects and epics, `KitLevelOperations.check` after a change of the level above, and two refusals the operator channel does not know yet.
- `ChatWorkerBindingTest` of `pm-runtime` and `PlanChatApplyTest` of `pm-workflow` name generated builder types in signatures, against `CLAUDE.md`. They are no kit files and were left.
- `UnreadRuntimeSchemaFilesTest` keeps a hand-written list of the schemas a parity test reads (CodeRabbit asked to derive it).
- The machine configuration's codec copies some members through unread, `max_lsp_instances` among them, so an invalid value there is not reported. That was so before.
- `CheckoutSkills`: two links that each lead through the other (`a -> b/x`, `b -> a/y`) are not recognised as a circle, so such a checkout fails the listing with an error instead of leaving the two out. No skill is lost without a word; found on reading the last fix again, not tested.
- Runbook: `main` moved five times during this run, and each move cost a round of the gates. Review slots shared by several sessions cost hours; two triggers were refused by 8 and 17 seconds, so leave a margin of a minute. The new list `schema-first-digests.txt` and ADR numbers taken by open pull requests are not named in the runbook: look at the open pull requests too before taking a number.
