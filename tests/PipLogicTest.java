package id.hozinking.ytplayer;

/**
 * Tes logika PiP: miniplayer hanya saat video benar-benar memutar, dan
 * di PiP yang tampil hanya video (bukan kartu Tambahkan URL).
 * Regresi screenshot Kas: PiP di layar utama menampilkan kartu
 * Tambahkan URL, bukan video.
 */
public class PipLogicTest {
    static int failures = 0;

    static void check(String name, boolean actual, boolean expected) {
        if (actual == expected) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name + ": dapat " + actual + ", mau " + expected);
        }
    }

    static void checkAspect(String name, int w, int h, int ew, int eh) {
        int[] a = PipLogic.aspect(w, h);
        if (a[0] == ew && a[1] == eh) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name + ": dapat " + a[0] + ":" + a[1]
                    + ", mau " + ew + ":" + eh);
        }
    }

    public static void main(String[] args) {
        // Tanpa video: keluar aplikasi tidak boleh masuk PiP.
        check("tanpa video tidak PiP",
                PipLogic.canEnter(false, false, false, false), false);
        check("tanpa video tapi flag playing aneh tetap tidak PiP",
                PipLogic.canEnter(false, true, false, false), false);

        // Ada video tapi tidak memutar: tidak PiP.
        check("video jeda tidak PiP",
                PipLogic.canEnter(true, false, false, false), false);
        check("video selesai tidak PiP",
                PipLogic.canEnter(true, true, true, false), false);
        check("video error tidak PiP",
                PipLogic.canEnter(true, true, false, true), false);

        // Video benar-benar memutar: boleh PiP.
        check("video memutar boleh PiP",
                PipLogic.canEnter(true, true, false, false), true);

        // Di PiP hanya video yang tampil: header/Tambahkan URL, daftar,
        // kontrol, dan overlay semua disembunyikan.
        check("di PiP header disembunyikan", PipLogic.showChrome(true), false);
        check("di luar PiP header tampil", PipLogic.showChrome(false), true);

        // Rasio PiP mengikuti video, dibatasi rentang yang diterima Android.
        checkAspect("rasio 16:9", 1920, 1080, 16, 9);
        checkAspect("rasio portrait 9:16", 1080, 1920, 9, 16);
        checkAspect("rasio tidak diketahui jadi 16:9", 0, 0, 16, 9);
        checkAspect("rasio terlalu lebar dibatasi", 4000, 500, 239, 100);
        checkAspect("rasio terlalu tinggi dibatasi", 500, 4000, 100, 239);

        if (failures > 0) {
            System.out.println("PipLogicTest: " + failures + " FAIL");
            System.exit(1);
        }
        System.out.println("PipLogicTest: ALL PASS");
    }
}
