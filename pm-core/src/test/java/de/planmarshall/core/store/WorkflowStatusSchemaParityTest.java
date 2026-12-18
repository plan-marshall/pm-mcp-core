/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static de.planmarshall.core.store.QuestionRecordCodecTest.text;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.store.RetryCounters.RetryRule;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The closed lists of the status codec keep parity with the schema of the workflow state store (PM-ARCH-6, PM-WF-7):
 * the members {@link WorkflowStatusCodec#MEMBERS} the codec reads and writes are the schema's members in schema
 * order, minus the one the schema declares and the plan that owns it adds later ({@code outline_review_revisions},
 * PLAN-CL-42) — the only member the parity may find missing — the
 * {@link RetryRule}s are the property names the schema admits for {@code retry_counters}, the
 * {@link WorkflowStatus#PHASES} are the values of the schema's {@code phase} enum, and the scope types of
 * {@link JournalScopeType} the status can carry are the values of its {@code scope_type} enum, and the members, the
 * required members and the closed values of a {@link WaiverRequest} are those of the schema of the waiver request
 * record (PM-SEC-3), and the grammar of the two commit caps — the pattern of both digests, the maximum of both counters
 * and the frame id rule — are the schema's, so a record that refuses less than its pattern declares fails here as well,
 * for every divergence the JVM engine can see; the
 * frame id's {@code \S} differs from an ECMA-262 engine for U+00A0 and U+FEFF, which the caps test names. A member, key
 * or value
 * added to or removed from the schema without the code fails here instead of being refused or accepted unseen at run
 * time. The schemas are the files {@code de/planmarshall/core/store/status.schema.json} and
 * {@code de/planmarshall/core/store/waiver-request.schema.json} beside the codec, read from the class path.
 * The schema files, the member names and the closed values are contracts; the ids, the
 * texts, the device, the evidence, the comment reference and the instants of the full request are generated.
 */
@EnableGeneratorController
@DisplayName("Workflow state store schema parity")
class WorkflowStatusSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/status.schema.json";
    private static final String RETRY_COUNTERS = "retry_counters";

    private static Map<?, ?> properties;

    @BeforeAll
    static void readSchema() {
        var schema = SchemaResource.load(SCHEMA);
        properties = SchemaResource.object(schema.get("properties"));
    }

    /**
     * The member the schema already declares whose codec support another plan owns: {@code outline_review_revisions}
     * belongs to PLAN-CL-42. A member that plan has already added to the codec is no exclusion any more — it stays in
     * the expected list, so the parity covers it.
     */
    private static final List<String> OWED_MEMBERS = List.of("outline_review_revisions");

    @Test
    @DisplayName("the members of the codec are the members of the schema in schema order, minus the only owed members")
    void membersEqualSchema() {
        var schemaMembers = properties.keySet().stream().map(String::valueOf).toList();
        var expected = schemaMembers.stream()
                .filter(member -> !OWED_MEMBERS.contains(member) || WorkflowStatusCodec.MEMBERS.contains(member))
                .toList();
        var missing = schemaMembers.stream().filter(member -> !WorkflowStatusCodec.MEMBERS.contains(member)).toList();

        assertAll(
                () -> assertFalse(expected.isEmpty(), "the schema declares members"),
                () -> assertEquals(WorkflowStatusCodec.MEMBERS, expected, "the codec members should equal the schema"),
                () -> assertTrue(OWED_MEMBERS.containsAll(missing),
                        "only the owed members may be missing"));
    }

    @Test
    @DisplayName("the closed values of the typed scope members are the schema's")
    void scopeMemberValuesEqualSchema() {
        var terminalReason = SchemaResource.object(properties.get("terminal_reason"));
        var expectedReasons = SchemaResource.array(terminalReason.get("enum")).stream().filter(Objects::nonNull)
                .map(String::valueOf).collect(Collectors.toUnmodifiableSet());
        var title = SchemaResource.object(properties.get("title"));
        var setupAspect = SchemaResource.object(properties.get("setup_aspect"));

        assertAll(
                () -> assertEquals(WorkflowStatus.TERMINAL_REASONS, expectedReasons,
                        "the terminal reasons should equal the schema enum"),
                () -> assertEquals(WorkflowStatus.MAX_TITLE_LENGTH, maximumLength(title),
                        "the title maximum should equal the schema's"),
                () -> assertEquals(String.valueOf(setupAspect.get("pattern")), WorkflowStatus.SETUP_ASPECT.pattern(),
                        "the setup aspect grammar should equal the schema's"));
    }

    @Test
    @DisplayName("the retry rules are the property names the schema admits for retry_counters")
    void retryRulesEqualSchema() {
        var retryCounters = SchemaResource.object(properties.get(RETRY_COUNTERS));
        var propertyNames = SchemaResource.object(retryCounters.get("propertyNames"));
        var expected = SchemaResource.array(propertyNames.get("enum")).stream().map(String::valueOf)
                .collect(Collectors.toUnmodifiableSet());

        assertFalse(expected.isEmpty(), "the schema names the retry rules");
        assertEquals(expected, wireNames(), "the retry rules should equal the schema keys");
    }

    /**
     * The frames pattern is {@code \S} with {@code minLength: 1} and the record refuses a blank id. Two divergences are
     * named rather than sampled around. Java's {@code \S} is the complement of the ASCII {@code \s}, so the two differ
     * beyond ASCII in one direction — a frame id of only U+2000 is admitted by the pattern and refused by
     * {@code isBlank()}, which this class asserts — and the schema pattern and {@code isBlank()} alike admit U+00A0,
     * U+2007, U+202F and U+FEFF, which an ECMA-262 engine's {@code \S} refuses; that second half is described only,
     * because this JVM cannot express the ECMA-262 engine it differs from. The record being the stricter of the two
     * where they differ is safe: no run-time validation of a stored record runs here ({@code PM-WATCH-STORE-62}).
     */
    @Test
    @DisplayName("the commit attempt caps are the schema's two closed counters, grammar and maximum")
    void commitAttemptCapsEqualSchema() {
        var caps = SchemaResource.object(properties.get("commit_attempt_caps"));
        var counters = SchemaResource.object(caps.get("properties"));
        var changeSet = SchemaResource.object(SchemaResource.object(counters.get("change_set")).get("properties"));
        var frame = SchemaResource.object(SchemaResource.object(counters.get("frame")).get("properties"));
        var tree = hex(40);
        var digest = hex(64);
        var shortTree = hex(39);
        var shortDigest = digest.substring(1);
        var treePattern = pattern(changeSet.get("staged_tree"));
        var digestPattern = pattern(changeSet.get("message_digest"));

        assertAll(
                () -> assertEquals(Set.of("change_set", "frame"), counters.keySet(),
                        "the caps should hold the two counters"),
                () -> assertEquals(Set.of("staged_tree", "message_digest", "attempts"), changeSet.keySet(),
                        "the change set should name its three members"),
                () -> assertEquals(Set.of("frame_id", "tasks"), frame.keySet(),
                        "the frame should name its two members"),
                () -> assertEquals(CommitAttemptCaps.CAP, maximum(changeSet.get("attempts")),
                        "the schema maximum is the compiled change-set cap"),
                () -> assertEquals(CommitAttemptCaps.CAP, maximum(frame.get("tasks")),
                        "the schema maximum is the compiled frame cap"),
                () -> assertDoesNotThrow(() -> new CommitAttemptCaps.ChangeSet(tree, digest, 1),
                        "the record admits a change set the schema admits"),
                () -> assertTrue(treePattern.matcher(tree).find(),
                        "the schema's tree pattern admits the record's tree"),
                () -> assertFalse(treePattern.matcher(shortTree).find(),
                        "the schema's tree pattern is the record's forty digits"),
                () -> assertTrue(digestPattern.matcher(digest).find(),
                        "the schema's digest pattern admits the record's digest"),
                () -> assertFalse(digestPattern.matcher(shortDigest).find(),
                        "the schema's digest pattern is the record's sixty-four"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new CommitAttemptCaps.ChangeSet(tree + "0", digest, 1),
                        "the record refuses a tree outside the schema's pattern"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new CommitAttemptCaps.ChangeSet(tree, shortDigest, 1),
                        "the record refuses a message digest outside the pattern"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new CommitAttemptCaps.ChangeSet(tree, digest, CommitAttemptCaps.CAP + 1),
                        "the record refuses an attempt count above the maximum"),
                () -> assertFalse(pattern(frame.get("frame_id")).matcher(" ").find(),
                        "the schema's frame id pattern refuses white space"),
                () -> assertEquals(1, minimumLength(frame.get("frame_id")),
                        "the schema's frame id minLength is one"),
                () -> assertFalse(pattern(frame.get("frame_id")).matcher("").find(),
                        "the schema's frame id pattern refuses the empty id"),
                // the divergence the Javadoc names: U+2000 is admitted by Java's \S and refused by isBlank()
                () -> assertTrue(pattern(frame.get("frame_id")).matcher("\u2000").find(),
                        "the schema's pattern admits a frame id of U+2000"),
                () -> assertThrows(IllegalArgumentException.class, () -> new CommitAttemptCaps.Frame(" ", 1),
                        "the record refuses a frame id the schema refuses"),
                () -> assertThrows(IllegalArgumentException.class, () -> new CommitAttemptCaps.Frame("", 1),
                        "the record refuses the empty frame id"),
                () -> assertThrows(IllegalArgumentException.class, () -> new CommitAttemptCaps.Frame("\u2000", 1),
                        "the record refuses a blank id the pattern admits"));
    }

    @Test
    @DisplayName("the ci_waits schema declares the members the codec writes and requires")
    void ciWaitMembersEqualSchema() {
        var ciWaits = SchemaResource.object(properties.get("ci_waits"));
        var waitSchema = SchemaResource.object(ciWaits.get("additionalProperties"));
        var schemaProperties = SchemaResource.object(waitSchema.get("properties"));
        var written = emittedCiWaitMembers();

        assertAll(
                () -> assertEquals("object", String.valueOf(ciWaits.get("type")),
                        "ci_waits should be an object keyed by the wait state"),
                () -> assertEquals(written, List.copyOf(schemaProperties.keySet()),
                        "the ci_waits members should be in codec write order"),
                () -> assertEquals(Set.copyOf(written),
                        Set.copyOf(names(SchemaResource.array(waitSchema.get("required")))),
                        "the ci_waits members should all be required"),
                () -> assertEquals(Set.copyOf(written), requiredCiWaitMembers(written),
                        "the ci_waits required members should match the codec"),
                () -> assertEquals(0, minimum(schemaProperties.get("expected_duration_seconds")),
                        "the expected duration should be non-negative"));
    }

    private static Set<String> requiredCiWaitMembers(List<String> emitted) {
        var required = new HashSet<String>();
        for (var member : emitted) {
            var document = WorkflowStatusCodecTest.withCiWait(ciWaitWithout(member));
            try {
                WorkflowStatusCodecTest.read(document);
            } catch (StoreRefusal _) {
                required.add(member);
            }
        }
        return required;
    }

    private static List<String> emittedCiWaitMembers() {
        var status = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.withCiWait(WorkflowStatusCodecTest.CI_WAIT));
        var written = new String(WorkflowStatusCodec.write(status), UTF_8);
        try (JsonParser parser = new JsonFactory().createParser(written)) {
            while (parser.nextToken() != null) {
                if (parser.currentToken() == JsonToken.FIELD_NAME && "ci_waits".equals(parser.currentName())) {
                    parser.nextToken();
                    parser.nextToken();
                    parser.nextToken();
                    var members = new ArrayList<String>();
                    while (parser.nextToken() != JsonToken.END_OBJECT) {
                        members.add(parser.currentName());
                        parser.nextToken();
                        parser.skipChildren();
                    }
                    return members;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("the written status cannot be read", e);
        }
        throw new AssertionError("the written status carries no ci_waits object");
    }

    private static String ciWaitWithout(String excluded) {
        var members = new LinkedHashMap<String, String>();
        try (JsonParser parser = new JsonFactory().createParser(WorkflowStatusCodecTest.CI_WAIT)) {
            parser.nextToken();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var member = parser.currentName();
                var token = parser.nextToken();
                if (token == JsonToken.VALUE_NULL) {
                    members.put(member, "null");
                } else if (token == JsonToken.VALUE_NUMBER_INT) {
                    members.put(member, parser.getText());
                } else {
                    members.put(member, "\"" + parser.getText() + "\"");
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("the ci-wait fixture cannot be read", e);
        }
        members.remove(excluded);
        return members.entrySet().stream().map(member -> "\"" + member.getKey() + "\":" + member.getValue())
                .collect(Collectors.joining(",", "{", "}"));
    }

    @Test
    @DisplayName("the phases of the status are the values of the phase enum of the schema")
    void phasesEqualSchema() {
        var expected = enumOf("phase");

        assertFalse(expected.isEmpty(), "the schema names the phases");
        assertEquals(WorkflowStatus.PHASES, expected, "the phases should equal the schema enum");
    }

    @Test
    @DisplayName("the scope types of the codec are the values of the scope_type enum of the schema")
    void scopeTypesEqualSchema() {
        var expected = enumOf("scope_type");
        var actual = Arrays.stream(JournalScopeType.values()).filter(type -> type != JournalScopeType.LESSONS)
                .map(JournalScopeType::wireName).collect(Collectors.toUnmodifiableSet());

        assertFalse(expected.isEmpty(), "the schema names the scope types");
        assertEquals(expected, actual, "the scope types should equal the schema enum");
    }

    @Test
    @DisplayName("the integrity cause kinds are the values of the cause kind enum of the schema")
    void integrityKindsEqualSchema() {
        var pending = SchemaResource.object(properties.get("pending_condition"));
        var integrity = SchemaResource.object(SchemaResource.object(pending.get("properties")).get("integrity"));
        var itemProperties = SchemaResource.object(SchemaResource.object(integrity.get("items")).get("properties"));
        var expected = SchemaResource.array(SchemaResource.object(itemProperties.get("kind")).get("enum")).stream()
                .map(String::valueOf).collect(Collectors.toUnmodifiableSet());
        var actual = Arrays.stream(IntegrityKind.values()).map(IntegrityKind::wireName)
                .collect(Collectors.toUnmodifiableSet());

        assertFalse(expected.isEmpty(), "the schema names the integrity kinds");
        assertEquals(expected, actual, "the integrity kinds should equal the schema enum");
    }

    @Test
    @DisplayName("prose pin: the main_sha description names finalize.adopt-pr and the gate entry")
    void mainShaDescriptionNamesItsRestampers() {
        var description = String.valueOf(SchemaResource.object(properties.get("main_sha")).get("description"));

        assertAll(
                () -> assertTrue(description.contains("finalize.adopt-pr"),
                        "the description should name the adopt step"),
                () -> assertTrue(description.contains("gate entry"),
                        "the description should name the gate entry"));
    }

    @Nested
    @DisplayName("the waiver request")
    class WaiverRequestParity {

        private static final String REQUEST_SCHEMA_FILE = "de/planmarshall/core/store/waiver-request.schema.json";
        private static final String ANSWERED = "answered";

        // static: every instant of the fixture is derived from it, so the order holds by construction.
        private static final Instant REQUESTED_AT = Instant.ofEpochSecond(
                Generators.longs(0, 4_000_000_000L).next());

        /** Every member of the answer, in the order the codec writes it, as JSON text. */
        // static: arbitrary answer members, only checked for member order and round-tripped.
        private static final Map<String, String> FULL_ANSWER = ordered("channel", "\"web\"", "device_id",
                quoted(WaiverRecordCodecTest.deviceId()), "reason", quoted(text(2)), "at",
                quoted(REQUESTED_AT.plusSeconds(Generators.integers(1, 86_400).next()).toString()));

        /** Every member of the request, in the order the codec writes it, as JSON text. */
        // static: arbitrary request members, only checked for member order/required set and round-tripped.
        private static final Map<String, String> FULL_REQUEST = ordered("request_id",
                quoted("WR-" + Generators.integers(1, 99_999).next()), "gate", "\"retry_budget:ci-failure\"",
                "policy", "\"remediation.ci-failure\"", "rationale", quoted(text(3)), "evidence_uri",
                quoted("pm://plan/" + CoreGenerators.lowerCaseWords(3, 12).next() + "/evidence/EV-"
                        + Generators.integers(1, 999).next()),
                "requested_at", quoted(REQUESTED_AT.toString()), "outcome", "\"waived\"", "waiver_id",
                quoted("W-" + Generators.integers(1, 99_999).next()), ANSWERED, json(FULL_ANSWER), "pr_comment_ref",
                quoted("IC_" + Generators.letterStrings(4, 12).next()));

        private static final Map<?, ?> REQUEST_SCHEMA = SchemaResource.load(REQUEST_SCHEMA_FILE);
        private static final Map<?, ?> ANSWER_SCHEMA = SchemaResource.object(
                propertiesOf(REQUEST_SCHEMA).get(ANSWERED));

        @Test
        @DisplayName("the codec writes the members of a request in the order the schema declares them")
        void requestMembersInSchemaOrder() {
            var document = WorkflowStatusCodecTest.withRequests(json(FULL_REQUEST));

            var written = new String(WorkflowStatusCodec.write(WorkflowStatusCodecTest.read(document)), UTF_8);

            assertAll(
                    () -> assertEquals(names(propertiesOf(REQUEST_SCHEMA).keySet()),
                            List.copyOf(FULL_REQUEST.keySet()), "the request members should be in schema order"),
                    () -> assertEquals(document, written, "the codec should write the request as read"));
        }

        @Test
        @DisplayName("the members the codec requires of a request are the schema's required members")
        void requestRequiredEqualSchema() {
            var expected = Set.copyOf(names(SchemaResource.array(REQUEST_SCHEMA.get("required"))));

            var required = requiredByCodec(FULL_REQUEST, WaiverRequestParity::json);

            assertAll(
                    () -> assertFalse(expected.isEmpty(), "the schema names the required members"),
                    () -> assertEquals(expected, required, "the required request members should match"));
        }

        @Test
        @DisplayName("the codec writes the members of an answer in the order the schema declares them")
        void answerMembersInSchemaOrder() {
            assertEquals(names(propertiesOf(ANSWER_SCHEMA).keySet()), List.copyOf(FULL_ANSWER.keySet()),
                    "the answer members should be in schema order");
        }

        @Test
        @DisplayName("the members the codec requires of an answer are the schema's required members")
        void answerRequiredEqualSchema() {
            var expected = Set.copyOf(names(SchemaResource.array(ANSWER_SCHEMA.get("required"))));

            var required = requiredByCodec(FULL_ANSWER, members -> {
                var withAnswer = new LinkedHashMap<>(FULL_REQUEST);
                withAnswer.put(ANSWERED, json(members));
                return json(withAnswer);
            });

            assertEquals(expected, required, "the required answer members should match");
        }

        @Test
        @DisplayName("the outcomes are the values of the outcome enum of the schema, without expired")
        void outcomesEqualSchema() {
            var expected = nonNullEnum(propertiesOf(REQUEST_SCHEMA).get("outcome"));
            var actual = Arrays.stream(WaiverRequestOutcome.values()).map(WaiverRequestOutcome::wireName)
                    .collect(Collectors.toUnmodifiableSet());

            assertAll(
                    () -> assertEquals(expected, actual, "the outcomes should equal the schema enum"),
                    () -> assertFalse(actual.contains("expired"), "no request ends by time"));
        }

        @Test
        @DisplayName("the channels of an answer are the values of the channel enum of the schema")
        void channelsEqualSchema() {
            var expected = nonNullEnum(propertiesOf(ANSWER_SCHEMA).get("channel"));
            var actual = Arrays.stream(WaiverRecord.Channel.values()).map(WaiverRecord.Channel::wireName)
                    .collect(Collectors.toUnmodifiableSet());

            assertEquals(expected, actual, "the channels should equal the schema enum");
        }

        /** @return the text as a JSON string, its quotes and backslashes escaped */
        private static String quoted(String text) {
            return QuestionRecordCodecTest.json(text);
        }

        /**
         * @param full     every member of an object as JSON text
         * @param document builds the request of a status from the members of the object
         * @return the members whose absence the codec refuses
         */
        private static Set<String> requiredByCodec(Map<String, String> full,
                Function<Map<String, String>, String> document) {
            var required = new HashSet<String>();
            for (var member : full.keySet()) {
                var without = new LinkedHashMap<>(full);
                without.remove(member);
                var status = WorkflowStatusCodecTest.withRequests(document.apply(without));
                try {
                    WorkflowStatusCodecTest.read(status);
                } catch (StoreRefusal _) {
                    required.add(member);
                }
            }
            return required;
        }

        private static Map<?, ?> propertiesOf(Map<?, ?> schema) {
            return SchemaResource.object(schema.get("properties"));
        }

        private static Set<String> nonNullEnum(Object declaration) {
            return SchemaResource.array(SchemaResource.object(declaration).get("enum")).stream()
                    .filter(Objects::nonNull).map(String::valueOf).collect(Collectors.toUnmodifiableSet());
        }

        private static List<String> names(Collection<?> values) {
            return values.stream().map(String::valueOf).toList();
        }

        private static Map<String, String> ordered(String... membersAndValues) {
            var members = new LinkedHashMap<String, String>();
            for (var index = 0; index < membersAndValues.length; index += 2) {
                members.put(membersAndValues[index], membersAndValues[index + 1]);
            }
            return members;
        }

        private static String json(Map<String, String> members) {
            return members.entrySet().stream().map(member -> "\"" + member.getKey() + "\":" + member.getValue())
                    .collect(Collectors.joining(",", "{", "}"));
        }
    }

    @Nested
    @DisplayName("the call frame and the slots")
    class CallFrameParity {

        private static final String CALL_STACK = "call_stack";
        private static final String SLOTS = "slots";

        @Test
        @DisplayName("the codec writes the frame members in the order the schema declares them")
        void frameMembersInSchemaOrder() {
            var expected = names(SchemaResource.object(frameItem().get("properties")).keySet());

            var written = new String(WorkflowStatusCodec.write(
                    WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.DOCUMENT)), UTF_8);

            assertAll(
                    () -> assertFalse(expected.isEmpty(), "the schema declares the frame members"),
                    () -> assertEquals(expected, frameMembers(written), "the frame members should be in schema order"));
        }

        @Test
        @DisplayName("the frame members the codec writes are the schema's required members")
        void frameRequiredEqualSchema() {
            var expected = Set.copyOf(names(SchemaResource.array(frameItem().get("required"))));

            var written = new String(WorkflowStatusCodec.write(
                    WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.DOCUMENT)), UTF_8);

            assertAll(
                    () -> assertFalse(expected.isEmpty(), "the schema requires the frame members"),
                    () -> assertEquals(expected, Set.copyOf(frameMembers(written)),
                            "the required frame members should match"));
        }

        @Test
        @DisplayName("the slot sources of the status are the values of the slots source enum")
        void slotSourcesEqualSchema() {
            var slots = SchemaResource.object(properties.get(SLOTS));
            var item = SchemaResource.object(slots.get("additionalProperties"));
            var source = SchemaResource.object(SchemaResource.object(item.get("properties")).get("source"));
            var expected = SchemaResource.array(source.get("enum")).stream().map(String::valueOf)
                    .collect(Collectors.toUnmodifiableSet());

            assertAll(
                    () -> assertFalse(expected.isEmpty(), "the schema names the slot sources"),
                    () -> assertEquals(WorkflowStatus.Slot.SOURCES, expected,
                            "the slot sources should equal the schema enum"));
        }

        private static Map<?, ?> frameItem() {
            var callStack = SchemaResource.object(properties.get(CALL_STACK));
            return SchemaResource.object(callStack.get("items"));
        }

        private static List<String> names(Collection<?> values) {
            return values.stream().map(String::valueOf).toList();
        }

        /** @return the field names of the first frame of a written status, in their order */
        private static List<String> frameMembers(String written) {
            try (JsonParser parser = new JsonFactory().createParser(written)) {
                while (parser.nextToken() != null) {
                    if (parser.currentToken() == JsonToken.FIELD_NAME && CALL_STACK.equals(parser.currentName())) {
                        parser.nextToken();
                        parser.nextToken();
                        var members = new ArrayList<String>();
                        while (parser.nextToken() != JsonToken.END_OBJECT) {
                            members.add(parser.currentName());
                            parser.nextToken();
                            parser.skipChildren();
                        }
                        return members;
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException("the written status cannot be read", e);
            }
            throw new AssertionError("the written status carries no call frame");
        }
    }

    @Test
    @DisplayName("the counted kinds of the counters member are the properties of the schema's counters object")
    void countersKindsEqualSchema() {
        var counters = SchemaResource.object(properties.get("counters"));
        var expected = List.copyOf(SchemaResource.object(counters.get("properties")).keySet().stream()
                .map(String::valueOf).toList());
        var actual = Arrays.stream(IdentifierCounters.Kind.values()).map(IdentifierCounters.Kind::wireName).toList();

        assertAll(
                () -> assertFalse(expected.isEmpty(), "the schema names the counted kinds"),
                () -> assertEquals(expected, actual, "the counted kinds should equal the schema in order"));
    }

    @Test
    @DisplayName("the amendment source is the intent subset and the amendment members are the schema's")
    void amendmentMembersEqualSchema() {
        var amendments = SchemaResource.object(properties.get("amendments"));
        var item = SchemaResource.object(amendments.get("items"));
        var itemProperties = SchemaResource.object(item.get("properties"));
        var source = SchemaResource.object(itemProperties.get("source"));
        var sourceEnum = SchemaResource.array(source.get("enum")).stream().filter(Objects::nonNull)
                .map(String::valueOf).collect(Collectors.toUnmodifiableSet());
        var expectedSource = DeciderKind.INTENT_SUBSET.stream().map(DeciderKind::wireName)
                .collect(Collectors.toUnmodifiableSet());
        var written = new String(WorkflowStatusCodec.write(
                WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).withAmendments(List.of(
                        Amendment.builder().amendmentId("A-1").at(Instant.parse("2026-10-12T09:00:00Z"))
                                .phase("phase-5-execute").source(DeciderKind.OPERATOR).questionId(null).text("changed")
                                .supersedes(null).changes(null).build()))), UTF_8);
        var writtenMembers = amendmentMembers(written);

        assertAll(
                () -> assertEquals(expectedSource, sourceEnum,
                        "the amendment source should equal the intent subset"),
                () -> assertEquals(List.copyOf(itemProperties.keySet()), writtenMembers,
                        "the amendment members should be written in schema order"));
    }

    @Test
    @DisplayName("the required amendment members are the schema's required members")
    void amendmentRequiredMembersEqualSchema() {
        var amendments = SchemaResource.object(properties.get("amendments"));
        var item = SchemaResource.object(amendments.get("items"));
        var expected = Set.copyOf(names(SchemaResource.array(item.get("required"))));
        var complete = Amendment.builder().amendmentId("A-1").at(Instant.parse("2026-10-12T09:00:00Z"))
                .phase("phase-5-execute").source(DeciderKind.OPERATOR).questionId("Q-001").text(text(2))
                .supersedes("A-0").changes(List.of("AC-1")).build();
        var written = new String(WorkflowStatusCodec.write(
                        WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).withAmendments(List.of(complete))),
                UTF_8);
        var fields = amendmentFields(written);
        var required = new HashSet<String>();
        for (var member : fields.keySet()) {
            var without = new LinkedHashMap<>(fields);
            without.remove(member);
            var amendment = without.entrySet().stream()
                    .map(entry -> "\"" + entry.getKey() + "\":" + entry.getValue())
                    .collect(Collectors.joining(",", "{", "}"));
            var document = WorkflowStatusCodecTest.WORKSPACE.replace("\"commit_attempt_caps\":null,",
                    "\"commit_attempt_caps\":null,\"amendments\":[" + amendment + "],");
            try {
                WorkflowStatusCodecTest.read(document);
            } catch (StoreRefusal _) {
                required.add(member);
            }
        }

        assertAll(
                () -> assertFalse(expected.isEmpty(), "the schema names the required amendment members"),
                () -> assertEquals(expected, required, "the required amendment members should equal the schema"));
    }

    private static Map<String, String> amendmentFields(String written) {
        try (JsonParser parser = new JsonFactory().createParser(written)) {
            while (parser.nextToken() != null) {
                if (parser.currentToken() == JsonToken.FIELD_NAME && "amendments".equals(parser.currentName())) {
                    parser.nextToken();
                    parser.nextToken();
                    var fields = new LinkedHashMap<String, String>();
                    while (parser.nextToken() != JsonToken.END_OBJECT) {
                        var name = parser.currentName();
                        parser.nextToken();
                        fields.put(name, jsonValue(parser));
                    }
                    return fields;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("the written status cannot be read", e);
        }
        throw new AssertionError("the written status carries no amendments array");
    }

    private static String jsonValue(JsonParser parser) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            writeJsonValue(parser, generator);
        }
        return out.toString(UTF_8);
    }

    private static void writeJsonValue(JsonParser parser, JsonGenerator generator) throws IOException {
        switch (parser.currentToken()) {
            case VALUE_STRING -> generator.writeString(parser.getText());
            case VALUE_NULL -> generator.writeNull();
            case START_ARRAY -> {
                generator.writeStartArray();
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    writeJsonValue(parser, generator);
                }
                generator.writeEndArray();
            }
            default -> throw new AssertionError("unexpected token " + parser.currentToken());
        }
    }

    private static List<String> amendmentMembers(String written) {
        try (JsonParser parser = new JsonFactory().createParser(written)) {
            while (parser.nextToken() != null) {
                if (parser.currentToken() == JsonToken.FIELD_NAME && "amendments".equals(parser.currentName())) {
                    parser.nextToken();
                    parser.nextToken();
                    var members = new ArrayList<String>();
                    while (parser.nextToken() != JsonToken.END_OBJECT) {
                        members.add(parser.currentName());
                        parser.nextToken();
                        parser.skipChildren();
                    }
                    return members;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("the written status cannot be read", e);
        }
        throw new AssertionError("the written status carries no amendments array");
    }

    private static Set<String> enumOf(String member) {
        var declaration = SchemaResource.object(properties.get(member));
        return SchemaResource.array(declaration.get("enum")).stream().map(String::valueOf)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static Set<String> wireNames() {
        return Arrays.stream(RetryRule.values()).map(RetryRule::wireName).collect(Collectors.toUnmodifiableSet());
    }

    /** A digest of the wire contract's length: the grammar the schema's pattern admits. */
    private static String hex(int length) {
        var text = new StringBuilder(length);
        for (var index = 0; index < length; index++) {
            text.append(Character.forDigit(Generators.integers(0, 15).next(), 16));
        }
        return text.toString();
    }

    private static Pattern pattern(Object declaration) {
        return Pattern.compile(String.valueOf(SchemaResource.object(declaration).get("pattern")));
    }

    private static int maximum(Object declaration) {
        return ((Number) SchemaResource.object(declaration).get("maximum")).intValue();
    }

    private static int minimum(Object declaration) {
        return ((Number) SchemaResource.object(declaration).get("minimum")).intValue();
    }

    private static List<String> names(Collection<?> values) {
        return values.stream().map(String::valueOf).toList();
    }

    private static int minimumLength(Object declaration) {
        return ((Number) SchemaResource.object(declaration).get("minLength")).intValue();
    }

    private static int maximumLength(Object declaration) {
        return ((Number) SchemaResource.object(declaration).get("maxLength")).intValue();
    }

}
