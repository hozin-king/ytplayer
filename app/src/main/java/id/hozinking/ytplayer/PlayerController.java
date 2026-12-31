package id.hozinking.ytplayer;

import android.content.Context;
import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.ui.PlayerView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pemilik ExoPlayer: buffer streaming, cache media disk, retry cepat,
 * kecepatan/loop/kualitas, dan pesan error. Kejadian player diteruskan
 * ke pemilik UI lewat Listener eksplisit.
 */
final class PlayerController {
    interface Listener {
        void onPlaybackStateChanged(int state);
        void onIsPlayingChanged(boolean playing);
        void onVideoSizeChanged(VideoSize size);
        void onPlayerError(PlaybackException error);
    }

    private ExoPlayer player;
    private SimpleCache mediaCache;
    private DefaultBandwidthMeter bandwidthMeter;

    ExoPlayer player() {
        return player;
    }

    long bitrateEstimate() {
        return bandwidthMeter != null
                ? bandwidthMeter.getBitrateEstimate() : 0;
    }

    void init(Context context, PlayerView playerView, Listener listener) {
        // Streaming progresif: buffer awal kecil supaya langsung mulai,
        // sisanya dimuat sedikit-sedikit, tidak memuat semuanya di depan.
        // Loading jangan lama: timeout singkat, retry cepat, cache disk
        // supaya resume/putar ulang tidak unduh dari awal lagi.
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                        StreamLogic.MIN_BUFFER_MS,
                        StreamLogic.MAX_BUFFER_MS,
                        StreamLogic.BUFFER_FOR_PLAYBACK_MS,
                        StreamLogic.BUFFER_AFTER_REBUFFER_MS)
                .setTargetBufferBytes(StreamLogic.TARGET_BUFFER_BYTES)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build();
        DefaultHttpDataSource.Factory httpFactory =
                new DefaultHttpDataSource.Factory()
                        .setConnectTimeoutMs(StreamLogic.CONNECT_TIMEOUT_MS)
                        .setReadTimeoutMs(StreamLogic.READ_TIMEOUT_MS)
                        .setAllowCrossProtocolRedirects(false)
                        .setUserAgent("Mozilla/5.0 (Linux; Android 14) "
                                + "AppleWebKit/537.36 (KHTML, like Gecko) "
                                + "Chrome/120.0 Mobile Safari/537.36");
        DataSource.Factory dataSourceFactory = httpFactory;
        try {
            mediaCache = new SimpleCache(
                    new File(context.getCacheDir(), "media-cache"),
                    new LeastRecentlyUsedCacheEvictor(StreamLogic.CACHE_BYTES),
                    new StandaloneDatabaseProvider(context));
            dataSourceFactory = new CacheDataSource.Factory()
                    .setCache(mediaCache)
                    .setUpstreamDataSourceFactory(httpFactory)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);
        } catch (Exception ignored) {
            // Cache gagal dibuat (mis. folder masih dipakai): putar
            // langsung dari jaringan seperti biasa, jangan crash.
            mediaCache = null;
        }
        // Retry cepat: jeda ratusan ms, bukan menunggu lama tiap gagal.
        LoadErrorHandlingPolicy retryPolicy =
                new DefaultLoadErrorHandlingPolicy(StreamLogic.MIN_RETRY_COUNT) {
                    @Override
                    public long getRetryDelayMsFor(LoadErrorInfo info) {
                        return StreamLogic.retryDelayMs(info.errorCount);
                    }
                };
        // Seek/resume MP4 tanpa indeks di depan tetap cepat.
        DefaultExtractorsFactory extractorsFactory =
                new DefaultExtractorsFactory()
                        .setConstantBitrateSeekingEnabled(true);
        bandwidthMeter = new DefaultBandwidthMeter.Builder(context)
                .setInitialBitrateEstimate(
                        StreamLogic.INITIAL_BITRATE_ESTIMATE)
                .build();
        player = new ExoPlayer.Builder(context)
                .setLoadControl(loadControl)
                .setBandwidthMeter(bandwidthMeter)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(
                        dataSourceFactory, extractorsFactory)
                        .setLoadErrorHandlingPolicy(retryPolicy))
                .build();
        playerView.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                listener.onPlaybackStateChanged(state);
            }
            @Override public void onIsPlayingChanged(boolean playing) {
                listener.onIsPlayingChanged(playing);
            }
            @Override public void onVideoSizeChanged(VideoSize size) {
                listener.onVideoSizeChanged(size);
            }
            @Override public void onPlayerError(PlaybackException e) {
                listener.onPlayerError(e);
            }
        });
    }

    /** Putar URL dari posisi lanjut, autoplay. */
    void play(String url, long resumeMs, float speed, boolean loop) {
        player.setMediaItem(MediaItem.fromUri(Uri.parse(url)), resumeMs);
        player.setPlaybackSpeed(speed);
        player.setRepeatMode(loop ? Player.REPEAT_MODE_ONE
                : Player.REPEAT_MODE_OFF);
        player.setPlayWhenReady(true);
        player.prepare();
        player.play();
    }

    /** Siapkan URL dalam keadaan jeda di posisi lanjut (pemulihan). */
    void preparePaused(String url, long resumeMs, float speed,
                       boolean loop) {
        player.setMediaItem(MediaItem.fromUri(Uri.parse(url)), resumeMs);
        player.setPlaybackSpeed(speed);
        player.setRepeatMode(loop ? Player.REPEAT_MODE_ONE
                : Player.REPEAT_MODE_OFF);
        player.setPlayWhenReady(false);
        player.prepare();
    }

    void setSpeed(float speed) {
        if (player != null) player.setPlaybackSpeed(speed);
    }

    void setLoop(boolean loop) {
        if (player != null)
            player.setRepeatMode(loop ? Player.REPEAT_MODE_ONE
                    : Player.REPEAT_MODE_OFF);
    }

    void seekBy(long ms) {
        if (player == null) return;
        long target = Math.max(0, player.getCurrentPosition() + ms);
        if (player.getDuration() > 0)
            target = Math.min(target, player.getDuration());
        player.seekTo(target);
    }

    /** Pilihan kualitas video yang tersedia untuk dialog pemilih. */
    static final class QualityOption {
        final String label;
        final Tracks.Group group; // null = otomatis
        final int index;

        QualityOption(String label, Tracks.Group group, int index) {
            this.label = label;
            this.group = group;
            this.index = index;
        }
    }

    List<QualityOption> qualityOptions() {
        List<QualityOption> options = new ArrayList<>();
        options.add(new QualityOption("Otomatis", null, -1));
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_VIDEO) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                Format f = g.getTrackFormat(i);
                String label = f.height > 0 ? f.height + "p" : "Video";
                if (f.bitrate > 0)
                    label += "  •  " + (f.bitrate / 1000) + " kbps";
                options.add(new QualityOption(label, g, i));
            }
        }
        return options;
    }

    void applyQuality(QualityOption option) {
        if (option.group == null) {
            player.setTrackSelectionParameters(
                    player.getTrackSelectionParameters().buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                            .build());
        } else {
            player.setTrackSelectionParameters(
                    player.getTrackSelectionParameters().buildUpon()
                            .setOverrideForType(new TrackSelectionOverride(
                                    option.group.getMediaTrackGroup(),
                                    option.index))
                            .build());
        }
    }

    void release() {
        if (player != null) player.release();
        if (mediaCache != null) {
            try { mediaCache.release(); } catch (Exception ignored) {}
            mediaCache = null;
        }
    }

    static String errorMessage(PlaybackException e) {
        int code = e.errorCode;
        if (code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || code == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
            return "Koneksi gagal. Periksa internet, lalu coba lagi.";
        if (code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
            return "Server menolak URL ini. Periksa apakah tautannya masih berlaku.";
        if (code == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
            return "Video tidak ditemukan di URL tersebut.";
        if (code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                || code == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
                || code == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
                || code == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)
            return "Format video tidak didukung. Pakai MP4, WebM, HLS, atau DASH.";
        return "Video gagal diputar (" + e.getErrorCodeName() + ").";
    }

    static String formatOf(String url) {
        String u = url.toLowerCase(Locale.US);
        if (u.contains(".m3u8")) return "HLS";
        if (u.contains(".mpd")) return "DASH";
        if (u.contains(".webm")) return "WebM";
        if (u.contains(".mp4")) return "MP4";
        if (u.contains(".mkv")) return "MKV";
        if (u.contains(".mov")) return "MOV";
        return "Video";
    }

    static String titleFromUrl(String url) {
        try {
            String p = Uri.parse(url).getLastPathSegment();
            if (p == null || p.isEmpty()) return hostOf(url);
            String t = Uri.decode(p).replaceAll("\\.[A-Za-z0-9]+$", "")
                    .replace('_', ' ').replace('-', ' ').trim();
            return t.isEmpty() ? hostOf(url) : t;
        } catch (Exception e) {
            return url;
        }
    }

    static String hostOf(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h != null ? h : url;
        } catch (Exception e) {
            return url;
        }
    }
}
