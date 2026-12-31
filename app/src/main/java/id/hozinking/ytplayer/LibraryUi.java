package id.hozinking.ytplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tampilan pustaka: header, kartu judul+chip video sekarang, feed
 * Daftar Saya/Riwayat (kartu besar, seret urutan, menu baris, undo),
 * dialog Tambahkan URL/ubah judul, FAB, dan tarik-refresh.
 * Penyimpanan lewat LibraryStore, thumbnail lewat ThumbnailLoader,
 * aksi putar/simpan diteruskan ke Host eksplisit.
 */
final class LibraryUi {
    interface Host {
        void play(String url, String title);
        void saveToMyList(String url, String title);
        void enterPip();
        void showPositionDialog();
        void onLoopToggled();
        void savePlaybackState();
        void clearThumbMemory();
        void maybeCaptureThumb();
        void removeThumb(String url);
        void toast(String message);
    }

    private final Activity activity;
    private final UiKit kit;
    private final PlayerState state;
    private final Handler handler;
    private final LibraryStore store;
    private final ThumbnailLoader thumbs;
    private final Host host;

    LinearLayout headerBox, nowBox, myListBox, historyBox;
    ScrollView scroll;
    TextView titleView, metaView, loopChip, fab, undoText;
    LinearLayout undoBar;
    ProgressBar pullIndicator;
    EditText urlInput;
    AlertDialog addDialog;

    private String lastRenderedSignature;
    private Runnable pendingUndoExpire;
    private String undoKey;
    private LibraryItem undoItem;
    private int undoIndex;
    private long undoPos, undoDur;

    private final Runnable showFabAfterScroll;

    LibraryUi(Activity activity, UiKit kit, PlayerState state,
              Handler handler, LibraryStore store,
              ThumbnailLoader thumbs, Host host) {
        this.activity = activity;
        this.kit = kit;
        this.state = state;
        this.handler = handler;
        this.store = store;
        this.thumbs = thumbs;
        this.host = host;
        this.showFabAfterScroll = () -> {
            state.scrolling = false;
            updateFab();
        };
    }

    LinearLayout buildHeaderBox() {
        headerBox = new LinearLayout(activity);
        headerBox.setOrientation(LinearLayout.VERTICAL);
        headerBox.addView(buildHeader());
        urlInput = buildUrlInput();
        return headerBox;
    }

    /** Judul + chip aksi video sekarang, terkunci di bawah player. */
    LinearLayout buildNowBox() {
        nowBox = new LinearLayout(activity);
        nowBox.setOrientation(LinearLayout.VERTICAL);
        nowBox.setPadding(kit.dp(16), kit.dp(14), kit.dp(16), kit.dp(4));
        nowBox.setVisibility(View.GONE);
        titleView = kit.tv("", 17, DesignTokens.TEXT, true);
        titleView.setMaxLines(2);
        nowBox.addView(titleView);
        metaView = kit.tv("", 12, DesignTokens.MUTED, false);
        metaView.setPadding(0, kit.dp(4), 0, kit.dp(12));
        nowBox.addView(metaView);
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView actionsScroll =
                new HorizontalScrollView(activity);
        actionsScroll.setHorizontalScrollBarEnabled(false);
        actionsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        TextView saveChip = kit.chip("Simpan");
        saveChip.setOnClickListener(v ->
                host.saveToMyList(state.currentUrl, state.currentTitle));
        actions.addView(saveChip);
        TextView shareChip = kit.chip("Bagikan");
        shareChip.setOnClickListener(v -> {
            if (state.currentUrl.isEmpty()) return;
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, state.currentUrl);
            activity.startActivity(Intent.createChooser(i, "Bagikan"));
        });
        actions.addView(shareChip);
        TextView pipChip = kit.chip("Miniplayer");
        pipChip.setOnClickListener(v -> host.enterPip());
        actions.addView(pipChip);
        TextView posChip = kit.chip("Posisi");
        posChip.setOnClickListener(v -> host.showPositionDialog());
        actions.addView(posChip);
        loopChip = kit.chip(state.loop ? "Ulangi: Hidup" : "Ulangi: Mati");
        loopChip.setOnClickListener(v -> {
            state.loop = !state.loop;
            host.onLoopToggled();
            loopChip.setText(state.loop ? "Ulangi: Hidup" : "Ulangi: Mati");
            host.savePlaybackState();
        });
        actions.addView(loopChip);
        actionsScroll.addView(actions);
        nowBox.addView(actionsScroll);
        return nowBox;
    }

    /** Feed yang boleh scroll: Daftar Saya lalu Riwayat. */
    ScrollView buildScroll() {
        scroll = new ScrollView(activity);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout below = new LinearLayout(activity);
        below.setOrientation(LinearLayout.VERTICAL);
        below.setPadding(0, kit.dp(6), 0, kit.dp(88));

        below.addView(sectionTitle("Daftar Saya", true));
        myListBox = new LinearLayout(activity);
        myListBox.setOrientation(LinearLayout.VERTICAL);
        below.addView(myListBox);

        LinearLayout histHead = new LinearLayout(activity);
        histHead.setOrientation(LinearLayout.HORIZONTAL);
        histHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView histTitle = kit.tv("Riwayat", 16, DesignTokens.TEXT, true);
        histTitle.setPadding(kit.dp(16), 0, 0, 0);
        histTitle.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        histHead.addView(histTitle);
        TextView clearHist = kit.tv("Hapus riwayat", 13,
                DesignTokens.MUTED, true);
        clearHist.setPadding(kit.dp(8), kit.dp(10), kit.dp(16), kit.dp(10));
        kit.pressable(clearHist, Color.TRANSPARENT, DesignTokens.RADIUS_MD);
        clearHist.setOnClickListener(v -> {
            store.clearHistory();
            renderLists();
            host.toast("Riwayat dihapus");
        });
        histHead.addView(clearHist);
        LinearLayout.LayoutParams hh = new LinearLayout.LayoutParams(-1, -2);
        hh.topMargin = kit.dp(8);
        hh.bottomMargin = kit.dp(10);
        histHead.setLayoutParams(hh);
        below.addView(histHead);
        historyBox = new LinearLayout(activity);
        historyBox.setOrientation(LinearLayout.VERTICAL);
        below.addView(historyBox);

        scroll.addView(below);
        // FAB hilang saat scroll, muncul lagi sesudah berhenti.
        // Tarik dari atas ke bawah seperti Chrome: refresh feed + thumbnail.
        scroll.setOnTouchListener((v, e) -> {
            if (state.fullscreen || activity.isInPictureInPictureMode())
                return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    state.pullDownY = scroll.getScrollY() == 0 ? e.getY() : -1;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (state.pullDownY >= 0 && scroll.getScrollY() == 0) {
                        float dy = e.getY() - state.pullDownY;
                        if (dy > kit.dp(24) && pullIndicator != null) {
                            pullIndicator.setVisibility(View.VISIBLE);
                            pullIndicator.setTranslationY(
                                    Math.min(kit.dp(72), dy / 2));
                        }
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (state.pullDownY >= 0 && scroll.getScrollY() == 0
                            && e.getY() - state.pullDownY > kit.dp(110))
                        refreshFeed();
                    state.pullDownY = -1;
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
            state.scrolling = true;
            updateFab();
            handler.removeCallbacks(showFabAfterScroll);
            handler.postDelayed(showFabAfterScroll, 650);
        });
        return scroll;
    }

    TextView buildFab() {
        fab = kit.tv("+  Tambahkan URL", DesignTokens.TEXT_BUTTON,
                DesignTokens.ON_RED, true);
        fab.setGravity(Gravity.CENTER);
        kit.pressable(fab, DesignTokens.RED, DesignTokens.RADIUS_PILL);
        fab.setPadding(kit.dp(20), kit.dp(15), kit.dp(20), kit.dp(15));
        fab.setElevation(kit.dp(6));
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(-2, -2,
                Gravity.BOTTOM | Gravity.END);
        flp.rightMargin = kit.dp(16);
        flp.bottomMargin = kit.dp(20);
        fab.setLayoutParams(flp);
        fab.setOnClickListener(v -> showAddUrlDialog());
        return fab;
    }

    ProgressBar buildPullIndicator() {
        pullIndicator = new ProgressBar(activity);
        pullIndicator.getIndeterminateDrawable().setColorFilter(
                DesignTokens.RED, android.graphics.PorterDuff.Mode.SRC_IN);
        pullIndicator.setBackground(kit.round(DesignTokens.SURFACE,
                DesignTokens.RADIUS_PILL));
        pullIndicator.setPadding(kit.dp(10), kit.dp(10), kit.dp(10),
                kit.dp(10));
        pullIndicator.setElevation(kit.dp(8));
        pullIndicator.setVisibility(View.GONE);
        FrameLayout.LayoutParams pip = new FrameLayout.LayoutParams(
                kit.dp(48), kit.dp(48), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        pip.topMargin = kit.dp(64);
        pullIndicator.setLayoutParams(pip);
        return pullIndicator;
    }

    /** Bilah undo hapus: muncul beberapa detik di bawah layar. */
    LinearLayout buildUndoBar() {
        undoBar = new LinearLayout(activity);
        undoBar.setOrientation(LinearLayout.HORIZONTAL);
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.setBackground(kit.round(DesignTokens.SURFACE,
                DesignTokens.RADIUS_MD));
        undoBar.setPadding(kit.dp(DesignTokens.SPACE_LG), kit.dp(6),
                kit.dp(DesignTokens.SPACE_SM), kit.dp(6));
        undoBar.setElevation(kit.dp(8));
        undoText = kit.tv("Dihapus", DesignTokens.TEXT_BUTTON,
                DesignTokens.TEXT, false);
        undoText.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        undoBar.addView(undoText);
        TextView undoBtn = kit.tv("Urungkan", DesignTokens.TEXT_BUTTON,
                DesignTokens.LINK, true);
        undoBtn.setGravity(Gravity.CENTER);
        undoBtn.setPadding(kit.dp(DesignTokens.CHIP_PAD_H),
                kit.dp(DesignTokens.CHIP_PAD_V),
                kit.dp(DesignTokens.CHIP_PAD_H),
                kit.dp(DesignTokens.CHIP_PAD_V));
        kit.pressable(undoBtn, Color.TRANSPARENT, DesignTokens.RADIUS_MD);
        undoBtn.setContentDescription("Urungkan hapus");
        undoBtn.setOnClickListener(v -> runPendingUndo());
        undoBar.addView(undoBtn);
        FrameLayout.LayoutParams ubp = new FrameLayout.LayoutParams(-1, -2,
                Gravity.BOTTOM);
        ubp.leftMargin = kit.dp(DesignTokens.SPACE_LG);
        ubp.rightMargin = kit.dp(DesignTokens.SPACE_LG);
        ubp.bottomMargin = kit.dp(88);
        undoBar.setLayoutParams(ubp);
        undoBar.setVisibility(View.GONE);
        return undoBar;
    }

    String normalizedInput() {
        String u = urlInput.getText().toString().trim();
        if (u.isEmpty()) return null;
        if (!u.startsWith("http://") && !u.startsWith("https://"))
            u = "https://" + u;
        return u;
    }

    void playFromInput() {
        String u = normalizedInput();
        if (u == null) { host.toast("Tempel URL video dulu"); return; }
        host.play(u, PlayerController.titleFromUrl(u));
    }

    /** Tarik-refresh: muat ulang feed, coba lagi thumbnail yang belum ada. */
    void refreshFeed() {
        host.clearThumbMemory();
        lastRenderedSignature = null;
        renderLists();
        host.maybeCaptureThumb();
        host.toast("Feed dimuat ulang");
    }

    void updateFab() {
        if (fab == null) return;
        boolean show = FabLogic.shouldShow(state.scrolling, state.fullscreen,
                activity.isInPictureInPictureMode(), state.addDialogOpen);
        fab.animate().cancel();
        if (show) {
            fab.setVisibility(View.VISIBLE);
            fab.animate().alpha(1f).translationY(0).setDuration(180).start();
        } else {
            fab.animate().alpha(0f).translationY(kit.dp(72)).setDuration(180)
                    .withEndAction(() -> {
                        if (!FabLogic.shouldShow(state.scrolling, state.fullscreen,
                                activity.isInPictureInPictureMode(), state.addDialogOpen))
                            fab.setVisibility(View.GONE);
                    }).start();
        }
    }

    TextView sectionTitle(String s, boolean first) {
        TextView t = kit.tv(s, 16, DesignTokens.TEXT, true);
        t.setPadding(kit.dp(16), 0, kit.dp(16), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = kit.dp(first ? 10 : 8);
        lp.bottomMargin = kit.dp(10);
        t.setLayoutParams(lp);
        return t;
    }

    View buildHeader() {
        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(kit.dp(16), kit.dp(12), kit.dp(16), kit.dp(10));
        IconView logo = new IconView(activity, IconView.Kind.PLAY);
        logo.setBackground(kit.round(DesignTokens.RED, 7));
        logo.setLayoutParams(new LinearLayout.LayoutParams(kit.dp(34), kit.dp(24)));
        top.addView(logo);
        TextView brand = kit.tv("Player Video", 17, DesignTokens.TEXT, true);
        brand.setPadding(kit.dp(9), 0, 0, 0);
        top.addView(brand);
        return top;
    }

    EditText buildUrlInput() {
        EditText input = new EditText(activity);
        input.setHint("Tempel URL video di sini");
        input.setHintTextColor(DesignTokens.MUTED);
        input.setTextColor(DesignTokens.TEXT);
        input.setTextSize(14);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        GradientDrawable inputBg = kit.round(DesignTokens.INPUT_BG, DesignTokens.RADIUS_MD);
        inputBg.setStroke(kit.dp(1), DesignTokens.DIVIDER);
        input.setBackground(inputBg);
        input.setPadding(kit.dp(12), kit.dp(11), kit.dp(12), kit.dp(11));
        input.setOnEditorActionListener((v, a, e) -> {
            if (addDialog != null) addDialog.dismiss();
            playFromInput();
            return true;
        });
        return input;
    }

    /** Tambahkan URL dari FAB: dialog input + Tempel/Simpan/Putar. */
    void showAddUrlDialog() {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(kit.dp(22), kit.dp(18), kit.dp(22), kit.dp(18));
        card.addView(kit.tv("Tambahkan URL", 17, DesignTokens.TEXT, true));
        TextView sub = kit.tv("MP4, WebM, HLS (.m3u8), atau DASH (.mpd)", 12, DesignTokens.MUTED, false);
        sub.setPadding(0, kit.dp(3), 0, kit.dp(13));
        card.addView(sub);
        if (urlInput.getParent() != null)
            ((ViewGroup) urlInput.getParent()).removeView(urlInput);
        card.addView(urlInput);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = kit.dp(13);
        row.setLayoutParams(rlp);

        TextView paste = kit.chip("Tempel");
        paste.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            ClipData cd = cm != null ? cm.getPrimaryClip() : null;
            if (cd != null && cd.getItemCount() > 0) {
                String text = String.valueOf(cd.getItemAt(0).coerceToText(activity)).trim();
                if (!text.isEmpty()) {
                    urlInput.setText(text);
                    urlInput.setSelection(text.length());
                    return;
                }
            }
            host.toast("Clipboard kosong");
        });
        row.addView(paste);

        TextView save = kit.chip("Simpan");
        save.setOnClickListener(v -> {
            String u = normalizedInput();
            if (u == null) { host.toast("Tempel URL video dulu"); return; }
            host.saveToMyList(u, PlayerController.titleFromUrl(u));
            if (addDialog != null) addDialog.dismiss();
        });
        row.addView(save);

        View spacer = new View(activity);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1));
        row.addView(spacer);

        TextView go = kit.tv("Putar", DesignTokens.TEXT_BUTTON,
                DesignTokens.ON_RED, true);
        go.setGravity(Gravity.CENTER);
        kit.pressable(go, DesignTokens.RED, DesignTokens.RADIUS_XL);
        go.setPadding(kit.dp(26), kit.dp(11), kit.dp(26), kit.dp(11));
        go.setMinHeight(kit.dp(44));
        go.setOnClickListener(v -> {
            if (addDialog != null) addDialog.dismiss();
            playFromInput();
        });
        row.addView(go);
        card.addView(row);

        state.addDialogOpen = true;
        updateFab();
        addDialog = new AlertDialog.Builder(activity,
                android.R.style.Theme_Material_Dialog_Alert)
                .setView(card)
                .setOnDismissListener(d -> {
                    state.addDialogOpen = false;
                    updateFab();
                })
                .show();
        urlInput.requestFocus();
    }


    /** Judul + chip tetap di portrait, sembunyi state.fullscreen/PiP/tanpa video. */
    void updateNowBoxVisibility() {
        if (nowBox == null) return;
        nowBox.setVisibility(ScrollLockLogic.nowBoxVisible(
                !state.currentUrl.isEmpty(), state.fullscreen,
                activity.isInPictureInPictureMode()) ? View.VISIBLE : View.GONE);
    }

    /** Tombol Auto Pas: video langsung ngepas ke bingkai player. */

    class ThumbBox extends FrameLayout {
        ThumbBox() { super(activity); }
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
    View listRow(LibraryItem item, String key) {
        String title = item.title;
        String url = item.url;
        LinearLayout card = new LinearLayout(activity);
        card.setTag(item);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.bottomMargin = kit.dp(26);
        card.setLayoutParams(clp);

        long pos = store.positionOf(url);
        long dur = store.durationOf(url);

        ThumbBox thumbBox = new ThumbBox();
        thumbBox.setBackgroundColor(DesignTokens.SURFACE);
        thumbBox.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        ImageView thumb = new ImageView(activity);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        thumbBox.addView(thumb);
        thumbs.loadThumb(thumb, url);
        if (dur > 0) {
            TextView badge = kit.tv(PlayerUi.fmt(dur), 12, Color.WHITE, true);
            badge.setBackground(kit.round(0xCC000000, 4));
            badge.setPadding(kit.dp(5), kit.dp(2), kit.dp(5), kit.dp(2));
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-2, -2,
                    Gravity.BOTTOM | Gravity.RIGHT);
            bp.rightMargin = kit.dp(8);
            bp.bottomMargin = kit.dp(8);
            badge.setLayoutParams(bp);
            thumbBox.addView(badge);
        }
        // Garis merah di bawah thumbnail: seberapa jauh terakhir ditonton.
        float frac = HistoryLogic.progressFraction(pos, dur);
        if (frac >= 0 && !url.equals(state.currentUrl)) {
            View barBg = new View(activity);
            barBg.setBackgroundColor(DesignTokens.PROGRESS_BG);
            barBg.setLayoutParams(new FrameLayout.LayoutParams(-1, kit.dp(3),
                    Gravity.BOTTOM));
            thumbBox.addView(barBg);
            View bar = new View(activity);
            bar.setBackgroundColor(DesignTokens.RED);
            bar.setLayoutParams(new FrameLayout.LayoutParams(kit.dp(4), kit.dp(3),
                    Gravity.BOTTOM | Gravity.LEFT));
            thumbBox.addView(bar);
            thumbBox.post(() -> {
                if (thumbBox.getWidth() > 0)
                    bar.setLayoutParams(new FrameLayout.LayoutParams(
                            Math.max(kit.dp(4), (int) (thumbBox.getWidth() * frac)),
                            kit.dp(3), Gravity.BOTTOM | Gravity.LEFT));
            });
        }
        card.addView(thumbBox);

        LinearLayout info = new LinearLayout(activity);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setPadding(kit.dp(12), kit.dp(12), kit.dp(4), 0);

        // Handle seret di kiri: tahan dan seret naik-turun untuk mengubah
        // urutan daftar, seperti antrean playlist YouTube.
        IconView handle = new IconView(activity, IconView.Kind.DRAG);
        handle.setContentDescription("Seret untuk mengubah urutan");
        handle.setLayoutParams(new LinearLayout.LayoutParams(
                kit.dp(DesignTokens.TOUCH_MIN), kit.dp(56)));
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
                        card.setElevation(kit.dp(10));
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
        String hostName = PlayerController.hostOf(url);
        TextView avatar = kit.tv(hostName.isEmpty() ? "V"
                : hostName.substring(0, 1).toUpperCase(Locale.US),
                16, Color.WHITE, true);
        avatar.setGravity(Gravity.CENTER);
        int[] palette = DesignTokens.AVATAR_PALETTE;
        avatar.setBackground(kit.round(
                palette[Math.abs(hostName.hashCode()) % palette.length], 20));
        avatar.setLayoutParams(new LinearLayout.LayoutParams(kit.dp(40), kit.dp(40)));
        info.addView(avatar);

        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(kit.dp(12), 0, 0, 0);
        text.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        TextView t = kit.tv(title, 15, DesignTokens.TEXT, false);
        t.setMaxLines(2);
        text.addView(t);
        String meta = hostName + "  \u2022  " + PlayerController.formatOf(url);
        if (url.equals(state.currentUrl)) meta += "  \u2022  Sedang diputar";
        String histLine = HistoryLogic.historyLine(pos, dur);
        if (histLine != null && !url.equals(state.currentUrl))
            meta += "\n" + histLine + "  \u2022  ketuk untuk lanjut";
        TextView m = kit.tv(meta, 12, DesignTokens.MUTED, false);
        m.setPadding(0, kit.dp(3), 0, 0);
        m.setMaxLines(3);
        text.addView(m);
        info.addView(text);

        IconView del = kit.iconBtn(IconView.Kind.MENU, null, "Menu video");
        del.setOnClickListener(v -> showRowMenu(item, key));
        info.addView(del);
        card.addView(info);

        card.setForeground(kit.rippleBg(Color.TRANSPARENT, 0));
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> {
            urlInput.setText(url);
            host.play(url, title);
            scroll.smoothScrollTo(0, 0);
        });
        return card;
    }

    /** Urutan sesudah diseret disimpan: baca tag baris tiap kartu. */
    /** Gambar ulang paksa, mis. thumbnail baru tersimpan. */
    void forceRenderLists() {
        lastRenderedSignature = null;
        renderLists();
    }

    void renderLists() {
        List<LibraryItem> myList = store.myList();
        List<LibraryItem> history = store.history();
        // Tanda tangan isi: data, yang sedang diputar, posisi tiap baris.
        // Bila tidak berubah, daftar tidak dibangun ulang.
        StringBuilder positions = new StringBuilder();
        for (LibraryItem item : myList)
            positions.append(store.positionOf(item.url)).append('/')
                    .append(store.durationOf(item.url)).append(';');
        for (LibraryItem item : history)
            positions.append(store.positionOf(item.url)).append('/')
                    .append(store.durationOf(item.url)).append(';');
        String signature = StateLogic.listSignature(
                store.rawList(LibraryStore.KEY_MY_LIST),
                store.rawList(LibraryStore.KEY_HISTORY),
                state.currentUrl, positions.toString());
        if (!StateLogic.shouldRender(lastRenderedSignature, signature))
            return;
        lastRenderedSignature = signature;
        renderList(myListBox, myList, LibraryStore.KEY_MY_LIST,
                "Belum ada URL tersimpan. Ketuk Tambahkan URL, lalu tekan Simpan.");
        renderList(historyBox, history, LibraryStore.KEY_HISTORY,
                "Belum ada riwayat. Video yang kamu putar akan muncul di sini.");
    }

    private void renderList(LinearLayout box, List<LibraryItem> items,
                            String key, String emptyText) {
        if (box == null) return;
        box.removeAllViews();
        boolean any = false;
        for (LibraryItem item : items) {
            if (item.url.isEmpty()) continue;
            any = true;
            box.addView(listRow(item, key));
        }
        if (!any) {
            TextView empty = kit.tv(emptyText, 13, DesignTokens.MUTED, false);
            empty.setPadding(kit.dp(16), kit.dp(2), kit.dp(16), kit.dp(18));
            box.addView(empty);
        }
    }

    /** Urutan sesudah diseret disimpan: baca item tiap kartu. */
    void saveOrder(ViewGroup parent, String key) {
        List<String> urls = new ArrayList<>();
        for (int i = 0; i < parent.getChildCount(); i++) {
            Object tag = parent.getChildAt(i).getTag();
            if (tag instanceof LibraryItem)
                urls.add(((LibraryItem) tag).url);
        }
        if (!urls.isEmpty()) {
            store.saveList(key, LibraryJson.reorder(store.list(key), urls));
            // Urutan di layar sudah benar; samakan tanda tangan supaya
            // render berikutnya tidak membangun ulang tanpa perlu.
            lastRenderedSignature = null;
        }
    }

    /** Menu baris daftar: ⋮ membuka menu, bukan langsung menghapus. */
    void showRowMenu(LibraryItem item, String key) {
        List<String> items = new ArrayList<>();
        items.add("Putar");
        if (LibraryStore.KEY_HISTORY.equals(key))
            items.add("Simpan ke Daftar Saya");
        items.add("Ubah judul");
        items.add("Salin URL");
        items.add("Hapus");
        new AlertDialog.Builder(activity,
                android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(TitleLogic.sanitizeTitle(item.title))
                .setItems(items.toArray(new String[0]), (d, which) -> {
                    String choice = items.get(which);
                    if ("Putar".equals(choice)) {
                        urlInput.setText(item.url);
                        host.play(item.url, item.title);
                        scroll.smoothScrollTo(0, 0);
                    } else if ("Simpan ke Daftar Saya".equals(choice)) {
                        host.saveToMyList(item.url, item.title);
                    } else if ("Ubah judul".equals(choice)) {
                        showRenameDialog(item, key);
                    } else if ("Salin URL".equals(choice)) {
                        ClipboardManager cm = (ClipboardManager) activity
                                .getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(
                                ClipData.newPlainText("URL video", item.url));
                        host.toast("URL disalin");
                    } else if ("Hapus".equals(choice)) {
                        deleteRowWithUndo(item, key);
                    }
                }).show();
    }

    void showRenameDialog(LibraryItem item, String key) {
        EditText input = new EditText(activity);
        input.setText(item.title);
        input.setSelection(input.getText().length());
        input.setSingleLine(true);
        input.setTextColor(DesignTokens.TEXT);
        input.setPadding(kit.dp(DesignTokens.SPACE_LG),
                kit.dp(DesignTokens.SPACE_MD),
                kit.dp(DesignTokens.SPACE_LG),
                kit.dp(DesignTokens.SPACE_MD));
        new AlertDialog.Builder(activity,
                android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Ubah judul")
                .setView(input)
                .setPositiveButton("Simpan", (d, w) -> {
                    String newTitle = TitleLogic.sanitizeTitle(
                            input.getText().toString());
                    store.saveList(key, LibraryJson.rename(
                            store.list(key), item.url, newTitle));
                    if (item.url.equals(state.currentUrl)) {
                        state.currentTitle = newTitle;
                        titleView.setText(newTitle);
                        host.savePlaybackState();
                    }
                    renderLists();
                    host.toast("Judul diubah");
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /**
     * Hapus baris dengan undo beberapa detik: baris, posisi, dan durasi
     * dipulihkan di tempat semula bila Urungkan diketuk. Thumbnail baru
     * benar-benar dihapus sesudah masa undo lewat.
     */
    void deleteRowWithUndo(LibraryItem item, String key) {
        List<LibraryItem> items = store.list(key);
        undoKey = key;
        undoItem = item;
        undoIndex = LibraryJson.indexOfUrl(items, item.url);
        undoPos = store.positionOf(item.url);
        undoDur = store.durationOf(item.url);
        store.saveList(key, LibraryJson.removeByUrl(items, item.url));
        if (LibraryStore.KEY_HISTORY.equals(key))
            store.removePosition(item.url);
        renderLists();
        if (undoBar != null) {
            undoText.setText("Dihapus dari "
                    + (LibraryStore.KEY_HISTORY.equals(key)
                            ? "Riwayat" : "Daftar Saya"));
            undoBar.setVisibility(View.VISIBLE);
        }
        if (pendingUndoExpire != null)
            handler.removeCallbacks(pendingUndoExpire);
        final String expiredUrl = item.url;
        final String expiredKey = key;
        pendingUndoExpire = () -> {
            if (undoBar != null) undoBar.setVisibility(View.GONE);
            if (LibraryStore.KEY_HISTORY.equals(expiredKey)
                    && !expiredUrl.equals(state.currentUrl))
                host.removeThumb(expiredUrl);
            undoItem = null;
        };
        handler.postDelayed(pendingUndoExpire, 5000);
    }

    void runPendingUndo() {
        if (undoItem == null) return;
        if (pendingUndoExpire != null)
            handler.removeCallbacks(pendingUndoExpire);
        store.saveList(undoKey, LibraryJson.insertAt(
                store.list(undoKey), undoItem, undoIndex));
        if (LibraryStore.KEY_HISTORY.equals(undoKey))
            store.restorePosition(undoItem.url, undoPos, undoDur);
        undoItem = null;
        if (undoBar != null) undoBar.setVisibility(View.GONE);
        renderLists();
        host.toast("Dikembalikan");
    }
}
