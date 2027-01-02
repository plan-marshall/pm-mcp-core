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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.LoadedProfile;
import de.planmarshall.core.profile.ProfileSetKind;
import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.ProfileValidator;
import de.planmarshall.core.profile.VerificationRecord;
import de.planmarshall.core.role.HarnessProfile;
import de.planmarshall.core.role.RoleClass;

/**
 * The verification-record gate (PM-CLIENT-5, Runtime check on load; PM-SEC-8, Consent Before Acting): the pure
 * predicate the supervisor consults before every start, which decides whether a machine or project profile's claims may
 * be believed on the platform the runtime runs on.
 * <p>
 * No value of a profile is believed because the profile says so. A shipped profile is trusted as today — the release
 * compiled its document — while a machine or project profile makes exactly three claims that the gate examines:
 * {@code worker.eligible: true} is honoured only when the record carries {@code faults} with at least ten trials, the
 * confinement its operating system's verification records — Landlock on Linux, the sandbox profile on macOS —
 * {@code paths} and {@code egress} as {@code passed} (or an {@code egress} recorded {@code unenforced} that the
 * machine has accepted), a non-null {@code zero_tool} class only when {@code classes} and {@code isolation} passed, and
 * an {@code enforced} tool set on {@code writer} or {@code read_only} only when the record measured the {@code classes}
 * and {@code isolation} stages that establish it. The record must be the one written for
 * this document: its {@code profile_digest} is compared with the canonical-JSON digest of the loaded profile. Beyond the
 * claim's own stages, every stage the record carries must be {@code passed}, except the {@code not_run} of the four
 * stages the specification may skip for a draft that declares nothing to run them on ({@code events}, {@code settings},
 * {@code paths} and {@code resumability}): those settle no claim of the gate. A record that measured a failure anywhere
 * does not establish the profile's claims. A record written on another operating system or architecture refuses,
 * leaving the profile usable for detection and rendering but its harness ineligible for workers. A profile that makes
 * no claim ({@code eligible: false}, {@code zero_tool: null}, every tool set {@code advisory}) passes untouched.
 * <p>
 * The specification's egress-acceptance half is asked by the gate at every verdict: whether the operator accepted
 * unenforced egress is the machine's consent {@code accept_unenforced_egress}, so the gate takes a supplier of it, the
 * consent store's reader in the daemon, whose default is "not accepted" (ADR runtime-worker/015). A withdrawal therefore
 * refuses the next start. The gate builds neither the acceptance nor the record of it. A record states
 * unenforced egress in the {@code egress} stage's {@code results} as {@code enforcement: unenforced}; the
 * specification's closed-data sentence names the results of the stages {@code events} and {@code usage} only, and the
 * spelling of the {@code egress} carrier is this gate's contract until the verification runner's plan writes it into
 * the specification.
 * <p>
 * The refusal is a function of the claim alone: the claimed stages are examined in the order the claim names them, and
 * every other recorded stage in its name's order, so a record's own stage order never changes the refusal, and no step
 * reads the host's clock.
 * <p>
 * The class is the {@link SupervisorEnvironment.EligibilityGate} of the supervisor's start path and a value over the
 * profile it guards: {@link #evaluate(LoadedProfile, RuntimePlatform, HarnessProfile)} is the pure predicate, and
 * {@link #of(LoadedProfile, RuntimePlatform)} builds the gate the environment consults.
 *
 * @since 0.1
 */
public final class ProfileWorkerEligibility implements SupervisorEnvironment.EligibilityGate {

    private static final String PASSED = "passed";
    private static final String FAILED = "failed";
    private static final String NOT_RUN = "not_run";

    private static final String FAULTS_STAGE = "faults";
    private static final String PATHS_STAGE = "paths";
    private static final String EGRESS_STAGE = "egress";
    private static final String ISOLATION_STAGE = "isolation";
    private static final String CLASSES_STAGE = "classes";
    private static final String EVENTS_STAGE = "events";
    private static final String SETTINGS_STAGE = "settings";
    private static final String RESUMABILITY_STAGE = "resumability";

    /** The profile member {@code headless} the optional-stage inputs are read from. */
    private static final String HEADLESS = "headless";

    /** The trials the stage {@code faults} needs before an eligible claim may rest on it. */
    private static final int MINIMUM_FAULTS_TRIALS = 10;

    /** The confinement each operating system's verification records; any other pair establishes none. */
    private static final Map<String, String> CONFINEMENTS = Map.of("linux", "landlock", "darwin", "sandbox");

    /** The result under which the stage {@code egress} records whether it enforced egress (ADR runtime-worker/015). */
    private static final String ENFORCEMENT_RESULT = "enforcement";
    private static final String ENFORCED = "enforced";

    private static final List<String> ELIGIBLE_STAGES = List.of(FAULTS_STAGE, PATHS_STAGE, EGRESS_STAGE);

    /** The stages a class claim rests on: a {@code zero_tool} class and an enforced tool set alike. */
    private static final List<String> CLASS_CLAIM_STAGES = List.of(CLASSES_STAGE, ISOLATION_STAGE);

    /** The stages an endpoint harness's verification records: its profile carries no worker, tool or session claim. */
    private static final List<String> ENDPOINT_STAGES = ProfileStages.ENDPOINT_STAGES;

    /**
     * The stages the specification may record as {@code not_run} for a draft that declares nothing to run them on: the
     * stage {@code events} only for a draft whose {@code headless.events} is null, {@code settings} only for a draft
     * without inline settings or a harness switch, {@code resumability} only for a draft that declares no form
     * ({@code headless.resumability.hold} is not {@code true} and {@code headless.resumability.resume} is {@code null}),
     * and
     * {@code paths} only where the platform confines jobs. In the incidental loop — a stage the record carries beside the
     * claim — a {@code not_run} of one of them is not a refusal, because the specification itself skipped the stage
     * (ADR core-profile/018). A claimed stage is still refused when it did not run ({@code paths} is a claimed stage of an
     * eligible profile), and a stage that FAILED is refused as before.
     */
    private static final Set<String> OPTIONAL_STAGES = Set.of(EVENTS_STAGE, SETTINGS_STAGE, PATHS_STAGE,
            RESUMABILITY_STAGE);

    private static final BooleanSupplier NOT_ACCEPTED = () -> false;

    private static final String ARG_HOST_TOOLS = "hostTools";

    private final LoadedProfile profile;
    private final RuntimePlatform platform;
    private final HarnessProfile facts;
    private final BooleanSupplier unenforcedEgressAccepted;
    private final Map<String, Path> hostTools;

    private ProfileWorkerEligibility(LoadedProfile profile, RuntimePlatform platform,
            BooleanSupplier unenforcedEgressAccepted, Map<String, Path> hostTools) {
        this.profile = profile;
        this.platform = platform;
        this.facts = HarnessProfile.of(profile);
        this.unenforcedEgressAccepted = unenforcedEgressAccepted;
        this.hostTools = Objects.requireNonNull(hostTools, ARG_HOST_TOOLS);
    }

    /**
     * @param profile  the effective profile of the harness the supervisor would start a worker on
     * @param platform the platform the runtime runs on
     * @return the gate over the profile and the platform, without an acceptance of unenforced egress
     * @throws NullPointerException if a value is {@code null}
     */
    public static ProfileWorkerEligibility of(LoadedProfile profile, RuntimePlatform platform) {
        return of(profile, platform, NOT_ACCEPTED, Map.of());
    }

    /**
     * @param profile   the effective profile of the harness the supervisor would start a worker on
     * @param platform  the platform the runtime runs on
     * @param hostTools the enrolled machine host tools' absolute paths by name
     * @return the gate over the profile, the platform and the enrolled host tools
     * @throws NullPointerException if a value is {@code null}
     */
    public static ProfileWorkerEligibility of(LoadedProfile profile, RuntimePlatform platform,
            Map<String, Path> hostTools) {
        return of(profile, platform, NOT_ACCEPTED, hostTools);
    }

    /**
     * @param profile                  the effective profile of the harness the supervisor would start a worker on
     * @param platform                 the platform the runtime runs on
     * @param unenforcedEgressAccepted whether the operator's acceptance of unenforced egress holds for the machine, asked
     *                                 by every verdict that meets an {@code egress} stage recorded {@code unenforced} and
     *                                 by no other
     *                                 ({@link de.planmarshall.core.config.UnenforcedEgressAcceptance})
     * @return the gate over the profile, the platform and the machine's acceptance
     * @throws NullPointerException if a value is {@code null}
     */
    public static ProfileWorkerEligibility of(LoadedProfile profile, RuntimePlatform platform,
            BooleanSupplier unenforcedEgressAccepted) {
        return of(profile, platform, unenforcedEgressAccepted, Map.of());
    }

    /**
     * @param profile                  the effective profile of the harness the supervisor would start a worker on
     * @param platform                 the platform the runtime runs on
     * @param unenforcedEgressAccepted whether the operator's acceptance of unenforced egress holds for the machine
     * @param hostTools                the enrolled machine host tools' absolute paths by name
     * @return the gate over the profile, the platform, the acceptance and the host tools
     * @throws NullPointerException if a value is {@code null}
     */
    public static ProfileWorkerEligibility of(LoadedProfile profile, RuntimePlatform platform,
            BooleanSupplier unenforcedEgressAccepted, Map<String, Path> hostTools) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(platform, "platform");
        Objects.requireNonNull(unenforcedEgressAccepted, "unenforcedEgressAccepted");
        Objects.requireNonNull(hostTools, ARG_HOST_TOOLS);
        return new ProfileWorkerEligibility(profile, platform, unenforcedEgressAccepted, hostTools);
    }

    /**
     * @param profile the effective profile of the harness the supervisor would start a worker on
     * @return the gate over the profile and the platform this runtime runs on, without an acceptance of unenforced
     *         egress
     * @throws NullPointerException if the profile is {@code null}
     */
    public static ProfileWorkerEligibility of(LoadedProfile profile) {
        return of(profile, RuntimePlatform.current(), NOT_ACCEPTED, Map.of());
    }

    /**
     * {@inheritDoc}
     * <p>
     * The gate decides from the profile's claims alone: the role and the harness are the caller's names for the worker
     * it wants to start, and the profile the gate holds is already the effective one of that harness. The refusal it
     * finds is available from {@link #verdict()}; the start path reads only {@code admits}, and a report asks the verdict
     * for the reason, the stage and the harness id.
     */
    @Override
    public boolean admits(String role, String harness) {
        return verdict().isEligible();
    }

    /** @return the verdict over the profile's claims */
    public EligibilityVerdict verdict() {
        return evaluate(profile, platform, facts, unenforcedEgressAccepted, hostTools);
    }

    /** @return the profile the gate guards */
    public LoadedProfile profile() {
        return profile;
    }

    /**
     * The pure predicate: whether the profile's claims are established by its verification record on the platform.
     * <p>
     * A shipped profile is honoured, and so is a machine or project profile that makes no claim. A claimed profile is
     * refused when it has no record, when the record was written on another platform, when the record's digest is not
     * the digest of the profile, when an eligible claim rests on a platform without its operating system's confinement,
     * when a stage its claim rests on is absent from the record, when the {@code faults} stage ran fewer than ten trials,
     * when the {@code egress} stage records unenforced egress the machine has not accepted, or when a recorded stage is
     * not {@code passed} and is not one of the four the specification may skip. The stages the claim itself rests on are
     * examined first, so the refusal names the stage that decided the claim where one exists.
     *
     * @param profile  the profile whose claims are examined
     * @param platform the platform the runtime runs on
     * @param facts    the facts projected from the profile
     * @return the verdict
     * @throws NullPointerException if a value is {@code null}
     */
    public static EligibilityVerdict evaluate(LoadedProfile profile, RuntimePlatform platform, HarnessProfile facts) {
        return evaluate(profile, platform, facts, NOT_ACCEPTED, Map.of());
    }

    /**
     * The predicate, with the machine's acceptance of unenforced egress as its one input that is asked and not handed
     * in: it is read when the {@code egress} stage is recorded {@code unenforced}, and not at all for a record with
     * enforced egress.
     *
     * @param profile                  the profile whose claims are examined
     * @param platform                 the platform the runtime runs on
     * @param facts                    the facts projected from the profile
     * @param unenforcedEgressAccepted whether the operator's acceptance of unenforced egress holds for the machine
     * @return the verdict
     * @throws NullPointerException if a value is {@code null}
     */
    public static EligibilityVerdict evaluate(LoadedProfile profile, RuntimePlatform platform, HarnessProfile facts,
            BooleanSupplier unenforcedEgressAccepted) {
        return evaluate(profile, platform, facts, unenforcedEgressAccepted, Map.of());
    }

    /**
     * The predicate with the enrolled machine host tools: a profile whose helper names a host tool that is not enrolled
     * is refused {@code helper_tool_missing}, whatever its record claims.
     *
     * @param profile                  the profile whose claims are examined
     * @param platform                 the platform the runtime runs on
     * @param facts                    the facts projected from the profile
     * @param unenforcedEgressAccepted whether the operator's acceptance of unenforced egress holds for the machine
     * @param hostTools                the enrolled machine host tools' absolute paths by name
     * @return the verdict
     * @throws NullPointerException if a value is {@code null}
     */
    public static EligibilityVerdict evaluate(LoadedProfile profile, RuntimePlatform platform, HarnessProfile facts,
            BooleanSupplier unenforcedEgressAccepted, Map<String, Path> hostTools) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(platform, "platform");
        Objects.requireNonNull(facts, "facts");
        Objects.requireNonNull(unenforcedEgressAccepted, "unenforcedEgressAccepted");
        Objects.requireNonNull(hostTools, ARG_HOST_TOOLS);
        if (helperToolMissing(profile, hostTools)) {
            return refuse(EligibilityRefusal.Reason.HELPER_TOOL_MISSING, null, profile);
        }
        if (profile.kind() == ProfileSetKind.SHIPPED) {
            return EligibilityVerdict.eligible();
        }
        var endpoint = ProfileValidator.isEndpoint(profile.document());
        var claimedStages = claimedStages(profile, facts);
        if (claimedStages.isEmpty()) {
            return EligibilityVerdict.eligible();
        }
        var verificationRecord = profile.verificationRecord();
        if (verificationRecord == null) {
            return refuse(EligibilityRefusal.Reason.RECORD_ABSENT, null, profile);
        }
        var recordRefusal = recordRefusal(profile, platform, facts, verificationRecord, endpoint);
        if (recordRefusal.isPresent()) {
            return recordRefusal.get();
        }
        var pathsExpected = confined(verificationRecord.platform());
        var claimedRefusal = stagesRefusal(verificationRecord, claimedStages, profile, unenforcedEgressAccepted,
                pathsExpected, false);
        if (claimedRefusal.isPresent()) {
            return claimedRefusal.get();
        }
        var incidentalStages = new TreeSet<>(verificationRecord.stages().keySet());
        incidentalStages.removeAll(claimedStages);
        var incidentalRefusal = stagesRefusal(verificationRecord, incidentalStages, profile, unenforcedEgressAccepted,
                pathsExpected, true);
        return incidentalRefusal.orElse(EligibilityVerdict.eligible());
    }

    private static Optional<EligibilityVerdict> recordRefusal(LoadedProfile profile, RuntimePlatform platform,
            HarnessProfile facts, VerificationRecord verificationRecord, boolean endpoint) {
        if (!platform.matches(verificationRecord.platform())) {
            return Optional.of(refuse(EligibilityRefusal.Reason.OTHER_PLATFORM, null, profile));
        }
        if (!profile.digest().equals(verificationRecord.profileDigest())) {
            return Optional.of(refuse(EligibilityRefusal.Reason.DIGEST_MISMATCH, null, profile));
        }
        if (!endpoint && facts.eligible() && !confined(verificationRecord.platform())) {
            return Optional.of(refuse(EligibilityRefusal.Reason.NO_CONFINEMENT, null, profile));
        }
        return Optional.empty();
    }

    private static Optional<EligibilityVerdict> stagesRefusal(VerificationRecord verificationRecord,
            Collection<String> stages, LoadedProfile profile, BooleanSupplier unenforcedEgressAccepted,
            boolean pathsExpected, boolean incidental) {
        for (var stage : stages) {
            var recorded = verificationRecord.stages().get(stage);
            if (recorded == null) {
                if (!incidental) {
                    return Optional.of(refuse(EligibilityRefusal.Reason.CLAIM_STAGE_ABSENT, stage, profile));
                }
                throw new IllegalStateException("Incidental stage absent from record: " + stage);
            }
            var refusal = refusalOf(recorded, stage, profile, unenforcedEgressAccepted, incidental, pathsExpected);
            if (refusal.isPresent()) {
                return Optional.of(EligibilityVerdict.refused(refusal.get()));
            }
        }
        return Optional.empty();
    }

    private static boolean helperToolMissing(LoadedProfile profile, Map<String, Path> hostTools) {
        var helpers = profile.document().member(HEADLESS).flatMap(headless -> headless.member("helpers"));
        if (helpers.isEmpty()) {
            return false;
        }
        for (var helper : helpers.get().elements()) {
            var variable = helper.member("variable").flatMap(JsonNode::text);
            var hostTool = helper.member("host_tool").flatMap(JsonNode::text);
            if (variable.isPresent() && hostTool.isPresent() && !hostTools.containsKey(hostTool.get())) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param facts the facts projected from a profile
     * @return the stages the profile's claims rest on; empty when the profile makes no claim
     */
    private static List<String> claimedStages(LoadedProfile profile, HarnessProfile facts) {
        if (ProfileValidator.isEndpoint(profile.document())) {
            return ENDPOINT_STAGES;
        }
        var stages = new ArrayList<String>();
        if (facts.eligible()) {
            stages.addAll(ELIGIBLE_STAGES);
        }
        if (facts.runs(RoleClass.ZERO_TOOL) || enforcesAToolSet(facts)) {
            CLASS_CLAIM_STAGES.stream().filter(stage -> !stages.contains(stage)).forEach(stages::add);
        }
        return List.copyOf(stages);
    }

    /**
     * @param facts the facts projected from a profile
     * @return whether the profile claims an enforced tool set on a role class that has one
     */
    private static boolean enforcesAToolSet(HarnessProfile facts) {
        return Stream.of(RoleClass.WRITER, RoleClass.READ_ONLY)
                .anyMatch(roleClass -> facts.toolSet(roleClass)
                        .filter(HarnessProfile.ToolSet.ENFORCED::equals).isPresent());
    }

    private static Optional<EligibilityRefusal> refusalOf(VerificationRecord.Stage stage, String name,
            LoadedProfile profile, BooleanSupplier unenforcedEgressAccepted, boolean incidental,
            boolean pathsExpected) {
        return switch (stage.status()) {
            case PASSED -> stageFactRefusal(stage, name, profile, unenforcedEgressAccepted);
            case FAILED -> Optional.of(
                    new EligibilityRefusal(EligibilityRefusal.Reason.STAGE_FAILED, name, profile.harnessId()));
            case NOT_RUN -> incidental && OPTIONAL_STAGES.contains(name)
                    && !declaresInput(name, profile, pathsExpected) ? Optional.empty()
                    : Optional.of(new EligibilityRefusal(EligibilityRefusal.Reason.STAGE_NOT_RUN, name,
                    profile.harnessId()));
            default -> throw new IllegalStateException("Not a stage status: " + stage.status());
        };
    }

    /**
     * @param name          an optional stage
     * @param profile       the profile under test
     * @param pathsExpected whether the platform the record names confines jobs, which is when {@code paths} runs
     * @return whether the profile declares the input the stage would run on, so that its {@code not_run} is a refusal
     *         rather than the specification's skip
     */
    private static boolean declaresInput(String name, LoadedProfile profile, boolean pathsExpected) {
        return switch (name) {
            case EVENTS_STAGE -> declared(profile, "/events");
            case SETTINGS_STAGE -> declared(profile, "/inline_settings") || envDeclared(profile);
            case RESUMABILITY_STAGE -> formDeclared(profile);
            case PATHS_STAGE -> pathsExpected;
            default -> true;
        };
    }

    /**
     * @param profile the profile under test
     * @return whether the profile declares a resumability form: {@code headless.resumability.hold} is the boolean
     *         {@code true}, or {@code headless.resumability.resume} is present and not the JSON {@code null}. A
     *         {@code resumability} object with {@code hold} {@code false} and {@code resume} {@code null} declares none
     *         — the shape {@code ProfileValidator} accepts and the specification calls "No form declared" — so the
     *         specification skips the stage for it. {@code hold} is a boolean the validator requires, so it is never
     *         {@code null}, and a {@code false} declares nothing.
     */
    private static boolean formDeclared(LoadedProfile profile) {
        // the specification names the profile member headless.resumability as it names the verification stage
        return profile.document().member(HEADLESS)
                .flatMap(headless -> headless.member(RESUMABILITY_STAGE))
                .filter(resumability -> holdDeclared(resumability) || resumeDeclared(resumability))
                .isPresent();
    }

    private static boolean holdDeclared(JsonNode resumability) {
        return resumability.member("hold").flatMap(JsonNode::booleanValue).orElse(false);
    }

    private static boolean resumeDeclared(JsonNode resumability) {
        return resumability.member("resume").filter(value -> !value.isNull()).isPresent();
    }

    /**
     * @param profile the profile under test
     * @return whether {@code headless.env} names a switch at all. The switch vocabulary that sets an inline-settings
     *         mechanism is not defined yet, so the fail-closed reading holds: an environment the launch sets makes the
     *         stage {@code settings} required. The consequence: a claimed machine or project profile with a non-empty
     *         {@code headless.env} whose record carries {@code settings} as {@code not_run} is refused, while a shipped
     *         profile is never examined.
     */
    private static boolean envDeclared(LoadedProfile profile) {
        return profile.document().member(HEADLESS)
                .flatMap(headless -> headless.member("env"))
                .filter(env -> env.isObject() && !env.members().isEmpty())
                .isPresent();
    }

    private static boolean declared(LoadedProfile profile, String pointer) {
        var name = pointer.startsWith("/") ? pointer.substring(1) : pointer;
        return profile.document().member(HEADLESS)
                .flatMap(headless -> headless.member(name))
                .filter(value -> !value.isNull())
                .isPresent();
    }

    /**
     * The fact a {@code passed} stage must still establish: the {@code faults} stage its ten trials, and the
     * {@code egress} stage that it enforced egress or that the machine accepted its {@code unenforced} recording.
     *
     * @param stage                    the recorded stage
     * @param name                     the stage's name
     * @param profile                  the profile under test
     * @param unenforcedEgressAccepted whether the operator's acceptance of unenforced egress holds for the machine
     * @return the refusal when the stage does not establish its fact; empty otherwise
     */
    private static Optional<EligibilityRefusal> stageFactRefusal(VerificationRecord.Stage stage, String name,
            LoadedProfile profile, BooleanSupplier unenforcedEgressAccepted) {
        if (FAULTS_STAGE.equals(name) && (stage.trials() == null || stage.trials() < MINIMUM_FAULTS_TRIALS)) {
            return Optional.of(new EligibilityRefusal(EligibilityRefusal.Reason.FAULTS_TRIALS_INSUFFICIENT, name,
                    profile.harnessId()));
        }
        if (EGRESS_STAGE.equals(name) && unenforced(stage) && !unenforcedEgressAccepted.getAsBoolean()) {
            return Optional.of(new EligibilityRefusal(EligibilityRefusal.Reason.EGRESS_UNENFORCED, name,
                    profile.harnessId()));
        }
        return Optional.empty();
    }

    /**
     * @param platform the platform a record was written on
     * @return whether the platform names the confinement its operating system's verification records: Landlock on
     *         {@code linux}, the sandbox profile on {@code darwin}. A confinement of the other operating system, the
     *         closed value {@code none} and any value outside the pair establish none.
     */
    private static boolean confined(VerificationRecord.Platform platform) {
        return platform.confinement().equals(CONFINEMENTS.get(platform.os()));
    }

    /**
     * @param stage the stage {@code egress}
     * @return whether the stage records that egress could not be enforced. The record carries that in the stage's
     *         {@code results} under {@code enforcement}; a stage that states an enforcement at all and does not state
     *         {@code enforced} is read as unenforced, the closed side, and a stage that states none is read as the
     *         specification's plain {@code passed}.
     */
    private static boolean unenforced(VerificationRecord.Stage stage) {
        return !ENFORCED.equals(stage.results().getOrDefault(ENFORCEMENT_RESULT, ENFORCED));
    }

    private static EligibilityVerdict refuse(EligibilityRefusal.Reason reason, @Nullable String stage,
            LoadedProfile profile) {
        return EligibilityVerdict.refused(new EligibilityRefusal(reason, stage, profile.harnessId()));
    }
}
