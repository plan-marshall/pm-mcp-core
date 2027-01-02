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

import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.core.kit.KitItem;

/**
 * One item of the machine's registry (PM-SKILL-6): a skill or a server the operator confirmed, at its pin, with
 * everything the intake found. The record refuses members that contradict each other, so every read of the registry
 * proves them again. Whether a label is a name of the vocabulary is decided where the vocabulary is known.
 *
 * @param id         the item's id; for a server its {@code server_id}
 * @param kind       what the item is
 * @param origin     who brought the item, never {@code shipped}: an item of the release is no entry of the registry
 * @param source     the pinned source
 * @param recordedAt when the pin was recorded
 * @param licence    the licence the item was found under, or {@code null} where the source names none
 * @param sendsConfirmed the digest of the tool list whose parameter names the operator confirmed as sent; set
 *                   exactly for a remote server
 * @param digests    the SHA-256 per file of a skill, or the one of a server's tool list
 * @param verdicts   what the intake found
 * @param labels     the labels per axis
 * @param provides   the job the item does, or {@code null}
 * @param refines    the job the item refines, or {@code null}
 * @param reference  whether the item is looked up ({@code use: reference}) instead of followed
 * @param status     whether the item can be used
 * @param server     the members of a server; {@code null} for a skill
 * @since 0.1
 */
@Builder(toBuilder = true)
public record KitItemRecord(String id, KitItemKind kind, KitOrigin origin, KitSource source, Instant recordedAt,
@Nullable KitLicence licence, @Nullable String sendsConfirmed, Map<String, String> digests, KitVerdicts verdicts,
ItemLabels labels, @Nullable String provides, @Nullable String refines, boolean reference, KitStatus status,
@Nullable KitServer server) {

    private static final String CREDENTIAL_KEY_PREFIX = "mcp-";
    private static final Pattern ITEM_ID = Pattern.compile(ProjectKit.ITEM_ID_PATTERN);

    /**
     * @throws NullPointerException if a member that is never absent is {@code null}
     * @throws KitRefusal           if a member breaks its grammar or contradicts another one
     */
    public KitItemRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(recordedAt, "recordedAt");
        digests = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(digests, "digests")));
        Objects.requireNonNull(verdicts, "verdicts");
        Objects.requireNonNull(labels, "labels");
        Objects.requireNonNull(status, "status");
        requireId(id, kind);
        require(!KitOrigin.SHIPPED.equals(origin), "an item of the release is no entry of the registry");
        require(source.kind().serves(kind), "the source's kind is none of the item's kind");
        require((kind == KitItemKind.SERVER) == (server != null), "exactly a server has the server's members");
        require((kind == KitItemKind.SERVER && source.kind() == KitSourceKind.REMOTE) == (sendsConfirmed != null),
                "exactly a remote server has 'sends_confirmed'");
        require(sendsConfirmed == null || sendsConfirmed.equals(digests.get(KitDigests.TOOL_LIST)),
                "'sends_confirmed' is not the digest of the recorded tool list");
        requireDigests(kind, digests);
        requireContentPin(source, digests);
        requireLabels(labels);
        require(provides == null || KitGrammar.PROVIDES.matcher(provides).matches(),
                "'provides' is not '<kind>:<subject>'");
        require(refines == null || KitGrammar.PROVIDES.matcher(refines).matches(),
                "'refines' is not '<kind>:<subject>'");
        require(!status.usable() || verdicts.passed(), "an item that did not pass its intake cannot be used");
        require(status.newSource() == null || status.newSource().kind() == source.kind(),
                "the new source is of another kind");
        require(status.newSource() == null || !status.newSource().pin().equals(source.pin()),
                "the new source has the recorded pin");
    }

    private static void require(boolean holds, String detail) {
        if (!holds) {
            throw KitRefusal.item(detail);
        }
    }

    private static void requireId(String id, KitItemKind kind) {
        require(ITEM_ID.matcher(id).matches(), "the id is outside its grammar");
        require(kind != KitItemKind.SERVER || KitGrammar.SERVER_ID.matcher(id).matches(),
                "the server's id is no server_id");
    }

    private static void requireDigests(KitItemKind kind, Map<String, String> digests) {
        require(digests.values().stream().allMatch(digest -> KitGrammar.DIGEST.matcher(digest).matches()),
                "a digest is no SHA-256");
        if (kind == KitItemKind.SERVER) {
            require(digests.keySet().equals(Set.of(KitDigests.TOOL_LIST)), "a server has the digest of its tool list");
        } else {
            require(digests.containsKey(KitDigests.SKILL_FILE), "a skill has a SKILL.md");
            require(digests.keySet().stream().allMatch(KitGrammar::isContainedPath),
                    "a file lies outside the skill");
        }
    }

    /** A directory and a remote server have no address of a fixed content, so their pin is the content's digest. */
    private static void requireContentPin(KitSource source, Map<String, String> digests) {
        var expected = switch (source.kind()) {
            case DIRECTORY -> KitDigests.treeDigest(digests);
            case REMOTE -> digests.get(KitDigests.TOOL_LIST);
            case GIT, ARCHIVE, RELEASE_ASSET, CHECKOUT, TEMPLATE -> source.pin();
        };
        require(source.pin().equals(expected), "the pin is not the digest of the item's content");
    }

    private static void requireLabels(ItemLabels labels) {
        var names = Stream.of(labels.technologies(), labels.concerns(), labels.activities())
                .flatMap(Collection::stream);
        require(Stream.concat(labels.ecosystemLabel().stream(), names)
                .allMatch(label -> KitGrammar.LABEL.matcher(label).matches()), "a label is outside its grammar");
        require(labels.ecosystem() != null || labels.technologies().isEmpty(),
                "a technology is named without its ecosystem");
    }

    /** @return the item as the match rule and the {@code provides} check read it */
    public KitItem item() {
        return new KitItem(id, labels, provides, refines);
    }

    /** @return the key of the server's credential, {@code mcp-<server_id>}; empty where none is used */
    public Optional<String> credentialKey() {
        return ownedCredentialKey().filter(_ -> server != null && server.authenticated());
    }

    /** @return the credential key of the server's id, whether the server uses it or not; empty for a skill */
    Optional<String> ownedCredentialKey() {
        return kind == KitItemKind.SERVER ? Optional.of(CREDENTIAL_KEY_PREFIX + id) : Optional.empty();
    }
}
