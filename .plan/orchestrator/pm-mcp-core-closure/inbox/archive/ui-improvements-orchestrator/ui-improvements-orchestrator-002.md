envelope_version=1
sender_type=orchestrator
sender_id=ui-improvements-orchestrator
epic=pm-mcp-core-closure
kind=finding
created=2026-12-14T09:50:26Z

A store-schema request of the web client (pm-mcp-clients, epic ui-improvements-2, plan PLAN-6 "identity marks"), decided by the operator on 2026-12-13 and 2026-12-14. The web app and the terminal client cannot keep or check it alone: the mark of a project and of an epic is to be kept by the runtime, so every client shows the same mark and uniqueness is checked in one place. Nothing here asks for a change before the owning plan is outlined; each item asks that the plan states the answer so the clients can build against it. Read from the clients' side only; the orchestrator of this epic has not read core's store schemas, so the field names below are the clients' proposal and core owns the final words.

What a mark is (the clients draw it; colour values and glyph drawings are theirs, not core's):
1. A project's mark is two letters in one of ten identity colours, or a glyph the operator picked instead of the letters. The letters are always present and never empty; they stay the mark's name when a glyph is shown.
2. An epic's mark is two letters and a colour: by default a tone of its project's colour, or any of the ten identity colours the operator chose when starting the epic or later in its settings.

The fields asked for:
3. On the project's record: `letters` (two characters), `colour` (one of ten hue names: indigo, ocean, lagoon, pine, moss, ochre, rust, brick, plum, slate), `glyph` (a glyph name from a set of 24 the client draws, or absent; absent means letters).
4. On the epic's record: `letters`, and `colour` as either `tone:<n>` (n from 1 to 6, a tone of the project's hue) or a hue name.
5. Machine-local, the operator's decision of 2026-12-14: the fields belong to this machine's records (the project's enrolment record and the epic's machine-side record), not to the committed project configuration or to the epic ledger, because uniqueness is among this machine's active projects and the colour is the operator's choice, not the team's.

What the runtime does:
6. It proposes the letters and the colour. Letters: split the id (an epic's title) into words, drop the leading words it shares with other active projects (epics of the project); one word left gives its first letter and its next consonant, two or more give their initials, none left gives the initials of the whole id; when the pair is taken, the next consonant, then the next letter, then a letter and a digit. Colour of a project: the least-used colour among the active projects of the machine. Tone of an epic: the first of six tones that no active epic of the project uses; from the seventh active epic the tones repeat.
7. It refuses a pair that is in use, with the free alternatives (for example "pm-mcp-core uses CR. Free pairs: CI, CN, C2."). Letters are unique among the active projects of the machine, and an epic's among the active epics of its project. The pair of an archived project or an ended epic is free again. Two projects may pick the same glyph and the same colour; only the letters must be unique.
8. Where the values are set: the project onboarding's step "Identity" (`project.identity`), the epic's step "Ready" (`start-epic.ready`), and a change in the project's and in the epic's settings, each with the event that announces the change.

What the clients ask core to state in its plan: the names of the act and of the refusal; the event names; which plan of pm-mcp-core-closure takes it; and whether the proposal is computed by the act or by a read the form calls before it (the clients' mock proposes by the rule above until core answers).

What this does not ask: a glyph's drawing, any colour value, the sizes. The full scheme, with the reasons and the board, is in the clients' plan: pm-mcp-clients `.plan/orchestrator/ui-improvements-2/plans/PLAN-6-identity-marks.md` (sections "The Agreed Scheme" and "The Request to Core"), main of 2026-12-14. The clients' deliverable that builds against this answer does not start before the outline of PLAN-6 reads core's reply.
