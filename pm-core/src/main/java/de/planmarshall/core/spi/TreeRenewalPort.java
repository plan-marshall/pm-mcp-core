/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Creates a linked working tree anew after the project script that sets it up failed or was interrupted (PM-EXEC-4): no
 * later run can accept what a failed one left.
 * <p>
 * The port exists because the runtime holds no git; its adapter is {@code GitTreeRenewal} of {@code pm-provider-git}.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface TreeRenewalPort {

    /**
     * When a job ran in a tree whose files are removed: an installation or the script that set it up. What was written
     * there at any other time, also between two of these jobs, is somebody else's.
     *
     * @param from  when it started
     * @param until when it ended
     * @since 0.1
     */
    record Span(Instant from, Instant until) {

        /** @throws NullPointerException if a component is {@code null} */
        public Span {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(until, "until");
        }
    }

    /**
     * Removes a linked working tree and adds it again at the same path, on the same branch or, for a detached one, at the
     * same commit. The caller has made sure that no job works in the tree. One that worked there since the script ended,
     * as a git job may, left later changes, so that the tree is moved aside.
     * <p>
     * Somebody else may have put files there before the script ran, which git ignores and the script was therefore not
     * kept from, or may have looked at what it left and begun to work there. A tree that is not certainly the script's is
     * therefore moved aside and not deleted. One in which an operation of git is under way is refused, because its state
     * lies in git and not in the tree.
     * <p>
     * A renewal that was stopped, also by the end of the process, is finished by the next call.
     *
     * @param projectRoot the absolute root of the project's checkout
     * @param tree        the absolute root of the linked working tree
     * @param asideIn     the absolute directory a tree is moved into that may hold somebody's files. It lies outside the
     *                    checkout and outside everything a worker may read, because git no longer names the secret files
     *                    of such a tree
     * @param written     when the files were written that are removed, a span for each job; empty when nobody knows, so
     *                    that the tree is moved aside
     * @param setAside    learns where a tree was moved to as soon as it is there, also when the renewal fails afterwards;
     *                    then, of a tree that was copied, the place of what could not be deleted or was changed since
     * @throws IOException if the path is no linked working tree of the project, if git is in the middle of an operation
     *                     there, or if the tree cannot be removed or added again; it is then as it was, or incomplete
     */
    void renew(Path projectRoot, Path tree, Path asideIn, List<Span> written, Consumer<Path> setAside)
            throws IOException;
}
