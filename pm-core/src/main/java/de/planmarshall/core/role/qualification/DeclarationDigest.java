/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.RoleConfig;
import de.planmarshall.core.store.DecisionPart.DecisionKind;

/**
 * The digest that names a decision calibration record and binds it to its declaration (Store Schemas § Decision
 * Calibration Record, {@code declaration_digest}; Model Work § Quorum Calibration).
 * <p>
 * The digest is the SHA-256 of the RFC 8785 canonical JSON that {@link CanonicalJson#write} produces over one object of
 * the decision kind, the listed roles in their declared order with their qualification digests and forms, and the score
 * — the operator's decision of 2026-12-10, and the form the repository's other digests use. It is written as 64 bare
 * lower-case hexadecimal digits, exactly as {@code RoleDigests} writes a qualification digest and as the schema's {@code
 * ^[0-9a-f]{64}$} requires; {@link CanonicalJson#digest} is never used here, because it prefixes {@code sha256:}.
 * <p>
 * The function takes the qualification digests as values and resolves no role: a caller that holds the record's role
 * configurations holds everything the digest covers. A member outside the declaration — the corpus revision, the item
 * count, the shares, the graded instant and the items — never changes the digest, and identical declarations of the
 * project's adjudication unit and the binary's default unit therefore share one digest.
 *
 * @since 0.1
 */
@UtilityClass
public final class DeclarationDigest {

    private static final HexFormat HEX = HexFormat.of();
    private static final String ROLES = "roles";

    /**
     * @param entry the calibration record whose declaration the digest covers
     * @return the declaration digest, 64 lower-case hexadecimal digits
     */
    public static String of(DecisionCalibrationRecord entry) {
        Objects.requireNonNull(entry, "entry");
        return of(entry.decisionKind(), entry.roles(), entry.declaration().score());
    }

    /**
     * The digest of a declaration that no record of this store holds yet — the form a caller computes before it reads
     * or writes a record, and the one a record's validity is checked with.
     *
     * @param decisionKind the calibrated decision kind
     * @param roles        the listed roles in their declared order, with their qualification digests and forms
     * @param score        the quorum score
     * @return the declaration digest, 64 lower-case hexadecimal digits
     */
    public static String of(DecisionKind decisionKind, List<RoleConfig> roles, int score) {
        Objects.requireNonNull(decisionKind, "decisionKind");
        Objects.requireNonNull(roles, ROLES);
        var inputs = new ArrayList<JsonNode>();
        for (var config : roles) {
            Objects.requireNonNull(config, ROLES);
            var members = new LinkedHashMap<String, JsonNode>();
            members.put("role", JsonNode.string(config.role()));
            members.put("qualification_digest", JsonNode.string(config.qualificationDigest()));
            members.put("form", JsonNode.string(config.form().wireName()));
            inputs.add(JsonNode.object(members));
        }
        var input = new LinkedHashMap<String, JsonNode>();
        input.put("decision_kind", JsonNode.string(decisionKind.wireName()));
        input.put(ROLES, JsonNode.array(inputs));
        input.put("score", JsonNode.integer(score));
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HEX.formatHex(digest.digest(CanonicalJson.write(JsonNode.object(input))
                    .getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JDK provides no SHA-256", e);
        }
    }
}
