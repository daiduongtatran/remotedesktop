package server;

import javax.swing.JWindow;
import java.awt.Color;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * Khung đỏ quanh màn hình khi đang bị điều khiển (giống Microsoft Teams khi chia sẻ màn hình).
 * Gồm 4 thanh mỏng ở 4 cạnh, không chiếm focus. Chỉ gọi từ luồng giao diện (EDT).
 */
public final class ControlBorder {
    private static final Color RED = new Color(0xD13438);
    private static final int THICKNESS = 4;

    private final List<JWindow> bars = new ArrayList<>();

    public void show() {
        if (!bars.isEmpty()) return;
        Rectangle b = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getBounds();
        int t = THICKNESS;
        addBar(b.x, b.y, b.width, t);                          // trên
        addBar(b.x, b.y + b.height - t, b.width, t);           // dưới
        addBar(b.x, b.y + t, t, b.height - 2 * t);             // trái
        addBar(b.x + b.width - t, b.y + t, t, b.height - 2 * t); // phải
    }

    public void hide() {
        for (JWindow w : bars) w.dispose();
        bars.clear();
    }

    private void addBar(int x, int y, int w, int h) {
        JWindow win = new JWindow();
        win.setFocusableWindowState(false);
        win.setAlwaysOnTop(true);
        win.getContentPane().setBackground(RED);
        win.setBounds(x, y, w, h);
        win.setVisible(true);
        bars.add(win);
    }
}
