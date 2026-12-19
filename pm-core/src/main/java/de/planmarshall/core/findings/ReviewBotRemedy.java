/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.catalogue.Catalogue;
import de.planmarshall.core.catalogue.EffectiveRecord;
import de.planmarshall.core.profile.JsonNode;

/**
 * The remedy of a review bot's no-new-commits notice (Phase Workflows § Refusals &amp; Rate Windows, item 11; item
 * 10 of the review-bot refusal items): a bot whose shipped record declares a {@code full} trigger verb resolves the
 * remedy as that verb, posted once for the current head; a bot without a {@code full} verb has no remedy and resolves
 * {@code refused} with mode {@value #NO_UNREVIEWED_COMMIT}. No {@code no_new_commits_class} member is read, and
 * {@link #noNewCommitsRemedy} is the only production selector of the {@code full} verb - never an ordinary trigger.
 * <p>
 * This is the first production caller of {@link ReviewBotCatalogue#require}, the one shared reader of the effective
 * review-bot catalogue.
 *
 * @since 0.1
 */
@UtilityClass
public final class ReviewBotRemedy {

    /** The refusal mode of a bot whose record declares no {@code full} trigger verb. */
    public static final String NO_UNREVIEWED_COMMIT = "no_unreviewed_commit";

    private static final String TRIGGER_VERBS = "trigger_verbs";
    private static final String TRIGGER_SEMANTICS = "trigger_semantics";
    private static final String FULL = "full";
    private static final String AUTO_ON_PUSH = "auto_on_push";

    /**
     * The resolution of a no-new-commits notice for one bot.
     *
     * @since 0.1
     */
    public sealed interface Resolution permits Refused, FullReviewRemedy {
    }

    /**
     * The bot resolves {@code refused} with mode {@code no_unreviewed_commit}: its record declares no {@code full}
     * trigger verb, so there is no remedy.
     *
     * @param mode the refusal mode, {@value #NO_UNREVIEWED_COMMIT}
     * @since 0.1
     */
    public record Refused(String mode) implements Resolution {

        /**
         * @throws NullPointerException     if the mode is {@code null}
         * @throws IllegalArgumentException if the mode is blank
         */
        public Refused {
            Objects.requireNonNull(mode, "mode");
            if (mode.isBlank()) {
                throw new IllegalArgumentException("mode must not be blank");
            }
        }
    }

    /**
     * The bot's record declares a {@code full} trigger verb: the remedy is that verb, posted once for the current head.
     *
     * @param botKind the bot kind of the record
     * @param trigger the declared {@code full} trigger comment
     * @since 0.1
     */
    public record FullReviewRemedy(String botKind, String trigger) implements Resolution {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a component is blank
         */
        public FullReviewRemedy {
            Objects.requireNonNull(botKind, "botKind");
            Objects.requireNonNull(trigger, "trigger");
            if (botKind.isBlank() || trigger.isBlank()) {
                throw new IllegalArgumentException("botKind and trigger must not be blank");
            }
        }
    }

    /**
     * Resolves the remedy of a no-new-commits notice for one bot over the effective review-bot catalogue.
     *
     * @param catalogue the effective review-bot catalogue
     * @param botKind   the bot kind token; an unregistered or switched-off token fails loud
     * @return the full-review remedy when the record declares a {@code full} trigger verb, otherwise the refusal with
     *         mode {@code no_unreviewed_commit}
     * @throws NullPointerException     if an argument is {@code null}
     * @throws UnregisteredKindException if the token names no effective record
     */
    public static Resolution noNewCommitsRemedy(Catalogue catalogue, String botKind) {
        Objects.requireNonNull(catalogue, "catalogue");
        Objects.requireNonNull(botKind, "botKind");
        var effectiveRecord = ReviewBotCatalogue.require(catalogue, botKind);
        return fullVerb(effectiveRecord)
                .map(trigger -> (Resolution) new FullReviewRemedy(effectiveRecord.key(), trigger))
                .orElseGet(() -> new Refused(NO_UNREVIEWED_COMMIT));
    }

    private static Optional<String> fullVerb(EffectiveRecord effectiveRecord) {
        var semantics = effectiveRecord.members().get(TRIGGER_SEMANTICS);
        if (semantics != null && semantics.text().filter(AUTO_ON_PUSH::equals).isPresent()) {
            return Optional.empty();
        }
        var verbs = effectiveRecord.members().get(TRIGGER_VERBS);
        if (verbs == null || !verbs.isObject()) {
            return Optional.empty();
        }
        return verbs.member(FULL).flatMap(JsonNode::text).filter(trigger -> !trigger.isBlank());
    }
}
