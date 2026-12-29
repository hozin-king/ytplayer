package id.hozinking.ytplayer;

/**
 * Logika seekbar: hanya geseran (drag) yang boleh seek.
 *
 * Tap/klik di titik mana pun pada seekbar tidak mengubah progress dan
 * tidak melompatkan video. Seek baru terjadi bila jari bergerak melewati
 * ambang drag, lalu preview mengikuti jari dan posisi akhir dipakai
 * saat jari dilepas. Murni tanpa Android supaya bisa dites di JVM.
 */
final class SeekbarLogic {
    static final int MAX_PROGRESS = 1000;

    private final float dragSlopPx;
    private boolean active;
    private boolean dragging;
    private float downX;
    private int startProgress;

    SeekbarLogic(float dragSlopPx) {
        this.dragSlopPx = Math.max(0f, dragSlopPx);
    }

    void onDown(float x, int progress) {
        active = true;
        dragging = false;
        downX = x;
        startProgress = clamp(progress);
    }

    /**
     * @return progress preview bila sudah drag, atau -1 bila masih tap
     *         (progress tidak boleh berubah).
     */
    int onMove(float x, int width, int paddingLeft, int paddingRight) {
        if (!active) return -1;
        if (!dragging && Math.abs(x - downX) < dragSlopPx) return -1;
        dragging = true;
        return progressForX(x, width, paddingLeft, paddingRight);
    }

    /**
     * @return progress tujuan seek bila gestur adalah drag, atau -1
     *         bila tap (tidak seek).
     */
    int onUp(float x, int width, int paddingLeft, int paddingRight) {
        if (!active) return -1;
        boolean wasDrag = dragging || Math.abs(x - downX) >= dragSlopPx;
        active = false;
        dragging = false;
        return wasDrag ? progressForX(x, width, paddingLeft, paddingRight) : -1;
    }

    /** Gestur dibatalkan: kembalikan progress awal, tanpa seek. */
    int onCancel() {
        active = false;
        dragging = false;
        return startProgress;
    }

    boolean isDragging() {
        return active && dragging;
    }

    static int progressForX(float x, int width, int paddingLeft, int paddingRight) {
        int track = width - paddingLeft - paddingRight;
        if (track <= 0) return 0;
        float fraction = (x - paddingLeft) / track;
        return clamp(Math.round(fraction * MAX_PROGRESS));
    }

    private static int clamp(int progress) {
        return Math.max(0, Math.min(MAX_PROGRESS, progress));
    }
}
