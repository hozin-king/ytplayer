package id.hozinking.ytplayer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.util.LruCache;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Thumbnail frame video untuk daftar/riwayat: cache berkas di cacheDir
 * (maks 200), cache memori LruCache berbasis byte (maks 16 MB),
 * pengambilan frame dari URL di latar belakang, dan tangkapan frame
 * yang sedang tampil lewat PixelCopy.
 */
final class ThumbnailLoader {
    /** Kebutuhan dari pemilik player, eksplisit lewat callback. */
    interface Host {
        ExoPlayer player();
        String currentUrl();
        String hostOf(String url);
        /** Thumbnail baru tersimpan tanpa ImageView terikat: gambar ulang. */
        void onThumbnailSaved();
    }

    private final Context context;
    private final Handler handler;
    private final LibraryStore store;
    private final Host host;

    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Set<String> loading =
            Collections.synchronizedSet(new HashSet<>());
    // Cache thumbnail memori dibatasi byte (maks 16 MB), bukan jumlah.
    private final LruCache<String, Bitmap> memoryCache =
            new LruCache<String, Bitmap>(16 * 1024 * 1024) {
                @Override protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };

    ThumbnailLoader(Context context, Handler handler, LibraryStore store,
                    Host host) {
        this.context = context;
        this.handler = handler;
        this.store = store;
        this.host = host;
    }

    void clearMemory() {
        memoryCache.evictAll();
        loading.clear();
    }

    void remove(String url) {
        thumbFile(url).delete();
        memoryCache.remove(url);
    }

    boolean exists(String url) {
        return thumbFile(url).exists();
    }

    void shutdown() {
        executor.shutdownNow();
    }

    File thumbFile(String url) {
        // Thumbnail itu cache: simpan di cacheDir supaya bisa dibersihkan
        // sistem, bukan menumpuk selamanya di filesDir.
        File dir = new File(context.getCacheDir(), "thumbs");
        if (!dir.exists()) dir.mkdirs();
        File file = new File(dir, ThumbLogic.fileName(url));
        if (!file.exists()) {
            File old = new File(new File(context.getFilesDir(), "thumbs"),
                    ThumbLogic.fileName(url));
            if (old.exists()) old.renameTo(file);
        }
        return file;
    }

    /** Batasi thumbnail tersimpan: hapus yang paling lama di atas 200. */
    private void pruneThumbs() {
        File[] files = new File(context.getCacheDir(), "thumbs").listFiles();
        if (files == null || files.length <= 200) return;
        java.util.Arrays.sort(files,
                (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < files.length - 200; i++) files[i].delete();
    }

    void loadThumb(ImageView image, String url) {
        image.setTag(url);
        Bitmap cached = memoryCache.get(url);
        if (cached != null) {
            image.setImageBitmap(cached);
            return;
        }
        File file = thumbFile(url);
        if (file.exists() && file.length() > 0) {
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (bitmap != null) {
                memoryCache.put(url, bitmap);
                image.setImageBitmap(bitmap);
                return;
            }
            file.delete();
        }
        image.setImageDrawable(null);
        fetchThumb(url, image, 0);
    }

    /**
     * Ambil frame dari URL di latar belakang (video yang belum diputar).
     * Dicoba di beberapa waktu dan cara sampai frame benar-benar dapat:
     * posisi terakhir, detik 10, detik 1, awal; sinkron terdekat lalu
     * sebelumnya. Server film besar sering menolak cara pertama.
     */
    private void fetchThumb(String url, ImageView image, int attempt) {
        // Thumbnail mengunduh berkas video juga; saat video buffering
        // atau buffer di depannya tipis, tunda supaya jaringan penuh
        // untuk video yang sedang diputar dan loading tidak lama.
        ExoPlayer player = host.player();
        if (attempt < 15 && player != null && !host.currentUrl().isEmpty()) {
            boolean buffering =
                    player.getPlaybackState() == Player.STATE_BUFFERING;
            long ahead = player.getBufferedPosition()
                    - player.getCurrentPosition();
            if (StreamLogic.deferThumb(buffering, player.isPlaying(), ahead)) {
                handler.postDelayed(
                        () -> fetchThumb(url, image, attempt + 1), 4000);
                return;
            }
        }
        synchronized (loading) {
            if (!loading.add(url)) return;
        }
        executor.execute(() -> {
            Bitmap frame = null;
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                Map<String, String> headers = new HashMap<>();
                headers.put("User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
                                + "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36");
                String hostName = host.hostOf(url);
                if (!hostName.isEmpty())
                    headers.put("Referer", "https://" + hostName + "/");
                retriever.setDataSource(url, headers);
                long durationMs = -1;
                String duration = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (duration != null) {
                    durationMs = Long.parseLong(duration);
                    if (durationMs > 0)
                        store.saveDuration(url, durationMs);
                }
                long resume = store.positionOf(url);
                long[] timesMs = {resume > 3000 ? resume : 10000,
                        10000, 30000, 1000, 0};
                int[] options = {MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        MediaMetadataRetriever.OPTION_PREVIOUS_SYNC,
                        MediaMetadataRetriever.OPTION_CLOSEST};
                outer:
                for (long t : timesMs) {
                    if (durationMs > 1000 && t >= durationMs) continue;
                    for (int option : options) {
                        try {
                            frame = retriever.getScaledFrameAtTime(t * 1000,
                                    option, 640, 360);
                        } catch (Exception ignored) {
                            frame = null;
                        }
                        if (frame != null) break outer;
                    }
                }
            } catch (Exception ignored) {
            } finally {
                try { retriever.release(); } catch (Exception ignored) {}
                synchronized (loading) { loading.remove(url); }
            }
            if (frame != null) saveThumb(url, frame, image);
        });
    }

    private void saveThumb(String url, Bitmap frame, ImageView image) {
        Bitmap small = frame.getWidth() > 640
                ? Bitmap.createScaledBitmap(frame, 640,
                        Math.max(1, frame.getHeight() * 640 / frame.getWidth()), true)
                : frame;
        pruneThumbs();
        try (FileOutputStream out = new FileOutputStream(thumbFile(url))) {
            small.compress(Bitmap.CompressFormat.JPEG, 72, out);
        } catch (Exception ignored) {}
        handler.post(() -> {
            memoryCache.put(url, small);
            if (image != null && url.equals(image.getTag()))
                image.setImageBitmap(small);
            else host.onThumbnailSaved();
        });
    }

    /**
     * Tangkap frame yang sedang tampil (PixelCopy dari surface player),
     * jadi thumbnail riwayat adalah frame asli video yang diputar,
     * termasuk HLS/DASH yang tidak terbaca retriever.
     */
    void scheduleCapture(PlayerView playerView) {
        captureAttempt(playerView, 0);
    }

    private void captureAttempt(PlayerView playerView, int attempt) {
        String url = host.currentUrl();
        if (url.isEmpty() || thumbFile(url).exists() || attempt >= 6) return;
        handler.postDelayed(() -> {
            ExoPlayer player = host.player();
            if (!url.equals(host.currentUrl()) || player == null) return;
            if (thumbFile(url).exists()) return;
            SurfaceView surface = findSurface(playerView);
            if (!player.isPlaying() || surface == null
                    || surface.getWidth() == 0) {
                captureAttempt(playerView, attempt + 1);
                return;
            }
            Bitmap bitmap = Bitmap.createBitmap(640, 360,
                    Bitmap.Config.ARGB_8888);
            try {
                PixelCopy.request(surface, bitmap, result -> {
                    if (result == PixelCopy.SUCCESS)
                        executor.execute(() -> saveThumb(url, bitmap, null));
                    else
                        captureAttempt(playerView, attempt + 1);
                }, handler);
            } catch (Exception e) {
                captureAttempt(playerView, attempt + 1);
            }
        }, attempt == 0 ? 1200 : 2500);
    }

    private SurfaceView findSurface(View view) {
        if (view instanceof SurfaceView) return (SurfaceView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                SurfaceView found = findSurface(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }
}
