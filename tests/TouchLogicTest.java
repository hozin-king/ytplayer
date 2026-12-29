package id.hozinking.ytplayer;

/** Tes logika sentuh: double tap tidak boleh pernah jadi pause. */
public class TouchLogicTest {
    static int failures = 0;

    static void check(String name, Object actual, Object expected) {
        if (actual == expected) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name + ": dapat " + actual + ", mau " + expected);
        }
    }

    public static void main(String[] args) {
        TouchLogic.Action A;

        // Double tap kiri: seek -10, single pertama dibatalkan (tidak pause).
        TouchLogic t = new TouchLogic();
        check("double-kiri tap1 ditahan", t.onTap(1000, true, false), TouchLogic.Action.NONE);
        check("double-kiri tap2 seek", t.onTap(1150, true, false), TouchLogic.Action.DOUBLE_LEFT);
        check("double-kiri tidak ada single sisa", t.poll(2000), TouchLogic.Action.NONE);

        // Double tap kanan: seek +10.
        t = new TouchLogic();
        t.onTap(1000, false, false);
        check("double-kanan seek", t.onTap(1200, false, false), TouchLogic.Action.DOUBLE_RIGHT);
        check("double-kanan tidak ada single sisa", t.poll(2000), TouchLogic.Action.NONE);

        // Double tap yang tap keduanya mendarat di tombol tengah: tetap seek,
        // BUKAN pause. Ini regresi screenshot Kas.
        t = new TouchLogic();
        t.onTap(1000, false, true);
        check("double di tombol tengah tetap seek",
                t.onTap(1150, false, true), TouchLogic.Action.DOUBLE_RIGHT);
        check("double di tombol tengah tidak pause", t.poll(2000), TouchLogic.Action.NONE);

        t = new TouchLogic();
        t.onTap(1000, true, true);
        check("double kiri di tombol tengah tetap seek",
                t.onTap(1150, true, true), TouchLogic.Action.DOUBLE_LEFT);

        // Single tap di luar tombol tengah: tampil/sembunyi kontrol.
        t = new TouchLogic();
        check("single tap ditahan dulu", t.onTap(1000, true, false), TouchLogic.Action.NONE);
        check("single tap belum keluar dalam jendela", t.poll(1200), TouchLogic.Action.NONE);
        check("single tap jadi kontrol", t.poll(1400), TouchLogic.Action.SINGLE_CONTROLS);

        // Single tap tepat di tombol tengah: play/pause.
        t = new TouchLogic();
        t.onTap(1000, false, true);
        check("single tap tengah jadi play/pause", t.poll(1400), TouchLogic.Action.SINGLE_CENTER);

        // Dua tap lambat bukan double tap: dua single terpisah.
        t = new TouchLogic();
        t.onTap(1000, true, false);
        check("tap lambat pertama single", t.poll(1400), TouchLogic.Action.SINGLE_CONTROLS);
        t.onTap(2000, true, false);
        check("tap lambat kedua single", t.poll(2400), TouchLogic.Action.SINGLE_CONTROLS);

        // Triple tap: double seek lalu single tertunda.
        t = new TouchLogic();
        t.onTap(1000, false, false);
        check("triple tap double dulu", t.onTap(1150, false, false), TouchLogic.Action.DOUBLE_RIGHT);
        t.onTap(1300, false, false);
        check("triple tap single sisa", t.poll(1700), TouchLogic.Action.SINGLE_CONTROLS);

        // Batal: single tertunda tidak keluar.
        t = new TouchLogic();
        t.onTap(1000, true, false);
        t.cancelPending();
        check("cancel membuang single", t.poll(2000), TouchLogic.Action.NONE);

        if (failures > 0) {
            System.out.println("TouchLogicTest: " + failures + " FAIL");
            System.exit(1);
        }
        System.out.println("TouchLogicTest: ALL PASS");
    }
}
