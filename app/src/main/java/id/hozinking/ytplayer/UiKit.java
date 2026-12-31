package id.hozinking.ytplayer;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Pembangun view kecil bersama (teks, chip, tombol ikon, ripple)
 * memakai token DesignTokens. Dipakai PlayerUi dan LibraryUi supaya
 * gaya tidak tersebar dan tidak diduplikasi.
 */
final class UiKit {
    private final Context context;

    UiKit(Context context) {
        this.context = context;
    }

    Context context() {
        return context;
    }

    int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                v, context.getResources().getDisplayMetrics());
    }

    GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(context);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    TextView chip(String s) {
        TextView t = tv(s, DesignTokens.TEXT_BODY, DesignTokens.TEXT, true);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        pressable(t, DesignTokens.CHIP, DesignTokens.RADIUS_LG);
        t.setPadding(dp(DesignTokens.CHIP_PAD_H),
                dp(DesignTokens.CHIP_PAD_V),
                dp(DesignTokens.CHIP_PAD_H),
                dp(DesignTokens.CHIP_PAD_V));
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
        IconView b = new IconView(context, kind);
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
}
