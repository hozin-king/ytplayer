package id.hozinking.ytplayer;

/**
 * Posisi video di player, murni supaya bisa dites di JVM.
 * Mode: Pas (fit), Penuh (fill/stretch), Crop (zoom lalu geser).
 * Offset vertikal dalam pecahan tinggi kotak player:
 * negatif = video naik, positif = video turun.
 */
final class VideoFitLogic {
    static final int MODE_FIT = 0;
    static final int MODE_FILL = 1;
    static final int MODE_CROP = 2;

    private VideoFitLogic() {}

    /**
     * Skala crop: perbesar video pas (fit) sampai menutupi kotak.
     * Ukuran tidak diketahui atau rasio sama: 1.
     */
    static double cropScale(int videoW, int videoH, int boxW, int boxH) {
        if (videoW <= 0 || videoH <= 0 || boxW <= 0 || boxH <= 0) return 1.0;
        double ratio = ((double) videoW / videoH) / ((double) boxW / boxH);
        return Math.max(ratio, 1.0 / ratio);
    }

    /** Batas geser: di crop sebatas kelebihan skala, selain itu ±25%. */
    static double maxOffset(double scale) {
        return scale > 1.0 ? (scale - 1.0) / 2.0 : 0.25;
    }

    /**
     * Mode yang benar-benar dipakai menggambar. Di fullscreen video
     * selalu tampil utuh (Pas/fit-contain): tidak ada bagian yang
     * terpotong, sisa ruang hitam bila rasio video beda dengan layar,
     * apa pun mode posisi pilihan di portrait. Keluar fullscreen,
     * mode pilihan portrait berlaku lagi.
     */
    static int effectiveMode(int mode, boolean fullscreen) {
        return fullscreen ? MODE_FIT : mode;
    }

    /**
     * Tombol Auto Pas di player: video tampil utuh di bingkai player
     * dari mode apa pun — Pas (fit/contain) tanpa potongan, sisa
     * ruang hitam bila rasio beda, offset kembali ke tengah.
     */
    static int autoFitMode(int mode) {
        return MODE_FIT;
    }

    /** Offset sesudah Auto Pas: selalu tengah. */
    static double autoFitOffset(double offset) {
        return 0.0;
    }

    /** Geser offset sebesar dy (pecahan tinggi kotak), dibatasi tepi. */
    static double moved(double offset, double dy, double scale) {
        double max = maxOffset(scale);
        return Math.max(-max, Math.min(max, offset + dy));
    }
}
