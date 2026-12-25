/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import de.planmarshall.core.domain.GlobPattern;

/**
 * Derives the labels of a deliverable (PM-SKILL-6): what the files decide is computed, and the role {@code outline} only
 * adds.
 * <p>
 * The ecosystems are those of the module record; the technologies are those detected on the module, narrowed by the
 * changed files, and the one each changed file is attributed to, with its ecosystem. A file a path claim gives to another
 * module brings that module's ecosystems. The concerns are those the technologies and their parents imply. Nothing of an
 * ecosystem the machine does not hold becomes a label; the ecosystem is named as left out.
 * <p>
 * A detected technology with file globs is a label only where a changed file shows it: the file matches the globs, and
 * neither another technology's narrower glob nor another module's path claim takes it. Where the technology's own claim
 * is one of those that tie, or the deliverable's own module claims the file, the detection stands. A technology without globs of its own is
 * narrowed by those of its nearest parent that has some, so {@code sveltekit} goes with {@code *.svelte}; one without
 * any is always a label.
 *
 * @param attributor        the file attribution over the vocabulary and the Axis-D path claims
 * @param machineEcosystems the ecosystems the operator chose for the machine; {@code general} is added
 * @param modules           the kit facts of the project's modules, for the files a path claim gives to one of them
 * @since 0.1
 */
public record DeliverableLabeller(FileAttributor attributor, Set<String> machineEcosystems,
List<ModuleKit> modules) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public DeliverableLabeller {
        Objects.requireNonNull(attributor, "attributor");
        var chosen = new TreeSet<>(Objects.requireNonNull(machineEcosystems, "machineEcosystems"));
        chosen.add(KitVocabulary.GENERAL);
        machineEcosystems = Collections.unmodifiableSet(chosen);
        modules = List.copyOf(Objects.requireNonNull(modules, "modules"));
    }

    /**
     * @param module the kit facts of a deliverable's module
     * @return the labels the role {@code outline} may add to a deliverable of the module
     */
    public LabelChoices choices(ModuleKit module) {
        var vocabulary = attributor.vocabulary();
        var ecosystems = new TreeSet<>(Objects.requireNonNull(module, "module").ecosystems());
        ecosystems.add(KitVocabulary.GENERAL);
        var technologies = new TreeSet<String>();
        ecosystems.stream().filter(this::held).map(vocabulary::technologiesOfEcosystem).forEach(technologies::addAll);
        return new LabelChoices(vocabulary.concerns(), technologies);
    }

    /**
     * @param scope     the deliverable with its module, build files and changed files
     * @param additions the labels the role {@code outline} adds; none of them removes or replaces a derived label
     * @return the labels with their sources, and a finding for every added technology the files neither show nor could
     *         introduce
     * @throws IllegalArgumentException if an addition is none of the module's {@link #choices(ModuleKit)}
     */
    public DeliverableLabels label(DeliverableScope scope, Collection<AddedLabel> additions) {
        Objects.requireNonNull(scope, "scope");
        requireChoices(scope.module(), Objects.requireNonNull(additions, "additions"));
        var derivation = new Derivation(new LinkedHashSet<>(), new TreeSet<>());
        addModuleLabels(scope, derivation);
        addFileLabels(scope, derivation);
        var findings = introductions(scope, additions, derivation.technologies());
        additions.forEach(addition -> derivation.add(addition.axis(), addition.label(),
                new LabelSource.AddedByOutline(addition.reason())));
        addImpliedConcerns(derivation);
        return DeliverableLabels.builder().deliverable(scope.deliverable()).labels(derivation.ordered())
                .leftOutEcosystems(derivation.leftOut()).findings(findings).build();
    }

    private void requireChoices(ModuleKit module, Collection<AddedLabel> additions) {
        var choices = choices(module);
        for (var addition : additions) {
            if (!choices.admits(addition)) {
                throw new IllegalArgumentException("'%s' is no '%s' label the role 'outline' may add in the module '%s'"
                        .formatted(addition.label(), addition.axis().wire(), module.moduleId()));
            }
        }
    }

    private void addModuleLabels(DeliverableScope scope, Derivation derivation) {
        var module = scope.module();
        var ofModule = new LabelSource.ModuleRecord(module.moduleId());
        module.ecosystems().forEach(ecosystem -> addEcosystem(ecosystem, ofModule, derivation));
        var attributions = scope.changedFiles().stream().map(attributor::attribute).toList();
        new TreeMap<>(module.technologies()).forEach((name, evidence) -> attributor.vocabulary().technology(name)
                .filter(technology -> holdsOrLeavesOut(technology.ecosystem(), derivation))
                .filter(technology -> shown(technology, module.moduleId(), attributions))
                .ifPresent(technology -> derivation.add(KitAxis.TECHNOLOGY, technology.name(),
                        new LabelSource.Detected(module.moduleId(), evidence))));
    }

    private void addFileLabels(DeliverableScope scope, Derivation derivation) {
        for (var path : scope.changedFiles()) {
            var file = new LabelSource.ChangedFile(path);
            var attribution = attributor.attribute(path);
            attribution.ecosystemValue().filter(ecosystem -> addEcosystem(ecosystem, file, derivation))
                    .flatMap(_ -> attribution.technologyValue())
                    .ifPresent(technology -> derivation.add(KitAxis.TECHNOLOGY, technology, file));
            attribution.moduleValue().filter(module -> !module.equals(scope.module().moduleId()))
                    .flatMap(this::module)
                    .ifPresent(module -> module.ecosystems()
                            .forEach(ecosystem -> addEcosystem(ecosystem, file, derivation)));
        }
    }

    private Optional<ModuleKit> module(String moduleId) {
        return modules.stream().filter(module -> module.moduleId().equals(moduleId)).findFirst();
    }

    private void addImpliedConcerns(Derivation derivation) {
        var vocabulary = attributor.vocabulary();
        for (var name : derivation.technologies()) {
            for (var technology : withParents(name)) {
                vocabulary.impliedConcerns(technology).forEach(concern -> derivation.add(KitAxis.CONCERN, concern,
                        new LabelSource.ImpliedBy(technology)));
            }
        }
    }

    private List<String> withParents(String technology) {
        var line = new ArrayList<String>();
        for (var next = Optional.of(technology); next.isPresent(); next = attributor.vocabulary().parentOf(next.get())) {
            line.add(next.get());
        }
        return line;
    }

    private List<KitFinding> introductions(DeliverableScope scope, Collection<AddedLabel> additions,
            Set<String> derived) {
        var held = derived.stream().map(this::withParents).flatMap(List::stream).collect(Collectors.toSet());
        return additions.stream().filter(addition -> addition.axis() == KitAxis.TECHNOLOGY)
                .map(AddedLabel::label).distinct().sorted()
                .filter(technology -> !held.contains(technology) && !introducible(technology, scope))
                .<KitFinding>map(technology -> new KitFinding.IntroductionWithoutFile(scope.deliverable(), technology))
                .toList();
    }

    private boolean introducible(String technology, DeliverableScope scope) {
        var globs = attributor.vocabulary().technology(technology).orElseThrow().fileGlobs();
        return scope.changedFiles().stream()
                .anyMatch(path -> scope.buildFiles().contains(path) || matches(globs, path));
    }

    private boolean shown(KitTechnology technology, String moduleId, List<FileAttribution> attributions) {
        return withParents(technology.name()).stream()
                .map(name -> attributor.vocabulary().technology(name).orElseThrow())
                .filter(candidate -> !candidate.fileGlobs().isEmpty()).findFirst()
                .map(owner -> attributions.stream().anyMatch(file -> shows(owner, moduleId, file))).orElse(true);
    }

    private static boolean shows(KitTechnology technology, String moduleId, FileAttribution file) {
        return matches(technology.fileGlobs(), file.path())
                && (file.technologyValue().filter(technology.name()::equals).isPresent()
                        || file.moduleValue().filter(moduleId::equals).isPresent()
                        || file.contenders().contains(technology.name()));
    }

    private static boolean matches(Collection<String> globs, String path) {
        return globs.stream().anyMatch(glob -> GlobPattern.detection(glob, path));
    }

    private boolean held(String ecosystem) {
        return machineEcosystems.contains(ecosystem) && attributor.vocabulary().ecosystems().contains(ecosystem);
    }

    private boolean holdsOrLeavesOut(String ecosystem, Derivation derivation) {
        if (held(ecosystem)) {
            return true;
        }
        derivation.leftOut().add(ecosystem);
        return false;
    }

    private boolean addEcosystem(String ecosystem, LabelSource source, Derivation derivation) {
        var holds = holdsOrLeavesOut(ecosystem, derivation);
        if (holds) {
            derivation.add(KitAxis.ECOSYSTEM, ecosystem, source);
        }
        return holds;
    }

    /** The labels gathered so far, and the ecosystems the machine does not hold. */
    private record Derivation(Set<SourcedLabel> labels, Set<String> leftOut) {

        void add(KitAxis axis, String label, LabelSource source) {
            labels.add(new SourcedLabel(axis, label, source));
        }

        Set<String> technologies() {
            var technologies = new TreeSet<String>();
            labels.stream().filter(label -> label.axis() == KitAxis.TECHNOLOGY).map(SourcedLabel::label)
                    .forEach(technologies::add);
            return technologies;
        }

        /** Every step gathers the sources of one label in a fixed order, which this stable sort keeps. */
        List<SourcedLabel> ordered() {
            return labels.stream().sorted(Comparator.comparing(SourcedLabel::axis).thenComparing(SourcedLabel::label))
                    .toList();
        }
    }
}
