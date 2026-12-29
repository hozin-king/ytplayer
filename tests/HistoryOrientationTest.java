package id.hozinking.ytplayer;

/**
 * Tes riwayat + orientasi sensor.
 * Aturan Kas: riwayat menampilkan terakhir diputar di menit/detik sekian
 * dan auto melanjutkan; klik video jangan langsung miring, layar miring
 * mengikuti sensor kemiringan HP.
 */
public class HistoryOrientationTest {
    static int failures = 0;

    static void check(String name, boolean actual, boolean expected) {
        if (actual == expected) System.out.println("PASS " + name);
        else { failures++; System.out.println("FAIL " + name
                + ": dapat " + actual + ", mau " + expected); }
    }

    static void checkEq(String name, Object actual, Object expected) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (ok) System.out.println("PASS " + name);
        else { failures++; System.out.println("FAIL " + name
                + ": dapat " + actual + ", mau " + expected); }
    }

    public static void main(String[] args) {
        // --- Riwayat: posisi terakhir + auto lanjut ---
        long dur = 6132000; // 1:42:12
        long pos = 1753000; // 29:13
        checkEq("lanjut dari posisi tersimpan",
                HistoryLogic.resumePosition(pos, dur), pos);
        checkEq("belum pernah diputar mulai dari awal",
                HistoryLogic.resumePosition(0, dur), 0L);
        checkEq("baru mulai tidak dilanjutkan",
                HistoryLogic.resumePosition(2000, dur), 0L);
        checkEq("hampir selesai mulai dari awal",
                HistoryLogic.resumePosition(dur - 5000, dur), 0L);
        checkEq("durasi belum diketahui tetap lanjut",
                HistoryLogic.resumePosition(pos, 0), pos);
        check("posisi tengah disimpan",
                HistoryLogic.shouldStore(pos, dur), true);
        check("posisi akhir tidak disimpan",
                HistoryLogic.shouldStore(dur - 1000, dur), false);
        check("selesai terdeteksi",
                HistoryLogic.isFinished(dur - 1000, dur), true);

        checkEq("teks menit detik", HistoryLogic.describe(pos),
                "menit 29 detik 13");
        checkEq("teks jam menit detik", HistoryLogic.describe(dur),
                "1 jam 42 menit 12 detik");
        checkEq("teks detik saja", HistoryLogic.describe(45000), "detik 45");
        checkEq("baris riwayat lengkap",
                HistoryLogic.historyLine(pos, dur),
                "Terakhir diputar di menit 29 detik 13 dari 1 jam 42 menit 12 detik");
        checkEq("baris riwayat tanpa durasi",
                HistoryLogic.historyLine(pos, 0),
                "Terakhir diputar di menit 29 detik 13");
        checkEq("tanpa posisi tidak ada baris riwayat",
                HistoryLogic.historyLine(0, dur), null);
        check("progress thumbnail setengah",
                Math.abs(HistoryLogic.progressFraction(dur / 2, dur) - 0.5f) < 0.01f,
                true);
        check("progress tanpa durasi tidak diketahui",
                HistoryLogic.progressFraction(pos, 0) < 0, true);

        // --- Orientasi: klik tidak miring, sensor yang memiringkan ---
        checkEq("tegak portrait", OrientationLogic.classify(0),
                OrientationLogic.Tilt.PORTRAIT);
        checkEq("miring kanan landscape", OrientationLogic.classify(90),
                OrientationLogic.Tilt.LANDSCAPE);
        checkEq("miring kiri landscape", OrientationLogic.classify(270),
                OrientationLogic.Tilt.LANDSCAPE);
        checkEq("terbalik portrait", OrientationLogic.classify(180),
                OrientationLogic.Tilt.PORTRAIT);
        checkEq("miring tanggung zona mati", OrientationLogic.classify(45),
                OrientationLogic.Tilt.NONE);
        checkEq("telentang tidak diketahui", OrientationLogic.classify(-1),
                OrientationLogic.Tilt.NONE);

        // Sensor gyro DIMATIKAN (Kas): HP dimiringkan tidak mengubah
        // apa pun; layar hanya miring lewat tombol fullscreen manual.
        OrientationLogic o = new OrientationLogic();
        check("klik saat tegak tidak miring",
                o.onTilt(OrientationLogic.Tilt.PORTRAIT, true), false);
        check("HP miring tidak jadi fullscreen",
                o.onTilt(OrientationLogic.Tilt.LANDSCAPE, true), false);
        check("tetap portrait walau HP miring", o.isFullscreen(), false);
        check("tombol manual masuk fullscreen", o.onManualToggle(), true);
        check("fullscreen dari tombol manual", o.isFullscreen(), true);
        check("HP ditegakkan tidak keluar fullscreen",
                o.onTilt(OrientationLogic.Tilt.PORTRAIT, true), false);
        check("tetap fullscreen sampai tombol ditekan", o.isFullscreen(), true);
        check("tombol manual keluar fullscreen", o.onManualToggle(), false);
        check("kembali portrait dari tombol manual", o.isFullscreen(), false);
        check("sensor tetap diam sesudah manual",
                o.onTilt(OrientationLogic.Tilt.LANDSCAPE, true), false);

        // Streaming progresif: buffer awal kecil, langsung mulai.
        check("buffer awal mulai <= 500ms",
                StreamLogic.BUFFER_FOR_PLAYBACK_MS <= 500, true);
        check("buffer sesudah rebuffer <= 1 detik",
                StreamLogic.BUFFER_AFTER_REBUFFER_MS <= 1000, true);
        check("buffer ke depan dibatasi <= 20 detik",
                StreamLogic.MAX_BUFFER_MS <= 20000, true);
        check("buffer minimum kecil",
                StreamLogic.MIN_BUFFER_MS <= 3000, true);

        if (failures > 0) {
            System.out.println("HistoryOrientationTest: " + failures + " FAIL");
            System.exit(1);
        }
        System.out.println("HistoryOrientationTest: ALL PASS");
    }
}
