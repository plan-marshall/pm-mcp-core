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
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.SkillLoadingAxis;
import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.spi.VerificationDerivation.Derived;
import de.planmarshall.core.spi.VerificationDerivation.Refused;
import de.planmarshall.core.store.InfeasibleAnswers;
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
 * No declared path is dropped unverified and no implementing or testing task is derived without a criterion (Store
 * Schemas § Task Record: a task of profile {@code implementation}, {@code module_testing} or
 * {@code integration_testing} requires at least one command and at least one criterion). A deliverable none of whose
 * paths derives a command fails with {@value #VERIFICATION_PATHS_UNVERIFIED}, naming the paths, instead of deriving an
 * empty command list; a deliverable verified in part derives its tasks and is flagged in
 * {@link Applied#unverified()} with the paths the port returned unverified; an implementing or testing task whose
 * deliverable declares no criterion fails with {@value #VERIFICATION_CRITERION_MISSING}, unless it is the successor of
 * a task that has one, which it carries.
 * <p>
 * {@link OutlineValidator} runs {@link #derive} as its derivation dry-run, writing nothing. At {@code plan.derive-tasks}
 * {@link #deriveAtEntry} writes all tasks in one atomic batch through {@link PlanTaskWriter} and writes nothing when task
 * files exist; {@link #deriveAfterLoopBack} adds only the new tasks to a revised outline, keeps the completed and
 * infeasible tasks, writes each infeasible task the re-entry answers a successor of its own, and sets the non-completed
 * tasks of a deliverable the outline dropped to {@code removed} with {@code disposition.by: outline_gate}. The filing
 * of a derivation failure as a blocking finding and the gate's evaluation of the dry-run are not built here.
 *
 * @since 0.1
 */
@UtilityClass
public class TaskDerivation {

    /** The reason of a deliverable none of whose declared paths derives a verification command. */
    public static final String VERIFICATION_PATHS_UNVERIFIED = "verification_paths_unverified";

    /** The reason of an implementing or testing task whose deliverable declares no criterion. */
    public static final String VERIFICATION_CRITERION_MISSING =
            PlanTaskRecord.VERIFICATION_CRITERION_MISSING;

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
     * The declared paths of one deliverable that derive no verification while others of its paths do.
     *
     * @param deliverable the number of the deliverable
     * @param paths       the unverified paths, as the port returned them
     * @since 0.1
     */
    public record UnverifiedPaths(int deliverable, List<String> paths) {

        /**
         * @throws NullPointerException     if the list or a path is {@code null}
         * @throws IllegalArgumentException if the list is empty
         */
        public UnverifiedPaths {
            paths = List.copyOf(Objects.requireNonNull(paths, "paths"));
            if (paths.isEmpty()) {
                throw new IllegalArgumentException("An unverified-paths flag names at least one path");
            }
        }
    }

    /**
     * The derivation passed and produced the tasks.
     *
     * @param tasks      the derived tasks in id order
     * @param unverified the flag of every deliverable this derivation planned a task for whose paths are verified in
     *                   part only, in deliverable order; empty when every declared path derives a command
     * @since 0.1
     */
    public record Applied(List<PlanTaskRecord> tasks, List<UnverifiedPaths> unverified) implements Result {

        /**
         * @throws NullPointerException if a list or an element is {@code null}
         */
        public Applied {
            tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
            unverified = List.copyOf(Objects.requireNonNull(unverified, "unverified"));
        }

        /**
         * The derivation of an outline whose declared paths are all verified.
         *
         * @param tasks the derived tasks in id order
         * @throws NullPointerException if the list or a task is {@code null}
         */
        public Applied(List<PlanTaskRecord> tasks) {
            this(tasks, List.of());
        }
    }

    /**
     * The plan already holds task files, so nothing was written.
     *
     * @param tasks the existing tasks
     * @since 0.1
     */
    public record Unchanged(List<PlanTaskRecord> tasks) implements Result {

        /**
         * @throws NullPointerException if the list or a task is {@code null}
         */
        public Unchanged {
            tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
        }
    }

    /**
     * The outline cannot be derived, or its derived task graph is refused.
     *
     * @param reason the failure reason, naming the task graph detail, the missing verification command, the
     *               unverified paths or the missing criterion
     * @since 0.1
     */
    public record Failed(String reason) implements Result {

        /**
         * @throws NullPointerException if the reason is {@code null}
         */
        public Failed {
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
    public record PreconditionUnmet(String aspect, String reason) implements Result {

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
        return linkAndValidate(planning);
    }

    private static PlanTaskRecord.Profile taskProfile(OutlineRecord.Profile profile) {
        return switch (profile) {
            case IMPLEMENTATION -> PlanTaskRecord.Profile.IMPLEMENTATION;
            case MODULE_TESTING -> PlanTaskRecord.Profile.MODULE_TESTING;
            case INTEGRATION_TESTING -> PlanTaskRecord.Profile.INTEGRATION_TESTING;
            case VERIFICATION -> PlanTaskRecord.Profile.VERIFICATION;
        };
    }

    private static Optional<Result> planDeliverable(Deliverable deliverable, DerivationContext context,
            Planning planning) {
        var profiles = orderedProfiles(deliverable.profiles(), context.variant());
        var paths = declaredPaths(deliverable);
        var deliverablePlanned = new ArrayList<Planned>();
        for (var profile : profiles) {
            var plan = planTask(deliverable, new Wanted(taskProfile(profile), null), paths, context,
                    planning.nextId());
            if (plan instanceof TaskFailed(var result)) {
                return Optional.of(result);
            }
            if (plan instanceof TaskPlanned(var task, var unverified)) {
                deliverablePlanned.add(task);
                planning.flag(deliverable.number(), unverified);
            }
        }
        planning.byDeliverable.put(deliverable.number(), deliverablePlanned);
        return Optional.empty();
    }

    /**
     * Plans one task. A documentation task, which only the successor of an infeasible one is, needs neither a
     * verification command nor a criterion.
     */
    private static TaskPlan planTask(Deliverable deliverable, Wanted wanted, List<String> paths,
            DerivationContext context, String taskId) {
        var profile = wanted.profile();
        var documentation = profile == PlanTaskRecord.Profile.DOCUMENTATION;
        var derived = context.verification().derive(paths);
        if (derived instanceof Refused(String refusalReason)) {
            return new TaskFailed(new PreconditionUnmet(PreconditionUnmet.BUILD_MAP_ASPECT, refusalReason));
        }
        var commands = ((Derived) derived).commands();
        var unverified = ((Derived) derived).unverified();
        if (!documentation && commands.isEmpty() && !unverified.isEmpty()) {
            return new TaskFailed(new Failed(
                    "%s: no declared path of deliverable %d derives a verification command, unverified %s"
                            .formatted(VERIFICATION_PATHS_UNVERIFIED, deliverable.number(), unverified)));
        }
        if (!documentation && commands.isEmpty() && !deliverable.verification().isEmpty()) {
            return new TaskFailed(new Failed(
                    "%s: %s declares a verification command but derive-verification returned none"
                            .formatted("verification_commands_missing", deliverable.number())));
        }
        var allCommands = new ArrayList<>(commands);
        deliverable.verification().forEach(command -> allCommands.add(command.command()));
        var criteria = criteria(deliverable, wanted);
        if (!documentation && criteria.stream().allMatch(String::isBlank)
                && profile != PlanTaskRecord.Profile.VERIFICATION) {
            return new TaskFailed(new Failed(
                    "%s: deliverable %d declares no criterion for its %s task"
                            .formatted(VERIFICATION_CRITERION_MISSING, deliverable.number(), profile.wireName())));
        }
        return new TaskPlanned(new Planned(taskId, deliverable, wanted, List.copyOf(allCommands), criteria,
                skills(deliverable, wanted, context), paths), unverified);
    }

    /**
     * The criteria of a planned task: the deliverable's own. A successor whose revised deliverable declares none
     * carries the criteria of the task it replaces, because the loop-back that names that task owes it a successor.
     */
    private static List<String> criteria(Deliverable deliverable, Wanted wanted) {
        var declared = deliverable.verification().stream().map(OutlineRecord.Verification::criterion).toList();
        var replaced = wanted.replaced();
        var replacedVerification = replaced == null ? null : replaced.verification();
        return replacedVerification != null && declared.stream().allMatch(String::isBlank)
                ? replacedVerification.criteria()
                : declared;
    }

    /**
     * The skills of a planned task. No outline profile names a documentation task, so the resolution cannot be asked
     * for one: the successor carries the skills of the task it replaces.
     */
    private static List<String> skills(Deliverable deliverable, Wanted wanted, DerivationContext context) {
        if (wanted.profile() == PlanTaskRecord.Profile.VERIFICATION) {
            return List.of(SkillLoadingAxis.VERIFICATION_SKILL_URI);
        }
        var replaced = wanted.replaced();
        return profileOf(wanted.profile())
                .map(profile -> distinct(Objects.requireNonNull(
                        context.skills().resolve(deliverable.domain(), profile), "resolved skills")))
                .orElseGet(() -> replaced == null ? List.of() : replaced.skills());
    }

    private static Result linkAndValidate(Planning planning) {
        var byDeliverable = planning.byDeliverable;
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
        return new Applied(tasks, planning.flags());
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
     * method order, adds the revised prerequisite tails (the tail task and its last nonterminal task) to the first
     * nonterminal task (including a new task after completed history), retires only superseded derivation-owned edges
     * recorded in {@code derivationDependsOn} while preserving task-owned dependencies, and sets the non-completed tasks
     * of a deliverable the outline dropped to {@code removed} with {@code disposition.by: outline_gate}; a completed or
     * infeasible task keeps its status and evidence.
     * <p>
     * What becomes of an infeasible task of a retained deliverable depends on what the re-plannings did about it
     * ({@link LoopBack#answers()}, PM-WF-17):
     * <ul>
     * <li>A task the re-entry at the outline named gets a successor of its own, which names it in
     * {@code replaces}: of the same profile, also where another task of the deliverable holds that profile or the
     * revised deliverable no longer declares it, and for a {@code documentation} task as well. It is no member of the
     * deliverable's chain any more, so the nonterminal tasks that waited for it through a derivation-owned edge wait
     * for the successor instead.</li>
     * <li>A task a re-planning has answered already is history like a removed one: out of the chain, without another
     * successor.</li>
     * <li>A task no re-planning has answered is judged by the re-planning of its own trigger, so this loop-back does
     * not hide it: its profile counts as present and no task is derived for it. It is no member of the chain, so no
     * task is newly linked to it, but a nonterminal task that waits for it already keeps waiting and makes the graph
     * refused.</li>
     * </ul>
     * Everything is staged in the caller's transaction; a refused graph stages nothing.
     *
     * @param transaction  the open transaction of the plan scope
     * @param existing     the plan's existing tasks
     * @param loopBack     the revised outline with what the re-plannings answered
     * @param variant      the plan's bound method variant
     * @param skills       the skill resolution
     * @param verification the verification-command derivation port
     * @return the resulting tasks or the refusal
     */
    public static Result deriveAfterLoopBack(ScopeTransaction transaction, List<PlanTaskRecord> existing,
            LoopBack loopBack, MethodVariant variant, SkillResolution skills,
            VerificationDerivation verification) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(existing, "existing");
        Objects.requireNonNull(loopBack, "loopBack");
        Objects.requireNonNull(verification, "verification");
        var revised = loopBack.revised();
        if (existing.isEmpty()) {
            return deriveAtEntry(transaction, existing, revised, variant, skills, verification);
        }
        var context = new DerivationContext(variant, skills, verification);
        var planning = new Planning(nextTaskNumber(existing));
        var state = classifyExisting(existing, loopBack);
        var createdByDeliverable = new LinkedHashMap<Integer, List<Planned>>();
        for (var deliverable : revised.deliverables()) {
            var failure = planMissingProfiles(deliverable, context, state,
                    createdByDeliverable, planning);
            if (failure.isPresent()) {
                return failure.get();
            }
        }
        var loop = new LoopContext(state.unanswered());
        var sequences = new LinkedHashMap<Integer, List<ChainItem>>();
        for (var deliverable : revised.deliverables()) {
            var sequence = revisedSequence(deliverable,
                    chainMembers(state, deliverable),
                    createdByDeliverable.getOrDefault(deliverable.number(), List.of()), variant);
            sequences.put(deliverable.number(), sequence);
            if (!sequence.isEmpty()) {
                loop.putTail(deliverable.number(), sequence.getLast().id());
            }
            var lastNonterminal = sequence.stream().filter(item -> !item.terminal())
                    .reduce((_, last) -> last);
            lastNonterminal.ifPresent(item -> loop.putNonterminalTail(deliverable.number(), item.id()));
        }
        for (var deliverable : revised.deliverables()) {
            var failure = new DeliverableUpdate(deliverable, loop)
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
        return new Applied(finalTasks, planning.flags());
    }

    /**
     * What a loop-back to the outline hands the derivation.
     *
     * @param revised the revised outline record
     * @param answers what the re-plannings of the plan did about its infeasible tasks
     *                ({@link de.planmarshall.core.store.WorkflowStatus#infeasibleAnswers()})
     * @param now     the instant the removal disposition is recorded at
     * @since 0.1
     */
    public record LoopBack(OutlineRecord revised, InfeasibleAnswers answers, Instant now) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public LoopBack {
            Objects.requireNonNull(revised, "revised");
            Objects.requireNonNull(answers, "answers");
            Objects.requireNonNull(now, "now");
        }
    }

    private static int nextTaskNumber(List<PlanTaskRecord> existing) {
        var nextNumber = 1;
        for (var task : existing) {
            var number = Integer.parseInt(task.taskId().substring("TASK-".length()));
            nextNumber = Math.max(nextNumber, number + 1);
        }
        return nextNumber;
    }

    private static ExistingState classifyExisting(List<PlanTaskRecord> existing, LoopBack loopBack) {
        var answered = loopBack.answers().answered(existing);
        var owedIds = loopBack.answers().owedSuccessor(existing);
        var owed = new LinkedHashMap<String, List<PlanTaskRecord>>();
        var outlineNumbers = new LinkedHashSet<Integer>();
        for (var deliverable : loopBack.revised().deliverables()) {
            outlineNumbers.add(deliverable.number());
        }
        var kept = new ArrayList<PlanTaskRecord>();
        var removed = new ArrayList<PlanTaskRecord>();
        var byDeliverable = new LinkedHashMap<String, List<PlanTaskRecord>>();
        for (var task : existing) {
            if (outlineNumbers.contains(parseDeliverable(task.deliverableId()))) {
                kept.add(task);
                var infeasible = task.status() == PlanTaskRecord.Status.INFEASIBLE;
                if (infeasible && owedIds.contains(task.taskId())) {
                    owed.computeIfAbsent(task.deliverableId(), _ -> new ArrayList<>()).add(task);
                } else if (task.status() != PlanTaskRecord.Status.REMOVED
                        && !(infeasible && answered.contains(task.taskId()))) {
                    byDeliverable.computeIfAbsent(task.deliverableId(), _ -> new ArrayList<>()).add(task);
                }
            } else {
                keepDroppedTask(task, loopBack.now(), kept, removed);
            }
        }
        return ExistingState.builder().kept(kept).removedTasks(removed).byDeliverable(byDeliverable).owed(owed).build();
    }

    /** The existing tasks of the deliverable's chain: every one but an infeasible task no re-planning has answered. */
    private static List<PlanTaskRecord> chainMembers(ExistingState state, Deliverable deliverable) {
        return state.byDeliverable().getOrDefault("D" + deliverable.number(), List.of()).stream()
                .filter(task -> task.status() != PlanTaskRecord.Status.INFEASIBLE).toList();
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
            ExistingState state,
            Map<Integer, List<Planned>> createdByDeliverable, Planning planning) {
        var deliverableId = "D" + deliverable.number();
        var wantedTasks = wanted(deliverable, context.variant(),
                presentProfiles(state.byDeliverable().getOrDefault(deliverableId, List.of())),
                state.owed().getOrDefault(deliverableId, List.of()));
        var paths = declaredPaths(deliverable);
        var deliverablePlanned = new ArrayList<Planned>();
        for (var wanted : wantedTasks) {
            var plan = planTask(deliverable, wanted, paths, context, planning.nextId());
            if (plan instanceof TaskFailed(var result)) {
                return Optional.of(result);
            }
            if (plan instanceof TaskPlanned(var task, var unverified)) {
                deliverablePlanned.add(task);
                planning.flag(deliverable.number(), unverified);
            }
        }
        if (!deliverablePlanned.isEmpty()) {
            createdByDeliverable.put(deliverable.number(), deliverablePlanned);
        }
        return Optional.empty();
    }

    /**
     * The tasks the deliverable still needs, in the order of its chain: one successor per infeasible task it owes one,
     * and one task per declared profile that neither a task of the chain nor a successor holds.
     */
    private static List<Wanted> wanted(Deliverable deliverable, MethodVariant variant,
            Set<OutlineRecord.Profile> present, List<PlanTaskRecord> owed) {
        var profiles = new ArrayList<>(deliverable.profiles());
        presentProfiles(owed).stream().filter(profile -> !profiles.contains(profile)).forEach(profiles::add);
        var wanted = new ArrayList<Wanted>();
        for (var profile : chainOrder(profiles, variant)) {
            var successors = owed.stream().filter(task -> task.profile() == profile)
                    .map(task -> new Wanted(profile, task)).toList();
            wanted.addAll(successors);
            var missing = profileOf(profile)
                    .filter(outlined -> deliverable.profiles().contains(outlined) && !present.contains(outlined));
            if (successors.isEmpty() && missing.isPresent()) {
                wanted.add(new Wanted(profile, null));
            }
        }
        return wanted;
    }

    /**
     * The profiles of a deliverable's chain in their order. A documentation task has no outline profile; its place is
     * after the working tasks and before the verification.
     */
    private static List<PlanTaskRecord.Profile> chainOrder(List<OutlineRecord.Profile> profiles,
            MethodVariant variant) {
        var order = new ArrayList<>(orderedProfiles(profiles, variant).stream().map(TaskDerivation::taskProfile)
                .toList());
        var verification = order.indexOf(PlanTaskRecord.Profile.VERIFICATION);
        order.add(verification < 0 ? order.size() : verification, PlanTaskRecord.Profile.DOCUMENTATION);
        return order;
    }

    private static LinkedHashSet<OutlineRecord.Profile> presentProfiles(List<PlanTaskRecord> tasks) {
        var present = new LinkedHashSet<OutlineRecord.Profile>();
        for (var task : tasks) {
            profileOf(task.profile()).ifPresent(present::add);
        }
        return present;
    }

    private static List<ChainItem> revisedSequence(Deliverable deliverable, List<PlanTaskRecord> existingTasks,
            List<Planned> plannedTasks, MethodVariant variant) {
        var profiles = mergedProfiles(deliverable, existingTasks, plannedTasks);
        var existingByProfile = existingByProfile(existingTasks);
        var sequence = new ArrayList<ChainItem>();
        var included = new LinkedHashSet<String>();
        for (var profile : chainOrder(profiles, variant)) {
            addProfileItems(sequence, included, existingByProfile.get(profile),
                    plannedTasks.stream().filter(planned -> planned.wanted().profile() == profile).toList());
        }
        appendRemaining(sequence, included, existingTasks);
        return sequence;
    }

    private static List<OutlineRecord.Profile> mergedProfiles(Deliverable deliverable,
            List<PlanTaskRecord> existingTasks, List<Planned> plannedTasks) {
        var profiles = new ArrayList<>(deliverable.profiles());
        Stream.concat(existingTasks.stream().map(PlanTaskRecord::profile),
                plannedTasks.stream().map(planned -> planned.wanted().profile()))
                .flatMap(profile -> profileOf(profile).stream()).distinct()
                .filter(profile -> !profiles.contains(profile)).forEach(profiles::add);
        return profiles;
    }

    /** The first existing task of each outline profile; every other existing task follows the chain's profiles. */
    private static Map<PlanTaskRecord.Profile, PlanTaskRecord> existingByProfile(List<PlanTaskRecord> existingTasks) {
        var existingByProfile = new EnumMap<PlanTaskRecord.Profile, PlanTaskRecord>(PlanTaskRecord.Profile.class);
        for (var task : existingTasks) {
            if (profileOf(task.profile()).isPresent()) {
                existingByProfile.putIfAbsent(task.profile(), task);
            }
        }
        return existingByProfile;
    }

    /**
     * Adds the tasks of one profile to the chain. A successor stands where the task it replaces stood: behind a task
     * that has ended, and ahead of one that is still to run and may have waited for the replaced task.
     */
    private static void addProfileItems(List<ChainItem> sequence, LinkedHashSet<String> included,
            @Nullable PlanTaskRecord existing, List<Planned> planned) {
        if (existing != null && existing.status().terminal()) {
            sequence.add(new ExistingItem(existing));
        }
        planned.forEach(task -> sequence.add(new PlannedItem(task)));
        if (existing != null) {
            if (!existing.status().terminal()) {
                sequence.add(new ExistingItem(existing));
            }
            included.add(existing.taskId());
        }
    }

    private static void appendRemaining(List<ChainItem> sequence, LinkedHashSet<String> included,
            List<PlanTaskRecord> existingTasks) {
        for (var task : existingTasks) {
            if (included.add(task.taskId())) {
                sequence.add(new ExistingItem(task));
            }
        }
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

    @Builder
    private record ExistingState(List<PlanTaskRecord> kept, List<PlanTaskRecord> removedTasks,
    Map<String, List<PlanTaskRecord>> byDeliverable, Map<String, List<PlanTaskRecord>> owed) {

        /** The infeasible tasks no re-planning has answered; the answered and the owed ones are in no deliverable. */
        private List<PlanTaskRecord> unanswered() {
            return byDeliverable.values().stream().flatMap(List::stream)
                    .filter(task -> task.status() == PlanTaskRecord.Status.INFEASIBLE).toList();
        }
    }

    /** One task a deliverable needs: its profile and, for a successor, the infeasible task it replaces. */
    private record Wanted(PlanTaskRecord.Profile profile, @Nullable PlanTaskRecord replaced) {
    }

    private record DerivationContext(MethodVariant variant, SkillResolution skills,
    VerificationDerivation verification) {
    }

    private sealed interface TaskPlan permits TaskPlanned, TaskFailed {
    }

    private record TaskPlanned(Planned task, List<String> unverified) implements TaskPlan {
    }

    private record TaskFailed(Result result) implements TaskPlan {
    }

    private static final class Planning {

        private int nextNumber;
        private final Map<Integer, List<Planned>> byDeliverable = new LinkedHashMap<>();
        private final Map<Integer, List<String>> unverified = new LinkedHashMap<>();

        private Planning(int nextNumber) {
            this.nextNumber = nextNumber;
        }

        private String nextId() {
            return "TASK-%03d".formatted(nextNumber++);
        }

        private void flag(int deliverable, List<String> paths) {
            if (!paths.isEmpty()) {
                unverified.put(deliverable, paths);
            }
        }

        private List<UnverifiedPaths> flags() {
            return unverified.entrySet().stream()
                    .map(entry -> new UnverifiedPaths(entry.getKey(), entry.getValue())).toList();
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
        return task.toBuilder().status(PlanTaskRecord.Status.REMOVED)
                .disposition(Disposition.builder().by(DispositionBy.OUTLINE_GATE)
                        .reason("the deliverable %s is no longer in the outline".formatted(task.deliverableId()))
                        .recordedAt(now).build())
                .snapshot(task.status() == PlanTaskRecord.Status.PENDING ? null : task.snapshot())
                .submit(null).build();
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
        var replaced = planned.wanted().replaced();
        return PlanTaskRecord.builder()
                .taskId(planned.id())
                .deliverableId("D" + planned.deliverable().number())
                .title(planned.deliverable().intentGloss())
                .profile(planned.wanted().profile())
                .replaces(replaced == null ? null : replaced.taskId())
                .status(PlanTaskRecord.Status.PENDING)
                .dependsOn(dependsOn)
                .derivationDependsOn(List.copyOf(dependsOn))
                .skills(planned.skills())
                .targetFiles(planned.paths())
                .declaredPaths(planned.paths())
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

        private final Map<Integer, String> tails = new LinkedHashMap<>();
        private final Map<Integer, String> nonterminalTails = new LinkedHashMap<>();
        private final Map<String, PlanTaskRecord> amendedById = new LinkedHashMap<>();
        private final List<PlanTaskRecord> created = new ArrayList<>();
        private final Set<String> unansweredIds;
        private final Set<Integer> unansweredDeliverables;

        private LoopContext(List<PlanTaskRecord> unanswered) {
            unansweredIds = unanswered.stream().map(PlanTaskRecord::taskId).collect(Collectors.toUnmodifiableSet());
            unansweredDeliverables = unanswered.stream().map(task -> parseDeliverable(task.deliverableId()))
                    .collect(Collectors.toUnmodifiableSet());
        }

        private void putTail(int deliverableNumber, String taskId) {
            tails.put(deliverableNumber, taskId);
        }

        private void putNonterminalTail(int deliverableNumber, String taskId) {
            nonterminalTails.put(deliverableNumber, taskId);
        }

        private Optional<String> tail(int deliverableNumber) {
            return Optional.ofNullable(tails.get(deliverableNumber));
        }

        private Optional<String> nonterminalTail(int deliverableNumber) {
            return Optional.ofNullable(nonterminalTails.get(deliverableNumber));
        }

        private void amend(PlanTaskRecord task, List<String> dependsOn, List<String> derivationDependsOn) {
            amendedById.put(task.taskId(), withDependsOn(task, dependsOn, derivationDependsOn));
        }

        private static PlanTaskRecord withDependsOn(PlanTaskRecord task, List<String> dependsOn,
                List<String> derivationDependsOn) {
            return task.toBuilder()
                    .dependsOn(List.copyOf(dependsOn))
                    .derivationDependsOn(List.copyOf(derivationDependsOn))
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
        private ChainItem previousFull;
        @Nullable
        private ChainItem previousNonterminal;
        private int firstNonterminal = -1;

        private DeliverableUpdate(Deliverable deliverable, LoopContext loop) {
            this.deliverable = deliverable;
            this.loop = loop;
        }

        private static Optional<Result> appendPrerequisiteTails(List<String> dependsOn, Deliverable deliverable,
                int deliverableNumber, LoopContext loop) {
            for (var prerequisite : deliverable.depends()) {
                var tail = loop.tail(prerequisite);
                if (tail.isEmpty() && loop.unansweredDeliverables.contains(prerequisite)) {
                    continue;
                }
                if (tail.isEmpty()) {
                    return Optional.of(new Failed(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED
                            + ": deliverable %d depends on %d, which has no task"
                            .formatted(deliverableNumber, prerequisite)));
                }
                addDependency(dependsOn, tail.get());
                loop.nonterminalTail(prerequisite).ifPresent(id -> addDependency(dependsOn, id));
            }
            return Optional.empty();
        }

        private static void addDependency(List<String> dependencies, String dependency) {
            if (!dependencies.contains(dependency)) {
                dependencies.add(dependency);
            }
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
            var required = new ArrayList<String>();
            addChainPredecessors(required);
            if (firstNonterminalTask) {
                var failure = appendPrerequisiteTails(required, deliverable, deliverable.number(), loop);
                if (failure.isPresent()) {
                    return failure;
                }
            }
            task.derivationDependsOn().stream().filter(loop.unansweredIds::contains)
                    .forEach(dependency -> addDependency(required, dependency));
            var dependsOn = new ArrayList<>(task.dependsOn());
            dependsOn.removeAll(task.derivationDependsOn());
            for (var dependency : required) {
                addDependency(dependsOn, dependency);
            }
            if (!dependsOn.equals(task.dependsOn()) || !required.equals(task.derivationDependsOn())) {
                loop.amend(task, dependsOn, required);
            }
            return Optional.empty();
        }

        private Optional<Result> create(Planned planned, boolean firstNonterminalTask) {
            var required = new ArrayList<String>();
            addChainPredecessors(required);
            if (firstNonterminalTask) {
                var failure = appendPrerequisiteTails(required, deliverable, deliverable.number(), loop);
                if (failure.isPresent()) {
                    return failure;
                }
            }
            loop.add(toRecord(planned, required));
            return Optional.empty();
        }

        private void addChainPredecessors(List<String> required) {
            if (previousFull != null && previousFull.terminal()) {
                required.add(previousFull.id());
            }
            if (previousNonterminal != null && !required.contains(previousNonterminal.id())) {
                required.add(previousNonterminal.id());
            }
        }
    }

    @Builder
    private record Planned(String id, Deliverable deliverable, Wanted wanted,
    List<String> commands, List<String> criteria, List<String> skills, List<String> paths) {
    }
}
