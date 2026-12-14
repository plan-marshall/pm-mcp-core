# Landing Analysis: PLAN-CL-81 — Epic landing linkage and mailbox seams

epic: pm-mcp-core-closure
workstream: WS-02
pr: #889 (merge commit `b1bd1d555`)

> Landing record, written by `analyze` on 2026-12-13 from the inbox message
> `rb-cl-81-epic-landing-linkage-and-mailbox-seams-001.md` (revision 0) after the claims were checked against git, the CI
> abstraction and the merged files. `review-gate`: 0 unresolved threads, 0 body findings, `merge_allowed: true`.
> `landing-check`: declared 39 / realized 47, `expansion_detected`. The lane's facts carry `total_tokens` and
> `plugin_version` as `unknown`, so `complete` is not claimed; the lane's own run ids, test counts and Sonar figure (0 open)
> were not re-measured here.

## Deliverable Fidelity vs Spec

| Deliverable (spec) | Verdict | Evidence |
|--------------------|---------|----------|
| D1 — landing envelope schema and record | shipped, with a specification gap | schema, codec, record codec and parity test present; the closed top level omits `size_before_fix` and `size_at_landing` that the spec names beside *Fix Balance* (L1-1); owned by PLAN-CL-85 deliverable 4. |
| D2 — landing store, kept envelope, delivery rules | shipped, with a correctness defect | present; `LandingStore.contains`/`find` answer absent for an unreadable line (L3-1). |
| D3 — epic linkage and enumeration | shipped | present; one Javadoc claim false (L3-4), one misleading name (L3-3). |
| D4 — mailbox delivery, outbox link, hidden-character table | shipped, with a correctness defect | present; the ownership gate is skipped on an unreadable status (L3-2). |
| D5 — resume anchor and statements | shipped, with a false documentation claim | present; ADR `core-store/101` calls `PM-WATCH-STORE-32` deleted, it is narrowed (L2-3). The row is correctly not flipped (PLAN-CL-84 still staged). |

Surface delta: 39 declared, 38 touched, 47 changed. One declared path untouched:
`doc/specification/phase-workflows/05-finalize-review-metrics-descriptor.adoc`. Nine paths added: `pm-core/README.adoc`, ADR
`core-store/101` (M), ADR `core-store/105` and `106` (A), `pm-core/doc/developer/core-text.adoc`, `LandingEnvelope.java`,
`ProjectStore.java` (adds the public `base()`, justified by `MailboxDelivery` and `OutboxSend`), `core/text/package-info.java`,
`LandingEnvelopeGenerator.java`. Boundary holds: no PLAN-CL-05/-06 file, no `pom.xml` change.

## Three-Layer Analysis

Read by one read-only leaf (`execution-context-level-3`, target from `orchestrator.analyze`), no build, no test run. The
orchestrator re-read at `b1bd1d555` the four majors below (the `LandingStore` listing and `append`, the `MailboxDelivery`
origin gate against `OutboxSend`, ADR `101` against `store-schemas.adoc:255`, the envelope members against spec 05:157 and
`store-schemas/03:107`). Points not re-read are the leaf's and are marked.

- **Verdict:** layer 1 — 1 major, 1 minor, 1 info; layer 2 — 1 major, 5 minor; layer 3 — 2 major, 6 minor (L3-5, L3-6, L3-7,
  L3-3, L3-4, L3-10), 2 info. No blocker.

### Layer 1 — Specified

- **L1-1 (major, re-read):** the envelope's top level is closed (`LandingEnvelopeCodec.java:107-109`, schema
  `additionalProperties: false`) and carries no `size_before_fix` or `size_at_landing`, which the spec states beside
  *Fix Balance* (`05:157`, `store-schemas/03:107`). An envelope that carries them is refused. The lane's hypothesis "the
  closed top level can be written from the bullets: confirmed" is overstated. **Owned:** PLAN-CL-85 deliverable 4 gives the
  fix-balance member its shape with both sizes and changes codec, schema and parity test together; no addition needed.
- **L1-2 (minor, leaf):** spec 05 is declared surface but untouched; `05:166` still says the envelope is validated against the
  closed JSON Schema, while the code never consults a schema.
- **L1-3 (info, leaf):** the five deliverables map to their spec text; no production schema validator was added.

### Layer 2 — Implemented

- **L2-3 (major, re-read):** ADR `core-store/101` rejected alternative 2 ends "the hazard the deleted watch item named" and
  drops the source link to `PM-WATCH-STORE-32`; the item is narrowed, not deleted, and stands at `store-schemas.adoc:255`.
  Low impact, a false claim.
- **L2-1 (minor, leaf):** the D2 sequence "read-back truncated or refused, retried, then kept" is not tested as a sequence;
  `LandingDeliveryTest` calls `decide()` on hand-built values.
- **L2-2 (minor, leaf):** the `PM-WATCH-DISP-14` guard is only indirect (`OutboxSendTest:163-183`); the lane's "five watch
  guards hold" is overstated.
- **L2-4 (minor, leaf):** `LandingRecordSchemaParityTest` pins the member lists and about eight refusals, not the outcome enum,
  figures, `late_findings` members, `prs` bounds or the quality-report rules; "fails when the codec or either schema changes
  alone" is overstated.
- **L2-5 (minor, leaf, unverified rendering):** the resume-anchor statement is a `*` list inside a table cell
  (`model-work/08:327-331`).
- **L2-6 (minor, leaf):** the outbox "indeterminate" test uses an absent epic, not a corrupt header.

### Layer 3 — Correct

- **L3-1 (major, re-read, fail-open):** `LandingStore.find` is built on `list().records()`, which drops a line the strict codec
  refuses; `contains` is `find(...).isPresent()` and `append` refuses a repeated plan only through `find` (`:84`). A corrupt
  landing line of the plan reads as absent, so `append` admits a second record and `LandingDelivery.reconcile` (`:228`)
  delivers the kept envelope again. The Javadoc says "empty when the store records none or refuses it" and ADR `104` says
  `list()` reports an unreadable line. No test covers it.
- **L3-2 (major, arguable, re-read):** `MailboxDelivery.originRefusal` returns no refusal when the target's status is unreadable
  (its own Javadoc: "an unreadable status is fail-open"), where `OutboxSend` refuses the same case; `PlanLocation.Unreadable`
  is accepted too. The row, location and origin checks run before the lock (TOCTOU window).
- **L3-3 (minor, leaf):** `Resolution.reachesAnInbox()` is true for `INDETERMINATE`.
- **L3-4 (minor, leaf):** the `EpicEnumeration` Javadoc says an epic never lists itself among siblings; `siblings()` keeps the
  active self entry and the test asserts it.
- **L3-5 (minor, leaf):** `readFact` checks provenance, not the value, and merge-fact presence is keyed on `outcome`.
- **L3-6 / L3-7 (minor, leaf):** `rowRefusal` classifies by a substring of an exception message; `reconcile` checks `contains`
  outside the lock.
- **L3-8 (info, leaf):** `HiddenCharacters` matches the table; ZWJ is refused as `Cf`, against the watch item's own matched
  control (the lane flags it as an open operator question); `OutboxSend:158` also refuses LF, CR, U+2028 and U+2029 in a summary.
- **L3-9 (info, leaf):** `ProjectStore.base()` is justified.
- **L3-10 (minor, leaf):** three Javadoc slips ("The The", a wrong `@param`, a comment naming checks it does not make).

## Leftovers

Placed on the operator's standing rule of 2026-12-13 (a leftover goes into a staged plan on a similar location): L1-1 is owned by
PLAN-CL-85 deliverable 4; L3-1 became PLAN-CL-91 deliverable 3, L3-2 deliverable 4, L2-3 a correction inside deliverable 1 (the
plan now has four deliverables). The minors stay in this record. Open for the operator: the ZWJ question of the lane
(L3-8), and the two operator decisions at the outlines of PLAN-CL-91 (D1 and D4).
