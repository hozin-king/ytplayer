package id.hozinking.ytplayer;

/**
 * Keputusan orientasi layar, murni tanpa Android supaya bisa dites JVM.
 *
 * Aturan Kas terbaru: sensor gyro DIMATIKAN. HP dimiringkan tidak
 * mengubah apa pun; layar hanya miring (fullscreen landscape) lewat
 * tombol fullscreen manual, dan kembali portrait lewat tombol yang
 * sama atau tombol Back. Klik video juga tidak pernah memiringkan.
 */
final class OrientationLogic {
    enum Tilt { PORTRAIT, LANDSCAPE, NONE }

    /**
     * Klasifikasi derajat kemiringan, dipertahankan untuk tes saja:
     * hasilnya tidak lagi dipakai mengubah layar.
     */
    static Tilt classify(int degrees) {
        if (degrees < 0) return Tilt.NONE;
        int d = ((degrees % 360) + 360) % 360;
        if (d >= 60 && d <= 120) return Tilt.LANDSCAPE;
        if (d >= 240 && d <= 300) return Tilt.LANDSCAPE;
        if (d <= 30 || d >= 330) return Tilt.PORTRAIT;
        if (d >= 150 && d <= 210) return Tilt.PORTRAIT;
        return Tilt.NONE;
    }

    private boolean fullscreen;
    private Tilt lastTilt = Tilt.NONE;

    boolean isFullscreen() { return fullscreen; }

    Tilt lastTilt() { return lastTilt; }

    /**
     * Sensor gyro mati: kemiringan HP tidak pernah mengubah layar.
     * Selalu mengembalikan false (tidak ada perubahan).
     */
    boolean onTilt(Tilt tilt, boolean videoActive) {
        lastTilt = tilt;
        return false;
    }

    /** Satu-satunya jalan miring: tombol fullscreen manual. */
    boolean onManualToggle() {
        fullscreen = !fullscreen;
        return fullscreen;
    }

    /** Keadaan disamakan dari luar (mis. tombol Back keluar fullscreen). */
    void sync(boolean fs) {
        fullscreen = fs;
    }
}
