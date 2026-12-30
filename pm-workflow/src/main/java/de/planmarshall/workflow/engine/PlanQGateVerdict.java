/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingPhase;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ResolveState;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.TaskGraphValidator;

/**
 * The pure logic of the Phase 4 Q-Gate {@code plan.qgate} (State Catalogue § {@code plan.qgate}; Phase Workflows §
 * Q-Gate Validation Loop, the validator table's row "Task bundle checks (verification-command coverage, dependency
 * graph)", mechanical, blocking).
 * <p>
 * The mechanical checks over the persisted task bundle are the verification coverage (every task that is not
 * {@code removed} or {@code infeasible} carries at least one verification command, and an implementing or testing task
 * among them at least one criterion, Store Schemas § Task Record), the
 * second {@code derive-verification} over the declared paths plus the target files of each such task
 * ({@link PlanTaskRecord#derivationPaths()}), read through the same {@link VerificationDerivation} port the task
 * derivation and the describe and revise submissions use, and the dependency graph ({@link TaskGraphValidator}). A
 * path the derivation returns unverified is flagged, never dropped: the finding blocks when none of the task's paths
 * derives a command and is non-blocking when the task is verified in part. Because the declared paths are among the
 * paths, a task whose description names documentation alone is judged by the commands its declared paths derive,
 * which are the commands it carries. The verdict is {@value #BLOCKING} when a blocking finding of the findings store
 * is still pending or a mechanical check returned a blocking finding, else {@value #CLEAN}.
 * <p>
 * A build map that refuses the second derivation ({@code build_map_unseeded}, {@code build_map_invalid}) is neither:
 * no model can answer it and it is never routed to a remediation. The result is the outcome
 * {@value #PRECONDITION_UNMET} with the refusal as its {@code reason}, the plan stops in that condition with the
 * setup aspect {@value #SETUP_ASPECT_BUILD_MAP}, and the evaluation returns and files no finding, so nothing pending
 * keeps the gate closed once the map is seeded.
 * <p>
 * A mechanical finding is a value. {@link #evaluate(List, List, VerificationDerivation, Filing, Supplier, FindingFiler)}
 * files each as a finding of source {@code qgate} with its phase through the findings write seam ({@link FindingFiler},
 * which the caller binds to the findings ledger's append in the transaction of the gate) under an id of the store's
 * allocator, and names the filing {@value #FILED}. One evaluation files each of its findings once: the caller files in
 * the round that runs the gate, and a filed finding is resolved by the remediation of that round; {@link #evaluate(List, List, VerificationDerivation)} files nothing and names it
 * {@value #NOT_FILED}.
 *
 * @since 0.1
 */
@UtilityClass
public final class PlanQGateVerdict {

    /** The clean verdict of the Q-Gate. */
    public static final String CLEAN = "clean";

    /** The blocking verdict of the Q-Gate. */
    public static final String BLOCKING = "blocking";

    /** The rule id of the verification-command coverage check. */
    public static final String RULE_VERIFICATION_COVERAGE = "qgate.verification-coverage";

    /** The rule id of the dependency-graph check. */
    public static final String RULE_DEPENDENCY_GRAPH = "qgate.dependency-graph";

    /** The rule id of the criterion check of an implementing or testing task. */
    public static final String RULE_VERIFICATION_CRITERION = "qgate.verification-criterion";

    /** The rule id of a target file the second derivation returns unverified. */
    public static final String RULE_UNVERIFIED_PATHS = "qgate.unverified-paths";

    /** The outcome of a Q-Gate whose second derivation the build map refuses: the condition the plan stops in. */
    public static final String PRECONDITION_UNMET = "precondition_unmet";

    /** The project setup aspect that repairs a refusing build map, named in the facts of the condition. */
    public static final String SETUP_ASPECT_BUILD_MAP = "build_map";

    /** The filing state of an evaluation that files nothing. */
    public static final String NOT_FILED = "not_filed";

    /** The filing state of an evaluation that filed its mechanical findings through the seam. */
    public static final String FILED = "filed";

    /**
     * The findings write seam of the Q-Gate: the caller binds it to the append of the findings ledger in the
     * transaction of the gate. A fault it throws propagates, so the transaction fails rather than losing a finding.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface FindingFiler {

        /**
         * @param finding the finding to file, of source {@code qgate} with its phase
         */
        void file(Finding finding);
    }

    /**
     * What the filing of the mechanical findings reads, as values.
     *
     * @param phase        the phase the gate runs in
     * @param raisedAtHead the HEAD the findings are raised against, 40 lower-case hexadecimal digits
     * @param createdAt    the instant the findings are created
     * @since 0.1
     */
    public record Filing(FindingPhase phase, String raisedAtHead, Instant createdAt) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Filing {
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(raisedAtHead, "raisedAtHead");
            Objects.requireNonNull(createdAt, "createdAt");
        }
    }

    /**
     * A mechanical finding returned as a value.
     *
     * @param ruleId   the rule id of the mechanical check
     * @param taskId   the task it names, or {@code null} for the bundle-wide graph check
     * @param detail   what the check found
     * @param blocking whether the finding blocks the gate
     * @since 0.1
     */
    @Builder
    public record MechanicalFinding(String ruleId, @Nullable String taskId, String detail, boolean blocking) {

        /**
         * @throws NullPointerException if a required value is {@code null}
         */
        public MechanicalFinding {
            Objects.requireNonNull(ruleId, "ruleId");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * The Q-Gate result.
     *
     * @param verdict            {@value #CLEAN}, {@value #BLOCKING} or {@value #PRECONDITION_UNMET}
     * @param mechanicalFindings the findings of the mechanical checks, returned as values; none for
     *                           {@value #PRECONDITION_UNMET}
     * @param filing             {@value #FILED} or {@value #NOT_FILED}
     * @param filed              the findings filed through the seam, one per mechanical finding and in their order
     * @param reason             the refusal of the build map, {@code build_map_unseeded} or {@code build_map_invalid},
     *                           for {@value #PRECONDITION_UNMET}; {@code null} for every other verdict
     * @since 0.1
     */
    @Builder
    public record Result(String verdict, List<MechanicalFinding> mechanicalFindings, String filing,
    List<Finding> filed, @Nullable String reason) {

        /** @return whether the build map refused the second derivation, so the plan stops and nothing is remediated */
        public boolean preconditionUnmet() {
            return PRECONDITION_UNMET.equals(verdict);
        }

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Result {
            Objects.requireNonNull(verdict, "verdict");
            mechanicalFindings = List.copyOf(Objects.requireNonNull(mechanicalFindings, "mechanicalFindings"));
            Objects.requireNonNull(filing, "filing");
            filed = List.copyOf(Objects.requireNonNull(filed, FILED));
        }
    }

    /**
     * Runs the mechanical checks that read the task bundle alone (the verification coverage, the criterion rule and
     * the dependency graph) and decides the verdict from them and the persisted findings; the second
     * {@code derive-verification} is not run and nothing is filed. It serves a caller that holds no build map, such
     * as the guards of a re-planning revision over the tasks it creates.
     *
     * @param tasks    the persisted plan tasks
     * @param findings the persisted findings of the findings store
     * @return the verdict and the mechanical findings
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Result evaluate(List<PlanTaskRecord> tasks, List<Finding> findings) {
        Objects.requireNonNull(tasks, "tasks");
        return verdict(bundleFindings(tasks), tasks, findings);
    }

    /**
     * Runs the mechanical task-bundle checks, the second {@code derive-verification} included, and decides the
     * verdict from the persisted findings and the blocking mechanical findings; nothing is filed.
     *
     * @param tasks        the persisted plan tasks
     * @param findings     the persisted findings of the findings store
     * @param verification the port of the second {@code derive-verification}
     * @return the verdict and the mechanical findings, or {@value #PRECONDITION_UNMET} with the build map's refusal
     *         and no finding
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Result evaluate(List<PlanTaskRecord> tasks, List<Finding> findings,
            VerificationDerivation verification) {
        Objects.requireNonNull(tasks, "tasks");
        Objects.requireNonNull(findings, "findings");
        Objects.requireNonNull(verification, "verification");
        var mechanical = bundleFindings(tasks);
        var refusal = secondDerivation(tasks, verification, mechanical);
        if (refusal.isPresent()) {
            return new Result(PRECONDITION_UNMET, List.of(), NOT_FILED, List.of(), refusal.get());
        }
        return verdict(mechanical, tasks, findings);
    }

    private static List<MechanicalFinding> bundleFindings(List<PlanTaskRecord> tasks) {
        var mechanical = new ArrayList<MechanicalFinding>();
        for (var task : tasks) {
            Objects.requireNonNull(task, "task");
            if (ended(task)) {
                continue;
            }
            if (!hasVerificationCoverage(task)) {
                mechanical.add(new MechanicalFinding(RULE_VERIFICATION_COVERAGE, task.taskId(),
                        "the task carries no verification command", true));
            }
            if (task.lacksRequiredCriterion()) {
                mechanical.add(new MechanicalFinding(RULE_VERIFICATION_CRITERION, task.taskId(),
                        "the %s task carries no criterion".formatted(task.profile().wireName()), true));
            }
        }
        return mechanical;
    }

    /** A removed or infeasible task is never worked, so no per-task check reads it; the graph check still does. */
    private static boolean ended(PlanTaskRecord task) {
        return task.status() == PlanTaskRecord.Status.REMOVED || task.status() == PlanTaskRecord.Status.INFEASIBLE;
    }

    private static Result verdict(List<MechanicalFinding> mechanical, List<PlanTaskRecord> tasks,
            List<Finding> findings) {
        Objects.requireNonNull(findings, "findings");
        var graph = TaskGraphValidator.validate(tasks);
        if (graph instanceof TaskGraphValidator.Refused refused) {
            mechanical.add(new MechanicalFinding(RULE_DEPENDENCY_GRAPH, null, refused.message(), true));
        }
        var blocking = mechanical.stream().anyMatch(MechanicalFinding::blocking) || findings.stream()
                .map(finding -> Objects.requireNonNull(finding, "finding"))
                .anyMatch(finding -> finding.blocking() && finding.resolution() == Resolution.PENDING);
        return new Result(blocking ? BLOCKING : CLEAN, mechanical, NOT_FILED, List.of(), null);
    }

    /**
     * Runs the mechanical checks like {@link #evaluate(List, List, VerificationDerivation)} and files every
     * mechanical finding through the findings write seam, as a finding of source {@code qgate} with the phase of the
     * gate.
     *
     * @param tasks        the persisted plan tasks
     * @param findings     the persisted findings of the findings store
     * @param verification the port of the second {@code derive-verification}
     * @param filing       the phase, the HEAD and the instant of the filing
     * @param findingIds   the allocator of the finding ids, the store's; asked once per mechanical finding
     * @param filer        the findings write seam
     * @return the verdict, the mechanical findings and the findings filed; a {@value #PRECONDITION_UNMET} result as
     *         it is, with nothing filed
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Result evaluate(List<PlanTaskRecord> tasks, List<Finding> findings,
            VerificationDerivation verification, Filing filing, Supplier<String> findingIds, FindingFiler filer) {
        Objects.requireNonNull(filing, "filing");
        Objects.requireNonNull(findingIds, "findingIds");
        Objects.requireNonNull(filer, "filer");
        var evaluated = evaluate(tasks, findings, verification);
        if (evaluated.preconditionUnmet()) {
            return evaluated;
        }
        var filed = new ArrayList<Finding>();
        for (var mechanical : evaluated.mechanicalFindings()) {
            var finding = toFinding(mechanical, filing, findingIds.get());
            filer.file(finding);
            filed.add(finding);
        }
        return new Result(evaluated.verdict(), evaluated.mechanicalFindings(), FILED, filed, null);
    }

    /**
     * Adds the findings of the second derivation.
     *
     * @return the refusal of the build map; empty when the derivation answered for every task
     */
    private static Optional<String> secondDerivation(List<PlanTaskRecord> tasks,
            VerificationDerivation verification, List<MechanicalFinding> found) {
        for (var task : tasks) {
            if (ended(task)) {
                continue;
            }
            var outcome = Objects.requireNonNull(verification.derive(task.derivationPaths()), "derivation");
            if (outcome instanceof VerificationDerivation.Refused(var reason)) {
                return Optional.of(reason);
            }
            var derived = (VerificationDerivation.Derived) outcome;
            if (!derived.unverified().isEmpty()) {
                found.add(new MechanicalFinding(RULE_UNVERIFIED_PATHS, task.taskId(),
                        "the paths %s derive no verification".formatted(derived.unverified()),
                        derived.commands().isEmpty()));
            }
        }
        return Optional.empty();
    }

    private static Finding toFinding(MechanicalFinding mechanical, Filing filing, String findingId) {
        var subject = mechanical.taskId() == null ? "" : mechanical.taskId() + ": ";
        return Finding.builder()
                .formatVersion(Finding.FORMAT_VERSION)
                .findingId(findingId)
                .source(FindingSourceKind.QGATE)
                .phase(filing.phase())
                .severity(mechanical.blocking() ? Severity.MAJOR : Severity.MINOR)
                .blocking(mechanical.blocking())
                .status(FindingStatus.OPEN)
                .ruleId(mechanical.ruleId())
                .resolution(Resolution.PENDING)
                .summary(subject + mechanical.detail())
                .raisedAtHead(filing.raisedAtHead())
                .transmitOutcome(TransmitOutcome.PENDING)
                .resolveState(ResolveState.NOT_APPLICABLE)
                .createdAt(filing.createdAt())
                .build();
    }

    private static boolean hasVerificationCoverage(PlanTaskRecord task) {
        var verification = task.verification();
        return verification != null && !verification.commands().isEmpty();
    }
}
