/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.corpus;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.RoleCatalog;
import de.planmarshall.core.role.corpus.CorpusViolation.Rule;
import de.planmarshall.core.role.corpus.JsonValue.JsonBoolean;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonNull;
import de.planmarshall.core.role.corpus.JsonValue.JsonNumber;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;

/**
 * Validates the items of the model verification corpus (PM-WORK-6): the Java form of {@code validate.py} of the corpus
 * for its own items. Every violation is reported as a {@link CorpusViolation}; none is thrown.
 * <p>
 * An item is every {@code *.json} file below the corpus root outside a directory {@code schema/} or {@code context/}
 * at any depth and outside the directory {@code sources/} of the corpus root, which only the local verification of the
 * project's own development reads (the repository {@code pm-mcp-verification}). Each is checked against the item schema
 * {@code verification-item.schema.json} of this package, which every consumer shares, with the keyword subset of
 * {@link SchemaSubset}, and against the rules the schema cannot express: the id equals the path without {@code .json}, the topic equals the
 * directory, ids are unique, the canary is the corpus canary, a closed answer ({@code exact_choice}, {@code label}) is
 * one of the choices, a rubric method has rubric items unless the item is a control ({@code expected_empty}), an item of
 * the topic {@code kit-item} names a shipped {@code zero_tool} role (ADR {@code core-role/014}), context files exist,
 * and provenance, review, grading, tags, group and the contamination note name no transient tool, stage or local path.
 * The group and the contamination note are covered beyond {@code validate.py}, which checks only the first
 * four. No item stored below the corpus is an imported one ({@code provenance.kind} {@code fetched} with an origin
 * naming the commit and the line of a source row): the corpus holds no text of a public dataset.
 * <p>
 * A further directory of items, such as the items the local verification generated from public datasets, is checked by
 * {@link #validate(Path)}: against the item schema, against {@code imported-item.schema.json}, and by the item rules,
 * their ids unique together with the corpus's own. An absent directory holds no item; an entry that is no directory, or
 * a directory whose files cannot be listed, is reported {@code unreadable} under the subject {@code items}.
 *
 * @since 0.1
 */
public final class CorpusValidator {

    /**
     * The {@code $id} of the item schema {@code verification-item.schema.json} of this package. An item that names a
     * schema in {@code $schema} names this one.
     */
    public static final String ITEM_SCHEMA_ID = "https://cuioss.de/plan-marshall-mcp/schemas/verification-item.json";

    /**
     * What a transient tool, stage or local path looks like, as {@code validate.py} defines it, with the meaning
     * Python gives its {@code \b} and {@code \d} ({@link PythonRegex}).
     */
    public static final Pattern TRANSIENT = PythonRegex.compile(
            "fixtures/|\\.plan/|pull\\.py|judge\\.py|corpus\\.py|test-pull|\\bStage \\d\\b|\\bE\\d{1,2}\\b"
                    + "|\\bV\\d{1,2}\\b|Part A");

    /** The subject a failure to list a further directory of items is reported under. */
    public static final String ITEMS = "items";

    /** The directory of the corpus root that holds the public sources, which no shipped module reads. */
    public static final String SOURCES = "sources";

    /** The directories whose files are no items, at any depth, as {@code validate.py} skips them. */
    private static final Set<String> NO_ITEMS = Set.of("schema", "context");

    /** The item topic that names the screener's prompt for kit items; only a {@code zero_tool} role is graded on it. */
    private static final String KIT_ITEM_TOPIC = "kit-item";

    private static final String JSON = ".json";
    private static final String CORPUS = ".";
    private static final String NOT_JSON = "not JSON: ";
    private static final Set<String> CLOSED_METHODS = Set.of("exact_choice", "label");
    private static final Set<String> RUBRIC_METHODS = Set.of("rubric_items", "rubric_properties");
    private static final List<String> TRANSIENT_MEMBERS = List.of("provenance", "review", "grading", "tags", "group",
            "contamination");

    private final Path corpusRoot;

    /**
     * @param corpusRoot the corpus root, holding the items and {@code context/}
     */
    public CorpusValidator(Path corpusRoot) {
        this.corpusRoot = Objects.requireNonNull(corpusRoot, "corpusRoot").toAbsolutePath().normalize();
    }

    /**
     * Validates the corpus.
     *
     * @return the violations, in the order of the checks; empty for a valid corpus
     */
    public List<CorpusViolation> validate() {
        return new Run().corpus();
    }

    /**
     * Validates the corpus and a further directory of items, such as the items generated from public datasets.
     *
     * @param itemsRoot the directory whose {@code *.json} files are the further items, at any depth
     * @return the violations, in the order of the checks; empty if the corpus and the further items are valid
     */
    public List<CorpusViolation> validate(Path itemsRoot) {
        var items = Objects.requireNonNull(itemsRoot, "itemsRoot").toAbsolutePath().normalize();
        var run = new Run();
        run.corpus();
        return run.generated(items);
    }

    /** The checks of one validation, collecting its violations. */
    private final class Run {

        private final List<CorpusViolation> violations = new ArrayList<>();
        private final Set<String> seen = new HashSet<>();

        private List<CorpusViolation> corpus() {
            if (!Files.isDirectory(corpusRoot)) {
                add(CORPUS, Rule.UNREADABLE, "the corpus root %s is no directory".formatted(corpusRoot));
                return List.copyOf(violations);
            }
            var files = files(corpusRoot, CORPUS);
            for (var file : files) {
                var relative = relative(corpusRoot, file);
                if (relative.endsWith(JSON) && isItem(relative)) {
                    item(file, id(relative), false);
                }
            }
            return List.copyOf(violations);
        }

        /**
         * Checks the generated items. An absent items directory holds none; an entry that is no directory is a
         * violation, never read as no generated items.
         */
        private List<CorpusViolation> generated(Path itemsRoot) {
            if (Files.notExists(itemsRoot, LinkOption.NOFOLLOW_LINKS)) {
                return List.copyOf(violations);
            }
            if (!Files.isDirectory(itemsRoot)) {
                add(ITEMS, Rule.UNREADABLE,
                        "the generated items %s are no directory, so no item can be read".formatted(itemsRoot));
            } else {
                for (var file : files(itemsRoot, ITEMS)) {
                    var relative = relative(itemsRoot, file);
                    if (relative.endsWith(JSON)) {
                        item(file, id(relative), true);
                    }
                }
            }
            return List.copyOf(violations);
        }

        private void item(Path file, String id, boolean generated) {
            var document = document(file, id);
            if (document.isPresent()) {
                var item = document.get();
                SchemaSubset.validate(item, Schemas.ITEM).forEach(error -> add(id, Rule.SCHEMA, error));
                if (generated) {
                    SchemaSubset.validate(item, Schemas.IMPORTED_ITEM)
                            .forEach(error -> add(id, Rule.IMPORTED_ITEM, error));
                }
                if (item instanceof JsonObject object) {
                    rules(object, id);
                    if (!generated && isImported(object)) {
                        add(id, Rule.THIRD_PARTY_TEXT,
                                "an imported item is stored below the corpus; generated items belong below the cache "
                                        + "root");
                    }
                }
            }
            if (!seen.add(id)) {
                add(id, Rule.DUPLICATE_ID, "duplicate id");
            }
        }

        private Optional<JsonValue> document(Path file, String id) {
            try {
                return Optional.of(JsonValue.parse(Files.readAllBytes(file)));
            } catch (IOException e) {
                add(id, Rule.UNREADABLE, describe(e));
            } catch (MalformedJson e) {
                add(id, Rule.NOT_JSON, NOT_JSON + e.getMessage());
            }
            return Optional.empty();
        }

        private void rules(JsonObject item, String id) {
            identity(item, id);
            kitItemRole(item, id);
            grading(item, id);
            contextFiles(item, id);
            transientNames(item, id);
        }

        /** Checks that the id equals the path, the topic the directory, and the canary is the corpus canary. */
        private void identity(JsonObject item, String id) {
            var itemId = item.get("id");
            if (!itemId.map(value -> value instanceof JsonString(var named) && named.equals(id)).orElse(false)) {
                add(id, Rule.ID_PATH, "id %s differs from the path '%s'".formatted(text(itemId.orElse(null)), id));
            }
            var directory = id.contains("/") ? id.substring(0, id.lastIndexOf('/')) : id;
            if (!string(item, "topic").filter(directory::equals).isPresent()) {
                add(id, Rule.TOPIC_DIRECTORY, "topic differs from the directory");
            }
            if (!string(item, "canary").filter(CorpusFields.CANARY::equals).isPresent()) {
                add(id, Rule.CANARY, "missing or wrong canary");
            }
        }

        /**
         * Checks that an item of the topic {@code kit-item} names a {@code zero_tool} role: no other role has the
         * topic, so the item would grade nothing, and one of the generic role would grade every {@code writer} and
         * {@code read_only} role as {@code generic}. An item without a role is the schema's violation alone.
         */
        private void kitItemRole(JsonObject item, String id) {
            if (string(item, "topic").filter(KIT_ITEM_TOPIC::equals).isEmpty()) {
                return;
            }
            string(item, "role").filter(role -> !RoleCatalog.SHIPPED_ZERO_TOOL_ROLES.contains(role))
                    .ifPresent(role -> add(id, Rule.KIT_ITEM_ROLE,
                            "the role '%s' of a kit-item item is not zero_tool".formatted(role)));
        }

        /** Checks that a closed answer is one of the choices and a rubric has items unless the item is a control. */
        private void grading(JsonObject item, String id) {
            var method = string(object(item, "grading").orElse(null), "method").orElse("");
            var target = object(item, "target");
            var input = object(item, "input");
            if (CLOSED_METHODS.contains(method) && !answerAmongChoices(target.orElse(null), input.orElse(null))) {
                add(id, Rule.CLOSED_ANSWER, "a closed answer must be one of the choices");
            }
            if (RUBRIC_METHODS.contains(method) && !truthy(target.flatMap(value -> value.get("items")).orElse(null))
                    && !truthy(target.flatMap(value -> value.get("expected_empty")).orElse(null))) {
                add(id, Rule.RUBRIC_ITEMS, "a rubric needs items, or expected_empty for a control");
            }
        }

        /** Checks that every context file the input names exists. */
        private void contextFiles(JsonObject item, String id) {
            var input = object(item, "input");
            if (input.flatMap(value -> value.get("context")).orElse(null) instanceof JsonList(var contexts)) {
                for (var context : contexts) {
                    if (context instanceof JsonString(var path) && !isFile(path)) {
                        add(id, Rule.CONTEXT_FILE, "context file %s is missing".formatted(path));
                    }
                }
            }
        }

        /**
         * Checks that provenance, review, grading, tags, group and the contamination note name no transient tool, stage
         * or local path.
         */
        private void transientNames(JsonObject item, String id) {
            var named = new LinkedHashMap<String, JsonValue>();
            TRANSIENT_MEMBERS.forEach(member -> named.put(member, item.get(member).orElse(new JsonNull())));
            var matcher = TRANSIENT.matcher(new JsonObject(named).toJson());
            while (matcher.find()) {
                add(id, Rule.TRANSIENT_NAME, "names a transient tool or stage: '%s'".formatted(matcher.group()));
            }
        }

        private boolean answerAmongChoices(@Nullable JsonObject target, @Nullable JsonObject input) {
            var choices = input == null ? null : input.get("choices").orElse(null);
            if (!(choices instanceof JsonList(var list)) || list.isEmpty()) {
                return false;
            }
            var answer = target == null ? new JsonNull() : target.get("answer").orElse(new JsonNull());
            return list.stream().anyMatch(choice -> SchemaSubset.same(choice, answer));
        }

        private boolean isFile(String path) {
            try {
                return Files.isRegularFile(corpusRoot.resolve(path));
            } catch (InvalidPathException _) {
                return false;
            }
        }

        /**
         * @param root    the directory whose regular files are listed
         * @param subject the subject a listing failure is reported under: {@code .} for the corpus, {@code items} for
         *                the generated items
         */
        private List<Path> files(Path root, String subject) {
            try (Stream<Path> walk = Files.walk(root)) {
                return walk.filter(Files::isRegularFile)
                        .sorted(Comparator.comparing(file -> relative(root, file))).toList();
            } catch (IOException | UncheckedIOException e) {
                add(subject, Rule.UNREADABLE,
                        "the files below %s cannot be listed: %s".formatted(root, e.getMessage()));
                return List.of();
            }
        }

        private void add(String subject, Rule rule, String detail) {
            violations.add(new CorpusViolation(subject, rule, detail));
        }
    }

    /** The schema resources of the item and of the imported item, read on first use. */
    private static final class Schemas {

        private static final JsonValue ITEM = resource("verification-item.schema.json");
        private static final JsonValue IMPORTED_ITEM = resource("imported-item.schema.json");

        private Schemas() {
        }

        private static JsonValue resource(String name) {
            try (var in = CorpusValidator.class.getResourceAsStream(name)) {
                if (in == null) {
                    throw new IllegalStateException("the schema resource %s is not on the class path".formatted(name));
                }
                return JsonValue.parse(in.readAllBytes());
            } catch (IOException e) {
                throw new UncheckedIOException("the schema resource %s cannot be read".formatted(name), e);
            }
        }
    }

    /**
     * @return {@code true} for an item in the imported form: fetched, its origin naming the commit and the line of a
     *         row of a source; an item of the corpus's own part fetched from a review comment names no line
     */
    private static boolean isImported(JsonObject item) {
        var provenance = object(item, "provenance");
        var origin = provenance.flatMap(value -> object(value, "origin"));
        return string(provenance.orElse(null), "kind").filter(ImportedItem.Provenance.KIND::equals).isPresent()
                && origin.flatMap(value -> value.get("commit")).isPresent()
                && origin.flatMap(value -> value.get("line")).isPresent();
    }

    /**
     * @return {@code true} for a file that is an item: outside every directory {@code schema/} and {@code context/}
     *         at any depth, as {@code validate.py} skips them, and outside the {@code sources/} directory of the corpus
     *         root, which only the local verification reads; a {@code sources} directory deeper in the tree holds items
     */
    private static boolean isItem(String relative) {
        var segments = relative.split("/");
        return !SOURCES.equals(segments[0]) && Stream.of(segments).noneMatch(NO_ITEMS::contains);
    }

    private static String id(String relative) {
        return relative.substring(0, relative.length() - JSON.length());
    }

    private static String relative(Path root, Path file) {
        var relative = root.relativize(file);
        var names = new ArrayList<String>();
        relative.forEach(name -> names.add(name.toString()));
        return String.join("/", names);
    }

    private static Optional<JsonObject> object(JsonObject parent, String name) {
        return parent.get(name).filter(JsonObject.class::isInstance).map(JsonObject.class::cast);
    }

    private static Optional<String> string(@Nullable JsonObject parent, String name) {
        return parent == null ? Optional.empty()
                : parent.get(name).filter(JsonString.class::isInstance)
                .map(value -> ((JsonString) value).value());
    }

    private static String text(@Nullable JsonValue value) {
        if (value == null) {
            return "None";
        }
        if (value instanceof JsonString(var string)) {
            return "'" + string + "'";
        }
        return value.toJson();
    }

    /** @return {@code true} for a value Python reads as true: present, and not null, false, zero or empty */
    private static boolean truthy(@Nullable JsonValue value) {
        return switch (value) {
            case null -> false;
            case JsonNull _ -> false;
            case JsonBoolean(var bool) -> bool;
            case JsonNumber(var number, _) -> number.signum() != 0;
            case JsonString(var string) -> !string.isEmpty();
            case JsonList(var elements) -> !elements.isEmpty();
            case JsonObject(var members) -> !members.isEmpty();
        };
    }

    private static String describe(IOException e) {
        return "cannot be read: " + e;
    }
}
