package id.hozinking.ytplayer;

/** Tes FAB Tambahkan URL: hilang saat scroll, muncul saat berhenti. */
public class FabLogicTest {
    static int failures = 0;

    static void check(String name, boolean actual, boolean expected) {
        if (actual == expected) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name + ": dapat " + actual + ", mau " + expected);
        }
    }

    public static void main(String[] args) {
        check("diam: FAB tampil", FabLogic.shouldShow(false, false, false, false), true);
        check("scroll: FAB hilang", FabLogic.shouldShow(true, false, false, false), false);
        check("fullscreen: FAB hilang", FabLogic.shouldShow(false, true, false, false), false);
        check("PiP: FAB hilang", FabLogic.shouldShow(false, false, true, false), false);
        check("dialog terbuka: FAB hilang",
                FabLogic.shouldShow(false, false, false, true), false);

        if (failures > 0) {
            System.out.println("FabLogicTest: " + failures + " FAIL");
            System.exit(1);
        }
        System.out.println("FabLogicTest: ALL PASS");
    }
}
