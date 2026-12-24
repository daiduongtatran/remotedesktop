package com.remotedesktop;

import common.Protocol;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Toàn bộ phần mạng. connect/find/receive chặn luồng gọi: không gọi trên UI thread. */
class Connection {
    private final Socket socket = new Socket();
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private DataInputStream in;
    private DataOutputStream out;
    int remoteW = 1920, remoteH = 1080;

    interface Events {
        void onFrame(byte[] jpeg);
        void onNotice(String message);
        void onCursor(float x, float y);
    }
    interface Command { void write(DataOutputStream out) throws IOException; }

    static Connection open(String host, String password) throws IOException {
        Connection c = new Connection();
        try {
            c.socket.connect(new InetSocketAddress(host, Protocol.TCP_PORT), 5000);
            c.socket.setTcpNoDelay(true);
            c.socket.setSoTimeout(10_000);
            c.in = new DataInputStream(new BufferedInputStream(c.socket.getInputStream()));
            c.out = new DataOutputStream(new BufferedOutputStream(c.socket.getOutputStream()));
            Protocol.writeAuth(c.out, password);
            byte reply = c.in.readByte();
            if (reply == Protocol.AUTH_FAIL) throw new IOException("Sai mật khẩu.");
            if (reply != Protocol.AUTH_OK) throw new IOException("Máy kia trả lời sai giao thức.");
            c.remoteW = c.in.readInt(); // dùng cho touchpad để di chuột đúng tỉ lệ
            c.remoteH = c.in.readInt();
            c.socket.setSoTimeout(0);
            return c;
        } catch (IOException e) {
            c.close();
            throw e;
        }
    }

    /** Đọc khung hình và thông báo cho tới khi mất kết nối (kết thúc bằng IOException). */
    void receive(Events events) throws IOException {
        while (true) {
            byte cmd = in.readByte();
            if (cmd == Protocol.FRAME) events.onFrame(Protocol.readFrameBody(in));
            else if (cmd == Protocol.NOTICE) events.onNotice(in.readUTF());
            else if (cmd == Protocol.CURSOR) events.onCursor(in.readFloat(), in.readFloat());
            else throw new IOException("Máy kia đã ngắt kết nối.");
        }
    }

    /** Gửi lệnh trên một luồng riêng, giữ đúng thứ tự. */
    void send(Command command) {
        if (sender.isShutdown()) return;
        sender.execute(() -> {
            try { command.write(out); } catch (IOException e) { closeSocket(); }
        });
    }

    void close() {
        if (sender.isShutdown()) return;
        if (out != null) send(Protocol::writeDisconnect);
        sender.execute(this::closeSocket);
        sender.shutdown();
    }

    private void closeSocket() {
        try { socket.close(); } catch (IOException ignored) { }
    }

    /** UDP broadcast tìm máy; trả về danh sách "IP  tênMáy". */
    static List<String> find(int timeoutMs) throws IOException {
        Set<String> found = new LinkedHashSet<>();
        try (DatagramSocket s = new DatagramSocket()) {
            s.setBroadcast(true);
            List<InetAddress> targets = new ArrayList<>();
            targets.add(InetAddress.getByName("255.255.255.255"));
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                for (InterfaceAddress a : n.getInterfaceAddresses())
                    if (a.getBroadcast() != null) targets.add(a.getBroadcast());
            byte[] req = Protocol.DISCOVER_REQUEST.getBytes(StandardCharsets.UTF_8);
            for (InetAddress t : targets) {
                try { s.send(new DatagramPacket(req, req.length, t, Protocol.UDP_DISCOVERY_PORT)); }
                catch (IOException ignored) { }
            }
            long end = System.currentTimeMillis() + timeoutMs;
            byte[] buf = new byte[256];
            for (long left = timeoutMs; left > 0; left = end - System.currentTimeMillis()) {
                s.setSoTimeout((int) left);
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try { s.receive(p); } catch (SocketTimeoutException e) { break; }
                String[] m = new String(buf, 0, p.getLength(), StandardCharsets.UTF_8).split("\\|");
                if (m.length == 3 && m[0].equals(Protocol.DISCOVER_REPLY_PREFIX))
                    found.add(p.getAddress().getHostAddress() + "  " + m[1]);
            }
        }
        return new ArrayList<>(found);
    }
}
