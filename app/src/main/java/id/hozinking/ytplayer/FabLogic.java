package id.hozinking.ytplayer;

/** Keputusan FAB Tambahkan URL, murni supaya bisa dites di JVM. */
final class FabLogic {
    private FabLogic() {}

    /** FAB tampil hanya saat diam: hilang saat scroll, fullscreen, PiP,
     *  atau dialog Tambahkan URL sedang terbuka. */
    static boolean shouldShow(boolean scrolling, boolean fullscreen,
                              boolean inPip, boolean dialogOpen) {
        return !scrolling && !fullscreen && !inPip && !dialogOpen;
    }
}
