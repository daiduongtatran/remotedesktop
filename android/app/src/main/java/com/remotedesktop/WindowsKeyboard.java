package com.remotedesktop;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import common.Protocol;
import java.util.*;

/**
 * Bàn phím kiểu Windows thu nhỏ, gửi lệnh KEY với mã KeyEvent.VK_* của AWT.
 * - Phím nhận ngay khi chạm xuống (không đợi nhả), nhả tay thì nhả phím; giữ lâu thì lặp phím.
 * - Ctrl, Alt, Shift: giữ ngón tay để tổ hợp, hoặc chạm nhanh một lần để "dính" tới phím kế tiếp.
 * - Win: chạm một lần là mở Start; giữ Win rồi chạm phím khác để làm tổ hợp (Win+E, Win+D...).
 * Có thể bấm nhiều phím cùng lúc bằng nhiều ngón.
 */
class WindowsKeyboard extends LinearLayout {
    interface Actions {
        void send(Connection.Command command);
        void hide();
    }

    // Mã phím của java.awt.event.KeyEvent (Android không có java.awt)
    private static final int BACK_SPACE = 8, TAB = 9, ENTER = 10, SHIFT = 16, CONTROL = 17, ALT = 18,
            CAPS_LOCK = 20, ESCAPE = 27, SPACE = 32, LEFT = 37, UP = 38, RIGHT = 39, DOWN = 40,
            COMMA = 44, MINUS = 45, PERIOD = 46, SLASH = 47, SEMICOLON = 59, EQUALS = 61,
            OPEN_BRACKET = 91, BACK_SLASH = 92, CLOSE_BRACKET = 93, DELETE = 127, QUOTE = 222,
            WINDOWS = 524, HIDE = -1;

    private static final int KEY_COLOR = 0xFF2A2A2E, DOWN_COLOR = 0xFF55555C, LATCH_COLOR = 0xFF3DD68C;
    private static final long REPEAT_DELAY_MS = 380, REPEAT_EVERY_MS = 45;

    private final Actions actions;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<Integer, TextView> views = new HashMap<>();
    /** Phím đang được ngón tay giữ. */
    private final Set<Integer> held = new HashSet<>();
    /** Ctrl/Alt/Shift đã "dính": máy tính đang coi là nhấn, nhả sau phím kế tiếp. */
    private final Set<Integer> latched = new LinkedHashSet<>();
    /** Phím chỉnh đang giữ mà trong lúc giữ đã có phím khác được bấm (nghĩa là đang làm tổ hợp). */
    private final Set<Integer> usedAsModifier = new HashSet<>();
    private final float density;

    WindowsKeyboard(Context context, Actions actions) {
        super(context);
        this.actions = actions;
        density = context.getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setBackgroundColor(0xFF151517);
        build();
    }

    /** Dựng lại các phím, gọi khi xoay màn hình để đổi chiều cao phím. */
    void build() {
        releaseEverything();
        removeAllViews();
        views.clear();
        int pad = dp(3);
        setPadding(pad, pad, pad, pad);

        LinearLayout r = row();
        key(r, "Esc", ESCAPE, 1.3f);
        for (char c : "1234567890".toCharArray()) key(r, String.valueOf(c), c, 1);
        key(r, "-", MINUS, 1);
        key(r, "=", EQUALS, 1);
        key(r, "⌫", BACK_SPACE, 1.5f);

        r = row();
        key(r, "Tab", TAB, 1.4f);
        for (char c : "QWERTYUIOP".toCharArray()) key(r, String.valueOf((char) (c + 32)), c, 1);
        key(r, "[", OPEN_BRACKET, 1);
        key(r, "]", CLOSE_BRACKET, 1);
        key(r, "\\", BACK_SLASH, 1.2f);

        r = row();
        key(r, "Caps", CAPS_LOCK, 1.7f);
        for (char c : "ASDFGHJKL".toCharArray()) key(r, String.valueOf((char) (c + 32)), c, 1);
        key(r, ";", SEMICOLON, 1);
        key(r, "'", QUOTE, 1);
        key(r, "Enter", ENTER, 1.9f);

        r = row();
        key(r, "Shift", SHIFT, 2.1f);
        for (char c : "ZXCVBNM".toCharArray()) key(r, String.valueOf((char) (c + 32)), c, 1);
        key(r, ",", COMMA, 1);
        key(r, ".", PERIOD, 1);
        key(r, "/", SLASH, 1);
        key(r, "↑", UP, 1);
        key(r, "Del", DELETE, 1.3f);

        r = row();
        key(r, "Ctrl", CONTROL, 1.5f);
        key(r, "Win", WINDOWS, 1.5f);
        key(r, "Alt", ALT, 1.4f);
        key(r, "", SPACE, 5);
        key(r, "←", LEFT, 1);
        key(r, "↓", DOWN, 1);
        key(r, "→", RIGHT, 1);
        key(r, "Ẩn", HIDE, 1.4f);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(getContext());
        boolean landscape = getResources().getDisplayMetrics().widthPixels
                > getResources().getDisplayMetrics().heightPixels;
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, dp(landscape ? 34 : 46)));
        return row;
    }

    private void key(LinearLayout row, String label, int code, float weight) {
        TextView key = new TextView(getContext());
        key.setText(label);
        key.setGravity(Gravity.CENTER);
        key.setTextColor(0xFFECECEF);
        key.setTextSize(label.length() > 1 ? 10 : 15);
        key.setMaxLines(1);
        paint(key, KEY_COLOR, 0xFFECECEF);
        views.put(code, key);
        key.setOnTouchListener(new OnTouchListener() {
            Runnable repeat;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                    case MotionEvent.ACTION_POINTER_DOWN:
                        if (e.getActionIndex() != 0 && e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) return true;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        down(code);
                        if (repeats(code)) {
                            repeat = new Runnable() {
                                @Override public void run() {
                                    sendKey(code, true);
                                    handler.postDelayed(this, REPEAT_EVERY_MS);
                                }
                            };
                            handler.postDelayed(repeat, REPEAT_DELAY_MS);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (repeat != null) { handler.removeCallbacks(repeat); repeat = null; }
                        up(code);
                        return true;
                    default:
                        return true;
                }
            }
        });
        LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, weight);
        lp.setMargins(dp(1.5f), dp(2), dp(1.5f), dp(2));
        row.addView(key, lp);
    }

    private static boolean isModifier(int code) {
        return code == SHIFT || code == CONTROL || code == ALT || code == WINDOWS;
    }

    /** Chữ, số, mũi tên, xóa... lặp khi giữ; Caps Lock và các phím chỉnh thì không. */
    private static boolean repeats(int code) {
        return code != HIDE && code != CAPS_LOCK && !isModifier(code);
    }

    private void down(int code) {
        if (code == HIDE) return;
        held.add(code);
        TextView v = views.get(code);
        if (v != null) paint(v, DOWN_COLOR, 0xFFECECEF);
        if (isModifier(code)) {
            if (latched.contains(code)) return; // chạm lần nữa để nhả: xử lý lúc nhấc tay
            sendKey(code, true);
        } else {
            // Đang có phím chỉnh giữ bằng ngón khác: đánh dấu là đang làm tổ hợp
            for (int m : held) if (isModifier(m)) usedAsModifier.add(m);
            sendKey(code, true);
        }
    }

    private void up(int code) {
        if (code == HIDE) { actions.hide(); return; }
        held.remove(code);
        TextView v = views.get(code);
        if (isModifier(code)) {
            boolean combo = usedAsModifier.remove(code);
            if (latched.remove(code)) {
                sendKey(code, false); // chạm lần hai: nhả phím đang dính
            } else if (code != WINDOWS && !combo) {
                latched.add(code); // chạm nhanh một mình: dính tới phím kế tiếp
                if (v != null) { paint(v, LATCH_COLOR, 0xFF151517); return; }
            } else {
                sendKey(code, false); // giữ để tổ hợp, hoặc Win: nhả luôn (Win nhả ra là mở Start)
            }
        } else {
            sendKey(code, false);
            // Phím thường đã dùng xong: nhả các phím chỉnh đang dính
            for (int m : new ArrayList<>(latched)) {
                latched.remove(m);
                sendKey(m, false);
                TextView mv = views.get(m);
                if (mv != null) paint(mv, KEY_COLOR, 0xFFECECEF);
            }
        }
        if (v != null) paint(v, latched.contains(code) ? LATCH_COLOR : KEY_COLOR,
                latched.contains(code) ? 0xFF151517 : 0xFFECECEF);
    }

    private void sendKey(int code, boolean pressed) {
        actions.send(out -> Protocol.writeKey(out, code, pressed));
    }

    /** Nhả mọi phím đang nhấn bên máy tính (khi xoay màn hình, ẩn bàn phím, đóng app). */
    void releaseEverything() {
        handler.removeCallbacksAndMessages(null);
        Set<Integer> all = new LinkedHashSet<>(held);
        all.addAll(latched);
        for (int code : all) if (code != HIDE) sendKey(code, false);
        held.clear();
        latched.clear();
        usedAsModifier.clear();
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility != VISIBLE) releaseEverything();
    }

    private void paint(TextView key, int color, int text) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(6));
        key.setBackground(bg);
        key.setTextColor(text);
    }

    private int dp(float v) {
        return Math.round(v * density);
    }
}
