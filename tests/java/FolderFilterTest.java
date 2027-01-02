package com.pocketcommander.mobile;

public final class FolderFilterTest {
    public static void main(String[] args) {
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr"));
        FolderFilter filter = new FolderFilter();
        assert filter.matches("anything");
        filter.set("  ЗВІТ ");
        assert filter.matches("мій Звіт.pdf");
        assert !filter.matches("отчёт.pdf");
        filter.set(".zip");
        assert filter.matches("ABC.ZIP");
        assert !filter.matches("aXzip");
        filter.set("Ü");
        assert filter.matches("Gru\u0308n");
        filter.set("[1]");
        assert filter.matches("file[1]");
        filter.set("  ");
        assert !filter.active() && filter.matches("all");
    }
}
