package id.hozinking.ytplayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Format simpan Daftar Saya/Riwayat: JSON array per item
 * [{"title":"...","url":"...","addedAt":123}, ...].
 *
 * Parser/serializer ditulis sendiri dan murni (tanpa org.json) supaya
 * migrasi dan serialisasi bisa dites di JVM polos. Parser toleran:
 * urutan field bebas, field tak dikenal dilewati, item rusak dilewati
 * tanpa membuang item lain.
 */
final class LibraryJson {
    private LibraryJson() {}

    static final int MY_LIST_LIMIT = 100;
    static final int HISTORY_LIMIT = 20;

    /** Data tersimpan sudah format JSON? */
    static boolean isJson(String data) {
        if (data == null) return false;
        String t = data.trim();
        return t.startsWith("[");
    }

    /**
     * Baca data tersimpan apa pun formatnya: JSON baru atau format lama
     * judul&lt;TAB&gt;url per baris. Inilah inti migrasi: data lama
     * pengguna terbaca utuh lalu ditulis ulang sebagai JSON.
     */
    static List<LibraryItem> decodeAny(String data) {
        if (data == null || data.trim().isEmpty()) return new ArrayList<>();
        return isJson(data) ? decode(data) : parseLegacy(data);
    }

    /**
     * Format lama: satu baris "judul<TAB>url". Judul lama sudah
     * dibersihkan dari tab saat disimpan, tapi bila ada tab ekstra,
     * tab terakhir yang memisahkan URL (URL tidak mengandung tab).
     * Baris tanpa tab atau URL kosong dilewati aman.
     */
    static List<LibraryItem> parseLegacy(String data) {
        List<LibraryItem> out = new ArrayList<>();
        if (data == null) return out;
        for (String line : data.split("\n", -1)) {
            String l = line.endsWith("\r")
                    ? line.substring(0, line.length() - 1) : line;
            int tab = l.lastIndexOf('\t');
            if (tab < 0) continue;
            String title = l.substring(0, tab);
            String url = l.substring(tab + 1).trim();
            if (url.isEmpty()) continue;
            out.add(new LibraryItem(title, url, 0));
        }
        return out;
    }

    static String encode(List<LibraryItem> items) {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        if (items != null) for (LibraryItem item : items) {
            if (item == null || item.url.isEmpty()) continue;
            if (!first) sb.append(',');
            first = false;
            sb.append("{\"title\":").append(quote(item.title))
                    .append(",\"url\":").append(quote(item.url))
                    .append(",\"addedAt\":").append(item.addedAt)
                    .append('}');
        }
        return sb.append(']').toString();
    }

    static List<LibraryItem> decode(String json) {
        List<LibraryItem> out = new ArrayList<>();
        if (json == null) return out;
        Cursor c = new Cursor(json);
        c.skipWs();
        if (!c.eat('[')) return out;
        while (true) {
            c.skipWs();
            if (c.eat(']') || c.atEnd()) break;
            if (c.peek() == '{') {
                LibraryItem item = readObject(c);
                if (item != null && !item.url.isEmpty()) out.add(item);
            } else {
                c.skipValue();
            }
            c.skipWs();
            if (!c.eat(',')) {
                c.skipWs();
                if (c.eat(']') || c.atEnd()) break;
            }
        }
        return out;
    }

    private static LibraryItem readObject(Cursor c) {
        String title = "", url = "";
        long addedAt = 0;
        c.eat('{');
        while (true) {
            c.skipWs();
            if (c.eat('}') || c.atEnd()) break;
            String key = c.readString();
            if (key == null) break;
            c.skipWs();
            if (!c.eat(':')) break;
            c.skipWs();
            if ("title".equals(key)) {
                String v = c.readString();
                if (v != null) title = v;
            } else if ("url".equals(key)) {
                String v = c.readString();
                if (v != null) url = v;
            } else if ("addedAt".equals(key)) {
                addedAt = c.readLong();
            } else {
                c.skipValue();
            }
            c.skipWs();
            if (!c.eat(',')) {
                c.skipWs();
                if (c.eat('}') || c.atEnd()) break;
            }
        }
        return new LibraryItem(title, url, addedAt);
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        String v = s == null ? "" : s;
        for (int i = 0; i < v.length(); i++) {
            char ch = v.charAt(i);
            switch (ch) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (ch < 0x20)
                        sb.append(String.format("\\u%04x", (int) ch));
                    else sb.append(ch);
            }
        }
        return sb.append('"').toString();
    }

    // ---- Operasi daftar di atas struktur baru (murni, dites JVM) ----

    static int indexOfUrl(List<LibraryItem> items, String url) {
        if (items == null || url == null) return -1;
        for (int i = 0; i < items.size(); i++)
            if (url.equals(items.get(i).url)) return i;
        return -1;
    }

    static boolean containsUrl(List<LibraryItem> items, String url) {
        return indexOfUrl(items, url) >= 0;
    }

    /**
     * Tambah ke Daftar Saya: item baru di depan, dibatasi 100.
     * Mengembalikan null bila URL sudah ada (perilaku lama: toast
     * "Sudah ada di Daftar Saya", daftar tidak berubah).
     */
    static List<LibraryItem> addToMyList(List<LibraryItem> old,
                                         LibraryItem item) {
        if (containsUrl(old, item.url)) return null;
        List<LibraryItem> out = new ArrayList<>();
        out.add(item);
        if (old != null) for (LibraryItem it : old) {
            if (out.size() >= MY_LIST_LIMIT) break;
            out.add(it);
        }
        return out;
    }

    /**
     * Tambah ke riwayat: item baru di depan, URL sama yang lama
     * dibuang (pindah ke depan), dibatasi 20.
     */
    static List<LibraryItem> addToHistory(List<LibraryItem> old,
                                          LibraryItem item) {
        List<LibraryItem> out = new ArrayList<>();
        out.add(item);
        if (old != null) for (LibraryItem it : old) {
            if (out.size() >= HISTORY_LIMIT) break;
            if (it.url.equals(item.url)) continue;
            out.add(it);
        }
        return out;
    }

    static List<LibraryItem> removeByUrl(List<LibraryItem> old, String url) {
        List<LibraryItem> out = new ArrayList<>();
        if (old != null) for (LibraryItem it : old)
            if (!it.url.equals(url)) out.add(it);
        return out;
    }

    /** Sisipkan kembali di posisi semula (undo hapus). */
    static List<LibraryItem> insertAt(List<LibraryItem> old,
                                      LibraryItem item, int index) {
        List<LibraryItem> out = new ArrayList<>();
        if (old != null) out.addAll(old);
        int at = Math.max(0, Math.min(index, out.size()));
        out.add(at, item);
        return out;
    }

    /** Ganti judul item ber-URL ini, urutan dan addedAt tetap. */
    static List<LibraryItem> rename(List<LibraryItem> old, String url,
                                    String newTitle) {
        List<LibraryItem> out = new ArrayList<>();
        if (old != null) for (LibraryItem it : old)
            out.add(it.url.equals(url)
                    ? it.withTitle(TitleLogic.sanitizeTitle(newTitle)) : it);
        return out;
    }

    /** Urutan baru dari daftar URL hasil seret; item tak dikenal dilewati. */
    static List<LibraryItem> reorder(List<LibraryItem> old,
                                     List<String> urlsInOrder) {
        List<LibraryItem> out = new ArrayList<>();
        if (old == null || urlsInOrder == null) return out;
        for (String url : urlsInOrder) {
            int i = indexOfUrl(old, url);
            if (i >= 0 && indexOfUrl(out, url) < 0) out.add(old.get(i));
        }
        return out;
    }

    /** Kursor parser JSON kecil yang toleran terhadap data rusak. */
    private static final class Cursor {
        private final String s;
        private int pos;

        Cursor(String s) { this.s = s; }

        boolean atEnd() { return pos >= s.length(); }

        char peek() { return atEnd() ? '\0' : s.charAt(pos); }

        void skipWs() {
            while (!atEnd() && Character.isWhitespace(s.charAt(pos))) pos++;
        }

        boolean eat(char ch) {
            if (!atEnd() && s.charAt(pos) == ch) { pos++; return true; }
            return false;
        }

        String readString() {
            skipWs();
            if (!eat('"')) { skipValue(); return null; }
            StringBuilder sb = new StringBuilder();
            while (!atEnd()) {
                char ch = s.charAt(pos++);
                if (ch == '"') return sb.toString();
                if (ch == '\\' && !atEnd()) {
                    char esc = s.charAt(pos++);
                    switch (esc) {
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'u':
                            if (pos + 4 <= s.length()) {
                                try {
                                    sb.append((char) Integer.parseInt(
                                            s.substring(pos, pos + 4), 16));
                                } catch (NumberFormatException ignored) {}
                                pos += 4;
                            }
                            break;
                        default: sb.append(esc); break;
                    }
                } else {
                    sb.append(ch);
                }
            }
            return sb.toString();
        }

        long readLong() {
            skipWs();
            int start = pos;
            if (!atEnd() && s.charAt(pos) == '-') pos++;
            while (!atEnd() && Character.isDigit(s.charAt(pos))) pos++;
            // Bagian pecahan/eksponen (bila ada) dilewati.
            while (!atEnd() && ".eE+-0123456789".indexOf(s.charAt(pos)) >= 0)
                pos++;
            try {
                return Long.parseLong(s.substring(start, pos)
                        .split("[.eE]")[0]);
            } catch (Exception e) {
                return 0;
            }
        }

        void skipValue() {
            skipWs();
            if (atEnd()) return;
            char ch = peek();
            if (ch == '"') { readString(); return; }
            if (ch == '{' || ch == '[') {
                char open = ch, close = ch == '{' ? '}' : ']';
                int depth = 0;
                while (!atEnd()) {
                    char cur = s.charAt(pos);
                    if (cur == '"') { readString(); continue; }
                    pos++;
                    if (cur == open) depth++;
                    else if (cur == close && --depth == 0) break;
                }
                return;
            }
            while (!atEnd() && ",}] \t\n\r".indexOf(s.charAt(pos)) < 0) pos++;
        }
    }
}
