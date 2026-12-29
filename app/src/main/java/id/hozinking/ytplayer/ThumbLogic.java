package id.hozinking.ytplayer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Keputusan thumbnail daftar/riwayat, murni supaya bisa dites di JVM. */
final class ThumbLogic {
    private ThumbLogic() {}

    /** Nama berkas cache stabil per URL: SHA-256 hex + .jpg. */
    static String fileName(String url) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.append(".jpg").toString();
        } catch (Exception e) {
            return Integer.toHexString(url.hashCode()) + ".jpg";
        }
    }

    /**
     * Waktu frame yang ditangkap (mikrodetik): posisi terakhir menonton
     * bila ada, selain itu detik pertama; tidak melewati akhir video.
     */
    static long frameTimeUs(long resumeMs, long durationMs) {
        long ms = resumeMs > 3000 ? resumeMs : 1000;
        if (durationMs > 1000) ms = Math.min(ms, durationMs - 500);
        return Math.max(0, ms) * 1000;
    }
}
