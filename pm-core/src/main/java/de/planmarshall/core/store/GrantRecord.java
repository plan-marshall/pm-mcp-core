/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.WaiverRecord.Operator;

/**
 * One line of an access grant store {@code grants.jsonl} (PM-SEC-2, PM-SEC-6, PM-IMPL-2): an operator's act that lets
 * a plan, a start or a project reach one target outside the project (Store Schemas § Access Grant Record).
 * <p>
 * The record has a closed schema in {@code format_version} 1 ({@link GrantCodec}) and names exactly one target: another
 * enrolled project, an organisation or group at the plan's provider, or a repository, which may lie on another forge
 * named by its host. A provider target is read only: the record refuses any other access for an organisation or a
 * repository. A grant is never changed and never revoked; the store that holds the line decides for whom it holds
 * ({@link GrantLog}).
 *
 * @param target   the one target of the grant
 * @param access   the access the grant gives
 * @param reason   the operator's reason, 1 to 2000 characters
 * @param operator who acted, and through which channel
 * @param at       when the grant was given
 * @since 0.1
 */
@Builder(toBuilder = true)
public record GrantRecord(Target target, Access access, String reason, Operator operator, Instant at) {

    /** The format version of a grant record that is read and written. */
    public static final int FORMAT_VERSION = 1;

    /** The longest reason a grant record holds. */
    public static final int MAX_REASON_LENGTH = 2000;

    private static final Pattern PROJECT_ID = Pattern.compile("[a-z0-9][a-z0-9-]{1,62}[a-z0-9]");
    private static final Pattern ORG = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._/-]{0,254}");
    private static final Pattern REPO = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._/-]{0,253}/[A-Za-z0-9._-]{1,100}");
    private static final Pattern HOST = Pattern.compile("[a-z0-9.-]{1,253}(:[0-9]{1,5})?");

    /**
     * The access a grant gives, and the access a read or a write needs.
     *
     * @since 0.1
     */
    public enum Access {
        /** Reading the target. */
        READ("read"),
        /** Reading and writing the target; only another enrolled project is granted this. */
        READ_WRITE("read-write");

        private final String wireName;

        Access(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param needed the access an operation needs
         * @return whether a grant of this access admits the operation: a read grant admits a read alone, a
         *         read-write grant both
         */
        public boolean covers(Access needed) {
            return this == READ_WRITE || Objects.requireNonNull(needed, "needed") == READ;
        }

        /**
         * @param wireName the name of a value in a record
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Access> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The one target of a grant. The set is closed: a record names exactly one of the three.
     *
     * @since 0.1
     */
    public sealed interface Target permits ProjectTarget, OrgTarget, RepoTarget {

        /** @return the value the audit record names as the target: the project id, the organisation or the repository */
        String name();

        /** @return whether the target is read through a provider, and so granted for reading alone */
        default boolean provider() {
            return !(this instanceof ProjectTarget);
        }
    }

    /**
     * Another enrolled project: its checkout and its archived plans.
     *
     * @param projectId the id of the project, never a checkout path
     * @since 0.1
     */
    public record ProjectTarget(String projectId) implements Target {

        /**
         * @throws NullPointerException     if the id is {@code null}
         * @throws IllegalArgumentException if the id breaks its form
         */
        public ProjectTarget {
            requireMatch(PROJECT_ID, Objects.requireNonNull(projectId, "projectId"), "project id");
        }

        @Override
        public String name() {
            return projectId;
        }
    }

    /**
     * An organisation (GitHub) or a group path (GitLab) at the plan's provider: its repository list and code search.
     *
     * @param org the organisation or group path
     * @since 0.1
     */
    public record OrgTarget(String org) implements Target {

        /**
         * @throws NullPointerException     if the organisation is {@code null}
         * @throws IllegalArgumentException if the organisation breaks its form
         */
        public OrgTarget {
            requireMatch(ORG, Objects.requireNonNull(org, "org"), "organisation or group path");
        }

        @Override
        public String name() {
            return org;
        }
    }

    /**
     * A repository: its files, labels, issues and pull requests.
     *
     * @param repo the repository as {@code <owner>/<name>}
     * @param host the host of the forge when it is not the project's provider; {@code null} for the project's provider
     * @since 0.1
     */
    public record RepoTarget(String repo, @Nullable String host) implements Target {

        /**
         * @throws NullPointerException     if the repository is {@code null}
         * @throws IllegalArgumentException if the repository or the host breaks its form
         */
        public RepoTarget {
            requireMatch(REPO, Objects.requireNonNull(repo, "repo"), "repository (<owner>/<name>)");
            if (host != null) {
                requireMatch(HOST, host, "forge host");
            }
        }

        @Override
        public String name() {
            return repo;
        }
    }

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the reason breaks its length, or a provider target is granted another access
     *                                  than read
     */
    public GrantRecord {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(access, "access");
        Objects.requireNonNull(reason, "reason");
        var reasonLength = reason.codePointCount(0, reason.length());
        if (reasonLength == 0 || reasonLength > MAX_REASON_LENGTH) {
            throw new IllegalArgumentException("The reason of a grant record has 1 to %d characters, not %d"
                    .formatted(MAX_REASON_LENGTH, reasonLength));
        }
        Objects.requireNonNull(operator, "operator");
        Objects.requireNonNull(at, "at");
        if (target.provider() && access != Access.READ) {
            throw new IllegalArgumentException(
                    "An organisation or a repository is granted for reading alone, not " + access.wireName());
        }
    }

    /**
     * @param needed       the target an operation reaches
     * @param neededAccess the access it needs
     * @param providerHost the host of the project's provider, which a repository without a host lies on; {@code null}
     *                     where the project has none
     * @return whether this grant admits the operation: the same target and an access that covers the needed one. A
     *         grant of one kind of target admits no other kind, so an organisation's grant opens no repository
     */
    public boolean admits(Target needed, Access neededAccess, @Nullable String providerHost) {
        Objects.requireNonNull(needed, "needed");
        return access.covers(neededAccess) && sameTarget(needed, providerHost);
    }

    private boolean sameTarget(Target needed, @Nullable String providerHost) {
        if (target instanceof RepoTarget(var repo, var host) && needed instanceof RepoTarget(var neededRepo, var neededHost)) {
            return repo.equals(neededRepo) && Objects.equals(host == null ? providerHost : host,
                    neededHost == null ? providerHost : neededHost);
        }
        return target.equals(needed);
    }

    private static void requireMatch(Pattern pattern, String value, String name) {
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("Not a %s: %s".formatted(name, value));
        }
    }
}
