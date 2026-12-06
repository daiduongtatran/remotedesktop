package common;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Liệt kê địa chỉ IPv4 dùng được trong LAN của máy này: Wi-Fi, Ethernet, Radmin VPN, ZeroTier.
 * Bỏ card ảo (VirtualBox, VMware, Hyper-V, WSL, Docker...) vì máy khác không kết nối tới được.
 * Chỉ dùng java.net nên Android dùng lại được.
 */
public final class NetInfo {
    private NetInfo() {}

    /** @param label tên loại mạng hiển thị (Wi-Fi, Ethernet...), @param broadcast có thể null. */
    public record Address(String label, String ip, InetAddress broadcast, int rank, int prefix) {}

    /** Tên loại mạng (Wi-Fi, Radmin VPN...) mà IP này thuộc về theo mạng con của máy; rỗng nếu không rõ. */
    public static String labelFor(String ip) {
        try {
            byte[] target = InetAddress.getByName(ip).getAddress();
            for (Address a : localAddresses()) {
                byte[] mine = InetAddress.getByName(a.ip()).getAddress();
                if (sameSubnet(mine, target, a.prefix())) return a.label();
            }
        } catch (java.io.IOException ignored) {
            // IP không hợp lệ: coi như không rõ
        }
        return "";
    }

    private static boolean sameSubnet(byte[] a, byte[] b, int prefix) {
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length && prefix > 0; i++, prefix -= 8) {
            int mask = prefix >= 8 ? 0xFF : (0xFF << (8 - prefix)) & 0xFF;
            if ((a[i] & mask) != (b[i] & mask)) return false;
        }
        return true;
    }

    private static final String[] SKIP = {
        "virtualbox", "vmware", "hyper-v", "vethernet", "wsl", "docker", "host-only",
        "bluetooth", "virtual", "pseudo", "tunnel", "loopback"
    };

    /** Địa chỉ dùng được, xếp theo độ ưu tiên: Wi-Fi, Ethernet, Radmin VPN, ZeroTier, khác. */
    public static List<Address> localAddresses() {
        List<Address> result = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                String text = (ni.getDisplayName() + " " + ni.getName()).toLowerCase(Locale.ROOT);
                Kind kind = classify(text);
                if (kind == null) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    if (ia.getAddress() instanceof Inet4Address a && !a.isLinkLocalAddress()) {
                        result.add(new Address(kind.label, a.getHostAddress(), ia.getBroadcast(), kind.rank,
                                ia.getNetworkPrefixLength()));
                    }
                }
            }
        } catch (SocketException ignored) {
            // không đọc được card mạng: trả danh sách rỗng
        }
        result.sort(Comparator.comparingInt(Address::rank));
        return result;
    }

    private enum Kind {
        WIFI("Wi-Fi", 0), ETHERNET("Ethernet", 1), RADMIN("Radmin VPN", 2), ZEROTIER("ZeroTier", 3), OTHER("Mạng khác", 4);

        final String label;
        final int rank;

        Kind(String label, int rank) {
            this.label = label;
            this.rank = rank;
        }
    }

    /** Trả về null nếu là card ảo cần bỏ qua. VPN được kiểm tra trước vì tên có chữ "virtual"/"ethernet". */
    private static Kind classify(String text) {
        if (text.contains("radmin")) return Kind.RADMIN;
        if (text.contains("zerotier")) return Kind.ZEROTIER;
        for (String s : SKIP) {
            if (text.contains(s)) return null;
        }
        if (text.contains("wi-fi") || text.contains("wifi") || text.contains("wireless")
                || text.contains("wlan") || text.contains("802.11")) return Kind.WIFI;
        if (text.contains("ethernet") || text.contains("gbe") || text.contains("gigabit")
                || text.contains("family controller") || text.contains("eth")) return Kind.ETHERNET;
        return Kind.OTHER;
    }
}
