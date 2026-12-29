package id.hozinking.ytplayer;

/** Tes kunci scroll: fullscreen landscape hanya video dan kontrol. */
public class ScrollLockLogicTest {
    static int failures = 0;

    static void check(String name, boolean actual, boolean expected) {
        if (actual == expected) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name + ": dapat " + actual
                    + ", mau " + expected);
        }
    }

    static void check(String name, double actual, double expected) {
        if (Math.abs(actual - expected) < 0.001) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name + ": dapat " + actual
                    + ", mau " + expected);
        }
    }

    public static void main(String[] args) {
        // Halaman (feed Daftar Saya/Riwayat) tidak bisa di-scroll
        // saat fullscreen landscape maupun PiP.
        check("scroll halaman mati di fullscreen",
                ScrollLockLogic.pageScrollEnabled(true, false), false);
        check("scroll halaman mati di PiP",
                ScrollLockLogic.pageScrollEnabled(false, true), false);
        check("scroll halaman hidup di portrait biasa",
                ScrollLockLogic.pageScrollEnabled(false, false), true);

        // Geser jari di atas video tidak menggeser video saat
        // fullscreen: itu yang terasa seperti halaman ter-scroll.
        check("geser video mati di fullscreen",
                ScrollLockLogic.canDragVideo(true, false), false);
        check("geser video mati di PiP",
                ScrollLockLogic.canDragVideo(false, true), false);
        check("geser video hidup di portrait biasa",
                ScrollLockLogic.canDragVideo(false, false), true);

        // Offset posisi dari portrait tidak ikut ke fullscreen:
        // video selalu di tengah, tidak bergeser ke atas/bawah.
        check("offset diabaikan di fullscreen",
                ScrollLockLogic.effectiveOffsetY(0.25, true), 0.0);
        check("offset negatif diabaikan di fullscreen",
                ScrollLockLogic.effectiveOffsetY(-0.25, true), 0.0);
        check("offset tetap dipakai di portrait",
                ScrollLockLogic.effectiveOffsetY(0.25, false), 0.25);

        // Portrait saat video diputar: halaman (header, player, judul,
        // chip) terkunci tetap; yang boleh scroll hanya feed di bawah
        // player (Daftar Saya/Riwayat).
        check("feed tetap bisa scroll di portrait saat memutar",
                ScrollLockLogic.feedScrollEnabled(true, false, false), true);
        check("feed bisa scroll di portrait tanpa video",
                ScrollLockLogic.feedScrollEnabled(false, false, false), true);
        check("feed mati di fullscreen",
                ScrollLockLogic.feedScrollEnabled(true, true, false), false);
        check("feed mati di PiP",
                ScrollLockLogic.feedScrollEnabled(true, false, true), false);
        check("judul/chip tetap di portrait saat memutar",
                ScrollLockLogic.nowBoxVisible(true, false, false), true);
        check("judul/chip sembunyi tanpa video",
                ScrollLockLogic.nowBoxVisible(false, false, false), false);
        check("judul/chip sembunyi di fullscreen",
                ScrollLockLogic.nowBoxVisible(true, true, false), false);
        check("judul/chip sembunyi di PiP",
                ScrollLockLogic.nowBoxVisible(true, false, true), false);

        // Geser jari di atas video di portrait mode Pas/Penuh tidak
        // menggeser video (terasa seperti halaman ter-scroll); geser
        // hanya untuk mode Crop yang memang perlu diatur posisinya.
        check("geser video mati di portrait mode pas",
                ScrollLockLogic.canDragVideo(false, false,
                        VideoFitLogic.MODE_FIT), false);
        check("geser video mati di portrait mode penuh",
                ScrollLockLogic.canDragVideo(false, false,
                        VideoFitLogic.MODE_FILL), false);
        check("geser video hidup di portrait mode crop",
                ScrollLockLogic.canDragVideo(false, false,
                        VideoFitLogic.MODE_CROP), true);
        check("geser video mati di fullscreen mode crop",
                ScrollLockLogic.canDragVideo(true, false,
                        VideoFitLogic.MODE_CROP), false);

        if (failures > 0) {
            System.out.println("ScrollLockLogicTest: " + failures + " FAIL");
            System.exit(1);
        }
        System.out.println("ScrollLockLogicTest: ALL PASS");
    }
}
