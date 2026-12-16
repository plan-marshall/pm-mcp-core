envelope_version=1
sender_type=orchestrator
sender_id=brief-ingestion-2026-12-16
epic=pm-mcp-core-architecture
kind=finding
created=2026-12-16T14:33:21Z

# Module discovery: reactor-only trees of fixtures and test roots, ignored paths (code follow-ups)

## Where it comes from

The ingestion of `git-pkgs/brief` (analysis `doc/articles/brief-project-detection.adoc` in
plan-marshall-documentation). Its documents have landed: pm-mcp-core #1005 (merge `6146d0f81`, the specification and
watch item) and plan-marshall-documentation #262 (merge `3b627433a`, `PM-EXT-3`, the roadmap's Milestone 6 item). No
code was touched.

## Decision 1: fixture projects and test roots are reactor-only trees

Package `domain-extensions-and-architecture`, Milestone 6.

Target: a descriptor below a test root of a module whose root is an ancestor of it (the test roots a `pyproject`
declares; `src/test/` and every other `src/test*/` directory of a Maven or Gradle module), or below a directory named
`fixtures` or `testdata`, is a module only when a reactor of its build system names it, like build output today. Each
descriptor so excluded is a diagnostic naming its path.

Specification: `doc/specification/domain-extensions/03-module-discovery.adoc#reactor-only-trees` (inside
`#module-set`); watch `doc/implementation-watch/domain-extensions.adoc#PM-WATCH-EXT-49`; requirement `PM-EXT-3`.

Built today (pm-mcp-core `6146d0f81`):
- `ModuleDiscovery.java:105` names only `build`, `out` and `target` in `BUILD_OUTPUT_DIRECTORIES`.
- `isBelowBuildOutput` (`:266-273`) is the only reactor-only leg; it is used at `:237`, and `exclusionMessage`
  (`:275-281`) words the diagnostic for build output alone.
- A `pyproject` module's declared test roots are read (`:574`, `PyprojectParser.java:59-66`), but they play no part in
  the module set.

Evidence: plan-marshall tracks 25 fixture descriptors below `test/` (Maven, Gradle and npm fixture reactors with
members), and its root `pyproject.toml` declares `testpaths = ["test"]`. Under today's code, the Maven, Gradle and npm
fixtures would become modules.

## Decision 2: the crawl skips untracked, git-ignored paths

Package `domain-extensions-and-architecture`, Milestone 6.

Target: the crawl reads the ignored, untracked paths once per crawl, through `git.status` with ignored paths, and does
not descend into them.
- A tracked path that a `.gitignore` matches is still crawled.
- An untracked path that git does not ignore is still crawled.
- Where the ignored paths cannot be read, the crawl walks every path and records a diagnostic naming the cause.

Specification: `03-module-discovery.adoc#ignored-paths`, and the In-Process Crawl bullet, which now names two git
facts. Watch item: `PM-WATCH-EXT-49`.

Built today (`6146d0f81`):
- `descriptorFiles` (`ModuleDiscovery.java:667`) skips only `SKIPPED_DIRECTORIES` (`:102`: `.git`, `.gradle`,
  `.idea`, `.plan`) and the third-party trees (`:675-676`).
- The class Javadoc (`:50-51`) says that the one git fact the crawl needs is the caller's seam.
- The git contract already offers the status read: `GitOperations.status(StatusInput)` (`:62`), with
  `StatusInput(root, listIgnored)` (`:422`).

Evidence: plan-marshall ignores `.opencode/package.json` and has no root `package.json`, so today that file becomes an
npm module.

## Recommended actions

1. Take both decisions into one plan of the module discovery, or into a staged plan that already touches
   `ModuleDiscovery`. The epic decides how to cut the work.
2. The plan carries `PM-WATCH-EXT-49`. Its guard: a fixture project with a `pyproject` root whose test root holds
   Maven, Gradle and npm fixture reactors, plus a git-ignored `.opencode/package.json`, yields the root module alone.
   Matched controls: a named fixture reactor, a tracked ignored descriptor, and an untracked descriptor that is not
   ignored are each still a module.
3. The ignored-path read is a seam to the git contract, like the common directory. It is tested with values where the
   provider cannot be wired in.
4. The other part of this ingestion, the evidence of a detected technology (`kits/03-labels-and-match.adoc#technology-evidence`),
   is not sent here. Where it goes is decided separately.
