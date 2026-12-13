/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import java.util.Objects;

/**
 * The typed target of a granted read of the CI contract: the organisation (GitHub), the group (GitLab) or the one
 * repository that the operator's grant names.
 * <p>
 * The target is the value the caller has already checked against the grant record; a provider takes it as given and
 * never re-reads a grant, because the grant and its stores belong to another module. The target is never a path
 * string: an {@link Organisation} is one name or group path, and a {@link Repository} is a checked
 * {@link RepositoryRef}, so a provider can refuse a repository of another origin before it sends anything.
 *
 * @since 0.1
 */
public sealed interface GrantedTarget permits GrantedTarget.Organisation, GrantedTarget.Repository {

    /**
     * @param name the organisation's or group's name or path, as the grant names it
     * @return the target
     * @throws IllegalArgumentException if the name is not one plain path
     */
    static GrantedTarget organisation(String name) {
        return new Organisation(name);
    }

    /**
     * @param repository the one repository, as the grant names it
     * @return the target
     */
    static GrantedTarget repository(RepositoryRef repository) {
        return new Repository(repository);
    }

    /**
     * The organisation of a {@code github} grant, or the group of a {@code gitlab} grant: one name, or a group path of
     * plain segments.
     *
     * @param name the organisation's or group's name or path
     */
    record Organisation(String name) implements GrantedTarget {

        /** The longest path a group path may have. */
        private static final int MAX_PATH_LENGTH = 2048;
        /** The longest one path segment may have. */
        private static final int MAX_SEGMENT_LENGTH = 255;

        /**
         * @param name the name or the group path
         * @throws NullPointerException     if the name is {@code null}
         * @throws IllegalArgumentException if the name is empty, has an empty segment, or carries a {@code .} or
         *                                  {@code ..} segment
         */
        public Organisation {
            Objects.requireNonNull(name, "name");
            if (!isPlainPath(name)) {
                throw new IllegalArgumentException("the organisation '%s' is not a path of plain segments".formatted(name));
            }
        }

        private static boolean isPlainPath(String path) {
            if (path.isEmpty() || path.length() > MAX_PATH_LENGTH || path.startsWith("/") || path.endsWith("/")) {
                return false;
            }
            for (String segment : path.split("/", -1)) {
                if (!isPlainSegment(segment)) {
                    return false;
                }
            }
            return true;
        }

        private static boolean isPlainSegment(String segment) {
            if (segment.isEmpty() || segment.length() > MAX_SEGMENT_LENGTH || ".".equals(segment)
                    || "..".equals(segment)) {
                return false;
            }
            return segment.chars().allMatch(character -> Character.isLetterOrDigit(character)
                    || character == '.' || character == '-' || character == '_');
        }
    }

    /**
     * The one repository a grant names; a read that addresses a file, the label list or the repository of a search
     * takes it.
     *
     * @param repository the repository
     */
    record Repository(RepositoryRef repository) implements GrantedTarget {

        /**
         * @param repository the repository
         * @throws NullPointerException if the repository is {@code null}
         */
        public Repository {
            Objects.requireNonNull(repository, "repository");
        }
    }
}
