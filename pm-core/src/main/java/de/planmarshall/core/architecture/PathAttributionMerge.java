/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.Builder;

import de.planmarshall.core.domain.AttributorException;
import de.planmarshall.core.domain.PathClaimSet;

/**
 * The path attribution merge and its collision rejection (Domain Extensions § Path Attribution Merge &amp; Collision
 * Rejection, rules 1 to 6).
 * <p>
 * The merge registers the attributors in {@code attributorId} order whatever order the caller passes, keeps one report
 * per attributor, drops every claim that does not bound a subtree inside the repository or names an unknown module with a
 * {@code merge: } note on the producing report, and never picks an iteration-order winner: two attributors that claim one
 * prefix for different modules suppress the claim, record it as a {@link PathClaimCollision} and tell every contender.
 * <p>
 * {@link #normalizeSpelling(String)} is the single normalizer of the claim side and the lookup side, and it is
 * spelling-only: it touches no filesystem, resolves no symbolic link, collapses no {@code ..} and strips no leading
 * {@code /}, because whether a prefix is admissible is the claim policy, not a spelling decision. A failing attributor is
 * reported as {@link AttributorStatus#ERROR} with its sanitised note while its siblings still contribute, and every
 * internal map is ordered, so two runs over the same input serialise byte-identically.
 *
 * @since 0.1
 */
public final class PathAttributionMerge {

    private static final String MERGE_NOTE = "merge: ";

    private static final int MAX_ERROR_TEXT = 200;

    private static final Set<String> ROOT_LEVEL_PREFIXES = Set.of("", ".", "..");

    /** The lookup order of the surviving claims: the longest prefix first, ties by prefix. */
    private static final Comparator<ActivePathClaim> CLAIM_ORDER =
            Comparator.comparingInt((ActivePathClaim claim) -> claim.normalizedPrefix().length())
                    .reversed()
                    .thenComparing(ActivePathClaim::normalizedPrefix);

    /**
     * The status of one attributor's report (Domain Extensions § Path Attribution Merge, rules 3 and 5).
     *
     * @since 0.1
     */
    public enum AttributorStatus {

        /** The attributor answered its claim set; its claims were merged. */
        OK,

        /** The attributor threw {@link AttributorException}; it contributes nothing and its note carries the failure. */
        ERROR
    }

    /**
     * One surviving claim of the attribution table (Domain Extensions § Path Attribution Merge, rules 4 and 6).
     *
     * @param normalizedPrefix the spelling-normalized prefix the claim bounds
     * @param targetModule     the module the subtree is attributed to
     * @param producers        the sorted attributor ids that declared the identical claim
     */
    public record ActivePathClaim(String normalizedPrefix, String targetModule, List<String> producers) {

        /**
         * @throws NullPointerException if a member is {@code null}
         */
        public ActivePathClaim {
            Objects.requireNonNull(normalizedPrefix, "normalizedPrefix");
            Objects.requireNonNull(targetModule, "targetModule");
            producers = List.copyOf(Objects.requireNonNull(producers, "producers"));
        }
    }

    /**
     * One suppressed claim: a prefix two or more attributors claim for different modules (Domain Extensions § Path
     * Attribution Merge, rule 4).
     *
     * @param normalizedPrefix            the contested, spelling-normalized prefix
     * @param producersByTargetModule     the contending target modules, each with its sorted producing attributor ids,
     *                                    ordered by module id
     */
    public record PathClaimCollision(String normalizedPrefix, Map<String, List<String>> producersByTargetModule) {

        /**
         * @throws NullPointerException if a member is {@code null}
         */
        public PathClaimCollision {
            Objects.requireNonNull(normalizedPrefix, "normalizedPrefix");
            var confirmed = new TreeMap<String, List<String>>();
            Objects.requireNonNull(producersByTargetModule, "producersByTargetModule")
                    .forEach((module, producers) -> confirmed.put(module, List.copyOf(producers)));
            producersByTargetModule = Collections.unmodifiableSortedMap(confirmed);
        }
    }

    /**
     * One attributor's report (Domain Extensions § Path Attribution Merge, rule 5).
     *
     * @param attributorId the attributor id, which is the {@code domain_id} of its domain
     * @param status       the outcome of the invocation
     * @param claimCount   the surviving, non-collided claims the attributor produced
     * @param notes        the attributor's own notes, followed by the {@code merge: } drop and collision notes
     */
    @Builder
    public record AttributorReport(String attributorId, AttributorStatus status, int claimCount, List<String> notes) {

        /**
         * @throws NullPointerException     if a member other than the notes is {@code null}
         * @throws IllegalArgumentException if the claim count is negative
         */
        public AttributorReport {
            Objects.requireNonNull(attributorId, "attributorId");
            Objects.requireNonNull(status, "status");
            if (claimCount < 0) {
                throw new IllegalArgumentException("An attributor claims no negative count: " + claimCount);
            }
            notes = List.copyOf(Objects.requireNonNull(notes, "notes"));
        }
    }

    /**
     * The table one merge produces: the surviving claims, the suppressed collisions and the per-attributor reports
     * (Domain Extensions § Path Attribution Merge, rules 4 to 6).
     *
     * @param claimsByDescendingLength the surviving claims, longest prefix first, ties by prefix
     * @param collisions               the suppressed collisions, ordered by prefix
     * @param attributorReports        the per-attributor reports, ordered by attributor id
     */
    public record AttributionTable(List<ActivePathClaim> claimsByDescendingLength, List<PathClaimCollision> collisions,
    List<AttributorReport> attributorReports) {

        /**
         * @throws NullPointerException if a member is {@code null}
         */
        public AttributionTable {
            claimsByDescendingLength = List.copyOf(Objects.requireNonNull(claimsByDescendingLength,
                    "claimsByDescendingLength")).stream().sorted(CLAIM_ORDER).toList();
            collisions = List.copyOf(Objects.requireNonNull(collisions, "collisions"));
            attributorReports = List.copyOf(Objects.requireNonNull(attributorReports, "attributorReports"));
        }

        /**
         * Resolves one file path to its owning claim by the segment-boundary longest-prefix rule: a path matches a claim
         * when it equals the prefix or continues it after a {@code /}, so {@code .marshalls/x} never resolves through
         * {@code .marshall}.
         *
         * @param rawFilePath the file path as the caller spells it
         * @return the longest matching claim; empty when no claim bounds the path
         */
        public Optional<ActivePathClaim> attributePath(String rawFilePath) {
            var normalized = normalizeSpelling(rawFilePath);
            for (var claim : claimsByDescendingLength) {
                var prefix = claim.normalizedPrefix();
                if (normalized.equals(prefix) || normalized.startsWith(prefix + "/")) {
                    return Optional.of(claim);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * @param raw the path or prefix as the caller spells it
     * @return the spelling-normalized form: trimmed, backslashes folded to {@code /}, leading {@code ./} runs and trailing
     *         slashes removed; no filesystem access, no {@code ..} collapse, no {@code //} collapse
     */
    public static String normalizeSpelling(String raw) {
        var spelling = Objects.requireNonNull(raw, "raw").strip().replace('\\', '/');
        while (spelling.startsWith("./")) {
            spelling = spelling.substring(2);
        }
        var end = spelling.length();
        while (end > 0 && spelling.charAt(end - 1) == '/') {
            end--;
        }
        return spelling.substring(0, end);
    }

    /**
     * @param exception the failure of an attributor
     * @return the simple class name and the single-line message, bounded to 200 characters, never a stack trace
     */
    static String sanitize(AttributorException exception) {
        var message = exception.getMessage() == null
                ? ""
                : exception.getMessage().replaceAll("[\\r\\n\\t]+", " ").strip();
        var text = exception.getClass().getSimpleName() + (message.isEmpty() ? "" : ": " + message);
        return text.length() <= MAX_ERROR_TEXT ? text : text.substring(0, MAX_ERROR_TEXT) + "...";
    }

    /**
     * Identity key of a claimed prefix: empty when the prefix bounds no subtree inside the repository, which is the case
     * for a blank or root-level prefix, an absolute one (a leading {@code /} or a drive letter) and any prefix with a
     * {@code ..} segment, the first one included.
     *
     * @param raw the claimed prefix as the attributor submitted it
     * @return the normalized admissible prefix; empty when the claim is dropped
     */
    static Optional<String> normalizePrefix(String raw) {
        var prefix = normalizeSpelling(raw);
        var absolute = prefix.startsWith("/") || prefix.matches("^[A-Za-z]:(/.*)?$");
        var escaping = List.of(prefix.split("/")).contains("..");
        if (ROOT_LEVEL_PREFIXES.contains(prefix) || absolute || escaping) {
            return Optional.empty();
        }
        return Optional.of(prefix);
    }

    /**
     * Merges the claims of one workspace's attributors (rules 2 to 6).
     *
     * @param knownModules the module ids discovery found; a claim naming another module is dropped and reported
     * @param attributors  the attributor calls, in any order
     * @return the attribution table
     */
    public AttributionTable buildTable(Set<String> knownModules, List<AttributorCall> attributors) {
        Objects.requireNonNull(knownModules, "knownModules");
        Objects.requireNonNull(attributors, "attributors");

        record ClaimKey(String prefix, String module) implements Comparable<ClaimKey> {

            @Override
            public int compareTo(ClaimKey other) {
                var byPrefix = prefix.compareTo(other.prefix);
                return byPrefix != 0 ? byPrefix : module.compareTo(other.module);
            }
        }

        Map<ClaimKey, TreeSet<String>> producers = new TreeMap<>();
        Map<String, AttributorStatus> statusById = new TreeMap<>();
        Map<String, List<String>> notesById = new TreeMap<>();

        List<AttributorCall> registered = attributors.stream()
                .sorted(Comparator.comparing(AttributorCall::attributorId))
                .toList();
        for (var attributor : registered) {
            var id = attributor.attributorId();
            if (statusById.containsKey(id)) {
                notesById.computeIfAbsent(id, ignored -> new ArrayList<>()).add(MERGE_NOTE
                        + "dropped duplicate registration of attributor id '" + id + "' - the first registration wins");
                continue;
            }
            PathClaimSet declared;
            try {
                declared = attributor.claimPaths();
            } catch (AttributorException exception) {
                statusById.put(id, AttributorStatus.ERROR);
                notesById.put(id, new ArrayList<>(
                        List.of(MERGE_NOTE + "claimPaths() failed: " + sanitize(exception))));
                continue;
            }
            statusById.put(id, AttributorStatus.OK);
            List<String> notes = new ArrayList<>(declared.notes());
            for (var claim : declared.claims()) {
                if (claim.pathPrefix() == null || claim.targetModule() == null) {
                    notes.add(MERGE_NOTE + "dropped malformed claim " + claim
                            + " - not a (path_prefix, module_name) pair");
                    continue;
                }
                var prefix = normalizePrefix(claim.pathPrefix());
                if (prefix.isEmpty()) {
                    notes.add(MERGE_NOTE + "dropped claim ('" + claim.pathPrefix() + "' -> " + claim.targetModule()
                            + ") - blank, root-level, absolute, or repository-escaping prefix does not bound a subtree"
                            + " inside the repository");
                    continue;
                }
                if (!knownModules.contains(claim.targetModule())) {
                    notes.add(MERGE_NOTE + "dropped claim (" + prefix.get() + " -> " + claim.targetModule()
                            + ") - unknown module name");
                    continue;
                }
                producers.computeIfAbsent(new ClaimKey(prefix.get(), claim.targetModule()),
                        ignored -> new TreeSet<>()).add(id);
            }
            notesById.put(id, notes);
        }

        Map<String, TreeMap<String, TreeSet<String>>> byPrefix = new TreeMap<>();
        producers.forEach((key, ids) -> byPrefix.computeIfAbsent(key.prefix(), prefix -> new TreeMap<>())
                .put(key.module(), ids));

        List<ActivePathClaim> active = new ArrayList<>();
        List<PathClaimCollision> collisions = new ArrayList<>();
        Map<String, Integer> claimCountById = new TreeMap<>();

        byPrefix.forEach((prefix, targets) -> {
            if (targets.size() == 1) {
                var single = targets.firstEntry();
                active.add(new ActivePathClaim(prefix, single.getKey(), List.copyOf(single.getValue())));
                single.getValue().forEach(id -> claimCountById.merge(id, 1, Integer::sum));
            } else {
                var contenders = new TreeMap<String, List<String>>();
                targets.forEach((module, ids) -> contenders.put(module, List.copyOf(ids)));
                collisions.add(new PathClaimCollision(prefix, contenders));
                var note = MERGE_NOTE + "suppressed claim on prefix '" + prefix + "' - contested by more than one module ("
                        + String.join(", ", targets.keySet()) + ")";
                targets.values().stream()
                        .flatMap(Set::stream)
                        .distinct()
                        .sorted()
                        .forEach(id -> notesById.computeIfAbsent(id, ignored -> new ArrayList<>()).add(note));
            }
        });

        active.sort(CLAIM_ORDER);

        List<AttributorReport> reports = statusById.entrySet().stream()
                .map(entry -> new AttributorReport(entry.getKey(), entry.getValue(),
                        claimCountById.getOrDefault(entry.getKey(), 0),
                        List.copyOf(notesById.getOrDefault(entry.getKey(), List.of()))))
                .toList();

        return new AttributionTable(List.copyOf(active), List.copyOf(collisions), reports);
    }
}
