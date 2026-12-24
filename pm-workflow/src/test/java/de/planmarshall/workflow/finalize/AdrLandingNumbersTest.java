/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.finalize.AdrLandingNumbers.BaseNumber;
import de.planmarshall.workflow.finalize.AdrLandingNumbers.Confirmation;
import de.planmarshall.workflow.finalize.AdrLandingNumbers.NewAdr;
import de.planmarshall.workflow.finalize.AdrLandingNumbers.PlanFile;
import de.planmarshall.workflow.finalize.AdrLandingNumbers.Renumbered;
import de.planmarshall.workflow.finalize.AdrLandingNumbers.RewrittenFile;
import de.planmarshall.workflow.finalize.AdrLandingNumbers.UnresolvedReference;

/**
 * The ADR number confirmation at landing (Phase Workflows § ADR Number at Landing): a free number kept, an updated
 * ADR keeping its number, a clash renumbered with its references, two new ADRs clashing with the base and with each
 * other, and an unresolved prose reference listed without blocking.
 */
@EnableGeneratorController
@DisplayName("ADR number at landing")
class AdrLandingNumbersTest {

    private static String directory() {
        return "pm-core/doc/adr/" + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    private static String slug() {
        return Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT);
    }

    private static String baseCommit() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    private static RewrittenFile rewritten(Confirmation confirmation, String pathBefore) {
        return confirmation.rewrittenFiles().stream().filter(file -> file.pathBefore().equals(pathBefore))
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("a free number is kept unchanged")
    void freeNumberKept() {
        var dir = directory();
        var slug = slug();
        var path = dir + "/005-" + slug + ".adoc";
        var title = "= ADR 005: The decision";
        var docPath = "pm-core/doc/developer/guide.adoc";
        var doc = "See link:../adr/005-" + slug + ".adoc[ADR 005].";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(path, 5)),
                List.of(new BaseNumber(dir, 3, baseCommit())),
                List.of(new PlanFile(path, null, title), new PlanFile(docPath, null, doc)));

        assertAll("Free number",
                () -> assertTrue(confirmation.adrRenumbered().isEmpty(), "no ADR should be renumbered"),
                () -> assertEquals(title, rewritten(confirmation, path).text(),
                        "the title should keep its number"),
                () -> assertEquals(doc, rewritten(confirmation, docPath).text(),
                        "the reference should stay unchanged"),
                () -> assertTrue(confirmation.unresolvedReferences().isEmpty(),
                        "no reference should be unresolved"));
    }

    @Test
    @DisplayName("an ADR updated rather than added keeps its number")
    void updatedAdrKeepsNumber() {
        var dir = directory();
        var path = dir + "/003-" + slug() + ".adoc";
        var title = "= ADR 003: The updated decision";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(),
                List.of(new BaseNumber(dir, 3, baseCommit())),
                List.of(new PlanFile(path, 3, title)));

        assertAll("Updated ADR",
                () -> assertTrue(confirmation.adrRenumbered().isEmpty(),
                        "an updated ADR should never be renumbered"),
                () -> assertEquals(path, rewritten(confirmation, path).pathAfter(),
                        "the updated ADR should keep its path"),
                () -> assertEquals(title, rewritten(confirmation, path).text(),
                        "the updated ADR should keep its title"));
    }

    @Test
    @DisplayName("a clash is renumbered and its title and references are rewritten")
    void clashRenumberedWithReferences() {
        var dir = directory();
        var dirName = dir.substring(dir.lastIndexOf('/') + 1);
        var slug = slug();
        var path = dir + "/005-" + slug + ".adoc";
        var docPath = "pm-core/doc/developer/guide.adoc";
        var name = "005-" + slug + ".adoc";
        var newName = "006-" + slug + ".adoc";
        var base = baseCommit();
        var doc = "See link:../adr/" + dirName + "/" + name + "[ADR 005] and ADR-005.";
        var expectedDoc = "See link:../adr/" + dirName + "/" + newName + "[ADR 006] and ADR-006.";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(path, 5)),
                List.of(new BaseNumber(dir, 5, base)),
                List.of(new PlanFile(path, null, "= ADR 005: The decision\nBody."),
                        new PlanFile(docPath, null, doc)));

        Renumbered renumbering = confirmation.adrRenumbered().getFirst();
        assertAll("Clash renumbered",
                () -> assertEquals(path, renumbering.pathBefore(), "the renumbering names the old path"),
                () -> assertEquals(dir + "/" + newName, renumbering.pathAfter(), "the renumbering names the new path"),
                () -> assertEquals(5, renumbering.numberBefore(), "the old number is kept in the record"),
                () -> assertEquals(6, renumbering.numberAfter(), "the next free number is assigned"),
                () -> assertEquals(base, renumbering.baseCommit(), "the base commit holding the number is named"),
                () -> assertEquals("= ADR 006: The decision\nBody.", rewritten(confirmation, path).text(),
                        "the ADR title should be rewritten to the new number"),
                () -> assertEquals(dir + "/" + newName, rewritten(confirmation, path).pathAfter(),
                        "the ADR file should be renamed to the new number"),
                () -> assertEquals(expectedDoc, rewritten(confirmation, docPath).text(),
                        "the references should be rewritten to the new number"));
    }

    @Test
    @DisplayName("two new ADRs clashing with the base and with each other get distinct numbers")
    void twoNewAdrsClashWithBaseAndEachOther() {
        var dir = directory();
        var slugA = slug();
        var slugB = slugA + "x";
        var pathA = dir + "/005-" + slugA + ".adoc";
        var pathB = dir + "/005-" + slugB + ".adoc";
        var base = baseCommit();

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(pathA, 5), new NewAdr(pathB, 5)),
                List.of(new BaseNumber(dir, 5, base), new BaseNumber(dir, 6, base)),
                List.of(new PlanFile(pathA, null, "= ADR 005: First"),
                        new PlanFile(pathB, null, "= ADR 005: Second")));

        assertAll("Two new ADRs",
                () -> assertEquals(2, confirmation.adrRenumbered().size(),
                        "both new ADRs should be renumbered"),
                () -> assertEquals(7, confirmation.adrRenumbered().get(0).numberAfter(),
                        "the first new ADR takes the next free number"),
                () -> assertEquals(8, confirmation.adrRenumbered().get(1).numberAfter(),
                        "the second new ADR avoids the first's number"),
                () -> assertTrue(confirmation.adrRenumbered().get(0).pathAfter().endsWith("/007-" + slugA + ".adoc"),
                        "the first new ADR path carries the new number"),
                () -> assertTrue(confirmation.adrRenumbered().get(1).pathAfter().endsWith("/008-" + slugB + ".adoc"),
                        "the second new ADR path carries its new number"));
    }

    @Test
    @DisplayName("a prose reference naming no ADR path is listed and never blocks")
    void unresolvedProseReferenceListed() {
        var dir = directory();
        var slug = slug();
        var path = dir + "/005-" + slug + ".adoc";
        var docPath = "pm-core/doc/developer/guide.adoc";
        var prose = "The decision in ADR 005 applies here.";
        var base = baseCommit();

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(path, 5)),
                List.of(new BaseNumber(dir, 5, base)),
                List.of(new PlanFile(path, null, "= ADR 005: The decision"),
                        new PlanFile(docPath, null, prose)));

        UnresolvedReference reference = confirmation.unresolvedReferences().getFirst();
        assertAll("Unresolved reference",
                () -> assertEquals(1, confirmation.unresolvedReferences().size(),
                        "the prose reference should be listed once"),
                () -> assertEquals(docPath, reference.file(), "the reference names its file"),
                () -> assertEquals(1, reference.line(), "the reference names its line"),
                () -> assertEquals(5, reference.number(), "the reference names the old number"),
                () -> assertEquals(prose, reference.text(), "the reference keeps the line text"),
                () -> assertEquals(prose, rewritten(confirmation, docPath).text(),
                        "the prose line should not be rewritten"),
                () -> assertEquals(2, confirmation.rewrittenFiles().size(),
                        "the confirmation should not block on the reference"));
    }

    @Test
    @DisplayName("an intent record adr_id reference to the renumbered ADR is rewritten")
    void intentRecordAdrIdRewritten() {
        var dir = directory();
        var slug = slug();
        var path = dir + "/005-" + slug + ".adoc";
        var intentPath = "pm-core/.marshall/plans/a-plan/intent.json";
        var base = baseCommit();
        var intent = "{\"decisions\":[{\"adr_id\":\"005-" + slug + "\",\"relation\":\"follows\"},"
                + "{\"adr_id\":\"005\",\"relation\":\"follows\"}]}";
        var expected = "{\"decisions\":[{\"adr_id\":\"006-" + slug + "\",\"relation\":\"follows\"},"
                + "{\"adr_id\":\"006\",\"relation\":\"follows\"}]}";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(path, 5)),
                List.of(new BaseNumber(dir, 5, base)),
                List.of(new PlanFile(path, null, "= ADR 005: The decision"),
                        new PlanFile(intentPath, null, intent)));

        assertAll("Intent record",
                () -> assertEquals(expected, rewritten(confirmation, intentPath).text(),
                        "the intent adr_id references are rewritten"),
                () -> assertTrue(confirmation.unresolvedReferences().isEmpty(),
                        "the intent references are not unresolved"));
    }

    @Test
    @DisplayName("a CRLF file keeps its line endings through the reference rewrite")
    void crlfFileKeepsLineEndings() {
        var dir = directory();
        var dirName = dir.substring(dir.lastIndexOf('/') + 1);
        var slug = slug();
        var path = dir + "/005-" + slug + ".adoc";
        var docPath = "pm-core/doc/developer/guide.adoc";
        var name = "005-" + slug + ".adoc";
        var newName = "006-" + slug + ".adoc";
        var base = baseCommit();
        var text = "Line one\r\nSee link:../adr/" + dirName + "/" + name + "[ADR 005].\r\n";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(path, 5)),
                List.of(new BaseNumber(dir, 5, base)),
                List.of(new PlanFile(path, null, "= ADR 005: The decision\r\n"),
                        new PlanFile(docPath, null, text)));

        assertAll("CRLF twin",
                () -> assertEquals("= ADR 006: The decision\r\n", rewritten(confirmation, path).text(),
                        "the CRLF title keeps its line ending"),
                () -> assertEquals("Line one\r\nSee link:../adr/" + dirName + "/" + newName + "[ADR 006].\r\n",
                        rewritten(confirmation, docPath).text(),
                        "the CRLF reference keeps its line ending"));
    }

    @Test
    @DisplayName("same stem in two directories rewrites each reference by its directory")
    void sameStemDifferentDirectories() {
        var parent = "pm-core/doc/adr/";
        var dirNameA = "a-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var dirNameB = "b-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var dirA = parent + dirNameA;
        var dirB = parent + dirNameB;
        var slug = slug();
        var pathA = dirA + "/005-" + slug + ".adoc";
        var pathB = dirB + "/005-" + slug + ".adoc";
        var docPath = "pm-core/doc/developer/guide.adoc";
        var oldName = "005-" + slug + ".adoc";
        var newNameA = "006-" + slug + ".adoc";
        var newNameB = "007-" + slug + ".adoc";
        var doc = "See link:../adr/" + dirNameA + "/" + oldName + "[ADR 005].\n"
                + "See link:../adr/" + dirNameB + "/" + oldName + "[ADR 005].\n"
                + "Both link:../adr/" + dirNameA + "/" + oldName + "[ADR 005] and link:../adr/" + dirNameB + "/"
                + oldName + "[ADR 005].";
        var expected = "See link:../adr/" + dirNameA + "/" + newNameA + "[ADR 006].\n"
                + "See link:../adr/" + dirNameB + "/" + newNameB + "[ADR 007].\n"
                + "Both link:../adr/" + dirNameA + "/" + newNameA + "[ADR 006] and link:../adr/" + dirNameB + "/"
                + newNameB + "[ADR 007].";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(pathA, 5), new NewAdr(pathB, 5)),
                List.of(new BaseNumber(dirA, 5, baseCommit()), new BaseNumber(dirB, 5, baseCommit()),
                        new BaseNumber(dirB, 6, baseCommit())),
                List.of(new PlanFile(pathA, null, "= ADR 005: First"),
                        new PlanFile(pathB, null, "= ADR 005: Second"),
                        new PlanFile(docPath, null, doc)));

        assertAll("Directory conflict",
                () -> assertEquals(expected, rewritten(confirmation, docPath).text(),
                        "each reference is rewritten by its own directory"),
                () -> assertTrue(confirmation.unresolvedReferences().isEmpty(),
                        "no reference is left unresolved"));
    }

    @Test
    @DisplayName("a numeric adr_id is unresolved when an updated ADR shares the number")
    void numericAdrIdAmbiguousWithUpdatedAdr() {
        var dirA = directory();
        var dirB = directory();
        var slug = slug();
        var pathA = dirA + "/005-" + slug + ".adoc";
        var updatedPath = dirB + "/005-existing.adoc";
        var intentPath = "pm-core/.marshall/plans/a-plan/intent.json";
        var intent = "{\"adr_id\":\"005\"}\n{\"adr_id\":\"005-" + slug + "\"}";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(pathA, 5)),
                List.of(new BaseNumber(dirA, 5, baseCommit())),
                List.of(new PlanFile(pathA, null, "= ADR 005: New"),
                        new PlanFile(updatedPath, 5, "= ADR 005: Updated"),
                        new PlanFile(intentPath, null, intent)));

        assertAll("Numeric adr_id ambiguity",
                () -> assertEquals("{\"adr_id\":\"005\"}\n{\"adr_id\":\"006-" + slug + "\"}",
                        rewritten(confirmation, intentPath).text(),
                        "numeric ambiguity unchanged, slug rewritten"),
                () -> assertEquals(1, confirmation.unresolvedReferences().size(),
                        "the ambiguous numeric reference is unresolved"),
                () -> assertEquals(5, confirmation.unresolvedReferences().getFirst().number(),
                        "the unresolved reference names the shared number"));
    }

    @Test
    @DisplayName("a qualified title and mention keep their qualifier through a renumbering")
    void qualifiedTitleAndMentionRewritten() {
        var dir = "pm-workflow/doc/adr/workflow-finalize";
        var qualifier = "workflow-finalize";
        var slug = slug();
        var path = dir + "/015-" + slug + ".adoc";
        var docPath = "pm-workflow/doc/developer/workflow-finalize.adoc";
        var doc = "See link:../adr/" + qualifier + "/015-" + slug + ".adoc[ADR " + qualifier + " 015].";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(path, 15)),
                List.of(new BaseNumber(dir, 15, baseCommit())),
                List.of(new PlanFile(path, null, "= ADR " + qualifier + " 015: The decision"),
                        new PlanFile(docPath, null, doc)));

        assertAll("Qualified ADR",
                () -> assertEquals("= ADR " + qualifier + " 016: The decision",
                        rewritten(confirmation, path).text(),
                        "the qualified title keeps its qualifier"),
                () -> assertEquals(dir + "/016-" + slug + ".adoc", rewritten(confirmation, path).pathAfter(),
                        "the file is renamed with the new number"),
                () -> assertEquals("See link:../adr/" + qualifier + "/016-" + slug + ".adoc[ADR " + qualifier
                        + " 016].", rewritten(confirmation, docPath).text(),
                        "the qualified mention keeps its qualifier"),
                () -> assertTrue(confirmation.unresolvedReferences().isEmpty(),
                        "the qualified mention is resolved through its link"));
    }

    @Test
    @DisplayName("another new ADR's free number is reserved before a clash is renumbered")
    void otherNewAdrNumberReserved() {
        var dir = directory();
        var slugA = slug();
        var slugB = slugA + "x";
        var pathA = dir + "/005-" + slugA + ".adoc";
        var pathB = dir + "/006-" + slugB + ".adoc";
        var base = baseCommit();

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(pathA, 5), new NewAdr(pathB, 6)),
                List.of(new BaseNumber(dir, 5, base)),
                List.of(new PlanFile(pathA, null, "= ADR 005: First"),
                        new PlanFile(pathB, null, "= ADR 006: Second")));

        assertAll("Reserved new number",
                () -> assertEquals(1, confirmation.adrRenumbered().size(),
                        "only the conflicting new ADR is renumbered"),
                () -> assertEquals(pathA, confirmation.adrRenumbered().getFirst().pathBefore(),
                        "the conflicting ADR is the one renumbered"),
                () -> assertEquals(7, confirmation.adrRenumbered().getFirst().numberAfter(),
                        "the conflicting ADR skips the other new ADR's number"),
                () -> assertEquals(pathB, rewritten(confirmation, pathB).pathAfter(),
                        "the free new ADR keeps its path"),
                () -> assertEquals("= ADR 006: Second", rewritten(confirmation, pathB).text(),
                        "the free new ADR keeps its title"));
    }

    @Test
    @DisplayName("each ADR label is rewritten from its own link target")
    void labelFollowsItsOwnLink() {
        var parent = "pm-core/doc/adr/";
        var dirNameA = "a-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var dirNameB = "b-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var dirA = parent + dirNameA;
        var slugNew = slug();
        var pathA = dirA + "/005-" + slugNew + ".adoc";
        var nameA = "005-" + slugNew + ".adoc";
        var newNameA = "006-" + slugNew + ".adoc";
        var nameB = "005-existing.adoc";
        var docPath = "pm-core/doc/developer/guide.adoc";
        var doc = "link:../adr/" + dirNameA + "/" + nameA + "[ADR 005] and link:../adr/" + dirNameB + "/"
                + nameB + "[ADR 005].";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(pathA, 5)),
                List.of(new BaseNumber(dirA, 5, baseCommit())),
                List.of(new PlanFile(pathA, null, "= ADR 005: New"),
                        new PlanFile(docPath, null, doc)));

        assertEquals("link:../adr/" + dirNameA + "/" + newNameA + "[ADR 006] and link:../adr/" + dirNameB
                + "/" + nameB + "[ADR 005].", rewritten(confirmation, docPath).text(),
                "each label follows its own link target");
    }

    @Test
    @DisplayName("a reference to another directory's unchanged ADR is left alone")
    void referenceToUnchangedDirectoryLeftAlone() {
        var parent = "pm-core/doc/adr/";
        var dirNameA = "a-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var dirNameB = "b-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var dirA = parent + dirNameA;
        var dirB = parent + dirNameB;
        var slug = slug();
        var pathA = dirA + "/005-" + slug + ".adoc";
        var pathB = dirB + "/005-" + slug + ".adoc";
        var oldName = "005-" + slug + ".adoc";
        var newNameA = "006-" + slug + ".adoc";
        var docPath = "pm-core/doc/developer/guide.adoc";
        var doc = "See link:../adr/" + dirNameA + "/" + oldName + "[ADR 005] and link:../adr/" + dirNameB
                + "/" + oldName + "[ADR 005].";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(pathA, 5)),
                List.of(new BaseNumber(dirA, 5, baseCommit())),
                List.of(new PlanFile(pathA, null, "= ADR 005: New"),
                        new PlanFile(pathB, 5, "= ADR 005: Updated"),
                        new PlanFile(docPath, null, doc)));

        assertAll("Unchanged directory",
                () -> assertEquals("See link:../adr/" + dirNameA + "/" + newNameA + "[ADR 006] and link:../adr/"
                        + dirNameB + "/" + oldName + "[ADR 005].", rewritten(confirmation, docPath).text(),
                        "the unchanged directory link is not rewritten"),
                () -> assertTrue(confirmation.unresolvedReferences().isEmpty(),
                        "the unchanged reference is not unresolved"));
    }

    @Test
    @DisplayName("a numeric adr_id beside a slug adr_id applies the ambiguity check on its own")
    void numericAdrIdBesideSlugAdrIdAmbiguous() {
        var dirA = directory();
        var dirB = directory();
        var slug = slug();
        var pathA = dirA + "/005-" + slug + ".adoc";
        var updatedPath = dirB + "/005-existing.adoc";
        var intentPath = "pm-core/.marshall/plans/a-plan/intent.json";
        var intent = "{\"adr_id\":\"005-" + slug + "\",\"relation\":\"follows\",\"adr_id\":\"005\"}";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(pathA, 5)),
                List.of(new BaseNumber(dirA, 5, baseCommit())),
                List.of(new PlanFile(pathA, null, "= ADR 005: New"),
                        new PlanFile(updatedPath, 5, "= ADR 005: Updated"),
                        new PlanFile(intentPath, null, intent)));

        assertAll("Same-line numeric ambiguity",
                () -> assertEquals("{\"adr_id\":\"006-" + slug + "\",\"relation\":\"follows\",\"adr_id\":\"005\"}",
                        rewritten(confirmation, intentPath).text(),
                        "the slug is rewritten while the ambiguous numeric id stays"),
                () -> assertEquals(1, confirmation.unresolvedReferences().size(),
                        "the ambiguous numeric id is listed as unresolved"));
    }

    @Test
    @DisplayName("ADR numbers keep ASCII digits under a non-Latin default locale")
    void adrNumbersUseRootLocale() {
        var previous = Locale.getDefault();
        var dir = directory();
        var dirName = dir.substring(dir.lastIndexOf('/') + 1);
        var slug = slug();
        var path = dir + "/005-" + slug + ".adoc";
        var docPath = "pm-core/doc/developer/guide.adoc";
        var doc = "See link:../adr/" + dirName + "/005-" + slug + ".adoc[ADR 005].";
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"));

            var confirmation = AdrLandingNumbers.confirm(
                    List.of(new NewAdr(path, 5)),
                    List.of(new BaseNumber(dir, 5, baseCommit())),
                    List.of(new PlanFile(path, null, "= ADR 005: The decision"),
                            new PlanFile(docPath, null, doc)));

            assertAll("Root locale",
                    () -> assertEquals(dir + "/006-" + slug + ".adoc", rewritten(confirmation, path).pathAfter(),
                            "the renamed path keeps ASCII digits"),
                    () -> assertEquals("= ADR 006: The decision", rewritten(confirmation, path).text(),
                            "the title keeps ASCII digits"),
                    () -> assertEquals("See link:../adr/" + dirName + "/006-" + slug + ".adoc[ADR 006].",
                            rewritten(confirmation, docPath).text(),
                            "the reference keeps ASCII digits"));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    @DisplayName("a clash only among the plan's new ADRs names no base commit")
    void planOnlyClashNamesNoBaseCommit() {
        var dir = directory();
        var slugA = slug();
        var slugB = slugA + "x";
        var pathA = dir + "/004-" + slugA + ".adoc";
        var pathB = dir + "/004-" + slugB + ".adoc";

        var confirmation = AdrLandingNumbers.confirm(
                List.of(new NewAdr(pathA, 4), new NewAdr(pathB, 4)),
                List.of(),
                List.of(new PlanFile(pathA, null, "= ADR 004: First"),
                        new PlanFile(pathB, null, "= ADR 004: Second")));

        assertAll("Base commit",
                () -> assertFalse(confirmation.adrRenumbered().isEmpty(), "the clash should renumber"),
                () -> assertNull(confirmation.adrRenumbered().getFirst().baseCommit(),
                        "the base commit is null when the base holds no number"));
    }

    @Test
    @DisplayName("the shared readers give the number of an ADR file name and the title behind its numbering")
    void sharedFileNameAndTitleReaders() {
        var slug = CoreGenerators.lowerCaseWords(4, 10).next();
        var number = Generators.integers(1, 999).next();
        var title = CoreGenerators.lowerCaseWords(4, 10).next();

        // The forms NNN-<slug>.adoc and "= ADR [<qualifier> ]<number>: <title>" are the contract of the readers.
        assertAll("the shared ADR readers",
                () -> assertEquals(Optional.of(number),
                        AdrLandingNumbers.fileNumber("%03d-%s.adoc".formatted(number, slug)),
                        "an ADR file name gives its number"),
                () -> assertEquals(Optional.empty(), AdrLandingNumbers.fileNumber(slug + ".adoc"),
                        "a name without a number is no ADR file"),
                () -> assertEquals(Optional.empty(), AdrLandingNumbers.fileNumber("%03d-%s.md".formatted(number, slug)),
                        "another suffix is no ADR file"),
                () -> assertEquals(Optional.of(title),
                        AdrLandingNumbers.titleText("= ADR %03d: %s".formatted(number, title)),
                        "a title line gives the title"),
                () -> assertEquals(Optional.of(title),
                        AdrLandingNumbers.titleText("= ADR %s %03d: %s".formatted(slug, number, title)),
                        "a qualified title line gives the title"),
                () -> assertEquals(Optional.empty(), AdrLandingNumbers.titleText("= " + title),
                        "a line without the numbering gives none"));
    }
}
