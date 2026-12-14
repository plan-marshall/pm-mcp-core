/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role;

import de.cuioss.test.generator.Generators;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.EnrolledHarness;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.LoadedProfile;
import de.planmarshall.core.profile.ProfileSetKind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The fixtures of the role tests (test helper): one role artifact that passes validation and passes every validation row,
 * which a test mutates at one JSON Pointer; one harness profile; one enrolled harness; and a store-backed
 * {@link RoleEnvironment} whose values a test changes between two reads.
 * <p>
 * The fixtures name a generic harness and a generic role in the base document. A test that needs a role the specification
 * fixes by name (the judge, the steward) or a shipped fixture document names it explicitly; no fixture names a client
 * beyond the generic one.
 */
final class RoleFixtures {

    /** The role name of the base artifact. */
    static final String ROLE = "implement";

    // The drawn fixture values are assigned by reseed(), which every test class that reads them calls from its
    // @BeforeEach, so they are drawn inside the seed of the running test and a replay reproduces them.
    /** The harness of the base artifact: artifact harness, profile harness, enrollment and catalogue key. */
    static String HARNESS;
    /** The model of the base artifact: artifact model, efforts key, standard tier and catalogue entry. */
    static String MODEL;
    /** The digest of a resolved skill the fixture environment reports unless a test changes it. */
    static String SKILL_DIGEST;
    /** The digest of the fixture harness profile, in the {@code sha256:} form a verification record binds. */
    static String PROFILE_DIGEST;
    /** The frontier tier: the "f" prefix keeps it apart from MODEL, so the profile maps never collide. */
    static String FRONTIER_MODEL;
    /** The fast tier: the "s" prefix keeps it apart from MODEL, so the profile maps never collide. */
    static String FAST_MODEL;
    private static int CONTEXT_BUDGET;
    private static int IDLE_WAKEUPS;
    private static int MAX_HOLD_SECONDS;
    private static int MAX_RESUME_SECONDS;

    private RoleFixtures() {
    }

    /** Draws the fixture values of one test, inside the seed the generator controller set for it. */
    static void reseed() {
        HARNESS = "c" + CoreGenerators.lowerCaseWords(3, 12).next();
        MODEL = "m" + CoreGenerators.lowerCaseWords(3, 12).next();
        SKILL_DIGEST = "%064x".formatted(Generators.longs().next());
        PROFILE_DIGEST = "sha256:%064x".formatted(Generators.longs().next());
        FRONTIER_MODEL = "f" + CoreGenerators.lowerCaseWords(3, 12).next();
        FAST_MODEL = "s" + CoreGenerators.lowerCaseWords(3, 12).next();
        CONTEXT_BUDGET = Generators.integers(200_000, 900_000).next();
        IDLE_WAKEUPS = Generators.integers(1, 10).next();
        MAX_HOLD_SECONDS = Generators.integers(301, 3_600).next();
        MAX_RESUME_SECONDS = Generators.integers(601, 604_800).next();
    }

    /** Drops every drawn fixture value: the guard of the consumers, which must reseed before they read. */
    static void clearFixtures() {
        HARNESS = null;
        MODEL = null;
        SKILL_DIGEST = null;
        PROFILE_DIGEST = null;
        FRONTIER_MODEL = null;
        FAST_MODEL = null;
        CONTEXT_BUDGET = 0;
        IDLE_WAKEUPS = 0;
        MAX_HOLD_SECONDS = 0;
        MAX_RESUME_SECONDS = 0;
    }

    /** Refuses a read from a consumer that read the hub before its reseed, naming the missing call. */
    private static void requireSeeded() {
        if (HARNESS == null) {
            throw new IllegalStateException("the role fixture hub is unseeded: call RoleFixtures.reseed() first");
        }
    }

    /** @return an artifact that passes validation and every validation row */
    static RoleFixture valid() {
        requireSeeded();
        return new RoleFixture(base());
    }

    /** @return the base artifact as a document */
    static byte[] validBytes() {
        return valid().bytes();
    }

    private static Map<String, Object> base() {
        var root = new LinkedHashMap<String, Object>();
        root.put("format_version", 1);
        root.put("name", ROLE);
        root.put("description", Generators.letterStrings(10, 60).next());
        root.put("class", "read_only");
        root.put("tools", new ArrayList<>(List.of("pm_wait", "pm_state", "pm_do", "pm_skill", "pm_skill_file")));
        root.put("harness", HARNESS);
        root.put("model", MODEL);
        root.put("effort", null);
        root.put("form", "fresh");
        root.put("count", 2);
        root.put("skills", new ArrayList<>(List.of("skill://pm/role/implement/SKILL.md")));
        root.put("budget_floor_seconds", 300);
        return root;
    }

    /** @return the profile of the base harness, which runs every class and allows every model */
    static HarnessProfile harness() {
        return harness(HARNESS);
    }

    /**
     * @param harnessId a harness id
     * @return a profile of that harness that runs every class and allows every model
     */
    static HarnessProfile harness(String harnessId) {
        requireSeeded();
        return new HarnessProfile(harnessId, true, true, Set.of("*"),
                Map.of(RoleClass.WRITER, HarnessProfile.ToolSet.ENFORCED,
                        RoleClass.READ_ONLY, HarnessProfile.ToolSet.ADVISORY,
                        RoleClass.ZERO_TOOL, HarnessProfile.ToolSet.ENFORCED),
                Map.of(MODEL, List.of("medium", "high"), FRONTIER_MODEL, List.of("medium", "high"),
                        FAST_MODEL, List.of()),
                Map.of("frontier", FRONTIER_MODEL, "standard", MODEL, "fast", FAST_MODEL),
                CONTEXT_BUDGET, IDLE_WAKEUPS,
                new HarnessProfile.Resumability(true, MAX_HOLD_SECONDS, true, MAX_RESUME_SECONDS), "ask_user",
                PROFILE_DIGEST);
    }

    /**
     * @param kind the set the profile was read from
     * @return a loaded profile of the base harness whose document differs from the next draw's only in its launch
     */
    static LoadedProfile loaded(ProfileSetKind kind) {
        return loaded(HARNESS, kind);
    }

    /**
     * The profile document the digest tests read: it names every member the projection reads, with the seeded bounds the
     * fixture harness carries, so the same role resolves under it; the launch is the drawn member a document is told
     * apart by, because the projection ignores it.
     *
     * @param harnessId the harness id the document names
     * @param kind      the set the profile was read from
     * @return the profile value with the digest of that document; the verification record is elided, because the digest
     *         tests read the document's digest alone
     */
    static LoadedProfile loaded(String harnessId, ProfileSetKind kind) {
        requireSeeded();
        var document = """
                {"harness_id":"%s",
                 "launch":{"argv":["%s"]},
                 "tools":{"ask_user":"ask_user"},
                 "worker":{"eligible":true,"restricted_models":["*"],"idle_wakeups":%d},
                 "headless":{
                   "classes":{"writer":{"args":[],"tool_set":"enforced"},
                              "read_only":{"args":[],"tool_set":"advisory"},
                              "zero_tool":{"args":[]}},
                   "model_efforts":{"*":["medium","high"]},
                   "model_tiers":{"frontier":"%s","standard":"%s","fast":"%s"},
                   "context_budget_tokens":%d,
                   "resumability":{"hold":true,"max_hold_seconds":%d,
                     "resume":{"argv":["--resume","{{session_id}}"],"session_id":"/session",
                       "max_age_seconds":%d}}}}
                """.formatted(harnessId, "l" + CoreGenerators.lowerCaseWords(3, 10).next(), IDLE_WAKEUPS,
                FRONTIER_MODEL, MODEL, FAST_MODEL, CONTEXT_BUDGET, MAX_HOLD_SECONDS, MAX_RESUME_SECONDS);
        var bytes = document.getBytes(StandardCharsets.UTF_8);
        return new LoadedProfile(harnessId, kind, JsonDocument.parse(bytes, harnessId + ".json"), bytes,
                LoadedProfile.State.VERIFIED, null);
    }

    /**
     * @param harnessId a harness id
     * @param version  the exact version the harness reported
     * @return the enrolled build of that harness
     */
    static EnrolledHarness enrolled(String harnessId, String version) {
        requireSeeded();
        return new EnrolledHarness(harnessId, version,
                "sha256:" + "%064x".formatted(Generators.longs().next()));
    }

    /** @return the enrolled build of the base harness */
    static EnrolledHarness enrolled() {
        return enrolled(HARNESS, "1.4." + Generators.integers(0, 99).next());
    }

    /** @return a store-backed environment with the base harness, its enrolment and the base catalogue */
    static TestEnvironment environment() {
        requireSeeded();
        return new TestEnvironment();
    }

    /**
     * @param harness a harness id
     * @param models  the models it allows
     * @return the catalogue that allows exactly those models on that harness
     */
    static ModelCatalogue catalogue(String harness, String... models) {
        requireSeeded();
        return new ModelCatalogue(Map.of(harness, new LinkedHashSet<>(List.of(models))));
    }

    /** @return the catalogue that allows the base harness's base model */
    static ModelCatalogue catalogue() {
        return catalogue(HARNESS, MODEL);
    }

    /**
     * @param shipped the shipped role documents by role name
     * @return the sets with only a shipped set
     */
    static RoleSets shipped(Map<String, byte[]> shipped) {
        var entries = new LinkedHashMap<String, RoleSets.ShippedRole>();
        for (var entry : shipped.entrySet()) {
            entries.put(entry.getKey(), new RoleSets.ShippedRole(entry.getValue()));
        }
        return RoleSets.of(entries);
    }

    /** @return the shipped set of the base artifact alone */
    static RoleSets shippedValid() {
        return shipped(Map.of(ROLE, validBytes()));
    }

    /** A role artifact document a test mutates at one pointer. */
    static final class RoleFixture {

        private final Map<String, Object> root;

        private RoleFixture(Map<String, Object> root) {
            this.root = copy(root);
        }

        /**
         * @param pointer a JSON Pointer
         * @param value   the value to set; {@code null} sets JSON null
         * @return this fixture
         */
        RoleFixture set(String pointer, Object value) {
            var tokens = tokens(pointer);
            var parent = parent(tokens);
            var last = tokens.get(tokens.size() - 1);
            if (parent instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                var object = (Map<String, Object>) map;
                object.put(last, value);
            } else if (parent instanceof List<?> list) {
                @SuppressWarnings("unchecked")
                var elements = (List<Object>) list;
                elements.set(Integer.parseInt(last), value);
            }
            return this;
        }

        /**
         * @param pointer a JSON Pointer
         * @return this fixture without the value
         */
        RoleFixture remove(String pointer) {
            var tokens = tokens(pointer);
            var parent = parent(tokens);
            var last = tokens.get(tokens.size() - 1);
            if (parent instanceof Map<?, ?> map) {
                map.remove(last);
            } else if (parent instanceof List<?> list) {
                list.remove(Integer.parseInt(last));
            }
            return this;
        }

        /** @return the document, UTF-8 encoded */
        byte[] bytes() {
            return CanonicalJson.write(tree()).getBytes(StandardCharsets.UTF_8);
        }

        /** @return the document tree */
        JsonNode tree() {
            return node(root);
        }

        /** @return the artifact the fixture validates to */
        RoleArtifact artifact() {
            return RoleArtifactValidator.validate(bytes(), ROLE);
        }

        private Object parent(List<String> tokens) {
            Object current = root;
            for (var index = 0; index < tokens.size() - 1; index++) {
                current = child(current, tokens.get(index));
            }
            return current;
        }

        private static Object child(Object current, String token) {
            if (current instanceof Map<?, ?> map) {
                return map.get(token);
            }
            if (current instanceof List<?> list) {
                return list.get(Integer.parseInt(token));
            }
            throw new IllegalArgumentException("No value at '" + token + "'");
        }
    }

    private static List<String> tokens(String pointer) {
        return new ArrayList<>(List.of(pointer.substring(1).split("/", -1)));
    }

    static JsonNode node(Object value) {
        if (value == null) {
            return JsonNode.nullValue();
        }
        if (value instanceof Map<?, ?> map) {
            var members = new LinkedHashMap<String, JsonNode>();
            for (var entry : map.entrySet()) {
                members.put(String.valueOf(entry.getKey()), node(entry.getValue()));
            }
            return JsonNode.object(members);
        }
        if (value instanceof List<?> list) {
            return JsonNode.array(list.stream().map(RoleFixtures::node).toList());
        }
        if (value instanceof String text) {
            return JsonNode.string(text);
        }
        if (value instanceof Integer number) {
            return JsonNode.integer(number);
        }
        if (value instanceof Long number) {
            return JsonNode.integer(number);
        }
        if (value instanceof Double number) {
            return JsonNode.decimal(BigDecimal.valueOf(number));
        }
        if (value instanceof Boolean bool) {
            return JsonNode.bool(bool);
        }
        throw new IllegalArgumentException("Not a JSON value: " + value.getClass());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> copy(Map<String, Object> map) {
        var copy = new LinkedHashMap<String, Object>();
        for (var entry : map.entrySet()) {
            copy.put(entry.getKey(), copyValue(entry.getValue()));
        }
        return copy;
    }

    private static Object copyValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            return copy((Map<String, Object>) map);
        }
        if (value instanceof List<?> list) {
            var copy = new ArrayList<Object>();
            for (var element : list) {
                copy.add(copyValue(element));
            }
            return copy;
        }
        return value;
    }

    /**
     * The store-backed environment of the tests: every fact a role or task resolution reads, which a test changes between
     * two reads to prove that the value is read again.
     */
    static final class TestEnvironment implements RoleEnvironment {

        private final Map<String, HarnessProfile> profiles = new LinkedHashMap<>();
        private final Map<String, EnrolledHarness> enrolled = new LinkedHashMap<>();
        private final Map<String, String> skills = new LinkedHashMap<>();
        private final Set<String> unresolved = new LinkedHashSet<>();
        private final Map<String, String> weights = new LinkedHashMap<>();
        private ModelCatalogue machineCatalogue;
        private ModelCatalogue projectCatalogue;
        private RoleAssignments machineAssignments;
        private RoleAssignments projectAssignments;
        private MachineConfiguration machineConfiguration;
        private final Map<String, EffortValue> defaultEfforts = new LinkedHashMap<>();

        private TestEnvironment() {
            profiles.put(HARNESS, harness());
            enrolled.put(HARNESS, RoleFixtures.enrolled());
            machineCatalogue = RoleFixtures.catalogue();
            machineConfiguration = new MachineConfiguration(HARNESS);
            defaultEfforts.put("steward", new EffortValue("medium"));
        }

        TestEnvironment profile(String harnessId, HarnessProfile profile) {
            profiles.put(harnessId, profile);
            return this;
        }

        TestEnvironment enrolled(String harnessId, EnrolledHarness harness) {
            enrolled.put(harnessId, harness);
            return this;
        }

        TestEnvironment skill(String uri, String digest) {
            skills.put(uri, digest);
            return this;
        }

        TestEnvironment unresolvedSkill(String uri) {
            unresolved.add(uri);
            return this;
        }

        TestEnvironment weightsIdentity(String harnessId, String model, String identity) {
            weights.put(harnessId + "/" + model, identity);
            return this;
        }

        TestEnvironment machineCatalogue(ModelCatalogue catalogue) {
            this.machineCatalogue = catalogue;
            return this;
        }

        TestEnvironment projectCatalogue(ModelCatalogue catalogue) {
            this.projectCatalogue = catalogue;
            return this;
        }

        TestEnvironment machineAssignments(RoleAssignments assignments) {
            this.machineAssignments = assignments;
            return this;
        }

        TestEnvironment projectAssignments(RoleAssignments assignments) {
            this.projectAssignments = assignments;
            return this;
        }

        TestEnvironment machineConfiguration(MachineConfiguration configuration) {
            this.machineConfiguration = configuration;
            return this;
        }

        TestEnvironment defaultEffort(String role, String effort) {
            defaultEfforts.put(role, new EffortValue(effort));
            return this;
        }

        @Override
        public Optional<HarnessProfile> profile(String harnessId) {
            return Optional.ofNullable(profiles.get(harnessId));
        }

        @Override
        public Optional<EnrolledHarness> enrolledHarness(String harnessId) {
            return Optional.ofNullable(enrolled.get(harnessId));
        }

        @Override
        public Optional<ModelCatalogue> machineCatalogue() {
            return Optional.ofNullable(machineCatalogue);
        }

        @Override
        public Optional<ModelCatalogue> projectCatalogue() {
            return Optional.ofNullable(projectCatalogue);
        }

        @Override
        public Optional<RoleAssignments> machineAssignments() {
            return Optional.ofNullable(machineAssignments);
        }

        @Override
        public Optional<RoleAssignments> projectAssignments() {
            return Optional.ofNullable(projectAssignments);
        }

        @Override
        public Optional<MachineConfiguration> machineConfiguration() {
            return Optional.ofNullable(machineConfiguration);
        }

        @Override
        public Optional<EffortValue> defaultEffort(String role) {
            return Optional.ofNullable(defaultEfforts.get(role));
        }

        @Override
        public Optional<RoleSkill> resolveSkill(String uri) {
            if (unresolved.contains(uri)) {
                return Optional.empty();
            }
            var digest = skills.get(uri);
            if (digest != null) {
                return Optional.of(new RoleSkill(uri, digest));
            }
            return uri.startsWith("skill://pm/role/") || uri.startsWith("skill://pm/ext/")
                    ? Optional.of(new RoleSkill(uri, SKILL_DIGEST))
                    : Optional.empty();
        }

        @Override
        public Optional<String> weightsIdentity(String harnessId, String model) {
            return Optional.ofNullable(weights.get(harnessId + "/" + model));
        }
    }
}
