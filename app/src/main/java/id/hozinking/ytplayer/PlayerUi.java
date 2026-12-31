package id.hozinking.ytplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import java.util.List;
import java.util.Locale;

/**
 * Tampilan player: kotak 16:9/fullscreen, overlay kosong/error,
 * kontrol bawah (seekbar drag-only), gestur sentuh, indikator
 * buffering, dialog kecepatan/kualitas/posisi video. Aksi yang
 * menyentuh player/penyimpanan diteruskan ke Host eksplisit.
 */
final class PlayerUi {
    interface Host {
        ExoPlayer player();
        long bitrateEstimate();
        void togglePlay();
        void seekBy(long ms);
        void showAddUrlDialog();
        void retryCurrent();
        void setFullscreen(boolean fullscreen);
        void saveVideoPosition();
        void onSpeedChanged();
        List<PlayerController.QualityOption> qualityOptions();
        void applyQuality(PlayerController.QualityOption option);
        void toast(String message);
    }

    private final Activity activity;
    private final UiKit kit;
    private final PlayerState state;
    private final Handler handler;
    private final Host host;

    PlayerBox playerBox;
    PlayerView playerView;
    View controls, emptyOverlay, errorOverlay;
    TextView timeView, seekFlash, liveBadge, errorText, autoFitBtn;
    TextView bufferInfo;
    IconView centerIcon, playBtn, speedBtn, qualityBtn;
    FsIcon fsBtn;
    SeekBar progress;
    ProgressBar spinner;

    private final Runnable hideControls = () -> setControls(false);
    private final Runnable flushPendingTap;

    PlayerUi(Activity activity, UiKit kit, PlayerState state,
             Handler handler, Host host) {
        this.activity = activity;
        this.kit = kit;
        this.state = state;
        this.handler = handler;
        this.host = host;
        this.flushPendingTap = () -> handleTouchAction(
                state.touchLogic.poll(SystemClock.uptimeMillis()));
    }

    /** Bangun kotak player beserta overlay, spinner, dan kontrol. */
    PlayerBox buildPlayerBox() {
        playerBox = new PlayerBox();
        playerBox.setBackgroundColor(Color.BLACK);
        // Beranda dulu seperti YouTube: player baru muncul saat video diputar.
        playerBox.setVisibility(View.GONE);
        playerBox.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        playerView = new PlayerView(activity);
        playerView.setUseController(false);
        playerView.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        playerBox.addView(playerView);
        playerBox.addView(buildEmptyOverlay());
        playerBox.addView(buildErrorOverlay());

        spinner = new ProgressBar(activity);
        spinner.getIndeterminateDrawable().setColorFilter(DesignTokens.RED,
                android.graphics.PorterDuff.Mode.SRC_IN);
        spinner.setVisibility(View.GONE);
        spinner.setLayoutParams(new FrameLayout.LayoutParams(
                kit.dp(52), kit.dp(52), Gravity.CENTER));
        playerBox.addView(spinner);
        bufferInfo = kit.tv("", DesignTokens.TEXT_CAPTION, Color.WHITE, true);
        bufferInfo.setGravity(Gravity.CENTER);
        bufferInfo.setBackground(kit.round(DesignTokens.OVERLAY,
                DesignTokens.RADIUS_LG));
        bufferInfo.setPadding(kit.dp(DesignTokens.CHIP_PAD_H),
                kit.dp(DesignTokens.SPACE_XS),
                kit.dp(DesignTokens.CHIP_PAD_H),
                kit.dp(DesignTokens.SPACE_XS));
        FrameLayout.LayoutParams bip = new FrameLayout.LayoutParams(-2, -2,
                Gravity.CENTER);
        bip.topMargin = kit.dp(76);
        bufferInfo.setLayoutParams(bip);
        bufferInfo.setVisibility(View.GONE);
        playerBox.addView(bufferInfo);

        centerIcon = new IconView(activity, IconView.Kind.PLAY);
        centerIcon.setBackground(kit.round(DesignTokens.OVERLAY,
                DesignTokens.RADIUS_CIRCLE));
        centerIcon.setLayoutParams(new FrameLayout.LayoutParams(
                kit.dp(72), kit.dp(72), Gravity.CENTER));
        centerIcon.setVisibility(View.GONE);
        // Bukan tombol klik sendiri: single tap tengah ditangani TouchLogic
        // supaya double tap tidak mendarat di sini dan jadi pause.
        centerIcon.setClickable(false);
        centerIcon.setFocusable(false);
        playerBox.addView(centerIcon);

        seekFlash = kit.tv("", 15, Color.WHITE, true);
        seekFlash.setGravity(Gravity.CENTER);
        seekFlash.setBackground(kit.round(0x99000000, 20));
        seekFlash.setPadding(kit.dp(16), kit.dp(8), kit.dp(16), kit.dp(8));
        seekFlash.setVisibility(View.GONE);
        playerBox.addView(seekFlash);

        controls = buildControls();
        controls.setVisibility(View.GONE);
        playerBox.addView(controls);

        // Tombol Auto Pas di pojok kanan atas player: sekali ketuk
        // video langsung ngepas ke bingkai layar (penuh, di tengah).
        autoFitBtn = kit.tv("Auto Pas", 12, Color.WHITE, true);
        autoFitBtn.setGravity(Gravity.CENTER);
        kit.pressable(autoFitBtn, DesignTokens.OVERLAY,
                DesignTokens.RADIUS_LG);
        autoFitBtn.setPadding(kit.dp(14), kit.dp(9), kit.dp(14), kit.dp(9));
        autoFitBtn.setMinHeight(kit.dp(44));
        FrameLayout.LayoutParams afp = new FrameLayout.LayoutParams(-2, -2,
                Gravity.TOP | Gravity.END);
        afp.topMargin = kit.dp(10);
        afp.rightMargin = kit.dp(10);
        autoFitBtn.setLayoutParams(afp);
        autoFitBtn.setVisibility(View.GONE);
        autoFitBtn.setOnClickListener(v -> autoFit());
        playerBox.addView(autoFitBtn);
        return playerBox;
    }


    /**
     * Player selalu 16:9 di portrait, penuh layar saat fullscreen landscape.
     *
     * Sentuhan ditangani di sini, sebelum anak-anaknya: tap di area video
     * tidak pernah sampai ke tombol tengah/tombol play, jadi tap kedua dari
     * double tap tidak bisa berubah jadi pause. Tap di area kontrol bawah
     * (tombol + progress) diteruskan seperti biasa.
     */
    class PlayerBox extends FrameLayout {
        PlayerBox() { super(activity); }

        float downX, downY, lastY;
        long downTime;
        boolean trackingTap, draggingVideo;

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            post(() -> applyVideoTransform());
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (state.currentUrl.isEmpty()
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
                    state.touchLogic.cancelPending();
                    handler.removeCallbacks(flushPendingTap);
                }
                return super.dispatchTouchEvent(e);
            }
            // Area kontrol bawah: tombol dan progress tetap bisa ditekan.
            if (state.controlsShown && controls.getVisibility() == View.VISIBLE
                    && e.getY() >= getHeight() - controls.getHeight()) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    state.touchLogic.cancelPending();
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
                    if (trackingTap && (Math.abs(e.getX() - downX) > kit.dp(24)
                            || Math.abs(e.getY() - downY) > kit.dp(24))) {
                        trackingTap = false;
                        // Fullscreen terkunci dan portrait mode Pas/Penuh
                        // terkunci pas di bingkai: geser jari tidak
                        // menggeser video/halaman. Geser hanya mode Crop.
                        draggingVideo = ScrollLockLogic.canDragVideo(
                                state.fullscreen, activity.isInPictureInPictureMode(),
                                state.videoMode);
                    }
                    // Geser video naik/turun langsung dengan jari.
                    if (draggingVideo && getHeight() > 0) {
                        state.videoOffsetY = VideoFitLogic.moved(state.videoOffsetY,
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
                        TouchLogic.Action action = state.touchLogic.onTap(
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
                    if (draggingVideo) host.saveVideoPosition();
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
            if (!state.fullscreen && !activity.isInPictureInPictureMode()) {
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
        FsIcon() { super(activity); }
        @Override protected void onDraw(android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            android.graphics.Paint paint = new android.graphics.Paint(
                    android.graphics.Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.WHITE);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(kit.dp(2));
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            float w = getWidth(), h = getHeight();
            float m = kit.dp(13), len = kit.dp(7);
            if (!state.fullscreen) {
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

    View buildEmptyOverlay() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        IconView icon = new IconView(activity, IconView.Kind.PLAY);
        icon.setBackground(kit.round(DesignTokens.RED, DesignTokens.RADIUS_CIRCLE));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(kit.dp(64), kit.dp(64));
        ip.bottomMargin = kit.dp(12);
        icon.setLayoutParams(ip);
        box.addView(icon);
        box.addView(kit.tv("Belum ada video", 15, DesignTokens.TEXT, true));
        TextView hint = kit.tv("Ketuk tombol Tambahkan URL, lalu tekan Putar", 12, DesignTokens.MUTED, false);
        hint.setPadding(0, kit.dp(4), 0, 0);
        box.addView(hint);
        box.setOnClickListener(v -> host.showAddUrlDialog());
        emptyOverlay = box;
        return box;
    }

    View buildErrorOverlay() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(kit.dp(24), 0, kit.dp(24), 0);
        box.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        box.setVisibility(View.GONE);
        errorText = kit.tv("", 14, DesignTokens.TEXT, false);
        errorText.setGravity(Gravity.CENTER);
        box.addView(errorText);
        TextView retry = kit.tv("Coba lagi", DesignTokens.TEXT_BUTTON,
                DesignTokens.ON_RED, true);
        retry.setGravity(Gravity.CENTER);
        kit.pressable(retry, DesignTokens.RED, DesignTokens.RADIUS_XL);
        retry.setPadding(kit.dp(24), kit.dp(11), kit.dp(24), kit.dp(11));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
        rp.topMargin = kit.dp(14);
        retry.setLayoutParams(rp);
        retry.setOnClickListener(v -> {
            host.retryCurrent();
        });
        box.addView(retry);
        errorOverlay = box;
        return box;
    }

    /** Kontrol menempel di tepi bawah host.player(): baris tombol, lalu progress. */
    View buildControls() {
        LinearLayout c = new LinearLayout(activity);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable grad = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xB3000000});
        c.setBackground(grad);
        c.setPadding(kit.dp(4), kit.dp(28), kit.dp(4), 0);
        c.setLayoutParams(new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        playBtn = kit.iconBtn(IconView.Kind.PLAY, null, "Putar atau jeda");
        playBtn.setOnClickListener(v -> host.togglePlay());
        row.addView(playBtn);

        IconView back = kit.iconBtn(IconView.Kind.REW10, null,
                "Mundur 10 detik");
        back.setOnClickListener(v -> host.seekBy(-10000));
        row.addView(back);
        IconView fwd = kit.iconBtn(IconView.Kind.FWD10, null,
                "Maju 10 detik");
        fwd.setOnClickListener(v -> host.seekBy(10000));
        row.addView(fwd);

        timeView = kit.tv("0:00 / 0:00", 12, Color.WHITE, false);
        timeView.setPadding(kit.dp(4), 0, 0, 0);
        row.addView(timeView);

        liveBadge = kit.tv("LANGSUNG", 10, Color.WHITE, true);
        liveBadge.setBackground(kit.round(DesignTokens.RED, 3));
        liveBadge.setPadding(kit.dp(5), kit.dp(2), kit.dp(5), kit.dp(2));
        liveBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams lb = new LinearLayout.LayoutParams(-2, -2);
        lb.leftMargin = kit.dp(8);
        liveBadge.setLayoutParams(lb);
        row.addView(liveBadge);

        View spacer = new View(activity);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
        row.addView(spacer);

        speedBtn = kit.iconBtn(IconView.Kind.SPEED,
                StateLogic.speedLabel(state.speed), "Kecepatan putar");
        speedBtn.setOnClickListener(v -> showSpeed());
        row.addView(speedBtn);
        qualityBtn = kit.iconBtn(IconView.Kind.QUALITY, "HD",
                "Kualitas video");
        qualityBtn.setOnClickListener(v -> showQuality());
        row.addView(qualityBtn);
        fsBtn = new FsIcon();
        fsBtn.setLayoutParams(new LinearLayout.LayoutParams(
                kit.dp(DesignTokens.TOUCH_MIN), kit.dp(DesignTokens.TOUCH_MIN)));
        fsBtn.setBackground(kit.rippleBg(Color.TRANSPARENT,
                DesignTokens.RADIUS_CIRCLE));
        fsBtn.setClickable(true);
        fsBtn.setFocusable(true);
        fsBtn.setContentDescription("Layar penuh");
        fsBtn.setOnClickListener(v -> host.setFullscreen(state.orientationLogic.onManualToggle()));
        row.addView(fsBtn);
        c.addView(row);

        progress = new SeekBar(activity);
        progress.setMax(1000);
        // Tipis seperti YouTube: garis 2dp, area sentuh tetap lega
        // lewat padding vertikal, titik scrubber kecil 10dp.
        progress.setPadding(kit.dp(10), kit.dp(9), kit.dp(10), kit.dp(9));
        progress.setMinHeight(kit.dp(2));
        progress.setMaxHeight(kit.dp(2));
        progress.setSplitTrack(false);
        GradientDrawable trackBg = kit.round(0x66FFFFFF, 1);
        trackBg.setSize(-1, kit.dp(2));
        GradientDrawable buffered = kit.round(0x99FFFFFF, 1);
        buffered.setSize(-1, kit.dp(2));
        GradientDrawable played = kit.round(DesignTokens.RED, 1);
        played.setSize(-1, kit.dp(2));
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
        thumb.setColor(DesignTokens.RED);
        thumb.setSize(kit.dp(10), kit.dp(10));
        progress.setThumb(thumb);
        // Seekbar HANYA bisa digeser: tap/klik tidak boleh melompat.
        // Sentuhan ditangani sendiri (bukan bawaan SeekBar yang langsung
        // memindah progress saat DOWN); progress baru mengikuti jari
        // sesudah gerakan melewati ambang drag, dan seek terjadi saat
        // jari dilepas. Waktu tujuan tampil selama drag.
        final SeekbarLogic seekbarLogic = new SeekbarLogic(kit.dp(12));
        progress.setOnTouchListener((v, event) -> {
            SeekBar s = (SeekBar) v;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    seekbarLogic.onDown(event.getX(), s.getProgress());
                    state.scrubbing = true;
                    handler.removeCallbacks(hideControls);
                    if (v.getParent() != null)
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int preview = seekbarLogic.onMove(event.getX(), s.getWidth(),
                            s.getPaddingLeft(), s.getPaddingRight());
                    if (preview >= 0) {
                        s.setProgress(preview);
                        if (host.player() != null && host.player().getDuration() > 0)
                            timeView.setText(fmt(host.player().getDuration() * preview / 1000)
                                    + " / " + fmt(host.player().getDuration()));
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    int target = seekbarLogic.onUp(event.getX(), s.getWidth(),
                            s.getPaddingLeft(), s.getPaddingRight());
                    state.scrubbing = false;
                    if (target >= 0) {
                        s.setProgress(target);
                        if (host.player() != null && host.player().getDuration() > 0)
                            host.player().seekTo(host.player().getDuration() * target / 1000);
                    }
                    scheduleHide();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    s.setProgress(seekbarLogic.onCancel());
                    state.scrubbing = false;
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
                host.seekBy(-10000);
                flash("-10 detik", true);
                break;
            case DOUBLE_RIGHT:
                host.seekBy(10000);
                flash("+10 detik", false);
                break;
            case SINGLE_CENTER:
                host.togglePlay();
                break;
            case SINGLE_CONTROLS:
                setControls(!state.controlsShown);
                if (state.controlsShown) scheduleHide();
                break;
            default:
                break;
        }
    }

    void flash(String s, boolean left) {
        seekFlash.setText(s);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2,
                Gravity.CENTER_VERTICAL | (left ? Gravity.LEFT : Gravity.RIGHT));
        lp.leftMargin = kit.dp(28);
        lp.rightMargin = kit.dp(28);
        seekFlash.setLayoutParams(lp);
        seekFlash.setVisibility(View.VISIBLE);
        handler.removeCallbacks(flashHide);
        handler.postDelayed(flashHide, 600);
    }
    final Runnable flashHide = () -> seekFlash.setVisibility(View.GONE);

    void updatePlayIcon() {
        boolean playing = host.player() != null && host.player().isPlaying();
        boolean buffering = host.player() != null
                && host.player().getPlaybackState() == Player.STATE_BUFFERING;
        playBtn.setKind(playing ? IconView.Kind.PAUSE : IconView.Kind.PLAY);
        centerIcon.setKind(playing ? IconView.Kind.PAUSE : IconView.Kind.PLAY);
        // Tombol tengah play/pause: tampil saat kontrol tampil atau jeda,
        // sembunyi saat buffering (spinner yang tampil) dan di PiP.
        centerIcon.setVisibility(!state.currentUrl.isEmpty() && !buffering
                && (state.controlsShown || !playing)
                && errorOverlay.getVisibility() != View.VISIBLE
                && !activity.isInPictureInPictureMode()
                ? View.VISIBLE : View.GONE);
    }


    void updateProgress() {
        updateBufferInfo();
        if (host.player() == null || state.scrubbing || state.currentUrl.isEmpty()) return;
        long dur = host.player().getDuration(), pos = host.player().getCurrentPosition();
        boolean live = dur == C.TIME_UNSET || dur <= 0;
        liveBadge.setVisibility(live
                && host.player().getPlaybackState() != Player.STATE_IDLE
                ? View.VISIBLE : View.GONE);
        if (!live) {
            progress.setProgress((int) (pos * 1000 / dur));
            progress.setSecondaryProgress((int) (host.player().getBufferedPosition() * 1000 / dur));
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
        if (bufferInfo == null || host.player() == null) return;
        boolean buffering = host.player().getPlaybackState()
                == Player.STATE_BUFFERING
                && !state.currentUrl.isEmpty()
                && errorOverlay.getVisibility() != View.VISIBLE
                && PipLogic.showChrome(activity.isInPictureInPictureMode());
        String label = StateLogic.bufferLabel(buffering,
                host.player().getBufferedPosition(), host.player().getDuration(),
                host.bitrateEstimate());
        bufferInfo.setText(label);
        bufferInfo.setVisibility(label.isEmpty()
                ? View.GONE : View.VISIBLE);
    }

    static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
                : String.format(Locale.US, "%d:%02d", m, sec);
    }

    void setControls(boolean show) {
        state.controlsShown = show;
        boolean visible = show && !state.currentUrl.isEmpty()
                && PipLogic.showChrome(activity.isInPictureInPictureMode());
        controls.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (autoFitBtn != null)
            autoFitBtn.setVisibility(visible ? View.VISIBLE : View.GONE);
        updatePlayIcon();
    }


    /** Tombol Auto Pas: video langsung ngepas ke bingkai host.player(). */
    void autoFit() {
        if (state.currentUrl.isEmpty()) return;
        state.videoMode = VideoFitLogic.autoFitMode(state.videoMode);
        state.videoOffsetY = VideoFitLogic.autoFitOffset(state.videoOffsetY);
        applyVideoTransform();
        host.saveVideoPosition();
        host.toast("Auto Pas: video tampil utuh, tidak terpotong");
        scheduleHide();
    }

    void scheduleHide() {
        handler.removeCallbacks(hideControls);
        if (host.player() != null && host.player().isPlaying())
            handler.postDelayed(hideControls, 3000);
    }


    void showSpeed() {
        float[] speeds = {0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        String[] labels = new String[speeds.length];
        int checked = 3;
        for (int i = 0; i < speeds.length; i++) {
            labels[i] = speeds[i] == 1f ? "Normal" : speeds[i] + "x";
            if (speeds[i] == state.speed) checked = i;
        }
        new AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Kecepatan pemutaran")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    state.speed = speeds[which];
                    host.player().setPlaybackSpeed(state.speed);
                    speedBtn.setLabel(StateLogic.speedLabel(state.speed));
                    host.onSpeedChanged();
                    d.dismiss();
                }).show();
    }

    void showQuality() {
        java.util.List<PlayerController.QualityOption> options =
                host.qualityOptions();
        if (options.size() == 1) {
            host.toast("Kualitas tunggal untuk video ini");
            return;
        }
        String[] labels = new String[options.size()];
        for (int i = 0; i < options.size(); i++)
            labels[i] = options.get(i).label;
        new AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Kualitas")
                .setItems(labels, (d, which) -> {
                    host.applyQuality(options.get(which));
                    if (which == 0) {
                        qualityBtn.setLabel("HD");
                        host.toast("Kualitas otomatis");
                    } else {
                        qualityBtn.setLabel(labels[which].split(" ")[0]);
                        host.toast("Kualitas " + labels[which]);
                    }
                }).show();
    }



    double currentVideoScale() {
        // Fullscreen memakai Pas (fit/contain) dari PlayerView sendiri,
        // tanpa skala tambahan: video tampil utuh, tidak terpotong.
        if (state.fullscreen || state.videoMode != VideoFitLogic.MODE_CROP
                || host.player() == null) return 1.0;
        return VideoFitLogic.cropScale(host.player().getVideoSize().width,
                host.player().getVideoSize().height,
                playerBox.getWidth(), playerBox.getHeight());
    }

    void applyVideoTransform() {
        if (playerView == null || playerBox == null) return;
        double scale = currentVideoScale();
        // Fullscreen selalu Pas (fit/contain): video utuh semuanya,
        // sisa ruang hitam bila rasio beda; mode portrait berlaku lagi
        // sesudah keluar fullscreen.
        playerView.setResizeMode(VideoFitLogic.effectiveMode(
                state.videoMode, state.fullscreen) == VideoFitLogic.MODE_FILL
                ? AspectRatioFrameLayout.RESIZE_MODE_FILL
                : AspectRatioFrameLayout.RESIZE_MODE_FIT);
        state.videoOffsetY = VideoFitLogic.moved(state.videoOffsetY, 0, scale);
        playerView.setScaleX((float) scale);
        playerView.setScaleY((float) scale);
        // Fullscreen: video selalu di tengah, offset portrait tidak ikut.
        playerView.setTranslationY((float) (ScrollLockLogic
                .effectiveOffsetY(state.videoOffsetY, state.fullscreen)
                * playerBox.getHeight()));
    }


    void showPositionDialog() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(kit.dp(22), kit.dp(18), kit.dp(22), kit.dp(14));
        box.addView(kit.tv("Posisi Video", 17, DesignTokens.TEXT, true));
        TextView hint = kit.tv("Geser video ke atas/bawah langsung dengan jari juga bisa.",
                12, DesignTokens.MUTED, false);
        hint.setPadding(0, kit.dp(3), 0, kit.dp(10));
        box.addView(hint);

        String[] labels = {"Pas (fit)", "Penuh (fill)", "Crop (zoom)"};
        TextView[] rows = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int mode = i;
            rows[i] = kit.tv("", 15, DesignTokens.TEXT, false);
            rows[i].setPadding(kit.dp(4), kit.dp(13), kit.dp(4), kit.dp(13));
            rows[i].setOnClickListener(v -> {
                state.videoMode = mode;
                if (mode != VideoFitLogic.MODE_CROP) state.videoOffsetY = 0;
                applyVideoTransform();
                host.saveVideoPosition();
                for (int j = 0; j < labels.length; j++)
                    rows[j].setText((j == state.videoMode ? "●  " : "○  ") + labels[j]);
            });
            rows[i].setText((i == state.videoMode ? "●  " : "○  ") + labels[i]);
            box.addView(rows[i]);
        }

        LinearLayout move = new LinearLayout(activity);
        move.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
        mlp.topMargin = kit.dp(8);
        move.setLayoutParams(mlp);
        TextView up = kit.chip("Naik");
        up.setOnClickListener(v -> moveVideo(-0.05));
        move.addView(up);
        TextView down = kit.chip("Turun");
        down.setOnClickListener(v -> moveVideo(0.05));
        move.addView(down);
        TextView center = kit.chip("Tengah");
        center.setOnClickListener(v -> {
            state.videoOffsetY = 0;
            applyVideoTransform();
            host.saveVideoPosition();
        });
        move.addView(center);
        box.addView(move);

        new AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                .setView(box)
                .setPositiveButton("Tutup", null)
                .show();
    }

    void moveVideo(double dy) {
        state.videoOffsetY = VideoFitLogic.moved(state.videoOffsetY, dy, currentVideoScale());
        applyVideoTransform();
        host.saveVideoPosition();
    }

    /** PiP hanya saat video benar-benar memutar (PipLogic). */
}
