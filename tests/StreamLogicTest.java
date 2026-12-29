package id.hozinking.ytplayer;

/** Tes kecepatan mulai putar: buffer awal kecil, timeout singkat, retry cepat. */
public class StreamLogicTest {
    static int pass, fail;

    static void check(String name, boolean actual, boolean expected) {
        if (actual == expected) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        // Mulai putar secepat mungkin: buffer awal jauh lebih kecil dari v1.0.8 (300ms).
        check("buffer awal <= 150ms", StreamLogic.BUFFER_FOR_PLAYBACK_MS <= 150, true);
        check("buffer sesudah rebuffer <= 400ms",
                StreamLogic.BUFFER_AFTER_REBUFFER_MS <= 400, true);
        // Jaringan bagus: buffer jalan tetap panjang, tidak dipangkas.
        check("buffer maksimum >= 15 detik", StreamLogic.MAX_BUFFER_MS >= 15000, true);
        check("target byte buffer >= 16MB",
                StreamLogic.TARGET_BUFFER_BYTES >= 16 * 1024 * 1024, true);

        // Timeout lebih singkat dari 8 detik lama: koneksi mati cepat ketahuan.
        check("timeout koneksi <= 4 detik", StreamLogic.CONNECT_TIMEOUT_MS <= 4000, true);
        check("timeout baca <= 6 detik", StreamLogic.READ_TIMEOUT_MS <= 6000, true);
        check("timeout baca tidak terlalu agresif >= 4 detik",
                StreamLogic.READ_TIMEOUT_MS >= 4000, true);

        // Retry cepat: jeda awal ratusan ms, naik terbatas, tidak menunggu lama.
        check("retry pertama <= 300ms", StreamLogic.retryDelayMs(1) <= 300, true);
        check("retry kedua <= 600ms", StreamLogic.retryDelayMs(2) <= 600, true);
        check("retry dibatasi <= 2 detik", StreamLogic.retryDelayMs(9) <= 2000, true);
        check("retry naik bertahap",
                StreamLogic.retryDelayMs(3) > StreamLogic.retryDelayMs(1), true);
        check("percobaan retry cukup banyak", StreamLogic.MIN_RETRY_COUNT >= 5, true);

        // HLS/DASH mulai dari bitrate rendah lalu naik (jaringan 500kb tetap jalan).
        check("estimasi bitrate awal rendah <= 800kbps",
                StreamLogic.INITIAL_BITRATE_ESTIMATE <= 800_000, true);
        check("estimasi bitrate awal tidak nol",
                StreamLogic.INITIAL_BITRATE_ESTIMATE > 0, true);

        // Cache disk: putar ulang/resume tidak unduh dari awal lagi.
        check("cache disk >= 256MB", StreamLogic.CACHE_BYTES >= 256L * 1024 * 1024, true);

        // Thumbnail tidak berebut jaringan saat video buffering/mulai.
        check("thumbnail ditunda saat buffering",
                StreamLogic.deferThumb(true, true, 0), true);
        check("thumbnail ditunda saat buffer di depan tipis",
                StreamLogic.deferThumb(false, true, 2000), true);
        check("thumbnail jalan saat buffer di depan cukup",
                StreamLogic.deferThumb(false, true, 12000), false);
        check("thumbnail jalan saat tidak ada video diputar",
                StreamLogic.deferThumb(false, false, 0), false);

        System.out.println(pass + " PASS, " + fail + " FAIL");
        if (fail > 0) System.exit(1);
    }
}
