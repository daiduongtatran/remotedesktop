package app;

import javax.swing.*;
import java.awt.*;
import java.net.*;
import java.util.Collections;

/** Cửa sổ chính: nửa trái cho phép điều khiển, nửa phải điều khiển máy khác. */
public class Main {

    public static void main(String[] args) {
        SwingUtilities.invokeLater(Main::createUI);
    }

    private static void createUI() {
        JFrame frame = new JFrame("Remote Desktop");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(800, 450);
        frame.setLocationRelativeTo(null);

        JPanel left = new JPanel(new GridLayout(0, 1));
        left.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        left.add(title("CHO PHÉP ĐIỀU KHIỂN"));
        left.add(new JLabel("IP LAN của máy: " + getLanIp(), SwingConstants.CENTER));

        JPanel right = new JPanel(new GridLayout(0, 1));
        right.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        right.add(title("ĐIỀU KHIỂN MÁY KHÁC"));

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.5);
        split.setDividerLocation(400);
        frame.add(split);
        frame.setVisible(true);
    }

    private static JLabel title(String text) {
        JLabel l = new JLabel(text, SwingConstants.CENTER);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 16f));
        return l;
    }

    /** Lấy IPv4 LAN đầu tiên không phải loopback; trả về thông báo nếu không có. */
    private static String getLanIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (SocketException ignored) { }
        return "Không xác định (chưa kết nối mạng?)";
    }
}
