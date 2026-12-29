package id.hozinking.ytplayer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Ikon vektor yang digambar dari kode, satu gaya untuk semua kontrol:
 * garis/bentuk putih membulat, tanpa glif teks campur aduk. Label kecil
 * opsional di bawah ikon untuk kecepatan dan kualitas.
 */
final class IconView extends View {
    enum Kind { PLAY, PAUSE, REW10, FWD10, SPEED, QUALITY, MENU, DRAG, PLUS }

    private Kind kind;
    private String label;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    IconView(Context context, Kind kind) {
        super(context);
        this.kind = kind;
        paint.setColor(Color.WHITE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
        setFocusable(true);
    }

    void setKind(Kind kind) {
        this.kind = kind;
        invalidate();
    }

    void setLabel(String label) {
        this.label = label;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float cx = w / 2f;
        float cy = label == null ? h / 2f : h / 2f - h * 0.10f;
        float u = Math.min(w, h) / 44f; // satuan skala dari target 44dp
        paint.setStrokeWidth(2.2f * u);
        switch (kind) {
            case PLAY: {
                paint.setStyle(Paint.Style.FILL);
                Path p = new Path();
                p.moveTo(cx - 6 * u, cy - 9 * u);
                p.lineTo(cx - 6 * u, cy + 9 * u);
                p.lineTo(cx + 9 * u, cy);
                p.close();
                canvas.drawPath(p, paint);
                break;
            }
            case PAUSE: {
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRoundRect(new RectF(cx - 8 * u, cy - 9 * u,
                        cx - 2.5f * u, cy + 9 * u), 1.5f * u, 1.5f * u, paint);
                canvas.drawRoundRect(new RectF(cx + 2.5f * u, cy - 9 * u,
                        cx + 8 * u, cy + 9 * u), 1.5f * u, 1.5f * u, paint);
                break;
            }
            case REW10:
            case FWD10: {
                boolean back = kind == Kind.REW10;
                paint.setStyle(Paint.Style.STROKE);
                RectF arc = new RectF(cx - 11 * u, cy - 11 * u,
                        cx + 11 * u, cy + 11 * u);
                canvas.drawArc(arc, back ? -40 : 220, 290, false, paint);
                paint.setStyle(Paint.Style.FILL);
                float tipX = cx + (back ? -11 : 11) * u;
                float tipY = cy - 7 * u;
                Path p = new Path();
                p.moveTo(tipX, tipY - 5 * u);
                p.lineTo(tipX + (back ? 7 : -7) * u, tipY + 1 * u);
                p.lineTo(tipX + (back ? -1 : 1) * u, tipY + 6 * u);
                p.close();
                canvas.drawPath(p, paint);
                textPaint.setTextSize(10 * u);
                canvas.drawText("10", cx, cy + 3.5f * u, textPaint);
                break;
            }
            case SPEED: {
                paint.setStyle(Paint.Style.STROKE);
                RectF arc = new RectF(cx - 11 * u, cy - 10 * u,
                        cx + 11 * u, cy + 12 * u);
                canvas.drawArc(arc, 150, 240, false, paint);
                canvas.drawLine(cx, cy + 1 * u, cx + 7 * u, cy - 6 * u, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy + 1 * u, 2 * u, paint);
                break;
            }
            case QUALITY: {
                paint.setStyle(Paint.Style.STROKE);
                for (int i = -1; i <= 1; i++) {
                    float y = cy + i * 7 * u;
                    canvas.drawLine(cx - 11 * u, y, cx + 11 * u, y, paint);
                    float knobX = cx + (i == 0 ? 5 : -5) * u;
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(knobX, y, 3 * u, paint);
                    paint.setStyle(Paint.Style.STROKE);
                }
                break;
            }
            case MENU: {
                paint.setStyle(Paint.Style.FILL);
                for (int i = -1; i <= 1; i++)
                    canvas.drawCircle(cx, cy + i * 8 * u, 2.2f * u, paint);
                break;
            }
            case DRAG: {
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(DesignTokens.MUTED);
                for (int i = -1; i <= 1; i++) {
                    float y = cy + i * 6 * u;
                    canvas.drawLine(cx - 8 * u, y, cx + 8 * u, y, paint);
                }
                paint.setColor(Color.WHITE);
                break;
            }
            case PLUS: {
                paint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(cx - 8 * u, cy, cx + 8 * u, cy, paint);
                canvas.drawLine(cx, cy - 8 * u, cx, cy + 8 * u, paint);
                break;
            }
        }
        if (label != null) {
            textPaint.setTextSize(10 * u);
            canvas.drawText(label, cx, h - 5 * u, textPaint);
        }
    }
}
