/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.icon;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The sanitising accept step of a candidate harness icon: every refusal the specification names, and the allow-list the
 * sanitised SVG keeps.
 *
 * <p>
 * The candidates are built byte by byte, because each is the wire format the sanitiser must judge: a minimal SVG
 * document, an attack string with the element or attribute it carries, and a minimal PNG with its chunks. The harness
 * id of the store test and the media types are generated or taken from the contract.
 */
@EnableGeneratorController
@DisplayName("Icon sanitiser")
class IconSanitiserTest {

    private static final String SVG_OPEN = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 16 16\">";
    private static final String SVG_CLOSE = "</svg>";
    private static final String SAFE_PATH = "<path d=\"M0 0h16v16H0z\" fill=\"#336699\"/>";
    private static final String XML_DECLARATION = "<?xml version=\"1.0\"?>";
    private static final String XML_DECLARATION_UTF_16 = "<?xml version=\"1.0\" encoding=\"UTF-16\"?>";
    private static final String XML_DECLARATION_UTF_32 = "<?xml version=\"1.0\" encoding=\"UTF-32\"?>";

    @Test
    @DisplayName("keeps an allow-listed SVG and its allow-listed attributes")
    void keepsAllowListedSvg() {
        var sanitised = IconSanitiser.accept(svg(SAFE_PATH));

        assertEquals(IconMediaType.SVG, sanitised.mediaType(), "the bytes are read as an SVG");
        var text = new String(sanitised.content(), StandardCharsets.UTF_8);
        assertTrue(text.contains("<path"), "the allow-listed path element is kept");
        assertTrue(text.contains("fill=\"#336699\""), "the allow-listed fill attribute is kept");
        assertFalse(text.contains("script"), "no script element survives the filter");
    }

    @Test
    @DisplayName("drops an attribute outside the allow-list")
    void dropsUnknownAttribute() {
        var sanitised = IconSanitiser.accept(svg("<rect width=\"4\" height=\"4\" made-up=\"x\"/>"));

        var text = new String(sanitised.content(), StandardCharsets.UTF_8);
        assertTrue(text.contains("width=\"4\""), "the allow-listed width is kept");
        assertFalse(text.contains("made-up"), "the undeclared attribute is dropped");
    }

    @Test
    @DisplayName("refuses a candidate larger than the compiled bound")
    void refusesTooLarge() {
        var candidate = new byte[IconSanitiser.MAX_BYTES + 1];
        Arrays.fill(candidate, (byte) ' ');

        assertRefused(IconRefusal.TOO_LARGE, candidate, "a candidate above 256 KiB is refused");
    }

    @Test
    @DisplayName("refuses an empty candidate")
    void refusesEmptyCandidate() {
        assertRefused(IconRefusal.NOT_SVG_OR_PNG, new byte[0], "an empty candidate is no icon");
    }

    @Test
    @DisplayName("refuses bytes that are neither an SVG nor a PNG")
    void refusesForeignBytes() {
        var candidate = Generators.letterStrings(64, 64).next().getBytes(StandardCharsets.UTF_8);

        assertRefused(IconRefusal.NOT_SVG_OR_PNG, candidate, "arbitrary text is refused as an icon");
    }

    @Nested
    @DisplayName("SVG attacks")
    class SvgAttacks {

        @Test
        @DisplayName("refuses a DOCTYPE, so no entity or external DTD is reached")
        void refusesDoctype() {
            var candidate = ("<?xml version=\"1.0\"?><!DOCTYPE svg PUBLIC \"-//W3C//DTD SVG 1.1//EN\" "
                    + "\"http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd\">" + SVG_OPEN + SAFE_PATH + SVG_CLOSE)
                    .getBytes(StandardCharsets.UTF_8);

            assertRefused(IconRefusal.SVG_DOCTYPE, candidate, "a document with a DOCTYPE is refused");
        }

        @Test
        @DisplayName("refuses a DOCTYPE in a UTF-16 little-endian document")
        void refusesUtf16LittleEndianDoctype() {
            var candidate = utf16(StandardCharsets.UTF_16LE, "<!DOCTYPE svg>" + SVG_OPEN + SAFE_PATH + SVG_CLOSE);

            assertRefused(IconRefusal.SVG_DOCTYPE, candidate,
                    "a UTF-16LE DOCTYPE is not hidden by the interleaved nulls");
        }

        @Test
        @DisplayName("refuses a DOCTYPE in a UTF-16 big-endian document")
        void refusesUtf16BigEndianDoctype() {
            var candidate = utf16(StandardCharsets.UTF_16BE, "<!DOCTYPE svg>" + SVG_OPEN + SAFE_PATH + SVG_CLOSE);

            assertRefused(IconRefusal.SVG_DOCTYPE, candidate,
                    "a UTF-16BE DOCTYPE is not hidden by the interleaved nulls");
        }

        @Test
        @DisplayName("keeps a UTF-16 document that declares no DOCTYPE")
        void keepsUtf16WithoutDoctype() {
            var candidate = utf16(StandardCharsets.UTF_16LE, SVG_OPEN + SAFE_PATH + SVG_CLOSE);

            var sanitised = IconSanitiser.accept(candidate);

            assertEquals(IconMediaType.SVG, sanitised.mediaType(),
                    "a UTF-16 document without a DOCTYPE is kept");
        }

        @Test
        @DisplayName("refuses a candidate that starts with a byte at or above 0x80")
        void refusesHighByteLead() {
            var svg = SVG_OPEN.getBytes(StandardCharsets.UTF_8);
            var candidate = new byte[svg.length + 1];
            candidate[0] = (byte) 0x80;
            System.arraycopy(svg, 0, candidate, 1, svg.length);

            assertRefused(IconRefusal.NOT_SVG_OR_PNG, candidate,
                    "a high leading byte is not skipped as whitespace");
        }

        @Test
        @DisplayName("refuses an undeclared entity reference without expanding it")
        void refusesEntity() {
            var candidate = ("<!DOCTYPE svg [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>" + SVG_OPEN
                    + "<desc>&xxe;</desc>" + SVG_CLOSE).getBytes(StandardCharsets.UTF_8);

            assertRefused(IconRefusal.SVG_DOCTYPE, candidate, "an entity declaration needs a DOCTYPE");
        }

        @Test
        @DisplayName("refuses a script element")
        void refusesScript() {
            assertRefused(IconRefusal.SVG_SCRIPT,
                    svg("<script>alert(1)</script>"), "an SVG script element is refused");
        }

        @Test
        @DisplayName("refuses a foreignObject element")
        void refusesForeignObject() {
            assertRefused(IconRefusal.SVG_FOREIGN_OBJECT,
                    svg("<foreignObject><body/></foreignObject>"),
                    "an SVG foreignObject element is refused");
        }

        @Test
        @DisplayName("refuses a use element")
        void refusesUse() {
            assertRefused(IconRefusal.SVG_USE,
                    svg("<use href=\"#x\"/>"), "an SVG use element is refused");
        }

        @Test
        @DisplayName("refuses an image with an external reference")
        void refusesExternalImage() {
            assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                    svg("<image href=\"https://example.invalid/a.png\"/>"),
                    "an image with an external URL is refused");
        }

        @Test
        @DisplayName("refuses an image with a data reference")
        void refusesDataImage() {
            assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                    svg("<image href=\"data:image/png;base64,AAAA\"/>"),
                    "an image with a data URL is refused");
        }

        @Test
        @DisplayName("refuses an event attribute")
        void refusesEventAttribute() {
            assertRefused(IconRefusal.SVG_EVENT_ATTRIBUTE,
                    svg("<rect width=\"4\" height=\"4\" onclick=\"alert(1)\"/>"),
                    "an on* attribute is refused whatever its value");
        }

        @Test
        @DisplayName("refuses an href outside the same document")
        void refusesExternalHref() {
            assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                    svg("<path d=\"M0 0\" href=\"http://example.invalid/x\"/>"),
                    "an href that is not a document fragment is refused");
        }

        @Test
        @DisplayName("refuses a style that reaches a URL")
        void refusesStyleUrl() {
            assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                    svg("<rect width=\"4\" height=\"4\" style=\"fill:url(https://example.invalid/x)\"/>"),
                    "a style with url( is refused");
        }

        @Test
        @DisplayName("refuses a style that imports another sheet")
        void refusesStyleImport() {
            assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                    svg("<rect width=\"4\" height=\"4\" style=\"@import url(x.css)\"/>"),
                    "a style with @import is refused");
        }

        @Test
        @DisplayName("refuses an element outside the allow-list")
        void refusesUnknownElement() {
            assertRefused(IconRefusal.SVG_ELEMENT_NOT_ALLOWED,
                    svg("<animate attributeName=\"x\" to=\"9\"/>"),
                    "an element outside the allow-list is refused");
        }

        @Test
        @DisplayName("refuses a document that does not parse")
        void refusesMalformed() {
            var candidate = "<svg xmlns=\"http://www.w3.org/2000/svg\"><path".getBytes(StandardCharsets.UTF_8);

            assertRefused(IconRefusal.SVG_MALFORMED, candidate, "an unbalanced document is refused");
        }

        @Test
        @DisplayName("refuses a style that reaches an image set")
        void refusesStyleImageSet() {
            assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                    svg("<rect width=\"4\" height=\"4\" style=\"mask-image:image-set('https://example.invalid/x' 1x)\"/>"),
                    "a style with image-set( is refused");
        }

        @Test
        @DisplayName("refuses a style that escapes its way to a URL")
        void refusesEscapedStyleUrl() {
            assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                    svg("<rect width=\"4\" height=\"4\" style=\"fill:u\\72l(https://example.invalid/x)\"/>"),
                    "a CSS-escaped url( is refused");
        }

        @Test
        @DisplayName("refuses an escaped function in a presentation attribute")
        void refusesEscapedAttributeUrl() {
            assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                    svg("<path d=\"M0 0\" fill=\"u\\72l(https://example.invalid/x)\"/>"),
                    "an escaped function in an attribute is refused");
        }

        @Test
        @DisplayName("refuses a local-URL check that a lower-case expansion would shift")
        void refusesIndexShiftedUrl() {
            assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                    svg("<path d=\"M0 0\" fill=\"\u0130 url(x#a)\"/>"),
                    "a U+0130 before url( does not shift the slice");
        }

        @Test
        @DisplayName("refuses a style that reaches a source or pins a fixed overlay")
        void refusesStyleSourceAndFixed() {
            assertAll(
                    () -> assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                            svg("<rect width=\"4\" height=\"4\" style=\"src(x)\"/>"),
                            "a style with src( is refused"),
                    () -> assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                            svg("<rect width=\"4\" height=\"4\" style=\"position:fixed\"/>"),
                            "a style with position:fixed is refused"),
                    () -> assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                            svg("<rect width=\"4\" height=\"4\" style=\"position: fixed\"/>"),
                            "a style with position: fixed is refused"),
                    () -> assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                            svg("<rect width=\"4\" height=\"4\" style=\"position:&#9;fixed\"/>"),
                            "a tab before fixed is refused"),
                    () -> assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                            svg("<rect width=\"4\" height=\"4\" style=\"position:/**/fixed\"/>"),
                            "a comment before fixed is refused"),
                    () -> assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                            svg("<rect width=\"4\" height=\"4\" style=\"font-family:'/*';position:fixed\"/>"),
                            "a quoted comment marker does not hide fixed"));
        }

        @Test
        @DisplayName("refuses a BOM-less UTF-16 document with an XML declaration by its bytes alone")
        void refusesBomlessUtf16Doctype() {
            var candidate = (XML_DECLARATION_UTF_16 + "<!DOCTYPE svg>" + SVG_OPEN + SAFE_PATH + SVG_CLOSE)
                    .getBytes(StandardCharsets.UTF_16LE);

            var refusal = assertThrows(IconRefusal.class, () -> IconSanitiser.accept(candidate),
                    "the scan refuses what it cannot decode");

            assertEquals(IconRefusal.NOT_SVG_OR_PNG, refusal.code(),
                    "the refusal names icon_not_svg_or_png");
        }

        /**
         * The leading bytes are the wire forms the scan must judge: the UTF-32 byte order marks and the encodings whose
         * first four bytes hold a NUL without a mark; the document behind them declares a DOCTYPE the scan cannot see.
         */
        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.runtime.icon.IconSanitiserTest#undecodableEncodings")
        @DisplayName("refuses an encoding the DOCTYPE scan cannot decode before the reader sees it")
        void refusesUndecodableEncoding(String encoding, byte[] candidate) {
            var refusal = assertThrows(IconRefusal.class, () -> SvgSanitiser.sanitise(candidate),
                    "an undecodable encoding is refused");

            assertEquals(IconRefusal.NOT_SVG_OR_PNG, refusal.code(), "the refusal names no SVG or PNG");
        }

        /** A CSS string ends at a line break, so the comment behind it is a comment (the CSS syntax rule). */
        @Test
        @DisplayName("ends a quoted style string at a line break, so a comment behind it cannot hide fixed")
        void endsAQuotedStringAtALineBreak() {
            assertAll(
                    () -> assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                            svg("<rect width=\"4\" height=\"4\" style=\"content:'x&#10;position:/*'*/fixed\"/>"),
                            "a newline ends the string before fixed"),
                    () -> assertRefused(IconRefusal.SVG_EXTERNAL_REFERENCE,
                            svg("<rect width=\"4\" height=\"4\" style=\"content:'x&#13;position:/*'*/fixed\"/>"),
                            "a carriage return ends the string too"));
        }

        /** U+0130 and U+0131 are the characters whose case mapping changes length or meaning; they are the contract. */
        @Test
        @DisplayName("keeps a fragment url( behind a dotted or dotless I")
        void keepsAFragmentUrlBehindATurkishI() {
            var dotted = IconSanitiser.accept(svg("<path d=\"M0 0\" fill=\"İ url(#a)\"/>"));
            var dotless = IconSanitiser.accept(svg("<path d=\"M0 0\" fill=\"ı URL(#a)\"/>"));

            assertAll(
                    () -> assertTrue(new String(dotted.content(), StandardCharsets.UTF_8).contains("url(#a)"),
                            "a fragment after U+0130 is kept"),
                    () -> assertTrue(new String(dotless.content(), StandardCharsets.UTF_8).contains("URL(#a)"),
                            "a fragment after U+0131 is kept"));
        }

        @Test
        @DisplayName("refuses a sanitised document above the serving bound")
        void refusesSanitisedOutputAboveTheBound() {
            var candidate = ("<svg xmlns=\"http://www.w3.org/2000/svg\"><title>"
                    + ">".repeat(70_000) + "</title></svg>").getBytes(StandardCharsets.UTF_8);

            assertRefused(IconRefusal.TOO_LARGE, candidate, "escaping grows an icon past the bound");
        }

        @Test
        @DisplayName("keeps one href when both namespaces carry one")
        void keepsOneHref() {
            var sanitised = IconSanitiser.accept(svg(
                    "<path xmlns:xlink=\"http://www.w3.org/1999/xlink\" href=\"#a\" xlink:href=\"#b\"/>"));

            var text = new String(sanitised.content(), StandardCharsets.UTF_8);
            assertEquals(1, count(text, "href="), "exactly one href attribute is emitted");
        }

        @Test
        @DisplayName("refuses an element in a namespace other than the SVG one")
        void refusesForeignNamespace() {
            assertRefused(IconRefusal.SVG_ELEMENT_NOT_ALLOWED,
                    svg("<x:rect xmlns:x=\"urn:x\" width=\"1\" height=\"1\"/>"),
                    "an element in a foreign namespace is refused");
        }

        @Test
        @DisplayName("refuses a document nested deeper than the bound")
        void refusesTooDeep() {
            var nested = "<g>".repeat(65) + "</g>".repeat(65);

            assertRefused(IconRefusal.SVG_TOO_DEEP, svg(nested), "a document deeper than 64 is refused");
        }

        @Test
        @DisplayName("refuses a document with more elements than the bound")
        void refusesTooComplex() {
            var many = "<rect width=\"1\" height=\"1\"/>".repeat(5000);

            assertRefused(IconRefusal.SVG_TOO_COMPLEX, svg(many), "a document over 5000 elements is refused");
        }
    }

    @Nested
    @DisplayName("PNG")
    class Png {

        @Test
        @DisplayName("keeps a PNG and strips its text chunk")
        void stripsTextChunk() {
            var candidate = PngFixtures.png(PngFixtures.chunk("tEXt", "Comment\u0000hello".getBytes(
                    StandardCharsets.UTF_8)));

            var sanitised = IconSanitiser.accept(candidate);

            assertEquals(IconMediaType.PNG, sanitised.mediaType(), "the signature decides the PNG");
            assertFalse(contains(sanitised.content(), "tEXt".getBytes(StandardCharsets.US_ASCII)),
                    "the text chunk is stripped from the stored image");
            assertTrue(contains(sanitised.content(), "IHDR".getBytes(StandardCharsets.US_ASCII)),
                    "the header chunk stays in the stored image");
        }

        @Test
        @DisplayName("refuses a PNG with a broken chunk checksum")
        void refusesBrokenCrc() {
            var candidate = PngFixtures.png();
            candidate[candidate.length - 5] = (byte) (candidate[candidate.length - 5] ^ 0xFF);

            assertRefused(IconRefusal.PNG_MALFORMED, candidate, "a chunk whose CRC differs is refused");
        }

        @Test
        @DisplayName("refuses a PNG without its end chunk")
        void refusesMissingIend() {
            var candidate = PngFixtures.pngWithoutEnd();

            assertRefused(IconRefusal.PNG_MALFORMED, candidate, "a PNG without IEND is truncated");
        }

        @Test
        @DisplayName("refuses a PNG whose first chunk is not the header")
        void refusesFirstChunk() {
            var candidate = PngFixtures.signed(PngFixtures.chunk("IDAT", new byte[4]));

            assertRefused(IconRefusal.PNG_MALFORMED, candidate, "a PNG not led by IHDR is refused");
        }

        @Test
        @DisplayName("refuses a PNG whose chunk header is truncated")
        void refusesTruncatedChunkHeader() {
            assertRefused(IconRefusal.PNG_MALFORMED, PngFixtures.truncatedChunkHeader(),
                    "a chunk header shorter than eight bytes is refused");
        }

        @Test
        @DisplayName("refuses a PNG with a chunk after its end chunk")
        void refusesTrailingChunk() {
            assertRefused(IconRefusal.PNG_MALFORMED, PngFixtures.pngWithTrailingChunk(),
                    "a chunk after IEND is refused");
        }

        @Test
        @DisplayName("refuses a PNG whose header declares no width")
        void refusesZeroWidth() {
            assertRefused(IconRefusal.PNG_MALFORMED, PngFixtures.pngWithZeroWidth(),
                    "an image of zero width is refused");
        }

        @Test
        @DisplayName("refuses a PNG whose end chunk carries data")
        void refusesEndData() {
            assertRefused(IconRefusal.PNG_MALFORMED, PngFixtures.pngWithEndData(),
                    "an IEND chunk with data is refused");
        }

        @Test
        @DisplayName("refuses a PNG whose chunk type is no name")
        void refusesBadChunkType() {
            assertRefused(IconRefusal.PNG_MALFORMED,
                    PngFixtures.png(PngFixtures.chunk("IH1R", new byte[0])),
                    "a chunk type with a digit is refused");
        }

        @Test
        @DisplayName("refuses a PNG with an unknown critical chunk")
        void refusesUnknownCriticalChunk() {
            assertRefused(IconRefusal.PNG_MALFORMED,
                    PngFixtures.png(PngFixtures.chunk("ZZZZ", new byte[0])),
                    "an unknown critical chunk is refused");
        }

        @Test
        @DisplayName("refuses a PNG that carries no image data")
        void refusesPngWithoutImageData() {
            assertRefused(IconRefusal.PNG_MALFORMED, PngFixtures.pngWithoutImageData(),
                    "a PNG without an IDAT chunk is refused");
        }

        @Test
        @DisplayName("strips the exchangeable image chunk as well as the text chunks")
        void stripsExifChunk() {
            var candidate = PngFixtures.png(PngFixtures.chunk("eXIf", "note".getBytes(StandardCharsets.UTF_8)));

            var sanitised = IconSanitiser.accept(candidate);

            assertFalse(contains(sanitised.content(), "eXIf".getBytes(StandardCharsets.US_ASCII)),
                    "the eXIf chunk is stripped from the stored image");
        }

        @Test
        @DisplayName("strips the ICC profile and suggested palette chunks")
        void stripsIccpAndSplt() {
            var candidate = PngFixtures.png(
                    PngFixtures.chunk("iCCP", "profile\u0000text".getBytes(StandardCharsets.UTF_8)),
                    PngFixtures.chunk("sPLT", "palette\u0000text".getBytes(StandardCharsets.UTF_8)));

            var sanitised = IconSanitiser.accept(candidate);

            assertAll(
                    () -> assertFalse(contains(sanitised.content(), "iCCP".getBytes(StandardCharsets.US_ASCII)),
                            "the ICC profile chunk is stripped"),
                    () -> assertFalse(contains(sanitised.content(), "sPLT".getBytes(StandardCharsets.US_ASCII)),
                            "the suggested palette chunk is stripped"));
        }

        @Test
        @DisplayName("refuses a PNG whose header claims dimensions above the pixel bound")
        void refusesHugeDimensions() {
            assertRefused(IconRefusal.PNG_MALFORMED,
                    PngFixtures.pngWithDimensions(Integer.MAX_VALUE, Integer.MAX_VALUE),
                    "an image above 4096 by 4096 pixels is refused");
        }

        @Test
        @DisplayName("accepts the pixel bound and refuses one pixel more")
        void boundsPixelsAtTheBoundary() {
            var atBound = IconSanitiser.accept(PngFixtures.pngWithDimensions(4096, 4096));

            assertAll(
                    () -> assertEquals(IconMediaType.PNG, atBound.mediaType(),
                            "the bound itself is accepted"),
                    () -> assertRefused(IconRefusal.PNG_MALFORMED,
                            PngFixtures.pngWithDimensions(4096, 4097),
                            "one pixel above the bound is refused"));
        }

        @Test
        @DisplayName("keeps a private ancillary chunk, which it does not claim to clean")
        void keepsPrivateAncillaryChunk() {
            var candidate = PngFixtures.png(PngFixtures.chunk("noTe", "free text".getBytes(StandardCharsets.UTF_8)));

            var sanitised = IconSanitiser.accept(candidate);

            assertTrue(contains(sanitised.content(), "noTe".getBytes(StandardCharsets.US_ASCII)),
                    "a private ancillary chunk is copied with the image");
        }

        @Test
        @DisplayName("refuses a PNG with a second header chunk")
        void refusesSecondHeader() {
            assertRefused(IconRefusal.PNG_MALFORMED,
                    PngFixtures.png(PngFixtures.chunk("IHDR", new byte[13])),
                    "a second IHDR chunk is refused");
        }
    }

    @Test
    @DisplayName("keeps an SVG behind a byte order mark and whitespace")
    void keepsSvgBehindABom() {
        var candidate = ("\uFEFF  " + SVG_OPEN + SAFE_PATH + SVG_CLOSE).getBytes(StandardCharsets.UTF_8);

        var sanitised = IconSanitiser.accept(candidate);

        assertEquals(IconMediaType.SVG, sanitised.mediaType(), "the mark and the whitespace are skipped");
    }

    @Test
    @DisplayName("drops a comment and a processing instruction")
    void dropsNonElementEvents() {
        var sanitised = IconSanitiser.accept(svg("<?xml-stylesheet href=\"x\"?><!-- note -->" + SAFE_PATH));

        var text = new String(sanitised.content(), StandardCharsets.UTF_8);
        assertFalse(text.contains("xml-stylesheet"), "a processing instruction is dropped");
        assertFalse(text.contains("note"), "a comment is dropped");
    }

    @Test
    @DisplayName("does not read a processing instruction as an XML declaration")
    void keepsSvgBehindXmlStylesheetNamingEncoding() {
        var candidate = ("<?xml-stylesheet href=\"x\" encoding=\"UTF-16\"?>" + SVG_OPEN + SAFE_PATH + SVG_CLOSE)
                .getBytes(StandardCharsets.UTF_8);

        var sanitised = IconSanitiser.accept(candidate);

        var text = new String(sanitised.content(), StandardCharsets.UTF_8);
        assertFalse(text.contains("xml-stylesheet"), "the processing instruction is dropped, not refused");
    }

    static Stream<Arguments> undecodableEncodings() {
        var document = XML_DECLARATION + "<!DOCTYPE svg>" + SVG_OPEN + SAFE_PATH + SVG_CLOSE;
        var utf32be = Charset.forName("UTF-32BE");
        var utf32le = Charset.forName("UTF-32LE");
        return Stream.of(
                Arguments.of("UTF-32BE with its mark", marked(new byte[]{0, 0, (byte) 0xFE, (byte) 0xFF},
                        document.getBytes(utf32be))),
                Arguments.of("UTF-32LE with its mark", marked(new byte[]{(byte) 0xFF, (byte) 0xFE, 0, 0},
                        document.getBytes(utf32le))),
                Arguments.of("UTF-32LE without a mark", document.getBytes(utf32le)),
                Arguments.of("UTF-16BE without a mark",
                        (XML_DECLARATION_UTF_16 + "<!DOCTYPE svg>" + SVG_OPEN + SAFE_PATH + SVG_CLOSE)
                                .getBytes(StandardCharsets.UTF_16BE)),
                Arguments.of("ASCII start declaring UTF-16 without a mark",
                        (XML_DECLARATION_UTF_16 + SVG_OPEN + SAFE_PATH + SVG_CLOSE)
                                .getBytes(StandardCharsets.US_ASCII)),
                Arguments.of("ASCII start declaring UTF-32 without a mark",
                        (XML_DECLARATION_UTF_32 + SVG_OPEN + SAFE_PATH + SVG_CLOSE)
                                .getBytes(StandardCharsets.US_ASCII)));
    }

    private static byte[] marked(byte[] mark, byte[] body) {
        var marked = new byte[mark.length + body.length];
        System.arraycopy(mark, 0, marked, 0, mark.length);
        System.arraycopy(body, 0, marked, mark.length, body.length);
        return marked;
    }

    private static void assertRefused(String code, byte[] candidate, String message) {
        var refusal = assertThrows(IconRefusal.class, () -> IconSanitiser.accept(candidate), message);
        assertEquals(code, refusal.code(), "the refusal names " + code);
    }

    private static byte[] svg(String body) {
        return (SVG_OPEN + body + SVG_CLOSE).getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] utf16(Charset charset, String text) {
        var body = text.getBytes(charset);
        var marked = new byte[body.length + 2];
        if (StandardCharsets.UTF_16BE.equals(charset)) {
            marked[0] = (byte) 0xFE;
            marked[1] = (byte) 0xFF;
        } else {
            marked[0] = (byte) 0xFF;
            marked[1] = (byte) 0xFE;
        }
        System.arraycopy(body, 0, marked, 2, body.length);
        return marked;
    }

    private static int count(String haystack, String needle) {
        var count = 0;
        var index = haystack.indexOf(needle);
        while (index >= 0) {
            count++;
            index = haystack.indexOf(needle, index + needle.length());
        }
        return count;
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (var start = 0; start <= haystack.length - needle.length; start++) {
            for (var offset = 0; offset < needle.length; offset++) {
                if (haystack[start + offset] != needle[offset]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }
}
