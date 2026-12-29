package id.hozinking.ytplayer;

public class TitleLogicTest {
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
        eq("judul tab dibersihkan",
                TitleLogic.sanitizeTitle("a\tb"), "a b");
        eq("judul newline dibersihkan",
                TitleLogic.sanitizeTitle("a\nb\r\nc"), "a b c");
        eq("judul kosong jadi Video",
                TitleLogic.sanitizeTitle("  \t "), "Video");
        eq("judul null jadi Video",
                TitleLogic.sanitizeTitle(null), "Video");
        eq("judul normal utuh",
                TitleLogic.sanitizeTitle("Film Bagus 2026"), "Film Bagus 2026");

        eq("url titik akhir dibuang",
                TitleLogic.cleanSharedUrl("https://contoh.id/a.mp4."),
                "https://contoh.id/a.mp4");
        eq("url kurung penutup dibuang",
                TitleLogic.cleanSharedUrl("(https://contoh.id/a.mp4)"),
                "https://contoh.id/a.mp4");
        eq("url kurung sah dipertahankan",
                TitleLogic.cleanSharedUrl("https://contoh.id/a(1).mp4"),
                "https://contoh.id/a(1).mp4");
        eq("url bersih utuh",
                TitleLogic.cleanSharedUrl("https://contoh.id/a.m3u8?x=1"),
                "https://contoh.id/a.m3u8?x=1");

        eq("https sah", TitleLogic.isHttpUrl("https://contoh.id/a.mp4"), true);
        eq("http sah", TitleLogic.isHttpUrl("http://192.168.1.2/a.mp4"), true);
        eq("file ditolak", TitleLogic.isHttpUrl("file:///sdcard/a.mp4"), false);
        eq("content ditolak", TitleLogic.isHttpUrl("content://media/1"), false);
        eq("tanpa host ditolak", TitleLogic.isHttpUrl("https:///a.mp4"), false);
        eq("null ditolak", TitleLogic.isHttpUrl(null), false);

        System.out.println(fail == 0 ? "TitleLogicTest: ALL PASS"
                : "TitleLogicTest: " + fail + " FAIL");
        if (fail > 0) System.exit(1);
    }
}
