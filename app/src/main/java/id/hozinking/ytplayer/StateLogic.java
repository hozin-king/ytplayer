package id.hozinking.ytplayer;

import java.util.Locale;

/**
 * Keputusan state Fase 1, murni supaya bisa dites di JVM: kapan daftar
 * perlu digambar ulang, pemulihan video terakhir, hapus/undo baris
 * daftar, dan teks indikator buffering.
 */
final class StateLogic {
    private StateLogic() {}

    /**
     * Tanda tangan isi daftar: data kedua daftar, URL yang sedang
     * diputar, dan posisi/durasi tiap baris. Daftar hanya digambar
     * ulang bila tanda tangan ini berubah.
     */
    static String listSignature(String mylist, String history,
                                String currentUrl, String positions) {
        return safe(mylist) + "\u0001" + safe(history) + "\u0001"
                + safe(currentUrl) + "\u0001" + safe(positions);
    }

    static boolean shouldRender(String previousSignature, String signature) {
        return signature != null && !signature.equals(previousSignature);
    }

    /**
     * Video terakhir dipulihkan hanya bila ada URL http/https tersimpan
     * dan tidak ada tautan masuk dari aplikasi lain yang menunggu.
     */
    static boolean shouldRestoreLast(String lastUrl, boolean hasIncoming) {
        return !hasIncoming && TitleLogic.isHttpUrl(lastUrl);
    }

    /** Kecepatan tersimpan divalidasi ke rentang yang masuk akal. */
    static float validSpeed(float speed) {
        if (Float.isNaN(speed) || speed < 0.25f || speed > 2f) return 1f;
        return speed;
    }

    static String speedLabel(float speed) {
        float s = validSpeed(speed);
        if (s == 1f) return "1x";
        String t = String.format(Locale.US, "%.2f", s);
        while (t.endsWith("0")) t = t.substring(0, t.length() - 1);
        if (t.endsWith(".")) t = t.substring(0, t.length() - 1);
        return t + "x";
    }

    /** Indeks baris persis di data daftar, -1 bila tidak ada. */
    static int indexOfLine(String data, String line) {
        if (data == null || line == null) return -1;
        String[] lines = data.split("\n", -1);
        for (int i = 0; i < lines.length; i++)
            if (lines[i].equals(line)) return i;
        return -1;
    }

    /** Data tanpa satu baris persis; baris kosong dibuang. */
    static String removeLine(String data, String line) {
        StringBuilder sb = new StringBuilder();
        if (data != null) for (String l : data.split("\n", -1)) {
            if (l.isEmpty() || l.equals(line)) continue;
            if (sb.length() > 0) sb.append("\n");
            sb.append(l);
        }
        return sb.toString();
    }

    /** Sisipkan baris kembali di posisi semula (undo hapus). */
    static String insertLineAt(String data, String line, int index) {
        String[] old = data == null || data.isEmpty()
                ? new String[0] : data.split("\n", -1);
        int at = Math.max(0, Math.min(index, old.length));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i <= old.length; i++) {
            if (i == at) appendLine(sb, line);
            if (i < old.length) appendLine(sb, old[i]);
        }
        return sb.toString();
    }

    /** Ganti judul satu baris, URL dan urutan tetap. */
    static String renameLine(String data, String line, String newTitle) {
        if (data == null || line == null) return data == null ? "" : data;
        StringBuilder sb = new StringBuilder();
        for (String l : data.split("\n", -1)) {
            if (l.isEmpty()) continue;
            if (l.equals(line)) {
                int tab = l.indexOf('\t');
                String url = tab >= 0 ? l.substring(tab + 1) : "";
                appendLine(sb, TitleLogic.sanitizeTitle(newTitle) + "\t" + url);
            } else {
                appendLine(sb, l);
            }
        }
        return sb.toString();
    }

    /** Persen buffer 0..100, -1 bila durasi tidak diketahui (live). */
    static int bufferPercent(long bufferedMs, long durationMs) {
        if (durationMs <= 0 || bufferedMs < 0) return -1;
        long pct = bufferedMs * 100 / durationMs;
        return (int) Math.max(0, Math.min(100, pct));
    }

    /** Teks kecepatan unduh kasar dari estimasi bitrate. */
    static String bitrateLabel(long bitsPerSecond) {
        if (bitsPerSecond <= 0) return "";
        if (bitsPerSecond >= 1_000_000)
            return String.format(Locale.US, "%.1f Mbps",
                    bitsPerSecond / 1_000_000.0);
        return (bitsPerSecond / 1000) + " kbps";
    }

    /** Teks indikator buffering, kosong bila tidak perlu tampil. */
    static String bufferLabel(boolean buffering, long bufferedMs,
                              long durationMs, long bitsPerSecond) {
        if (!buffering) return "";
        int pct = bufferPercent(bufferedMs, durationMs);
        String speed = bitrateLabel(bitsPerSecond);
        StringBuilder sb = new StringBuilder("Memuat");
        if (pct >= 0) sb.append(" ").append(pct).append("%");
        if (!speed.isEmpty()) sb.append(" • ").append(speed);
        return sb.toString();
    }

    private static void appendLine(StringBuilder sb, String line) {
        if (line == null || line.isEmpty()) return;
        if (sb.length() > 0) sb.append("\n");
        sb.append(line);
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
