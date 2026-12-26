/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.EpicLandingPort;
import de.planmarshall.core.spi.ShortLandingGitPort;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitChange;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitExpectation;
import de.planmarshall.core.spi.ShortLandingKind;
import de.planmarshall.core.store.LifecycleGate;
import de.planmarshall.workflow.land.ShortLanding;

/**
 * The glue from an accepted project-level placing or removal to the short landing {@code git.land-unit} (PM-WF-22,
 * PM-WF-16): one decision of {@link UnitPlacement} becomes one {@link ShortLanding} of the kind {@code unit}, whose
 * change set is the unit's one file and whose change is a value, the text to write or the removal of the file.
 * <p>
 * This class writes no file. The landing's prepare writes or removes the unit: in the primary checkout under
 * {@code landing.files}, where it stays uncommitted, and in its short-lived worktree under
 * {@code landing.pull-request} and {@code landing.main}, where the primary checkout is not written. A refused
 * decision, a machine-level decision and a file outside the confined directories {@code .marshall/config/} and
 * {@code .marshall/recipes/} start no landing. One decision is one landing, never a batch of units.
 * <p>
 * The caller, the designer's placing and removal routes, is the assembly's; this repository has none.
 *
 * @since 0.1
 */
@UtilityClass
public class ProjectUnitLanding {

    /** No landing: the decision is no accepted one; the detail is the decision's refusal code. */
    public static final String DECISION_REFUSED = "decision_refused";

    /** No landing: the decision is of another level than the project's. */
    public static final String NOT_PROJECT_LEVEL = "not_project_level";

    /** No landing: the decision's file lies outside the confined directories of a project unit. */
    public static final String PATH_OUTSIDE_SET = ShortLanding.PATH_OUTSIDE_SET;

    /**
     * One decision to land.
     *
     * @param decision    the decision of the placing or the removal
     * @param level       the level the decision was taken for
     * @param projectRoot the root of the project's primary checkout
     * @param landing     the project's landing in force
     * @param baseBranch  the base branch
     * @param branch      the branch of a pull-request landing; {@code null} otherwise
     * @param message     the commit message the call site resolved
     * @param title       the title of the pull request; {@code null} for the branch's name
     * @param body        the body of the pull request; {@code null} for none
     * @param expectation what the unit's file was when the decision was taken: its bytes' digest, or absent. The
     *                    landing checks it where the change takes effect and refuses {@code unit_changed} for
     *                    another version, so a decision for one version never replaces or removes another
     * @since 0.1
     */
    @Builder
    public record Request(UnitPlacement.Decision decision, UnitResolver.Level level, Path projectRoot,
    String landing, String baseBranch, @Nullable String branch, String message, @Nullable String title,
    @Nullable String body, UnitExpectation expectation) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Request {
            Objects.requireNonNull(decision, "decision");
            Objects.requireNonNull(level, "level");
            Objects.requireNonNull(projectRoot, "projectRoot");
            Objects.requireNonNull(landing, "landing");
            Objects.requireNonNull(baseBranch, "baseBranch");
            Objects.requireNonNull(message, "message");
            Objects.requireNonNull(expectation, "expectation");
        }
    }

    /**
     * What became of a decision.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Started, NotStarted {
    }

    /**
     * Exactly one {@code unit} landing was started.
     *
     * @param landing the landing's request, with the unit's file as its change set
     * @param outcome the outcome of its prepare and commit
     * @since 0.1
     */
    public record Started(ShortLanding.Request landing, ShortLanding.Outcome outcome) implements Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Started {
            Objects.requireNonNull(landing, "landing");
            Objects.requireNonNull(outcome, "outcome");
        }
    }

    /**
     * No landing was started and nothing was written.
     *
     * @param reason why: {@value ProjectUnitLanding#DECISION_REFUSED}, {@value ProjectUnitLanding#NOT_PROJECT_LEVEL}
     *               or {@code path_outside_set}
     * @param detail the refusal code of the decision or the path that lies outside; {@code null} when the reason
     *               says all
     * @since 0.1
     */
    public record NotStarted(String reason, @Nullable String detail) implements Outcome {

        /** @throws NullPointerException if the reason is {@code null} */
        public NotStarted {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Starts the one {@code unit} landing of an accepted project-level decision.
     *
     * @param request     the decision and the landing's call-site values
     * @param git         the git half of the short landing
     * @param epicLanding the pull-request port the landing reuses
     * @param lifecycle   what the lifecycle gate answers for a landing of the project now
     * @return the started landing with its outcome, or why none was started
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the landing variant is none of the three
     */
    public static Outcome land(Request request, ShortLandingGitPort git, EpicLandingPort epicLanding,
            Supplier<LifecycleGate.Decision> lifecycle) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(git, "git");
        Objects.requireNonNull(epicLanding, "epicLanding");
        Objects.requireNonNull(lifecycle, "lifecycle");
        if (!(request.decision() instanceof UnitPlacement.Accepted(var change))) {
            return new NotStarted(DECISION_REFUSED, ((UnitPlacement.Refused) request.decision()).code());
        }
        if (request.level() != UnitResolver.Level.PROJECT) {
            return new NotStarted(NOT_PROJECT_LEVEL, null);
        }
        var path = unitPath(request.projectRoot(), change.file());
        if (path.isEmpty()) {
            return new NotStarted(PATH_OUTSIDE_SET, change.file().toString());
        }
        var landing = ShortLanding.Request.builder()
                .kind(ShortLandingKind.UNIT)
                .landing(request.landing())
                .primaryCheckout(request.projectRoot())
                .baseBranch(request.baseBranch())
                .branch(request.branch())
                .message(request.message())
                .unitPath(path.get())
                .unitChange(unitChange(change))
                .title(request.title())
                .body(request.body())
                .unitExpectation(request.expectation())
                .build();
        return new Started(landing, ShortLanding.land(landing, git, epicLanding, lifecycle));
    }

    private static UnitChange unitChange(UnitPlacement.Change change) {
        return change.operation() == UnitPlacement.Operation.PLACE
                ? new UnitChange.Write(Objects.requireNonNull(change.text(), "text"))
                : new UnitChange.Remove();
    }

    /** The file as a path of the kind's change set, relative to the project root; empty when it lies outside. */
    private static Optional<String> unitPath(Path projectRoot, Path file) {
        var root = canonical(projectRoot);
        var absolute = canonical(file);
        if (!absolute.startsWith(root) || absolute.equals(root)) {
            return Optional.empty();
        }
        var segments = new StringBuilder();
        for (var segment : root.relativize(absolute)) {
            if (!segments.isEmpty()) {
                segments.append('/');
            }
            segments.append(segment);
        }
        var relative = segments.toString();
        return ShortLandingKind.UNIT.admits(relative) ? Optional.of(relative) : Optional.empty();
    }

    /**
     * The path as the file system names it: the real path of its deepest existing ancestor with the rest appended,
     * so a root reached through a link and a file that does not exist yet compare by the same names.
     */
    private static Path canonical(Path path) {
        var absolute = path.toAbsolutePath().normalize();
        var existing = Stream.iterate(absolute, Objects::nonNull, Path::getParent).filter(Files::exists).findFirst();
        if (existing.isEmpty()) {
            return absolute;
        }
        try {
            return existing.get().toRealPath().resolve(existing.get().relativize(absolute)).normalize();
        } catch (IOException _) {
            return absolute;
        }
    }
}
