package app;

import client.Discovery;
import client.RemoteClient;
import client.RemoteScreenFrame;
import common.NetInfo;
import server.ControlBorder;
import server.RemoteServer;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Cửa sổ chính: thẻ trái cho phép điều khiển, thẻ phải điều khiển máy khác. */
public class Main {

    private enum ServerState { OFF, WAITING, CONTROLLED }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private static JFrame frame;
    private static final ControlBorder controlBorder = new ControlBorder();

    // ---- thẻ trái ----
    private static RemoteServer server;
    private static Ui.StatusDot statusDot;
    private static JLabel serverStatus;
    private static Ui.Column addressColumn;
    private static Ui.Field serverPassword;
    private static Ui.FlatButton toggleButton;
    private static JTextArea logArea;

    // ---- thẻ phải ----
    private static Ui.Field hostField;
    private static Ui.PasswordField clientPassword;
    private static DefaultListModel<Discovery.Host> hostModel;
    private static Ui.HostList hostList;
    private static Ui.FlatButton findButton;
    private static Ui.FlatButton connectButton;
    private static JLabel statusLabel;

    public static void main(String[] args) {
        Theme.install();
        SwingUtilities.invokeLater(Main::createUI);
    }

    private static void createUI() {
        frame = new JFrame("Remote Desktop");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.getContentPane().setBackground(Theme.BG);

        JPanel root = new JPanel(new GridLayout(1, 2, 16, 0));
        root.setBackground(Theme.BG);
        root.setBorder(new EmptyBorder(16, 16, 16, 16));
        root.add(buildServerCard());
        root.add(buildClientCard());
        frame.add(root);

        frame.setMinimumSize(new Dimension(880, 580));
        frame.setSize(960, 620);
        frame.setLocationRelativeTo(null);
        setServerState(ServerState.OFF);
        refreshAddresses();
        frame.setVisible(true);
    }

    // ------------------------------------------------------------ thẻ trái

    private static JPanel buildServerCard() {
        Ui.RoundedPanel card = new Ui.RoundedPanel(Theme.SURFACE, 12);
        card.setLayout(new BorderLayout(0, 16));
        card.setBorder(new EmptyBorder(20, 20, 20, 20));

        statusDot = new Ui.StatusDot();
        JPanel header = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        header.setOpaque(false);
        header.add(statusDot);
        header.add(title("Cho phép điều khiển"));

        serverStatus = text("", Theme.TEXT2);
        addressColumn = new Ui.Column();
        serverPassword = new Ui.Field("1234", null);
        toggleButton = new Ui.FlatButton("Bật cho phép", true);
        toggleButton.addActionListener(e -> toggleServer());

        Ui.Column col = new Ui.Column()
                .add(header, 0)
                .add(serverStatus, 4)
                .add(sectionLabel("Địa chỉ của máy này"), 20)
                .add(addressColumn, 8)
                .add(sectionLabel("Mật khẩu"), 16)
                .add(serverPassword, 8)
                .add(toggleButton, 16);

        logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);
        logArea.setOpaque(false);
        logArea.setForeground(Theme.TEXT2);
        logArea.setFont(Theme.MONO_SMALL);
        logArea.setBorder(new EmptyBorder(12, 12, 12, 12));
        Ui.RoundedPanel logBox = new Ui.RoundedPanel(Theme.BG, 12);
        logBox.setLayout(new BorderLayout());
        logBox.add(Ui.scroll(logArea), BorderLayout.CENTER);

        card.add(col, BorderLayout.NORTH);
        card.add(logBox, BorderLayout.CENTER);
        return card;
    }

    private static void refreshAddresses() {
        addressColumn.removeAll();
        List<NetInfo.Address> addrs = NetInfo.localAddresses();
        if (addrs.isEmpty()) {
            addressColumn.add(text("Chưa kết nối mạng", Theme.MUTED), 0);
        }
        for (NetInfo.Address a : addrs) {
            JPanel row = new JPanel(new BorderLayout(12, 0));
            row.setOpaque(false);
            JLabel kind = text(a.label(), Theme.TEXT2);
            kind.setPreferredSize(new Dimension(96, 20));
            JLabel ip = new JLabel(a.ip());
            ip.setFont(Theme.MONO);
            ip.setForeground(Theme.TEXT);
            row.add(kind, BorderLayout.WEST);
            row.add(ip, BorderLayout.CENTER);
            addressColumn.add(row, 4);
        }
        addressColumn.revalidate();
        addressColumn.repaint();
    }

    private static void toggleServer() {
        if (server != null) {
            server.stop();
            server = null;
            controlBorder.hide();
            serverPassword.setEnabled(true);
            toggleButton.setText("Bật cho phép");
            toggleButton.setPrimary(true);
            setServerState(ServerState.OFF);
            return;
        }
        String pw = serverPassword.getText();
        if (pw.isEmpty()) {
            JOptionPane.showMessageDialog(frame, "Hãy nhập mật khẩu trước khi bật.");
            return;
        }
        RemoteServer s = new RemoteServer(pw, msg -> SwingUtilities.invokeLater(() -> log(msg)));
        s.setActivityListener(n -> SwingUtilities.invokeLater(() -> onActivity(s, n)));
        try {
            s.start();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(frame, ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
            return;
        }
        server = s;
        refreshAddresses();
        serverPassword.setEnabled(false);
        toggleButton.setText("Tắt");
        toggleButton.setPrimary(false);
        setServerState(ServerState.WAITING);
    }

    /** Có người vào/ra: hiện hoặc ẩn khung đỏ quanh màn hình (giống Teams khi chia sẻ). */
    private static void onActivity(RemoteServer from, int controllers) {
        if (from != server) return; // sự kiện muộn sau khi đã tắt
        if (controllers > 0) {
            controlBorder.show();
            setServerState(ServerState.CONTROLLED);
        } else {
            controlBorder.hide();
            setServerState(ServerState.WAITING);
        }
    }

    private static void setServerState(ServerState st) {
        switch (st) {
            case OFF -> {
                statusDot.setColor(Theme.MUTED);
                serverStatus.setText("Đang tắt");
            }
            case WAITING -> {
                statusDot.setColor(Theme.ACCENT);
                serverStatus.setText("Đang chờ kết nối");
            }
            case CONTROLLED -> {
                statusDot.setColor(Theme.LIVE_RED);
                serverStatus.setText("Đang được điều khiển");
            }
        }
    }

    private static void log(String msg) {
        logArea.append(LocalTime.now().format(TIME) + "  " + msg + "\n");
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    // ------------------------------------------------------------ thẻ phải

    private static JPanel buildClientCard() {
        Ui.RoundedPanel card = new Ui.RoundedPanel(Theme.SURFACE, 12);
        card.setLayout(new BorderLayout(0, 16));
        card.setBorder(new EmptyBorder(20, 20, 20, 20));

        findButton = new Ui.FlatButton("Tìm máy trong LAN", false);
        findButton.addActionListener(e -> findHosts());

        Ui.Column head = new Ui.Column()
                .add(title("Điều khiển máy khác"), 0)
                .add(text("Chọn máy trong danh sách hoặc nhập IP", Theme.TEXT2), 4)
                .add(findButton, 16);

        hostModel = new DefaultListModel<>();
        hostList = new Ui.HostList(hostModel);
        hostList.setHint("Chưa có máy nào");
        hostList.addListSelectionListener(e -> {
            Discovery.Host h = hostList.getSelectedValue();
            if (h != null) hostField.setText(h.ip());
        });
        Ui.RoundedPanel listBox = new Ui.RoundedPanel(Theme.BG, 12);
        listBox.setLayout(new BorderLayout());
        listBox.setBorder(new EmptyBorder(4, 4, 4, 4));
        listBox.add(Ui.scroll(hostList), BorderLayout.CENTER);

        hostField = new Ui.Field("", "192.168.1.20");
        clientPassword = new Ui.PasswordField();
        connectButton = new Ui.FlatButton("Kết nối", true);
        statusLabel = text(" ", Theme.TEXT2);
        hostField.addActionListener(e -> connect());
        clientPassword.addActionListener(e -> connect());
        connectButton.addActionListener(e -> connect());

        Ui.Column form = new Ui.Column()
                .add(sectionLabel("Địa chỉ IP"), 0)
                .add(hostField, 8)
                .add(sectionLabel("Mật khẩu"), 16)
                .add(clientPassword, 8)
                .add(connectButton, 16)
                .add(statusLabel, 12);

        card.add(head, BorderLayout.NORTH);
        card.add(listBox, BorderLayout.CENTER);
        card.add(form, BorderLayout.SOUTH);
        return card;
    }

    private static void setStatus(String msg, boolean error) {
        statusLabel.setForeground(error ? Theme.DANGER : Theme.TEXT2);
        statusLabel.setText(msg);
    }

    private static void findHosts() {
        findButton.setEnabled(false);
        setStatus("Đang tìm máy...", false);
        hostModel.clear();
        hostList.setHint("Đang tìm...");
        new Thread(() -> {
            try {
                List<Discovery.Host> hosts = Discovery.find(1500);
                SwingUtilities.invokeLater(() -> {
                    hosts.forEach(hostModel::addElement);
                    hostList.setHint("Không thấy máy nào. Hãy nhập IP bằng tay");
                    setStatus(hosts.isEmpty() ? " " : "Tìm thấy " + hosts.size() + " máy", false);
                    findButton.setEnabled(true);
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    hostList.setHint("Chưa có máy nào");
                    setStatus("Lỗi tìm máy: " + ex.getMessage(), true);
                    findButton.setEnabled(true);
                });
            }
        }, "discovery-client").start();
    }

    private static void connect() {
        if (!connectButton.isEnabled()) return;
        String host = hostField.getText().trim();
        String pw = new String(clientPassword.getPassword());
        if (host.isEmpty()) {
            setStatus("Hãy nhập IP máy cần điều khiển", true);
            return;
        }
        connectButton.setEnabled(false);
        setStatus("Đang kết nối tới " + host + "...", false);
        new Thread(() -> {
            try {
                @SuppressWarnings("resource") // RemoteScreenFrame đóng RemoteClient khi đóng cửa sổ
                RemoteClient c = RemoteClient.connect(host, pw);
                SwingUtilities.invokeLater(() -> {
                    new RemoteScreenFrame(c, host).setVisible(true);
                    setStatus("Đã kết nối tới " + host, false);
                    connectButton.setEnabled(true);
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    setStatus(ex.getMessage(), true);
                    connectButton.setEnabled(true);
                });
            }
        }, "connect").start();
    }

    // ------------------------------------------------------------ tiện ích

    private static JLabel title(String t) {
        JLabel l = new JLabel(t);
        l.setFont(Theme.TITLE);
        l.setForeground(Theme.TEXT);
        return l;
    }

    private static JLabel sectionLabel(String t) {
        return text(t, Theme.TEXT2);
    }

    private static JLabel text(String t, Color color) {
        JLabel l = new JLabel(t);
        l.setFont(Theme.UI);
        l.setForeground(color);
        return l;
    }
}
