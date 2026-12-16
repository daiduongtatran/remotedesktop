package com.remotedesktop;

import android.app.Activity;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import common.Protocol;

/** Hiện màn hình máy tính. Chạm = chuột trái, giữ = chuột phải, kéo = kéo thả, 2 ngón = cuộn. */
public class RemoteActivity extends Activity {
    private Connection connection;
    private ImageView screen;
    private boolean dragging, scrolled;
    private float scroll;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        connection = MainActivity.connection;
        MainActivity.connection = null;
        if (connection == null) { finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        screen = new ImageView(this); // mặc định giữ tỉ lệ, canh giữa
        setContentView(screen);
        listenTouch();

        Connection c = connection;
        new Thread(() -> {
            try {
                c.receive(jpeg -> {
                    android.graphics.Bitmap b = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
                    if (b != null) screen.post(() -> screen.setImageBitmap(b));
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, "Mất kết nối.", Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        }).start();
    }

    private void listenTouch() {
        GestureDetector gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (move(e.getX(), e.getY())) click(Protocol.BUTTON_LEFT);
                return true;
            }

            @Override public void onLongPress(MotionEvent e) {
                if (!scrolled && move(e.getX(), e.getY())) click(Protocol.BUTTON_RIGHT);
            }

            @Override public boolean onScroll(MotionEvent start, MotionEvent e, float dx, float dy) {
                if (e.getPointerCount() > 1) {
                    scrolled = true;
                    scroll += dy;
                    int notches = (int) (scroll / 60);
                    if (notches != 0) {
                        scroll -= notches * 60;
                        connection.send(o -> Protocol.writeMouseWheel(o, notches));
                    }
                } else if (!scrolled && start != null) {
                    if (!dragging && move(start.getX(), start.getY())) {
                        dragging = true;
                        button(Protocol.BUTTON_LEFT, true);
                    }
                    move(e.getX(), e.getY());
                }
                return true;
            }
        });
        screen.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) { scrolled = false; scroll = 0; }
            gestures.onTouchEvent(e);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                    || action == MotionEvent.ACTION_POINTER_DOWN) release();
            return true;
        });
    }

    /** Đổi điểm chạm sang tọa độ tỉ lệ 0..1 trên ảnh rồi gửi. */
    private boolean move(float x, float y) {
        if (screen.getDrawable() == null) return false;
        float[] p = {x, y};
        android.graphics.Matrix inverse = new android.graphics.Matrix();
        screen.getImageMatrix().invert(inverse);
        inverse.mapPoints(p);
        float rx = Math.max(0, Math.min(1, p[0] / screen.getDrawable().getIntrinsicWidth()));
        float ry = Math.max(0, Math.min(1, p[1] / screen.getDrawable().getIntrinsicHeight()));
        connection.send(o -> Protocol.writeMouseMove(o, rx, ry));
        return true;
    }

    private void button(byte b, boolean pressed) {
        connection.send(o -> Protocol.writeMouseClick(o, b, pressed));
    }

    private void click(byte b) { button(b, true); button(b, false); }

    private void release() {
        if (dragging) { dragging = false; button(Protocol.BUTTON_LEFT, false); }
    }

    @Override
    protected void onDestroy() {
        if (connection != null) { release(); connection.close(); }
        super.onDestroy();
    }
}
