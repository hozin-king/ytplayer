package id.hozinking.ytplayer;

/**
 * Satu sumber kebenaran state pemutaran dan tampilan player.
 * Sebelumnya field-field ini tersebar di MainActivity; sekarang
 * terkumpul di sini dan dibaca/ditulis semua komponen lewat objek ini.
 */
final class PlayerState {
    String currentUrl = "";
    String currentTitle = "";
    float speed = 1f;
    boolean loop;
    boolean fullscreen;
    boolean controlsShown = true;
    boolean scrubbing;
    int videoMode = VideoFitLogic.MODE_FIT;
    double videoOffsetY;

    // State tampilan daftar/FAB yang ikut menentukan perilaku layar.
    boolean scrolling;
    boolean addDialogOpen;
    float pullDownY = -1;
    int tickCount;

    // Sensor gyro DIMATIKAN: layar hanya miring lewat tombol
    // fullscreen manual, klik video dan kemiringan HP tidak memiringkan.
    final OrientationLogic orientationLogic = new OrientationLogic();
    // Logika sentuh: double tap hanya seek, single tap kontrol/tombol tengah.
    final TouchLogic touchLogic = new TouchLogic();

    boolean hasVideo() {
        return !currentUrl.isEmpty();
    }
}
