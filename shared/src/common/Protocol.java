package common;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Giao thức dùng chung giữa app máy tính và app Android (xem docs/protocol.md).
 * Không dùng java.awt để Android dùng lại được. Thứ tự byte: big-endian
 * (mặc định của DataInputStream/DataOutputStream).
 */
public final class Protocol {
    private Protocol() {}

    // ---- Mạng ----
    /** Cổng TCP: xác thực, lệnh chuột/phím, ảnh màn hình. */
    public static final int TCP_PORT = 5000;
    /** Cổng UDP broadcast: chỉ dùng để tự tìm máy trong LAN. */
    public static final int UDP_DISCOVERY_PORT = 5001;

    // ---- UDP discovery ----
    public static final String DISCOVER_REQUEST = "RD_DISCOVER";
    public static final String DISCOVER_REPLY_PREFIX = "RD_HERE";
    public static final String DISCOVER_SEPARATOR = "|";

    // ---- Mã lệnh (1 byte đầu của mỗi gói tin) ----
    public static final byte AUTH = 1;        // C→S: UTF mật khẩu
    public static final byte AUTH_OK = 2;     // S→C: int width, int height
    public static final byte AUTH_FAIL = 3;   // S→C: (không có dữ liệu), rồi đóng
    public static final byte FRAME = 4;       // S→C: int length, byte[length] JPEG
    public static final byte MOUSE_MOVE = 5;  // C→S: float x, float y (0..1)
    public static final byte MOUSE_CLICK = 6; // C→S: byte nút, boolean nhấn
    public static final byte MOUSE_WHEEL = 7; // C→S: int số nấc
    public static final byte KEY = 8;         // C→S: int mã VK_*, boolean nhấn
    public static final byte DISCONNECT = 9;  // hai chiều: (không có dữ liệu)
    public static final byte HELLO = 10;      // C→S: (không có dữ liệu), xin server trả NOTICE chào
    public static final byte SYSTEM = 11;     // C→S: byte hành động SYSTEM_*
    public static final byte NOTICE = 12;     // S→C: UTF thông báo; chỉ gửi để trả lời HELLO/SYSTEM
    public static final byte CURSOR_ON = 13;  // C→S: (không có dữ liệu), xin server gửi vị trí con trỏ qua CURSOR
    public static final byte FRAME_ACK = 15; // C→S: (không có dữ liệu), báo đã nhận xong 1 FRAME (điều khiển luồng + đo độ trễ)
    public static final byte FRAME_DELTA = 16; // S→C: int count, rồi count lần {short x, short y, int len, byte[len] JPEG}: chỉ các vùng ảnh thay đổi
    public static final byte CURSOR = 14;     // S→C: float x, float y (0..1); chỉ gửi sau khi nhận CURSOR_ON

    // ---- Hành động của lệnh SYSTEM ----
    public static final byte SYSTEM_SHUTDOWN = 1;
    public static final byte SYSTEM_CANCEL_SHUTDOWN = 2;
    public static final byte SYSTEM_DISPLAY_OFF = 3;

    // ---- Nút chuột ----
    public static final byte BUTTON_LEFT = 1;
    public static final byte BUTTON_MIDDLE = 2;
    public static final byte BUTTON_RIGHT = 3;

    /** Giới hạn kích thước 1 khung hình (chống dữ liệu rác làm tràn bộ nhớ). */
    public static final int MAX_FRAME_BYTES = 16 * 1024 * 1024;

    // ---- Hàm tiện ích ghi gói tin ----
    public static void writeAuth(DataOutputStream out, String password) throws IOException {
        out.writeByte(AUTH);
        out.writeUTF(password);
        out.flush();
    }

    public static void writeAuthOk(DataOutputStream out, int width, int height) throws IOException {
        out.writeByte(AUTH_OK);
        out.writeInt(width);
        out.writeInt(height);
        out.flush();
    }

    public static void writeAuthFail(DataOutputStream out) throws IOException {
        out.writeByte(AUTH_FAIL);
        out.flush();
    }

    public static void writeFrame(DataOutputStream out, byte[] jpeg) throws IOException {
        out.writeByte(FRAME);
        out.writeInt(jpeg.length);
        out.write(jpeg);
        out.flush();
    }

    public static void writeMouseMove(DataOutputStream out, float x, float y) throws IOException {
        out.writeByte(MOUSE_MOVE);
        out.writeFloat(x);
        out.writeFloat(y);
        out.flush();
    }

    public static void writeMouseClick(DataOutputStream out, byte button, boolean pressed) throws IOException {
        out.writeByte(MOUSE_CLICK);
        out.writeByte(button);
        out.writeBoolean(pressed);
        out.flush();
    }

    public static void writeMouseWheel(DataOutputStream out, int notches) throws IOException {
        out.writeByte(MOUSE_WHEEL);
        out.writeInt(notches);
        out.flush();
    }

    public static void writeKey(DataOutputStream out, int vkCode, boolean pressed) throws IOException {
        out.writeByte(KEY);
        out.writeInt(vkCode);
        out.writeBoolean(pressed);
        out.flush();
    }

    public static void writeDisconnect(DataOutputStream out) throws IOException {
        out.writeByte(DISCONNECT);
        out.flush();
    }

    public static void writeHello(DataOutputStream out) throws IOException {
        out.writeByte(HELLO);
        out.flush();
    }

    public static void writeSystem(DataOutputStream out, byte action) throws IOException {
        out.writeByte(SYSTEM);
        out.writeByte(action);
        out.flush();
    }

    public static void writeNotice(DataOutputStream out, String message) throws IOException {
        out.writeByte(NOTICE);
        out.writeUTF(message);
        out.flush();
    }

    /** Một vùng ảnh thay đổi trong FRAME_DELTA. */
    public static final class Tile {
        public final int x, y;
        public final byte[] jpeg;
        public Tile(int x, int y, byte[] jpeg) { this.x = x; this.y = y; this.jpeg = jpeg; }
    }

    public static void writeFrameDelta(DataOutputStream out, java.util.List<Tile> tiles) throws IOException {
        out.writeByte(FRAME_DELTA);
        out.writeInt(tiles.size());
        for (Tile t : tiles) {
            out.writeShort(t.x);
            out.writeShort(t.y);
            out.writeInt(t.jpeg.length);
            out.write(t.jpeg);
        }
        out.flush();
    }

    /** Đọc phần dữ liệu của FRAME_DELTA (sau khi đã đọc mã lệnh). */
    public static java.util.List<Tile> readFrameDeltaBody(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 100_000) throw new IOException("FRAME_DELTA không hợp lệ: " + n);
        java.util.List<Tile> tiles = new java.util.ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int x = in.readUnsignedShort();
            int y = in.readUnsignedShort();
            int len = in.readInt();
            if (len < 0 || len > MAX_FRAME_BYTES) throw new IOException("Vùng ảnh có độ dài không hợp lệ: " + len);
            byte[] jpeg = new byte[len];
            in.readFully(jpeg);
            tiles.add(new Tile(x, y, jpeg));
        }
        return tiles;
    }

    public static void writeFrameAck(DataOutputStream out) throws IOException {
        out.writeByte(FRAME_ACK);
        out.flush();
    }

    public static void writeCursorOn(DataOutputStream out) throws IOException {
        out.writeByte(CURSOR_ON);
        out.flush();
    }

    public static void writeCursor(DataOutputStream out, float x, float y) throws IOException {
        out.writeByte(CURSOR);
        out.writeFloat(x);
        out.writeFloat(y);
        out.flush();
    }

    /** Đọc phần dữ liệu của FRAME (sau khi đã đọc mã lệnh). */
    public static byte[] readFrameBody(DataInputStream in) throws IOException {
        int len = in.readInt();
        if (len < 0 || len > MAX_FRAME_BYTES) {
            throw new IOException("Kích thước khung hình không hợp lệ: " + len);
        }
        byte[] data = new byte[len];
        in.readFully(data);
        return data;
    }
}
