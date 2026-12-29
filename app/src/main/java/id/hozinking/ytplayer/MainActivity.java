package id.hozinking.ytplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.LruCache;
import android.util.Rational;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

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
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Player Video: putar video dari URL sendiri (.mp4/.webm/.m3u8/.mpd).
 * Tata letak mengikuti pola aplikasi video asli: bagian Tambahkan URL di atas,
 * player 16:9 dengan kontrol menempel di bawahnya, lalu daftar URL sendiri
 * dan riwayat. Tanpa video contoh, tanpa emoji.
 */
public class MainActivity extends Activity {
    // Warna dan ukuran berasal dari DesignTokens (satu tempat).
    static final int BG = DesignTokens.BG;
    static final int SURFACE = DesignTokens.SURFACE;
    static final int CHIP = DesignTokens.CHIP;
    static final int DIVIDER = DesignTokens.DIVIDER;
    static final int TEXT = DesignTokens.TEXT;
    static final int MUTED = DesignTokens.MUTED;
    static final int RED = DesignTokens.RED;

    ExoPlayer player;
    SimpleCache mediaCache;
    PlayerView playerView;
    PlayerBox playerBox;
    LinearLayout headerBox, nowBox, myListBox, historyBox;
    ScrollView scroll;
    View controls, emptyOverlay, errorOverlay;
    TextView titleView, metaView, timeView, seekFlash, liveBadge;
    TextView loopChip, errorText, autoFitBtn, bufferInfo;
    IconView centerIcon, playBtn, speedBtn, qualityBtn;
    FrameLayout rootFrame;
    LinearLayout undoBar;
    TextView undoText;
    FsIcon fsBtn;
    EditText urlInput;
    SeekBar progress;
    ProgressBar spinner;
    TextView fab;
    ProgressBar pullIndicator;
    float pullDownY = -1;
    AlertDialog addDialog;
    Handler handler = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    Toast toast;

    boolean fullscreen, controlsShown = true, scrubbing, loop;
    String currentUrl = "", currentTitle = "";
    // Sensor gyro DIMATIKAN: layar hanya miring lewat tombol
    // fullscreen manual, klik video dan kemiringan HP tidak memiringkan.
    final OrientationLogic orientationLogic = new OrientationLogic();
    boolean scrolling, addDialogOpen;
    float speed = 1f;
    int tickCount;
    int videoMode = VideoFitLogic.MODE_FIT;
    double videoOffsetY;

    // Thumbnail frame video untuk daftar/riwayat: cache berkas + memori.
    final ExecutorService thumbExecutor = Executors.newFixedThreadPool(3);
    final Set<String> thumbLoading =
            Collections.synchronizedSet(new HashSet<>());
    final Set<String> thumbCaptured =
            Collections.synchronizedSet(new HashSet<>());
    // Cache thumbnail memori dibatasi byte (maks 16 MB), bukan jumlah.
    final LruCache<String, Bitmap> thumbCache =
            new LruCache<String, Bitmap>(16 * 1024 * 1024) {
                @Override protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };
    String lastRenderedSignature;
    DefaultBandwidthMeter bandwidthMeter;
    Runnable pendingUndoExpire;
    String undoKey, undoLine, undoUrl;
    int undoIndex;
    long undoPos, undoDur;

    final Runnable showFabAfterScroll = () -> {
        scrolling = false;
        updateFab();
    };

    final Runnable ticker = new Runnable() {
        @Override public void run() {
            updateProgress();
            if (++tickCount % 20 == 0) savePosition();
            handler.postDelayed(this, 250);
        }
    };
    final Runnable hideControls = () -> setControls(false);

    // Logika sentuh: double tap hanya seek, single tap kontrol/tombol tengah.
    final TouchLogic touchLogic = new TouchLogic();
    final Runnable flushPendingTap = () -> handleTouchAction(
            touchLogic.poll(SystemClock.uptimeMillis()));

    /**
     * Player selalu 16:9 di portrait, penuh layar saat fullscreen landscape.
     *
     * Sentuhan ditangani di sini, sebelum anak-anaknya: tap di area video
     * tidak pernah sampai ke tombol tengah/tombol play, jadi tap kedua dari
     * double tap tidak bisa berubah jadi pause. Tap di area kontrol bawah
     * (tombol + progress) diteruskan seperti biasa.
     */
    class PlayerBox extends FrameLayout {
        PlayerBox() { super(MainActivity.this); }

        float downX, downY, lastY;
        long downTime;
        boolean trackingTap, draggingVideo;

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            post(() -> applyVideoTransform());
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (currentUrl.isEmpty()
                    || emptyOverlay.getVisibility() == View.VISIBLE
                    || errorOverlay.getVisibility() == View.VISIBLE)
                return super.dispatchTouchEvent(e);
            // Tombol Auto Pas di pojok kanan atas player tetap bisa ditekan.
            if (autoFitBtn != null
                    && autoFitBtn.getVisibility() == View.VISIBLE
                    && e.getX() >= autoFitBtn.getLeft()
                    && e.getX() <= autoFitBtn.getRight()
                    && e.getY() >= autoFitBtn.getTop()
                    && e.getY() <= autoFitBtn.getBottom()) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    touchLogic.cancelPending();
                    handler.removeCallbacks(flushPendingTap);
                }
                return super.dispatchTouchEvent(e);
            }
            // Area kontrol bawah: tombol dan progress tetap bisa ditekan.
            if (controlsShown && controls.getVisibility() == View.VISIBLE
                    && e.getY() >= getHeight() - controls.getHeight()) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    touchLogic.cancelPending();
                    handler.removeCallbacks(flushPendingTap);
                }
                return super.dispatchTouchEvent(e);
            }
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    lastY = e.getY();
                    downTime = e.getEventTime();
                    trackingTap = true;
                    draggingVideo = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (trackingTap && (Math.abs(e.getX() - downX) > dp(24)
                            || Math.abs(e.getY() - downY) > dp(24))) {
                        trackingTap = false;
                        // Fullscreen terkunci dan portrait mode Pas/Penuh
                        // terkunci pas di bingkai: geser jari tidak
                        // menggeser video/halaman. Geser hanya mode Crop.
                        draggingVideo = ScrollLockLogic.canDragVideo(
                                fullscreen, isInPictureInPictureMode(),
                                videoMode);
                    }
                    // Geser video naik/turun langsung dengan jari.
                    if (draggingVideo && getHeight() > 0) {
                        videoOffsetY = VideoFitLogic.moved(videoOffsetY,
                                (e.getY() - lastY) / getHeight(), currentVideoScale());
                        applyVideoTransform();
                    }
                    lastY = e.getY();
                    return true;
                case MotionEvent.ACTION_UP:
                    if (trackingTap && e.getEventTime() - downTime < 400) {
                        boolean left = e.getX() < getWidth() / 2f;
                        boolean inCenter = centerIcon.getVisibility() == View.VISIBLE
                                && e.getX() >= centerIcon.getLeft()
                                && e.getX() <= centerIcon.getRight()
                                && e.getY() >= centerIcon.getTop()
                                && e.getY() <= centerIcon.getBottom();
                        TouchLogic.Action action = touchLogic.onTap(
                                e.getEventTime(), left, inCenter);
                        if (action != TouchLogic.Action.NONE) {
                            handler.removeCallbacks(flushPendingTap);
                            handleTouchAction(action);
                        } else {
                            handler.removeCallbacks(flushPendingTap);
                            handler.postDelayed(flushPendingTap,
                                    TouchLogic.DOUBLE_TAP_WINDOW_MS + 20);
                        }
                    }
                    if (draggingVideo) saveVideoPosition();
                    trackingTap = false;
                    draggingVideo = false;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    trackingTap = false;
                    draggingVideo = false;
                    return true;
                default:
                    return true;
            }
        }
        @Override protected void onMeasure(int wSpec, int hSpec) {
            if (!fullscreen && !isInPictureInPictureMode()) {
                int w = MeasureSpec.getSize(wSpec);
                super.onMeasure(wSpec,
                        MeasureSpec.makeMeasureSpec(w * 9 / 16, MeasureSpec.EXACTLY));
            } else {
                super.onMeasure(wSpec, hSpec);
            }
        }
    }

    /** Ikon layar penuh digambar garis putih, bukan emoji. */
    class FsIcon extends View {
        FsIcon() { super(MainActivity.this); }
        @Override protected void onDraw(android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            android.graphics.Paint paint = new android.graphics.Paint(
                    android.graphics.Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.WHITE);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            float w = getWidth(), h = getHeight();
            float m = dp(13), len = dp(7);
            if (!fullscreen) {
                // empat sudut menghadap keluar
                canvas.drawLines(new float[]{
                        m, m + len, m, m, m, m, m + len, m,
                        w - m - len, m, w - m, m, w - m, m, w - m, m + len,
                        w - m, h - m - len, w - m, h - m, w - m, h - m, w - m - len, h - m,
                        m + len, h - m, m, h - m, m, h - m, m, h - m - len}, paint);
            } else {
                // empat sudut menghadap ke dalam
                canvas.drawLines(new float[]{
                        m, m + len, m + len, m + len, m + len, m + len, m + len, m,
                        w - m, m + len, w - m - len, m + len, w - m - len, m + len, w - m - len, m,
                        w - m, h - m - len, w - m - len, h - m - len, w - m - len, h - m - len, w - m - len, h - m,
                        m, h - m - len, m + len, h - m - len, m + len, h - m - len, m + len, h - m}, paint);
            }
        }
    }

    int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    TextView chip(String s) {
        TextView t = tv(s, DesignTokens.TEXT_BODY, TEXT, true);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        pressable(t, CHIP, DesignTokens.RADIUS_LG);
        t.setPadding(dp(DesignTokens.CHIP_PAD_H), dp(DesignTokens.CHIP_PAD_V),
                dp(DesignTokens.CHIP_PAD_H), dp(DesignTokens.CHIP_PAD_V));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(DesignTokens.SPACE_SM);
        t.setLayoutParams(lp);
        return t;
    }

    /** Latar ber-ripple: efek tekan terlihat di semua tombol. */
    RippleDrawable rippleBg(int color, int radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(
                DesignTokens.RIPPLE_LIGHT), round(color, radiusDp),
                round(Color.WHITE, radiusDp));
    }

    /** Tombol ikon vektor 44dp dengan ripple melingkar. */
    IconView iconBtn(IconView.Kind kind, String label,
                     String description) {
        IconView b = new IconView(this, kind);
        b.setLabel(label);
        b.setContentDescription(description);
        b.setBackground(rippleBg(Color.TRANSPARENT,
                DesignTokens.RADIUS_CIRCLE));
        b.setLayoutParams(new LinearLayout.LayoutParams(
                dp(DesignTokens.TOUCH_MIN), dp(DesignTokens.TOUCH_MIN)));
        return b;
    }

    /** Jadikan view teks terasa tombol: ripple, fokus, target sentuh. */
    void pressable(TextView t, int color, int radiusDp) {
        t.setBackground(rippleBg(color, radiusDp));
        t.setClickable(true);
        t.setFocusable(true);
        t.setMinHeight(dp(DesignTokens.TOUCH_MIN));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        CrashGuard.install(this);
        try {
            prefs = getSharedPreferences("ytplayer", MODE_PRIVATE);
            videoMode = prefs.getInt("videoMode", VideoFitLogic.MODE_FIT);
            videoOffsetY = prefs.getFloat("videoOffsetY", 0f);
            speed = StateLogic.validSpeed(prefs.getFloat("speed", 1f));
            loop = prefs.getBoolean("loop", false);
            buildUi();
            initPlayer();
            renderLists();
            String incoming = incomingUrl(getIntent());
            if (incoming != null) handleIncoming(incoming);
            else restoreLastVideo();
            CrashGuard.showPendingCrash(this);
        } catch (Throwable e) {
            try { CrashGuard.writeLog(this, e); } catch (Throwable ignored) {}
            CrashGuard.showDialog(this, "Player Video Error", CrashGuard.logText(e));
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String u = incomingUrl(intent);
        if (u != null) handleIncoming(u);
    }

    String incomingUrl(Intent intent) {
        if (intent == null) return null;
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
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
        urlInput.setText(url);
        urlInput.setSelection(url.length());
        showAddUrlDialog();
        toast("Tautan diterima, ketuk Putar untuk memutar");
    }

    /** Simpan kecepatan, loop, dan video terakhir supaya awet. */
    void savePlaybackState() {
        SharedPreferences.Editor e = prefs.edit()
                .putFloat("speed", speed)
                .putBoolean("loop", loop);
        if (!currentUrl.isEmpty())
            e.putString("lastUrl", currentUrl)
             .putString("lastTitle", currentTitle);
        e.apply();
    }

    /**
     * Pulihkan video terakhir sesudah proses mati: tampil jeda di
     * posisi terakhir dengan judul/meta, tidak autoplay.
     */
    void restoreLastVideo() {
        String url = prefs.getString("lastUrl", "");
        if (!StateLogic.shouldRestoreLast(url, false)) return;
        String title = prefs.getString("lastTitle", "");
        if (title.isEmpty()) title = titleFromUrl(url);
        currentUrl = url;
        currentTitle = title;
        playerBox.setVisibility(View.VISIBLE);
        emptyOverlay.setVisibility(View.GONE);
        errorOverlay.setVisibility(View.GONE);
        updateNowBoxVisibility();
        titleView.setText(title);
        metaView.setText(hostOf(url) + "  •  " + formatOf(url));
        long resume = HistoryLogic.resumePosition(
                prefs.getLong("pos:" + url, 0), prefs.getLong("dur:" + url, 0));
        player.setMediaItem(MediaItem.fromUri(Uri.parse(url)), resume);
        player.setPlaybackSpeed(speed);
        player.setRepeatMode(loop ? Player.REPEAT_MODE_ONE
                : Player.REPEAT_MODE_OFF);
        player.setPlayWhenReady(false);
        player.prepare();
        setControls(true);
        updatePlayIcon();
        renderLists();
    }

    void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        headerBox = new LinearLayout(this);
        headerBox.setOrientation(LinearLayout.VERTICAL);
        headerBox.addView(buildHeader());
        root.addView(headerBox);
        urlInput = buildUrlInput();

        playerBox = new PlayerBox();
        playerBox.setBackgroundColor(Color.BLACK);
        // Beranda dulu seperti YouTube: player baru muncul saat video diputar.
        playerBox.setVisibility(View.GONE);
        playerBox.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        playerView = new PlayerView(this);
        playerView.setUseController(false);
        playerView.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        playerBox.addView(playerView);
        playerBox.addView(buildEmptyOverlay());
        playerBox.addView(buildErrorOverlay());

        spinner = new ProgressBar(this);
        spinner.getIndeterminateDrawable().setColorFilter(RED,
                android.graphics.PorterDuff.Mode.SRC_IN);
        spinner.setVisibility(View.GONE);
        spinner.setLayoutParams(new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER));
        playerBox.addView(spinner);
        bufferInfo = tv("", DesignTokens.TEXT_CAPTION, Color.WHITE, true);
        bufferInfo.setGravity(Gravity.CENTER);
        bufferInfo.setBackground(round(DesignTokens.OVERLAY,
                DesignTokens.RADIUS_LG));
        bufferInfo.setPadding(dp(DesignTokens.CHIP_PAD_H),
                dp(DesignTokens.SPACE_XS), dp(DesignTokens.CHIP_PAD_H),
                dp(DesignTokens.SPACE_XS));
        FrameLayout.LayoutParams bip = new FrameLayout.LayoutParams(-2, -2,
                Gravity.CENTER);
        bip.topMargin = dp(76);
        bufferInfo.setLayoutParams(bip);
        bufferInfo.setVisibility(View.GONE);
        playerBox.addView(bufferInfo);

        centerIcon = new IconView(this, IconView.Kind.PLAY);
        centerIcon.setBackground(round(DesignTokens.OVERLAY,
                DesignTokens.RADIUS_CIRCLE));
        centerIcon.setLayoutParams(new FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER));
        centerIcon.setVisibility(View.GONE);
        // Bukan tombol klik sendiri: single tap tengah ditangani TouchLogic
        // supaya double tap tidak mendarat di sini dan jadi pause.
        centerIcon.setClickable(false);
        centerIcon.setFocusable(false);
        playerBox.addView(centerIcon);

        seekFlash = tv("", 15, Color.WHITE, true);
        seekFlash.setGravity(Gravity.CENTER);
        seekFlash.setBackground(round(0x99000000, 20));
        seekFlash.setPadding(dp(16), dp(8), dp(16), dp(8));
        seekFlash.setVisibility(View.GONE);
        playerBox.addView(seekFlash);

        controls = buildControls();
        controls.setVisibility(View.GONE);
        playerBox.addView(controls);

        // Tombol Auto Pas di pojok kanan atas player: sekali ketuk
        // video langsung ngepas ke bingkai layar (penuh, di tengah).
        autoFitBtn = tv("Auto Pas", 12, Color.WHITE, true);
        autoFitBtn.setGravity(Gravity.CENTER);
        pressable(autoFitBtn, DesignTokens.OVERLAY, DesignTokens.RADIUS_LG);
        autoFitBtn.setPadding(dp(14), dp(9), dp(14), dp(9));
        autoFitBtn.setMinHeight(dp(44));
        FrameLayout.LayoutParams afp = new FrameLayout.LayoutParams(-2, -2,
                Gravity.TOP | Gravity.END);
        afp.topMargin = dp(10);
        afp.rightMargin = dp(10);
        autoFitBtn.setLayoutParams(afp);
        autoFitBtn.setVisibility(View.GONE);
        autoFitBtn.setOnClickListener(v -> autoFit());
        playerBox.addView(autoFitBtn);
        root.addView(playerBox);

        scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout below = new LinearLayout(this);
        below.setOrientation(LinearLayout.VERTICAL);
        below.setPadding(0, dp(6), 0, dp(88));

        nowBox = new LinearLayout(this);
        nowBox.setOrientation(LinearLayout.VERTICAL);
        nowBox.setPadding(dp(16), dp(14), dp(16), dp(4));
        nowBox.setVisibility(View.GONE);
        titleView = tv("", 17, TEXT, true);
        titleView.setMaxLines(2);
        nowBox.addView(titleView);
        metaView = tv("", 12, MUTED, false);
        metaView.setPadding(0, dp(4), 0, dp(12));
        nowBox.addView(metaView);
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView actionsScroll = new HorizontalScrollView(this);
        actionsScroll.setHorizontalScrollBarEnabled(false);
        actionsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        TextView saveChip = chip("Simpan");
        saveChip.setOnClickListener(v -> saveToMyList(currentUrl, currentTitle));
        actions.addView(saveChip);
        TextView shareChip = chip("Bagikan");
        shareChip.setOnClickListener(v -> {
            if (currentUrl.isEmpty()) return;
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, currentUrl);
            startActivity(Intent.createChooser(i, "Bagikan"));
        });
        actions.addView(shareChip);
        TextView pipChip = chip("Miniplayer");
        pipChip.setOnClickListener(v -> enterPip());
        actions.addView(pipChip);
        TextView posChip = chip("Posisi");
        posChip.setOnClickListener(v -> showPositionDialog());
        actions.addView(posChip);
        loopChip = chip(loop ? "Ulangi: Hidup" : "Ulangi: Mati");
        loopChip.setOnClickListener(v -> {
            loop = !loop;
            if (player != null)
                player.setRepeatMode(loop ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
            loopChip.setText(loop ? "Ulangi: Hidup" : "Ulangi: Mati");
            savePlaybackState();
        });
        actions.addView(loopChip);
        actionsScroll.addView(actions);
        nowBox.addView(actionsScroll);
        // Judul + chip tetap terkunci di bawah player (di luar scroll):
        // saat video diputar di portrait yang boleh scroll hanya feed
        // Daftar Saya/Riwayat di bawahnya.
        root.addView(nowBox);

        below.addView(sectionTitle("Daftar Saya", true));
        myListBox = new LinearLayout(this);
        myListBox.setOrientation(LinearLayout.VERTICAL);
        below.addView(myListBox);

        LinearLayout histHead = new LinearLayout(this);
        histHead.setOrientation(LinearLayout.HORIZONTAL);
        histHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView histTitle = tv("Riwayat", 16, TEXT, true);
        histTitle.setPadding(dp(16), 0, 0, 0);
        histTitle.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        histHead.addView(histTitle);
        TextView clearHist = tv("Hapus riwayat", 13, MUTED, true);
        clearHist.setPadding(dp(8), dp(10), dp(16), dp(10));
        pressable(clearHist, Color.TRANSPARENT, DesignTokens.RADIUS_MD);
        clearHist.setOnClickListener(v -> {
            SharedPreferences.Editor e = prefs.edit().remove("history");
            for (String k : prefs.getAll().keySet())
                if (k.startsWith("pos:") || k.startsWith("dur:")) e.remove(k);
            e.apply();
            renderLists();
            toast("Riwayat dihapus");
        });
        histHead.addView(clearHist);
        LinearLayout.LayoutParams hh = new LinearLayout.LayoutParams(-1, -2);
        hh.topMargin = dp(8); hh.bottomMargin = dp(10);
        histHead.setLayoutParams(hh);
        below.addView(histHead);
        historyBox = new LinearLayout(this);
        historyBox.setOrientation(LinearLayout.VERTICAL);
        below.addView(historyBox);

        scroll.addView(below);
        // FAB hilang saat scroll, muncul lagi sesudah berhenti.
        // Tarik dari atas ke bawah seperti Chrome: refresh feed + thumbnail.
        scroll.setOnTouchListener((v, e) -> {
            if (fullscreen || isInPictureInPictureMode()) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pullDownY = scroll.getScrollY() == 0 ? e.getY() : -1;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (pullDownY >= 0 && scroll.getScrollY() == 0) {
                        float dy = e.getY() - pullDownY;
                        if (dy > dp(24) && pullIndicator != null) {
                            pullIndicator.setVisibility(View.VISIBLE);
                            pullIndicator.setTranslationY(
                                    Math.min(dp(72), dy / 2));
                        }
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (pullDownY >= 0 && scroll.getScrollY() == 0
                            && e.getY() - pullDownY > dp(110))
                        refreshFeed();
                    pullDownY = -1;
                    if (pullIndicator != null) {
                        pullIndicator.animate().translationY(0)
                                .setDuration(180)
                                .withEndAction(() -> pullIndicator
                                        .setVisibility(View.GONE))
                                .start();
                    }
                    break;
                default:
                    break;
            }
            return false;
        });
        scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> {
            scrolling = true;
            updateFab();
            handler.removeCallbacks(showFabAfterScroll);
            handler.postDelayed(showFabAfterScroll, 650);
        });
        root.addView(scroll);

        FrameLayout frame = new FrameLayout(this);
        rootFrame = frame;
        frame.setBackgroundColor(BG);
        frame.addView(root);
        fab = tv("+  Tambahkan URL", DesignTokens.TEXT_BUTTON,
                DesignTokens.ON_RED, true);
        fab.setGravity(Gravity.CENTER);
        pressable(fab, RED, DesignTokens.RADIUS_PILL);
        fab.setPadding(dp(20), dp(15), dp(20), dp(15));
        fab.setElevation(dp(6));
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(-2, -2,
                Gravity.BOTTOM | Gravity.END);
        flp.rightMargin = dp(16);
        flp.bottomMargin = dp(20);
        fab.setLayoutParams(flp);
        fab.setOnClickListener(v -> showAddUrlDialog());
        frame.addView(fab);
        pullIndicator = new ProgressBar(this);
        pullIndicator.getIndeterminateDrawable().setColorFilter(RED,
                android.graphics.PorterDuff.Mode.SRC_IN);
        pullIndicator.setBackground(round(SURFACE, DesignTokens.RADIUS_PILL));
        pullIndicator.setPadding(dp(10), dp(10), dp(10), dp(10));
        pullIndicator.setElevation(dp(8));
        pullIndicator.setVisibility(View.GONE);
        FrameLayout.LayoutParams pip = new FrameLayout.LayoutParams(
                dp(48), dp(48), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        pip.topMargin = dp(64);
        pullIndicator.setLayoutParams(pip);
        frame.addView(pullIndicator);
        // Bilah undo hapus: muncul beberapa detik di bawah layar.
        undoBar = new LinearLayout(this);
        undoBar.setOrientation(LinearLayout.HORIZONTAL);
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.setBackground(round(DesignTokens.SURFACE,
                DesignTokens.RADIUS_MD));
        undoBar.setPadding(dp(DesignTokens.SPACE_LG), dp(6),
                dp(DesignTokens.SPACE_SM), dp(6));
        undoBar.setElevation(dp(8));
        undoText = tv("Dihapus", DesignTokens.TEXT_BUTTON, TEXT, false);
        undoText.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        undoBar.addView(undoText);
        TextView undoBtn = tv("Urungkan", DesignTokens.TEXT_BUTTON,
                DesignTokens.LINK, true);
        undoBtn.setGravity(Gravity.CENTER);
        undoBtn.setPadding(dp(DesignTokens.CHIP_PAD_H),
                dp(DesignTokens.CHIP_PAD_V), dp(DesignTokens.CHIP_PAD_H),
                dp(DesignTokens.CHIP_PAD_V));
        pressable(undoBtn, Color.TRANSPARENT, DesignTokens.RADIUS_MD);
        undoBtn.setContentDescription("Urungkan hapus");
        undoBtn.setOnClickListener(v -> runPendingUndo());
        undoBar.addView(undoBtn);
        FrameLayout.LayoutParams ubp = new FrameLayout.LayoutParams(-1, -2,
                Gravity.BOTTOM);
        ubp.leftMargin = dp(DesignTokens.SPACE_LG);
        ubp.rightMargin = dp(DesignTokens.SPACE_LG);
        ubp.bottomMargin = dp(88);
        undoBar.setLayoutParams(ubp);
        undoBar.setVisibility(View.GONE);
        frame.addView(undoBar);
        setContentView(frame);
        updateFab();
    }

    /** Tarik-refresh: muat ulang feed, coba lagi thumbnail yang belum ada. */
    void refreshFeed() {
        thumbCache.evictAll();
        thumbLoading.clear();
        lastRenderedSignature = null;
        renderLists();
        if (!currentUrl.isEmpty() && !thumbFile(currentUrl).exists())
            scheduleThumbCapture();
        toast("Feed dimuat ulang");
    }

    void updateFab() {
        if (fab == null) return;
        boolean show = FabLogic.shouldShow(scrolling, fullscreen,
                isInPictureInPictureMode(), addDialogOpen);
        fab.animate().cancel();
        if (show) {
            fab.setVisibility(View.VISIBLE);
            fab.animate().alpha(1f).translationY(0).setDuration(180).start();
        } else {
            fab.animate().alpha(0f).translationY(dp(72)).setDuration(180)
                    .withEndAction(() -> {
                        if (!FabLogic.shouldShow(scrolling, fullscreen,
                                isInPictureInPictureMode(), addDialogOpen))
                            fab.setVisibility(View.GONE);
                    }).start();
        }
    }

    TextView sectionTitle(String s, boolean first) {
        TextView t = tv(s, 16, TEXT, true);
        t.setPadding(dp(16), 0, dp(16), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(first ? 10 : 8);
        lp.bottomMargin = dp(10);
        t.setLayoutParams(lp);
        return t;
    }

    View buildHeader() {
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(16), dp(12), dp(16), dp(10));
        IconView logo = new IconView(this, IconView.Kind.PLAY);
        logo.setBackground(round(RED, 7));
        logo.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(24)));
        top.addView(logo);
        TextView brand = tv("Player Video", 17, TEXT, true);
        brand.setPadding(dp(9), 0, 0, 0);
        top.addView(brand);
        return top;
    }

    EditText buildUrlInput() {
        EditText input = new EditText(this);
        input.setHint("Tempel URL video di sini");
        input.setHintTextColor(MUTED);
        input.setTextColor(TEXT);
        input.setTextSize(14);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        GradientDrawable inputBg = round(DesignTokens.INPUT_BG, DesignTokens.RADIUS_MD);
        inputBg.setStroke(dp(1), DIVIDER);
        input.setBackground(inputBg);
        input.setPadding(dp(12), dp(11), dp(12), dp(11));
        input.setOnEditorActionListener((v, a, e) -> {
            if (addDialog != null) addDialog.dismiss();
            playFromInput();
            return true;
        });
        return input;
    }

    /** Tambahkan URL dari FAB: dialog input + Tempel/Simpan/Putar. */
    void showAddUrlDialog() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(22), dp(18), dp(22), dp(18));
        card.addView(tv("Tambahkan URL", 17, TEXT, true));
        TextView sub = tv("MP4, WebM, HLS (.m3u8), atau DASH (.mpd)", 12, MUTED, false);
        sub.setPadding(0, dp(3), 0, dp(13));
        card.addView(sub);
        if (urlInput.getParent() != null)
            ((ViewGroup) urlInput.getParent()).removeView(urlInput);
        card.addView(urlInput);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = dp(13);
        row.setLayoutParams(rlp);

        TextView paste = chip("Tempel");
        paste.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipData cd = cm != null ? cm.getPrimaryClip() : null;
            if (cd != null && cd.getItemCount() > 0) {
                String text = String.valueOf(cd.getItemAt(0).coerceToText(this)).trim();
                if (!text.isEmpty()) {
                    urlInput.setText(text);
                    urlInput.setSelection(text.length());
                    return;
                }
            }
            toast("Clipboard kosong");
        });
        row.addView(paste);

        TextView save = chip("Simpan");
        save.setOnClickListener(v -> {
            String u = normalizedInput();
            if (u == null) { toast("Tempel URL video dulu"); return; }
            saveToMyList(u, titleFromUrl(u));
            if (addDialog != null) addDialog.dismiss();
        });
        row.addView(save);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
        row.addView(spacer);

        TextView go = tv("Putar", DesignTokens.TEXT_BUTTON,
                DesignTokens.ON_RED, true);
        go.setGravity(Gravity.CENTER);
        pressable(go, RED, DesignTokens.RADIUS_XL);
        go.setPadding(dp(26), dp(11), dp(26), dp(11));
        go.setMinHeight(dp(44));
        go.setOnClickListener(v -> {
            if (addDialog != null) addDialog.dismiss();
            playFromInput();
        });
        row.addView(go);
        card.addView(row);

        addDialogOpen = true;
        updateFab();
        addDialog = new AlertDialog.Builder(this,
                android.R.style.Theme_Material_Dialog_Alert)
                .setView(card)
                .setOnDismissListener(d -> {
                    addDialogOpen = false;
                    updateFab();
                })
                .show();
        urlInput.requestFocus();
    }

    View buildEmptyOverlay() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        IconView icon = new IconView(this, IconView.Kind.PLAY);
        icon.setBackground(round(RED, DesignTokens.RADIUS_CIRCLE));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(64), dp(64));
        ip.bottomMargin = dp(12);
        icon.setLayoutParams(ip);
        box.addView(icon);
        box.addView(tv("Belum ada video", 15, TEXT, true));
        TextView hint = tv("Ketuk tombol Tambahkan URL, lalu tekan Putar", 12, MUTED, false);
        hint.setPadding(0, dp(4), 0, 0);
        box.addView(hint);
        box.setOnClickListener(v -> showAddUrlDialog());
        emptyOverlay = box;
        return box;
    }

    View buildErrorOverlay() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(24), 0, dp(24), 0);
        box.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        box.setVisibility(View.GONE);
        errorText = tv("", 14, TEXT, false);
        errorText.setGravity(Gravity.CENTER);
        box.addView(errorText);
        TextView retry = tv("Coba lagi", DesignTokens.TEXT_BUTTON,
                DesignTokens.ON_RED, true);
        retry.setGravity(Gravity.CENTER);
        pressable(retry, RED, DesignTokens.RADIUS_XL);
        retry.setPadding(dp(24), dp(11), dp(24), dp(11));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
        rp.topMargin = dp(14);
        retry.setLayoutParams(rp);
        retry.setOnClickListener(v -> {
            if (!currentUrl.isEmpty()) play(currentUrl, currentTitle);
        });
        box.addView(retry);
        errorOverlay = box;
        return box;
    }

    /** Kontrol menempel di tepi bawah player: baris tombol, lalu progress. */
    View buildControls() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable grad = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xB3000000});
        c.setBackground(grad);
        c.setPadding(dp(4), dp(28), dp(4), 0);
        c.setLayoutParams(new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        playBtn = iconBtn(IconView.Kind.PLAY, null, "Putar atau jeda");
        playBtn.setOnClickListener(v -> togglePlay());
        row.addView(playBtn);

        IconView back = iconBtn(IconView.Kind.REW10, null,
                "Mundur 10 detik");
        back.setOnClickListener(v -> seekBy(-10000));
        row.addView(back);
        IconView fwd = iconBtn(IconView.Kind.FWD10, null,
                "Maju 10 detik");
        fwd.setOnClickListener(v -> seekBy(10000));
        row.addView(fwd);

        timeView = tv("0:00 / 0:00", 12, Color.WHITE, false);
        timeView.setPadding(dp(4), 0, 0, 0);
        row.addView(timeView);

        liveBadge = tv("LANGSUNG", 10, Color.WHITE, true);
        liveBadge.setBackground(round(RED, 3));
        liveBadge.setPadding(dp(5), dp(2), dp(5), dp(2));
        liveBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams lb = new LinearLayout.LayoutParams(-2, -2);
        lb.leftMargin = dp(8);
        liveBadge.setLayoutParams(lb);
        row.addView(liveBadge);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
        row.addView(spacer);

        speedBtn = iconBtn(IconView.Kind.SPEED,
                StateLogic.speedLabel(speed), "Kecepatan putar");
        speedBtn.setOnClickListener(v -> showSpeed());
        row.addView(speedBtn);
        qualityBtn = iconBtn(IconView.Kind.QUALITY, "HD",
                "Kualitas video");
        qualityBtn.setOnClickListener(v -> showQuality());
        row.addView(qualityBtn);
        fsBtn = new FsIcon();
        fsBtn.setLayoutParams(new LinearLayout.LayoutParams(
                dp(DesignTokens.TOUCH_MIN), dp(DesignTokens.TOUCH_MIN)));
        fsBtn.setBackground(rippleBg(Color.TRANSPARENT,
                DesignTokens.RADIUS_CIRCLE));
        fsBtn.setClickable(true);
        fsBtn.setFocusable(true);
        fsBtn.setContentDescription("Layar penuh");
        fsBtn.setOnClickListener(v -> setFullscreen(orientationLogic.onManualToggle()));
        row.addView(fsBtn);
        c.addView(row);

        progress = new SeekBar(this);
        progress.setMax(1000);
        // Tipis seperti YouTube: garis 2dp, area sentuh tetap lega
        // lewat padding vertikal, titik scrubber kecil 10dp.
        progress.setPadding(dp(10), dp(9), dp(10), dp(9));
        progress.setMinHeight(dp(2));
        progress.setMaxHeight(dp(2));
        progress.setSplitTrack(false);
        GradientDrawable trackBg = round(0x66FFFFFF, 1);
        trackBg.setSize(-1, dp(2));
        GradientDrawable buffered = round(0x99FFFFFF, 1);
        buffered.setSize(-1, dp(2));
        GradientDrawable played = round(RED, 1);
        played.setSize(-1, dp(2));
        LayerDrawable layers = new LayerDrawable(new android.graphics.drawable.Drawable[]{
                trackBg,
                new ClipDrawable(buffered, Gravity.LEFT, ClipDrawable.HORIZONTAL),
                new ClipDrawable(played, Gravity.LEFT, ClipDrawable.HORIZONTAL)});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.secondaryProgress);
        layers.setId(2, android.R.id.progress);
        progress.setProgressDrawable(layers);
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(RED);
        thumb.setSize(dp(10), dp(10));
        progress.setThumb(thumb);
        // Seekbar HANYA bisa digeser: tap/klik tidak boleh melompat.
        // Sentuhan ditangani sendiri (bukan bawaan SeekBar yang langsung
        // memindah progress saat DOWN); progress baru mengikuti jari
        // sesudah gerakan melewati ambang drag, dan seek terjadi saat
        // jari dilepas. Waktu tujuan tampil selama drag.
        final SeekbarLogic seekbarLogic = new SeekbarLogic(dp(12));
        progress.setOnTouchListener((v, event) -> {
            SeekBar s = (SeekBar) v;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    seekbarLogic.onDown(event.getX(), s.getProgress());
                    scrubbing = true;
                    handler.removeCallbacks(hideControls);
                    if (v.getParent() != null)
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int preview = seekbarLogic.onMove(event.getX(), s.getWidth(),
                            s.getPaddingLeft(), s.getPaddingRight());
                    if (preview >= 0) {
                        s.setProgress(preview);
                        if (player != null && player.getDuration() > 0)
                            timeView.setText(fmt(player.getDuration() * preview / 1000)
                                    + " / " + fmt(player.getDuration()));
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    int target = seekbarLogic.onUp(event.getX(), s.getWidth(),
                            s.getPaddingLeft(), s.getPaddingRight());
                    scrubbing = false;
                    if (target >= 0) {
                        s.setProgress(target);
                        if (player != null && player.getDuration() > 0)
                            player.seekTo(player.getDuration() * target / 1000);
                    }
                    scheduleHide();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    s.setProgress(seekbarLogic.onCancel());
                    scrubbing = false;
                    scheduleHide();
                    return true;
                default:
                    return true;
            }
        });
        c.addView(progress);
        return c;
    }

    void handleTouchAction(TouchLogic.Action action) {
        switch (action) {
            case DOUBLE_LEFT:
                seekBy(-10000);
                flash("-10 detik", true);
                break;
            case DOUBLE_RIGHT:
                seekBy(10000);
                flash("+10 detik", false);
                break;
            case SINGLE_CENTER:
                togglePlay();
                break;
            case SINGLE_CONTROLS:
                setControls(!controlsShown);
                if (controlsShown) scheduleHide();
                break;
            default:
                break;
        }
    }

    void flash(String s, boolean left) {
        seekFlash.setText(s);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2,
                Gravity.CENTER_VERTICAL | (left ? Gravity.LEFT : Gravity.RIGHT));
        lp.leftMargin = dp(28);
        lp.rightMargin = dp(28);
        seekFlash.setLayoutParams(lp);
        seekFlash.setVisibility(View.VISIBLE);
        handler.removeCallbacks(flashHide);
        handler.postDelayed(flashHide, 600);
    }
    final Runnable flashHide = () -> seekFlash.setVisibility(View.GONE);

    void initPlayer() {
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
                    new File(getCacheDir(), "media-cache"),
                    new LeastRecentlyUsedCacheEvictor(StreamLogic.CACHE_BYTES),
                    new StandaloneDatabaseProvider(this));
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
        bandwidthMeter = new DefaultBandwidthMeter.Builder(this)
                .setInitialBitrateEstimate(
                        StreamLogic.INITIAL_BITRATE_ESTIMATE)
                .build();
        player = new ExoPlayer.Builder(this)
                .setLoadControl(loadControl)
                .setBandwidthMeter(bandwidthMeter)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(
                        dataSourceFactory, extractorsFactory)
                        .setLoadErrorHandlingPolicy(retryPolicy))
                .build();
        playerView.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                spinner.setVisibility(state == Player.STATE_BUFFERING
                        && errorOverlay.getVisibility() != View.VISIBLE
                        && PipLogic.showChrome(isInPictureInPictureMode())
                        ? View.VISIBLE : View.GONE);
                updateBufferInfo();
                if (state == Player.STATE_ENDED) setControls(true);
                updatePlayIcon();
                updatePipParams();
            }
            @Override public void onIsPlayingChanged(boolean playing) {
                if (!playing) { savePosition(); renderLists(); }
                updatePlayIcon();
                if (playing) {
                    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    scheduleHide();
                } else {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
                updatePipParams();
                if (playing) scheduleThumbCapture();
            }
            @Override public void onVideoSizeChanged(VideoSize size) {
                applyVideoTransform();
                updatePipParams();
            }
            @Override public void onPlayerError(PlaybackException e) {
                spinner.setVisibility(View.GONE);
                if (bufferInfo != null) bufferInfo.setVisibility(View.GONE);
                errorText.setText(errorMessage(e));
                // Di PiP hanya video yang tampil; sebab error muncul lagi
                // sesudah keluar PiP (onPictureInPictureModeChanged).
                if (!isInPictureInPictureMode()) {
                    errorOverlay.setVisibility(View.VISIBLE);
                    setControls(true);
                }
                updatePipParams();
            }
        });
        handler.post(ticker);
    }

    String errorMessage(PlaybackException e) {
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

    String normalizedInput() {
        String u = urlInput.getText().toString().trim();
        if (u.isEmpty()) return null;
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
        return u;
    }

    void playFromInput() {
        String u = normalizedInput();
        if (u == null) { toast("Tempel URL video dulu"); return; }
        play(u, titleFromUrl(u));
    }

    /**
     * Pencet video: langsung autoplay dan auto lanjut dari posisi terakhir.
     * Layar TIDAK langsung miring; miring mengikuti sensor kemiringan HP.
     */
    void play(String url, String title) {
        if (!url.equals(currentUrl)) savePosition();
        currentUrl = url;
        currentTitle = title;
        playerBox.setVisibility(View.VISIBLE);
        emptyOverlay.setVisibility(View.GONE);
        errorOverlay.setVisibility(View.GONE);
        updateNowBoxVisibility();
        titleView.setText(title);
        metaView.setText(hostOf(url) + "  •  " + formatOf(url));
        saveHistory(url, title);
        renderLists();
        long resume = HistoryLogic.resumePosition(
                prefs.getLong("pos:" + url, 0), prefs.getLong("dur:" + url, 0));
        player.setMediaItem(MediaItem.fromUri(Uri.parse(url)), resume);
        if (resume > 0)
            toast("Lanjut dari " + HistoryLogic.describe(resume));
        player.setPlaybackSpeed(speed);
        player.setRepeatMode(loop ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        savePlaybackState();
        player.setPlayWhenReady(true);
        player.prepare();
        player.play();
        // Klik video tidak memiringkan layar; miring hanya tombol manual.
        setControls(true);
        scheduleHide();
    }

    String formatOf(String url) {
        String u = url.toLowerCase(Locale.US);
        if (u.contains(".m3u8")) return "HLS";
        if (u.contains(".mpd")) return "DASH";
        if (u.contains(".webm")) return "WebM";
        if (u.contains(".mp4")) return "MP4";
        if (u.contains(".mkv")) return "MKV";
        if (u.contains(".mov")) return "MOV";
        return "Video";
    }

    String titleFromUrl(String url) {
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

    String hostOf(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h != null ? h : url;
        } catch (Exception e) {
            return url;
        }
    }

    void togglePlay() {
        if (player == null || currentUrl.isEmpty()) return;
        if (player.isPlaying()) {
            player.pause();
            setControls(true);
        } else {
            if (player.getPlaybackState() == Player.STATE_ENDED) player.seekTo(0);
            player.play();
            scheduleHide();
        }
        updatePlayIcon();
    }

    void updatePlayIcon() {
        boolean playing = player != null && player.isPlaying();
        boolean buffering = player != null
                && player.getPlaybackState() == Player.STATE_BUFFERING;
        playBtn.setKind(playing ? IconView.Kind.PAUSE : IconView.Kind.PLAY);
        centerIcon.setKind(playing ? IconView.Kind.PAUSE : IconView.Kind.PLAY);
        // Tombol tengah play/pause: tampil saat kontrol tampil atau jeda,
        // sembunyi saat buffering (spinner yang tampil) dan di PiP.
        centerIcon.setVisibility(!currentUrl.isEmpty() && !buffering
                && (controlsShown || !playing)
                && errorOverlay.getVisibility() != View.VISIBLE
                && !isInPictureInPictureMode()
                ? View.VISIBLE : View.GONE);
    }

    void seekBy(long ms) {
        if (player == null) return;
        long target = Math.max(0, player.getCurrentPosition() + ms);
        if (player.getDuration() > 0) target = Math.min(target, player.getDuration());
        player.seekTo(target);
    }

    void updateProgress() {
        updateBufferInfo();
        if (player == null || scrubbing || currentUrl.isEmpty()) return;
        long dur = player.getDuration(), pos = player.getCurrentPosition();
        boolean live = dur == C.TIME_UNSET || dur <= 0;
        liveBadge.setVisibility(live
                && player.getPlaybackState() != Player.STATE_IDLE
                ? View.VISIBLE : View.GONE);
        if (!live) {
            progress.setProgress((int) (pos * 1000 / dur));
            progress.setSecondaryProgress((int) (player.getBufferedPosition() * 1000 / dur));
            timeView.setText(fmt(pos) + " / " + fmt(dur));
        } else {
            progress.setProgress(1000);
            progress.setSecondaryProgress(1000);
            timeView.setText(fmt(pos));
        }
    }

    /**
     * Indikator buffering: persen buffer dan perkiraan kecepatan unduh,
     * hanya tampil saat buffering di luar PiP dan tanpa error.
     */
    void updateBufferInfo() {
        if (bufferInfo == null || player == null) return;
        boolean buffering = player.getPlaybackState()
                == Player.STATE_BUFFERING
                && !currentUrl.isEmpty()
                && errorOverlay.getVisibility() != View.VISIBLE
                && PipLogic.showChrome(isInPictureInPictureMode());
        String label = StateLogic.bufferLabel(buffering,
                player.getBufferedPosition(), player.getDuration(),
                bandwidthMeter != null
                        ? bandwidthMeter.getBitrateEstimate() : 0);
        bufferInfo.setText(label);
        bufferInfo.setVisibility(label.isEmpty()
                ? View.GONE : View.VISIBLE);
    }

    String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
                : String.format(Locale.US, "%d:%02d", m, sec);
    }

    void setControls(boolean show) {
        controlsShown = show;
        boolean visible = show && !currentUrl.isEmpty()
                && PipLogic.showChrome(isInPictureInPictureMode());
        controls.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (autoFitBtn != null)
            autoFitBtn.setVisibility(visible ? View.VISIBLE : View.GONE);
        updatePlayIcon();
    }

    /** Judul + chip tetap di portrait, sembunyi fullscreen/PiP/tanpa video. */
    void updateNowBoxVisibility() {
        if (nowBox == null) return;
        nowBox.setVisibility(ScrollLockLogic.nowBoxVisible(
                !currentUrl.isEmpty(), fullscreen,
                isInPictureInPictureMode()) ? View.VISIBLE : View.GONE);
    }

    /** Tombol Auto Pas: video langsung ngepas ke bingkai player. */
    void autoFit() {
        if (currentUrl.isEmpty()) return;
        videoMode = VideoFitLogic.autoFitMode(videoMode);
        videoOffsetY = VideoFitLogic.autoFitOffset(videoOffsetY);
        applyVideoTransform();
        saveVideoPosition();
        toast("Auto Pas: video tampil utuh, tidak terpotong");
        scheduleHide();
    }

    void scheduleHide() {
        handler.removeCallbacks(hideControls);
        if (player != null && player.isPlaying())
            handler.postDelayed(hideControls, 3000);
    }

    void showSpeed() {
        float[] speeds = {0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        String[] labels = new String[speeds.length];
        int checked = 3;
        for (int i = 0; i < speeds.length; i++) {
            labels[i] = speeds[i] == 1f ? "Normal" : speeds[i] + "x";
            if (speeds[i] == speed) checked = i;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Kecepatan pemutaran")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    speed = speeds[which];
                    player.setPlaybackSpeed(speed);
                    speedBtn.setLabel(StateLogic.speedLabel(speed));
                    savePlaybackState();
                    d.dismiss();
                }).show();
    }

    void showQuality() {
        Tracks tracks = player.getCurrentTracks();
        List<String> labels = new ArrayList<>();
        List<Tracks.Group> groups = new ArrayList<>();
        List<Integer> indexes = new ArrayList<>();
        labels.add("Otomatis");
        groups.add(null);
        indexes.add(-1);
        for (Tracks.Group g : tracks.getGroups()) {
            if (g.getType() != C.TRACK_TYPE_VIDEO) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                Format f = g.getTrackFormat(i);
                String label = f.height > 0 ? f.height + "p" : "Video";
                if (f.bitrate > 0) label += "  •  " + (f.bitrate / 1000) + " kbps";
                labels.add(label);
                groups.add(g);
                indexes.add(i);
            }
        }
        if (labels.size() == 1) {
            toast("Kualitas tunggal untuk video ini");
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Kualitas")
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    if (which == 0) {
                        player.setTrackSelectionParameters(
                                player.getTrackSelectionParameters().buildUpon()
                                        .clearOverridesOfType(C.TRACK_TYPE_VIDEO).build());
                        qualityBtn.setLabel("HD");
                        toast("Kualitas otomatis");
                    } else {
                        Tracks.Group g = groups.get(which);
                        player.setTrackSelectionParameters(
                                player.getTrackSelectionParameters().buildUpon()
                                        .setOverrideForType(new TrackSelectionOverride(
                                                g.getMediaTrackGroup(), indexes.get(which)))
                                        .build());
                        qualityBtn.setLabel(labels.get(which)
                                .split(" ")[0]);
                        toast("Kualitas " + labels.get(which));
                    }
                }).show();
    }

    void setFullscreen(boolean fs) {
        orientationLogic.sync(fs);
        fullscreen = fs;
        // Gyro mati: orientasi dikunci manual, landscape hanya dari
        // tombol fullscreen, portrait terkunci tegak.
        setRequestedOrientation(fs
                ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        boolean chrome = PipLogic.showChrome(isInPictureInPictureMode());
        headerBox.setVisibility(chrome && !fs ? View.VISIBLE : View.GONE);
        scroll.setVisibility(chrome && !fs ? View.VISIBLE : View.GONE);
        // Portrait: hanya feed yang scroll. Fullscreen: scroll mati.
        scroll.setEnabled(ScrollLockLogic.feedScrollEnabled(
                !currentUrl.isEmpty(), fs, isInPictureInPictureMode()));
        updateNowBoxVisibility();
        if (fs) {
            scrolling = false;
            pullDownY = -1;
            if (pullIndicator != null)
                pullIndicator.setVisibility(View.GONE);
        }
        playerBox.setLayoutParams(new LinearLayout.LayoutParams(-1,
                fs ? ViewGroup.LayoutParams.MATCH_PARENT
                        : ViewGroup.LayoutParams.WRAP_CONTENT));
        playerBox.requestLayout();
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(fs
                ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                : View.SYSTEM_UI_FLAG_VISIBLE);
        fsBtn.invalidate();
        updateFab();
        playerBox.post(() -> applyVideoTransform());
        if (fs) {
            setControls(true);
            scheduleHide();
        }
    }

    @Override protected void onPause() {
        savePosition();
        super.onPause();
    }

    @Override public void onBackPressed() {
        if (fullscreen) setFullscreen(false);
        else super.onBackPressed();
    }

    // ---- Thumbnail: tangkap frame video untuk daftar/riwayat ----

    File thumbFile(String url) {
        // Thumbnail itu cache: simpan di cacheDir supaya bisa dibersihkan
        // sistem, bukan menumpuk selamanya di filesDir.
        File dir = new File(getCacheDir(), "thumbs");
        if (!dir.exists()) dir.mkdirs();
        File file = new File(dir, ThumbLogic.fileName(url));
        if (!file.exists()) {
            File old = new File(new File(getFilesDir(), "thumbs"),
                    ThumbLogic.fileName(url));
            if (old.exists()) old.renameTo(file);
        }
        return file;
    }

    /** Batasi thumbnail tersimpan: hapus yang paling lama di atas 200. */
    void pruneThumbs() {
        File[] files = new File(getCacheDir(), "thumbs").listFiles();
        if (files == null || files.length <= 200) return;
        java.util.Arrays.sort(files,
                (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < files.length - 200; i++) files[i].delete();
    }

    void loadThumb(ImageView image, String url) {
        image.setTag(url);
        Bitmap cached = thumbCache.get(url);
        if (cached != null) {
            image.setImageBitmap(cached);
            return;
        }
        File file = thumbFile(url);
        if (file.exists() && file.length() > 0) {
            Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (bitmap != null) {
                thumbCache.put(url, bitmap);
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
    void fetchThumb(String url, ImageView image, int attempt) {
        // Thumbnail mengunduh berkas video juga; saat video buffering
        // atau buffer di depannya tipis, tunda supaya jaringan penuh
        // untuk video yang sedang diputar dan loading tidak lama.
        if (attempt < 15 && player != null && !currentUrl.isEmpty()) {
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
        synchronized (thumbLoading) {
            if (!thumbLoading.add(url)) return;
        }
        thumbExecutor.execute(() -> {
            Bitmap frame = null;
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                Map<String, String> headers = new HashMap<>();
                headers.put("User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 "
                                + "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36");
                String host = hostOf(url);
                if (!host.isEmpty()) headers.put("Referer", "https://" + host + "/");
                retriever.setDataSource(url, headers);
                long durationMs = -1;
                String duration = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (duration != null) {
                    durationMs = Long.parseLong(duration);
                    if (durationMs > 0)
                        prefs.edit().putLong("dur:" + url, durationMs).apply();
                }
                long resume = prefs.getLong("pos:" + url, 0);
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
                synchronized (thumbLoading) { thumbLoading.remove(url); }
            }
            if (frame != null) saveThumb(url, frame, image);
        });
    }

    void saveThumb(String url, Bitmap frame, ImageView image) {
        Bitmap small = frame.getWidth() > 640
                ? Bitmap.createScaledBitmap(frame, 640,
                        Math.max(1, frame.getHeight() * 640 / frame.getWidth()), true)
                : frame;
        pruneThumbs();
        try (FileOutputStream out = new FileOutputStream(thumbFile(url))) {
            small.compress(Bitmap.CompressFormat.JPEG, 72, out);
        } catch (Exception ignored) {}
        handler.post(() -> {
            thumbCache.put(url, small);
            if (image != null && url.equals(image.getTag()))
                image.setImageBitmap(small);
            else {
                lastRenderedSignature = null;
                renderLists();
            }
        });
    }

    /**
     * Tangkap frame yang sedang tampil (PixelCopy dari surface player),
     * jadi thumbnail riwayat adalah frame asli video yang diputar,
     * termasuk HLS/DASH yang tidak terbaca retriever.
     */
    void scheduleThumbCapture() {
        captureThumbAttempt(0);
    }

    void captureThumbAttempt(int attempt) {
        String url = currentUrl;
        if (url.isEmpty() || thumbFile(url).exists() || attempt >= 6) return;
        handler.postDelayed(() -> {
            if (!url.equals(currentUrl) || player == null) return;
            if (thumbFile(url).exists()) return;
            SurfaceView surface = findSurface(playerView);
            if (!player.isPlaying() || surface == null
                    || surface.getWidth() == 0) {
                captureThumbAttempt(attempt + 1);
                return;
            }
            Bitmap bitmap = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
            try {
                PixelCopy.request(surface, bitmap, result -> {
                    if (result == PixelCopy.SUCCESS)
                        thumbExecutor.execute(() -> saveThumb(url, bitmap, null));
                    else
                        captureThumbAttempt(attempt + 1);
                }, handler);
            } catch (Exception e) {
                captureThumbAttempt(attempt + 1);
            }
        }, attempt == 0 ? 1200 : 2500);
    }

    SurfaceView findSurface(View view) {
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

    // ---- Posisi video: pas/penuh/crop + geser naik-turun ----

    double currentVideoScale() {
        // Fullscreen memakai Pas (fit/contain) dari PlayerView sendiri,
        // tanpa skala tambahan: video tampil utuh, tidak terpotong.
        if (fullscreen || videoMode != VideoFitLogic.MODE_CROP
                || player == null) return 1.0;
        return VideoFitLogic.cropScale(player.getVideoSize().width,
                player.getVideoSize().height,
                playerBox.getWidth(), playerBox.getHeight());
    }

    void applyVideoTransform() {
        if (playerView == null || playerBox == null) return;
        double scale = currentVideoScale();
        // Fullscreen selalu Pas (fit/contain): video utuh semuanya,
        // sisa ruang hitam bila rasio beda; mode portrait berlaku lagi
        // sesudah keluar fullscreen.
        playerView.setResizeMode(VideoFitLogic.effectiveMode(
                videoMode, fullscreen) == VideoFitLogic.MODE_FILL
                ? AspectRatioFrameLayout.RESIZE_MODE_FILL
                : AspectRatioFrameLayout.RESIZE_MODE_FIT);
        videoOffsetY = VideoFitLogic.moved(videoOffsetY, 0, scale);
        playerView.setScaleX((float) scale);
        playerView.setScaleY((float) scale);
        // Fullscreen: video selalu di tengah, offset portrait tidak ikut.
        playerView.setTranslationY((float) (ScrollLockLogic
                .effectiveOffsetY(videoOffsetY, fullscreen)
                * playerBox.getHeight()));
    }

    void saveVideoPosition() {
        prefs.edit().putInt("videoMode", videoMode)
                .putFloat("videoOffsetY", (float) videoOffsetY).apply();
    }

    void showPositionDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(18), dp(22), dp(14));
        box.addView(tv("Posisi Video", 17, TEXT, true));
        TextView hint = tv("Geser video ke atas/bawah langsung dengan jari juga bisa.",
                12, MUTED, false);
        hint.setPadding(0, dp(3), 0, dp(10));
        box.addView(hint);

        String[] labels = {"Pas (fit)", "Penuh (fill)", "Crop (zoom)"};
        TextView[] rows = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int mode = i;
            rows[i] = tv("", 15, TEXT, false);
            rows[i].setPadding(dp(4), dp(13), dp(4), dp(13));
            rows[i].setOnClickListener(v -> {
                videoMode = mode;
                if (mode != VideoFitLogic.MODE_CROP) videoOffsetY = 0;
                applyVideoTransform();
                saveVideoPosition();
                for (int j = 0; j < labels.length; j++)
                    rows[j].setText((j == videoMode ? "●  " : "○  ") + labels[j]);
            });
            rows[i].setText((i == videoMode ? "●  " : "○  ") + labels[i]);
            box.addView(rows[i]);
        }

        LinearLayout move = new LinearLayout(this);
        move.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = dp(8);
        move.setLayoutParams(mlp);
        TextView up = chip("Naik");
        up.setOnClickListener(v -> moveVideo(-0.05));
        move.addView(up);
        TextView down = chip("Turun");
        down.setOnClickListener(v -> moveVideo(0.05));
        move.addView(down);
        TextView center = chip("Tengah");
        center.setOnClickListener(v -> {
            videoOffsetY = 0;
            applyVideoTransform();
            saveVideoPosition();
        });
        move.addView(center);
        box.addView(move);

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setView(box)
                .setPositiveButton("Tutup", null)
                .show();
    }

    void moveVideo(double dy) {
        videoOffsetY = VideoFitLogic.moved(videoOffsetY, dy, currentVideoScale());
        applyVideoTransform();
        saveVideoPosition();
    }

    /** PiP hanya saat video benar-benar memutar (PipLogic). */
    boolean pipAllowed() {
        return player != null && PipLogic.canEnter(
                !currentUrl.isEmpty(),
                player.isPlaying(),
                player.getPlaybackState() == Player.STATE_ENDED,
                errorOverlay.getVisibility() == View.VISIBLE
                        || player.getPlayerError() != null);
    }

    PictureInPictureParams buildPipParams(boolean autoEnter) {
        int[] aspect = PipLogic.aspect(
                player != null ? player.getVideoSize().width : 0,
                player != null ? player.getVideoSize().height : 0);
        PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder()
                .setAspectRatio(new Rational(aspect[0], aspect[1]));
        Rect rect = new Rect();
        if (playerBox.getGlobalVisibleRect(rect)) builder.setSourceRectHint(rect);
        if (Build.VERSION.SDK_INT >= 31) builder.setAutoEnterEnabled(autoEnter);
        return builder.build();
    }

    /**
     * Samakan parameter PiP dengan keadaan putar: auto-enter (Android 12+)
     * hanya hidup saat video memutar, jadi keluar aplikasi tanpa video
     * tidak pernah masuk PiP.
     */
    void updatePipParams() {
        if (player == null || isInPictureInPictureMode()) return;
        try {
            setPictureInPictureParams(buildPipParams(pipAllowed()));
        } catch (Exception ignored) {}
    }

    void enterPip() {
        if (!pipAllowed()) {
            toast(currentUrl.isEmpty()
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

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        // Android 12+ memakai auto-enter dari updatePipParams; di bawahnya
        // masuk PiP manual di sini, tetap hanya saat video memutar.
        if (Build.VERSION.SDK_INT < 31 && pipAllowed()) enterPip();
    }

    @Override public void onPictureInPictureModeChanged(boolean inPip, Configuration cfg) {
        super.onPictureInPictureModeChanged(inPip, cfg);
        // Di PiP yang tampil hanya video: header + kartu Tambahkan URL,
        // daftar/riwayat, kontrol, dan semua overlay disembunyikan.
        boolean chrome = PipLogic.showChrome(inPip);
        headerBox.setVisibility(chrome && !fullscreen ? View.VISIBLE : View.GONE);
        scroll.setVisibility(chrome && !fullscreen ? View.VISIBLE : View.GONE);
        scroll.setEnabled(ScrollLockLogic.feedScrollEnabled(
                !currentUrl.isEmpty(), fullscreen, inPip));
        updateNowBoxVisibility();
        controls.setVisibility(chrome && controlsShown && !currentUrl.isEmpty()
                ? View.VISIBLE : View.GONE);
        if (autoFitBtn != null)
            autoFitBtn.setVisibility(chrome && controlsShown
                    && !currentUrl.isEmpty() ? View.VISIBLE : View.GONE);
        seekFlash.setVisibility(View.GONE);
        if (inPip) {
            centerIcon.setVisibility(View.GONE);
            spinner.setVisibility(View.GONE);
            if (bufferInfo != null) bufferInfo.setVisibility(View.GONE);
            emptyOverlay.setVisibility(View.GONE);
            errorOverlay.setVisibility(View.GONE);
        } else {
            emptyOverlay.setVisibility(currentUrl.isEmpty()
                    ? View.VISIBLE : View.GONE);
            errorOverlay.setVisibility(player != null
                    && player.getPlayerError() != null ? View.VISIBLE : View.GONE);
            spinner.setVisibility(player != null
                    && player.getPlaybackState() == Player.STATE_BUFFERING
                    && errorOverlay.getVisibility() != View.VISIBLE
                    ? View.VISIBLE : View.GONE);
            updatePlayIcon();
            updatePipParams();
        }
        playerBox.setLayoutParams(new LinearLayout.LayoutParams(-1,
                inPip || fullscreen ? ViewGroup.LayoutParams.MATCH_PARENT
                        : ViewGroup.LayoutParams.WRAP_CONTENT));
        playerBox.requestLayout();
        playerBox.post(() -> applyVideoTransform());
        updateFab();
    }

    void savePosition() {
        if (player == null || currentUrl.isEmpty()) return;
        long pos = player.getCurrentPosition(), dur = player.getDuration();
        SharedPreferences.Editor e = prefs.edit();
        if (dur > 0) e.putLong("dur:" + currentUrl, dur);
        if (HistoryLogic.shouldStore(pos, dur))
            e.putLong("pos:" + currentUrl, pos);
        else if (HistoryLogic.isFinished(pos, dur))
            e.remove("pos:" + currentUrl);
        e.apply();
    }

    void saveToMyList(String url, String title) {
        if (url == null || url.isEmpty()) {
            toast("Tempel URL video dulu");
            return;
        }
        String old = prefs.getString("mylist", "");
        for (String line : old.split("\n"))
            if (line.endsWith("\t" + url)) {
                toast("Sudah ada di Daftar Saya");
                return;
            }
        StringBuilder sb = new StringBuilder();
        sb.append(TitleLogic.sanitizeTitle(title)).append("\t").append(url);
        int count = 1;
        for (String line : old.split("\n")) {
            if (line.isEmpty() || count >= 100) continue;
            sb.append("\n").append(line);
            count++;
        }
        prefs.edit().putString("mylist", sb.toString()).apply();
        renderLists();
        toast("Tersimpan di Daftar Saya");
    }

    void saveHistory(String url, String title) {
        String old = prefs.getString("history", "");
        StringBuilder sb = new StringBuilder();
        sb.append(TitleLogic.sanitizeTitle(title)).append("\t").append(url);
        int count = 1;
        for (String line : old.split("\n")) {
            if (line.isEmpty() || line.endsWith("\t" + url) || count >= 20) continue;
            sb.append("\n").append(line);
            count++;
        }
        String history = sb.toString();
        // Bersihkan posisi/durasi URL yang sudah terdesak keluar riwayat
        // dan tidak ada di Daftar Saya, supaya kunci prefs tidak menumpuk.
        String mylist = prefs.getString("mylist", "");
        SharedPreferences.Editor e = prefs.edit().putString("history", history);
        for (String k : prefs.getAll().keySet()) {
            if (!k.startsWith("pos:") && !k.startsWith("dur:")) continue;
            String u = k.substring(4);
            if (!history.contains("\t" + u) && !mylist.contains("\t" + u))
                e.remove(k);
        }
        e.apply();
    }

    void renderLists() {
        String mylist = prefs.getString("mylist", "");
        String history = prefs.getString("history", "");
        // Tanda tangan isi: data, yang sedang diputar, posisi tiap baris.
        // Bila tidak berubah, daftar tidak dibangun ulang.
        StringBuilder positions = new StringBuilder();
        for (String data : new String[]{mylist, history})
            for (String line : data.split("\n")) {
                String[] parts = line.split("\t", 2);
                if (parts.length != 2) continue;
                positions.append(prefs.getLong("pos:" + parts[1], 0))
                        .append('/').append(prefs.getLong("dur:" + parts[1], 0))
                        .append(';');
            }
        String signature = StateLogic.listSignature(mylist, history,
                currentUrl, positions.toString());
        if (!StateLogic.shouldRender(lastRenderedSignature, signature))
            return;
        lastRenderedSignature = signature;
        renderList(myListBox, mylist, "mylist",
                "Belum ada URL tersimpan. Ketuk Tambahkan URL, lalu tekan Simpan.");
        renderList(historyBox, history, "history",
                "Belum ada riwayat. Video yang kamu putar akan muncul di sini.");
    }

    void renderList(LinearLayout box, String data, String key, String emptyText) {
        if (box == null) return;
        box.removeAllViews();
        boolean any = false;
        for (String line : data.split("\n")) {
            String[] parts = line.split("\t", 2);
            if (parts.length != 2 || parts[1].isEmpty()) continue;
            any = true;
            box.addView(listRow(parts[0], parts[1], key, line));
        }
        if (!any) {
            TextView empty = tv(emptyText, 13, MUTED, false);
            empty.setPadding(dp(16), dp(2), dp(16), dp(18));
            box.addView(empty);
        }
    }

    /** Kotak thumbnail kartu besar: selalu 16:9 selebar layar. */
    class ThumbBox extends FrameLayout {
        ThumbBox() { super(MainActivity.this); }
        @Override protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            super.onMeasure(wSpec,
                    MeasureSpec.makeMeasureSpec(w * 9 / 16, MeasureSpec.EXACTLY));
        }
    }

    /**
     * Kartu video besar seperti beranda YouTube: thumbnail penuh selebar
     * layar, badge durasi, garis progress merah, lalu avatar + judul +
     * meta di bawahnya. Daftar Saya dan Riwayat memakai kartu ini.
     */
    View listRow(String title, String url, String key, String line) {
        LinearLayout card = new LinearLayout(this);
        card.setTag(line);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.bottomMargin = dp(26);
        card.setLayoutParams(clp);

        long pos = prefs.getLong("pos:" + url, 0);
        long dur = prefs.getLong("dur:" + url, 0);

        ThumbBox thumbBox = new ThumbBox();
        thumbBox.setBackgroundColor(SURFACE);
        thumbBox.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        thumbBox.addView(thumb);
        loadThumb(thumb, url);
        if (dur > 0) {
            TextView badge = tv(fmt(dur), 12, Color.WHITE, true);
            badge.setBackground(round(0xCC000000, 4));
            badge.setPadding(dp(5), dp(2), dp(5), dp(2));
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2,
                    Gravity.BOTTOM | Gravity.RIGHT);
            bp.rightMargin = dp(8);
            bp.bottomMargin = dp(8);
            badge.setLayoutParams(bp);
            thumbBox.addView(badge);
        }
        // Garis merah di bawah thumbnail: seberapa jauh terakhir ditonton.
        float frac = HistoryLogic.progressFraction(pos, dur);
        if (frac >= 0 && !url.equals(currentUrl)) {
            View barBg = new View(this);
            barBg.setBackgroundColor(DesignTokens.PROGRESS_BG);
            barBg.setLayoutParams(new FrameLayout.LayoutParams(-1, dp(3),
                    Gravity.BOTTOM));
            thumbBox.addView(barBg);
            View bar = new View(this);
            bar.setBackgroundColor(RED);
            bar.setLayoutParams(new FrameLayout.LayoutParams(dp(4), dp(3),
                    Gravity.BOTTOM | Gravity.LEFT));
            thumbBox.addView(bar);
            thumbBox.post(() -> {
                if (thumbBox.getWidth() > 0)
                    bar.setLayoutParams(new FrameLayout.LayoutParams(
                            Math.max(dp(4), (int) (thumbBox.getWidth() * frac)),
                            dp(3), Gravity.BOTTOM | Gravity.LEFT));
            });
        }
        card.addView(thumbBox);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setPadding(dp(12), dp(12), dp(4), 0);

        // Handle seret di kiri: tahan dan seret naik-turun untuk mengubah
        // urutan daftar, seperti antrean playlist YouTube.
        IconView handle = new IconView(this, IconView.Kind.DRAG);
        handle.setContentDescription("Seret untuk mengubah urutan");
        handle.setLayoutParams(new LinearLayout.LayoutParams(
                dp(DesignTokens.TOUCH_MIN), dp(56)));
        handle.setOnTouchListener(new View.OnTouchListener() {
            float downY, baseTop;
            @Override public boolean onTouch(View v, MotionEvent e) {
                ViewGroup parent = (ViewGroup) card.getParent();
                if (parent == null) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downY = e.getRawY();
                        baseTop = card.getTop();
                        scroll.requestDisallowInterceptTouchEvent(true);
                        card.setElevation(dp(10));
                        card.setBackgroundColor(DesignTokens.SURFACE_DRAG);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dy = e.getRawY() - downY;
                        card.setTranslationY(dy);
                        float center = baseTop + dy + card.getHeight() / 2f;
                        int index = parent.indexOfChild(card);
                        int target = index;
                        for (int i = 0; i < parent.getChildCount(); i++) {
                            View sib = parent.getChildAt(i);
                            if (sib == card || sib.getTag() == null) continue;
                            float sibCenter = sib.getTop() + sib.getHeight() / 2f;
                            if (i < index && center < sibCenter) target = i;
                            if (i > index && center > sibCenter) target = i;
                        }
                        if (target != index) {
                            parent.removeView(card);
                            parent.addView(card, target);
                            // Titik awal baru sesudah bertukar tempat, supaya
                            // kartu tetap mengikuti jari tanpa melompat.
                            float top = 0;
                            for (int i = 0; i < target; i++) {
                                View sib = parent.getChildAt(i);
                                ViewGroup.MarginLayoutParams lp =
                                        (ViewGroup.MarginLayoutParams)
                                                sib.getLayoutParams();
                                top += sib.getHeight() + lp.bottomMargin;
                            }
                            downY += top - baseTop;
                            baseTop = top;
                            card.setTranslationY(e.getRawY() - downY);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        card.animate().translationY(0).setDuration(150).start();
                        card.setElevation(0);
                        card.setBackgroundColor(Color.TRANSPARENT);
                        scroll.requestDisallowInterceptTouchEvent(false);
                        saveOrder(parent, key);
                        return true;
                    default:
                        return false;
                }
            }
        });
        info.addView(handle);

        // Avatar lingkaran berisi huruf awal host, seperti channel.
        String host = hostOf(url);
        TextView avatar = tv(host.isEmpty() ? "V"
                : host.substring(0, 1).toUpperCase(Locale.US),
                16, Color.WHITE, true);
        avatar.setGravity(Gravity.CENTER);
        int[] palette = DesignTokens.AVATAR_PALETTE;
        avatar.setBackground(round(
                palette[Math.abs(host.hashCode()) % palette.length], 20));
        avatar.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        info.addView(avatar);

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(dp(12), 0, 0, 0);
        text.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        TextView t = tv(title, 15, TEXT, false);
        t.setMaxLines(2);
        text.addView(t);
        String meta = host + "  \u2022  " + formatOf(url);
        if (url.equals(currentUrl)) meta += "  \u2022  Sedang diputar";
        String histLine = HistoryLogic.historyLine(pos, dur);
        if (histLine != null && !url.equals(currentUrl))
            meta += "\n" + histLine + "  \u2022  ketuk untuk lanjut";
        TextView m = tv(meta, 12, MUTED, false);
        m.setPadding(0, dp(3), 0, 0);
        m.setMaxLines(3);
        text.addView(m);
        info.addView(text);

        IconView del = iconBtn(IconView.Kind.MENU, null, "Menu video");
        del.setOnClickListener(v -> showRowMenu(title, url, key, line));
        info.addView(del);
        card.addView(info);

        card.setForeground(rippleBg(Color.TRANSPARENT, 0));
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> {
            urlInput.setText(url);
            play(url, title);
            scroll.smoothScrollTo(0, 0);
        });
        return card;
    }

    /** Urutan sesudah diseret disimpan: baca tag baris tiap kartu. */
    void saveOrder(ViewGroup parent, String key) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parent.getChildCount(); i++) {
            Object tag = parent.getChildAt(i).getTag();
            if (tag == null) continue;
            if (sb.length() > 0) sb.append("\n");
            sb.append(tag);
        }
        if (sb.length() > 0) {
            prefs.edit().putString(key, sb.toString()).apply();
            // Urutan di layar sudah benar; samakan tanda tangan supaya
            // render berikutnya tidak membangun ulang tanpa perlu.
            lastRenderedSignature = null;
        }
    }

    /** Menu baris daftar: ⋮ membuka menu, bukan langsung menghapus. */
    void showRowMenu(String title, String url, String key, String line) {
        List<String> items = new ArrayList<>();
        items.add("Putar");
        if ("history".equals(key)) items.add("Simpan ke Daftar Saya");
        items.add("Ubah judul");
        items.add("Salin URL");
        items.add("Hapus");
        new AlertDialog.Builder(this,
                android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(TitleLogic.sanitizeTitle(title))
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    String item = items.get(which);
                    if ("Putar".equals(item)) {
                        urlInput.setText(url);
                        play(url, title);
                        scroll.smoothScrollTo(0, 0);
                    } else if ("Simpan ke Daftar Saya".equals(item)) {
                        saveToMyList(url, title);
                    } else if ("Ubah judul".equals(item)) {
                        showRenameDialog(title, url, key, line);
                    } else if ("Salin URL".equals(item)) {
                        ClipboardManager cm = (ClipboardManager)
                                getSystemService(CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(
                                ClipData.newPlainText("URL video", url));
                        toast("URL disalin");
                    } else if ("Hapus".equals(item)) {
                        deleteRowWithUndo(title, url, key, line);
                    }
                }).show();
    }

    void showRenameDialog(String title, String url, String key, String line) {
        EditText input = new EditText(this);
        input.setText(title);
        input.setSelection(input.getText().length());
        input.setSingleLine(true);
        input.setTextColor(TEXT);
        input.setPadding(dp(DesignTokens.SPACE_LG), dp(DesignTokens.SPACE_MD),
                dp(DesignTokens.SPACE_LG), dp(DesignTokens.SPACE_MD));
        new AlertDialog.Builder(this,
                android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Ubah judul")
                .setView(input)
                .setPositiveButton("Simpan", (d, w) -> {
                    String newTitle = TitleLogic.sanitizeTitle(
                            input.getText().toString());
                    prefs.edit().putString(key, StateLogic.renameLine(
                            prefs.getString(key, ""), line, newTitle)).apply();
                    if (url.equals(currentUrl)) {
                        currentTitle = newTitle;
                        titleView.setText(newTitle);
                        savePlaybackState();
                    }
                    renderLists();
                    toast("Judul diubah");
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /**
     * Hapus baris dengan undo beberapa detik: baris, posisi, dan durasi
     * dipulihkan di tempat semula bila Urungkan diketuk. Thumbnail baru
     * benar-benar dihapus sesudah masa undo lewat.
     */
    void deleteRowWithUndo(String title, String url, String key, String line) {
        String data = prefs.getString(key, "");
        undoKey = key;
        undoLine = line;
        undoUrl = url;
        undoIndex = StateLogic.indexOfLine(data, line);
        undoPos = prefs.getLong("pos:" + url, 0);
        undoDur = prefs.getLong("dur:" + url, 0);
        SharedPreferences.Editor e = prefs.edit()
                .putString(key, StateLogic.removeLine(data, line));
        if ("history".equals(key))
            e.remove("pos:" + url).remove("dur:" + url);
        e.apply();
        renderLists();
        if (undoBar != null) {
            undoText.setText("Dihapus dari "
                    + ("history".equals(key) ? "Riwayat" : "Daftar Saya"));
            undoBar.setVisibility(View.VISIBLE);
        }
        if (pendingUndoExpire != null)
            handler.removeCallbacks(pendingUndoExpire);
        final String expiredUrl = url;
        final String expiredKey = key;
        pendingUndoExpire = () -> {
            if (undoBar != null) undoBar.setVisibility(View.GONE);
            if ("history".equals(expiredKey)
                    && !expiredUrl.equals(currentUrl)) {
                thumbFile(expiredUrl).delete();
                thumbCache.remove(expiredUrl);
            }
            undoLine = null;
        };
        handler.postDelayed(pendingUndoExpire, 5000);
    }

    void runPendingUndo() {
        if (undoLine == null) return;
        if (pendingUndoExpire != null)
            handler.removeCallbacks(pendingUndoExpire);
        SharedPreferences.Editor e = prefs.edit().putString(undoKey,
                StateLogic.insertLineAt(prefs.getString(undoKey, ""),
                        undoLine, undoIndex));
        if ("history".equals(undoKey)) {
            if (undoPos > 0) e.putLong("pos:" + undoUrl, undoPos);
            if (undoDur > 0) e.putLong("dur:" + undoUrl, undoDur);
        }
        e.apply();
        undoLine = null;
        if (undoBar != null) undoBar.setVisibility(View.GONE);
        renderLists();
        toast("Dikembalikan");
    }

    void toast(String s) {
        if (toast != null) toast.cancel();
        toast = Toast.makeText(this, s, Toast.LENGTH_SHORT);
        toast.show();
    }

    @Override protected void onStop() {
        super.onStop();
        savePosition();
        if (!isInPictureInPictureMode() && player != null) player.pause();
    }

    @Override protected void onDestroy() {
        savePosition();
        savePlaybackState();
        handler.removeCallbacksAndMessages(null);
        thumbExecutor.shutdownNow();
        if (player != null) player.release();
        if (mediaCache != null) {
            try { mediaCache.release(); } catch (Exception ignored) {}
            mediaCache = null;
        }
        super.onDestroy();
    }
}
