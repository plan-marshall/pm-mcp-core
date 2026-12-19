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
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.AttributorException;
import de.planmarshall.core.domain.DiagnosticText;
import de.planmarshall.core.domain.PathClaimSet;
import de.planmarshall.core.domain.PathOwnershipClaim;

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
 * internal map is ordered, so two runs over the same input serialise byte-identically while the attributor ids are unique.
 * A duplicate id keeps the first registration, so which of two colliding registrations survives is the caller's order;
 * that is the one place the result depends on it.
 *
 * @since 0.1
 */
public final class PathAttributionMerge {

    private static final String MERGE_NOTE = MergeDiagnostics.NOTE;

    private static final Set<String> ROOT_LEVEL_PREFIXES = Set.of("", ".", "..");

    /** The drive-letter form of an absolute prefix; dot-all, so an embedded line terminator cannot hide it. */
    private static final Pattern DRIVE_LETTER = Pattern.compile("^[A-Za-z]:.*$", Pattern.DOTALL);

    /** The lookup order of the surviving claims: the longest prefix first, ties by prefix. */
    private static final Comparator<ActivePathClaim> CLAIM_ORDER =
            Comparator.comparingInt((ActivePathClaim claim) -> claim.normalizedPrefix().length())
                    .reversed()
                    .thenComparing(ActivePathClaim::normalizedPrefix);

    /** The order of every claim-keyed map. */
    private static final Comparator<ClaimKey> CLAIM_KEY_ORDER =
            Comparator.comparing(ClaimKey::prefix).thenComparing(ClaimKey::module);

    /** The claimed subtree and the module it is attributed to, the key the merge unions by. */
    private record ClaimKey(String prefix, String module) {
    }

    /** The admission of one claim: its key, or the note that states why the merge dropped it. */
    private record ClaimAdmission(@Nullable ClaimKey key, @Nullable String note) {

        static ClaimAdmission admitted(ClaimKey key) {
            return new ClaimAdmission(key, null);
        }

        static ClaimAdmission dropped(String note) {
            return new ClaimAdmission(null, note);
        }
    }

    /**
     * The status of one attributor's report (Domain Extensions § Path Attribution Merge, rules 3 and 5).
     *
     * @since 0.1
     */
    public enum AttributorStatus {

        /** The attributor answered its claim set; its claims were merged. */
        OK,

        /**
         * The attributor threw {@link AttributorException}, threw an unchecked {@link RuntimeException} or returned a
         * {@code null} claim set; it contributes nothing and its note carries the sanitised failure.
         */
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
            producers = List.copyOf(new TreeSet<>(Objects.requireNonNull(producers, "producers")));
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
                    .forEach((module, producers) -> confirmed.put(module, List.copyOf(new TreeSet<>(producers))));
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
         * @throws NullPointerException     if a member is {@code null}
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
            collisions = List.copyOf(Objects.requireNonNull(collisions, "collisions")).stream()
                    .sorted(Comparator.comparing(PathClaimCollision::normalizedPrefix))
                    .toList();
            attributorReports = List.copyOf(Objects.requireNonNull(attributorReports, "attributorReports")).stream()
                    .sorted(Comparator.comparing(AttributorReport::attributorId))
                    .toList();
        }

        /**
         * Resolves one file path to its owning claim by the segment-boundary longest-prefix rule: a path matches a claim
         * when it equals the prefix or continues it after a {@code /}, so {@code .marshalls/x} never resolves through
         * {@code .marshall}. A path with a {@code ..} segment or an absolute spelling (a leading {@code /} or a drive
         * letter) is attributed to no claim, the same policy the claim admission and the owning-module lookup apply
         * through {@link PathAttributionMerge#isRepositoryRelative(String)}; {@code ..} is never collapsed.
         *
         * @param rawFilePath the file path as the caller spells it
         * @return the longest matching claim; empty when no claim bounds the path or the path is refused
         */
        public Optional<ActivePathClaim> attributePath(String rawFilePath) {
            var normalized = normalizeSpelling(rawFilePath);
            if (!isRepositoryRelative(normalized)) {
                return Optional.empty();
            }
            for (var claim : claimsByDescendingLength) {
                if (bounds(claim.normalizedPrefix(), normalized)) {
                    return Optional.of(claim);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * The segment-boundary test of a claim: a path lies below a prefix when it equals the prefix or continues it after a
     * {@code /}, so {@code .marshalls/x} never resolves through {@code .marshall}. The one statement of the rule, applied
     * by the table's lookup; the owning-module lookup of {@code core.discovery} applies the same segment-boundary rule
     * through its prefix map.
     *
     * @param normalizedPrefix the spelling-normalized prefix of a claim or a module root
     * @param normalizedPath   the spelling-normalized path
     * @return whether the prefix bounds the path
     */
    public static boolean bounds(String normalizedPrefix, String normalizedPath) {
        return normalizedPath.equals(normalizedPrefix) || normalizedPath.startsWith(normalizedPrefix + "/");
    }

    /**
     * The one repository-path policy shared by the claim admission, the attribution lookup and the owning-module lookup
     * of {@code core.discovery}: a spelling-normalized path is repository-relative when it is not absolute (no leading
     * {@code /} and no drive letter) and carries no {@code ..} segment. The test is on the segments of the spelling; a
     * {@code ..} is never collapsed, so a path that can leave the repository is refused and never attributed.
     *
     * @param normalizedPath a path in the form {@link #normalizeSpelling(String)} returns
     * @return whether the path is repository-relative and may be attributed or owned
     */
    public static boolean isRepositoryRelative(String normalizedPath) {
        Objects.requireNonNull(normalizedPath, "normalizedPath");
        var absolute = normalizedPath.startsWith("/") || DRIVE_LETTER.matcher(normalizedPath).matches();
        var escaping = Arrays.asList(normalizedPath.split("/")).contains("..");
        return !absolute && !escaping;
    }

    /**
     * @param raw the path or prefix as the caller spells it
     * @return the spelling-normalized form: backslashes folded to {@code /}, leading {@code ./} runs and trailing
     *         slashes removed, with the leading slash of an absolute spelling kept and significant whitespace preserved;
     *         no filesystem access, no {@code ..} collapse, no {@code //} collapse
     */
    public static String normalizeSpelling(String raw) {
        var spelling = Objects.requireNonNull(raw, "raw").replace('\\', '/');
        var start = 0;
        while (spelling.startsWith("./", start)) {
            start += 2;
        }
        var leadingSlash = spelling.startsWith("/", start);
        var end = spelling.length();
        var minimumEnd = start + (leadingSlash ? 1 : 0);
        while (end > minimumEnd && spelling.charAt(end - 1) == '/') {
            end--;
        }
        return spelling.substring(start, end);
    }

    /**
     * @param exception the failure of an attributor
     * @return the simple class name and the single-line message, bounded to 200 characters, never a stack trace
     */
    static String sanitize(AttributorException exception) {
        return MergeDiagnostics.sanitize(exception);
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
        if (prefix.isBlank() || ROOT_LEVEL_PREFIXES.contains(prefix) || !isRepositoryRelative(prefix)) {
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

        Map<ClaimKey, TreeSet<String>> producers = new TreeMap<>(CLAIM_KEY_ORDER);
        Map<String, AttributorStatus> statusById = new TreeMap<>();
        Map<String, List<String>> notesById = new TreeMap<>();

        List<AttributorCall> registered = attributors.stream()
                .sorted(Comparator.comparing(AttributorCall::attributorId))
                .toList();
        for (var attributor : registered) {
            if (statusById.containsKey(attributor.attributorId())) {
                notesById.computeIfAbsent(attributor.attributorId(), ignored -> new ArrayList<>())
                        .add(MERGE_NOTE + "dropped duplicate registration of attributor id '"
                                + MergeDiagnostics.echo(attributor.attributorId())
                                + "' - the first registration wins");
            } else {
                register(attributor, knownModules, producers, statusById, notesById);
            }
        }

        return assemble(producers, statusById, notesById);
    }

    /**
     * Registers one attributor: its claims are folded into the merge's maps, and its report's status and notes are put.
     * A thrown {@link AttributorException}, a thrown unchecked {@link RuntimeException} and a {@code null} claim set
     * each report the attributor as {@code ERROR} with zero claims and a single-line, sanitised and bounded note while
     * its siblings still contribute. The catch of {@code RuntimeException} is the last-resort handler the specification
     * names (Domain Extensions § Path Attribution Merge, rule 3); it never reaches {@code Throwable}.
     *
     * @param attributor   the attributor call
     * @param knownModules the discovered module ids
     * @param producers    the producing attributor ids per claim key, accumulated
     * @param statusById   the status per attributor id, accumulated
     * @param notesById    the notes per attributor id, accumulated
     */
    @SuppressWarnings({"java:S112", "java:S2583"}) // the specification names the RuntimeException handler and the null return check (rule 3)
    private static void register(AttributorCall attributor, Set<String> knownModules,
            Map<ClaimKey, TreeSet<String>> producers, Map<String, AttributorStatus> statusById,
            Map<String, List<String>> notesById) {
        var id = attributor.attributorId();
        PathClaimSet declared;
        try {
            declared = attributor.claimPaths();
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (AttributorException exception) {
            statusById.put(id, AttributorStatus.ERROR);
            notesById.put(id, new ArrayList<>(
                    List.of(DiagnosticText.sanitize(MERGE_NOTE + "claimPaths() failed: " + sanitize(exception)))));
            return;
        } catch (RuntimeException failure) {
            statusById.put(id, AttributorStatus.ERROR);
            notesById.put(id, new ArrayList<>(
                    List.of(DiagnosticText.sanitize(MERGE_NOTE + "claimPaths() failed: "
                            + MergeDiagnostics.sanitize(failure)))));
            return;
        }
        if (declared == null) {
            statusById.put(id, AttributorStatus.ERROR);
            notesById.put(id, new ArrayList<>(
                    List.of(DiagnosticText.sanitize(MERGE_NOTE + "claimPaths() returned null"))));
            return;
        }
        statusById.put(id, AttributorStatus.OK);
        List<String> notes = new ArrayList<>(declared.notes());
        for (var claim : declared.claims()) {
            var admission = admit(claim, knownModules);
            if (admission.key() == null) {
                notes.add(admission.note());
            } else {
                producers.computeIfAbsent(admission.key(), ignored -> new TreeSet<>()).add(id);
            }
        }
        notesById.put(id, notes);
    }

    /**
     * @param claim        the claim the attributor submitted
     * @param knownModules the discovered module ids
     * @return the admitted claim key, or the note that states why the claim is dropped
     */
    private static ClaimAdmission admit(PathOwnershipClaim claim, Set<String> knownModules) {
        if (claim.pathPrefix() == null || claim.targetModule() == null) {
            return ClaimAdmission.dropped(MERGE_NOTE + "dropped malformed claim "
                    + MergeDiagnostics.echo(String.valueOf(claim))
                    + " - not a (path_prefix, module_name) pair");
        }
        var prefix = normalizePrefix(claim.pathPrefix());
        if (prefix.isEmpty()) {
            return ClaimAdmission.dropped(MERGE_NOTE + "dropped claim ('"
                    + MergeDiagnostics.echo(claim.pathPrefix()) + "' -> "
                    + MergeDiagnostics.echo(claim.targetModule())
                    + ") - blank, root-level, absolute, or repository-escaping prefix does not bound a subtree"
                    + " inside the repository");
        }
        if (!knownModules.contains(claim.targetModule())) {
            return ClaimAdmission.dropped(MERGE_NOTE + "dropped claim ("
                    + MergeDiagnostics.echo(prefix.get()) + " -> "
                    + MergeDiagnostics.echo(claim.targetModule()) + ") - unknown module name");
        }
        return ClaimAdmission.admitted(new ClaimKey(prefix.get(), claim.targetModule()));
    }

    /**
     * Builds the table from the accumulated claims and reports: the surviving claims, the suppressed collisions and the
     * per-attributor reports.
     *
     * @param producers  the producing attributor ids per claim key
     * @param statusById the status per attributor id
     * @param notesById  the notes per attributor id, completed with the collision notes
     * @return the attribution table
     */
    private static AttributionTable assemble(Map<ClaimKey, TreeSet<String>> producers,
            Map<String, AttributorStatus> statusById, Map<String, List<String>> notesById) {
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
                collisions.add(new PathClaimCollision(prefix, contenders(targets)));
                noteContenders(prefix, targets, notesById);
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

    /**
     * @param targets the contending target modules of one prefix, each with its producing attributor ids
     * @return the contending modules with their sorted producers, ordered by module id
     */
    private static Map<String, List<String>> contenders(TreeMap<String, TreeSet<String>> targets) {
        var contenders = new TreeMap<String, List<String>>();
        targets.forEach((module, ids) -> contenders.put(module, List.copyOf(ids)));
        return contenders;
    }

    /**
     * Tells every contending attributor that its claim on the prefix was suppressed.
     *
     * @param prefix    the contested prefix
     * @param targets   the contending target modules of that prefix
     * @param notesById the notes per attributor id, completed
     */
    private static void noteContenders(String prefix, TreeMap<String, TreeSet<String>> targets,
            Map<String, List<String>> notesById) {
        var note = MERGE_NOTE + "suppressed claim on prefix '" + MergeDiagnostics.echo(prefix)
                + "' - contested by more than one module ("
                + String.join(", ", targets.keySet().stream().map(MergeDiagnostics::echo).toList()) + ")";
        targets.values().stream()
                .flatMap(Set::stream)
                .distinct()
                .sorted()
                .forEach(id -> notesById.computeIfAbsent(id, ignored -> new ArrayList<>()).add(note));
    }
}
