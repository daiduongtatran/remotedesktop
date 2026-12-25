package client;

import common.Protocol;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.Set;

/**
 * Cửa sổ hiển thị màn hình máy kia; bắt chuột/phím và gửi đi.
 * Khi chuột ở trong vùng màn hình và cửa sổ đang được chọn, toàn bộ bàn phím (kể cả phím Windows,
 * Alt+Tab) được chuyển sang máy kia. Di chuột ra ngoài vùng này thì nhả bàn phím về máy mình.
 */
public class RemoteScreenFrame extends JFrame implements RemoteClient.Listener {
    private final RemoteClient client;
    private final String baseTitle;
    private final ScreenPanel panel = new ScreenPanel();
    private final KeyHook hook;
    private final Set<Integer> pressedKeys = new HashSet<>();
    private volatile BufferedImage image;
    // Con trỏ máy kia, vẽ ngay tại máy này: di chuột là thấy liền, không chờ ảnh từ mạng gửi về
    private volatile float curX = -1, curY = -1;
    private volatile long localMoveAt;
    private boolean mouseInside;
    private boolean capturing;

    public RemoteScreenFrame(RemoteClient client, String host) {
        super("Đang điều khiển " + host);
        this.client = client;
        this.baseTitle = "Đang điều khiển " + host;
        this.hook = KeyHook.tryCreate(this::sendHookKey);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        add(panel);
        setSize(1024, 640);
        setLocationRelativeTo(null);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { shutdown(); }
            @Override public void windowActivated(WindowEvent e) { updateCapture(); }
            @Override public void windowDeactivated(WindowEvent e) { updateCapture(); }
        });
        updateTitle();
        client.startReceiving(this);
    }

    // ---------------------------------------------------------------- bàn phím

    private void sendHookKey(int vk, boolean pressed) {
        synchronized (pressedKeys) {
            if (pressed) pressedKeys.add(vk); else pressedKeys.remove(vk);
        }
        client.sendKey(vk, pressed);
    }

    /** Giữ bàn phím khi chuột ở trong vùng màn hình và cửa sổ đang được chọn. */
    private void updateCapture() {
        boolean want = hook != null && mouseInside && isActive();
        if (want == capturing) return;
        capturing = want;
        hook.setCapturing(want);
        if (!want) releaseAllKeys();
        updateTitle();
    }

    /** Nhả mọi phím đã nhấn bên máy kia, tránh bị kẹt phím khi chuyển khỏi cửa sổ. */
    private void releaseAllKeys() {
        Set<Integer> copy;
        synchronized (pressedKeys) {
            copy = new HashSet<>(pressedKeys);
            pressedKeys.clear();
        }
        for (int vk : copy) client.sendKey(vk, false);
    }

    private void updateTitle() {
        if (hook == null) {
            setTitle(baseTitle + "  |  Không bắt được phím Windows/Alt+Tab (cần Java 22 trở lên)");
        } else if (capturing) {
            setTitle(baseTitle + "  |  Đang giữ bàn phím. Di chuột ra ngoài để nhả");
        } else {
            setTitle(baseTitle + "  |  Di chuột vào màn hình để dùng bàn phím");
        }
    }

    private void shutdown() {
        if (hook != null) {
            hook.setCapturing(false);
            releaseAllKeys();
            hook.close();
        }
        client.close();
        dispose();
    }

    // ---------------------------------------------------------------- nhận hình

    @Override
    public void onFrame(BufferedImage img) {
        image = img;
        panel.repaint();
    }

    @Override
    public void onCursor(float x, float y) {
        if (System.currentTimeMillis() - localMoveAt < 300) return; // đang tự di chuột: tin vị trí cục bộ
        curX = x;
        curY = y;
        panel.repaint();
    }

    @Override
    public void onClosed(String reason) {
        SwingUtilities.invokeLater(() -> {
            if (!isDisplayable()) return;
            if (hook != null) {
                hook.setCapturing(false);
                hook.close();
            }
            dispose();
            JOptionPane.showMessageDialog(null, reason, "Remote Desktop", JOptionPane.INFORMATION_MESSAGE);
        });
    }

    // ---------------------------------------------------------------- vùng hiển thị

    private final class ScreenPanel extends JPanel {
        ScreenPanel() {
            setBackground(Color.BLACK);
            setFocusable(true);
            setFocusTraversalKeysEnabled(false); // để Tab gửi sang máy kia
            setPreferredSize(new Dimension(1024, 640));
            // Ẩn con trỏ hệ thống trên vùng này, thay bằng con trỏ vẽ theo vị trí thật của máy kia
            setCursor(java.awt.Toolkit.getDefaultToolkit().createCustomCursor(
                    new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), new java.awt.Point(0, 0), "none"));

            MouseAdapter mouse = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) {
                    mouseInside = true;
                    requestFocusInWindow();
                    updateCapture();
                }
                @Override public void mouseExited(MouseEvent e) {
                    mouseInside = false;
                    updateCapture();
                }
                @Override public void mouseMoved(MouseEvent e) { move(e); }
                @Override public void mouseDragged(MouseEvent e) { move(e); }
                @Override public void mousePressed(MouseEvent e) {
                    requestFocusInWindow();
                    move(e);
                    client.sendMouseClick(button(e), true);
                }
                @Override public void mouseReleased(MouseEvent e) {
                    move(e);
                    client.sendMouseClick(button(e), false);
                }
                @Override public void mouseWheelMoved(MouseWheelEvent e) {
                    client.sendMouseWheel(e.getWheelRotation());
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            addMouseWheelListener(mouse);

            // Không có hook hệ thống: dùng phím thường của Swing (không bắt được phím Windows/Alt+Tab)
            if (hook == null) {
                addKeyListener(new KeyAdapter() {
                    @Override public void keyPressed(KeyEvent e) {
                        if (e.getKeyCode() != KeyEvent.VK_UNDEFINED) client.sendKey(e.getKeyCode(), true);
                    }
                    @Override public void keyReleased(KeyEvent e) {
                        if (e.getKeyCode() != KeyEvent.VK_UNDEFINED) client.sendKey(e.getKeyCode(), false);
                    }
                });
            }
        }

        private byte button(MouseEvent e) {
            return switch (e.getButton()) {
                case MouseEvent.BUTTON2 -> Protocol.BUTTON_MIDDLE;
                case MouseEvent.BUTTON3 -> Protocol.BUTTON_RIGHT;
                default -> Protocol.BUTTON_LEFT;
            };
        }

        /** Vùng ảnh được vẽ (giữ tỉ lệ, canh giữa): {x, y, w, h}. */
        private int[] imageRect(BufferedImage img) {
            double scale = Math.min((double) getWidth() / img.getWidth(), (double) getHeight() / img.getHeight());
            int w = (int) (img.getWidth() * scale);
            int h = (int) (img.getHeight() * scale);
            return new int[] {(getWidth() - w) / 2, (getHeight() - h) / 2, w, h};
        }

        private void move(MouseEvent e) {
            BufferedImage img = image;
            if (img == null) return;
            int[] r = imageRect(img);
            if (r[2] <= 0 || r[3] <= 0) return;
            float x = clamp((e.getX() - r[0]) / (float) r[2]);
            float y = clamp((e.getY() - r[1]) / (float) r[3]);
            curX = x;
            curY = y;
            localMoveAt = System.currentTimeMillis();
            repaint();
            client.sendMouseMove(x, y); // tỉ lệ 0..1
        }

        private float clamp(float v) {
            return Math.max(0f, Math.min(1f, v));
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            BufferedImage img = image;
            if (img == null) {
                g.setColor(Color.WHITE);
                g.drawString("Đang chờ hình ảnh từ máy kia...", 20, 30);
                return;
            }
            int[] r = imageRect(img);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(img, r[0], r[1], r[2], r[3], null);
            if (curX >= 0 && curY >= 0) drawRemoteCursor(g2, r[0] + curX * r[2], r[1] + curY * r[3]);
        }

        private void drawRemoteCursor(Graphics2D g2, double x, double y) {
            java.awt.geom.Path2D.Double arrow = new java.awt.geom.Path2D.Double();
            arrow.moveTo(0, 0);
            arrow.lineTo(0, 16);
            arrow.lineTo(4, 12.5);
            arrow.lineTo(7, 19);
            arrow.lineTo(9.5, 18);
            arrow.lineTo(6.5, 11.5);
            arrow.lineTo(12, 11.5);
            arrow.closePath();
            java.awt.geom.AffineTransform old = g2.getTransform();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            g2.setColor(Color.WHITE);
            g2.fill(arrow);
            g2.setColor(Color.BLACK);
            g2.draw(arrow);
            g2.setTransform(old);
        }
    }
}
