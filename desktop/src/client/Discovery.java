package client;

import common.NetInfo;
import common.Protocol;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Tự tìm máy đang bật "Cho phép điều khiển" trong LAN bằng UDP broadcast. */
public final class Discovery {
    private Discovery() {}

    /** @param via mạng mà máy này được thấy qua (Wi-Fi, Radmin VPN...), rỗng nếu không rõ. */
    public record Host(String ip, String name, int port, String via) {
        @Override
        public String toString() {
            return name + "  (" + ip + ")";
        }
    }

    /** Broadcast rồi gom các phản hồi trong {@code timeoutMs}. Chặn luồng gọi nên chạy ngoài EDT. */
    public static List<Host> find(int timeoutMs) throws IOException {
        Map<String, Host> found = new LinkedHashMap<>();
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            byte[] req = Protocol.DISCOVER_REQUEST.getBytes(StandardCharsets.UTF_8);
            for (InetAddress addr : broadcastAddresses()) {
                try {
                    socket.send(new DatagramPacket(req, req.length, addr, Protocol.UDP_DISCOVERY_PORT));
                } catch (IOException ignored) {
                    // một card mạng lỗi không ảnh hưởng các card khác
                }
            }
            long end = System.currentTimeMillis() + timeoutMs;
            byte[] buf = new byte[256];
            while (true) {
                long left = end - System.currentTimeMillis();
                if (left <= 0) break;
                socket.setSoTimeout((int) left);
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try {
                    socket.receive(p);
                } catch (SocketTimeoutException e) {
                    break;
                }
                Host h = parse(new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8),
                        p.getAddress().getHostAddress());
                if (h != null) found.putIfAbsent(h.ip(), h);
            }
        }
        return new ArrayList<>(found.values());
    }

    /** "RD_HERE|tênMáy|cổng" -> Host (IP lấy từ gói tin, không nằm trong chuỗi). */
    private static Host parse(String msg, String ip) {
        String[] parts = msg.split("\\" + Protocol.DISCOVER_SEPARATOR);
        if (parts.length != 3 || !parts[0].equals(Protocol.DISCOVER_REPLY_PREFIX)) return null;
        try {
            return new Host(ip, parts[1], Integer.parseInt(parts[2]), NetInfo.labelFor(ip));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static List<InetAddress> broadcastAddresses() throws IOException {
        List<InetAddress> list = new ArrayList<>();
        list.add(InetAddress.getByName("255.255.255.255"));
        // Chỉ broadcast qua Wi-Fi/Ethernet/VPN thật, bỏ card ảo (VirtualBox...)
        for (NetInfo.Address a : NetInfo.localAddresses()) {
            InetAddress b = a.broadcast();
            if (b != null && !list.contains(b)) list.add(b);
        }
        return list;
    }
}
