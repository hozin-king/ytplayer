package id.hozinking.ytplayer;

/** Tes thumbnail: nama cache stabil per URL dan waktu frame yang ditangkap. */
public class ThumbLogicTest {
    static int failures = 0;

    static void check(String name, Object actual, Object expected) {
        if (String.valueOf(actual).equals(String.valueOf(expected))) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name + ": dapat " + actual + ", mau " + expected);
        }
    }

    public static void main(String[] args) {
        String a = ThumbLogic.fileName("https://contoh.id/video.mp4");
        check("nama cache sama untuk URL sama",
                a, ThumbLogic.fileName("https://contoh.id/video.mp4"));
        check("nama cache beda untuk URL beda",
                a.equals(ThumbLogic.fileName("https://contoh.id/lain.mp4")), false);
        check("nama cache berakhiran .jpg", a.endsWith(".jpg"), true);
        check("nama cache aman sebagai nama berkas",
                a.matches("[a-z0-9]+\\.jpg"), true);

        // Frame ditangkap di posisi terakhir bila ada, selain itu detik pertama.
        check("frame dari posisi terakhir",
                ThumbLogic.frameTimeUs(45000, 120000), 45000000L);
        check("frame awal tanpa posisi",
                ThumbLogic.frameTimeUs(0, 120000), 1000000L);
        check("frame tidak melewati akhir video",
                ThumbLogic.frameTimeUs(119900, 120000), 119500000L);
        check("durasi tidak diketahui tetap detik pertama",
                ThumbLogic.frameTimeUs(0, -1), 1000000L);

        if (failures > 0) {
            System.out.println("ThumbLogicTest: " + failures + " FAIL");
            System.exit(1);
        }
        System.out.println("ThumbLogicTest: ALL PASS");
    }
}
