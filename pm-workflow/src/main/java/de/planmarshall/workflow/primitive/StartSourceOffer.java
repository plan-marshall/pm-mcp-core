/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.store.SourceManifest.Kind;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The facts {@code start.sources} offers: which source kinds combine with those already stored, each disabled kind
 * with its reason, and the {@code back} link of {@code start.sources} and {@code start.ready} (State Catalogue §
 * Starting from the Clients, {@code start.sources} and {@code start.ready}; Phase Workflows § Land Lane).
 * <p>
 * A pull request or the local changes combines only with descriptions and documents, never with an issue, a lesson
 * or each other. The local changes are not offered while the project's landing in force is {@value #LANDING_FILES};
 * the reason names the project's setting {@code landing}. {@code back} is offered while the entry holds no source and
 * disabled once a source is stored (a follow-up's stored description included).
 *
 * @since 0.1
 */
@UtilityClass
public class StartSourceOffer {

    /** The landing value under which the local changes are not offered. */
    public static final String LANDING_FILES = "landing.files";

    /** The reason of a kind that does not combine with a stored exclusive source. */
    public static final String COMBINES_ONLY_WITH_DESCRIPTION_AND_DOCUMENTS =
            "combines_only_with_description_and_documents";

    /** The reason of a kind that is already stored where a second is not offered. */
    public static final String ALREADY_STORED = "already_stored";

    /** The reason of the disabled {@code back} link once a source is stored. */
    public static final String SOURCE_STORED = "source_stored";

    /** The reason naming the project's setting {@code landing}. */
    public static final String LANDING_SETTING = "landing=landing.files";

    private static final Set<Kind> COMBINABLE_WITH_EXCLUSIVE = Set.of(Kind.DESCRIPTION, Kind.DOCUMENTS);

    /**
     * One source kind and whether it is offered now.
     *
     * @param kind    the kind
     * @param offered whether the start offers it
     * @param reason  the disabled kind's reason; {@code null} when offered
     * @since 0.1
     */
    public record KindOffer(Kind kind, boolean offered, @Nullable String reason) {

        /** @throws NullPointerException if the kind is {@code null} */
        public KindOffer {
            Objects.requireNonNull(kind, "kind");
        }
    }

    /**
     * The {@code back} link of {@code start.sources}.
     *
     * @param offered            whether the link is rendered
     * @param enabled            whether the operator may take it
     * @param reason             the reason it is disabled; {@code null} when enabled
     * @param target             the state it returns to, {@code start.choose}
     * @param dropsRecipeBinding whether taking it drops a request-scoped recipe's binding
     * @since 0.1
     */
    @Builder
    public record BackOffer(boolean offered, boolean enabled, @Nullable String reason, String target,
    boolean dropsRecipeBinding) {

        /** @throws NullPointerException if the target is {@code null} */
        public BackOffer {
            Objects.requireNonNull(target, "target");
        }
    }

    /**
     * The {@code back} link of {@code start.ready}.
     *
     * @param target             {@code start.choose} for a recipe without the sources of a request,
     *                           {@code start.sources} otherwise
     * @param dropsRecipeBinding whether taking it drops the recipe binding from the entry
     * @since 0.1
     */
    public record ReadyBack(String target, boolean dropsRecipeBinding) {

        /** @throws NullPointerException if the target is {@code null} */
        public ReadyBack {
            Objects.requireNonNull(target, "target");
        }
    }

    /**
     * The offers of {@code start.sources}.
     *
     * @param kinds the per-kind offers for every offerable kind
     * @param back  the {@code back} link
     * @since 0.1
     */
    public record Offers(List<KindOffer> kinds, BackOffer back) {

        /** @throws NullPointerException if a component is {@code null} */
        public Offers {
            kinds = List.copyOf(Objects.requireNonNull(kinds, "kinds"));
            Objects.requireNonNull(back, "back");
        }

        /**
         * @param kind a source kind
         * @return the offer of that kind; empty for {@code epic_row}, which {@code start.sources} never offers
         */
        public Optional<KindOffer> offer(Kind kind) {
            return kinds.stream().filter(offer -> offer.kind() == kind).findFirst();
        }
    }

    /**
     * Computes the offers from the stored kinds and the project's landing in force.
     *
     * @param storedKinds the kinds currently stored in the entry's manifest
     * @param landing     the project's landing in force, for example {@code landing.pull-request}
     * @return the offers, with the {@code back} link
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Offers offers(Set<Kind> storedKinds, String landing) {
        Objects.requireNonNull(storedKinds, "storedKinds");
        Objects.requireNonNull(landing, "landing");
        var stored = Set.copyOf(storedKinds);
        var offers = new ArrayList<KindOffer>();
        for (var kind : Kind.values()) {
            if (kind != Kind.EPIC_ROW) {
                offers.add(offerFor(kind, stored, landing));
            }
        }
        return new Offers(offers, back(!storedKinds.isEmpty()));
    }

    private static KindOffer offerFor(Kind kind, Set<Kind> stored, String landing) {
        return switch (kind) {
            case DESCRIPTION, DOCUMENTS -> new KindOffer(kind, true, null);
            case ISSUE, LESSON -> offer(kind, issueOffered(stored), incompatibleReason(stored));
            case PR -> offer(kind, prOffered(stored), prReason(stored));
            case LOCAL_CHANGES -> localChangesOffer(stored, landing);
            case EPIC_ROW -> throw new IllegalStateException("epic_row is never offered by start.sources");
        };
    }

    private static boolean issueOffered(Set<Kind> stored) {
        return stored.stream().noneMatch(kind -> kind == Kind.PR || kind == Kind.LOCAL_CHANGES);
    }

    private static boolean prOffered(Set<Kind> stored) {
        return !stored.contains(Kind.PR) && stored.stream().noneMatch(
                kind -> kind == Kind.ISSUE || kind == Kind.LESSON || kind == Kind.LOCAL_CHANGES);
    }

    @Nullable
    private static String prReason(Set<Kind> stored) {
        if (stored.contains(Kind.PR)) {
            return ALREADY_STORED;
        }
        if (!prOffered(stored)) {
            return COMBINES_ONLY_WITH_DESCRIPTION_AND_DOCUMENTS;
        }
        return null;
    }

    @Nullable
    private static String incompatibleReason(Set<Kind> stored) {
        return issueOffered(stored) ? null : COMBINES_ONLY_WITH_DESCRIPTION_AND_DOCUMENTS;
    }

    private static KindOffer localChangesOffer(Set<Kind> stored, String landing) {
        if (LANDING_FILES.equals(landing)) {
            return new KindOffer(Kind.LOCAL_CHANGES, false, LANDING_SETTING);
        }
        if (stored.contains(Kind.LOCAL_CHANGES)) {
            return new KindOffer(Kind.LOCAL_CHANGES, false, ALREADY_STORED);
        }
        var combines = stored.stream().allMatch(kind -> COMBINABLE_WITH_EXCLUSIVE.contains(kind));
        return combines ? new KindOffer(Kind.LOCAL_CHANGES, true, null)
                : new KindOffer(Kind.LOCAL_CHANGES, false, COMBINES_ONLY_WITH_DESCRIPTION_AND_DOCUMENTS);
    }

    private static KindOffer offer(Kind kind, boolean offered, @Nullable String reason) {
        return new KindOffer(kind, offered, offered ? null : reason);
    }

    /**
     * The {@code back} link of {@code start.sources}.
     *
     * @param hasStoredSource whether the entry holds at least one source
     * @return the link: enabled while the entry holds no source, disabled with its reason once one is stored; taking it
     *         drops a request-scoped recipe's binding
     */
    public static BackOffer back(boolean hasStoredSource) {
        return BackOffer.builder().offered(true).enabled(!hasStoredSource)
                .reason(hasStoredSource ? SOURCE_STORED : null).target("start.choose").dropsRecipeBinding(true)
                .build();
    }

    /**
     * The {@code back} link of {@code start.ready}: {@code start.choose} for a recipe without the sources of a
     * request, dropping its binding, and {@code start.sources} otherwise.
     *
     * @param recipeBound   whether a recipe is bound to the entry
     * @param requestScoped whether the bound recipe takes the sources of a request
     * @return the transition of {@code back}
     */
    public static ReadyBack readyBack(boolean recipeBound, boolean requestScoped) {
        if (recipeBound && !requestScoped) {
            return new ReadyBack("start.choose", true);
        }
        return new ReadyBack("start.sources", false);
    }
}
