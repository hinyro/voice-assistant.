package com.hinyro.voice;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Падающий снег. */
public class SnowView extends View {
    private final float[][] flakes = new float[120][4];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long last;

    public SnowView(Context c) {
        super(c);
        paint.setColor(0xFFFFFFFF);
        for (float[] f : flakes) {
            f[0] = (float) Math.random();
            f[1] = (float) Math.random();
            f[2] = 1f + (float) Math.random() * 2.5f;
            f[3] = (float) (Math.random() * 6.28);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0 : Math.min(0.05f, (now - last) / 1e9f);
        last = now;
        float dp = getResources().getDisplayMetrics().density;
        for (float[] f : flakes) {
            f[1] += dt * f[2] * 0.03f;
            f[3] += dt;
            if (f[1] > 1.02f) { f[1] = -0.02f; f[0] = (float) Math.random(); }
            paint.setAlpha((int) (50 + f[2] * 45));
            canvas.drawCircle(f[0] * getWidth() + (float) Math.sin(f[3]) * 8 * dp,
                    f[1] * getHeight(), f[2] * dp, paint);
        }
        postInvalidateOnAnimation();
    }
}
