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
import java.util.Optional;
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
 * a binary file from an I/O failure. The upstream request that would give the library those names is owed
 * outside.</li>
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
     * {@code UNKNOWN_REVISION}.
     *
     * @param detail the refused revision or remote
     * @param <V>    the value type
     * @return {@link GitOutcome#NOT_FOUND}
     */
    public static <V> GitResult<V> unknownRevision(String detail) {
        return GitResult.of(GitOutcome.NOT_FOUND, detail);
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
     * @return {@link GitOutcome#NOT_FOUND}
     */
    public static <V> GitResult<V> pathNotFound(String detail) {
        return GitResult.of(GitOutcome.NOT_FOUND, detail);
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
     * The outcome of a remote the policy does not admit, or of a remote without URLs, which the contract used to
     * call {@code REMOTE_ORIGIN_MISMATCH}.
     *
     * @param detail the refused remote
     * @param <V>    the value type
     * @return {@link GitOutcome#REFUSED_BY_POLICY}
     */
    public static <V> GitResult<V> remoteRefused(String detail) {
        return GitResult.of(GitOutcome.REFUSED_BY_POLICY, detail);
    }

    /**
     * The outcome of a capability the native variant does not serve, which the contract used to call
     * {@code CAPABILITY_MISSING}.
     *
     * @param detail the refused capability
     * @param <V>    the value type
     * @return {@link GitOutcome#REFUSED_BY_POLICY}
     */
    public static <V> GitResult<V> capabilityRefused(String detail) {
        return GitResult.of(GitOutcome.REFUSED_BY_POLICY, detail);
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

    /**
     * The outcome of a push the remote refused, which the contract used to call
     * {@code REJECTED_NON_FAST_FORWARD}.
     *
     * @param detail the refused reference
     * @param <V>    the value type
     * @return {@link GitOutcome#REJECTED}
     */
    public static <V> GitResult<V> rejected(String detail) {
        return GitResult.of(GitOutcome.REJECTED, detail);
    }

    /**
     * The outcome of a leased push that lost a race, which the contract used to call {@code REJECTED_LEASE}.
     *
     * @param detail the refused reference
     * @param <V>    the value type
     * @return {@link GitOutcome#LEASE_REFUSED}
     */
    public static <V> GitResult<V> leaseRefused(String detail) {
        return GitResult.of(GitOutcome.LEASE_REFUSED, detail);
    }

    /**
     * Reads the value of a success, for a caller whose own result type carries it.
     *
     * @param result a success
     * @param <V>    the value type
     * @return the value
     */
    static <V> V value(GitResult<V> result) {
        return Optional.of(result).filter(GitResult::isOk).map(GitResult::value).orElseThrow(
                () -> new IllegalArgumentException("not a success: " + result.outcome()));
    }
}
