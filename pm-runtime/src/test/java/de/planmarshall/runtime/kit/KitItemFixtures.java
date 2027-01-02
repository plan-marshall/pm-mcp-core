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

import static java.nio.charset.StandardCharsets.UTF_8;

import de.cuioss.test.generator.Generators;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.core.kit.KitItem;
import de.planmarshall.core.kit.LicenceReadFrom;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * Generated kit records for the tests of the machine's kit stores. The member names, the origins, the file name
 * {@code SKILL.md} and the label names are contracts; ids, digests, commits, addresses and instants are generated.
 */
@UtilityClass
class KitItemFixtures {

    /** The labels of a skill that applies to Quarkus code: names of the compiled vocabulary. */
    static final ItemLabels QUARKUS_LABELS = new ItemLabels("java", Set.of("quarkus"), Set.of("api"),
            Set.of("implementation"));

    static String word() {
        return CoreGenerators.lowerCaseWords(4, 10).next();
    }

    /** @return a kit item id that starts with the prefix, so two ids of one test never collide */
    static String id(String prefix) {
        return prefix + word();
    }

    static String digest() {
        return RuntimeGenerators.sha256Digests().next();
    }

    static String commit() {
        return digest().substring(0, 40);
    }

    static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    static String repository() {
        return word() + ".example/" + word() + "/" + word();
    }

    static URI httpsUrl() {
        return URI.create("https://" + word() + ".example/" + word());
    }

    static Map<String, String> skillDigests() {
        var digests = new LinkedHashMap<String, String>();
        digests.put("SKILL.md", digest());
        digests.put("references/" + word() + ".md", digest());
        return digests;
    }

    /** @return a source of the kind whose pin fits the digests of its item */
    static KitSource source(KitSourceKind kind, Map<String, String> digests) {
        return switch (kind) {
            case GIT -> new KitSource(kind, repository(), "skills/" + word(), commit(), null);
            case ARCHIVE -> new KitSource(kind, httpsUrl() + ".zip", word(), digest(),
                    KitReleaseUrl.of(httpsUrl()));
            case RELEASE_ASSET -> new KitSource(kind, httpsUrl() + "/SKILL.md", null, digest(),
                    KitReleaseUrl.none());
            case DIRECTORY -> new KitSource(kind, "/srv/" + word(), null, KitDigests.treeDigest(digests), null);
            case CHECKOUT -> new KitSource(kind, "/srv/" + word(), "skills/" + word(), commit(), null);
            case REMOTE -> new KitSource(kind, httpsUrl().toString(), null, digests.get(KitDigests.TOOL_LIST), null);
            case TEMPLATE -> new KitSource(kind, word() + "@1.2.3", null, digest(), null);
        };
    }

    static KitItemRecord skill(String id) {
        return skill(id, KitSourceKind.GIT);
    }

    static KitItemRecord skill(String id, KitSourceKind kind) {
        var digests = skillDigests();
        return KitItemRecord.builder().id(id).kind(KitItemKind.SKILL).origin(KitOrigin.MACHINE)
                .source(source(kind, digests)).recordedAt(instant())
                .licence(new KitLicence("Apache-2.0", "Copyright " + word(), null, LicenceReadFrom.ARTEFACT))
                .digests(digests).verdicts(KitVerdicts.clean()).labels(QUARKUS_LABELS)
                .provides("standards:" + word()).refines(null).reference(false)
                .status(KitStatus.active()).server(null).build();
    }

    /** @return the source of an item from a repository at another commit */
    static KitSource newer(KitItemRecord item) {
        return new KitSource(KitSourceKind.GIT, item.source().location(), item.source().subpath(), commit(), null);
    }

    static KitItemRecord server(String id, KitSourceKind kind) {
        var digests = Map.of(KitDigests.TOOL_LIST, digest());
        return KitItemRecord.builder().id(id).kind(KitItemKind.SERVER).origin(KitOrigin.MACHINE)
                .source(source(kind, digests)).recordedAt(instant()).licence(null)
                .sendsConfirmed(kind == KitSourceKind.REMOTE ? digests.get(KitDigests.TOOL_LIST) : null)
                .digests(digests).verdicts(KitVerdicts.clean())
                .labels(new ItemLabels("general", Set.of(), Set.of("ui"), Set.of()))
                .provides("browser:" + word()).refines(null).reference(false)
                .status(KitStatus.active()).server(new KitServer(true, 5, null, List.of(tool("navigate")))).build();
    }

    static KitItemRecord item(String id, KitSourceKind kind) {
        return kind.serves(KitItemKind.SERVER) ? server(id, kind) : skill(id, kind);
    }

    static KitTool tool(String name) {
        var schema = (JsonValue.JsonObject) JsonValue.parse(
                "{\"type\": \"object\", \"properties\": {\"depth\": {\"type\": \"integer\", \"maximum\": 3}}}"
                        .getBytes(UTF_8));
        return KitTool.builder().name(name).description("Opens a page: " + word() + " \u2013 \"quoted\"")
                .inputSchema(schema).outputSchema(null).annotations(null).build();
    }

    static ShippedItem shipped(String id, String provides) {
        return new ShippedItem(new KitItem(id, QUARKUS_LABELS, provides, null), skillDigests(), false);
    }

    /** @return an operator's technology of the ecosystem {@code java}, detected by a generated dependency */
    static OperatorTechnology technology(String name) {
        return OperatorTechnology.builder().name(name).ecosystem("java").parent("java").concerns(Set.of("data"))
                .detectionRule(WhenPredicate.builder().dependencyContains(word()).build())
                .fileGlobs(List.of("*." + word())).build();
    }
}
