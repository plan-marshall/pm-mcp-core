/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.SanityTeamFiles;

/**
 * The run engine of the sanity check (Phase Workflows § Sanity Check, Steps; State Catalogue § Sanity Check): runs the
 * steps in order over the values handed into its {@link Input}, re-runs an indeterminate step within the compiled
 * server-rule retry budget, filters the items a decision covers, and builds the inputs of the one question of a run.
 * <p>
 * A step that returns {@code indeterminate} (an unreadable input, a failing listing, an unreadable ledger) ends the run
 * {@code indeterminate}, never {@code clean}; the run re-runs only the indeterminate steps, at most
 * {@link #SERVER_RULE_RETRY_BUDGET} times, and returns the final results with the retries spent. Otherwise an item is
 * filtered out when the {@link ItemDecisions} port answers {@code accept} or {@code accept_kind} for its key; an item
 * answered {@code fix} stays in the step results and never enters the question. The question groups every undecided item
 * by step, in step order, with its evidence. A run whose only outstanding items are the fix-answered ones reports
 * {@link State#FIX_OPEN}. The engine reads no model, no network and no git: the git read adapter is owed to
 * {@code plan-marshall-mcp}.
 *
 * @since 0.1
 */
@UtilityClass
public class SanityRun {

    /** The compiled server-rule retry budget: two retries of a bounded server rule (Timeouts & Budgets § Server-Rule Retry Budget). */
    public static final int SERVER_RULE_RETRY_BUDGET = 2;

    private static final String REASON = "reason";

    /**
     * The state of a run.
     *
     * @since 0.1
     */
    public enum State {

        /** Every step was clean and no item stayed undecided or fix-answered. */
        CLEAN("clean"),

        /** At least one undecided item stayed for the one question. */
        ITEMS("items"),

        /** The only remaining items are fix-answered ones; they drive the fix path, never the question. */
        FIX_OPEN("fix_open"),

        /** At least one step could not read what it needs; never clean. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state in the specification */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a state
         * @return the state of that name; empty when none has it
         */
        public static Optional<State> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The answer recorded for an item.
     *
     * @since 0.1
     */
    public enum Answer {

        /** The item is accepted for its occurrence. */
        ACCEPT("accept"),

        /** The kind is accepted for every later occurrence; where the step supports it. */
        ACCEPT_KIND("accept_kind"),

        /** The item is answered fix; a still-found item stays in the result. */
        FIX("fix");

        private final String wireName;

        Answer(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the answer in the specification */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of an answer
         * @return the answer of that name; empty when none has it
         */
        public static Optional<Answer> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The decided-once lookup: the answer a decision already recorded for an item key. The decision-log record
     * {@code sanity.item} of {@code PLAN-CL-32} feeds it; until that writer lands the decisions come through this port.
     *
     * @since 0.1
     */
    public interface ItemDecisions {

        /**
         * @param key an item key
         * @return the answer recorded for that key; empty when the plan holds no decision for it
         */
        Optional<Answer> answer(String key);
    }

    /**
     * The instruction-rule table over the NFKC copy of a text. The table lives in {@code pm-runtime} (the ingestion
     * validator's stage 4), which {@code pm-workflow} may not depend on, so the run takes it through this port and calls
     * it only when the plan read untrusted text.
     *
     * @since 0.1
     */
    public interface InstructionRules {

        /**
         * @param nfkcText the NFKC copy of an added line
         * @return the rule ids the text matches; empty when none matches
         */
        List<String> match(String nfkcText);
    }

    /**
     * The port that delivers the offline listing of each module of the build that ran.
     *
     * @since 0.1
     */
    public interface DependencyListing {

        /**
         * @return the offline listing of every module, or a failed listing naming its cause
         */
        Listing list();
    }

    /**
     * One added line of a file against the base ref, or of a commit.
     *
     * @param line the line number in the file (or in the added part of the commit's diff)
     * @param text the line's text, without its line end
     * @since 0.1
     */
    public record AddedLine(int line, String text) {

        /**
         * @throws NullPointerException if the text is {@code null}
         */
        public AddedLine {
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * The lines added to one file against the base ref.
     *
     * @param path  the repository-relative file path
     * @param lines the added lines, in file order
     * @since 0.1
     */
    public record FileAdditions(String path, List<AddedLine> lines) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public FileAdditions {
            Objects.requireNonNull(path, "path");
            lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
        }
    }

    /**
     * The lines one commit of {@code base_ref..HEAD} adds, with the commit's message.
     *
     * @param commit  the commit SHA
     * @param files   the added lines per file of that commit
     * @param message the commit message
     * @since 0.1
     */
    public record CommitAdditions(String commit, List<FileAdditions> files, String message) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public CommitAdditions {
            Objects.requireNonNull(commit, "commit");
            files = List.copyOf(Objects.requireNonNull(files, "files"));
            Objects.requireNonNull(message, "message");
        }
    }

    /**
     * The git inputs of a run as values: the added lines per file against the base ref, the lines each commit of
     * {@code base_ref..HEAD} adds and each commit message; an unreadable input is marked as such.
     *
     * @param files     the added lines per file against the base ref
     * @param commits   the commits of {@code base_ref..HEAD}, each with its added lines and message, oldest first. The
     *                  order is part of the contract: the first equal redacted line of a file keeps its item key and
     *                  each later one is numbered, so a secret that a later commit puts in the place of an accepted
     *                  one is asked and not passed by the older acceptance. A caller that reads the commits from
     *                  {@code git log}, which answers newest first, reverses them
     * @param unreadable why the git input could not be read; {@code null} when it is readable
     * @since 0.1
     */
    public record GitInput(List<FileAdditions> files, List<CommitAdditions> commits, @Nullable String unreadable) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public GitInput {
            files = List.copyOf(Objects.requireNonNull(files, "files"));
            commits = List.copyOf(Objects.requireNonNull(commits, "commits"));
        }

        /**
         * @param reason why the git input could not be read
         * @return an unreadable git input
         */
        public static GitInput unreadable(String reason) {
            Objects.requireNonNull(reason, REASON);
            return new GitInput(List.of(), List.of(), reason);
        }

        /** @return whether the git input was read */
        public boolean readable() {
            return unreadable == null;
        }
    }

    /**
     * The change-ledger input of a run: the rows of {@code change-ledger.jsonl}, or why the ledger could not be read.
     *
     * @param rows       the rows of the change ledger
     * @param unreadable why the ledger could not be read; {@code null} when it is readable
     * @since 0.1
     */
    public record LedgerInput(List<ChangeLedgerRecord> rows, @Nullable String unreadable) {

        /**
         * @throws NullPointerException if the rows are {@code null}
         */
        public LedgerInput {
            rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
        }

        /**
         * @param reason why the ledger could not be read
         * @return an unreadable ledger input
         */
        public static LedgerInput unreadable(String reason) {
            Objects.requireNonNull(reason, REASON);
            return new LedgerInput(List.of(), reason);
        }

        /** @return whether the ledger was read */
        public boolean readable() {
            return unreadable == null;
        }
    }

    /**
     * One resolved coordinate of a module's offline build listing.
     *
     * @param group     the group or scope, non-empty (an unscoped package needs the listing adapter's non-empty
     *                  encoding)
     * @param artifact  the artifact name, non-empty
     * @param version   the resolved version, non-empty
     * @param scope     the dependency scope, empty when the build tool reports none
     * @param plugin    whether the coordinate is a build plugin
     * @param broughtBy for a transitive dependency, the {@code group:artifact} of the direct dependency that brings
     *                  it; {@code null} for a direct dependency or a plugin
     * @since 0.1
     */
    @Builder
    public record ListedCoordinate(String group, String artifact, String version, String scope, boolean plugin,
    @Nullable String broughtBy) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if group, artifact or version is empty
         */
        public ListedCoordinate {
            Objects.requireNonNull(group, "group");
            Objects.requireNonNull(artifact, "artifact");
            Objects.requireNonNull(version, "version");
            Objects.requireNonNull(scope, "scope");
            if (group.isEmpty() || artifact.isEmpty() || version.isEmpty()) {
                throw new IllegalArgumentException("a listed coordinate's group, artifact and version are non-empty");
            }
        }

        /** @return the coordinate identity {@code group:artifact} */
        public String id() {
            return group + ":" + artifact;
        }
    }

    /**
     * The offline listing of one module.
     *
     * @param module      the module id
     * @param coordinates the resolved dependencies and build plugins
     * @since 0.1
     */
    public record ModuleListing(String module, List<ListedCoordinate> coordinates) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public ModuleListing {
            Objects.requireNonNull(module, "module");
            coordinates = List.copyOf(Objects.requireNonNull(coordinates, "coordinates"));
        }
    }

    /**
     * The offline listing of every module of the build that ran.
     *
     * @param modules the module listings
     * @param failure why the listing failed; {@code null} when it was read
     * @since 0.1
     */
    public record Listing(List<ModuleListing> modules, @Nullable String failure) {

        /**
         * @throws NullPointerException if the modules are {@code null}
         */
        public Listing {
            modules = List.copyOf(Objects.requireNonNull(modules, "modules"));
        }

        /**
         * @param reason why the listing failed
         * @return a failed listing
         */
        public static Listing failed(String reason) {
            Objects.requireNonNull(reason, REASON);
            return new Listing(List.of(), reason);
        }

        /** @return whether the listing was read */
        public boolean readable() {
            return failure == null;
        }
    }

    /**
     * The values and ports one run hands to its steps.
     *
     * @param git               the git inputs as values; an unreadable input is marked
     * @param baseline          the accepted dependencies baseline (empty when the file is absent)
     * @param markers           the accepted marker kinds (empty when the file is absent)
     * @param readUntrustedText whether the plan read text marked untrusted
     * @param instructionRules  the instruction-rule port; called only when the plan read untrusted text
     * @param dependencyListing  the offline-listing port; {@code null} when no listing was requested
     * @param ledger            the change-ledger input
     * @param intent            the plan's intent record, or {@code null}
     * @param outline           the plan's outline record (the deliverables' {@code satisfies}), or {@code null}
     * @param redactionValues   the exact values of the redaction registry
     * @param decisions         the decided-once lookup, or {@code null} when no decision is recorded
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Input(GitInput git, SanityTeamFiles.Dependencies baseline, SanityTeamFiles.Markers markers,
    boolean readUntrustedText, @Nullable InstructionRules instructionRules,
    @Nullable DependencyListing dependencyListing, LedgerInput ledger, @Nullable IntentRecord intent,
    @Nullable OutlineRecord outline, List<String> redactionValues, @Nullable ItemDecisions decisions) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Input {
            Objects.requireNonNull(git, "git");
            Objects.requireNonNull(baseline, "baseline");
            Objects.requireNonNull(markers, "markers");
            Objects.requireNonNull(ledger, "ledger");
            redactionValues = List.copyOf(Objects.requireNonNull(redactionValues, "redactionValues"));
        }

        /**
         * @param git  the git inputs
         * @param ledger the change-ledger input
         * @return an input with an empty baseline, no accepted marker, no redaction values and no ports
         */
        public static Input minimal(GitInput git, LedgerInput ledger) {
            return Input.builder().git(git).baseline(SanityTeamFiles.Dependencies.empty())
                    .markers(SanityTeamFiles.Markers.empty()).ledger(ledger).redactionValues(List.of()).build();
        }
    }

    /**
     * One group of the question: the undecided items of one step, with their evidence.
     *
     * @param step  the step id
     * @param items the items of that step
     * @since 0.1
     */
    public record QuestionGroup(String step, List<SanityItem> items) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public QuestionGroup {
            Objects.requireNonNull(step, "step");
            items = List.copyOf(Objects.requireNonNull(items, "items"));
        }
    }

    /**
     * The outcome of a run.
     *
     * @param state       the state of the run
     * @param stepResults one result per run step, in step order, with decided items filtered out
     * @param question    the question groups of the undecided items; empty unless the state is {@code items}
     * @param cause       the cause of an {@code indeterminate} run; {@code null} otherwise
     * @param retriesUsed how many retry rounds the indeterminate steps spent
     * @since 0.1
     */
    @Builder
    public record Result(State state, List<SanityStepResult> stepResults, List<QuestionGroup> question,
    @Nullable String cause, int retriesUsed) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Result {
            Objects.requireNonNull(state, "state");
            stepResults = List.copyOf(Objects.requireNonNull(stepResults, "stepResults"));
            question = List.copyOf(Objects.requireNonNull(question, "question"));
        }
    }

    /**
     * Runs every registered step of the registry.
     *
     * @param registry the step registry
     * @param input    the inputs
     * @return the run result
     */
    public static Result run(SanityStepRegistry registry, Input input) {
        Objects.requireNonNull(registry, "registry");
        return run(registry.steps(), input);
    }

    /**
     * Runs the steps in order; an indeterminate step is re-run within the server-rule retry budget.
     *
     * @param steps the steps to run, in order
     * @param input the inputs
     * @return the run result
     */
    public static Result run(List<SanityStep> steps, Input input) {
        Objects.requireNonNull(steps, "steps");
        Objects.requireNonNull(input, "input");
        var executed = execute(steps, input);
        var filtered = filterDecided(executed.results(), input);
        var cause = indeterminateCause(filtered.stepResults());
        if (cause.isPresent()) {
            return Result.builder().state(State.INDETERMINATE).stepResults(filtered.stepResults())
                    .question(List.of()).cause(cause.get()).retriesUsed(executed.retriesUsed()).build();
        }
        var question = question(filtered.stepResults(), filtered.fixKeys());
        State state;
        if (!question.isEmpty()) {
            state = State.ITEMS;
        } else if (filtered.stepResults().stream().anyMatch(result -> !result.items().isEmpty())) {
            state = State.FIX_OPEN;
        } else {
            state = State.CLEAN;
        }
        return Result.builder().state(state).stepResults(filtered.stepResults())
                .question(question).retriesUsed(executed.retriesUsed()).build();
    }

    private record Executed(List<SanityStepResult> results, int retriesUsed) {
    }

    private record Filtered(List<SanityStepResult> stepResults, Set<String> fixKeys) {
    }

    private static Executed execute(List<SanityStep> steps, Input input) {
        var results = new ArrayList<SanityStepResult>();
        for (var step : steps) {
            Objects.requireNonNull(step, "steps[]");
            results.add(Objects.requireNonNull(step.run(input), "step result"));
        }
        var retriesUsed = 0;
        while (indeterminateCause(results).isPresent() && retriesUsed < SERVER_RULE_RETRY_BUDGET) {
            for (var index = 0; index < steps.size(); index++) {
                if (results.get(index).state() == SanityStepResult.State.INDETERMINATE) {
                    results.set(index, Objects.requireNonNull(steps.get(index).run(input), "step result"));
                }
            }
            retriesUsed++;
        }
        validateKeys(steps, results);
        return new Executed(List.copyOf(results), retriesUsed);
    }

    private static void validateKeys(List<SanityStep> steps, List<SanityStepResult> results) {
        var seen = new HashSet<String>();
        for (var index = 0; index < results.size(); index++) {
            var result = results.get(index);
            var stepId = steps.get(index).id();
            if (!stepId.equals(result.step())) {
                throw new IllegalArgumentException(
                        "the step result names '%s' for the step '%s'".formatted(result.step(), stepId));
            }
            for (var item : result.items()) {
                if (!stepId.equals(item.step()) || !item.key().startsWith(stepId + ":")) {
                    throw new IllegalArgumentException(
                            "item key '%s' is not prefixed by the step '%s'".formatted(item.key(), stepId));
                }
                if (!seen.add(item.key())) {
                    throw new IllegalArgumentException("item key '%s' is not unique across steps".formatted(item.key()));
                }
            }
        }
    }

    private static Filtered filterDecided(List<SanityStepResult> results, Input input) {
        var filtered = new ArrayList<SanityStepResult>();
        var fixKeys = new HashSet<String>();
        for (var result : results) {
            filtered.add(filterDecided(result, input, fixKeys));
        }
        return new Filtered(List.copyOf(filtered), Set.copyOf(fixKeys));
    }

    private static SanityStepResult filterDecided(SanityStepResult result, Input input, Set<String> fixKeys) {
        var remaining = new ArrayList<SanityItem>();
        for (var item : result.items()) {
            var answer = input.decisions() == null ? Optional.<Answer>empty() : input.decisions().answer(item.key());
            if (answer.isEmpty() || (answer.get() == Answer.ACCEPT_KIND && !item.acceptKind())) {
                remaining.add(item);
            } else if (answer.get() == Answer.FIX) {
                remaining.add(item);
                fixKeys.add(item.key());
            }
        }
        var state = result.state();
        if (state == SanityStepResult.State.ITEMS && remaining.isEmpty()) {
            state = SanityStepResult.State.CLEAN;
        }
        return SanityStepResult.builder().step(result.step()).state(state).items(remaining)
                .cause(result.cause()).build();
    }

    private static List<QuestionGroup> question(List<SanityStepResult> filtered, Set<String> fixKeys) {
        var question = new ArrayList<QuestionGroup>();
        for (var result : filtered) {
            var undecided = result.items().stream().filter(item -> !fixKeys.contains(item.key())).toList();
            if (!undecided.isEmpty()) {
                question.add(new QuestionGroup(result.step(), undecided));
            }
        }
        return List.copyOf(question);
    }

    private static Optional<String> indeterminateCause(List<SanityStepResult> results) {
        for (var result : results) {
            if (result.state() == SanityStepResult.State.INDETERMINATE) {
                return Optional.of(result.cause() == null ? result.step() + " indeterminate" : result.cause());
            }
        }
        return Optional.empty();
    }

    /**
     * @param text a text
     * @return the lower-case hex SHA-256 digest of the text's UTF-8 bytes
     */
    static String digest(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("the runtime provides no SHA-256", e);
        }
    }

}
