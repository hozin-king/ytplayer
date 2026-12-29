package id.hozinking.ytplayer;

/** Tes posisi video: pas/penuh/crop dan geser naik-turun. */
public class VideoFitLogicTest {
    static int failures = 0;

    static void check(String name, double actual, double expected) {
        if (Math.abs(actual - expected) < 0.001) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.out.println("FAIL " + name + ": dapat " + actual + ", mau " + expected);
        }
    }

    public static void main(String[] args) {
        // Crop: video 16:9 di kotak portrait 9:16 harus diperbesar ~3,16x
        // supaya penuh, lalu bisa digeser naik-turun di dalam crop.
        check("skala crop video lebar di kotak portrait",
                VideoFitLogic.cropScale(1920, 1080, 1080, 1920), 3.160);
        check("skala crop video sama rasio kotak",
                VideoFitLogic.cropScale(1920, 1080, 1920, 1080), 1.0);
        check("skala crop ukuran tidak diketahui",
                VideoFitLogic.cropScale(0, 0, 1080, 1920), 1.0);

        // Geser naik (offset negatif) dan turun (positif), dibatasi tepi.
        check("geser turun", VideoFitLogic.moved(0, 0.1, 2.0), 0.1);
        check("geser naik", VideoFitLogic.moved(0, -0.1, 2.0), -0.1);
        check("geser turun mentok tepi crop",
                VideoFitLogic.moved(0.4, 0.5, 2.0), 0.5);
        check("geser naik mentok tepi crop",
                VideoFitLogic.moved(-0.4, -0.5, 2.0), -0.5);
        check("tanpa crop tetap bisa naik-turun terbatas",
                VideoFitLogic.moved(0, 0.9, 1.0), 0.25);

        // Fullscreen: video tampil utuh (fit/contain), tidak ada yang
        // terpotong; sisa ruang hitam bila rasio beda, apa pun mode
        // posisi di portrait.
        check("fullscreen mode pas tetap pas utuh",
                VideoFitLogic.effectiveMode(VideoFitLogic.MODE_FIT, true),
                VideoFitLogic.MODE_FIT);
        check("fullscreen mode crop jadi pas utuh",
                VideoFitLogic.effectiveMode(VideoFitLogic.MODE_CROP, true),
                VideoFitLogic.MODE_FIT);
        check("fullscreen mode penuh jadi pas utuh",
                VideoFitLogic.effectiveMode(VideoFitLogic.MODE_FILL, true),
                VideoFitLogic.MODE_FIT);
        check("portrait mode pas tetap pas",
                VideoFitLogic.effectiveMode(VideoFitLogic.MODE_FIT, false),
                VideoFitLogic.MODE_FIT);
        check("portrait mode crop tetap crop",
                VideoFitLogic.effectiveMode(VideoFitLogic.MODE_CROP, false),
                VideoFitLogic.MODE_CROP);

        // Tombol Auto Pas: video tampil utuh di bingkai player
        // (fit/contain, di tengah, tanpa offset, tidak terpotong)
        // dari mode apa pun.
        check("auto pas dari mode pas tetap pas utuh",
                VideoFitLogic.autoFitMode(VideoFitLogic.MODE_FIT),
                VideoFitLogic.MODE_FIT);
        check("auto pas dari mode penuh jadi pas utuh",
                VideoFitLogic.autoFitMode(VideoFitLogic.MODE_FILL),
                VideoFitLogic.MODE_FIT);
        check("auto pas dari mode crop jadi pas utuh",
                VideoFitLogic.autoFitMode(VideoFitLogic.MODE_CROP),
                VideoFitLogic.MODE_FIT);
        check("auto pas offset kembali tengah",
                VideoFitLogic.autoFitOffset(0.25), 0.0);
        check("auto pas offset negatif kembali tengah",
                VideoFitLogic.autoFitOffset(-0.25), 0.0);

        if (failures > 0) {
            System.out.println("VideoFitLogicTest: " + failures + " FAIL");
            System.exit(1);
        }
        System.out.println("VideoFitLogicTest: ALL PASS");
    }
}
