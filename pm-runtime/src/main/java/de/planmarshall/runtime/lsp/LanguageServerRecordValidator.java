/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.lsp;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;

/**
 * Validates one language-server record against its closed schema, {@code language-server-v1} (Domain Extensions §
 * Catalogues as Data, Language Servers; § Validation).
 *
 * @since 0.1
 */
@UtilityClass
public class LanguageServerRecordValidator {

    /** The format version of the catalogue document. */
    public static final int FORMAT_VERSION = 1;

    /** The member names of the record schema. */
    public static final String NAME_LANGUAGE_ID = "language_id";
    public static final String NAME_EXECUTABLE = "executable";
    public static final String NAME_ARGS = "args";
    public static final String NAME_INSTALL_HINT = "install_hint";
    public static final String NAME_FILE_GLOBS = "file_globs";
    public static final String NAME_ENABLED = "enabled";

    /** The members a record may carry. */
    static final Set<String> MEMBERS = Set.of(NAME_LANGUAGE_ID, NAME_EXECUTABLE, NAME_ARGS, NAME_INSTALL_HINT,
            NAME_FILE_GLOBS, NAME_ENABLED);

    /** The members a record must carry. */
    static final List<String> REQUIRED = List.of(NAME_LANGUAGE_ID, NAME_EXECUTABLE, NAME_ARGS, NAME_INSTALL_HINT,
            NAME_FILE_GLOBS);

    /** The language-id grammar of {@code ProjectEnrolment}. */
    public static final String LANGUAGE_ID_PATTERN = "^[a-z][a-z0-9-]{0,31}$";

    /** The executable-name grammar: a bare name, never a path. */
    public static final String EXECUTABLE_PATTERN = "^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$";

    /** The largest argument count of a record. */
    public static final int MAX_ARGS = 128;

    /** The largest file-glob count of a record. */
    public static final int MAX_FILE_GLOBS = 128;

    /** The greatest length of an install hint. */
    public static final int MAX_INSTALL_HINT = 2000;

    /** The greatest length of one argument or one file glob. */
    public static final int MAX_TEXT = 1024;

    /** The install-hint grammar: no control or BMP format character, in a pattern portable across regex engines. */
    public static final String INSTALL_HINT_PATTERN =
            "^[^\\u0000-\\u001F\\u007F-\\u009F\\u00AD\\u0600-\\u0605\\u061C\\u06DD\\u070F\\u0890-\\u0891"
                    + "\\u08E2\\u180E\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\u2066-\\u206F\\uFEFF"
                    + "\\uFFF9-\\uFFFB]*$";

    private static final Pattern LANGUAGE_ID = Pattern.compile(LANGUAGE_ID_PATTERN);
    private static final Pattern EXECUTABLE = Pattern.compile(EXECUTABLE_PATTERN);
    private static final Pattern INSTALL_HINT = Pattern.compile(INSTALL_HINT_PATTERN);

    /**
     * @param document the record document, UTF-8 encoded
     * @param fileName the record file, as a refusal names it
     * @return the validated record
     * @throws LanguageServerRecordRefusal if the document is unreadable or breaks a rule of the schema
     */
    public static LanguageServerRecord validate(byte[] document, String fileName) {
        JsonNode tree;
        try {
            tree = JsonDocument.parse(document, fileName);
        } catch (ProfileRefusal refusal) {
            throw LanguageServerRecordRefusal.unreadable(fileName, refusal.pointer(), refusal.detail());
        }
        return validate(tree, fileName);
    }

    /**
     * @param document the record tree
     * @param fileName the record file, as a refusal names it
     * @return the validated record
     * @throws LanguageServerRecordRefusal if the document breaks a rule of the schema
     */
    public static LanguageServerRecord validate(JsonNode document, String fileName) {
        return new Checker(fileName).check(document);
    }

    /** The checks of one record document; it carries the file name a refusal names. */
    static final class Checker {

        private final String document;

        private Checker(String document) {
            this.document = document;
        }

        private LanguageServerRecord check(JsonNode root) {
            object(root, "", "language-server record");
            requireMembers(root, "");
            var languageId = pattern(required(root, NAME_LANGUAGE_ID), pointer("", NAME_LANGUAGE_ID), NAME_LANGUAGE_ID,
                    LANGUAGE_ID, "a language id");
            var executable = pattern(required(root, NAME_EXECUTABLE), pointer("", NAME_EXECUTABLE), NAME_EXECUTABLE,
                    EXECUTABLE, "an executable name");
            var args = strings(required(root, NAME_ARGS), NAME_ARGS, MAX_ARGS, false);
            var installHint = text(required(root, NAME_INSTALL_HINT), pointer("", NAME_INSTALL_HINT),
                    NAME_INSTALL_HINT, MAX_INSTALL_HINT);
            if (installHint.isEmpty()) {
                throw LanguageServerRecordRefusal.invalid(document, pointer("", NAME_INSTALL_HINT),
                        "'install_hint' is not empty");
            }
            if (!INSTALL_HINT.matcher(installHint).matches()) {
                throw LanguageServerRecordRefusal.invalid(document, pointer("", NAME_INSTALL_HINT),
                        "'install_hint' carries no control or escape character");
            }
            var fileGlobs = strings(required(root, NAME_FILE_GLOBS), NAME_FILE_GLOBS, MAX_FILE_GLOBS, true);
            var enabled = root.member(NAME_ENABLED).map(node -> bool(node, pointer("", NAME_ENABLED), NAME_ENABLED))
                    .orElse(true);
            return LanguageServerRecord.builder()
                    .languageId(languageId)
                    .executable(executable)
                    .args(args)
                    .installHint(installHint)
                    .fileGlobs(fileGlobs)
                    .enabled(enabled)
                    .build();
        }

        private String pattern(JsonNode node, String pointer, String name, Pattern pattern, String what) {
            var value = text(node, pointer, name, MAX_TEXT);
            if (!pattern.matcher(value).matches()) {
                throw LanguageServerRecordRefusal.invalid(document, pointer,
                        "'%s' is not %s: '%s'".formatted(name, what, value));
            }
            return value;
        }

        private List<String> strings(JsonNode node, String name, int max, boolean unique) {
            var pointer = pointer("", name);
            if (!node.isArray()) {
                throw LanguageServerRecordRefusal.invalid(document, pointer,
                        "'%s' is a JSON array".formatted(name));
            }
            var elements = node.elements();
            if (elements.size() > max) {
                throw LanguageServerRecordRefusal.invalid(document, pointer,
                        "'%s' holds %d values, more than %d".formatted(name, elements.size(), max));
            }
            var values = new ArrayList<String>();
            var seen = new LinkedHashSet<String>();
            for (var index = 0; index < elements.size(); index++) {
                var elementPointer = pointer + "/" + index;
                var value = text(elements.get(index), elementPointer, name + "[" + index + "]", MAX_TEXT);
                if (value.isEmpty()) {
                    throw LanguageServerRecordRefusal.invalid(document, elementPointer,
                            "'%s' is not empty".formatted(name));
                }
                if (unique && !seen.add(value)) {
                    throw LanguageServerRecordRefusal.invalid(document, elementPointer,
                            "the value '%s' occurs twice".formatted(value));
                }
                values.add(value);
            }
            return values;
        }

        private void object(JsonNode node, String pointer, String name) {
            if (!node.isObject()) {
                throw LanguageServerRecordRefusal.invalid(document, pointer, "'%s' is a JSON object".formatted(name));
            }
            for (var member : node.members().keySet()) {
                if (!MEMBERS.contains(member)) {
                    throw LanguageServerRecordRefusal.invalid(document, pointer(pointer, member),
                            "'%s' declares no member '%s'".formatted(name, member));
                }
            }
        }

        private void requireMembers(JsonNode node, String pointer) {
            for (var member : REQUIRED) {
                if (node.member(member).isEmpty()) {
                    throw LanguageServerRecordRefusal.invalid(document, pointer(pointer, member),
                            "the record requires '%s'".formatted(member));
                }
            }
        }

        private JsonNode required(JsonNode node, String name) {
            return node.member(name).orElseThrow(() -> LanguageServerRecordRefusal.invalid(document, pointer("", name),
                    "the record requires '%s'".formatted(name)));
        }

        private String text(JsonNode node, String pointer, String name, int max) {
            var value = node.text().orElseThrow(() -> LanguageServerRecordRefusal.invalid(document, pointer,
                    "'%s' is a JSON string".formatted(name)));
            var characters = value.codePointCount(0, value.length());
            if (characters > max) {
                throw LanguageServerRecordRefusal.invalid(document, pointer, "'%s' has %d characters, more than %d"
                        .formatted(name, characters, max));
            }
            return value;
        }

        private boolean bool(JsonNode node, String pointer, String name) {
            return node.booleanValue().orElseThrow(() -> LanguageServerRecordRefusal.invalid(document, pointer,
                    "'%s' is a JSON boolean".formatted(name)));
        }

        private String pointer(String parent, String name) {
            return LanguageServerRecordRefusal.pointer(parent, name);
        }
    }
}
