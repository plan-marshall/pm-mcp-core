/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.corpus.sources;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.corpus.CorpusFields;
import de.planmarshall.core.role.corpus.CorpusValidator;
import de.planmarshall.core.role.corpus.CorpusViolation;
import de.planmarshall.core.role.corpus.CorpusViolation.Rule;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;
import de.planmarshall.core.role.corpus.MalformedJson;
import de.planmarshall.core.role.corpus.SchemaSubset;
import de.planmarshall.core.store.StoreRefusal;

/**
 * Validates the model verification corpus together with its public sources (PM-WORK-6), for the local verification of
 * the project's own development: the items of the corpus by {@link CorpusValidator}, plus the rules of its sources.
 * Every violation is reported as a {@link CorpusViolation}; none is thrown.
 * <p>
 * The {@code sources} entry of the corpus root is read by the rules of {@link CorpusImport}: absent, the corpus has
 * no sources; present but no directory, or a directory that cannot be listed, it is reported {@code unreadable}, as the
 * import refuses that corpus. Every directory below {@code sources/} is a source: its {@code manifest.json} and
 * {@code overlay.json} must be valid against {@code source-manifest.schema.json} and {@code source-overlay.schema.json}
 * of this package and read with their codecs, the manifest must name its directory, and the overlay its source and a
 * file of the manifest. {@code ATTRIBUTION.md} at the corpus root has exactly one {@code ## <name>} section per source.
 * No third-party text is stored below the corpus: no file has the SHA-256 of a file a manifest names.
 * <p>
 * The items an import generated below a cache root are checked by {@link #validate(Path)}, through
 * {@link CorpusValidator#validate(Path)} on the cache's {@code items} directory.
 *
 * @since 0.1
 */
public final class SourceValidator {

    /** The attribution of the sources, relative to the corpus root. */
    public static final String ATTRIBUTION = "ATTRIBUTION.md";

    private static final String NOT_JSON = "not JSON: ";

    private final Path corpusRoot;

    /**
     * @param corpusRoot the corpus root, holding {@code schema/}, the items and {@code sources/}
     */
    public SourceValidator(Path corpusRoot) {
        this.corpusRoot = Objects.requireNonNull(corpusRoot, "corpusRoot").toAbsolutePath().normalize();
    }

    /**
     * Validates the corpus and its sources.
     *
     * @return the violations of the items, then those of the sources; empty for a valid corpus
     */
    public List<CorpusViolation> validate() {
        var violations = new ArrayList<>(new CorpusValidator(corpusRoot).validate());
        violations.addAll(new Run().sources());
        return List.copyOf(violations);
    }

    /**
     * Validates the corpus, its sources and the items an import generated below the cache root.
     *
     * @param cacheRoot the cache root whose {@code items/} directory holds the generated items
     * @return the violations of the items and the generated items, then those of the sources; empty if all are valid
     */
    public List<CorpusViolation> validate(Path cacheRoot) {
        var items = Objects.requireNonNull(cacheRoot, "cacheRoot").toAbsolutePath().normalize()
                .resolve(CorpusImport.ITEMS);
        var violations = new ArrayList<>(new CorpusValidator(corpusRoot).validate(items));
        violations.addAll(new Run().sources());
        return List.copyOf(violations);
    }

    /** The checks of the sources of one validation, collecting their violations. */
    private final class Run {

        private final List<CorpusViolation> violations = new ArrayList<>();

        /**
         * Checks the sources by the rules {@link CorpusImport} reads them with, then the files of the corpus against
         * the hashes the manifests name: an absent {@code sources} entry is a corpus without sources; an entry that is
         * no directory (a file, a dangling link, an entry that cannot be told to be absent) and a directory that cannot
         * be listed are violations, never read as no sources.
         */
        private List<CorpusViolation> sources() {
            var sources = corpusRoot.resolve(CorpusImport.SOURCES);
            if (Files.notExists(sources, LinkOption.NOFOLLOW_LINKS)) {
                return List.copyOf(violations);
            }
            if (!Files.isDirectory(sources)) {
                add(CorpusImport.SOURCES, Rule.UNREADABLE,
                        "the sources %s are no directory, so no source can be read".formatted(sources));
                return List.copyOf(violations);
            }
            var hashes = new HashSet<String>();
            var names = new ArrayList<String>();
            for (var directory : directories(sources)) {
                var name = directory.getFileName().toString();
                names.add(name);
                var prefix = CorpusImport.SOURCES + "/" + name + "/";
                var manifestSubject = prefix + CorpusImport.MANIFEST;
                var manifest = format(directory.resolve(CorpusImport.MANIFEST), manifestSubject, Schemas.MANIFEST,
                        Rule.MANIFEST, SourceManifestCodec::read);
                manifest.ifPresent(document -> hashes.addAll(fileHashes(document.value())));
                var manifestRead = manifest.map(Document::decoded).orElse(null);
                if (manifestRead != null) {
                    manifest(manifestRead, manifestSubject, name);
                }
                var overlaySubject = prefix + CorpusImport.OVERLAY;
                var overlayRead = format(directory.resolve(CorpusImport.OVERLAY), overlaySubject, Schemas.OVERLAY,
                        Rule.OVERLAY, SourceOverlayCodec::read).map(Document::decoded).orElse(null);
                if (overlayRead != null) {
                    overlay(overlayRead, overlaySubject, name, manifestRead);
                }
            }
            attribution(names);
            thirdPartyFiles(hashes);
            return List.copyOf(violations);
        }

        private void manifest(SourceManifest manifest, String subject, String name) {
            if (!manifest.name().equals(name)) {
                add(subject, Rule.MANIFEST, "the manifest names the source '%s' in the directory '%s'"
                        .formatted(manifest.name(), name));
            }
        }

        private void overlay(SourceOverlay overlay, String subject, String name, @Nullable SourceManifest manifest) {
            if (!overlay.source().equals(name)) {
                add(subject, Rule.OVERLAY, "the overlay names the source '%s' in the directory '%s'"
                        .formatted(overlay.source(), name));
            }
            if (manifest != null && manifest.file(overlay.file()).isEmpty()) {
                add(subject, Rule.OVERLAY,
                        "the overlay reads the file '%s' the manifest does not name".formatted(overlay.file()));
            }
        }

        /**
         * Reads a document of a source, checks it against its schema and, if it is valid, reads it with its codec.
         *
         * @return the document; empty if it is missing, unreadable or no JSON
         */
        private <T> Optional<Document<T>> format(Path file, String subject, JsonValue schema, Rule rule,
                BiFunction<Path, byte[], T> codec) {
            if (!Files.isRegularFile(file)) {
                add(subject, rule, "the file is missing");
                return Optional.empty();
            }
            try {
                var bytes = Files.readAllBytes(file);
                var value = JsonValue.parse(bytes);
                var errors = SchemaSubset.validate(value, schema);
                errors.forEach(error -> add(subject, rule, error));
                var decoded = errors.isEmpty() ? decode(file, bytes, subject, rule, codec).orElse(null) : null;
                return Optional.of(new Document<>(value, decoded));
            } catch (IOException e) {
                add(subject, Rule.UNREADABLE, describe(e));
            } catch (MalformedJson e) {
                add(subject, rule, NOT_JSON + e.getMessage());
            }
            return Optional.empty();
        }

        /** @return the document read with its codec; empty, with the refusal reported, if the codec refuses it */
        private <T> Optional<T> decode(Path file, byte[] bytes, String subject, Rule rule,
                BiFunction<Path, byte[], T> codec) {
            try {
                return Optional.of(codec.apply(file, bytes));
            } catch (StoreRefusal e) {
                add(subject, rule, e.getMessage());
                return Optional.empty();
            }
        }

        private void attribution(List<String> names) {
            if (names.isEmpty()) {
                return;
            }
            var file = corpusRoot.resolve(ATTRIBUTION);
            if (!Files.isRegularFile(file)) {
                names.forEach(name -> add(ATTRIBUTION, Rule.ATTRIBUTION,
                        "%s is missing, so the source '%s' has no section".formatted(ATTRIBUTION, name)));
                return;
            }
            List<String> lines;
            try {
                lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            } catch (IOException e) {
                add(ATTRIBUTION, Rule.UNREADABLE, describe(e));
                return;
            }
            for (var name : names) {
                var heading = "## " + name;
                var sections = lines.stream().filter(line -> line.strip().equals(heading)).count();
                if (sections != 1) {
                    add(ATTRIBUTION, Rule.ATTRIBUTION, String.format(Locale.ROOT,
                            "the section '%s' appears %d times, not once", heading, sections));
                }
            }
        }

        private void thirdPartyFiles(Set<String> hashes) {
            if (hashes.isEmpty()) {
                return;
            }
            for (var file : files()) {
                var relative = relative(corpusRoot, file);
                try (var content = Files.newInputStream(file)) {
                    var hash = Sha256.hex(content);
                    if (hashes.contains(hash)) {
                        add(relative, Rule.THIRD_PARTY_TEXT,
                                "the file has the SHA-256 %s of a file a source manifest names".formatted(hash));
                    }
                } catch (IOException e) {
                    add(relative, Rule.UNREADABLE, describe(e));
                }
            }
        }

        /** @return the regular files below the corpus root; a listing failure is reported under the subject {@code .} */
        private List<Path> files() {
            try (Stream<Path> walk = Files.walk(corpusRoot)) {
                return walk.filter(Files::isRegularFile)
                        .sorted(Comparator.comparing(file -> relative(corpusRoot, file))).toList();
            } catch (IOException | UncheckedIOException e) {
                add(".", Rule.UNREADABLE,
                        "the files below %s cannot be listed: %s".formatted(corpusRoot, e.getMessage()));
                return List.of();
            }
        }

        private List<Path> directories(Path root) {
            try (Stream<Path> entries = Files.list(root)) {
                return entries.filter(Files::isDirectory).sorted().toList();
            } catch (IOException | UncheckedIOException e) {
                add(CorpusImport.SOURCES, Rule.UNREADABLE,
                        "the sources cannot be listed: %s".formatted(e.getMessage()));
                return List.of();
            }
        }

        private void add(String subject, Rule rule, String detail) {
            violations.add(new CorpusViolation(subject, rule, detail));
        }
    }

    /**
     * A document of a source, read and checked against its schema.
     *
     * @param value   the JSON value
     * @param decoded the document read with its codec; {@code null} if the value is not valid against its schema or the
     *                codec refuses it
     * @param <T>     the type the codec reads
     */
    private record Document<T>(JsonValue value, @Nullable T decoded) {
    }

    /** The schema resources of this package, read on first use. */
    private static final class Schemas {

        private static final JsonValue MANIFEST = resource("source-manifest.schema.json");
        private static final JsonValue OVERLAY = resource("source-overlay.schema.json");

        private Schemas() {
        }

        private static JsonValue resource(String name) {
            try (var in = SourceValidator.class.getResourceAsStream(name)) {
                if (in == null) {
                    throw new IllegalStateException("the schema resource %s is not on the class path".formatted(name));
                }
                return JsonValue.parse(in.readAllBytes());
            } catch (IOException e) {
                throw new UncheckedIOException("the schema resource %s cannot be read".formatted(name), e);
            }
        }
    }

    private static Set<String> fileHashes(JsonValue manifest) {
        var hashes = new HashSet<String>();
        if (manifest instanceof JsonObject(var members) && members.get("files") instanceof JsonList(var files)) {
            for (var file : files) {
                if (file instanceof JsonObject(var entry) && entry.get("sha256") instanceof JsonString(var hash)
                        && CorpusFields.SHA256.matcher(hash).matches()) {
                    hashes.add(hash);
                }
            }
        }
        return hashes;
    }

    private static String relative(Path root, Path file) {
        var relative = root.relativize(file);
        var names = new ArrayList<String>();
        relative.forEach(name -> names.add(name.toString()));
        return String.join("/", names);
    }

    private static String describe(IOException e) {
        return "cannot be read: " + e;
    }
}
