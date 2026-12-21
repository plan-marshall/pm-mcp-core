/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi.validation;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.SkillLoadingAxis;
import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.spi.VerificationDerivation.Derived;
import de.planmarshall.core.spi.VerificationDerivation.Refused;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineRecord.Deliverable;
import de.planmarshall.core.store.PlanTaskCodec;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Disposition;
import de.planmarshall.core.store.PlanTaskRecord.DispositionBy;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.TaskGraphValidator;

/**
 * The pure task derivation of Phase 4 ({@code plan.derive-tasks}, Phase Workflows § Deterministic Task Derivation,
 * items 1 and 2; State Catalogue § {@code plan.derive-tasks}), beside {@link OutlineValidator} in
 * {@code core.spi.validation}.
 * <p>
 * For each deliverable of the outline it creates one task per declared profile, the {@code implementation} and
 * {@code module_testing} tasks in the order of the plan's bound method variant, then {@code verification}; the
 * deliverable's {@code intent_gloss} is copied verbatim into every task's description, a verification task carries the
 * universal verification skill alone, and the verification commands come from the {@link VerificationDerivation} port
 * with the deliverable's own commands following verbatim. The edges are the predecessor chain inside a deliverable and
 * the head task's dependency on the tail task of every prerequisite deliverable. The derived graph is checked by
 * {@link TaskGraphValidator}; every failure is a value of {@link Result}.
 * <p>
 * {@link OutlineValidator} runs {@link #derive} as its derivation dry-run, writing nothing. At {@code plan.derive-tasks}
 * {@link #deriveAtEntry} writes all tasks in one atomic batch through {@link PlanTaskWriter} and writes nothing when task
 * files exist; {@link #deriveAfterLoopBack} adds only the new tasks to a revised outline, keeps the completed and
 * infeasible tasks, and sets the non-completed tasks of a deliverable the outline dropped to {@code removed} with
 * {@code disposition.by: outline_gate}. The filing of a derivation failure as a blocking finding and the gate's
 * evaluation of the dry-run are not built here.
 *
 * @since 0.1
 */
@UtilityClass
public class TaskDerivation {

    /** The bound method variant of the plan, a value of the Phase 4 planning axes. */
    public enum MethodVariant {
        /** Testing tasks first, then implementing tasks. */
        TEST_FIRST("method.test-first"),
        /** Implementing tasks first, then testing tasks. */
        TESTS_AFTER("method.tests-after");

        private final String wireName;

        MethodVariant(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value in the plan's axis binding */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the value in the plan's axis binding
         * @return the variant of that value; empty if no variant has it
         */
        public static Optional<MethodVariant> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The two-tier skill resolution the derivation asks for a deliverable's domain and profile. The {@code verification}
     * task never asks it: it carries the universal core verification skill alone.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface SkillResolution {

        /**
         * @param domain  the domain of the deliverable
         * @param profile the task's profile
         * @return the resolved skills, in order
         */
        List<String> resolve(String domain, OutlineRecord.Profile profile);
    }

    /** The outcome of the derivation or of one of its write entries, a value. */
    public sealed interface Result permits Applied, Unchanged, Failed, PreconditionUnmet {
    }

    /**
     * The derivation passed and produced the tasks.
     *
     * @param tasks the derived tasks in id order
     * @since 0.1
     */
    record Applied(List<PlanTaskRecord> tasks) implements Result {

        /**
         * @throws NullPointerException if the list or a task is {@code null}
         */
        Applied {
            tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
        }
    }

    /**
     * The plan already holds task files, so nothing was written.
     *
     * @param tasks the existing tasks
     * @since 0.1
     */
    record Unchanged(List<PlanTaskRecord> tasks) implements Result {

        /**
         * @throws NullPointerException if the list or a task is {@code null}
         */
        Unchanged {
            tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
        }
    }

    /**
     * The outline cannot be derived, or its derived task graph is refused.
     *
     * @param reason the failure reason, naming the task graph detail or the missing verification command
     * @since 0.1
     */
    record Failed(String reason) implements Result {

        /**
         * @throws NullPointerException if the reason is {@code null}
         */
        Failed {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * The build map is not seeded or invalid, so no task can be derived. It is the condition
     * {@code precondition_unmet} naming the project setup aspect {@code build_map}.
     *
     * @param aspect {@value #BUILD_MAP_ASPECT}
     * @param reason the build map refusal
     * @since 0.1
     */
    record PreconditionUnmet(String aspect, String reason) implements Result {

        /** The project setup aspect that repairs the condition. */
        public static final String BUILD_MAP_ASPECT = "build_map";

        /**
         * @throws IllegalArgumentException if the aspect is not {@value #BUILD_MAP_ASPECT}
         * @throws NullPointerException     if a value is {@code null}
         */
        public PreconditionUnmet {
            Objects.requireNonNull(aspect, "aspect");
            Objects.requireNonNull(reason, "reason");
            if (!BUILD_MAP_ASPECT.equals(aspect)) {
                throw new IllegalArgumentException("Not the build map aspect: " + aspect);
            }
        }
    }

    /**
     * The pure derivation, also the outline gate's dry-run: it reads no store and writes nothing.
     *
     * @param outline      the submitted outline record
     * @param variant      the plan's bound method variant
     * @param skills       the skill resolution for an implementing or testing task
     * @param verification the verification-command derivation port
     * @return the derived tasks or the refusal
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Result derive(OutlineRecord outline, MethodVariant variant, SkillResolution skills,
            VerificationDerivation verification) {
        Objects.requireNonNull(outline, "outline");
        Objects.requireNonNull(variant, "variant");
        Objects.requireNonNull(skills, "skills");
        Objects.requireNonNull(verification, "verification");
        var context = new DerivationContext(variant, skills, verification);
        var planning = new Planning(1);
        for (var deliverable : outline.deliverables()) {
            var failure = planDeliverable(deliverable, context, planning);
            if (failure.isPresent()) {
                return failure.get();
            }
        }
        return linkAndValidate(planning.byDeliverable);
    }

    private static Optional<Result> planDeliverable(Deliverable deliverable, DerivationContext context,
            Planning planning) {
        var profiles = orderedProfiles(deliverable.profiles(), context.variant());
        var paths = declaredPaths(deliverable);
        var deliverablePlanned = new ArrayList<Planned>();
        for (var profile : profiles) {
            var plan = planTask(deliverable, profile, paths, context, planning.nextId());
            if (plan instanceof TaskFailed(var result)) {
                return Optional.of(result);
            }
            if (plan instanceof TaskPlanned(var task)) {
                deliverablePlanned.add(task);
            }
        }
        planning.byDeliverable.put(deliverable.number(), deliverablePlanned);
        return Optional.empty();
    }

    private static TaskPlan planTask(Deliverable deliverable, OutlineRecord.Profile profile, List<String> paths,
            DerivationContext context, String taskId) {
        var derived = context.verification().derive(paths);
        if (derived instanceof Refused(String refusalReason)) {
            return new TaskFailed(new PreconditionUnmet(PreconditionUnmet.BUILD_MAP_ASPECT, refusalReason));
        }
        var commands = ((Derived) derived).commands();
        if (commands.isEmpty() && !deliverable.verification().isEmpty()) {
            return new TaskFailed(new Failed(
                    "%s: %s declares a verification command but derive-verification returned none"
                            .formatted("verification_commands_missing", deliverable.number())));
        }
        var allCommands = new ArrayList<>(commands);
        deliverable.verification().forEach(command -> allCommands.add(command.command()));
        var criteria = deliverable.verification().stream()
                .map(OutlineRecord.Verification::criterion).toList();
        var skillsForTask = profile == OutlineRecord.Profile.VERIFICATION
                ? List.of(SkillLoadingAxis.VERIFICATION_SKILL_URI)
                : distinct(Objects.requireNonNull(context.skills().resolve(deliverable.domain(), profile),
                "resolved skills"));
        return new TaskPlanned(new Planned(taskId, deliverable, profile, List.copyOf(allCommands), criteria,
                skillsForTask, paths));
    }

    private static Result linkAndValidate(Map<Integer, List<Planned>> byDeliverable) {
        var tails = new LinkedHashMap<Integer, String>();
        for (var entry : byDeliverable.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                tails.put(entry.getKey(), entry.getValue().getLast().id());
            }
        }
        var tasks = new ArrayList<PlanTaskRecord>();
        for (var entry : byDeliverable.entrySet()) {
            var failure = appendLinkedTasks(entry.getValue(), tails, tasks);
            if (failure.isPresent()) {
                return failure.get();
            }
        }
        var graph = TaskGraphValidator.validate(tasks);
        if (graph instanceof TaskGraphValidator.Refused(_, _, String message)) {
            return new Failed(message);
        }
        return new Applied(tasks);
    }

    private static Optional<Result> appendLinkedTasks(List<Planned> plannedTasks, Map<Integer, String> tails,
            List<PlanTaskRecord> tasks) {
        for (var index = 0; index < plannedTasks.size(); index++) {
            var plannedTask = plannedTasks.get(index);
            var dependsOn = new ArrayList<String>();
            if (index > 0) {
                dependsOn.add(plannedTasks.get(index - 1).id());
            } else {
                for (var prerequisite : plannedTask.deliverable().depends()) {
                    var tail = tails.get(prerequisite);
                    if (tail == null) {
                        return Optional.of(new Failed(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED
                                + ": deliverable %d depends on %d, which has no derived task"
                                .formatted(plannedTask.deliverable().number(), prerequisite)));
                    }
                    dependsOn.add(tail);
                }
            }
            tasks.add(toRecord(plannedTask, dependsOn));
        }
        return Optional.empty();
    }

    /**
     * The entry of {@code plan.derive-tasks}: with no task files the derivation writes all tasks in one atomic batch
     * through {@link PlanTaskWriter}; with task files present it writes nothing (task creation is non-idempotent).
     *
     * @param transaction  the open transaction of the plan scope
     * @param existing     the task files the plan holds
     * @param outline      the accepted outline record
     * @param variant      the plan's bound method variant
     * @param skills       the skill resolution
     * @param verification the verification-command derivation port
     * @return the result, the unchanged existing tasks or the refusal
     */
    public static Result deriveAtEntry(ScopeTransaction transaction, List<PlanTaskRecord> existing,
            OutlineRecord outline, MethodVariant variant, SkillResolution skills,
            VerificationDerivation verification) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(existing, "existing");
        if (!existing.isEmpty()) {
            return new Unchanged(existing);
        }
        var derived = derive(outline, variant, skills, verification);
        if (!(derived instanceof Applied applied)) {
            return derived;
        }
        var written = PlanTaskWriter.writeBatch(transaction, List.of(), applied.tasks());
        if (written instanceof TaskGraphValidator.Refused refused) {
            return new Failed(refused.message());
        }
        return applied;
    }

    /**
     * The additive derivation after a {@code loop_back_outline}: the revised outline keeps the existing tasks, adds
     * only the tasks of profiles not yet present, rebuilds each retained deliverable's nonterminal chain in the bound
     * method order, adds the revised prerequisite tails to the first nonterminal task (including a new task after
     * completed history), retires superseded prerequisite edges of the previous head, and sets the non-completed tasks
     * of a deliverable the outline dropped to {@code removed} with {@code disposition.by: outline_gate}; a completed or
     * infeasible task keeps its status and evidence. Everything is staged in the caller's transaction; a refused graph
     * stages nothing.
     *
     * @param transaction  the open transaction of the plan scope
     * @param existing     the plan's existing tasks
     * @param revised      the revised outline record
     * @param variant      the plan's bound method variant
     * @param skills       the skill resolution
     * @param verification the verification-command derivation port
     * @param now          the instant the removal disposition is recorded at
     * @return the resulting tasks or the refusal
     */
    public static Result deriveAfterLoopBack(ScopeTransaction transaction, List<PlanTaskRecord> existing,
            OutlineRecord revised, MethodVariant variant, SkillResolution skills,
            VerificationDerivation verification, Instant now) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(existing, "existing");
        Objects.requireNonNull(revised, "revised");
        Objects.requireNonNull(verification, "verification");
        Objects.requireNonNull(now, "now");
        if (existing.isEmpty()) {
            return deriveAtEntry(transaction, existing, revised, variant, skills, verification);
        }
        var context = new DerivationContext(variant, skills, verification);
        var planning = new Planning(nextTaskNumber(existing));
        var state = classifyExisting(existing, revised, now);
        var oldTailIds = existingTailIds(existing, variant);
        var createdByDeliverable = new LinkedHashMap<Integer, List<Planned>>();
        for (var deliverable : revised.deliverables()) {
            var failure = planMissingProfiles(deliverable, context, state.byDeliverable(),
                    createdByDeliverable, planning);
            if (failure.isPresent()) {
                return failure.get();
            }
        }
        var loop = new LoopContext(variant, oldTailIds);
        var sequences = new LinkedHashMap<Integer, List<ChainItem>>();
        for (var deliverable : revised.deliverables()) {
            var sequence = revisedSequence(deliverable,
                    state.byDeliverable().getOrDefault("D" + deliverable.number(), List.of()),
                    createdByDeliverable.getOrDefault(deliverable.number(), List.of()), variant);
            sequences.put(deliverable.number(), sequence);
            if (!sequence.isEmpty()) {
                loop.putTail(deliverable.number(), sequence.getLast().id());
            }
        }
        for (var deliverable : revised.deliverables()) {
            var existingTasks = state.byDeliverable().getOrDefault("D" + deliverable.number(), List.of());
            var failure = new DeliverableUpdate(deliverable, existingTasks, loop)
                    .apply(sequences.get(deliverable.number()));
            if (failure.isPresent()) {
                return failure.get();
            }
        }
        var finalTasks = mergeTasks(state.kept(), loop.amendedById, loop.created);
        var graph = TaskGraphValidator.validate(finalTasks);
        if (graph instanceof TaskGraphValidator.Refused(_, _, var message)) {
            return new Failed(message);
        }
        var stagingFailure = stageLoopBack(transaction, state.removedTasks(), loop.amendedById, finalTasks,
                loop.created);
        if (stagingFailure.isPresent()) {
            return stagingFailure.get();
        }
        return new Applied(finalTasks);
    }

    private static int nextTaskNumber(List<PlanTaskRecord> existing) {
        var nextNumber = 1;
        for (var task : existing) {
            var number = Integer.parseInt(task.taskId().substring("TASK-".length()));
            nextNumber = Math.max(nextNumber, number + 1);
        }
        return nextNumber;
    }

    private static ExistingState classifyExisting(List<PlanTaskRecord> existing, OutlineRecord revised, Instant now) {
        var outlineNumbers = new LinkedHashSet<Integer>();
        for (var deliverable : revised.deliverables()) {
            outlineNumbers.add(deliverable.number());
        }
        var kept = new ArrayList<PlanTaskRecord>();
        var removed = new ArrayList<PlanTaskRecord>();
        var byDeliverable = new LinkedHashMap<String, List<PlanTaskRecord>>();
        for (var task : existing) {
            if (outlineNumbers.contains(parseDeliverable(task.deliverableId()))) {
                kept.add(task);
                if (task.status() != PlanTaskRecord.Status.REMOVED) {
                    byDeliverable.computeIfAbsent(task.deliverableId(), _ -> new ArrayList<>()).add(task);
                }
            } else {
                keepDroppedTask(task, now, kept, removed);
            }
        }
        return new ExistingState(kept, removed, byDeliverable);
    }

    private static void keepDroppedTask(PlanTaskRecord task, Instant now, List<PlanTaskRecord> kept,
            List<PlanTaskRecord> removed) {
        if (task.status().terminal()) {
            kept.add(task);
        } else {
            var removedTask = removedByOutlineGate(task, now);
            kept.add(removedTask);
            removed.add(removedTask);
        }
    }

    private static Optional<Result> planMissingProfiles(Deliverable deliverable, DerivationContext context,
            Map<String, List<PlanTaskRecord>> existingByDeliverable,
            Map<Integer, List<Planned>> createdByDeliverable, Planning planning) {
        var present = presentProfiles(
                existingByDeliverable.getOrDefault("D" + deliverable.number(), List.of()));
        var missing = orderedProfiles(deliverable.profiles(), context.variant()).stream()
                .filter(profile -> !present.contains(profile)).toList();
        var paths = declaredPaths(deliverable);
        var deliverablePlanned = new ArrayList<Planned>();
        for (var profile : missing) {
            var plan = planTask(deliverable, profile, paths, context, planning.nextId());
            if (plan instanceof TaskFailed(var result)) {
                return Optional.of(result);
            }
            if (plan instanceof TaskPlanned(var task)) {
                deliverablePlanned.add(task);
            }
        }
        if (!deliverablePlanned.isEmpty()) {
            createdByDeliverable.put(deliverable.number(), deliverablePlanned);
        }
        return Optional.empty();
    }

    private static LinkedHashSet<OutlineRecord.Profile> presentProfiles(List<PlanTaskRecord> tasks) {
        var present = new LinkedHashSet<OutlineRecord.Profile>();
        for (var task : tasks) {
            profileOf(task.profile()).ifPresent(present::add);
        }
        return present;
    }

    private static LinkedHashSet<String> existingTailIds(List<PlanTaskRecord> existing, MethodVariant variant) {
        var byDeliverable = new LinkedHashMap<Integer, List<PlanTaskRecord>>();
        for (var task : existing) {
            if (task.status() != PlanTaskRecord.Status.REMOVED) {
                byDeliverable.computeIfAbsent(parseDeliverable(task.deliverableId()), _ -> new ArrayList<>())
                        .add(task);
            }
        }
        var tails = new LinkedHashSet<String>();
        for (var tasks : byDeliverable.values()) {
            var sequence = oldSequence(tasks, variant);
            if (!sequence.isEmpty()) {
                tails.add(sequence.getLast().taskId());
            }
        }
        return tails;
    }

    private static List<PlanTaskRecord> oldSequence(List<PlanTaskRecord> tasks, MethodVariant variant) {
        var byProfile = new LinkedHashMap<OutlineRecord.Profile, PlanTaskRecord>();
        var profiles = new ArrayList<OutlineRecord.Profile>();
        var others = new ArrayList<PlanTaskRecord>();
        for (var task : tasks) {
            var profile = profileOf(task.profile());
            if (profile.isPresent()) {
                if (byProfile.putIfAbsent(profile.get(), task) == null) {
                    profiles.add(profile.get());
                } else {
                    others.add(task);
                }
            } else {
                others.add(task);
            }
        }
        var sequence = new ArrayList<PlanTaskRecord>();
        for (var profile : orderedProfiles(profiles, variant)) {
            sequence.add(byProfile.get(profile));
        }
        sequence.addAll(others);
        return sequence;
    }

    private static List<ChainItem> revisedSequence(Deliverable deliverable, List<PlanTaskRecord> existingTasks,
            List<Planned> plannedTasks, MethodVariant variant) {
        var existingByProfile = new LinkedHashMap<OutlineRecord.Profile, PlanTaskRecord>();
        for (var task : existingTasks) {
            profileOf(task.profile()).ifPresent(profile -> existingByProfile.putIfAbsent(profile, task));
        }
        var plannedByProfile = new LinkedHashMap<OutlineRecord.Profile, Planned>();
        for (var planned : plannedTasks) {
            plannedByProfile.put(planned.profile(), planned);
        }
        var sequence = new ArrayList<ChainItem>();
        var included = new LinkedHashSet<String>();
        for (var profile : orderedProfiles(deliverable.profiles(), variant)) {
            var existing = existingByProfile.get(profile);
            if (existing != null) {
                sequence.add(new ExistingItem(existing));
                included.add(existing.taskId());
            } else {
                var planned = plannedByProfile.get(profile);
                if (planned != null) {
                    sequence.add(new PlannedItem(planned));
                    included.add(planned.id());
                }
            }
        }
        for (var task : existingTasks) {
            if (included.add(task.taskId())) {
                sequence.add(new ExistingItem(task));
            }
        }
        for (var planned : plannedTasks) {
            if (included.add(planned.id())) {
                sequence.add(new PlannedItem(planned));
            }
        }
        return sequence;
    }

    private static List<PlanTaskRecord> mergeTasks(List<PlanTaskRecord> kept,
            Map<String, PlanTaskRecord> amendedById, List<PlanTaskRecord> created) {
        var finalTasks = new ArrayList<PlanTaskRecord>();
        for (var task : kept) {
            finalTasks.add(amendedById.getOrDefault(task.taskId(), task));
        }
        finalTasks.addAll(created);
        return finalTasks;
    }

    private static Optional<Result> stageLoopBack(ScopeTransaction transaction, List<PlanTaskRecord> removedTasks,
            Map<String, PlanTaskRecord> amendedById, List<PlanTaskRecord> finalTasks,
            List<PlanTaskRecord> created) {
        for (var removed : removedTasks) {
            transaction.replace(PlanTaskWriter.storePath(removed.taskId()), PlanTaskCodec.write(removed));
        }
        for (var amended : amendedById.values()) {
            transaction.replace(PlanTaskWriter.storePath(amended.taskId()), PlanTaskCodec.write(amended));
        }
        if (created.isEmpty()) {
            return Optional.empty();
        }
        var withoutCreated = finalTasks.stream().filter(task -> !created.contains(task)).toList();
        var written = PlanTaskWriter.writeBatch(transaction, withoutCreated, created);
        if (written instanceof TaskGraphValidator.Refused(_, _, var message)) {
            return Optional.of(new Failed(message));
        }
        return Optional.empty();
    }

    private record ExistingState(List<PlanTaskRecord> kept, List<PlanTaskRecord> removedTasks,
    Map<String, List<PlanTaskRecord>> byDeliverable) {
    }

    private record DerivationContext(MethodVariant variant, SkillResolution skills,
    VerificationDerivation verification) {
    }

    private sealed interface TaskPlan permits TaskPlanned, TaskFailed {
    }

    private record TaskPlanned(Planned task) implements TaskPlan {
    }

    private record TaskFailed(Result result) implements TaskPlan {
    }

    private static final class Planning {

        private int nextNumber;
        private final Map<Integer, List<Planned>> byDeliverable = new LinkedHashMap<>();

        private Planning(int nextNumber) {
            this.nextNumber = nextNumber;
        }

        private String nextId() {
            return "TASK-%03d".formatted(nextNumber++);
        }
    }

    private static int parseDeliverable(String deliverableId) {
        return Integer.parseInt(deliverableId.substring(1));
    }

    private static Optional<OutlineRecord.Profile> profileOf(PlanTaskRecord.Profile profile) {
        return switch (profile) {
            case IMPLEMENTATION -> Optional.of(OutlineRecord.Profile.IMPLEMENTATION);
            case MODULE_TESTING -> Optional.of(OutlineRecord.Profile.MODULE_TESTING);
            case INTEGRATION_TESTING -> Optional.of(OutlineRecord.Profile.INTEGRATION_TESTING);
            case DOCUMENTATION -> Optional.empty();
            case VERIFICATION -> Optional.of(OutlineRecord.Profile.VERIFICATION);
        };
    }

    private static PlanTaskRecord removedByOutlineGate(PlanTaskRecord task, Instant now) {
        return new PlanTaskRecord(task.taskId(), task.deliverableId(), task.title(), task.profile(),
                PlanTaskRecord.Status.REMOVED, task.dependsOn(),
                Disposition.builder().by(DispositionBy.OUTLINE_GATE)
                        .reason("the deliverable %s is no longer in the outline".formatted(task.deliverableId()))
                        .recordedAt(now).build(),
                task.costSize(), task.predictedCostTokens(), task.predictedCostBasis(), task.envelopeId(),
                task.skills(), task.targetFiles(), task.verification(), task.steps());
    }

    private static List<String> declaredPaths(Deliverable deliverable) {
        var paths = new ArrayList<String>();
        for (var affected : deliverable.affectedFiles()) {
            paths.add(affected.path());
        }
        return distinct(paths);
    }

    private static List<String> distinct(List<String> values) {
        return List.copyOf(new LinkedHashSet<>(values));
    }

    private static List<OutlineRecord.Profile> orderedProfiles(List<OutlineRecord.Profile> profiles,
            MethodVariant variant) {
        var ordered = new ArrayList<OutlineRecord.Profile>();
        var testing = profiles.contains(OutlineRecord.Profile.IMPLEMENTATION)
                && profiles.contains(OutlineRecord.Profile.MODULE_TESTING);
        if (testing) {
            if (variant == MethodVariant.TEST_FIRST) {
                ordered.add(OutlineRecord.Profile.MODULE_TESTING);
                ordered.add(OutlineRecord.Profile.IMPLEMENTATION);
            } else {
                ordered.add(OutlineRecord.Profile.IMPLEMENTATION);
                ordered.add(OutlineRecord.Profile.MODULE_TESTING);
            }
        }
        for (var profile : profiles) {
            var handled = profile == OutlineRecord.Profile.VERIFICATION
                    || (testing && (profile == OutlineRecord.Profile.IMPLEMENTATION
                    || profile == OutlineRecord.Profile.MODULE_TESTING));
            if (!handled) {
                ordered.add(profile);
            }
        }
        if (profiles.contains(OutlineRecord.Profile.VERIFICATION)) {
            ordered.add(OutlineRecord.Profile.VERIFICATION);
        }
        return List.copyOf(ordered);
    }

    private static PlanTaskRecord toRecord(Planned planned, List<String> dependsOn) {
        var profile = switch (planned.profile()) {
            case IMPLEMENTATION -> PlanTaskRecord.Profile.IMPLEMENTATION;
            case MODULE_TESTING -> PlanTaskRecord.Profile.MODULE_TESTING;
            case INTEGRATION_TESTING -> PlanTaskRecord.Profile.INTEGRATION_TESTING;
            case VERIFICATION -> PlanTaskRecord.Profile.VERIFICATION;
        };
        return PlanTaskRecord.builder()
                .taskId(planned.id())
                .deliverableId("D" + planned.deliverable().number())
                .title(planned.deliverable().intentGloss())
                .profile(profile)
                .status(PlanTaskRecord.Status.PENDING)
                .dependsOn(dependsOn)
                .skills(planned.skills())
                .targetFiles(planned.paths())
                .verification(PlanTaskRecord.Verification.builder()
                        .commands(planned.commands())
                        .criteria(planned.criteria())
                        .manual(planned.deliverable().executionMode()
                                == OutlineRecord.ExecutionMode.MANUAL)
                        .build())
                .steps(List.of(PlanTaskRecord.Step.builder()
                        .stepNumber(1)
                        .description(planned.deliverable().intentGloss())
                        .status(PlanTaskRecord.StepStatus.PENDING)
                        .build()))
                .build();
    }

    private sealed interface ChainItem permits ExistingItem, PlannedItem {

        String id();

        boolean terminal();
    }

    private record ExistingItem(PlanTaskRecord task) implements ChainItem {

        @Override
        public String id() {
            return task.taskId();
        }

        @Override
        public boolean terminal() {
            return task.status().terminal();
        }
    }

    private record PlannedItem(Planned planned) implements ChainItem {

        @Override
        public String id() {
            return planned.id();
        }

        @Override
        public boolean terminal() {
            return false;
        }
    }

    private static final class LoopContext {

        private final MethodVariant variant;
        private final LinkedHashSet<String> oldTailIds;
        private final Map<Integer, String> tails = new LinkedHashMap<>();
        private final Map<String, PlanTaskRecord> amendedById = new LinkedHashMap<>();
        private final List<PlanTaskRecord> created = new ArrayList<>();

        private LoopContext(MethodVariant variant, LinkedHashSet<String> oldTailIds) {
            this.variant = variant;
            this.oldTailIds = oldTailIds;
        }

        private void putTail(int deliverableNumber, String taskId) {
            tails.put(deliverableNumber, taskId);
        }

        private Optional<String> tail(int deliverableNumber) {
            return Optional.ofNullable(tails.get(deliverableNumber));
        }

        private void amend(PlanTaskRecord task, List<String> dependsOn) {
            amendedById.put(task.taskId(), withDependsOn(task, dependsOn));
        }

        private static PlanTaskRecord withDependsOn(PlanTaskRecord task, List<String> dependsOn) {
            return PlanTaskRecord.builder()
                    .taskId(task.taskId())
                    .deliverableId(task.deliverableId())
                    .title(task.title())
                    .profile(task.profile())
                    .status(task.status())
                    .dependsOn(List.copyOf(dependsOn))
                    .disposition(task.disposition())
                    .costSize(task.costSize())
                    .predictedCostTokens(task.predictedCostTokens())
                    .predictedCostBasis(task.predictedCostBasis())
                    .envelopeId(task.envelopeId())
                    .skills(task.skills())
                    .targetFiles(task.targetFiles())
                    .verification(task.verification())
                    .steps(task.steps())
                    .build();
        }

        private void add(PlanTaskRecord task) {
            created.add(task);
        }
    }

    private static final class DeliverableUpdate {

        private final Deliverable deliverable;
        private final LoopContext loop;
        @Nullable
        private final String oldHeadId;
        private final Map<String, String> oldNonterminalPredecessors;
        @Nullable
        private ChainItem previousFull;
        @Nullable
        private ChainItem previousNonterminal;
        private int firstNonterminal = -1;

        private DeliverableUpdate(Deliverable deliverable, List<PlanTaskRecord> existingTasks, LoopContext loop) {
            this.deliverable = deliverable;
            this.loop = loop;
            var oldSequence = oldSequence(existingTasks, loop.variant);
            this.oldHeadId = oldSequence.isEmpty() ? null : oldSequence.getFirst().taskId();
            this.oldNonterminalPredecessors = oldNonterminalPredecessors(oldSequence);
        }

        private static Map<String, String> oldNonterminalPredecessors(List<PlanTaskRecord> oldSequence) {
            var predecessors = new LinkedHashMap<String, String>();
            @Nullable PlanTaskRecord previous = null;
            for (var task : oldSequence) {
                if (!task.status().terminal()) {
                    if (previous != null) {
                        predecessors.put(task.taskId(), previous.taskId());
                    }
                    previous = task;
                }
            }
            return predecessors;
        }

        private static Optional<Result> appendPrerequisiteTails(List<String> dependsOn, Deliverable deliverable,
                int deliverableNumber, LoopContext loop) {
            for (var prerequisite : deliverable.depends()) {
                var tail = loop.tail(prerequisite);
                if (tail.isEmpty()) {
                    return Optional.of(new Failed(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED
                            + ": deliverable %d depends on %d, which has no task"
                            .formatted(deliverableNumber, prerequisite)));
                }
                var newTail = tail.get();
                if (!dependsOn.contains(newTail)) {
                    dependsOn.add(newTail);
                }
            }
            return Optional.empty();
        }

        private Optional<Result> apply(List<ChainItem> sequence) {
            for (var index = 0; index < sequence.size(); index++) {
                if (!sequence.get(index).terminal()) {
                    firstNonterminal = index;
                    break;
                }
            }
            for (var index = 0; index < sequence.size(); index++) {
                var item = sequence.get(index);
                var failure = process(item, index == firstNonterminal);
                if (failure.isPresent()) {
                    return failure;
                }
                previousFull = item;
                if (!item.terminal()) {
                    previousNonterminal = item;
                }
            }
            return Optional.empty();
        }

        private Optional<Result> process(ChainItem item, boolean firstNonterminalTask) {
            return switch (item) {
                case ExistingItem(var task) -> task.status().terminal()
                        ? Optional.empty()
                        : amend(task, firstNonterminalTask);
                case PlannedItem(var planned) -> create(planned, firstNonterminalTask);
            };
        }

        private Optional<Result> amend(PlanTaskRecord task, boolean firstNonterminalTask) {
            var dependsOn = new ArrayList<>(task.dependsOn());
            var oldPredecessor = oldNonterminalPredecessors.get(task.taskId());
            var newPredecessor = previousNonterminal == null ? null : previousNonterminal.id();
            if (oldPredecessor != null && !oldPredecessor.equals(newPredecessor)) {
                dependsOn.remove(oldPredecessor);
            }
            if (task.taskId().equals(oldHeadId)) {
                dependsOn.removeAll(loop.oldTailIds);
            }
            if (newPredecessor != null && !dependsOn.contains(newPredecessor)) {
                dependsOn.add(newPredecessor);
            }
            if (firstNonterminalTask) {
                var failure = appendPrerequisiteTails(dependsOn, deliverable, deliverable.number(), loop);
                if (failure.isPresent()) {
                    return failure;
                }
            }
            if (!dependsOn.equals(task.dependsOn())) {
                loop.amend(task, dependsOn);
            }
            return Optional.empty();
        }

        private Optional<Result> create(Planned planned, boolean firstNonterminalTask) {
            var dependsOn = new ArrayList<String>();
            if (previousFull != null && previousFull.terminal()) {
                dependsOn.add(previousFull.id());
            }
            if (previousNonterminal != null && !dependsOn.contains(previousNonterminal.id())) {
                dependsOn.add(previousNonterminal.id());
            }
            if (firstNonterminalTask) {
                var failure = appendPrerequisiteTails(dependsOn, deliverable, deliverable.number(), loop);
                if (failure.isPresent()) {
                    return failure;
                }
            }
            loop.add(toRecord(planned, dependsOn));
            return Optional.empty();
        }
    }

    @Builder
    private record Planned(String id, Deliverable deliverable, OutlineRecord.Profile profile,
    List<String> commands, List<String> criteria, List<String> skills, List<String> paths) {
    }
}
