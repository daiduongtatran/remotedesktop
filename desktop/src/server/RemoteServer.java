package server;

import common.Protocol;

import java.awt.AWTException;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.awt.event.InputEvent;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Phần "Cho phép điều khiển": lắng nghe TCP, xác thực mật khẩu,
 * chụp màn hình gửi đi (JPEG) và nhận lệnh chuột/phím để thực thi bằng Robot.
 * Mỗi client một thread; trong mỗi client có luồng gửi màn hình chạy song song với luồng nhận lệnh.
 */
public class RemoteServer {
    private static final int MAX_WIDTH = 1280;
    private static final float QUALITY = 0.6f;
    /** Mức chất lượng cho máy tính điều khiển {rộng tối đa, chất lượng JPEG}; tự đổi theo độ trễ đo được (RTT). */
    private static final int[] PC_WIDTH = {1280, 1280, 1600, 1920};
    private static final float[] PC_QUALITY = {0.6f, 0.75f, 0.75f, 0.9f};
    private static final int PC_START_LEVEL = 0; // mức thấp nhất = chất lượng bản gốc; không bao giờ mờ hơn mức này
    private static final int MAX_IN_FLIGHT = 2;   // tối đa số khung đã gửi mà client chưa báo nhận
    private static final long RTT_HIGH_MS = 200, RTT_LOW_MS = 60;

    /** Trạng thái điều khiển luồng của một client (dùng chung giữa luồng gửi ảnh và luồng nhận lệnh). */
    private static final class Flow {
        final AtomicInteger inFlight = new AtomicInteger();
        final java.util.concurrent.ConcurrentLinkedQueue<Long> sentAt = new java.util.concurrent.ConcurrentLinkedQueue<>();
        volatile boolean ackMode;  // client mới có gửi FRAME_ACK; client cũ thì chạy như trước
        volatile long rttMs;       // RTT làm mượt (ms)
        void onAck() {
            ackMode = true;
            Long t = sentAt.poll();
            if (t != null) {
                long rtt = System.currentTimeMillis() - t;
                rttMs = rttMs == 0 ? rtt : (rttMs * 3 + rtt) / 4;
            }
            inFlight.updateAndGet(n -> Math.max(0, n - 1));
        }
    }
    private static final int PC_INTERVAL_MS = 70; // máy tính điều khiển: ~14 khung/giây như bản gốc
    private static final int FRAME_INTERVAL_MS = 33; // tối đa ~25 khung/giây (thực tế tùy tốc độ nén)

    private final byte[] password;
    private final Consumer<String> log;
    private final List<Socket> clients = new CopyOnWriteArrayList<>();
    private ServerSocket serverSocket;
    private DatagramSocket discoverySocket;
    private volatile boolean running;
    private final AtomicInteger active = new AtomicInteger();
    private volatile IntConsumer activityListener = n -> { };
    private volatile SystemActions systemActions = SystemActions.windows();

    /** Thay cách thực hiện lệnh tắt máy/tắt màn hình (dùng khi kiểm thử). */
    public void setSystemActions(SystemActions actions) {
        this.systemActions = actions;
    }

    /** Được gọi (từ luồng bất kỳ) với số máy đang điều khiển mỗi khi có người vào/ra. */
    public void setActivityListener(IntConsumer listener) {
        this.activityListener = listener;
    }

    public RemoteServer(String password, Consumer<String> log) {
        this.password = password.getBytes(StandardCharsets.UTF_8);
        this.log = log;
    }

    public void start() throws IOException {
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        try {
            serverSocket.bind(new InetSocketAddress(Protocol.TCP_PORT));
        } catch (IOException e) {
            serverSocket.close();
            throw new IOException("Không mở được cổng " + Protocol.TCP_PORT
                    + " (đang bị chương trình khác dùng?)", e);
        }
        running = true;
        startThread("accept", this::acceptLoop);

        try {
            discoverySocket = new DatagramSocket(null);
            discoverySocket.setReuseAddress(true);
            discoverySocket.bind(new InetSocketAddress(Protocol.UDP_DISCOVERY_PORT));
            startThread("discovery", this::discoveryLoop);
        } catch (IOException e) {
            log.accept("Cảnh báo: không mở được cổng tìm máy UDP " + Protocol.UDP_DISCOVERY_PORT
                    + ". Máy khác vẫn kết nối được bằng cách nhập IP.");
            discoverySocket = null;
        }
        log.accept("Đã bật cho phép điều khiển (TCP " + Protocol.TCP_PORT + ").");
    }

    public void stop() {
        running = false;
        closeQuietly(serverSocket);
        if (discoverySocket != null) discoverySocket.close();
        for (Socket s : clients) closeQuietly(s);
        clients.clear();
        log.accept("Đã tắt cho phép điều khiển.");
    }

    // ---------------------------------------------------------------- TCP

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = serverSocket.accept();
                clients.add(s);
                startThread("client-" + s.getInetAddress().getHostAddress(), () -> handleClient(s));
            } catch (IOException e) {
                if (running) log.accept("Lỗi nhận kết nối: " + e.getMessage());
            }
        }
    }

    private void handleClient(Socket s) {
        String who = s.getInetAddress().getHostAddress();
        InputState state = new InputState();
        Robot robot = null;
        boolean counted = false;
        try (s) {
            s.setTcpNoDelay(true);
            s.setSoTimeout(10_000); // chỉ áp dụng lúc đăng nhập
            DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));

            byte cmd = in.readByte();
            String pw = cmd == Protocol.AUTH ? in.readUTF() : null;
            if (pw == null || !MessageDigest.isEqual(password, pw.getBytes(StandardCharsets.UTF_8))) {
                Protocol.writeAuthFail(out);
                log.accept("Từ chối " + who + ": sai mật khẩu.");
                return;
            }
            s.setSoTimeout(0);

            Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getDefaultScreenDevice().getDefaultConfiguration().getBounds();
            robot = new Robot();
            Protocol.writeAuthOk(out, screen.width, screen.height);
            log.accept(who + " đã kết nối và đang điều khiển.");
            counted = true;
            activityListener.accept(active.incrementAndGet());

            Robot capture = robot;
            AtomicBoolean cursor = new AtomicBoolean();
            AtomicBoolean mobile = new AtomicBoolean();
            Flow flow = new Flow();
            startThread("sender-" + who, () -> sendFrames(s, out, capture, screen, cursor, mobile, flow));
            receiveCommands(s, in, out, who, robot, screen, state, cursor, mobile, flow);
        } catch (AWTException e) {
            log.accept("Không tạo được Robot: " + e.getMessage());
        } catch (IOException e) {
            // client ngắt kết nối hoặc mất mạng: bình thường
        } finally {
            if (robot != null) state.releaseAll(robot);
            clients.remove(s);
            if (counted) activityListener.accept(active.decrementAndGet());
            log.accept(who + " đã ngắt kết nối.");
        }
    }

    /**
     * Luồng gửi màn hình, chia hai tầng chạy song song: luồng này chụp màn hình liên tục (chỉ giữ ảnh mới nhất),
     * luồng "encoder" nén JPEG và gửi. Nhờ vậy tốc độ là max(chụp, nén) chứ không phải cộng dồn, và ảnh gửi đi luôn mới.
     * Điện thoại (đã gửi HELLO) nhận ảnh nhỏ, nhẹ; máy tính nhận ảnh nét hơn.
     */
    private void sendFrames(Socket s, DataOutputStream out, Robot robot, Rectangle screen,
                            AtomicBoolean cursor, AtomicBoolean mobile, Flow flow) {
        java.util.concurrent.ArrayBlockingQueue<BufferedImage> latest = new java.util.concurrent.ArrayBlockingQueue<>(1);
        Thread encoder = startThread("encoder-" + s.getInetAddress().getHostAddress(), () -> {
            try {
                int[] lastPixels = null;
                byte[] last = null;
                while (!s.isClosed()) {
                    BufferedImage img = latest.take();
                    boolean drawCursor = cursor.get();
                    if (!drawCursor) { // màn hình không đổi thì khỏi nén, khỏi gửi
                        int[] pixels = ((java.awt.image.DataBufferInt) img.getRaster().getDataBuffer()).getData();
                        if (lastPixels != null && Arrays.equals(pixels, lastPixels)) continue;
                        lastPixels = pixels.clone();
                    }
                    boolean phone = mobile.get();
                    byte[] jpeg = ScreenCapturer.encodeJpeg(img, screen, drawCursor,
                            MAX_WIDTH, QUALITY);
                    if (!Arrays.equals(jpeg, last)) {
                        synchronized (out) { // NOTICE/CURSOR được ghi từ luồng khác
                            Protocol.writeFrame(out, jpeg);
                        }
                        last = jpeg;
                    }
                }
            } catch (IOException | InterruptedException e) {
                closeQuietly(s);
            }
        });
        try {
            // Buffer nhỏ: mạng chậm thì việc ghi chờ lại, thay vì dồn nhiều khung cũ gây trễ
            s.setSendBufferSize(128 * 1024);
            byte[] pcLast = null;
            DeltaEncoder delta = new DeltaEncoder();
            int level = PC_START_LEVEL, streak = 0;
            long lastChange = 0;
            while (!s.isClosed()) {
                long t0 = System.currentTimeMillis();
                if (!mobile.get()) {
                    // Máy tính điều khiển: chụp -> nén -> gửi tuần tự, nhưng có điều khiển luồng theo ACK của client
                    if (flow.ackMode) {
                        while (flow.inFlight.get() >= MAX_IN_FLIGHT && !s.isClosed()) Thread.sleep(2);
                        long rtt = flow.rttMs, now = System.currentTimeMillis();
                        if (now - lastChange > 700) { // đổi mức không quá nhanh để tránh dao động
                            if (rtt > RTT_HIGH_MS && level > 0) {
                                level--; streak = 0; lastChange = now;
                            } else if (rtt < RTT_LOW_MS && level < PC_WIDTH.length - 1) {
                                if (++streak >= 30) { level++; streak = 0; lastChange = now; }
                            } else if (rtt >= RTT_LOW_MS) {
                                streak = 0;
                            }
                        }
                    }
                    BufferedImage img = ScreenCapturer.capture(robot, screen); // chụp SAU khi chờ: luôn là ảnh mới nhất
                    BufferedImage scaled = ScreenCapturer.scale(img, PC_WIDTH[level]);
                    if (flow.ackMode) {
                        // Client mới: chỉ gửi các ô ảnh thay đổi (khung đầu và khung đồng bộ định kỳ gửi nguyên)
                        DeltaEncoder.Result r = delta.encode(scaled, PC_QUALITY[level]);
                        if (r.full != null || r.tiles != null) {
                            synchronized (out) {
                                flow.sentAt.add(System.currentTimeMillis());
                                flow.inFlight.incrementAndGet();
                                if (r.full != null) Protocol.writeFrame(out, r.full);
                                else Protocol.writeFrameDelta(out, r.tiles);
                            }
                        }
                    } else {
                        byte[] jpeg = ScreenCapturer.jpeg(scaled, PC_QUALITY[level]);
                        if (!Arrays.equals(jpeg, pcLast)) {
                            synchronized (out) {
                                flow.sentAt.add(System.currentTimeMillis());
                                flow.inFlight.incrementAndGet();
                                Protocol.writeFrame(out, jpeg);
                            }
                            pcLast = jpeg;
                        }
                    }
                    long w = (flow.ackMode ? 33 : PC_INTERVAL_MS) - (System.currentTimeMillis() - t0);
                    if (w > 0) Thread.sleep(w);
                    continue;
                }
                BufferedImage img = ScreenCapturer.capture(robot, screen);
                latest.clear(); // encoder đang bận thì bỏ ảnh cũ, lấy ảnh mới nhất
                latest.offer(img);
                long wait = FRAME_INTERVAL_MS - (System.currentTimeMillis() - t0);
                if (wait > 0) Thread.sleep(wait);
            }
        } catch (InterruptedException | IOException e) {
            closeQuietly(s);
        } finally {
            encoder.interrupt();
        }
    }

    /** Gửi vị trí con trỏ thật của máy tính mỗi khi nó đổi (rất nhẹ, tách khỏi luồng ảnh). */
    private void sendCursor(Socket s, DataOutputStream out, Rectangle screen) {
        try {
            float lastX = -1, lastY = -1;
            while (!s.isClosed()) {
                java.awt.PointerInfo info = java.awt.MouseInfo.getPointerInfo();
                if (info != null) {
                    java.awt.Point p = info.getLocation();
                    float x = clamp01((p.x - screen.x) / (float) Math.max(1, screen.width - 1));
                    float y = clamp01((p.y - screen.y) / (float) Math.max(1, screen.height - 1));
                    if (x != lastX || y != lastY) {
                        synchronized (out) {
                            Protocol.writeCursor(out, x, y);
                        }
                        lastX = x;
                        lastY = y;
                    }
                }
                Thread.sleep(15);
            }
        } catch (IOException | InterruptedException e) {
            closeQuietly(s);
        }
    }

    /** Luồng nhận lệnh từ client và thực thi bằng Robot. */
    private void receiveCommands(Socket s, DataInputStream in, DataOutputStream out, String who,
                                 Robot robot, Rectangle screen, InputState state, AtomicBoolean cursor, AtomicBoolean mobile, Flow flow)
            throws IOException {
        while (true) {
            byte cmd = in.readByte();
            switch (cmd) {
                case Protocol.FRAME_ACK -> flow.onAck();
                case Protocol.MOUSE_MOVE -> {
                    float x = clamp01(in.readFloat());
                    float y = clamp01(in.readFloat());
                    robot.mouseMove(screen.x + Math.round(x * (screen.width - 1)),
                            screen.y + Math.round(y * (screen.height - 1)));
                }
                case Protocol.MOUSE_CLICK -> {
                    byte button = in.readByte();
                    boolean pressed = in.readBoolean();
                    int mask = buttonMask(button);
                    if (mask != 0) {
                        if (pressed) {
                            robot.mousePress(mask);
                            state.buttons.add(mask);
                        } else {
                            robot.mouseRelease(mask);
                            state.buttons.remove(mask);
                        }
                    }
                }
                case Protocol.MOUSE_WHEEL -> robot.mouseWheel(in.readInt());
                case Protocol.KEY -> {
                    int vk = in.readInt();
                    boolean pressed = in.readBoolean();
                    try {
                        if (pressed) {
                            robot.keyPress(vk);
                            state.keys.add(vk);
                        } else {
                            robot.keyRelease(vk);
                            state.keys.remove(vk);
                        }
                    } catch (IllegalArgumentException ignored) {
                        // mã phím không hợp lệ: bỏ qua
                    }
                }
                case Protocol.HELLO -> {
                    mobile.set(true);
                    cursor.set(true); // chỉ app Android gửi HELLO: vẽ con trỏ vào hình cho nó
                    notice(out, "Đã kết nối với " + hostName());
                }
                case Protocol.CURSOR_ON -> {
                    cursor.set(false); // client tự vẽ con trỏ, không vẽ vào ảnh nữa
                    startThread("cursor-" + who, () -> sendCursor(s, out, screen));
                }
                case Protocol.SYSTEM -> {
                    byte action = in.readByte();
                    String result = systemActions.perform(action);
                    log.accept(who + ": " + result);
                    notice(out, result);
                }
                case Protocol.DISCONNECT -> {
                    return;
                }
                default -> throw new IOException("Mã lệnh không hợp lệ: " + cmd);
            }
        }
    }

    private static void notice(DataOutputStream out, String message) throws IOException {
        synchronized (out) {
            Protocol.writeNotice(out, message);
        }
    }

    private static int buttonMask(byte button) {
        return switch (button) {
            case Protocol.BUTTON_LEFT -> InputEvent.BUTTON1_DOWN_MASK;
            case Protocol.BUTTON_MIDDLE -> InputEvent.BUTTON2_DOWN_MASK;
            case Protocol.BUTTON_RIGHT -> InputEvent.BUTTON3_DOWN_MASK;
            default -> 0;
        };
    }

    private static float clamp01(float v) {
        if (Float.isNaN(v)) return 0f;
        return Math.max(0f, Math.min(1f, v));
    }

    /** Phím/nút đang giữ: nhả hết khi client ngắt để không bị kẹt phím trên máy này. */
    private static final class InputState {
        final Set<Integer> keys = new HashSet<>();
        final Set<Integer> buttons = new HashSet<>();

        void releaseAll(Robot robot) {
            for (int k : keys) {
                try { robot.keyRelease(k); } catch (IllegalArgumentException ignored) { }
            }
            for (int b : buttons) robot.mouseRelease(b);
        }
    }

    // ---------------------------------------------------------------- UDP

    private void discoveryLoop() {
        byte[] buf = new byte[256];
        String name = hostName();
        byte[] reply = (Protocol.DISCOVER_REPLY_PREFIX + Protocol.DISCOVER_SEPARATOR + name
                + Protocol.DISCOVER_SEPARATOR + Protocol.TCP_PORT).getBytes(StandardCharsets.UTF_8);
        while (running) {
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                discoverySocket.receive(p);
                String msg = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                if (Protocol.DISCOVER_REQUEST.equals(msg)) {
                    discoverySocket.send(new DatagramPacket(reply, reply.length, p.getAddress(), p.getPort()));
                }
            } catch (IOException e) {
                if (running) log.accept("Lỗi tìm máy UDP: " + e.getMessage());
            }
        }
    }

    private static String hostName() {
        try {
            return InetAddress.getLocalHost().getHostName().replace(Protocol.DISCOVER_SEPARATOR, "_");
        } catch (IOException e) {
            return "May-khong-ten";
        }
    }

    // ---------------------------------------------------------------- tiện ích

    private static Thread startThread(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static void closeQuietly(java.io.Closeable c) {
        try { if (c != null) c.close(); } catch (IOException ignored) { }
    }
}
