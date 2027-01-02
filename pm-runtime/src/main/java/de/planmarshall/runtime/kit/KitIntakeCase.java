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

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One intake while it waits for the operator (PM-SKILL-6): what was fetched, what the two levels found and what is
 * proposed. Its files lie unscreened in the intake area {@code kit/intake/<intake_id>/}; nothing of it is in the registry
 * or the machine skill directory before the confirmation.
 *
 * @param intakeId         the id of the intake and of its area
 * @param request          what the operator's act stated
 * @param source           the source at its pin
 * @param digests          the SHA-256 per file of a skill, or the one of a server's tool list
 * @param tools            the fetched tools of a server; none for a skill
 * @param parts            the cleaned text per file or tool
 * @param description      the item's declared purpose
 * @param authorLabels     the labels the item's own frontmatter declares, shown beside the labeller's proposal
 * @param screening        what level 2 found
 * @param acceptedReason   why the operator accepted a suspicious item as untrusted, or {@code null}
 * @param proposal         the labeller's proposal, or {@code null} where it failed or was invalid
 * @param proposalProblems why the labeller's proposal was dropped; none for a valid or a missing one
 * @param recorded         the item as it is recorded, for an update, a server added again and an item installed
 *                         again at its recorded pin; {@code null} for a new item
 * @param update           the diff against the recorded item where the pin is a new one; {@code null} otherwise
 * @param droppedTools     the tools of the recorded server that it no longer offers
 * @param droppedFrom      the projects and epics that have the server switched on, and so lose the dropped tools
 * @since 0.1
 */
@Builder(toBuilder = true)
public record KitIntakeCase(String intakeId, KitIntakeRequest request, KitSource source, Map<String, String> digests,
List<KitTool> tools, Map<String, String> parts, String description, List<String> authorLabels, KitScreening screening,
@Nullable String acceptedReason, @Nullable KitLabelProposal proposal, List<String> proposalProblems,
@Nullable KitItemRecord recorded, @Nullable KitUpdate update, List<String> droppedTools, List<KitItemUser> droppedFrom) {

    /**
     * @throws NullPointerException     if a member that is never absent is {@code null}
     * @throws IllegalArgumentException if the intake id is no single path segment
     */
    public KitIntakeCase {
        KitIntakeRecorder.requireIntakeId(intakeId);
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(source, "source");
        digests = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(digests, "digests")));
        tools = List.copyOf(Objects.requireNonNull(tools, "tools"));
        parts = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(parts, "parts")));
        Objects.requireNonNull(description, "description");
        authorLabels = List.copyOf(Objects.requireNonNull(authorLabels, "authorLabels"));
        Objects.requireNonNull(screening, "screening");
        proposalProblems = List.copyOf(Objects.requireNonNull(proposalProblems, "proposalProblems"));
        droppedTools = List.copyOf(Objects.requireNonNull(droppedTools, "droppedTools"));
        droppedFrom = List.copyOf(Objects.requireNonNull(droppedFrom, "droppedFrom"));
    }

    /** @return the labeller's proposal; empty where the operator labels the item alone */
    public Optional<KitLabelProposal> proposalValue() {
        return Optional.ofNullable(proposal);
    }

    /** @return the item as it is recorded; empty for a new item */
    public Optional<KitItemRecord> recordedValue() {
        return Optional.ofNullable(recorded);
    }

    /** @return the diff against the recorded item; empty for a new item and for one at its recorded pin */
    public Optional<KitUpdate> updateValue() {
        return Optional.ofNullable(update);
    }

    /** @return the intake's id, item and verdict; never the source's location or the item's untrusted text */
    @Override
    public String toString() {
        return "KitIntakeCase[intakeId=%s, itemId=%s, verdict=%s]".formatted(intakeId, request.itemId(),
                screening.verdict());
    }

    /** @return the licence the request states; empty where it states none */
    public Optional<KitLicence> licence() {
        return Optional.ofNullable(request.licence());
    }

    /**
     * @return what a call to the remote server sends, derived from its address and recorded input schemas; empty for a
     *         skill and a local server
     */
    public Optional<KitCallSends.CallSends> callSends() {
        if (request.kind() != KitItemKind.SERVER || source.kind() != KitSourceKind.REMOTE) {
            return Optional.empty();
        }
        return Optional.of(KitCallSends.of(request.location(), tools));
    }

    /** @return the verdicts the confirmed item is recorded with */
    KitVerdicts verdicts() {
        return acceptedReason == null ? KitVerdicts.clean() : KitVerdicts.acceptedAsUntrusted(acceptedReason);
    }
}
