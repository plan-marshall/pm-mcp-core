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

import de.cuioss.tools.logging.CuiLogger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleSkill;
import de.planmarshall.core.role.corpus.ImportedItem;
import de.planmarshall.core.role.qualification.Checkout;
import de.planmarshall.core.role.qualification.GradingHarness;
import de.planmarshall.runtime.launch.ContractEnvelope;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.launch.LinkParameter;
import de.planmarshall.runtime.launch.LinkSchema;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.workspace.WorktreeRemovals;

/**
 * The grading adapter: it offers a corpus item to the configuration under test as a task of the task protocol, runs it in
 * the granted checkout through the generations the run starts, and hands the task's result back to the grading engine: the
 * submitted answer, or the closing reason of a task that ended without one (Model Work
 * § Grading; § Launch Contract; ADR {@code core-role/004}).
 * <p>
 * A fresh form starts one supervisor worker per item. A warm form keeps one supervised worker for the items it serves in
 * order, and the contamination rule ends that worker's service: an item whose {@code contamination} note names an item the
 * worker already served — or one whose note names the candidate — is never offered to it, and neither is one whose working
 * directory differs, because a warm worker is fixed to one directory. Such an item gets a worker of its own where the
 * role's {@code count} still admits one; where it does not, the worker this run no longer needs is asked to end and the
 * item is left ungraded, never offered to the worker it may not share. The workspace of an item of the project's own
 * repository is a job-private detached worktree at its origin commit; a commit the {@link ItemWorktrees} port cannot
 * materialise leaves the item ungraded instead of running it in the checkout under a record that claims otherwise.
 * <p>
 * The adapter carries no queue: {@link ItemTaskOffers} offers the task to the task protocol, which serves it to the
 * generation the adapter started.
 *
 * @since 0.1
 */
public final class WorkerGradingHarness implements GradingHarness {

    private static final CuiLogger LOGGER = new CuiLogger(WorkerGradingHarness.class);

    /** The name of the answer parameter of an item's submit link. */
    private static final String ANSWER_PARAMETER = "answer";

    /**
     * The closed value grammar of an {@code enum[...]} link parameter, {@code enum_val = alpha , { alpha | digit | "_" |
     * "-" }} of {@code doc/specification/hypermedia-format/02-link-grammar.adoc}. A choice outside it would change the
     * declared type the worker is offered.
     */
    private static final Pattern ENUM_VALUE = Pattern.compile("[A-Za-z][A-Za-z0-9_-]*");

    private final EffectiveRole role;
    private final GradingWorkers workers;
    private final WorkerEnding ending;
    private final ItemTaskOffers offers;
    private final ItemWorktrees worktrees;
    private final Path projectCheckout;
    private final WorktreeRemovals removals;
    private final List<ImportedItem> warmServed = new ArrayList<>();
    private final Set<String> ended = new HashSet<>();
    private final Set<Path> released = new HashSet<>();
    private @Nullable WarmWorker warm;

    /**
     * @param role            the graded configuration
     * @param workers         the narrow generation view that starts its workers
     * @param ending          the one end path a rotated warm worker leaves through
     * @param offers          the port that offers an item's task to the task protocol
     * @param worktrees       the port that materialises an item's origin commit
     * @param projectCheckout the enrolled project checkout
     * @throws NullPointerException if an argument is {@code null}
     */
    public WorkerGradingHarness(EffectiveRole role, GradingWorkers workers, WorkerEnding ending,
            ItemTaskOffers offers, ItemWorktrees worktrees, Path projectCheckout) {
        this(role, workers, ending, offers, worktrees, projectCheckout, WorktreeRemovals.none());
    }

    /**
     * @param role            the graded configuration
     * @param workers         the narrow generation view that starts its workers
     * @param ending          the one end path a rotated warm worker leaves through
     * @param offers          the port that offers an item's task to the task protocol
     * @param worktrees       the port that materialises an item's origin commit
     * @param projectCheckout the enrolled project checkout
     * @param removals        the seam a released item worktree is reported to
     * @throws NullPointerException if an argument is {@code null}
     */
    public WorkerGradingHarness(EffectiveRole role, GradingWorkers workers, WorkerEnding ending,
            ItemTaskOffers offers, ItemWorktrees worktrees, Path projectCheckout, WorktreeRemovals removals) {
        this.role = Objects.requireNonNull(role, "role");
        this.workers = Objects.requireNonNull(workers, "workers");
        this.ending = Objects.requireNonNull(ending, "ending");
        this.offers = Objects.requireNonNull(offers, "offers");
        this.worktrees = Objects.requireNonNull(worktrees, "worktrees");
        this.projectCheckout = Objects.requireNonNull(projectCheckout, "projectCheckout");
        this.removals = Objects.requireNonNull(removals, "removals");
    }

    @Override
    public Optional<Result> answer(Offered offered) {
        Objects.requireNonNull(offered, "offered");
        if (rendersEnum(offered) && !expressibleAnswer(offered.item())) {
            // A choice outside the closed value grammar cannot be offered as the enum type; the item is left ungraded
            // before any checkout is taken, so a corpus defect measures nothing and leaks nothing.
            return Optional.empty();
        }
        var directory = directory(offered.checkout(), offered.item());
        if (directory.isEmpty()) {
            return Optional.empty();
        }
        var worktree = worktree(offered.checkout()) ? directory.get() : null;
        return offered.form() == RoleForm.FRESH
                ? fresh(offered, directory.get(), worktree)
                : warm(offered, directory.get(), worktree);
    }

    /**
     * @param offered the offered item
     * @return whether the form renders the answer as an {@code enum[...]}: a fresh, tool-using worker does, a warm form
     *         and a zero-tool form never render it
     */
    private boolean rendersEnum(Offered offered) {
        return offered.form() == RoleForm.FRESH && !role.zeroTool();
    }

    /**
     * @param item the item
     * @return whether every choice matches the closed value grammar of an {@code enum[...]} parameter
     *         ({@code [A-Za-z][A-Za-z0-9_-]*}); {@code false} when a choice would change the declared type
     */
    private static boolean expressibleAnswer(ImportedItem item) {
        var choices = item.input().choices();
        if (choices != null) {
            for (var choice : choices) {
                if (!ENUM_VALUE.matcher(choice).matches()) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Runs one fresh item: its own worker, and its own worktree until the answer is in.
     *
     * @param offered   the offered item
     * @param directory the working directory of the worker
     * @param worktree  the worktree this run took for the item; {@code null} when it runs in the project checkout
     * @return the result of the task; empty when the item could not be run
     */
    private Optional<Result> fresh(Offered offered, Path directory, @Nullable Path worktree) {
        try {
            var started = startFresh(offered.item(), directory, offered.checkout());
            if (started.isEmpty()) {
                return Optional.empty();
            }
            return offers.offer(task(offered, started.get(), directory));
        } finally {
            // One fresh worker serves one item, so the item's worktree is done with the answer, also when the start
            // throws (its port may fail any runtime way) and when the offer throws. A directory a tracked warm worker
            // owns stays with it: the warm worker releases it when it is rotated or the run closes.
            releaseUnlessWarmOwns(worktree);
        }
    }

    /**
     * Releases a fresh item's worktree unless the run's tracked warm worker owns the same directory: the source may hand
     * the same path to a fresh item of the next answer, and a release here would remove what the warm worker still uses.
     */
    private void releaseUnlessWarmOwns(@Nullable Path worktree) {
        if (worktree != null && warm != null && warm.owned() && warm.directory().equals(worktree)) {
            return;
        }
        release(worktree);
    }

    /**
     * Runs one warm item through the worker that serves its directory.
     *
     * @param offered   the offered item
     * @param directory the working directory of the worker
     * @param worktree  the worktree this run took for the item; {@code null} when it runs in the project checkout
     * @return the result of the task; empty when the item could not be run
     */
    private Optional<Result> warm(Offered offered, Path directory, @Nullable Path worktree) {
        Optional<String> started = Optional.empty();
        try {
            started = startWarm(offered.item(), directory, offered.checkout(), worktree);
            if (started.isEmpty()) {
                return Optional.empty();
            }
            var outcome = offers.offer(task(offered, started.get(), directory));
            if (!(outcome.isPresent() && outcome.get() instanceof Result.Submitted)) {
                // The warm worker that served no answer is no witness for the next item: it is asked to end, and its
                // checkout is released because no replacement follows in this call.
                rotate(null);
            }
            return outcome;
        } finally {
            if (started.isEmpty()) {
                releaseUnlessWarmOwns(worktree);
            }
        }
    }

    private ItemTaskOffers.Task task(Offered offered, String generation, Path directory) {
        return new ItemTaskOffers.Task(role.artifact().name(), generation, offered.item(), offered.form(),
                offered.checkout(), role.zeroTool() ? null : directory);
    }

    /**
     * Ends the warm worker a run still holds and releases the worktree it runs in, so no worker and no checkout of the
     * run outlives it. The grading engine calls this once its forms are graded (Model Work § Grading). A failure of the
     * end is reported by the rotation and never replaces the grading outcome the engine is about to write.
     */
    @Override
    public void close() {
        rotate(null);
    }

    /**
     * @param checkout the place the engine granted the item
     * @return whether the checkout of this item is a worktree this run took from {@link ItemWorktrees}
     */
    private boolean worktree(Checkout checkout) {
        return checkout == Checkout.ITEM_COMMIT && !role.zeroTool();
    }

    /**
     * @param checkout the place the engine granted the item
     * @param item     the item
     * @return the directory the worker runs in; empty when a granted origin-commit worktree cannot be materialised, or
     *         when it would have to be a writer's write root but lies outside the project
     */
    private Optional<Path> directory(Checkout checkout, ImportedItem item) {
        if (checkout == Checkout.CORPUS_CONTEXT) {
            // The specification runs an item with context files in an empty job-private directory with them in-band; the
            // corpus item format does not carry the files yet, so the item is left ungraded instead of run in the checkout.
            // This holds for a zero-tool role too: its item would run in its job-private directory, but the context files
            // are still not carried, so it would read no context at all (ADR runtime-worker/027).
            return Optional.empty();
        }
        if (checkout != Checkout.ITEM_COMMIT || role.zeroTool()) {
            // A current item uses the project checkout, and a zero-tool role runs in a job-private directory the runtime
            // makes: no worktree of the item is needed, and one created here would never be removed.
            return Optional.of(projectCheckout);
        }
        var worktree = worktrees.checkout(item.provenance().origin().repository(), item.provenance().origin().commit());
        if (worktree.isEmpty()) {
            return Optional.empty();
        }
        // The source took the path again for this item, so the release this item owes is its own: without this a second
        // item of the same repository and commit shares the first item's path and is never released (ADR runtime-worker/027).
        released.remove(worktree.get());
        if (role.roleClass() == RoleClass.WRITER && !insideProject(worktree.get())) {
            // A writer works in the checkout, and the confinement refuses a write root outside the project root: the item
            // is left ungraded instead of aborting the run on a start the confinement refuses.
            release(worktree.get());
            return Optional.empty();
        }
        return worktree;
    }

    /**
     * @param worktree a checkout this run took
     * @return whether it can be a writer's write root: inside the project root and not the root itself
     */
    private boolean insideProject(Path worktree) {
        var root = projectCheckout.toAbsolutePath().normalize();
        var candidate = worktree.toAbsolutePath().normalize();
        return candidate.startsWith(root) && !candidate.equals(root);
    }

    /**
     * Releases a worktree this run took for one item, so the checkout does not outlive the item it measured. The same
     * checkout is not released twice, so a rotation and the item that forced it never release one path twice. Each
     * checkout a run takes is released when the worker that used it is done: a fresh item's after its answer, a warm
     * worker's when it is rotated or the run closes, and a warm worker that serves several items releases its one
     * directory once. A path a later checkout answered again is released again, so a second fresh checkout of the same
     * path is not skipped. A release that fails is reported and never replaces the answer the item already gave: the run
     * measured the item either way. A release that succeeded is reported to the removal seam
     * ({@link WorktreeRemovals}), a failed one is not, because its checkout stays. The catch is the last resort for the release port, whose implementation the assembly
     * supplies and which may fail any runtime way (Model Work § Grading; ADR {@code runtime-worker/027}).
     *
     * @param worktree the worktree this run took; {@code null} when the item ran in the project checkout
     */
    @SuppressWarnings("java:S1181") // the release port is the assembly's; a failing release must not replace the answer (Model Work § Grading)
    private void release(@Nullable Path worktree) {
        if (worktree == null || !released.add(worktree)) {
            return;
        }
        try {
            worktrees.release(worktree);
            removals.removed(worktree);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException failure) {
            LOGGER.warn(failure, WARN.WORKTREE_RELEASE_FAILED, worktree, failure.getMessage());
        }
    }

    private Optional<String> startFresh(ImportedItem item, Path directory, Checkout checkout) {
        return started(List.of(request(item, directory, RoleForm.FRESH, checkout)));
    }

    private Optional<String> startWarm(ImportedItem item, Path directory, Checkout checkout, @Nullable Path worktree) {
        if (warm != null && running(warm.generationId())
                && warm.directory().equals(directory)
                && WarmServing.mayShare(item.contamination(), ids(warmServed))
                && !WarmServing.names(warmServed, item)) {
            warmServed.add(item);
            return Optional.of(warm.generationId());
        }
        if (room() < 1) {
            // The role's count holds the workers this run already started: the next item cannot have one, so the item is
            // left ungraded and the worker this run no longer needs is asked to end.
            rotate(directory);
            return Optional.empty();
        }
        // The run no longer needs the worker it tracked: it is asked to end before its replacement starts, so no worker
        // of this run outlives the harness's reference to it, and the ended generation holds no place of the count.
        rotate(directory);
        var started = started(List.of(request(item, directory, RoleForm.WARM, checkout)));
        if (started.isEmpty()) {
            // The supervisor declined the start: the warm worker still serving the directory stays the one this run
            // knows, and the item is left ungraded rather than offered to it.
            return Optional.empty();
        }
        warm = new WarmWorker(started.get(), directory, worktree != null);
        warmServed.clear();
        warmServed.add(item);
        return started;
    }

    /**
     * @return how many workers the role's {@code count} still admits beside the ones this run started or ended
     */
    private long room() {
        var running = workers.generations().stream()
                .filter(generation -> generation.role().equals(role.artifact().name()))
                .filter(generation -> generation.form() == RoleForm.WARM)
                .filter(generation -> !generation.terminal())
                .filter(generation -> !ended.contains(generation.generationId()))
                .count();
        return role.artifact().count() - running;
    }

    /**
     * Asks the warm worker the next item may not share to end, so a later item of the run can start its replacement. The
     * ended generation is recorded here, because it holds no place of the role's {@code count} any more even while the
     * supervisor still holds its non-terminal state until the exit is registered. The worktree of an ended worker is
     * released in a {@code finally}, also when the end itself fails, unless the run keeps it for the worker that replaces
     * it: a replacement starts in its own item's checkout, and a checkout that is the ended worker's own is handed over
     * instead of removed. A failed end is reported and never escapes the rotation; the catch is the last resort for the
     * end path's collaborators, which may fail any runtime way, and a failed end never replaces the item's outcome
     * (Model Work § Grading; ADR {@code runtime-worker/027}).
     *
     * @param retained the directory the replacement starts in; {@code null} when no replacement follows
     */
    @SuppressWarnings("java:S1181") // the end path's collaborators may fail any runtime way; the outcome must survive (Model Work § Grading)
    private void rotate(@Nullable Path retained) {
        if (warm == null) {
            return;
        }
        var generationId = warm.generationId();
        var directory = warm.directory();
        var owned = warm.owned() && !directory.equals(retained);
        try {
            workers.generation(generationId)
                    .filter(generation -> !generation.terminal())
                    .ifPresent(generation -> {
                        ending.forceEnd(generation, EndCause.RECYCLE);
                        ended.add(generationId);
                    });
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException failure) {
            LOGGER.warn(failure, WARN.GRADING_RUN_CLOSE_FAILED, failure.getMessage());
        } finally {
            if (owned) {
                release(directory);
            }
            warm = null;
            warmServed.clear();
        }
    }

    /**
     * @param generationId a generation this harness started
     * @return {@code true} while the supervisor still holds it in a non-terminal state
     */
    private boolean running(String generationId) {
        return workers.generation(generationId).filter(generation -> !generation.terminal()).isPresent();
    }

    /**
     * The start of an item's worker. A writer-class worker of an origin-commit item runs in the plan-worktree form with
     * the item's checkout as its write root, so the graded configuration writes where the run measures it; a reader and
     * a zero-tool role keep the project-checkout and job-private forms, because they write no project path.
     *
     * @param item      the item
     * @param directory the working directory of a tool-using worker
     * @param form      the form the item is graded in
     * @param checkout  the place the engine granted the item
     * @return the start request of the item's worker
     */
    private WorkerStartRequest request(ImportedItem item, Path directory, RoleForm form, Checkout checkout) {
        var graded = roleIn(form);
        var zeroTool = graded.zeroTool();
        var gradedWorktree = checkout == Checkout.ITEM_COMMIT && graded.roleClass() == RoleClass.WRITER;
        var workdirKind = zeroTool ? LaunchRequest.WorkdirKind.JOB_PRIVATE : workdirKind(gradedWorktree);
        return WorkerStartRequest.builder()
                .role(graded)
                .workdirKind(workdirKind)
                .planId(gradedWorktree ? item.id() : null)
                .workdir(zeroTool ? null : directory)
                .envelope(form == RoleForm.FRESH && !zeroTool ? envelope(item) : null)
                .writesFreeText(false)
                .stateSkills(List.of())
                .domainSkills(domainSkills())
                .zeroToolPrompt(zeroTool ? zeroToolPrompt(item) : "")
                .build();
    }

    /**
     * @param gradedWorktree whether the item runs in a plan-worktree form with its checkout as the write root
     * @return the kind of the start: the plan-worktree form for a writer's checkout, the project checkout otherwise
     */
    private static LaunchRequest.WorkdirKind workdirKind(boolean gradedWorktree) {
        return gradedWorktree ? LaunchRequest.WorkdirKind.PLAN_WORKTREE
                : LaunchRequest.WorkdirKind.PROJECT_CHECKOUT;
    }

    /**
     * The grading engine offers both forms through one harness, while a role artifact declares one. The other form of the
     * same configuration is that artifact in the other form: the launch differs only in the envelope and the supervised
     * lifecycle, and neither is an artifact member.
     *
     * @param form the form the engine offers
     * @return the role as that form
     */
    private EffectiveRole roleIn(RoleForm form) {
        if (role.form() == form) {
            return role;
        }
        return role.toBuilder().artifact(role.artifact().toBuilder().form(form).build()).build();
    }

    /**
     * @param requests the starts of one role
     * @return the generation of the started worker; empty when the supervisor declined the start
     */
    private Optional<String> started(List<WorkerStartRequest> requests) {
        return workers.start(requests.getFirst(), ended);
    }

    private static ContractEnvelope envelope(ImportedItem item) {
        return ContractEnvelope.of("no_plan", null, item.id(),
                List.of(new LinkSchema("submit", List.of(answerParameter(item)))),
                JsonNode.object(Map.of()));
    }

    /**
     * The submit parameter of an item's envelope: the item's choices as an enum, its answer schema as a named schema, and
     * free text when the item declares neither, so the worker is offered the answer the item's grading reads.
     * <p>
     * A choice is rendered into the closed value grammar {@code enum_val = alpha , { alpha | digit | "_" | "-" }}
     * ({@code doc/specification/hypermedia-format/02-link-grammar.adoc}), so {@link #answer} leaves an item with a
     * choice outside it ungraded before a worker starts; this method therefore receives choices it can express. A warm
     * form and a zero-tool form render no enum and are not subject to that check.
     *
     * @param item the item
     * @return the answer parameter of the item's submit link
     */
    private static LinkParameter answerParameter(ImportedItem item) {
        var choices = item.input().choices();
        if (choices != null && !choices.isEmpty()) {
            return new LinkParameter(ANSWER_PARAMETER, "enum[" + String.join("|", choices) + "]", null);
        }
        var schema = item.input().answerSchema();
        if (schema != null) {
            return new LinkParameter(ANSWER_PARAMETER, "schema[answer]",
                    JsonDocument.parse(schema.toJson().getBytes(StandardCharsets.UTF_8), "answer-schema"));
        }
        return new LinkParameter(ANSWER_PARAMETER, "text", null);
    }

    private List<String> domainSkills() {
        return role.skills().stream().map(RoleSkill::uri).toList();
    }

    private static List<String> ids(List<ImportedItem> served) {
        return served.stream().map(ImportedItem::id).toList();
    }

    /**
     * The warm worker that is running, with the directory it is fixed to.
     *
     * @param generationId the generation
     * @param directory    the working directory of the worker
     * @param owned        whether the directory is a worktree this run took and has to release when the worker ends
     */
    private record WarmWorker(String generationId, Path directory, boolean owned) {
    }

    /**
     * @param item the item
     * @return the server-fixed prompt of a zero-tool role's task; empty for every other role
     */
    static String zeroToolPrompt(ImportedItem item) {
        var prompt = new StringBuilder();
        prompt.append(item.input().question()).append('\n');
        if (!item.input().facts().isEmpty()) {
            prompt.append(item.input().facts()).append('\n');
        }
        if (item.input().choices() != null) {
            prompt.append("Choices: ").append(String.join(", ", item.input().choices())).append('\n');
        }
        if (item.input().answerSchema() != null) {
            prompt.append("Answer schema: ").append(item.input().answerSchema().toJson()).append('\n');
        }
        return prompt.toString();
    }
}
