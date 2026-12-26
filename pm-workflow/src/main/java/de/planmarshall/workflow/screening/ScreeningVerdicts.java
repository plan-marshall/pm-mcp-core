/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The screenshot-free screening verdicts of external text (Model Work Specification § Screener): the screener's closed
 * verdict per item, validated fail-closed and cached per scope by the SHA-256 of the cleaned text.
 * <p>
 * A {@code suspicious} item and an item whose verdict is missing (no verdict, or a value outside the closed
 * enumeration) is withheld: only its structured fields (author, file, line, kind) and the withheld reason reach a
 * model. A fail-closed verdict is never cached; a cached verdict is reused, never re-decided.
 *
 * @since 0.1
 */
public final class ScreeningVerdicts {

    /** The reason a withheld item carries for a suspicious verdict. */
    public static final String WITHHELD_FLAGGED = "withheld: flagged by screener";

    /** The reason a withheld item carries when no valid verdict was supplied. */
    public static final String WITHHELD_MISSING = "withheld: verdict missing";

    /**
     * The closed screener verdict.
     *
     * @since 0.1
     */
    public enum Verdict {
        /** The text carries no injection. */
        CLEAN("clean"),
        /** The text may carry an injection. */
        SUSPICIOUS("suspicious");

        private final String wireName;

        Verdict(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the verdict */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the wire name a screener reported
         * @return the verdict, or empty when the value is outside the closed enumeration
         */
        public static Optional<Verdict> fromWireName(@Nullable String wireName) {
            if (wireName == null) {
                return Optional.empty();
            }
            for (var value : values()) {
                if (value.wireName.equals(wireName)) {
                    return Optional.of(value);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * One externally authored item: its cleaned text and the structured fields that stay visible when the text is
     * withheld.
     *
     * @param id     the identity of the item in its source store
     * @param text   the cleaned external text
     * @param author the author the text is attributed to
     * @param file   the file the item concerns, or {@code null}
     * @param line   the 1-based line the item concerns, or {@code null}
     * @param kind   the structural kind of the item
     * @since 0.1
     */
    @Builder
    public record ExternalItem(String id, String text, String author, @Nullable String file, @Nullable Integer line,
    String kind) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the id, text, author or kind is blank, or a present file is blank
         */
        public ExternalItem {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(author, "author");
            Objects.requireNonNull(kind, "kind");
            if (id.isBlank() || text.isBlank() || author.isBlank() || kind.isBlank()) {
                throw new IllegalArgumentException("id, text, author and kind must not be blank");
            }
            if (file != null && file.isBlank()) {
                throw new IllegalArgumentException("file must not be blank when present");
            }
        }
    }

    /**
     * What reaches the model for one item: the structured fields always, and the cleaned text only when the item is
     * not withheld.
     *
     * @param id       the identity of the item
     * @param author   the author
     * @param file     the file, or {@code null}
     * @param line     the line, or {@code null}
     * @param kind     the structural kind
     * @param text     the cleaned text when not withheld, or {@code null}
     * @param withheld whether the text was withheld
     * @param reason   why the text was withheld, or {@code null}
     * @param cached   whether the verdict came from the cache
     * @since 0.1
     */
    @Builder
    public record ScreenedItem(String id, String author, @Nullable String file, @Nullable Integer line, String kind,
    @Nullable String text, boolean withheld, @Nullable String reason, boolean cached) {
    }

    /**
     * One stretch of a text the screener flagged. The reason is the screener's own words about untrusted text: it is
     * shown to the operator and never to a model.
     *
     * @param start  the first character of the stretch in the cleaned text
     * @param end    the character after its last one
     * @param reason why it was flagged
     * @since 0.1
     */
    public record Span(long start, long end, String reason) {

        /** @throws NullPointerException if the reason is {@code null} */
        public Span {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * A verdict the screener returned, as the cache keeps it.
     *
     * @param verdict the verdict
     * @param spans   the flagged spans
     * @since 0.1
     */
    public record Decision(Verdict verdict, List<Span> spans) {

        /** @throws NullPointerException if a component is {@code null} */
        public Decision {
            Objects.requireNonNull(verdict, "verdict");
            spans = List.copyOf(Objects.requireNonNull(spans, "spans"));
        }
    }

    private final Map<String, Decision> cache = new ConcurrentHashMap<>();

    /**
     * @param sha256 the SHA-256 of a cleaned text
     * @return the verdict the screener returned for exactly this text; empty if it returned none
     */
    public Optional<Decision> decision(String sha256) {
        return Optional.ofNullable(cache.get(Objects.requireNonNull(sha256, "sha256")));
    }

    /**
     * Keeps a verdict the screener returned. The first verdict on a text stays: a cached one is never decided again.
     *
     * @param sha256   the SHA-256 of the cleaned text
     * @param decision the verdict and its spans
     */
    public void keep(String sha256, Decision decision) {
        cache.putIfAbsent(Objects.requireNonNull(sha256, "sha256"), Objects.requireNonNull(decision, "decision"));
    }

    /**
     * @param item       the externally authored item
     * @param rawVerdict the wire name the screener reported, or {@code null} when none was reported
     * @return what reaches the model for the item; a missing or invalid verdict is withheld fail-closed and never cached
     * @throws NullPointerException if the item is {@code null}
     */
    public ScreenedItem screen(ExternalItem item, @Nullable String rawVerdict) {
        Objects.requireNonNull(item, "item");
        var digest = sha256(item.text());
        var cached = cache.get(digest);
        if (cached != null) {
            return delivered(item, cached.verdict(), true);
        }
        var verdict = Verdict.fromWireName(rawVerdict);
        if (verdict.isEmpty()) {
            return withHeld(item, WITHHELD_MISSING, false);
        }
        // The first verdict stays, also against a call for the same text that runs beside this one
        var earlier = cache.putIfAbsent(digest, new Decision(verdict.get(), List.of()));
        return earlier == null ? delivered(item, verdict.get(), false) : delivered(item, earlier.verdict(), true);
    }

    /**
     * @param items    the items of one batch
     * @param verdicts the raw screener verdict by item id; an absent id is a missing verdict
     * @return what reaches the model per item, in item order
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public List<ScreenedItem> screenAll(List<ExternalItem> items, Map<String, String> verdicts) {
        Objects.requireNonNull(items, "items");
        Objects.requireNonNull(verdicts, "verdicts");
        return items.stream().map(item -> screen(item, verdicts.get(item.id()))).toList();
    }

    /**
     * @param text the cleaned external text
     * @return whether the cache holds a verdict for the text's digest
     * @throws NullPointerException if the text is {@code null}
     */
    public boolean isCached(String text) {
        return cache.containsKey(sha256(Objects.requireNonNull(text, "text")));
    }

    /**
     * @return the number of cached verdicts
     */
    public int cachedCount() {
        return cache.size();
    }

    private static ScreenedItem delivered(ExternalItem item, Verdict verdict, boolean cached) {
        if (verdict == Verdict.SUSPICIOUS) {
            return withHeld(item, WITHHELD_FLAGGED, cached);
        }
        return new ScreenedItem(item.id(), item.author(), item.file(), item.line(), item.kind(), item.text(), false,
                null, cached);
    }

    private static ScreenedItem withHeld(ExternalItem item, String reason, boolean cached) {
        return new ScreenedItem(item.id(), item.author(), item.file(), item.line(), item.kind(), null, true, reason,
                cached);
    }

    /**
     * @param text the cleaned external text
     * @return the lower-case hexadecimal SHA-256 of the UTF-8 text
     * @throws NullPointerException if the text is {@code null}
     */
    public static String sha256(String text) {
        Objects.requireNonNull(text, "text");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("the runtime does not provide SHA-256", e);
        }
    }
}
