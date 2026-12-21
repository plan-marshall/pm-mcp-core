/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntSupplier;

import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.role.qualification.DecisionCalibrationReader;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord;
import de.planmarshall.core.role.qualification.DeclarationDigest;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.workflow.ast.DecisionDeclaration;

/**
 * The calibration gate of the adjudication check (Model Work § The Adjudication, <em>Check</em>; § Quorum Calibration;
 * § Live Corrections; ADR {@code workflow-decision/009}, {@code workflow-decision/010}): at every check it resolves the
 * declaration's listed roles, builds the declaration digest, reads the record of that digest through
 * {@link DecisionCalibrationReader} (project set first, else the shipped set), checks the record's validity through
 * {@link QuorumCalibrationValidity} and the live corrections through {@link LiveCorrections}, and answers the
 * {@link AdjudicationUnit.Calibration} state the check applies before availability.
 * <p>
 * The calibration level is read through the supplied supplier at every check, so a changed level applies to the
 * existing record and the existing decision logs at once. A listed role that cannot be resolved has no digest and
 * therefore no record, which is reported as {@code calibration_failed}. A listed role resolution supplied by the
 * adjudication check is used as is, and an incomplete or unreadable decision-log history fails closed as
 * {@code calibration_failed}.
 *
 * @since 0.1
 */
public final class CalibrationCheck implements AdjudicationUnit.CalibrationGate {

    private final RoleResolver roles;
    private final DecisionCalibrationReader records;
    private final String corpusRevision;
    private final DecisionLogs logs;
    private final IntSupplier maxFalseAutoPercent;

    /**
     * @param roles                the resolver of the effective role set, read at every check
     * @param records              the reader of the calibration record of a declaration digest
     * @param corpusRevision       the current corpus revision
     * @param logs                 the project's decision logs
     * @param maxFalseAutoPercent  the calibration level, read from the adjudication unit at every check
     */
    public CalibrationCheck(RoleResolver roles, DecisionCalibrationReader records, String corpusRevision,
            DecisionLogs logs, IntSupplier maxFalseAutoPercent) {
        this.roles = Objects.requireNonNull(roles, "roles");
        this.records = Objects.requireNonNull(records, "records");
        this.corpusRevision = Objects.requireNonNull(corpusRevision, "corpusRevision");
        if (corpusRevision.isEmpty()) {
            throw new IllegalArgumentException("'corpusRevision' must not be empty");
        }
        this.logs = Objects.requireNonNull(logs, "logs");
        this.maxFalseAutoPercent = Objects.requireNonNull(maxFalseAutoPercent, "maxFalseAutoPercent");
    }

    @Override
    public AdjudicationUnit.Calibration calibration(String decisionKind, DecisionDeclaration.Quorum declaration) {
        Objects.requireNonNull(decisionKind, "decisionKind");
        Objects.requireNonNull(declaration, "declaration");
        var listed = new ArrayList<QuorumAvailability.ListedRole>(declaration.roles().size());
        for (var name : declaration.roles()) {
            if (!(roles.resolve(name) instanceof RoleResolution.Defined(var role))) {
                return AdjudicationUnit.Calibration.CALIBRATION_FAILED;
            }
            listed.add(new QuorumAvailability.ListedRole(name, role));
        }
        return calibration(decisionKind, declaration, listed);
    }

    @Override
    public AdjudicationUnit.Calibration calibration(String decisionKind, DecisionDeclaration.Quorum declaration,
            List<QuorumAvailability.ListedRole> listedRoles) {
        Objects.requireNonNull(decisionKind, "decisionKind");
        Objects.requireNonNull(declaration, "declaration");
        Objects.requireNonNull(listedRoles, "listedRoles");
        var built = QuorumCalibrationRun.declaration(decisionKind, declaration, listedRoles);
        if (built.isEmpty()) {
            return AdjudicationUnit.Calibration.CALIBRATION_FAILED;
        }
        var kind = DecisionKind.fromWireName(decisionKind);
        if (kind.isEmpty()) {
            return AdjudicationUnit.Calibration.CALIBRATION_FAILED;
        }
        var digest = DeclarationDigest.of(kind.get(), built.get().roles(), declaration.score());
        DecisionCalibrationRecord calibration;
        try {
            calibration = records.lookup(digest).orElse(null);
        } catch (StoreRefusal | UncheckedIOException _) {
            return AdjudicationUnit.Calibration.CALIBRATION_FAILED;
        }
        var level = maxFalseAutoPercent.getAsInt();
        var verdict = QuorumCalibrationValidity.check(calibration, digest, corpusRevision, level);
        if (!verdict.valid()) {
            return AdjudicationUnit.Calibration.CALIBRATION_FAILED;
        }
        try {
            var figure = LiveCorrections.check(logs, digest,
                    Objects.requireNonNull(calibration, "record").gradedAt(), level);
            if (figure.incomplete()) {
                return AdjudicationUnit.Calibration.CALIBRATION_FAILED;
            }
            return figure.demoted() ? AdjudicationUnit.Calibration.LIVE_CORRECTIONS
                    : AdjudicationUnit.Calibration.CALIBRATED;
        } catch (UncheckedIOException _) {
            return AdjudicationUnit.Calibration.CALIBRATION_FAILED;
        }
    }
}
