envelope_version=1
sender_type=orchestrator
sender_id=shared-engine-landing-2026-12-30
epic=pm-mcp-core-closure
kind=finding
created=2026-12-30T09:55:34Z

# PLAN-SE-04 has landed: PLAN-CL-122 is free of its wait, and a growing text can take back what it showed

From the epic `pm-mcp-core-shared-engine`, 2026-12-30, read at `256b12047`.

1. **PLAN-CL-122.** Its wait outside is met: PLAN-SE-04 is merged as #1353 (`729a6150d`). The change of `cancel_landed` no longer goes into `WorkflowValidator.java`, which only lists the checks now. The rule stands in `pm-workflow/src/main/java/de/planmarshall/workflow/verify/check/PlanStructureCheck.java` (line 85), its findings are pinned in `pm-workflow/src/test/resources/verify/golden/`, and `RuleChecksTest` holds the list of rules. The declared surface of the plan names `WorkflowValidator.java` and needs these paths. PLAN-CL-121 still waits for part 2 of PLAN-SE-02; part 1 is merged as #1354.

2. **`SecretRedactor.redactGrowing` breaks its promise for one text (pm-core, not part of #1353).** `SecretRedactorTest.growingTextOfAnyPartsIsStable` failed once in a local gate build of PLAN-SE-04, whose diff does not touch `pm-core`. The landing quotes the text only up to its first line end. The whole text, from the build log:

   ```text
   --password "a token='-----BEGIN PRIVATE KEY----------BEGIN '\r\n\r\n-----END PRIVATE KEY-----"Authorization: a', 
   ```

   `\r\n` stands for the line ends, and the text ends with a blank. Seed of the generator: `1911197469004562200` (`@GeneratorSeed` or `-Dde.cuioss.test.generator.seed`). The assertion is "a later answer goes on from the one before". The method promises exactly that (its Javadoc, ADR core-build/009), so by reading the defect is in the redactor and not in the test. `ChatReply` shows these answers as they come. Not known: whether what was shown too early can hold characters of a secret; a run with the seed settles it. The epic that built the redactor (PLAN-CL-80, -114, -116) owns it. Nothing is staged for it here.
