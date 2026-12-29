package id.hozinking.ytplayer;

/**
 * Keputusan riwayat tontonan, murni tanpa Android supaya bisa dites di JVM.
 *
 * Aturan Kas: riwayat menampilkan URL terakhir diputar di menit/detik
 * sekian, dan saat diklik video auto melanjutkan dari posisi itu.
 */
final class HistoryLogic {
    private HistoryLogic() {}

    /** Di bawah ini dianggap baru mulai, tidak perlu dilanjutkan. */
    static final long MIN_RESUME_MS = 3000;
    /** Sisa segini dianggap sudah selesai: mulai lagi dari awal. */
    static final long END_MARGIN_MS = 10000;

    /**
     * Posisi lanjut otomatis untuk URL ini, atau 0 bila mulai dari awal
     * (belum pernah diputar, baru mulai, atau sudah hampir selesai).
     */
    static long resumePosition(long savedMs, long durationMs) {
        if (savedMs <= MIN_RESUME_MS) return 0;
        if (durationMs > 0 && savedMs >= durationMs - END_MARGIN_MS) return 0;
        return savedMs;
    }

    /** Posisi ini layak disimpan sebagai "terakhir diputar"? */
    static boolean shouldStore(long positionMs, long durationMs) {
        if (positionMs <= 0) return false;
        return durationMs <= 0 || positionMs < durationMs - END_MARGIN_MS;
    }

    /** Sudah selesai ditonton: posisi lanjut dibersihkan. */
    static boolean isFinished(long positionMs, long durationMs) {
        return durationMs > 0 && positionMs >= durationMs - END_MARGIN_MS;
    }

    /**
     * Teks posisi yang dibaca manusia, mis. "menit 29 detik 13",
     * "1 jam 2 menit 3 detik", "detik 45".
     */
    static String describe(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        if (h > 0) return h + " jam " + m + " menit " + sec + " detik";
        if (m > 0) return "menit " + m + " detik " + sec;
        return "detik " + sec;
    }

    /**
     * Baris riwayat: "Terakhir diputar di menit 29 detik 13 dari
     * 1 jam 42 menit 12 detik", atau tanpa durasi bila belum diketahui.
     */
    static String historyLine(long savedMs, long durationMs) {
        if (resumePosition(savedMs, durationMs) == 0) return null;
        String line = "Terakhir diputar di " + describe(savedMs);
        if (durationMs > 0) line += " dari " + describe(durationMs);
        return line;
    }

    /** Fraksi progress 0..1 untuk garis merah di thumbnail, -1 bila tak tahu. */
    static float progressFraction(long savedMs, long durationMs) {
        if (durationMs <= 0 || savedMs <= 0) return -1f;
        float f = (float) savedMs / (float) durationMs;
        return Math.max(0f, Math.min(1f, f));
    }
}
