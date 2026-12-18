envelope_version=1
sender_type=orchestrator
sender_id=coverage-item-generator-2026-12-18
epic=pm-mcp-core-closure
kind=finding
created=2026-12-18T14:09:44Z

# The coverage-item tests generate names the record refuses (test-data finding)

Source: a CI run of `pm-mcp-core` (pull request #1064) failed once in `CoverageVerdictTest.freezesTheLowCoverageList`
and passed on the re-run. The failure is not flakiness of the code under test: the test generates input that the
contract of `CoverageItem` refuses. The code was not touched. Checked against `main` at `fd1e645cb`.

## The finding

- `CoverageItem` refuses a blank name: `pm-core/src/main/java/de/planmarshall/core/build/CoverageItem.java:48`
  (`name.isBlank()` throws `IllegalArgumentException`). The refusal is right and stays.
- Three tests build the name with `Generators.nonEmptyStrings()` of `cui-test-generator` 3.0.2. That generator is
  `StringGenerator(1, 30)` over the characters 32 to 126, the space included. It produces a non-empty but blank name
  (for example one space) with a probability of about 1 in 2,800 per call, and the build then throws.
  - `pm-core/src/test/java/de/planmarshall/core/build/CoverageVerdictTest.java:97` (`item(double)`, used by
    `freezesTheLowCoverageList` and the other tests of the class that call it)
  - `pm-core/src/test/java/de/planmarshall/core/build/CoverageItemTest.java:38`
  - `pm-core/src/test/java/de/planmarshall/core/build/CoverageItemTest.java:52`
- The other uses of `nonEmptyStrings()` in `pm-core`, `pm-runtime` and `pm-provider-ci` were checked; their targets
  accept a blank value or prefix it (`CoverageRefusals` builds `"<format>: " + message`, `ValueTypesTest` prefixes
  `"x"`), so they are not affected today.

## Recommended actions

1. Generate the three names with `Generators.nonBlankStrings()`, which the module already uses in eleven tests. The
   implementation does not change.
2. Add a test to `CoverageItemTest` that a blank name (one space) is refused, if none covers it yet, so that the
   contract the generator must respect is itself pinned.
3. Check, with the same rule, every generator call whose value reaches a record that refuses blank values: a generator
   is chosen by the contract of its target, `nonBlankStrings()` where blank is refused. The epic decides whether this
   is a task of an open plan or a small plan of its own.
