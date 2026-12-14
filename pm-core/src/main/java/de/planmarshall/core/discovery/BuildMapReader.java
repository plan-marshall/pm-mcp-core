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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.BuildMapRoute;
import de.planmarshall.core.id.RoleName;

/**
 * The fail-closed reader of a project's build map (Domain Extensions § Fail-Closed Read Invariant; {@code
 * config-build-map.schema.json}).
 * <p>
 * An absent file is {@link BuildMapRefusal.Code#UNSEEDED}; malformed JSON, another {@code format_version}, an unknown
 * member, an inadmissible domain key or an entry with an unknown {@code role} or {@code build_class} is {@link
 * BuildMapRefusal.Code#INVALID}. Each is an explicit refusal of verification derivation and never an empty verification
 * set — the deliberate hardening against {@code plan-marshall}, whose readers degrade an absent map to an empty map.
 * <p>
 * The file is read through the package's confined, size-bounded read ({@link ConfinedFiles#readBounded}), so a symbolic
 * link that escapes the project root and an oversized document are refusals of this read and never a partial map.
 *
 * @since 0.1
 */
@UtilityClass
public final class BuildMapReader {

    /** The team file of the build map, relative to the project root. */
    public static final String RELATIVE_PATH = ".marshall/config/build-map.json";

    /** The one format version the map carries (R13: format versions stay 1). */
    public static final int FORMAT_VERSION = 1;

    /** The largest build-map document the reader admits, in bytes. */
    static final long MAX_BYTES = 1024L * 1024;

    private static final String FORMAT_VERSION_MEMBER = "format_version";
    private static final String ROUTES_MEMBER = "routes";
    private static final String GLOB_MEMBER = "glob";
    private static final String ROLE_MEMBER = "role";
    private static final String BUILD_CLASS_MEMBER = "build_class";
    private static final int MAX_GLOB_LENGTH = 256;

    /** The prefix of a diagnostic about a domain key. */
    private static final String DOMAIN_QUOTE = "the domain '";

    /** The prefix of a diagnostic about one entry of a domain. */
    private static final String ENTRY_QUOTE = "an entry of the domain '";

    /** The connector between an entry's domain and the member it lacks. */
    private static final String CARRIES_NO = "' carries no '";

    /** The suffix of a diagnostic about a member that must be a string. */
    private static final String STRING_SUFFIX = "' string";

    private static final Set<String> DOCUMENT_MEMBERS = Set.of(FORMAT_VERSION_MEMBER, ROUTES_MEMBER);
    private static final Set<String> ENTRY_MEMBERS = Set.of(GLOB_MEMBER, ROLE_MEMBER, BUILD_CLASS_MEMBER);

    /**
     * The outcome of reading the build map: the map, or the refusal that names why it is no verification input.
     *
     * @since 0.1
     */
    public sealed interface Reading permits Reading.Read, Reading.Refused {

        /**
         * The map a well-formed file states.
         *
         * @param map the map
         * @since 0.1
         */
        record Read(BuildMap map) implements Reading {

            /**
             * @throws NullPointerException if the map is {@code null}
             */
            public Read {
                Objects.requireNonNull(map, "map");
            }
        }

        /**
         * The refusal of a file that is absent or breaks the closed schema.
         *
         * @param refusal the refusal
         * @since 0.1
         */
        record Refused(BuildMapRefusal refusal) implements Reading {

            /**
             * @throws NullPointerException if the refusal is {@code null}
             */
            public Refused {
                Objects.requireNonNull(refusal, "refusal");
            }
        }
    }

    /**
     * Reads the build map of a project.
     *
     * @param projectRoot the confined project root
     * @param file        the build-map file, typically {@code projectRoot.resolve(RELATIVE_PATH)}
     * @return the map, or the refusal of an absent or invalid file
     */
    public static Reading read(Path projectRoot, Path file) {
        Objects.requireNonNull(projectRoot, "projectRoot");
        Objects.requireNonNull(file, "file");
        if (!Files.exists(file)) {
            return new Reading.Refused(new BuildMapRefusal(BuildMapRefusal.Code.UNSEEDED, file.toString(),
                    file + ": the project carries no build map; the setup state machine seeds it"));
        }
        var content = ConfinedFiles.readBounded(projectRoot, file, MAX_BYTES);
        if (content.isEmpty()) {
            return invalid(file, "the file cannot be read inside the project root or exceeds "
                    + MAX_BYTES + " bytes");
        }
        Object document;
        try {
            document = JsonTreeReader.read(content.get(), file.toString());
        } catch (DescriptorParseException e) {
            return invalid(file, e.getMessage());
        }
        return validate(file, document);
    }

    private static Reading validate(Path file, @Nullable Object document) {
        if (!(document instanceof Map<?, ?> root)) {
            return invalid(file, "the document is no JSON object");
        }
        for (var member : root.keySet()) {
            if (!DOCUMENT_MEMBERS.contains(member)) {
                return invalid(file, "the document carries the unknown member '" + member + "'");
            }
        }
        if (!(root.get(FORMAT_VERSION_MEMBER) instanceof Long version) || version != FORMAT_VERSION) {
            return invalid(file, "the '" + FORMAT_VERSION_MEMBER + "' is not the integer " + FORMAT_VERSION);
        }
        if (!(root.get(ROUTES_MEMBER) instanceof Map<?, ?> routes)) {
            return invalid(file, "the document carries no '" + ROUTES_MEMBER + "' object");
        }
        var byDomain = new LinkedHashMap<String, List<BuildMapEntry>>();
        for (var domain : routes.entrySet()) {
            var refusal = readDomain(domain.getKey(), domain.getValue(), byDomain);
            if (refusal.isPresent()) {
                return invalid(file, refusal.get());
            }
        }
        return new Reading.Read(new BuildMap(byDomain));
    }

    /**
     * @param rawKey   the domain key as the document spells it
     * @param value    the domain's routes
     * @param byDomain the domains read so far, completed with this one when it is well-formed
     * @return the diagnostic of a malformed domain; empty when the domain is read
     */
    private static Optional<String> readDomain(@Nullable Object rawKey, @Nullable Object value,
            Map<String, List<BuildMapEntry>> byDomain) {
        if (!(rawKey instanceof String domain) || !RoleName.matches(domain)) {
            return Optional.of("the domain key '" + rawKey + "' breaks the schema's pattern");
        }
        if (!(value instanceof List<?> entries)) {
            return Optional.of(domainMessage(domain, " carries no array of routes"));
        }
        var read = new ArrayList<BuildMapEntry>();
        for (var raw : entries) {
            var refusal = readEntry(domain, raw, read);
            if (refusal.isPresent()) {
                return refusal;
            }
        }
        byDomain.put(domain, List.copyOf(read));
        return Optional.empty();
    }

    /**
     * @param domain  the domain key of the entry, as a diagnostic names it
     * @param raw     one entry of the domain's array
     * @param entries the entries read so far, completed with this one when it is well-formed
     * @return the diagnostic of a malformed entry; empty when the entry is read
     */
    private static Optional<String> readEntry(String domain, @Nullable Object raw, List<BuildMapEntry> entries) {
        if (!(raw instanceof Map<?, ?> entry)) {
            return Optional.of(entryMessage(domain, " is no JSON object"));
        }
        for (var member : entry.keySet()) {
            if (!ENTRY_MEMBERS.contains(member)) {
                return Optional.of(entryMessage(domain, " carries the unknown member '" + member + "'"));
            }
        }
        if (!(entry.get(GLOB_MEMBER) instanceof String glob)) {
            return Optional.of(missingEntryMember(domain, GLOB_MEMBER));
        }
        if (glob.codePointCount(0, glob.length()) > MAX_GLOB_LENGTH) {
            return Optional.of("the glob of the domain '" + domain + "' is longer than " + MAX_GLOB_LENGTH
                    + " characters");
        }
        if (!(entry.get(ROLE_MEMBER) instanceof String roleWire)) {
            return Optional.of(missingEntryMember(domain, ROLE_MEMBER));
        }
        var role = BuildMapRole.fromWire(roleWire).orElse(null);
        if (role == null) {
            return Optional.of(domainMessage(domain, " carries the unknown role '" + roleWire + "'"));
        }
        if (!(entry.get(BUILD_CLASS_MEMBER) instanceof String classWire)) {
            return Optional.of(missingEntryMember(domain, BUILD_CLASS_MEMBER));
        }
        var buildClass = BuildClass.fromWire(classWire).orElse(null);
        if (buildClass == null) {
            return Optional.of(domainMessage(domain, " carries the unknown build class '" + classWire + "'"));
        }
        try {
            entries.add(new BuildMapEntry(new BuildMapRoute(glob, role), buildClass));
        } catch (IllegalArgumentException e) {
            return Optional.of(e.getMessage());
        }
        return Optional.empty();
    }

    private static String domainMessage(String domain, String tail) {
        return DOMAIN_QUOTE + domain + "'" + tail;
    }

    private static String entryMessage(String domain, String tail) {
        return ENTRY_QUOTE + domain + "'" + tail;
    }

    private static String missingEntryMember(String domain, String member) {
        return entryMessage(domain, CARRIES_NO + member + STRING_SUFFIX);
    }

    private static Reading invalid(Path file, String diagnostic) {
        return new Reading.Refused(new BuildMapRefusal(BuildMapRefusal.Code.INVALID, file.toString(),
                file + ": " + diagnostic));
    }
}
