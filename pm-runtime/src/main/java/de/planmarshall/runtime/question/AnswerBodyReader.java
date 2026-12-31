/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import java.io.Serial;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;

/**
 * Reads the JSON body of an answer to one decision (Hypermedia Format § question-answer; Model Work § Answers &amp;
 * Amendments) into the parts of an {@link AnswerRequest}, or into the whole-decision _none fits_ or _later_ answer.
 * <p>
 * The body is one closed object: {@code revision}, and either {@code parts[]} (each with {@code question_id} and
 * {@code branch_keys[]} or {@code value}, {@code own_words} and {@code note}) or, for the whole decision and instead of
 * {@code parts}, {@code none_fits: true} or {@code later: true}. The channel, the device and the kind of an answer are
 * derived by the runtime and never members of the body; a part is named by its {@code question_id}, because a stored
 * part has no {@code part_key}. A choice is always a list, with one entry for a part of the answer type {@code one}.
 * <p>
 * Every refusal names the JSON Pointer of the member and says why without repeating a text of the operator. The body is
 * bounded at {@value #MAX_BODY_BYTES} bytes and at {@value #MAX_PARTS} parts (link:../adr/runtime-question/009-the-answer-body-is-one-closed-schema-and-its-reader-derives-the-kind.adoc[ADR
 * runtime-question/009]).
 *
 * @since 0.1
 */
@UtilityClass
public class AnswerBodyReader {

    /** The largest answer body read, in bytes of its UTF-8 form. */
    public static final int MAX_BODY_BYTES = 65_536;

    /** The largest number of parts of one answer: a decision has one to six parts. */
    public static final int MAX_PARTS = 6;

    private static final Pattern QUESTION_ID = Pattern.compile("Q-\\d{3,6}");
    private static final Pattern BRANCH_KEY = Pattern.compile("[a-z][a-z0-9_]{1,31}");
    private static final int MAX_OWN_WORDS = 4000;
    private static final int MAX_NOTE = 2000;
    private static final int MAX_BRANCH_KEYS = 64;
    private static final BigDecimal MIN_NUMBER = BigDecimal.valueOf(Long.MIN_VALUE);
    private static final BigDecimal MAX_NUMBER = BigDecimal.valueOf(Long.MAX_VALUE);

    private static final String REVISION = "revision";
    private static final String PARTS = "parts";
    private static final String NONE_FITS = "none_fits";
    private static final String LATER = "later";
    private static final String QUESTION_ID_MEMBER = "question_id";
    private static final String BRANCH_KEYS = "branch_keys";
    private static final String VALUE = "value";
    private static final String OWN_WORDS = "own_words";
    private static final String NOTE = "note";

    private static final List<String> ROOT_MEMBERS = List.of(REVISION, PARTS, NONE_FITS, LATER);
    private static final List<String> PART_MEMBERS = List.of(QUESTION_ID_MEMBER, BRANCH_KEYS, VALUE, OWN_WORDS, NOTE);

    /**
     * @return the closed root members, in schema order
     */
    static List<String> rootMembers() {
        return ROOT_MEMBERS;
    }

    /**
     * @return the closed part members, in schema order
     */
    static List<String> partMembers() {
        return PART_MEMBERS;
    }

    /**
     * The answer a body carries: the parts of an {@link AnswerRequest}, or the whole decision's _none fits_ or
     * _later_.
     *
     * @since 0.1
     */
    public sealed interface AnswerBody permits AnswerBody.Parts, AnswerBody.NoneFits, AnswerBody.Later {

        /** @return the revision the answer answers */
        int revision();

        /**
         * The answer to every part of the decision, keyed by its {@code question_id} in the order of the body.
         *
         * @param revision the revision answered
         * @param parts    the answer per question id
         * @since 0.1
         */
        record Parts(int revision, Map<String, PartAnswer> parts) implements AnswerBody {

            /**
             * @throws NullPointerException     if a component is {@code null}
             * @throws IllegalArgumentException if no part is answered
             */
            public Parts {
                Objects.requireNonNull(parts, PARTS);
                if (parts.isEmpty()) {
                    throw new IllegalArgumentException("An answer answers at least one part");
                }
                parts = Collections.unmodifiableMap(new LinkedHashMap<>(parts));
            }
        }

        /**
         * The whole decision answered _none fits_.
         *
         * @param revision the revision answered
         * @since 0.1
         */
        record NoneFits(int revision) implements AnswerBody {
        }

        /**
         * The whole decision answered _later_, which answers nothing and leaves it open.
         *
         * @param revision the revision the body names
         * @since 0.1
         */
        record Later(int revision) implements AnswerBody {
        }
    }

    /**
     * A refusal of an answer body, naming the JSON Pointer of the member and the reason; the reason repeats no text of
     * the operator.
     *
     * @since 0.1
     */
    public static final class AnswerBodyRefusal extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        private final String pointer;
        private final String detail;

        private AnswerBodyRefusal(String pointer, String detail) {
            super("the answer body at '%s': %s".formatted(pointer, detail));
            this.pointer = pointer;
            this.detail = detail;
        }

        /** @return the JSON Pointer of the member that broke a rule; empty for the body as a whole */
        public String pointer() {
            return pointer;
        }

        /** @return what is wrong with the member, naming no text of the operator */
        public String detail() {
            return detail;
        }
    }

    /**
     * Reads the answer body.
     *
     * @param body the UTF-8 JSON body
     * @return the parts of the answer, or the whole-decision _none fits_ or _later_
     * @throws NullPointerException if {@code body} is {@code null}
     * @throws AnswerBodyRefusal    if the body is over the bound, not JSON, or breaks a rule
     */
    public static AnswerBody read(byte[] body) {
        Objects.requireNonNull(body, "body");
        if (body.length > MAX_BODY_BYTES) {
            throw refused("", "the body is larger than %d bytes".formatted(MAX_BODY_BYTES));
        }
        JsonNode root;
        try {
            root = JsonDocument.parse(body, "answer body");
        } catch (ProfileRefusal refusal) {
            throw refused(refusal.pointer(), "the body is not readable JSON");
        }
        if (!root.isObject()) {
            throw refused("", "the body is not a JSON object");
        }
        root.members().keySet().stream().filter(member -> !ROOT_MEMBERS.contains(member)).findFirst()
                .ifPresent(member -> {
                    throw refused("/" + escape(member), "is an unknown member");
                });
        var revision = revision(root);
        var present = List.of(PARTS, NONE_FITS, LATER).stream().filter(name -> root.member(name).isPresent())
                .toList();
        if (present.isEmpty()) {
            throw refused("", "names no parts, none_fits or later");
        }
        if (present.size() > 1) {
            throw refused("/" + present.get(1), "cannot be given with " + present.getFirst());
        }
        return switch (present.getFirst()) {
            case PARTS -> new AnswerBody.Parts(revision, parts(root.member(PARTS).orElseThrow()));
            case NONE_FITS -> {
                requireTrue(root.member(NONE_FITS).orElseThrow(), "/" + NONE_FITS);
                yield new AnswerBody.NoneFits(revision);
            }
            default -> {
                requireTrue(root.member(LATER).orElseThrow(), "/" + LATER);
                yield new AnswerBody.Later(revision);
            }
        };
    }

    private static int revision(JsonNode root) {
        var node = root.member(REVISION);
        if (node.isEmpty()) {
            throw refused("/" + REVISION, "is missing");
        }
        if (!node.get().isNumber()) {
            throw refused("/" + REVISION, "is not an integer");
        }
        var number = node.get().decimalValue().orElseThrow();
        if (number.stripTrailingZeros().scale() > 0) {
            throw refused("/" + REVISION, "is not an integer");
        }
        if (number.compareTo(BigDecimal.ONE) < 0 || number.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) {
            throw refused("/" + REVISION, "is not a positive revision");
        }
        return number.intValueExact();
    }

    private static void requireTrue(JsonNode node, String pointer) {
        if (!node.isBoolean() || !node.booleanValue().orElse(false)) {
            throw refused(pointer, "must be true");
        }
    }

    private static Map<String, PartAnswer> parts(JsonNode node) {
        if (!node.isArray()) {
            throw refused("/" + PARTS, "is not an array");
        }
        var elements = node.elements();
        if (elements.isEmpty()) {
            throw refused("/" + PARTS, "names no part");
        }
        if (elements.size() > MAX_PARTS) {
            throw refused("/" + PARTS, "names more than %d parts".formatted(MAX_PARTS));
        }
        var parts = new LinkedHashMap<String, PartAnswer>();
        for (var index = 0; index < elements.size(); index++) {
            var pointer = "/" + PARTS + "/" + index;
            var part = parts(elements.get(index), pointer);
            if (parts.putIfAbsent(part.questionId(), part.answer()) != null) {
                throw refused(pointer + "/" + QUESTION_ID_MEMBER, "is answered twice");
            }
        }
        return parts;
    }

    private static Part parts(JsonNode element, String pointer) {
        if (!element.isObject()) {
            throw refused(pointer, "is not an object");
        }
        element.members().keySet().stream().filter(member -> !PART_MEMBERS.contains(member)).findFirst()
                .ifPresent(member -> {
                    throw refused(pointer + "/" + escape(member), "is an unknown member");
                });
        var questionIdNode = element.member(QUESTION_ID_MEMBER);
        if (questionIdNode.isEmpty()) {
            throw refused(pointer + "/" + QUESTION_ID_MEMBER, "is missing");
        }
        var questionId = questionIdNode.get().text().orElse(null);
        if (questionId == null || !QUESTION_ID.matcher(questionId).matches()) {
            throw refused(pointer + "/" + QUESTION_ID_MEMBER, "is not a question id");
        }
        var branchKeys = branchKeys(element, pointer).orElse(null);
        var value = value(element, pointer).orElse(null);
        var ownWords = ownWords(element, pointer).orElse(null);
        var note = note(element, pointer).orElse(null);
        if (branchKeys != null && value != null) {
            throw refused(pointer + "/" + VALUE, "cannot be given with branch_keys");
        }
        if (branchKeys == null && value == null && ownWords == null) {
            throw refused(pointer, "names no answer: branch_keys, value or own_words is required");
        }
        var keys = branchKeys == null ? List.<String>of() : branchKeys;
        var answer = PartAnswer.builder().kind(AnswerKind.CHOSEN).branchKeys(keys).value(value)
                .ownWords(ownWords).note(note).interpretation(null).build();
        return new Part(questionId, answer);
    }

    private record Part(String questionId, PartAnswer answer) {
    }

    private static Optional<List<String>> branchKeys(JsonNode element, String pointer) {
        var node = element.member(BRANCH_KEYS);
        if (node.isEmpty()) {
            return Optional.empty();
        }
        var at = pointer + "/" + BRANCH_KEYS;
        if (!node.get().isArray()) {
            throw refused(at, "is not an array");
        }
        var elements = node.get().elements();
        if (elements.isEmpty()) {
            throw refused(at, "names no option");
        }
        if (elements.size() > MAX_BRANCH_KEYS) {
            throw refused(at, "names more than %d options".formatted(MAX_BRANCH_KEYS));
        }
        var keys = new ArrayList<String>(elements.size());
        var seen = new HashSet<String>();
        for (var index = 0; index < elements.size(); index++) {
            var key = elements.get(index).text().orElse(null);
            if (key == null || !BRANCH_KEY.matcher(key).matches()) {
                throw refused(at + "/" + index, "is not a branch key");
            }
            if (!seen.add(key)) {
                throw refused(at + "/" + index, "is given twice");
            }
            keys.add(key);
        }
        return Optional.of(List.copyOf(keys));
    }

    private static Optional<AnswerValue> value(JsonNode element, String pointer) {
        var node = element.member(VALUE);
        if (node.isEmpty()) {
            return Optional.empty();
        }
        var at = pointer + "/" + VALUE;
        if (node.get().isString()) {
            return Optional.of(new AnswerValue.Text(node.get().text().orElse("")));
        }
        if (node.get().isInteger() || node.get().isNumber()) {
            BigDecimal number = node.get().decimalValue().orElse(null);
            if (number == null) {
                throw refused(at, "is neither a text nor a number");
            }
            if (number.compareTo(MIN_NUMBER) < 0 || number.compareTo(MAX_NUMBER) > 0) {
                throw refused(at, "is outside the numeric range");
            }
            return Optional.of(new AnswerValue.Numeric(number));
        }
        throw refused(at, "is neither a text nor a number");
    }

    private static Optional<String> ownWords(JsonNode element, String pointer) {
        var node = element.member(OWN_WORDS);
        if (node.isEmpty()) {
            return Optional.empty();
        }
        var text = node.get().text().orElse(null);
        if (text == null) {
            throw refused(pointer + "/" + OWN_WORDS, "is not a text");
        }
        var length = text.codePointCount(0, text.length());
        if (length < 1 || length > MAX_OWN_WORDS) {
            throw refused(pointer + "/" + OWN_WORDS, "must have 1 to %d characters".formatted(MAX_OWN_WORDS));
        }
        return Optional.of(text);
    }

    private static Optional<String> note(JsonNode element, String pointer) {
        var node = element.member(NOTE);
        if (node.isEmpty()) {
            return Optional.empty();
        }
        var text = node.get().text().orElse(null);
        if (text == null) {
            throw refused(pointer + "/" + NOTE, "is not a text");
        }
        if (text.codePointCount(0, text.length()) > MAX_NOTE) {
            throw refused(pointer + "/" + NOTE, "must have at most %d characters".formatted(MAX_NOTE));
        }
        return Optional.of(text);
    }

    private static String escape(String member) {
        return member.replace("~", "~0").replace("/", "~1");
    }

    private static AnswerBodyRefusal refused(String pointer, String detail) {
        return new AnswerBodyRefusal(pointer, detail);
    }
}
