package com.pocketcommander.mobile;

import java.text.Normalizer;
import java.util.Locale;

/** Literal, local-only matching. Never change the actual remote path. */
final class FolderFilter {
    private String query = "";
    private String needle = "";

    void set(String value) {
        query = value.trim();
        needle = fold(query);
    }

    String query() { return query; }
    boolean active() { return !needle.isEmpty(); }
    boolean matches(String name) { return !active() || fold(name).contains(needle); }

    private static String fold(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }
}
