package id.hozinking.ytplayer;

/**
 * Logika sentuh player, murni tanpa Android supaya bisa dites di JVM.
 *
 * Aturan (seperti YouTube):
 * - Double tap kiri/kanan HANYA seek -10/+10 detik, tidak pernah pause/play,
 *   walaupun tap kedua mendarat di atas tombol tengah.
 * - Single tap di luar tombol tengah: tampil/sembunyi kontrol.
 * - Single tap tepat di tombol tengah: play/pause.
 *
 * Single tap tidak langsung dieksekusi: ditahan selama jendela double tap,
 * supaya tap kedua membatalkannya dan berubah jadi seek. Inilah yang
 * mencegah double tap berubah jadi pause.
 */
final class TouchLogic {
    static final long DOUBLE_TAP_WINDOW_MS = 300;

    enum Action { NONE, SINGLE_CONTROLS, SINGLE_CENTER, DOUBLE_LEFT, DOUBLE_RIGHT }

    private boolean hasPending;
    private long pendingTimeMs;
    private boolean pendingInCenter;

    /**
     * Satu tap selesai (jari terangkat).
     *
     * @param nowMs    waktu tap (ms, monotonik)
     * @param leftSide true bila tap di separuh kiri player
     * @param inCenter true bila tap di dalam tombol tengah
     * @return aksi double tap bila ini tap kedua dalam jendela, selain itu NONE
     *         (single tap menunggu {@link #poll(long)})
     */
    Action onTap(long nowMs, boolean leftSide, boolean inCenter) {
        if (hasPending && nowMs - pendingTimeMs <= DOUBLE_TAP_WINDOW_MS) {
            hasPending = false;
            return leftSide ? Action.DOUBLE_LEFT : Action.DOUBLE_RIGHT;
        }
        hasPending = true;
        pendingTimeMs = nowMs;
        pendingInCenter = inCenter;
        return Action.NONE;
    }

    /** Dipanggil sesudah jendela double tap lewat: keluarkan single tap tertunda. */
    Action poll(long nowMs) {
        if (!hasPending || nowMs - pendingTimeMs <= DOUBLE_TAP_WINDOW_MS)
            return Action.NONE;
        hasPending = false;
        return pendingInCenter ? Action.SINGLE_CENTER : Action.SINGLE_CONTROLS;
    }

    /** Batalkan single tap tertunda (mis. jari pindah ke area kontrol bawah). */
    void cancelPending() {
        hasPending = false;
    }

    boolean hasPending() {
        return hasPending;
    }
}
