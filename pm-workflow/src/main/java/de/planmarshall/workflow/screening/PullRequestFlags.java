/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ProtectedDiffAcceptance;
import de.planmarshall.core.store.ProtectedPaths;

/**
 * The server's own rule over the changed files of a pull request the operator did not author (Model Work § A Pull
 * Request That Changes an Instruction File, § A Pull Request That Changes a Protected Path; PM-SEC-1). A flag holds the
 * pull request for the operator whatever the screener says about its text, because a worker that runs on its head loads
 * the one and the plan that adopts it merges the other.
 * <p>
 * An acceptance covers a path with exactly the diff the operator was shown. A path whose diff is not known is covered by
 * none, and neither is a list of changed files that was cut.
 *
 * @since 0.1
 */
@UtilityClass
public class PullRequestFlags {

    /**
     * The team configuration is a protected path of a plan's own commit; whether a foreign pull request may change it is
     * the open question {@code foreign-pr-team-configuration}, so this rule does not decide it.
     */
    private static final String TEAM_CONFIGURATION = ".marshall";

    /**
     * Why a pull request is flagged.
     *
     * @since 0.1
     */
    public enum Reason {
        /** A harness loads the file, or what a link in its place leads to, as the project's own instructions. */
        INSTRUCTION_FILE("instruction_file"),
        /** The file is CI, harness, editor or hook configuration. */
        PROTECTED_PATH("protected_path"),
        /** The list of the changed files is cut, so a flagged file may be missing from it. */
        CHANGED_FILES_INCOMPLETE("changed_files_incomplete");

        private final String wireName;

        Reason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the reason in the stored file and in the facts of the wait */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a name
         * @return the reason of that name; empty if there is none
         */
        public static Optional<Reason> fromWireName(String wireName) {
            for (var reason : values()) {
                if (reason.wireName.equals(wireName)) {
                    return Optional.of(reason);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * One reason the pull request waits for the operator.
     *
     * @param reason why
     * @param path   the changed file; {@code null} for a cut list of changed files
     * @param diff   the diff of the file as the operator is shown it; {@code null} where the forge answered none
     * @since 0.1
     */
    public record Flag(Reason reason, @Nullable String path, @Nullable String diff) {

        /**
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if the path does not fit the reason
         */
        public Flag {
            Objects.requireNonNull(reason, "reason");
            if ((path == null) != (reason == Reason.CHANGED_FILES_INCOMPLETE)) {
                throw new IllegalArgumentException("A flagged file has a path and a cut list has none: " + reason);
            }
        }

        /** @return the acceptance the operator's word on this flag gives; empty without a path or without a diff */
        public Optional<ProtectedDiffAcceptance> acceptance() {
            return path == null || diff == null ? Optional.empty()
                    : Optional.of(new ProtectedDiffAcceptance(path, ScreeningVerdicts.sha256(diff)));
        }
    }

    /**
     * @param change the changed files of a pull request
     * @return the changed files the rule looks at, whose diffs the caller reads before it asks for the flags
     */
    public static Set<String> pathsToShow(PullRequestChange change) {
        var paths = new LinkedHashSet<>(InstructionFiles.among(change.changedPaths()));
        paths.addAll(protectedPaths(change));
        return paths;
    }

    /**
     * @param change   the changed files of a pull request the operator did not author
     * @param diffs    the diffs of {@link #pathsToShow}, by path; a path without a diff is flagged without one
     * @param accepted what the operator accepted of this pull request before
     * @return one flag per file and reason that no acceptance covers; empty where nothing waits for the operator
     */
    public static List<Flag> flags(PullRequestChange change, Map<String, String> diffs,
            Collection<ProtectedDiffAcceptance> accepted) {
        Objects.requireNonNull(change, "change");
        Objects.requireNonNull(diffs, "diffs");
        Objects.requireNonNull(accepted, "accepted");
        var flags = new ArrayList<Flag>();
        if (!change.complete()) {
            flags.add(new Flag(Reason.CHANGED_FILES_INCOMPLETE, null, null));
        }
        InstructionFiles.among(change.changedPaths())
                .forEach(path -> flags.add(new Flag(Reason.INSTRUCTION_FILE, path, diffs.get(path))));
        protectedPaths(change).forEach(path -> flags.add(new Flag(Reason.PROTECTED_PATH, path, diffs.get(path))));
        return flags.stream().filter(flag -> flag.acceptance().filter(accepted::contains).isEmpty()).toList();
    }

    private static List<String> protectedPaths(PullRequestChange change) {
        var inputs = new ProtectedPaths.MatchInputs(change.hooksDirectory(), List.of(), Map.of());
        var matched = new HashSet<>(ProtectedPaths.of(change.changedPaths(), inputs));
        return change.changedPaths().stream().distinct()
                .filter(path -> matched.contains(path) && (!isTeamConfiguration(path) || isHook(change, path))
                        || ProtectedPaths.isAboveProtected(path, change.hooksDirectory())).toList();
    }

    /** A hook that git runs is protected wherever it lies, also in the directory of the team configuration. */
    private static boolean isHook(PullRequestChange change, String path) {
        var hooks = change.hooksDirectory();
        return hooks != null && ProtectedPaths.inHooksDirectory(path, hooks);
    }

    /** Only the plain spelling: a path that climbs or uses the other separator stays flagged. */
    private static boolean isTeamConfiguration(String path) {
        var lower = path.toLowerCase(Locale.ROOT);
        return (TEAM_CONFIGURATION.equals(lower) || lower.startsWith(TEAM_CONFIGURATION + "/"))
                && !lower.contains("..") && lower.indexOf('\\') < 0;
    }
}
