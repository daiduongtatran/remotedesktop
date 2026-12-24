package com.remotedesktop;

import android.content.Context;
import android.view.*;
import android.widget.*;

/**
 * Nút nổi mờ kiểu AssistiveTouch: kéo để di chuyển (tự dính vào cạnh), chạm để mở bảng tính năng.
 * View này phủ lên màn hình điều khiển; khi bảng đang đóng, chạm ngoài nút vẫn xuống lớp dưới.
 */
class AssistiveMenu extends FrameLayout {
    interface Actions {
        void control();
        void displayOff();
        void shutdown();
        void disconnect();
    }

    private static final float IDLE_ALPHA = 0.45f;

    private final View button;
    private TextView controlLabel;
    private final FrameLayout scrim;
    private final float density;
    private boolean onRight = true;
    private float verticalRatio = 0.35f;

    AssistiveMenu(Context context, Actions actions) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;

        button = new View(context);
        button.setBackgroundResource(R.drawable.bg_assist);
        button.setAlpha(IDLE_ALPHA);
        button.setContentDescription("Menu điều khiển");
        addView(button, new LayoutParams(dp(54), dp(54)));
        listenDrag();

        scrim = new FrameLayout(context);
        scrim.setBackgroundColor(0x66000000);
        scrim.setVisibility(GONE);
        scrim.setOnClickListener(v -> close());
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.bg_menu);
        panel.setPadding(dp(8), dp(8), dp(8), dp(8));
        panel.setClickable(true);
        LinearLayout top = new LinearLayout(context), bottom = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.addView(top);
        panel.addView(bottom);
        controlLabel = item(top, R.drawable.ic_touchpad, "Mở điều khiển", actions::control);
        item(top, R.drawable.ic_display_off, "Tắt màn hình", actions::displayOff);
        item(bottom, R.drawable.ic_power, "Tắt máy tính", actions::shutdown);
        item(bottom, R.drawable.ic_disconnect, "Ngắt kết nối", actions::disconnect);
        scrim.addView(panel, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // Đặt lại nút mỗi khi kích thước đổi (xoay máy, mở/ẩn bàn phím)
        addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) place();
        });
    }

    /** Đổi chữ của mục điều khiển theo trạng thái bảng touchpad + bàn phím. */
    void setControlOpen(boolean open) {
        controlLabel.setText(open ? "Đóng điều khiển" : "Mở điều khiển");
    }

    boolean isOpen() {
        return scrim.getVisibility() == VISIBLE;
    }

    void close() {
        scrim.setVisibility(GONE);
        button.setVisibility(VISIBLE);
    }

    private void open() {
        button.setVisibility(INVISIBLE);
        scrim.setVisibility(VISIBLE);
    }

    private TextView item(LinearLayout row, int icon, String label, Runnable action) {
        LinearLayout cell = new LinearLayout(getContext());
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        ImageView image = new ImageView(getContext());
        image.setImageResource(icon);
        cell.addView(image, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView text = new TextView(getContext());
        text.setText(label);
        text.setTextColor(0xFFECECEF);
        text.setTextSize(12);
        text.setGravity(Gravity.CENTER);
        text.setPadding(0, dp(8), 0, 0);
        cell.addView(text);
        cell.setOnClickListener(v -> {
            close();
            action.run();
        });
        row.addView(cell, new LinearLayout.LayoutParams(dp(112), dp(96)));
        return text;
    }

    private void listenDrag() {
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        button.setOnTouchListener(new OnTouchListener() {
            float downX, downY, startX, startY;
            boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX(); downY = e.getRawY();
                        startX = v.getX(); startY = v.getY();
                        dragging = false;
                        v.animate().cancel();
                        v.setAlpha(1f);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (!dragging && Math.hypot(dx, dy) < slop) return true;
                        dragging = true;
                        v.setX(clamp(startX + dx, getWidth() - v.getWidth()));
                        v.setY(clamp(startY + dy, getHeight() - v.getHeight()));
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.setAlpha(IDLE_ALPHA);
                        if (dragging) {
                            onRight = v.getX() + v.getWidth() / 2f > getWidth() / 2f;
                            int free = getHeight() - v.getHeight();
                            verticalRatio = free > 0 ? v.getY() / free : 0;
                            v.animate().x(edgeX()).setDuration(160).start();
                        } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                            open();
                        }
                        return true;
                    default:
                        return true;
                }
            }
        });
    }

    private float edgeX() {
        return onRight ? getWidth() - button.getWidth() - dp(6) : dp(6);
    }

    private void place() {
        button.post(() -> {
            button.animate().cancel();
            button.setX(edgeX());
            button.setY(verticalRatio * Math.max(0, getHeight() - button.getHeight()));
        });
    }

    private static float clamp(float v, float max) {
        return Math.max(0, Math.min(Math.max(0, max), v));
    }

    private int dp(float v) {
        return Math.round(v * density);
    }
}
