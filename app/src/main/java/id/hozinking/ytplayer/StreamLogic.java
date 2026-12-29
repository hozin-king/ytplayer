package id.hozinking.ytplayer;

/**
 * Angka streaming progresif, murni supaya bisa dites di JVM.
 *
 * Aturan Kas: jangan muat semuanya, muat sedikit-sedikit supaya bisa
 * langsung play dan mulai; jaringan bagus buffer-nya lama, jaringan
 * jelek sekitar 500kb tetap bisa nge-play. Loading buffer jangan lama:
 * buffer awal sekecil mungkin, timeout singkat, retry cepat, dan
 * thumbnail tidak boleh berebut jaringan saat video buffering.
 */
final class StreamLogic {
    private StreamLogic() {}

    /** Buffer minimum yang dijaga selama memutar (ms). */
    static final int MIN_BUFFER_MS = 2500;
    /** Buffer maksimum ke depan: jaringan bagus buffer lama (ms). */
    static final int MAX_BUFFER_MS = 20000;
    /** Cukup segini untuk mulai memutar pertama kali (ms). */
    static final int BUFFER_FOR_PLAYBACK_MS = 120;
    /** Cukup segini untuk lanjut sesudah buffering (ms). */
    static final int BUFFER_AFTER_REBUFFER_MS = 350;
    /** Batas byte buffer target: cukup untuk buffer jalan yang lama. */
    static final int TARGET_BUFFER_BYTES = 16 * 1024 * 1024;

    /** Koneksi mati cepat ketahuan, tidak menunggu 8 detik. */
    static final int CONNECT_TIMEOUT_MS = 4000;
    /** Baca macet cepat ketahuan; server lambat yang masih mengirim aman. */
    static final int READ_TIMEOUT_MS = 6000;

    /** Percobaan ulang muatan yang gagal, sebelum menyerah. */
    static final int MIN_RETRY_COUNT = 6;

    /** Jeda retry: mulai 300ms, naik dua kali lipat, dibatasi 2 detik. */
    static long retryDelayMs(int errorCount) {
        long delay = 300L << Math.max(0, Math.min(errorCount - 1, 4));
        return Math.min(delay, 2000L);
    }

    /**
     * Estimasi bitrate awal HLS/DASH rendah: segmen pertama kecil dan
     * cepat mulai di jaringan jelek, lalu naik sendiri mengikuti jaringan.
     */
    static final long INITIAL_BITRATE_ESTIMATE = 600_000L;

    /** Cache disk: putar ulang/resume/seek balik tidak unduh dari awal. */
    static final long CACHE_BYTES = 512L * 1024 * 1024;

    /** Buffer di depan (ms) yang dianggap aman untuk thumbnail ikut unduh. */
    static final long THUMB_SAFE_BUFFERED_AHEAD_MS = 8000;

    /**
     * Thumbnail dari URL mengunduh berkas video yang sama; saat video
     * buffering atau buffer di depannya tipis, thumbnail ditunda supaya
     * seluruh jaringan untuk video yang sedang diputar.
     */
    static boolean deferThumb(boolean buffering, boolean playing,
                              long bufferedAheadMs) {
        if (!playing && !buffering) return false;
        if (buffering) return true;
        return bufferedAheadMs < THUMB_SAFE_BUFFERED_AHEAD_MS;
    }
}
