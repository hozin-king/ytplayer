package id.hozinking.ytplayer;

import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Rational;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.List;

/**
 * Player Video: putar video dari URL sendiri (.mp4/.webm/.m3u8/.mpd).
 *
 * MainActivity tinggal orkestrasi lifecycle dan menyambungkan komponen:
 * PlayerState (satu sumber kebenaran state), LibraryStore (Daftar Saya,
 * riwayat, posisi, migrasi format simpan), PlayerController (ExoPlayer),
 * ThumbnailLoader, PlayerUi (kotak player dan kontrol), dan LibraryUi
 * (header, feed daftar, dialog, FAB). Tanpa video contoh, tanpa emoji.
 */
public class MainActivity extends Activity implements PlayerUi.Host,
        LibraryUi.Host, ThumbnailLoader.Host, PlayerController.Listener {

    final PlayerState state = new PlayerState();
    final Handler handler = new Handler(Looper.getMainLooper());

    LibraryStore store;
    UiKit kit;
    PlayerController controller;
    ThumbnailLoader thumbs;
    PlayerUi playerUi;
    LibraryUi libraryUi;
    Toast toast;

    final Runnable ticker = new Runnable() {
        @Override public void run() {
            playerUi.updateProgress();
            if (++state.tickCount % 20 == 0) savePosition();
            handler.postDelayed(this, 250);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        CrashGuard.install(this);
        try {
            store = new LibraryStore(this);
            store.loadInto(state);
            kit = new UiKit(this);
            controller = new PlayerController();
            thumbs = new ThumbnailLoader(this, handler, store, this);
            playerUi = new PlayerUi(this, kit, state, handler, this);
            libraryUi = new LibraryUi(this, kit, state, handler, store,
                    thumbs, this);
            buildUi();
            controller.init(this, playerUi.playerView, this);
            handler.post(ticker);
            libraryUi.renderLists();
            String incoming = incomingUrl(getIntent());
            if (incoming != null) handleIncoming(incoming);
            else restoreLastVideo();
            CrashGuard.showPendingCrash(this);
        } catch (Throwable e) {
            try { CrashGuard.writeLog(this, e); } catch (Throwable ignored) {}
            CrashGuard.showDialog(this, "Player Video Error",
                    CrashGuard.logText(e));
        }
    }

    /** Susun layar: header, player, judul+chip, feed, FAB, undo. */
    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(DesignTokens.BG);
        root.addView(libraryUi.buildHeaderBox());
        root.addView(playerUi.buildPlayerBox());
        // Judul + chip tetap terkunci di bawah player (di luar scroll):
        // saat video diputar di portrait yang boleh scroll hanya feed
        // Daftar Saya/Riwayat di bawahnya.
        root.addView(libraryUi.buildNowBox());
        root.addView(libraryUi.buildScroll());

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(DesignTokens.BG);
        frame.addView(root);
        frame.addView(libraryUi.buildFab());
        frame.addView(libraryUi.buildPullIndicator());
        frame.addView(libraryUi.buildUndoBar());
        setContentView(frame);
        libraryUi.updateFab();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String u = incomingUrl(intent);
        if (u != null) handleIncoming(u);
    }

    String incomingUrl(Intent intent) {
        if (intent == null) return null;
        if (Intent.ACTION_VIEW.equals(intent.getAction())
                && intent.getData() != null) {
            String u = intent.getData().toString();
            return TitleLogic.isHttpUrl(u) ? u : null;
        }
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            String s = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (s != null) for (String w : s.split("\\s+")) {
                String u = TitleLogic.cleanSharedUrl(w);
                if (TitleLogic.isHttpUrl(u)) return u;
            }
        }
        return null;
    }

    /**
     * Tautan dari aplikasi lain tidak langsung autoplay: URL ditampilkan
     * di dialog Tambahkan URL, diputar hanya setelah pengguna mengetuk
     * Putar. Aplikasi lain tidak bisa memicu putar URL pilihannya sendiri.
     */
    void handleIncoming(String url) {
        libraryUi.urlInput.setText(url);
        libraryUi.urlInput.setSelection(url.length());
        libraryUi.showAddUrlDialog();
        toast("Tautan diterima, ketuk Putar untuk memutar");
    }

    /**
     * Pulihkan video terakhir sesudah proses mati: tampil jeda di
     * posisi terakhir dengan judul/meta, tidak autoplay.
     */
    void restoreLastVideo() {
        String url = store.lastUrl();
        if (!StateLogic.shouldRestoreLast(url, false)) return;
        String title = store.lastTitle();
        if (title.isEmpty()) title = PlayerController.titleFromUrl(url);
        state.currentUrl = url;
        state.currentTitle = title;
        showPlayerChrome(title, url);
        long resume = HistoryLogic.resumePosition(
                store.positionOf(url), store.durationOf(url));
        controller.preparePaused(url, resume, state.speed, state.loop);
        playerUi.setControls(true);
        playerUi.updatePlayIcon();
        libraryUi.renderLists();
    }

    private void showPlayerChrome(String title, String url) {
        playerUi.playerBox.setVisibility(View.VISIBLE);
        playerUi.emptyOverlay.setVisibility(View.GONE);
        playerUi.errorOverlay.setVisibility(View.GONE);
        libraryUi.updateNowBoxVisibility();
        libraryUi.titleView.setText(title);
        libraryUi.metaView.setText(PlayerController.hostOf(url) + "  •  "
                + PlayerController.formatOf(url));
    }

    /**
     * Pencet video: langsung autoplay dan auto lanjut dari posisi terakhir.
     * Layar TIDAK langsung miring; miring hanya tombol fullscreen manual.
     */
    @Override public void play(String url, String title) {
        if (!url.equals(state.currentUrl)) savePosition();
        state.currentUrl = url;
        state.currentTitle = title;
        showPlayerChrome(title, url);
        store.addToHistory(url, title);
        libraryUi.renderLists();
        long resume = HistoryLogic.resumePosition(
                store.positionOf(url), store.durationOf(url));
        if (resume > 0)
            toast("Lanjut dari " + HistoryLogic.describe(resume));
        savePlaybackState();
        controller.play(url, resume, state.speed, state.loop);
        // Klik video tidak memiringkan layar; miring hanya tombol manual.
        playerUi.setControls(true);
        playerUi.scheduleHide();
    }

    @Override public void togglePlay() {
        ExoPlayer player = controller.player();
        if (player == null || state.currentUrl.isEmpty()) return;
        if (player.isPlaying()) {
            player.pause();
            playerUi.setControls(true);
        } else {
            if (player.getPlaybackState() == Player.STATE_ENDED)
                player.seekTo(0);
            player.play();
            playerUi.scheduleHide();
        }
        playerUi.updatePlayIcon();
    }

    void savePosition() {
        ExoPlayer player = controller != null ? controller.player() : null;
        if (player == null || state.currentUrl.isEmpty()) return;
        store.savePosition(state.currentUrl, player.getCurrentPosition(),
                player.getDuration());
    }

    @Override public void saveToMyList(String url, String title) {
        if (url == null || url.isEmpty()) {
            toast("Tempel URL video dulu");
            return;
        }
        if (!store.addToMyList(url, title)) {
            toast("Sudah ada di Daftar Saya");
            return;
        }
        libraryUi.renderLists();
        toast("Tersimpan di Daftar Saya");
    }

    // ---- Callback PlayerController.Listener ----

    @Override public void onPlaybackStateChanged(int playbackState) {
        playerUi.spinner.setVisibility(
                playbackState == Player.STATE_BUFFERING
                        && playerUi.errorOverlay.getVisibility()
                                != View.VISIBLE
                        && PipLogic.showChrome(isInPictureInPictureMode())
                        ? View.VISIBLE : View.GONE);
        playerUi.updateBufferInfo();
        if (playbackState == Player.STATE_ENDED) playerUi.setControls(true);
        playerUi.updatePlayIcon();
        updatePipParams();
    }

    @Override public void onIsPlayingChanged(boolean playing) {
        if (!playing) { savePosition(); libraryUi.renderLists(); }
        playerUi.updatePlayIcon();
        if (playing) {
            getWindow().addFlags(
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            playerUi.scheduleHide();
        } else {
            getWindow().clearFlags(
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        updatePipParams();
        if (playing) thumbs.scheduleCapture(playerUi.playerView);
    }

    @Override public void onVideoSizeChanged(VideoSize size) {
        playerUi.applyVideoTransform();
        updatePipParams();
    }

    @Override public void onPlayerError(PlaybackException e) {
        playerUi.spinner.setVisibility(View.GONE);
        if (playerUi.bufferInfo != null)
            playerUi.bufferInfo.setVisibility(View.GONE);
        playerUi.errorText.setText(PlayerController.errorMessage(e));
        // Di PiP hanya video yang tampil; sebab error muncul lagi
        // sesudah keluar PiP (onPictureInPictureModeChanged).
        if (!isInPictureInPictureMode()) {
            playerUi.errorOverlay.setVisibility(View.VISIBLE);
            playerUi.setControls(true);
        }
        updatePipParams();
    }

    // ---- Callback PlayerUi.Host / LibraryUi.Host / ThumbnailLoader.Host ----

    @Override public ExoPlayer player() {
        return controller != null ? controller.player() : null;
    }

    @Override public long bitrateEstimate() {
        return controller.bitrateEstimate();
    }

    @Override public void seekBy(long ms) {
        controller.seekBy(ms);
    }

    @Override public void showAddUrlDialog() {
        libraryUi.showAddUrlDialog();
    }

    @Override public void retryCurrent() {
        if (!state.currentUrl.isEmpty())
            play(state.currentUrl, state.currentTitle);
    }

    @Override public void saveVideoPosition() {
        store.saveVideoPosition(state);
    }

    @Override public void onSpeedChanged() {
        controller.setSpeed(state.speed);
        savePlaybackState();
    }

    @Override public List<PlayerController.QualityOption> qualityOptions() {
        return controller.qualityOptions();
    }

    @Override public void applyQuality(
            PlayerController.QualityOption option) {
        controller.applyQuality(option);
    }

    @Override public void enterPip() {
        if (!pipAllowed()) {
            toast(state.currentUrl.isEmpty()
                    ? "Putar video dulu"
                    : "Miniplayer hanya saat video memutar");
            return;
        }
        try {
            enterPictureInPictureMode(buildPipParams(true));
        } catch (Exception e) {
            toast("Miniplayer tidak didukung");
        }
    }

    @Override public void showPositionDialog() {
        playerUi.showPositionDialog();
    }

    @Override public void onLoopToggled() {
        controller.setLoop(state.loop);
    }

    @Override public void savePlaybackState() {
        store.savePlaybackState(state);
    }

    @Override public void clearThumbMemory() {
        thumbs.clearMemory();
    }

    @Override public void maybeCaptureThumb() {
        if (!state.currentUrl.isEmpty() && !thumbs.exists(state.currentUrl))
            thumbs.scheduleCapture(playerUi.playerView);
    }

    @Override public void removeThumb(String url) {
        thumbs.remove(url);
    }

    @Override public String currentUrl() {
        return state.currentUrl;
    }

    @Override public String hostOf(String url) {
        return PlayerController.hostOf(url);
    }

    @Override public void onThumbnailSaved() {
        libraryUi.forceRenderLists();
    }

    @Override public void toast(String message) {
        if (toast != null) toast.cancel();
        toast = Toast.makeText(this, message, Toast.LENGTH_SHORT);
        toast.show();
    }

    // ---- Fullscreen dan PiP ----

    @Override public void setFullscreen(boolean fs) {
        state.orientationLogic.sync(fs);
        state.fullscreen = fs;
        // Gyro mati: orientasi dikunci manual, landscape hanya dari
        // tombol fullscreen, portrait terkunci tegak.
        setRequestedOrientation(fs
                ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        boolean chrome = PipLogic.showChrome(isInPictureInPictureMode());
        libraryUi.headerBox.setVisibility(
                chrome && !fs ? View.VISIBLE : View.GONE);
        libraryUi.scroll.setVisibility(
                chrome && !fs ? View.VISIBLE : View.GONE);
        // Portrait: hanya feed yang scroll. Fullscreen: scroll mati.
        libraryUi.scroll.setEnabled(ScrollLockLogic.feedScrollEnabled(
                !state.currentUrl.isEmpty(), fs,
                isInPictureInPictureMode()));
        libraryUi.updateNowBoxVisibility();
        if (fs) {
            state.scrolling = false;
            state.pullDownY = -1;
            if (libraryUi.pullIndicator != null)
                libraryUi.pullIndicator.setVisibility(View.GONE);
        }
        playerUi.playerBox.setLayoutParams(new LinearLayout.LayoutParams(-1,
                fs ? ViewGroup.LayoutParams.MATCH_PARENT
                        : ViewGroup.LayoutParams.WRAP_CONTENT));
        playerUi.playerBox.requestLayout();
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(fs
                ? View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                : View.SYSTEM_UI_FLAG_VISIBLE);
        playerUi.fsBtn.invalidate();
        libraryUi.updateFab();
        playerUi.playerBox.post(() -> playerUi.applyVideoTransform());
        if (fs) {
            playerUi.setControls(true);
            playerUi.scheduleHide();
        }
    }

    /** PiP hanya saat video benar-benar memutar (PipLogic). */
    boolean pipAllowed() {
        ExoPlayer player = controller.player();
        return player != null && PipLogic.canEnter(
                !state.currentUrl.isEmpty(),
                player.isPlaying(),
                player.getPlaybackState() == Player.STATE_ENDED,
                playerUi.errorOverlay.getVisibility() == View.VISIBLE
                        || player.getPlayerError() != null);
    }

    PictureInPictureParams buildPipParams(boolean autoEnter) {
        ExoPlayer player = controller.player();
        int[] aspect = PipLogic.aspect(
                player != null ? player.getVideoSize().width : 0,
                player != null ? player.getVideoSize().height : 0);
        PictureInPictureParams.Builder builder =
                new PictureInPictureParams.Builder()
                        .setAspectRatio(new Rational(aspect[0], aspect[1]));
        Rect rect = new Rect();
        if (playerUi.playerBox.getGlobalVisibleRect(rect))
            builder.setSourceRectHint(rect);
        if (Build.VERSION.SDK_INT >= 31)
            builder.setAutoEnterEnabled(autoEnter);
        return builder.build();
    }

    /**
     * Samakan parameter PiP dengan keadaan putar: auto-enter (Android 12+)
     * hanya hidup saat video memutar, jadi keluar aplikasi tanpa video
     * tidak pernah masuk PiP.
     */
    void updatePipParams() {
        if (controller.player() == null || isInPictureInPictureMode())
            return;
        try {
            setPictureInPictureParams(buildPipParams(pipAllowed()));
        } catch (Exception ignored) {}
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        // Android 12+ memakai auto-enter dari updatePipParams; di bawahnya
        // masuk PiP manual di sini, tetap hanya saat video memutar.
        if (Build.VERSION.SDK_INT < 31 && pipAllowed()) enterPip();
    }

    @Override public void onPictureInPictureModeChanged(boolean inPip,
                                                        Configuration cfg) {
        super.onPictureInPictureModeChanged(inPip, cfg);
        // Di PiP yang tampil hanya video: header, daftar/riwayat, kontrol,
        // dan semua overlay disembunyikan.
        boolean chrome = PipLogic.showChrome(inPip);
        libraryUi.headerBox.setVisibility(
                chrome && !state.fullscreen ? View.VISIBLE : View.GONE);
        libraryUi.scroll.setVisibility(
                chrome && !state.fullscreen ? View.VISIBLE : View.GONE);
        libraryUi.scroll.setEnabled(ScrollLockLogic.feedScrollEnabled(
                !state.currentUrl.isEmpty(), state.fullscreen, inPip));
        libraryUi.updateNowBoxVisibility();
        playerUi.controls.setVisibility(chrome && state.controlsShown
                && !state.currentUrl.isEmpty() ? View.VISIBLE : View.GONE);
        if (playerUi.autoFitBtn != null)
            playerUi.autoFitBtn.setVisibility(chrome && state.controlsShown
                    && !state.currentUrl.isEmpty()
                    ? View.VISIBLE : View.GONE);
        playerUi.seekFlash.setVisibility(View.GONE);
        ExoPlayer player = controller.player();
        if (inPip) {
            playerUi.centerIcon.setVisibility(View.GONE);
            playerUi.spinner.setVisibility(View.GONE);
            if (playerUi.bufferInfo != null)
                playerUi.bufferInfo.setVisibility(View.GONE);
            playerUi.emptyOverlay.setVisibility(View.GONE);
            playerUi.errorOverlay.setVisibility(View.GONE);
        } else {
            playerUi.emptyOverlay.setVisibility(state.currentUrl.isEmpty()
                    ? View.VISIBLE : View.GONE);
            playerUi.errorOverlay.setVisibility(player != null
                    && player.getPlayerError() != null
                    ? View.VISIBLE : View.GONE);
            playerUi.spinner.setVisibility(player != null
                    && player.getPlaybackState() == Player.STATE_BUFFERING
                    && playerUi.errorOverlay.getVisibility()
                            != View.VISIBLE
                    ? View.VISIBLE : View.GONE);
            playerUi.updatePlayIcon();
            updatePipParams();
        }
        playerUi.playerBox.setLayoutParams(new LinearLayout.LayoutParams(-1,
                inPip || state.fullscreen
                        ? ViewGroup.LayoutParams.MATCH_PARENT
                        : ViewGroup.LayoutParams.WRAP_CONTENT));
        playerUi.playerBox.requestLayout();
        playerUi.playerBox.post(() -> playerUi.applyVideoTransform());
        libraryUi.updateFab();
    }

    // ---- Lifecycle ----

    @Override protected void onPause() {
        savePosition();
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (state.fullscreen) setFullscreen(false);
        else super.onBackPressed();
    }

    @Override protected void onStop() {
        super.onStop();
        savePosition();
        ExoPlayer player = controller != null ? controller.player() : null;
        if (!isInPictureInPictureMode() && player != null) player.pause();
    }

    @Override protected void onDestroy() {
        savePosition();
        if (store != null) savePlaybackState();
        handler.removeCallbacksAndMessages(null);
        if (thumbs != null) thumbs.shutdown();
        if (controller != null) controller.release();
        super.onDestroy();
    }
}
