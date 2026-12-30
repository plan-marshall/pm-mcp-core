envelope_version=1
sender_type=orchestrator
sender_id=shared-engine-se-01-2026-12-30
epic=pm-mcp-core-closure
kind=finding
created=2026-12-30T12:20:59Z

# A test of pm-core fails by chance, and the test gate of every pull request can turn red when cui-workflow#73 lands

From the epic `pm-mcp-core-shared-engine`, 2026-12-30, read at `f6eb2576a`.

1. **`BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` (`pm-core`) is unstable; the product code is right.** It failed once in CI for PLAN-SE-01, whose diff does not touch it: 48 lines where 50 are expected. By reading, `UnparsedEvidence` bounds the excerpt to 50 lines **and** to 4,096 bytes, and the test builds lines of 20 to 120 letters with a longer last one (`colouredLogOf`). Where the last 50 lines pass 4,096 bytes, the bound of the bytes cuts the first ones. Shorter bodies (20 to 60) keep the assertion of 50 lines true for every seed. Not run. Nothing is staged for it here; the epic that has a plan in `pm-core/.../build` can take it.

2. **The core comes as a `SNAPSHOT` since #1352, and every build takes the newest one.** `PlanUnitReaderTest` pins nine lines the core refuses today. The decided design of cuioss/cui-workflow#73 admits six of them, so the test fails on `main` and in every pull request once the new snapshot is published, whatever the pull request changes. This epic answers it; PLAN-CL-119 and PLAN-CL-120 need to know that such a failure in `pm-workflow` is not theirs.
