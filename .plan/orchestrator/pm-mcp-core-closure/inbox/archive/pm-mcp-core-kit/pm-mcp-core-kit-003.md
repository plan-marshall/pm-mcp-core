envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-kit
epic=pm-mcp-core-closure
kind=finding
created=2026-12-26T15:50:02Z

# Two unstable tests, both with a known cause

Found by the run of PLAN-KIT-10 (#1264); the causes were re-read at `25dbf1c4e` on 2026-12-26. Both tests are older than that plan.

- **`BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap`** (`pm-core`), seed `-2926314963060185132`. `colouredLogOf` (`:378-386`) cuts the log with `setLength` at a fixed length. A cut directly after the `\r` of a line leaves an empty last line, and the excerpt then counts one line less than the expected fifty (`:367`). The landings of PLAN-CL-30 and PLAN-CL-83 report the same failure without a cause. Correction: cut at the end of a line, or end the log with a fixed line.
- **`OffTrackDetectorTest.editChurn`** (`pm-runtime`), seed `8947026320465393895`. `other` (`:342`) is drawn from `letterStrings(1, 12)` as `target` is, so the two can be equal. Correction: give `other` a prefix `target` cannot have.

The seeds make both failures repeatable. It fits a leftover plan; no plan of the kit epic touches either file.
