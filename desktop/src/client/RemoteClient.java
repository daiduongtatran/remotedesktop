package client;

import common.Protocol;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Phần "Điều khiển máy khác": kết nối tới server, nhận màn hình và gửi lệnh chuột/phím
 * (tọa độ tỉ lệ 0..1). Mọi thao tác mạng nên gọi ngoài luồng giao diện (trừ các hàm send ngắn).
 */
public class RemoteClient implements Closeable {

    public interface Listener {
        /** Gọi từ luồng nhận (không phải EDT). */
        void onFrame(BufferedImage image);

        /** Kết nối bị đóng do phía server/mạng (không gọi khi người dùng tự đóng). */
        void onClosed(String reason);
    }

    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final int screenWidth;
    private final int screenHeight;
    private volatile boolean closed;

    private RemoteClient(Socket socket, DataInputStream in, DataOutputStream out, int w, int h) {
        this.socket = socket;
        this.in = in;
        this.out = out;
        this.screenWidth = w;
        this.screenHeight = h;
    }

    /** Kết nối và đăng nhập. Ném IOException với thông báo tiếng Việt nếu thất bại. */
    public static RemoteClient connect(String host, String password) throws IOException {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, Protocol.TCP_PORT), 5000);
            s.setTcpNoDelay(true);
            s.setSoTimeout(10_000);
            DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
            Protocol.writeAuth(out, password);
            byte reply = in.readByte();
            if (reply == Protocol.AUTH_FAIL) throw new IOException("Sai mật khẩu.");
            if (reply != Protocol.AUTH_OK) throw new IOException("Máy kia trả lời không đúng giao thức.");
            int w = in.readInt();
            int h = in.readInt();
            s.setSoTimeout(0);
            return new RemoteClient(s, in, out, w, h);
        } catch (java.net.SocketTimeoutException e) {
            closeQuietly(s);
            throw new IOException("Hết thời gian chờ: máy kia không phản hồi.", e);
        } catch (java.io.EOFException e) {
            closeQuietly(s);
            throw new IOException("Máy kia đã đóng kết nối (có thể sai mật khẩu).", e);
        } catch (IOException e) {
            closeQuietly(s);
            if (e.getMessage() != null && e.getMessage().contains("mật khẩu")) throw e;
            throw new IOException("Không kết nối được tới " + host + ": " + e.getMessage(), e);
        }
    }

    private final java.util.concurrent.ExecutorService sender = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "client-sender");
        t.setDaemon(true);
        return t;
    });
    private final java.util.concurrent.atomic.AtomicReference<float[]> latestMove = new java.util.concurrent.atomic.AtomicReference<>(new float[2]);
    private final java.util.concurrent.atomic.AtomicBoolean movePending = new java.util.concurrent.atomic.AtomicBoolean();

    public int getScreenWidth() { return screenWidth; }

    public int getScreenHeight() { return screenHeight; }

    /** Bắt đầu luồng nhận ảnh màn hình. */
    public void startReceiving(Listener listener) {
        Thread t = new Thread(() -> {
            try {
                while (!closed) {
                    byte cmd = in.readByte();
                    if (cmd == Protocol.FRAME) {
                        byte[] jpeg = Protocol.readFrameBody(in);
                        BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpeg));
                        if (img != null) listener.onFrame(img);
                    } else if (cmd == Protocol.DISCONNECT) {
                        throw new IOException("Máy kia đã ngắt kết nối.");
                    } else {
                        throw new IOException("Mã lệnh không hợp lệ: " + cmd);
                    }
                }
            } catch (IOException e) {
                if (!closed) {
                    closeQuietly(socket);
                    listener.onClosed(e instanceof java.io.EOFException || e instanceof java.net.SocketException
                            ? "Mất kết nối với máy kia." : e.getMessage());
                }
            }
        }, "client-receiver");
        t.setDaemon(true);
        t.start();
    }

    // ---- gửi lệnh (đồng bộ vì gọi từ nhiều sự kiện) ----

    /** Gộp lệnh di chuột: mạng chậm thì chỉ gửi vị trí mới nhất, không dồn hàng đợi. */
    public void sendMouseMove(float x, float y) {
        latestMove.set(new float[] {x, y});
        if (movePending.compareAndSet(false, true)) {
            send(() -> {
                movePending.set(false);
                float[] m = latestMove.get();
                Protocol.writeMouseMove(out, m[0], m[1]);
            });
        }
    }

    public synchronized void sendMouseClick(byte button, boolean pressed) {
        send(() -> Protocol.writeMouseClick(out, button, pressed));
    }

    public synchronized void sendMouseWheel(int notches) {
        send(() -> Protocol.writeMouseWheel(out, notches));
    }

    public synchronized void sendKey(int vkCode, boolean pressed) {
        send(() -> Protocol.writeKey(out, vkCode, pressed));
    }

    private interface IoAction { void run() throws IOException; }

    /** Ghi socket trên luồng riêng (giữ đúng thứ tự), để luồng giao diện Swing không bị chặn khi mạng chậm. */
    private void send(IoAction a) {
        if (closed || sender.isShutdown()) return;
        sender.execute(() -> {
            try {
                a.run();
            } catch (IOException e) {
                closeQuietly(socket); // luồng nhận sẽ báo onClosed
            }
        });
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        sender.execute(() -> {
            try { Protocol.writeDisconnect(out); } catch (IOException ignored) { }
            closeQuietly(socket);
        });
        sender.shutdown();
    }

    private static void closeQuietly(Closeable c) {
        try { c.close(); } catch (IOException ignored) { }
    }
}
