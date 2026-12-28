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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.plan.CompositionRequest;
import de.planmarshall.workflow.unit.UnitValidation.Environment;
import de.planmarshall.workflow.unit.UnitValidation.Finding;
import de.planmarshall.workflow.unit.UnitValidation.MachineTarget;
import de.planmarshall.workflow.unit.UnitValidation.ProjectTarget;

/**
 * The decision of a placing and a removal of a unit at machine or project level (Workflow DSL § Designing a Process,
 * item 4; PLAN-CL-64 deliverable 3).
 * <p>
 * A placing and a removal are operator acts that re-validate in the same request exactly as the level loads the unit:
 * at machine level against every enrolled project the unit would reach, a removal validating the unit of the next
 * level the same way. The decision returns the refusal code ({@code unit_invalid} with the findings of each failing
 * project, {@code no_project_to_compose} while no project is enrolled, {@code conflict} when the digest of the unit it
 * replaces changed meanwhile, {@code unit_not_designable} and the name-confinement refusals of {@link UnitNames}), or
 * the accepted file change to make. The decision writes no audit record: a placing and a removal are operator acts
 * whose audit record, with the channel and the paired device, is owed by the route that applies them; neither that
 * route nor the event of the audit log for it is built yet.
 * <p>
 * {@link #apply(Request)} performs the write at machine level through the confined path of {@link UnitNames} and
 * returns the project level's file change unwritten: {@link ProjectUnitLanding} hands it to the short landing
 * {@code git.land-unit}, whose prepare writes it as the project's landing in force says. The accepted decision itself
 * writes nothing in either case. A text above the size cap of the level's loader is refused {@code unit_invalid} with
 * the finding {@code unit_too_large}, as {@link UnitValidation#validate(UnitValidation.Request)} reports it.
 *
 * @since 0.1
 */
@UtilityClass
public class UnitPlacement {

    /** The refusal of a unit that fails validation. */
    public static final String UNIT_INVALID = "unit_invalid";

    /** The refusal of a machine-level placing or removal while no project is enrolled. */
    public static final String NO_PROJECT_TO_COMPOSE = "no_project_to_compose";

    /** The refusal of a placing over a unit whose digest changed meanwhile. */
    public static final String CONFLICT = "conflict";

    /**
     * The operation of a placing or a removal.
     *
     * @since 0.1
     */
    public enum Operation {

        /** Place the unit's text at the level. */
        PLACE,

        /** Remove the unit at the level. */
        REMOVE
    }

    /**
     * The accepted file change the caller applies, or {@link #apply(Request)} applies at machine level.
     *
     * @param file      the confined target path
     * @param operation the operation
     * @param text      the text to write for a placing; {@code null} for a removal
     * @since 0.1
     */
    public record Change(Path file, Operation operation, @Nullable String text) {

        /** @throws NullPointerException if the file or operation is {@code null} */
        public Change {
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(operation, "operation");
        }
    }

    /**
     * The decision of a placing or a removal: accepted with its file change, or refused with its code and findings.
     *
     * @since 0.1
     */
    public sealed interface Decision permits Accepted, Refused {
    }

    /**
     * The placing or removal was accepted and is ready to write.
     *
     * @param change the file change to make
     * @since 0.1
     */
    public record Accepted(Change change) implements Decision {

        /** @throws NullPointerException if the change is {@code null} */
        public Accepted {
            Objects.requireNonNull(change, "change");
        }
    }

    /**
     * The placing or removal was refused before anything was written.
     *
     * @param code     the refusal code
     * @param message  what was refused
     * @param findings the findings of a validation refusal; empty for the other refusals
     * @since 0.1
     */
    public record Refused(String code, String message, List<Finding> findings) implements Decision {

        /** @throws NullPointerException if a required component is {@code null} */
        public Refused {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(message, "message");
            findings = List.copyOf(findings);
        }
    }

    /**
     * One placing or removal request.
     *
     * @param level              the target level, {@link UnitResolver.Level#MACHINE} or
     *                           {@link UnitResolver.Level#PROJECT}
     * @param operation          the operation
     * @param kind               the kind of named unit
     * @param name               the unit name
     * @param text               the candidate text for a placing; {@code null} for a removal
     * @param expectedDigest     the digest of the unit it replaces, or {@code null} when it replaces none
     * @param machineBase        the runtime base directory {@code <PM_MCP_BASE>}
     * @param projectRoot        the project root
     * @param compiledRecipeKeys the keys of the built-in and domain recipes
     * @param context            the verification context with the registries and compiled units
     * @param defaultRoster      the default finalize step descriptors
     * @param verificationSteps  the Phase 5 verification steps
     * @param finalizeSteps      the Phase 6 finalize steps
     * @param project            the project environment for a project-level request; {@code null} for a machine one
     * @param machineResolver    the machine-level resolver for a machine request; {@code null} for a project one
     * @param enrolledProjects   the enrolled project environments; empty for a project request
     * @since 0.1
     */
    @Builder
    public record Request(UnitResolver.Level level, Operation operation, UnitNames.Kind kind, String name,
    @Nullable String text, @Nullable String expectedDigest, Path machineBase, Path projectRoot,
    Collection<String> compiledRecipeKeys, VerificationContext context, List<FinalizeStepDescriptor> defaultRoster,
    List<String> verificationSteps, List<CompositionRequest.Step> finalizeSteps,
    @Nullable Environment project, @Nullable UnitResolver machineResolver,
    List<Environment> enrolledProjects) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Request {
            Objects.requireNonNull(level, "level");
            Objects.requireNonNull(operation, "operation");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(machineBase, "machineBase");
            Objects.requireNonNull(projectRoot, "projectRoot");
            compiledRecipeKeys = List.copyOf(compiledRecipeKeys);
            Objects.requireNonNull(context, "context");
            defaultRoster = List.copyOf(defaultRoster);
            verificationSteps = List.copyOf(verificationSteps);
            finalizeSteps = List.copyOf(finalizeSteps);
            enrolledProjects = List.copyOf(enrolledProjects);
            if (level == UnitResolver.Level.COMPILED) {
                throw new IllegalArgumentException("the compiled level holds no unit target");
            }
            if (level == UnitResolver.Level.PROJECT && project == null) {
                throw new NullPointerException("project environment");
            }
            if (level == UnitResolver.Level.MACHINE && machineResolver == null) {
                throw new NullPointerException("machine resolver");
            }
            if (operation == Operation.PLACE && text == null) {
                throw new NullPointerException("text");
            }
        }
    }

    /**
     * Decides a placing or a removal as a value: the accepted file change or the refusal, without writing anything.
     *
     * @param request the request
     * @return the decision
     * @throws NullPointerException if the request is {@code null}
     */
    public static Decision decide(Request request) {
        Objects.requireNonNull(request, "request");
        var confined = UnitNames.confine(request.level(), request.kind(), request.name(), request.machineBase(),
                request.projectRoot(), request.compiledRecipeKeys());
        if (confined instanceof UnitNames.Refused(var code, var detail)) {
            return new Refused(code, detail, List.of());
        }
        var file = ((UnitNames.Accepted) confined).file();
        if (request.level() == UnitResolver.Level.MACHINE && request.enrolledProjects().isEmpty()) {
            return new Refused(NO_PROJECT_TO_COMPOSE,
                    "no project is enrolled to compose the machine unit against", List.of());
        }
        var conflict = conflict(request);
        if (conflict.isPresent()) {
            return new Refused(CONFLICT, conflict.get(), List.of());
        }
        if (request.operation() == Operation.PLACE) {
            var findings = validatePlacement(request);
            if (!findings.isEmpty()) {
                return new Refused(UNIT_INVALID, "the unit '%s' fails validation".formatted(request.name()), findings);
            }
            return new Accepted(new Change(file, Operation.PLACE, request.text()));
        }
        var findings = validateRemoval(request);
        if (!findings.isEmpty()) {
            return new Refused(UNIT_INVALID, "the unit of the next level fails validation", findings);
        }
        return new Accepted(new Change(file, Operation.REMOVE, null));
    }

    /**
     * Decides and applies a placing or a removal: an accepted machine-level change is written through the confined
     * path of {@link UnitNames}; a project-level file change is returned for {@link ProjectUnitLanding} to land;
     * every refusal writes nothing.
     *
     * @param request the request
     * @return the decision; a machine write failure is the refused {@code unit_store_io_failed}
     * @throws NullPointerException if the request is {@code null}
     */
    public static Decision apply(Request request) {
        var decision = decide(request);
        if (!(decision instanceof Accepted accepted) || request.level() == UnitResolver.Level.PROJECT) {
            return decision;
        }
        var outcome = request.operation() == Operation.PLACE
                ? UnitNames.place(request.level(), request.kind(), request.name(), Objects.requireNonNull(
                        accepted.change().text()), request.machineBase(), request.projectRoot(),
                request.compiledRecipeKeys())
                : UnitNames.remove(request.level(), request.kind(), request.name(), request.machineBase(),
                request.projectRoot(), request.compiledRecipeKeys());
        if (outcome instanceof UnitNames.Refused(var code, var detail)) {
            return new Refused(code, detail, List.of());
        }
        return accepted;
    }

    private static Optional<String> conflict(Request request) {
        Optional<UnitResolver.Resolved> existing = existingUnit(request);
        var expected = request.expectedDigest();
        if (existing.isPresent()) {
            if (expected == null || !expected.equals(existing.get().digest())) {
                return Optional.of("the unit '%s' changed meanwhile: expected digest %s, found %s"
                        .formatted(request.name(), expected, existing.get().digest()));
            }
            return Optional.empty();
        }
        if (expected != null || request.operation() == Operation.REMOVE) {
            return Optional.of("the unit '%s' it replaces is no longer present".formatted(request.name()));
        }
        return Optional.empty();
    }

    private static Optional<UnitResolver.Resolved> existingUnit(Request request) {
        var resolver = request.level() == UnitResolver.Level.PROJECT ? request.project().resolver()
                : request.machineResolver();
        var level = request.level() == UnitResolver.Level.PROJECT ? UnitResolver.Level.PROJECT
                : UnitResolver.Level.MACHINE;
        return Optional.ofNullable(resolver.resolvedAt(level).get(request.name()));
    }

    private static List<Finding> validatePlacement(Request request) {
        var findings = new ArrayList<Finding>();
        var origin = request.level() == UnitResolver.Level.PROJECT ? UnitOrigin.PROJECT : UnitOrigin.MACHINE;
        var result = UnitValidation.validate(UnitValidation.Request.builder().kind(request.kind())
                .name(request.name()).text(request.text()).origin(origin).target(target(request)).context(
                request.context()).defaultRoster(request.defaultRoster()).verificationSteps(
                request.verificationSteps()).finalizeSteps(request.finalizeSteps()).build());
        findings.addAll(result.findings());
        if (result.unit() != null && !result.unit().id().equals(request.name())) {
            findings.add(new Finding(UnitNames.UNIT_NAME_INVALID, result.unit().location().line(),
                    result.unit().location().column(), "the unit declares the identifier '%s', not '%s'"
                    .formatted(result.unit().id(), request.name()), null));
        }
        return List.copyOf(findings);
    }

    private static UnitValidation.Target target(Request request) {
        return request.level() == UnitResolver.Level.PROJECT ? new ProjectTarget(request.project())
                : new MachineTarget(Objects.requireNonNull(request.machineResolver()), request.enrolledProjects());
    }

    private static List<Finding> validateRemoval(Request request) {
        if (request.level() == UnitResolver.Level.PROJECT) {
            return validateProjectRemoval(request);
        }
        return validateMachineRemoval(request);
    }

    private static List<Finding> validateProjectRemoval(Request request) {
        var environment = Objects.requireNonNull(request.project());
        var next = nextUnit(environment.resolver(), request.name());
        if (next.isEmpty()) {
            return List.of();
        }
        var withoutProject = withoutLevel(environment, request.name(), UnitResolver.Level.PROJECT);
        var origin = next.get().level() == UnitResolver.Level.MACHINE ? UnitOrigin.MACHINE : UnitOrigin.DEFAULT;
        return validateNext(withoutProject, next.get().unit(), origin, request);
    }

    private static List<Finding> validateMachineRemoval(Request request) {
        var machineResolver = Objects.requireNonNull(request.machineResolver());
        var next = Optional.ofNullable(machineResolver.resolvedAt(UnitResolver.Level.COMPILED).get(request.name()))
                .map(UnitResolver.Resolved::unit);
        if (next.isEmpty()) {
            return List.of();
        }
        var findings = new ArrayList<Finding>();
        for (var environment : request.enrolledProjects()) {
            if (environment.resolver().resolvedAt(UnitResolver.Level.PROJECT).containsKey(request.name())) {
                continue;
            }
            var withoutMachine = withoutLevel(environment, request.name(), UnitResolver.Level.MACHINE);
            var projectFindings = validateNext(withoutMachine, next.get(), UnitOrigin.DEFAULT, request).stream()
                    .map(finding -> new Finding(finding.rule(), finding.line(), finding.column(),
                            finding.message(), finding.projectId() == null ? environment.projectId()
                                    : finding.projectId()))
                    .toList();
            findings.addAll(projectFindings);
        }
        return List.copyOf(findings);
    }

    private static Optional<NextUnit> nextUnit(UnitResolver resolver, String name) {
        var machine = resolver.resolvedAt(UnitResolver.Level.MACHINE).get(name);
        if (machine != null) {
            return Optional.of(new NextUnit(machine.unit(), UnitResolver.Level.MACHINE));
        }
        var compiled = resolver.resolvedAt(UnitResolver.Level.COMPILED).get(name);
        if (compiled != null) {
            return Optional.of(new NextUnit(compiled.unit(), UnitResolver.Level.COMPILED));
        }
        return Optional.empty();
    }

    private record NextUnit(WorkflowDefinition unit, UnitResolver.Level level) {
    }

    private static List<Finding> validateNext(Environment environment, WorkflowDefinition next, UnitOrigin origin,
            Request request) {
        var result = UnitValidation.validateWithinTheCap(UnitValidation.Request.builder().kind(request.kind())
                .name(request.name()).text(WorkflowPrinter.print(next)).origin(origin)
                .target(new ProjectTarget(environment)).context(request.context())
                .defaultRoster(request.defaultRoster()).verificationSteps(request.verificationSteps())
                .finalizeSteps(request.finalizeSteps()).build());
        return result.findings();
    }

    private static Environment withoutLevel(Environment environment, String name, UnitResolver.Level level) {
        var compiled = levelDefinitions(environment.resolver(), UnitResolver.Level.COMPILED);
        var machine = levelDefinitions(environment.resolver(), UnitResolver.Level.MACHINE);
        var project = levelDefinitions(environment.resolver(), UnitResolver.Level.PROJECT);
        switch (level) {
            case COMPILED -> compiled.remove(name);
            case MACHINE -> machine.remove(name);
            case PROJECT -> project.remove(name);
        }
        var resolver = switch (UnitResolver.of(compiled, UnitLoadResult.verified(machine),
                UnitLoadResult.verified(project))) {
            case UnitResolver.Accepted(var resolved) -> resolved;
            case UnitResolver.Refused refused -> throw new IllegalStateException(
                    "the levels refuse after removing '%s': %s".formatted(name, refused.level()));
        };
        return Environment.builder().projectId(environment.projectId()).resolver(resolver)
                .roles(environment.roles()).skills(environment.skills()).facts(environment.facts())
                .configHash(environment.configHash()).providersDigest(environment.providersDigest()).build();
    }

    private static Map<String, WorkflowDefinition> levelDefinitions(UnitResolver resolver,
            UnitResolver.Level level) {
        var definitions = new LinkedHashMap<String, WorkflowDefinition>();
        resolver.resolvedAt(level).forEach((id, resolved) -> definitions.put(id, resolved.unit()));
        return definitions;
    }
}
