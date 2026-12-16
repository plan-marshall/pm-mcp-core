/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.profile.JsonNode;

/**
 * Reads the sparse team file {@code .marshall/config/domains.json} into its {@link DomainOverrides} over the schema
 * {@code config-domains.schema.json} (Store Schemas § Team File {@code domains.json}; Core Domain Developer Guide, The
 * Domain Detection).
 * <p>
 * The file is untrusted project content, so it is read through the package's bounded tree reader and validated
 * against the closed schema by hand, member by member, before any value is used: the root carries {@code format_version}
 * and {@code domains} and nothing else, a domain entry carries {@code enabled}, {@code always_on}, {@code file_globs} and
 * {@code disabled_profiles} and nothing else, and every value has the kind the schema declares. A domain id is the
 * schema's property-name grammar, which is the one short-name definition of {@code RoleName}. The file is read under
 * the reader's byte bound, and an entry that is no regular file is refused: an absent file alone is
 * {@link DomainOverrides#none()} — the project says nothing and the derivation stands — while every other refusal is a
 * {@link DomainOverrides.Refusal} naming the file and the key: a document above the bound, a malformed document, another
 * format version, a member outside the schema, a detection glob that does not parse in the detection dialect, and an
 * override of a domain the catalogue does not hold are refused, never read as "no overrides".
 *
 * @since 0.1
 */
@UtilityClass
public final class DomainOverridesReader {

    /** The override file, relative to the project root. */
    public static final String RELATIVE_PATH = ".marshall/config/domains.json";

    /** The longest detection glob, the schema's {@code maxLength}. */
    static final int MAX_GLOB_LENGTH = 256;

    private static final String NOT_READABLE = "not readable: %s";
    private static final String FORMAT_VERSION = "format_version";
    private static final String DOMAINS = "domains";
    private static final String ENABLED = "enabled";
    private static final String ALWAYS_ON = "always_on";
    private static final String FILE_GLOBS = "file_globs";
    private static final String DISABLED_PROFILES = "disabled_profiles";

    private static final Set<String> ROOT_MEMBERS = Set.of(FORMAT_VERSION, DOMAINS);
    private static final Set<String> ENTRY_MEMBERS = Set.of(ENABLED, ALWAYS_ON, FILE_GLOBS, DISABLED_PROFILES);

    /** @return the members the root of the file carries */
    static Set<String> rootMembers() {
        return ROOT_MEMBERS;
    }

    /** @return the members a domain entry carries */
    static Set<String> entryMembers() {
        return ENTRY_MEMBERS;
    }

    /**
     * @param projectRoot the project root that holds the team file
     * @param catalogue   the domains the deployment offers
     * @return the overrides; {@link DomainOverrides#none()} where the project holds no file
     * @throws NullPointerException             if an argument is {@code null}
     * @throws DomainOverrides.Refusal if the file cannot be read, its entry is no regular file, it exceeds the
     *                                 reader's byte bound, or it is outside its schema
     */
    public static DomainOverrides read(Path projectRoot, DomainCatalog catalogue) {
        Objects.requireNonNull(projectRoot, "projectRoot");
        Objects.requireNonNull(catalogue, "catalogue");
        var document = projectRoot.resolve(RELATIVE_PATH);
        var entry = attributes(document);
        if (entry.isEmpty()) {
            return DomainOverrides.none();
        }
        if (!resolvesToRegularFile(document, entry.get())) {
            throw DomainOverrides.Refusal.unreadable(RELATIVE_PATH, "the entry is no regular file");
        }
        return read(parse(read(document)), catalogue);
    }

    private static Optional<BasicFileAttributes> attributes(Path document) {
        try {
            return Optional.of(Files.readAttributes(document, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS));
        } catch (NoSuchFileException _) {
            return Optional.empty();
        } catch (IOException e) {
            throw DomainOverrides.Refusal.unreadable(RELATIVE_PATH, NOT_READABLE.formatted(e.getMessage()));
        }
    }

    private static boolean resolvesToRegularFile(Path document, BasicFileAttributes entry) {
        if (entry.isRegularFile()) {
            return true;
        }
        if (!entry.isSymbolicLink()) {
            return false;
        }
        try {
            return Files.readAttributes(document, BasicFileAttributes.class).isRegularFile();
        } catch (IOException _) {
            return false;
        }
    }

    /** Opens one document stream; the seam lets a test hand in a strict stream to the path-level read. */
    @FunctionalInterface
    interface StreamOpener {

        /**
         * @param document the override document to open
         * @return the stream to read
         * @throws IOException if the document cannot be opened
         */
        InputStream open(Path document) throws IOException;
    }

    private static byte[] read(Path document) {
        return read(document, Files::newInputStream);
    }

    static byte[] read(Path document, StreamOpener opener) {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(opener, "opener");
        try (InputStream stream = opener.open(document)) {
            return readBounded(stream);
        } catch (IOException e) {
            throw DomainOverrides.Refusal.unreadable(RELATIVE_PATH, NOT_READABLE.formatted(e.getMessage()));
        }
    }

    /**
     * Reads at most one byte beyond the reader's bound from the stream, so an oversized document is refused without
     * reading it whole.
     *
     * @param stream the document stream
     * @return the content when it fits the bound
     * @throws DomainOverrides.Refusal if the stream cannot be read or exceeds the bound
     */
    static byte[] readBounded(InputStream stream) {
        try {
            var content = stream.readNBytes(DescriptorReader.MAX_BYTES + 1);
            if (content.length > DescriptorReader.MAX_BYTES) {
                throw DomainOverrides.Refusal.unreadable(RELATIVE_PATH,
                        "the document is larger than the %d bytes of the override file"
                                .formatted(DescriptorReader.MAX_BYTES));
            }
            return content;
        } catch (IOException e) {
            throw DomainOverrides.Refusal.unreadable(RELATIVE_PATH, NOT_READABLE.formatted(e.getMessage()));
        }
    }

    private static JsonNode parse(byte[] content) {
        try {
            return DescriptorReader.parse(content, RELATIVE_PATH);
        } catch (DomainDescriptorRefusal refusal) {
            throw refusal.outcome() == DomainDescriptorRefusal.Outcome.DESCRIPTOR_UNREADABLE
                    ? DomainOverrides.Refusal.unreadable(RELATIVE_PATH, refusal.detail())
                    : DomainOverrides.Refusal.invalid(RELATIVE_PATH, refusal.pointer(), refusal.detail());
        }
    }

    private static DomainOverrides read(JsonNode root, DomainCatalog catalogue) {
        if (!root.isObject()) {
            throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, "", "the document is no object");
        }
        for (var member : root.members().keySet()) {
            if (!ROOT_MEMBERS.contains(member)) {
                throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, pointer("", member),
                        "member '%s' is not of the schema".formatted(member));
            }
        }
        var version = root.member(FORMAT_VERSION)
                .orElseThrow(() -> DomainOverrides.Refusal.invalid(RELATIVE_PATH, "",
                        "the document declares no format_version"));
        if (!version.isInteger() || version.integerValue().orElseThrow() != DomainOverrides.FORMAT_VERSION) {
            throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, pointer("", FORMAT_VERSION),
                    "the format version is not %d".formatted(DomainOverrides.FORMAT_VERSION));
        }
        var domains = new TreeMap<String, DomainOverrides.Override>();
        var declared = root.member(DOMAINS);
        if (declared.isPresent()) {
            readDomains(declared.get(), catalogue, domains);
        }
        return new DomainOverrides(DomainOverrides.FORMAT_VERSION, domains);
    }

    private static void readDomains(JsonNode node, DomainCatalog catalogue,
            Map<String, DomainOverrides.Override> into) {
        if (!node.isObject()) {
            throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, pointer("", DOMAINS),
                    "the domains member is no object");
        }
        for (var entry : node.members().entrySet()) {
            var domainId = entry.getKey();
            var pointer = pointer(pointer("", DOMAINS), domainId);
            if (!RoleName.matches(domainId)) {
                throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, pointer,
                        "the domain id '%s' is outside its grammar".formatted(domainId));
            }
            if (catalogue.domain(domainId).isEmpty()) {
                throw DomainOverrides.Refusal.unknownDomain(RELATIVE_PATH, pointer,
                        "the catalogue holds no domain '%s'".formatted(domainId));
            }
            into.put(domainId, readEntry(entry.getValue(), pointer));
        }
    }

    private static DomainOverrides.Override readEntry(JsonNode node, String pointer) {
        if (!node.isObject()) {
            throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, pointer, "the override is no object");
        }
        for (var member : node.members().keySet()) {
            if (!ENTRY_MEMBERS.contains(member)) {
                throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, pointer(pointer, member),
                        "member '%s' is not of the schema".formatted(member));
            }
        }
        return DomainOverrides.Override.builder()
                .enabled(flag(node, pointer, ENABLED).orElse(null))
                .alwaysOn(flag(node, pointer, ALWAYS_ON).orElse(null))
                .fileGlobs(globs(node, pointer).orElse(null))
                .disabledProfiles(profiles(node, pointer).orElse(Set.of()))
                .build();
    }

    private static Optional<Boolean> flag(JsonNode node, String pointer, String member) {
        var declared = node.member(member);
        if (declared.isEmpty()) {
            return Optional.empty();
        }
        if (!declared.get().isBoolean()) {
            throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, pointer(pointer, member),
                    "the member is no boolean");
        }
        return declared.get().booleanValue();
    }

    private static Optional<List<String>> globs(JsonNode node, String pointer) {
        var declared = node.member(FILE_GLOBS);
        if (declared.isEmpty()) {
            return Optional.empty();
        }
        var memberPointer = pointer(pointer, FILE_GLOBS);
        var elements = elements(declared.get(), memberPointer, "the detection globs", true);
        var globs = new LinkedHashSet<String>();
        for (var index = 0; index < elements.size(); index++) {
            var element = elements.get(index);
            var elementPointer = pointer(memberPointer, Integer.toString(index));
            if (!element.isString()) {
                throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, elementPointer,
                        "a detection glob is no string");
            }
            var glob = element.text().orElseThrow();
            try {
                GlobPattern.requireDetectionGlob(glob);
            } catch (IllegalArgumentException e) {
                throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, elementPointer, e.getMessage());
            }
            if (glob.length() > MAX_GLOB_LENGTH) {
                throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, elementPointer,
                        "the glob is longer than %d characters".formatted(MAX_GLOB_LENGTH));
            }
            if (!globs.add(glob)) {
                throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, elementPointer, "the glob occurs twice");
            }
        }
        return Optional.of(List.copyOf(globs));
    }

    private static Optional<Set<ActivatableProfile>> profiles(JsonNode node, String pointer) {
        var declared = node.member(DISABLED_PROFILES);
        if (declared.isEmpty()) {
            return Optional.empty();
        }
        var memberPointer = pointer(pointer, DISABLED_PROFILES);
        var elements = elements(declared.get(), memberPointer, "the disabled profiles", false);
        var profiles = EnumSet.noneOf(ActivatableProfile.class);
        for (var index = 0; index < elements.size(); index++) {
            var element = elements.get(index);
            var elementPointer = pointer(memberPointer, Integer.toString(index));
            if (!element.isString()) {
                throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, elementPointer,
                        "a disabled profile is no string");
            }
            var wire = element.text().orElseThrow();
            var profile = activatableProfile(wire);
            if (profile.isEmpty()) {
                throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, elementPointer,
                        "'%s' is no activatable profile".formatted(wire));
            }
            if (!profiles.add(profile.get())) {
                throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, elementPointer,
                        "the profile '%s' occurs twice".formatted(profile.get().wire()));
            }
        }
        return Optional.of(Collections.unmodifiableSet(profiles));
    }

    private static List<JsonNode> elements(JsonNode node, String pointer, String name, boolean atLeastOne) {
        if (!node.isArray()) {
            throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, pointer, "%s are no array".formatted(name));
        }
        if (atLeastOne && node.elements().isEmpty()) {
            throw DomainOverrides.Refusal.invalid(RELATIVE_PATH, pointer, "%s are empty".formatted(name));
        }
        return node.elements();
    }

    private static Optional<ActivatableProfile> activatableProfile(String wire) {
        return Arrays.stream(ActivatableProfile.values()).filter(profile -> profile.wire().equals(wire)).findFirst();
    }

    /**
     * @param parent the pointer of an object
     * @param member the member name
     * @return the pointer of the member, RFC 6901 escaped
     */
    static String pointer(String parent, String member) {
        return parent + "/" + member.replace("~", "~0").replace("/", "~1");
    }
}
