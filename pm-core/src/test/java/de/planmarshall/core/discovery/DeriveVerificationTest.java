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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.architecture.PathAttributionMerge;
import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.BuildMapRoute;
import de.planmarshall.core.domain.CanonicalBuildVerb;

/**
 * {@code derive-verification} over the build map (Domain Extensions § Canonical Command Resolution Rules): a production,
 * a test, a configuration and a Failsafe path resolve the canonical command set, a {@code none} path routes only to the
 * validating verbs of its domain and is otherwise returned unverified, the owning module is the union of the module roots
 * and the attribution claims, a build system whose discovery job could not run widens its paths to the whole tree, and an
 * absent map refuses. The globs, the canonical verbs and the domain verbs are the specification's contract, so the
 * fixtures write them literally; the module names are generated, because a module identity is no contract value.
 */
@EnableGeneratorController
@DisplayName("The verification derivation")
class DeriveVerificationTest {

    private static final String MAVEN = "maven";

    private static final String DOCUMENTATION = "documentation";

    /** An arbitrary module name: the module identity is no contract value, the globs and verbs are. */
    private String app;

    /** An arbitrary module name for the attribution claim of the ownership fixtures. */
    private String claimed;

    /** An arbitrary module name of the root-module fixture. */
    private String root;

    /**
     * Draws the module names after the generator controller has set the seed of the test: a value drawn while the
     * class or the instance is initialised comes from a seed no failure message names, so the failure cannot be
     * repeated from its seed.
     */
    @BeforeEach
    void drawModuleNames() {
        app = Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
        claimed = Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
        root = Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
    }

    @Test
    @DisplayName("draws no generated value before the seed of the test is set")
    void drawsNoValueBeforeTheSeed() {
        var constants = Arrays.stream(DeriveVerificationTest.class.getDeclaredFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()) && !field.isSynthetic())
                .map(Field::getName)
                .collect(Collectors.toSet());
        var fresh = new DeriveVerificationTest();

        assertAll("the fields of the test class",
                () -> assertEquals(Set.of("MAVEN", "DOCUMENTATION"), constants,
                        "The static fields are the two contract literals"),
                () -> assertNull(fresh.app, "No module name is drawn at construction"),
                () -> assertNull(fresh.claimed, "No claimed name is drawn at construction"),
                () -> assertNull(fresh.root, "No root name is drawn at construction"),
                () -> assertNotNull(app, "The names are drawn before each test"));
    }

    private static BuildMapEntry entry(String glob, BuildMapRole role, BuildClass buildClass) {
        return new BuildMapEntry(new BuildMapRoute(glob, role), buildClass);
    }

    private static BuildMap buildMap() {
        var routes = new LinkedHashMap<String, List<BuildMapEntry>>();
        routes.put(MAVEN, List.of(
                entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY),
                entry("services/*/src/main/*", BuildMapRole.PRODUCTION, BuildClass.COMPILE),
                entry("services/*/src/test/*", BuildMapRole.TEST, BuildClass.MODULE_TESTS),
                entry("services/*/src/test/*IT.java", BuildMapRole.TEST, BuildClass.VERIFY),
                entry("notes.txt", BuildMapRole.PRODUCTION, BuildClass.NONE)));
        routes.put(DOCUMENTATION, List.of(entry("doc/*", BuildMapRole.PRODUCTION, BuildClass.NONE)));
        return new BuildMap(routes);
    }

    private static BuildMapReader.Reading reading() {
        return new BuildMapReader.Reading.Read(buildMap());
    }

    private static PathAttributionMerge.AttributionTable claims() {
        return new PathAttributionMerge.AttributionTable(List.of(), List.of(), List.of());
    }

    private OwningModule owningModule() {
        return OwningModule.of(Map.of("services/" + app + "", app, "services", "services"), claims());
    }

    private static Map<String, List<String>> validatingVerbs() {
        return Map.of(DOCUMENTATION, List.of("asciidoc.validate", "asciidoc.verify-links"), MAVEN, List.of());
    }

    private static VerificationPlan planOf(DeriveVerification.Outcome outcome) {
        return assertInstanceOf(DeriveVerification.Outcome.Derived.class, outcome,
                "A read map is derived to its plan").plan();
    }

    private VerificationPlan derive(List<String> paths, Set<String> widened) {
        return planOf(DeriveVerification.derive(reading(), owningModule(), paths, widened, validatingVerbs()));
    }

    private VerificationPlan derive(List<String> paths) {
        return derive(paths, Set.of());
    }

    private static VerificationPlan.Command command(List<VerificationPlan.Command> commands, String verb) {
        return commands.stream().filter(command -> verb.equals(command.verb())).findFirst()
                .orElseThrow(() -> new IllegalStateException("The plan carries no " + verb + " command"));
    }

    @Nested
    @DisplayName("of the canonical command set")
    class CanonicalCommands {

        @Test
        @DisplayName("resolves a production path to compile on the owning module")
        void resolvesAProductionPath() {
            var plan = derive(List.of("services/" + app + "/src/main/java/X.java"));

            var command = command(plan.commands(), "compile");

            assertAll("A production path compiles its module",
                    () -> assertEquals(CanonicalBuildVerb.COMPILE.wire(), command.verb(),
                            "The production path resolves compile"),
                    () -> assertEquals(app, command.module(), "The owning module is named"),
                    () -> assertEquals(VerificationPlan.Scope.MODULE, command.scope(),
                            "The command is scoped to the module"),
                    () -> assertEquals(Set.of(CanonicalBuildVerb.COMPILE), plan.buildCommands(),
                            "The build command set is compile alone"));
        }

        @Test
        @DisplayName("resolves a test path to test-compile and module-tests")
        void resolvesATestPath() {
            var plan = derive(List.of("services/" + app + "/src/test/java/XTest.java"));

            assertAll("A test path compiles and runs its tests",
                    () -> assertEquals(CanonicalBuildVerb.TEST_COMPILE.wire(),
                            command(plan.commands(), "test-compile").verb(),
                            "The test path resolves test-compile"),
                    () -> assertEquals(CanonicalBuildVerb.MODULE_TESTS.wire(),
                            command(plan.commands(), "module-tests").verb(),
                            "The test path resolves module-tests"),
                    () -> assertEquals(Set.of(CanonicalBuildVerb.TEST_COMPILE, CanonicalBuildVerb.MODULE_TESTS),
                            plan.buildCommands(), "The build command set is the two-rung ladder"));
        }

        @Test
        @DisplayName("resolves a configuration path to verify")
        void resolvesAConfigurationPath() {
            var plan = derive(List.of("services/" + app + "/pom.xml"));

            assertAll("A configuration path verifies its module",
                    () -> assertEquals(CanonicalBuildVerb.VERIFY.wire(),
                            command(plan.commands(), "verify").verb(),
                            "The configuration path resolves verify"),
                    () -> assertEquals(Set.of(CanonicalBuildVerb.VERIFY), plan.buildCommands(),
                            "The build command set is verify alone"));
        }

        @Test
        @DisplayName("resolves a Failsafe path by its own entry's build class")
        void resolvesAFailsafePath() {
            var plan = derive(List.of("services/" + app + "/src/test/java/XIT.java"));

            assertAll("A Failsafe path routes through its entry",
                    () -> assertEquals(Set.of(CanonicalBuildVerb.VERIFY), plan.buildCommands(),
                            "The Failsafe path resolves verify, not the test ladder"),
                    () -> assertTrue(plan.commands().stream()
                                    .noneMatch(command -> "module-tests".equals(command.verb())),
                            "The deriver holds no Failsafe rule of its own"));
        }

        @Test
        @DisplayName("routes a none path to the validating verbs of its domain")
        void routesANonePath() {
            var plan = derive(List.of("doc/guide.adoc"));

            assertAll("A none path runs no build job",
                    () -> assertTrue(plan.buildCommands().isEmpty(), "The none path derives no build job"),
                    () -> assertEquals(List.of("asciidoc.validate", "asciidoc.verify-links"),
                            plan.commands().stream().map(VerificationPlan.Command::verb).sorted().toList(),
                            "The none path routes to its domain's validating verbs"),
                    () -> assertTrue(plan.unverified().isEmpty(), "The none path of a verb is verified"));
        }
    }

    @Nested
    @DisplayName("of an unverifiable path")
    class Unverifiable {

        @Test
        @DisplayName("reports a none path of a verbless domain as unverified")
        void reportsAVerblessNonePath() {
            var plan = derive(List.of("notes.txt"));

            assertAll("A none path of no validating verb is unverified",
                    () -> assertTrue(plan.buildCommands().isEmpty(), "No build job is derived"),
                    () -> assertTrue(plan.commands().isEmpty(), "No domain verb is derived"),
                    () -> assertEquals(List.of("notes.txt"), plan.unverified(),
                            "The path is reported unverified, never as passed"));
        }

        @Test
        @DisplayName("counts no domain verb as a build command, even one named like a canonical verb")
        void countsNoDomainVerbAsABuildCommand() {
            var routes = new LinkedHashMap<String, List<BuildMapEntry>>();
            routes.put(DOCUMENTATION, List.of(
                    entry("doc/*", BuildMapRole.PRODUCTION, BuildClass.NONE)));
            var reading = new BuildMapReader.Reading.Read(new BuildMap(routes));

            var plan = planOf(DeriveVerification.derive(reading, owningModule(), List.of("doc/guide.adoc"),
                    Set.of(), Map.of(DOCUMENTATION, List.of("verify"))));

            assertAll("A domain verb named 'verify' is no build command",
                    () -> assertTrue(plan.buildCommands().isEmpty(),
                            "The build command set stays empty for a none path"),
                    () -> assertEquals(List.of("verify"),
                            plan.commands().stream().map(VerificationPlan.Command::verb).toList(),
                            "The domain verb itself is derived"));
        }

        @Test
        @DisplayName("reports a path no route claims as unverified")
        void reportsAnUnclaimedPath() {
            var plan = derive(List.of("unknown/file.bin"));

            assertEquals(List.of("unknown/file.bin"), plan.unverified(),
                    "An unclaimed path derives no verification");
        }
    }

    @Nested
    @DisplayName("of the owning module")
    class OwningModuleLookup {

        @Test
        @DisplayName("takes the longer of a module root and a claim prefix")
        void takesTheLongerPrefix() {
            var table = new PathAttributionMerge.AttributionTable(
                    List.of(new PathAttributionMerge.ActivePathClaim("services/" + app + "", claimed,
                            List.of("docs"))),
                    List.of(), List.of());
            var owner = OwningModule.of(Map.of("services", "services"), table);

            assertEquals(Optional.of(claimed), owner.owner("services/" + app + "/src/main/X.java"),
                    "The longer claim prefix owns the path");
        }

        @Test
        @DisplayName("takes the module root on an equal prefix")
        void takesTheModuleRootOnATie() {
            var table = new PathAttributionMerge.AttributionTable(
                    List.of(new PathAttributionMerge.ActivePathClaim("core", claimed,
                            List.of("docs"))),
                    List.of(), List.of());
            var owner = OwningModule.of(Map.of("core", "core"), table);

            assertEquals(Optional.of("core"), owner.owner("core/src/main/X.java"),
                    "The module root wins an equal prefix");
        }

        @Test
        @DisplayName("respects the segment boundary of a prefix")
        void respectsTheSegmentBoundary() {
            var owner = OwningModule.of(Map.of("core", "core"), claims());

            assertAll("A prefix bounds whole segments only",
                    () -> assertTrue(owner.owner("core/src/X.java").isPresent(), "A path below the root is owned"),
                    () -> assertTrue(owner.owner("corex/src/X.java").isEmpty(),
                            "A sibling whose name starts alike is not owned"));
        }

        @Test
        @DisplayName("lets the root module of the project own every path below it")
        void letsTheRootModuleOwnEveryPath() {
            var owner = OwningModule.of(Map.of(".", root), claims());

            assertAll("The project root owns what no deeper source claims",
                    () -> assertEquals(Optional.of(root), owner.owner("doc/guide.adoc"),
                            "A root module owns a top-level path"),
                    () -> assertEquals(Optional.of(root), owner.owner("pm-core/src/main/X.java"),
                            "A root module owns a nested path"));
        }

        @Test
        @DisplayName("reports a path of no source as unowned")
        void reportsAnUnownedPath() {
            assertTrue(owningModule().owner("outside/file.java").isEmpty(),
                    "A path outside every source has no owner");
        }

        @Test
        @DisplayName("refuses a blank path instead of owning it with the root module")
        void refusesABlankPath() {
            var rootOwner = OwningModule.of(Map.of(".", root), claims());

            assertAll("A blank path is owned by no module",
                    () -> assertTrue(rootOwner.owner("").isEmpty(), "The empty path is owned by no module"),
                    () -> assertTrue(rootOwner.owner("   ").isEmpty(),
                            "A whitespace path is owned by no module"),
                    () -> assertEquals(Optional.of(root), rootOwner.owner("x"),
                            "The root-module matched control owns a non-blank path"));
        }

        @Test
        @DisplayName("refuses the drive-relative spelling C:x like the absolute spellings")
        void refusesADriveRelativeSpelling() {
            var rootOwner = OwningModule.of(Map.of(".", root), claims());

            assertAll("A drive-relative spelling is owned by no module",
                    () -> assertTrue(rootOwner.owner("C:x").isEmpty(),
                            "The drive-relative spelling is owned by no module"),
                    () -> assertTrue(rootOwner.owner("c:dir/x").isEmpty(),
                            "A lower-case drive-relative spelling is owned by no module"),
                    () -> assertEquals(Optional.of(root), rootOwner.owner("C/x"),
                            "The matched control without a colon is owned"));
        }

        @Test
        @DisplayName("matches a // that follows the complete root spelling")
        void matchesDoubleSlashAfterTheCompleteRootSpelling() {
            var auth = "auth-" + app;
            var owner = OwningModule.of(Map.of("services/auth", auth), claims());

            assertEquals(Optional.of(auth), owner.owner("services/auth//X.java"),
                    "A // after the complete root spelling still matches");
        }

        @Test
        @DisplayName("refuses a repository-escaping path (the fixture paths are the specified examples)")
        void refusesARepositoryEscapingPath() {
            var auth = "auth-" + app;
            var billing = "billing-" + app;
            var owner = OwningModule.of(Map.of("services/auth", auth, "services/billing", billing), claims());
            var rootOwner = OwningModule.of(Map.of(".", root), claims());

            assertAll("A path that leaves the repository is owned by no module",
                    () -> assertTrue(owner.owner("services/auth/../billing/src/main/java/X.java").isEmpty(),
                            "A .. segment is owned by no module"),
                    () -> assertTrue(rootOwner.owner("../x").isEmpty(),
                            "A leading parent segment is owned by no root"),
                    () -> assertTrue(rootOwner.owner("/x").isEmpty(),
                            "An absolute path is owned by no root"),
                    () -> assertTrue(rootOwner.owner("C:/x").isEmpty(),
                            "A drive-letter path is owned by no root"),
                    () -> assertEquals(Optional.of(auth), owner.owner("services/auth/src/main/java/X.java"),
                            "The Maven module path matched control is owned"),
                    () -> assertEquals(Optional.of(root), rootOwner.owner("services/auth/src/main/java/X.java"),
                            "The root-module path matched control is owned"));
        }

        @ParameterizedTest(name = "refuses absolute spelling {0}")
        @ValueSource(strings = {
                "/",
                "///",
                "\\"
        })
        @DisplayName("refuses every absolute root spelling for the root module")
        void refusesEveryAbsoluteRootSpelling(String path) {
            var rootOwner = OwningModule.of(Map.of(".", root), claims());

            assertTrue(rootOwner.owner(path).isEmpty(), "An absolute spelling is owned by no root");
        }

        @Test
        @DisplayName("keeps significant whitespace in module roots and paths")
        void keepsSignificantWhitespaceInModuleRoots() {
            var spaced = "spaced-" + app;
            var tight = "tight-" + app;
            var owner = OwningModule.of(Map.of(" app", spaced, "app", tight), claims());

            assertAll("A module root with a leading space stays distinct",
                    () -> assertEquals(Optional.of(spaced), owner.owner(" app/src/main/X.java"),
                            "The spaced root owns its own path"),
                    () -> assertEquals(Optional.of(tight), owner.owner("app/src/main/X.java"),
                            "The tight root owns the tight path"));
        }

        @Test
        @DisplayName("keeps the interior // and the case variant as distinct spellings")
        void keepsUnnormalisedSpellings() {
            var auth = "auth-" + app;
            var owner = OwningModule.of(Map.of("services/auth", auth), claims());

            assertAll("Unnormalised spellings are kept, not collapsed or case-folded",
                    () -> assertTrue(owner.owner("services//auth/X.java").isEmpty(),
                            "An interior double slash stays distinct from the root"),
                    () -> assertTrue(owner.owner("Services/auth/X.java").isEmpty(),
                            "A case variant of the root stays distinct"));
        }
    }

    @Nested
    @DisplayName("of a path that leaves the repository")
    class RepositoryPaths {

        @Test
        @DisplayName("returns every escaping path as unverified, never as passed or failed")
        void returnsEscapingPathsUnverified() {
            var escaped = List.of("services/auth/../billing/src/main/java/X.java", "../x", "/x", "C:/x", "C:x");

            var plan = derive(escaped);

            assertAll("Escaping paths derive no command",
                    () -> assertTrue(plan.commands().isEmpty(), "No command is derived for an escaping path"),
                    () -> assertTrue(plan.buildCommands().isEmpty(), "No build verb is derived"),
                    () -> assertTrue(plan.unverified().containsAll(List.of(
                                    "services/auth/../billing/src/main/java/X.java", "../x", "/x", "C:/x", "C:x")),
                            "Every escaping path is reported unverified"));
        }

        @Test
        @DisplayName("holds one unverified entry for ./x and x")
        void holdsOneUnverifiedEntryForNormalizedSpellings() {
            var plan = derive(List.of("./x", "x"));

            assertEquals(List.of("x"), plan.unverified(),
                    "Normalized spellings yield one unverified entry");
        }
    }

    @Nested
    @DisplayName("of invalid inputs")
    class InvalidInputs {

        @Test
        @DisplayName("raises NullPointerException for a null path element and IllegalArgumentException for a blank verb")
        void raisesForInvalidInputs() {
            var paths = new ArrayList<String>();
            paths.add(null);
            var verbs = new LinkedHashMap<String, List<String>>();
            verbs.put(MAVEN, List.of(" "));
            var fixedReading = reading();
            var fixedOwner = owningModule();
            var validatedVerbs = validatingVerbs();
            var noDomains = Set.<String>of();
            var noPaths = List.<String>of();

            assertAll("Invalid inputs raise their documented exceptions",
                    () -> assertThrows(NullPointerException.class,
                            () -> DeriveVerification.derive(fixedReading, fixedOwner, paths, noDomains,
                                    validatedVerbs),
                            "A null path element raises NullPointerException"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DeriveVerification.derive(fixedReading, fixedOwner, noPaths, noDomains, verbs),
                            "A blank domain verb raises IllegalArgumentException"));
        }
    }

    @Nested
    @DisplayName("of a build system whose discovery job could not run")
    class Widening {

        @Test
        @DisplayName("widens the paths it claims to the whole tree")
        void widensToTheWholeTree() {
            var plan = derive(List.of("services/" + app + "/src/main/java/X.java"), Set.of(MAVEN));

            var command = command(plan.commands(), "compile");

            assertAll("A widened build system builds the whole tree",
                    () -> assertEquals(VerificationPlan.Scope.WHOLE_TREE, command.scope(),
                            "The command is scoped to the whole tree"),
                    () -> assertNull(command.module(), "A whole-tree command names no module"),
                    () -> assertEquals(Set.of(CanonicalBuildVerb.COMPILE), plan.buildCommands(),
                            "The widened path still derives its build class"));
        }

        @Test
        @DisplayName("leaves a build system whose job ran scoped to its module")
        void leavesARunningBuildSystemScoped() {
            var plan = derive(List.of("services/" + app + "/src/main/java/X.java"), Set.of(DOCUMENTATION));

            assertEquals(VerificationPlan.Scope.MODULE, command(plan.commands(), "compile").scope(),
                    "Only the widened build system's paths widen");
        }

        @Test
        @DisplayName("widens a path with no owning module to the whole tree")
        void widensAPathWithNoOwningModule() {
            var owner = OwningModule.of(Map.of("other", "other"), claims());

            var plan = planOf(DeriveVerification.derive(reading(), owner,
                    List.of("services/" + app + "/src/main/java/X.java"), Set.of(), validatingVerbs()));

            var compile = command(plan.commands(), "compile");
            assertAll("A path with no owning module widens instead of failing",
                    () -> assertEquals(VerificationPlan.Scope.WHOLE_TREE, compile.scope(),
                            "The command is scoped to the whole tree"),
                    () -> assertNull(compile.module(), "The whole-tree command names no module"));
        }

        @Test
        @DisplayName("routes a none path to the whole-tree domain verbs regardless of widening")
        void routesANonePathToWholeTreeDomainVerbs() {
            var plan = derive(List.of("doc/guide.adoc"), Set.of(DOCUMENTATION));
            var withoutWidening = derive(List.of("doc/guide.adoc"));

            assertAll("A none path keeps the whole-tree domain verbs",
                    () -> assertTrue(plan.buildCommands().isEmpty(), "The none path builds nothing"),
                    () -> assertTrue(plan.unverified().isEmpty(), "The none path of a verb is verified"),
                    () -> assertTrue(plan.commands().stream()
                                    .allMatch(command -> command.scope() == VerificationPlan.Scope.WHOLE_TREE
                                            && command.module() == null),
                            "The domain verbs are whole-tree commands"),
                    () -> assertEquals(List.of("asciidoc.validate", "asciidoc.verify-links"),
                            plan.commands().stream().map(VerificationPlan.Command::verb).toList(),
                            "The domain verbs are derived"),
                    () -> assertEquals(withoutWidening.commands(), plan.commands(),
                            "Widening does not change the none path's answer"));
        }

        @Test
        @DisplayName("widening changes the answer for a path that is not none")
        void wideningChangesTheAnswerForANonNonePath() {
            var path = "services/" + app + "/src/main/java/X.java";
            var scoped = derive(List.of(path));
            var widened = derive(List.of(path), Set.of(MAVEN));

            assertAll("Widening moves a non-none path to the whole tree",
                    () -> assertEquals(VerificationPlan.Scope.MODULE,
                            command(scoped.commands(), "compile").scope(),
                            "The scoped command runs on the owning module"),
                    () -> assertEquals(app, command(scoped.commands(), "compile").module(),
                            "The scoped command names its module"),
                    () -> assertEquals(VerificationPlan.Scope.WHOLE_TREE,
                            command(widened.commands(), "compile").scope(),
                            "The widened command runs over the whole tree"),
                    () -> assertNull(command(widened.commands(), "compile").module(),
                            "The widened command names no module"));
        }
    }

    @Nested
    @DisplayName("over any list of paths")
    class PathLists {

        @Test
        @DisplayName("gives one result over the union of declared paths and target files")
        void givesOneResultOverTheUnion() {
            var declared = List.of("services/" + app + "/src/main/java/X.java", "services/" + app + "/pom.xml");
            var targetFiles = List.of("services/" + app + "/src/test/java/XTest.java", "services/" + app + "/pom.xml");

            var plan = derive(concat(declared, targetFiles));

            assertAll("The union derives one command set",
                    () -> assertEquals(List.of(), plan.unverified(), "Every path of the union is verified"),
                    () -> assertEquals(4, plan.commands().size(), "Each command occurs once over the union"),
                    () -> assertEquals(Set.of("compile", "verify", "test-compile", "module-tests"),
                            plan.commands().stream().map(VerificationPlan.Command::verb)
                                    .collect(Collectors.toSet()),
                            "The union carries every build class's verbs"));
        }

        @Test
        @DisplayName("does not fail on an empty list")
        void doesNotFailOnAnEmptyList() {
            var plan = derive(List.of());

            assertAll("An empty list is no error",
                    () -> assertTrue(plan.commands().isEmpty(), "An empty list derives no command"),
                    () -> assertTrue(plan.unverified().isEmpty(), "An empty list verifies every path it has"),
                    () -> assertTrue(plan.buildCommands().isEmpty(), "An empty list derives no build"));
        }

        private static List<String> concat(List<String> first, List<String> second) {
            var all = new ArrayList<>(first);
            all.addAll(second);
            return all;
        }
    }

    @Nested
    @DisplayName("of an absent map")
    class AbsentMap {

        @Test
        @DisplayName("refuses instead of returning an empty set")
        void refusesAnAbsentMap() {
            var refusal = new BuildMapRefusal(BuildMapRefusal.Code.UNSEEDED, ".marshall/config/build-map.json",
                    Generators.nonBlankStrings().next());

            var outcome = DeriveVerification.derive(new BuildMapReader.Reading.Refused(refusal), owningModule(),
                    List.of("services/" + app + "/src/main/java/X.java"), Set.of(), validatingVerbs());

            var refused = assertInstanceOf(DeriveVerification.Outcome.Refused.class, outcome,
                    "An absent map refuses the derivation");
            assertAll("The refusal is the reader's own",
                    () -> assertEquals(BuildMapRefusal.Code.UNSEEDED, refused.refusal().code(),
                            "The refusal keeps the reader's code"),
                    () -> assertFalse(refused.refusal().diagnostic().isEmpty(),
                            "The refusal keeps its diagnostic"));
        }
    }

    @Nested
    @DisplayName("of the command order")
    class CommandOrder {

        @Test
        @DisplayName("sorts by domain, scope (whole tree first), module, verb alphabetically and kind")
        void sortsByDomainScopeModuleVerbAndKind() {
            var wholeTree = new VerificationPlan.Command("maven", VerificationPlan.Scope.WHOLE_TREE, null,
                    "compile", VerificationPlan.Kind.BUILD);
            var module = new VerificationPlan.Command("maven", VerificationPlan.Scope.MODULE, "mod", "compile",
                    VerificationPlan.Kind.BUILD);
            var moduleTests = new VerificationPlan.Command("maven", VerificationPlan.Scope.MODULE, "mod",
                    "module-tests", VerificationPlan.Kind.BUILD);
            var testCompile = new VerificationPlan.Command("maven", VerificationPlan.Scope.MODULE, "mod",
                    "test-compile", VerificationPlan.Kind.BUILD);
            var documentation = new VerificationPlan.Command("documentation", VerificationPlan.Scope.WHOLE_TREE,
                    null, "asciidoc.validate", VerificationPlan.Kind.DOMAIN);
            var commands = new ArrayList<>(List.of(moduleTests, testCompile, module, documentation, wholeTree));

            commands.sort(DeriveVerification.COMMAND_ORDER);

            assertAll("The comparator's total order",
                    () -> assertEquals(List.of(documentation, wholeTree, module, moduleTests, testCompile), commands,
                            "The order is domain, scope, module, verb and kind"),
                    () -> assertEquals("module-tests", commands.get(3).verb(),
                            "module-tests sorts before test-compile alphabetically"));
        }

        @Test
        @DisplayName("the guide's command order table is in the comparator's order")
        void guideOrderTableMatchesComparator() throws Exception {
            var guide = coreDiscoveryGuide();
            var lines = Files.readAllLines(guide, StandardCharsets.UTF_8);
            var rows = new ArrayList<VerificationPlan.Command>();
            var inTable = false;
            var seenMarker = false;
            for (var line : lines) {
                if (line.contains("[[derived-command-order]]")) {
                    seenMarker = true;
                    continue;
                }
                if (!seenMarker) {
                    continue;
                }
                if (line.startsWith("|===")) {
                    if (inTable) {
                        break;
                    }
                    inTable = true;
                    continue;
                }
                if (!inTable || !line.startsWith("|") || line.startsWith("|Domain")) {
                    continue;
                }
                var cells = line.substring(1).split("\\|", -1);
                rows.add(new VerificationPlan.Command(cells[0].strip(), VerificationPlan.Scope.valueOf(cells[1].strip()),
                        cells[2].isBlank() ? null : cells[2].strip(), cells[3].strip(),
                        VerificationPlan.Kind.valueOf(cells[4].strip())));
            }
            var sorted = new ArrayList<>(rows);
            sorted.sort(DeriveVerification.COMMAND_ORDER);

            assertAll("The guide table follows the comparator",
                    () -> assertTrue(rows.size() >= 6, "The guide table carries the sample commands"),
                    () -> assertTrue(rows.stream().anyMatch(row -> row.scope() == VerificationPlan.Scope.WHOLE_TREE),
                            "The guide table shows a whole-tree command"),
                    () -> assertTrue(rows.stream().anyMatch(row -> row.scope() == VerificationPlan.Scope.MODULE),
                            "The guide table shows a module command"),
                    () -> assertEquals(rows, sorted, "The guide table is sorted by the comparator"));
        }

        @Test
        @DisplayName("sorts a fixed list input by the comparator, so a removed sort fails the test")
        void ordersTheDerivedPlan() {
            var unsorted = List.of(
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.WHOLE_TREE, null, "verify",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.MODULE, app, "test-compile",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command("documentation", VerificationPlan.Scope.WHOLE_TREE, null,
                            "asciidoc.verify-links", VerificationPlan.Kind.DOMAIN),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.WHOLE_TREE, null, "compile",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.MODULE, app, "module-tests",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command("documentation", VerificationPlan.Scope.WHOLE_TREE, null,
                            "asciidoc.validate", VerificationPlan.Kind.DOMAIN),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.WHOLE_TREE, null, "module-tests",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.MODULE, app, "compile",
                            VerificationPlan.Kind.BUILD));

            var ordered = DeriveVerification.ordered(unsorted);

            var expected = List.of(
                    new VerificationPlan.Command("documentation", VerificationPlan.Scope.WHOLE_TREE, null,
                            "asciidoc.validate", VerificationPlan.Kind.DOMAIN),
                    new VerificationPlan.Command("documentation", VerificationPlan.Scope.WHOLE_TREE, null,
                            "asciidoc.verify-links", VerificationPlan.Kind.DOMAIN),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.WHOLE_TREE, null, "compile",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.WHOLE_TREE, null, "module-tests",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.WHOLE_TREE, null, "verify",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.MODULE, app, "compile",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.MODULE, app, "module-tests",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.MODULE, app, "test-compile",
                            VerificationPlan.Kind.BUILD));
            assertEquals(expected, ordered,
                    "The fixed list input is sorted by comparator");
        }

        @Test
        @DisplayName("sorts a derived plan mixing module and whole-tree commands of two domains in documented order")
        void derivedPlanCarriesTheDocumentedOrder() {
            var plan = derive(List.of("doc/guide.adoc", "pom.xml",
                            "services/" + app + "/src/main/java/X.java", "services/" + app + "/src/test/java/XTest.java"),
                    Set.of());

            var expected = List.of(
                    new VerificationPlan.Command("documentation", VerificationPlan.Scope.WHOLE_TREE, null,
                            "asciidoc.validate", VerificationPlan.Kind.DOMAIN),
                    new VerificationPlan.Command("documentation", VerificationPlan.Scope.WHOLE_TREE, null,
                            "asciidoc.verify-links", VerificationPlan.Kind.DOMAIN),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.WHOLE_TREE, null, "verify",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.MODULE, app, "compile",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.MODULE, app, "module-tests",
                            VerificationPlan.Kind.BUILD),
                    new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.MODULE, app, "test-compile",
                            VerificationPlan.Kind.BUILD));
            assertEquals(expected, plan.commands(),
                    "The mixed derived plan follows the documented order");
        }

        @Test
        @DisplayName("ranks whole-tree before module scope within one domain without the guide")
        void ranksSameDomainCommandsByScope() {
            var wholeTree = new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.WHOLE_TREE, null, "verify",
                    VerificationPlan.Kind.BUILD);
            var module = new VerificationPlan.Command(MAVEN, VerificationPlan.Scope.MODULE, app, "verify",
                    VerificationPlan.Kind.BUILD);
            var commands = new ArrayList<>(List.of(module, wholeTree));

            commands.sort(DeriveVerification.COMMAND_ORDER);

            assertAll("Same-domain commands rank whole-tree before module",
                    () -> assertEquals(List.of(wholeTree, module), commands,
                            "The scope order is fixed within one domain"),
                    () -> assertEquals(app, commands.get(1).module(), "The module-scoped command follows"));
        }

        private static Path coreDiscoveryGuide() {
            var source = DeriveVerificationTest.class.getProtectionDomain().getCodeSource();
            if (source == null) {
                throw new IllegalStateException("The code source of DeriveVerificationTest is unknown");
            }
            try {
                var location = Path.of(source.getLocation().toURI());
                for (var candidate = location; candidate != null; candidate = candidate.getParent()) {
                    var guide = candidate.resolve("pm-core").resolve("doc").resolve("developer")
                            .resolve("core-discovery.adoc");
                    if (Files.isRegularFile(guide)) {
                        return guide;
                    }
                }
                throw new IllegalStateException("core-discovery.adoc not found above " + location);
            } catch (URISyntaxException e) {
                throw new IllegalStateException("Cannot resolve the classpath location " + source.getLocation(), e);
            }
        }
    }
}
