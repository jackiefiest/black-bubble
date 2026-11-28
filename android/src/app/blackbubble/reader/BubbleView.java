package app.blackbubble.reader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** A decorative surface. Its parent owns all touch handling. */
final class BubbleView extends View {
    enum State { DOOR, WAITING, HEARING, READING }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private State state = State.WAITING;
    private long since;
    private RadialGradient fill, sheen;
    private float radius;

    BubbleView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setState(State next) {
        if (state == next) return;
        state = next;
        since = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        radius = Math.min(w, h) * .32f;
        if (radius > 0) {
            fill = new RadialGradient(-radius*.30f,-radius*.36f,radius*1.55f,
                new int[]{0xffc4b5fd,0xff956df8,0xff6532bc,0xff291255},
                new float[]{0,.34f,.73f,1},Shader.TileMode.CLAMP);
            sheen = new RadialGradient(0,0,radius*1.52f,
                new int[]{0xb07c3aed,0x887c3aed,0x007c3aed},
                new float[]{0,.56f,1},Shader.TileMode.CLAMP);
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        if (fill == null) return;
        canvas.save();
        canvas.translate(getWidth() * .5f, getHeight() * .5f);
        long elapsed = SystemClock.uptimeMillis() - since;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);paint.setShader(sheen);
        paint.setAlpha(state==State.WAITING?75:190);
        canvas.drawCircle(0,0,radius*1.52f,paint);paint.setShader(null);
        float scale = 1;
        if (state == State.HEARING) {
            scale += .055f * (float)Math.sin(2 * Math.PI * (elapsed % 3600) / 3600);
        } else if (state == State.READING) {
            float phase = (elapsed % 2400) / 2400f;
            for (int i = 0; i < 2; i++) {
                float wave = (phase + i * .5f) % 1;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(getResources().getDisplayMetrics().density);
                paint.setColor(Color.argb((int)(145 * (1 - wave)), 167, 139, 250));
                canvas.drawCircle(0, 0, radius * (1.03f + .46f * wave), paint);
            }
        }
        canvas.scale(scale, scale);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setShader(fill);
        paint.setAlpha(state == State.WAITING ? 100 : 255);
        canvas.drawCircle(0, 0, radius, paint);
        paint.setShader(null);
        canvas.restore();
        if ((state == State.HEARING || state == State.READING) && isAttachedToWindow() && isShown())
            postInvalidateOnAnimation();
    }
}
