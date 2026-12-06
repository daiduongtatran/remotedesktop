package app;

import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Font;

/** Màu và font dùng chung: nền than chì trung tính, một màu nhấn xanh lục, không icon. */
final class Theme {
    private Theme() {}

    static final Color BG = new Color(0x151517);       // nền cửa sổ, ô nhập
    static final Color SURFACE = new Color(0x1E1E21);  // thẻ
    static final Color RAISED = new Color(0x2A2A2E);   // nút phụ, hàng được chọn
    static final Color BORDER = new Color(0x38383E);   // viền mảnh
    static final Color TEXT = new Color(0xECECEF);
    static final Color TEXT2 = new Color(0xA1A1AA);
    static final Color MUTED = new Color(0x8B8B95);
    static final Color ACCENT = new Color(0x3DD68C);   // chỉ dùng cho trạng thái "đang bật" và focus
    static final Color DANGER = new Color(0xFF6B6B);   // chữ báo lỗi
    static final Color LIVE_RED = new Color(0xD13438); // trạng thái "đang bị điều khiển"

    static final Font UI = new Font("Segoe UI", Font.PLAIN, 13);
    static final Font UI_MEDIUM = new Font("Segoe UI Semibold", Font.PLAIN, 13);
    static final Font SMALL = new Font("Segoe UI", Font.PLAIN, 12);
    static final Font TITLE = new Font("Segoe UI Semibold", Font.PLAIN, 18);
    static final Font MONO = new Font("Consolas", Font.PLAIN, 14);
    static final Font MONO_SMALL = new Font("Consolas", Font.PLAIN, 12);

    static void install() {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        UIManager.put("Panel.background", SURFACE);
        UIManager.put("OptionPane.background", SURFACE);
        UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("OptionPane.messageFont", UI);
        UIManager.put("OptionPane.buttonFont", UI);
        UIManager.put("Button.background", RAISED);
        UIManager.put("Button.foreground", TEXT);
        UIManager.put("Button.select", BORDER);
        UIManager.put("Button.focus", ACCENT);
        UIManager.put("Label.foreground", TEXT);
    }
}
