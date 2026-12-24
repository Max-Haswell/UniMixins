package io.github.legacymoddingmc.unimixins.common.sanitycheck;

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
}
