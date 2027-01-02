/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static de.planmarshall.core.store.StrictJson.array;
import static de.planmarshall.core.store.StrictJson.bool;
import static de.planmarshall.core.store.StrictJson.instant;
import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.map;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.core.kit.LicenceReadFrom;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.store.StrictJson;

/**
 * Reads one entry of the registry's document strictly: every declared member present, no other member, and every value
 * accepted by its type.
 *
 * @since 0.1
 */
@UtilityClass
class KitItemReader {

    private static final String[] ITEM_MEMBERS = {KitFields.KIND, KitFields.ORIGIN, KitFields.SOURCE,
            KitFields.RECORDED_AT, KitFields.LICENCE, KitFields.SENDS_CONFIRMED, KitFields.DIGESTS, KitFields.VERDICTS,
            KitFields.LABELS, KitFields.PROVIDES, KitFields.REFINES, KitFields.USE, KitFields.STATUS,
            KitFields.SERVER};

    /** What an entry of either form holds beside the item's own members while it is read. */
    private static final class Entry {

        private final Set<String> seen = new HashSet<>();
        private @Nullable KitOrigin origin;
        private @Nullable String replacedBy;
        private @Nullable ServerMembers server;
    }

    /** A server's members with the credential key as the document names it. */
    private record ServerMembers(KitServer server, @Nullable String credentialKey) {
    }

    /**
     * @param parser the parser, positioned on the entry
     * @param id     the item's id
     * @return the entry
     * @throws IOException if the document does not parse as JSON
     */
    static KitEntry entry(JsonParser parser, String id) throws IOException {
        try {
            return readEntry(parser, id);
        } catch (IllegalArgumentException e) {
            throw unreadable("item '%s': %s".formatted(id, e.getMessage()), e);
        }
    }

    private static KitEntry readEntry(JsonParser parser, String id) throws IOException {
        // Javadoc runs without Lombok, so the builder's type is named in no signature and no field.
        var item = KitItemRecord.builder().id(id);
        var entry = new Entry();
        KitJson.object(parser, id, field -> {
            entry.seen.add(field);
            switch (field) {
                case KitFields.KIND -> item.kind(wire(parser, field, KitItemKind::ofWire));
                case KitFields.ORIGIN -> {
                    entry.origin = new KitOrigin(string(parser, field));
                    item.origin(entry.origin);
                }
                case KitFields.REPLACED_BY -> entry.replacedBy = nullableString(parser, field).orElse(null);
                case KitFields.SOURCE -> item.source(source(parser, field));
                case KitFields.RECORDED_AT -> item.recordedAt(instant(parser, field));
                case KitFields.LICENCE -> item.licence(isNull(parser) ? null : licence(parser));
                case KitFields.SENDS_CONFIRMED -> item.sendsConfirmed(nullableString(parser, field).orElse(null));
                case KitFields.DIGESTS -> item.digests(map(parser, field, StrictJson::string));
                case KitFields.VERDICTS -> item.verdicts(verdicts(parser));
                case KitFields.LABELS -> item.labels(labels(parser));
                case KitFields.PROVIDES -> item.provides(nullableString(parser, field).orElse(null));
                case KitFields.REFINES -> item.refines(nullableString(parser, field).orElse(null));
                case KitFields.USE -> item.reference(reference(parser));
                case KitFields.STATUS -> item.status(status(parser));
                case KitFields.SERVER -> {
                    entry.server = isNull(parser) ? null : server(parser);
                    item.server(entry.server == null ? null : entry.server.server());
                }
                default -> throw undeclared(field);
            }
        }, KitFields.ORIGIN);
        if (KitOrigin.SHIPPED.equals(entry.origin)) {
            requireOnly(entry.seen, KitFields.ORIGIN, KitFields.REPLACED_BY);
            return new KitEntry.Shipped(new ShippedOverride(id, entry.replacedBy));
        }
        requireOnly(entry.seen, ITEM_MEMBERS);
        var built = item.build();
        var named = Optional.ofNullable(entry.server).map(ServerMembers::credentialKey);
        if (!built.credentialKey().equals(named)) {
            throw KitRefusal.item("the credential key is not 'mcp-<server_id>'");
        }
        return new KitEntry.Registered(built);
    }

    private static void requireOnly(Set<String> seen, String... members) {
        requireFields(seen, "item", members);
        var others = new HashSet<>(seen);
        others.removeAll(Set.of(members));
        if (!others.isEmpty()) {
            throw undeclared(others.iterator().next());
        }
    }

    private static KitSource source(JsonParser parser, String name) throws IOException {
        var source = KitSource.builder();
        KitJson.object(parser, name, field -> {
            switch (field) {
                case KitFields.KIND -> source.kind(wire(parser, field, KitSourceKind::ofWire));
                case KitFields.LOCATION -> source.location(string(parser, field));
                case KitFields.SUBPATH -> source.subpath(nullableString(parser, field).orElse(null));
                case KitFields.PIN -> source.pin(nullableString(parser, field).orElse(null));
                case KitFields.RELEASE_URL -> source.releaseUrl(releaseUrl(parser, field));
                default -> throw undeclared(field);
            }
        }, KitFields.KIND, KitFields.LOCATION, KitFields.SUBPATH);
        return source.build();
    }

    private static KitReleaseUrl releaseUrl(JsonParser parser, String field) throws IOException {
        var address = nullableString(parser, field);
        return address.isEmpty() ? KitReleaseUrl.none() : KitReleaseUrl.of(KitGrammar.httpsUrl(address.get())
                .orElseThrow(() -> KitRefusal.of(KitRefusal.Reason.SOURCE_INVALID, "'release_url' is no HTTPS URL")));
    }

    private static KitLicence licence(JsonParser parser) throws IOException {
        var values = new HashMap<String, String>();
        KitJson.object(parser, KitFields.LICENCE, field -> {
            switch (field) {
                case KitFields.NAME, KitFields.NOTICE, KitFields.RESERVED_NAME, KitFields.READ_FROM ->
                    values.put(field, nullableString(parser, field).orElse(null));
                default -> throw undeclared(field);
            }
        }, KitFields.NAME, KitFields.NOTICE, KitFields.RESERVED_NAME, KitFields.READ_FROM);
        var readFrom = LicenceReadFrom.of(String.valueOf(values.get(KitFields.READ_FROM)))
                .orElseThrow(() -> unreadable("'read_from' has no value '" + values.get(KitFields.READ_FROM) + "'"));
        return KitLicence.builder().name(values.get(KitFields.NAME)).notice(values.get(KitFields.NOTICE))
                .reservedName(values.get(KitFields.RESERVED_NAME)).readFrom(readFrom).build();
    }

    private static KitVerdicts verdicts(JsonParser parser) throws IOException {
        var content = new Object() {
            private KitVerdicts.LevelOne levelOne;
            private @Nullable String screener;
            private @Nullable String acceptedReason;
            private boolean untrusted;
        };
        KitJson.object(parser, KitFields.VERDICTS, field -> {
            switch (field) {
                case KitFields.LEVEL_1 -> content.levelOne = wire(parser, field, KitVerdicts.LevelOne::ofWire);
                case KitFields.SCREENER -> content.screener = nullableString(parser, field).orElse(null);
                case KitFields.ACCEPTED_REASON -> content.acceptedReason = nullableString(parser, field).orElse(null);
                case KitFields.UNTRUSTED -> content.untrusted = bool(parser, field);
                default -> throw undeclared(field);
            }
        }, KitFields.LEVEL_1, KitFields.SCREENER, KitFields.ACCEPTED_REASON, KitFields.UNTRUSTED);
        var verdicts = new KitVerdicts(content.levelOne, content.screener, content.acceptedReason);
        if (verdicts.untrusted() != content.untrusted) {
            throw KitRefusal.item("'untrusted' is set exactly for an accepted suspicious item");
        }
        return verdicts;
    }

    private static ItemLabels labels(JsonParser parser) throws IOException {
        var labels = ItemLabels.builder();
        KitJson.object(parser, KitFields.LABELS, field -> {
            switch (field) {
                case KitFields.ECOSYSTEM -> labels.ecosystem(nullableString(parser, field).orElse(null));
                case KitFields.TECHNOLOGIES -> labels.technologies(KitJson.labels(parser, field));
                case KitFields.CONCERNS -> labels.concerns(KitJson.labels(parser, field));
                case KitFields.ACTIVITIES -> labels.activities(KitJson.labels(parser, field));
                default -> throw undeclared(field);
            }
        }, KitFields.ECOSYSTEM, KitFields.TECHNOLOGIES, KitFields.CONCERNS, KitFields.ACTIVITIES);
        return labels.build();
    }

    private static KitStatus status(JsonParser parser) throws IOException {
        var content = new Object() {
            private KitStatus.State state;
            private @Nullable String reason;
            private @Nullable KitSource newSource;
        };
        KitJson.object(parser, KitFields.STATUS, field -> {
            switch (field) {
                case KitFields.STATE -> content.state = wire(parser, field, KitStatus.State::ofWire);
                case KitFields.REASON -> content.reason = nullableString(parser, field).orElse(null);
                case KitFields.NEW_SOURCE -> content.newSource = isNull(parser) ? null : source(parser, field);
                default -> throw undeclared(field);
            }
        }, KitFields.STATE, KitFields.REASON, KitFields.NEW_SOURCE);
        return new KitStatus(content.state, content.reason, content.newSource);
    }

    private static ServerMembers server(JsonParser parser) throws IOException {
        var server = KitServer.builder();
        var key = new HashMap<String, String>();
        KitJson.object(parser, KitFields.SERVER, field -> {
                    switch (field) {
                        case KitFields.CREDENTIAL_KEY -> nullableString(parser, field).ifPresent(name -> key.put(field, name));
                        case KitFields.CONNECT_TIMEOUT_SECONDS -> server.connectTimeoutSeconds(seconds(parser, field).orElse(null));
                        case KitFields.READ_TIMEOUT_SECONDS -> server.readTimeoutSeconds(seconds(parser, field).orElse(null));
                        case KitFields.TOOLS -> server.tools(array(parser, field, KitItemReader::tool));
                        default -> throw undeclared(field);
                    }
                }, KitFields.CREDENTIAL_KEY, KitFields.CONNECT_TIMEOUT_SECONDS, KitFields.READ_TIMEOUT_SECONDS,
                KitFields.TOOLS);
        var credentialKey = key.get(KitFields.CREDENTIAL_KEY);
        return new ServerMembers(server.authenticated(credentialKey != null).build(), credentialKey);
    }

    private static KitTool tool(JsonParser parser, String name) throws IOException {
        var tool = KitTool.builder();
        KitJson.object(parser, name, field -> {
                    switch (field) {
                        case KitFields.NAME -> tool.name(string(parser, field));
                        case KitFields.DESCRIPTION -> tool.description(nullableString(parser, field).orElse(null));
                        case KitFields.INPUT_SCHEMA -> tool.inputSchema(json(parser, field));
                        case KitFields.OUTPUT_SCHEMA -> tool.outputSchema(isNull(parser) ? null : json(parser, field));
                        case KitFields.ANNOTATIONS -> tool.annotations(isNull(parser) ? null : json(parser, field));
                        default -> throw undeclared(field);
                    }
                }, KitFields.NAME, KitFields.DESCRIPTION, KitFields.INPUT_SCHEMA, KitFields.OUTPUT_SCHEMA,
                KitFields.ANNOTATIONS);
        return tool.build();
    }

    private static JsonObject json(JsonParser parser, String field) throws IOException {
        requireObject(parser, field);
        return (JsonObject) JsonValue.read(parser);
    }

    private static boolean reference(JsonParser parser) throws IOException {
        var use = nullableString(parser, KitFields.USE);
        if (use.isPresent() && !KitFields.USE_REFERENCE.equals(use.get())) {
            throw unreadable("'use' is not 'reference': " + use.get());
        }
        return use.isPresent();
    }

    private static Optional<Integer> seconds(JsonParser parser, String field) throws IOException {
        if (isNull(parser)) {
            return Optional.empty();
        }
        var value = integer(parser, field);
        if (value < KitServer.MIN_TIMEOUT_SECONDS || value > Integer.MAX_VALUE) {
            throw unreadable("'%s' is out of range".formatted(field));
        }
        return Optional.of((int) value);
    }

    private static <V> V wire(JsonParser parser, String field, Function<String, Optional<V>> lookup)
            throws IOException {
        var name = string(parser, field);
        return lookup.apply(name).orElseThrow(() -> unreadable("'%s' has no value '%s'".formatted(field, name)));
    }

    private static boolean isNull(JsonParser parser) {
        return parser.currentToken() == JsonToken.VALUE_NULL;
    }
}
