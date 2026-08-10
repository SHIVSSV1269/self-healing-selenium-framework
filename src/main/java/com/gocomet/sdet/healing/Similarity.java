package com.gocomet.sdet.healing;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Small string/set similarity helpers used by the heuristic healing tier. */
final class Similarity {

    private Similarity() {
    }

    /** Levenshtein distance normalised to 0..1, where 1 is an exact match. */
    static double strings(String a, String b) {
        if (a == null) a = "";
        if (b == null) b = "";
        a = a.toLowerCase().trim();
        b = b.toLowerCase().trim();
        if (a.isEmpty() && b.isEmpty()) return 1.0;
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        if (a.equals(b)) return 1.0;

        int[] prev = new int[b.length() + 1];
        int[] curr = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;

        for (int i = 1; i <= a.length(); i++) {
            curr[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] swap = prev;
            prev = curr;
            curr = swap;
        }
        int distance = prev[b.length()];
        return 1.0 - ((double) distance / Math.max(a.length(), b.length()));
    }

    /**
     * Jaccard overlap over token sets.
     *
     * <p>Deliberately also splits on {@code -} and {@code _} so that a BEM-style rename
     * ({@code shipment-table} to {@code consignment-grid__row}) still shares tokens where
     * the vocabulary genuinely overlaps, rather than scoring a flat zero.
     */
    static double tokens(List<String> a, List<String> b) {
        Set<String> sa = tokenise(a);
        Set<String> sb = tokenise(b);
        if (sa.isEmpty() && sb.isEmpty()) return 1.0;
        if (sa.isEmpty() || sb.isEmpty()) return 0.0;

        Set<String> intersection = new HashSet<>(sa);
        intersection.retainAll(sb);
        Set<String> union = new HashSet<>(sa);
        union.addAll(sb);
        return (double) intersection.size() / union.size();
    }

    private static Set<String> tokenise(List<String> values) {
        Set<String> out = new HashSet<>();
        if (values == null) return out;
        for (String v : values) {
            if (v == null || v.isBlank()) continue;
            for (String part : v.toLowerCase().split("[-_\\s]+")) {
                if (!part.isBlank()) out.add(part);
            }
        }
        return out;
    }
}
