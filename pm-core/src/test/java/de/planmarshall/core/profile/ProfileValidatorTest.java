/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The client profile validator refuses every value that breaks the schema or a hardening rule, as a whole, with the
 * document and the JSON Pointer of the failing value (PM-CLIENT-5).
 * <p>
 * The contract of this class is the schema name, the rule-triggering values, the bounds and the refusal pointers; the
 * credential rule draws the file names below its locations from the generator, and the valid-value fixtures are chosen
 * for their shape.
 */
@EnableGeneratorController
@DisplayName("Client profile validation")
class ProfileValidatorTest {

    private static final String DOCUMENT = "profiles/acme-cli.json";

    /** The seven numeric figures of {@code headless.usage}, the wire contract; the model is a pointer beside them. */
    private static final List<String> USAGE_FIGURE_NAMES = List.of("input_tokens", "output_tokens", "cache_read",
            "cache_creation", "reasoning", "cost_usd", "tool_uses");

    @Test
    @DisplayName("the valid fixture loads")
    void validProfileLoads() {
        var profile = ProfileValidator.validate(ProfileFixtures.validBytes(), DOCUMENT, ProfileRules.none());

        assertAll(
                () -> assertEquals("acme-cli", ProfileValidator.harnessId(profile),
                        "harness id comes from the file name"),
                () -> assertEquals("Acme CLI", profile.member("display_name").flatMap(JsonNode::text).orElseThrow(),
                        "display name is read as text"));
    }

    @Test
    @DisplayName("inline settings load as null or as an object, and a server-owned key is refused")
    void inlineSettingsValidated() {
        var settings = new LinkedHashMap<String, Object>();
        settings.put("compaction", mapOf("auto", false));
        settings.put("providers.{{provider}}", mapOf("settings", mapOf("headerTimeout", 300)));
        var nullSettings = ProfileFixtures.valid().set("/headless/inline_settings", null);
        var object = ProfileFixtures.valid().set("/headless/agent_mode", "inline")
                .set("/headless/inline_settings", settings);
        var notAnObject = ProfileFixtures.valid().set("/headless/agent_mode", "inline")
                .set("/headless/inline_settings", List.of("auto"));
        var collidesAgent = ProfileFixtures.valid().set("/headless/agent_mode", "inline")
                .set("/headless/inline_settings", mapOf("agent", mapOf()));
        var collidesMcp = ProfileFixtures.valid().set("/headless/agent_mode", "inline")
                .set("/headless/inline_settings", mapOf("mcp", mapOf()));

        var nullBytes = nullSettings.bytes();
        var objectBytes = object.bytes();
        var notAnObjectBytes = notAnObject.bytes();
        var collidesAgentBytes = collidesAgent.bytes();
        var collidesMcpBytes = collidesMcp.bytes();
        var rules = ProfileRules.none();

        assertAll(
                () -> assertDoesNotThrow(() -> ProfileValidator.validate(nullBytes, DOCUMENT,
                        rules), "an inline settings null validates"),
                () -> assertDoesNotThrow(() -> ProfileValidator.validate(objectBytes, DOCUMENT, rules),
                        "an inline settings object validates"),
                () -> assertThrows(ProfileRefusal.class,
                        () -> ProfileValidator.validate(notAnObjectBytes, DOCUMENT, rules),
                        "an inline settings array is refused"),
                () -> assertThrows(ProfileRefusal.class,
                        () -> ProfileValidator.validate(collidesAgentBytes, DOCUMENT, rules),
                        "the server's agent key is refused"),
                () -> assertThrows(ProfileRefusal.class,
                        () -> ProfileValidator.validate(collidesMcpBytes, DOCUMENT, rules),
                        "the server's mcp key is refused"));
    }

    @Test
    @DisplayName("a malformed escape in a locator pointer is admitted by the bare slash check")
    void malformedEscapeInLocatorPointersIsAdmitted() {
        var malformed = "/a~2b";
        var turn = new LinkedHashMap<String, Object>();
        turn.put("match", List.of("result"));
        turn.put("stop_reason", null);
        var kinds = new LinkedHashMap<String, Object>();
        kinds.put("text", null);
        kinds.put("tool_call", null);
        kinds.put("tool_result", null);
        kinds.put("file_changed", null);
        kinds.put("turn", turn);
        var events = new LinkedHashMap<String, Object>();
        events.put("kind_pointer", malformed);
        events.put("kinds", kinds);
        var resume = new LinkedHashMap<String, Object>();
        resume.put("argv", List.of("--resume", "{{session_id}}"));
        resume.put("session_id", malformed);
        resume.put("max_age_seconds", 600);
        var document = ProfileFixtures.valid()
                .set("/headless/events", events)
                .set("/headless/resumability/resume", resume)
                .bytes();

        assertDoesNotThrow(() -> ProfileValidator.validate(document, DOCUMENT, ProfileRules.none()),
                "kind_pointer and session_id keep the bare slash check");
    }

    @Test
    @DisplayName("the harness id member is read from the document")
    void harnessIdIsRead() {
        // 'other-harness' is a contract fixture: a valid harness id that differs from the file name's 'acme-cli'
        var document = ProfileFixtures.valid().set("/harness_id", "other-harness").bytes();

        var profile = ProfileValidator.validate(document, DOCUMENT, ProfileRules.none());

        assertEquals("other-harness", ProfileValidator.harnessId(profile), "the harness id member is read");
    }

    @Test
    @DisplayName("a one-character harness id is refused by the registry's grammar")
    void oneCharacterHarnessIdRefused() {
        var document = ProfileFixtures.valid().set("/harness_id", "a").bytes();
        var rules = ProfileRules.none();

        var refusal = assertThrows(ProfileRefusal.class,
                () -> ProfileValidator.validate(document, DOCUMENT, rules),
                "a one-character harness id is refused");

        assertEquals("/harness_id", refusal.pointer(), "the refusal names the harness id");
    }

    @Test
    @DisplayName("a one-character bundled icon name is refused by the registry's grammar")
    void oneCharacterBundledIconRefused() {
        var icon = new LinkedHashMap<String, Object>();
        icon.put("form", "bundled");
        icon.put("source", null);
        icon.put("bundled", "a");
        var document = ProfileFixtures.valid().set("/icon", icon).bytes();
        var rules = ProfileRules.none();

        var refusal = assertThrows(ProfileRefusal.class,
                () -> ProfileValidator.validate(document, DOCUMENT, rules),
                "a one-character bundled icon name is refused");

        assertEquals("/icon/bundled", refusal.pointer(), "the refusal names the bundled icon");
    }

    static Stream<Arguments> loadDirectiveSlots() {
        return Stream.of(
                Arguments.of("pm_skill()", true, "a template without the slot is refused"),
                Arguments.of("pm_skill(uri=\"{{uri}}\")", false, "the slot exactly once loads"),
                Arguments.of("pm_skill(uri=\"{{uri}}\", again=\"{{uri}}\")", true, "the slot twice is refused"),
                Arguments.of("pm_skill(uri=\"{ {uri}}\")", true, "a slot split by a space is refused"),
                Arguments.of("pm_skill(uri=\"{{{uri}}}\")", true, "a slot between extra braces is refused"),
                Arguments.of("pm_skill(uri=\"{{uri}}}\")", true, "a closing brace after the slot is refused"));
    }

    @ParameterizedTest(name = "{2}")
    @MethodSource("loadDirectiveSlots")
    @DisplayName("the load directive names its skill through the literal slot exactly once")
    void loadDirectiveNeedsTheUriSlot(String template, boolean refused, String because) {
        // The literal '{{uri}}' is the contract: a near-synonym is a missing slot, not a second spelling.
        var bytes = ProfileFixtures.valid().set("/skill_loading/load_directive_template", template).bytes();
        var rules = ProfileRules.none();

        if (!refused) {
            assertDoesNotThrow(() -> ProfileValidator.validate(bytes, DOCUMENT, rules),
                    "a template with the slot exactly once loads");
            return;
        }
        var refusal = assertThrows(ProfileRefusal.class,
                () -> ProfileValidator.validate(bytes, DOCUMENT, rules), "a template without the one slot is refused");

        assertEquals("/skill_loading/load_directive_template", refusal.pointer(),
                "the refusal points at the directive template");
    }

    @Test
    @DisplayName("an icon of the form source is an https URL of an SVG or PNG file")
    void iconSourceAccepted() {
        var icon = new LinkedHashMap<String, Object>();
        icon.put("form", "source");
        icon.put("source", "https://example.test/icons/acme.svg");
        icon.put("bundled", null);
        var fixture = ProfileFixtures.valid().set("/icon", icon);

        ProfileValidator.validate(fixture.bytes(), DOCUMENT, ProfileRules.none());
    }

    @Test
    @DisplayName("code_signature and package_provenance with a signer load")
    void updateEvidenceAccepted() {
        for (var method : List.of("code_signature", "package_provenance")) {
            var fixture = ProfileFixtures.valid()
                    .set("/headless/update_evidence/method", method)
                    .set("/headless/update_evidence/signer", "Acme Corporation");

            ProfileValidator.validate(fixture.bytes(), DOCUMENT, ProfileRules.none());
        }
    }

    @Test
    @DisplayName("a threshold of the model id a/b below 10 000 is refused at the RFC 6901 pointer .../a~1b")
    void longContextThresholdPointerIsEscaped() {
        // the model id with a slash and the pointer escaping it as ~1 are the contract (RFC 6901)
        var bytes = ProfileFixtures.valid().set("/headless/long_context_thresholds", Map.of("a/b", 9999)).bytes();
        var rules = ProfileRules.none();

        var refusal = assertThrows(ProfileRefusal.class, () -> ProfileValidator.validate(bytes, DOCUMENT, rules),
                "a threshold below the minimum must be refused");

        assertEquals("/headless/long_context_thresholds/a~1b", refusal.pointer(),
                "the refusal names the escaped model id");
    }

    @Test
    @DisplayName("a usage model that is null or a JSON Pointer loads")
    void usageModelPointerAccepted() {
        var absent = ProfileFixtures.valid().set("/headless/usage/model", null);
        var pointer = ProfileFixtures.valid().set("/headless/usage/model", "/message/model");

        assertAll(
                () -> assertDoesNotThrow(() -> ProfileValidator.validate(absent.bytes(), DOCUMENT,
                        ProfileRules.none()), "a null model pointer loads"),
                () -> assertDoesNotThrow(() -> ProfileValidator.validate(pointer.bytes(), DOCUMENT,
                        ProfileRules.none()), "a JSON Pointer model loads"));
    }

    @Test
    @DisplayName("the usage figures stay the seven numeric names and the model is no figure")
    void usageFiguresStayNumeric() {
        // The seven names are the wire contract of the figures; the model is a pointer beside them.
        assertEquals(USAGE_FIGURE_NAMES, ProfileStages.USAGE_FIGURES, "the usage figures are the seven numeric names");
        assertFalse(ProfileStages.USAGE_FIGURES.contains("model"), "the model is no usage figure");
    }

    @Test
    @DisplayName("a profile whose MCP configuration is exclusive loads every class it declares")
    void exclusiveConfigurationLoadsEveryClass() {
        var fixture = ProfileFixtures.valid();

        var profile = ProfileValidator.validate(fixture.bytes(), DOCUMENT, ProfileRules.none());
        var classes = profile.member("headless").flatMap(headless -> headless.member("classes")).orElseThrow();

        assertTrue(classes.members().values().stream().noneMatch(JsonNode::isNull),
                "no declared class is left unconfigured");
    }

    @Nested
    @DisplayName("refuses as a whole")
    class Refusals {

        static Stream<Arguments> refusals() {
            return Stream.of(
                    Arguments.of(ProfileFixtures.valid().set("/headless/bogus", 1),
                            "/headless/bogus", "an undeclared member"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/long_context_thresholds",
                                    map("acme-frontier", 9_999)),
                            "/headless/long_context_thresholds/acme-frontier", "a threshold below 10 000"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/long_context_thresholds",
                                    map("acme-frontier", "many")),
                            "/headless/long_context_thresholds/acme-frontier", "a threshold that is no integer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/long_context_thresholds",
                                    map("acme-frontier", -1)),
                            "/headless/long_context_thresholds/acme-frontier", "a negative threshold"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/long_context_thresholds",
                                    map("m".repeat(129), 200_000)),
                            "/headless/long_context_thresholds/" + "m".repeat(129),
                            "a model id of 129 characters"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/long_context_thresholds",
                                    map("acme-frontier", 2_147_483_648L)),
                            "/headless/long_context_thresholds/acme-frontier", "a threshold above the int bound"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/long_context_thresholds", 200_000),
                            "/headless/long_context_thresholds", "a thresholds member that is no object"),
                    Arguments.of(ProfileFixtures.valid().remove("/headless/executable"),
                            "/headless/executable", "a missing member"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/agent_mode", "inline")
                                    .set("/headless/inline_settings", List.of("auto")),
                            "/headless/inline_settings", "an inline settings member that is no object"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/agent_mode", "inline")
                                    .set("/headless/inline_settings", map("agent", map())),
                            "/headless/inline_settings/agent", "an inline settings key overwriting the agent"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/agent_mode", "inline")
                                    .set("/headless/inline_settings", map("mcp", map())),
                            "/headless/inline_settings/mcp", "an inline settings key overwriting the MCP config"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/headless/agent_mode", "flags")
                                    .set("/headless/inline_settings", map("auto", false)),
                            "/headless/inline_settings", "inline settings without inline agent mode"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/install_locations/0", "relative/bin"),
                            "/headless/install_locations/0", "install_locations"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/install_hint", "Not A Key"),
                            "/headless/install_hint", "install_hint"),
                    Arguments.of(ProfileFixtures.valid().set("/icon", map("form", "source",
                                    "source", "http://example.test/icons/acme.svg", "bundled", null)),
                            "/icon/source", "icon.source over http"),
                    Arguments.of(ProfileFixtures.valid().set("/icon", map("form", "source",
                                    "source", "https://example.test/icons/acme.gif", "bundled", null)),
                            "/icon/source", "icon.source that is not SVG or PNG"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/resumability/resume",
                                    Map.of("argv", List.of("--resume"), "session_id", "/session",
                                            "max_age_seconds", 600)),
                            "/headless/resumability/resume/argv", "resume.argv without {{session_id}}"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/resumability/resume",
                                    Map.of("argv", List.of("--resume", "{{session_id}}", "{{session_id}}"),
                                            "session_id", "/session", "max_age_seconds", 600)),
                            "/headless/resumability/resume/argv", "resume.argv with {{session_id}} twice"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/headless/update_evidence/method", "code_signature"),
                            "/headless/update_evidence/signer", "code_signature without a signer"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/headless/update_evidence/method", "package_provenance"),
                            "/headless/update_evidence/signer", "package_provenance without a signer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/update_evidence/signer", "Acme"),
                            "/headless/update_evidence/signer", "none with a signer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/mcp_config/exclusive", false),
                            "/headless/classes", "a class on a non-exclusive configuration"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/supported_versions", "the newest"),
                            "/headless/supported_versions", "supported_versions"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/supported_versions", ">2.0.0 <1.0.0"),
                            "/headless/supported_versions", "an empty supported_versions range"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/supported_versions", ">=99999999999.0.0"),
                            "/headless/supported_versions", "a version component beyond an integer"),
                    Arguments.of(ProfileFixtures.valid().set("/harness_id", "Acme"),
                            "/harness_id", "harness_id"),
                    Arguments.of(ProfileFixtures.valid().set("/display_name", "Acme; drop table"),
                            "/display_name", "a sentence in a text a model reads"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/argv", List.of("https://example.test/acme")),
                            "/headless/argv/0", "a URL in argv"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/argv", List.of("/usr/bin/acme")),
                            "/headless/argv/0", "an absolute path in argv"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/env", Map.of("LD_PRELOAD", "libx.so")),
                            "/headless/env/LD_PRELOAD", "LD_PRELOAD in env"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/env", Map.of("ACME_API_TOKEN", "x")),
                            "/headless/env/ACME_API_TOKEN", "a credential-pattern variable in env"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/env", Map.of("ACME_URL", "https://x.test")),
                            "/headless/env/ACME_URL", "a URL in an env value"),
                    Arguments.of(ProfileFixtures.valid().set("/tools/read_file", "read file please"),
                            "/tools/read_file", "a sentence-like tool name"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/writable_paths/0", "~/.acme/../etc"),
                            "/headless/writable_paths/0", "a writable path with '..'"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/writable_paths/0", "~/.acme/"),
                            "/headless/writable_paths/0", "a writable path with a trailing slash"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/writable_paths/0", "~/.acme/."),
                            "/headless/writable_paths/0", "a writable path with a '.' segment"),
                    Arguments.of(ProfileFixtures.valid().set("/identity/version_pattern", "(?=acme)(acme)"),
                            "/identity/version_pattern", "a look-around in version_pattern"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/tool_result_limit_chars", 8000),
                            "/headless/tool_result_limit_chars", "a tool-result limit without resource tools"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/session_residue", "ephemeral")
                                    .set("/headless/resumability/resume", Map.of("argv", List.of(
                                                    "--resume", "{{session_id}}"), "session_id", "/session",
                                            "max_age_seconds", 600)),
                            "/headless/resumability/resume", "a resume on ephemeral session residue"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/headless/capabilities", List.of("extension_isolation")),
                            "/headless/classes/zero_tool",
                            "zero_tool without project_settings_control"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/headless/capabilities", List.of("project_settings_control")),
                            "/headless/classes", "writer without extension_isolation"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/headless/classes/writer/tool_set", "advisory")
                                    .set("/headless/classes/read_only/tool_set", "advisory"),
                            "/worker/restricted_models", "restricted_models without an enforced class"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/worker/restricted_models", List.of("acme-frontier")),
                            "/worker/restricted_models", "a tier model outside restricted_models"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/worker/ack_informational", true)
                                    .set("/worker/ack_deadline_seconds", 300),
                            "/worker/ack_deadline_seconds", "an informational acknowledgement deadline"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/connection/progress_resets_timeout", false)
                                    .set("/connection/bounded_wait_seconds", 240)
                                    .set("/connection/idle_timeout_seconds", 240),
                            "/connection/bounded_wait_seconds",
                            "a bounded wait closer than the margin to the idle timeout"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/connection/progress_resets_timeout", false)
                                    .set("/connection/idle_timeout_seconds", 300)
                                    .set("/connection/bounded_wait_seconds", 271),
                            "/connection/bounded_wait_seconds",
                            "a bounded wait 29 seconds below the idle timeout"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/models_probe",
                                    map("argv", List.of("acme", "models"), "format", "json", "pointer", null)),
                            "/headless/models_probe/pointer", "a JSON models probe without a pointer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/mcp_config/delivery", "file")
                                    .set("/headless/mcp_config/path", "../settings.json"),
                            "/headless/mcp_config/path", "an mcp_config.path with '..'"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/ident_ping", null),
                            "/headless/ident_ping", "an unknown headless member"),
                    Arguments.of(ProfileFixtures.valid().set("/display_name", "Acme\u0301"),
                            "/display_name", "a string that is not NFC"),
                    Arguments.of(ProfileFixtures.valid().set("/display_name", "Acme\u0001"),
                            "/display_name", "a control character in a string"),
                    Arguments.of(ProfileFixtures.valid().set("/display_name", "A".repeat(65)),
                            "/display_name", "a display name longer than 64 characters"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/data_home",
                                    map("variable", "XDG_DATA_HOME", "login_file", ".auth.json")),
                            "/headless/data_home/login_file", "a login file with a leading dot"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/weights_probe",
                                    map("source", "models_listing", "pointer", "/id", "argv", List.of("acme"),
                                            "pattern", null)),
                            "/headless/weights_probe/argv", "a models-listing weights probe with an argv"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/weights_probe",
                                    map("source", "models_listing", "pointer", "/id", "argv", null, "pattern", null,
                                            "bogus", 1)),
                            "/headless/weights_probe/bogus", "an unknown weights-probe member"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/weights_probe",
                                    map("source", "argv", "pointer", null, "argv", List.of("acme", "probe"),
                                            "pattern", "(id-\\d+)")),
                            "/headless/weights_probe/argv", "an argv weights probe without the model slot"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/events", map("kind_pointer", "/type",
                                    "kinds", map("text", null, "tool_call", null, "tool_result", null,
                                    "file_changed", null, "turn", map("match", List.of("result"))))),
                            "/headless/events/kinds/turn/stop_reason", "a turn without its stop reason"),
                    Arguments.of(ProfileFixtures.valid().set("/schema_version", 2),
                            "/schema_version", "another schema version"),
                    Arguments.of(ProfileFixtures.valid().set("/display_name", ""),
                            "/display_name", "an empty display name"),
                    Arguments.of(ProfileFixtures.valid().set("/min_daemon_version", "newest"),
                            "/min_daemon_version", "a minimum daemon version that is no version"),
                    Arguments.of(ProfileFixtures.valid().set("/icon", map("form", "source",
                                    "source", "https://example.test/icons/acme.svg", "bundled", "acme-icon")),
                            "/icon/bundled", "an icon of the form source with a bundled name"),
                    Arguments.of(ProfileFixtures.valid().set("/icon", map("form", "bundled",
                                    "source", "https://example.test/icons/acme.svg", "bundled", "acme-icon")),
                            "/icon/source", "an icon of the form bundled with a source URL"),
                    Arguments.of(ProfileFixtures.valid().set("/icon", map("form", "bundled",
                                    "source", null, "bundled", "Acme")),
                            "/icon/bundled", "a bundled icon name that is no name"),
                    Arguments.of(ProfileFixtures.valid().set("/icon", 1),
                            "/icon", "an icon that is no object"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/executable", "Acme"),
                            "/headless/executable", "an executable name that is no bare name"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/models_probe",
                                    map("argv", List.of("acme", "models"), "format", "lines", "pointer", "/id")),
                            "/headless/models_probe/pointer", "a line-wise models probe with a pointer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/weights_probe",
                                    map("source", "models_listing", "pointer", null, "argv", null, "pattern", null)),
                            "/headless/weights_probe/pointer", "a models-listing weights probe without a pointer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/weights_probe",
                                    map("source", "models_listing", "pointer", "id", "argv", null, "pattern", null)),
                            "/headless/weights_probe/pointer", "a models-listing pointer that is no pointer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/weights_probe",
                                    map("source", "models_listing", "pointer", "/id", "argv", null,
                                            "pattern", "(id)")),
                            "/headless/weights_probe/pattern", "a models-listing weights probe with a pattern"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/weights_probe",
                                    map("source", "argv", "pointer", "/id", "argv", List.of("acme", "{{model}}"),
                                            "pattern", "(id)")),
                            "/headless/weights_probe/pointer", "an argv weights probe with a pointer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/weights_probe",
                                    map("source", "argv", "pointer", null, "argv", null, "pattern", "(id)")),
                            "/headless/weights_probe/argv", "an argv weights probe without an argv"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/weights_probe",
                                    map("source", "argv", "pointer", null,
                                            "argv", List.of("acme", "{{model}}"), "pattern", null)),
                            "/headless/weights_probe/pattern", "an argv weights probe without a pattern"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/update_evidence/method", "code_signature")
                                    .set("/headless/update_evidence/signer", ""),
                            "/headless/update_evidence/signer", "an empty signer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/mcp_config/delivery", "file"),
                            "/headless/mcp_config/path", "a delivery file without a path"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/mcp_config/path", "settings.json"),
                            "/headless/mcp_config/path", "a delivery slot with a path"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/env", map("x-y", "1")),
                            "/headless/env/x-y", "an environment variable name that is no name"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/capabilities",
                                    List.of("project_settings_control", "extension_isolation", "bogus")),
                            "/headless/capabilities/2", "an undeclared capability"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/output/result_pointer", "result"),
                            "/headless/output/result_pointer", "a result pointer that is no pointer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/events", map("kind_pointer", "type",
                                    "kinds", map("text", null, "tool_call", null, "tool_result", null,
                                    "file_changed", null, "turn", map("match", List.of("result"),
                                    "stop_reason", "/stop_reason")))),
                            "/headless/events/kind_pointer", "a kind pointer that is no pointer"),
                    Arguments.of(callIdProfile("/a~2b"),
                            "/headless/events/kinds/tool_call/call_id", "a call id pointer that is no pointer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/events", map("kind_pointer", "/type",
                                    "blocks", map("pointer", "/content", "kind_pointer", "/type", "bogus", 1),
                                    "kinds", map("text", null, "tool_call", null, "tool_result", null,
                                    "file_changed", null, "turn", null))),
                            "/headless/events/blocks/bogus", "an unknown blocks member"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/events", map("kind_pointer", "/type",
                                    "blocks", map("pointer", "content", "kind_pointer", "/type"),
                                    "kinds", map("text", null, "tool_call", null, "tool_result", null,
                                    "file_changed", null, "turn", null))),
                            "/headless/events/blocks/pointer", "a blocks pointer that is no pointer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/events", map("kind_pointer", "/type",
                                    "blocks", map("pointer", "/content", "kind_pointer", "/a~2b"),
                                    "kinds", map("text", null, "tool_call", null, "tool_result", null,
                                    "file_changed", null, "turn", null))),
                            "/headless/events/blocks/kind_pointer", "a block kind pointer with a malformed escape"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/events", map("kind_pointer", "/type",
                                    "blocks", map("pointer", "/content"),
                                    "kinds", map("text", null, "tool_call", null, "tool_result", null,
                                    "file_changed", null, "turn", null))),
                            "/headless/events/blocks/kind_pointer", "blocks without its kind pointer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/events", map("kind_pointer", "/type",
                                    "blocks", null,
                                    "kinds", map("text", null, "tool_call", null, "tool_result", null,
                                    "file_changed", null, "turn", null))),
                            "/headless/events/blocks", "a null blocks member"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/endpoints", List.of("acme")),
                            "/headless/endpoints/0", "an endpoint without a port"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/endpoints", List.of("acme:0")),
                            "/headless/endpoints/0", "an endpoint with port zero"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/endpoints", List.of("acme:65536")),
                            "/headless/endpoints/0", "an endpoint beyond the port range"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/writable_paths/0", "/etc/acme"),
                            "/headless/writable_paths/0", "a writable path that is no home-relative path"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/data_home",
                                    map("variable", "x-y", "login_file", ".auth")),
                            "/headless/data_home/variable", "a data home variable that is no name"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/data_home",
                                    map("variable", "LD_PRELOAD", "login_file", ".auth")),
                            "/headless/data_home/variable", "a data home that relocates a job variable"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/resumability/max_hold_seconds", null)
                                    .set("/headless/resumability/hold", true),
                            "/headless/resumability/max_hold_seconds", "a hold without its max_hold_seconds"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/resumability/resume",
                                    map("argv", List.of("--resume", "{{session_id}}"), "session_id", "session",
                                            "max_age_seconds", 600)),
                            "/headless/resumability/resume/session_id", "a resume session_id that is no pointer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/resumability/resume",
                                    map("argv", List.of("--resume", "{{session_id}}"), "session_id", "/session",
                                            "max_age_seconds", 60)),
                            "/headless/resumability/resume/max_age_seconds",
                            "a resume max_age_seconds below the bound"),
                    Arguments.of(ProfileFixtures.valid().set("/connection/transport", "http"),
                            "/connection/transport", "a transport that is not stdio"),
                    Arguments.of(ProfileFixtures.valid().set("/headless", null),
                            "/worker/eligible", "an eligible harness without a headless block"),
                    Arguments.of(ProfileFixtures.valid().set("/worker/ack_informational", true),
                            "/worker/ack_deadline_seconds", "an informational acknowledgement without a deadline"),
                    Arguments.of(ProfileFixtures.valid().set("/worker/restricted_models", null),
                            "/worker/restricted_models", "an enforced class without restricted_models"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/detection/process_markers", List.of("x-y")),
                            "/detection/process_markers/0", "a process marker that is no variable"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/detection/reaches", List.of("command", "command")),
                            "/detection/reaches/1", "a reach that occurs twice"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/detection/primary_signals/0/variable", "x-y"),
                            "/detection/primary_signals/0/variable", "a signal variable that is no variable"),
                    Arguments.of(ProfileFixtures.valid().set("/identity/version_pattern", null),
                            "/identity", "a version probe without its pattern"),
                    Arguments.of(ProfileFixtures.valid().set("/display_name", "Acme\nCLI"),
                            "/display_name", "a display name that is no single line"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/argv", List.of("--task", "{{bogus}}")),
                            "/headless/argv/1", "an argv placeholder that is not closed"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/argv", List.of("--task", "")),
                            "/headless/argv/1", "an empty argv item"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/argv", List.of("~/acme")),
                            "/headless/argv/0", "a home path in argv"),
                    Arguments.of(ProfileFixtures.valid().set("/identity/version_pattern", "a".repeat(129)),
                            "/identity/version_pattern", "a version pattern longer than 128 characters"),
                    Arguments.of(ProfileFixtures.valid().set("/identity/version_pattern", "(a)\\1"),
                            "/identity/version_pattern", "a version pattern with a backreference"),
                    Arguments.of(ProfileFixtures.valid().set("/identity/version_pattern", "acme"),
                            "/identity/version_pattern", "a version pattern without a capture group"),
                    Arguments.of(ProfileFixtures.valid().set("/harness_id", 1),
                            "/harness_id", "a harness id that is no string"),
                    Arguments.of(ProfileFixtures.valid().set("/schema_version", "1"),
                            "/schema_version", "a schema version that is no integer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/tool_result_limit_chars", 1),
                            "/headless/tool_result_limit_chars", "a tool-result limit below the bound"),
                    Arguments.of(ProfileFixtures.valid().set("/worker/eligible", "yes"),
                            "/worker/eligible", "an eligibility that is no boolean"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/agent_mode", "bogus"),
                            "/headless/agent_mode", "an undeclared agent mode"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/headless/classes", map("writer", null, "read_only", null, "zero_tool", null))
                                    .set("/headless/capabilities", 1),
                            "/headless/capabilities", "capabilities that are no array"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/endpoints", List.of()),
                            "/headless/endpoints", "an empty endpoint list"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/headless/classes", map("writer", null, "read_only", null, "zero_tool", null))
                                    .set("/headless/capabilities", List.of("")),
                            "/headless/capabilities/0", "an empty capability"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/headless/classes", map("writer", null, "read_only", null, "zero_tool", null))
                                    .set("/headless/capabilities", List.of("ephemeral", "ephemeral")),
                            "/headless/capabilities/1", "a capability that occurs twice"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/tools/idioms", map("lint", map("disposition", "bogus",
                                            "replacement", null))),
                            "/tools/idioms/lint/disposition", "an undeclared idiom disposition"),
                    Arguments.of(ProfileFixtures.valid()
                                    .set("/tools/idioms", map("lint", map("disposition", "rewrite", "replacement",
                                            "x;y"))),
                            "/tools/idioms/lint/replacement", "an idiom replacement a model cannot read"),
                    Arguments.of(ProfileFixtures.valid().remove("/headless/usage/model"),
                            "/headless/usage/model", "a usage block without the model member"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/usage/model", 1),
                            "/headless/usage/model", "a model that is no string"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/usage/model", "message/model"),
                            "/headless/usage/model", "a model that is no JSON Pointer"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/usage/model", "/message/~2model"),
                            "/headless/usage/model", "a model pointer with a malformed escape"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/output/result_pointer", "/result/~2x"),
                            "/headless/output/result_pointer", "a result pointer with a malformed escape"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/usage/model", "/" + "a".repeat(256)),
                            "/headless/usage/model", "a model pointer longer than 256 characters"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/usage/model", "not_applicable"),
                            "/headless/usage/model", "a model declared not applicable"),
                    Arguments.of(ProfileFixtures.valid().set("/headless/usage/bogus", "/message/model"),
                            "/headless/usage/bogus", "an unknown member of the usage block"));
        }

        @Test
        @DisplayName("the optional blocks and every alternative form load")
        void acceptedExtensions() {
            var idioms = ProfileFixtures.valid()
                    .set("/tools/idioms", map("lint", map("disposition", "rewrite", "replacement", "replace x")));
            var efforts = ProfileFixtures.valid()
                    .set("/headless/model_efforts", map("acme-frontier", List.of("high")));
            var budget = ProfileFixtures.valid().set("/headless/context_budget_tokens", 20000);
            var thresholdsAbsent = ProfileFixtures.valid();
            var thresholdsEmpty = ProfileFixtures.valid().set("/headless/long_context_thresholds", map());
            var thresholdsOne = ProfileFixtures.valid()
                    .set("/headless/long_context_thresholds", map("acme-frontier", 200_000));
            var thresholdsSeveral = ProfileFixtures.valid().set("/headless/long_context_thresholds",
                    map("acme-frontier", 200_000, "acme-standard", 128_000));
            var thresholdsBoundary = ProfileFixtures.valid()
                    .set("/headless/long_context_thresholds", map("m".repeat(128), 10_000));
            var thresholdsMaximum = ProfileFixtures.valid()
                    .set("/headless/long_context_thresholds", map("acme-frontier", Integer.MAX_VALUE));
            var models = ProfileFixtures.valid().set("/headless/models_probe",
                    map("argv", List.of("acme", "models"), "format", "json", "pointer", "/id"));
            var hold = ProfileFixtures.valid().set("/headless/resumability/hold", true)
                    .set("/headless/resumability/max_hold_seconds", 120);
            var prefix = ProfileFixtures.valid()
                    .set("/headless/model_tiers", map("frontier", "acme/frontier", "standard", "acme/standard",
                            "fast", "acme/fast"))
                    .set("/worker/restricted_models", List.of("acme/*"));
            var signal = ProfileFixtures.valid().set("/detection/primary_signals/0/equals", "acme");
            var ports = ProfileFixtures.valid().set("/headless/endpoints", List.of("acme:1", "acme:65535"));

            assertAll("The optional blocks and alternative forms load",
                    () -> ProfileValidator.validate(idioms.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(efforts.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(budget.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(thresholdsAbsent.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(thresholdsEmpty.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(thresholdsOne.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(thresholdsSeveral.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(thresholdsBoundary.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(thresholdsMaximum.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(models.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(hold.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(prefix.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(signal.bytes(), DOCUMENT, ProfileRules.none()),
                    () -> ProfileValidator.validate(ports.bytes(), DOCUMENT, ProfileRules.none()));
        }

        static Stream<Arguments> dispositionOnlyIdioms() {
            return Stream.of(
                    Arguments.of("preserve", map("lint", map("disposition", "preserve"))),
                    Arguments.of("omit", map("lint", map("disposition", "omit"))),
                    Arguments.of("rewrite without replacement", map("lint", map("disposition", "rewrite"))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("dispositionOnlyIdioms")
        @DisplayName("an idiom with only a disposition validates")
        void acceptsDispositionOnlyIdioms(String label, Map<String, Object> idioms) {
            var profile = ProfileFixtures.valid().set("/tools/idioms", idioms);

            assertDoesNotThrow(() -> ProfileValidator.validate(profile.bytes(), DOCUMENT, ProfileRules.none()),
                    "the disposition-only idiom validates");
        }

        @Test
        @DisplayName("a bounded wait exactly 30 seconds below the idle timeout loads without progress frames")
        void marginBoundaryAccepted() {
            var exactly = ProfileFixtures.valid()
                    .set("/connection/progress_resets_timeout", false)
                    .set("/connection/idle_timeout_seconds", 300)
                    .set("/connection/bounded_wait_seconds", 270);
            var progress = ProfileFixtures.valid()
                    .set("/connection/progress_resets_timeout", true)
                    .set("/connection/idle_timeout_seconds", 480)
                    .set("/connection/bounded_wait_seconds", 480);
            var longest = ProfileFixtures.valid()
                    .set("/connection/progress_resets_timeout", true)
                    .set("/connection/bounded_wait_seconds", 3_600);
            var atMargin = ProfileValidator.validate(exactly.bytes(), DOCUMENT, ProfileRules.none());
            var withProgress = ProfileValidator.validate(progress.bytes(), DOCUMENT, ProfileRules.none());
            var longWait = ProfileValidator.validate(longest.bytes(), DOCUMENT, ProfileRules.none());

            assertAll("the connection boundaries",
                    () -> assertAll("a bounded wait exactly at idle minus 30 loads",
                            () -> assertEquals(300, connectionValue(atMargin, "idle_timeout_seconds"),
                                    "the loaded idle timeout is the case's"),
                            () -> assertEquals(270, connectionValue(atMargin, "bounded_wait_seconds"),
                                    "the loaded bounded wait is the margin below")),
                    () -> assertAll("progress frames admit a wait equal to the idle timeout",
                            () -> assertEquals(480, connectionValue(withProgress, "idle_timeout_seconds"),
                                    "the loaded idle timeout is the case's"),
                            () -> assertEquals(480, connectionValue(withProgress, "bounded_wait_seconds"),
                                    "the loaded bounded wait is the idle timeout")),
                    () -> assertEquals(3_600, connectionValue(longWait, "bounded_wait_seconds"),
                            "the longest bounded wait loads with progress"));
        }

        @Test
        @DisplayName("an eligible harness without a headless block is refused naming the harness")
        void headlessBlockRefusalWording() {
            var fixture = ProfileFixtures.valid().set("/headless", null);
            var bytes = fixture.bytes();
            var rules = ProfileRules.none();

            var refusal = assertThrows(ProfileRefusal.class,
                    () -> ProfileValidator.validate(bytes, DOCUMENT, rules),
                    "An eligible harness without a headless block is refused");

            assertEquals("an eligible harness has a headless block", refusal.detail(),
                    "the refusal names the eligible harness");
        }

        @Test
        @DisplayName("the margin refusal says the bounded wait must be at least the margin below the idle timeout")
        void marginRefusalWording() {
            var fixture = ProfileFixtures.valid()
                    .set("/connection/progress_resets_timeout", false)
                    .set("/connection/idle_timeout_seconds", 300)
                    .set("/connection/bounded_wait_seconds", 271);
            var bytes = fixture.bytes();
            var rules = ProfileRules.none();

            var refusal = assertThrows(ProfileRefusal.class,
                    () -> ProfileValidator.validate(bytes, DOCUMENT, rules),
                    "A bounded wait above the margin is refused");

            assertEquals("the bounded wait 271 must be at least 30 seconds below the idle timeout 300 without "
                    + "progress frames", refusal.detail(), "the margin refusal states the lower bound");
        }

        /** The value the loaded document carries at {@code /connection/<member>}. */
        private static long connectionValue(JsonNode profile, String member) {
            return profile.member("connection")
                    .flatMap(connection -> connection.member(member))
                    .map(JsonNode::integerValue)
                    .orElseThrow()
                    .getAsLong();
        }

        /** A map that, unlike {@link Map#of}, admits a null value. */
        private static Map<String, Object> map(Object... pairs) {
            var map = new LinkedHashMap<String, Object>();
            for (var index = 0; index < pairs.length; index += 2) {
                map.put((String) pairs[index], pairs[index + 1]);
            }
            return map;
        }

        @ParameterizedTest(name = "{2} -> {1}")
        @MethodSource("refusals")
        @DisplayName("a failing value refuses the profile with its document and pointer")
        void refuses(ProfileFixtures.ProfileFixture fixture, String pointer, String because) {
            var bytes = fixture.bytes();
            var rules = ProfileRules.none();
            var refusal = assertThrows(ProfileRefusal.class,
                    () -> ProfileValidator.validate(bytes, DOCUMENT, rules), "the failing value refuses the profile");

            assertAll(
                    () -> assertEquals(ProfileRefusal.Outcome.PROFILE_INVALID, refusal.outcome(),
                            "the refusal's outcome is profile invalid"),
                    () -> assertEquals(DOCUMENT, refusal.document(), "the refusal names the refused document"),
                    () -> assertEquals(pointer, refusal.pointer(), "the refusal points at the failing value"));
        }
    }

    /**
     * Two slots of one launch argument never touch: the composed vector check bounds a slot by the literal after it, so
     * an argument whose slot ends where the next begins has no literal to bound it (PM-CLIENT-5, PM-EXEC-5).
     */
    @Nested
    @DisplayName("two slots in one launch argument")
    class AdjacentSlots {

        // The argument shapes are the contract: two placeholders that touch, and the controls that keep them apart.
        static Stream<Arguments> adjacentArguments() {
            return Stream.of(
                    Arguments.of("/headless/argv/1", "{{prompt_file}}{{model}}"),
                    Arguments.of("/headless/argv/1", "--task={{prompt_file}}{{effort}}.md"),
                    Arguments.of("/headless/classes/writer/args/1", "{{tools}}{{tools}}"),
                    Arguments.of("/headless/classes/zero_tool/args/1", "--zero={{tools}}{{tools}}"),
                    Arguments.of("/identity/version_probe/0", "{{model}}{{effort}}"),
                    Arguments.of("/headless/auth_probe/argv/2", "--status={{tools}}{{tools}}"));
        }

        static Stream<Arguments> separatedArguments() {
            return Stream.of(
                    Arguments.of("/headless/argv/1", "{{prompt_file}}"),
                    Arguments.of("/headless/argv/1", "{{prompt_file}}-{{model}}"),
                    Arguments.of("/headless/argv/1", "{{model}}-{{effort}}"),
                    Arguments.of("/headless/classes/writer/args/1", "--tools={{tools}}"));
        }

        @ParameterizedTest(name = "{1}")
        @MethodSource("adjacentArguments")
        @DisplayName("an argument with two adjacent slots is refused at its pointer, naming the adjacency")
        void adjacentSlotsAreRefused(String pointer, String argument) {
            var bytes = ProfileFixtures.valid().set(pointer, argument).bytes();
            var rules = ProfileRules.none();

            var refusal = assertThrows(ProfileRefusal.class, () -> ProfileValidator.validate(bytes, DOCUMENT, rules),
                    "an argument with adjacent slots is refused");

            assertAll("the adjacent-slot refusal",
                    () -> assertEquals(ProfileRefusal.Outcome.PROFILE_INVALID, refusal.outcome(),
                            "the refusal's outcome is profile invalid"),
                    () -> assertEquals(pointer, refusal.pointer(), "the refusal points at the argument"),
                    () -> assertTrue(refusal.detail().contains("adjacent"), "the reason names the adjacency"));
        }

        @ParameterizedTest(name = "{1}")
        @MethodSource("separatedArguments")
        @DisplayName("one slot per argument, or slots separated by a literal, load")
        void separatedSlotsLoad(String pointer, String argument) {
            var bytes = ProfileFixtures.valid().set(pointer, argument).bytes();

            assertDoesNotThrow(() -> ProfileValidator.validate(bytes, DOCUMENT, ProfileRules.none()),
                    "an argument without adjacent slots loads");
        }

        // The value shape is the contract: two placeholders that touch, in an environment value instead of an argument.
        @Test
        @DisplayName("an environment value with two adjacent slots loads, because the composed vector never carries it")
        void adjacentSlotsInAnEnvironmentValueLoad() {
            var bytes = ProfileFixtures.valid().set("/headless/env", Map.of("ACME_MODE", "{{model}}{{effort}}")).bytes();

            assertDoesNotThrow(() -> ProfileValidator.validate(bytes, DOCUMENT, ProfileRules.none()),
                    "an env value with adjacent slots loads");
        }

        // The resume argv is a launch argument list that never enters the composed vector, and is checked like one.
        @Test
        @DisplayName("the resume argv with two adjacent slots is refused at its pointer")
        void adjacentSlotsInResumeArgvAreRefused() {
            var resume = new LinkedHashMap<String, Object>();
            resume.put("argv", List.of("--resume", "{{session_id}}{{model}}"));
            resume.put("session_id", "/session");
            resume.put("max_age_seconds", 600);
            var bytes = ProfileFixtures.valid().set("/headless/resumability/resume", resume).bytes();
            var rules = ProfileRules.none();

            var refusal = assertThrows(ProfileRefusal.class, () -> ProfileValidator.validate(bytes, DOCUMENT, rules),
                    "the resume argv with adjacent slots is refused");

            assertAll("the resume-argv adjacency",
                    () -> assertEquals("/headless/resumability/resume/argv/1", refusal.pointer(),
                            "the refusal points at the resume argument"),
                    () -> assertTrue(refusal.detail().contains("adjacent"), "the reason names the adjacency"));
        }

        // The value shape is the contract: both slots of unknown value, so the check cannot bound the first from the
        // right (the known values are model and cwd only).
        @Test
        @DisplayName("two slots of unknown value separated by a literal are refused, because the split cannot be read back")
        void unknownSlotsSeparatedByALiteralAreRefused() {
            var bytes = ProfileFixtures.valid().set("/headless/argv", List.of("--task",
                    "{{prompt_file}}-{{result_schema}}")).bytes();
            var rules = ProfileRules.none();

            var refusal = assertThrows(ProfileRefusal.class, () -> ProfileValidator.validate(bytes, DOCUMENT, rules),
                    "two unknown-value slots separated by a literal are refused");

            assertAll("the unknown-separated-slot refusal",
                    () -> assertEquals("/headless/argv/1", refusal.pointer(),
                            "the refusal points at the argument"),
                    () -> assertTrue(refusal.detail().contains("unknown value"),
                            "the reason names the unreadable split"));
        }
    }

    @Test
    @DisplayName("an empty class args is a schema-valid launch, and a turn carries a null or a pointer stop reason")
    void emptyArgsAndBothStopReasonsAccepted() {
        for (var stopReason : new Object[]{null, "/stop_reason"}) {
            var fixture = ProfileFixtures.valid()
                    .set("/headless/classes/writer/args", new ArrayList<>())
                    .set("/headless/events", mapOf("kind_pointer", "/type", "kinds", mapOf("text", null,
                            "tool_call", null, "tool_result", null, "file_changed", null, "turn",
                            mapOf("match", List.of("result"), "stop_reason", stopReason))));

            ProfileValidator.validate(fixture.bytes(), DOCUMENT, ProfileRules.none());
        }
    }

    @Test
    @DisplayName("an events mapping loads with an optional blocks member and its two pointers")
    void blocksAccepted() {
        var withBlocks = ProfileFixtures.valid().set("/headless/events", mapOf("kind_pointer", "/type",
                "blocks", mapOf("pointer", "/message/content", "kind_pointer", "/type"),
                "kinds", mapOf("text", null, "tool_call", null, "tool_result", null, "file_changed", null,
                "turn", null))).bytes();

        assertDoesNotThrow(() -> ProfileValidator.validate(withBlocks, DOCUMENT, ProfileRules.none()),
                "the optional blocks member loads with its two pointers");
    }

    @Test
    @DisplayName("a tool call and its result load with a call id pointer, and no other kind does")
    void callIdPointerAccepted() {
        var turnWithId = ProfileFixtures.valid().set("/headless/events", mapOf("kind_pointer", "/type", "kinds",
                mapOf("text", null, "tool_call", null, "tool_result", null, "file_changed", null, "turn",
                        mapOf("match", List.of("result"), "stop_reason", null, "call_id", "/id")))).bytes();
        var declared = callIdProfile("/id").bytes();
        var rules = ProfileRules.none();

        assertAll(
                () -> assertDoesNotThrow(() -> ProfileValidator.validate(declared, DOCUMENT, rules),
                        "the optional pointer loads in both kinds"),
                () -> assertThrows(ProfileRefusal.class, () -> ProfileValidator.validate(turnWithId, DOCUMENT, rules),
                        "a turn declares no call id pointer"));
    }

    /** @return a profile whose tool call points to its id with the given pointer and whose result with a valid one */
    private static ProfileFixtures.ProfileFixture callIdProfile(String pointer) {
        return ProfileFixtures.valid().set("/headless/events", mapOf("kind_pointer", "/type", "kinds",
                mapOf("text", null, "tool_call",
                        mapOf("match", List.of("tool_use"), "tool", "/name", "target", List.of(), "call_id", pointer),
                        "tool_result",
                        mapOf("match", List.of("tool_result"), "size", "/size", "is_error", null, "call_id", "/id"),
                        "file_changed", null, "turn", null)));
    }

    @Test
    @DisplayName("both forms of the weights probe load")
    void weightsProbeAccepted() {
        var listing = ProfileFixtures.valid().set("/headless/weights_probe",
                mapOf("source", "models_listing", "pointer", "/weights/id", "argv", null, "pattern", null));
        var argv = ProfileFixtures.valid().set("/headless/weights_probe",
                mapOf("source", "argv", "pointer", null, "argv", List.of("acme", "weights", "{{model}}"),
                        "pattern", "(id-\\d+)"));

        ProfileValidator.validate(listing.bytes(), DOCUMENT, ProfileRules.none());
        ProfileValidator.validate(argv.bytes(), DOCUMENT, ProfileRules.none());
    }

    private static Map<String, Object> mapOf(Object... pairs) {
        var map = new LinkedHashMap<String, Object>();
        for (var index = 0; index < pairs.length; index += 2) {
            map.put((String) pairs[index], pairs[index + 1]);
        }
        return map;
    }

    @Test
    @DisplayName("a repeated path segment is a value, not an unchecked failure")
    void repeatedPathSegmentAccepted() {
        var fixture = ProfileFixtures.valid().set("/headless/writable_paths/0", "~/.cache/acme/acme");

        ProfileValidator.validate(fixture.bytes(), DOCUMENT, ProfileRules.none());
    }

    @Test
    @DisplayName("a number beyond the scale and precision bound is refused")
    void oversizedDecimalRefused() {
        var document = "{\"x\":1e1001}".getBytes(StandardCharsets.UTF_8);

        var refusal = assertThrows(ProfileRefusal.class,
                () -> JsonDocument.parse(document, DOCUMENT), "oversized decimal is refused");

        assertEquals("/x", refusal.pointer(), "refusal points at the number");
    }

    @Test
    @DisplayName("a writable path that covers a managed bundle file is refused")
    void managedPathRefused() {
        var rules = new ProfileRules(Set.of("~/.acme/settings.json"), Set.of());
        var fixture = ProfileFixtures.valid().set("/headless/writable_paths/0", "~/.acme");
        var bytes = fixture.bytes();

        var refusal = assertThrows(ProfileRefusal.class,
                () -> ProfileValidator.validate(bytes, DOCUMENT, rules), "managed bundle path is refused");

        assertEquals("/headless/writable_paths/0", refusal.pointer(), "refusal points at writable path");
    }

    @Test
    @DisplayName("a harness home is never a writable path as a whole")
    void harnessHomeRefused() {
        var rules = new ProfileRules(Set.of(), Set.of("~/.acme"));
        var fixture = ProfileFixtures.valid().set("/headless/writable_paths/0", "~/.acme");
        var bytes = fixture.bytes();

        var refusal = assertThrows(ProfileRefusal.class,
                () -> ProfileValidator.validate(bytes, DOCUMENT, rules), "harness home path is refused");

        assertEquals("/headless/writable_paths/0", refusal.pointer(), "refusal points at harness home");
    }

    @Test
    @DisplayName("a document written with the old client_id member is read as the harness id")
    void legacyClientIdIsRead() {
        var document = new String(ProfileFixtures.validBytes(), StandardCharsets.UTF_8)
                .replace("\"harness_id\"", "\"client_id\"").getBytes(StandardCharsets.UTF_8);

        var profile = ProfileValidator.validate(document, DOCUMENT, ProfileRules.none());

        assertEquals("acme-cli", ProfileValidator.harnessId(profile),
                "the old member is read as the harness id");
    }

    @Test
    @DisplayName("a document that carries both id members is refused at the canonical member")
    void bothIdMembersRefused() {
        var document = ProfileFixtures.valid().set("/client_id", "acme-cli").bytes();
        var rules = ProfileRules.none();

        var refusal = assertThrows(ProfileRefusal.class,
                () -> ProfileValidator.validate(document, DOCUMENT, rules),
                "both id members are refused");

        assertEquals("/harness_id", refusal.pointer(), "the refusal names the canonical member");
    }

    @Test
    @DisplayName("a member twice is refused by the reader")
    void duplicateMemberRefused() {
        var document = "{\"schema_version\":1,\"schema_version\":1}".getBytes(StandardCharsets.UTF_8);

        var rules = ProfileRules.none();
        var refusal = assertThrows(ProfileRefusal.class,
                () -> ProfileValidator.validate(document, DOCUMENT, rules), "duplicate member is refused");

        assertAll(
                () -> assertEquals(ProfileRefusal.Outcome.PROFILE_INVALID, refusal.outcome(),
                        "duplicate member is profile invalid"),
                () -> assertEquals("/schema_version", refusal.pointer(), "refusal points at schema_version"));
    }

    @Nested
    @DisplayName("the readable paths and the credential-location rule")
    class CredentialRule {

        private static final String READABLE = "/headless/readable_paths";
        private static final String WRITABLE = "/headless/writable_paths/0";

        private static Stream<Arguments> refusedEntries() {
            return Stream.of(
                    Arguments.of("~/.ssh/" + CoreGenerators.lowerCaseWords(3, 8).next(),
                            "an entry inside the ssh directory"),
                    Arguments.of("~/.config", "the parent of the gh configuration directory"),
                    Arguments.of("~/.gradle/gradle.properties", "the gradle credentials file"),
                    Arguments.of("~/.gnupg", "the gpg home"),
                    Arguments.of("~/Library/Keychains", "the macOS keychains"));
        }

        @ParameterizedTest(name = "{1} is refused as a readable path")
        @MethodSource("refusedEntries")
        void readableCredentialEntryRefused(String entry, String description) {
            var document = ProfileFixtures.valid().set(READABLE, new ArrayList<>(List.of(entry))).bytes();
            var rules = ProfileRules.none();

            var refusal = assertThrows(ProfileRefusal.class,
                    () -> ProfileValidator.validate(document, DOCUMENT, rules),
                    "a readable credential location is refused");

            assertEquals("/headless/readable_paths/0", refusal.pointer(), "the refusal names the entry");
        }

        @ParameterizedTest(name = "{1} is refused as a writable path")
        @MethodSource("refusedEntries")
        void writableCredentialEntryRefused(String entry, String description) {
            var document = ProfileFixtures.valid().set(WRITABLE, entry).bytes();
            var rules = ProfileRules.none();

            var refusal = assertThrows(ProfileRefusal.class,
                    () -> ProfileValidator.validate(document, DOCUMENT, rules),
                    "a writable credential location is refused");

            assertEquals(WRITABLE, refusal.pointer(), "the refusal names the entry");
        }

        @Test
        @DisplayName("the home itself is never a readable or a writable path")
        void homeItselfRefused() {
            var readable = ProfileFixtures.valid().set(READABLE, new ArrayList<>(List.of("~"))).bytes();
            var writable = ProfileFixtures.valid().set(WRITABLE, "~").bytes();
            var rules = ProfileRules.none();

            assertAll(
                    () -> assertThrows(ProfileRefusal.class,
                            () -> ProfileValidator.validate(readable, DOCUMENT, rules),
                            "the home is refused as a readable path"),
                    () -> assertThrows(ProfileRefusal.class,
                            () -> ProfileValidator.validate(writable, DOCUMENT, rules),
                            "the home is refused as a writable path"));
        }

        @Test
        @DisplayName("an ordinary cache below the home is accepted as a readable path")
        void controlAccepted() {
            var entry = "~/.cache/" + CoreGenerators.lowerCaseWords(3, 8).next();
            var readable = ProfileFixtures.valid().set(READABLE, new ArrayList<>(List.of(entry))).bytes();
            var writable = ProfileFixtures.valid()
                    .set(WRITABLE, "~/.cache/" + CoreGenerators.lowerCaseWords(3, 8).next()).bytes();
            var rules = ProfileRules.none();

            assertAll(
                    () -> assertDoesNotThrow(
                            () -> ProfileValidator.validate(readable, DOCUMENT, rules),
                            "a non-credential cache path is accepted"),
                    () -> assertDoesNotThrow(
                            () -> ProfileValidator.validate(writable, DOCUMENT, rules),
                            "a non-credential cache path is writable"));
        }

        @Test
        @DisplayName("readable paths are home-relative and traverse with no dot segment")
        void readablePathsAreHomeRelative() {
            var absolute = ProfileFixtures.valid().set(READABLE, new ArrayList<>(List.of("/var/cache/acme"))).bytes();
            var traversal = ProfileFixtures.valid().set(READABLE, new ArrayList<>(List.of("~/.cache/../x"))).bytes();
            var rules = ProfileRules.none();

            assertAll(
                    () -> assertThrows(ProfileRefusal.class,
                            () -> ProfileValidator.validate(absolute, DOCUMENT, rules),
                            "an absolute readable path is refused"),
                    () -> assertThrows(ProfileRefusal.class,
                            () -> ProfileValidator.validate(traversal, DOCUMENT, rules),
                            "a traversing readable path is refused"));
        }

        @Test
        @DisplayName("a document without readable_paths is accepted until pm-api ships the member")
        void absentReadablePathsAccepted() {
            var document = ProfileFixtures.validBytes();

            assertDoesNotThrow(() -> ProfileValidator.validate(document, DOCUMENT, ProfileRules.none()),
                    "the member stays optional until pm-api ships it");
        }
    }

    @Test
    @DisplayName("a document larger than 64 KiB is refused before any value is used")
    void oversizedDocumentRefused() {
        var document = new byte[JsonDocument.MAX_BYTES + 1];

        var rules = ProfileRules.none();
        var refusal = assertThrows(ProfileRefusal.class,
                () -> ProfileValidator.validate(document, DOCUMENT, rules), "oversized document is refused");

        assertAll(
                () -> assertEquals(ProfileRefusal.Outcome.PROFILE_INVALID, refusal.outcome(),
                        "oversized document is profile invalid"),
                () -> assertEquals("", refusal.pointer(), "no pointer for an unread document"));
    }

    @Nested
    @DisplayName("the usage-limit line")
    class UsageLimitLine {

        /** @return the declaration Harness Profiles, A Usage Limit, gives for the harness claude */
        private static Map<String, Object> declaration() {
            return new LinkedHashMap<>(Map.of("match_pointer", "/type", "match", List.of("rate_limit_event"), "status",
                    "/rate_limit_info/status", "refused", List.of("rejected"), "resets_at",
                    "/rate_limit_info/resetsAt"));
        }

        private static byte[] with(Object value) {
            return ProfileFixtures.valid().set("/headless/usage_limit", value).bytes();
        }

        @Test
        @DisplayName("the declaration of the specification passes, and so does null")
        void aDeclarationPasses() {
            var declared = with(declaration());
            var none = with(null);

            assertAll(
                    () -> assertDoesNotThrow(() -> ProfileValidator.validate(declared, DOCUMENT, ProfileRules.none()),
                            "the declared line passes"),
                    () -> assertDoesNotThrow(() -> ProfileValidator.validate(none, DOCUMENT, ProfileRules.none()),
                            "a harness without the line passes"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"match_pointer", "match", "status", "refused", "resets_at"})
        @DisplayName("a declaration without one of its members, or with an empty one, is refused")
        void anIncompleteDeclaration(String member) {
            var missing = declaration();
            missing.remove(member);
            var empty = declaration();
            empty.computeIfPresent(member, (_, value) -> value instanceof List ? List.of() : "");
            var withoutTheMember = with(missing);
            var withAnEmptyOne = with(empty);

            assertAll(
                    () -> assertTrue(pointerOf(withoutTheMember).startsWith("/headless/usage_limit"),
                            "the refusal names the declaration"),
                    () -> assertEquals("/headless/usage_limit/" + member, pointerOf(withAnEmptyOne),
                            "the refusal names the empty member"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"match_pointer", "status", "resets_at"})
        @DisplayName("a pointer that is no JSON Pointer is refused")
        void noPointer(String member) {
            var declaration = declaration();
            declaration.put(member, "rate_limit_info");
            var document = with(declaration);

            assertEquals("/headless/usage_limit/" + member, pointerOf(document), "the refusal names the pointer");
        }

        private static String pointerOf(byte[] document) {
            var rules = ProfileRules.none();
            return assertThrows(ProfileRefusal.class, () -> ProfileValidator.validate(document, DOCUMENT, rules),
                    "the fixture profile is refused").pointer();
        }
    }

    @Nested
    @DisplayName("helper executables and cache home")
    class Helpers {

        @Test
        @DisplayName("a valid pair of members passes and an absent pair is read as empty")
        void validPairPasses() {
            var document = ProfileFixtures.valid()
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/bin"), "ACME_RIPGREP_PATH",
                            "rg")))
                    .set("/headless/cache_home", mapOf("variable", "ACME_CACHE_HOME"))
                    .bytes();

            assertAll(
                    () -> assertDoesNotThrow(() -> ProfileValidator.validate(document, DOCUMENT,
                            ProfileRules.none()), "a valid helper and cache home pass"),
                    () -> assertDoesNotThrow(() -> ProfileValidator.validate(ProfileFixtures.validBytes(), DOCUMENT,
                            ProfileRules.none()), "an absent pair is read as empty and null"));
        }

        @Test
        @DisplayName("helper path refusals name the entry inside the writable path overlap")
        void helperPathRefusalsNameTheEntry() {
            var writable = ProfileFixtures.valid().set("/headless/writable_paths",
                    List.of("~/.cache/acme/state")).bytes();
            var equal = ProfileFixtures.valid()
                    .set("/headless/writable_paths", List.of("~/.cache/acme/state"))
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/state"), null, null)))
                    .bytes();
            var containing = ProfileFixtures.valid()
                    .set("/headless/writable_paths", List.of("~/.cache/acme/state"))
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme"), null, null)))
                    .bytes();
            var inside = ProfileFixtures.valid()
                    .set("/headless/writable_paths", List.of("~/.cache/acme/state"))
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/state/bin"), null, null)))
                    .bytes();
            var rules = ProfileRules.none();

            assertAll(
                    () -> assertEquals("/headless/helpers/0/paths/0", pointerOf(equal, rules),
                            "a helper path equal to a writable path names the entry"),
                    () -> assertEquals("/headless/helpers/0/paths/0", pointerOf(containing, rules),
                            "a helper path containing a writable path names the entry"),
                    () -> assertEquals("/headless/helpers/0/paths/0", pointerOf(inside, rules),
                            "a helper path inside a writable path names the entry"));
            assertDoesNotThrow(() -> ProfileValidator.validate(writable, DOCUMENT, rules),
                    "the writable fixture itself is valid");
        }

        @Test
        @DisplayName("helper variable refusals name the variable")
        void helperVariableRefusalsNameTheVariable() {
            var credential = ProfileFixtures.valid()
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/bin"), "ACME_TOKEN",
                            "rg")))
                    .bytes();
            var credentialSuffix = ProfileFixtures.valid()
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/bin"), "HELPER_KEY",
                            "rg")))
                    .bytes();
            var jobEnv = ProfileFixtures.valid()
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/bin"), "PATH", "rg")))
                    .bytes();
            var jobTemp = ProfileFixtures.valid()
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/bin"), "TMPDIR", "rg")))
                    .bytes();
            var otherMember = ProfileFixtures.valid().set("/headless/env", mapOf("ACME_RIPGREP_PATH", "1"))
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/bin"), "ACME_RIPGREP_PATH",
                            "rg")))
                    .bytes();
            var variableOnly = ProfileFixtures.valid()
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/bin"), "ACME_RIPGREP_PATH",
                            null)))
                    .bytes();
            var hostToolOnly = ProfileFixtures.valid()
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/bin"), null, "rg")))
                    .bytes();
            var rules = ProfileRules.none();

            assertAll(
                    () -> assertEquals("/headless/helpers/0/variable", pointerOf(credential, rules),
                            "a credential-shaped helper variable names the variable"),
                    () -> assertEquals("/headless/helpers/0/variable", pointerOf(credentialSuffix, rules),
                            "a credential-suffix helper variable names the variable"),
                    () -> assertEquals("/headless/helpers/0/variable", pointerOf(jobEnv, rules),
                            "a job environment variable names the variable"),
                    () -> assertEquals("/headless/helpers/0/variable", pointerOf(jobTemp, rules),
                            "the job temporary directory variable names the variable"),
                    () -> assertEquals("/headless/helpers/0/variable", pointerOf(otherMember, rules),
                            "a variable another member sets names the variable"),
                    () -> assertEquals("/headless/helpers/0/host_tool", pointerOf(variableOnly, rules),
                            "a variable without host_tool names host_tool"),
                    () -> assertEquals("/headless/helpers/0/variable", pointerOf(hostToolOnly, rules),
                            "a host_tool without variable names variable"));
        }

        @Test
        @DisplayName("helper name and cache home refusals name their entry")
        void helperNameAndCacheRefusalsNameTheEntry() {
            var repeated = ProfileFixtures.valid()
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/a"), null, null),
                            helper("rg", List.of("~/.cache/acme/b"), null, null)))
                    .bytes();
            var cacheCredential = ProfileFixtures.valid()
                    .set("/headless/cache_home", mapOf("variable", "ACME_SECRET"))
                    .bytes();
            var cacheOther = ProfileFixtures.valid().set("/headless/data_home",
                    mapOf("variable", "ACME_HOME", "login_file", "acme/auth.json"))
                    .set("/headless/cache_home", mapOf("variable", "ACME_HOME"))
                    .bytes();
            var helperDataHome = ProfileFixtures.valid().set("/headless/data_home",
                    mapOf("variable", "ACME_RIPGREP_PATH", "login_file", "acme/auth.json"))
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/bin"), "ACME_RIPGREP_PATH",
                            "rg")))
                    .bytes();
            var helperTwice = ProfileFixtures.valid()
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/a"), "ACME_RIPGREP_PATH",
                            "rg"), helper("fd", List.of("~/.cache/acme/b"), "ACME_RIPGREP_PATH", "rg")))
                    .bytes();
            var cacheHelper = ProfileFixtures.valid()
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme/bin"), "ACME_CACHE_HOME",
                            "rg")))
                    .set("/headless/cache_home", mapOf("variable", "ACME_CACHE_HOME"))
                    .bytes();
            var rules = ProfileRules.none();

            assertAll(
                    () -> assertEquals("/headless/helpers/1/name", pointerOf(repeated, rules),
                            "a repeated helper name names the second entry"),
                    () -> assertEquals("/headless/cache_home/variable", pointerOf(cacheCredential, rules),
                            "a credential-shaped cache variable names the variable"),
                    () -> assertEquals("/headless/cache_home/variable", pointerOf(cacheOther, rules),
                            "a cache variable another member sets names the variable"),
                    () -> assertEquals("/headless/helpers/0/variable", pointerOf(helperDataHome, rules),
                            "a helper variable the data home sets names the variable"),
                    () -> assertEquals("/headless/helpers/1/variable", pointerOf(helperTwice, rules),
                            "a helper variable another helper sets names the variable"),
                    () -> assertEquals("/headless/cache_home/variable", pointerOf(cacheHelper, rules),
                            "a cache variable a helper sets names the cache variable"));
        }

        @Test
        @DisplayName("a writable parent of a helper path is refused at the helper path")
        void writablePathContainingHelperRefused() {
            var document = ProfileFixtures.valid()
                    .set("/headless/writable_paths", List.of("~/.cache/acme/bin"))
                    .set("/headless/helpers", List.of(helper("rg", List.of("~/.cache/acme"), null, null)))
                    .bytes();

            assertEquals("/headless/helpers/0/paths/0", pointerOf(document, ProfileRules.none()),
                    "a writable path inside the helper path is refused");
        }

        private static String pointerOf(byte[] document, ProfileRules rules) {
            return assertThrows(ProfileRefusal.class, () -> ProfileValidator.validate(document, DOCUMENT, rules),
                    "the fixture profile is refused").pointer();
        }

        private static Map<String, Object> helper(String name, List<String> paths, String variable, String hostTool) {
            var helper = new LinkedHashMap<String, Object>();
            helper.put("name", name);
            helper.put("paths", new ArrayList<>(paths));
            helper.put("variable", variable);
            helper.put("host_tool", hostTool);
            return helper;
        }
    }
}
