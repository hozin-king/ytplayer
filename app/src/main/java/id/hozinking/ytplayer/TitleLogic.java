package id.hozinking.ytplayer;

/**
 * Keputusan judul dan URL masuk, murni supaya bisa dites di JVM.
 * Judul disimpan sebagai baris "judul<TAB>url", jadi tab dan newline
 * di judul harus dibersihkan supaya tidak merusak parsing daftar.
 */
final class TitleLogic {
    private TitleLogic() {}

    /** Judul aman disimpan satu baris: tab/newline jadi spasi. */
    static String sanitizeTitle(String title) {
        if (title == null) return "Video";
        String t = title.replaceAll("[\\t\\r\\n]+", " ").trim();
        return t.isEmpty() ? "Video" : t;
    }

    /**
     * URL dari teks berbagi: buang tanda baca penutup yang menempel
     * di akhir kalimat, mis. "https://contoh.id/a.mp4." atau "(...mp4)".
     */
    static String cleanSharedUrl(String word) {
        if (word == null) return null;
        String u = word.trim();
        while (!u.isEmpty() && "([{\"'".indexOf(u.charAt(0)) >= 0)
            u = u.substring(1);
        while (!u.isEmpty()) {
            char last = u.charAt(u.length() - 1);
            if (".,;:!?\"'".indexOf(last) >= 0) {
                u = u.substring(0, u.length() - 1);
            } else if (last == ')' && u.indexOf('(') < 0) {
                u = u.substring(0, u.length() - 1);
            } else if (last == ']' && u.indexOf('[') < 0) {
                u = u.substring(0, u.length() - 1);
            } else if (last == '}' && u.indexOf('{') < 0) {
                u = u.substring(0, u.length() - 1);
            } else {
                break;
            }
        }
        return u;
    }

    /** Hanya URL http/https dengan host yang boleh masuk dari intent luar. */
    static boolean isHttpUrl(String url) {
        if (url == null) return false;
        String rest;
        if (url.startsWith("http://")) rest = url.substring(7);
        else if (url.startsWith("https://")) rest = url.substring(8);
        else return false;
        int slash = rest.indexOf('/');
        String host = slash >= 0 ? rest.substring(0, slash) : rest;
        return !host.isEmpty() && host.indexOf(' ') < 0
                && host.indexOf('\t') < 0;
    }
}
