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

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.jspecify.annotations.Nullable;

import de.planmarshall.provider.git.GitOperations.GitCredential;

/**
 * The one place that maps this module's vocabulary onto the vocabulary of {@code git-core} (PLAN-PV-10 D2).
 * <p>
 * The contract of this module speaks the closed outcome list of {@code de.cuioss.git.document.core.GitOutcome}
 * since PLAN-PV-10: {@link de.planmarshall.provider.git.GitOperations} returns the library's
 * {@link GitResult} and {@link GitOutcome}, so the mapping is not spread over the operations. Two things are
 * mapped here and nowhere else:
 * <ul>
 * <li>the results of a local behaviour that the library has no outcome for. The library's list is the smaller
 * sub-set (the operator's decision of 2026-12-13); an outcome the library does not name is reported under the
 * library's nearest constant with a detail that opens with the name of the lost class, so a caller can still tell
 * a binary file from an I/O failure. A {@code REFUSED_BY_POLICY} of {@code fetch}, {@code push} and {@code fetchCommit}
 * names no class beyond {@code capability refused:} (identified from the reason tokens {@code RefusingFS} emits at the
 * resolved library version); for every other policy refusal (outside policy, non-URL, push-destination limit, redirect)
 * read the detail un-prefixed. The upstream request that would give the library those names and a public enumeration
 * of capability reason tokens is owed outside.</li>
 * <li>the transport credential of the contract onto JGit's {@link CredentialsProvider}, which every library
 * operation takes per call (GDR-CORE-7). The secret never leaves the provider.</li>
 * </ul>
 *
 * @since 0.1
 */
@UtilityClass
public final class GitCoreMapping {

    /** The detail prefix of a refused abbreviated commit id. */
    static final String ABBREVIATED = "abbreviated commit id: ";

    /** The detail prefix of a binary file that has no line attribution. */
    static final String BINARY_FILE = "binary file: ";

    /** The detail prefix of a line range outside the file. */
    static final String RANGE_REFUSED = "range refused: ";

    /** The detail prefix of a repository whose {@code HEAD} is unborn. */
    static final String UNBORN_HEAD = "unborn head: ";

    /** The detail prefix of a digest that could not be produced. */
    static final String UNAVAILABLE = "unavailable: ";

    /** The detail prefix of a capability the native variant does not serve. */
    static final String CAPABILITY_REFUSED = "capability refused: ";

    /**
     * The capability-refusal reason tokens emitted by {@code RefusingFS} at the resolved library version (not a closed
     * library contract; {@code JGitOperationsCapabilityTest} ties each entry to a real library stimulus).
     */
    static final Set<String> CAPABILITY_REASONS = Set.of("repository_hook", "process_execution");

    /**
     * Maps the contract's credential onto the provider the library takes for one call.
     *
     * @param credential the credential of the call; {@code null} when the call carries none
     * @return the provider, or {@code null} when the call carries no credential
     */
    public static @Nullable CredentialsProvider credentials(@Nullable GitCredential credential) {
        return credential == null ? null
                : new UsernamePasswordCredentialsProvider(credential.username(), credential.secret());
    }

    /**
     * The outcome of a revision the repository does not resolve, which the contract used to call
     * {@code UNKNOWN_REVISION}. The library names the constant {@link GitOutcome#NOT_FOUND}; the detail keeps the
     * lost class so a caller can still tell an unknown revision from a missing path.
     *
     * @param detail the refused revision or remote
     * @param <V>    the value type
     * @return {@link GitOutcome#NOT_FOUND} with the naming detail
     */
    public static <V> GitResult<V> unknownRevision(String detail) {
        return GitResult.of(GitOutcome.NOT_FOUND, "unknown revision: " + detail);
    }

    /**
     * The outcome of an abbreviated commit id, which the contract never widens to the one object it may match.
     *
     * @param revision the abbreviated revision
     * @param <V>      the value type
     * @return {@link GitOutcome#NOT_FOUND} with the naming detail
     */
    public static <V> GitResult<V> abbreviated(String revision) {
        return GitResult.of(GitOutcome.NOT_FOUND, ABBREVIATED + revision);
    }

    /**
     * The outcome of a path that is no regular file at the commit, which the contract used to call
     * {@code PATH_NOT_FOUND}.
     *
     * @param detail the path and the commit
     * @param <V>    the value type
     * @return {@link GitOutcome#NOT_FOUND} with the naming detail
     */
    public static <V> GitResult<V> pathNotFound(String detail) {
        return GitResult.of(GitOutcome.NOT_FOUND, "path not found: " + detail);
    }

    /**
     * The outcome of an ambiguous revision name.
     *
     * @param detail the ambiguous name
     * @param <V>    the value type
     * @return {@link GitOutcome#AMBIGUOUS}
     */
    public static <V> GitResult<V> ambiguous(String detail) {
        return GitResult.of(GitOutcome.AMBIGUOUS, detail);
    }

    /**
     * The outcome of a pin that reached another commit.
     *
     * @param detail the pin and the commit it reached
     * @param <V>    the value type
     * @return {@link GitOutcome#IDENTITY_MISMATCH}
     */
    public static <V> GitResult<V> identityMismatch(String detail) {
        return GitResult.of(GitOutcome.IDENTITY_MISMATCH, detail);
    }

    /**
     * The outcome of a capability the native variant does not serve, which the contract used to call
     * {@code CAPABILITY_MISSING}; the detail opens with the lost class, so a missing capability and a limit or policy
     * detail of the library are distinguishable.
     *
     * @param detail the refused capability
     * @param <V>    the value type
     * @return {@link GitOutcome#REFUSED_BY_POLICY} with the naming detail
     */
    public static <V> GitResult<V> capabilityRefused(String detail) {
        return GitResult.of(GitOutcome.REFUSED_BY_POLICY, CAPABILITY_REFUSED + detail);
    }

    /**
     * Maps a {@link GitOutcome#REFUSED_BY_POLICY} result from the library: capability refusals whose detail is one of the
     * reason tokens {@code RefusingFS} emits at the resolved library version carry the {@link #CAPABILITY_REFUSED}
     * prefix; every other policy refusal passes the library's detail through un-prefixed.
     *
     * @param detail the library detail
     * @param <V>    the value type
     * @return {@link GitOutcome#REFUSED_BY_POLICY} with the capability prefix when applicable, or the detail unchanged
     */
    static <V> GitResult<V> refusedByPolicy(String detail) {
        return CAPABILITY_REASONS.contains(detail)
                ? capabilityRefused(detail)
                : GitResult.of(GitOutcome.REFUSED_BY_POLICY, detail);
    }

    /**
     * The outcome of two histories without a common ancestor, which the contract used to call
     * {@code NO_COMMON_ANCESTOR}. The library's in-core merger names a history it cannot reconcile
     * {@link GitOutcome#CONFLICT}; the detail keeps the original class.
     *
     * @param detail the two revisions
     * @param <V>    the value type
     * @return {@link GitOutcome#CONFLICT} with the naming detail
     */
    public static <V> GitResult<V> noCommonAncestor(String detail) {
        return GitResult.of(GitOutcome.CONFLICT, "no common ancestor: " + detail);
    }

    /**
     * The outcome of a binary file, which the contract used to call {@code BINARY_FILE}; the library names no such
     * outcome, so it is an expected failure with the naming detail.
     *
     * @param detail the path and the commit
     * @param <V>    the value type
     * @return {@link GitOutcome#FAILED} with the naming detail
     */
    public static <V> GitResult<V> binaryFile(String detail) {
        return GitResult.of(GitOutcome.FAILED, BINARY_FILE + detail);
    }

    /**
     * The outcome of a line range outside the file, which the contract used to call {@code RANGE_REFUSED}.
     *
     * @param detail the range and the file
     * @param <V>    the value type
     * @return {@link GitOutcome#FAILED} with the naming detail
     */
    public static <V> GitResult<V> rangeRefused(String detail) {
        return GitResult.of(GitOutcome.FAILED, RANGE_REFUSED + detail);
    }

    /**
     * The outcome of a repository whose {@code HEAD} is unborn, which the contract used to call
     * {@code UNBORN_HEAD}.
     *
     * @param detail the failing step
     * @param <V>    the value type
     * @return {@link GitOutcome#FAILED} with the naming detail
     */
    public static <V> GitResult<V> unbornHead(String detail) {
        return GitResult.of(GitOutcome.FAILED, UNBORN_HEAD + detail);
    }

    /**
     * The fail-closed outcome of the worktree digest, which the contract used to call {@code UNAVAILABLE}.
     *
     * @param detail the failing step
     * @param <V>    the value type
     * @return {@link GitOutcome#FAILED} with the naming detail
     */
    public static <V> GitResult<V> unavailable(String detail) {
        return GitResult.of(GitOutcome.FAILED, UNAVAILABLE + detail);
    }
}
