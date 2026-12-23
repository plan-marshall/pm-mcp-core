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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The cache of the screener's verdicts on kit items, by the SHA-256 of the cleaned text (PM-SKILL-6), as every screening
 * verdict is cached. It holds only a verdict the screener gave, {@code clean} or {@code suspicious} with its spans: a
 * verdict that counts as suspicious because the task was lost or the answer invalid is never cached, so the next intake
 * asks again. The server's flag on an absolute address is no verdict and is never taken from here.
 * <p>
 * The cache lives as long as its instance; the composition holds one for the runtime.
 *
 * @since 0.1
 */
public final class KitVerdictCache {

    private final Map<String, KitIntakePorts.Screener.Verdict> verdicts = new ConcurrentHashMap<>();

    /**
     * @param text a text
     * @return its SHA-256 as 64 lower-case hexadecimal digits
     */
    public static String digest(String text) {
        return digest(Objects.requireNonNull(text, "text").getBytes(UTF_8));
    }

    /**
     * @param bytes the bytes of a file
     * @return their SHA-256 as 64 lower-case hexadecimal digits
     */
    public static String digest(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java platform has SHA-256", e);
        }
    }

    /**
     * @param cleanedText the cleaned text of a file or tool
     * @return the verdict the screener gave for exactly this text; empty if it gave none
     */
    public Optional<KitIntakePorts.Screener.Verdict> get(String cleanedText) {
        return Optional.ofNullable(verdicts.get(digest(cleanedText)));
    }

    /**
     * Keeps a verdict of the screener.
     *
     * @param cleanedText the cleaned text of a file or tool
     * @param verdict     the screener's verdict on it
     * @throws IllegalArgumentException if the verdict is neither {@code clean} nor {@code suspicious}
     */
    public void put(String cleanedText, KitIntakePorts.Screener.Verdict verdict) {
        Objects.requireNonNull(verdict, "verdict");
        if (!IntakeVerdict.CLEAN.equals(verdict.verdict()) && !IntakeVerdict.SUSPICIOUS.equals(verdict.verdict())) {
            throw new IllegalArgumentException("Only a verdict of the screener is cached");
        }
        verdicts.put(digest(cleanedText), verdict);
    }
}
