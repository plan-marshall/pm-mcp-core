/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.architecture.DerivationMerge;
import de.planmarshall.core.architecture.EnrichmentFile;
import de.planmarshall.core.architecture.PathAttributionMerge;
import de.planmarshall.core.domain.ActivatableProfile;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.DomainCatalog;
import de.planmarshall.core.domain.EdgeDerivationAxis;
import de.planmarshall.core.domain.ProfileSkills;
import de.planmarshall.core.role.corpus.JsonValue;

/**
 * The read-only computations behind the {@code pm://architecture/*} resources (Domain Extensions § Architecture Query
 * Resources): the overview, one module's facts, the tier-0 file inventory, {@code which-module}, the merged graph and
 * module neighbours, file-level neighbours, the impact closure and the drift report.
 * <p>
 * Every answer is a {@link QueryResult} that names the provenance of its facts and keeps the specified zero-result and
 * error semantics: an empty result only for a population actually examined, {@link QueryResult.Indeterminate}
 * otherwise, and a read of a project that is not enrolled is refused with the closed outcome
 * {@link QueryResult.Refused#PROJECT_NOT_ENROLLED}. The resource routing, the URI parsing and the TOON encoding of the
 * URIs are owed to the assembly and are not part of this class.
 * <p>
 * Every path of a request, of the module facts and of the file listing has one base, the project root. The Javadoc of
 * this package calls such a path repository-relative, which it is where the project is the repository; for a project
 * root below a repository's root the caller hands over, and asks with, paths relative to the project root.
 *
 * @since 0.1
 */
public final class ArchitectureQueries {

    /** The port the assembly answers for the enrolment check; a read of an unenrolled project is refused. */
    @FunctionalInterface
    public interface EnrolmentCheck {

        /** @return whether the project is enrolled */
        boolean isEnrolled();
    }

    /**
     * The inputs of one query service: the discovered modules, the merged graph, the owning-module lookup, the build
     * map, the file listing seam, the domain catalogue, the structural snapshot value and the enrolment port.
     *
     * @param projectRoot        the confined project root, read for the persisted enrichment files and for the files
     *                           the domain rules ask for; the lookup of those files takes it as the canonical root
     *                           the caller's confinement approved and does not resolve it, so through a root that
     *                           is no canonical path no file meets a rule
     * @param modules            the discovered module facts
     * @param derivation         the merged Axis-C graph and its resolver status reports
     * @param owningModule       the owning-module lookup over the module roots and the surviving path claims
     * @param buildMapReading    the fail-closed read of the build map
     * @param fileInventorySource the tracked and ignored paths behind the file-inventory seam, relative to the
     *                           project root as the module paths are
     * @param domainCatalog      the validated domain descriptors
     * @param snapshotValue      the {@code module_discovery} fact value the drift report compares against
     * @param enrolment          the enrolment port
     * @param widenedDomains     the build-map domains whose discovery job could not run; empty when none
     * @param validatingVerbs    the validating verbs per build-map domain; empty when none
     * @since 0.1
     */
    @Builder
    public record Inputs(Path projectRoot, List<DiscoveredModuleFacts> modules,
    DerivationMerge.DerivationMergeResult derivation, OwningModule owningModule,
    BuildMapReader.Reading buildMapReading, FileInventorySource fileInventorySource,
    DomainCatalog domainCatalog, JsonValue snapshotValue, EnrolmentCheck enrolment,
    @Nullable Set<String> widenedDomains, @Nullable Map<String, List<String>> validatingVerbs) {

        /**
         * @throws NullPointerException if a required input is {@code null}
         */
        public Inputs {
            Objects.requireNonNull(projectRoot);
            modules = List.copyOf(Objects.requireNonNull(modules));
            Objects.requireNonNull(derivation);
            Objects.requireNonNull(owningModule);
            Objects.requireNonNull(buildMapReading);
            Objects.requireNonNull(fileInventorySource);
            Objects.requireNonNull(domainCatalog);
            Objects.requireNonNull(snapshotValue);
            Objects.requireNonNull(enrolment);
            widenedDomains = widenedDomains == null ? Set.of() : Set.copyOf(widenedDomains);
            var verbs = new TreeMap<String, List<String>>();
            if (validatingVerbs != null) {
                validatingVerbs.forEach((domain, values) -> verbs.put(Objects.requireNonNull(domain),
                        List.copyOf(Objects.requireNonNull(values))));
            }
            validatingVerbs = Collections.unmodifiableMap(verbs);
        }
    }

    /**
     * The project-wide module inventory (Domain Extensions § Architecture Query Resources, {@code overview}).
     *
     * @param modules                 the discovered modules, ordered by module id
     * @param activeDomains           the active domain ids, ordered
     * @param resolverStatusReports   the Axis-C resolver status reports
     * @param enrichment              the enrichment completion status
     * @since 0.1
     */
    @Builder
    public record Overview(List<ModuleSummary> modules, List<String> activeDomains,
    List<DerivationMerge.ResolverStatusReport> resolverStatusReports, EnrichmentSummary enrichment) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Overview {
            modules = List.copyOf(Objects.requireNonNull(modules));
            activeDomains = List.copyOf(Objects.requireNonNull(activeDomains));
            resolverStatusReports = List.copyOf(Objects.requireNonNull(resolverStatusReports));
            Objects.requireNonNull(enrichment);
        }
    }

    /**
     * One module of the overview inventory.
     *
     * @param moduleId     the module id
     * @param path         the repository-relative module path
     * @param buildSystems the build systems discovery attributes to the module
     * @since 0.1
     */
    public record ModuleSummary(String moduleId, String path, Set<String> buildSystems) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public ModuleSummary {
            Objects.requireNonNull(moduleId);
            Objects.requireNonNull(path);
            buildSystems = Collections.unmodifiableSortedSet(new TreeSet<>(Objects.requireNonNull(buildSystems)));
        }
    }

    /**
     * The enrichment completion status of the overview: how many modules carry a persisted enrichment, how many are
     * unenriched and which enrichment files were refused.
     *
     * @param enriched     the modules with a readable persisted enrichment
     * @param unenriched   the modules without an enrichment file
     * @param refused      the modules whose enrichment file was refused
     * @param refusedFiles the refused files, each naming its module
     * @since 0.1
     */
    @Builder
    public record EnrichmentSummary(int enriched, int unenriched, int refused, List<String> refusedFiles) {

        /**
         * @throws NullPointerException     if the refused files are {@code null}
         * @throws IllegalArgumentException if a count is negative
         */
        public EnrichmentSummary {
            if (enriched < 0 || unenriched < 0 || refused < 0) {
                throw new IllegalArgumentException("An enrichment count is not negative");
            }
            refusedFiles = List.copyOf(new TreeSet<>(Objects.requireNonNull(refusedFiles)));
        }
    }

    /**
     * The facts of one module with its profiles, its resolved {@code skill://} URIs and its persisted enrichment read
     * as an opaque input (Domain Extensions § Architecture Query Resources, {@code modules/{module_id}}).
     *
     * @param facts             the discovered facts of the module
     * @param profiles          the activated profiles per applicable domain
     * @param skillUris         the resolved {@code skill://} URIs, sorted and distinct
     * @param enrichment        the persisted enrichment document, or {@code null} when none is present or valid
     * @param enrichmentRefusal the refusal of the persisted enrichment file naming the file and the rule, or
     *                          {@code null} when the file is absent or valid
     * @since 0.1
     */
    @Builder
    public record ModuleAnswer(DiscoveredModuleFacts facts, Map<String, List<String>> profiles,
    List<String> skillUris, @Nullable JsonValue enrichment,
    EnrichmentFile.@Nullable Refusal enrichmentRefusal) {

        /**
         * @throws NullPointerException if the facts, profiles or skill URIs are {@code null}
         */
        public ModuleAnswer {
            Objects.requireNonNull(facts);
            var confirmed = new TreeMap<String, List<String>>();
            Objects.requireNonNull(profiles).forEach((domain, values) -> confirmed.put(Objects.requireNonNull(domain),
                    List.copyOf(Objects.requireNonNull(values))));
            profiles = Collections.unmodifiableMap(confirmed);
            skillUris = List.copyOf(Objects.requireNonNull(skillUris));
        }
    }

    /**
     * The answer of the {@code which-module} query (Domain Extensions § Architecture Query Resources,
     * {@code files?path=}): the owning module and the matching build-map route.
     *
     * @param path             the repository-relative path as the query received it
     * @param moduleId         the owning module id
     * @param buildMapClaim    the build-map route that claims the path, or {@code null} when none does or the map was
     *                         refused
     * @param buildMapRefusal  the refusal of the build-map read, or {@code null} when the map was read
     * @since 0.1
     */
    @Builder
    public record WhichModule(String path, String moduleId, RoutePrecedence.@Nullable Claim buildMapClaim,
    @Nullable BuildMapRefusal buildMapRefusal) {

        /**
         * @throws NullPointerException if the path or the module id is {@code null}
         */
        public WhichModule {
            Objects.requireNonNull(path);
            Objects.requireNonNull(moduleId);
        }
    }

    /**
     * The reason stated when a query needs the file listing, its tracked or its ignored paths, and the source marks
     * it incomplete or unavailable; it carries the cause with the closed reason identifier.
     */
    public static final String FILE_LISTING_INCOMPLETE_REASON =
            "file_listing_incomplete: the tracked file listing is incomplete or unavailable";

    /** The refusal code of an impact request that names no module. */
    public static final String EMPTY_IMPACT_REQUEST = "empty_impact_request";

    private static final String MODULE_DISCOVERY = "module_discovery";

    private static final String FILE_LISTING = "file_listing";

    private static final String DERIVATION_MERGE = "derivation_merge";

    private static final String PATH_ATTRIBUTION_MERGE = "path_attribution_merge";

    private static final String MODULE_ROOTS = "module_roots";

    private static final String DOMAIN_CATALOG = "domain_catalog";

    private static final String BUILD_MAP = "build_map";

    private static final String RESOLVER_STATUS = "resolver_status";

    private static final String MODULES_FACT = "modules";

    private static final String OWNER_FACT = "owner";

    private static final String EDGES_FACT = "edges";

    private static final String ENRICHMENT_FILES = "enrichment_files";

    private final Inputs inputs;
    private final ModuleGraph moduleGraph;
    private final Supplier<List<EdgeDerivationAxis>> resolverSource;
    private final Set<String> askedFiles;

    /**
     * @param inputs the service inputs
     * @throws NullPointerException if the inputs are {@code null}
     */
    public ArchitectureQueries(Inputs inputs) {
        this(inputs, EdgeDerivationAxis::all);
    }

    ArchitectureQueries(Inputs inputs, Supplier<List<EdgeDerivationAxis>> resolverSource) {
        this.inputs = Objects.requireNonNull(inputs);
        this.resolverSource = Objects.requireNonNull(resolverSource, "resolverSource");
        this.moduleGraph = ModuleGraph.of(inputs.modules(), inputs.derivation());
        this.askedFiles = inputs.domainCatalog().askedFiles();
    }

    /**
     * Answers the merged Axis-C dependency graph with its topological layers.
     *
     * @return the graph, the indeterminate answer over an empty graph of two or more modules, or the refusal of an
     *         unenrolled project
     */
    public QueryResult<ModuleGraph.GraphView> graph() {
        if (!enrolled()) {
            return notEnrolled();
        }
        if (!moduleGraph.isEmptyOverMultipleModules()
                && !ModuleGraph.allEdgesKnown(inputs.modules(), inputs.derivation().resolverReports(),
                resolverSource)) {
            return new QueryResult.Indeterminate<>(ModuleGraph.GRAPH_EDGES_UNKNOWN_REASON,
                    provenance(EDGES_FACT, DERIVATION_MERGE, RESOLVER_STATUS, DERIVATION_MERGE,
                            MODULES_FACT, MODULE_DISCOVERY),
                    moduleGraph.resolverReports());
        }
        return moduleGraph.graph();
    }

    /**
     * Answers the direct upstream dependencies and downstream consumers of one module with resolver provenance.
     *
     * @param moduleId the module id
     * @return the neighbours, the closed not-found outcome, the indeterminate answer, or the refusal of an unenrolled
     *         project
     */
    public QueryResult<ModuleGraph.NeighboursView> neighbours(String moduleId) {
        Objects.requireNonNull(moduleId);
        if (!enrolled()) {
            return notEnrolled();
        }
        var module = inputs.modules().stream().filter(candidate -> candidate.moduleId().equals(moduleId))
                .findFirst();
        if (module.isPresent() && !moduleGraph.isEmptyOverMultipleModules()
                && !ModuleGraph.edgesKnownFor(module.get(), inputs.derivation().resolverReports(),
                resolverSource.get())) {
            return new QueryResult.Indeterminate<>(ModuleGraph.GRAPH_EDGES_UNKNOWN_REASON,
                    provenance(EDGES_FACT, DERIVATION_MERGE, RESOLVER_STATUS, DERIVATION_MERGE,
                            MODULES_FACT, MODULE_DISCOVERY),
                    moduleGraph.resolverReports());
        }
        return moduleGraph.neighbours(moduleId);
    }

    /**
     * Answers the project-wide overview: module inventory, active domains, resolver status reports and enrichment
     * completion status. A domain rule on a file is answered from the module's directory ({@link ModuleFiles}), with
     * the ignored paths of the file listing.
     *
     * @return the overview, the indeterminate answer where a domain rule asks for a file and the file listing is not
     *         complete, or the refusal of a read of an unenrolled project
     */
    public QueryResult<Overview> overview() {
        if (!enrolled()) {
            return notEnrolled();
        }
        if (fileRulesUnanswerable()) {
            return listingIncomplete();
        }
        var summaries = inputs.modules().stream()
                .sorted((left, right) -> left.moduleId().compareTo(right.moduleId()))
                .map(module -> new ModuleSummary(module.moduleId(), module.path(),
                        new TreeSet<>(module.buildSystems())))
                .toList();
        var activeDomains = activeDomains();
        var enrichment = new int[3];
        var refusedFiles = new ArrayList<String>();
        for (var module : inputs.modules()) {
            switch (EnrichmentFile.read(inputs.projectRoot(), module.moduleId(), module.path())) {
                case EnrichmentFile.Reading.Present _ -> enrichment[0]++;
                case EnrichmentFile.Reading.Absent _ -> enrichment[1]++;
                case EnrichmentFile.Reading.Refused(var refusal) -> {
                    enrichment[2]++;
                    refusedFiles.add(refusal.file());
                }
            }
        }
        var status = new EnrichmentSummary(enrichment[0], enrichment[1], enrichment[2], refusedFiles);
        return new QueryResult.Answered<>(
                new Overview(summaries, activeDomains, inputs.derivation().resolverReports(), status),
                provenance(MODULES_FACT, MODULE_DISCOVERY, "active_domains", DOMAIN_CATALOG,
                        RESOLVER_STATUS, DERIVATION_MERGE, "enrichment_status", ENRICHMENT_FILES));
    }

    /**
     * Answers the facts of one module with its profiles, its resolved {@code skill://} URIs and its persisted
     * enrichment. A domain rule on a file is answered from the module's directory ({@link ModuleFiles}), with the
     * ignored paths of the file listing; the answered facts are the stored ones and do not gain the file.
     *
     * @param moduleId the module id
     * @return the module answer, the closed not-found outcome, the indeterminate answer where a domain rule asks for a
     *         file and the file listing is not complete, or the refusal of an unenrolled project
     */
    public QueryResult<ModuleAnswer> module(String moduleId) {
        Objects.requireNonNull(moduleId);
        if (!enrolled()) {
            return notEnrolled();
        }
        var found = inputs.modules().stream().filter(module -> module.moduleId().equals(moduleId)).findFirst();
        if (found.isEmpty()) {
            return new QueryResult.NotFound<>(moduleId, provenance(MODULES_FACT, MODULE_DISCOVERY));
        }
        if (fileRulesUnanswerable()) {
            return listingIncomplete();
        }
        var module = found.get();
        var evaluated = withAskedFiles(List.of(module)).getFirst();
        var profiles = new TreeMap<String, List<String>>();
        var skillUris = new TreeSet<String>();
        for (var axis : inputs.domainCatalog().domains()) {
            var match = inputs.domainCatalog().applies(axis.domainId(), evaluated);
            if (!match.applicable()) {
                continue;
            }
            profiles.put(axis.domainId(), match.activatedProfiles().stream().map(ActivatableProfile::wire).sorted()
                    .toList());
            addSkills(skillUris, axis.coreProfile());
            for (var profile : match.activatedProfiles()) {
                addSkills(skillUris, inputs.domainCatalog().resolveProfile(axis.domainId(), profile, evaluated));
            }
        }
        JsonValue enrichment = null;
        EnrichmentFile.Refusal enrichmentRefusal = null;
        switch (EnrichmentFile.read(inputs.projectRoot(), module.moduleId(), module.path())) {
            case EnrichmentFile.Reading.Present(_, var document) -> enrichment = document;
            case EnrichmentFile.Reading.Absent _ -> {
                // an absent file is no refusal and carries no enrichment
            }
            case EnrichmentFile.Reading.Refused(var refusal) -> enrichmentRefusal = refusal;
        }
        var answer = ModuleAnswer.builder()
                .facts(module)
                .profiles(profiles)
                .skillUris(List.copyOf(skillUris))
                .enrichment(enrichment)
                .enrichmentRefusal(enrichmentRefusal)
                .build();
        return new QueryResult.Answered<>(answer,
                provenance("module_facts", MODULE_DISCOVERY, "profiles", DOMAIN_CATALOG,
                        "skill_uris", DOMAIN_CATALOG, "enrichment", "enrichment_file"));
    }

    /**
     * Answers the tier-0 file inventory of the working tree through the file-listing seam.
     *
     * @return the file inventory, or the refusal of a read of an unenrolled project
     */
    public QueryResult<FileInventory> files() {
        if (!enrolled()) {
            return notEnrolled();
        }
        return new QueryResult.Answered<>(FileInventory.of(inputs.fileInventorySource()),
                provenance("categories", FILE_LISTING, "coverage", FILE_LISTING));
    }

    /**
     * Answers the file-level neighbours of one repository-relative file: its paired test or production file, the
     * descriptor of its owning module and the modules adjacent to that module in the module graph.
     *
     * @param path the repository-relative file path
     * @return the neighbours, the closed unattributed outcome, the closed not-found outcome, or the refusal of an
     *         unenrolled project
     */
    public QueryResult<FileNeighbours> fileNeighbours(String path) {
        Objects.requireNonNull(path);
        if (!enrolled()) {
            return notEnrolled();
        }
        if (!inputs.fileInventorySource().complete()) {
            return listingIncomplete();
        }
        var owner = inputs.owningModule().owner(path);
        if (owner.isEmpty()) {
            return new QueryResult.Unattributed<>(path,
                    provenance(OWNER_FACT, PATH_ATTRIBUTION_MERGE, MODULE_ROOTS, MODULE_DISCOVERY));
        }
        var byId = modulesById();
        var module = byId.get(owner.get());
        if (module == null) {
            return new QueryResult.NotFound<>(owner.get(), provenance("owning_module", MODULE_DISCOVERY));
        }
        return FileNeighbours.resolve(path, module, moduleGraph, byId, inputs.derivation().resolverReports(),
                inputs.fileInventorySource().tracked());
    }

    /**
     * Answers the impact closure of the given modules and the verification set they derive (Domain Extensions §
     * Architecture Query Resources, {@code impact?modules={csv}}): the modules, their transitive reverse dependents,
     * every repository-wide test module and the {@code derive-verification} set.
     *
     * @param moduleIds the module ids to analyse
     * @return the impact closure, the refusal of an empty request, the closed not-found outcome for an unknown module
     *         id, the indeterminate answer over an empty graph of two or more modules, or the refusal of a read of an
     *         unenrolled project
     */
    public QueryResult<ImpactClosure> impact(List<String> moduleIds) {
        Objects.requireNonNull(moduleIds);
        var requested = new TreeSet<String>();
        for (var moduleId : moduleIds) {
            requested.add(Objects.requireNonNull(moduleId));
        }
        if (!enrolled()) {
            return notEnrolled();
        }
        if (requested.isEmpty()) {
            return new QueryResult.Refused<>(EMPTY_IMPACT_REQUEST, "the impact request names no module",
                    provenance(MODULES_FACT, MODULE_DISCOVERY));
        }
        var known = modulesById();
        for (var moduleId : requested) {
            if (!known.containsKey(moduleId)) {
                return new QueryResult.NotFound<>(moduleId, provenance(MODULES_FACT, MODULE_DISCOVERY));
            }
        }
        if (!inputs.fileInventorySource().complete()) {
            return listingIncomplete();
        }
        if (moduleGraph.isEmptyOverMultipleModules()) {
            return graphIndeterminate();
        }
        return impactOf(requested, null);
    }

    /**
     * Answers the impact closure of the plan footprint: the owning modules of the given paths, their transitive
     * reverse dependents, every repository-wide test module and the verification set derived over those paths.
     *
     * @param paths the repository-relative paths of the plan footprint
     * @return the impact closure, the indeterminate answer over an empty graph of two or more modules, or the
     *         refusal of a read of an unenrolled project
     */
    public QueryResult<ImpactClosure> impactFootprint(List<String> paths) {
        Objects.requireNonNull(paths);
        var footprint = new ArrayList<String>();
        for (var path : paths) {
            footprint.add(Objects.requireNonNull(path));
        }
        if (!enrolled()) {
            return notEnrolled();
        }
        if (!inputs.fileInventorySource().complete()) {
            return listingIncomplete();
        }
        var owners = new TreeSet<String>();
        for (var path : footprint) {
            inputs.owningModule().owner(path).ifPresent(owners::add);
        }
        if (moduleGraph.isEmptyOverMultipleModules()) {
            return graphIndeterminate();
        }
        return impactOf(owners, footprint);
    }

    /**
     * Answers the drift report of the current discovered modules against the structural snapshot value (Domain
     * Extensions § Architecture Query Resources, {@code drift}).
     *
     * @return the drift report, or the refusal of a read of an unenrolled project
     */
    public QueryResult<DriftReport> drift() {
        if (!enrolled()) {
            return notEnrolled();
        }
        return new QueryResult.Answered<>(DriftReport.compare(inputs.modules(), inputs.snapshotValue()),
                provenance("changed", MODULE_DISCOVERY, "indeterminate", MODULE_DISCOVERY));
    }

    private QueryResult<ImpactClosure> impactOf(Set<String> seeds, @Nullable List<String> footprint) {
        if (!ModuleGraph.allEdgesKnown(inputs.modules(), inputs.derivation().resolverReports(),
                resolverSource)) {
            return new QueryResult.Indeterminate<>(ModuleGraph.GRAPH_EDGES_UNKNOWN_REASON,
                    provenance(MODULES_FACT, MODULE_DISCOVERY, "reverse_dependents", DERIVATION_MERGE,
                            RESOLVER_STATUS, DERIVATION_MERGE),
                    moduleGraph.resolverReports());
        }
        var reverseDependents = new TreeSet<>(moduleGraph.transitiveReverseDependents(seeds));
        var tracked = inputs.fileInventorySource().tracked();
        var repositoryWide = ImpactClosure.repositoryWideTestModules(inputs.modules(), tracked,
                inputs.projectRoot(), inputs.owningModule());
        var closure = new TreeSet<>(seeds);
        closure.addAll(reverseDependents);
        closure.addAll(repositoryWide);
        var paths = footprint != null ? footprint
                : pathsOf(closure, inputs.owningModule(), tracked, inputs.modules());
        var outcome = DeriveVerification.derive(inputs.buildMapReading(), inputs.owningModule(), paths,
                inputs.widenedDomains(), inputs.validatingVerbs());
        var provenance = provenance(MODULES_FACT, MODULE_DISCOVERY, "reverse_dependents", DERIVATION_MERGE,
                "repository_wide_tests", FILE_LISTING, "repository_wide_override", ENRICHMENT_FILES,
                "verification_paths", FILE_LISTING, "verification", BUILD_MAP);
        return switch (outcome) {
            case DeriveVerification.Outcome.Derived(var plan) -> new QueryResult.Answered<>(ImpactClosure.builder()
                    .modules(List.copyOf(seeds))
                    .reverseDependents(List.copyOf(reverseDependents))
                    .repositoryWideTestModules(repositoryWide)
                    .closure(List.copyOf(closure))
                    .verification(plan)
                    .build(), provenance);
            case DeriveVerification.Outcome.Refused(var refusal) ->
                new QueryResult.Refused<>(refusal.code().wire(), refusal.diagnostic(), provenance);
        };
    }

    private static List<String> pathsOf(Set<String> modules, OwningModule owningModule, Set<String> trackedPaths,
            List<DiscoveredModuleFacts> discovered) {
        var paths = new TreeSet<String>();
        for (var module : discovered) {
            if (!modules.contains(module.moduleId())) {
                continue;
            }
            var prefix = ".".equals(module.path()) || module.path().isBlank() ? "" : module.path() + "/";
            for (var file : module.files()) {
                paths.add(PathAttributionMerge.normalizeSpelling(prefix + file));
            }
        }
        for (var tracked : trackedPaths) {
            var path = PathAttributionMerge.normalizeSpelling(tracked);
            var owner = owningModule.owner(path);
            if (owner.isPresent() && modules.contains(owner.get())) {
                paths.add(path);
            }
        }
        return List.copyOf(paths);
    }

    private static <T> QueryResult<T> listingIncomplete() {
        return QueryResult.Indeterminate.of(FILE_LISTING_INCOMPLETE_REASON,
                List.of(new QueryResult.Provenance(FILE_LISTING, FILE_LISTING)));
    }

    private QueryResult<ImpactClosure> graphIndeterminate() {
        return new QueryResult.Indeterminate<>(ModuleGraph.EMPTY_GRAPH_REASON,
                provenance(EDGES_FACT, DERIVATION_MERGE, RESOLVER_STATUS, DERIVATION_MERGE,
                        MODULES_FACT, MODULE_DISCOVERY),
                moduleGraph.resolverReports());
    }

    private Map<String, DiscoveredModuleFacts> modulesById() {
        var byId = new LinkedHashMap<String, DiscoveredModuleFacts>();
        inputs.modules().forEach(module -> byId.put(module.moduleId(), module));
        return byId;
    }

    /**
     * Answers the owning module and the matching build-map route of one repository-relative path.
     *
     * @param path the repository-relative path
     * @return the owner and route, the closed unattributed outcome, or the refusal of an unenrolled project
     */
    public QueryResult<WhichModule> whichModule(String path) {
        Objects.requireNonNull(path);
        if (!enrolled()) {
            return notEnrolled();
        }
        var owner = inputs.owningModule().owner(path);
        if (owner.isEmpty()) {
            return new QueryResult.Unattributed<>(path,
                    provenance(OWNER_FACT, PATH_ATTRIBUTION_MERGE, MODULE_ROOTS, MODULE_DISCOVERY));
        }
        RoutePrecedence.Claim claim = null;
        BuildMapRefusal refusal = null;
        var provenance = new ArrayList<QueryResult.Provenance>();
        provenance.add(new QueryResult.Provenance(OWNER_FACT, PATH_ATTRIBUTION_MERGE));
        provenance.add(new QueryResult.Provenance(OWNER_FACT, MODULE_ROOTS));
        if (inputs.buildMapReading() instanceof BuildMapReader.Reading.Read(var map)) {
            claim = new RoutePrecedence(map).classify(PathAttributionMerge.normalizeSpelling(path)).orElse(null);
            provenance.add(new QueryResult.Provenance("build_map_route", BUILD_MAP));
        } else if (inputs.buildMapReading() instanceof BuildMapReader.Reading.Refused(var readRefusal)) {
            refusal = readRefusal;
            provenance.add(new QueryResult.Provenance("build_map_route", "build_map_unavailable"));
            provenance.add(new QueryResult.Provenance("build_map_refusal", readRefusal.diagnostic()));
        }
        return new QueryResult.Answered<>(WhichModule.builder()
                .path(path)
                .moduleId(owner.get())
                .buildMapClaim(claim)
                .buildMapRefusal(refusal)
                .build(), List.copyOf(provenance));
    }

    /**
     * @return whether the enrolment port answers that the project is enrolled
     */
    private boolean enrolled() {
        return inputs.enrolment().isEnrolled();
    }

    private <T> QueryResult<T> notEnrolled() {
        return new QueryResult.Refused<>(QueryResult.Refused.PROJECT_NOT_ENROLLED,
                "a read of a project that is not enrolled is refused",
                List.of(new QueryResult.Provenance("enrolment", "assembly_port")));
    }

    /** A rule on a file needs the ignored paths, which an incomplete listing does not name completely. */
    private boolean fileRulesUnanswerable() {
        return !askedFiles.isEmpty() && !inputs.fileInventorySource().complete();
    }

    /**
     * The facts the domain rules are evaluated against: the stored ones with the asked files the module's directory
     * holds. A catalogue that asks for no file causes no lookup, and the stored facts are evaluated as they are.
     */
    private List<DiscoveredModuleFacts> withAskedFiles(List<DiscoveredModuleFacts> modules) {
        if (askedFiles.isEmpty()) {
            return modules;
        }
        var files = ModuleFiles.of(inputs.projectRoot(), inputs.fileInventorySource().ignored());
        return modules.stream().map(module -> module.withFiles(files.present(module, askedFiles))).toList();
    }

    private List<String> activeDomains() {
        var active = new ArrayList<String>();
        var evaluated = withAskedFiles(inputs.modules());
        for (var axis : inputs.domainCatalog().domains()) {
            var domainId = axis.domainId();
            var applies = axis.alwaysOn() || evaluated.stream()
                    .anyMatch(module -> inputs.domainCatalog().applies(domainId, module).applicable());
            if (applies) {
                active.add(domainId);
            }
        }
        return List.copyOf(active);
    }

    private static void addSkills(Set<String> target, ProfileSkills skills) {
        target.addAll(skills.defaults());
        target.addAll(skills.optionals());
    }

    private static List<QueryResult.Provenance> provenance(String... pairs) {
        var entries = new ArrayList<QueryResult.Provenance>();
        for (var index = 0; index + 1 < pairs.length; index += 2) {
            entries.add(new QueryResult.Provenance(pairs[index], pairs[index + 1]));
        }
        return List.copyOf(entries);
    }
}
