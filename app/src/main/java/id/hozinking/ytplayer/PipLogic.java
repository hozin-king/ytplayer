package id.hozinking.ytplayer;

/**
 * Keputusan PiP (miniplayer), murni tanpa Android supaya bisa dites di JVM.
 *
 * Aturan Kas: PiP hanya saat video benar-benar memutar dan yang tampil
 * hanya video. Keluar aplikasi tanpa video (atau video jeda/selesai/error)
 * tidak masuk PiP.
 */
final class PipLogic {
    private PipLogic() {}

    /**
     * Boleh masuk PiP hanya bila ada video yang sedang benar-benar memutar:
     * bukan kosong, bukan jeda/buffering, bukan selesai, bukan error.
     */
    static boolean canEnter(boolean hasVideo, boolean isPlaying,
                            boolean ended, boolean error) {
        return hasVideo && isPlaying && !ended && !error;
    }

    /**
     * Chrome aplikasi (header + kartu Tambahkan URL, daftar, kontrol,
     * overlay) hanya tampil di luar PiP. Di PiP yang tampil hanya video.
     */
    static boolean showChrome(boolean inPip) {
        return !inPip;
    }

    /**
     * Rasio aspek PiP mengikuti ukuran video, dibatasi rentang yang
     * diterima Android (1/2,39 sampai 2,39). Ukuran tidak diketahui: 16:9.
     *
     * @return {lebar, tinggi} sebagai rasio sederhana
     */
    static int[] aspect(int videoWidth, int videoHeight) {
        if (videoWidth <= 0 || videoHeight <= 0) return new int[]{16, 9};
        double ratio = (double) videoWidth / videoHeight;
        if (ratio > 2.39) return new int[]{239, 100};
        if (ratio < 1.0 / 2.39) return new int[]{100, 239};
        int g = gcd(videoWidth, videoHeight);
        return new int[]{videoWidth / g, videoHeight / g};
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return a;
    }
}
