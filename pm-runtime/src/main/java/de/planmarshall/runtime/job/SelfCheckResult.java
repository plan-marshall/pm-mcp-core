/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Egress;
import de.planmarshall.core.store.JobRecord.Seccomp;
import de.planmarshall.core.store.StrictJson;

/**
 * What the confinement self-check of {@code pm-exec} established (PM-SEC-5, Job Runtime § Confinement Self-Check): one
 * result per check, each pairing a refusal with its positive control, read from the one JSON line the launcher's
 * {@code --self-check} mode writes.
 * <p>
 * The result never claims that a mechanism holds by itself: a check that refused nothing is
 * {@link Outcome#NOT_REFUSING} and downgrades the member it governs, a check whose positive control failed is
 * {@link Outcome#CONTROL_FAILED} and refuses the start of every worker, and a platform that offers the mechanism not at
 * all reports {@link Outcome#NOT_APPLICABLE}. The runtime applies the result through {@link #confinement(Confinement)},
 * {@link #egress(Egress)}, {@link #seccomp(Seccomp)} and {@link #gitMetadata(JobRecord.GitMetadata)}, and refuses a job
 * whose profile needs a mechanism the check could not establish through {@link #refusal(Set)}.
 * <p>
 * The line the launcher writes is
 * {@code {"pm_exec":"self_check","checks":{"filesystem":"enforced","egress":"enforced","resolver":"enforced",
 * "seccomp":"enforced","signal":"not_applicable","git_metadata":"enforced","withheld":"enforced"}}}; the mode itself is
 * owed in {@code pm-exec}
 * ({@code exec-hardening} of {@code pm-mcp-clients}).
 *
 * @param checks the result of every check; every {@link Check} is present exactly once
 * @since 0.1
 */
public record SelfCheckResult(Map<Check, Outcome> checks) {

    /** The marker of the self-check line. */
    public static final String MARKER = "self_check";

    /** The member that carries the marker. */
    public static final String PM_EXEC = "pm_exec";

    /** The member that carries the checks. */
    public static final String CHECKS_MEMBER = "checks";

    /**
     * @throws NullPointerException     if the map is {@code null}
     * @throws IllegalArgumentException if a check is missing from the map
     */
    public SelfCheckResult {
        checks = Map.copyOf(Objects.requireNonNull(checks, CHECKS_MEMBER));
        if (!checks.keySet().equals(EnumSet.allOf(Check.class))) {
            throw new IllegalArgumentException("A self-check reports every check: " + checks.keySet());
        }
    }

    /** The checks the self-check runs. */
    public enum Check {

        /** A write outside the write set is refused and one inside succeeds. */
        FILESYSTEM("filesystem"),

        /** A direct {@code connect(2)} outside the machine is refused and a proxy {@code CONNECT} is admitted. */
        EGRESS("egress"),

        /** A name lookup is refused. */
        RESOLVER("resolver"),

        /** A refused system call of the filter fails. */
        SECCOMP("seccomp"),

        /** A signal to the runtime is refused. */
        SIGNAL("signal"),

        /** A write to the git metadata of a fixture repository and its linked worktree is refused. */
        GIT_METADATA("git_metadata"),

        /** A read of a withheld fixture file is refused while the file beside it is read. */
        WITHHELD("withheld");

        private final String wireName;

        Check(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the check in the self-check line */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a check in the self-check line
         * @return the check of that name; empty if no check has it
         */
        public static Optional<Check> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The outcome of one check. */
    public enum Outcome {

        /** The refusal happened and its positive control succeeded. */
        ENFORCED("enforced"),

        /** The refusal did not happen: the mechanism is in place but refuses nothing. */
        NOT_REFUSING("not_refusing"),

        /** The positive control failed: the confinement would break the job. */
        CONTROL_FAILED("control_failed"),

        /** The platform offers the mechanism not at all. */
        NOT_APPLICABLE("not_applicable");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the outcome in the self-check line */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of an outcome in the self-check line
         * @return the outcome of that name; empty if no outcome has it
         */
        public static Optional<Outcome> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** A mechanism a profile needs of the confinement. */
    public enum Need {

        /** The filesystem confinement must refuse a write outside the write set. */
        FILESYSTEM,

        /** The egress proxy must be the only route out. */
        EGRESS,

        /** The system call filter must refuse a refused call. */
        SECCOMP
    }

    /** Why the self-check refuses a job whose profile needs more than the check established. */
    public enum Refusal {

        /** The filesystem confinement refused nothing. */
        CONFINEMENT_UNAVAILABLE("confinement_unavailable"),

        /** The egress proxy is not the only route out, or a name lookup was not refused. */
        EGRESS_UNENFORCED("egress_unenforced"),

        /** The system call filter refused nothing, or the platform offers none. */
        SECCOMP_UNAVAILABLE("seccomp_unavailable"),

        /** A positive control failed, so the confinement would break the job. */
        POSITIVE_CONTROL_FAILED("self_check_positive_control_failed");

        private final String wireName;

        Refusal(String wireName) {
            this.wireName = wireName;
        }

        /** @return the refusal reason as the runtime records it */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Reads the one self-check line.
     *
     * @param line the line the launcher's {@code --self-check} mode wrote
     * @return the result of every check
     * @throws IOException if the line is no self-check line
     */
    public static SelfCheckResult parse(String line) throws IOException {
        Objects.requireNonNull(line, "line");
        var seen = new HashSet<String>();
        try (var parser = StrictJson.factory().createParser(line)) {
            parser.nextToken();
            StrictJson.requireObject(parser, "self-check");
            var markerSeen = false;
            Map<Check, Outcome> checks = null;
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = StrictJson.nextField(parser, seen);
                switch (field) {
                    case PM_EXEC -> {
                        markerSeen = true;
                        marker(StrictJson.string(parser, field));
                    }
                    case CHECKS_MEMBER -> checks = checks(parser);
                    default -> throw StrictJson.undeclared(field);
                }
            }
            if (parser.nextToken() != null) {
                throw StrictJson.unreadable("content after the self-check line");
            }
            if (!markerSeen) {
                throw StrictJson.unreadable("the self-check line names no '" + PM_EXEC + "'");
            }
            if (checks == null) {
                throw StrictJson.unreadable("the self-check line names no checks");
            }
            return new SelfCheckResult(checks);
        } catch (StrictJson.Malformed | IllegalArgumentException e) {
            throw new IOException("The self-check line is no self-check: " + e.getMessage(), e);
        }
    }

    /** @return whether the filesystem confinement refused a write outside the write set */
    public boolean filesystemEnforced() {
        return checks.get(Check.FILESYSTEM) == Outcome.ENFORCED;
    }

    /** @return whether the egress proxy is the only route out and a name lookup was refused */
    public boolean egressEnforced() {
        return checks.get(Check.EGRESS) == Outcome.ENFORCED && checks.get(Check.RESOLVER) == Outcome.ENFORCED;
    }

    /** @return whether the system call filter refused a refused call */
    public boolean seccompEnforced() {
        return checks.get(Check.SECCOMP) == Outcome.ENFORCED;
    }

    /** @return whether the git metadata and withheld-file checks both refused what they should */
    public boolean gitMetadataEnforced() {
        return checks.get(Check.GIT_METADATA) == Outcome.ENFORCED && checks.get(Check.WITHHELD) == Outcome.ENFORCED;
    }

    /** @return whether every positive control succeeded, so the confinement breaks no admitted operation */
    public boolean positiveControlsHeld() {
        return checks.values().stream().noneMatch(outcome -> outcome == Outcome.CONTROL_FAILED);
    }

    /**
     * @param applied the confinement a launch report states
     * @return the confinement a job may record: {@code unavailable} when the filesystem check refused nothing
     */
    public Confinement confinement(Confinement applied) {
        Objects.requireNonNull(applied, "applied");
        return filesystemEnforced() ? applied : Confinement.UNAVAILABLE;
    }

    /**
     * @param stated the egress value a launch report states
     * @return the egress a job may record: {@code unenforced} when the proxy or the resolver check refused nothing
     */
    public Egress egress(Egress stated) {
        Objects.requireNonNull(stated, "stated");
        return egressEnforced() ? stated : Egress.UNENFORCED;
    }

    /**
     * @param stated the system call filter a launch report states; {@code null} when it names none
     * @return the filter a job may record: {@code unavailable} when the check refused nothing
     */
    public Seccomp seccomp(@Nullable Seccomp stated) {
        return seccompEnforced() && stated != null ? stated : Seccomp.UNAVAILABLE;
    }

    /**
     * @param stated the git-metadata value a launch report states
     * @return the value the worker's record carries: {@code unenforced} when the git metadata or the withheld-file
     *         check refused nothing
     */
    public JobRecord.GitMetadata gitMetadata(JobRecord.GitMetadata stated) {
        Objects.requireNonNull(stated, "stated");
        return gitMetadataEnforced() ? stated : JobRecord.GitMetadata.UNENFORCED;
    }

    /**
     * @param needs the mechanisms the job's profile needs
     * @return why the self-check refuses the job; empty when it established every needed mechanism
     */
    public Optional<Refusal> refusal(Set<Need> needs) {
        return refusal(needs, () -> false);
    }

    /**
     * The refusal of a job on a machine whose operator may have accepted unenforced egress (Job Runtime § Worker
     * Egress): the acceptance is asked only when the job needs egress and the check did not establish it, and a job it
     * admits records {@code unenforced} through {@link #egress(Egress)}.
     *
     * @param needs                    the mechanisms the job's profile needs
     * @param unenforcedEgressAccepted whether the operator's acceptance of unenforced egress holds for the machine
     * @return why the self-check refuses the job; empty when it established every needed mechanism, or the one it did
     *         not establish is the egress the operator accepted
     */
    public Optional<Refusal> refusal(Set<Need> needs, BooleanSupplier unenforcedEgressAccepted) {
        Objects.requireNonNull(needs, "needs");
        Objects.requireNonNull(unenforcedEgressAccepted, "unenforcedEgressAccepted");
        if (!positiveControlsHeld()) {
            return Optional.of(Refusal.POSITIVE_CONTROL_FAILED);
        }
        if (needs.contains(Need.FILESYSTEM) && !filesystemEnforced()) {
            return Optional.of(Refusal.CONFINEMENT_UNAVAILABLE);
        }
        if (needs.contains(Need.EGRESS) && !egressEnforced() && !unenforcedEgressAccepted.getAsBoolean()) {
            return Optional.of(Refusal.EGRESS_UNENFORCED);
        }
        if (needs.contains(Need.SECCOMP) && !seccompEnforced()) {
            return Optional.of(Refusal.SECCOMP_UNAVAILABLE);
        }
        return Optional.empty();
    }

    /**
     * The refusal of a {@code build} or {@code project_script} job before its spawn (Job Runtime § Build Egress): on a
     * machine whose egress check refused nothing such a job starts only with the open network of its enrolment, which
     * asks for no enforcement, or with the operator's acceptance of unenforced egress, and it then records
     * {@code unenforced}. Every other kind keeps the network its operation needs and is never refused here.
     *
     * @param kind                     the kind of the job
     * @param openNetwork              whether the project's enrolment opts into {@code build_network: open}
     * @param unenforcedEgressAccepted whether the operator's acceptance of unenforced egress holds for the machine;
     *                                 asked only for a job this method would refuse otherwise
     * @return {@link Refusal#EGRESS_UNENFORCED} for a job that must not start; empty otherwise
     */
    public Optional<Refusal> buildEgressRefusal(JobId.Kind kind, boolean openNetwork,
            BooleanSupplier unenforcedEgressAccepted) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(unenforcedEgressAccepted, "unenforcedEgressAccepted");
        var confinedKind = kind == JobId.Kind.BUILD || kind == JobId.Kind.PROJECT_SCRIPT;
        if (!confinedKind || openNetwork || egressEnforced() || unenforcedEgressAccepted.getAsBoolean()) {
            return Optional.empty();
        }
        return Optional.of(Refusal.EGRESS_UNENFORCED);
    }

    private static Map<Check, Outcome> checks(JsonParser parser) throws IOException {
        StrictJson.requireObject(parser, CHECKS_MEMBER);
        var seen = new HashSet<String>();
        Map<Check, Outcome> checks = new EnumMap<>(Check.class);
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = StrictJson.nextField(parser, seen);
            var check = Check.fromWireName(field).orElseThrow(() -> StrictJson.undeclared(field));
            var wireName = StrictJson.string(parser, field);
            var outcome = Outcome.fromWireName(wireName).orElseThrow(() -> StrictJson.unreadable(
                    "'%s' has the undeclared outcome '%s'".formatted(field, wireName)));
            checks.put(check, outcome);
        }
        StrictJson.requireFields(seen, CHECKS_MEMBER,
                Arrays.stream(Check.values()).map(Check::wireName).toArray(String[]::new));
        return checks;
    }

    private static void marker(String marker) {
        if (!MARKER.equals(marker)) {
            throw StrictJson.unreadable("'%s' has the undeclared value '%s'".formatted(PM_EXEC, marker));
        }
    }
}
