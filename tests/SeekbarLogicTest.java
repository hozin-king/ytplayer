package id.hozinking.ytplayer;

/** Seekbar hanya seek saat digeser; tap/klik tidak boleh melompat. */
public class SeekbarLogicTest {
    static int failures = 0;

    static void check(String name, int actual, int expected) {
        if (actual == expected) System.out.println("PASS " + name);
        else {
            failures++;
            System.out.println("FAIL " + name + ": dapat " + actual + ", mau " + expected);
        }
    }

    public static void main(String[] args) {
        // Lebar 1020, padding 10+10: x=510 tepat tengah -> progress 500.
        SeekbarLogic s = new SeekbarLogic(12f);

        // Tap jauh dari posisi sekarang: tidak ada preview, tidak ada seek.
        s.onDown(900f, 130);
        check("tap tidak preview", s.onMove(904f, 1020, 10, 10), -1);
        check("tap tidak seek", s.onUp(904f, 1020, 10, 10), -1);

        // Gerakan kecil di bawah ambang drag tetap dianggap tap.
        s.onDown(900f, 130);
        check("gerak kecil tidak preview", s.onMove(911f, 1020, 10, 10), -1);
        check("gerak kecil tidak seek", s.onUp(911f, 1020, 10, 10), -1);

        // Drag melewati ambang: preview mengikuti jari, lepas = seek.
        s.onDown(140f, 130);
        check("drag preview tengah", s.onMove(510f, 1020, 10, 10), 500);
        check("drag preview lanjut", s.onMove(760f, 1020, 10, 10), 750);
        check("drag lepas seek", s.onUp(760f, 1020, 10, 10), 750);

        // Drag cepat tanpa MOVE: UP jauh tetap seek, bukan tap.
        s.onDown(140f, 130);
        check("drag cepat seek", s.onUp(510f, 1020, 10, 10), 500);

        // Drag keluar tepi dijepit 0..1000.
        s.onDown(510f, 500);
        check("drag kiri mentok", s.onMove(-100f, 1020, 10, 10), 0);
        check("drag kanan mentok", s.onMove(2000f, 1020, 10, 10), 1000);
        check("drag mentok seek", s.onUp(2000f, 1020, 10, 10), 1000);

        // Batal di tengah drag: kembali ke progress awal, tanpa seek.
        s.onDown(140f, 130);
        s.onMove(510f, 1020, 10, 10);
        check("cancel kembali awal", s.onCancel(), 130);
        check("cancel tidak seek", s.onUp(510f, 1020, 10, 10), -1);

        // Tanpa DOWN, MOVE/UP tidak melakukan apa-apa.
        check("move tanpa down", s.onMove(510f, 1020, 10, 10), -1);
        check("up tanpa down", s.onUp(510f, 1020, 10, 10), -1);

        if (failures > 0) {
            System.out.println("SeekbarLogicTest: " + failures + " FAIL");
            System.exit(1);
        }
        System.out.println("SeekbarLogicTest: ALL PASS");
    }
}
