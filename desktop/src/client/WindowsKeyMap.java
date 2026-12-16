package client;

import java.awt.event.KeyEvent;

/** Đổi mã phím ảo của Windows (VK_*) sang mã KeyEvent.VK_* của AWT dùng trong giao thức. */
public final class WindowsKeyMap {
    private WindowsKeyMap() {}

    /** @return mã AWT, hoặc 0 nếu phím không được hỗ trợ. */
    public static int fromWindowsVk(int vk) {
        // Chữ, số, mũi tên, F1-F12, numpad... trùng mã giữa Windows và AWT
        if (vk >= 0x30 && vk <= 0x39) return vk;                // 0-9
        if (vk >= 0x41 && vk <= 0x5A) return vk;                // A-Z
        if (vk >= 0x60 && vk <= 0x6F) return vk;                // numpad
        if (vk >= 0x70 && vk <= 0x7B) return vk;                // F1-F12
        if (vk >= 0x7C && vk <= 0x87) return 0xF000 + (vk - 0x7C); // F13-F24
        return switch (vk) {
            case 0x08 -> KeyEvent.VK_BACK_SPACE;
            case 0x09 -> KeyEvent.VK_TAB;
            case 0x0D -> KeyEvent.VK_ENTER;
            case 0x10, 0xA0, 0xA1 -> KeyEvent.VK_SHIFT;
            case 0x11, 0xA2, 0xA3 -> KeyEvent.VK_CONTROL;
            case 0x12, 0xA4, 0xA5 -> KeyEvent.VK_ALT;
            case 0x13 -> KeyEvent.VK_PAUSE;
            case 0x14 -> KeyEvent.VK_CAPS_LOCK;
            case 0x1B -> KeyEvent.VK_ESCAPE;
            case 0x20 -> KeyEvent.VK_SPACE;
            case 0x21 -> KeyEvent.VK_PAGE_UP;
            case 0x22 -> KeyEvent.VK_PAGE_DOWN;
            case 0x23 -> KeyEvent.VK_END;
            case 0x24 -> KeyEvent.VK_HOME;
            case 0x25 -> KeyEvent.VK_LEFT;
            case 0x26 -> KeyEvent.VK_UP;
            case 0x27 -> KeyEvent.VK_RIGHT;
            case 0x28 -> KeyEvent.VK_DOWN;
            case 0x2C -> KeyEvent.VK_PRINTSCREEN;
            case 0x2D -> KeyEvent.VK_INSERT;
            case 0x2E -> KeyEvent.VK_DELETE;
            case 0x5B, 0x5C -> KeyEvent.VK_WINDOWS;
            case 0x5D -> KeyEvent.VK_CONTEXT_MENU;
            case 0x90 -> KeyEvent.VK_NUM_LOCK;
            case 0x91 -> KeyEvent.VK_SCROLL_LOCK;
            case 0xBA -> KeyEvent.VK_SEMICOLON;
            case 0xBB -> KeyEvent.VK_EQUALS;
            case 0xBC -> KeyEvent.VK_COMMA;
            case 0xBD -> KeyEvent.VK_MINUS;
            case 0xBE -> KeyEvent.VK_PERIOD;
            case 0xBF -> KeyEvent.VK_SLASH;
            case 0xC0 -> KeyEvent.VK_BACK_QUOTE;
            case 0xDB -> KeyEvent.VK_OPEN_BRACKET;
            case 0xDC -> KeyEvent.VK_BACK_SLASH;
            case 0xDD -> KeyEvent.VK_CLOSE_BRACKET;
            case 0xDE -> KeyEvent.VK_QUOTE;
            default -> 0;
        };
    }
}
