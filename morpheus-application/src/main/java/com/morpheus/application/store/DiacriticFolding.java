package com.morpheus.application.store;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * Drops the diacritics of a text: its canonical decomposition without the combining marks.
 *
 * <p>A search folds the corpus of every CURRENT requirement of a snapshot, scenarios included, so the characters of the
 * European scripts and of common punctuation are read from a table. Decomposing works character by character and only
 * reorders marks, which are dropped, so the table and {@link #decomposed} give the same text; a character beyond the
 * table sends the whole text to the latter.</p>
 */
final class DiacriticFolding {
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final char FIRST_DECOMPOSABLE = '\u00C0';
    private static final char TABLE_END = '\u2300';
    private static final char DROPPED = '\0';
    private static final char[] BASE = new char[TABLE_END];

    static {
        for (char character = FIRST_DECOMPOSABLE; character < TABLE_END; character++) {
            String base = decomposed(String.valueOf(character));
            if (base.length() > 1) {
                throw new IllegalStateException("U+%04X has no single base character".formatted((int) character));
            }
            BASE[character] = base.isEmpty() ? DROPPED : base.charAt(0);
        }
    }

    private DiacriticFolding() {
    }

    static String withoutDiacritics(String text) {
        char[] folded = new char[text.length()];
        int length = 0;
        for (int index = 0; index < folded.length; index++) {
            char character = text.charAt(index);
            if (character >= TABLE_END) {
                return decomposed(text);
            }
            char base = character < FIRST_DECOMPOSABLE ? character : BASE[character];
            if (character < FIRST_DECOMPOSABLE || base != DROPPED) {
                folded[length++] = base;
            }
        }
        return new String(folded, 0, length);
    }

    /** The definition the table is built from. */
    static String decomposed(String text) {
        return COMBINING_MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("");
    }
}
