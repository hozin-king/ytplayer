package id.hozinking.ytplayer;

/**
 * Kunci scroll player, murni supaya bisa dites di JVM.
 *
 * Portrait saat video diputar: header, player, judul, dan chip terkunci
 * tetap di tempatnya (di luar area scroll); yang boleh scroll hanya
 * feed di bawah player (Daftar Saya/Riwayat). Fullscreen landscape dan
 * PiP: yang tampil hanya video dan kontrol, feed tidak bisa di-scroll,
 * dan geser jari di atas video tidak menggeser posisi video — geseran
 * itulah yang terasa seperti halaman ikut ter-scroll. Di portrait pun
 * geser video hanya hidup di mode Crop; mode Pas/Penuh terkunci pas
 * di bingkainya. Offset posisi dari portrait tidak ikut ke fullscreen,
 * video selalu di tengah.
 */
final class ScrollLockLogic {
    private ScrollLockLogic() {}

    /** Scroll halaman hanya hidup di portrait biasa. */
    static boolean pageScrollEnabled(boolean fullscreen, boolean inPip) {
        return !fullscreen && !inPip;
    }

    /**
     * Feed di bawah player adalah satu-satunya area yang boleh scroll
     * di portrait, termasuk saat video sedang diputar. Fullscreen/PiP
     * feed mati total.
     */
    static boolean feedScrollEnabled(boolean hasVideo, boolean fullscreen,
                                     boolean inPip) {
        return pageScrollEnabled(fullscreen, inPip);
    }

    /**
     * Kotak judul + chip di bawah player: tetap (tidak ikut scroll)
     * di portrait saat ada video, sembunyi tanpa video/fullscreen/PiP.
     */
    static boolean nowBoxVisible(boolean hasVideo, boolean fullscreen,
                                 boolean inPip) {
        return hasVideo && !fullscreen && !inPip;
    }

    /** Geser posisi video dengan jari hanya di portrait biasa. */
    static boolean canDragVideo(boolean fullscreen, boolean inPip) {
        return !fullscreen && !inPip;
    }

    /**
     * Geser video hanya di mode Crop. Mode Pas/Penuh (termasuk sesudah
     * tombol Auto Pas) video terkunci pas di bingkai, jadi geser jari
     * di atasnya tidak terasa seperti halaman ter-scroll.
     */
    static boolean canDragVideo(boolean fullscreen, boolean inPip, int mode) {
        return canDragVideo(fullscreen, inPip)
                && mode == VideoFitLogic.MODE_CROP;
    }

    /** Offset yang benar-benar dipakai menggambar video. */
    static double effectiveOffsetY(double offsetY, boolean fullscreen) {
        return fullscreen ? 0.0 : offsetY;
    }
}
