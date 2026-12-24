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
    private WindowsKeyboard keyboard;
    private TouchpadPanel touchpad;
    private float curX = 0.5f, curY = 0.5f; // vị trí con trỏ trên máy tính (tỉ lệ 0..1), để touchpad di chuyển tương đối
    private AssistiveMenu menu;
    private TextView banner;
    private boolean dragging, scrolled;
    private float scroll;
    private final Runnable hideBanner = () -> banner.setVisibility(View.GONE);

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        connection = MainActivity.connection;
        MainActivity.connection = null;
        if (connection == null) { finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(buildLayout());
        listenTouch();

        Connection c = connection;
        c.send(Protocol::writeHello); // máy tính trả về thông báo "Đã kết nối với <tên máy>"
        new Thread(() -> {
            try {
                c.receive(new Connection.Events() {
                    @Override public void onFrame(byte[] jpeg) {
                        android.graphics.Bitmap b = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
                        if (b != null) screen.post(() -> screen.setImageBitmap(b));
                    }

                    @Override public void onNotice(String message) {
                        runOnUiThread(() -> showBanner(message));
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, "Mất kết nối với máy tính", Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        }).start();
    }

    /** Màn hình máy tính ở trên, bàn phím (ẩn sẵn) ở dưới; thông báo và nút nổi phủ lên trên. */
    private View buildLayout() {
        float density = getResources().getDisplayMetrics().density;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        screen = new ImageView(this); // mặc định giữ tỉ lệ, canh giữa
        column.addView(screen, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        Connection c = connection;
        keyboard = new WindowsKeyboard(this, new WindowsKeyboard.Actions() {
            @Override public void send(Connection.Command command) { c.send(command); }
            @Override public void hide() { keyboard.setVisibility(View.GONE); }
        });
        keyboard.setVisibility(View.GONE);
        column.addView(keyboard, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        touchpad = new TouchpadPanel(this, c.remoteW, c.remoteH, new TouchpadPanel.Actions() {
            @Override public void move(float dx, float dy) {
                curX = Math.max(0, Math.min(1, curX + dx));
                curY = Math.max(0, Math.min(1, curY + dy));
                float x = curX, y = curY;
                c.send(o -> Protocol.writeMouseMove(o, x, y));
            }
            @Override public void button(byte b, boolean pressed) { c.send(o -> Protocol.writeMouseClick(o, b, pressed)); }
            @Override public void wheel(int notches) { c.send(o -> Protocol.writeMouseWheel(o, notches)); }
        });
        touchpad.setVisibility(View.GONE);
        column.addView(touchpad, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, padHeight()));
        root.addView(column);

        menu = new AssistiveMenu(this, new AssistiveMenu.Actions() {
            @Override public void keyboard() {
                boolean show = keyboard.getVisibility() != View.VISIBLE;
                touchpad.setVisibility(View.GONE);
                keyboard.setVisibility(show ? View.VISIBLE : View.GONE);
            }
            @Override public void touchpad() {
                boolean show = touchpad.getVisibility() != View.VISIBLE;
                keyboard.setVisibility(View.GONE);
                touchpad.setVisibility(show ? View.VISIBLE : View.GONE);
            }
            @Override public void displayOff() { confirmDisplayOff(); }
            @Override public void shutdown() { confirmShutdown(); }
            @Override public void disconnect() { finish(); }
        });
        root.addView(menu);

        banner = new TextView(this);
        banner.setBackgroundResource(R.drawable.bg_banner);
        banner.setTextColor(0xFFECECEF);
        banner.setTextSize(13);
        int h = Math.round(16 * density), v = Math.round(10 * density);
        banner.setPadding(h, v, h, v);
        banner.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = Math.round(16 * density);
        root.addView(banner, lp);
        return root;
    }

    /** Chiều cao touchpad: khoảng một phần ba màn hình điện thoại. */
    private int padHeight() {
        return Math.round(getResources().getDisplayMetrics().heightPixels * 0.36f);
    }

    private void showBanner(String message) {
        banner.removeCallbacks(hideBanner);
        banner.setText(message);
        banner.setVisibility(View.VISIBLE);
        banner.postDelayed(hideBanner, 3500);
    }

    private android.app.AlertDialog.Builder dialog() {
        return new android.app.AlertDialog.Builder(this,
                android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    private void confirmDisplayOff() {
        dialog().setTitle("Tắt màn hình máy tính?")
                .setMessage("Một số laptop sẽ ngủ luôn khi tắt màn hình, lúc đó kết nối bị ngắt và phải mở máy bằng tay.")
                .setNegativeButton("Thôi", null)
                .setPositiveButton("Tắt màn hình", (d, w) -> system(Protocol.SYSTEM_DISPLAY_OFF))
                .show();
    }

    private void confirmShutdown() {
        dialog().setTitle("Tắt máy tính?")
                .setMessage("Máy tính sẽ tắt sau 15 giây. File chưa lưu có thể bị mất.")
                .setNegativeButton("Thôi", null)
                .setPositiveButton("Tắt máy", (d, w) -> {
                    system(Protocol.SYSTEM_SHUTDOWN);
                    offerCancelShutdown();
                })
                .show();
    }

    private void offerCancelShutdown() {
        android.app.AlertDialog pending = dialog().setTitle("Máy tính sắp tắt")
                .setMessage("Bạn có 15 giây để hủy.")
                .setNegativeButton("Đóng", null)
                .setPositiveButton("Hủy tắt máy", (d, w) -> system(Protocol.SYSTEM_CANCEL_SHUTDOWN))
                .show();
        screen.postDelayed(() -> {
            if (!isDestroyed() && pending.isShowing()) pending.dismiss();
        }, 15_000);
    }

    private void system(byte action) {
        connection.send(o -> Protocol.writeSystem(o, action));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (menu.isOpen()) menu.close();
        else if (keyboard.getVisibility() == View.VISIBLE) keyboard.setVisibility(View.GONE);
        else if (touchpad.getVisibility() == View.VISIBLE) touchpad.setVisibility(View.GONE);
        else super.onBackPressed();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if (keyboard != null) keyboard.build();
        if (touchpad != null) touchpad.getLayoutParams().height = padHeight();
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
        curX = rx; curY = ry;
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
        if (keyboard != null) keyboard.releaseEverything();
        if (connection != null) { release(); connection.close(); }
        super.onDestroy();
    }
}
