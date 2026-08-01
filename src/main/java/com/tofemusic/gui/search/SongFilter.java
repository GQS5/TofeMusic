package com.tofemusic.gui.search;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Pure, Bukkit-free search over the song library.
 *
 * <p>Matching normalizes both sides (lowercase, trimmed, trailing song
 * extension ignored) so {@code "Bad Apple"}, {@code "  BAD APPLE  "} and
 * {@code "bad apple.nbs"} are the same term. Results are ranked by
 * {@code 0 = exact id match}, {@code 1 = prefix}, {@code 2 = word-start},
 * {@code 3 = substring}; ties break alphabetically.
 */
public final class SongFilter {

    private static final List<String> SONG_EXTENSIONS = List.of("nbs");

    private SongFilter() {
    }

    /** Returns library entries matching {@code query}, best matches first. */
    public static List<String> search(List<String> library, String query) {
        String needle = normalize(query);
        if (needle.isEmpty()) {
            return List.of();
        }
        List<String> safe = library == null ? List.of() : List.copyOf(library);
        List<Candidate> matches = new ArrayList<>();
        for (String name : safe) {
            String normalized = normalize(name);
            int tier = tier(needle, normalized);
            if (tier >= 0) {
                matches.add(new Candidate(name, normalized, tier));
            }
        }
        matches.sort(Comparator
                .comparingInt((Candidate candidate) -> candidate.tier)
                .thenComparing(candidate -> candidate.normalized, String::compareToIgnoreCase)
                .thenComparing(candidate -> candidate.original, String::compareToIgnoreCase));
        List<String> result = new ArrayList<>(matches.size());
        for (Candidate candidate : matches) {
            result.add(candidate.original);
        }
        return result;
    }

    /** Normalizes a term: trimmed, lowercased, with a known song extension removed. */
    public static String normalize(String value) {
        String term = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        int dot = term.lastIndexOf('.');
        if (dot > 0 && SONG_EXTENSIONS.contains(term.substring(dot + 1))) {
            term = term.substring(0, dot);
        }
        return term;
    }

    /**
     * Rank of {@code candidate} against {@code needle}, or {@code -1} when the
     * candidate does not match: 0 exact, 1 prefix, 2 word-start, 3 substring.
     */
    public static int tier(String needle, String candidate) {
        if (candidate.equals(needle)) {
            return 0;
        }
        if (candidate.startsWith(needle)) {
            return 1;
        }
        for (String word : words(candidate)) {
            if (word.startsWith(needle)) {
                return 2;
            }
        }
        return candidate.contains(needle) ? 3 : -1;
    }

    /** Splits a normalized name into alphanumeric words. */
    static List<String> words(String value) {
        if (value.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(value.split("[^\\p{Alnum}]+"))
                .filter(word -> !word.isEmpty())
                .toList();
    }

    private record Candidate(String original, String normalized, int tier) {
    }
}
