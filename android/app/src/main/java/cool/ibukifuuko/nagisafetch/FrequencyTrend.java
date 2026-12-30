package cool.ibukifuuko.nagisafetch;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.Shader;
import java.util.Locale;

/** X is elapsed time relative to the newest sample. Y is MHz, not utilization. */
final class FrequencyTrend extends View {
    private final TrendWindow samples = new TrendWindow();
    private final Path area = new Path();
    private LinearGradient gradient;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int line, label;
    private final float dp;

    FrequencyTrend(Context context, int line, int label) {
        super(context);
        this.line = line;
        this.label = label;
        dp = getResources().getDisplayMetrics().density;
        paint.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity);
        paint.setStrokeCap(Paint.Cap.ROUND);
        clear();
    }
    void clear() {
        samples.clear();
        area.rewind(); gradient = null;
        setContentDescription("暂无频率样本");
        invalidate();
    }
    void add(long ms, long khz) {
        samples.add(ms, khz);
        setContentDescription("可读核心当前最高频率：" + Metrics.freq(khz) + "，有效样本平均：" + average());
        invalidate();
    }
    String average() { return Metrics.freq(samples.mean()); }
    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) { gradient = null; }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        long peak = samples.peak();
        float left = 16 * dp, right = getWidth() - left;
        float top = 21 * dp + paint.getTextSize(), bottom = getHeight() - top;
        if (left >= right || top >= bottom) return;
        paint.setColor(label);
        if (peak == 0) {
            c.drawText("暂无可读频率", left, getHeight() / 2f, paint);
            return;
        }
        c.drawText("峰值 " + Metrics.freq(peak), left, top - 9 * dp, paint);
        float baseline = bottom + 8 * dp - paint.ascent();
        String latest = "最新";
        c.drawText(latest, right - paint.measureText(latest), baseline, paint);
        if (samples.span() > 0) {
            String start = String.format(Locale.US, "−%.1f s", samples.span() / 1000d);
            String mid = String.format(Locale.US, "−%.1f s", samples.span() / 2000d);
            c.drawText(start, left, baseline, paint);
            float x = (left + right - paint.measureText(mid)) / 2;
            if (x > left + paint.measureText(start) + 6 * dp) c.drawText(mid, x, baseline, paint);
        }
        paint.setStrokeWidth(dp); paint.setAlpha(55);
        for (int i = 0; i <= 2; i++) {
            float y = top + (bottom - top) * i / 2;
            c.drawLine(left, y, right, y, paint);
        }
        if (gradient == null) gradient = new LinearGradient(0, top, 0, bottom,
                (line & 0xffffff) | 0x62000000, line & 0xffffff, Shader.TileMode.CLAMP);
        paint.setColor(line); paint.setStrokeWidth(2 * dp);
        float px = 0, py = 0;
        for (int i = 0; i < samples.size(); i++) {
            if (samples.value(i) < 0) continue;
            float x = left + (right - left) * samples.position(i);
            float y = bottom - (bottom - top) * samples.value(i) / peak;
            if (samples.connected(i)) {
                area.rewind(); area.moveTo(px, bottom); area.lineTo(px, py);
                area.lineTo(x, y); area.lineTo(x, bottom); area.close();
                paint.setShader(gradient); c.drawPath(area, paint); paint.setShader(null);
                c.drawLine(px, py, x, y, paint);
            }
            c.drawCircle(x, y, 2 * dp, paint);
            px = x; py = y;
        }
    }
}
