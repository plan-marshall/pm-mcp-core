/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.DiscoveredModuleFacts;

/**
 * Pure settlement helper that maps each footprint module's discovery facts to the examined-population label its build
 * family prints, leaving build parsers pure log readers and {@link PopulationCheck} a plain label comparison (PLAN-AR-09
 * Deliverable 6(b), operator decision 2026-12-14).
 * <p>
 * Family mapping contract:
 * <ul>
 * <li>{@link BuildFamily#MAVEN} &rarr; the Maven POM project {@code <name>} ({@code labelSource});</li>
 * <li>{@link BuildFamily#GRADLE} &rarr; the full Gradle project path with the leading colon removed ({@code :a:core}
 * or {@code a/core} &rarr; {@code a:core}; {@code :} &rarr; {@code root}), the one rule `GradleOutputParser` prints
 * its examined module labels by (ADR {@code core-build/019});</li>
 * <li>{@link BuildFamily#JEST} and {@link BuildFamily#PYTEST} &rarr; the first non-empty path segment of a test path
 * via {@link SkippedTest#moduleOf(String)}.</li>
 * </ul>
 * <p>
 * Fails closed to {@link Resolution.Unknown} (producing {@link PopulationCheck.Verdict#UNKNOWN}, never {@code PASS} and
 * never a silent {@code MISSING_MODULES}) when:
 * <ul>
 * <li>any module's label cannot be derived (missing Maven project name, missing Jest/pytest test path, blank input);</li>
 * <li>any module carries or derives an unmatchable path artifact ({@code .}, {@code ..}, a leading {@code /} from an
 * absolute path, a backslash, or a Windows drive prefix);</li>
 * <li>two distinct projects resolve to the same label (for example {@code :a:core} and {@code :b:core}).</li>
 * </ul>
 * <p>
 * A gate that claims no tests is not asked for its log where npm ran it and every footprint module of its own build
 * system is of the npm family, or where the Python build system ran it and every one of its own footprint modules is
 * of the Python family ({@link #isCommandScoped(String, Collection)}): the logs of ESLint and {@code tsc} name no
 * module, and mypy and ruff name the source folder of a module whose label comes from its test path. What such a run
 * examined is what its command was scoped to ({@link #evaluateCommandScope(String, String, Collection)}; ADR
 * {@code core-build/019}, amendments of 2026-12-27, 2026-12-28 and 2027-01-01). A command of another build system
 * looked at none of these modules, whatever its scope, so its log is asked.
 *
 * @since 0.1
 */
@UtilityClass
public class FootprintLabels {

    /** The name of the module collection in the message of a null check. */
    private static final String MODULES = "modules";

    /** The name of one module in the message of a null check. */
    private static final String MODULE = "module";

    /**
     * Build-tool families whose log parsers emit examined-module labels.
     *
     * @since 0.1
     */
    public enum BuildFamily {
        /** Maven reactor project names. */
        MAVEN("maven"),
        /** Gradle subproject paths (the full project path with the leading colon removed). */
        GRADLE("gradle"),
        /** Jest test suite paths (mapped to the first path segment). */
        JEST("npm"),
        /** Pyproject mypy/ruff/pytest paths (mapped to the first path segment). */
        PYTEST("pyproject");

        /** The id of the build system whose modules are of this family. */
        private final String buildSystem;

        BuildFamily(String buildSystem) {
            this.buildSystem = buildSystem;
        }

        /** @return the id of the build system whose modules are of this family */
        public String buildSystem() {
            return buildSystem;
        }
    }

    /**
     * Discovery inputs for one footprint module whose examined label the settlement resolves.
     *
     * @param buildFamily the module's build family, never null
     * @param modulePath  the repository-relative module directory (or Gradle project path), never null
     * @param labelSource family-specific source: Maven POM project name for {@link BuildFamily#MAVEN}, optional Gradle
     *                    project path for {@link BuildFamily#GRADLE}, or test path for {@link BuildFamily#JEST} /
     *                    {@link BuildFamily#PYTEST}
     * @since 0.1
     */
    public record ModuleInput(BuildFamily buildFamily, String modulePath, @Nullable String labelSource) {

        /**
         * Validates required structural fields.
         *
         * @throws NullPointerException if {@code buildFamily} or {@code modulePath} is null
         */
        public ModuleInput {
            Objects.requireNonNull(buildFamily, "buildFamily");
            Objects.requireNonNull(modulePath, "modulePath");
        }

        /**
         * Creates a Maven module input carrying its POM {@code <name>}.
         *
         * @param modulePath  the repository-relative module path
         * @param projectName the Maven project name, or {@code null} when unknown
         * @return the module input
         */
        public static ModuleInput maven(String modulePath, @Nullable String projectName) {
            return new ModuleInput(BuildFamily.MAVEN, modulePath, projectName);
        }

        /**
         * Creates a Gradle module input from its repository-relative module directory.
         *
         * @param modulePath the repository-relative module directory (for example {@code subprojects/app-core})
         * @return the module input
         */
        public static ModuleInput gradle(String modulePath) {
            return new ModuleInput(BuildFamily.GRADLE, modulePath, null);
        }

        /**
         * Creates a Gradle module input with explicit module path and optional coordinate.
         *
         * @param modulePath  the repository-relative module directory
         * @param projectPath the Gradle project coordinate (for example {@code :subprojects:app-core}), or {@code null}
         * @return the module input
         */
        public static ModuleInput gradle(String modulePath, @Nullable String projectPath) {
            return new ModuleInput(BuildFamily.GRADLE, modulePath, projectPath);
        }

        /**
         * Creates a Jest module input carrying the test path whose first segment the parser prints.
         *
         * @param modulePath the repository-relative module directory
         * @param testPath   the suite path, or {@code null} when no test path is available
         * @return the module input
         */
        public static ModuleInput jest(String modulePath, @Nullable String testPath) {
            return new ModuleInput(BuildFamily.JEST, modulePath, testPath);
        }

        /**
         * Creates a pyproject module input carrying the test path whose first segment the parser prints.
         *
         * @param modulePath the repository-relative module directory
         * @param testPath   the pytest test path, or {@code null} when no test path is available
         * @return the module input
         */
        public static ModuleInput pytest(String modulePath, @Nullable String testPath) {
            return new ModuleInput(BuildFamily.PYTEST, modulePath, testPath);
        }

        /**
         * Builds a {@link ModuleInput} from {@link DiscoveredModuleFacts} when the module participates in
         * {@code buildFamily}.
         *
         * @param module           the discovered module facts
         * @param buildFamily      the target build family
         * @param mavenProjectName optional Maven POM {@code <name>} when {@code buildFamily == MAVEN}
         * @param testPath         optional test file path when {@code buildFamily} is {@code JEST} or {@code PYTEST}
         * @return the module input if discovery attributes the matching build system, else empty
         */
        public static Optional<ModuleInput> fromDiscovery(DiscoveredModuleFacts module, BuildFamily buildFamily,
                @Nullable String mavenProjectName, @Nullable String testPath) {
            Objects.requireNonNull(module, MODULE);
            Objects.requireNonNull(buildFamily, "buildFamily");
            if (!module.hasBuildSystem(buildFamily.buildSystem)) {
                return Optional.empty();
            }
            return Optional.of(switch (buildFamily) {
                case MAVEN -> maven(module.path(), mavenProjectName);
                case GRADLE -> gradle(module.path(),
                        module.coordinate("gradle")
                                .map(coord -> ".".equals(coord.strip()) ? ":" : coord)
                                .orElse(null));
                case JEST -> jest(module.path(), testPath);
                case PYTEST -> pytest(module.path(), testPath);
            });
        }
    }

    /**
     * Outcome of resolving footprint modules to parser-comparable labels.
     *
     * @since 0.1
     */
    public sealed interface Resolution {

        /**
         * Unambiguous sorted distinct label set ready for {@link PopulationCheck#evaluate(ExaminedPopulation, Collection)}.
         *
         * @param labels resolved module labels, sorted and deduplicated
         * @since 0.1
         */
        record Resolved(List<String> labels) implements Resolution {

            /** Validates and freezes the label list. */
            public Resolved {
                labels = List.copyOf(Objects.requireNonNull(labels, "labels"));
            }
        }

        /**
         * Fail-closed state returned when any footprint module is underivable, unmatchable, or collides with another
         * module on one label.
         *
         * @since 0.1
         */
        enum Unknown implements Resolution {
            /** The single value representing an unmappable or colliding footprint. */
            INSTANCE
        }
    }

    /** The families whose tools name no module of the footprint in the log of a gate without tests. */
    private static final Set<BuildFamily> COMMAND_SCOPED = Set.of(BuildFamily.JEST, BuildFamily.PYTEST);

    /** Matches Windows drive-letter prefixes such as {@code C:}, {@code C:\repo}, or {@code C:/repo}. */
    private static final Pattern WINDOWS_DRIVE_PREFIX = Pattern.compile("^[A-Za-z]:(?:$|[/\\\\]).*");

    /**
     * Matches any Windows drive-letter prefix including drive-relative paths such as {@code C:repo/tests/client.test.js}
     * on non-Gradle path inputs and derived labels.
     */
    private static final Pattern WINDOWS_DRIVE_ANY = Pattern.compile("^[A-Za-z]:.*");

    /**
     * Resolves every footprint module to the examined label its build family prints, returning
     * {@link Resolution.Unknown#INSTANCE} if any module is underivable, unmatchable, or collides with another distinct
     * module on one label.
     *
     * @param modules the footprint modules to map
     * @return the resolved distinct labels or {@link Resolution.Unknown#INSTANCE}
     */
    public static Resolution resolve(Collection<ModuleInput> modules) {
        Objects.requireNonNull(modules, MODULES);
        Map<String, String> labelOwners = new LinkedHashMap<>();
        for (ModuleInput module : modules) {
            Objects.requireNonNull(module, MODULE);
            Optional<String> mapped = deriveLabel(module);
            if (mapped.isEmpty()) {
                return Resolution.Unknown.INSTANCE;
            }
            String label = mapped.get();
            String ownerKey = canonicalOwnerKey(module);
            String existingOwner = labelOwners.putIfAbsent(label, ownerKey);
            if (existingOwner != null && !existingOwner.equals(ownerKey)) {
                return Resolution.Unknown.INSTANCE;
            }
        }
        return new Resolution.Resolved(List.copyOf(new TreeSet<>(labelOwners.keySet())));
    }

    /**
     * Resolves {@code modules} to parser labels and evaluates them against {@code examined} via
     * {@link PopulationCheck#evaluate(ExaminedPopulation, Collection)}.
     *
     * @param examined the parser-extracted examined population
     * @param modules  the footprint modules whose labels are derived from discovery facts
     * @return the check result, or {@link PopulationCheck.Verdict#UNKNOWN} whenever label resolution yields
     *         {@link Resolution.Unknown}
     */
    public static PopulationCheck.Result evaluate(ExaminedPopulation examined, Collection<ModuleInput> modules) {
        Objects.requireNonNull(examined, "examined");
        Objects.requireNonNull(modules, MODULES);
        if (resolve(modules) instanceof Resolution.Resolved(var labels)) {
            return PopulationCheck.evaluate(examined, labels);
        }
        return PopulationCheck.evaluate(ExaminedPopulation.unknown(), List.of());
    }

    /**
     * Whether the scope of the command, and not the log, says which of these modules a gate without tests examined:
     * there is at least one module, all are of the npm family or all of the Python family, and the build system that ran
     * the command is the one of that family. A command of another build system, one no family knows among them, examined
     * no module of the footprint, so its scope says nothing about them. A footprint of Maven or Gradle modules, one of
     * two families, an empty one and one with a module path that is blank or that starts or ends with a blank are not
     * decided by the scope either: it is compared with the path as it stands, and {@code " web"} is another directory
     * than {@code "web"}.
     *
     * @param buildSystem the id of the build system that ran the command, as the budget key of its job names it
     * @param modules     the footprint modules
     * @return whether the population of a gate that claims no tests is decided by the scope of its command
     */
    public static boolean isCommandScoped(String buildSystem, Collection<ModuleInput> modules) {
        Objects.requireNonNull(buildSystem, "buildSystem");
        Objects.requireNonNull(modules, MODULES);
        var families = EnumSet.noneOf(BuildFamily.class);
        for (ModuleInput module : modules) {
            if (!isPlainPath(Objects.requireNonNull(module, MODULE).modulePath())) {
                return false;
            }
            families.add(module.buildFamily());
        }
        return COMMAND_SCOPED.stream()
                .anyMatch(family -> family.buildSystem.equals(buildSystem) && families.equals(EnumSet.of(family)));
    }

    /**
     * Whether the build system is one whose family a gate without tests is decided by the scope of its command alone.
     *
     * @param buildSystem the id of the build system that ran the command
     * @return whether the build system is the one of the npm or of the Python family
     */
    public static boolean isCommandScopedBuildSystem(String buildSystem) {
        Objects.requireNonNull(buildSystem, "buildSystem");
        return COMMAND_SCOPED.stream().anyMatch(family -> family.buildSystem.equals(buildSystem));
    }

    /**
     * Checks the footprint modules against the scope of the command that ran: a command that names no module covers
     * every module of the footprint, and one scoped to a module covers that module alone. The modules are compared by
     * their paths, as the scope names them; whether the row of the run states that scope is the caller's question.
     * A scope that is blank, or that starts or ends with a blank, names no module of the footprint, whose paths have
     * none: the population is then unknown.
     *
     * @param buildSystem the id of the build system that ran the command
     * @param moduleScope the module the command was scoped to, or {@code null} for a command over the whole tree
     * @param modules     the footprint modules, for which {@link #isCommandScoped(String, Collection)} holds
     * @return {@link PopulationCheck.Verdict#PASS} where the command covers every module,
     *         {@link PopulationCheck.Verdict#MISSING_MODULES} with the modules outside the scope, and
     *         {@link PopulationCheck.Verdict#UNKNOWN} for a scope that is no plain path
     * @throws IllegalArgumentException if {@link #isCommandScoped(String, Collection)} does not hold for the
     *                                  build system and the modules
     */
    public static PopulationCheck.Result evaluateCommandScope(String buildSystem, @Nullable String moduleScope,
            Collection<ModuleInput> modules) {
        if (!isCommandScoped(buildSystem, modules)) {
            throw new IllegalArgumentException("the scope of a command decides for the npm modules of an npm command "
                    + "or the Python modules of a pyproject command alone");
        }
        if (moduleScope != null && !isPlainPath(moduleScope)) {
            return PopulationCheck.evaluate(ExaminedPopulation.unknown(), List.of());
        }
        var paths = modules.stream().map(ModuleInput::modulePath).toList();
        var covered = moduleScope == null ? paths : List.of(moduleScope);
        return PopulationCheck.evaluate(ExaminedPopulation.of(covered), paths);
    }

    /** Whether a path is not blank and neither starts nor ends with a blank, so that stripping it changes nothing. */
    private static boolean isPlainPath(String path) {
        return !path.isBlank() && path.equals(path.strip());
    }

    private static Optional<String> deriveLabel(ModuleInput module) {
        if (!isValidModulePath(module.modulePath(), module.buildFamily())) {
            return Optional.empty();
        }
        Optional<String> candidate = switch (module.buildFamily()) {
            case MAVEN -> nonBlank(module.labelSource());
            case GRADLE -> gradleProjectPath(module);
            case JEST, PYTEST -> firstTestSegment(module.labelSource());
        };
        return candidate.map(String::strip).filter(label -> isMatchableLabel(module, label));
    }

    private static Optional<String> gradleProjectPath(ModuleInput module) {
        String raw = nonBlank(module.labelSource()).orElse(module.modulePath().strip());
        if (!isValidGradleToken(raw)) {
            return Optional.empty();
        }
        Optional<String> normalized = normalizeGradlePath(raw);
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        String path = normalized.get();
        if (path.isEmpty()) {
            return Optional.of("root");
        }
        return Optional.of(path.replace('/', ':'));
    }

    private static Optional<String> firstTestSegment(@Nullable String testPath) {
        Optional<String> rawOpt = nonBlank(testPath);
        if (rawOpt.isEmpty()) {
            return Optional.empty();
        }
        String raw = rawOpt.get();
        if (!isValidNonGradlePath(raw)) {
            return Optional.empty();
        }
        return Optional.of(SkippedTest.moduleOf(raw));
    }

    private static String canonicalOwnerKey(ModuleInput module) {
        if (module.buildFamily() == BuildFamily.GRADLE) {
            String raw = module.labelSource() != null && !module.labelSource().isBlank()
                    ? module.labelSource()
                    : module.modulePath();
            return module.buildFamily().name() + ":" + normalizeGradlePath(raw).orElse(raw);
        }
        return module.buildFamily().name() + ":" + module.modulePath();
    }

    private static Optional<String> normalizeGradlePath(String raw) {
        if (":".equals(raw)) {
            return Optional.of("");
        }
        String body = raw.startsWith(":") ? raw.substring(1) : raw;
        if (body.isEmpty() || body.contains("::")) {
            return Optional.empty();
        }
        String slashed = body.replace(':', '/');
        for (String segment : slashed.split("/", -1)) {
            if (segment.isBlank() || ".".equals(segment) || "..".equals(segment)) {
                return Optional.empty();
            }
        }
        return Optional.of(slashed);
    }

    private static Optional<String> nonBlank(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(value.strip());
    }

    private static boolean isValidModulePath(String path, BuildFamily family) {
        if (".".equals(path)) {
            return true;
        }
        return family == BuildFamily.GRADLE ? isValidGradleToken(path) : isValidNonGradlePath(path);
    }

    private static boolean isValidGradleToken(String path) {
        String trimmed = path.strip();
        boolean driveWithSlash = !trimmed.startsWith(":")
                && (trimmed.contains("/") || trimmed.contains("\\"))
                && WINDOWS_DRIVE_ANY.matcher(trimmed).matches();
        return !driveWithSlash && isValidCommonPathToken(trimmed);
    }

    private static boolean isValidNonGradlePath(String path) {
        String trimmed = path.strip();
        return !WINDOWS_DRIVE_ANY.matcher(trimmed).matches() && isValidCommonPathToken(trimmed);
    }

    private static boolean isValidCommonPathToken(String trimmed) {
        if (trimmed.isBlank() || ".".equals(trimmed) || "..".equals(trimmed) || trimmed.startsWith("/")
                || trimmed.indexOf('\\') >= 0 || WINDOWS_DRIVE_PREFIX.matcher(trimmed).matches()) {
            return false;
        }
        for (String segment : trimmed.split("/", -1)) {
            if (".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isMatchableLabel(ModuleInput module, String label) {
        boolean basic = !label.isBlank() && !".".equals(label) && !"..".equals(label) && !label.startsWith("/")
                && label.indexOf('\\') < 0;
        if (!basic) {
            return false;
        }
        if (module.buildFamily() == BuildFamily.GRADLE) {
            return !label.contains("::") && label.chars().noneMatch(Character::isWhitespace);
        }
        return !WINDOWS_DRIVE_ANY.matcher(label).matches();
    }
}
