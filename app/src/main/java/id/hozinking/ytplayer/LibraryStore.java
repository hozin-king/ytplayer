package id.hozinking.ytplayer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;

/**
 * Penyimpanan lokal: Daftar Saya, riwayat, posisi/durasi per URL, dan
 * state awet (kecepatan, loop, video terakhir, mode/offset video).
 *
 * Daftar disimpan sebagai JSON per item (LibraryJson). Saat pertama
 * dibuka sesudah update, format lama judul&lt;TAB&gt;url dimigrasi
 * otomatis ke JSON di kunci yang sama; data lama tidak hilang dan
 * migrasi aman dijalankan ulang karena JSON terbaca sebagai JSON.
 */
final class LibraryStore {
    static final String KEY_MY_LIST = "mylist";
    static final String KEY_HISTORY = "history";

    private final SharedPreferences prefs;

    LibraryStore(Context context) {
        prefs = context.getSharedPreferences("ytplayer",
                Context.MODE_PRIVATE);
        migrate(KEY_MY_LIST);
        migrate(KEY_HISTORY);
    }

    /** Migrasi sekali jalan per kunci; kunci yang sudah JSON dilewati. */
    private void migrate(String key) {
        String raw = prefs.getString(key, "");
        if (raw == null || raw.trim().isEmpty()
                || LibraryJson.isJson(raw)) return;
        List<LibraryItem> items = LibraryJson.parseLegacy(raw);
        prefs.edit().putString(key, LibraryJson.encode(items)).apply();
    }

    List<LibraryItem> myList() {
        return LibraryJson.decodeAny(prefs.getString(KEY_MY_LIST, ""));
    }

    List<LibraryItem> history() {
        return LibraryJson.decodeAny(prefs.getString(KEY_HISTORY, ""));
    }

    List<LibraryItem> list(String key) {
        return LibraryJson.decodeAny(prefs.getString(key, ""));
    }

    /** Teks JSON tersimpan, untuk tanda tangan render daftar. */
    String rawList(String key) {
        String raw = prefs.getString(key, "");
        return raw == null ? "" : raw;
    }

    void saveList(String key, List<LibraryItem> items) {
        prefs.edit().putString(key, LibraryJson.encode(items)).apply();
    }

    /**
     * Simpan ke Daftar Saya. Mengembalikan false bila URL sudah ada
     * (daftar tidak berubah), true bila tersimpan.
     */
    boolean addToMyList(String url, String title) {
        List<LibraryItem> updated = LibraryJson.addToMyList(myList(),
                new LibraryItem(TitleLogic.sanitizeTitle(title), url,
                        System.currentTimeMillis()));
        if (updated == null) return false;
        saveList(KEY_MY_LIST, updated);
        return true;
    }

    /** Catat riwayat dan bersihkan posisi/durasi yang terdesak keluar. */
    void addToHistory(String url, String title) {
        List<LibraryItem> updated = LibraryJson.addToHistory(history(),
                new LibraryItem(TitleLogic.sanitizeTitle(title), url,
                        System.currentTimeMillis()));
        List<LibraryItem> myList = myList();
        SharedPreferences.Editor e = prefs.edit()
                .putString(KEY_HISTORY, LibraryJson.encode(updated));
        for (String k : prefs.getAll().keySet()) {
            if (!k.startsWith("pos:") && !k.startsWith("dur:")) continue;
            String u = k.substring(4);
            if (!LibraryJson.containsUrl(updated, u)
                    && !LibraryJson.containsUrl(myList, u))
                e.remove(k);
        }
        e.apply();
    }

    /** Hapus riwayat beserta semua posisi/durasi (perilaku lama). */
    void clearHistory() {
        SharedPreferences.Editor e = prefs.edit().remove(KEY_HISTORY);
        for (String k : prefs.getAll().keySet())
            if (k.startsWith("pos:") || k.startsWith("dur:")) e.remove(k);
        e.apply();
    }

    long positionOf(String url) {
        return prefs.getLong("pos:" + url, 0);
    }

    long durationOf(String url) {
        return prefs.getLong("dur:" + url, 0);
    }

    void saveDuration(String url, long durationMs) {
        if (durationMs > 0)
            prefs.edit().putLong("dur:" + url, durationMs).apply();
    }

    /** Simpan posisi lanjut mengikuti aturan HistoryLogic. */
    void savePosition(String url, long positionMs, long durationMs) {
        if (url == null || url.isEmpty()) return;
        SharedPreferences.Editor e = prefs.edit();
        if (durationMs > 0) e.putLong("dur:" + url, durationMs);
        if (HistoryLogic.shouldStore(positionMs, durationMs))
            e.putLong("pos:" + url, positionMs);
        else if (HistoryLogic.isFinished(positionMs, durationMs))
            e.remove("pos:" + url);
        e.apply();
    }

    void removePosition(String url) {
        prefs.edit().remove("pos:" + url).remove("dur:" + url).apply();
    }

    void restorePosition(String url, long positionMs, long durationMs) {
        SharedPreferences.Editor e = prefs.edit();
        if (positionMs > 0) e.putLong("pos:" + url, positionMs);
        if (durationMs > 0) e.putLong("dur:" + url, durationMs);
        e.apply();
    }

    // ---- State awet pemutaran ----

    void loadInto(PlayerState state) {
        state.videoMode = prefs.getInt("videoMode",
                VideoFitLogic.MODE_FIT);
        state.videoOffsetY = prefs.getFloat("videoOffsetY", 0f);
        state.speed = StateLogic.validSpeed(prefs.getFloat("speed", 1f));
        state.loop = prefs.getBoolean("loop", false);
    }

    void savePlaybackState(PlayerState state) {
        SharedPreferences.Editor e = prefs.edit()
                .putFloat("speed", state.speed)
                .putBoolean("loop", state.loop);
        if (!state.currentUrl.isEmpty())
            e.putString("lastUrl", state.currentUrl)
                    .putString("lastTitle", state.currentTitle);
        e.apply();
    }

    String lastUrl() {
        return prefs.getString("lastUrl", "");
    }

    String lastTitle() {
        return prefs.getString("lastTitle", "");
    }

    void saveVideoPosition(PlayerState state) {
        prefs.edit().putInt("videoMode", state.videoMode)
                .putFloat("videoOffsetY", (float) state.videoOffsetY)
                .apply();
    }
}
