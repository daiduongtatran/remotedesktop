package common;

/**
 * Giao thức dùng chung giữa app máy tính và app Android.
 * Chi tiết định dạng gói tin xem docs/protocol.md.
 */
public final class Protocol {
    private Protocol() {}

    /** Cổng TCP: xác thực, lệnh chuột/phím, ảnh màn hình. */
    public static final int TCP_PORT = 5000;
    /** Cổng UDP broadcast: chỉ dùng để tự tìm máy trong LAN. */
    public static final int UDP_DISCOVERY_PORT = 5001;

    // Mã lệnh (chỉ khai báo, chưa dùng)
    public static final byte AUTH = 1;
    public static final byte MOUSE_MOVE = 2;
    public static final byte MOUSE_CLICK = 3;
    public static final byte MOUSE_WHEEL = 4;
    public static final byte KEY = 5;
    public static final byte FRAME = 6;
}
