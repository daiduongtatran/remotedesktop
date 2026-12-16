package client;

/**
 * Bắt phím ở mức hệ thống (kể cả phím Windows, Alt+Tab) khi đang điều khiển máy khác.
 * Cài đặt thật nằm ở desktop/native/winhook (cần Java 22+ trên Windows); nếu không có thì
 * {@link #tryCreate} trả về null và app dùng cách bắt phím thường của Swing.
 */
public interface KeyHook {

    interface Listener {
        /** @param awtKeyCode mã KeyEvent.VK_* của AWT. Gọi từ luồng riêng, không phải EDT. */
        void onKey(int awtKeyCode, boolean pressed);
    }

    /** Bật/tắt chế độ giữ phím. Khi bật, phím không tới Windows của máy này mà chỉ gửi đi. */
    void setCapturing(boolean capturing);

    void close();

    static KeyHook tryCreate(Listener listener) {
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) return null;
        try {
            return (KeyHook) Class.forName("winhook.WindowsKeyHook")
                    .getConstructor(Listener.class).newInstance(listener);
        } catch (Throwable t) {
            // Java < 22, thiếu class, hoặc không cài được hook: dùng cách bắt phím thường
            return null;
        }
    }
}
