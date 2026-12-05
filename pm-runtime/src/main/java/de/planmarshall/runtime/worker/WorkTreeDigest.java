/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

/**
 * The digest alphabet of the runtime's own file-change observation: the markers {@link WorkTreeStatus#digest(String)}
 * and the observer's comparison use, kept in one place so the two classes cannot drift apart.
 *
 * @since 0.1
 */
final class WorkTreeDigest {

    /** The marker of a path the worktree no longer holds; it never equals a digest the status produces. */
    static final String ABSENT = "absent";

    /** The marker of a path the runtime cannot read. */
    static final String UNREADABLE = "unreadable";

    /** The marker of a path the take did not digest because the tree exceeded the take's cap. */
    static final String SKIPPED = "skipped";

    /** The marker of a directory. */
    static final String DIRECTORY = "directory";

    /** The prefix of a file larger than the digest reads; the size and modification time follow it. */
    static final String LARGE = "large:";

    /** The prefix of a symlink; the link's target follows it. */
    static final String LINK = "link:";

    private WorkTreeDigest() {
    }
}
