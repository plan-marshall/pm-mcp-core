/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.role.ModelCatalogue;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.PlanOverrides;
import de.planmarshall.core.store.PlanOverridesCodec;
import de.planmarshall.core.store.PlanOverridesStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.epic.PlanFollow;

/**
 * A change of a plan's own settings (PM-WF-25; Store Schemas § Plan Overrides): validated like the machine's values,
 * audited with its channel and device, written to {@code overrides.json} at the revision the operator read, and composed
 * into a new instance version by the event {@code override} under the position rule.
 * <p>
 * The composition happens before the write: a version that does not contain the plan's position is refused
 * {@code position_not_contained} and nothing is written, so the plan never runs a value its process cannot hold. A
 * landing axis override of an {@code adopt} plan is refused {@code axis_bound} before anything is composed or written,
 * because an {@code adopt} plan binds {@code landing.pull-request} and no level and no override of the landing applies
 * to it. A write against an older revision is the store's own {@link de.planmarshall.core.config.SettingsConflict},
 * carrying the current revision and document; this class never merges or overwrites unseen. The values validated are the operator's: an
 * enrolled harness, a model the catalogue allows ({@code model_not_allowed}), an available provider, and a landing
 * variant validated as for the project.
 * <p>
 * What runs keeps its value: the version composed by an operator event is in force from the next transition, and the
 * class writes no running state. Auditing is part of the caller's transaction, so a change and its audit record are one
 * durable unit.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanSettingsChange {

    /**
     * The facts a change is validated against: the project's landing facts, the model catalogue of the effective level,
     * the enrolled harnesses, the available providers and the plan's lane.
     *
     * @param project            the project's landing facts
     * @param catalogue          the effective model catalogue; {@code null} where no level holds one
     * @param enrolledHarnesses  the enrolled harnesses
     * @param availableProviders the available providers
     * @param worktreeExists     whether the plan's worktree exists
     * @param lane               the plan's lane; {@code null} where the plan's lane is not known
     * @since 0.1
     */
    @Builder
    public record Validation(LandingVariantValidation.Project project, @Nullable ModelCatalogue catalogue,
    Set<String> enrolledHarnesses, Set<String> availableProviders, boolean worktreeExists,
    PlanInstanceHeader.@Nullable Lane lane) {

        /** Keeps the sets unmodifiable. */
        public Validation {
            Objects.requireNonNull(project, "project");
            enrolledHarnesses = Set.copyOf(enrolledHarnesses);
            availableProviders = Set.copyOf(availableProviders);
        }
    }

    /**
     * What a change answers: the written document and its composed version, or the refusal.
     *
     * @since 0.1
     */
    public sealed interface Result permits Result.Applied, Result.Refused {

        /**
         * The change was written and a new instance version was composed.
         *
         * @param document        the document as written, at its next revision
         * @param instanceVersion the version the event {@code override} composed
         * @since 0.1
         */
        record Applied(PlanOverrides document, int instanceVersion) implements Result {

            /** @throws NullPointerException if the document is {@code null} */
            public Applied {
                Objects.requireNonNull(document, "document");
            }
        }

        /**
         * The change was refused and nothing was written.
         *
         * @param refusal why the change was refused
         * @param detail  the detail of the refusal; {@code null} where the reason says it all
         * @since 0.1
         */
        record Refused(Refusal refusal, @Nullable String detail) implements Result {

            /** @throws NullPointerException if the refusal is {@code null} */
            public Refused {
                Objects.requireNonNull(refusal, "refusal");
            }
        }
    }

    /**
     * Why a change was refused.
     *
     * @since 0.1
     */
    public enum Refusal {

        /** A role names a harness the machine has not enrolled. */
        HARNESS_NOT_ENROLLED("harness_not_enrolled"),

        /** A role names a model the catalogue does not allow for its harness. */
        MODEL_NOT_ALLOWED("model_not_allowed"),

        /** A provider the plan names is not available. */
        PROVIDER_UNAVAILABLE("provider_unavailable"),

        /** A landing variant the project cannot bind. */
        LANDING_VARIANT_REFUSED("landing_variant_refused"),

        /** The landing axis of an adopt plan never changes. */
        AXIS_BOUND("axis_bound"),

        /** The composed version does not contain the plan's position, so nothing is written. */
        POSITION_NOT_CONTAINED("position_not_contained"),

        /** The composition refused for another reason than the position. */
        COMPOSITION_REFUSED("composition_refused"),

        /** The base branch cannot change after the plan's worktree was cut from it. */
        BASE_BRANCH_FIXED("base_branch_fixed");

        private final String wireName;

        Refusal(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the refusal in the protocol */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * What the composition seam answered: a version that contains the plan's position, or the position's refusal.
     *
     * @since 0.1
     */
    public sealed interface Composed permits Composed.Version, Composed.PositionNotContained, Composed.Refused {

        /**
         * The composed version.
         *
         * @param instanceVersion the version the event {@code override} composed
         * @since 0.1
         */
        record Version(int instanceVersion) implements Composed {

            /** @throws IllegalArgumentException if the version is below 1 */
            public Version {
                if (instanceVersion < 1) {
                    throw new IllegalArgumentException("An instance version starts at 1: " + instanceVersion);
                }
            }
        }

        /**
         * The version does not contain the plan's position.
         *
         * @param detail the state and unit the rule named
         * @since 0.1
         */
        record PositionNotContained(String detail) implements Composed {

            /** @throws NullPointerException if the detail is {@code null} */
            public PositionNotContained {
                Objects.requireNonNull(detail, "detail");
            }
        }

        /**
         * The composition refused for another reason.
         *
         * @param detail the reason the composer named
         * @since 0.1
         */
        record Refused(String detail) implements Composed {

            /** @throws NullPointerException if the detail is {@code null} */
            public Refused {
                Objects.requireNonNull(detail, "detail");
            }
        }
    }

    /**
     * The composition seam: the caller composes the event {@code override} over the changed values, with the plan's
     * position, and answers the version or the position's refusal. The composer reads no store, so the caller owns the
     * request.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface InstanceComposition {

        /**
         * @param values the new values of the plan
         * @return the composed version, or the refusal
         */
        Composed compose(PlanOverrides values);
    }

    /**
     * The production seam: composes the event {@code override} through the real {@link PlanInstanceComposer} over the
     * caller's request, with the plan's position, the validated project and the version in force the request carries.
     * <p>
     * The request supplies everything a composition reads except the new values of the plan: the template, the
     * sub-units, the base facts, the config hash, the waivers, the position, the version in force and the step lists.
     * The request must name the event {@code override} and carry the version in force. This seam replaces the
     * plan-level axes with those of the written document and the posture with the written document's posture or, when
     * that is absent, the posture of the levels below the plan given at construction, carries the document's text as
     * the facts' overrides, composes with the validated project, and maps the composer's refusal or composed version to
     * this class's answer. It reads no store and writes nothing; the caller stages the document in its transaction.
     *
     * @since 0.1
     */
    public static final class EngineComposition implements InstanceComposition {

        private final PlanInstanceComposer composer;

        private final CompositionRequest request;

        private final LandingVariantValidation.Project project;

        private final PlanInstanceHeader.@Nullable Posture basePosture;

        /**
         * @param composer      the real composer of the plan instance
         * @param request       the override request of the version in force, with the plan's position and version in
         *                      force
         * @param project       the project the landing variant is validated against
         * @param basePosture   the posture the levels below the plan resolve, or {@code null} when none sets one; read
         *                      when the written document sets no posture
         * @throws NullPointerException     if the composer, request or project is {@code null}
         * @throws IllegalArgumentException if the request names another event than {@code override} or carries no
         *                                  version in force
         */
        public EngineComposition(PlanInstanceComposer composer, CompositionRequest request,
                LandingVariantValidation.Project project,
                PlanInstanceHeader.@Nullable Posture basePosture) {
            this.composer = Objects.requireNonNull(composer, "composer");
            this.request = Objects.requireNonNull(request, "request");
            this.project = Objects.requireNonNull(project, "project");
            this.basePosture = basePosture;
            if (request.event() != CompositionEvent.OVERRIDE) {
                throw new IllegalArgumentException("the settings composition composes the event override");
            }
            if (request.previous() == null) {
                throw new IllegalArgumentException("the override composition needs the version in force");
            }
        }

        @Override
        public Composed compose(PlanOverrides values) {
            Objects.requireNonNull(values, "values");
            var requestWithValues = new CompositionRequest(request.planId(), request.event(),
                    request.template(), request.templates(), request.subUnits(),
                    factsWith(request.facts(), values, basePosture), request.configHash(), request.providersDigest(),
                    request.waivers(), request.position(), request.previous(), request.verificationSteps(),
                    request.finalizeSteps());
            return switch (composer.compose(requestWithValues, project)) {
                case CompositionResult.Composed(PlanInstance composed) ->
                    new Composed.Version(composed.version());
                case CompositionResult.Refused refused -> refusal(refused);
            };
        }

        private static Composed refusal(CompositionResult.Refused refused) {
            var detail = refused.violations().isEmpty() ? refused.refusal().wireName()
                    : String.join("; ", refused.violations());
            return switch (refused.refusal()) {
                case POSITION_NOT_CONTAINED -> new Composed.PositionNotContained(detail);
                default -> new Composed.Refused(refused.refusal().wireName() + ": " + detail);
            };
        }

        static PlanFacts factsWith(PlanFacts base, PlanOverrides written,
                PlanInstanceHeader.@Nullable Posture basePosture) {
            var axes = new EnumMap<PlanFacts.Axis, Map<PlanFacts.Level, String>>(PlanFacts.Axis.class);
            for (var entry : base.axes().entrySet()) {
                var levels = new EnumMap<PlanFacts.Level, String>(PlanFacts.Level.class);
                levels.putAll(entry.getValue());
                levels.remove(PlanFacts.Level.PLAN);
                if (!levels.isEmpty()) {
                    axes.put(entry.getKey(), levels);
                }
            }
            for (var entry : written.axes().entrySet()) {
                axes.computeIfAbsent(axisOf(entry.getKey()), ignored -> new EnumMap<>(PlanFacts.Level.class))
                        .put(PlanFacts.Level.PLAN, entry.getValue());
            }
            var posture = written.posture() == null ? basePosture
                    : PlanInstanceHeader.Posture.fromWireName(written.posture().wireName()).orElseThrow();
            var overrides = new String(PlanOverridesCodec.write(written), StandardCharsets.UTF_8);
            return new PlanFacts(base.lane(), posture, base.postRun(), base.realizedFootprint(), base.configuration(),
                    base.steps(), base.tasks(), axes, overrides, base.declarations());
        }

        private static PlanFacts.Axis axisOf(PlanOverrides.Axis axis) {
            return switch (axis) {
                case LANDING -> PlanFacts.Axis.LANDING;
                case METHOD -> PlanFacts.Axis.METHOD;
                case ASKING -> PlanFacts.Axis.ASKING;
            };
        }
    }

    /**
     * Validates, composes and writes a change of the plan's own values.
     *
     * @param store       the plan's overrides
     * @param transaction the open transaction of the plan
     * @param planId      the plan whose settings change
     * @param values      the new values
     * @param revision    the revision the operator read
     * @param channel     the channel of the act: {@code cli}, {@code web} or {@code server}
     * @param deviceId    the paired device of a {@code web} act; {@code null} otherwise
     * @param at          the instant of the act
     * @param composition the composition of the event {@code override}
     * @param validation  the facts the change is validated against
     * @return the written document and its composed version, or the refusal; nothing is written on a refusal
     * @throws NullPointerException                        if an argument is {@code null}
     * @throws de.planmarshall.core.config.SettingsConflict if the document holds another revision than {@code revision}
     * @throws de.planmarshall.core.store.StoreRefusal      if the document is unreadable
     */
    @SuppressWarnings("java:S107") // the request is the act's own datum: store, transaction, plan, values, revision,
    // channel, device, instant, composition and validation, each one the caller's answer; a wrapper record would only
    // move the ten components elsewhere.
    public static Result change(PlanOverridesStore store, ScopeTransaction transaction, String planId,
            PlanOverrides values, long revision, String channel, @Nullable String deviceId, Instant at,
            InstanceComposition composition, Validation validation) {
        return change(store, transaction, planId, values, revision, channel, deviceId, at, composition, validation,
                null);
    }

    /**
     * The same change, telling the epic through the follow seam after the caller's commit: the call is registered as
     * an after-commit action of the transaction, so a change that is rolled back tells the epic nothing, and a follow
     * that fails leaves the settings written. A follow that fails on I/O is logged by the commit ({@code PM_CORE-103})
     * and does not reach the caller; any other failure reaches the caller from the commit. The epic is then not told
     * of this change, and nothing tells it later.
     *
     * @param store       the plan's overrides
     * @param transaction the open transaction of the plan
     * @param planId      the plan whose settings change
     * @param values      the new values
     * @param revision    the revision the operator read
     * @param channel     the channel of the act
     * @param deviceId    the paired device, or {@code null}
     * @param at          the instant of the act
     * @param composition the composition of the event {@code override}
     * @param validation  the facts the change is validated against
     * @param follow      the epic-follow seam, or {@code null}
     * @return the written document and its composed version, or the refusal
     */
    @SuppressWarnings("java:S107") // the settings act's seams plus the epic-follow seam
    public static Result change(PlanOverridesStore store, ScopeTransaction transaction, String planId,
            PlanOverrides values, long revision, String channel, @Nullable String deviceId, Instant at,
            InstanceComposition composition, Validation validation,
            @Nullable PlanFollow follow) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(values, "values");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(composition, "composition");
        Objects.requireNonNull(validation, "validation");
        var refused = validate(values, validation);
        if (refused.isPresent()) {
            return refused.get();
        }
        var current = store.read();
        if (current.revision() != revision) {
            throw new SettingsConflict(store.file(), revision, current.revision(), current);
        }
        if (validation.worktreeExists() && !Objects.equals(values.baseBranch(), current.baseBranch())) {
            return new Result.Refused(Refusal.BASE_BRANCH_FIXED, values.baseBranch());
        }
        var by = new PlanOverrides.UpdatedBy(PlanOverrides.Channel.of(channel).orElseThrow(
                () -> new IllegalArgumentException("not a plan settings channel: " + channel)), deviceId);
        var candidate = PlanOverrides.builder()
                .revision(current.revision() + 1)
                .roles(values.roles())
                .axes(values.axes())
                .posture(values.posture())
                .baseBranch(values.baseBranch())
                .integrations(values.integrations())
                .providers(values.providers())
                .updatedAt(at)
                .updatedBy(by)
                .build();
        final int version;
        switch (composition.compose(candidate)) {
            case Composed.Version(int instanceVersion) -> version = instanceVersion;
            case Composed.PositionNotContained(String detail) -> {
                return new Result.Refused(Refusal.POSITION_NOT_CONTAINED, detail);
            }
            case Composed.Refused(String detail) -> {
                return new Result.Refused(Refusal.COMPOSITION_REFUSED, detail);
            }
        }
        var written = store.write(transaction, values, revision, by, at);
        transaction.owe(AuditEvent.planSettingsChanged(planId, channel, deviceId,
                transaction.recordId().value()));
        if (follow != null) {
            transaction.afterCommit(
                    () -> follow.onSettingsChanged(planId, "plan settings changed", channel, deviceId, at));
        }
        return new Result.Applied(written, version);
    }

    private static Optional<Result.Refused> validate(PlanOverrides values, Validation validation) {
        var axis = validateAxes(values, validation);
        if (axis.isPresent()) {
            return axis;
        }
        var role = validateRoles(values, validation);
        if (role.isPresent()) {
            return role;
        }
        return validateProviders(values, validation);
    }

    private static Optional<Result.Refused> validateAxes(PlanOverrides values, Validation validation) {
        if (validation.lane() == PlanInstanceHeader.Lane.ADOPT
                && values.axes().containsKey(PlanOverrides.Axis.LANDING)) {
            return Optional.of(new Result.Refused(Refusal.AXIS_BOUND, PlanOverrides.Axis.LANDING.key()));
        }
        for (var axis : values.axes().entrySet()) {
            if (axis.getKey() == PlanOverrides.Axis.LANDING) {
                var verdict = LandingVariantValidation.validate(axis.getValue(), validation.project());
                if (!verdict.valid()) {
                    return Optional.of(new Result.Refused(Refusal.LANDING_VARIANT_REFUSED, verdict.reason()));
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<Result.Refused> validateRoles(PlanOverrides values, Validation validation) {
        for (var entry : values.roles().entrySet()) {
            var role = entry.getValue();
            if (role.harness() != null && !validation.enrolledHarnesses().contains(role.harness())) {
                return Optional.of(new Result.Refused(Refusal.HARNESS_NOT_ENROLLED, entry.getKey()));
            }
            if (role.model() != null && role.harness() != null
                    && (validation.catalogue() == null
                    || !validation.catalogue().allows(role.harness(), role.model()))) {
                return Optional.of(new Result.Refused(Refusal.MODEL_NOT_ALLOWED, entry.getKey()));
            }
        }
        return Optional.empty();
    }

    private static Optional<Result.Refused> validateProviders(PlanOverrides values, Validation validation) {
        var providers = new ArrayList<String>();
        providers.addAll(values.providers().codeAnalysis());
        providers.addAll(values.providers().reviewBots());
        for (var provider : providers) {
            if (!validation.availableProviders().contains(provider)) {
                return Optional.of(new Result.Refused(Refusal.PROVIDER_UNAVAILABLE, provider));
            }
        }
        return Optional.empty();
    }
}
