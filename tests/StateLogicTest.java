package id.hozinking.ytplayer;

public class StateLogicTest {
    static int fail = 0;

    static void eq(String name, Object got, Object want) {
        boolean ok = want == null ? got == null : want.equals(got);
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) {
            fail++;
            System.out.println("  got=" + got + " want=" + want);
        }
    }

    public static void main(String[] args) {
        String sig = StateLogic.listSignature("A\thttps://a.id/1",
                "B\thttps://b.id/2", "https://b.id/2", "1000/60000");
        eq("tanda tangan sama tidak render ulang",
                StateLogic.shouldRender(sig, sig), false);
        eq("data berubah render ulang", StateLogic.shouldRender(sig,
                StateLogic.listSignature("A\thttps://a.id/1",
                        "B\thttps://b.id/2", "https://b.id/2", "2000/60000")),
                true);
        eq("sedang diputar berubah render ulang",
                StateLogic.shouldRender(sig, StateLogic.listSignature(
                        "A\thttps://a.id/1", "B\thttps://b.id/2", "", "1000/60000")),
                true);
        eq("render pertama selalu jalan",
                StateLogic.shouldRender(null, sig), true);

        eq("pulihkan video terakhir",
                StateLogic.shouldRestoreLast("https://a.id/v.mp4", false), true);
        eq("tautan masuk menang dari pemulihan",
                StateLogic.shouldRestoreLast("https://a.id/v.mp4", true), false);
        eq("tanpa video terakhir tidak pulih",
                StateLogic.shouldRestoreLast("", false), false);
        eq("url bukan http tidak dipulihkan",
                StateLogic.shouldRestoreLast("file:///x.mp4", false), false);

        eq("kecepatan sah dipertahankan", StateLogic.validSpeed(1.5f), 1.5f);
        eq("kecepatan rusak jadi normal", StateLogic.validSpeed(99f), 1f);
        eq("label kecepatan normal", StateLogic.speedLabel(1f), "1x");
        eq("label kecepatan pecahan", StateLogic.speedLabel(1.25f), "1.25x");
        eq("label kecepatan setengah", StateLogic.speedLabel(0.5f), "0.5x");

        String data = "Satu\thttps://a.id/1\nDua\thttps://a.id/2\nTiga\thttps://a.id/3";
        eq("indeks baris", StateLogic.indexOfLine(data, "Dua\thttps://a.id/2"), 1);
        eq("hapus baris tengah", StateLogic.removeLine(data, "Dua\thttps://a.id/2"),
                "Satu\thttps://a.id/1\nTiga\thttps://a.id/3");
        eq("undo kembali ke posisi semula",
                StateLogic.insertLineAt(
                        "Satu\thttps://a.id/1\nTiga\thttps://a.id/3",
                        "Dua\thttps://a.id/2", 1), data);
        eq("undo di akhir bila indeks lewat",
                StateLogic.insertLineAt("Satu\thttps://a.id/1",
                        "Dua\thttps://a.id/2", 9),
                "Satu\thttps://a.id/1\nDua\thttps://a.id/2");
        eq("ubah judul url tetap",
                StateLogic.renameLine(data, "Dua\thttps://a.id/2", "Judul\tBaru"),
                "Satu\thttps://a.id/1\nJudul Baru\thttps://a.id/2\nTiga\thttps://a.id/3");

        eq("persen buffer", StateLogic.bufferPercent(30000, 60000), 50);
        eq("persen buffer dibatasi", StateLogic.bufferPercent(90000, 60000), 100);
        eq("live tanpa persen", StateLogic.bufferPercent(30000, -1), -1);
        eq("label bitrate Mbps", StateLogic.bitrateLabel(2_500_000), "2.5 Mbps");
        eq("label bitrate kbps", StateLogic.bitrateLabel(600_000), "600 kbps");
        eq("indikator buffering lengkap",
                StateLogic.bufferLabel(true, 30000, 60000, 2_500_000),
                "Memuat 50% • 2.5 Mbps");
        eq("tidak buffering indikator kosong",
                StateLogic.bufferLabel(false, 30000, 60000, 2_500_000), "");

        System.out.println(fail == 0 ? "StateLogicTest: ALL PASS"
                : "StateLogicTest: " + fail + " FAIL");
        if (fail > 0) System.exit(1);
    }
}
