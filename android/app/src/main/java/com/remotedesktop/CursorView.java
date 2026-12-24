package com.remotedesktop;

import android.content.Context;
import android.graphics.*;
import android.widget.ImageView;

/** Con trỏ chuột vẽ ngay trên điện thoại, nên di chuyển tức thì, không phải chờ ảnh từ máy tính. */
class CursorView extends android.view.View {
    private final ImageView screen;
    private final Path arrow = new Path();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float size;
    private final float[] pt = new float[2];
    private float x, y;
    private boolean known;

    CursorView(Context context, ImageView screen) {
        super(context);
        this.screen = screen;
        size = 1.15f * context.getResources().getDisplayMetrics().density;
        arrow.moveTo(0, 0);
        arrow.lineTo(0, 16);
        arrow.lineTo(4, 12.5f);
        arrow.lineTo(7, 19);
        arrow.lineTo(9.5f, 18);
        arrow.lineTo(6.5f, 11.5f);
        arrow.lineTo(12, 11.5f);
        arrow.close();
        fill.setColor(Color.WHITE);
        stroke.setColor(Color.BLACK);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.2f);
        setClickable(false);
    }

    /** Vị trí theo tỉ lệ 0..1 trên màn hình máy tính. */
    void setPosition(float rx, float ry) {
        x = rx;
        y = ry;
        known = true;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!known || screen.getDrawable() == null) return;
        pt[0] = x * screen.getDrawable().getIntrinsicWidth();
        pt[1] = y * screen.getDrawable().getIntrinsicHeight();
        screen.getImageMatrix().mapPoints(pt);
        canvas.save();
        canvas.translate(pt[0], pt[1]);
        canvas.scale(size, size);
        canvas.drawPath(arrow, fill);
        canvas.drawPath(arrow, stroke);
        canvas.restore();
    }
}
