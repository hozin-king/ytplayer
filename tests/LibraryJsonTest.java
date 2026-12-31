package id.hozinking.ytplayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class LibraryJsonTest {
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
        // Migrasi format lama judul<TAB>url.
        String legacy = "Satu\thttps://a.id/1\nDua\thttps://a.id/2";
        List<LibraryItem> migrated = LibraryJson.decodeAny(legacy);
        eq("migrasi jumlah item", migrated.size(), 2);
        eq("migrasi judul pertama", migrated.get(0).title, "Satu");
        eq("migrasi url kedua", migrated.get(1).url, "https://a.id/2");
        eq("migrasi addedAt nol", migrated.get(0).addedAt, 0L);

        // Judul berisi tab: tab terakhir memisahkan URL.
        List<LibraryItem> tabTitle = LibraryJson.decodeAny(
                "Judul\tbert tab\thttps://a.id/3");
        eq("judul bert tab utuh", tabTitle.get(0).title, "Judul\tbert tab");
        eq("judul bert tab url benar", tabTitle.get(0).url, "https://a.id/3");

        // Judul kosong, unicode, baris rusak dilewati aman.
        List<LibraryItem> messy = LibraryJson.decodeAny(
                "\thttps://a.id/kosong\n"
                        + "baris rusak tanpa tab\n"
                        + "\n"
                        + "Judul \u2603 salju \u65e5\u672c\thttps://a.id/uni\n"
                        + "Tanpa URL\t\n"
                        + "Terakhir\thttps://a.id/akhir");
        eq("baris rusak dilewati", messy.size(), 3);
        eq("judul kosong dipertahankan", messy.get(0).title, "");
        eq("judul unicode utuh", messy.get(1).title,
                "Judul \u2603 salju \u65e5\u672c");

        // Serialisasi bolak-balik, termasuk karakter yang harus di-escape.
        List<LibraryItem> items = Arrays.asList(
                new LibraryItem("Judul \"berkutip\" \\ miring",
                        "https://a.id/1?x=1&y=2", 111),
                new LibraryItem("Baris\nbaru\ttab", "https://a.id/2", 222),
                new LibraryItem("", "https://a.id/3", 0));
        String json = LibraryJson.encode(items);
        eq("encode menghasilkan JSON array", LibraryJson.isJson(json), true);
        eq("bolak-balik JSON sama", LibraryJson.decode(json), items);
        eq("decodeAny membaca JSON", LibraryJson.decodeAny(json), items);

        // Migrasi sekali jalan aman diulang: encode hasil migrasi,
        // baca lagi, hasilnya sama persis.
        String migratedJson = LibraryJson.encode(migrated);
        eq("migrasi ulang stabil",
                LibraryJson.decodeAny(migratedJson), migrated);
        eq("encode ulang stabil",
                LibraryJson.encode(LibraryJson.decodeAny(migratedJson)),
                migratedJson);

        // Parser toleran: urutan field bebas, field asing, item rusak.
        List<LibraryItem> tolerant = LibraryJson.decode(
                "[{\"url\":\"https://a.id/x\",\"asing\":{\"a\":1},"
                        + "\"addedAt\":42,\"title\":\"X\"},"
                        + "{\"title\":\"tanpa url\"},"
                        + "\"bukan objek\","
                        + "{\"title\":\"Y\",\"url\":\"https://a.id/y\"}]");
        eq("parser toleran jumlah", tolerant.size(), 2);
        eq("parser toleran addedAt", tolerant.get(0).addedAt, 42L);
        eq("data kosong jadi daftar kosong",
                LibraryJson.decodeAny("").size(), 0);
        eq("data null jadi daftar kosong",
                LibraryJson.decodeAny(null).size(), 0);

        // Batas Daftar Saya 100 dan duplikat ditolak.
        List<LibraryItem> big = new ArrayList<>();
        for (int i = 0; i < 100; i++)
            big.add(new LibraryItem("V" + i, "https://a.id/" + i, i));
        List<LibraryItem> capped = LibraryJson.addToMyList(big,
                new LibraryItem("Baru", "https://a.id/baru", 999));
        eq("daftar saya dibatasi 100", capped.size(), 100);
        eq("item baru di depan daftar saya",
                capped.get(0).url, "https://a.id/baru");
        eq("yang paling lama terdesak keluar",
                LibraryJson.containsUrl(capped, "https://a.id/99"), false);
        eq("duplikat daftar saya ditolak",
                LibraryJson.addToMyList(big,
                        new LibraryItem("Lagi", "https://a.id/1", 5)), null);

        // Riwayat dibatasi 20, URL sama pindah ke depan.
        List<LibraryItem> hist = new ArrayList<>();
        for (int i = 0; i < 20; i++)
            hist.add(new LibraryItem("H" + i, "https://h.id/" + i, i));
        List<LibraryItem> hist2 = LibraryJson.addToHistory(hist,
                new LibraryItem("H5 lagi", "https://h.id/5", 100));
        eq("riwayat dibatasi 20", hist2.size(), 20);
        eq("riwayat sama pindah depan", hist2.get(0).title, "H5 lagi");
        eq("riwayat tanpa duplikat",
                LibraryJson.indexOfUrl(hist2.subList(1, hist2.size()),
                        "https://h.id/5"), -1);

        // Hapus, undo, rename di atas struktur baru.
        List<LibraryItem> three = Arrays.asList(
                new LibraryItem("Satu", "https://a.id/1", 1),
                new LibraryItem("Dua", "https://a.id/2", 2),
                new LibraryItem("Tiga", "https://a.id/3", 3));
        int idx = LibraryJson.indexOfUrl(three, "https://a.id/2");
        List<LibraryItem> removed =
                LibraryJson.removeByUrl(three, "https://a.id/2");
        eq("hapus item tengah", removed.size(), 2);
        eq("undo kembali ke posisi semula",
                LibraryJson.insertAt(removed, three.get(idx), idx), three);
        eq("undo indeks lewat ke akhir",
                LibraryJson.insertAt(removed, three.get(idx), 99).get(2),
                three.get(idx));
        List<LibraryItem> renamed =
                LibraryJson.rename(three, "https://a.id/2", "Judul\tBaru");
        eq("rename judul dibersihkan", renamed.get(1).title, "Judul Baru");
        eq("rename url dan addedAt tetap",
                renamed.get(1).url + "/" + renamed.get(1).addedAt,
                "https://a.id/2/2");

        // Urutan hasil seret.
        List<LibraryItem> reordered = LibraryJson.reorder(three,
                Arrays.asList("https://a.id/3", "https://a.id/1",
                        "https://asing.id/x"));
        eq("reorder mengikuti seretan", reordered.size(), 2);
        eq("reorder pertama", reordered.get(0).url, "https://a.id/3");

        System.out.println(fail == 0 ? "LibraryJsonTest: ALL PASS"
                : "LibraryJsonTest: " + fail + " FAIL");
        if (fail > 0) System.exit(1);
    }
}
