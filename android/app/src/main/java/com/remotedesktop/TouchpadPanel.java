package com.remotedesktop;

import android.content.Context;
import android.view.*;
import android.widget.*;

/**
 * Touchpad như laptop. Vuốt 1 ngón = di chuột, chạm = click trái, chạm 2 ngón = click phải,
 * vuốt 2 ngón = cuộn, chạm rồi chạm giữ kéo = kéo thả. Có hai nút trái/phải ở dưới.
 */
class TouchpadPanel extends LinearLayout {
    interface Actions {
        /** Di chuyển tương đối, tính theo tỉ lệ của màn hình máy tính (đã nhân độ nhạy). */
        void move(float dxRatio, float dyRatio);
        void button(byte button, boolean pressed);
        void wheel(int notches);
    }

    private static final long TAP_MS = 220, DOUBLE_TAP_MS = 320;
    private static final float GAIN = 1.6f, SCROLL_PX = 36f;

    private final Actions actions;
    private final float density;
    private final int slop;
    private final int remoteW, remoteH;

    TouchpadPanel(Context context, int remoteW, int remoteH, Actions actions) {
        super(context);
        this.actions = actions;
        this.remoteW = Math.max(1, remoteW);
        this.remoteH = Math.max(1, remoteH);
        density = context.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setOrientation(VERTICAL);
        setBackgroundColor(0xFF151517);
        setPadding(dp(8), dp(8), dp(8), dp(8));

        Pad pad = new Pad(context);
        pad.setBackgroundResource(R.drawable.bg_pad);
        addView(pad, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout buttons = new LinearLayout(context);
        addView(buttons, new LayoutParams(LayoutParams.MATCH_PARENT, dp(52)));
        buttons.addView(clickButton("Chuột trái", Protocol_LEFT), weight());
        buttons.addView(clickButton("Chuột phải", Protocol_RIGHT), weight());
    }

    private static final byte Protocol_LEFT = common.Protocol.BUTTON_LEFT;
    private static final byte Protocol_RIGHT = common.Protocol.BUTTON_RIGHT;

    private LayoutParams weight() {
        LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
        lp.setMargins(dp(3), dp(8), dp(3), 0);
        return lp;
    }

    private TextView clickButton(String label, byte button) {
        TextView b = new TextView(getContext());
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(0xFFECECEF);
        b.setTextSize(14);
        b.setBackgroundResource(R.drawable.bg_button_secondary);
        b.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setAlpha(0.6f);
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    actions.button(button, true);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setAlpha(1f);
                    actions.button(button, false);
                    return true;
                default:
                    return true;
            }
        });
        return b;
    }

    private int dp(float v) { return Math.round(v * density); }

    private final class Pad extends View {
        private float lastX, lastY, downX, downY, scrollAcc;
        private long downTime, lastTapUp;
        private boolean moved, scrolled, dragging, twoFingers;
        private int phoneWidth = 1;

        Pad(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xFF6E6E78);
            p.setTextSize(13 * density);
            p.setTextAlign(android.graphics.Paint.Align.CENTER);
            canvas.drawText("Vuốt để di chuyển chuột", getWidth() / 2f, getHeight() / 2f, p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    phoneWidth = Math.max(1, getResources().getDisplayMetrics().widthPixels);
                    lastX = downX = e.getX();
                    lastY = downY = e.getY();
                    downTime = e.getEventTime();
                    moved = scrolled = twoFingers = false;
                    scrollAcc = 0;
                    // Chạm rồi chạm lại ngay: giữ nút trái để kéo thả (không kéo = double click)
                    if (downTime - lastTapUp < DOUBLE_TAP_MS) {
                        dragging = true;
                        actions.button(common.Protocol.BUTTON_LEFT, true);
                    }
                    return true;
                }
                case MotionEvent.ACTION_POINTER_DOWN:
                    twoFingers = true;
                    lastY = midY(e);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (e.getPointerCount() >= 2) {
                        float y = midY(e);
                        scrollAcc += lastY - y;
                        lastY = y;
                        int notches = (int) (scrollAcc / SCROLL_PX);
                        if (notches != 0) {
                            scrollAcc -= notches * SCROLL_PX;
                            scrolled = true;
                            actions.wheel(notches);
                        }
                        return true;
                    }
                    if (twoFingers) return true; // vừa nhấc bớt 1 ngón: bỏ qua cho khỏi giật
                    float dx = e.getX() - lastX, dy = e.getY() - lastY;
                    if (!moved && Math.hypot(e.getX() - downX, e.getY() - downY) < slop) return true;
                    moved = true;
                    lastX = e.getX();
                    lastY = e.getY();
                    float speed = (float) Math.hypot(dx, dy);
                    float accel = 1f + Math.min(speed / 25f, 1.5f); // vuốt nhanh thì đi xa hơn
                    float k = GAIN * accel / phoneWidth;
                    actions.move(dx * k, dy * k * remoteW / remoteH);
                    return true;
                }
                case MotionEvent.ACTION_POINTER_UP:
                    if (e.getPointerCount() == 2) {
                        // 2 ngón chạm nhanh, không cuộn = click phải
                        if (!scrolled && e.getEventTime() - downTime < 350) {
                            actions.button(common.Protocol.BUTTON_RIGHT, true);
                            actions.button(common.Protocol.BUTTON_RIGHT, false);
                            moved = true; // đừng tính thêm là click trái khi nhấc ngón còn lại
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                    boolean tap = up && !moved && !scrolled && !twoFingers
                            && e.getEventTime() - downTime < TAP_MS;
                    if (dragging) {
                        dragging = false;
                        actions.button(common.Protocol.BUTTON_LEFT, false);
                        lastTapUp = 0;
                    } else if (tap) {
                        actions.button(common.Protocol.BUTTON_LEFT, true);
                        actions.button(common.Protocol.BUTTON_LEFT, false);
                        lastTapUp = e.getEventTime();
                    } else {
                        lastTapUp = 0;
                    }
                    return true;
                }
                default:
                    return true;
            }
        }

        private float midY(MotionEvent e) {
            return (e.getY(0) + e.getY(1)) / 2f;
        }
    }
}
