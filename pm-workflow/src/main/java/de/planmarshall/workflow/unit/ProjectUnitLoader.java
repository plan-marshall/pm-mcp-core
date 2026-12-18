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
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.config.LimitProperties;
import de.planmarshall.core.store.ConfinementOutcome;
import de.planmarshall.core.store.PathConfinement;
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.StepCompletion;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.UnitFrontmatterReader;
import de.planmarshall.workflow.dsl.UnitLimits;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.finalize.FinalizePipelineValidator;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.finalize.PipelineViolation;
import de.planmarshall.workflow.log.WorkflowLogMessages.INFO;
import de.planmarshall.workflow.log.WorkflowLogMessages.WARN;
import de.planmarshall.workflow.verify.CompiledInvariants;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * Loads the units a project owns from {@code .marshall/config/} and verifies them before any plan of the project runs
 * (PM-IMPL-5). The load returns either every verified project unit or every finding, each with its file and line;
 * a load with findings returns the {@code config_invalid} refusal ({@link UnitLoadResult#refusal()}) that the assembly
 * ({@code pm-mcp-server} in plan-marshall-mcp) applies at plan start and at resume, and no default unit ever stands in
 * for a refused project unit. Nothing in this module calls the loader on a lifecycle path.
 * <p>
 * The loader is built once per assembly with the inputs of the static verifier, the verified default units (the
 * reference of the invariants), the default finalize descriptors and the names of the project-ownable files; each
 * load takes the project's workspace roots, its declared project step descriptors and the ids of the steps bound to
 * an enrolled script. A load runs these stages and collects every finding:
 * <ol>
 * <li>Read {@code .marshall/config/<file>} for every project-ownable file; every path is confined to the workspace
 * ({@link PathConfinement}), a file above the value of {@link #MAX_UNIT_FILE_BYTES} bytes is refused before it is read whole, a
 * refused path is a {@link UnitFinding.Kind#CONFINEMENT} finding, an absent file defers to the next level with no
 * finding, and a file that cannot be read is a {@link UnitFinding.Kind#MISSING} finding.</li>
 * <li>Parse as a {@link UnitOrigin#PROJECT} unit and refuse a DSL format other than {@value #COMPILED_FORMAT_VERSION}
 * with {@value UnitFinding#FORMAT_OUTDATED} or {@value UnitFinding#FORMAT_NEWER}; a unit whose frontmatter names the
 * author {@value #RESERVED_AUTHOR} after NFKC normalisation, removal of its format characters, stripping of its
 * surrounding whitespace and case folding is a {@value UnitFinding#AUTHOR_RESERVED} finding at its author line, so a
 * placed unit never passes as a delivered one; a file that declares the identifier
 * of an earlier file, or {@value Phase#PLAN_UNIT}, is a {@value UnitFinding#DUPLICATE_UNIT_ID} finding and
 * never replaces the earlier unit.</li>
 * <li>Read the plan unit and its seven phase sub-workflows (PM-WF-16) as units of their own — no part is merged into
 * another — and verify every unit with Rules 1-12, Rule 5 excluded: a project unit has no released baseline.</li>
 * <li>Check the declarations against their compiled bounds ({@link DeclarationBounds}).</li>
 * <li>Build the project roster, the default descriptors of the steps the plan unit completes plus the declared
 * project steps, and run the {@link FinalizePipelineValidator}; a violation is located at the first state completing
 * the step, or at the unit header.</li>
 * <li>Check the compiled invariants against the default units ({@link CompiledInvariants}) as project replacements
 * ({@link CompiledInvariants.Subject#PROJECT_REPLACEMENT}), so a unit whose type differs from its default unit's, the
 * type {@code instance} included, is refused; a violation that only re-reports a finding of the earlier stages is not
 * listed again. A project unit is a template whose lane is unknown, so the check runs without a lane and INV-INIT-2
 * requires the {@code light -> deep} ratchet.</li>
 * <li>Report {@value UnitFinding#PROJECT_STEP_UNBOUND} where the effective plan unit, the declared steps, the
 * resolved units of every level and the bound step ids disagree, whether the plan unit is the project's, the
 * machine's or the compiled default.</li>
 * </ol>
 * Every finding is logged as WARN {@code PROJECT_UNIT_REFUSED}; a load without findings logs INFO
 * {@code PROJECT_UNITS_VERIFIED}.
 *
 * @since 0.1
 */
public final class ProjectUnitLoader {

    /** The directory of the project-owned units, relative to the project root. */
    public static final String CONFIG_DIRECTORY = ".marshall/config/";

    /** The DSL format this release compiles. */
    public static final int COMPILED_FORMAT_VERSION = 1;

    /** The prefix of the identifier of a project-local finalize step. */
    public static final String PROJECT_STEP_PREFIX = "project:";

    /** The author only a unit compiled into the binary names; a project unit that names it is refused. */
    public static final String RESERVED_AUTHOR = "plan-marshall";

    /**
     * The most bytes a project unit file may hold; a larger file is refused before it is read whole. Read from the
     * module's limits resource when the class loads.
     */
    public static final int MAX_UNIT_FILE_BYTES = maxUnitFileBytes(UnitLimits.RESOURCE);

    /**
     * Reads the unit-file byte limit from a limits resource.
     *
     * @param resource the absolute classpath resource that holds the limit
     * @return the limit, refused when it is above {@link Integer#MAX_VALUE}
     */
    static int maxUnitFileBytes(String resource) {
        return LimitProperties.readInt(resource, UnitLimits.MAX_UNIT_FILE_BYTES);
    }

    /** The line that opens and closes the frontmatter of a unit. */
    private static final String FRONTMATTER_DELIMITER = "---";

    /** The key of the frontmatter line that names the author. */
    private static final String AUTHOR_KEY = "author:";

    private static final CuiLogger LOGGER = new CuiLogger(ProjectUnitLoader.class);

    private final VerificationContext context;

    private final Map<String, WorkflowDefinition> defaultUnits;

    private final List<FinalizeStepDescriptor> defaultRoster;

    private final List<String> unitFiles;

    private final Map<String, WorkflowDefinition> machineUnits;

    /**
     * @param context       the inputs of the static verifier
     * @param defaultUnits  the verified default units by identifier, the reference of the invariants
     * @param defaultRoster the descriptors of the default finalize steps
     * @param unitFiles     the names of the project-ownable unit files; the plan unit is
     *                      {@value DefaultUnitLoader#PLAN_FILE}, its phase sub-workflows are further files
     *                      is a part of the plan unit
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public ProjectUnitLoader(VerificationContext context, Map<String, WorkflowDefinition> defaultUnits,
            List<FinalizeStepDescriptor> defaultRoster, List<String> unitFiles) {
        this(context, defaultUnits, defaultRoster, unitFiles, Map.of());
    }

    /**
     * @param context       the inputs of the static verifier
     * @param defaultUnits  the verified default units by identifier, the reference of the invariants
     * @param defaultRoster the descriptors of the default finalize steps
     * @param unitFiles     the names of the project-ownable unit files
     * @param machineUnits  the verified machine units by identifier, the level below the project
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public ProjectUnitLoader(VerificationContext context, Map<String, WorkflowDefinition> defaultUnits,
            List<FinalizeStepDescriptor> defaultRoster, List<String> unitFiles,
            Map<String, WorkflowDefinition> machineUnits) {
        this.context = Objects.requireNonNull(context, "context");
        this.defaultUnits = Map.copyOf(defaultUnits);
        this.defaultRoster = List.copyOf(defaultRoster);
        this.unitFiles = List.copyOf(unitFiles);
        this.machineUnits = Map.copyOf(machineUnits);
    }

    /**
     * Loads and verifies the units of one project. The result carries the refusal the assembly applies at plan start
     * and at resume when it holds a finding; the load itself refuses no lifecycle.
     *
     * @param projectId    the project, named in the log
     * @param roots        the enrolled root of the project and its live linked worktrees
     * @param projectSteps the declared project step descriptors
     * @param boundStepIds the ids of the project steps bound to an enrolled project script
     * @return the verified project units by identifier, the plan unit first, or every finding
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public UnitLoadResult load(String projectId, WorkspaceRoots roots, List<FinalizeStepDescriptor> projectSteps,
            Set<String> boundStepIds) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(roots, "roots");
        var steps = List.copyOf(projectSteps);
        var bound = Set.copyOf(boundStepIds);
        var findings = new ArrayList<UnitFinding>();
        var units = parseUnits(roots, findings);
        var resolved = new LinkedHashMap<String, WorkflowDefinition>(defaultUnits);
        resolved.putAll(machineUnits);
        resolved.putAll(units);
        var invariants = new CompiledInvariants(context.registry(), defaultUnits.values(), defaultRoster,
                CompiledInvariants.Subject.PROJECT_REPLACEMENT);
        for (var unit : units.values()) {
            var subUnits = resolved.values().stream().filter(other -> !other.id().equals(unit.id())).toList();
            var rules = context.validator(subUnits, List.of()).verify(unit);
            rules.violations().forEach(violation -> findings.add(UnitFinding.at(UnitFinding.Kind.RULE,
                    violation.rule().name(), violation.location(), violation.message())));
            DeclarationBounds.check(unit).forEach(finding -> findings.add(UnitFinding.at(
                    UnitFinding.Kind.DECLARATION, finding.code(), finding.location(),
                    "'%s' (bound %s): %s".formatted(finding.name(), finding.bound(), finding.message()))));
            invariants.check(unit, subUnits, rules, List.of(), null).stream()
                    .filter(violation -> !CompiledInvariants.reReports(violation, unit, rules))
                    .forEach(violation -> findings.add(UnitFinding.at(UnitFinding.Kind.INVARIANT,
                            violation.id().wireId(), violation.location(), violation.message())));
        }
        var effectiveFinalize = resolved.get(Phase.FINALIZE.unitId());
        var pipeline = effectiveFinalize == null ? List.<PipelineViolation>of()
                : FinalizePipelineValidator.validate(roster(effectiveFinalize, steps));
        pipeline.forEach(violation -> findings.add(UnitFinding.at(UnitFinding.Kind.PIPELINE,
                violation.rule().name(), completingStateOrHeader(effectiveFinalize, violation.stepName()),
                "step '%s': %s".formatted(violation.stepName(), violation.message()))));
        var effectivePlan = resolved.get(Phase.PLAN_UNIT);
        if (effectivePlan != null) {
            if (!units.containsKey(Phase.PLAN_UNIT)) {
                checkInheritedPlan(effectivePlan, resolved, pipeline, invariants, findings);
            }
            checkProjectSteps(effectivePlan, resolved.values(), steps, bound, findings);
        }
        if (findings.isEmpty()) {
            LOGGER.info(INFO.PROJECT_UNITS_VERIFIED, projectId, units.size());
            return UnitLoadResult.verified(units);
        }
        findings.forEach(finding -> LOGGER.warn(WARN.PROJECT_UNIT_REFUSED, finding.file(), finding.line(),
                finding.code()));
        return UnitLoadResult.refused(findings);
    }

    private void checkInheritedPlan(WorkflowDefinition plan, Map<String, WorkflowDefinition> resolved,
            List<PipelineViolation> pipeline, CompiledInvariants invariants, List<UnitFinding> findings) {
        var subUnits = resolved.values().stream().filter(other -> !other.id().equals(plan.id())).toList();
        var rules = context.validator(subUnits, List.of()).verify(plan);
        invariants.check(plan, subUnits, rules, pipeline, null).stream()
                .filter(violation -> !CompiledInvariants.reReports(violation, plan, rules))
                .forEach(violation -> findings.add(UnitFinding.at(UnitFinding.Kind.INVARIANT,
                        violation.id().wireId(), violation.location(), violation.message())));
    }

    /**
     * Stages 1 to 3: reads, parses and format-checks every file. The plan unit is its own file; its seven phase
     * sub-workflows are ordinary sub-workflow units beside it (PM-WF-16), each read on its own.
     *
     * @return the units that passed, the plan unit first
     */
    private Map<String, WorkflowDefinition> parseUnits(WorkspaceRoots roots, List<UnitFinding> findings) {
        var subUnits = new LinkedHashMap<String, WorkflowDefinition>();
        var planFile = CONFIG_DIRECTORY + DefaultUnitLoader.PLAN_FILE;
        for (var file : unitFiles) {
            var path = CONFIG_DIRECTORY + file;
            read(roots, path, findings).flatMap(source -> parse(path, source, findings))
                    .ifPresent(unit -> UnitFinding.putUnique(subUnits, unit, planFile, findings));
        }
        var units = new LinkedHashMap<String, WorkflowDefinition>();
        var plan = subUnits.remove(Phase.PLAN_UNIT);
        if (plan != null) {
            units.put(plan.id(), plan);
        }
        units.putAll(subUnits);
        return units;
    }

    private static Optional<String> read(WorkspaceRoots roots, String path, List<UnitFinding> findings) {
        return switch (PathConfinement.confine(roots, path)) {
            case ConfinementOutcome.Rejected rejected -> {
                findings.add(UnitFinding.builder()
                        .kind(UnitFinding.Kind.CONFINEMENT)
                        .code(rejected.code())
                        .file(path)
                        .line(0)
                        .message("the unit file '%s' lies outside the workspace (%s)".formatted(path, rejected.reason()))
                        .build());
                yield Optional.empty();
            }
            case ConfinementOutcome.Confined(var confinedPath) -> {
                try (var source = Files.newInputStream(confinedPath)) {
                    var cap = (long) MAX_UNIT_FILE_BYTES + 1;
                    var bytes = source.readNBytes((int) Math.min(cap, Integer.MAX_VALUE));
                    if (exceedsByteLimit(MAX_UNIT_FILE_BYTES, bytes.length,
                            bytes.length == Integer.MAX_VALUE ? source.read() : -1)) {
                        findings.add(UnitFinding.builder()
                                .kind(UnitFinding.Kind.MISSING)
                                .code(UnitFinding.UNIT_TOO_LARGE)
                                .file(path)
                                .line(0)
                                .message("the project unit '%s' holds more than %d bytes".formatted(path,
                                        MAX_UNIT_FILE_BYTES))
                                .build());
                        yield Optional.empty();
                    }
                    yield Optional.of(decode(bytes));
                } catch (NoSuchFileException _) {
                    // An absent project copy is no finding: the unit resolver defers to the machine or compiled level.
                    yield Optional.empty();
                } catch (IOException e) {
                    findings.add(UnitFinding.builder()
                            .kind(UnitFinding.Kind.MISSING)
                            .code(UnitFinding.UNIT_UNREADABLE)
                            .file(path)
                            .line(0)
                            .message("the project unit '%s' cannot be read: %s".formatted(path, e.getMessage()))
                            .build());
                    yield Optional.empty();
                }
            }
        };
    }

    /**
     * Decides whether the bytes read from a unit file exceed the limit. The second arm is the case the first cannot
     * express: a read that filled the whole {@code int} range while the source still holds a byte was cut at
     * {@link Integer#MAX_VALUE} bytes, so the file is larger than a limit of {@link Integer#MAX_VALUE} even though the
     * count does not exceed it.
     *
     * @param limit     the byte limit
     * @param readBytes the number of bytes read, at most {@link Integer#MAX_VALUE}
     * @param nextByte  the next byte of the source, or a negative value when the source is exhausted
     * @return whether the file holds more than the limit
     */
    static boolean exceedsByteLimit(int limit, int readBytes, int nextByte) {
        return readBytes > limit || (readBytes == Integer.MAX_VALUE && nextByte >= 0);
    }

    private static Optional<WorkflowDefinition> parse(String path, String source, List<UnitFinding> findings) {
        checkAuthor(path, source, findings);
        return switch (WorkflowParser.parse(path, source, UnitOrigin.PROJECT)) {
            case ParseResult.Refused(var diagnostic) -> {
                findings.add(UnitFinding.builder()
                        .kind(UnitFinding.Kind.PARSE)
                        .code(diagnostic.rule().name())
                        .file(path)
                        .line(diagnostic.line())
                        .message(diagnostic.message())
                        .build());
                yield Optional.empty();
            }
            case ParseResult.Parsed(var unit) -> {
                if (unit.formatVersion() == COMPILED_FORMAT_VERSION) {
                    yield Optional.of(unit);
                }
                var code = unit.formatVersion() < COMPILED_FORMAT_VERSION ? UnitFinding.FORMAT_OUTDATED
                        : UnitFinding.FORMAT_NEWER;
                findings.add(UnitFinding.at(UnitFinding.Kind.FORMAT, code, unit.location(),
                        "'%s' declares format %d, this release compiles format %d".formatted(path,
                                unit.formatVersion(), COMPILED_FORMAT_VERSION)));
                yield Optional.empty();
            }
        };
    }

    /** An author value and the line it stands on, read from the raw source. */
    private record RawAuthor(int line, String value) {
    }

    /**
     * Stage 2, the author: a project unit whose author equals {@value #RESERVED_AUTHOR} after NFKC normalisation,
     * removal of its format characters, stripping of its surrounding whitespace and case folding is a
     * {@value UnitFinding#AUTHOR_RESERVED} finding at its author line; the unit is verified on, so the load reports
     * every other finding of it as well. The author is read from the raw head of the source before the parse, so a
     * unit whose frontmatter is refused for a format character is still reported as naming the reserved author.
     */
    static void checkAuthor(String path, String source, List<UnitFinding> findings) {
        checkAuthor(path, source, findings, "project");
    }

    static void checkAuthor(String path, String source, List<UnitFinding> findings, String level) {
        rawAuthor(source).filter(author -> RESERVED_AUTHOR.equals(normalised(author.value())))
                .ifPresent(author -> findings.add(UnitFinding.builder()
                        .kind(UnitFinding.Kind.RULE)
                        .code(UnitFinding.AUTHOR_RESERVED)
                        .file(path)
                        .line(author.line())
                        .message("the %s unit '%s' names the author '%s', which only a delivered unit carries"
                                .formatted(level, path, RESERVED_AUTHOR))
                        .build()));
    }

    /**
     * @param source the text of the unit file
     * @return the author of the frontmatter with its line, read from the raw head of the source; empty when the file
     *         does not open with {@code ---}, or has no author before the closing delimiter or the line cap
     */
    private static Optional<RawAuthor> rawAuthor(String source) {
        var iterator = source.lines().iterator();
        if (!iterator.hasNext() || !FRONTMATTER_DELIMITER.equals(iterator.next())) {
            return Optional.empty();
        }
        var number = 1;
        while (iterator.hasNext() && ++number <= UnitFrontmatterReader.MAX_FRONTMATTER_LINES) {
            var line = iterator.next();
            if (FRONTMATTER_DELIMITER.equals(line)) {
                return Optional.empty();
            }
            if (line.startsWith(AUTHOR_KEY)) {
                return Optional.of(new RawAuthor(number, rawValue(line.substring(AUTHOR_KEY.length()))));
            }
        }
        return Optional.empty();
    }

    /**
     * @param raw the raw value of an author line
     * @return the value without its surrounding whitespace and, for a double-quoted value, without the quotes
     */
    private static String rawValue(String raw) {
        var value = raw.strip();
        if (value.length() >= 2 && value.charAt(0) == '"' && value.charAt(value.length() - 1) == '"') {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    /**
     * @param author the author of a frontmatter
     * @return the author NFKC normalised, with its format characters removed, its surrounding whitespace stripped and
     *         its case folded, the form the reserved author is compared on
     */
    private static String normalised(String author) {
        var withoutFormat = new StringBuilder();
        Normalizer.normalize(author, Normalizer.Form.NFKC).codePoints()
                .filter(codePoint -> Character.getType(codePoint) != Character.FORMAT)
                .forEach(withoutFormat::appendCodePoint);
        return withoutFormat.toString().strip().toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
    }

    /**
     * @param bytes the bytes read from a unit file
     * @return their text, decoded as UTF-8
     * @throws CharacterCodingException if the bytes are not UTF-8
     */
    private static String decode(byte[] bytes) throws CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString();
    }

    /**
     * @return the default descriptors of the steps the plan unit completes, in roster order, then the declared
     *         project steps
     */
    private List<FinalizeStepDescriptor> roster(WorkflowDefinition plan, List<FinalizeStepDescriptor> projectSteps) {
        var completed = completedSteps(plan);
        var roster = new ArrayList<FinalizeStepDescriptor>();
        defaultRoster.stream().filter(step -> completed.contains(step.name())).forEach(roster::add);
        roster.addAll(projectSteps);
        return roster;
    }

    private static Set<String> completedSteps(WorkflowDefinition unit) {
        var steps = new LinkedHashSet<String>();
        completions(unit).forEach(completion -> steps.add(completion.stepId()));
        return steps;
    }

    private static List<StepCompletion> completions(WorkflowDefinition unit) {
        var completions = new ArrayList<StepCompletion>();
        for (var state : unit.states().values()) {
            transitions(state).forEach(transition -> completions.addAll(transition.completions()));
        }
        return completions;
    }

    /**
     * @return the transitions of the state, those of its declared links included, in declaration order
     */
    private static List<OutcomeTransition> transitions(StateNode state) {
        var transitions = new ArrayList<OutcomeTransition>();
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto -> transitions.addAll(auto.transitions());
            case StateBehavior.JobStep job -> transitions.addAll(job.transitions());
            case StateBehavior.ModelJob job -> transitions.addAll(job.transitions());
            case StateBehavior.SubWorkflowCall call -> transitions.addAll(call.transitions());
            case StateBehavior.QuestionWait question -> transitions.addAll(question.transitions());
            case StateBehavior.InteractiveLinks(var links) ->
                links.forEach(link -> transitions.addAll(link.transitions()));
            case StateBehavior.TerminalState _ -> {
                // a terminal state has no transition
            }
        }
        return transitions;
    }

    /**
     * @return the location of the first state, in declaration order, with a transition that completes the step, or
     *         the unit header
     */
    private static SourceLocation completingStateOrHeader(WorkflowDefinition unit, String step) {
        return unit.states().values().stream()
                .filter(state -> completes(state, step))
                .map(StateNode::location)
                .findFirst()
                .orElse(unit.location());
    }

    private static boolean completes(StateNode state, String step) {
        return transitions(state).stream()
                .anyMatch(transition -> transition.completions().stream()
                        .anyMatch(completion -> step.equals(completion.stepId())));
    }

    /**
     * Stage 7: the project steps the unit completes, the declared steps and the bound step ids must agree.
     */
    private static void checkProjectSteps(WorkflowDefinition plan, Collection<WorkflowDefinition> units,
            List<FinalizeStepDescriptor> projectSteps, Set<String> boundStepIds, List<UnitFinding> findings) {
        var declared = new LinkedHashSet<String>();
        projectSteps.forEach(step -> declared.add(step.name()));
        var reported = new LinkedHashSet<String>();
        for (var unit : units) {
            for (var completion : completions(unit)) {
                var step = completion.stepId();
                if (step.startsWith(PROJECT_STEP_PREFIX) && !declared.contains(step) && reported.add(step)) {
                    findings.add(UnitFinding.at(UnitFinding.Kind.PROJECT_STEP_UNBOUND,
                            UnitFinding.PROJECT_STEP_UNBOUND, completion.location(),
                            "the unit completes the project step '%s', which is not declared".formatted(step)));
                }
            }
        }
        var completed = new LinkedHashSet<String>();
        units.forEach(unit -> completed.addAll(completedSteps(unit)));
        for (var step : declared) {
            if (!boundStepIds.contains(step)) {
                findings.add(UnitFinding.at(UnitFinding.Kind.PROJECT_STEP_UNBOUND, UnitFinding.PROJECT_STEP_UNBOUND,
                        completingLocation(units, step, plan.location()),
                        "the project step '%s' is bound to no enrolled project script".formatted(step)));
            }
            if (!completed.contains(step)) {
                findings.add(UnitFinding.at(UnitFinding.Kind.PROJECT_STEP_UNBOUND, UnitFinding.PROJECT_STEP_UNBOUND,
                        plan.location(), "the declared project step '%s' is completed by no state of the unit"
                        .formatted(step)));
            }
        }
    }

    /**
     * @return the location of the first state, in unit and declaration order, whose transition completes the step, or
     *         the fallback when no unit completes it
     */
    private static SourceLocation completingLocation(Collection<WorkflowDefinition> units, String step,
            SourceLocation fallback) {
        for (var unit : units) {
            var completing = unit.states().values().stream().filter(state -> completes(state, step))
                    .map(StateNode::location).findFirst();
            if (completing.isPresent()) {
                return completing.get();
            }
        }
        return fallback;
    }
}
