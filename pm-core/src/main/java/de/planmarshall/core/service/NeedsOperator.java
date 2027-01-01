/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The composer of the {@code needs_operator} summary (Runtime &amp; Interaction Model § What Needs the Operator, at a
 * Glance): given the {@link NeedsOperatorSource sources} of a scope, it merges their contributions into one summary in
 * the closed order of {@link NeedsOperatorSource.Kind}. The summary is derived on read and never stored.
 * <p>
 * A source that cannot read its store throws; the composer keeps the contributions of the other sources and lists the
 * kinds it could not determine in {@link Summary#unavailableKinds()} — a count the store cannot give is
 * {@code unavailable}, never {@code 0}.
 * <p>
 * A change of the summary is announced once per change as {@link #CHANGED_EVENT} through
 * {@link #announceChange(ScopeType, String, Summary, Summary, Consumer)}. The instant since when a kind waits is no change:
 * the event follows the kinds, the counts and the addresses.
 *
 * @since 0.1
 */
@UtilityClass
public final class NeedsOperator {

    /** The event name of a {@code needs_operator} summary that changed. */
    public static final String CHANGED_EVENT = "needs_operator.changed";

    private static final String SCOPE = "scope";
    private static final String SOURCES = "sources";

    /**
     * The scope of a summary: a plan or an epic in its own right, or the aggregate of a project or the machine.
     *
     * @since 0.1
     */
    public enum ScopeType {
        /** One plan. */
        PLAN("plan"),
        /** One epic with its plans. */
        EPIC("epic"),
        /** One project with its plans, epics and workspace. */
        PROJECT("project"),
        /** The machine. */
        MACHINE("machine");

        private final String wireName;

        ScopeType(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the scope in the event */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The merged summary of one scope: the kinds that need the operator, in the closed order of
     * {@link NeedsOperatorSource.Kind}, each with its count and the address of the first item. A kind with no item is
     * absent. An unreadable source names the kinds it leaves undetermined in {@code unavailableKinds}; a failed read
     * never appears as a {@code 0}.
     *
     * @param entries          the entries with at least one item, in the closed order
     * @param unavailableKinds the kinds a failed source left undetermined
     * @since 0.1
     */
    public record Summary(List<NeedsOperatorSource.Entry> entries, List<NeedsOperatorSource.Kind> unavailableKinds) {

        /** Copies the entries and the unavailable kinds. */
        public Summary {
            entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
            for (var entry : entries) {
                Objects.requireNonNull(entry, "entries[]");
            }
            unavailableKinds = List.copyOf(Objects.requireNonNull(unavailableKinds, "unavailableKinds"));
        }

        /** @return whether every source answered */
        public boolean available() {
            return unavailableKinds.isEmpty();
        }

        /** @return whether nothing needs the operator */
        public boolean empty() {
            return entries.isEmpty();
        }

        /** @return the number of items across every kind */
        public long total() {
            long total = 0;
            for (var entry : entries) {
                total += entry.count();
            }
            return total;
        }

        /** @return whether both summaries name the same kinds, counts and addresses, whatever their instants */
        private boolean asksTheSameAs(Summary other) {
            return unavailableKinds.equals(other.unavailableKinds) && asked().equals(other.asked());
        }

        private List<NeedsOperatorSource.Entry> asked() {
            return entries.stream()
                    .map(entry -> new NeedsOperatorSource.Entry(entry.kind(), entry.count(), entry.address(), null))
                    .toList();
        }
    }

    /**
     * A changed summary of one scope, as the {@link #CHANGED_EVENT} announces it.
     *
     * @param scope   the type of the scope
     * @param scopeId the id of the scope
     * @param summary the new summary
     * @since 0.1
     */
    public record Changed(ScopeType scope, String scopeId, Summary summary) {

        /** @throws NullPointerException if a component is {@code null} */
        public Changed {
            Objects.requireNonNull(scope, SCOPE);
            Objects.requireNonNull(scopeId, "scopeId");
            Objects.requireNonNull(summary, "summary");
        }
    }

    /**
     * @param sources the sources of the scope
     * @return the merged summary in the closed order of the kinds
     * @throws NullPointerException if the collection or a source is {@code null}
     */
    public static Summary summarize(Collection<? extends NeedsOperatorSource> sources) {
        return summarize(sources, null);
    }

    private static Summary summarize(Collection<? extends NeedsOperatorSource> sources, @Nullable ScopeType scope) {
        Objects.requireNonNull(sources, SOURCES);
        var contributed = new EnumMap<NeedsOperatorSource.Kind, List<NeedsOperatorSource.Entry>>(
                NeedsOperatorSource.Kind.class);
        var unavailable = EnumSet.noneOf(NeedsOperatorSource.Kind.class);
        for (var source : sources) {
            Objects.requireNonNull(source, "sources[]");
            var contributions = contributionsOf(source);
            if (contributions == null) {
                addUnavailable(unavailable, source.ownedKinds(), scope);
            } else {
                collect(contributed, contributions, scope);
            }
        }
        var entries = new ArrayList<NeedsOperatorSource.Entry>();
        for (var kind : NeedsOperatorSource.Kind.values()) {
            var ofKind = contributed.get(kind);
            if (ofKind != null) {
                entries.add(merged(kind, ofKind));
            }
        }
        return new Summary(entries, List.copyOf(unavailable));
    }

    private static void addUnavailable(EnumSet<NeedsOperatorSource.Kind> unavailable,
            List<NeedsOperatorSource.Kind> ownedKinds, @Nullable ScopeType scope) {
        Objects.requireNonNull(ownedKinds, "ownedKinds");
        for (var kind : ownedKinds) {
            Objects.requireNonNull(kind, "ownedKinds[]");
            if (scope == null || fitsScope(scope, kind)) {
                unavailable.add(kind);
            }
        }
    }

    private static void collect(EnumMap<NeedsOperatorSource.Kind, List<NeedsOperatorSource.Entry>> contributed,
            List<NeedsOperatorSource.Entry> contributions, @Nullable ScopeType scope) {
        for (var entry : contributions) {
            Objects.requireNonNull(entry, "contribution");
            if (scope != null && !fitsScope(scope, entry.kind())) {
                continue;
            }
            contributed.computeIfAbsent(entry.kind(), _ -> new ArrayList<>()).add(entry);
        }
    }

    /** One entry for a kind: entries of one address count once, and one that cannot tell its age hides the oldest. */
    private static NeedsOperatorSource.Entry merged(NeedsOperatorSource.Kind kind,
            List<NeedsOperatorSource.Entry> entries) {
        var countsByAddress = new HashMap<String, Long>();
        entries.forEach(entry -> countsByAddress.merge(entry.address(), entry.count(), Math::max));
        return NeedsOperatorSource.Entry.builder()
                .kind(kind)
                .count(countsByAddress.values().stream().mapToLong(Long::longValue).sum())
                .address(entries.getFirst().address())
                .since(NeedsOperatorSource.oldest(entries.stream().map(NeedsOperatorSource.Entry::since).toList())
                        .orElse(null))
                .build();
    }

    private static boolean fitsScope(ScopeType scope, NeedsOperatorSource.Kind kind) {
        return switch (kind) {
            case CREDENTIAL, BUNDLE_DRIFT, CLEANUP_DUE -> scope == ScopeType.MACHINE;
            case KIT_REFUSED -> scope == ScopeType.MACHINE || scope == ScopeType.PROJECT;
            case DECISION, WAIVER_REQUEST, LANDING_FAILED, FINDINGS -> scope != ScopeType.MACHINE;
            default -> true;
        };
    }

    private static @Nullable List<NeedsOperatorSource.Entry> contributionsOf(NeedsOperatorSource source) {
        try {
            return source.contributions();
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException _) {
            return null;
        }
    }

    /**
     * @param scope   the type of the scope
     * @param sources the sources of the scope
     * @return the merged summary in the closed order of the kinds
     * @throws NullPointerException if a component is {@code null}
     */
    public static Summary summarize(ScopeType scope, Collection<? extends NeedsOperatorSource> sources) {
        Objects.requireNonNull(scope, SCOPE);
        return summarize(sources, scope);
    }

    /**
     * Announces the current summary when it differs from the previous one in a kind, a count or an address, as exactly one
     * event. A summary that differs in an instant alone is no change.
     *
     * @param scope    the type of the scope
     * @param scopeId  the id of the scope
     * @param previous the summary read before; {@code null} when none was read
     * @param current  the summary read now
     * @param sink     receives the one event when the summary changed
     * @return whether an event was announced
     * @throws NullPointerException if a required value is {@code null}
     */
    public static boolean announceChange(ScopeType scope, String scopeId, @Nullable Summary previous, Summary current,
            Consumer<Changed> sink) {
        Objects.requireNonNull(scope, SCOPE);
        Objects.requireNonNull(scopeId, "scopeId");
        Objects.requireNonNull(current, "current");
        Objects.requireNonNull(sink, "sink");
        if (previous != null && current.asksTheSameAs(previous)) {
            return false;
        }
        sink.accept(new Changed(scope, scopeId, current));
        return true;
    }
}
