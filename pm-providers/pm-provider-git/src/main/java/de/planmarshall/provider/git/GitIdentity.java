/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git;

import de.cuioss.git.document.core.GitIdentity.Lookup;
import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import java.io.IOException;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Repository;

/**
 * The part of the identity rules that belongs to the contract rather than to the foundation (PM-WATCH-GEN-59).
 * <p>
 * The classification of a revision name is the library's: {@code de.cuioss.git.document.core.GitIdentity} decides
 * whether a string is a full commit id, exactly one reference, an abbreviated id, two references or nothing, and
 * refuses a name it cannot resolve as exactly one identity. What stays here is what the library dropped as a term
 * of PM-MCP — the runtime reference {@code refs/pm-mcp/<name>} — and the one revision helper the project reads
 * share, whose outcomes are the contract's.
 * <p>
 * Specification: {@code doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc} (Git Identities).
 *
 * @since 0.1
 */
@UtilityClass
public final class GitIdentity {

    /** The prefixes of the references the runtime writes. */
    static final String RUNTIME_REF_PREFIX = "refs/pm-mcp/";

    /**
     * @param name the name of the runtime ref
     * @return the full ref of the runtime, {@code refs/pm-mcp/<name>}
     */
    public static String runtimeRef(String name) {
        Objects.requireNonNull(name, "name");
        return RUNTIME_REF_PREFIX + name;
    }

    /**
     * Whether the name is a runtime reference, {@code refs/pm-mcp/<name>}.
     *
     * @param ref a full reference name
     * @return whether it is a reference of the runtime
     */
    public static boolean isRuntimeRef(String ref) {
        return Objects.requireNonNull(ref, "ref").startsWith(RUNTIME_REF_PREFIX);
    }

    /**
     * The commit a revision names, through the identity checks of the contract. This is the one revision helper of
     * {@code merge-base}, the tree listing, the blame and the capture operations: an ambiguous name is
     * {@link GitOutcome#AMBIGUOUS}, an abbreviated id {@link GitOutcome#NOT_FOUND} (never widened to the one object
     * it may currently match), an unresolvable one {@link GitOutcome#NOT_FOUND}, and a full commit id that reaches
     * another commit {@link GitOutcome#IDENTITY_MISMATCH}. A full {@code refs/...} name resolves like any other ref.
     *
     * @param repository the repository
     * @param revision   the revision string
     * @return {@code OK} with the commit id, or the refusal
     * @throws IOException if the object store cannot be read
     */
    static GitResult<ObjectId> resolveCommit(Repository repository, String revision) throws IOException {
        GitResult<Lookup> lookup = de.cuioss.git.document.core.GitIdentity.lookup(repository, revision);
        if (!lookup.isOk()) {
            return GitResult.of(Objects.requireNonNull(lookup.outcome()), Objects.requireNonNull(lookup.detail()));
        }
        Lookup resolved = Objects.requireNonNull(lookup.value());
        if (de.cuioss.git.document.core.GitIdentity.isAmbiguous(resolved.resolution())) {
            return GitCoreMapping.ambiguous(revision);
        }
        if (resolved.resolution() == de.cuioss.git.document.core.GitIdentity.Resolution.ABBREVIATED_COMMIT_ID) {
            return GitCoreMapping.abbreviated(revision);
        }
        ObjectId commit;
        try {
            commit = repository.resolve(revision + "^{commit}");
        } catch (MissingObjectException _) {
            // a full id the repository does not hold is an unresolvable revision, not a transport failure
            return GitCoreMapping.unknownRevision(revision);
        }
        if (commit == null) {
            return GitCoreMapping.unknownRevision(revision);
        }
        if (resolved.resolution() == de.cuioss.git.document.core.GitIdentity.Resolution.FULL_COMMIT_ID
                && !commit.name().equalsIgnoreCase(revision)) {
            return GitCoreMapping.identityMismatch("the pin " + revision + " reached " + commit.name());
        }
        return GitResult.ok(commit);
    }
}
