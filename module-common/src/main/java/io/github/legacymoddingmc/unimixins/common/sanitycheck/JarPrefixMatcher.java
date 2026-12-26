package io.github.legacymoddingmc.unimixins.common.sanitycheck;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Locale;

/**
 * Pure (Launch-independent) helper that decides whether a jar file name matches
 * one of the given prefixes, after stripping any leading non-letter characters
 * (such as the {@code +} in {@code +unimixins-...jar}).
 *
 * <p>Kept separate from {@link SanityCheckHelper} so the matching logic can be
 * unit-tested without a running Minecraft/LaunchWrapper environment; loading
 * {@link SanityCheckHelper} triggers config loading via Launch, this class does not.
 */
public final class JarPrefixMatcher {

    private JarPrefixMatcher() {
    }

    /**
     * @param jarFileName jar file name, or a path whose last component is a jar file name
     * @param prefixes    lower-case prefixes to test
     * @return true if the jar name, with leading nonLetters stripped and lower-cased,
     *         starts with one of the prefixes
     */
    public static boolean jarNameMatchesAnyPrefix(String jarFileName, Collection<String> prefixes) {
        if (jarFileName == null || prefixes == null || prefixes.isEmpty()) {
            return false;
        }

        String name = jarFileName;
        int sep = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (sep >= 0) {
            name = name.substring(sep + 1);
        }
        // URL-derived names arrive percent-encoded ("%5Bspongemixins-..."):
        // without decoding, the leading-non-letter stripping below would
        // stop at the 'B' of "%5B" and the prefix would never match.
        name = decodePercentEscapes(name);
        name = name.toLowerCase(Locale.ROOT);

        int firstLetterIndex = -1;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c >= 'a' && c <= 'z') {
                firstLetterIndex = i;
                break;
            }
        }
        if (firstLetterIndex < 0) {
            return false;
        }

        String stripped = name.substring(firstLetterIndex);
        for (String prefix : prefixes) {
            if (prefix != null && stripped.startsWith(prefix.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Decodes {@code %XX} percent-escapes (as produced by {@link java.net.URL}
     * paths) as UTF-8. A {@code '+'} is left alone - this is a URL path, not
     * form encoding - and a {@code '%'} not followed by two hex digits is
     * kept verbatim. Strings without {@code '%'} are returned unchanged.
     */
    public static String decodePercentEscapes(String s) {
        if (s == null || s.indexOf('%') < 0) {
            return s;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(s.length());
        for (int i = 0; i < s.length();) {
            int cp = s.codePointAt(i);
            if (cp == '%' && i + 2 < s.length()) {
                int hi = Character.digit(s.charAt(i + 1), 16);
                int lo = Character.digit(s.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    bytes.write((hi << 4) | lo);
                    i += 3;
                    continue;
                }
            }
            byte[] encoded = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8);
            bytes.write(encoded, 0, encoded.length);
            i += Character.charCount(cp);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }
}
