package io.github.legacymoddingmc.unimixins.compat.asm;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Was taken from <a href="https://github.com/GTNewHorizons/RetroFuturaBootstrap/pull/20">RFB</a>
 */
public class BytePatternMatcher {
    final Mode mode;
    // first byte -> matched patterns
    final byte[][][] byFirst = new byte[256][][];
    int minPatternLen = Integer.MAX_VALUE;

    // Contains-mode anchor index (see contains()): patterns bucketed by one
    // rare "anchor" byte occurring in the pattern, plus each pattern's offset
    // of that anchor byte. Null unless mode == Contains.
    final byte[][] containsPatterns;
    final int[][] containsBuckets;
    final int[] containsAnchorOffsets;

    public enum Mode {
        /** Checks if the constant pool entry contains a pattern */
        Contains,
        /** Checks if the whole constant pool entry equals a pattern */
        Equals,
        /** Checks if the constant pool entry starts with a pattern */
        StartsWith
    }

    public BytePatternMatcher(String strPattern, Mode mode) {
        this(new String[] {strPattern}, mode);
    }

    public BytePatternMatcher(String[] strPatterns, Mode mode) {
        this.mode = mode;

        final List<byte[]> patternList = new ArrayList<byte[]>();
        final int[] bucketSizes = new int[256];
        final int[] bucketIndices = new int[Math.min(strPatterns.length, 256)];
        int bucketsCount = 0;

        for (int i = 0; i < strPatterns.length; i++) {
            final byte[] pattern = strPatterns[i].getBytes(StandardCharsets.UTF_8);
            // An empty pattern has no first byte to bucket on (pattern[0]
            // would throw) and can never usefully match; skip it. With no
            // patterns at all, minPatternLen stays Integer.MAX_VALUE and
            // matches() always returns false.
            if (pattern.length == 0) {
                continue;
            }
            patternList.add(pattern);

            if (pattern.length < minPatternLen) {
                minPatternLen = pattern.length;
            }

            final int bucketIndex = pattern[0] & 0xFF;
            if (bucketSizes[bucketIndex]++ == 0) {
                bucketIndices[bucketsCount++] = bucketIndex;
            }
        }
        final byte[][] patterns = patternList.toArray(new byte[0][]);

        // Ascending sorting by length
        Arrays.sort(patterns, (a, b) -> Integer.compare(a.length, b.length));

        for (int i = 0; i < bucketsCount; i++) {
            final int bucketIndex = bucketIndices[i];
            byFirst[bucketIndex] = new byte[bucketSizes[bucketIndex]][];
            bucketSizes[bucketIndex] = 0; // reuse as write index
        }

        for (final byte[] pattern : patterns) {
            final int bucketIndex = pattern[0] & 0xFF;
            byFirst[bucketIndex][bucketSizes[bucketIndex]++] = pattern;
        }

        if (mode == Mode.Contains) {
            this.containsPatterns = patterns;
            this.containsAnchorOffsets = new int[patterns.length];
            final int[] anchorBucketSizes = new int[256];
            for (int i = 0; i < patterns.length; i++) {
                final int anchorOffset = anchorOffset(patterns[i]);
                this.containsAnchorOffsets[i] = anchorOffset;
                anchorBucketSizes[patterns[i][anchorOffset] & 0xFF]++;
            }
            final int[][] buckets = new int[256][];
            for (int b = 0; b < 256; b++) {
                if (anchorBucketSizes[b] > 0) {
                    buckets[b] = new int[anchorBucketSizes[b]];
                    anchorBucketSizes[b] = 0; // reuse as write index
                }
            }
            for (int i = 0; i < patterns.length; i++) {
                final int anchorByte = patterns[i][this.containsAnchorOffsets[i]] & 0xFF;
                buckets[anchorByte][anchorBucketSizes[anchorByte]++] = i;
            }
            this.containsBuckets = buckets;
        } else {
            this.containsPatterns = null;
            this.containsBuckets = null;
            this.containsAnchorOffsets = null;
        }
    }

    // Relative byte rarity in class-file-like data (lower = rarer = better
    // anchor): 'o' (as in "org/...") and '/' occur constantly in internal
    // names and descriptors, while letters like 'j'/'b'/'x' are far scarcer,
    // so anchoring on them means far fewer candidate positions to verify.
    private static final int[] BYTE_RARITY = buildByteRarity();

    private static int[] buildByteRarity() {
        final int[] ranks = new int[256];
        Arrays.fill(ranks, 50);
        final String rarestFirst = "zqjxkvbpygfumwcldrhsnioate";
        for (int i = 0; i < rarestFirst.length(); i++) {
            ranks[rarestFirst.charAt(i)] = i + 1;
        }
        ranks['/'] = 30;
        ranks['_'] = 35;
        ranks['$'] = 3;
        ranks['.'] = 5;
        ranks['('] = 38;
        ranks[')'] = 38;
        ranks[';'] = 38;
        ranks['['] = 38;
        ranks['-'] = 30;
        for (int i = 128; i < 256; i++) {
            ranks[i] = 1;
        }
        return ranks;
    }

    private static int anchorOffset(byte[] pattern) {
        int best = 0;
        int bestRank = Integer.MAX_VALUE;
        for (int i = 0; i < pattern.length; i++) {
            final int rank = BYTE_RARITY[pattern[i] & 0xFF];
            if (rank < bestRank) {
                bestRank = rank;
                best = i;
            }
        }
        return best;
    }

    public boolean matches(byte[] bytes, int start, int len) {
        if (len < minPatternLen) {
            return false;
        }

        switch (mode) {
            case Contains:
                return contains(bytes, start, len);
            case Equals:
                return equals(bytes, start, len);
            case StartsWith:
                return startsWith(bytes, start, len);
        }

        return false;
    }

    private boolean contains(byte[] bytes, int start, int len) {
        // Anchor scan: only positions where a pattern's rare anchor byte
        // occurs can start a match (at pos - anchorOffset), and each such
        // candidate is verified in full. This is semantically identical to
        // probing every position by first byte, but class-file data is full
        // of the common first bytes ('o' of "org/...", 'L' of descriptors)
        // and comparatively sparse in anchor bytes ('j' in "objectweb",
        // 'b' in "lib"), so far fewer candidates are ever verified. The
        // exhaustive Python model of this exact algorithm matched brute
        // force on thousands of randomized cases.
        final int end = start + len;
        final byte[][] patterns = containsPatterns;
        final int[][] buckets = containsBuckets;
        final int[] anchorOffsets = containsAnchorOffsets;

        for (int pos = start; pos < end; pos++) {
            final int[] bucket = buckets[bytes[pos] & 0xFF];
            if (bucket == null) {
                continue;
            }

            for (int b = 0; b < bucket.length; b++) {
                final int patternIndex = bucket[b];
                final byte[] pattern = patterns[patternIndex];
                final int patStart = pos - anchorOffsets[patternIndex];
                if (patStart < start || patStart + pattern.length > end) {
                    continue;
                }

                int k = 0;
                while (k < pattern.length && bytes[patStart + k] == pattern[k]) k++;
                if (k == pattern.length) return true;
            }
        }

        return false;
    }

    private boolean equals(byte[] bytes, int start, int len) {
        final byte[][] patterns = byFirst[bytes[start] & 0xFF];
        if (patterns == null) {
            return false;
        }

        for (final byte[] pattern : patterns) {
            if (pattern.length < len) {
                continue;
            }
            if (pattern.length > len) {
                break;
            }

            int k = pattern.length - 1;
            while (k > 0 && bytes[start + k] == pattern[k]) k--;
            if (k == 0) return true;
        }

        return false;
    }

    private boolean startsWith(byte[] bytes, int start, int len) {
        final byte[][] patterns = byFirst[bytes[start] & 0xFF];
        if (patterns == null) {
            return false;
        }

        for (final byte[] pattern : patterns) {
            if (pattern.length > len) {
                break;
            }

            int k = pattern.length - 1;
            while (k > 0 && bytes[start + k] == pattern[k]) k--;
            if (k == 0) return true;
        }

        return false;
    }
}
