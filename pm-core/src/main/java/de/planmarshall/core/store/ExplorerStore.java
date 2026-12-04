/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;

/**
 * The reader and writer of {@code <PM_MCP_BASE>/explorer.json}, the operator's projects (Store Schemas § The Operator's
 * Projects; Runtime &amp; Interaction Model § The Projects of the Machine): the favourite projects in the operator's
 * order, and per project when the operator last acted in it and how often per UTC day within the activity window.
 * <p>
 * The store serves operator data only: no model reads it, and it never reaches a representation. A write is one short
 * transaction on {@code locks/explorer.lock}: it reads the document again under the lock, refuses a caller whose
 * revision is not the one the document holds ({@link SettingsConflict}: {@code conflict}, 409, with the current value),
 * drops every entry of a project that is no longer enrolled and every day older than the window — the project's last act
 * stays — applies the change and increments the revision. A favourite is set, moved or removed by writing the whole
 * ordered list, so the operator's order survives.
 *
 * @since 0.1
 */
public final class ExplorerStore {

    /** The format version of the document that is read and written. */
    public static final int FORMAT_VERSION = 1;

    /** The compiled window of the activity: acts older than this many UTC days are dropped by the next write. */
    public static final int ACTIVITY_WINDOW_DAYS = 30;

    /** The revision a document that does not exist reads as. */
    private static final long NO_DOCUMENT = 0L;

    /** The grammar of a counted UTC day, a four-digit year included. */
    private static final Pattern DAY = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private static final String FILE = "explorer.json";
    private static final String PROJECT_ID = "projectId";

    private final AtomicStoreFile storeFile;
    private final LockManager lockManager;
    private final Clock clock;

    /**
     * The activity of one project: when the operator last acted in it and how often on each UTC day of the window.
     *
     * @param lastAt the last act
     * @param days   the acts per UTC day, the day as {@code yyyy-MM-dd}; empty once every counted day left the window,
     *               so the last act stays visible
     * @since 0.1
     */
    public record Activity(Instant lastAt, Map<String, Long> days) {

        /**
         * @throws NullPointerException     if the instant is {@code null}
         * @throws IllegalArgumentException if a day is no date or a count is below one
         */
        public Activity {
            Objects.requireNonNull(lastAt, "lastAt");
            days = Map.copyOf(days);
            for (var day : days.entrySet()) {
                requireDay(day.getKey(), day.getValue());
            }
        }

        /**
         * @param today the UTC day the window is counted back from
         * @return the number of acts the window holds; the days before the window and after {@code today} are excluded
         */
        public long actsInWindow(LocalDate today) {
            var oldest = today.minusDays(ACTIVITY_WINDOW_DAYS - 1L).toString();
            var newest = today.toString();
            return days.entrySet().stream()
                    .filter(entry -> entry.getKey().compareTo(oldest) >= 0 && entry.getKey().compareTo(newest) <= 0)
                    .mapToLong(Map.Entry::getValue).sum();
        }

        private static void requireDay(String day, long count) {
            if (!DAY.matcher(day).matches()) {
                throw new IllegalArgumentException("A day of the activity is a UTC date: " + day);
            }
            try {
                LocalDate.parse(day);
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("A day of the activity is a UTC date: " + day, e);
            }
            if (count < 1) {
                throw new IllegalArgumentException("An act count is one or more, and not " + count);
            }
        }
    }

    /**
     * What a read of the store found.
     *
     * @param favourites the project ids in the operator's order
     * @param activity   the activity by project
     * @param revision   the {@code revision} of the document; {@value #NO_DOCUMENT} when it does not exist
     * @since 0.1
     */
    public record Snapshot(List<String> favourites, Map<String, Activity> activity, long revision) {

        /** Keeps the components unmodifiable. */
        public Snapshot {
            favourites = List.copyOf(favourites);
            activity = Map.copyOf(activity);
        }

        /**
         * @param limit how many projects to name
         * @param today the UTC day the activity window is counted back from
         * @return the projects the operator used most within the window, the most used first; a tie goes to the more
         *         recent act, then to the project id
         */
        public List<String> mostUsed(int limit, LocalDate today) {
            Comparator<Map.Entry<String, Activity>> order = Comparator
                    .comparingLong((Map.Entry<String, Activity> entry) -> entry.getValue().actsInWindow(today))
                    .reversed()
                    .thenComparing((Map.Entry<String, Activity> entry) -> entry.getValue().lastAt(),
                            Comparator.reverseOrder())
                    .thenComparing(Map.Entry::getKey);
            return activity.entrySet().stream().sorted(order).limit(Math.max(0, limit)).map(Map.Entry::getKey)
                    .toList();
        }

        /**
         * @param limit how many projects to name
         * @return the projects of the most recent acts, the most recent first; a tie goes to the project id
         */
        public List<String> recent(int limit) {
            Comparator<Map.Entry<String, Activity>> order = Comparator
                    .comparing((Map.Entry<String, Activity> entry) -> entry.getValue().lastAt())
                    .reversed()
                    .thenComparing(Map.Entry::getKey);
            return activity.entrySet().stream().sorted(order).limit(Math.max(0, limit)).map(Map.Entry::getKey)
                    .toList();
        }
    }

    /**
     * @param storeFile   the {@code explorer.json} file with the key of the explorer lock
     * @param lockManager the lock manager of the runtime
     * @param clock       the clock of the UTC day and instant an act is recorded at
     * @throws IllegalArgumentException if the key of the store file is not the machine's explorer lock of this base
     */
    public ExplorerStore(AtomicStoreFile storeFile, LockManager lockManager, Clock clock) {
        this.storeFile = Objects.requireNonNull(storeFile, "storeFile");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.clock = Objects.requireNonNull(clock, "clock");
        var base = Objects.requireNonNull(storeFile.store().getParent(), "base");
        if (!storeFile.lockKey().equals(LockKey.explorer(base))) {
            throw new IllegalArgumentException("The operator's projects are guarded by the machine's explorer lock: "
                    + storeFile.lockKey().lockFile());
        }
    }

    /**
     * @param storeFile   the {@code explorer.json} file with the key of the explorer lock
     * @param lockManager the lock manager of the runtime
     */
    public ExplorerStore(AtomicStoreFile storeFile, LockManager lockManager) {
        this(storeFile, lockManager, Clock.systemUTC());
    }

    /**
     * @param base the base directory of the runtime
     * @return the store file with the key of the explorer lock
     */
    public static AtomicStoreFile file(Path base) {
        var root = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        return new AtomicStoreFile(root.resolve(FILE), LockKey.explorer(base));
    }

    /**
     * Reads the favourites, the activity and the document's revision without a lock.
     *
     * @return the snapshot; empty lists and {@value #NO_DOCUMENT} if the document does not exist
     * @throws StoreRefusal         if the document is unreadable or in another format version
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public Snapshot read() {
        return StoreSnapshot.read(storeFile.store()).content()
                .map(document -> ExplorerCodec.read(storeFile.store(), document))
                .orElseGet(() -> new Snapshot(List.of(), Map.of(), NO_DOCUMENT));
    }

    /**
     * Writes the operator's favourites in their order, dropping a favourite of a project that is no longer enrolled.
     * <p>
     * An empty enrolled set is refused beside a REQUESTED favourite, because that call would drop every requested
     * favourite and the stored activity unnoticed. Beside an empty requested list it is the deliberate prune of the last
     * un-enrolled project, and it is written. The refusal is raised inside the write, after the document's revision is
     * checked: a stale revision beside an empty enrolled set and a requested favourite is a {@link SettingsConflict},
     * not an {@link IllegalArgumentException}.
     *
     * @param favourites the project ids in the operator's order
     * @param enrolled   the projects enrolled on the machine now
     * @param revision   the revision the caller read
     * @throws IllegalArgumentException if a favourite is not a project id, names a project twice, or is written beside
     *                                  an empty enrolled set at the caller's revision
     * @throws SettingsConflict         if the document holds another revision than {@code revision}, carrying the current
     *                                  snapshot as its current value; raised before the empty-enrolled refusal
     * @throws StoreRefusal             if the document is unreadable or has another format version
     * @throws UncheckedIOException     if the document cannot be read or written
     * @throws InternalFaultException   if the lock of the document must not be acquired by the transaction
     */
    public void setFavourites(List<String> favourites, Set<String> enrolled, long revision) {
        Objects.requireNonNull(favourites, "favourites");
        Objects.requireNonNull(enrolled, "enrolled");
        var unique = new LinkedHashSet<String>();
        for (var projectId : favourites) {
            requireProjectId(projectId);
            if (!unique.add(projectId)) {
                throw new IllegalArgumentException("A favourite names a project once: " + projectId);
            }
        }
        mutate(revision, current -> {
            if (enrolled.isEmpty() && !unique.isEmpty()) {
                throw new IllegalArgumentException("An empty enrolled set is refused beside a favourite: it would drop "
                        + "every favourite and act");
            }
            var kept = unique.stream().filter(enrolled::contains).toList();
            return new Snapshot(kept, prune(current.activity(), enrolled, today()), current.revision());
        });
    }

    /**
     * Records one act of the operator in a project on the UTC day of the store's clock.
     *
     * @param projectId the project the act happened in
     * @param enrolled  the projects enrolled on the machine now
     * @param revision  the revision the caller read
     * @throws IllegalArgumentException if the project is no valid project id or is no longer enrolled
     * @throws SettingsConflict         if the document holds another revision than {@code revision}, carrying the current
     *                                  snapshot as its current value
     * @throws UncheckedIOException     if the document cannot be read or written
     */
    public void recordActivity(String projectId, Set<String> enrolled, long revision) {
        requireProjectId(projectId);
        Objects.requireNonNull(enrolled, "enrolled");
        if (!enrolled.contains(projectId)) {
            throw new IllegalArgumentException("An act is recorded for an enrolled project: " + projectId);
        }
        var now = clock.instant();
        var day = LocalDate.ofInstant(now, ZoneOffset.UTC).toString();
        mutate(revision, current -> {
            var activity = new LinkedHashMap<>(prune(current.activity(), enrolled, today()));
            var previous = activity.get(projectId);
            var days = new LinkedHashMap<String, Long>();
            if (previous != null) {
                days.putAll(previous.days());
            }
            var count = days.getOrDefault(day, 0L);
            try {
                days.put(day, Math.addExact(count, 1L));
            } catch (ArithmeticException e) {
                throw StoreRefusal.unreadable(storeFile.store(), FORMAT_VERSION,
                        "the act count of '%s' cannot advance".formatted(day), e);
            }
            activity.put(projectId, new Activity(now, days));
            var favourites = current.favourites().stream().filter(enrolled::contains).toList();
            return new Snapshot(favourites, activity, current.revision());
        });
    }

    /** @return the document file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    private void mutate(long revision, Change change) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var current = storeFile.read(transaction)
                    .map(document -> ExplorerCodec.read(storeFile.store(), document))
                    .orElseGet(() -> new Snapshot(List.of(), Map.of(), NO_DOCUMENT));
            if (current.revision() != revision) {
                throw new SettingsConflict(storeFile.store(), revision, current.revision(), current);
            }
            var next = change.apply(current);
            storeFile.write(transaction, ExplorerCodec.write(storeFile.store(),
                    new Snapshot(next.favourites(), next.activity(), nextRevision(current.revision()))));
        }
    }

    /** One change of the document; answers the document to write. */
    @FunctionalInterface
    private interface Change {

        /**
         * @param current the document as the lock reads it
         * @return the document to write
         */
        Snapshot apply(Snapshot current);
    }

    /**
     * The revision a write stores: one more than the document's, refused once it cannot advance, so an exhausted
     * revision leaves the current document readable rather than persisting a negative one.
     */
    private long nextRevision(long current) {
        try {
            return Math.addExact(current, 1L);
        } catch (ArithmeticException e) {
            throw StoreRefusal.unreadable(storeFile.store(), FORMAT_VERSION,
                    "the revision cannot advance beyond " + current, e);
        }
    }

    /**
     * Drops the entries of projects that are no longer enrolled and the days older than the window.
     */
    private static Map<String, Activity> prune(Map<String, Activity> activity, Set<String> enrolled,
            LocalDate today) {
        var oldest = today.minusDays(ACTIVITY_WINDOW_DAYS - 1L).toString();
        var kept = new LinkedHashMap<String, Activity>();
        for (var entry : activity.entrySet()) {
            if (!enrolled.contains(entry.getKey())) {
                continue;
            }
            var days = new LinkedHashMap<String, Long>();
            for (var day : entry.getValue().days().entrySet()) {
                if (day.getKey().compareTo(oldest) >= 0) {
                    days.put(day.getKey(), day.getValue());
                }
            }
            kept.put(entry.getKey(), new Activity(entry.getValue().lastAt(), days));
        }
        return kept;
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static void requireProjectId(String projectId) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        if (!LockKey.isIdentifier(projectId)) {
            throw new IllegalArgumentException("Not a valid project id of the operator's projects: " + projectId);
        }
    }
}
