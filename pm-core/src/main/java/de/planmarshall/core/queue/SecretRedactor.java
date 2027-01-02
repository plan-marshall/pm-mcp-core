/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.queue;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.BuildLogText;

/**
 * Masks a secret-shaped value before an activity entry is written (Store Schemas § Activity Journal: every text and
 * target is masked like every job log; Job Runtime § Pipeline and Subprocesses names the component `SecretRedactor`).
 * <p>
 * The redactor is deliberately narrow, because a false positive costs a piece of the operator's evidence while a false
 * negative writes a credential to a store. It masks these shapes and leaves every other text alone:
 * <ul>
 * <li>the value of an explicit credential-shaped assignment: a password, token, secret, API key or authorization
 * header;</li>
 * <li>a bearer value, and the credential behind the scheme of an authorization header, also where it stands in quotes,
 * back quotes or the marks of a Markdown text;</li>
 * <li>a provider token shape, and the npm access token {@code npm_} followed by exactly 36 alphanumeric
 * characters;</li>
 * <li>the user-information form of a URL ({@code scheme://user:secret@host});</li>
 * <li>the value of a spaced credential flag of a closed list, whatever its case ({@code --password <value>}, quoted or
 * not; a quoted value is matched through its closing quote, spaces and line ends included, and an unclosed quote masks
 * the rest of the line);</li>
 * <li>a PEM private-key block or a PGP private-key block ({@code -----BEGIN PGP PRIVATE KEY BLOCK-----}) whose
 * {@code BEGIN} line is carried inside the text.</li>
 * </ul>
 * Each non-assignment shape is anchored to its own form — a URL needs its {@code scheme://} and {@code @}, a flag
 * needs its leading {@code --} and a following space, a key block needs its {@code BEGIN} marker — so prose cannot
 * match. A hash, a commit id, a path and a prose sentence that merely contains the word {@code token} or
 * {@code PRIVATE KEY} are not secrets and stay readable.
 * <p>
 * The label, separator, URL and credential-flag patterns are Unicode-aware: their {@code \s}, {@code \S}, {@code \w} and
 * {@code \b} match their Unicode forms, so a no-break space cannot separate a label from its value, and a quoted
 * assignment value runs to its closing quote. The provider-token and npm-token shapes stay ASCII, as the wire formats
 * they encode are. The soft hyphen, the zero-width space, the word joiner and the byte-order mark are removed before the
 * shapes are matched, so one of them cannot split a label; none of them is visible, so removing one costs no evidence.
 * The zero-width joiners and the bidi controls stay in the text, because they carry meaning in Persian, Indic and
 * right-to-left text and in emoji sequences.
 * <p>
 * An escaped form reads the JSON object embedded as a JSON string ({@code {\"password\":\"secret\"}}): the escaped
 * opening quote is taken with the separator and the rest of the line is masked.
 * <p>
 * The replacement keeps the label so the reader knows what was removed: {@code "Authorization: Bearer …"} becomes
 * {@code "Authorization: Bearer [redacted]"}, {@code "https://user:secret@host"} keeps its scheme and user, and a key
 * block is masked whole (an unclosed block masks from its {@code BEGIN} line to the end of the text). A masked value
 * that spans line ends, a quoted value over several lines or a key block, keeps them behind its mask: the redactor hides
 * values and never a line, so the masked text has as many lines as the text and each stands at its place. The key-block
 * scan runs before the label passes, so a block that is itself the value of a labelled assignment
 * ({@code PRIVATE_KEY="-----BEGIN …"} or {@code secret: -----BEGIN …}) is masked whole instead of losing its
 * {@code BEGIN} marker to the label pass, which would leave the body and the {@code END} line readable.
 * <p>
 * The residue: a PEM or PGP block whose {@code BEGIN} line lies before the excerpt window, so that the text starts
 * inside the block, is not masked by {@link #redactText(String)}, because nothing in the text marks the key body as one.
 * The window is not widened to reach the marker. A windowed read that carries the block's {@code END} line can mask its
 * interior prefix through that {@code END} ({@link #redactKeyBlockTail(String)}); a window that carries neither marker
 * cannot be recognised and stays readable. Redacting redacted text uncovers nothing: a second pass changes no text, or
 * masks more of one with an unclosed quote.
 * <p>
 * On the journal path ({@link #redact(ActivityEntry)}) the terminal escape sequences are stripped before the shapes are
 * matched, so a colour code between a label and its value does not hide the value; {@link #redactText(String)} leaves
 * escape sequences to its caller.
 *
 * @since 0.1
 */
@UtilityClass
public class SecretRedactor {

    /** The text that replaces a redacted value. */
    public static final String REDACTED = "[redacted]";

    /**
     * The invisible characters removed before any shape is matched: the soft hyphen, the zero-width space, the word
     * joiner and the byte-order mark. They carry no evidence, so removing one costs nothing. The zero-width joiners
     * ({@code U+200C} and {@code U+200D}) and the bidi controls ({@code U+200E} to {@code U+200F} and {@code U+202A} to
     * {@code U+202E}) stay: they carry meaning in Persian, Indic and right-to-left text and in emoji sequences (an
     * operator decision, ADR {@code core-build/009}). The cost of keeping them: a label split by a joiner is no longer
     * matched, and a split label with a joiner is not a realistic secret shape.
     */
    private static final Pattern INVISIBLE = Pattern.compile("[\\u00AD\\u200B\\u2060\\uFEFF]");

    /** The Markdown emphasis or code mark that can stand between a label, its separator and its value. */
    private static final String MARK = "[*_`]{0,3}";

    /** The end of a label: no letter or digit goes on behind it, nor behind the underscores of an emphasis. */
    private static final String LABEL_END = "(?!_*[\\p{L}\\p{N}])";

    /** The marks and the white space between a separator and its value. */
    private static final String BEFORE_VALUE = MARK + "\\s*" + MARK;

    /**
     * The separator head every assignment form shares: an optional quoted or backslash-quoted opening and the operator,
     * each with the marks of a Markdown text ({@code **Password:** x}). An arrow is an operator only where the label or
     * the value is quoted, since {@code token => token.trim()} is a function and holds no credential.
     */
    private static final String SEPARATOR_HEAD = "(?:\\\\*[\"']" + MARK + "\\s*[:=]>?|" + MARK + "\\s*[:=](?:>(?="
            + BEFORE_VALUE + "[\"']))?)" + BEFORE_VALUE;

    /** The shared separator head with its own capturing group and an optional closing quote. */
    private static final String SEPARATOR = "(" + SEPARATOR_HEAD + "(?:\\\\?[\"'])?)";

    /** The head of every quoted assignment form: its label group closes, then the separator group opens. */
    private static final String QUOTED_ASSIGNMENT_HEAD = ")" + LABEL_END + "(" + SEPARATOR_HEAD + ")";

    /** The opening quote of a quoted value, its own capturing group. */
    private static final String OPENING_QUOTE = "([\"'])";

    /** The rest of a quoted assignment's line, its own capturing group. */
    private static final String REST_OF_LINE = "([^\\r\\n]*)";

    /** The longest name of a tool the entry admits, as the schema bounds it. */
    private static final int TOOL_NAME_BOUND = 128;

    /**
     * The anchors every assignment form shares: the case-insensitive Unicode mode and the boundary before the label.
     */
    private static final String ASSIGNMENT_PREFIX = "(?iU)(?<![a-z0-9])(";

    /**
     * What can stand between the white space behind a scheme and its credential: the marks of a Markdown text around an
     * opening quote, which backslashes may precede ({@code Bearer "x"}, {@code Bearer `x`}, {@code Bearer **x**}). Each
     * part is optional and bounded, and the credential behind it is read by its own class, so a quote that opens no
     * credential ({@code "Bearer " + token}) is none. The cost: the pattern cannot tell the closing quote of the
     * literal {@code "Bearer "} from the opening quote of a value, so an expression that follows that literal without white
     * space is masked when it has the length of a credential ({@code "Bearer "+accessToken}; with white space around
     * the operator it stays; ADR {@code core-build/009}).
     */
    private static final String CREDENTIAL_OPENER = MARK + "(?:\\\\*[\"'])?" + MARK;

    /** The scheme of an authorization header with the white space behind it and what opens its credential. */
    private static final String HEADER_SCHEME = "(?:bearer|basic|token)" + MARK + "\\s+" + CREDENTIAL_OPENER;

    /** The label of a password-shaped assignment, in the three forms the assignment lists apply. */
    private static final String LABEL_PASSWORD = "pass(?:[_-]?(?:word|wd|phrase|code|key))?";

    /** The label of a secret-shaped assignment. */
    private static final String LABEL_SECRET = "secret";

    /** The label of a token-shaped assignment. */
    private static final String LABEL_TOKEN = "token";

    /** The first word of a key-shaped label. */
    private static final String KEY_KIND = "(?:api|access|private)";

    /** The label of a key-shaped assignment, also written as two words. */
    private static final String LABEL_KEY = KEY_KIND + "[ _-]?key";

    /** The label of an auth-shaped assignment. */
    private static final String LABEL_AUTH = "auth";

    /**
     * The labels written as one lower-case word, whose last part no word boundary separates, and the one-time password.
     * The accepted cost: a line such as {@code OTP: 27.1} loses its value.
     */
    private static final String LABEL_JOINED = "(?:access|auth)token|clientsecret|otp";

    /**
     * The camelCase label suffix: a label that follows a letter only when it starts a camelCase word, behind up to four
     * words of a longer name ({@code githubAccessToken}, {@code RefreshToken}).
     */
    private static final String LABEL_CAMEL_CASE = "(?-i:[A-Z]?[a-z]++(?:[A-Z][a-z0-9]++){0,3}?(?=[A-Z]))"
            + "(?:Secret|Token|Password|Passwd|Passphrase|Passcode|Passkey|ApiKey|AccessKey|PrivateKey)";

    /** The credential labels, one entry each, shared by every assignment form so the three lists cannot drift apart. */
    private static final List<String> ASSIGNMENT_LABELS = List.of(LABEL_PASSWORD, LABEL_SECRET, LABEL_TOKEN, LABEL_KEY,
            LABEL_AUTH, LABEL_JOINED, LABEL_CAMEL_CASE);

    /**
     * The closed list of credential flags whose value is separated by whitespace instead of {@code :} or {@code =}.
     * The flag name is matched whatever its case ({@code --PASSWORD x}). The leading {@code --} anchors the shape, so
     * {@code --password-file notes.txt} is a different flag and stays readable, and a flag outside the list
     * ({@code --key value}, an operator decision) stays readable as well. The quoted forms are matched first: a quoted
     * value runs to its unescaped closing quote, also over line ends (the multi-line quoted-value pass), and a
     * quote that does not close masks the rest of its line (an escaped quote is no close, so
     * {@code --password "abc\"def} masks {@code abc\"def}); an unquoted value runs to the next whitespace and may carry a
     * comma, a {@code ;} or a quote.
     * <p>
     * The false-positive cost: the word after a listed flag is read as its value, so usage text such as
     * {@code --token <token>} masks the placeholder {@code <token>}.
     */
    private static final String CREDENTIAL_FLAG_NAMES =
            "password|passwd|passphrase|token|secret|auth-token|api-key|apikey|access-token|client-secret|otp";

    /** Refuses a credential flag as a value where a word follows it, since that word is the credential. */
    private static final String NO_FLAG = "(?!(?<![\\w-])--(?:" + CREDENTIAL_FLAG_NAMES + ")\\h++\\S)";

    /** A character of an unquoted assignment value. */
    private static final String VALUE_CHARACTER = "[^\\s\"',;]";

    /** The least length of an unquoted assignment value. */
    private static final int VALUE_MINIMUM = 4;

    /** One credential label as a whole word. */
    private static final String LABEL = "(?<![a-z0-9])(?:" + String.join("|", ASSIGNMENT_LABELS) + ")" + LABEL_END;

    /**
     * Refuses a character at which the name of another credential starts: a flag, or a label whose own value stands in
     * quotes or behind white space. An unquoted value ends before such a name. In
     * {@code Authorization: Token token="x"} the label belongs to the quoted value, which no form reads without it. A
     * name counts only before a value the forms mask, so behind white space the {@link #VALUE_MINIMUM} characters of an
     * unquoted one; without it the name is a part of the value it stands in, which no form would mask otherwise.
     */
    private static final String NO_NAME = NO_FLAG + "(?!" + LABEL + "(?:" + SEPARATOR_HEAD + "\\\\*[\"']|" + MARK
            + "(?:\\s*[:=]" + MARK + "\\s+|\\s+[:=]" + BEFORE_VALUE + ")" + VALUE_CHARACTER + "{" + VALUE_MINIMUM
            + "}))";

    private static final String VALUE = value(VALUE_CHARACTER, VALUE_MINIMUM);

    private static final Pattern AUTH_HEADER = Pattern.compile(
            ASSIGNMENT_PREFIX + "authorization)" + LABEL_END + SEPARATOR + "(" + HEADER_SCHEME + ")?" + VALUE);

    private static final Pattern BEARER = Pattern.compile(
            "(?iU)\\b(bearer" + MARK + "\\s+" + CREDENTIAL_OPENER + ")" + value("[\\w.~+/=-]", 8));

    /**
     * The credential labels as one pattern each: a label's own alternation stays small, so neither the regex nor the
     * reader has to hold a combined 30-branch expression. A label may follow a letter only when it starts a camelCase
     * word, and may be followed by a closing quote before the separator, as a JSON key is.
     */
    private static final List<Pattern> ASSIGNMENTS =
            ASSIGNMENT_LABELS.stream().map(SecretRedactor::assignment).toList();

    /** The prefixes of the provider-token shapes, shared by the token pattern and the cut-tail rule. */
    private static final String TOKEN_PREFIXES = "sk|ghp|gho|ghu|ghs|ghr|github_pat|xox[abprs]";

    /** The npm access-token prefix, shared by the token pattern and the cut-tail rule. */
    private static final String NPM_TOKEN_PREFIX = "npm_";

    private static final Pattern TOKEN_SHAPE = Pattern.compile(
            "\\b(?:" + TOKEN_PREFIXES + ")[-_][\\w-]{12,}");

    /**
     * The npm access token: {@code npm_} followed by 36 alphanumeric characters (npm Registry API documentation, "Delete
     * npm access token"; the shape introduced in 2021, whose last six characters are a Base62 CRC32 checksum). The exact
     * length is an operator decision and keeps a package name that merely starts with {@code npm_} readable. A run of 37
     * or more alphanumeric characters after {@code npm_}, a run followed by {@code _} and a run preceded by a word
     * character stay readable as well, because none of them is an npm token.
     */
    private static final Pattern NPM_ACCESS_TOKEN = Pattern.compile("\\b" + NPM_TOKEN_PREFIX + "[A-Za-z0-9]{36}\\b");

    /**
     * The user-information form of a URL: {@code scheme://user:secret@host}. The scan keeps the scheme and the user
     * readable and masks the secret, which runs from the first colon after the user to the last {@code @} of the token;
     * the host after that {@code @} stays readable when the token carries no later {@code @}. The secret is masked also
     * when
     * <ul>
     * <li>it holds a raw {@code /}, {@code ?} or {@code #} ({@code https://deploy:pa/ss@registry.example/pkg}), or a raw
     * {@code @}, which is masked with it; a percent-encoded secret stays masked as a whole;</li>
     * <li>the user holds a raw {@code @} ({@code https://me@corp.example:s3cret@host/p}): the user runs to the first
     * colon, so the secret is the part between that colon and the last {@code @} of the token;</li>
     * <li>the scheme separator is percent-encoded ({@code https%3A%2F%2Fuser:secret@host}).</li>
     * </ul>
     * The scheme starts where no scheme character precedes it. The user excludes whitespace, {@code /}, {@code ?},
     * {@code #} and {@code :}, so a query or fragment that carries a colon and an {@code @} before any user information
     * ({@code https://host/p?at=a:b@c}) stays readable. The user is optional, so the empty-user form
     * {@code https://:secret@host} (Azure DevOps, git credential helpers) is masked as well.
     * <p>
     * What stays readable, and why: the single-user form {@code https://<token>@host} has no colon and so no secret
     * part (an operator decision; the token there is a known residue), {@code scheme://host:8080/path} has no
     * {@code @}, and a path with a colon or a prose sentence has no {@code scheme://}. The false-positive costs:
     * <ul>
     * <li>a {@code host:port/path} that is followed later on the same token by a raw {@code @} is read as user
     * information, and the port and path up to that {@code @} are masked;</li>
     * <li>a credentialed URL followed later on the same token by a raw {@code @} (an {@code @scope} path segment
     * {@code https://user:secret@registry.example/@scope/pkg}, an e-mail address) masks its host and path up to that
     * last {@code @}, because the secret runs to the last {@code @} of the token.</li>
     * </ul>
     * <p>
     * The scan is linear in the text: it finds the scheme starts once, takes the user up to the next colon and looks the
     * token's last {@code @} up once per token, keeping that answer for the token a line holds, so a line such as
     * {@code x://y:x://y:…} without any {@code @} costs one pass instead of a scan back from every scheme start. The
     * plain and the percent-encoded separator are two passes in sequence, so neither carries the alternation of both.
     */
    private static final List<String> URL_SCHEME_SEPARATORS = List.of("://", "%3A%2F%2F");

    /**
     * A URL user-information head that a cut left without its closing {@code @}: the cut can fall between a URL's
     * password and its {@code @}, and the ordinary URL shape then does not match, so the secret is masked here. The
     * scheme separators are the ones {@link #URL_SCHEME_SEPARATORS} runs the scan for, so a new separator cannot miss
     * this cut-tail rule.
     */
    private static final Pattern CUT_URL_HEAD = cutUrlHead();

    /**
     * A provider-token or npm-token head that a cut left incomplete: built from the same prefixes as
     * {@link #TOKEN_SHAPE} and {@link #NPM_ACCESS_TOKEN}, so a new prefix cannot miss the cut-tail rule.
     */
    private static final Pattern CUT_TOKEN_TAIL = Pattern.compile(
            "(?iU)\\b(?:" + NPM_TOKEN_PREFIX + "[a-z0-9]*|(?:" + TOKEN_PREFIXES + ")[-_][\\w-]*)$");

    /** The shared head of a credential-flag pattern: the flag name and the horizontal whitespace after it. */
    private static final String CREDENTIAL_FLAG_HEAD =
            "(?<![\\w-])(--(?:" + CREDENTIAL_FLAG_NAMES + "))(\\h+)";

    /** A run of characters of a quoted flag value that are neither a backslash, the opening quote nor a line end. */
    private static final String QUOTED_PLAIN_RUN = "(?:(?!\\3)[^\\\\\\r\\n])*+";

    /**
     * One line of a quoted flag value as an unrolled loop: a plain run, then any number of escape pairs (a backslash and
     * the character after it, the quote included) or doubled quotes, each followed by a plain run. A doubled quote stands
     * for the quote itself and closes nothing. Every repetition is possessive, so the match neither backtracks nor
     * recurses per character.
     */
    private static final String QUOTED_LINE =
            QUOTED_PLAIN_RUN + "(?:(?:\\\\[^\\r\\n]|\\3\\3)" + QUOTED_PLAIN_RUN + ")*+";

    /** Refuses an empty value a word is glued to: {@code --token ""x""} hands on the word and no empty value. */
    private static final String NO_EMPTY_VALUE = "(?!\\3\\w)";

    /**
     * A quoted flag value up to its unescaped closing quote (group 4), or to the end of its line where its quote does
     * not close there: an escaped quote ({@code --password "abc\"def}) is no close. A value that closes on a later line was
     * masked by the multi-line quoted-value pass before.
     */
    private static final Pattern QUOTED_CREDENTIAL_FLAG = Pattern.compile(
            CREDENTIAL_FLAG_HEAD + OPENING_QUOTE + "(?:" + NO_EMPTY_VALUE + QUOTED_LINE + "(\\3)|[^\\r\\n]*)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    private static final Pattern CREDENTIAL_FLAG = Pattern.compile(
            CREDENTIAL_FLAG_HEAD + NO_FLAG + "([^\\s\"']\\S*)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    /**
     * The quoted form of a credential-shaped assignment, of every label in one pattern. The value runs through the
     * plain runs and escape pairs of {@link #QUOTED_LINE} to the same closing quote (group 4), so a value whose first word is
     * shorter than the four characters the unquoted form requires ({@code token="ab cd ef"}) is masked whole. A closing
     * quote is accepted only when whitespace, a delimiter ({@code , ; ) ] }}) or the end of the text follows it; a
     * value without such a quote is masked to the end of its line, so it cannot swallow the next label and its value
     * ({@code pass="abc token="x"} and {@code pass="abc token="!x"}).
     * <p>
     * One pass over all labels: the credential that starts first decides, and nothing inside its value is read as a
     * credential of its own. A pass per label would mask an inner value first, and with it a quote the outer value
     * depends on: {@code password="a token='x"y' b" c} would then be read by no form and keep its words.
     */
    private static final Pattern QUOTED_ASSIGNMENT = Pattern.compile(ASSIGNMENT_PREFIX
            + String.join("|", ASSIGNMENT_LABELS) + QUOTED_ASSIGNMENT_HEAD + OPENING_QUOTE + "(?:" + QUOTED_LINE
            + "(\\3)(?=" + MARK + "(?:[\\s,;)\\]}]|$))|[^\\r\\n]*)");

    /**
     * The escaped form of a credential-shaped assignment, the shape a JSON object takes when it is embedded as a JSON
     * string: the label's quotes and the value's opening quote are each preceded by a backslash
     * ({@code {\"password\":\"hunter2\"}}). The sharp forms cannot read it, because their opening quote is a bare one;
     * this form takes the backslash with the opening quote and masks the rest of the line.
     */
    private static final List<Pattern> ESCAPED_JSON_ASSIGNMENTS =
            ASSIGNMENT_LABELS.stream().map(SecretRedactor::escapedJsonAssignment).toList();

    /**
     * What opens a quoted credential value, a credential label with its separator or a credential flag, up to and
     * including the opening quote. The labels and flags are those of the forms above, so no label can be masked by one
     * form and missed by another.
     */
    private static final String QUOTED_OPENER = "(?iU)(?:" + LABEL + SEPARATOR_HEAD + "|(?<flag>(?<![\\w-])--(?:"
            + CREDENTIAL_FLAG_NAMES + ")\\h+))[\"']";

    private static final Pattern QUOTED_VALUE_OPENER = Pattern.compile(QUOTED_OPENER);

    /**
     * The names of a credential: a label with or without its separator, or the first word of a label of two, and a flag,
     * each with the white space behind it. Whether its value stands in quotes, or whether it is a name at all, is not
     * known where the text ends there. The two are read apart, since the word of a flag can be a label as well:
     * {@code --token} before a line end and a colon.
     */
    private static final List<Pattern> OPEN_NAMES = List.of(
            Pattern.compile("(?iU)(?:" + LABEL + "(?:\\\\*[\"'])?" + MARK + "\\s*(?:[:=]>?)?" + BEFORE_VALUE
                    + "|(?<![a-z0-9])" + KEY_KIND + " )"),
            Pattern.compile("(?iU)(?<![\\w-])--(?:" + CREDENTIAL_FLAG_NAMES + ")\\h+"));

    /** An authorization header whose credential is still to come: the scheme word would be taken for the value. */
    private static final Pattern OPEN_AUTH_HEADER = Pattern.compile(
            ASSIGNMENT_PREFIX + "authorization)" + LABEL_END + SEPARATOR + "(?<scheme>" + HEADER_SCHEME + ")");

    /**
     * The start of a {@code BEGIN} line up to its next dash, the text {@link #PEM_BEGIN} reads the name of a private key
     * in: as long as no dash follows, the name can still come.
     */
    private static final Pattern OPEN_PEM_BEGIN = Pattern.compile("-----BEGIN [^-]*");

    /**
     * The head of a PEM private-key block or a PGP private-key block ({@code -----BEGIN PGP PRIVATE KEY BLOCK-----}).
     * A window that starts inside a block (its {@code BEGIN} line before the window) is not masked: that is the
     * residue the class documentation names.
     */
    private static final Pattern PEM_BEGIN = Pattern.compile("-----BEGIN [^-]*PRIVATE KEY(?: BLOCK)?-----");

    /** The tail of a PEM private-key block or a PGP private-key block, the match made from a {@link #PEM_BEGIN}. */
    private static final Pattern PEM_END = Pattern.compile("-----END [^-]*PRIVATE KEY(?: BLOCK)?-----");

    private static final List<Pattern> REPLACEMENTS = List.of(TOKEN_SHAPE, NPM_ACCESS_TOKEN);

    /**
     * An unquoted value as a capturing group: a run of its characters up to the name of the next credential. The minimum
     * length keeps a short word readable, and it does not count before such a name: what stands there is the start of a
     * value that was cut. The runs are possessive, since nothing is taken back, so a long value costs no recursion.
     */
    private static String value(String character, int minimum) {
        var run = "(?:" + NO_NAME + character + ")";
        return "(" + run + "{" + minimum + ",}+|" + run + "{1," + (minimum - 1) + "}+(?!" + NO_NAME + "))";
    }

    private static Pattern assignment(String label) {
        return Pattern.compile(ASSIGNMENT_PREFIX + label + ")" + LABEL_END + SEPARATOR + NO_FLAG + VALUE);
    }

    /** One escaped-JSON assignment: the label, the separator, the escaped opening quote and the rest of its line. */
    private static Pattern escapedJsonAssignment(String label) {
        return Pattern.compile(ASSIGNMENT_PREFIX + label + QUOTED_ASSIGNMENT_HEAD + "(\\\\+[\"'])" + REST_OF_LINE);
    }

    /**
     * Masks the user-information shapes of one scheme separator in one linear left-to-right pass.
     * <p>
     * Each scheme start is visited once: the scheme is the run of scheme characters before the separator whose first
     * character is a letter, the user is the possessive run up to the next colon, and the secret is masked up to the last
     * {@code @} of the token that starts after that colon. The token's end and its last {@code @} are found in one pass
     * over that token, and the answer is kept for every scheme start of the same token, so a token without an {@code @}
     * costs one pass rather than a lookup per start.
     *
     * @param value           the text to redact
     * @param schemeSeparator {@code ://} or the percent-encoded {@code %3A%2F%2F}
     * @param mask            what stands in the place of a secret
     * @return the text with every user-information shape of that separator masked
     */
    private static String redactUrlUserInformation(String value, String schemeSeparator, UnaryOperator<String> mask) {
        var ranges = urlSecretRanges(value, schemeSeparator);
        if (ranges.isEmpty()) {
            return value;
        }
        var out = new StringBuilder(value.length());
        var copied = 0;
        for (var range : ranges) {
            out.append(value, copied, range.start())
                    .append(mask.apply(value.substring(range.start(), range.end())));
            copied = range.end();
        }
        return out.append(value, copied, value.length()).toString();
    }

    /**
     * The secret ranges of the user-information shapes of one scheme separator, in one linear left-to-right pass.
     * <p>
     * Each scheme start is visited once: the scheme is the run of scheme characters before the separator whose first
     * character is a letter, the user is the possessive run up to the next colon, and the secret is masked up to the last
     * {@code @} of the token that starts after that colon. The token's end and its last {@code @} are found in one pass
     * over that token, and the answer is kept for every scheme start of the same token, so a token without an {@code @}
     * costs one pass rather than a lookup per start.
     *
     * @param value           the text to inspect
     * @param schemeSeparator {@code ://} or the percent-encoded {@code %3A%2F%2F}
     * @return each secret range, from its first character up to the last {@code @} of its token
     */
    private static List<Span> urlSecretRanges(String value, String schemeSeparator) {
        var ranges = new ArrayList<Span>();
        var token = new UrlToken();
        var separator = indexOfSeparator(value, schemeSeparator, 0);
        while (separator >= 0) {
            var match = urlUserInformationMatch(value, separator, schemeSeparator.length(), token);
            var next = match.map(shape -> shape.lastAt() + 1).orElse(separator + 1);
            match.ifPresent(shape -> ranges.add(new Span(shape.secretStart(), shape.lastAt())));
            separator = indexOfSeparator(value, schemeSeparator, next);
        }
        return ranges;
    }

    /**
     * One user-information shape of a scheme separator, or {@code null} when the separator starts no such shape.
     *
     * @param value           the text to inspect
     * @param separator       where the scheme separator starts
     * @param separatorLength the length of the separator
     * @param token           the token cache in use for this pass
     * @return the shape's secret start and its token's last {@code @}, or empty when the separator starts no shape
     */
    private static Optional<UrlMatch> urlUserInformationMatch(String value, int separator, int separatorLength,
            UrlToken token) {
        if (schemeStart(value, separator) < 0) {
            return Optional.empty();
        }
        var userEnd = tokenUserStop(value, separator + separatorLength, token);
        if (userEnd >= value.length() || value.charAt(userEnd) != ':') {
            return Optional.empty();
        }
        var secretStart = userEnd + 1;
        var lastAt = tokenLastAt(value, secretStart, token);
        return lastAt <= secretStart ? Optional.empty() : Optional.of(new UrlMatch(secretStart, lastAt));
    }

    /** The start of the scheme before a separator, or {@code -1} when no letter starts one there. */
    private static int schemeStart(String value, int separator) {
        var start = separator;
        while (start > 0 && isSchemeCharacter(value.charAt(start - 1))) {
            start--;
        }
        return start < separator && isSchemeStart(value.charAt(start)) ? start : -1;
    }

    /**
     * One masked user-information shape.
     *
     * @param secretStart where the secret starts, just after the user's colon
     * @param lastAt      the index of the token's last {@code @}
     */
    private record UrlMatch(int secretStart, int lastAt) {
    }

    /**
     * The token a pass last measured — its end, its last {@code @} and the first user delimiter — so a later scheme
     * start of the same token reads the answers instead of scanning the token again.
     */
    private static final class UrlToken {

        private int end = -1;
        private int lastAt = -1;
        private int userStop = -1;
    }

    /** The index of the token's last {@code @}, measured once per token. */
    private static int tokenLastAt(String value, int secretStart, UrlToken token) {
        if (token.end < 0 || secretStart >= token.end) {
            token.end = secretStart;
            token.lastAt = -1;
            while (token.end < value.length() && !isWhiteSpace(value.charAt(token.end))) {
                if (value.charAt(token.end) == '@') {
                    token.lastAt = token.end;
                }
                token.end++;
            }
        }
        return token.lastAt;
    }

    /** The first user delimiter at or after {@code from}, measured once per token. */
    private static int tokenUserStop(String value, int from, UrlToken token) {
        if (token.userStop < from) {
            var position = from;
            while (position < value.length() && !isUrlUserStop(value.charAt(position))) {
                position++;
            }
            token.userStop = position;
        }
        return token.userStop;
    }

    /** The next occurrence of a scheme separator, compared case-insensitively (the encoded form carries letters). */
    private static int indexOfSeparator(String value, String separator, int from) {
        for (var index = from; index <= value.length() - separator.length(); index++) {
            if (value.regionMatches(true, index, separator, 0, separator.length())) {
                return index;
            }
        }
        return -1;
    }

    /** Whether the character can be part of a URL scheme ({@code [a-z0-9+.-]}, its case-insensitive form). */
    private static boolean isSchemeCharacter(char value) {
        return isSchemeStart(value) || value >= '0' && value <= '9' || value == '+' || value == '.' || value == '-';
    }

    /** Whether the character can start a URL scheme ({@code [a-z]}, its case-insensitive form). */
    private static boolean isSchemeStart(char value) {
        return value >= 'a' && value <= 'z' || value >= 'A' && value <= 'Z';
    }

    /** Whether the character ends the user part of a URL's user information ({@code [\s/?#:]}). */
    private static boolean isUrlUserStop(char value) {
        return isWhiteSpace(value) || value == '/' || value == '?' || value == '#' || value == ':';
    }

    /**
     * Whether the character is whitespace in the Unicode form the shapes' {@code \s} matches. The set is read from the
     * matching engine once, so a Unicode update reaches this scan with the patterns instead of leaving a hand-kept list
     * behind. It is the {@code White_Space} property, which is wider than {@link Character#isWhitespace(char)}: the
     * no-break space ({@code U+00A0}) is whitespace for the shapes and for this scan alike.
     */
    private static final BitSet WHITE_SPACE = whiteSpace();

    private static BitSet whiteSpace() {
        var matcher = Pattern.compile("\\s", Pattern.UNICODE_CHARACTER_CLASS).matcher("");
        var set = new BitSet();
        for (var code = 0; code <= Character.MAX_VALUE; code++) {
            set.set(code, matcher.reset(String.valueOf((char) code)).matches());
        }
        return set;
    }

    /**
     * @param value the character to check
     * @return whether the character is whitespace in the Unicode form the redactor's patterns match
     */
    public static boolean isWhiteSpace(char value) {
        return WHITE_SPACE.get(value);
    }

    /**
     * @param value a text or a target about to be written
     * @return the value with every secret-shaped part replaced by {@link #REDACTED}; empty when {@code value} is
     *         {@code null}
     */
    public static Optional<String> redactText(@Nullable String value) {
        if (value == null) {
            return Optional.empty();
        }
        if (value.isEmpty()) {
            return Optional.of(value);
        }
        var normalized = INVISIBLE.matcher(value).replaceAll("");
        return Optional.of(redact(normalized, false).renderText());
    }

    /**
     * Runs the masking passes over one normalized text and answers their spans over that text. The key-block scan runs
     * first: a block whose BEGIN marker is the value of a labelled assignment would otherwise lose that marker to the
     * label pass, and the body and END line would stay readable.
     */
    private static Redaction redact(String normalized, boolean open) {
        return redact(normalized, keyBlockRanges(normalized, open));
    }

    private static Redaction redact(String normalized, List<Span> keyBlocks) {
        var redaction = new Redaction(normalized);
        if (!keyBlocks.isEmpty()) {
            redaction.applyEdits(keyBlocks.stream().map(range -> new Edit(range.start(), range.end())).toList(), true);
        }
        applyMaskingPasses(redaction);
        return redaction;
    }

    /**
     * Runs the credential-shape passes after the key-block scan, in the order the shapes are masked: the authorization
     * header, the bearer value, a credentialed URL before the assignment passes (an inner match must never remove the
     * {@code @} that makes the URL shape recognisable), the multi-line quoted values, the quoted assignments, the
     * escaped JSON assignments, the quoted credential flags, the unquoted assignments, the unquoted credential flags
     * last ({@code --password password: x} would otherwise lose the label of its value to the flag), and the provider
     * token shapes.
     */
    private static void applyMaskingPasses(Redaction redaction) {
        maskRegexGroup(redaction, AUTH_HEADER, 4);
        maskRegexGroup(redaction, BEARER, 2);
        for (var separator : URL_SCHEME_SEPARATORS) {
            maskUrls(redaction, separator);
        }
        maskValuesOverLines(redaction);
        maskQuotedValues(redaction, QUOTED_ASSIGNMENT);
        for (var pattern : ESCAPED_JSON_ASSIGNMENTS) {
            maskRegexGroup(redaction, pattern, 4);
        }
        maskQuotedValues(redaction, QUOTED_CREDENTIAL_FLAG);
        for (var pattern : ASSIGNMENTS) {
            maskRegexGroup(redaction, pattern, 3);
        }
        maskRegexGroup(redaction, CREDENTIAL_FLAG, 3);
        for (var pattern : REPLACEMENTS) {
            maskRegexGroup(redaction, pattern, 0);
        }
    }

    /** Masks one capturing group of a pattern, keeping every other character of the work text as it stands. */
    private static void maskRegexGroup(Redaction redaction, Pattern pattern, int group) {
        var text = redaction.text();
        var matcher = pattern.matcher(text);
        var edits = new ArrayList<Edit>();
        while (matcher.find()) {
            edits.add(new Edit(matcher.start(group), matcher.end(group)));
        }
        redaction.applyEdits(edits, false);
    }

    /** Masks the secret ranges of the user-information shapes of one scheme separator. */
    private static void maskUrls(Redaction redaction, String separator) {
        redaction.applyEdits(urlSecretRanges(redaction.text(), separator).stream()
                .map(range -> new Edit(range.start(), range.end())).toList(), false);
    }

    /** Masks every quoted credential value that closes on a later line than it opens, and every value between tripled. */
    private static void maskValuesOverLines(Redaction redaction) {
        var text = redaction.text();
        var openingQuotes = openingQuotes(text);
        var opener = QUOTED_VALUE_OPENER.matcher(text);
        var edits = new ArrayList<Edit>();
        var position = 0;
        while (opener.find(position)) {
            var value = quotedValue(text, opener, openingQuotes);
            if (value.closed() && (value.lineEnds() > 0 || value.width() > 1)) {
                edits.add(new Edit(value.open() + 1, value.close() + value.width() - 1));
            }
            position = value.next();
        }
        redaction.applyEdits(edits, true);
    }

    /** Masks the quoted values of one form in one pass, each to its closing quote or to the end of its line. */
    private static void maskQuotedValues(Redaction redaction, Pattern form) {
        var text = redaction.text();
        var openingQuotes = openingQuotes(text);
        var value = form.matcher(text);
        var edits = new ArrayList<Edit>();
        var copied = 0;
        while (value.find(copied)) {
            var close = value.start(4);
            var closed = close >= 0 && !openingQuotes.get(close);
            var from = value.end(3);
            edits.add(new Edit(from, closed ? close : lineEndFrom(text, from)));
            copied = closed ? close + 1 : lineEndFrom(text, from);
        }
        redaction.applyEdits(edits, false);
    }

    /**
     * Masks the start of a text that is still being written, as far as no continuation can change its masking: up to
     * its last whitespace, and never into a credential that is still open (a quoted value without its closing quote, a
     * label, a flag or an authorization header before its credential, a private-key block before its {@code END}). What the answer leaves
     * out may be a part of a secret and is not to be stored or shown.
     *
     * @param text the text so far, its terminal escape sequences stripped by the caller
     * @return the masked start of the text; empty while nothing of it is certain
     */
    public static String redactGrowing(String text) {
        var normalized = INVISIBLE.matcher(text).replaceAll("");
        return redactText(normalized.substring(0, stablePrefixLength(normalized))).orElseThrow();
    }

    /**
     * The stable display text of accumulated reply segments: segments are the raw pieces of one reply with a
     * boundary where a line had several text blocks (the display puts a line end there) and no boundary between lines.
     * The stable prefix is the shorter one of the separator-free view (which sees a credential or marker split over two
     * blocks) and the line-end view (which sees a label at the start of a block); the prefix is masked with both views
     * before the line-end separators are added. Incomplete ANSI escape sequences at the end are held back.
     *
     * @param segments the accumulated raw reply segments
     * @return the masked stable display text
     */
    public static String redactGrowingParts(List<String> segments) {
        if (segments.isEmpty()) {
            return "";
        }
        var joinedRaw = String.join("", segments);
        var truncated = truncateTo(segments, BuildLogText.incompleteEscapeStart(joinedRaw));
        var stripped = BuildLogText.stripAnsiParts(truncated);
        var normalized = stripped.stream().map(part -> INVISIBLE.matcher(part).replaceAll("")).toList();
        if (normalized.size() == 1) {
            return redactGrowing(normalized.getFirst());
        }
        var joined = String.join("", normalized);
        var display = String.join("\n", normalized);
        var keyBlocks = keyBlockRanges(joined, false);
        var projected = projectKeyBlockRanges(keyBlocks, normalized);
        var operations = new ArrayList<>(redact(display, projected).operations());
        operations.addAll(mapJoinedOperations(redact(joined, keyBlocks).operations(), normalized));
        var displayFilled = filledKeyBlocks(display, projected);
        var cut = Math.min(stablePrefixLength(displayFilled),
                joinedToDisplay(normalized, stablePrefixLength(joined)));
        return renderDisplayPrefix(display, unionOperations(operations), cut);
    }

    private static String filledKeyBlocks(String text, List<Span> ranges) {
        if (ranges.isEmpty()) {
            return text;
        }
        var filled = new StringBuilder(text);
        for (var range : ranges) {
            var from = Math.max(0, range.start());
            var to = Math.min(text.length(), range.end());
            if (from < to) {
                fillKeepingLineEnds(filled, text, from, to);
            }
        }
        return filled.toString();
    }

    private static List<Span> mapJoinedOperations(List<Span> operations, List<String> parts) {
        var mapping = joinedToDisplayMap(parts);
        var mapped = new ArrayList<Span>(operations.size());
        for (var operation : operations) {
            if (operation.start() == operation.end()) {
                var position = mapping[operation.start()];
                mapped.add(new Span(position, position));
            } else {
                mapped.add(new Span(mapping[operation.start()], mapping[operation.end() - 1] + 1));
            }
        }
        return mapped;
    }

    private static int[] joinedToDisplayMap(List<String> parts) {
        var length = 0;
        for (var part : parts) {
            length += part.length();
        }
        var mapping = new int[length + 1];
        var joined = 0;
        var display = 0;
        for (var partIndex = 0; partIndex < parts.size(); partIndex++) {
            var partLength = parts.get(partIndex).length();
            for (var offset = 0; offset < partLength; offset++) {
                mapping[joined + offset] = display + offset;
            }
            joined += partLength;
            display += partLength;
            if (partIndex < parts.size() - 1) {
                display++;
            }
        }
        mapping[length] = display;
        return mapping;
    }

    private static String renderDisplayPrefix(String display, List<Span> operations, int cut) {
        var out = new StringBuilder(cut);
        var copied = 0;
        for (var operation : operations) {
            if (operation.start() <= cut) {
                copied = appendDisplayOperation(out, display, operation, copied, cut);
            }
        }
        if (copied < cut) {
            out.append(display, copied, cut);
        }
        return out.toString();
    }

    private static int appendDisplayOperation(StringBuilder out, String display, Span operation, int copied, int cut) {
        if (operation.start() == operation.end()) {
            if (operation.start() > copied) {
                out.append(display, copied, operation.start());
            }
            out.append(REDACTED);
            return Math.max(copied, operation.start());
        }
        var from = Math.max(operation.start(), copied);
        var to = Math.min(operation.end(), cut);
        if (to <= from) {
            return copied;
        }
        if (from > copied) {
            out.append(display, copied, from);
        }
        appendMasked(out, display, from, to);
        return to;
    }

    private static List<Span> unionOperations(List<Span> operations) {
        var ranges = new ArrayList<Span>();
        var insertions = new TreeSet<Integer>();
        for (var operation : operations) {
            if (operation.start() < operation.end()) {
                ranges.add(operation);
            } else {
                insertions.add(operation.start());
            }
        }
        var merged = mergedRanges(ranges);
        var union = new ArrayList<>(merged);
        var rangeIndex = 0;
        for (var position : insertions) {
            rangeIndex = advanceRange(merged, rangeIndex, position);
            if (!insideRange(merged, rangeIndex, position)) {
                union.add(new Span(position, position));
            }
        }
        union.sort(Comparator.comparingInt(Span::start).thenComparingInt(Span::end));
        return union;
    }

    private static List<Span> mergedRanges(List<Span> ranges) {
        ranges.sort(Comparator.comparingInt(Span::start).thenComparingInt(Span::end));
        var merged = new ArrayList<Span>();
        for (var span : ranges) {
            if (!merged.isEmpty() && (span.start() == merged.getLast().start()
                    || span.start() < merged.getLast().end())) {
                var last = merged.removeLast();
                merged.add(new Span(last.start(), Math.max(last.end(), span.end())));
            } else {
                merged.add(span);
            }
        }
        return merged;
    }

    private static int advanceRange(List<Span> merged, int index, int position) {
        var next = index;
        while (next < merged.size() && merged.get(next).end() < position) {
            next++;
        }
        return next;
    }

    private static boolean insideRange(List<Span> merged, int index, int position) {
        return index < merged.size()
                && position > merged.get(index).start() && position < merged.get(index).end();
    }

    private static int stablePrefixLength(String normalized) {
        var end = normalized.length();
        while (end > 0 && !isWhiteSpace(normalized.charAt(end - 1))) {
            end--;
        }
        var certain = normalized.substring(0, end);
        // the last credential first: a cut before one can leave an earlier one open, and never a later one
        for (var span : openSpans(certain)) {
            if (span.start() < end && end < span.end()) {
                end = wordStart(certain, span.start());
            }
        }
        return end;
    }

    private static List<String> truncateTo(List<String> segments, int length) {
        var truncated = new ArrayList<String>();
        var remaining = length;
        for (var segment : segments) {
            if (remaining <= 0) {
                break;
            }
            var take = Math.min(segment.length(), remaining);
            truncated.add(segment.substring(0, take));
            remaining -= take;
        }
        return truncated;
    }

    private static int joinedToDisplay(List<String> parts, int index) {
        var joined = 0;
        var display = 0;
        for (var partIndex = 0; partIndex < parts.size(); partIndex++) {
            var length = parts.get(partIndex).length();
            if (index <= joined + length) {
                return display + (index - joined);
            }
            joined += length;
            display += length;
            if (partIndex < parts.size() - 1) {
                display++;
            }
        }
        return display;
    }

    /** The start of the word the index lies in: a secret can be glued to what follows it. */
    private static int wordStart(String text, int index) {
        var start = index;
        while (start > 0 && !isWhiteSpace(text.charAt(start - 1))) {
            start--;
        }
        return start;
    }

    /**
     * A credential in a text: whatever is cut behind {@code start} and before {@code end} is a part of it.
     *
     * @param start where the credential starts
     * @param end   the first index a cut leaves it whole at
     */
    private record Span(int start, int end) {
    }

    /** The credentials a cut can open, the last one first, each kind read in one pass over the text. */
    private static List<Span> openSpans(String text) {
        var spans = new ArrayList<Span>();
        addKeyBlocks(text, spans);
        // the forms before the quoted values can take a quote or a label away: what either text leaves open is open
        var filled = withoutMaskedBefore(text, spans);
        addQuotedValues(text, spans);
        addQuotedValues(filled, spans);
        var begin = OPEN_PEM_BEGIN.matcher(text);
        while (begin.find()) {
            spans.add(new Span(begin.start(), begin.end() + 1));
        }
        for (var names : OPEN_NAMES) {
            var name = names.matcher(text);
            while (name.find()) {
                spans.add(new Span(name.start(), name.end() + 1));
            }
        }
        var header = OPEN_AUTH_HEADER.matcher(text);
        while (header.find()) {
            spans.add(new Span(header.start("scheme"), header.end() + 1));
        }
        spans.sort(Comparator.comparingInt(Span::start).reversed());
        return spans;
    }

    private static void addQuotedValues(String text, List<Span> spans) {
        var openingQuotes = openingQuotes(text);
        var quoted = QUOTED_VALUE_OPENER.matcher(text);
        var position = 0;
        while (quoted.find(position)) {
            var value = quotedValue(text, quoted, openingQuotes);
            spans.add(new Span(value.open(), value.close() < 0 ? Integer.MAX_VALUE : value.close() + value.width()));
            position = value.next();
        }
    }

    /**
     * The text of the same length in which every secret {@link #redactText} masks before the quoted values is filled up:
     * a quote within one of them closes no value there, so it closes none here.
     */
    private static String withoutMaskedBefore(String text, List<Span> keyBlocks) {
        var filled = new StringBuilder(text);
        for (var block : keyBlocks) {
            var end = Math.min(block.end(), text.length());
            fillKeepingLineEnds(filled, text, block.start(), end);
        }
        var masked = filledUp(AUTH_HEADER, 4, filled.toString());
        masked = filledUp(BEARER, 2, masked);
        for (var separator : URL_SCHEME_SEPARATORS) {
            masked = redactUrlUserInformation(masked, separator, secret -> filler(secret.length()));
        }
        return masked;
    }

    /**
     * Fills a span with the last character of {@link #REDACTED} like {@link #filler}, but keeps its line ends, as
     * {@link #appendMasked} keeps them when the key block is masked: the quoted-value forms of the filled text must see
     * the same line structure as the redacted text, or a flag value closed past a masked block reads as closed (its
     * {@code lineEnds <= 1} rule) and the scan stops behind an open credential nested in it.
     */
    private static void fillKeepingLineEnds(StringBuilder filled, String text, int from, int to) {
        var last = REDACTED.charAt(REDACTED.length() - 1);
        for (var index = from; index < to; index++) {
            var character = text.charAt(index);
            filled.setCharAt(index, character == '\n' || character == '\r' ? character : last);
        }
    }

    private static String filledUp(Pattern pattern, int secret, String text) {
        return pattern.matcher(text).replaceAll(match -> Matcher.quoteReplacement(
                match.group().substring(0, match.start(secret) - match.start())
                        + filler(match.end(secret) - match.start(secret))));
    }

    /** As many of the last character of {@link #REDACTED}, so that a text behind it reads the same. */
    private static String filler(int length) {
        return REDACTED.substring(REDACTED.length() - 1).repeat(length);
    }

    private static void addKeyBlocks(String text, List<Span> spans) {
        var begin = PEM_BEGIN.matcher(text);
        var end = PEM_END.matcher(text);
        var position = 0;
        while (begin.find(position)) {
            if (!end.find(begin.end())) {
                spans.add(new Span(begin.start(), Integer.MAX_VALUE));
                return;
            }
            spans.add(new Span(begin.start(), end.end()));
            position = end.end();
        }
    }

    /**
     * Appends the mask of a part of a text: the marker, then the line ends the part holds, each as it is written
     * ({@code \n}, {@code \r} and the pair); a carriage return and a line feed that the part held apart stay apart, with
     * a mask between them. The same holds at the end of the part: where it holds a carriage return, then other
     * characters, and a line feed follows the part, a second marker stands for those characters, so the two do not read
     * as one pair. No caller starts a part at the line feed of a pair: a part starts at the text's start, at a marker's
     * first dash or behind an opening quote. A masked value therefore hides its characters and never a line: a reader
     * that counts or splits the lines of the masked text finds as many as the text had.
     *
     * @param out  where the mask is appended
     * @param text the text the part is taken from
     * @param from the first index of the part
     * @param to   the index behind the part
     */
    private static void appendMasked(StringBuilder out, String text, int from, int to) {
        out.append(REDACTED);
        for (var index = from; index < to; index++) {
            var character = text.charAt(index);
            if (character == '\n' && out.charAt(out.length() - 1) == '\r' && text.charAt(index - 1) != '\r') {
                // What stood between the two is masked: without a mask of its own they would read as one line end.
                out.append(REDACTED);
            }
            if (character == '\n' || character == '\r') {
                out.append(character);
            }
        }
        if (to > from && to < text.length() && text.charAt(to) == '\n' && text.charAt(to - 1) != '\r'
                && endsWith(out, '\r')) {
            // Masked characters stood between the carriage return and the line feed behind the part.
            out.append(REDACTED);
        }
    }

    private static boolean endsWith(StringBuilder out, char character) {
        return !out.isEmpty() && out.charAt(out.length() - 1) == character;
    }

    /** The index of the first line end at or behind the index, the length of the text where none follows. */
    private static int lineEndFrom(String text, int index) {
        var end = index;
        while (end < text.length() && text.charAt(end) != '\n' && text.charAt(end) != '\r') {
            end++;
        }
        return end;
    }

    /**
     * One quoted credential value.
     *
     * @param open     the index of the opening quote
     * @param width    the number of its opening quotes: three for a value between tripled quotes, else one
     * @param close    the index of the next unescaped quotes of the same kind and number; {@code -1} where the text
     *                 holds none
     * @param lineEnds the line ends between the two
     * @param closed   whether those quotes close the value
     */
    @Builder
    private record QuotedValue(int open, int width, int close, int lineEnds, boolean closed) {

        /** Where the search for the next opener goes on: behind the value, or right behind an opener left open. */
        private int next() {
            return closed ? close + width : open + 1;
        }
    }

    /**
     * The opening quotes of all credential values of the text, read in one pass over the whole of it: such a quote
     * closes no value before it, however far its label stands from it.
     */
    private static BitSet openingQuotes(String text) {
        var quotes = new BitSet(text.length());
        QUOTED_VALUE_OPENER.matcher(text).results().forEach(opener -> quotes.set(opener.end() - 1));
        return quotes;
    }

    private static QuotedValue quotedValue(String text, Matcher opener, BitSet openingQuotes) {
        var open = opener.end() - 1;
        var width = quotesAt(text, open, 3) == 3 ? 3 : 1;
        var close = closeOf(text, open, width);
        var lineEnds = lineEnds(text, open, close < 0 ? text.length() : close);
        var closed = close >= 0 && !openingQuotes.get(close) && (width > 1
                || opener.group("flag") != null && lineEnds <= 1 || !isWordAt(text, close + 1));
        return QuotedValue.builder().open(open).width(width).close(close).lineEnds(lineEnds).closed(closed).build();
    }

    /**
     * The index of the quotes that end the value opened at {@code open}, {@code -1} where the text holds none. An
     * escaped quote closes nothing, nor does a doubled one, which stands for the quote itself.
     */
    private static int closeOf(String text, int open, int width) {
        var index = open + width;
        while (index < text.length()) {
            if (text.charAt(index) == '\\') {
                index += 2;
            } else if (text.charAt(index) == text.charAt(open)) {
                var quotes = quotesAt(text, index, Math.max(width, 2));
                if (quotes == width) {
                    return index;
                }
                index += quotes;
            } else {
                index++;
            }
        }
        return -1;
    }

    /** The number of line ends between two indexes. */
    private static int lineEnds(String text, int from, int to) {
        return (int) IntStream.range(from, to).filter(index -> isLineEnd(text, index)).count();
    }

    /** The number of equal quotes that stand at the index one behind the other, counted up to {@code most}. */
    private static int quotesAt(String text, int index, int most) {
        var count = 1;
        while (count < most && index + count < text.length() && text.charAt(index + count) == text.charAt(index)) {
            count++;
        }
        return count;
    }

    /** Whether a line end ends at the index: a line feed, or a carriage return no line feed follows. */
    private static boolean isLineEnd(String text, int index) {
        return text.charAt(index) == '\n'
                || text.charAt(index) == '\r' && (index + 1 == text.length() || text.charAt(index + 1) != '\n');
    }

    /**
     * Whether a word goes on at the index: the quote before it opens a word of prose or the key of a JSON object. The
     * underscores of an emphasis are no word where none follows them.
     */
    private static boolean isWordAt(String text, int index) {
        var word = index;
        while (word < text.length() && text.charAt(word) == '_') {
            word++;
        }
        return word < text.length() && Character.isLetterOrDigit(text.charAt(word));
    }

    /**
     * Masks a URL user-information head that a cut left without its closing {@code @}.
     *
     * @param text the text a cut produced, its complete shapes already redacted
     * @return the text with a trailing incomplete user-information head masked
     */
    public static String redactCutUrlHead(String text) {
        return CUT_URL_HEAD.matcher(text).replaceAll("$1$2:" + Matcher.quoteReplacement(REDACTED));
    }

    /** The cut-head pattern of the scheme separators the scan runs, so a new separator cannot miss this rule. */
    private static Pattern cutUrlHead() {
        var separators = URL_SCHEME_SEPARATORS.stream().map(Pattern::quote).collect(Collectors.joining("|"));
        return Pattern.compile(
                "(?iU)(?<![a-z0-9+.-])([a-z][a-z0-9+.-]*+(?:" + separators + "))([^\\s/?#:]*+):(\\S+)$");
    }

    /**
     * Masks the interior of a key block whose {@code BEGIN} line lies before a windowed read and whose {@code END} line
     * the window carries: the window starts inside the body, so the key-block scan has no marker to find.
     * <p>
     * A window that carries neither a {@code BEGIN} nor the block's {@code END} cannot be recognised and stays readable;
     * that is the residue the class documentation names for a block that starts before the text. A text whose own
     * {@code BEGIN} precedes its {@code END} is left to the ordinary scan. The window's invisible characters are removed
     * first, so a marker split by one is still found.
     *
     * @param text a windowed read of a text, as a job-log read hands it on
     * @return the text with an interior block prefix masked behind its line ends, or the text unchanged
     */
    public static String redactKeyBlockTail(String text) {
        var normalized = INVISIBLE.matcher(text).replaceAll("");
        var end = PEM_END.matcher(normalized);
        if (!end.find()) {
            return normalized;
        }
        var begin = PEM_BEGIN.matcher(normalized);
        if (begin.find() && begin.start() <= end.start()) {
            return normalized;
        }
        var out = new StringBuilder(normalized.length());
        appendMasked(out, normalized, 0, end.end());
        return out.append(normalized, end.end(), normalized.length()).toString();
    }

    /**
     * Redacts ordered parts of one text together, so a credential shape split across two parts is masked and an ANSI
     * escape sequence split across two parts is removed, while every part keeps its own characters besides its masked
     * spans. The key-block spans are taken from the joined text starting in the given open state and projected onto
     * the parts joined with a line end; the credential shapes are found in the joined text and in that line-end view,
     * and the places each pass masked are carried along the passes and mapped back to the parts. The line-end view
     * recognizes a label at the start of a part while a shape split across two parts is still recognized in the
     * separator-free view, and a split marker keeps the text behind it because the key-block boundaries stay the
     * joined view's. A
     * text in one part is answered exactly as {@link #redactText(String)} answers the escape-stripped text when
     * {@code open} is false, and with {@code open} true it masks from the start up to the end of the key block left
     * open before it; a secret over several lines masks only its own span, and a text that holds the marker literally
     * keeps what stands before and behind it.
     *
     * @param parts the ordered raw parts of one text
     * @param open  whether a key block was open before the first part
     * @return the redacted parts in order; the same count as {@code parts}
     */
    public static List<String> redactTextParts(List<String> parts, boolean open) {
        var stripped = BuildLogText.stripAnsiParts(parts);
        var normalized = stripped.stream().map(part -> INVISIBLE.matcher(part).replaceAll("")).toList();
        if (normalized.isEmpty()) {
            return List.of();
        }
        var joined = String.join("", normalized);
        if (joined.isEmpty()) {
            return normalized;
        }
        var redaction = redact(joined, open);
        if (normalized.size() == 1) {
            return redaction.renderParts(normalized);
        }
        var separated = String.join("\n", normalized);
        var keyBlocks = projectKeyBlockRanges(keyBlockRanges(joined, open), normalized);
        var extra = mapOperations(redact(separated, keyBlocks).operations(), normalized);
        return redaction.renderParts(normalized, extra);
    }

    /**
     * Projects the key-block spans of the joined view onto the newline-separated view, part by part, so the
     * newline view never decides a key-block boundary: a marker split over two parts is read by the joined view alone
     * and the newline view only contributes credential labels at the start of a part and credentials split over lines.
     */
    private static List<Span> projectKeyBlockRanges(List<Span> keyBlocks, List<String> parts) {
        var projected = new ArrayList<Span>();
        var joined = 0;
        var separated = 0;
        var rangeIndex = 0;
        for (var partIndex = 0; partIndex < parts.size(); partIndex++) {
            var length = parts.get(partIndex).length();
            var partEnd = joined + length;
            while (rangeIndex < keyBlocks.size() && keyBlocks.get(rangeIndex).end() <= joined) {
                rangeIndex++;
            }
            var cursor = rangeIndex;
            while (cursor < keyBlocks.size() && keyBlocks.get(cursor).start() < partEnd) {
                var range = keyBlocks.get(cursor);
                var from = Math.max(range.start(), joined);
                var to = Math.min(range.end(), partEnd);
                if (from < to) {
                    projected.add(new Span(separated + from - joined, separated + to - joined));
                }
                cursor++;
            }
            joined = partEnd;
            separated += length;
            if (partIndex < parts.size() - 1) {
                separated++;
            }
        }
        return projected;
    }

    /**
     * Maps the masked places of the newline-separated view of the parts back to the joined text the parts form without
     * a separator. The places of the newline view carry the credential or key block a newline would split, while the
     * joined view carries the credential whose label or marker the parts share.
     */
    private static List<Span> mapOperations(List<Span> operations, List<String> parts) {
        var mapping = new int[separatedLength(parts) + 1];
        var separated = 0;
        var joined = 0;
        for (var partIndex = 0; partIndex < parts.size(); partIndex++) {
            if (partIndex > 0) {
                mapping[separated++] = joined;
            }
            for (var index = 0; index < parts.get(partIndex).length(); index++) {
                mapping[separated++] = joined++;
            }
        }
        mapping[separated] = joined;
        var mapped = new ArrayList<Span>(operations.size());
        for (var operation : operations) {
            mapped.add(new Span(mapping[operation.start()], mapping[operation.end()]));
        }
        return mapped;
    }

    private static int separatedLength(List<String> parts) {
        var length = 0;
        for (var part : parts) {
            length += part.length();
        }
        return length + parts.size() - 1;
    }

    /** One replacement of a masking pass: the range of the working text a mask takes the place of. */
    private record Edit(int from, int to) {
    }

    /**
     * One text masked pass by pass, each pass reporting the places it masked over the original normalized text and
     * mapping them through the working text. The mapping is linear in the text per pass, so the cost of masking grows
     * with the length of the text; a place is never recovered by comparing texts.
     */
    private static final class Redaction {

        private final String original;
        private String text;
        private int[] starts;
        private int[] ends;
        private boolean[] masked;
        private final List<Span> ranges = new ArrayList<>();
        private final NavigableSet<Integer> insertions = new TreeSet<>();

        private Redaction(String original) {
            this.original = original;
            this.text = original;
            this.starts = new int[original.length()];
            this.ends = new int[original.length()];
            this.masked = new boolean[original.length()];
            for (var index = 0; index < original.length(); index++) {
                starts[index] = index;
                ends[index] = index + 1;
            }
        }

        private String text() {
            return text;
        }

        /**
         * Replaces the edits of one pass in the working text, in one sweep, and maps each masked place back to the
         * original text. An edit that keeps line ends masks its range with {@link #appendMasked}, as the key-block and
         * multi-line quoted passes do; every other edit replaces its range with the marker alone.
         */
        private void applyEdits(List<Edit> edits, boolean keepLineEnds) {
            if (edits.isEmpty()) {
                return;
            }
            var out = new StringBuilder(text.length() + edits.size() * REDACTED.length());
            var applications = new ArrayList<AppliedEdit>(edits.size());
            var copied = 0;
            for (var edit : edits) {
                out.append(text, copied, edit.from());
                var before = out.length();
                if (keepLineEnds) {
                    appendMasked(out, text, edit.from(), edit.to());
                } else {
                    out.append(REDACTED);
                }
                applications.add(new AppliedEdit(edit, out.length(), before));
                copied = edit.to();
            }
            out.append(text, copied, text.length());
            var nextStarts = new int[out.length()];
            var nextEnds = new int[out.length()];
            var nextMasked = new boolean[out.length()];
            var oldCursor = 0;
            var newCursor = 0;
            for (var application : applications) {
                var edit = application.edit();
                copyMapping(oldCursor, edit.from(), nextStarts, nextEnds, nextMasked, newCursor);
                newCursor += edit.from() - oldCursor;
                oldCursor = edit.to();
                var span = spanOf(edit.from(), edit.to());
                register(span, includesMarker(edit.from(), edit.to()));
                var replacementLength = application.after() - application.before();
                for (var index = 0; index < replacementLength; index++) {
                    nextStarts[newCursor + index] = span.start();
                    nextEnds[newCursor + index] = span.end();
                    nextMasked[newCursor + index] = true;
                }
                newCursor += replacementLength;
            }
            copyMapping(oldCursor, text.length(), nextStarts, nextEnds, nextMasked, newCursor);
            text = out.toString();
            starts = nextStarts;
            ends = nextEnds;
            masked = nextMasked;
        }

        private void copyMapping(int from, int to, int[] nextStarts, int[] nextEnds,
                boolean[] nextMasked, int at) {
            if (from >= to) {
                return;
            }
            System.arraycopy(starts, from, nextStarts, at, to - from);
            System.arraycopy(ends, from, nextEnds, at, to - from);
            System.arraycopy(masked, from, nextMasked, at, to - from);
        }

        /** The place of the original text the range of the working text stands for. */
        private Span spanOf(int from, int to) {
            if (to > from) {
                return new Span(starts[from], ends[to - 1]);
            }
            if (from < text.length()) {
                return new Span(starts[from], starts[from]);
            }
            if (!text.isEmpty()) {
                var end = ends[text.length() - 1];
                return new Span(end, end);
            }
            return new Span(0, 0);
        }

        private boolean includesMarker(int from, int to) {
            for (var index = from; index < to; index++) {
                if (masked[index]) {
                    return true;
                }
            }
            return false;
        }

        private void register(Span span, boolean coveredMarker) {
            if (span.start() < span.end()) {
                if (coveredMarker) {
                    insertions.subSet(span.start(), true, span.end(), true).clear();
                }
                ranges.add(span);
            } else {
                insertions.add(span.start());
            }
        }

        /** Every masked place over the original text in order: an empty span is a marker with no character replaced. */
        private List<Span> operations() {
            return operations(List.of());
        }

        private List<Span> operations(List<Span> extra) {
            var all = new ArrayList<>(ranges);
            insertions.forEach(position -> all.add(new Span(position, position)));
            all.addAll(extra);
            return unionOperations(all);
        }

        /** The whole original text with every masked place replaced by its marker, keeping the line ends it held. */
        private String renderText() {
            var out = new StringBuilder(original.length());
            var copied = 0;
            for (var operation : operations()) {
                if (operation.start() > copied) {
                    out.append(original, copied, operation.start());
                }
                if (operation.start() == operation.end()) {
                    out.append(REDACTED);
                } else {
                    appendMasked(out, original, operation.start(), operation.end());
                }
                copied = operation.end();
            }
            return out.append(original, copied, original.length()).toString();
        }

        /**
         * The masked parts: every part keeps its own characters besides the places of the joined text that were masked,
         * each masked place taking the marker and the line ends it holds inside the part it touches. A marker written
         * where no character stood stands in the part that holds the place, the earlier part at a boundary.
         */
        private List<String> renderParts(List<String> parts) {
            return renderParts(parts, List.of());
        }

        private List<String> renderParts(List<String> parts, List<Span> extra) {
            var operations = operations(extra);
            var rendered = new ArrayList<String>(parts.size());
            var cursor = new OperationCursor(operations);
            var offset = 0;
            for (var part : parts) {
                rendered.add(renderPart(part, offset, cursor));
                offset += part.length();
            }
            return List.copyOf(rendered);
        }

        private static String renderPart(String part, int partStart, OperationCursor cursor) {
            var partEnd = partStart + part.length();
            var out = new StringBuilder(part.length());
            var copied = 0;
            cursor.skipBefore(partStart);
            while (cursor.hasNext() && cursor.startsBeforeOrAtEnd(partEnd)) {
                var operation = cursor.next();
                var zero = operation.start() == operation.end();
                var from = Math.max(operation.start(), partStart) - partStart;
                var to = zero ? from : Math.min(operation.end(), partEnd) - partStart;
                if (from > copied) {
                    out.append(part, copied, from);
                }
                if (zero) {
                    out.append(REDACTED);
                } else {
                    appendMasked(out, part, from, to);
                }
                copied = to;
                if (!zero && operation.end() > partEnd) {
                    cursor.previous();
                    break;
                }
            }
            if (copied < part.length()) {
                out.append(part, copied, part.length());
            }
            return out.toString();
        }

        /** The linear cursor over the ordered masked operations of the whole text. */
        private static final class OperationCursor {

            private final List<Span> operations;
            private int index;

            private OperationCursor(List<Span> operations) {
                this.operations = operations;
            }

            private boolean hasNext() {
                return index < operations.size();
            }

            private Span next() {
                return operations.get(index++);
            }

            private void previous() {
                index--;
            }

            private void skipBefore(int partStart) {
                while (hasNext()) {
                    var operation = operations.get(index);
                    var before = operation.start() == operation.end()
                            ? operation.start() < partStart
                            : operation.end() <= partStart;
                    if (!before) {
                        break;
                    }
                    index++;
                }
            }

            private boolean startsBeforeOrAtEnd(int partEnd) {
                var operation = operations.get(index);
                return operation.start() == operation.end()
                        ? operation.start() <= partEnd
                        : operation.start() < partEnd;
            }
        }

        /** One edit of a pass and where its replacement was written in the pass's output. */
        private record AppliedEdit(Edit edit, int after, int before) {
        }
    }

    /** The key-block spans of a text in one left-to-right pass, starting inside a block when {@code open}. */
    private static List<Span> keyBlockRanges(String text, boolean open) {
        var ranges = new ArrayList<Span>();
        var begin = PEM_BEGIN.matcher(text);
        var end = PEM_END.matcher(text);
        var position = 0;
        if (open) {
            if (!end.find(0)) {
                ranges.add(new Span(0, text.length()));
                return ranges;
            }
            ranges.add(new Span(0, end.end()));
            position = end.end();
        }
        while (begin.find(position)) {
            if (end.find(begin.end())) {
                ranges.add(new Span(begin.start(), end.end()));
                position = end.end();
            } else {
                ranges.add(new Span(begin.start(), text.length()));
                break;
            }
        }
        return ranges;
    }

    /**
     * Whether a key block is open behind a text. The markers are read in the order {@link #keyBlockRanges} reads them,
     * an {@code END} line only behind the {@code BEGIN} line it closes; a text that holds neither leaves the block as
     * it was before it.
     *
     * @param text the text as it was written, unmasked
     * @param open whether a key block was open before the text
     * @return whether the text that follows continues a key block
     */
    public static boolean leavesKeyBlockOpen(String text, boolean open) {
        var normalized = INVISIBLE.matcher(text).replaceAll("");
        var begin = PEM_BEGIN.matcher(normalized);
        var end = PEM_END.matcher(normalized);
        var inside = open;
        var position = 0;
        // The markers are walked as the block scan walks them: the end of a block is looked for behind its begin
        // marker, so an end marker that starts in the dashes of the begin marker closes nothing.
        while (inside ? end.find(position) : begin.find(position)) {
            position = inside ? end.end() : begin.end();
            inside = !inside;
        }
        return inside;
    }

    /**
     * Masks a provider-token or npm-token head that a cut left incomplete.
     *
     * @param text the text a cut produced, its complete shapes already redacted
     * @return the text with a trailing incomplete token masked
     */
    public static String redactCutTokenTail(String text) {
        return CUT_TOKEN_TAIL.matcher(text).replaceAll(Matcher.quoteReplacement(REDACTED));
    }

    /**
     * Redacts the parts of an activity entry that are written to the journal.
     * <p>
     * The text, the tool target, the link target and the egress destination are stripped of their terminal escape
     * sequences
     * ({@link BuildLogText#stripAnsi(String)}, the expression the unparsed-evidence excerpt uses) before they are
     * redacted, so an escape sequence that splits a label from its value ({@code ESC[1mpassword ESC[0m=value}) cannot
     * hide the value from the label patterns. The stored journal text therefore carries no escape sequence. The bound of
     * each part is applied after the redaction.
     * <p>
     * The name of the tool and the path of a changed file are masked the same way: the runtime maps both from the line
     * a worker wrote, which it reads unmasked.
     * <p>
     * The call id is the exception: it is kept as it is or left out. An id that the same treatment would change is
     * removed from the entry, because a client pairs entries by its equality.
     *
     * @param entry an activity entry as the runtime read it
     * @return the entry with its text, tool name and target, path, link target and egress destination stripped of
     *         escape sequences and redacted
     */
    public static ActivityEntry redact(ActivityEntry entry) {
        var masked = entry;
        if (entry.text() != null) {
            var redacted = cut(stripAndRedact(entry.text()), ActivityEntry.TEXT_BOUND);
            masked = masked.withText(redacted.value()).withTruncated(entry.truncated() || redacted.cut());
        }
        if (entry.tool() != null) {
            masked = masked.withTool(redactTool(entry.tool()));
        }
        if (entry.path() != null) {
            masked = masked.withPath(cutUtf16(stripAndRedact(entry.path()), ActivityEntry.PATH_BOUND).value());
        }
        if (entry.callId() != null && !entry.callId().equals(stripAndRedact(entry.callId()))) {
            // masking is not injective: two ids masked to one text would pair a result with another call
            masked = masked.withCallId(null);
        }
        if (entry.link() != null && entry.link().target() != null) {
            masked = masked.withLink(new ActivityEntry.Link(entry.link().rel(),
                    cutUtf16(stripAndRedact(entry.link().target()), 128).value()));
        }
        if (entry.egress() != null) {
            masked = masked.withEgress(new ActivityEntry.Egress(destination(entry.egress())));
        }
        return redactModels(masked);
    }

    /**
     * The tool of an entry with its name and its target masked. A harness names the tool in the line it writes, so the
     * name is text of the worker like the target; a name of which nothing readable stays is the mask itself, because an
     * entry names its tool.
     */
    private static ActivityEntry.Tool redactTool(ActivityEntry.Tool tool) {
        var name = cutUtf16(stripAndRedact(tool.name()), TOOL_NAME_BOUND).value();
        var target = tool.target() == null ? null : cutUtf16(stripAndRedact(tool.target()), 1000).value();
        return new ActivityEntry.Tool(name.isEmpty() ? REDACTED : name, target);
    }

    /**
     * Masks the two identifiers of a {@code model_differs} entry in one construction, so the entry never passes through
     * a pair the record refuses.
     */
    private static ActivityEntry redactModels(ActivityEntry entry) {
        if (entry.launchModel() == null && entry.servedModel() == null) {
            return entry;
        }
        var launch = entry.launchModel() == null ? null : modelIdentifier(entry.launchModel());
        var served = entry.servedModel() == null ? null : modelIdentifier(entry.servedModel());
        if (launch != null && launch.equals(served)) {
            // Masking is not injective: two identifiers can collapse onto one text. The journal states the one pair
            // it can state and keeps the fact of the change.
            launch = REDACTED;
            served = REDACTED;
        }
        // One construction, both identifiers: a wither would rebuild the entry while the other identifier is still
        // the raw text, and that intermediate pair can be refused.
        return entry.toBuilder().launchModel(launch).servedModel(served).build();
    }

    /** Strips the terminal escape sequences of a journal value, then redacts it. */
    private static String stripAndRedact(String value) {
        return redactText(BuildLogText.stripAnsi(value)).orElseThrow();
    }

    /**
     * The masked destination of an egress entry. Masking can shorten a value (the invisible characters are removed), so
     * a destination that drops below the record's floor is masked whole instead of being rebuilt as an invalid one: the
     * journal never refuses an entry it was handed, and a three-character value of which the visible part is shorter was
     * no {@code host:port} to begin with.
     */
    private static String destination(ActivityEntry.Egress egress) {
        var masked = cutUtf16(stripAndRedact(egress.destination()), ActivityEntry.Egress.MAX_DESTINATION).value();
        return masked.length() < ActivityEntry.Egress.MIN_DESTINATION ? REDACTED : masked;
    }

    /**
     * The masked identifier of a {@code model_differs} entry. Masking can empty a value (invisible characters removed),
     * so an identifier that drops to nothing is masked whole instead of being rebuilt as an invalid one: the journal
     * never refuses an entry it was handed.
     */
    private static String modelIdentifier(String identifier) {
        var masked = cutUtf16(stripAndRedact(identifier), ActivityEntry.MODEL_BOUND).value();
        return masked.isEmpty() ? REDACTED : masked;
    }

    /**
     * Answers whether a value is the redaction marker itself. Two model identifiers that masking collapsed onto one
     * text are written as that one pair, so {@code ActivityEntry} admits their equality only here: the journal keeps
     * the fact of the change and states that both names are unreadable, instead of refusing an entry it was handed.
     * A value that merely contains the marker is no such pair.
     *
     * @param value a value of a journal entry
     * @return whether the value is exactly the redaction marker
     */
    static boolean isRedactionOf(@Nullable String value) {
        return REDACTED.equals(value);
    }

    /**
     * Redaction can lengthen a value, so the bound of the entry is applied once more after it: a redacted value that
     * grew past its bound is cut, and the text says it was cut.
     */
    private static Cut cut(String value, int bound) {
        var length = value.codePointCount(0, value.length());
        return length <= bound ? new Cut(value, false)
                : new Cut(value.substring(0, value.offsetByCodePoints(0, bound)), true);
    }

    /** Cuts by UTF-16 units, never splitting a surrogate pair: a target's bound is its {@code length()}. */
    private static Cut cutUtf16(String value, int bound) {
        if (value.length() <= bound) {
            return new Cut(value, false);
        }
        var end = Character.isHighSurrogate(value.charAt(bound - 1)) ? bound - 1 : bound;
        return new Cut(value.substring(0, end), true);
    }

    private record Cut(String value, boolean cut) {
    }
}
