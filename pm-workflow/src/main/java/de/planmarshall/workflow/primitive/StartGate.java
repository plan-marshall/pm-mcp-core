/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.EpicQueueRowPort;
import de.planmarshall.core.spi.PlanLocationPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LifecycleGate;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.workflow.setup.MachineOnboarding;
import de.planmarshall.workflow.setup.SetupGate;

/**
 * The start gate of {@code start.open} and {@code start-epic.open}, and the re-check of
 * {@code start.create-scope} before its first write (State Catalogue § Starting from the Clients; Phase Workflows §
 * Plan Source Contracts; Domain Extensions § Integration Variants). The gate is a pure decision over the facts the
 * caller gathered: it writes nothing, so a refused re-check leaves the entry and the stores exactly as they were and a
 * repeated check changes nothing.
 * <p>
 * The gate decides the reasons {@value #MACHINE_NOT_ONBOARDED}, {@value #PROJECT_NOT_READY}, {@value #CONFIG_DIRTY},
 * {@value #CONFIG_INVALID}, {@value #FORMAT_OUTDATED} and {@value #FORMAT_NEWER} for a start, and the re-check adds
 * the identifier, lifecycle, epic-pointer, epic-row launchability, source, lesson, pull-request, local-changes and
 * landing causes. The row launchability fact is read by the caller for an epic-row start and is refused as
 * {@value #ROW_NOT_LAUNCHABLE}; the assembly's {@code start.launch} unit maps that refusal to the row being marked
 * {@code held}. The machine's onboarding is always decided through the shipped {@link SetupGate}; this class adds no
 * second onboarding rule. The decision of the {@link LifecycleGate} ({@code lifecycle_closed}) is passed in as a fact,
 * for the opening and for the re-check alike, and {@link #lifecycleOf(LifecycleGate.Decision)} is the one place that
 * maps it: a project that is released, or whose release runs, opens no start and creates no scope.
 *
 * @since 0.1
 */
@UtilityClass
public class StartGate {

    /** The machine's first onboarding has not reached its resting state. */
    public static final String MACHINE_NOT_ONBOARDED = SetupGate.MACHINE_NOT_ONBOARDED;

    /** The project is not enrolled, not set up, or a checked integration has no valid variant. */
    public static final String PROJECT_NOT_READY = "project_not_ready";

    /** A file under {@code .marshall/config/} is dirty. */
    public static final String CONFIG_DIRTY = "config_dirty";

    /** A team configuration file fails validation or cannot be read. */
    public static final String CONFIG_INVALID = "config_invalid";

    /** A team configuration file declares an older format version. */
    public static final String FORMAT_OUTDATED = "format_outdated";

    /** A team configuration file declares a newer format version. */
    public static final String FORMAT_NEWER = "format_newer";

    /** The lifecycle gate is closed for the project. */
    public static final String LIFECYCLE_CLOSED = "lifecycle_closed";

    /** The candidate plan id already names a live, archived or deleted plan. */
    public static final String PLAN_ID_TAKEN = "plan_id_taken";

    /** The grammar of a plan slug: at most eight parts and 64 characters. */
    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+){0,7}$");

    /** A lesson-like shape a derived plan identifier must never take. */
    private static final Pattern LESSON_SHAPE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}-\\d{2}-\\d{3,}$");

    /** A UUID shape a derived plan identifier must never take. */
    private static final Pattern UUID_SHAPE =
            Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    /** A bare hex shape a derived plan identifier must never take. */
    private static final Pattern HEX_SHAPE = Pattern.compile("^[0-9a-f]{12,}$");

    /** The entry form a derived plan identifier must never take. */
    private static final Pattern ENTRY_SHAPE = Pattern.compile("^ent-[0-9a-f]{8,32}$");

    /** The greatest number of hyphen-separated parts of an identifier. */
    private static final int MAX_PARTS = 8;

    /** The greatest length of an identifier. */
    private static final int MAX_LENGTH = 64;

    /** The greatest number of free alternatives searched before the refusal offers none. */
    private static final int MAX_ALTERNATIVE_ATTEMPTS = 999;

    /** The candidate plan id equals a non-terminal queue row of an epic. */
    public static final String EPIC_POINTER_MISMATCH = "epic_pointer_mismatch";

    /** The staged epic row of an epic-row start is no longer launchable. */
    public static final String ROW_NOT_LAUNCHABLE = "row_not_launchable";

    /** A stored source is no longer present in the source directory. */
    public static final String SOURCE_MISSING = "source_missing";

    /** An external source has not been screened yet. */
    public static final String SOURCE_UNSCREENED = "source_unscreened";

    /** An external source is flagged and not accepted. */
    public static final String SOURCE_SUSPICIOUS = "source_suspicious";

    /** A lesson of the plan is claimed, retired or does not resolve {@code found}. */
    public static final String LESSON_UNAVAILABLE = "lesson_unavailable";

    /** The pull request's head is not writable by the plan's credential. */
    public static final String HEAD_NOT_WRITABLE = "head_not_writable";

    /** The local-changes source has an empty capture. */
    public static final String NO_LOCAL_CHANGES = "no_local_changes";

    /** The project's landing in force is {@code landing.files}, which does not commit. */
    public static final String LANDING_NOT_COMMITTING = "landing_not_committing";

    /**
     * Whether the start's identifier can be changed by the operator, so a free alternative may be offered.
     *
     * @since 0.1
     */
    public enum IdentifierMutability {
        /** The operator may change the identifier. */
        CHANGEABLE,
        /** The identifier cannot be changed: a recipe's, a pull request's, an epic row's. */
        FIXED
    }

    /**
     * The operator's requested start.
     *
     * @since 0.1
     */
    public enum Act {
        /** Open a start of a plan. */
        START_PLAN,
        /** Open a start of an epic. */
        START_EPIC
    }

    /**
     * The state of the lifecycle gate for the project, passed in as a fact.
     *
     * @since 0.1
     */
    public enum LifecycleState {
        /** A plan or an epic may be created. */
        ADMITTED,
        /** No plan and no epic may be created. */
        LIFECYCLE_CLOSED
    }

    /**
     * Maps the decision of the lifecycle gate to the fact the opening and the re-check read.
     *
     * @param decision what {@link LifecycleGate#decide} answered for the project
     * @return the lifecycle state of the project
     */
    public static LifecycleState lifecycleOf(LifecycleGate.Decision decision) {
        return switch (Objects.requireNonNull(decision, "decision")) {
            case ADMITTED -> LifecycleState.ADMITTED;
            case LIFECYCLE_CLOSED -> LifecycleState.LIFECYCLE_CLOSED;
        };
    }

    /**
     * One checkable integration and whether its effective variant is valid (Domain Extensions § Integration Variants).
     *
     * @param name  the integration's name
     * @param valid whether a valid variant is in force
     * @since 0.1
     */
    public record Integration(String name, boolean valid) {

        /** @throws NullPointerException if the name is {@code null} */
        public Integration {
            Objects.requireNonNull(name, "name");
        }
    }

    /**
     * The project's readiness facts: enrolled, set up, and every checked integration with a valid variant.
     *
     * @param enrolled      whether the project is enrolled
     * @param setupComplete whether the project's onboarding and setup completed
     * @param integrations  the checked integrations
     * @since 0.1
     */
    @Builder
    public record ProjectFacts(boolean enrolled, boolean setupComplete, List<Integration> integrations) {

        /** @throws NullPointerException if the integrations are {@code null} */
        public ProjectFacts {
            integrations = List.copyOf(Objects.requireNonNull(integrations, "integrations"));
        }

        /** @return whether the project is ready for a start */
        public boolean ready() {
            return enrolled && setupComplete && integrations.stream().allMatch(Integration::valid);
        }

        /** @return the first integration whose variant is invalid, if any */
        public Optional<String> invalidIntegration() {
            return integrations.stream().filter(integration -> !integration.valid())
                    .map(Integration::name).findFirst();
        }
    }

    /**
     * The state of the team configuration under {@code .marshall/config/}.
     *
     * @since 0.1
     */
    public enum ConfigState {
        /** The configuration files are valid and committed. */
        CLEAN,
        /** A file under {@code .marshall/config/} has uncommitted changes. */
        DIRTY,
        /** A team file fails validation or cannot be read. */
        INVALID,
        /** A team file declares an older format version. */
        FORMAT_OUTDATED,
        /** A team file declares a newer format version. */
        FORMAT_NEWER
    }

    /**
     * The configuration state and the file it names.
     *
     * @param state the state
     * @param file  the file the state names; {@code null} when clean
     * @since 0.1
     */
    public record ConfigFacts(ConfigState state, @Nullable String file) {

        /** @throws NullPointerException if the state is {@code null} */
        public ConfigFacts {
            Objects.requireNonNull(state, "state");
        }

        /** @return the clean configuration facts */
        public static ConfigFacts clean() {
            return new ConfigFacts(ConfigState.CLEAN, null);
        }

        /**
         * @param state the state
         * @param file  the file the state names
         * @return the facts of that state
         */
        public static ConfigFacts of(ConfigState state, String file) {
            return new ConfigFacts(state, Objects.requireNonNull(file, "file"));
        }
    }

    /**
     * The gate's decision.
     *
     * @since 0.1
     */
    public sealed interface Decision permits Ready, Refused, FollowUp {
    }

    /**
     * {@code start.open} opened for an entry a chat about ended work created, its description stored: the outcome
     * {@code follow_up}, which leads to {@code start.sources}.
     *
     * @param entryId the entry the follow-up opened
     * @since 0.1
     */
    public record FollowUp(EntryId entryId) implements Decision {

        /** The outcome of {@code start.open} for a follow-up. */
        public static final String OUTCOME = "follow_up";

        /** The state the outcome leads to. */
        public static final String NEXT_STATE = "start.sources";

        /** @throws NullPointerException if the entry id is {@code null} */
        public FollowUp {
            Objects.requireNonNull(entryId, "entryId");
        }
    }

    /** The start or the re-check holds. */
    public record Ready() implements Decision {
    }

    /**
     * The start or the re-check is refused with its reason.
     *
     * @param reason      the closed reason code
     * @param file        the configuration file the refusal names; {@code null} where the cause names none
     * @param detail      the detail the operator or the caller reads; {@code null} where the reason is enough
     * @param alternative for {@link #PLAN_ID_TAKEN} of a changeable identifier, a free alternative the server
     *                    derived from the identifier; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Refused(String reason, @Nullable String file, @Nullable String detail,
    @Nullable String alternative) implements Decision {

        /** @throws NullPointerException if the reason is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Decides {@code start.open} or {@code start-epic.open}: the machine's onboarding through the shipped
     * {@link SetupGate}, the lifecycle of the enrolled project, the project's readiness, and the team configuration's
     * state. The lifecycle comes before the readiness, because no setup and no commit opens a released project again.
     *
     * @param act        the start the operator opened
     * @param onboarding the machine's onboarding
     * @param project    the project's readiness facts
     * @param config     the team configuration's state
     * @param lifecycle  the lifecycle of the project; not read for a project that is not enrolled
     * @return ready or refused with its reason
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Decision open(Act act, MachineOnboarding onboarding, ProjectFacts project, ConfigFacts config,
            LifecycleState lifecycle) {
        Objects.requireNonNull(act, "act");
        Objects.requireNonNull(onboarding, "onboarding");
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(lifecycle, "lifecycle");
        var machine = SetupGate.decide(act == Act.START_PLAN ? SetupGate.Act.START_PLAN : SetupGate.Act.START_EPIC,
                onboarding);
        if (machine instanceof SetupGate.Refused refused) {
            return Refused.builder().reason(refused.reason()).detail(refused.missingStep()).build();
        }
        if (project.enrolled() && lifecycle == LifecycleState.LIFECYCLE_CLOSED) {
            return Refused.builder().reason(LIFECYCLE_CLOSED).build();
        }
        return projectAndConfig(project, config, false);
    }

    /**
     * Decides {@code start.open} for the entry a chat about ended work opened (State Catalogue § {@code start.open},
     * {@code follow_up}). The start's own gate holds for it as for any start of a plan: a refusal is answered as it
     * is, and a start that holds is answered {@code follow_up} for the entry instead of {@code ready}, since the entry
     * exists already with its description stored.
     *
     * @param followUp   the entry the follow-up opened
     * @param onboarding the machine's onboarding
     * @param project    the project's readiness facts
     * @param config     the team configuration's state
     * @param lifecycle  the lifecycle of the project
     * @return {@code follow_up} for the entry, or refused with its reason
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Decision openFollowUp(EntryId followUp, MachineOnboarding onboarding, ProjectFacts project,
            ConfigFacts config, LifecycleState lifecycle) {
        Objects.requireNonNull(followUp, "followUp");
        return open(Act.START_PLAN, onboarding, project, config, lifecycle) instanceof Refused refused ? refused
                : new FollowUp(followUp);
    }

    /**
     * Decides the re-check of {@code start.create-scope} before its first write.
     *
     * @param input the facts gathered at creation time
     * @return ready or refused with its reason
     * @throws NullPointerException if a required input is {@code null}
     */
    public static Decision recheck(RecheckInput input) {
        Objects.requireNonNull(input, "input");
        var machine = SetupGate.decide(input.act() == Act.START_PLAN ? SetupGate.Act.START_PLAN
                : SetupGate.Act.START_EPIC, input.onboarding());
        if (machine instanceof SetupGate.Refused refused) {
            return Refused.builder().reason(refused.reason()).detail(refused.missingStep()).build();
        }
        var projectAndConfig = projectAndConfig(input.project(), input.config(), input.fromLocalChanges());
        if (projectAndConfig instanceof Refused) {
            return projectAndConfig;
        }
        var identifier = identifier(input);
        var identifierRefusal = identifierRefusal(input, identifier);
        if (identifierRefusal != null) {
            return identifierRefusal;
        }
        var queueRefusal = queueRefusal(input, identifier);
        if (queueRefusal != null) {
            return queueRefusal;
        }
        var inputRefusal = inputRefusal(input);
        if (inputRefusal != null) {
            return inputRefusal;
        }
        return projectAndConfig;
    }

    @Nullable
    private static String identifier(RecheckInput input) {
        if (input.act() == Act.START_EPIC) {
            return input.epicId() != null ? input.epicId() : input.planId();
        }
        return input.planId();
    }

    @Nullable
    private static Refused identifierRefusal(RecheckInput input, @Nullable String identifier) {
        if (identifier == null) {
            return null;
        }
        var epicStart = input.act() == Act.START_EPIC;
        var waiting = Set.<String>of();
        if (epicStart && !input.fromEpicRow()) {
            waiting = input.epicQueueRows().nonTerminalPlanIds();
            if (waiting.contains(identifier)) {
                var alternative = freeAlternative(identifier, input, waiting).orElse(null);
                var detail = identifier + ": staged" + (alternative == null ? "" : "; free: " + alternative);
                return Refused.builder().reason(PLAN_ID_TAKEN).detail(detail).alternative(alternative).build();
            }
        }
        var location = input.planLocation().locate(identifier);
        if (location == PlanLocationPort.Location.FREE) {
            return null;
        }
        var waitingIds = epicStart ? waiting : input.epicQueueRows().nonTerminalPlanIds();
        var alternative = location.unreadable() || !epicStart && location.epic() ? null
                : freeAlternative(identifier, input, waitingIds).orElse(null);
        return Refused.builder().reason(PLAN_ID_TAKEN)
                .detail(takenDetail(identifier, location, alternative)).alternative(alternative).build();
    }

    @Nullable
    private static Refused queueRefusal(RecheckInput input, @Nullable String identifier) {
        if (input.lifecycle() == LifecycleState.LIFECYCLE_CLOSED) {
            return Refused.builder().reason(LIFECYCLE_CLOSED).build();
        }
        if (input.act() == Act.START_PLAN && identifier != null && !input.fromEpicRow()
                && input.epicQueueRows().nonTerminalPlanIds().contains(identifier)) {
            return Refused.builder().reason(EPIC_POINTER_MISMATCH).detail(identifier).build();
        }
        if (input.fromEpicRow() && !input.epicRowLaunchable()) {
            return Refused.builder().reason(ROW_NOT_LAUNCHABLE).build();
        }
        return null;
    }

    @Nullable
    private static Refused inputRefusal(RecheckInput input) {
        var sources = sourceRefusal(input.manifest(), input.missingSourceIds());
        if (sources.isPresent()) {
            return sources.get();
        }
        if (input.lessonRefusal() != null) {
            return Refused.builder().reason(LESSON_UNAVAILABLE).detail(input.lessonRefusal()).build();
        }
        if (input.prHeadRefusal() != null) {
            return Refused.builder().reason(input.prHeadRefusal()).detail("pull_request").build();
        }
        return localChangesRefusal(input);
    }

    @Nullable
    private static Refused localChangesRefusal(RecheckInput input) {
        if (!input.fromLocalChanges()) {
            return null;
        }
        if (input.localChangesEmpty()) {
            return Refused.builder().reason(NO_LOCAL_CHANGES).build();
        }
        if ("landing.files".equals(input.landing())) {
            return Refused.builder().reason(LANDING_NOT_COMMITTING).detail("landing").build();
        }
        return null;
    }

    private static Decision projectAndConfig(ProjectFacts project, ConfigFacts config, boolean fromLocalChanges) {
        if (!project.ready()) {
            var detail = project.invalidIntegration().orElse(project.enrolled() ? "setup" : "enrolled");
            return Refused.builder().reason(PROJECT_NOT_READY).detail(detail).build();
        }
        return switch (config.state()) {
            case CLEAN -> new Ready();
            case DIRTY -> fromLocalChanges ? new Ready()
                    : Refused.builder().reason(CONFIG_DIRTY).file(config.file()).build();
            case INVALID -> Refused.builder().reason(CONFIG_INVALID).file(config.file()).build();
            case FORMAT_OUTDATED -> Refused.builder().reason(FORMAT_OUTDATED).file(config.file()).build();
            case FORMAT_NEWER -> Refused.builder().reason(FORMAT_NEWER).file(config.file()).build();
        };
    }

    /**
     * The rule of the re-check over the stored sources of an entry: each one is there, and an external one is screened
     * and released. The creation asks it again for the manifest it reads under the lock of the entry, because a source
     * can be stored between the re-check and the first write (Model Work § Screened Once Stored).
     *
     * @param manifest         the manifest of the entry
     * @param missingSourceIds the ids of the sources whose files are gone
     * @return the refusal of the first source that holds the start; empty when none does
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Optional<Refused> sourceRefusal(SourceManifest manifest, Set<String> missingSourceIds) {
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(missingSourceIds, "missingSourceIds");
        for (var source : manifest.sources()) {
            if (missingSourceIds.contains(source.sourceId())) {
                return refusedSource(SOURCE_MISSING, source);
            }
            if (source.trust() == SourceManifest.Trust.UNTRUSTED) {
                if (source.verdict() == SourceManifest.Verdict.UNSCREENED) {
                    return refusedSource(SOURCE_UNSCREENED, source);
                }
                if (source.verdict() == SourceManifest.Verdict.SUSPICIOUS) {
                    return refusedSource(SOURCE_SUSPICIOUS, source);
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<Refused> refusedSource(String reason, SourceManifest.Source source) {
        return Optional.of(Refused.builder().reason(reason).detail(source.sourceId()).build());
    }

    /**
     * @param planId   the taken plan id
     * @param location where it was found
     * @return the detail of {@link #PLAN_ID_TAKEN}: the id and the cause, for example {@code my-plan: deleted}
     */
    static String takenDetail(String planId, PlanLocationPort.Location location) {
        return planId + ": " + location.wireName();
    }

    /**
     * @param planId      the taken plan id
     * @param location    where it was found
     * @param alternative the free alternative, or {@code null} when none was derived
     * @return the detail of {@link #PLAN_ID_TAKEN} naming the alternative when one exists
     */
    static String takenDetail(String planId, PlanLocationPort.Location location, @Nullable String alternative) {
        var detail = takenDetail(planId, location);
        return alternative == null ? detail : detail + "; free: " + alternative;
    }

    /**
     * Derives the first free alternative from a taken identifier: a short number behind the name, inside the slug
     * grammar (at most eight hyphen-separated parts and 64 characters, so the end of a long name gives way),
     * free by the same tests as the first; numbers 1 to 999 are tried, and after 999 taken candidates the refusal offers
     * none. An identifier that cannot be changed (a recipe's, a pull request's, that of an epic's row; {@link
     * IdentifierMutability#FIXED}) or a place that cannot be read gets none.
     */
    private static Optional<String> freeAlternative(String identifier, RecheckInput input,
            Set<String> waiting) {
        if (input.mutability() == IdentifierMutability.FIXED || input.fromEpicRow()) {
            return Optional.empty();
        }
        for (var number = 1; number <= MAX_ALTERNATIVE_ATTEMPTS; number++) {
            var candidate = candidate(identifier, number);
            if (candidate.isEmpty()) {
                return Optional.empty();
            }
            var location = input.planLocation().locate(candidate.get());
            if (location.unreadable()) {
                return Optional.empty();
            }
            if (location == PlanLocationPort.Location.FREE && !waiting.contains(candidate.get())) {
                return candidate;
            }
        }
        return Optional.empty();
    }

    private static Optional<String> candidate(String identifier, int number) {
        var suffix = "-" + number;
        var parts = new ArrayList<String>();
        for (var part : identifier.split("-", -1)) {
            if (!part.isEmpty()) {
                parts.add(part);
            }
        }
        while (parts.size() > MAX_PARTS - 1) {
            parts.removeLast();
        }
        if (parts.isEmpty()) {
            return Optional.empty();
        }
        var base = String.join("-", parts);
        var maxBase = MAX_LENGTH - suffix.length();
        if (base.length() > maxBase) {
            base = base.substring(0, maxBase);
        }
        while (base.endsWith("-")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.isEmpty()) {
            return Optional.empty();
        }
        var candidate = base + suffix;
        return offerable(candidate) ? Optional.of(candidate) : Optional.empty();
    }

    private static boolean offerable(String candidate) {
        return SLUG.matcher(candidate).matches()
                && !candidate.startsWith("baseline-")
                && !candidate.startsWith("agent-")
                && !candidate.startsWith("execution-context")
                && !LESSON_SHAPE.matcher(candidate).matches()
                && !UUID_SHAPE.matcher(candidate).matches()
                && !HEX_SHAPE.matcher(candidate).matches()
                && !ENTRY_SHAPE.matcher(candidate).matches();
    }

    /**
     * Maps a lesson's resolution to the re-check's refusal reason, from the shipped refusals of
     * {@code LessonStore.claim}: {@code RETIRED}, {@code CLAIMED}, and every resolution state that is not
     * {@code found}. No new refusal state is added.
     *
     * @param resolution the lesson's resolution
     * @return the refusal reason, or empty when the lesson is found and unclaimed
     */
    public static Optional<String> lessonRefusal(LessonResolution resolution) {
        Objects.requireNonNull(resolution, "resolution");
        return resolution instanceof LessonResolution.Found found ? frontMatterRefusal(found.lesson().frontMatter())
                : Optional.of(resolution.state().wireName());
    }

    private static Optional<String> frontMatterRefusal(LessonFrontMatter frontMatter) {
        if (frontMatter.status() == LessonFrontMatter.Status.RETIRED) {
            return Optional.of("retired");
        }
        if (frontMatter.claim() != null) {
            return Optional.of("claimed");
        }
        return Optional.empty();
    }

    /**
     * The facts gathered for the re-check before the first write of {@code start.create-scope}.
     *
     * @param act               the start kind
     * @param onboarding        the machine's onboarding
     * @param project           the project's readiness facts
     * @param config            the team configuration state
     * @param fromLocalChanges  whether the plan starts from the local-changes source
     * @param planId            the candidate plan id; {@code null} for an epic
     * @param epicId            the candidate epic id; {@code null} for a plan, and optional for an epic where
     *                          {@code planId} carries it as well
     * @param planLocation      the port that answers for plans and epics alike
     * @param epicQueueRows     the non-terminal epic-row port
     * @param fromEpicRow       whether the plan starts from an epic row
     * @param mutability        whether the identifier can be changed; a fixed identifier gets no free alternative
     * @param epicRowLaunchable whether the epic row is still launchable; read only for an epic-row start
     * @param lifecycle         the lifecycle gate's fact
     * @param manifest          the entry's source manifest
     * @param missingSourceIds  the ids of stored sources whose files are no longer present
     * @param lessonRefusal     the mapped lesson refusal, or {@code null} when the lesson is available
     * @param prHeadRefusal     the pull-request head's refusal, or {@code null} when writable
     * @param localChangesEmpty whether the local-changes capture is empty
     * @param landing           the project's landing in force, for example {@code landing.files}
     * @since 0.1
     */
    @Builder
    public record RecheckInput(Act act, MachineOnboarding onboarding, ProjectFacts project, ConfigFacts config,
    boolean fromLocalChanges, @Nullable String planId, @Nullable String epicId, PlanLocationPort planLocation,
    EpicQueueRowPort epicQueueRows, boolean fromEpicRow, IdentifierMutability mutability,
    boolean epicRowLaunchable, LifecycleState lifecycle,
    SourceManifest manifest, Set<String> missingSourceIds, @Nullable String lessonRefusal,
    @Nullable String prHeadRefusal, boolean localChangesEmpty, String landing) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public RecheckInput {
            Objects.requireNonNull(act, "act");
            if (act == Act.START_PLAN && (planId == null || planId.isBlank())) {
                throw new IllegalArgumentException("A plan start requires a candidate plan id");
            }
            Objects.requireNonNull(onboarding, "onboarding");
            Objects.requireNonNull(project, "project");
            Objects.requireNonNull(config, "config");
            Objects.requireNonNull(planLocation, "planLocation");
            Objects.requireNonNull(epicQueueRows, "epicQueueRows");
            Objects.requireNonNull(mutability, "mutability");
            Objects.requireNonNull(lifecycle, "lifecycle");
            Objects.requireNonNull(manifest, "manifest");
            missingSourceIds = Set.copyOf(Objects.requireNonNull(missingSourceIds, "missingSourceIds"));
            Objects.requireNonNull(landing, "landing");
        }
    }
}
