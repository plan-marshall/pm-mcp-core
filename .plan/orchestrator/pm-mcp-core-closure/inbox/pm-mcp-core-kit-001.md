envelope_version=1
sender_type=orchestrator
sender_id=pm-mcp-core-kit
epic=pm-mcp-core-closure
kind=finding
created=2026-12-25T17:00:18Z

# The listing of withheld secret files misses a project root inside a wholly ignored directory

Found on 2026-12-25 by the reading of the landing of PLAN-KIT-13 (#1241, `71bbc472e`); it is older than that landing (#1229) and belongs to `pm-provider-git`, which PLAN-CL-107 (#1243) rewrites.

- **Input**: a project root (or a further root of a grant) that lies inside a directory an enclosing repository ignores as a whole, and has no `.git` of its own.
- **Path**: `GitWithheldFiles` asks the enclosing repository; `WorktreeStatusReader.ignoredEntries` (`:104-105` at `71bbc472e`) reports the ignored directory as one entry ending in `/` and does not enter it; `GitWithheldFiles.read` (`:148-153`) skips such an entry.
- **Effect**: no `.env`, `*.pem` or `*.key` of that root is listed, so none is withheld, and nothing says so.
- **In #1243**: read at the branch head on 2026-12-25, the gap is still there; the branch enters a nested repository, not a plain directory.
- By reading only, not run. No test covers the case. Whether a project root can lie there is for the owner of the rule to say; a refusal with a reason would do as well as a listing.

Also settled: the landing of PLAN-KIT-13 asks #1243 to keep its fix for the `git-core` SNAPSHOT that no longer searches parent directories; the branch already has an equal one (`enclosingRepository`).
